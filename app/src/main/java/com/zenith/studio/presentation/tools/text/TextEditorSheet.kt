package com.zenith.studio.presentation.tools.text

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.FontAssetItem
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.models.TextAlignMode
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import java.util.Locale

@Composable
fun TextEditorSheet(
    activeLayer: LayerModel?,
    artboardLayers: List<LayerModel> = emptyList(),
    favoriteFontIds: Set<String> = emptySet(),
    importedFonts: List<FontAssetItem> = emptyList(),
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val layer = activeLayer
    val currentText = layer?.textContent ?: "Text Layer"
    val currentSize = layer?.fontSize ?: 36f
    val currentStep = layer?.fontStep ?: 1
    val currentLetterSpacing = layer?.letterSpacing ?: 0f
    val currentLineSpacing = layer?.lineSpacing ?: 1.0f
    val currentCurveAngle = layer?.textCurveAngle ?: 0f
    val currentWidth = layer?.transform?.width ?: 350f
    val currentHeight = layer?.transform?.height ?: 100f
    var isCustomStepSelected by remember { mutableStateOf(false) }
    var presetIndex by remember { mutableIntStateOf(0) }
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp

    val quickTextPresets = remember {
        listOf(
            Triple("Emerald Display", StudioFontFamily.CYBER_DISPLAY, 0xFF10B981L),
            Triple("Editorial Gold", StudioFontFamily.EDITORIAL_SERIF, 0xFFFFD600L),
            Triple("Brutalist Headline", StudioFontFamily.BRUTALIST_HEAVY, 0xFFFFFFFFL),
            Triple("Neon Script", StudioFontFamily.HANDWRITING, 0xFF00E5FFL)
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = cardRadius, topEnd = cardRadius))
            .background(ElevatedSlate)
            .border(borderW, HairlineBorder, RoundedCornerShape(topStart = cardRadius, topEnd = cardRadius))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState())
            .testTag("sheet_edit_text"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Panel Header: Edit Text & Typography ("Active Item: Text Layer" + Close X)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Edit Text & Typography",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Active Item: ${layer?.name ?: "Text Layer"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            IconButton(
                onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) },
                modifier = Modifier.size(30.dp).testTag("btn_close_text_sheet")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(16.dp))
            }
        }

        if (layer == null || layer.kind != com.zenith.studio.data.models.LayerKind.TEXT) {
            Button(
                onClick = { onIntent(WorkspaceIntent.AddTextLayer) },
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                modifier = Modifier.fillMaxWidth().testTag("btn_insert_new_text_layer")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Insert New Text Layer", fontWeight = FontWeight.Bold)
            }
        } else {
            // 1. Typography Style & Font Header + (+ NEW TEXT) + TEXT PRESETS buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Typography Style & Font",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(btnRadius))
                            .background(CardSurface)
                            .border(borderW, ZenithEmerald, RoundedCornerShape(btnRadius))
                            .clickable { onIntent(WorkspaceIntent.AddTextLayer) }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("btn_sheet_add_text"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "NEW TEXT",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(btnRadius))
                            .background(ZenithEmerald.copy(alpha = 0.18f))
                            .border(borderW, ZenithEmerald, RoundedCornerShape(btnRadius))
                            .clickable {
                                onIntent(WorkspaceIntent.SetTextPresetsModalOpen(true))
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("btn_text_presets"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "TEXT PRESETS",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Source Text Content multi-line input
            Text(text = "Source Text Content", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            OutlinedTextField(
                value = currentText,
                onValueChange = { onIntent(WorkspaceIntent.UpdateTextProperties(text = it)) },
                singleLine = false,
                minLines = 2,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ZenithEmerald,
                    unfocusedBorderColor = HairlineBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = CardSurface,
                    unfocusedContainerColor = CardSurface
                ),
                shape = RoundedCornerShape(btnRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_layer_text")
            )

            // FORMAT SUBSTRING / SELECTED TEXT... Full-width outlined emerald button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ZenithEmerald.copy(alpha = 0.12f))
                    .border(borderW, ZenithEmerald, RoundedCornerShape(btnRadius))
                    .clickable { onIntent(WorkspaceIntent.SetRichTextModalOpen(true)) }
                    .testTag("btn_format_substring"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Edit, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "FORMAT SUBSTRING / SELECTED TEXT...",
                        style = MaterialTheme.typography.labelMedium,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // 2. Font Size & Step Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StepIconButton(icon = Icons.Default.Remove, tag = "btn_font_size_minus") {
                    onIntent(WorkspaceIntent.UpdateTextProperties(fontSize = (currentSize - currentStep).coerceAtLeast(4f)))
                }
                com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                    label = "Font Size",
                    value = currentSize.coerceIn(4f, 500f),
                    onValueChange = { onIntent(WorkspaceIntent.UpdateTextProperties(fontSize = it)) },
                    valueRange = 4f..500f,
                    step = currentStep.toFloat().coerceAtLeast(1f),
                    unitSuffix = " px",
                    accentColor = ZenithEmerald,
                    testTag = "slider_text_font_size",
                    modifier = Modifier.weight(1f)
                )
                StepIconButton(icon = Icons.Default.Add, tag = "btn_font_size_plus") {
                    onIntent(WorkspaceIntent.UpdateTextProperties(fontSize = (currentSize + currentStep).coerceAtMost(500f)))
                }
            }

            // Font Step selector pills: 1 px, 2 px, 5 px, 10 px, Custom
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(text = "Font Step:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                listOf(1, 2, 5, 10).forEach { stepVal ->
                    val isSel = !isCustomStepSelected && currentStep == stepVal
                    StepPill(label = "$stepVal px", isSelected = isSel, modifier = Modifier.weight(1f)) {
                        isCustomStepSelected = false
                        onIntent(WorkspaceIntent.UpdateTextProperties(fontStep = stepVal))
                    }
                }
                StepPill(label = "Custom", isSelected = isCustomStepSelected, modifier = Modifier.weight(1.2f)) {
                    isCustomStepSelected = true
                    onIntent(WorkspaceIntent.UpdateTextProperties(fontStep = 15))
                }
            }

            // 3. Text Spacing (Letter Spacing in em & Line Spacing in x)
            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                label = "Letter Spacing",
                value = currentLetterSpacing.coerceIn(-0.50f, 5.00f),
                onValueChange = { onIntent(WorkspaceIntent.UpdateTextProperties(letterSpacing = it)) },
                valueRange = -0.50f..5.00f,
                step = 0.01f,
                unitSuffix = " em",
                accentColor = ZenithEmerald,
                valueFormatter = { v -> String.format(Locale.US, "%.2f em", v) },
                testTag = "slider_text_letter_spacing",
                modifier = Modifier.fillMaxWidth()
            )
            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                label = "Line Spacing",
                value = currentLineSpacing.coerceIn(0.50f, 3.50f),
                onValueChange = { onIntent(WorkspaceIntent.UpdateTextProperties(lineSpacing = it)) },
                valueRange = 0.50f..3.50f,
                step = 0.05f,
                unitSuffix = " x",
                accentColor = ZenithEmerald,
                valueFormatter = { v -> String.format(Locale.US, "%.2f x", v) },
                testTag = "slider_text_line_spacing",
                modifier = Modifier.fillMaxWidth()
            )

            // 3b. Dynamic Text Path & Shape Wrap Engine Card (Draw Along Path)
            TextPathAndShapeWrapCard(
                layer = layer,
                artboardLayers = artboardLayers,
                onIntent = onIntent
            )

            // 4. Format Styles (B, I) & Alignment (Lef, Cen, Rig)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Format Styles", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FormatToggleBox(
                            label = "B",
                            isActive = layer.isBold,
                            isBold = true,
                            modifier = Modifier.weight(1f),
                            onClick = { onIntent(WorkspaceIntent.UpdateTextProperties(isBold = !layer.isBold)) }
                        )
                        FormatToggleBox(
                            label = "I",
                            isActive = layer.isItalic,
                            isItalic = true,
                            modifier = Modifier.weight(1f),
                            onClick = { onIntent(WorkspaceIntent.UpdateTextProperties(isItalic = !layer.isItalic)) }
                        )
                    }
                }
                Column(modifier = Modifier.weight(1.3f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Alignment", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            TextAlignMode.LEFT to "Lef",
                            TextAlignMode.CENTER to "Cen",
                            TextAlignMode.RIGHT to "Rig"
                        ).forEach { (mode, shortLbl) ->
                            FormatToggleBox(
                                label = shortLbl,
                                isActive = layer.textAlign == mode,
                                modifier = Modifier.weight(1f),
                                onClick = { onIntent(WorkspaceIntent.UpdateTextProperties(textAlign = mode)) }
                            )
                        }
                    }
                }
            }

            // 5. Text Bounds Dimensions (Text Width & Text Height 3D Tick-Wheels + Fine-Adjustment button pairs)
            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                label = "Text Width",
                value = currentWidth.coerceIn(60f, 1200f),
                onValueChange = { onIntent(WorkspaceIntent.UpdateTransformFields(width = it)) },
                valueRange = 60f..1200f,
                step = 1f,
                unitSuffix = " px",
                accentColor = ZenithEmerald,
                testTag = "slider_text_width",
                modifier = Modifier.fillMaxWidth()
            )
            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                label = "Text Height",
                value = currentHeight.coerceIn(30f, 800f),
                onValueChange = { onIntent(WorkspaceIntent.UpdateTransformFields(height = it)) },
                valueRange = 30f..800f,
                step = 1f,
                unitSuffix = " px",
                accentColor = ZenithEmerald,
                testTag = "slider_text_height",
                modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BoundsFineAdjustPair(
                    title = "Adjust Text Width",
                    onMinus = { onIntent(WorkspaceIntent.UpdateTransformFields(width = (currentWidth - 10f).coerceAtLeast(40f))) },
                    onPlus = { onIntent(WorkspaceIntent.UpdateTransformFields(width = (currentWidth + 10f).coerceAtMost(2000f))) },
                    modifier = Modifier.weight(1f)
                )
                BoundsFineAdjustPair(
                    title = "Adjust Text Height",
                    onMinus = { onIntent(WorkspaceIntent.UpdateTransformFields(height = (currentHeight - 10f).coerceAtLeast(30f))) },
                    onPlus = { onIntent(WorkspaceIntent.UpdateTransformFields(height = (currentHeight + 10f).coerceAtMost(2000f))) },
                    modifier = Modifier.weight(1f)
                )
            }

            // 6. Select Typography Font Section
            SelectTypographyFontSection(
                activeFontAssetId = layer.fontAssetId,
                favoriteFontIds = favoriteFontIds,
                importedFonts = importedFonts,
                onIntent = onIntent
            )
        }
    }
}

@Composable
private fun TextPathAndShapeWrapCard(
    layer: LayerModel,
    artboardLayers: List<LayerModel>,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp

    val effectiveMode = layer.effectiveTextPathMode()
    var isModeMenuExpanded by remember { mutableStateOf(false) }
    var isTargetLayerMenuExpanded by remember { mutableStateOf(false) }
    var isStudioShapeMenuExpanded by remember { mutableStateOf(false) }

    val candidatePathLayers = remember(artboardLayers, layer.id) {
        artboardLayers.filter {
            it.id != layer.id && (it.kind == com.zenith.studio.data.models.LayerKind.SHAPE || it.kind == com.zenith.studio.data.models.LayerKind.BEZIER)
        }
    }
    val resolvedTargetLayer = remember(candidatePathLayers, layer.targetPathLayerId, artboardLayers, layer.id) {
        if (layer.targetPathLayerId.isNotBlank()) {
            candidatePathLayers.firstOrNull { it.id == layer.targetPathLayerId }
        } else {
            val myIdx = artboardLayers.indexOfFirst { it.id == layer.id }
            val below = if (myIdx > 0) artboardLayers.subList(0, myIdx).asReversed() else emptyList()
            below.firstOrNull { it.kind == com.zenith.studio.data.models.LayerKind.SHAPE || it.kind == com.zenith.studio.data.models.LayerKind.BEZIER }
                ?: candidatePathLayers.firstOrNull()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface)
            .border(
                borderW,
                if (effectiveMode != com.zenith.studio.data.models.TextPathMode.NONE) ZenithEmerald.copy(alpha = 0.7f) else HairlineBorder,
                RoundedCornerShape(cardRadius)
            )
            .padding(horizontal = 10.dp, vertical = 9.dp)
            .testTag("card_text_path_wrap"),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Card Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Text Path & Shape Wrap",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Wrap characters along Circle, Shapes, or any Bezier / Custom Layer",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            if (effectiveMode != com.zenith.studio.data.models.TextPathMode.NONE) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(btnRadius))
                        .background(ZenithEmerald.copy(alpha = 0.18f))
                        .border(borderW, ZenithEmerald, RoundedCornerShape(btnRadius))
                        .clickable {
                            onIntent(
                                WorkspaceIntent.UpdateTextProperties(
                                    textPathMode = com.zenith.studio.data.models.TextPathMode.NONE,
                                    textCurveAngle = 0f
                                )
                            )
                        }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("btn_reset_text_path_mode")
                ) {
                    Text(
                        text = "Reset Straight",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Primary Dropdown Selector: Path Mode
        Text(
            text = "Path Mode",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ElevatedSlate)
                    .border(
                        borderW,
                        if (effectiveMode != com.zenith.studio.data.models.TextPathMode.NONE) ZenithEmerald else HairlineBorder,
                        RoundedCornerShape(btnRadius)
                    )
                    .clickable { isModeMenuExpanded = !isModeMenuExpanded }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("dropdown_text_path_mode"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = effectiveMode.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (effectiveMode != com.zenith.studio.data.models.TextPathMode.NONE) ZenithEmerald else TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isModeMenuExpanded) "▲" else "▼",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenithEmerald
                )
            }

            androidx.compose.material3.DropdownMenu(
                expanded = isModeMenuExpanded,
                onDismissRequest = { isModeMenuExpanded = false },
                modifier = Modifier
                    .background(ElevatedSlate)
                    .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
            ) {
                com.zenith.studio.data.models.TextPathMode.entries.forEach { mode ->
                    val isSel = mode == effectiveMode
                    androidx.compose.material3.DropdownMenuItem(
                        text = {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSel) ZenithEmerald else TextPrimary,
                                fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium
                            )
                        },
                        onClick = {
                            isModeMenuExpanded = false
                            val defaultRadius = if (layer.textPathRadiusPx <= 1f &&
                                mode != com.zenith.studio.data.models.TextPathMode.NONE &&
                                mode != com.zenith.studio.data.models.TextPathMode.FOLLOW_CUSTOM_LAYER
                            ) {
                                220f
                            } else {
                                layer.textPathRadiusPx
                            }
                            onIntent(
                                WorkspaceIntent.UpdateTextProperties(
                                    textPathMode = mode,
                                    textPathRadiusPx = defaultRadius
                                )
                            )
                        }
                    )
                }
            }
        }

        // Dynamic Context Controls based on effectiveMode
        if (effectiveMode == com.zenith.studio.data.models.TextPathMode.FOLLOW_CUSTOM_LAYER) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ObsidianBackground.copy(alpha = 0.55f))
                    .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Target Path Layer (Shape / Bezier)",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                    if (resolvedTargetLayer != null) {
                        val isTargetVisible = resolvedTargetLayer.visible
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(btnRadius))
                                .background(if (!isTargetVisible) ZenithEmerald.copy(alpha = 0.2f) else ElevatedSlate)
                                .border(borderW, if (!isTargetVisible) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                                .clickable {
                                    onIntent(WorkspaceIntent.ToggleLayerVisibility(resolvedTargetLayer.id))
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .testTag("btn_toggle_target_path_visibility")
                        ) {
                            Text(
                                text = if (isTargetVisible) "Hide Guide Shape" else "Guide Hidden (Show)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (!isTargetVisible) ZenithEmerald else TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    val targetLabel = when {
                        layer.targetPathLayerId.isBlank() && resolvedTargetLayer != null ->
                            "[Below Layer (Auto)] → ${resolvedTargetLayer.name}${if (!resolvedTargetLayer.visible) " (Hidden)" else ""}"
                        resolvedTargetLayer != null ->
                            "${resolvedTargetLayer.name} (${resolvedTargetLayer.kind.name})${if (!resolvedTargetLayer.visible) " [Hidden]" else ""}"
                        else -> "No Shape/Bezier layer found on Artboard"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(btnRadius))
                            .background(CardSurface)
                            .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable { isTargetLayerMenuExpanded = !isTargetLayerMenuExpanded }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("dropdown_target_path_layer"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = targetLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = "▼",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald
                        )
                    }

                    androidx.compose.material3.DropdownMenu(
                        expanded = isTargetLayerMenuExpanded,
                        onDismissRequest = { isTargetLayerMenuExpanded = false },
                        modifier = Modifier
                            .background(ElevatedSlate)
                            .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                    ) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = {
                                Text(
                                    text = "[Below Layer (Auto)]",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (layer.targetPathLayerId.isBlank()) ZenithEmerald else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            onClick = {
                                isTargetLayerMenuExpanded = false
                                onIntent(WorkspaceIntent.UpdateTextProperties(targetPathLayerId = ""))
                            }
                        )
                        candidatePathLayers.forEach { cand ->
                            val isSel = layer.targetPathLayerId == cand.id
                            androidx.compose.material3.DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${cand.name} (${if (cand.kind == com.zenith.studio.data.models.LayerKind.BEZIER) "Bezier Path" else cand.shapeKind.label})${if (!cand.visible) " • Hidden Guide" else ""}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSel) ZenithEmerald else TextPrimary,
                                        fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium
                                    )
                                },
                                onClick = {
                                    isTargetLayerMenuExpanded = false
                                    onIntent(WorkspaceIntent.UpdateTextProperties(targetPathLayerId = cand.id))
                                }
                            )
                        }
                    }
                }
                Text(
                    text = "Tip: You can hide the target Shape/Bezier layer and the text will keep following its exact invisible contour!",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }

        if (effectiveMode == com.zenith.studio.data.models.TextPathMode.STUDIO_SHAPE) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ObsidianBackground.copy(alpha = 0.55f))
                    .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Virtual Studio Shape Guide (76+ Shapes)",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenithEmerald,
                    fontWeight = FontWeight.Bold
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(btnRadius))
                            .background(CardSurface)
                            .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable { isStudioShapeMenuExpanded = !isStudioShapeMenuExpanded }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("dropdown_text_path_studio_shape"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${layer.textPathShapeKind.label} (${layer.textPathShapeKind.category.label})",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = "▼",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald
                        )
                    }

                    androidx.compose.material3.DropdownMenu(
                        expanded = isStudioShapeMenuExpanded,
                        onDismissRequest = { isStudioShapeMenuExpanded = false },
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .background(ElevatedSlate)
                            .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                    ) {
                        com.zenith.studio.data.models.ShapeKind.entries.forEach { shapeKind ->
                            val isSel = layer.textPathShapeKind == shapeKind
                            androidx.compose.material3.DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${shapeKind.label} • ${shapeKind.category.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSel) ZenithEmerald else TextPrimary,
                                        fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium
                                    )
                                },
                                onClick = {
                                    isStudioShapeMenuExpanded = false
                                    onIntent(WorkspaceIntent.UpdateTextProperties(textPathShapeKind = shapeKind))
                                }
                            )
                        }
                    }
                }
            }
        }

        // Circle / Arc Curve Angle Controls (Always accessible in CIRCLE_ARC or quick-curve mode)
        if (effectiveMode == com.zenith.studio.data.models.TextPathMode.CIRCLE_ARC ||
            effectiveMode == com.zenith.studio.data.models.TextPathMode.NONE
        ) {
            val currentCurveAngle = layer.textCurveAngle
            val snapAngles = remember {
                listOf(
                    -360f to "-360°",
                    -180f to "-180°",
                    0f to "0° Reset",
                    180f to "+180°",
                    360f to "+360°"
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                snapAngles.forEach { (targetAngle, pillLabel) ->
                    val isSnapActive = kotlin.math.abs(currentCurveAngle - targetAngle) < 0.5f &&
                        (targetAngle != 0f || effectiveMode == com.zenith.studio.data.models.TextPathMode.NONE)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (isSnapActive) ZenithEmerald else ElevatedSlate)
                            .border(
                                borderW,
                                if (isSnapActive) ZenithEmerald else HairlineBorder,
                                RoundedCornerShape(btnRadius)
                            )
                            .clickable {
                                onIntent(
                                    WorkspaceIntent.UpdateTextProperties(
                                        textCurveAngle = targetAngle,
                                        textPathMode = if (kotlin.math.abs(targetAngle) < 0.5f) {
                                            com.zenith.studio.data.models.TextPathMode.NONE
                                        } else {
                                            com.zenith.studio.data.models.TextPathMode.CIRCLE_ARC
                                        }
                                    )
                                )
                            }
                            .padding(vertical = 6.dp)
                            .testTag("btn_text_curve_snap_${targetAngle.toInt()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = pillLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSnapActive) ObsidianBackground else TextPrimary,
                            fontWeight = if (isSnapActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                label = "Curve Bend / Arc Span (°)",
                value = currentCurveAngle.coerceIn(-360f, 360f),
                onValueChange = { onIntent(WorkspaceIntent.UpdateTextProperties(textCurveAngle = it)) },
                valueRange = -360f..360f,
                step = 1f,
                unitSuffix = "°",
                accentColor = ZenithEmerald,
                valueFormatter = { v -> "${if (v > 0f) "+" else ""}${kotlin.math.round(v).toInt()}°" },
                testTag = "slider_text_curve_angle",
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Shared Path Controls whenever any path mode is active
        if (effectiveMode != com.zenith.studio.data.models.TextPathMode.NONE) {
            // 1. Path Progress / Start Position (%)
            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                label = "Path Progress / Start Position",
                value = layer.textPathProgressPct.coerceIn(0f, 100f),
                onValueChange = { onIntent(WorkspaceIntent.UpdateTextProperties(textPathProgressPct = it)) },
                valueRange = 0f..100f,
                step = 0.5f,
                unitSuffix = "%",
                accentColor = ZenithEmerald,
                valueFormatter = { v -> String.format(Locale.US, "%.1f%%", v) },
                testTag = "slider_text_path_progress",
                modifier = Modifier.fillMaxWidth()
            )

            // 2. Path Radius / Shape Size (px) (for built-in Circle, Rect, Triangle, Polygon, Studio Shape)
            if (effectiveMode != com.zenith.studio.data.models.TextPathMode.FOLLOW_CUSTOM_LAYER) {
                val effectiveRadiusDisplay = if (layer.textPathRadiusPx <= 1f) 220f else layer.textPathRadiusPx
                com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                    label = "Path Radius / Shape Size",
                    value = effectiveRadiusDisplay.coerceIn(40f, 2000f),
                    onValueChange = { onIntent(WorkspaceIntent.UpdateTextProperties(textPathRadiusPx = it)) },
                    valueRange = 40f..2000f,
                    step = 2f,
                    unitSuffix = " px",
                    accentColor = ZenithEmerald,
                    valueFormatter = { v ->
                        if (layer.textPathRadiusPx <= 1f) "Auto (${v.toInt()} px)" else "${v.toInt()} px"
                    },
                    testTag = "slider_text_path_radius",
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 3. Path Edge Offset (Inside / On Edge / Outside) + Quick Preset Pills
            Text(
                text = "Path Edge Placement (Inside / Edge / Outside)",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    -24f to "Inside (-24px)",
                    0f to "On Edge (0px)",
                    24f to "Outside (+24px)"
                ).forEach { (offsetVal, label) ->
                    val isSelected = kotlin.math.abs(layer.textPathEdgeOffsetPx - offsetVal) < 1f
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (isSelected) ZenithEmerald else ElevatedSlate)
                            .border(
                                borderW,
                                if (isSelected) ZenithEmerald else HairlineBorder,
                                RoundedCornerShape(btnRadius)
                            )
                            .clickable {
                                onIntent(WorkspaceIntent.UpdateTextProperties(textPathEdgeOffsetPx = offsetVal))
                            }
                            .padding(vertical = 6.dp)
                            .testTag("btn_text_path_offset_${offsetVal.toInt()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) ObsidianBackground else TextPrimary,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                label = "Path Edge Offset (Inside / Outside)",
                value = layer.textPathEdgeOffsetPx.coerceIn(-300f, 300f),
                onValueChange = { onIntent(WorkspaceIntent.UpdateTextProperties(textPathEdgeOffsetPx = it)) },
                valueRange = -300f..300f,
                step = 1f,
                unitSuffix = " px",
                accentColor = ZenithEmerald,
                valueFormatter = { v -> "${if (v > 0f) "+" else ""}${v.toInt()} px" },
                testTag = "slider_text_path_edge_offset",
                modifier = Modifier.fillMaxWidth()
            )

            // 4. Auto-Fit Character Spacing & Flip Path Side toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (layer.textPathAutoFitSpacing) ZenithEmerald.copy(alpha = 0.2f) else ElevatedSlate)
                        .border(
                            borderW,
                            if (layer.textPathAutoFitSpacing) ZenithEmerald else HairlineBorder,
                            RoundedCornerShape(btnRadius)
                        )
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateTextProperties(textPathAutoFitSpacing = !layer.textPathAutoFitSpacing))
                        }
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                        .testTag("btn_toggle_text_path_autofit"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (layer.textPathAutoFitSpacing) "✓ Auto-Fit Perimeter" else "Auto-Fit Perimeter",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (layer.textPathAutoFitSpacing) ZenithEmerald else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (layer.textPathFlipSide) ZenithEmerald.copy(alpha = 0.2f) else ElevatedSlate)
                        .border(
                            borderW,
                            if (layer.textPathFlipSide) ZenithEmerald else HairlineBorder,
                            RoundedCornerShape(btnRadius)
                        )
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateTextProperties(textPathFlipSide = !layer.textPathFlipSide))
                        }
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                        .testTag("btn_toggle_text_path_flip"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (layer.textPathFlipSide) "✓ Flip Path Side" else "Flip Path Side",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (layer.textPathFlipSide) ZenithEmerald else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

