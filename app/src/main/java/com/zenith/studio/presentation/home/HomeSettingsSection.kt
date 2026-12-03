package com.zenith.studio.presentation.home

import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.StudioThemePreset
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.SettingsSubTab
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private data class SettingsMenuCardSpec(
    val pageId: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val subTab: SettingsSubTab
)

private val SETTINGS_DRILLDOWN_MENU: List<SettingsMenuCardSpec> = listOf(
    SettingsMenuCardSpec(
        pageId = "theme_appearance",
        title = "Theme & Appearance",
        subtitle = "Studio themes & custom accent colors",
        icon = Icons.Default.Palette,
        subTab = SettingsSubTab.APPEARANCE
    ),
    SettingsMenuCardSpec(
        pageId = "workspace_layout",
        title = "Workspace & Layout",
        subtitle = "Tool dock, panel height & ibisPaint-style Time-Lapse Recorder",
        icon = Icons.Default.ViewSidebar,
        subTab = SettingsSubTab.APPEARANCE
    ),
    SettingsMenuCardSpec(
        pageId = "typography_fonts",
        title = "Typography & Custom Fonts",
        subtitle = "App UI font, interface scale & manage custom fonts",
        icon = Icons.Default.FontDownload,
        subTab = SettingsSubTab.APPEARANCE
    ),
    SettingsMenuCardSpec(
        pageId = "canvas_grid",
        title = "Canvas & Grid",
        subtitle = "Default grid columns, rows & checkerboard style",
        icon = Icons.Default.GridOn,
        subTab = SettingsSubTab.CANVAS_GRID
    ),
    SettingsMenuCardSpec(
        pageId = "export_history",
        title = "Export & History",
        subtitle = "Default export format, quality & undo steps",
        icon = Icons.Default.History,
        subTab = SettingsSubTab.EXPORT_HISTORY
    ),
    SettingsMenuCardSpec(
        pageId = "performance_memory",
        title = "Performance & Memory",
        subtitle = "Low-end calculator mode & cache manager",
        icon = Icons.Default.Speed,
        subTab = SettingsSubTab.PERFORMANCE
    )
)

@Composable
fun HomeSettingsSection(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeSettingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    var isCustomColorPickerOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = activeSettingsPage != null) {
        activeSettingsPage = null
    }

    val customAccentChoices = listOf(
        0xFF10B981L, 0xFFA3E635L, 0xFF00E5FFL, 0xFF7AA2F7L,
        0xFFCBA6F7L, 0xFFFCEE0AL, 0xFFFF2A85L, 0xFFF59E0BL
    )
    val customSurfaceChoices = listOf(
        0xFF141A24L, 0xFF181B20L, 0xFF0D0F12L, 0xFF24283BL,
        0xFF221F22L, 0xFF3B4252L, 0xFFFFFFFFL, 0xFFEBE6DCL
    )

    if (isCustomColorPickerOpen) {
        val currentPalette = StudioThemeManager.paletteForPreset(state.themePreset)
        val initialPrimary = state.customPrimaryColorArgb
            ?: (0xFF000000L or (currentPalette.primaryAccent.value shr 32).toLong() and 0xFFFFFFFFL)
        val initialSurface = state.customSurfaceColorArgb
            ?: (0xFF000000L or (currentPalette.cardSurface.value shr 32).toLong() and 0xFFFFFFFFL)
        CustomThemeColorPickerModal(
            initialAccentArgb = initialPrimary,
            initialSurfaceArgb = initialSurface,
            onApply = { newAccent, newSurface ->
                onIntent(
                    WorkspaceIntent.SelectStudioTheme(
                        preset = state.themePreset,
                        customPrimaryArgb = newAccent,
                        customSurfaceArgb = newSurface
                    )
                )
                isCustomColorPickerOpen = false
            },
            onDismiss = { isCustomColorPickerOpen = false }
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_settings_root"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activeSettingsPage == null) {
            // Root Settings Menu: 6 lightweight horizontal navigation cards (opens in <0.5ms with zero font I/O)
            SETTINGS_DRILLDOWN_MENU.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.SelectSettingsSubTab(item.subTab))
                            activeSettingsPage = item.pageId
                        }
                        .padding(horizontal = 16.dp)
                        .testTag("settings_nav_card_${item.pageId}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ZenithEmerald.copy(alpha = 0.14f))
                                .border(1.dp, ZenithEmerald.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = ZenithEmerald,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open ${item.title}",
                        tint = ZenithEmerald,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        } else {
            val activeSpec = SETTINGS_DRILLDOWN_MENU.firstOrNull { it.pageId == activeSettingsPage }
            // Sticky Top Header Row with <- Back button and Sub-Page Title
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("settings_subpage_header"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSurfaceElevated)
                        .border(1.dp, ZenithEmerald.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .clickable { activeSettingsPage = null }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("btn_settings_subpage_back"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Settings Menu",
                        tint = ZenithEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Back",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeSpec?.title ?: "Settings",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activeSpec != null) {
                        Text(
                            text = activeSpec.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            when (activeSettingsPage) {
                "theme_appearance" -> {
                    SettingsCategorySurfaceCard(
                        title = "Theme & Appearance",
                        subtitle = "Studio Themes & Custom Accent",
                        icon = Icons.Default.Palette,
                        expanded = true,
                        onToggle = {},
                        testTag = "settings_section_theme"
                    ) {
                        StudioThemePreset.entries.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { preset ->
                                    val isSel = state.themePreset == preset
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSel) CardSurfaceElevated else ObsidianBackground)
                                            .border(if (isSel) 1.5.dp else 1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                            .clickable { onIntent(WorkspaceIntent.SelectStudioTheme(preset)) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("theme_card_${preset.id}"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = preset.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(preset.dotPrimary).border(1.dp, HairlineBorder, CircleShape))
                                            Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(preset.dotSecondary).border(1.dp, HairlineBorder, CircleShape))
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "CUSTOM ACCENT & SURFACE OVERRIDE",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                            if (state.customPrimaryColorArgb != null || state.customSurfaceColorArgb != null) {
                                Text(
                                    text = "Reset Custom",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CoralDanger,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { onIntent(WorkspaceIntent.SelectStudioTheme(state.themePreset, resetCustom = true)) }
                                        .padding(vertical = 4.dp, horizontal = 4.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(CardSurfaceElevated)
                                    .border(1.dp, ZenithEmerald, RoundedCornerShape(18.dp))
                                    .clickable { isCustomColorPickerOpen = true }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("btn_open_custom_theme_picker"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Custom Color", tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Custom",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            customAccentChoices.forEach { col ->
                                val isSel = state.customPrimaryColorArgb == col
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(col.toInt()))
                                        .border(if (isSel) 2.dp else 1.dp, if (isSel) ActiveBorderWhite else HairlineBorder, CircleShape)
                                        .clickable { onIntent(WorkspaceIntent.SelectStudioTheme(state.themePreset, customPrimaryArgb = col)) }
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            customSurfaceChoices.forEach { surf ->
                                val isSel = state.customSurfaceColorArgb == surf
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(surf.toInt()))
                                        .border(if (isSel) 2.dp else 1.dp, if (isSel) ActiveBorderWhite else HairlineBorder, RoundedCornerShape(6.dp))
                                        .clickable { onIntent(WorkspaceIntent.SelectStudioTheme(state.themePreset, customSurfaceArgb = surf)) }
                                )
                            }
                        }
                    }

                    UiChromeAndGeometryStudioCard(
                        state = state,
                        onIntent = onIntent
                    )

                    val isAppearanceAtDefault = state.studioPrefs.isAppearanceDefault(
                        themePreset = state.themePreset,
                        customPrimaryArgb = state.customPrimaryColorArgb,
                        customSurfaceArgb = state.customSurfaceColorArgb,
                        isToolDockOnRight = state.isToolDockOnRight,
                        bottomPanelHeightPct = state.bottomPanelHeightPct
                    )
                    CategoryResetButton(
                        label = "Reset Appearance to Defaults",
                        isDefault = isAppearanceAtDefault,
                        testTag = "btn_reset_category_appearance",
                        onClick = { onIntent(WorkspaceIntent.ResetSettingsCategory(SettingsSubTab.APPEARANCE)) }
                    )
                }


                "workspace_layout" -> {
                    SettingsCategorySurfaceCard(
                        title = "Workspace & Layout",
                        subtitle = "Dock Position & Bottom Panel Height Limit",
                        icon = Icons.Default.ViewSidebar,
                        expanded = true,
                        onToggle = {},
                        testTag = "settings_section_workspace"
                    ) {
                        Text(
                            text = "DOCK POSITION",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(false to "Left Side", true to "Right Side").forEach { (onRight, label) ->
                                val isSel = state.isToolDockOnRight == onRight
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSel) ZenithEmerald.copy(alpha = 0.15f) else ObsidianBackground)
                                        .border(if (isSel) 1.5.dp else 1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                        .clickable { onIntent(WorkspaceIntent.SetToolDockSide(onRight)) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isSel) ZenithEmerald else TextSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        val pct = state.bottomPanelHeightPct.coerceIn(25, 65)
                        PrecisionJogWheel(
                            label = "Bottom Sheet Height Limit (%)",
                            value = pct.toFloat(),
                            onValueChange = { onIntent(WorkspaceIntent.UpdateBottomPanelHeightLimit(it.toInt())) },
                            valueRange = 25f..65f,
                            step = 1f,
                            unitSuffix = "%",
                            accentColor = ZenithEmerald,
                            testTag = "slider_bottom_panel_height_pct",
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                32 to "Compact (32%)",
                                38 to "Balanced (38%)",
                                50 to "Tall (50%)"
                            ).forEach { (presetPct, label) ->
                                val isSelected = pct == presetPct
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) ZenithEmerald else ObsidianBackground)
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) ZenithEmerald else HairlineBorder,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { onIntent(WorkspaceIntent.UpdateBottomPanelHeightLimit(presetPct)) }
                                        .padding(vertical = 8.dp)
                                        .testTag("chip_panel_height_$presetPct"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) ObsidianBackground else TextSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // Module 3: ibisPaint X-Style Zero-Lag Event-Sourced Time-Lapse & UI Tutorial Recorder
                    SettingsCategorySurfaceCard(
                        title = "Time-Lapse & Process Recorder (ibisPaint Style)",
                        subtitle = "Zero-lag event-sourced process logging & UI tutorial replay",
                        icon = Icons.Default.History,
                        expanded = true,
                        onToggle = {},
                        testTag = "settings_section_timelapse_recorder"
                    ) {
                        SettingsSwitchRow(
                            title = "Enable Process Recording",
                            subtitle = "Logs lightweight creation steps in the background with 0ms drawing lag",
                            checked = state.studioPrefs.enableProcessRecording,
                            testTag = "switch_enable_process_recording",
                            onCheckedChange = { checked ->
                                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(enableProcessRecording = checked) })
                            }
                        )

                        Text(
                            text = "DEFAULT REPLAY VIEW MODE",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Choose whether 'Play Time-Lapse' in Previous Projects defaults to clean artwork or full tutorial HUD with active tools & parameter badges:",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                false to ("Canvas Only (Clean Artwork)" to "Replays only the pure artwork construction without any UI chrome"),
                                true to ("Full Studio UI + Tools & Parameters (Tutorial Mode)" to "Overlays active tool, inspector sheet & live parameter adjustments for tutorials")
                            ).forEach { (isTutorial, titleAndDesc) ->
                                val (modeTitle, modeDesc) = titleAndDesc
                                val isSel = state.studioPrefs.defaultTimeLapseTutorialMode == isTutorial
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSel) ZenithEmerald.copy(alpha = 0.14f) else ObsidianBackground)
                                        .border(
                                            width = if (isSel) 1.5.dp else 1.dp,
                                            color = if (isSel) ZenithEmerald else HairlineBorder,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(defaultTimeLapseTutorialMode = isTutorial) })
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag(if (isTutorial) "chip_timelapse_mode_tutorial" else "chip_timelapse_mode_canvas"),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = modeTitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isSel) ZenithEmerald else TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = modeDesc,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                "typography_fonts" -> {
                    TypographyAndCustomFontsCard(
                        state = state,
                        onIntent = onIntent
                    )
                }

                "canvas_grid" -> {
                    CanvasAndGridSettingsTab(
                        state = state,
                        onIntent = onIntent
                    )
                }

                "export_history" -> {
                    ExportAndHistorySettingsTab(
                        state = state,
                        onIntent = onIntent
                    )
                }

                "performance_memory" -> {
                    PerformanceSettingsTab(
                        state = state,
                        onIntent = onIntent
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomThemeColorPickerModal(
    initialAccentArgb: Long,
    initialSurfaceArgb: Long,
    onApply: (Long, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var editingSurface by remember { mutableStateOf(false) }
    var accentArgb by remember { mutableStateOf(0xFF000000L or (initialAccentArgb and 0xFFFFFFL)) }
    var surfaceArgb by remember { mutableStateOf(0xFF000000L or (initialSurfaceArgb and 0xFFFFFFL)) }

    val activeArgb = if (editingSurface) surfaceArgb else accentArgb
    val hsv = remember(activeArgb, editingSurface) {
        FloatArray(3).also { AndroidColor.colorToHSV(activeArgb.toInt(), it) }
    }
    var hue by remember(editingSurface) { mutableFloatStateOf(hsv[0]) }
    var sat by remember(editingSurface) { mutableFloatStateOf(hsv[1]) }
    var value by remember(editingSurface) { mutableFloatStateOf(hsv[2]) }
    var hexText by remember(activeArgb) {
        mutableStateOf(String.format("#%06X", (0xFFFFFFL and activeArgb).toInt()))
    }

    fun updateFromHsv(h: Float, s: Float, v: Float) {
        hue = h.coerceIn(0f, 360f)
        sat = s.coerceIn(0f, 1f)
        value = v.coerceIn(0f, 1f)
        val colorInt = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
        val newArgb = 0xFF000000L or (colorInt.toLong() and 0xFFFFFFL)
        if (editingSurface) surfaceArgb = newArgb else accentArgb = newArgb
        hexText = String.format("#%06X", (0xFFFFFFL and newArgb).toInt())
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
                .testTag("custom_theme_color_modal"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Custom Accent & Surface Studio",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "Primary Accent", true to "Panel Surface Tint").forEach { (isSurf, label) ->
                    val sel = editingSurface == isSurf
                    val swatchColor = Color((if (isSurf) surfaceArgb else accentArgb).toInt())
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) CardSurfaceElevated else ObsidianBackground)
                            .border(if (sel) 1.5.dp else 1.dp, if (sel) ActiveBorderWhite else HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable { editingSurface = isSurf }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag(if (isSurf) "tab_custom_surface_tint" else "tab_custom_primary_accent"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(swatchColor).border(1.dp, HairlineBorder, CircleShape))
                        Text(label, style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }

            HsvRingAndSquarePicker(
                hue = hue,
                saturation = sat,
                brightness = value,
                onHsvChange = { h, s, v -> updateFromHsv(h, s, v) }
            )

            OutlinedTextField(
                value = hexText,
                onValueChange = { raw ->
                    hexText = raw
                    val clean = raw.removePrefix("#").trim()
                    if (clean.length == 6) {
                        clean.toLongOrNull(16)?.let { parsed ->
                            val full = 0xFF000000L or parsed
                            if (editingSurface) surfaceArgb = full else accentArgb = full
                            val outHsv = FloatArray(3)
                            AndroidColor.colorToHSV(full.toInt(), outHsv)
                            hue = outHsv[0]; sat = outHsv[1]; value = outHsv[2]
                        }
                    }
                },
                label = { Text(if (editingSurface) "Surface HEX (#RRGGBB)" else "Accent HEX (#RRGGBB)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("input_custom_theme_hex")
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianBackground, contentColor = TextSecondary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onApply(accentArgb, surfaceArgb) },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(accentArgb.toInt()), contentColor = ObsidianBackground),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_apply_custom_theme_colors")
                ) {
                    Text("Apply Colors", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun HsvRingAndSquarePicker(
    hue: Float,
    saturation: Float,
    brightness: Float,
    onHsvChange: (Float, Float, Float) -> Unit
) {
    val hueColors = remember {
        listOf(
            Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
        )
    }
    Box(
        modifier = Modifier.size(176.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(176.dp)
                .pointerInput(hue, saturation, brightness) {
                    fun handleTouch(pos: Offset) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerR = size.width / 2f
                        val ringWidth = 22.dp.toPx()
                        val innerR = outerR - ringWidth
                        val dx = pos.x - cx
                        val dy = pos.y - cy
                        val dist = hypot(dx, dy)
                        val halfBox = innerR * 0.64f
                        if (dist >= innerR - 8f) {
                            val angle = ((atan2(dy, dx) * 180f / PI.toFloat()) + 360f) % 360f
                            onHsvChange(angle, saturation, brightness)
                        } else {
                            val ns = ((dx + halfBox) / (halfBox * 2f)).coerceIn(0f, 1f)
                            val nv = (1f - ((dy + halfBox) / (halfBox * 2f))).coerceIn(0f, 1f)
                            onHsvChange(hue, ns, nv)
                        }
                    }
                    detectTapGestures { handleTouch(it) }
                }
                .pointerInput(hue, saturation, brightness) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerR = size.width / 2f
                        val ringWidth = 22.dp.toPx()
                        val innerR = outerR - ringWidth
                        val dx = change.position.x - cx
                        val dy = change.position.y - cy
                        val dist = hypot(dx, dy)
                        val halfBox = innerR * 0.64f
                        if (dist >= innerR - 8f) {
                            val angle = ((atan2(dy, dx) * 180f / PI.toFloat()) + 360f) % 360f
                            onHsvChange(angle, saturation, brightness)
                        } else {
                            val ns = ((dx + halfBox) / (halfBox * 2f)).coerceIn(0f, 1f)
                            val nv = (1f - ((dy + halfBox) / (halfBox * 2f))).coerceIn(0f, 1f)
                            onHsvChange(hue, ns, nv)
                        }
                    }
                }
        ) {
            val strokePx = 18.dp.toPx()
            val radius = (size.minDimension - strokePx) / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(
                brush = Brush.sweepGradient(hueColors, center),
                radius = radius,
                center = center,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            val rad = hue * (PI.toFloat() / 180f)
            val thumbRing = Offset(center.x + cos(rad) * radius, center.y + sin(rad) * radius)
            drawCircle(Color.White, radius = 8.dp.toPx(), center = thumbRing, style = Stroke(width = 2.5.dp.toPx()))

            val innerR = radius - strokePx / 2f
            val halfBox = innerR * 0.64f
            val topLeft = Offset(center.x - halfBox, center.y - halfBox)
            val boxSize = Size(halfBox * 2f, halfBox * 2f)
            val pureHueColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.White, pureHueColor),
                    startX = topLeft.x,
                    endX = topLeft.x + boxSize.width
                ),
                topLeft = topLeft,
                size = boxSize
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = topLeft.y,
                    endY = topLeft.y + boxSize.height
                ),
                topLeft = topLeft,
                size = boxSize
            )
            val svThumb = Offset(
                topLeft.x + saturation * boxSize.width,
                topLeft.y + (1f - brightness) * boxSize.height
            )
            drawCircle(Color.White, radius = 6.dp.toPx(), center = svThumb, style = Stroke(width = 2.dp.toPx()))
        }
    }
}

@Composable
internal fun SettingsCategorySurfaceCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(16.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggle),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(imageVector = icon, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }
            Text(
                text = if (expanded) "▼" else "▶",
                style = MaterialTheme.typography.labelMedium,
                color = ZenithEmerald,
                fontWeight = FontWeight.Bold
            )
        }
        if (expanded) {
            content()
        }
    }
}

@Composable
internal fun UiChromeAndGeometryStudioCard(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val prefs = state.studioPrefs
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp

    SettingsCategorySurfaceCard(
        title = "UI Chrome, Borders & Bar Geometry Studio",
        subtitle = "Border removal/thickness, button/card radius, Top/Bottom/Sidebar dimensions & icon scaling",
        icon = Icons.Default.DashboardCustomize,
        expanded = true,
        onToggle = {},
        testTag = "settings_ui_chrome_geometry_card"
    ) {
        // 1. UI Borders & Surface Framing
        Text(
            text = "1. UI BORDERS & SURFACE FRAMING",
            style = MaterialTheme.typography.labelSmall,
            color = ZenithEmerald,
            fontWeight = FontWeight.ExtraBold
        )
        SettingsSwitchRow(
            title = "Show UI Borders",
            subtitle = "Turn OFF for a sleek, borderless floating studio UI",
            checked = prefs.showUiBorders,
            testTag = "switch_show_ui_borders",
            onCheckedChange = { checked ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(showUiBorders = checked) })
            }
        )
        PrecisionJogWheel(
            label = "UI Border Thickness (px)",
            value = prefs.uiBorderThicknessPx,
            onValueChange = { v ->
                val snapped = (kotlin.math.round(v * 2f) / 2f).coerceIn(0f, 3f)
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(uiBorderThicknessPx = snapped) })
            },
            valueRange = 0f..3f,
            step = 0.5f,
            unitSuffix = "px",
            accentColor = ZenithEmerald,
            testTag = "slider_ui_border_thickness",
            modifier = Modifier.fillMaxWidth()
        )
        PrecisionJogWheel(
            label = "UI Border Opacity (%)",
            value = prefs.uiBorderOpacityPct.toFloat(),
            onValueChange = { v ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(uiBorderOpacityPct = v.toInt().coerceIn(0, 100)) })
            },
            valueRange = 0f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ElectricCyan,
            testTag = "slider_ui_border_opacity",
            modifier = Modifier.fillMaxWidth()
        )

        // 2. Global Corner Radius Customization
        Text(
            text = "2. GLOBAL CORNER RADIUS CUSTOMIZATION",
            style = MaterialTheme.typography.labelSmall,
            color = ZenithEmerald,
            fontWeight = FontWeight.ExtraBold
        )
        PrecisionJogWheel(
            label = "Button & Pill Corner Radius (px)",
            value = prefs.uiButtonCornerRadiusPx.toFloat(),
            onValueChange = { v ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(uiButtonCornerRadiusPx = v.toInt().coerceIn(0, 24)) })
            },
            valueRange = 0f..24f,
            step = 1f,
            unitSuffix = "px",
            accentColor = ZenithEmerald,
            testTag = "slider_ui_button_corner_radius",
            modifier = Modifier.fillMaxWidth()
        )
        PrecisionJogWheel(
            label = "Panel, Card & Floating Window Radius (px)",
            value = prefs.uiCardCornerRadiusPx.toFloat(),
            onValueChange = { v ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(uiCardCornerRadiusPx = v.toInt().coerceIn(0, 32)) })
            },
            valueRange = 0f..32f,
            step = 1f,
            unitSuffix = "px",
            accentColor = ElectricCyan,
            testTag = "slider_ui_card_corner_radius",
            modifier = Modifier.fillMaxWidth()
        )

        // 3. Workspace Bar Width & Height Sliders
        Text(
            text = "3. WORKSPACE BAR WIDTH & HEIGHT",
            style = MaterialTheme.typography.labelSmall,
            color = ZenithEmerald,
            fontWeight = FontWeight.ExtraBold
        )
        PrecisionJogWheel(
            label = "Sidebar Tool Dock Width (px)",
            value = prefs.uiSidebarWidthPx.toFloat(),
            onValueChange = { v ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(uiSidebarWidthPx = v.toInt().coerceIn(42, 84)) })
            },
            valueRange = 42f..84f,
            step = 1f,
            unitSuffix = "px",
            accentColor = ZenithEmerald,
            testTag = "slider_ui_sidebar_width",
            modifier = Modifier.fillMaxWidth()
        )
        PrecisionJogWheel(
            label = "Top Header Bar Height (px)",
            value = prefs.uiTopBarHeightPx.toFloat(),
            onValueChange = { v ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(uiTopBarHeightPx = v.toInt().coerceIn(38, 68)) })
            },
            valueRange = 38f..68f,
            step = 1f,
            unitSuffix = "px",
            accentColor = ElectricCyan,
            testTag = "slider_ui_top_bar_height",
            modifier = Modifier.fillMaxWidth()
        )
        PrecisionJogWheel(
            label = "Bottom Inspector Bar Height (px)",
            value = prefs.uiBottomBarHeightPx.toFloat(),
            onValueChange = { v ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(uiBottomBarHeightPx = v.toInt().coerceIn(38, 72)) })
            },
            valueRange = 38f..72f,
            step = 1f,
            unitSuffix = "px",
            accentColor = ZenithEmerald,
            testTag = "slider_ui_bottom_bar_height",
            modifier = Modifier.fillMaxWidth()
        )

        // 4. Simultaneous Icon & Label Scaling
        Text(
            text = "4. SIMULTANEOUS ICON & LABEL SCALING",
            style = MaterialTheme.typography.labelSmall,
            color = ZenithEmerald,
            fontWeight = FontWeight.ExtraBold
        )
        PrecisionJogWheel(
            label = "Toolbar Icon Size (px)",
            value = prefs.uiToolbarIconSizePx.toFloat(),
            onValueChange = { v ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(uiToolbarIconSizePx = v.toInt().coerceIn(12, 26)) })
            },
            valueRange = 12f..26f,
            step = 1f,
            unitSuffix = "px",
            accentColor = ElectricCyan,
            testTag = "slider_ui_toolbar_icon_size",
            modifier = Modifier.fillMaxWidth()
        )
        SettingsSwitchRow(
            title = "Show Sidebar Tool Labels",
            subtitle = "Display tool names below icons in the sidebar dock",
            checked = prefs.showSidebarToolLabels,
            testTag = "switch_show_sidebar_labels",
            onCheckedChange = { checked ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(showSidebarToolLabels = checked) })
            }
        )
        PrecisionJogWheel(
            label = "Label Font Scale (%)",
            value = prefs.sidebarLabelFontScalePct.toFloat(),
            onValueChange = { v ->
                onIntent(WorkspaceIntent.UpdateStudioPreferences { it.copy(sidebarLabelFontScalePct = v.toInt().coerceIn(75, 120)) })
            },
            valueRange = 75f..120f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ZenithEmerald,
            testTag = "slider_sidebar_label_font_scale",
            modifier = Modifier.fillMaxWidth()
        )

        // Live Mini-Preview Pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cardRadius))
                .background(ObsidianBackground)
                .let { if (borderW > 0.dp) it.border(borderW, HairlineBorder, RoundedCornerShape(cardRadius)) else it }
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Live Chrome Preview • Border ${if (prefs.showUiBorders) "${prefs.uiBorderThicknessPx}px (${prefs.uiBorderOpacityPct}%)" else "Hidden"}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(prefs.uiButtonCornerRadiusPx.dp))
                    .background(ZenithEmerald)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Radius ${prefs.uiButtonCornerRadiusPx}px",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianBackground,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBackground)
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        com.zenith.studio.presentation.workspace.components.ThemedSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}


