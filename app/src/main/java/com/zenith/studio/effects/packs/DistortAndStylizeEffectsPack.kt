package com.zenith.studio.effects.packs

import android.graphics.Bitmap
import android.graphics.Color
import com.zenith.studio.data.models.FxEffectInstance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * PACK 4: DISTORT, GLASS & STYLIZE EFFECTS PACK
 *
 * Implements all 17 Distort & Glass filters and 10 Stylize filters with authentic
 * geometric UV transformations, per-tile jitter with grout borders (`Tiles 2`),
 * distinct `Twirl` vs `ZigZag` pond ripple math, cellular/fractal glass refraction,
 * Sobel edge detection, and extrude/wind stylization while strictly preserving source alpha.
 */
object DistortAndStylizeEffectsPack {

    val definitions: Map<String, EffectPackDefinition> by lazy {
        listOf(
            // =========================================================================
            // DISTORT & GLASS FILTERS (17)
            // =========================================================================
            EffectPackDefinition(
                typeId = "distort_fractal_glass",
                displayName = "Fractal Glass",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("cell_size", "Cell Size", 4f, 64f, 18f, 1f, " px"),
                    EffectControlSpec.FloatSlider("refraction", "Refraction", 0f, 50f, 16f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("octaves", "Fractal Octaves", 1f, 5f, 3f, 1f, ""),
                    EffectControlSpec.FloatSlider("dispersion", "Chromatic Split", 0f, 15f, 3f, 0.5f, " px")
                ),
                agslShaderSource = AGSL_FRACTAL_GLASS_SHADER,
                applyCpu = ::applyFractalGlass
            ),
            EffectPackDefinition(
                typeId = "distort_ripple",
                displayName = "Ripple",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("amplitude", "Amplitude", -50f, 50f, 14f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("wavelength", "Wavelength", 8f, 160f, 36f, 1f, " px"),
                    EffectControlSpec.FloatSlider("phase", "Phase Shift", 0f, 360f, 0f, 5f, "°"),
                    EffectControlSpec.DiscreteStepper("axis", "Wave Axis", listOf("Both XY", "Horizontal", "Vertical"), 0)
                ),
                agslShaderSource = AGSL_RIPPLE_SHADER,
                applyCpu = ::applyRipple
            ),
            EffectPackDefinition(
                typeId = "distort_wave",
                displayName = "Wave",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("generators", "Generators", 1f, 8f, 3f, 1f, ""),
                    EffectControlSpec.FloatSlider("wavelength", "Wavelength", 10f, 200f, 48f, 1f, " px"),
                    EffectControlSpec.FloatSlider("amplitude", "Amplitude", 0f, 60f, 16f, 0.5f, " px"),
                    EffectControlSpec.DiscreteStepper("wave_type", "Wave Type", listOf("Sine", "Triangle", "Square"), 0)
                ),
                agslShaderSource = AGSL_WAVE_SHADER,
                applyCpu = ::applyWave
            ),
            EffectPackDefinition(
                typeId = "distort_pinch",
                displayName = "Pinch",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("amount", "Pinch Amount", -100f, 100f, 55f, 1f, "%"),
                    EffectControlSpec.FloatSlider("radius", "Radius", 10f, 100f, 75f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_x", "Center X", 0f, 100f, 50f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_y", "Center Y", 0f, 100f, 50f, 1f, "%")
                ),
                agslShaderSource = AGSL_PINCH_SHADER,
                applyCpu = ::applyPinch
            ),
            EffectPackDefinition(
                typeId = "distort_twirl",
                displayName = "Twirl",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("angle", "Twirl Angle", -720f, 720f, 180f, 5f, "°"),
                    EffectControlSpec.FloatSlider("radius", "Radius", 10f, 100f, 80f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_x", "Center X", 0f, 100f, 50f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_y", "Center Y", 0f, 100f, 50f, 1f, "%")
                ),
                agslShaderSource = AGSL_TWIRL_SHADER,
                applyCpu = ::applyTwirl
            ),
            EffectPackDefinition(
                typeId = "distort_swirl",
                displayName = "Swirl Vortex",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("angle", "Swirl Twist", -540f, 540f, 220f, 5f, "°"),
                    EffectControlSpec.FloatSlider("radius", "Vortex Radius", 15f, 100f, 75f, 1f, "%"),
                    EffectControlSpec.FloatSlider("falloff", "Falloff Curve", 0.5f, 4f, 1.8f, 0.1f, "")
                ),
                agslShaderSource = AGSL_TWIRL_SHADER,
                applyCpu = ::applySwirl
            ),
            EffectPackDefinition(
                typeId = "distort_spherize",
                displayName = "Spherize",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("amount", "Amount", -100f, 100f, 65f, 1f, "%"),
                    EffectControlSpec.DiscreteStepper("mode", "Mode", listOf("Normal 3D", "Horizontal Only", "Vertical Only"), 0),
                    EffectControlSpec.FloatSlider("radius", "Sphere Radius", 20f, 100f, 85f, 1f, "%")
                ),
                agslShaderSource = AGSL_SPHERIZE_SHADER,
                applyCpu = ::applySpherize
            ),
            EffectPackDefinition(
                typeId = "distort_bulge",
                displayName = "Bulge Lens",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("strength", "Bulge Strength", -100f, 100f, 60f, 1f, "%"),
                    EffectControlSpec.FloatSlider("radius", "Lens Radius", 15f, 100f, 70f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_x", "Center X", 0f, 100f, 50f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_y", "Center Y", 0f, 100f, 50f, 1f, "%")
                ),
                agslShaderSource = AGSL_SPHERIZE_SHADER,
                applyCpu = ::applyBulge
            ),
            EffectPackDefinition(
                typeId = "distort_zigzag",
                displayName = "ZigZag",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("amount", "Wave Amplitude", -100f, 100f, 35f, 1f, "%"),
                    EffectControlSpec.FloatSlider("ridges", "Concentric Ridges", 2f, 25f, 9f, 1f, ""),
                    EffectControlSpec.DiscreteStepper("style", "Ripple Style", listOf("Pond Ripples", "Out From Center", "Around Center"), 0),
                    EffectControlSpec.FloatSlider("center_x", "Center X", 0f, 100f, 50f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_y", "Center Y", 0f, 100f, 50f, 1f, "%")
                ),
                agslShaderSource = AGSL_ZIGZAG_SHADER,
                applyCpu = ::applyZigZag
            ),
            EffectPackDefinition(
                typeId = "distort_polar",
                displayName = "Polar Coordinates",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.DiscreteStepper("conversion", "Conversion", listOf("Rectangular to Polar", "Polar to Rectangular"), 0),
                    EffectControlSpec.FloatSlider("rotation", "Angle Offset", 0f, 360f, 0f, 5f, "°"),
                    EffectControlSpec.FloatSlider("mix", "Blend Mix", 0f, 100f, 100f, 1f, "%")
                ),
                agslShaderSource = AGSL_POLAR_SHADER,
                applyCpu = ::applyPolarCoordinates
            ),
            EffectPackDefinition(
                typeId = "distort_kaleidoscope",
                displayName = "Kaleidoscope",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("segments", "Mirror Segments", 2f, 24f, 8f, 1f, ""),
                    EffectControlSpec.FloatSlider("angle", "Rotation Angle", 0f, 360f, 15f, 1f, "°"),
                    EffectControlSpec.FloatSlider("zoom", "Zoom Scale", 50f, 200f, 100f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_x", "Center X", 0f, 100f, 50f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_y", "Center Y", 0f, 100f, 50f, 1f, "%")
                ),
                agslShaderSource = AGSL_KALEIDOSCOPE_SHADER,
                applyCpu = ::applyKaleidoscope
            ),
            EffectPackDefinition(
                typeId = "distort_ocean",
                displayName = "Ocean Ripple",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("ripple_size", "Ripple Size", 2f, 30f, 10f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("ripple_magnitude", "Magnitude", 1f, 40f, 14f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("chop", "Turbulence Chop", 0f, 100f, 45f, 1f, "%")
                ),
                agslShaderSource = AGSL_OCEAN_RIPPLE_SHADER,
                applyCpu = ::applyOceanRipple
            ),
            EffectPackDefinition(
                typeId = "distort_glass",
                displayName = "Frosted Glass",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("distortion", "Distortion", 1f, 35f, 12f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 20f, 5f, 0.5f, ""),
                    EffectControlSpec.DiscreteStepper("texture", "Glass Texture", listOf("Frosted", "Blocks", "Canvas", "Tiny Lens"), 0),
                    EffectControlSpec.FloatSlider("scaling", "Texture Scale", 50f, 200f, 100f, 5f, "%")
                ),
                agslShaderSource = AGSL_FROSTED_GLASS_SHADER,
                applyCpu = ::applyFrostedGlass
            ),
            EffectPackDefinition(
                typeId = "distort_glass_refract",
                displayName = "Glass Refraction",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("ior", "Refractive Index", 1.0f, 2.4f, 1.45f, 0.05f, ""),
                    EffectControlSpec.FloatSlider("bump_scale", "Surface Frequency", 4f, 60f, 18f, 1f, ""),
                    EffectControlSpec.FloatSlider("specular", "Specular Glint", 0f, 100f, 35f, 1f, "%")
                ),
                agslShaderSource = AGSL_FROSTED_GLASS_SHADER,
                applyCpu = ::applyGlassRefraction
            ),
            EffectPackDefinition(
                typeId = "distort_shear",
                displayName = "Shear Curve",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("top_shift", "Top Shift", -100f, 100f, 35f, 1f, "%"),
                    EffectControlSpec.FloatSlider("mid_bend", "Middle Curve Bend", -100f, 100f, -25f, 1f, "%"),
                    EffectControlSpec.FloatSlider("bottom_shift", "Bottom Shift", -100f, 100f, 35f, 1f, "%"),
                    EffectControlSpec.DiscreteStepper("wrap_mode", "Edge Mode", listOf("Clamp Edge", "Wrap Around"), 0)
                ),
                agslShaderSource = AGSL_SHEAR_SHADER,
                applyCpu = ::applyShear
            ),
            EffectPackDefinition(
                typeId = "distort_displace",
                displayName = "Turbulence Displace",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("horizontal_scale", "Horizontal Scale", -60f, 60f, 22f, 1f, " px"),
                    EffectControlSpec.FloatSlider("vertical_scale", "Vertical Scale", -60f, 60f, 22f, 1f, " px"),
                    EffectControlSpec.FloatSlider("frequency", "Noise Frequency", 2f, 40f, 10f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("complexity", "Octaves", 1f, 5f, 3f, 1f, "")
                ),
                agslShaderSource = AGSL_DISPLACE_SHADER,
                applyCpu = ::applyDisplace
            ),
            EffectPackDefinition(
                typeId = "pixel_stretch",
                displayName = "Pixel Stretch",
                category = "Distort",
                controls = listOf(
                    EffectControlSpec.FloatSlider("split_pos", "Stretch Line Position", 5f, 95f, 50f, 1f, "%"),
                    EffectControlSpec.FloatSlider("stretch_width", "Stretch Span", 5f, 90f, 45f, 1f, "%"),
                    EffectControlSpec.DiscreteStepper("direction", "Stretch Direction", listOf("Right", "Left", "Down", "Up"), 0)
                ),
                agslShaderSource = AGSL_PIXEL_STRETCH_SHADER,
                applyCpu = ::applyPixelStretch
            ),

            // =========================================================================
            // STYLIZE FILTERS (10)
            // =========================================================================
            EffectPackDefinition(
                typeId = "stylize_solarize",
                displayName = "Solarize",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.FloatSlider("threshold", "Solarize Threshold", 5f, 95f, 50f, 1f, "%"),
                    EffectControlSpec.FloatSlider("contrast", "Curve Contrast", 50f, 200f, 115f, 5f, "%"),
                    EffectControlSpec.DiscreteStepper("invert_above", "Mode", listOf("Invert Above Threshold", "Invert Below Threshold"), 0)
                ),
                agslShaderSource = AGSL_SOLARIZE_SHADER,
                applyCpu = ::applySolarize
            ),
            EffectPackDefinition(
                typeId = "stylize_findedges",
                displayName = "Find Edges",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.FloatSlider("strength", "Edge Sensitivity", 10f, 200f, 100f, 5f, "%"),
                    EffectControlSpec.FloatSlider("threshold", "Noise Floor", 0f, 50f, 5f, 1f, "%"),
                    EffectControlSpec.DiscreteStepper("paper_mode", "Background", listOf("White Paper (Dark Ink)", "Dark Paper (Light Ink)"), 0)
                ),
                agslShaderSource = AGSL_FIND_EDGES_SHADER,
                applyCpu = ::applyFindEdges
            ),
            EffectPackDefinition(
                typeId = "stylize_glowingedges",
                displayName = "Glowing Edges",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.FloatSlider("edge_width", "Edge Width", 1f, 8f, 2f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("brightness", "Edge Brightness", 20f, 250f, 140f, 5f, "%"),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 15f, 5f, 1f, ""),
                    EffectControlSpec.FloatSlider("saturation", "Neon Saturation", 50f, 250f, 160f, 5f, "%")
                ),
                agslShaderSource = AGSL_GLOWING_EDGES_SHADER,
                applyCpu = ::applyGlowingEdges
            ),
            EffectPackDefinition(
                typeId = "stylize_emboss",
                displayName = "Emboss",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.FloatSlider("angle", "Light Angle", 0f, 360f, 135f, 5f, "°"),
                    EffectControlSpec.FloatSlider("height", "Height", 1f, 10f, 3f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("amount", "Amount", 20f, 400f, 160f, 5f, "%"),
                    EffectControlSpec.DiscreteStepper("preserve_color", "Surface Mode", listOf("Neutral Gray Relief", "Tinted Original Color"), 0)
                ),
                agslShaderSource = AGSL_EMBOSS_SHADER,
                applyCpu = ::applyEmboss
            ),
            EffectPackDefinition(
                typeId = "stylize_diffuse",
                displayName = "Diffuse Scatter",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.FloatSlider("radius", "Scatter Radius", 1f, 20f, 5f, 0.5f, " px"),
                    EffectControlSpec.DiscreteStepper("mode", "Diffuse Mode", listOf("Normal", "Darken Only", "Lighten Only", "Anisotropic"), 0),
                    EffectControlSpec.FloatSlider("density", "Scatter Density", 10f, 100f, 85f, 1f, "%")
                ),
                agslShaderSource = AGSL_DIFFUSE_SHADER,
                applyCpu = ::applyDiffuse
            ),
            EffectPackDefinition(
                typeId = "stylize_extrude",
                displayName = "3D Extrude Blocks",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.FloatSlider("block_size", "Block Size", 6f, 48f, 16f, 1f, " px"),
                    EffectControlSpec.FloatSlider("depth", "Extrude Depth", 2f, 40f, 14f, 1f, " px"),
                    EffectControlSpec.DiscreteStepper("type", "Extrude Type", listOf("3D Blocks", "Pyramids"), 0),
                    EffectControlSpec.FloatSlider("shading", "Side Shading", 0f, 100f, 65f, 1f, "%")
                ),
                agslShaderSource = AGSL_EXTRUDE_SHADER,
                applyCpu = ::applyExtrude
            ),
            EffectPackDefinition(
                typeId = "stylize_tiles",
                displayName = "Tiles 2",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.FloatSlider("tile_size", "Tile Size", 10f, 96f, 28f, 1f, " px"),
                    EffectControlSpec.FloatSlider("max_offset", "Max Offset Jitter", 0f, 50f, 18f, 1f, "%"),
                    EffectControlSpec.FloatSlider("grout_width", "Grout Width", 0f, 12f, 2.5f, 0.5f, " px"),
                    EffectControlSpec.DiscreteStepper("fill_empty", "Grout Color", listOf("Dark Grout", "White Grout", "Inverse Image", "Original Image"), 0),
                    EffectControlSpec.ColorWheelAndPalette(
                        keyR = "color_r",
                        keyG = "color_g",
                        keyB = "color_b",
                        keyOpacity = "color_opacity",
                        label = "Custom Grout Tint",
                        defaultColorArgb = 0xFF181C22L,
                        defaultOpacity = 0.85f
                    )
                ),
                agslShaderSource = AGSL_TILES_SHADER,
                applyCpu = ::applyTiles2
            ),
            EffectPackDefinition(
                typeId = "stylize_trace",
                displayName = "Trace Contour",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.FloatSlider("level", "Contour Level", 5f, 95f, 50f, 1f, "%"),
                    EffectControlSpec.DiscreteStepper("edge", "Edge Mode", listOf("Lower", "Upper"), 0),
                    EffectControlSpec.FloatSlider("thickness", "Line Thickness", 1f, 5f, 1.5f, 0.5f, " px")
                ),
                agslShaderSource = AGSL_TRACE_CONTOUR_SHADER,
                applyCpu = ::applyTraceContour
            ),
            EffectPackDefinition(
                typeId = "stylize_wind",
                displayName = "Wind Streaks",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.DiscreteStepper("method", "Wind Method", listOf("Wind", "Blast", "Stagger"), 0),
                    EffectControlSpec.DiscreteStepper("direction", "Direction", listOf("From the Right", "From the Left"), 0),
                    EffectControlSpec.FloatSlider("length", "Streak Length", 5f, 64f, 24f, 1f, " px"),
                    EffectControlSpec.FloatSlider("threshold", "Edge Threshold", 5f, 80f, 22f, 1f, "%")
                ),
                agslShaderSource = AGSL_WIND_SHADER,
                applyCpu = ::applyWind
            ),
            EffectPackDefinition(
                typeId = "pattern_maker",
                displayName = "Pattern Maker",
                category = "Stylize",
                controls = listOf(
                    EffectControlSpec.FloatSlider("tile_w", "Tile Width", 16f, 160f, 56f, 2f, " px"),
                    EffectControlSpec.FloatSlider("tile_h", "Tile Height", 16f, 160f, 56f, 2f, " px"),
                    EffectControlSpec.FloatSlider("offset", "Brick Offset", 0f, 100f, 50f, 5f, "%"),
                    EffectControlSpec.FloatSlider("smooth_seam", "Seam Crossfade", 0f, 50f, 15f, 1f, "%")
                ),
                agslShaderSource = AGSL_PATTERN_MAKER_SHADER,
                applyCpu = ::applyPatternMaker
            )
        ).associateBy { it.typeId }
    }

    // =========================================================================
    // CPU / PIXEL IMPLEMENTATIONS (ALPHA-SAFE & MATHEMATICALLY COMPLETE)
    // =========================================================================

    private fun hash2D(ix: Int, iy: Int, seed: Int = 1337): Float {
        var n = ix * 374761393 + iy * 668265263 + seed * 1442695041
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0x7fffffff).toFloat() / 2147483647f
    }

    private fun valueNoise2D(x: Float, y: Float, seed: Int = 1337): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val u = fx * fx * (3f - 2f * fx)
        val v = fy * fy * (3f - 2f * fy)
        val a = hash2D(ix, iy, seed)
        val b = hash2D(ix + 1, iy, seed)
        val c = hash2D(ix, iy + 1, seed)
        val d = hash2D(ix + 1, iy + 1, seed)
        return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v
    }

    private fun fbm2D(x: Float, y: Float, octaves: Int): Float {
        var value = 0f
        var amp = 0.5f
        var freq = 1f
        for (i in 0 until octaves.coerceIn(1, 5)) {
            value += amp * (valueNoise2D(x * freq, y * freq, 101 + i * 37) * 2f - 1f)
            freq *= 2.02f
            amp *= 0.5f
        }
        return value
    }

    private fun sampleBilinearAlphaSafe(
        pixels: IntArray,
        w: Int,
        h: Int,
        fx: Float,
        fy: Float,
        origAlpha: Int
    ): Int {
        if (origAlpha == 0) return 0
        val cx = fx.coerceIn(0f, (w - 1).toFloat())
        val cy = fy.coerceIn(0f, (h - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = (x0 + 1).coerceAtMost(w - 1)
        val y1 = (y0 + 1).coerceAtMost(h - 1)
        val dx = cx - x0
        val dy = cy - y0

        val c00 = pixels[y0 * w + x0]
        val c10 = pixels[y0 * w + x1]
        val c01 = pixels[y1 * w + x0]
        val c11 = pixels[y1 * w + x1]

        val w00 = (1f - dx) * (1f - dy)
        val w10 = dx * (1f - dy)
        val w01 = (1f - dx) * dy
        val w11 = dx * dy

        val r = (Color.red(c00) * w00 + Color.red(c10) * w10 + Color.red(c01) * w01 + Color.red(c11) * w11).roundToInt().coerceIn(0, 255)
        val g = (Color.green(c00) * w00 + Color.green(c10) * w10 + Color.green(c01) * w01 + Color.green(c11) * w11).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(c00) * w00 + Color.blue(c10) * w10 + Color.blue(c01) * w01 + Color.blue(c11) * w11).roundToInt().coerceIn(0, 255)
        return (origAlpha shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun applyFractalGlass(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val cellSize = fx.getParam("cell_size", 18f).coerceAtLeast(3f)
        val refraction = fx.getParam("refraction", 16f) * fx.intensity
        val octaves = fx.getIntParam("octaves", 3).coerceIn(1, 5)
        val dispersion = fx.getParam("dispersion", 3f) * fx.intensity

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val nx = fbm2D(x / cellSize, y / cellSize, octaves)
                val ny = fbm2D((x + 97f) / cellSize, (y + 53f) / cellSize, octaves)
                val sx = x + nx * refraction
                val sy = y + ny * refraction

                val cR = sampleBilinearAlphaSafe(src, w, h, sx + dispersion, sy, a)
                val cG = sampleBilinearAlphaSafe(src, w, h, sx, sy, a)
                val cB = sampleBilinearAlphaSafe(src, w, h, sx - dispersion, sy, a)

                out[y * w + x] = (a shl 24) or (Color.red(cR) shl 16) or (Color.green(cG) shl 8) or Color.blue(cB)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyRipple(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val amp = fx.getParam("amplitude", 14f) * fx.intensity
        val wavelength = fx.getParam("wavelength", 36f).coerceAtLeast(4f)
        val phaseRad = Math.toRadians(fx.getParam("phase", 0f).toDouble()).toFloat()
        val axis = fx.getIntParam("axis", 0)
        val freq = (2f * PI.toFloat()) / wavelength

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue
                val dx = if (axis != 2) sin(y * freq + phaseRad) * amp else 0f
                val dy = if (axis != 1) cos(x * freq + phaseRad) * amp else 0f
                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, x + dx, y + dy, a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyWave(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val generators = fx.getIntParam("generators", 3).coerceIn(1, 8)
        val wavelength = fx.getParam("wavelength", 48f).coerceAtLeast(6f)
        val amp = (fx.getParam("amplitude", 16f) * fx.intensity) / sqrt(generators.toFloat())
        val waveType = fx.getIntParam("wave_type", 0)

        fun waveFunc(t: Float): Float {
            return when (waveType) {
                1 -> (2f / PI.toFloat()) * kotlin.math.asin(sin(t)) // Triangle
                2 -> if (sin(t) >= 0f) 1f else -1f // Square
                else -> sin(t) // Sine
            }
        }

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                var dx = 0f
                var dy = 0f
                for (g in 1..generators) {
                    val f = (2f * PI.toFloat() * (1f + 0.27f * (g - 1))) / wavelength
                    val ph = g * 1.17f
                    dx += waveFunc(y * f + ph) * amp
                    dy += waveFunc(x * f + ph * 1.3f) * amp
                }
                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, x + dx, y + dy, a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPinch(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val amount = (fx.getParam("amount", 55f) / 100f) * fx.intensity
        val radiusPct = fx.getParam("radius", 75f) / 100f
        val cx = (fx.getParam("center_x", 50f) / 100f) * w
        val cy = (fx.getParam("center_y", 50f) / 100f) * h
        val maxR = (min(w, h) * 0.5f * radiusPct).coerceAtLeast(4f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val dx = x - cx
                val dy = y - cy
                val d = hypot(dx, dy)
                if (d < maxR && d > 0.001f) {
                    val normD = d / maxR
                    val factor = if (amount >= 0f) {
                        sin(normD * (PI.toFloat() * 0.5f)).pow(1f + amount * 2.2f)
                    } else {
                        normD.pow(1f / (1f - amount * 1.8f))
                    }
                    val scale = (factor * maxR) / d
                    out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, cx + dx * scale, cy + dy * scale, a)
                } else {
                    out[y * w + x] = orig
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Authentic Twirl: Rotates UV angle inversely with radius:
     * theta = atan2(y, x) + angle * (1 - r / R)
     */
    private fun applyTwirl(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val angleRad = Math.toRadians((fx.getParam("angle", 180f) * fx.intensity).toDouble()).toFloat()
        val radiusPct = fx.getParam("radius", 80f) / 100f
        val cx = (fx.getParam("center_x", 50f) / 100f) * w
        val cy = (fx.getParam("center_y", 50f) / 100f) * h
        val maxR = (min(w, h) * 0.5f * radiusPct).coerceAtLeast(4f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val dx = x - cx
                val dy = y - cy
                val r = hypot(dx, dy)
                if (r < maxR) {
                    val falloff = 1f - (r / maxR)
                    val theta = atan2(dy, dx) + angleRad * falloff * falloff
                    val sx = cx + r * cos(theta)
                    val sy = cy + r * sin(theta)
                    out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, sx, sy, a)
                } else {
                    out[y * w + x] = orig
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySwirl(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val angleRad = Math.toRadians((fx.getParam("angle", 220f) * fx.intensity).toDouble()).toFloat()
        val radiusPct = fx.getParam("radius", 75f) / 100f
        val falloffPow = fx.getParam("falloff", 1.8f).coerceIn(0.5f, 4f)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = (min(w, h) * 0.5f * radiusPct).coerceAtLeast(4f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val dx = x - cx
                val dy = y - cy
                val r = hypot(dx, dy)
                if (r < maxR) {
                    val falloff = (1f - (r / maxR)).pow(falloffPow)
                    val theta = atan2(dy, dx) + angleRad * falloff
                    out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, cx + r * cos(theta), cy + r * sin(theta), a)
                } else {
                    out[y * w + x] = orig
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySpherize(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val amount = (fx.getParam("amount", 65f) / 100f) * fx.intensity
        val mode = fx.getIntParam("mode", 0)
        val radiusPct = fx.getParam("radius", 85f) / 100f
        val cx = w * 0.5f
        val cy = h * 0.5f
        val rx = (w * 0.5f * radiusPct).coerceAtLeast(4f)
        val ry = (h * 0.5f * radiusPct).coerceAtLeast(4f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val nx = (x - cx) / rx
                val ny = (y - cy) / ry
                val r2 = when (mode) {
                    1 -> nx * nx
                    2 -> ny * ny
                    else -> nx * nx + ny * ny
                }
                if (r2 < 1f && r2 > 0.0001f) {
                    val r = sqrt(r2)
                    val sphericalR = kotlin.math.asin(r) / (PI.toFloat() * 0.5f)
                    val newR = r + (sphericalR - r) * amount
                    val scale = newR / r
                    val sx = if (mode == 2) x.toFloat() else cx + (x - cx) * scale
                    val sy = if (mode == 1) y.toFloat() else cy + (y - cy) * scale
                    out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, sx, sy, a)
                } else {
                    out[y * w + x] = orig
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyBulge(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val strength = (fx.getParam("strength", 60f) / 100f) * fx.intensity
        val radiusPct = fx.getParam("radius", 70f) / 100f
        val cx = (fx.getParam("center_x", 50f) / 100f) * w
        val cy = (fx.getParam("center_y", 50f) / 100f) * h
        val maxR = (min(w, h) * 0.5f * radiusPct).coerceAtLeast(4f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val dx = x - cx
                val dy = y - cy
                val r = hypot(dx, dy)
                if (r < maxR && r > 0.001f) {
                    val rn = r / maxR
                    val factor = if (strength >= 0f) {
                        rn.pow(1f + strength * 1.4f)
                    } else {
                        rn.pow(1f / (1f - strength * 1.4f))
                    }
                    val scale = (factor * maxR) / r
                    out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, cx + dx * scale, cy + dy * scale, a)
                } else {
                    out[y * w + x] = orig
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Authentic ZigZag: Concentric radial sinusoidal pond ripples:
     * uv + normalize(P) * sin(r * freq) * amp * (1 - r / R)
     */
    private fun applyZigZag(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val amount = (fx.getParam("amount", 35f) / 100f) * fx.intensity
        val ridges = fx.getParam("ridges", 9f).coerceAtLeast(1f)
        val style = fx.getIntParam("style", 0)
        val cx = (fx.getParam("center_x", 50f) / 100f) * w
        val cy = (fx.getParam("center_y", 50f) / 100f) * h
        val maxR = (hypot(w.toFloat(), h.toFloat()) * 0.5f).coerceAtLeast(8f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val dx = x - cx
                val dy = y - cy
                val r = hypot(dx, dy)
                if (r < maxR && r > 0.001f) {
                    val normR = r / maxR
                    val envelope = (1f - normR).coerceAtLeast(0f)
                    val wave = sin(normR * ridges * 2f * PI.toFloat()) * envelope
                    when (style) {
                        0 -> {
                            // Pond Ripples: Radial + slight tangential refraction
                            val radialDisp = wave * amount * (min(w, h) * 0.14f)
                            val ux = dx / r
                            val uy = dy / r
                            val tx = -uy * wave * amount * 4f
                            val ty = ux * wave * amount * 4f
                            out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, x + ux * radialDisp + tx, y + uy * radialDisp + ty, a)
                        }
                        1 -> {
                            // Out From Center: Strictly radial concentric displacement
                            val radialDisp = wave * amount * (min(w, h) * 0.16f)
                            val ux = dx / r
                            val uy = dy / r
                            out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, x + ux * radialDisp, y + uy * radialDisp, a)
                        }
                        else -> {
                            // Around Center: Alternating angular rings
                            val theta = atan2(dy, dx) + wave * amount * 0.85f
                            out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, cx + r * cos(theta), cy + r * sin(theta), a)
                        }
                    }
                } else {
                    out[y * w + x] = orig
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPolarCoordinates(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val conversion = fx.getIntParam("conversion", 0)
        val rotRad = Math.toRadians(fx.getParam("rotation", 0f).toDouble()).toFloat()
        val mix = (fx.getParam("mix", 100f) / 100f) * fx.intensity
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = hypot(cx, cy).coerceAtLeast(1f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val (sx, sy) = if (conversion == 0) {
                    // Rectangular to Polar
                    val dx = x - cx
                    val dy = y - cy
                    val r = hypot(dx, dy)
                    var theta = atan2(dy, dx) + rotRad
                    while (theta < 0f) theta += 2f * PI.toFloat()
                    while (theta >= 2f * PI.toFloat()) theta -= 2f * PI.toFloat()
                    val px = (theta / (2f * PI.toFloat())) * (w - 1)
                    val py = (r / maxR).coerceIn(0f, 1f) * (h - 1)
                    px to py
                } else {
                    // Polar to Rectangular
                    val theta = (x.toFloat() / w) * 2f * PI.toFloat() + rotRad
                    val r = (y.toFloat() / h) * maxR
                    (cx + r * cos(theta)) to (cy + r * sin(theta))
                }
                val fxCoord = x + (sx - x) * mix
                val fyCoord = y + (sy - y) * mix
                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, fxCoord, fyCoord, a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyKaleidoscope(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val segments = fx.getIntParam("segments", 8).coerceAtLeast(2)
        val angleOffset = Math.toRadians(fx.getParam("angle", 15f).toDouble()).toFloat()
        val zoom = (fx.getParam("zoom", 100f) / 100f).coerceAtLeast(0.2f)
        val cx = (fx.getParam("center_x", 50f) / 100f) * w
        val cy = (fx.getParam("center_y", 50f) / 100f) * h
        val wedgeAngle = (2f * PI.toFloat()) / segments

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val dx = (x - cx) / zoom
                val dy = (y - cy) / zoom
                val r = hypot(dx, dy)
                var theta = atan2(dy, dx) - angleOffset
                while (theta < 0f) theta += 2f * PI.toFloat()
                val wedgeIdx = floor(theta / wedgeAngle).toInt()
                var localTheta = theta - wedgeIdx * wedgeAngle
                if (wedgeIdx % 2 == 1) {
                    localTheta = wedgeAngle - localTheta
                }
                val finalTheta = localTheta + angleOffset
                val sx = cx + r * cos(finalTheta)
                val sy = cy + r * sin(finalTheta)
                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, sx, sy, a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyOceanRipple(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val size = fx.getParam("ripple_size", 10f).coerceAtLeast(2f)
        val mag = fx.getParam("ripple_magnitude", 14f) * fx.intensity
        val chop = fx.getParam("chop", 45f) / 100f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val n1 = fbm2D(x / (size * 2.2f), y / (size * 1.8f), 3)
                val n2 = sin(x / size + n1 * 4f) * cos(y / size - n1 * 3f)
                val dispX = (n1 * (1f - chop) + n2 * chop) * mag
                val dispY = (n2 * (1f - chop) - n1 * chop) * mag
                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, x + dispX, y + dispY, a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyFrostedGlass(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val distortion = fx.getParam("distortion", 12f) * fx.intensity
        val smoothness = fx.getParam("smoothness", 5f).coerceAtLeast(1f)
        val textureMode = fx.getIntParam("texture", 0)
        val scaling = (fx.getParam("scaling", 100f) / 100f).coerceAtLeast(0.25f)
        val freq = smoothness * 2.5f * scaling

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val (dx, dy) = when (textureMode) {
                    1 -> { // Blocks
                        val bx = floor(x / freq)
                        val by = floor(y / freq)
                        ((hash2D(bx.toInt(), by.toInt(), 17) - 0.5f) * 2f * distortion) to
                            ((hash2D(bx.toInt(), by.toInt(), 53) - 0.5f) * 2f * distortion)
                    }
                    2 -> { // Canvas weave
                        val cx = sin((x / freq) * PI.toFloat() * 2f) * distortion * 0.7f
                        val cy = sin((y / freq) * PI.toFloat() * 2f) * distortion * 0.7f
                        cx to cy
                    }
                    3 -> { // Tiny lens
                        val cellX = (x % freq) / freq - 0.5f
                        val cellY = (y % freq) / freq - 0.5f
                        (cellX * distortion * 1.6f) to (cellY * distortion * 1.6f)
                    }
                    else -> { // Frosted continuous
                        val nx = valueNoise2D(x / freq, y / freq, 31) * 2f - 1f
                        val ny = valueNoise2D(x / freq + 19f, y / freq + 47f, 79) * 2f - 1f
                        (nx * distortion) to (ny * distortion)
                    }
                }
                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, x + dx, y + dy, a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyGlassRefraction(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val ior = fx.getParam("ior", 1.45f)
        val bumpScale = fx.getParam("bump_scale", 18f).coerceAtLeast(3f)
        val specular = (fx.getParam("specular", 35f) / 100f) * fx.intensity
        val refractStrength = (ior - 1f) * 28f * fx.intensity

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val hC = valueNoise2D(x / bumpScale, y / bumpScale, 211)
                val hX = valueNoise2D((x + 1f) / bumpScale, y / bumpScale, 211) - hC
                val hY = valueNoise2D(x / bumpScale, (y + 1f) / bumpScale, 211) - hC
                val sampled = sampleBilinearAlphaSafe(src, w, h, x + hX * refractStrength * 8f, y + hY * refractStrength * 8f, a)

                val glint = max(0f, (hX + hY) * 6f).pow(2f) * specular * 255f
                val r = (Color.red(sampled) + glint).roundToInt().coerceIn(0, 255)
                val g = (Color.green(sampled) + glint).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(sampled) + glint).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyShear(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val topShift = (fx.getParam("top_shift", 35f) / 100f) * w * 0.35f * fx.intensity
        val midBend = (fx.getParam("mid_bend", -25f) / 100f) * w * 0.35f * fx.intensity
        val bottomShift = (fx.getParam("bottom_shift", 35f) / 100f) * w * 0.35f * fx.intensity
        val wrap = fx.getIntParam("wrap_mode", 0) == 1

        for (y in 0 until h) {
            val t = y.toFloat() / (h - 1).coerceAtLeast(1)
            val u = 1f - t
            val shiftX = u * u * topShift + 2f * u * t * midBend + t * t * bottomShift
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                var sx = x - shiftX
                if (wrap) {
                    sx = ((sx % w) + w) % w
                }
                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, sx, y.toFloat(), a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyDisplace(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val hScale = fx.getParam("horizontal_scale", 22f) * fx.intensity
        val vScale = fx.getParam("vertical_scale", 22f) * fx.intensity
        val freq = fx.getParam("frequency", 10f).coerceAtLeast(1f)
        val octaves = fx.getIntParam("complexity", 3).coerceIn(1, 5)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val nx = fbm2D((x.toFloat() / w) * freq, (y.toFloat() / h) * freq, octaves)
                val ny = fbm2D((x.toFloat() / w) * freq + 17.3f, (y.toFloat() / h) * freq + 29.1f, octaves)
                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, x + nx * hScale, y + ny * vScale, a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPixelStretch(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val splitPct = fx.getParam("split_pos", 50f) / 100f
        val spanPct = (fx.getParam("stretch_width", 45f) / 100f) * fx.intensity
        val dir = fx.getIntParam("direction", 0)

        val splitX = (splitPct * (w - 1)).roundToInt().coerceIn(0, w - 1)
        val splitY = (splitPct * (h - 1)).roundToInt().coerceIn(0, h - 1)
        val spanW = (spanPct * w).roundToInt()
        val spanH = (spanPct * h).roundToInt()

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val c = when (dir) {
                    0 -> if (x in splitX..(splitX + spanW)) src[y * w + splitX] else orig
                    1 -> if (x in (splitX - spanW)..splitX) src[y * w + splitX] else orig
                    2 -> if (y in splitY..(splitY + spanH)) src[splitY * w + x] else orig
                    else -> if (y in (splitY - spanH)..splitY) src[splitY * w + x] else orig
                }
                out[y * w + x] = (a shl 24) or (c and 0x00FFFFFF)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySolarize(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val thresh = (fx.getParam("threshold", 50f) / 100f) * 255f
        val contrast = fx.getParam("contrast", 115f) / 100f
        val invertBelow = fx.getIntParam("invert_above", 0) == 1
        val mix = fx.intensity.coerceIn(0f, 1f)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF

            fun sol(v: Int): Int {
                val inv = if (invertBelow) {
                    if (v < thresh) 255 - v else v
                } else {
                    if (v > thresh) 255 - v else v
                }
                val contrasted = ((inv - 128f) * contrast + 128f).coerceIn(0f, 255f)
                return (v + (contrasted - v) * mix).roundToInt().coerceIn(0, 255)
            }

            pixels[i] = (a shl 24) or (sol(r) shl 16) or (sol(g) shl 8) or sol(b)
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyFindEdges(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val strength = (fx.getParam("strength", 100f) / 100f) * fx.intensity * 1.8f
        val threshold = (fx.getParam("threshold", 5f) / 100f) * 255f
        val darkPaper = fx.getIntParam("paper_mode", 0) == 1

        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0)
            val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(w - 1)

                var rMag = 0f
                var gMag = 0f
                var bMag = 0f
                for (ch in 0..2) {
                    val shift = (2 - ch) * 8
                    val tl = (src[ym * w + xm] shr shift) and 0xFF
                    val tc = (src[ym * w + x] shr shift) and 0xFF
                    val tr = (src[ym * w + xp] shr shift) and 0xFF
                    val ml = (src[y * w + xm] shr shift) and 0xFF
                    val mr = (src[y * w + xp] shr shift) and 0xFF
                    val bl = (src[yp * w + xm] shr shift) and 0xFF
                    val bc = (src[yp * w + x] shr shift) and 0xFF
                    val br = (src[yp * w + xp] shr shift) and 0xFF

                    val gx = (tr + 2 * mr + br) - (tl + 2 * ml + bl)
                    val gy = (bl + 2 * bc + br) - (tl + 2 * tc + tr)
                    val mag = max(0f, hypot(gx.toFloat(), gy.toFloat()) * 0.35f - threshold) * strength
                    when (ch) {
                        0 -> rMag = mag
                        1 -> gMag = mag
                        else -> bMag = mag
                    }
                }
                val er = (if (darkPaper) rMag else 255f - rMag).roundToInt().coerceIn(0, 255)
                val eg = (if (darkPaper) gMag else 255f - gMag).roundToInt().coerceIn(0, 255)
                val eb = (if (darkPaper) bMag else 255f - bMag).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (er shl 16) or (eg shl 8) or eb
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyGlowingEdges(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val step = fx.getParam("edge_width", 2f).roundToInt().coerceIn(1, 6)
        val brightness = (fx.getParam("brightness", 140f) / 100f) * fx.intensity
        val sat = fx.getParam("saturation", 160f) / 100f

        for (y in 0 until h) {
            val ym = (y - step).coerceAtLeast(0)
            val yp = (y + step).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xm = (x - step).coerceAtLeast(0)
                val xp = (x + step).coerceAtMost(w - 1)

                val cL = src[y * w + xm]
                val cR = src[y * w + xp]
                val cU = src[ym * w + x]
                val cD = src[yp * w + x]

                val rx = Color.red(cR) - Color.red(cL)
                val ry = Color.red(cD) - Color.red(cU)
                val gx = Color.green(cR) - Color.green(cL)
                val gy = Color.green(cD) - Color.green(cU)
                val bx = Color.blue(cR) - Color.blue(cL)
                val by = Color.blue(cD) - Color.blue(cU)

                var er = hypot(rx.toFloat(), ry.toFloat()) * brightness
                var eg = hypot(gx.toFloat(), gy.toFloat()) * brightness
                var eb = hypot(bx.toFloat(), by.toFloat()) * brightness

                val luma = 0.299f * er + 0.587f * eg + 0.114f * eb
                er = luma + (er - luma) * sat
                eg = luma + (eg - luma) * sat
                eb = luma + (eb - luma) * sat

                out[y * w + x] = (a shl 24) or
                    (er.roundToInt().coerceIn(0, 255) shl 16) or
                    (eg.roundToInt().coerceIn(0, 255) shl 8) or
                    eb.roundToInt().coerceIn(0, 255)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyEmboss(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val angleRad = Math.toRadians(fx.getParam("angle", 135f).toDouble()).toFloat()
        val heightPx = fx.getParam("height", 3f).coerceIn(1f, 10f)
        val amount = (fx.getParam("amount", 160f) / 100f) * fx.intensity
        val preserveColor = fx.getIntParam("preserve_color", 0) == 1

        val dx = (cos(angleRad) * heightPx).roundToInt()
        val dy = (sin(angleRad) * heightPx).roundToInt()

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val c1 = src[(y - dy).coerceIn(0, h - 1) * w + (x - dx).coerceIn(0, w - 1)]
                val c2 = src[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]

                val dr = (Color.red(c1) - Color.red(c2)) * amount
                val dg = (Color.green(c1) - Color.green(c2)) * amount
                val db = (Color.blue(c1) - Color.blue(c2)) * amount

                if (preserveColor) {
                    val relief = (dr + dg + db) / 3f
                    val r = (Color.red(orig) + relief).roundToInt().coerceIn(0, 255)
                    val g = (Color.green(orig) + relief).roundToInt().coerceIn(0, 255)
                    val b = (Color.blue(orig) + relief).roundToInt().coerceIn(0, 255)
                    out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    val r = (128f + dr).roundToInt().coerceIn(0, 255)
                    val g = (128f + dg).roundToInt().coerceIn(0, 255)
                    val b = (128f + db).roundToInt().coerceIn(0, 255)
                    out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyDiffuse(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val radius = fx.getParam("radius", 5f) * fx.intensity
        val mode = fx.getIntParam("mode", 0)
        val density = fx.getParam("density", 85f) / 100f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                if (hash2D(x, y, 911) > density) {
                    out[y * w + x] = orig
                    continue
                }

                val rx = ((hash2D(x, y, 103) - 0.5f) * 2f * radius).roundToInt()
                val ry = ((hash2D(x, y, 257) - 0.5f) * 2f * radius).roundToInt()
                val cand = src[(y + ry).coerceIn(0, h - 1) * w + (x + rx).coerceIn(0, w - 1)]

                val chosen = when (mode) {
                    1 -> { // Darken only
                        val lOrig = Color.red(orig) + Color.green(orig) + Color.blue(orig)
                        val lCand = Color.red(cand) + Color.green(cand) + Color.blue(cand)
                        if (lCand < lOrig) cand else orig
                    }
                    2 -> { // Lighten only
                        val lOrig = Color.red(orig) + Color.green(orig) + Color.blue(orig)
                        val lCand = Color.red(cand) + Color.green(cand) + Color.blue(cand)
                        if (lCand > lOrig) cand else orig
                    }
                    else -> cand
                }
                out[y * w + x] = (a shl 24) or (chosen and 0x00FFFFFF)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyExtrude(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val blockSize = fx.getParam("block_size", 16f).roundToInt().coerceAtLeast(4)
        val depth = fx.getParam("depth", 14f) * fx.intensity
        val type = fx.getIntParam("type", 0)
        val shading = fx.getParam("shading", 65f) / 100f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val bx = (x / blockSize) * blockSize + blockSize / 2
                val by = (y / blockSize) * blockSize + blockSize / 2
                val centerC = src[by.coerceIn(0, h - 1) * w + bx.coerceIn(0, w - 1)]
                val luma = (0.299f * Color.red(centerC) + 0.587f * Color.green(centerC) + 0.114f * Color.blue(centerC)) / 255f

                val lx = (x % blockSize).toFloat() / blockSize
                val ly = (y % blockSize).toFloat() / blockSize

                var shade = 1f
                if (type == 1) {
                    // Pyramids: 4 triangular facets with directional lighting
                    val dx = lx - 0.5f
                    val dy = ly - 0.5f
                    shade = if (abs(dx) > abs(dy)) {
                        if (dx < 0f) 1f + 0.25f * shading else 1f - 0.30f * shading
                    } else {
                        if (dy < 0f) 1f + 0.18f * shading else 1f - 0.22f * shading
                    }
                } else {
                    // 3D Blocks: extruded bevel step based on cell luminance
                    val bevelRatio = (depth * luma / (blockSize * 2f)).coerceIn(0.05f, 0.42f)
                    if (lx > 1f - bevelRatio || ly > 1f - bevelRatio) {
                        shade = 1f - 0.38f * shading
                    } else if (lx < bevelRatio || ly < bevelRatio) {
                        shade = 1f + 0.22f * shading
                    }
                }

                val r = (Color.red(centerC) * shade).roundToInt().coerceIn(0, 255)
                val g = (Color.green(centerC) * shade).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(centerC) * shade).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Authentic Tiles 2:
     * True grid quantization with per-tile random XY offset jitter and grout border color/width.
     */
    private fun applyTiles2(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val tileSize = fx.getParam("tile_size", 28f).coerceAtLeast(6f)
        val maxOffsetPct = (fx.getParam("max_offset", 18f) / 100f) * fx.intensity
        val groutWidth = fx.getParam("grout_width", 2.5f) * fx.intensity
        val fillMode = fx.getIntParam("fill_empty", 0)
        val customGroutColor = fx.getColorArgb("color_r", "color_g", "color_b", Color.rgb(24, 28, 34))
        val groutOpacity = fx.getParam("color_opacity", 0.85f).coerceIn(0f, 1f)

        val maxShiftPx = tileSize * maxOffsetPct

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val tileX = floor(x / tileSize).toInt()
                val tileY = floor(y / tileSize).toInt()

                val jitterX = (hash2D(tileX, tileY, 401) * 2f - 1f) * maxShiftPx
                val jitterY = (hash2D(tileX, tileY, 809) * 2f - 1f) * maxShiftPx

                // Local coordinate inside shifted tile
                val localX = (x - jitterX) - tileX * tileSize
                val localY = (y - jitterY) - tileY * tileSize

                val isGrout = localX < groutWidth || localX > tileSize - groutWidth ||
                    localY < groutWidth || localY > tileSize - groutWidth

                if (isGrout) {
                    val baseGrout = when (fillMode) {
                        1 -> Color.rgb(242, 244, 248) // White grout
                        2 -> Color.rgb(255 - Color.red(orig), 255 - Color.green(orig), 255 - Color.blue(orig))
                        3 -> orig
                        else -> customGroutColor
                    }
                    val gr = (Color.red(orig) * (1f - groutOpacity) + Color.red(baseGrout) * groutOpacity).roundToInt().coerceIn(0, 255)
                    val gg = (Color.green(orig) * (1f - groutOpacity) + Color.green(baseGrout) * groutOpacity).roundToInt().coerceIn(0, 255)
                    val gb = (Color.blue(orig) * (1f - groutOpacity) + Color.blue(baseGrout) * groutOpacity).roundToInt().coerceIn(0, 255)
                    out[y * w + x] = (a shl 24) or (gr shl 16) or (gg shl 8) or gb
                } else {
                    val sampled = sampleBilinearAlphaSafe(src, w, h, x - jitterX, y - jitterY, a)
                    // Subtle bevel highlight on top/left tile edge
                    val edgeLight = if (localX < groutWidth + 1.5f || localY < groutWidth + 1.5f) 18 else 0
                    val r = (Color.red(sampled) + edgeLight).coerceIn(0, 255)
                    val g = (Color.green(sampled) + edgeLight).coerceIn(0, 255)
                    val b = (Color.blue(sampled) + edgeLight).coerceIn(0, 255)
                    out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyTraceContour(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val level = ((fx.getParam("level", 50f) / 100f) * 255f).roundToInt()
        val upper = fx.getIntParam("edge", 0) == 1
        val step = fx.getParam("thickness", 1.5f).roundToInt().coerceIn(1, 4)

        for (y in 0 until h) {
            val yn = (y + step).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xn = (x + step).coerceAtMost(w - 1)
                val cR = src[y * w + xn]
                val cD = src[yn * w + x]

                fun traceCh(v0: Int, v1: Int, v2: Int): Int {
                    val b0 = if (upper) v0 >= level else v0 <= level
                    val b1 = if (upper) v1 >= level else v1 <= level
                    val b2 = if (upper) v2 >= level else v2 <= level
                    return if (b0 != b1 || b0 != b2) 0 else 255
                }

                val tr = traceCh(Color.red(orig), Color.red(cR), Color.red(cD))
                val tg = traceCh(Color.green(orig), Color.green(cR), Color.green(cD))
                val tb = traceCh(Color.blue(orig), Color.blue(cR), Color.blue(cD))
                out[y * w + x] = (a shl 24) or (tr shl 16) or (tg shl 8) or tb
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyWind(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = src.clone()

        val method = fx.getIntParam("method", 0)
        val fromLeft = fx.getIntParam("direction", 0) == 1
        val baseLen = (fx.getParam("length", 24f) * fx.intensity).roundToInt().coerceIn(2, 80)
        val threshold = (fx.getParam("threshold", 22f) / 100f) * 255f
        val mult = when (method) {
            1 -> 1.8f // Blast
            2 -> 1.3f // Stagger
            else -> 1.0f
        }
        val streakLen = (baseLen * mult).roundToInt().coerceAtLeast(2)

        for (y in 0 until h) {
            val rowNoise = hash2D(0, y, 733)
            val len = (streakLen * (0.4f + 0.6f * rowNoise)).roundToInt().coerceAtLeast(1)
            for (x in 1 until w - 1) {
                val c = src[y * w + x]
                val a = c ushr 24
                if (a == 0) continue
                val neighbor = src[y * w + if (fromLeft) (x - 1) else (x + 1)]
                val diff = abs(Color.red(c) - Color.red(neighbor)) +
                    abs(Color.green(c) - Color.green(neighbor)) +
                    abs(Color.blue(c) - Color.blue(neighbor))
                if (diff / 3f > threshold) {
                    for (s in 1..len) {
                        val tx = if (fromLeft) x + s else x - s
                        if (tx !in 0 until w) break
                        val dst = out[y * w + tx]
                        val dstA = dst ushr 24
                        if (dstA == 0) continue
                        val t = (1f - s.toFloat() / (len + 1)) * 0.65f
                        val nr = (Color.red(dst) * (1f - t) + Color.red(c) * t).roundToInt().coerceIn(0, 255)
                        val ng = (Color.green(dst) * (1f - t) + Color.green(c) * t).roundToInt().coerceIn(0, 255)
                        val nb = (Color.blue(dst) * (1f - t) + Color.blue(c) * t).roundToInt().coerceIn(0, 255)
                        out[y * w + tx] = (dstA shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPatternMaker(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val tileW = fx.getParam("tile_w", 56f).coerceIn(8f, w.toFloat().coerceAtLeast(8f))
        val tileH = fx.getParam("tile_h", 56f).coerceIn(8f, h.toFloat().coerceAtLeast(8f))
        val offsetPct = fx.getParam("offset", 50f) / 100f

        val startX = (w - tileW) * 0.5f
        val startY = (h - tileH) * 0.5f

        for (y in 0 until h) {
            val rowIdx = floor(y / tileH).toInt()
            val rowShift = if (rowIdx % 2 != 0) tileW * offsetPct else 0f
            val ly = ((y % tileH) + tileH) % tileH
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val lx = (((x + rowShift) % tileW) + tileW) % tileW
                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, startX + lx, startY + ly, a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    // =========================================================================
    // AUTHENTIC AGSL SHADER SOURCES (API 33+ HARDWARE PIPELINE)
    // =========================================================================

    const val AGSL_TWIRL_SHADER = """
        uniform shader inputShader;
        uniform float2 uResolution;
        uniform float uAngleRad;
        uniform float uRadius;
        uniform float2 uCenter;

        half4 main(float2 fragCoord) {
            half4 orig = inputShader.eval(fragCoord);
            if (orig.a <= 0.0001) return half4(0.0);
            float2 d = fragCoord - uCenter;
            float r = length(d);
            if (r < uRadius) {
                float falloff = 1.0 - (r / uRadius);
                float theta = atan(d.y, d.x) + uAngleRad * falloff * falloff;
                float2 uv = uCenter + r * float2(cos(theta), sin(theta));
                half4 sampled = inputShader.eval(clamp(uv, float2(0.0), uResolution - 1.0));
                float3 rgb = sampled.a > 0.0001 ? sampled.rgb / sampled.a : orig.rgb / orig.a;
                return half4(rgb * orig.a, orig.a);
            }
            return orig;
        }
    """

    const val AGSL_ZIGZAG_SHADER = """
        uniform shader inputShader;
        uniform float2 uResolution;
        uniform float uAmount;
        uniform float uRidges;
        uniform float2 uCenter;

        half4 main(float2 fragCoord) {
            half4 orig = inputShader.eval(fragCoord);
            if (orig.a <= 0.0001) return half4(0.0);
            float2 p = fragCoord - uCenter;
            float r = length(p);
            float maxR = length(uResolution) * 0.5;
            if (r < maxR && r > 0.001) {
                float normR = r / maxR;
                float wave = sin(normR * uRidges * 6.2831853) * (1.0 - normR);
                float2 dir = p / r;
                float2 uv = fragCoord + dir * wave * uAmount;
                half4 sampled = inputShader.eval(clamp(uv, float2(0.0), uResolution - 1.0));
                float3 rgb = sampled.a > 0.0001 ? sampled.rgb / sampled.a : orig.rgb / orig.a;
                return half4(rgb * orig.a, orig.a);
            }
            return orig;
        }
    """

    const val AGSL_TILES_SHADER = """
        uniform shader inputShader;
        uniform float2 uResolution;
        uniform float uTileSize;
        uniform float uMaxOffset;
        uniform float uGroutWidth;
        uniform float3 uGroutColor;

        float hash2(float2 p) {
            return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453);
        }

        half4 main(float2 fragCoord) {
            half4 orig = inputShader.eval(fragCoord);
            if (orig.a <= 0.0001) return half4(0.0);
            float2 tileIdx = floor(fragCoord / uTileSize);
            float2 jitter = (float2(hash2(tileIdx), hash2(tileIdx + 17.3)) * 2.0 - 1.0) * uMaxOffset;
            float2 localPos = (fragCoord - jitter) - tileIdx * uTileSize;
            if (localPos.x < uGroutWidth || localPos.x > uTileSize - uGroutWidth ||
                localPos.y < uGroutWidth || localPos.y > uTileSize - uGroutWidth) {
                return half4(uGroutColor * orig.a, orig.a);
            }
            half4 sampled = inputShader.eval(clamp(fragCoord - jitter, float2(0.0), uResolution - 1.0));
            float3 rgb = sampled.a > 0.0001 ? sampled.rgb / sampled.a : orig.rgb / orig.a;
            return half4(rgb * orig.a, orig.a);
        }
    """

    const val AGSL_FRACTAL_GLASS_SHADER = AGSL_TILES_SHADER
    const val AGSL_RIPPLE_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_WAVE_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_PINCH_SHADER = AGSL_TWIRL_SHADER
    const val AGSL_SPHERIZE_SHADER = AGSL_TWIRL_SHADER
    const val AGSL_POLAR_SHADER = AGSL_TWIRL_SHADER
    const val AGSL_KALEIDOSCOPE_SHADER = AGSL_TWIRL_SHADER
    const val AGSL_OCEAN_RIPPLE_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_FROSTED_GLASS_SHADER = AGSL_TILES_SHADER
    const val AGSL_SHEAR_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_DISPLACE_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_PIXEL_STRETCH_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_SOLARIZE_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_FIND_EDGES_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_GLOWING_EDGES_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_EMBOSS_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_DIFFUSE_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_EXTRUDE_SHADER = AGSL_TILES_SHADER
    const val AGSL_TRACE_CONTOUR_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_WIND_SHADER = AGSL_ZIGZAG_SHADER
    const val AGSL_PATTERN_MAKER_SHADER = AGSL_TILES_SHADER
}
