package com.zenith.studio.presentation.tools.pen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PanToolAlt
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.BezierBooleanMode
import com.zenith.studio.data.models.BezierContour
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.BezierSubTarget
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

import androidx.compose.ui.graphics.toArgb

private val AlightNodeGreen: Color
    get() = ZenithEmerald

@Composable
fun BezierStudioSheet(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val active = state.document.activeLayer
    val isBezierLayer = active?.kind == LayerKind.BEZIER
    val isImageLayer = active?.kind == LayerKind.IMAGE || active?.kind == LayerKind.BRUSH
    val contours = remember(active?.bezierContours, active?.bezierNodes, active?.isPathClosed, isBezierLayer) {
        if (isBezierLayer && active != null) active.effectiveContours() else emptyList()
    }
    val activeContourIdx = (active?.activeBezierContourIndex ?: 0).coerceIn(0, (contours.size - 1).coerceAtLeast(0))
    val activeContour = contours.getOrNull(activeContourIdx)
    val nodes = remember(active?.bezierNodes, isBezierLayer) {
        if (isBezierLayer) {
            active?.bezierNodes?.filterNot { it.isContourBreakSentinel() }.orEmpty()
        } else {
            emptyList()
        }
    }
    val isClosed = activeContour?.closed ?: (active?.isPathClosed ?: true)
    val isFilled = active?.isPathFilled ?: true
    val strokeThickness = active?.strokeThickness ?: 0f
    val isStrokeEnabled = strokeThickness > 0.5f || !isFilled
    val isNodesLocked = state.isBezierNodesLocked
    val selectedIdx = state.selectedBezierNodeIndex.coerceIn(0, (nodes.size - 1).coerceAtLeast(0))
    val selectedNode = nodes.getOrNull(selectedIdx)
    val activeSubTarget = if (!isBezierLayer || nodes.isEmpty()) {
        if (state.activeBezierSubTarget == BezierSubTarget.ADD_START) BezierSubTarget.ADD_START else BezierSubTarget.ADD_END
    } else {
        state.activeBezierSubTarget
    }

    var showVectorizerCard by remember { mutableStateOf(false) }
    var showCurveParamsPopup by remember { mutableStateOf(false) }
    var traceMode by remember { mutableIntStateOf(0) }
    var traceThreshold by remember { mutableIntStateOf(128) }
    var traceEpsilon by remember { mutableFloatStateOf(2.2f) }
    var traceInvert by remember { mutableStateOf(false) }

    // Ensure crosshair is initialized when entering Pen Studio with 0 nodes or no Bezier layer
    LaunchedEffect(isBezierLayer, nodes.size) {
        if ((!isBezierLayer || nodes.isEmpty()) &&
            state.activeBezierSubTarget != BezierSubTarget.ADD_START &&
            state.activeBezierSubTarget != BezierSubTarget.ADD_END
        ) {
            onIntent(
                WorkspaceIntent.SelectBezierSubTarget(
                    index = 0,
                    subTarget = BezierSubTarget.ADD_END
                )
            )
        }
    }

    val currentZoom by rememberUpdatedState(state.viewport.zoom.coerceAtLeast(0.15f))
    val currentOnIntent by rememberUpdatedState(onIntent)

    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianBackground)
            .border(width = borderW, color = HairlineBorder)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("sheet_bezier_studio")
    ) {
        // Header Row: Title, Node Count, Vectorize Image, Lock, Close
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Timeline,
                    contentDescription = null,
                    tint = AlightNodeGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "EDIT POINTS",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (contours.size > 1) {
                            "C${activeContourIdx + 1}/${contours.size} • ${nodes.size} pts"
                        } else {
                            "${nodes.size} pts"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = AlightNodeGreen,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isImageLayer) {
                    Row(
                        modifier = Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (showVectorizerCard) ElectricCyan else CardSurface)
                            .border(borderW, if (showVectorizerCard) ElectricCyan else HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable { showVectorizerCard = !showVectorizerCard }
                            .padding(horizontal = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoFixHigh,
                            contentDescription = "Vectorize PNG",
                            tint = if (showVectorizerCard) ObsidianBackground else ElectricCyan,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "TRACE",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (showVectorizerCard) ObsidianBackground else ElectricCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Lock / Unlock Nodes
                Row(
                    modifier = Modifier
                        .height(26.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isNodesLocked) CoralDanger else CardSurface)
                        .border(borderW, if (isNodesLocked) CoralDanger else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.ToggleBezierNodesLocked) }
                        .padding(horizontal = 7.dp)
                        .testTag("btn_lock_bezier_nodes"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isNodesLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = "Lock Nodes",
                        tint = if (isNodesLocked) Color.White else TextSecondary,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = if (isNodesLocked) "LOCKED" else "LOCK",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isNodesLocked) Color.White else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp
                    )
                }

                IconButton(
                    onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) },
                    modifier = Modifier
                        .size(26.dp)
                        .testTag("btn_close_bezier_studio")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Edit Points",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Row 2: Fill Toggle + Live Fill Swatch Pill (Solid / Gradient / Pattern) + Stroke Toggle & Width + Path Closed Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Prominent [ Fill: ON / OFF ] Toggle Button
            val fillEnabled = isFilled && (active?.fill?.mode != FillMode.NONE)
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(if (fillEnabled) ZenithEmerald else CardSurface)
                    .border(borderW, if (fillEnabled) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable {
                        val nextFill = !fillEnabled
                        onIntent(WorkspaceIntent.ToggleBezierPathFilled(nextFill))
                        if (nextFill && active?.fill?.mode == FillMode.NONE) {
                            onIntent(WorkspaceIntent.UpdateFillStyle(mode = FillMode.SOLID))
                        }
                    }
                    .padding(horizontal = 9.dp)
                    .testTag("btn_bezier_toggle_fill"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.FormatColorFill,
                    contentDescription = "Toggle Fill",
                    tint = if (fillEnabled) ObsidianBackground else TextSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (fillEnabled) "FILL: ON" else "FILL: OFF",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (fillEnabled) ObsidianBackground else TextSecondary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 10.sp
                )
            }

            // 2. Live Fill Color / Gradient / Texture Swatch Pill -> Opens Color & Fill Designer
            val defaultThemeArgb = ZenithEmerald.toArgb().toLong() and 0xFFFFFFFFL
            val fillBrush = remember(active?.fill, defaultThemeArgb) {
                val f = active?.fill
                if (f != null && f.mode == FillMode.GRADIENT && f.stops.size >= 2) {
                    Brush.linearGradient(f.stops.map { Color(it.colorArgb.toInt()) })
                } else {
                    val col = Color((f?.solidColorArgb ?: defaultThemeArgb).toInt())
                    Brush.linearGradient(listOf(col, col))
                }
            }
            val fillLabel = when {
                active?.shapeTexture?.enabled == true && active.shapeTexture.assetUri.isNotBlank() -> "TEXTURE"
                active?.fill?.mode == FillMode.GRADIENT -> "GRADIENT"
                else -> {
                    val rgb = (active?.fill?.solidColorArgb ?: defaultThemeArgb) and 0xFFFFFFL
                    String.format("#%06X", rgb)
                }
            }
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurface)
                    .border(borderW, ZenithEmerald.copy(alpha = 0.65f), RoundedCornerShape(btnRadius))
                    .clickable {
                        if (!fillEnabled) {
                            onIntent(WorkspaceIntent.ToggleBezierPathFilled(true))
                            if (active?.fill?.mode == FillMode.NONE) {
                                onIntent(WorkspaceIntent.UpdateFillStyle(mode = FillMode.SOLID))
                            }
                        }
                        onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.COLOR_FILL))
                    }
                    .padding(horizontal = 8.dp)
                    .testTag("btn_bezier_open_fill_designer"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(fillBrush)
                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = fillLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                )
            }

            // 3. Independent [ Stroke: ON / OFF ] Toggle + Compact Width Stepper
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(if (isStrokeEnabled) ElectricCyan.copy(alpha = 0.18f) else CardSurface)
                    .border(borderW, if (isStrokeEnabled) ElectricCyan else HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable {
                        val nextW = if (strokeThickness > 0.5f) 0f else 5f
                        if (nextW == 0f && !fillEnabled) {
                            onIntent(WorkspaceIntent.ToggleBezierPathFilled(true))
                        }
                        onIntent(WorkspaceIntent.UpdateShapeParameters(strokeThickness = nextW))
                    }
                    .padding(horizontal = 8.dp)
                    .testTag("btn_bezier_toggle_stroke"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.BorderOuter,
                    contentDescription = "Toggle Stroke",
                    tint = if (isStrokeEnabled) ElectricCyan else TextSecondary,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isStrokeEnabled) "STROKE ${strokeThickness.coerceAtLeast(1f).roundToInt()}px" else "STROKE: OFF",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isStrokeEnabled) ElectricCyan else TextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                )
            }

            if (isStrokeEnabled) {
                Row(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clickable {
                                val nextW = (strokeThickness.coerceAtLeast(4f) - 2f).coerceAtLeast(1f)
                                onIntent(WorkspaceIntent.UpdateShapeParameters(strokeThickness = nextW))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Decrease Stroke", tint = TextPrimary, modifier = Modifier.size(12.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clickable {
                                val nextW = (strokeThickness.coerceAtLeast(2f) + 2f).coerceAtMost(60f)
                                onIntent(WorkspaceIntent.UpdateShapeParameters(strokeThickness = nextW))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Increase Stroke", tint = TextPrimary, modifier = Modifier.size(12.dp))
                    }
                }
            }

            // 4. Close / Open Path Toggle
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(if (isClosed) AlightNodeGreen.copy(alpha = 0.16f) else CardSurface)
                    .border(borderW, if (isClosed) AlightNodeGreen else HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable { onIntent(WorkspaceIntent.ToggleBezierPathClosed(!isClosed)) }
                    .padding(horizontal = 8.dp)
                    .testTag("btn_bezier_toggle_closed"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isClosed) "CLOSED" else "OPEN",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isClosed) AlightNodeGreen else TextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                )
            }
        }

        if (showVectorizerCard && isImageLayer) {
            Spacer(modifier = Modifier.height(6.dp))
            ImageToVectorInlineCard(
                traceMode = traceMode,
                onTraceModeChange = { traceMode = it },
                threshold = traceThreshold,
                onThresholdChange = { traceThreshold = it },
                epsilon = traceEpsilon,
                onEpsilonChange = { traceEpsilon = it },
                invert = traceInvert,
                onInvertChange = { traceInvert = it },
                onConvertNow = {
                    val modeEnum = when (traceMode) {
                        1 -> com.zenith.studio.domain.geometry.VectorTraceMode.LUMINANCE
                        2 -> com.zenith.studio.domain.geometry.VectorTraceMode.EDGE_CONTOURS
                        else -> com.zenith.studio.domain.geometry.VectorTraceMode.ALPHA_CUTOUT
                    }
                    onIntent(
                        WorkspaceIntent.TraceActiveLayerToVector(
                            traceMode = modeEnum,
                            threshold = traceThreshold,
                            epsilon = traceEpsilon,
                            invert = traceInvert
                        )
                    )
                    showVectorizerCard = false
                }
            )
        }

        // Contours Popover Card (when opened from Left Action Column [Contours] icon)
        if (state.isBezierContoursPopoverOpen) {
            Spacer(modifier = Modifier.height(6.dp))
            BezierContoursPopoverCard(
                contours = contours,
                activeContourIndex = activeContourIdx,
                onSelectContour = { idx -> onIntent(WorkspaceIntent.SelectBezierContour(idx)) },
                onAddContour = { mode -> onIntent(WorkspaceIntent.AddBezierContour(mode)) },
                onSetBooleanMode = { mode -> onIntent(WorkspaceIntent.SetActiveBezierContourBooleanMode(mode)) },
                onDuplicateContour = { onIntent(WorkspaceIntent.DuplicateActiveBezierContour) },
                onDeleteContour = { onIntent(WorkspaceIntent.DeleteActiveBezierContour) },
                onClose = { onIntent(WorkspaceIntent.SetBezierContoursPopoverOpen(false)) }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // =========================================================================
        // ALIGHT MOTION 3-ZONE VECTOR CONTROLLER (Expanded 236.dp Height!)
        // Zone A: Left Vertical Action Column (48.dp)
        // Zone B: Center Indirect Precision Touchpad (Expanded, Clutter-Free)
        // Zone C: Right Vertical Node, Segment & Handle Spine Selector (54.dp)
        // =========================================================================
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(236.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // ZONE A: Left Vertical Tool Column (48.dp wide)
            val handleMode = selectedNode?.effectiveHandleMode() ?: "corner"
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(CardSurface)
                    .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. Contours / Sub-Paths Popover Button
                LeftActionIconButton(
                    icon = Icons.Default.Layers,
                    label = if (contours.size > 1) "C${contours.size}" else "PATH",
                    active = state.isBezierContoursPopoverOpen || contours.size > 1,
                    accentColor = ElectricCyan,
                    testTag = "btn_bezier_contours_popover"
                ) {
                    onIntent(WorkspaceIntent.SetBezierContoursPopoverOpen(!state.isBezierContoursPopoverOpen))
                }

                // 2. Curve Mode / Floating Curve Parameters Popup Toggle (CUSP / SMTH / SHRP)
                val modeLabel = when (handleMode) {
                    "unlinked" -> "CUSP"
                    "smooth" -> "SMTH"
                    else -> "SHRP"
                }
                LeftActionIconButton(
                    icon = Icons.Default.Timeline,
                    label = modeLabel,
                    active = showCurveParamsPopup || handleMode != "corner",
                    accentColor = AlightNodeGreen,
                    testTag = "btn_bezier_cycle_handle_mode"
                ) {
                    onIntent(WorkspaceIntent.CycleActiveBezierNodeHandleMode)
                    showCurveParamsPopup = !showCurveParamsPopup
                }

                // 3. Insert Point (+o+) on Active Segment
                LeftActionIconButton(
                    icon = Icons.Default.Add,
                    label = "+PT",
                    active = false,
                    accentColor = AlightNodeGreen,
                    testTag = "btn_bezier_insert_segment_point"
                ) {
                    onIntent(WorkspaceIntent.InsertBezierPointOnActiveSegment)
                }

                // 4. Delete Point (-o-)
                LeftActionIconButton(
                    icon = Icons.Default.Remove,
                    label = "-PT",
                    active = false,
                    accentColor = CoralDanger,
                    testTag = "btn_bezier_delete_active_point"
                ) {
                    onIntent(WorkspaceIntent.DeleteActiveBezierPoint)
                }

                // 5. Straighten Active Segment / All Corners
                LeftActionIconButton(
                    icon = Icons.Default.LinearScale,
                    label = "FLAT",
                    active = false,
                    accentColor = ElectricCyan,
                    testTag = "btn_bezier_straighten_segment"
                ) {
                    onIntent(WorkspaceIntent.StraightenSelectedBezierSegment)
                }
            }

            // ZONE B: Center Indirect Precision Touchpad (Clutter-Free + Floating Curve Params Popup)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(CardSurface)
                    .border(
                        width = borderW,
                        color = if (borderW <= 0.dp) {
                            Color.Transparent
                        } else if (activeSubTarget == BezierSubTarget.ADD_START || activeSubTarget == BezierSubTarget.ADD_END || activeSubTarget == BezierSubTarget.SEGMENT) {
                            AlightNodeGreen.copy(alpha = 0.7f)
                        } else {
                            HairlineBorder
                        },
                        shape = RoundedCornerShape(cardRadius)
                    )
                    .pointerInput(isNodesLocked) {
                        if (isNodesLocked) return@pointerInput
                        detectTapGestures(
                            onTap = {
                                currentOnIntent(WorkspaceIntent.TouchpadTapPlaceBezierPoint)
                            }
                        )
                    }
                    .pointerInput(isNodesLocked) {
                        if (isNodesLocked) return@pointerInput
                        detectDragGestures(
                            onDragStart = {
                                currentOnIntent(WorkspaceIntent.SetInteracting(true))
                            },
                            onDragEnd = {
                                currentOnIntent(WorkspaceIntent.SetInteracting(false))
                            },
                            onDragCancel = {
                                currentOnIntent(WorkspaceIntent.SetInteracting(false))
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val sensitivity = 1.15f / currentZoom
                                currentOnIntent(
                                    WorkspaceIntent.TouchpadMoveBezierDelta(
                                        dxArtboard = dragAmount.x * sensitivity,
                                        dyArtboard = dragAmount.y * sensitivity
                                    )
                                )
                            }
                        )
                    }
                    .testTag("bezier_precision_touchpad")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 26.dp.toPx()
                    val gridCol = Color.White.copy(alpha = 0.05f)
                    var gx = step
                    while (gx < size.width) {
                        drawLine(gridCol, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                        gx += step
                    }
                    var gy = step
                    while (gy < size.height) {
                        drawLine(gridCol, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                        gy += step
                    }
                    // Subtle corner brackets
                    val pad = 10.dp.toPx()
                    val bLen = 14.dp.toPx()
                    val bracketCol = AlightNodeGreen.copy(alpha = 0.28f)
                    // Top-left bracket
                    drawLine(bracketCol, Offset(pad, pad), Offset(pad + bLen, pad), strokeWidth = 1.5f)
                    drawLine(bracketCol, Offset(pad, pad), Offset(pad, pad + bLen), strokeWidth = 1.5f)
                    // Top-right bracket
                    drawLine(bracketCol, Offset(size.width - pad, pad), Offset(size.width - pad - bLen, pad), strokeWidth = 1.5f)
                    drawLine(bracketCol, Offset(size.width - pad, pad), Offset(size.width - pad, pad + bLen), strokeWidth = 1.5f)
                    // Bottom-left bracket
                    drawLine(bracketCol, Offset(pad, size.height - pad), Offset(pad + bLen, size.height - pad), strokeWidth = 1.5f)
                    drawLine(bracketCol, Offset(pad, size.height - pad), Offset(pad, size.height - pad - bLen), strokeWidth = 1.5f)
                    // Bottom-right bracket
                    drawLine(bracketCol, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - bLen, size.height - pad), strokeWidth = 1.5f)
                    drawLine(bracketCol, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - bLen), strokeWidth = 1.5f)

                    // Center reference reticle
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val arm = 16.dp.toPx()
                    drawCircle(
                        color = AlightNodeGreen.copy(alpha = 0.14f),
                        radius = arm * 1.4f,
                        center = Offset(cx, cy)
                    )
                    drawLine(
                        color = AlightNodeGreen.copy(alpha = 0.38f),
                        start = Offset(cx - arm, cy),
                        end = Offset(cx + arm, cy),
                        strokeWidth = 1.5f
                    )
                    drawLine(
                        color = AlightNodeGreen.copy(alpha = 0.38f),
                        start = Offset(cx, cy - arm),
                        end = Offset(cx, cy + arm),
                        strokeWidth = 1.5f
                    )
                }

                // Floating Curve Parameters Popup (Curve Length %, Curve Angle °, Link Both Handles)
                if (showCurveParamsPopup) {
                    val activeCurvePct = ((active?.bezierCurveAmount ?: 0f) * 100f).coerceIn(0f, 250f)
                    val activeAngleDeg = remember(selectedNode, activeSubTarget, active?.bezierCurveAngle) {
                        val n = selectedNode
                        if (n != null) {
                            val vec = if (activeSubTarget == BezierSubTarget.HANDLE_IN) {
                                Offset(n.controlIn.x - n.point.x, n.controlIn.y - n.point.y)
                            } else {
                                Offset(n.controlOut.x - n.point.x, n.controlOut.y - n.point.y)
                            }
                            if (hypot(vec.x, vec.y) > 0.5f) {
                                Math.toDegrees(atan2(vec.y.toDouble(), vec.x.toDouble())).toFloat()
                            } else {
                                active?.bezierCurveAngle ?: 0f
                            }
                        } else {
                            active?.bezierCurveAngle ?: 0f
                        }
                    }
                    BezierCurveParametersPopup(
                        handleMode = handleMode,
                        curveLengthPct = activeCurvePct,
                        curveAngleDeg = activeAngleDeg,
                        onSelectHandleMode = { modeStr ->
                            onIntent(WorkspaceIntent.SetSelectedBezierNodeHandleMode(modeStr))
                        },
                        onCurveLengthChange = { pct ->
                            onIntent(
                                WorkspaceIntent.UpdateBezierCurvature(
                                    curveAmount = (pct / 100f).coerceIn(0f, 2.5f),
                                    handlesLinked = handleMode == "smooth",
                                    isSmooth = true
                                )
                            )
                        },
                        onCurveAngleChange = { deg ->
                            onIntent(
                                WorkspaceIntent.UpdateBezierCurvature(
                                    curveAngle = deg.coerceIn(-180f, 180f),
                                    handlesLinked = handleMode == "smooth",
                                    isSmooth = true
                                )
                            )
                        },
                        onClose = { showCurveParamsPopup = false },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(6.dp)
                    )
                }
            }

            // ZONE C: Right Vertical Node, Segment & Handle Spine Selector (54.dp wide)
            RightVerticalNodeSpine(
                nodes = nodes,
                isClosed = isClosed,
                selectedNodeIndex = selectedIdx,
                activeSubTarget = activeSubTarget,
                onSelectSubTarget = { nodeIdx, subTarget ->
                    onIntent(
                        WorkspaceIntent.SelectBezierSubTarget(
                            index = nodeIdx,
                            subTarget = subTarget
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun BezierCurveParametersPopup(
    handleMode: String,
    curveLengthPct: Float,
    curveAngleDeg: Float,
    onSelectHandleMode: (String) -> Unit,
    onCurveLengthChange: (Float) -> Unit,
    onCurveAngleChange: (Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp

    Column(
        modifier = modifier
            .fillMaxWidth(0.95f)
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface.copy(alpha = 0.96f))
            .border(
                width = borderW,
                color = if (borderW <= 0.dp) Color.Transparent else AlightNodeGreen.copy(alpha = 0.75f),
                shape = RoundedCornerShape(cardRadius)
            )
            .clickable(enabled = true, onClick = {}) // Prevent tap fallthrough to touchpad
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("popup_bezier_curve_params"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CURVE HANDLES & TANGENT",
                style = MaterialTheme.typography.labelSmall,
                color = AlightNodeGreen,
                fontWeight = FontWeight.ExtraBold
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(22.dp)
                    .testTag("btn_close_curve_params_popup")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Curve Popup",
                    tint = TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        // 1. 3-Way Handle Link Mode Toggle: Linked (Both) / Unlinked (Single) / Sharp (0)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val modes = listOf(
                Triple("smooth", "SMOOTH", "Linked (Both)"),
                Triple("unlinked", "UNLINKED", "Unlinked (1)"),
                Triple("corner", "CORNER", "Sharp (0)")
            )
            modes.forEach { (key, intentVal, title) ->
                val selected = handleMode == key
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(26.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (selected) AlightNodeGreen else CardSurfaceElevated)
                        .border(borderW, if (selected) AlightNodeGreen else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onSelectHandleMode(intentVal) }
                        .testTag("btn_curve_mode_$key"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        maxLines = 1
                    )
                }
            }
        }

        // 2. Curve Length / Amount (%) Slider (0% to 250%)
        PrecisionJogWheel(
            label = "Curve Length",
            value = curveLengthPct,
            valueRange = 0f..250f,
            step = 1f,
            unitSuffix = "%",
            onValueChange = onCurveLengthChange
        )

        // 3. Curve Angle (°) Slider (-180° to +180°)
        PrecisionJogWheel(
            label = "Curve Angle",
            value = curveAngleDeg,
            valueRange = -180f..180f,
            step = 1f,
            unitSuffix = "°",
            onValueChange = onCurveAngleChange
        )
    }
}

@Composable
private fun LeftActionIconButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val bg = if (active) accentColor.copy(alpha = 0.20f) else Color.Transparent
    val tint = if (active) accentColor else TextPrimary
    Column(
        modifier = Modifier
            .width(42.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(bg)
            .clickable(onClick = onClick)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun RightVerticalNodeSpine(
    nodes: List<BezierNode>,
    isClosed: Boolean,
    selectedNodeIndex: Int,
    activeSubTarget: BezierSubTarget,
    onSelectSubTarget: (Int, BezierSubTarget) -> Unit
) {
    val scrollState = rememberScrollState()
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp

    Column(
        modifier = Modifier
            .width(54.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface)
            .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
            .verticalScroll(scrollState)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top slot: Add Point at Start (+) or Close Loop
        val isAddStartActive = activeSubTarget == BezierSubTarget.ADD_START
        SpineAddOrLoopSlot(
            isLoopSlot = isClosed && nodes.size >= 3,
            active = isAddStartActive,
            testTag = "spine_slot_add_start"
        ) {
            onSelectSubTarget(0, BezierSubTarget.ADD_START)
        }

        if (nodes.isNotEmpty()) {
            SpineVerticalConnectorLine(short = true)
        }

        // Each Node + optional Handle In / Handle Out Square Boxes + Interactive Segment Connector Bar between nodes
        nodes.forEachIndexed { idx, node ->
            val isNodeSelected = idx == selectedNodeIndex
            val mode = node.effectiveHandleMode()
            val showHandles = mode != "corner"

            if (showHandles) {
                val isInActive = isNodeSelected && activeSubTarget == BezierSubTarget.HANDLE_IN
                SpineHandleSquareSlot(
                    active = isInActive,
                    label = "IN",
                    testTag = "spine_node_${idx}_handle_in"
                ) {
                    onSelectSubTarget(idx, BezierSubTarget.HANDLE_IN)
                }
                SpineVerticalConnectorLine(short = true)
            }

            val isAnchorActive = isNodeSelected && activeSubTarget == BezierSubTarget.ANCHOR
            SpineAnchorCircleSlot(
                nodeNumber = idx + 1,
                active = isAnchorActive,
                isSelectedNode = isNodeSelected,
                testTag = "spine_node_${idx}_anchor"
            ) {
                onSelectSubTarget(idx, BezierSubTarget.ANCHOR)
            }

            if (showHandles) {
                SpineVerticalConnectorLine(short = true)
                val isOutActive = isNodeSelected && activeSubTarget == BezierSubTarget.HANDLE_OUT
                SpineHandleSquareSlot(
                    active = isOutActive,
                    label = "OUT",
                    testTag = "spine_node_${idx}_handle_out"
                ) {
                    onSelectSubTarget(idx, BezierSubTarget.HANDLE_OUT)
                }
            }

            // Interactive Segment Connector Bar (`|`) between Node[idx] and Node[idx + 1] (or closing segment)
            val hasOutgoingSegment = idx < nodes.lastIndex || (isClosed && nodes.size >= 2)
            if (hasOutgoingSegment) {
                val isSegmentActive = isNodeSelected && activeSubTarget == BezierSubTarget.SEGMENT
                SpineSegmentConnectorSlot(
                    active = isSegmentActive,
                    testTag = "spine_segment_$idx"
                ) {
                    onSelectSubTarget(idx, BezierSubTarget.SEGMENT)
                }
            } else {
                SpineVerticalConnectorLine(short = true)
            }
        }

        // Bottom slot: Add Point at End (+)
        val isAddEndActive = activeSubTarget == BezierSubTarget.ADD_END
        SpineAddOrLoopSlot(
            isLoopSlot = false,
            active = isAddEndActive,
            testTag = "spine_slot_add_end"
        ) {
            onSelectSubTarget((nodes.size - 1).coerceAtLeast(0), BezierSubTarget.ADD_END)
        }
    }
}

@Composable
private fun SpineVerticalConnectorLine(short: Boolean = false) {
    Box(
        modifier = Modifier
            .width(2.dp)
            .height(if (short) 5.dp else 10.dp)
            .background(Color.White.copy(alpha = 0.25f))
    )
}

@Composable
private fun SpineSegmentConnectorSlot(
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(38.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) AlightNodeGreen.copy(alpha = 0.20f) else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(if (active) 5.dp else 3.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (active) AlightNodeGreen else Color.White.copy(alpha = 0.35f))
        )
    }
}

@Composable
private fun SpineAddOrLoopSlot(
    isLoopSlot: Boolean,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(if (active) AlightNodeGreen else CardSurfaceElevated)
            .border(
                width = borderW,
                color = if (borderW <= 0.dp) Color.Transparent else if (active) Color.White else AlightNodeGreen.copy(alpha = 0.75f),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isLoopSlot && !active) Icons.Default.RadioButtonChecked else Icons.Default.Add,
            contentDescription = "Add Point",
            tint = if (active) ObsidianBackground else AlightNodeGreen,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun SpineAnchorCircleSlot(
    nodeNumber: Int,
    active: Boolean,
    isSelectedNode: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(
                when {
                    active -> AlightNodeGreen
                    isSelectedNode -> AlightNodeGreen.copy(alpha = 0.22f)
                    else -> CardSurfaceElevated
                }
            )
            .border(
                width = borderW,
                color = if (borderW <= 0.dp) Color.Transparent else if (active) Color.White else if (isSelectedNode) AlightNodeGreen else HairlineBorder,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = nodeNumber.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = if (active) ObsidianBackground else TextPrimary,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun SpineHandleSquareSlot(
    active: Boolean,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.coerceAtMost(4).dp
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (active) AlightNodeGreen else CardSurfaceElevated)
            .border(
                width = borderW,
                color = if (borderW <= 0.dp) Color.Transparent else if (active) Color.White else AlightNodeGreen.copy(alpha = 0.85f),
                shape = RoundedCornerShape(btnRadius)
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.take(1),
            style = MaterialTheme.typography.labelSmall,
            color = if (active) ObsidianBackground else AlightNodeGreen,
            fontWeight = FontWeight.Bold,
            fontSize = 7.sp
        )
    }
}

@Composable
private fun BezierContoursPopoverCard(
    contours: List<BezierContour>,
    activeContourIndex: Int,
    onSelectContour: (Int) -> Unit,
    onAddContour: (BezierBooleanMode) -> Unit,
    onSetBooleanMode: (BezierBooleanMode) -> Unit,
    onDuplicateContour: () -> Unit,
    onDeleteContour: () -> Unit,
    onClose: () -> Unit
) {
    val activeContour = contours.getOrNull(activeContourIndex)
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface)
            .border(borderW, ElectricCyan.copy(alpha = 0.65f), RoundedCornerShape(cardRadius))
            .padding(8.dp)
            .testTag("bezier_contours_popover_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "MULTI-CONTOUR BOOLEAN CUTOUTS",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .height(24.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(AlightNodeGreen)
                        .clickable { onAddContour(BezierBooleanMode.SUBTRACT) }
                        .padding(horizontal = 8.dp)
                        .testTag("btn_add_cutout_contour"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = ObsidianBackground,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "+ ADD CUTOUT HOLE",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianBackground,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 9.sp
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Contours",
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Horizontal scrollable list of Contours with live mini preview
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            contours.forEachIndexed { idx, contour ->
                val selected = idx == activeContourIndex
                val modeBadge = when (contour.booleanMode) {
                    BezierBooleanMode.SUBTRACT -> "CUTOUT"
                    BezierBooleanMode.INTERSECT -> "MASK"
                    BezierBooleanMode.UNION -> "FILL"
                }
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (selected) ElectricCyan.copy(alpha = 0.18f) else CardSurfaceElevated)
                        .border(
                            width = borderW,
                            color = if (borderW <= 0.dp) Color.Transparent else if (selected) ElectricCyan else HairlineBorder,
                            shape = RoundedCornerShape(btnRadius)
                        )
                        .clickable { onSelectContour(idx) }
                        .padding(horizontal = 8.dp)
                        .testTag("contour_chip_$idx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ContourMiniThumbnail(contour = contour)
                    Column {
                        Text(
                            text = contour.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) ElectricCyan else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$modeBadge • ${contour.nodes.size} pts",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            fontSize = 8.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Boolean Mode Toggles + Duplicate + Delete for the selected Contour
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val currentMode = activeContour?.booleanMode ?: BezierBooleanMode.UNION
            BooleanModeChip(
                label = "UNION (FILL)",
                selected = currentMode == BezierBooleanMode.UNION,
                modifier = Modifier.weight(1f),
                onClick = { onSetBooleanMode(BezierBooleanMode.UNION) }
            )
            BooleanModeChip(
                label = "INTERSECT",
                selected = currentMode == BezierBooleanMode.INTERSECT,
                modifier = Modifier.weight(1f),
                onClick = { onSetBooleanMode(BezierBooleanMode.INTERSECT) }
            )
            BooleanModeChip(
                label = "SUBTRACT (HOLE)",
                selected = currentMode == BezierBooleanMode.SUBTRACT,
                modifier = Modifier.weight(1.2f),
                onClick = { onSetBooleanMode(BezierBooleanMode.SUBTRACT) }
            )
            IconButton(
                onClick = onDuplicateContour,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurfaceElevated)
                    .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Duplicate Contour",
                    tint = TextPrimary,
                    modifier = Modifier.size(13.dp)
                )
            }
            IconButton(
                onClick = onDeleteContour,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurfaceElevated)
                    .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete Contour",
                    tint = CoralDanger,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun ContourMiniThumbnail(contour: BezierContour) {
    Canvas(
        modifier = Modifier
            .size(20.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(ObsidianBackground)
    ) {
        val pts = contour.nodes
        if (pts.size < 2) return@Canvas
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (n in pts) {
            minX = minOf(minX, n.point.x)
            minY = minOf(minY, n.point.y)
            maxX = maxOf(maxX, n.point.x)
            maxY = maxOf(maxY, n.point.y)
        }
        val spanX = (maxX - minX).coerceAtLeast(1f)
        val spanY = (maxY - minY).coerceAtLeast(1f)
        val pad = 3f
        val availW = (size.width - pad * 2f).coerceAtLeast(1f)
        val availH = (size.height - pad * 2f).coerceAtLeast(1f)
        val path = Path()
        pts.forEachIndexed { idx, n ->
            val px = pad + ((n.point.x - minX) / spanX) * availW
            val py = pad + ((n.point.y - minY) / spanY) * availH
            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        if (contour.closed) path.close()
        val col = when (contour.booleanMode) {
            BezierBooleanMode.SUBTRACT -> CoralDanger
            BezierBooleanMode.INTERSECT -> ElectricCyan
            BezierBooleanMode.UNION -> AlightNodeGreen
        }
        drawPath(path, color = col, style = Stroke(width = 1.6f, cap = StrokeCap.Round))
    }
}

@Composable
private fun BooleanModeChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp
    Box(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (selected) ZenithEmerald else CardSurfaceElevated)
            .border(borderW, if (selected) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) ObsidianBackground else TextSecondary,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun ImageToVectorInlineCard(
    traceMode: Int,
    onTraceModeChange: (Int) -> Unit,
    threshold: Int,
    onThresholdChange: (Int) -> Unit,
    epsilon: Float,
    onEpsilonChange: (Float) -> Unit,
    invert: Boolean,
    onInvertChange: (Boolean) -> Unit,
    onConvertNow: () -> Unit
) {
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface)
            .border(borderW, ElectricCyan.copy(alpha = 0.6f), RoundedCornerShape(cardRadius))
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "AUTO-TRACE IMAGE TO EDITABLE BEZIER NODES",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .height(24.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ZenithEmerald)
                    .clickable(onClick = onConvertNow)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CONVERT NOW",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianBackground,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val modes = listOf(0 to "ALPHA", 1 to "LUMA", 2 to "CANNY")
            modes.forEach { (id, title) ->
                val sel = traceMode == id
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (sel) ZenithEmerald else CardSurfaceElevated)
                        .border(borderW, if (sel) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onTraceModeChange(id) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (sel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(24.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(if (invert) ElectricCyan else CardSurfaceElevated)
                    .border(borderW, if (invert) ElectricCyan else HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable { onInvertChange(!invert) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "INVERT",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (invert) ObsidianBackground else TextSecondary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
