package com.zenith.studio.presentation.tools.text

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.FontAssetItem
import com.zenith.studio.data.models.FontCatalog
import com.zenith.studio.domain.rendering.LazyFontTypefaceCache
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import kotlinx.coroutines.delay

/**
 * Virtualized Custom & Downloaded Font Selector (`SelectTypographyFontSection.kt`).
 *
 * - Purges all bundled fake/alias fonts (`BUNDLED STUDIO FONTS` removed).
 * - Uses a bounded `LazyColumn` (`key = { it.id }`, `contentType = { "font_item" }`) with
 *   asynchronous `LazyFontTypefaceCache.loadAsync` (`delay(16L)`) so scrolling through
 *   thousands or 1,000,000 indexed fonts never blocks the main UI thread.
 */
@Composable
fun SelectTypographyFontSection(
    activeFontAssetId: String,
    favoriteFontIds: Set<String>,
    importedFonts: List<FontAssetItem>,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = com.zenithstudio.text.FontLibraryRepository.FILTER_BUCKETS

    fun matchesFilter(item: FontAssetItem): Boolean {
        return com.zenithstudio.text.FontLibraryRepository.matchesBucket(
            item = item,
            selectedBucket = selectedCategory,
            searchQuery = searchQuery
        )
    }

    val favoriteItems = remember(importedFonts, favoriteFontIds, searchQuery, selectedCategory) {
        importedFonts.filter { it.id in favoriteFontIds && matchesFilter(it) }
    }
    val filteredImported = remember(importedFonts, searchQuery, selectedCategory) {
        importedFonts.filter { matchesFilter(it) }
    }

    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header + "+ Import Font" button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Select Typography Font",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ZenithEmerald)
                    .clickable { onIntent(WorkspaceIntent.SetFontEngineModalOpen(true)) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("btn_import_font_modal"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Add, contentDescription = "Import Font", tint = ObsidianBackground, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Import Font",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianBackground,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Search input: "Search font family name..."
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search font family name...", color = TextMuted, style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp)) },
            singleLine = true,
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
                .testTag("input_search_font_family")
        )

        // Category filter pills: All, Imported, Sans-Serif, Serif, Monospace, Script, Display
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                val isSelected = selectedCategory == cat
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (isSelected) ZenithEmerald else CardSurface)
                        .border(borderW, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { selectedCategory = cat }
                        .padding(horizontal = 12.dp)
                        .testTag("font_cat_${cat.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = cat,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // FAVORITE FONTS
        FontCategorySectionHeader(
            icon = Icons.Default.Favorite,
            iconTint = CoralDanger,
            title = "FAVORITE FONTS"
        )
        if (favoriteItems.isEmpty()) {
            EmptyFontCategoryBox(
                text = "No favorite fonts yet. Tap the heart icon next to any font to save it here."
            )
        } else {
            favoriteItems.forEach { font ->
                FontPreviewCard(
                    font = font,
                    isSelected = activeFontAssetId == font.id,
                    isFavorite = true,
                    onSelect = { onIntent(WorkspaceIntent.SelectTypographyFont(font)) },
                    onToggleFavorite = { onIntent(WorkspaceIntent.ToggleFavoriteFont(font.id)) }
                )
            }
        }

        // IMPORTED & DOWNLOADED CUSTOM FONTS (Virtualized LazyColumn)
        FontCategorySectionHeader(
            icon = Icons.Default.Folder,
            iconTint = AmberHandleGold,
            title = "IMPORTED & CUSTOM FONTS (${filteredImported.size})"
        )
        if (filteredImported.isEmpty()) {
            EmptyFontCategoryBox(
                text = "No custom fonts yet. Tap 'Import Font' above to download from Web Font Browser (DaFont, FontSpace, Google Fonts) or scan local storage."
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .testTag("lazy_custom_font_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = filteredImported,
                    key = { it.id },
                    contentType = { "font_item" }
                ) { font ->
                    FontPreviewCard(
                        font = font,
                        isSelected = activeFontAssetId == font.id,
                        isFavorite = font.id in favoriteFontIds,
                        onSelect = { onIntent(WorkspaceIntent.SelectTypographyFont(font)) },
                        onToggleFavorite = { onIntent(WorkspaceIntent.ToggleFavoriteFont(font.id)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FontCategorySectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(13.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
private fun EmptyFontCategoryBox(text: String) {
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface.copy(alpha = 0.65f))
            .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
    }
}

@Composable
private fun FontPreviewCard(
    font: FontAssetItem,
    isSelected: Boolean,
    isFavorite: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    var cacheEpoch by remember(font.id, font.customFilePath) { mutableIntStateOf(0) }
    LaunchedEffect(font.customFilePath) {
        val path = font.customFilePath
        if (!path.isNullOrBlank() && LazyFontTypefaceCache.getImmediate(path) == null) {
            delay(16L) // Only load when item stays visible for >= 1 frame (16ms), cancelled automatically during fast fling
            if (LazyFontTypefaceCache.loadAsync(path) != null) {
                cacheEpoch++
            }
        }
    }
    val composeFont = remember(font.id, font.customFilePath, cacheEpoch) {
        FontCatalog.resolveComposeFontFamily(font)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(if (isSelected) CardSurfaceElevated else CardSurface)
            .border(
                width = borderW,
                color = if (borderW <= 0.dp) Color.Transparent else if (isSelected) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(cardRadius)
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("font_card_${font.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = font.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = font.category,
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenithEmerald
                )
            }
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(32.dp).testTag("btn_fav_font_${font.id}")
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorite Font",
                    tint = if (isFavorite) CoralDanger else TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = "Aa Bb Cc 123 - The quick brown fox jumps over the lazy dog",
            fontFamily = composeFont,
            fontSize = 12.sp,
            color = TextSecondary
        )
    }
}
