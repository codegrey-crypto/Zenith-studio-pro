package com.zenith.studio.presentation.tools.fx

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.zenith.studio.customfx.CustomEffectRegistry
import com.zenith.studio.customfx.CustomShaderDiagnosticDialog
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.FxCatalogItem
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.effects.packs.SharedEffectRenderEngine
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun FxLibraryBrowserModal(
    activeLayer: LayerModel? = null,
    favoriteFxIds: Set<String>,
    recentFxIds: List<String>,
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(FxCategory.ALL) }
    var pendingThumbEffectId by remember { mutableStateOf<String?>(null) }
    var isCreateEffectModalOpen by remember { mutableStateOf(false) }

    val customManifests by CustomEffectRegistry.manifestsFlow.collectAsStateWithLifecycle()
    val diagnosticReport by CustomEffectRegistry.diagnosticErrorFlow.collectAsStateWithLifecycle()

    val importCustomFxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            onIntent(WorkspaceIntent.ImportCustomFxUri(uri.toString()))
        }
    }

    val pickCustomThumbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val effectId = pendingThumbEffectId
        if (uri != null && effectId != null) {
            onIntent(WorkspaceIntent.AssignCustomFxThumbnail(effectId, uri.toString()))
        }
        pendingThumbEffectId = null
    }

    val filteredItems = remember(searchQuery, selectedCategory, favoriteFxIds, recentFxIds, customManifests) {
        val allCatalog = FxCatalog.ALL_ITEMS
        val baseList = when (selectedCategory) {
            FxCategory.ALL -> allCatalog
            FxCategory.FAVORITES -> allCatalog.filter { it.typeId in favoriteFxIds }
            FxCategory.RECENT -> recentFxIds.mapNotNull { id -> allCatalog.firstOrNull { it.typeId == id } }
            else -> allCatalog.filter { it.category == selectedCategory }
        }
        if (searchQuery.isBlank()) baseList
        else {
            val q = searchQuery.trim()
            baseList.filter { item ->
                val customTags = CustomEffectRegistry.getManifest(item.typeId)?.tags ?: emptyList()
                item.title.contains(q, ignoreCase = true) ||
                    item.subtitle.contains(q, ignoreCase = true) ||
                    item.category.label.contains(q, ignoreCase = true) ||
                    customTags.any { tag -> tag.contains(q, ignoreCase = true) }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground)
                .padding(top = 36.dp, bottom = 16.dp, start = 14.dp, end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: FX Library Browser + "+ Import FX" (.xml / .fxpack / .zip / .json) + Circular Close X
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "FX Library Browser",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ElectricCyan.copy(alpha = 0.14f))
                            .border(1.dp, ElectricCyan, RoundedCornerShape(999.dp))
                            .clickable { isCreateEffectModalOpen = true }
                            .padding(horizontal = 12.dp)
                            .testTag("btn_open_create_fx_modal"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = "Create Custom FX",
                            tint = ElectricCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "+ Create FX",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ZenithEmerald.copy(alpha = 0.16f))
                            .border(1.dp, ZenithEmerald, RoundedCornerShape(999.dp))
                            .clickable {
                                importCustomFxLauncher.launch(
                                    arrayOf(
                                        "text/xml",
                                        "application/xml",
                                        "application/json",
                                        "application/zip",
                                        "application/octet-stream",
                                        "*/*"
                                    )
                                )
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("btn_import_custom_fx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileUpload,
                            contentDescription = "Import Custom FX (.xml / .fxpack / .zip)",
                            tint = ZenithEmerald,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "+ Import FX",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, CircleShape)
                            .clickable(onClick = onDismiss)
                            .testTag("btn_close_fx_browser_modal"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close",
                            tint = TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Real-time Search Bar: "Search filters (e.g. Blur, Gaussian, Pinch...)"
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Search filters (e.g. [PRO] Cinematic Punch, Chrome, Spatter, Custom FX...)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ZenithEmerald,
                    unfocusedBorderColor = HairlineBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = ElevatedSlate,
                    unfocusedContainerColor = ElevatedSlate
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_search_fx_filters")
            )

            // Category Filter Pills (LazyRow with key & contentType)
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(
                    items = FxCategory.entries,
                    key = { it.name },
                    contentType = { "fx_category_pill" }
                ) { cat ->
                    val isSelected = selectedCategory == cat
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isSelected) ZenithEmerald else CardSurface)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) ZenithEmerald else HairlineBorder,
                                shape = RoundedCornerShape(999.dp)
                            )
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 12.dp)
                            .testTag("fx_cat_pill_${cat.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (cat == FxCategory.FAVORITES) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = if (isSelected) ObsidianBackground else TextSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        } else if (cat == FxCategory.RECENT) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                tint = if (isSelected) ObsidianBackground else TextSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = cat.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // LazyColumn of FX Cards with Async 96x96 Live Layer Thumbnails
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("lazy_list_fx_browser"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = filteredItems,
                    key = { it.id },
                    contentType = { "fx_catalog_card" }
                ) { item ->
                    val isFav = item.typeId in favoriteFxIds
                    val customManifest = CustomEffectRegistry.getManifest(item.typeId)
                    FxBrowserCardItem(
                        item = item,
                        activeLayer = activeLayer,
                        customThumbUri = customManifest?.thumb,
                        isCustomEffect = customManifest != null,
                        isFavorite = isFav,
                        onPickCustomThumb = if (customManifest != null) {
                            {
                                pendingThumbEffectId = item.typeId
                                pickCustomThumbLauncher.launch("image/*")
                            }
                        } else null,
                        onToggleFavorite = { onIntent(WorkspaceIntent.ToggleFxFavorite(item.typeId)) },
                        onAddEffect = {
                            onIntent(WorkspaceIntent.AddFxFromCatalog(item))
                            onDismiss()
                        }
                    )
                }
            }
        }
    }

    val activeDiagnostic = diagnosticReport
    if (activeDiagnostic != null) {
        CustomShaderDiagnosticDialog(
            report = activeDiagnostic,
            onDismiss = { CustomEffectRegistry.clearShaderDiagnostic() }
        )
    }

    if (isCreateEffectModalOpen) {
        com.zenith.studio.customfx.CustomEffectCreatorModal(
            onIntent = onIntent,
            onDismiss = { isCreateEffectModalOpen = false }
        )
    }
}

@Composable
private fun FxBrowserCardItem(
    item: FxCatalogItem,
    activeLayer: LayerModel?,
    customThumbUri: String?,
    isCustomEffect: Boolean,
    isFavorite: Boolean,
    onPickCustomThumb: (() -> Unit)?,
    onToggleFavorite: () -> Unit,
    onAddEffect: () -> Unit
) {
    val cleanTitle = remember(item.title) {
        item.title.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { item.typeId }
    }
    val cleanCategoryLine = remember(item.category, item.subtitle, isCustomEffect) {
        val firstSub = item.subtitle.lineSequence().firstOrNull()?.trim().orEmpty()
        when {
            firstSub.isBlank() || firstSub.equals(item.category.label, ignoreCase = true) -> item.category.label
            isCustomEffect -> "${item.category.label} • ${firstSub.take(28)}"
            else -> item.category.label
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onAddEffect)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("fx_card_${item.typeId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FxFilterPreviewThumbnail(
            item = item,
            activeLayer = activeLayer,
            customThumbUri = customThumbUri
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = cleanTitle,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = cleanCategoryLine,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }

        if (isCustomEffect && onPickCustomThumb != null) {
            IconButton(
                onClick = onPickCustomThumb,
                modifier = Modifier.size(32.dp).testTag("btn_thumb_fx_${item.typeId}")
            ) {
                Icon(
                    imageVector = Icons.Default.Image,
                    contentDescription = "Assign Custom Effect Thumbnail",
                    tint = ElectricCyan,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(2.dp))
        }

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.size(32.dp).testTag("btn_fav_fx_${item.typeId}")
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = "Favorite Effect",
                tint = if (isFavorite) CoralDanger else TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        IconButton(
            onClick = onAddEffect,
            modifier = Modifier.size(32.dp).testTag("btn_add_fx_${item.typeId}")
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Add Effect",
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun FxFilterPreviewThumbnail(
    item: FxCatalogItem,
    @Suppress("UNUSED_PARAMETER") activeLayer: LayerModel?,
    customThumbUri: String? = null
) {
    // NEVER execute live GLSL/AGSL shaders inside the FX Library Browser list!
    // Only decode user-assigned custom PNG thumbnail if present, or use the prewarmed static 64x64 preview.
    var customThumbBitmap by remember(item.typeId, customThumbUri) {
        mutableStateOf<ImageBitmap?>(null)
    }

    LaunchedEffect(item.typeId, customThumbUri) {
        if (!customThumbUri.isNullOrBlank() && customThumbUri.startsWith("file://")) {
            val loaded = withContext(Dispatchers.IO) {
                val file = runCatching { File(Uri.parse(customThumbUri).path ?: "") }.getOrNull()
                if (file != null && file.exists()) {
                    val opts = BitmapFactory.Options().apply {
                        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                        inSampleSize = 2
                    }
                    runCatching { BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap() }.getOrNull()
                } else null
            }
            if (loaded != null) {
                customThumbBitmap = loaded
            }
        }
    }

    var fallbackThumb by remember(item.typeId) {
        mutableStateOf(
            com.zenith.studio.presentation.startup.StudioPrewarmCache.getCachedFxThumbnail(item.typeId)
        )
    }

    LaunchedEffect(item.typeId) {
        if (fallbackThumb == null) {
            val generated = withContext(Dispatchers.Default) {
                com.zenith.studio.presentation.startup.StudioPrewarmCache.getOrGenerateFxThumbnail(item)
            }
            if (generated != null) {
                fallbackThumb = generated
            }
        }
    }

    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    Canvas(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(cardRadius))
            .background(ObsidianBackground)
            .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
    ) {
        val targetBitmap = customThumbBitmap ?: fallbackThumb
        if (targetBitmap != null) {
            try {
                drawImage(
                    image = targetBitmap,
                    dstSize = IntSize(
                        size.width.toInt().coerceAtLeast(1),
                        size.height.toInt().coerceAtLeast(1)
                    )
                )
                return@Canvas
            } catch (_: Throwable) {
                // Fall through to vector primitive fallback
            }
        }
        with(com.zenith.studio.presentation.startup.StudioPrewarmCache) {
            drawFxThumbnailPrimitive(item)
        }
    }
}

