package com.zenith.studio.presentation.tools.inspector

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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.FormatShapes
import androidx.compose.material.icons.filled.Grid4x4
import androidx.compose.material.icons.filled.JoinInner
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LayersSheetAnchor
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent

private data class HubTileSpec(
    val title: String,
    val icon: ImageVector,
    val accent: Color,
    val testTag: String,
    val onClick: () -> Unit
)

/**
 * Dynamically packs visible Hub tiles into full `4 x 2` (8-tile) pages so Page 1 is always
 * 8/8 full before spilling onto Page 2 with zero blank orphan slots.
 */
internal fun <T> packHubTilesIntoPages(tiles: List<T>, pageSize: Int = 8): List<List<T>> {
    if (tiles.isEmpty()) return emptyList()
    return tiles.chunked(pageSize.coerceAtLeast(1))
}

/**
 * Auto-Packed Swipeable Layer Action Hub.
 * Dynamically packs all visible category tiles into full 8-tile (4 x 2) grids with compact density.
 */
@Composable
fun LayerActionHub(
    activeLayer: LayerModel?,
    initialPage: Int = 0,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxSheetHeight = LocalToolPanelMaxHeightDp.current
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("layer_action_hub"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeLayer?.name ?: "LAYER HUB",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = activeLayer?.let { "${it.kind.name} • Swipe for more tools" }
                        ?: "Select a layer to inspect its properties",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextMuted,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable { onIntent(WorkspaceIntent.CollapseInspector) }
                    .testTag("layer_hub_close_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Collapse Layer Hub",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        if (activeLayer == null) {
            // Empty state with actionable CTAs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(ZenithEmerald)
                        .clickable { onIntent(WorkspaceIntent.SetShapesBrowserModalOpen(true)) }
                        .padding(horizontal = 12.dp)
                        .testTag("hub_empty_add_shape_btn"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = ObsidianBackground,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Add Shape",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianBackground,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.OpenLayersSheet(LayersSheetAnchor.BOTTOM)) }
                        .padding(horizontal = 12.dp)
                        .testTag("hub_empty_open_layers_btn"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Open Layers",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            return@Column
        }

        val optionsTile = when (activeLayer.kind) {
            LayerKind.TEXT -> HubTileSpec(
                title = "Text Options",
                icon = Icons.Default.FormatShapes,
                accent = ElectricCyan,
                testTag = "hub_tile_text_options",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.EDIT_TEXT)) }
            )
            LayerKind.GROUP -> HubTileSpec(
                title = "Group Options",
                icon = Icons.Default.Layers,
                accent = ElectricCyan,
                testTag = "hub_tile_group_options",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.EDIT_GROUP)) }
            )
            LayerKind.BEZIER -> HubTileSpec(
                title = "Path Options",
                icon = Icons.Default.Create,
                accent = ElectricCyan,
                testTag = "hub_tile_path_options",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.PEN_STUDIO)) }
            )
            else -> HubTileSpec(
                title = "Shape Options",
                icon = Icons.Default.Category,
                accent = ElectricCyan,
                testTag = "hub_tile_shape_options",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.SHAPES_PICKER)) }
            )
        }

        val page1Tiles = listOf(
            HubTileSpec(
                title = "Fill & Color",
                icon = Icons.Default.Palette,
                accent = ZenithEmerald,
                testTag = "hub_tile_fill_color",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.COLOR_FILL)) }
            ),
            HubTileSpec(
                title = "Frame & Shadow",
                icon = Icons.Default.AutoAwesome,
                accent = ElectricCyan,
                testTag = "hub_tile_frame_shadow",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.BORDER_SHADOW, "border")) }
            ),
            HubTileSpec(
                title = "Opacity & Blend",
                icon = Icons.Default.Tune,
                accent = ZenithEmerald,
                testTag = "hub_tile_blend",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.BLEND_MODE)) }
            ),
            HubTileSpec(
                title = "Transform",
                icon = Icons.Default.OpenWith,
                accent = ElectricCyan,
                testTag = "hub_tile_transform",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.TRANSFORM, "move")) }
            ),
            optionsTile,
            HubTileSpec(
                title = "Presets",
                icon = Icons.Default.Style,
                accent = ZenithEmerald,
                testTag = "hub_tile_presets",
                onClick = {
                    if (activeLayer.kind == LayerKind.TEXT) {
                        onIntent(WorkspaceIntent.SetTextPresetsModalOpen(true))
                    } else {
                        onIntent(WorkspaceIntent.SetEffectPresetModalOpen(true))
                    }
                }
            ),
            HubTileSpec(
                title = "Effects",
                icon = Icons.Default.AutoFixHigh,
                accent = ElectricCyan,
                testTag = "hub_tile_effects",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.EFFECTS)) }
            )
        )

        val page2Tiles = listOf(
            HubTileSpec(
                title = if (!activeLayer.procedural3DStateJson.isNullOrBlank()) "Re-Edit 3D Model" else "3D Layer",
                icon = Icons.Default.ViewInAr,
                accent = ElectricCyan,
                testTag = "hub_tile_3d_layer",
                onClick = {
                    if (!activeLayer.procedural3DStateJson.isNullOrBlank()) {
                        onIntent(
                            WorkspaceIntent.OpenProcedural3DStudio(
                                editingLayerId = activeLayer.id,
                                initialStateJson = activeLayer.procedural3DStateJson
                            )
                        )
                    } else if (!activeLayer.text3DStateJson.isNullOrBlank() || activeLayer.kind == LayerKind.TEXT) {
                        onIntent(
                            WorkspaceIntent.OpenText3DStudio(
                                editingLayerId = activeLayer.id.takeIf { !activeLayer.text3DStateJson.isNullOrBlank() },
                                initialStateJson = activeLayer.text3DStateJson
                            )
                        )
                    } else {
                        onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.VISUALS_ADJUST))
                    }
                }
            ),
            HubTileSpec(
                title = "Crop",
                icon = Icons.Default.Crop,
                accent = ZenithEmerald,
                testTag = "hub_tile_crop",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.VISUALS_ADJUST)) }
            ),
            HubTileSpec(
                title = "Perspective",
                icon = Icons.Default.CropFree,
                accent = ElectricCyan,
                testTag = "hub_tile_perspective",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.PERSPECTIVE_FORM)) }
            ),
            HubTileSpec(
                title = "Mesh Warp",
                icon = Icons.Default.Grid4x4,
                accent = ZenithEmerald,
                testTag = "hub_tile_mesh",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.MESH_FORM)) }
            ),
            HubTileSpec(
                title = "Bezier Pen",
                icon = Icons.Default.Create,
                accent = ElectricCyan,
                testTag = "hub_tile_bezier",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.PEN_STUDIO)) }
            ),
            HubTileSpec(
                title = "Shape Builder",
                icon = Icons.Default.JoinInner,
                accent = ZenithEmerald,
                testTag = "hub_tile_shape_builder",
                onClick = { onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.SHAPE_BUILDER_SHEET)) }
            )
        )

        val pages = packHubTilesIntoPages(page1Tiles + page2Tiles, pageSize = 8)
        val pageCount = pages.size.coerceAtLeast(1)
        val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, pageCount - 1)) { pageCount }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("layer_hub_pager")
        ) { page ->
            val tiles = pages.getOrElse(page) { emptyList() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tiles.chunked(4).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowTiles.forEach { tile ->
                            HubCategoryTile(
                                tile = tile,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat((4 - rowTiles.size).coerceAtLeast(0)) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Page indicator dots
        if (pageCount > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(pageCount) { idx ->
                    val active = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = if (active) 16.dp else 5.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(if (active) ZenithEmerald else TextMuted.copy(alpha = 0.45f))
                    )
                }
            }
        }
    }
}

@Composable
private fun HubCategoryTile(
    tile: HubTileSpec,
    modifier: Modifier = Modifier
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    Column(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = tile.onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag(tile.testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = tile.icon,
            contentDescription = tile.title,
            tint = tile.accent,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = tile.title,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
