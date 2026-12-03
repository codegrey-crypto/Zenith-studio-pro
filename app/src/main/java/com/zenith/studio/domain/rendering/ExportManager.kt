package com.zenith.studio.domain.rendering

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidPath
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.repository.AssetHydrationResult
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.domain.serialization.ZenithProjectSerializer
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

enum class ExportFormat(
    val title: String,
    val badge: String,
    val subtitle: String,
    val ext: String,
    val mimeType: String
) {
    PNG(
        title = "PNG",
        badge = "Lossless",
        subtitle = "Lossless",
        ext = "png",
        mimeType = "image/png"
    ),
    JPEG(
        title = "JPEG",
        badge = "Compact",
        subtitle = "Compact",
        ext = "jpg",
        mimeType = "image/jpeg"
    ),
    WEBP_LOSSLESS(
        title = "WebP",
        badge = "Compact",
        subtitle = "Compact",
        ext = "webp",
        mimeType = "image/webp"
    ),
    ZENITH_XML(
        title = "Save .ZML",
        badge = "Project",
        subtitle = "Project",
        ext = "zml",
        mimeType = "text/xml"
    ),
    ZENITH_JSON(
        title = "Save .ZENITH",
        badge = "Project",
        subtitle = "Project",
        ext = "zenith",
        mimeType = "application/json"
    ),
    DPROJ_ARCHIVE(
        title = ".DPROJ",
        badge = "Archive",
        subtitle = "Archive",
        ext = "dproj",
        mimeType = "application/octet-stream"
    ),
    SHARE_DPROJ_ARCHIVE(
        title = "Share .DPROJ",
        badge = "Share",
        subtitle = "Share",
        ext = "dproj",
        mimeType = "application/octet-stream"
    ),
    XCF(
        title = "XCF",
        badge = "Layered",
        subtitle = "Layered",
        ext = "xcf",
        mimeType = "image/x-xcf"
    ),
    ALIGHT_XML(
        title = "Alight XML",
        badge = "Motion",
        subtitle = "Motion",
        ext = "xml",
        mimeType = "text/xml"
    ),
    SVG(
        title = "SVG",
        badge = "Vector",
        subtitle = "Vector",
        ext = "svg",
        mimeType = "image/svg+xml"
    ),
    PDF(
        title = "PDF",
        badge = "Document",
        subtitle = "Document",
        ext = "pdf",
        mimeType = "application/pdf"
    ),
    WEBP_LOSSY(
        title = "WebP",
        badge = "Compact",
        subtitle = "Compact",
        ext = "webp",
        mimeType = "image/webp"
    );

    val label: String get() = title
}

object ExportManager {

    /**
     * Asynchronously cleans up orphaned temporary export blobs in `context.cacheDir` after startup
     * so temporary export previews or downloaded blobs never bloat storage or startup hydration.
     */
    fun cleanupOrphanedExportBlobsAsync(context: Context) {
        runCatching {
            val cacheDir = context.cacheDir ?: return
            val cutoffMs = System.currentTimeMillis() - 30 * 60 * 1000L // Older than 30 minutes
            val exportExtensions = setOf("png", "jpg", "jpeg", "webp", "pdf", "zml", "zenith", "dproj", "xcf", "svg", "xml")
            cacheDir.listFiles()?.forEach { file ->
                runCatching {
                    if (file.isFile &&
                        file.extension.lowercase() in exportExtensions &&
                        file.lastModified() < cutoffMs
                    ) {
                        file.delete()
                    }
                }
            }
        }
    }

    data class SavedOutputResult(
        val outputUri: String,
        val message: String
    )

    /**
     * Deterministic Export Pipeline State Machine:
     * 1. [ExportPipelineState.HydratingAssets] — strictly awaits full-resolution original decoding
     *    of every visible image layer & shape texture before any canvas drawing begins.
     *    Never silently degrades to a low-res proxy: missing originals transition to
     *    [ExportPipelineState.Failure] with [MissingExportAsset] descriptors unless the user
     *    explicitly passes `allowProxyFallback = true`.
     * 2. [ExportPipelineState.Rendering] — renders artboards through the unified
     *    [CanvasPipeline] + [com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.drawArtboard]
     *    pipeline at exact native resolution × [scaleMultiplier].
     * 3. [ExportPipelineState.Encoding] — encodes lossless PNG (or requested quality JPEG/WebP/PDF)
     *    and writes to MediaStore / storage.
     * 4. [ExportPipelineState.Success] or [ExportPipelineState.Failure].
     *
     * Deterministically recycles all temporary full-resolution hydrated bitmaps and rendered export
     * buffers inside `finally` blocks to keep peak memory bounded across back-to-back exports.
     */
    fun exportDocumentWithStateMachine(
        context: Context,
        document: StudioDocument,
        format: ExportFormat,
        scaleMultiplier: Float = 1f,
        jpegQuality: Int = 95,
        transparentBg: Boolean = false,
        exportAllArtboards: Boolean = false,
        selectedArtboardIds: Set<String>? = null,
        allowProxyFallback: Boolean = false,
        isCancelled: () -> Boolean = { false },
        onStateChange: (ExportPipelineState) -> Unit = {}
    ): ExportPipelineState {
        val safeName = document.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "Zenith_Design" }
        val fileName = "${safeName}_${System.currentTimeMillis()}.${format.ext}"
        val targetBoards = when {
            !selectedArtboardIds.isNullOrEmpty() -> {
                document.artboards.filter { it.id in selectedArtboardIds }.ifEmpty { listOf(document.activeArtboard) }
            }
            exportAllArtboards -> document.artboards
            else -> listOf(document.activeArtboard)
        }
        val clampedScale = scaleMultiplier.coerceIn(0.25f, 4f)
        val clampedQuality = if (format == ExportFormat.PNG || format == ExportFormat.WEBP_LOSSLESS) {
            100
        } else {
            jpegQuality.coerceIn(10, 100)
        }

        val requiresImageHydration = format == ExportFormat.PNG ||
            format == ExportFormat.JPEG ||
            format == ExportFormat.WEBP_LOSSY ||
            format == ExportFormat.WEBP_LOSSLESS ||
            format == ExportFormat.PDF ||
            format == ExportFormat.SVG

        com.zenith.studio.engine.RenderPipelineController.beginExport(0f)
        com.zenith.studio.effects.gpu.GraphicsBackendController.setExportInProgress(true)
        return try {
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
            if (requiresImageHydration) {
                onStateChange(ExportPipelineState.HydratingAssets(loadedCount = 0, totalCount = 0))
                val hydration = AssetImportEngine.hydrateFullResAssetsForExport(
                    context = context,
                    artboards = targetBoards,
                    allowProxyFallback = allowProxyFallback
                ) { loaded, total ->
                    if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                    onStateChange(ExportPipelineState.HydratingAssets(loadedCount = loaded, totalCount = total))
                }
                if (isCancelled()) {
                    if (hydration is AssetHydrationResult.Success) {
                        AssetImportEngine.releaseHydratedExportBitmaps(hydration.ownedBitmaps)
                    }
                    throw kotlinx.coroutines.CancellationException("Export cancelled")
                }

                when (hydration) {
                    is AssetHydrationResult.MissingAssets -> {
                        val layerNames = hydration.missing.joinToString(", ") { "'${it.layerName}'" }
                        val errMsg = if (hydration.missing.size == 1) {
                            "Original full-resolution asset missing for $layerNames. Relink the file or explicitly export with proxy."
                        } else {
                            "Original full-resolution assets missing for ${hydration.missing.size} layers ($layerNames)."
                        }
                        val failure = ExportPipelineState.Failure(
                            error = errMsg,
                            missingAssets = hydration.missing
                        )
                        onStateChange(failure)
                        return failure
                    }
                    is AssetHydrationResult.Success -> {
                        try {
                            val renderCtx = CanvasRenderContext(
                                mode = RenderMode.EXPORT,
                                scale = clampedScale,
                                hydratedBitmaps = hydration.bitmaps,
                                allowProxyFallback = allowProxyFallback
                            )
                            val saved: SavedOutputResult = when (format) {
                                ExportFormat.PNG, ExportFormat.JPEG, ExportFormat.WEBP_LOSSY, ExportFormat.WEBP_LOSSLESS -> {
                                    var lastSaved = SavedOutputResult("", "Exported")
                                    val totalBoards = targetBoards.size.coerceAtLeast(1)
                                    targetBoards.forEachIndexed { idx, ab ->
                                        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                                        onStateChange(
                                            ExportPipelineState.Rendering(
                                                progress = idx.toFloat() / totalBoards.toFloat(),
                                                artboardIndex = idx + 1,
                                                totalArtboards = totalBoards
                                            )
                                        )
                                        val bmp = CanvasPipeline.renderArtboardToBitmap(
                                            artboard = ab,
                                            colorProfile = document.config.colorProfile,
                                            scaleFactor = clampedScale,
                                            transparentBackground = transparentBg && format != ExportFormat.JPEG,
                                            renderContext = renderCtx,
                                            onProgress = { boardProg ->
                                                if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                                                val combined = ((idx + boardProg.coerceIn(0f, 1f)) / totalBoards.toFloat()).coerceIn(0f, 1f)
                                                com.zenith.studio.engine.RenderPipelineController.updateExportProgress(combined)
                                                onStateChange(
                                                    ExportPipelineState.Rendering(
                                                        progress = combined,
                                                        artboardIndex = idx + 1,
                                                        totalArtboards = totalBoards
                                                    )
                                                )
                                            },
                                            isCancelled = isCancelled
                                        )
                                        try {
                                            if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                                            onStateChange(ExportPipelineState.Encoding)
                                            val name = if (targetBoards.size > 1) "${safeName}_ab${idx + 1}.${format.ext}" else fileName
                                            lastSaved = saveBitmapToGalleryWithUri(context, bmp, name, format, clampedQuality)
                                        } finally {
                                            if (!bmp.isRecycled) {
                                                bmp.recycle()
                                            }
                                        }
                                    }
                                    lastSaved
                                }
                                ExportFormat.PDF -> {
                                    savePdfDocumentWithUri(
                                        context = context,
                                        fileName = fileName,
                                        document = document,
                                        exportAll = exportAllArtboards,
                                        scale = clampedScale,
                                        selectedBoards = targetBoards,
                                        renderContext = renderCtx,
                                        isCancelled = isCancelled,
                                        onStateChange = onStateChange
                                    )
                                }
                                ExportFormat.SVG -> {
                                    if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                                    onStateChange(ExportPipelineState.Rendering(progress = 0.5f, artboardIndex = 1, totalArtboards = 1))
                                    val svgText = CanvasRenderContextHolder.withContext(renderCtx) {
                                        buildSvgString(document)
                                    }
                                    if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                                    onStateChange(ExportPipelineState.Encoding)
                                    saveTextFileWithUri(context, fileName, svgText, format.mimeType)
                                }
                                else -> SavedOutputResult("", "Unsupported format")
                            }
                            if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                            val success = ExportPipelineState.Success(
                                outputUri = saved.outputUri,
                                message = saved.message
                            )
                            onStateChange(success)
                            success
                        } finally {
                            AssetImportEngine.releaseHydratedExportBitmaps(hydration.ownedBitmaps)
                            LayerBitmapCacheManager.clearAllCaches()
                        }
                    }
                }
            } else {
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                onStateChange(ExportPipelineState.Encoding)
                val saved: SavedOutputResult = when (format) {
                    ExportFormat.ZENITH_XML -> {
                        val xmlText = ZenithProjectSerializer.toZenithXml(document)
                        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                        saveTextFileWithUri(context, fileName, xmlText, format.mimeType)
                    }
                    ExportFormat.ZENITH_JSON -> {
                        val jsonText = ZenithProjectSerializer.toZenithJson(document)
                        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                        saveTextFileWithUri(context, fileName, jsonText, format.mimeType)
                    }
                    ExportFormat.DPROJ_ARCHIVE -> {
                        saveDeterministicDprojArchiveWithUri(context, fileName, document, isCancelled)
                    }
                    ExportFormat.SHARE_DPROJ_ARCHIVE -> {
                        com.zenith.studio.domain.serialization.ProjectArchiveManager.prepareAndShareProjectArchiveSync(
                            context = context,
                            document = document,
                            isCancelled = isCancelled
                        )
                        SavedOutputResult("", "Shared deterministic project archive '$safeName.dproj'")
                    }
                    ExportFormat.XCF -> {
                        val xcfPayload = buildXcfLayeredManifest(document)
                        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                        saveTextFileWithUri(context, fileName, xcfPayload, format.mimeType)
                    }
                    ExportFormat.ALIGHT_XML -> {
                        val xmlText = buildAlightMotionXml(document)
                        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                        saveTextFileWithUri(context, "Zenith_Alight_Export_${System.currentTimeMillis()}.xml", xmlText, format.mimeType)
                    }
                    else -> SavedOutputResult("", "Unsupported format")
                }
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                val success = ExportPipelineState.Success(
                    outputUri = saved.outputUri,
                    message = saved.message
                )
                onStateChange(success)
                success
            }
        } catch (_: kotlinx.coroutines.CancellationException) {
            val cancelled = ExportPipelineState.Cancelled("Export cancelled")
            onStateChange(cancelled)
            cancelled
        } catch (e: Throwable) {
            val failure = ExportPipelineState.Failure(
                error = e.localizedMessage ?: "Unexpected export error"
            )
            onStateChange(failure)
            failure
        } finally {
            com.zenith.studio.effects.gpu.GraphicsBackendController.setExportInProgress(false)
            com.zenith.studio.engine.RenderPipelineController.finishExport()
        }
    }

    fun exportDocument(
        context: Context,
        document: StudioDocument,
        format: ExportFormat,
        scaleMultiplier: Float = 1f,
        jpegQuality: Int = 95,
        transparentBg: Boolean = false,
        exportAllArtboards: Boolean = false,
        selectedArtboardIds: Set<String>? = null,
        allowProxyFallback: Boolean = false
    ): String {
        return when (
            val state = exportDocumentWithStateMachine(
                context = context,
                document = document,
                format = format,
                scaleMultiplier = scaleMultiplier,
                jpegQuality = jpegQuality,
                transparentBg = transparentBg,
                exportAllArtboards = exportAllArtboards,
                selectedArtboardIds = selectedArtboardIds,
                allowProxyFallback = allowProxyFallback
            )
        ) {
            is ExportPipelineState.Success -> state.message
            is ExportPipelineState.Failure -> "Export failed: ${state.error}"
            else -> "Export completed"
        }
    }

    private fun saveDeterministicDprojArchiveWithUri(
        context: Context,
        fileName: String,
        document: StudioDocument,
        isCancelled: () -> Boolean = { false }
    ): SavedOutputResult {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mediaStoreResult = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ZenithStudio")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        com.zenith.studio.domain.serialization.ProjectArchiveManager.writeDeterministicArchiveToStream(
                            context = context,
                            document = document,
                            outputStream = out,
                            isCancelled = isCancelled
                        )
                    }
                    SavedOutputResult(
                        outputUri = uri.toString(),
                        message = "Exported deterministic archive $fileName to Downloads/ZenithStudio"
                    )
                } else null
            }
            mediaStoreResult.exceptionOrNull()?.let { ex ->
                if (ex is kotlinx.coroutines.CancellationException) throw ex
            }
            mediaStoreResult.getOrNull()?.let { return it }
        }
        val file = File(context.cacheDir, fileName)
        FileOutputStream(file).use { out ->
            com.zenith.studio.domain.serialization.ProjectArchiveManager.writeDeterministicArchiveToStream(
                context = context,
                document = document,
                outputStream = out,
                isCancelled = isCancelled
            )
        }
        return SavedOutputResult(
            outputUri = Uri.fromFile(file).toString(),
            message = "Exported deterministic archive $fileName (${file.length()} bytes)"
        )
    }

    @Suppress("DEPRECATION")
    private fun saveBitmapToGalleryWithUri(
        context: Context,
        bitmap: Bitmap,
        fileName: String,
        format: ExportFormat,
        quality: Int
    ): SavedOutputResult {
        val compressFormat = when (format) {
            ExportFormat.JPEG -> Bitmap.CompressFormat.JPEG
            ExportFormat.WEBP_LOSSLESS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSLESS
            } else Bitmap.CompressFormat.WEBP
            ExportFormat.WEBP_LOSSY -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else Bitmap.CompressFormat.WEBP
            else -> Bitmap.CompressFormat.PNG
        }
        val effectiveQuality = if (format == ExportFormat.PNG || format == ExportFormat.WEBP_LOSSLESS) 100 else quality
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ZenithStudio")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(compressFormat, effectiveQuality, out)
                    }
                    return SavedOutputResult(
                        outputUri = uri.toString(),
                        message = "Exported $fileName (${bitmap.width}×${bitmap.height} px) to Pictures/ZenithStudio"
                    )
                }
            }
        }
        val fallbackFile = File(context.cacheDir, fileName)
        FileOutputStream(fallbackFile).use { bitmap.compress(compressFormat, effectiveQuality, it) }
        return SavedOutputResult(
            outputUri = Uri.fromFile(fallbackFile).toString(),
            message = "Exported $fileName (${bitmap.width}×${bitmap.height} px)"
        )
    }

    private fun saveTextFileWithUri(
        context: Context,
        fileName: String,
        content: String,
        mimeType: String = "text/plain"
    ): SavedOutputResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ZenithStudio")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    }
                    return SavedOutputResult(
                        outputUri = uri.toString(),
                        message = "Exported $fileName to Downloads/ZenithStudio"
                    )
                }
            }
        }
        val file = File(context.cacheDir, fileName)
        file.writeText(content)
        return SavedOutputResult(
            outputUri = Uri.fromFile(file).toString(),
            message = "Exported $fileName (${content.length} bytes)"
        )
    }

    private fun savePdfDocumentWithUri(
        context: Context,
        fileName: String,
        document: StudioDocument,
        exportAll: Boolean,
        scale: Float,
        selectedBoards: List<com.zenith.studio.data.models.ArtboardModel>? = null,
        renderContext: CanvasRenderContext? = null,
        isCancelled: () -> Boolean = { false },
        onStateChange: (ExportPipelineState) -> Unit = {}
    ): SavedOutputResult {
        val pdf = PdfDocument()
        try {
            val boards = selectedBoards?.ifEmpty { null }
                ?: if (exportAll) document.artboards else listOf(document.activeArtboard)
            val totalBoards = boards.size.coerceAtLeast(1)
            boards.forEachIndexed { idx, artboard ->
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                onStateChange(
                    ExportPipelineState.Rendering(
                        progress = idx.toFloat() / totalBoards.toFloat(),
                        artboardIndex = idx + 1,
                        totalArtboards = totalBoards
                    )
                )
                val w = (artboard.widthPx * scale).roundToInt().coerceIn(100, 5400)
                val h = (artboard.heightPx * scale).roundToInt().coerceIn(100, 5400)
                val info = PdfDocument.PageInfo.Builder(w, h, idx + 1).create()
                val page = pdf.startPage(info)
                val bmp = CanvasPipeline.renderArtboardToBitmap(
                    artboard = artboard,
                    colorProfile = document.config.colorProfile,
                    scaleFactor = scale,
                    renderContext = renderContext,
                    isCancelled = isCancelled
                )
                try {
                    if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                    page.canvas.drawBitmap(bmp, 0f, 0f, null)
                    pdf.finishPage(page)
                } finally {
                    if (!bmp.isRecycled) {
                        bmp.recycle()
                    }
                }
            }
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
            onStateChange(ExportPipelineState.Encoding)
            val outFile = File(context.cacheDir, fileName)
            FileOutputStream(outFile).use { pdf.writeTo(it) }
            return SavedOutputResult(
                outputUri = Uri.fromFile(outFile).toString(),
                message = "Exported ${boards.size}-page PDF: $fileName"
            )
        } finally {
            pdf.close()
        }
    }

    fun buildSvgString(document: StudioDocument): String {
        val ab = document.activeArtboard
        return com.zenith.studio.data.repository.AssetImportEngine.withFullResolutionExportPass(ab) {
            val sb = StringBuilder()
            sb.append("""<svg xmlns="http://www.w3.org/2000/svg" width="${ab.widthPx}" height="${ab.heightPx}" viewBox="0 0 ${ab.widthPx} ${ab.heightPx}">""")
            val bgHex = String.format("#%06X", (0xFFFFFF and ab.backgroundColorArgb.toInt()))
            sb.append("\n  <rect width=\"100%\" height=\"100%\" fill=\"$bgHex\"/>\n")
            for (layer in ab.layers.filter { it.visible }) {
                val t = layer.transform
                val hex = String.format("#%06X", (0xFFFFFF and layer.fill.solidColorArgb.toInt()))
                val cx = t.posX + t.width / 2f
                val cy = t.posY + t.height / 2f
                when (layer.kind) {
                    LayerKind.TEXT -> {
                        sb.append("""  <text x="${t.posX}" y="${t.posY + layer.fontSize}" fill="$hex" font-size="${layer.fontSize}" opacity="${layer.opacity}" transform="rotate(${t.rotation} $cx $cy)">${escapeXml(layer.textContent)}</text>""")
                        sb.append("\n")
                    }
                    LayerKind.IMAGE -> {
                        val fullBmp = com.zenith.studio.data.repository.AssetImportEngine.getCachedBitmap(
                            layer.imageUri,
                            layer.backupDataUrl,
                            preferHdOriginal = true
                        )
                        val dataUrl = if (fullBmp != null && !fullBmp.isRecycled) {
                            com.zenith.studio.data.repository.AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(fullBmp, maxDim = 2048)
                        } else {
                            layer.backupDataUrl
                        }
                        if (dataUrl.isNotBlank()) {
                            sb.append("""  <image id="${layer.id}" x="${t.posX}" y="${t.posY}" width="${t.width}" height="${t.height}" href="$dataUrl" opacity="${layer.opacity}" preserveAspectRatio="none" transform="rotate(${t.rotation} $cx $cy)"/>""")
                            sb.append("\n")
                        }
                    }
                    LayerKind.SHAPE, LayerKind.BEZIER -> {
                        val bounds = androidx.compose.ui.geometry.Rect(t.posX, t.posY, t.posX + t.width, t.posY + t.height)
                        val rawPath = if (layer.kind == LayerKind.BEZIER) {
                            com.zenith.studio.domain.geometry.BezierUtils.buildBezierPath(
                                nodes = layer.bezierNodes,
                                offsetX = bounds.left,
                                offsetY = bounds.top,
                                isClosed = layer.isPathClosed
                            )
                        } else {
                            com.zenith.studio.domain.geometry.BezierUtils.buildLayerShapePath(layer, bounds)
                        }
                        val warped = com.zenith.studio.domain.geometry.PerspectiveMath.applyPerspectiveToPath(rawPath, bounds, t.perspective)
                        val dAttr = composePathToSvgPathData(warped)
                        val fillRule = if (warped.fillType == androidx.compose.ui.graphics.PathFillType.EvenOdd) "evenodd" else "nonzero"
                        sb.append("""  <path id="${layer.id}" data-shape-id="${layer.effectiveShapeId()}" d="$dAttr" fill="$hex" fill-rule="$fillRule" opacity="${layer.opacity}" transform="rotate(${t.rotation} $cx $cy)"/>""")
                        sb.append("\n")
                    }
                    else -> {
                        sb.append("""  <rect x="${t.posX}" y="${t.posY}" width="${t.width}" height="${t.height}" rx="${layer.cornerRadius}" fill="$hex" opacity="${layer.opacity}" transform="rotate(${t.rotation} $cx $cy)"/>""")
                        sb.append("\n")
                    }
                }
            }
            sb.append("</svg>")
            sb.toString()
        }
    }

    private fun composePathToSvgPathData(path: androidx.compose.ui.graphics.Path): String {
        val androidPath = android.graphics.Path(path.asAndroidPath())
        val pm = android.graphics.PathMeasure(androidPath, false)
        val sb = StringBuilder()
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len > 0.5f) {
                val steps = (len / 4f).toInt().coerceIn(12, 160)
                for (i in 0..steps) {
                    val dist = (i.toFloat() / steps.toFloat()) * len
                    pm.getPosTan(dist, pos, null)
                    val cmd = if (i == 0) "M" else "L"
                    sb.append(String.format(java.util.Locale.US, "%s%.2f %.2f ", cmd, pos[0], pos[1]))
                }
                if (pm.isClosed) {
                    sb.append("Z ")
                }
            }
        } while (pm.nextContour())
        return sb.toString().trim()
    }

    private fun fmt6(v: Float): String = String.format(java.util.Locale.US, "%.6f", v)

    private fun fmt2(v: Float): String = String.format(java.util.Locale.US, "%.2f", v)

    private fun toAlightArgbHex(argb: Long, opacityMult: Float = 1f): String {
        val baseA = ((argb ushr 24) and 0xFFL).toInt()
        val effA = (baseA * opacityMult.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        val r = ((argb ushr 16) and 0xFFL).toInt()
        val g = ((argb ushr 8) and 0xFFL).toInt()
        val b = (argb and 0xFFL).toInt()
        return String.format(java.util.Locale.US, "#%02x%02x%02x%02x", effA, r, g, b)
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    private fun buildRelativeSvgPathForAlight(layer: com.zenith.studio.data.models.LayerModel): String {
        val halfW = layer.transform.width / 2f
        val halfH = layer.transform.height / 2f
        val contours = layer.effectiveContours()
        if (contours.isEmpty()) {
            val rawD = layer.svgPathData?.trim().orEmpty()
            if (rawD.isNotEmpty()) return escapeXml(rawD)
            return "M ${fmt2(-halfW)} ${fmt2(-halfH)} L ${fmt2(halfW)} ${fmt2(-halfH)} L ${fmt2(halfW)} ${fmt2(halfH)} L ${fmt2(-halfW)} ${fmt2(halfH)} Z"
        }
        val sb = StringBuilder()
        for (contour in contours) {
            val pts = contour.nodes.filterNot { it.isContourBreakSentinel() }
            if (pts.isEmpty()) continue
            val first = pts.first()
            if (sb.isNotEmpty()) sb.append(" ")
            sb.append("M ${fmt2(first.point.x - halfW)} ${fmt2(first.point.y - halfH)}")
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val curr = pts[i]
                val prevZero = kotlin.math.abs(prev.controlOut.x - prev.point.x) <= 0.05f &&
                    kotlin.math.abs(prev.controlOut.y - prev.point.y) <= 0.05f
                val currZero = kotlin.math.abs(curr.controlIn.x - curr.point.x) <= 0.05f &&
                    kotlin.math.abs(curr.controlIn.y - curr.point.y) <= 0.05f
                if (prevZero && currZero) {
                    sb.append(" L ${fmt2(curr.point.x - halfW)} ${fmt2(curr.point.y - halfH)}")
                } else {
                    sb.append(
                        " C ${fmt2(prev.controlOut.x - halfW)} ${fmt2(prev.controlOut.y - halfH)} " +
                            "${fmt2(curr.controlIn.x - halfW)} ${fmt2(curr.controlIn.y - halfH)} " +
                            "${fmt2(curr.point.x - halfW)} ${fmt2(curr.point.y - halfH)}"
                    )
                }
            }
            if (contour.closed && pts.size >= 2) {
                val last = pts.last()
                val lastZero = kotlin.math.abs(last.controlOut.x - last.point.x) <= 0.05f &&
                    kotlin.math.abs(last.controlOut.y - last.point.y) <= 0.05f
                val firstZero = kotlin.math.abs(first.controlIn.x - first.point.x) <= 0.05f &&
                    kotlin.math.abs(first.controlIn.y - first.point.y) <= 0.05f
                if (!lastZero || !firstZero) {
                    sb.append(
                        " C ${fmt2(last.controlOut.x - halfW)} ${fmt2(last.controlOut.y - halfH)} " +
                            "${fmt2(first.controlIn.x - halfW)} ${fmt2(first.controlIn.y - halfH)} " +
                            "${fmt2(first.point.x - halfW)} ${fmt2(first.point.y - halfH)}"
                    )
                }
                sb.append(" Z")
            }
        }
        return sb.toString()
    }

    /**
     * Strips internal cache prefixes/suffixes (`cdn_700_`, `_regular`, `.ttf`, etc.)
     * so Alight Motion receives a clean Google/System font family name (e.g. "Orbitron").
     */
    fun cleanAlightFontName(rawFont: String, weight: Int = 400): String {
        val trimmed = rawFont.trim()
        if (trimmed.isEmpty() || trimmed.equals("sys_roboto", ignoreCase = true) || trimmed.equals("Default Sans", ignoreCase = true)) {
            return "Roboto"
        }
        var cleaned = trimmed.substringAfterLast('/')
            .replace(Regex("\\.(ttf|otf|woff2|woff)$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(cdn|sys|custom)_(\\d{3}_)?", RegexOption.IGNORE_CASE), "")
            .replace(Regex("_(thin|extralight|light|regular|normal|medium|semibold|bold|extrabold|heavy|black|italic)$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("-(thin|extralight|light|regular|normal|medium|semibold|bold|extrabold|heavy|black|italic)$", RegexOption.IGNORE_CASE), "")
            .replace('_', ' ')
            .trim()
        if (cleaned.isEmpty()) return "Roboto"
        // Title-case each word if all-lowercase
        if (cleaned == cleaned.lowercase(java.util.Locale.US)) {
            cleaned = cleaned.split(Regex("\\s+")).joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale.US) else it.toString() }
            }
        }
        return cleaned
    }

    /**
     * Serializes the active artboard into a spec-compliant Alight Motion `.xml` `<scene>` document.
     * - Uses center-origin `(0, 0, 0)` coordinates (`amX = layerCenterX - artboardWidth / 2`).
     * - Never emits `s=".rect"` or `s=".freeform"` (which crash Alight Motion's `Edit Shape` inspector);
     *   uses `s=".roundrect"`, `s=".circle"`, `s=".poly"`, or `s=".star"` with mandatory `<property>` tags.
     * - Preserves Hollow Rings (`0%` fill opacity -> `<fillColor value="#00ffffff" />` + `<stroke>`).
     * - Cleans CDN font filenames (`cdn_700_orbitron_bold.ttf` -> `google?name=Orbitron&weight=700`).
     */
    fun buildAlightMotionXml(document: StudioDocument): String {
        val ab = document.activeArtboard
        val bgHex = toAlightArgbHex(ab.backgroundColorArgb, 1f)
        val nowMs = System.currentTimeMillis()
        val halfAbW = ab.widthPx / 2f
        val halfAbH = ab.heightPx / 2f
        val sb = StringBuilder()
        sb.append("<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n")
        sb.append(
            """<scene title="${escapeXml(document.title)}" width="${ab.widthPx}" height="${ab.heightPx}" exportWidth="${ab.widthPx}" exportHeight="${ab.heightPx}" precompose="dynamicResolution" bgcolor="$bgHex" totalTime="2000" fps="60" modifiedTime="$nowMs" amver="1028400" ffver="106" am="com.alightcreative.motion/5.0.272.1028400" amplatform="android" retime="freeze" retimeAdaptFPS="false">"""
        ).append("\n")

        var seqId = 100001
        for (layer in ab.layers) {
            if (!layer.visible) continue
            val intId = seqId++
            val t = layer.transform
            // Center-Origin (0, 0, 0) Coordinate Math for Alight Motion
            val layerCenterX = t.posX + t.width / 2f
            val layerCenterY = t.posY + t.height / 2f
            val amX = layerCenterX - halfAbW
            val amY = layerCenterY - halfAbH
            val label = escapeXml(layer.name)

            val hasFill = layer.isPathFilled &&
                layer.fill.mode != com.zenith.studio.data.models.FillMode.NONE &&
                layer.fill.opacity > 0.001f
            val fillHex = if (hasFill) {
                toAlightArgbHex(layer.fill.solidColorArgb, layer.fill.opacity)
            } else {
                "#00ffffff"
            }

            val bsStroke = layer.borderShadows.firstOrNull { it.enabled && it.strokeEnabled && it.strokeWidth > 0.5f }
            val strokeW = if (layer.strokeThickness > 0.5f) layer.strokeThickness else (bsStroke?.strokeWidth ?: 0f)
            val strokeColorArgb = bsStroke?.strokeColorArgb ?: layer.fill.solidColorArgb
            val strokeHex = toAlightArgbHex(strokeColorArgb, bsStroke?.strokeOpacity ?: 1f)
            val strokeDir = when (bsStroke?.borderType) {
                com.zenith.studio.data.models.BorderStrokeType.INSIDE,
                com.zenith.studio.data.models.BorderStrokeType.INNER_BORDER,
                com.zenith.studio.data.models.BorderStrokeType.INNER_STROKE -> "inside"
                com.zenith.studio.data.models.BorderStrokeType.OUTSIDE,
                com.zenith.studio.data.models.BorderStrokeType.OUTER_BORDER -> "outside"
                else -> "centered"
            }

            when (layer.kind) {
                LayerKind.TEXT -> {
                    val rawFontSource = when {
                        !layer.customFontPath.isNullOrBlank() -> layer.customFontPath
                        layer.fontAssetId.isNotBlank() && layer.fontAssetId != "sys_roboto" -> layer.fontAssetId
                        else -> layer.fontFamily.label
                    }
                    val weightNum = if (layer.isBold) 700 else 400
                    val cleanFamily = cleanAlightFontName(rawFontSource, weightNum)
                    val encodedFamily = java.net.URLEncoder.encode(cleanFamily, "UTF-8").replace("+", "%20")
                    val fontAttr = if (cleanFamily.equals("Roboto", ignoreCase = true) && weightNum == 400 && !layer.isItalic) {
                        "Roboto-Regular"
                    } else {
                        "google?name=$encodedFamily&amp;weight=$weightNum"
                    }
                    val alignStr = layer.textAlign.name.lowercase(java.util.Locale.US)
                    val amTextSize = (layer.fontSize * 0.5f).coerceAtLeast(8f)
                    val wrapW = t.width.roundToInt().coerceAtLeast(64)
                    sb.append(
                        """  <text id="$intId" label="$label" startTime="0" endTime="2000" fillType="color" size="${fmt6(amTextSize)}" font="$fontAttr" wrapWidth="$wrapW" align="$alignStr">"""
                    ).append("\n")
                    sb.append("    <transform>\n")
                    sb.append("""      <location value="${fmt6(amX)},${fmt6(amY)},0.000000" />""").append("\n")
                    sb.append("""      <rotation value="${fmt6(t.rotation)}" />""").append("\n")
                    sb.append("""      <scale value="${fmt6(t.scaleX)},${fmt6(t.scaleY)}" />""").append("\n")
                    sb.append("""      <opacity value="${fmt6(layer.opacity.coerceIn(0f, 1f))}" />""").append("\n")
                    sb.append("    </transform>\n")
                    sb.append("""    <fillColor value="$fillHex" />""").append("\n")
                    if (strokeW > 0.5f) {
                        sb.append("""    <stroke direction="$strokeDir">""").append("\n")
                        sb.append("""      <color value="$strokeHex" />""").append("\n")
                        sb.append("""      <size value="${fmt6(strokeW)}" />""").append("\n")
                        sb.append("""    </stroke>""").append("\n")
                    }
                    sb.append("""    <content>${escapeXml(layer.textContent)}</content>""").append("\n")
                    sb.append("  </text>\n")
                }

                LayerKind.BEZIER -> {
                    // NEVER emit s=".freeform" or s=".rect" — map envelope to s=".roundrect" with mandatory
                    // <property name="size"> and <property name="cornerRadius"> so tapping Edit Shape in Alight Motion never crashes!
                    val pathD = buildRelativeSvgPathForAlight(layer)
                    val effStrokeW = if (!hasFill && strokeW <= 0.5f) 4f else strokeW
                    sb.append(
                        """  <shape id="$intId" label="$label" startTime="0" endTime="2000" fillType="color" mediaFillMode="fill" s=".roundrect">"""
                    ).append("\n")
                    sb.append("    <transform>\n")
                    sb.append("""      <location value="${fmt6(amX)},${fmt6(amY)},0.000000" />""").append("\n")
                    sb.append("""      <rotation value="${fmt6(t.rotation)}" />""").append("\n")
                    sb.append("""      <scale value="${fmt6(t.scaleX)},${fmt6(t.scaleY)}" />""").append("\n")
                    sb.append("""      <opacity value="${fmt6(layer.opacity.coerceIn(0f, 1f))}" />""").append("\n")
                    sb.append("    </transform>\n")
                    sb.append("""    <fillColor value="$fillHex" />""").append("\n")
                    if (effStrokeW > 0.5f) {
                        sb.append("""    <stroke direction="$strokeDir">""").append("\n")
                        sb.append("""      <color value="$strokeHex" />""").append("\n")
                        sb.append("""      <size value="${fmt6(effStrokeW)}" />""").append("\n")
                        sb.append("""    </stroke>""").append("\n")
                    }
                    sb.append("""    <property name="size" type="vec2" value="${fmt6(t.width / 2f)},${fmt6(t.height / 2f)}" />""").append("\n")
                    sb.append("""    <property name="cornerRadius" type="float" value="${fmt6(layer.cornerRadius.coerceAtLeast(0f))}" />""").append("\n")
                    sb.append("""    <path d="$pathD" />""").append("\n")
                    sb.append("  </shape>\n")
                }

                else -> {
                    val sAttr = when (layer.shapeKind) {
                        com.zenith.studio.data.models.ShapeKind.CIRCLE,
                        com.zenith.studio.data.models.ShapeKind.OVAL,
                        com.zenith.studio.data.models.ShapeKind.RING,
                        com.zenith.studio.data.models.ShapeKind.RING_SEGMENT,
                        com.zenith.studio.data.models.ShapeKind.PIE_SLICE -> ".circle"
                        com.zenith.studio.data.models.ShapeKind.PARAMETRIC_POLYGON,
                        com.zenith.studio.data.models.ShapeKind.POLYGON,
                        com.zenith.studio.data.models.ShapeKind.TRIANGLE,
                        com.zenith.studio.data.models.ShapeKind.ROUNDED_TRIANGLE,
                        com.zenith.studio.data.models.ShapeKind.DIAMOND,
                        com.zenith.studio.data.models.ShapeKind.PENTAGON,
                        com.zenith.studio.data.models.ShapeKind.HEXAGON,
                        com.zenith.studio.data.models.ShapeKind.OCTAGON -> ".poly"
                        com.zenith.studio.data.models.ShapeKind.PARAMETRIC_STAR,
                        com.zenith.studio.data.models.ShapeKind.STAR,
                        com.zenith.studio.data.models.ShapeKind.STARBURST,
                        com.zenith.studio.data.models.ShapeKind.EXPLOSION_BURST -> ".star"
                        else -> ".roundrect"
                    }
                    sb.append(
                        """  <shape id="$intId" label="$label" startTime="0" endTime="2000" fillType="color" mediaFillMode="fill" s="$sAttr">"""
                    ).append("\n")
                    sb.append("    <transform>\n")
                    sb.append("""      <location value="${fmt6(amX)},${fmt6(amY)},0.000000" />""").append("\n")
                    sb.append("""      <rotation value="${fmt6(t.rotation)}" />""").append("\n")
                    sb.append("""      <scale value="${fmt6(t.scaleX)},${fmt6(t.scaleY)}" />""").append("\n")
                    sb.append("""      <opacity value="${fmt6(layer.opacity.coerceIn(0f, 1f))}" />""").append("\n")
                    sb.append("    </transform>\n")
                    sb.append("""    <fillColor value="$fillHex" />""").append("\n")
                    if (strokeW > 0.5f) {
                        sb.append("""    <stroke direction="$strokeDir">""").append("\n")
                        sb.append("""      <color value="$strokeHex" />""").append("\n")
                        sb.append("""      <size value="${fmt6(strokeW)}" />""").append("\n")
                        sb.append("""    </stroke>""").append("\n")
                    }
                    when (sAttr) {
                        ".circle" -> {
                            sb.append("""    <property name="size" type="vec2" value="${fmt6(t.width / 2f)},${fmt6(t.height / 2f)}" />""").append("\n")
                        }
                        ".poly" -> {
                            val sides = when (layer.shapeKind) {
                                com.zenith.studio.data.models.ShapeKind.TRIANGLE,
                                com.zenith.studio.data.models.ShapeKind.ROUNDED_TRIANGLE -> 3
                                com.zenith.studio.data.models.ShapeKind.DIAMOND -> 4
                                com.zenith.studio.data.models.ShapeKind.PENTAGON -> 5
                                com.zenith.studio.data.models.ShapeKind.HEXAGON -> 6
                                com.zenith.studio.data.models.ShapeKind.OCTAGON -> 8
                                else -> layer.polygonEdges.coerceAtLeast(3)
                            }
                            sb.append("""    <property name="radius" type="float" value="${fmt6(kotlin.math.min(t.width, t.height) / 2f)}" />""").append("\n")
                            sb.append("""    <property name="SideCount" type="int" value="$sides" />""").append("\n")
                            sb.append("""    <property name="cornerRadius" type="float" value="${fmt6(layer.cornerRadius.coerceAtLeast(0f))}" />""").append("\n")
                        }
                        ".star" -> {
                            val outerR = kotlin.math.min(t.width, t.height) / 2f
                            val innerR = outerR * layer.starInnerRadiusRatio.coerceIn(0.15f, 0.90f)
                            val pts = when (layer.shapeKind) {
                                com.zenith.studio.data.models.ShapeKind.STARBURST -> 12
                                com.zenith.studio.data.models.ShapeKind.EXPLOSION_BURST -> 24
                                else -> layer.polygonEdges.coerceAtLeast(5)
                            }
                            sb.append("""    <property name="outerRadius" type="float" value="${fmt6(outerR)}" />""").append("\n")
                            sb.append("""    <property name="innerRadius" type="float" value="${fmt6(innerR)}" />""").append("\n")
                            sb.append("""    <property name="PointCount" type="int" value="$pts" />""").append("\n")
                        }
                        else -> {
                            val effCornerR = layer.cornerRadius.coerceAtLeast(0f)
                            sb.append("""    <property name="size" type="vec2" value="${fmt6(t.width / 2f)},${fmt6(t.height / 2f)}" />""").append("\n")
                            sb.append("""    <property name="cornerRadius" type="float" value="${fmt6(effCornerR)}" />""").append("\n")
                        }
                    }
                    sb.append("  </shape>\n")
                }
            }
        }
        sb.append("</scene>")
        return sb.toString()
    }

    fun buildXcfLayeredManifest(document: StudioDocument): String {
        val ab = document.activeArtboard
        val sb = StringBuilder()
        sb.append("gimp xcf v011\n")
        sb.append("CANVAS width=${ab.widthPx} height=${ab.heightPx} dpi=${document.config.activeDpi} color_mode=${document.config.colorProfile.name}\n")
        for (layer in ab.layers) {
            val t = layer.transform
            sb.append("LAYER id=${layer.id} name=\"${layer.name}\" kind=${layer.kind.name} visible=${layer.visible} opacity=${layer.opacity} blend=${layer.blendMode.name} bounds=${t.posX},${t.posY},${t.width},${t.height}\n")
        }
        return sb.toString()
    }
}
