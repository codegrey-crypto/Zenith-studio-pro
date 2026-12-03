package com.zenith.studio.text3d

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import kotlin.math.roundToInt

private val StudioLimeAccent = Color(0xFFA3E635)

@Composable
internal fun Text3DTextAndFontTab(
    textDraft: String,
    onTextDraftChange: (String) -> Unit,
    state: Text3DStudioState,
    onUpdateState: ((Text3DStudioState) -> Text3DStudioState) -> Unit,
    onImportFontClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = textDraft,
            onValueChange = onTextDraftChange,
            label = { Text("3D Typography Text (Multi-line)", style = MaterialTheme.typography.labelSmall) },
            placeholder = { Text("Enter text to generate 3D mesh...", style = MaterialTheme.typography.labelSmall, color = TextMuted) },
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = StudioLimeAccent,
                unfocusedBorderColor = HairlineBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                cursorColor = StudioLimeAccent
            ),
            modifier = Modifier.fillMaxWidth().testTag("input_text3d_content")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "OFFLINE FONT FAMILY",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            Button(
                onClick = onImportFontClick,
                colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = StudioLimeAccent),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_text3d_import_font")
            ) {
                Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import .TTF / .OTF", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
            }
        }

        if (!state.customFontName.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioLimeAccent.copy(alpha = 0.14f))
                    .border(1.dp, StudioLimeAccent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Custom Font: ${state.customFontName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioLimeAccent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelSmall,
                    color = CoralDanger,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clickable { onUpdateState { it.copy(customFontPath = null, customFontName = null) } }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BUNDLED_3D_FONTS.forEach { font ->
                val isSelected = state.customFontPath == null && state.fontId == font.id
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) StudioLimeAccent else CardSurface)
                        .border(1.dp, if (isSelected) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            onUpdateState { it.copy(fontId = font.id, customFontPath = null, customFontName = null) }
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = font.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Text(
            text = "ALIGNMENT",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text3DAlignment.entries.forEach { align ->
                val isSel = state.alignment == align
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) StudioLimeAccent else CardSurface)
                        .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onUpdateState { it.copy(alignment = align) } }
                        .testTag("pill_text3d_align_${align.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = align.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        PrecisionJogWheel(
            label = "Letter Spacing",
            value = state.letterSpacing * 100f,
            onValueChange = { v -> onUpdateState { it.copy(letterSpacing = (v / 100f).coerceIn(-0.10f, 0.45f)) } },
            valueRange = -10f..45f,
            step = 1f,
            unitSuffix = "%",
            accentColor = StudioLimeAccent
        )
        PrecisionJogWheel(
            label = "Line Height",
            value = state.lineHeight * 100f,
            onValueChange = { v -> onUpdateState { it.copy(lineHeight = (v / 100f).coerceIn(0.80f, 2.0f)) } },
            valueRange = 80f..200f,
            step = 2f,
            unitSuffix = "%",
            accentColor = ElectricCyan
        )
    }
}

@Composable
internal fun Text3DGeometryTab(
    state: Text3DStudioState,
    onUpdateState: ((Text3DStudioState) -> Text3DStudioState) -> Unit,
    onGeometryDragStateChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "PERFORMANCE & MESH DETAIL",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text3DPerformanceMode.entries.forEach { mode ->
                val isSel = state.performanceMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) StudioLimeAccent else CardSurface)
                        .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onUpdateState { it.copy(performanceMode = mode) } }
                        .testTag("toggle_text3d_perf_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (mode == Text3DPerformanceMode.ECO) "Eco (1K Fast)" else "High (2K Ultra Bevel)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        PrecisionJogWheel(
            label = "Extrusion Depth",
            value = state.extrusionDepth * 100f,
            onValueChange = { v ->
                onGeometryDragStateChange(true)
                onUpdateState { it.copy(extrusionDepth = (v / 100f).coerceIn(0.04f, 1.20f)) }
            },
            onValueChangeFinished = { onGeometryDragStateChange(false) },
            valueRange = 4f..120f,
            step = 1f,
            unitSuffix = "%",
            accentColor = StudioLimeAccent
        )
        // Enable Bevel Toggle (matches 3daistudio.com crisp flat vs beveled workflow)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurface)
                .border(
                    1.dp,
                    if (state.bevelEnabled) StudioLimeAccent.copy(alpha = 0.7f) else HairlineBorder,
                    RoundedCornerShape(12.dp)
                )
                .clickable {
                    onUpdateState { it.copy(bevelEnabled = !it.bevelEnabled) }
                }
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("toggle_text3d_enable_bevel"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Enable Bevel",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = if (state.bevelEnabled) "Rounded reflective bevel edges active" else "Crisp flat 90° extrusion edges",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextSecondary
                )
            }
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = state.bevelEnabled,
                onCheckedChange = { checked ->
                    onUpdateState { it.copy(bevelEnabled = checked) }
                }
            )
        }

        if (state.bevelEnabled) {
            PrecisionJogWheel(
                label = "Bevel Thickness",
                value = state.bevelThickness * 100f,
                onValueChange = { v ->
                    onGeometryDragStateChange(true)
                    onUpdateState { it.copy(bevelThickness = (v / 100f).coerceIn(0f, 0.055f)) }
                },
                onValueChangeFinished = { onGeometryDragStateChange(false) },
                valueRange = 0f..5.5f,
                step = 0.2f,
                unitSuffix = "%",
                accentColor = ElectricCyan
            )
            PrecisionJogWheel(
                label = "Bevel Size",
                value = state.bevelSize * 100f,
                onValueChange = { v ->
                    onGeometryDragStateChange(true)
                    onUpdateState { it.copy(bevelSize = (v / 100f).coerceIn(0f, 0.035f)) }
                },
                onValueChangeFinished = { onGeometryDragStateChange(false) },
                valueRange = 0f..3.5f,
                step = 0.2f,
                unitSuffix = "%",
                accentColor = StudioLimeAccent
            )
            PrecisionJogWheel(
                label = "Bevel Smoothness",
                value = state.bevelSegments.toFloat(),
                onValueChange = { v ->
                    onGeometryDragStateChange(true)
                    onUpdateState { it.copy(bevelSegments = v.roundToInt().coerceIn(1, 6)) }
                },
                onValueChangeFinished = { onGeometryDragStateChange(false) },
                valueRange = 1f..6f,
                step = 1f,
                unitSuffix = " seg",
                accentColor = ElectricCyan
            )
        }
        PrecisionJogWheel(
            label = "Curve Detail",
            value = state.curveSegments.toFloat(),
            onValueChange = { v ->
                onGeometryDragStateChange(true)
                onUpdateState { it.copy(curveSegments = v.roundToInt().coerceIn(3, 10)) }
            },
            onValueChangeFinished = { onGeometryDragStateChange(false) },
            valueRange = 3f..10f,
            step = 1f,
            unitSuffix = " seg",
            accentColor = StudioLimeAccent
        )

        // Inner Bevel / Inset Rim Toggle & Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurface)
                .border(
                    1.dp,
                    if (state.innerBevel.enabled) StudioLimeAccent.copy(alpha = 0.7f) else HairlineBorder,
                    RoundedCornerShape(12.dp)
                )
                .clickable {
                    onUpdateState { it.copy(innerBevel = it.innerBevel.copy(enabled = !it.innerBevel.enabled)) }
                }
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("toggle_text3d_inner_bevel"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Inner Bevel / Inset Rim",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Stepped front face rim ledge with emissive accent",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextSecondary
                )
            }
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = state.innerBevel.enabled,
                onCheckedChange = { checked ->
                    onUpdateState { it.copy(innerBevel = it.innerBevel.copy(enabled = checked)) }
                }
            )
        }

        if (state.innerBevel.enabled) {
            PrecisionJogWheel(
                label = "Inner Bevel Inset Depth",
                value = state.innerBevel.depth * 100f,
                onValueChange = { v ->
                    onGeometryDragStateChange(true)
                    onUpdateState { it.copy(innerBevel = it.innerBevel.copy(depth = (v / 100f).coerceIn(0.005f, 0.14f))) }
                },
                onValueChangeFinished = { onGeometryDragStateChange(false) },
                valueRange = 0.5f..14f,
                step = 0.5f,
                unitSuffix = "%",
                accentColor = StudioLimeAccent
            )
            PrecisionJogWheel(
                label = "Inner Rim Glow",
                value = state.innerBevel.rimEmissive * 100f,
                onValueChange = { v ->
                    onUpdateState { it.copy(innerBevel = it.innerBevel.copy(rimEmissive = (v / 100f).coerceIn(0f, 2.5f))) }
                },
                valueRange = 0f..250f,
                step = 5f,
                unitSuffix = "%",
                accentColor = ElectricCyan
            )
            Text(
                text = "INNER RIM COLOR",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            ColorSwatchRow(
                swatches = TEXT3D_RIM_COLOR_SWATCHES,
                selectedArgb = state.innerBevel.rimColorArgb,
                onSelect = { argb ->
                    onUpdateState { it.copy(innerBevel = it.innerBevel.copy(rimColorArgb = argb)) }
                }
            )
        }
    }
}

@Composable
internal fun Text3DMaterialAndTextureTab(
    state: Text3DStudioState,
    savedPresets: List<Text3DSavedMaterialPreset>,
    copyConfirmationVisible: Boolean,
    onUpdateState: ((Text3DStudioState) -> Text3DStudioState) -> Unit,
    onOpenImportJsonModal: () -> Unit,
    onCopyMaterialJson: () -> Unit,
    onApplySavedPreset: (Text3DSavedMaterialPreset) -> Unit,
    onDeleteSavedPreset: (String) -> Unit,
    onPickAlbedoTexture: () -> Unit,
    onClearAlbedoTexture: () -> Unit,
    onPickBumpTexture: () -> Unit,
    onClearBumpTexture: () -> Unit
) {
    val mat = state.activeZoneMaterial
    val uniforms = state.shaderUniforms

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 0. 3-Way Shader Mode Segmented Switch (Standard PBR | Liquid Chrome | Carved Diamond)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SHADER ENGINE",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            if (state.shaderMode != Text3DShaderMode.PBR) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(StudioLimeAccent.copy(alpha = 0.16f))
                        .border(1.dp, StudioLimeAccent.copy(alpha = 0.65f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Single-Pass GLSL",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = StudioLimeAccent,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianBackground)
                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text3DShaderMode.entries.forEach { mode ->
                val isSel = state.shaderMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isSel) StudioLimeAccent else Color.Transparent)
                        .clickable {
                            onUpdateState { cur -> cur.copy(shaderMode = mode) }
                        }
                        .padding(horizontal = 4.dp)
                        .testTag("pill_text3d_shader_${mode.jsonKey}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = if (isSel) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 1-Tap Chiseled Ridge Geometry Quick-Preset Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurfaceElevated)
                .border(1.dp, StudioLimeAccent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .clickable {
                    onUpdateState { it.applyChiseledRidgePreset() }
                }
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("btn_text3d_chiseled_ridge"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = "Apply Chiseled Ridge Bevel",
                    tint = StudioLimeAccent,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "Chiseled Ridge",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (state.shaderMode == Text3DShaderMode.CARVED_DIAMOND) {
                            "Sharp 2-seg crystal facets • Max safe bevel"
                        } else {
                            "Sculpted 5-seg mirror ridge • Max safe bevel"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioLimeAccent)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "Apply",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianBackground,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        when (state.shaderMode) {
            Text3DShaderMode.LIQUID_CHROME -> {
                Text(
                    text = "LIQUID MIRROR CHROME UNIFORMS",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontWeight = FontWeight.ExtraBold
                )
                PrecisionJogWheel(
                    label = "Env Rotation",
                    value = state.envRotationDeg,
                    onValueChange = { deg ->
                        onUpdateState { it.copy(envRotationDeg = deg.coerceIn(0f, 360f)) }
                    },
                    valueRange = 0f..360f,
                    step = 2f,
                    unitSuffix = "°",
                    accentColor = StudioLimeAccent
                )
                PrecisionJogWheel(
                    label = "Mirror Contrast",
                    value = uniforms.chromeContrast,
                    onValueChange = { v ->
                        onUpdateState {
                            it.copy(shaderUniforms = it.shaderUniforms.copy(chromeContrast = v.coerceIn(0.8f, 2.5f)))
                        }
                    },
                    valueRange = 0.8f..2.5f,
                    step = 0.05f,
                    unitSuffix = "x",
                    accentColor = ElectricCyan
                )
                PrecisionJogWheel(
                    label = "Fresnel Rim",
                    value = uniforms.chromeFresnelStrength * 100f,
                    onValueChange = { v ->
                        onUpdateState {
                            it.copy(shaderUniforms = it.shaderUniforms.copy(chromeFresnelStrength = (v / 100f).coerceIn(0f, 1.5f)))
                        }
                    },
                    valueRange = 0f..150f,
                    step = 2f,
                    unitSuffix = "%",
                    accentColor = StudioLimeAccent
                )
                PrecisionJogWheel(
                    label = "Sculpted Ridge",
                    value = uniforms.chromeRidgeBoost * 100f,
                    onValueChange = { v ->
                        onUpdateState {
                            it.copy(shaderUniforms = it.shaderUniforms.copy(chromeRidgeBoost = (v / 100f).coerceIn(0f, 1f)))
                        }
                    },
                    valueRange = 0f..100f,
                    step = 2f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan
                )
                Text(
                    text = "CHROME METAL TINT",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontWeight = FontWeight.ExtraBold
                )
                ColorSwatchRow(
                    swatches = listOf(
                        0xFFFFFFFFL, // Pure Mirror Silver
                        0xFFDCEBFFL, // Ice Chrome
                        0xFFFFD875L, // Liquid Gold
                        0xFFFFB5D8L, // Rose Chrome
                        0xFF9AF5E0L, // Mint Titanium
                        0xFFC4B5FDL, // Violet Mercury
                        0xFF94A3B8L, // Gunmetal Smoke
                        0xFFF100B1L  // Neon Chrome Magenta
                    ),
                    selectedArgb = uniforms.chromeTintArgb,
                    onSelect = { argb ->
                        onUpdateState {
                            it.copy(shaderUniforms = it.shaderUniforms.copy(chromeTintArgb = argb))
                        }
                    }
                )
            }

            Text3DShaderMode.CARVED_DIAMOND -> {
                Text(
                    text = "CARVED CHROMATIC DIAMOND UNIFORMS",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontWeight = FontWeight.ExtraBold
                )
                PrecisionJogWheel(
                    label = "Env Rotation",
                    value = state.envRotationDeg,
                    onValueChange = { deg ->
                        onUpdateState { it.copy(envRotationDeg = deg.coerceIn(0f, 360f)) }
                    },
                    valueRange = 0f..360f,
                    step = 2f,
                    unitSuffix = "°",
                    accentColor = StudioLimeAccent
                )
                PrecisionJogWheel(
                    label = "Chromatic Dispersion",
                    value = uniforms.diamondDispersion * 1000f,
                    onValueChange = { v ->
                        onUpdateState {
                            it.copy(shaderUniforms = it.shaderUniforms.copy(diamondDispersion = (v / 1000f).coerceIn(0f, 0.15f)))
                        }
                    },
                    valueRange = 0f..150f,
                    step = 2f,
                    unitSuffix = "",
                    accentColor = Color(0xFF38BDF8)
                )
                PrecisionJogWheel(
                    label = "Refraction IOR",
                    value = uniforms.diamondIor,
                    onValueChange = { v ->
                        onUpdateState {
                            it.copy(shaderUniforms = it.shaderUniforms.copy(diamondIor = v.coerceIn(1.2f, 2.4f)))
                        }
                    },
                    valueRange = 1.2f..2.4f,
                    step = 0.02f,
                    unitSuffix = "",
                    accentColor = StudioLimeAccent
                )
                PrecisionJogWheel(
                    label = "Facet Sharpness",
                    value = uniforms.diamondFacetSharpness * 100f,
                    onValueChange = { v ->
                        onUpdateState {
                            it.copy(shaderUniforms = it.shaderUniforms.copy(diamondFacetSharpness = (v / 100f).coerceIn(0f, 1f)))
                        }
                    },
                    valueRange = 0f..100f,
                    step = 2f,
                    unitSuffix = "%",
                    accentColor = ElectricCyan
                )
                PrecisionJogWheel(
                    label = "Crystal Clarity",
                    value = uniforms.diamondClarity * 100f,
                    onValueChange = { v ->
                        onUpdateState {
                            it.copy(shaderUniforms = it.shaderUniforms.copy(diamondClarity = (v / 100f).coerceIn(0.2f, 1f)))
                        }
                    },
                    valueRange = 20f..100f,
                    step = 2f,
                    unitSuffix = "%",
                    accentColor = StudioLimeAccent
                )
                PrecisionJogWheel(
                    label = "Diamond Sparkle",
                    value = uniforms.diamondSparkle * 100f,
                    onValueChange = { v ->
                        onUpdateState {
                            it.copy(shaderUniforms = it.shaderUniforms.copy(diamondSparkle = (v / 100f).coerceIn(0f, 2f)))
                        }
                    },
                    valueRange = 0f..200f,
                    step = 5f,
                    unitSuffix = "%",
                    accentColor = Color(0xFFC084FC)
                )
            }

            Text3DShaderMode.PBR -> {
                // 1. AI-Ready JSON Material & Texture Preset Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
            Button(
                onClick = onOpenImportJsonModal,
                colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = StudioLimeAccent),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.weight(1.25f).heightIn(min = 48.dp).testTag("btn_text3d_import_json")
            ) {
                Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Paste / Import JSON", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
            }
            Button(
                onClick = onCopyMaterialJson,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (copyConfirmationVisible) StudioLimeAccent else CardSurface,
                    contentColor = if (copyConfirmationVisible) ObsidianBackground else ElectricCyan
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.weight(0.95f).heightIn(min = 48.dp).testTag("btn_text3d_copy_json")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (copyConfirmationVisible) "Copied!" else "Copy JSON",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Saved Custom JSON Presets Strip (Offline persisted)
        if (savedPresets.isNotEmpty()) {
            Text(
                text = "CUSTOM JSON PRESETS (${savedPresets.size})",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                savedPresets.forEach { preset ->
                    val isSel = state.customPresetName.equals(preset.name, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) StudioLimeAccent else CardSurface)
                            .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable { onApplySavedPreset(preset) }
                            .padding(start = 10.dp, end = 6.dp)
                            .testTag("preset_text3d_custom_${preset.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(preset.accentColorArgb.toInt()))
                                .border(1.dp, ActiveBorderWhite.copy(alpha = 0.7f), CircleShape)
                        )
                        Text(
                            text = if (preset.isDual) "${preset.name} • Dual" else preset.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(ObsidianBackground.copy(alpha = 0.45f))
                                .clickable { onDeleteSavedPreset(preset.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Delete Preset ${preset.name}",
                                tint = if (isSel) ObsidianBackground else CoralDanger,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Dual-Zone Material Target Switcher (All | Front Face | Sides & Bevel)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MATERIAL TARGET ZONE",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            if (state.isDualZoneMaterial) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(ElectricCyan.copy(alpha = 0.16f))
                        .border(1.dp, ElectricCyan.copy(alpha = 0.6f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Dual-Zone Active",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = ElectricCyan,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text3DMaterialTarget.entries.forEach { target ->
                val isSel = state.activeMaterialTarget == target
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) StudioLimeAccent else CardSurface)
                        .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            onUpdateState { cur ->
                                if (target == Text3DMaterialTarget.ALL) {
                                    cur.copy(
                                        activeMaterialTarget = Text3DMaterialTarget.ALL,
                                        isDualZoneMaterial = false,
                                        bevelMaterial = cur.faceMaterial
                                    )
                                } else {
                                    cur.copy(
                                        activeMaterialTarget = target,
                                        isDualZoneMaterial = true,
                                        bevelMaterial = if (cur.isDualZoneMaterial) cur.bevelMaterial else cur.faceMaterial
                                    )
                                }
                            }
                        }
                        .testTag("pill_text3d_target_${target.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = target.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // 3A. Visual 3-Column Material Type Grid (Matches 3daistudio.com shaded sphere cards)
        Text(
            text = "MATERIAL TYPE (${state.activeMaterialTarget.label.uppercase()})",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
        val materialRows = remember { Text3DMaterialPreset.entries.chunked(3) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            materialRows.forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowPresets.forEach { preset ->
                        val isSel = mat.renderMode == Text3DRenderMode.PBR &&
                            state.customPresetName == null &&
                            state.materialPreset == preset
                        val previewTint = if (state.customColorEnabled) mat.baseColorArgb else preset.baseColorArgb
                        MaterialArchetypeCard(
                            preset = preset,
                            previewColorArgb = previewTint,
                            isSelected = isSel,
                            onClick = { onUpdateState { it.applyMaterialPreset(preset) } },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("preset_text3d_mat_${preset.name.lowercase()}")
                        )
                    }
                    repeat(3 - rowPresets.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // 3B. Ultra-Fast Zero-Light MatCap Presets (Locked 60fps on Budget Android GPUs)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MATCAP (ULTRA-FAST 60FPS)",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            if (mat.renderMode == Text3DRenderMode.MATCAP) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(StudioLimeAccent.copy(alpha = 0.18f))
                        .border(1.dp, StudioLimeAccent.copy(alpha = 0.65f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Zero-Light Fast",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = StudioLimeAccent,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text3DMatCapPreset.entries.forEach { mc ->
                val isSel = mat.renderMode == Text3DRenderMode.MATCAP && mat.matCapPreset == mc
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) StudioLimeAccent else CardSurface)
                        .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onUpdateState { it.applyMatCapPreset(mc) } }
                        .padding(horizontal = 12.dp)
                        .testTag("preset_text3d_matcap_${mc.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(Color(mc.previewArgb.toInt()))
                            .border(1.dp, ActiveBorderWhite.copy(alpha = 0.7f), CircleShape)
                    )
                    Text(
                        text = mc.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3C. Custom Color Lock Toggle + Vivid Swatches + Hue Control
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurface)
                .border(
                    1.dp,
                    if (state.customColorEnabled) StudioLimeAccent.copy(alpha = 0.7f) else HairlineBorder,
                    RoundedCornerShape(12.dp)
                )
                .clickable {
                    onUpdateState { it.copy(customColorEnabled = !it.customColorEnabled) }
                }
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("toggle_text3d_custom_color"),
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
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(mat.baseColorArgb.toInt()))
                        .border(1.dp, ActiveBorderWhite.copy(alpha = 0.75f), CircleShape)
                )
                Column {
                    Text(
                        text = "Custom Color",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (state.customColorEnabled) "Color stays locked when switching materials" else "Tap any color below to tint active zone",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextSecondary
                    )
                }
            }
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = state.customColorEnabled,
                onCheckedChange = { checked ->
                    onUpdateState { it.copy(customColorEnabled = checked) }
                }
            )
        }

        ColorSwatchRow(
            swatches = TEXT3D_BASE_COLOR_SWATCHES,
            selectedArgb = mat.baseColorArgb,
            onSelect = { argb ->
                onUpdateState {
                    it.copy(customColorEnabled = true).updateTargetedMaterial { m -> m.copy(baseColorArgb = argb) }
                }
            }
        )

        val baseHsv = remember(mat.baseColorArgb) {
            FloatArray(3).also { android.graphics.Color.colorToHSV(mat.baseColorArgb.toInt(), it) }
        }
        PrecisionJogWheel(
            label = "Base Color Hue",
            value = baseHsv[0],
            onValueChange = { hue ->
                val c = android.graphics.Color.HSVToColor(
                    floatArrayOf(hue.coerceIn(0f, 360f), baseHsv[1].coerceAtLeast(0.55f), baseHsv[2].coerceAtLeast(0.80f))
                )
                val argb = 0xFF000000L or (c.toLong() and 0xFFFFFFL)
                onUpdateState {
                    it.copy(customColorEnabled = true).updateTargetedMaterial { m -> m.copy(baseColorArgb = argb) }
                }
            },
            valueRange = 0f..360f,
            step = 2f,
            unitSuffix = "°",
            accentColor = Color(mat.baseColorArgb.toInt())
        )
        PrecisionJogWheel(
            label = "Metalness",
            value = mat.metalness * 100f,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(metalness = (v / 100f).coerceIn(0f, 1f)) } } },
            valueRange = 0f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = StudioLimeAccent
        )
        PrecisionJogWheel(
            label = "Roughness",
            value = mat.roughness * 100f,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(roughness = (v / 100f).coerceIn(0.02f, 1f)) } } },
            valueRange = 2f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ElectricCyan
        )
        PrecisionJogWheel(
            label = "Clearcoat",
            value = mat.clearcoat * 100f,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(clearcoat = (v / 100f).coerceIn(0f, 1f)) } } },
            valueRange = 0f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = StudioLimeAccent
        )
        PrecisionJogWheel(
            label = "Clearcoat Roughness",
            value = mat.clearcoatRoughness * 100f,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(clearcoatRoughness = (v / 100f).coerceIn(0.02f, 1f)) } } },
            valueRange = 2f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ElectricCyan
        )

        // 4. Single-Pass Mobile-Safe Glass, Reflections & Iridescence Controls
        Text(
            text = "SINGLE-PASS GLASS, REFLECTIONS & IRIDESCENCE",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
        PrecisionJogWheel(
            label = "Opacity",
            value = mat.opacity * 100f,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(opacity = (v / 100f).coerceIn(0f, 1f)) } } },
            valueRange = 0f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = StudioLimeAccent
        )
        PrecisionJogWheel(
            label = "Env Reflect Boost",
            value = mat.envMapIntensity,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(envMapIntensity = v.coerceIn(0.2f, 3.0f)) } } },
            valueRange = 0.2f..3.0f,
            step = 0.05f,
            unitSuffix = "x",
            accentColor = ElectricCyan
        )
        PrecisionJogWheel(
            label = "Glass Translucency",
            value = mat.transmission * 100f,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(transmission = (v / 100f).coerceIn(0f, 1f)) } } },
            valueRange = 0f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ZenithEmerald
        )
        PrecisionJogWheel(
            label = "IOR (Fresnel Index)",
            value = mat.ior,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(ior = v.coerceIn(1.0f, 2.4f)) } } },
            valueRange = 1.0f..2.4f,
            step = 0.02f,
            unitSuffix = "",
            accentColor = ElectricCyan
        )
        PrecisionJogWheel(
            label = "Iridescence",
            value = mat.iridescence * 100f,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(iridescence = (v / 100f).coerceIn(0f, 1f)) } } },
            valueRange = 0f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = Color(0xFFC084FC)
        )
        PrecisionJogWheel(
            label = "Emissive Glow",
            value = mat.emissiveIntensity * 100f,
            onValueChange = { v ->
                val next = (v / 100f).coerceIn(0f, 2.0f)
                onUpdateState {
                    it.updateTargetedMaterial { m ->
                        val nextCol = if (next > 0.01f && (m.emissiveColorArgb and 0xFFFFFFL) == 0L) {
                            m.baseColorArgb
                        } else m.emissiveColorArgb
                        m.copy(emissiveIntensity = next, emissiveColorArgb = nextCol)
                    }
                }
            },
            valueRange = 0f..200f,
            step = 2f,
            unitSuffix = "%",
            accentColor = StudioLimeAccent
        )
        if (mat.emissiveIntensity > 0.01f) {
            Text(
                text = "EMISSIVE GLOW COLOR",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            ColorSwatchRow(
                swatches = TEXT3D_RIM_COLOR_SWATCHES,
                selectedArgb = mat.emissiveColorArgb,
                onSelect = { argb -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(emissiveColorArgb = argb) } } }
            )
        }

        // 5. Procedural Surface Patterns (10 Offline Patterns + None)
        Text(
            text = "PROCEDURAL PBR SURFACE PATTERNS",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text3DProceduralTexture.entries.forEach { tex ->
                val isSel = mat.customBumpUri == null && mat.proceduralTexture == tex
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) StudioLimeAccent else CardSurface)
                        .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            onClearBumpTexture()
                            val autoAlbedo = tex in setOf(
                                Text3DProceduralTexture.MARBLE,
                                Text3DProceduralTexture.WOOD,
                                Text3DProceduralTexture.STRIPES,
                                Text3DProceduralTexture.DOTS,
                                Text3DProceduralTexture.GRID
                            )
                            onUpdateState {
                                it.updateTargetedMaterial { m ->
                                    m.copy(
                                        proceduralTexture = tex,
                                        customBumpUri = null,
                                        useProceduralAlbedo = autoAlbedo
                                    )
                                }
                            }
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("chip_text3d_proc_${tex.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tex.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        PrecisionJogWheel(
            label = "Procedural Pattern Scale",
            value = mat.proceduralScale * 100f,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(proceduralScale = (v / 100f).coerceIn(0.15f, 5.0f)) } } },
            valueRange = 15f..500f,
            step = 5f,
            unitSuffix = "%",
            accentColor = StudioLimeAccent
        )
        PrecisionJogWheel(
            label = "Bump Strength",
            value = mat.bumpStrength * 100f,
            onValueChange = { v -> onUpdateState { it.updateTargetedMaterial { m -> m.copy(bumpStrength = (v / 100f).coerceIn(0f, 1.5f)) } } },
            valueRange = 0f..150f,
            step = 2f,
            unitSuffix = "%",
            accentColor = ElectricCyan
        )

        // 6. Phone Image Texture Import + Normalized UV Transform Controls
        Text(
            text = "IMAGE TEXTURE (${state.activeMaterialTarget.label.uppercase()})",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextureUploadSlotButton(
                label = if (mat.customAlbedoUri != null) "Photo Active" else "Import from Device",
                hasAsset = mat.customAlbedoUri != null,
                icon = Icons.Default.Image,
                onPick = onPickAlbedoTexture,
                onClear = onClearAlbedoTexture,
                testTag = "btn_text3d_upload_albedo",
                clearTestTag = "btn_text3d_remove_albedo",
                modifier = Modifier.weight(1.15f)
            )
            TextureUploadSlotButton(
                label = if (mat.customBumpUri != null) "Bump Active" else "Bump Map",
                hasAsset = mat.customBumpUri != null,
                icon = Icons.Default.Texture,
                onPick = onPickBumpTexture,
                onClear = onClearBumpTexture,
                testTag = "btn_text3d_upload_bump",
                clearTestTag = "btn_text3d_remove_bump",
                modifier = Modifier.weight(0.85f)
            )
        }

        if (mat.customAlbedoUri != null) {
            val uv = mat.uvTransform
            Text(
                text = "PHOTO FIT MODE",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text3DTextureFitMode.entries.forEach { fit ->
                    val isSel = uv.fitMode == fit
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) StudioLimeAccent else CardSurface)
                            .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                onUpdateState { it.updateTargetedMaterial { m -> m.copy(uvTransform = m.uvTransform.copy(fitMode = fit)) } }
                            }
                            .testTag("pill_text3d_fit_${fit.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = fit.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            PrecisionJogWheel(
                label = "Photo Zoom / Scale",
                value = uv.scale,
                onValueChange = { v ->
                    onUpdateState { it.updateTargetedMaterial { m -> m.copy(uvTransform = m.uvTransform.copy(scale = v.coerceIn(0.1f, 5.0f))) } }
                },
                valueRange = 0.1f..5.0f,
                step = 0.05f,
                unitSuffix = "x",
                accentColor = StudioLimeAccent
            )
            PrecisionJogWheel(
                label = "Photo Offset X",
                value = uv.offsetX * 100f,
                onValueChange = { v ->
                    onUpdateState { it.updateTargetedMaterial { m -> m.copy(uvTransform = m.uvTransform.copy(offsetX = (v / 100f).coerceIn(-1f, 1f))) } }
                },
                valueRange = -100f..100f,
                step = 2f,
                unitSuffix = "%",
                accentColor = ElectricCyan
            )
            PrecisionJogWheel(
                label = "Photo Offset Y",
                value = uv.offsetY * 100f,
                onValueChange = { v ->
                    onUpdateState { it.updateTargetedMaterial { m -> m.copy(uvTransform = m.uvTransform.copy(offsetY = (v / 100f).coerceIn(-1f, 1f))) } }
                },
                valueRange = -100f..100f,
                step = 2f,
                unitSuffix = "%",
                accentColor = StudioLimeAccent
            )
            PrecisionJogWheel(
                label = "Photo Rotation",
                value = uv.rotationDeg,
                onValueChange = { v ->
                    onUpdateState { it.updateTargetedMaterial { m -> m.copy(uvTransform = m.uvTransform.copy(rotationDeg = v.coerceIn(0f, 360f))) } }
                },
                valueRange = 0f..360f,
                step = 2f,
                unitSuffix = "°",
                accentColor = ElectricCyan
            )
            Text(
                text = "PHOTO TINT / BLEND",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            ColorSwatchRow(
                swatches = TEXT3D_BASE_COLOR_SWATCHES,
                selectedArgb = uv.tintColorArgb,
                onSelect = { argb ->
                    onUpdateState { it.updateTargetedMaterial { m -> m.copy(uvTransform = m.uvTransform.copy(tintColorArgb = argb)) } }
                }
            )
        }
            }
        }
    }
}

@Composable
private fun MaterialArchetypeCard(
    preset: Text3DMaterialPreset,
    previewColorArgb: Long,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val baseColor = Color(previewColorArgb.toInt())
    val isGlass = preset.opacity < 0.99f
    val isMetallic = preset.metalness >= 0.7f
    val isMatte = preset.roughness >= 0.75f

    Column(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) StudioLimeAccent.copy(alpha = 0.16f) else CardSurface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) StudioLimeAccent else HairlineBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Canvas(modifier = Modifier.size(34.dp)) {
            val r = size.minDimension * 0.46f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val hiCenter = Offset(size.width * 0.34f, size.height * 0.32f)
            when {
                isGlass -> {
                    // Crystal / Frosted Glass preview sphere with glowing Fresnel rim
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                baseColor.copy(alpha = if (preset == Text3DMaterialPreset.GLASS) 0.28f else 0.52f),
                                baseColor.copy(alpha = if (preset == Text3DMaterialPreset.GLASS) 0.14f else 0.34f),
                                baseColor.copy(alpha = 0.85f)
                            ),
                            center = center,
                            radius = r
                        ),
                        radius = r,
                        center = center
                    )
                    drawCircle(
                        color = baseColor.copy(alpha = 0.92f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 2.2f)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = if (preset == Text3DMaterialPreset.GLASS) 0.85f else 0.45f),
                        radius = r * 0.26f,
                        center = hiCenter
                    )
                }
                isMetallic -> {
                    // Chrome / Gold specular studio sphere
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White,
                                baseColor,
                                Color(0xFF1E2432),
                                baseColor.copy(alpha = 0.9f)
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height)
                        ),
                        radius = r,
                        center = center
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = r * 0.22f,
                        center = hiCenter
                    )
                }
                isMatte -> {
                    // Soft clay / matte diffuse sphere
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                baseColor,
                                baseColor.copy(alpha = 0.72f),
                                Color(0xFF1A1E28)
                            ),
                            center = hiCenter,
                            radius = r * 1.45f
                        ),
                        radius = r,
                        center = center
                    )
                }
                else -> {
                    // Glossy plastic sphere with crisp clearcoat highlight
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                baseColor,
                                baseColor.copy(alpha = 0.85f),
                                Color(0xFF0E1420)
                            ),
                            center = hiCenter,
                            radius = r * 1.35f
                        ),
                        radius = r,
                        center = center
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.82f),
                        radius = r * 0.24f,
                        center = hiCenter
                    )
                }
            }
        }
        Text(
            text = preset.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (isSelected) StudioLimeAccent else TextPrimary,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ColorSwatchRow(
    swatches: List<Long>,
    selectedArgb: Long,
    onSelect: (Long) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        swatches.forEach { argb ->
            val isSel = selectedArgb == argb
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(CardSurface)
                    .border(if (isSel) 2.dp else 1.dp, if (isSel) StudioLimeAccent else HairlineBorder, CircleShape)
                    .clickable { onSelect(argb) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(argb.toInt()))
                        .border(1.dp, ActiveBorderWhite.copy(alpha = 0.5f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun TextureUploadSlotButton(
    label: String,
    hasAsset: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onPick: () -> Unit,
    onClear: () -> Unit,
    testTag: String,
    clearTestTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (hasAsset) StudioLimeAccent.copy(alpha = 0.16f) else CardSurface)
            .border(1.dp, if (hasAsset) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onPick)
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(icon, contentDescription = null, tint = if (hasAsset) StudioLimeAccent else TextSecondary, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (hasAsset) StudioLimeAccent else TextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (hasAsset) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(ObsidianBackground.copy(alpha = 0.7f))
                    .clickable(onClick = onClear)
                    .testTag(clearTestTag),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, contentDescription = "Remove Texture", tint = CoralDanger, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
internal fun Text3DLightingAndEnvTab(
    state: Text3DStudioState,
    onUpdateState: ((Text3DStudioState) -> Text3DStudioState) -> Unit
) {
    val selectedLight = state.selectedLightOrFirst()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 1. Lighting Mode Toggle (HDRI | Color) — Matches 3daistudio.com
        Text(
            text = "LIGHTING MODE",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text3DLightingMode.entries.forEach { mode ->
                val isSel = state.lightingMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) StudioLimeAccent else CardSurface)
                        .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onUpdateState { it.copy(lightingMode = mode) } }
                        .testTag("toggle_text3d_light_mode_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        if (state.lightingMode == Text3DLightingMode.HDRI) {
            Text(
                text = "OFFLINE PROCEDURAL HDRI STUDIO RIGS",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text3DEnvPreset.entries.forEach { preset ->
                    val isSel = state.envPreset == preset
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) StudioLimeAccent else CardSurface)
                            .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable { onUpdateState { it.copy(envPreset = preset) } }
                            .padding(horizontal = 12.dp)
                            .testTag("preset_text3d_env_${preset.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(preset.accentArgb.toInt()))
                        )
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            PrecisionJogWheel(
                label = "Env Rotation (Reflections)",
                value = state.envRotationDeg,
                onValueChange = { v -> onUpdateState { it.copy(envRotationDeg = v.coerceIn(0f, 360f)) } },
                valueRange = 0f..360f,
                step = 1f,
                unitSuffix = "°",
                accentColor = StudioLimeAccent
            )
            PrecisionJogWheel(
                label = "Env Intensity",
                value = state.envIntensityPct,
                onValueChange = { v -> onUpdateState { it.copy(envIntensityPct = v.coerceIn(0f, 300f)) } },
                valueRange = 0f..300f,
                step = 2f,
                unitSuffix = "%",
                accentColor = ElectricCyan
            )
        } else {
            Text(
                text = "SOLID STUDIO LIGHT COLOR",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            ColorSwatchRow(
                swatches = listOf(0xFFFFFFFFL) + TEXT3D_BASE_COLOR_SWATCHES.filterNot { it == 0xFF141824L || it == 0xFFFFFFFFL },
                selectedArgb = state.solidLightColorArgb,
                onSelect = { argb -> onUpdateState { it.copy(solidLightColorArgb = argb) } }
            )
            PrecisionJogWheel(
                label = "Light Intensity",
                value = state.solidLightIntensity,
                onValueChange = { v -> onUpdateState { it.copy(solidLightIntensity = v.coerceIn(0.2f, 3.5f)) } },
                valueRange = 0.2f..3.5f,
                step = 0.05f,
                unitSuffix = "x",
                accentColor = StudioLimeAccent
            )
        }

        // Studio Bloom Effect Toggle & Intensity (Single-pass zero-OOM glow boost)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurface)
                .border(
                    1.dp,
                    if (state.bloomEnabled) StudioLimeAccent.copy(alpha = 0.7f) else HairlineBorder,
                    RoundedCornerShape(12.dp)
                )
                .clickable {
                    onUpdateState { it.copy(bloomEnabled = !it.bloomEnabled) }
                }
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("toggle_text3d_bloom"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Enable Bloom Effect",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Luminous studio highlight & bevel rim glow",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextSecondary
                )
            }
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = state.bloomEnabled,
                onCheckedChange = { checked ->
                    onUpdateState { it.copy(bloomEnabled = checked) }
                }
            )
        }
        if (state.bloomEnabled) {
            PrecisionJogWheel(
                label = "Bloom Intensity",
                value = state.bloomIntensity,
                onValueChange = { v -> onUpdateState { it.copy(bloomIntensity = v.coerceIn(0f, 3.0f)) } },
                valueRange = 0f..3.0f,
                step = 0.05f,
                unitSuffix = "x",
                accentColor = ElectricCyan
            )
        }

        // Interactive Custom Lights Rig (Max 4 Lights)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CUSTOM LIGHTS (${state.customLights.size}/${Text3DStudioLight.MAX_LIGHTS} MAX)",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            Button(
                onClick = { onUpdateState { it.addCustomLight() } },
                enabled = state.customLights.size < Text3DStudioLight.MAX_LIGHTS,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CardSurfaceElevated,
                    contentColor = StudioLimeAccent,
                    disabledContainerColor = CardSurface,
                    disabledContentColor = TextMuted
                ),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_text3d_add_light")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Light", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.customLights.forEach { light ->
                    val isSel = selectedLight?.id == light.id
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) StudioLimeAccent else CardSurface)
                            .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable { onUpdateState { it.copy(selectedLightId = light.id) } }
                            .padding(horizontal = 12.dp)
                            .testTag("chip_text3d_${light.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(Color(light.colorArgb.toInt()))
                                .border(1.dp, ObsidianBackground.copy(alpha = 0.6f), CircleShape)
                        )
                        Text(
                            text = light.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (selectedLight != null) {
                IconButton(
                    onClick = { onUpdateState { it.removeSelectedLight() } },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .testTag("btn_text3d_delete_light")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Selected Light",
                        tint = CoralDanger,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (selectedLight != null) {
            Text(
                text = "LIGHT TYPE (${selectedLight.name.uppercase()})",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text3DLightType.entries.forEach { lType ->
                    val isSel = selectedLight.type == lType
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) StudioLimeAccent else CardSurface)
                            .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable { onUpdateState { it.updateSelectedLight { l -> l.copy(type = lType) } } }
                            .testTag("pill_text3d_light_type_${lType.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = lType.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Text3DLightPad2D(
                lights = state.customLights,
                selectedLightId = selectedLight.id,
                onSelectLight = { id -> onUpdateState { it.copy(selectedLightId = id) } },
                onMoveSelectedLight = { nx, ny ->
                    onUpdateState { it.updateSelectedLight { l -> l.copy(x = nx, y = ny) } }
                }
            )

            PrecisionJogWheel(
                label = "Light Depth (Z)",
                value = selectedLight.z,
                onValueChange = { vz ->
                    onUpdateState { it.updateSelectedLight { l -> l.copy(z = vz.coerceIn(-3.5f, 3.5f)) } }
                },
                valueRange = -3.5f..3.5f,
                step = 0.1f,
                unitSuffix = "",
                accentColor = ElectricCyan
            )
            PrecisionJogWheel(
                label = "${selectedLight.name} Intensity",
                value = selectedLight.intensityPct,
                onValueChange = { vi ->
                    onUpdateState { it.updateSelectedLight { l -> l.copy(intensityPct = vi.coerceIn(0f, 500f)) } }
                },
                valueRange = 0f..500f,
                step = 5f,
                unitSuffix = "%",
                accentColor = StudioLimeAccent
            )
            Text(
                text = "LIGHT COLOR",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            ColorSwatchRow(
                swatches = TEXT3D_RIM_COLOR_SWATCHES + listOf(0xFFFFE4B5L, 0xFFFF6B6BL),
                selectedArgb = selectedLight.colorArgb,
                onSelect = { argb ->
                    onUpdateState { it.updateSelectedLight { l -> l.copy(colorArgb = argb) } }
                }
            )
        } else {
            PrecisionJogWheel(
                label = "Key Light Intensity",
                value = state.keyLightIntensityPct,
                onValueChange = { v -> onUpdateState { it.copy(keyLightIntensityPct = v.coerceIn(0f, 300f)) } },
                valueRange = 0f..300f,
                step = 2f,
                unitSuffix = "%",
                accentColor = StudioLimeAccent
            )
        }

        Text(
            text = "RIM ACCENT COLOR",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
        ColorSwatchRow(
            swatches = TEXT3D_RIM_COLOR_SWATCHES,
            selectedArgb = state.rimLightColorArgb,
            onSelect = { argb -> onUpdateState { it.copy(rimLightColorArgb = argb) } }
        )
    }
}

@Composable
internal fun Text3DCameraAndPoseTab(
    state: Text3DStudioState,
    onUpdateState: ((Text3DStudioState) -> Text3DStudioState) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "PROJECTION MODE",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text3DProjection.entries.forEach { proj ->
                val isSel = state.projection == proj
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) StudioLimeAccent else CardSurface)
                        .border(1.dp, if (isSel) StudioLimeAccent else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onUpdateState { it.copy(projection = proj) } }
                        .testTag("toggle_text3d_proj_${proj.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = proj.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        PrecisionJogWheel(
            label = "Rotate X",
            value = state.rotXDeg,
            onValueChange = { v -> onUpdateState { it.copy(rotXDeg = v.coerceIn(-180f, 180f)) } },
            valueRange = -180f..180f,
            step = 1f,
            unitSuffix = "°",
            accentColor = StudioLimeAccent
        )
        PrecisionJogWheel(
            label = "Rotate Y",
            value = state.rotYDeg,
            onValueChange = { v -> onUpdateState { it.copy(rotYDeg = v.coerceIn(-180f, 180f)) } },
            valueRange = -180f..180f,
            step = 1f,
            unitSuffix = "°",
            accentColor = ElectricCyan
        )
        PrecisionJogWheel(
            label = "Rotate Z",
            value = state.rotZDeg,
            onValueChange = { v -> onUpdateState { it.copy(rotZDeg = v.coerceIn(-180f, 180f)) } },
            valueRange = -180f..180f,
            step = 1f,
            unitSuffix = "°",
            accentColor = StudioLimeAccent
        )
        PrecisionJogWheel(
            label = "Camera Zoom",
            value = state.cameraZoom * 100f,
            onValueChange = { v -> onUpdateState { it.copy(cameraZoom = (v / 100f).coerceIn(0.35f, 3.0f)) } },
            valueRange = 35f..300f,
            step = 2f,
            unitSuffix = "%",
            accentColor = ElectricCyan
        )
        PrecisionJogWheel(
            label = "Camera FOV",
            value = state.cameraFovDeg,
            onValueChange = { v -> onUpdateState { it.copy(cameraFovDeg = v.coerceIn(18f, 75f)) } },
            valueRange = 18f..75f,
            step = 1f,
            unitSuffix = "°",
            accentColor = ZenithEmerald
        )
    }
}
