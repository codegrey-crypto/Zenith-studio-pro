package com.zenith.studio.presentation.workspace.canvas

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ViewportTransform
import com.zenith.studio.presentation.workspace.SnapGuideLine

val LocalTransientGestureState = compositionLocalOf<TransientCanvasGestureState?> { null }

/**
 * Mutable transient canvas & inspector gesture buffer decoupled from the main Compose/ViewModel state tree.
 *
 * High-frequency `ACTION_MOVE` pointer events and inspector scrubs (MoveTouchpad, Rotate, Size,
 * Skew, Opacity, Fill Color, Border Width & Offset X/Y, Stroke Trim) mutate fields here and bump
 * [drawTick], which is observed EXCLUSIVELY inside `InteractiveCanvas`'s `Canvas { ... }` DrawScope.
 * This eliminates ViewModel document updates, Undo pushes, and sibling UI recompositions during
 * 60–120 FPS drags, committing ONE immutable update + ONE Undo snapshot on pointer up/cancel.
 */
@Stable
class TransientCanvasGestureState {

    private val _drawTick = mutableIntStateOf(0)

    /** Observed ONLY inside `Canvas`'s `DrawScope` to trigger draw-only invalidation. */
    val drawTick: Int
        get() = _drawTick.intValue

    private val _colorTick = mutableIntStateOf(0)

    /**
     * Dedicated tick bumped ONLY when `liveFillColorArgb` changes or clears, isolating
     * color inspector composables from 60–120Hz canvas pan/zoom/drag drawTick bursts.
     */
    val colorTick: Int
        get() = _colorTick.intValue

    private val _transformReadoutTick = mutableIntStateOf(0)

    /**
     * Dedicated micro-subscription tick bumped ONLY when layer position/size/rotation/skew
     * changes transiently, allowing leaf coordinate readouts (X/Y pills) to update without
     * recomposing outer workspace or inspector trees.
     */
    val transformReadoutTick: Int
        get() = _transformReadoutTick.intValue

    @Volatile
    var isGestureInteracting: Boolean = false
        private set

    @Volatile
    var isViewportGestureActive: Boolean = false
        private set

    @Volatile
    var viewport: ViewportTransform = ViewportTransform()
        private set

    @Volatile
    var draggedLayerId: String? = null
        private set

    @Volatile
    var layerDeltaX: Float = 0f
        private set

    @Volatile
    var layerDeltaY: Float = 0f
        private set

    @Volatile
    var rotatedLayerId: String? = null
        private set

    @Volatile
    var liveRotationDeg: Float? = null
        private set

    @Volatile
    var inspectorLayerId: String? = null
        private set

    @Volatile
    var liveWidth: Float? = null
        private set

    @Volatile
    var liveHeight: Float? = null
        private set

    @Volatile
    var liveSkewX: Float? = null
        private set

    @Volatile
    var liveSkewY: Float? = null
        private set

    @Volatile
    var liveOpacity: Float? = null
        private set

    @Volatile
    var liveFillOpacity: Float? = null
        private set

    @Volatile
    var liveFillColorArgb: Long? = null
        private set

    @Volatile
    var liveBorderId: String? = null
        private set

    @Volatile
    var liveBorderOffsetX: Float? = null
        private set

    @Volatile
    var liveBorderOffsetY: Float? = null
        private set

    @Volatile
    var liveBorderWidth: Float? = null
        private set

    @Volatile
    var liveStrokeTrimStart: Float? = null
        private set

    @Volatile
    var liveStrokeTrimEnd: Float? = null
        private set

    @Volatile
    var liveStrokeTrimOffset: Float? = null
        private set

    @Volatile
    var liveBorderShadowOverride: com.zenith.studio.data.models.BorderShadowItem? = null
        private set

    @Volatile
    var liveThreeDOverride: com.zenith.studio.data.models.ThreeDExtrusionState? = null
        private set

    @Volatile
    var liveFilletRadiusOverride: Float? = null
        private set

    @Volatile
    var livePopOutFeatherPx: Float? = null
        private set

    @Volatile
    var livePopOutEdgeOffsetPx: Float? = null
        private set

    // Live FX, Adjustment Layer, and Shape Texture transient overrides (zero ViewModel mutations during scrub)
    @Volatile
    var liveFxId: String? = null
        private set

    @Volatile
    var liveFxIntensity: Float? = null
        private set

    @Volatile
    var liveFxParamKey: String? = null
        private set

    @Volatile
    var liveFxParamValue: Float? = null
        private set

    @Volatile
    var liveFxColorKeyR: String? = null
        private set

    @Volatile
    var liveFxColorKeyG: String? = null
        private set

    @Volatile
    var liveFxColorKeyB: String? = null
        private set

    @Volatile
    var liveFxColorKeyOpacity: String? = null
        private set

    @Volatile
    var liveFxColorArgb: Long? = null
        private set

    @Volatile
    var liveFxColorOpacityPct: Float? = null
        private set

    @Volatile
    var liveAdjustmentParamsOverride: com.zenith.studio.effects.photoshop.AdjustmentLayerParams? = null
        private set

    @Volatile
    var liveTextureScalePct: Float? = null
        private set

    @Volatile
    var liveTextureOpacityPct: Float? = null
        private set

    @Volatile
    var activeSnapGuides: List<SnapGuideLine> = emptyList()
        private set

    @Volatile
    var transientUpdateCount: Int = 0
        private set

    fun beginGesture(initialViewport: ViewportTransform) {
        isGestureInteracting = true
        viewport = initialViewport
        isViewportGestureActive = false
        draggedLayerId = null
        layerDeltaX = 0f
        layerDeltaY = 0f
        rotatedLayerId = null
        liveRotationDeg = null
        activeSnapGuides = emptyList()
        bumpTick()
    }

    fun updateViewport(
        zoom: Float,
        panX: Float,
        panY: Float,
        rotation: Float,
        isLocked: Boolean
    ) {
        if (isLocked) return
        isGestureInteracting = true
        isViewportGestureActive = true
        viewport = ViewportTransform(
            zoom = zoom.coerceIn(0.05f, 20f),
            panX = panX,
            panY = panY,
            rotation = rotation,
            isLocked = false
        )
        transientUpdateCount++
        bumpTick()
    }

    fun updateViewport(vp: ViewportTransform) {
        updateViewport(
            zoom = vp.zoom,
            panX = vp.panX,
            panY = vp.panY,
            rotation = vp.rotation,
            isLocked = vp.isLocked
        )
    }

    fun updateLayerDrag(
        layerId: String,
        deltaX: Float,
        deltaY: Float,
        snapGuides: List<SnapGuideLine> = emptyList()
    ) {
        isGestureInteracting = true
        draggedLayerId = layerId
        layerDeltaX = deltaX
        layerDeltaY = deltaY
        activeSnapGuides = snapGuides
        transientUpdateCount++
        bumpTransformReadoutTick()
        bumpTick()
    }

    fun updateLayerRotation(
        layerId: String,
        rotationDeg: Float
    ) {
        isGestureInteracting = true
        rotatedLayerId = layerId
        liveRotationDeg = rotationDeg
        transientUpdateCount++
        bumpTransformReadoutTick()
        bumpTick()
    }

    fun updateInspectorTransform(
        layerId: String,
        deltaX: Float? = null,
        deltaY: Float? = null,
        rotationDeg: Float? = null,
        width: Float? = null,
        height: Float? = null,
        skewX: Float? = null,
        skewY: Float? = null
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        if (deltaX != null || deltaY != null) {
            draggedLayerId = layerId
            if (deltaX != null) layerDeltaX = deltaX
            if (deltaY != null) layerDeltaY = deltaY
        }
        if (rotationDeg != null) {
            rotatedLayerId = layerId
            liveRotationDeg = rotationDeg
        }
        if (width != null) liveWidth = width
        if (height != null) liveHeight = height
        if (skewX != null) liveSkewX = skewX
        if (skewY != null) liveSkewY = skewY
        transientUpdateCount++
        bumpTransformReadoutTick()
        bumpTick()
    }

    fun updateInspectorFxIntensity(
        layerId: String,
        effectId: String,
        intensity: Float
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        liveFxId = effectId
        liveFxIntensity = intensity.coerceIn(0f, 1f)
        transientUpdateCount++
        bumpTick()
    }

    fun updateInspectorFxParam(
        layerId: String,
        effectId: String,
        key: String,
        value: Float
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        liveFxId = effectId
        liveFxParamKey = key
        liveFxParamValue = value
        transientUpdateCount++
        bumpTick()
    }

    fun updateInspectorFxColor(
        layerId: String,
        effectId: String,
        keyR: String,
        keyG: String,
        keyB: String,
        keyOpacity: String,
        colorArgb: Long,
        opacityPct: Float
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        liveFxId = effectId
        liveFxColorKeyR = keyR
        liveFxColorKeyG = keyG
        liveFxColorKeyB = keyB
        liveFxColorKeyOpacity = keyOpacity
        liveFxColorArgb = colorArgb
        liveFxColorOpacityPct = opacityPct.coerceIn(0f, 100f)
        transientUpdateCount++
        bumpTick()
    }

    fun updateInspectorAdjustmentParams(
        layerId: String,
        params: com.zenith.studio.effects.photoshop.AdjustmentLayerParams
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        liveAdjustmentParamsOverride = params
        transientUpdateCount++
        bumpTick()
    }

    fun updateInspectorShapeTexture(
        layerId: String,
        scalePct: Float? = null,
        opacityPct: Float? = null
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        if (scalePct != null) liveTextureScalePct = scalePct
        if (opacityPct != null) liveTextureOpacityPct = opacityPct.coerceIn(0f, 100f)
        transientUpdateCount++
        bumpTick()
    }

    fun updateInspectorOpacity(
        layerId: String,
        opacity: Float? = null,
        fillOpacity: Float? = null
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        if (opacity != null) liveOpacity = opacity.coerceIn(0f, 1f)
        if (fillOpacity != null) liveFillOpacity = fillOpacity.coerceIn(0f, 1f)
        transientUpdateCount++
        bumpTick()
    }

    fun updateInspectorFillColor(
        layerId: String,
        colorArgb: Long,
        fillOpacity: Float? = null
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        liveFillColorArgb = colorArgb
        if (fillOpacity != null) liveFillOpacity = fillOpacity.coerceIn(0f, 1f)
        transientUpdateCount++
        bumpColorTick()
        bumpTick()
    }

    fun updateInspectorBorder(
        layerId: String,
        borderId: String,
        offsetX: Float? = null,
        offsetY: Float? = null,
        strokeWidth: Float? = null,
        trimStart: Float? = null,
        trimEnd: Float? = null,
        trimOffset: Float? = null
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        liveBorderId = borderId
        if (offsetX != null) liveBorderOffsetX = offsetX
        if (offsetY != null) liveBorderOffsetY = offsetY
        if (strokeWidth != null) liveBorderWidth = strokeWidth
        if (trimStart != null) liveStrokeTrimStart = trimStart
        if (trimEnd != null) liveStrokeTrimEnd = trimEnd
        if (trimOffset != null) liveStrokeTrimOffset = trimOffset
        transientUpdateCount++
        bumpTick()
    }

    fun updateLiveBorderShadow(
        layerId: String,
        item: com.zenith.studio.data.models.BorderShadowItem
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        liveBorderShadowOverride = item
        transientUpdateCount++
        bumpTick()
    }

    fun updateLiveThreeD(
        layerId: String,
        threeD: com.zenith.studio.data.models.ThreeDExtrusionState
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        liveThreeDOverride = threeD
        transientUpdateCount++
        bumpTick()
    }

    fun updateLiveFilletRadius(
        layerId: String,
        radiusPx: Float
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        liveFilletRadiusOverride = radiusPx.coerceIn(0f, 200f)
        transientUpdateCount++
        bumpTick()
    }

    val liveThreeDLayerId: String? get() = if (liveThreeDOverride != null) inspectorLayerId else null
    val liveFilletLayerId: String? get() = if (liveFilletRadiusOverride != null) inspectorLayerId else null

    fun clearLiveThreeD() {
        if (liveThreeDOverride != null) {
            liveThreeDOverride = null
            if (!hasInspectorPropertyOverride()) {
                isGestureInteracting = false
                inspectorLayerId = null
            }
            bumpTick()
        }
    }

    fun clearLiveFilletRadius() {
        if (liveFilletRadiusOverride != null) {
            liveFilletRadiusOverride = null
            if (!hasInspectorPropertyOverride()) {
                isGestureInteracting = false
                inspectorLayerId = null
            }
            bumpTick()
        }
    }

    fun updateLivePopOutMask(
        layerId: String,
        featherPx: Float? = null,
        edgeOffsetPx: Float? = null
    ) {
        isGestureInteracting = true
        inspectorLayerId = layerId
        featherPx?.let { livePopOutFeatherPx = it.coerceIn(0f, 32f) }
        edgeOffsetPx?.let { livePopOutEdgeOffsetPx = it.coerceIn(-40f, 40f) }
        transientUpdateCount++
        bumpTick()
    }

    fun clearLivePopOutMask() {
        if (livePopOutFeatherPx != null || livePopOutEdgeOffsetPx != null) {
            livePopOutFeatherPx = null
            livePopOutEdgeOffsetPx = null
            if (!hasInspectorPropertyOverride()) {
                isGestureInteracting = false
                inspectorLayerId = null
            }
            bumpTick()
        }
    }

    fun effectiveViewport(committedViewport: ViewportTransform): ViewportTransform {
        return if (isViewportGestureActive) viewport else committedViewport
    }

    fun activeTransientLayerId(): String? = draggedLayerId ?: rotatedLayerId ?: inspectorLayerId

    fun hasInspectorPropertyOverride(): Boolean = inspectorLayerId != null && (
        liveWidth != null || liveHeight != null || liveSkewX != null || liveSkewY != null ||
            liveOpacity != null || liveFillOpacity != null || liveFillColorArgb != null || liveBorderId != null ||
            liveBorderShadowOverride != null || liveThreeDOverride != null || liveFilletRadiusOverride != null ||
            livePopOutFeatherPx != null || livePopOutEdgeOffsetPx != null ||
            liveFxId != null || liveAdjustmentParamsOverride != null ||
            liveTextureScalePct != null || liveTextureOpacityPct != null
        )

    fun applyToLayerForOverlay(layer: LayerModel?): LayerModel? {
        if (layer == null) return null
        val targetId = activeTransientLayerId()
        if (targetId != layer.id) return layer
        var result: LayerModel = layer
        val t = result.transform
        val newPosX = if (draggedLayerId == layer.id) t.posX + layerDeltaX else t.posX
        val newPosY = if (draggedLayerId == layer.id) t.posY + layerDeltaY else t.posY
        val newRot = if (rotatedLayerId == layer.id) (liveRotationDeg ?: t.rotation) else t.rotation
        val newW = if (inspectorLayerId == layer.id) (liveWidth ?: t.width) else t.width
        val newH = if (inspectorLayerId == layer.id) (liveHeight ?: t.height) else t.height
        val newSkewX = if (inspectorLayerId == layer.id) (liveSkewX ?: t.skewX) else t.skewX
        val newSkewY = if (inspectorLayerId == layer.id) (liveSkewY ?: t.skewY) else t.skewY
        if (newPosX != t.posX || newPosY != t.posY || newRot != t.rotation ||
            newW != t.width || newH != t.height || newSkewX != t.skewX || newSkewY != t.skewY
        ) {
            result = result.copy(
                transform = t.copy(
                    posX = newPosX,
                    posY = newPosY,
                    rotation = newRot,
                    width = newW,
                    height = newH,
                    skewX = newSkewX,
                    skewY = newSkewY
                )
            )
        }
        if (inspectorLayerId == layer.id) {
            liveOpacity?.let { op -> result = result.copy(opacity = op) }
            liveFillOpacity?.let { fop -> result = result.copy(fillOpacity = fop) }
            liveFillColorArgb?.let { argb ->
                val f = result.fill
                val nextStops = if (f.mode == FillMode.GRADIENT && f.stops.isNotEmpty()) {
                    f.stops.mapIndexed { idx, st ->
                        if (idx == f.selectedStopIndex) st.copy(colorArgb = argb) else st
                    }
                } else f.stops
                result = result.copy(
                    fill = f.copy(
                        solidColorArgb = argb,
                        opacity = liveFillOpacity ?: f.opacity,
                        stops = nextStops
                    )
                )
            }
            val bId = liveBorderId
            if (bId != null) {
                result = result.copy(
                    borderShadows = result.borderShadows.map { bs ->
                        if (bs.id == bId) {
                            bs.copy(
                                borderOffsetX = liveBorderOffsetX ?: bs.borderOffsetX,
                                borderOffsetY = liveBorderOffsetY ?: bs.borderOffsetY,
                                strokeWidth = liveBorderWidth ?: bs.strokeWidth,
                                strokeTrimStart = liveStrokeTrimStart ?: bs.strokeTrimStart,
                                strokeTrimEnd = liveStrokeTrimEnd ?: bs.strokeTrimEnd,
                                strokeTrimOffset = liveStrokeTrimOffset ?: bs.strokeTrimOffset
                            )
                        } else bs
                    }
                )
            }
            val bsOverride = liveBorderShadowOverride
            if (bsOverride != null) {
                result = result.copy(
                    borderShadows = result.borderShadows.map { bs ->
                        if (bs.id == bsOverride.id) bsOverride else bs
                    }
                )
            }
            liveThreeDOverride?.let { td ->
                result = result.copy(threeD = td)
            }
            liveFilletRadiusOverride?.let { fr ->
                result = result.copy(
                    liveCompoundGroup = result.liveCompoundGroup.copy(
                        filletEnabled = fr > 0.5f,
                        filletRadiusPx = fr
                    ),
                    cornerRadius = fr
                )
            }
            if (livePopOutFeatherPx != null || livePopOutEdgeOffsetPx != null) {
                val sm = result.selectiveMask
                result = result.copy(
                    selectiveMask = sm.copy(
                        defaultFeatherPx = livePopOutFeatherPx ?: sm.defaultFeatherPx,
                        edgeOffsetPx = livePopOutEdgeOffsetPx ?: sm.edgeOffsetPx
                    )
                )
            }
            val fxTargetId = liveFxId
            if (fxTargetId != null) {
                val lIntensity = liveFxIntensity
                val lKey = liveFxParamKey
                val lVal = liveFxParamValue
                val lColor = liveFxColorArgb
                result = result.copy(
                    fxStack = result.fxStack.map { fx ->
                        if (fx.id != fxTargetId) {
                            fx
                        } else {
                            var updatedFx = if (lIntensity != null) fx.copy(intensity = lIntensity) else fx
                            if (lKey != null && lVal != null) {
                                val nextParams = HashMap(updatedFx.params)
                                nextParams[lKey] = lVal
                                updatedFx = updatedFx.copy(params = nextParams)
                            }
                            if (lColor != null) {
                                val nextParams = HashMap(updatedFx.params)
                                liveFxColorKeyR?.let { nextParams[it] = ((lColor ushr 16) and 0xFFL).toFloat() }
                                liveFxColorKeyG?.let { nextParams[it] = ((lColor ushr 8) and 0xFFL).toFloat() }
                                liveFxColorKeyB?.let { nextParams[it] = (lColor and 0xFFL).toFloat() }
                                liveFxColorKeyOpacity?.let { kOp ->
                                    liveFxColorOpacityPct?.let { nextParams[kOp] = it }
                                }
                                updatedFx = updatedFx.copy(params = nextParams)
                            }
                            updatedFx
                        }
                    }
                )
            }
            liveAdjustmentParamsOverride?.let { adj ->
                result = result.copy(adjustmentParams = adj)
            }
            if (liveTextureScalePct != null || liveTextureOpacityPct != null) {
                val tex = result.shapeTexture
                result = result.copy(
                    shapeTexture = tex.copy(
                        scalePct = liveTextureScalePct ?: tex.scalePct,
                        opacityPct = liveTextureOpacityPct ?: tex.opacityPct
                    )
                )
            }
        }
        return result
    }

    fun clear() {
        val hadColor = liveFillColorArgb != null
        val hadTransform = draggedLayerId != null || rotatedLayerId != null ||
            liveWidth != null || liveHeight != null || liveSkewX != null || liveSkewY != null
        val hadState = isGestureInteracting ||
            isViewportGestureActive ||
            hadTransform ||
            inspectorLayerId != null ||
            activeSnapGuides.isNotEmpty()
        isGestureInteracting = false
        isViewportGestureActive = false
        draggedLayerId = null
        layerDeltaX = 0f
        layerDeltaY = 0f
        rotatedLayerId = null
        liveRotationDeg = null
        inspectorLayerId = null
        liveWidth = null
        liveHeight = null
        liveSkewX = null
        liveSkewY = null
        liveOpacity = null
        liveFillOpacity = null
        liveFillColorArgb = null
        liveBorderId = null
        liveBorderOffsetX = null
        liveBorderOffsetY = null
        liveBorderWidth = null
        liveStrokeTrimStart = null
        liveStrokeTrimEnd = null
        liveStrokeTrimOffset = null
        liveBorderShadowOverride = null
        liveThreeDOverride = null
        liveFilletRadiusOverride = null
        livePopOutFeatherPx = null
        livePopOutEdgeOffsetPx = null
        liveFxId = null
        liveFxIntensity = null
        liveFxParamKey = null
        liveFxParamValue = null
        liveFxColorKeyR = null
        liveFxColorKeyG = null
        liveFxColorKeyB = null
        liveFxColorKeyOpacity = null
        liveFxColorArgb = null
        liveFxColorOpacityPct = null
        liveAdjustmentParamsOverride = null
        liveTextureScalePct = null
        liveTextureOpacityPct = null
        activeSnapGuides = emptyList()
        if (hadColor) {
            bumpColorTick()
        }
        if (hadTransform) {
            bumpTransformReadoutTick()
        }
        if (hadState) {
            bumpTick()
        }
    }

    private fun bumpTick() {
        _drawTick.intValue = _drawTick.intValue + 1
    }

    private fun bumpColorTick() {
        _colorTick.intValue = _colorTick.intValue + 1
    }

    private fun bumpTransformReadoutTick() {
        _transformReadoutTick.intValue = _transformReadoutTick.intValue + 1
    }
}
