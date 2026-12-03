package com.zenith.studio.domain.rendering

import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import com.zenith.studio.data.models.ColorProfile
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.ImageAdjustAndCropState
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Computes hardware-accelerated [ColorMatrix] chains for color profiles, image adjustments,
 * and color FX with strict Alpha Row Protection (`0f, 0f, 0f, 1f, 0f`) so adjusting Exposure,
 * Contrast, or Brightness never reduces layer opacity or corrupts the alpha channel.
 */
object ColorProfileEngine {

    private fun lockAlphaRow(matrix: ColorMatrix) {
        val v = matrix.values
        v[15] = 0f
        v[16] = 0f
        v[17] = 0f
        v[18] = 1f
        v[19] = 0f
    }

    private fun lockAndroidAlphaRow(values: FloatArray) {
        if (values.size >= 20) {
            values[15] = 0f
            values[16] = 0f
            values[17] = 0f
            values[18] = 1f
            values[19] = 0f
        }
    }

    /**
     * Maps a color according to the active [ColorProfile] (`RGB` vs `CMYK` soft-proof gamut)
     * while strictly preserving `color.alpha`.
     */
    fun applyColorProfile(color: Color, profile: ColorProfile): Color {
        if (profile == ColorProfile.RGB) return color
        val r = color.red
        val g = color.green
        val b = color.blue
        val k = 1f - maxOf(r, g, b)
        if (k >= 0.999f) return Color(0.05f, 0.05f, 0.06f, color.alpha)
        val c = ((1f - r - k) / (1f - k)).coerceIn(0f, 0.92f)
        val m = ((1f - g - k) / (1f - k)).coerceIn(0f, 0.92f)
        val y = ((1f - b - k) / (1f - k)).coerceIn(0f, 0.94f)
        val softK = (k * 0.92f).coerceIn(0f, 0.92f)
        val outR = ((1f - c) * (1f - softK)).coerceIn(0f, 1f)
        val outG = ((1f - m) * (1f - softK)).coerceIn(0f, 1f)
        val outB = ((1f - y) * (1f - softK)).coerceIn(0f, 1f)
        return Color(outR, outG, outB, color.alpha)
    }

    /**
     * Builds a Compose [ColorFilter] for [ImageAdjustAndCropState] + [fxStack] with strict
     * 4th-row alpha preservation (`0, 0, 0, 1, 0`).
     */
    fun buildColorFilterForFxStack(
        fxStack: List<FxEffectInstance>,
        imageAdjust: ImageAdjustAndCropState? = null
    ): ColorFilter? {
        val activeColorFx = fxStack.filter { it.enabled && isColorMatrixFx(it.typeId) }
        val hasImgAdj = imageAdjust != null && (
            imageAdjust.brightness != 0f ||
                imageAdjust.contrast != 1f ||
                imageAdjust.saturation != 1f ||
                imageAdjust.tintIntensity > 0.001f
            )
        if (activeColorFx.isEmpty() && !hasImgAdj) return null

        val combinedMatrix = ColorMatrix()

        if (hasImgAdj && imageAdjust != null) {
            val cScale = imageAdjust.contrast.coerceIn(0.1f, 2.5f)
            val cOffset = (1f - cScale) * 127.5f + imageAdjust.brightness * 120f
            val tintStrength = imageAdjust.tintIntensity.coerceIn(0f, 1f) * 45f
            val tr = (((imageAdjust.tintColorArgb shr 16) and 0xFFL) / 255f - 0.5f) * tintStrength
            val tg = (((imageAdjust.tintColorArgb shr 8) and 0xFFL) / 255f - 0.5f) * tintStrength
            val tb = ((imageAdjust.tintColorArgb and 0xFFL) / 255f - 0.5f) * tintStrength

            val adjMat = ColorMatrix(
                floatArrayOf(
                    cScale, 0f, 0f, 0f, cOffset + tr,
                    0f, cScale, 0f, 0f, cOffset + tg,
                    0f, 0f, cScale, 0f, cOffset + tb,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            lockAlphaRow(adjMat)
            combinedMatrix.timesAssign(adjMat)
            if (imageAdjust.saturation != 1f) {
                val satMat = ColorMatrix().apply {
                    setToSaturation(imageAdjust.saturation.coerceAtLeast(0f))
                }
                lockAlphaRow(satMat)
                combinedMatrix.timesAssign(satMat)
            }
            lockAlphaRow(combinedMatrix)
        }

        for (fx in activeColorFx) {
            val stepMatrix = ColorMatrix()
            val strength = fx.intensity.coerceIn(0f, 1f)

            when (fx.typeId) {
                "grayscale", "color_grayscale" -> {
                    val temp = ColorMatrix()
                    temp.setToSaturation(1f - strength)
                    stepMatrix.timesAssign(temp)
                }
                "sepia", "color_sepia" -> {
                    val temp = ColorMatrix()
                    temp.setToSaturation(1f - strength * 0.85f)
                    val sepiaTint = ColorMatrix(
                        floatArrayOf(
                            1f + 0.25f * strength, 0f, 0f, 0f, 18f * strength,
                            0f, 1f + 0.08f * strength, 0f, 0f, 8f * strength,
                            0f, 0f, 1f - 0.20f * strength, 0f, -15f * strength,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    temp.timesAssign(sepiaTint)
                    stepMatrix.timesAssign(temp)
                }
                "invert", "invert_tonal" -> {
                    val s = 1f - 2f * strength
                    val t = 255f * strength
                    val inv = ColorMatrix(
                        floatArrayOf(
                            s, 0f, 0f, 0f, t,
                            0f, s, 0f, 0f, t,
                            0f, 0f, s, 0f, t,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    stepMatrix.timesAssign(inv)
                }
                "brightness" -> {
                    val brightParam = fx.params["brightness"]
                    val offset = if (brightParam != null) {
                        (brightParam / 100f) * 140f * strength
                    } else {
                        (strength - 0.5f) * 180f
                    }
                    val bMat = ColorMatrix(
                        floatArrayOf(
                            1f, 0f, 0f, 0f, offset,
                            0f, 1f, 0f, 0f, offset,
                            0f, 0f, 1f, 0f, offset,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    stepMatrix.timesAssign(bMat)
                }
                "contrast" -> {
                    val contrastParam = fx.params["contrast"]
                    val scale = if (contrastParam != null) {
                        ((100f + contrastParam * strength) / 100f).coerceAtLeast(0.05f).pow(1.6f)
                    } else {
                        0.4f + strength * 1.8f
                    }
                    val pivot = fx.params["pivot"] ?: 0.5f
                    val translate = (1f - scale) * pivot * 255f
                    val cMat = ColorMatrix(
                        floatArrayOf(
                            scale, 0f, 0f, 0f, translate,
                            0f, scale, 0f, 0f, translate,
                            0f, 0f, scale, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    stepMatrix.timesAssign(cMat)
                }
                "exposure" -> {
                    val stops = fx.params["stops"] ?: ((strength - 0.3f) * 2.5f)
                    val mult = 2.0f.pow(stops * strength)
                    val offset = (fx.params["offset"] ?: 0f) * 128f * strength
                    val eMat = ColorMatrix(
                        floatArrayOf(
                            mult, 0f, 0f, 0f, offset,
                            0f, mult, 0f, 0f, offset,
                            0f, 0f, mult, 0f, offset,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    stepMatrix.timesAssign(eMat)
                }
                "saturation" -> {
                    val satParam = fx.params["saturation"]
                    val satFactor = if (satParam != null) {
                        (1f + (satParam / 100f) * strength).coerceAtLeast(0f)
                    } else {
                        strength * 2.4f
                    }
                    val temp = ColorMatrix()
                    temp.setToSaturation(satFactor)
                    stepMatrix.timesAssign(temp)
                }
                "hue_shift" -> {
                    val deg = (fx.params["hue_shift"] ?: ((fx.secondaryParam - 0.5f) * 360f)) * strength
                    val rad = (deg * Math.PI / 180.0).toFloat()
                    val cosVal = cos(rad)
                    val sinVal = sin(rad)
                    val lumR = 0.213f
                    val lumG = 0.715f
                    val lumB = 0.072f
                    val hueMat = ColorMatrix(
                        floatArrayOf(
                            lumR + cosVal * (1f - lumR) + sinVal * (-lumR),
                            lumG + cosVal * (-lumG) + sinVal * (-lumG),
                            lumB + cosVal * (-lumB) + sinVal * (1f - lumB),
                            0f, 0f,
                            lumR + cosVal * (-lumR) + sinVal * 0.143f,
                            lumG + cosVal * (1f - lumG) + sinVal * 0.140f,
                            lumB + cosVal * (-lumB) + sinVal * (-0.283f),
                            0f, 0f,
                            lumR + cosVal * (-lumR) + sinVal * (-(1f - lumR)),
                            lumG + cosVal * (-lumG) + sinVal * lumG,
                            lumB + cosVal * (1f - lumB) + sinVal * lumB,
                            0f, 0f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    stepMatrix.timesAssign(hueMat)
                }
                "color_temp" -> {
                    val tempVal = (fx.params["temperature"] ?: ((strength - 0.5f) * 100f)) * strength
                    val tintVal = (fx.params["tint"] ?: 0f) * strength
                    val ctMat = ColorMatrix(
                        floatArrayOf(
                            1f, 0f, 0f, 0f, tempVal * 0.65f,
                            0f, 1f, 0f, 0f, -tintVal * 0.45f,
                            0f, 0f, 1f, 0f, -tempVal * 0.65f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    stepMatrix.timesAssign(ctMat)
                }
                "rgb_mixer", "color_rgb" -> {
                    val rGain = (fx.params["red_gain"] ?: 100f) / 100f
                    val gGain = (fx.params["green_gain"] ?: 100f) / 100f
                    val bGain = (fx.params["blue_gain"] ?: 100f) / 100f
                    val mMat = ColorMatrix(
                        floatArrayOf(
                            1f + (rGain - 1f) * strength, 0f, 0f, 0f, 0f,
                            0f, 1f + (gGain - 1f) * strength, 0f, 0f, 0f,
                            0f, 0f, 1f + (bGain - 1f) * strength, 0f, 0f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    stepMatrix.timesAssign(mMat)
                }
            }

            lockAlphaRow(stepMatrix)
            combinedMatrix.timesAssign(stepMatrix)
            lockAlphaRow(combinedMatrix)
        }

        return ColorFilter.colorMatrix(combinedMatrix)
    }

    fun buildAndroidColorMatrixFilter(fxStack: List<FxEffectInstance>): ColorMatrixColorFilter? {
        val composeFilter = buildColorFilterForFxStack(fxStack) ?: return null
        val cm = AndroidColorMatrix()
        val arr = cm.array
        lockAndroidAlphaRow(arr)
        return ColorMatrixColorFilter(AndroidColorMatrix(arr))
    }

    private fun isColorMatrixFx(typeId: String): Boolean {
        return typeId in setOf(
            "grayscale", "color_grayscale",
            "sepia", "color_sepia",
            "invert", "invert_tonal",
            "brightness", "contrast",
            "exposure", "saturation",
            "hue_shift", "color_temp",
            "rgb_mixer", "color_rgb"
        )
    }
}
