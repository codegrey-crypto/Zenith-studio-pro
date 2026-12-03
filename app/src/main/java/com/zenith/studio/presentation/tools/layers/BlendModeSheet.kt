package com.zenith.studio.presentation.tools.layers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.effects.blending.BlendCategory
import com.zenith.studio.effects.blending.BlendHardwareTier
import com.zenith.studio.effects.blending.BlendModeCatalog
import com.zenith.studio.effects.blending.BlendPickerState
import com.zenith.studio.effects.blending.GroupCompositingMode
import com.zenith.studio.effects.gpu.GraphicsBackendController
import com.zenith.studio.effects.gpu.GraphicsBackendState
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import kotlin.math.roundToInt

/**
 * Operate-Mode Blending, Dual Opacity (Opacity + Fill Opacity), and Group Compositing Sheet.
 *
 * Keeps >=55% of the live canvas visible via [LocalToolPanelMaxHeightDp], provides 7 category
 * filter chips, Neutral Color badges (`W`, `B`, `50%`), `Special-8` Fill Opacity divergence
 * badges, live non-undo preview browsing with single-snapshot Commit / Cancel restore, and
 * ISO 32000 Group Compositing (`Pass Through` / `Isolated` / `Knockout`).
 */
@Composable
fun BlendModeSheet(
    activeLayer: LayerModel?,
    pickerState: BlendPickerState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxSheetHeight = LocalToolPanelMaxHeightDp.current
    val backendState by GraphicsBackendController.backendState.collectAsState()
    val isSoftwareFallback = backendState is GraphicsBackendState.FallbackLatched ||
        backendState is GraphicsBackendState.ContextLost
    val transientGesture = com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState.current

    BackHandler(enabled = true) {
        if (pickerState is BlendPickerState.Browsing) {
            onIntent(WorkspaceIntent.CancelBlendModePreview)
        }
        onIntent(WorkspaceIntent.BackToInspectorHub)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("blend_mode_sheet"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Persistent Compact Header with Back-to-Hub + Title + Close
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onIntent(WorkspaceIntent.BackToInspectorHub) }
                        .testTag("blend_sheet_back_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = "Back to Layer Hub",
                        tint = ZenithEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeLayer != null) "BLENDING & OPACITY" else "BLENDING",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = activeLayer?.let { "${it.name} • ${it.blendMode.label}" } ?: "Select a layer",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = {
                    if (pickerState is BlendPickerState.Browsing) {
                        onIntent(WorkspaceIntent.CancelBlendModePreview)
                    }
                    onIntent(WorkspaceIntent.CollapseInspector)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("blend_sheet_close_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Blend Sheet",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (activeLayer == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(16.dp)
                    .testTag("blend_empty_no_layer"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Select a layer on the canvas to adjust Blend Mode, Opacity, Fill Opacity, or Group Compositing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isSoftwareFallback) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(CoralDanger.copy(alpha = 0.14f))
                        .border(1.dp, CoralDanger.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("blend_software_fallback_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Software Compositing Active",
                        tint = CoralDanger,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Exact CPU/2D Safe compositing active — full 42-mode accuracy preserved.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Full-Width Categorized Blend Mode Dropdown (Normal, Darken, Lighten, Contrast, Inversion, Component, Mask)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Blend Mode",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontWeight = FontWeight.Bold
                )
                BlendModeDropdown(
                    currentMode = activeLayer.blendMode,
                    onSelectMode = { mode ->
                        onIntent(WorkspaceIntent.CommitActiveLayerBlendMode(mode))
                    },
                    compact = false,
                    modifier = Modifier.fillMaxWidth(),
                    testTagPrefix = "blend_panel_dropdown"
                )
            }

            // Dual Opacity Controls: Master Opacity + Fill Opacity (live transient buffer + single Undo commit)
            var pendingOpacity by remember(activeLayer.id, activeLayer.opacity) {
                mutableStateOf(activeLayer.opacity)
            }
            var pendingFillOpacity by remember(activeLayer.id, activeLayer.fillOpacity) {
                mutableStateOf(activeLayer.fillOpacity)
            }

            DualOpacityControls(
                opacity = pendingOpacity,
                fillOpacity = pendingFillOpacity,
                isSpecial8 = activeLayer.blendMode.isSpecial8,
                onOpacityChange = { next ->
                    pendingOpacity = next
                    transientGesture?.updateInspectorOpacity(
                        layerId = activeLayer.id,
                        opacity = next,
                        fillOpacity = pendingFillOpacity
                    )
                },
                onFillOpacityChange = { next ->
                    pendingFillOpacity = next
                    transientGesture?.updateInspectorOpacity(
                        layerId = activeLayer.id,
                        opacity = pendingOpacity,
                        fillOpacity = next
                    )
                },
                onScrubStart = {
                    onIntent(WorkspaceIntent.SetInteracting(interacting = true, isDragging = false, isScrubbing = true))
                },
                onScrubEnd = {
                    transientGesture?.clear()
                    onIntent(WorkspaceIntent.RecordUndoSnapshot)
                    onIntent(WorkspaceIntent.UpdateActiveLayerOpacity(pendingOpacity))
                    onIntent(WorkspaceIntent.UpdateActiveLayerFillOpacity(pendingFillOpacity))
                    onIntent(WorkspaceIntent.SetInteracting(interacting = false, isDragging = false, isScrubbing = false))
                }
            )

            // Group Compositing 3-Way Segmented Control
            GroupCompositingSegmentedControl(
                isGroupLayer = activeLayer.kind == LayerKind.GROUP,
                selectedMode = activeLayer.groupCompositing,
                onSelectMode = { onIntent(WorkspaceIntent.UpdateActiveGroupCompositingMode(it)) }
            )
        }
    }
}

@Composable
fun DualOpacityControls(
    opacity: Float,
    fillOpacity: Float,
    isSpecial8: Boolean,
    onOpacityChange: (Float) -> Unit,
    onFillOpacityChange: (Float) -> Unit,
    onScrubStart: () -> Unit,
    onScrubEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianBackground)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("dual_opacity_controls"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        OpacitySliderRow(
            label = "Opacity",
            value = opacity,
            badgeText = null,
            testTagPrefix = "master_opacity",
            onValueChange = onOpacityChange,
            onResetToFull = {
                onScrubStart()
                onOpacityChange(1f)
                onScrubEnd()
            },
            onScrubStart = onScrubStart,
            onScrubEnd = onScrubEnd
        )

        OpacitySliderRow(
            label = "Fill Opacity",
            value = fillOpacity,
            badgeText = if (isSpecial8) "Special-8" else null,
            testTagPrefix = "fill_opacity",
            onValueChange = onFillOpacityChange,
            onResetToFull = {
                onScrubStart()
                onFillOpacityChange(1f)
                onScrubEnd()
            },
            onScrubStart = onScrubStart,
            onScrubEnd = onScrubEnd
        )
    }
}

@Composable
private fun OpacitySliderRow(
    label: String,
    value: Float,
    badgeText: String?,
    testTagPrefix: String,
    onValueChange: (Float) -> Unit,
    onResetToFull: () -> Unit,
    onScrubStart: () -> Unit,
    onScrubEnd: () -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    val pct = (value.coerceIn(0f, 1f) * 100f).roundToInt()

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(testTagPrefix) {
                    detectTapGestures(onDoubleTap = { onResetToFull() })
                }
                .testTag("${testTagPrefix}_reset_header"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                if (badgeText != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ElectricCyan.copy(alpha = 0.18f))
                            .border(1.dp, ElectricCyan.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Special-8 Fill Opacity Mode",
                            tint = ElectricCyan,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.labelMedium,
                color = ZenithEmerald,
                fontWeight = FontWeight.ExtraBold
            )
        }

        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = { next ->
                if (!dragging) {
                    dragging = true
                    onScrubStart()
                }
                onValueChange(next)
            },
            onValueChangeFinished = {
                if (dragging) {
                    dragging = false
                    onScrubEnd()
                }
            },
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = ZenithEmerald,
                activeTrackColor = ZenithEmerald,
                inactiveTrackColor = CardSurface
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_slider")
        )
    }
}

@Composable
private fun GroupCompositingSegmentedControl(
    isGroupLayer: Boolean,
    selectedMode: GroupCompositingMode,
    onSelectMode: (GroupCompositingMode) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isGroupLayer) 1f else 0.45f)
            .testTag("group_compositing_section"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Group Compositing",
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isGroupLayer) selectedMode.label else "Select a Group layer",
                style = MaterialTheme.typography.labelSmall,
                color = if (isGroupLayer) ElectricCyan else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GroupCompositingMode.entries.forEach { mode ->
                val isSelected = isGroupLayer && selectedMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) ActiveBorderWhite else CardSurface)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) ActiveBorderWhite else HairlineBorder,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable(enabled = isGroupLayer) { onSelectMode(mode) }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("group_comp_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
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
}

@Composable
private fun BlendModeRowItem(
    mode: LayerBlendMode,
    neutralBadge: String?,
    isSpecial8: Boolean,
    isCustomShader: Boolean,
    description: String,
    isSelected: Boolean,
    isPreviewing: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    isPreviewing -> ElectricCyan.copy(alpha = 0.16f)
                    isSelected -> ZenithEmerald.copy(alpha = 0.16f)
                    else -> CardSurface
                }
            )
            .border(
                width = 1.dp,
                color = when {
                    isPreviewing -> ElectricCyan
                    isSelected -> ZenithEmerald
                    else -> HairlineBorder
                },
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("blend_row_${mode.name.lowercase()}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = mode.label,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                fontWeight = if (isSelected || isPreviewing) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (neutralBadge != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = neutralBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (isSpecial8) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ElectricCyan.copy(alpha = 0.18f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "S8",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = ElectricCyan,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            } else if (isCustomShader) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ZenithEmerald.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "GPU",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected Blend Mode",
                    tint = if (isPreviewing) ElectricCyan else ZenithEmerald,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
