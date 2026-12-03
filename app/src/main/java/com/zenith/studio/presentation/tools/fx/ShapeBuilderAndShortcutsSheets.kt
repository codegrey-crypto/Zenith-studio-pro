package com.zenith.studio.presentation.tools.fx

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
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.JoinFull
import androidx.compose.material.icons.filled.JoinInner
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.RoundedCorner
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.PurpleAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.LiveCompoundOp
import com.zenith.studio.presentation.tools.inspector.HorizontalRulerScrubber
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.ShapeBuilderWorkflowMode
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState
import com.zenith.studio.presentation.workspace.components.CompactStudioDropdown
import com.zenith.studio.presentation.workspace.components.FloatingStudioHeaderActionButton
import com.zenith.studio.presentation.workspace.components.FloatingStudioWindow
import com.zenith.studio.presentation.workspace.components.StudioDropdownOption
import com.zenith.studio.presentation.workspace.components.ThemedSwitch

@Composable
fun ShapeBuilderSheet(
    layers: List<LayerModel>,
    activeLayer: LayerModel? = null,
    workflowMode: ShapeBuilderWorkflowMode = ShapeBuilderWorkflowMode.REGION_BUILDER,
    isSubtractMode: Boolean = false,
    convertToPath: Boolean = true,
    roundCornersMode: Boolean = false,
    filletRadiusPx: Float = 20f,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mandatory Header Bar: [Icon + Title] on left, [Pop-Out to FloatingStudioWindow] + [Close Tool (48dp)] on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.JoinInner,
                        contentDescription = null,
                        tint = ZenithEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Shape Builder Tool",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (workflowMode == ShapeBuilderWorkflowMode.REGION_BUILDER) {
                            "Swipe across overlapping faces to merge or subtract"
                        } else {
                            "Non-destructive live cutout & smooth corner fillet"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextSecondary
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onIntent(WorkspaceIntent.SetShapeBuilderFloating(true)) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_shape_builder_float")
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInNew,
                        contentDescription = "Pop-Out Shape Builder",
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { onIntent(WorkspaceIntent.CloseShapeBuilderTool) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_shape_builder_close")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Shape Builder Tool",
                        tint = CoralDanger,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        ShapeBuilderPanelBody(
            layers = layers,
            activeLayer = activeLayer,
            workflowMode = workflowMode,
            isSubtractMode = isSubtractMode,
            convertToPath = convertToPath,
            roundCornersMode = roundCornersMode,
            filletRadiusPx = filletRadiusPx,
            onIntent = onIntent
        )
    }
}

@Composable
fun ShapeBuilderFloatingWindow(
    layers: List<LayerModel>,
    activeLayer: LayerModel?,
    workflowMode: ShapeBuilderWorkflowMode,
    isSubtractMode: Boolean,
    convertToPath: Boolean,
    roundCornersMode: Boolean,
    filletRadiusPx: Float = 20f,
    onIntent: (WorkspaceIntent) -> Unit
) {
    FloatingStudioWindow(
        title = "SHAPE BUILDER",
        icon = Icons.Default.JoinInner,
        onClose = { onIntent(WorkspaceIntent.CloseShapeBuilderTool) },
        accentColor = ZenithEmerald,
        panelWidth = 286.dp,
        initialXFraction = 0.04f,
        initialYFraction = 0.16f,
        testTagPrefix = "shape_builder_floating",
        headerActions = {
            FloatingStudioHeaderActionButton(
                icon = Icons.Default.ViewAgenda,
                contentDescription = "Dock Shape Builder to Bottom",
                tint = ElectricCyan,
                testTag = "shape_builder_floating_dock_btn",
                onClick = { onIntent(WorkspaceIntent.SetShapeBuilderFloating(false)) }
            )
        }
    ) {
        ShapeBuilderPanelBody(
            layers = layers,
            activeLayer = activeLayer,
            workflowMode = workflowMode,
            isSubtractMode = isSubtractMode,
            convertToPath = convertToPath,
            roundCornersMode = roundCornersMode,
            filletRadiusPx = filletRadiusPx,
            onIntent = onIntent
        )
    }
}

@Composable
private fun ShapeBuilderPanelBody(
    layers: List<LayerModel>,
    activeLayer: LayerModel?,
    workflowMode: ShapeBuilderWorkflowMode,
    isSubtractMode: Boolean,
    convertToPath: Boolean,
    roundCornersMode: Boolean,
    filletRadiusPx: Float,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transient = LocalTransientGestureState.current
    val vectorLayers = layers.filter {
        it.visible && it.parentGroupId == null && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER)
    }
    val activeLiveGroup = remember(layers, activeLayer?.id) {
        when {
            activeLayer?.kind == LayerKind.GROUP && activeLayer.liveCompoundGroup.enabled -> activeLayer
            activeLayer?.parentGroupId != null -> layers.firstOrNull {
                it.id == activeLayer.parentGroupId && it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled
            }
            else -> layers.lastOrNull { it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled }
        }
    }

    val workflowOptions = remember {
        listOf(
            StudioDropdownOption(ShapeBuilderWorkflowMode.REGION_BUILDER, "Region Builder", "Planar Faces"),
            StudioDropdownOption(ShapeBuilderWorkflowMode.LIVE_KNOCKOUT_FILLET, "Live Knockout & Fillet", "Non-Destructive")
        )
    }

    CompactStudioDropdown(
        prefixLabel = "Workflow",
        selectedValue = workflowMode,
        options = workflowOptions,
        onValueSelected = { onIntent(WorkspaceIntent.SetShapeBuilderWorkflowMode(it)) },
        accentColor = ZenithEmerald,
        testTag = "dropdown_shape_builder_workflow",
        modifier = Modifier.fillMaxWidth()
    )

    if (workflowMode == ShapeBuilderWorkflowMode.REGION_BUILDER) {
        // Actionable Empty State when < 2 top-level vector shapes exist
        if (vectorLayers.size < 2) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(12.dp)
                    .testTag("shape_builder_empty_state"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (vectorLayers.isEmpty()) "No Vector Shapes Yet" else "Add 1 More Shape to Combine",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Place at least 2 overlapping vector shapes on the canvas to swipe-merge or subtract atomic faces.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onIntent(WorkspaceIntent.AddShapeLayer(com.zenith.studio.data.models.ShapeKind.RECTANGLE)) },
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .testTag("btn_shape_builder_quick_add_rect")
                    ) {
                        Text("+ Rectangle", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                    }
                    Button(
                        onClick = { onIntent(WorkspaceIntent.AddShapeLayer(com.zenith.studio.data.models.ShapeKind.CIRCLE)) },
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElevatedSlate, contentColor = ElectricCyan),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .border(1.dp, ElectricCyan.copy(alpha = 0.55f), RoundedCornerShape(9.dp))
                            .testTag("btn_shape_builder_quick_add_circle")
                    ) {
                        Text("+ Circle", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }

        // 1-tap Merge / Subtract mode pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (!isSubtractMode) ZenithEmerald else CardSurface)
                    .border(1.dp, if (!isSubtractMode) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                    .clickable { onIntent(WorkspaceIntent.UpdateShapeBuilderMode(isSubtract = false)) }
                    .testTag("btn_shape_builder_merge"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+ Merge",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (!isSubtractMode) ObsidianBackground else TextSecondary,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSubtractMode) CoralDanger else CardSurface)
                    .border(1.dp, if (isSubtractMode) CoralDanger else HairlineBorder, RoundedCornerShape(10.dp))
                    .clickable { onIntent(WorkspaceIntent.UpdateShapeBuilderMode(isSubtract = true)) }
                    .testTag("btn_shape_builder_subtract"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "- Subtract",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSubtractMode) Color.White else TextSecondary,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Inline Round Corners toggle + state-bound clamped corner fillet scrubber
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurface)
                .border(1.dp, if (roundCornersMode) ElectricCyan else HairlineBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.RoundedCorner, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Round Corners", style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            ThemedSwitch(
                checked = roundCornersMode,
                onCheckedChange = { onIntent(WorkspaceIntent.SetShapeBuilderRoundCornersMode(it)) },
                modifier = Modifier.testTag("switch_shape_builder_round_corners")
            )
        }
        if (roundCornersMode) {
            var localFillet by remember(filletRadiusPx) { mutableFloatStateOf(filletRadiusPx.coerceIn(0f, 200f)) }
            HorizontalRulerScrubber(
                label = "Corner Fillet Radius",
                value = localFillet,
                valueRange = 0f..200f,
                defaultValue = 20f,
                unitSuffix = " px",
                accentColor = ElectricCyan,
                onLiveChange = { r ->
                    localFillet = r
                    onIntent(WorkspaceIntent.SetShapeBuilderFilletRadius(r))
                },
                onCommit = { r ->
                    localFillet = r
                    onIntent(WorkspaceIntent.SetShapeBuilderFilletRadius(r))
                }
            )
            if (activeLayer?.kind == LayerKind.BEZIER || activeLayer?.kind == LayerKind.SHAPE) {
                Button(
                    onClick = {
                        onIntent(WorkspaceIntent.ApplyVertexCornerFillet(radiusPx = localFillet, commitUndo = true))
                    },
                    shape = RoundedCornerShape(9.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = ElectricCyan),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .border(1.dp, ElectricCyan.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                        .testTag("btn_shape_builder_apply_fillet_active")
                ) {
                    Text(
                        text = "Round Active Shape (${localFillet.toInt()} px)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Convert to Editable Path switch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Convert to Editable Path", style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                Text("Keep merged regions editable without leaving Shape Builder", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = TextMuted)
            }
            ThemedSwitch(
                checked = convertToPath,
                onCheckedChange = { onIntent(WorkspaceIntent.UpdateShapeBuilderMode(convertToPath = it)) },
                modifier = Modifier.testTag("switch_shape_builder_convert_path")
            )
        }

        // Primary action + explicit opt-in Edit Points button
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (vectorLayers.size >= 2) {
                Button(
                    onClick = {
                        onIntent(
                            WorkspaceIntent.ExecuteShapeBuilderBoolean(
                                layerIds = vectorLayers.map { it.id },
                                isSubtract = isSubtractMode
                            )
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSubtractMode) CoralDanger.copy(alpha = 0.22f) else PurpleAccent.copy(alpha = 0.22f),
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .border(
                            1.dp,
                            if (isSubtractMode) CoralDanger.copy(alpha = 0.55f) else PurpleAccent.copy(alpha = 0.5f),
                            RoundedCornerShape(10.dp)
                        )
                        .testTag("btn_shape_builder_combine_all")
                ) {
                    Icon(
                        imageVector = if (isSubtractMode) Icons.Default.RemoveCircleOutline else Icons.Default.JoinFull,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isSubtractMode) "Subtract (${vectorLayers.size})" else "Merge (${vectorLayers.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (activeLayer?.kind == LayerKind.BEZIER || activeLayer?.kind == LayerKind.SHAPE) {
                Button(
                    onClick = { onIntent(WorkspaceIntent.OpenPenEditPointsForActiveLayer) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = ActiveBorderWhite),
                    modifier = Modifier
                        .height(38.dp)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .testTag("btn_shape_builder_edit_points")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit Points", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    } else {
        // LIVE KNOCKOUT & FILLET WORKFLOW
        val cfg = activeLiveGroup?.liveCompoundGroup
        val liveRadius = if (activeLiveGroup != null && transient?.liveFilletLayerId == activeLiveGroup.id) {
            transient.liveFilletRadiusOverride ?: cfg?.filletRadiusPx ?: 30f
        } else {
            cfg?.filletRadiusPx ?: 30f
        }

        if (activeLiveGroup == null) {
            if (vectorLayers.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .testTag("shape_builder_live_empty_state"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Add a Base Shape First",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Place 1 or more vector shapes on the canvas to wrap into a Live Knockout & Fillet group.",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = TextSecondary
                    )
                    Button(
                        onClick = { onIntent(WorkspaceIntent.AddShapeLayer(com.zenith.studio.data.models.ShapeKind.RECTANGLE)) },
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                        modifier = Modifier.fillMaxWidth().height(38.dp)
                    ) {
                        Text("+ Add Rectangle", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                    }
                }
            } else {
                Button(
                    onClick = {
                        onIntent(
                            WorkspaceIntent.CreateLiveCompoundGroup(
                                op = LiveCompoundOp.SUBTRACT,
                                filletRadiusPx = 30f
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(42.dp).testTag("btn_create_live_compound_group")
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Create Live Knockout Group", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
                }
                Text(
                    text = "Wraps shapes into a non-destructive group where moving cutout blocks updates smooth inner, outer & edge-exit corner fillets live.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextMuted
                )
            }
        } else {
            val activeCfg = activeLiveGroup.liveCompoundGroup
            // Boolean Op pills: Subtract | Union | Intersect | Exclude
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                LiveCompoundOp.entries.forEach { op ->
                    val sel = activeCfg.operation == op
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) ElectricCyan else CardSurface)
                            .border(1.dp, if (sel) ElectricCyan else HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable { onIntent(WorkspaceIntent.UpdateLiveCompoundGroup(op = op)) }
                            .testTag("btn_live_op_${op.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = op.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (sel) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Round Corners (Fillet) toggle + live 60fps 0..200px scrubber
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Round Corners (Fillet)", style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                ThemedSwitch(
                    checked = activeCfg.filletEnabled,
                    onCheckedChange = { onIntent(WorkspaceIntent.UpdateLiveCompoundGroup(filletEnabled = it)) },
                    modifier = Modifier.testTag("switch_live_compound_fillet")
                )
            }
            if (activeCfg.filletEnabled) {
                HorizontalRulerScrubber(
                    label = "Fillet Radius",
                    value = liveRadius,
                    valueRange = 0f..200f,
                    defaultValue = 30f,
                    unitSuffix = " px",
                    accentColor = ZenithEmerald,
                    onLiveChange = { r ->
                        transient?.updateLiveFilletRadius(activeLiveGroup.id, r)
                    },
                    onCommit = { r ->
                        transient?.clearLiveFilletRadius()
                        onIntent(WorkspaceIntent.UpdateLiveCompoundGroup(filletEnabled = true, filletRadiusPx = r, commitUndo = true))
                    }
                )
            }

            // Edit Child Shapes toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardSurface)
                    .border(1.dp, if (activeCfg.editChildrenMode) ElectricCyan else HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Edit Child Shapes", style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text("Tap & drag dashed cyan cutout blocks live on canvas", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = TextMuted)
                }
                ThemedSwitch(
                    checked = activeCfg.editChildrenMode,
                    onCheckedChange = { onIntent(WorkspaceIntent.UpdateLiveCompoundGroup(editChildrenMode = it)) },
                    modifier = Modifier.testTag("switch_live_edit_children")
                )
            }

            // Add Cutout Block + Duplicate Selected Child
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = { onIntent(WorkspaceIntent.AddCutoutBlockToLiveCompound) },
                    shape = RoundedCornerShape(9.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = ElectricCyan),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .border(1.dp, ElectricCyan.copy(alpha = 0.5f), RoundedCornerShape(9.dp))
                        .testTag("btn_live_add_cutout")
                ) {
                    Icon(Icons.Default.AddBox, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Cutout", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onIntent(WorkspaceIntent.DuplicateSelectedLiveCompoundChild) },
                    shape = RoundedCornerShape(9.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = TextPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(9.dp))
                        .testTag("btn_live_duplicate_child")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Duplicate Child", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }

            // Bake to Static Path
            Button(
                onClick = { onIntent(WorkspaceIntent.BakeLiveCompoundGroupToStaticPath) },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent.copy(alpha = 0.25f), contentColor = TextPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .border(1.dp, PurpleAccent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    .testTag("btn_live_bake_static_path")
            ) {
                Text("Bake to Static Path", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
fun ShortcutsHelpSheet(
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val shortcuts = listOf(
        "Undo" to "Ctrl + Z",
        "Redo" to "Ctrl + Y",
        "Copy Layer" to "Ctrl + C",
        "Paste Layer" to "Ctrl + V",
        "Duplicate" to "Ctrl + D",
        "Delete Layer" to "Del / Backspace",
        "Select / Move" to "V",
        "Brush Tool" to "B",
        "Text Tool" to "T",
        "Pen Tool" to "P",
        "Toggle Grid" to "G",
        "Deselect" to "Esc"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Keyboard, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Keyboard Shortcuts", style = MaterialTheme.typography.titleLarge, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) }, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(15.dp))
            }
        }

        shortcuts.forEach { (action, keyCombo) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = action, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(text = keyCombo, style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
