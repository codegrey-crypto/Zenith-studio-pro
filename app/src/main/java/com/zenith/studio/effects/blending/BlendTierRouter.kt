package com.zenith.studio.effects.blending

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.graphics.RectF
import android.os.Build
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Hardware-Tiered Blending Router.
 *
 * - **Tier 1 / Tier 2 (Fast Path)**: Uses Android API 29+ native Skia `android.graphics.BlendMode`
 *   (or GLES/ROP fixed-function modes) inside a tight ROI-clamped `saveLayer` when `fillOpacity == 1f`
 *   and the blend mode is natively exact on the current Android API level.
 * - **Tier 3 (Pixel-Exact Custom Path)**: For Photoshop extended modes (`Vivid Light`, `Linear Light`,
 *   `Pin Light`, `Hard Mix`, `Linear Burn`, `Subtract`, `Divide`, `Dissolve`, `Darker/Lighter Color`,
 *   `Plus Darker`), Special-8 modes with `fillOpacity < 1f`, or API < 29 `MULTIPLY` (avoiding
 *   Android's legacy `PorterDuff.Mode.MULTIPLY` -> `kModulate` trap), renders tightly bounded source
 *   and backdrop ROIs from [TexturePool] and composites via [CpuBlendEngine] (or AGSL where available).
 */
object BlendTierRouter {

    enum class ExecutionPath {
        NATIVE_SKIA_FAST_PATH,
        CUSTOM_ROI_EXACT_PATH
    }

    fun selectExecutionPath(mode: LayerBlendMode, fillOpacity: Float): ExecutionPath {
        return if (mode.requiresCustomBlendEngine(fillOpacity)) {
            ExecutionPath.CUSTOM_ROI_EXACT_PATH
        } else {
            ExecutionPath.NATIVE_SKIA_FAST_PATH
        }
    }

    /**
     * Computes a tight ROI rect clamped to `[0, artboardWidth] x [0, artboardHeight]` so
     * `saveLayer` and offscreen compositing NEVER allocate full-artboard buffers for small layers.
     */
    fun clampTightRoi(
        layerBounds: Rect,
        artboardWidth: Float,
        artboardHeight: Float,
        haloPadPx: Float = 8f
    ): Rect {
        val left = floor((layerBounds.left - haloPadPx).coerceAtLeast(0f))
        val top = floor((layerBounds.top - haloPadPx).coerceAtLeast(0f))
        val right = ceil((layerBounds.right + haloPadPx).coerceAtMost(artboardWidth))
        val bottom = ceil((layerBounds.bottom + haloPadPx).coerceAtMost(artboardHeight))
        return Rect(
            left = left,
            top = top,
            right = right.coerceAtLeast(left + 1f),
            bottom = bottom.coerceAtLeast(top + 1f)
        )
    }

    /**
     * Composites a custom-blended layer over [drawBackdrop] within the tight [roi] using pooled
     * buffers from [TexturePool] and [CpuBlendEngine.compositeBitmapsInPlace].
     */
    fun DrawScope.compositeTightRoiCustomBlend(
        roi: Rect,
        mode: LayerBlendMode,
        layerOpacity: Float,
        fillOpacity: Float,
        maxDimensionPx: Int = 1024,
        drawBackdrop: DrawScope.() -> Unit,
        drawSource: DrawScope.() -> Unit
    ) {
        val roiW = roi.width.coerceAtLeast(1f)
        val roiH = roi.height.coerceAtLeast(1f)
        val longest = maxOf(roiW, roiH)
        val scale = if (longest > maxDimensionPx) (maxDimensionPx / longest).coerceIn(0.25f, 1f) else 1f
        val bufW = (roiW * scale).roundToInt().coerceIn(1, maxDimensionPx)
        val bufH = (roiH * scale).roundToInt().coerceIn(1, maxDimensionPx)

        val backdropBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
        val sourceBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
        try {
            backdropBmp.eraseColor(android.graphics.Color.TRANSPARENT)
            sourceBmp.eraseColor(android.graphics.Color.TRANSPARENT)

            val subScope = CanvasDrawScope()
            // 1. Capture tight backdrop ROI
            subScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = Canvas(backdropBmp.asImageBitmap()),
                size = androidx.compose.ui.geometry.Size(bufW.toFloat(), bufH.toFloat())
            ) {
                withTransform({
                    scale(scaleX = scale, scaleY = scale, pivot = androidx.compose.ui.geometry.Offset.Zero)
                    translate(left = -roi.left, top = -roi.top)
                }) {
                    drawBackdrop()
                }
            }

            // 2. Capture tight source ROI
            subScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = Canvas(sourceBmp.asImageBitmap()),
                size = androidx.compose.ui.geometry.Size(bufW.toFloat(), bufH.toFloat())
            ) {
                withTransform({
                    scale(scaleX = scale, scaleY = scale, pivot = androidx.compose.ui.geometry.Offset.Zero)
                    translate(left = -roi.left, top = -roi.top)
                }) {
                    drawSource()
                }
            }

            // 3. Exact W3C / Photoshop / Special-8 pixel blend in-place into backdropBmp
            CpuBlendEngine.compositeBitmapsInPlace(
                backdropBitmap = backdropBmp,
                sourceBitmap = sourceBmp,
                mode = mode,
                layerOpacity = layerOpacity,
                fillOpacity = fillOpacity
            )

            // 4. Replace ROI on destination canvas with SRC mode so pre-blended backdrop isn't double-composited
            val srcRect = AndroidRect(0, 0, bufW, bufH)
            val dstRect = RectF(roi.left, roi.top, roi.right, roi.bottom)
            val blitPaint = Paint(Paint.FILTER_BITMAP_FLAG)
            drawContext.canvas.nativeCanvas.drawBitmap(backdropBmp, srcRect, dstRect, blitPaint)
        } finally {
            TexturePool.releaseBitmap(sourceBmp)
            TexturePool.releaseBitmap(backdropBmp)
        }
    }

    /**
     * Configures a reusable Android [Paint] for Tier 1/2 native blending on API 29+ (or safe
     * Porter-Duff on API < 29).
     */
    fun configureNativeBlendPaint(
        paint: Paint,
        mode: LayerBlendMode,
        opacity: Float = 1f
    ): Paint {
        paint.reset()
        paint.isAntiAlias = true
        paint.isFilterBitmap = true
        paint.alpha = (opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            mode.applyToAndroidPaint(paint)
        } else {
            mode.applyToAndroidPaint(paint)
        }
        return paint
    }
}
