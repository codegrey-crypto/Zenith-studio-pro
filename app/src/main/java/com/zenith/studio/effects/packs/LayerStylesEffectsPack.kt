package com.zenith.studio.effects.packs

import android.graphics.Bitmap
import android.graphics.Color
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.PI
import kotlin.math.abs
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
 * Pack 2: Layer Styles (`fx`), Architectural Reeded Glass, Glass Morphism, Bevel & Emboss,
 * Satin Contour Wave, Inner/Outer Glow, Drop/Inner Shadow, and Overlay Shaders.
 */
object LayerStylesEffectsPack {

    const val AGSL_REEDED_GLASS_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float lineDensity;
        uniform float refractionStrength;
        uniform float blurMix;
        uniform int orientation;

        vec4 main(vec2 fragCoord) {
            vec2 res = max(resolution, vec2(1.0));
            vec2 uv = fragCoord / res;
            float coord = (orientation == 1) ? uv.y : ((orientation == 2) ? (uv.x + uv.y) * 0.7071 : uv.x);
            float phase = coord * lineDensity * 6.2831853;
            float fluteNormal = sin(phase);
            float disp = fluteNormal * refractionStrength;
            vec2 offsetDir = (orientation == 1) ? vec2(0.0, 1.0) : vec2(1.0, 0.0);

            // Chromatic dispersion across each cylindrical glass flute
            vec4 sampleR = image.eval(clamp(fragCoord + offsetDir * (disp * 1.12), vec2(0.0), res - 1.0));
            vec4 sampleG = image.eval(clamp(fragCoord + offsetDir * disp, vec2(0.0), res - 1.0));
            vec4 sampleB = image.eval(clamp(fragCoord + offsetDir * (disp * 0.88), vec2(0.0), res - 1.0));

            float a = sampleG.a;
            if (a <= 0.0001) return vec4(0.0);

            vec3 refracted = vec3(
                sampleR.a > 0.001 ? sampleR.r / sampleR.a : sampleG.r / a,
                sampleG.g / a,
                sampleB.a > 0.001 ? sampleB.b / sampleB.a : sampleG.b / a
            );

            // Specular cylindrical ridge highlight + trough shadow
            float ridgeHighlight = pow(max(0.0, cos(phase - 0.65)), 6.0) * 0.28;
            float troughShadow = pow(max(0.0, -sin(phase)), 3.0) * 0.14;
            vec3 outRgb = clamp(refracted + vec3(ridgeHighlight) - vec3(troughShadow), 0.0, 1.0);
            return vec4(outRgb * a, a);
        }
    """

    val DEFINITIONS: Map<String, EffectPackDefinition> by lazy {
        listOf(
            buildDropShadowDef(),
            buildInnerShadowDef(),
            buildStrokeFxDef(),
            buildOuterGlowDef(),
            buildInnerGlowDef(),
            buildBevelEmbossDef("bevel_emboss", "Bevel & Emboss (AGSL)"),
            buildBevelEmbossDef("ibis_bevel", "Bevel (Inner/Outer)"),
            buildSatinDef(),
            buildColorOverlayDef(),
            buildGradientOverlayDef(),
            buildPatternOverlayDef(),
            buildGlassMorphismDef(),
            buildReededGlassDef(),
            buildGridsFxDef()
        ).associateBy { it.typeId }
    }

    private fun buildDropShadowDef() = EffectPackDefinition(
        typeId = "drop_shadow",
        title = "Drop Shadow",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Shadow Color & Opacity",
                defaultColorArgb = 0xFF000000L,
                defaultOpacity = 75f
            ),
            EffectControlSpec.FloatSlider("distance", "Distance (px)", 0f, 2000f, 14f, 1f, "px"),
            EffectControlSpec.FloatSlider("blur", "Blur Radius (px)", 0f, 1500f, 18f, 1f, "px"),
            EffectControlSpec.FloatSlider("angle", "Angle", 0f, 360f, 135f, 1f, "°"),
            EffectControlSpec.FloatSlider("spread", "Spread", 0f, 100f, 15f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            val col = fx.getColorArgb(defaultArgb = 0xFF000000L).toInt()
            val opacity = (fx.getParam("color_opacity", 75f) / 100f).coerceIn(0f, 1f)
            val scale = if (isPreview) 0.35f else 1f
            val dist = fx.getParam("distance", 14f) * scale
            val blur = (fx.getParam("blur", 18f) * scale).roundToInt().coerceIn(0, 1500)
            val angleRad = Math.toRadians(fx.getParam("angle", 135f).toDouble())
            val dx = (cos(angleRad) * dist).roundToInt()
            val dy = (sin(angleRad) * dist).roundToInt()
            renderBitmapDropShadowOrOuterGlow(src, col, opacity, dx, dy, blur.coerceAtLeast(1))
        }
    )

    private fun buildInnerShadowDef() = EffectPackDefinition(
        typeId = "inner_shadow",
        title = "Inner Shadow",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Inner Shadow Color & Opacity",
                defaultColorArgb = 0xFF000000L,
                defaultOpacity = 70f
            ),
            EffectControlSpec.FloatSlider("distance", "Distance (px)", 0f, 2000f, 10f, 1f, "px"),
            EffectControlSpec.FloatSlider("blur", "Blur Size (px)", 0f, 1500f, 16f, 1f, "px"),
            EffectControlSpec.FloatSlider("angle", "Light Angle", 0f, 360f, 135f, 1f, "°"),
            EffectControlSpec.FloatSlider("choke", "Choke", 0f, 100f, 15f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            val col = fx.getColorArgb(defaultArgb = 0xFF000000L).toInt()
            val opacity = (fx.getParam("color_opacity", 70f) / 100f).coerceIn(0f, 1f)
            val scale = if (isPreview) 0.4f else 1f
            val dist = fx.getParam("distance", 10f) * scale
            val blur = (fx.getParam("blur", 16f) * scale).roundToInt().coerceIn(0, 1500)
            val angleRad = Math.toRadians(fx.getParam("angle", 135f).toDouble())
            val dx = (cos(angleRad) * dist).roundToInt()
            val dy = (sin(angleRad) * dist).roundToInt()
            val chokePct = fx.getParam("choke", 15f).coerceIn(0f, 100f)
            renderInnerEdgeShadowOrGlow(src, col, opacity, dx, dy, blur, false, chokePct)
        }
    )

    private fun buildStrokeFxDef() = EffectPackDefinition(
        typeId = "stroke_fx",
        title = "Stroke / Border",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Stroke Color & Opacity",
                defaultColorArgb = 0xFF00E676L,
                defaultOpacity = 100f
            ),
            EffectControlSpec.FloatSlider("width", "Stroke Width (px)", 1f, 100f, 6f, 1f, "px"),
            EffectControlSpec.DiscreteStepper("position", "Position", listOf("Inside", "Center", "Outside"), 0)
        ),
        processor = { src, fx, isPreview ->
            val col = fx.getColorArgb(defaultArgb = 0xFF00E676L).toInt()
            val colorOpacity = (fx.getColorOpacityPercent("color_opacity", 100f) / 100f).coerceIn(0f, 1f)
            val effectiveOpacity = (colorOpacity * fx.intensity.coerceIn(0f, 1f)).coerceIn(0f, 1f)
            val bitmapScale = activeBitmapScaleThreadLocal.get() ?: (if (isPreview) 0.5f else 1f)
            val widthPx = (fx.getParam("width", 6f) * bitmapScale).coerceIn(1f, 250f)
            val position = fx.getIntParam("position", 0).coerceIn(0, 2)
            renderAlphaContourStroke(src, col, effectiveOpacity, widthPx, position)
        }
    )

    private fun buildOuterGlowDef() = EffectPackDefinition(
        typeId = "outer_glow",
        title = "Outer Glow",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Glow Color & Opacity",
                defaultColorArgb = 0xFF00E5FFL,
                defaultOpacity = 85f
            ),
            EffectControlSpec.FloatSlider("size", "Glow Radius (px)", 0f, 2000f, 24f, 1f, "px"),
            EffectControlSpec.FloatSlider("spread", "Spread Intensity", 0f, 100f, 30f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            val col = fx.getColorArgb(defaultArgb = 0xFF00E5FFL).toInt()
            val opacity = (fx.getParam("color_opacity", 85f) / 100f).coerceIn(0f, 1f)
            val size = (fx.getParam("size", 24f) * (if (isPreview) 0.4f else 1f)).roundToInt().coerceIn(0, 1500)
            renderBitmapDropShadowOrOuterGlow(src, col, opacity, 0, 0, size.coerceAtLeast(1))
        }
    )

    private fun buildInnerGlowDef() = EffectPackDefinition(
        typeId = "inner_glow",
        title = "Inner Glow",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Glow Color & Alpha",
                defaultColorArgb = 0xFF00E676L,
                defaultOpacity = 75f
            ),
            EffectControlSpec.FloatSlider("size", "Radius (px)", 0f, 2000f, 50f, 1f, "px"),
            EffectControlSpec.FloatSlider("hardness", "Hardness", 0f, 1f, 0.20f, 0.01f, ""),
            EffectControlSpec.DiscreteStepper("source", "Glow Source", listOf("Edge", "Center"), 0)
        ),
        agslShaderSource = AGSL_INNER_GLOW_SHADER,
        processor = { src, fx, isPreview ->
            val col = fx.getColorArgb(defaultArgb = 0xFF00E676L).toInt()
            val opacity = (fx.getParam("color_opacity", 75f) / 100f).coerceIn(0f, 1f)
            val rawRadius = fx.getParam("size", 50f) * (if (isPreview) 0.45f else 1f)
            val radiusPx = rawRadius.coerceIn(0f, 2000f)
            val hardness = if (fx.params.containsKey("hardness")) {
                fx.getParam("hardness", 0.20f).coerceIn(0f, 1f)
            } else if (fx.params.containsKey("choke")) {
                (fx.getParam("choke", 20f) / 100f).coerceIn(0f, 1f)
            } else {
                0.20f
            }
            val centerMode = fx.getIntParam("source", 0) == 1
            renderAlightMotionInnerGlow(
                src = src,
                glowColor = col,
                opacity = opacity,
                radiusPx = radiusPx,
                hardness = hardness,
                centerMode = centerMode,
                blendMode = fx.blendMode
            )
        }
    )

    private fun buildBevelEmbossDef(typeId: String, title: String) = EffectPackDefinition(
        typeId = typeId,
        title = title,
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.FloatSlider("depth", "Relief Depth", 5f, 100f, 65f, 1f, "%"),
            EffectControlSpec.FloatSlider("size", "Bevel Width (px)", 2f, 36f, 10f, 1f, "px"),
            EffectControlSpec.FloatSlider("angle", "Light Angle", 0f, 360f, 130f, 1f, "°"),
            EffectControlSpec.FloatSlider("altitude", "Light Altitude", 10f, 85f, 42f, 1f, "°"),
            EffectControlSpec.ColorWheelAndPalette(
                label = "Specular Highlight Tint & Opacity",
                defaultColorArgb = 0xFFFFFFFFL,
                defaultOpacity = 80f
            )
        ),
        processor = { src, fx, _ ->
            val depth = (fx.getParam("depth", 65f) / 25f).coerceIn(0.15f, 8f)
            val sizeLogicalPx = fx.getParam("size", 10f).coerceIn(2f, 48f)
            val pixelScale = (activeBitmapScaleThreadLocal.get()
                ?: com.zenith.studio.domain.rendering.CanvasRenderContextHolder.current().scale)
                .coerceIn(0.15f, 8f)
            val angleDeg = fx.getParam("angle", 130f)
            val altitudeDeg = fx.getParam("altitude", 42f)
            val specColor = fx.getColorArgb(defaultArgb = 0xFFFFFFFFL).toInt()
            val specOpacity = (fx.getParam("color_opacity", 80f) / 100f).coerceIn(0f, 1f)
            applyBevelEmbossBlinnPhong(
                src = src,
                depth = depth,
                sizeLogicalPx = sizeLogicalPx,
                pixelScale = pixelScale,
                angleDeg = angleDeg,
                altitudeDeg = altitudeDeg,
                specColor = specColor,
                specOpacity = specOpacity
            )
        }
    )

    private fun buildSatinDef() = EffectPackDefinition(
        typeId = "satin",
        title = "Satin Contour Wave",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Satin Wave Color & Opacity",
                defaultColorArgb = 0xFF090D16L,
                defaultOpacity = 65f
            ),
            EffectControlSpec.FloatSlider("distance", "Wave Distance (px)", 4f, 80f, 24f, 1f, "px"),
            EffectControlSpec.FloatSlider("size", "Softness Size (px)", 2f, 64f, 18f, 1f, "px"),
            EffectControlSpec.FloatSlider("angle", "Wave Angle", 0f, 360f, 135f, 1f, "°"),
            EffectControlSpec.DiscreteStepper("contour", "Contour Curve", listOf("Gaussian", "Inverted", "Double Ring"), 1)
        ),
        processor = { src, fx, _ ->
            val col = fx.getColorArgb(defaultArgb = 0xFF090D16L).toInt()
            val opacity = (fx.getParam("color_opacity", 65f) / 100f).coerceIn(0f, 1f)
            val dist = fx.getParam("distance", 24f)
            val size = fx.getParam("size", 18f).coerceAtLeast(2f)
            val angleRad = Math.toRadians(fx.getParam("angle", 135f).toDouble())
            val contour = fx.getIntParam("contour", 1)
            applySatinContourShader(src, col, opacity, dist, size, angleRad, contour)
        }
    )

    private fun buildColorOverlayDef() = EffectPackDefinition(
        typeId = "color_overlay",
        title = "Color Overlay",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Overlay Color & Opacity",
                defaultColorArgb = 0xFF00E676L,
                defaultOpacity = 75f
            ),
            EffectControlSpec.DiscreteStepper(
                key = "blend_mode",
                label = "Blend Mode",
                options = listOf("Normal", "Multiply", "Screen", "Overlay"),
                defaultIndex = 0
            )
        ),
        processor = { src, fx, _ ->
            val col = fx.getColorArgb(defaultArgb = 0xFF00E676L).toInt()
            val op = (fx.getParam("color_opacity", 75f) / 100f).coerceIn(0f, 1f)
            val mode = fx.getIntParam("blend_mode", 0)
            val oR = (col shr 16) and 0xFF
            val oG = (col shr 8) and 0xFF
            val oB = col and 0xFF
            ColorAdjustEffectsPack.transformPixelsPreserveAlpha(src) { r, g, b ->
                val br = blendChannel(r, oR, mode)
                val bg = blendChannel(g, oG, mode)
                val bb = blendChannel(b, oB, mode)
                ColorAdjustEffectsPack.packRgb(
                    (r + (br - r) * op).roundToInt().coerceIn(0, 255),
                    (g + (bg - g) * op).roundToInt().coerceIn(0, 255),
                    (b + (bb - b) * op).roundToInt().coerceIn(0, 255)
                )
            }
        }
    )

    private fun buildGradientOverlayDef() = EffectPackDefinition(
        typeId = "gradient_overlay",
        title = "Gradient Overlay",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Primary Gradient Color & Opacity",
                defaultColorArgb = 0xFFFF3D57L,
                defaultOpacity = 80f
            ),
            EffectControlSpec.FloatSlider("angle", "Gradient Angle", 0f, 360f, 45f, 1f, "°"),
            EffectControlSpec.FloatSlider("scale", "Gradient Scale", 25f, 150f, 100f, 1f, "%"),
            EffectControlSpec.DiscreteStepper("style", "Gradient Style", listOf("Linear", "Radial", "Reflected"), 0)
        ),
        processor = { src, fx, _ ->
            val c1 = fx.getColorArgb(defaultArgb = 0xFFFF3D57L).toInt()
            val c2 = 0xFF00E5FF.toInt()
            val op = (fx.getParam("color_opacity", 80f) / 100f).coerceIn(0f, 1f)
            val angleRad = Math.toRadians(fx.getParam("angle", 45f).toDouble())
            val scale = (fx.getParam("scale", 100f) / 100f).coerceAtLeast(0.2f)
            val style = fx.getIntParam("style", 0)
            applyGradientOverlay(src, c1, c2, op, angleRad, scale, style)
        }
    )

    private fun buildPatternOverlayDef() = EffectPackDefinition(
        typeId = "pattern_overlay",
        title = "Pattern Overlay",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.DiscreteStepper(
                key = "pattern_type",
                label = "Pattern Type",
                options = listOf("Carbon", "Hexagon", "Checker", "Diag Stripe"),
                defaultIndex = 0
            ),
            EffectControlSpec.FloatSlider("scale", "Pattern Cell Size (px)", 6f, 64f, 16f, 1f, "px"),
            EffectControlSpec.ColorWheelAndPalette(
                label = "Pattern Color & Opacity",
                defaultColorArgb = 0xFFFFFFFFL,
                defaultOpacity = 45f
            )
        ),
        processor = { src, fx, _ ->
            val pType = fx.getIntParam("pattern_type", 0)
            val cellSize = fx.getParam("scale", 16f).roundToInt().coerceIn(4, 64)
            val col = fx.getColorArgb(defaultArgb = 0xFFFFFFFFL).toInt()
            val op = (fx.getParam("color_opacity", 45f) / 100f).coerceIn(0f, 1f)
            applyProceduralPatternOverlay(src, pType, cellSize, col, op)
        }
    )

    const val AGSL_LIQUID_GLASS_SDF_SHADER = """
        uniform shader backdrop;
        uniform shader shapeMask;
        uniform float2 resolution;
        uniform float bevelRadius;
        uniform float refraction;
        uniform float shine;
        uniform float specularity;
        uniform float lightAngleDeg;
        uniform float lightElevationDeg;
        uniform float lightIntensity;
        uniform float frostBlur;
        uniform float fillOpacity;
        uniform float chromaticDispersion;
        uniform float4 baseColor;
        uniform float4 lightColor;

        vec4 main(vec2 fragCoord) {
            vec2 res = max(resolution, vec2(1.0));
            vec4 maskSample = shapeMask.eval(fragCoord);
            if (maskSample.a <= 0.001) return vec4(0.0);

            // 1. Smooth SDF Hemispherical Bevel Profile & 3D Surface Normal N
            float br = max(bevelRadius, 2.0);
            float aL = shapeMask.eval(clamp(fragCoord - vec2(br * 0.5, 0.0), vec2(0.0), res - 1.0)).a;
            float aR = shapeMask.eval(clamp(fragCoord + vec2(br * 0.5, 0.0), vec2(0.0), res - 1.0)).a;
            float aU = shapeMask.eval(clamp(fragCoord - vec2(0.0, br * 0.5), vec2(0.0), res - 1.0)).a;
            float aD = shapeMask.eval(clamp(fragCoord + vec2(0.0, br * 0.5), vec2(0.0), res - 1.0)).a;

            vec2 grad = vec2(aL - aR, aU - aD);
            float gradLen = length(grad);
            vec2 normal2D = (gradLen > 0.001) ? (grad / gradLen) : vec2(0.0);
            float oneMinusT = clamp(gradLen * 1.4, 0.0, 1.0);
            float z = sqrt(max(0.0, 1.0 - oneMinusT * oneMinusT));
            vec3 N = normalize(vec3(normal2D * oneMinusT, max(z, 0.001)));

            // 2. Background Refraction UV Displacement & Chromatic Dispersion
            float dispMag = br * refraction * oneMinusT;
            float spread = (chromaticDispersion * 0.01) * 0.42;
            vec2 uvOffset = -N.xy * dispMag;

            vec4 sR = backdrop.eval(clamp(fragCoord + uvOffset * (1.0 + spread), vec2(0.0), res - 1.0));
            vec4 sG = backdrop.eval(clamp(fragCoord + uvOffset, vec2(0.0), res - 1.0));
            vec4 sB = backdrop.eval(clamp(fragCoord + uvOffset * (1.0 - spread), vec2(0.0), res - 1.0));

            vec3 rgb = vec3(sR.r, sG.g, sB.b);
            rgb = mix(rgb, baseColor.rgb, clamp(fillOpacity * 0.01 * baseColor.a, 0.0, 1.0));
            rgb = mix(rgb, lightColor.rgb, clamp(lightColor.a * 0.45, 0.0, 1.0));

            // 3. 3D Light Source & Blinn-Phong Half-Vector Specular Reflection
            float theta = radians(lightAngleDeg);
            float phi = radians(lightElevationDeg);
            vec3 L = vec3(cos(theta) * cos(phi), -sin(theta) * cos(phi), sin(phi));
            vec3 V = vec3(0.0, 0.0, 1.0);
            vec3 H = normalize(L + V);
            float spec = pow(max(dot(N, H), 0.0), max(specularity * 0.35, 1.0)) * oneMinusT * lightIntensity * shine;
            rgb = clamp(rgb + lightColor.rgb * spec, 0.0, 1.0);
            return vec4(rgb * maskSample.a, maskSample.a);
        }
    """

    class SdfBevelField(
        val width: Int,
        val height: Int,
        val distPx: FloatArray,
        val normalX: FloatArray,
        val normalY: FloatArray
    )

    private fun buildGlassMorphismDef() = EffectPackDefinition(
        typeId = "glass_morphism",
        title = "Glass Morphism",
        category = FxCategory.LAYER_STYLES,
        agslShaderSource = AGSL_LIQUID_GLASS_SDF_SHADER,
        controls = listOf(
            EffectControlSpec.FloatSlider("bevel_radius", "Bevel Radius", 1f, 200f, 50f, 1f, "px"),
            EffectControlSpec.FloatSlider("refraction", "Refraction", 0f, 2.0f, 0.35f, 0.05f, ""),
            EffectControlSpec.FloatSlider("shine", "Shine", 0f, 2.0f, 0.85f, 0.05f, ""),
            EffectControlSpec.FloatSlider("specularity", "Specularity", 1f, 60f, 30f, 1f, ""),
            EffectControlSpec.FloatSlider("light_angle", "Light Angle", 0f, 360f, 45f, 1f, "°"),
            EffectControlSpec.FloatSlider("light_elevation", "Elevation", 0f, 90f, 45f, 1f, "°"),
            EffectControlSpec.FloatSlider("light_intensity", "Light Intensity", 0f, 2.0f, 1.0f, 0.05f, ""),
            EffectControlSpec.FloatSlider("frost_blur", "Frost Blur", 0f, 50f, 0f, 1f, "px"),
            EffectControlSpec.FloatSlider("fill_opacity", "Fill %", 0f, 100f, 0f, 1f, "%"),
            EffectControlSpec.FloatSlider("chromatic_dispersion", "Chromatic Dispersion", 0f, 100f, 25f, 1f, "%"),
            EffectControlSpec.ColorWheelAndPalette(
                label = "Light Color & Glass Tint",
                defaultColorArgb = 0xFFFFFFFFL,
                defaultOpacity = 0f
            )
        ),
        processor = { src, fx, isPreview ->
            applyLiquidGlassStandaloneShader(
                src = src,
                fx = fx,
                isPreview = isPreview
            )
        }
    )

    private fun buildReededGlassDef() = EffectPackDefinition(
        typeId = "reeded_glass",
        title = "Reeded Glass (Fluted AGSL)",
        category = FxCategory.LAYER_STYLES,
        agslShaderSource = AGSL_REEDED_GLASS_SHADER,
        controls = listOf(
            EffectControlSpec.FloatSlider("line_density", "Line Density (Flutes)", 5f, 100f, 28f, 1f),
            EffectControlSpec.FloatSlider("refraction_strength", "Refraction Strength", 0f, 50f, 22f),
            EffectControlSpec.FloatSlider("blur_mix", "Frost Blur Mix", 0f, 100f, 20f, 1f, "%"),
            EffectControlSpec.FloatSlider("fill_opacity", "Fill %", 0f, 100f, 0f, 1f, "%"),
            EffectControlSpec.DiscreteStepper("orientation", "Flute Orientation", listOf("Vertical", "Horizontal", "Diagonal"), 0)
        ),
        processor = { src, fx, isPreview ->
            val density = fx.getParam("line_density", 28f).coerceIn(5f, 100f)
            val refraction = fx.getParam("refraction_strength", 22f) * (if (isPreview) 0.45f else 1f)
            val blurMix = (fx.getParam("blur_mix", 20f) / 100f).coerceIn(0f, 1f)
            val orientation = fx.getIntParam("orientation", 0)
            applyReededGlassFlutedShader(src, density, refraction, blurMix, orientation)
        }
    )

    private fun buildGridsFxDef() = EffectPackDefinition(
        typeId = "grids_fx",
        title = "Grids Overlay",
        category = FxCategory.LAYER_STYLES,
        controls = listOf(
            EffectControlSpec.ColorWheelAndPalette(
                label = "Grid Color & Opacity",
                defaultColorArgb = 0xFF00E5FFL,
                defaultOpacity = 70f
            ),
            EffectControlSpec.FloatSlider("cell_size", "Grid Cell Size (px)", 4f, 400f, 48f, 1f, "px"),
            EffectControlSpec.FloatSlider("line_width", "Line Thickness (px)", 0.1f, 20.0f, 1.5f, 0.1f, "px"),
            EffectControlSpec.DiscreteStepper("grid_style", "Grid Geometry", listOf("Square", "Isometric", "Cross Dots"), 0)
        ),
        processor = { src, fx, isPreview ->
            val col = fx.getColorArgb(defaultArgb = 0xFF00E5FFL).toInt()
            val op = (fx.getColorOpacityPercent("color_opacity", 70f) / 100f).coerceIn(0f, 1f)
            val cell = (fx.getParam("cell_size", 48f) * (if (isPreview) 0.5f else 1f)).roundToInt().coerceIn(4, 400)
            val lw = fx.getParam("line_width", 1.5f).coerceIn(0.1f, 20.0f)
            val style = fx.getIntParam("grid_style", 0)
            applyGridOverlayShader(src, col, op, cell, lw, style)
        }
    )

    /**
     * Computes a smooth 2-pass Chamfer Signed Distance Field (SDF) and outward surface normal
     * vectors (normalX, normalY) from the shape silhouette mask in O(W * H).
     */
    fun computeSdfBevelField(maskPx: IntArray, w: Int, h: Int): SdfBevelField {
        val size = w * h
        val dist = FloatArray(size)
        val maxD = 1e4f

        for (y in 0 until h) {
            val row = y * w
            val isEdgeY = y == 0 || y == h - 1
            for (x in 0 until w) {
                val a = (maskPx[row + x] ushr 24) and 0xFF
                if (a < 16) {
                    dist[row + x] = 0f
                } else if (isEdgeY || x == 0 || x == w - 1) {
                    dist[row + x] = 1f
                } else {
                    dist[row + x] = maxD
                }
            }
        }

        // Forward pass (top-left to bottom-right)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var d = dist[row + x]
                if (d == 0f) continue
                if (x > 0) d = min(d, dist[row + x - 1] + 1f)
                if (y > 0) {
                    val prevRow = (y - 1) * w
                    d = min(d, dist[prevRow + x] + 1f)
                    if (x > 0) d = min(d, dist[prevRow + x - 1] + 1.4142f)
                    if (x < w - 1) d = min(d, dist[prevRow + x + 1] + 1.4142f)
                }
                dist[row + x] = d
            }
        }

        // Backward pass (bottom-right to top-left)
        for (y in h - 1 downTo 0) {
            val row = y * w
            for (x in w - 1 downTo 0) {
                var d = dist[row + x]
                if (d == 0f) continue
                if (x < w - 1) d = min(d, dist[row + x + 1] + 1f)
                if (y < h - 1) {
                    val nextRow = (y + 1) * w
                    d = min(d, dist[nextRow + x] + 1f)
                    if (x < w - 1) d = min(d, dist[nextRow + x + 1] + 1.4142f)
                    if (x > 0) d = min(d, dist[nextRow + x - 1] + 1.4142f)
                }
                dist[row + x] = d
            }
        }

        // Compute smooth outward surface normals (-grad(dist)) using a 2px central difference kernel
        val nxArr = FloatArray(size)
        val nyArr = FloatArray(size)
        for (y in 0 until h) {
            val row = y * w
            val yM = (y - 2).coerceAtLeast(0) * w
            val yP = (y + 2).coerceAtMost(h - 1) * w
            for (x in 0 until w) {
                if (dist[row + x] <= 0f) continue
                val xM = (x - 2).coerceAtLeast(0)
                val xP = (x + 2).coerceAtMost(w - 1)
                // Outward normal points toward decreasing distance (toward the shape's outer edge)
                val gx = (dist[row + xM] - dist[row + xP]) + 0.5f * (dist[yM + xM] - dist[yM + xP] + dist[yP + xM] - dist[yP + xP])
                val gy = (dist[yM + x] - dist[yP + x]) + 0.5f * (dist[yM + xM] - dist[yP + xM] + dist[yM + xP] - dist[yP + xP])
                val len = hypot(gx, gy)
                if (len > 0.0001f) {
                    nxArr[row + x] = gx / len
                    nyArr[row + x] = gy / len
                }
            }
        }
        return SdfBevelField(w, h, dist, nxArr, nyArr)
    }

    // Reusable pixel buffers to eliminate per-frame IntArray heap allocations during 60 FPS glass dragging
    private val glassOutBufferLock = Any()
    private var reusableGlassOutPx = IntArray(0)
    private var reusableBlurTempPx = IntArray(0)

    private fun acquireReusableGlassOutBuffer(size: Int): IntArray {
        if (reusableGlassOutPx.size < size) {
            reusableGlassOutPx = IntArray(size)
        }
        java.util.Arrays.fill(reusableGlassOutPx, 0, size, 0)
        return reusableGlassOutPx
    }

    /**
     * Fast branchless approximation for `x^exp` on `[0..1]` used during interactive 60 FPS drag
     * so low-end MediaTek Helio G81 CPUs never stall on `Float.pow` inside tight pixel loops.
     */
    @Suppress("NOTHING_TO_INLINE")
    private inline fun fastSpecularPow(base: Float, exp: Float): Float {
        if (base <= 0.001f) return 0f
        // Rational Schlick-style approximation: x / (exp - exp*x + x)
        val denom = exp - exp * base + base
        return if (denom > 1e-4f) (base / denom).coerceIn(0f, 1f) else 0f
    }

    /**
     * 60 FPS Zero-Lag Alight Motion-Style 3D Beveled Refractive Glass Renderer.
     *
     * Evaluates:
     * 1. Smooth SDF hemispherical lens bevel profile:
     *    `t = clamp(d / bevelRadius, 0.0, 1.0)`, `z = sqrt(1.0 - (1.0 - t)^2)`,
     *    3D surface normal `N = normalize(grad(d) * (1 - t), z)`
     * 2. Background UV refraction displaced along `N.xy * bevelRadius * refraction * (1 - t)`
     *    with RGB Chromatic Dispersion and crystal-clear `frost_blur == 0` default
     * 3. 3D Light Source `(lightAngle, lightElevation, lightIntensity)` + Blinn-Phong Half-Vector
     *    Specular reflection `(max(N . H, 0))^specularity * shine * lightIntensity`
     * 4. Controllable Base Color `Fill %` (`fill_opacity`, default `5%`) modulated by `layerFillOpacity`
     */
    fun renderLiquidGlassFromCachedBackdrop(
        preBlurredBackdropPx: IntArray,
        rawBackdropPx: IntArray,
        backdropW: Int,
        backdropH: Int,
        maskPx: IntArray,
        sdfField: SdfBevelField,
        layerLeft: Float,
        layerTop: Float,
        layerWidth: Float,
        layerHeight: Float,
        artboardWidth: Float,
        artboardHeight: Float,
        targetW: Int,
        targetH: Int,
        baseColorArgb: Long,
        fx: FxEffectInstance,
        isPreview: Boolean,
        layerFillOpacity: Float = 1f
    ): Bitmap {
        val w = targetW.coerceAtLeast(1)
        val h = targetH.coerceAtLeast(1)
        val totalPx = w * h

        val scaleFactor = if (isPreview) 0.5f else 1f
        val blurPx = fx.getParam("frost_blur", 0f).coerceIn(0f, 60f)
        val blurMix = if (blurPx <= 0.05f) 0f else (blurPx / 10f).coerceIn(0f, 1f)

        val rawRefract = fx.params["refraction"] ?: 0.35f
        val refractStrength = if (rawRefract > 2.01f) {
            (rawRefract / 100f).coerceIn(0f, 2f)
        } else {
            rawRefract.coerceIn(0f, 2f)
        }

        val rawBevel = fx.params["bevel_radius"] ?: fx.params["bevel_width"] ?: 50f
        val bevelRadius = (rawBevel * scaleFactor).coerceIn(2f, max(w, h) * 0.48f)

        val lightAngleDeg = fx.params["light_angle"] ?: fx.params["light_direction"] ?: 45f
        val lightElevationDeg = (fx.params["light_elevation"] ?: 45f).coerceIn(0f, 90f)
        val lightIntensity = (fx.params["light_intensity"] ?: 1.0f).coerceIn(0f, 2.0f)

        val rawShine = fx.params["shine"] ?: fx.params["specular_rim"]?.let { it / 100f } ?: 0.85f
        val shine = rawShine.coerceIn(0f, 2.0f)
        val specularity = (fx.params["specularity"] ?: 30f).coerceIn(1f, 60f)
        val specExp = specularity * 0.35f
        val dispersion = (fx.getParam("chromatic_dispersion", 25f) / 100f).coerceIn(0f, 1f)

        // 3D Light Direction Vector L = (cos(theta)*cos(phi), -sin(theta)*cos(phi), sin(phi))
        val thetaRad = Math.toRadians(lightAngleDeg.toDouble())
        val phiRad = Math.toRadians(lightElevationDeg.toDouble())
        val cosPhi = cos(phiRad).toFloat()
        val lx = (cos(thetaRad) * cosPhi).toFloat()
        val ly = (-sin(thetaRad) * cosPhi).toFloat()
        val lz = sin(phiRad).toFloat()

        // Blinn-Phong Half-Vector H = normalize(L + V), where V = (0, 0, 1)
        val hLen = sqrt(lx * lx + ly * ly + (lz + 1f) * (lz + 1f)).coerceAtLeast(1e-4f)
        val hx = lx / hLen
        val hy = ly / hLen
        val hz = (lz + 1f) / hLen

        // Light Color & Glass Tint from ColorWheelAndPalette (default 0% tint so glass is crystal clear unless increased)
        val fxLightCol = fx.getColorArgb(defaultArgb = 0xFFFFFFFFL).toInt()
        val lightR = (fxLightCol shr 16) and 0xFF
        val lightG = (fxLightCol shr 8) and 0xFF
        val lightB = fxLightCol and 0xFF
        val tintOpacity = (fx.getColorOpacityPercent("color_opacity", 0f) / 100f).coerceIn(0f, 1f)

        // Base Layer Color Fill % (default 0% so shape is pure glass filament unless Fill % is increased)
        val baseCol = baseColorArgb.toInt()
        val baseR = (baseCol shr 16) and 0xFF
        val baseG = (baseCol shr 8) and 0xFF
        val baseB = baseCol and 0xFF
        val fillPct = (fx.getParam("fill_opacity", 0f) / 100f).coerceIn(0f, 1f)
        val effectiveBaseFill = (fillPct * layerFillOpacity.coerceIn(0f, 1f)).coerceIn(0f, 1f)

        val maxRefractDispLocal = bevelRadius * refractStrength
        val dispersionSpread = dispersion * 0.42f

        val abW = artboardWidth.coerceAtLeast(1f)
        val abH = artboardHeight.coerceAtLeast(1f)
        val lW = layerWidth.coerceAtLeast(1f)
        val lH = layerHeight.coerceAtLeast(1f)
        val localToBackdropScaleX = (lW / w.toFloat()) * (backdropW.toFloat() / abW)
        val localToBackdropScaleY = (lH / h.toFloat()) * (backdropH.toFloat() / abH)
        val baseBackdropOffsetX = (layerLeft / abW) * backdropW.toFloat()
        val baseBackdropOffsetY = (layerTop / abH) * backdropH.toFloat()

        val distArr = sdfField.distPx
        val nxArr = sdfField.normalX
        val nyArr = sdfField.normalY
        val invBevelR = 1f / bevelRadius
        val mixIntensity = fx.intensity.coerceIn(0f, 1f)
        val maxBx = backdropW - 1
        val maxBy = backdropH - 1

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        synchronized(glassOutBufferLock) {
            val outPx = acquireReusableGlassOutBuffer(totalPx)
            for (y in 0 until h) {
                val row = y * w
                val bgBaseY = baseBackdropOffsetY + y * localToBackdropScaleY
                for (x in 0 until w) {
                    val idx = row + x
                    val mA = (maskPx[idx] ushr 24) and 0xFF
                    if (mA == 0) continue

                    val bgBaseX = baseBackdropOffsetX + x * localToBackdropScaleX
                    val d = distArr[idx]
                    val nx = nxArr[idx]
                    val ny = nyArr[idx]

                    // 1. Smooth SDF Hemispherical Lens Bevel Profile & 3D Normal Vector N
                    val t = (d * invBevelR).coerceIn(0f, 1f)
                    val oneMinusT = 1f - t
                    val z = sqrt(max(0f, 1f - oneMinusT * oneMinusT))
                    val n3x = nx * oneMinusT
                    val n3y = ny * oneMinusT
                    val n3z = z

                    // 2. Background Refraction UV Displacement along N.xy
                    var dispX = 0f
                    var dispY = 0f
                    if (oneMinusT > 0.001f) {
                        val dispMag = maxRefractDispLocal * oneMinusT * mixIntensity
                        dispX = -nx * dispMag * localToBackdropScaleX
                        dispY = -ny * dispMag * localToBackdropScaleY
                    }

                    // 3. Chromatic Dispersion along the 3D edge normal
                    val bxR = (bgBaseX + dispX * (1f + dispersionSpread)).toInt().coerceIn(0, maxBx)
                    val byR = (bgBaseY + dispY * (1f + dispersionSpread)).toInt().coerceIn(0, maxBy)
                    val bxG = (bgBaseX + dispX).toInt().coerceIn(0, maxBx)
                    val byG = (bgBaseY + dispY).toInt().coerceIn(0, maxBy)
                    val bxB = (bgBaseX + dispX * (1f - dispersionSpread)).toInt().coerceIn(0, maxBx)
                    val byB = (bgBaseY + dispY * (1f - dispersionSpread)).toInt().coerceIn(0, maxBy)

                    var r: Float
                    var g: Float
                    var b: Float
                    if (blurMix <= 0.001f) {
                        // 100% Crystal-Clear Glass when frost_blur == 0
                        val pRawR = rawBackdropPx[byR * backdropW + bxR]
                        val pRawG = rawBackdropPx[byG * backdropW + bxG]
                        val pRawB = rawBackdropPx[byB * backdropW + bxB]
                        r = ((pRawR shr 16) and 0xFF).toFloat()
                        g = ((pRawG shr 8) and 0xFF).toFloat()
                        b = (pRawB and 0xFF).toFloat()
                    } else if (blurMix >= 0.99f) {
                        val pBlurR = preBlurredBackdropPx[byR * backdropW + bxR]
                        val pBlurG = preBlurredBackdropPx[byG * backdropW + bxG]
                        val pBlurB = preBlurredBackdropPx[byB * backdropW + bxB]
                        r = ((pBlurR shr 16) and 0xFF).toFloat()
                        g = ((pBlurG shr 8) and 0xFF).toFloat()
                        b = (pBlurB and 0xFF).toFloat()
                    } else {
                        val pRawR = rawBackdropPx[byR * backdropW + bxR]
                        val pRawG = rawBackdropPx[byG * backdropW + bxG]
                        val pRawB = rawBackdropPx[byB * backdropW + bxB]
                        val pBlurR = preBlurredBackdropPx[byR * backdropW + bxR]
                        val pBlurG = preBlurredBackdropPx[byG * backdropW + bxG]
                        val pBlurB = preBlurredBackdropPx[byB * backdropW + bxB]
                        r = ((pRawR shr 16) and 0xFF) * (1f - blurMix) + ((pBlurR shr 16) and 0xFF) * blurMix
                        g = ((pRawG shr 8) and 0xFF) * (1f - blurMix) + ((pBlurG shr 8) and 0xFF) * blurMix
                        b = (pRawB and 0xFF) * (1f - blurMix) + (pBlurB and 0xFF) * blurMix
                    }

                    // 4. Controllable Base Color Fill (default 5%, or 0% if Solid Opacity == 0%)
                    if (effectiveBaseFill > 0.001f) {
                        r += (baseR - r) * effectiveBaseFill
                        g += (baseG - g) * effectiveBaseFill
                        b += (baseB - b) * effectiveBaseFill
                    }

                    // 5. Subtle Glass Tint from ColorWheelAndPalette
                    if (tintOpacity > 0.001f) {
                        val tintFactor = tintOpacity * 0.45f
                        r += (lightR - r) * tintFactor
                        g += (lightG - g) * tintFactor
                        b += (lightB - b) * tintFactor
                    }

                    // 6. 3D Blinn-Phong Bevel Specular Highlight & Rim Reflection
                    if (oneMinusT > 0.001f && shine > 0.001f && lightIntensity > 0.001f) {
                        val nDotH = max(0f, n3x * hx + n3y * hy + n3z * hz)
                        val nDotL2D = nx * lx + ny * ly
                        val keyLight2D = max(0f, nDotL2D)
                        val rimBacklight2D = max(0f, -nDotL2D)
                        val outerEdgeFactor = (1f - (d / 2.6f)).coerceIn(0f, 1f)

                        val specPow = if (isPreview) fastSpecularPow(nDotH, specExp) else nDotH.pow(specExp)
                        val blinnSpec = specPow * oneMinusT * (0.4f + 0.6f * keyLight2D)
                        val bevelSpec = oneMinusT * oneMinusT * (keyLight2D * keyLight2D * 0.65f + rimBacklight2D * rimBacklight2D * 0.25f)
                        val crispRim = outerEdgeFactor * (0.35f + 0.65f * keyLight2D + 0.28f * rimBacklight2D)

                        val specFactor = (blinnSpec * 0.85f + bevelSpec * 0.75f + crispRim * 0.65f) * lightIntensity * shine * mixIntensity
                        val bevelShadow = oneMinusT * t * rimBacklight2D * lightIntensity * shine * 24f * mixIntensity

                        r += lightR * specFactor - bevelShadow
                        g += lightG * specFactor - bevelShadow
                        b += lightB * specFactor - bevelShadow
                    }

                    outPx[idx] = (mA shl 24) or ColorAdjustEffectsPack.packRgb(
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                }
            }
            out.setPixels(outPx, 0, w, 0, 0, w, h)
        }
        return out
    }

    /**
     * 60 FPS Zero-Lag Fluted / Reeded Glass Renderer from a Cached Static Proxy Artboard Backdrop.
     * Samples `rawBackdropPx` and `preBlurredBackdropPx` at the shape's current `(layerLeft, layerTop)`
     * UV offset on the artboard—eliminating full-artboard backdrop re-renders during drag & resize!
     */
    fun renderReededGlassFromCachedBackdrop(
        preBlurredBackdropPx: IntArray,
        rawBackdropPx: IntArray,
        backdropW: Int,
        backdropH: Int,
        maskPx: IntArray,
        layerLeft: Float,
        layerTop: Float,
        layerWidth: Float,
        layerHeight: Float,
        artboardWidth: Float,
        artboardHeight: Float,
        targetW: Int,
        targetH: Int,
        baseColorArgb: Long,
        fx: FxEffectInstance,
        isPreview: Boolean,
        layerFillOpacity: Float = 1f
    ): Bitmap {
        val w = targetW.coerceAtLeast(1)
        val h = targetH.coerceAtLeast(1)
        val totalPx = w * h

        val density = fx.getParam("line_density", 28f).coerceIn(5f, 100f)
        val refraction = fx.getParam("refraction_strength", 22f) * (if (isPreview) 0.5f else 1f) * fx.intensity.coerceIn(0f, 1f)
        val blurMix = (fx.getParam("blur_mix", 20f) / 100f).coerceIn(0f, 1f)
        val orientation = fx.getIntParam("orientation", 0)

        val baseCol = baseColorArgb.toInt()
        val baseR = (baseCol shr 16) and 0xFF
        val baseG = (baseCol shr 8) and 0xFF
        val baseB = baseCol and 0xFF
        val fillPct = (fx.getParam("fill_opacity", 0f) / 100f).coerceIn(0f, 1f)
        val tintAlpha = (fillPct * layerFillOpacity.coerceIn(0f, 1f)).coerceIn(0f, 1f)

        val abW = artboardWidth.coerceAtLeast(1f)
        val abH = artboardHeight.coerceAtLeast(1f)
        val lW = layerWidth.coerceAtLeast(1f)
        val lH = layerHeight.coerceAtLeast(1f)
        val localToBackdropScaleX = (lW / w.toFloat()) * (backdropW.toFloat() / abW)
        val localToBackdropScaleY = (lH / h.toFloat()) * (backdropH.toFloat() / abH)
        val baseBackdropOffsetX = (layerLeft / abW) * backdropW.toFloat()
        val baseBackdropOffsetY = (layerTop / abH) * backdropH.toFloat()

        val freqX = density * 2.0 * PI / w.toDouble()
        val freqY = density * 2.0 * PI / h.toDouble()
        val maxBx = backdropW - 1
        val maxBy = backdropH - 1

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        synchronized(glassOutBufferLock) {
            val outPx = acquireReusableGlassOutBuffer(totalPx)
            for (y in 0 until h) {
                val row = y * w
                val bgBaseY = baseBackdropOffsetY + y * localToBackdropScaleY
                for (x in 0 until w) {
                    val idx = row + x
                    val mA = (maskPx[idx] ushr 24) and 0xFF
                    if (mA == 0) continue

                    val bgBaseX = baseBackdropOffsetX + x * localToBackdropScaleX
                    val phase = when (orientation) {
                        1 -> y * freqY
                        2 -> (x * freqX + y * freqY) * 0.7071
                        else -> x * freqX
                    }
                    val normal = sin(phase).toFloat()
                    val dispX = if (orientation == 1) 0f else normal * refraction * localToBackdropScaleX
                    val dispY = if (orientation == 1) normal * refraction * localToBackdropScaleY else 0f

                    val bxR = (bgBaseX + dispX * 1.15f).toInt().coerceIn(0, maxBx)
                    val byR = (bgBaseY + dispY * 1.15f).toInt().coerceIn(0, maxBy)
                    val bxG = (bgBaseX + dispX).toInt().coerceIn(0, maxBx)
                    val byG = (bgBaseY + dispY).toInt().coerceIn(0, maxBy)
                    val bxB = (bgBaseX + dispX * 0.85f).toInt().coerceIn(0, maxBx)
                    val byB = (bgBaseY + dispY * 0.85f).toInt().coerceIn(0, maxBy)

                    val rawR = (rawBackdropPx[byR * backdropW + bxR] shr 16) and 0xFF
                    val rawG = (rawBackdropPx[byG * backdropW + bxG] shr 8) and 0xFF
                    val rawB = rawBackdropPx[byB * backdropW + bxB] and 0xFF

                    val blurSample = preBlurredBackdropPx[byG * backdropW + bxG]
                    var r = rawR * (1f - blurMix) + ((blurSample shr 16) and 0xFF) * blurMix
                    var g = rawG * (1f - blurMix) + ((blurSample shr 8) and 0xFF) * blurMix
                    var b = rawB * (1f - blurMix) + (blurSample and 0xFF) * blurMix

                    if (tintAlpha > 0.001f) {
                        r += (baseR - r) * tintAlpha
                        g += (baseG - g) * tintAlpha
                        b += (baseB - b) * tintAlpha
                    }

                    // Cylindrical flute ridge highlight + valley shadow (branchless multiply in preview)
                    val c = max(0f, cos(phase - 0.65).toFloat())
                    val c2 = c * c
                    val spec = (c2 * c2 * c) * 68f
                    val negN = max(0f, -normal)
                    val shadow = (negN * negN * sqrt(negN)) * 32f
                    r = (r + spec - shadow).coerceIn(0f, 255f)
                    g = (g + spec - shadow).coerceIn(0f, 255f)
                    b = (b + spec * 1.06f - shadow).coerceIn(0f, 255f)

                    if (isPerimeterRimPixel(maskPx, w, h, x, y)) {
                        val dirWeight = directionalRimWeight(x, y, w, h)
                        val boost = 85f * dirWeight
                        r = (r + boost).coerceIn(0f, 255f)
                        g = (g + boost).coerceIn(0f, 255f)
                        b = (b + boost).coerceIn(0f, 255f)
                    }

                    outPx[idx] = (mA shl 24) or ColorAdjustEffectsPack.packRgb(
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                }
            }
            out.setPixels(outPx, 0, w, 0, 0, w, h)
        }
        return out
    }

    /**
     * True Backdrop-Sampling Liquid Glass & Reeded Glass Processor:
     * Samples the captured background layers (`backdropBmp`), applies Dual-Kawase frost blur +
     * 3D SDF Lens Bevel / Fluted UV refraction to the background pixels, composites the glass tint,
     * masks to `shapeMaskBmp`, and adds directional specular rim highlights.
     */
    fun renderBackdropGlassEffect(
        backdropBmp: Bitmap,
        shapeMaskBmp: Bitmap,
        baseColorArgb: Long,
        fx: FxEffectInstance,
        isPreview: Boolean,
        layerFillOpacity: Float = 1f
    ): Bitmap {
        val w = backdropBmp.width.coerceAtLeast(1)
        val h = backdropBmp.height.coerceAtLeast(1)
        val bgPx = IntArray(w * h)
        val maskPx = IntArray(w * h)
        backdropBmp.getPixels(bgPx, 0, w, 0, 0, w, h)
        shapeMaskBmp.getPixels(maskPx, 0, w, 0, 0, w, h)
        val blurPasses = com.zenith.studio.domain.rendering.DevicePerformanceProfile.activeBlurPasses(
            isInteracting = isPreview
        )

        return if (fx.typeId == "reeded_glass") {
            val blurMix = (fx.getParam("blur_mix", 20f) / 100f).coerceIn(0f, 1f)
            val frostRadius = (blurMix * (if (isPreview) 5f else 10f)).roundToInt().coerceIn(0, 12)
            val blurredBg = if (frostRadius > 0 && blurMix > 0.02f) {
                dualKawaseBlurPixels(bgPx, w, h, frostRadius, passes = blurPasses)
            } else {
                bgPx
            }
            renderReededGlassFromCachedBackdrop(
                preBlurredBackdropPx = blurredBg,
                rawBackdropPx = bgPx,
                backdropW = w,
                backdropH = h,
                maskPx = maskPx,
                layerLeft = 0f,
                layerTop = 0f,
                layerWidth = w.toFloat(),
                layerHeight = h.toFloat(),
                artboardWidth = w.toFloat(),
                artboardHeight = h.toFloat(),
                targetW = w,
                targetH = h,
                baseColorArgb = baseColorArgb,
                fx = fx,
                isPreview = isPreview,
                layerFillOpacity = layerFillOpacity
            )
        } else {
            val scale = if (isPreview) 0.5f else 1f
            val blurR = (fx.getParam("frost_blur", 0f) * scale).roundToInt().coerceIn(0, 28)
            val frostedBg = if (blurR > 0) {
                dualKawaseBlurPixels(bgPx, w, h, blurR, passes = blurPasses)
            } else {
                bgPx
            }
            val sdfField = computeSdfBevelField(maskPx, w, h)
            renderLiquidGlassFromCachedBackdrop(
                preBlurredBackdropPx = frostedBg,
                rawBackdropPx = bgPx,
                backdropW = w,
                backdropH = h,
                maskPx = maskPx,
                sdfField = sdfField,
                layerLeft = 0f,
                layerTop = 0f,
                layerWidth = w.toFloat(),
                layerHeight = h.toFloat(),
                artboardWidth = w.toFloat(),
                artboardHeight = h.toFloat(),
                targetW = w,
                targetH = h,
                baseColorArgb = baseColorArgb,
                fx = fx,
                isPreview = isPreview,
                layerFillOpacity = layerFillOpacity
            )
        }
    }

    fun dualKawaseBlurPixels(
        srcPx: IntArray,
        w: Int,
        h: Int,
        radius: Int,
        passes: Int = com.zenith.studio.domain.rendering.DevicePerformanceProfile.LIVE_DRAG_BLUR_PASSES
    ): IntArray {
        if (radius <= 0) return srcPx.copyOf()
        val r = radius.coerceIn(1, 30)
        val totalPx = w * h
        val cur = srcPx.copyOf()
        val clampedPasses = passes.coerceIn(1, 4)

        synchronized(glassOutBufferLock) {
            if (reusableBlurTempPx.size < totalPx) {
                reusableBlurTempPx = IntArray(totalPx)
            }
            val temp = reusableBlurTempPx
            for (p in 0 until clampedPasses) {
                val rad = max(1, (r * (p + 1)) / (clampedPasses + 1))
                val step = max(1, rad / 3)
                // Horizontal pass
                for (y in 0 until h) {
                    val row = y * w
                    for (x in 0 until w) {
                        var sr = 0; var sg = 0; var sb = 0; var cnt = 0
                        var kx = -rad
                        while (kx <= rad) {
                            val px = cur[row + (x + kx).coerceIn(0, w - 1)]
                            sr += (px shr 16) and 0xFF
                            sg += (px shr 8) and 0xFF
                            sb += px and 0xFF
                            cnt++
                            kx += step
                        }
                        temp[row + x] = (0xFF shl 24) or ((sr / cnt) shl 16) or ((sg / cnt) shl 8) or (sb / cnt)
                    }
                }
                // Vertical pass
                for (y in 0 until h) {
                    val row = y * w
                    for (x in 0 until w) {
                        var sr = 0; var sg = 0; var sb = 0; var cnt = 0
                        var ky = -rad
                        while (ky <= rad) {
                            val px = temp[(y + ky).coerceIn(0, h - 1) * w + x]
                            sr += (px shr 16) and 0xFF
                            sg += (px shr 8) and 0xFF
                            sb += px and 0xFF
                            cnt++
                            ky += step
                        }
                        cur[row + x] = (0xFF shl 24) or ((sr / cnt) shl 16) or ((sg / cnt) shl 8) or (sb / cnt)
                    }
                }
            }
        }
        return cur
    }

    private fun isPerimeterRimPixel(maskPx: IntArray, w: Int, h: Int, x: Int, y: Int): Boolean {
        if (x <= 1 || x >= w - 2 || y <= 1 || y >= h - 2) return true
        val row = y * w
        val aL = (maskPx[row + (x - 2)] ushr 24) and 0xFF
        val aR = (maskPx[row + (x + 2)] ushr 24) and 0xFF
        val aU = (maskPx[(y - 2) * w + x] ushr 24) and 0xFF
        val aD = (maskPx[(y + 2) * w + x] ushr 24) and 0xFF
        return aL < 120 || aR < 120 || aU < 120 || aD < 120
    }

    private fun directionalRimWeight(x: Int, y: Int, w: Int, h: Int, lightDirectionDeg: Float = 135f): Float {
        val nx = (x.toFloat() / w.coerceAtLeast(1).toFloat()) - 0.5f
        val ny = (y.toFloat() / h.coerceAtLeast(1).toFloat()) - 0.5f
        val rad = Math.toRadians(lightDirectionDeg.toDouble())
        val lx = cos(rad).toFloat()
        val ly = -sin(rad).toFloat()
        val dirDot = (nx * lx + ny * ly) * 1.2f + 0.65f
        return dirDot.coerceIn(0.25f, 1.0f)
    }

    /**
     * Authentic Fluted / Reeded Glass 1D Sinusoidal Horizontal Refraction + Chromatic Dispersion + Specular Ridges.
     */
    private fun applyReededGlassFlutedShader(
        src: Bitmap,
        lineDensity: Float,
        refractionStrength: Float,
        blurMix: Float,
        orientation: Int
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val freqX = lineDensity * 2.0 * PI / w.toDouble()
        val freqY = lineDensity * 2.0 * PI / h.toDouble()
        val frostRadius = (blurMix * 5f).roundToInt().coerceIn(0, 5)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val basePx = inPx[row + x]
                val baseA = (basePx ushr 24) and 0xFF
                if (baseA == 0) continue

                val phase = when (orientation) {
                    1 -> y * freqY
                    2 -> (x * freqX + y * freqY) * 0.7071
                    else -> x * freqX
                }
                val normal = sin(phase).toFloat()
                val disp = normal * refractionStrength

                val sxR: Int; val syR: Int
                val sxG: Int; val syG: Int
                val sxB: Int; val syB: Int
                if (orientation == 1) {
                    sxR = x; syR = (y + disp * 1.15f).roundToInt().coerceIn(0, h - 1)
                    sxG = x; syG = (y + disp).roundToInt().coerceIn(0, h - 1)
                    sxB = x; syB = (y + disp * 0.85f).roundToInt().coerceIn(0, h - 1)
                } else {
                    sxR = (x + disp * 1.15f).roundToInt().coerceIn(0, w - 1); syR = y
                    sxG = (x + disp).roundToInt().coerceIn(0, w - 1); syG = y
                    sxB = (x + disp * 0.85f).roundToInt().coerceIn(0, w - 1); syB = y
                }

                var r = (inPx[syR * w + sxR] shr 16) and 0xFF
                var g = (inPx[syG * w + sxG] shr 8) and 0xFF
                var b = inPx[syB * w + sxB] and 0xFF

                if (frostRadius > 0) {
                    val fPx = inPx[syG * w + (sxG + frostRadius).coerceAtMost(w - 1)]
                    val fPx2 = inPx[syG * w + (sxG - frostRadius).coerceAtLeast(0)]
                    r = ((r * (1f - blurMix * 0.5f)) + ((((fPx shr 16) and 0xFF) + ((fPx2 shr 16) and 0xFF)) * 0.5f * blurMix * 0.5f)).roundToInt()
                    g = ((g * (1f - blurMix * 0.5f)) + ((((fPx shr 8) and 0xFF) + ((fPx2 shr 8) and 0xFF)) * 0.5f * blurMix * 0.5f)).roundToInt()
                    b = ((b * (1f - blurMix * 0.5f)) + (((fPx and 0xFF) + (fPx2 and 0xFF)) * 0.5f * blurMix * 0.5f)).roundToInt()
                }

                // Cylindrical specular highlight & flute valley shading
                val spec = max(0f, cos(phase - 0.65).toFloat()).pow(5f) * 78f
                val shadow = max(0f, -normal).pow(2.5f) * 38f
                val outR = (r + spec - shadow).roundToInt().coerceIn(0, 255)
                val outG = (g + spec - shadow).roundToInt().coerceIn(0, 255)
                val outB = (b + spec * 1.06f - shadow).roundToInt().coerceIn(0, 255)
                outPx[row + x] = (baseA shl 24) or ColorAdjustEffectsPack.packRgb(outR, outG, outB)
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyLiquidGlassStandaloneShader(
        src: Bitmap,
        fx: FxEffectInstance,
        isPreview: Boolean
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val scale = if (isPreview) 0.5f else 1f
        val blurRadius = (fx.getParam("frost_blur", 16f) * scale).roundToInt().coerceIn(0, 28)
        val frostedPx = if (blurRadius > 0) dualKawaseBlurPixels(inPx, w, h, blurRadius) else inPx
        val sdfField = computeSdfBevelField(inPx, w, h)

        return renderLiquidGlassFromCachedBackdrop(
            preBlurredBackdropPx = frostedPx,
            rawBackdropPx = inPx,
            backdropW = w,
            backdropH = h,
            maskPx = inPx,
            sdfField = sdfField,
            layerLeft = 0f,
            layerTop = 0f,
            layerWidth = w.toFloat(),
            layerHeight = h.toFloat(),
            artboardWidth = w.toFloat(),
            artboardHeight = h.toFloat(),
            targetW = w,
            targetH = h,
            baseColorArgb = fx.getColorArgb(),
            fx = fx,
            isPreview = isPreview
        )
    }

    private fun applyBevelEmbossBlinnPhong(
        src: Bitmap,
        depth: Float,
        sizeLogicalPx: Float,
        pixelScale: Float,
        angleDeg: Float,
        altitudeDeg: Float,
        specColor: Int,
        specOpacity: Float
    ): Bitmap {
        return com.zenith.studio.effects.styles.SmoothBevelEngine.renderSmoothBevelBitmap(
            src = src,
            depth = depth,
            sizeLogicalPx = sizeLogicalPx,
            pixelScale = pixelScale,
            angleDeg = angleDeg,
            altitudeDeg = altitudeDeg,
            highlightColorArgb = specColor,
            highlightOpacity = specOpacity,
            shadowOpacity = (specOpacity * 0.78f).coerceIn(0f, 0.72f),
            shininess = 14f
        )
    }

    private fun applySatinContourShader(
        src: Bitmap,
        satinColor: Int,
        opacity: Float,
        distance: Float,
        size: Float,
        angleRad: Double,
        contourMode: Int
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val sR = (satinColor shr 16) and 0xFF
        val sG = (satinColor shr 8) and 0xFF
        val sB = satinColor and 0xFF
        val dx = (cos(angleRad) * distance).toFloat()
        val dy = (sin(angleRad) * distance).toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val rx = (w * 0.5f).coerceAtLeast(1f)
        val ry = (h * 0.5f).coerceAtLeast(1f)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val px = inPx[row + x]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue

                val u1 = (x + dx - cx) / rx
                val v1 = (y + dy - cy) / ry
                val u2 = (x - dx - cx) / rx
                val v2 = (y - dy - cy) / ry
                val d1 = hypot(u1, v1)
                val d2 = hypot(u2, v2)
                val rawWave = abs(d1 - d2) * (40f / size.coerceAtLeast(4f))
                val contourVal = when (contourMode) {
                    0 -> exp(-rawWave * rawWave * 2f)
                    2 -> abs(sin(rawWave * PI.toFloat() * 2f))
                    else -> 1f - exp(-rawWave * rawWave * 2.2f)
                }
                val mix = (contourVal * opacity).coerceIn(0f, 1f)
                val r = ((px shr 16) and 0xFF)
                val g = ((px shr 8) and 0xFF)
                val b = px and 0xFF
                outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                    (r + (sR - r) * mix).roundToInt().coerceIn(0, 255),
                    (g + (sG - g) * mix).roundToInt().coerceIn(0, 255),
                    (b + (sB - b) * mix).roundToInt().coerceIn(0, 255)
                )
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun renderBitmapDropShadowOrOuterGlow(
        src: Bitmap,
        shadowColor: Int,
        opacity: Float,
        dx: Int,
        dy: Int,
        blurRadius: Int
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val sR = (shadowColor shr 16) and 0xFF
        val sG = (shadowColor shr 8) and 0xFF
        val sB = shadowColor and 0xFF
        val step = max(1, blurRadius / 3)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val orig = inPx[row + x]
                val origA = (orig ushr 24) and 0xFF

                var alphaSum = 0
                var samples = 0
                for (ky in -blurRadius..blurRadius step step) {
                    val sy = (y - dy + ky).coerceIn(0, h - 1) * w
                    for (kx in -blurRadius..blurRadius step step) {
                        val sx = (x - dx + kx).coerceIn(0, w - 1)
                        alphaSum += (inPx[sy + sx] ushr 24) and 0xFF
                        samples++
                    }
                }
                val shadowA = ((alphaSum / samples.coerceAtLeast(1)) * opacity).roundToInt().coerceIn(0, 255)
                if (origA >= 250) {
                    outPx[row + x] = orig
                } else if (origA == 0) {
                    outPx[row + x] = (shadowA shl 24) or ColorAdjustEffectsPack.packRgb(sR, sG, sB)
                } else {
                    val fgAlpha = origA / 255f
                    val bgAlpha = (shadowA / 255f) * (1f - fgAlpha)
                    val outA = (fgAlpha + bgAlpha).coerceIn(0f, 1f)
                    val r = (((orig shr 16) and 0xFF) * fgAlpha + sR * bgAlpha) / outA.coerceAtLeast(0.001f)
                    val g = (((orig shr 8) and 0xFF) * fgAlpha + sG * bgAlpha) / outA.coerceAtLeast(0.001f)
                    val b = ((orig and 0xFF) * fgAlpha + sB * bgAlpha) / outA.coerceAtLeast(0.001f)
                    outPx[row + x] = ((outA * 255f).roundToInt() shl 24) or ColorAdjustEffectsPack.packRgb(r.roundToInt(), g.roundToInt(), b.roundToInt())
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    const val AGSL_INNER_GLOW_SHADER = """
        uniform shader image;
        uniform shader blurredInvertedAlphaMask;
        uniform float u_Radius;
        uniform float u_Hardness;
        uniform vec3 u_GlowColor;
        uniform float u_EffectMix;

        half4 main(float2 fragCoord) {
            vec4 base = image.eval(fragCoord);
            if (base.a <= 0.001) return vec4(0.0);

            // Alight Motion Inner Glow Hardness & Alpha Ramp on Blurred Inverted-Alpha Mask (1.0 - src.a)
            float inwardAlpha = clamp(blurredInvertedAlphaMask.eval(fragCoord).a, 0.0, 1.0);
            float ramp = clamp(inwardAlpha * (1.0 + u_Hardness * 4.0), 0.0, 1.0);
            float glowMask = mix(
                pow(inwardAlpha, max(0.1, 1.0 - u_Hardness * 0.8)),
                smoothstep(0.5 - (1.0 - u_Hardness) * 0.5, 0.5, ramp),
                u_Hardness
            );
            vec3 finalRgb = mix(base.rgb / base.a, u_GlowColor, glowMask * u_EffectMix);
            return vec4(finalRgb * base.a, base.a);
        }
    """

    /**
     * Separable 3-pass sliding-window Gaussian blur (`O(1)` per pixel regardless of radius) on an
     * inverted alpha channel (`255 - src.a`), treating out-of-bounds pixels outside the bitmap border
     * as `255` (transparent outside).
     */
    private fun blurInvertedAlphaMaskInward(
        invAlpha: IntArray,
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
            // Horizontal pass: invAlpha -> temp (out-of-bounds = 255)
            for (y in 0 until h) {
                val rowOffset = y * w
                var sum = 0
                for (k in -r..r) {
                    sum += if (k < 0 || k >= w) 255 else invAlpha[rowOffset + k]
                }
                for (x in 0 until w) {
                    temp[rowOffset + x] = (sum + r) / windowSize
                    val outIdx = x - r
                    val inIdx = x + r + 1
                    val outVal = if (outIdx < 0 || outIdx >= w) 255 else invAlpha[rowOffset + outIdx]
                    val inVal = if (inIdx < 0 || inIdx >= w) 255 else invAlpha[rowOffset + inIdx]
                    sum += inVal - outVal
                }
            }

            // Vertical pass: temp -> invAlpha (out-of-bounds = 255)
            for (x in 0 until w) {
                var sum = 0
                for (k in -r..r) {
                    sum += if (k < 0 || k >= h) 255 else temp[k * w + x]
                }
                for (y in 0 until h) {
                    invAlpha[y * w + x] = (sum + r) / windowSize
                    val outIdx = y - r
                    val inIdx = y + r + 1
                    val outVal = if (outIdx < 0 || outIdx >= h) 255 else temp[outIdx * w + x]
                    val inVal = if (inIdx < 0 || inIdx >= h) 255 else temp[inIdx * w + x]
                    sum += inVal - outVal
                }
            }
        }
    }

    private val activeSilhouetteMaskThreadLocal = ThreadLocal<IntArray?>()
    private val activeBitmapScaleThreadLocal = ThreadLocal<Float?>()

    /**
     * Binds the 100% opaque geometric silhouette pixel mask (`[0..255]` alpha per pixel) of a shape/text
     * layer during effect evaluation so `Inner Glow`, `Inner Shadow`, and `Stroke` compute their perimeter
     * distance fields strictly from the outer contour of the shape/glyph (never bleeding across translucent
     * interior gradient stops), while still fading their output alpha by the gradient's interpolated alpha.
     */
    fun <T> withSilhouetteMask(maskPx: IntArray?, bitmapScale: Float? = null, block: () -> T): T {
        val prev = activeSilhouetteMaskThreadLocal.get()
        val prevScale = activeBitmapScaleThreadLocal.get()
        activeSilhouetteMaskThreadLocal.set(maskPx)
        if (bitmapScale != null) {
            activeBitmapScaleThreadLocal.set(bitmapScale)
        }
        return try {
            block()
        } finally {
            activeSilhouetteMaskThreadLocal.set(prev)
            activeBitmapScaleThreadLocal.set(prevScale)
        }
    }

    /**
     * Alight Motion-Style `Inner Glow`:
     * 1. Extracts the layer's inverted alpha mask (`1.0 - silhouette.a`, so outside/cutout pixels are `1.0` and inside pixels are `0.0`).
     * 2. Blurs that inverted mask inward using a 3-pass separable sliding-window Gaussian blur + Chamfer distance field (`0..1000 px`).
     * 3. Applies the Alight Motion `Hardness (0.00..1.00)` curve (`ramp` + `mix(pow, smoothstep, hardness)`).
     * 4. Clips strictly to the interior of the layer (`* baseColor.a`) and blends using [blendMode] (default `Screen`),
     *    fading smoothly to `0%` on the transparent side of a gradient without bleeding into the shape's middle.
     */
    fun renderAlightMotionInnerGlow(
        src: Bitmap,
        glowColor: Int,
        opacity: Float,
        radiusPx: Float,
        hardness: Float,
        centerMode: Boolean = false,
        blendMode: com.zenith.studio.data.models.LayerBlendMode = com.zenith.studio.data.models.LayerBlendMode.SCREEN
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val size = w * h
        val inPx = IntArray(size)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        if (radiusPx <= 0.25f || opacity <= 0.001f) {
            val copy = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
            copy.setPixels(inPx, 0, w, 0, 0, w, h)
            return copy
        }

        val outPx = IntArray(size)
        val gR = (glowColor shr 16) and 0xFF
        val gG = (glowColor shr 8) and 0xFF
        val gB = glowColor and 0xFF
        val hard = hardness.coerceIn(0f, 1f)

        // Use the 100% opaque geometric silhouette mask when bound (for translucent gradient layers)
        // so the Inner Glow edge forms strictly along the outer contour and never bleeds into the middle!
        val silhouettePx = activeSilhouetteMaskThreadLocal.get()?.takeIf { it.size == size } ?: inPx

        // 1. Extract inverted alpha mask (1.0 - silhouette.a -> 255 - a)
        val invAlpha = IntArray(size)
        for (i in 0 until size) {
            invAlpha[i] = 255 - ((silhouettePx[i] ushr 24) and 0xFF)
        }

        // 2. Blur inverted alpha mask inward via 3-pass separable Gaussian blur + SDF distance field for radii up to 1000px
        val blurR = (radiusPx * 0.55f).roundToInt().coerceIn(1, 256)
        blurInvertedAlphaMaskInward(invAlpha, w, h, blurR)

        val sdf = computeSdfBevelField(silhouettePx, w, h)
        val distArr = sdf.distPx
        var maxInsideDist = 1f
        for (i in distArr.indices) {
            if (distArr[i] > maxInsideDist) maxInsideDist = distArr[i]
        }

        val powExp = (1f - hard * 0.8f).coerceAtLeast(0.1f)
        val edge0 = (0.5f - (1f - hard) * 0.5f).coerceIn(0f, 0.4999f)
        val invSmoothSpan = 1f / (0.5f - edge0).coerceAtLeast(0.0001f)

        for (i in 0 until size) {
            val px = inPx[i]
            val a = (px ushr 24) and 0xFF
            val silA = (silhouettePx[i] ushr 24) and 0xFF
            if (a == 0 || silA == 0) continue

            val blurredInward = (invAlpha[i] / 255f).coerceIn(0f, 1f)
            val sdfInward = (1f - (distArr[i] / radiusPx.coerceAtLeast(1f)).coerceIn(0f, 1f))
            // Blend blurred inverted-alpha diffusion with continuous SDF falloff so both sub-pixel cutouts
            // and 1000px ultra-wide glows are silky-smooth with zero ringing
            val sdfWeight = ((radiusPx - 36f) / 160f).coerceIn(0.25f, 0.75f)
            val rawInward = (blurredInward * (1f - sdfWeight) + sdfInward * sdfWeight).coerceIn(0f, 1f)
            val inwardAlpha = if (centerMode) {
                (1f - rawInward).coerceIn(0f, 1f)
            } else {
                rawInward
            }

            // 3. Alight Motion Inner Glow Hardness & Alpha Ramp
            val ramp = (inwardAlpha * (1f + hard * 4f)).coerceIn(0f, 1f)
            val powVal = ramp.pow(powExp)
            val tSmooth = ((ramp - edge0) * invSmoothSpan).coerceIn(0f, 1f)
            val smoothVal = tSmooth * tSmooth * (3f - 2f * tSmooth)
            val glowMask = (powVal * (1f - hard) + smoothVal * hard).coerceIn(0f, 1f)

            val mix = (glowMask * opacity).coerceIn(0f, 1f)
            val baseR = (px shr 16) and 0xFF
            val baseG = (px shr 8) and 0xFF
            val baseB = px and 0xFF

            val blendedR = blendSingleChannel(baseR, gR, blendMode)
            val blendedG = blendSingleChannel(baseG, gG, blendMode)
            val blendedB = blendSingleChannel(baseB, gB, blendMode)

            outPx[i] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                (baseR + (blendedR - baseR) * mix).roundToInt().coerceIn(0, 255),
                (baseG + (blendedG - baseG) * mix).roundToInt().coerceIn(0, 255),
                (baseB + (blendedB - baseB) * mix).roundToInt().coerceIn(0, 255)
            )
        }

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    internal fun blendSingleChannel(dst: Int, src: Int, mode: com.zenith.studio.data.models.LayerBlendMode): Int {
        return when (mode) {
            com.zenith.studio.data.models.LayerBlendMode.NORMAL -> src
            com.zenith.studio.data.models.LayerBlendMode.MULTIPLY -> (dst * src) / 255
            com.zenith.studio.data.models.LayerBlendMode.SCREEN -> 255 - ((255 - dst) * (255 - src)) / 255
            com.zenith.studio.data.models.LayerBlendMode.ADD -> (dst + src).coerceAtMost(255)
            com.zenith.studio.data.models.LayerBlendMode.DARKEN -> min(dst, src)
            com.zenith.studio.data.models.LayerBlendMode.LIGHTEN -> max(dst, src)
            com.zenith.studio.data.models.LayerBlendMode.OVERLAY ->
                if (dst < 128) (2 * dst * src) / 255 else 255 - (2 * (255 - dst) * (255 - src)) / 255
            com.zenith.studio.data.models.LayerBlendMode.HARD_LIGHT ->
                if (src < 128) (2 * dst * src) / 255 else 255 - (2 * (255 - dst) * (255 - src)) / 255
            com.zenith.studio.data.models.LayerBlendMode.SOFT_LIGHT -> {
                val d = dst / 255f
                val s = src / 255f
                val res = if (s <= 0.5f) {
                    d - (1f - 2f * s) * d * (1f - d)
                } else {
                    val g = if (d <= 0.25f) ((16f * d - 12f) * d + 4f) * d else sqrt(d)
                    d + (2f * s - 1f) * (g - d)
                }
                (res * 255f).roundToInt().coerceIn(0, 255)
            }
            com.zenith.studio.data.models.LayerBlendMode.COLOR_DODGE ->
                if (src >= 255) 255 else min(255, (dst * 255) / (255 - src).coerceAtLeast(1))
            com.zenith.studio.data.models.LayerBlendMode.COLOR_BURN ->
                if (src <= 0) 0 else 255 - min(255, ((255 - dst) * 255) / src.coerceAtLeast(1))
            com.zenith.studio.data.models.LayerBlendMode.DIFFERENCE -> abs(dst - src)
            com.zenith.studio.data.models.LayerBlendMode.EXCLUSION -> (dst + src - (2 * dst * src) / 255).coerceIn(0, 255)
            else -> src
        }
    }

    fun renderInnerEdgeShadowOrGlow(
        src: Bitmap,
        glowColor: Int,
        opacity: Float,
        dx: Int,
        dy: Int,
        radius: Int,
        centerMode: Boolean,
        chokePct: Float = 20f
    ): Bitmap {
        if (dx == 0 && dy == 0) {
            return renderAlightMotionInnerGlow(
                src = src,
                glowColor = glowColor,
                opacity = opacity,
                radiusPx = radius.toFloat(),
                hardness = (chokePct / 100f).coerceIn(0f, 1f),
                centerMode = centerMode,
                blendMode = com.zenith.studio.data.models.LayerBlendMode.NORMAL
            )
        }
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val size = w * h
        val inPx = IntArray(size)
        val outPx = IntArray(size)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val silhouettePx = activeSilhouetteMaskThreadLocal.get()?.takeIf { it.size == size } ?: inPx

        val gR = (glowColor shr 16) and 0xFF
        val gG = (glowColor shr 8) and 0xFF
        val gB = glowColor and 0xFF
        val radF = radius.coerceAtLeast(1).toFloat()
        val chokeExp = (2.0f - (chokePct.coerceIn(0f, 100f) / 100f) * 1.65f).coerceIn(0.25f, 3.0f)

        // Shifted inverted-alpha blur + SDF for directional Inner Shadow
        val shiftedInvAlpha = IntArray(size)
        for (y in 0 until h) {
            val row = y * w
            val sy = y - dy
            for (x in 0 until w) {
                val sx = x - dx
                val srcA = if (sx in 0 until w && sy in 0 until h) {
                    (silhouettePx[sy * w + sx] ushr 24) and 0xFF
                } else {
                    0
                }
                shiftedInvAlpha[row + x] = 255 - srcA
            }
        }
        val blurR = (radF * 0.55f).roundToInt().coerceIn(1, 256)
        blurInvertedAlphaMaskInward(shiftedInvAlpha, w, h, blurR)

        val sdf = computeSdfBevelField(silhouettePx, w, h)
        val distArr = sdf.distPx

        for (y in 0 until h) {
            val row = y * w
            val sy = y - dy
            for (x in 0 until w) {
                val idx = row + x
                val px = inPx[idx]
                val a = (px ushr 24) and 0xFF
                val silA = (silhouettePx[idx] ushr 24) and 0xFF
                if (a == 0 || silA == 0) continue

                val sx = x - dx
                val sdfDist = if (sx in 0 until w && sy in 0 until h) distArr[sy * w + sx] else 0f
                val sdfFactor = (1f - (sdfDist / radF).coerceIn(0f, 1f))
                val blurFactor = (shiftedInvAlpha[idx] / 255f).coerceIn(0f, 1f)
                val rawFactor = (blurFactor * 0.55f + sdfFactor * 0.45f).coerceIn(0f, 1f)
                val glowFactor = rawFactor.pow(chokeExp).coerceIn(0f, 1f)

                val mix = (glowFactor * opacity).coerceIn(0f, 1f)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                outPx[idx] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                    (r + (gR - r) * mix).roundToInt().coerceIn(0, 255),
                    (g + (gG - g) * mix).roundToInt().coerceIn(0, 255),
                    (b + (gB - b) * mix).roundToInt().coerceIn(0, 255)
                )
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    fun renderAlphaContourStroke(
        src: Bitmap,
        strokeColor: Int,
        opacity: Float,
        widthPx: Float,
        position: Int = 0
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val size = w * h
        val inPx = IntArray(size)
        val outPx = IntArray(size)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val maskPx = activeSilhouetteMaskThreadLocal.get()?.takeIf { it.size == size }
        val silAlpha = IntArray(size)
        for (i in 0 until size) {
            val a = (inPx[i] ushr 24) and 0xFF
            val mA = if (maskPx != null) (maskPx[i] ushr 24) and 0xFF else 0
            silAlpha[i] = max(a, mA)
        }

        val sR = (strokeColor shr 16) and 0xFF
        val sG = (strokeColor shr 8) and 0xFF
        val sB = strokeColor and 0xFF
        val effOpacity = opacity.coerceIn(0f, 1f)
        val effWidth = widthPx.coerceAtLeast(1f)
        val posMode = position.coerceIn(0, 2)
        val inf = 1e6f
        val diag = 1.4142135f
        val alphaThreshold = 16

        // 1. Inward Chamfer 3-4 distance field (distance from each inside pixel to nearest outside pixel)
        val needInward = posMode == 0 || posMode == 1 || posMode == 2
        val inwardDist = if (needInward) {
            val d = FloatArray(size)
            for (y in 0 until h) {
                val row = y * w
                val isBorderY = y == 0 || y == h - 1
                for (x in 0 until w) {
                    val idx = row + x
                    if (silAlpha[idx] < alphaThreshold) {
                        d[idx] = 0f
                    } else if (isBorderY || x == 0 || x == w - 1) {
                        d[idx] = 1f
                    } else {
                        d[idx] = inf
                    }
                }
            }
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    var cur = d[idx]
                    if (cur <= 0f) continue
                    if (x > 0) cur = min(cur, d[idx - 1] + 1f)
                    if (y > 0) {
                        val upRow = (y - 1) * w
                        cur = min(cur, d[upRow + x] + 1f)
                        if (x > 0) cur = min(cur, d[upRow + x - 1] + diag)
                        if (x < w - 1) cur = min(cur, d[upRow + x + 1] + diag)
                    }
                    d[idx] = cur
                }
            }
            for (y in h - 1 downTo 0) {
                val row = y * w
                for (x in w - 1 downTo 0) {
                    val idx = row + x
                    var cur = d[idx]
                    if (cur <= 0f) continue
                    if (x < w - 1) cur = min(cur, d[idx + 1] + 1f)
                    if (y < h - 1) {
                        val dnRow = (y + 1) * w
                        cur = min(cur, d[dnRow + x] + 1f)
                        if (x < w - 1) cur = min(cur, d[dnRow + x + 1] + diag)
                        if (x > 0) cur = min(cur, d[dnRow + x - 1] + diag)
                    }
                    d[idx] = cur
                }
            }
            d
        } else {
            null
        }

        // 2. Outward Chamfer 3-4 distance field (distance from each outside pixel to nearest inside pixel)
        val needOutward = posMode == 1 || posMode == 2
        val outwardDist = if (needOutward) {
            val d = FloatArray(size) { i -> if (silAlpha[i] >= alphaThreshold) 0f else inf }
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    var cur = d[idx]
                    if (cur <= 0f) continue
                    if (x > 0) cur = min(cur, d[idx - 1] + 1f)
                    if (y > 0) {
                        val upRow = (y - 1) * w
                        cur = min(cur, d[upRow + x] + 1f)
                        if (x > 0) cur = min(cur, d[upRow + x - 1] + diag)
                        if (x < w - 1) cur = min(cur, d[upRow + x + 1] + diag)
                    }
                    d[idx] = cur
                }
            }
            for (y in h - 1 downTo 0) {
                val row = y * w
                for (x in w - 1 downTo 0) {
                    val idx = row + x
                    var cur = d[idx]
                    if (cur <= 0f) continue
                    if (x < w - 1) cur = min(cur, d[idx + 1] + 1f)
                    if (y < h - 1) {
                        val dnRow = (y + 1) * w
                        cur = min(cur, d[dnRow + x] + 1f)
                        if (x < w - 1) cur = min(cur, d[dnRow + x + 1] + diag)
                        if (x > 0) cur = min(cur, d[dnRow + x - 1] + diag)
                    }
                    d[idx] = cur
                }
            }
            d
        } else {
            null
        }

        val inMax = when (posMode) {
            0 -> effWidth
            1 -> (effWidth * 0.5f).coerceAtLeast(0.5f)
            else -> 0f
        }
        val outMax = when (posMode) {
            2 -> effWidth
            1 -> (effWidth * 0.5f).coerceAtLeast(0.5f)
            else -> 0f
        }

        for (i in 0 until size) {
            val px = inPx[i]
            val a = (px ushr 24) and 0xFF
            val silA = silAlpha[i]

            if (posMode == 0) {
                // Inside contour stroke: strictly inside the unified [Shape + Shadow] silhouette
                if (a == 0 || silA < alphaThreshold) {
                    outPx[i] = px
                    continue
                }
                val dIn = inwardDist!![i]
                if (dIn <= inMax + 0.5f) {
                    val cov = (inMax + 0.5f - dIn).coerceIn(0f, 1f)
                    val mix = (effOpacity * cov).coerceIn(0f, 1f)
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    outPx[i] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                        (r + (sR - r) * mix).roundToInt().coerceIn(0, 255),
                        (g + (sG - g) * mix).roundToInt().coerceIn(0, 255),
                        (b + (sB - b) * mix).roundToInt().coerceIn(0, 255)
                    )
                } else {
                    outPx[i] = px
                }
            } else if (posMode == 2) {
                // Outside contour stroke: wraps around the outside of the unified [Shape + Shadow] silhouette
                if (silA >= alphaThreshold) {
                    val dIn = inwardDist!![i]
                    if (a < 255 && dIn <= 1.75f && effOpacity > 0.001f) {
                        // Composite anti-aliased boundary pixel over the outer stroke so there is zero gap
                        val srcAlpha = a / 255f
                        val dstAlpha = effOpacity
                        val outAlpha = (srcAlpha + dstAlpha * (1f - srcAlpha)).coerceIn(0f, 1f)
                        if (outAlpha > 0.001f) {
                            val r = (px shr 16) and 0xFF
                            val g = (px shr 8) and 0xFF
                            val b = px and 0xFF
                            val outR = ((r * srcAlpha + sR * dstAlpha * (1f - srcAlpha)) / outAlpha).roundToInt().coerceIn(0, 255)
                            val outG = ((g * srcAlpha + sG * dstAlpha * (1f - srcAlpha)) / outAlpha).roundToInt().coerceIn(0, 255)
                            val outB = ((b * srcAlpha + sB * dstAlpha * (1f - srcAlpha)) / outAlpha).roundToInt().coerceIn(0, 255)
                            outPx[i] = ((outAlpha * 255f).roundToInt().coerceIn(0, 255) shl 24) or
                                ColorAdjustEffectsPack.packRgb(outR, outG, outB)
                        } else {
                            outPx[i] = px
                        }
                    } else {
                        outPx[i] = px
                    }
                } else {
                    val dOut = outwardDist!![i]
                    if (dOut <= outMax + 0.5f) {
                        val cov = (outMax + 0.5f - dOut).coerceIn(0f, 1f)
                        val strokeAlpha = (effOpacity * cov).coerceIn(0f, 1f)
                        if (a > 0) {
                            val srcAlpha = a / 255f
                            val outAlpha = (srcAlpha + strokeAlpha * (1f - srcAlpha)).coerceIn(0f, 1f)
                            val r = (px shr 16) and 0xFF
                            val g = (px shr 8) and 0xFF
                            val b = px and 0xFF
                            val outR = if (outAlpha > 0.001f) ((r * srcAlpha + sR * strokeAlpha * (1f - srcAlpha)) / outAlpha).roundToInt().coerceIn(0, 255) else sR
                            val outG = if (outAlpha > 0.001f) ((g * srcAlpha + sG * strokeAlpha * (1f - srcAlpha)) / outAlpha).roundToInt().coerceIn(0, 255) else sG
                            val outB = if (outAlpha > 0.001f) ((b * srcAlpha + sB * strokeAlpha * (1f - srcAlpha)) / outAlpha).roundToInt().coerceIn(0, 255) else sB
                            outPx[i] = ((outAlpha * 255f).roundToInt().coerceIn(0, 255) shl 24) or
                                ColorAdjustEffectsPack.packRgb(outR, outG, outB)
                        } else {
                            val outA = (strokeAlpha * 255f).roundToInt().coerceIn(0, 255)
                            outPx[i] = if (outA > 0) (outA shl 24) or ColorAdjustEffectsPack.packRgb(sR, sG, sB) else 0
                        }
                    } else {
                        outPx[i] = px
                    }
                }
            } else {
                // Center contour stroke (posMode == 1): straddles the unified [Shape + Shadow] boundary
                if (silA >= alphaThreshold) {
                    val dIn = inwardDist!![i]
                    if (dIn <= inMax + 0.5f && a > 0) {
                        val cov = (inMax + 0.5f - dIn).coerceIn(0f, 1f)
                        val mix = (effOpacity * cov).coerceIn(0f, 1f)
                        val r = (px shr 16) and 0xFF
                        val g = (px shr 8) and 0xFF
                        val b = px and 0xFF
                        val blendedR = (r + (sR - r) * mix).roundToInt().coerceIn(0, 255)
                        val blendedG = (g + (sG - g) * mix).roundToInt().coerceIn(0, 255)
                        val blendedB = (b + (sB - b) * mix).roundToInt().coerceIn(0, 255)
                        val outA = if (dIn <= 1.75f && a < 255) {
                            max(a, (effOpacity * 255f).roundToInt().coerceIn(0, 255))
                        } else {
                            a
                        }
                        outPx[i] = (outA shl 24) or ColorAdjustEffectsPack.packRgb(blendedR, blendedG, blendedB)
                    } else {
                        outPx[i] = px
                    }
                } else {
                    val dOut = outwardDist!![i]
                    if (dOut <= outMax + 0.5f) {
                        val cov = (outMax + 0.5f - dOut).coerceIn(0f, 1f)
                        val outA = (effOpacity * cov * 255f).roundToInt().coerceIn(0, 255)
                        outPx[i] = if (outA > 0) (outA shl 24) or ColorAdjustEffectsPack.packRgb(sR, sG, sB) else px
                    } else {
                        outPx[i] = px
                    }
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyGradientOverlay(
        src: Bitmap,
        c1: Int,
        c2: Int,
        opacity: Float,
        angleRad: Double,
        scale: Float,
        style: Int
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val r1 = (c1 shr 16) and 0xFF; val g1 = (c1 shr 8) and 0xFF; val b1 = c1 and 0xFF
        val r2 = (c2 shr 16) and 0xFF; val g2 = (c2 shr 8) and 0xFF; val b2 = c2 and 0xFF
        val cosA = cos(angleRad).toFloat()
        val sinA = sin(angleRad).toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val invSpan = 1f / (hypot(w.toDouble(), h.toDouble()).toFloat() * 0.5f * scale).coerceAtLeast(1f)

        for (y in 0 until h) {
            val row = y * w
            val dy = y - cy
            for (x in 0 until w) {
                val px = inPx[row + x]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue
                val dx = x - cx
                val t = when (style) {
                    1 -> (hypot(dx, dy) * invSpan).coerceIn(0f, 1f)
                    2 -> abs((dx * cosA + dy * sinA) * invSpan).coerceIn(0f, 1f)
                    else -> (((dx * cosA + dy * sinA) * invSpan + 1f) * 0.5f).coerceIn(0f, 1f)
                }
                val gr = r1 + (r2 - r1) * t
                val gg = g1 + (g2 - g1) * t
                val gb = b1 + (b2 - b1) * t
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                    (r + (gr - r) * opacity).roundToInt().coerceIn(0, 255),
                    (g + (gg - g) * opacity).roundToInt().coerceIn(0, 255),
                    (b + (gb - b) * opacity).roundToInt().coerceIn(0, 255)
                )
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyProceduralPatternOverlay(
        src: Bitmap,
        patternType: Int,
        cellSize: Int,
        color: Int,
        opacity: Float
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val pR = (color shr 16) and 0xFF
        val pG = (color shr 8) and 0xFF
        val pB = color and 0xFF

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val px = inPx[row + x]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue

                val hit = when (patternType) {
                    0 -> ((x / (cellSize / 2).coerceAtLeast(2)) + (y / (cellSize / 2).coerceAtLeast(2))) % 2 == 0 && (x % 3 == 0 || y % 3 == 0)
                    1 -> {
                        val hx = x % cellSize
                        val hy = y % cellSize
                        hx < 2 || hy < 2 || abs(hx - hy) < 2
                    }
                    2 -> ((x / cellSize) + (y / cellSize)) % 2 == 0
                    else -> ((x + y) % cellSize) < (cellSize / 3).coerceAtLeast(2)
                }
                if (hit) {
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                        (r + (pR - r) * opacity).roundToInt().coerceIn(0, 255),
                        (g + (pG - g) * opacity).roundToInt().coerceIn(0, 255),
                        (b + (pB - b) * opacity).roundToInt().coerceIn(0, 255)
                    )
                } else {
                    outPx[row + x] = px
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyGridOverlayShader(
        src: Bitmap,
        color: Int,
        opacity: Float,
        cellSize: Int,
        lineWidth: Float,
        style: Int
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val gR = (color shr 16) and 0xFF
        val gG = (color shr 8) and 0xFF
        val gB = color and 0xFF
        val safeCell = cellSize.coerceAtLeast(4)
        val subPixelFactor = if (lineWidth < 1.0f) lineWidth.coerceIn(0.1f, 1.0f) else 1.0f
        val effectiveThreshold = lineWidth.coerceAtLeast(1.0f)

        for (y in 0 until h) {
            val row = y * w
            val remY = (y % safeCell).toFloat()
            val distY = min(remY, (safeCell - remY)).coerceAtLeast(0f)
            for (x in 0 until w) {
                val px = inPx[row + x]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue

                val remX = (x % safeCell).toFloat()
                val distX = min(remX, (safeCell - remX)).coerceAtLeast(0f)

                val coverage = when (style) {
                    1 -> {
                        val d1 = ((x + y) % safeCell).toFloat()
                        val d2 = (abs(x - y + 65536) % safeCell).toFloat()
                        val minD = min(d1, d2)
                        if (minD < effectiveThreshold) {
                            ((effectiveThreshold - minD).coerceIn(0f, 1f)) * subPixelFactor
                        } else 0f
                    }
                    2 -> {
                        val dotThresh = (effectiveThreshold * 1.6f).coerceAtLeast(1.5f)
                        if (remX < dotThresh && remY < dotThresh) subPixelFactor else 0f
                    }
                    else -> {
                        val minD = min(remX, remY)
                        if (minD < effectiveThreshold) {
                            val edgeWeight = if (effectiveThreshold <= 1.0f) 1.0f else (effectiveThreshold - minD).coerceIn(0f, 1f)
                            edgeWeight * subPixelFactor
                        } else 0f
                    }
                }
                if (coverage > 0.001f) {
                    val blendAlpha = (opacity * coverage).coerceIn(0f, 1f)
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                        (r + (gR - r) * blendAlpha).roundToInt().coerceIn(0, 255),
                        (g + (gG - g) * blendAlpha).roundToInt().coerceIn(0, 255),
                        (b + (gB - b) * blendAlpha).roundToInt().coerceIn(0, 255)
                    )
                } else {
                    outPx[row + x] = px
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun blendChannel(base: Int, over: Int, mode: Int): Int = when (mode) {
        1 -> (base * over) / 255
        2 -> 255 - ((255 - base) * (255 - over)) / 255
        3 -> if (base < 128) (2 * base * over) / 255 else 255 - (2 * (255 - base) * (255 - over)) / 255
        else -> over
    }
}
