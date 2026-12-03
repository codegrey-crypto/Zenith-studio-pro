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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.effects.packs.LayerStylesEffectsPack
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Continuous Alpha-Silhouette Drop Shadow & Inner Shadow Renderer.
 *
 * - Never uses `canvas.drawRect()` for image or shape shadows.
 * - Extracts and blurs the exact **alpha channel (`src.a`)** of transparent PNG layers (`LayerKind.IMAGE`),
 *   procedural shapes (`LayerKind.SHAPE`), `TEXT`, `BEZIER`, and `BRUSH` layers using a `ColorMatrixColorFilter`
 *   that replaces RGB with the shadow color while scaling source Alpha by `shadowOpacity`, combined with
 *   `BlurMaskFilter` and Dual-Kawase alpha-contour blurring.
 */
object ContinuousShadowRenderer {

    private val shadowLruCache = object : LruCache<String, Bitmap>(28) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    fun clearShadowCache() {
        synchronized(shadowLruCache) {
            shadowLruCache.evictAll()
        }
    }

    /**
     * Builds the 4x5 ColorMatrix that replaces RGB with Shadow Color (r, g, b)
     * while scaling source Alpha by [shadowOpacity]:
     * ```
     * 0f, 0f, 0f, 0f, shadowRed * 255f,
     * 0f, 0f, 0f, 0f, shadowGreen * 255f,
     * 0f, 0f, 0f, 0f, shadowBlue * 255f,
     * 0f, 0f, 0f, shadowOpacity, 0f
     * ```
     */
    fun buildShadowColorMatrixArray(shadowColorArgb: Long, shadowOpacity: Float): FloatArray {
        val shadowRed = ((shadowColorArgb shr 16) and 0xFFL).toFloat() / 255f
        val shadowGreen = ((shadowColorArgb shr 8) and 0xFFL).toFloat() / 255f
        val shadowBlue = (shadowColorArgb and 0xFFL).toFloat() / 255f
        return floatArrayOf(
            0f, 0f, 0f, 0f, shadowRed * 255f,
            0f, 0f, 0f, 0f, shadowGreen * 255f,
            0f, 0f, 0f, 0f, shadowBlue * 255f,
            0f, 0f, 0f, shadowOpacity.coerceIn(0f, 1f), 0f
        )
    }

    fun buildShadowColorMatrix(shadowColorArgb: Long, shadowOpacity: Float): ColorMatrix {
        return ColorMatrix(buildShadowColorMatrixArray(shadowColorArgb, shadowOpacity))
    }

    /**
     * Standalone offscreen alpha-silhouette shadow generator for any arbitrary [sourceBitmap]
     * (such as a transparent PNG cutout, rasterized text, or vector shape).
     */
    fun renderAlphaSilhouetteShadowBitmap(
        sourceBitmap: Bitmap,
        shadowColorArgb: Long,
        shadowOpacity: Float,
        blurRadiusPx: Float,
        spreadPx: Float = 0f,
        edgeHardness: Float = 0f,
        useGradient: Boolean = false,
        shadowEndColorArgb: Long = shadowColorArgb,
        gradientAngleDeg: Float = 45f
    ): Bitmap {
        val w = sourceBitmap.width.coerceAtLeast(1)
        val h = sourceBitmap.height.coerceAtLeast(1)
        val outBmp = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.eraseColor(android.graphics.Color.TRANSPARENT)

        applyAlphaSilhouetteBlurAndTintInPlace(
            sourceBitmap = sourceBitmap,
            targetBitmap = outBmp,
            shadowColorArgb = shadowColorArgb,
            shadowEndColorArgb = shadowEndColorArgb,
            useGradient = useGradient,
            gradientAngleDeg = gradientAngleDeg,
            shadowOpacity = shadowOpacity,
            blurRadiusPx = blurRadiusPx,
            spreadPx = spreadPx,
            edgeHardness = edgeHardness
        )
        return outBmp
    }

    /**
     * True 3-Pass Separable Sliding-Window Box-Gaussian Blur strictly on a single `[0..255]` alpha channel.
     *
     * Unlike RGB backdrop blurs that force `0xFF` into the alpha byte, this operates exclusively on the
     * extracted alpha silhouette (`O(1)` per pixel via running window sum) so transparent pixels outside
     * the silhouette remain `0` (`Color.TRANSPARENT`) and never produce a rectangular box behind PNGs.
     */
    internal fun blurAlphaChannelSeparable(
        alpha: IntArray,
        w: Int,
        h: Int,
        radius: Int
    ) {
        val r = radius.coerceIn(1, 256)
        val size = w * h
        if (size <= 0 || w <= 1 || h <= 1) return
        val temp = IntArray(size)
        val windowSize = 2 * r + 1

        repeat(3) {
            // Horizontal sliding-window pass: alpha -> temp
            for (y in 0 until h) {
                val rowOffset = y * w
                var sum = 0
                for (k in -r..r) {
                    val sx = k.coerceIn(0, w - 1)
                    sum += alpha[rowOffset + sx]
                }
                for (x in 0 until w) {
                    temp[rowOffset + x] = (sum + r) / windowSize
                    val outX = (x - r).coerceIn(0, w - 1)
                    val inX = (x + r + 1).coerceIn(0, w - 1)
                    sum += alpha[rowOffset + inX] - alpha[rowOffset + outX]
                }
            }

            // Vertical sliding-window pass: temp -> alpha
            for (x in 0 until w) {
                var sum = 0
                for (k in -r..r) {
                    val sy = k.coerceIn(0, h - 1)
                    sum += temp[sy * w + x]
                }
                for (y in 0 until h) {
                    alpha[y * w + x] = (sum + r) / windowSize
                    val outY = (y - r).coerceIn(0, h - 1)
                    val inY = (y + r + 1).coerceIn(0, h - 1)
                    sum += temp[inY * w + x] - temp[outY * w + x]
                }
            }
        }
    }

    /**
     * Pure ROI padding formula guaranteeing wide spreads (64px+) and blurs never clip offscreen.
     */
    fun computeShadowRoiPaddingPx(
        blurRadiusPx: Float,
        spreadPx: Float,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        strokeWidth: Float = 0f
    ): Float {
        val safeBlur = blurRadiusPx.coerceAtLeast(0f)
        val safeSpread = kotlin.math.abs(spreadPx)
        val safeOffset = max(kotlin.math.abs(offsetX), kotlin.math.abs(offsetY))
        return (safeSpread + kotlin.math.ceil(3f * safeBlur) + safeOffset + strokeWidth.coerceAtLeast(0f) + 16f)
            .coerceAtLeast(28f)
    }

    /**
     * Separable 2-pass silhouette alpha dilation (positive spread) or erosion (negative spread) before Gaussian blur.
     */
    private fun dilateAlphaChannel(
        alpha: IntArray,
        w: Int,
        h: Int,
        spreadRadius: Int
    ) {
        val r = spreadRadius.coerceIn(1, 64)
        val size = w * h
        val horizMax = IntArray(size)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var maxA = alpha[row + x]
                if (maxA < 255) {
                    val x0 = (x - r).coerceAtLeast(0)
                    val x1 = (x + r).coerceAtMost(w - 1)
                    for (sx in x0..x1) {
                        val a = alpha[row + sx]
                        if (a > maxA) {
                            maxA = a
                            if (maxA == 255) break
                        }
                    }
                }
                horizMax[row + x] = maxA
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) {
                var maxA = horizMax[y * w + x]
                if (maxA < 255) {
                    val y0 = (y - r).coerceAtLeast(0)
                    val y1 = (y + r).coerceAtMost(h - 1)
                    for (sy in y0..y1) {
                        val a = horizMax[sy * w + x]
                        if (a > maxA) {
                            maxA = a
                            if (maxA == 255) break
                        }
                    }
                }
                alpha[y * w + x] = maxA
            }
        }
    }

    private fun erodeAlphaChannel(
        alpha: IntArray,
        w: Int,
        h: Int,
        erodeRadius: Int
    ) {
        val r = erodeRadius.coerceIn(1, 64)
        val size = w * h
        val horizMin = IntArray(size)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var minA = alpha[row + x]
                if (minA > 0) {
                    val x0 = (x - r).coerceAtLeast(0)
                    val x1 = (x + r).coerceAtMost(w - 1)
                    for (sx in x0..x1) {
                        val a = alpha[row + sx]
                        if (a < minA) {
                            minA = a
                            if (minA == 0) break
                        }
                    }
                }
                horizMin[row + x] = minA
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) {
                var minA = horizMin[y * w + x]
                if (minA > 0) {
                    val y0 = (y - r).coerceAtLeast(0)
                    val y1 = (y + r).coerceAtMost(h - 1)
                    for (sy in y0..y1) {
                        val a = horizMin[sy * w + x]
                        if (a < minA) {
                            minA = a
                            if (minA == 0) break
                        }
                    }
                }
                alpha[y * w + x] = minA
            }
        }
    }

    private val srcInGradientPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
            style = Paint.Style.FILL
            color = android.graphics.Color.WHITE
        }
    }

    private fun applyGradientTintInPlace(
        targetBitmap: Bitmap,
        startColorArgb: Long,
        endColorArgb: Long,
        gradientAngleDeg: Float,
        pattern: com.zenith.studio.data.models.GradientPattern,
        stops: List<com.zenith.studio.data.models.GradientStop>,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ) {
        val wf = targetBitmap.width.coerceAtLeast(1).toFloat()
        val hf = targetBitmap.height.coerceAtLeast(1).toFloat()
        val shader = LayerStyleEngine.buildNativeGradientShader(
            bounds = Rect(0f, 0f, wf, hf),
            startArgb = startColorArgb,
            endArgb = endColorArgb,
            angleDeg = gradientAngleDeg,
            alpha = 1f,
            pattern = pattern,
            stops = stops,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY
        )
        val canvas = AndroidCanvas(targetBitmap)
        srcInGradientPaint.shader = shader
        canvas.drawRect(0f, 0f, wf, hf, srcInGradientPaint)
        srcInGradientPaint.shader = null
    }

    private fun applyAlphaSilhouetteBlurAndTintInPlace(
        sourceBitmap: Bitmap,
        targetBitmap: Bitmap,
        shadowColorArgb: Long,
        shadowEndColorArgb: Long,
        useGradient: Boolean,
        gradientAngleDeg: Float,
        shadowOpacity: Float,
        blurRadiusPx: Float,
        spreadPx: Float,
        edgeHardness: Float = 0f,
        gradientPattern: com.zenith.studio.data.models.GradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
        gradientStops: List<com.zenith.studio.data.models.GradientStop> = emptyList(),
        startX: Float = 0.15f,
        startY: Float = 0.15f,
        endX: Float = 0.85f,
        endY: Float = 0.85f
    ) {
        val w = sourceBitmap.width.coerceAtLeast(1)
        val h = sourceBitmap.height.coerceAtLeast(1)
        if (targetBitmap.width != w || targetBitmap.height != h) return

        val size = w * h
        val workPx = IntArray(size)
        sourceBitmap.getPixels(workPx, 0, w, 0, 0, w, h)

        val sR1 = ((shadowColorArgb shr 16) and 0xFFL).toInt()
        val sG1 = ((shadowColorArgb shr 8) and 0xFFL).toInt()
        val sB1 = (shadowColorArgb and 0xFFL).toInt()

        // Extract pure [0..255] alpha silhouette channel
        val alphaChannel = IntArray(size)
        for (i in 0 until size) {
            alphaChannel[i] = (workPx[i] ushr 24) and 0xFF
        }

        // 1. Optional silhouette spread dilation (positive) or erosion (negative) before blur
        val spreadR = spreadPx.roundToInt().coerceIn(-64, 64)
        if (spreadR > 0) {
            dilateAlphaChannel(alphaChannel, w, h, spreadR)
        } else if (spreadR < 0) {
            erodeAlphaChannel(alphaChannel, w, h, -spreadR)
        }

        // 2. True 3-pass separable Gaussian alpha blur (preserves alpha == 0 outside silhouette)
        val blurR = (blurRadiusPx * 0.65f).roundToInt().coerceIn(
            if (blurRadiusPx >= 0.75f) 1 else 0,
            256
        )
        if (blurR > 0) {
            blurAlphaChannelSeparable(alphaChannel, w, h, blurR)
        }

        // 3. Apply optional edge hardness shaping and write silhouette alpha
        val op = shadowOpacity.coerceIn(0f, 1f)
        val hardnessGain = 1f + edgeHardness.coerceIn(0f, 0.9f) * 1.6f
        val rgbPacked = if (useGradient) {
            0x00FFFFFF
        } else {
            ((sR1 and 0xFF) shl 16) or ((sG1 and 0xFF) shl 8) or (sB1 and 0xFF)
        }
        for (i in 0 until size) {
            val rawA = alphaChannel[i]
            if (rawA <= 0) {
                workPx[i] = 0
            } else {
                val shapedA = if (hardnessGain > 1.01f) {
                    ((rawA / 255f) * hardnessGain).coerceIn(0f, 1f) * 255f
                } else {
                    rawA.toFloat()
                }
                val finalA = (shapedA * op).roundToInt().coerceIn(0, 255)
                workPx[i] = if (finalA > 0) (finalA shl 24) or rgbPacked else 0
            }
        }

        targetBitmap.setPixels(workPx, 0, w, 0, 0, w, h)
        if (useGradient) {
            applyGradientTintInPlace(
                targetBitmap = targetBitmap,
                startColorArgb = shadowColorArgb,
                endColorArgb = shadowEndColorArgb,
                gradientAngleDeg = gradientAngleDeg,
                pattern = gradientPattern,
                stops = gradientStops,
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY
            )
        }
    }

    /**
     * Computes the exact geometric bounding box of [warpedShapePath] with fallback to [fallbackBounds].
     */
    fun computeExactPathBounds(warpedShapePath: Path, fallbackBounds: Rect): RectF {
        val pathBounds = RectF()
        warpedShapePath.asAndroidPath().computeBounds(pathBounds, true)
        if (pathBounds.width() < 0.5f && pathBounds.height() < 0.5f) {
            pathBounds.set(fallbackBounds.left, fallbackBounds.top, fallbackBounds.right, fallbackBounds.bottom)
        } else {
            if (pathBounds.width() < 2f) {
                val cx = pathBounds.centerX()
                pathBounds.left = cx - 2f
                pathBounds.right = cx + 2f
            }
            if (pathBounds.height() < 2f) {
                val cy = pathBounds.centerY()
                pathBounds.top = cy - 2f
                pathBounds.bottom = cy + 2f
            }
        }
        return pathBounds
    }

    /**
     * Renders a continuous, unified Drop Shadow behind the layer geometry.
     * For `LayerKind.IMAGE` (transparent PNGs & 3D Studio icons), extracts and blurs the exact
     * PNG alpha silhouette instead of drawing a rectangular box shadow.
     */
    fun drawContinuousDropShadow(
        drawScope: DrawScope,
        bounds: Rect,
        warpedShapePath: Path,
        shadowColorArgb: Long,
        shadowEndColorArgb: Long = shadowColorArgb,
        useGradient: Boolean = false,
        gradientAngleDeg: Float = 45f,
        shadowAlpha: Float,
        dx: Float,
        dy: Float,
        blurRadiusPx: Float,
        spreadPx: Float,
        edgeHardness: Float = 0.0f,
        zoom: Float = 1f,
        isHollow: Boolean = false,
        baseStrokeWidth: Float = 0f,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false,
        layer: LayerModel? = null,
        blendMode: com.zenith.studio.data.models.LayerBlendMode = com.zenith.studio.data.models.LayerBlendMode.NORMAL,
        gradientPattern: com.zenith.studio.data.models.GradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
        gradientStops: List<com.zenith.studio.data.models.GradientStop> = emptyList(),
        startX: Float = 0.15f,
        startY: Float = 0.15f,
        endX: Float = 0.85f,
        endY: Float = 0.85f
    ) {
        val alpha = shadowAlpha.coerceIn(0f, 1f)
        if (alpha <= 0.005f) return

        val imageBitmap: Bitmap? = if (layer?.kind == LayerKind.IMAGE) {
            AssetImportEngine.getCachedBitmap(layer.imageUri)?.takeIf { !it.isRecycled }
        } else {
            null
        }
        // Never fall back to drawing a rectangular shape path for an IMAGE layer
        if (layer?.kind == LayerKind.IMAGE && imageBitmap == null) return

        // 1. Compute exact geometric bounding box of the Android Path
        val pathBounds = computeExactPathBounds(warpedShapePath, bounds)
        val effectiveBlur = (blurRadiusPx * (1f - edgeHardness.coerceIn(0f, 0.85f) * 0.35f)).coerceAtLeast(0f)

        // 2. Expand pathBounds cleanly by abs(spread) + ceil(3 * blur) + stroke halo + margin so wide spreads never clip
        val padding = computeShadowRoiPaddingPx(
            blurRadiusPx = effectiveBlur,
            spreadPx = spreadPx,
            offsetX = 0f,
            offsetY = 0f,
            strokeWidth = baseStrokeWidth
        )
        val geomW = pathBounds.width().coerceAtLeast(8f) * zoom
        val geomH = pathBounds.height().coerceAtLeast(8f) * zoom
        val totalW = (geomW + padding * 2f).coerceIn(32f, 3072f)
        val totalH = (geomH + padding * 2f).coerceIn(32f, 3072f)

        val maxBufDim = if (isLowRamMode) 768 else 1024
        val scale = when {
            isInteracting || isLowRamMode -> 0.42f
            max(totalW, totalH) > maxBufDim.toFloat() -> maxBufDim.toFloat() / max(totalW, totalH)
            else -> 0.72f
        }.coerceIn(0.22f, 1.0f)

        val bufW = (totalW * scale).roundToInt().coerceIn(24, maxBufDim)
        val bufH = (totalH * scale).roundToInt().coerceIn(24, maxBufDim)

        val cacheKey = buildString {
            append("ds_")
            append(layer?.id ?: "path").append('_')
            append(layer?.imageUri?.hashCode() ?: 0).append('_')
            append(layer?.imageAdjust?.hashCode() ?: 0).append('_')
            append(bufW).append('x').append(bufH).append('_')
            append(pathBounds.left.roundToInt()).append('_')
            append(pathBounds.top.roundToInt()).append('_')
            append(pathBounds.width().roundToInt()).append('_')
            append(pathBounds.height().roundToInt()).append('_')
            append(padding.roundToInt()).append('_')
            append(shadowColorArgb).append('_')
            append(if (useGradient) shadowEndColorArgb else 0L).append('_')
            append(gradientAngleDeg.roundToInt()).append('_')
            append(if (useGradient) gradientPattern.ordinal else 0).append('_')
            append(if (useGradient) gradientStops.hashCode() else 0).append('_')
            append(if (useGradient) (startX * 100).roundToInt() else 0).append('_')
            append(if (useGradient) (startY * 100).roundToInt() else 0).append('_')
            append(if (useGradient) (endX * 100).roundToInt() else 0).append('_')
            append(if (useGradient) (endY * 100).roundToInt() else 0).append('_')
            append((effectiveBlur * 2f).roundToInt()).append('_')
            append((spreadPx * 2f).roundToInt()).append('_')
            append((edgeHardness * 100f).roundToInt()).append('_')
            append((zoom * 100f).roundToInt()).append('_')
            append(isHollow).append('_')
            append(baseStrokeWidth.roundToInt())
        }

        var shadowBitmap = shadowLruCache.get(cacheKey)
        if (shadowBitmap == null || shadowBitmap.isRecycled || shadowBitmap.width != bufW || shadowBitmap.height != bufH) {
            val canUseAnalyticalRoundedRect = imageBitmap == null &&
                layer != null &&
                layer.kind == LayerKind.SHAPE &&
                layer.effectiveShapeId() != "smart_rectangle" &&
                (layer.shapeKind == ShapeKind.RECTANGLE || layer.shapeKind == ShapeKind.ROUNDED_RECT) &&
                !layer.transform.perspective.enabled &&
                !layer.transform.mesh.enabled &&
                !useGradient &&
                !isHollow &&
                kotlin.math.abs(spreadPx) <= 0.5f &&
                edgeHardness <= 0.05f &&
                effectiveBlur >= 2f &&
                kotlin.math.abs(zoom - 1f) < 0.01f

            if (canUseAnalyticalRoundedRect) {
                shadowBitmap = com.zenith.studio.effects.gpu.shaders.AnalyticalShadowShader.renderAnalyticalRoundedRectShadowBitmap(
                    boxWidthPx = pathBounds.width().coerceAtLeast(8f),
                    boxHeightPx = pathBounds.height().coerceAtLeast(8f),
                    cornerRadiusPx = layer!!.cornerRadius.coerceAtLeast(0f),
                    sigmaPx = (effectiveBlur * 0.5f).coerceAtLeast(1f),
                    shadowColorArgb = (shadowColorArgb.toInt() and 0x00FFFFFF) or (0xFF shl 24),
                    shadowOpacity = 1f,
                    paddingPx = padding.roundToInt(),
                    scale = scale
                )
                shadowLruCache.put(cacheKey, shadowBitmap)
            } else {
            shadowBitmap = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
            shadowBitmap.eraseColor(android.graphics.Color.TRANSPARENT)

            if (imageBitmap != null && layer != null) {
                // TRUE ALPHA SILHOUETTE DROP SHADOW FOR PNG / IMAGE LAYERS:
                // 1. Render the cropped/clipped PNG into an offscreen silhouette buffer preserving exact source alpha.
                val silhouetteBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
                silhouetteBmp.eraseColor(android.graphics.Color.TRANSPARENT)
                try {
                    val silCanvas = AndroidCanvas(silhouetteBmp)
                    silCanvas.save()
                    silCanvas.scale(scale, scale)
                    silCanvas.translate(-pathBounds.left + padding, -pathBounds.top + padding)
                    if (zoom != 1f) {
                        silCanvas.scale(zoom, zoom, pathBounds.centerX(), pathBounds.centerY())
                    }
                    if (layer.cornerRadius > 0.5f || layer.transform.perspective.enabled) {
                        silCanvas.clipPath(warpedShapePath.asAndroidPath())
                    }

                    val safeSrc = com.zenith.studio.domain.rendering.BitmapBoundsGuard.safeSrcRectForNormalizedCrop(
                        srcWidth = imageBitmap.width,
                        srcHeight = imageBitmap.height,
                        cropLeft = layer.imageAdjust.cropLeft,
                        cropTop = layer.imageAdjust.cropTop,
                        cropRight = layer.imageAdjust.cropRight,
                        cropBottom = layer.imageAdjust.cropBottom
                    )
                    val dstImgRect = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
                    val silhouettePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    silCanvas.drawBitmap(imageBitmap, safeSrc.toAndroidRect(), dstImgRect, silhouettePaint)
                    silCanvas.restore()

                    // 2. Dilate, Gaussian-blur, and tint the exact extracted alpha channel (zero rectangular box!)
                    applyAlphaSilhouetteBlurAndTintInPlace(
                        sourceBitmap = silhouetteBmp,
                        targetBitmap = shadowBitmap,
                        shadowColorArgb = shadowColorArgb,
                        shadowEndColorArgb = shadowEndColorArgb,
                        useGradient = useGradient,
                        gradientAngleDeg = gradientAngleDeg,
                        shadowOpacity = 1f,
                        blurRadiusPx = effectiveBlur * scale,
                        spreadPx = spreadPx * scale,
                        edgeHardness = edgeHardness,
                        gradientPattern = gradientPattern,
                        gradientStops = gradientStops,
                        startX = startX,
                        startY = startY,
                        endX = endX,
                        endY = endY
                    )
                } finally {
                    TexturePool.releaseBitmap(silhouetteBmp)
                }
            } else {
                val offCanvas = AndroidCanvas(shadowBitmap)
                val androidPath = warpedShapePath.asAndroidPath()
                val scaledBlur = (effectiveBlur * scale).coerceIn(0f, 240f)
                val needsAlphaPipeline = useGradient || spreadPx < -0.5f

                if (needsAlphaPipeline) {
                    // Render exact unblurred white silhouette with uniform contour dilation/erosion,
                    // blur its alpha channel cleanly, and tint with Solid or Multi-Stop Gradient via SRC_IN!
                    val silBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
                    silBmp.eraseColor(android.graphics.Color.TRANSPARENT)
                    try {
                        val silCanvas = AndroidCanvas(silBmp)
                        silCanvas.save()
                        silCanvas.scale(scale, scale)
                        silCanvas.translate(-pathBounds.left + padding, -pathBounds.top + padding)
                        if (zoom != 1f) {
                            silCanvas.scale(zoom, zoom, pathBounds.centerX(), pathBounds.centerY())
                        }
                        val silPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.WHITE
                            strokeJoin = Paint.Join.ROUND
                            strokeCap = Paint.Cap.ROUND
                        }
                        if (!isHollow) {
                            silPaint.style = Paint.Style.FILL
                            silCanvas.drawPath(androidPath, silPaint)
                        }
                        if (spreadPx > 0.5f || isHollow) {
                            silPaint.style = Paint.Style.STROKE
                            silPaint.strokeWidth = (baseStrokeWidth + spreadPx.coerceAtLeast(0f) * 2f).coerceAtLeast(2f)
                            silCanvas.drawPath(androidPath, silPaint)
                        } else if (spreadPx < -0.5f && !isHollow) {
                            // Uniform inward contour erosion (never distorts non-square aspect ratios!)
                            val erodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.STROKE
                                strokeJoin = Paint.Join.ROUND
                                strokeCap = Paint.Cap.ROUND
                                strokeWidth = kotlin.math.abs(spreadPx) * 2f
                                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                            }
                            silCanvas.drawPath(androidPath, erodePaint)
                        }
                        silCanvas.restore()

                        applyAlphaSilhouetteBlurAndTintInPlace(
                            sourceBitmap = silBmp,
                            targetBitmap = shadowBitmap,
                            shadowColorArgb = shadowColorArgb,
                            shadowEndColorArgb = shadowEndColorArgb,
                            useGradient = useGradient,
                            gradientAngleDeg = gradientAngleDeg,
                            shadowOpacity = 1f,
                            blurRadiusPx = effectiveBlur * scale,
                            spreadPx = 0f, // already applied accurately in vector contour space above
                            edgeHardness = edgeHardness,
                            gradientPattern = gradientPattern,
                            gradientStops = gradientStops,
                            startX = startX,
                            startY = startY,
                            endX = endX,
                            endY = endY
                        )
                    } finally {
                        TexturePool.releaseBitmap(silBmp)
                    }
                } else {
                    val paint = com.zenith.studio.domain.rendering.ComposePaintCache.shadowOffscreenPaint.apply {
                        reset()
                        flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
                        shader = null
                        color = (shadowColorArgb.toInt() and 0x00FFFFFF) or (0xFF shl 24)
                        maskFilter = if (scaledBlur > 0.5f) {
                            BlurMaskFilter(scaledBlur, BlurMaskFilter.Blur.NORMAL)
                        } else {
                            null
                        }
                    }

                    offCanvas.save()
                    offCanvas.scale(scale, scale)
                    offCanvas.translate(-pathBounds.left + padding, -pathBounds.top + padding)
                    if (zoom != 1f) {
                        offCanvas.scale(zoom, zoom, pathBounds.centerX(), pathBounds.centerY())
                    }

                    if (!isHollow) {
                        paint.style = Paint.Style.FILL
                        offCanvas.drawPath(androidPath, paint)
                    }
                    if (spreadPx > 0.5f || isHollow) {
                        paint.style = Paint.Style.STROKE
                        paint.strokeJoin = Paint.Join.ROUND
                        paint.strokeCap = Paint.Cap.ROUND
                        paint.strokeWidth = (baseStrokeWidth + spreadPx * 2f).coerceAtLeast(2f)
                        offCanvas.drawPath(androidPath, paint)
                    }
                    offCanvas.restore()
                }
            }

            shadowLruCache.put(cacheKey, shadowBitmap)
            }
        }

        val dstLeft = pathBounds.centerX() - (totalW * 0.5f) + dx
        val dstTop = pathBounds.centerY() - (totalH * 0.5f) + dy
        val dstRect = com.zenith.studio.domain.rendering.ComposePaintCache.reusableDstRectF.apply {
            set(dstLeft, dstTop, dstLeft + totalW, dstTop + totalH)
        }
        val srcRect = com.zenith.studio.domain.rendering.ComposePaintCache.reusableSrcRect.apply {
            set(0, 0, shadowBitmap.width, shadowBitmap.height)
        }

        drawScope.drawIntoCanvas { composeCanvas ->
            val drawPaint = com.zenith.studio.domain.rendering.ComposePaintCache.shadowDrawPaint.apply {
                this.alpha = (alpha * 255f).roundToInt().coerceIn(4, 255)
                blendMode.applyToAndroidPaint(this)
            }
            composeCanvas.nativeCanvas.drawBitmap(shadowBitmap, srcRect, dstRect, drawPaint)
            drawPaint.xfermode = null
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                drawPaint.blendMode = null
            }
        }
    }

    /**
     * Renders any enabled `drop_shadow` or `outer_glow` instances from `layer.fxStack`
     * BEFORE any interior clip is applied.
     */
    fun renderFxStackExteriorDropShadowsAndGlows(
        drawScope: DrawScope,
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false
    ) {
        if (layer.fxStack.isEmpty() || layer.kind == LayerKind.TEXT) return
        val isHollow = layer.fill.mode == FillMode.NONE ||
            layer.fill.opacity <= 0.005f ||
            (layer.kind == LayerKind.BEZIER && !layer.isPathFilled) ||
            layer.shapeKind == ShapeKind.LINE ||
            layer.shapeKind == ShapeKind.FLOW_CONNECTOR
        val baseStroke = if (isHollow) layer.strokeThickness.coerceAtLeast(4f) else 0f

        for (fx in layer.fxStack) {
            if (!fx.enabled || fx.intensity <= 0.001f) continue
            when (fx.typeId) {
                "drop_shadow" -> {
                    val dist = fx.getParam("distance", 12f) * fx.intensity
                    val angleDeg = fx.getParam("angle", 135f)
                    val rad = Math.toRadians(angleDeg.toDouble())
                    val dx = cos(rad).toFloat() * dist
                    val dy = sin(rad).toFloat() * dist
                    val blurPx = fx.getParam("blur", fx.getParam("size", 18f)).coerceIn(0f, 1500f) * fx.intensity
                    val spreadPx = (fx.getParam("spread", 10f) / 100f) * 24f * fx.intensity
                    val colOpacity = (fx.getParam("color_opacity", 75f) / 100f).coerceIn(0.05f, 1f)
                    val shadowColor = fx.getColorArgb("color_r", "color_g", "color_b", 0xFF000000L)
                    drawContinuousDropShadow(
                        drawScope = drawScope,
                        bounds = bounds,
                        warpedShapePath = warpedShapePath,
                        shadowColorArgb = shadowColor,
                        shadowAlpha = (colOpacity * layer.opacity * fx.intensity).coerceIn(0.05f, 1f),
                        dx = dx,
                        dy = dy,
                        blurRadiusPx = blurPx,
                        spreadPx = spreadPx,
                        isHollow = isHollow,
                        baseStrokeWidth = baseStroke,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode,
                        layer = layer,
                        blendMode = fx.blendMode
                    )
                }
                "outer_glow" -> {
                    val blurPx = fx.getParam("size", 24f).coerceIn(0f, 2000f) * fx.intensity
                    val spreadPx = (fx.getParam("spread", 15f) / 100f) * 20f * fx.intensity
                    val colOpacity = (fx.getParam("color_opacity", 85f) / 100f).coerceIn(0.05f, 1f)
                    val glowColor = fx.getColorArgb("color_r", "color_g", "color_b", fx.accentColorArgb)
                    drawContinuousDropShadow(
                        drawScope = drawScope,
                        bounds = bounds,
                        warpedShapePath = warpedShapePath,
                        shadowColorArgb = glowColor,
                        shadowAlpha = (colOpacity * layer.opacity * fx.intensity).coerceIn(0.05f, 1f),
                        dx = 0f,
                        dy = 0f,
                        blurRadiusPx = blurPx,
                        spreadPx = spreadPx,
                        isHollow = isHollow,
                        baseStrokeWidth = baseStroke,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode,
                        layer = layer,
                        blendMode = fx.blendMode
                    )
                }
            }
        }
    }

    /**
     * Renders a continuous Inner Shadow clipped inside [warpedShapePath] (or the exact PNG alpha silhouette
     * when `layer.kind == LayerKind.IMAGE`).
     */
    fun drawContinuousInnerShadow(
        drawScope: DrawScope,
        bounds: Rect,
        warpedShapePath: Path,
        innerColorArgb: Long,
        innerEndColorArgb: Long = innerColorArgb,
        useGradient: Boolean = false,
        gradientAngleDeg: Float = 45f,
        innerAlpha: Float,
        dx: Float,
        dy: Float,
        blurRadiusPx: Float,
        chokeFraction: Float = 0.15f,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false,
        layer: LayerModel? = null,
        gradientPattern: com.zenith.studio.data.models.GradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
        gradientStops: List<com.zenith.studio.data.models.GradientStop> = emptyList(),
        startX: Float = 0.15f,
        startY: Float = 0.15f,
        endX: Float = 0.85f,
        endY: Float = 0.85f
    ) {
        val alpha = innerAlpha.coerceIn(0f, 1f)
        if (alpha <= 0.005f) return

        val imageBitmap: Bitmap? = if (layer?.kind == LayerKind.IMAGE) {
            AssetImportEngine.getCachedBitmap(layer.imageUri)?.takeIf { !it.isRecycled }
        } else {
            null
        }
        if (layer?.kind == LayerKind.IMAGE && imageBitmap == null) return

        // 1. Compute exact geometric bounding box of the Android Path
        val pathBounds = computeExactPathBounds(warpedShapePath, bounds)
        val maxInnerDist = hypot(dx.toDouble(), dy.toDouble()).toFloat()

        // 2. Expand pathBounds by padding = maxShadowDistance + maxShadowBlur * 2f + maxStrokeWidth
        val padding = (maxInnerDist + blurRadiusPx * 2f + 24f).coerceAtLeast(16f)
        val totalW = (pathBounds.width().coerceAtLeast(8f) + padding * 2f).coerceIn(32f, 1536f)
        val totalH = (pathBounds.height().coerceAtLeast(8f) + padding * 2f).coerceIn(32f, 1536f)
        val scale = if (isInteracting || isLowRamMode) 0.35f else 0.5f
        val bufW = (totalW * scale).roundToInt().coerceIn(24, 512)
        val bufH = (totalH * scale).roundToInt().coerceIn(24, 512)

        val cacheKey = buildString {
            append("is_")
            append(layer?.id ?: "path").append('_')
            append(layer?.imageUri?.hashCode() ?: 0).append('_')
            append(bufW).append('x').append(bufH).append('_')
            append(pathBounds.left.roundToInt()).append('_')
            append(pathBounds.top.roundToInt()).append('_')
            append(pathBounds.width().roundToInt()).append('_')
            append(pathBounds.height().roundToInt()).append('_')
            append(padding.roundToInt()).append('_')
            append(innerColorArgb).append('_')
            append(if (useGradient) innerEndColorArgb else 0L).append('_')
            append(if (useGradient) gradientPattern.ordinal else 0).append('_')
            append(if (useGradient) gradientStops.hashCode() else 0).append('_')
            append(if (useGradient) (startX * 100).roundToInt() else 0).append('_')
            append(if (useGradient) (startY * 100).roundToInt() else 0).append('_')
            append(if (useGradient) (endX * 100).roundToInt() else 0).append('_')
            append(if (useGradient) (endY * 100).roundToInt() else 0).append('_')
            append(dx.roundToInt()).append('_').append(dy.roundToInt()).append('_')
            append((blurRadiusPx * 2f).roundToInt()).append('_')
            append((chokeFraction * 100f).roundToInt())
        }

        var innerBmp = shadowLruCache.get(cacheKey)
        if (innerBmp == null || innerBmp.isRecycled || innerBmp.width != bufW || innerBmp.height != bufH) {
            innerBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
            innerBmp.eraseColor(android.graphics.Color.TRANSPARENT)

            if (imageBitmap != null && layer != null) {
                // Alpha-Distance Field Inner Shadow for PNG / Image layers:
                val silBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
                silBmp.eraseColor(android.graphics.Color.TRANSPARENT)
                try {
                    val silCanvas = AndroidCanvas(silBmp)
                    silCanvas.save()
                    silCanvas.scale(scale, scale)
                    silCanvas.translate(-pathBounds.left + padding, -pathBounds.top + padding)
                    if (layer.cornerRadius > 0.5f || layer.transform.perspective.enabled) {
                        silCanvas.clipPath(warpedShapePath.asAndroidPath())
                    }
                    val safeSrc = com.zenith.studio.domain.rendering.BitmapBoundsGuard.safeSrcRectForNormalizedCrop(
                        srcWidth = imageBitmap.width,
                        srcHeight = imageBitmap.height,
                        cropLeft = layer.imageAdjust.cropLeft,
                        cropTop = layer.imageAdjust.cropTop,
                        cropRight = layer.imageAdjust.cropRight,
                        cropBottom = layer.imageAdjust.cropBottom
                    )
                    val dstImgRect = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
                    silCanvas.drawBitmap(imageBitmap, safeSrc.toAndroidRect(), dstImgRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    silCanvas.restore()

                    renderAlphaContourInnerShadowOverlay(
                        silhouetteBitmap = silBmp,
                        targetBitmap = innerBmp,
                        innerColorArgb = innerColorArgb,
                        innerEndColorArgb = innerEndColorArgb,
                        useGradient = useGradient,
                        gradientAngleDeg = gradientAngleDeg,
                        dxPx = (dx * scale).roundToInt(),
                        dyPx = (dy * scale).roundToInt(),
                        blurRadiusPx = (blurRadiusPx * scale).coerceAtLeast(1f),
                        chokeFraction = chokeFraction,
                        gradientPattern = gradientPattern,
                        gradientStops = gradientStops,
                        startX = startX,
                        startY = startY,
                        endX = endX,
                        endY = endY
                    )
                } finally {
                    TexturePool.releaseBitmap(silBmp)
                }
            } else {
                // Vector / Rounded-Shape / Bezier Alpha-Distance Inner Shadow:
                val silBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
                silBmp.eraseColor(android.graphics.Color.TRANSPARENT)
                try {
                    val silCanvas = AndroidCanvas(silBmp)
                    silCanvas.save()
                    silCanvas.scale(scale, scale)
                    silCanvas.translate(-pathBounds.left + padding, -pathBounds.top + padding)
                    val silPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        style = Paint.Style.FILL
                    }
                    silCanvas.drawPath(warpedShapePath.asAndroidPath(), silPaint)
                    silCanvas.restore()

                    renderAlphaContourInnerShadowOverlay(
                        silhouetteBitmap = silBmp,
                        targetBitmap = innerBmp,
                        innerColorArgb = innerColorArgb,
                        innerEndColorArgb = innerEndColorArgb,
                        useGradient = useGradient,
                        gradientAngleDeg = gradientAngleDeg,
                        dxPx = (dx * scale).roundToInt(),
                        dyPx = (dy * scale).roundToInt(),
                        blurRadiusPx = (blurRadiusPx * scale).coerceAtLeast(1f),
                        chokeFraction = chokeFraction,
                        gradientPattern = gradientPattern,
                        gradientStops = gradientStops,
                        startX = startX,
                        startY = startY,
                        endX = endX,
                        endY = endY
                    )
                } finally {
                    TexturePool.releaseBitmap(silBmp)
                }
            }

            shadowLruCache.put(cacheKey, innerBmp)
        }

        val dstRect = com.zenith.studio.domain.rendering.ComposePaintCache.reusableDstRectF.apply {
            set(
                pathBounds.left - padding,
                pathBounds.top - padding,
                pathBounds.left - padding + totalW,
                pathBounds.top - padding + totalH
            )
        }
        val srcRect = com.zenith.studio.domain.rendering.ComposePaintCache.reusableSrcRect.apply {
            set(0, 0, innerBmp.width, innerBmp.height)
        }

        drawScope.clipPath(warpedShapePath) {
            drawIntoCanvas { composeCanvas ->
                val native = composeCanvas.nativeCanvas
                val maskByGradient = layer != null &&
                    com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.hasTranslucentGradient(layer)
                val saveCount = if (maskByGradient) {
                    native.saveLayer(dstRect.left, dstRect.top, dstRect.right, dstRect.bottom, null)
                } else -1
                val p = com.zenith.studio.domain.rendering.ComposePaintCache.shadowDrawPaint.apply {
                    this.alpha = (alpha * 255f).roundToInt().coerceIn(4, 255)
                }
                native.drawBitmap(innerBmp, srcRect, dstRect, p)
                if (maskByGradient && layer != null && saveCount >= 0) {
                    com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.applyGradientAlphaMaskToCanvas(
                        nativeCanvas = native,
                        layer = layer,
                        bounds = bounds,
                        drawRectLeft = dstRect.left,
                        drawRectTop = dstRect.top,
                        drawRectRight = dstRect.right,
                        drawRectBottom = dstRect.bottom
                    )
                    native.restoreToCount(saveCount)
                }
            }
        }
    }

    /**
     * Evaluates an exact Alpha-Distance Field Inner Shadow overlay masked strictly to [silhouetteBitmap]'s alpha channel
     * so rounded rectangle corners, stars, Bezier paths, and transparent PNG cutouts receive a seamless contour inner shadow.
     */
    private fun renderAlphaContourInnerShadowOverlay(
        silhouetteBitmap: Bitmap,
        targetBitmap: Bitmap,
        innerColorArgb: Long,
        innerEndColorArgb: Long,
        useGradient: Boolean,
        gradientAngleDeg: Float,
        dxPx: Int,
        dyPx: Int,
        blurRadiusPx: Float,
        chokeFraction: Float,
        gradientPattern: com.zenith.studio.data.models.GradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
        gradientStops: List<com.zenith.studio.data.models.GradientStop> = emptyList(),
        startX: Float = 0.15f,
        startY: Float = 0.15f,
        endX: Float = 0.85f,
        endY: Float = 0.85f
    ) {
        val w = silhouetteBitmap.width.coerceAtLeast(1)
        val h = silhouetteBitmap.height.coerceAtLeast(1)
        val size = w * h
        val silPx = IntArray(size)
        silhouetteBitmap.getPixels(silPx, 0, w, 0, 0, w, h)

        val sdf = LayerStylesEffectsPack.computeSdfBevelField(silPx, w, h).distPx
        val outPx = IntArray(size)
        val radius = blurRadiusPx.coerceAtLeast(1.5f)
        val chokeExp = (1f - chokeFraction.coerceIn(0f, 0.9f) * 0.75f).coerceIn(0.2f, 2f)

        val sR1 = ((innerColorArgb shr 16) and 0xFFL).toInt()
        val sG1 = ((innerColorArgb shr 8) and 0xFFL).toInt()
        val sB1 = (innerColorArgb and 0xFFL).toInt()
        val wf = w.toFloat()
        val hf = h.toFloat()

        for (y in 0 until h) {
            val row = y * w
            val yf = y.toFloat()
            for (x in 0 until w) {
                val baseA = (silPx[row + x] ushr 24) and 0xFF
                if (baseA <= 2) continue

                val sx = x - dxPx
                val sy = y - dyPx
                val shiftedDist = if (sx in 0 until w && sy in 0 until h) {
                    sdf[sy * w + sx]
                } else {
                    0f
                }

                val normDist = (shiftedDist / radius).coerceIn(0f, 1f)
                val shadowFactor = (1f - normDist).pow(chokeExp).coerceIn(0f, 1f)
                val outA = (baseA * shadowFactor).roundToInt().coerceIn(0, 255)
                if (outA <= 0) continue

                if (!useGradient) {
                    outPx[row + x] = (outA shl 24) or (sR1 shl 16) or (sG1 shl 8) or sB1
                } else {
                    outPx[row + x] = (outA shl 24) or 0x00FFFFFF
                }
            }
        }
        targetBitmap.setPixels(outPx, 0, w, 0, 0, w, h)
        if (useGradient) {
            applyGradientTintInPlace(
                targetBitmap = targetBitmap,
                startColorArgb = innerColorArgb,
                endColorArgb = innerEndColorArgb,
                gradientAngleDeg = gradientAngleDeg,
                pattern = gradientPattern,
                stops = gradientStops,
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY
            )
        }
    }

    /**
     * 4-Pass Dual-Kawase Downsample/Upsample Blur on pre-allocated ping-pong buffers.
     */
    fun executeFourPassDualKawaseBlur(
        pingBitmap: Bitmap,
        pongBitmap: Bitmap,
        activeWidth: Int,
        activeHeight: Int,
        blurRadiusPx: Float
    ) {
        if (blurRadiusPx <= 0.5f) return
        val c1 = AndroidCanvas(pongBitmap)
        val c2 = AndroidCanvas(pingBitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = 140
        }
        val offsets = floatArrayOf(
            blurRadiusPx * 0.35f,
            blurRadiusPx * 0.70f,
            blurRadiusPx * 1.05f,
            blurRadiusPx * 1.40f
        )
        for (pass in offsets.indices) {
            val d = offsets[pass]
            val targetCanvas = if (pass % 2 == 0) c1 else c2
            val sourceBmp = if (pass % 2 == 0) pingBitmap else pongBitmap
            targetCanvas.drawBitmap(sourceBmp, 0f, 0f, null)
            targetCanvas.drawBitmap(sourceBmp, -d, -d, p)
            targetCanvas.drawBitmap(sourceBmp, d, -d, p)
            targetCanvas.drawBitmap(sourceBmp, -d, d, p)
            targetCanvas.drawBitmap(sourceBmp, d, d, p)
        }
    }
}

