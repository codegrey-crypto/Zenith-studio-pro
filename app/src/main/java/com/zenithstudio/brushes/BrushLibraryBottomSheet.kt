package com.zenithstudio.brushes

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.zenith.studio.data.models.BrushCatalog
import com.zenith.studio.data.models.BrushCategory
import com.zenith.studio.data.models.BrushPreset
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.presentation.startup.StudioPrewarmCache
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState

/**
 * Compact Paint Brush Library Bottom Sheet (`<300 LOC`).
 * - Opens in a compact 42% viewport height (capped at 48% max height) so the artboard
 *   above remains clearly visible while selecting or testing brushes.
 * - Enables smooth internal vertical scrolling across all 41 brushes.
 */
@Composable
fun BrushLibraryBottomSheet(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onPickStampImage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val screenHeightDp = configuration.screenHeightDp.coerceAtLeast(480)
    val panelHeightRatio = (state.bottomPanelHeightPct.coerceIn(25, 65) / 100f)
    val maxSheetHeight = LocalToolPanelMaxHeightDp.current.takeIf { it.value > 50f }
        ?: (screenHeightDp * panelHeightRatio).dp
    val compactSheetHeight = maxSheetHeight.coerceAtLeast(220.dp)

    var activeCat by remember { mutableStateOf(BrushCategory.CORE_STUDIO) }
    var isGridExpanded by remember { mutableStateOf(false) }
    val filteredBrushes = remember(activeCat) {
        BrushCatalog.brushesForCategory(activeCat)
    }
    val selectedPreset = remember(state.activeBrushPresetId) {
        BrushCatalog.ALL_AVAILABLE_BRUSHES.firstOrNull { it.id == state.activeBrushPresetId }
            ?: BrushCatalog.ALL_AVAILABLE_BRUSHES.first()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 240.dp, max = maxSheetHeight.coerceAtLeast(340.dp))
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState())
            .testTag("sheet_brush_library_compact"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 1. Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Brush, contentDescription = null, tint = ActiveBorderWhite, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Paint Brush Library (${BrushCatalog.ALL_AVAILABLE_BRUSHES.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isGridExpanded) ActiveBorderWhite else CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .clickable { isGridExpanded = !isGridExpanded }
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                        .testTag("btn_toggle_brush_grid_view"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isGridExpanded) "Strip View" else "Grid (${filteredBrushes.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isGridExpanded) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .clickable(onClick = onPickStampImage)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(11.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Stamp Image", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
                    }
                }
                IconButton(
                    onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) },
                    modifier = Modifier.size(24.dp).testTag("btn_close_brush_sheet")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(14.dp))
                }
            }
        }

        // 2. Compact Brush Sample Preview Box (32.dp height)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(ObsidianBackground)
                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            CompactBrushWaveCanvas(
                preset = selectedPreset,
                strokeSize = state.activeBrushSize,
                opacity = state.activeBrushOpacity,
                modifier = Modifier.fillMaxWidth().height(24.dp).padding(horizontal = 12.dp)
            )
        }

        // 3. Category Filter Pills (LazyRow with key & contentType)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(
                items = BrushCategory.entries,
                key = { it.name },
                contentType = { "brush_category_pill" }
            ) { cat ->
                val isSel = activeCat == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isSel) ActiveBorderWhite else CardSurface)
                        .clickable { activeCat = cat }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = cat.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 4. Guaranteed Visible 41-Brush Selector (76.dp Horizontal Strip or 176.dp 2-Col Grid — never crushed!)
        if (isGridExpanded) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(
                    items = filteredBrushes,
                    key = { it.id },
                    contentType = { "brush_preset_card" }
                ) { preset ->
                    val isSel = state.activeBrushPresetId == preset.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (isSel) CardSurfaceElevated else CardSurface)
                            .border(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) ActiveBorderWhite else HairlineBorder,
                                shape = RoundedCornerShape(9.dp)
                            )
                            .clickable {
                                onIntent(
                                    WorkspaceIntent.UpdateBrushSettings(
                                        presetId = preset.id,
                                        size = preset.defaultSize,
                                        hardness = preset.defaultHardness,
                                        opacity = preset.defaultOpacity,
                                        smoothness = preset.defaultSmoothness
                                    )
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("brush_card_${preset.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CompactBrushWaveCanvas(
                            preset = preset,
                            strokeSize = (preset.defaultSize * 0.35f).coerceIn(3f, 11f),
                            opacity = preset.defaultOpacity,
                            usePrewarmedCache = true,
                            modifier = Modifier.fillMaxWidth().height(18.dp)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "#${preset.id + 1} ${preset.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) TextPrimary else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        } else {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .testTag("row_41_brushes_strip"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = filteredBrushes,
                    key = { it.id },
                    contentType = { "brush_preset_strip_card" }
                ) { preset ->
                    val isSel = state.activeBrushPresetId == preset.id
                    Column(
                        modifier = Modifier
                            .size(width = 118.dp, height = 72.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) CardSurfaceElevated else CardSurface)
                            .border(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) ActiveBorderWhite else HairlineBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                onIntent(
                                    WorkspaceIntent.UpdateBrushSettings(
                                        presetId = preset.id,
                                        size = preset.defaultSize,
                                        hardness = preset.defaultHardness,
                                        opacity = preset.defaultOpacity,
                                        smoothness = preset.defaultSmoothness
                                    )
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("brush_card_${preset.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CompactBrushWaveCanvas(
                            preset = preset,
                            strokeSize = (preset.defaultSize * 0.35f).coerceIn(3f, 11f),
                            opacity = preset.defaultOpacity,
                            usePrewarmedCache = true,
                            modifier = Modifier.fillMaxWidth().height(26.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "#${preset.id + 1} ${preset.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) TextPrimary else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 5. Core Studio Live Controls (Logarithmic Size 1..1000px, Opacity, Flow/Build-Up, Hardness, Spacing, Stabilizer)
        LogarithmicBrushSizeRow(
            label = "Size (Log 1–1000 px)",
            sizePx = state.activeBrushSize.coerceIn(1f, 1000f),
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onSizeChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(size = it)) },
            testTag = "slider_brush_size_log"
        )
        BrushParamSliderRow(
            label = "Opacity",
            valueText = "${(state.activeBrushOpacity * 100).toInt()}%",
            value = state.activeBrushOpacity.coerceIn(0.01f, 1f),
            range = 0.01f..1f,
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(opacity = it)) }
        )
        BrushParamSliderRow(
            label = "Flow / Build-Up",
            valueText = "${(state.activeBrushFlow * 100).toInt()}%",
            value = state.activeBrushFlow.coerceIn(0.01f, 1f),
            range = 0.01f..1f,
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(flow = it)) }
        )
        BrushParamSliderRow(
            label = "Hardness / Falloff",
            valueText = "${(state.activeBrushHardness * 100).toInt()}%",
            value = state.activeBrushHardness.coerceIn(0f, 1f),
            range = 0f..1f,
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(hardness = it)) }
        )
        BrushParamSliderRow(
            label = "Spacing",
            valueText = "${(state.activeBrushSpacing * 100).toInt()}%",
            value = state.activeBrushSpacing.coerceIn(0.05f, 0.50f),
            range = 0.05f..0.50f,
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(spacing = it)) }
        )
        com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
            label = "Stabilizer / Smoothing (0–10)",
            value = state.activeBrushStabilizer.toFloat(),
            valueRange = 0f..10f,
            step = 1f,
            unitSuffix = "",
            onValueChange = {
                onIntent(WorkspaceIntent.SetInteracting(true))
                val lvl = it.toInt().coerceIn(0, 10)
                onIntent(
                    WorkspaceIntent.UpdateBrushSettings(
                        stabilizer = lvl,
                        smoothness = lvl / 10f,
                        smoothing = lvl > 0
                    )
                )
            },
            onValueChangeFinished = { onIntent(WorkspaceIntent.SetInteracting(false)) },
            testTag = "slider_brush_stabilizer",
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) },
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ActiveBorderWhite, contentColor = ObsidianBackground),
            modifier = Modifier.fillMaxWidth().height(28.dp)
        ) {
            Text("Select Brush", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun EraserStudioSheet(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val screenHeightDp = configuration.screenHeightDp.coerceAtLeast(480)
    val panelHeightRatio = (state.bottomPanelHeightPct.coerceIn(25, 65) / 100f)
    val maxSheetHeight = LocalToolPanelMaxHeightDp.current.takeIf { it.value > 50f }
        ?: (screenHeightDp * panelHeightRatio).dp

    var activeCat by remember { mutableStateOf(BrushCategory.CORE_STUDIO) }
    val filteredBrushes = remember(activeCat) {
        BrushCatalog.brushesForCategory(activeCat)
    }
    val selectedPreset = remember(state.activeBrushPresetId) {
        BrushCatalog.ALL_AVAILABLE_BRUSHES.firstOrNull { it.id == state.activeBrushPresetId }
            ?: BrushCatalog.ALL_AVAILABLE_BRUSHES.first()
    }
    val activeLayer = state.document.activeArtboard.layers.firstOrNull { it.id == state.document.selectedLayerId }
    val hasErasedStrokes = activeLayer?.let { l ->
        l.eraserMaskStrokes.isNotEmpty() || l.rasterStrokes.any { it.isEraser }
    } == true

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 240.dp, max = maxSheetHeight.coerceAtLeast(350.dp))
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState())
            .testTag("sheet_eraser_studio"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Eraser Studio (${BrushCatalog.ALL_AVAILABLE_BRUSHES.size} Brush Tips)",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (activeLayer != null) {
                        "Target: ${activeLayer.name} • Tip: #${selectedPreset.id + 1} ${selectedPreset.name}"
                    } else {
                        "Tip: #${selectedPreset.id + 1} ${selectedPreset.name} • Drag over any Image, Shape or Brush layer"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            IconButton(
                onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) },
                modifier = Modifier.size(24.dp).testTag("btn_close_eraser_sheet")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(14.dp))
            }
        }

        // Category Filter Pills
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(
                items = BrushCategory.entries,
                key = { it.name },
                contentType = { "eraser_category_pill" }
            ) { cat ->
                val isSel = activeCat == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isSel) ActiveBorderWhite else CardSurface)
                        .clickable { activeCat = cat }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = cat.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 41-Brush Texture Strip for Eraser Tip Selection
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .testTag("row_eraser_41_brushes"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = filteredBrushes,
                key = { it.id },
                contentType = { "eraser_preset_strip_card" }
            ) { preset ->
                val isSel = state.activeBrushPresetId == preset.id
                Column(
                    modifier = Modifier
                        .size(width = 118.dp, height = 72.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) CardSurfaceElevated else CardSurface)
                        .border(
                            width = if (isSel) 1.5.dp else 1.dp,
                            color = if (isSel) ActiveBorderWhite else HairlineBorder,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            onIntent(
                                WorkspaceIntent.UpdateBrushSettings(
                                    presetId = preset.id,
                                    hardness = preset.defaultHardness
                                )
                            )
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("eraser_brush_card_${preset.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CompactBrushWaveCanvas(
                        preset = preset,
                        strokeSize = (preset.defaultSize * 0.35f).coerceIn(3f, 11f),
                        opacity = 0.95f,
                        usePrewarmedCache = true,
                        modifier = Modifier.fillMaxWidth().height(26.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "#${preset.id + 1} ${preset.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) TextPrimary else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // Unified Alpha-Mask Eraser Parameters: Logarithmic Size (1–1000px), Opacity, Flow, Hardness, Spacing, Stabilizer
        LogarithmicBrushSizeRow(
            label = "Eraser Size (Log 1–1000 px)",
            sizePx = state.activeBrushSize.coerceIn(1f, 1000f),
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onSizeChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(size = it)) },
            testTag = "slider_eraser_size_log"
        )
        BrushParamSliderRow(
            label = "Eraser Opacity / Strength",
            valueText = "${(state.activeBrushOpacity * 100).toInt()}%",
            value = state.activeBrushOpacity.coerceIn(0.01f, 1f),
            range = 0.01f..1f,
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(opacity = it)) }
        )
        BrushParamSliderRow(
            label = "Flow / Build-Up",
            valueText = "${(state.activeBrushFlow * 100).toInt()}%",
            value = state.activeBrushFlow.coerceIn(0.01f, 1f),
            range = 0.01f..1f,
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(flow = it)) }
        )
        BrushParamSliderRow(
            label = "Hardness / Falloff",
            valueText = "${(state.activeBrushHardness * 100).toInt()}%",
            value = state.activeBrushHardness.coerceIn(0f, 1f),
            range = 0f..1f,
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(hardness = it)) }
        )
        BrushParamSliderRow(
            label = "Spacing",
            valueText = "${(state.activeBrushSpacing * 100).toInt()}%",
            value = state.activeBrushSpacing.coerceIn(0.05f, 0.50f),
            range = 0.05f..0.50f,
            onScrubbingChanged = { onIntent(WorkspaceIntent.SetInteracting(it)) },
            onChange = { onIntent(WorkspaceIntent.UpdateBrushSettings(spacing = it)) }
        )
        com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
            label = "Stabilizer / Smoothing (0–10)",
            value = state.activeBrushStabilizer.toFloat(),
            valueRange = 0f..10f,
            step = 1f,
            unitSuffix = "",
            onValueChange = {
                onIntent(WorkspaceIntent.SetInteracting(true))
                val lvl = it.toInt().coerceIn(0, 10)
                onIntent(
                    WorkspaceIntent.UpdateBrushSettings(
                        stabilizer = lvl,
                        smoothness = lvl / 10f,
                        smoothing = lvl > 0
                    )
                )
            },
            onValueChangeFinished = { onIntent(WorkspaceIntent.SetInteracting(false)) },
            testTag = "slider_eraser_stabilizer",
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = { onIntent(WorkspaceIntent.ResetActiveLayerErasedStrokes) },
            enabled = hasErasedStrokes,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (hasErasedStrokes) ActiveBorderWhite else CardSurface,
                contentColor = if (hasErasedStrokes) ObsidianBackground else TextSecondary
            ),
            modifier = Modifier.fillMaxWidth().height(34.dp).testTag("btn_reset_erased_areas")
        ) {
            Text(
                text = if (hasErasedStrokes) "Reset Erased Areas (Restore Layer)" else "No Erased Areas on Active Layer",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun BrushParamSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onScrubbingChanged: (Boolean) -> Unit = {},
    onChange: (Float) -> Unit
) {
    val isPercent = valueText.endsWith("%") || range.endInclusive <= 1.0f
    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
        label = label,
        value = value,
        onValueChange = {
            onScrubbingChanged(true)
            onChange(it)
        },
        onValueChangeFinished = {
            onScrubbingChanged(false)
        },
        valueRange = range,
        step = if (isPercent) 0.01f else 1f,
        unitSuffix = if (isPercent) "%" else "px",
        testTag = "slider_brush_${label.lowercase()}",
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun LogarithmicBrushSizeRow(
    label: String,
    sizePx: Float,
    onScrubbingChanged: (Boolean) -> Unit,
    onSizeChange: (Float) -> Unit,
    testTag: String
) {
    val logProgress = com.zenith.studio.domain.rendering.RasterTileBrushEngine.logProgressFromBrushSize(sizePx)
    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
        label = label,
        value = logProgress * 100f,
        valueRange = 0f..100f,
        step = 0.5f,
        valueFormatter = { pct ->
            val px = com.zenith.studio.domain.rendering.RasterTileBrushEngine
                .brushSizeFromLogProgress(pct / 100f)
            if (px < 10f) "${"%.1f".format(px)} px" else "${px.toInt()} px"
        },
        onValueChange = { pct ->
            onScrubbingChanged(true)
            val nextPx = com.zenith.studio.domain.rendering.RasterTileBrushEngine
                .brushSizeFromLogProgress(pct / 100f)
            onSizeChange(nextPx)
        },
        onValueChangeFinished = { onScrubbingChanged(false) },
        testTag = testTag,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun CompactBrushWaveCanvas(
    preset: BrushPreset,
    strokeSize: Float,
    opacity: Float,
    usePrewarmedCache: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cachedBitmap = remember(preset.id, usePrewarmedCache) {
        if (usePrewarmedCache) {
            runCatching { StudioPrewarmCache.getOrGenerateBrushPreview(preset) }.getOrNull()
        } else null
    }
    Canvas(modifier = modifier) {
        if (cachedBitmap != null) {
            try {
                drawImage(
                    image = cachedBitmap,
                    dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
                )
                return@Canvas
            } catch (_: Throwable) {
                // Fallback to vector primitive
            }
        }
        with(StudioPrewarmCache) {
            drawBrushWavePrimitive(preset = preset, strokeSize = strokeSize, opacity = opacity)
        }
    }
}
