package com.zenith.studio.presentation.workspace.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.ObsidianBackground
import com.zenith.studio.domain.moodboard.MoodboardManager.drawMoodboardsOnCanvas
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.StudioTool
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.canvas.CanvasGridAndRulerRenderer.drawSecondaryArtboardPreviews
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.drawArtboardContent
import com.zenith.studio.presentation.workspace.canvas.GestureHandler.studioCanvasGestures
import com.zenith.studio.presentation.workspace.canvas.SelectionOverlay.drawOverlays
import kotlin.math.min

@Composable
fun InteractiveCanvas(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentState by rememberUpdatedState(state)
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 28.dp.toPx() }

    val artboard = state.document.activeArtboard
    val activeLayer = state.document.activeLayer
    val config = state.document.config

    val isPersp = state.activeTool == StudioTool.PERSPECTIVE ||
        state.activeBottomSheet == BottomInspectorSheet.PERSPECTIVE_FORM
    val isMesh = state.activeTool == StudioTool.MESH ||
        state.activeBottomSheet == BottomInspectorSheet.MESH_FORM
    val isPen = (state.activeTool == StudioTool.PEN ||
        state.activeBottomSheet == BottomInspectorSheet.PEN_STUDIO) &&
        !state.isBezierNodesLocked
    val isBrushOrEraser = state.activeTool == StudioTool.BRUSH ||
        state.activeTool == StudioTool.ERASER

    val asyncShaderTickState = com.zenith.studio.customfx.GlslUniformInjectorBridge.asyncRenderTickFlow.collectAsStateWithLifecycle()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(ObsidianBackground)
            .testTag("interactive_studio_canvas")
    ) {
        val availW = constraints.maxWidth.toFloat().coerceAtLeast(100f)
        val availH = constraints.maxHeight.toFloat().coerceAtLeast(100f)
        val computedBaseScale = remember(availW, availH, artboard.widthPx, artboard.heightPx) {
            min(
                (availW * 0.80f) / artboard.widthPx.coerceAtLeast(1),
                (availH * 0.72f) / artboard.heightPx.coerceAtLeast(1)
            ).coerceIn(0.1f, 2.5f)
        }
        val computedCanvasCenter = remember(availW, availH) {
            Offset(availW / 2f, availH * 0.46f)
        }
        val latestBaseScale by rememberUpdatedState(computedBaseScale)
        val latestCanvasCenter by rememberUpdatedState(computedCanvasCenter)
        val transientGesture = LocalTransientGestureState.current ?: remember { TransientCanvasGestureState() }

        androidx.compose.runtime.LaunchedEffect(state.focusCameraTrigger) {
            if (state.focusCameraTrigger > 0 && !currentState.viewport.isLocked) {
                val layer = currentState.document.activeLayer
                val isBottomSheetOpen = currentState.activeBottomSheet != BottomInspectorSheet.NONE
                val startViewport = currentState.viewport
                val targetViewport = com.zenithstudio.text.TextFocusCameraController.computeFocusSelectionOrArtboardTransform(
                    layer = layer,
                    artboard = currentState.document.activeArtboard,
                    viewportWidthPx = availW,
                    viewportHeightPx = availH,
                    baseScale = latestBaseScale,
                    isBottomSheetOpen = isBottomSheetOpen,
                    preserveLockState = currentState.viewport.isLocked
                )
                val durationNanos = com.zenithstudio.text.TextFocusCameraController.FOCUS_ANIMATION_DURATION_MS * 1_000_000L
                val startNanos = androidx.compose.runtime.withFrameNanos { it }
                try {
                    var fraction = 0f
                    while (fraction < 1f) {
                        val nowNanos = androidx.compose.runtime.withFrameNanos { it }
                        fraction = ((nowNanos - startNanos).toFloat() / durationNanos.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                        val interpolated = com.zenithstudio.text.TextFocusCameraController.interpolateViewport(
                            start = startViewport,
                            target = targetViewport,
                            fraction = fraction
                        )
                        transientGesture.updateViewport(interpolated)
                    }
                } finally {
                    transientGesture.clear()
                }
                onIntent(
                    WorkspaceIntent.UpdateViewport(
                        zoom = targetViewport.zoom,
                        panX = targetViewport.panX,
                        panY = targetViewport.panY,
                        rotation = targetViewport.rotation
                    )
                )
            }
        }

        // Route slider scrub settlement through the single deterministic engine scheduler.
        androidx.compose.runtime.LaunchedEffect(state.sliderChangeCounter) {
            if (state.sliderChangeCounter > 0) {
                val dirtyIds = listOfNotNull(currentState.document.selectedLayerId)
                com.zenith.studio.engine.SettleRefineScheduler.beginGesture(
                    activeLayerIds = dirtyIds,
                    gesture = com.zenith.studio.engine.InteractionGesture.SLIDER,
                    markDirtyProxy = true
                )
                com.zenith.studio.engine.SettleRefineScheduler.scheduleSettleRefine(
                    dirtyLayerIds = dirtyIds,
                    settleDelayMs = com.zenith.studio.engine.SettleRefineScheduler.DEFAULT_SETTLE_DELAY_MS
                ) {
                    if (currentState.isAnyInteractionActive) {
                        onIntent(WorkspaceIntent.SetInteracting(false))
                    }
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .studioCanvasGestures(
                    getState = { currentState },
                    getCanvasCenter = { latestCanvasCenter },
                    getBaseScale = { latestBaseScale },
                    hitRadiusScreenPx = hitRadiusPx,
                    transientGesture = transientGesture,
                    onIntent = onIntent
                )
        ) {
            val frameStartNs = System.nanoTime()
            try {
            // Read high-frequency transient gesture tick, stroke, & async shader states EXCLUSIVELY inside
            // DrawScope so pan, pinch-zoom, rotate, layer drags, and shader completions trigger ZERO recompositions.
            @Suppress("UNUSED_VARIABLE")
            val gestureTick = transientGesture.drawTick
            val drawState = currentState
            val viewport = transientGesture.effectiveViewport(drawState.viewport)
            val totalScale = (computedBaseScale * viewport.zoom).coerceAtLeast(0.05f)
            @Suppress("UNUSED_VARIABLE")
            val strokeTrigger = drawState.strokeDrawTrigger
            @Suppress("UNUSED_VARIABLE")
            val shaderGen = asyncShaderTickState.value

            val isViewportPanZoomOnly = transientGesture.isViewportGestureActive &&
                transientGesture.activeTransientLayerId() == null &&
                !drawState.isAnyInteractionActive
            val isContentInteracting = (transientGesture.isGestureInteracting && !isViewportPanZoomOnly) ||
                drawState.isAnyInteractionActive
            val isGridActive = config.gridEnabled
            val activeGridDimMode = config.gridDimensionMode
            val activeThreeDGrid = config.threeDGrid

            // Frustum / Viewport Culling: compute the visible camera bounding box in artboard local space
            val c0 = com.zenith.studio.domain.geometry.MatrixMath.screenToArtboard(
                Offset(0f, 0f), computedCanvasCenter, artboard.widthPx, artboard.heightPx, computedBaseScale, viewport
            )
            val c1 = com.zenith.studio.domain.geometry.MatrixMath.screenToArtboard(
                Offset(size.width, 0f), computedCanvasCenter, artboard.widthPx, artboard.heightPx, computedBaseScale, viewport
            )
            val c2 = com.zenith.studio.domain.geometry.MatrixMath.screenToArtboard(
                Offset(size.width, size.height), computedCanvasCenter, artboard.widthPx, artboard.heightPx, computedBaseScale, viewport
            )
            val c3 = com.zenith.studio.domain.geometry.MatrixMath.screenToArtboard(
                Offset(0f, size.height), computedCanvasCenter, artboard.widthPx, artboard.heightPx, computedBaseScale, viewport
            )
            val visibleViewportRect = androidx.compose.ui.geometry.Rect(
                left = minOf(c0.x, c1.x, c2.x, c3.x),
                top = minOf(c0.y, c1.y, c2.y, c3.y),
                right = maxOf(c0.x, c1.x, c2.x, c3.x),
                bottom = maxOf(c0.y, c1.y, c2.y, c3.y)
            )

            withTransform({
                translate(
                    left = computedCanvasCenter.x + viewport.panX,
                    top = computedCanvasCenter.y + viewport.panY
                )
                rotate(degrees = viewport.rotation, pivot = Offset.Zero)
                scale(scaleX = totalScale, scaleY = totalScale, pivot = Offset.Zero)
                translate(
                    left = -artboard.widthPx / 2f,
                    top = -artboard.heightPx / 2f
                )
            }) {
                drawSecondaryArtboardPreviews(
                    artboards = state.document.artboards,
                    activeIndex = state.document.activeArtboardIndex,
                    config = config,
                    isLowRamMode = drawState.isLowRamMode
                )

                drawMoodboardsOnCanvas(
                    moodboards = drawState.moodboards,
                    activeArtboard = artboard,
                    isMoodboardToolActive = drawState.activeTool == StudioTool.MOODBOARD
                )

                drawArtboardContent(
                    artboard = artboard,
                    config = config,
                    activeScratchpadStroke = drawState.activeScratchpadStroke,
                    selectedLayerId = drawState.document.selectedLayerId,
                    visibleViewportRect = visibleViewportRect,
                    isInteracting = isContentInteracting,
                    isLowRamMode = drawState.isLowRamMode,
                    showRulerBadges = drawState.activeBottomSheet == BottomInspectorSheet.RULER_CONFIG,
                    activeDraggedRulerId = drawState.activeDraggedRulerId,
                    transientLayerId = transientGesture.activeTransientLayerId(),
                    transientDeltaX = transientGesture.layerDeltaX,
                    transientDeltaY = transientGesture.layerDeltaY,
                    transientRotationDeg = transientGesture.liveRotationDeg,
                    transientGesture = transientGesture,
                    isViewportMoving = isViewportPanZoomOnly
                )

                val overlayLayer = transientGesture.applyToLayerForOverlay(activeLayer)
                val effectiveSnapGuides = if (transientGesture.activeSnapGuides.isNotEmpty()) {
                    transientGesture.activeSnapGuides
                } else {
                    drawState.activeSnapGuides
                }
                val isBorderShadowSheetOpen = drawState.activeBottomSheet == BottomInspectorSheet.BORDER_SHADOW
                val hasActiveBorderShadowGrad = overlayLayer?.borderShadows?.any { it.hasActiveCanvasGradient() } == true
                val hasActiveFillGrad = overlayLayer?.fill?.mode == com.zenith.studio.data.models.FillMode.GRADIENT
                val hasActivePathBlur = overlayLayer?.fxStack?.any { it.enabled && it.typeId == "blur_path" } == true
                drawOverlays(
                    artboard = artboard,
                    activeLayer = overlayLayer,
                    isPerspectiveMode = isPersp,
                    perspectiveTarget = drawState.perspectiveTarget,
                    isMeshMode = isMesh,
                    meshTarget = drawState.meshTarget,
                    isPenMode = isPen,
                    isBrushOrEraserMode = isBrushOrEraser,
                    selectedBezierNodeIndex = drawState.selectedBezierNodeIndex,
                    activeBezierSubTarget = drawState.activeBezierSubTarget,
                    bezierTouchpadCrosshairPt = drawState.bezierTouchpadCrosshairPt,
                    shapeBuilderSwipePoints = drawState.shapeBuilderSwipePoints,
                    isShapeBuilderSubtractMode = drawState.shapeBuilderSubtractMode,
                    show3DCageGizmo = isGridActive &&
                        activeGridDimMode == com.zenith.studio.data.models.GridDimensionMode.THREE_D &&
                        activeThreeDGrid.editCageHandlesOnCanvas,
                    threeDGrid = activeThreeDGrid,
                    showGradientGizmo = overlayLayer != null &&
                        !overlayLayer.locked &&
                        overlayLayer.visible &&
                        (hasActiveFillGrad || hasActiveBorderShadowGrad) &&
                        (
                            isBorderShadowSheetOpen ||
                                drawState.activeBottomSheet == BottomInspectorSheet.COLOR_FILL ||
                                drawState.activeTool == StudioTool.SELECT ||
                                drawState.activeTool == StudioTool.MOVE
                            ),
                    isBorderShadowSheetOpen = isBorderShadowSheetOpen,
                    showPathBlurGizmo = overlayLayer != null &&
                        !overlayLayer.locked &&
                        overlayLayer.visible &&
                        hasActivePathBlur &&
                        (
                            drawState.activeBottomSheet == BottomInspectorSheet.EFFECTS ||
                                drawState.activeTool == StudioTool.SELECT ||
                                drawState.activeTool == StudioTool.MOVE
                            ),
                    activeSnapGuides = effectiveSnapGuides,
                    inverseZoomScale = 1f / totalScale
                )
            }
            } finally {
                val elapsedNs = (System.nanoTime() - frameStartNs).coerceAtLeast(0L)
                com.zenith.studio.domain.rendering.DevicePerformanceProfile.recordFrameRenderDurationNs(elapsedNs)
                val actualDrawCalls = CanvasRenderer.lastFrameDrawCalls.get().coerceAtLeast(1)
                val combinedCachedLayers = com.zenith.studio.engine.LayerCacheManager.cachedLayerCount() +
                    com.zenith.studio.domain.rendering.LayerBitmapCacheManager.cachedLayerCount()
                com.zenith.studio.engine.EngineTelemetryStore.recordCanvasFrame(
                    frameTimeMs = elapsedNs / 1_000_000f,
                    drawCalls = actualDrawCalls,
                    cachedLayerCount = combinedCachedLayers,
                    pooledTextureCount = com.zenith.studio.effects.memory.TexturePool.pooledCount()
                )
                com.zenith.studio.engine.RenderPipelineController.markFrameRendered()
            }
        }
    }
}
