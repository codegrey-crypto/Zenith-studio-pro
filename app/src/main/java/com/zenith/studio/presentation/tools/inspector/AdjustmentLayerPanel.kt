package com.zenith.studio.presentation.tools.inspector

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.effects.photoshop.AdjustmentKind
import com.zenith.studio.effects.photoshop.AdjustmentLayerParams
import com.zenith.studio.presentation.workspace.WorkspaceIntent

private data class GradientMapPreset(
    val label: String,
    val low: Long,
    val mid: Long,
    val high: Long
)

private val GRADIENT_MAP_PRESETS = listOf(
    GradientMapPreset("Cyber Dusk", 0xFF141E30L, 0xFF9333EAL, 0xFFFDE047L),
    GradientMapPreset("Duotone Cyan", 0xFF090D16L, 0xFF0891B2L, 0xFFE0F2FEL),
    GradientMapPreset("Infrared Heat", 0xFF1E1B4BL, 0xFFEF4444L, 0xFFFEF08AL),
    GradientMapPreset("Noir Silver", 0xFF09090BL, 0xFF71717AL, 0xFFF4F4F5L),
    GradientMapPreset("Emerald Gold", 0xFF064E3BL, 0xFF10B981L, 0xFFFDE68AL)
)

/**
 * Compact Non-Destructive Adjustment Layer Inspector (`Levels`, `RGB Curves`, `Hue/Sat`,
 * `Color Balance`, `Gradient Map`) using moving-ruler scrubbers and zero-overhead LUT passes.
 */
@Composable
fun AdjustmentLayerPanel(
    activeLayer: LayerModel,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val transientGesture = com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState.current
    val params = activeLayer.adjustmentParams
    val accent = StudioThemeManager.currentPalette.primaryAccent
    val onAccent = if ((accent.red * 0.299f + accent.green * 0.587f + accent.blue * 0.114f) > 0.55f) {
        Color(0xFF090D12)
    } else Color.White
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    val subTabs = remember {
        AdjustmentKind.entries.map { kind ->
            VerticalSubTabItem(
                id = kind.name,
                label = kind.label.substringBefore(' '),
                icon = Icons.Default.Tune,
                testTag = "adj_tab_${kind.name.lowercase()}"
            )
        }
    }

    InspectorSubTabScaffold(
        title = "Adjustment Layer",
        subtitle = params.kind.label,
        subTabs = subTabs,
        activeSubTabId = params.kind.name,
        onSelectSubTab = { kindName ->
            val nextKind = AdjustmentKind.fromWireName(kindName)
            onIntent(WorkspaceIntent.UpdateAdjustmentParams(params.copy(kind = nextKind), recordUndo = true))
        },
        onBackToHub = { onIntent(WorkspaceIntent.BackToInspectorHub) },
        onClose = { onIntent(WorkspaceIntent.CollapseInspector) },
        headerActions = {
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable {
                        transientGesture?.clear()
                        onIntent(
                            WorkspaceIntent.UpdateAdjustmentParams(
                                AdjustmentLayerParams(kind = params.kind),
                                recordUndo = true
                            )
                        )
                    }
                    .padding(horizontal = 8.dp)
                    .testTag("btn_reset_adjustment_layer"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.RestartAlt, contentDescription = "Reset Adjustment", tint = TextPrimary)
            }
        },
        modifier = modifier.testTag("adjustment_layer_panel")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fun liveAdj(next: AdjustmentLayerParams) {
                transientGesture?.updateInspectorAdjustmentParams(activeLayer.id, next)
            }
            fun commitAdj(next: AdjustmentLayerParams) {
                transientGesture?.clear()
                onIntent(WorkspaceIntent.UpdateAdjustmentParams(next, recordUndo = true))
            }

            when (params.kind) {
                AdjustmentKind.LEVELS -> {
                    HorizontalRulerScrubber(
                        label = "Black Point",
                        value = params.blackPoint * 100f,
                        valueRange = 0f..80f,
                        sensitivityPerPx = 0.28f,
                        unitSuffix = "%",
                        defaultValue = 0f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(blackPoint = (v / 100f).coerceIn(0f, 0.8f))) },
                        onCommit = { v -> commitAdj(params.copy(blackPoint = (v / 100f).coerceIn(0f, 0.8f))) },
                        testTag = "adj_levels_black_scrubber"
                    )
                    HorizontalRulerScrubber(
                        label = "Midtone Gamma",
                        value = params.gamma,
                        valueRange = 0.25f..3.0f,
                        sensitivityPerPx = 0.01f,
                        unitSuffix = "",
                        decimals = 2,
                        defaultValue = 1f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(gamma = v.coerceIn(0.25f, 3.0f))) },
                        onCommit = { v -> commitAdj(params.copy(gamma = v.coerceIn(0.25f, 3.0f))) },
                        testTag = "adj_levels_gamma_scrubber"
                    )
                    HorizontalRulerScrubber(
                        label = "White Point",
                        value = params.whitePoint * 100f,
                        valueRange = 20f..100f,
                        sensitivityPerPx = 0.28f,
                        unitSuffix = "%",
                        defaultValue = 100f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(whitePoint = (v / 100f).coerceIn(0.2f, 1.0f))) },
                        onCommit = { v -> commitAdj(params.copy(whitePoint = (v / 100f).coerceIn(0.2f, 1.0f))) },
                        testTag = "adj_levels_white_scrubber"
                    )
                }

                AdjustmentKind.RGB_CURVES -> {
                    HorizontalRulerScrubber(
                        label = "Shadows",
                        value = params.curveShadows * 100f,
                        valueRange = 0f..60f,
                        sensitivityPerPx = 0.22f,
                        unitSuffix = "%",
                        defaultValue = 25f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(curveShadows = (v / 100f).coerceIn(0f, 0.6f))) },
                        onCommit = { v -> commitAdj(params.copy(curveShadows = (v / 100f).coerceIn(0f, 0.6f))) },
                        testTag = "adj_curves_shadows"
                    )
                    HorizontalRulerScrubber(
                        label = "Midtones",
                        value = params.curveMidtones * 100f,
                        valueRange = 10f..90f,
                        sensitivityPerPx = 0.25f,
                        unitSuffix = "%",
                        defaultValue = 50f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(curveMidtones = (v / 100f).coerceIn(0.1f, 0.9f))) },
                        onCommit = { v -> commitAdj(params.copy(curveMidtones = (v / 100f).coerceIn(0.1f, 0.9f))) },
                        testTag = "adj_curves_midtones"
                    )
                    HorizontalRulerScrubber(
                        label = "Highlights",
                        value = params.curveHighlights * 100f,
                        valueRange = 40f..100f,
                        sensitivityPerPx = 0.22f,
                        unitSuffix = "%",
                        defaultValue = 75f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(curveHighlights = (v / 100f).coerceIn(0.4f, 1.0f))) },
                        onCommit = { v -> commitAdj(params.copy(curveHighlights = (v / 100f).coerceIn(0.4f, 1.0f))) },
                        testTag = "adj_curves_highlights"
                    )
                }

                AdjustmentKind.HUE_SATURATION -> {
                    HorizontalRulerScrubber(
                        label = "Hue Shift",
                        value = params.hueShiftDeg,
                        valueRange = -180f..180f,
                        sensitivityPerPx = 0.7f,
                        unitSuffix = "°",
                        defaultValue = 0f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(hueShiftDeg = v.coerceIn(-180f, 180f))) },
                        onCommit = { v -> commitAdj(params.copy(hueShiftDeg = v.coerceIn(-180f, 180f))) },
                        testTag = "adj_hsl_hue"
                    )
                    HorizontalRulerScrubber(
                        label = "Saturation",
                        value = params.saturationDelta * 100f,
                        valueRange = -100f..100f,
                        sensitivityPerPx = 0.5f,
                        unitSuffix = "%",
                        defaultValue = 0f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(saturationDelta = (v / 100f).coerceIn(-1f, 1f))) },
                        onCommit = { v -> commitAdj(params.copy(saturationDelta = (v / 100f).coerceIn(-1f, 1f))) },
                        testTag = "adj_hsl_sat"
                    )
                    HorizontalRulerScrubber(
                        label = "Lightness",
                        value = params.lightnessDelta * 100f,
                        valueRange = -50f..50f,
                        sensitivityPerPx = 0.35f,
                        unitSuffix = "%",
                        defaultValue = 0f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(lightnessDelta = (v / 100f).coerceIn(-0.5f, 0.5f))) },
                        onCommit = { v -> commitAdj(params.copy(lightnessDelta = (v / 100f).coerceIn(-0.5f, 0.5f))) },
                        testTag = "adj_hsl_light"
                    )
                }

                AdjustmentKind.COLOR_BALANCE -> {
                    HorizontalRulerScrubber(
                        label = "Cyan ↔ Red",
                        value = params.balanceCyanRed * 100f,
                        valueRange = -100f..100f,
                        sensitivityPerPx = 0.5f,
                        unitSuffix = "%",
                        defaultValue = 0f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(balanceCyanRed = (v / 100f).coerceIn(-1f, 1f))) },
                        onCommit = { v -> commitAdj(params.copy(balanceCyanRed = (v / 100f).coerceIn(-1f, 1f))) },
                        testTag = "adj_bal_cr"
                    )
                    HorizontalRulerScrubber(
                        label = "Magenta ↔ Green",
                        value = params.balanceMagentaGreen * 100f,
                        valueRange = -100f..100f,
                        sensitivityPerPx = 0.5f,
                        unitSuffix = "%",
                        defaultValue = 0f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(balanceMagentaGreen = (v / 100f).coerceIn(-1f, 1f))) },
                        onCommit = { v -> commitAdj(params.copy(balanceMagentaGreen = (v / 100f).coerceIn(-1f, 1f))) },
                        testTag = "adj_bal_mg"
                    )
                    HorizontalRulerScrubber(
                        label = "Yellow ↔ Blue",
                        value = params.balanceYellowBlue * 100f,
                        valueRange = -100f..100f,
                        sensitivityPerPx = 0.5f,
                        unitSuffix = "%",
                        defaultValue = 0f,
                        accentColor = accent,
                        onLiveChange = { v -> liveAdj(params.copy(balanceYellowBlue = (v / 100f).coerceIn(-1f, 1f))) },
                        onCommit = { v -> commitAdj(params.copy(balanceYellowBlue = (v / 100f).coerceIn(-1f, 1f))) },
                        testTag = "adj_bal_yb"
                    )
                }

                AdjustmentKind.GRADIENT_MAP -> {
                    Text(
                        text = "GRADIENT MAP PRESETS (OKLAB TONE MAP)",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextSecondary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GRADIENT_MAP_PRESETS.forEach { preset ->
                            val isSel = params.gradientMapLowArgb == preset.low &&
                                params.gradientMapMidArgb == preset.mid &&
                                params.gradientMapHighArgb == preset.high
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) accent.copy(alpha = 0.16f) else CardSurface)
                                    .border(
                                        width = if (isSel) 1.5.dp else 1.dp,
                                        color = if (isSel) accent else HairlineBorder,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        onIntent(
                                            WorkspaceIntent.UpdateAdjustmentParams(
                                                params.copy(
                                                    kind = AdjustmentKind.GRADIENT_MAP,
                                                    gradientMapLowArgb = preset.low,
                                                    gradientMapMidArgb = preset.mid,
                                                    gradientMapHighArgb = preset.high
                                                ),
                                                recordUndo = true
                                            )
                                        )
                                    }
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .height(22.dp)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    Color(preset.low.toInt()),
                                                    Color(preset.mid.toInt()),
                                                    Color(preset.high.toInt())
                                                )
                                            )
                                        )
                                )
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    color = if (isSel) accent else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Adjustment Strength (Layer Opacity) — transient during drag, single commit on release
            HorizontalRulerScrubber(
                label = "Strength / Opacity",
                value = activeLayer.opacity * 100f,
                valueRange = 0f..100f,
                sensitivityPerPx = 0.35f,
                unitSuffix = "%",
                defaultValue = 100f,
                accentColor = accent,
                onLiveChange = { pct ->
                    transientGesture?.updateInspectorOpacity(activeLayer.id, opacity = (pct / 100f).coerceIn(0f, 1f))
                },
                onCommit = { pct ->
                    transientGesture?.clear()
                    onIntent(WorkspaceIntent.RecordUndoSnapshot)
                    onIntent(WorkspaceIntent.UpdateActiveLayerOpacity((pct / 100f).coerceIn(0f, 1f)))
                },
                testTag = "adj_opacity_scrubber"
            )
        }
    }
}
