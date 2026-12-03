package com.zenith.studio.presentation.workspace

import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.RasterBrushStroke
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.domain.rendering.FreehandBrushEngine
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import kotlin.math.hypot

object WorkspaceBrushAndBooleanDelegate {

    private fun resolveTargetEraserLayer(s: WorkspaceUiState): LayerModel? {
        val ab = s.document.activeArtboard
        val active = s.document.activeLayer
        if (active != null && active.visible && !active.locked && active.kind != LayerKind.ADJUSTMENT) {
            return active
        }
        return ab.layers.lastOrNull {
            it.visible && !it.locked && it.kind != LayerKind.ADJUSTMENT
        }
    }

    /**
     * Active Drawing Scratchpad Buffer:
     * During pointer move, points are stabilized via weighted moving average (lazy-mouse stabilizer)
     * and buffered into `activeScratchpadStroke` so the entire layer stack does not re-flatten per frame.
     */
    fun handleScratchpadBrushPoint(
        intent: WorkspaceIntent.AppendBrushPoint,
        s: WorkspaceUiState,
        stateFlow: MutableStateFlow<WorkspaceUiState>
    ) {
        val ab = s.document.activeArtboard
        val clampedPt = Vec2(
            intent.pt.x.coerceIn(0f, ab.widthPx.toFloat()),
            intent.pt.y.coerceIn(0f, ab.heightPx.toFloat())
        )
        val isEraserStroke = intent.isEraser || s.activeBrushPresetId == 40 || s.activeBrushPresetId == 43
        if (isEraserStroke) {
            val targetEraseLayer = resolveTargetEraserLayer(s) ?: return
            if (s.document.selectedLayerId != targetEraseLayer.id) {
                stateFlow.update { it.copy(document = it.document.copy(selectedLayerId = targetEraseLayer.id)) }
            }
        }

        val targetBrushLayer = s.document.activeLayer?.takeIf { it.kind == LayerKind.BRUSH }
            ?: ab.layers.lastOrNull { it.kind == LayerKind.BRUSH }

        val activePaintColor = targetBrushLayer?.fill?.solidColorArgb
            ?: s.document.activeLayer?.fill?.solidColorArgb
            ?: 0xFF0F172A

        val currentScratch = s.activeScratchpadStroke
        if (intent.isNewStroke || currentScratch == null) {
            LayerBitmapCacheManager.resetScratchpadBuffer()
            val strokeId = "strk_${UUID.randomUUID().toString().take(5)}"
            val newScratch = RasterBrushStroke(
                id = strokeId,
                brushPresetId = s.activeBrushPresetId,
                strokeWidth = s.activeBrushSize.coerceIn(1f, 1000f),
                hardness = s.activeBrushHardness,
                opacity = s.activeBrushOpacity.coerceIn(0.01f, 1f),
                flow = s.activeBrushFlow.coerceIn(0.01f, 1f),
                smoothness = s.activeBrushSmoothness,
                spacingRatio = s.activeBrushSpacing.coerceIn(0.05f, 0.50f),
                stabilizerLevel = s.activeBrushStabilizer.coerceIn(0, 10),
                colorArgb = activePaintColor,
                isEraser = isEraserStroke,
                points = listOf(clampedPt)
            )
            stateFlow.update { it.copy(activeScratchpadStroke = newScratch) }
        } else {
            val effectiveSmoothness = (s.activeBrushStabilizer / 10f).coerceIn(0f, 1f)
            val stabilizedPt = FreehandBrushEngine.stabilizeTouchPoint(
                rawPt = clampedPt,
                existingPoints = currentScratch.points,
                smoothness = effectiveSmoothness
            )
            val prevPt = currentScratch.points.lastOrNull()
            if (prevPt == null || hypot(stabilizedPt.x - prevPt.x, stabilizedPt.y - prevPt.y) >= 0.8f) {
                stateFlow.update {
                    it.copy(activeScratchpadStroke = currentScratch.copy(points = currentScratch.points + stabilizedPt))
                }
            }
        }
    }

    /**
     * Commits the buffered `activeScratchpadStroke` into the active Layer (`BRUSH`, `IMAGE`, `SHAPE`, `TEXT`, `BEZIER`, or `GROUP`)
     * on `ACTION_UP` / `pointerup`, simplifies the path via Ramer-Douglas-Peucker,
     * and clears the foreground scratchpad buffer.
     */
    fun commitScratchpadBrushStroke(
        s: WorkspaceUiState,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        val rawStroke = s.activeScratchpadStroke ?: return
        LayerBitmapCacheManager.resetScratchpadBuffer()
        stateFlow.update { it.copy(activeScratchpadStroke = null) }

        val simplifiedPoints = FreehandBrushEngine.simplifyPointsRDP(
            points = rawStroke.points,
            epsilon = if (s.isLowRamMode) 2.1f else 1.65f
        )
        val completedStroke = rawStroke.copy(points = simplifiedPoints)

        val ab = s.document.activeArtboard

        if (completedStroke.isEraser) {
            val targetEraseLayer = resolveTargetEraserLayer(s) ?: return
            LayerBitmapCacheManager.invalidateLayer(targetEraseLayer.id)
            com.zenith.studio.domain.rendering.RasterTileBrushEngine.invalidateLayer(targetEraseLayer.id)
            if (targetEraseLayer.kind == LayerKind.BRUSH) {
                val updatedStrokes = targetEraseLayer.rasterStrokes + completedStroke
                val nextDoc = WorkspaceReducer.updateActiveArtboard(s.document) { artboard ->
                    artboard.copy(
                        layers = artboard.layers.map { l ->
                            if (l.id == targetEraseLayer.id) l.copy(rasterStrokes = updatedStrokes) else l
                        }
                    )
                }.copy(selectedLayerId = targetEraseLayer.id)
                commitDoc(nextDoc, true)
            } else {
                // Non-destructive per-layer Alpha Mask Buffer in layer-local coordinates (IMAGE, SHAPE, TEXT, BEZIER, GROUP)
                val ox = targetEraseLayer.transform.posX
                val oy = targetEraseLayer.transform.posY
                val localStroke = completedStroke.copy(
                    points = completedStroke.points.map { pt -> Vec2(pt.x - ox, pt.y - oy) }
                )
                val updatedMaskStrokes = targetEraseLayer.eraserMaskStrokes + localStroke
                val nextDoc = WorkspaceReducer.updateActiveArtboard(s.document) { artboard ->
                    artboard.copy(
                        layers = artboard.layers.map { l ->
                            if (l.id == targetEraseLayer.id) l.copy(eraserMaskStrokes = updatedMaskStrokes) else l
                        }
                    )
                }.copy(selectedLayerId = targetEraseLayer.id)
                commitDoc(nextDoc, true)
            }
            return
        }

        val targetBrushLayer = s.document.activeLayer?.takeIf { it.kind == LayerKind.BRUSH }
            ?: ab.layers.lastOrNull { it.kind == LayerKind.BRUSH }

        if (targetBrushLayer == null) {
            val layerId = "raster_${UUID.randomUUID().toString().take(5)}"
            val newRasterLayer = LayerModel(
                id = layerId,
                name = "Raster Layer 1",
                kind = LayerKind.BRUSH,
                brushPresetId = s.activeBrushPresetId,
                brushStrokeWidth = s.activeBrushSize.coerceIn(1f, 1000f),
                brushHardness = s.activeBrushHardness,
                brushSmoothing = s.activeBrushSmoothing,
                opacity = 1f,
                rasterStrokes = listOf(completedStroke),
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = completedStroke.colorArgb),
                transform = TransformState(posX = 0f, posY = 0f, width = ab.widthPx.toFloat(), height = ab.heightPx.toFloat())
            )
            commitDoc(
                WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + newRasterLayer) }
                    .copy(selectedLayerId = layerId),
                true
            )
        } else {
            LayerBitmapCacheManager.invalidateLayer(targetBrushLayer.id)
            com.zenith.studio.domain.rendering.RasterTileBrushEngine.invalidateLayer(targetBrushLayer.id)
            val updatedStrokes = targetBrushLayer.rasterStrokes + completedStroke
            val nextDoc = WorkspaceReducer.updateActiveArtboard(s.document) { artboard ->
                artboard.copy(
                    layers = artboard.layers.map { l ->
                        if (l.id == targetBrushLayer.id) l.copy(rasterStrokes = updatedStrokes) else l
                    }
                )
            }.copy(selectedLayerId = targetBrushLayer.id)
            commitDoc(nextDoc, true)
        }
    }

    /**
     * Reconciles active tool, bottom sheet, and inspectorViewState whenever Undo/Redo restores a document
     * snapshot so a stale Pen Studio (`EDIT POINTS | 0 pts`) or Edit Group never lingers over regular shapes.
     */
    fun reconcileActiveToolAndSheetAfterDocumentRestore(
        state: WorkspaceUiState,
        restoredDoc: StudioDocument
    ): WorkspaceUiState {
        val restoredLayer = restoredDoc.activeLayer
        val panelSheet = (state.inspectorViewState as? InspectorViewState.Panel)?.sheet
        val stalePenStudio = (
            state.activeBottomSheet == BottomInspectorSheet.PEN_STUDIO ||
                panelSheet == BottomInspectorSheet.PEN_STUDIO ||
                state.activeTool == StudioTool.PEN
            ) && (restoredLayer == null || restoredLayer.kind != LayerKind.BEZIER)
        val staleEditGroup = (
            state.activeBottomSheet == BottomInspectorSheet.EDIT_GROUP ||
                panelSheet == BottomInspectorSheet.EDIT_GROUP
            ) && (restoredLayer == null || restoredLayer.kind != LayerKind.GROUP)

        val nextTool = if (stalePenStudio) StudioTool.SELECT else state.activeTool
        val nextSheet = when {
            stalePenStudio || staleEditGroup -> BottomInspectorSheet.NONE
            else -> state.activeBottomSheet
        }
        val nextInspector = when {
            stalePenStudio || staleEditGroup -> InspectorViewState.Collapsed
            else -> state.inspectorViewState
        }
        val hasLiveGroup = restoredDoc.activeArtboard.layers.any {
            it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled
        }
        val nextWorkflow = when {
            restoredLayer?.kind == LayerKind.GROUP && restoredLayer.liveCompoundGroup.enabled ->
                ShapeBuilderWorkflowMode.LIVE_KNOCKOUT_FILLET
            !hasLiveGroup && state.shapeBuilderWorkflowMode == ShapeBuilderWorkflowMode.LIVE_KNOCKOUT_FILLET ->
                ShapeBuilderWorkflowMode.REGION_BUILDER
            else -> state.shapeBuilderWorkflowMode
        }
        return state.copy(
            document = restoredDoc,
            activeTool = nextTool,
            activeBottomSheet = nextSheet,
            inspectorViewState = nextInspector,
            shapeBuilderWorkflowMode = nextWorkflow,
            shapeBuilderSwipePoints = emptyList(),
            shapeBuilderHoveredFaceIds = emptySet(),
            selectedBezierNodeIndex = if (restoredLayer?.kind == LayerKind.BEZIER && restoredLayer.bezierNodes.isNotEmpty()) {
                state.selectedBezierNodeIndex.coerceIn(0, restoredLayer.bezierNodes.lastIndex)
            } else {
                0
            }
        )
    }

    fun handlePlanarSwipeCommit(
        swipePoints: List<Vec2>,
        isSubtract: Boolean,
        s: WorkspaceUiState,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        val ab = s.document.activeArtboard
        val vectorLayers = ab.layers.filter {
            it.visible && it.parentGroupId == null && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER)
        }
        stateFlow.update { it.copy(shapeBuilderSwipePoints = emptyList(), shapeBuilderHoveredFaceIds = emptySet()) }
        if (vectorLayers.isEmpty() || swipePoints.isEmpty()) return

        val filletRadiusPx = if (s.shapeBuilderRoundCornersMode) s.shapeBuilderFilletRadiusPx else 0f
        val faces = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.computePlanarFaces(vectorLayers)
        val crossedFaceIds = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.hitTestFacesBySwipe(faces, swipePoints)

        if (isSubtract && crossedFaceIds.isNotEmpty()) {
            val (nextLayers, selectedId) = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.executePlanarSubtract(
                allLayers = ab.layers,
                crossedFaceIds = crossedFaceIds,
                allFaces = faces,
                filletRadiusPx = filletRadiusPx
            )
            commitDoc(
                WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = nextLayers) }
                    .copy(selectedLayerId = selectedId),
                true
            )
            stateFlow.update {
                it.copy(
                    activeTool = StudioTool.SHAPE_BUILDER,
                    activeBottomSheet = BottomInspectorSheet.SHAPE_BUILDER_SHEET,
                    inspectorViewState = InspectorViewState.Collapsed,
                    statusBannerMessage = if (crossedFaceIds.size == 1) "Subtracted region" else "Subtracted ${crossedFaceIds.size} regions"
                )
            }
            return
        }

        if (!isSubtract && crossedFaceIds.size >= 2) {
            val (nextLayers, mergedId) = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.executePlanarMerge(
                allLayers = ab.layers,
                crossedFaceIds = crossedFaceIds,
                allFaces = faces,
                filletRadiusPx = filletRadiusPx
            )
            commitDoc(
                WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = nextLayers) }
                    .copy(selectedLayerId = mergedId ?: s.document.selectedLayerId),
                true
            )
            stateFlow.update {
                it.copy(
                    activeTool = StudioTool.SHAPE_BUILDER,
                    activeBottomSheet = BottomInspectorSheet.SHAPE_BUILDER_SHEET,
                    inspectorViewState = InspectorViewState.Collapsed,
                    statusBannerMessage = if (filletRadiusPx > 0.5f) {
                        "Merged ${crossedFaceIds.size} regions (fillet ${filletRadiusPx.toInt()}px)"
                    } else {
                        "Merged ${crossedFaceIds.size} regions"
                    }
                )
            }
            return
        }

        // Single-face tap in Merge mode or swipe across 2+ layer bounds cleanly
        val hitLayers = vectorLayers.filter { layer ->
            swipePoints.any { pt ->
                pt.x in (layer.transform.posX - 24f)..(layer.transform.posX + layer.transform.width + 24f) &&
                    pt.y in (layer.transform.posY - 24f)..(layer.transform.posY + layer.transform.height + 24f)
            }
        }
        if (hitLayers.size >= 2 && !isSubtract) {
            mergeShapesIntoEditableBezier(hitLayers, false, s, stateFlow, commitDoc)
        } else if (swipePoints.size > 2) {
            stateFlow.update {
                it.copy(
                    statusBannerMessage = if (isSubtract) {
                        "Tap or swipe across a region to subtract"
                    } else {
                        "Swipe across 2+ regions to merge"
                    }
                )
            }
        }
    }

    fun mergeShapesIntoEditableBezier(
        targets: List<LayerModel>,
        isSubtract: Boolean,
        s: WorkspaceUiState,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        if (targets.size < 2) return
        val ab = s.document.activeArtboard
        val filletRadiusPx = if (s.shapeBuilderRoundCornersMode) s.shapeBuilderFilletRadiusPx else 0f
        val (nextLayers, resultId) = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.executeBulkBoolean(
            allLayers = ab.layers,
            targetIds = targets.map { it.id },
            isSubtract = isSubtract,
            filletRadiusPx = filletRadiusPx
        )
        if (resultId == null) {
            stateFlow.update {
                it.copy(
                    activeTool = StudioTool.SHAPE_BUILDER,
                    activeBottomSheet = BottomInspectorSheet.SHAPE_BUILDER_SHEET,
                    inspectorViewState = InspectorViewState.Collapsed,
                    statusBannerMessage = if (isSubtract) {
                        "Upper shapes completely cover base shape — move a shape to leave a remaining region"
                    } else {
                        "Unable to combine selected regions"
                    }
                )
            }
            return
        }
        commitDoc(
            WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = nextLayers) }
                .copy(selectedLayerId = resultId),
            true
        )
        stateFlow.update {
            it.copy(
                activeTool = StudioTool.SHAPE_BUILDER,
                activeBottomSheet = BottomInspectorSheet.SHAPE_BUILDER_SHEET,
                inspectorViewState = InspectorViewState.Collapsed,
                selectedBezierNodeIndex = 0,
                statusBannerMessage = if (isSubtract) {
                    "Subtracted upper shapes from base"
                } else {
                    "Merged ${targets.size} shapes"
                }
            )
        }
    }
}
