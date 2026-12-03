package com.zenith.studio.domain.moodboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.ArtboardPlacementDirection
import com.zenith.studio.domain.color.ColorMath
import com.zenith.studio.data.repository.AssetImportEngine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

enum class MoodboardLayoutMode(val label: String) {
    MASONRY("Masonry Grid"),
    UNIFORM_SQUARE("Uniform Square Grid"),
    FREEFORM("Freeform Pinboard")
}

enum class MoodboardBgTint(val label: String, val colorArgb: Long) {
    DARK_SLATE("Dark Slate", 0xFF141824L),
    PURE_WHITE("Pure White", 0xFFFFFFFFL),
    TRANSPARENT_BLUEPRINT("Transparent Blueprint", 0x440F172AL)
}

@Immutable
data class MoodboardPinItem(
    val id: String = "pin_${UUID.randomUUID().toString().take(6)}",
    val name: String,
    val uriString: String,
    val intrinsicWidth: Int,
    val intrinsicHeight: Int,
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = 320f,
    val height: Float = 320f,
    val dominantColorArgb: Long = 0xFF00E676L
)

@Immutable
data class MoodboardData(
    val id: String = "mb_${UUID.randomUUID().toString().take(6)}",
    val name: String = "Moodboard 1",
    val offsetX: Float = 1230f,
    val offsetY: Float = 0f,
    val widthPx: Int = 1600,
    val heightPx: Int = 1600,
    val initialHeightPx: Int = 1600,
    val spacingMarginPx: Int = 150,
    val direction: ArtboardPlacementDirection = ArtboardPlacementDirection.RIGHT,
    val layoutMode: MoodboardLayoutMode = MoodboardLayoutMode.MASONRY,
    val columns: Int = 4,
    val gapSpacingPx: Int = 24,
    val boardPaddingPx: Int = 32,
    val opacity: Float = 1f,
    val visible: Boolean = true,
    val bgTint: MoodboardBgTint = MoodboardBgTint.DARK_SLATE,
    val pins: List<MoodboardPinItem> = emptyList(),
    val extractedSwatchesArgb: List<Long> = emptyList(),
    val selectedPinId: String? = null
) {
    val selectedPin: MoodboardPinItem?
        get() = pins.firstOrNull { it.id == selectedPinId }
}

/**
 * Isolated Side-by-Side Moodboard & Batch `.ZIP` Masonry Engine.
 *
 * - Strictly isolated from `document.artboards` so Moodboards are NEVER included in normal Artboard exports.
 * - Supports streaming `.zip` archives on `Dispatchers.IO`, filtering strictly to `.jpg`, `.jpeg`, `.png`,
 *   `.webp`, and `.svg` entries while rejecting path traversal (`".."`), `__MACOSX`, `.DS_Store`, and non-image files.
 * - Packs all pins shoulder-to-shoulder using a Multi-Column Masonry / Shelf Packing Algorithm and extracts
 *   dominant color swatches via the pure-Kotlin `ColorMath` quantizer.
 */
object MoodboardManager {

    const val MAX_MOODBOARD_IMAGE_DIM_PX = 384
    const val MAX_MOODBOARD_PIN_IMPORT_COUNT = 20
    private val ALLOWED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "svg")

    fun recycleMoodboardBitmaps(moodboards: List<MoodboardData>) {
        for (mb in moodboards) {
            for (pin in mb.pins) {
                runCatching {
                    AssetImportEngine.evictLayerAsset(pin.uriString)
                    val uri = Uri.parse(pin.uriString)
                    if (uri.scheme == "file") {
                        uri.path?.let { File(it).delete() }
                    }
                }
            }
        }
    }

    fun isAllowedImageEntryName(entryName: String): Boolean {
        val normalized = entryName.replace('\\', '/').trim()
        if (normalized.isEmpty()) return false
        if (normalized.contains("..")) return false
        if (normalized.startsWith("__MACOSX/", ignoreCase = true) ||
            normalized.contains("/__MACOSX/", ignoreCase = true)
        ) return false
        val fileName = normalized.substringAfterLast('/')
        if (fileName.isEmpty() || fileName.startsWith(".")) return false
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in ALLOWED_IMAGE_EXTENSIONS
    }

    /**
     * Computes the world-space `(offsetX, offsetY)` for a new Moodboard placed relative to [activeArtboard]
     * and any existing [existingMoodboards].
     */
    fun createMoodboardRelativeToArtboard(
        name: String,
        widthPx: Int,
        heightPx: Int,
        spacingMarginPx: Int,
        direction: ArtboardPlacementDirection,
        activeArtboard: ArtboardModel,
        existingMoodboards: List<MoodboardData>
    ): MoodboardData {
        val safeW = widthPx.coerceIn(320, 8192)
        val safeH = heightPx.coerceIn(320, 8192)
        val safeMargin = spacingMarginPx.coerceIn(0, 2000)

        val (offX, offY) = when (direction) {
            ArtboardPlacementDirection.RIGHT -> {
                val baseRight = max(
                    activeArtboard.offsetX + activeArtboard.widthPx,
                    existingMoodboards.filter { it.direction == ArtboardPlacementDirection.RIGHT }
                        .maxOfOrNull { it.offsetX + it.widthPx } ?: (activeArtboard.offsetX + activeArtboard.widthPx)
                )
                (baseRight + safeMargin) to activeArtboard.offsetY
            }
            ArtboardPlacementDirection.LEFT -> {
                val baseLeft = minOf(
                    activeArtboard.offsetX,
                    existingMoodboards.filter { it.direction == ArtboardPlacementDirection.LEFT }
                        .minOfOrNull { it.offsetX } ?: activeArtboard.offsetX
                )
                (baseLeft - safeW - safeMargin) to activeArtboard.offsetY
            }
            ArtboardPlacementDirection.ABOVE -> {
                val baseTop = minOf(
                    activeArtboard.offsetY,
                    existingMoodboards.filter { it.direction == ArtboardPlacementDirection.ABOVE }
                        .minOfOrNull { it.offsetY } ?: activeArtboard.offsetY
                )
                activeArtboard.offsetX to (baseTop - safeH - safeMargin)
            }
            ArtboardPlacementDirection.BELOW -> {
                val baseBottom = max(
                    activeArtboard.offsetY + activeArtboard.heightPx,
                    existingMoodboards.filter { it.direction == ArtboardPlacementDirection.BELOW }
                        .maxOfOrNull { it.offsetY + it.heightPx } ?: (activeArtboard.offsetY + activeArtboard.heightPx)
                )
                activeArtboard.offsetX to (baseBottom + safeMargin)
            }
        }

        return MoodboardData(
            name = name.ifBlank { "Moodboard ${existingMoodboards.size + 1}" },
            offsetX = offX,
            offsetY = offY,
            widthPx = safeW,
            heightPx = safeH,
            initialHeightPx = safeH,
            spacingMarginPx = safeMargin,
            direction = direction
        )
    }

    /**
     * Multi-Column Shoulder-to-Shoulder Masonry / Shelf Packing Algorithm:
     * - Divides the Moodboard width into `columns` (`1..10`) with uniform `gapSpacingPx` (`0..120 px`)
     *   horizontally and vertically, and `boardPaddingPx` (`32 px`) around the outer perimeter.
     * - Preserves each image's true aspect ratio (`itemHeight = columnWidth * (imgH / imgW)`),
     *   placing each subsequent image into the column with the smallest current vertical height.
     * - Automatically expands the Moodboard's `heightPx` if the stacked images exceed `initialHeightPx`.
     */
    fun packMoodboardPins(board: MoodboardData): MoodboardData {
        if (board.pins.isEmpty()) {
            return board.copy(heightPx = board.initialHeightPx)
        }
        if (board.layoutMode == MoodboardLayoutMode.FREEFORM) {
            val maxBottom = board.pins.maxOfOrNull { it.y + it.height + board.boardPaddingPx } ?: board.initialHeightPx.toFloat()
            return board.copy(heightPx = max(board.initialHeightPx, ceil(maxBottom).toInt()))
        }

        val cols = board.columns.coerceIn(1, 10)
        val gap = board.gapSpacingPx.coerceIn(0, 120).toFloat()
        val pad = board.boardPaddingPx.coerceAtLeast(16).toFloat()
        val innerWidth = (board.widthPx.toFloat() - pad * 2f - gap * (cols - 1)).coerceAtLeast(cols * 32f)
        val columnWidth = (innerWidth / cols.toFloat()).coerceAtLeast(32f)

        val colHeights = FloatArray(cols) { pad }
        val packedPins = ArrayList<MoodboardPinItem>(board.pins.size)

        for (pin in board.pins) {
            // Find the column with the minimum current vertical height
            var targetCol = 0
            var minH = colHeights[0]
            for (c in 1 until cols) {
                if (colHeights[c] < minH - 0.5f) {
                    minH = colHeights[c]
                    targetCol = c
                }
            }

            val aspect = if (board.layoutMode == MoodboardLayoutMode.UNIFORM_SQUARE) {
                1f
            } else {
                val safeW = pin.intrinsicWidth.coerceAtLeast(1).toFloat()
                val safeH = pin.intrinsicHeight.coerceAtLeast(1).toFloat()
                (safeH / safeW).coerceIn(0.25f, 3.5f)
            }

            val itemW = columnWidth
            val itemH = (columnWidth * aspect).coerceAtLeast(28f)
            val posX = pad + targetCol * (columnWidth + gap)
            val posY = colHeights[targetCol]

            packedPins.add(
                pin.copy(
                    x = posX,
                    y = posY,
                    width = itemW,
                    height = itemH
                )
            )
            colHeights[targetCol] = posY + itemH + gap
        }

        val tallestColumnBottom = (colHeights.maxOrNull() ?: pad) - gap + pad
        val nextBoardHeight = max(board.initialHeightPx, ceil(tallestColumnBottom).toInt())

        return board.copy(
            heightPx = nextBoardHeight,
            pins = packedPins
        )
    }

    /**
     * Streams a `.zip` archive on `Dispatchers.IO`, strictly extracting ONLY `.jpg`, `.jpeg`, `.png`,
     * `.webp`, or `.svg` entries while ignoring `.ttf`, `.json`, `.txt`, `.DS_Store`, `__MACOSX`, folders,
     * and rejecting `".."` paths. Downsamples images with `inSampleSize` (`maxDimension = 1024px`).
     */
    fun extractMoodboardImagesFromZipStream(
        context: Context,
        zipStream: InputStream
    ): List<MoodboardPinItem> {
        val outPins = mutableListOf<MoodboardPinItem>()
        val targetDir = File(context.filesDir, "moodboard_assets").apply { mkdirs() }

        ZipInputStream(zipStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null && outPins.size < MAX_MOODBOARD_PIN_IMPORT_COUNT) {
                val entryName = entry.name ?: ""
                if (!entry.isDirectory && isAllowedImageEntryName(entryName)) {
                    val cleanName = entryName.replace('\\', '/').substringAfterLast('/')
                    val ext = cleanName.substringAfterLast('.', "").lowercase(Locale.US)
                    val entryBytes = readBoundedBytes(zis, maxBytes = 25 * 1024 * 1024)
                    if (entryBytes != null && entryBytes.isNotEmpty()) {
                        val decodedBmp = if (ext == "svg") {
                            decodeSvgBytesToBitmap(entryBytes, MAX_MOODBOARD_IMAGE_DIM_PX)
                        } else {
                            decodeDownsampledBytes(entryBytes, MAX_MOODBOARD_IMAGE_DIM_PX)
                        }
                        if (decodedBmp != null) {
                            val pin = persistAndCreatePin(
                                targetDir = targetDir,
                                displayName = cleanName.substringBeforeLast('.').ifBlank { "Moodboard Pin" },
                                bitmap = decodedBmp
                            )
                            outPins.add(pin)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return outPins
    }

    /**
     * Imports one or more local `.jpg`, `.png`, `.webp`, or `.svg` files into Moodboard pins.
     */
    fun importMoodboardFilesFromUris(
        context: Context,
        uriStrings: List<String>
    ): List<MoodboardPinItem> {
        val outPins = mutableListOf<MoodboardPinItem>()
        val targetDir = File(context.filesDir, "moodboard_assets").apply { mkdirs() }

        for (uriStr in uriStrings) {
            if (outPins.size >= MAX_MOODBOARD_PIN_IMPORT_COUNT) break
            runCatching {
                val uri = Uri.parse(uriStr)
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
                val pathSegment = uri.lastPathSegment.orEmpty()
                val isSvg = mime.contains("svg") || pathSegment.endsWith(".svg", ignoreCase = true)

                val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                    readBoundedBytes(stream, maxBytes = 25 * 1024 * 1024)
                }
                if (bytes != null && bytes.isNotEmpty()) {
                    // Check if the user accidentally picked a .zip via the image picker
                    if (pathSegment.endsWith(".zip", ignoreCase = true) || mime.contains("zip")) {
                        ByteArrayInputStream(bytes).use { bais ->
                            val extracted = extractMoodboardImagesFromZipStream(context, bais)
                            val remaining = (MAX_MOODBOARD_PIN_IMPORT_COUNT - outPins.size).coerceAtLeast(0)
                            outPins.addAll(extracted.take(remaining))
                        }
                    } else {
                        val bmp = if (isSvg) {
                            decodeSvgBytesToBitmap(bytes, MAX_MOODBOARD_IMAGE_DIM_PX)
                        } else {
                            decodeDownsampledBytes(bytes, MAX_MOODBOARD_IMAGE_DIM_PX)
                        }
                        if (bmp != null) {
                            val pinName = pathSegment.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Pin Image" }
                            outPins.add(persistAndCreatePin(targetDir, pinName, bmp))
                        }
                    }
                }
            }
        }
        return outPins
    }

    /**
     * Extracts the top 8 visually distinct dominant swatches across all moodboard images
     * using pure-Kotlin quantized color extraction (`ColorMath.extractDominantPalette`).
     */
    fun extractTopSwatchesForPins(pins: List<MoodboardPinItem>): List<Long> {
        if (pins.isEmpty()) return emptyList()
        val candidateSwatches = mutableListOf<Pair<Int, Int>>() // (rgb, weight)

        for (pin in pins.take(24)) {
            val bmp = AssetImportEngine.getCachedBitmap(pin.uriString)
            if (bmp != null && !bmp.isRecycled) {
                runCatching {
                    val extracted = ColorMath.extractDominantColors(bmp, count = 6)
                    extracted.forEachIndexed { rank, argb ->
                        candidateSwatches.add(argb.toInt() to (100 - rank * 12).coerceAtLeast(10))
                    }
                }.onFailure {
                    candidateSwatches.add(pin.dominantColorArgb.toInt() to 100)
                }
            } else {
                candidateSwatches.add(pin.dominantColorArgb.toInt() to 100)
            }
        }

        val sorted = candidateSwatches.sortedByDescending { it.second }
        val distinctColors = mutableListOf<Long>()
        for ((rgb, _) in sorted) {
            val argb = (0xFF000000L or (rgb.toLong() and 0xFFFFFFL))
            val isTooClose = distinctColors.any { existing ->
                colorDistanceSq(existing, argb) < 1600
            }
            if (!isTooClose) {
                distinctColors.add(argb)
                if (distinctColors.size >= 8) break
            }
        }
        return distinctColors
    }

    private fun colorDistanceSq(c1: Long, c2: Long): Int {
        val r1 = ((c1 shr 16) and 0xFF).toInt()
        val g1 = ((c1 shr 8) and 0xFF).toInt()
        val b1 = (c1 and 0xFF).toInt()
        val r2 = ((c2 shr 16) and 0xFF).toInt()
        val g2 = ((c2 shr 8) and 0xFF).toInt()
        val b2 = (c2 and 0xFF).toInt()
        val dr = r1 - r2
        val dg = g1 - g2
        val db = b1 - b2
        return dr * dr + dg * dg + db * db
    }

    private fun persistAndCreatePin(
        targetDir: File,
        displayName: String,
        bitmap: Bitmap
    ): MoodboardPinItem {
        val pinId = "pin_${UUID.randomUUID().toString().take(7)}"
        val outFile = File(targetDir, "$pinId.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 92, fos)
        }
        val uriString = Uri.fromFile(outFile).toString()
        val dominantArgb = extractSingleDominantColor(bitmap)
        // Warm cache in AssetImportEngine
        AssetImportEngine.getCachedBitmap(uriString)
        return MoodboardPinItem(
            id = pinId,
            name = displayName,
            uriString = uriString,
            intrinsicWidth = bitmap.width.coerceAtLeast(1),
            intrinsicHeight = bitmap.height.coerceAtLeast(1),
            width = bitmap.width.coerceAtLeast(64).toFloat(),
            height = bitmap.height.coerceAtLeast(64).toFloat(),
            dominantColorArgb = dominantArgb
        )
    }

    fun extractSingleDominantColor(bitmap: Bitmap): Long {
        return runCatching {
            val extracted = ColorMath.extractDominantColors(bitmap, count = 3)
            extracted.firstOrNull()?.let { 0xFF000000L or (it and 0xFFFFFFL) }
                ?: (0xFF000000L or (bitmap.getPixel(bitmap.width / 2, bitmap.height / 2).toLong() and 0xFFFFFFL))
        }.getOrElse {
            val px = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            0xFF000000L or (px.toLong() and 0xFFFFFFL)
        }
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray? {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            baos.write(buf, 0, read)
        }
        return baos.toByteArray()
    }

    private fun decodeDownsampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sampleSize = 1
        val largest = max(boundsOpts.outWidth, boundsOpts.outHeight)
        while (largest / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        val maxSide = max(raw.width, raw.height)
        if (maxSide <= maxDim) return raw
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val scaledW = (raw.width * scale).roundToInt().coerceAtLeast(1)
        val scaledH = (raw.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(raw, scaledW, scaledH, true)
        if (scaled !== raw) raw.recycle()
        return scaled
    }

    private fun decodeSvgBytesToBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        return runCatching {
            val svgText = bytes.toString(Charsets.UTF_8)
            val pathRegex = Regex("""d\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            val matches = pathRegex.findAll(svgText).map { it.groupValues[1] }.toList()
            val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = android.graphics.Color.WHITE
            }
            if (matches.isNotEmpty()) {
                val combined = Path()
                for (d in matches) {
                    runCatching {
                        androidx.core.graphics.PathParser.createPathFromPathData(d)?.let { p ->
                            combined.addPath(p)
                        }
                    }
                }
                val bounds = RectF()
                combined.computeBounds(bounds, true)
                if (bounds.width() > 0.5f && bounds.height() > 0.5f) {
                    val scale = 420f / max(bounds.width(), bounds.height())
                    canvas.save()
                    canvas.translate(256f - bounds.centerX() * scale, 256f - bounds.centerY() * scale)
                    canvas.scale(scale, scale)
                    canvas.drawPath(combined, paint)
                    canvas.restore()
                }
            } else {
                canvas.drawRoundRect(RectF(64f, 64f, 448f, 448f), 48f, 48f, paint)
            }
            bmp
        }.getOrNull()
    }

    /**
     * Hit-tests pins inside [moodboards] in active-artboard-relative world coordinates `(artboardPt)`.
     * Returns `(moodboardIndex, pinId)` or `null`.
     * Caller MUST only invoke this when `activeTool == StudioTool.MOODBOARD`!
     */
    fun hitTestMoodboardPin(
        artboardPt: Offset,
        activeArtboard: ArtboardModel,
        moodboards: List<MoodboardData>
    ): Pair<Int, String?>? {
        for (mbIdx in moodboards.indices.reversed()) {
            val mb = moodboards[mbIdx]
            if (!mb.visible) continue
            val relX = mb.offsetX - activeArtboard.offsetX
            val relY = mb.offsetY - activeArtboard.offsetY
            val boardRect = Rect(relX, relY, relX + mb.widthPx, relY + mb.heightPx)
            if (boardRect.contains(artboardPt)) {
                val localX = artboardPt.x - relX
                val localY = artboardPt.y - relY
                val hitPin = mb.pins.asReversed().firstOrNull { pin ->
                    localX in pin.x..(pin.x + pin.width) &&
                        localY in pin.y..(pin.y + pin.height)
                }
                return mbIdx to hitPin?.id
            }
        }
        return null
    }

    /**
     * Renders all visible Moodboards side-by-side with the main artboard inside `InteractiveCanvas`.
     * Never invoked during `CanvasPipeline.renderArtboardToBitmap` so moodboards never pollute exports!
     */
    fun DrawScope.drawMoodboardsOnCanvas(
        moodboards: List<MoodboardData>,
        activeArtboard: ArtboardModel,
        isMoodboardToolActive: Boolean
    ) {
        if (moodboards.isEmpty()) return
        for (mb in moodboards) {
            if (!mb.visible || mb.opacity <= 0.01f) continue
            val relX = mb.offsetX - activeArtboard.offsetX
            val relY = mb.offsetY - activeArtboard.offsetY
            val boardW = mb.widthPx.toFloat()
            val boardH = mb.heightPx.toFloat()
            val alpha = mb.opacity.coerceIn(0.1f, 1f)

            // 1. Moodboard Backdrop Surface
            val bgColor = Color(mb.bgTint.colorArgb.toInt()).copy(
                alpha = (Color(mb.bgTint.colorArgb.toInt()).alpha * alpha).coerceIn(0.08f, 1f)
            )
            drawRect(
                color = bgColor,
                topLeft = Offset(relX, relY),
                size = Size(boardW, boardH)
            )

            // Blueprint Grid lines when Transparent Blueprint is active
            if (mb.bgTint == MoodboardBgTint.TRANSPARENT_BLUEPRINT) {
                val gridStroke = Color(0xFF38BDF8).copy(alpha = 0.18f * alpha)
                var gx = 80f
                while (gx < boardW) {
                    drawLine(gridStroke, Offset(relX + gx, relY), Offset(relX + gx, relY + boardH), strokeWidth = 1.2f)
                    gx += 80f
                }
                var gy = 80f
                while (gy < boardH) {
                    drawLine(gridStroke, Offset(relX, relY + gy), Offset(relX + boardW, relY + gy), strokeWidth = 1.2f)
                    gy += 80f
                }
            }

            // 2. Moodboard Border (Emerald when active, subtle dashed slate when locked/passthrough)
            drawRect(
                color = if (isMoodboardToolActive) Color(0xFF00E676) else Color(0xFF475569),
                topLeft = Offset(relX, relY),
                size = Size(boardW, boardH),
                style = Stroke(
                    width = if (isMoodboardToolActive) 4f else 2.5f,
                    pathEffect = if (isMoodboardToolActive) null else PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
                )
            )

            // 3. Header Badge above Moodboard
            drawIntoCanvas { canvas ->
                val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isMoodboardToolActive) android.graphics.Color.rgb(0, 230, 118) else android.graphics.Color.LTGRAY
                    textSize = 24f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val lockSuffix = if (isMoodboardToolActive) " [EDITING MOODBOARD]" else " [LOCKED • PASSTHROUGH]"
                canvas.nativeCanvas.drawText(
                    "${mb.name.uppercase()} (${mb.pins.size} PINS)$lockSuffix",
                    relX,
                    relY - 16f,
                    badgePaint
                )
            }

            // 4. Render Packed Masonry / Grid / Freeform Pins inside Moodboard bounds
            clipRect(left = relX, top = relY, right = relX + boardW, bottom = relY + boardH) {
                for (pin in mb.pins) {
                    val px = relX + pin.x
                    val py = relY + pin.y
                    val pw = pin.width.coerceAtLeast(16f)
                    val ph = pin.height.coerceAtLeast(16f)
                    val bmp = AssetImportEngine.getCachedBitmap(pin.uriString)
                    if (bmp != null && !bmp.isRecycled) {
                        drawImage(
                            image = bmp.asImageBitmap(),
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(bmp.width, bmp.height),
                            dstOffset = IntOffset(px.roundToInt(), py.roundToInt()),
                            dstSize = IntSize(pw.roundToInt(), ph.roundToInt()),
                            alpha = alpha
                        )
                    } else {
                        drawRect(
                            color = Color(pin.dominantColorArgb.toInt()).copy(alpha = alpha),
                            topLeft = Offset(px, py),
                            size = Size(pw, ph)
                        )
                    }

                    val isPinSelected = isMoodboardToolActive && mb.selectedPinId == pin.id
                    drawRect(
                        color = if (isPinSelected) Color(0xFF00E676) else Color.White.copy(alpha = 0.16f * alpha),
                        topLeft = Offset(px, py),
                        size = Size(pw, ph),
                        style = Stroke(width = if (isPinSelected) 5f else 1.5f)
                    )
                }
            }
        }
    }
}
