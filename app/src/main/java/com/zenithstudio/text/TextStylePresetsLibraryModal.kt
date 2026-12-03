package com.zenithstudio.text

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerModel

/**
 * Dedicated Text Style Presets Library Modal with Full `Effects` Stack Capture +
 * AI Text Preset System Prompt Generator & JSON / `.ZTP` Importer.
 */
@Composable
fun TextStylePresetsLibraryModal(
    activeLayer: LayerModel?,
    customPresets: List<TextStylePresetModel>,
    onApplyPreset: (TextStylePresetModel) -> Unit,
    onSaveCustomPreset: (TextStylePresetModel) -> Unit,
    onDeleteCustomPreset: (String) -> Unit = {},
    onImportCustomPresets: (List<TextStylePresetModel>, Boolean) -> Unit = { list, applyFirst ->
        list.forEach { onSaveCustomPreset(it) }
        if (applyFirst && list.isNotEmpty()) {
            onApplyPreset(list.first())
        }
    },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedCategory by remember { mutableStateOf(TextPresetCategory.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var isAiImportDrawerOpen by remember { mutableStateOf(false) }
    var jsonInputText by remember { mutableStateOf("") }
    var importFeedbackBanner by remember { mutableStateOf<String?>(null) }

    val ztpFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                if (raw.isNotBlank()) {
                    jsonInputText = raw
                    val parsed = DefaultTextPresets.parsePresetsFromJson(raw)
                    if (parsed.isNotEmpty()) {
                        onImportCustomPresets(parsed, false)
                        selectedCategory = TextPresetCategory.CUSTOM_SAVED
                        importFeedbackBanner = "Imported ${parsed.size} preset(s) from file into Custom Saved!"
                    } else {
                        importFeedbackBanner = "Could not parse preset JSON from selected file."
                    }
                }
            }
        }
    }

    val allPresets = remember(customPresets) {
        customPresets + DefaultTextPresets.BUNDLED_PRESETS
    }

    val filteredPresets = remember(allPresets, selectedCategory, searchQuery) {
        allPresets.filter { preset ->
            val matchesTab = when (selectedCategory) {
                TextPresetCategory.ALL -> true
                TextPresetCategory.CUSTOM_SAVED -> preset.isCustom || preset.category == TextPresetCategory.CUSTOM_SAVED
                else -> preset.category == selectedCategory
            }
            val matchesSearch = searchQuery.isBlank() ||
                preset.title.contains(searchQuery, ignoreCase = true) ||
                preset.category.label.contains(searchQuery, ignoreCase = true)
            matchesTab && matchesSearch
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(22.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(22.dp))
                .padding(16.dp)
                .testTag("modal_text_style_presets_library"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ZenithEmerald.copy(alpha = 0.18f))
                            .border(1.dp, ZenithEmerald, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = ZenithEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Text Style Presets Library",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Saves & applies Font, Fill, Borders, Shadows, 3D & Full Effects Stack",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp).testTag("btn_close_text_presets_modal")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            // 2. Search Input + '+ Save' Button + 'Import / AI' Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Search or name custom preset...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(28.dp).testTag("btn_clear_preset_search")
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = TextSecondary, modifier = Modifier.size(15.dp))
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ZenithEmerald,
                        unfocusedBorderColor = HairlineBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = CardSurface,
                        unfocusedContainerColor = CardSurface
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("input_search_text_presets")
                )

                // '+ Save' Button to save current layer styling (including full fxStack!) as a new custom preset
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ZenithEmerald)
                        .clickable {
                            if (activeLayer != null) {
                                val title = searchQuery.takeIf { it.isNotBlank() }
                                    ?: "Custom ${activeLayer.name} #${customPresets.size + 1}"
                                val saved = DefaultTextPresets.createCustomPresetFromLayer(activeLayer, title)
                                onSaveCustomPreset(saved)
                                searchQuery = ""
                                selectedCategory = TextPresetCategory.CUSTOM_SAVED
                                importFeedbackBanner = "Saved '${saved.title}' (${saved.borderShadows.size} Borders/Shadows + ${saved.fxStack.size} Stack Effects)"
                            } else {
                                importFeedbackBanner = "Select a Text layer on the canvas first to save its style."
                            }
                        }
                        .padding(horizontal = 11.dp)
                        .testTag("btn_save_custom_text_preset"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Save Current Layer as Preset",
                            tint = ObsidianBackground,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Save",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianBackground,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                // 'Import / AI' Button
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isAiImportDrawerOpen) ZenithEmerald.copy(alpha = 0.22f) else CardSurface)
                        .border(1.dp, ZenithEmerald, RoundedCornerShape(10.dp))
                        .clickable { isAiImportDrawerOpen = !isAiImportDrawerOpen }
                        .padding(horizontal = 10.dp)
                        .testTag("btn_toggle_ai_text_preset_import"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Import or Generate AI Text Preset",
                            tint = ZenithEmerald,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Import / AI",
                            style = MaterialTheme.typography.labelMedium,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Status / Feedback Banner
            if (importFeedbackBanner != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ZenithEmerald.copy(alpha = 0.16f))
                        .border(1.dp, ZenithEmerald.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = importFeedbackBanner ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "✕",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        modifier = Modifier
                            .clickable { importFeedbackBanner = null }
                            .padding(start = 8.dp)
                    )
                }
            }

            // 2b. Expandable AI Prompt & JSON / .ZTP Importer Drawer
            AnimatedVisibility(visible = isAiImportDrawerOpen) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, ZenithEmerald.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                        .testTag("drawer_ai_text_preset_importer"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "AI Text Style Generator & JSON / .ZTP Preset Importer",
                        style = MaterialTheme.typography.labelMedium,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "1. Copy the AI Prompt below and paste it into any AI (ChatGPT, Gemini, Claude) to design custom 3D/Neon/Chrome text presets with full Effects stacks. 2. Paste the returned JSON below or import a .JSON/.ZTP file.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Copy AI Prompt Button
                        Row(
                            modifier = Modifier
                                .weight(1.2f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ZenithEmerald.copy(alpha = 0.18f))
                                .border(1.dp, ZenithEmerald, RoundedCornerShape(8.dp))
                                .clickable {
                                    copyToClipboard(context, "Zenith AI Text Preset Prompt", DefaultTextPresets.AI_TEXT_PRESET_SYSTEM_PROMPT)
                                    importFeedbackBanner = "Copied AI Text Preset Prompt to clipboard!"
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp)
                                .testTag("btn_copy_ai_text_preset_prompt"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Copy AI Prompt",
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenithEmerald,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }

                        // Paste Clipboard JSON Button
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(CardSurface)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    val clipText = readFromClipboard(context)
                                    if (clipText.isNotBlank()) {
                                        jsonInputText = clipText
                                        importFeedbackBanner = "Pasted JSON from clipboard."
                                    } else {
                                        importFeedbackBanner = "Clipboard is empty."
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp)
                                .testTag("btn_paste_preset_json"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Paste JSON",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        // Pick .JSON / .ZTP File Button
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(CardSurface)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    ztpFilePickerLauncher.launch("*/*")
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp)
                                .testTag("btn_import_ztp_file"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = ".ZTP / .JSON",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    OutlinedTextField(
                        value = jsonInputText,
                        onValueChange = { jsonInputText = it },
                        placeholder = {
                            Text(
                                text = "Paste AI-generated Text Preset JSON here...",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        },
                        minLines = 3,
                        maxLines = 5,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ZenithEmerald,
                            unfocusedBorderColor = HairlineBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = CardSurface,
                            unfocusedContainerColor = CardSurface
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_ai_text_preset_json")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val parsed = DefaultTextPresets.parsePresetsFromJson(jsonInputText)
                                if (parsed.isNotEmpty()) {
                                    onImportCustomPresets(parsed, false)
                                    selectedCategory = TextPresetCategory.CUSTOM_SAVED
                                    isAiImportDrawerOpen = false
                                    jsonInputText = ""
                                    importFeedbackBanner = "Saved ${parsed.size} imported preset(s) to Custom Saved!"
                                } else {
                                    importFeedbackBanner = "Invalid JSON format. Copy the AI Prompt to see the exact schema."
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = ZenithEmerald),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f).height(38.dp).testTag("btn_import_preset_save_only")
                        ) {
                            Text("Save to Library", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                        }

                        Button(
                            onClick = {
                                val parsed = DefaultTextPresets.parsePresetsFromJson(jsonInputText)
                                if (parsed.isNotEmpty()) {
                                    onImportCustomPresets(parsed, true)
                                    onDismiss()
                                } else {
                                    importFeedbackBanner = "Invalid JSON format. Copy the AI Prompt to see the exact schema."
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1.2f).height(38.dp).testTag("btn_import_and_apply_preset")
                        ) {
                            Text("Import & Apply Now", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }

            // 3. Filter Tabs Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextPresetCategory.entries.forEach { cat ->
                    val isSelected = selectedCategory == cat
                    val badgeCount = if (cat == TextPresetCategory.CUSTOM_SAVED && customPresets.isNotEmpty()) {
                        " (${customPresets.size})"
                    } else ""
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) ActiveBorderWhite else CardSurface)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) ZenithEmerald else HairlineBorder,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 11.dp)
                            .testTag("preset_tab_${cat.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${cat.label}$badgeCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 4. Preset Cards List
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filteredPresets.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                            .padding(vertical = 28.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (selectedCategory == TextPresetCategory.CUSTOM_SAVED) {
                                "No custom saved presets yet. Tap '+ Save' above to save the active text layer's full styling & Effects stack, or tap 'Import / AI'."
                            } else {
                                "No presets matching '$searchQuery'."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    }
                } else {
                    filteredPresets.forEach { preset ->
                        TextPresetCardItem(
                            preset = preset,
                            onApply = {
                                onApplyPreset(preset)
                                onDismiss()
                            },
                            onCopyJson = {
                                val json = DefaultTextPresets.serializePresetsToJson(listOf(preset))
                                copyToClipboard(context, preset.title, json)
                                importFeedbackBanner = "Copied '${preset.title}' JSON to clipboard!"
                            },
                            onDelete = if (preset.isCustom) {
                                { onDeleteCustomPreset(preset.id) }
                            } else null
                        )
                    }
                }
            }

            // 5. Footer Close Button
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = TextPrimary),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Text("Close Library", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

private fun readFromClipboard(context: Context): String {
    return runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val item = cm?.primaryClip?.getItemAt(0)
        item?.coerceToText(context)?.toString() ?: ""
    }.getOrDefault("")
}

@Composable
private fun TextPresetCardItem(
    preset: TextStylePresetModel,
    onApply: () -> Unit,
    onCopyJson: () -> Unit = {},
    onDelete: (() -> Unit)? = null
) {
    val badgeColor = Color(preset.previewBadgeColorArgb.toInt()).copy(alpha = 1f)
    val strokeColor = Color(preset.previewStrokeColorArgb.toInt()).copy(alpha = 1f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onApply)
            .padding(12.dp)
            .testTag("preset_card_${preset.id}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Styled Typography Specimen Badge
        Box(
            modifier = Modifier
                .width(74.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianBackground)
                .border(1.5.dp, strokeColor, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Aa",
                fontSize = 20.sp,
                fontWeight = if (preset.isBold) FontWeight.ExtraBold else FontWeight.SemiBold,
                fontStyle = if (preset.isItalic) FontStyle.Italic else FontStyle.Normal,
                color = badgeColor
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Title + Styling Tags + Included FX summary
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = preset.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = preset.styleTagText,
                style = MaterialTheme.typography.labelSmall,
                color = ZenithEmerald,
                fontWeight = FontWeight.SemiBold
            )
            if (preset.fxStack.isNotEmpty()) {
                Text(
                    text = "FX Stack: ${preset.fxStack.joinToString(", ") { it.title }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onCopyJson,
                modifier = Modifier.size(30.dp).testTag("btn_copy_preset_json_${preset.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy Preset JSON",
                    tint = TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }

            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(30.dp).testTag("btn_delete_custom_preset_${preset.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete Custom Preset",
                        tint = Color(0xFFFF5252),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Dedicated Apply Button
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(ZenithEmerald)
                    .clickable(onClick = onApply)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("btn_apply_text_preset_${preset.id}"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Apply ${preset.title}",
                        tint = ObsidianBackground,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Apply",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianBackground,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}
