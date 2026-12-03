package com.zenith.studio.presentation.tools.transform

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.GridDimensionMode
import com.zenith.studio.data.models.GridType
import com.zenith.studio.data.models.Poster3DPerspectiveArchetype
import com.zenith.studio.data.models.ThreeDPerspectiveGridState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import kotlin.math.roundToInt

@Composable
fun AlignmentPad(
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "QUICK ALIGNMENT PAD (9-POINT ARTBOARD SNAP)",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AlignButton("Top Left", 0, 0, Modifier.weight(1f), onIntent)
            AlignButton("Top Center", 0, 1, Modifier.weight(1f), onIntent)
            AlignButton("Top Right", 0, 2, Modifier.weight(1f), onIntent)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AlignButton("Center Left", 1, 0, Modifier.weight(1f), onIntent)
            AlignButton("Center XY", 1, 1, Modifier.weight(1f), onIntent)
            AlignButton("Center Right", 1, 2, Modifier.weight(1f), onIntent)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AlignButton("Bottom Left", 2, 0, Modifier.weight(1f), onIntent)
            AlignButton("Bottom Center", 2, 1, Modifier.weight(1f), onIntent)
            AlignButton("Bottom Right", 2, 2, Modifier.weight(1f), onIntent)
        }
    }
}

@Composable
private fun AlignButton(
    label: String,
    row: Int,
    col: Int,
    modifier: Modifier = Modifier,
    onIntent: (WorkspaceIntent) -> Unit
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .clickable { onIntent(WorkspaceIntent.QuickAlignActiveLayer(row, col)) }
            .testTag("btn_align_${label.lowercase().replace(" ", "_")}"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun GridCalibrationSheet(
    config: CanvasConfig,
    onIntent: (WorkspaceIntent) -> Unit,
    isLowRamMode: Boolean = DevicePerformanceProfile.currentProfile.isLowEndDevice,
    modifier: Modifier = Modifier
) {
    val sheetSurface = if (isLowRamMode) DevicePerformanceProfile.LiteModeModalSurface else ElevatedSlate
    val is3DMode = config.gridDimensionMode == GridDimensionMode.THREE_D
    val threeD = config.threeDGrid

    val (colsVal, onColsScrub, onColsFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
        committedValue = config.gridColumns.toFloat(),
        onCommitFrameValue = {
            onIntent(
                WorkspaceIntent.UpdateGridConfig(
                    enabled = true,
                    cols = it.toInt(),
                    rows = config.gridRows,
                    rulerEnabled = config.rulerEnabled,
                    gridType = config.gridType,
                    snappingEnabled = config.snappingEnabled
                )
            )
        },
        onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
    )
    val (rowsVal, onRowsScrub, onRowsFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
        committedValue = config.gridRows.toFloat(),
        onCommitFrameValue = {
            onIntent(
                WorkspaceIntent.UpdateGridConfig(
                    enabled = true,
                    cols = config.gridColumns,
                    rows = it.toInt(),
                    rulerEnabled = config.rulerEnabled,
                    gridType = config.gridType,
                    snappingEnabled = config.snappingEnabled
                )
            )
        },
        onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(sheetSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState())
            .testTag("sheet_grid_calibration"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Clean Simplified Header: "Grids"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Grids",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (is3DMode) {
                    IconButton(
                        onClick = {
                            onIntent(WorkspaceIntent.Update3DGridState { ThreeDPerspectiveGridState() })
                        }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset 3D Grid", tint = ZenithEmerald)
                    }
                }
                IconButton(onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) }) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }
        }

        // Top 2-Way Segmented Mode Switcher: [ 2D Grid ] | [ 3D Grid ]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            GridDimensionMode.entries.forEach { mode ->
                val selected = config.gridDimensionMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) ZenithEmerald else Color.Transparent)
                        .clickable { onIntent(WorkspaceIntent.UpdateGridDimensionMode(mode)) }
                        .padding(vertical = 8.dp)
                        .testTag("tab_grid_mode_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (is3DMode) "Enable 3D Perspective Cage Overlay" else "Enable Canvas Grid Overlay",
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = config.gridEnabled,
                onCheckedChange = {
                    onIntent(
                        WorkspaceIntent.UpdateGridConfig(
                            enabled = it,
                            cols = config.gridColumns,
                            rows = config.gridRows,
                            rulerEnabled = config.rulerEnabled,
                            gridType = config.gridType
                        )
                    )
                }
            )
        }

        if (!is3DMode) {
            // ================= 2D GRID CONTROLS =================
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GridType.entries.forEach { gType ->
                    val isSel = config.gridType == gType
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) ActiveBorderWhite else CardSurface)
                            .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                onIntent(
                                    WorkspaceIntent.UpdateGridConfig(
                                        enabled = true,
                                        cols = config.gridColumns,
                                        rows = config.gridRows,
                                        rulerEnabled = config.rulerEnabled,
                                        gridType = gType
                                    )
                                )
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = gType.label.replace(" Grid", ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                value = colsVal,
                onValueChange = onColsScrub,
                onValueChangeFinished = onColsFinish,
                label = "Columns",
                valueRange = 2f..32f,
                step = 1f,
                accentColor = ZenithEmerald,
                modifier = Modifier.fillMaxWidth()
            )
            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                value = rowsVal,
                onValueChange = onRowsScrub,
                onValueChangeFinished = onRowsFinish,
                label = "Rows",
                valueRange = 2f..32f,
                step = 1f,
                accentColor = ElectricCyan,
                modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Magnetic Snapping (8px–12px Smooth Radius)", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                    checked = config.snappingEnabled,
                    onCheckedChange = {
                        onIntent(
                            WorkspaceIntent.UpdateGridConfig(
                                enabled = config.gridEnabled,
                                cols = config.gridColumns,
                                rows = config.gridRows,
                                rulerEnabled = config.rulerEnabled,
                                gridType = config.gridType,
                                snappingEnabled = it
                            )
                        )
                    }
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Edge Pixel Rulers", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                    checked = config.rulerEnabled,
                    onCheckedChange = {
                        onIntent(
                            WorkspaceIntent.UpdateGridConfig(
                                enabled = config.gridEnabled,
                                cols = config.gridColumns,
                                rows = config.gridRows,
                                rulerEnabled = it,
                                gridType = config.gridType,
                                snappingEnabled = config.snappingEnabled
                            )
                        )
                    }
                )
            }
        } else {
            // ================= 3D PERSPECTIVE ROOM CAGE & TUNNEL RIG =================
            Text(
                text = "3D PERSPECTIVE ARCHETYPE (6 POSTER RIGS)",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
                fontWeight = FontWeight.ExtraBold
            )

            val archetypes = Poster3DPerspectiveArchetype.entries
            for (rowPair in archetypes.chunked(2)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowPair.forEach { arch ->
                        val isSel = threeD.archetype == arch
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) ZenithEmerald.copy(alpha = 0.16f) else CardSurface)
                                .border(
                                    width = if (isSel) 1.5.dp else 1.dp,
                                    color = if (isSel) ZenithEmerald else HairlineBorder,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    onIntent(
                                        WorkspaceIntent.Update3DGridState { cur ->
                                            cur.applyArchetypePreset(arch)
                                        }
                                    )
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp)
                                .testTag("card_3d_archetype_${arch.id}"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = arch.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSel) ZenithEmerald else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = arch.subtitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 5 Plane Visibility Toggles: [ Back Wall ] [ Floor ] [ Left Wall ] [ Right Wall ] [ Ceiling ]
            Text(
                text = "ROOM CAGE PLANE VISIBILITY TOGGLES",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PlaneToggleChip("Back Wall", threeD.showBackWall) {
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(showBackWall = !it.showBackWall) })
                }
                PlaneToggleChip("Floor", threeD.showFloor) {
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(showFloor = !it.showFloor) })
                }
                PlaneToggleChip("Left Wall", threeD.showLeftWall) {
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(showLeftWall = !it.showLeftWall) })
                }
                PlaneToggleChip("Right Wall", threeD.showRightWall) {
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(showRightWall = !it.showRightWall) })
                }
                PlaneToggleChip("Ceiling", threeD.showCeiling) {
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(showCeiling = !it.showCeiling) })
                }
            }

            // 3D Plane Surface Fill (Shaded Room Walls, Floor & Ceiling)
            val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
            val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(CardSurfaceElevated)
                    .border(
                        1.dp,
                        if (threeD.planeFillEnabled) ZenithEmerald else HairlineBorder,
                        RoundedCornerShape(cardRadius)
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("card_3d_plane_surface_fill"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "3D Plane Surface Fill (Shaded Walls & Floor)",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Fills active 3D room planes with depth-shaded lighting on canvas & when baked",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = TextMuted
                        )
                    }
                    com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                        checked = threeD.planeFillEnabled,
                        onCheckedChange = { enabled ->
                            onIntent(WorkspaceIntent.Update3DGridState { it.copy(planeFillEnabled = enabled) })
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "PLANE FILL COLOR",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            0xFF6366F1L to "Indigo",
                            0xFF00E5FFL to "Cyan",
                            0xFF10B981L to "Emerald",
                            0xFFF43F5EL to "Crimson",
                            0xFFF59E0BL to "Amber",
                            0xFF334155L to "Slate"
                        ).forEach { (argb, name) ->
                            val isSel = threeD.planeFillColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb.toInt()))
                                    .border(
                                        width = if (isSel) 2.5.dp else 1.dp,
                                        color = if (isSel) ZenithEmerald else HairlineBorder,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        onIntent(
                                            WorkspaceIntent.Update3DGridState {
                                                it.copy(planeFillEnabled = true, planeFillColorArgb = argb)
                                            }
                                        )
                                    }
                                    .testTag("swatch_3d_plane_fill_${name.lowercase()}")
                            )
                        }
                    }
                }

                com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                    value = (threeD.planeFillOpacity * 100f).roundToInt().toFloat(),
                    onValueChange = { v ->
                        onIntent(
                            WorkspaceIntent.Update3DGridState {
                                it.copy(planeFillEnabled = true, planeFillOpacity = (v / 100f).coerceIn(0.05f, 0.95f))
                            }
                        )
                    },
                    label = "Plane Surface Fill Opacity",
                    valueRange = 5f..95f,
                    step = 2f,
                    unitSuffix = "%",
                    accentColor = ZenithEmerald,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Interactive On-Canvas 3D Cage Handles Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(CardSurfaceElevated)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Edit 3D Cage Handles on Canvas",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Drag inner focal frame corners, center VP & outer tunnel rays directly on canvas",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextMuted
                    )
                }
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                    checked = threeD.editCageHandlesOnCanvas,
                    onCheckedChange = { enabled ->
                        onIntent(WorkspaceIntent.Update3DGridState { it.copy(editCageHandlesOnCanvas = enabled) })
                    }
                )
            }

            // Constrain Drag to Active 3D Grid Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(CardSurfaceElevated)
                    .border(1.dp, if (threeD.constrainDragTo3DGrid) ZenithEmerald else HairlineBorder, RoundedCornerShape(cardRadius))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("toggle_constrain_drag_3d_grid"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Constrain Drag to Active 3D Grid",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Dragging a layer dynamically projects & foreshortens its quad onto the 3D plane underneath",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextMuted
                    )
                }
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                    checked = threeD.constrainDragTo3DGrid,
                    onCheckedChange = { enabled ->
                        onIntent(WorkspaceIntent.Update3DGridState { it.copy(constrainDragTo3DGrid = enabled) })
                    }
                )
            }

            // One-Tap Snap Selected Layer to 3D Plane
            Text(
                text = "SNAP SELECTED LAYER TO 3D PLANE (AUTO-PERSPECTIVE / VORTEX MESH)",
                style = MaterialTheme.typography.labelSmall,
                color = AmberHandleGold,
                fontWeight = FontWeight.ExtraBold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "BACK_WALL" to "Snap Back Wall",
                    "FLOOR" to "Snap Floor",
                    "LEFT_WALL" to "Snap Left Wall",
                    "RIGHT_WALL" to "Snap Right Wall",
                    "CEILING" to "Snap Ceiling",
                    "RESET_2D" to "Reset 2D"
                ).forEach { (planeId, label) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (planeId == "RESET_2D") CardSurface else AmberHandleGold.copy(alpha = 0.14f))
                            .border(
                                1.dp,
                                if (planeId == "RESET_2D") HairlineBorder else AmberHandleGold.copy(alpha = 0.65f),
                                RoundedCornerShape(btnRadius)
                            )
                            .clickable { onIntent(WorkspaceIntent.SnapActiveLayerTo3DPlane(planeId)) }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("btn_snap_3d_plane_${planeId.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (planeId == "RESET_2D") TextSecondary else AmberHandleGold,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Parametric 3D Cage & Tunnel Sliders
            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                value = threeD.depthSubdivisions.toFloat(),
                onValueChange = { v ->
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(depthSubdivisions = v.roundToInt().coerceIn(2, 32)) })
                },
                label = "Depth Subdivisions (Rings)",
                valueRange = 2f..32f,
                step = 1f,
                accentColor = ZenithEmerald,
                modifier = Modifier.fillMaxWidth()
            )

            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                value = threeD.wallSubdivisions.toFloat(),
                onValueChange = { v ->
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(wallSubdivisions = v.roundToInt().coerceIn(2, 24)) })
                },
                label = "Wall Subdivisions (Ribs)",
                valueRange = 2f..24f,
                step = 1f,
                accentColor = ElectricCyan,
                modifier = Modifier.fillMaxWidth()
            )

            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                value = threeD.depthCompression,
                onValueChange = { v ->
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(depthCompression = v.coerceIn(0.25f, 4.0f)) })
                },
                label = "Perspective Foreshortening / Skew",
                valueRange = 0.25f..4.0f,
                step = 0.05f,
                accentColor = AmberHandleGold,
                modifier = Modifier.fillMaxWidth()
            )

            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                value = threeD.cameraRollDeg,
                onValueChange = { v ->
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(cameraRollDeg = v.coerceIn(-180f, 180f)) })
                },
                label = "Camera Roll / Tunnel Rotation",
                valueRange = -180f..180f,
                step = 1f,
                unitSuffix = "°",
                accentColor = ElectricCyan,
                modifier = Modifier.fillMaxWidth()
            )

            val currentInnerWidthPct = ((threeD.innerTopRight.x - threeD.innerTopLeft.x).coerceIn(0.06f, 0.88f) * 100f)
            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                value = currentInnerWidthPct,
                onValueChange = { pct ->
                    val halfSpan = (pct / 100f).coerceIn(0.06f, 0.88f) * 0.5f
                    val cx = ((threeD.innerTopLeft.x + threeD.innerTopRight.x + threeD.innerBottomRight.x + threeD.innerBottomLeft.x) * 0.25f).coerceIn(0.12f, 0.88f)
                    val cy = ((threeD.innerTopLeft.y + threeD.innerTopRight.y + threeD.innerBottomRight.y + threeD.innerBottomLeft.y) * 0.25f).coerceIn(0.12f, 0.88f)
                    onIntent(
                        WorkspaceIntent.Update3DGridState {
                            it.copy(
                                innerTopLeft = Vec2((cx - halfSpan).coerceIn(0.02f, 0.92f), (cy - halfSpan).coerceIn(0.02f, 0.92f)),
                                innerTopRight = Vec2((cx + halfSpan).coerceIn(0.08f, 0.98f), (cy - halfSpan).coerceIn(0.02f, 0.92f)),
                                innerBottomRight = Vec2((cx + halfSpan).coerceIn(0.08f, 0.98f), (cy + halfSpan).coerceIn(0.08f, 0.98f)),
                                innerBottomLeft = Vec2((cx - halfSpan).coerceIn(0.02f, 0.92f), (cy + halfSpan).coerceIn(0.08f, 0.98f))
                            )
                        }
                    )
                },
                label = "Inner Focal Frame Size",
                valueRange = 8f..85f,
                step = 1f,
                unitSuffix = "%",
                accentColor = ZenithEmerald,
                modifier = Modifier.fillMaxWidth()
            )

            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                value = threeD.strokeThicknessPx,
                onValueChange = { v ->
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(strokeThicknessPx = v.coerceIn(0.8f, 5.0f)) })
                },
                label = "Grid Stroke Thickness",
                valueRange = 0.8f..5.0f,
                step = 0.2f,
                unitSuffix = "px",
                accentColor = CoralDanger,
                modifier = Modifier.fillMaxWidth()
            )

            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                value = (threeD.gridOpacity * 100f).roundToInt().toFloat(),
                onValueChange = { v ->
                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(gridOpacity = (v / 100f).coerceIn(0.1f, 1.0f)) })
                },
                label = "Grid Wireframe Opacity",
                valueRange = 10f..100f,
                step = 2f,
                unitSuffix = "%",
                accentColor = ZenithEmerald,
                modifier = Modifier.fillMaxWidth()
            )

            // Grid Color Swatches: Poster Red (#FF3B30), Cyan Guide (#00F0FF), Electric Lime (#A3FF00), Pure White (#FFFFFF)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "WIREFRAME COLOR",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        0xFFFF3B30L to "Poster Red",
                        0xFF00F0FFL to "Cyan Guide",
                        0xFFA3FF00L to "Electric Lime",
                        0xFFFFFFFFL to "Pure White"
                    ).forEach { (argb, name) ->
                        val isSel = threeD.gridColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(argb.toInt()))
                                .border(
                                    width = if (isSel) 2.5.dp else 1.dp,
                                    color = if (isSel) ZenithEmerald else HairlineBorder,
                                    shape = CircleShape
                                )
                                .clickable {
                                    onIntent(WorkspaceIntent.Update3DGridState { it.copy(gridColorArgb = argb) })
                                }
                                .testTag("swatch_3d_grid_${name.lowercase().replace(" ", "_")}")
                        )
                    }
                }
            }

            // Bake Planes as Separate Editable Shape Layers (Fill Mode) Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(CardSurfaceElevated)
                    .border(1.dp, if (threeD.bakeAsSeparatePlaneShapes) ElectricCyan else HairlineBorder, RoundedCornerShape(cardRadius))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("toggle_bake_3d_planes_separate"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bake Planes as Separate Editable Shape Layers",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Generates independent closed vector polygons for Back Wall, Floor, Left/Right Walls & Ceiling",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextMuted
                    )
                }
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                    checked = threeD.bakeAsSeparatePlaneShapes,
                    onCheckedChange = { enabled ->
                        onIntent(WorkspaceIntent.Update3DGridState { it.copy(bakeAsSeparatePlaneShapes = enabled) })
                    }
                )
            }

            // [ Bake 3D Grid as Editable Canvas Layer ] Button
            Button(
                onClick = { onIntent(WorkspaceIntent.Bake3DGridAsEditableLayer) },
                shape = RoundedCornerShape(btnRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBackground
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("btn_bake_3d_grid_layer")
            ) {
                Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    text = if (threeD.bakeAsSeparatePlaneShapes) {
                        "  Bake 3D Room Planes as Editable Shape Layers"
                    } else {
                        "  Bake 3D Grid as Editable Canvas Layer"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Button(
            onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) },
            shape = RoundedCornerShape(com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ActiveBorderWhite, contentColor = ObsidianBackground),
            modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
            Text(text = "Done", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PlaneToggleChip(
    label: String,
    checked: Boolean,
    onClick: () -> Unit
) {
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(btnRadius))
            .background(if (checked) ZenithEmerald.copy(alpha = 0.18f) else CardSurface)
            .border(
                width = 1.dp,
                color = if (checked) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(btnRadius)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (checked) ZenithEmerald else TextSecondary,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun ThreeDPerspectiveGridState.applyArchetypePreset(arch: Poster3DPerspectiveArchetype): ThreeDPerspectiveGridState {
    return when (arch) {
        Poster3DPerspectiveArchetype.ROOM_BOX_1PT -> copy(
            archetype = arch,
            showBackWall = true,
            showFloor = true,
            showLeftWall = true,
            showRightWall = true,
            showCeiling = true,
            cameraRollDeg = 0f,
            depthCompression = 1.45f,
            innerTopLeft = Vec2(0.32f, 0.34f),
            innerTopRight = Vec2(0.68f, 0.34f),
            innerBottomRight = Vec2(0.68f, 0.66f),
            innerBottomLeft = Vec2(0.32f, 0.66f)
        )
        Poster3DPerspectiveArchetype.DIAMOND_TUNNEL_45 -> copy(
            archetype = arch,
            showBackWall = true,
            showFloor = true,
            showLeftWall = true,
            showRightWall = true,
            showCeiling = true,
            cameraRollDeg = 0f,
            depthCompression = 1.65f,
            innerTopLeft = Vec2(0.35f, 0.35f),
            innerTopRight = Vec2(0.65f, 0.35f),
            innerBottomRight = Vec2(0.65f, 0.65f),
            innerBottomLeft = Vec2(0.35f, 0.65f)
        )
        Poster3DPerspectiveArchetype.DEEP_VORTEX_WORMHOLE -> copy(
            archetype = arch,
            showBackWall = true,
            showFloor = true,
            showLeftWall = true,
            showRightWall = true,
            showCeiling = true,
            depthCompression = 2.15f,
            innerTopLeft = Vec2(0.42f, 0.42f),
            innerTopRight = Vec2(0.58f, 0.42f),
            innerBottomRight = Vec2(0.58f, 0.58f),
            innerBottomLeft = Vec2(0.42f, 0.58f)
        )
        Poster3DPerspectiveArchetype.CORNER_ROOM_2PT -> copy(
            archetype = arch,
            showBackWall = false,
            showFloor = true,
            showLeftWall = true,
            showRightWall = true,
            showCeiling = true,
            cameraRollDeg = 0f,
            depthCompression = 1.35f,
            vp1Y = 0.48f,
            innerTopLeft = Vec2(0.46f, 0.24f),
            innerTopRight = Vec2(0.54f, 0.24f),
            innerBottomRight = Vec2(0.54f, 0.76f),
            innerBottomLeft = Vec2(0.46f, 0.76f)
        )
        Poster3DPerspectiveArchetype.TOWER_BIRDS_EYE_3PT -> copy(
            archetype = arch,
            showBackWall = false,
            showFloor = true,
            showLeftWall = true,
            showRightWall = true,
            showCeiling = false,
            cameraRollDeg = 0f,
            depthCompression = 1.55f,
            vp1X = -0.25f,
            vp1Y = 0.22f,
            vp2X = 1.25f,
            vp2Y = 0.22f,
            vp3X = 0.50f,
            vp3Y = 1.32f,
            innerTopLeft = Vec2(0.45f, 0.16f),
            innerTopRight = Vec2(0.55f, 0.16f)
        )
        Poster3DPerspectiveArchetype.HORIZON_FLOOR_STAGE -> copy(
            archetype = arch,
            showBackWall = false,
            showFloor = true,
            showLeftWall = false,
            showRightWall = false,
            showCeiling = false,
            cameraRollDeg = 0f,
            depthCompression = 1.75f,
            innerTopLeft = Vec2(0.35f, 0.46f),
            innerTopRight = Vec2(0.65f, 0.46f),
            innerBottomRight = Vec2(0.65f, 0.46f),
            innerBottomLeft = Vec2(0.35f, 0.46f)
        )
    }
}
