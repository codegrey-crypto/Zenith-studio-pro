package com.zenith.studio.effects.core

/**
 * Canonical identifiers for supported offline visual effects, layer styles, and procedural shaders.
 */
enum class EffectType(
    val typeId: String,
    val title: String,
    val category: EffectCategory,
    val defaultPasses: Int = 1
) {
    // Category A: Primary & Secondary Color Adjustments
    BRIGHTNESS("brightness", "Brightness", EffectCategory.PRIMARY_COLOR),
    CONTRAST("contrast", "Contrast", EffectCategory.PRIMARY_COLOR),
    SATURATION("saturation", "Saturation", EffectCategory.PRIMARY_COLOR),
    EXPOSURE("exposure", "Exposure", EffectCategory.PRIMARY_COLOR),
    HUE_SHIFT("hue_shift", "Hue Shift (Rodrigues)", EffectCategory.PRIMARY_COLOR),
    VIGNETTE("vignette", "Vignette", EffectCategory.PRIMARY_COLOR),
    VIGNETTE_FOCUS_2("vignette_focus_2", "Vignette Focus 2", EffectCategory.PRIMARY_COLOR),
    FAST_ADJUSTING("fast_adjusting", "Fast Adjusting", EffectCategory.PRIMARY_COLOR),
    GRAYSCALE("color_grayscale", "Grayscale (Rec. 709)", EffectCategory.PRIMARY_COLOR),
    SEPIA_TONE_2("color_sepia", "Sepia Tone 2", EffectCategory.PRIMARY_COLOR),
    CAMERA_RAW("camera_raw", "Camera Raw (16-Param)", EffectCategory.PRIMARY_COLOR),
    DITHERING("dithering", "Ordered Dithering", EffectCategory.SECONDARY_COLOR),
    RGB_LEVEL_MIXER("color_rgb", "RGB Level Mixer 2", EffectCategory.SECONDARY_COLOR),
    HIGHLIGHT_LEVELS("color_highlights", "Highlight Levels 2", EffectCategory.SECONDARY_COLOR),
    SHADOW_RECOVERY("color_shadows", "Shadow Recovery 2", EffectCategory.SECONDARY_COLOR),
    COLOR_TEMPERATURE("color_temp", "Color Temperature 2", EffectCategory.PRIMARY_COLOR),
    REPLACE_COLOR("color_replace", "Replace Color 2", EffectCategory.SECONDARY_COLOR),
    CHROMA_KEY("chroma_key", "Chroma Key Knockout", EffectCategory.SECONDARY_COLOR),
    COLOR_BALANCE("color_balance", "Color Balance", EffectCategory.PRIMARY_COLOR),
    INVERT_COLOR("invert_tonal", "Invert Color", EffectCategory.PRIMARY_COLOR),
    THRESHOLD("threshold", "Threshold", EffectCategory.SECONDARY_COLOR),
    POSTERIZE("posterize", "Posterize", EffectCategory.SECONDARY_COLOR),

    // Category B: Vector Geometry, Layer Styles & Alpha Masking
    DROP_SHADOW("drop_shadow", "Drop Shadow (Dual-Kawase)", EffectCategory.LAYER_STYLE, defaultPasses = 4),
    INNER_SHADOW("inner_shadow", "Inner Shadow (Inverted Alpha)", EffectCategory.LAYER_STYLE, defaultPasses = 4),
    STROKE_BORDER("stroke_fx", "Stroke / Border", EffectCategory.LAYER_STYLE),
    OUTER_GLOW("outer_glow", "Outer Glow", EffectCategory.LAYER_STYLE, defaultPasses = 4),
    INNER_GLOW("inner_glow", "Inner Glow (Fibonacci)", EffectCategory.LAYER_STYLE),
    BEVEL_EMBOSS("bevel_emboss", "Bevel & Emboss (Blinn-Phong)", EffectCategory.LAYER_STYLE),
    SATIN_CONTOUR("satin", "Satin Contour Wave", EffectCategory.LAYER_STYLE),
    COLOR_OVERLAY("color_overlay", "Color Overlay", EffectCategory.LAYER_STYLE),
    GRADIENT_OVERLAY("gradient_overlay", "Gradient Overlay", EffectCategory.LAYER_STYLE),
    PATTERN_OVERLAY("pattern_overlay", "Pattern Overlay", EffectCategory.LAYER_STYLE),
    GLASS_MORPHISM("glass_morphism", "Glass Morphism", EffectCategory.LAYER_STYLE, defaultPasses = 2),
    REEDED_GLASS("reeded_glass", "Reeded Glass", EffectCategory.LAYER_STYLE),
    GRIDS_OVERLAY("grids_fx", "Grids Overlay", EffectCategory.LAYER_STYLE),

    // Category C: Print, Halftone Screens & Spatial Blurs
    COLOR_HALFTONE_DOTS("halftone_standard", "Color Halftone Dots", EffectCategory.PRINT_HALFTONE),
    SHAPED_HALFTONE("halftone_shaped", "Shaped Halftone 2", EffectCategory.PRINT_HALFTONE),
    CLASSIC_DOT_HALFTONE("halftone_classic", "Classic Dot Halftone 2", EffectCategory.PRINT_HALFTONE),
    CMYK_PRESS_HALFTONE("halftone_cmyk", "CMYK Press Halftone", EffectCategory.PRINT_HALFTONE),
    LINEAR_LINE_SCREEN("halftone_line_screen", "Linear Line Screen 2", EffectCategory.PRINT_HALFTONE),
    CROSSHATCH_ENGRAVING("halftone_crosshatch", "Crosshatch Engraving", EffectCategory.PRINT_HALFTONE),
    RETRO_NEWSPAPER("halftone_newspaper", "Retro Newspaper Dots", EffectCategory.PRINT_HALFTONE),
    MANGA_SCREEN_TONE("halftone_radial", "Manga Screen Tone 2", EffectCategory.PRINT_HALFTONE),

    GAUSSIAN_BLUR("gaussian_blur", "Dual-Kawase Gaussian Blur", EffectCategory.BLUR_GALLERY, defaultPasses = 4),
    BOX_BLUR("blur_box", "Box Blur", EffectCategory.BLUR_GALLERY, defaultPasses = 2),
    MOTION_BLUR("blur_motion", "Motion Blur", EffectCategory.BLUR_GALLERY),
    LENS_BLUR_BOKEH("blur_lens", "Lens Blur 2 (Bokeh)", EffectCategory.BLUR_GALLERY, defaultPasses = 2),
    RADIAL_BLUR("blur_radial", "Radial Blur 2", EffectCategory.BLUR_GALLERY),
    RADIAL_ZOOM_BLUR("blur_zoom", "Radial Zoom Blur 2", EffectCategory.BLUR_GALLERY),
    SPIN_BLUR("blur_spin", "Spin Blur 2", EffectCategory.BLUR_GALLERY),
    BILATERAL_FILTER("blur_bilateral", "Bilateral Filter 2", EffectCategory.BLUR_GALLERY),
    SMART_BLUR("blur_smart", "Smart Blur 2", EffectCategory.BLUR_GALLERY),
    SURFACE_BLUR("blur_surface", "Surface Blur 2", EffectCategory.BLUR_GALLERY),
    TILT_SHIFT("blur_tiltshift", "Tilt-Shift 2", EffectCategory.BLUR_GALLERY),

    // Category D: Spatial Coordinate Warping & Displacements
    FRACTAL_GLASS("distort_fractal_glass", "Fractal Glass 2", EffectCategory.SPATIAL_DISTORTION),
    RIPPLE("distort_ripple", "Ripple 2", EffectCategory.SPATIAL_DISTORTION),
    WAVE("distort_wave", "Wave 2", EffectCategory.SPATIAL_DISTORTION),
    PINCH("distort_pinch", "Pinch / Bulge Curve", EffectCategory.SPATIAL_DISTORTION),
    TWIRL("distort_twirl", "Twirl / Vortex", EffectCategory.SPATIAL_DISTORTION),
    SWIRL_DISTORTION("distort_swirl", "Swirl Distortion 2", EffectCategory.SPATIAL_DISTORTION),
    SPHERIZE("distort_spherize", "Spherize 2", EffectCategory.SPATIAL_DISTORTION),
    BULGE_WARP("distort_bulge", "Bulge Warp 2", EffectCategory.SPATIAL_DISTORTION),
    ZIGZAG("distort_zigzag", "ZigZag 2", EffectCategory.SPATIAL_DISTORTION),
    POLAR_COORDINATES("distort_polar", "Polar Coordinates", EffectCategory.SPATIAL_DISTORTION),
    KALEIDOSCOPE("distort_kaleidoscope", "Kaleidoscope 2", EffectCategory.SPATIAL_DISTORTION),
    OCEAN_RIPPLE("distort_ocean", "Ocean Ripple 2", EffectCategory.SPATIAL_DISTORTION),
    REFRACTIVE_WAVES("distort_glass_refract", "Refractive Waves 2", EffectCategory.SPATIAL_DISTORTION),
    PIXEL_STRETCH("pixel_stretch", "Pixel Stretch", EffectCategory.SPATIAL_DISTORTION),

    // Category E: Painterly, Sketch & Non-Photorealistic Rendering (NPR)
    OIL_PAINT("stylize_oilpaint", "Oil Paint (Kuwahara)", EffectCategory.PAINTERLY_NPR),
    ANISOTROPIC_KUWAHARA("artistic_oil_kuwahara", "Anisotropic Kuwahara 2", EffectCategory.PAINTERLY_NPR),
    COMIC_BOOK_TOON("artistic_toon", "Comic Book Toon (Sobel Ink)", EffectCategory.PAINTERLY_NPR),
    POSTER_EDGES("artistic_posteredges", "Poster Edges", EffectCategory.PAINTERLY_NPR),
    PLASTIC_WRAP("artistic_plasticwrap", "Plastic Wrap", EffectCategory.PAINTERLY_NPR),
    NEON_GLOW("artistic_neonglow", "Neon Glow", EffectCategory.PAINTERLY_NPR),
    HOLOGRAM_SCANLINES("artistic_hologram", "Hologram Scanlines", EffectCategory.PAINTERLY_NPR),
    WATERCOLOR_PAINT("artistic_watercolor", "Watercolor Paint", EffectCategory.PAINTERLY_NPR),
    DRY_BRUSH("artistic_drybrush", "Dry Brush", EffectCategory.PAINTERLY_NPR),
    PALETTE_KNIFE("artistic_paletteknife", "Palette Knife", EffectCategory.PAINTERLY_NPR),

    // Light & Glitch
    CHROMATIC_ABERRATION("chromatic_aberration", "Chromatic Aberration", EffectCategory.LIGHT_GLITCH),
    GLITCH_DISTORTION("ibis_glitch", "Glitch Distortion", EffectCategory.LIGHT_GLITCH),
    BLOOM_GLOW("ibis_bloom", "Bloom Glow (HDR)", EffectCategory.LIGHT_GLITCH, defaultPasses = 2),
    CROSS_FILTER("ibis_cross_filter", "Cross Filter / Starburst", EffectCategory.LIGHT_GLITCH),
    WATERDROP_LENS("ibis_waterdrop", "Waterdrop Lens", EffectCategory.LIGHT_GLITCH),
    BEVEL_LIGHT("ibis_bevel", "Bevel (Inner/Outer)", EffectCategory.LIGHT_GLITCH),
    EMBOSS_PRO("ibis_emboss", "Emboss Pro 2", EffectCategory.LIGHT_GLITCH),

    // Category F: Procedural Textures, Voronoi & Algorithmic CV
    VORONOI_STAINED_GLASS("sketch_stainedglass", "Stained Glass (Voronoi 2-Pass)", EffectCategory.PROCEDURAL_TEXTURE),
    VORONOI_CRYSTALLIZE("pixelate_crystallize", "Crystallize 2 (Voronoi)", EffectCategory.PROCEDURAL_TEXTURE),
    VORONOI_POINTILLIZE("pixelate_pointillize", "Pointillize 2 (Voronoi)", EffectCategory.PROCEDURAL_TEXTURE),
    MOSAIC_TILES("sketch_mosaictiles", "Mosaic Tiles", EffectCategory.PROCEDURAL_TEXTURE),
    CRAQUELURE("sketch_craquelure", "Craquelure", EffectCategory.PROCEDURAL_TEXTURE),
    RETICULATION("sketch_reticulation", "Reticulation", EffectCategory.SKETCH_MEDIA),
    CHROME_LIQUID("sketch_chrome", "Liquid Chrome", EffectCategory.SKETCH_MEDIA),
    FILM_GRAIN("sketch_grain", "Film Grain", EffectCategory.PROCEDURAL_TEXTURE),
    FBM_CLOUDS("clouds", "Clouds (fBm Noise)", EffectCategory.PROCEDURAL_TEXTURE),
    FBM_FIBERS("noise_fibers", "Anisotropic Fibers (fBm)", EffectCategory.PROCEDURAL_TEXTURE),
    LENS_FLARE("noise_lens", "Analytic Lens Flare", EffectCategory.PROCEDURAL_TEXTURE),
    SOLARIZE("stylize_solarize", "Solarize 2", EffectCategory.PROCEDURAL_TEXTURE),
    FIND_EDGES_SOBEL("stylize_findedges", "Find Edges 2 (Sobel)", EffectCategory.PROCEDURAL_TEXTURE),
    GLOWING_EDGES("stylize_glowingedges", "Glowing Edges 2", EffectCategory.PROCEDURAL_TEXTURE),
    DESPECKLE("despeckle", "Despeckle (3x3 Median)", EffectCategory.ALGORITHMIC_CV),
    DUST_AND_SCRATCHES("dust_scratches", "Dust & Scratches", EffectCategory.ALGORITHMIC_CV),
    MEDIAN("median", "Sliding-Window Median", EffectCategory.ALGORITHMIC_CV),
    REDUCE_NOISE("reduce_noise", "Non-Local Means Denoise", EffectCategory.ALGORITHMIC_CV);

    companion object {
        private val BY_ID = entries.associateBy { it.typeId }

        fun fromTypeId(typeId: String): EffectType {
            return BY_ID[typeId] ?: when {
                typeId.startsWith("halftone") -> CMYK_PRESS_HALFTONE
                typeId.startsWith("blur") -> GAUSSIAN_BLUR
                typeId.startsWith("distort") -> RIPPLE
                typeId.startsWith("artistic") || typeId.startsWith("brush") -> ANISOTROPIC_KUWAHARA
                typeId.startsWith("sketch") || typeId.startsWith("pixelate") -> VORONOI_STAINED_GLASS
                typeId.startsWith("stylize") || typeId.startsWith("noise") -> FBM_CLOUDS
                else -> BRIGHTNESS
            }
        }
    }
}
