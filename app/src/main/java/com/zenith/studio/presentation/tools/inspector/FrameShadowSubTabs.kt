package com.zenith.studio.presentation.tools.inspector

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.BorderShadowKind
import com.zenith.studio.data.models.BorderStrokeType
import com.zenith.studio.data.models.GradientStop
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShadowTypeMode
import com.zenith.studio.data.models.ShadowZOrderMode
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Modular Frame & Shadow Panel with Right-Side Vertical Sub-Tab Rail:
 * - Stroke: Multi-stackable strokes (+ Stroke, #1/#2 chips, Delete), Width (1..120px),
 *           Cap & Join pills, Solid/Gradient paint picker, safe Trim Start/End/Offset, Dash/Gap
 * - Border: Multi-stackable borders, Inside/Center/Outside, Size (1px min), Corner Roundness,
 *           Opacity, Solid/Gradient paint picker, AND Border Offset X / Y + Center Reset
 * - Shadow: Multi-stackable shadows, 7 Shadow Types, Z-Order, Blur, Opacity, Offset X/Y,
 *           Spread (-32..64px), AND Solid/Gradient paint picker
 */
@Composable
fun FrameShadowModularPanel(
    activeLayer: LayerModel?,
    initialSubTab: String = "border",
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val subTabs = remember {
        listOf(
            VerticalSubTabItem("stroke", "Stroke", Icons.Default.Gesture, "frame_tab_stroke"),
            VerticalSubTabItem("border", "Border", Icons.Default.BorderOuter, "frame_tab_border"),
            VerticalSubTabItem("shadow", "Shadow", Icons.Default.AutoAwesome, "frame_tab_shadow")
        )
    }
    var activeTab by remember(initialSubTab) {
        mutableStateOf(if (initialSubTab in listOf("stroke", "border", "shadow")) initialSubTab else "border")
    }

    InspectorSubTabScaffold(
        title = "Frame & Shadow",
        subtitle = activeLayer?.name ?: "No layer selected",
        subTabs = subTabs,
        activeSubTabId = activeTab,
        onSelectSubTab = { activeTab = it },
        onBackToHub = { onIntent(WorkspaceIntent.BackToInspectorHub) },
        onClose = { onIntent(WorkspaceIntent.CollapseInspector) },
        modifier = modifier.testTag("frame_shadow_modular_panel")
    ) { tabId ->
        if (activeLayer == null) {
            Text(
                text = "Select a layer to customize Stroke, Border, and Shadow.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(10.dp)
            )
            return@InspectorSubTabScaffold
        }

        when (tabId) {
            "stroke" -> FrameStrokeSubTab(activeLayer = activeLayer, onIntent = onIntent)
            "border" -> FrameBorderSubTab(activeLayer = activeLayer, onIntent = onIntent)
            "shadow" -> FrameShadowSubTab(activeLayer = activeLayer, onIntent = onIntent)
        }
    }
}

@Composable
private fun FrameStrokeSubTab(
    activeLayer: LayerModel,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transient = LocalTransientGestureState.current
    val explicitStrokes = activeLayer.borderShadows.filter { it.effectiveKind() == BorderShadowKind.STROKE }
    // Seamlessly surface legacy single-stroke BORDER items if no explicit STROKE exists yet
    val strokes = if (explicitStrokes.isNotEmpty()) {
        explicitStrokes
    } else {
        activeLayer.borderShadows.filter {
            it.effectiveKind() == BorderShadowKind.BORDER &&
                (it.strokeTrimStart > 0.001f || it.strokeTrimEnd < 0.999f || it.dashLength > 0.5f || it.strokeEnabled)
        }
    }
    var selectedStrokeId by remember(strokes.size) { mutableStateOf(strokes.lastOrNull()?.id) }
    val current = strokes.firstOrNull { it.id == selectedStrokeId } ?: strokes.firstOrNull()
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Multi-Stackable Stroke Selector Row + Add Stroke Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ZenithEmerald)
                    .clickable { onIntent(WorkspaceIntent.AddStrokeItem) }
                    .padding(horizontal = 10.dp)
                    .testTag("frame_add_stroke_btn"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Add, contentDescription = "Add Stroke", tint = ObsidianBackground, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Stroke", style = MaterialTheme.typography.labelSmall, color = ObsidianBackground, fontWeight = FontWeight.ExtraBold)
                }
            }
            strokes.forEachIndexed { idx, st ->
                val isSel = st.id == current?.id
                Box(
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isSel) ElectricCyan.copy(alpha = 0.2f) else CardSurface)
                        .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { selectedStrokeId = st.id }
                        .padding(horizontal = 9.dp)
                        .testTag("stroke_stack_chip_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "#${idx + 1} (${st.strokeWidth.roundToInt()}px)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ElectricCyan else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (current == null) {
            Text(
                text = "Tap + Stroke above to add stackable vector strokes with Solid/Gradient fills, Trim, and Dashes.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
            return@Column
        }

        // Active Toggle + Delete Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Stroke Active",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                    checked = current.enabled && current.strokeEnabled,
                    onCheckedChange = { checked ->
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(enabled = checked, strokeEnabled = checked)))
                    },
                    modifier = Modifier.testTag("frame_stroke_toggle")
                )
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CoralDanger.copy(alpha = 0.14f))
                    .border(1.dp, CoralDanger.copy(alpha = 0.45f), RoundedCornerShape(btnRadius))
                    .clickable { onIntent(WorkspaceIntent.RemoveBorderShadowFx(current.id)) }
                    .testTag("stroke_delete_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Stroke", tint = CoralDanger, modifier = Modifier.size(18.dp))
            }
        }

        HorizontalRulerScrubber(
            label = "Stroke Width",
            value = current.strokeWidth.coerceAtLeast(1f),
            valueRange = 1f..120f,
            sensitivityPerPx = 0.35f,
            unitSuffix = "px",
            accentColor = ZenithEmerald,
            onLiveChange = { w ->
                transient?.updateInspectorBorder(activeLayer.id, current.id, strokeWidth = w)
            },
            onCommit = { w ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeWidth = w, strokeEnabled = true, enabled = true)))
            },
            testTag = "frame_stroke_width_ruler"
        )

        // Cap & Join Pills
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(0 to "Butt", 1 to "Round", 2 to "Square").forEach { (capVal, capLabel) ->
                FramePillOption(
                    label = capLabel,
                    selected = current.strokeCapStyle == capVal,
                    modifier = Modifier.weight(1f),
                    testTag = "frame_stroke_cap_$capVal",
                    onClick = {
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeCapStyle = capVal)))
                    }
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(0 to "Miter", 1 to "Round", 2 to "Bevel").forEach { (joinVal, joinLabel) ->
                FramePillOption(
                    label = joinLabel,
                    selected = current.strokeJoinStyle == joinVal,
                    modifier = Modifier.weight(1f),
                    testTag = "frame_stroke_join_$joinVal",
                    onClick = {
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeJoinStyle = joinVal)))
                    }
                )
            }
        }

        // Solid | Gradient Paint Picker for Stroke
        FramePaintModeSection(
            titlePrefix = "Stroke",
            useGradient = current.strokeUseGradient,
            solidColorArgb = current.strokeColorArgb,
            endColorArgb = current.strokeEndColorArgb,
            opacity = current.strokeOpacity,
            gradientAngle = current.strokeGradientAngle,
            gradientPattern = current.strokeGradientPattern,
            testTagPrefix = "stroke_paint",
            onToggleGradient = { useGrad ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.withStrokeGradientToggle(useGrad)))
            },
            onSolidColorChanged = { argb, op ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.withStrokeStartColor(argb, op)))
            },
            onEndColorChanged = { argb ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.withStrokeEndColor(argb)))
            },
            onPatternChanged = { pat ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeGradientPattern = pat, strokeUseGradient = true)))
            },
            onAngleCommit = { ang ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeGradientAngle = ang, strokeUseGradient = true)))
            },
            onEyedropperClick = { onIntent(WorkspaceIntent.ToggleEyedropperMode) }
        )

        // Safe Trim Start / End / Offset (0..100%; Start >= End cleanly renders empty)
        HorizontalRulerScrubber(
            label = "Trim Start",
            value = current.strokeTrimStart * 100f,
            valueRange = 0f..100f,
            sensitivityPerPx = 0.35f,
            unitSuffix = "%",
            accentColor = ElectricCyan,
            onLiveChange = { pct ->
                transient?.updateInspectorBorder(activeLayer.id, current.id, trimStart = pct / 100f)
            },
            onCommit = { pct ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeTrimStart = (pct / 100f).coerceIn(0f, 1f))))
            },
            testTag = "frame_stroke_trim_start"
        )

        HorizontalRulerScrubber(
            label = "Trim End",
            value = current.strokeTrimEnd * 100f,
            valueRange = 0f..100f,
            sensitivityPerPx = 0.35f,
            unitSuffix = "%",
            accentColor = ElectricCyan,
            onLiveChange = { pct ->
                transient?.updateInspectorBorder(activeLayer.id, current.id, trimEnd = pct / 100f)
            },
            onCommit = { pct ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeTrimEnd = (pct / 100f).coerceIn(0f, 1f))))
            },
            testTag = "frame_stroke_trim_end"
        )

        HorizontalRulerScrubber(
            label = "Trim Offset",
            value = current.strokeTrimOffset * 100f,
            valueRange = -100f..100f,
            sensitivityPerPx = 0.45f,
            unitSuffix = "%",
            accentColor = ZenithEmerald,
            onLiveChange = { pct ->
                transient?.updateInspectorBorder(activeLayer.id, current.id, trimOffset = pct / 100f)
            },
            onCommit = { pct ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeTrimOffset = (pct / 100f).coerceIn(-1f, 1f))))
            },
            testTag = "frame_stroke_trim_offset"
        )

        HorizontalRulerScrubber(
            label = "Dash Length",
            value = current.dashLength,
            valueRange = 0f..60f,
            sensitivityPerPx = 0.25f,
            unitSuffix = "px",
            accentColor = TextSecondary,
            onLiveChange = { dash ->
                val gap = if (dash > 0.5f && current.dashGap < 1f) dash else current.dashGap
                transient?.updateLiveBorderShadow(activeLayer.id, current.copy(dashLength = dash, dashGap = gap))
            },
            onCommit = { dash ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                val gap = if (dash > 0.5f && current.dashGap < 1f) dash else current.dashGap
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(dashLength = dash, dashGap = gap)))
            },
            testTag = "frame_stroke_dash_length"
        )

        if (current.dashLength > 0.5f) {
            HorizontalRulerScrubber(
                label = "Dash Gap",
                value = current.dashGap,
                valueRange = 1f..60f,
                sensitivityPerPx = 0.25f,
                unitSuffix = "px",
                accentColor = TextSecondary,
                onLiveChange = { gap ->
                    transient?.updateLiveBorderShadow(activeLayer.id, current.copy(dashGap = gap))
                },
                onCommit = { gap ->
                    transient?.clear()
                    onIntent(WorkspaceIntent.RecordUndoSnapshot)
                    onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(dashGap = gap)))
                },
                testTag = "frame_stroke_dash_gap"
            )
        }
    }
}

@Composable
private fun FrameBorderSubTab(
    activeLayer: LayerModel,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transient = LocalTransientGestureState.current
    val borders = activeLayer.borderShadows.filter {
        it.effectiveKind() == BorderShadowKind.BORDER ||
            (it.effectiveKind() == BorderShadowKind.COMBINED && it.strokeEnabled)
    }
    var selectedBorderId by remember(borders.size) { mutableStateOf(borders.lastOrNull()?.id) }
    val current = borders.firstOrNull { it.id == selectedBorderId } ?: borders.firstOrNull()
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Stack selector + Add Border button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ZenithEmerald)
                    .clickable { onIntent(WorkspaceIntent.AddBorderItem) }
                    .padding(horizontal = 10.dp)
                    .testTag("frame_add_border_btn"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Add, contentDescription = "Add Border", tint = ObsidianBackground, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Border", style = MaterialTheme.typography.labelSmall, color = ObsidianBackground, fontWeight = FontWeight.ExtraBold)
                }
            }
            borders.forEachIndexed { idx, b ->
                val isSel = b.id == current?.id
                Box(
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isSel) ElectricCyan.copy(alpha = 0.2f) else CardSurface)
                        .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { selectedBorderId = b.id }
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "#${idx + 1} (${b.strokeWidth.roundToInt()}px)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ElectricCyan else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (current == null) {
            Text(
                text = "Tap + Border above to add crisp 1px+ solid, gradient, or offset borders.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
            return@Column
        }

        // Placement selector: Inside / Center / Outside + Delete
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(
                BorderStrokeType.INSIDE to "Inside",
                BorderStrokeType.CENTER to "Center",
                BorderStrokeType.OUTSIDE to "Outside"
            ).forEach { (type, label) ->
                FramePillOption(
                    label = label,
                    selected = current.resolvedBorderPlacement() == type,
                    modifier = Modifier.weight(1f),
                    testTag = "border_placement_${label.lowercase()}",
                    onClick = {
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(borderType = type, strokeEnabled = true, enabled = true)))
                    }
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CoralDanger.copy(alpha = 0.14f))
                    .border(1.dp, CoralDanger.copy(alpha = 0.45f), RoundedCornerShape(btnRadius))
                    .clickable { onIntent(WorkspaceIntent.RemoveBorderShadowFx(current.id)) }
                    .testTag("border_delete_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Border", tint = CoralDanger, modifier = Modifier.size(17.dp))
            }
        }

        // Size (min 1px)
        HorizontalRulerScrubber(
            label = "Border Size",
            value = current.strokeWidth.coerceAtLeast(1f),
            valueRange = 1f..120f,
            sensitivityPerPx = 0.35f,
            unitSuffix = "px",
            accentColor = ZenithEmerald,
            onLiveChange = { w ->
                transient?.updateInspectorBorder(activeLayer.id, current.id, strokeWidth = w)
            },
            onCommit = { w ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeWidth = w, strokeEnabled = true, enabled = true)))
            },
            testTag = "border_size_ruler"
        )

        // Solid | Gradient Paint Picker for Border
        FramePaintModeSection(
            titlePrefix = "Border",
            useGradient = current.strokeUseGradient,
            solidColorArgb = current.strokeColorArgb,
            endColorArgb = current.strokeEndColorArgb,
            opacity = current.strokeOpacity,
            gradientAngle = current.strokeGradientAngle,
            gradientPattern = current.strokeGradientPattern,
            testTagPrefix = "border_paint",
            onToggleGradient = { useGrad ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.withStrokeGradientToggle(useGrad)))
            },
            onSolidColorChanged = { argb, op ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.withStrokeStartColor(argb, op)))
            },
            onEndColorChanged = { argb ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.withStrokeEndColor(argb)))
            },
            onPatternChanged = { pat ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeGradientPattern = pat, strokeUseGradient = true)))
            },
            onAngleCommit = { ang ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeGradientAngle = ang, strokeUseGradient = true)))
            },
            onEyedropperClick = { onIntent(WorkspaceIntent.ToggleEyedropperMode) }
        )

        // Border Offset X & Offset Y + Center Reset
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "BORDER OFFSET (X / Y)",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
                fontWeight = FontWeight.ExtraBold
            )
            Row(
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurfaceElevated)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable {
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(borderOffsetX = 0f, borderOffsetY = 0f)))
                    }
                    .padding(horizontal = 8.dp)
                    .testTag("border_offset_center_reset"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.CenterFocusStrong, contentDescription = "Center Reset Border Offset", tint = ElectricCyan, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Center Reset", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
        }

        HorizontalRulerScrubber(
            label = "Offset X",
            value = current.borderOffsetX,
            valueRange = -150f..150f,
            sensitivityPerPx = 0.45f,
            unitSuffix = "px",
            accentColor = ElectricCyan,
            onLiveChange = { ox ->
                transient?.updateInspectorBorder(activeLayer.id, current.id, offsetX = ox)
            },
            onCommit = { ox ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(borderOffsetX = ox, strokeEnabled = true, enabled = true)))
            },
            testTag = "border_offset_x_ruler"
        )

        HorizontalRulerScrubber(
            label = "Offset Y",
            value = current.borderOffsetY,
            valueRange = -150f..150f,
            sensitivityPerPx = 0.45f,
            unitSuffix = "px",
            accentColor = ElectricCyan,
            onLiveChange = { oy ->
                transient?.updateInspectorBorder(activeLayer.id, current.id, offsetY = oy)
            },
            onCommit = { oy ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(borderOffsetY = oy, strokeEnabled = true, enabled = true)))
            },
            testTag = "border_offset_y_ruler"
        )

        HorizontalRulerScrubber(
            label = "Corner Roundness",
            value = current.borderCornerRadius,
            valueRange = 0f..100f,
            sensitivityPerPx = 0.35f,
            unitSuffix = "px",
            accentColor = ZenithEmerald,
            onLiveChange = { r ->
                transient?.updateLiveBorderShadow(activeLayer.id, current.copy(borderCornerRadius = r))
            },
            onCommit = { r ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(borderCornerRadius = r)))
            },
            testTag = "border_roundness_ruler"
        )

        HorizontalRulerScrubber(
            label = "Border Opacity",
            value = current.strokeOpacity * 100f,
            valueRange = 0f..100f,
            sensitivityPerPx = 0.4f,
            unitSuffix = "%",
            accentColor = ZenithEmerald,
            onLiveChange = { pct ->
                transient?.updateLiveBorderShadow(activeLayer.id, current.copy(strokeOpacity = (pct / 100f).coerceIn(0f, 1f)))
            },
            onCommit = { pct ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeOpacity = (pct / 100f).coerceIn(0f, 1f))))
            },
            testTag = "border_opacity_ruler"
        )

        // Restored Dash, Gap, Line Cap, Line Join controls for Border
        HorizontalRulerScrubber(
            label = "Dash Length",
            value = current.dashLength,
            valueRange = 0f..60f,
            sensitivityPerPx = 0.25f,
            unitSuffix = "px",
            accentColor = ElectricCyan,
            onLiveChange = { dash ->
                val gap = if (dash > 0.5f && current.dashGap < 1f) dash else current.dashGap
                transient?.updateLiveBorderShadow(activeLayer.id, current.copy(dashLength = dash, dashGap = gap))
            },
            onCommit = { dash ->
                transient?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                val gap = if (dash > 0.5f && current.dashGap < 1f) dash else current.dashGap
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(dashLength = dash, dashGap = gap)))
            },
            testTag = "border_dash_length_ruler"
        )

        if (current.dashLength > 0.5f) {
            HorizontalRulerScrubber(
                label = "Dash Gap",
                value = current.dashGap,
                valueRange = 1f..60f,
                sensitivityPerPx = 0.25f,
                unitSuffix = "px",
                accentColor = ElectricCyan,
                onLiveChange = { gap ->
                    transient?.updateLiveBorderShadow(activeLayer.id, current.copy(dashGap = gap))
                },
                onCommit = { gap ->
                    transient?.clear()
                    onIntent(WorkspaceIntent.RecordUndoSnapshot)
                    onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(dashGap = gap)))
                },
                testTag = "border_dash_gap_ruler"
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(0 to "Butt", 1 to "Round", 2 to "Square").forEach { (capVal, capLabel) ->
                FramePillOption(
                    label = capLabel,
                    selected = current.strokeCapStyle == capVal,
                    modifier = Modifier.weight(1f),
                    testTag = "border_cap_$capVal",
                    onClick = {
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeCapStyle = capVal)))
                    }
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(0 to "Miter", 1 to "Round", 2 to "Bevel").forEach { (joinVal, joinLabel) ->
                FramePillOption(
                    label = joinLabel,
                    selected = current.strokeJoinStyle == joinVal,
                    modifier = Modifier.weight(1f),
                    testTag = "border_join_$joinVal",
                    onClick = {
                        onIntent(WorkspaceIntent.RecordUndoSnapshot)
                        onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.copy(strokeJoinStyle = joinVal)))
                    }
                )
            }
        }
    }
}

@Composable
private fun FrameShadowSubTab(
    activeLayer: LayerModel,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transient = LocalTransientGestureState.current
    val shadows = activeLayer.borderShadows.filter { !it.isBorderOrStroke() }
    var selectedShadowId by remember(shadows.size) { mutableStateOf(shadows.lastOrNull()?.id) }
    val current = shadows.firstOrNull { it.id == selectedShadowId } ?: shadows.firstOrNull()
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ZenithEmerald)
                    .clickable { onIntent(WorkspaceIntent.AddShadowItem) }
                    .padding(horizontal = 10.dp)
                    .testTag("frame_add_shadow_btn"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Add, contentDescription = "Add Shadow", tint = ObsidianBackground, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Shadow", style = MaterialTheme.typography.labelSmall, color = ObsidianBackground, fontWeight = FontWeight.ExtraBold)
                }
            }
            shadows.forEachIndexed { idx, sh ->
                val isSel = sh.id == current?.id
                Box(
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isSel) ElectricCyan.copy(alpha = 0.2f) else CardSurface)
                        .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { selectedShadowId = sh.id }
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "#${idx + 1} ${sh.shadowType.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ElectricCyan else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (current == null) {
            Text(
                text = "Tap + Shadow above to add solid or gradient drop, inner, long, retro, or multi-elevation shadows.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
            return@Column
        }

        // Shadow Type chips (scrollable) + FIXED PINNED right-edge Delete button (48x48dp with left gradient fade)
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 52.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShadowTypeMode.entries.forEach { mode ->
                    val isSel = current.shadowType == mode
                    Box(
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (isSel) ZenithEmerald else CardSurface)
                            .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable {
                                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                                onIntent(
                                    WorkspaceIntent.UpdateBorderShadowFx(
                                        current.copy(
                                            shadowType = mode,
                                            dropShadowEnabled = mode != ShadowTypeMode.INNER_SHADOW,
                                            innerShadowEnabled = mode == ShadowTypeMode.INNER_SHADOW,
                                            enabled = true
                                        )
                                    )
                                )
                            }
                            .padding(horizontal = 9.dp)
                            .testTag("shadow_type_chip_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Pinned right-edge Delete container with left fade so it NEVER scrolls offscreen
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(16.dp)
                        .heightIn(min = 48.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, com.example.ui.theme.ElevatedSlate)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CoralDanger.copy(alpha = 0.16f))
                        .border(1.dp, CoralDanger.copy(alpha = 0.55f), RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.RemoveBorderShadowFx(current.id)) }
                        .testTag("shadow_delete_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete Shadow",
                        tint = CoralDanger,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Helper for live + commit updates
        fun liveShadow(updated: BorderShadowItem) {
            transient?.updateLiveBorderShadow(activeLayer.id, updated)
        }
        fun commitShadow(updated: BorderShadowItem) {
            transient?.clear()
            onIntent(WorkspaceIntent.RecordUndoSnapshot)
            onIntent(WorkspaceIntent.UpdateBorderShadowFx(updated))
        }

        // Discriminated per-ShadowTypeMode parameter controls
        when (current.shadowType) {
            ShadowTypeMode.DROP_SHADOW -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    FramePillOption(
                        label = "Behind Border",
                        selected = current.shadowZOrder == ShadowZOrderMode.BEHIND_BORDER,
                        modifier = Modifier.weight(1f),
                        testTag = "shadow_z_behind",
                        onClick = { commitShadow(current.copy(shadowZOrder = ShadowZOrderMode.BEHIND_BORDER)) }
                    )
                    FramePillOption(
                        label = "Over Border",
                        selected = current.shadowZOrder == ShadowZOrderMode.OVER_BORDER,
                        modifier = Modifier.weight(1f),
                        testTag = "shadow_z_over",
                        onClick = { commitShadow(current.copy(shadowZOrder = ShadowZOrderMode.OVER_BORDER)) }
                    )
                }
                HorizontalRulerScrubber(
                    label = "Distance",
                    value = current.shadowDistancePx,
                    valueRange = 0f..180f,
                    sensitivityPerPx = 0.45f,
                    unitSuffix = "px",
                    accentColor = ElectricCyan,
                    onLiveChange = { d ->
                        val r = Math.toRadians(current.shadowAngleDegrees.toDouble())
                        liveShadow(current.copy(shadowDistancePx = d, shadowOffsetX = (cos(r) * d).toFloat(), shadowOffsetY = (sin(r) * d).toFloat()))
                    },
                    onCommit = { d ->
                        val r = Math.toRadians(current.shadowAngleDegrees.toDouble())
                        commitShadow(current.copy(shadowDistancePx = d, shadowOffsetX = (cos(r) * d).toFloat(), shadowOffsetY = (sin(r) * d).toFloat()))
                    },
                    testTag = "shadow_distance_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Angle",
                    value = current.shadowAngleDegrees,
                    valueRange = 0f..360f,
                    sensitivityPerPx = 0.65f,
                    unitSuffix = "°",
                    accentColor = ElectricCyan,
                    onLiveChange = { deg ->
                        val r = Math.toRadians(deg.toDouble())
                        liveShadow(current.copy(shadowAngleDegrees = deg, shadowOffsetX = (cos(r) * current.shadowDistancePx).toFloat(), shadowOffsetY = (sin(r) * current.shadowDistancePx).toFloat()))
                    },
                    onCommit = { deg ->
                        val r = Math.toRadians(deg.toDouble())
                        commitShadow(current.copy(shadowAngleDegrees = deg, shadowOffsetX = (cos(r) * current.shadowDistancePx).toFloat(), shadowOffsetY = (sin(r) * current.shadowDistancePx).toFloat()))
                    },
                    testTag = "shadow_angle_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Blur Radius",
                    value = current.shadowRadius,
                    valueRange = 0f..120f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "px",
                    accentColor = ZenithEmerald,
                    onLiveChange = { r -> liveShadow(current.copy(shadowRadius = r)) },
                    onCommit = { r -> commitShadow(current.copy(shadowRadius = r)) },
                    testTag = "shadow_blur_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Spread",
                    value = current.shadowSpread,
                    valueRange = -32f..64f,
                    sensitivityPerPx = 0.25f,
                    unitSuffix = "px",
                    accentColor = ZenithEmerald,
                    onLiveChange = { sp -> liveShadow(current.copy(shadowSpread = sp)) },
                    onCommit = { sp -> commitShadow(current.copy(shadowSpread = sp)) },
                    testTag = "shadow_spread_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Opacity",
                    value = current.shadowOpacity * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan,
                    onLiveChange = { pct -> liveShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    testTag = "shadow_opacity_ruler"
                )
            }

            ShadowTypeMode.INNER_SHADOW -> {
                // Dedicated Inner Shadow panel — NO Behind/Over Border Z-Order toggle
                HorizontalRulerScrubber(
                    label = "Inner Distance",
                    value = current.innerDistancePx,
                    valueRange = 0f..120f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "px",
                    accentColor = ElectricCyan,
                    onLiveChange = { d -> liveShadow(current.copy(innerDistancePx = d, innerShadowEnabled = true)) },
                    onCommit = { d -> commitShadow(current.copy(innerDistancePx = d, innerShadowEnabled = true)) },
                    testTag = "inner_shadow_distance_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Inner Angle",
                    value = current.innerAngleDegrees,
                    valueRange = 0f..360f,
                    sensitivityPerPx = 0.65f,
                    unitSuffix = "°",
                    accentColor = ElectricCyan,
                    onLiveChange = { deg -> liveShadow(current.copy(innerAngleDegrees = deg, innerShadowEnabled = true)) },
                    onCommit = { deg -> commitShadow(current.copy(innerAngleDegrees = deg, innerShadowEnabled = true)) },
                    testTag = "inner_shadow_angle_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Choke",
                    value = current.innerChoke * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "%",
                    accentColor = ZenithEmerald,
                    onLiveChange = { pct -> liveShadow(current.copy(innerChoke = (pct / 100f).coerceIn(0f, 1f), innerShadowEnabled = true)) },
                    onCommit = { pct -> commitShadow(current.copy(innerChoke = (pct / 100f).coerceIn(0f, 1f), innerShadowEnabled = true)) },
                    testTag = "inner_shadow_choke_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Inner Blur",
                    value = current.innerRadius,
                    valueRange = 0f..120f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "px",
                    accentColor = ZenithEmerald,
                    onLiveChange = { r -> liveShadow(current.copy(innerRadius = r, innerShadowEnabled = true)) },
                    onCommit = { r -> commitShadow(current.copy(innerRadius = r, innerShadowEnabled = true)) },
                    testTag = "shadow_blur_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Inner Opacity",
                    value = current.innerOpacity * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan,
                    onLiveChange = { pct -> liveShadow(current.copy(innerOpacity = (pct / 100f).coerceIn(0f, 1f), innerShadowEnabled = true)) },
                    onCommit = { pct -> commitShadow(current.copy(innerOpacity = (pct / 100f).coerceIn(0f, 1f), innerShadowEnabled = true)) },
                    testTag = "shadow_opacity_ruler"
                )
            }

            ShadowTypeMode.LONG_SHADOW -> {
                HorizontalRulerScrubber(
                    label = "Length",
                    value = current.longShadowSize * 100f,
                    valueRange = 1f..100f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "%",
                    accentColor = ZenithEmerald,
                    onLiveChange = { pct -> liveShadow(current.copy(longShadowSize = (pct / 100f).coerceIn(0.01f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(longShadowSize = (pct / 100f).coerceIn(0.01f, 1f))) },
                    testTag = "long_shadow_length_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Angle",
                    value = current.longShadowAngleDegrees,
                    valueRange = 0f..360f,
                    sensitivityPerPx = 0.65f,
                    unitSuffix = "°",
                    accentColor = ElectricCyan,
                    onLiveChange = { deg -> liveShadow(current.copy(longShadowAngleDegrees = deg, longShadowAngle = deg)) },
                    onCommit = { deg -> commitShadow(current.copy(longShadowAngleDegrees = deg, longShadowAngle = deg)) },
                    testTag = "long_shadow_angle_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Fade / Smoothness",
                    value = current.longShadowFade * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan,
                    onLiveChange = { pct -> liveShadow(current.copy(longShadowFade = (pct / 100f).coerceIn(0f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(longShadowFade = (pct / 100f).coerceIn(0f, 1f))) },
                    testTag = "long_shadow_fade_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Solidity",
                    value = current.longShadowSolidity * 100f,
                    valueRange = 5f..100f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "%",
                    accentColor = ZenithEmerald,
                    onLiveChange = { pct -> liveShadow(current.copy(longShadowSolidity = (pct / 100f).coerceIn(0.05f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(longShadowSolidity = (pct / 100f).coerceIn(0.05f, 1f))) },
                    testTag = "long_shadow_solidity_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Shadow Opacity",
                    value = current.longShadowAlpha * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan,
                    onLiveChange = { pct ->
                        val a = (pct / 100f).coerceIn(0f, 1f)
                        liveShadow(current.copy(longShadowAlpha = a, shadowOpacity = a))
                    },
                    onCommit = { pct ->
                        val a = (pct / 100f).coerceIn(0f, 1f)
                        commitShadow(current.copy(longShadowAlpha = a, shadowOpacity = a))
                    },
                    testTag = "shadow_opacity_ruler"
                )
            }

            ShadowTypeMode.SMOOTH_MULTI_ELEVATION -> {
                HorizontalRulerScrubber(
                    label = "Elevation",
                    value = current.multiElevationHeight,
                    valueRange = 1f..100f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "dp",
                    accentColor = ZenithEmerald,
                    onLiveChange = { el -> liveShadow(current.copy(multiElevationHeight = el, elevationLevelDp = el)) },
                    onCommit = { el -> commitShadow(current.copy(multiElevationHeight = el, elevationLevelDp = el)) },
                    testTag = "multi_shadow_elevation_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Light Angle",
                    value = current.multiLightDirectionDeg,
                    valueRange = 0f..360f,
                    sensitivityPerPx = 0.65f,
                    unitSuffix = "°",
                    accentColor = ElectricCyan,
                    onLiveChange = { deg -> liveShadow(current.copy(multiLightDirectionDeg = deg, shadowAngleDegrees = deg)) },
                    onCommit = { deg -> commitShadow(current.copy(multiLightDirectionDeg = deg, shadowAngleDegrees = deg)) },
                    testTag = "multi_shadow_angle_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Ambient Softness",
                    value = current.ambientSoftness * 100f,
                    valueRange = 10f..150f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan,
                    onLiveChange = { pct -> liveShadow(current.copy(ambientSoftness = (pct / 100f).coerceIn(0.1f, 1.5f))) },
                    onCommit = { pct -> commitShadow(current.copy(ambientSoftness = (pct / 100f).coerceIn(0.1f, 1.5f))) },
                    testTag = "multi_shadow_softness_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Key Darkness",
                    value = current.keyUmbraDarkness * 100f,
                    valueRange = 5f..100f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "%",
                    accentColor = ZenithEmerald,
                    onLiveChange = { pct -> liveShadow(current.copy(keyUmbraDarkness = (pct / 100f).coerceIn(0.05f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(keyUmbraDarkness = (pct / 100f).coerceIn(0.05f, 1f))) },
                    testTag = "multi_shadow_darkness_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Opacity",
                    value = current.shadowOpacity * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan,
                    onLiveChange = { pct -> liveShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    testTag = "shadow_opacity_ruler"
                )
            }

            ShadowTypeMode.RETRO_BLOCK -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Connect Corners (3D Extrude)", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                    com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                        checked = current.retroConnectCorners,
                        onCheckedChange = { checked -> commitShadow(current.copy(retroConnectCorners = checked)) },
                        modifier = Modifier.testTag("retro_connect_corners_switch")
                    )
                }
                HorizontalRulerScrubber(
                    label = "Extrusion Depth",
                    value = current.retroExtrusionDepthPx,
                    valueRange = 2f..80f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "px",
                    accentColor = ZenithEmerald,
                    onLiveChange = { d ->
                        val r = Math.toRadians(current.shadowAngleDegrees.toDouble())
                        liveShadow(current.copy(retroExtrusionDepthPx = d, retroOffsetX = (cos(r) * d).toFloat(), retroOffsetY = (sin(r) * d).toFloat()))
                    },
                    onCommit = { d ->
                        val r = Math.toRadians(current.shadowAngleDegrees.toDouble())
                        commitShadow(current.copy(retroExtrusionDepthPx = d, retroOffsetX = (cos(r) * d).toFloat(), retroOffsetY = (sin(r) * d).toFloat()))
                    },
                    testTag = "retro_depth_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Angle",
                    value = current.shadowAngleDegrees,
                    valueRange = 0f..360f,
                    sensitivityPerPx = 0.65f,
                    unitSuffix = "°",
                    accentColor = ElectricCyan,
                    onLiveChange = { deg ->
                        val r = Math.toRadians(deg.toDouble())
                        liveShadow(current.copy(shadowAngleDegrees = deg, retroOffsetX = (cos(r) * current.retroExtrusionDepthPx).toFloat(), retroOffsetY = (sin(r) * current.retroExtrusionDepthPx).toFloat()))
                    },
                    onCommit = { deg ->
                        val r = Math.toRadians(deg.toDouble())
                        commitShadow(current.copy(shadowAngleDegrees = deg, retroOffsetX = (cos(r) * current.retroExtrusionDepthPx).toFloat(), retroOffsetY = (sin(r) * current.retroExtrusionDepthPx).toFloat()))
                    },
                    testTag = "retro_angle_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Outline Width",
                    value = current.retroOutlineWidthPx,
                    valueRange = 0f..16f,
                    sensitivityPerPx = 0.15f,
                    unitSuffix = "px",
                    accentColor = ZenithEmerald,
                    onLiveChange = { w -> liveShadow(current.copy(retroOutlineWidthPx = w, retroOutlineThicknessPx = w)) },
                    onCommit = { w -> commitShadow(current.copy(retroOutlineWidthPx = w, retroOutlineThicknessPx = w)) },
                    testTag = "retro_outline_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Opacity",
                    value = current.shadowOpacity * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan,
                    onLiveChange = { pct -> liveShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    testTag = "shadow_opacity_ruler"
                )
            }

            ShadowTypeMode.PERSPECTIVE_CAST -> {
                HorizontalRulerScrubber(
                    label = "Cast Skew",
                    value = current.perspectiveSkewX,
                    valueRange = -75f..75f,
                    sensitivityPerPx = 0.45f,
                    unitSuffix = "°",
                    accentColor = ElectricCyan,
                    onLiveChange = { sk -> liveShadow(current.copy(perspectiveSkewX = sk)) },
                    onCommit = { sk -> commitShadow(current.copy(perspectiveSkewX = sk)) },
                    testTag = "persp_skew_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Stretch / Height",
                    value = current.perspectiveScaleY * 100f,
                    valueRange = 10f..150f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "%",
                    accentColor = ZenithEmerald,
                    onLiveChange = { pct -> liveShadow(current.copy(perspectiveScaleY = (pct / 100f).coerceIn(0.1f, 1.5f))) },
                    onCommit = { pct -> commitShadow(current.copy(perspectiveScaleY = (pct / 100f).coerceIn(0.1f, 1.5f))) },
                    testTag = "persp_stretch_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Far Blur",
                    value = current.perspectiveFarBlurPx,
                    valueRange = 0f..120f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "px",
                    accentColor = ElectricCyan,
                    onLiveChange = { b -> liveShadow(current.copy(perspectiveFarBlurPx = b)) },
                    onCommit = { b -> commitShadow(current.copy(perspectiveFarBlurPx = b)) },
                    testTag = "persp_far_blur_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Horizon Fade",
                    value = current.perspectiveHorizonFade * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "%",
                    accentColor = ZenithEmerald,
                    onLiveChange = { pct -> liveShadow(current.copy(perspectiveHorizonFade = (pct / 100f).coerceIn(0f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(perspectiveHorizonFade = (pct / 100f).coerceIn(0f, 1f))) },
                    testTag = "persp_fade_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Opacity",
                    value = current.shadowOpacity * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan,
                    onLiveChange = { pct -> liveShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    testTag = "shadow_opacity_ruler"
                )
            }

            ShadowTypeMode.CURVED_PAPER_LIFT -> {
                HorizontalRulerScrubber(
                    label = "Lift Distance",
                    value = current.paperLiftDistancePx,
                    valueRange = 4f..80f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "px",
                    accentColor = ZenithEmerald,
                    onLiveChange = { d -> liveShadow(current.copy(paperLiftDistancePx = d, paperCornerDropOffsetPx = d)) },
                    onCommit = { d -> commitShadow(current.copy(paperLiftDistancePx = d, paperCornerDropOffsetPx = d)) },
                    testTag = "paper_lift_dist_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Corner Curl",
                    value = current.paperLiftBow * 100f,
                    valueRange = 5f..100f,
                    sensitivityPerPx = 0.35f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan,
                    onLiveChange = { pct -> liveShadow(current.copy(paperLiftBow = (pct / 100f).coerceIn(0.05f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(paperLiftBow = (pct / 100f).coerceIn(0.05f, 1f))) },
                    testTag = "paper_curl_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Corner Blur",
                    value = current.paperCornerBlurPx,
                    valueRange = 4f..60f,
                    sensitivityPerPx = 0.3f,
                    unitSuffix = "px",
                    accentColor = ElectricCyan,
                    onLiveChange = { b -> liveShadow(current.copy(paperCornerBlurPx = b)) },
                    onCommit = { b -> commitShadow(current.copy(paperCornerBlurPx = b)) },
                    testTag = "paper_blur_ruler"
                )
                HorizontalRulerScrubber(
                    label = "Opacity",
                    value = current.shadowOpacity * 100f,
                    valueRange = 0f..100f,
                    sensitivityPerPx = 0.4f,
                    unitSuffix = "%",
                    accentColor = ZenithEmerald,
                    onLiveChange = { pct -> liveShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    onCommit = { pct -> commitShadow(current.copy(shadowOpacity = (pct / 100f).coerceIn(0f, 1f))) },
                    testTag = "shadow_opacity_ruler"
                )
            }
        }

        // Solid | Gradient Paint Picker for Shadow
        val isInner = current.shadowType == ShadowTypeMode.INNER_SHADOW
        FramePaintModeSection(
            titlePrefix = "Shadow",
            useGradient = if (isInner) current.innerUseGradient else current.shadowUseGradient,
            solidColorArgb = if (isInner) current.innerColorArgb else current.shadowColorArgb,
            endColorArgb = if (isInner) current.innerEndColorArgb else current.shadowEndColorArgb,
            opacity = if (isInner) current.innerOpacity else current.shadowOpacity,
            gradientAngle = if (isInner) current.innerGradientAngle else current.shadowGradientAngle,
            gradientPattern = if (isInner) current.innerGradientPattern else current.shadowGradientPattern,
            testTagPrefix = "shadow_paint",
            onToggleGradient = { useGrad ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.withShadowGradientToggle(useGrad)))
            },
            onSolidColorChanged = { argb, op ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.withShadowStartColor(argb, op)))
            },
            onEndColorChanged = { argb ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateBorderShadowFx(current.withShadowEndColor(argb)))
            },
            onPatternChanged = { pat ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(
                    WorkspaceIntent.UpdateBorderShadowFx(
                        current.copy(
                            shadowGradientPattern = pat,
                            innerGradientPattern = pat,
                            shadowUseGradient = true,
                            innerUseGradient = if (isInner) true else current.innerUseGradient
                        )
                    )
                )
            },
            onAngleCommit = { ang ->
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(
                    WorkspaceIntent.UpdateBorderShadowFx(
                        current.copy(
                            shadowGradientAngle = ang,
                            innerGradientAngle = ang,
                            shadowUseGradient = true,
                            innerUseGradient = if (isInner) true else current.innerUseGradient
                        )
                    )
                )
            },
            onEyedropperClick = { onIntent(WorkspaceIntent.ToggleEyedropperMode) }
        )
    }
}

private fun BorderShadowItem.withStrokeGradientToggle(useGrad: Boolean): BorderShadowItem {
    val stops = if (useGrad && strokeStops.size < 2) {
        listOf(GradientStop(0f, strokeColorArgb), GradientStop(1f, strokeEndColorArgb))
    } else strokeStops
    return copy(strokeUseGradient = useGrad, strokeStops = stops)
}

private fun BorderShadowItem.withStrokeStartColor(argb: Long, opacity: Float): BorderShadowItem {
    val updatedStops = if (strokeStops.size >= 2) {
        strokeStops.mapIndexed { idx, st -> if (idx == 0) st.copy(colorArgb = argb) else st }
    } else {
        listOf(GradientStop(0f, argb), GradientStop(1f, strokeEndColorArgb))
    }
    return copy(strokeColorArgb = argb, strokeOpacity = opacity, strokeStops = updatedStops)
}

private fun BorderShadowItem.withStrokeEndColor(argb: Long): BorderShadowItem {
    val updatedStops = if (strokeStops.size >= 2) {
        strokeStops.mapIndexed { idx, st -> if (idx == strokeStops.lastIndex) st.copy(colorArgb = argb) else st }
    } else {
        listOf(GradientStop(0f, strokeColorArgb), GradientStop(1f, argb))
    }
    return copy(strokeEndColorArgb = argb, strokeStops = updatedStops)
}

private fun BorderShadowItem.withShadowGradientToggle(useGrad: Boolean): BorderShadowItem {
    val shStops = if (useGrad && shadowStops.size < 2) {
        listOf(GradientStop(0f, shadowColorArgb), GradientStop(1f, shadowEndColorArgb))
    } else shadowStops
    val inStops = if (useGrad && innerStops.size < 2) {
        listOf(GradientStop(0f, innerColorArgb), GradientStop(1f, innerEndColorArgb))
    } else innerStops
    return copy(
        shadowUseGradient = useGrad,
        innerUseGradient = useGrad,
        shadowStops = shStops,
        innerStops = inStops
    )
}

private fun BorderShadowItem.withShadowStartColor(argb: Long, opacity: Float): BorderShadowItem {
    val shStops = if (shadowStops.size >= 2) {
        shadowStops.mapIndexed { idx, st -> if (idx == 0) st.copy(colorArgb = argb) else st }
    } else {
        listOf(GradientStop(0f, argb), GradientStop(1f, shadowEndColorArgb))
    }
    val inStops = if (innerStops.size >= 2) {
        innerStops.mapIndexed { idx, st -> if (idx == 0) st.copy(colorArgb = argb) else st }
    } else {
        listOf(GradientStop(0f, argb), GradientStop(1f, innerEndColorArgb))
    }
    return copy(
        shadowColorArgb = argb,
        innerColorArgb = argb,
        shadowOpacity = opacity,
        innerOpacity = opacity,
        shadowStops = shStops,
        innerStops = inStops
    )
}

private fun BorderShadowItem.withShadowEndColor(argb: Long): BorderShadowItem {
    val shStops = if (shadowStops.size >= 2) {
        shadowStops.mapIndexed { idx, st -> if (idx == shadowStops.lastIndex) st.copy(colorArgb = argb) else st }
    } else {
        listOf(GradientStop(0f, shadowColorArgb), GradientStop(1f, argb))
    }
    val inStops = if (innerStops.size >= 2) {
        innerStops.mapIndexed { idx, st -> if (idx == innerStops.lastIndex) st.copy(colorArgb = argb) else st }
    } else {
        listOf(GradientStop(0f, innerColorArgb), GradientStop(1f, argb))
    }
    return copy(
        shadowEndColorArgb = argb,
        innerEndColorArgb = argb,
        shadowStops = shStops,
        innerStops = inStops
    )
}
