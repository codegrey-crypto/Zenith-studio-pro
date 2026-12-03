package com.zenith.studio.effects.photoshop

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.zenith.studio.domain.color.ColorMath
import com.zenith.studio.domain.color.GradientInterpolationSpace
import com.zenith.studio.domain.color.PerceptualGradientEngine
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class AdjustmentKind(val label: String) {
    LEVELS("Levels"),
    RGB_CURVES("RGB Curves"),
    HUE_SATURATION("Hue / Sat"),
    COLOR_BALANCE("Color Balance"),
    GRADIENT_MAP("Gradient Map");

    companion object {
        fun fromWireName(raw: String?): AdjustmentKind {
            if (raw.isNullOrBlank()) return LEVELS
            return entries.firstOrNull {
                it.name.equals(raw.trim(), ignoreCase = true) ||
                    it.label.equals(raw.trim(), ignoreCase = true)
            } ?: LEVELS
        }
    }
}

/**
 * Non-destructive Photoshop-grade Adjustment Layer parameters.
 * Evaluated in a single fused point-wise pass (256-entry LUT + linear RGB ops) so low-end
 * Android devices stay smooth with zero multi-pass FBO thrashing.
 */
@Immutable
data class AdjustmentLayerParams(
    val kind: AdjustmentKind = AdjustmentKind.LEVELS,
    // Levels
    val blackPoint: Float = 0f,     // 0..0.8
    val whitePoint: Float = 1f,     // 0.2..1.0
    val gamma: Float = 1f,          // 0.25..3.0
    // RGB Curves (3 control points: shadows, midtones, highlights)
    val curveShadows: Float = 0.25f,    // 0..0.6
    val curveMidtones: Float = 0.50f,   // 0.1..0.9
    val curveHighlights: Float = 0.75f, // 0.4..1.0
    // Hue / Saturation / Lightness
    val hueShiftDeg: Float = 0f,        // -180..180
    val saturationDelta: Float = 0f,    // -1..1
    val lightnessDelta: Float = 0f,     // -0.5..0.5
    // Color Balance (shadows / midtones / highlights tint shifts)
    val balanceCyanRed: Float = 0f,     // -1..1
    val balanceMagentaGreen: Float = 0f,// -1..1
    val balanceYellowBlue: Float = 0f,  // -1..1
    // Gradient Map (shadow -> mid -> highlight)
    val gradientMapLowArgb: Long = 0xFF141E30L,
    val gradientMapMidArgb: Long = 0xFF9333EAL,
    val gradientMapHighArgb: Long = 0xFFFDE047L
)

/**
 * Fast, single-pass point-wise Adjustment Layer evaluator.
 * Pre-computes 256-entry LUTs per render pass so per-pixel work is pure integer indexing.
 */
object AdjustmentLayerEngine {

    /**
     * Builds a 256-entry 0..255 LUT for Levels or 3-point Quadratic RGB Curves.
     */
    fun buildToneLut(params: AdjustmentLayerParams): IntArray {
        val lut = IntArray(256)
        when (params.kind) {
            AdjustmentKind.LEVELS -> {
                val bp = params.blackPoint.coerceIn(0f, 0.85f)
                val wp = params.whitePoint.coerceIn(bp + 0.05f, 1f)
                val invSpan = 1f / (wp - bp).coerceAtLeast(0.05f)
                val invGamma = 1f / params.gamma.coerceIn(0.25f, 3.0f)
                for (i in 0..255) {
                    val x = ((i / 255f) - bp) * invSpan
                    val y = x.coerceIn(0f, 1f).pow(invGamma)
                    lut[i] = (y * 255f).roundToInt().coerceIn(0, 255)
                }
            }
            AdjustmentKind.RGB_CURVES -> {
                val y1 = params.curveShadows.coerceIn(0f, 1f)
                val y2 = params.curveMidtones.coerceIn(0f, 1f)
                val y3 = params.curveHighlights.coerceIn(0f, 1f)
                for (i in 0..255) {
                    val t = i / 255f
                    // Smooth Catmull-Rom / piecewise cubic interpolation across (0,0)-(0.25,y1)-(0.5,y2)-(0.75,y3)-(1,1)
                    val y = when {
                        t < 0.25f -> smoothStepInterp(0f, y1, t / 0.25f)
                        t < 0.50f -> smoothStepInterp(y1, y2, (t - 0.25f) / 0.25f)
                        t < 0.75f -> smoothStepInterp(y2, y3, (t - 0.50f) / 0.25f)
                        else -> smoothStepInterp(y3, 1f, (t - 0.75f) / 0.25f)
                    }
                    lut[i] = (y * 255f).roundToInt().coerceIn(0, 255)
                }
            }
            else -> {
                for (i in 0..255) lut[i] = i
            }
        }
        return lut
    }

    /**
     * Builds a 256-entry ARGB Gradient Map lookup table using perceptual OKLAB blending.
     */
    fun buildGradientMapLut(params: AdjustmentLayerParams): IntArray {
        val lut = IntArray(256)
        for (i in 0..255) {
            val t = i / 255f
            val (argb, _) = if (t <= 0.5f) {
                PerceptualGradientEngine.interpolateColor(
                    startArgb = params.gradientMapLowArgb,
                    startAlpha = 1f,
                    endArgb = params.gradientMapMidArgb,
                    endAlpha = 1f,
                    t = t * 2f,
                    space = GradientInterpolationSpace.OKLAB
                )
            } else {
                PerceptualGradientEngine.interpolateColor(
                    startArgb = params.gradientMapMidArgb,
                    startAlpha = 1f,
                    endArgb = params.gradientMapHighArgb,
                    endAlpha = 1f,
                    t = (t - 0.5f) * 2f,
                    space = GradientInterpolationSpace.OKLAB
                )
            }
            lut[i] = argb.toInt()
        }
        return lut
    }

    /**
     * Applies [params] in-place to [bitmap] (respecting [opacity] in `0..1` and preserving alpha).
     */
    fun applyInPlace(
        bitmap: Bitmap,
        params: AdjustmentLayerParams,
        opacity: Float = 1f
    ) {
        if (bitmap.isRecycled || !bitmap.isMutable || opacity <= 0.002f) return
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        applyToPixelBuffer(pixels, params, opacity.coerceIn(0f, 1f))
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    fun applyToPixelBuffer(
        pixels: IntArray,
        params: AdjustmentLayerParams,
        opacity: Float = 1f
    ) {
        val mix = opacity.coerceIn(0f, 1f)
        if (mix <= 0.002f) return

        when (params.kind) {
            AdjustmentKind.LEVELS, AdjustmentKind.RGB_CURVES -> {
                val lut = buildToneLut(params)
                for (i in pixels.indices) {
                    val px = pixels[i]
                    val a = (px ushr 24) and 0xFF
                    if (a == 0) continue
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    val nr = lerpInt(r, lut[r], mix)
                    val ng = lerpInt(g, lut[g], mix)
                    val nb = lerpInt(b, lut[b], mix)
                    pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
            AdjustmentKind.GRADIENT_MAP -> {
                val gradLut = buildGradientMapLut(params)
                for (i in pixels.indices) {
                    val px = pixels[i]
                    val a = (px ushr 24) and 0xFF
                    if (a == 0) continue
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    val luma = ((54 * r + 183 * g + 19 * b) shr 8).coerceIn(0, 255)
                    val mapped = gradLut[luma]
                    val mr = (mapped shr 16) and 0xFF
                    val mg = (mapped shr 8) and 0xFF
                    val mb = mapped and 0xFF
                    val nr = lerpInt(r, mr, mix)
                    val ng = lerpInt(g, mg, mix)
                    val nb = lerpInt(b, mb, mix)
                    pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
            AdjustmentKind.COLOR_BALANCE -> {
                val dr = (params.balanceCyanRed.coerceIn(-1f, 1f) * 90f)
                val dg = (params.balanceMagentaGreen.coerceIn(-1f, 1f) * 90f)
                val db = (params.balanceYellowBlue.coerceIn(-1f, 1f) * 90f)
                for (i in pixels.indices) {
                    val px = pixels[i]
                    val a = (px ushr 24) and 0xFF
                    if (a == 0) continue
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    // Preserve highlights/shadows slightly via midtone bell curve weight
                    val lumaNorm = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
                    val weight = (1f - (2f * lumaNorm - 1f) * (2f * lumaNorm - 1f) * 0.5f) * mix
                    val nr = (r + dr * weight).roundToInt().coerceIn(0, 255)
                    val ng = (g + dg * weight).roundToInt().coerceIn(0, 255)
                    val nb = (b + db * weight).roundToInt().coerceIn(0, 255)
                    pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
            AdjustmentKind.HUE_SATURATION -> {
                // Fast linear RGB hue-rotation + saturation + lightness matrix (zero per-pixel atan2!)
                val rad = Math.toRadians(params.hueShiftDeg.toDouble())
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                val sat = (1f + params.saturationDelta.coerceIn(-1f, 1f)).coerceIn(0f, 2.2f)
                val lightShift = params.lightnessDelta.coerceIn(-0.5f, 0.5f) * 255f

                // Luminance-preserving Rodrigues hue rotation around (1,1,1) axis
                val m00 = 0.213f + cosA * 0.787f - sinA * 0.213f
                val m01 = 0.715f - cosA * 0.715f - sinA * 0.715f
                val m02 = 0.072f - cosA * 0.072f + sinA * 0.928f
                val m10 = 0.213f - cosA * 0.213f + sinA * 0.143f
                val m11 = 0.715f + cosA * 0.285f + sinA * 0.140f
                val m12 = 0.072f - cosA * 0.072f - sinA * 0.283f
                val m20 = 0.213f - cosA * 0.213f - sinA * 0.787f
                val m21 = 0.715f - cosA * 0.715f + sinA * 0.715f
                val m22 = 0.072f + cosA * 0.928f + sinA * 0.072f

                for (i in pixels.indices) {
                    val px = pixels[i]
                    val a = (px ushr 24) and 0xFF
                    if (a == 0) continue
                    val r = ((px shr 16) and 0xFF).toFloat()
                    val g = ((px shr 8) and 0xFF).toFloat()
                    val b = (px and 0xFF).toFloat()

                    val hr = m00 * r + m01 * g + m02 * b
                    val hg = m10 * r + m11 * g + m12 * b
                    val hb = m20 * r + m21 * g + m22 * b

                    val lum = 0.2126f * hr + 0.7152f * hg + 0.0722f * hb
                    val sr = (lum + (hr - lum) * sat + lightShift).roundToInt().coerceIn(0, 255)
                    val sg = (lum + (hg - lum) * sat + lightShift).roundToInt().coerceIn(0, 255)
                    val sb = (lum + (hb - lum) * sat + lightShift).roundToInt().coerceIn(0, 255)

                    val nr = lerpInt(r.toInt(), sr, mix)
                    val ng = lerpInt(g.toInt(), sg, mix)
                    val nb = lerpInt(b.toInt(), sb, mix)
                    pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }
    }

    private fun smoothStepInterp(a: Float, b: Float, t: Float): Float {
        val f = t.coerceIn(0f, 1f)
        val s = f * f * (3f - 2f * f)
        return a + (b - a) * s
    }

    private fun lerpInt(a: Int, b: Int, t: Float): Int =
        (a + (b - a) * t).roundToInt().coerceIn(0, 255)
}
