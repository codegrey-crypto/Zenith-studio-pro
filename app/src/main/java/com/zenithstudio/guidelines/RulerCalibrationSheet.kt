package com.zenithstudio.guidelines

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.RulerType
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent

/**
 * UI Bottom Sheet for Ruler Guideline Calibration (`<380 LOC`).
 * Controls:
 * - `+ Horizontal` and `+ Vertical` guide buttons
 * - `Snap: ON / OFF` toggle button
 * - `Lock / Unlock` toggle (locks all guidelines to prevent accidental dragging)
 * - Guide Selector Carousel (`Top Guideline (Horizontal)`, `V-Guide 2 (Vertical)`, etc.)
 * - Sliders: `Guide Position (px)` and `Guide Angle / Rotation (0°–360°)`
 * - `Delete Guide` and `Clear All` buttons
 */
@Composable
fun RulerCalibrationSheet(
    artboard: ArtboardModel,
    config: CanvasConfig = CanvasConfig(),
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val rulers = artboard.rulers
    var selectedGuideIdx by remember(rulers.size) {
        mutableIntStateOf((rulers.size - 1).coerceAtLeast(0))
    }
    val safeIndex = selectedGuideIdx.coerceIn(0, (rulers.size - 1).coerceAtLeast(0))
    val activeRuler = rulers.getOrNull(safeIndex)
    val allLocked = remember(rulers) { RulerGuidelineManager.areAllGuidesLocked(rulers) }
    val snapEnabled = config.snappingEnabled

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState())
            .testTag("sheet_ruler_calibration"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Straighten,
                    contentDescription = null,
                    tint = ZenithEmerald,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Ruler Guideline",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(
                onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) },
                modifier = Modifier.size(28.dp).testTag("btn_close_ruler_sheet")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(16.dp))
            }
        }

        // 2. Primary Action Row: + Horizontal, + Vertical, Snap: ON/OFF, Lock / Unlock
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // + Horizontal Guide Button
            CalibrationActionPill(
                label = "+ Horizontal",
                backgroundColor = ZenithEmerald,
                contentColor = ObsidianBackground,
                borderColor = ZenithEmerald,
                tag = "btn_add_horizontal_guide",
                onClick = { onIntent(WorkspaceIntent.AddStudioRuler(RulerType.HORIZONTAL)) }
            )

            // + Vertical Guide Button
            CalibrationActionPill(
                label = "+ Vertical",
                backgroundColor = ElectricCyan,
                contentColor = ObsidianBackground,
                borderColor = ElectricCyan,
                tag = "btn_add_vertical_guide",
                onClick = { onIntent(WorkspaceIntent.AddStudioRuler(RulerType.VERTICAL)) }
            )

            // Snap: ON / OFF Toggle Button
            CalibrationActionPill(
                label = if (snapEnabled) "Snap: ON" else "Snap: OFF",
                backgroundColor = if (snapEnabled) ZenithEmerald.copy(alpha = 0.2f) else CardSurface,
                contentColor = if (snapEnabled) ZenithEmerald else TextSecondary,
                borderColor = if (snapEnabled) ZenithEmerald else HairlineBorder,
                tag = "btn_toggle_guideline_snap",
                onClick = {
                    onIntent(
                        WorkspaceIntent.UpdateGridConfig(
                            enabled = config.gridEnabled,
                            cols = config.gridColumns,
                            rows = config.gridRows,
                            rulerEnabled = true,
                            snappingEnabled = !snapEnabled
                        )
                    )
                }
            )

            // Lock / Unlock All Toggle Button
            Row(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (allLocked) AmberHandleGold.copy(alpha = 0.22f) else CardSurface)
                    .border(1.dp, if (allLocked) AmberHandleGold else HairlineBorder, RoundedCornerShape(9.dp))
                    .clickable {
                        val targetLock = !allLocked
                        rulers.forEach { r ->
                            onIntent(WorkspaceIntent.UpdateStudioRuler(r.copy(isLocked = targetLock)))
                        }
                    }
                    .padding(horizontal = 10.dp)
                    .testTag("btn_toggle_lock_all_guides"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (allLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = null,
                    tint = if (allLocked) AmberHandleGold else TextSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (allLocked) "Locked" else "Unlock",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (allLocked) AmberHandleGold else TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 3. Guide Selector Carousel
        if (rulers.isNotEmpty()) {
            Text(
                text = "GUIDE SELECTOR CAROUSEL",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rulers.forEachIndexed { idx, ruler ->
                    val guideModel = GuidelineModel.fromStudioRuler(ruler, idx)
                    val isSelected = idx == safeIndex
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (isSelected) ActiveBorderWhite else CardSurface)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) ZenithEmerald else HairlineBorder,
                                shape = RoundedCornerShape(9.dp)
                            )
                            .clickable { selectedGuideIdx = idx }
                            .padding(horizontal = 12.dp)
                            .testTag("guide_carousel_item_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = guideModel.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 4. Active Guideline Calibration Sliders: Guide Position (px) & Guide Angle / Rotation (0°–360°)
            if (activeRuler != null) {
                val isVertical = activeRuler.type == RulerType.VERTICAL
                val maxExtent = if (isVertical) artboard.widthPx.toFloat() else artboard.heightPx.toFloat()
                val currentPos = if (isVertical) activeRuler.positionX else activeRuler.positionY
                val currentAngle = activeRuler.angleDegrees.coerceIn(0f, 360f)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Guide Position (px) 3D Cylindrical Tick-Wheel
                    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                        value = currentPos.coerceIn(0f, maxExtent.coerceAtLeast(1f)),
                        onValueChange = { newPos ->
                            if (!activeRuler.isLocked) {
                                val updated = RulerGuidelineManager.updateGuidePosition(
                                    ruler = activeRuler,
                                    newPositionPx = newPos,
                                    artboardWidth = artboard.widthPx,
                                    artboardHeight = artboard.heightPx
                                )
                                onIntent(WorkspaceIntent.UpdateStudioRuler(updated))
                            }
                        },
                        label = "Guide Position (px)",
                        valueRange = 0f..maxExtent.coerceAtLeast(100f),
                        step = 1f,
                        unitSuffix = "px",
                        accentColor = ZenithEmerald,
                        enabled = !activeRuler.isLocked,
                        modifier = Modifier.fillMaxWidth().testTag("slider_guide_position")
                    )

                    // Guide Angle / Rotation (0°–360°) 3D Cylindrical Tick-Wheel
                    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                        value = currentAngle,
                        onValueChange = { newAng ->
                            if (!activeRuler.isLocked) {
                                val updated = RulerGuidelineManager.updateGuideAngle(activeRuler, newAng)
                                onIntent(WorkspaceIntent.UpdateStudioRuler(updated))
                            }
                        },
                        label = "Guide Angle / Rotation (0°–360°)",
                        valueRange = 0f..360f,
                        step = 1f,
                        unitSuffix = "°",
                        accentColor = ElectricCyan,
                        enabled = !activeRuler.isLocked,
                        modifier = Modifier.fillMaxWidth().testTag("slider_guide_angle")
                    )

                    // Symmetry Mirror & Individual Lock Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Symmetry Mirror",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (activeRuler.isSymmetryEnabled) ZenithEmerald else TextSecondary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                                checked = activeRuler.isSymmetryEnabled,
                                onCheckedChange = {
                                    onIntent(WorkspaceIntent.UpdateStudioRuler(activeRuler.copy(isSymmetryEnabled = it)))
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Delete Guide Button
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CoralDanger.copy(alpha = 0.16f))
                                    .border(1.dp, CoralDanger, RoundedCornerShape(8.dp))
                                    .clickable { onIntent(WorkspaceIntent.RemoveStudioRuler(activeRuler.id)) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("btn_delete_guide"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = CoralDanger, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Delete Guide", style = MaterialTheme.typography.labelSmall, color = CoralDanger, fontWeight = FontWeight.Bold)
                            }

                            // Clear All Button
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CardSurfaceElevated)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                                    .clickable { onIntent(WorkspaceIntent.ClearAllStudioRulers) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("btn_clear_all_guides"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear All", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalibrationActionPill(
    label: String,
    backgroundColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    borderColor: androidx.compose.ui.graphics.Color,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
