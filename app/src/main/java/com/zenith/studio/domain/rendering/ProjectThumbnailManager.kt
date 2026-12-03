package com.zenith.studio.domain.rendering

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.ColorProfile
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.repository.SavedProjectEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Low-Cost Project Preview Thumbnail Generator (`ProjectThumbnailManager.kt`).
 *
 * - Renders any saved or active [StudioDocument] / [ArtboardModel] on `Dispatchers.Default`
 *   at a fixed lightweight preview resolution of **`240 x 300 px`**.
 * - Compresses the thumbnail to `File(context.filesDir, "thumb_${projectId}.webp")` at `75%` quality.
 * - Never blocks the main UI thread or allocates full-resolution export buffers.
 */
object ProjectThumbnailManager {

    const val THUMBNAIL_WIDTH_PX = 240
    const val THUMBNAIL_HEIGHT_PX = 300
    private const val THUMBNAIL_QUALITY = 75

    fun getThumbnailFile(context: Context, projectId: Long): File {
        return File(context.filesDir, "thumb_${projectId}.webp")
    }

    /**
     * Generates a 240x300 px thumbnail for [document] on `Dispatchers.Default` and writes it
     * to `File(context.filesDir, "thumb_${projectId}.webp")`.
     */
    suspend fun generateAndSaveThumbnail(
        context: Context,
        document: StudioDocument,
        isCancelled: () -> Boolean = { false }
    ): File? = withContext(Dispatchers.Default) {
        val projectId = document.projectId
        if (projectId <= 0L || isCancelled()) return@withContext null
        val activeAb = document.activeArtboard
        renderAndWriteThumbnailFile(
            context = context,
            projectId = projectId,
            artboard = activeAb,
            colorProfile = document.config.colorProfile,
            isCancelled = isCancelled
        )
    }

    /**
     * Submits a latest-wins superseding background thumbnail render on `Dispatchers.Default`
     * keyed by `projectId` so rapid auto-saves never queue redundant thumbnail renders.
     */
    fun scheduleSupersedingThumbnail(
        context: Context,
        document: StudioDocument,
        onComplete: (File?) -> Unit = {}
    ): Long {
        val projectId = document.projectId
        if (projectId <= 0L) return -1L
        return com.zenith.studio.engine.StudioWorkerCoordinator.submitSuperseding(
            channelKey = com.zenith.studio.engine.StudioWorkerCoordinator.CHANNEL_THUMBNAIL_PREFIX + projectId,
            dispatcher = Dispatchers.Default,
            onSuccess = onComplete
        ) { isCancelled ->
            if (isCancelled()) return@submitSuperseding null
            renderAndWriteThumbnailFile(
                context = context,
                projectId = projectId,
                artboard = document.activeArtboard,
                colorProfile = document.config.colorProfile,
                isCancelled = isCancelled
            )
        }
    }

    /**
     * Generates a 240x300 px thumbnail for a [SavedProjectEntity] if missing or outdated.
     */
    suspend fun ensureThumbnailForEntity(
        context: Context,
        entity: SavedProjectEntity
    ): File? = withContext(Dispatchers.Default) {
        if (entity.id <= 0L) return@withContext null
        val outFile = getThumbnailFile(context, entity.id)
        if (outFile.exists() && outFile.length() > 64L && outFile.lastModified() >= entity.updatedAt - 2000L) {
            return@withContext outFile
        }
        val profile = ColorProfile.entries.firstOrNull { it.name == entity.colorProfile } ?: ColorProfile.RGB
        val artboards = DocumentJsonCodec.decodeArtboards(
            rawJson = entity.layersJson,
            fallbackW = entity.widthPx,
            fallbackH = entity.heightPx
        )
        val firstAb = artboards.firstOrNull() ?: ArtboardModel(
            id = "ab_thumb",
            name = entity.title,
            widthPx = entity.widthPx,
            heightPx = entity.heightPx
        )
        renderAndWriteThumbnailFile(
            context = context,
            projectId = entity.id,
            artboard = firstAb,
            colorProfile = profile
        )
    }

    fun deleteThumbnail(context: Context, projectId: Long) {
        runCatching {
            val file = getThumbnailFile(context, projectId)
            if (file.exists()) {
                file.delete()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun renderAndWriteThumbnailFile(
        context: Context,
        projectId: Long,
        artboard: ArtboardModel,
        colorProfile: ColorProfile,
        isCancelled: () -> Boolean = { false }
    ): File? {
        if (isCancelled()) return null
        return runCatching {
            val abW = artboard.widthPx.coerceAtLeast(1)
            val abH = artboard.heightPx.coerceAtLeast(1)
            val scale = min(
                THUMBNAIL_WIDTH_PX.toFloat() / abW.toFloat(),
                THUMBNAIL_HEIGHT_PX.toFloat() / abH.toFloat()
            ).coerceIn(0.02f, 2.0f)

            val renderedAb = CanvasPipeline.renderArtboardToBitmap(
                artboard = artboard,
                colorProfile = colorProfile,
                scaleFactor = scale,
                transparentBackground = false,
                isCancelled = isCancelled
            )
            if (isCancelled()) {
                if (!renderedAb.isRecycled) renderedAb.recycle()
                return null
            }

            val thumbBitmap = Bitmap.createBitmap(
                THUMBNAIL_WIDTH_PX,
                THUMBNAIL_HEIGHT_PX,
                Bitmap.Config.RGB_565
            )
            try {
                val canvas = Canvas(thumbBitmap)
                // Dark studio backdrop around letterboxed/pillarboxed artboards
                canvas.drawColor(0xFF0B1310.toInt())
                val drawW = (abW * scale).coerceIn(1f, THUMBNAIL_WIDTH_PX.toFloat())
                val drawH = (abH * scale).coerceIn(1f, THUMBNAIL_HEIGHT_PX.toFloat())
                val left = (THUMBNAIL_WIDTH_PX - drawW) * 0.5f
                val top = (THUMBNAIL_HEIGHT_PX - drawH) * 0.5f
                val dstRect = RectF(left, top, left + drawW, top + drawH)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(renderedAb, null, dstRect, paint)

                val outFile = getThumbnailFile(context, projectId)
                val tmpFile = File(context.filesDir, "thumb_${projectId}.webp.tmp")
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    Bitmap.CompressFormat.WEBP
                }
                FileOutputStream(tmpFile).use { out ->
                    thumbBitmap.compress(format, THUMBNAIL_QUALITY, out)
                    out.flush()
                }
                if (tmpFile.exists() && tmpFile.length() > 0L) {
                    if (outFile.exists()) outFile.delete()
                    tmpFile.renameTo(outFile)
                }
                outFile
            } finally {
                if (!renderedAb.isRecycled) renderedAb.recycle()
                if (!thumbBitmap.isRecycled) thumbBitmap.recycle()
            }
        }.getOrNull()
    }
}
