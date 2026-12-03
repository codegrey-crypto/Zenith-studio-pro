package com.zenith.studio.customfx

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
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
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val CUSTOM_FX_SWATCHES = listOf(
    0xFF0B2838L, 0xFFFF9E44L, 0xFF00E5FFL, 0xFF7C4DFFL,
    0xFF10B981L, 0xFFF43F5EL, 0xFFF59E0BL, 0xFF3B82F6L,
    0xFFD946EFL, 0xFFEF4444L, 0xFFEAB308L, 0xFF14B8A6L,
    0xFFFFFFFFL, 0xFF94A3B8L, 0xFF1E293BL, 0xFF000000L
)

private data class CustomParamAccordionSection(
    val title: String?,
    val params: List<CustomParamSpec>
)

/**
 * Dynamically renders 1-Line `PrecisionJogWheel` sliders, HSV Color Wheels, Switches,
 * Horizontal Choice Chips, and Collapsible Accordion `<section>` Groups from any [CustomEffectManifest].
 *
 * All `<section text="..." />` groups start collapsed (`▶`) by default so 70+ parameter
 * Gold Motion XML effects (`GM CRT TV Styles 3D V2`) never instantiate 70 scroll wheels at once.
 */
@Composable
fun CustomEffectInspectorControls(
    manifest: CustomEffectManifest,
    fx: FxEffectInstance,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val sections = remember(manifest.id, manifest.params) {
        val list = mutableListOf<CustomParamAccordionSection>()
        var currentTitle: String? = null
        var currentItems = mutableListOf<CustomParamSpec>()

        for (param in manifest.params) {
            when (param) {
                is CustomParamSpec.Texture -> Unit
                is CustomParamSpec.Section -> {
                    if (currentTitle != null || currentItems.isNotEmpty()) {
                        list.add(CustomParamAccordionSection(currentTitle, currentItems))
                    }
                    currentTitle = param.text.ifBlank { "Parameters" }
                    currentItems = mutableListOf()
                }
                else -> {
                    currentItems.add(param)
                }
            }
        }
        if (currentTitle != null || currentItems.isNotEmpty()) {
            list.add(CustomParamAccordionSection(currentTitle, currentItems))
        }
        list
    }

    // All <section> groups MUST start collapsed (false / "▶") by default
    val expandedSectionMap = remember(manifest.id, fx.id) {
        androidx.compose.runtime.mutableStateMapOf<Int, Boolean>()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("custom_fx_inspector_${manifest.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        sections.forEachIndexed { sectionIndex, section ->
            val sectionTitle = section.title
            if (sectionTitle == null) {
                section.params.forEach { param ->
                    CustomEffectSingleParamControl(
                        param = param,
                        fx = fx,
                        onIntent = onIntent
                    )
                }
            } else {
                val isExpanded = expandedSectionMap[sectionIndex] == true
                CustomEffectSectionHeader(
                    text = sectionTitle,
                    paramCount = section.params.size,
                    isExpanded = isExpanded,
                    onToggle = {
                        expandedSectionMap[sectionIndex] = !isExpanded
                    }
                )
                if (isExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, top = 2.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        section.params.forEach { param ->
                            CustomEffectSingleParamControl(
                                param = param,
                                fx = fx,
                                onIntent = onIntent
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomEffectSingleParamControl(
    param: CustomParamSpec,
    fx: FxEffectInstance,
    onIntent: (WorkspaceIntent) -> Unit
) {
    when (param) {
        is CustomParamSpec.Texture,
        is CustomParamSpec.Section -> Unit

        is CustomParamSpec.Spinner -> {
            val curVal = fx.getParam(param.id, param.default).coerceIn(param.min, param.max)
            PrecisionJogWheel(
                label = param.label,
                value = curVal,
                onValueChange = { nextVal ->
                    onIntent(WorkspaceIntent.SetInteracting(true))
                    onIntent(
                        WorkspaceIntent.UpdateFxParameter(
                            effectId = fx.id,
                            key = param.id,
                            value = nextVal.coerceIn(param.min, param.max)
                        )
                    )
                },
                onValueChangeFinished = {
                    onIntent(WorkspaceIntent.SetInteracting(false))
                },
                valueRange = param.min..param.max.coerceAtLeast(param.min + 0.0001f),
                step = param.step,
                unitSuffix = param.unitSuffix,
                accentColor = ZenithEmerald,
                valueFormatter = { v ->
                    val span = param.max - param.min
                    val numStr = when {
                        param.step >= 1f || span >= 25f -> v.roundToInt().toString()
                        param.step >= 0.1f -> String.format(Locale.US, "%.1f", v)
                        else -> String.format(Locale.US, "%.2f", v)
                    }
                    if (param.unitSuffix.isNotEmpty()) "$numStr${param.unitSuffix}" else numStr
                },
                testTag = "custom_spinner_${param.id}",
                modifier = Modifier.fillMaxWidth()
            )
        }

        is CustomParamSpec.Switch -> {
            val isChecked = (fx.params[param.id] ?: if (param.default) 1f else 0f) >= 0.5f
            CustomEffectSwitchRow(
                id = param.id,
                label = param.label,
                checked = isChecked,
                onCheckedChange = { nextChecked ->
                    onIntent(
                        WorkspaceIntent.UpdateFxParameter(
                            effectId = fx.id,
                            key = param.id,
                            value = if (nextChecked) 1f else 0f
                        )
                    )
                }
            )
        }

        is CustomParamSpec.Selector -> {
            val selectedVal = fx.getIntParam(param.id, param.defaultInt)
            CustomEffectSelectorRow(
                param = param,
                selectedValue = selectedVal,
                onSelectValue = { choiceVal ->
                    onIntent(
                        WorkspaceIntent.UpdateFxParameter(
                            effectId = fx.id,
                            key = param.id,
                            value = choiceVal.toFloat()
                        )
                    )
                }
            )
        }

        is CustomParamSpec.Color -> {
            val currentArgb = fx.getColorArgb(
                keyR = param.keyR(),
                keyG = param.keyG(),
                keyB = param.keyB(),
                defaultArgb = param.defaultColorArgb
            )
            val currentOpacityPct = fx.getColorOpacityPercent(
                keyOpacity = param.keyA(),
                defaultOpacityPct = param.defaultOpacityPct
            )
            CustomEffectColorControl(
                param = param,
                colorArgb = currentArgb,
                opacityPct = currentOpacityPct,
                onEyedropperClick = { onIntent(WorkspaceIntent.ToggleEyedropperMode) },
                onColorChanged = { newArgb, newOpacityPct, interacting ->
                    onIntent(WorkspaceIntent.SetInteracting(interacting))
                    onIntent(
                        WorkspaceIntent.UpdateFxColorParameter(
                            effectId = fx.id,
                            keyR = param.keyR(),
                            keyG = param.keyG(),
                            keyB = param.keyB(),
                            keyOpacity = param.keyA(),
                            colorArgb = newArgb,
                            opacity = newOpacityPct.coerceIn(0f, 100f)
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun CustomEffectSectionHeader(
    text: String,
    paramCount: Int,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(btnRadius))
            .background(ObsidianBackground)
            .border(
                width = 1.dp,
                color = if (isExpanded) ZenithEmerald.copy(alpha = 0.7f) else HairlineBorder,
                shape = RoundedCornerShape(btnRadius)
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("custom_section_${text.lowercase(Locale.US).replace(" ", "_")}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = if (isExpanded) "▼" else "▶",
                style = MaterialTheme.typography.labelMedium,
                color = ZenithEmerald,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = "$paramCount",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun CustomEffectSwitchRow(
    id: String,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(ObsidianBackground)
            .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("custom_switch_$id"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
        com.zenith.studio.presentation.workspace.components.ThemedSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun CustomEffectSelectorRow(
    param: CustomParamSpec.Selector,
    selectedValue: Int,
    onSelectValue: (Int) -> Unit
) {
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val activeLabel = param.choices.firstOrNull { it.value == selectedValue }?.label
        ?: param.choices.firstOrNull()?.label.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("custom_selector_${param.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = param.label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = activeLabel,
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
            param.choices.forEach { choice ->
                val isSelected = choice.value == selectedValue
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isSelected) ZenithEmerald else ObsidianBackground)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) ZenithEmerald else HairlineBorder,
                            shape = RoundedCornerShape(btnRadius)
                        )
                        .clickable { onSelectValue(choice.value) }
                        .padding(horizontal = 12.dp)
                        .testTag("custom_choice_${param.id}_${choice.value}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = choice.label,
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
private fun CustomEffectColorControl(
    param: CustomParamSpec.Color,
    colorArgb: Long,
    opacityPct: Float,
    onEyedropperClick: (() -> Unit)? = null,
    onColorChanged: (colorArgb: Long, opacityPct: Float, interacting: Boolean) -> Unit
) {
    val latestCallback by rememberUpdatedState(onColorChanged)
    com.zenith.studio.presentation.tools.color.CompactColorParameterRow(
        label = param.label,
        colorArgb = colorArgb,
        opacity = (opacityPct / 100f).coerceIn(0f, 1f),
        showOpacityInPopover = true,
        onEyedropperClick = onEyedropperClick,
        onColorChanged = { newArgb, newOpacity ->
            latestCallback(newArgb, (newOpacity * 100f).coerceIn(0f, 100f), false)
        },
        testTagPrefix = "custom_color_${param.id}"
    )
}

/**
 * Non-crashing GLSL Shader Sandbox Diagnostic Dialog displayed if an imported effect
 * contains a syntax error or unbounded loop.
 */
@Composable
fun CustomShaderDiagnosticDialog(
    report: ShaderDiagnosticReport,
    onDismiss: () -> Unit
) {
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cardRadius))
                .background(ElevatedSlate)
                .border(1.dp, CoralDanger, RoundedCornerShape(cardRadius))
                .padding(16.dp)
                .testTag("dialog_shader_sandbox_diagnostic"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "Shader Error",
                    tint = CoralDanger,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Shader Sandbox Protected Layer",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${report.effectName} (${report.effectId})",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }

            if (report.errorLineNumber != null) {
                Text(
                    text = "GLSL Line ${report.errorLineNumber}: ${report.offendingLineText ?: ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(cardRadius))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = report.errorLog,
                    style = MaterialTheme.typography.labelSmall,
                    color = CoralDanger,
                    fontFamily = FontFamily.Monospace
                )
            }

            Text(
                text = "The invalid shader was isolated by the OpenGL ES sandbox. Your layer continues rendering safely without crashing.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(ZenithEmerald)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp)
                        .testTag("btn_dismiss_shader_diagnostic"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Understood",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianBackground,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

