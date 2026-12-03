package com.zenithstudio.text

import androidx.compose.runtime.Immutable
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeTextureState
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import java.util.UUID

/**
 * Filter categories for the dedicated Text Style Presets Library Modal.
 */
enum class TextPresetCategory(val label: String) {
    ALL("All"),
    CUSTOM_SAVED("Custom Saved"),
    THREE_D_METALLIC("3D & Metallic"),
    NEON_GLOW("Neon & Glow"),
    RETRO_VINTAGE("Retro & Vintage"),
    COMIC_POP("Comic & Pop"),
    GRADIENT_MODERN("Gradient & Modern"),
    MINIMAL_ELEGANT("Minimal & Elegant"),
    GLITCH_SCI_FI("Glitch & Sci-Fi")
}

/**
 * Immutable data schema for non-destructive layered typography presets.
 * Encapsulates font family, fill/gradient, border/stroke, drop/inner shadow, glow, 3D bevels,
 * and the full non-destructive `fxStack` (`Effects` inspector stack).
 */
@Immutable
data class TextStylePresetModel(
    val id: String,
    val title: String,
    val category: TextPresetCategory,
    val fxStyleCount: Int = 2,
    val fontFamily: StudioFontFamily = StudioFontFamily.CYBER_DISPLAY,
    val fontAssetId: String = "ttf_space_grotesk",
    val customFontPath: String? = null,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val isUnderlined: Boolean = false,
    val letterSpacing: Float = 0.04f,
    val lineSpacing: Float = 1.0f,
    val fill: FillStyle = FillStyle(),
    val glowRadius: Float = 0f,
    val glowColorArgb: Long = 0xFF00E5FF,
    val borderShadows: List<BorderShadowItem> = emptyList(),
    val threeD: ThreeDExtrusionState = ThreeDExtrusionState(),
    val fxStack: List<FxEffectInstance> = emptyList(),
    val shapeTexture: ShapeTextureState = ShapeTextureState(),
    val previewBadgeColorArgb: Long = 0xFFFFD600,
    val previewStrokeColorArgb: Long = 0xFF000000,
    val isCustom: Boolean = false
) {
    val totalActiveEffectsCount: Int
        get() {
            val computed = fxStack.count { it.enabled } +
                borderShadows.count { it.enabled } +
                (if (glowRadius > 0f) 1 else 0) +
                (if (threeD.enabled) 1 else 0)
            return computed.coerceAtLeast(fxStyleCount)
        }

    val styleTagText: String
        get() {
            val fxBadge = if (fxStack.isNotEmpty()) {
                "$totalActiveEffectsCount FX Layer Styles (${fxStack.size} Stack FX)"
            } else {
                "$totalActiveEffectsCount FX Layer Styles"
            }
            return "$fxBadge | ${category.label}"
        }

    /**
     * Applies all preset typography, fill, border, shadow, glow, 3D parameters, and full `fxStack`
     * onto [layer] non-destructively while preserving the user's text content and transform.
     */
    fun applyToLayer(layer: LayerModel): LayerModel {
        LayerBitmapCacheManager.invalidateLayer(layer.id)
        layer.parentGroupId?.let { LayerBitmapCacheManager.invalidateLayer(it) }

        val clonedBorderShadows = borderShadows.map { bs ->
            bs.copy(id = "bs_${UUID.randomUUID().toString().take(6)}")
        }
        val clonedFxStack = fxStack.map { fx ->
            fx.copy(
                id = "fx_${UUID.randomUUID().toString().take(6)}",
                params = fx.params.toMap()
            )
        }
        val clonedFill = fill.copy(
            stops = fill.stops.map { it.copy() }
        )
        return layer.copy(
            fontFamily = fontFamily,
            fontAssetId = fontAssetId,
            customFontPath = customFontPath ?: layer.customFontPath,
            isBold = isBold,
            isItalic = isItalic,
            isUnderlined = isUnderlined,
            letterSpacing = letterSpacing,
            lineSpacing = lineSpacing,
            fill = clonedFill,
            glowRadius = glowRadius,
            glowColorArgb = glowColorArgb,
            borderShadows = clonedBorderShadows,
            threeD = threeD.copy(),
            fxStack = clonedFxStack,
            shapeTexture = if (shapeTexture.enabled && shapeTexture.assetUri.isNotBlank()) {
                shapeTexture.copy()
            } else {
                layer.shapeTexture
            }
        )
    }
}
