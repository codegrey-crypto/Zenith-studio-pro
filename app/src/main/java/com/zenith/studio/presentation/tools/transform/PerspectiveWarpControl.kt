package com.zenith.studio.presentation.tools.transform

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Grid4x4
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.MeshState
import com.zenith.studio.data.models.PerspectiveRepeatMode
import com.zenith.studio.data.models.PerspectiveState
import com.zenith.studio.data.models.WarpTarget
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun PerspectiveFormSheet(
    activeLayer: LayerModel?,
    target: WarpTarget,
    onIntent: (WorkspaceIntent) -> Unit,
    artboard: ArtboardModel? = null,
    isLowRamMode: Boolean = DevicePerformanceProfile.currentProfile.isLowEndDevice,
    modifier: Modifier = Modifier
) {
    val persp: PerspectiveState = if (target == WarpTarget.CANVAS) {
        artboard?.perspective ?: PerspectiveState(target = WarpTarget.CANVAS)
    } else {
        activeLayer?.transform?.perspective ?: PerspectiveState(target = WarpTarget.LAYER)
    }
    val sheetSurface = if (isLowRamMode) DevicePerformanceProfile.LiteModeModalSurface else ElevatedSlate

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(sheetSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState())
            .testTag("sheet_perspective_form"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(CardSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = Icons.Default.CropFree, contentDescription = null, tint = ZenithEmerald)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Perspective Form",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Drag 4 corners or 4 edge midpoints (self-folding supported)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onIntent(WorkspaceIntent.ResetPerspectiveCorners(target)) },
                    modifier = Modifier.testTag("perspective_reset_btn")
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = "Reset Perspective", tint = ZenithEmerald)
                }
                IconButton(onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) }) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }
        }

        // 1. Target Selector (Current Layer | Canvas)
        TargetSelectorRow(
            selected = target,
            onSelect = {
                onIntent(WorkspaceIntent.UpdatePerspectiveSettings(target = it))
            }
        )

        // 2. Repeat Segmented Selector (Off | Inner | Horizon | Full)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Repeat",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PerspectiveRepeatMode.entries.forEach { mode ->
                    val isSel = persp.repeatMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) CardSurfaceElevated else CardSurface)
                            .border(1.dp, if (isSel) ActiveBorderWhite else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                                onIntent(WorkspaceIntent.UpdatePerspectiveSettings(repeatMode = mode))
                            }
                            .padding(vertical = 8.dp)
                            .testTag("perspective_repeat_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSel) ZenithEmerald else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 4. Repeat X, Repeat Y, Phase X, Phase Y (1-Line Scroll Wheels)
        val rxCommitted = persp.effectiveRepeatX().coerceIn(0.01f, 100f)
        val (rxVal, onRxScrub, onRxFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
            committedValue = rxCommitted,
            onCommitFrameValue = {
                onIntent(WorkspaceIntent.UpdatePerspectiveSettings(repeatXFloat = it.coerceIn(0.01f, 100f)))
            },
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
        )
        PrecisionJogWheel(
            value = rxVal,
            onValueChange = onRxScrub,
            onValueChangeFinished = onRxFinish,
            label = "Repeat X",
            valueRange = 0.01f..100f,
            step = 0.25f,
            accentColor = ZenithEmerald,
            valueFormatter = { String.format(Locale.US, "%.2fx", it) }
        )

        val ryCommitted = persp.effectiveRepeatY().coerceIn(0.01f, 100f)
        val (ryVal, onRyScrub, onRyFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
            committedValue = ryCommitted,
            onCommitFrameValue = {
                onIntent(WorkspaceIntent.UpdatePerspectiveSettings(repeatYFloat = it.coerceIn(0.01f, 100f)))
            },
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
        )
        PrecisionJogWheel(
            value = ryVal,
            onValueChange = onRyScrub,
            onValueChangeFinished = onRyFinish,
            label = "Repeat Y",
            valueRange = 0.01f..100f,
            step = 0.25f,
            accentColor = ElectricCyan,
            valueFormatter = { String.format(Locale.US, "%.2fx", it) }
        )

        val (pxVal, onPxScrub, onPxFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
            committedValue = persp.phaseX.coerceIn(0f, 100f),
            onCommitFrameValue = {
                onIntent(WorkspaceIntent.UpdatePerspectiveSettings(phaseX = it.coerceIn(0f, 100f)))
            },
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
        )
        PrecisionJogWheel(
            value = pxVal,
            onValueChange = onPxScrub,
            onValueChangeFinished = onPxFinish,
            label = "Phase X",
            valueRange = 0f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ZenithEmerald
        )

        val (pyVal, onPyScrub, onPyFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
            committedValue = persp.phaseY.coerceIn(0f, 100f),
            onCommitFrameValue = {
                onIntent(WorkspaceIntent.UpdatePerspectiveSettings(phaseY = it.coerceIn(0f, 100f)))
            },
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
        )
        PrecisionJogWheel(
            value = pyVal,
            onValueChange = onPyScrub,
            onValueChangeFinished = onPyFinish,
            label = "Phase Y",
            valueRange = 0f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ElectricCyan
        )

        // 5. Interpolation Switch (ON = Bilinear, OFF = Nearest Neighbor)
        CompactToggleRow(
            label = "Interpolation",
            subtitle = if (persp.smoothInterpolation) "ON (Bilinear Smooth)" else "OFF (Nearest Neighbor Pixel)",
            checked = persp.smoothInterpolation,
            testTag = "perspective_interpolation_switch",
            onCheckedChange = {
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdatePerspectiveSettings(smoothInterpolation = it))
            }
        )
    }
}

@Composable
fun MeshFormSheet(
    activeLayer: LayerModel?,
    target: WarpTarget,
    onIntent: (WorkspaceIntent) -> Unit,
    artboard: ArtboardModel? = null,
    isLowRamMode: Boolean = DevicePerformanceProfile.currentProfile.isLowEndDevice,
    modifier: Modifier = Modifier
) {
    val mesh: MeshState = if (target == WarpTarget.CANVAS) {
        artboard?.mesh ?: MeshState(target = WarpTarget.CANVAS)
    } else {
        activeLayer?.transform?.mesh ?: MeshState(target = WarpTarget.LAYER)
    }
    val cols = mesh.cols.coerceIn(1, 16)
    val rows = mesh.rows.coerceIn(1, 16)
    val sheetSurface = if (isLowRamMode) DevicePerformanceProfile.LiteModeModalSurface else ElevatedSlate

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(sheetSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState())
            .testTag("sheet_mesh_form"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(CardSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = Icons.Default.Grid4x4, contentDescription = null, tint = ZenithEmerald)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Mesh Form",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Drag spline nodes or bottom 4-way pan handle (✥)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onIntent(WorkspaceIntent.ResetMeshNodes(target)) },
                    modifier = Modifier.testTag("mesh_reset_btn")
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = "Reset Mesh", tint = ZenithEmerald)
                }
                IconButton(onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) }) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }
        }

        // 1. Target Selector (Current Layer | Canvas)
        TargetSelectorRow(
            selected = target,
            onSelect = { onIntent(WorkspaceIntent.UpdateMeshSettings(target = it)) }
        )

        // 2. Draw Order (1..8)
        val (drawOrderVal, onDrawOrderScrub, onDrawOrderFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
            committedValue = mesh.drawOrder.coerceIn(1, 8).toFloat(),
            onCommitFrameValue = {
                onIntent(WorkspaceIntent.UpdateMeshSettings(drawOrder = it.roundToInt().coerceIn(1, 8)))
            },
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
        )
        PrecisionJogWheel(
            value = drawOrderVal,
            onValueChange = onDrawOrderScrub,
            onValueChangeFinished = onDrawOrderFinish,
            label = "Draw Order",
            valueRange = 1f..8f,
            step = 1f,
            accentColor = ZenithEmerald
        )

        // 3. Division X (1..16) & Division Y (1..16) with non-destructive node resampling
        val (colsVal, onColsScrub, onColsFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
            committedValue = cols.toFloat(),
            onCommitFrameValue = {
                onIntent(WorkspaceIntent.UpdateMeshSettings(cols = it.roundToInt().coerceIn(1, 16)))
            },
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
        )
        PrecisionJogWheel(
            value = colsVal,
            onValueChange = onColsScrub,
            onValueChangeFinished = onColsFinish,
            label = "Division X",
            valueRange = 1f..16f,
            step = 1f,
            accentColor = ZenithEmerald
        )

        val (rowsVal, onRowsScrub, onRowsFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
            committedValue = rows.toFloat(),
            onCommitFrameValue = {
                onIntent(WorkspaceIntent.UpdateMeshSettings(rows = it.roundToInt().coerceIn(1, 16)))
            },
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
        )
        PrecisionJogWheel(
            value = rowsVal,
            onValueChange = onRowsScrub,
            onValueChangeFinished = onRowsFinish,
            label = "Division Y",
            valueRange = 1f..16f,
            step = 1f,
            accentColor = ElectricCyan
        )

        // 4. Smoothness (0%..400%, default 100%)
        val (smoothVal, onSmoothScrub, onSmoothFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
            committedValue = mesh.smoothness.coerceIn(0f, 400f),
            onCommitFrameValue = {
                onIntent(WorkspaceIntent.UpdateMeshSettings(smoothness = it.coerceIn(0f, 400f)))
            },
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
        )
        PrecisionJogWheel(
            value = smoothVal,
            onValueChange = onSmoothScrub,
            onValueChangeFinished = onSmoothFinish,
            label = "Smoothness",
            valueRange = 0f..400f,
            step = 5f,
            unitSuffix = "%",
            accentColor = ZenithEmerald
        )

        // 5. Repeat Toggle (OFF / ON) + Repeat X/Y & Phase X/Y when enabled
        CompactToggleRow(
            label = "Repeat",
            subtitle = if (mesh.repeatEnabled) "ON (Tile Inside Deformed Mesh)" else "OFF (Single Clamped Texture)",
            checked = mesh.repeatEnabled,
            testTag = "mesh_repeat_switch",
            onCheckedChange = {
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateMeshSettings(repeatEnabled = it))
            }
        )

        if (mesh.repeatEnabled) {
            val (mRxVal, onMRxScrub, onMRxFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
                committedValue = mesh.repeatX.coerceIn(1f, 20f),
                onCommitFrameValue = {
                    onIntent(WorkspaceIntent.UpdateMeshSettings(repeatX = it.coerceIn(1f, 20f)))
                },
                onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
            )
            PrecisionJogWheel(
                value = mRxVal,
                onValueChange = onMRxScrub,
                onValueChangeFinished = onMRxFinish,
                label = "Repeat X",
                valueRange = 1f..20f,
                step = 0.25f,
                accentColor = ZenithEmerald,
                valueFormatter = { String.format(Locale.US, "%.2fx", it) }
            )

            val (mRyVal, onMRyScrub, onMRyFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
                committedValue = mesh.repeatY.coerceIn(1f, 20f),
                onCommitFrameValue = {
                    onIntent(WorkspaceIntent.UpdateMeshSettings(repeatY = it.coerceIn(1f, 20f)))
                },
                onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
            )
            PrecisionJogWheel(
                value = mRyVal,
                onValueChange = onMRyScrub,
                onValueChangeFinished = onMRyFinish,
                label = "Repeat Y",
                valueRange = 1f..20f,
                step = 0.25f,
                accentColor = ElectricCyan,
                valueFormatter = { String.format(Locale.US, "%.2fx", it) }
            )

            val (mPxVal, onMPxScrub, onMPxFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
                committedValue = mesh.phaseX.coerceIn(0f, 100f),
                onCommitFrameValue = {
                    onIntent(WorkspaceIntent.UpdateMeshSettings(phaseX = it.coerceIn(0f, 100f)))
                },
                onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
            )
            PrecisionJogWheel(
                value = mPxVal,
                onValueChange = onMPxScrub,
                onValueChangeFinished = onMPxFinish,
                label = "Phase X",
                valueRange = 0f..100f,
                step = 1f,
                unitSuffix = "%",
                accentColor = ZenithEmerald
            )

            val (mPyVal, onMPyScrub, onMPyFinish) = DevicePerformanceProfile.rememberFrameThrottledFloatState(
                committedValue = mesh.phaseY.coerceIn(0f, 100f),
                onCommitFrameValue = {
                    onIntent(WorkspaceIntent.UpdateMeshSettings(phaseY = it.coerceIn(0f, 100f)))
                },
                onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) }
            )
            PrecisionJogWheel(
                value = mPyVal,
                onValueChange = onMPyScrub,
                onValueChangeFinished = onMPyFinish,
                label = "Phase Y",
                valueRange = 0f..100f,
                step = 1f,
                unitSuffix = "%",
                accentColor = ElectricCyan
            )
        }

        // 6. Interpolation Switch (ON / OFF)
        CompactToggleRow(
            label = "Interpolation",
            subtitle = if (mesh.smoothInterpolation) "ON (Bilinear Smooth)" else "OFF (Nearest Neighbor Pixel)",
            checked = mesh.smoothInterpolation,
            testTag = "mesh_interpolation_switch",
            onCheckedChange = {
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateMeshSettings(smoothInterpolation = it))
            }
        )
    }
}

@Composable
private fun CompactToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
        com.zenith.studio.presentation.workspace.components.ThemedSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun TargetSelectorRow(
    selected: WarpTarget,
    onSelect: (WarpTarget) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Target",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WarpTarget.entries.forEach { t ->
                val isSel = selected == t
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) CardSurfaceElevated else CardSurface)
                        .border(1.dp, if (isSel) ActiveBorderWhite else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onSelect(t) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("warp_target_${t.name.lowercase()}")
                ) {
                    Text(
                        text = t.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSel) ZenithEmerald else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
