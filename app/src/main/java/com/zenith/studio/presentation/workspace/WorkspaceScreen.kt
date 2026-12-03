package com.zenith.studio.presentation.workspace

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.presentation.tools.fx.BrushStudioSheet
import com.zenith.studio.presentation.tools.fx.EffectPresetLibraryModal
import com.zenith.studio.presentation.tools.fx.FxLibraryBrowserModal
import com.zenith.studio.presentation.tools.fx.FxLibrarySheet
import com.zenith.studio.presentation.tools.fx.PerformanceOptimizerModal
import com.zenith.studio.presentation.tools.fx.ProVisualsStudioSheet
import com.zenith.studio.presentation.tools.fx.ShapeBuilderSheet
import com.zenith.studio.presentation.tools.fx.ShortcutsHelpSheet
import com.zenith.studio.presentation.tools.layers.LayerManagerDrawer
import com.zenith.studio.presentation.tools.moodboard.CreateMoodboardDialog
import com.zenith.studio.presentation.tools.moodboard.MoodboardStudioSheet
import com.zenith.studio.presentation.tools.pen.BezierStudioSheet
import com.zenith.studio.presentation.tools.text.RichTextEditorModal
import com.zenith.studio.presentation.tools.text.TextEditorSheet
import com.zenith.studio.presentation.tools.text.TypographyAssetModal
import com.zenith.studio.presentation.tools.transform.ArtboardManagerModal
import com.zenith.studio.presentation.tools.transform.GridCalibrationSheet
import com.zenith.studio.presentation.tools.transform.MeshFormSheet
import com.zenith.studio.presentation.tools.transform.PerspectiveFormSheet
import com.zenith.studio.presentation.tools.transform.RulerControlSheet
import com.zenith.studio.presentation.tools.transform.ShapesCatalogModal
import com.zenith.studio.presentation.workspace.canvas.InteractiveCanvas
import com.zenith.studio.presentation.workspace.components.AddLayerDialog
import com.zenith.studio.presentation.workspace.components.BottomPropertiesDock
import com.zenith.studio.presentation.workspace.components.ExportProjectDialog
import com.zenith.studio.presentation.workspace.components.FloatingArtboardBar
import com.zenith.studio.presentation.workspace.components.FloatingNotesPanel
import com.zenith.studio.presentation.workspace.components.FloatingReferencePanel
import com.zenith.studio.presentation.workspace.components.LeftToolDock
import com.zenith.studio.presentation.workspace.components.StudioToastBanner
import com.zenith.studio.presentation.workspace.components.TopMenuBar

@Composable
fun WorkspaceScreen(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onPickGalleryAsset: () -> Unit,
    onPickPdfDocument: () -> Unit = {},
    onPickXmlDocument: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler {
        when {
            state.isFullScreenColorWheelOpen -> onIntent(WorkspaceIntent.SetFullScreenColorWheelOpen(false))
            state.isCopyEffectsModalOpen -> onIntent(WorkspaceIntent.SetCopyEffectsModalOpen(false))
            state.isOptimizationPopoverOpen -> onIntent(WorkspaceIntent.SetOptimizationPopoverOpen(false))
            state.isText3DModalOpen -> onIntent(WorkspaceIntent.CloseText3DStudio)
            state.layersSheetState is LayersSheetState.Open || state.isLayerDrawerOpen -> onIntent(WorkspaceIntent.CloseLayersSheet)
            state.isArtboardPopoverOpen -> onIntent(WorkspaceIntent.SetArtboardPopoverOpen(false))
            state.isImportDialogOpen -> onIntent(WorkspaceIntent.SetImportDialogOpen(false))
            state.inspectorViewState is InspectorViewState.Panel -> onIntent(WorkspaceIntent.BackToInspectorHub)
            state.inspectorViewState is InspectorViewState.Hub -> onIntent(WorkspaceIntent.CollapseInspector)
            state.activeBottomSheet != BottomInspectorSheet.NONE -> onIntent(WorkspaceIntent.CollapseInspector)
            else -> onIntent(WorkspaceIntent.ExitToDashboard)
        }
    }

    val configuration = LocalConfiguration.current
    val screenHeightDp = configuration.screenHeightDp.coerceAtLeast(360)
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp > configuration.screenHeightDp
    val panelHeightRatio = state.bottomPanelHeightPct.coerceIn(25, 65) / 100f
    val maxPortraitCapDp = (screenHeightDp * 0.58f).dp
    val portraitPanelMaxHeightDp = (screenHeightDp * panelHeightRatio).dp
        .coerceIn(280.dp.coerceAtMost(maxPortraitCapDp), maxPortraitCapDp)
    val effectiveToolPanelMaxHeight = if (isLandscape) (screenHeightDp * 2).dp else portraitPanelMaxHeightDp

    val effectiveSheet = (state.inspectorViewState as? InspectorViewState.Panel)?.sheet
        ?: state.activeBottomSheet
    val isFloatingShapeBuilderActive = effectiveSheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET &&
        state.isShapeBuilderFloating &&
        state.inspectorViewState !is InspectorViewState.Hub
    val isInspectorVisible = !isFloatingShapeBuilderActive && (
        state.inspectorViewState !is InspectorViewState.Collapsed ||
            state.activeBottomSheet != BottomInspectorSheet.NONE
        )
    val dockActiveSheet = if (!isInspectorVisible || state.inspectorViewState is InspectorViewState.Hub) {
        BottomInspectorSheet.NONE
    } else {
        effectiveSheet
    }
    val isRightPanelOpen = isLandscape && (isInspectorVisible || state.isImportDialogOpen)
    val transientGesture = remember { com.zenith.studio.presentation.workspace.canvas.TransientCanvasGestureState() }

    val latestState = rememberUpdatedState(state)
    val latestOnIntent = rememberUpdatedState(onIntent)
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE ||
                event == androidx.lifecycle.Lifecycle.Event.ON_STOP
            ) {
                latestOnIntent.value(WorkspaceIntent.FlushAutoSaveOnLifecyclePause)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val activeArtboard = state.document.activeArtboard
    val activeLayer = state.document.activeLayer

    CompositionLocalProvider(
        LocalToolPanelMaxHeightDp provides effectiveToolPanelMaxHeight,
        com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState provides transientGesture
    ) {
        Box(modifier = modifier.fillMaxSize().background(ObsidianBackground).imePadding()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground)
            ) {
                TopMenuBar(
                    state = state,
                    onIntent = onIntent,
                    onPickGalleryAsset = onPickGalleryAsset,
                    modifier = Modifier.zIndex(50f)
                )

                // Upper Workspace Container
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    InteractiveCanvas(
                        state = state,
                        onIntent = onIntent,
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(0f)
                            .padding(end = if (isRightPanelOpen) 340.dp else 0.dp)
                            .testTag("interactive_canvas_viewport")
                    )

                    // Dedicated Floating Artboard Header Bar positioned directly above the canvas workspace
                    FloatingArtboardBar(
                        state = state,
                        onIntent = onIntent,
                        modifier = Modifier
                            .zIndex(50f)
                            .align(Alignment.TopStart)
                            .padding(
                                start = if (state.isToolDockCollapsed || state.isToolDockOnRight) 8.dp else 54.dp,
                                end = when {
                                    isRightPanelOpen -> 348.dp
                                    !state.isToolDockCollapsed && state.isToolDockOnRight -> 54.dp
                                    else -> 8.dp
                                },
                                top = 6.dp
                            )
                    )

                    // Disabled-by-default Dev Telemetry HUD (renders zero nodes when disabled)
                    com.zenith.studio.presentation.tools.fx.DevTelemetryHudOverlay(
                        modifier = Modifier
                            .zIndex(58f)
                            .align(Alignment.TopEnd)
                            .padding(
                                top = 52.dp,
                                end = if (isRightPanelOpen) 348.dp else 10.dp
                            )
                    )

                    // Non-destructive Operate-Mode GPU Context Loss / Recovery Banner (zero layout shift)
                    com.zenith.studio.presentation.workspace.components.ViewportContextRecoveryBanner(
                        modifier = Modifier
                            .zIndex(62f)
                            .align(Alignment.TopCenter)
                            .padding(top = 52.dp),
                        onRetryRecovery = {
                            com.zenith.studio.engine.RenderPipelineController.beginRecovery()
                            com.zenith.studio.engine.LayerCacheManager.disposeAll()
                            com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                            com.zenith.studio.engine.RenderPipelineController.completeRecovery()
                        }
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.isOptimizationPopoverOpen,
                        enter = fadeIn(animationSpec = tween(140)) + slideInHorizontally(
                            animationSpec = tween(160, easing = FastOutSlowInEasing),
                            initialOffsetX = { if (state.isToolDockOnRight) it / 2 else -it / 2 }
                        ),
                        exit = fadeOut(animationSpec = tween(120)) + slideOutHorizontally(
                            animationSpec = tween(140, easing = FastOutSlowInEasing),
                            targetOffsetX = { if (state.isToolDockOnRight) it / 2 else -it / 2 }
                        ),
                        modifier = Modifier
                            .zIndex(56f)
                            .align(if (state.isToolDockOnRight) Alignment.BottomEnd else Alignment.BottomStart)
                            .padding(
                                start = if (state.isToolDockOnRight) 8.dp else 58.dp,
                                end = if (state.isToolDockOnRight) 58.dp else 8.dp,
                                bottom = 10.dp
                            )
                    ) {
                        com.zenith.studio.presentation.workspace.components.OptimizationPopover(
                            state = state,
                            onIntent = onIntent,
                            onDismiss = { onIntent(WorkspaceIntent.SetOptimizationPopoverOpen(false)) }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .zIndex(50f)
                            .align(if (state.isToolDockOnRight) Alignment.CenterEnd else Alignment.CenterStart)
                            .padding(
                                start = 4.dp,
                                end = if (state.isToolDockOnRight && isRightPanelOpen) 344.dp else 4.dp,
                                top = 6.dp,
                                bottom = 6.dp
                            )
                    ) {
                        val animMs = if (state.isLowRamMode) 0 else 160
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !state.isToolDockCollapsed,
                            enter = slideInHorizontally(
                                animationSpec = tween(durationMillis = animMs, easing = FastOutSlowInEasing),
                                initialOffsetX = { fullWidth -> if (state.isToolDockOnRight) fullWidth else -fullWidth }
                            ),
                            exit = slideOutHorizontally(
                                animationSpec = tween(durationMillis = animMs, easing = FastOutSlowInEasing),
                                targetOffsetX = { fullWidth -> if (state.isToolDockOnRight) fullWidth else -fullWidth }
                            )
                        ) {
                            LeftToolDock(
                                activeTool = state.activeTool,
                                isEyedropperActive = state.isEyedropperActive,
                                isReferencePanelOpen = state.isReferencePanelOpen,
                                isNotesPanelOpen = state.isNotesPanelOpen,
                                isOptimizationPopoverOpen = state.isOptimizationPopoverOpen,
                                isLowRamMode = state.isLowRamMode,
                                onIntent = onIntent
                            )
                        }
                    }

                    // Unified Floating Tool Windows (Reference, Notes, Color Helper, Pop-Out Mask, Shape Builder)
                    // All five share FloatingStudioWindow's non-modal BoxWithConstraints clamping & horizontal minimized bar.
                    if (state.isReferencePanelOpen) {
                        Box(modifier = Modifier.fillMaxSize().zIndex(50f)) {
                            FloatingReferencePanel(
                                state = state,
                                onIntent = onIntent
                            )
                        }
                    }

                    if (state.isNotesPanelOpen) {
                        Box(modifier = Modifier.fillMaxSize().zIndex(51f)) {
                            FloatingNotesPanel(
                                state = state,
                                onIntent = onIntent
                            )
                        }
                    }

                    if (state.isColorHelperPanelOpen) {
                        Box(modifier = Modifier.fillMaxSize().zIndex(52f)) {
                            com.zenith.studio.presentation.tools.color.FloatingColorHelperPanel(
                                state = state,
                                onIntent = onIntent
                            )
                        }
                    }

                    if (state.isSelectiveMaskWindowOpen) {
                        Box(modifier = Modifier.fillMaxSize().zIndex(53f)) {
                            com.zenith.studio.presentation.tools.layers.SelectiveMaskFloatingWindow(
                                state = state,
                                activeLayer = state.document.activeLayer,
                                onIntent = onIntent
                            )
                        }
                    }

                    if (state.activeBottomSheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET && state.isShapeBuilderFloating) {
                        Box(modifier = Modifier.fillMaxSize().zIndex(54f)) {
                            com.zenith.studio.presentation.tools.fx.ShapeBuilderFloatingWindow(
                                layers = state.document.activeArtboard.layers,
                                activeLayer = state.document.activeLayer,
                                workflowMode = state.shapeBuilderWorkflowMode,
                                isSubtractMode = state.shapeBuilderSubtractMode,
                                convertToPath = state.shapeBuilderConvertToPath,
                                roundCornersMode = state.shapeBuilderRoundCornersMode,
                                filletRadiusPx = state.shapeBuilderFilletRadiusPx,
                                onIntent = onIntent
                            )
                        }
                    }

                    // Toast Notification
                    StudioToastBanner(
                        message = state.statusBannerMessage,
                        onDismiss = { onIntent(WorkspaceIntent.ClearStatusMessage) },
                        actionLabel = if (state.missingProjectFonts.isNotEmpty()) {
                            "Find Missing Fonts (${state.missingProjectFonts.size})"
                        } else null,
                        onActionClick = if (state.missingProjectFonts.isNotEmpty()) {
                            {
                                onIntent(
                                    WorkspaceIntent.OpenWebFontBrowserForMissingFont(
                                        state.missingProjectFonts.firstOrNull()
                                    )
                                )
                            }
                        } else null,
                        modifier = Modifier
                            .zIndex(60f)
                            .align(Alignment.TopCenter)
                            .padding(top = 46.dp, start = 16.dp, end = if (isRightPanelOpen) 356.dp else 16.dp)
                    )

                    // Deterministic Pipeline Status / Localized Error + Retry Banner
                    com.zenith.studio.presentation.workspace.components.StudioPipelineStatusOverlay(
                        pipelineState = state.pipelineState,
                        onRetry = { onIntent(WorkspaceIntent.RetryLastPipelineAction) },
                        onDismiss = { onIntent(WorkspaceIntent.ClearPipelineState) },
                        modifier = Modifier
                            .zIndex(61f)
                            .align(Alignment.TopCenter)
                            .padding(top = 86.dp, start = 16.dp, end = if (isRightPanelOpen) 356.dp else 16.dp)
                    )

                    // Right-Docked Vertical Sidebar Drawer in Landscape mode
                    val drawerAnimMs = if (state.isLowRamMode) 0 else 160
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isRightPanelOpen,
                        enter = slideInHorizontally(
                            animationSpec = tween(durationMillis = drawerAnimMs, easing = FastOutSlowInEasing),
                            initialOffsetX = { it }
                        ),
                        exit = slideOutHorizontally(
                            animationSpec = tween(durationMillis = drawerAnimMs, easing = FastOutSlowInEasing),
                            targetOffsetX = { it }
                        ),
                        modifier = Modifier
                            .zIndex(55f)
                            .align(Alignment.CenterEnd)
                            .width(340.dp)
                            .fillMaxHeight()
                            .testTag("landscape_right_tool_drawer")
                    ) {
                        val drawerSurface = if (state.isLowRamMode) DevicePerformanceProfile.LiteModeModalSurface else ElevatedSlate
                        val panelUsesOwnVerticalScroll = !state.isImportDialogOpen &&
                            state.inspectorViewState !is InspectorViewState.Hub &&
                            (
                                effectiveSheet == BottomInspectorSheet.TRANSFORM ||
                                    effectiveSheet == BottomInspectorSheet.COLOR_FILL ||
                                    effectiveSheet == BottomInspectorSheet.BORDER_SHADOW ||
                                    effectiveSheet == BottomInspectorSheet.SHAPES_PICKER ||
                                    (effectiveSheet == BottomInspectorSheet.VISUALS_ADJUST &&
                                        activeLayer?.kind == com.zenith.studio.data.models.LayerKind.ADJUSTMENT)
                                )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(drawerSurface)
                                .border(1.dp, HairlineBorder)
                                .then(
                                    if (panelUsesOwnVerticalScroll) Modifier else Modifier.verticalScroll(rememberScrollState())
                                )
                        ) {
                            if (state.isImportDialogOpen) {
                                AddLayerDialog(
                                    onIntent = onIntent,
                                    onPickImage = onPickGalleryAsset,
                                    onPickPdfDocument = onPickPdfDocument,
                                    onPickXmlDocument = onPickXmlDocument,
                                    isLowRamMode = state.isLowRamMode,
                                    asInlinePanel = true,
                                    onDismiss = { onIntent(WorkspaceIntent.SetImportDialogOpen(false)) }
                                )
                            } else {
                                ActiveToolPanelContent(
                                    state = state,
                                    activeArtboard = activeArtboard,
                                    activeLayer = activeLayer,
                                    onIntent = onIntent,
                                    onPickGalleryAsset = onPickGalleryAsset
                                )
                            }
                        }
                    }

                    // Bottom-Right Quick-Layers Thumb Button directly on top of active inspector or bottom dock
                    val isBottomLayersOpen = (state.layersSheetState as? LayersSheetState.Open)?.anchor == LayersSheetAnchor.BOTTOM
                    com.zenith.studio.presentation.tools.layers.BottomQuickLayersButton(
                        layerCount = activeArtboard.layers.size,
                        isBottomSheetOpen = isBottomLayersOpen,
                        onClick = {
                            if (isBottomLayersOpen) {
                                onIntent(WorkspaceIntent.CloseLayersSheet)
                            } else {
                                onIntent(WorkspaceIntent.OpenLayersSheet(LayersSheetAnchor.BOTTOM))
                            }
                        },
                        modifier = Modifier
                            .zIndex(54f)
                            .align(Alignment.BottomEnd)
                            .padding(
                                bottom = 0.dp,
                                end = when {
                                    isRightPanelOpen -> 348.dp
                                    !state.isToolDockCollapsed && state.isToolDockOnRight -> 54.dp
                                    else -> 12.dp
                                }
                            )
                    )

                    // Deterministic Anchor-Aware Floating Layers Popover (Top header OR Bottom quick thumb trigger)
                    val openLayersAnchor = (state.layersSheetState as? LayersSheetState.Open)?.anchor
                    val isLayersVisible = openLayersAnchor != null || state.isLayerDrawerOpen
                    val effectiveLayersAnchor = openLayersAnchor ?: LayersSheetAnchor.TOP
                    LayersFlyoutContainer(
                        isOpen = isLayersVisible,
                        anchor = effectiveLayersAnchor,
                        artboard = activeArtboard,
                        selectedLayerId = state.document.selectedLayerId,
                        activeLayer = activeLayer,
                        multiSelectedLayerIds = state.multiSelectedLayerIds,
                        styleClipboardState = state.styleClipboardState,
                        onPickGalleryAsset = onPickGalleryAsset,
                        onIntent = onIntent,
                        modifier = Modifier
                            .zIndex(57f)
                            .align(
                                if (effectiveLayersAnchor == LayersSheetAnchor.BOTTOM) Alignment.BottomEnd else Alignment.TopEnd
                            )
                            .padding(
                                top = if (effectiveLayersAnchor == LayersSheetAnchor.TOP) 46.dp else 8.dp,
                                bottom = if (effectiveLayersAnchor == LayersSheetAnchor.BOTTOM) 64.dp else 8.dp,
                                end = when {
                                    isRightPanelOpen -> 348.dp
                                    !state.isToolDockCollapsed && state.isToolDockOnRight -> 56.dp
                                    else -> 10.dp
                                }
                            )
                    )
                }

                // Active Bottom Pop-Up Panel or 2-Page Layer Action Hub in Portrait mode
                if (!isLandscape && isInspectorVisible) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = portraitPanelMaxHeightDp)
                            .testTag("portrait_bottom_panel_container")
                    ) {
                        ActiveToolPanelContent(
                            state = state,
                            activeArtboard = activeArtboard,
                            activeLayer = activeLayer,
                            onIntent = onIntent,
                            onPickGalleryAsset = onPickGalleryAsset
                        )
                    }
                }

                BottomPropertiesDock(
                    activeLayer = activeLayer,
                    activeSheet = dockActiveSheet,
                    isHubOpen = state.inspectorViewState is InspectorViewState.Hub,
                    isRetracted = state.isBottomBarRetracted,
                    getViewport = { latestState.value.viewport },
                    onIntent = onIntent
                )
            }
        }
    }

    if (!isLandscape && state.isImportDialogOpen) {
        AddLayerDialog(
            onIntent = onIntent,
            onPickImage = onPickGalleryAsset,
            onPickPdfDocument = onPickPdfDocument,
            onPickXmlDocument = onPickXmlDocument,
            isLowRamMode = state.isLowRamMode,
            asInlinePanel = false,
            onDismiss = { onIntent(WorkspaceIntent.SetImportDialogOpen(false)) }
        )
    }

    if (state.isWebHubDialogOpen) {
        GlobalWebAssetHubModalHolder(
            isOpen = true,
            initialMode = state.activeAssetDiscoveryMode,
            savedElements = state.savedElements,
            isLowRamMode = state.isLowRamMode,
            onIntent = onIntent
        )
    }

    if (state.isShapesBrowserModalOpen) {
        ShapesCatalogModal(
            onIntent = onIntent,
            onDismiss = { onIntent(WorkspaceIntent.SetShapesBrowserModalOpen(false)) }
        )
    }

    if (state.isExportDialogOpen) {
        val defaultExportFmt = when (state.studioPrefs.defaultExportFormat) {
            com.zenith.studio.data.models.DefaultExportFormatOption.PNG -> com.zenith.studio.domain.rendering.ExportFormat.PNG
            com.zenith.studio.data.models.DefaultExportFormatOption.JPG -> com.zenith.studio.domain.rendering.ExportFormat.JPEG
            com.zenith.studio.data.models.DefaultExportFormatOption.WEBP -> com.zenith.studio.domain.rendering.ExportFormat.WEBP_LOSSLESS
            com.zenith.studio.data.models.DefaultExportFormatOption.SVG -> com.zenith.studio.domain.rendering.ExportFormat.SVG
        }
        val targetDoc = state.exportTargetDocumentOverride ?: state.document
        ExportProjectDialog(
            document = targetDoc,
            defaultFormat = defaultExportFmt,
            defaultQuality = state.studioPrefs.exportQualityPct,
            defaultScaleMultiplier = state.studioPrefs.defaultExportScale.multiplier,
            defaultTransparentBg = state.studioPrefs.includeTransparentBgDefault,
            exportState = state.exportPipelineState,
            onExport = { fmt, scale, qual, trans, selectedArtboardIds, allowProxyFallback ->
                onIntent(
                    WorkspaceIntent.ExportCurrentStudio(
                        format = fmt,
                        scaleMultiplier = scale,
                        quality = qual,
                        transparentBg = trans,
                        allArtboards = selectedArtboardIds != null && selectedArtboardIds.size > 1,
                        selectedArtboardIds = selectedArtboardIds,
                        allowProxyFallback = allowProxyFallback
                    )
                )
            },
            onRelinkMissingAsset = { missing ->
                if (missing.isShapeTexture) {
                    onIntent(WorkspaceIntent.RequestPickShapeTexture(missing.layerId))
                } else {
                    onIntent(WorkspaceIntent.RequestReplaceLayerMedia(missing.layerId))
                }
                onIntent(WorkspaceIntent.SetExportDialogOpen(false))
                onPickGalleryAsset()
            },
            onResetExportState = { onIntent(WorkspaceIntent.ResetExportState) },
            onCancelExport = { onIntent(WorkspaceIntent.CancelActiveExport) },
            onCopyMessage = { msg -> onIntent(WorkspaceIntent.ShowStatusMessage(msg)) },
            isLowRamMode = state.isLowRamMode,
            onDismiss = { onIntent(WorkspaceIntent.SetExportDialogOpen(false)) }
        )
    }

    if (state.isArtboardManagerOpen) {
        ArtboardManagerModal(
            artboards = state.document.artboards,
            activeIndex = state.document.activeArtboardIndex,
            onIntent = onIntent,
            onDismiss = { onIntent(WorkspaceIntent.SetArtboardManagerOpen(false)) }
        )
    }

    if (state.isPerformanceModalOpen) {
        PerformanceOptimizerModal(
            state = state,
            onIntent = onIntent,
            onDismiss = { onIntent(WorkspaceIntent.SetPerformanceModalOpen(false)) }
        )
    }

    if (state.isEffectPresetModalOpen) {
        EffectPresetLibraryModal(
            onIntent = onIntent,
            onDismiss = { onIntent(WorkspaceIntent.SetEffectPresetModalOpen(false)) }
        )
    }

    if (state.isFontEngineModalOpen) {
        TypographyAssetModal(
            state = state,
            onIntent = onIntent,
            onDismiss = { onIntent(WorkspaceIntent.SetFontEngineModalOpen(false)) }
        )
    }

    if (state.isTextPresetsModalOpen) {
        com.zenithstudio.text.TextStylePresetsLibraryModal(
            activeLayer = activeLayer,
            customPresets = state.customTextPresets,
            onApplyPreset = { preset -> onIntent(WorkspaceIntent.ApplyTextStylePreset(preset)) },
            onSaveCustomPreset = { preset -> onIntent(WorkspaceIntent.SaveCustomTextStylePreset(preset)) },
            onDeleteCustomPreset = { presetId -> onIntent(WorkspaceIntent.DeleteCustomTextStylePreset(presetId)) },
            onImportCustomPresets = { presets, applyFirst ->
                onIntent(WorkspaceIntent.ImportCustomTextStylePresets(presets, applyFirst))
            },
            onDismiss = { onIntent(WorkspaceIntent.SetTextPresetsModalOpen(false)) }
        )
    }

    if (state.isFxBrowserModalOpen) {
        FxLibraryBrowserModal(
            activeLayer = activeLayer,
            favoriteFxIds = state.favoriteFxIds,
            recentFxIds = state.recentFxIds,
            onIntent = onIntent,
            onDismiss = { onIntent(WorkspaceIntent.SetFxBrowserModalOpen(false)) }
        )
    }

    if (state.isRichTextModalOpen && activeLayer != null) {
        RichTextEditorModal(
            layer = activeLayer,
            importedFonts = state.importedFonts,
            onIntent = onIntent,
            onDismiss = { onIntent(WorkspaceIntent.SetRichTextModalOpen(false)) }
        )
    }

    if (state.isCreateMoodboardDialogOpen) {
        CreateMoodboardDialog(
            existingCount = state.moodboards.size,
            onCreate = { name, w, h, spacing, dir ->
                onIntent(WorkspaceIntent.CreateMoodboard(name, w, h, spacing, dir))
            },
            onDismiss = { onIntent(WorkspaceIntent.SetCreateMoodboardDialogOpen(false)) }
        )
    }

    if (state.isSwatchesModalOpen) {
        com.zenith.studio.presentation.tools.color.ExpandableSwatchesModal(
            state = state,
            onIntent = onIntent,
            onDismiss = { onIntent(WorkspaceIntent.SetSwatchesModalOpen(false)) }
        )
    }

    if (state.isText3DModalOpen) {
        com.zenith.studio.text3d.Text3DStudioModal(
            initialStateJson = state.editingText3DInitialStateJson,
            artboardWidthPx = activeArtboard.widthPx,
            artboardHeightPx = activeArtboard.heightPx,
            isEditingExistingLayer = state.editingText3DLayerId != null,
            onCommitRendered3DText = { uriStr, displayName, posX, posY, width, height, stateJson ->
                onIntent(
                    WorkspaceIntent.CommitRendered3DTextLayer(
                        uriString = uriStr,
                        displayName = displayName,
                        posX = posX,
                        posY = posY,
                        width = width,
                        height = height,
                        text3DStateJson = stateJson,
                        replaceLayerId = state.editingText3DLayerId
                    )
                )
            },
            onDismiss = { onIntent(WorkspaceIntent.CloseText3DStudio) }
        )
    }

    if (state.isProcedural3DModalOpen) {
        com.zenith.studio.presentation.tools.fx.Procedural3DStudioModal(
            artboard = activeArtboard,
            editingLayerId = state.editingProcedural3DLayerId,
            initialStateJson = state.editingProcedural3DInitialStateJson,
            openCodeDrawerInitially = state.procedural3DInitialCodeMode,
            onDismiss = { onIntent(WorkspaceIntent.CloseProcedural3DStudio) },
            onRequestImportGlb = {
                onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.VISUALS_ADJUST))
            },
            onStatusNotice = { msg -> onIntent(WorkspaceIntent.ShowStatusMessage(msg)) },
            onCommitRenderedLayer = { uriStr, origUri, displayName, posX, posY, width, height, stateJson, replaceId ->
                onIntent(
                    WorkspaceIntent.CommitProcedural3DLayer(
                        uriString = uriStr,
                        originalSourceUri = origUri,
                        displayName = displayName,
                        posX = posX,
                        posY = posY,
                        width = width,
                        height = height,
                        procedural3DStateJson = stateJson,
                        replaceLayerId = replaceId
                    )
                )
            }
        )
    }

    if (state.isCopyEffectsModalOpen && activeLayer != null) {
        com.zenith.studio.presentation.tools.fx.CopyEffectsModal(
            layerName = activeLayer.name,
            effects = activeLayer.fxStack,
            onConfirmCopy = { selectedIds ->
                onIntent(WorkspaceIntent.CopySelectedEffects(activeLayer.id, selectedIds))
            },
            onDismiss = { onIntent(WorkspaceIntent.SetCopyEffectsModalOpen(false)) }
        )
    }

    if (state.isFullScreenColorWheelOpen && activeLayer != null) {
        val isGradMode = activeLayer.fill.mode == com.zenith.studio.data.models.FillMode.GRADIENT &&
            activeLayer.fill.stops.isNotEmpty()
        val activeStopIdx = activeLayer.fill.selectedStopIndex.coerceIn(0, (activeLayer.fill.stops.size - 1).coerceAtLeast(0))
        val initialWheelArgb = if (isGradMode) activeLayer.fill.stops[activeStopIdx].colorArgb else activeLayer.fill.solidColorArgb
        val initialWheelAlpha = if (isGradMode) activeLayer.fill.stops[activeStopIdx].resolvedAlpha() else activeLayer.fill.opacity

        com.zenith.studio.presentation.tools.color.FullScreenColorWheelModal(
            initialColorArgb = initialWheelArgb,
            initialAlpha = initialWheelAlpha,
            savedSwatchesArgb = state.customSwatchesArgb,
            backgroundColorArgb = activeArtboard.backgroundColorArgb,
            onLivePreview = { argb, alpha ->
                transientGesture.updateInspectorFillColor(
                    layerId = activeLayer.id,
                    colorArgb = argb,
                    fillOpacity = alpha
                )
            },
            onCommitColor = { argb, alpha ->
                transientGesture.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                val cleanArgb = 0xFF000000L or (argb and 0x00FFFFFFL)
                if (isGradMode) {
                    onIntent(
                        WorkspaceIntent.UpdateFillStyle(
                            selectedStopIdx = activeStopIdx,
                            stopColorArgb = cleanArgb,
                            stopOpacity = alpha
                        )
                    )
                } else {
                    onIntent(
                        WorkspaceIntent.UpdateFillStyle(
                            mode = com.zenith.studio.data.models.FillMode.SOLID,
                            solidColorArgb = cleanArgb,
                            opacity = alpha
                        )
                    )
                }
                onIntent(WorkspaceIntent.SetFullScreenColorWheelOpen(false))
            },
            onOpenColorHelper = {
                onIntent(WorkspaceIntent.SetColorHelperPanelOpen(true))
            },
            onEyedropperClick = {
                transientGesture.clear()
                onIntent(WorkspaceIntent.SetFullScreenColorWheelOpen(false))
                onIntent(WorkspaceIntent.ToggleEyedropperMode)
            },
            onDismiss = {
                transientGesture.clear()
                onIntent(WorkspaceIntent.SetFullScreenColorWheelOpen(false))
            }
        )
    }
}

@Composable
private fun ActiveToolPanelContent(
    state: WorkspaceUiState,
    activeArtboard: com.zenith.studio.data.models.ArtboardModel,
    activeLayer: com.zenith.studio.data.models.LayerModel?,
    onIntent: (WorkspaceIntent) -> Unit,
    onPickGalleryAsset: () -> Unit
) {
    if (state.inspectorViewState is InspectorViewState.Hub) {
        com.zenith.studio.presentation.tools.inspector.LayerActionHub(
            activeLayer = activeLayer,
            initialPage = state.inspectorViewState.page,
            onIntent = onIntent
        )
        return
    }

    val activeSubTab = (state.inspectorViewState as? InspectorViewState.Panel)?.subTab.orEmpty()
    val effectiveSheet = (state.inspectorViewState as? InspectorViewState.Panel)?.sheet
        ?: state.activeBottomSheet

    when (effectiveSheet) {
        BottomInspectorSheet.TRANSFORM -> com.zenith.studio.presentation.tools.inspector.TransformModularPanel(
            activeLayer = activeLayer,
            initialSubTab = activeSubTab.ifBlank { "move" },
            onIntent = onIntent,
            artboardWidthPx = activeArtboard.widthPx,
            artboardHeightPx = activeArtboard.heightPx
        )
        BottomInspectorSheet.SHAPES_PICKER -> com.zenith.studio.presentation.tools.inspector.ShapeOptionsModularPanel(
            activeLayer = activeLayer,
            activeSubTab = activeSubTab.ifBlank { "basic" },
            onPickShapeTexture = onPickGalleryAsset,
            onIntent = onIntent
        )
        BottomInspectorSheet.SHAPE_BUILDER_SHEET -> if (!state.isShapeBuilderFloating) {
            ShapeBuilderSheet(
                layers = activeArtboard.layers,
                activeLayer = activeLayer,
                workflowMode = state.shapeBuilderWorkflowMode,
                isSubtractMode = state.shapeBuilderSubtractMode,
                convertToPath = state.shapeBuilderConvertToPath,
                roundCornersMode = state.shapeBuilderRoundCornersMode,
                filletRadiusPx = state.shapeBuilderFilletRadiusPx,
                onIntent = onIntent
            )
        }
        BottomInspectorSheet.PERSPECTIVE_FORM -> PerspectiveFormSheet(
            activeLayer = activeLayer,
            artboard = activeArtboard,
            target = state.perspectiveTarget,
            onIntent = onIntent,
            isLowRamMode = state.isLowRamMode
        )
        BottomInspectorSheet.MESH_FORM -> MeshFormSheet(
            activeLayer = activeLayer,
            artboard = activeArtboard,
            target = state.meshTarget,
            onIntent = onIntent,
            isLowRamMode = state.isLowRamMode
        )
        BottomInspectorSheet.COLOR_FILL -> com.zenith.studio.presentation.tools.inspector.FillColorModularPanel(
            activeLayer = activeLayer,
            activeSubTab = activeSubTab,
            customSwatchesArgb = state.customSwatchesArgb,
            onPickShapeTexture = onPickGalleryAsset,
            onIntent = onIntent
        )
        BottomInspectorSheet.EFFECTS -> FxLibrarySheet(
            activeLayer = activeLayer,
            onIntent = onIntent,
            styleClipboardState = state.styleClipboardState
        )
        BottomInspectorSheet.BORDER_SHADOW -> com.zenith.studio.presentation.tools.inspector.FrameShadowModularPanel(
            activeLayer = activeLayer,
            initialSubTab = activeSubTab.ifBlank { "border" },
            onIntent = onIntent
        )
        BottomInspectorSheet.EDIT_TEXT -> TextEditorSheet(
            activeLayer = activeLayer,
            artboardLayers = activeArtboard.layers,
            favoriteFontIds = state.favoriteFontIds,
            importedFonts = state.importedFonts,
            onIntent = onIntent
        )
        BottomInspectorSheet.PEN_STUDIO -> BezierStudioSheet(
            state = state,
            onIntent = onIntent
        )
        BottomInspectorSheet.GRID_CONFIG -> GridCalibrationSheet(
            config = state.document.config,
            onIntent = onIntent,
            isLowRamMode = state.isLowRamMode
        )
        BottomInspectorSheet.RULER_CONFIG -> RulerControlSheet(
            artboard = activeArtboard,
            config = state.document.config,
            onIntent = onIntent
        )
        BottomInspectorSheet.BRUSH_STUDIO -> BrushStudioSheet(
            state = state,
            onIntent = onIntent,
            onPickStampImage = onPickGalleryAsset
        )
        BottomInspectorSheet.ERASER_STUDIO -> com.zenithstudio.brushes.EraserStudioSheet(
            state = state,
            onIntent = onIntent
        )
        BottomInspectorSheet.VISUALS_ADJUST -> if (activeLayer != null && activeLayer.kind == com.zenith.studio.data.models.LayerKind.ADJUSTMENT) {
            com.zenith.studio.presentation.tools.inspector.AdjustmentLayerPanel(
                activeLayer = activeLayer,
                onIntent = onIntent
            )
        } else {
            ProVisualsStudioSheet(
                activeLayer = activeLayer,
                onIntent = onIntent,
                artboardWidthPx = activeArtboard.widthPx,
                artboardHeightPx = activeArtboard.heightPx
            )
        }
        BottomInspectorSheet.MOODBOARD_STUDIO -> MoodboardStudioSheet(
            moodboards = state.moodboards,
            activeMoodboardIndex = state.activeMoodboardIndex,
            onIntent = onIntent
        )
        BottomInspectorSheet.EDIT_GROUP -> com.zenith.studio.presentation.tools.layers.EditGroupInspectorSheet(
            activeLayer = activeLayer,
            artboard = activeArtboard,
            onIntent = onIntent
        )
        BottomInspectorSheet.BLEND_MODE -> com.zenith.studio.presentation.tools.layers.BlendModeSheet(
            activeLayer = activeLayer,
            pickerState = state.blendPickerState,
            onIntent = onIntent
        )
        BottomInspectorSheet.SHORTCUTS_HELP -> ShortcutsHelpSheet(onIntent = onIntent)
        BottomInspectorSheet.NONE -> Unit
    }
}

@Composable
private fun LayersFlyoutContainer(
    isOpen: Boolean,
    anchor: LayersSheetAnchor = LayersSheetAnchor.TOP,
    artboard: com.zenith.studio.data.models.ArtboardModel,
    selectedLayerId: String?,
    activeLayer: com.zenith.studio.data.models.LayerModel?,
    multiSelectedLayerIds: Set<String> = emptySet(),
    styleClipboardState: StyleClipboardState = StyleClipboardState.Empty,
    onPickGalleryAsset: () -> Unit = {},
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val enterAnim = if (anchor == LayersSheetAnchor.BOTTOM) {
        slideInVertically(
            animationSpec = tween(durationMillis = 165, easing = FastOutSlowInEasing),
            initialOffsetY = { it / 2 }
        ) + fadeIn(animationSpec = tween(140))
    } else {
        slideInHorizontally(
            animationSpec = tween(durationMillis = 165, easing = FastOutSlowInEasing),
            initialOffsetX = { it }
        )
    }
    val exitAnim = if (anchor == LayersSheetAnchor.BOTTOM) {
        slideOutVertically(
            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            targetOffsetY = { it / 2 }
        ) + fadeOut(animationSpec = tween(120))
    } else {
        slideOutHorizontally(
            animationSpec = tween(durationMillis = 165, easing = FastOutSlowInEasing),
            targetOffsetX = { it }
        )
    }

    AnimatedVisibility(
        visible = isOpen,
        enter = enterAnim,
        exit = exitAnim,
        modifier = modifier
    ) {
        LayerManagerDrawer(
            artboard = artboard,
            selectedLayerId = selectedLayerId,
            activeLayer = activeLayer,
            multiSelectedLayerIds = multiSelectedLayerIds,
            styleClipboardState = styleClipboardState,
            onPickGalleryAsset = onPickGalleryAsset,
            onIntent = onIntent,
            onDismiss = { onIntent(WorkspaceIntent.CloseLayersSheet) }
        )
    }
}
