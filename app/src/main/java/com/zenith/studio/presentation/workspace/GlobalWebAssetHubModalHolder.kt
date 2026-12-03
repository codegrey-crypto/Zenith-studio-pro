package com.zenith.studio.presentation.workspace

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterCenterFocus
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Interests
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.data.repository.AssetIngestionRepository
import com.zenith.studio.data.repository.DiscoveredWebImage
import com.zenith.studio.data.repository.SavedElementEntity
import com.zenith.studio.data.repository.SvgAnd3DIconCatalogs
import com.zenith.studio.data.repository.VectorIconSearchResult
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GlobalWebAssetHubModalHolder(
    isOpen: Boolean,
    onIntent: (WorkspaceIntent) -> Unit,
    initialMode: AssetDiscoveryMode = AssetDiscoveryMode.TRANSPARENT_PNGS,
    savedElements: List<SavedElementEntity> = emptyList(),
    isLowRamMode: Boolean = DevicePerformanceProfile.currentProfile.isLowEndDevice
) {
    if (!isOpen) return

    var activeMode by remember(initialMode) { mutableStateOf(initialMode) }
    val modalSurface = if (isLowRamMode) DevicePerformanceProfile.LiteModeModalSurface else ElevatedSlate

    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp

    Dialog(onDismissRequest = { onIntent(WorkspaceIntent.SetWebHubDialogOpen(false)) }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 650.dp)
                .clip(RoundedCornerShape(cardRadius))
                .background(modalSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
                .padding(14.dp)
                .verticalScroll(rememberScrollState())
                .testTag("visual_asset_discovery_modal"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AssetDiscoveryHeader(
                activeMode = activeMode,
                onDismiss = { onIntent(WorkspaceIntent.SetWebHubDialogOpen(false)) }
            )

            // Mode Switcher Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    AssetDiscoveryMode.TRANSPARENT_PNGS to "Cutout PNGs",
                    AssetDiscoveryMode.WEB_IMAGES to "Web Photos",
                    AssetDiscoveryMode.VECTOR_ICONS_2D to "2D Icons (300K+)",
                    AssetDiscoveryMode.STUDIO_ICONS_3D to "3D Icons",
                    AssetDiscoveryMode.SAVED_ELEMENTS to "Saved Elements"
                ).forEach { (mode, label) ->
                    val isSel = activeMode == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (isSel) CardSurfaceElevated else ObsidianBackground)
                            .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable { activeMode = mode }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                            .testTag("asset_mode_tab_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            color = if (isSel) ZenithEmerald else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            when (activeMode) {
                AssetDiscoveryMode.TRANSPARENT_PNGS -> SearchTransparentPngsSheet(onIntent = onIntent)
                AssetDiscoveryMode.WEB_IMAGES -> SearchWebImagesSheet(onIntent = onIntent)
                AssetDiscoveryMode.VECTOR_ICONS_2D -> SearchVectorIconsSheet(onIntent = onIntent)
                AssetDiscoveryMode.STUDIO_ICONS_3D -> Browse3DIconsSheet(onIntent = onIntent)
                AssetDiscoveryMode.SAVED_ELEMENTS -> SavedElementsHubSection(
                    savedElements = savedElements,
                    onIntent = onIntent
                )
                AssetDiscoveryMode.LIGHT_AND_GRUNGE_OVERLAYS -> LightAndGrungeOverlaysSheet(
                    onIntent = onIntent
                )
            }
        }
    }
}

@Composable
private fun AssetDiscoveryHeader(
    activeMode: AssetDiscoveryMode,
    onDismiss: () -> Unit
) {
    val (icon, title, subtitle) = when (activeMode) {
        AssetDiscoveryMode.TRANSPARENT_PNGS -> Triple(
            Icons.Default.FilterCenterFocus,
            "Search Transparent PNGs",
            "Bing • Google • Openverse • Wikimedia • On-Device Auto Background Stripper"
        )
        AssetDiscoveryMode.WEB_IMAGES -> Triple(
            Icons.Default.ImageSearch,
            "Search Web Images & Photos",
            "Bing • Google • Openverse • Wikimedia Commons • Webpage Image Extractor"
        )
        AssetDiscoveryMode.VECTOR_ICONS_2D -> Triple(
            Icons.Default.Interests,
            "Search 2D Vector Icons (300K+)",
            "Iconify REST API • Editable Vector Shape Path (<path>, <circle>, <rect>, <polygon>)"
        )
        AssetDiscoveryMode.STUDIO_ICONS_3D -> Triple(
            Icons.Default.ViewInAr,
            "Browse 3D Studio Icons",
            "CC0 4K 3D Rendered Icons • Dynamic, Front & Isometric • Clay, Color, Gradient, Metallic"
        )
        AssetDiscoveryMode.SAVED_ELEMENTS -> Triple(
            Icons.Default.AutoFixHigh,
            "Saved Studio Elements",
            "Reusable vector components & stamps from your local library"
        )
        AssetDiscoveryMode.LIGHT_AND_GRUNGE_OVERLAYS -> Triple(
            Icons.Default.AutoFixHigh,
            "Light Effects, Streaks & Grunge Overlays",
            "Auto-Blend (Screen / Add for Light Leaks • Overlay / Multiply for Grunge & Film Grain)"
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(icon, contentDescription = null, tint = ZenithEmerald)
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1
                )
            }
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
        }
    }
}

@Composable
fun SearchTransparentPngsSheet(
    onIntent: (WorkspaceIntent) -> Unit
) {
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var autoStripBackground by remember { mutableStateOf(true) }
    var isSearching by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(1) }
    var activeDownloadingId by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<DiscoveredWebImage>>(emptyList()) }
    val failedUrls = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(searchQuery, selectedCategory) {
        isSearching = true
        currentPage = 1
        delay(160L)
        results = AssetIngestionRepository.searchTransparentPngAssets(searchQuery, selectedCategory, page = 1)
        isSearching = false
    }

    LaunchedEffect(activeDownloadingId) {
        if (activeDownloadingId != null) {
            delay(8500L)
            activeDownloadingId = null
        }
    }

    val visibleResults = results

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search transparent PNGs (man, crown, leaf, neon, flare, car...)") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = ZenithEmerald) },
            trailingIcon = {
                if (isSearching) {
                    CircularProgressIndicator(
                        color = ZenithEmerald,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary)
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("transparent_png_search_input")
        )

        // Auto Strip Background Toggle Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianBackground)
                .border(1.dp, if (autoStripBackground) ZenithEmerald.copy(alpha = 0.6f) else HairlineBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Auto Strip Background",
                    fontSize = 12.sp,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Verify alpha & strip solid/checkerboard backgrounds + trim transparent margins",
                    fontSize = 10.sp,
                    color = TextMuted
                )
            }
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = autoStripBackground,
                onCheckedChange = { autoStripBackground = it },
                modifier = Modifier.testTag("auto_strip_background_switch")
            )
        }

        // Category Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssetImportEngine.WEB_ASSET_CATEGORIES.forEach { category ->
                val isTagActive = selectedCategory == category
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isTagActive) ZenithEmerald else CardSurface)
                        .border(1.dp, if (isTagActive) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { selectedCategory = category }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = category,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isTagActive) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3-Column Thumbnail Grid (Broken URLs auto-pruned)
        val rows = visibleResults.chunked(3)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { item ->
                        WebImageThumbnailCard(
                            item = item,
                            showCheckerboard = true,
                            isDownloading = activeDownloadingId == item.id,
                            onClick = {
                                if (activeDownloadingId == null) {
                                    activeDownloadingId = item.id
                                    onIntent(
                                        WorkspaceIntent.InsertDiscoveredWebImage(
                                            item = item,
                                            autoStripBackground = autoStripBackground,
                                            enforceAlphaVerification = true
                                        )
                                    )
                                }
                            },
                            onLoadFailed = { failedId ->
                                failedUrls[failedId] = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Infinite Scroll / Load More Pagination Button
        if (visibleResults.isNotEmpty() && !isSearching) {
            Button(
                onClick = {
                    if (!isLoadingMore) {
                        isLoadingMore = true
                        val nextPage = currentPage + 1
                        scope.launch {
                            val nextItems = AssetIngestionRepository.searchTransparentPngAssets(
                                query = searchQuery,
                                category = selectedCategory,
                                page = nextPage
                            )
                            val existingIds = results.map { it.id }.toSet()
                            val existingUrls = results.map { it.fullImageUrl }.toSet()
                            val uniqueAdditions = nextItems.filterNot {
                                it.id in existingIds || it.fullImageUrl in existingUrls
                            }
                            results = results + uniqueAdditions
                            currentPage = nextPage
                            isLoadingMore = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CardSurfaceElevated,
                    contentColor = ZenithEmerald
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("load_more_transparent_pngs_btn")
            ) {
                if (isLoadingMore) {
                    CircularProgressIndicator(
                        color = ZenithEmerald,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scraping Open Web Page ${currentPage + 1}...", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text(
                        text = "Load More Results (Page ${currentPage + 1} • ${visibleResults.size} Loaded)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun SearchWebImagesSheet(
    onIntent: (WorkspaceIntent) -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeSubTab by remember { mutableIntStateOf(0) } // 0 = Search Web Catalog, 1 = From Webpage URL
    var searchQuery by remember { mutableStateOf("") }
    var webpageUrl by remember { mutableStateOf("https://commons.wikimedia.org/wiki/Main_Page") }
    var isLoading by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(1) }
    var activeDownloadingId by remember { mutableStateOf<String?>(null) }
    var catalogResults by remember { mutableStateOf<List<DiscoveredWebImage>>(emptyList()) }
    var extractedResults by remember { mutableStateOf<List<DiscoveredWebImage>>(emptyList()) }
    val failedUrls = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(searchQuery) {
        if (activeSubTab == 0) {
            isLoading = true
            currentPage = 1
            delay(180L)
            catalogResults = AssetIngestionRepository.searchWebImagesAndPhotos(searchQuery, page = 1)
            isLoading = false
        }
    }

    LaunchedEffect(activeDownloadingId) {
        if (activeDownloadingId != null) {
            delay(8500L)
            activeDownloadingId = null
        }
    }

    var extractTrigger by remember { mutableIntStateOf(0) }
    LaunchedEffect(extractTrigger) {
        if (extractTrigger > 0) {
            isLoading = true
            extractedResults = AssetIngestionRepository.extractImagesFromWebpageUrl(webpageUrl)
            isLoading = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Sub-Tab Selector: Search Web Catalog vs From Webpage URL
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                0 to "Search Open Web (Bing + Google + Openverse)",
                1 to "From Webpage URL"
            ).forEach { (idx, title) ->
                val isSel = activeSubTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) CardSurfaceElevated else ObsidianBackground)
                        .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { activeSubTab = idx }
                        .padding(vertical = 7.dp)
                        .testTag("web_images_subtab_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        fontSize = 10.5.sp,
                        color = if (isSel) ElectricCyan else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        if (activeSubTab == 0) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search open-web photos & graphics (man, cyberpunk, portrait, city...)") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = ElectricCyan) },
                trailingIcon = {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = ElectricCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("web_images_search_input")
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = webpageUrl,
                    onValueChange = { webpageUrl = it },
                    placeholder = { Text("https://example.com/gallery") },
                    leadingIcon = { Icon(Icons.Default.Language, contentDescription = "URL", tint = ElectricCyan) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("webpage_url_input")
                )
                Button(
                    onClick = { extractTrigger++ },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBackground),
                    modifier = Modifier.testTag("extract_webpage_images_btn")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = ObsidianBackground,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text("Extract Images", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        val activeItems = if (activeSubTab == 0) catalogResults else extractedResults
        val rows = activeItems.chunked(3)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { item ->
                        WebImageThumbnailCard(
                            item = item,
                            showCheckerboard = false,
                            isDownloading = activeDownloadingId == item.id,
                            onClick = {
                                if (activeDownloadingId == null) {
                                    activeDownloadingId = item.id
                                    onIntent(
                                        WorkspaceIntent.InsertDiscoveredWebImage(
                                            item = item,
                                            autoStripBackground = false,
                                            enforceAlphaVerification = false
                                        )
                                    )
                                }
                            },
                            onLoadFailed = { failedId ->
                                failedUrls[failedId] = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        if (activeSubTab == 0 && activeItems.isNotEmpty() && !isLoading) {
            Button(
                onClick = {
                    if (!isLoadingMore) {
                        isLoadingMore = true
                        val nextPage = currentPage + 1
                        scope.launch {
                            val nextItems = AssetIngestionRepository.searchWebImagesAndPhotos(
                                query = searchQuery,
                                page = nextPage
                            )
                            val existingIds = catalogResults.map { it.id }.toSet()
                            val existingUrls = catalogResults.map { it.fullImageUrl }.toSet()
                            val uniqueAdditions = nextItems.filterNot {
                                it.id in existingIds || it.fullImageUrl in existingUrls
                            }
                            catalogResults = catalogResults + uniqueAdditions
                            currentPage = nextPage
                            isLoadingMore = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CardSurfaceElevated,
                    contentColor = ElectricCyan
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("load_more_web_images_btn")
            ) {
                if (isLoadingMore) {
                    CircularProgressIndicator(
                        color = ElectricCyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scraping Open Web Page ${currentPage + 1}...", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text(
                        text = "Load More Results (Page ${currentPage + 1} • ${activeItems.size} Loaded)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun SearchVectorIconsSheet(
    onIntent: (WorkspaceIntent) -> Unit
) {
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var selectedPackPrefix by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf("popular") }
    var isSearching by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var currentOffset by remember { mutableIntStateOf(0) }
    var activeDownloadingId by remember { mutableStateOf<String?>(null) }
    var icons by remember { mutableStateOf<List<VectorIconSearchResult>>(SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS) }
    val failedUrls = remember { mutableStateMapOf<String, Boolean>() }

    val activeCategoryQuery = remember(selectedCategoryId) {
        SvgAnd3DIconCatalogs.ICONIFY_CATEGORY_CHIPS.firstOrNull { it.id == selectedCategoryId }?.searchQuery.orEmpty()
    }

    LaunchedEffect(searchQuery, selectedPackPrefix, selectedCategoryId) {
        isSearching = true
        currentOffset = 0
        delay(140L)
        icons = AssetIngestionRepository.searchIconifyVectorIcons(
            query = searchQuery,
            prefixFilter = selectedPackPrefix,
            categoryQuery = activeCategoryQuery,
            offset = 0,
            limit = 96
        )
        isSearching = false
    }

    LaunchedEffect(activeDownloadingId) {
        if (activeDownloadingId != null) {
            delay(8500L)
            activeDownloadingId = null
        }
    }

    val visibleIcons = icons

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search 300K+ vector icons (rocket, heart, check, shield, github...)") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = ZenithEmerald) },
            trailingIcon = {
                if (isSearching) {
                    CircularProgressIndicator(
                        color = ZenithEmerald,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary)
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vector_icons_search_input")
        )

        // Category Browse Chips (Popular Mix, UI & Arrows, Social & Brands, Weather & Nature, Gaming & Sci-Fi, etc.)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SvgAnd3DIconCatalogs.ICONIFY_CATEGORY_CHIPS.forEach { cat ->
                val isSelected = selectedCategoryId == cat.id && searchQuery.isBlank()
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ElectricCyan else CardSurface)
                        .border(1.dp, if (isSelected) ElectricCyan else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            selectedCategoryId = cat.id
                            if (searchQuery.isNotBlank()) searchQuery = ""
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("iconify_category_chip_${cat.id}")
                ) {
                    Text(
                        text = cat.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Iconify Pack Filter Chips (All Packs, Lucide, Material, Feather, Phosphor, Solar, Tabler, Remix, Brand Logos)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SvgAnd3DIconCatalogs.ICONIFY_PACK_FILTERS.forEach { pack ->
                val isSelected = selectedPackPrefix == pack.prefixQuery
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ZenithEmerald else CardSurface)
                        .border(1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { selectedPackPrefix = pack.prefixQuery }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("iconify_pack_chip_${pack.prefixQuery.ifEmpty { "all" }}")
                ) {
                    Text(
                        text = pack.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 4-Column Vector Icon Grid (Broken SVG icons auto-pruned)
        val rows = visibleIcons.chunked(4)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { iconItem ->
                        VectorIconGridCell(
                            icon = iconItem,
                            isDownloading = activeDownloadingId == iconItem.id,
                            onClick = {
                                if (activeDownloadingId == null) {
                                    activeDownloadingId = iconItem.id
                                    onIntent(WorkspaceIntent.InsertIconifyVectorIcon(iconItem))
                                }
                            },
                            onLoadFailed = { failedId ->
                                failedUrls[failedId] = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(4 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Pagination: Load More Vector Icons (Next 96)
        if (visibleIcons.isNotEmpty() && !isSearching) {
            Button(
                onClick = {
                    if (!isLoadingMore) {
                        isLoadingMore = true
                        val nextOffset = if (currentOffset == 0) icons.size.coerceAtLeast(80) else currentOffset + 96
                        scope.launch {
                            val nextBatch = AssetIngestionRepository.searchIconifyVectorIcons(
                                query = searchQuery,
                                prefixFilter = selectedPackPrefix,
                                categoryQuery = activeCategoryQuery,
                                offset = nextOffset,
                                limit = 96
                            )
                            val existingIds = icons.map { it.id }.toSet()
                            val uniqueNew = nextBatch.filterNot { it.id in existingIds }
                            icons = icons + uniqueNew
                            currentOffset = nextOffset
                            isLoadingMore = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CardSurfaceElevated,
                    contentColor = ZenithEmerald
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("load_more_vector_icons_btn")
            ) {
                if (isLoadingMore) {
                    CircularProgressIndicator(
                        color = ZenithEmerald,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Loading Next 96 Vector Icons...", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text(
                        text = "Load More Vector Icons (Next 96 • ${visibleIcons.size} Loaded)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun Browse3DIconsSheet(
    onIntent: (WorkspaceIntent) -> Unit
) {
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var selectedAngle by remember { mutableStateOf(SvgAnd3DIconCatalogs.ThreeDAngle.DYNAMIC) }
    var selectedStyle by remember { mutableStateOf(SvgAnd3DIconCatalogs.ThreeDStyle.COLOR) }
    var selectedFinish by remember {
        mutableStateOf(com.zenith.studio.data.repository.ThreeDMetallicFinish.ORIGINAL)
    }
    var activeDownloadingId by remember { mutableStateOf<String?>(null) }
    var liveWeb3DResults by remember { mutableStateOf<List<DiscoveredWebImage>>(emptyList()) }
    var isSearchingLiveWeb3D by remember { mutableStateOf(false) }
    var liveWebPage by remember { mutableIntStateOf(1) }
    val failedUrls = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(activeDownloadingId) {
        if (activeDownloadingId != null) {
            delay(8500L)
            activeDownloadingId = null
        }
    }

    // Live Open-Web 3D Icon Search Fallback whenever user types a query
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            liveWeb3DResults = emptyList()
            isSearchingLiveWeb3D = false
            liveWebPage = 1
        } else {
            isSearchingLiveWeb3D = true
            liveWebPage = 1
            delay(220L)
            liveWeb3DResults = AssetIngestionRepository.searchLive3DIconsFromWeb(searchQuery, page = 1)
            isSearchingLiveWeb3D = false
        }
    }

    val filteredIcons = remember(searchQuery) {
        SvgAnd3DIconCatalogs.filter3DIcons(searchQuery)
    }

    val visibleLiveWeb3D = liveWeb3DResults

    val finishColorFilter = remember(selectedFinish) {
        if (selectedFinish != com.zenith.studio.data.repository.ThreeDMetallicFinish.ORIGINAL) {
            androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                androidx.compose.ui.graphics.ColorMatrix(selectedFinish.matrixValues)
            )
        } else {
            null
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search 3D Studio Icons + Open-Web 3D Renders (rocket, crown, dragon, car...)") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = Color(0xFFFFAB00)) },
            trailingIcon = {
                if (isSearchingLiveWeb3D) {
                    CircularProgressIndicator(
                        color = Color(0xFFFFAB00),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary)
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("3d_icons_search_input")
        )

        // Angle Selector Chips: Dynamic, Front, Isometric
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Angle:",
                fontSize = 11.sp,
                color = TextMuted,
                fontWeight = FontWeight.Bold
            )
            SvgAnd3DIconCatalogs.ThreeDAngle.entries.forEach { angle ->
                val isSel = selectedAngle == angle
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) Color(0xFFFFAB00) else CardSurface)
                        .border(1.dp, if (isSel) Color(0xFFFFAB00) else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { selectedAngle = angle }
                        .padding(vertical = 5.dp)
                        .testTag("3d_angle_chip_${angle.slug}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = angle.label,
                        fontSize = 10.5.sp,
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Material Style Selector Chips: Color, Clay, Gradient, Premium Metallic
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Material:",
                fontSize = 11.sp,
                color = TextMuted,
                fontWeight = FontWeight.Bold
            )
            SvgAnd3DIconCatalogs.ThreeDStyle.entries.forEach { style ->
                val isSel = selectedStyle == style
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) ZenithEmerald else CardSurface)
                        .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { selectedStyle = style }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("3d_style_chip_${style.slug}")
                ) {
                    Text(
                        text = style.label,
                        fontSize = 10.5.sp,
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Metallic & Silver Chrome Finish Sub-Bar: Original, Silver Chrome, Gold Luxe, Platinum Ice, Rose Gold, Obsidian Chrome
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Finish:",
                fontSize = 11.sp,
                color = TextMuted,
                fontWeight = FontWeight.Bold
            )
            SvgAnd3DIconCatalogs.THREE_D_METALLIC_FINISHES.forEach { finish ->
                val isSel = selectedFinish == finish
                val finishColor = Color(finish.badgeColorArgb)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) finishColor else CardSurface)
                        .border(1.dp, if (isSel) finishColor else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { selectedFinish = finish }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("3d_finish_chip_${finish.id}")
                ) {
                    Text(
                        text = finish.label,
                        fontSize = 10.5.sp,
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3-Column 3D Icon Grid (Broken URLs auto-pruned)
        if (filteredIcons.isNotEmpty()) {
            val rows = filteredIcons.chunked(3)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { entry ->
                            val cardKey = "${entry.slug}_${selectedAngle.slug}_${selectedStyle.slug}"
                            val cdnUrl = SvgAnd3DIconCatalogs.build3DIconCdnUrl(
                                slug = entry.slug,
                                angle = selectedAngle.slug,
                                style = selectedStyle.slug
                            )
                            ThreeDStudioIconCard(
                                entry = entry,
                                angle = selectedAngle,
                                style = selectedStyle,
                                metallicFinish = selectedFinish,
                                isDownloading = activeDownloadingId == cardKey,
                                onClick = {
                                    if (activeDownloadingId == null) {
                                        activeDownloadingId = cardKey
                                        onIntent(
                                            WorkspaceIntent.Insert3DStudioIcon(
                                                slug = entry.slug,
                                                displayName = entry.displayName,
                                                angle = selectedAngle.slug,
                                                style = selectedStyle.slug,
                                                cdnUrl = cdnUrl,
                                                metallicFinishId = selectedFinish.id
                                            )
                                        )
                                    }
                                },
                                onLoadFailed = { failedKey ->
                                    failedUrls[failedKey] = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Live Open-Web 3D Renders Section (when user searches any keyword)
        if (searchQuery.isNotBlank() && visibleLiveWeb3D.isNotEmpty()) {
            Text(
                text = "LIVE OPEN-WEB 3D RENDERS FOR \"${searchQuery.uppercase()}\" (${visibleLiveWeb3D.size})",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFFFAB00),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp)
            )
            val webRows = visibleLiveWeb3D.chunked(3)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                webRows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { item ->
                            WebImageThumbnailCard(
                                item = item,
                                showCheckerboard = true,
                                isDownloading = activeDownloadingId == item.id,
                                colorFilter = finishColorFilter,
                                onClick = {
                                    if (activeDownloadingId == null) {
                                        activeDownloadingId = item.id
                                        onIntent(
                                            WorkspaceIntent.InsertDiscoveredWebImage(
                                                item = item,
                                                autoStripBackground = true,
                                                enforceAlphaVerification = true,
                                                metallicFinishId = selectedFinish.id
                                            )
                                        )
                                    }
                                },
                                onLoadFailed = { failedId ->
                                    failedUrls[failedId] = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (!isSearchingLiveWeb3D) {
                        isSearchingLiveWeb3D = true
                        val nextPage = liveWebPage + 1
                        scope.launch {
                            val more = AssetIngestionRepository.searchLive3DIconsFromWeb(searchQuery, page = nextPage)
                            val existingIds = liveWeb3DResults.map { it.id }.toSet()
                            liveWeb3DResults = liveWeb3DResults + more.filterNot { it.id in existingIds }
                            liveWebPage = nextPage
                            isSearchingLiveWeb3D = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CardSurfaceElevated,
                    contentColor = Color(0xFFFFAB00)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("load_more_3d_web_renders_btn")
            ) {
                Text(
                    text = "Load More 3D Renders for \"$searchQuery\" (Page ${liveWebPage + 1})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private data class StudioOverlayPreset(
    val id: String,
    val title: String,
    val category: String,
    val defaultBlendMode: com.zenith.studio.data.models.LayerBlendMode,
    val primaryColorArgb: Int,
    val secondaryColorArgb: Int,
    val styleCode: String
)

private val BUILTIN_LIGHT_AND_GRUNGE_OVERLAYS = listOf(
    StudioOverlayPreset("anamorphic_cyan_streak", "Anamorphic Cyan Streak", "Light Streaks", com.zenith.studio.data.models.LayerBlendMode.SCREEN, 0xFF00E5FF.toInt(), 0xFF38BDF8.toInt(), "streak_h"),
    StudioOverlayPreset("solar_amber_leak", "Solar Amber Light Leak", "Light Streaks", com.zenith.studio.data.models.LayerBlendMode.SCREEN, 0xFFFF9100.toInt(), 0xFFFF3D00.toInt(), "leak_corner"),
    StudioOverlayPreset("prism_diagonal_beam", "Prism Laser Diagonal", "Light Streaks", com.zenith.studio.data.models.LayerBlendMode.ADD, 0xFFE040FB.toInt(), 0xFF00E5FF.toInt(), "streak_diag"),
    StudioOverlayPreset("cinema_starburst_flare", "Cinema 8-Pt Starburst", "Lens Flares & Bokeh", com.zenith.studio.data.models.LayerBlendMode.SCREEN, 0xFFFFFFFF.toInt(), 0xFF00E5FF.toInt(), "starburst"),
    StudioOverlayPreset("golden_bokeh_cluster", "Golden Bokeh Orbs", "Lens Flares & Bokeh", com.zenith.studio.data.models.LayerBlendMode.SCREEN, 0xFFFFD740.toInt(), 0xFFFF6D00.toInt(), "bokeh"),
    StudioOverlayPreset("cyber_emerald_halo", "Cyber Emerald Ring Glow", "Neon Glows", com.zenith.studio.data.models.LayerBlendMode.ADD, 0xFF00E676.toInt(), 0xFF00B0FF.toInt(), "neon_ring"),
    StudioOverlayPreset("synthwave_magenta_bloom", "Synthwave Magenta Bloom", "Neon Glows", com.zenith.studio.data.models.LayerBlendMode.SCREEN, 0xFFFF1744.toInt(), 0xFFD500F9.toInt(), "neon_bloom"),
    StudioOverlayPreset("urban_concrete_grunge", "Urban Scratched Grunge", "Grunge & Distress", com.zenith.studio.data.models.LayerBlendMode.OVERLAY, 0xFFE2E8F0.toInt(), 0xFF475569.toInt(), "grunge_scratch"),
    StudioOverlayPreset("vintage_ink_splatter", "Distressed Ink Stamp", "Grunge & Distress", com.zenith.studio.data.models.LayerBlendMode.MULTIPLY, 0xFF1E293B.toInt(), 0xFF64748B.toInt(), "grunge_splatter"),
    StudioOverlayPreset("analog_35mm_dust", "35mm Film Grain & Dust", "Film Grain & Dust", com.zenith.studio.data.models.LayerBlendMode.SCREEN, 0xFFF8FAFC.toInt(), 0xFF94A3B8.toInt(), "film_dust"),
    StudioOverlayPreset("vintage_micro_scratches", "Cinema Reel Scratches", "Film Grain & Dust", com.zenith.studio.data.models.LayerBlendMode.SCREEN, 0xFFE2E8F0.toInt(), 0xFFCBD5E1.toInt(), "film_lines"),
    StudioOverlayPreset("comic_halftone_matrix", "Pop-Art Halftone Dots", "Paper & Halftone", com.zenith.studio.data.models.LayerBlendMode.OVERLAY, 0xFF00E5FF.toInt(), 0xFF0F172A.toInt(), "halftone"),
    StudioOverlayPreset("folded_poster_crease", "Folded Poster Paper Crease", "Paper & Halftone", com.zenith.studio.data.models.LayerBlendMode.SCREEN, 0xFFFFFFFF.toInt(), 0xFF64748B.toInt(), "paper_crease")
)

@Composable
fun LightAndGrungeOverlaysSheet(
    onIntent: (WorkspaceIntent) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val categories = remember {
        listOf(
            "All",
            "Light Streaks",
            "Lens Flares & Bokeh",
            "Neon Glows",
            "Grunge & Distress",
            "Film Grain & Dust",
            "Paper & Halftone"
        )
    }
    var selectedCategory by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var overlayOpacityPct by remember { mutableStateOf(85f) }
    var isGeneratingId by remember { mutableStateOf<String?>(null) }

    val filteredPresets = remember(selectedCategory, searchQuery) {
        BUILTIN_LIGHT_AND_GRUNGE_OVERLAYS.filter { preset ->
            (selectedCategory == "All" || preset.category == selectedCategory) &&
                (searchQuery.isBlank() || preset.title.contains(searchQuery, ignoreCase = true) || preset.category.contains(searchQuery, ignoreCase = true))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Filter light streaks, lens flares, grunge, film dust, halftone...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = ZenithEmerald) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_search_light_grunge")
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                val isSel = selectedCategory == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) ActiveBorderWhite else CardSurface)
                        .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { selectedCategory = cat }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("pill_overlay_cat_${cat.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = cat,
                        fontSize = 11.sp,
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
            value = overlayOpacityPct,
            onValueChange = { overlayOpacityPct = it.coerceIn(10f, 100f) },
            label = "Insert Opacity",
            valueRange = 10f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ZenithEmerald,
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            filteredPresets.chunked(2).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowPresets.forEach { preset ->
                        val isBusy = isGeneratingId == preset.id
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CardSurface)
                                .border(1.dp, if (isBusy) ZenithEmerald else HairlineBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    if (isGeneratingId != null) return@clickable
                                    isGeneratingId = preset.id
                                    scope.launch(Dispatchers.Default) {
                                        val bmp = synthesizeOverlayTextureBitmap(preset, 1024, 1024)
                                        val dir = java.io.File(context.filesDir, "studio_overlays").apply { mkdirs() }
                                        val outFile = java.io.File(dir, "${preset.id}.png")
                                        java.io.FileOutputStream(outFile).use { fos ->
                                            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos)
                                        }
                                        val uriStr = android.net.Uri.fromFile(outFile).toString()
                                        com.zenith.studio.data.repository.AssetImportEngine.cacheBitmapDirectly(uriStr, bmp)
                                        withContext(Dispatchers.Main) {
                                            isGeneratingId = null
                                            onIntent(
                                                WorkspaceIntent.InsertOverlayTextureLayer(
                                                    uriString = uriStr,
                                                    name = preset.title,
                                                    blendMode = preset.defaultBlendMode,
                                                    opacity = (overlayOpacityPct / 100f).coerceIn(0.1f, 1f)
                                                )
                                            )
                                        }
                                    }
                                }
                                .padding(10.dp)
                                .testTag("card_overlay_${preset.id}"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            colors = listOf(
                                                Color(0xFF090D16),
                                                Color(preset.primaryColorArgb).copy(alpha = 0.55f),
                                                Color(preset.secondaryColorArgb).copy(alpha = 0.35f),
                                                Color(0xFF090D16)
                                            )
                                        )
                                    )
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isBusy) "Synthesizing..." else preset.defaultBlendMode.label.uppercase(),
                                    fontSize = 10.sp,
                                    color = ActiveBorderWhite,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Text(
                                text = preset.title,
                                fontSize = 12.sp,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = preset.category,
                                    fontSize = 10.sp,
                                    color = TextSecondary,
                                    maxLines = 1
                                )
                                Text(
                                    text = preset.defaultBlendMode.label,
                                    fontSize = 9.5.sp,
                                    color = ElectricCyan,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                    if (rowPresets.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun synthesizeOverlayTextureBitmap(
    preset: StudioOverlayPreset,
    width: Int,
    height: Int
): android.graphics.Bitmap {
    val bmp = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
    bmp.setHasAlpha(true)
    val canvas = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val cx = width * 0.5f
    val cy = height * 0.5f
    val c1 = preset.primaryColorArgb
    val c2 = preset.secondaryColorArgb
    val r1 = (c1 shr 16) and 0xFF; val g1 = (c1 shr 8) and 0xFF; val b1 = c1 and 0xFF
    val r2 = (c2 shr 16) and 0xFF; val g2 = (c2 shr 8) and 0xFF; val b2 = c2 and 0xFF

    when (preset.styleCode) {
        "streak_h", "streak_diag" -> {
            canvas.save()
            if (preset.styleCode == "streak_diag") canvas.rotate(-28f, cx, cy)
            // Soft outer glow band
            paint.shader = android.graphics.LinearGradient(
                0f, cy - height * 0.18f, 0f, cy + height * 0.18f,
                intArrayOf(
                    android.graphics.Color.argb(0, r2, g2, b2),
                    android.graphics.Color.argb(165, r1, g1, b1),
                    android.graphics.Color.argb(255, 255, 255, 255),
                    android.graphics.Color.argb(165, r1, g1, b1),
                    android.graphics.Color.argb(0, r2, g2, b2)
                ),
                floatArrayOf(0f, 0.42f, 0.5f, 0.58f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
            canvas.drawOval(android.graphics.RectF(-width * 0.1f, cy - height * 0.16f, width * 1.1f, cy + height * 0.16f), paint)
            // Core hot flare
            paint.shader = android.graphics.RadialGradient(
                cx, cy, width * 0.35f,
                intArrayOf(
                    android.graphics.Color.argb(245, 255, 255, 255),
                    android.graphics.Color.argb(140, r1, g1, b1),
                    android.graphics.Color.argb(0, r2, g2, b2)
                ),
                floatArrayOf(0f, 0.35f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, width * 0.35f, paint)
            canvas.restore()
        }
        "leak_corner", "neon_bloom" -> {
            val spots = listOf(
                Triple(width * 0.18f, height * 0.22f, width * 0.58f),
                Triple(width * 0.82f, height * 0.76f, width * 0.52f),
                Triple(cx, cy, width * 0.42f)
            )
            spots.forEachIndexed { idx, (sx, sy, rad) ->
                val cr = if (idx % 2 == 0) r1 else r2
                val cg = if (idx % 2 == 0) g1 else g2
                val cb = if (idx % 2 == 0) b1 else b2
                paint.shader = android.graphics.RadialGradient(
                    sx, sy, rad,
                    intArrayOf(
                        android.graphics.Color.argb(210, cr, cg, cb),
                        android.graphics.Color.argb(95, cr, cg, cb),
                        android.graphics.Color.argb(0, cr, cg, cb)
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawCircle(sx, sy, rad, paint)
            }
        }
        "starburst", "neon_ring" -> {
            paint.shader = android.graphics.RadialGradient(
                cx, cy, width * 0.42f,
                intArrayOf(
                    android.graphics.Color.argb(if (preset.styleCode == "neon_ring") 0 else 250, 255, 255, 255),
                    android.graphics.Color.argb(220, r1, g1, b1),
                    android.graphics.Color.argb(0, r2, g2, b2)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, width * 0.42f, paint)
            if (preset.styleCode == "starburst") {
                for (ray in 0 until 8) {
                    canvas.save()
                    canvas.rotate(ray * 22.5f, cx, cy)
                    canvas.drawOval(android.graphics.RectF(cx - width * 0.46f, cy - 8f, cx + width * 0.46f, cy + 8f), paint)
                    canvas.restore()
                }
            }
        }
        "bokeh" -> {
            val rng = java.util.Random(42L)
            for (i in 0 until 28) {
                val bx = rng.nextFloat() * width
                val by = rng.nextFloat() * height
                val br = 24f + rng.nextFloat() * 96f
                val usePrimary = i % 2 == 0
                val cr = if (usePrimary) r1 else r2
                val cg = if (usePrimary) g1 else g2
                val cb = if (usePrimary) b1 else b2
                paint.shader = android.graphics.RadialGradient(
                    bx, by, br,
                    intArrayOf(
                        android.graphics.Color.argb(45, cr, cg, cb),
                        android.graphics.Color.argb(155, cr, cg, cb),
                        android.graphics.Color.argb(0, cr, cg, cb)
                    ),
                    floatArrayOf(0f, 0.82f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawCircle(bx, by, br, paint)
            }
        }
        "halftone" -> {
            paint.shader = null
            val step = 24f
            var y = step * 0.5f
            while (y < height) {
                var x = step * 0.5f
                while (x < width) {
                    val distNorm = (kotlin.math.hypot(x - cx, y - cy) / (width * 0.65f)).coerceIn(0f, 1f)
                    val dotR = (1f - distNorm) * (step * 0.42f)
                    if (dotR > 1.2f) {
                        paint.color = android.graphics.Color.argb(((1f - distNorm) * 210f).toInt().coerceIn(20, 220), r1, g1, b1)
                        canvas.drawCircle(x, y, dotR, paint)
                    }
                    x += step
                }
                y += step
            }
        }
        else -> {
            // Grunge, Film Dust, Scratches, and Paper Crease
            paint.shader = null
            val rng = java.util.Random(preset.id.hashCode().toLong())
            val speckCount = if (preset.styleCode == "film_dust") 900 else 550
            for (i in 0 until speckCount) {
                val sx = rng.nextFloat() * width
                val sy = rng.nextFloat() * height
                val alpha = 35 + rng.nextInt(165)
                paint.color = android.graphics.Color.argb(alpha, r1, g1, b1)
                val rad = 1f + rng.nextFloat() * 4.5f
                canvas.drawCircle(sx, sy, rad, paint)
            }
            paint.style = android.graphics.Paint.Style.STROKE
            val lineCount = if (preset.styleCode == "paper_crease") 18 else 65
            for (i in 0 until lineCount) {
                paint.strokeWidth = if (preset.styleCode == "paper_crease") (2.5f + rng.nextFloat() * 5f) else (0.8f + rng.nextFloat() * 2.2f)
                paint.color = android.graphics.Color.argb(45 + rng.nextInt(130), r1, g1, b1)
                val x1 = rng.nextFloat() * width
                val y1 = rng.nextFloat() * height
                val len = 60f + rng.nextFloat() * (width * 0.65f)
                val ang = if (preset.styleCode == "film_lines") Math.PI / 2.0 else (rng.nextDouble() * Math.PI * 2.0)
                val x2 = x1 + (kotlin.math.cos(ang) * len).toFloat()
                val y2 = y1 + (kotlin.math.sin(ang) * len).toFloat()
                canvas.drawLine(x1, y1, x2, y2, paint)
            }
        }
    }
    return bmp
}
