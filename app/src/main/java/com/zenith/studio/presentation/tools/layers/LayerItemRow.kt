package com.zenith.studio.presentation.tools.layers

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Polyline
import androidx.compose.material.icons.filled.SubdirectoryArrowRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.Image
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurfaceElevated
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
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerMaskMode
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.presentation.workspace.WorkspaceIntent

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LayerItemRow(
    layer: LayerModel,
    isSelected: Boolean,
    onIntent: (WorkspaceIntent) -> Unit,
    isDragging: Boolean = false,
    isMultiSelected: Boolean = false,
    multiSelectActive: Boolean = false,
    childCount: Int = 0,
    styleClipboardState: com.zenith.studio.presentation.workspace.StyleClipboardState = com.zenith.studio.presentation.workspace.StyleClipboardState.Empty,
    onPickReplaceMedia: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showMaskSubMenu by remember { mutableStateOf(false) }
    var showPasteStyleSubMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember(layer.name) { mutableStateOf(layer.name) }
    val effectiveMask = layer.effectiveMaskMode()

    val borderColor = when {
        isDragging -> ZenithEmerald
        isMultiSelected -> ElectricCyan
        isSelected -> ActiveBorderWhite
        else -> HairlineBorder
    }
    val rowBg = when {
        isMultiSelected -> ElectricCyan.copy(alpha = 0.14f)
        layer.kind == LayerKind.GROUP -> ElevatedSlate
        else -> CardSurface
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = ElevatedSlate,
            title = {
                Text(
                    text = "Rename Layer",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        singleLine = true,
                        label = { Text("Layer Name", fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ZenithEmerald,
                            unfocusedBorderColor = HairlineBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = ZenithEmerald
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_rename_layer_${layer.id}")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = renameDraft.trim()
                        if (trimmed.isNotEmpty()) {
                            onIntent(WorkspaceIntent.RenameLayerById(layer.id, trimmed))
                        }
                        showRenameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZenithEmerald,
                        contentColor = ObsidianBackground
                    ),
                    modifier = Modifier.testTag("btn_confirm_rename_${layer.id}")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (layer.parentGroupId != null) {
            Box(
                modifier = Modifier
                    .width(18.dp)
                    .height(40.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(ZenithEmerald.copy(alpha = 0.55f))
                )
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(rowBg)
                .border(
                    width = if (isSelected || isDragging || isMultiSelected) 1.5.dp else 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(10.dp)
                )
                .combinedClickable(
                    onClick = {
                        if (multiSelectActive) {
                            onIntent(WorkspaceIntent.ToggleLayerMultiSelect(layer.id))
                        } else {
                            onIntent(WorkspaceIntent.SelectLayer(layer.id))
                        }
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onIntent(WorkspaceIntent.ToggleLayerMultiSelect(layer.id))
                    }
                )
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .testTag("layer_item_row_${layer.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (multiSelectActive) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isMultiSelected) ElectricCyan else ObsidianBackground)
                        .border(1.dp, if (isMultiSelected) ElectricCyan else HairlineBorder, RoundedCornerShape(5.dp))
                        .clickable { onIntent(WorkspaceIntent.ToggleLayerMultiSelect(layer.id)) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isMultiSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = ObsidianBackground,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(5.dp))
            } else {
                Icon(
                    imageVector = Icons.Default.DragIndicator,
                    contentDescription = "Hold and drag to reorder layer",
                    tint = if (isDragging) ZenithEmerald else TextMuted,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
            }

            if (layer.kind == LayerKind.GROUP) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .clickable { onIntent(WorkspaceIntent.ToggleGroupExpanded(layer.id)) }
                        .testTag("btn_group_expand_${layer.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (layer.isGroupExpanded) {
                            Icons.Default.KeyboardArrowDown
                        } else {
                            Icons.AutoMirrored.Filled.KeyboardArrowRight
                        },
                        contentDescription = if (layer.isGroupExpanded) "Collapse Group" else "Expand Group",
                        tint = ZenithEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Icon(
                    imageVector = if (layer.isGroupExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                    contentDescription = null,
                    tint = ZenithEmerald,
                    modifier = Modifier.size(18.dp)
                )
            } else if (layer.kind == LayerKind.ADJUSTMENT) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(20.dp)
                )
            } else if (layer.kind == LayerKind.IMAGE) {
                val thumbImg = remember(layer.imageUri, layer.backupDataUrl) {
                    com.zenith.studio.data.repository.AssetImportEngine
                        .getThumbnailBitmap(layer.imageUri, layer.backupDataUrl)
                        ?.asImageBitmap()
                }
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(CardSurfaceElevated)
                        .border(1.dp, ActiveBorderWhite.copy(alpha = 0.65f), RoundedCornerShape(5.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbImg != null) {
                        Image(
                            bitmap = thumbImg,
                            contentDescription = "${layer.name} thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(layer.fill.solidColorArgb.toInt()))
                        .border(1.dp, ActiveBorderWhite, CircleShape)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))
            if (effectiveMask != LayerMaskMode.NONE) {
                val badgeBg = when (effectiveMask) {
                    LayerMaskMode.CLIP_INTERSECT -> ZenithEmerald
                    LayerMaskMode.SELECTIVE_POP_OUT -> ElectricCyan
                    else -> CoralDanger
                }
                val badgeLabel = when (effectiveMask) {
                    LayerMaskMode.CLIP_INTERSECT -> "↳ CLIP"
                    LayerMaskMode.SELECTIVE_POP_OUT -> "✦ POP"
                    else -> "⊘ EXCL"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(badgeBg.copy(alpha = 0.22f))
                        .border(0.75.dp, badgeBg, RoundedCornerShape(4.dp))
                        .then(
                            if (effectiveMask == LayerMaskMode.SELECTIVE_POP_OUT) {
                                Modifier.clickable {
                                    onIntent(WorkspaceIntent.SelectLayer(layer.id))
                                    onIntent(WorkspaceIntent.SetSelectiveMaskWindowOpen(true))
                                }
                            } else Modifier
                        )
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = badgeLabel,
                        fontSize = 8.5.sp,
                        color = badgeBg,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = if (layer.kind == LayerKind.GROUP && childCount > 0 && !layer.name.contains("(")) {
                    "${layer.name} ($childCount)"
                } else {
                    layer.name
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (layer.kind == LayerKind.IMAGE) {
                val isHd = layer.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL
                val qBadgeColor = if (isHd) ZenithEmerald else ElectricCyan
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(qBadgeColor.copy(alpha = 0.18f))
                        .border(0.75.dp, qBadgeColor, RoundedCornerShape(5.dp))
                        .clickable {
                            val nextMode = if (isHd) {
                                com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY
                            } else {
                                com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL
                            }
                            onIntent(WorkspaceIntent.SetLayerImageQualityMode(layer.id, nextMode))
                        }
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                        .testTag("badge_layer_quality_${layer.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isHd) "HD" else "Proxy",
                        fontSize = 8.5.sp,
                        color = qBadgeColor,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(modifier = Modifier.width(3.dp))
            }
            Spacer(modifier = Modifier.width(2.dp))

            // Visibility Button
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onIntent(WorkspaceIntent.ToggleLayerVisibility(layer.id)) }
                    .testTag("btn_layer_vis_${layer.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = "Visibility",
                    tint = if (layer.visible) TextPrimary else TextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }

            // Lock Button
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onIntent(WorkspaceIntent.ToggleLayerLock(layer.id)) }
                    .testTag("btn_layer_lock_${layer.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (layer.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = "Lock",
                    tint = if (layer.locked) ZenithEmerald else TextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }

            // Three-Dots (⋮) Layer Action Menu Button
            Box {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            showMaskSubMenu = false
                            showOverflowMenu = true
                        }
                        .testTag("btn_layer_more_${layer.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Layer Actions Menu",
                        tint = TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }

                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = {
                        showOverflowMenu = false
                        showMaskSubMenu = false
                    },
                    modifier = Modifier
                        .width(210.dp)
                        .background(ElevatedSlate)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                ) {
                    val compactPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp)

                    if (showMaskSubMenu) {
                        DropdownMenuItem(
                            text = { Text("← Back to Actions", fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.Bold) },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(28.dp),
                            onClick = { showMaskSubMenu = false }
                        )
                        HorizontalDivider(color = HairlineBorder)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "None (Unmasked)",
                                    fontSize = 11.5.sp,
                                    color = if (effectiveMask == LayerMaskMode.NONE) ZenithEmerald else TextPrimary,
                                    fontWeight = if (effectiveMask == LayerMaskMode.NONE) FontWeight.ExtraBold else FontWeight.Medium
                                )
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(32.dp).testTag("menu_mask_none_${layer.id}"),
                            onClick = {
                                showOverflowMenu = false
                                showMaskSubMenu = false
                                onIntent(WorkspaceIntent.SetLayerMaskMode(layer.id, LayerMaskMode.NONE))
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Clip Inside Below (Intersect)",
                                    fontSize = 11.5.sp,
                                    color = if (effectiveMask == LayerMaskMode.CLIP_INTERSECT) ZenithEmerald else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.SubdirectoryArrowRight, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(32.dp).testTag("menu_mask_clip_${layer.id}"),
                            onClick = {
                                showOverflowMenu = false
                                showMaskSubMenu = false
                                onIntent(WorkspaceIntent.SetLayerMaskMode(layer.id, LayerMaskMode.CLIP_INTERSECT))
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Cut Out / Subtract Below",
                                    fontSize = 11.5.sp,
                                    color = if (effectiveMask == LayerMaskMode.SUBTRACT_CUTOUT) CoralDanger else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.ContentCut, contentDescription = null, tint = CoralDanger, modifier = Modifier.size(14.dp))
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(32.dp).testTag("menu_mask_exclude_${layer.id}"),
                            onClick = {
                                showOverflowMenu = false
                                showMaskSubMenu = false
                                onIntent(WorkspaceIntent.SetLayerMaskMode(layer.id, LayerMaskMode.SUBTRACT_CUTOUT))
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Selective Mask (Pop-Out)",
                                    fontSize = 11.5.sp,
                                    color = if (effectiveMask == LayerMaskMode.SELECTIVE_POP_OUT) ElectricCyan else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(14.dp))
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(32.dp).testTag("menu_mask_selective_${layer.id}"),
                            onClick = {
                                showOverflowMenu = false
                                showMaskSubMenu = false
                                onIntent(WorkspaceIntent.SelectLayer(layer.id))
                                onIntent(WorkspaceIntent.SetLayerMaskMode(layer.id, LayerMaskMode.SELECTIVE_POP_OUT))
                            }
                        )
                    } else if (showPasteStyleSubMenu) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "← Back to Layer Menu",
                                    fontSize = 11.5.sp,
                                    color = ElectricCyan,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(34.dp).testTag("menu_paste_style_back_${layer.id}"),
                            onClick = { showPasteStyleSubMenu = false }
                        )
                        HorizontalDivider(color = HairlineBorder)
                        com.zenith.studio.presentation.workspace.PasteStyleTarget.entries.forEach { target ->
                            val enabled = styleClipboardState.canPasteTarget(target)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = target.label,
                                        fontSize = 11.5.sp,
                                        color = if (enabled) {
                                            if (target == com.zenith.studio.presentation.workspace.PasteStyleTarget.ALL_STYLE) ZenithEmerald else TextPrimary
                                        } else TextMuted,
                                        fontWeight = if (target == com.zenith.studio.presentation.workspace.PasteStyleTarget.ALL_STYLE) FontWeight.ExtraBold else FontWeight.SemiBold
                                    )
                                },
                                enabled = enabled,
                                contentPadding = compactPadding,
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("menu_paste_style_${target.name.lowercase()}_${layer.id}"),
                                onClick = {
                                    showOverflowMenu = false
                                    showPasteStyleSubMenu = false
                                    onIntent(WorkspaceIntent.PasteLayerStyle(layer.id, target))
                                }
                            )
                        }
                    } else {
                        // Rename Layer at the very top
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Rename Layer",
                                    fontSize = 11.5.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(30.dp).testTag("menu_rename_layer_${layer.id}"),
                            onClick = {
                                showOverflowMenu = false
                                renameDraft = layer.name
                                showRenameDialog = true
                            }
                        )

                        HorizontalDivider(color = HairlineBorder)

                        // Compact 4-Icon Quick-Action Top Strip: Flip H | Flip V | Duplicate | Merge Down
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(CardSurface)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                                    .clickable {
                                        showOverflowMenu = false
                                        onIntent(WorkspaceIntent.FlipLayerById(layer.id, horizontal = true))
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Flip, contentDescription = "Flip Horizontal", tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(CardSurface)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                                    .clickable {
                                        showOverflowMenu = false
                                        onIntent(WorkspaceIntent.FlipLayerById(layer.id, horizontal = false))
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Flip, contentDescription = "Flip Vertical", tint = ElectricCyan, modifier = Modifier.size(14.dp).rotate(90f))
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(CardSurface)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                                    .clickable {
                                        showOverflowMenu = false
                                        onIntent(WorkspaceIntent.DuplicateLayerById(layer.id))
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Layer", tint = TextPrimary, modifier = Modifier.size(13.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(CardSurface)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                                    .clickable {
                                        showOverflowMenu = false
                                        onIntent(WorkspaceIntent.MergeLayerDown(layer.id))
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = "Merge Down", tint = ElectricCyan, modifier = Modifier.size(14.dp))
                            }
                        }

                        HorizontalDivider(color = HairlineBorder)

                        // Copy Layer Style & Granular Paste Style Submenu
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Copy Layer Style",
                                    fontSize = 11.5.sp,
                                    color = ElectricCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(14.dp))
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(34.dp).testTag("menu_copy_layer_style_${layer.id}"),
                            onClick = {
                                showOverflowMenu = false
                                showPasteStyleSubMenu = false
                                onIntent(WorkspaceIntent.CopyLayerStyle(layer.id))
                            }
                        )

                        val canPasteAnyStyle = styleClipboardState.hasLayerStyle() || styleClipboardState.hasEffectsClipboard()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (canPasteAnyStyle) "Paste Style ▸" else "Paste Style (Empty)",
                                    fontSize = 11.5.sp,
                                    color = if (canPasteAnyStyle) ZenithEmerald else TextMuted,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            enabled = canPasteAnyStyle,
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = if (canPasteAnyStyle) ZenithEmerald else TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(34.dp).testTag("menu_paste_style_trigger_${layer.id}"),
                            onClick = {
                                showPasteStyleSubMenu = true
                            }
                        )

                        HorizontalDivider(color = HairlineBorder)

                        if (layer.kind == LayerKind.SHAPE || layer.kind == LayerKind.BEZIER) {
                            val isShape = layer.kind == LayerKind.SHAPE
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isShape) "Convert → Bezier" else "Convert → Shape",
                                        fontSize = 11.5.sp,
                                        color = ZenithEmerald,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Polyline, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                                },
                                contentPadding = compactPadding,
                                modifier = Modifier.height(30.dp),
                                onClick = {
                                    showOverflowMenu = false
                                    onIntent(WorkspaceIntent.ConvertLayerShapeBezier(layer.id))
                                }
                            )
                        }

                        if (layer.kind == LayerKind.IMAGE) {
                            val isHd = layer.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isHd) "Proxy Mode (Fast)" else "HD Focus (100% Original Quality)",
                                        fontSize = 11.sp,
                                        color = if (isHd) ElectricCyan else ZenithEmerald,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = null,
                                        tint = if (isHd) ElectricCyan else ZenithEmerald,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                contentPadding = compactPadding,
                                modifier = Modifier.height(30.dp).testTag("menu_toggle_hd_focus_${layer.id}"),
                                onClick = {
                                    showOverflowMenu = false
                                    val nextMode = if (isHd) {
                                        com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY
                                    } else {
                                        com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL
                                    }
                                    onIntent(WorkspaceIntent.SetLayerImageQualityMode(layer.id, nextMode))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Replace Media", fontSize = 11.5.sp, color = ElectricCyan, fontWeight = FontWeight.Bold) },
                                leadingIcon = {
                                    Icon(Icons.Default.Image, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(14.dp))
                                },
                                contentPadding = compactPadding,
                                modifier = Modifier.height(30.dp),
                                onClick = {
                                    showOverflowMenu = false
                                    onIntent(WorkspaceIntent.RequestReplaceLayerMedia(layer.id))
                                    onPickReplaceMedia?.invoke()
                                }
                            )
                        }

                        if (layer.kind == LayerKind.GROUP) {
                            DropdownMenuItem(
                                text = { Text("Ungroup Folder", fontSize = 11.5.sp, color = ElectricCyan, fontWeight = FontWeight.Bold) },
                                leadingIcon = {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(14.dp))
                                },
                                contentPadding = compactPadding,
                                modifier = Modifier.height(30.dp),
                                onClick = {
                                    showOverflowMenu = false
                                    onIntent(WorkspaceIntent.UngroupLayerFolder(layer.id))
                                }
                            )
                        }

                        DropdownMenuItem(
                            text = { Text("Save to Elements", fontSize = 11.5.sp, color = ZenithEmerald, fontWeight = FontWeight.Bold) },
                            leadingIcon = {
                                Icon(Icons.Default.Extension, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(30.dp).testTag("menu_save_to_elements_${layer.id}"),
                            onClick = {
                                showOverflowMenu = false
                                onIntent(WorkspaceIntent.SelectLayer(layer.id))
                                onIntent(WorkspaceIntent.SaveActiveLayerToElements)
                            }
                        )

                        DropdownMenuItem(
                            text = { Text("Rasterize Layer", fontSize = 11.5.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = {
                                Icon(Icons.Default.Layers, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(30.dp),
                            onClick = {
                                showOverflowMenu = false
                                onIntent(WorkspaceIntent.RasterizeLayerById(layer.id))
                            }
                        )

                        DropdownMenuItem(
                            text = { Text("Multi-Select", fontSize = 11.5.sp, color = TextSecondary) },
                            leadingIcon = {
                                Icon(Icons.Default.Check, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(30.dp),
                            onClick = {
                                showOverflowMenu = false
                                onIntent(WorkspaceIntent.ToggleLayerMultiSelect(layer.id))
                            }
                        )

                        // Dedicated Mask Layer ▸ row right above Delete Layer
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = when (effectiveMask) {
                                        LayerMaskMode.CLIP_INTERSECT -> "Mask Layer (Clip) ▸"
                                        LayerMaskMode.SELECTIVE_POP_OUT -> "Mask Layer (Pop-Out) ▸"
                                        LayerMaskMode.SUBTRACT_CUTOUT, LayerMaskMode.REVERSE_CLIP -> "Mask Layer (Exclude) ▸"
                                        LayerMaskMode.NONE -> "Mask Layer ▸"
                                    },
                                    fontSize = 11.5.sp,
                                    color = if (effectiveMask != LayerMaskMode.NONE) ZenithEmerald else ElectricCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.SubdirectoryArrowRight,
                                    contentDescription = null,
                                    tint = if (effectiveMask != LayerMaskMode.NONE) ZenithEmerald else ElectricCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(30.dp).testTag("menu_mask_layer_${layer.id}"),
                            onClick = {
                                showMaskSubMenu = true
                            }
                        )

                        HorizontalDivider(color = HairlineBorder)

                        DropdownMenuItem(
                            text = { Text("Delete Layer", fontSize = 11.5.sp, color = CoralDanger, fontWeight = FontWeight.Bold) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = CoralDanger, modifier = Modifier.size(14.dp))
                            },
                            contentPadding = compactPadding,
                            modifier = Modifier.height(30.dp),
                            onClick = {
                                showOverflowMenu = false
                                onIntent(WorkspaceIntent.DeleteLayer(layer.id))
                            }
                        )
                    }
                }
            }
        }
    }
}
