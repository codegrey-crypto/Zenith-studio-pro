package com.zenith.studio.effects.blending

import androidx.compose.runtime.Immutable
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerModel

/**
 * Seven canonical blending categories aligned with W3C Compositing & Blending Level 1/2,
 * ISO 32000 PDF, and Adobe Photoshop.
 */
enum class BlendCategory(val label: String) {
    NORMAL("Normal"),
    DARKEN("Darken"),
    LIGHTEN("Lighten"),
    CONTRAST("Contrast"),
    INVERSION("Inversion"),
    COMPONENT("Component"),
    MASK_PORTER_DUFF("Mask / Porter-Duff")
}

/**
 * Neutral color anchor for a blend mode:
 * - [WHITE]: `1.0` leaves backdrop unchanged (Darken group)
 * - [BLACK]: `0.0` leaves backdrop unchanged (Lighten / Inversion groups)
 * - [GRAY_50]: `0.5` leaves backdrop unchanged (Contrast group)
 * - [NONE]: No single neutral anchor
 */
enum class NeutralColor(val badge: String?, val value: Float) {
    NONE(null, 0f),
    WHITE("W", 1f),
    BLACK("B", 0f),
    GRAY_50("50%", 0.5f)
}

/**
 * Hardware acceleration routing tier for compositing.
 */
enum class BlendHardwareTier {
    /** Fixed-function GPU ROPs / Porter-Duff hardware equations. */
    TIER_1_ROP_NATIVE,
    /** Android API 29+ Skia built-in W3C / PDF BlendMode. */
    TIER_2_SKIA_BUILTIN,
    /** Extended Photoshop / Special-8 / Rec.601 custom AGSL / GLSL ES 3.0 / CPU-exact path. */
    TIER_3_CUSTOM_SHADER
}

/**
 * ISO 32000 / Photoshop Layer Group compositing semantics.
 */
enum class GroupCompositingMode(val label: String, val wireValue: String, val description: String) {
    PASS_THROUGH(
        label = "Pass Through",
        wireValue = "pass_through",
        description = "Children blend directly against the outer backdrop."
    ),
    ISOLATED(
        label = "Isolated",
        wireValue = "isolated",
        description = "Children blend inside a transparent offscreen group buffer."
    ),
    KNOCKOUT(
        label = "Knockout",
        wireValue = "knockout",
        description = "Each sibling blends against the initial backdrop and knocks out lower siblings."
    );

    companion object {
        fun fromWireValue(raw: String?): GroupCompositingMode {
            if (raw.isNullOrBlank()) return PASS_THROUGH
            val clean = raw.trim().lowercase().replace('-', '_')
            return entries.firstOrNull {
                it.wireValue == clean || it.name.equals(clean, ignoreCase = true) || it.label.equals(raw.trim(), ignoreCase = true)
            } ?: PASS_THROUGH
        }
    }
}

@Immutable
data class BlendModeSpec(
    val mode: LayerBlendMode,
    val category: BlendCategory,
    val neutralColor: NeutralColor = NeutralColor.NONE,
    val isSpecial8: Boolean = false,
    val isAssociative: Boolean = false,
    val hardwareTier: BlendHardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
    val description: String = ""
)

/**
 * Sealed state machine for live Blend Mode browsing without mutating the undo stack
 * until the user commits a choice.
 */
sealed interface BlendPickerState {
    data object Closed : BlendPickerState
    data class Browsing(
        val committedMode: LayerBlendMode,
        val previewMode: LayerBlendMode,
        val activeCategory: BlendCategory
    ) : BlendPickerState

    data class UnsupportedFallback(
        val mode: LayerBlendMode,
        val reason: String
    ) : BlendPickerState
}

/**
 * Canonical specification catalog for every [LayerBlendMode] supported by Zenith Studio.
 *
 * Also drives the 3-Layer Sandwich Cache associativity boundary: any upper layer whose blend
 * mode is non-associative (`!spec.isAssociative`) or uses a backdrop-sampling effect
 * (`glass_morphism`, `reeded_glass`) MUST halt `TopCache` flattening below it.
 */
object BlendModeCatalog {

    private val backdropSamplingEffectIds = setOf(
        "glass_morphism",
        "reeded_glass",
        "backdrop_blur",
        "frosted_glass"
    )

    val specsByMode: Map<LayerBlendMode, BlendModeSpec> = mapOf(
        // 1. Normal
        LayerBlendMode.NORMAL to BlendModeSpec(
            mode = LayerBlendMode.NORMAL,
            category = BlendCategory.NORMAL,
            neutralColor = NeutralColor.NONE,
            isSpecial8 = false,
            isAssociative = true,
            hardwareTier = BlendHardwareTier.TIER_1_ROP_NATIVE,
            description = "Standard Source-Over compositing."
        ),
        LayerBlendMode.DISSOLVE to BlendModeSpec(
            mode = LayerBlendMode.DISSOLVE,
            category = BlendCategory.NORMAL,
            neutralColor = NeutralColor.NONE,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Stochastic spatial dithering based on pixel opacity."
        ),

        // 2. Darken (Neutral: White)
        LayerBlendMode.DARKEN to BlendModeSpec(
            mode = LayerBlendMode.DARKEN,
            category = BlendCategory.DARKEN,
            neutralColor = NeutralColor.WHITE,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Keeps the darker RGB channel of source and backdrop."
        ),
        LayerBlendMode.MULTIPLY to BlendModeSpec(
            mode = LayerBlendMode.MULTIPLY,
            category = BlendCategory.DARKEN,
            neutralColor = NeutralColor.WHITE,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "W3C Multiply (Cb * Cs with Source-Over transparency preservation)."
        ),
        LayerBlendMode.COLOR_BURN to BlendModeSpec(
            mode = LayerBlendMode.COLOR_BURN,
            category = BlendCategory.DARKEN,
            neutralColor = NeutralColor.WHITE,
            isSpecial8 = true,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Darkens backdrop by increasing contrast; Special-8 Fill Opacity."
        ),
        LayerBlendMode.LINEAR_BURN to BlendModeSpec(
            mode = LayerBlendMode.LINEAR_BURN,
            category = BlendCategory.DARKEN,
            neutralColor = NeutralColor.WHITE,
            isSpecial8 = true,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Subtracts inverted source from backdrop (Cb + Cs - 1); Special-8."
        ),
        LayerBlendMode.DARKER_COLOR to BlendModeSpec(
            mode = LayerBlendMode.DARKER_COLOR,
            category = BlendCategory.DARKEN,
            neutralColor = NeutralColor.WHITE,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Selects entire pixel with lower Rec. 601 luminance."
        ),

        // 3. Lighten (Neutral: Black)
        LayerBlendMode.LIGHTEN to BlendModeSpec(
            mode = LayerBlendMode.LIGHTEN,
            category = BlendCategory.LIGHTEN,
            neutralColor = NeutralColor.BLACK,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Keeps the lighter RGB channel of source and backdrop."
        ),
        LayerBlendMode.SCREEN to BlendModeSpec(
            mode = LayerBlendMode.SCREEN,
            category = BlendCategory.LIGHTEN,
            neutralColor = NeutralColor.BLACK,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Inverse multiply (Cb + Cs - Cb * Cs) for natural light blending."
        ),
        LayerBlendMode.COLOR_DODGE to BlendModeSpec(
            mode = LayerBlendMode.COLOR_DODGE,
            category = BlendCategory.LIGHTEN,
            neutralColor = NeutralColor.BLACK,
            isSpecial8 = true,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Brightens backdrop by decreasing contrast; Special-8 Fill Opacity."
        ),
        LayerBlendMode.LINEAR_DODGE to BlendModeSpec(
            mode = LayerBlendMode.LINEAR_DODGE,
            category = BlendCategory.LIGHTEN,
            neutralColor = NeutralColor.BLACK,
            isSpecial8 = true,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Additive brightening (min(1, Cb + Cs)); Special-8 Fill Opacity."
        ),
        LayerBlendMode.ADD to BlendModeSpec(
            mode = LayerBlendMode.ADD,
            category = BlendCategory.LIGHTEN,
            neutralColor = NeutralColor.BLACK,
            isSpecial8 = true,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_1_ROP_NATIVE,
            description = "Linear Dodge (Add) alias for additive light glow."
        ),
        LayerBlendMode.LIGHTER_COLOR to BlendModeSpec(
            mode = LayerBlendMode.LIGHTER_COLOR,
            category = BlendCategory.LIGHTEN,
            neutralColor = NeutralColor.BLACK,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Selects entire pixel with higher Rec. 601 luminance."
        ),

        // 4. Contrast (Neutral: 50% Gray)
        LayerBlendMode.OVERLAY to BlendModeSpec(
            mode = LayerBlendMode.OVERLAY,
            category = BlendCategory.CONTRAST,
            neutralColor = NeutralColor.GRAY_50,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Multiplies darks and screens lights driven by backdrop luminance."
        ),
        LayerBlendMode.SOFT_LIGHT to BlendModeSpec(
            mode = LayerBlendMode.SOFT_LIGHT,
            category = BlendCategory.CONTRAST,
            neutralColor = NeutralColor.GRAY_50,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "W3C smooth cubic polynomial soft-contrast dodge/burn."
        ),
        LayerBlendMode.HARD_LIGHT to BlendModeSpec(
            mode = LayerBlendMode.HARD_LIGHT,
            category = BlendCategory.CONTRAST,
            neutralColor = NeutralColor.GRAY_50,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Multiplies darks and screens lights driven by source color."
        ),
        LayerBlendMode.VIVID_LIGHT to BlendModeSpec(
            mode = LayerBlendMode.VIVID_LIGHT,
            category = BlendCategory.CONTRAST,
            neutralColor = NeutralColor.GRAY_50,
            isSpecial8 = true,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Color Burn below 50% gray, Color Dodge above 50%; Special-8."
        ),
        LayerBlendMode.LINEAR_LIGHT to BlendModeSpec(
            mode = LayerBlendMode.LINEAR_LIGHT,
            category = BlendCategory.CONTRAST,
            neutralColor = NeutralColor.GRAY_50,
            isSpecial8 = true,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Linear Burn/Dodge contrast (Cb + 2*Cs - 1); Special-8."
        ),
        LayerBlendMode.PIN_LIGHT to BlendModeSpec(
            mode = LayerBlendMode.PIN_LIGHT,
            category = BlendCategory.CONTRAST,
            neutralColor = NeutralColor.GRAY_50,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Replaces colors based on source brightness vs 50% gray."
        ),
        LayerBlendMode.HARD_MIX to BlendModeSpec(
            mode = LayerBlendMode.HARD_MIX,
            category = BlendCategory.CONTRAST,
            neutralColor = NeutralColor.NONE,
            isSpecial8 = true,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "High-contrast 8-color posterized threshold; Special-8 Fill smooths transition."
        ),

        // 5. Inversion (Neutral: Black)
        LayerBlendMode.DIFFERENCE to BlendModeSpec(
            mode = LayerBlendMode.DIFFERENCE,
            category = BlendCategory.INVERSION,
            neutralColor = NeutralColor.BLACK,
            isSpecial8 = true,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Absolute channel difference |Cb - Cs|; Special-8 Fill Opacity."
        ),
        LayerBlendMode.EXCLUSION to BlendModeSpec(
            mode = LayerBlendMode.EXCLUSION,
            category = BlendCategory.INVERSION,
            neutralColor = NeutralColor.BLACK,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Lower-contrast inversion (Cb + Cs - 2*Cb*Cs)."
        ),
        LayerBlendMode.SUBTRACT to BlendModeSpec(
            mode = LayerBlendMode.SUBTRACT,
            category = BlendCategory.INVERSION,
            neutralColor = NeutralColor.BLACK,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Clamped channel subtraction max(0, Cb - Cs)."
        ),
        LayerBlendMode.DIVIDE to BlendModeSpec(
            mode = LayerBlendMode.DIVIDE,
            category = BlendCategory.INVERSION,
            neutralColor = NeutralColor.WHITE,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_3_CUSTOM_SHADER,
            description = "Divides backdrop by source (Cb / Cs) with white neutral."
        ),

        // 6. Component (Non-Separable Rec. 601: 0.30, 0.59, 0.11)
        LayerBlendMode.HUE to BlendModeSpec(
            mode = LayerBlendMode.HUE,
            category = BlendCategory.COMPONENT,
            neutralColor = NeutralColor.NONE,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Source hue with backdrop saturation and Rec. 601 luminosity."
        ),
        LayerBlendMode.SATURATION to BlendModeSpec(
            mode = LayerBlendMode.SATURATION,
            category = BlendCategory.COMPONENT,
            neutralColor = NeutralColor.NONE,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Source saturation with backdrop hue and Rec. 601 luminosity."
        ),
        LayerBlendMode.COLOR to BlendModeSpec(
            mode = LayerBlendMode.COLOR,
            category = BlendCategory.COMPONENT,
            neutralColor = NeutralColor.NONE,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Source hue & saturation with backdrop Rec. 601 luminosity."
        ),
        LayerBlendMode.LUMINOSITY to BlendModeSpec(
            mode = LayerBlendMode.LUMINOSITY,
            category = BlendCategory.COMPONENT,
            neutralColor = NeutralColor.NONE,
            isSpecial8 = false,
            isAssociative = false,
            hardwareTier = BlendHardwareTier.TIER_2_SKIA_BUILTIN,
            description = "Source Rec. 601 luminosity with backdrop hue & saturation."
        ),

        // 7. Mask / Porter-Duff
        LayerBlendMode.CLEAR to BlendModeSpec(LayerBlendMode.CLEAR, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Clears both color and alpha."),
        LayerBlendMode.SRC to BlendModeSpec(LayerBlendMode.SRC, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Replaces destination with source."),
        LayerBlendMode.DST to BlendModeSpec(LayerBlendMode.DST, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, true, BlendHardwareTier.TIER_1_ROP_NATIVE, "Leaves destination unchanged."),
        LayerBlendMode.SRC_OVER to BlendModeSpec(LayerBlendMode.SRC_OVER, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, true, BlendHardwareTier.TIER_1_ROP_NATIVE, "Standard Porter-Duff Source Over."),
        LayerBlendMode.DST_OVER to BlendModeSpec(LayerBlendMode.DST_OVER, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Draws source behind destination."),
        LayerBlendMode.SRC_IN to BlendModeSpec(LayerBlendMode.SRC_IN, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Clips source strictly to destination alpha."),
        LayerBlendMode.DST_IN to BlendModeSpec(LayerBlendMode.DST_IN, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Masks destination by source alpha."),
        LayerBlendMode.SRC_OUT to BlendModeSpec(LayerBlendMode.SRC_OUT, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Shows source only outside destination."),
        LayerBlendMode.DST_OUT to BlendModeSpec(LayerBlendMode.DST_OUT, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Erases destination where source is opaque."),
        LayerBlendMode.SRC_ATOP to BlendModeSpec(LayerBlendMode.SRC_ATOP, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Draws source over destination where destination exists."),
        LayerBlendMode.DST_ATOP to BlendModeSpec(LayerBlendMode.DST_ATOP, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Draws destination over source where source exists."),
        LayerBlendMode.XOR to BlendModeSpec(LayerBlendMode.XOR, BlendCategory.MASK_PORTER_DUFF, NeutralColor.NONE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Keeps non-overlapping regions of source and destination."),
        LayerBlendMode.PLUS_LIGHTER to BlendModeSpec(LayerBlendMode.PLUS_LIGHTER, BlendCategory.MASK_PORTER_DUFF, NeutralColor.BLACK, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Clamped additive Porter-Duff Plus."),
        LayerBlendMode.PLUS_DARKER to BlendModeSpec(LayerBlendMode.PLUS_DARKER, BlendCategory.MASK_PORTER_DUFF, NeutralColor.WHITE, false, false, BlendHardwareTier.TIER_3_CUSTOM_SHADER, "Subtractive Porter-Duff Plus Darker."),
        LayerBlendMode.MODULATE to BlendModeSpec(LayerBlendMode.MODULATE, BlendCategory.MASK_PORTER_DUFF, NeutralColor.WHITE, false, false, BlendHardwareTier.TIER_1_ROP_NATIVE, "Channel+alpha product (Cs*Cb, as*ab); distinct from W3C Multiply.")
    )

    fun specOf(mode: LayerBlendMode): BlendModeSpec =
        specsByMode[mode] ?: specsByMode.getValue(LayerBlendMode.NORMAL)

    fun modesInCategory(category: BlendCategory, includeAliases: Boolean = false): List<LayerBlendMode> {
        return LayerBlendMode.entries.filter { mode ->
            if (!includeAliases && mode == LayerBlendMode.ADD) return@filter false
            specOf(mode).category == category
        }
    }

    /**
     * Returns true if [mode] can safely be pre-flattened into a `TopCache` offscreen bitmap
     * above an actively edited layer without altering the mathematical compositing result.
     */
    fun isAssociative(mode: LayerBlendMode): Boolean = specOf(mode).isAssociative

    /**
     * Returns true if [layer] reads the live backdrop beneath it (via a non-associative blend
     * mode, masking, or a backdrop-sampling effect like Glass Morphism / Reeded Glass),
     * requiring the 3-Layer Sandwich Cache to halt `TopCache` flattening below it.
     */
    fun isBackdropDependentLayer(layer: LayerModel): Boolean {
        if (!layer.visible || layer.opacity <= 0.002f) return false
        if (!isAssociative(layer.blendMode)) return true
        if (layer.effectiveMaskMode() != com.zenith.studio.data.models.LayerMaskMode.NONE) return true
        if (layer.fxStack.any { it.enabled && it.intensity > 0.001f && it.typeId in backdropSamplingEffectIds }) {
            return true
        }
        if (layer.kind == com.zenith.studio.data.models.LayerKind.ADJUSTMENT) return true
        if (layer.kind == com.zenith.studio.data.models.LayerKind.GROUP &&
            layer.groupCompositing == GroupCompositingMode.KNOCKOUT
        ) {
            return true
        }
        return false
    }
}
