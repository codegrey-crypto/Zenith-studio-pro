package com.zenith.studio.presentation.tools.inspector

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.domain.geometry.MoveInputView
import com.zenith.studio.domain.geometry.TransformOperationsEngine
import com.zenith.studio.domain.geometry.TransformSubMode
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure pivot-preserving scale calculation for both locked and unlocked aspect ratio scaling.
 * Keeps the opposite axis strictly invariant when [lockAspectRatio] is false and keeps
 * the active pivot world center `(posX + width * pivotX, posY + height * pivotY)` stationary
 * even on rotated layers.
 */
internal fun computeScaledTransformAroundPivot(
    start: TransformState,
    newWidth: Float? = null,
    newHeight: Float? = null,
    lockAspectRatio: Boolean = start.lockAspectRatio
): TransformState {
    val startW = start.width.coerceAtLeast(1f)
    val startH = start.height.coerceAtLeast(1f)
    val startRatio = (startW / startH).coerceAtLeast(0.05f)

    val resolvedW: Float
    val resolvedH: Float
    when {
        newWidth != null && newHeight == null -> {
            resolvedW = newWidth.coerceIn(16f, 4096f)
            resolvedH = if (lockAspectRatio) {
                (resolvedW / startRatio).coerceIn(16f, 4096f)
            } else {
                startH
            }
        }
        newHeight != null && newWidth == null -> {
            resolvedH = newHeight.coerceIn(16f, 4096f)
            resolvedW = if (lockAspectRatio) {
                (resolvedH * startRatio).coerceIn(16f, 4096f)
            } else {
                startW
            }
        }
        else -> {
            resolvedW = (newWidth ?: startW).coerceIn(16f, 4096f)
            resolvedH = (newHeight ?: startH).coerceIn(16f, 4096f)
        }
    }

    val pivotWorldX = start.posX + startW * start.pivotX
    val pivotWorldY = start.posY + startH * start.pivotY
    val nextPosX = pivotWorldX - resolvedW * start.pivotX
    val nextPosY = pivotWorldY - resolvedH * start.pivotY

    return start.copy(
        posX = nextPosX,
        posY = nextPosY,
        width = resolvedW,
        height = resolvedH
    )
}

/**
 * Modular Transform Inspector with Right-Side Vertical Sub-Tab Rail:
 * - Move: Precision Coordinate Bar (tappable X/Y + WxH + Pivot toggle), Dual-Control Workspace
 *   (`Split | Pad | Nudge` with Zero-Lag Touchpad + 4-Way Pixel Nudge D-Pad & 1/2/5/10/Custom px steps),
 *   Stretch to Canvas (`Stretch W`, `Stretch H`, `Stretch Full`), and Quick Align/Distribute.
 * - Rotate: Horizontal tick-ruler scrubber + -90° / 0° / +90° chips.
 * - Scale: Width & Height ruler scrubbers + Aspect Ratio Lock + Stretch W/H/Full & Fit/Fill.
 * - Skew: Skew X & Skew Y ruler scrubbers + Flip H / Flip V / Reset.
 */
@Composable
fun TransformModularPanel(
    activeLayer: LayerModel?,
    initialSubTab: String = "move",
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier,
    artboardWidthPx: Int = 1080,
    artboardHeightPx: Int = 1350
) {
    val subTabs = remember {
        listOf(
            VerticalSubTabItem("move", "Move", Icons.Default.OpenWith, "transform_tab_move"),
            VerticalSubTabItem("rotate", "Rotate", Icons.Default.RotateRight, "transform_tab_rotate"),
            VerticalSubTabItem("scale", "Scale", Icons.Default.AspectRatio, "transform_tab_scale"),
            VerticalSubTabItem("skew", "Skew", Icons.Default.Transform, "transform_tab_skew")
        )
    }

    var moveModeState by remember { mutableStateOf(TransformSubMode.Move()) }
    var subMode by remember {
        mutableStateOf<TransformSubMode>(
            when (initialSubTab) {
                "rotate" -> TransformSubMode.Rotate
                "scale" -> TransformSubMode.Scale
                "skew" -> TransformSubMode.Skew
                else -> moveModeState
            }
        )
    }
    var lastInitialSubTab by remember { mutableStateOf(initialSubTab) }
    if (initialSubTab != lastInitialSubTab) {
        lastInitialSubTab = initialSubTab
        subMode = when (initialSubTab) {
            "rotate" -> TransformSubMode.Rotate
            "scale" -> TransformSubMode.Scale
            "skew" -> TransformSubMode.Skew
            else -> moveModeState
        }
    }

    val activeTabId = when (subMode) {
        is TransformSubMode.Move -> "move"
        TransformSubMode.Rotate -> "rotate"
        TransformSubMode.Scale -> "scale"
        TransformSubMode.Skew -> "skew"
    }

    InspectorSubTabScaffold(
        title = "Transform",
        subtitle = activeLayer?.let { "${it.name} • ${artboardWidthPx}×${artboardHeightPx}" } ?: "No layer selected",
        subTabs = subTabs,
        activeSubTabId = activeTabId,
        onSelectSubTab = { tabId ->
            subMode = when (tabId) {
                "rotate" -> TransformSubMode.Rotate
                "scale" -> TransformSubMode.Scale
                "skew" -> TransformSubMode.Skew
                else -> moveModeState
            }
        },
        onBackToHub = { onIntent(WorkspaceIntent.BackToInspectorHub) },
        onClose = { onIntent(WorkspaceIntent.CollapseInspector) },
        modifier = modifier.testTag("transform_modular_panel")
    ) { tabId ->
        if (activeLayer == null) {
            Text(
                text = "Select a layer on the canvas to transform it.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(12.dp)
            )
            return@InspectorSubTabScaffold
        }

        when (tabId) {
            "move" -> TransformMoveSubTab(
                activeLayer = activeLayer,
                moveState = moveModeState,
                onMoveStateChange = { updated ->
                    moveModeState = updated
                    subMode = updated
                },
                onIntent = onIntent
            )
            "rotate" -> TransformRotateSubTab(activeLayer = activeLayer, onIntent = onIntent)
            "scale" -> TransformScaleSubTab(activeLayer = activeLayer, onIntent = onIntent)
            "skew" -> TransformSkewSubTab(activeLayer = activeLayer, onIntent = onIntent)
        }
    }
}

@Composable
private fun TransformMoveSubTab(
    activeLayer: LayerModel,
    moveState: TransformSubMode.Move,
    onMoveStateChange: (TransformSubMode.Move) -> Unit,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transient = LocalTransientGestureState.current
    val latestLayer by rememberUpdatedState(activeLayer)
    val latestStep by rememberUpdatedState(moveState.nudgeStepPx)
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    var pivotMode by remember { mutableStateOf(false) }

    // Direct numeric edit modals for X, Y, and Custom Nudge Step
    var editingAxis by remember { mutableStateOf<String?>(null) } // "X" or "Y"
    var axisDraft by remember { mutableStateOf("") }
    var showCustomStepDialog by remember { mutableStateOf(false) }
    var customStepText by remember(moveState.customStepDraft) { mutableStateOf(moveState.customStepDraft) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ROW 1 — Precision Coordinate Bar (Isolated micro-subscribed X / Y / W×H + Position/Pivot Toggle)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiveTransformCoordinatePill(
                prefix = "X",
                layerId = activeLayer.id,
                baseCoord = activeLayer.transform.posX,
                isXAxis = true,
                accent = ZenithEmerald,
                modifier = Modifier.weight(1f),
                testTag = "transform_coord_x_pill",
                onClickWithLiveValue = { currentVal ->
                    axisDraft = currentVal.toString()
                    editingAxis = "X"
                }
            )
            LiveTransformCoordinatePill(
                prefix = "Y",
                layerId = activeLayer.id,
                baseCoord = activeLayer.transform.posY,
                isXAxis = false,
                accent = ElectricCyan,
                modifier = Modifier.weight(1f),
                testTag = "transform_coord_y_pill",
                onClickWithLiveValue = { currentVal ->
                    axisDraft = currentVal.toString()
                    editingAxis = "Y"
                }
            )
            LiveTransformSizeReadoutBox(
                layerId = activeLayer.id,
                baseW = activeLayer.transform.width,
                baseH = activeLayer.transform.height,
                btnRadius = btnRadius
            )
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(if (pivotMode) ElectricCyan.copy(alpha = 0.2f) else CardSurface)
                    .border(1.dp, if (pivotMode) ElectricCyan else HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable { pivotMode = !pivotMode }
                    .padding(horizontal = 10.dp)
                    .testTag("transform_pivot_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (pivotMode) "PIVOT" else "POS",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (pivotMode) ElectricCyan else TextSecondary,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // ROW 2A — Input View Switcher (`Split | Pad | Nudge`)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(btnRadius))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MoveInputView.entries.forEach { viewMode ->
                val selected = moveState.inputView == viewMode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (selected) ZenithEmerald.copy(alpha = 0.18f) else Color.Transparent)
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) ZenithEmerald else Color.Transparent,
                            shape = RoundedCornerShape(btnRadius)
                        )
                        .clickable {
                            onMoveStateChange(moveState.copy(inputView = viewMode))
                        }
                        .testTag("transform_move_view_${viewMode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = viewMode.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) ZenithEmerald else TextSecondary,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                    )
                }
            }
        }

        // ROW 2B — Dual-Control Workspace (Zero-Lag Drag Touchpad + 4-Way Precision Pixel Nudge D-Pad)
        val showPad = moveState.inputView == MoveInputView.SPLIT || moveState.inputView == MoveInputView.PAD
        val showNudge = moveState.inputView == MoveInputView.SPLIT || moveState.inputView == MoveInputView.NUDGE

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showPad) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(148.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .pointerInput(activeLayer.id, pivotMode) {
                            detectTapGestures(
                                onDoubleTap = { pivotMode = !pivotMode }
                            )
                        }
                        .pointerInput(activeLayer.id, pivotMode) {
                            var accX = 0f
                            var accY = 0f
                            detectDragGestures(
                                onDragStart = {
                                    accX = 0f
                                    accY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    accX += dragAmount.x
                                    accY += dragAmount.y
                                    if (!pivotMode) {
                                        transient?.updateLayerDrag(latestLayer.id, accX, accY)
                                    }
                                },
                                onDragEnd = {
                                    transient?.clear()
                                    if (pivotMode) {
                                        val nextPx = (latestLayer.transform.pivotX + accX / latestLayer.transform.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        val nextPy = (latestLayer.transform.pivotY + accY / latestLayer.transform.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                                        onIntent(WorkspaceIntent.UpdateTransformFields(pivotX = nextPx, pivotY = nextPy))
                                    } else if (accX != 0f || accY != 0f) {
                                        onIntent(WorkspaceIntent.NudgeActiveLayer(accX, accY))
                                    }
                                },
                                onDragCancel = {
                                    transient?.clear()
                                }
                            )
                        }
                        .testTag("transform_move_touchpad"),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        drawLine(TextMuted.copy(alpha = 0.25f), Offset(cx, 12f), Offset(cx, size.height - 12f), 1.5f)
                        drawLine(TextMuted.copy(alpha = 0.25f), Offset(12f, cy), Offset(size.width - 12f, cy), 1.5f)
                    }
                    Text(
                        text = if (pivotMode) "Drag Pivot\nDouble-tap: Pos" else "Drag Touchpad\nDouble-tap: Pivot",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }

            if (showNudge) {
                PrecisionNudgeDPad(
                    stepPx = moveState.nudgeStepPx,
                    modifier = if (showPad) Modifier else Modifier.fillMaxWidth(),
                    onSingleNudge = { dirX, dirY ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val step = latestStep
                        onIntent(WorkspaceIntent.NudgeActiveLayer(dirX * step, dirY * step))
                    },
                    onHoldNudgeStart = { dirX, dirY ->
                        var totalX = 0f
                        var totalY = 0f
                        val job = coroutineScope.launch {
                            delay(320L)
                            while (isActive) {
                                val step = latestStep
                                totalX += dirX * step
                                totalY += dirY * step
                                transient?.updateLayerDrag(latestLayer.id, totalX, totalY)
                                delay(65L)
                            }
                        }
                        HoldNudgeHandle(
                            finish = {
                                job.cancel()
                                transient?.clear()
                                if (totalX != 0f || totalY != 0f) {
                                    onIntent(WorkspaceIntent.NudgeActiveLayer(totalX, totalY))
                                    true
                                } else {
                                    false
                                }
                            }
                        )
                    }
                )
            }
        }

        // ROW 2C — Nudge Step Increment Chips (`1px | 2px | 5px | 10px | Custom`)
        if (showNudge) {
            val isPreset = TransformOperationsEngine.PRESET_NUDGE_STEPS_PX.any {
                abs(it - moveState.nudgeStepPx) < 0.01f
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransformOperationsEngine.PRESET_NUDGE_STEPS_PX.forEach { preset ->
                    val selected = abs(moveState.nudgeStepPx - preset) < 0.01f
                    StepIncrementChip(
                        label = TransformOperationsEngine.formatNudgeStep(preset),
                        selected = selected,
                        testTag = "transform_nudge_step_${preset.roundToInt()}",
                        onClick = {
                            onMoveStateChange(moveState.copy(nudgeStepPx = preset))
                        }
                    )
                }
                StepIncrementChip(
                    label = if (!isPreset) {
                        "Custom (${TransformOperationsEngine.formatNudgeStep(moveState.nudgeStepPx)})"
                    } else {
                        "Custom"
                    },
                    selected = !isPreset,
                    testTag = "transform_nudge_step_custom",
                    onClick = {
                        customStepText = if (!isPreset) {
                            TransformOperationsEngine.formatNudgeStep(moveState.nudgeStepPx).removeSuffix("px")
                        } else {
                            moveState.customStepDraft
                        }
                        showCustomStepDialog = true
                    }
                )
            }
        }

        // ROW 3A — Stretch to Canvas (`Stretch W`, `Stretch H`, `Stretch Full`)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StretchActionButton(
                label = "Stretch W",
                icon = Icons.Default.SwapHoriz,
                accent = ZenithEmerald,
                modifier = Modifier.weight(1f),
                testTag = "transform_stretch_width",
                onClick = { onIntent(WorkspaceIntent.StretchActiveLayerWidth) }
            )
            StretchActionButton(
                label = "Stretch H",
                icon = Icons.Default.Height,
                accent = ElectricCyan,
                modifier = Modifier.weight(1f),
                testTag = "transform_stretch_height",
                onClick = { onIntent(WorkspaceIntent.StretchActiveLayerHeight) }
            )
            StretchActionButton(
                label = "Stretch Full",
                icon = Icons.Default.FitScreen,
                accent = ZenithEmerald,
                modifier = Modifier.weight(1f),
                testTag = "transform_stretch_full",
                onClick = { onIntent(WorkspaceIntent.StretchActiveLayerToCanvas) }
            )
        }

        // ROW 3B — Quick Align, Fit, Fill & Distribute Bar (scrollable with >=48dp touch height)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            QuickChip("Center X", Modifier.widthIn(min = 76.dp), "transform_center_x") {
                onIntent(WorkspaceIntent.QuickAlignActiveLayer(row = -1, col = 1))
            }
            QuickChip("Center Y", Modifier.widthIn(min = 76.dp), "transform_center_y") {
                onIntent(WorkspaceIntent.QuickAlignActiveLayer(row = 1, col = -1))
            }
            QuickChip("Fit", Modifier.widthIn(min = 56.dp), "transform_fit_canvas") {
                onIntent(WorkspaceIntent.FitActiveLayerToCanvas)
            }
            QuickChip("Fill", Modifier.widthIn(min = 56.dp), "transform_fill_canvas") {
                onIntent(WorkspaceIntent.FillActiveLayerToCanvas)
            }
            QuickChip("Dist H", Modifier.widthIn(min = 66.dp), "transform_distribute_h") {
                onIntent(WorkspaceIntent.DistributeLayers(horizontal = true))
            }
            QuickChip("Dist V", Modifier.widthIn(min = 66.dp), "transform_distribute_v") {
                onIntent(WorkspaceIntent.DistributeLayers(horizontal = false))
            }
        }
    }

    // Direct Numeric Coordinate Dialog (X or Y)
    val activeEditAxis = editingAxis
    if (activeEditAxis != null) {
        AlertDialog(
            onDismissRequest = { editingAxis = null },
            containerColor = CardSurfaceElevated,
            title = {
                Text(
                    text = "Set Position $activeEditAxis (px)",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                OutlinedTextField(
                    value = axisDraft,
                    onValueChange = { axisDraft = it },
                    singleLine = true,
                    label = { Text("$activeEditAxis coordinate (px)", color = TextSecondary) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ZenithEmerald,
                        unfocusedBorderColor = HairlineBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transform_coord_dialog_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = axisDraft.trim().toFloatOrNull()
                        if (parsed != null && parsed.isFinite()) {
                            onIntent(WorkspaceIntent.RecordUndoSnapshot)
                            if (activeEditAxis == "X") {
                                onIntent(WorkspaceIntent.UpdateTransformFields(posX = parsed))
                            } else {
                                onIntent(WorkspaceIntent.UpdateTransformFields(posY = parsed))
                            }
                        }
                        editingAxis = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZenithEmerald,
                        contentColor = ObsidianBackground
                    ),
                    modifier = Modifier.testTag("transform_coord_dialog_apply")
                ) {
                    Text("Apply", fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingAxis = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    // Custom Nudge Step Dialog
    if (showCustomStepDialog) {
        AlertDialog(
            onDismissRequest = { showCustomStepDialog = false },
            containerColor = CardSurfaceElevated,
            title = {
                Text(
                    text = "Custom Nudge Step (px)",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Enter a step between 0.5 and 500 px.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = customStepText,
                        onValueChange = { customStepText = it },
                        singleLine = true,
                        label = { Text("Step (px)", color = TextSecondary) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ZenithEmerald,
                            unfocusedBorderColor = HairlineBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("transform_custom_step_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = TransformOperationsEngine.parseCustomNudgeStep(
                            raw = customStepText,
                            fallback = moveState.nudgeStepPx
                        )
                        onMoveStateChange(
                            moveState.copy(
                                nudgeStepPx = parsed,
                                customStepDraft = customStepText.trim().ifBlank { parsed.toString() }
                            )
                        )
                        showCustomStepDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZenithEmerald,
                        contentColor = ObsidianBackground
                    ),
                    modifier = Modifier.testTag("transform_custom_step_apply")
                ) {
                    Text("Set Step", fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomStepDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

private class HoldNudgeHandle(
    val finish: () -> Boolean
)

@Composable
private fun PrecisionNudgeDPad(
    stepPx: Float,
    modifier: Modifier = Modifier,
    onSingleNudge: (dxDir: Float, dyDir: Float) -> Unit,
    onHoldNudgeStart: (dxDir: Float, dyDir: Float) -> HoldNudgeHandle
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(btnRadius))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Top Arrow (Up)
        NudgeArrowButton(
            icon = Icons.Default.KeyboardArrowUp,
            contentDescription = "Nudge Up",
            testTag = "transform_nudge_up",
            dirX = 0f,
            dirY = -1f,
            onSingleNudge = onSingleNudge,
            onHoldNudgeStart = onHoldNudgeStart
        )
        // Middle Row: Left | Step Badge | Right
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NudgeArrowButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Nudge Left",
                testTag = "transform_nudge_left",
                dirX = -1f,
                dirY = 0f,
                onSingleNudge = onSingleNudge,
                onHoldNudgeStart = onHoldNudgeStart
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                    .testTag("transform_nudge_step_badge"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = TransformOperationsEngine.formatNudgeStep(stepPx),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = ZenithEmerald,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
            NudgeArrowButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Nudge Right",
                testTag = "transform_nudge_right",
                dirX = 1f,
                dirY = 0f,
                onSingleNudge = onSingleNudge,
                onHoldNudgeStart = onHoldNudgeStart
            )
        }
        // Bottom Arrow (Down)
        NudgeArrowButton(
            icon = Icons.Default.KeyboardArrowDown,
            contentDescription = "Nudge Down",
            testTag = "transform_nudge_down",
            dirX = 0f,
            dirY = 1f,
            onSingleNudge = onSingleNudge,
            onHoldNudgeStart = onHoldNudgeStart
        )
    }
}

@Composable
private fun NudgeArrowButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    dirX: Float,
    dirY: Float,
    onSingleNudge: (dxDir: Float, dyDir: Float) -> Unit,
    onHoldNudgeStart: (dxDir: Float, dyDir: Float) -> HoldNudgeHandle
) {
    val latestSingle by rememberUpdatedState(onSingleNudge)
    val latestHoldStart by rememberUpdatedState(onHoldNudgeStart)
    var isPressed by remember { mutableStateOf(false) }
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (isPressed) ZenithEmerald.copy(alpha = 0.24f) else CardSurfaceElevated)
            .border(
                width = 1.dp,
                color = if (isPressed) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(btnRadius)
            )
            .pointerInput(dirX, dirY) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = true)
                    isPressed = true
                    val handle = latestHoldStart(dirX, dirY)
                    val up = waitForUpOrCancellation()
                    isPressed = false
                    val repeated = handle.finish()
                    if (!repeated && up != null && !up.isConsumed) {
                        up.consume()
                        latestSingle(dirX, dirY)
                    }
                }
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isPressed) ZenithEmerald else TextPrimary,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun CoordinatePillButton(
    prefix: String,
    valueText: String,
    accent: Color,
    modifier: Modifier = Modifier,
    testTag: String,
    onClick: () -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = prefix,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun StepIncrementChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 52.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (selected) ZenithEmerald.copy(alpha = 0.2f) else CardSurfaceElevated)
            .border(
                width = 1.dp,
                color = if (selected) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(btnRadius)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = if (selected) ZenithEmerald else TextPrimary,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun StretchActionButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    testTag: String,
    onClick: () -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.size(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}

@Composable
private fun TransformRotateSubTab(
    activeLayer: LayerModel,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transient = LocalTransientGestureState.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalRulerScrubber(
            label = "Rotation Angle",
            value = activeLayer.transform.rotation,
            valueRange = -180f..180f,
            sensitivityPerPx = 0.45f,
            unitSuffix = "°",
            accentColor = ElectricCyan,
            onLiveChange = { deg ->
                transient?.updateLayerRotation(activeLayer.id, deg)
            },
            onCommit = { deg ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.RotateActiveLayerTo(deg))
            },
            testTag = "transform_rotate_ruler"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickChip("-90°", Modifier.weight(1f), "transform_rot_m90") {
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.RotateActiveLayerTo(activeLayer.transform.rotation - 90f))
            }
            QuickChip("0° Reset", Modifier.weight(1f), "transform_rot_0") {
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.RotateActiveLayerTo(0f))
            }
            QuickChip("+90°", Modifier.weight(1f), "transform_rot_p90") {
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.RotateActiveLayerTo(activeLayer.transform.rotation + 90f))
            }
        }
    }
}

@Composable
private fun TransformScaleSubTab(
    activeLayer: LayerModel,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transient = LocalTransientGestureState.current
    val t = activeLayer.transform
    val locked = t.lockAspectRatio
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    var dragStartTransform by remember(activeLayer.id) { mutableStateOf(t) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalRulerScrubber(
            label = "Width",
            value = t.width,
            valueRange = 16f..4096f,
            sensitivityPerPx = 1.2f,
            unitSuffix = "px",
            accentColor = ZenithEmerald,
            onScrubStart = { dragStartTransform = activeLayer.transform },
            onLiveChange = { nextW ->
                val base = dragStartTransform
                val scaled = computeScaledTransformAroundPivot(
                    start = base,
                    newWidth = nextW,
                    newHeight = null,
                    lockAspectRatio = locked
                )
                transient?.updateInspectorTransform(
                    layerId = activeLayer.id,
                    deltaX = scaled.posX - base.posX,
                    deltaY = scaled.posY - base.posY,
                    width = scaled.width,
                    height = scaled.height
                )
            },
            onCommit = { nextW ->
                transient?.clear()
                val base = dragStartTransform
                val scaled = computeScaledTransformAroundPivot(
                    start = base,
                    newWidth = nextW,
                    newHeight = null,
                    lockAspectRatio = locked
                )
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(
                    WorkspaceIntent.UpdateTransformFields(
                        posX = scaled.posX,
                        posY = scaled.posY,
                        width = scaled.width,
                        height = scaled.height,
                        ignoreAspectLock = true
                    )
                )
            },
            testTag = "transform_width_ruler"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(btnRadius))
                .background(if (locked) ZenithEmerald.copy(alpha = 0.14f) else CardSurface)
                .border(1.dp, if (locked) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                .clickable {
                    onIntent(WorkspaceIntent.UpdateTransformFields(lockAspect = !locked))
                }
                .padding(horizontal = 10.dp)
                .testTag("transform_aspect_lock_toggle"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (locked) Icons.Default.Link else Icons.Default.LinkOff,
                contentDescription = "Toggle Aspect Ratio Lock",
                tint = if (locked) ZenithEmerald else TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = if (locked) "Aspect Ratio Locked" else "Aspect Ratio Unlocked",
                style = MaterialTheme.typography.labelSmall,
                color = if (locked) ZenithEmerald else TextPrimary,
                fontWeight = FontWeight.Bold
            )
        }

        HorizontalRulerScrubber(
            label = "Height",
            value = t.height,
            valueRange = 16f..4096f,
            sensitivityPerPx = 1.2f,
            unitSuffix = "px",
            accentColor = ElectricCyan,
            onScrubStart = { dragStartTransform = activeLayer.transform },
            onLiveChange = { nextH ->
                val base = dragStartTransform
                val scaled = computeScaledTransformAroundPivot(
                    start = base,
                    newWidth = null,
                    newHeight = nextH,
                    lockAspectRatio = locked
                )
                transient?.updateInspectorTransform(
                    layerId = activeLayer.id,
                    deltaX = scaled.posX - base.posX,
                    deltaY = scaled.posY - base.posY,
                    width = scaled.width,
                    height = scaled.height
                )
            },
            onCommit = { nextH ->
                transient?.clear()
                val base = dragStartTransform
                val scaled = computeScaledTransformAroundPivot(
                    start = base,
                    newWidth = null,
                    newHeight = nextH,
                    lockAspectRatio = locked
                )
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(
                    WorkspaceIntent.UpdateTransformFields(
                        posX = scaled.posX,
                        posY = scaled.posY,
                        width = scaled.width,
                        height = scaled.height,
                        ignoreAspectLock = true
                    )
                )
            },
            testTag = "transform_height_ruler"
        )

        // Stretch to Canvas Quick Row inside Scale mode
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StretchActionButton(
                label = "Stretch W",
                icon = Icons.Default.SwapHoriz,
                accent = ZenithEmerald,
                modifier = Modifier.weight(1f),
                testTag = "transform_scale_stretch_width",
                onClick = { onIntent(WorkspaceIntent.StretchActiveLayerWidth) }
            )
            StretchActionButton(
                label = "Stretch H",
                icon = Icons.Default.Height,
                accent = ElectricCyan,
                modifier = Modifier.weight(1f),
                testTag = "transform_scale_stretch_height",
                onClick = { onIntent(WorkspaceIntent.StretchActiveLayerHeight) }
            )
            StretchActionButton(
                label = "Full",
                icon = Icons.Default.FitScreen,
                accent = ZenithEmerald,
                modifier = Modifier.weight(0.9f),
                testTag = "transform_scale_stretch_full",
                onClick = { onIntent(WorkspaceIntent.StretchActiveLayerToCanvas) }
            )
        }
    }
}

@Composable
private fun TransformSkewSubTab(
    activeLayer: LayerModel,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transient = LocalTransientGestureState.current
    val t = activeLayer.transform
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalRulerScrubber(
            label = "Skew X",
            value = t.skewX,
            valueRange = -60f..60f,
            sensitivityPerPx = 0.25f,
            unitSuffix = "°",
            accentColor = ZenithEmerald,
            onLiveChange = { sx ->
                transient?.updateInspectorTransform(activeLayer.id, skewX = sx)
            },
            onCommit = { sx ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateTransformFields(skewX = sx))
            },
            testTag = "transform_skew_x_ruler"
        )
        HorizontalRulerScrubber(
            label = "Skew Y",
            value = t.skewY,
            valueRange = -60f..60f,
            sensitivityPerPx = 0.25f,
            unitSuffix = "°",
            accentColor = ElectricCyan,
            onLiveChange = { sy ->
                transient?.updateInspectorTransform(activeLayer.id, skewY = sy)
            },
            onCommit = { sy ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateTransformFields(skewY = sy))
            },
            testTag = "transform_skew_y_ruler"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickChip("Flip H", Modifier.weight(1f), "transform_flip_h") {
                onIntent(WorkspaceIntent.FlipActiveLayerHorizontal)
            }
            QuickChip("Flip V", Modifier.weight(1f), "transform_flip_v") {
                onIntent(WorkspaceIntent.FlipActiveLayerVertical)
            }
            QuickChip("Reset", Modifier.weight(1f), "transform_reset_all") {
                onIntent(WorkspaceIntent.ResetSkewAndPerspective)
            }
        }
    }
}

@Composable
private fun QuickChip(
    label: String,
    modifier: Modifier = Modifier,
    testTag: String,
    onClick: () -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(CardSurfaceElevated)
            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Isolated micro-subscription leaf for live X/Y coordinate readouts.
 * Subscribes strictly to [TransientCanvasGestureState.transformReadoutTick] so dragging
 * a layer updates this numeric pill without recomposing [TransformMoveSubTab] or parent workspace UI.
 */
@Composable
private fun LiveTransformCoordinatePill(
    prefix: String,
    layerId: String,
    baseCoord: Float,
    isXAxis: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    testTag: String,
    onClickWithLiveValue: (Int) -> Unit
) {
    val transient = LocalTransientGestureState.current
    val tick = transient?.transformReadoutTick ?: 0
    val delta = if (tick >= 0 && transient != null && transient.draggedLayerId == layerId) {
        if (isXAxis) transient.layerDeltaX else transient.layerDeltaY
    } else {
        0f
    }
    val displayVal = (baseCoord + delta).roundToInt()
    CoordinatePillButton(
        prefix = prefix,
        valueText = "${displayVal}px",
        accent = accent,
        modifier = modifier,
        testTag = testTag,
        onClick = { onClickWithLiveValue(displayVal) }
    )
}

/**
 * Isolated micro-subscription leaf for live W×H dimension readout during corner/edge resize drags.
 */
@Composable
private fun LiveTransformSizeReadoutBox(
    layerId: String,
    baseW: Float,
    baseH: Float,
    btnRadius: androidx.compose.ui.unit.Dp
) {
    val transient = LocalTransientGestureState.current
    val tick = transient?.transformReadoutTick ?: 0
    val effW = if (tick >= 0 && transient != null && transient.inspectorLayerId == layerId) {
        transient.liveWidth ?: baseW
    } else baseW
    val effH = if (tick >= 0 && transient != null && transient.inspectorLayerId == layerId) {
        transient.liveHeight ?: baseH
    } else baseH
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${effW.roundToInt()}×${effH.roundToInt()}",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = TextSecondary,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

