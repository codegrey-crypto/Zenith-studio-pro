package com.zenith.studio.domain.color

import com.zenith.studio.data.models.GradientStop
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Perceptual interpolation color spaces for multi-stop gradients.
 * Using OKLCH or OKLAB avoids the muddy gray dead-zone that occurs in sRGB
 * between complementary hues (e.g., vibrant Blue -> Yellow).
 */
enum class GradientInterpolationSpace(val label: String) {
    SRGB("sRGB"),
    OKLCH("OKLCH"),
    OKLAB("OKLAB"),
    HSL("HSL");

    companion object {
        fun fromWireName(raw: String?): GradientInterpolationSpace {
            if (raw.isNullOrBlank()) return SRGB
            return entries.firstOrNull {
                it.name.equals(raw.trim(), ignoreCase = true) ||
                    it.label.equals(raw.trim(), ignoreCase = true)
            } ?: SRGB
        }
    }
}

/**
 * Pure Kotlin perceptual gradient stop sampler.
 * Expands user stops into dense GPU-ready shader stops so native Android `LinearGradient`,
 * `RadialGradient`, and `SweepGradient` render vivid, artifact-free OKLCH/OKLAB/HSL blends
 * with zero extra bitmap allocations.
 */
object PerceptualGradientEngine {

    /**
     * Interpolates between two ARGB colors at fraction [t] in `[0, 1]` using [space].
     */
    fun interpolateColor(
        startArgb: Long,
        startAlpha: Float,
        endArgb: Long,
        endAlpha: Float,
        t: Float,
        space: GradientInterpolationSpace
    ): Pair<Long, Float> {
        val f = t.coerceIn(0f, 1f)
        val outAlpha = (startAlpha + (endAlpha - startAlpha) * f).coerceIn(0f, 1f)
        val alphaByte = (outAlpha * 255f).roundToInt().coerceIn(0, 255)

        val rgbArgb = when (space) {
            GradientInterpolationSpace.SRGB -> {
                val c1 = ColorMath.argbToRgb(startArgb)
                val c2 = ColorMath.argbToRgb(endArgb)
                ColorMath.rgbToArgb(
                    (c1.r + (c2.r - c1.r) * f).roundToInt(),
                    (c1.g + (c2.g - c1.g) * f).roundToInt(),
                    (c1.b + (c2.b - c1.b) * f).roundToInt(),
                    alphaByte
                )
            }
            GradientInterpolationSpace.OKLAB -> {
                val lab1 = ColorMath.argbToOklab(startArgb)
                val lab2 = ColorMath.argbToOklab(endArgb)
                ColorMath.oklabToArgb(
                    L = lab1.l + (lab2.l - lab1.l) * f,
                    a = lab1.a + (lab2.a - lab1.a) * f,
                    b = lab1.b + (lab2.b - lab1.b) * f,
                    alpha = alphaByte
                )
            }
            GradientInterpolationSpace.OKLCH -> {
                val lch1 = ColorMath.argbToOklch(startArgb)
                val lch2 = ColorMath.argbToOklch(endArgb)
                val h = interpolateHueShortestArc(
                    h1 = lch1.h,
                    c1 = lch1.c,
                    h2 = lch2.h,
                    c2 = lch2.c,
                    t = f,
                    achromaticThreshold = 0.004f
                )
                ColorMath.oklchToArgb(
                    L = lch1.l + (lch2.l - lch1.l) * f,
                    C = lch1.c + (lch2.c - lch1.c) * f,
                    H = h,
                    alpha = alphaByte
                )
            }
            GradientInterpolationSpace.HSL -> {
                val hsl1 = ColorMath.argbToHsl(startArgb)
                val hsl2 = ColorMath.argbToHsl(endArgb)
                val h = interpolateHueShortestArc(
                    h1 = hsl1.h,
                    c1 = hsl1.s,
                    h2 = hsl2.h,
                    c2 = hsl2.s,
                    t = f,
                    achromaticThreshold = 0.01f
                )
                ColorMath.hslToArgb(
                    h = h,
                    s = hsl1.s + (hsl2.s - hsl1.s) * f,
                    l = hsl1.l + (hsl2.l - hsl1.l) * f,
                    a = alphaByte
                )
            }
        }
        return rgbArgb to outAlpha
    }

    /**
     * Expands [stops] into smoothly sampled shader stops in [space].
     * For [GradientInterpolationSpace.SRGB], returns the sorted input stops unchanged.
     */
    fun expandStopsForShader(
        stops: List<GradientStop>,
        space: GradientInterpolationSpace,
        subdivisionsPerSegment: Int = 6
    ): List<GradientStop> {
        val sorted = stops.sortedBy { it.position }
        if (sorted.size < 2 || space == GradientInterpolationSpace.SRGB) return sorted

        val sub = subdivisionsPerSegment.coerceIn(2, 12)
        val out = ArrayList<GradientStop>((sorted.size - 1) * sub + 1)
        for (i in 0 until sorted.lastIndex) {
            val s0 = sorted[i]
            val s1 = sorted[i + 1]
            val a0 = s0.resolvedAlpha()
            val a1 = s1.resolvedAlpha()
            out.add(GradientStop(s0.position, s0.colorArgb, a0))
            val segSpan = s1.position - s0.position
            if (segSpan > 0.001f) {
                for (k in 1 until sub) {
                    val frac = k.toFloat() / sub.toFloat()
                    val (argb, alpha) = interpolateColor(s0.colorArgb, a0, s1.colorArgb, a1, frac, space)
                    out.add(
                        GradientStop(
                            position = (s0.position + segSpan * frac).coerceIn(0f, 1f),
                            colorArgb = argb,
                            opacity = alpha
                        )
                    )
                }
            }
        }
        val last = sorted.last()
        out.add(GradientStop(last.position, last.colorArgb, last.resolvedAlpha()))
        return out
    }

    /**
     * Reverses all gradient stop positions (`pos -> 1f - pos`).
     */
    fun reverseStops(stops: List<GradientStop>): List<GradientStop> {
        if (stops.isEmpty()) return stops
        return stops.map { st ->
            st.copy(position = (1f - st.position).coerceIn(0f, 1f))
        }.sortedBy { it.position }
    }

    /**
     * Generates a vivid, harmonious randomized gradient matching the stop count of [currentStops].
     */
    fun randomizeStops(currentStops: List<GradientStop>, seed: Long = System.nanoTime()): List<GradientStop> {
        val count = currentStops.size.coerceIn(2, 6)
        val palette = ColorMath.generateMoodPalette(
            mood = ColorMath.PaletteMood.VIBRANT,
            existing = emptyList(),
            lockedIndices = emptySet(),
            seed = seed
        )
        return List(count) { idx ->
            val pos = if (count <= 1) 0f else idx.toFloat() / (count - 1).toFloat()
            GradientStop(
                position = pos,
                colorArgb = palette[idx % palette.size],
                opacity = 1f
            )
        }
    }

    private fun interpolateHueShortestArc(
        h1: Float,
        c1: Float,
        h2: Float,
        c2: Float,
        t: Float,
        achromaticThreshold: Float
    ): Float {
        if (c1 < achromaticThreshold && c2 < achromaticThreshold) return 0f
        if (c1 < achromaticThreshold) return h2
        if (c2 < achromaticThreshold) return h1
        var diff = ((h2 - h1) % 360f + 540f) % 360f - 180f
        if (abs(diff) > 180f) diff = 0f
        return ((h1 + diff * t) % 360f + 360f) % 360f
    }
}
