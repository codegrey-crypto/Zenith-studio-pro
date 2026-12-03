package com.zenith.studio.presentation.tools.fx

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.PdfOrangeAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.FxCatalogItem
import com.zenith.studio.data.models.FxCategory

@Composable
fun FxLibraryBrowserModal(
    favoriteIds: Set<String>,
    recentIds: List<String>,
    onAddFx: (FxCatalogItem) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(FxCategory.ALL) }

    val filteredItems = remember(searchQuery, selectedCategory, favoriteIds, recentIds) {
        FxCatalog.ALL_ITEMS.filter { item ->
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.subtitle.contains(searchQuery, ignoreCase = true)
            val matchesCat = when (selectedCategory) {
                FxCategory.ALL -> true
                FxCategory.FAVORITES -> item.typeId in favoriteIds
                FxCategory.RECENT -> item.typeId in recentIds
                else -> item.category == selectedCategory
            }
            matchesQuery && matchesCat
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
        val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(580.dp)
                .clip(RoundedCornerShape(cardRadius))
                .background(ObsidianBackground)
                .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "FX Library Browser", style = MaterialTheme.typography.titleLarge, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(text = "Select any filter below to apply it to your stack", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search filters (e.g. Blur, Gaussian, Pinch...)", color = TextMuted) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(btnRadius),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ActiveBorderWhite,
                    unfocusedBorderColor = HairlineBorder,
                    focusedContainerColor = CardSurface,
                    unfocusedContainerColor = CardSurface
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FxCategory.entries.forEach { cat ->
                    val isSel = selectedCategory == cat
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (isSel) ActiveBorderWhite else CardSurface)
                            .border(1.dp, if (isSel) ActiveBorderWhite else HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = cat.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSel) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredItems.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        Text(text = "No match found for options in library", style = MaterialTheme.typography.bodyLarge, color = TextMuted, textAlign = TextAlign.Center)
                    }
                } else {
                    filteredItems.forEach { item ->
                        val isFav = item.typeId in favoriteIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(cardRadius))
                                .background(CardSurface)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
                                .clickable { onAddFx(item) }
                                .padding(14.dp)
                                .testTag("fx_catalog_item_${item.typeId}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.foundation.Canvas(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(cardRadius))
                                    .background(ObsidianBackground)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
                            ) {
                                with(com.zenith.studio.presentation.startup.StudioPrewarmCache) {
                                    drawFxThumbnailPrimitive(item)
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = item.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(text = item.subtitle, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            IconButton(onClick = { onToggleFavorite(item.typeId) }) {
                                Icon(
                                    imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = if (isFav) CoralDanger else TextSecondary
                                )
                            }
                            IconButton(onClick = { onAddFx(item) }) {
                                Icon(Icons.Default.Add, contentDescription = "Apply Filter", tint = TextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

