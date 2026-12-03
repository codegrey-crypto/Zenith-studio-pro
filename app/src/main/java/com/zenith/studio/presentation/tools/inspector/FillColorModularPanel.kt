package com.zenith.studio.presentation.tools.inspector

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.presentation.tools.color.GradientStopsSlider
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState
import com.zenith.studio.presentation.workspace.components.CompactStudioDropdown
import com.zenith.studio.presentation.workspace.components.StudioDropdownOption

private val FILL_QUICK_SWATCHES = listOf(
    0xFFFFFFFFL, 0xFF0F172AL, 0xFFFF3D57L, 0xFFFF9100L, 0xFFFFEA00L,
    0xFF00E676L, 0xFF00E5FFL, 0xFF2979FFL, 0xFF651FFFL, 0xFFD500F9L
)

/**
 * Modular Color & Fill Panel with AbsentMotion-style right vertical sub-tab rail:
 * - `none`: Transparent / No Fill
 * - `solid`: Compact swatch strip, live `#HEX` pill, Eyedropper, Expand Full-Screen Color Wheel button, & Opacity Ruler
 * - `gradient`: Full multi-stop interactive gradient editor (preserves all gradient patterns & stops)
 * - `image`: Shape Texture / Image Fill clip controls
 */
@Composable
fun FillColorModularPanel(
    activeLayer: LayerModel?,
    activeSubTab: String,
    customSwatchesArgb: List<Long>,
    onPickShapeTexture: () -> Unit,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val subTabs = remember {
        listOf(
            VerticalSubTabItem("none", "None", Icons.Default.Block, "subtab_fill_none"),
            VerticalSubTabItem("solid", "Solid", Icons.Default.ColorLens, "subtab_fill_solid"),
            VerticalSubTabItem("gradient", "Grad", Icons.Default.Gradient, "subtab_fill_gradient"),
            VerticalSubTabItem("image", "Image", Icons.Default.Image, "subtab_fill_image")
        )
    }

    val resolvedTab = when (activeSubTab) {
        "none", "solid", "gradient", "image" -> activeSubTab
        else -> when (activeLayer?.fill?.mode) {
            FillMode.NONE -> "none"
            FillMode.GRADIENT -> "gradient"
            else -> if (activeLayer?.shapeTexture?.enabled == true) "image" else "solid"
        }
    }

    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    InspectorSubTabScaffold(
        title = "Color & Fill",
        subtitle = activeLayer?.name ?: "Select a layer",
        subTabs = subTabs,
        activeSubTabId = resolvedTab,
        onSelectSubTab = { tab ->
            when (tab) {
                "none" -> onIntent(WorkspaceIntent.UpdateFillStyle(mode = FillMode.NONE))
                "solid" -> onIntent(WorkspaceIntent.UpdateFillStyle(mode = FillMode.SOLID))
                "gradient" -> onIntent(WorkspaceIntent.UpdateFillStyle(mode = FillMode.GRADIENT))
                "image" -> {
                    if (activeLayer != null && !activeLayer.shapeTexture.enabled && activeLayer.shapeTexture.assetUri.isNotBlank()) {
                        onIntent(WorkspaceIntent.UpdateShapeTexture(enabled = true, recordUndo = true))
                    }
                }
            }
            onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.COLOR_FILL, tab))
        },
        onBackToHub = { onIntent(WorkspaceIntent.BackToInspectorHub) },
        onClose = { onIntent(WorkspaceIntent.CollapseInspector) },
        headerActions = {
            if (activeLayer != null) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, ZenithEmerald.copy(alpha = 0.65f), RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.SetColorHelperPanelOpen(true)) }
                        .testTag("btn_open_color_helper_pip"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureInPictureAlt,
                        contentDescription = "Open Color Helper PiP",
                        tint = ZenithEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, ElectricCyan.copy(alpha = 0.65f), RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.SetFullScreenColorWheelOpen(true)) }
                        .testTag("btn_expand_fullscreen_color_wheel"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInFull,
                        contentDescription = "Open Full-Screen Color Wheel",
                        tint = ElectricCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        },
        modifier = modifier.testTag("panel_fill_color_modular")
    ) { tabId ->
        if (activeLayer == null) {
            Text(
                text = "Select a layer on the canvas to style its color or fill.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(12.dp)
            )
            return@InspectorSubTabScaffold
        }

        when (tabId) {
            "none" -> NoFillSubTab(activeLayer = activeLayer, onIntent = onIntent)
            "solid" -> SolidFillSubTab(
                activeLayer = activeLayer,
                customSwatchesArgb = customSwatchesArgb,
                onIntent = onIntent
            )
            "gradient" -> GradientFillSubTab(
                activeLayer = activeLayer,
                customSwatchesArgb = customSwatchesArgb,
                onIntent = onIntent
            )
            "image" -> TextureImageFillSubTab(
                activeLayer = activeLayer,
                onPickShapeTexture = onPickShapeTexture,
                onIntent = onIntent
            )
        }
    }
}

@Composable
private fun NoFillSubTab(
    activeLayer: LayerModel,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Transparent Fill Active",
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Layer body is transparent. Borders, strokes, and drop shadows remain visible.",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
        if (activeLayer.fill.mode != FillMode.NONE) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ZenithEmerald)
                    .clickable { onIntent(WorkspaceIntent.UpdateFillStyle(mode = FillMode.NONE)) }
                    .testTag("btn_apply_no_fill"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Set Fill to None",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF0A0E14),
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun SolidFillSubTab(
    activeLayer: LayerModel,
    customSwatchesArgb: List<Long>,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transientGesture = LocalTransientGestureState.current
    val fill = activeLayer.fill
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val swatches = remember(customSwatchesArgb) {
        (customSwatchesArgb + FILL_QUICK_SWATCHES).distinct().take(16)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Active Swatch + HEX + Expand Wheel + Eyedropper Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SolidFillLiveColorPill(
                layerId = activeLayer.id,
                committedColorArgb = fill.solidColorArgb,
                committedOpacity = fill.opacity,
                btnRadius = btnRadius,
                modifier = Modifier.weight(1f),
                onClick = { onIntent(WorkspaceIntent.SetFullScreenColorWheelOpen(true)) }
            )

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurface)
                    .border(1.dp, ZenithEmerald, RoundedCornerShape(btnRadius))
                    .clickable { onIntent(WorkspaceIntent.ToggleEyedropperMode) }
                    .testTag("btn_modular_eyedropper"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Colorize,
                    contentDescription = "Eyedropper",
                    tint = ZenithEmerald,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Quick Swatch Strip (single horizontal row, zero vertical bloat)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            swatches.forEachIndexed { idx, argb ->
                val selected = (argb and 0xFFFFFFL) == (fill.solidColorArgb and 0xFFFFFFL)
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(argb.toInt()))
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) ZenithEmerald else HairlineBorder,
                            shape = CircleShape
                        )
                        .clickable {
                            onIntent(WorkspaceIntent.RecordUndoSnapshot)
                            onIntent(
                                WorkspaceIntent.UpdateFillStyle(
                                    mode = FillMode.SOLID,
                                    solidColorArgb = 0xFF000000L or (argb and 0x00FFFFFFL)
                                )
                            )
                        }
                        .testTag("fill_quick_swatch_$idx")
                )
            }
        }

        // Fill Opacity Ruler (zero-recomposition drag scrub, single commit on release)
        HorizontalRulerScrubber(
            label = "Fill Opacity",
            value = fill.opacity * 100f,
            valueRange = 0f..100f,
            sensitivityPerPx = 0.4f,
            unitSuffix = "%",
            accentColor = ZenithEmerald,
            onLiveChange = { pct ->
                val liveArgb = transientGesture?.liveFillColorArgb ?: fill.solidColorArgb
                transientGesture?.updateInspectorFillColor(
                    layerId = activeLayer.id,
                    colorArgb = liveArgb,
                    fillOpacity = (pct / 100f).coerceIn(0f, 1f)
                )
            },
            onCommit = { pct ->
                transientGesture?.clear()
                onIntent(WorkspaceIntent.RecordUndoSnapshot)
                onIntent(WorkspaceIntent.UpdateFillStyle(opacity = (pct / 100f).coerceIn(0f, 1f)))
            },
            testTag = "ruler_fill_opacity"
        )
    }
}

/**
 * Isolated micro-subscription leaf reading [TransientCanvasGestureState.colorTick] so
 * high-frequency color wheel / opacity drags update only this pill without recomposing
 * the swatch strip or parent inspector.
 */
@Composable
private fun SolidFillLiveColorPill(
    layerId: String,
    committedColorArgb: Long,
    committedOpacity: Float,
    btnRadius: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val transientGesture = LocalTransientGestureState.current
    val tick = transientGesture?.colorTick ?: 0
    val liveOverrideArgb = if (tick >= 0 && transientGesture != null && transientGesture.inspectorLayerId == layerId) {
        transientGesture.liveFillColorArgb
    } else null
    val liveOpacity = if (tick >= 0 && transientGesture != null && transientGesture.inspectorLayerId == layerId) {
        transientGesture.liveFillOpacity
    } else null
    val currentArgb = liveOverrideArgb ?: committedColorArgb
    val currentOpacity = (liveOpacity ?: committedOpacity).coerceIn(0f, 1f)
    val currentHex = String.format("#%06X", (currentArgb and 0xFFFFFFL).toInt())

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("btn_open_color_wheel_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(currentArgb.toInt()).copy(alpha = currentOpacity))
                .border(1.5.dp, ActiveBorderWhite, CircleShape)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = currentHex,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                color = TextPrimary,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Tap for Full Color Wheel",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan
            )
        }
        Icon(
            imageVector = Icons.Default.Palette,
            contentDescription = "Color Wheel",
            tint = ElectricCyan,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun GradientFillSubTab(
    activeLayer: LayerModel,
    customSwatchesArgb: List<Long>,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val fill = activeLayer.fill
    val gradientPatternOptions = remember {
        GradientPattern.entries.map { pat ->
            StudioDropdownOption(
                value = pat,
                label = if (pat == GradientPattern.CONCENTRIC) "Conic" else pat.label
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CompactStudioDropdown(
            prefixLabel = "Gradient Type",
            selectedValue = fill.gradientPattern,
            options = gradientPatternOptions,
            onValueSelected = { pat ->
                onIntent(WorkspaceIntent.UpdateFillStyle(mode = FillMode.GRADIENT, pattern = pat))
            },
            modifier = Modifier.fillMaxWidth(),
            accentColor = ElectricCyan,
            testTag = "dropdown_modular_gradient_type"
        )

        GradientStopsSlider(
            fill = fill,
            onIntent = onIntent,
            customSwatchesArgb = customSwatchesArgb
        )
    }
}

@Composable
private fun TextureImageFillSubTab(
    activeLayer: LayerModel,
    onPickShapeTexture: () -> Unit,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val transientGesture = LocalTransientGestureState.current
    val tex = activeLayer.shapeTexture
    val hasTexture = tex.assetUri.isNotBlank()
    val cachedThumb = remember(tex.assetUri, tex.backupDataUrl) {
        if (hasTexture) AssetImportEngine.getThumbnailBitmap(tex.assetUri, tex.backupDataUrl) else null
    }
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Image / Texture Clip Fill",
                style = MaterialTheme.typography.labelMedium,
                color = ElectricCyan,
                fontWeight = FontWeight.ExtraBold
            )
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = tex.enabled,
                onCheckedChange = { enabled ->
                    onIntent(WorkspaceIntent.UpdateShapeTexture(enabled = enabled, recordUndo = true))
                },
                modifier = Modifier.testTag("switch_modular_texture_enabled")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasTexture && cachedThumb != null && !cachedThumb.isRecycled) {
                Image(
                    bitmap = cachedThumb.asImageBitmap(),
                    contentDescription = "Texture Preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .border(1.dp, ElectricCyan, RoundedCornerShape(btnRadius))
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ElectricCyan.copy(alpha = 0.16f))
                    .border(1.dp, ElectricCyan, RoundedCornerShape(btnRadius))
                    .clickable {
                        onIntent(WorkspaceIntent.RequestPickShapeTexture(activeLayer.id))
                        onPickShapeTexture()
                    }
                    .padding(horizontal = 10.dp)
                    .testTag("btn_modular_pick_texture"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (hasTexture) "Replace Image" else "+ Pick Image Texture",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan,
                    fontWeight = FontWeight.Bold
                )
            }
            if (hasTexture) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                        .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.RemoveShapeTexture) }
                        .padding(horizontal = 10.dp)
                        .testTag("btn_modular_remove_texture"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Remove",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFEF4444),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (hasTexture) {
            HorizontalRulerScrubber(
                label = "Texture Scale",
                value = tex.scalePct,
                valueRange = 20f..300f,
                sensitivityPerPx = 0.6f,
                unitSuffix = "%",
                accentColor = ElectricCyan,
                onLiveChange = { pct ->
                    transientGesture?.updateInspectorShapeTexture(activeLayer.id, scalePct = pct)
                },
                onCommit = { pct ->
                    transientGesture?.clear()
                    onIntent(WorkspaceIntent.UpdateShapeTexture(scalePct = pct, recordUndo = true))
                },
                testTag = "ruler_texture_scale"
            )
            HorizontalRulerScrubber(
                label = "Texture Opacity",
                value = tex.opacityPct,
                valueRange = 0f..100f,
                sensitivityPerPx = 0.4f,
                unitSuffix = "%",
                accentColor = ZenithEmerald,
                onLiveChange = { pct ->
                    transientGesture?.updateInspectorShapeTexture(activeLayer.id, opacityPct = pct)
                },
                onCommit = { pct ->
                    transientGesture?.clear()
                    onIntent(WorkspaceIntent.UpdateShapeTexture(opacityPct = pct, recordUndo = true))
                },
                testTag = "ruler_texture_opacity"
            )
        }
    }
}
