package com.zenithstudio.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState

/**
 * Cleaned Workspace Top App Bar (`<200 LOC`).
 * Houses Back, Undo, Redo, Collapse/Expand Tool Dock, Layers Drawer, Swap Dock Side (Left <-> Right), and Export.
 */
@Composable
fun WorkspaceTopAppBar(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeArtboard = state.document.activeArtboard
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp > configuration.screenHeightDp
    val shelfTopPadding = if (isLandscape) 2.dp else 36.dp
    val shelfVerticalPadding = if (isLandscape) 2.dp else 4.dp
    val topBarHeight = com.example.ui.theme.StudioThemeManager.uiTopBarHeightDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val iconSize = com.example.ui.theme.StudioThemeManager.uiToolbarIconSizeDp.dp
    val btnHeight = (topBarHeight - 8.dp).coerceIn(28.dp, 54.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(ElevatedSlate)
            .let { if (borderW > 0.dp) it.border(width = borderW, color = HairlineBorder) else it }
            .padding(top = shelfTopPadding)
            .height(topBarHeight)
            .padding(horizontal = 8.dp, vertical = shelfVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left Utility Group: Home/Back, Undo, Redo, Collapse Dock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TopActionIconBox(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                tint = TextPrimary,
                onClick = { onIntent(WorkspaceIntent.ExitToDashboard) },
                tag = "btn_back_dashboard"
            )
            TopActionIconBox(
                icon = Icons.AutoMirrored.Filled.Undo,
                tint = if (state.canUndo) TextPrimary else TextMuted,
                onClick = { if (state.canUndo) onIntent(WorkspaceIntent.Undo) },
                tag = "btn_undo"
            )
            TopActionIconBox(
                icon = Icons.AutoMirrored.Filled.Redo,
                tint = if (state.canRedo) TextPrimary else TextMuted,
                onClick = { if (state.canRedo) onIntent(WorkspaceIntent.Redo) },
                tag = "btn_redo"
            )
            TopActionIconBox(
                icon = if (state.isToolDockCollapsed) Icons.Default.Menu else Icons.AutoMirrored.Filled.MenuOpen,
                tint = if (state.isToolDockCollapsed) ObsidianBackground else ZenithEmerald,
                isSelected = state.isToolDockCollapsed,
                onClick = { onIntent(WorkspaceIntent.ToggleToolDockCollapsed) },
                tag = "btn_toggle_tool_dock"
            )
        }

        // Center Group: Layers Pill with count badge + Quick HD Focus Toggle when Image Layer Selected
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .height(btnHeight)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(if (state.isLayerDrawerOpen) ActiveBorderWhite else CardSurface)
                    .let {
                        if (borderW > 0.dp) it.border(borderW, HairlineBorder, RoundedCornerShape(btnRadius)) else it
                    }
                    .clickable { onIntent(WorkspaceIntent.ToggleLayerDrawer) }
                    .padding(horizontal = 8.dp)
                    .testTag("btn_top_layers"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = "Layers",
                    tint = if (state.isLayerDrawerOpen) ObsidianBackground else TextPrimary,
                    modifier = Modifier.size((iconSize - 1.dp).coerceAtLeast(12.dp))
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Layers",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    color = if (state.isLayerDrawerOpen) ObsidianBackground else TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (state.isLayerDrawerOpen) ObsidianBackground else CardSurfaceElevated)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${activeArtboard.layers.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isLayerDrawerOpen) ActiveBorderWhite else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            val selectedLayer = state.document.activeLayer
            if (selectedLayer != null && selectedLayer.kind == com.zenith.studio.data.models.LayerKind.IMAGE) {
                Spacer(modifier = Modifier.width(6.dp))
                val isHd = selectedLayer.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL
                val pillAccent = if (isHd) ZenithEmerald else ElectricCyan
                Row(
                    modifier = Modifier
                        .height(btnHeight)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isHd) ZenithEmerald.copy(alpha = 0.22f) else CardSurface)
                        .border(1.dp, pillAccent, RoundedCornerShape(btnRadius))
                        .clickable {
                            val nextMode = if (isHd) {
                                com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY
                            } else {
                                com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL
                            }
                            onIntent(WorkspaceIntent.SetLayerImageQualityMode(selectedLayer.id, nextMode))
                        }
                        .padding(horizontal = 8.dp)
                        .testTag("btn_top_image_hd_focus_toggle"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isHd) "HD Focus" else "Proxy",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(10.5f, androidx.compose.ui.unit.TextUnitType.Sp)),
                        color = pillAccent,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }

        // Right Controls Group: Swap Dock Side + Export CTA Button (never clips off right edge)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TopActionIconBox(
                icon = Icons.Default.SwapHoriz,
                tint = if (state.isToolDockOnRight) ObsidianBackground else ElectricCyan,
                isSelected = state.isToolDockOnRight,
                onClick = { onIntent(WorkspaceIntent.ToggleToolDockSide) },
                tag = "btn_swap_dock_side"
            )

            Row(
                modifier = Modifier
                    .height(btnHeight)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ZenithEmerald)
                    .clickable { onIntent(WorkspaceIntent.SetExportDialogOpen(true)) }
                    .padding(horizontal = 10.dp)
                    .testTag("btn_export_project"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "Export",
                    tint = ObsidianBackground,
                    modifier = Modifier.size((iconSize - 1.dp).coerceAtLeast(12.dp))
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Export",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    color = ObsidianBackground,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TopActionIconBox(
    icon: ImageVector,
    tint: Color,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    tag: String
) {
    val topBarHeight = com.example.ui.theme.StudioThemeManager.uiTopBarHeightDp.dp
    val boxSize = (topBarHeight - 8.dp).coerceIn(28.dp, 50.dp)
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val iconSize = com.example.ui.theme.StudioThemeManager.uiToolbarIconSizeDp.dp
    Box(
        modifier = Modifier
            .size(boxSize)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (isSelected) ActiveBorderWhite else CardSurface)
            .let {
                if (borderW > 0.dp) {
                    it.border(borderW, if (isSelected) ActiveBorderWhite else HairlineBorder, RoundedCornerShape(btnRadius))
                } else it
            }
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = tag, tint = tint, modifier = Modifier.size(iconSize))
    }
}

