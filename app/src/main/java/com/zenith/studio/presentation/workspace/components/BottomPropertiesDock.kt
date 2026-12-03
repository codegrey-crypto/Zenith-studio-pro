package com.zenith.studio.presentation.workspace.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.FormatShapes
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ViewportTransform
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.WorkspaceIntent

@Composable
fun BottomPropertiesDock(
    activeLayer: LayerModel?,
    activeSheet: BottomInspectorSheet,
    isHubOpen: Boolean = false,
    isRetracted: Boolean = false,
    viewport: ViewportTransform = ViewportTransform(),
    getViewport: () -> ViewportTransform = { viewport },
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    var showNoLayerPrompt by remember { mutableStateOf(false) }

    LaunchedEffect(activeLayer?.id) {
        if (activeLayer != null) {
            showNoLayerPrompt = false
        }
    }

    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp > configuration.screenHeightDp
    val shelfBottomPadding = if (isLandscape) 2.dp else 12.dp
    val shelfVerticalPadding = if (isLandscape) 2.dp else 4.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val iconSize = com.example.ui.theme.StudioThemeManager.uiToolbarIconSizeDp.dp

    val contextualItems = remember(activeLayer?.kind) {
        when (activeLayer?.kind) {
            LayerKind.TEXT -> listOf(
                Triple(BottomInspectorSheet.COLOR_FILL, Icons.Default.Palette, "Color & Fill"),
                Triple(BottomInspectorSheet.BLEND_MODE, Icons.Default.Tune, "Blend"),
                Triple(BottomInspectorSheet.BORDER_SHADOW, Icons.Default.AutoAwesome, "Border & Sh..."),
                Triple(BottomInspectorSheet.TRANSFORM, Icons.Default.OpenWith, "Transform"),
                Triple(BottomInspectorSheet.EDIT_TEXT, Icons.Default.FormatShapes, "Edit Text"),
                Triple(BottomInspectorSheet.EFFECTS, Icons.Default.AutoFixHigh, "Effects")
            )
            LayerKind.SHAPE -> listOf(
                Triple(BottomInspectorSheet.COLOR_FILL, Icons.Default.Palette, "Color & Fill"),
                Triple(BottomInspectorSheet.BLEND_MODE, Icons.Default.Tune, "Blend"),
                Triple(BottomInspectorSheet.BORDER_SHADOW, Icons.Default.AutoAwesome, "Border & Sh..."),
                Triple(BottomInspectorSheet.TRANSFORM, Icons.Default.OpenWith, "Transform"),
                Triple(BottomInspectorSheet.SHAPES_PICKER, Icons.Default.FormatShapes, "Edit Shape"),
                Triple(BottomInspectorSheet.EFFECTS, Icons.Default.AutoFixHigh, "Effects")
            )
            LayerKind.BEZIER -> listOf(
                Triple(BottomInspectorSheet.COLOR_FILL, Icons.Default.Palette, "Color & Fill"),
                Triple(BottomInspectorSheet.BLEND_MODE, Icons.Default.Tune, "Blend"),
                Triple(BottomInspectorSheet.BORDER_SHADOW, Icons.Default.AutoAwesome, "Border & Sh..."),
                Triple(BottomInspectorSheet.TRANSFORM, Icons.Default.OpenWith, "Transform"),
                Triple(BottomInspectorSheet.PEN_STUDIO, Icons.Default.FormatShapes, "Edit Shape"),
                Triple(BottomInspectorSheet.EFFECTS, Icons.Default.AutoFixHigh, "Effects")
            )
            LayerKind.GROUP -> listOf(
                Triple(BottomInspectorSheet.EDIT_GROUP, Icons.Default.FormatShapes, "Edit Group"),
                Triple(BottomInspectorSheet.BLEND_MODE, Icons.Default.Tune, "Blend"),
                Triple(BottomInspectorSheet.BORDER_SHADOW, Icons.Default.AutoAwesome, "Border & Sh..."),
                Triple(BottomInspectorSheet.TRANSFORM, Icons.Default.OpenWith, "Transform"),
                Triple(BottomInspectorSheet.EFFECTS, Icons.Default.AutoFixHigh, "Effects")
            )
            else -> listOf(
                Triple(BottomInspectorSheet.COLOR_FILL, Icons.Default.Palette, "Color & Fill"),
                Triple(BottomInspectorSheet.BLEND_MODE, Icons.Default.Tune, "Blend"),
                Triple(BottomInspectorSheet.BORDER_SHADOW, Icons.Default.AutoAwesome, "Border & Sh..."),
                Triple(BottomInspectorSheet.TRANSFORM, Icons.Default.OpenWith, "Transform"),
                Triple(BottomInspectorSheet.EFFECTS, Icons.Default.AutoFixHigh, "Effects")
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianBackground)
            .padding(bottom = shelfBottomPadding)
    ) {
        // State 2 Banner: Tapping Parameters with No Layer Active (GPU hardware-layer slide transition, no layout-size animation)
        AnimatedVisibility(
            visible = showNoLayerPrompt && activeLayer == null,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                initialOffsetY = { it / 2 }
            ) + fadeIn(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                targetOffsetY = { it / 2 }
            ) + fadeOut(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(cardRadius))
                    .background(CardSurface)
                    .border(1.dp, ZenithEmerald.copy(alpha = 0.6f), RoundedCornerShape(cardRadius))
                    .clickable { showNoLayerPrompt = false }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("banner_select_layer_first"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Select Canvas Layer First",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        val rawBottomBarHeight = com.example.ui.theme.StudioThemeManager.uiBottomBarHeightDp.dp
        val bottomBarHeight = if (isLandscape) rawBottomBarHeight.coerceAtLeast(44.dp) else rawBottomBarHeight.coerceAtLeast(56.dp)
        val chipHeight = (bottomBarHeight - shelfVerticalPadding * 2).coerceIn(38.dp, 54.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(bottomBarHeight)
                .background(ElevatedSlate)
                .let { if (borderW > 0.dp) it.border(borderW, HairlineBorder) else it }
                .padding(horizontal = 8.dp, vertical = shelfVerticalPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Zoom & Collapse Controls (-, +, <) when expanded, or single > expand button when retracted
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isRetracted) {
                    ZoomMiniButton(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Expand Zoom Controls",
                        onClick = { onIntent(WorkspaceIntent.SetBottomBarRetracted(false)) },
                        testTag = "btn_zoom_collapse"
                    )
                } else {
                    ZoomMiniButton(
                        icon = Icons.Default.Remove,
                        contentDescription = "Zoom Out",
                        onClick = {
                            val vp = getViewport()
                            onIntent(
                                WorkspaceIntent.UpdateViewport(
                                    zoom = (vp.zoom - 0.15f).coerceAtLeast(0.1f),
                                    panX = vp.panX,
                                    panY = vp.panY,
                                    rotation = vp.rotation
                                )
                            )
                        },
                        testTag = "btn_zoom_out"
                    )
                    ZoomMiniButton(
                        icon = Icons.Default.Add,
                        contentDescription = "Zoom In",
                        onClick = {
                            val vp = getViewport()
                            onIntent(
                                WorkspaceIntent.UpdateViewport(
                                    zoom = (vp.zoom + 0.15f).coerceAtMost(10f),
                                    panX = vp.panX,
                                    panY = vp.panY,
                                    rotation = vp.rotation
                                )
                            )
                        },
                        testTag = "btn_zoom_in"
                    )
                    ZoomMiniButton(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Retract Zoom Controls",
                        onClick = { onIntent(WorkspaceIntent.SetBottomBarRetracted(true)) },
                        testTag = "btn_zoom_collapse"
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Right: Contextual State 1 (No Layer Selected -> PARAMETERS button) vs State 3 (Layer Selected -> Action Icons)
            if (activeLayer == null) {
                Row(
                    modifier = Modifier
                        .height(chipHeight)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isHubOpen) ActiveBorderWhite else CardSurface)
                        .let {
                            if (borderW > 0.dp) {
                                it.border(
                                    width = borderW,
                                    color = if (isHubOpen) ZenithEmerald else HairlineBorder,
                                    shape = RoundedCornerShape(btnRadius)
                                )
                            } else it
                        }
                        .clickable {
                            if (isHubOpen) {
                                onIntent(WorkspaceIntent.CollapseInspector)
                            } else {
                                onIntent(WorkspaceIntent.OpenInspectorHub(0))
                            }
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("btn_bottom_parameters_collapsed"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Parameters",
                        tint = if (isHubOpen) ObsidianBackground else ZenithEmerald,
                        modifier = Modifier.size((iconSize - 2.dp).coerceAtLeast(12.dp))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "PARAMETERS",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isHubOpen) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockActionChip(
                        icon = Icons.Default.Tune,
                        label = "Hub",
                        isSelected = isHubOpen,
                        onClick = {
                            if (isHubOpen) {
                                onIntent(WorkspaceIntent.CollapseInspector)
                            } else {
                                onIntent(WorkspaceIntent.OpenInspectorHub(0))
                            }
                        },
                        testTag = "bottom_dock_layer_hub"
                    )
                    if (!activeLayer.text3DStateJson.isNullOrBlank()) {
                        DockActionChip(
                            icon = Icons.Default.ViewInAr,
                            label = "Edit 3D Text",
                            isSelected = true,
                            onClick = {
                                onIntent(
                                    WorkspaceIntent.OpenText3DStudio(
                                        editingLayerId = activeLayer.id,
                                        initialStateJson = activeLayer.text3DStateJson
                                    )
                                )
                            },
                            testTag = "bottom_dock_edit_3d_text"
                        )
                    }
                    if (!activeLayer.procedural3DStateJson.isNullOrBlank()) {
                        DockActionChip(
                            icon = Icons.Default.ViewInAr,
                            label = "Re-Edit 3D Model",
                            isSelected = true,
                            onClick = {
                                onIntent(
                                    WorkspaceIntent.OpenProcedural3DStudio(
                                        editingLayerId = activeLayer.id,
                                        initialStateJson = activeLayer.procedural3DStateJson
                                    )
                                )
                            },
                            testTag = "bottom_dock_reedit_3d_model"
                        )
                    }
                    contextualItems.forEach { (sheet, icon, label) ->
                        val isSelected = activeSheet == sheet
                        DockActionChip(
                            icon = icon,
                            label = label,
                            isSelected = isSelected,
                            onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(sheet)) },
                            testTag = "bottom_dock_${sheet.name.lowercase()}"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomMiniButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String
) {
    val bottomBarHeight = com.example.ui.theme.StudioThemeManager.uiBottomBarHeightDp.dp
    val btnSize = (bottomBarHeight - 12.dp).coerceIn(26.dp, 48.dp)
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val iconSize = com.example.ui.theme.StudioThemeManager.uiToolbarIconSizeDp.dp
    Box(
        modifier = Modifier
            .size(btnSize)
            .clip(RoundedCornerShape(btnRadius))
            .background(CardSurface)
            .let { if (borderW > 0.dp) it.border(borderW, HairlineBorder, RoundedCornerShape(btnRadius)) else it }
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = TextSecondary,
            modifier = Modifier.size((iconSize - 2.dp).coerceAtLeast(12.dp))
        )
    }
}

@Composable
private fun DockActionChip(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp > configuration.screenHeightDp
    val rawBottomBarHeight = com.example.ui.theme.StudioThemeManager.uiBottomBarHeightDp.dp
    val bottomBarHeight = if (isLandscape) rawBottomBarHeight.coerceAtLeast(44.dp) else rawBottomBarHeight.coerceAtLeast(56.dp)
    val chipHeight = (bottomBarHeight - if (isLandscape) 4.dp else 8.dp).coerceIn(38.dp, 54.dp)
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val iconSize = com.example.ui.theme.StudioThemeManager.uiToolbarIconSizeDp.dp
    val labelScale = (com.example.ui.theme.StudioThemeManager.sidebarLabelFontScalePct / 100f).coerceIn(0.75f, 1.2f)
    Row(
        modifier = Modifier
            .height(chipHeight)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (isSelected) ActiveBorderWhite else CardSurface)
            .let {
                if (borderW > 0.dp) {
                    it.border(
                        width = borderW,
                        color = if (isSelected) ActiveBorderWhite else HairlineBorder,
                        shape = RoundedCornerShape(btnRadius)
                    )
                } else it
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isSelected) ObsidianBackground else TextSecondary,
            modifier = Modifier.size((iconSize - 3.dp).coerceAtLeast(11.dp))
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = androidx.compose.ui.unit.TextUnit(11f * labelScale, androidx.compose.ui.unit.TextUnitType.Sp)
            ),
            color = if (isSelected) ObsidianBackground else TextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

