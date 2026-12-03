package com.zenith.studio.presentation.tools.inspector

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import kotlin.math.roundToInt

@Immutable
data class VerticalSubTabItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

/**
 * Reusable modular inspector panel shell:
 * - Compact header with persistent `<- Back` button to [LayerActionHub], title/subtitle, optional actions, and Close.
 * - Full-width horizontal segmented sub-tab bar with >=48dp touch targets (away from system edge-back gesture zones).
 * - Clipped scrollable active sub-tab body with per-tab scroll reset (ONLY the active sub-tab is composed).
 */
@Composable
fun InspectorSubTabScaffold(
    title: String,
    subtitle: String?,
    subTabs: List<VerticalSubTabItem>,
    activeSubTabId: String,
    onSelectSubTab: (String) -> Unit,
    onBackToHub: () -> Unit,
    onClose: () -> Unit,
    headerActions: @Composable RowScope.() -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable (activeSubTabId: String) -> Unit
) {
    val maxSheetHeight = LocalToolPanelMaxHeightDp.current
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        // Persistent Compact Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable(onClick = onBackToHub)
                        .testTag("inspector_back_to_hub_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Layer Hub",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                headerActions()
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable(onClick = onClose)
                        .testTag("inspector_close_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Panel",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (subTabs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            val useEqualWeights = subTabs.size <= 4
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (useEqualWeights) it else it.horizontalScroll(rememberScrollState()) },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                subTabs.forEach { tab ->
                    val isSelected = tab.id == activeSubTabId
                    Row(
                        modifier = Modifier
                            .let {
                                if (useEqualWeights) {
                                    it.weight(1f)
                                } else {
                                    it.widthIn(min = 72.dp)
                                }
                            }
                            .height(48.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (isSelected) ZenithEmerald else CardSurface)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) ZenithEmerald else HairlineBorder,
                                shape = RoundedCornerShape(btnRadius)
                            )
                            .clickable { onSelectSubTab(tab.id) }
                            .padding(horizontal = 6.dp)
                            .testTag(tab.testTag),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (isSelected) ObsidianBackground else TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (isSelected) ObsidianBackground else TextPrimary,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Scrollable active sub-tab body with strict bounds clipping & clean per-tab scroll state
        key(activeSubTabId) {
            val bodyScrollState = rememberScrollState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .clipToBounds()
                    .verticalScroll(bodyScrollState)
            ) {
                content(activeSubTabId)
            }
        }
    }
}

/**
 * Native Compose Horizontal Tick-Ruler Scrubber (zero external libraries).
 * Features:
 * - Streams live scrubbed values on every pointer move via [onLiveChange] (for TransientCanvasGestureState)
 *   and invokes [onCommit] ONCE on pointer up / cancel for single-snapshot Undo commits.
 * - Variable-speed precision: dragging vertically >36dp off the ruler track drops speed to `0.25x` fine mode.
 * - Live floating value pill while actively dragging.
 * - Tap value readout to type an exact number; double-tap to reset to default.
 */
@androidx.compose.runtime.Stable
private class RulerScrubberLiveState(initialValue: Float) {
    val liveValueState = mutableFloatStateOf(initialValue)
    val isDraggingState = androidx.compose.runtime.mutableStateOf(false)
    val isFineModeState = androidx.compose.runtime.mutableStateOf(false)

    var liveValue: Float
        get() = liveValueState.floatValue
        set(value) { liveValueState.floatValue = value }

    var isDragging: Boolean
        get() = isDraggingState.value
        set(value) { isDraggingState.value = value }

    var isFineMode: Boolean
        get() = isFineModeState.value
        set(value) { isFineModeState.value = value }

    fun syncExternal(externalValue: Float) {
        if (!isDragging) {
            liveValue = externalValue
        }
    }
}

private fun formatRulerScrubberValue(v: Float, decimals: Int, unitSuffix: String): String {
    return if (decimals > 0) {
        String.format(java.util.Locale.US, "%.${decimals}f%s", v, unitSuffix)
    } else {
        "${v.roundToInt()}$unitSuffix"
    }
}

@Composable
private fun RulerScrubberHeaderRow(
    label: String,
    state: RulerScrubberLiveState,
    decimals: Int,
    unitSuffix: String,
    accentColor: Color,
    testTag: String,
    onTapValue: (Float) -> Unit,
    onDoubleTapReset: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )
            RulerFineModeBadge(state = state)
        }
        RulerValueReadoutPill(
            state = state,
            decimals = decimals,
            unitSuffix = unitSuffix,
            accentColor = accentColor,
            testTag = testTag,
            onTapValue = onTapValue,
            onDoubleTapReset = onDoubleTapReset
        )
    }
}

@Composable
private fun RulerFineModeBadge(state: RulerScrubberLiveState) {
    if (state.isDragging && state.isFineMode) {
        Text(
            text = "FINE 0.25x",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
            color = ObsidianBackground,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(ElectricCyan)
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun RulerValueReadoutPill(
    state: RulerScrubberLiveState,
    decimals: Int,
    unitSuffix: String,
    accentColor: Color,
    testTag: String,
    onTapValue: (Float) -> Unit,
    onDoubleTapReset: () -> Unit
) {
    val liveVal = state.liveValue
    val dragging = state.isDragging
    val latestOnTap by rememberUpdatedState(onTapValue)
    val latestOnDoubleTap by rememberUpdatedState(onDoubleTapReset)
    val formattedValue = formatRulerScrubberValue(liveVal, decimals, unitSuffix)
    Text(
        text = formattedValue,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        color = if (dragging) ObsidianBackground else accentColor,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (dragging) accentColor else CardSurfaceElevated.copy(alpha = 0.7f))
            .border(
                width = 0.75.dp,
                color = if (dragging) accentColor else HairlineBorder,
                shape = RoundedCornerShape(6.dp)
            )
            .pointerInput(state) {
                detectTapGestures(
                    onTap = { latestOnTap(state.liveValue) },
                    onDoubleTap = { latestOnDoubleTap() }
                )
            }
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .testTag("${testTag}_value_pill")
    )
}

@Composable
private fun RulerFloatingDragPill(
    state: RulerScrubberLiveState,
    decimals: Int,
    unitSuffix: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    if (state.isDragging) {
        val formattedValue = formatRulerScrubberValue(state.liveValue, decimals, unitSuffix)
        Box(
            modifier = modifier
                .padding(top = 3.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accentColor.copy(alpha = 0.92f))
                .padding(horizontal = 8.dp, vertical = 1.dp)
        ) {
            Text(
                text = if (state.isFineMode) "$formattedValue • FINE" else formattedValue,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace
                ),
                color = ObsidianBackground,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
fun HorizontalRulerScrubber(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    sensitivityPerPx: Float = 0.5f,
    unitSuffix: String = "px",
    accentColor: Color = ZenithEmerald,
    onLiveChange: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "ruler_scrubber",
    onScrubStart: (() -> Unit)? = null,
    defaultValue: Float? = null,
    decimals: Int = 0
) {
    val clampedExternal = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val latestValue by rememberUpdatedState(clampedExternal)
    val latestOnLive by rememberUpdatedState(onLiveChange)
    val latestOnCommit by rememberUpdatedState(onCommit)
    val latestOnScrubStart by rememberUpdatedState(onScrubStart)
    val liveState = remember { RulerScrubberLiveState(clampedExternal) }
    liveState.syncExternal(clampedExternal)

    var showNumericDialog by remember { androidx.compose.runtime.mutableStateOf(false) }
    var numericInputText by remember { androidx.compose.runtime.mutableStateOf("") }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val fineThresholdPx = with(density) { 36.dp.toPx() }
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val resetTarget = remember(valueRange, defaultValue) {
        defaultValue?.coerceIn(valueRange.start, valueRange.endInclusive)
            ?: if (0f in valueRange) 0f else ((valueRange.start + valueRange.endInclusive) * 0.5f)
    }
    val majorTickColor = remember { TextSecondary.copy(alpha = 0.65f) }
    val minorTickColor = remember { TextMuted.copy(alpha = 0.35f) }

    if (showNumericDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showNumericDialog = false },
            containerColor = ElevatedSlate,
            title = {
                Text(
                    text = "Set $label",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = numericInputText,
                    onValueChange = { numericInputText = it },
                    singleLine = true,
                    label = {
                        Text(
                            text = "Range: ${valueRange.start.roundToInt()}..${valueRange.endInclusive.roundToInt()} $unitSuffix",
                            color = TextSecondary
                        )
                    },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("${testTag}_numeric_input")
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        val parsed = numericInputText.trim().toFloatOrNull()
                        if (parsed != null) {
                            val clamped = parsed.coerceIn(valueRange.start, valueRange.endInclusive)
                            liveState.liveValue = clamped
                            latestOnLive(clamped)
                            latestOnCommit(clamped)
                        }
                        showNumericDialog = false
                    },
                    modifier = Modifier.testTag("${testTag}_numeric_confirm")
                ) {
                    Text("Apply", color = accentColor, fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showNumericDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        RulerScrubberHeaderRow(
            label = label,
            state = liveState,
            decimals = decimals,
            unitSuffix = unitSuffix,
            accentColor = accentColor,
            testTag = testTag,
            onTapValue = { current ->
                numericInputText = if (decimals > 0) {
                    String.format(java.util.Locale.US, "%.${decimals}f", current)
                } else {
                    current.roundToInt().toString()
                }
                showNumericDialog = true
            },
            onDoubleTapReset = {
                liveState.liveValue = resetTarget
                latestOnLive(resetTarget)
                latestOnCommit(resetTarget)
            }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(btnRadius))
                .background(CardSurface)
                .border(
                    width = 1.dp,
                    color = HairlineBorder,
                    shape = RoundedCornerShape(btnRadius)
                )
                .pointerInput(valueRange, sensitivityPerPx, fineThresholdPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragAccum = latestValue.coerceIn(valueRange.start, valueRange.endInclusive)
                        var totalDx = 0f
                        var totalDy = 0f
                        var lockedHorizontal = false
                        var startedScrub = false

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (startedScrub) {
                                        latestOnCommit(liveState.liveValue)
                                    }
                                    break
                                }
                                val delta = change.positionChange()
                                if (delta.x != 0f || delta.y != 0f) {
                                    totalDx += delta.x
                                    totalDy += delta.y
                                    if (!lockedHorizontal) {
                                        val absX = abs(totalDx)
                                        val absY = abs(totalDy)
                                        if (absX >= 4f && absX >= absY * 0.65f) {
                                            lockedHorizontal = true
                                            startedScrub = true
                                            liveState.isDragging = true
                                            latestOnScrubStart?.invoke()
                                        } else if (absY > 18f && absY > absX * 1.6f) {
                                            // Clearly a vertical panel scroll — yield cleanly
                                            break
                                        }
                                    }
                                    if (lockedHorizontal) {
                                        val offTrackY = abs(change.position.y - down.position.y)
                                        val fineActive = offTrackY >= fineThresholdPx
                                        if (liveState.isFineMode != fineActive) {
                                            liveState.isFineMode = fineActive
                                        }
                                        if (delta.x != 0f) {
                                            change.consume()
                                            val effSens = if (fineActive) sensitivityPerPx * 0.25f else sensitivityPerPx
                                            // Moving-ruler physics: LEFT (-dx) INCREASES, RIGHT (+dx) DECREASES
                                            dragAccum = (dragAccum - delta.x * effSens)
                                                .coerceIn(valueRange.start, valueRange.endInclusive)
                                            liveState.liveValue = dragAccum
                                            latestOnLive(dragAccum)
                                        }
                                    }
                                }
                            }
                        } finally {
                            liveState.isDragging = false
                            liveState.isFineMode = false
                        }
                    }
                }
                .testTag(testTag)
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                val centerX = size.width * 0.5f
                val spacing = 10.dp.toPx()
                val rawOffset = ((-liveState.liveValue / sensitivityPerPx) % spacing)
                val offsetPx = if (rawOffset < 0f) rawOffset + spacing else rawOffset
                var x = -spacing + offsetPx
                var idx = 0
                while (x < size.width + spacing) {
                    val isMajor = idx % 5 == 0
                    val tickH = if (isMajor) size.height * 0.44f else size.height * 0.24f
                    val yTop = (size.height - tickH) * 0.5f
                    drawLine(
                        color = if (isMajor) majorTickColor else minorTickColor,
                        start = Offset(x, yTop),
                        end = Offset(x, yTop + tickH),
                        strokeWidth = if (isMajor) 2f else 1.2f
                    )
                    x += spacing
                    idx++
                }
                // Active accent border & center precision needle drawn directly in DrawScope
                if (liveState.isDragging) {
                    drawRect(
                        color = accentColor,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f)
                    )
                }
                drawLine(
                    color = accentColor,
                    start = Offset(centerX, 6.dp.toPx()),
                    end = Offset(centerX, size.height - 6.dp.toPx()),
                    strokeWidth = 2.5f
                )
            }

            // Live floating pill badge inside ruler track while actively dragging (isolated leaf scope)
            RulerFloatingDragPill(
                state = liveState,
                decimals = decimals,
                unitSuffix = unitSuffix,
                accentColor = accentColor,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

