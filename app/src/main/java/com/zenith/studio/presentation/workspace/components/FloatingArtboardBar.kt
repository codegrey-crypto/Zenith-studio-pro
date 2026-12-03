package com.zenith.studio.presentation.workspace.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState

@Composable
fun FloatingArtboardBar(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeArtboard = state.document.activeArtboard
    val artboards = state.document.artboards
    val activeIdx = state.document.activeArtboardIndex
    var editingIndex by remember { mutableIntStateOf(-1) }
    var editingName by remember { mutableStateOf("") }

    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp.coerceAtLeast(1.dp)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Floating Artboard Controller Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Artboard Selector Pill ("ARTBOARD 1" with chevron-down)
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ElevatedSlate.copy(alpha = 0.95f))
                    .border(
                        width = borderW,
                        color = if (state.isArtboardPopoverOpen) ZenithEmerald else HairlineBorder,
                        shape = RoundedCornerShape(btnRadius)
                    )
                    .clickable { onIntent(WorkspaceIntent.SetArtboardPopoverOpen(!state.isArtboardPopoverOpen)) }
                    .padding(horizontal = 10.dp)
                    .testTag("btn_floating_artboard_pill"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.DashboardCustomize,
                    contentDescription = "Artboards",
                    tint = ZenithEmerald,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = activeArtboard.name.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (state.isArtboardPopoverOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = "Toggle Project Artboards Popover",
                    tint = TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }

            // Right: Quick Lock Toggle + Focus Selected Layer + Viewport / Canvas Expansion Toggle
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (state.viewport.isLocked) ZenithEmerald else ElevatedSlate.copy(alpha = 0.95f))
                        .border(borderW, if (state.viewport.isLocked) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.ToggleViewportLock) }
                        .testTag("btn_floating_quick_lock"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (state.viewport.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = "Quick Lock Viewport",
                        tint = if (state.viewport.isLocked) ObsidianBackground else TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(ElevatedSlate.copy(alpha = 0.95f))
                        .border(
                            width = borderW,
                            color = if (state.document.selectedLayerId != null) ZenithEmerald.copy(alpha = 0.7f) else HairlineBorder,
                            shape = RoundedCornerShape(btnRadius)
                        )
                        .clickable { onIntent(WorkspaceIntent.FocusSelectedLayer) }
                        .testTag("btn_floating_focus_selection"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Default.CenterFocusStrong,
                        contentDescription = "Focus Selected Layer",
                        tint = if (state.document.selectedLayerId != null) ZenithEmerald else TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(ElevatedSlate.copy(alpha = 0.95f))
                        .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.ResetViewport) }
                        .testTag("btn_floating_viewport_expand"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInFull,
                        contentDescription = "Fit & Expand Canvas Viewport",
                        tint = TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        // Project Artboards Popover Card
        if (state.isArtboardPopoverOpen) {
            Column(
                modifier = Modifier
                    .width(275.dp)
                    .heightIn(max = 320.dp)
                    .clip(RoundedCornerShape(cardRadius))
                    .background(ElevatedSlate)
                    .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "PROJECT ARTBOARDS",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontWeight = FontWeight.ExtraBold
                )

                artboards.forEachIndexed { idx, ab ->
                    val isSelected = idx == activeIdx
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(cardRadius))
                            .background(if (isSelected) CardSurfaceElevated else CardSurface)
                            .border(
                                width = borderW,
                                color = if (isSelected) ZenithEmerald else HairlineBorder,
                                shape = RoundedCornerShape(cardRadius)
                            )
                            .clickable {
                                onIntent(WorkspaceIntent.SelectArtboard(idx))
                                onIntent(WorkspaceIntent.SetArtboardPopoverOpen(false))
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ab.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) ZenithEmerald else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${ab.widthPx} x ${ab.heightPx} px",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onIntent(WorkspaceIntent.DuplicateArtboard(idx)) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Duplicate Artboard",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingIndex = if (editingIndex == idx) -1 else idx
                                        editingName = ab.name
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Rename Artboard",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                if (artboards.size > 1) {
                                    IconButton(
                                        onClick = { onIntent(WorkspaceIntent.DeleteArtboard(idx)) },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete Artboard",
                                            tint = CoralDanger,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (editingIndex == idx) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = editingName,
                                    onValueChange = { editingName = it },
                                    singleLine = true,
                                    shape = RoundedCornerShape(btnRadius),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = ZenithEmerald,
                                        unfocusedBorderColor = HairlineBorder,
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(btnRadius))
                                        .background(ZenithEmerald)
                                        .clickable {
                                            onIntent(WorkspaceIntent.RenameArtboard(idx, editingName))
                                            editingIndex = -1
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = "Save Name", tint = ObsidianBackground, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                // + CREATE NEW ARTBOARD Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(borderW, ActiveBorderWhite.copy(alpha = 0.7f), RoundedCornerShape(btnRadius))
                        .clickable {
                            onIntent(WorkspaceIntent.SetArtboardPopoverOpen(false))
                            onIntent(WorkspaceIntent.SetArtboardManagerOpen(true))
                        }
                        .testTag("btn_create_new_artboard"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "CREATE NEW ARTBOARD",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

