package com.zenith.studio.effects.packs

import android.graphics.Bitmap
import android.graphics.Color
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pack 1: Color Adjustments, Camera Raw (16-Param), and Error-Diffusion/Bayer Dithering Pack.
 *
 * Strictly preserves source alpha (`src.a` / `(px ushr 24) and 0xFF`) across all exposure,
 * contrast, brightness, and tonal transforms, operating on unpremultiplied RGB channels so
 * layers never become transparent when adjusting exposure or contrast.
 */
object ColorAdjustEffectsPack {

    const val AGSL_PREMULTIPLIED_COLOR_ADJUST_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float exposureEv;
        uniform float brightness;
        uniform float contrast;
        uniform float saturation;
        uniform float vibrance;
        uniform float highlights;
        uniform float shadows;
        uniform float whites;
        uniform float blacks;
        uniform float temperature;
        uniform float tint;
        uniform float dehaze;
        uniform float vignette;

        vec3 applyColorMath(vec3 rgb) {
            // 1. Exposure (EV stops) & Brightness
            vec3 c = rgb * exp2(exposureEv) + (brightness * 0.005);

            // 2. White Balance (Temperature & Tint)
            c.r += temperature * 0.0032;
            c.b -= temperature * 0.0032;
            c.g -= tint * 0.0026;
            c.r += tint * 0.0013;
            c.b += tint * 0.0013;

            // 3. Dehaze (Dark-channel atmospheric transmission recovery)
            if (abs(dehaze) > 0.001) {
                float minCh = min(c.r, min(c.g, c.b));
                float t = clamp(1.0 - dehaze * 0.0065 * minCh, 0.22, 1.8);
                c = (c - 0.85 * (1.0 - t)) / max(t, 0.22);
            }

            // 4. Highlights, Shadows, Whites, Blacks tonal zones
            float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
            float shadowMask = pow(clamp(1.0 - luma, 0.0, 1.0), 1.8);
            float highlightMask = pow(clamp(luma, 0.0, 1.0), 1.8);
            float blackMask = pow(clamp(1.0 - luma, 0.0, 1.0), 3.4);
            float whiteMask = pow(clamp(luma, 0.0, 1.0), 3.4);
            c += shadowMask * (shadows * 0.0042)
               + highlightMask * (highlights * 0.0042)
               + whiteMask * (whites * 0.0038)
               + blackMask * (blacks * 0.0038);

            // 5. Contrast around 0.5 pivot
            float contrastScale = max(0.05, 1.0 + contrast * 0.012);
            c = (c - 0.5) * contrastScale + 0.5;

            // 6. Saturation & Skin-Safe Vibrance
            float newLuma = dot(c, vec3(0.2126, 0.7152, 0.0722));
            float maxC = max(c.r, max(c.g, c.b));
            float minC = min(c.r, min(c.g, c.b));
            float curSat = maxC - minC;
            float vibBoost = (vibrance * 0.01) * (1.0 - curSat);
            float totalSat = max(0.0, 1.0 + (saturation * 0.01) + vibBoost);
            c = mix(vec3(newLuma), c, totalSat);

            return clamp(c, 0.0, 1.0);
        }

        vec4 main(vec2 fragCoord) {
            vec4 src = image.eval(fragCoord);
            if (src.a <= 0.0001) return vec4(0.0);
            vec3 unpremultiplied = src.rgb / src.a;
            vec3 adjusted = applyColorMath(unpremultiplied);
            if (abs(vignette) > 0.001) {
                vec2 uv = (fragCoord / max(resolution, vec2(1.0))) - vec2(0.5);
                float r2 = dot(uv, uv) * 2.4;
                float vigFactor = clamp(1.0 - (vignette * 0.01) * smoothstep(0.15, 0.95, r2), 0.0, 2.0);
                adjusted = clamp(adjusted * vigFactor, 0.0, 1.0);
            }
            return vec4(clamp(adjusted, 0.0, 1.0) * src.a, src.a);
        }
    """

    private val BAYER_4X4 = arrayOf(
        floatArrayOf(0f / 16f, 8f / 16f, 2f / 16f, 10f / 16f),
        floatArrayOf(12f / 16f, 4f / 16f, 14f / 16f, 6f / 16f),
        floatArrayOf(3f / 16f, 11f / 16f, 1f / 16f, 9f / 16f),
        floatArrayOf(15f / 16f, 7f / 16f, 13f / 16f, 5f / 16f)
    )

    private val BAYER_8X8 = Array(8) { y ->
        FloatArray(8) { x ->
            val b4 = BAYER_4X4[y and 3][x and 3] * 16f
            val q = ((y shr 2) shl 1) or (x shr 2)
            val quadOffset = when (q) {
                0 -> 0f
                1 -> 2f
                2 -> 3f
                else -> 1f
            }
            (4f * b4 + quadOffset) / 64f
        }
    }

    val DEFINITIONS: Map<String, EffectPackDefinition> by lazy {
        listOf(
            buildGradientFlowDef(),
            buildDitheringDef(),
            buildExposureDef(),
            buildBrightnessDef(),
            buildContrastDef(),
            buildSaturationDef(),
            buildHueShiftDef(),
            buildVignetteDef(),
            buildVignetteFocus2Def(),
            buildFastAdjustingDef("fast_adjusting", "Fast Adjusting"),
            buildFastAdjustingDef("camera_raw", "Camera Raw (16-Param Grading)"),
            buildGrayscaleDef(),
            buildSepiaDef(),
            buildRgbMixerDef(),
            buildHighlightsDef(),
            buildShadowsDef(),
            buildColorTempDef(),
            buildReplaceColorDef(),
            buildChromaKeyDef(),
            buildColorBalanceDef(),
            buildInvertDef(),
            buildThresholdDef(),
            buildPosterizeDef()
        ).associateBy { it.typeId }
    }

    const val AGSL_GRADIENT_FLOW_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float phase;
        uniform float spatialFreq;
        uniform float warpAmp;
        uniform float invScale;
        uniform float cosR;
        uniform float sinR;
        uniform float2 offsetNorm;
        uniform float2 invStretch;
        uniform float alphaMix;
        uniform float contrastPower;
        uniform float brightnessBoost;
        uniform float4 colA;
        uniform float4 colB;
        uniform float4 colC;
        uniform float4 colD;

        vec4 main(vec2 fragCoord) {
            vec4 src = image.eval(fragCoord);
            if (src.a <= 0.0001) return vec4(0.0);
            vec3 srcRgb = src.rgb / src.a;

            vec2 norm = (fragCoord / max(resolution, vec2(1.0))) - vec2(0.5) - offsetNorm;
            float rx = (norm.x * cosR - norm.y * sinR) * invScale * invStretch.x;
            float ry = (norm.x * sinR + norm.y * cosR) * invScale * invStretch.y;

            float sx = rx * spatialFreq;
            float sy = ry * spatialFreq;

            float qx = sin(sy * 1.35 + phase) + cos(sx * 0.95 - phase * 0.7) * 0.6;
            float qy = cos(sx * 1.25 + phase * 0.85) - sin(sy * 1.15 + phase * 1.1) * 0.6;

            float wx = sx + warpAmp * sin(qx * 1.6 + sy * 0.8 + phase * 0.5);
            float wy = sy + warpAmp * cos(qy * 1.6 - sx * 0.8 + phase * 0.65);

            float uMix = clamp(0.5 + 0.5 * sin(wx), 0.0, 1.0);
            float vMix = clamp(0.5 + 0.5 * cos(wy), 0.0, 1.0);

            uMix = uMix * uMix * (3.0 - 2.0 * uMix);
            vMix = vMix * vMix * (3.0 - 2.0 * vMix);
            if (abs(contrastPower - 1.0) > 0.03) {
                uMix = clamp((uMix - 0.5) * contrastPower + 0.5, 0.0, 1.0);
                vMix = clamp((vMix - 0.5) * contrastPower + 0.5, 0.0, 1.0);
            }

            vec4 topCol = mix(colA, colB, uMix);
            vec4 botCol = mix(colC, colD, uMix);
            vec3 meshRgb = clamp(mix(topCol.rgb, botCol.rgb, vMix) * brightnessBoost, 0.0, 1.0);
            float meshOp = clamp(mix(topCol.a, botCol.a, vMix) * alphaMix, 0.0, 1.0);

            vec3 outRgb = clamp(mix(srcRgb, meshRgb, meshOp), 0.0, 1.0);
            return vec4(outRgb * src.a, src.a);
        }
    """

    private const val LUT_SIZE = 4096
    private const val LUT_MASK = LUT_SIZE - 1
    private const val TWO_PI = 6.2831855f
    private const val RAD_TO_LUT = LUT_SIZE / TWO_PI
    private const val COS_PHASE_OFFSET = LUT_SIZE / 4

    private val FAST_SIN_LUT = FloatArray(LUT_SIZE) { i ->
        sin((i.toDouble() / LUT_SIZE.toDouble()) * Math.PI * 2.0).toFloat()
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun fastSin(rad: Float): Float {
        return FAST_SIN_LUT[(rad * RAD_TO_LUT).toInt() and LUT_MASK]
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun fastCos(rad: Float): Float {
        return FAST_SIN_LUT[((rad * RAD_TO_LUT).toInt() + COS_PHASE_OFFSET) and LUT_MASK]
    }

    private fun buildGradientFlowDef() = EffectPackDefinition(
        typeId = "gradient_flow",
        title = "Gradient Flow",
        category = FxCategory.COLOR_ADJUST,
        agslShaderSource = AGSL_GRADIENT_FLOW_SHADER,
        controls = listOf(
            EffectControlSpec.FloatSlider(
                key = "progress",
                label = "Progress",
                min = 0f,
                max = 3000f,
                defaultValue = 0f,
                step = 1f,
                unitSuffix = "%"
            ),
            EffectControlSpec.ColorWheelAndPalette(
                keyR = "key_a_r",
                keyG = "key_a_g",
                keyB = "key_a_b",
                keyOpacity = "key_a_a",
                label = "KeyColor A",
                defaultColorArgb = 0xFFF2CCB6L,
                defaultOpacity = 100f
            ),
            EffectControlSpec.ColorWheelAndPalette(
                keyR = "key_b_r",
                keyG = "key_b_g",
                keyB = "key_b_b",
                keyOpacity = "key_b_a",
                label = "KeyColor B",
                defaultColorArgb = 0xFF306CF5L,
                defaultOpacity = 100f
            ),
            EffectControlSpec.ColorWheelAndPalette(
                keyR = "key_c_r",
                keyG = "key_c_g",
                keyB = "key_c_b",
                keyOpacity = "key_c_a",
                label = "KeyColor C",
                defaultColorArgb = 0xFFF472B6L,
                defaultOpacity = 100f
            ),
            EffectControlSpec.ColorWheelAndPalette(
                keyR = "key_d_r",
                keyG = "key_d_g",
                keyB = "key_d_b",
                keyOpacity = "key_d_a",
                label = "KeyColor D",
                defaultColorArgb = 0xFF1E1B4BL,
                defaultOpacity = 100f
            ),
            EffectControlSpec.FloatSlider(
                key = "frequency",
                label = "Frequency",
                min = 1f,
                max = 300f,
                defaultValue = 100f,
                step = 1f,
                unitSuffix = "%"
            ),
            EffectControlSpec.FloatSlider(
                key = "amplitude",
                label = "Amplitude",
                min = 0f,
                max = 1000f,
                defaultValue = 120f,
                step = 1f,
                unitSuffix = "%"
            ),
            EffectControlSpec.FloatSlider(
                key = "scale",
                label = "Scale",
                min = 10f,
                max = 500f,
                defaultValue = 100f,
                step = 1f,
                unitSuffix = "%"
            ),
            EffectControlSpec.FloatSlider(
                key = "rotate",
                label = "Rotate",
                min = 0f,
                max = 360f,
                defaultValue = 0f,
                step = 1f,
                unitSuffix = "°"
            ),
            EffectControlSpec.FloatSlider(
                key = "offset_x",
                label = "Offset X",
                min = -1000f,
                max = 1000f,
                defaultValue = 0f,
                step = 1f,
                unitSuffix = " px"
            ),
            EffectControlSpec.FloatSlider(
                key = "offset_y",
                label = "Offset Y",
                min = -1000f,
                max = 1000f,
                defaultValue = 0f,
                step = 1f,
                unitSuffix = " px"
            ),
            EffectControlSpec.FloatSlider(
                key = "stretch_x",
                label = "Stretch X",
                min = 0.10f,
                max = 5.00f,
                defaultValue = 1.00f,
                step = 0.05f,
                unitSuffix = "x"
            ),
            EffectControlSpec.FloatSlider(
                key = "stretch_y",
                label = "Stretch Y",
                min = 0.10f,
                max = 5.00f,
                defaultValue = 1.00f,
                step = 0.05f,
                unitSuffix = "x"
            ),
            EffectControlSpec.FloatSlider(
                key = "alpha",
                label = "Alpha",
                min = 0f,
                max = 100f,
                defaultValue = 100f,
                step = 1f,
                unitSuffix = "%"
            ),
            EffectControlSpec.FloatSlider(
                key = "hard",
                label = "Hard / Brightness",
                min = 0f,
                max = 300f,
                defaultValue = 100f,
                step = 1f,
                unitSuffix = "%"
            )
        ),
        processor = { src, fx, _ ->
            applyGradientFlow(src, fx)
        }
    )

    private fun buildDitheringDef() = EffectPackDefinition(
        typeId = "dithering",
        title = "Dithering",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.DiscreteStepper(
                key = "dither_type",
                label = "Dither Type",
                options = listOf("FS", "B4", "B8", "Rnd"),
                defaultIndex = 0
            ),
            EffectControlSpec.FloatSlider(
                key = "quant_levels",
                label = "Quantization Levels",
                min = 2f,
                max = 16f,
                defaultValue = 4f,
                step = 1f
            ),
            EffectControlSpec.DiscreteStepper(
                key = "monochrome",
                label = "Monochrome",
                options = listOf("No", "Yes"),
                defaultIndex = 0
            )
        ),
        processor = { src, fx, _ ->
            val ditherType = fx.getIntParam("dither_type", 0).coerceIn(0, 3)
            val levels = fx.getParam("quant_levels", (2f + fx.intensity * 6f)).roundToInt().coerceIn(2, 16)
            val mono = fx.getIntParam("monochrome", 0) == 1
            applyDithering(src, ditherType, levels, mono)
        }
    )

    private fun buildExposureDef() = EffectPackDefinition(
        typeId = "exposure",
        title = "Exposure",
        category = FxCategory.COLOR_ADJUST,
        agslShaderSource = AGSL_PREMULTIPLIED_COLOR_ADJUST_SHADER,
        controls = listOf(
            EffectControlSpec.FloatSlider("exposure_ev", "Exposure (EV)", -4.0f, 4.0f, 0.85f),
            EffectControlSpec.FloatSlider("offset", "Black Offset", -50f, 50f, 0f),
            EffectControlSpec.FloatSlider("gamma", "Gamma Correction", 0.25f, 3.0f, 1.0f)
        ),
        processor = { src, fx, _ ->
            val ev = fx.getParam("exposure_ev", (fx.intensity - 0.5f) * 4f)
            val offset = fx.getParam("offset", 0f) / 255f
            val gamma = fx.getParam("gamma", 1.0f).coerceIn(0.2f, 3.5f)
            val invGamma = 1.0f / gamma
            val mult = 2.0.pow(ev.toDouble()).toFloat()
            val lut = IntArray(256) { i ->
                val norm = ((i / 255f) * mult + offset).coerceIn(0f, 1f)
                (norm.toDouble().pow(invGamma.toDouble()).toFloat() * 255f).roundToInt().coerceIn(0, 255)
            }
            applyChannelLutPreserveAlpha(src, lut, lut, lut)
        }
    )

    private fun buildBrightnessDef() = EffectPackDefinition(
        typeId = "brightness",
        title = "Brightness",
        category = FxCategory.COLOR_ADJUST,
        agslShaderSource = AGSL_PREMULTIPLIED_COLOR_ADJUST_SHADER,
        controls = listOf(
            EffectControlSpec.FloatSlider("brightness", "Brightness", -100f, 100f, 25f),
            EffectControlSpec.FloatSlider("midtone_lift", "Midtone Curve Lift", -100f, 100f, 10f)
        ),
        processor = { src, fx, _ ->
            val bright = fx.getParam("brightness", (fx.intensity - 0.3f) * 120f)
            val midLift = fx.getParam("midtone_lift", (fx.secondaryParam - 0.35f) * 80f) / 100f
            val lut = IntArray(256) { i ->
                val x = i / 255f
                val curved = x + midLift * 4f * x * (1f - x) + (bright / 150f)
                (curved.coerceIn(0f, 1f) * 255f).roundToInt()
            }
            applyChannelLutPreserveAlpha(src, lut, lut, lut)
        }
    )

    private fun buildContrastDef() = EffectPackDefinition(
        typeId = "contrast",
        title = "Contrast",
        category = FxCategory.COLOR_ADJUST,
        agslShaderSource = AGSL_PREMULTIPLIED_COLOR_ADJUST_SHADER,
        controls = listOf(
            EffectControlSpec.FloatSlider("contrast", "Contrast", -100f, 100f, 35f),
            EffectControlSpec.FloatSlider("pivot", "Tonal Pivot", 10f, 90f, 50f, 0f, "%"),
            EffectControlSpec.FloatSlider("soft_knee", "Soft S-Curve Knee", 0f, 100f, 25f, 0f, "%")
        ),
        processor = { src, fx, _ ->
            val cVal = fx.getParam("contrast", fx.intensity * 80f)
            val pivot = (fx.getParam("pivot", 50f) / 100f).coerceIn(0.1f, 0.9f)
            val knee = (fx.getParam("soft_knee", 25f) / 100f).coerceIn(0f, 1f)
            val scale = (1f + cVal / 75f).coerceAtLeast(0.05f)
            val lut = IntArray(256) { i ->
                val x = i / 255f
                val lin = ((x - pivot) * scale + pivot).coerceIn(0f, 1f)
                val sCurve = lin * lin * (3f - 2f * lin)
                val out = lin * (1f - knee * 0.5f) + sCurve * (knee * 0.5f)
                (out.coerceIn(0f, 1f) * 255f).roundToInt()
            }
            applyChannelLutPreserveAlpha(src, lut, lut, lut)
        }
    )

    private fun buildSaturationDef() = EffectPackDefinition(
        typeId = "saturation",
        title = "Saturation",
        category = FxCategory.COLOR_ADJUST,
        agslShaderSource = AGSL_PREMULTIPLIED_COLOR_ADJUST_SHADER,
        controls = listOf(
            EffectControlSpec.FloatSlider("saturation", "Saturation", -100f, 100f, 45f),
            EffectControlSpec.FloatSlider("vibrance", "Vibrance (Natural)", -100f, 100f, 20f)
        ),
        processor = { src, fx, _ ->
            val sat = 1f + fx.getParam("saturation", fx.intensity * 90f) / 100f
            val vib = fx.getParam("vibrance", fx.secondaryParam * 50f) / 100f
            transformPixelsPreserveAlpha(src) { r, g, b ->
                val rf = r / 255f; val gf = g / 255f; val bf = b / 255f
                val luma = 0.2126f * rf + 0.7152f * gf + 0.0722f * bf
                val maxC = max(rf, max(gf, bf))
                val minC = min(rf, min(gf, bf))
                val curSat = maxC - minC
                val effSat = (sat + vib * (1f - curSat)).coerceAtLeast(0f)
                val nr = ((luma + (rf - luma) * effSat).coerceIn(0f, 1f) * 255f).roundToInt()
                val ng = ((luma + (gf - luma) * effSat).coerceIn(0f, 1f) * 255f).roundToInt()
                val nb = ((luma + (bf - luma) * effSat).coerceIn(0f, 1f) * 255f).roundToInt()
                packRgb(nr, ng, nb)
            }
        }
    )

    private fun buildHueShiftDef() = EffectPackDefinition(
        typeId = "hue_shift",
        title = "Hue Shift",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("hue_deg", "Hue Angle", -180f, 180f, 45f, 1f, "°"),
            EffectControlSpec.FloatSlider("saturation", "Saturation Shift", -100f, 100f, 0f),
            EffectControlSpec.FloatSlider("lightness", "Lightness Shift", -100f, 100f, 0f)
        ),
        processor = { src, fx, _ ->
            val deg = fx.getParam("hue_deg", fx.intensity * 180f)
            val satShift = 1f + fx.getParam("saturation", 0f) / 100f
            val lightShift = fx.getParam("lightness", 0f) / 255f
            val rad = Math.toRadians(deg.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val w = 0.57735026f
            transformPixelsPreserveAlpha(src) { r, g, b ->
                val rf = r / 255f; val gf = g / 255f; val bf = b / 255f
                val dotW = w * (rf + gf + bf)
                val cx = w * (bf - gf)
                val cy = w * (rf - bf)
                val cz = w * (gf - rf)
                var nr = rf * cosA + cx * sinA + w * dotW * (1f - cosA) + lightShift
                var ng = gf * cosA + cy * sinA + w * dotW * (1f - cosA) + lightShift
                var nb = bf * cosA + cz * sinA + w * dotW * (1f - cosA) + lightShift
                val luma = 0.2126f * nr + 0.7152f * ng + 0.0722f * nb
                nr = luma + (nr - luma) * satShift
                ng = luma + (ng - luma) * satShift
                nb = luma + (nb - luma) * satShift
                packRgb(
                    (nr.coerceIn(0f, 1f) * 255f).roundToInt(),
                    (ng.coerceIn(0f, 1f) * 255f).roundToInt(),
                    (nb.coerceIn(0f, 1f) * 255f).roundToInt()
                )
            }
        }
    )

    private fun buildVignetteDef() = EffectPackDefinition(
        typeId = "vignette",
        title = "Vignette",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("amount", "Amount", -100f, 100f, 55f),
            EffectControlSpec.FloatSlider("midpoint", "Midpoint", 5f, 95f, 48f, 0f, "%"),
            EffectControlSpec.FloatSlider("roundness", "Roundness", -100f, 100f, 0f),
            EffectControlSpec.FloatSlider("feather", "Feather", 5f, 100f, 45f, 0f, "%")
        ),
        processor = { src, fx, _ ->
            val amount = fx.getParam("amount", fx.intensity * 100f) / 100f
            val midpoint = fx.getParam("midpoint", 48f) / 100f
            val feather = (fx.getParam("feather", 45f) / 100f).coerceAtLeast(0.05f)
            val roundness = fx.getParam("roundness", 0f) / 100f
            applyVignetteField(src, 0.5f, 0.5f, amount, midpoint, feather, roundness)
        }
    )

    private fun buildVignetteFocus2Def() = EffectPackDefinition(
        typeId = "vignette_focus_2",
        title = "Vignette Focus 2",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("center_x", "Focus Center X", 0f, 100f, 50f, 0f, "%"),
            EffectControlSpec.FloatSlider("center_y", "Focus Center Y", 0f, 100f, 50f, 0f, "%"),
            EffectControlSpec.FloatSlider("intensity", "Darkness", -100f, 100f, 65f),
            EffectControlSpec.FloatSlider("radius", "Focus Radius", 10f, 95f, 42f, 0f, "%"),
            EffectControlSpec.FloatSlider("feather", "Feather Softness", 5f, 100f, 45f, 0f, "%")
        ),
        processor = { src, fx, _ ->
            val cx = fx.getParam("center_x", 50f) / 100f
            val cy = fx.getParam("center_y", 50f) / 100f
            val intensity = fx.getParam("intensity", fx.intensity * 100f) / 100f
            val radius = fx.getParam("radius", 42f) / 100f
            val feather = (fx.getParam("feather", 45f) / 100f).coerceAtLeast(0.05f)
            applyVignetteField(src, cx, cy, intensity, radius, feather, 0f)
        }
    )

    private fun buildFastAdjustingDef(typeId: String, title: String) = EffectPackDefinition(
        typeId = typeId,
        title = title,
        category = FxCategory.COLOR_ADJUST,
        agslShaderSource = AGSL_PREMULTIPLIED_COLOR_ADJUST_SHADER,
        controls = listOf(
            EffectControlSpec.FloatSlider("exposure", "Exposure", -4.0f, 4.0f, 0.25f),
            EffectControlSpec.FloatSlider("brightness", "Brightness", -100f, 100f, 10f),
            EffectControlSpec.FloatSlider("contrast", "Contrast", -100f, 100f, 15f),
            EffectControlSpec.FloatSlider("saturation", "Saturation", -100f, 100f, 12f),
            EffectControlSpec.FloatSlider("highlights", "Highlights", -100f, 100f, -15f),
            EffectControlSpec.FloatSlider("shadows", "Shadows", -100f, 100f, 20f),
            EffectControlSpec.FloatSlider("whites", "Whites", -100f, 100f, 5f),
            EffectControlSpec.FloatSlider("blacks", "Blacks", -100f, 100f, -5f),
            EffectControlSpec.FloatSlider("temp", "Temp", -100f, 100f, 8f),
            EffectControlSpec.FloatSlider("tint", "Tint", -100f, 100f, 0f),
            EffectControlSpec.FloatSlider("vibrance", "Vibrance", -100f, 100f, 18f),
            EffectControlSpec.FloatSlider("sharpness", "Sharpness", 0f, 100f, 15f),
            EffectControlSpec.FloatSlider("dehaze", "Dehaze", -100f, 100f, 10f),
            EffectControlSpec.FloatSlider("vignette", "Vignette", -100f, 100f, 0f),
            EffectControlSpec.FloatSlider("texture", "Texture", -100f, 100f, 10f),
            EffectControlSpec.FloatSlider("structure", "Structure", -100f, 100f, 12f)
        ),
        processor = { src, fx, isPreview ->
            executeCameraRaw16ParamPipeline(src, fx, isPreview)
        }
    )

    private fun buildGrayscaleDef() = EffectPackDefinition(
        typeId = "color_grayscale",
        title = "Grayscale",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("red_w", "Red Channel Mix", 0f, 200f, 100f, 0f, "%"),
            EffectControlSpec.FloatSlider("green_w", "Green Channel Mix", 0f, 200f, 100f, 0f, "%"),
            EffectControlSpec.FloatSlider("blue_w", "Blue Channel Mix", 0f, 200f, 100f, 0f, "%"),
            EffectControlSpec.FloatSlider("contrast", "Silver Contrast", -50f, 50f, 10f)
        ),
        processor = { src, fx, _ ->
            val rw = 0.299f * (fx.getParam("red_w", 100f) / 100f)
            val gw = 0.587f * (fx.getParam("green_w", 100f) / 100f)
            val bw = 0.114f * (fx.getParam("blue_w", 100f) / 100f)
            val norm = (rw + gw + bw).coerceAtLeast(0.05f)
            val contrast = 1f + fx.getParam("contrast", 10f) / 100f
            transformPixelsPreserveAlpha(src) { r, g, b ->
                val luma = ((r * rw + g * gw + b * bw) / (norm * 255f)).coerceIn(0f, 1f)
                val c = (((luma - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f) * 255f).roundToInt()
                packRgb(c, c, c)
            }
        }
    )

    private fun buildSepiaDef() = EffectPackDefinition(
        typeId = "color_sepia",
        title = "Sepia Tone 2",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("sepia_mix", "Sepia Intensity", 0f, 100f, 80f, 0f, "%"),
            EffectControlSpec.FloatSlider("warmth", "Warmth Balance", -50f, 50f, 15f),
            EffectControlSpec.FloatSlider("fade", "Archival Paper Fade", 0f, 50f, 8f)
        ),
        processor = { src, fx, _ ->
            val mix = (fx.getParam("sepia_mix", fx.intensity * 100f) / 100f).coerceIn(0f, 1f)
            val warmth = fx.getParam("warmth", 15f) * 0.6f
            val fade = fx.getParam("fade", 8f) * 0.8f
            transformPixelsPreserveAlpha(src) { r, g, b ->
                val sr = (0.393f * r + 0.769f * g + 0.189f * b + warmth + fade).coerceIn(0f, 255f)
                val sg = (0.349f * r + 0.686f * g + 0.168f * b + warmth * 0.3f + fade).coerceIn(0f, 255f)
                val sb = (0.272f * r + 0.534f * g + 0.131f * b - warmth * 0.4f + fade).coerceIn(0f, 255f)
                packRgb(
                    (r + (sr - r) * mix).roundToInt().coerceIn(0, 255),
                    (g + (sg - g) * mix).roundToInt().coerceIn(0, 255),
                    (b + (sb - b) * mix).roundToInt().coerceIn(0, 255)
                )
            }
        }
    )

    private fun buildRgbMixerDef() = EffectPackDefinition(
        typeId = "color_rgb",
        title = "RGB Level Mixer 2",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("r_gain", "Red Gain", 0f, 200f, 115f, 0f, "%"),
            EffectControlSpec.FloatSlider("g_gain", "Green Gain", 0f, 200f, 100f, 0f, "%"),
            EffectControlSpec.FloatSlider("b_gain", "Blue Gain", 0f, 200f, 90f, 0f, "%"),
            EffectControlSpec.FloatSlider("r_offset", "Red Offset", -100f, 100f, 0f),
            EffectControlSpec.FloatSlider("g_offset", "Green Offset", -100f, 100f, 0f),
            EffectControlSpec.FloatSlider("b_offset", "Blue Offset", -100f, 100f, 0f)
        ),
        processor = { src, fx, _ ->
            val rg = fx.getParam("r_gain", 115f) / 100f
            val gg = fx.getParam("g_gain", 100f) / 100f
            val bg = fx.getParam("b_gain", 90f) / 100f
            val ro = fx.getParam("r_offset", 0f) * 1.2f
            val go = fx.getParam("g_offset", 0f) * 1.2f
            val bo = fx.getParam("b_offset", 0f) * 1.2f
            val rLut = IntArray(256) { (it * rg + ro).roundToInt().coerceIn(0, 255) }
            val gLut = IntArray(256) { (it * gg + go).roundToInt().coerceIn(0, 255) }
            val bLut = IntArray(256) { (it * bg + bo).roundToInt().coerceIn(0, 255) }
            applyChannelLutPreserveAlpha(src, rLut, gLut, bLut)
        }
    )

    private fun buildHighlightsDef() = EffectPackDefinition(
        typeId = "color_highlights",
        title = "Highlight Levels 2",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("highlights", "Highlight Gain", -100f, 100f, -35f),
            EffectControlSpec.FloatSlider("tonal_width", "Highlight Range", 10f, 90f, 50f, 0f, "%"),
            EffectControlSpec.FloatSlider("whites", "White Point", -100f, 100f, 10f)
        ),
        processor = { src, fx, _ ->
            val hVal = fx.getParam("highlights", -35f) / 100f
            val range = (fx.getParam("tonal_width", 50f) / 100f).coerceIn(0.1f, 0.9f)
            val whites = fx.getParam("whites", 10f) / 100f
            val lut = IntArray(256) { i ->
                val x = i / 255f
                val hMask = ((x - (1f - range)) / range).coerceIn(0f, 1f).pow(1.6f)
                val wMask = x.pow(3.2f)
                val y = (x + hMask * hVal * 0.45f + wMask * whites * 0.35f).coerceIn(0f, 1f)
                (y * 255f).roundToInt()
            }
            applyChannelLutPreserveAlpha(src, lut, lut, lut)
        }
    )

    private fun buildShadowsDef() = EffectPackDefinition(
        typeId = "color_shadows",
        title = "Shadow Recovery 2",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("shadows", "Shadow Recovery", -100f, 100f, 45f),
            EffectControlSpec.FloatSlider("tonal_width", "Shadow Range", 10f, 90f, 50f, 0f, "%"),
            EffectControlSpec.FloatSlider("blacks", "Black Point", -100f, 100f, 0f)
        ),
        processor = { src, fx, _ ->
            val sVal = fx.getParam("shadows", 45f) / 100f
            val range = (fx.getParam("tonal_width", 50f) / 100f).coerceIn(0.1f, 0.9f)
            val blacks = fx.getParam("blacks", 0f) / 100f
            val lut = IntArray(256) { i ->
                val x = i / 255f
                val sMask = ((range - x) / range).coerceIn(0f, 1f).pow(1.6f)
                val bMask = (1f - x).pow(3.2f)
                val y = (x + sMask * sVal * 0.48f + bMask * blacks * 0.35f).coerceIn(0f, 1f)
                (y * 255f).roundToInt()
            }
            applyChannelLutPreserveAlpha(src, lut, lut, lut)
        }
    )

    private fun buildColorTempDef() = EffectPackDefinition(
        typeId = "color_temp",
        title = "Color Temperature 2",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("temperature", "Temperature (K)", -100f, 100f, 35f),
            EffectControlSpec.FloatSlider("tint", "Green / Magenta Tint", -100f, 100f, 0f),
            EffectControlSpec.FloatSlider("vibrance", "Warmth Vibrance", -50f, 50f, 10f)
        ),
        processor = { src, fx, _ ->
            val temp = fx.getParam("temperature", 35f) * 0.85f
            val tint = fx.getParam("tint", 0f) * 0.7f
            val rLut = IntArray(256) { (it + temp + tint * 0.35f).roundToInt().coerceIn(0, 255) }
            val gLut = IntArray(256) { (it - tint * 0.75f).roundToInt().coerceIn(0, 255) }
            val bLut = IntArray(256) { (it - temp + tint * 0.35f).roundToInt().coerceIn(0, 255) }
            applyChannelLutPreserveAlpha(src, rLut, gLut, bLut)
        }
    )

    private fun buildReplaceColorDef() = EffectPackDefinition(
        typeId = "color_replace",
        title = "Replace Color 2",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Target Color to Replace",
                defaultColorArgb = 0xFF22C55EL,
                defaultOpacity = 100f
            ),
            EffectControlSpec.FloatSlider("hue_shift", "New Hue Shift", -180f, 180f, 120f, 1f, "°"),
            EffectControlSpec.FloatSlider("tolerance", "Color Tolerance", 5f, 100f, 38f, 0f, "%"),
            EffectControlSpec.FloatSlider("sat_shift", "Saturation Shift", -100f, 100f, 0f)
        ),
        processor = { src, fx, _ ->
            val targetColor = fx.getColorArgb(defaultArgb = 0xFF22C55EL).toInt()
            val hsvTarget = FloatArray(3)
            Color.colorToHSV(targetColor, hsvTarget)
            val hueShift = fx.getParam("hue_shift", 120f)
            val tol = (fx.getParam("tolerance", 38f) / 100f) * 120f
            val satShift = fx.getParam("sat_shift", 0f) / 100f
            val hsv = FloatArray(3)
            transformPixelsPreserveAlpha(src) { r, g, b ->
                Color.colorToHSV(Color.rgb(r, g, b), hsv)
                var diff = abs(hsv[0] - hsvTarget[0])
                if (diff > 180f) diff = 360f - diff
                if (diff <= tol) {
                    val weight = 1f - (diff / tol.coerceAtLeast(1f))
                    hsv[0] = (hsv[0] + hueShift * weight + 360f) % 360f
                    hsv[1] = (hsv[1] + satShift * weight).coerceIn(0f, 1f)
                    val c = Color.HSVToColor(hsv)
                    c and 0x00FFFFFF
                } else {
                    packRgb(r, g, b)
                }
            }
        }
    )

    private fun buildChromaKeyDef() = EffectPackDefinition(
        typeId = "chroma_key",
        title = "Chroma Key Knockout",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Key Screen Color",
                defaultColorArgb = 0xFF00E676L,
                defaultOpacity = 100f
            ),
            EffectControlSpec.FloatSlider("threshold", "Key Threshold", 2f, 80f, 22f),
            EffectControlSpec.FloatSlider("tolerance", "Edge Feather", 2f, 60f, 15f),
            EffectControlSpec.FloatSlider("spill", "Despill Strength", 0f, 100f, 45f, 0f, "%")
        ),
        processor = { src, fx, _ ->
            val keyArgb = fx.getColorArgb(defaultArgb = 0xFF00E676L).toInt()
            val kr = ((keyArgb shr 16) and 0xFF) / 255f
            val kg = ((keyArgb shr 8) and 0xFF) / 255f
            val kb = (keyArgb and 0xFF) / 255f
            val ky = 0.2989f * kr + 0.5866f * kg + 0.1145f * kb
            val kCb = (kb - ky) * 0.5647f
            val kCr = (kr - ky) * 0.7132f
            val thresh = fx.getParam("threshold", 22f) / 100f
            val tol = (fx.getParam("tolerance", 15f) / 100f).coerceAtLeast(0.01f)
            val spill = fx.getParam("spill", 45f) / 100f

            val w = src.width.coerceAtLeast(1)
            val h = src.height.coerceAtLeast(1)
            val inPx = IntArray(w * h)
            val outPx = IntArray(w * h)
            src.getPixels(inPx, 0, w, 0, 0, w, h)
            for (i in inPx.indices) {
                val px = inPx[i]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue
                val rf = ((px shr 16) and 0xFF) / 255f
                val gf = ((px shr 8) and 0xFF) / 255f
                val bf = (px and 0xFF) / 255f
                val py = 0.2989f * rf + 0.5866f * gf + 0.1145f * bf
                val pCb = (bf - py) * 0.5647f
                val pCr = (rf - py) * 0.7132f
                val dist = hypot(pCb - kCb, pCr - kCr)
                val mask = ((dist - thresh) / tol).coerceIn(0f, 1f)
                val newA = (a * mask).roundToInt().coerceIn(0, 255)
                val despillG = if (gf > max(rf, bf)) gf - (gf - max(rf, bf)) * spill * (1f - mask) else gf
                outPx[i] = (newA shl 24) or packRgb(
                    (rf * 255f).roundToInt(),
                    (despillG * 255f).roundToInt(),
                    (bf * 255f).roundToInt()
                )
            }
            val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(outPx, 0, w, 0, 0, w, h)
            out
        }
    )

    private fun buildColorBalanceDef() = EffectPackDefinition(
        typeId = "color_balance",
        title = "Color Balance",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.DiscreteStepper("zone", "Tonal Zone", listOf("Shadows", "Midtones", "Highlights"), 1),
            EffectControlSpec.FloatSlider("cyan_red", "Cyan ↔ Red", -100f, 100f, 25f),
            EffectControlSpec.FloatSlider("magenta_green", "Magenta ↔ Green", -100f, 100f, 0f),
            EffectControlSpec.FloatSlider("yellow_blue", "Yellow ↔ Blue", -100f, 100f, -20f)
        ),
        processor = { src, fx, _ ->
            val zone = fx.getIntParam("zone", 1)
            val cr = fx.getParam("cyan_red", 25f) * 0.9f
            val mg = fx.getParam("magenta_green", 0f) * 0.9f
            val yb = fx.getParam("yellow_blue", -20f) * 0.9f
            val weights = FloatArray(256) { i ->
                val x = i / 255f
                when (zone) {
                    0 -> (1f - x).pow(1.8f)
                    2 -> x.pow(1.8f)
                    else -> 4f * x * (1f - x)
                }
            }
            val rLut = IntArray(256) { (it + cr * weights[it]).roundToInt().coerceIn(0, 255) }
            val gLut = IntArray(256) { (it + mg * weights[it]).roundToInt().coerceIn(0, 255) }
            val bLut = IntArray(256) { (it + yb * weights[it]).roundToInt().coerceIn(0, 255) }
            applyChannelLutPreserveAlpha(src, rLut, gLut, bLut)
        }
    )

    private fun buildInvertDef() = EffectPackDefinition(
        typeId = "invert_tonal",
        title = "Invert Color",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("mix", "Invert Mix", 0f, 100f, 100f, 0f, "%"),
            EffectControlSpec.DiscreteStepper("mode", "Invert Mode", listOf("RGB", "Luma Only"), 0)
        ),
        processor = { src, fx, _ ->
            val mix = (fx.getParam("mix", 100f) / 100f).coerceIn(0f, 1f)
            val mode = fx.getIntParam("mode", 0)
            if (mode == 0) {
                val lut = IntArray(256) { i -> (i + ((255 - i) - i) * mix).roundToInt().coerceIn(0, 255) }
                applyChannelLutPreserveAlpha(src, lut, lut, lut)
            } else {
                transformPixelsPreserveAlpha(src) { r, g, b ->
                    val luma = (0.299f * r + 0.587f * g + 0.114f * b)
                    val invLuma = 255f - luma
                    val delta = (invLuma - luma) * mix
                    packRgb(
                        (r + delta).roundToInt().coerceIn(0, 255),
                        (g + delta).roundToInt().coerceIn(0, 255),
                        (b + delta).roundToInt().coerceIn(0, 255)
                    )
                }
            }
        }
    )

    private fun buildThresholdDef() = EffectPackDefinition(
        typeId = "threshold",
        title = "Threshold",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("threshold_lvl", "Threshold Level", 1f, 254f, 128f, 1f),
            EffectControlSpec.FloatSlider("softness", "Edge Anti-Aliasing", 0f, 45f, 4f),
            EffectControlSpec.ColorWheelAndPalette(
                label = "Ink / Foreground Color",
                defaultColorArgb = 0xFFFFFFFFL,
                defaultOpacity = 100f
            )
        ),
        processor = { src, fx, _ ->
            val thresh = fx.getParam("threshold_lvl", 128f)
            val soft = fx.getParam("softness", 4f).coerceAtLeast(1f)
            val fgArgb = fx.getColorArgb(defaultArgb = 0xFFFFFFFFL).toInt()
            val fR = (fgArgb shr 16) and 0xFF
            val fG = (fgArgb shr 8) and 0xFF
            val fB = fgArgb and 0xFF
            transformPixelsPreserveAlpha(src) { r, g, b ->
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                val t = ((luma - (thresh - soft)) / (soft * 2f)).coerceIn(0f, 1f)
                packRgb((fR * t).roundToInt(), (fG * t).roundToInt(), (fB * t).roundToInt())
            }
        }
    )

    private fun buildPosterizeDef() = EffectPackDefinition(
        typeId = "posterize",
        title = "Posterize",
        category = FxCategory.COLOR_ADJUST,
        controls = listOf(
            EffectControlSpec.FloatSlider("levels", "Quantization Levels", 2f, 24f, 5f, 1f),
            EffectControlSpec.FloatSlider("gamma", "Tonal Gamma", 0.4f, 2.4f, 1.0f),
            EffectControlSpec.DiscreteStepper("space", "Quantize Mode", listOf("RGB", "Luminance"), 0)
        ),
        processor = { src, fx, _ ->
            val levels = fx.getParam("levels", 5f).roundToInt().coerceIn(2, 24)
            val gamma = fx.getParam("gamma", 1.0f).coerceIn(0.4f, 2.5f)
            val space = fx.getIntParam("space", 0)
            val step = 255f / (levels - 1)
            val lut = IntArray(256) { i ->
                val g = (i / 255f).pow(1f / gamma)
                val q = ((g * (levels - 1)).roundToInt() * step).roundToInt().coerceIn(0, 255)
                q
            }
            if (space == 0) {
                applyChannelLutPreserveAlpha(src, lut, lut, lut)
            } else {
                transformPixelsPreserveAlpha(src) { r, g, b ->
                    val luma = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
                    val qLuma = lut[luma]
                    val ratio = if (luma > 0) qLuma.toFloat() / luma.toFloat() else 0f
                    packRgb(
                        (r * ratio).roundToInt().coerceIn(0, 255),
                        (g * ratio).roundToInt().coerceIn(0, 255),
                        (b * ratio).roundToInt().coerceIn(0, 255)
                    )
                }
            }
        }
    )

    /**
     * Executes true Floyd-Steinberg error-diffusion, Bayer 4x4, Bayer 8x8, or Random dithering
     * while strictly preserving every pixel's alpha channel.
     */
    private fun applyDithering(
        src: Bitmap,
        ditherType: Int,
        levels: Int,
        monochrome: Boolean
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)
        val step = 255f / (levels - 1).coerceAtLeast(1)

        if (ditherType == 0) {
            // Floyd-Steinberg 2D Error Diffusion
            val rBuf = FloatArray(w * h)
            val gBuf = FloatArray(w * h)
            val bBuf = FloatArray(w * h)
            for (i in inPx.indices) {
                val px = inPx[i]
                val r = ((px shr 16) and 0xFF).toFloat()
                val g = ((px shr 8) and 0xFF).toFloat()
                val b = (px and 0xFF).toFloat()
                if (monochrome) {
                    val l = 0.299f * r + 0.587f * g + 0.114f * b
                    rBuf[i] = l; gBuf[i] = l; bBuf[i] = l
                } else {
                    rBuf[i] = r; gBuf[i] = g; bBuf[i] = b
                }
            }
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    val a = (inPx[idx] ushr 24) and 0xFF
                    if (a == 0) continue
                    val oldR = rBuf[idx].coerceIn(0f, 255f)
                    val oldG = gBuf[idx].coerceIn(0f, 255f)
                    val oldB = bBuf[idx].coerceIn(0f, 255f)
                    val newR = ((oldR / step).roundToInt() * step).coerceIn(0f, 255f)
                    val newG = if (monochrome) newR else ((oldG / step).roundToInt() * step).coerceIn(0f, 255f)
                    val newB = if (monochrome) newR else ((oldB / step).roundToInt() * step).coerceIn(0f, 255f)
                    outPx[idx] = (a shl 24) or packRgb(newR.roundToInt(), newG.roundToInt(), newB.roundToInt())

                    val errR = oldR - newR
                    val errG = oldG - newG
                    val errB = oldB - newB

                    if (x + 1 < w) {
                        rBuf[idx + 1] += errR * (7f / 16f)
                        gBuf[idx + 1] += errG * (7f / 16f)
                        bBuf[idx + 1] += errB * (7f / 16f)
                    }
                    if (y + 1 < h) {
                        val nextRow = (y + 1) * w
                        if (x > 0) {
                            rBuf[nextRow + x - 1] += errR * (3f / 16f)
                            gBuf[nextRow + x - 1] += errG * (3f / 16f)
                            bBuf[nextRow + x - 1] += errB * (3f / 16f)
                        }
                        rBuf[nextRow + x] += errR * (5f / 16f)
                        gBuf[nextRow + x] += errG * (5f / 16f)
                        bBuf[nextRow + x] += errB * (5f / 16f)
                        if (x + 1 < w) {
                            rBuf[nextRow + x + 1] += errR * (1f / 16f)
                            gBuf[nextRow + x + 1] += errG * (1f / 16f)
                            bBuf[nextRow + x + 1] += errB * (1f / 16f)
                        }
                    }
                }
            }
        } else {
            // Ordered Bayer 4x4, Bayer 8x8, or Hash-Noise Random Dithering
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    val px = inPx[idx]
                    val a = (px ushr 24) and 0xFF
                    if (a == 0) continue
                    val thresholdBias = when (ditherType) {
                        1 -> BAYER_4X4[y and 3][x and 3] - 0.5f
                        2 -> BAYER_8X8[y and 7][x and 7] - 0.5f
                        else -> {
                            val hVal = ((x * 374761393 + y * 668265263) xor (x * y * 1274126177)) and 0xFFFF
                            (hVal / 65535f) - 0.5f
                        }
                    } * step * 0.92f

                    val r = ((px shr 16) and 0xFF).toFloat()
                    val g = ((px shr 8) and 0xFF).toFloat()
                    val b = (px and 0xFF).toFloat()
                    if (monochrome) {
                        val l = (0.299f * r + 0.587f * g + 0.114f * b + thresholdBias).coerceIn(0f, 255f)
                        val q = ((l / step).roundToInt() * step).roundToInt().coerceIn(0, 255)
                        outPx[idx] = (a shl 24) or packRgb(q, q, q)
                    } else {
                        val qr = (((r + thresholdBias).coerceIn(0f, 255f) / step).roundToInt() * step).roundToInt().coerceIn(0, 255)
                        val qg = (((g + thresholdBias).coerceIn(0f, 255f) / step).roundToInt() * step).roundToInt().coerceIn(0, 255)
                        val qb = (((b + thresholdBias).coerceIn(0f, 255f) / step).roundToInt() * step).roundToInt().coerceIn(0, 255)
                        outPx[idx] = (a shl 24) or packRgb(qr, qg, qb)
                    }
                }
            }
        }

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Full 16-Parameter Camera Raw / Fast Adjusting Pipeline.
     */
    private fun executeCameraRaw16ParamPipeline(
        src: Bitmap,
        fx: FxEffectInstance,
        isPreview: Boolean
    ): Bitmap {
        val exposureEv = fx.getParam("exposure", 0.25f)
        val brightness = fx.getParam("brightness", 10f)
        val contrast = fx.getParam("contrast", 15f)
        val saturation = fx.getParam("saturation", 12f)
        val highlights = fx.getParam("highlights", -15f)
        val shadows = fx.getParam("shadows", 20f)
        val whites = fx.getParam("whites", 5f)
        val blacks = fx.getParam("blacks", -5f)
        val temp = fx.getParam("temp", 8f)
        val tint = fx.getParam("tint", 0f)
        val vibrance = fx.getParam("vibrance", 18f)
        val sharpness = fx.getParam("sharpness", 15f)
        val dehaze = fx.getParam("dehaze", 10f)
        val vignette = fx.getParam("vignette", 0f)
        val texture = fx.getParam("texture", 10f)
        val structure = fx.getParam("structure", 12f)

        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val expMult = 2.0.pow(exposureEv.toDouble()).toFloat()
        val brightShift = brightness * 0.005f
        val contrastScale = (1f + contrast * 0.012f).coerceAtLeast(0.05f)
        val satFactor = 1f + saturation * 0.01f
        val vibFactor = vibrance * 0.01f
        val dehazeFactor = dehaze * 0.0065f
        val vigFactor = vignette * 0.01f
        val localContrastStrength = ((sharpness * 0.65f + texture * 0.55f + structure * 0.75f) / 100f).coerceIn(-1.5f, 2.5f)
        val hasLocalDetail = abs(localContrastStrength) > 0.02f && !isPreview

        val cx = w * 0.5f
        val cy = h * 0.5f
        val invMaxDist2 = 1f / (cx * cx + cy * cy).coerceAtLeast(1f)

        for (y in 0 until h) {
            val row = y * w
            val dy = y - cy
            for (x in 0 until w) {
                val idx = row + x
                val px = inPx[idx]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue

                var rf = (((px shr 16) and 0xFF) / 255f) * expMult + brightShift
                var gf = (((px shr 8) and 0xFF) / 255f) * expMult + brightShift
                var bf = ((px and 0xFF) / 255f) * expMult + brightShift

                // Local Laplacian detail/structure/sharpness kernel
                if (hasLocalDetail && x > 0 && x < w - 1 && y > 0 && y < h - 1) {
                    val left = inPx[idx - 1]; val right = inPx[idx + 1]
                    val up = inPx[idx - w]; val down = inPx[idx + w]
                    val avgR = (((left shr 16) and 0xFF) + ((right shr 16) and 0xFF) + ((up shr 16) and 0xFF) + ((down shr 16) and 0xFF)) / (4f * 255f)
                    val avgG = (((left shr 8) and 0xFF) + ((right shr 8) and 0xFF) + ((up shr 8) and 0xFF) + ((down shr 8) and 0xFF)) / (4f * 255f)
                    val avgB = ((left and 0xFF) + (right and 0xFF) + (up and 0xFF) + (down and 0xFF)) / (4f * 255f)
                    rf += (rf - avgR * expMult) * localContrastStrength
                    gf += (gf - avgG * expMult) * localContrastStrength
                    bf += (bf - avgB * expMult) * localContrastStrength
                }

                // White balance (Temp & Tint)
                rf += temp * 0.0032f + tint * 0.0013f
                gf -= tint * 0.0026f
                bf -= temp * 0.0032f + tint * 0.0013f

                // Dehaze
                if (abs(dehazeFactor) > 0.0005f) {
                    val minCh = min(rf, min(gf, bf))
                    val t = (1f - dehazeFactor * minCh).coerceIn(0.22f, 1.8f)
                    rf = (rf - 0.85f * (1f - t)) / t
                    gf = (gf - 0.85f * (1f - t)) / t
                    bf = (bf - 0.85f * (1f - t)) / t
                }

                // Tonal zones (Highlights, Shadows, Whites, Blacks)
                val luma = (0.2126f * rf + 0.7152f * gf + 0.0722f * bf).coerceIn(0f, 1f)
                val invLuma = 1f - luma
                val shadowMask = invLuma * invLuma
                val highlightMask = luma * luma
                val blackMask = shadowMask * shadowMask
                val whiteMask = highlightMask * highlightMask
                val tonalDelta = shadowMask * (shadows * 0.0042f) +
                    highlightMask * (highlights * 0.0042f) +
                    whiteMask * (whites * 0.0038f) +
                    blackMask * (blacks * 0.0038f)
                rf += tonalDelta
                gf += tonalDelta
                bf += tonalDelta

                // Contrast around 0.5
                rf = (rf - 0.5f) * contrastScale + 0.5f
                gf = (gf - 0.5f) * contrastScale + 0.5f
                bf = (bf - 0.5f) * contrastScale + 0.5f

                // Saturation & Vibrance
                val newLuma = 0.2126f * rf + 0.7152f * gf + 0.0722f * bf
                val curSat = (max(rf, max(gf, bf)) - min(rf, min(gf, bf))).coerceIn(0f, 1f)
                val effSat = (satFactor + vibFactor * (1f - curSat)).coerceAtLeast(0f)
                rf = newLuma + (rf - newLuma) * effSat
                gf = newLuma + (gf - newLuma) * effSat
                bf = newLuma + (bf - newLuma) * effSat

                // Radial Vignette
                if (abs(vigFactor) > 0.001f) {
                    val dx = x - cx
                    val r2 = (dx * dx + dy * dy) * invMaxDist2
                    val vMult = (1f - vigFactor * r2).coerceIn(0f, 2f)
                    rf *= vMult; gf *= vMult; bf *= vMult
                }

                outPx[idx] = (a shl 24) or packRgb(
                    (rf.coerceIn(0f, 1f) * 255f).roundToInt(),
                    (gf.coerceIn(0f, 1f) * 255f).roundToInt(),
                    (bf.coerceIn(0f, 1f) * 255f).roundToInt()
                )
            }
        }

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyVignetteField(
        src: Bitmap,
        centerXNorm: Float,
        centerYNorm: Float,
        amount: Float,
        midpoint: Float,
        feather: Float,
        roundness: Float
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val cx = w * centerXNorm
        val cy = h * centerYNorm
        val invRx = 1f / (w * 0.5f).coerceAtLeast(1f)
        val invRy = 1f / (h * 0.5f).coerceAtLeast(1f)
        val expPower = (2f + roundness * 1.2f).coerceIn(0.8f, 4f)

        for (y in 0 until h) {
            val row = y * w
            val ny = abs(y - cy) * invRy
            for (x in 0 until w) {
                val idx = row + x
                val px = inPx[idx]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue
                val nx = abs(x - cx) * invRx
                val dist = (nx.pow(expPower) + ny.pow(expPower)).pow(1f / expPower)
                val t = ((dist - midpoint) / feather.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                val mult = (1f - amount * smooth).coerceIn(0f, 2f)
                val r = (((px shr 16) and 0xFF) * mult).roundToInt().coerceIn(0, 255)
                val g = (((px shr 8) and 0xFF) * mult).roundToInt().coerceIn(0, 255)
                val b = ((px and 0xFF) * mult).roundToInt().coerceIn(0, 255)
                outPx[idx] = (a shl 24) or packRgb(r, g, b)
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    internal fun applyChannelLutPreserveAlpha(
        src: Bitmap,
        rLut: IntArray,
        gLut: IntArray,
        bLut: IntArray
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)
        for (i in inPx.indices) {
            val px = inPx[i]
            val a = (px ushr 24) and 0xFF
            if (a == 0) continue
            val r = rLut[(px shr 16) and 0xFF]
            val g = gLut[(px shr 8) and 0xFF]
            val b = bLut[px and 0xFF]
            outPx[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    internal inline fun transformPixelsPreserveAlpha(
        src: Bitmap,
        transformRgb: (r: Int, g: Int, b: Int) -> Int
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)
        for (i in inPx.indices) {
            val px = inPx[i]
            val a = (px ushr 24) and 0xFF
            if (a == 0) continue
            val rgb = transformRgb((px shr 16) and 0xFF, (px shr 8) and 0xFF, px and 0xFF)
            outPx[i] = (a shl 24) or (rgb and 0x00FFFFFF)
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyGradientFlow(
        src: Bitmap,
        fx: FxEffectInstance
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)

        val progress = fx.getParam("progress", 0f) / 100f
        val freq = (fx.getParam("frequency", 100f) / 100f).coerceIn(0.01f, 4f)
        val amp = (fx.getParam("amplitude", 120f) / 100f).coerceIn(0f, 10f)
        val scale = (fx.getParam("scale", 100f) / 100f).coerceIn(0.1f, 5f)
        val invScale = 1f / scale
        val rotRad = Math.toRadians(fx.getParam("rotate", 0f).toDouble())
        val cosR = cos(rotRad).toFloat()
        val sinR = sin(rotRad).toFloat()
        val offX = fx.getParam("offset_x", 0f) / 500f
        val offY = fx.getParam("offset_y", 0f) / 500f
        val stretchX = fx.getParam("stretch_x", 1f).coerceIn(0.1f, 5f)
        val stretchY = fx.getParam("stretch_y", 1f).coerceIn(0.1f, 5f)
        val invStretchX = 1f / stretchX
        val invStretchY = 1f / stretchY
        val alphaMix = ((fx.getParam("alpha", 100f) / 100f) * fx.intensity).coerceIn(0f, 1f)
        val hard = (fx.getParam("hard", 100f) / 100f).coerceIn(0f, 3f)

        val colA = fx.getColorArgb("key_a_r", "key_a_g", "key_a_b", 0xFFF2CCB6L).toInt()
        val colB = fx.getColorArgb("key_b_r", "key_b_g", "key_b_b", 0xFF306CF5L).toInt()
        val colC = fx.getColorArgb("key_c_r", "key_c_g", "key_c_b", 0xFFF472B6L).toInt()
        val colD = fx.getColorArgb("key_d_r", "key_d_g", "key_d_b", 0xFF1E1B4BL).toInt()

        val opA = (fx.getColorOpacityPercent("key_a_a", 100f) / 100f).coerceIn(0f, 1f)
        val opB = (fx.getColorOpacityPercent("key_b_a", 100f) / 100f).coerceIn(0f, 1f)
        val opC = (fx.getColorOpacityPercent("key_c_a", 100f) / 100f).coerceIn(0f, 1f)
        val opD = (fx.getColorOpacityPercent("key_d_a", 100f) / 100f).coerceIn(0f, 1f)

        val aR = ((colA shr 16) and 0xFF).toFloat()
        val aG = ((colA shr 8) and 0xFF).toFloat()
        val aB = (colA and 0xFF).toFloat()

        val bR = ((colB shr 16) and 0xFF).toFloat()
        val bG = ((colB shr 8) and 0xFF).toFloat()
        val bB = (colB and 0xFF).toFloat()

        val cR = ((colC shr 16) and 0xFF).toFloat()
        val cG = ((colC shr 8) and 0xFF).toFloat()
        val cB = (colC and 0xFF).toFloat()

        val dR = ((colD shr 16) and 0xFF).toFloat()
        val dG = ((colD shr 8) and 0xFF).toFloat()
        val dB = (colD and 0xFF).toFloat()

        val phase = progress * 6.2831855f
        val spatialFreq = freq * 3.2f
        val warpAmp = amp * 0.65f
        val contrastPower = (0.35f + hard * 0.65f).coerceIn(0.2f, 3.0f)
        val brightnessBoost = if (hard > 1.0f) 1f + (hard - 1f) * 0.28f else (0.5f + hard * 0.5f)

        // 1. Hardware-Accelerated GPU RenderNode + HardwareBuffer Path (API 34+)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val gpuOut = runCatching {
                val runtimeShader = android.graphics.RuntimeShader(AGSL_GRADIENT_FLOW_SHADER)
                runtimeShader.setFloatUniform("resolution", w.toFloat(), h.toFloat())
                runtimeShader.setFloatUniform("phase", phase)
                runtimeShader.setFloatUniform("spatialFreq", spatialFreq)
                runtimeShader.setFloatUniform("warpAmp", warpAmp)
                runtimeShader.setFloatUniform("invScale", invScale)
                runtimeShader.setFloatUniform("cosR", cosR)
                runtimeShader.setFloatUniform("sinR", sinR)
                runtimeShader.setFloatUniform("offsetNorm", offX, offY)
                runtimeShader.setFloatUniform("invStretch", invStretchX, invStretchY)
                runtimeShader.setFloatUniform("alphaMix", alphaMix)
                runtimeShader.setFloatUniform("contrastPower", contrastPower)
                runtimeShader.setFloatUniform("brightnessBoost", brightnessBoost)
                runtimeShader.setFloatUniform("colA", aR / 255f, aG / 255f, aB / 255f, opA)
                runtimeShader.setFloatUniform("colB", bR / 255f, bG / 255f, bB / 255f, opB)
                runtimeShader.setFloatUniform("colC", cR / 255f, cG / 255f, cB / 255f, opC)
                runtimeShader.setFloatUniform("colD", dR / 255f, dG / 255f, dB / 255f, opD)

                val renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(runtimeShader, "image")
                val renderNode = android.graphics.RenderNode("GradientFlowGpuNode").apply {
                    setPosition(0, 0, w, h)
                    setRenderEffect(renderEffect)
                }
                val recordingCanvas = renderNode.beginRecording(w, h)
                try {
                    recordingCanvas.drawBitmap(src, 0f, 0f, null)
                } finally {
                    renderNode.endRecording()
                }
                com.zenith.studio.effects.headless.HardwareBufferExportPipeline.renderExistingNodeToBitmap(
                    renderNode = renderNode,
                    widthPx = w,
                    heightPx = h
                )
            }.getOrNull()
            if (gpuOut != null && !gpuOut.isRecycled) {
                return gpuOut
            }
        }

        // 2. High-Throughput Trigonometric LUT Software Fallback
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val invW = 1f / w.toFloat()
        val invH = 1f / h.toFloat()
        val applyContrastCurve = abs(contrastPower - 1f) > 0.03f
        val phase07 = phase * 0.7f
        val phase085 = phase * 0.85f
        val phase11 = phase * 1.1f
        val phase05 = phase * 0.5f
        val phase065 = phase * 0.65f

        for (y in 0 until h) {
            val row = y * w
            val ny = (y * invH - 0.5f) - offY
            for (x in 0 until w) {
                val idx = row + x
                val px = inPx[idx]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue

                val nx = (x * invW - 0.5f) - offX
                val rx = (nx * cosR - ny * sinR) * invScale * invStretchX
                val ry = (nx * sinR + ny * cosR) * invScale * invStretchY

                val sx = rx * spatialFreq
                val sy = ry * spatialFreq

                val qx = fastSin(sy * 1.35f + phase) + fastCos(sx * 0.95f - phase07) * 0.6f
                val qy = fastCos(sx * 1.25f + phase085) - fastSin(sy * 1.15f + phase11) * 0.6f

                val wx = sx + warpAmp * fastSin(qx * 1.6f + sy * 0.8f + phase05)
                val wy = sy + warpAmp * fastCos(qy * 1.6f - sx * 0.8f + phase065)

                var uMix = (0.5f + 0.5f * fastSin(wx)).coerceIn(0f, 1f)
                var vMix = (0.5f + 0.5f * fastCos(wy)).coerceIn(0f, 1f)

                uMix = uMix * uMix * (3f - 2f * uMix)
                vMix = vMix * vMix * (3f - 2f * vMix)
                if (applyContrastCurve) {
                    uMix = ((uMix - 0.5f) * contrastPower + 0.5f).coerceIn(0f, 1f)
                    vMix = ((vMix - 0.5f) * contrastPower + 0.5f).coerceIn(0f, 1f)
                }

                val topR = aR + (bR - aR) * uMix
                val topG = aG + (bG - aG) * uMix
                val topB = aB + (bB - aB) * uMix
                val topOp = opA + (opB - opA) * uMix

                val botR = cR + (dR - cR) * uMix
                val botG = cG + (dG - cG) * uMix
                val botB = cB + (dB - cB) * uMix
                val botOp = opC + (opD - opC) * uMix

                val meshR = (topR + (botR - topR) * vMix) * brightnessBoost
                val meshG = (topG + (botG - topG) * vMix) * brightnessBoost
                val meshB = (topB + (botB - topB) * vMix) * brightnessBoost
                val meshOp = (topOp + (botOp - topOp) * vMix) * alphaMix

                val srcR = ((px shr 16) and 0xFF).toFloat()
                val srcG = ((px shr 8) and 0xFF).toFloat()
                val srcB = (px and 0xFF).toFloat()

                val outR = (srcR + (meshR - srcR) * meshOp).roundToInt().coerceIn(0, 255)
                val outG = (srcG + (meshG - srcG) * meshOp).roundToInt().coerceIn(0, 255)
                val outB = (srcB + (meshB - srcB) * meshOp).roundToInt().coerceIn(0, 255)

                outPx[idx] = (a shl 24) or packRgb(outR, outG, outB)
            }
        }

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    internal fun packRgb(r: Int, g: Int, b: Int): Int {
        return ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }
}
