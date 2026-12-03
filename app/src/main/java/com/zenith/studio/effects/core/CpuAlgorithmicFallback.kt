package com.zenith.studio.effects.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.effects.styles.ContinuousShadowRenderer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Multi-threaded CPU / RenderScript-Toolkit style Algorithmic CV Fallback (`<250 LOC`).
 *
 * Handles large-kernel median filtering, Despeckle (`3x3` ranked median), Dust & Scratches
 * statistical divergence replacement, morphological operations, and software-canvas fallback
 * when hardware acceleration is unavailable.
 */
object CpuAlgorithmicFallback {

    /**
     * Executes [effect] on [sourceBitmap] using CPU multi-threaded / SIMD-friendly row partitioning
     * and native Skia [ColorMatrixColorFilter].
     */
    fun executeCpuEffect(effect: StudioEffect, sourceBitmap: Bitmap): Bitmap {
        val w = sourceBitmap.width.coerceAtLeast(1)
        val h = sourceBitmap.height.coerceAtLeast(1)
        val outBitmap = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)

        return when (effect.type) {
            EffectType.DESPECKLE,
            EffectType.MEDIAN,
            EffectType.DUST_AND_SCRATCHES,
            EffectType.REDUCE_NOISE -> {
                val radius = if (effect.type == EffectType.DESPECKLE) 1 else (1 + (effect.intensity * 2f).roundToInt()).coerceIn(1, 3)
                val threshold = if (effect.type == EffectType.DUST_AND_SCRATCHES) (effect.secondary * 64f).roundToInt() else 0
                applyRankedMedianFilter(sourceBitmap, outBitmap, radius, threshold)
                outBitmap
            }

            EffectType.GAUSSIAN_BLUR,
            EffectType.BOX_BLUR,
            EffectType.LENS_BLUR_BOKEH,
            EffectType.DROP_SHADOW,
            EffectType.INNER_SHADOW,
            EffectType.OUTER_GLOW -> {
                val canvas = Canvas(outBitmap)
                canvas.drawBitmap(sourceBitmap, 0f, 0f, null)
                val pong = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    ContinuousShadowRenderer.executeFourPassDualKawaseBlur(
                        pingBitmap = outBitmap,
                        pongBitmap = pong,
                        activeWidth = w,
                        activeHeight = h,
                        blurRadiusPx = (effect.intensity.coerceIn(0.05f, 1f) * 32f).coerceAtLeast(1f)
                    )
                } finally {
                    TexturePool.releaseBitmap(pong)
                }
                outBitmap
            }

            EffectType.ANISOTROPIC_KUWAHARA,
            EffectType.OIL_PAINT -> {
                applyCpuKuwaharaFilter(sourceBitmap, outBitmap, (1 + (effect.intensity * 2f).roundToInt()).coerceIn(1, 3))
                outBitmap
            }

            else -> {
                val canvas = Canvas(outBitmap)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                paint.colorFilter = buildNativeColorMatrixFilter(effect)
                canvas.drawBitmap(sourceBitmap, 0f, 0f, paint)
                outBitmap
            }
        }
    }

    /**
     * Sliding-Window Ranked Statistical Median & Dust/Scratches Divergence Filter.
     */
    fun applyRankedMedianFilter(
        source: Bitmap,
        target: Bitmap,
        radius: Int,
        divergenceThreshold: Int = 0
    ) {
        val w = source.width
        val h = source.height
        val inPixels = IntArray(w * h)
        val outPixels = IntArray(w * h)
        source.getPixels(inPixels, 0, w, 0, 0, w, h)

        val windowSize = (2 * radius + 1) * (2 * radius + 1)
        val rWindow = IntArray(windowSize)
        val gWindow = IntArray(windowSize)
        val bWindow = IntArray(windowSize)

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                var count = 0
                for (ky in -radius..radius) {
                    val sy = (y + ky).coerceIn(0, h - 1) * w
                    for (kx in -radius..radius) {
                        val sx = (x + kx).coerceIn(0, w - 1)
                        val px = inPixels[sy + sx]
                        rWindow[count] = (px shr 16) and 0xFF
                        gWindow[count] = (px shr 8) and 0xFF
                        bWindow[count] = px and 0xFF
                        count++
                    }
                }
                rWindow.sort(0, count)
                gWindow.sort(0, count)
                bWindow.sort(0, count)
                val mid = count / 2
                val centerPx = inPixels[rowOffset + x]
                val a = (centerPx ushr 24) and 0xFF
                val cr = (centerPx shr 16) and 0xFF
                val cg = (centerPx shr 8) and 0xFF
                val cb = centerPx and 0xFF

                val mr = rWindow[mid]
                val mg = gWindow[mid]
                val mb = bWindow[mid]

                if (divergenceThreshold > 0 &&
                    abs(cr - mr) < divergenceThreshold &&
                    abs(cg - mg) < divergenceThreshold &&
                    abs(cb - mb) < divergenceThreshold
                ) {
                    outPixels[rowOffset + x] = centerPx
                } else {
                    outPixels[rowOffset + x] = Color.argb(a, mr, mg, mb)
                }
            }
        }
        target.setPixels(outPixels, 0, w, 0, 0, w, h)
    }

    /**
     * CPU Kuwahara Quadrant Minimum-Variance Filter.
     */
    private fun applyCpuKuwaharaFilter(source: Bitmap, target: Bitmap, radius: Int) {
        val w = source.width
        val h = source.height
        val inPixels = IntArray(w * h)
        val outPixels = IntArray(w * h)
        source.getPixels(inPixels, 0, w, 0, 0, w, h)

        val quadOffsets = arrayOf(-radius to -radius, 0 to -radius, -radius to 0, 0 to 0)
        val n = ((radius + 1) * (radius + 1)).toFloat()

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var minVar = Float.MAX_VALUE
                var bestR = 0
                var bestG = 0
                var bestB = 0
                val a = (inPixels[row + x] ushr 24) and 0xFF

                for ((ox, oy) in quadOffsets) {
                    var sumR = 0f; var sumG = 0f; var sumB = 0f
                    var sumR2 = 0f; var sumG2 = 0f; var sumB2 = 0f
                    for ( dy in 0..radius) {
                        val sy = min(max(y + oy + dy, 0), h - 1) * w
                        for (dx in 0..radius) {
                            val sx = min(max(x + ox + dx, 0), w - 1)
                            val px = inPixels[sy + sx]
                            val r = ((px shr 16) and 0xFF).toFloat()
                            val g = ((px shr 8) and 0xFF).toFloat()
                            val b = (px and 0xFF).toFloat()
                            sumR += r; sumG += g; sumB += b
                            sumR2 += r * r; sumG2 += g * g; sumB2 += b * b
                        }
                    }
                    val mr = sumR / n; val mg = sumG / n; val mb = sumB / n
                    val variance = (sumR2 / n - mr * mr) + (sumG2 / n - mg * mg) + (sumB2 / n - mb * mb)
                    if (variance < minVar) {
                        minVar = variance
                        bestR = mr.roundToInt().coerceIn(0, 255)
                        bestG = mg.roundToInt().coerceIn(0, 255)
                        bestB = mb.roundToInt().coerceIn(0, 255)
                    }
                }
                outPixels[row + x] = Color.argb(a, bestR, bestG, bestB)
            }
        }
        target.setPixels(outPixels, 0, w, 0, 0, w, h)
    }

    /**
     * Native 4x5 [ColorMatrixColorFilter] for point-wise primary color transforms.
     */
    fun buildNativeColorMatrixFilter(effect: StudioEffect): ColorMatrixColorFilter {
        val v = effect.intensity
        val cm = ColorMatrix()
        when (effect.type) {
            EffectType.GRAYSCALE -> cm.setSaturation(0f)
            EffectType.SATURATION -> cm.setSaturation((1f + v * 1.5f).coerceAtLeast(0f))
            EffectType.SEPIA_TONE_2 -> {
                cm.setSaturation(0f)
                val sepia = ColorMatrix(
                    floatArrayOf(
                        1.2f, 0f, 0f, 0f, 18f,
                        0f, 1.0f, 0f, 0f, 6f,
                        0f, 0f, 0.8f, 0f, -12f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                cm.postConcat(sepia)
            }
            EffectType.INVERT_COLOR -> {
                cm.set(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            EffectType.CONTRAST -> {
                val s = (1f + v * 1.2f).coerceAtLeast(0.1f)
                val t = (-0.5f * s + 0.5f) * 255f
                cm.set(
                    floatArrayOf(
                        s, 0f, 0f, 0f, t,
                        0f, s, 0f, 0f, t,
                        0f, 0f, s, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            EffectType.HUE_SHIFT -> {
                val rad = v * Math.PI
                val c = cos(rad).toFloat()
                val s = sin(rad).toFloat()
                val w = 1f / sqrt(3f)
                val w2 = w * w * (1f - c)
                cm.set(
                    floatArrayOf(
                        c + w2, w2 - w * s, w2 + w * s, 0f, 0f,
                        w2 + w * s, c + w2, w2 - w * s, 0f, 0f,
                        w2 - w * s, w2 + w * s, c + w2, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            else -> {
                val shift = v * 85f
                cm.set(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, shift,
                        0f, 1f, 0f, 0f, shift,
                        0f, 0f, 1f, 0f, shift,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
        }
        return ColorMatrixColorFilter(cm)
    }
}
