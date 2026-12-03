package com.zenith.studio.domain.rendering

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.ColorProfile
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.drawArtboardForExport
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Offscreen/headless export rendering pipeline that executes the exact same
 * [com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.drawArtboard] DrawScope pipeline
 * in isolated Artboard local coordinates `(0, 0, artboard.widthPx, artboard.heightPx)` with an
 * explicit [CanvasRenderContext] (`mode = RenderMode.EXPORT`, `scale = actualScale`).
 *
 * Guarantees 1:1 WYSIWYG parity with the live canvas preview at `1x`, `2x`, `3x`, and `4x`
 * resolution multipliers while tiling large outputs into reusable 1024x1024 ARGB_8888 chunks.
 */
object CanvasPipeline {

    private const val EXPORT_TILE_SIZE_PX = 1024

    fun renderArtboardToBitmap(
        artboard: ArtboardModel,
        colorProfile: ColorProfile = ColorProfile.RGB,
        scaleFactor: Float = 1f,
        transparentBackground: Boolean = false,
        renderContext: CanvasRenderContext? = null,
        onProgress: ((Float) -> Unit)? = null,
        isCancelled: () -> Boolean = { false }
    ): Bitmap {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
        // Release transient layer/scratchpad buffers before large export allocations
        if (scaleFactor >= 2f) {
            LayerBitmapCacheManager.trimToLowMemoryBudget()
        }

        val safeMultiplier = scaleFactor.coerceIn(0.25f, 4f)
        val abWidth = artboard.widthPx.coerceAtLeast(1)
        val abHeight = artboard.heightPx.coerceAtLeast(1)

        val runtime = Runtime.getRuntime()
        val usedHeap = runtime.totalMemory() - runtime.freeMemory()
        val availableHeap = (runtime.maxMemory() - usedHeap).coerceAtLeast(32L * 1024L * 1024L)

        var exportWidth = (abWidth * safeMultiplier).roundToInt().coerceIn(64, 8192)
        var exportHeight = (abHeight * safeMultiplier).roundToInt().coerceIn(64, 8192)

        // OOM Prevention Guard: only downscale if the target bitmap alone exceeds 75% of available heap
        val bytesPerPixel = 4L
        val maxSafePixels = (availableHeap * 75L / 100L) / bytesPerPixel
        val requestedPixels = exportWidth.toLong() * exportHeight.toLong()
        if (requestedPixels > maxSafePixels && maxSafePixels > 64 * 64) {
            val downscaleRatio = sqrt(maxSafePixels.toDouble() / requestedPixels.toDouble()).toFloat()
            exportWidth = (exportWidth * downscaleRatio).roundToInt().coerceAtLeast(64)
            exportHeight = (exportHeight * downscaleRatio).roundToInt().coerceAtLeast(64)
        }

        val actualScale = exportWidth.toFloat() / abWidth.toFloat()
        val effectiveRenderContext = (renderContext ?: CanvasRenderContext(
            mode = RenderMode.EXPORT,
            scale = actualScale,
            allowProxyFallback = true
        )).copy(
            mode = RenderMode.EXPORT,
            scale = actualScale
        )

        val useTiledPipeline = DevicePerformanceProfile.shouldUseTiledExport(exportWidth, exportHeight) ||
            safeMultiplier >= 2f

        val executeRender: () -> Bitmap = {
            CanvasRenderContextHolder.withContext(effectiveRenderContext) {
                try {
                    if (useTiledPipeline) {
                        renderArtboardTiled(
                            artboard = artboard,
                            colorProfile = colorProfile,
                            exportWidth = exportWidth,
                            exportHeight = exportHeight,
                            transparentBackground = transparentBackground,
                            useRgb565Target = false,
                            renderContext = effectiveRenderContext,
                            onProgress = onProgress,
                            isCancelled = isCancelled
                        )
                    } else {
                        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                        onProgress?.invoke(0.15f)
                        val bmp = renderArtboardSinglePass(
                            artboard = artboard,
                            colorProfile = colorProfile,
                            exportWidth = exportWidth,
                            exportHeight = exportHeight,
                            transparentBackground = transparentBackground,
                            renderContext = effectiveRenderContext
                        )
                        if (isCancelled()) {
                            if (!bmp.isRecycled) bmp.recycle()
                            throw kotlinx.coroutines.CancellationException("Export cancelled")
                        }
                        onProgress?.invoke(1f)
                        bmp
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: OutOfMemoryError) {
                    if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
                    // Graceful OOM recovery: clear preview caches and step down with tiled rendering
                    LayerBitmapCacheManager.clearAllCaches()
                    val fallbackW = (exportWidth / 2).coerceAtLeast(abWidth.coerceAtMost(2048))
                    val fallbackH = (exportHeight / 2).coerceAtLeast(abHeight.coerceAtMost(2048))
                    val fallbackCtx = effectiveRenderContext.copy(
                        scale = fallbackW.toFloat() / abWidth.toFloat()
                    )
                    CanvasRenderContextHolder.withContext(fallbackCtx) {
                        renderArtboardTiled(
                            artboard = artboard,
                            colorProfile = colorProfile,
                            exportWidth = fallbackW,
                            exportHeight = fallbackH,
                            transparentBackground = transparentBackground,
                            useRgb565Target = false,
                            renderContext = fallbackCtx,
                            onProgress = onProgress,
                            isCancelled = isCancelled
                        )
                    }
                }
            }
        }

        val ownsExportLifecycle = !com.zenith.studio.engine.RenderPipelineController.isExporting()
        if (ownsExportLifecycle) {
            com.zenith.studio.engine.RenderPipelineController.beginExport(0f)
        }
        return try {
            if (renderContext != null) {
                // Pre-hydrated deterministic export pass: strictly honor hydratedBitmaps without silent fallback
                executeRender()
            } else {
                com.zenith.studio.data.repository.AssetImportEngine.withFullResolutionExportPass(artboard) {
                    executeRender()
                }
            }
        } finally {
            if (ownsExportLifecycle) {
                com.zenith.studio.engine.RenderPipelineController.finishExport()
            }
        }
    }

    /**
     * Tiled / Chunked Offscreen Export Pipeline:
     * Divides a 2x/3x/4x Ultra HD export into 1024x1024 tiles, rendering each chunk into a single
     * reused 1024x1024 ARGB_8888 tile buffer via a translated projection matrix (`translate(-tileX, -tileY)`),
     * culling layers outside the tile's frustum, and blitting into the output target.
     */
    fun renderArtboardTiled(
        artboard: ArtboardModel,
        colorProfile: ColorProfile,
        exportWidth: Int,
        exportHeight: Int,
        transparentBackground: Boolean,
        useRgb565Target: Boolean = false,
        tileSizePx: Int = EXPORT_TILE_SIZE_PX,
        renderContext: CanvasRenderContext? = null,
        onProgress: ((Float) -> Unit)? = null,
        onTileRendered: ((tileBitmap: Bitmap, tileX: Int, tileY: Int, tileW: Int, tileH: Int) -> Unit)? = null,
        isCancelled: () -> Boolean = { false }
    ): Bitmap {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Export cancelled")
        val abWidth = artboard.widthPx.coerceAtLeast(1)
        val abHeight = artboard.heightPx.coerceAtLeast(1)
        val uniformScaleX = exportWidth.toFloat() / abWidth.toFloat()
        val uniformScaleY = exportHeight.toFloat() / abHeight.toFloat()
        val effectiveCtx = (renderContext ?: CanvasRenderContextHolder.current()).copy(
            mode = RenderMode.EXPORT,
            scale = (uniformScaleX + uniformScaleY) * 0.5f
        )

        val targetConfig = if (useRgb565Target && !transparentBackground) {
            Bitmap.Config.RGB_565
        } else {
            Bitmap.Config.ARGB_8888
        }
        val outputBitmap = Bitmap.createBitmap(exportWidth, exportHeight, targetConfig)
        val outputAndroidCanvas = android.graphics.Canvas(outputBitmap)
        val copyPaint = Paint(Paint.FILTER_BITMAP_FLAG)

        val tileW = min(tileSizePx, exportWidth).coerceAtLeast(64)
        val tileH = min(tileSizePx, exportHeight).coerceAtLeast(64)

        // Acquire a single reusable 1024x1024 tile buffer from the texture pool
        val singleTileBuffer = LayerBitmapCacheManager.acquireBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
        val tileComposeCanvas = Canvas(singleTileBuffer.asImageBitmap())
        val drawScope = CanvasDrawScope()
        val exportConfig = CanvasConfig(
            widthPx = abWidth,
            heightPx = abHeight,
            colorProfile = colorProfile,
            gridEnabled = false,
            rulerEnabled = false
        )

        val cols = ceil(exportWidth.toDouble() / tileW.toDouble()).toInt().coerceAtLeast(1)
        val rows = ceil(exportHeight.toDouble() / tileH.toDouble()).toInt().coerceAtLeast(1)
        val totalTiles = (cols * rows).coerceAtLeast(1)
        var completedTiles = 0
        val srcRect = AndroidRect()
        val dstRect = AndroidRect()

        try {
            CanvasRenderContextHolder.withContext(effectiveCtx) {
                for (row in 0 until rows) {
                    val tileTopPx = row * tileH
                    val currentTileH = min(tileH, exportHeight - tileTopPx)
                    if (currentTileH <= 0) continue

                    for (col in 0 until cols) {
                        if (isCancelled()) {
                            throw kotlinx.coroutines.CancellationException("Export cancelled")
                        }
                        val tileLeftPx = col * tileW
                        val currentTileW = min(tileW, exportWidth - tileLeftPx)
                        if (currentTileW <= 0) continue

                        // Clear and reuse the single tile buffer for this chunk
                        singleTileBuffer.eraseColor(android.graphics.Color.TRANSPARENT)

                        // Compute the tile's bounding box in Artboard local coordinates for frustum culling
                        val tileArtboardRect = Rect(
                            left = (tileLeftPx / uniformScaleX) - 32f,
                            top = (tileTopPx / uniformScaleY) - 32f,
                            right = ((tileLeftPx + currentTileW) / uniformScaleX) + 32f,
                            bottom = ((tileTopPx + currentTileH) / uniformScaleY) + 32f
                        )

                        drawScope.draw(
                            density = Density(1f, 1f),
                            layoutDirection = LayoutDirection.Ltr,
                            canvas = tileComposeCanvas,
                            size = Size(currentTileW.toFloat(), currentTileH.toFloat())
                        ) {
                            withTransform({
                                // Translated projection matrix: shift origin to (-tileLeftPx, -tileTopPx)
                                translate(
                                    left = -tileLeftPx.toFloat(),
                                    top = -tileTopPx.toFloat()
                                )
                                scale(
                                    scaleX = uniformScaleX,
                                    scaleY = uniformScaleY,
                                    pivot = Offset.Zero
                                )
                            }) {
                                drawArtboardForExport(
                                    artboard = artboard,
                                    config = exportConfig,
                                    transparentBackground = transparentBackground,
                                    tileClipRect = tileArtboardRect,
                                    renderContext = effectiveCtx
                                )
                            }
                        }

                        if (isCancelled()) {
                            throw kotlinx.coroutines.CancellationException("Export cancelled")
                        }

                        onTileRendered?.invoke(singleTileBuffer, tileLeftPx, tileTopPx, currentTileW, currentTileH)

                        srcRect.set(0, 0, currentTileW, currentTileH)
                        dstRect.set(tileLeftPx, tileTopPx, tileLeftPx + currentTileW, tileTopPx + currentTileH)
                        outputAndroidCanvas.drawBitmap(singleTileBuffer, srcRect, dstRect, copyPaint)

                        completedTiles++
                        onProgress?.invoke((completedTiles.toFloat() / totalTiles.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
        } catch (t: Throwable) {
            if (!outputBitmap.isRecycled) {
                outputBitmap.recycle()
            }
            throw t
        } finally {
            // Return the single tile buffer to the texture pool immediately after tiled export
            LayerBitmapCacheManager.offerToTexturePool(singleTileBuffer)
        }

        return outputBitmap
    }

    private fun renderArtboardSinglePass(
        artboard: ArtboardModel,
        colorProfile: ColorProfile,
        exportWidth: Int,
        exportHeight: Int,
        transparentBackground: Boolean,
        renderContext: CanvasRenderContext
    ): Bitmap {
        val abWidth = artboard.widthPx.coerceAtLeast(1)
        val abHeight = artboard.heightPx.coerceAtLeast(1)
        val uniformScaleX = exportWidth.toFloat() / abWidth.toFloat()
        val uniformScaleY = exportHeight.toFloat() / abHeight.toFloat()

        val exportConfig = CanvasConfig(
            widthPx = abWidth,
            heightPx = abHeight,
            colorProfile = colorProfile,
            gridEnabled = false,
            rulerEnabled = false
        )

        val bitmap = Bitmap.createBitmap(exportWidth, exportHeight, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
        val composeCanvas = Canvas(bitmap.asImageBitmap())
        val drawScope = CanvasDrawScope()

        CanvasRenderContextHolder.withContext(renderContext) {
            drawScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(exportWidth.toFloat(), exportHeight.toFloat())
            ) {
                withTransform({
                    scale(
                        scaleX = uniformScaleX,
                        scaleY = uniformScaleY,
                        pivot = Offset.Zero
                    )
                }) {
                    drawArtboardForExport(
                        artboard = artboard,
                        config = exportConfig,
                        transparentBackground = transparentBackground,
                        renderContext = renderContext
                    )
                }
            }
        }

        return bitmap
    }
}
