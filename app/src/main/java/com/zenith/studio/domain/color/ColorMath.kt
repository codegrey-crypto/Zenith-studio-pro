package com.zenith.studio.domain.color

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import androidx.compose.runtime.Immutable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure zero-dependency Kotlin Color Science Engine inspired by `delphi.tools`:
 * - Exact conversions: sRGB <-> Linear sRGB <-> OKLAB <-> OKLCH, plus RGB <-> HSL <-> HSV
 * - WCAG 2.1 relative luminance, contrast ratio (`1.0..21.0`), AA/AAA badges, and `autoFixContrast`
 * - All 10 classical + modern Color Harmony rules
 * - Color-Blindness simulation matrices (Protanopia, Deuteranopia, Tritanopia, Achromatopsia)
 * - Curated offline palette collections with global H/S/L shift + mood/theory generator
 * - Fast quantized dominant-color Image Palette Extractor (5 swatches)
 */
object ColorMath {

    @Immutable
    data class Rgb(val r: Int, val g: Int, val b: Int)

    @Immutable
    data class Hsl(val h: Float, val s: Float, val l: Float) // h: 0..360, s: 0..1, l: 0..1

    @Immutable
    data class Hsv(val h: Float, val s: Float, val v: Float) // h: 0..360, s: 0..1, v: 0..1

    @Immutable
    data class Oklab(val l: Float, val a: Float, val b: Float) // l: 0..1

    @Immutable
    data class Oklch(val l: Float, val c: Float, val h: Float) // l: 0..1, c: 0..0.4, h: 0..360

    @Immutable
    data class WcagContrastResult(
        val ratio: Float,
        val aaNormal: Boolean,
        val aaaNormal: Boolean,
        val aaLarge: Boolean,
        val aaaLarge: Boolean
    ) {
        val gradeLabel: String
            get() = when {
                aaaNormal -> "AAA"
                aaNormal -> "AA"
                aaLarge -> "AA Large"
                else -> "Fail"
            }
    }

    enum class ColorSpaceTab(val label: String) {
        RGB("RGB"),
        HSL("HSL"),
        HSV("HSV"),
        OKLCH("OKLCH")
    }

    enum class HarmonyRule(val label: String, val offsetsDeg: FloatArray) {
        COMPLEMENTARY("Complementary", floatArrayOf(0f, 180f)),
        ANALOGOUS("Analogous", floatArrayOf(-30f, 0f, 30f)),
        TRIADIC("Triadic", floatArrayOf(0f, 120f, 240f)),
        SPLIT_COMP("Split-Comp", floatArrayOf(0f, 150f, 210f)),
        TETRADIC("Tetradic", floatArrayOf(0f, 60f, 180f, 240f)),
        SQUARE("Square", floatArrayOf(0f, 90f, 180f, 270f)),
        DOUBLE_COMP("Double-Comp", floatArrayOf(0f, 30f, 180f, 210f)),
        MONOCHROMATIC("Monochromatic", floatArrayOf(0f)),
        GOLDEN_RATIO("Golden Ratio", floatArrayOf(0f, 137.508f, 275.016f, 52.524f)),
        SPLIT_TETRADIC("Split-Tetradic", floatArrayOf(0f, 30f, 150f, 210f))
    }

    enum class ColorBlindnessMode(val label: String, val shortLabel: String) {
        NONE("Normal Vision", "Normal"),
        PROTANOPIA("Protanopia (No Red)", "Protan"),
        DEUTERANOPIA("Deuteranopia (No Green)", "Deutan"),
        TRITANOPIA("Tritanopia (No Blue)", "Tritan"),
        ACHROMATOPSIA("Achromatopsia (Mono)", "Mono")
    }

    enum class PaletteMood(val label: String) {
        VIBRANT("Vibrant"),
        PASTEL("Pastel"),
        DARK_MOODY("Moody"),
        WARM("Warm"),
        COOL("Cool"),
        EARTHY("Earthy")
    }

    @Immutable
    data class CuratedPalette(
        val id: String,
        val name: String,
        val category: String,
        val colors: List<Long>
    )

    val CURATED_PALETTES: List<CuratedPalette> = listOf(
        CuratedPalette("ed_vogue", "Editorial Ink", "Editorial", listOf(0xFF111111L, 0xFFF5F1E8L, 0xFFC84B31L, 0xFF2D4263L, 0xFFD9C5B2L)),
        CuratedPalette("ed_print", "Print Press", "Editorial", listOf(0xFF1B1F23L, 0xFFEAE3D2L, 0xFFB83B5EL, 0xFF6A2C70L, 0xFFF08A5DL)),
        CuratedPalette("mod_cyber", "Modern Pulse", "Modern", listOf(0xFF0B1020L, 0xFF2563EBL, 0xFF06B6D4L, 0xFF10B981L, 0xFFF8FAFC)),
        CuratedPalette("mod_studio", "Swiss Grid", "Modern", listOf(0xFF0F172AL, 0xFFEF4444L, 0xFFFACC15L, 0xFF3B82F6L, 0xFFE2E8F0L)),
        CuratedPalette("mood_noir", "Velvet Noir", "Moody", listOf(0xFF09090BL, 0xFF1E1B4BL, 0xFF4C1D95L, 0xFFBE185DL, 0xFFF43F5EL)),
        CuratedPalette("mood_forest", "Deep Moss", "Moody", listOf(0xFF0C1618L, 0xFF1B4332L, 0xFF40916CL, 0xFFD4A373L, 0xFFFAEDCDL)),
        CuratedPalette("pas_bloom", "Soft Bloom", "Pastel", listOf(0xFFFFD6E0L, 0xFFFFEF9FL, 0xFFC1FBA4L, 0xFF7BF1A8L, 0xFF90F1EFL)),
        CuratedPalette("pas_cloud", "Peach Cloud", "Pastel", listOf(0xFFFDE2E4L, 0xFFFAD2E1L, 0xFFE2ECE9L, 0xFFBEE1E6L, 0xFFCDD1E8L)),
        CuratedPalette("scandi_nord", "Nordic Timber", "Scandinavian", listOf(0xFF2E3440L, 0xFF4C566AL, 0xFF88C0D0L, 0xFFD8DEE9L, 0xFFEBCB8BL)),
        CuratedPalette("scandi_fjord", "Quiet Fjord", "Scandinavian", listOf(0xFF222831L, 0xFF393E46L, 0xFF76ABAE, 0xFFEEEEEE, 0xFFD6B892L)),
        CuratedPalette("jp_kyoto", "Kyoto Autumn", "Japanese", listOf(0xFF2B2118L, 0xFF9B2226L, 0xFFCA6702L, 0xFFE9D8A6L, 0xFF0A9396L)),
        CuratedPalette("jp_wabi", "Wabi-Sabi", "Japanese", listOf(0xFF2F3E46L, 0xFF52796FL, 0xFF84A98CL, 0xFFCAD2C5L, 0xFFD4A59AL))
    )

    fun argbToRgb(argb: Long): Rgb = Rgb(
        r = ((argb shr 16) and 0xFFL).toInt(),
        g = ((argb shr 8) and 0xFFL).toInt(),
        b = (argb and 0xFFL).toInt()
    )

    fun rgbToArgb(r: Int, g: Int, b: Int, a: Int = 255): Long {
        val ai = a.coerceIn(0, 255).toLong()
        val ri = r.coerceIn(0, 255).toLong()
        val gi = g.coerceIn(0, 255).toLong()
        val bi = b.coerceIn(0, 255).toLong()
        return (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    fun formatHex(argb: Long): String =
        String.format("#%06X", (argb and 0xFFFFFFL).toInt())

    // --- RGB <-> HSL ---

    fun argbToHsl(argb: Long): Hsl {
        val rgb = argbToRgb(argb)
        val r = rgb.r / 255f
        val g = rgb.g / 255f
        val b = rgb.b / 255f
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        val l = (maxC + minC) * 0.5f
        val d = maxC - minC
        val s = if (d < 1e-6f) 0f else d / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-6f)
        val h = when {
            d < 1e-6f -> 0f
            maxC == r -> (((g - b) / d) % 6f) * 60f
            maxC == g -> (((b - r) / d) + 2f) * 60f
            else -> (((r - g) / d) + 4f) * 60f
        }.let { (it + 360f) % 360f }
        return Hsl(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    fun hslToArgb(h: Float, s: Float, l: Float, a: Int = 255): Long {
        val hue = ((h % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val lig = l.coerceIn(0f, 1f)
        val c = (1f - abs(2f * lig - 1f)) * sat
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = lig - c * 0.5f
        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return rgbToArgb(
            ((r1 + m) * 255f).roundToInt(),
            ((g1 + m) * 255f).roundToInt(),
            ((b1 + m) * 255f).roundToInt(),
            a
        )
    }

    // --- RGB <-> HSV ---

    fun argbToHsv(argb: Long): Hsv {
        val rgb = argbToRgb(argb)
        val r = rgb.r / 255f
        val g = rgb.g / 255f
        val b = rgb.b / 255f
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        val d = maxC - minC
        val h = when {
            d < 1e-6f -> 0f
            maxC == r -> (((g - b) / d) % 6f) * 60f
            maxC == g -> (((b - r) / d) + 2f) * 60f
            else -> (((r - g) / d) + 4f) * 60f
        }.let { (it + 360f) % 360f }
        val s = if (maxC < 1e-6f) 0f else d / maxC
        return Hsv(h, s.coerceIn(0f, 1f), maxC.coerceIn(0f, 1f))
    }

    fun hsvToArgb(h: Float, s: Float, v: Float, a: Int = 255): Long {
        val hue = ((h % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val value = v.coerceIn(0f, 1f)
        val c = value * sat
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = value - c
        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return rgbToArgb(
            ((r1 + m) * 255f).roundToInt(),
            ((g1 + m) * 255f).roundToInt(),
            ((b1 + m) * 255f).roundToInt(),
            a
        )
    }

    // --- sRGB <-> Linear sRGB <-> OKLAB <-> OKLCH (Björn Ottosson exact matrices) ---

    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double {
        val clamped = c.coerceIn(0.0, 1.0)
        return if (clamped <= 0.0031308) 12.92 * clamped else 1.055 * clamped.pow(1.0 / 2.4) - 0.055
    }

    fun argbToOklab(argb: Long): Oklab {
        val rgb = argbToRgb(argb)
        val r = srgbToLinear(rgb.r / 255.0)
        val g = srgbToLinear(rgb.g / 255.0)
        val b = srgbToLinear(rgb.b / 255.0)

        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)

        val L = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
        val A = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
        val B = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
        return Oklab(L.toFloat(), A.toFloat(), B.toFloat())
    }

    fun oklabToArgb(L: Float, a: Float, b: Float, alpha: Int = 255): Long {
        val ld = L.toDouble()
        val ad = a.toDouble()
        val bd = b.toDouble()

        val l_ = ld + 0.3963377774 * ad + 0.2158037573 * bd
        val m_ = ld - 0.1055613458 * ad - 0.0638541728 * bd
        val s_ = ld - 0.0894841775 * ad - 1.2914855480 * bd

        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_

        val rLin = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        val gLin = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        val bLin = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s

        return rgbToArgb(
            (linearToSrgb(rLin) * 255.0).roundToInt(),
            (linearToSrgb(gLin) * 255.0).roundToInt(),
            (linearToSrgb(bLin) * 255.0).roundToInt(),
            alpha
        )
    }

    fun argbToOklch(argb: Long): Oklch {
        val lab = argbToOklab(argb)
        val c = hypot(lab.a.toDouble(), lab.b.toDouble()).toFloat()
        val h = if (c < 1e-5f) 0f else ((atan2(lab.b.toDouble(), lab.a.toDouble()) * 180.0 / PI).toFloat() + 360f) % 360f
        return Oklch(lab.l.coerceIn(0f, 1f), c.coerceIn(0f, 0.4f), h)
    }

    fun oklchToArgb(L: Float, C: Float, H: Float, alpha: Int = 255): Long {
        val rad = H.toDouble() * PI / 180.0
        val a = (C.coerceAtLeast(0f) * cos(rad)).toFloat()
        val b = (C.coerceAtLeast(0f) * sin(rad)).toFloat()
        return oklabToArgb(L.coerceIn(0f, 1f), a, b, alpha)
    }

    // --- WCAG 2.1 Contrast & Auto-Fix ---

    fun relativeLuminance(argb: Long): Double {
        val rgb = argbToRgb(argb)
        val r = srgbToLinear(rgb.r / 255.0)
        val g = srgbToLinear(rgb.g / 255.0)
        val b = srgbToLinear(rgb.b / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(fgArgb: Long, bgArgb: Long): Float {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return ((lighter + 0.05) / (darker + 0.05)).toFloat()
    }

    fun evaluateWcag(fgArgb: Long, bgArgb: Long): WcagContrastResult {
        val r = contrastRatio(fgArgb, bgArgb)
        return WcagContrastResult(
            ratio = r,
            aaNormal = r >= 4.5f,
            aaaNormal = r >= 7.0f,
            aaLarge = r >= 3.0f,
            aaaLarge = r >= 4.5f
        )
    }

    /**
     * Adjusts foreground OKLCH Lightness (preserving Hue and Chroma as closely as possible)
     * until the contrast ratio against [bgArgb] meets or exceeds [targetRatio] (default WCAG AA 4.5:1).
     */
    fun autoFixContrast(fgArgb: Long, bgArgb: Long, targetRatio: Float = 4.5f): Long {
        if (contrastRatio(fgArgb, bgArgb) >= targetRatio) return fgArgb
        val oklch = argbToOklch(fgArgb)
        val bgLum = relativeLuminance(bgArgb)
        val preferLighter = bgLum < 0.35

        fun searchDirection(goLighter: Boolean): Long? {
            var lo = if (goLighter) oklch.l else 0f
            var hi = if (goLighter) 1f else oklch.l
            var best: Long? = null
            repeat(18) {
                val mid = (lo + hi) * 0.5f
                val candidate = oklchToArgb(mid, oklch.c, oklch.h)
                if (contrastRatio(candidate, bgArgb) >= targetRatio) {
                    best = candidate
                    if (goLighter) hi = mid else lo = mid
                } else {
                    if (goLighter) lo = mid else hi = mid
                }
            }
            return best
        }

        return searchDirection(preferLighter)
            ?: searchDirection(!preferLighter)
            ?: if (bgLum < 0.5) 0xFFFFFFFFL else 0xFF0A0E14L
    }

    // --- 10 Harmony Rules ---

    fun generateHarmony(baseArgb: Long, rule: HarmonyRule): List<Long> {
        val base = argbToOklch(baseArgb)
        if (rule == HarmonyRule.MONOCHROMATIC) {
            return listOf(0.24f, 0.42f, base.l.coerceIn(0.18f, 0.88f), 0.72f, 0.88f)
                .map { l -> oklchToArgb(l, (base.c * (1f - abs(l - 0.55f) * 0.4f)).coerceAtLeast(0.01f), base.h) }
        }
        return rule.offsetsDeg.map { offset ->
            val h = ((base.h + offset) % 360f + 360f) % 360f
            oklchToArgb(base.l, base.c, h)
        }
    }

    // --- Color-Blindness Simulation Matrices (Viénot / Brettel approximation) ---

    fun colorBlindnessMatrix(mode: ColorBlindnessMode): FloatArray = when (mode) {
        ColorBlindnessMode.NONE -> floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
        ColorBlindnessMode.PROTANOPIA -> floatArrayOf(
            0.567f, 0.433f, 0.000f, 0f, 0f,
            0.558f, 0.442f, 0.000f, 0f, 0f,
            0.000f, 0.242f, 0.758f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
        ColorBlindnessMode.DEUTERANOPIA -> floatArrayOf(
            0.625f, 0.375f, 0.000f, 0f, 0f,
            0.700f, 0.300f, 0.000f, 0f, 0f,
            0.000f, 0.300f, 0.700f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
        ColorBlindnessMode.TRITANOPIA -> floatArrayOf(
            0.950f, 0.050f, 0.000f, 0f, 0f,
            0.000f, 0.433f, 0.567f, 0f, 0f,
            0.000f, 0.475f, 0.525f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
        ColorBlindnessMode.ACHROMATOPSIA -> floatArrayOf(
            0.299f, 0.587f, 0.114f, 0f, 0f,
            0.299f, 0.587f, 0.114f, 0f, 0f,
            0.299f, 0.587f, 0.114f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    }

    fun toAndroidColorMatrix(mode: ColorBlindnessMode): ColorMatrix =
        ColorMatrix(colorBlindnessMatrix(mode))

    fun simulateColorBlindness(argb: Long, mode: ColorBlindnessMode): Long {
        if (mode == ColorBlindnessMode.NONE) return argb
        val m = colorBlindnessMatrix(mode)
        val a = ((argb ushr 24) and 0xFFL).toInt()
        val r = ((argb shr 16) and 0xFFL).toFloat()
        val g = ((argb shr 8) and 0xFFL).toFloat()
        val b = (argb and 0xFFL).toFloat()
        val nr = (m[0] * r + m[1] * g + m[2] * b).roundToInt()
        val ng = (m[5] * r + m[6] * g + m[7] * b).roundToInt()
        val nb = (m[10] * r + m[11] * g + m[12] * b).roundToInt()
        return rgbToArgb(nr, ng, nb, a)
    }

    // --- Curated Palette Shift & Mood Generator ---

    fun shiftPaletteHsl(
        colors: List<Long>,
        hueDeltaDeg: Float,
        satDelta: Float,
        lightDelta: Float
    ): List<Long> {
        if (abs(hueDeltaDeg) < 0.01f && abs(satDelta) < 0.001f && abs(lightDelta) < 0.001f) return colors
        return colors.map { argb ->
            val hsl = argbToHsl(argb)
            hslToArgb(
                h = (hsl.h + hueDeltaDeg + 360f) % 360f,
                s = (hsl.s + satDelta).coerceIn(0f, 1f),
                l = (hsl.l + lightDelta).coerceIn(0.03f, 0.97f)
            )
        }
    }

    fun generateMoodPalette(
        mood: PaletteMood,
        existing: List<Long>,
        lockedIndices: Set<Int>,
        seed: Long = System.nanoTime()
    ): List<Long> {
        val rng = Random(seed)
        val baseHue = when (mood) {
            PaletteMood.WARM -> rng.nextFloat() * 75f
            PaletteMood.COOL -> 170f + rng.nextFloat() * 110f
            PaletteMood.EARTHY -> 18f + rng.nextFloat() * 72f
            else -> rng.nextFloat() * 360f
        }
        val offsets = floatArrayOf(0f, 28f, 137.5f, 185f, 320f)
        return List(5) { idx ->
            if (idx in lockedIndices && idx < existing.size) {
                existing[idx]
            } else {
                val h = (baseHue + offsets[idx] + rng.nextFloat() * 14f - 7f + 360f) % 360f
                val (l, c) = when (mood) {
                    PaletteMood.VIBRANT -> (0.48f + idx * 0.08f).coerceIn(0.32f, 0.82f) to (0.18f + rng.nextFloat() * 0.08f)
                    PaletteMood.PASTEL -> (0.80f + rng.nextFloat() * 0.11f) to (0.06f + rng.nextFloat() * 0.05f)
                    PaletteMood.DARK_MOODY -> (0.18f + idx * 0.11f).coerceIn(0.14f, 0.68f) to (0.08f + rng.nextFloat() * 0.08f)
                    PaletteMood.WARM -> (0.35f + idx * 0.12f).coerceIn(0.25f, 0.85f) to (0.13f + rng.nextFloat() * 0.07f)
                    PaletteMood.COOL -> (0.30f + idx * 0.13f).coerceIn(0.22f, 0.85f) to (0.11f + rng.nextFloat() * 0.08f)
                    PaletteMood.EARTHY -> (0.28f + idx * 0.12f).coerceIn(0.22f, 0.82f) to (0.05f + rng.nextFloat() * 0.06f)
                }
                oklchToArgb(l, c, h)
            }
        }
    }

    /**
     * Extracts up to [count] visually distinct dominant colors from [bitmap] in O(W*H) downsampled
     * time (zero external dependencies, safe for low-end Android devices).
     */
    fun extractDominantColors(bitmap: Bitmap, count: Int = 5): List<Long> {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return emptyList()
        val stepX = (bitmap.width / 32).coerceAtLeast(1)
        val stepY = (bitmap.height / 32).coerceAtLeast(1)
        val buckets = HashMap<Int, LongArray>() // key -> [count, sumR, sumG, sumB]

        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val px = bitmap.getPixel(x, y)
                val a = (px ushr 24) and 0xFF
                if (a >= 96) {
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                    val acc = buckets.getOrPut(key) { LongArray(4) }
                    acc[0]++
                    acc[1] += r
                    acc[2] += g
                    acc[3] += b
                }
                x += stepX
            }
            y += stepY
        }

        val sorted = buckets.values
            .sortedByDescending { it[0] }
            .map { acc ->
                val n = acc[0].coerceAtLeast(1L)
                rgbToArgb((acc[1] / n).toInt(), (acc[2] / n).toInt(), (acc[3] / n).toInt())
            }

        val selected = ArrayList<Long>(count)
        for (candidate in sorted) {
            if (selected.size >= count) break
            val candLab = argbToOklab(candidate)
            val tooClose = selected.any { prev ->
                val prevLab = argbToOklab(prev)
                val dl = candLab.l - prevLab.l
                val da = candLab.a - prevLab.a
                val db = candLab.b - prevLab.b
                (dl * dl + da * da + db * db) < 0.012f
            }
            if (!tooClose) selected.add(candidate)
        }
        for (candidate in sorted) {
            if (selected.size >= count) break
            if (candidate !in selected) selected.add(candidate)
        }
        return selected
    }
}
