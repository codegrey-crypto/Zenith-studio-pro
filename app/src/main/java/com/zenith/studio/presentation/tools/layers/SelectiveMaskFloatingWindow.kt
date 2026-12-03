package com.zenith.studio.presentation.tools.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.PopOutMaskEdges
import com.zenith.studio.domain.rendering.PopOutMaskEngine
import com.zenith.studio.presentation.tools.inspector.HorizontalRulerScrubber
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState
import com.zenith.studio.presentation.workspace.components.FloatingStudioWindow

/**
 * Non-modal `POP-OUT MASK` floating tool window built on the unified horizontal-bar
 * [FloatingStudioWindow] shell.
 *
 * Provides deterministic 4-side independent edge-clipping controls (`TOP`, `RIGHT`, `BOTTOM`,
 * `LEFT`), 1-tap presets (`Head Pop-Out`, `Clip All (4)`, `Clear All`), live `Feather` (`0–32 px`)
 * and `Edge Offset` (`-40 to +40 px`) ruler scrubbers, and a clear Empty State when no maskable
 * layer sits directly below the selected layer.
 */
@Composable
fun SelectiveMaskFloatingWindow(
    state: WorkspaceUiState,
    activeLayer: LayerModel?,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.isSelectiveMaskWindowOpen) return

    val transientGesture = LocalTransientGestureState.current
    val layers = state.document.activeArtboard.layers
    val targetMaskLayer = remember(layers, activeLayer?.id) {
        PopOutMaskEngine.findTargetMaskLayerBelow(layers, activeLayer?.id)
    }

    FloatingStudioWindow(
        title = "POP-OUT MASK",
        icon = Icons.Default.ContentCut,
        onClose = { onIntent(WorkspaceIntent.SetSelectiveMaskWindowOpen(false)) },
        modifier = modifier,
        accentColor = ZenithEmerald,
        borderColor = HairlineBorder,
        panelWidth = 276.dp,
        initialXFraction = 0.05f,
        initialYFraction = 0.14f,
        testTagPrefix = "popout_mask_window",
        containerTestTag = "selective_mask_window_container",
        minimizeButtonTestTag = "selective_mask_window_minimize_btn",
        closeButtonTestTag = "selective_mask_window_close_btn"
    ) {
        if (activeLayer == null || targetMaskLayer == null) {
            PopOutMaskEmptyState()
        } else {
            val maskState = activeLayer.selectiveMask
            val edges = maskState.toPopOutMaskEdges()

            // Target base mask status header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Base: ${targetMaskLayer.name}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (edges.anyEnabled) ZenithEmerald.copy(alpha = 0.16f) else CardSurface
                        )
                        .border(
                            width = 1.dp,
                            color = if (edges.anyEnabled) ZenithEmerald.copy(alpha = 0.55f) else HairlineBorder,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (edges.anyEnabled) "${edges.enabledCount}/4 CLIPPED" else "UNCLIPPED",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp,
                        color = if (edges.anyEnabled) ZenithEmerald else TextMuted
                    )
                }
            }

            // 1. Visual 4-Side Interactive Edge Selector Diagram
            PopOutEdgeSelectorDiagram(
                targetMaskName = targetMaskLayer.name,
                edges = edges,
                onToggleEdge = { side -> onIntent(WorkspaceIntent.ToggleSelectiveMaskEdge(side)) }
            )

            // 2. Quick Preset Row: Head Pop-Out | Clip All (4) | Clear All
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                PopOutPresetChip(
                    label = "Head Pop-Out",
                    active = edges == PopOutMaskEdges.HEAD_POP_OUT,
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("popout_preset_head"),
                    onClick = {
                        onIntent(WorkspaceIntent.ApplyPopOutMaskEdges(PopOutMaskEdges.HEAD_POP_OUT))
                    }
                )
                PopOutPresetChip(
                    label = "Clip All (4)",
                    active = edges == PopOutMaskEdges.ALL_FOUR,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("popout_preset_all"),
                    onClick = {
                        onIntent(WorkspaceIntent.ApplyPopOutMaskEdges(PopOutMaskEdges.ALL_FOUR))
                    }
                )
                PopOutPresetChip(
                    label = "Clear All",
                    active = edges == PopOutMaskEdges.NONE,
                    modifier = Modifier
                        .weight(0.95f)
                        .testTag("popout_preset_clear"),
                    onClick = {
                        onIntent(WorkspaceIntent.ApplyPopOutMaskEdges(PopOutMaskEdges.NONE))
                    }
                )
            }

            // 3. Fine Controls: Live Feather (0..32 px) & Edge Offset (-40..+40 px) RulerScrubbers
            HorizontalRulerScrubber(
                label = "Feather",
                value = maskState.defaultFeatherPx.coerceIn(0f, 32f),
                valueRange = 0f..32f,
                sensitivityPerPx = 0.25f,
                unitSuffix = "px",
                accentColor = ZenithEmerald,
                defaultValue = 0f,
                testTag = "popout_feather_scrubber",
                onLiveChange = { liveFeather ->
                    transientGesture?.updateLivePopOutMask(
                        layerId = activeLayer.id,
                        featherPx = liveFeather.coerceIn(0f, 32f)
                    )
                },
                onCommit = { committedFeather ->
                    transientGesture?.clearLivePopOutMask()
                    onIntent(
                        WorkspaceIntent.UpdatePopOutMaskParams(
                            featherPx = committedFeather.coerceIn(0f, 32f),
                            commitUndo = true
                        )
                    )
                }
            )

            HorizontalRulerScrubber(
                label = "Edge Offset",
                value = maskState.edgeOffsetPx.coerceIn(-40f, 40f),
                valueRange = -40f..40f,
                sensitivityPerPx = 0.35f,
                unitSuffix = "px",
                accentColor = ZenithEmerald,
                defaultValue = 0f,
                testTag = "popout_edge_offset_scrubber",
                onLiveChange = { liveOffset ->
                    transientGesture?.updateLivePopOutMask(
                        layerId = activeLayer.id,
                        edgeOffsetPx = liveOffset.coerceIn(-40f, 40f)
                    )
                },
                onCommit = { committedOffset ->
                    transientGesture?.clearLivePopOutMask()
                    onIntent(
                        WorkspaceIntent.UpdatePopOutMaskParams(
                            edgeOffsetPx = committedOffset.coerceIn(-40f, 40f),
                            commitUndo = true
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun PopOutMaskEmptyState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBackground)
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 18.dp)
            .testTag("popout_mask_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Layers,
            contentDescription = "No mask layer below",
            tint = TextMuted,
            modifier = Modifier.size(26.dp)
        )
        Text(
            text = "Place a shape or mask layer directly below this layer to clip sides",
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PopOutEdgeSelectorDiagram(
    targetMaskName: String,
    edges: PopOutMaskEdges,
    onToggleEdge: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBackground)
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // TOP edge pill bar (48dp accessible hit target)
        PopOutEdgePillButton(
            label = "TOP",
            active = edges.top,
            isVertical = false,
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .height(48.dp)
                .testTag("popout_edge_top"),
            onClick = { onToggleEdge("top") }
        )

        // Middle row: LEFT pill + centered mini mask shape preview + RIGHT pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PopOutEdgePillButton(
                label = "LEFT",
                active = edges.left,
                isVertical = true,
                modifier = Modifier
                    .width(56.dp)
                    .height(74.dp)
                    .testTag("popout_edge_left"),
                onClick = { onToggleEdge("left") }
            )

            // Centered mini card representing the below mask shape with active lime edges vs dashed pop-out edges
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(74.dp)
                    .padding(horizontal = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pad = 4.dp.toPx()
                    val left = pad
                    val top = pad
                    val right = size.width - pad
                    val bottom = size.height - pad
                    val cornerR = 10.dp.toPx()

                    drawRoundRect(
                        color = CardSurfaceElevated,
                        topLeft = Offset(left, top),
                        size = Size(right - left, bottom - top),
                        cornerRadius = CornerRadius(cornerR, cornerR)
                    )

                    val activeStroke = 2.5.dp.toPx()
                    val dashedStroke = 1.25.dp.toPx()
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f), 0f)
                    val inset = cornerR * 0.65f

                    // Top segment
                    drawLine(
                        color = if (edges.top) ZenithEmerald else TextMuted.copy(alpha = 0.45f),
                        start = Offset(left + inset, top),
                        end = Offset(right - inset, top),
                        strokeWidth = if (edges.top) activeStroke else dashedStroke,
                        cap = StrokeCap.Round,
                        pathEffect = if (edges.top) null else dashEffect
                    )
                    // Bottom segment
                    drawLine(
                        color = if (edges.bottom) ZenithEmerald else TextMuted.copy(alpha = 0.45f),
                        start = Offset(left + inset, bottom),
                        end = Offset(right - inset, bottom),
                        strokeWidth = if (edges.bottom) activeStroke else dashedStroke,
                        cap = StrokeCap.Round,
                        pathEffect = if (edges.bottom) null else dashEffect
                    )
                    // Left segment
                    drawLine(
                        color = if (edges.left) ZenithEmerald else TextMuted.copy(alpha = 0.45f),
                        start = Offset(left, top + inset),
                        end = Offset(left, bottom - inset),
                        strokeWidth = if (edges.left) activeStroke else dashedStroke,
                        cap = StrokeCap.Round,
                        pathEffect = if (edges.left) null else dashEffect
                    )
                    // Right segment
                    drawLine(
                        color = if (edges.right) ZenithEmerald else TextMuted.copy(alpha = 0.45f),
                        start = Offset(right, top + inset),
                        end = Offset(right, bottom - inset),
                        strokeWidth = if (edges.right) activeStroke else dashedStroke,
                        cap = StrokeCap.Round,
                        pathEffect = if (edges.right) null else dashEffect
                    )
                }

                Column(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = targetMaskName,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (edges.anyEnabled) "MASK SHAPE" else "POP-OUT",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp,
                        color = if (edges.anyEnabled) ZenithEmerald else TextMuted
                    )
                }
            }

            PopOutEdgePillButton(
                label = "RIGHT",
                active = edges.right,
                isVertical = true,
                modifier = Modifier
                    .width(56.dp)
                    .height(74.dp)
                    .testTag("popout_edge_right"),
                onClick = { onToggleEdge("right") }
            )
        }

        // BOTTOM edge pill bar (48dp accessible hit target)
        PopOutEdgePillButton(
            label = "BOTTOM",
            active = edges.bottom,
            isVertical = false,
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .height(48.dp)
                .testTag("popout_edge_bottom"),
            onClick = { onToggleEdge("bottom") }
        )
    }
}

@Composable
private fun PopOutEdgePillButton(
    label: String,
    active: Boolean,
    isVertical: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val pillShape = RoundedCornerShape(8.dp)
    val dashColor = TextMuted.copy(alpha = 0.55f)
    val activeFill = ZenithEmerald.copy(alpha = 0.18f)

    Box(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = if (isVertical) 4.dp else 7.dp, horizontal = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(pillShape)
                .background(if (active) activeFill else CardSurface)
                .then(
                    if (active) {
                        Modifier.border(1.5.dp, ZenithEmerald, pillShape)
                    } else {
                        Modifier.drawBehind {
                            val strokePx = 1.25.dp.toPx()
                            val cornerPx = 8.dp.toPx()
                            drawRoundRect(
                                color = dashColor,
                                topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                                size = Size(size.width - strokePx, size.height - strokePx),
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
                                style = Stroke(
                                    width = strokePx,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                                )
                            )
                        }
                    }
                )
                .padding(horizontal = 4.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isVertical) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (active) {
                        Icon(
                            imageVector = Icons.Default.ContentCut,
                            contentDescription = "$label edge clipped",
                            tint = ZenithEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = label,
                        fontSize = 9.sp,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                        color = if (active) ZenithEmerald else TextSecondary,
                        maxLines = 1
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (active) {
                        Icon(
                            imageVector = Icons.Default.ContentCut,
                            contentDescription = "$label edge clipped",
                            tint = ZenithEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = label,
                        fontSize = 9.5.sp,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        letterSpacing = 0.5.sp,
                        color = if (active) ZenithEmerald else TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PopOutPresetChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (active) ZenithEmerald else CardSurface)
                .border(
                    width = 1.dp,
                    color = if (active) ZenithEmerald else HairlineBorder,
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (active) ObsidianBackground else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
