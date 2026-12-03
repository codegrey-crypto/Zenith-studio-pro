package com.zenith.studio.data.models

import androidx.compose.runtime.Immutable

enum class FxCategory(val label: String) {
    ALL("All"),
    CUSTOM_FX("Custom FX"),
    FAVORITES("Favorites"),
    RECENT("Recent"),
    REPEAT("Repeat"),
    COLOR_ADJUST("Color Adjust"),
    ARTISTIC_BRUSH("Artistic Effects"),
    BLUR_GALLERY("Blur & Blur Gallery"),
    BRUSH_STROKES("Brush Strokes"),
    DISTORT_GLASS("Distort"),
    LAYER_STYLES("Layer Styles (fx)"),
    HALFTONE_PRINT("Halftone & Print"),
    LIGHT_GLITCH("Light & Glitch"),
    SKETCH_PIXEL("Sketch & Pixelate"),
    NOISE_STYLIZE("Stylize")
}

@Immutable
data class FxCatalogItem(
    val typeId: String,
    val title: String,
    val subtitle: String,
    val category: FxCategory,
    val defaultIntensity: Float = 0.5f,
    val minVal: Float = 0f,
    val maxVal: Float = 1f
) {
    val id: String
        get() = typeId
}

typealias StudioEffect = FxCatalogItem

@Immutable
data class FxEffectInstance(
    val id: String,
    val typeId: String,
    val title: String,
    val category: FxCategory,
    val enabled: Boolean = true,
    val intensity: Float = 0.5f,
    val secondaryParam: Float = 0.35f,
    val tertiaryParam: Float = 0.5f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val accentColorArgb: Long = 0xFF00E676,
    val params: Map<String, Float> = emptyMap(),
    val isExpanded: Boolean = true
) {
    fun getParam(key: String, default: Float): Float {
        return params[key] ?: default
    }

    fun getIntParam(key: String, default: Int): Int {
        return params[key]?.toInt() ?: default
    }

    fun getColorArgb(
        keyR: String = "color_r",
        keyG: String = "color_g",
        keyB: String = "color_b",
        defaultArgb: Long = accentColorArgb
    ): Long {
        val useLegacyFallback = keyR == "color_r"
        val r = (params[keyR] ?: if (useLegacyFallback) params["TintR"] else null)?.toInt()?.coerceIn(0, 255)
        val g = (params[keyG] ?: if (useLegacyFallback) params["TintG"] else null)?.toInt()?.coerceIn(0, 255)
        val b = (params[keyB] ?: if (useLegacyFallback) params["TintB"] else null)?.toInt()?.coerceIn(0, 255)
        if (r != null && g != null && b != null) {
            return (0xFF000000L) or ((r.toLong() and 0xFFL) shl 16) or ((g.toLong() and 0xFFL) shl 8) or (b.toLong() and 0xFFL)
        }
        return defaultArgb
    }

    fun getColorArgb(
        keyR: String,
        keyG: String,
        keyB: String,
        defaultColorInt: Int
    ): Int {
        return getColorArgb(
            keyR = keyR,
            keyG = keyG,
            keyB = keyB,
            defaultArgb = defaultColorInt.toLong() and 0xFFFFFFFFL
        ).toInt()
    }

    fun getColorOpacityPercent(
        keyOpacity: String = "color_opacity",
        defaultOpacityPct: Float = 75f
    ): Float {
        val raw = params[keyOpacity] ?: (if (keyOpacity == "color_opacity") params["TintA"] else null) ?: return defaultOpacityPct
        return raw.coerceIn(0f, 100f)
    }

    fun withParam(key: String, value: Float): FxEffectInstance {
        val nextParams = params.toMutableMap()
        nextParams[key] = value
        return copy(params = nextParams)
    }

    fun withColorAndOpacity(
        keyR: String,
        keyG: String,
        keyB: String,
        keyOpacity: String,
        colorArgb: Long,
        opacity: Float,
        hue: Float? = null,
        saturation: Float? = null,
        brightness: Float? = null
    ): FxEffectInstance {
        val rInt = ((colorArgb shr 16) and 0xFFL).toInt().coerceIn(0, 255)
        val gInt = ((colorArgb shr 8) and 0xFFL).toInt().coerceIn(0, 255)
        val bInt = (colorArgb and 0xFFL).toInt().coerceIn(0, 255)
        val r = rInt.toFloat()
        val g = gInt.toFloat()
        val b = bInt.toFloat()
        val normalizedOpacityPct = if (opacity in 0.0001f..1.0f && (params[keyOpacity] ?: 100f) > 1.0f) {
            (opacity * 100f).coerceIn(0f, 100f)
        } else {
            opacity.coerceIn(0f, 100f)
        }
        val hsvArr = FloatArray(3)
        android.graphics.Color.RGBToHSV(rInt, gInt, bInt, hsvArr)
        val nextParams = params.toMutableMap()
        nextParams[keyR] = r
        nextParams[keyG] = g
        nextParams[keyB] = b
        nextParams[keyOpacity] = normalizedOpacityPct
        if (keyR == "color_r") {
            nextParams["TintR"] = r
            nextParams["TintG"] = g
            nextParams["TintB"] = b
            nextParams["TintA"] = normalizedOpacityPct
            nextParams["color_h"] = hue ?: hsvArr[0]
            nextParams["color_s"] = saturation ?: hsvArr[1]
            nextParams["color_v"] = brightness ?: hsvArr[2]
        }
        return copy(
            accentColorArgb = (0xFF000000L or (colorArgb and 0xFFFFFFL)),
            params = nextParams
        )
    }
}

@Immutable
data class EffectPresetBundle(
    val id: String,
    val name: String,
    val category: String,
    val effects: List<FxEffectInstance>
)

object FxCatalog {
    val ALL_ITEMS: List<FxCatalogItem>
        get() = com.zenith.studio.customfx.CustomEffectRegistry.allCatalogItems() +
            CORE_ITEMS +
            FxCatalogExtended.EXTENDED_ITEMS

    val BUILT_IN_PRESETS: List<EffectPresetBundle> = listOf(
        EffectPresetBundle(
            "preset_frosted_glass", "Frosted Glass Pro", "Glass",
            listOf(
                FxEffectInstance("p1", "glass_morphism", "Glass Morphism", FxCategory.LAYER_STYLES, true, 0.7f),
                FxEffectInstance("p2", "inner_glow", "Inner Glow", FxCategory.LAYER_STYLES, true, 0.45f)
            )
        ),
        EffectPresetBundle(
            "preset_reeded_arch", "Reeded Architectural Glass", "Glass",
            listOf(
                FxEffectInstance("p3", "reeded_glass", "Reeded Glass", FxCategory.LAYER_STYLES, true, 0.65f),
                FxEffectInstance("p4", "drop_shadow", "Drop Shadow", FxCategory.LAYER_STYLES, true, 0.5f)
            )
        ),
        EffectPresetBundle(
            "preset_cyber_neon", "Cyberpunk Neon Glow", "Glow & Neon",
            listOf(
                FxEffectInstance("p5", "outer_glow", "Outer Glow", FxCategory.LAYER_STYLES, true, 0.85f),
                FxEffectInstance("p6", "ibis_bloom", "Bloom Glow", FxCategory.LIGHT_GLITCH, true, 0.75f),
                FxEffectInstance("p7", "chromatic_aberration", "Chromatic Aberration", FxCategory.LIGHT_GLITCH, true, 0.4f)
            )
        ),
        EffectPresetBundle(
            "preset_cmyk_print", "Vintage CMYK Print", "Retro & Halftone",
            listOf(
                FxEffectInstance("p8", "halftone_cmyk", "CMYK Press Halftone 2", FxCategory.HALFTONE_PRINT, true, 0.6f),
                FxEffectInstance("p9", "sketch_grain", "Film Grain", FxCategory.SKETCH_PIXEL, true, 0.35f)
            )
        ),
        EffectPresetBundle(
            "preset_vhs_glitch", "VHS Glitch", "Light & Glitch",
            listOf(
                FxEffectInstance("p10", "ibis_glitch", "Glitch Distortion", FxCategory.LIGHT_GLITCH, true, 0.7f),
                FxEffectInstance("p11", "chromatic_aberration", "Chromatic Aberration", FxCategory.LIGHT_GLITCH, true, 0.6f),
                FxEffectInstance("p12", "artistic_hologram", "Hologram Scanlines", FxCategory.ARTISTIC_BRUSH, true, 0.5f)
            )
        ),
        EffectPresetBundle(
            "preset_chrome_liquid", "Chrome Liquid", "3D & Bevel",
            listOf(
                FxEffectInstance("p13", "bevel_emboss", "Bevel & Emboss", FxCategory.LAYER_STYLES, true, 0.8f),
                FxEffectInstance("p14", "sketch_chrome", "Chrome", FxCategory.SKETCH_PIXEL, true, 0.75f)
            )
        )
    )

    private val CORE_ITEMS: List<FxCatalogItem> = listOf(
        // Zenith Studio Repeat Suite (listed first in Repeat & All for instant discovery)
        FxCatalogItem("repeat_linear", "Linear Repeat", "Repeat Suite (Zenith Studio)", FxCategory.REPEAT, 1.0f),
        FxCatalogItem("repeat_cascade", "Standard Cascade Repeat", "Repeat Suite (Zenith Studio)", FxCategory.REPEAT, 1.0f),
        FxCatalogItem("repeat_grid", "Grid Repeat", "Repeat Suite (Zenith Studio)", FxCategory.REPEAT, 1.0f),
        FxCatalogItem("repeat_radial", "Radial Repeat", "Repeat Suite (Zenith Studio)", FxCategory.REPEAT, 1.0f),
        FxCatalogItem("repeat_path", "Repeat Along Path", "Repeat Suite (Zenith Studio)", FxCategory.REPEAT, 1.0f),
        FxCatalogItem("repeat_scatter", "Scatter Repeat", "Repeat Suite (Zenith Studio)", FxCategory.REPEAT, 1.0f),
        // Procedural & Color Adjust (including Zenith Studio Gradient Flow)
        FxCatalogItem("gradient_flow", "Gradient Flow", "4-Color Fluid Mesh (Zenith Studio)", FxCategory.COLOR_ADJUST, 1.0f),
        FxCatalogItem("dithering", "Dithering", "Color Adjust", FxCategory.COLOR_ADJUST, 0.45f),
        FxCatalogItem("exposure", "Exposure", "Color Adjust", FxCategory.COLOR_ADJUST, 0.3f, -1f, 1f),
        FxCatalogItem("brightness", "Brightness", "Color Adjust", FxCategory.COLOR_ADJUST, 0.25f, -1f, 1f),
        FxCatalogItem("contrast", "Contrast", "Color Adjust", FxCategory.COLOR_ADJUST, 0.4f, -1f, 1f),
        FxCatalogItem("saturation", "Saturation", "Color Adjust", FxCategory.COLOR_ADJUST, 0.5f, -1f, 1f),
        FxCatalogItem("hue_shift", "Hue Shift", "Color Adjust", FxCategory.COLOR_ADJUST, 0.3f, -1f, 1f),
        FxCatalogItem("vignette", "Vignette", "Color Adjust", FxCategory.COLOR_ADJUST, 0.5f),
        FxCatalogItem("vignette_focus_2", "Vignette Focus 2", "Color Adjust", FxCategory.COLOR_ADJUST, 0.55f),
        FxCatalogItem("fast_adjusting", "Fast Adjusting", "Color Adjust", FxCategory.COLOR_ADJUST, 0.5f),
        FxCatalogItem("color_grayscale", "Grayscale", "Color Adjust", FxCategory.COLOR_ADJUST, 1.0f),
        FxCatalogItem("color_sepia", "Sepia Tone 2", "Color Adjust", FxCategory.COLOR_ADJUST, 0.8f),
        FxCatalogItem("camera_raw", "Camera Raw (16-Param Grading)", "Color Adjust", FxCategory.COLOR_ADJUST, 0.5f),
        // Engine A: 13 Layer Styles & Shaders
        FxCatalogItem("drop_shadow", "Drop Shadow", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.6f),
        FxCatalogItem("inner_shadow", "Inner Shadow", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.5f),
        FxCatalogItem("stroke_fx", "Stroke / Border", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.5f),
        FxCatalogItem("outer_glow", "Outer Glow", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.7f),
        FxCatalogItem("inner_glow", "Inner Glow (Fibonacci Spiral)", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.55f),
        FxCatalogItem("bevel_emboss", "Bevel & Emboss (AGSL)", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.65f),
        FxCatalogItem("satin", "Satin Contour Wave", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.45f),
        FxCatalogItem("color_overlay", "Color Overlay", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.5f),
        FxCatalogItem("gradient_overlay", "Gradient Overlay", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.6f),
        FxCatalogItem("pattern_overlay", "Pattern Overlay", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.4f),
        FxCatalogItem("glass_morphism", "Glass Morphism (Voronoi AGSL)", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.65f),
        FxCatalogItem("reeded_glass", "Reeded Glass (Fluted AGSL)", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.6f),
        FxCatalogItem("grids_fx", "Grids Overlay", "Layer Styles (fx)", FxCategory.LAYER_STYLES, 0.4f),
        FxCatalogItem("color_rgb", "RGB Level Mixer 2", "Color Adjustments", FxCategory.COLOR_ADJUST, 0.5f),
        FxCatalogItem("color_highlights", "Highlight Levels 2", "Color Adjustments", FxCategory.COLOR_ADJUST, 0.4f, -1f, 1f),
        FxCatalogItem("color_shadows", "Shadow Recovery 2", "Color Adjustments", FxCategory.COLOR_ADJUST, 0.4f, -1f, 1f),
        FxCatalogItem("color_temp", "Color Temperature 2", "Color Adjustments", FxCategory.COLOR_ADJUST, 0.35f, -1f, 1f),
        FxCatalogItem("color_replace", "Replace Color 2", "Color Adjustments", FxCategory.COLOR_ADJUST, 0.5f),
        FxCatalogItem("chroma_key", "Chroma Key Knockout", "Color Adjustments", FxCategory.COLOR_ADJUST, 0.5f),
        FxCatalogItem("color_balance", "Color Balance", "Color Adjustments", FxCategory.COLOR_ADJUST, 0.5f),
        FxCatalogItem("invert_tonal", "Invert Color", "Color Adjustments", FxCategory.COLOR_ADJUST, 1.0f),
        FxCatalogItem("threshold", "Threshold", "Color Adjustments", FxCategory.COLOR_ADJUST, 0.5f),
        FxCatalogItem("posterize", "Posterize", "Color Adjustments", FxCategory.COLOR_ADJUST, 0.5f)
    )
}
