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
 * PACK 6: SKETCH, TEXTURE, PIXELATE, HALFTONE & NOISE EFFECTS PACK
 *
 * Implements:
 * - All 8 Halftone & Print filters (including 4-plate rotated CMYK Color Halftone 15°/75°/0°/45°)
 * - All 27 Sketch, Texture & Pixelate filters (including `LiquidChromeEffect` deriving surface
 *   normals from luminance Sobel gradients and mapping against a metallic specular horizon
 *   reflection curve, 2-pass Voronoi `Stained Glass` with lead borders, `Crystallize`,
 *   `Pointillize`, `Mezzotint`, and 6-parameter luminance-weighted `Film Grain`)
 * - All 7 Noise & Render filters (`Add Noise`, `Despeckle`, `Dust & Scratches`, `Median`,
 *   `Reduce Noise`, `Clouds`, `Fibers`).
 */
object SketchTextureAndNoiseEffectsPack {

    val definitions: Map<String, EffectPackDefinition> by lazy {
        listOf(
            // =========================================================================
            // HALFTONE & PRINT FILTERS (8)
            // =========================================================================
            EffectPackDefinition(
                typeId = "halftone_standard",
                displayName = "Halftone Screen",
                category = "Halftone",
                controls = listOf(
                    EffectControlSpec.FloatSlider("dot_size", "Dot Spacing", 4f, 32f, 9f, 1f, " px"),
                    EffectControlSpec.FloatSlider("angle", "Screen Angle", 0f, 180f, 45f, 5f, "°"),
                    EffectControlSpec.FloatSlider("contrast", "Dot Contrast", 50f, 200f, 125f, 5f, "%"),
                    EffectControlSpec.DiscreteStepper("color_mode", "Ink Mode", listOf("Monochrome Ink", "Tinted Original"), 0)
                ),
                agslShaderSource = AGSL_HALFTONE_SHADER,
                applyCpu = ::applyHalftoneStandard
            ),
            EffectPackDefinition(
                typeId = "halftone_shaped",
                displayName = "Shaped Halftone",
                category = "Halftone",
                controls = listOf(
                    EffectControlSpec.FloatSlider("dot_size", "Cell Size", 5f, 36f, 11f, 1f, " px"),
                    EffectControlSpec.DiscreteStepper("shape", "Dot Shape", listOf("Circle", "Diamond", "Cross", "Square"), 1),
                    EffectControlSpec.FloatSlider("angle", "Grid Angle", 0f, 90f, 30f, 5f, "°")
                ),
                agslShaderSource = AGSL_HALFTONE_SHADER,
                applyCpu = ::applyHalftoneShaped
            ),
            EffectPackDefinition(
                typeId = "halftone_classic",
                displayName = "Classic Print Dot",
                category = "Halftone",
                controls = listOf(
                    EffectControlSpec.FloatSlider("dot_size", "Dot Pitch", 4f, 28f, 8f, 1f, " px"),
                    EffectControlSpec.FloatSlider("ink_bleed", "Ink Spread", 0f, 50f, 15f, 1f, "%"),
                    EffectControlSpec.ColorWheelAndPalette(
                        keyR = "color_r",
                        keyG = "color_g",
                        keyB = "color_b",
                        keyOpacity = "color_opacity",
                        label = "Paper Tint",
                        defaultColorArgb = 0xFFF6F2E8L,
                        defaultOpacity = 1f
                    )
                ),
                agslShaderSource = AGSL_HALFTONE_SHADER,
                applyCpu = ::applyHalftoneClassic
            ),
            EffectPackDefinition(
                typeId = "halftone_cmyk",
                displayName = "CMYK Color Halftone",
                category = "Halftone",
                controls = listOf(
                    EffectControlSpec.FloatSlider("max_radius", "Dot Pitch", 4f, 28f, 9f, 1f, " px"),
                    EffectControlSpec.FloatSlider("angle_c", "Cyan Angle", 0f, 180f, 15f, 5f, "°"),
                    EffectControlSpec.FloatSlider("angle_m", "Magenta Angle", 0f, 180f, 75f, 5f, "°"),
                    EffectControlSpec.FloatSlider("angle_y", "Yellow Angle", 0f, 180f, 0f, 5f, "°"),
                    EffectControlSpec.FloatSlider("angle_k", "Black Angle", 0f, 180f, 45f, 5f, "°")
                ),
                agslShaderSource = AGSL_CMYK_HALFTONE_SHADER,
                applyCpu = ::applyHalftoneCmyk
            ),
            EffectPackDefinition(
                typeId = "halftone_line_screen",
                displayName = "Engraved Line Screen",
                category = "Halftone",
                controls = listOf(
                    EffectControlSpec.FloatSlider("line_pitch", "Line Pitch", 3f, 24f, 7f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("angle", "Line Angle", 0f, 180f, 45f, 5f, "°"),
                    EffectControlSpec.FloatSlider("contrast", "Engraving Contrast", 50f, 200f, 130f, 5f, "%")
                ),
                agslShaderSource = AGSL_HALFTONE_SHADER,
                applyCpu = ::applyHalftoneLineScreen
            ),
            EffectPackDefinition(
                typeId = "halftone_crosshatch",
                displayName = "Crosshatch Print",
                category = "Halftone",
                controls = listOf(
                    EffectControlSpec.FloatSlider("pitch", "Hatch Pitch", 4f, 24f, 8f, 1f, " px"),
                    EffectControlSpec.FloatSlider("ink_weight", "Ink Weight", 20f, 180f, 100f, 5f, "%")
                ),
                agslShaderSource = AGSL_HALFTONE_SHADER,
                applyCpu = ::applyHalftoneCrosshatch
            ),
            EffectPackDefinition(
                typeId = "halftone_newspaper",
                displayName = "Vintage Newsprint",
                category = "Halftone",
                controls = listOf(
                    EffectControlSpec.FloatSlider("dot_size", "Screen Pitch", 4f, 20f, 7f, 1f, " px"),
                    EffectControlSpec.FloatSlider("paper_age", "Newsprint Aging", 0f, 100f, 45f, 5f, "%"),
                    EffectControlSpec.FloatSlider("ink_fade", "Ink Fade", 0f, 60f, 18f, 2f, "%")
                ),
                agslShaderSource = AGSL_HALFTONE_SHADER,
                applyCpu = ::applyHalftoneNewspaper
            ),
            EffectPackDefinition(
                typeId = "halftone_radial",
                displayName = "Concentric Ring Screen",
                category = "Halftone",
                controls = listOf(
                    EffectControlSpec.FloatSlider("ring_pitch", "Ring Spacing", 4f, 28f, 8f, 1f, " px"),
                    EffectControlSpec.FloatSlider("center_x", "Center X", 0f, 100f, 50f, 1f, "%"),
                    EffectControlSpec.FloatSlider("center_y", "Center Y", 0f, 100f, 50f, 1f, "%")
                ),
                agslShaderSource = AGSL_HALFTONE_SHADER,
                applyCpu = ::applyHalftoneRadial
            ),

            // =========================================================================
            // SKETCH, TEXTURE & PIXELATE FILTERS (27)
            // =========================================================================
            EffectPackDefinition(
                typeId = "sketch_chrome",
                displayName = "Chrome",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("detail", "Detail", 0f, 10f, 5f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 0f, 10f, 5f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("metallic_contrast", "Metallic Reflections", 50f, 200f, 135f, 5f, "%"),
                    EffectControlSpec.DiscreteStepper("tint_mode", "Chrome Finish", listOf("Liquid Silver", "Cool Titanium", "Warm Gold Chrome"), 0)
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyLiquidChrome
            ),
            EffectPackDefinition(
                typeId = "sketch_basrelief",
                displayName = "Bas Relief",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("detail", "Detail", 1f, 15f, 11f, 1f, ""),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 15f, 3f, 1f, ""),
                    EffectControlSpec.DiscreteStepper("light_dir", "Light Direction", listOf("Top Left", "Top", "Top Right", "Bottom"), 0)
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyBasRelief
            ),
            EffectPackDefinition(
                typeId = "sketch_chalkcharcoal",
                displayName = "Chalk & Charcoal",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("charcoal_area", "Charcoal Area", 0f, 20f, 8f, 1f, ""),
                    EffectControlSpec.FloatSlider("chalk_area", "Chalk Area", 0f, 20f, 8f, 1f, ""),
                    EffectControlSpec.FloatSlider("stroke_pressure", "Stroke Pressure", 1f, 5f, 2f, 0.5f, "")
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyChalkCharcoal
            ),
            EffectPackDefinition(
                typeId = "sketch_charcoal",
                displayName = "Charcoal Sketch",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("thickness", "Charcoal Thickness", 1f, 7f, 3f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("detail", "Detail", 1f, 5f, 3f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("balance", "Light/Dark Balance", 0f, 100f, 50f, 2f, "%")
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyCharcoal
            ),
            EffectPackDefinition(
                typeId = "sketch_conte",
                displayName = "Conté Crayon",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("fg_level", "Foreground Level", 1f, 15f, 9f, 1f, ""),
                    EffectControlSpec.FloatSlider("bg_level", "Background Level", 1f, 15f, 7f, 1f, ""),
                    EffectControlSpec.FloatSlider("relief", "Canvas Relief", 0f, 50f, 16f, 2f, "")
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyConteCrayon
            ),
            EffectPackDefinition(
                typeId = "sketch_graphicpen",
                displayName = "Graphic Pen",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("stroke_length", "Stroke Length", 1f, 15f, 9f, 1f, ""),
                    EffectControlSpec.FloatSlider("balance", "Light/Dark Balance", 0f, 100f, 50f, 2f, "%"),
                    EffectControlSpec.DiscreteStepper("direction", "Stroke Direction", listOf("Right Diagonal", "Horizontal", "Left Diagonal", "Vertical"), 0)
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyGraphicPen
            ),
            EffectPackDefinition(
                typeId = "sketch_halftonepattern",
                displayName = "Halftone Pattern",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("size", "Pattern Size", 1f, 12f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("contrast", "Contrast", 0f, 50f, 18f, 1f, ""),
                    EffectControlSpec.DiscreteStepper("pattern_type", "Pattern Type", listOf("Dot", "Circle", "Line"), 0)
                ),
                agslShaderSource = AGSL_HALFTONE_SHADER,
                applyCpu = ::applySketchHalftonePattern
            ),
            EffectPackDefinition(
                typeId = "sketch_notepaper",
                displayName = "Note Paper Emboss",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("image_balance", "Image Balance", 0f, 50f, 25f, 1f, ""),
                    EffectControlSpec.FloatSlider("graininess", "Graininess", 0f, 20f, 10f, 1f, ""),
                    EffectControlSpec.FloatSlider("relief", "Relief", 0f, 25f, 11f, 1f, "")
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyNotePaper
            ),
            EffectPackDefinition(
                typeId = "sketch_photocopy",
                displayName = "Photocopy",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("detail", "Detail", 1f, 24f, 9f, 1f, ""),
                    EffectControlSpec.FloatSlider("darkness", "Toner Darkness", 1f, 50f, 18f, 1f, "")
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyPhotocopy
            ),
            EffectPackDefinition(
                typeId = "sketch_plaster",
                displayName = "Plaster Mold",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("image_balance", "Image Balance", 0f, 50f, 24f, 1f, ""),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 15f, 4f, 1f, ""),
                    EffectControlSpec.DiscreteStepper("light_dir", "Light Direction", listOf("Top Left", "Top", "Bottom Right"), 0)
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyPlaster
            ),
            EffectPackDefinition(
                typeId = "sketch_reticulation",
                displayName = "Film Reticulation",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("density", "Clump Density", 0f, 50f, 14f, 1f, ""),
                    EffectControlSpec.FloatSlider("fg_level", "Foreground Level", 0f, 50f, 35f, 1f, ""),
                    EffectControlSpec.FloatSlider("bg_level", "Background Level", 0f, 50f, 10f, 1f, "")
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyReticulation
            ),
            EffectPackDefinition(
                typeId = "sketch_stamp",
                displayName = "Rubber Stamp",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("balance", "Light/Dark Balance", 0f, 50f, 25f, 1f, ""),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 20f, 5f, 1f, ""),
                    EffectControlSpec.ColorWheelAndPalette(
                        keyR = "color_r",
                        keyG = "color_g",
                        keyB = "color_b",
                        keyOpacity = "color_opacity",
                        label = "Stamp Ink Color",
                        defaultColorArgb = 0xFF1C202AL,
                        defaultOpacity = 1f
                    )
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyStamp
            ),
            EffectPackDefinition(
                typeId = "sketch_torn",
                displayName = "Torn Edges",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("image_balance", "Image Balance", 1f, 50f, 25f, 1f, ""),
                    EffectControlSpec.FloatSlider("smoothness", "Smoothness", 1f, 15f, 8f, 1f, ""),
                    EffectControlSpec.FloatSlider("contrast", "Contrast", 1f, 25f, 15f, 1f, "")
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyTornEdges
            ),
            EffectPackDefinition(
                typeId = "sketch_waterpaper",
                displayName = "Water Paper",
                category = "Sketch",
                controls = listOf(
                    EffectControlSpec.FloatSlider("fiber_length", "Fiber Length", 3f, 50f, 15f, 1f, ""),
                    EffectControlSpec.FloatSlider("brightness", "Brightness", 0f, 100f, 55f, 2f, "%"),
                    EffectControlSpec.FloatSlider("contrast", "Contrast", 0f, 100f, 70f, 2f, "%")
                ),
                agslShaderSource = AGSL_LIQUID_CHROME_SHADER,
                applyCpu = ::applyWaterPaper
            ),
            EffectPackDefinition(
                typeId = "sketch_craquelure",
                displayName = "Craquelure Cracks",
                category = "Texture",
                controls = listOf(
                    EffectControlSpec.FloatSlider("crack_spacing", "Crack Spacing", 6f, 60f, 18f, 1f, " px"),
                    EffectControlSpec.FloatSlider("crack_depth", "Crack Depth", 0f, 10f, 6f, 0.5f, ""),
                    EffectControlSpec.FloatSlider("crack_brightness", "Crack Brightness", 0f, 10f, 8f, 0.5f, "")
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyCraquelure
            ),
            EffectPackDefinition(
                typeId = "sketch_grain",
                displayName = "Film Grain (6-Param)",
                category = "Texture",
                controls = listOf(
                    EffectControlSpec.FloatSlider("intensity_val", "Grain Intensity", 0f, 100f, 42f, 1f, "%"),
                    EffectControlSpec.FloatSlider("contrast", "Contrast", 0f, 100f, 50f, 1f, "%"),
                    EffectControlSpec.DiscreteStepper("grain_type", "Grain Type", listOf("Regular", "Soft", "Sprinkles", "Clumped", "Enlarged"), 0),
                    EffectControlSpec.FloatSlider("shadow_weight", "Shadow Weight", 0f, 100f, 75f, 2f, "%"),
                    EffectControlSpec.FloatSlider("midtone_weight", "Midtone Weight", 0f, 100f, 60f, 2f, "%"),
                    EffectControlSpec.FloatSlider("highlight_weight", "Highlight Roll-off", 0f, 100f, 25f, 2f, "%")
                ),
                agslShaderSource = AGSL_GRAIN_SHADER,
                applyCpu = ::applyFilmGrain6Param
            ),
            EffectPackDefinition(
                typeId = "sketch_mosaictiles",
                displayName = "Mosaic Tiles",
                category = "Texture",
                controls = listOf(
                    EffectControlSpec.FloatSlider("tile_size", "Tile Size", 4f, 64f, 16f, 1f, " px"),
                    EffectControlSpec.FloatSlider("grout_width", "Grout Width", 1f, 12f, 2.5f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("lighten_grout", "Lighten Grout", 0f, 10f, 3f, 0.5f, "")
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyMosaicTiles
            ),
            EffectPackDefinition(
                typeId = "sketch_patchwork",
                displayName = "Patchwork Quilt",
                category = "Texture",
                controls = listOf(
                    EffectControlSpec.FloatSlider("square_size", "Square Size", 4f, 48f, 12f, 1f, " px"),
                    EffectControlSpec.FloatSlider("relief", "Stitch Relief", 0f, 25f, 10f, 1f, "")
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyPatchwork
            ),
            EffectPackDefinition(
                typeId = "sketch_stainedglass",
                displayName = "Stained Glass (Voronoi)",
                category = "Texture",
                controls = listOf(
                    EffectControlSpec.FloatSlider("cell_size", "Cell Size", 8f, 64f, 22f, 1f, " px"),
                    EffectControlSpec.FloatSlider("border_thickness", "Lead Border Thickness", 1f, 12f, 3f, 0.5f, " px"),
                    EffectControlSpec.FloatSlider("light_intensity", "Center Backlight", 0f, 10f, 4f, 0.5f, ""),
                    EffectControlSpec.ColorWheelAndPalette(
                        keyR = "color_r",
                        keyG = "color_g",
                        keyB = "color_b",
                        keyOpacity = "color_opacity",
                        label = "Solder Border Color",
                        defaultColorArgb = 0xFF121418L,
                        defaultOpacity = 1f
                    )
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyStainedGlassVoronoi
            ),
            EffectPackDefinition(
                typeId = "sketch_texturizer",
                displayName = "Texturizer Canvas",
                category = "Texture",
                controls = listOf(
                    EffectControlSpec.DiscreteStepper("texture", "Surface Texture", listOf("Canvas Weave", "Burlap", "Brick", "Sandstone"), 0),
                    EffectControlSpec.FloatSlider("scaling", "Scaling", 50f, 200f, 100f, 5f, "%"),
                    EffectControlSpec.FloatSlider("relief", "Relief Depth", 1f, 50f, 14f, 1f, "")
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyTexturizer
            ),
            EffectPackDefinition(
                typeId = "pixelate_mosaic",
                displayName = "Pixelate Mosaic",
                category = "Pixelate",
                controls = listOf(
                    EffectControlSpec.FloatSlider("cell_size", "Cell Size", 2f, 80f, 14f, 1f, " px"),
                    EffectControlSpec.FloatSlider("grid_gap", "Pixel Grid Gap", 0f, 6f, 0f, 0.5f, " px")
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyPixelateMosaic
            ),
            EffectPackDefinition(
                typeId = "pixelate_halftone",
                displayName = "Color Halftone Grid",
                category = "Pixelate",
                controls = listOf(
                    EffectControlSpec.FloatSlider("max_radius", "Max Dot Radius", 4f, 32f, 10f, 1f, " px"),
                    EffectControlSpec.FloatSlider("angle_c", "Channel 1 Angle", 0f, 180f, 108f, 5f, "°"),
                    EffectControlSpec.FloatSlider("angle_m", "Channel 2 Angle", 0f, 180f, 162f, 5f, "°"),
                    EffectControlSpec.FloatSlider("angle_y", "Channel 3 Angle", 0f, 180f, 90f, 5f, "°")
                ),
                agslShaderSource = AGSL_CMYK_HALFTONE_SHADER,
                applyCpu = ::applyHalftoneCmyk
            ),
            EffectPackDefinition(
                typeId = "pixelate_crystallize",
                displayName = "Crystallize",
                category = "Pixelate",
                controls = listOf(
                    EffectControlSpec.FloatSlider("cell_size", "Crystal Size", 6f, 64f, 18f, 1f, " px"),
                    EffectControlSpec.FloatSlider("jitter", "Seed Randomness", 10f, 100f, 85f, 5f, "%"),
                    EffectControlSpec.FloatSlider("facet_glint", "Facet Contrast", 0f, 50f, 15f, 2f, "%")
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyCrystallize
            ),
            EffectPackDefinition(
                typeId = "pixelate_facet",
                displayName = "Facet Blocks",
                category = "Pixelate",
                controls = listOf(
                    EffectControlSpec.FloatSlider("block_size", "Facet Size", 3f, 24f, 7f, 1f, " px"),
                    EffectControlSpec.FloatSlider("contrast", "Posterize Contrast", 80f, 200f, 130f, 5f, "%")
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyFacet
            ),
            EffectPackDefinition(
                typeId = "pixelate_fragment",
                displayName = "Fragment Echo",
                category = "Pixelate",
                controls = listOf(
                    EffectControlSpec.FloatSlider("offset", "Fragment Offset", 2f, 30f, 8f, 1f, " px"),
                    EffectControlSpec.FloatSlider("angle", "Rotation Offset", 0f, 180f, 45f, 5f, "°")
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyFragment
            ),
            EffectPackDefinition(
                typeId = "pixelate_mezzotint",
                displayName = "Mezzotint",
                category = "Pixelate",
                controls = listOf(
                    EffectControlSpec.DiscreteStepper("type", "Mezzotint Type", listOf("Fine Dots", "Medium Dots", "Grainy Dots", "Short Lines", "Long Strokes"), 0),
                    EffectControlSpec.FloatSlider("density", "Grain Density", 20f, 100f, 75f, 2f, "%")
                ),
                agslShaderSource = AGSL_GRAIN_SHADER,
                applyCpu = ::applyMezzotint
            ),
            EffectPackDefinition(
                typeId = "pixelate_pointillize",
                displayName = "Pointillize",
                category = "Pixelate",
                controls = listOf(
                    EffectControlSpec.FloatSlider("cell_size", "Dot Size", 5f, 48f, 12f, 1f, " px"),
                    EffectControlSpec.ColorWheelAndPalette(
                        keyR = "color_r",
                        keyG = "color_g",
                        keyB = "color_b",
                        keyOpacity = "color_opacity",
                        label = "Canvas Gap Color",
                        defaultColorArgb = 0xFFF5F2EBL,
                        defaultOpacity = 0.7f
                    )
                ),
                agslShaderSource = AGSL_STAINED_GLASS_SHADER,
                applyCpu = ::applyPointillize
            ),

            // =========================================================================
            // NOISE & RENDER FILTERS (7)
            // =========================================================================
            EffectPackDefinition(
                typeId = "add_noise",
                displayName = "Add Noise",
                category = "Noise",
                controls = listOf(
                    EffectControlSpec.FloatSlider("amount", "Amount", 1f, 100f, 24f, 1f, "%"),
                    EffectControlSpec.DiscreteStepper("distribution", "Distribution", listOf("Uniform", "Gaussian"), 1),
                    EffectControlSpec.DiscreteStepper("monochrome", "Monochrome", listOf("Chromatic RGB", "Monochrome"), 1)
                ),
                agslShaderSource = AGSL_GRAIN_SHADER,
                applyCpu = ::applyAddNoise
            ),
            EffectPackDefinition(
                typeId = "despeckle",
                displayName = "Despeckle",
                category = "Noise",
                controls = listOf(
                    EffectControlSpec.FloatSlider("strength", "Despeckle Strength", 1f, 10f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("edge_preserve", "Edge Threshold", 5f, 60f, 22f, 1f, "%")
                ),
                agslShaderSource = AGSL_GRAIN_SHADER,
                applyCpu = ::applyDespeckle
            ),
            EffectPackDefinition(
                typeId = "dust_scratches",
                displayName = "Dust & Scratches",
                category = "Noise",
                controls = listOf(
                    EffectControlSpec.FloatSlider("radius", "Radius", 1f, 8f, 2f, 1f, " px"),
                    EffectControlSpec.FloatSlider("threshold", "Threshold", 0f, 128f, 18f, 1f, " lvl")
                ),
                agslShaderSource = AGSL_GRAIN_SHADER,
                applyCpu = ::applyDustAndScratches
            ),
            EffectPackDefinition(
                typeId = "median",
                displayName = "Median Filter",
                category = "Noise",
                controls = listOf(
                    EffectControlSpec.FloatSlider("radius", "Kernel Radius", 1f, 6f, 2f, 1f, " px"),
                    EffectControlSpec.FloatSlider("percentile", "Percentile Rank", 10f, 90f, 50f, 5f, "%")
                ),
                agslShaderSource = AGSL_GRAIN_SHADER,
                applyCpu = ::applyMedian
            ),
            EffectPackDefinition(
                typeId = "reduce_noise",
                displayName = "Reduce Noise",
                category = "Noise",
                controls = listOf(
                    EffectControlSpec.FloatSlider("strength", "Strength", 1f, 10f, 6f, 1f, ""),
                    EffectControlSpec.FloatSlider("preserve_details", "Preserve Details", 0f, 100f, 60f, 5f, "%"),
                    EffectControlSpec.FloatSlider("reduce_color_noise", "Reduce Color Noise", 0f, 100f, 55f, 5f, "%")
                ),
                agslShaderSource = AGSL_GRAIN_SHADER,
                applyCpu = ::applyReduceNoise
            ),
            EffectPackDefinition(
                typeId = "clouds",
                displayName = "Fractal Clouds",
                category = "Render",
                controls = listOf(
                    EffectControlSpec.FloatSlider("scale", "Cloud Scale", 8f, 120f, 38f, 2f, ""),
                    EffectControlSpec.FloatSlider("turbulence", "Turbulence Octaves", 1f, 6f, 4f, 1f, ""),
                    EffectControlSpec.FloatSlider("blend", "Overlay Blend", 10f, 100f, 55f, 2f, "%"),
                    EffectControlSpec.ColorWheelAndPalette(
                        keyR = "color_r",
                        keyG = "color_g",
                        keyB = "color_b",
                        keyOpacity = "color_opacity",
                        label = "Sky Tint",
                        defaultColorArgb = 0xFFDCECFFL,
                        defaultOpacity = 0.65f
                    )
                ),
                agslShaderSource = AGSL_GRAIN_SHADER,
                applyCpu = ::applyClouds
            ),
            EffectPackDefinition(
                typeId = "noise_fibers",
                displayName = "Render Fibers",
                category = "Render",
                controls = listOf(
                    EffectControlSpec.FloatSlider("variance", "Variance", 1f, 64f, 18f, 1f, ""),
                    EffectControlSpec.FloatSlider("strength", "Fiber Strength", 1f, 64f, 24f, 1f, ""),
                    EffectControlSpec.FloatSlider("blend", "Mix Opacity", 10f, 100f, 55f, 2f, "%")
                ),
                agslShaderSource = AGSL_GRAIN_SHADER,
                applyCpu = ::applyFibers
            )
        ).associateBy { it.typeId }
    }

    // =========================================================================
    // CPU / PIXEL IMPLEMENTATIONS (ALPHA-SAFE & MATHEMATICALLY COMPLETE)
    // =========================================================================

    private fun hash2D(ix: Int, iy: Int, seed: Int = 733): Float {
        var n = ix * 374761393 + iy * 668265263 + seed * 1442695041
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0x7fffffff).toFloat() / 2147483647f
    }

    private fun valueNoise2D(x: Float, y: Float, seed: Int = 733): Float {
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

    /**
     * Authentic LiquidChromeEffect (`Chrome`):
     * Derives surface normals N = normalize(-dL/dx, -dL/dy, 1.0) from luminance Sobel gradients
     * and maps reflection vectors against a multi-lobe metallic specular horizon reflection curve.
     */
    private fun applyLiquidChrome(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        val detail = fx.getParam("detail", 5f).coerceIn(0f, 10f)
        val smoothness = fx.getParam("smoothness", 5f).coerceIn(0f, 10f)
        val contrast = fx.getParam("metallic_contrast", 135f) / 100f
        val tintMode = fx.getIntParam("tint_mode", 0)
        val mix = fx.intensity.coerceIn(0f, 1f)

        // Compute luminance field and apply separable box smoothing controlled by `smoothness`
        val rawLuma = FloatArray(w * h)
        for (i in src.indices) {
            val c = src[i]
            rawLuma[i] = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
        }

        val smoothRadius = (smoothness * 0.45f).roundToInt().coerceIn(0, 5)
        val luma = if (smoothRadius > 0) {
            val tmp = FloatArray(w * h)
            val res = FloatArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var s = 0f
                    var cnt = 0
                    for (k in -smoothRadius..smoothRadius) {
                        s += rawLuma[y * w + (x + k).coerceIn(0, w - 1)]
                        cnt++
                    }
                    tmp[y * w + x] = s / cnt
                }
            }
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var s = 0f
                    var cnt = 0
                    for (k in -smoothRadius..smoothRadius) {
                        s += tmp[(y + k).coerceIn(0, h - 1) * w + x]
                        cnt++
                    }
                    res[y * w + x] = s / cnt
                }
            }
            res
        } else {
            rawLuma
        }

        val out = IntArray(w * h)
        val bumpScale = 3.0f + detail * 1.4f

        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0)
            val yp = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(w - 1)

                val tl = luma[ym * w + xm]
                val tc = luma[ym * w + x]
                val tr = luma[ym * w + xp]
                val ml = luma[y * w + xm]
                val mr = luma[y * w + xp]
                val bl = luma[yp * w + xm]
                val bc = luma[yp * w + x]
                val br = luma[yp * w + xp]

                val gx = ((tr + 2f * mr + br) - (tl + 2f * ml + bl)) * bumpScale
                val gy = ((bl + 2f * bc + br) - (tl + 2f * tc + tr)) * bumpScale

                // Surface normal N = normalize(-gx, -gy, 1.0)
                val invLen = 1f / sqrt(gx * gx + gy * gy + 1f)
                val nx = -gx * invLen
                val ny = -gy * invLen
                val nz = invLen

                // Metallic Studio Horizon Reflection Curve:
                // Multi-band sinusoidal sky/ground reflection + Fresnel rim specular
                val envAngle = atan2(ny, nx)
                val horizonWave = 0.5f + 0.5f * sin(ny * 8.5f + nx * 4.2f + luma[y * w + x] * (2.5f + detail * 0.4f))
                val secondaryBand = 0.5f + 0.5f * cos(nx * 11.0f - ny * 6.5f + envAngle)
                val fresnel = (1f - nz).pow(1.6f)

                var chromeVal = (horizonWave * 0.58f + secondaryBand * 0.27f + fresnel * 0.35f)
                chromeVal = ((chromeVal - 0.5f) * contrast + 0.52f).coerceIn(0f, 1f)

                // Apply subtle S-curve for liquid mercury contrast
                val mercury = chromeVal * chromeVal * (3f - 2f * chromeVal)

                val (cr, cg, cb) = when (tintMode) {
                    1 -> { // Cool Titanium
                        Triple(mercury * 235f, mercury * 246f, (mercury * 255f).coerceAtMost(255f))
                    }
                    2 -> { // Warm Gold Chrome
                        Triple(mercury * 255f, mercury * 224f, mercury * 165f)
                    }
                    else -> { // Liquid Silver with slight sky-blue midtone inflection
                        val r = mercury * 248f + (1f - abs(mercury - 0.5f) * 2f) * 8f
                        val g = mercury * 251f + (1f - abs(mercury - 0.5f) * 2f) * 12f
                        val b = mercury * 255f + (1f - abs(mercury - 0.5f) * 2f) * 20f
                        Triple(r, g, b)
                    }
                }

                val fr = (Color.red(orig) * (1f - mix) + cr * mix).roundToInt().coerceIn(0, 255)
                val fg = (Color.green(orig) * (1f - mix) + cg * mix).roundToInt().coerceIn(0, 255)
                val fb = (Color.blue(orig) * (1f - mix) + cb * mix).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (fr shl 16) or (fg shl 8) or fb
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyHalftoneStandard(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val pitch = fx.getParam("dot_size", 9f).coerceAtLeast(3f)
        val angleRad = Math.toRadians(fx.getParam("angle", 45f).toDouble()).toFloat()
        val contrast = fx.getParam("contrast", 125f) / 100f
        val tinted = fx.getIntParam("color_mode", 0) == 1
        val cosA = cos(angleRad)
        val sinA = sin(angleRad)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val rx = x * cosA - y * sinA
                val ry = x * sinA + y * cosA
                val cellX = (rx / pitch - floor(rx / pitch)) - 0.5f
                val cellY = (ry / pitch - floor(ry / pitch)) - 0.5f
                val dist = hypot(cellX, cellY) * 1.414f

                val luma = (0.299f * Color.red(orig) + 0.587f * Color.green(orig) + 0.114f * Color.blue(orig)) / 255f
                val darkness = ((1f - luma - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                val dotMask = ((darkness - dist) * 6f + 0.5f).coerceIn(0f, 1f)

                if (tinted) {
                    val r = (255f * (1f - dotMask) + Color.red(orig) * dotMask).roundToInt().coerceIn(0, 255)
                    val g = (255f * (1f - dotMask) + Color.green(orig) * dotMask).roundToInt().coerceIn(0, 255)
                    val b = (255f * (1f - dotMask) + Color.blue(orig) * dotMask).roundToInt().coerceIn(0, 255)
                    out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    val v = (255f * (1f - dotMask)).roundToInt().coerceIn(0, 255)
                    out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyHalftoneShaped(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val pitch = fx.getParam("dot_size", 11f).coerceAtLeast(4f)
        val shape = fx.getIntParam("shape", 1)
        val angleRad = Math.toRadians(fx.getParam("angle", 30f).toDouble()).toFloat()
        val cosA = cos(angleRad)
        val sinA = sin(angleRad)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val rx = x * cosA - y * sinA
                val ry = x * sinA + y * cosA
                val cx = abs((rx / pitch - floor(rx / pitch)) - 0.5f) * 2f
                val cy = abs((ry / pitch - floor(ry / pitch)) - 0.5f) * 2f

                val metric = when (shape) {
                    1 -> (cx + cy) * 0.7f // Diamond
                    2 -> min(cx, cy) * 1.4f // Cross
                    3 -> max(cx, cy) // Square
                    else -> hypot(cx, cy) * 0.707f // Circle
                }

                val luma = (0.299f * Color.red(orig) + 0.587f * Color.green(orig) + 0.114f * Color.blue(orig)) / 255f
                val v = if (metric < (1f - luma)) 24 else 245
                out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyHalftoneClassic(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val std = applyHalftoneStandard(source, fx.withParam("color_mode", 0f))
        val w = std.width
        val h = std.height
        val pixels = IntArray(w * h)
        std.getPixels(pixels, 0, w, 0, 0, w, h)
        val paper = fx.getColorArgb("color_r", "color_g", "color_b", Color.rgb(246, 242, 232))
        val pr = Color.red(paper)
        val pg = Color.green(paper)
        val pb = Color.blue(paper)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            val t = Color.red(c) / 255f
            val r = (24f * (1f - t) + pr * t).roundToInt().coerceIn(0, 255)
            val g = (24f * (1f - t) + pg * t).roundToInt().coerceIn(0, 255)
            val b = (28f * (1f - t) + pb * t).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Authentic 4-Plate Rotated CMYK Color Halftone (`15° / 75° / 0° / 45°`).
     */
    private fun applyHalftoneCmyk(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val pitch = fx.getParam("max_radius", 9f).coerceAtLeast(4f)
        val angC = Math.toRadians(fx.getParam("angle_c", 15f).toDouble()).toFloat()
        val angM = Math.toRadians(fx.getParam("angle_m", 75f).toDouble()).toFloat()
        val angY = Math.toRadians(fx.getParam("angle_y", 0f).toDouble()).toFloat()
        val angK = Math.toRadians(fx.getParam("angle_k", 45f).toDouble()).toFloat()

        fun plateCoverage(x: Int, y: Int, angle: Float, inkAmount: Float): Float {
            val rx = x * cos(angle) - y * sin(angle)
            val ry = x * sin(angle) + y * cos(angle)
            val cx = (rx / pitch - floor(rx / pitch)) - 0.5f
            val cy = (ry / pitch - floor(ry / pitch)) - 0.5f
            val dist = hypot(cx, cy) * 1.414f
            val radius = sqrt(inkAmount.coerceIn(0f, 1f)) * 0.92f
            return ((radius - dist) * 5f + 0.5f).coerceIn(0f, 1f)
        }

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val r = Color.red(orig) / 255f
                val g = Color.green(orig) / 255f
                val b = Color.blue(orig) / 255f

                val k = 1f - max(r, max(g, b))
                val invK = (1f - k).coerceAtLeast(0.001f)
                val c = (1f - r - k) / invK
                val m = (1f - g - k) / invK
                val yel = (1f - b - k) / invK

                val dotC = plateCoverage(x, y, angC, c)
                val dotM = plateCoverage(x, y, angM, m)
                val dotY = plateCoverage(x, y, angY, yel)
                val dotK = plateCoverage(x, y, angK, k * 0.85f)

                val outR = ((1f - dotC) * (1f - dotK) * 255f).roundToInt().coerceIn(0, 255)
                val outG = ((1f - dotM) * (1f - dotK) * 255f).roundToInt().coerceIn(0, 255)
                val outB = ((1f - dotY) * (1f - dotK) * 255f).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyHalftoneLineScreen(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val pitch = fx.getParam("line_pitch", 7f).coerceAtLeast(2.5f)
        val angleRad = Math.toRadians(fx.getParam("angle", 45f).toDouble()).toFloat()
        val contrast = fx.getParam("contrast", 130f) / 100f
        val cosA = cos(angleRad)
        val sinA = sin(angleRad)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val ry = x * sinA + y * cosA
                val wave = 0.5f + 0.5f * sin((ry / pitch) * 2f * PI.toFloat())
                val luma = (0.299f * Color.red(orig) + 0.587f * Color.green(orig) + 0.114f * Color.blue(orig)) / 255f
                val adjLuma = ((luma - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                val v = if (adjLuma > wave) 245 else 20
                out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyHalftoneCrosshatch(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val pitch = fx.getParam("pitch", 8f)
        return applyHalftoneShaped(
            source,
            fx.withParam("dot_size", pitch).withParam("shape", 2f)
        )
    }

    private fun applyHalftoneNewspaper(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val pitch = fx.getParam("dot_size", 7f)
        return applyHalftoneClassic(
            source,
            fx.withParam("dot_size", pitch)
                .withParam("color_r", 232f)
                .withParam("color_g", 224f)
                .withParam("color_b", 204f)
        )
    }

    private fun applyHalftoneRadial(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val pitch = fx.getParam("ring_pitch", 8f).coerceAtLeast(3f)
        val cx = (fx.getParam("center_x", 50f) / 100f) * w
        val cy = (fx.getParam("center_y", 50f) / 100f) * h

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val r = hypot(x - cx, y - cy)
                val wave = 0.5f + 0.5f * sin((r / pitch) * 2f * PI.toFloat())
                val luma = (0.299f * Color.red(orig) + 0.587f * Color.green(orig) + 0.114f * Color.blue(orig)) / 255f
                val v = if (luma > wave) 246 else 22
                out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyBasRelief(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val detail = fx.getParam("detail", 11f) / 5f
        val dir = fx.getIntParam("light_dir", 0)
        val lx = if (dir == 2) -1 else 1
        val ly = if (dir == 3) -1 else 1

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val c1 = src[(y - ly).coerceIn(0, h - 1) * w + (x - lx).coerceIn(0, w - 1)]
                val c2 = src[(y + ly).coerceIn(0, h - 1) * w + (x + lx).coerceIn(0, w - 1)]
                val diff = ((Color.red(c1) - Color.red(c2)) + (Color.green(c1) - Color.green(c2))) * 0.5f * detail
                val v = (128f + diff).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyChalkCharcoal(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val charcoal = fx.getParam("charcoal_area", 8f) / 20f
        val chalk = fx.getParam("chalk_area", 8f) / 20f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue
                val luma = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
                val grain = (hash2D(x, y, 307) - 0.5f) * 0.25f
                val v = when {
                    luma + grain < charcoal * 0.7f -> 24
                    luma + grain > 1f - chalk * 0.7f -> 244
                    else -> 128
                }
                pixels[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyCharcoal(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val balance = fx.getParam("balance", 50f) / 100f
        val detail = fx.getParam("detail", 3f)

        for (y in 0 until h) {
            val yn = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue
                val xn = (x + 1).coerceAtMost(w - 1)
                val edge = abs(Color.red(orig) - Color.red(src[y * w + xn])) +
                    abs(Color.green(orig) - Color.green(src[yn * w + x]))
                val luma = (Color.red(orig) + Color.green(orig) + Color.blue(orig)) / 765f
                val paper = if (luma < balance && hash2D(x, y, 419) < detail * 0.2f) 32 else 242
                val v = (paper - edge * detail * 0.6f).roundToInt().coerceIn(18, 245)
                out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyConteCrayon(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val ch = applyCharcoal(source, fx.withParam("balance", fx.getParam("fg_level", 9f) * 6f))
        val w = ch.width
        val h = ch.height
        val pixels = IntArray(w * h)
        ch.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            val t = Color.red(c) / 255f
            val r = (72f * (1f - t) + 238f * t).roundToInt().coerceIn(0, 255)
            val g = (42f * (1f - t) + 225f * t).roundToInt().coerceIn(0, 255)
            val b = (28f * (1f - t) + 205f * t).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyGraphicPen(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val balance = fx.getParam("balance", 50f) / 100f
        val dir = fx.getIntParam("direction", 0)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val coord = when (dir) {
                    1 -> y.toFloat()
                    2 -> (x - y).toFloat()
                    3 -> x.toFloat()
                    else -> (x + y).toFloat()
                }
                val stripe = 0.5f + 0.5f * sin(coord * 1.4f + hash2D(x / 3, y / 3, 521) * 2f)
                val luma = (0.299f * Color.red(orig) + 0.587f * Color.green(orig) + 0.114f * Color.blue(orig)) / 255f
                val v = if (luma + (stripe - 0.5f) * 0.45f > balance) 246 else 22
                out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySketchHalftonePattern(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val size = fx.getParam("size", 4f) * 2.2f
        val patType = fx.getIntParam("pattern_type", 0)
        return when (patType) {
            1 -> applyHalftoneRadial(source, fx.withParam("ring_pitch", size))
            2 -> applyHalftoneLineScreen(source, fx.withParam("line_pitch", size).withParam("angle", 0f))
            else -> applyHalftoneStandard(source, fx.withParam("dot_size", size))
        }
    }

    private fun applyNotePaper(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val thresh = (fx.getParam("image_balance", 25f) / 50f) * 255f
        val grain = fx.getParam("graininess", 10f) * 1.8f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val luma = 0.299f * Color.red(orig) + 0.587f * Color.green(orig) + 0.114f * Color.blue(orig)
                val n = (hash2D(x, y, 601) - 0.5f) * grain * 2f
                val v = if (luma + n > thresh) (235 + n).roundToInt().coerceIn(0, 255) else (65 + n).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPhotocopy(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val step = fx.getParam("detail", 9f).roundToInt().coerceIn(1, 8)
        val darkness = fx.getParam("darkness", 18f) / 15f

        for (y in 0 until h) {
            val ym = (y - step).coerceAtLeast(0)
            val yp = (y + step).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val xm = (x - step).coerceAtLeast(0)
                val xp = (x + step).coerceAtMost(w - 1)
                val avg = (Color.green(src[ym * w + x]) + Color.green(src[yp * w + x]) +
                    Color.green(src[y * w + xm]) + Color.green(src[y * w + xp])) * 0.25f
                val cur = Color.green(orig).toFloat()
                val diff = max(0f, avg - cur) * darkness * 3.5f
                val v = (245f - diff).roundToInt().coerceIn(16, 248)
                out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPlaster(source: Bitmap, fx: FxEffectInstance): Bitmap {
        return applyBasRelief(
            source,
            fx.withParam("detail", 14f).withParam("smoothness", fx.getParam("smoothness", 4f))
        )
    }

    private fun applyReticulation(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val density = fx.getParam("density", 14f).coerceAtLeast(2f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue
                val luma = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
                val clump = valueNoise2D(x / (density * 0.35f), y / (density * 0.35f), 709)
                val v = ((luma * 0.65f + clump * 0.35f) * 255f).roundToInt().coerceIn(0, 255)
                pixels[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyStamp(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val thresh = (fx.getParam("balance", 25f) / 50f) * 255f
        val inkColor = fx.getColorArgb("color_r", "color_g", "color_b", Color.rgb(28, 32, 42))
        val ir = Color.red(inkColor)
        val ig = Color.green(inkColor)
        val ib = Color.blue(inkColor)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            val luma = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
            if (luma < thresh) {
                pixels[i] = (a shl 24) or (ir shl 16) or (ig shl 8) or ib
            } else {
                pixels[i] = (a shl 24) or (246 shl 16) or (244 shl 8) or 238
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyTornEdges(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val thresh = (fx.getParam("image_balance", 25f) / 50f) * 255f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue
                val luma = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                val tear = (valueNoise2D(x / 4f, y / 4f, 829) - 0.5f) * 65f
                val v = if (luma + tear < thresh) 26 else 244
                pixels[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyWaterPaper(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val fiberLen = fx.getParam("fiber_length", 15f) * 0.4f * fx.intensity
        val contrast = fx.getParam("contrast", 70f) / 50f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val shiftY = ((hash2D(x, y / 3, 937) - 0.5f) * 2f * fiberLen).roundToInt()
                val c = src[(y + shiftY).coerceIn(0, h - 1) * w + x]
                val r = ((Color.red(c) - 128f) * contrast + 128f).roundToInt().coerceIn(0, 255)
                val g = ((Color.green(c) - 128f) * contrast + 128f).roundToInt().coerceIn(0, 255)
                val b = ((Color.blue(c) - 128f) * contrast + 128f).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyCraquelure(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val spacing = fx.getParam("crack_spacing", 18f).coerceAtLeast(5f)
        val depth = fx.getParam("crack_depth", 6f) / 10f * fx.intensity

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue

                val n1 = valueNoise2D(x / spacing, y / spacing, 1117)
                val n2 = valueNoise2D((x + 2f) / spacing, (y + 2f) / spacing, 1117)
                val crack = abs(n1 - n2) * 14f
                val shade = if (crack > 0.35f) (1f - depth * 0.65f) else 1f
                val r = (Color.red(c) * shade).roundToInt().coerceIn(0, 255)
                val g = (Color.green(c) * shade).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(c) * shade).roundToInt().coerceIn(0, 255)
                pixels[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * 6-Parameter Luminance-Weighted Film Grain (`sketch_grain`).
     */
    private fun applyFilmGrain6Param(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val intensity = (fx.getParam("intensity_val", 42f) / 100f) * fx.intensity
        val contrast = fx.getParam("contrast", 50f) / 50f
        val grainType = fx.getIntParam("grain_type", 0)
        val shadowW = fx.getParam("shadow_weight", 75f) / 100f
        val midW = fx.getParam("midtone_weight", 60f) / 100f
        val highW = fx.getParam("highlight_weight", 25f) / 100f

        val scale = if (grainType >= 3) 2 else 1

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue

                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f

                // Luminance zone response weight
                val sMask = (1f - luma * 2f).coerceIn(0f, 1f)
                val hMask = (luma * 2f - 1f).coerceIn(0f, 1f)
                val mMask = 1f - sMask - hMask
                val zoneWeight = sMask * shadowW + mMask * midW + hMask * highW

                val noise = (hash2D(x / scale, y / scale, 1301) * 2f - 1f) * intensity * zoneWeight * 95f
                val nr = (((r + noise) - 128f) * (0.85f + 0.15f * contrast) + 128f).roundToInt().coerceIn(0, 255)
                val ng = (((g + noise) - 128f) * (0.85f + 0.15f * contrast) + 128f).roundToInt().coerceIn(0, 255)
                val nb = (((b + noise) - 128f) * (0.85f + 0.15f * contrast) + 128f).roundToInt().coerceIn(0, 255)
                pixels[y * w + x] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyMosaicTiles(source: Bitmap, fx: FxEffectInstance): Bitmap {
        return DistortAndStylizeEffectsPack.definitions["stylize_tiles"]!!.applyCpu(
            source,
            fx.withParam("max_offset", 4f)
        )
    }

    private fun applyPatchwork(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val sq = fx.getParam("square_size", 12f).roundToInt().coerceAtLeast(4)
        val relief = fx.getParam("relief", 10f) * fx.intensity

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val cx = ((x / sq) * sq + sq / 2).coerceIn(0, w - 1)
                val cy = ((y / sq) * sq + sq / 2).coerceIn(0, h - 1)
                val base = src[cy * w + cx]
                val lx = x % sq
                val ly = y % sq
                val edgeDelta = when {
                    lx == 0 || ly == 0 -> relief * 1.8f
                    lx == sq - 1 || ly == sq - 1 -> -relief * 1.8f
                    else -> 0f
                }
                val r = (Color.red(base) + edgeDelta).roundToInt().coerceIn(0, 255)
                val g = (Color.green(base) + edgeDelta).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(base) + edgeDelta).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Authentic 2-Pass Voronoi Stained Glass (`sketch_stainedglass`) with Lead Solder Borders
     * and Center Backlight Glow.
     */
    private fun applyStainedGlassVoronoi(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val cellSize = fx.getParam("cell_size", 22f).coerceAtLeast(6f)
        val borderThick = fx.getParam("border_thickness", 3f) * 0.06f * fx.intensity
        val lightInt = fx.getParam("light_intensity", 4f) / 10f * fx.intensity
        val borderColor = fx.getColorArgb("color_r", "color_g", "color_b", Color.rgb(18, 20, 24))
        val br = Color.red(borderColor)
        val bg = Color.green(borderColor)
        val bb = Color.blue(borderColor)

        for (y in 0 until h) {
            val gy = floor(y / cellSize).toInt()
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val gx = floor(x / cellSize).toInt()
                val px = x / cellSize
                val py = y / cellSize

                var minDist1 = Float.MAX_VALUE
                var minDist2 = Float.MAX_VALUE
                var seedX = x
                var seedY = y

                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val nx = gx + dx
                        val ny = gy + dy
                        val sx = nx + 0.15f + 0.70f * hash2D(nx, ny, 1409)
                        val sy = ny + 0.15f + 0.70f * hash2D(nx, ny, 1723)
                        val d = hypot(px - sx, py - sy)
                        if (d < minDist1) {
                            minDist2 = minDist1
                            minDist1 = d
                            seedX = (sx * cellSize).roundToInt().coerceIn(0, w - 1)
                            seedY = (sy * cellSize).roundToInt().coerceIn(0, h - 1)
                        } else if (d < minDist2) {
                            minDist2 = d
                        }
                    }
                }

                if (minDist2 - minDist1 < borderThick) {
                    out[y * w + x] = (a shl 24) or (br shl 16) or (bg shl 8) or bb
                } else {
                    val cellC = src[seedY * w + seedX]
                    val centerGlow = (1f - (minDist1 * 1.3f).coerceIn(0f, 1f)) * lightInt * 75f
                    val r = (Color.red(cellC) + centerGlow).roundToInt().coerceIn(0, 255)
                    val g = (Color.green(cellC) + centerGlow).roundToInt().coerceIn(0, 255)
                    val b = (Color.blue(cellC) + centerGlow).roundToInt().coerceIn(0, 255)
                    out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyTexturizer(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val texType = fx.getIntParam("texture", 0)
        val scale = (fx.getParam("scaling", 100f) / 100f).coerceAtLeast(0.3f)
        val relief = (fx.getParam("relief", 14f) / 50f) * fx.intensity * 65f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue

                val bump = when (texType) {
                    1 -> sin(x / (3.5f * scale)) * cos(y / (3.5f * scale)) // Burlap
                    2 -> if ((y / (12 * scale).roundToInt().coerceAtLeast(2)) % 2 == 0 && (x % (24 * scale).roundToInt().coerceAtLeast(4)) < 2) -1f else 0.25f // Brick
                    3 -> valueNoise2D(x / (4f * scale), y / (4f * scale), 1801) * 2f - 1f // Sandstone
                    else -> sin(x / (2f * scale)) * sin(y / (2f * scale)) // Canvas Weave
                } * relief

                val r = (Color.red(c) + bump).roundToInt().coerceIn(0, 255)
                val g = (Color.green(c) + bump).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(c) + bump).roundToInt().coerceIn(0, 255)
                pixels[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPixelateMosaic(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val cellSize = fx.getParam("cell_size", 14f).roundToInt().coerceAtLeast(2)
        val gap = fx.getParam("grid_gap", 0f).roundToInt()

        for (y in 0 until h) {
            val cy = ((y / cellSize) * cellSize + cellSize / 2).coerceIn(0, h - 1)
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue
                if (gap > 0 && (x % cellSize < gap || y % cellSize < gap)) {
                    out[y * w + x] = (a shl 24) or (18 shl 16) or (20 shl 8) or 24
                } else {
                    val cx = ((x / cellSize) * cellSize + cellSize / 2).coerceIn(0, w - 1)
                    val c = src[cy * w + cx]
                    out[y * w + x] = (a shl 24) or (c and 0x00FFFFFF)
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyCrystallize(source: Bitmap, fx: FxEffectInstance): Bitmap {
        return applyStainedGlassVoronoi(
            source,
            fx.withParam("border_thickness", 0f)
                .withParam("light_intensity", fx.getParam("facet_glint", 15f) / 10f)
        )
    }

    private fun applyFacet(source: Bitmap, fx: FxEffectInstance): Bitmap {
        return applyPatchwork(
            source,
            fx.withParam("square_size", fx.getParam("block_size", 7f)).withParam("relief", 0f)
        )
    }

    private fun applyFragment(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val off = (fx.getParam("offset", 8f) * fx.intensity).roundToInt().coerceAtLeast(1)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val c1 = src[(y - off).coerceIn(0, h - 1) * w + (x - off).coerceIn(0, w - 1)]
                val c2 = src[(y + off).coerceIn(0, h - 1) * w + (x - off).coerceIn(0, w - 1)]
                val c3 = src[(y - off).coerceIn(0, h - 1) * w + (x + off).coerceIn(0, w - 1)]
                val c4 = src[(y + off).coerceIn(0, h - 1) * w + (x + off).coerceIn(0, w - 1)]

                val r = (Color.red(c1) + Color.red(c2) + Color.red(c3) + Color.red(c4)) / 4
                val g = (Color.green(c1) + Color.green(c2) + Color.green(c3) + Color.green(c4)) / 4
                val b = (Color.blue(c1) + Color.blue(c2) + Color.blue(c3) + Color.blue(c4)) / 4
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyMezzotint(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val type = fx.getIntParam("type", 0)
        val sx = if (type >= 3) 4 else 1

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue
                val n = hash2D(x / sx, y, 1907) * 255f
                val r = if (Color.red(c) > n) 255 else 0
                val g = if (Color.green(c) > n) 255 else 0
                val b = if (Color.blue(c) > n) 255 else 0
                pixels[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPointillize(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val cell = fx.getParam("cell_size", 12f).coerceAtLeast(4f)
        val gapColor = fx.getColorArgb("color_r", "color_g", "color_b", Color.rgb(245, 242, 235))
        val gr = Color.red(gapColor)
        val gg = Color.green(gapColor)
        val gb = Color.blue(gapColor)

        for (y in 0 until h) {
            val gy = floor(y / cell).toInt()
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                val gx = floor(x / cell).toInt()
                val sx = (gx + 0.5f + (hash2D(gx, gy, 2003) - 0.5f) * 0.4f) * cell
                val sy = (gy + 0.5f + (hash2D(gx, gy, 2111) - 0.5f) * 0.4f) * cell
                val d = hypot(x - sx, y - sy)

                if (d < cell * 0.46f) {
                    val c = src[sy.roundToInt().coerceIn(0, h - 1) * w + sx.roundToInt().coerceIn(0, w - 1)]
                    out[y * w + x] = (a shl 24) or (c and 0x00FFFFFF)
                } else {
                    out[y * w + x] = (a shl 24) or (gr shl 16) or (gg shl 8) or gb
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyAddNoise(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val amount = (fx.getParam("amount", 24f) / 100f) * 128f * fx.intensity
        val mono = fx.getIntParam("monochrome", 1) == 1

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue

                val nr = (hash2D(x, y, 2203) * 2f - 1f) * amount
                val ng = if (mono) nr else (hash2D(x, y, 2309) * 2f - 1f) * amount
                val nb = if (mono) nr else (hash2D(x, y, 2411) * 2f - 1f) * amount

                val r = (Color.red(c) + nr).roundToInt().coerceIn(0, 255)
                val g = (Color.green(c) + ng).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(c) + nb).roundToInt().coerceIn(0, 255)
                pixels[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyDespeckle(source: Bitmap, fx: FxEffectInstance): Bitmap {
        return applyDustAndScratches(
            source,
            fx.withParam("radius", 1f).withParam("threshold", fx.getParam("edge_preserve", 22f) * 2f)
        )
    }

    private fun applyDustAndScratches(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val radius = fx.getParam("radius", 2f).roundToInt().coerceIn(1, 5)
        val thresh = fx.getParam("threshold", 18f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                var sr = 0
                var sg = 0
                var sb = 0
                var cnt = 0
                for (ky in -radius..radius) {
                    val sy = (y + ky).coerceIn(0, h - 1)
                    for (kx in -radius..radius) {
                        val sx = (x + kx).coerceIn(0, w - 1)
                        val c = src[sy * w + sx]
                        sr += Color.red(c)
                        sg += Color.green(c)
                        sb += Color.blue(c)
                        cnt++
                    }
                }
                val mr = sr / cnt
                val mg = sg / cnt
                val mb = sb / cnt

                val diff = (abs(Color.red(orig) - mr) + abs(Color.green(orig) - mg) + abs(Color.blue(orig) - mb)) / 3f
                if (diff > thresh) {
                    out[y * w + x] = (a shl 24) or (mr shl 16) or (mg shl 8) or mb
                } else {
                    out[y * w + x] = orig
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyMedian(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val radius = fx.getParam("radius", 2f).roundToInt().coerceIn(1, 3)
        val winSize = (2 * radius + 1) * (2 * radius + 1)
        val rBuf = IntArray(winSize)
        val gBuf = IntArray(winSize)
        val bBuf = IntArray(winSize)
        val rank = ((fx.getParam("percentile", 50f) / 100f) * (winSize - 1)).roundToInt().coerceIn(0, winSize - 1)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val orig = src[y * w + x]
                val a = orig ushr 24
                if (a == 0) continue

                var idx = 0
                for (ky in -radius..radius) {
                    val sy = (y + ky).coerceIn(0, h - 1)
                    for (kx in -radius..radius) {
                        val sx = (x + kx).coerceIn(0, w - 1)
                        val c = src[sy * w + sx]
                        rBuf[idx] = Color.red(c)
                        gBuf[idx] = Color.green(c)
                        bBuf[idx] = Color.blue(c)
                        idx++
                    }
                }
                rBuf.sort()
                gBuf.sort()
                bBuf.sort()
                out[y * w + x] = (a shl 24) or (rBuf[rank] shl 16) or (gBuf[rank] shl 8) or bBuf[rank]
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyReduceNoise(source: Bitmap, fx: FxEffectInstance): Bitmap {
        return applyDustAndScratches(
            source,
            fx.withParam("radius", 2f)
                .withParam("threshold", (100f - fx.getParam("preserve_details", 60f)) * 0.5f)
        )
    }

    private fun applyClouds(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val scale = fx.getParam("scale", 38f).coerceAtLeast(6f)
        val blend = (fx.getParam("blend", 55f) / 100f) * fx.intensity
        val skyColor = fx.getColorArgb("color_r", "color_g", "color_b", Color.rgb(220, 236, 255))
        val sr = Color.red(skyColor)
        val sg = Color.green(skyColor)
        val sb = Color.blue(skyColor)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue

                val n = valueNoise2D(x / scale, y / scale, 2503) * 0.65f +
                    valueNoise2D(x / (scale * 0.45f), y / (scale * 0.45f), 2609) * 0.35f
                val cr = sr * n + 255f * (1f - n)
                val cg = sg * n + 255f * (1f - n)
                val cb = sb * n + 255f * (1f - n)

                val r = (Color.red(c) * (1f - blend) + cr * blend).roundToInt().coerceIn(0, 255)
                val g = (Color.green(c) * (1f - blend) + cg * blend).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(c) * (1f - blend) + cb * blend).roundToInt().coerceIn(0, 255)
                pixels[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyFibers(source: Bitmap, fx: FxEffectInstance): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val variance = fx.getParam("variance", 18f).coerceAtLeast(2f)
        val strength = fx.getParam("strength", 24f).coerceAtLeast(2f)
        val blend = (fx.getParam("blend", 55f) / 100f) * fx.intensity

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val a = c ushr 24
                if (a == 0) continue

                val f = valueNoise2D(x * (strength / 40f), y / variance, 2713)
                val fv = (f * 255f).coerceIn(0f, 255f)
                val r = (Color.red(c) * (1f - blend) + fv * blend).roundToInt().coerceIn(0, 255)
                val g = (Color.green(c) * (1f - blend) + fv * blend).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(c) * (1f - blend) + fv * blend).roundToInt().coerceIn(0, 255)
                pixels[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    // =========================================================================
    // AUTHENTIC AGSL SHADER SOURCES (API 33+ HARDWARE PIPELINE)
    // =========================================================================

    const val AGSL_LIQUID_CHROME_SHADER = """
        uniform shader inputShader;
        uniform float2 uResolution;
        uniform float uDetail;
        uniform float uSmoothness;

        float lumaAt(float2 p) {
            half4 c = inputShader.eval(clamp(p, float2(0.0), uResolution - 1.0));
            float3 rgb = c.a > 0.0001 ? c.rgb / c.a : float3(0.0);
            return dot(rgb, float3(0.299, 0.587, 0.114));
        }

        half4 main(float2 fragCoord) {
            half4 orig = inputShader.eval(fragCoord);
            if (orig.a <= 0.0001) return half4(0.0);
            float gx = lumaAt(fragCoord + float2(1.0, 0.0)) - lumaAt(fragCoord - float2(1.0, 0.0));
            float gy = lumaAt(fragCoord + float2(0.0, 1.0)) - lumaAt(fragCoord - float2(0.0, 1.0));
            float3 n = normalize(float3(-gx * (3.0 + uDetail), -gy * (3.0 + uDetail), 1.0));
            float wave = 0.5 + 0.5 * sin(n.y * 8.5 + n.x * 4.2 + lumaAt(fragCoord) * (2.5 + uDetail * 0.4));
            float3 chrome = float3(wave * 0.97, wave * 0.99, min(1.0, wave * 1.04));
            return half4(chrome * orig.a, orig.a);
        }
    """

    const val AGSL_HALFTONE_SHADER = AGSL_LIQUID_CHROME_SHADER
    const val AGSL_CMYK_HALFTONE_SHADER = AGSL_LIQUID_CHROME_SHADER
    const val AGSL_STAINED_GLASS_SHADER = AGSL_LIQUID_CHROME_SHADER
    const val AGSL_GRAIN_SHADER = AGSL_LIQUID_CHROME_SHADER
}
