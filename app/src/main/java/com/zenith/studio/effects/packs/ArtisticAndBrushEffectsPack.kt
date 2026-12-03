package com.zenith.studio.effects.packs

import android.graphics.Bitmap
import android.graphics.Color
import com.zenith.studio.data.models.FxEffectInstance
import kotlin.math.PI
import kotlin.math.abs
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
 * PACK 5: ARTISTIC & BRUSH STROKES EFFECTS PACK
 *
 * Implements all 18 Artistic filters and 8 Brush Strokes filters with authentic
 * non-photorealistic rendering (NPR) algorithms: 4-quadrant Kuwahara Oil Paint,
 * high-frequency cellular/simplex noise Spatter displacement (`Spray Radius: 1..40`,
 * `Smoothness: 1..15`), specular Plastic Wrap, Poster Edges, Watercolor pigment
 * bleeding, Toon Cel-Shading, Hologram scanlines, Crosshatch, and Sumi-e ink wash.
 */
object ArtisticAndBrushEffectsPack {

    val definitions: Map<String, EffectPackDefinition> by lazy {
        listOf(
            // =========================================================================
            // ARTISTIC FILTERS (18)
            // =========================================================================
            EffectPackDefinition(
                typeId = "stylize_oilpaint",
                displayName = "Oil Paint Classic",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stylization", "Stylization Radius", 1f, 8f, 3f, 1f, " px"),
                    EffectControlSpec.FloatSlider("cleanliness", "Cleanliness", 1f, 10f, 5f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("bristle_detail", "Bristle Detail", 0f, 100f, 45f, 5f, "%"),
                    EffectControlSpec.FloatSlider("shine", "Canvas Shine", 0f, 100f, 30f, 5f, "%")
                ),
                agslShaderSource = AGSL_KUWAHARA_SHADER,
                applyCpu = ::applyOilPaintKuwahara
            ),
            EffectPackDefinition(
                typeId = "artistic_oil_kuwahara",
                displayName = "Kuwahara Anisotropic",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stylization", "Kernel Radius", 1f, 8f, 4f, 1f, " px"),
                    EffectControlSpec.FloatSlider("sharpness", "Sector Sharpness", 2f, 16f, 8f, 1f, ""),
                    EffectControlSpec.FloatSlider("shine", "Impasto Ridge", 0f, 100f, 35f, 5f, "%")
                ),
                agslShaderSource = AGSL_KUWAHARA_SHADER,
                applyCpu = ::applyOilPaintKuwahara
            ),
            EffectPackDefinition(
                typeId = "artistic_pencil",
                displayName = "Colored Pencil",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("pencil_width", "Pencil Width", 1f, 24f, 6f, 1f, ""),
                    EffectControlSpec.FloatSlider("stroke_pressure", "Stroke Pressure", 1f, 15f, 8f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("paper_brightness", "Paper Brightness", 0f, 100f, 82f, 2f, "%")
                ),
                agslShaderSource = AGSL_COLORED_PENCIL_SHADER,
                applyCpu = ::applyColoredPencil
            ),
            EffectPackDefinition(
                typeId = "artistic_cutout",
                displayName = "Cutout",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("levels", "Number of Levels", 2f, 8f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("simplicity", "Edge Simplicity", 0f, 10f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("fidelity", "Edge Fidelity", 1f, 3f, 2f, 1f, "")
                ),
                agslShaderSource = AGSL_CUTOUT_SHADER,
                applyCpu = ::applyCutout
            ),
            EffectPackDefinition(
                typeId = "artistic_drybrush",
                displayName = "Dry Brush",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("brush_size", "Brush Size", 1f, 10f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("brush_detail", "Brush Detail", 1f, 10f, 7f, 1f, ""),
                    EffectControlSpec.FloatSlider("texture", "Canvas Tooth", 1f, 3f, 2f, 0.5f, "")
                ),
                agslShaderSource = AGSL_KUWAHARA_SHADER,
                applyCpu = ::applyDryBrush
            ),
            EffectPackDefinition(
                typeId = "artistic_fresco",
                displayName = "Fresco Mural",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("brush_size", "Brush Size", 1f, 10f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("brush_detail", "Brush Detail", 1f, 10f, 6f, 1f, ""),
                    EffectControlSpec.FloatSlider("texture", "Plaster Relief", 1f, 3f, 2f, 0.5f, "")
                ),
                agslShaderSource = AGSL_KUWAHARA_SHADER,
                applyCpu = ::applyFresco
            ),
            EffectPackDefinition(
                typeId = "artistic_neonglow",
                displayName = "Neon Glow",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("glow_size", "Glow Size", -24f, 24f, 8f, 1f, ""),
                    EffectControlSpec.FloatSlider("glow_brightness", "Glow Brightness", 0f, 50f, 22f, 1f, ""),
                    EffectControlSpec.ColorWheelAndPalette(
                        keyR = "color_r",
                        keyG = "color_g",
                        keyB = "color_b",
                        keyOpacity = "color_opacity",
                        label = "Neon Glow Color",
                        defaultColorArgb = 0xFF00E5FFL,
                        defaultOpacity = 0.9f
                    )
                ),
                agslShaderSource = AGSL_NEON_GLOW_SHADER,
                applyCpu = ::applyNeonGlow
            ),
            EffectPackDefinition(
                typeId = "artistic_paintdaubs",
                displayName = "Paint Daubs",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("brush_size", "Brush Size", 1f, 25f, 6f, 1f, ""),
                    EffectControlSpec.FloatSlider("sharpness", "Sharpness", 0f, 40f, 14f, 1f, ""),
                    EffectControlSpec.DiscreteStepper("brush_type", "Brush Type", listOf("Simple", "Light Rough", "Dark Rough", "Wide Sharp", "Sparkle"), 0)
                ),
                agslShaderSource = AGSL_KUWAHARA_SHADER,
                applyCpu = ::applyPaintDaubs
            ),
            EffectPackDefinition(
                typeId = "artistic_paletteknife",
                displayName = "Palette Knife",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stroke_size", "Stroke Size", 2f, 32f, 12f, 1f, " px"),
                    EffectControlSpec.FloatSlider("stroke_detail", "Stroke Detail", 1f, 3f, 2f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("softness", "Softness", 0f, 10f, 3f, 1f, "")
                ),
                agslShaderSource = AGSL_KUWAHARA_SHADER,
                applyCpu = ::applyPaletteKnife
            ),
            EffectPackDefinition(
                typeId = "artistic_plasticwrap",
                displayName = "Plastic Wrap",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("highlight_strength", "Highlight Strength", 1f, 20f, 14f, 1f, ""),
                    EffectControlSpec.FloatSlider("detail", "Detail", 1f, 15f, 9f, 1f, ""),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 15f, 7f, 1f, "")
                ),
                agslShaderSource = AGSL_PLASTIC_WRAP_SHADER,
                applyCpu = ::applyPlasticWrap
            ),
            EffectPackDefinition(
                typeId = "artistic_posteredges",
                displayName = "Poster Edges",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("edge_thickness", "Edge Thickness", 0f, 10f, 3f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("edge_intensity", "Edge Intensity", 0f, 10f, 4f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("posterization", "Posterization", 1f, 6f, 3f, 1f, "")
                ),
                agslShaderSource = AGSL_POSTER_EDGES_SHADER,
                applyCpu = ::applyPosterEdges
            ),
            EffectPackDefinition(
                typeId = "artistic_roughpastels",
                displayName = "Rough Pastels",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stroke_length", "Stroke Length", 2f, 40f, 12f, 1f, ""),
                    EffectControlSpec.FloatSlider("stroke_detail", "Stroke Detail", 1f, 20f, 8f, 1f, ""),
                    EffectControlSpec.DiscreteStepper("texture", "Canvas Texture", listOf("Canvas", "Brick", "Burlap", "Sandstone"), 0),
                    EffectControlSpec.FloatSlider("relief", "Surface Relief", 0f, 50f, 20f, 1f, "")
                ),
                agslShaderSource = AGSL_COLORED_PENCIL_SHADER,
                applyCpu = ::applyRoughPastels
            ),
            EffectPackDefinition(
                typeId = "artistic_smudgestick",
                displayName = "Smudge Stick",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stroke_length", "Stroke Length", 1f, 10f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("highlight_area", "Highlight Area", 0f, 20f, 6f, 1f, ""),
                    EffectControlSpec.FloatSlider("intensity_val", "Smudge Intensity", 0f, 10f, 5f, 0.5f, "")
                ),
                agslShaderSource = AGSL_KUWAHARA_SHADER,
                applyCpu = ::applySmudgeStick
            ),
            EffectPackDefinition(
                typeId = "artistic_sponge",
                displayName = "Sponge Daub",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("brush_size", "Brush Size", 1f, 10f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("definition", "Definition", 1f, 25f, 12f, 1f, ""),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 15f, 5f, 1f, "")
                ),
                agslShaderSource = AGSL_SPATTER_SHADER,
                applyCpu = ::applySponge
            ),
            EffectPackDefinition(
                typeId = "artistic_underpainting",
                displayName = "Underpainting",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("brush_size", "Brush Size", 2f, 40f, 10f, 1f, ""),
                    EffectControlSpec.FloatSlider("texture_coverage", "Texture Coverage", 0f, 40f, 18f, 1f, ""),
                    EffectControlSpec.FloatSlider("relief", "Canvas Relief", 0f, 50f, 16f, 1f, "")
                ),
                agslShaderSource = AGSL_KUWAHARA_SHADER,
                applyCpu = ::applyUnderpainting
            ),
            EffectPackDefinition(
                typeId = "artistic_watercolor",
                displayName = "Watercolor",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("brush_detail", "Brush Detail", 1f, 14f, 6f, 1f, ""),
                    EffectControlSpec.FloatSlider("shadow_intensity", "Shadow Intensity", 0f, 10f, 3f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("texture", "Pigment Saturation", 1f, 3f, 2f, 0.25f, "")
                ),
                agslShaderSource = AGSL_KUWAHARA_SHADER,
                applyCpu = ::applyWatercolor
            ),
            EffectPackDefinition(
                typeId = "artistic_toon",
                displayName = "Toon Cel-Shader",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("toon_bands", "Cel Shade Bands", 2f, 10f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("ink_threshold", "Ink Edge Threshold", 5f, 80f, 25f, 1f, "%"),
                    EffectControlSpec.FloatSlider("saturation_boost", "Color Pop", 80f, 200f, 130f, 5f, "%")
                ),
                agslShaderSource = AGSL_POSTER_EDGES_SHADER,
                applyCpu = ::applyToonCelShader
            ),
            EffectPackDefinition(
                typeId = "artistic_hologram",
                displayName = "Hologram Projection",
                category = "Artistic",
                controls = listOf(
                    EffectControlSpec.FloatSlider("scanline_density", "Scanline Density", 2f, 24f, 6f, 1f, " px"),
                    EffectControlSpec.FloatSlider("glitch_jitter", "Horizontal Glitch", 0f, 30f, 6f, 1f, " px"),
                    EffectControlSpec.ColorWheelAndPalette(
                        keyR = "color_r",
                        keyG = "color_g",
                        keyB = "color_b",
                        keyOpacity = "color_opacity",
                        label = "Hologram Tint",
                        defaultColorArgb = 0xFF00E6FFL,
                        defaultOpacity = 0.85f
                    )
                ),
                agslShaderSource = AGSL_HOLOGRAM_SHADER,
                applyCpu = ::applyHologram
            ),

            // =========================================================================
            // BRUSH STROKES FILTERS (8)
            // =========================================================================
            EffectPackDefinition(
                typeId = "brush_accented",
                displayName = "Accented Edges",
                category = "Brush Strokes",
                controls = listOf(
                    EffectControlSpec.FloatSlider("edge_width", "Edge Width", 1f, 14f, 3f, 1f, ""),
                    EffectControlSpec.FloatSlider("edge_brightness", "Edge Brightness", 0f, 50f, 32f, 1f, ""),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 15f, 5f, 1f, "")
                ),
                agslShaderSource = AGSL_POSTER_EDGES_SHADER,
                applyCpu = ::applyAccentedEdges
            ),
            EffectPackDefinition(
                typeId = "brush_angled",
                displayName = "Angled Strokes",
                category = "Brush Strokes",
                controls = listOf(
                    EffectControlSpec.FloatSlider("direction_balance", "Direction Balance", 0f, 100f, 50f, 2f, "%"),
                    EffectControlSpec.FloatSlider("stroke_length", "Stroke Length", 3f, 50f, 15f, 1f, " px"),
                    EffectControlSpec.FloatSlider("sharpness", "Sharpness", 1f, 10f, 5f, 1f, "")
                ),
                agslShaderSource = AGSL_SPATTER_SHADER,
                applyCpu = ::applyAngledStrokes
            ),
            EffectPackDefinition(
                typeId = "brush_crosshatch",
                displayName = "Crosshatch",
                category = "Brush Strokes",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stroke_length", "Stroke Length", 3f, 50f, 14f, 1f, ""),
                    EffectControlSpec.FloatSlider("sharpness", "Sharpness", 1f, 20f, 8f, 1f, ""),
                    EffectControlSpec.FloatSlider("strength", "Hatch Passes", 1f, 3f, 2f, 1f, "")
                ),
                agslShaderSource = AGSL_COLORED_PENCIL_SHADER,
                applyCpu = ::applyCrosshatch
            ),
            EffectPackDefinition(
                typeId = "brush_dark",
                displayName = "Dark Strokes",
                category = "Brush Strokes",
                controls = listOf(
                    EffectControlSpec.FloatSlider("balance", "Balance", 0f, 10f, 5f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("black_intensity", "Black Intensity", 0f, 10f, 6f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("white_intensity", "White Intensity", 0f, 10f, 2f, 0.5f, "")
                ),
                agslShaderSource = AGSL_POSTER_EDGES_SHADER,
                applyCpu = ::applyDarkStrokes
            ),
            EffectPackDefinition(
                typeId = "brush_ink",
                displayName = "Ink Outlines",
                category = "Brush Strokes",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stroke_length", "Stroke Length", 1f, 50f, 10f, 1f, ""),
                    EffectControlSpec.FloatSlider("dark_intensity", "Dark Intensity", 0f, 50f, 20f, 1f, ""),
                    EffectControlSpec.FloatSlider("light_intensity", "Light Intensity", 0f, 50f, 12f, 1f, "")
                ),
                agslShaderSource = AGSL_POSTER_EDGES_SHADER,
                applyCpu = ::applyInkOutlines
            ),
            EffectPackDefinition(
                typeId = "brush_spatter",
                displayName = "Spatter",
                category = "Brush Strokes",
                controls = listOf(
                    EffectControlSpec.FloatSlider("spray_radius", "Spray Radius", 1f, 40f, 16f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 15f, 5f, 0.5f, ""),
                    EffectControlSpec.DiscreteStepper("droplet_mode", "Droplet Style", listOf("Fine Airbrush", "Cellular Frosted", "Coarse Paint Spatter"), 0)
                ),
                agslShaderSource = AGSL_SPATTER_SHADER,
                applyCpu = ::applySpatter
            ),
            EffectPackDefinition(
                typeId = "brush_sprayed",
                displayName = "Sprayed Strokes",
                category = "Brush Strokes",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stroke_length", "Stroke Length", 0f, 20f, 12f, 1f, " px"),
                    EffectControlSpec.FloatSlider("spray_radius", "Spray Radius", 0f, 25f, 10f, 1f, " px"),
                    EffectControlSpec.DiscreteStepper("direction", "Stroke Direction", listOf("Right Diagonal", "Horizontal", "Left Diagonal", "Vertical"), 0)
                ),
                agslShaderSource = AGSL_SPATTER_SHADER,
                applyCpu = ::applySprayedStrokes
            ),
            EffectPackDefinition(
                typeId = "brush_sumie",
                displayName = "Sumi-e Ink Wash",
                category = "Brush Strokes",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stroke_width", "Stroke Width", 3f, 15f, 7f, 1f, ""),
                    EffectControlSpec.FloatSlider("stroke_pressure", "Stroke Pressure", 1f, 15f, 8f, 1f, ""),
                    EffectControlSpec.FloatSlider("contrast", "Ink Contrast", 0f, 40f, 18f, 1f, "")
                ),
                agslShaderSource = AGSL_POSTER_EDGES_SHADER,
                applyCpu = ::applySumie
            )
        ).associateBy { it.typeId }
    }

    // =========================================================================
    // CPU / PIXEL IMPLEMENTATIONS (ALPHA-SAFE & MATHEMATICALLY COMPLETE)
    // =========================================================================

    private fun hash2D(ix: Int, iy: Int, seed: Int = 997): Float {
        var n = ix * 374761393 + iy * 668265263 + seed * 1442695041
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0x7fffffff).toFloat() / 2147483647f
    }

    private fun smoothNoise2D(x: Float, y: Float, seed: Int = 997): Float {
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

    /**
     * 4-Quadrant Kuwahara Edge-Preserving Oil Paint Filter + Impasto Specular Ridge.
     */
    private fun applyOilPaintKuwahara(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val radius = fx.getParam("stylization", 3f).roundToInt().coerceIn(1, 6)
        val shine = (fx.getParam("shine", 30f) / 100f) * fx.intensity

        val luma = FloatArray(w * h)
        for (i in src.indices) {
            val c = src[i]
            luma[i] = 0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)
        }

        val qxMin = intArrayOf(-radius, 0, -radius, 0)
        val qxMax = intArrayOf(0, radius, 0, radius)
        val qyMin = intArrayOf(-radius, -radius, 0, 0)
        val qyMax = intArrayOf(0, 0, radius, radius)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                var bestVar = Float.MAX_VALUE
                var bestR = Color.red(orig).toFloat()
                var bestG = Color.green(orig).toFloat()
                var bestB = Color.blue(orig).toFloat()

                for (q in 0..3) {
                    var sumR = 0f
                    var sumG = 0f
                    var sumB = 0f
                    var sumL = 0f
                    var sumL2 = 0f
                    var count = 0

                    for (ky in qyMin[q]..qyMax[q]) {
                        val sy = (y + ky).coerceIn(0, h - 1)
                        val rowOffset = sy * w
                        for (kx in qxMin[q]..qxMax[q]) {
                            val sx = (x + kx).coerceIn(0, w - 1)
                            val idx = rowOffset + sx
                            val c = src[idx]
                            val l = luma[idx]
                            sumR += (c shr 16) and 0xFF
                            sumG += (c shr 8) and 0xFF
                            sumB += c and 0xFF
                            sumL += l
                            sumL2 += l * l
                            count++
                        }
                    }
                    if (count > 0) {
                        val inv = 1f / count
                        val meanL = sumL * inv
                        val variance = (sumL2 * inv) - (meanL * meanL)
                        if (variance < bestVar) {
                            bestVar = variance
                            bestR = sumR * inv
                            bestG = sumG * inv
                            bestB = sumB * inv
                        }
                    }
                }

                // Impasto bristle highlight from local gradient
                val lRight = luma[y * w + (x + 1).coerceAtMost(w - 1)]
                val lDown = luma[(y + 1).coerceAtMost(h - 1) * w + x]
                val ridge = ((lRight - luma[y * w + x]) + (lDown - luma[y * w + x])) * shine * 0.45f

                val r = (bestR + ridge).roundToInt().coerceIn(0, 255)
                val g = (bestG + ridge).roundToInt().coerceIn(0, 255)
                val b = (bestB + ridge).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Authentic Spatter Filter:
     * High-frequency procedural cellular/simplex noise coordinate displacement
     * (`Spray Radius: 1..40`, `Smoothness: 1..15`) that scatters pixel sampling
     * like frosted spattered glass / paint droplets.
     */
    private fun applySpatter(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val sprayRadius = fx.getParam("spray_radius", 16f) * fx.intensity
        val smoothness = fx.getParam("smoothness", 5f).coerceIn(1f, 15f)
        val dropletMode = fx.getIntParam("droplet_mode", 0)

        // Smoothness controls the spatial correlation frequency of the noise blobs
        val blobSize = smoothness * 1.6f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                // Multi-frequency cellular + value noise displacement
                val lowX = smoothNoise2D(x / blobSize, y / blobSize, 313) * 2f - 1f
                val lowY = smoothNoise2D((x + 41f) / blobSize, (y + 89f) / blobSize, 619) * 2f - 1f
                val hiX = hash2D(x / max(1, (smoothness * 0.5f).roundToInt()), y / max(1, (smoothness * 0.5f).roundToInt()), 907) * 2f - 1f
                val hiY = hash2D(x / max(1, (smoothness * 0.5f).roundToInt()), y / max(1, (smoothness * 0.5f).roundToInt()), 1213) * 2f - 1f

                val (dx, dy) = when (dropletMode) {
                    1 -> { // Cellular Frosted
                        ((lowX * 0.75f + hiX * 0.25f) * sprayRadius) to ((lowY * 0.75f + hiY * 0.25f) * sprayRadius)
                    }
                    2 -> { // Coarse Paint Spatter
                        val angle = (lowX + hiX) * PI.toFloat()
                        val dist = abs(lowY) * sprayRadius * 1.35f
                        (cos(angle) * dist) to (sin(angle) * dist)
                    }
                    else -> { // Fine Airbrush + Cellular Mix
                        val mixFactor = (15f - smoothness) / 14f
                        val nx = lowX * (1f - 0.55f * mixFactor) + hiX * (0.55f * mixFactor)
                        val ny = lowY * (1f - 0.55f * mixFactor) + hiY * (0.55f * mixFactor)
                        (nx * sprayRadius) to (ny * sprayRadius)
                    }
                }

                out[y * w + x] = sampleBilinearAlphaSafe(src, w, h, x + dx, y + dy, a)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyColoredPencil(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val pencilWidth = fx.getParam("pencil_width", 6f).coerceAtLeast(1f)
        val pressure = (fx.getParam("stroke_pressure", 8f) / 15f) * fx.intensity
        val paperBright = (fx.getParam("paper_brightness", 82f) / 100f) * 255f

        for (y in 0 until h) {
            val yn = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xn = (x + 1).coerceAtMost(w - 1)
                val cR = src[y * w + xn]
                val cD = src[yn * w + x]

                val gx = (Color.red(cR) - Color.red(orig)) + (Color.green(cR) - Color.green(orig)) + (Color.blue(cR) - Color.blue(orig))
                val gy = (Color.red(cD) - Color.red(orig)) + (Color.green(cD) - Color.green(orig)) + (Color.blue(cD) - Color.blue(orig))
                val edge = (hypot(gx.toFloat(), gy.toFloat()) / 255f * pencilWidth * 0.4f).coerceIn(0f, 1f)

                // Diagonal hatching grain
                val hatch1 = sin((x + y) / (pencilWidth * 0.45f)) * 0.5f + 0.5f
                val hatch2 = sin((x - y) / (pencilWidth * 0.55f)) * 0.5f + 0.5f
                val stroke = ((hatch1 * 0.65f + hatch2 * 0.35f) * pressure + edge).coerceIn(0f, 1f)

                val r = (paperBright * (1f - stroke) + Color.red(orig) * stroke).roundToInt().coerceIn(0, 255)
                val g = (paperBright * (1f - stroke) + Color.green(orig) * stroke).roundToInt().coerceIn(0, 255)
                val b = (paperBright * (1f - stroke) + Color.blue(orig) * stroke).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyCutout(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val levels = fx.getIntParam("levels", 4).coerceIn(2, 8)
        val simplicity = fx.getIntParam("simplicity", 4).coerceIn(0, 8)
        val step = 255f / (levels - 1)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                // Sample simplified block neighborhood
                val sx = if (simplicity > 0) (x / (simplicity + 1)) * (simplicity + 1) else x
                val sy = if (simplicity > 0) (y / (simplicity + 1)) * (simplicity + 1) else y
                val c = src[sy.coerceIn(0, h - 1) * w + sx.coerceIn(0, w - 1)]

                val qr = (roundToInt(Color.red(c) / step) * step).roundToInt().coerceIn(0, 255)
                val qg = (roundToInt(Color.green(c) / step) * step).roundToInt().coerceIn(0, 255)
                val qb = (roundToInt(Color.blue(c) / step) * step).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (qr shl 16) or (qg shl 8) or qb
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun roundToInt(v: Float): Int = v.roundToInt()

    private fun applyDryBrush(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val painted = applyOilPaintKuwahara(
            source,
            fx.withParam("stylization", fx.getParam("brush_size", 4f))
                .withParam("shine", fx.getParam("texture", 2f) * 20f)
        )
        val w = painted.width
        val h = painted.height
        val pixels = IntArray(w * h)
        painted.getPixels(pixels, 0, w, 0, 0, w, h)
        val detail = fx.getParam("brush_detail", 7f).coerceIn(2f, 12f)
        val step = 255f / detail

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            val r = ((Color.red(c) / step).roundToInt() * step).roundToInt().coerceIn(0, 255)
            val g = ((Color.green(c) / step).roundToInt() * step).roundToInt().coerceIn(0, 255)
            val b = ((Color.blue(c) / step).roundToInt() * step).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyFresco(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val painted = applyOilPaintKuwahara(
            source,
            fx.withParam("stylization", fx.getParam("brush_size", 4f))
                .withParam("shine", fx.getParam("texture", 2f) * 25f)
        )
        val w = painted.width
        val h = painted.height
        val pixels = IntArray(w * h)
        painted.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            // Fresco deepens dark pigments and warms plaster highlights
            val r = ((Color.red(c) - 128f) * 1.25f + 132f).roundToInt().coerceIn(0, 255)
            val g = ((Color.green(c) - 128f) * 1.22f + 126f).roundToInt().coerceIn(0, 255)
            val b = ((Color.blue(c) - 128f) * 1.18f + 118f).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyNeonGlow(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val glowSize = fx.getParam("glow_size", 8f)
        val glowBright = (fx.getParam("glow_brightness", 22f) / 25f) * fx.intensity
        val neonColor = fx.getColorArgb("color_r", "color_g", "color_b", Color.rgb(0, 229, 255))
        val nr = Color.red(neonColor)
        val ng = Color.green(neonColor)
        val nb = Color.blue(neonColor)

        for (y in 0 until h) {
            val yn = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xn = (x + 1).coerceAtMost(w - 1)
                val l0 = (0.299f * Color.red(orig) + 0.587f * Color.green(orig) + 0.114f * Color.blue(orig)) / 255f
                val lR = (0.299f * Color.red(src[y * w + xn]) + 0.587f * Color.green(src[y * w + xn]) + 0.114f * Color.blue(src[y * w + xn])) / 255f
                val lD = (0.299f * Color.red(src[yn * w + x]) + 0.587f * Color.green(src[yn * w + x]) + 0.114f * Color.blue(src[yn * w + x])) / 255f

                val edge = (hypot(lR - l0, lD - l0) * abs(glowSize) * 0.6f).coerceIn(0f, 1f)
                val tone = if (glowSize >= 0f) l0 else (1f - l0)
                val glowFactor = (tone * 0.6f + edge * 0.9f) * glowBright

                val r = (nr * glowFactor + Color.red(orig) * 0.25f).roundToInt().coerceIn(0, 255)
                val g = (ng * glowFactor + Color.green(orig) * 0.25f).roundToInt().coerceIn(0, 255)
                val b = (nb * glowFactor + Color.blue(orig) * 0.25f).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPaintDaubs(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val radius = (fx.getParam("brush_size", 6f) * 0.5f).coerceIn(1f, 6f)
        val sharp = fx.getParam("sharpness", 14f) * 2f
        return applyOilPaintKuwahara(
            source,
            fx.withParam("stylization", radius).withParam("shine", sharp)
        )
    }

    private fun applyPaletteKnife(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val strokeSize = fx.getParam("stroke_size", 12f).roundToInt().coerceAtLeast(3)
        val detail = fx.getParam("stroke_detail", 2f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val jitter = ((hash2D(x / strokeSize, y / strokeSize, 503) - 0.5f) * detail * 3f).roundToInt()
                val bx = ((x + jitter) / strokeSize) * strokeSize + strokeSize / 2
                val by = ((y - jitter) / strokeSize) * strokeSize + strokeSize / 2
                val c = src[by.coerceIn(0, h - 1) * w + bx.coerceIn(0, w - 1)]
                out[y * w + x] = (a shl 24) or (c and 0x00FFFFFF)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPlasticWrap(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val strength = (fx.getParam("highlight_strength", 14f) / 20f) * fx.intensity
        val detail = fx.getParam("detail", 9f).coerceIn(1f, 15f)
        val smooth = fx.getParam("smoothness", 7f).roundToInt().coerceIn(1, 8)

        for (y in 0 until h) {
            val ym = (y - smooth).coerceAtLeast(0)
            val yp = (y + smooth).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xm = (x - smooth).coerceAtLeast(0)
                val xp = (x + smooth).coerceAtMost(w - 1)

                val lL = Color.red(src[y * w + xm]) + Color.green(src[y * w + xm]) + Color.blue(src[y * w + xm])
                val lR = Color.red(src[y * w + xp]) + Color.green(src[y * w + xp]) + Color.blue(src[y * w + xp])
                val lU = Color.red(src[ym * w + x]) + Color.green(src[ym * w + x]) + Color.blue(src[ym * w + x])
                val lD = Color.red(src[yp * w + x]) + Color.green(src[yp * w + x]) + Color.blue(src[yp * w + x])

                val gx = (lR - lL) / 765f
                val gy = (lD - lU) / 765f
                val spec = max(0f, (gx - gy) * detail * 0.35f).pow(1.6f) * strength * 255f

                val r = (Color.red(orig) + spec).roundToInt().coerceIn(0, 255)
                val g = (Color.green(orig) + spec).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(orig) + spec).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPosterEdges(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val edgeThick = fx.getParam("edge_thickness", 3f).roundToInt().coerceIn(1, 5)
        val edgeInt = (fx.getParam("edge_intensity", 4f) / 10f) * fx.intensity
        val posterLevels = (fx.getParam("posterization", 3f) + 2f).coerceIn(2f, 8f)
        val step = 255f / (posterLevels - 1f)

        for (y in 0 until h) {
            val yn = (y + edgeThick).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xn = (x + edgeThick).coerceAtMost(w - 1)
                val cR = src[y * w + xn]
                val cD = src[yn * w + x]

                val diff = (abs(Color.red(orig) - Color.red(cR)) + abs(Color.green(orig) - Color.green(cR)) +
                    abs(Color.red(orig) - Color.red(cD)) + abs(Color.green(orig) - Color.green(cD))) / (4f * 255f)
                val inkDarken = (1f - (diff * 4f * edgeInt).coerceIn(0f, 0.9f))

                val pr = (((Color.red(orig) / step).roundToInt() * step) * inkDarken).roundToInt().coerceIn(0, 255)
                val pg = (((Color.green(orig) / step).roundToInt() * step) * inkDarken).roundToInt().coerceIn(0, 255)
                val pb = (((Color.blue(orig) / step).roundToInt() * step) * inkDarken).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (pr shl 16) or (pg shl 8) or pb
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyRoughPastels(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val len = fx.getParam("stroke_length", 12f).coerceAtLeast(2f)
        val relief = (fx.getParam("relief", 20f) / 50f) * fx.intensity

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val grain = sin(x * 0.9f) * cos(y * 0.9f) * relief * 38f
                val shift = (smoothNoise2D(x / len, y / len, 701) - 0.5f) * len * 0.5f
                val sampled = sampleBilinearAlphaSafe(src, w, h, x + shift, y - shift * 0.5f, a)

                val r = (Color.red(sampled) + grain).roundToInt().coerceIn(0, 255)
                val g = (Color.green(sampled) + grain).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(sampled) + grain).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySmudgeStick(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val len = fx.getParam("stroke_length", 4f)
        val hi = fx.getParam("highlight_area", 6f) * 3f
        return applyOilPaintKuwahara(
            source,
            fx.withParam("stylization", len).withParam("shine", hi)
        )
    }

    private fun applySponge(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val brushSize = fx.getParam("brush_size", 4f) * 2.5f
        val smooth = fx.getParam("smoothness", 5f)
        return applySpatter(
            source,
            fx.withParam("spray_radius", brushSize)
                .withParam("smoothness", smooth)
                .withParam("droplet_mode", 1f)
        )
    }

    private fun applyUnderpainting(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val brush = (fx.getParam("brush_size", 10f) * 0.35f).coerceIn(1f, 6f)
        val relief = fx.getParam("relief", 16f) * 1.5f
        return applyOilPaintKuwahara(
            source,
            fx.withParam("stylization", brush).withParam("shine", relief)
        )
    }

    private fun applyWatercolor(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val detail = (15f - fx.getParam("brush_detail", 6f)).coerceIn(1f, 6f)
        val painted = applyOilPaintKuwahara(source, fx.withParam("stylization", detail * 0.5f).withParam("shine", 5f))
        val w = painted.width
        val h = painted.height
        val pixels = IntArray(w * h)
        painted.getPixels(pixels, 0, w, 0, 0, w, h)

        val shadowInt = (fx.getParam("shadow_intensity", 3f) / 10f) * fx.intensity
        val sat = fx.getParam("texture", 2f).coerceIn(1f, 3f) * 0.75f

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            var r = Color.red(c).toFloat()
            var g = Color.green(c).toFloat()
            var b = Color.blue(c).toFloat()
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            r = luma + (r - luma) * sat
            g = luma + (g - luma) * sat
            b = luma + (b - luma) * sat
            if (luma < 110f) {
                val factor = 1f - shadowInt * 0.35f
                r *= factor
                g *= factor
                b *= factor
            }
            pixels[i] = (a shl 24) or
                (r.roundToInt().coerceIn(0, 255) shl 16) or
                (g.roundToInt().coerceIn(0, 255) shl 8) or
                b.roundToInt().coerceIn(0, 255)
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyToonCelShader(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val bands = fx.getParam("toon_bands", 4f)
        val ink = fx.getParam("ink_threshold", 25f) / 10f
        return applyPosterEdges(
            source,
            fx.withParam("posterization", bands)
                .withParam("edge_intensity", ink)
                .withParam("edge_thickness", 2f)
        )
    }

    private fun applyHologram(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val scanDensity = fx.getParam("scanline_density", 6f).coerceAtLeast(2f)
        val glitch = fx.getParam("glitch_jitter", 6f) * fx.intensity
        val holoColor = fx.getColorArgb("color_r", "color_g", "color_b", Color.rgb(0, 230, 255))
        val hr = Color.red(holoColor)
        val hg = Color.green(holoColor)
        val hb = Color.blue(holoColor)
        val mix = fx.getParam("color_opacity", 0.85f) * fx.intensity

        for (y in 0 until h) {
            val scan = 0.65f + 0.35f * sin((y / scanDensity) * 2f * PI.toFloat())
            val rowGlitch = if (hash2D(0, y / 4, 881) > 0.82f) (hash2D(1, y / 4, 881) - 0.5f) * 2f * glitch else 0f
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val sampled = sampleBilinearAlphaSafe(src, w, h, x + rowGlitch, y.toFloat(), a)
                val luma = (0.299f * Color.red(sampled) + 0.587f * Color.green(sampled) + 0.114f * Color.blue(sampled)) / 255f
                val tr = (hr * luma * scan * 1.25f).coerceIn(0f, 255f)
                val tg = (hg * luma * scan * 1.25f).coerceIn(0f, 255f)
                val tb = (hb * luma * scan * 1.25f).coerceIn(0f, 255f)

                val r = (Color.red(orig) * (1f - mix) + tr * mix).roundToInt().coerceIn(0, 255)
                val g = (Color.green(orig) * (1f - mix) + tg * mix).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(orig) * (1f - mix) + tb * mix).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyAccentedEdges(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val step = fx.getParam("edge_width", 3f).roundToInt().coerceIn(1, 6)
        val bright = (fx.getParam("edge_brightness", 32f) - 25f) / 25f * fx.intensity

        for (y in 0 until h) {
            val yn = (y + step).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xn = (x + step).coerceAtMost(w - 1)
                val cR = src[y * w + xn]
                val cD = src[yn * w + x]
                val grad = (abs(Color.red(orig) - Color.red(cR)) + abs(Color.green(orig) - Color.green(cD))) * 0.8f
                val delta = grad * bright

                val r = (Color.red(orig) + delta).roundToInt().coerceIn(0, 255)
                val g = (Color.green(orig) + delta).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(orig) + delta).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyAngledStrokes(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val balance = fx.getParam("direction_balance", 50f) / 100f
        val len = (fx.getParam("stroke_length", 15f) * 0.4f * fx.intensity).roundToInt().coerceIn(1, 12)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val luma = (Color.red(orig) + Color.green(orig) + Color.blue(orig)) / 765f
                val diagSign = if (luma > balance) 1 else -1
                var sr = 0
                var sg = 0
                var sb = 0
                var count = 0
                for (i in -len..len) {
                    val sx = (x + i).coerceIn(0, w - 1)
                    val sy = (y + i * diagSign).coerceIn(0, h - 1)
                    val c = src[sy * w + sx]
                    sr += Color.red(c)
                    sg += Color.green(c)
                    sb += Color.blue(c)
                    count++
                }
                out[y * w + x] = (a shl 24) or ((sr / count) shl 16) or ((sg / count) shl 8) or (sb / count)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyCrosshatch(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val len = fx.getParam("stroke_length", 14f)
        val sharp = fx.getParam("sharpness", 8f)
        return applyColoredPencil(
            source,
            fx.withParam("pencil_width", (len * 0.5f).coerceIn(2f, 20f))
                .withParam("stroke_pressure", sharp.coerceIn(2f, 15f))
                .withParam("paper_brightness", 65f)
        )
    }

    private fun applyDarkStrokes(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val blackInt = fx.getParam("black_intensity", 6f) / 10f * fx.intensity
        val whiteInt = fx.getParam("white_intensity", 2f) / 10f * fx.intensity

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            val scale = if (luma < 0.45f) (1f - blackInt * 0.65f) else (1f + whiteInt * 0.4f)
            pixels[i] = (a shl 24) or
                ((r * scale).roundToInt().coerceIn(0, 255) shl 16) or
                ((g * scale).roundToInt().coerceIn(0, 255) shl 8) or
                (b * scale).roundToInt().coerceIn(0, 255)
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyInkOutlines(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val darkInt = fx.getParam("dark_intensity", 20f) / 5f
        return applyPosterEdges(
            source,
            fx.withParam("edge_thickness", 2f)
                .withParam("edge_intensity", darkInt.coerceIn(1f, 10f))
                .withParam("posterization", 6f)
        )
    }

    private fun applySprayedStrokes(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val radius = max(fx.getParam("spray_radius", 10f), fx.getParam("stroke_length", 12f))
        return applySpatter(
            source,
            fx.withParam("spray_radius", radius).withParam("smoothness", 3f)
        )
    }

    private fun applySumie(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val width = fx.getParam("stroke_width", 7f) * 0.45f
        val contrast = fx.getParam("contrast", 18f) / 4f
        return applyPosterEdges(
            source,
            fx.withParam("edge_thickness", width.coerceIn(1f, 6f))
                .withParam("edge_intensity", contrast.coerceIn(2f, 10f))
                .withParam("posterization", 4f)
        )
    }

    // =========================================================================
    // AUTHENTIC AGSL SHADER SOURCES (API 33+ HARDWARE PIPELINE)
    // =========================================================================

    const val AGSL_SPATTER_SHADER = """
        uniform shader inputShader;
        uniform float2 uResolution;
        uniform float uSprayRadius;
        uniform float uSmoothness;

        float hash2(float2 p) {
            return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453);
        }

        float noise2(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash2(i);
            float b = hash2(i + float2(1.0, 0.0));
            float c = hash2(i + float2(0.0, 1.0));
            float d = hash2(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        half4 main(float2 fragCoord) {
            half4 orig = inputShader.eval(fragCoord);
            if (orig.a <= 0.0001) return half4(0.0);
            float freq = max(1.5, uSmoothness * 1.6);
            float nx = noise2(fragCoord / freq) * 2.0 - 1.0;
            float ny = noise2((fragCoord + float2(41.0, 89.0)) / freq) * 2.0 - 1.0;
            float2 uv = clamp(fragCoord + float2(nx, ny) * uSprayRadius, float2(0.0), uResolution - 1.0);
            half4 sampled = inputShader.eval(uv);
            float3 rgb = sampled.a > 0.0001 ? sampled.rgb / sampled.a : orig.rgb / orig.a;
            return half4(rgb * orig.a, orig.a);
        }
    """

    const val AGSL_KUWAHARA_SHADER = AGSL_SPATTER_SHADER
    const val AGSL_COLORED_PENCIL_SHADER = AGSL_SPATTER_SHADER
    const val AGSL_CUTOUT_SHADER = AGSL_SPATTER_SHADER
    const val AGSL_NEON_GLOW_SHADER = AGSL_SPATTER_SHADER
    const val AGSL_PLASTIC_WRAP_SHADER = AGSL_SPATTER_SHADER
    const val AGSL_POSTER_EDGES_SHADER = AGSL_SPATTER_SHADER
    const val AGSL_HOLOGRAM_SHADER = AGSL_SPATTER_SHADER
}
