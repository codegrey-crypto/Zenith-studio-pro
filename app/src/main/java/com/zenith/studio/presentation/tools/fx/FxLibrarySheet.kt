package com.zenith.studio.presentation.tools.fx

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.effects.packs.EffectControlSpec
import com.zenith.studio.effects.packs.SharedEffectRenderEngine
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val QUICK_SWATCH_COLORS = listOf(
    0xFF000000L, 0xFFFFFFFFL, 0xFF10B981L, 0xFF00E5FFL,
    0xFF3B82F6L, 0xFF6366F1L, 0xFF8B5CF6L, 0xFFD946EFL,
    0xFFF43F5EL, 0xFFEF4444L, 0xFFF97316L, 0xFFF59E0BL,
    0xFFEAB308L, 0xFF84CC16L, 0xFF14B8A6L, 0xFF64748BL
)

@Composable
fun FxLibrarySheet(
    activeLayer: LayerModel?,
    onIntent: (WorkspaceIntent) -> Unit,
    styleClipboardState: com.zenith.studio.presentation.workspace.StyleClipboardState = com.zenith.studio.presentation.workspace.StyleClipboardState.Empty,
    modifier: Modifier = Modifier
) {
    val activeFxList = activeLayer?.fxStack ?: emptyList()
    var showEffectsOverflow by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState())
            .testTag("sheet_active_effects"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header: Back-to-Hub + "Effects" + Presets + "+ Add Effect" + Overflow (...) + Close X
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onIntent(WorkspaceIntent.BackToInspectorHub) }
                        .testTag("btn_fx_back_to_hub"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Layer Hub",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Effects",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${activeFxList.size} effects applied",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSurface)
                        .border(1.dp, ZenithEmerald.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .clickable { onIntent(WorkspaceIntent.SetEffectPresetModalOpen(true)) }
                        .padding(horizontal = 8.dp)
                        .testTag("btn_fx_presets"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "Presets",
                        tint = ZenithEmerald,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Presets",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ZenithEmerald)
                        .clickable { onIntent(WorkspaceIntent.SetFxBrowserModalOpen(true)) }
                        .padding(horizontal = 10.dp)
                        .testTag("btn_open_fx_catalog"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Effect",
                        tint = ObsidianBackground,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Add",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianBackground,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                // Selective Copy Effects & Paste Effects overflow menu (...)
                Box {
                    IconButton(
                        onClick = { showEffectsOverflow = true },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("btn_fx_overflow_menu")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Effects Menu",
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showEffectsOverflow,
                        onDismissRequest = { showEffectsOverflow = false },
                        modifier = Modifier.background(ElevatedSlate)
                    ) {
                        val canCopy = activeLayer != null && activeFxList.isNotEmpty()
                        val canPaste = activeLayer != null && styleClipboardState.hasEffectsClipboard()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (canCopy) "Copy Effects..." else "Copy Effects (None)",
                                    color = if (canCopy) ElectricCyan else TextMuted,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    tint = if (canCopy) ElectricCyan else TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            enabled = canCopy,
                            modifier = Modifier.testTag("menu_fx_copy_effects"),
                            onClick = {
                                showEffectsOverflow = false
                                onIntent(WorkspaceIntent.SetCopyEffectsModalOpen(true))
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (canPaste) "Paste Effects" else "Paste Effects (Empty)",
                                    color = if (canPaste) ZenithEmerald else TextMuted,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.ContentPaste,
                                    contentDescription = null,
                                    tint = if (canPaste) ZenithEmerald else TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            enabled = canPaste,
                            modifier = Modifier.testTag("menu_fx_paste_effects"),
                            onClick = {
                                showEffectsOverflow = false
                                if (activeLayer != null) {
                                    onIntent(WorkspaceIntent.PasteCopiedEffects(activeLayer.id))
                                }
                            }
                        )
                    }
                }

                IconButton(
                    onClick = { onIntent(WorkspaceIntent.CollapseInspector) },
                    modifier = Modifier.size(32.dp).testTag("btn_close_fx_sheet")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (activeFxList.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoFixHigh,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "No FX Added",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Tap '+ Add Effect' above to browse 140+ filters & custom shaders",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            activeFxList.forEachIndexed { idx, fx ->
                ActiveFxStackCard(
                    index = idx,
                    activeLayerId = activeLayer?.id,
                    fx = fx,
                    onIntent = onIntent
                )
            }
        }
    }
}

@Composable
private fun ActiveFxStackCard(
    index: Int,
    activeLayerId: String?,
    fx: FxEffectInstance,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val customManifest = remember(fx.typeId) {
        com.zenith.studio.customfx.CustomEffectRegistry.getManifest(fx.typeId)
    }
    val definition = remember(fx.typeId) {
        SharedEffectRenderEngine.getEffectDefinition(fx.typeId)
    }
    val controls = definition.controls

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("active_fx_card_${fx.typeId}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Card Header: Checkbox + Chevron ("▼" / "▶") + "#0 Title" + Reset + Duplicate + Delete
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onIntent(WorkspaceIntent.ToggleFxCardExpanded(fx.id)) }
                .padding(vertical = 2.dp)
                .testTag("header_fx_card_${fx.typeId}"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Checkbox(
                    checked = fx.enabled,
                    onCheckedChange = {
                        onIntent(
                            WorkspaceIntent.UpdateFxInstance(
                                effectId = fx.id,
                                enabled = it,
                                intensity = fx.intensity
                            )
                        )
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = ZenithEmerald,
                        checkmarkColor = ObsidianBackground,
                        uncheckedColor = TextMuted
                    ),
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (fx.isExpanded) "▼" else "▶",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZenithEmerald,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "#$index ${fx.title}",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onIntent(WorkspaceIntent.ResetFxParameters(fx.id)) },
                    modifier = Modifier.size(28.dp).testTag("btn_reset_fx_${fx.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset Parameters",
                        tint = ElectricCyan,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = { onIntent(WorkspaceIntent.DuplicateFxInstance(fx.id)) },
                    modifier = Modifier.size(28.dp).testTag("btn_dup_fx_${fx.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Duplicate Effect",
                        tint = TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = { onIntent(WorkspaceIntent.RemoveFxInstance(fx.id)) },
                    modifier = Modifier.size(28.dp).testTag("btn_del_fx_${fx.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Remove Effect",
                        tint = CoralDanger,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (fx.isExpanded) {
            val transientFx = com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState.current
            // Master Mix / Opacity Slider — transient during scrub, committed once on pointer release
            val pendingMixRef = remember(fx.id) { floatArrayOf((fx.intensity * 100f).coerceIn(0f, 100f)) }
            FxParamFloatSliderControl(
                label = "Effect Mix",
                value = (fx.intensity * 100f).coerceIn(0f, 100f),
                min = 0f,
                max = 100f,
                step = 1f,
                unitSuffix = "%",
                onValueChange = { pct ->
                    val clampedPct = pct.coerceIn(0f, 100f)
                    pendingMixRef[0] = clampedPct
                    val targetLayerId = activeLayerId ?: transientFx?.activeTransientLayerId()
                    if (transientFx != null && targetLayerId != null) {
                        transientFx.updateInspectorFxIntensity(
                            layerId = targetLayerId,
                            effectId = fx.id,
                            intensity = clampedPct / 100f
                        )
                    }
                },
                onValueChangeFinished = {
                    transientFx?.clear()
                    onIntent(WorkspaceIntent.RecordUndoSnapshot)
                    onIntent(
                        WorkspaceIntent.UpdateFxInstance(
                            effectId = fx.id,
                            enabled = fx.enabled,
                            intensity = (pendingMixRef[0] / 100f).coerceIn(0f, 1f)
                        )
                    )
                }
            )

            // Universal Effect Blending Mode Selector
            val effectBlendModes = remember {
                listOf(
                    com.zenith.studio.data.models.LayerBlendMode.NORMAL,
                    com.zenith.studio.data.models.LayerBlendMode.MULTIPLY,
                    com.zenith.studio.data.models.LayerBlendMode.SCREEN,
                    com.zenith.studio.data.models.LayerBlendMode.ADD,
                    com.zenith.studio.data.models.LayerBlendMode.OVERLAY,
                    com.zenith.studio.data.models.LayerBlendMode.SOFT_LIGHT,
                    com.zenith.studio.data.models.LayerBlendMode.HARD_LIGHT,
                    com.zenith.studio.data.models.LayerBlendMode.COLOR_DODGE,
                    com.zenith.studio.data.models.LayerBlendMode.COLOR_BURN,
                    com.zenith.studio.data.models.LayerBlendMode.DARKEN,
                    com.zenith.studio.data.models.LayerBlendMode.LIGHTEN,
                    com.zenith.studio.data.models.LayerBlendMode.DIFFERENCE
                )
            }
            val selectedBlendIdx = effectBlendModes.indexOf(fx.blendMode).let { if (it >= 0) it else 0 }
            FxParamDiscreteStepperControl(
                label = "Blending Mode",
                options = effectBlendModes.map { it.label },
                selectedIndex = selectedBlendIdx,
                onSelectOption = { idx ->
                    val chosenMode = effectBlendModes.getOrElse(idx) { com.zenith.studio.data.models.LayerBlendMode.NORMAL }
                    onIntent(
                        WorkspaceIntent.UpdateFxInstance(
                            effectId = fx.id,
                            enabled = fx.enabled,
                            intensity = fx.intensity,
                            blendMode = chosenMode
                        )
                    )
                }
            )

            if (customManifest != null) {
                com.zenith.studio.customfx.CustomEffectInspectorControls(
                    manifest = customManifest,
                    fx = fx,
                    onIntent = onIntent
                )
            } else {
                if (fx.typeId == "blur_path") {
                    PathBlurCurveStudioControls(
                        fx = fx,
                        onIntent = onIntent
                    )
                }
                // Render Domain-Specific Polymorphic Control Schema
                controls.forEach { control ->
                    // When Path Blur has > 3 points, hide the legacy 3-point sliders in favor of the Point Selector X/Y sliders above
                    if (fx.typeId == "blur_path" &&
                        fx.getIntParam("point_count", 3) > 3 &&
                        control is EffectControlSpec.FloatSlider &&
                        control.key in setOf("start_x", "start_y", "ctrl_x", "ctrl_y", "end_x", "end_y")
                    ) {
                        return@forEach
                    }
                    when (control) {
                        is EffectControlSpec.FloatSlider -> {
                            val curVal = fx.getParam(control.key, control.defaultValue)
                                .coerceIn(control.min, control.max)
                            val pendingValRef = remember(fx.id, control.key) { floatArrayOf(curVal) }
                            FxParamFloatSliderControl(
                                label = control.label,
                                value = curVal,
                                min = control.min,
                                max = control.max,
                                step = control.step,
                                unitSuffix = control.unitSuffix,
                                onValueChange = { nextVal ->
                                    val clamped = nextVal.coerceIn(control.min, control.max)
                                    pendingValRef[0] = clamped
                                    val targetId = activeLayerId ?: transientFx?.activeTransientLayerId()
                                    if (transientFx != null && targetId != null) {
                                        transientFx.updateInspectorFxParam(
                                            layerId = targetId,
                                            effectId = fx.id,
                                            key = control.key,
                                            value = clamped
                                        )
                                    }
                                },
                                onValueChangeFinished = {
                                    val clamped = pendingValRef[0].coerceIn(control.min, control.max)
                                    transientFx?.clear()
                                    onIntent(WorkspaceIntent.RecordUndoSnapshot)
                                    onIntent(
                                        WorkspaceIntent.UpdateFxParameter(
                                            effectId = fx.id,
                                            key = control.key,
                                            value = clamped
                                        )
                                    )
                                    if (fx.typeId == "blur_path") {
                                        val ptCount = fx.getIntParam("point_count", 3).coerceIn(2, 16)
                                        when (control.key) {
                                            "start_x" -> onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_0_x", clamped))
                                            "start_y" -> onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_0_y", clamped))
                                            "ctrl_x" -> if (ptCount >= 3) onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_1_x", clamped))
                                            "ctrl_y" -> if (ptCount >= 3) onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_1_y", clamped))
                                            "end_x" -> onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${ptCount - 1}_x", clamped))
                                            "end_y" -> onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${ptCount - 1}_y", clamped))
                                        }
                                    }
                                }
                            )
                        }

                        is EffectControlSpec.DiscreteStepper -> {
                            val curIdx = fx.getIntParam(control.key, control.defaultIndex)
                                .coerceIn(0, (control.options.size - 1).coerceAtLeast(0))
                            FxParamDiscreteStepperControl(
                                label = control.label,
                                options = control.options,
                                selectedIndex = curIdx,
                                onSelectOption = { idx ->
                                    onIntent(
                                        WorkspaceIntent.UpdateFxParameter(
                                            effectId = fx.id,
                                            key = control.key,
                                            value = idx.toFloat()
                                        )
                                    )
                                }
                            )
                        }

                        is EffectControlSpec.ColorWheelAndPalette -> {
                            val currentArgb = fx.getColorArgb(
                                keyR = control.keyR,
                                keyG = control.keyG,
                                keyB = control.keyB,
                                defaultArgb = control.defaultColorArgb
                            )
                            val currentOpacityPct = fx.getColorOpacityPercent(
                                keyOpacity = control.keyOpacity,
                                defaultOpacityPct = control.defaultOpacity
                            )
                            FxParamColorWheelAndPaletteControl(
                                label = control.label,
                                colorArgb = currentArgb,
                                opacityPct = currentOpacityPct,
                                persistedHue = fx.params["color_h"],
                                persistedSat = fx.params["color_s"],
                                persistedVal = fx.params["color_v"],
                                onEyedropperClick = { onIntent(WorkspaceIntent.ToggleEyedropperMode) },
                                onColorAndOpacityChanged = { newArgb, newOpacityPct, interacting ->
                                    val clampedOp = newOpacityPct.coerceIn(0f, 100f)
                                    val targetId = activeLayerId ?: transientFx?.activeTransientLayerId()
                                    if (interacting && transientFx != null && targetId != null) {
                                        transientFx.updateInspectorFxColor(
                                            layerId = targetId,
                                            effectId = fx.id,
                                            keyR = control.keyR,
                                            keyG = control.keyG,
                                            keyB = control.keyB,
                                            keyOpacity = control.keyOpacity,
                                            colorArgb = newArgb,
                                            opacityPct = clampedOp
                                        )
                                    } else {
                                        transientFx?.clear()
                                        onIntent(
                                            WorkspaceIntent.UpdateFxColorParameter(
                                                effectId = fx.id,
                                                keyR = control.keyR,
                                                keyG = control.keyG,
                                                keyB = control.keyB,
                                                keyOpacity = control.keyOpacity,
                                                colorArgb = newArgb,
                                                opacity = clampedOp
                                            )
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FxParamFloatSliderControl(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    step: Float,
    unitSuffix: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
        label = label,
        value = value.coerceIn(min, max),
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = min..max.coerceAtLeast(min + 0.001f),
        step = step,
        unitSuffix = unitSuffix,
        accentColor = ZenithEmerald,
        valueFormatter = { v ->
            val numStr = if (step >= 1f) {
                v.roundToInt().toString()
            } else if (step >= 0.1f) {
                String.format(Locale.US, "%.1f", v)
            } else {
                String.format(Locale.US, "%.2f", v)
            }
            if (unitSuffix.isNotEmpty()) "$numStr$unitSuffix" else numStr
        },
        testTag = "slider_fx_${label.lowercase(Locale.US).replace(" ", "_")}",
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun FxParamDiscreteStepperControl(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelectOption: (Int) -> Unit
) {
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Text(
                text = options.getOrElse(selectedIndex) { "" },
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
                fontWeight = FontWeight.Bold
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEachIndexed { idx, optionLabel ->
                val isSelected = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isSelected) ZenithEmerald else ObsidianBackground)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) ZenithEmerald else HairlineBorder,
                            shape = RoundedCornerShape(btnRadius)
                        )
                        .clickable { onSelectOption(idx) }
                        .padding(horizontal = 10.dp)
                        .testTag("stepper_${label.lowercase(Locale.US).replace(" ", "_")}_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = optionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) ObsidianBackground else TextSecondary,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun FxParamColorWheelAndPaletteControl(
    label: String,
    colorArgb: Long,
    opacityPct: Float,
    persistedHue: Float? = null,
    persistedSat: Float? = null,
    persistedVal: Float? = null,
    onEyedropperClick: (() -> Unit)? = null,
    onColorAndOpacityChanged: (colorArgb: Long, opacityPct: Float, interacting: Boolean) -> Unit
) {
    val latestCallback by androidx.compose.runtime.rememberUpdatedState(onColorAndOpacityChanged)
    val latestColorArgb by androidx.compose.runtime.rememberUpdatedState(colorArgb)
    val latestOpacityPct by androidx.compose.runtime.rememberUpdatedState(opacityPct)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        com.zenith.studio.presentation.tools.color.CompactColorParameterRow(
            label = label,
            colorArgb = colorArgb,
            opacity = (opacityPct / 100f).coerceIn(0f, 1f),
            showOpacityInPopover = true,
            onEyedropperClick = onEyedropperClick,
            onColorChanged = { newArgb, newOpacity ->
                latestCallback(newArgb, (newOpacity * 100f).coerceIn(0f, 100f), false)
            },
            testTagPrefix = "fx_color_${label.lowercase(Locale.US).replace(" ", "_")}"
        )

        FxParamFloatSliderControl(
            label = "$label Opacity",
            value = opacityPct.coerceIn(0f, 100f),
            min = 0f,
            max = 100f,
            step = 1f,
            unitSuffix = "%",
            onValueChange = { pct ->
                latestCallback(latestColorArgb, pct.coerceIn(0f, 100f), true)
            },
            onValueChangeFinished = {
                latestCallback(latestColorArgb, latestOpacityPct, false)
            }
        )
    }
}

@Composable
private fun PathBlurCurveStudioControls(
    fx: FxEffectInstance,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val ptsNorm = com.zenith.studio.effects.packs.BlurAndLightEffectsPack.extractPathBlurPointsNorm(fx)
    val ptCount = ptsNorm.size.coerceIn(2, 16)
    val selectedPtIdx = fx.getIntParam("selected_pt", 0).coerceIn(0, ptCount - 1)
    val isDrawMode = fx.getIntParam("draw_mode", 0) == 1
    val curvatureBias = (fx.getParam("curvature", 0f) / 100f).coerceIn(-1f, 1f)

    fun writePointsList(newPts: List<Pair<Float, Float>>, newSelectedIdx: Int) {
        val safePts = newPts.take(16)
        val safeSel = newSelectedIdx.coerceIn(0, (safePts.size - 1).coerceAtLeast(0))
        onIntent(WorkspaceIntent.RecordUndoSnapshot)
        onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "point_count", safePts.size.toFloat()))
        onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "selected_pt", safeSel.toFloat()))
        safePts.forEachIndexed { idx, (nx, ny) ->
            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${idx}_x", nx * 100f))
            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${idx}_y", ny * 100f))
        }
        if (safePts.isNotEmpty()) {
            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "start_x", safePts.first().first * 100f))
            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "start_y", safePts.first().second * 100f))
            val mid = safePts[safePts.size / 2]
            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "ctrl_x", mid.first * 100f))
            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "ctrl_y", mid.second * 100f))
            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "end_x", safePts.last().first * 100f))
            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "end_y", safePts.last().second * 100f))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(ObsidianBackground)
            .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
            .padding(10.dp)
            .testTag("path_blur_curve_studio"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PATH BLUR CURVE & CANVAS TOOL",
                style = MaterialTheme.typography.labelSmall,
                color = ZenithEmerald,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "$ptCount Curve Points • Unrestricted Outside Shape",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }

        // Mode Toggle: Move / Edit Points vs Draw Path on Canvas
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val modes = listOf(
                0 to "Move / Bend Points",
                1 to "Draw Path on Canvas"
            )
            modes.forEach { (modeVal, modeLabel) ->
                val active = (if (isDrawMode) 1 else 0) == modeVal
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (active) ZenithEmerald else CardSurface)
                        .border(1.dp, if (active) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "draw_mode", modeVal.toFloat()))
                        }
                        .padding(horizontal = 8.dp)
                        .testTag("btn_path_blur_mode_$modeVal"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = modeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        Text(
            text = if (isDrawMode) {
                "Swipe anywhere on the canvas (inside or outside the shape) to freehand-draw a curved Path Blur trajectory."
            } else {
                "Drag any handle inside or outside the shape, or tap '+' on the curve / '+ Add Point' below to add more curve points."
            },
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )

        // Curve Point Action Row: + Add Point, - Remove Point, Reset Curve
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val canAdd = ptCount < 16
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(if (canAdd) ElectricCyan.copy(alpha = 0.16f) else CardSurface)
                    .border(1.dp, if (canAdd) ElectricCyan else HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable(enabled = canAdd) {
                        val insertAfter = if (selectedPtIdx < ptCount - 1) selectedPtIdx else (ptCount - 2).coerceAtLeast(0)
                        val segCount = (ptCount - 1).coerceAtLeast(1)
                        val uMid = (insertAfter + 0.5f) / segCount.toFloat()
                        val newPt = com.zenith.studio.effects.packs.BlurAndLightEffectsPack.evaluatePathBlurSpline(
                            points = ptsNorm,
                            u = uMid,
                            curvatureBias = curvatureBias
                        )
                        val nextList = ptsNorm.toMutableList().apply {
                            add(insertAfter + 1, newPt)
                        }
                        writePointsList(nextList, insertAfter + 1)
                    }
                    .testTag("btn_path_blur_add_point"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+ Add Point ($ptCount/16)",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (canAdd) ElectricCyan else TextMuted,
                    fontWeight = FontWeight.Bold
                )
            }

            val canRemove = ptCount > 2
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(if (canRemove) CoralDanger.copy(alpha = 0.14f) else CardSurface)
                    .border(1.dp, if (canRemove) CoralDanger else HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable(enabled = canRemove) {
                        val remIdx = selectedPtIdx.coerceIn(0, ptCount - 1)
                        val nextList = ptsNorm.toMutableList().apply {
                            removeAt(remIdx)
                        }
                        writePointsList(nextList, (remIdx - 1).coerceAtLeast(0))
                    }
                    .testTag("btn_path_blur_remove_point"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "- Remove Point",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (canRemove) CoralDanger else TextMuted,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable {
                        val defaultPts = listOf(0.18f to 0.55f, 0.50f to 0.20f, 0.82f to 0.55f)
                        writePointsList(defaultPts, 1)
                    }
                    .padding(horizontal = 10.dp)
                    .testTag("btn_path_blur_reset_curve"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Point Selector Chips (P1 Start .. PN End)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ptsNorm.forEachIndexed { idx, _ ->
                val isSel = idx == selectedPtIdx
                val chipLabel = when (idx) {
                    0 -> "P1 (Start)"
                    ptsNorm.lastIndex -> "P${idx + 1} (End)"
                    else -> "P${idx + 1}"
                }
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isSel) ZenithEmerald else CardSurface)
                        .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "selected_pt", idx.toFloat()))
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("chip_path_blur_pt_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = chipLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium
                    )
                }
            }
        }

        // Selected Point X / Y Sliders (-400% .. +500% so handles can move far outside the shape!)
        val selPt = ptsNorm.getOrElse(selectedPtIdx) { 0.5f to 0.5f }
        FxParamFloatSliderControl(
            label = "Selected Point P${selectedPtIdx + 1} X (Outside/Inside)",
            value = (selPt.first * 100f).coerceIn(-400f, 500f),
            min = -400f,
            max = 500f,
            step = 1f,
            unitSuffix = "%",
            onValueChange = { nextX ->
                onIntent(WorkspaceIntent.SetInteracting(true))
                val updated = ptsNorm.toMutableList()
                updated[selectedPtIdx] = (nextX / 100f) to selPt.second
                onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "point_count", updated.size.toFloat()))
                onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${selectedPtIdx}_x", nextX))
                onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${selectedPtIdx}_y", selPt.second * 100f))
                if (selectedPtIdx == 0) onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "start_x", nextX))
                if (selectedPtIdx == updated.lastIndex) onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "end_x", nextX))
                if (selectedPtIdx == 1 && updated.size == 3) onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "ctrl_x", nextX))
            },
            onValueChangeFinished = {
                onIntent(WorkspaceIntent.SetInteracting(false))
            }
        )
        FxParamFloatSliderControl(
            label = "Selected Point P${selectedPtIdx + 1} Y (Outside/Inside)",
            value = (selPt.second * 100f).coerceIn(-400f, 500f),
            min = -400f,
            max = 500f,
            step = 1f,
            unitSuffix = "%",
            onValueChange = { nextY ->
                onIntent(WorkspaceIntent.SetInteracting(true))
                val updated = ptsNorm.toMutableList()
                updated[selectedPtIdx] = selPt.first to (nextY / 100f)
                onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "point_count", updated.size.toFloat()))
                onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${selectedPtIdx}_x", selPt.first * 100f))
                onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "pt_${selectedPtIdx}_y", nextY))
                if (selectedPtIdx == 0) onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "start_y", nextY))
                if (selectedPtIdx == updated.lastIndex) onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "end_y", nextY))
                if (selectedPtIdx == 1 && updated.size == 3) onIntent(WorkspaceIntent.UpdateFxParameter(fx.id, "ctrl_y", nextY))
            },
            onValueChangeFinished = {
                onIntent(WorkspaceIntent.SetInteracting(false))
            }
        )
    }
}


