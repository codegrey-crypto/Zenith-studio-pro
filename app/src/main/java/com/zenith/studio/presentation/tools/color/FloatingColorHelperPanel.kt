package com.zenith.studio.presentation.tools.color

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.ActiveBorderWhite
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
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.components.FloatingStudioWindow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

private enum class ColorHelperTab(val label: String) {
    HARMONY("Harmony"),
    CONTRAST("Contrast"),
    PALETTES("Palettes"),
    SAVED("Saved")
}

private val STUDIO_PALETTES: List<Pair<String, List<Long>>> = listOf(
    "Material Vibrant" to listOf(
        0xFFF43F5EL, 0xFFF97316L, 0xFFEAB308L, 0xFF22C55EL,
        0xFF06B6D4L, 0xFF3B82F6L, 0xFF8B5CF6L, 0xFFEC4899L
    ),
    "Tailwind Slate & Sky" to listOf(
        0xFF0F172AL, 0xFF1E293BL, 0xFF334155L, 0xFF64748BL,
        0xFF94A3B8L, 0xFF38BDF8L, 0xFF0EA5E9L, 0xFFF8FAFCL
    ),
    "Cyberpunk & Synth" to listOf(
        0xFF00F5D4L, 0xFF00BBF9L, 0xFFFEE440L, 0xFFF15BB5L,
        0xFF9B5DE5L, 0xFFFF0055L, 0xFF0B090AL, 0xFF161A1DL
    ),
    "Editorial & Luxury" to listOf(
        0xFFD4AF37L, 0xFFC5A059L, 0xFF8D6E63L, 0xFF263238L,
        0xFFECEFF1L, 0xFF1B4332L, 0xFF52B788L, 0xFF111827L
    )
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FloatingColorHelperPanel(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = state.isColorHelperPanelOpen,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        var activeTab by remember { mutableStateOf(ColorHelperTab.HARMONY) }
        var selectedRule by remember { mutableStateOf(com.zenith.studio.domain.color.ColorMath.HarmonyRule.TRIADIC) }
        var colorBlindMode by remember { mutableStateOf(com.zenith.studio.domain.color.ColorMath.ColorBlindnessMode.NONE) }
        var applyToStroke by remember { mutableStateOf(false) }

        val transientGesture = com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState.current
        val palette = com.example.ui.theme.StudioThemeManager.currentPalette
        val themeAccent = palette.primaryAccent
        val activeLayer = state.document.activeLayer
        val activeArtboard = state.document.activeArtboard
        val liveTransientColor = if (transientGesture != null &&
            transientGesture.colorTick >= 0 &&
            activeLayer != null &&
            transientGesture.inspectorLayerId == activeLayer.id
        ) {
            transientGesture.liveFillColorArgb
        } else null

        val currentArgb = liveTransientColor ?: activeLayer?.fill?.let { fill ->
            if (fill.mode == FillMode.GRADIENT && fill.stops.isNotEmpty()) {
                val idx = fill.selectedStopIndex.coerceIn(0, fill.stops.lastIndex)
                fill.stops[idx].colorArgb
            } else {
                fill.solidColorArgb
            }
        } ?: 0xFF00E676L

        val haptics = LocalHapticFeedback.current

        fun applyColorSwatch(colorArgb: Long) {
            val fullArgb = 0xFF000000L or (colorArgb and 0x00FFFFFFL)
            transientGesture?.clear()
            if (applyToStroke && activeLayer != null) {
                val existingBorder = activeLayer.borderShadows.firstOrNull()
                if (existingBorder != null) {
                    onIntent(
                        WorkspaceIntent.UpdateBorderShadowFx(
                            existingBorder.copy(
                                enabled = true,
                                strokeEnabled = true,
                                strokeColorArgb = fullArgb
                            )
                        )
                    )
                } else {
                    onIntent(WorkspaceIntent.AddBorderItem)
                }
            } else if (activeLayer?.fill?.mode == FillMode.GRADIENT) {
                val idx = activeLayer.fill.selectedStopIndex.coerceIn(0, (activeLayer.fill.stops.size - 1).coerceAtLeast(0))
                onIntent(WorkspaceIntent.UpdateFillStyle(selectedStopIdx = idx, stopColorArgb = fullArgb))
            } else {
                onIntent(WorkspaceIntent.UpdateFillStyle(mode = FillMode.SOLID, solidColorArgb = fullArgb))
            }
        }

        FloatingStudioWindow(
            title = "COLOR HELPER",
            icon = Icons.Default.Palette,
            onClose = { onIntent(WorkspaceIntent.SetColorHelperPanelOpen(false)) },
            accentColor = ElectricCyan,
            panelWidth = 280.dp,
            initialXFraction = 0.08f,
            initialYFraction = 0.14f,
            contentPadding = PaddingValues(8.dp),
            testTagPrefix = "color_helper",
            containerTestTag = "floating_color_helper_panel",
            closeButtonTestTag = "btn_close_color_helper"
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                    // Apply Target Toggle (Fill vs Stroke) + Save Swatch (+)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(currentArgb.toInt()))
                                    .border(1.5.dp, ActiveBorderWhite, CircleShape)
                            )
                            Text(
                                text = String.format("#%06X", (currentArgb and 0xFFFFFFL)),
                                fontSize = 11.sp,
                                color = TextPrimary,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(false to "Fill", true to "Stroke").forEach { (isStroke, label) ->
                                val active = applyToStroke == isStroke
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) ZenithEmerald else CardSurface)
                                        .border(1.dp, if (active) ZenithEmerald else HairlineBorder, RoundedCornerShape(6.dp))
                                        .clickable { applyToStroke = isStroke }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 9.5.sp,
                                        color = if (active) ObsidianBackground else TextSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(CardSurface)
                                    .border(1.dp, ZenithEmerald, RoundedCornerShape(6.dp))
                                    .clickable { onIntent(WorkspaceIntent.AddCustomSwatch(currentArgb)) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Save Swatch", tint = ZenithEmerald, modifier = Modifier.size(13.dp))
                            }
                        }
                    }

                    // 4 Switchable Tabs: Harmony | Contrast | Extract | Saved
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ColorHelperTab.entries.forEach { tab ->
                            val isSel = activeTab == tab
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (isSel) ElectricCyan else CardSurface)
                                    .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(7.dp))
                                    .clickable { activeTab = tab }
                                    .testTag("color_helper_tab_${tab.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.label,
                                    fontSize = 10.sp,
                                    color = if (isSel) ObsidianBackground else TextSecondary,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    when (activeTab) {
                        ColorHelperTab.HARMONY -> {
                            // All 10 OKLCH Harmony Rules (delphi.tools-inspired)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                com.zenith.studio.domain.color.ColorMath.HarmonyRule.entries.forEach { rule ->
                                    val isSel = selectedRule == rule
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isSel) themeAccent else ObsidianBackground)
                                            .border(1.dp, if (isSel) themeAccent else HairlineBorder, RoundedCornerShape(6.dp))
                                            .clickable { selectedRule = rule }
                                            .padding(horizontal = 7.dp, vertical = 4.dp)
                                            .testTag("harmony_rule_${rule.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = rule.label,
                                            fontSize = 9.5.sp,
                                            color = if (isSel) ObsidianBackground else TextSecondary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            val generatedChords = remember(currentArgb, selectedRule) {
                                com.zenith.studio.domain.color.ColorMath.generateHarmony(currentArgb, selectedRule)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                generatedChords.forEach { chordArgb ->
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(CardSurface)
                                            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                                            .clickable { applyColorSwatch(chordArgb) }
                                            .padding(vertical = 5.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(Color(chordArgb.toInt()))
                                                .border(1.dp, ActiveBorderWhite, CircleShape)
                                        )
                                        Text(
                                            text = com.zenith.studio.domain.color.ColorMath.formatHex(chordArgb),
                                            fontSize = 7.5.sp,
                                            color = TextSecondary,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(CardSurface)
                                    .border(1.dp, themeAccent, RoundedCornerShape(7.dp))
                                    .clickable {
                                        generatedChords.forEach { onIntent(WorkspaceIntent.AddCustomSwatch(it)) }
                                        onIntent(
                                            WorkspaceIntent.AddCustomPaletteSection(
                                                name = "${selectedRule.label} Harmony",
                                                colorsArgb = generatedChords
                                            )
                                        )
                                        onIntent(WorkspaceIntent.ShowStatusMessage("Saved ${generatedChords.size} '${selectedRule.label}' swatches"))
                                    }
                                    .testTag("btn_save_harmony_palette_section"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "+ Save All to Swatches",
                                    fontSize = 10.sp,
                                    color = themeAccent,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        ColorHelperTab.CONTRAST -> {
                            var swappedContrast by remember { mutableStateOf(false) }
                            val rawFgArgb = currentArgb
                            val rawBgArgb = activeArtboard.backgroundColorArgb
                            val fgArgb = if (swappedContrast) rawBgArgb else rawFgArgb
                            val bgArgb = if (swappedContrast) rawFgArgb else rawBgArgb

                            val simFgArgb = remember(fgArgb, colorBlindMode) {
                                com.zenith.studio.domain.color.ColorMath.simulateColorBlindness(fgArgb, colorBlindMode)
                            }
                            val simBgArgb = remember(bgArgb, colorBlindMode) {
                                com.zenith.studio.domain.color.ColorMath.simulateColorBlindness(bgArgb, colorBlindMode)
                            }
                            val wcag = remember(simFgArgb, simBgArgb) {
                                com.zenith.studio.domain.color.ColorMath.evaluateWcag(simFgArgb, simBgArgb)
                            }
                            val statusColor = when {
                                wcag.aaaNormal -> themeAccent
                                wcag.aaNormal -> ElectricCyan
                                wcag.aaLarge -> com.example.ui.theme.AmberHandleGold
                                else -> CoralDanger
                            }

                            // Color-Blindness Vision Preview Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                com.zenith.studio.domain.color.ColorMath.ColorBlindnessMode.entries.forEach { mode ->
                                    val isSel = colorBlindMode == mode
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isSel) themeAccent else ObsidianBackground)
                                            .border(1.dp, if (isSel) themeAccent else HairlineBorder, RoundedCornerShape(6.dp))
                                            .clickable { colorBlindMode = mode }
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                            .testTag("cb_mode_${mode.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = mode.shortLabel,
                                            fontSize = 8.5.sp,
                                            color = if (isSel) ObsidianBackground else TextSecondary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(simBgArgb.toInt()))
                                    .border(1.dp, statusColor, RoundedCornerShape(10.dp))
                                    .padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Headline Preview",
                                        fontSize = 13.sp,
                                        color = Color(simFgArgb.toInt()),
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(ObsidianBackground.copy(alpha = 0.72f))
                                            .border(1.dp, ActiveBorderWhite.copy(alpha = 0.5f), RoundedCornerShape(5.dp))
                                            .clickable { swappedContrast = !swappedContrast }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .testTag("btn_swap_contrast_colors")
                                    ) {
                                        Text(
                                            text = "⇄ Swap",
                                            fontSize = 8.5.sp,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Text(
                                    text = "${com.zenith.studio.domain.color.ColorMath.formatHex(fgArgb)} on ${com.zenith.studio.domain.color.ColorMath.formatHex(bgArgb)} (${colorBlindMode.shortLabel})",
                                    fontSize = 9.5.sp,
                                    color = Color(simFgArgb.toInt()),
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CardSurface)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = String.format(java.util.Locale.US, "%.2f : 1", wcag.ratio),
                                        fontSize = 15.sp,
                                        color = statusColor,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text("WCAG 2.1 • ${wcag.gradeLabel}", fontSize = 8.5.sp, color = TextMuted)
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Normal: AA ${if (wcag.aaNormal) "PASS" else "FAIL"} • AAA ${if (wcag.aaaNormal) "PASS" else "FAIL"}",
                                        fontSize = 8.5.sp,
                                        color = if (wcag.aaNormal) themeAccent else CoralDanger,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Large: AA ${if (wcag.aaLarge) "PASS" else "FAIL"} • AAA ${if (wcag.aaaLarge) "PASS" else "FAIL"}",
                                        fontSize = 8.5.sp,
                                        color = if (wcag.aaLarge) ElectricCyan else CoralDanger,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = {
                                        val fixed = com.zenith.studio.domain.color.ColorMath.autoFixContrast(fgArgb, bgArgb, 4.6f)
                                        applyColorSwatch(fixed)
                                        onIntent(WorkspaceIntent.ShowStatusMessage("Auto-fixed contrast to pass WCAG AA (4.5:1)"))
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = themeAccent, contentColor = ObsidianBackground),
                                    modifier = Modifier.weight(1f).height(30.dp).testTag("btn_autofix_contrast_aa"),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Auto-Fix AA", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                Button(
                                    onClick = {
                                        applyColorSwatch(fgArgb)
                                        onIntent(WorkspaceIntent.ShowStatusMessage("Applied color to selected layer"))
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBackground),
                                    modifier = Modifier.weight(1f).height(30.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Apply", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }

                        ColorHelperTab.PALETTES -> {
                            // Sub-mode: Curated (with H/S/L shift) | Mood Gen (with locks) | Extract (from image)
                            var subMode by remember { mutableIntStateOf(0) }
                            var selectedCategory by remember { mutableStateOf("Editorial") }
                            var hueShiftDeg by remember { mutableFloatStateOf(0f) }
                            var satShift by remember { mutableFloatStateOf(0f) }
                            var activeMood by remember { mutableStateOf(com.zenith.studio.domain.color.ColorMath.PaletteMood.VIBRANT) }
                            var moodPalette by remember {
                                mutableStateOf(
                                    com.zenith.studio.domain.color.ColorMath.generateMoodPalette(
                                        com.zenith.studio.domain.color.ColorMath.PaletteMood.VIBRANT,
                                        emptyList(),
                                        emptySet(),
                                        seed = 42L
                                    )
                                )
                            }
                            var lockedCols by remember { mutableStateOf(emptySet<Int>()) }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("Curated", "Mood Gen", "Extract").forEachIndexed { idx, label ->
                                    val isSel = subMode == idx
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(24.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isSel) themeAccent else ObsidianBackground)
                                            .border(1.dp, if (isSel) themeAccent else HairlineBorder, RoundedCornerShape(6.dp))
                                            .clickable { subMode = idx }
                                            .testTag("palettes_subtab_$idx"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 9.sp,
                                            color = if (isSel) ObsidianBackground else TextSecondary,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }

                            when (subMode) {
                                0 -> {
                                    val categories = remember {
                                        com.zenith.studio.domain.color.ColorMath.CURATED_PALETTES.map { it.category }.distinct()
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        categories.forEach { cat ->
                                            val isSel = selectedCategory == cat
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(if (isSel) ElectricCyan else CardSurface)
                                                    .clickable { selectedCategory = cat }
                                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                            ) {
                                                Text(cat, fontSize = 8.5.sp, color = if (isSel) ObsidianBackground else TextSecondary, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    val filtered = remember(selectedCategory) {
                                        com.zenith.studio.domain.color.ColorMath.CURATED_PALETTES.filter { it.category == selectedCategory }
                                    }
                                    // Global Hue / Sat shift quick controls
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Hue ${hueShiftDeg.roundToInt()}°", fontSize = 8.5.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            listOf(-30f to "-30°", 0f to "0°", 30f to "+30°", 90f to "+90°").forEach { (deg, lbl) ->
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(if (hueShiftDeg == deg) themeAccent else CardSurface)
                                                        .clickable { hueShiftDeg = deg }
                                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                                ) {
                                                    Text(lbl, fontSize = 8.sp, color = if (hueShiftDeg == deg) ObsidianBackground else TextSecondary, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(if (satShift != 0f) ElectricCyan else CardSurface)
                                                    .clickable { satShift = if (satShift == 0f) 0.15f else if (satShift > 0f) -0.18f else 0f }
                                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = if (satShift > 0f) "Sat+" else if (satShift < 0f) "Sat-" else "Sat 0",
                                                    fontSize = 8.sp,
                                                    color = if (satShift != 0f) ObsidianBackground else TextSecondary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    filtered.forEach { curated ->
                                        val shifted = remember(curated.id, hueShiftDeg, satShift) {
                                            com.zenith.studio.domain.color.ColorMath.shiftPaletteHsl(curated.colors, hueShiftDeg, satShift, 0f)
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(curated.name, fontSize = 9.sp, color = TextPrimary, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "+ Save",
                                                fontSize = 8.5.sp,
                                                color = themeAccent,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.clickable {
                                                    onIntent(WorkspaceIntent.AddCustomPaletteSection(curated.name, shifted))
                                                    onIntent(WorkspaceIntent.ShowStatusMessage("Saved '${curated.name}' to Swatches"))
                                                }
                                            )
                                        }
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            shifted.forEach { cArgb ->
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(26.dp)
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(Color(cArgb.toInt()))
                                                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                                                        .clickable { applyColorSwatch(cArgb) }
                                                )
                                            }
                                        }
                                    }
                                }
                                1 -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        com.zenith.studio.domain.color.ColorMath.PaletteMood.entries.forEach { mood ->
                                            val isSel = activeMood == mood
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(if (isSel) themeAccent else CardSurface)
                                                    .clickable {
                                                        activeMood = mood
                                                        moodPalette = com.zenith.studio.domain.color.ColorMath.generateMoodPalette(mood, moodPalette, lockedCols)
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                            ) {
                                                Text(mood.label, fontSize = 8.5.sp, color = if (isSel) ObsidianBackground else TextSecondary, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        moodPalette.forEachIndexed { idx, cArgb ->
                                            val isLocked = idx in lockedCols
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(CardSurface)
                                                    .border(1.dp, if (isLocked) themeAccent else HairlineBorder, RoundedCornerShape(7.dp))
                                                    .padding(3.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(28.dp)
                                                        .clip(RoundedCornerShape(5.dp))
                                                        .background(Color(cArgb.toInt()))
                                                        .clickable { applyColorSwatch(cArgb) }
                                                )
                                                Text(
                                                    text = if (isLocked) "🔒" else "🔓",
                                                    fontSize = 10.sp,
                                                    modifier = Modifier.clickable {
                                                        lockedCols = if (isLocked) lockedCols - idx else lockedCols + idx
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(28.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(themeAccent)
                                                .clickable {
                                                    moodPalette = com.zenith.studio.domain.color.ColorMath.generateMoodPalette(activeMood, moodPalette, lockedCols)
                                                }
                                                .testTag("btn_regenerate_mood_palette"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("🎲 Generate", fontSize = 9.5.sp, color = ObsidianBackground, fontWeight = FontWeight.ExtraBold)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(28.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(CardSurface)
                                                .border(1.dp, ElectricCyan, RoundedCornerShape(7.dp))
                                                .clickable {
                                                    onIntent(WorkspaceIntent.AddCustomPaletteSection("${activeMood.label} Palette", moodPalette))
                                                    onIntent(WorkspaceIntent.ShowStatusMessage("Saved '${activeMood.label}' palette to Swatches"))
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("+ Save Palette", fontSize = 9.5.sp, color = ElectricCyan, fontWeight = FontWeight.ExtraBold)
                                        }
                                    }
                                }
                                else -> {
                                    val refUri = state.referenceImageUris.getOrNull(state.activeReferenceIndex)
                                        ?: activeLayer?.imageUri
                                        ?: activeArtboard.layers.firstOrNull { !it.imageUri.isNullOrBlank() }?.imageUri

                                    val extractedPalette = remember(refUri, activeArtboard.layers.size) {
                                        val bmp = if (!refUri.isNullOrBlank()) AssetImportEngine.getCachedBitmap(refUri) else null
                                        if (bmp != null) {
                                            com.zenith.studio.domain.color.ColorMath.extractDominantColors(bmp, 5)
                                                .ifEmpty { extractDominantColorsFromBitmap(bmp, 5) }
                                        } else {
                                            activeArtboard.layers
                                                .map { it.fill.solidColorArgb }
                                                .distinct()
                                                .ifEmpty { listOf(0xFFFF3D57L, 0xFF00E5FFL, 0xFF00E676L, 0xFFFFEA00L, 0xFF651FFFL) }
                                                .take(5)
                                        }
                                    }

                                    Text(
                                        text = if (!refUri.isNullOrBlank()) {
                                            "Extracted 5 Dominant Colors from Image:"
                                        } else {
                                            "Extracted Document Layer Palette:"
                                        },
                                        fontSize = 9.5.sp,
                                        color = TextSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        extractedPalette.forEach { palArgb ->
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(32.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(palArgb.toInt()))
                                                    .border(1.dp, ActiveBorderWhite, RoundedCornerShape(8.dp))
                                                    .clickable { applyColorSwatch(palArgb) }
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(CardSurface)
                                            .border(1.dp, ElectricCyan, RoundedCornerShape(7.dp))
                                            .clickable {
                                                onIntent(
                                                    WorkspaceIntent.AddCustomPaletteSection(
                                                        name = "Extracted Palette",
                                                        colorsArgb = extractedPalette
                                                    )
                                                )
                                                onIntent(WorkspaceIntent.ShowStatusMessage("Saved 'Extracted Palette' to Swatches"))
                                            }
                                            .testTag("btn_save_extracted_palette_section"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "+ Save All to Swatches",
                                            fontSize = 10.sp,
                                            color = ElectricCyan,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                        }

                        ColorHelperTab.SAVED -> {
                            var deleteMode by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Saved Swatches (${state.customSwatchesArgb.size})",
                                    fontSize = 9.5.sp,
                                    color = TextSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (deleteMode) CoralDanger else CardSurface)
                                        .border(1.dp, if (deleteMode) CoralDanger else HairlineBorder, RoundedCornerShape(5.dp))
                                        .clickable { deleteMode = !deleteMode }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (deleteMode) "Done Deleting" else "Manage / Delete",
                                        fontSize = 8.5.sp,
                                        color = if (deleteMode) ObsidianBackground else CoralDanger,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                state.customSwatchesArgb.forEach { swArgb ->
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(swArgb.toInt()))
                                            .border(
                                                width = if (deleteMode) 1.5.dp else if ((swArgb and 0xFFFFFFL) == (currentArgb and 0xFFFFFFL)) 2.dp else 1.dp,
                                                color = if (deleteMode) CoralDanger else if ((swArgb and 0xFFFFFFL) == (currentArgb and 0xFFFFFFL)) ActiveBorderWhite else HairlineBorder,
                                                shape = CircleShape
                                            )
                                            .combinedClickable(
                                                onClick = {
                                                    if (deleteMode) {
                                                        onIntent(WorkspaceIntent.RemoveCustomSwatch(swArgb))
                                                    } else {
                                                        applyColorSwatch(swArgb)
                                                    }
                                                },
                                                onLongClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onIntent(WorkspaceIntent.RemoveCustomSwatch(swArgb))
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (deleteMode) {
                                            Text("×", fontSize = 11.sp, color = ActiveBorderWhite, fontWeight = FontWeight.ExtraBold)
                                        }
                                    }
                                }
                            }
                            state.customPaletteSections.forEach { sec ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sec.name,
                                        fontSize = 9.sp,
                                        color = ZenithEmerald,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Delete",
                                        fontSize = 8.5.sp,
                                        color = CoralDanger,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable {
                                            onIntent(WorkspaceIntent.DeleteCustomPaletteSection(sec.id))
                                        }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    sec.colorsArgb.forEach { cArgb ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(20.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(Color(cArgb.toInt()))
                                                .border(1.dp, HairlineBorder, RoundedCornerShape(5.dp))
                                                .clickable { applyColorSwatch(cArgb) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

/**
 * Full-Screen / Popup Swatches & Palettes Modal triggered by `[⤢ Expand]` in `ColorPickerSheet` or `GradientStopsSlider`.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ExpandableSwatchesModal(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var manageDeleteMode by remember { mutableStateOf(false) }
    val activeLayer = state.document.activeLayer
    val activeArtboard = state.document.activeArtboard
    val currentArgb = activeLayer?.fill?.let { fill ->
        if (fill.mode == FillMode.GRADIENT && fill.stops.isNotEmpty()) {
            val idx = fill.selectedStopIndex.coerceIn(0, fill.stops.lastIndex)
            fill.stops[idx].colorArgb
        } else {
            fill.solidColorArgb
        }
    } ?: 0xFF00E676L

    val documentColors = remember(activeArtboard.layers, activeArtboard.backgroundColorArgb) {
        val list = mutableListOf(activeArtboard.backgroundColorArgb)
        for (l in activeArtboard.layers) {
            list.add(l.fill.solidColorArgb)
            l.fill.stops.forEach { list.add(it.colorArgb) }
            l.borderShadows.forEach {
                if (it.strokeEnabled) list.add(it.strokeColorArgb)
                if (it.dropShadowEnabled) list.add(it.shadowColorArgb)
            }
        }
        list.map { 0xFF000000L or (it and 0x00FFFFFFL) }.distinct().take(18)
    }

    fun selectColorFromModal(colorArgb: Long) {
        val fullArgb = 0xFF000000L or (colorArgb and 0x00FFFFFFL)
        if (activeLayer?.fill?.mode == FillMode.GRADIENT) {
            val idx = activeLayer.fill.selectedStopIndex.coerceIn(0, (activeLayer.fill.stops.size - 1).coerceAtLeast(0))
            onIntent(WorkspaceIntent.UpdateFillStyle(selectedStopIdx = idx, stopColorArgb = fullArgb))
        } else {
            onIntent(WorkspaceIntent.UpdateFillStyle(solidColorArgb = fullArgb))
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                .padding(14.dp)
                .verticalScroll(rememberScrollState())
                .testTag("modal_expandable_swatches"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Clean Header Action Row (Removed redundant Swatches & Studio Palettes title/subtitle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        onIntent(WorkspaceIntent.SetColorHelperPanelOpen(true))
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBackground),
                    modifier = Modifier.weight(1f).height(34.dp).testTag("btn_launch_floating_color_helper"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Color Helper", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                }

                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (manageDeleteMode) CoralDanger else CardSurface)
                        .border(1.dp, if (manageDeleteMode) CoralDanger else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { manageDeleteMode = !manageDeleteMode }
                        .padding(horizontal = 10.dp)
                        .testTag("btn_toggle_manage_swatches"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (manageDeleteMode) "Done ✓" else "Manage",
                        fontSize = 11.sp,
                        color = if (manageDeleteMode) ObsidianBackground else CoralDanger,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            // 1. Saved User Swatches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (manageDeleteMode) "TAP ANY SWATCH TO DELETE (${state.customSwatchesArgb.size})" else "SAVED USER SWATCHES (${state.customSwatchesArgb.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (manageDeleteMode) CoralDanger else ZenithEmerald,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ZenithEmerald)
                        .clickable { onIntent(WorkspaceIntent.AddCustomSwatch(currentArgb)) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = ObsidianBackground, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Save Current", fontSize = 9.5.sp, color = ObsidianBackground, fontWeight = FontWeight.ExtraBold)
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.customSwatchesArgb.forEach { swArgb ->
                    val isSel = (swArgb and 0xFFFFFFL) == (currentArgb and 0xFFFFFFL)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(swArgb.toInt()))
                            .border(
                                width = if (manageDeleteMode) 2.dp else if (isSel) 2.dp else 1.dp,
                                color = if (manageDeleteMode) CoralDanger else if (isSel) ActiveBorderWhite else HairlineBorder,
                                shape = CircleShape
                            )
                            .combinedClickable(
                                onClick = {
                                    if (manageDeleteMode) {
                                        onIntent(WorkspaceIntent.RemoveCustomSwatch(swArgb))
                                    } else {
                                        selectColorFromModal(swArgb)
                                    }
                                },
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onIntent(WorkspaceIntent.RemoveCustomSwatch(swArgb))
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (manageDeleteMode) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(ObsidianBackground.copy(alpha = 0.78f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("×", fontSize = 11.sp, color = CoralDanger, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }

            // 1B. Custom Saved Palette Sections (Harmony / Extract Batch Saves)
            state.customPaletteSections.forEach { sec ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = sec.name.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Delete Section",
                        fontSize = 9.5.sp,
                        color = CoralDanger,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            onIntent(WorkspaceIntent.DeleteCustomPaletteSection(sec.id))
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sec.colorsArgb.forEach { cArgb ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(cArgb.toInt()))
                                .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                                .clickable { selectColorFromModal(cArgb) }
                        )
                    }
                }
            }

            // 2. Auto-Extracted Document Colors
            Text(
                text = "AUTO-EXTRACTED DOCUMENT COLORS (${documentColors.size})",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
                fontWeight = FontWeight.ExtraBold
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                documentColors.forEach { docArgb ->
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(docArgb.toInt()))
                            .border(1.dp, HairlineBorder, RoundedCornerShape(7.dp))
                            .clickable { selectColorFromModal(docArgb) }
                    )
                }
            }

            // 3. Curated Studio Palettes
            STUDIO_PALETTES.forEach { (title, colors) ->
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    colors.forEach { cArgb ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(cArgb.toInt()))
                                .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                                .clickable { selectColorFromModal(cArgb) }
                        )
                    }
                }
            }
        }
    }
}

private fun relativeLuminance(argb: Long): Double {
    fun channel(c: Long): Double {
        val v = (c and 0xFFL).toDouble() / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    val r = channel(argb ushr 16)
    val g = channel(argb ushr 8)
    val b = channel(argb)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

internal fun computeWcagContrastRatio(c1: Long, c2: Long): Double {
    val l1 = relativeLuminance(c1)
    val l2 = relativeLuminance(c2)
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
}

internal fun autoFixColorForContrast(fgArgb: Long, bgArgb: Long, targetRatio: Double = 4.5): Long {
    val bgLum = relativeLuminance(bgArgb)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(fgArgb.toInt(), hsv)
    val brighten = bgLum < 0.45
    for (step in 1..40) {
        val t = step / 40f
        val nextV = if (brighten) {
            (hsv[2] + (1f - hsv[2]) * t).coerceIn(0f, 1f)
        } else {
            (hsv[2] * (1f - t)).coerceIn(0f, 1f)
        }
        val nextS = if (brighten && t > 0.6f) {
            (hsv[1] * (1f - (t - 0.6f) * 1.6f)).coerceIn(0f, 1f)
        } else hsv[1]
        val candidateInt = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], nextS, nextV))
        val candidateArgb = 0xFF000000L or (candidateInt.toLong() and 0x00FFFFFFL)
        if (computeWcagContrastRatio(candidateArgb, bgArgb) >= targetRatio) {
            return candidateArgb
        }
    }
    return if (brighten) 0xFFFFFFFFL else 0xFF0B0E14L
}

internal fun extractDominantColorsFromBitmap(bmp: android.graphics.Bitmap, count: Int = 6): List<Long> {
    val w = bmp.width.coerceAtLeast(1)
    val h = bmp.height.coerceAtLeast(1)
    val stepX = (w / 16).coerceAtLeast(1)
    val stepY = (h / 16).coerceAtLeast(1)
    val buckets = LinkedHashMap<Int, Pair<Int, Long>>()

    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) {
            val px = bmp.getPixel(x, y)
            val a = (px ushr 24) and 0xFF
            if (a > 64) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val key = ((r shr 5) shl 6) or ((g shr 5) shl 3) or (b shr 5)
                val full = 0xFF000000L or ((r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong())
                val prev = buckets[key]
                buckets[key] = if (prev == null) 1 to full else (prev.first + 1) to prev.second
            }
            x += stepX
        }
        y += stepY
    }
    val sorted = buckets.values.sortedByDescending { it.first }.map { it.second }.distinct()
    return if (sorted.size >= count) {
        sorted.take(count)
    } else {
        (sorted + listOf(0xFFFF3D57L, 0xFF00E5FFL, 0xFF00E676L, 0xFFFFEA00L, 0xFF651FFFL, 0xFFFFFFFFL)).distinct().take(count)
    }
}
