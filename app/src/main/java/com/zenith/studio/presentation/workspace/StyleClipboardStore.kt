package com.zenith.studio.presentation.workspace

import androidx.compose.runtime.Immutable
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.effects.blending.GroupCompositingMode
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeTextureState
import java.util.UUID

/**
 * Deterministic inspector navigation state machine replacing scattered booleans.
 */
@Immutable
sealed interface InspectorViewState {
    data object Collapsed : InspectorViewState

    data class Hub(val page: Int = 0) : InspectorViewState

    data class Panel(
        val sheet: BottomInspectorSheet,
        val subTab: String = ""
    ) : InspectorViewState
}

enum class LayersSheetAnchor {
    TOP,
    BOTTOM
}

/**
 * Deterministic Quick Layers sheet state machine shared by the Top Header button
 * and the Bottom-Right Quick-Layers thumb button.
 */
@Immutable
sealed interface LayersSheetState {
    data object Closed : LayersSheetState

    data class Open(
        val anchor: LayersSheetAnchor,
        val blendDropdownLayerId: String? = null,
        val menuLayerId: String? = null
    ) : LayersSheetState
}

/**
 * Explicit granular paste targets exposed in the Layer Context Menu `Paste Style ▸` submenu.
 */
enum class PasteStyleTarget(val label: String) {
    FILL_AND_COLOR("Paste Fill & Color"),
    FRAME_AND_SHADOW("Paste Frame & Shadow"),
    OPACITY_AND_BLEND("Paste Opacity & Blend Mode"),
    EFFECTS("Paste Effects"),
    ALL_STYLE("Paste All Style")
}

@Immutable
data class CopiedBlendPayload(
    val opacity: Float,
    val fillOpacity: Float,
    val blendMode: LayerBlendMode,
    val groupCompositing: GroupCompositingMode
)

/**
 * Deterministic style & selective effects clipboard state machine.
 */
@Immutable
sealed interface StyleClipboardState {
    data object Empty : StyleClipboardState

    data class LayerStyle(
        val sourceLayerId: String,
        val sourceLayerName: String,
        val fill: FillStyle,
        val shapeTexture: ShapeTextureState,
        val frameShadow: List<BorderShadowItem>,
        val strokeThickness: Float,
        val blend: CopiedBlendPayload,
        val effects: List<FxEffectInstance>
    ) : StyleClipboardState

    data class EffectsOnly(
        val sourceLayerId: String,
        val sourceLayerName: String,
        val effects: List<FxEffectInstance>
    ) : StyleClipboardState

    fun hasStyleClipboard(): Boolean = this is LayerStyle

    fun hasLayerStyle(): Boolean = this is LayerStyle

    fun hasEffectsClipboard(): Boolean = when (this) {
        is Empty -> false
        is LayerStyle -> effects.isNotEmpty()
        is EffectsOnly -> effects.isNotEmpty()
    }

    fun canPasteTarget(target: PasteStyleTarget): Boolean = when (target) {
        PasteStyleTarget.EFFECTS -> hasEffectsClipboard()
        else -> this is LayerStyle
    }

    fun effectsList(): List<FxEffectInstance> = when (this) {
        is Empty -> emptyList()
        is LayerStyle -> effects
        is EffectsOnly -> effects
    }
}

/**
 * Pure, immutable cloning and paste engine for granular Layer Style and Selective Effects copy/paste.
 * Strictly preserves target layer geometry (position, width/height, rotation, skew, path, text content, imageUri)
 * and regenerates fresh unique IDs for cloned border/shadow and FX instances.
 */
object StyleClipboardEngine {

    fun copyLayerStyle(source: LayerModel): StyleClipboardState.LayerStyle {
        return StyleClipboardState.LayerStyle(
            sourceLayerId = source.id,
            sourceLayerName = source.name,
            fill = source.fill.copy(stops = source.fill.stops.map { it.copy() }),
            shapeTexture = source.shapeTexture.copy(),
            frameShadow = source.borderShadows.map { cloneBorderShadow(it, regenerateId = false) },
            strokeThickness = source.strokeThickness,
            blend = CopiedBlendPayload(
                opacity = source.opacity,
                fillOpacity = source.fillOpacity,
                blendMode = source.blendMode,
                groupCompositing = source.groupCompositing
            ),
            effects = source.fxStack.map { cloneFx(it, regenerateId = false) }
        )
    }

    fun copySelectedEffects(
        source: LayerModel,
        selectedEffectIds: Set<String>
    ): StyleClipboardState.EffectsOnly? {
        val chosen = source.fxStack
            .filter { it.id in selectedEffectIds }
            .map { cloneFx(it, regenerateId = false) }
        if (chosen.isEmpty()) return null
        return StyleClipboardState.EffectsOnly(
            sourceLayerId = source.id,
            sourceLayerName = source.name,
            effects = chosen
        )
    }

    fun applyLayerStylePaste(
        target: LayerModel,
        clipboard: StyleClipboardState,
        pasteTarget: PasteStyleTarget
    ): LayerModel? {
        return when (clipboard) {
            is StyleClipboardState.Empty -> null
            is StyleClipboardState.EffectsOnly -> {
                if (pasteTarget == PasteStyleTarget.EFFECTS || pasteTarget == PasteStyleTarget.ALL_STYLE) {
                    appendEffects(target, clipboard.effects)
                } else {
                    null
                }
            }
            is StyleClipboardState.LayerStyle -> {
                when (pasteTarget) {
                    PasteStyleTarget.FILL_AND_COLOR -> target.copy(
                        fill = clipboard.fill.copy(stops = clipboard.fill.stops.map { it.copy() }),
                        shapeTexture = clipboard.shapeTexture.copy()
                    )
                    PasteStyleTarget.FRAME_AND_SHADOW -> target.copy(
                        borderShadows = clipboard.frameShadow.map { cloneBorderShadow(it, regenerateId = true) },
                        strokeThickness = clipboard.strokeThickness
                    )
                    PasteStyleTarget.OPACITY_AND_BLEND -> target.copy(
                        opacity = clipboard.blend.opacity.coerceIn(0f, 1f),
                        fillOpacity = clipboard.blend.fillOpacity.coerceIn(0f, 1f),
                        blendMode = clipboard.blend.blendMode,
                        groupCompositing = clipboard.blend.groupCompositing
                    )
                    PasteStyleTarget.EFFECTS -> appendEffects(target, clipboard.effects)
                    PasteStyleTarget.ALL_STYLE -> target.copy(
                        fill = clipboard.fill.copy(stops = clipboard.fill.stops.map { it.copy() }),
                        shapeTexture = clipboard.shapeTexture.copy(),
                        borderShadows = clipboard.frameShadow.map { cloneBorderShadow(it, regenerateId = true) },
                        strokeThickness = clipboard.strokeThickness,
                        opacity = clipboard.blend.opacity.coerceIn(0f, 1f),
                        fillOpacity = clipboard.blend.fillOpacity.coerceIn(0f, 1f),
                        blendMode = clipboard.blend.blendMode,
                        groupCompositing = clipboard.blend.groupCompositing,
                        fxStack = target.fxStack + clipboard.effects.map { cloneFx(it, regenerateId = true) }
                    )
                }
            }
        }
    }

    fun appendEffects(target: LayerModel, effectsToClone: List<FxEffectInstance>): LayerModel {
        if (effectsToClone.isEmpty()) return target
        val cloned = effectsToClone.map { cloneFx(it, regenerateId = true) }
        return target.copy(fxStack = target.fxStack + cloned)
    }

    private fun cloneBorderShadow(item: BorderShadowItem, regenerateId: Boolean): BorderShadowItem {
        return item.copy(
            id = if (regenerateId) "bs_${UUID.randomUUID().toString().take(8)}" else item.id,
            shadowStops = item.shadowStops.map { it.copy() },
            innerStops = item.innerStops.map { it.copy() },
            strokeStops = item.strokeStops.map { it.copy() }
        )
    }

    private fun cloneFx(fx: FxEffectInstance, regenerateId: Boolean): FxEffectInstance {
        return fx.copy(
            id = if (regenerateId) "fx_${UUID.randomUUID().toString().take(8)}" else fx.id,
            params = fx.params.toMap()
        )
    }
}
