package com.zenith.studio.presentation.tools.transform

import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.ShapeCategory
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.domain.rendering.ComposePaintCache
import com.zenith.studio.presentation.workspace.WorkspaceIntent

private val QUICK_CONSOLIDATED_PRESETS = listOf(
    ShapeKind.RECTANGLE,
    ShapeKind.ROUNDED_RECT,
    ShapeKind.CUT_CORNER_SQUARE,
    ShapeKind.TRAPEZOID,
    ShapeKind.TRIANGLE,
    ShapeKind.DIAMOND,
    ShapeKind.PENTAGON,
    ShapeKind.HEXAGON,
    ShapeKind.OCTAGON
)

@Immutable
private sealed interface ShapeGridEntry {
    val id: String
    val contentType: String

    @Immutable
    data class SectionHeader(val category: ShapeCategory) : ShapeGridEntry {
        override val id: String = "header_${category.name}"
        override val contentType: String = "shape_category_header"
    }

    @Immutable
    data class ShapeItem(val kind: ShapeKind) : ShapeGridEntry {
        override val id: String = kind.id
        override val contentType: String = "shape_preview_tile"
    }
}

private val CORE_CATEGORY_BRUSH = Brush.linearGradient(
    colors = listOf(Color(0xFF38BDF8), Color(0xFF818CF8))
)
private val CREATIVE_CATEGORY_BRUSH = Brush.linearGradient(
    colors = listOf(Color(0xFFF472B6), Color(0xFFA78BFA))
)
private val HUD_CATEGORY_BRUSH = Brush.linearGradient(
    colors = listOf(Color(0xFF00E5FF), Color(0xFF10B981))
)
private val REFERENCE_CATEGORY_BRUSH = Brush.linearGradient(
    colors = listOf(Color(0xFFFBBF24), Color(0xFFF97316))
)

@Composable
fun ShapesCatalogModal(
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf<ShapeCategory?>(null) } // null = All 4 sections
    var searchQuery by remember { mutableStateOf("") }

    val density = LocalDensity.current
    val previewBoxSizePx = with(density) { 64.dp.toPx() }
    val previewPadPx = 4f

    // Pre-compute and cache all 64x64 dp vector Path previews once in a remember LruCache
    // so scrolling the Shapes modal does zero math on the UI thread.
    val precomputedPreviewCache = remember(previewBoxSizePx) {
        val localCache = object : LruCache<String, Path>(96) {
            override fun sizeOf(key: String, value: Path): Int = 1
        }
        ComposePaintCache.prewarmAllShapePreviews(previewBoxSizePx, previewPadPx)
        for (kind in ShapeKind.catalogEntries) {
            localCache.put(
                kind.id,
                ComposePaintCache.getOrBuildShapePreviewPath(
                    kind = kind,
                    widthPx = previewBoxSizePx,
                    heightPx = previewBoxSizePx,
                    padPx = previewPadPx
                )
            )
        }
        localCache
    }

    val catalogShapes = remember { ShapeKind.catalogEntries }
    val gridEntries = remember(selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase()
        buildList {
            for (cat in ShapeCategory.entries) {
                if (selectedCategory != null && selectedCategory != cat) continue
                val matching = catalogShapes.filter { shape ->
                    shape.category == cat && (
                        q.isEmpty() ||
                            shape.label.lowercase().contains(q) ||
                            shape.canonicalShapeId.lowercase().contains(q)
                        )
                }
                if (matching.isNotEmpty()) {
                    add(ShapeGridEntry.SectionHeader(cat))
                    matching.forEach { add(ShapeGridEntry.ShapeItem(it)) }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(24.dp))
                .padding(18.dp)
                .testTag("shapes_catalog_modal"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Shapes",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("btn_shapes_modal_close")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Shapes Modal", tint = TextSecondary)
                }
            }

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search shapes...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shapes_modal_search_input")
            )

            // 4 Category Tabs + All tab in LazyRow with stable keys and contentTypes
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "cat_all", contentType = "shape_category_tab") {
                    CategoryTabChip(
                        label = "All (${catalogShapes.size})",
                        selected = selectedCategory == null,
                        tag = "shapes_cat_tab_all",
                        onClick = { selectedCategory = null }
                    )
                }
                items(
                    items = ShapeCategory.entries,
                    key = { it.name },
                    contentType = { "shape_category_tab" }
                ) { cat ->
                    val count = remember(cat) { catalogShapes.count { it.category == cat } }
                    CategoryTabChip(
                        label = "${cat.label} ($count)",
                        selected = selectedCategory == cat,
                        tag = "shapes_cat_tab_${cat.name.lowercase()}",
                        onClick = { selectedCategory = cat }
                    )
                }
            }

            // Quick Consolidated Morph Presets (linked to smart_rectangle & parametric_polygon)
            if (searchQuery.isBlank() && (selectedCategory == null || selectedCategory == ShapeCategory.CORE_PARAMETRIC)) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(
                        items = QUICK_CONSOLIDATED_PRESETS,
                        key = { it.id },
                        contentType = { "shape_quick_preset_chip" }
                    ) { preset ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(CardSurface)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                .clickable {
                                    onIntent(WorkspaceIntent.AddShapeLayer(preset))
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("shape_quick_preset_${preset.name.lowercase()}")
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // LazyVerticalGrid of 64x64dp Pre-Cached Vector Previews with stable key & contentType
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .testTag("lazy_grid_shapes_catalog"),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = gridEntries,
                    key = { it.id },
                    span = { entry ->
                        when (entry) {
                            is ShapeGridEntry.SectionHeader -> GridItemSpan(3)
                            is ShapeGridEntry.ShapeItem -> GridItemSpan(1)
                        }
                    },
                    contentType = { it.contentType }
                ) { entry ->
                    when (entry) {
                        is ShapeGridEntry.SectionHeader -> {
                            Text(
                                text = entry.category.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenithEmerald,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        is ShapeGridEntry.ShapeItem -> {
                            val shapeKind = entry.kind
                            val cachedPath = remember(shapeKind.id, previewBoxSizePx) {
                                precomputedPreviewCache.get(shapeKind.id)
                                    ?: ComposePaintCache.getOrBuildShapePreviewPath(
                                        kind = shapeKind,
                                        widthPx = previewBoxSizePx,
                                        heightPx = previewBoxSizePx,
                                        padPx = previewPadPx
                                    )
                            }
                            ShapePreviewTile(
                                kind = shapeKind,
                                precomputedPath = cachedPath,
                                onClick = {
                                    onIntent(WorkspaceIntent.AddShapeLayer(shapeKind))
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .testTag("btn_shapes_modal_cancel"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryTabChip(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ActiveBorderWhite else CardSurface)
            .border(1.dp, if (selected) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) ObsidianBackground else TextSecondary,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
fun ShapePreviewTile(
    kind: ShapeKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    precomputedPath: Path? = null
) {
    val density = LocalDensity.current
    val boxSizePx = with(density) { 64.dp.toPx() }
    val cachedPath = remember(kind.id, boxSizePx, precomputedPath) {
        precomputedPath ?: ComposePaintCache.getOrBuildShapePreviewPath(
            kind = kind,
            widthPx = boxSizePx,
            heightPx = boxSizePx,
            padPx = 4f
        )
    }
    val categoryBrush = remember(kind.category) {
        when (kind.category) {
            ShapeCategory.CORE_PARAMETRIC -> CORE_CATEGORY_BRUSH
            ShapeCategory.CREATIVE_BADGES -> CREATIVE_CATEGORY_BRUSH
            ShapeCategory.FUTURISTIC_HUDS -> HUD_CATEGORY_BRUSH
            ShapeCategory.REFERENCE_ACCENTS -> REFERENCE_CATEGORY_BRUSH
        }
    }

    Column(
        modifier = modifier
            .height(102.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) CardSurfaceElevated else CardSurface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp)
            .testTag("shape_modal_tile_${kind.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Pre-computed & LruCache-cached 64x64 dp vector preview box (zero math on UI thread during scroll)
        Canvas(modifier = Modifier.size(64.dp)) {
            drawPath(path = cachedPath, brush = categoryBrush)
        }
        Text(
            text = kind.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (isSelected) ZenithEmerald else TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

