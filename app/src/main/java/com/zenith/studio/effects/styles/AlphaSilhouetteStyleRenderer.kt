package com.zenith.studio.effects.styles

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect as AndroidRect
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.BorderStrokeType
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.repository.AssetImportEngine
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * True Per-Pixel Alpha Silhouette Renderer for Transparent PNGs, 3D Icons & Cutouts.
 *
 * - Never draws a rectangular bounding-box stroke or rectangular shadow for [com.zenith.studio.data.models.LayerKind.IMAGE].
 * - Renders `OUTSIDE`, `CENTER`, and `INSIDE` borders strictly along the PNG's alpha contour.
 * - Renders Drop Shadows from the exact alpha channel (`src.a`) with padded offscreen bounds so
 *   blur halos are never clipped.
 * - Uses an LRU bitmap cache so active canvas rendering stays locked at 60–120 FPS without main-thread allocations.
 */
object AlphaSilhouetteStyleRenderer {

    private val contourBorderCache = object : LruCache<String, Bitmap>(24) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    fun clearCache() {
        synchronized(contourBorderCache) {
            contourBorderCache.evictAll()
        }
    }

    /**
     * Builds a 4x5 ColorMatrix that replaces RGB with [colorArgb] while scaling source Alpha by [alphaScale].
     */
    fun buildSilhouetteColorMatrix(colorArgb: Long, alphaScale: Float = 1f): ColorMatrix {
        val r = ((colorArgb shr 16) and 0xFFL).toFloat()
        val g = ((colorArgb shr 8) and 0xFFL).toFloat()
        val b = (colorArgb and 0xFFL).toFloat()
        return ColorMatrix(
            floatArrayOf(
                0f, 0f, 0f, 0f, r,
                0f, 0f, 0f, 0f, g,
                0f, 0f, 0f, 0f, b,
                0f, 0f, 0f, alphaScale.coerceIn(0f, 1f), 0f
            )
        )
    }

    /**
     * Renders an alpha-contour border (`OUTSIDE`, `CENTER`, or `INSIDE`) around the non-transparent
     * pixels of a transparent PNG / Web Icon layer.
     *
     * @param isPostFillPass `false` when called before the main image fill (draws outer contour),
     *                       `true` when called after the main image fill (draws inner contour).
     */
    fun drawImageAlphaContourBorder(
        drawScope: DrawScope,
        layer: LayerModel,
        bounds: Rect,
        item: BorderShadowItem,
        isPostFillPass: Boolean,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false
    ): Boolean {
        val srcBitmap = AssetImportEngine.getCachedBitmap(layer.imageUri) ?: return false
        if (srcBitmap.width <= 1 || srcBitmap.height <= 1) return false

        val placement = item.resolvedBorderPlacement()
        when (placement) {
            BorderStrokeType.OUTSIDE, BorderStrokeType.OUTER_BORDER -> {
                if (isPostFillPass) return true
            }
            BorderStrokeType.INSIDE, BorderStrokeType.INNER_BORDER, BorderStrokeType.INNER_STROKE -> {
                if (!isPostFillPass) return true
            }
            BorderStrokeType.CENTER, BorderStrokeType.OUTER_STROKE -> {
                // Pre-fill draws the outer half behind the PNG; post-fill draws the inner half on top of the PNG
            }
        }

        val effectiveStrokeWidth = when (placement) {
            BorderStrokeType.CENTER, BorderStrokeType.OUTER_STROKE -> (item.strokeWidth * 0.5f).coerceAtLeast(1f)
            else -> item.strokeWidth.coerceAtLeast(1f)
        }
        val modeTag = if (isPostFillPass) "INNER" else "OUTER"

        val maxDim = when {
            isLowRamMode -> 240
            isInteracting -> 280
            else -> 420
        }
        val geomW = bounds.width.coerceAtLeast(8f)
        val geomH = bounds.height.coerceAtLeast(8f)
        val scaleDown = min(1f, maxDim.toFloat() / max(geomW, geomH))
        val workW = (geomW * scaleDown).roundToInt().coerceIn(16, maxDim)
        val workH = (geomH * scaleDown).roundToInt().coerceIn(16, maxDim)
        val scaledRadius = (effectiveStrokeWidth * scaleDown).coerceIn(1f, 48f)
        val pad = if (isPostFillPass) 2 else (ceil(scaledRadius).toInt() + 4)

        val cacheKey = buildString {
            append(layer.imageUri.hashCode()).append('_')
            append(workW).append('x').append(workH).append('_')
            append(modeTag).append('_')
            append((scaledRadius * 2f).roundToInt()).append('_')
            append(item.strokeColorArgb).append('_')
            append(if (item.strokeUseGradient) item.strokeEndColorArgb else 0L).append('_')
            append(if (item.strokeUseGradient) item.strokeGradientAngle.roundToInt() else 0).append('_')
            append(if (item.strokeUseGradient) item.strokeGradientPattern.ordinal else 0).append('_')
            append(if (item.strokeUseGradient) item.strokeStops.hashCode() else 0).append('_')
            append(if (item.strokeUseGradient) (item.strokeGradientStartX * 100).roundToInt() else 0).append('_')
            append(if (item.strokeUseGradient) (item.strokeGradientStartY * 100).roundToInt() else 0).append('_')
            append(if (item.strokeUseGradient) (item.strokeGradientEndX * 100).roundToInt() else 0).append('_')
            append(if (item.strokeUseGradient) (item.strokeGradientEndY * 100).roundToInt() else 0)
        }

        val cached = synchronized(contourBorderCache) { contourBorderCache.get(cacheKey) }
        val contourBmp = if (cached != null && !cached.isRecycled) {
            cached
        } else {
            val built = if (isPostFillPass) {
                buildInnerAlphaContourBitmap(
                    srcBitmap = srcBitmap,
                    workW = workW,
                    workH = workH,
                    innerRadiusPx = scaledRadius,
                    strokeColorArgb = item.strokeColorArgb,
                    strokeEndColorArgb = item.strokeEndColorArgb,
                    useGradient = item.strokeUseGradient,
                    gradientAngleDeg = item.strokeGradientAngle,
                    gradientPattern = item.strokeGradientPattern,
                    stops = item.resolvedStrokeStops(),
                    startX = item.strokeGradientStartX,
                    startY = item.strokeGradientStartY,
                    endX = item.strokeGradientEndX,
                    endY = item.strokeGradientEndY
                )
            } else {
                buildOuterAlphaContourBitmap(
                    srcBitmap = srcBitmap,
                    workW = workW,
                    workH = workH,
                    pad = pad,
                    outerRadiusPx = scaledRadius,
                    strokeColorArgb = item.strokeColorArgb,
                    strokeEndColorArgb = item.strokeEndColorArgb,
                    useGradient = item.strokeUseGradient,
                    gradientAngleDeg = item.strokeGradientAngle,
                    gradientPattern = item.strokeGradientPattern,
                    stops = item.resolvedStrokeStops(),
                    startX = item.strokeGradientStartX,
                    startY = item.strokeGradientStartY,
                    endX = item.strokeGradientEndX,
                    endY = item.strokeGradientEndY
                )
            }
            synchronized(contourBorderCache) {
                contourBorderCache.put(cacheKey, built)
            }
            built
        }

        val baseAlpha = (item.strokeOpacity * layer.opacity).coerceIn(0f, 1f)
        val worldPadX = if (isPostFillPass) 0f else (pad.toFloat() / scaleDown)
        val worldPadY = if (isPostFillPass) 0f else (pad.toFloat() / scaleDown)

        drawScope.drawIntoCanvas { composeCanvas ->
            val dstRect = RectF(
                bounds.left - worldPadX + item.borderOffsetX,
                bounds.top - worldPadY + item.borderOffsetY,
                bounds.right + worldPadX + item.borderOffsetX,
                bounds.bottom + worldPadY + item.borderOffsetY
            )
            val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (baseAlpha * 255f).roundToInt().coerceIn(0, 255)
            }
            composeCanvas.nativeCanvas.drawBitmap(contourBmp, null, dstRect, drawPaint)
        }
        return true
    }

    private fun buildOuterAlphaContourBitmap(
        srcBitmap: Bitmap,
        workW: Int,
        workH: Int,
        pad: Int,
        outerRadiusPx: Float,
        strokeColorArgb: Long,
        strokeEndColorArgb: Long,
        useGradient: Boolean,
        gradientAngleDeg: Float,
        gradientPattern: com.zenith.studio.data.models.GradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
        stops: List<com.zenith.studio.data.models.GradientStop> = emptyList(),
        startX: Float = 0.15f,
        startY: Float = 0.15f,
        endX: Float = 0.85f,
        endY: Float = 0.85f
    ): Bitmap {
        val totalW = workW + pad * 2
        val totalH = workH + pad * 2
        val outBmp = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(outBmp)

        val whiteSilhouettePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildSilhouetteColorMatrix(0xFFFFFFFFL, 1f))
        }

        val srcRect = AndroidRect(0, 0, srcBitmap.width, srcBitmap.height)
        val dstRect = RectF()

        // Multi-ring radial stamping produces a smooth Euclidean distance dilation around every alpha pixel
        val ringSteps = max(1, ceil(outerRadiusPx / 2.2f).toInt())
        val angleSamples = if (outerRadiusPx > 8f) 24 else 16
        for (ring in 1..ringSteps) {
            val r = (outerRadiusPx * ring) / ringSteps.toFloat()
            for (i in 0 until angleSamples) {
                val theta = (2.0 * Math.PI * i) / angleSamples
                val ox = pad + (cos(theta) * r).toFloat()
                val oy = pad + (sin(theta) * r).toFloat()
                dstRect.set(ox, oy, ox + workW, oy + workH)
                canvas.drawBitmap(srcBitmap, srcRect, dstRect, whiteSilhouettePaint)
            }
        }

        // Fill center silhouette so the outer contour forms a continuous solid base behind the PNG
        dstRect.set(pad.toFloat(), pad.toFloat(), (pad + workW).toFloat(), (pad + workH).toFloat())
        canvas.drawBitmap(srcBitmap, srcRect, dstRect, whiteSilhouettePaint)

        // Apply color or gradient tint strictly inside the dilated alpha mask via SRC_IN
        applyColorOrGradientTintSrcIn(
            canvas = canvas,
            width = totalW,
            height = totalH,
            startColorArgb = strokeColorArgb,
            endColorArgb = strokeEndColorArgb,
            useGradient = useGradient,
            gradientAngleDeg = gradientAngleDeg,
            gradientPattern = gradientPattern,
            stops = stops,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY
        )
        return outBmp
    }

    private fun buildInnerAlphaContourBitmap(
        srcBitmap: Bitmap,
        workW: Int,
        workH: Int,
        innerRadiusPx: Float,
        strokeColorArgb: Long,
        strokeEndColorArgb: Long,
        useGradient: Boolean,
        gradientAngleDeg: Float,
        gradientPattern: com.zenith.studio.data.models.GradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
        stops: List<com.zenith.studio.data.models.GradientStop> = emptyList(),
        startX: Float = 0.15f,
        startY: Float = 0.15f,
        endX: Float = 0.85f,
        endY: Float = 0.85f
    ): Bitmap {
        val outBmp = Bitmap.createBitmap(workW, workH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(outBmp)
        val srcRect = AndroidRect(0, 0, srcBitmap.width, srcBitmap.height)
        val dstRect = RectF(0f, 0f, workW.toFloat(), workH.toFloat())

        // 1. Start with the exact source alpha mask
        val whiteSilhouettePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildSilhouetteColorMatrix(0xFFFFFFFFL, 1f))
        }
        canvas.drawBitmap(srcBitmap, srcRect, dstRect, whiteSilhouettePaint)

        // 2. Build eroded interior mask via pooled bitmap to avoid per-pass heap churn
        val erodedBmp = com.zenith.studio.effects.memory.TexturePool.acquireBitmap(workW, workH, Bitmap.Config.ARGB_8888)
        try {
            erodedBmp.eraseColor(android.graphics.Color.TRANSPARENT)
            val erodedCanvas = AndroidCanvas(erodedBmp)
            erodedCanvas.drawBitmap(srcBitmap, srcRect, dstRect, whiteSilhouettePaint)

            val dstInPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            val angleSamples = 16
            val shiftedRect = RectF()
            for (i in 0 until angleSamples) {
                val theta = (2.0 * Math.PI * i) / angleSamples
                val ox = (cos(theta) * innerRadiusPx).toFloat()
                val oy = (sin(theta) * innerRadiusPx).toFloat()
                shiftedRect.set(ox, oy, ox + workW, oy + workH)
                erodedCanvas.drawBitmap(srcBitmap, srcRect, shiftedRect, dstInPaint)
            }

            // 3. Punch out the eroded interior from the source silhouette (DST_OUT) to leave only the inner border ring
            val dstOutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            }
            canvas.drawBitmap(erodedBmp, 0f, 0f, dstOutPaint)
        } finally {
            com.zenith.studio.effects.memory.TexturePool.releaseBitmap(erodedBmp)
        }

        // 4. Tint the inner contour ring with the border color/gradient via SRC_IN
        applyColorOrGradientTintSrcIn(
            canvas = canvas,
            width = workW,
            height = workH,
            startColorArgb = strokeColorArgb,
            endColorArgb = strokeEndColorArgb,
            useGradient = useGradient,
            gradientAngleDeg = gradientAngleDeg,
            gradientPattern = gradientPattern,
            stops = stops,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY
        )
        return outBmp
    }

    private fun applyColorOrGradientTintSrcIn(
        canvas: AndroidCanvas,
        width: Int,
        height: Int,
        startColorArgb: Long,
        endColorArgb: Long,
        useGradient: Boolean,
        gradientAngleDeg: Float,
        gradientPattern: com.zenith.studio.data.models.GradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
        stops: List<com.zenith.studio.data.models.GradientStop> = emptyList(),
        startX: Float = 0.15f,
        startY: Float = 0.15f,
        endX: Float = 0.85f,
        endY: Float = 0.85f
    ) {
        val wf = width.coerceAtLeast(1).toFloat()
        val hf = height.coerceAtLeast(1).toFloat()
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            style = Paint.Style.FILL
            if (useGradient) {
                color = android.graphics.Color.WHITE
                shader = LayerStyleEngine.buildNativeGradientShader(
                    bounds = androidx.compose.ui.geometry.Rect(0f, 0f, wf, hf),
                    startArgb = startColorArgb,
                    endArgb = endColorArgb,
                    angleDeg = gradientAngleDeg,
                    alpha = 1f,
                    pattern = gradientPattern,
                    stops = stops,
                    startX = startX,
                    startY = startY,
                    endX = endX,
                    endY = endY
                )
            } else {
                color = (startColorArgb or 0xFF000000L).toInt()
            }
        }
        canvas.drawRect(0f, 0f, wf, hf, tintPaint)
    }

    /**
     * Renders a standalone padded alpha-silhouette drop shadow bitmap for unit tests and direct callers.
     */
    fun renderPaddedAlphaDropShadowBitmap(
        sourceBitmap: Bitmap,
        shadowColorArgb: Long,
        shadowOpacity: Float,
        blurRadiusPx: Float
    ): Bitmap {
        val pad = ceil(blurRadiusPx.coerceAtLeast(1f) * 2f).toInt() + 4
        val outW = sourceBitmap.width + pad * 2
        val outH = sourceBitmap.height + pad * 2
        val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(outBmp)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildSilhouetteColorMatrix(shadowColorArgb, shadowOpacity))
            if (blurRadiusPx > 0.5f) {
                maskFilter = BlurMaskFilter(blurRadiusPx, BlurMaskFilter.Blur.NORMAL)
            }
        }
        canvas.drawBitmap(sourceBitmap, pad.toFloat(), pad.toFloat(), shadowPaint)
        return outBmp
    }
}
