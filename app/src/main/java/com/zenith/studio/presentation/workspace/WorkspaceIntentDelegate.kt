package com.zenith.studio.presentation.workspace

import android.graphics.Bitmap
import android.graphics.RenderNode
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.RasterBrushStroke
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.StudioRuler
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.data.models.ViewportTransform
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.drawArtboardForExport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

object WorkspaceIntentDelegate {

    private val backgroundRasterizeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val activeRasterizeJobs = ConcurrentHashMap.newKeySet<Job>()
    private val completedAsyncRasterizeCount = AtomicInteger(0)

    /**
     * Suspends until all in-flight asynchronous layer rasterization / merge jobs complete.
     */
    suspend fun awaitPendingRasterizations() {
        val snapshot = activeRasterizeJobs.toList()
        for (job in snapshot) {
            if (job.isActive) {
                job.join()
            }
        }
    }

    fun getCompletedAsyncRasterizeCount(): Int = completedAsyncRasterizeCount.get()

    fun handleWorkspaceToolIntent(
        intent: WorkspaceIntent,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit,
        onExport: (WorkspaceIntent.ExportCurrentStudio) -> Unit,
        undoStack: ArrayDeque<StudioDocument>? = null,
        redoStack: ArrayDeque<StudioDocument>? = null
    ) {
        val s = stateFlow.value
        when (intent) {
            is WorkspaceIntent.SelectTool -> {
                if (intent.tool == StudioTool.REFERENCE) {
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.REFERENCE,
                            isReferencePanelOpen = !it.isReferencePanelOpen
                        )
                    }
                    return
                }
                if (intent.tool == StudioTool.NOTES) {
                    val nextOpen = !s.isNotesPanelOpen
                    val currentNotes = s.document.notes
                    val ensuredNotes = if (nextOpen && currentNotes.isEmpty()) {
                        listOf(
                            com.zenith.studio.data.models.StudioNoteItem(
                                id = "note_${UUID.randomUUID().toString().take(6)}",
                                title = "Note 1",
                                content = ""
                            )
                        )
                    } else {
                        currentNotes
                    }
                    if (ensuredNotes != currentNotes) {
                        commitDoc(s.document.copy(notes = ensuredNotes), false)
                    }
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.NOTES,
                            isNotesPanelOpen = nextOpen,
                            activeNoteIndex = it.activeNoteIndex.coerceIn(0, (ensuredNotes.size - 1).coerceAtLeast(0))
                        )
                    }
                    return
                }
                if (intent.tool == StudioTool.SHAPES) {
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.SHAPES,
                            activeBottomSheet = BottomInspectorSheet.NONE,
                            isShapesBrowserModalOpen = true
                        )
                    }
                    return
                }
                if (intent.tool == StudioTool.TEXT) {
                    val existingActive = s.document.activeLayer
                    if (existingActive != null && existingActive.kind == LayerKind.TEXT) {
                        stateFlow.update {
                            it.copy(
                                activeTool = StudioTool.TEXT,
                                activeBottomSheet = BottomInspectorSheet.EDIT_TEXT,
                                statusBannerMessage = "Editing '${existingActive.name}'"
                            )
                        }
                        return
                    }
                    val newLayer = createDefaultTextLayer(s.document.activeArtboard)
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + newLayer) }
                            .copy(selectedLayerId = newLayer.id),
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.TEXT,
                            activeBottomSheet = BottomInspectorSheet.EDIT_TEXT,
                            statusBannerMessage = "Added '${newLayer.name}' — edit text below"
                        )
                    }
                    return
                }
                if (intent.tool == StudioTool.MOODBOARD) {
                    val needsCreateDialog = s.moodboards.isEmpty()
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.MOODBOARD,
                            activeBottomSheet = BottomInspectorSheet.MOODBOARD_STUDIO,
                            isCreateMoodboardDialogOpen = needsCreateDialog
                        )
                    }
                    return
                }
                if (intent.tool == StudioTool.SHAPE_BUILDER) {
                    val isCurrentlyOpen = s.activeTool == StudioTool.SHAPE_BUILDER &&
                        (s.activeBottomSheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET || s.isShapeBuilderFloating)
                    if (isCurrentlyOpen) {
                        stateFlow.update {
                            it.copy(
                                activeTool = StudioTool.SELECT,
                                activeBottomSheet = BottomInspectorSheet.NONE,
                                inspectorViewState = InspectorViewState.Collapsed,
                                isShapeBuilderFloating = false,
                                shapeBuilderSwipePoints = emptyList(),
                                shapeBuilderHoveredFaceIds = emptySet()
                            )
                        }
                    } else {
                        val activeLayer = s.document.activeLayer
                        val activeArtboardLayers = s.document.activeArtboard.layers
                        val hasSelectedLiveGroup = (activeLayer?.kind == LayerKind.GROUP && activeLayer.liveCompoundGroup.enabled) ||
                            (activeLayer?.parentGroupId != null && activeArtboardLayers.any {
                                it.id == activeLayer.parentGroupId && it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled
                            })
                        stateFlow.update {
                            it.copy(
                                activeTool = StudioTool.SHAPE_BUILDER,
                                activeBottomSheet = BottomInspectorSheet.SHAPE_BUILDER_SHEET,
                                inspectorViewState = InspectorViewState.Collapsed,
                                isImportDialogOpen = false,
                                shapeBuilderWorkflowMode = if (hasSelectedLiveGroup) {
                                    ShapeBuilderWorkflowMode.LIVE_KNOCKOUT_FILLET
                                } else {
                                    it.shapeBuilderWorkflowMode
                                }
                            )
                        }
                    }
                    return
                }
                val autoSheet = when (intent.tool) {
                    StudioTool.SELECT, StudioTool.MOVE -> BottomInspectorSheet.NONE
                    StudioTool.IMPORT -> BottomInspectorSheet.NONE
                    StudioTool.BRUSH -> BottomInspectorSheet.BRUSH_STUDIO
                    StudioTool.ERASER -> BottomInspectorSheet.ERASER_STUDIO
                    StudioTool.TEXT -> BottomInspectorSheet.EDIT_TEXT
                    StudioTool.PEN -> BottomInspectorSheet.PEN_STUDIO
                    StudioTool.GRIDS -> BottomInspectorSheet.GRID_CONFIG
                    StudioTool.RULER -> BottomInspectorSheet.RULER_CONFIG
                    StudioTool.SHAPE_BUILDER -> BottomInspectorSheet.SHAPE_BUILDER_SHEET
                    StudioTool.THREE_D, StudioTool.VISUALS -> BottomInspectorSheet.VISUALS_ADJUST
                    StudioTool.PERSPECTIVE -> BottomInspectorSheet.PERSPECTIVE_FORM
                    StudioTool.MESH -> BottomInspectorSheet.MESH_FORM
                    StudioTool.MOODBOARD -> BottomInspectorSheet.MOODBOARD_STUDIO
                    StudioTool.SHORTCUTS -> BottomInspectorSheet.SHORTCUTS_HELP
                    else -> BottomInspectorSheet.NONE
                }
                val nextDoc = if (intent.tool == StudioTool.GRIDS && !s.document.config.gridEnabled) {
                    s.document.copy(config = s.document.config.copy(gridEnabled = true))
                } else {
                    s.document
                }
                val ab = nextDoc.activeArtboard
                val activeLayer = nextDoc.activeLayer
                val isExistingBezierWithNodes = activeLayer != null &&
                    activeLayer.kind == LayerKind.BEZIER &&
                    activeLayer.bezierNodes.isNotEmpty()
                val nextSubTarget = if (intent.tool == StudioTool.PEN && !isExistingBezierWithNodes) {
                    com.zenith.studio.data.models.BezierSubTarget.ADD_END
                } else {
                    s.activeBezierSubTarget
                }
                val nextCrosshair = if (intent.tool == StudioTool.PEN) {
                    s.bezierTouchpadCrosshairPt ?: if (isExistingBezierWithNodes && activeLayer != null) {
                        val lastPt = activeLayer.bezierNodes.last().point
                        Vec2(activeLayer.transform.posX + lastPt.x + 28f, activeLayer.transform.posY + lastPt.y)
                    } else {
                        Vec2(ab.widthPx * 0.5f, ab.heightPx * 0.5f)
                    }
                } else {
                    s.bezierTouchpadCrosshairPt
                }
                stateFlow.update {
                    it.copy(
                        document = nextDoc,
                        activeTool = intent.tool,
                        activeBottomSheet = autoSheet,
                        inspectorViewState = when {
                            autoSheet == BottomInspectorSheet.NONE -> InspectorViewState.Collapsed
                            autoSheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET -> InspectorViewState.Collapsed
                            else -> InspectorViewState.Panel(sheet = autoSheet)
                        },
                        isShapeBuilderFloating = if (intent.tool != StudioTool.SHAPE_BUILDER) false else it.isShapeBuilderFloating,
                        isImportDialogOpen = intent.tool == StudioTool.IMPORT,
                        isBezierNodesLocked = if (intent.tool == StudioTool.PEN) false else it.isBezierNodesLocked,
                        activeBezierSubTarget = nextSubTarget,
                        bezierTouchpadCrosshairPt = nextCrosshair
                    )
                }
            }
            is WorkspaceIntent.SelectBottomSheet -> {
                var resolvedNextSheet = intent.sheet
                var restoredBlendMode: com.zenith.studio.data.models.LayerBlendMode? = null
                stateFlow.update { cur ->
                    val currentlyDisplayedSheet = when (val iv = cur.inspectorViewState) {
                        is InspectorViewState.Panel -> iv.sheet
                        is InspectorViewState.Hub -> BottomInspectorSheet.NONE
                        is InspectorViewState.Collapsed -> cur.activeBottomSheet
                    }
                    val isCurrentlyVisible = intent.sheet != BottomInspectorSheet.NONE &&
                        cur.inspectorViewState !is InspectorViewState.Hub &&
                        currentlyDisplayedSheet == intent.sheet &&
                        !(intent.sheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET && cur.isShapeBuilderFloating)
                    val nextSheet = if (intent.sheet == BottomInspectorSheet.NONE || isCurrentlyVisible) {
                        BottomInspectorSheet.NONE
                    } else {
                        intent.sheet
                    }
                    resolvedNextSheet = nextSheet
                    val browsing = cur.blendPickerState as? com.zenith.studio.effects.blending.BlendPickerState.Browsing
                    if (currentlyDisplayedSheet == BottomInspectorSheet.BLEND_MODE &&
                        nextSheet != BottomInspectorSheet.BLEND_MODE &&
                        browsing != null
                    ) {
                        restoredBlendMode = browsing.committedMode
                    }
                    val nextTool = when {
                        nextSheet == BottomInspectorSheet.NONE && cur.activeTool == StudioTool.PEN -> StudioTool.MOVE
                        nextSheet == BottomInspectorSheet.NONE && cur.activeTool == StudioTool.SHAPE_BUILDER -> StudioTool.SELECT
                        nextSheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET -> StudioTool.SHAPE_BUILDER
                        else -> cur.activeTool
                    }
                    val closingShapeBuilder = nextSheet != BottomInspectorSheet.SHAPE_BUILDER_SHEET &&
                        (cur.activeBottomSheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET || cur.activeTool == StudioTool.SHAPE_BUILDER)
                    cur.copy(
                        activeBottomSheet = nextSheet,
                        inspectorViewState = when {
                            nextSheet == BottomInspectorSheet.NONE -> InspectorViewState.Collapsed
                            nextSheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET -> InspectorViewState.Collapsed
                            else -> InspectorViewState.Panel(sheet = nextSheet)
                        },
                        activeTool = nextTool,
                        isShapeBuilderFloating = if (closingShapeBuilder) false else cur.isShapeBuilderFloating,
                        shapeBuilderSwipePoints = if (closingShapeBuilder) emptyList() else cur.shapeBuilderSwipePoints,
                        shapeBuilderHoveredFaceIds = if (closingShapeBuilder) emptySet() else cur.shapeBuilderHoveredFaceIds,
                        blendPickerState = if (nextSheet != BottomInspectorSheet.BLEND_MODE) {
                            com.zenith.studio.effects.blending.BlendPickerState.Closed
                        } else cur.blendPickerState,
                        isBezierContoursPopoverOpen = if (nextSheet == BottomInspectorSheet.NONE) false else cur.isBezierContoursPopoverOpen
                    )
                }
                restoredBlendMode?.let { mode ->
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(stateFlow.value.document) { it.copy(blendMode = mode) },
                        false
                    )
                }
                if (resolvedNextSheet == BottomInspectorSheet.NONE) {
                    com.zenith.studio.domain.rendering.LayerBitmapCacheManager.trimToLowMemoryBudget()
                }
            }
            is WorkspaceIntent.SetToolDockSide -> stateFlow.update { it.copy(isToolDockOnRight = intent.onRight) }
            is WorkspaceIntent.ToggleToolDockSide -> stateFlow.update { it.copy(isToolDockOnRight = !it.isToolDockOnRight) }
            is WorkspaceIntent.ToggleToolDockCollapsed -> stateFlow.update { it.copy(isToolDockCollapsed = !it.isToolDockCollapsed) }
            is WorkspaceIntent.ToggleLayerDrawer -> stateFlow.update {
                val nextOpen = !it.isLayerDrawerOpen
                it.copy(
                    isLayerDrawerOpen = nextOpen,
                    layersSheetState = if (nextOpen) LayersSheetState.Open(LayersSheetAnchor.TOP) else LayersSheetState.Closed
                )
            }
            is WorkspaceIntent.SetImportDialogOpen -> {
                if (!intent.open) com.zenith.studio.data.repository.AssetImportEngine.trimMemoryOnModalClose(s.isLowRamMode)
                stateFlow.update { it.copy(isImportDialogOpen = intent.open) }
            }
            is WorkspaceIntent.SetWebHubDialogOpen -> {
                if (!intent.open) com.zenith.studio.data.repository.AssetImportEngine.trimMemoryOnModalClose(s.isLowRamMode)
                stateFlow.update { it.copy(isWebHubDialogOpen = intent.open) }
            }
            is WorkspaceIntent.OpenAssetDiscoveryModal -> {
                stateFlow.update {
                    it.copy(
                        activeAssetDiscoveryMode = intent.mode,
                        isWebHubDialogOpen = true,
                        isImportDialogOpen = false
                    )
                }
            }
            is WorkspaceIntent.SetRichTextModalOpen -> stateFlow.update { it.copy(isRichTextModalOpen = intent.open) }
            is WorkspaceIntent.SetExportDialogOpen -> {
                if (!intent.open && stateFlow.value.exportPipelineState.isActive) return
                if (!intent.open) com.zenith.studio.domain.rendering.LayerBitmapCacheManager.trimToLowMemoryBudget()
                stateFlow.update {
                    it.copy(
                        isExportDialogOpen = intent.open,
                        exportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.Idle,
                        exportTargetDocumentOverride = if (!intent.open) null else it.exportTargetDocumentOverride
                    )
                }
            }
            is WorkspaceIntent.SetArtboardPopoverOpen -> stateFlow.update { it.copy(isArtboardPopoverOpen = intent.open) }
            is WorkspaceIntent.SetArtboardManagerOpen -> stateFlow.update { it.copy(isArtboardManagerOpen = intent.open) }
            is WorkspaceIntent.SetPerformanceModalOpen -> stateFlow.update { it.copy(isPerformanceModalOpen = intent.open) }
            is WorkspaceIntent.SetEffectPresetModalOpen -> stateFlow.update { it.copy(isEffectPresetModalOpen = intent.open) }
            is WorkspaceIntent.SetFontEngineModalOpen -> stateFlow.update {
                it.copy(
                    isFontEngineModalOpen = intent.open,
                    initialWebFontSearchQuery = if (!intent.open) null else it.initialWebFontSearchQuery
                )
            }
            is WorkspaceIntent.OpenWebFontBrowserForMissingFont -> stateFlow.update {
                val targetFont = intent.fontName?.takeIf { f -> f.isNotBlank() }
                    ?: it.missingProjectFonts.firstOrNull()
                it.copy(
                    isFontEngineModalOpen = true,
                    initialWebFontSearchQuery = targetFont
                )
            }
            is WorkspaceIntent.SetTextPresetsModalOpen -> stateFlow.update { it.copy(isTextPresetsModalOpen = intent.open) }
            is WorkspaceIntent.SetFxBrowserModalOpen -> {
                if (!intent.open) com.zenith.studio.domain.rendering.LayerBitmapCacheManager.trimToLowMemoryBudget()
                stateFlow.update { it.copy(isFxBrowserModalOpen = intent.open) }
            }
            is WorkspaceIntent.SetShapesBrowserModalOpen -> stateFlow.update { it.copy(isShapesBrowserModalOpen = intent.open) }
            is WorkspaceIntent.OpenText3DStudio -> stateFlow.update {
                it.copy(
                    isText3DModalOpen = true,
                    editingText3DLayerId = intent.editingLayerId,
                    editingText3DInitialStateJson = intent.initialStateJson
                )
            }
            is WorkspaceIntent.CloseText3DStudio -> {
                com.zenith.studio.text3d.Text3DProceduralAssets.disposeCaches()
                com.zenith.studio.data.repository.AssetImportEngine.trimMemoryOnModalClose(s.isLowRamMode)
                stateFlow.update {
                    it.copy(
                        isText3DModalOpen = false,
                        editingText3DLayerId = null,
                        editingText3DInitialStateJson = null
                    )
                }
            }
            is WorkspaceIntent.OpenProcedural3DStudio -> stateFlow.update {
                it.copy(
                    isProcedural3DModalOpen = true,
                    editingProcedural3DLayerId = intent.editingLayerId,
                    editingProcedural3DInitialStateJson = intent.initialStateJson,
                    procedural3DInitialCodeMode = intent.openCodeDrawerInitially
                )
            }
            is WorkspaceIntent.CloseProcedural3DStudio -> {
                com.zenith.studio.data.repository.AssetImportEngine.trimMemoryOnModalClose(s.isLowRamMode)
                stateFlow.update {
                    it.copy(
                        isProcedural3DModalOpen = false,
                        editingProcedural3DLayerId = null,
                        editingProcedural3DInitialStateJson = null,
                        procedural3DInitialCodeMode = false
                    )
                }
            }
            is WorkspaceIntent.ToggleFavoriteFont -> stateFlow.update {
                val favs = it.favoriteFontIds.toMutableSet()
                if (!favs.add(intent.fontId)) favs.remove(intent.fontId)
                it.copy(favoriteFontIds = favs)
            }
            is WorkspaceIntent.DownloadCatalogFont -> {
                val downloaded = intent.fontItem.copy(isImported = true)
                stateFlow.update { state ->
                    val updatedList = (state.importedFonts.filterNot { it.id == downloaded.id } + downloaded)
                    state.copy(
                        importedFonts = updatedList,
                        statusBannerMessage = "Registered '${downloaded.name}' into Imported Fonts"
                    )
                }
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(s.document) { l ->
                        l.copy(fontFamily = downloaded.mappedStudioFamily, fontAssetId = downloaded.id, customFontPath = downloaded.customFilePath)
                    },
                    true
                )
            }
            is WorkspaceIntent.SelectTypographyFont -> {
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(s.document) { l ->
                        l.copy(fontFamily = intent.fontItem.mappedStudioFamily, fontAssetId = intent.fontItem.id, customFontPath = intent.fontItem.customFilePath)
                    },
                    true
                )
            }
            is WorkspaceIntent.AddCustomScanPath -> {
                val clean = intent.path.trim()
                if (clean.isNotEmpty()) {
                    val normalized = if (clean.startsWith("/")) clean else "/storage/emulated/0/$clean"
                    stateFlow.update {
                        it.copy(
                            customScanPaths = (it.customScanPaths + normalized).distinct(),
                            selectedScanPaths = it.selectedScanPaths + normalized,
                            statusBannerMessage = "Added folder: $clean"
                        )
                    }
                }
            }
            is WorkspaceIntent.ToggleScanPathSelection -> stateFlow.update {
                val next = it.selectedScanPaths.toMutableSet()
                if (!next.add(intent.path)) next.remove(intent.path)
                it.copy(selectedScanPaths = next)
            }
            is WorkspaceIntent.ShowStatusMessage -> stateFlow.update { it.copy(statusBannerMessage = intent.message) }
            is WorkspaceIntent.ToggleEyedropperMode -> stateFlow.update {
                it.copy(
                    isEyedropperActive = !it.isEyedropperActive,
                    statusBannerMessage = if (!it.isEyedropperActive) "Eyedropper active. Drag/touch on the canvas to sample colors." else null
                )
            }
            is WorkspaceIntent.SampleEyedropperAt -> {
                val hitLayer = s.document.activeArtboard.layers.asReversed().firstOrNull { l ->
                    l.visible && intent.artboardPt.x in l.transform.posX..(l.transform.posX + l.transform.width) &&
                        intent.artboardPt.y in l.transform.posY..(l.transform.posY + l.transform.height)
                }
                val sampled = hitLayer?.fill?.solidColorArgb ?: s.document.activeArtboard.backgroundColorArgb
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(s.document) { l ->
                        val f = l.fill
                        val nextStops = if (f.mode == FillMode.GRADIENT && f.stops.isNotEmpty()) {
                            f.stops.mapIndexed { idx, st ->
                                if (idx == f.selectedStopIndex) st.copy(colorArgb = sampled) else st
                            }
                        } else f.stops
                        l.copy(fill = f.copy(solidColorArgb = sampled, stops = nextStops))
                    },
                    true
                )
                stateFlow.update { it.copy(isEyedropperActive = false, statusBannerMessage = String.format("Sampled #%06X", (0xFFFFFF and sampled.toInt()))) }
            }
            is WorkspaceIntent.ClearStatusMessage -> stateFlow.update { it.copy(statusBannerMessage = null) }
            is WorkspaceIntent.UpdateViewport -> {
                if (!s.viewport.isLocked) {
                    stateFlow.update {
                        it.copy(viewport = it.viewport.copy(zoom = intent.zoom.coerceIn(0.05f, 20f), panX = intent.panX, panY = intent.panY, rotation = intent.rotation))
                    }
                }
            }
            is WorkspaceIntent.ResetViewport -> stateFlow.update { it.copy(viewport = ViewportTransform(isLocked = it.viewport.isLocked)) }
            is WorkspaceIntent.FocusSelectedLayer -> {
                val activeLayer = s.document.activeLayer
                val msg = if (activeLayer != null) "Focused on '${activeLayer.name}'" else "Centered active artboard"
                stateFlow.update {
                    it.copy(
                        focusCameraTrigger = it.focusCameraTrigger + 1,
                        statusBannerMessage = msg
                    )
                }
            }
            is WorkspaceIntent.ToggleViewportLock -> stateFlow.update { it.copy(viewport = it.viewport.copy(isLocked = !it.viewport.isLocked)) }
            is WorkspaceIntent.SetActiveDraggedRuler -> {
                if (s.activeDraggedRulerId != intent.rulerId) {
                    stateFlow.update { it.copy(activeDraggedRulerId = intent.rulerId) }
                }
            }
            is WorkspaceIntent.SetReferencePanelOpen -> stateFlow.update { it.copy(isReferencePanelOpen = intent.open) }
            is WorkspaceIntent.AddReferenceImages -> {
                if (intent.uris.isNotEmpty()) {
                    val merged = (s.referenceImageUris + intent.uris).distinct()
                    commitDoc(s.document.copy(referenceImageUris = merged), false)
                    stateFlow.update {
                        it.copy(
                            referenceImageUris = merged,
                            activeReferenceIndex = (merged.size - 1).coerceAtLeast(0),
                            isReferencePanelOpen = true,
                            statusBannerMessage = "Loaded ${intent.uris.size} reference image(s)"
                        )
                    }
                }
            }
            is WorkspaceIntent.CycleReferenceImage -> {
                val count = s.referenceImageUris.size
                if (count > 1) {
                    val nextIdx = (s.activeReferenceIndex + intent.delta).mod(count)
                    stateFlow.update { it.copy(activeReferenceIndex = nextIdx) }
                }
            }
            is WorkspaceIntent.RemoveCurrentReferenceImage -> {
                if (s.referenceImageUris.isNotEmpty()) {
                    val safeIdx = s.activeReferenceIndex.coerceIn(0, s.referenceImageUris.lastIndex)
                    val removedUri = s.referenceImageUris[safeIdx]
                    com.zenith.studio.data.repository.AssetImportEngine.evictLayerAsset(removedUri)
                    val remaining = s.referenceImageUris.filterIndexed { i, _ -> i != safeIdx }
                    commitDoc(s.document.copy(referenceImageUris = remaining), false)
                    stateFlow.update {
                        it.copy(
                            referenceImageUris = remaining,
                            activeReferenceIndex = safeIdx.coerceAtMost((remaining.size - 1).coerceAtLeast(0))
                        )
                    }
                }
            }
            is WorkspaceIntent.SetNotesPanelOpen -> {
                val ensuredNotes = if (intent.open && s.document.notes.isEmpty()) {
                    listOf(
                        com.zenith.studio.data.models.StudioNoteItem(
                            id = "note_${UUID.randomUUID().toString().take(6)}",
                            title = "Note 1",
                            content = ""
                        )
                    )
                } else {
                    s.document.notes
                }
                if (ensuredNotes != s.document.notes) {
                    commitDoc(s.document.copy(notes = ensuredNotes), false)
                }
                stateFlow.update {
                    it.copy(
                        isNotesPanelOpen = intent.open,
                        activeNoteIndex = it.activeNoteIndex.coerceIn(0, (ensuredNotes.size - 1).coerceAtLeast(0))
                    )
                }
            }
            is WorkspaceIntent.AddStudioNote -> {
                val currentNotes = s.document.notes
                val newIdx = currentNotes.size + 1
                val newNote = com.zenith.studio.data.models.StudioNoteItem(
                    id = "note_${UUID.randomUUID().toString().take(6)}",
                    title = "Note $newIdx",
                    content = ""
                )
                val nextNotes = currentNotes + newNote
                commitDoc(s.document.copy(notes = nextNotes), false)
                stateFlow.update {
                    it.copy(
                        isNotesPanelOpen = true,
                        activeNoteIndex = nextNotes.lastIndex,
                        statusBannerMessage = "Added Note $newIdx"
                    )
                }
            }
            is WorkspaceIntent.UpdateActiveStudioNote -> {
                val currentNotes = s.document.notes
                val nextNotes = if (currentNotes.isEmpty()) {
                    listOf(
                        com.zenith.studio.data.models.StudioNoteItem(
                            id = "note_${UUID.randomUUID().toString().take(6)}",
                            title = intent.title ?: "Note 1",
                            content = intent.content,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                } else {
                    val safeIdx = s.activeNoteIndex.coerceIn(0, currentNotes.lastIndex)
                    currentNotes.mapIndexed { idx, item ->
                        if (idx == safeIdx) {
                            item.copy(
                                title = intent.title ?: item.title,
                                content = intent.content,
                                updatedAt = System.currentTimeMillis()
                            )
                        } else item
                    }
                }
                commitDoc(s.document.copy(notes = nextNotes), false)
            }
            is WorkspaceIntent.CycleStudioNote -> {
                val count = s.document.notes.size
                if (count > 1) {
                    val nextIdx = (s.activeNoteIndex + intent.delta).mod(count)
                    stateFlow.update { it.copy(activeNoteIndex = nextIdx) }
                }
            }
            is WorkspaceIntent.DeleteCurrentStudioNote -> {
                val currentNotes = s.document.notes
                if (currentNotes.size <= 1) {
                    val cleared = listOf(
                        com.zenith.studio.data.models.StudioNoteItem(
                            id = currentNotes.firstOrNull()?.id ?: "note_${UUID.randomUUID().toString().take(6)}",
                            title = "Note 1",
                            content = "",
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    commitDoc(s.document.copy(notes = cleared), false)
                    stateFlow.update {
                        it.copy(
                            activeNoteIndex = 0,
                            statusBannerMessage = "Cleared Note 1"
                        )
                    }
                } else {
                    val safeIdx = s.activeNoteIndex.coerceIn(0, currentNotes.lastIndex)
                    val remaining = currentNotes.filterIndexed { i, _ -> i != safeIdx }
                    commitDoc(s.document.copy(notes = remaining), false)
                    stateFlow.update {
                        it.copy(
                            activeNoteIndex = safeIdx.coerceAtMost(remaining.lastIndex),
                            statusBannerMessage = "Deleted Note ${safeIdx + 1}"
                        )
                    }
                }
            }
            is WorkspaceIntent.SendNoteToTextLayer -> {
                val cleanText = intent.content.trim()
                if (cleanText.isNotEmpty()) {
                    val activeLayer = s.document.activeLayer
                    if (activeLayer != null && activeLayer.kind == LayerKind.TEXT) {
                        com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(activeLayer.id)
                        commitDoc(
                            WorkspaceReducer.updateActiveLayer(s.document) { l ->
                                l.copy(textContent = cleanText)
                            },
                            true
                        )
                        stateFlow.update {
                            it.copy(
                                activeBottomSheet = BottomInspectorSheet.EDIT_TEXT,
                                statusBannerMessage = "Applied note text to '${activeLayer.name}'"
                            )
                        }
                    } else {
                        val baseLayer = createDefaultTextLayer(s.document.activeArtboard).copy(
                            textContent = cleanText
                        )
                        commitDoc(
                            WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + baseLayer) }
                                .copy(selectedLayerId = baseLayer.id),
                            true
                        )
                        stateFlow.update {
                            it.copy(
                                activeTool = StudioTool.TEXT,
                                activeBottomSheet = BottomInspectorSheet.EDIT_TEXT,
                                statusBannerMessage = "Created '${baseLayer.name}' from Note"
                            )
                        }
                    }
                }
            }
            is WorkspaceIntent.ApplySampledReferenceColor -> {
                val sampled = intent.colorArgb
                if (s.document.activeLayer != null) {
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(s.document) { l ->
                            val f = l.fill
                            val nextStops = if (f.mode == FillMode.GRADIENT && f.stops.isNotEmpty()) {
                                f.stops.mapIndexed { idx, st ->
                                    if (idx == f.selectedStopIndex) st.copy(colorArgb = sampled) else st
                                }
                            } else f.stops
                            l.copy(fill = f.copy(solidColorArgb = sampled, stops = nextStops))
                        },
                        true
                    )
                }
                stateFlow.update {
                    it.copy(statusBannerMessage = String.format("Sampled #%06X from Reference", (0xFFFFFF and sampled.toInt())))
                }
            }
            is WorkspaceIntent.Undo -> {
                if (undoStack != null && redoStack != null && undoStack.isNotEmpty()) {
                    val prev = undoStack.removeLast()
                    redoStack.addLast(s.document)
                    stateFlow.update { cur ->
                        WorkspaceBrushAndBooleanDelegate.reconcileActiveToolAndSheetAfterDocumentRestore(cur, prev)
                            .copy(canUndo = undoStack.isNotEmpty(), canRedo = true)
                    }
                }
            }
            is WorkspaceIntent.Redo -> {
                if (undoStack != null && redoStack != null && redoStack.isNotEmpty()) {
                    val next = redoStack.removeLast()
                    undoStack.addLast(s.document)
                    stateFlow.update { cur ->
                        WorkspaceBrushAndBooleanDelegate.reconcileActiveToolAndSheetAfterDocumentRestore(cur, next)
                            .copy(canUndo = true, canRedo = redoStack.isNotEmpty())
                    }
                }
            }
            is WorkspaceIntent.SelectArtboard -> {
                val idx = intent.index.coerceIn(0, (s.document.artboards.size - 1).coerceAtLeast(0))
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.trimToLowMemoryBudget()
                com.zenith.studio.effects.memory.TexturePool.trimMemory()
                commitDoc(s.document.copy(activeArtboardIndex = idx, selectedLayerId = s.document.artboards[idx].layers.firstOrNull()?.id), true)
            }
            is WorkspaceIntent.AddArtboard -> {
                val cur = s.document.activeArtboard
                val margin = intent.spacingMarginPx.toFloat()
                val (newOx, newOy) = when (intent.direction) {
                    com.zenith.studio.data.models.ArtboardPlacementDirection.RIGHT -> cur.offsetX + cur.widthPx + margin to cur.offsetY
                    com.zenith.studio.data.models.ArtboardPlacementDirection.LEFT -> cur.offsetX - intent.widthPx - margin to cur.offsetY
                    com.zenith.studio.data.models.ArtboardPlacementDirection.BELOW -> cur.offsetX to cur.offsetY + cur.heightPx + margin
                    com.zenith.studio.data.models.ArtboardPlacementDirection.ABOVE -> cur.offsetX to cur.offsetY - intent.heightPx - margin
                }
                val newAb = ArtboardModel(
                    id = "artboard_${UUID.randomUUID().toString().take(5)}",
                    name = intent.name.ifBlank { "Artboard ${s.document.artboards.size + 1}" },
                    widthPx = intent.widthPx,
                    heightPx = intent.heightPx,
                    offsetX = newOx,
                    offsetY = newOy,
                    spacingMarginPx = intent.spacingMarginPx,
                    placementDirection = intent.direction,
                    layers = emptyList()
                )
                val nextList = s.document.artboards + newAb
                commitDoc(s.document.copy(artboards = nextList, activeArtboardIndex = nextList.lastIndex, selectedLayerId = null), true)
            }
            is WorkspaceIntent.DuplicateArtboard -> {
                val src = s.document.artboards.getOrNull(intent.index) ?: return
                val idRemap = src.layers.associate { l ->
                    l.id to "${l.id.substringBefore('_').ifBlank { "layer" }}_${UUID.randomUUID().toString().take(6)}"
                }
                val dupLayers = src.layers.map { l ->
                    val newId = idRemap[l.id] ?: "layer_${UUID.randomUUID().toString().take(6)}"
                    l.deepCloneForClipboard(newId = newId).copy(
                        parentGroupId = l.parentGroupId?.let { oldGrp -> idRemap[oldGrp] ?: oldGrp }
                    )
                }
                val dupAb = src.copy(
                    id = "artboard_${UUID.randomUUID().toString().take(6)}",
                    name = "${src.name} Copy",
                    offsetX = src.offsetX + src.widthPx + src.spacingMarginPx,
                    layers = dupLayers
                )
                val nextList = s.document.artboards + dupAb
                commitDoc(s.document.copy(artboards = nextList, activeArtboardIndex = nextList.lastIndex, selectedLayerId = dupLayers.firstOrNull()?.id), true)
            }
            is WorkspaceIntent.RenameArtboard -> {
                val clean = intent.newName.trim()
                if (clean.isNotEmpty() && intent.index in s.document.artboards.indices) {
                    val nextList = s.document.artboards.mapIndexed { idx, ab ->
                        if (idx == intent.index) ab.copy(name = clean) else ab
                    }
                    commitDoc(s.document.copy(artboards = nextList), true)
                }
            }
            is WorkspaceIntent.DeleteArtboard -> {
                if (s.document.artboards.size > 1 && intent.index in s.document.artboards.indices) {
                    val removedAb = s.document.artboards[intent.index]
                    removedAb.layers.forEach { layer ->
                        com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(layer.id)
                        layer.imageUri?.let { com.zenith.studio.data.repository.AssetImportEngine.evictLayerAsset(it) }
                    }
                    com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.invalidateArtboardCache(removedAb.id)
                    val nextList = s.document.artboards.toMutableList().apply { removeAt(intent.index) }
                    commitDoc(s.document.copy(artboards = nextList, activeArtboardIndex = 0, selectedLayerId = nextList.first().layers.firstOrNull()?.id), true)
                }
            }
            is WorkspaceIntent.AddStudioRuler -> {
                val ab = s.document.activeArtboard
                val ruler = when (intent.type) {
                    com.zenith.studio.data.models.RulerType.HORIZONTAL ->
                        com.zenithstudio.guidelines.RulerGuidelineManager.createHorizontalGuide(ab.widthPx, ab.heightPx, ab.rulers.size)
                    com.zenith.studio.data.models.RulerType.VERTICAL ->
                        com.zenithstudio.guidelines.RulerGuidelineManager.createVerticalGuide(ab.widthPx, ab.heightPx, ab.rulers.size)
                    else -> StudioRuler(
                        id = "ruler_${UUID.randomUUID().toString().take(5)}", type = intent.type,
                        positionX = ab.widthPx / 2f, positionY = ab.heightPx / 2f,
                        vp1X = ab.widthPx * 0.25f, vp1Y = ab.heightPx * 0.35f, vp2X = ab.widthPx * 0.75f, vp2Y = ab.heightPx * 0.35f,
                        vp3X = ab.widthPx * 0.5f, vp3Y = ab.heightPx * 0.85f, horizonY = ab.heightPx * 0.35f
                    )
                }
                commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(rulers = it.rulers + ruler) }, false)
            }
            is WorkspaceIntent.UpdateStudioRuler -> commitDoc(
                WorkspaceReducer.updateActiveArtboard(s.document) { ab -> ab.copy(rulers = ab.rulers.map { if (it.id == intent.ruler.id) intent.ruler else it }) }, false
            )
            is WorkspaceIntent.RemoveStudioRuler -> commitDoc(
                WorkspaceReducer.updateActiveArtboard(s.document) { ab -> ab.copy(rulers = ab.rulers.filterNot { it.id == intent.rulerId }) }, false
            )
            is WorkspaceIntent.ClearAllStudioRulers -> commitDoc(
                WorkspaceReducer.updateActiveArtboard(s.document) { ab -> ab.copy(rulers = emptyList()) }, false
            )
            is WorkspaceIntent.SelectLayer -> {
                val nextId = intent.layerId?.takeIf { it.isNotBlank() }
                val selectedLayer = if (nextId != null) {
                    s.document.activeArtboard.layers.firstOrNull { it.id == nextId }
                } else null
                stateFlow.update { cur ->
                    val curSheet = cur.activeBottomSheet
                    val syncedSheet = when {
                        nextId == null -> BottomInspectorSheet.NONE
                        selectedLayer?.kind == LayerKind.GROUP && (
                            curSheet == BottomInspectorSheet.EDIT_TEXT ||
                                curSheet == BottomInspectorSheet.SHAPES_PICKER ||
                                curSheet == BottomInspectorSheet.PEN_STUDIO ||
                                curSheet == BottomInspectorSheet.NONE
                            ) -> BottomInspectorSheet.EDIT_GROUP
                        selectedLayer?.kind == LayerKind.TEXT && (
                            curSheet == BottomInspectorSheet.SHAPES_PICKER ||
                                curSheet == BottomInspectorSheet.PEN_STUDIO ||
                                curSheet == BottomInspectorSheet.BRUSH_STUDIO ||
                                curSheet == BottomInspectorSheet.EDIT_GROUP ||
                                cur.activeTool == StudioTool.TEXT
                            ) -> BottomInspectorSheet.EDIT_TEXT
                        selectedLayer?.kind == LayerKind.SHAPE && (
                            curSheet == BottomInspectorSheet.EDIT_TEXT ||
                                curSheet == BottomInspectorSheet.PEN_STUDIO ||
                                curSheet == BottomInspectorSheet.EDIT_GROUP
                            ) -> BottomInspectorSheet.SHAPES_PICKER
                        selectedLayer?.kind == LayerKind.BEZIER && (
                            curSheet == BottomInspectorSheet.EDIT_TEXT ||
                                curSheet == BottomInspectorSheet.SHAPES_PICKER ||
                                curSheet == BottomInspectorSheet.EDIT_GROUP
                            ) -> BottomInspectorSheet.PEN_STUDIO
                        selectedLayer?.kind == LayerKind.BRUSH && curSheet == BottomInspectorSheet.EDIT_TEXT ->
                            BottomInspectorSheet.BRUSH_STUDIO
                        else -> curSheet
                    }
                    val parentGroup = selectedLayer?.parentGroupId?.let { pgId ->
                        cur.document.activeArtboard.layers.firstOrNull { it.id == pgId }
                    }
                    val isLiveCompoundSelection = (selectedLayer?.kind == LayerKind.GROUP && selectedLayer.liveCompoundGroup.enabled) ||
                        (parentGroup?.kind == LayerKind.GROUP && parentGroup.liveCompoundGroup.enabled)
                    cur.copy(
                        document = cur.document.copy(selectedLayerId = nextId),
                        activeBottomSheet = if (isLiveCompoundSelection && curSheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET) {
                            BottomInspectorSheet.SHAPE_BUILDER_SHEET
                        } else {
                            syncedSheet
                        },
                        shapeBuilderWorkflowMode = if (isLiveCompoundSelection) {
                            ShapeBuilderWorkflowMode.LIVE_KNOCKOUT_FILLET
                        } else {
                            cur.shapeBuilderWorkflowMode
                        },
                        inspectorViewState = when {
                            nextId == null -> InspectorViewState.Collapsed
                            syncedSheet != BottomInspectorSheet.NONE -> {
                                val existingPanel = cur.inspectorViewState as? InspectorViewState.Panel
                                if (existingPanel != null && existingPanel.sheet == syncedSheet) {
                                    existingPanel
                                } else {
                                    InspectorViewState.Panel(sheet = syncedSheet)
                                }
                            }
                            cur.inspectorViewState is InspectorViewState.Hub -> cur.inspectorViewState
                            else -> InspectorViewState.Collapsed
                        },
                        sliderChangeCounter = cur.sliderChangeCounter + 1
                    )
                }
            }
            is WorkspaceIntent.DeselectActiveLayer -> {
                stateFlow.update {
                    it.copy(
                        document = it.document.copy(selectedLayerId = null),
                        activeBottomSheet = BottomInspectorSheet.NONE,
                        inspectorViewState = InspectorViewState.Collapsed
                    )
                }
            }
            is WorkspaceIntent.AddTextLayer -> {
                val newLayer = createDefaultTextLayer(s.document.activeArtboard)
                commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + newLayer) }.copy(selectedLayerId = newLayer.id), true)
                stateFlow.update {
                    it.copy(
                        activeTool = StudioTool.TEXT,
                        activeBottomSheet = BottomInspectorSheet.EDIT_TEXT,
                        inspectorViewState = InspectorViewState.Panel(sheet = BottomInspectorSheet.EDIT_TEXT),
                        statusBannerMessage = "Added '${newLayer.name}' — edit text below"
                    )
                }
            }
            is WorkspaceIntent.AddEmptyRasterLayer -> {
                val ab = s.document.activeArtboard
                val rasterCount = ab.layers.count { it.kind == LayerKind.BRUSH } + 1
                val id = "raster_${UUID.randomUUID().toString().take(5)}"
                val newLayer = LayerModel(
                    id = id,
                    name = "Raster Layer $rasterCount",
                    kind = LayerKind.BRUSH,
                    brushPresetId = s.activeBrushPresetId,
                    brushStrokeWidth = s.activeBrushSize,
                    brushHardness = s.activeBrushHardness,
                    brushSmoothing = s.activeBrushSmoothing,
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF0F172A),
                    transform = TransformState(posX = 0f, posY = 0f, width = ab.widthPx.toFloat(), height = ab.heightPx.toFloat())
                )
                commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + newLayer) }.copy(selectedLayerId = id), true)
                stateFlow.update { it.copy(activeTool = StudioTool.BRUSH, statusBannerMessage = "Created Empty Raster Layer") }
            }
            is WorkspaceIntent.AddShapeLayer -> {
                val ab = s.document.activeArtboard
                val shapeCount = ab.layers.count { it.kind == LayerKind.SHAPE }
                val offset = (shapeCount * 42f) % 180f
                val id = "shape_${UUID.randomUUID().toString().take(5)}"
                val defaultParams = com.zenith.studio.data.models.ProceduralShapeSchemas.defaultParamsFor(intent.kind)
                val newLayer = LayerModel(
                    id = id,
                    name = intent.kind.label,
                    kind = LayerKind.SHAPE,
                    shapeKind = intent.kind,
                    shapeId = intent.kind.canonicalShapeId,
                    shapeParams = defaultParams,
                    cornerRadius = defaultParams["cornerRadius"] ?: 16f,
                    polygonEdges = (defaultParams["sides"] ?: defaultParams["points"] ?: defaultParams["teeth"] ?: 6f).toInt(),
                    starInnerRadiusRatio = ((defaultParams["innerRadius"] ?: 50f) / 100f).coerceIn(0.1f, 0.9f),
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF7E57C2),
                    transform = TransformState(
                        posX = (ab.widthPx - 320f) / 2f + offset - 30f,
                        posY = (ab.heightPx - 320f) / 2f + offset - 30f,
                        width = 320f,
                        height = 320f
                    )
                )
                commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + newLayer) }.copy(selectedLayerId = id), true)
                val stayingInShapeBuilder = s.activeTool == StudioTool.SHAPE_BUILDER
                stateFlow.update {
                    it.copy(
                        activeTool = if (stayingInShapeBuilder) StudioTool.SHAPE_BUILDER else StudioTool.MOVE,
                        isShapesBrowserModalOpen = false,
                        activeBottomSheet = if (stayingInShapeBuilder) BottomInspectorSheet.SHAPE_BUILDER_SHEET else BottomInspectorSheet.SHAPES_PICKER,
                        inspectorViewState = if (stayingInShapeBuilder) {
                            InspectorViewState.Collapsed
                        } else {
                            InspectorViewState.Panel(sheet = BottomInspectorSheet.SHAPES_PICKER)
                        }
                    )
                }
            }
            is WorkspaceIntent.UpdateShapeBuilderMode -> {
                stateFlow.update {
                    it.copy(
                        shapeBuilderSubtractMode = intent.isSubtract ?: it.shapeBuilderSubtractMode,
                        shapeBuilderConvertToPath = intent.convertToPath ?: it.shapeBuilderConvertToPath
                    )
                }
            }
            is WorkspaceIntent.UpdateShapeBuilderSwipe -> {
                if (!intent.commitSwipe) {
                    stateFlow.update { it.copy(shapeBuilderSwipePoints = intent.points) }
                } else {
                    WorkspaceBrushAndBooleanDelegate.handlePlanarSwipeCommit(
                        swipePoints = intent.points,
                        isSubtract = s.shapeBuilderSubtractMode,
                        s = s,
                        stateFlow = stateFlow,
                        commitDoc = commitDoc
                    )
                }
            }
            is WorkspaceIntent.ExecuteShapeBuilderBoolean -> {
                val ab = s.document.activeArtboard
                val targets = ab.layers.filter { it.id in intent.layerIds }
                if (targets.size >= 2) {
                    WorkspaceBrushAndBooleanDelegate.mergeShapesIntoEditableBezier(targets, intent.isSubtract, s, stateFlow, commitDoc)
                }
            }
            is WorkspaceIntent.SetShapeBuilderWorkflowMode -> {
                stateFlow.update { it.copy(shapeBuilderWorkflowMode = intent.mode) }
            }
            is WorkspaceIntent.SetShapeBuilderFloating -> {
                stateFlow.update { it.copy(isShapeBuilderFloating = intent.floating) }
            }
            is WorkspaceIntent.SetShapeBuilderRoundCornersMode -> {
                stateFlow.update { it.copy(shapeBuilderRoundCornersMode = intent.enabled) }
            }
            is WorkspaceIntent.SetShapeBuilderFilletRadius -> {
                stateFlow.update { it.copy(shapeBuilderFilletRadiusPx = intent.radiusPx.coerceIn(0f, 200f)) }
            }
            is WorkspaceIntent.CloseShapeBuilderTool -> {
                stateFlow.update {
                    it.copy(
                        activeTool = StudioTool.SELECT,
                        activeBottomSheet = BottomInspectorSheet.NONE,
                        inspectorViewState = InspectorViewState.Collapsed,
                        isShapeBuilderFloating = false,
                        shapeBuilderSwipePoints = emptyList(),
                        shapeBuilderHoveredFaceIds = emptySet()
                    )
                }
            }
            is WorkspaceIntent.ApplyVertexCornerFillet -> {
                val radius = intent.radiusPx.coerceIn(0f, 200f)
                stateFlow.update { it.copy(shapeBuilderFilletRadiusPx = radius) }
                val ab = s.document.activeArtboard
                val active = s.document.activeLayer ?: return
                val parentLiveGrp = active.parentGroupId?.let { pgId ->
                    ab.layers.firstOrNull { it.id == pgId && it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled }
                }
                val liveGrp = if (active.kind == LayerKind.GROUP && active.liveCompoundGroup.enabled) active else parentLiveGrp
                if (liveGrp != null) {
                    com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(liveGrp.id)
                    val nextDoc = WorkspaceReducer.updateActiveArtboard(s.document) { board ->
                        board.copy(
                            layers = board.layers.map { l ->
                                if (l.id == liveGrp.id) {
                                    l.copy(
                                        liveCompoundGroup = l.liveCompoundGroup.copy(
                                            filletEnabled = radius > 0.25f,
                                            filletRadiusPx = radius
                                        )
                                    )
                                } else l
                            }
                        )
                    }
                    commitDoc(nextDoc, intent.commitUndo)
                } else if (active.kind == LayerKind.SHAPE || active.kind == LayerKind.BEZIER) {
                    val worldPath = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.buildWorldAndroidPath(active)
                    val filleted = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.applyPostBooleanCornerFillet(
                        androidPath = worldPath,
                        radiusPx = radius
                    )
                    if (filleted.nodes.isNotEmpty()) {
                        val b = filleted.bounds
                        val updated = active.copy(
                            kind = LayerKind.BEZIER,
                            bezierNodes = filleted.nodes,
                            isPathClosed = true,
                            isPathFilled = true,
                            cornerRadius = radius,
                            transform = active.transform.copy(
                                posX = b.left,
                                posY = b.top,
                                width = b.width().coerceAtLeast(12f),
                                height = b.height().coerceAtLeast(12f),
                                rotation = 0f,
                                scaleX = 1f,
                                scaleY = 1f
                            )
                        )
                        com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(active.id)
                        val nextDoc = WorkspaceReducer.updateActiveArtboard(s.document) { board ->
                            board.copy(layers = board.layers.map { if (it.id == active.id) updated else it })
                        }
                        commitDoc(nextDoc, intent.commitUndo)
                        stateFlow.update {
                            it.copy(statusBannerMessage = "Rounded corners (${radius.toInt()}px)")
                        }
                    }
                }
            }
            is WorkspaceIntent.CreateLiveCompoundGroup -> {
                val ab = s.document.activeArtboard
                val vectorCandidates = ab.layers.filter {
                    it.visible && it.parentGroupId == null && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER)
                }
                if (vectorCandidates.isEmpty()) {
                    stateFlow.update { it.copy(statusBannerMessage = "Add at least 1 shape first to create a Live Knockout Group") }
                    return
                }
                val selectedVec = s.document.activeLayer?.takeIf { it.id in vectorCandidates.map { v -> v.id } }
                val baseTargets = if (vectorCandidates.size >= 2) {
                    if (selectedVec != null) {
                        val others = vectorCandidates.filterNot { it.id == selectedVec.id }
                        listOf(selectedVec, others.last())
                    } else {
                        vectorCandidates.takeLast(2)
                    }
                } else {
                    // Single shape: auto-create a matching cutout block on top-right so user immediately sees live filleted knockout!
                    val base = vectorCandidates.first()
                    val cutW = (base.transform.width * 0.42f).coerceAtLeast(60f)
                    val cutH = (base.transform.height * 0.42f).coerceAtLeast(60f)
                    val cutout = LayerModel(
                        id = "cut_${UUID.randomUUID().toString().take(5)}",
                        name = "Cutout Block",
                        kind = LayerKind.SHAPE,
                        shapeKind = com.zenith.studio.data.models.ShapeKind.RECTANGLE,
                        shapeId = "smart_rectangle",
                        fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF00E5FF, opacity = 1f),
                        transform = TransformState(
                            posX = base.transform.posX + base.transform.width - cutW * 0.72f,
                            posY = base.transform.posY - cutH * 0.28f,
                            width = cutW,
                            height = cutH
                        )
                    )
                    listOf(base, cutout)
                }

                val groupId = "livegrp_${UUID.randomUUID().toString().take(6)}"
                val minX = baseTargets.minOf { it.transform.posX }
                val minY = baseTargets.minOf { it.transform.posY }
                val maxX = baseTargets.maxOf { it.transform.posX + it.transform.width }
                val maxY = baseTargets.maxOf { it.transform.posY + it.transform.height }
                val primary = baseTargets.first()
                val newGroup = LayerModel(
                    id = groupId,
                    name = "Live Knockout Group",
                    kind = LayerKind.GROUP,
                    fill = primary.fill,
                    borderShadows = primary.borderShadows,
                    liveCompoundGroup = com.zenith.studio.data.models.LiveCompoundGroupConfig(
                        enabled = true,
                        operation = intent.op,
                        filletEnabled = intent.filletRadiusPx > 0.25f,
                        filletRadiusPx = intent.filletRadiusPx.coerceIn(0f, 200f),
                        editChildrenMode = true
                    ),
                    transform = TransformState(
                        posX = minX,
                        posY = minY,
                        width = (maxX - minX).coerceAtLeast(48f),
                        height = (maxY - minY).coerceAtLeast(48f)
                    )
                )
                val targetIds = baseTargets.map { it.id }.toSet()
                val existingWithoutTargets = ab.layers.filterNot { it.id in targetIds }
                val groupedChildren = baseTargets.map { it.copy(parentGroupId = groupId) }
                val nextLayers = existingWithoutTargets + newGroup + groupedChildren
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = nextLayers) }
                        .copy(selectedLayerId = groupId),
                    true
                )
                stateFlow.update {
                    it.copy(
                        activeTool = StudioTool.SHAPE_BUILDER,
                        activeBottomSheet = BottomInspectorSheet.SHAPE_BUILDER_SHEET,
                        shapeBuilderWorkflowMode = ShapeBuilderWorkflowMode.LIVE_KNOCKOUT_FILLET,
                        statusBannerMessage = "Created Live Knockout Group"
                    )
                }
            }
            is WorkspaceIntent.UpdateLiveCompoundGroup -> {
                val ab = s.document.activeArtboard
                val active = s.document.activeLayer ?: return
                val targetGroup = when {
                    active.kind == LayerKind.GROUP && active.liveCompoundGroup.enabled -> active
                    active.parentGroupId != null -> ab.layers.firstOrNull {
                        it.id == active.parentGroupId && it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled
                    }
                    else -> ab.layers.lastOrNull { it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled }
                } ?: return

                val curCfg = targetGroup.liveCompoundGroup
                val nextCfg = curCfg.copy(
                    operation = intent.op ?: curCfg.operation,
                    filletEnabled = intent.filletEnabled ?: curCfg.filletEnabled,
                    filletRadiusPx = (intent.filletRadiusPx ?: curCfg.filletRadiusPx).coerceIn(0f, 200f),
                    editChildrenMode = intent.editChildrenMode ?: curCfg.editChildrenMode
                )
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(targetGroup.id)
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { board ->
                        board.copy(
                            layers = board.layers.map { l ->
                                if (l.id == targetGroup.id) l.copy(liveCompoundGroup = nextCfg) else l
                            }
                        )
                    },
                    intent.commitUndo
                )
            }
            is WorkspaceIntent.AddCutoutBlockToLiveCompound -> {
                val ab = s.document.activeArtboard
                val active = s.document.activeLayer ?: return
                val targetGroup = when {
                    active.kind == LayerKind.GROUP && active.liveCompoundGroup.enabled -> active
                    active.parentGroupId != null -> ab.layers.firstOrNull {
                        it.id == active.parentGroupId && it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled
                    }
                    else -> null
                } ?: return
                val children = ab.layers.filter { it.parentGroupId == targetGroup.id }
                val base = children.firstOrNull() ?: targetGroup
                val cutIdx = children.size
                val cutW = (base.transform.width * 0.36f).coerceIn(48f, 220f)
                val cutH = (base.transform.height * 0.36f).coerceIn(48f, 220f)
                val newCutout = LayerModel(
                    id = "cut_${UUID.randomUUID().toString().take(5)}",
                    name = "Cutout Block $cutIdx",
                    kind = LayerKind.SHAPE,
                    shapeKind = com.zenith.studio.data.models.ShapeKind.RECTANGLE,
                    shapeId = "smart_rectangle",
                    parentGroupId = targetGroup.id,
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF00E5FF, opacity = 1f),
                    transform = TransformState(
                        posX = base.transform.posX + ((cutIdx * 34f) % (base.transform.width * 0.65f).coerceAtLeast(40f)),
                        posY = base.transform.posY + ((cutIdx * 28f) % (base.transform.height * 0.65f).coerceAtLeast(40f)),
                        width = cutW,
                        height = cutH
                    )
                )
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { board ->
                        board.copy(layers = board.layers + newCutout)
                    }.copy(selectedLayerId = newCutout.id),
                    true
                )
                stateFlow.update { it.copy(statusBannerMessage = "Added cutout block to Live Group") }
            }
            is WorkspaceIntent.DuplicateSelectedLiveCompoundChild -> {
                val ab = s.document.activeArtboard
                val active = s.document.activeLayer ?: return
                val targetGroup = when {
                    active.kind == LayerKind.GROUP && active.liveCompoundGroup.enabled -> active
                    active.parentGroupId != null -> ab.layers.firstOrNull {
                        it.id == active.parentGroupId && it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled
                    }
                    else -> null
                } ?: return
                val sourceChild = if (active.parentGroupId == targetGroup.id) {
                    active
                } else {
                    ab.layers.lastOrNull { it.parentGroupId == targetGroup.id }
                } ?: return
                val dupId = "cut_${UUID.randomUUID().toString().take(5)}"
                val dup = sourceChild.deepCloneForClipboard(newId = dupId).copy(
                    name = "${sourceChild.name} Copy",
                    parentGroupId = targetGroup.id,
                    transform = sourceChild.transform.copy(
                        posX = sourceChild.transform.posX + 32f,
                        posY = sourceChild.transform.posY + 32f
                    )
                )
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { board ->
                        board.copy(layers = board.layers + dup)
                    }.copy(selectedLayerId = dupId),
                    true
                )
                stateFlow.update { it.copy(statusBannerMessage = "Duplicated cutout child") }
            }
            is WorkspaceIntent.BakeLiveCompoundGroupToStaticPath -> {
                val ab = s.document.activeArtboard
                val active = s.document.activeLayer
                val targetGroup = when {
                    active?.kind == LayerKind.GROUP && active.liveCompoundGroup.enabled -> active
                    active?.parentGroupId != null -> ab.layers.firstOrNull {
                        it.id == active.parentGroupId && it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled
                    }
                    else -> ab.layers.lastOrNull { it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled }
                } ?: return
                bakeOrMergeLiveCompoundGroup(
                    targetGroup = targetGroup,
                    bakedName = "${targetGroup.name} (Baked)",
                    keepShapeBuilderOpen = true,
                    s = s,
                    stateFlow = stateFlow,
                    commitDoc = commitDoc
                )
            }
            is WorkspaceIntent.OpenPenEditPointsForActiveLayer -> {
                val ab = s.document.activeArtboard
                val active = s.document.activeLayer ?: return
                if (active.kind == LayerKind.BEZIER && active.bezierNodes.isNotEmpty()) {
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.PEN,
                            activeBottomSheet = BottomInspectorSheet.PEN_STUDIO,
                            selectedBezierNodeIndex = 0
                        )
                    }
                } else if (active.kind == LayerKind.SHAPE) {
                    val worldPath = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.buildWorldAndroidPath(active)
                    val converted = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.pathToEditableBezierLayer(
                        path = worldPath,
                        template = active,
                        name = "${active.name} Path"
                    )
                    if (converted != null) {
                        val updated = converted.copy(id = active.id)
                        commitDoc(
                            WorkspaceReducer.updateActiveArtboard(s.document) { board ->
                                board.copy(layers = board.layers.map { if (it.id == active.id) updated else it })
                            }.copy(selectedLayerId = active.id),
                            true
                        )
                        stateFlow.update {
                            it.copy(
                                activeTool = StudioTool.PEN,
                                activeBottomSheet = BottomInspectorSheet.PEN_STUDIO,
                                selectedBezierNodeIndex = 0,
                                statusBannerMessage = "Converted shape to editable Bezier path"
                            )
                        }
                    }
                }
            }
            is WorkspaceIntent.AddAdjustmentLayer -> {
                val id = "adj_${UUID.randomUUID().toString().take(5)}"
                val ab = s.document.activeArtboard
                val adj = LayerModel(
                    id = id,
                    name = "Adjustment (Levels)",
                    kind = LayerKind.ADJUSTMENT,
                    fill = FillStyle(mode = FillMode.NONE, solidColorArgb = 0xFF00B8D4, opacity = 1f),
                    adjustmentParams = com.zenith.studio.effects.photoshop.AdjustmentLayerParams(
                        kind = com.zenith.studio.effects.photoshop.AdjustmentKind.LEVELS
                    ),
                    transform = TransformState(posX = 0f, posY = 0f, width = ab.widthPx.toFloat(), height = ab.heightPx.toFloat())
                )
                commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + adj) }.copy(selectedLayerId = id), true)
                stateFlow.update {
                    it.copy(
                        activeBottomSheet = BottomInspectorSheet.VISUALS_ADJUST,
                        inspectorViewState = InspectorViewState.Panel(BottomInspectorSheet.VISUALS_ADJUST, "adjustment"),
                        statusBannerMessage = "Added Non-Destructive Adjustment Layer"
                    )
                }
            }
            is WorkspaceIntent.DuplicateActiveLayer -> {
                val src = s.document.activeLayer ?: return
                val dupId = "dup_${UUID.randomUUID().toString().take(5)}"
                val dup = src.deepCloneForClipboard(newId = dupId, posOffset = 24f).copy(name = "${src.name} Copy")
                commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + dup) }.copy(selectedLayerId = dupId), true)
            }
            is WorkspaceIntent.MergeActiveLayerDown -> {
                val activeId = s.document.selectedLayerId ?: return
                mergeLayerDownById(activeId, s, stateFlow, commitDoc)
            }
            is WorkspaceIntent.GroupSelectedLayers -> {
                val ab = s.document.activeArtboard
                val nonGroupLayers = ab.layers.filter { it.kind != LayerKind.GROUP }
                if (nonGroupLayers.isEmpty()) return
                val targetIds: Set<String> = when {
                    s.multiSelectedLayerIds.isNotEmpty() -> s.multiSelectedLayerIds
                    s.document.selectedLayerId != null -> {
                        val activeIdx = ab.layers.indexOfFirst { it.id == s.document.selectedLayerId }
                        val activeL = ab.layers.getOrNull(activeIdx)
                        if (activeL != null && activeL.kind != LayerKind.GROUP) {
                            val neighbor = ab.layers.getOrNull(activeIdx - 1)?.takeIf { it.kind != LayerKind.GROUP && it.parentGroupId == null }
                            if (neighbor != null) setOf(activeL.id, neighbor.id) else setOf(activeL.id)
                        } else emptySet()
                    }
                    else -> nonGroupLayers.takeLast(2).map { it.id }.toSet()
                }
                val childrenToGroup = ab.layers.filter { it.id in targetIds && it.kind != LayerKind.GROUP }
                if (childrenToGroup.isEmpty()) return
                val grpId = "grp_${UUID.randomUUID().toString().take(5)}"
                val groupNum = ab.layers.count { it.kind == LayerKind.GROUP } + 1
                var minX = Float.POSITIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                for (c in childrenToGroup) {
                    minX = minOf(minX, c.transform.posX)
                    minY = minOf(minY, c.transform.posY)
                    maxX = maxOf(maxX, c.transform.posX + c.transform.width)
                    maxY = maxOf(maxY, c.transform.posY + c.transform.height)
                }
                val gx = if (minX.isFinite()) minX else 0f
                val gy = if (minY.isFinite()) minY else 0f
                val gw = if (maxX > minX) (maxX - minX).coerceAtLeast(32f) else ab.widthPx.toFloat()
                val gh = if (maxY > minY) (maxY - minY).coerceAtLeast(32f) else ab.heightPx.toFloat()

                val grp = LayerModel(
                    id = grpId,
                    name = "Layer Group $groupNum (${childrenToGroup.size})",
                    kind = LayerKind.GROUP,
                    isGroupExpanded = true,
                    fill = FillStyle(mode = FillMode.NONE, opacity = 0f),
                    transform = TransformState(posX = gx, posY = gy, width = gw, height = gh)
                )
                val highestSelectedIdx = ab.layers.indexOfLast { it.id in targetIds && it.kind != LayerKind.GROUP }
                val mappedLayers = ab.layers.map { l ->
                    if (l.id in targetIds && l.kind != LayerKind.GROUP) {
                        l.copy(parentGroupId = grpId)
                    } else l
                }.toMutableList()
                val insertGroupIdx = if (highestSelectedIdx >= 0) {
                    (highestSelectedIdx + 1).coerceIn(0, mappedLayers.size)
                } else {
                    mappedLayers.size
                }
                mappedLayers.add(insertGroupIdx, grp)
                val updatedLayers = mappedLayers.toList()
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = updatedLayers) }
                        .copy(selectedLayerId = grpId),
                    true
                )
                stateFlow.update {
                    it.copy(
                        multiSelectedLayerIds = emptySet(),
                        activeBottomSheet = BottomInspectorSheet.EDIT_GROUP,
                        statusBannerMessage = "Grouped ${childrenToGroup.size} layer(s) into '${grp.name}'"
                    )
                }
            }
            is WorkspaceIntent.AppendBrushPoint -> {
                WorkspaceBrushAndBooleanDelegate.handleScratchpadBrushPoint(intent, s, stateFlow)
            }
            is WorkspaceIntent.CommitBrushStroke -> {
                WorkspaceBrushAndBooleanDelegate.commitScratchpadBrushStroke(s, stateFlow, commitDoc)
            }
            is WorkspaceIntent.ToggleLayerVisibility -> {
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(intent.layerId)
                commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { ab -> ab.copy(layers = ab.layers.map { if (it.id == intent.layerId || it.parentGroupId == intent.layerId) it.copy(visible = !it.visible) else it }) }, true)
            }
            is WorkspaceIntent.ToggleLayerLock -> commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { ab -> ab.copy(layers = ab.layers.map { if (it.id == intent.layerId || it.parentGroupId == intent.layerId) it.copy(locked = !it.locked) else it }) }, true)
            is WorkspaceIntent.DeleteLayer -> {
                val ab = s.document.activeArtboard
                val targetToDelete = ab.layers.firstOrNull { it.id == intent.layerId }
                val isGroup = targetToDelete?.kind == LayerKind.GROUP
                val remaining = ab.layers.filterNot {
                    it.id == intent.layerId || (isGroup && it.parentGroupId == intent.layerId)
                }
                val stillReferencedUris = HashSet<String>()
                for (otherArtboard in s.document.artboards) {
                    val layersToInspect = if (otherArtboard.id == ab.id) remaining else otherArtboard.layers
                    for (layer in layersToInspect) {
                        layer.imageUri?.takeIf { it.isNotBlank() }?.let { stillReferencedUris.add(it) }
                        layer.originalSourceUri?.takeIf { it.isNotBlank() }?.let { stillReferencedUris.add(it) }
                        layer.shapeTexture.assetUri.takeIf { it.isNotBlank() }?.let { stillReferencedUris.add(it) }
                        layer.shapeTexture.originalSourceUri.takeIf { it.isNotBlank() }?.let { stillReferencedUris.add(it) }
                    }
                }
                fun disposeSingleLayerResources(layer: LayerModel) {
                    com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(layer.id)
                    com.zenith.studio.engine.LayerCacheManager.disposeLayer(layer.id)
                    com.zenith.studio.engine.ResourceDisposalRegistry.disposeByOwner(layer.id)
                    com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.invalidateSplitCacheForLayer(layer.id)
                    layer.fxStack.forEach { fx ->
                        if (com.zenith.studio.customfx.CustomEffectRegistry.isCustomEffect(fx.typeId)) {
                            com.zenith.studio.customfx.GlslUniformInjectorBridge.invalidateEffectFrames(fx.typeId)
                        }
                    }
                    listOfNotNull(
                        layer.imageUri,
                        layer.originalSourceUri,
                        layer.shapeTexture.assetUri.takeIf { it.isNotBlank() },
                        layer.shapeTexture.originalSourceUri.takeIf { it.isNotBlank() }
                    ).distinct().forEach { uri ->
                        if (uri !in stillReferencedUris) {
                            com.zenith.studio.data.repository.AssetImportEngine.evictLayerAsset(uri)
                        }
                    }
                }
                if (targetToDelete != null) {
                    disposeSingleLayerResources(targetToDelete)
                } else {
                    com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(intent.layerId)
                    com.zenith.studio.engine.LayerCacheManager.disposeLayer(intent.layerId)
                    com.zenith.studio.engine.ResourceDisposalRegistry.disposeByOwner(intent.layerId)
                    com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.invalidateSplitCacheForLayer(intent.layerId)
                }
                if (isGroup) {
                    ab.layers.filter { it.parentGroupId == intent.layerId }.forEach { child ->
                        disposeSingleLayerResources(child)
                    }
                }
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                val nextSelectedId = if (s.document.selectedLayerId == intent.layerId ||
                    (isGroup && ab.layers.any { it.id == s.document.selectedLayerId && it.parentGroupId == intent.layerId })
                ) {
                    remaining.lastOrNull()?.id
                } else {
                    s.document.selectedLayerId
                }
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = remaining) }
                        .copy(selectedLayerId = nextSelectedId),
                    true
                )
                stateFlow.update { cur ->
                    cur.copy(multiSelectedLayerIds = cur.multiSelectedLayerIds - intent.layerId)
                }
            }
            is WorkspaceIntent.MoveLayerOrder -> commitDoc(
                WorkspaceReducer.updateActiveArtboard(s.document) { ab ->
                    val list = ab.layers.toMutableList()
                    val idx = list.indexOfFirst { it.id == intent.layerId }
                    if (idx != -1) {
                        val targetIdx = when {
                            intent.toExtreme && intent.moveUp -> list.lastIndex
                            intent.toExtreme && !intent.moveUp -> 0
                            intent.moveUp -> (idx + 1).coerceAtMost(list.lastIndex)
                            else -> (idx - 1).coerceAtLeast(0)
                        }
                        val item = list.removeAt(idx); list.add(targetIdx, item)
                    }
                    ab.copy(layers = list)
                }, true
            )
            is WorkspaceIntent.ReorderLayer -> commitDoc(
                WorkspaceReducer.updateActiveArtboard(s.document) { ab ->
                    val list = ab.layers.toMutableList()
                    if (intent.fromLayerIndex in list.indices &&
                        intent.toLayerIndex in list.indices &&
                        intent.fromLayerIndex != intent.toLayerIndex
                    ) {
                        java.util.Collections.swap(list, intent.fromLayerIndex, intent.toLayerIndex)
                    }
                    ab.copy(layers = list)
                },
                intent.commitToUndo
            )
            is WorkspaceIntent.CopyActiveLayer -> stateFlow.update { it.copy(clipboardLayer = s.document.activeLayer?.deepCloneForClipboard(), statusBannerMessage = "Copied layer") }
            is WorkspaceIntent.PasteLayer -> {
                val src = s.clipboardLayer ?: s.document.activeLayer ?: return
                val copyId = "paste_${UUID.randomUUID().toString().take(5)}"
                val pasted = src.deepCloneForClipboard(newId = copyId, posOffset = 30f).copy(name = "${src.name} Copy")
                commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { ab -> ab.copy(layers = ab.layers + pasted) }.copy(selectedLayerId = copyId), true)
            }
            is WorkspaceIntent.SetCreateMoodboardDialogOpen -> {
                stateFlow.update { it.copy(isCreateMoodboardDialogOpen = intent.open) }
            }
            is WorkspaceIntent.CreateMoodboard -> {
                val newBoard = com.zenith.studio.domain.moodboard.MoodboardManager.createMoodboardRelativeToArtboard(
                    name = intent.name,
                    widthPx = intent.widthPx,
                    heightPx = intent.heightPx,
                    spacingMarginPx = intent.spacingMarginPx,
                    direction = intent.direction,
                    activeArtboard = s.document.activeArtboard,
                    existingMoodboards = s.moodboards
                )
                val nextBoards = s.moodboards + newBoard
                stateFlow.update {
                    it.copy(
                        moodboards = nextBoards,
                        activeMoodboardIndex = nextBoards.lastIndex,
                        isCreateMoodboardDialogOpen = false,
                        activeTool = StudioTool.MOODBOARD,
                        activeBottomSheet = BottomInspectorSheet.MOODBOARD_STUDIO,
                        statusBannerMessage = "Created '${newBoard.name}' (${newBoard.widthPx}×${newBoard.heightPx}px ${newBoard.direction.label})"
                    )
                }
            }
            is WorkspaceIntent.SelectMoodboard -> {
                if (intent.index in s.moodboards.indices) {
                    stateFlow.update { it.copy(activeMoodboardIndex = intent.index) }
                }
            }
            is WorkspaceIntent.UpdateMoodboardConfig -> {
                if (s.moodboards.isEmpty()) return
                val idx = s.activeMoodboardIndex.coerceIn(0, s.moodboards.lastIndex)
                val cur = s.moodboards[idx]
                val updated = cur.copy(
                    layoutMode = intent.layoutMode ?: cur.layoutMode,
                    columns = (intent.columns ?: cur.columns).coerceIn(1, 10),
                    gapSpacingPx = (intent.gapSpacingPx ?: cur.gapSpacingPx).coerceIn(0, 120),
                    opacity = (intent.opacity ?: cur.opacity).coerceIn(0.1f, 1f),
                    visible = intent.visible ?: cur.visible,
                    bgTint = intent.bgTint ?: cur.bgTint
                )
                val repacked = if (intent.layoutMode != null || intent.columns != null || intent.gapSpacingPx != null) {
                    com.zenith.studio.domain.moodboard.MoodboardManager.packMoodboardPins(updated)
                } else {
                    updated
                }
                val nextBoards = s.moodboards.mapIndexed { i, mb -> if (i == idx) repacked else mb }
                stateFlow.update { it.copy(moodboards = nextBoards) }
            }
            is WorkspaceIntent.SelectMoodboardPin -> {
                if (intent.moodboardIndex in s.moodboards.indices) {
                    val nextBoards = s.moodboards.mapIndexed { i, mb ->
                        if (i == intent.moodboardIndex) mb.copy(selectedPinId = intent.pinId) else mb
                    }
                    stateFlow.update {
                        it.copy(
                            moodboards = nextBoards,
                            activeMoodboardIndex = intent.moodboardIndex
                        )
                    }
                }
            }
            is WorkspaceIntent.DragMoodboardPin -> {
                if (intent.moodboardIndex in s.moodboards.indices) {
                    val mb = s.moodboards[intent.moodboardIndex]
                    val nextPins = mb.pins.map { pin ->
                        if (pin.id == intent.pinId) {
                            pin.copy(
                                x = (pin.x + intent.dx).coerceIn(0f, (mb.widthPx - pin.width).coerceAtLeast(0f)),
                                y = (pin.y + intent.dy).coerceAtLeast(0f)
                            )
                        } else pin
                    }
                    val repacked = com.zenith.studio.domain.moodboard.MoodboardManager.packMoodboardPins(mb.copy(pins = nextPins))
                    val nextBoards = s.moodboards.mapIndexed { i, b -> if (i == intent.moodboardIndex) repacked else b }
                    stateFlow.update { it.copy(moodboards = nextBoards) }
                }
            }
            is WorkspaceIntent.SendMoodboardPinToArtboard -> {
                if (s.moodboards.isEmpty()) return
                val idx = s.activeMoodboardIndex.coerceIn(0, s.moodboards.lastIndex)
                val mb = s.moodboards[idx]
                val pin = mb.pins.firstOrNull { it.id == intent.pinId } ?: return
                val ab = s.document.activeArtboard
                val targetW = (ab.widthPx * 0.55f).coerceIn(160f, 720f)
                val aspect = pin.intrinsicHeight.coerceAtLeast(1).toFloat() / pin.intrinsicWidth.coerceAtLeast(1).toFloat()
                val targetH = (targetW * aspect).coerceIn(120f, ab.heightPx * 0.75f)
                val layerId = "img_${UUID.randomUUID().toString().take(6)}"
                val newLayer = LayerModel(
                    id = layerId,
                    name = pin.name,
                    kind = LayerKind.IMAGE,
                    imageUri = pin.uriString,
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = pin.dominantColorArgb),
                    transform = TransformState(
                        posX = (ab.widthPx - targetW) / 2f,
                        posY = (ab.heightPx - targetH) / 2f,
                        width = targetW,
                        height = targetH
                    )
                )
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + newLayer) }
                        .copy(selectedLayerId = layerId),
                    true
                )
                stateFlow.update {
                    it.copy(statusBannerMessage = "Sent copy of '${pin.name}' to Main Artboard")
                }
            }
            is WorkspaceIntent.RemoveMoodboardPin -> {
                if (s.moodboards.isEmpty()) return
                val idx = s.activeMoodboardIndex.coerceIn(0, s.moodboards.lastIndex)
                val mb = s.moodboards[idx]
                val remainingPins = mb.pins.filterNot { it.id == intent.pinId }
                val repacked = com.zenith.studio.domain.moodboard.MoodboardManager.packMoodboardPins(
                    mb.copy(
                        pins = remainingPins,
                        selectedPinId = if (mb.selectedPinId == intent.pinId) null else mb.selectedPinId,
                        extractedSwatchesArgb = com.zenith.studio.domain.moodboard.MoodboardManager.extractTopSwatchesForPins(remainingPins)
                    )
                )
                val nextBoards = s.moodboards.mapIndexed { i, b -> if (i == idx) repacked else b }
                stateFlow.update {
                    it.copy(
                        moodboards = nextBoards,
                        statusBannerMessage = "Removed pin from '${mb.name}'"
                    )
                }
            }
            is WorkspaceIntent.DeleteMoodboard -> {
                if (s.moodboards.isEmpty()) return
                val targetIdx = if (intent.index in s.moodboards.indices) {
                    intent.index
                } else {
                    s.activeMoodboardIndex.coerceIn(0, s.moodboards.lastIndex)
                }
                val removedBoard = s.moodboards[targetIdx]
                com.zenith.studio.domain.moodboard.MoodboardManager.recycleMoodboardBitmaps(listOf(removedBoard))
                val nextBoards = s.moodboards.filterIndexed { i, _ -> i != targetIdx }
                val nextActiveIdx = targetIdx.coerceAtMost((nextBoards.size - 1).coerceAtLeast(0))
                stateFlow.update {
                    it.copy(
                        moodboards = nextBoards,
                        activeMoodboardIndex = nextActiveIdx,
                        activeBottomSheet = if (nextBoards.isEmpty() && it.activeBottomSheet == BottomInspectorSheet.MOODBOARD_STUDIO) {
                            BottomInspectorSheet.NONE
                        } else {
                            it.activeBottomSheet
                        },
                        activeTool = if (nextBoards.isEmpty() && it.activeTool == StudioTool.MOODBOARD) {
                            StudioTool.MOVE
                        } else {
                            it.activeTool
                        },
                        statusBannerMessage = "Deleted '${removedBoard.name}' and freed moodboard memory"
                    )
                }
            }
            is WorkspaceIntent.ToggleLayerMultiSelect -> {
                stateFlow.update { cur ->
                    val nextSet = cur.multiSelectedLayerIds.toMutableSet()
                    if (nextSet.isEmpty() && cur.document.selectedLayerId != null && cur.document.selectedLayerId != intent.layerId) {
                        nextSet.add(cur.document.selectedLayerId)
                    }
                    if (!nextSet.add(intent.layerId)) {
                        nextSet.remove(intent.layerId)
                    }
                    cur.copy(
                        multiSelectedLayerIds = nextSet,
                        document = cur.document.copy(selectedLayerId = intent.layerId),
                        statusBannerMessage = if (nextSet.size > 1) "${nextSet.size} layers selected" else null
                    )
                }
            }
            is WorkspaceIntent.ClearMultiSelectedLayers -> {
                stateFlow.update { it.copy(multiSelectedLayerIds = emptySet()) }
            }
            is WorkspaceIntent.DeleteMultiSelectedLayers -> {
                val ids = s.multiSelectedLayerIds
                if (ids.isEmpty()) return
                val ab = s.document.activeArtboard
                val remaining = ab.layers.filterNot { it.id in ids || it.parentGroupId in ids }
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = remaining) }
                        .copy(selectedLayerId = remaining.lastOrNull()?.id),
                    true
                )
                stateFlow.update {
                    it.copy(
                        multiSelectedLayerIds = emptySet(),
                        statusBannerMessage = "Deleted ${ids.size} selected layer(s)"
                    )
                }
            }
            is WorkspaceIntent.DuplicateMultiSelectedLayers -> {
                val ids = s.multiSelectedLayerIds
                if (ids.isEmpty()) return
                val ab = s.document.activeArtboard
                val targets = ab.layers.filter { it.id in ids }
                if (targets.isEmpty()) return
                val clones = targets.map { src ->
                    val dupId = "dup_${UUID.randomUUID().toString().take(5)}"
                    src.deepCloneForClipboard(newId = dupId, posOffset = 24f).copy(name = "${src.name} Copy")
                }
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = it.layers + clones) }
                        .copy(selectedLayerId = clones.last().id),
                    true
                )
                stateFlow.update {
                    it.copy(
                        multiSelectedLayerIds = clones.map { c -> c.id }.toSet(),
                        statusBannerMessage = "Duplicated ${clones.size} layer(s)"
                    )
                }
            }
            is WorkspaceIntent.MergeMultiSelectedLayers -> {
                val ids = s.multiSelectedLayerIds
                val ab = s.document.activeArtboard
                val targets = ab.layers.filter { it.id in ids && it.kind != LayerKind.GROUP }
                if (targets.size < 2) return
                val mergedLayer = compositeLayersIntoSingleRasterLayer(ab, targets)
                val firstIdx = ab.layers.indexOfFirst { it.id == targets.first().id }.coerceAtLeast(0)
                val remaining = ab.layers.filterNot { it.id in ids }.toMutableList()
                val insertAt = firstIdx.coerceIn(0, remaining.size)
                remaining.add(insertAt, mergedLayer)
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.clearAllCaches()
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = remaining) }
                        .copy(selectedLayerId = mergedLayer.id),
                    true
                )
                stateFlow.update {
                    it.copy(
                        multiSelectedLayerIds = emptySet(),
                        statusBannerMessage = "Merged ${targets.size} layers into '${mergedLayer.name}'"
                    )
                }
            }
            is WorkspaceIntent.ToggleGroupExpanded -> {
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { ab ->
                        ab.copy(
                            layers = ab.layers.map { l ->
                                if (l.id == intent.groupId) l.copy(isGroupExpanded = !l.isGroupExpanded) else l
                            }
                        )
                    },
                    false
                )
            }
            is WorkspaceIntent.UngroupLayerFolder -> {
                val ab = s.document.activeArtboard
                val group = ab.layers.firstOrNull { it.id == intent.groupId && it.kind == LayerKind.GROUP } ?: return
                val updated = ab.layers
                    .filterNot { it.id == group.id }
                    .map { l -> if (l.parentGroupId == group.id) l.copy(parentGroupId = null) else l }
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = updated) }
                        .copy(selectedLayerId = updated.lastOrNull()?.id),
                    true
                )
                stateFlow.update {
                    it.copy(
                        activeBottomSheet = BottomInspectorSheet.NONE,
                        statusBannerMessage = "Ungrouped '${group.name}'"
                    )
                }
            }
            is WorkspaceIntent.RenameLayerById -> {
                val clean = intent.newName.trim()
                if (clean.isNotEmpty()) {
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(s.document) { ab ->
                            ab.copy(
                                layers = ab.layers.map { l ->
                                    if (l.id == intent.layerId) l.copy(name = clean) else l
                                }
                            )
                        },
                        true
                    )
                }
            }
            is WorkspaceIntent.FlipLayerById -> {
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(intent.layerId)
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { ab ->
                        val target = ab.layers.firstOrNull { it.id == intent.layerId }
                        val groupCenterX = if (target != null) target.transform.posX + target.transform.width * 0.5f else ab.widthPx * 0.5f
                        val groupCenterY = if (target != null) target.transform.posY + target.transform.height * 0.5f else ab.heightPx * 0.5f
                        ab.copy(
                            layers = ab.layers.map { l ->
                                when {
                                    l.id == intent.layerId -> {
                                        val nextScaleX = if (intent.horizontal) l.transform.scaleX * -1f else l.transform.scaleX
                                        val nextScaleY = if (!intent.horizontal) l.transform.scaleY * -1f else l.transform.scaleY
                                        l.copy(transform = l.transform.copy(scaleX = nextScaleX, scaleY = nextScaleY))
                                    }
                                    target?.kind == LayerKind.GROUP && l.parentGroupId == intent.layerId -> {
                                        val cx = l.transform.posX + l.transform.width * 0.5f
                                        val cy = l.transform.posY + l.transform.height * 0.5f
                                        val mirroredX = if (intent.horizontal) (2f * groupCenterX - cx) - l.transform.width * 0.5f else l.transform.posX
                                        val mirroredY = if (!intent.horizontal) (2f * groupCenterY - cy) - l.transform.height * 0.5f else l.transform.posY
                                        val nextScaleX = if (intent.horizontal) l.transform.scaleX * -1f else l.transform.scaleX
                                        val nextScaleY = if (!intent.horizontal) l.transform.scaleY * -1f else l.transform.scaleY
                                        l.copy(
                                            transform = l.transform.copy(
                                                posX = mirroredX,
                                                posY = mirroredY,
                                                scaleX = nextScaleX,
                                                scaleY = nextScaleY
                                            )
                                        )
                                    }
                                    else -> l
                                }
                            }
                        )
                    }.copy(selectedLayerId = intent.layerId),
                    true
                )
                val dirLabel = if (intent.horizontal) "Horizontally" else "Vertically"
                stateFlow.update { it.copy(statusBannerMessage = "Flipped layer $dirLabel") }
            }
            is WorkspaceIntent.ConvertLayerShapeBezier -> {
                val ab = s.document.activeArtboard
                val target = ab.layers.firstOrNull { it.id == intent.layerId } ?: return
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(target.id)
                if (target.kind == LayerKind.SHAPE) {
                    val nodes = BezierUtils.convertShapeLayerToBezierNodes(target)
                    val converted = BezierUtils.recomputeTightBezierLayerBounds(
                        target.copy(
                            kind = LayerKind.BEZIER,
                            name = if (target.name.endsWith("Path")) target.name else "${target.name} Path",
                            bezierNodes = nodes,
                            polygonEdges = 1,
                            isPathClosed = true,
                            isPathFilled = true
                        )
                    )
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(s.document) { a ->
                            a.copy(layers = a.layers.map { l -> if (l.id == target.id) converted else l })
                        }.copy(selectedLayerId = target.id),
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.PEN,
                            activeBottomSheet = BottomInspectorSheet.PEN_STUDIO,
                            statusBannerMessage = "Converted '${target.name}' to Editable Bezier Path (${nodes.size} nodes)"
                        )
                    }
                } else if (target.kind == LayerKind.BEZIER) {
                    val bakedSvg = if (target.bezierNodes.isNotEmpty()) {
                        buildSvgPathFromBezierNodes(target.bezierNodes, target.isPathClosed)
                    } else target.svgPathData
                    val converted = target.copy(
                        kind = LayerKind.SHAPE,
                        name = target.name.removeSuffix(" Path"),
                        svgPathData = bakedSvg
                    )
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(s.document) { a ->
                            a.copy(layers = a.layers.map { l -> if (l.id == target.id) converted else l })
                        }.copy(selectedLayerId = target.id),
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.MOVE,
                            activeBottomSheet = BottomInspectorSheet.SHAPES_PICKER,
                            statusBannerMessage = "Converted '${target.name}' to Shape Layer"
                        )
                    }
                }
            }
            is WorkspaceIntent.MergeLayerDown -> {
                mergeLayerDownById(intent.layerId, s, stateFlow, commitDoc)
            }
            is WorkspaceIntent.DuplicateLayerById -> {
                val ab = s.document.activeArtboard
                val src = ab.layers.firstOrNull { it.id == intent.layerId } ?: return
                val dupId = "dup_${UUID.randomUUID().toString().take(5)}"
                val dup = src.deepCloneForClipboard(newId = dupId, posOffset = 24f).copy(name = "${src.name} Copy")
                val srcIdx = ab.layers.indexOfFirst { it.id == src.id }
                val nextLayers = ab.layers.toMutableList().apply {
                    add((srcIdx + 1).coerceIn(0, size), dup)
                }
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = nextLayers) }
                        .copy(selectedLayerId = dupId),
                    true
                )
                stateFlow.update { it.copy(statusBannerMessage = "Duplicated '${src.name}'") }
            }
            is WorkspaceIntent.RasterizeLayerById -> {
                val ab = s.document.activeArtboard
                val target = ab.layers.firstOrNull { it.id == intent.layerId } ?: return
                val isGroup = target.kind == LayerKind.GROUP
                val layersToFlatten = if (isGroup) {
                    val children = ab.layers.filter { it.parentGroupId == target.id }
                    children + target
                } else {
                    listOf(target)
                }
                val flattenedName = if (isGroup) "${target.name} (Rasterized)" else "${target.name} (Raster)"
                launchAsyncLayerRasterization(
                    artboardSnapshot = ab,
                    layersToMerge = layersToFlatten,
                    customName = flattenedName,
                    progressMessage = "Rasterizing '${target.name}'...",
                    stateFlow = stateFlow,
                    onRasterLayerReady = { rasterized ->
                        val curDoc = stateFlow.value.document
                        val curAb = curDoc.activeArtboard
                        val idx = curAb.layers.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
                        val removedIds = curAb.layers
                            .filter { it.id == target.id || (isGroup && it.parentGroupId == target.id) }
                            .map { it.id }
                        val nextLayers = curAb.layers
                            .filterNot { it.id == target.id || (isGroup && it.parentGroupId == target.id) }
                            .toMutableList()
                        nextLayers.add(idx.coerceIn(0, nextLayers.size), rasterized)
                        for (oldId in removedIds) {
                            com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(oldId)
                        }
                        commitDoc(
                            WorkspaceReducer.updateActiveArtboard(curDoc) { it.copy(layers = nextLayers) }
                                .copy(selectedLayerId = rasterized.id),
                            true
                        )
                        stateFlow.update {
                            it.copy(
                                isRasterizingLayer = false,
                                pipelineState = StudioPipelineState.Idle,
                                statusBannerMessage = "Rasterized '${target.name}'"
                            )
                        }
                    }
                )
            }
            is WorkspaceIntent.RequestReplaceLayerMedia -> {
                stateFlow.update {
                    it.copy(
                        replacingMediaForLayerId = intent.layerId,
                        document = if (intent.layerId != null) it.document.copy(selectedLayerId = intent.layerId) else it.document
                    )
                }
            }
            is WorkspaceIntent.SetPdfImportEditableMode -> {
                stateFlow.update { it.copy(pdfEditableImportMode = intent.editable) }
            }
            is WorkspaceIntent.SetColorHelperPanelOpen -> {
                stateFlow.update { it.copy(isColorHelperPanelOpen = intent.open) }
            }
            is WorkspaceIntent.SetSwatchesModalOpen -> {
                stateFlow.update { it.copy(isSwatchesModalOpen = intent.open) }
            }
            is WorkspaceIntent.AddCustomSwatch -> {
                stateFlow.update { cur ->
                    val normalized = intent.colorArgb or (0xFFL shl 24)
                    val updated = (listOf(normalized) + cur.customSwatchesArgb.filterNot { it == normalized }).take(48)
                    cur.copy(
                        customSwatchesArgb = updated,
                        statusBannerMessage = String.format("Saved #%06X to Swatches", (0xFFFFFF and normalized.toInt()))
                    )
                }
            }
            is WorkspaceIntent.RemoveCustomSwatch -> {
                stateFlow.update { cur ->
                    cur.copy(
                        customSwatchesArgb = cur.customSwatchesArgb.filterNot { it == intent.colorArgb },
                        statusBannerMessage = "Removed swatch"
                    )
                }
            }
            is WorkspaceIntent.AddCustomPaletteSection -> {
                val cleanColors = intent.colorsArgb.map { 0xFF000000L or (it and 0x00FFFFFFL) }.distinct()
                if (cleanColors.isNotEmpty()) {
                    stateFlow.update { cur ->
                        val sectionId = "pal_${UUID.randomUUID().toString().take(6)}"
                        val secName = intent.name.trim().ifEmpty { "Saved Palette ${cur.customPaletteSections.size + 1}" }
                        val section = SavedPaletteSection(
                            id = sectionId,
                            name = secName,
                            colorsArgb = cleanColors
                        )
                        cur.copy(
                            customPaletteSections = listOf(section) + cur.customPaletteSections,
                            statusBannerMessage = "Saved palette section '$secName' (${cleanColors.size} colors)"
                        )
                    }
                }
            }
            is WorkspaceIntent.RenameCustomPaletteSection -> {
                val cleanName = intent.newName.trim()
                if (cleanName.isNotEmpty()) {
                    stateFlow.update { cur ->
                        cur.copy(
                            customPaletteSections = cur.customPaletteSections.map { sec ->
                                if (sec.id == intent.sectionId) sec.copy(name = cleanName) else sec
                            },
                            statusBannerMessage = "Renamed palette to '$cleanName'"
                        )
                    }
                }
            }
            is WorkspaceIntent.DeleteCustomPaletteSection -> {
                stateFlow.update { cur ->
                    cur.copy(
                        customPaletteSections = cur.customPaletteSections.filterNot { it.id == intent.sectionId },
                        statusBannerMessage = "Deleted palette section"
                    )
                }
            }
            is WorkspaceIntent.PasteOcrTextToNotes -> {
                val clean = intent.text.trim()
                if (clean.isNotEmpty()) {
                    val currentNotes = s.document.notes
                    val newIdx = currentNotes.size + 1
                    val newNote = com.zenith.studio.data.models.StudioNoteItem(
                        id = "note_${UUID.randomUUID().toString().take(6)}",
                        title = "OCR Note $newIdx",
                        content = clean,
                        updatedAt = System.currentTimeMillis()
                    )
                    val nextNotes = currentNotes + newNote
                    commitDoc(s.document.copy(notes = nextNotes), false)
                    stateFlow.update {
                        it.copy(
                            isNotesPanelOpen = true,
                            activeNoteIndex = nextNotes.lastIndex,
                            statusBannerMessage = "Added Note $newIdx (${clean.length} chars from OCR)"
                        )
                    }
                }
            }
            is WorkspaceIntent.ExportCurrentStudio -> onExport(intent)
            else -> WorkspacePropertyIntentDelegate.handlePropertyIntent(intent, stateFlow, commitDoc)
        }
    }

    private fun bakeOrMergeLiveCompoundGroup(
        targetGroup: LayerModel,
        bakedName: String,
        keepShapeBuilderOpen: Boolean,
        s: WorkspaceUiState,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        val ab = s.document.activeArtboard
        val children = ab.layers.filter { it.parentGroupId == targetGroup.id }
        val baked = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.bakeLiveCompoundToBezierLayer(
            groupLayer = targetGroup,
            childLayers = children,
            bakedName = bakedName
        )
        if (baked == null) {
            stateFlow.update {
                it.copy(statusBannerMessage = "Live Compound result is empty — adjust cutouts before merging")
            }
            return
        }
        val grpIdx = ab.layers.indexOfFirst { it.id == targetGroup.id }.coerceAtLeast(0)
        val removeIds = (children.map { it.id } + targetGroup.id).toSet()
        val remaining = ab.layers.filterNot { it.id in removeIds }.toMutableList()
        remaining.add(grpIdx.coerceIn(0, remaining.size), baked)
        for (oldId in removeIds) {
            com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(oldId)
        }
        com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(baked.id)
        commitDoc(
            WorkspaceReducer.updateActiveArtboard(s.document) { it.copy(layers = remaining) }
                .copy(selectedLayerId = baked.id),
            true
        )
        stateFlow.update { cur ->
            val closingEditGroup = cur.activeBottomSheet == BottomInspectorSheet.EDIT_GROUP ||
                (cur.inspectorViewState as? InspectorViewState.Panel)?.sheet == BottomInspectorSheet.EDIT_GROUP
            cur.copy(
                isRasterizingLayer = false,
                activeTool = if (keepShapeBuilderOpen) StudioTool.SHAPE_BUILDER else cur.activeTool,
                activeBottomSheet = when {
                    keepShapeBuilderOpen -> BottomInspectorSheet.SHAPE_BUILDER_SHEET
                    closingEditGroup -> BottomInspectorSheet.NONE
                    else -> cur.activeBottomSheet
                },
                inspectorViewState = if (keepShapeBuilderOpen || closingEditGroup) {
                    InspectorViewState.Collapsed
                } else {
                    cur.inspectorViewState
                },
                shapeBuilderWorkflowMode = ShapeBuilderWorkflowMode.REGION_BUILDER,
                statusBannerMessage = "Merged '${targetGroup.name}' into filleted vector path"
            )
        }
    }

    private fun mergeLayerDownById(
        layerId: String,
        s: WorkspaceUiState,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        val ab = s.document.activeArtboard
        val target = ab.layers.firstOrNull { it.id == layerId } ?: return
        if (target.kind == LayerKind.GROUP) {
            val children = ab.layers.filter { it.parentGroupId == target.id }
            if (children.isEmpty()) return
            // Live Compound Group (Live Knockout & Fillet): ALWAYS bake exact evaluated boolean +
            // corner-filleted vector path instead of rasterizing raw un-subtracted child layers!
            if (target.liveCompoundGroup.enabled) {
                bakeOrMergeLiveCompoundGroup(
                    targetGroup = target,
                    bakedName = "${target.name} Merged",
                    keepShapeBuilderOpen = s.activeTool == StudioTool.SHAPE_BUILDER,
                    s = s,
                    stateFlow = stateFlow,
                    commitDoc = commitDoc
                )
                return
            }
            launchAsyncLayerRasterization(
                artboardSnapshot = ab,
                layersToMerge = children + target,
                customName = "${target.name} Merged",
                progressMessage = "Rasterizing group '${target.name}'...",
                stateFlow = stateFlow,
                onRasterLayerReady = { mergedGroupLayer ->
                    val curDoc = stateFlow.value.document
                    val curAb = curDoc.activeArtboard
                    val grpIdx = curAb.layers.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
                    val removedIds = curAb.layers.filter { it.id == target.id || it.parentGroupId == target.id }.map { it.id }
                    val remaining = curAb.layers.filterNot { it.id == target.id || it.parentGroupId == target.id }.toMutableList()
                    remaining.add(grpIdx.coerceIn(0, remaining.size), mergedGroupLayer)
                    for (oldId in removedIds) {
                        com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(oldId)
                    }
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(curDoc) { it.copy(layers = remaining) }
                            .copy(selectedLayerId = mergedGroupLayer.id),
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            isRasterizingLayer = false,
                            statusBannerMessage = "Merged group '${target.name}' into single layer"
                        )
                    }
                }
            )
            return
        }
        val idx = ab.layers.indexOfFirst { it.id == layerId }
        if (idx <= 0) {
            stateFlow.update { it.copy(statusBannerMessage = "Layer is already at the bottom of the stack") }
            return
        }
        val top = ab.layers[idx]
        val bottom = ab.layers[idx - 1]
        launchAsyncLayerRasterization(
            artboardSnapshot = ab,
            layersToMerge = listOf(bottom, top),
            customName = "${bottom.name} + ${top.name}",
            progressMessage = "Merging '${top.name}' onto '${bottom.name}'...",
            stateFlow = stateFlow,
            onRasterLayerReady = { mergedLayer ->
                val curDoc = stateFlow.value.document
                val curAb = curDoc.activeArtboard
                val curTopIdx = curAb.layers.indexOfFirst { it.id == top.id }
                val curBottomIdx = curAb.layers.indexOfFirst { it.id == bottom.id }
                val nextLayers = curAb.layers.toMutableList()
                if (curTopIdx >= 0 && curBottomIdx >= 0 && curTopIdx != curBottomIdx) {
                    val highIdx = maxOf(curTopIdx, curBottomIdx)
                    val lowIdx = minOf(curTopIdx, curBottomIdx)
                    nextLayers.removeAt(highIdx)
                    nextLayers[lowIdx] = mergedLayer
                } else {
                    nextLayers.removeAll { it.id == top.id || it.id == bottom.id }
                    nextLayers.add(idx.minus(1).coerceIn(0, nextLayers.size), mergedLayer)
                }
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(top.id)
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(bottom.id)
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(curDoc) { it.copy(layers = nextLayers) }
                        .copy(selectedLayerId = mergedLayer.id),
                    true
                )
                stateFlow.update {
                    it.copy(
                        isRasterizingLayer = false,
                        statusBannerMessage = "Merged '${top.name}' down onto '${bottom.name}'"
                    )
                }
            }
        )
    }

    /**
     * Module 3: Asynchronous Non-Blocking Layer Rasterization Pipeline.
     *
     * Executes layer flattening and stacked effect baking on a dedicated [Dispatchers.Default]
     * background coroutine using [RenderNode.beginRecording] and offscreen canvas recording.
     * - Starts a 50ms watchdog timer: if flattening exceeds 50ms, displays a non-blocking progress
     *   status banner while keeping the UI thread at 60/120fps.
     * - Pre-builds all 3 pyramidal proxy tiers (`1.0x`, `0.5x`, `0.25x`) off the main thread.
     * - Atomically swaps the source layer(s) with the flattened [LayerKind.IMAGE] texture on completion.
     */
    private fun launchAsyncLayerRasterization(
        artboardSnapshot: ArtboardModel,
        layersToMerge: List<LayerModel>,
        customName: String?,
        progressMessage: String,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        onRasterLayerReady: (LayerModel) -> Unit
    ) {
        lateinit var rasterJob: Job
        rasterJob = backgroundRasterizeScope.launch(Dispatchers.Default) {
            val watchdogJob = launch {
                delay(50L)
                stateFlow.update {
                    it.copy(
                        isRasterizingLayer = true,
                        pipelineState = StudioPipelineState.Baking(progressMessage),
                        statusBannerMessage = progressMessage
                    )
                }
            }
            try {
                val flattenedLayer = compositeLayersIntoSingleRasterLayer(
                    ab = artboardSnapshot,
                    layersToMerge = layersToMerge,
                    customName = customName
                )
                watchdogJob.cancel()
                completedAsyncRasterizeCount.incrementAndGet()
                val switchedToMain = runCatching {
                    withContext(Dispatchers.Main.immediate) {
                        onRasterLayerReady(flattenedLayer)
                    }
                }.isSuccess
                if (!switchedToMain) {
                    onRasterLayerReady(flattenedLayer)
                }
                stateFlow.update { cur ->
                    if (cur.pipelineState is StudioPipelineState.Baking) {
                        cur.copy(isRasterizingLayer = false, pipelineState = StudioPipelineState.Idle)
                    } else cur
                }
            } catch (e: Throwable) {
                watchdogJob.cancel()
                val errMsg = "Rasterization failed: ${e.message ?: "Error"}"
                stateFlow.update {
                    it.copy(
                        isRasterizingLayer = false,
                        pipelineState = StudioPipelineState.Error(errMsg, retryActionLabel = "Dismiss", canRetry = false),
                        statusBannerMessage = errMsg
                    )
                }
            } finally {
                activeRasterizeJobs.remove(rasterJob)
            }
        }
        activeRasterizeJobs.add(rasterJob)
    }

    internal fun compositeLayersIntoSingleRasterLayer(
        ab: ArtboardModel,
        layersToMerge: List<LayerModel>,
        customName: String? = null
    ): LayerModel {
        val w = ab.widthPx.coerceIn(64, 4096)
        val h = ab.heightPx.coerceIn(64, 4096)
        val renderableLayers = layersToMerge.map { l ->
            if (l.kind == LayerKind.GROUP) l else l.copy(parentGroupId = null, visible = true)
        }

        // 1. Hydrate full-resolution original assets BEFORE compositing so merged layers NEVER bake downscaled proxies!
        val hydratedMap = HashMap<String, Bitmap>()
        val ownedHydratedBitmaps = ArrayList<Bitmap>()
        var desiredMergeScale = 1f
        val ctx = com.zenith.studio.data.repository.AssetImportEngine.getApplicationContextOrNull()
        for (layer in renderableLayers) {
            if (layer.kind == LayerKind.IMAGE) {
                val origUri = layer.originalSourceUri?.takeIf { it.isNotBlank() }
                val proxyUri = layer.imageUri?.takeIf { it.isNotBlank() }
                var fullBmp: Bitmap? = null
                if (ctx != null) {
                    fullBmp = origUri?.let { com.zenith.studio.data.repository.AssetImportEngine.decodeFullResolutionOriginal(ctx, it) }
                        ?: proxyUri?.let { com.zenith.studio.data.repository.AssetImportEngine.decodeFullResolutionOriginal(ctx, it) }
                    if (fullBmp != null && !fullBmp.isRecycled) {
                        ownedHydratedBitmaps.add(fullBmp)
                    }
                }
                if (fullBmp == null || fullBmp.isRecycled) {
                    fullBmp = com.zenith.studio.data.repository.AssetImportEngine.getCachedBitmapForTier(
                        uriString = origUri ?: proxyUri,
                        tier = com.zenith.studio.data.repository.AssetImportEngine.ProxyTier.TIER_1_ORIGINAL,
                        backupDataUrl = layer.backupDataUrl
                    )
                }
                if (fullBmp != null && !fullBmp.isRecycled) {
                    hydratedMap["layer:${layer.id}"] = fullBmp
                    if (origUri != null) hydratedMap[origUri] = fullBmp
                    if (proxyUri != null) hydratedMap[proxyUri] = fullBmp
                    val layerW = layer.transform.width.coerceAtLeast(1f)
                    val layerH = layer.transform.height.coerceAtLeast(1f)
                    val densityRatio = maxOf(fullBmp.width / layerW, fullBmp.height / layerH)
                    if (densityRatio.isFinite() && densityRatio > desiredMergeScale) {
                        desiredMergeScale = densityRatio
                    }
                }
            }
            if (layer.shapeTexture.enabled) {
                val stOrig = layer.shapeTexture.originalSourceUri.takeIf { it.isNotBlank() }
                val stProxy = layer.shapeTexture.assetUri.takeIf { it.isNotBlank() }
                var texBmp: Bitmap? = null
                if (ctx != null) {
                    texBmp = stOrig?.let { com.zenith.studio.data.repository.AssetImportEngine.decodeFullResolutionOriginal(ctx, it) }
                        ?: stProxy?.let { com.zenith.studio.data.repository.AssetImportEngine.decodeFullResolutionOriginal(ctx, it) }
                    if (texBmp != null && !texBmp.isRecycled) {
                        ownedHydratedBitmaps.add(texBmp)
                    }
                }
                if (texBmp == null || texBmp.isRecycled) {
                    texBmp = com.zenith.studio.data.repository.AssetImportEngine.getCachedBitmapForTier(
                        uriString = stOrig ?: stProxy,
                        tier = com.zenith.studio.data.repository.AssetImportEngine.ProxyTier.TIER_1_ORIGINAL,
                        backupDataUrl = layer.shapeTexture.backupDataUrl
                    )
                }
                if (texBmp != null && !texBmp.isRecycled) {
                    hydratedMap["tex:${layer.id}"] = texBmp
                    if (stOrig != null) hydratedMap[stOrig] = texBmp
                    if (stProxy != null) hydratedMap[stProxy] = texBmp
                }
            }
        }

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (l in renderableLayers.filter { it.kind != LayerKind.GROUP }) {
            minX = minOf(minX, l.transform.posX)
            minY = minOf(minY, l.transform.posY)
            maxX = maxOf(maxX, l.transform.posX + l.transform.width)
            maxY = maxOf(maxY, l.transform.posY + l.transform.height)
        }
        // Pad bounding region by 48px to capture any outer glow, drop shadow, or displacement spread
        val padPx = 48f
        val cropLeft = if (minX.isFinite()) (minX - padPx).toInt().coerceIn(0, w - 1) else 0
        val cropTop = if (minY.isFinite()) (minY - padPx).toInt().coerceIn(0, h - 1) else 0
        val cropRight = if (maxX.isFinite()) (maxX + padPx).toInt().coerceIn(cropLeft + 1, w) else w
        val cropBottom = if (maxY.isFinite()) (maxY + padPx).toInt().coerceIn(cropTop + 1, h) else h
        val cropW = (cropRight - cropLeft).coerceAtLeast(1)
        val cropH = (cropBottom - cropTop).coerceAtLeast(1)

        // Preserve full constituent pixel density (up to 4x, safely capped at 4096px max edge)
        val maxEdgeCap = 4096f
        val maxSafeScale = minOf(
            4f,
            maxEdgeCap / cropW.toFloat().coerceAtLeast(1f),
            maxEdgeCap / cropH.toFloat().coerceAtLeast(1f)
        ).coerceAtLeast(1f)
        val mergeScale = desiredMergeScale.coerceIn(1f, maxSafeScale)
        val outPxW = (cropW * mergeScale).toInt().coerceIn(1, 4096)
        val outPxH = (cropH * mergeScale).toInt().coerceIn(1, 4096)

        val tempAb = ab.copy(
            backgroundColorArgb = 0x00000000L,
            layers = renderableLayers
        )
        val exportConfig = CanvasConfig(
            widthPx = w,
            heightPx = h,
            colorProfile = com.zenith.studio.data.models.ColorProfile.RGB,
            gridEnabled = false,
            rulerEnabled = false
        )
        val cropClipRect = Rect(
            left = cropLeft.toFloat() - 32f,
            top = cropTop.toFloat() - 32f,
            right = cropRight.toFloat() + 32f,
            bottom = cropBottom.toFloat() + 32f
        )

        val croppedBmp = Bitmap.createBitmap(outPxW, outPxH, Bitmap.Config.ARGB_8888)
        try {
            com.zenith.studio.domain.rendering.CanvasRenderContextHolder.withContext(
                com.zenith.studio.domain.rendering.CanvasRenderContext(
                    mode = com.zenith.studio.domain.rendering.RenderMode.EXPORT,
                    scale = mergeScale,
                    hydratedBitmaps = hydratedMap,
                    allowProxyFallback = true
                )
            ) {
                val composeCanvas = Canvas(croppedBmp.asImageBitmap())
                val drawScope = CanvasDrawScope()
                drawScope.draw(
                    density = Density(1f, 1f),
                    layoutDirection = LayoutDirection.Ltr,
                    canvas = composeCanvas,
                    size = Size(outPxW.toFloat(), outPxH.toFloat())
                ) {
                    withTransform({
                        scale(scaleX = mergeScale, scaleY = mergeScale, pivot = Offset.Zero)
                        translate(left = -cropLeft.toFloat(), top = -cropTop.toFloat())
                    }) {
                        drawArtboardForExport(
                            artboard = tempAb,
                            config = exportConfig,
                            transparentBackground = true,
                            tileClipRect = cropClipRect
                        )
                    }
                }
            }
        } finally {
            com.zenith.studio.data.repository.AssetImportEngine.releaseHydratedExportBitmaps(ownedHydratedBitmaps)
        }

        // Persist BOTH lossless full-res original + viewport proxy so 4x export resolves cleanly with ZERO missing-source warnings
        val persistedPair = com.zenith.studio.data.repository.AssetImportEngine.persistFullResMergedAssetPair(
            context = ctx,
            keyHint = "merged_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            fullResBitmap = croppedBmp
        )
        val mergedId = "merged_${UUID.randomUUID().toString().take(6)}"
        return LayerModel(
            id = mergedId,
            name = customName ?: "${layersToMerge.first().name} + ${layersToMerge.last().name}",
            kind = LayerKind.IMAGE,
            imageUri = persistedPair.previewProxyUri,
            originalSourceUri = persistedPair.originalSourceUri,
            qualityMode = com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY,
            isSelfContainedFullRes = true,
            opacity = 1f,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFFFFFFFL),
            transform = TransformState(
                posX = cropLeft.toFloat(),
                posY = cropTop.toFloat(),
                width = cropW.toFloat(),
                height = cropH.toFloat()
            )
        )
    }

    private fun buildSvgPathFromBezierNodes(
        nodes: List<com.zenith.studio.data.models.BezierNode>,
        closed: Boolean
    ): String {
        val real = nodes.filterNot { it.isContourBreakSentinel() }
        if (real.isEmpty()) return ""
        val minX = real.minOf { minOf(it.point.x, it.controlIn.x, it.controlOut.x) }
        val minY = real.minOf { minOf(it.point.y, it.controlIn.y, it.controlOut.y) }
        val maxX = real.maxOf { maxOf(it.point.x, it.controlIn.x, it.controlOut.x) }
        val maxY = real.maxOf { maxOf(it.point.y, it.controlIn.y, it.controlOut.y) }
        val spanX = (maxX - minX).coerceAtLeast(1f)
        val spanY = (maxY - minY).coerceAtLeast(1f)
        fun nx(x: Float) = ((x - minX) / spanX * 100f)
        fun ny(y: Float) = ((y - minY) / spanY * 100f)
        val sb = StringBuilder()
        sb.append(String.format(java.util.Locale.US, "M %.2f %.2f", nx(real[0].point.x), ny(real[0].point.y)))
        for (i in 0 until real.size - 1) {
            val cur = real[i]
            val next = real[i + 1]
            sb.append(
                String.format(
                    java.util.Locale.US,
                    " C %.2f %.2f, %.2f %.2f, %.2f %.2f",
                    nx(cur.controlOut.x), ny(cur.controlOut.y),
                    nx(next.controlIn.x), ny(next.controlIn.y),
                    nx(next.point.x), ny(next.point.y)
                )
            )
        }
        if (closed && real.size > 2) {
            val last = real.last()
            val first = real.first()
            sb.append(
                String.format(
                    java.util.Locale.US,
                    " C %.2f %.2f, %.2f %.2f, %.2f %.2f Z",
                    nx(last.controlOut.x), ny(last.controlOut.y),
                    nx(first.controlIn.x), ny(first.controlIn.y),
                    nx(first.point.x), ny(first.point.y)
                )
            )
        }
        return sb.toString()
    }

    private fun createDefaultTextLayer(ab: ArtboardModel): LayerModel {
        val textLayerCount = ab.layers.count { it.kind == LayerKind.TEXT } + 1
        val offset = ((textLayerCount - 1) * 28f) % 180f
        val id = "text_${UUID.randomUUID().toString().take(5)}"
        val isDarkBg = (ab.backgroundColorArgb and 0x00FFFFFFL) < 0x00777777L
        val defaultTextColor = if (isDarkBg) 0xFFFFFFFFL else 0xFF0F172AL
        val boxW = 520f
        val boxH = 120f
        return LayerModel(
            id = id,
            name = "Text Layer $textLayerCount",
            kind = LayerKind.TEXT,
            textContent = "ZENITH STUDIO",
            fontSize = 52f,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = defaultTextColor),
            transform = TransformState(
                posX = ((ab.widthPx - boxW) / 2f + offset).coerceIn(20f, (ab.widthPx - boxW).coerceAtLeast(20f)),
                posY = ((ab.heightPx - boxH) / 2f + offset).coerceIn(20f, (ab.heightPx - boxH).coerceAtLeast(20f)),
                width = boxW,
                height = boxH
            )
        )
    }
}
