package com.zenith.studio.presentation.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.zenith.studio.data.models.AntiAliasingQuality
import com.zenith.studio.data.models.AutoSaveIntervalOption
import com.zenith.studio.data.models.CanvasCheckerStyle
import com.zenith.studio.data.models.CustomFontInstallState
import com.zenith.studio.data.models.DefaultExportFormatOption
import com.zenith.studio.data.models.ExportScaleOption
import com.zenith.studio.data.models.FontAssetItem
import com.zenith.studio.data.models.GridVisualStyle
import com.zenith.studio.data.models.RotationSnapIncrement
import com.zenith.studio.data.models.RulerUnitOption
import com.zenith.studio.data.models.SettingsSubTab
import com.zenith.studio.data.models.UiFontPreset
import com.zenith.studio.data.models.UiFontScale
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.domain.rendering.LazyFontTypefaceCache
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel

@Composable
internal fun SettingsSegmentedSubNavBar(
    activeTab: SettingsSubTab,
    onSelectTab: (SettingsSubTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(4.dp)
            .horizontalScroll(rememberScrollState())
            .testTag("settings_sub_nav_bar"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsSubTab.entries.forEach { tab ->
            val isSelected = activeTab == tab
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) ZenithEmerald else HairlineBorder.copy(alpha = 0f),
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                label = "subTabBorder"
            )
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) ZenithEmerald.copy(alpha = 0.14f) else ObsidianBackground.copy(alpha = 0.55f),
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                label = "subTabBg"
            )
            val icon = when (tab) {
                SettingsSubTab.APPEARANCE -> Icons.Default.Palette
                SettingsSubTab.CANVAS_GRID -> Icons.Default.GridOn
                SettingsSubTab.EXPORT_HISTORY -> Icons.Default.History
                SettingsSubTab.PERFORMANCE -> Icons.Default.Speed
            }
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bgColor)
                    .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(8.dp))
                    .clickable { onSelectTab(tab) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("settings_subtab_${tab.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) ZenithEmerald else TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) TextPrimary else TextSecondary,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
internal fun TypographyAndCustomFontsCard(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val prefs = state.studioPrefs
    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onIntent(WorkspaceIntent.InstallCustomFontFiles(uris.map { it.toString() }))
        }
    }

    val filteredFonts = remember(searchQuery, state.importedFonts) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            state.importedFonts
        } else {
            state.importedFonts.filter { font ->
                font.name.contains(q, ignoreCase = true) ||
                    font.category.contains(q, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(16.dp)
            .testTag("settings_section_typography"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.FontDownload,
                contentDescription = null,
                tint = ZenithEmerald,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = "Typography & Custom Fonts",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "App Interface Font, UI Scale & Local Font Library (${state.importedFonts.size} installed)",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .testTag("lazy_column_settings_fonts"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "app_ui_font_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "APP UI FONT FAMILY",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                    val builtInPresets = listOf(
                        UiFontPreset.SYSTEM_DEFAULT,
                        UiFontPreset.INTER_SANS,
                        UiFontPreset.JETBRAINS_MONO,
                        UiFontPreset.SPACE_GROTESK
                    )
                    builtInPresets.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { preset ->
                                val isSelected = prefs.uiFontPreset == preset && prefs.activeCustomUiFontId == null
                                val borderCol by animateColorAsState(
                                    targetValue = if (isSelected) ZenithEmerald else HairlineBorder,
                                    animationSpec = tween(150, easing = FastOutSlowInEasing),
                                    label = "uiFontPresetBorder"
                                )
                                val bgCol by animateColorAsState(
                                    targetValue = if (isSelected) ZenithEmerald.copy(alpha = 0.14f) else ObsidianBackground,
                                    animationSpec = tween(150, easing = FastOutSlowInEasing),
                                    label = "uiFontPresetBg"
                                )
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(bgCol)
                                        .border(if (isSelected) 1.5.dp else 1.dp, borderCol, RoundedCornerShape(8.dp))
                                        .clickable { onIntent(WorkspaceIntent.SelectAppUiFont(preset, null)) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                        .testTag("ui_font_preset_${preset.id}"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isSelected) TextPrimary else TextSecondary,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Active UI Font",
                                            tint = ZenithEmerald,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.importedFonts.isNotEmpty()) {
                        Text(
                            text = "USER-INSTALLED CUSTOM UI FONTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            fontWeight = FontWeight.Bold
                        )
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = state.importedFonts,
                                key = { it.id },
                                contentType = { "ui_font_chip" }
                            ) { customFont ->
                                val isSelected = prefs.uiFontPreset == UiFontPreset.CUSTOM && prefs.activeCustomUiFontId == customFont.id
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.16f) else ObsidianBackground)
                                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                        .clickable { onIntent(WorkspaceIntent.SelectAppUiFont(UiFontPreset.CUSTOM, customFont)) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                        .testTag("ui_custom_font_chip_${customFont.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = customFont.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) ZenithEmerald else TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 180.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "ui_font_scale_and_installer") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "UI FONT SCALE",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        UiFontScale.entries.forEach { scaleOption ->
                            val isSelected = prefs.uiFontScale == scaleOption
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) ZenithEmerald else HairlineBorder,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { onIntent(WorkspaceIntent.SelectAppUiFontScale(scaleOption)) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .testTag("ui_font_scale_${scaleOption.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = scaleOption.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSelected) ZenithEmerald else TextSecondary,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // B. Custom Font Installer & Manager Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "LOCAL CUSTOM FONT INSTALLER",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Supports .ttf, .otf, .woff2 • Available in Canvas & App UI",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                        Button(
                            onClick = { fontPickerLauncher.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ZenithEmerald,
                                contentColor = ObsidianBackground
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_install_custom_font")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "+ Install Custom Font",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    // Search Input Bar right above the custom fonts list
                    if (state.importedFonts.isNotEmpty()) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = "Search installed fonts...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search Fonts",
                                    tint = ZenithEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier.size(32.dp).testTag("btn_clear_settings_font_search")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear Search",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ZenithEmerald,
                                unfocusedBorderColor = HairlineBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedContainerColor = ObsidianBackground,
                                unfocusedContainerColor = ObsidianBackground
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_search_settings_fonts")
                        )
                    }

                    // Error State Banner
                    val installState = state.customFontInstallState
                    if (installState is CustomFontInstallState.Failure) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(CoralDanger.copy(alpha = 0.14f))
                                .border(1.dp, CoralDanger, RoundedCornerShape(8.dp))
                                .padding(12.dp)
                                .testTag("custom_font_error_banner"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = CoralDanger,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = installState.errorReason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onIntent(WorkspaceIntent.DismissFontInstallerBanner) }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Dismiss",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CoralDanger,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Loading / Skeleton State
                    if (installState is CustomFontInstallState.Validating || installState is CustomFontInstallState.LoadingFont) {
                        val pulse = rememberInfiniteTransition(label = "fontSkeletonPulse")
                        val alpha by pulse.animateFloat(
                            initialValue = 0.35f,
                            targetValue = 0.85f,
                            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
                            label = "fontSkeletonAlpha"
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianBackground)
                                .border(1.dp, ZenithEmerald.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .padding(12.dp)
                                .alpha(alpha)
                                .testTag("custom_font_skeleton_row"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(140.dp)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(CardSurfaceElevated)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(56.dp)
                                        .height(18.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(CardSurfaceElevated)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.75f)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(CardSurfaceElevated)
                            )
                        }
                    }
                }
            }

            if (state.importedFonts.isEmpty()) {
                item(key = "empty_fonts_dropzone") {
                    val dashColor = HairlineBorder
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianBackground.copy(alpha = 0.65f))
                            .drawBehind {
                                drawRoundRect(
                                    color = dashColor,
                                    style = Stroke(
                                        width = 1.5.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                                    ),
                                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                                )
                            }
                            .padding(16.dp)
                            .testTag("custom_fonts_empty_dropzone"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "No custom fonts installed yet. Import .ttf, .otf, or .woff2 files to use in your canvas and app UI.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { fontPickerLauncher.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CardSurfaceElevated,
                                contentColor = ZenithEmerald
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .border(1.dp, ZenithEmerald, RoundedCornerShape(8.dp))
                                .testTag("btn_empty_install_font_file")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "+ Install Font File",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else if (filteredFonts.isEmpty()) {
                item(key = "no_matching_fonts") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ObsidianBackground)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No installed fonts matching \"$searchQuery\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            } else {
                items(
                    items = filteredFonts,
                    key = { it.id },
                    contentType = { "font_row" }
                ) { font ->
                    InstalledCustomFontCard(
                        font = font,
                        isAppliedAsUiFont = prefs.uiFontPreset == UiFontPreset.CUSTOM && prefs.activeCustomUiFontId == font.id,
                        onToggleUiFont = {
                            if (prefs.uiFontPreset == UiFontPreset.CUSTOM && prefs.activeCustomUiFontId == font.id) {
                                onIntent(WorkspaceIntent.SelectAppUiFont(UiFontPreset.SYSTEM_DEFAULT, null))
                            } else {
                                onIntent(WorkspaceIntent.SelectAppUiFont(UiFontPreset.CUSTOM, font))
                            }
                        },
                        onDelete = { onIntent(WorkspaceIntent.RemoveInstalledCustomFont(font)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun InstalledCustomFontCard(
    font: FontAssetItem,
    isAppliedAsUiFont: Boolean,
    onToggleUiFont: () -> Unit,
    onDelete: () -> Unit
) {
    val specimenFamily: FontFamily = LazyFontTypefaceCache.rememberComposeFontFamilyAsync(
        path = font.customFilePath,
        fallback = FontFamily.SansSerif
    )
    val borderColor by animateColorAsState(
        targetValue = if (isAppliedAsUiFont) ZenithEmerald else HairlineBorder,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "fontCardBorder"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isAppliedAsUiFont) ZenithEmerald.copy(alpha = 0.10f) else ObsidianBackground,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "fontCardBg"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(if (isAppliedAsUiFont) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(12.dp)
            .testTag("installed_font_card_${font.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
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
                // State 4: Partial / Overflow State (max-width 180.dp, single-line ellipsis)
                Text(
                    text = font.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(CardSurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${font.formatBadge} • ${font.fileSizeKb} KB",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isAppliedAsUiFont) ZenithEmerald else CardSurfaceElevated)
                        .border(1.dp, if (isAppliedAsUiFont) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { onToggleUiFont() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("btn_use_as_ui_font_${font.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isAppliedAsUiFont) "Active UI Font" else "Use as UI Font",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isAppliedAsUiFont) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_delete_custom_font_${font.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Remove Custom Font",
                        tint = CoralDanger,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Live Specimen Preview rendered in the custom font itself
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Aa Bb Cc — Zenith Studio 123",
                fontFamily = specimenFamily,
                fontSize = 15.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CanvasAndGridSettingsTab(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val cfg = state.document.config
    val prefs = state.studioPrefs
    var expandGridSection by remember { mutableStateOf(true) }
    var expandSnappingSection by remember { mutableStateOf(true) }

    SettingsCategorySurfaceCard(
        title = "Canvas Grid Defaults & Style",
        subtitle = "Subdivisions, Visual Pattern, Opacity & Backdrop Checker",
        icon = Icons.Default.GridOn,
        expanded = expandGridSection,
        onToggle = { expandGridSection = !expandGridSection },
        testTag = "settings_section_canvas_grid"
    ) {
        Text(
            text = "CANVAS GRID DEFAULTS",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold
        )
        PrecisionJogWheel(
            label = "Grid Columns",
            value = cfg.gridColumns.toFloat(),
            onValueChange = { cols ->
                onIntent(WorkspaceIntent.SetInteracting(true))
                onIntent(WorkspaceIntent.UpdateGridConfig(cfg.gridEnabled, cols.toInt(), cfg.gridRows, cfg.rulerEnabled))
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(defaultGridColumns = cols.toInt().coerceIn(1, 24)) })
            },
            onValueChangeFinished = {
                onIntent(WorkspaceIntent.SetInteracting(false))
            },
            valueRange = 1f..24f,
            step = 1f,
            unitSuffix = "",
            testTag = "slider_settings_grid_cols",
            modifier = Modifier.fillMaxWidth()
        )
        PrecisionJogWheel(
            label = "Grid Rows",
            value = cfg.gridRows.toFloat(),
            onValueChange = { rows ->
                onIntent(WorkspaceIntent.SetInteracting(true))
                onIntent(WorkspaceIntent.UpdateGridConfig(cfg.gridEnabled, cfg.gridColumns, rows.toInt(), cfg.rulerEnabled))
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(defaultGridRows = rows.toInt().coerceIn(1, 24)) })
            },
            onValueChangeFinished = {
                onIntent(WorkspaceIntent.SetInteracting(false))
            },
            valueRange = 1f..24f,
            step = 1f,
            unitSuffix = "",
            testTag = "slider_settings_grid_rows",
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(ObsidianBackground)
                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                .clickable {
                    onIntent(WorkspaceIntent.UpdateGridConfig(cfg.gridEnabled, 3, 3, cfg.rulerEnabled))
                    onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(defaultGridColumns = 3, defaultGridRows = 3) })
                }
                .padding(vertical = 8.dp)
                .testTag("btn_reset_grid_3x3"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Reset to Default (3x3)",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            text = "GRID VISUAL STYLE",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GridVisualStyle.entries.forEach { style ->
                val isSelected = prefs.gridVisualStyle == style
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(gridVisualStyle = style) })
                        }
                        .padding(vertical = 8.dp)
                        .testTag("grid_style_${style.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = style.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        PrecisionJogWheel(
            label = "Grid Opacity (%)",
            value = prefs.gridOpacityPct.toFloat(),
            onValueChange = { pct ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(gridOpacityPct = pct.toInt().coerceIn(5, 60)) })
            },
            valueRange = 5f..60f,
            step = 1f,
            unitSuffix = "%",
            testTag = "slider_grid_opacity_pct",
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            text = "DEFAULT CANVAS BACKGROUND CHECKERBOARD",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CanvasCheckerStyle.entries.forEach { checker ->
                val isSelected = prefs.canvasCheckerStyle == checker
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(canvasCheckerStyle = checker) })
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("canvas_checker_${checker.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = checker.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    SettingsCategorySurfaceCard(
        title = "Smart Guides, Snapping & Rulers",
        subtitle = "Magnetic Snap Tolerance, Measurement Units & Safe Bleed Area",
        icon = Icons.Default.GridOn,
        expanded = expandSnappingSection,
        onToggle = { expandSnappingSection = !expandSnappingSection },
        testTag = "settings_section_snapping_rulers"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Enable Magnetic Object & Center Snapping",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Snaps layer edges and centers to artboard axes, guidelines, and grid subdivisions",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = prefs.smartGuidesSnapping,
                onCheckedChange = { enabled ->
                    onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(smartGuidesSnapping = enabled) })
                },
                modifier = Modifier.testTag("switch_smart_guides_snapping")
            )
        }

        PrecisionJogWheel(
            label = "Snap Tolerance (px)",
            value = prefs.snapTolerancePx.toFloat(),
            onValueChange = { px ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(snapTolerancePx = px.toInt().coerceIn(2, 20)) })
            },
            valueRange = 2f..20f,
            step = 1f,
            unitSuffix = "px",
            testTag = "slider_snap_tolerance_px",
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            text = "RULER & MEASUREMENT UNITS",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RulerUnitOption.entries.forEach { unitOpt ->
                val isSelected = prefs.rulerUnit == unitOpt
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(rulerUnit = unitOpt) })
                        }
                        .padding(vertical = 8.dp)
                        .testTag("ruler_unit_${unitOpt.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = unitOpt.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Show Canvas Rulers & Safe Bleed Area",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Displays top/left measurement ticks and 5% print/export safe bleed guide",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = prefs.showCanvasRulersAndBleed,
                onCheckedChange = { show ->
                    onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(showCanvasRulersAndBleed = show) })
                },
                modifier = Modifier.testTag("switch_show_canvas_rulers_bleed")
            )
        }
    }

    CategoryResetButton(
        label = "Reset Canvas & Grid to Defaults",
        isDefault = prefs.isCanvasGridDefault(cfg.gridColumns, cfg.gridRows),
        testTag = "btn_reset_category_canvas_grid",
        onClick = { onIntent(WorkspaceIntent.ResetSettingsCategory(SettingsSubTab.CANVAS_GRID)) }
    )
}

@Composable
internal fun ExportAndHistorySettingsTab(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val prefs = state.studioPrefs
    var expandExportSection by remember { mutableStateOf(true) }
    var expandHistorySection by remember { mutableStateOf(true) }

    SettingsCategorySurfaceCard(
        title = "Default Export Pipeline",
        subtitle = "Format, Compression Quality, DPI Scale & Alpha Transparency",
        icon = Icons.Default.IosShare,
        expanded = expandExportSection,
        onToggle = { expandExportSection = !expandExportSection },
        testTag = "settings_section_export_defaults"
    ) {
        Text(
            text = "DEFAULT EXPORT FORMAT",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DefaultExportFormatOption.entries.forEach { fmt ->
                val isSelected = prefs.defaultExportFormat == fmt
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(defaultExportFormat = fmt) })
                        }
                        .padding(vertical = 8.dp)
                        .testTag("default_export_format_${fmt.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = fmt.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        PrecisionJogWheel(
            label = "Export Quality / Compression (%)",
            value = prefs.exportQualityPct.toFloat(),
            onValueChange = { q ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(exportQualityPct = q.toInt().coerceIn(60, 100)) })
            },
            valueRange = 60f..100f,
            step = 1f,
            unitSuffix = "%",
            testTag = "slider_default_export_quality",
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            text = "DEFAULT EXPORT SCALE / DPI MULTIPLIER",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold
        )
        ExportScaleOption.entries.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { scaleOpt ->
                    val isSelected = prefs.defaultExportScale == scaleOpt
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                            .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable {
                                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(defaultExportScale = scaleOpt) })
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .testTag("default_export_scale_${scaleOpt.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = scaleOpt.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) ZenithEmerald else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Include Transparent Background by Default",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Exports alpha channel for PNG, WebP, and SVG documents",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = prefs.includeTransparentBgDefault,
                onCheckedChange = { trans ->
                    onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(includeTransparentBgDefault = trans) })
                },
                modifier = Modifier.testTag("switch_export_transparent_default")
            )
        }
    }

    SettingsCategorySurfaceCard(
        title = "History Depth & Auto-Save",
        subtitle = "Undo Stack Allocation & Non-Blocking Background Persistence",
        icon = Icons.Default.History,
        expanded = expandHistorySection,
        onToggle = { expandHistorySection = !expandHistorySection },
        testTag = "settings_section_history_autosave"
    ) {
        val estRamMb = remember(prefs.maxUndoHistorySteps) {
            ((prefs.maxUndoHistorySteps * 0.35f).toInt()).coerceAtLeast(4)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "UNDO STACK MEMORY FOOTPRINT",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "~$estRamMb MB Delta Buffer",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        PrecisionJogWheel(
            label = "Maximum Undo History States",
            value = prefs.maxUndoHistorySteps.toFloat(),
            onValueChange = { steps ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(maxUndoHistorySteps = steps.toInt().coerceIn(15, 100)) })
            },
            valueRange = 15f..100f,
            step = 1f,
            unitSuffix = " steps",
            testTag = "slider_max_undo_history_steps",
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            text = "AUTO-SAVE INTERVAL",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AutoSaveIntervalOption.entries.forEach { intervalOpt ->
                val isSelected = prefs.autoSaveInterval == intervalOpt
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(autoSaveInterval = intervalOpt) })
                        }
                        .padding(vertical = 8.dp)
                        .testTag("autosave_interval_${intervalOpt.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = intervalOpt.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    CategoryResetButton(
        label = "Reset Export & History to Defaults",
        isDefault = prefs.isExportHistoryDefault(),
        testTag = "btn_reset_category_export_history",
        onClick = { onIntent(WorkspaceIntent.ResetSettingsCategory(SettingsSubTab.EXPORT_HISTORY)) }
    )
}

@Composable
internal fun PerformanceSettingsTab(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val hwProfile = DevicePerformanceProfile.currentProfile
    val prefs = state.studioPrefs
    var expandPerformanceSection by remember { mutableStateOf(true) }

    SettingsCategorySurfaceCard(
        title = "Performance & Memory",
        subtitle = "Low-End Optimization Mode, Anti-Aliasing & Cache Control",
        icon = Icons.Default.Speed,
        expanded = expandPerformanceSection,
        onToggle = { expandPerformanceSection = !expandPerformanceSection },
        testTag = "settings_section_performance"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(ObsidianBackground)
                .border(1.dp, if (state.isLowRamMode) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = hwProfile.tierBadge,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (state.isLowRamMode) ZenithEmerald else ElectricCyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "RAM: ${hwProfile.totalRamMb} MB • ${hwProfile.cpuCores} Cores • Undo Cap: ${if (state.isLowRamMode) 20 else prefs.maxUndoHistorySteps} steps",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            Text(
                text = "${hwProfile.estimatedFps} FPS",
                style = MaterialTheme.typography.labelMedium,
                color = ZenithEmerald,
                fontWeight = FontWeight.ExtraBold
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Low-End Device Mode (Calculator Mode)",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Auto-enabled on <6GB RAM & Helio G81: 360p shader scrub cap, 2-pass live drag blur, 540px locked glass proxy & strict bitmap.recycle()",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = state.isLowRamMode,
                onCheckedChange = { onIntent(WorkspaceIntent.ToggleLowRamMode) },
                modifier = Modifier.testTag("switch_low_end_optimization_mode")
            )
        }

        Text(
            text = "VECTOR & TEXT ANTI-ALIASING QUALITY",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AntiAliasingQuality.entries.forEach { aa ->
                val isSelected = prefs.antiAliasingQuality == aa
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(antiAliasingQuality = aa) })
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("aa_quality_${aa.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = aa.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Text(
            text = "TOUCH & STYLUS ROTATION SNAP INCREMENT",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RotationSnapIncrement.entries.forEach { rotSnap ->
                val isSelected = prefs.rotationSnapIncrement == rotSnap
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                        .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(rotationSnapIncrement = rotSnap) })
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("rotation_snap_${rotSnap.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = rotSnap.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Button(
            onClick = { onIntent(WorkspaceIntent.RunDeepCleanCache) },
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = ObsidianBackground,
                contentColor = CoralDanger
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .border(1.dp, CoralDanger.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                .testTag("btn_clear_app_cache")
        ) {
            Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Clear App Cache & Free Memory",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }

    CategoryResetButton(
        label = "Reset Performance to Defaults",
        isDefault = prefs.isPerformanceDefault(state.isLowRamMode),
        testTag = "btn_reset_category_performance",
        onClick = { onIntent(WorkspaceIntent.ResetSettingsCategory(SettingsSubTab.PERFORMANCE)) }
    )

    // Global "Reset All Settings" safeguard button at the bottom of the Performance tab
    Button(
        onClick = { onIntent(WorkspaceIntent.ResetAllStudioSettings) },
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = CoralDanger.copy(alpha = 0.14f),
            contentColor = CoralDanger
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .border(1.dp, CoralDanger, RoundedCornerShape(8.dp))
            .testTag("btn_reset_all_studio_settings")
    ) {
        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Reset All Settings to Factory Defaults",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
internal fun CategoryResetButton(
    label: String,
    isDefault: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    // State 7: Disabled State (aria-disabled / semantics disabled, opacity 0.45f when already matching factory defaults)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .alpha(if (isDefault) 0.45f else 1f)
            .clip(RoundedCornerShape(8.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
            .semantics {
                if (isDefault) disabled()
            }
            .clickable(enabled = !isDefault) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.RestartAlt,
            contentDescription = null,
            tint = if (isDefault) TextMuted else TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (isDefault) "$label (At Default)" else label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isDefault) TextMuted else TextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}
