package com.zenith.studio.presentation.workspace.canvas

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.geometry.HitTestTarget
import com.zenith.studio.domain.geometry.HitTestUtils
import com.zenith.studio.domain.geometry.MatrixMath
import com.zenith.studio.domain.geometry.PerspectiveMath
import com.zenith.studio.domain.moodboard.MoodboardManager
import com.zenith.studio.presentation.workspace.StudioTool
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import kotlin.math.atan2

object GestureHandler {

    fun Modifier.studioCanvasGestures(
        getState: () -> WorkspaceUiState,
        getCanvasCenter: () -> Offset,
        getBaseScale: () -> Float,
        hitRadiusScreenPx: Float,
        transientGesture: TransientCanvasGestureState = TransientCanvasGestureState(),
        onIntent: (WorkspaceIntent) -> Unit
    ): Modifier = this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val initialState = getState()
            transientGesture.beginGesture(initialState.viewport)
            var needsViewModelInteractingReset = false
            var hitTarget: HitTestTarget = HitTestTarget.None
            var pendingLayerDragId: String? = null
            var pendingLayerDragDx = 0f
            var pendingLayerDragDy = 0f
            var pendingLayerRotationDeg: Float? = null
            var didMutateViewportTransiently = false
            var startResizeTransform: com.zenith.studio.data.models.TransformState? = null
            var startCanvasTouch = Vec2(0f, 0f)
            var pendingResizeHandleIndex = -1
            var pendingResizeEndTouchX = 0f
            var pendingResizeEndTouchY = 0f
            var hasPendingTransientResize = false
            try {
                val canvasCenter = getCanvasCenter()
                val baseScale = getBaseScale()
                val artboard = initialState.document.activeArtboard
                val activeLayer = initialState.document.activeLayer
                val totalScale = (baseScale * initialState.viewport.zoom).coerceAtLeast(0.05f)
                val inverseZoomScale = 1f / totalScale
                val hitRadiusArtboard = (hitRadiusScreenPx / totalScale).coerceIn(18f, 96f)

                val downArtboardPt = MatrixMath.screenToArtboard(
                    screenPt = down.position,
                    canvasCenter = canvasCenter,
                    artboardWidth = artboard.widthPx,
                    artboardHeight = artboard.heightPx,
                    baseScale = baseScale,
                    viewport = initialState.viewport
                )

                val isPersp = initialState.activeTool == StudioTool.PERSPECTIVE ||
                    initialState.activeBottomSheet == com.zenith.studio.presentation.workspace.BottomInspectorSheet.PERSPECTIVE_FORM
                val isMesh = initialState.activeTool == StudioTool.MESH ||
                    initialState.activeBottomSheet == com.zenith.studio.presentation.workspace.BottomInspectorSheet.MESH_FORM
                val isPen = initialState.activeTool == StudioTool.PEN ||
                    initialState.activeBottomSheet == com.zenith.studio.presentation.workspace.BottomInspectorSheet.PEN_STUDIO
                val isRuler = initialState.activeTool == StudioTool.RULER ||
                    initialState.activeBottomSheet == com.zenith.studio.presentation.workspace.BottomInspectorSheet.RULER_CONFIG
                val isBorderShadowSheetOpen = initialState.activeBottomSheet == com.zenith.studio.presentation.workspace.BottomInspectorSheet.BORDER_SHADOW
                val canInteractGizmos = isBorderShadowSheetOpen ||
                    initialState.activeBottomSheet == com.zenith.studio.presentation.workspace.BottomInspectorSheet.COLOR_FILL ||
                    initialState.activeTool == StudioTool.SELECT ||
                    initialState.activeTool == StudioTool.MOVE
                val hasBorderShadowGradient = canInteractGizmos &&
                    activeLayer != null &&
                    !activeLayer.locked &&
                    activeLayer.visible &&
                    activeLayer.borderShadows.any { it.hasActiveCanvasGradient() }
                val isGradient = (
                    activeLayer != null &&
                        !activeLayer.locked &&
                        activeLayer.visible &&
                        activeLayer.fill.mode == com.zenith.studio.data.models.FillMode.GRADIENT &&
                        canInteractGizmos
                    ) || hasBorderShadowGradient
                val showPathBlurGizmo = activeLayer != null &&
                    !activeLayer.locked &&
                    activeLayer.visible &&
                    activeLayer.fxStack.any { it.enabled && it.typeId == "blur_path" } &&
                    (
                        initialState.activeBottomSheet == com.zenith.studio.presentation.workspace.BottomInspectorSheet.EFFECTS ||
                            initialState.activeTool == StudioTool.SELECT ||
                            initialState.activeTool == StudioTool.MOVE
                        )
                val cfg = initialState.document.config
                val show3DCageGizmo = cfg.gridEnabled &&
                    cfg.gridDimensionMode == com.zenith.studio.data.models.GridDimensionMode.THREE_D &&
                    cfg.threeDGrid.editCageHandlesOnCanvas

                // Strict Pointer Router Order:
                // Priority 1 (Active Tool Overlay Gizmos: GradientHandles, PathBlurHandles, Transform Handles, Bezier/Perspective/Mesh Nodes)
                // Priority 2 (Artboard Layers Top-to-Bottom Z-Order)
                // Priority 3 (Moodboard Reference Pins only inside pin rects when no Priority 1 gizmo was hit)
                val rawHitTarget = HitTestUtils.hitTestArtboardSpace(
                    artboardPt = downArtboardPt,
                    artboard = artboard,
                    activeLayer = activeLayer,
                    isPerspectiveMode = isPersp,
                    perspectiveTarget = initialState.perspectiveTarget,
                    isMeshMode = isMesh,
                    meshTarget = initialState.meshTarget,
                    isPenMode = isPen && initialState.bezierDirectCanvasDragEnabled && !initialState.isBezierNodesLocked,
                    hitRadiusArtboardPx = hitRadiusArtboard,
                    inverseZoomScale = inverseZoomScale,
                    isRulerMode = isRuler,
                    isGradientMode = isGradient,
                    isBorderShadowSheetOpen = isBorderShadowSheetOpen,
                    showPathBlurGizmo = showPathBlurGizmo,
                    show3DCageGizmo = show3DCageGizmo,
                    threeDGrid = cfg.threeDGrid
                )

                val isPriorityOneGizmo = rawHitTarget is HitTestTarget.GradientHandle ||
                    rawHitTarget is HitTestTarget.PathBlurHandle ||
                    rawHitTarget is HitTestTarget.PathBlurFreehandDraw ||
                    rawHitTarget is HitTestTarget.ThreeDCageGizmoHandle ||
                    rawHitTarget is HitTestTarget.PerspectiveCorner ||
                    rawHitTarget is HitTestTarget.PerspectiveEdgeMidpoint ||
                    rawHitTarget is HitTestTarget.MeshIntersection ||
                    rawHitTarget is HitTestTarget.MeshPanHandle ||
                    rawHitTarget is HitTestTarget.BezierNodeHandle ||
                    rawHitTarget is HitTestTarget.ResizeHandle ||
                    rawHitTarget is HitTestTarget.RotationKnob ||
                    rawHitTarget is HitTestTarget.RulerGuide

                val isMoodboardTool = initialState.activeTool == StudioTool.MOODBOARD
                val moodboardHit: Pair<Int, String?>? = if (!isPriorityOneGizmo && isMoodboardTool) {
                    MoodboardManager.hitTestMoodboardPin(
                        artboardPt = downArtboardPt,
                        activeArtboard = artboard,
                        moodboards = initialState.moodboards
                    )
                } else null

                hitTarget = if (!isPriorityOneGizmo && isMoodboardTool && moodboardHit != null) {
                    HitTestTarget.None
                } else {
                    rawHitTarget
                }

                startResizeTransform = if (hitTarget is HitTestTarget.ResizeHandle && activeLayer != null) {
                    activeLayer.transform.copy()
                } else null
                startCanvasTouch = MatrixMath.toVec2(downArtboardPt)

                val initialRotationOffsetDeg: Float = if (hitTarget is HitTestTarget.RotationKnob && activeLayer != null) {
                    val t = activeLayer.transform
                    val cx = t.posX + t.width / 2f
                    val cy = t.posY + t.height / 2f
                    val touchDeg = Math.toDegrees(atan2((downArtboardPt.y - cy).toDouble(), (downArtboardPt.x - cx).toDouble())).toFloat()
                    t.rotation - touchDeg
                } else 0f

                val targetInitialLayer = if (hitTarget is HitTestTarget.LayerBody) {
                    artboard.layers.firstOrNull { it.id == hitTarget.layerId } ?: activeLayer
                } else activeLayer
                var unsnappedLayerPos = Offset(
                    targetInitialLayer?.transform?.posX ?: 0f,
                    targetInitialLayer?.transform?.posY ?: 0f
                )

                val swipePts = mutableListOf<Vec2>()
                val pathBlurDrawPts = mutableListOf<Pair<Float, Float>>()
                var activePathBlurHandleIndex: Int = (hitTarget as? HitTestTarget.PathBlurHandle)?.handleIndex ?: 0
                var maxPointersSeen = 1
                var hasMovedPastSlop = false
                var isTransforming = false
                val touchSlopPx = viewConfiguration.touchSlop
                // Reusable single-element list to eliminate per-move allocations
                val activeLayerIdScratch = ArrayList<String>(1)

                when {
                    initialState.isEyedropperActive -> {
                        down.consume()
                        onIntent(WorkspaceIntent.SampleEyedropperAt(MatrixMath.toVec2(downArtboardPt)))
                    }
                    // Priority 1: Active Tool Overlay Gizmos ALWAYS intercept first
                    hitTarget is HitTestTarget.GradientHandle -> {
                        down.consume()
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        if (hitTarget.borderShadowItemId != null && activeLayer != null) {
                            val bs = activeLayer.borderShadows.firstOrNull { it.id == hitTarget.borderShadowItemId }
                            if (bs != null) {
                                val updatedBs = when (hitTarget.borderShadowChannel) {
                                    "STROKE" -> bs.copy(strokeSelectedStopIndex = hitTarget.stopIndex)
                                    "SHADOW" -> bs.copy(shadowSelectedStopIndex = hitTarget.stopIndex)
                                    "INNER" -> bs.copy(innerSelectedStopIndex = hitTarget.stopIndex)
                                    else -> bs
                                }
                                onIntent(WorkspaceIntent.UpdateBorderShadowFx(updatedBs))
                            }
                        } else {
                            onIntent(WorkspaceIntent.UpdateFillStyle(selectedStopIdx = hitTarget.stopIndex))
                        }
                    }
                    hitTarget is HitTestTarget.BezierNodeHandle -> {
                        down.consume()
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        onIntent(WorkspaceIntent.SelectBezierNodeIndex(hitTarget.nodeIndex))
                    }
                    hitTarget is HitTestTarget.RulerGuide -> {
                        down.consume()
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        onIntent(WorkspaceIntent.SetActiveDraggedRuler(hitTarget.rulerId))
                    }
                    hitTarget is HitTestTarget.PathBlurHandle -> {
                        down.consume()
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        if (activeLayer != null) {
                            val fx = activeLayer.fxStack.firstOrNull { it.id == hitTarget.fxId }
                            if (fx != null) {
                                val existingPts = com.zenith.studio.effects.packs.BlurAndLightEffectsPack.extractPathBlurPointsNorm(fx).toMutableList()
                                if (hitTarget.isMidpointInsert && existingPts.size < 16) {
                                    val t = activeLayer.transform
                                    val center = Offset(t.posX + t.width / 2f, t.posY + t.height / 2f)
                                    val unrotatedDown = MatrixMath.rotatePointAround(downArtboardPt, center, -t.rotation)
                                    val normX = ((unrotatedDown.x - t.posX) / t.width.coerceAtLeast(1f)).coerceIn(-5f, 6f)
                                    val normY = ((unrotatedDown.y - t.posY) / t.height.coerceAtLeast(1f)).coerceIn(-5f, 6f)
                                    val insertIdx = (hitTarget.insertAfterIndex + 1).coerceIn(1, existingPts.size)
                                    existingPts.add(insertIdx, normX to normY)
                                    activePathBlurHandleIndex = insertIdx
                                    onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "point_count", existingPts.size.toFloat()))
                                    onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "selected_pt", insertIdx.toFloat()))
                                    existingPts.forEachIndexed { idx, (px, py) ->
                                        onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${idx}_x", px * 100f))
                                        onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${idx}_y", py * 100f))
                                    }
                                } else {
                                    activePathBlurHandleIndex = hitTarget.handleIndex.coerceIn(0, (existingPts.size - 1).coerceAtLeast(0))
                                    onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "point_count", existingPts.size.toFloat()))
                                    onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "selected_pt", activePathBlurHandleIndex.toFloat()))
                                    existingPts.forEachIndexed { idx, (px, py) ->
                                        onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${idx}_x", px * 100f))
                                        onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${idx}_y", py * 100f))
                                    }
                                }
                            }
                        }
                    }
                    hitTarget is HitTestTarget.PathBlurFreehandDraw -> {
                        down.consume()
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        if (activeLayer != null) {
                            val t = activeLayer.transform
                            val center = Offset(t.posX + t.width / 2f, t.posY + t.height / 2f)
                            val unrotatedDown = MatrixMath.rotatePointAround(downArtboardPt, center, -t.rotation)
                            val pctX = (((unrotatedDown.x - t.posX) / t.width.coerceAtLeast(1f)) * 100f).coerceIn(-500f, 600f)
                            val pctY = (((unrotatedDown.y - t.posY) / t.height.coerceAtLeast(1f)) * 100f).coerceIn(-500f, 600f)
                            pathBlurDrawPts.add(pctX to pctY)
                        }
                    }
                    hitTarget is HitTestTarget.ThreeDCageGizmoHandle ||
                        hitTarget is HitTestTarget.PerspectiveCorner ||
                        hitTarget is HitTestTarget.PerspectiveEdgeMidpoint ||
                        hitTarget is HitTestTarget.MeshIntersection ||
                        hitTarget is HitTestTarget.MeshPanHandle ||
                        hitTarget is HitTestTarget.ResizeHandle ||
                        hitTarget is HitTestTarget.RotationKnob -> {
                        down.consume()
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                    }
                    initialState.activeTool == StudioTool.SHAPE_BUILDER &&
                        initialState.shapeBuilderWorkflowMode == com.zenith.studio.presentation.workspace.ShapeBuilderWorkflowMode.REGION_BUILDER -> {
                        down.consume()
                        val firstPt = MatrixMath.toVec2(downArtboardPt)
                        swipePts.add(firstPt)
                        onIntent(WorkspaceIntent.UpdateShapeBuilderSwipe(swipePts.toList(), commitSwipe = false))
                    }
                    initialState.activeTool == StudioTool.BRUSH -> {
                        down.consume()
                        onIntent(WorkspaceIntent.AppendBrushPoint(MatrixMath.toVec2(downArtboardPt), isNewStroke = true, isEraser = false))
                    }
                    initialState.activeTool == StudioTool.ERASER -> {
                        down.consume()
                        onIntent(WorkspaceIntent.AppendBrushPoint(MatrixMath.toVec2(downArtboardPt), isNewStroke = true, isEraser = true))
                    }
                    isMoodboardTool && moodboardHit != null -> {
                        down.consume()
                        onIntent(WorkspaceIntent.SelectMoodboardPin(moodboardHit.first, moodboardHit.second))
                    }
                    hitTarget is HitTestTarget.LayerBody && initialState.activeTool != StudioTool.HAND -> {
                        if (hitTarget.layerId != initialState.document.selectedLayerId) {
                            onIntent(WorkspaceIntent.SelectLayer(hitTarget.layerId))
                        }
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                    }
                    else -> Unit
                }

                do {
                    val event = awaitPointerEvent()
                    if (event.changes.size >= 2) {
                        maxPointersSeen = maxOf(maxPointersSeen, event.changes.size)
                        isTransforming = true
                    }
                    val pressedChanges = event.changes.filter { it.pressed }
                    if (pressedChanges.isEmpty()) break

                    if (pressedChanges.size >= 2) {
                        maxPointersSeen = maxOf(maxPointersSeen, pressedChanges.size)
                        isTransforming = true
                        val curState = getState()
                        val zoomChange = event.calculateZoom()
                        val rotationChange = event.calculateRotation()
                        val panChange = event.calculatePan()
                        val vp = transientGesture.effectiveViewport(curState.viewport)
                        if (!vp.isLocked) {
                            com.zenith.studio.engine.SettleRefineScheduler.beginGesture(
                                activeLayerIds = emptyList(),
                                gesture = com.zenith.studio.engine.InteractionGesture.PINCH,
                                markDirtyProxy = false
                            )
                            transientGesture.updateViewport(
                                zoom = (vp.zoom * zoomChange).coerceIn(0.05f, 20f),
                                panX = vp.panX + panChange.x,
                                panY = vp.panY + panChange.y,
                                rotation = vp.rotation + rotationChange,
                                isLocked = false
                            )
                            didMutateViewportTransiently = true
                        }
                        pressedChanges.forEach { it.consume() }
                        continue
                    }

                    val change = pressedChanges.first()
                    if ((change.position - down.position).getDistance() > touchSlopPx) {
                        hasMovedPastSlop = true
                    }
                    val deltaScreen = change.positionChange()
                    if (deltaScreen == Offset.Zero) continue

                    val curState = getState()
                    val curAb = curState.document.activeArtboard
                    val curLayer = curState.document.activeLayer
                    val effectiveVp = transientGesture.effectiveViewport(curState.viewport)
                    val curArtPt = MatrixMath.screenToArtboard(
                        screenPt = change.position,
                        canvasCenter = getCanvasCenter(),
                        artboardWidth = curAb.widthPx,
                        artboardHeight = curAb.heightPx,
                        baseScale = getBaseScale(),
                        viewport = effectiveVp
                    )
                    val prevArtPt = MatrixMath.screenToArtboard(
                        screenPt = change.previousPosition,
                        canvasCenter = getCanvasCenter(),
                        artboardWidth = curAb.widthPx,
                        artboardHeight = curAb.heightPx,
                        baseScale = getBaseScale(),
                        viewport = effectiveVp
                    )
                    val deltaArt = curArtPt - prevArtPt

                    if (curState.activeTool == StudioTool.HAND) {
                        change.consume()
                        if (!effectiveVp.isLocked) {
                            transientGesture.updateViewport(
                                zoom = effectiveVp.zoom,
                                panX = effectiveVp.panX + deltaScreen.x,
                                panY = effectiveVp.panY + deltaScreen.y,
                                rotation = effectiveVp.rotation,
                                isLocked = false
                            )
                            didMutateViewportTransiently = true
                        }
                        continue
                    }

                    if (curState.activeTool == StudioTool.SHAPE_BUILDER &&
                        curState.shapeBuilderWorkflowMode == com.zenith.studio.presentation.workspace.ShapeBuilderWorkflowMode.REGION_BUILDER
                    ) {
                        change.consume()
                        swipePts.add(MatrixMath.toVec2(curArtPt))
                        onIntent(WorkspaceIntent.UpdateShapeBuilderSwipe(swipePts.toList(), commitSwipe = false))
                        continue
                    }

                    if (curState.activeTool == StudioTool.BRUSH || curState.activeTool == StudioTool.ERASER) {
                        change.consume()
                        onIntent(
                            WorkspaceIntent.AppendBrushPoint(
                                pt = MatrixMath.toVec2(curArtPt),
                                isNewStroke = false,
                                isEraser = curState.activeTool == StudioTool.ERASER
                            )
                        )
                        continue
                    }

                    if (isMoodboardTool && moodboardHit != null && moodboardHit.second != null) {
                        val mb = curState.moodboards.getOrNull(moodboardHit.first)
                        if (mb != null && mb.layoutMode == com.zenith.studio.domain.moodboard.MoodboardLayoutMode.FREEFORM) {
                            change.consume()
                            onIntent(
                                WorkspaceIntent.DragMoodboardPin(
                                    moodboardIndex = moodboardHit.first,
                                    pinId = moodboardHit.second!!,
                                    dx = deltaArt.x,
                                    dy = deltaArt.y
                                )
                            )
                            continue
                        }
                    }

                    when (hitTarget) {
                        is HitTestTarget.GradientHandle -> {
                            change.consume()
                            if (curLayer != null) {
                                val t = curLayer.transform
                                val center = Offset(t.posX + t.width / 2f, t.posY + t.height / 2f)
                                val unrotatedPt = MatrixMath.rotatePointAround(curArtPt, center, -t.rotation)
                                val normX = ((unrotatedPt.x - t.posX) / t.width.coerceAtLeast(1f)).coerceIn(-10.0f, 10.0f)
                                val normY = ((unrotatedPt.y - t.posY) / t.height.coerceAtLeast(1f)).coerceIn(-10.0f, 10.0f)
                                if (hitTarget.borderShadowItemId != null) {
                                    val bs = curLayer.borderShadows.firstOrNull { it.id == hitTarget.borderShadowItemId }
                                    if (bs != null) {
                                        val updatedBs = when (hitTarget.borderShadowChannel) {
                                            "STROKE" -> when {
                                                hitTarget.isStart -> bs.copy(
                                                    strokeSelectedStopIndex = hitTarget.stopIndex,
                                                    strokeGradientStartX = normX,
                                                    strokeGradientStartY = normY
                                                )
                                                hitTarget.isEnd -> bs.copy(
                                                    strokeSelectedStopIndex = hitTarget.stopIndex,
                                                    strokeGradientEndX = normX,
                                                    strokeGradientEndY = normY
                                                )
                                                else -> {
                                                    val vx = bs.strokeGradientEndX - bs.strokeGradientStartX
                                                    val vy = bs.strokeGradientEndY - bs.strokeGradientStartY
                                                    val lenSq = (vx * vx + vy * vy).coerceAtLeast(0.0001f)
                                                    val projT = (((normX - bs.strokeGradientStartX) * vx + (normY - bs.strokeGradientStartY) * vy) / lenSq).coerceIn(0.05f, 0.95f)
                                                    val nextStops = bs.resolvedStrokeStops().mapIndexed { i, st ->
                                                        if (i == hitTarget.stopIndex) st.copy(position = projT) else st
                                                    }
                                                    bs.copy(strokeSelectedStopIndex = hitTarget.stopIndex, strokeStops = nextStops)
                                                }
                                            }
                                            "SHADOW" -> when {
                                                hitTarget.isStart -> bs.copy(
                                                    shadowSelectedStopIndex = hitTarget.stopIndex,
                                                    shadowGradientStartX = normX,
                                                    shadowGradientStartY = normY
                                                )
                                                hitTarget.isEnd -> bs.copy(
                                                    shadowSelectedStopIndex = hitTarget.stopIndex,
                                                    shadowGradientEndX = normX,
                                                    shadowGradientEndY = normY
                                                )
                                                else -> {
                                                    val vx = bs.shadowGradientEndX - bs.shadowGradientStartX
                                                    val vy = bs.shadowGradientEndY - bs.shadowGradientStartY
                                                    val lenSq = (vx * vx + vy * vy).coerceAtLeast(0.0001f)
                                                    val projT = (((normX - bs.shadowGradientStartX) * vx + (normY - bs.shadowGradientStartY) * vy) / lenSq).coerceIn(0.05f, 0.95f)
                                                    val nextStops = bs.resolvedShadowStops().mapIndexed { i, st ->
                                                        if (i == hitTarget.stopIndex) st.copy(position = projT) else st
                                                    }
                                                    bs.copy(shadowSelectedStopIndex = hitTarget.stopIndex, shadowStops = nextStops)
                                                }
                                            }
                                            "INNER" -> when {
                                                hitTarget.isStart -> bs.copy(
                                                    innerSelectedStopIndex = hitTarget.stopIndex,
                                                    innerGradientStartX = normX,
                                                    innerGradientStartY = normY
                                                )
                                                hitTarget.isEnd -> bs.copy(
                                                    innerSelectedStopIndex = hitTarget.stopIndex,
                                                    innerGradientEndX = normX,
                                                    innerGradientEndY = normY
                                                )
                                                else -> {
                                                    val vx = bs.innerGradientEndX - bs.innerGradientStartX
                                                    val vy = bs.innerGradientEndY - bs.innerGradientStartY
                                                    val lenSq = (vx * vx + vy * vy).coerceAtLeast(0.0001f)
                                                    val projT = (((normX - bs.innerGradientStartX) * vx + (normY - bs.innerGradientStartY) * vy) / lenSq).coerceIn(0.05f, 0.95f)
                                                    val nextStops = bs.resolvedInnerStops().mapIndexed { i, st ->
                                                        if (i == hitTarget.stopIndex) st.copy(position = projT) else st
                                                    }
                                                    bs.copy(innerSelectedStopIndex = hitTarget.stopIndex, innerStops = nextStops)
                                                }
                                            }
                                            else -> bs
                                        }
                                        onIntent(WorkspaceIntent.UpdateBorderShadowFx(updatedBs))
                                    }
                                } else {
                                    when {
                                        hitTarget.isStart -> {
                                            onIntent(
                                                WorkspaceIntent.UpdateFillStyle(
                                                    selectedStopIdx = hitTarget.stopIndex,
                                                    gradientStartX = normX,
                                                    gradientStartY = normY
                                                )
                                            )
                                        }
                                        hitTarget.isEnd -> {
                                            onIntent(
                                                WorkspaceIntent.UpdateFillStyle(
                                                    selectedStopIdx = hitTarget.stopIndex,
                                                    gradientEndX = normX,
                                                    gradientEndY = normY
                                                )
                                            )
                                        }
                                        else -> {
                                            val sx = curLayer.fill.gradientStartX
                                            val sy = curLayer.fill.gradientStartY
                                            val ex = curLayer.fill.gradientEndX
                                            val ey = curLayer.fill.gradientEndY
                                            val vx = ex - sx
                                            val vy = ey - sy
                                            val lenSq = (vx * vx + vy * vy).coerceAtLeast(0.0001f)
                                            val projT = (((normX - sx) * vx + (normY - sy) * vy) / lenSq).coerceIn(0.05f, 0.95f)
                                            onIntent(
                                                WorkspaceIntent.UpdateFillStyle(
                                                    selectedStopIdx = hitTarget.stopIndex,
                                                    stopPosition = projT
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        is HitTestTarget.PathBlurHandle -> {
                            change.consume()
                            if (curLayer != null) {
                                val t = curLayer.transform
                                val center = Offset(t.posX + t.width / 2f, t.posY + t.height / 2f)
                                val unrotatedPt = MatrixMath.rotatePointAround(curArtPt, center, -t.rotation)
                                // Allow handles to move freely far outside the shape (-500% .. +600%)
                                val pctX = (((unrotatedPt.x - t.posX) / t.width.coerceAtLeast(1f)) * 100f).coerceIn(-500f, 600f)
                                val pctY = (((unrotatedPt.y - t.posY) / t.height.coerceAtLeast(1f)) * 100f).coerceIn(-500f, 600f)
                                val fx = curLayer.fxStack.firstOrNull { it.id == hitTarget.fxId }
                                val ptCount = fx?.getIntParam("point_count", 3)?.coerceIn(2, 16) ?: 3
                                val idx = activePathBlurHandleIndex.coerceIn(0, ptCount - 1)
                                onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "pt_${idx}_x", pctX))
                                onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "pt_${idx}_y", pctY))
                                // Keep legacy 3-point keys synchronized forStart, Middle, End
                                when (idx) {
                                    0 -> {
                                        onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "start_x", pctX))
                                        onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "start_y", pctY))
                                    }
                                    ptCount - 1 -> {
                                        onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "end_x", pctX))
                                        onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "end_y", pctY))
                                    }
                                    1 -> if (ptCount == 3) {
                                        onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "ctrl_x", pctX))
                                        onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "ctrl_y", pctY))
                                    }
                                }
                            }
                        }
                        is HitTestTarget.PathBlurFreehandDraw -> {
                            change.consume()
                            if (curLayer != null) {
                                val t = curLayer.transform
                                val center = Offset(t.posX + t.width / 2f, t.posY + t.height / 2f)
                                val unrotatedPt = MatrixMath.rotatePointAround(curArtPt, center, -t.rotation)
                                val pctX = (((unrotatedPt.x - t.posX) / t.width.coerceAtLeast(1f)) * 100f).coerceIn(-500f, 600f)
                                val pctY = (((unrotatedPt.y - t.posY) / t.height.coerceAtLeast(1f)) * 100f).coerceIn(-500f, 600f)
                                val last = pathBlurDrawPts.lastOrNull()
                                if (last == null || kotlin.math.hypot(pctX - last.first, pctY - last.second) >= 1.5f) {
                                    pathBlurDrawPts.add(pctX to pctY)
                                }
                                if (pathBlurDrawPts.size >= 2) {
                                    val resampled = resampleFreehandPathBlurStroke(pathBlurDrawPts, targetCount = 6)
                                    onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "point_count", resampled.size.toFloat()))
                                    resampled.forEachIndexed { idx, (rx, ry) ->
                                        onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "pt_${idx}_x", rx))
                                        onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "pt_${idx}_y", ry))
                                    }
                                    onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "start_x", resampled.first().first))
                                    onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "start_y", resampled.first().second))
                                    val mid = resampled[resampled.size / 2]
                                    onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "ctrl_x", mid.first))
                                    onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "ctrl_y", mid.second))
                                    onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "end_x", resampled.last().first))
                                    onIntent(WorkspaceIntent.UpdateFxParameter(hitTarget.fxId, "end_y", resampled.last().second))
                                }
                            }
                        }
                        is HitTestTarget.PerspectiveCorner -> {
                            change.consume()
                            val bounds = PerspectiveMath.getTargetBounds(curAb, curLayer, hitTarget.target)
                            val defaultCorner = when (hitTarget.cornerIndex) {
                                0 -> Offset(bounds.left, bounds.top)
                                1 -> Offset(bounds.right, bounds.top)
                                2 -> Offset(bounds.right, bounds.bottom)
                                else -> Offset(bounds.left, bounds.bottom)
                            }
                            val normX = (curArtPt.x - defaultCorner.x) / bounds.width.coerceAtLeast(1f)
                            val normY = (curArtPt.y - defaultCorner.y) / bounds.height.coerceAtLeast(1f)
                            onIntent(
                                WorkspaceIntent.DragPerspectiveCorner(
                                    cornerIndex = hitTarget.cornerIndex,
                                    target = hitTarget.target,
                                    normOffset = Vec2(normX, normY)
                                )
                            )
                        }
                        is HitTestTarget.PerspectiveEdgeMidpoint -> {
                            change.consume()
                            val bounds = PerspectiveMath.getTargetBounds(curAb, curLayer, hitTarget.target)
                            val normDx = deltaArt.x / bounds.width.coerceAtLeast(1f)
                            val normDy = deltaArt.y / bounds.height.coerceAtLeast(1f)
                            onIntent(
                                WorkspaceIntent.DragPerspectiveEdgeMidpoint(
                                    edgeIndex = hitTarget.edgeIndex,
                                    target = hitTarget.target,
                                    normDelta = Vec2(normDx, normDy)
                                )
                            )
                        }
                        is HitTestTarget.MeshIntersection -> {
                            change.consume()
                            val bounds = PerspectiveMath.getTargetBounds(curAb, curLayer, hitTarget.target)
                            val mesh = if (hitTarget.target == com.zenith.studio.data.models.WarpTarget.CANVAS || curLayer == null) {
                                curAb.mesh
                            } else curLayer.transform.mesh
                            val baseX = bounds.left + (hitTarget.col.toFloat() / mesh.cols.coerceAtLeast(1)) * bounds.width
                            val baseY = bounds.top + (hitTarget.row.toFloat() / mesh.rows.coerceAtLeast(1)) * bounds.height
                            val normX = (curArtPt.x - baseX) / bounds.width.coerceAtLeast(1f)
                            val normY = (curArtPt.y - baseY) / bounds.height.coerceAtLeast(1f)
                            onIntent(
                                WorkspaceIntent.DragMeshNode(
                                    col = hitTarget.col,
                                    row = hitTarget.row,
                                    target = hitTarget.target,
                                    normOffset = Vec2(normX, normY)
                                )
                            )
                        }
                        is HitTestTarget.MeshPanHandle -> {
                            change.consume()
                            val bounds = PerspectiveMath.getTargetBounds(curAb, curLayer, hitTarget.target)
                            val normDx = deltaArt.x / bounds.width.coerceAtLeast(1f)
                            val normDy = deltaArt.y / bounds.height.coerceAtLeast(1f)
                            onIntent(
                                WorkspaceIntent.PanMeshUniformly(
                                    target = hitTarget.target,
                                    normDelta = Vec2(normDx, normDy)
                                )
                            )
                        }
                        is HitTestTarget.BezierNodeHandle -> {
                            change.consume()
                            onIntent(
                                WorkspaceIntent.DragBezierNodeOrHandle(
                                    nodeIndex = hitTarget.nodeIndex,
                                    isControlOut = hitTarget.isControlOut,
                                    isControlIn = hitTarget.isControlIn,
                                    artboardPt = MatrixMath.toVec2(curArtPt)
                                )
                            )
                        }
                        is HitTestTarget.ResizeHandle -> {
                            change.consume()
                            val canUseTransientResize = startResizeTransform != null &&
                                curLayer != null &&
                                curLayer.kind != com.zenith.studio.data.models.LayerKind.GROUP &&
                                curState.multiSelectedLayerIds.size <= 1
                            if (canUseTransientResize) {
                                val st = startResizeTransform!!
                                val target = curLayer!!
                                val minSize = 24f
                                val startW = st.width.coerceAtLeast(minSize)
                                val startH = st.height.coerceAtLeast(minSize)
                                val aspect = (startW / startH).coerceAtLeast(0.05f)
                                val startLeft = st.posX
                                val startTop = st.posY
                                val startRight = startLeft + startW
                                val startBottom = startTop + startH
                                val localDelta = MatrixMath.rotatePointAround(
                                    Offset(curArtPt.x - startCanvasTouch.x, curArtPt.y - startCanvasTouch.y),
                                    Offset.Zero,
                                    -st.rotation
                                )
                                var left = startLeft
                                var top = startTop
                                var right = startRight
                                var bottom = startBottom
                                val hIdx = hitTarget.handleIndex
                                val isCorner = (hIdx == 0 || hIdx == 2 || hIdx == 4 || hIdx == 6)
                                val lockAspect = st.lockAspectRatio || (target.kind == com.zenith.studio.data.models.LayerKind.IMAGE && isCorner)
                                if (isCorner && lockAspect) {
                                    val diagSq = (startW * startW + startH * startH).coerceAtLeast(1f)
                                    val minScale = maxOf(minSize / startW, minSize / startH)
                                    val maxScale = minOf(10000f / startW, 10000f / startH).coerceAtLeast(minScale)
                                    when (hIdx) {
                                        0 -> {
                                            val rawW = (startW - localDelta.x).coerceAtLeast(minSize)
                                            val rawH = (startH - localDelta.y).coerceAtLeast(minSize)
                                            val sc = ((rawW * startW + rawH * startH) / diagSq).coerceIn(minScale, maxScale)
                                            val sw = (startW * sc).coerceAtLeast(minSize)
                                            val sh = (sw / aspect).coerceAtLeast(minSize)
                                            left = startRight - sw; top = startBottom - sh
                                        }
                                        2 -> {
                                            val rawW = (startW + localDelta.x).coerceAtLeast(minSize)
                                            val rawH = (startH - localDelta.y).coerceAtLeast(minSize)
                                            val sc = ((rawW * startW + rawH * startH) / diagSq).coerceIn(minScale, maxScale)
                                            val sw = (startW * sc).coerceAtLeast(minSize)
                                            val sh = (sw / aspect).coerceAtLeast(minSize)
                                            right = startLeft + sw; top = startBottom - sh
                                        }
                                        4 -> {
                                            val rawW = (startW + localDelta.x).coerceAtLeast(minSize)
                                            val rawH = (startH + localDelta.y).coerceAtLeast(minSize)
                                            val sc = ((rawW * startW + rawH * startH) / diagSq).coerceIn(minScale, maxScale)
                                            val sw = (startW * sc).coerceAtLeast(minSize)
                                            val sh = (sw / aspect).coerceAtLeast(minSize)
                                            right = startLeft + sw; bottom = startTop + sh
                                        }
                                        6 -> {
                                            val rawW = (startW - localDelta.x).coerceAtLeast(minSize)
                                            val rawH = (startH + localDelta.y).coerceAtLeast(minSize)
                                            val sc = ((rawW * startW + rawH * startH) / diagSq).coerceIn(minScale, maxScale)
                                            val sw = (startW * sc).coerceAtLeast(minSize)
                                            val sh = (sw / aspect).coerceAtLeast(minSize)
                                            left = startRight - sw; bottom = startTop + sh
                                        }
                                    }
                                } else {
                                    when (hIdx) {
                                        0 -> { left = (startLeft + localDelta.x).coerceAtMost(startRight - minSize); top = (startTop + localDelta.y).coerceAtMost(startBottom - minSize) }
                                        1 -> { top = (startTop + localDelta.y).coerceAtMost(startBottom - minSize) }
                                        2 -> { right = (startRight + localDelta.x).coerceAtLeast(startLeft + minSize); top = (startTop + localDelta.y).coerceAtMost(startBottom - minSize) }
                                        3 -> { right = (startRight + localDelta.x).coerceAtLeast(startLeft + minSize) }
                                        4 -> { right = (startRight + localDelta.x).coerceAtLeast(startLeft + minSize); bottom = (startBottom + localDelta.y).coerceAtLeast(startTop + minSize) }
                                        5 -> { bottom = (startBottom + localDelta.y).coerceAtLeast(startTop + minSize) }
                                        6 -> { left = (startLeft + localDelta.x).coerceAtMost(startRight - minSize); bottom = (startBottom + localDelta.y).coerceAtLeast(startTop + minSize) }
                                        7 -> { left = (startLeft + localDelta.x).coerceAtMost(startRight - minSize) }
                                    }
                                }
                                val newW = (right - left).coerceIn(minSize, 10000f)
                                val newH = (bottom - top).coerceIn(minSize, 10000f)
                                val startCx = startLeft + startW * 0.5f
                                val startCy = startTop + startH * 0.5f
                                val newLocalCx = left + newW * 0.5f
                                val newLocalCy = top + newH * 0.5f
                                val worldCenterShift = MatrixMath.rotatePointAround(
                                    Offset(newLocalCx - startCx, newLocalCy - startCy),
                                    Offset.Zero,
                                    st.rotation
                                )
                                val newPosX = (startCx + worldCenterShift.x) - newW * 0.5f
                                val newPosY = (startCy + worldCenterShift.y) - newH * 0.5f

                                pendingResizeHandleIndex = hIdx
                                pendingResizeEndTouchX = curArtPt.x
                                pendingResizeEndTouchY = curArtPt.y
                                hasPendingTransientResize = true

                                activeLayerIdScratch.clear()
                                activeLayerIdScratch.add(target.id)
                                com.zenith.studio.engine.SettleRefineScheduler.beginGesture(
                                    activeLayerIds = activeLayerIdScratch,
                                    gesture = com.zenith.studio.engine.InteractionGesture.DRAG,
                                    markDirtyProxy = false
                                )
                                transientGesture.updateInspectorTransform(
                                    layerId = target.id,
                                    deltaX = newPosX - st.posX,
                                    deltaY = newPosY - st.posY,
                                    width = newW,
                                    height = newH
                                )
                            } else {
                                if (!curState.isScaling) {
                                    needsViewModelInteractingReset = true
                                    onIntent(WorkspaceIntent.SetInteracting(interacting = true, isDragging = true, isScaling = true))
                                }
                                val resizeSnap = startResizeTransform
                                if (resizeSnap != null) {
                                    onIntent(
                                        WorkspaceIntent.ResizeActiveLayerFromSnapshot(
                                            handleIndex = hitTarget.handleIndex,
                                            startTransform = resizeSnap,
                                            startTouch = startCanvasTouch,
                                            currentTouch = MatrixMath.toVec2(curArtPt)
                                        )
                                    )
                                } else {
                                    onIntent(WorkspaceIntent.ResizeActiveLayerHandle(hitTarget.handleIndex, curArtPt.x, curArtPt.y))
                                }
                            }
                        }
                        is HitTestTarget.RotationKnob -> {
                            change.consume()
                            if (curLayer != null) {
                                val t = curLayer.transform
                                val cx = t.posX + t.width / 2f
                                val cy = t.posY + t.height / 2f
                                val angleRad = atan2((curArtPt.y - cy).toDouble(), (curArtPt.x - cx).toDouble())
                                val rawDeg = Math.toDegrees(angleRad).toFloat() + initialRotationOffsetDeg
                                val snapStep = curState.studioPrefs.rotationSnapIncrement.stepDegrees
                                val deg = if (snapStep > 0f) {
                                    kotlin.math.round(rawDeg / snapStep) * snapStep
                                } else {
                                    rawDeg
                                }
                                pendingLayerRotationDeg = deg
                                activeLayerIdScratch.clear()
                                activeLayerIdScratch.add(curLayer.id)
                                com.zenith.studio.engine.SettleRefineScheduler.beginGesture(
                                    activeLayerIds = activeLayerIdScratch,
                                    gesture = com.zenith.studio.engine.InteractionGesture.DRAG,
                                    markDirtyProxy = false
                                )
                                transientGesture.updateLayerRotation(curLayer.id, deg)
                            }
                        }
                        is HitTestTarget.ThreeDCageGizmoHandle -> {
                            change.consume()
                            onIntent(
                                WorkspaceIntent.Update3DGridState { curGrid ->
                                    com.zenith.studio.domain.geometry.PerspectiveCageEngine.applyCageHandleDrag(
                                        state = curGrid,
                                        handleIndex = hitTarget.handleIndex,
                                        currentArtboardPt = curArtPt,
                                        deltaArtboard = deltaArt,
                                        abW = curAb.widthPx.toFloat().coerceAtLeast(1f),
                                        abH = curAb.heightPx.toFloat().coerceAtLeast(1f)
                                    )
                                }
                            )
                        }
                        is HitTestTarget.RulerGuide -> {
                            change.consume()
                            val r = curAb.rulers.firstOrNull { it.id == hitTarget.rulerId }
                            if (r != null && !r.isLocked) {
                                val updated = when (r.type) {
                                    com.zenith.studio.data.models.RulerType.HORIZONTAL ->
                                        r.copy(positionY = curArtPt.y.coerceIn(0f, curAb.heightPx.toFloat()))
                                    com.zenith.studio.data.models.RulerType.VERTICAL ->
                                        r.copy(positionX = curArtPt.x.coerceIn(0f, curAb.widthPx.toFloat()))
                                    else ->
                                        r.copy(
                                            positionX = curArtPt.x.coerceIn(0f, curAb.widthPx.toFloat()),
                                            positionY = curArtPt.y.coerceIn(0f, curAb.heightPx.toFloat())
                                        )
                                }
                                onIntent(WorkspaceIntent.UpdateStudioRuler(updated))
                            }
                        }
                        is HitTestTarget.LayerBody -> {
                            change.consume()
                            unsnappedLayerPos += deltaArt
                            val movingLayer = curAb.layers.firstOrNull { it.id == hitTarget.layerId } ?: curLayer
                            if (movingLayer != null && movingLayer.kind != com.zenith.studio.data.models.LayerKind.GROUP) {
                                val curTotalScale = (getBaseScale() * effectiveVp.zoom).coerceAtLeast(0.05f)
                                val curInverseZoom = 1f / curTotalScale
                                val snapResult = com.zenithstudio.guidelines.RulerGuidelineManager.snapLayerBoundsToGuidelinesAndGrid(
                                    rawPosX = unsnappedLayerPos.x,
                                    rawPosY = unsnappedLayerPos.y,
                                    layerWidth = movingLayer.transform.width,
                                    layerHeight = movingLayer.transform.height,
                                    artboardWidth = curAb.widthPx,
                                    artboardHeight = curAb.heightPx,
                                    config = curState.document.config,
                                    rulers = curAb.rulers,
                                    movingLayerId = movingLayer.id,
                                    otherLayers = curAb.layers,
                                    inverseZoomScale = curInverseZoom
                                )
                                val effDx = snapResult.snappedPosition.x - movingLayer.transform.posX
                                val effDy = snapResult.snappedPosition.y - movingLayer.transform.posY
                                pendingLayerDragId = movingLayer.id
                                pendingLayerDragDx = effDx
                                pendingLayerDragDy = effDy
                                activeLayerIdScratch.clear()
                                activeLayerIdScratch.add(movingLayer.id)
                                com.zenith.studio.engine.SettleRefineScheduler.beginGesture(
                                    activeLayerIds = activeLayerIdScratch,
                                    gesture = com.zenith.studio.engine.InteractionGesture.DRAG,
                                    markDirtyProxy = false
                                )
                                transientGesture.updateLayerDrag(
                                    layerId = movingLayer.id,
                                    deltaX = effDx,
                                    deltaY = effDy,
                                    snapGuides = snapResult.activeSnapGuides
                                )
                            } else if (movingLayer != null) {
                                // Groups propagate deltas to child layers via WorkspaceReducer
                                onIntent(WorkspaceIntent.DragActiveLayerBy(deltaArt.x, deltaArt.y))
                            }
                        }
                        HitTestTarget.None -> {
                            change.consume()
                            if (!effectiveVp.isLocked) {
                                transientGesture.updateViewport(
                                    zoom = effectiveVp.zoom,
                                    panX = effectiveVp.panX + deltaScreen.x,
                                    panY = effectiveVp.panY + deltaScreen.y,
                                    rotation = effectiveVp.rotation,
                                    isLocked = false
                                )
                                didMutateViewportTransiently = true
                            }
                        }
                    }
                } while (true)

                if (swipePts.isNotEmpty()) {
                    onIntent(WorkspaceIntent.UpdateShapeBuilderSwipe(swipePts.toList(), commitSwipe = true))
                }
                if (initialState.activeTool == StudioTool.BRUSH || initialState.activeTool == StudioTool.ERASER) {
                    onIntent(WorkspaceIntent.CommitBrushStroke)
                }

                // Strictly evaluate single-finger clean taps at gesture end (ACTION_UP):
                // Never deselect or append pen nodes during two-finger pinch/pan/rotate or drag gestures.
                if (maxPointersSeen == 1 && !hasMovedPastSlop && !isTransforming && hitTarget == HitTestTarget.None) {
                    val endState = getState()
                    if (isPen) {
                        if (!endState.isBezierNodesLocked) {
                            onIntent(WorkspaceIntent.CanvasTapInPenMode(MatrixMath.toVec2(downArtboardPt)))
                        }
                    } else if (
                        !initialState.isSelectiveMaskWindowOpen &&
                        initialState.activeTool != StudioTool.HAND &&
                        !initialState.isEyedropperActive &&
                        initialState.activeTool != StudioTool.BRUSH &&
                        initialState.activeTool != StudioTool.ERASER &&
                        initialState.activeTool != StudioTool.SHAPE_BUILDER
                    ) {
                        onIntent(WorkspaceIntent.DeselectActiveLayer)
                    }
                }
            } finally {
                // Commit accumulated transient gesture transforms to the main state store ONCE on pointerup
                if (didMutateViewportTransiently) {
                    val finalVp = transientGesture.viewport
                    onIntent(
                        WorkspaceIntent.UpdateViewport(
                            zoom = finalVp.zoom,
                            panX = finalVp.panX,
                            panY = finalVp.panY,
                            rotation = finalVp.rotation
                        )
                    )
                }
                if (pendingLayerDragId != null && (pendingLayerDragDx != 0f || pendingLayerDragDy != 0f)) {
                    onIntent(WorkspaceIntent.DragActiveLayerBy(pendingLayerDragDx, pendingLayerDragDy))
                }
                val finalResizeTransform = startResizeTransform
                if (hasPendingTransientResize && finalResizeTransform != null && pendingResizeHandleIndex >= 0) {
                    onIntent(
                        WorkspaceIntent.ResizeActiveLayerFromSnapshot(
                            handleIndex = pendingResizeHandleIndex,
                            startTransform = finalResizeTransform,
                            startTouch = startCanvasTouch,
                            currentTouch = Vec2(pendingResizeEndTouchX, pendingResizeEndTouchY)
                        )
                    )
                }
                val finalRot = pendingLayerRotationDeg
                if (finalRot != null) {
                    onIntent(WorkspaceIntent.RotateActiveLayerTo(finalRot))
                }
                transientGesture.clear()
                if (hitTarget is HitTestTarget.RulerGuide) {
                    onIntent(WorkspaceIntent.SetActiveDraggedRuler(null))
                }
                if (needsViewModelInteractingReset) {
                    onIntent(WorkspaceIntent.SetInteracting(false))
                }
                val settledLayerIds = listOfNotNull(
                    pendingLayerDragId,
                    if (finalRot != null || hasPendingTransientResize) initialState.document.selectedLayerId else null
                ).distinct()
                if (settledLayerIds.isNotEmpty() || didMutateViewportTransiently || needsViewModelInteractingReset || hasPendingTransientResize) {
                    com.zenith.studio.engine.SettleRefineScheduler.scheduleSettleRefine(
                        dirtyLayerIds = settledLayerIds
                    )
                }
            }
        }
    }

    private fun resampleFreehandPathBlurStroke(
        rawPts: List<Pair<Float, Float>>,
        targetCount: Int = 6
    ): List<Pair<Float, Float>> {
        if (rawPts.size <= 2) return rawPts
        val count = targetCount.coerceIn(3, 12)
        val cumLen = FloatArray(rawPts.size)
        var total = 0f
        for (i in 1 until rawPts.size) {
            val dx = rawPts[i].first - rawPts[i - 1].first
            val dy = rawPts[i].second - rawPts[i - 1].second
            total += kotlin.math.hypot(dx, dy)
            cumLen[i] = total
        }
        if (total < 1e-3f) {
            return listOf(rawPts.first(), rawPts[rawPts.size / 2], rawPts.last())
        }
        val out = ArrayList<Pair<Float, Float>>(count)
        for (k in 0 until count) {
            val targetDist = (k.toFloat() / (count - 1).toFloat()) * total
            var seg = 0
            while (seg < rawPts.size - 2 && cumLen[seg + 1] < targetDist) {
                seg++
            }
            val d0 = cumLen[seg]
            val d1 = cumLen[seg + 1]
            val t = if (d1 > d0) ((targetDist - d0) / (d1 - d0)).coerceIn(0f, 1f) else 0f
            val x = rawPts[seg].first + (rawPts[seg + 1].first - rawPts[seg].first) * t
            val y = rawPts[seg].second + (rawPts[seg + 1].second - rawPts[seg].second) * t
            out.add(x to y)
        }
        return out
    }
}
