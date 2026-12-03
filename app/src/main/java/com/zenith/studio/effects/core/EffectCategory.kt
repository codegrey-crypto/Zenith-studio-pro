package com.zenith.studio.effects.core

import com.zenith.studio.data.models.FxCategory

/**
 * Functional mathematical families for the 138 offline on-device visual effects.
 * Maps between studio UI categories ([FxCategory]) and GPU/CPU execution domains.
 */
enum class EffectCategory(
    val id: String,
    val displayName: String,
    val requiresSpatialNeighborhood: Boolean,
    val supportsColorMatrixFastPath: Boolean
) {
    PRIMARY_COLOR(
        id = "primary_color",
        displayName = "Primary Color Adjustments",
        requiresSpatialNeighborhood = false,
        supportsColorMatrixFastPath = true
    ),
    SECONDARY_COLOR(
        id = "secondary_color",
        displayName = "Secondary Color & Chroma",
        requiresSpatialNeighborhood = false,
        supportsColorMatrixFastPath = false
    ),
    LAYER_STYLE(
        id = "layer_style",
        displayName = "Vector Geometry & Layer Styles",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    ),
    PRINT_HALFTONE(
        id = "print_halftone",
        displayName = "Print & Lithographic Halftone Screens",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    ),
    BLUR_GALLERY(
        id = "blur_gallery",
        displayName = "Spatial Convolutions & Blur Gallery",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    ),
    SPATIAL_DISTORTION(
        id = "spatial_distortion",
        displayName = "Spatial Coordinate Warping & Displacements",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    ),
    PAINTERLY_NPR(
        id = "painterly_npr",
        displayName = "Painterly, Sketch & Non-Photorealistic Rendering",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    ),
    BRUSH_STROKE(
        id = "brush_stroke",
        displayName = "Directional Brush & Ink Strokes",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    ),
    SKETCH_MEDIA(
        id = "sketch_media",
        displayName = "Physical Sketch & Graphic Media",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    ),
    PROCEDURAL_TEXTURE(
        id = "procedural_texture",
        displayName = "Procedural Textures & Noise Synthesis",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    ),
    LIGHT_GLITCH(
        id = "light_glitch",
        displayName = "Optical Light, Refraction & Glitch",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    ),
    ALGORITHMIC_CV(
        id = "algorithmic_cv",
        displayName = "Algorithmic Computer Vision & Statistical Denoising",
        requiresSpatialNeighborhood = true,
        supportsColorMatrixFastPath = false
    );

    companion object {
        fun fromFxCategory(fxCategory: FxCategory, typeId: String = ""): EffectCategory {
            if (typeId in setOf("despeckle", "dust_scratches", "median", "reduce_noise", "pixelate_facet")) {
                return ALGORITHMIC_CV
            }
            if (typeId in setOf("chroma_key", "color_replace", "color_rgb", "color_highlights", "color_shadows", "threshold", "posterize")) {
                return SECONDARY_COLOR
            }
            return when (fxCategory) {
                FxCategory.COLOR_ADJUST -> PRIMARY_COLOR
                FxCategory.LAYER_STYLES -> LAYER_STYLE
                FxCategory.HALFTONE_PRINT -> PRINT_HALFTONE
                FxCategory.BLUR_GALLERY -> BLUR_GALLERY
                FxCategory.DISTORT_GLASS -> SPATIAL_DISTORTION
                FxCategory.ARTISTIC_BRUSH -> PAINTERLY_NPR
                FxCategory.BRUSH_STROKES -> BRUSH_STROKE
                FxCategory.SKETCH_PIXEL -> SKETCH_MEDIA
                FxCategory.NOISE_STYLIZE -> PROCEDURAL_TEXTURE
                FxCategory.LIGHT_GLITCH -> LIGHT_GLITCH
                else -> PRIMARY_COLOR
            }
        }
    }
}
