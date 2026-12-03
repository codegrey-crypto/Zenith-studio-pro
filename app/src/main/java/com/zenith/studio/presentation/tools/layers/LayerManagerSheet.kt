package com.zenith.studio.presentation.tools.layers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent

/**
 * Compact Floating HUD Popover (`276.dp` width × max `330.dp` height) with:
 * - Long-Press Multi-Select Batch Action Bar (`[ Group (N) ]`, `[ Merge ]`, `[ Dup ]`, `[ Del ]`)
 * - Collapsible `Layer Group` folders (`▾`/`▸`) that hide/show indented child layers
 * - Per-row `⋮` action menu (`Flip H/V`, `Convert Shape ↔ Bezier`, `Merge Down`, `Replace Media`)
 */
@Composable
fun LayerManagerDrawer(
    artboard: ArtboardModel,
    selectedLayerId: String?,
    activeLayer: LayerModel?,
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit,
    multiSelectedLayerIds: Set<String> = emptySet(),
    styleClipboardState: com.zenith.studio.presentation.workspace.StyleClipboardState = com.zenith.studio.presentation.workspace.StyleClipboardState.Empty,
    onPickGalleryAsset: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val multiSelectActive = multiSelectedLayerIds.isNotEmpty()

    Column(
        modifier = modifier
            .width(276.dp)
            .heightIn(max = 336.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ElevatedSlate.copy(alpha = 0.96f))
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(8.dp)
            .testTag("compact_layers_hud_popover"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 1. Header & Quick Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (multiSelectActive) {
                    "Selected (${multiSelectedLayerIds.size})"
                } else {
                    "Layers (${artboard.layers.size})"
                },
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                color = if (multiSelectActive) ElectricCyan else TextPrimary,
                fontWeight = FontWeight.ExtraBold
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniHudActionIconButton(
                    icon = Icons.Default.Brush,
                    contentDescription = "+ Raster",
                    tint = ZenithEmerald,
                    testTag = "btn_layer_drawer_raster",
                    onClick = { onIntent(WorkspaceIntent.AddEmptyRasterLayer) }
                )
                MiniHudActionIconButton(
                    icon = Icons.Default.Tune,
                    contentDescription = "+ Adjustment",
                    tint = ElectricCyan,
                    testTag = "btn_layer_drawer_adjustment",
                    onClick = { onIntent(WorkspaceIntent.AddAdjustmentLayer) }
                )
                MiniHudActionIconButton(
                    icon = Icons.Default.CreateNewFolder,
                    contentDescription = "Group",
                    tint = ZenithEmerald,
                    testTag = "btn_layer_drawer_group",
                    onClick = { onIntent(WorkspaceIntent.GroupSelectedLayers) }
                )
                MiniHudActionIconButton(
                    icon = Icons.Default.ContentCopy,
                    contentDescription = "Duplicate",
                    tint = TextSecondary,
                    testTag = "btn_layer_drawer_duplicate",
                    onClick = { onIntent(WorkspaceIntent.DuplicateActiveLayer) }
                )
                MiniHudActionIconButton(
                    icon = Icons.Default.ContentPaste,
                    contentDescription = "Paste",
                    tint = TextSecondary,
                    testTag = "btn_layer_drawer_paste",
                    onClick = { onIntent(WorkspaceIntent.PasteLayer) }
                )
                MiniHudActionIconButton(
                    icon = Icons.Default.Add,
                    contentDescription = "Add Layer",
                    tint = TextPrimary,
                    testTag = "btn_layer_drawer_add",
                    onClick = { onIntent(WorkspaceIntent.SetImportDialogOpen(true)) }
                )
                MiniHudActionIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = TextSecondary,
                    testTag = "btn_layer_drawer_close",
                    onClick = onDismiss
                )
            }
        }

        // 1B. Multi-Select Batch Action Bar when >= 1 layer is multi-selected via long-press
        if (multiSelectActive) {
            var showMultiMoreMenu by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, ElectricCyan, RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BatchPillButton(
                    label = "Group (${multiSelectedLayerIds.size})",
                    bgColor = ZenithEmerald,
                    textColor = ObsidianBackground,
                    modifier = Modifier
                        .weight(1.15f)
                        .testTag("btn_multiselect_group")
                ) {
                    onIntent(WorkspaceIntent.GroupSelectedLayers)
                }
                if (multiSelectedLayerIds.size >= 2) {
                    BatchPillButton(
                        label = "Mask",
                        bgColor = ElectricCyan,
                        textColor = ObsidianBackground,
                        modifier = Modifier
                            .weight(0.85f)
                            .testTag("btn_multiselect_mask_clip")
                    ) {
                        onIntent(
                            WorkspaceIntent.ApplyMultiSelectMaskGroup(
                                com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT
                            )
                        )
                    }
                    BatchPillButton(
                        label = "Exclude",
                        bgColor = CoralDanger.copy(alpha = 0.25f),
                        textColor = CoralDanger,
                        modifier = Modifier
                            .weight(0.95f)
                            .testTag("btn_multiselect_mask_exclude")
                    ) {
                        onIntent(
                            WorkspaceIntent.ApplyMultiSelectMaskGroup(
                                com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT
                            )
                        )
                    }
                }
                Box {
                    BatchPillButton(
                        label = "⋮",
                        bgColor = CardSurface,
                        textColor = TextPrimary,
                        modifier = Modifier
                            .width(26.dp)
                            .testTag("btn_multiselect_more_menu")
                    ) {
                        showMultiMoreMenu = true
                    }
                    androidx.compose.material3.DropdownMenu(
                        expanded = showMultiMoreMenu,
                        onDismissRequest = { showMultiMoreMenu = false },
                        modifier = Modifier
                            .background(ElevatedSlate)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                    ) {
                        if (multiSelectedLayerIds.size >= 2) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = {
                                    Text(
                                        "Mask: Clip Top Inside Bottom (Intersect)",
                                        fontSize = 11.sp,
                                        color = ZenithEmerald,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                onClick = {
                                    showMultiMoreMenu = false
                                    onIntent(
                                        WorkspaceIntent.ApplyMultiSelectMaskGroup(
                                            com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT
                                        )
                                    )
                                }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = {
                                    Text(
                                        "Mask: Cut Out Top from Bottom (Exclude)",
                                        fontSize = 11.sp,
                                        color = CoralDanger,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                onClick = {
                                    showMultiMoreMenu = false
                                    onIntent(
                                        WorkspaceIntent.ApplyMultiSelectMaskGroup(
                                            com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT
                                        )
                                    )
                                }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = {
                                    Text(
                                        "Merge Selected Layers",
                                        fontSize = 11.sp,
                                        color = ElectricCyan,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                onClick = {
                                    showMultiMoreMenu = false
                                    onIntent(WorkspaceIntent.MergeMultiSelectedLayers)
                                }
                            )
                        }
                        androidx.compose.material3.DropdownMenuItem(
                            text = {
                                Text(
                                    "Duplicate Selected (${multiSelectedLayerIds.size})",
                                    fontSize = 11.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            onClick = {
                                showMultiMoreMenu = false
                                onIntent(WorkspaceIntent.DuplicateMultiSelectedLayers)
                            }
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = {
                                Text(
                                    "Delete Selected (${multiSelectedLayerIds.size})",
                                    fontSize = 11.sp,
                                    color = CoralDanger,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            onClick = {
                                showMultiMoreMenu = false
                                onIntent(WorkspaceIntent.DeleteMultiSelectedLayers)
                            }
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(CardSurface)
                        .clickable { onIntent(WorkspaceIntent.ClearMultiSelectedLayers) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Clear Selection", tint = TextSecondary, modifier = Modifier.size(13.dp))
                }
            }
        }

        // 2. Compact Opacity & Blend Row
        if (activeLayer != null) {
            val activeMaskMode = activeLayer.effectiveMaskMode()
            val isClipActive = activeMaskMode == com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT
            val isExcludeActive = activeMaskMode == com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT
            val isPopOutActive = activeMaskMode == com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(9.dp))
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth().heightIn(max = 38.dp)) {
                    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                        value = activeLayer.opacity.coerceIn(0.05f, 1f),
                        onValueChange = { onIntent(WorkspaceIntent.UpdateActiveLayerOpacity(it)) },
                        label = "Opacity • ${activeLayer.blendMode.label}",
                        valueRange = 0.05f..1f,
                        step = 0.01f,
                        unitSuffix = "%",
                        accentColor = ZenithEmerald
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 38.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BlendModeDropdown(
                        currentMode = activeLayer.blendMode,
                        onSelectMode = { mode ->
                            onIntent(WorkspaceIntent.UpdateActiveLayerBlendMode(mode))
                        },
                        compact = true,
                        modifier = Modifier.weight(1f),
                        testTagPrefix = "layers_blend_dropdown"
                    )

                    MiniTogglePill(
                        label = "Clip",
                        active = isClipActive,
                        onClick = {
                            val next = if (isClipActive) {
                                com.zenith.studio.data.models.LayerMaskMode.NONE
                            } else {
                                com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT
                            }
                            onIntent(WorkspaceIntent.SetLayerMaskMode(activeLayer.id, next))
                        }
                    )
                    MiniTogglePill(
                        label = "Pop",
                        active = isPopOutActive,
                        onClick = {
                            val next = if (isPopOutActive) {
                                com.zenith.studio.data.models.LayerMaskMode.NONE
                            } else {
                                com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT
                            }
                            onIntent(WorkspaceIntent.SetLayerMaskMode(activeLayer.id, next))
                        }
                    )
                    MiniTogglePill(
                        label = "Excl",
                        active = isExcludeActive,
                        onClick = {
                            val next = if (isExcludeActive) {
                                com.zenith.studio.data.models.LayerMaskMode.NONE
                            } else {
                                com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT
                            }
                            onIntent(WorkspaceIntent.SetLayerMaskMode(activeLayer.id, next))
                        }
                    )
                    MiniTogglePill(
                        label = "αLock",
                        active = activeLayer.alphaLock,
                        onClick = { onIntent(WorkspaceIntent.ToggleActiveLayerAlphaLock(!activeLayer.alphaLock)) }
                    )
                    MiniHudActionIconButton(
                        icon = Icons.AutoMirrored.Filled.MergeType,
                        contentDescription = "Merge Down",
                        tint = ElectricCyan,
                        testTag = "btn_layer_merge_down",
                        onClick = { onIntent(WorkspaceIntent.MergeActiveLayerDown) }
                    )
                    MiniHudActionIconButton(
                        icon = Icons.Default.Delete,
                        contentDescription = "Delete Layer",
                        tint = CoralDanger,
                        testTag = "btn_layer_delete_active",
                        onClick = { onIntent(WorkspaceIntent.DeleteLayer(activeLayer.id)) }
                    )
                }
            }
        }

        // 3. Scrollable Layer List (LazyColumn) with collapsible group folder filtering
        if (artboard.layers.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No layers yet.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            val haptics = LocalHapticFeedback.current
            val density = LocalDensity.current
            val spacingPx = with(density) { 4.dp.toPx() }
            val defaultCardHeightPx = with(density) { 40.dp.toPx() }
            val cardHeights = remember { mutableStateMapOf<String, Float>() }
            var draggedLayerId by remember { mutableStateOf<String?>(null) }
            var draggedOffsetY by remember { mutableFloatStateOf(0f) }

            val latestLayers by rememberUpdatedState(artboard.layers)
            val latestOnIntent by rememberUpdatedState(onIntent)

            val collapsedGroupIds = remember(artboard.layers) {
                artboard.layers.filter { it.kind == LayerKind.GROUP && !it.isGroupExpanded }.map { it.id }.toSet()
            }
            val groupChildCounts = remember(artboard.layers) {
                artboard.layers.filter { it.parentGroupId != null }
                    .groupingBy { it.parentGroupId!! }
                    .eachCount()
            }
            val visibleReversedLayers = remember(artboard.layers, collapsedGroupIds) {
                artboard.layers.reversed().filter { layer ->
                    layer.parentGroupId == null || layer.parentGroupId !in collapsedGroupIds
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(
                    items = visibleReversedLayers,
                    key = { it.id }
                ) { layer ->
                    val isDragged = draggedLayerId == layer.id
                    LayerItemRow(
                        layer = layer,
                        isSelected = layer.id == selectedLayerId,
                        onIntent = onIntent,
                        isDragging = isDragged,
                        isMultiSelected = layer.id in multiSelectedLayerIds,
                        multiSelectActive = multiSelectActive,
                        childCount = groupChildCounts[layer.id] ?: 0,
                        styleClipboardState = styleClipboardState,
                        onPickReplaceMedia = onPickGalleryAsset,
                        modifier = Modifier
                            .zIndex(if (isDragged) 10f else 0f)
                            .onSizeChanged { sz ->
                                if (sz.height > 0) {
                                    cardHeights[layer.id] = sz.height.toFloat()
                                }
                            }
                            .graphicsLayer {
                                translationY = if (isDragged) draggedOffsetY else 0f
                                scaleX = if (isDragged) 1.03f else 1f
                                scaleY = if (isDragged) 1.03f else 1f
                                shadowElevation = if (isDragged) 16f else 0f
                            }
                            .pointerInput(layer.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        draggedLayerId = layer.id
                                        draggedOffsetY = 0f
                                        latestOnIntent(WorkspaceIntent.RecordUndoSnapshot)
                                        latestOnIntent(WorkspaceIntent.SelectLayer(layer.id))
                                        latestOnIntent(WorkspaceIntent.SetInteracting(true))
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        if (draggedLayerId != layer.id) return@detectDragGesturesAfterLongPress
                                        draggedOffsetY += dragAmount.y

                                        val curList = latestLayers
                                        val actualIdx = curList.indexOfFirst { it.id == layer.id }
                                        if (actualIdx == -1) return@detectDragGesturesAfterLongPress

                                        val visualIdx = curList.lastIndex - actualIdx
                                        val stepPx = (cardHeights[layer.id] ?: defaultCardHeightPx) + spacingPx
                                        val halfStep = (stepPx * 0.5f).coerceAtLeast(16f)

                                        if (draggedOffsetY > halfStep && visualIdx < curList.lastIndex) {
                                            val targetActualIdx = actualIdx - 1
                                            if (targetActualIdx >= 0) {
                                                val neighborId = curList[targetActualIdx].id
                                                val neighborStep = (cardHeights[neighborId] ?: defaultCardHeightPx) + spacingPx
                                                latestOnIntent(
                                                    WorkspaceIntent.ReorderLayer(
                                                        fromLayerIndex = actualIdx,
                                                        toLayerIndex = targetActualIdx,
                                                        commitToUndo = false
                                                    )
                                                )
                                                draggedOffsetY -= neighborStep
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        } else if (draggedOffsetY < -halfStep && visualIdx > 0) {
                                            val targetActualIdx = actualIdx + 1
                                            if (targetActualIdx <= curList.lastIndex) {
                                                val neighborId = curList[targetActualIdx].id
                                                val neighborStep = (cardHeights[neighborId] ?: defaultCardHeightPx) + spacingPx
                                                latestOnIntent(
                                                    WorkspaceIntent.ReorderLayer(
                                                        fromLayerIndex = actualIdx,
                                                        toLayerIndex = targetActualIdx,
                                                        commitToUndo = false
                                                    )
                                                )
                                                draggedOffsetY += neighborStep
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        draggedLayerId = null
                                        draggedOffsetY = 0f
                                        latestOnIntent(WorkspaceIntent.SetInteracting(false))
                                    },
                                    onDragCancel = {
                                        draggedLayerId = null
                                        draggedOffsetY = 0f
                                        latestOnIntent(WorkspaceIntent.SetInteracting(false))
                                    }
                                )
                            }
                    )
                }
            }
        }
    }
}

/**
 * Bottom Inspector Panel for `LayerKind.GROUP` (`BottomInspectorSheet.EDIT_GROUP`):
 * Allows editing Group Name, Group Opacity, Group Blend Mode, Group Scale/Rotation,
 * applying group-wide `Border & Shadow` and `Effects` (e.g., `#40 Reeded Glass` across all child layers),
 * or ungrouping/merging the folder.
 */
@Composable
fun EditGroupInspectorSheet(
    activeLayer: LayerModel?,
    artboard: ArtboardModel,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val maxHeight = LocalToolPanelMaxHeightDp.current
    if (activeLayer == null || activeLayer.kind != LayerKind.GROUP) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(ElevatedSlate)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Select a Layer Group folder to edit group properties.", color = TextMuted, fontSize = 12.sp)
        }
        return
    }

    val children = remember(artboard.layers, activeLayer.id) {
        artboard.layers.filter { it.parentGroupId == activeLayer.id }
    }
    var groupName by remember(activeLayer.id, activeLayer.name) { mutableStateOf(activeLayer.name) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("sheet_edit_group"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(18.dp))
                Text(
                    text = "EDIT GROUP • ${children.size} CHILD LAYER(S)",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZenithEmerald,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = { onIntent(WorkspaceIntent.UngroupLayerFolder(activeLayer.id)) },
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = ElectricCyan),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Ungroup", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onIntent(WorkspaceIntent.MergeLayerDown(activeLayer.id)) },
                    colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Merge Group", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        OutlinedTextField(
            value = groupName,
            onValueChange = {
                groupName = it
                onIntent(WorkspaceIntent.RenameLayerById(activeLayer.id, it))
            },
            label = { Text("Group Folder Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
            value = activeLayer.opacity.coerceIn(0.05f, 1f),
            onValueChange = { onIntent(WorkspaceIntent.UpdateActiveLayerOpacity(it)) },
            label = "Group Master Opacity",
            valueRange = 0.05f..1f,
            step = 0.01f,
            unitSuffix = "%",
            accentColor = ZenithEmerald
        )

        com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
            value = activeLayer.transform.rotation,
            onValueChange = { onIntent(WorkspaceIntent.UpdateTransformFields(rotation = it)) },
            label = "Group Rotation",
            valueRange = -180f..180f,
            step = 1f,
            unitSuffix = "°",
            accentColor = ElectricCyan
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.BORDER_SHADOW)) },
                colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = TextPrimary),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Group Borders & Shadow", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.EFFECTS)) },
                colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = ElectricCyan),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Group Effects (#40 Glass)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun BatchPillButton(
    label: String,
    bgColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 9.5.sp,
            color = textColor,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}

@Composable
private fun MiniHudActionIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun MiniTogglePill(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) ActiveBorderWhite else ObsidianBackground)
            .border(1.dp, if (active) ZenithEmerald else HairlineBorder, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = if (active) ObsidianBackground else TextSecondary,
            fontWeight = FontWeight.Bold
        )
    }
}
