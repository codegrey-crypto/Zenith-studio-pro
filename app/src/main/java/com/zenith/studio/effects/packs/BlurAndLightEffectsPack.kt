package com.zenith.studio.effects.packs

import android.graphics.Bitmap
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.PI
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
 * Pack 3: Blur Gallery (18 Spatial/Optical/Edge-Preserving Blurs) + Light, Glitch & Optical Shaders (8).
 */
object BlurAndLightEffectsPack {

    val DEFINITIONS: Map<String, EffectPackDefinition> by lazy {
        listOf(
            // 18 Blurs
            buildGaussianBlurDef(),
            buildBoxBlurDef(),
            buildMotionBlurDef(),
            buildLensBlurDef(),
            buildRadialBlurDef(),
            buildZoomBlurDef(),
            buildSpinBlurDef(),
            buildShapeBlurDef(),
            buildSmartBlurDef(),
            buildSurfaceBlurDef(),
            buildBilateralBlurDef(),
            buildBokehHighlightsDef(),
            buildFieldBlurDef(),
            buildIrisBlurDef(),
            buildTiltShiftDef(),
            buildPathBlurDef(),
            buildStackBlurDef(),
            buildAverageBlurDef(),
            // 8 Light & Glitch
            buildChromaticAberrationDef(),
            buildGlitchDistortionDef(),
            buildBloomGlowDef(),
            buildCrossFilterDef(),
            buildWaterdropDef(),
            buildEmbossPro2Def(),
            buildLensFlareDef(),
            buildLightingEffectsDef()
        ).associateBy { it.typeId }
    }

    private fun buildGaussianBlurDef() = EffectPackDefinition(
        typeId = "gaussian_blur",
        title = "Gaussian Blur",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("radius", "Blur Radius (px)", 1f, 1064f, 24f, 1f, "px"),
            EffectControlSpec.FloatSlider("sigma_ratio", "Gaussian Sigma", 0.5f, 3.0f, 1.4f),
            EffectControlSpec.DiscreteStepper("edge_mode", "Boundary Mode", listOf("Smooth Feather", "Preserve Alpha"), 0)
        ),
        processor = { src, fx, isPreview ->
            val sigmaRatio = fx.getParam("sigma_ratio", 1.4f) / 1.4f
            val r = (fx.getParam("radius", 24f) * sigmaRatio * (if (isPreview) 0.45f else 1f)).roundToInt().coerceIn(1, 1064)
            val preserveAlpha = fx.getIntParam("edge_mode", 0) == 1
            applySeparableGaussianBlur(src, r, preserveAlpha)
        }
    )

    private fun buildBoxBlurDef() = EffectPackDefinition(
        typeId = "blur_box",
        title = "Box Blur",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("radius_x", "Horizontal Radius (px)", 1f, 1064f, 20f, 1f, "px"),
            EffectControlSpec.FloatSlider("radius_y", "Vertical Radius (px)", 1f, 1064f, 20f, 1f, "px"),
            EffectControlSpec.DiscreteStepper("iterations", "Pass Iterations", listOf("1 Pass", "2 Passes", "3 Passes"), 1)
        ),
        processor = { src, fx, isPreview ->
            val scale = if (isPreview) 0.45f else 1f
            val rx = (fx.getParam("radius_x", 20f) * scale).roundToInt().coerceIn(1, 1064)
            val ry = (fx.getParam("radius_y", 20f) * scale).roundToInt().coerceIn(1, 1064)
            val passes = (fx.getIntParam("iterations", 1) + 1).coerceIn(1, 3)
            applyBoxBlurMultiPass(src, rx, ry, passes)
        }
    )

    private fun buildMotionBlurDef() = EffectPackDefinition(
        typeId = "blur_motion",
        title = "Motion Blur (Directional)",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("distance", "Distance (px)", 2f, 1080f, 42f, 1f, "px"),
            EffectControlSpec.FloatSlider("angle", "Angle", 0f, 360f, 30f, 1f, "°"),
            EffectControlSpec.DiscreteStepper("centered", "Trail Direction", listOf("Bidirectional", "Forward Trail"), 0)
        ),
        processor = { src, fx, isPreview ->
            val dist = (fx.getParam("distance", 42f) * (if (isPreview) 0.45f else 1f)).coerceIn(2f, 1080f)
            val angleDeg = fx.getParam("angle", 30f)
            val forwardOnly = fx.getIntParam("centered", 0) == 1
            applyDirectionalMotionBlur(src, dist, angleDeg, forwardOnly)
        }
    )

    private fun buildLensBlurDef() = EffectPackDefinition(
        typeId = "blur_lens",
        title = "Lens Blur 2 (Bokeh)",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("radius", "Aperture Radius (px)", 2f, 1048f, 24f, 1f, "px"),
            EffectControlSpec.FloatSlider("specular_boost", "Specular Bokeh Boost", 0f, 1000f, 55f, 1f, "%"),
            EffectControlSpec.FloatSlider("threshold", "Highlight Threshold", 50f, 250f, 185f, 1f),
            EffectControlSpec.DiscreteStepper("blades", "Aperture Blades", listOf("Circular", "Hexagon (6)", "Octagon (8)"), 1)
        ),
        processor = { src, fx, isPreview ->
            val r = (fx.getParam("radius", 24f) * (if (isPreview) 0.45f else 1f)).coerceIn(2f, 1048f)
            val boost = fx.getParam("specular_boost", 55f) / 100f
            val thresh = fx.getParam("threshold", 185f)
            applyGoldenAngleBokehBlur(src, r, boost, thresh)
        }
    )

    private fun buildRadialBlurDef() = EffectPackDefinition(
        typeId = "blur_radial",
        title = "Radial Blur 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("amount", "Amount (px)", 1f, 1000f, 65f, 1f, "px"),
            EffectControlSpec.DiscreteStepper("method", "Blur Method", listOf("Spin", "Zoom"), 0),
            EffectControlSpec.FloatSlider("center_x", "Center X", -200f, 300f, 50f, 1f, "%"),
            EffectControlSpec.FloatSlider("center_y", "Center Y", -200f, 300f, 50f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            val amt = fx.getParam("amount", 65f) / 100f
            val method = fx.getIntParam("method", 0)
            val cx = fx.getParam("center_x", 50f) / 100f
            val cy = fx.getParam("center_y", 50f) / 100f
            if (method == 1) applyRadialZoomBlur(src, amt, cx, cy, isPreview)
            else applyRadialSpinBlur(src, amt * 36f, cx, cy, isPreview)
        }
    )

    private fun buildZoomBlurDef() = EffectPackDefinition(
        typeId = "blur_zoom",
        title = "Radial Zoom Blur 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("strength", "Zoom Strength (px)", 2f, 1000f, 75f, 1f, "px"),
            EffectControlSpec.FloatSlider("center_x", "Origin X", -200f, 300f, 50f, 1f, "%"),
            EffectControlSpec.FloatSlider("center_y", "Origin Y", -200f, 300f, 50f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            val strength = fx.getParam("strength", 75f) / 100f
            val cx = fx.getParam("center_x", 50f) / 100f
            val cy = fx.getParam("center_y", 50f) / 100f
            applyRadialZoomBlur(src, strength, cx, cy, isPreview)
        }
    )

    private fun buildSpinBlurDef() = EffectPackDefinition(
        typeId = "blur_spin",
        title = "Spin Blur 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("angle_deg", "Spin Angle / Strength", 1f, 1090f, 36f, 1f, "°"),
            EffectControlSpec.FloatSlider("center_x", "Vortex Center X", -200f, 300f, 50f, 1f, "%"),
            EffectControlSpec.FloatSlider("center_y", "Vortex Center Y", -200f, 300f, 50f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            val deg = fx.getParam("angle_deg", 36f)
            val cx = fx.getParam("center_x", 50f) / 100f
            val cy = fx.getParam("center_y", 50f) / 100f
            applyRadialSpinBlur(src, deg, cx, cy, isPreview)
        }
    )

    private fun buildShapeBlurDef() = EffectPackDefinition(
        typeId = "blur_shape",
        title = "Shape Blur 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.DiscreteStepper("kernel_shape", "Kernel Shape", listOf("Diamond", "Cross", "Ring", "Star"), 0),
            EffectControlSpec.FloatSlider("radius", "Kernel Radius (px)", 2f, 1040f, 22f, 1f, "px")
        ),
        processor = { src, fx, isPreview ->
            val shape = fx.getIntParam("kernel_shape", 0)
            val r = (fx.getParam("radius", 22f) * (if (isPreview) 0.45f else 1f)).roundToInt().coerceIn(2, 1040)
            applyShapedKernelBlur(src, shape, r)
        }
    )

    private fun buildSmartBlurDef() = EffectPackDefinition(
        typeId = "blur_smart",
        title = "Smart Blur 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("radius", "Radius (px)", 2f, 1032f, 18f, 1f, "px"),
            EffectControlSpec.FloatSlider("threshold", "Color Threshold", 5f, 1000f, 45f),
            EffectControlSpec.DiscreteStepper("mode", "Render Mode", listOf("Normal", "Edge Only"), 0)
        ),
        processor = { src, fx, isPreview ->
            val r = (fx.getParam("radius", 18f) * (if (isPreview) 0.5f else 1f)).roundToInt().coerceIn(2, 1032)
            val thresh = fx.getParam("threshold", 45f)
            val edgeOnly = fx.getIntParam("mode", 0) == 1
            applyEdgePreservingBilateral(src, r, thresh, edgeOnly)
        }
    )

    private fun buildSurfaceBlurDef() = EffectPackDefinition(
        typeId = "blur_surface",
        title = "Surface Blur 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("radius", "Radius (px)", 2f, 1036f, 22f, 1f, "px"),
            EffectControlSpec.FloatSlider("threshold", "Threshold Levels", 5f, 1000f, 52f)
        ),
        processor = { src, fx, isPreview ->
            val r = (fx.getParam("radius", 22f) * (if (isPreview) 0.5f else 1f)).roundToInt().coerceIn(2, 1036)
            val thresh = fx.getParam("threshold", 52f)
            applyEdgePreservingBilateral(src, r, thresh, false)
        }
    )

    private fun buildBilateralBlurDef() = EffectPackDefinition(
        typeId = "blur_bilateral",
        title = "Bilateral Filter 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("sigma_spatial", "Spatial Sigma (px)", 2f, 1028f, 20f, 1f, "px"),
            EffectControlSpec.FloatSlider("sigma_range", "Range Sigma (Color)", 8f, 1000f, 55f)
        ),
        processor = { src, fx, isPreview ->
            val r = (fx.getParam("sigma_spatial", 20f) * (if (isPreview) 0.5f else 1f)).roundToInt().coerceIn(2, 1028)
            val range = fx.getParam("sigma_range", 55f)
            applyEdgePreservingBilateral(src, r, range, false)
        }
    )

    private fun buildBokehHighlightsDef() = EffectPackDefinition(
        typeId = "blur_bokeh",
        title = "Circle Highlights Bokeh 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("radius", "Disc Radius (px)", 3f, 1044f, 26f, 1f, "px"),
            EffectControlSpec.FloatSlider("brightness", "Highlight Bloom", 10f, 1000f, 85f, 1f, "%"),
            EffectControlSpec.FloatSlider("threshold", "Luma Cutoff", 50f, 245f, 175f, 1f)
        ),
        processor = { src, fx, isPreview ->
            val r = (fx.getParam("radius", 26f) * (if (isPreview) 0.45f else 1f)).coerceIn(3f, 1044f)
            val boost = fx.getParam("brightness", 85f) / 100f
            val thresh = fx.getParam("threshold", 175f)
            applyGoldenAngleBokehBlur(src, r, boost, thresh)
        }
    )

    private fun buildFieldBlurDef() = EffectPackDefinition(
        typeId = "blur_field",
        title = "Field Blur 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("top_blur", "Top Field Blur (px)", 0f, 1048f, 36f, 1f, "px"),
            EffectControlSpec.FloatSlider("bottom_blur", "Bottom Field Blur (px)", 0f, 1048f, 8f, 1f, "px"),
            EffectControlSpec.FloatSlider("gradient_angle", "Field Angle", 0f, 360f, 90f, 1f, "°")
        ),
        processor = { src, fx, isPreview ->
            val topB = fx.getParam("top_blur", 36f) * (if (isPreview) 0.45f else 1f)
            val botB = fx.getParam("bottom_blur", 8f) * (if (isPreview) 0.45f else 1f)
            val maxR = max(topB, botB).roundToInt().coerceIn(1, 1048)
            val blurred = applySeparableGaussianBlur(src, maxR, false)
            blendVariableDepthBlur(src, blurred, topB / maxR.coerceAtLeast(1), botB / maxR.coerceAtLeast(1), fx.getParam("gradient_angle", 90f))
        }
    )

    private fun buildIrisBlurDef() = EffectPackDefinition(
        typeId = "blur_iris",
        title = "Iris Blur 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("blur", "Outer Blur Radius (px)", 2f, 1056f, 36f, 1f, "px"),
            EffectControlSpec.FloatSlider("focus_radius", "Sharp Focus Radius", 5f, 1000f, 38f, 1f, "%"),
            EffectControlSpec.FloatSlider("feather", "Transition Feather", 5f, 1000f, 30f, 1f, "%"),
            EffectControlSpec.FloatSlider("center_x", "Iris Center X", -200f, 300f, 50f, 1f, "%"),
            EffectControlSpec.FloatSlider("center_y", "Iris Center Y", -200f, 300f, 50f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            val r = (fx.getParam("blur", 36f) * (if (isPreview) 0.45f else 1f)).roundToInt().coerceIn(2, 1056)
            val focusR = fx.getParam("focus_radius", 38f) / 100f
            val feather = (fx.getParam("feather", 30f) / 100f).coerceAtLeast(0.05f)
            val cx = fx.getParam("center_x", 50f) / 100f
            val cy = fx.getParam("center_y", 50f) / 100f
            val blurred = applySeparableGaussianBlur(src, r, false)
            blendIrisFocusMask(src, blurred, cx, cy, focusR, feather)
        }
    )

    private fun buildTiltShiftDef() = EffectPackDefinition(
        typeId = "blur_tiltshift",
        title = "Tilt-Shift 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("blur", "Blur Radius (px)", 2f, 1056f, 38f, 1f, "px"),
            EffectControlSpec.FloatSlider("focus_pos", "Focus Plane Position", -100f, 200f, 50f, 1f, "%"),
            EffectControlSpec.FloatSlider("band_width", "In-Focus Band Width", 5f, 1000f, 25f, 1f, "%"),
            EffectControlSpec.FloatSlider("angle", "Plane Tilt Angle", -180f, 180f, 0f, 1f, "°")
        ),
        processor = { src, fx, isPreview ->
            val r = (fx.getParam("blur", 38f) * (if (isPreview) 0.45f else 1f)).roundToInt().coerceIn(2, 1056)
            val pos = fx.getParam("focus_pos", 50f) / 100f
            val bw = fx.getParam("band_width", 25f) / 100f
            val angle = fx.getParam("angle", 0f)
            val blurred = applySeparableGaussianBlur(src, r, false)
            blendTiltShiftMask(src, blurred, pos, bw, angle)
        }
    )

    private fun buildPathBlurDef() = EffectPackDefinition(
        typeId = "blur_path",
        title = "Path Blur (Curve Handle)",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("speed", "Flow Speed (px)", 2f, 1096f, 54f, 1f, "px"),
            EffectControlSpec.FloatSlider("curvature", "Path Curvature", -1000f, 1000f, 0f, 1f),
            EffectControlSpec.DiscreteStepper("centered", "Trail Direction", listOf("Bidirectional", "Forward Trail"), 0),
            EffectControlSpec.FloatSlider("start_x", "Start Handle X", -400f, 500f, 15f, 1f, "%"),
            EffectControlSpec.FloatSlider("start_y", "Start Handle Y", -400f, 500f, 55f, 1f, "%"),
            EffectControlSpec.FloatSlider("ctrl_x", "Curve Control X", -400f, 500f, 50f, 1f, "%"),
            EffectControlSpec.FloatSlider("ctrl_y", "Curve Control Y", -400f, 500f, 20f, 1f, "%"),
            EffectControlSpec.FloatSlider("end_x", "End Arrow X", -400f, 500f, 85f, 1f, "%"),
            EffectControlSpec.FloatSlider("end_y", "End Arrow Y", -400f, 500f, 55f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            val speed = (fx.getParam("speed", 54f) * (if (isPreview) 0.45f else 1f)).coerceIn(2f, 1096f)
            val curve = fx.getParam("curvature", 0f) / 100f
            val forwardOnly = fx.getIntParam("centered", 0) == 1
            val pointsNorm = extractPathBlurPointsNorm(fx)
            applyCurvedPathBlur(
                src = src,
                speed = speed,
                pointsNorm = pointsNorm,
                curvatureBias = curve,
                forwardOnly = forwardOnly
            )
        }
    )

    private fun buildStackBlurDef() = EffectPackDefinition(
        typeId = "blur_stack",
        title = "Fast Stack Blur 2",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("radius", "Stack Radius (px)", 1f, 1072f, 28f, 1f, "px"),
            EffectControlSpec.DiscreteStepper("quality", "Pyramid Quality", listOf("Balanced", "Ultra Smooth"), 1)
        ),
        processor = { src, fx, isPreview ->
            val r = (fx.getParam("radius", 28f) * (if (isPreview) 0.45f else 1f)).roundToInt().coerceIn(1, 1072)
            applySeparableGaussianBlur(src, r, false)
        }
    )

    private fun buildAverageBlurDef() = EffectPackDefinition(
        typeId = "blur_average",
        title = "Average Blur 2 (Mean Color)",
        category = FxCategory.BLUR_GALLERY,
        controls = listOf(
            EffectControlSpec.FloatSlider("mix", "Mean Blend Mix", 10f, 100f, 85f, 1f, "%"),
            EffectControlSpec.FloatSlider("block_count", "Sub-Region Divisions", 1f, 1016f, 1f, 1f)
        ),
        processor = { src, fx, _ ->
            val mix = (fx.getParam("mix", 85f) / 100f).coerceIn(0f, 1f)
            val blocks = fx.getParam("block_count", 1f).roundToInt().coerceIn(1, 64)
            applyBlockAverageBlur(src, blocks, mix)
        }
    )

    private fun buildChromaticAberrationDef() = EffectPackDefinition(
        typeId = "chromatic_aberration",
        title = "Chromatic Aberration (RGB Split)",
        category = FxCategory.LIGHT_GLITCH,
        controls = listOf(
            EffectControlSpec.FloatSlider("shift_px", "RGB Split Distance (px)", 1f, 1048f, 14f, 1f, "px"),
            EffectControlSpec.FloatSlider("angle", "Split Angle", 0f, 360f, 15f, 1f, "°"),
            EffectControlSpec.DiscreteStepper("falloff", "Optical Falloff", listOf("Uniform", "Radial Lens Edge"), 1)
        ),
        processor = { src, fx, isPreview ->
            val shift = fx.getParam("shift_px", 14f) * (if (isPreview) 0.45f else 1f)
            val angleRad = Math.toRadians(fx.getParam("angle", 15f).toDouble())
            val radialOnly = fx.getIntParam("falloff", 1) == 1
            applyChromaticAberration(src, shift, angleRad, radialOnly)
        }
    )

    private fun buildGlitchDistortionDef() = EffectPackDefinition(
        typeId = "ibis_glitch",
        title = "Glitch Distortion (Scanline Slice)",
        category = FxCategory.LIGHT_GLITCH,
        controls = listOf(
            EffectControlSpec.FloatSlider("slice_shift", "Horizontal Slice Tear", 2f, 1080f, 28f, 1f, "px"),
            EffectControlSpec.FloatSlider("slice_density", "Slice Frequency", 4f, 128f, 18f, 1f),
            EffectControlSpec.FloatSlider("rgb_split", "Color Channel Drift", 0f, 1040f, 12f, 1f, "px"),
            EffectControlSpec.FloatSlider("scanline_darkness", "CRT Scanline Depth", 0f, 100f, 30f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            val scale = if (isPreview) 0.45f else 1f
            val shift = fx.getParam("slice_shift", 28f) * scale
            val density = fx.getParam("slice_density", 18f).roundToInt().coerceIn(4, 128)
            val rgbSplit = (fx.getParam("rgb_split", 12f) * scale).roundToInt()
            val scanlines = fx.getParam("scanline_darkness", 30f) / 100f
            applyGlitchScanlineTear(src, shift, density, rgbSplit, scanlines)
        }
    )

    private fun buildBloomGlowDef() = EffectPackDefinition(
        typeId = "ibis_bloom",
        title = "Bloom Glow (HDR Luma)",
        category = FxCategory.LIGHT_GLITCH,
        controls = listOf(
            EffectControlSpec.FloatSlider("intensity", "HDR Bloom Intensity", 10f, 1000f, 85f, 1f, "%"),
            EffectControlSpec.FloatSlider("threshold", "Luminance Threshold", 20f, 240f, 145f, 1f),
            EffectControlSpec.FloatSlider("radius", "Glow Diffusion Radius", 4f, 1064f, 28f, 1f, "px"),
            EffectControlSpec.ColorWheelAndPalette(
                label = "Bloom Tint & Opacity",
                defaultColorArgb = 0xFFFFFFFFL,
                defaultOpacity = 90f
            )
        ),
        processor = { src, fx, isPreview ->
            val intensity = (fx.getParam("intensity", 85f) / 100f) * (fx.getParam("color_opacity", 90f) / 100f)
            val thresh = fx.getParam("threshold", 145f).roundToInt().coerceIn(20, 245)
            val rad = (fx.getParam("radius", 28f) * (if (isPreview) 0.45f else 0.85f)).roundToInt().coerceIn(2, 1064)
            val tint = fx.getColorArgb(defaultArgb = 0xFFFFFFFFL).toInt()
            applyHdrBloomGlow(src, intensity, thresh, rad, tint)
        }
    )

    private fun buildCrossFilterDef() = EffectPackDefinition(
        typeId = "ibis_cross_filter",
        title = "Cross Filter / Starburst",
        category = FxCategory.LIGHT_GLITCH,
        controls = listOf(
            EffectControlSpec.DiscreteStepper("points", "Star Ray Points", listOf("4-Point", "6-Point", "8-Point"), 0),
            EffectControlSpec.FloatSlider("ray_length", "Streak Length (px)", 6f, 1080f, 36f, 1f, "px"),
            EffectControlSpec.FloatSlider("threshold", "Sparkle Threshold", 120f, 250f, 195f, 1f),
            EffectControlSpec.FloatSlider("angle", "Rotation Angle", 0f, 90f, 45f, 1f, "°"),
            EffectControlSpec.ColorWheelAndPalette(
                label = "Starburst Ray Tint & Opacity",
                defaultColorArgb = 0xFF00E5FFL,
                defaultOpacity = 85f
            )
        ),
        processor = { src, fx, isPreview ->
            val rayCount = when (fx.getIntParam("points", 0)) {
                1 -> 3
                2 -> 4
                else -> 2
            }
            val len = (fx.getParam("ray_length", 32f) * (if (isPreview) 0.4f else 0.85f)).roundToInt().coerceIn(4, 48)
            val thresh = fx.getParam("threshold", 195f).roundToInt()
            val angleDeg = fx.getParam("angle", 45f)
            val tint = fx.getColorArgb(defaultArgb = 0xFF00E5FFL).toInt()
            val op = fx.getParam("color_opacity", 85f) / 100f
            applyCrossStarburstFilter(src, rayCount, len, thresh, angleDeg, tint, op)
        }
    )

    private fun buildWaterdropDef() = EffectPackDefinition(
        typeId = "ibis_waterdrop",
        title = "Waterdrop (Rounded Lens)",
        category = FxCategory.LIGHT_GLITCH,
        controls = listOf(
            EffectControlSpec.FloatSlider("drop_radius", "Drop Radius", 10f, 90f, 42f, 1f, "%"),
            EffectControlSpec.FloatSlider("refraction", "Spherical Refraction", 10f, 100f, 65f, 1f, "%"),
            EffectControlSpec.FloatSlider("center_x", "Drop Center X", 10f, 90f, 50f, 1f, "%"),
            EffectControlSpec.FloatSlider("center_y", "Drop Center Y", 10f, 90f, 50f, 1f, "%"),
            EffectControlSpec.FloatSlider("specular", "Caustic Specular Glint", 0f, 100f, 75f, 1f, "%")
        ),
        processor = { src, fx, _ ->
            val rad = fx.getParam("drop_radius", 42f) / 100f
            val refr = fx.getParam("refraction", 65f) / 100f
            val cx = fx.getParam("center_x", 50f) / 100f
            val cy = fx.getParam("center_y", 50f) / 100f
            val spec = fx.getParam("specular", 75f) / 100f
            applyWaterdropLensRefraction(src, cx, cy, rad, refr, spec)
        }
    )

    private fun buildEmbossPro2Def() = EffectPackDefinition(
        typeId = "ibis_emboss",
        title = "Emboss Pro 2",
        category = FxCategory.LIGHT_GLITCH,
        controls = listOf(
            EffectControlSpec.FloatSlider("angle", "Light Angle", 0f, 360f, 135f, 1f, "°"),
            EffectControlSpec.FloatSlider("height", "Relief Height (px)", 1f, 12f, 3f, 1f, "px"),
            EffectControlSpec.FloatSlider("amount", "Relief Strength", 20f, 300f, 140f, 1f, "%"),
            EffectControlSpec.DiscreteStepper("preserve_color", "Surface Mode", listOf("Metallic Gray", "Preserve Color"), 1)
        ),
        processor = { src, fx, _ ->
            val angleRad = Math.toRadians(fx.getParam("angle", 135f).toDouble())
            val heightPx = fx.getParam("height", 3f).roundToInt().coerceIn(1, 12)
            val amount = fx.getParam("amount", 140f) / 100f
            val preserveColor = fx.getIntParam("preserve_color", 1) == 1
            applyDirectionalEmboss(src, angleRad, heightPx, amount, preserveColor)
        }
    )

    private fun buildLensFlareDef() = EffectPackDefinition(
        typeId = "noise_lens",
        title = "Lens Flare",
        category = FxCategory.NOISE_STYLIZE,
        controls = listOf(
            EffectControlSpec.FloatSlider("brightness", "Flare Brightness", 10f, 200f, 110f, 1f, "%"),
            EffectControlSpec.FloatSlider("flare_x", "Sun Position X", 0f, 100f, 30f, 1f, "%"),
            EffectControlSpec.FloatSlider("flare_y", "Sun Position Y", 0f, 100f, 28f, 1f, "%"),
            EffectControlSpec.DiscreteStepper("lens_type", "Prime Lens Optics", listOf("50mm Prime", "35mm Anamorphic", "105mm Telephoto"), 1),
            EffectControlSpec.ColorWheelAndPalette(
                label = "Anamorphic Streak Tint & Opacity",
                defaultColorArgb = 0xFF00E5FFL,
                defaultOpacity = 85f
            )
        ),
        processor = { src, fx, _ ->
            val bright = (fx.getParam("brightness", 110f) / 100f) * (fx.getParam("color_opacity", 85f) / 100f)
            val fxX = fx.getParam("flare_x", 30f) / 100f
            val fxY = fx.getParam("flare_y", 28f) / 100f
            val lensType = fx.getIntParam("lens_type", 1)
            val tint = fx.getColorArgb(defaultArgb = 0xFF00E5FFL).toInt()
            applyAnamorphicLensFlare(src, fxX, fxY, bright, lensType, tint)
        }
    )

    private fun buildLightingEffectsDef() = EffectPackDefinition(
        typeId = "noise_lighting",
        title = "Lighting Effects",
        category = FxCategory.NOISE_STYLIZE,
        controls = listOf(
            EffectControlSpec.DiscreteStepper("light_type", "Light Source", listOf("Spotlight", "Point Light", "Directional"), 0),
            EffectControlSpec.FloatSlider("intensity", "Light Intensity", 10f, 200f, 115f, 1f, "%"),
            EffectControlSpec.FloatSlider("cone_radius", "Cone Radius", 15f, 100f, 60f, 1f, "%"),
            EffectControlSpec.FloatSlider("ambient", "Ambient Exposure", 0f, 100f, 30f, 1f, "%"),
            EffectControlSpec.FloatSlider("light_x", "Source X", 0f, 100f, 35f, 1f, "%"),
            EffectControlSpec.FloatSlider("light_y", "Source Y", 0f, 100f, 25f, 1f, "%"),
            EffectControlSpec.ColorWheelAndPalette(
                label = "Light Color & Opacity",
                defaultColorArgb = 0xFFFFD600L,
                defaultOpacity = 85f
            )
        ),
        processor = { src, fx, _ ->
            val lType = fx.getIntParam("light_type", 0)
            val intensity = (fx.getParam("intensity", 115f) / 100f) * (fx.getParam("color_opacity", 85f) / 100f)
            val cone = (fx.getParam("cone_radius", 60f) / 100f).coerceAtLeast(0.1f)
            val ambient = fx.getParam("ambient", 30f) / 100f
            val lx = fx.getParam("light_x", 35f) / 100f
            val ly = fx.getParam("light_y", 25f) / 100f
            val col = fx.getColorArgb(defaultArgb = 0xFFFFD600L).toInt()
            applyStudioLightingShader(src, lType, lx, ly, cone, intensity, ambient, col)
        }
    )

    /**
     * Extracts the ordered list of Path Blur control points in normalized layer coordinates
     * (`normX = pctX / 100f`, `normY = pctY / 100f`), supporting 2..16 points that can freely
     * move inside or outside the layer bounds (`-5.0 .. +6.0`).
     */
    fun extractPathBlurPointsNorm(fx: FxEffectInstance): List<Pair<Float, Float>> {
        val count = fx.getIntParam("point_count", 3).coerceIn(2, 16)
        val p0x = fx.params["pt_0_x"] ?: fx.params["start_x"] ?: 15f
        val p0y = fx.params["pt_0_y"] ?: fx.params["start_y"] ?: 55f
        val pMidX = fx.params["pt_1_x"] ?: fx.params["ctrl_x"] ?: 50f
        val pMidY = fx.params["pt_1_y"] ?: fx.params["ctrl_y"] ?: 20f
        val pEndX = fx.params["pt_${count - 1}_x"] ?: fx.params["end_x"] ?: 85f
        val pEndY = fx.params["pt_${count - 1}_y"] ?: fx.params["end_y"] ?: 55f

        val result = ArrayList<Pair<Float, Float>>(count)
        for (i in 0 until count) {
            val frac = i.toFloat() / (count - 1).coerceAtLeast(1)
            val defaultX = when (i) {
                0 -> p0x
                1 -> if (count == 3) pMidX else (p0x + (pEndX - p0x) * frac)
                count - 1 -> pEndX
                else -> p0x + (pEndX - p0x) * frac
            }
            val defaultY = when (i) {
                0 -> p0y
                1 -> if (count == 3) pMidY else (p0y + (pEndY - p0y) * frac)
                count - 1 -> pEndY
                else -> p0y + (pEndY - p0y) * frac
            }
            val rawX = (fx.params["pt_${i}_x"] ?: defaultX).coerceIn(-500f, 600f)
            val rawY = (fx.params["pt_${i}_y"] ?: defaultY).coerceIn(-500f, 600f)
            result.add((rawX / 100f) to (rawY / 100f))
        }
        return result
    }

    /**
     * Evaluates a smooth Catmull-Rom spline passing directly through all [points] at parameter `u in [0, 1]`,
     * with optional perpendicular [curvatureBias].
     */
    fun evaluatePathBlurSpline(
        points: List<Pair<Float, Float>>,
        u: Float,
        curvatureBias: Float = 0f
    ): Pair<Float, Float> {
        if (points.isEmpty()) return 0.5f to 0.5f
        if (points.size == 1) return points[0]
        val clampedU = u.coerceIn(0f, 1f)
        val n = points.size
        val segCount = n - 1
        val scaled = clampedU * segCount
        val seg = scaled.toInt().coerceIn(0, segCount - 1)
        val t = (scaled - seg).coerceIn(0f, 1f)

        val p1 = points[seg]
        val p2 = points[seg + 1]
        val p0 = if (seg > 0) points[seg - 1] else (2f * p1.first - p2.first) to (2f * p1.second - p2.second)
        val p3 = if (seg + 2 < n) points[seg + 2] else (2f * p2.first - p1.first) to (2f * p2.second - p1.second)

        val t2 = t * t
        val t3 = t2 * t
        var x = 0.5f * (
            (2f * p1.first) +
                (-p0.first + p2.first) * t +
                (2f * p0.first - 5f * p1.first + 4f * p2.first - p3.first) * t2 +
                (-p0.first + 3f * p1.first - 3f * p2.first + p3.first) * t3
            )
        var y = 0.5f * (
            (2f * p1.second) +
                (-p0.second + p2.second) * t +
                (2f * p0.second - 5f * p1.second + 4f * p2.second - p3.second) * t2 +
                (-p0.second + 3f * p1.second - 3f * p2.second + p3.second) * t3
            )

        if (abs(curvatureBias) > 0.001f) {
            val first = points.first()
            val last = points.last()
            val dx = last.first - first.first
            val dy = last.second - first.second
            val len = hypot(dx, dy).coerceAtLeast(0.001f)
            val perpX = -dy / len
            val perpY = dx / len
            val arch = 4f * clampedU * (1f - clampedU) * curvatureBias * 0.28f
            x += perpX * arch
            y += perpY * arch
        }
        return x to y
    }

    internal fun applySeparableGaussianBlur(src: Bitmap, radius: Int, preserveOriginAlpha: Boolean): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val maxAllowedR = max(w, h).coerceAtLeast(1)
        val r = radius.coerceIn(1, maxAllowedR)
        val boxR = max(1, (r * 0.58f).roundToInt()).coerceIn(1, maxAllowedR)
        return applySlidingWindowBoxBlurPasses(
            src = src,
            rx = boxR,
            ry = boxR,
            passes = 3,
            preserveOriginAlpha = preserveOriginAlpha
        )
    }

    private fun applySlidingWindowBoxBlurPasses(
        src: Bitmap,
        rx: Int,
        ry: Int,
        passes: Int,
        preserveOriginAlpha: Boolean
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val radX = rx.coerceIn(1, max(1, w - 1))
        val radY = ry.coerceIn(1, max(1, h - 1))
        val winX = 2 * radX + 1
        val winY = 2 * radY + 1

        val inPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)
        val origPx = if (preserveOriginAlpha) inPx.clone() else null
        val tmpPx = IntArray(w * h)

        val numPasses = passes.coerceIn(1, 3)
        for (pass in 0 until numPasses) {
            // 1D Horizontal Sliding-Window Running Sum (O(1) per pixel for ANY radius up to 1064px!)
            for (y in 0 until h) {
                val row = y * w
                var sr = 0L; var sg = 0L; var sb = 0L; var sa = 0L
                for (k in -radX..radX) {
                    val px = if (k in 0 until w) {
                        inPx[row + k]
                    } else if (preserveOriginAlpha) {
                        inPx[row + k.coerceIn(0, w - 1)]
                    } else 0
                    val a = ((px ushr 24) and 0xFF).toLong()
                    if (a > 0L) {
                        sr += ((px shr 16) and 0xFF).toLong() * a
                        sg += ((px shr 8) and 0xFF).toLong() * a
                        sb += (px and 0xFF).toLong() * a
                        sa += a
                    }
                }
                for (x in 0 until w) {
                    val outA = ((sa + winX / 2) / winX).toInt().coerceIn(0, 255)
                    tmpPx[row + x] = if (sa > 0L && outA > 0) {
                        val outR = ((sr + sa / 2) / sa).toInt().coerceIn(0, 255)
                        val outG = ((sg + sa / 2) / sa).toInt().coerceIn(0, 255)
                        val outB = ((sb + sa / 2) / sa).toInt().coerceIn(0, 255)
                        (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
                    } else 0

                    val leaveIdx = x - radX
                    val enterIdx = x + radX + 1
                    val leavePx = if (leaveIdx in 0 until w) {
                        inPx[row + leaveIdx]
                    } else if (preserveOriginAlpha) {
                        inPx[row + leaveIdx.coerceIn(0, w - 1)]
                    } else 0
                    val la = ((leavePx ushr 24) and 0xFF).toLong()
                    if (la > 0L) {
                        sr -= ((leavePx shr 16) and 0xFF).toLong() * la
                        sg -= ((leavePx shr 8) and 0xFF).toLong() * la
                        sb -= (leavePx and 0xFF).toLong() * la
                        sa -= la
                    }

                    val enterPx = if (enterIdx in 0 until w) {
                        inPx[row + enterIdx]
                    } else if (preserveOriginAlpha) {
                        inPx[row + enterIdx.coerceIn(0, w - 1)]
                    } else 0
                    val ea = ((enterPx ushr 24) and 0xFF).toLong()
                    if (ea > 0L) {
                        sr += ((enterPx shr 16) and 0xFF).toLong() * ea
                        sg += ((enterPx shr 8) and 0xFF).toLong() * ea
                        sb += (enterPx and 0xFF).toLong() * ea
                        sa += ea
                    }
                }
            }

            // 1D Vertical Sliding-Window Running Sum (O(1) per pixel for ANY radius up to 1064px!)
            for (x in 0 until w) {
                var sr = 0L; var sg = 0L; var sb = 0L; var sa = 0L
                for (k in -radY..radY) {
                    val px = if (k in 0 until h) {
                        tmpPx[k * w + x]
                    } else if (preserveOriginAlpha) {
                        tmpPx[k.coerceIn(0, h - 1) * w + x]
                    } else 0
                    val a = ((px ushr 24) and 0xFF).toLong()
                    if (a > 0L) {
                        sr += ((px shr 16) and 0xFF).toLong() * a
                        sg += ((px shr 8) and 0xFF).toLong() * a
                        sb += (px and 0xFF).toLong() * a
                        sa += a
                    }
                }
                for (y in 0 until h) {
                    val idx = y * w + x
                    val outA = if (preserveOriginAlpha && pass == numPasses - 1 && origPx != null) {
                        (origPx[idx] ushr 24) and 0xFF
                    } else {
                        ((sa + winY / 2) / winY).toInt().coerceIn(0, 255)
                    }
                    inPx[idx] = if (sa > 0L && outA > 0) {
                        val outR = ((sr + sa / 2) / sa).toInt().coerceIn(0, 255)
                        val outG = ((sg + sa / 2) / sa).toInt().coerceIn(0, 255)
                        val outB = ((sb + sa / 2) / sa).toInt().coerceIn(0, 255)
                        (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
                    } else 0

                    val leaveIdx = y - radY
                    val enterIdx = y + radY + 1
                    val leavePx = if (leaveIdx in 0 until h) {
                        tmpPx[leaveIdx * w + x]
                    } else if (preserveOriginAlpha) {
                        tmpPx[leaveIdx.coerceIn(0, h - 1) * w + x]
                    } else 0
                    val la = ((leavePx ushr 24) and 0xFF).toLong()
                    if (la > 0L) {
                        sr -= ((leavePx shr 16) and 0xFF).toLong() * la
                        sg -= ((leavePx shr 8) and 0xFF).toLong() * la
                        sb -= (leavePx and 0xFF).toLong() * la
                        sa -= la
                    }

                    val enterPx = if (enterIdx in 0 until h) {
                        tmpPx[enterIdx * w + x]
                    } else if (preserveOriginAlpha) {
                        tmpPx[enterIdx.coerceIn(0, h - 1) * w + x]
                    } else 0
                    val ea = ((enterPx ushr 24) and 0xFF).toLong()
                    if (ea > 0L) {
                        sr += ((enterPx shr 16) and 0xFF).toLong() * ea
                        sg += ((enterPx shr 8) and 0xFF).toLong() * ea
                        sb += (enterPx and 0xFF).toLong() * ea
                        sa += ea
                    }
                }
            }
        }

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(inPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyBoxBlurMultiPass(src: Bitmap, rx: Int, ry: Int, passes: Int): Bitmap {
        return applySlidingWindowBoxBlurPasses(
            src = src,
            rx = rx,
            ry = ry,
            passes = passes,
            preserveOriginAlpha = false
        )
    }

    private fun applyDirectionalMotionBlur(src: Bitmap, distance: Float, angleDeg: Float, forwardOnly: Boolean): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        // Pre-smooth when distance is large (> 48px) so long 100..1080px trails have zero step banding
        val preBlurSrc = if (distance > 48f) {
            applySlidingWindowBoxBlurPasses(src, (distance * 0.035f).roundToInt().coerceIn(1, 36), (distance * 0.035f).roundToInt().coerceIn(1, 36), 1, false)
        } else src
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        preBlurSrc.getPixels(inPx, 0, w, 0, 0, w, h)
        if (preBlurSrc !== src) TexturePool.releaseBitmap(preBlurSrc)

        val rad = Math.toRadians(angleDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val samples = (distance * 0.4f).roundToInt().coerceIn(8, 44)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var sr = 0f; var sg = 0f; var sb = 0f; var sa = 0f
                for (i in 0 until samples) {
                    val t = if (forwardOnly) {
                        i.toFloat() / (samples - 1).coerceAtLeast(1)
                    } else {
                        (i.toFloat() / (samples - 1).coerceAtLeast(1)) - 0.5f
                    }
                    val sx = (x - cosA * distance * t).roundToInt()
                    val sy = (y - sinA * distance * t).roundToInt()
                    if (sx in 0 until w && sy in 0 until h) {
                        val px = inPx[sy * w + sx]
                        val a = ((px ushr 24) and 0xFF) / 255f
                        if (a > 0f) {
                            sr += ((px shr 16) and 0xFF) * a
                            sg += ((px shr 8) and 0xFF) * a
                            sb += (px and 0xFF) * a
                            sa += a
                        }
                    }
                }
                if (sa > 0.001f) {
                    val outA = ((sa / samples) * 255f).roundToInt().coerceIn(0, 255)
                    val invA = 1f / sa
                    outPx[row + x] = (outA shl 24) or ColorAdjustEffectsPack.packRgb(
                        (sr * invA).roundToInt().coerceIn(0, 255),
                        (sg * invA).roundToInt().coerceIn(0, 255),
                        (sb * invA).roundToInt().coerceIn(0, 255)
                    )
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyGoldenAngleBokehBlur(src: Bitmap, radius: Float, boost: Float, threshold: Float): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val preBlurSrc = if (radius > 28f) {
            val preR = (radius * 0.14f).roundToInt().coerceIn(1, 96)
            applySlidingWindowBoxBlurPasses(src, preR, preR, 2, false)
        } else src
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        preBlurSrc.getPixels(inPx, 0, w, 0, 0, w, h)
        if (preBlurSrc !== src) TexturePool.releaseBitmap(preBlurSrc)

        val taps = 24
        val goldenAngle = 2.3999632f
        val dxTaps = IntArray(taps)
        val dyTaps = IntArray(taps)
        for (i in 0 until taps) {
            val r = sqrt((i + 0.5f) / taps) * radius
            val theta = i * goldenAngle
            dxTaps[i] = (cos(theta) * r).roundToInt()
            dyTaps[i] = (sin(theta) * r).roundToInt()
        }

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var sumR = 0f; var sumG = 0f; var sumB = 0f; var sumColorW = 0f; var sumAlpha = 0f
                for (i in 0 until taps) {
                    val sx = x + dxTaps[i]
                    val sy = y + dyTaps[i]
                    if (sx in 0 until w && sy in 0 until h) {
                        val px = inPx[sy * w + sx]
                        val a = ((px ushr 24) and 0xFF) / 255f
                        if (a > 0f) {
                            val r = ((px shr 16) and 0xFF).toFloat()
                            val g = ((px shr 8) and 0xFF).toFloat()
                            val b = (px and 0xFF).toFloat()
                            val luma = 0.299f * r + 0.587f * g + 0.114f * b
                            val weight = (if (luma > threshold) 1f + (luma - threshold) * boost * 0.08f else 1f) * a
                            sumR += r * weight
                            sumG += g * weight
                            sumB += b * weight
                            sumColorW += weight
                            sumAlpha += a
                        }
                    }
                }
                if (sumAlpha > 0.001f && sumColorW > 0.001f) {
                    val outA = ((sumAlpha / taps) * 255f).roundToInt().coerceIn(0, 255)
                    val invW = 1f / sumColorW
                    outPx[row + x] = (outA shl 24) or ColorAdjustEffectsPack.packRgb(
                        (sumR * invW).roundToInt().coerceIn(0, 255),
                        (sumG * invW).roundToInt().coerceIn(0, 255),
                        (sumB * invW).roundToInt().coerceIn(0, 255)
                    )
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyRadialZoomBlur(src: Bitmap, strength: Float, cxNorm: Float, cyNorm: Float, isPreview: Boolean): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val cx = w * cxNorm
        val cy = h * cyNorm
        val samples = if (isPreview) 10 else 18
        val effStrength = (strength * 0.22f).coerceIn(0.02f, 1.85f)

        for (y in 0 until h) {
            val row = y * w
            val dy = y - cy
            for (x in 0 until w) {
                val dx = x - cx
                var sr = 0f; var sg = 0f; var sb = 0f; var sa = 0f
                for (i in 0 until samples) {
                    val frac = (i.toFloat() / (samples - 1).coerceAtLeast(1)) - 0.5f
                    val t = 1f + frac * effStrength
                    val sx = (cx + dx * t).roundToInt()
                    val sy = (cy + dy * t).roundToInt()
                    if (sx in 0 until w && sy in 0 until h) {
                        val px = inPx[sy * w + sx]
                        val a = ((px ushr 24) and 0xFF) / 255f
                        if (a > 0f) {
                            sr += ((px shr 16) and 0xFF) * a
                            sg += ((px shr 8) and 0xFF) * a
                            sb += (px and 0xFF) * a
                            sa += a
                        }
                    }
                }
                if (sa > 0.001f) {
                    val outA = ((sa / samples) * 255f).roundToInt().coerceIn(0, 255)
                    val invA = 1f / sa
                    outPx[row + x] = (outA shl 24) or ColorAdjustEffectsPack.packRgb(
                        (sr * invA).roundToInt().coerceIn(0, 255),
                        (sg * invA).roundToInt().coerceIn(0, 255),
                        (sb * invA).roundToInt().coerceIn(0, 255)
                    )
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyRadialSpinBlur(src: Bitmap, angleDeg: Float, cxNorm: Float, cyNorm: Float, isPreview: Boolean): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val cx = w * cxNorm
        val cy = h * cyNorm
        val maxRad = Math.toRadians(angleDeg.toDouble()).toFloat()
        val samples = if (isPreview) 10 else 20

        for (y in 0 until h) {
            val row = y * w
            val dy = y - cy
            for (x in 0 until w) {
                val dx = x - cx
                var sr = 0f; var sg = 0f; var sb = 0f; var sa = 0f
                for (i in 0 until samples) {
                    val theta = ((i.toFloat() / (samples - 1)) - 0.5f) * maxRad
                    val c = cos(theta)
                    val s = sin(theta)
                    val sx = (cx + dx * c - dy * s).roundToInt()
                    val sy = (cy + dx * s + dy * c).roundToInt()
                    if (sx in 0 until w && sy in 0 until h) {
                        val px = inPx[sy * w + sx]
                        val a = ((px ushr 24) and 0xFF) / 255f
                        if (a > 0f) {
                            sr += ((px shr 16) and 0xFF) * a
                            sg += ((px shr 8) and 0xFF) * a
                            sb += (px and 0xFF) * a
                            sa += a
                        }
                    }
                }
                if (sa > 0.001f) {
                    val outA = ((sa / samples) * 255f).roundToInt().coerceIn(0, 255)
                    val invA = 1f / sa
                    outPx[row + x] = (outA shl 24) or ColorAdjustEffectsPack.packRgb(
                        (sr * invA).roundToInt().coerceIn(0, 255),
                        (sg * invA).roundToInt().coerceIn(0, 255),
                        (sb * invA).roundToInt().coerceIn(0, 255)
                    )
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyShapedKernelBlur(src: Bitmap, shape: Int, radius: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val preBlurSrc = if (radius > 24) {
            val preR = (radius * 0.16f).roundToInt().coerceIn(1, 96)
            applySlidingWindowBoxBlurPasses(src, preR, preR, 2, false)
        } else src
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        preBlurSrc.getPixels(inPx, 0, w, 0, 0, w, h)
        if (preBlurSrc !== src) TexturePool.releaseBitmap(preBlurSrc)

        val offsets = ArrayList<Pair<Int, Int>>()
        val step = max(1, radius / 4)
        for (ky in -radius..radius step step) {
            for (kx in -radius..radius step step) {
                val include = when (shape) {
                    0 -> abs(kx) + abs(ky) <= radius // Diamond
                    1 -> abs(kx) <= step || abs(ky) <= step // Cross
                    2 -> { // Ring
                        val d = hypot(kx.toDouble(), ky.toDouble())
                        d >= radius * 0.55 && d <= radius * 1.05
                    }
                    else -> abs(kx) <= step || abs(ky) <= step || abs(abs(kx) - abs(ky)) <= step // Star
                }
                if (include) offsets.add(kx to ky)
            }
        }
        if (offsets.isEmpty()) offsets.add(0 to 0)
        val n = offsets.size

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var sr = 0f; var sg = 0f; var sb = 0f; var sa = 0f
                for ((ox, oy) in offsets) {
                    val sx = x + ox
                    val sy = y + oy
                    if (sx in 0 until w && sy in 0 until h) {
                        val px = inPx[sy * w + sx]
                        val a = ((px ushr 24) and 0xFF) / 255f
                        if (a > 0f) {
                            sr += ((px shr 16) and 0xFF) * a
                            sg += ((px shr 8) and 0xFF) * a
                            sb += (px and 0xFF) * a
                            sa += a
                        }
                    }
                }
                if (sa > 0.001f) {
                    val outA = ((sa / n) * 255f).roundToInt().coerceIn(0, 255)
                    val invA = 1f / sa
                    outPx[row + x] = (outA shl 24) or ColorAdjustEffectsPack.packRgb(
                        (sr * invA).roundToInt().coerceIn(0, 255),
                        (sg * invA).roundToInt().coerceIn(0, 255),
                        (sb * invA).roundToInt().coerceIn(0, 255)
                    )
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    internal fun applyEdgePreservingBilateral(src: Bitmap, radius: Int, threshold: Float, edgeOnly: Boolean): Bitmap {
        if (!edgeOnly && threshold >= 150f) {
            return applySeparableGaussianBlur(src, radius, false)
        }
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val preBlurSrc = if (radius > 20 && !edgeOnly) {
            val preR = (radius * 0.25f).roundToInt().coerceIn(1, 160)
            applySlidingWindowBoxBlurPasses(src, preR, preR, 2, false)
        } else src
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        preBlurSrc.getPixels(inPx, 0, w, 0, 0, w, h)
        if (preBlurSrc !== src) TexturePool.releaseBitmap(preBlurSrc)

        val effRadius = radius.coerceIn(2, 64)
        val step = max(1, effRadius / 3)
        val threshSq = (threshold * threshold * 3f).coerceAtLeast(16f)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val center = inPx[row + x]
                val a = (center ushr 24) and 0xFF
                if (a == 0) continue
                val cr = (center shr 16) and 0xFF
                val cg = (center shr 8) and 0xFF
                val cb = center and 0xFF

                var sumR = 0f; var sumG = 0f; var sumB = 0f; var sumW = 0f
                var edgeDiff = 0f
                for (ky in -effRadius..effRadius step step) {
                    val sy = (y + ky).coerceIn(0, h - 1) * w
                    for (kx in -effRadius..effRadius step step) {
                        val sx = (x + kx).coerceIn(0, w - 1)
                        val sp = inPx[sy + sx]
                        val sr = (sp shr 16) and 0xFF
                        val sg = (sp shr 8) and 0xFF
                        val sb = sp and 0xFF
                        val dr = (sr - cr).toFloat()
                        val dg = (sg - cg).toFloat()
                        val db = (sb - cb).toFloat()
                        val distSq = dr * dr + dg * dg + db * db
                        edgeDiff = max(edgeDiff, distSq)
                        val wVal = exp(-distSq / threshSq)
                        sumR += sr * wVal
                        sumG += sg * wVal
                        sumB += sb * wVal
                        sumW += wVal
                    }
                }
                if (edgeOnly) {
                    val e = (sqrt(edgeDiff) * 1.4f).roundToInt().coerceIn(0, 255)
                    outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(e, e, e)
                } else {
                    val invW = 1f / sumW.coerceAtLeast(0.001f)
                    outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                        (sumR * invW).roundToInt().coerceIn(0, 255),
                        (sumG * invW).roundToInt().coerceIn(0, 255),
                        (sumB * invW).roundToInt().coerceIn(0, 255)
                    )
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun blendVariableDepthBlur(src: Bitmap, blurred: Bitmap, topWeight: Float, botWeight: Float, angleDeg: Float): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val sPx = IntArray(w * h)
        val bPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(sPx, 0, w, 0, 0, w, h)
        blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        TexturePool.releaseBitmap(blurred)

        val rad = Math.toRadians(angleDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        for (y in 0 until h) {
            val row = y * w
            val ny = (y.toFloat() / h.coerceAtLeast(1)) - 0.5f
            for (x in 0 until w) {
                val nx = (x.toFloat() / w.coerceAtLeast(1)) - 0.5f
                val t = ((nx * cosA + ny * sinA) + 0.5f).coerceIn(0f, 1f)
                val mix = (topWeight * (1f - t) + botWeight * t).coerceIn(0f, 1f)
                outPx[row + x] = lerpPixelPreserveAlpha(sPx[row + x], bPx[row + x], mix)
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun blendIrisFocusMask(src: Bitmap, blurred: Bitmap, cxNorm: Float, cyNorm: Float, focusR: Float, feather: Float): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val sPx = IntArray(w * h)
        val bPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(sPx, 0, w, 0, 0, w, h)
        blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        TexturePool.releaseBitmap(blurred)

        val cx = w * cxNorm
        val cy = h * cyNorm
        val invR = 1f / (min(w, h) * 0.5f).coerceAtLeast(1f)

        for (y in 0 until h) {
            val row = y * w
            val dy = (y - cy) * invR
            for (x in 0 until w) {
                val dx = (x - cx) * invR
                val dist = hypot(dx, dy)
                val mix = ((dist - focusR) / feather).coerceIn(0f, 1f)
                outPx[row + x] = lerpPixelPreserveAlpha(sPx[row + x], bPx[row + x], mix * mix * (3f - 2f * mix))
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun blendTiltShiftMask(src: Bitmap, blurred: Bitmap, focusPos: Float, bandWidth: Float, angleDeg: Float): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val sPx = IntArray(w * h)
        val bPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(sPx, 0, w, 0, 0, w, h)
        blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        TexturePool.releaseBitmap(blurred)

        val rad = Math.toRadians(angleDeg.toDouble())
        val sinA = sin(rad).toFloat()
        val cosA = cos(rad).toFloat()

        for (y in 0 until h) {
            val row = y * w
            val ny = y.toFloat() / h.coerceAtLeast(1) - focusPos
            for (x in 0 until w) {
                val nx = x.toFloat() / w.coerceAtLeast(1) - 0.5f
                val dist = abs(ny * cosA + nx * sinA)
                val mix = ((dist - bandWidth * 0.5f) / 0.22f).coerceIn(0f, 1f)
                outPx[row + x] = lerpPixelPreserveAlpha(sPx[row + x], bPx[row + x], mix)
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyCurvedPathBlur(
        src: Bitmap,
        speed: Float,
        pointsNorm: List<Pair<Float, Float>>,
        curvatureBias: Float,
        forwardOnly: Boolean
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val preBlurSrc = if (speed > 48f) {
            val preR = (speed * 0.035f).roundToInt().coerceIn(1, 36)
            applySlidingWindowBoxBlurPasses(src, preR, preR, 1, false)
        } else src
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        preBlurSrc.getPixels(inPx, 0, w, 0, 0, w, h)
        if (preBlurSrc !== src) TexturePool.releaseBitmap(preBlurSrc)

        val lutSize = 64
        val curvePxX = FloatArray(lutSize)
        val curvePxY = FloatArray(lutSize)
        val tanX = FloatArray(lutSize)
        val tanY = FloatArray(lutSize)

        for (i in 0 until lutSize) {
            val u = i.toFloat() / (lutSize - 1)
            val (nx, ny) = evaluatePathBlurSpline(pointsNorm, u, curvatureBias)
            curvePxX[i] = nx * w
            curvePxY[i] = ny * h
        }
        var totalArcLen = 0f
        for (i in 0 until lutSize) {
            val iPrev = (i - 1).coerceAtLeast(0)
            val iNext = (i + 1).coerceAtMost(lutSize - 1)
            val dx = curvePxX[iNext] - curvePxX[iPrev]
            val dy = curvePxY[iNext] - curvePxY[iPrev]
            val len = hypot(dx, dy).coerceAtLeast(0.001f)
            tanX[i] = dx / len
            tanY[i] = dy / len
            if (i > 0) {
                totalArcLen += hypot(curvePxX[i] - curvePxX[i - 1], curvePxY[i] - curvePxY[i - 1])
            }
        }
        val safeArcLen = totalArcLen.coerceAtLeast(16f)

        val p0x = curvePxX.first()
        val p0y = curvePxY.first()
        val pEndX = curvePxX.last()
        val pEndY = curvePxY.last()
        val axisDx = pEndX - p0x
        val axisDy = pEndY - p0y
        val axisLenSq = (axisDx * axisDx + axisDy * axisDy).coerceAtLeast(1f)

        val samples = (speed * 0.4f).roundToInt().coerceIn(8, 40)
        // Fraction of curve arc length traversed by `speed` pixels
        val uSpan = (speed / safeArcLen).coerceIn(0.08f, 0.95f)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                // Project pixel onto curve span uBase in [0, 1]
                val uBase = (((x - p0x) * axisDx + (y - p0y) * axisDy) / axisLenSq).coerceIn(0f, 1f)
                val baseIdx = (uBase * (lutSize - 1)).roundToInt().coerceIn(0, lutSize - 1)
                val baseCx = curvePxX[baseIdx]
                val baseCy = curvePxY[baseIdx]

                var sr = 0f; var sg = 0f; var sb = 0f; var sa = 0f
                for (i in 0 until samples) {
                    val t = if (forwardOnly) {
                        -(i.toFloat() / (samples - 1).coerceAtLeast(1))
                    } else {
                        (i.toFloat() / (samples - 1).coerceAtLeast(1)) - 0.5f
                    }
                    val uSample = (uBase + t * uSpan).coerceIn(0f, 1f)
                    val lutIdx = (uSample * (lutSize - 1)).roundToInt().coerceIn(0, lutSize - 1)

                    // Blend between curved spline displacement (C(uSample) - C(uBase)) and local tangent
                    val curveDispX = (curvePxX[lutIdx] - baseCx) * (speed / ( safeArcLen * uSpan ).coerceAtLeast(1f))
                    val curveDispY = (curvePxY[lutIdx] - baseCy) * (speed / ( safeArcLen * uSpan ).coerceAtLeast(1f))
                    val tanDispX = tanX[lutIdx] * speed * t
                    val tanDispY = tanY[lutIdx] * speed * t
                    val vx = curveDispX * 0.65f + tanDispX * 0.35f
                    val vy = curveDispY * 0.65f + tanDispY * 0.35f

                    val sx = (x + vx).roundToInt()
                    val sy = (y + vy).roundToInt()
                    if (sx in 0 until w && sy in 0 until h) {
                        val px = inPx[sy * w + sx]
                        val a = ((px ushr 24) and 0xFF) / 255f
                        if (a > 0f) {
                            sr += ((px shr 16) and 0xFF) * a
                            sg += ((px shr 8) and 0xFF) * a
                            sb += (px and 0xFF) * a
                            sa += a
                        }
                    }
                }
                if (sa > 0.001f) {
                    val outA = ((sa / samples) * 255f).roundToInt().coerceIn(0, 255)
                    val invA = 1f / sa
                    outPx[row + x] = (outA shl 24) or ColorAdjustEffectsPack.packRgb(
                        (sr * invA).roundToInt().coerceIn(0, 255),
                        (sg * invA).roundToInt().coerceIn(0, 255),
                        (sb * invA).roundToInt().coerceIn(0, 255)
                    )
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyBlockAverageBlur(src: Bitmap, blocks: Int, mix: Float): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val bw = (w / blocks).coerceAtLeast(1)
        val bh = (h / blocks).coerceAtLeast(1)

        for (by in 0..blocks) {
            val y0 = by * bh
            val y1 = min(h, y0 + bh)
            if (y0 >= y1) continue
            for (bx in 0..blocks) {
                val x0 = bx * bw
                val x1 = min(w, x0 + bw)
                if (x0 >= x1) continue
                var sr = 0L; var sg = 0L; var sb = 0L; var cnt = 0
                for (y in y0 until y1) {
                    val rOff = y * w
                    for (x in x0 until x1) {
                        val px = inPx[rOff + x]
                        if (((px ushr 24) and 0xFF) > 0) {
                            sr += (px shr 16) and 0xFF
                            sg += (px shr 8) and 0xFF
                            sb += px and 0xFF
                            cnt++
                        }
                    }
                }
                val mr = if (cnt > 0) (sr / cnt).toInt() else 0
                val mg = if (cnt > 0) (sg / cnt).toInt() else 0
                val mb = if (cnt > 0) (sb / cnt).toInt() else 0
                for (y in y0 until y1) {
                    val rOff = y * w
                    for (x in x0 until x1) {
                        val px = inPx[rOff + x]
                        val a = (px ushr 24) and 0xFF
                        if (a == 0) continue
                        val r = (px shr 16) and 0xFF
                        val g = (px shr 8) and 0xFF
                        val b = px and 0xFF
                        outPx[rOff + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                            (r + (mr - r) * mix).roundToInt().coerceIn(0, 255),
                            (g + (mg - g) * mix).roundToInt().coerceIn(0, 255),
                            (b + (mb - b) * mix).roundToInt().coerceIn(0, 255)
                        )
                    }
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyChromaticAberration(src: Bitmap, shift: Float, angleRad: Double, radialOnly: Boolean): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val cosA = cos(angleRad).toFloat()
        val sinA = sin(angleRad).toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val invDiag = 1f / hypot(cx, cy).coerceAtLeast(1f)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val basePx = inPx[row + x]
                val a = (basePx ushr 24) and 0xFF
                if (a == 0) continue

                val factor = if (radialOnly) hypot(x - cx, y - cy) * invDiag else 1f
                val dx = (cosA * shift * factor).roundToInt()
                val dy = (sinA * shift * factor).roundToInt()

                val pR = inPx[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                val pB = inPx[(y - dy).coerceIn(0, h - 1) * w + (x - dx).coerceIn(0, w - 1)]
                val r = if (((pR ushr 24) and 0xFF) > 0) (pR shr 16) and 0xFF else (basePx shr 16) and 0xFF
                val g = (basePx shr 8) and 0xFF
                val b = if (((pB ushr 24) and 0xFF) > 0) pB and 0xFF else basePx and 0xFF
                outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(r, g, b)
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyGlitchScanlineTear(
        src: Bitmap,
        maxShift: Float,
        sliceCount: Int,
        rgbSplit: Int,
        scanlineDarkness: Float
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val sliceHeight = (h / sliceCount.coerceAtLeast(1)).coerceAtLeast(2)

        for (y in 0 until h) {
            val row = y * w
            val band = y / sliceHeight
            val hash = sin(band * 12.9898f + 78.233f) * 43758.5453f
            val rand = hash - kotlin.math.floor(hash)
            val tearDx = if (rand > 0.42f) ((rand - 0.65f) * 2.5f * maxShift).roundToInt() else 0
            val scanMult = if (y % 3 == 0) 1f - scanlineDarkness * 0.45f else 1f

            for (x in 0 until w) {
                val sxG = (x + tearDx).coerceIn(0, w - 1)
                val sxR = (sxG + rgbSplit).coerceIn(0, w - 1)
                val sxB = (sxG - rgbSplit).coerceIn(0, w - 1)

                val pG = inPx[row + sxG]
                val a = (pG ushr 24) and 0xFF
                if (a == 0) continue

                val pR = inPx[row + sxR]
                val pB = inPx[row + sxB]
                val r = (((if (((pR ushr 24) and 0xFF) > 0) (pR shr 16) and 0xFF else (pG shr 16) and 0xFF) * scanMult)).roundToInt().coerceIn(0, 255)
                val g = (((pG shr 8) and 0xFF) * scanMult).roundToInt().coerceIn(0, 255)
                val b = (((if (((pB ushr 24) and 0xFF) > 0) pB and 0xFF else pG and 0xFF) * scanMult)).roundToInt().coerceIn(0, 255)
                outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(r, g, b)
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyHdrBloomGlow(src: Bitmap, intensity: Float, threshold: Int, radius: Int, tintColor: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val brightBmp = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        val brightPx = IntArray(w * h)
        val tR = ((tintColor shr 16) and 0xFF) / 255f
        val tG = ((tintColor shr 8) and 0xFF) / 255f
        val tB = (tintColor and 0xFF) / 255f

        for (i in inPx.indices) {
            val px = inPx[i]
            val a = (px ushr 24) and 0xFF
            if (a == 0) continue
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val luma = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt()
            val gain = ((luma - threshold).coerceAtLeast(24) / 255f)
            brightPx[i] = (a shl 24) or ColorAdjustEffectsPack.packRgb(
                (r * gain * tR).roundToInt().coerceIn(0, 255),
                (g * gain * tG).roundToInt().coerceIn(0, 255),
                (b * gain * tB).roundToInt().coerceIn(0, 255)
            )
        }
        brightBmp.setPixels(brightPx, 0, w, 0, 0, w, h)
        val blurredBloom = applySeparableGaussianBlur(brightBmp, radius, false)
        TexturePool.releaseBitmap(brightBmp)

        val bloomPx = IntArray(w * h)
        blurredBloom.getPixels(bloomPx, 0, w, 0, 0, w, h)
        TexturePool.releaseBitmap(blurredBloom)

        val outPx = IntArray(w * h)
        for (i in inPx.indices) {
            val orig = inPx[i]
            val a = (orig ushr 24) and 0xFF
            if (a == 0) continue
            val bl = bloomPx[i]
            val r = ((orig shr 16) and 0xFF) + (((bl shr 16) and 0xFF) * intensity).roundToInt()
            val g = ((orig shr 8) and 0xFF) + (((bl shr 8) and 0xFF) * intensity).roundToInt()
            val b = (orig and 0xFF) + ((bl and 0xFF) * intensity).roundToInt()
            outPx[i] = (a shl 24) or ColorAdjustEffectsPack.packRgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyCrossStarburstFilter(
        src: Bitmap,
        axesCount: Int,
        rayLength: Int,
        threshold: Int,
        angleDeg: Float,
        tintColor: Int,
        opacity: Float
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val tR = (tintColor shr 16) and 0xFF
        val tG = (tintColor shr 8) and 0xFF
        val tB = tintColor and 0xFF
        val dirs = Array(axesCount) { i ->
            val rad = Math.toRadians((angleDeg + i * (180f / axesCount)).toDouble())
            cos(rad).toFloat() to sin(rad).toFloat()
        }
        val step = max(1, rayLength / 10)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val base = inPx[row + x]
                val a = (base ushr 24) and 0xFF
                if (a == 0) continue

                var streakAcc = 0f
                for ((dx, dy) in dirs) {
                    for (d in -rayLength..rayLength step step) {
                        val sx = (x + (dx * d).roundToInt()).coerceIn(0, w - 1)
                        val sy = (y + (dy * d).roundToInt()).coerceIn(0, h - 1)
                        val sp = inPx[sy * w + sx]
                        val luma = (0.299f * ((sp shr 16) and 0xFF) + 0.587f * ((sp shr 8) and 0xFF) + 0.114f * (sp and 0xFF)).roundToInt()
                        if (luma >= threshold) {
                            val falloff = 1f - abs(d).toFloat() / rayLength.toFloat()
                            streakAcc += ((luma - threshold) / 128f) * falloff
                        }
                    }
                }
                val glow = (streakAcc * 0.25f * opacity).coerceIn(0f, 1f)
                val r = ((base shr 16) and 0xFF) + (tR * glow).roundToInt()
                val g = ((base shr 8) and 0xFF) + (tG * glow).roundToInt()
                val b = (base and 0xFF) + (tB * glow).roundToInt()
                outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyWaterdropLensRefraction(
        src: Bitmap,
        cxNorm: Float,
        cyNorm: Float,
        dropRadNorm: Float,
        refraction: Float,
        specular: Float
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val cx = w * cxNorm
        val cy = h * cyNorm
        val dropR = (min(w, h) * 0.5f * dropRadNorm).coerceAtLeast(8f)

        for (y in 0 until h) {
            val row = y * w
            val dy = y - cy
            for (x in 0 until w) {
                val orig = inPx[row + x]
                val a = (orig ushr 24) and 0xFF
                if (a == 0) continue

                val dx = x - cx
                val dist = hypot(dx, dy)
                if (dist < dropR) {
                    val normD = dist / dropR
                    val z = sqrt((1f - normD * normD).coerceAtLeast(0f))
                    val scale = 1f - refraction * z * 0.55f
                    val sx = (cx + dx * scale).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + dy * scale).roundToInt().coerceIn(0, h - 1)
                    val sp = inPx[sy * w + sx]
                    val glint = max(0f, ((-dx / dropR) * 0.6f + (-dy / dropR) * 0.6f + z * 0.5f)).pow(8f) * specular * 180f
                    val rimShadow = if (normD > 0.88f) (normD - 0.88f) * 450f else 0f
                    val r = (((sp shr 16) and 0xFF) + glint - rimShadow).roundToInt().coerceIn(0, 255)
                    val g = (((sp shr 8) and 0xFF) + glint - rimShadow).roundToInt().coerceIn(0, 255)
                    val b = ((sp and 0xFF) + glint * 1.05f - rimShadow).roundToInt().coerceIn(0, 255)
                    outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(r, g, b)
                } else {
                    outPx[row + x] = orig
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    internal fun applyDirectionalEmboss(
        src: Bitmap,
        angleRad: Double,
        heightPx: Int,
        amount: Float,
        preserveColor: Boolean
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val ox = (cos(angleRad) * heightPx).roundToInt().coerceIn(-12, 12)
        val oy = (sin(angleRad) * heightPx).roundToInt().coerceIn(-12, 12)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val px = inPx[row + x]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue

                val p1 = inPx[(y - oy).coerceIn(0, h - 1) * w + (x - ox).coerceIn(0, w - 1)]
                val p2 = inPx[(y + oy).coerceIn(0, h - 1) * w + (x + ox).coerceIn(0, w - 1)]
                val dr = (((p1 shr 16) and 0xFF) - ((p2 shr 16) and 0xFF)) * amount
                val dg = (((p1 shr 8) and 0xFF) - ((p2 shr 8) and 0xFF)) * amount
                val db = ((p1 and 0xFF) - (p2 and 0xFF)) * amount

                if (preserveColor) {
                    val r = (((px shr 16) and 0xFF) + dr).roundToInt().coerceIn(0, 255)
                    val g = (((px shr 8) and 0xFF) + dg).roundToInt().coerceIn(0, 255)
                    val b = ((px and 0xFF) + db).roundToInt().coerceIn(0, 255)
                    outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(r, g, b)
                } else {
                    val relief = (128f + (dr + dg + db) / 3f).roundToInt().coerceIn(0, 255)
                    outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(relief, relief, relief)
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyAnamorphicLensFlare(
        src: Bitmap,
        fxXNorm: Float,
        fxYNorm: Float,
        brightness: Float,
        lensType: Int,
        tintColor: Int
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val sunX = w * fxXNorm
        val sunY = h * fxYNorm
        val maxD = hypot(w.toDouble(), h.toDouble()).toFloat() * 0.45f
        val tR = (tintColor shr 16) and 0xFF
        val tG = (tintColor shr 8) and 0xFF
        val tB = tintColor and 0xFF

        for (y in 0 until h) {
            val row = y * w
            val dy = (y - sunY) / maxD.coerceAtLeast(1f)
            for (x in 0 until w) {
                val px = inPx[row + x]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue

                val dx = (x - sunX) / maxD.coerceAtLeast(1f)
                val dist = hypot(dx, dy)
                val core = exp(-dist * dist * 16f) * 220f * brightness
                val halo = exp(-abs(dist - 0.35f) * 28f) * 75f * brightness
                val streak = if (lensType == 1) {
                    exp(-abs(dy) * 42f) * exp(-abs(dx) * 2.5f) * 185f * brightness
                } else {
                    exp(-abs(dx - dy) * 32f) * exp(-dist * 4f) * 110f * brightness
                }

                val r = ((px shr 16) and 0xFF) + (core + (halo + streak) * (tR / 255f)).roundToInt()
                val g = ((px shr 8) and 0xFF) + (core + (halo + streak) * (tG / 255f)).roundToInt()
                val b = (px and 0xFF) + (core + (halo + streak) * (tB / 255f)).roundToInt()
                outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyStudioLightingShader(
        src: Bitmap,
        lightType: Int,
        lxNorm: Float,
        lyNorm: Float,
        coneRadius: Float,
        intensity: Float,
        ambient: Float,
        lightColor: Int
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val inPx = IntArray(w * h)
        val outPx = IntArray(w * h)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val lx = w * lxNorm
        val ly = h * lyNorm
        val maxR = hypot(w.toDouble(), h.toDouble()).toFloat() * coneRadius
        val lR = ((lightColor shr 16) and 0xFF) / 255f
        val lG = ((lightColor shr 8) and 0xFF) / 255f
        val lB = (lightColor and 0xFF) / 255f

        for (y in 0 until h) {
            val row = y * w
            val dy = y - ly
            for (x in 0 until w) {
                val px = inPx[row + x]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue

                val dx = x - lx
                val d = hypot(dx, dy) / maxR.coerceAtLeast(1f)
                val atten = when (lightType) {
                    1 -> 1f / (1f + d * d * 2.5f)
                    2 -> (1f - (dx + dy) / (w + h).toFloat()).coerceIn(0.1f, 1.5f)
                    else -> (1f - d).coerceIn(0f, 1f).pow(1.6f)
                }
                val r = (((px shr 16) and 0xFF) * (ambient + atten * intensity * lR)).roundToInt().coerceIn(0, 255)
                val g = (((px shr 8) and 0xFF) * (ambient + atten * intensity * lG)).roundToInt().coerceIn(0, 255)
                val b = ((px and 0xFF) * (ambient + atten * intensity * lB)).roundToInt().coerceIn(0, 255)
                outPx[row + x] = (a shl 24) or ColorAdjustEffectsPack.packRgb(r, g, b)
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun lerpPixelPreserveAlpha(p1: Int, p2: Int, t: Float): Int {
        val a1 = ((p1 ushr 24) and 0xFF) / 255f
        val a2 = ((p2 ushr 24) and 0xFF) / 255f
        val outAFloat = a1 + (a2 - a1) * t
        if (outAFloat <= 0.001f) return 0
        val r1 = ((p1 shr 16) and 0xFF) * a1; val g1 = ((p1 shr 8) and 0xFF) * a1; val b1 = (p1 and 0xFF) * a1
        val r2 = ((p2 shr 16) and 0xFF) * a2; val g2 = ((p2 shr 8) and 0xFF) * a2; val b2 = (p2 and 0xFF) * a2
        val invA = 1f / outAFloat
        val outA = (outAFloat * 255f).roundToInt().coerceIn(0, 255)
        return (outA shl 24) or ColorAdjustEffectsPack.packRgb(
            ((r1 + (r2 - r1) * t) * invA).roundToInt().coerceIn(0, 255),
            ((g1 + (g2 - g1) * t) * invA).roundToInt().coerceIn(0, 255),
            ((b1 + (b2 - b1) * t) * invA).roundToInt().coerceIn(0, 255)
        )
    }
}
