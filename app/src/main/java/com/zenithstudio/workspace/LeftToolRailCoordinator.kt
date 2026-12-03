package com.zenithstudio.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Grid4x4
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.JoinInner
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.StudioTool
import com.zenith.studio.presentation.workspace.WorkspaceIntent

/**
 * Left Navigation Rail Coordinator (`<250 LOC`).
 * Mounts tools in the exact vertical order specified by the reference app audit:
 * `Select`, `Brush`, `Eraser`, `Import`, `Text`, `Pen`, `Grid`, `Ruler`, `Shapes`, `Shape Builder`, `Move`, `Visuals`
 * (followed by `Perspective` and `Mesh`).
 */
@Composable
fun LeftToolRailCoordinator(
    activeTool: StudioTool,
    isEyedropperActive: Boolean,
    isReferencePanelOpen: Boolean = false,
    isNotesPanelOpen: Boolean = false,
    isOptimizationPopoverOpen: Boolean = false,
    isLowRamMode: Boolean = false,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val orderedTools = listOf(
        Triple(StudioTool.SELECT, Icons.Default.NearMe, "Select"),
        Triple(StudioTool.BRUSH, Icons.Default.Brush, "Brush"),
        Triple(StudioTool.ERASER, Icons.Default.AutoFixNormal, "Eraser"),
        Triple(StudioTool.IMPORT, Icons.Default.FileUpload, "Import"),
        Triple(StudioTool.TEXT, Icons.Default.Title, "Text"),
        Triple(StudioTool.PEN, Icons.Default.Create, "Pen"),
        Triple(StudioTool.GRIDS, Icons.Default.GridOn, "Grid"),
        Triple(StudioTool.RULER, Icons.Default.Straighten, "Ruler"),
        Triple(StudioTool.SHAPES, Icons.Default.Category, "Shapes"),
        Triple(StudioTool.SHAPE_BUILDER, Icons.Default.JoinInner, "Shape B..."),
        Triple(StudioTool.MOVE, Icons.Default.OpenWith, "Move"),
        Triple(StudioTool.REFERENCE, androidx.compose.material.icons.Icons.Default.Collections, "Reference"),
        Triple(StudioTool.VISUALS, Icons.Default.Visibility, "Visuals"),
        Triple(StudioTool.PERSPECTIVE, Icons.Default.CropFree, "Perspect..."),
        Triple(StudioTool.MESH, Icons.Default.Grid4x4, "Mesh"),
        Triple(StudioTool.MOODBOARD, Icons.Default.DashboardCustomize, "Moodboard"),
        Triple(StudioTool.NOTES, androidx.compose.material.icons.Icons.Default.StickyNote2, "Notes")
    )

    val sidebarWidth = com.example.ui.theme.StudioThemeManager.uiSidebarWidthDp.dp
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val iconSize = com.example.ui.theme.StudioThemeManager.uiToolbarIconSizeDp.dp
    val showLabels = com.example.ui.theme.StudioThemeManager.showSidebarToolLabels
    val labelScale = (com.example.ui.theme.StudioThemeManager.sidebarLabelFontScalePct / 100f).coerceIn(0.75f, 1.2f)
    val btnSize = (sidebarWidth - 8.dp).coerceIn(34.dp, 76.dp)

    Column(
        modifier = modifier
            .width(sidebarWidth)
            .clip(RoundedCornerShape(cardRadius))
            .background(ElevatedSlate.copy(alpha = 0.95f))
            .let {
                if (borderW > 0.dp) it.border(borderW, HairlineBorder, RoundedCornerShape(cardRadius)) else it
            }
            .padding(4.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        orderedTools.forEach { (tool, icon, label) ->
            val isSelected = activeTool == tool ||
                (tool == StudioTool.REFERENCE && isReferencePanelOpen) ||
                (tool == StudioTool.NOTES && isNotesPanelOpen)
            RailToolButton(
                icon = icon,
                label = label,
                isSelected = isSelected,
                btnSize = btnSize,
                btnRadius = btnRadius,
                borderW = borderW,
                iconSize = iconSize,
                showLabels = showLabels,
                labelScale = labelScale,
                onClick = { onIntent(WorkspaceIntent.SelectTool(tool)) },
                testTag = "tool_dock_${tool.name.lowercase()}"
            )
        }

        // Optimization / Performance Trigger docked cleanly below Notes (replaces overlapping top-right HUD pill)
        com.zenith.studio.presentation.workspace.components.OptimizationIconTrigger(
            isOpen = isOptimizationPopoverOpen,
            isLowRamMode = isLowRamMode,
            btnSize = btnSize,
            btnRadius = btnRadius,
            borderW = borderW,
            iconSize = iconSize,
            showLabels = showLabels,
            labelScale = labelScale,
            onClick = { onIntent(WorkspaceIntent.SetOptimizationPopoverOpen(!isOptimizationPopoverOpen)) }
        )
    }
}

@Composable
private fun RailToolButton(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    btnSize: androidx.compose.ui.unit.Dp,
    btnRadius: androidx.compose.ui.unit.Dp,
    borderW: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    showLabels: Boolean,
    labelScale: Float,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .size(btnSize)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (isSelected) ActiveBorderWhite else CardSurface)
            .let {
                if (borderW > 0.dp) {
                    it.border(
                        width = borderW,
                        color = if (isSelected) ZenithEmerald else HairlineBorder,
                        shape = RoundedCornerShape(btnRadius)
                    )
                } else it
            }
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isSelected) ObsidianBackground else TextSecondary,
                modifier = Modifier.size(iconSize)
            )
            if (showLabels) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = (7f * labelScale).sp),
                    color = if (isSelected) ObsidianBackground else TextSecondary,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

