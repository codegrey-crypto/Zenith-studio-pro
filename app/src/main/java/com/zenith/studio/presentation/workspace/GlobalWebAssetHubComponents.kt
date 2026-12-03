package com.zenith.studio.presentation.workspace

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.data.repository.AssetIngestionRepository
import com.zenith.studio.data.repository.DiscoveredWebImage
import com.zenith.studio.data.repository.SavedElementEntity
import com.zenith.studio.data.repository.SvgAnd3DIconCatalogs
import com.zenith.studio.data.repository.ThreeDIconEntry
import com.zenith.studio.data.repository.VectorIconSearchResult
import com.zenith.studio.domain.geometry.NormCanvas

@Composable
internal fun SavedElementsHubSection(
    savedElements: List<SavedElementEntity>,
    onIntent: (WorkspaceIntent) -> Unit
) {
    Text(
        text = "SAVED STUDIO ELEMENTS (${savedElements.size})",
        style = MaterialTheme.typography.labelSmall,
        color = ZenithEmerald,
        fontWeight = FontWeight.Bold
    )
    if (savedElements.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No saved elements yet. Use Layer (⋮) → Save to Elements to save any layer.",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
    } else {
        savedElements.forEach { element ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSurface)
                    .border(1.dp, ZenithEmerald, RoundedCornerShape(12.dp))
                    .clickable {
                        onIntent(WorkspaceIntent.InsertSavedElement(element))
                        onIntent(WorkspaceIntent.SetWebHubDialogOpen(false))
                    }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Extension, contentDescription = null, tint = ZenithEmerald)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = element.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Saved Studio Element (${element.category})",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(text = "+ INSERT", fontSize = 11.sp, color = ZenithEmerald, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun WebImageThumbnailCard(
    item: DiscoveredWebImage,
    showCheckerboard: Boolean,
    isDownloading: Boolean,
    onClick: () -> Unit,
    onLoadFailed: (String) -> Unit = {},
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val initialUrl = item.thumbnailUrl.ifBlank { item.fullImageUrl }
    var currentUrl by remember(item.id) { mutableStateOf(initialUrl) }
    var retryToken by remember(item.id) { androidx.compose.runtime.mutableIntStateOf(0) }
    var isImageLoading by remember(item.id) { mutableStateOf(true) }
    var hasLoadError by remember(item.id) { mutableStateOf(false) }

    LaunchedEffect(item.id, initialUrl) {
        if (!initialUrl.startsWith("http")) {
            isImageLoading = false
            hasLoadError = true
            onLoadFailed(item.id)
        }
    }

    val imageRequest = remember(currentUrl, retryToken) {
        if (currentUrl.startsWith("http")) {
            ImageRequest.Builder(context)
                .data(if (retryToken > 0) "$currentUrl${if (currentUrl.contains('?')) "&" else "?"}retry=$retryToken" else currentUrl)
                .addHeader("User-Agent", AssetIngestionRepository.BROWSER_USER_AGENT)
                .addHeader("Accept", AssetIngestionRepository.BROWSER_ACCEPT_HEADER)
                .crossfade(true)
                .build()
        } else {
            null
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface)
            .border(
                width = if (isDownloading) 1.5.dp else 1.dp,
                color = if (isDownloading) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(cardRadius)
            )
            .clickable(enabled = !isDownloading) {
                if (hasLoadError) {
                    hasLoadError = false
                    isImageLoading = true
                    currentUrl = initialUrl
                    retryToken++
                } else {
                    onClick()
                }
            }
            .padding(6.dp)
            .testTag("asset_card_${item.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(btnRadius))
                .background(ObsidianBackground)
                .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius)),
            contentAlignment = Alignment.Center
        ) {
            if (showCheckerboard) {
                AlphaCheckerboardBackdrop(modifier = Modifier.fillMaxSize())
            }

            if (imageRequest != null && !hasLoadError) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = item.title,
                    contentScale = if (showCheckerboard) ContentScale.Fit else ContentScale.Crop,
                    colorFilter = colorFilter,
                    onLoading = {
                        isImageLoading = true
                        hasLoadError = false
                    },
                    onSuccess = {
                        isImageLoading = false
                        hasLoadError = false
                    },
                    onError = {
                        val fallbackUrl = if (currentUrl == item.thumbnailUrl) item.fullImageUrl else item.thumbnailUrl
                        if (fallbackUrl.startsWith("http") && fallbackUrl != currentUrl) {
                            currentUrl = fallbackUrl
                        } else {
                            isImageLoading = false
                            hasLoadError = true
                            onLoadFailed(item.id)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (hasLoadError && !isDownloading) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Extension,
                        contentDescription = "Preview Unavailable",
                        tint = TextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "↻ Tap to Retry",
                        fontSize = 9.sp,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            } else if (isImageLoading && !isDownloading) {
                CircularProgressIndicator(
                    color = if (item.isTransparentPng) ZenithEmerald else ElectricCyan,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(ObsidianBackground.copy(alpha = 0.85f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = if (item.isTransparentPng) "PNG" else "WEB",
                    fontSize = 8.5.sp,
                    color = if (item.isTransparentPng) ZenithEmerald else ElectricCyan,
                    fontWeight = FontWeight.Bold
                )
            }

            if (isDownloading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBackground.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = ZenithEmerald,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        Text(
            text = item.title,
            fontSize = 11.sp,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.sourceLabel,
            fontSize = 9.5.sp,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun VectorIconGridCell(
    icon: VectorIconSearchResult,
    isDownloading: Boolean,
    onClick: () -> Unit,
    onLoadFailed: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    var resolvedPathData by remember(icon.id, icon.previewPathData) {
        mutableStateOf(icon.previewPathData)
    }
    var retryCount by remember(icon.id) { androidx.compose.runtime.mutableIntStateOf(0) }
    var isFetchingSvg by remember(icon.id, icon.previewPathData) {
        mutableStateOf(icon.previewPathData.isBlank())
    }
    var hasLoadError by remember(icon.id) { mutableStateOf(false) }

    LaunchedEffect(icon.id, icon.svgUrl, icon.previewPathData, retryCount) {
        if (resolvedPathData.isBlank()) {
            isFetchingSvg = true
            hasLoadError = false
            val parsed = AssetIngestionRepository.fetchAndParseIconifySvg(
                iconId = icon.id,
                svgUrl = icon.svgUrl,
                fallbackPathData = icon.previewPathData
            )
            if (parsed != null && parsed.combinedPathData.isNotBlank()) {
                resolvedPathData = parsed.combinedPathData
                isFetchingSvg = false
                hasLoadError = false
            } else {
                isFetchingSvg = false
                hasLoadError = true
                onLoadFailed(icon.id)
            }
        }
    }

    val parsedPath: Path? = remember(resolvedPathData) {
        if (resolvedPathData.isNotBlank()) {
            runCatching {
                val p = PathParser().parsePathString(resolvedPathData).toPath()
                if (p.isEmpty) null else p
            }.getOrNull()
        } else {
            null
        }
    }

    LaunchedEffect(resolvedPathData, isFetchingSvg, parsedPath) {
        if (!isFetchingSvg && resolvedPathData.isNotBlank() && parsedPath == null) {
            hasLoadError = true
            onLoadFailed(icon.id)
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface)
            .border(
                width = if (isDownloading) 1.5.dp else 1.dp,
                color = if (isDownloading) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(cardRadius)
            )
            .clickable(enabled = !isDownloading) {
                if (hasLoadError && parsedPath == null) {
                    resolvedPathData = ""
                    retryCount++
                } else {
                    onClick()
                }
            }
            .padding(6.dp)
            .testTag("iconify_cell_${icon.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(btnRadius))
                .background(ObsidianBackground)
                .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius)),
            contentAlignment = Alignment.Center
        ) {
            if (parsedPath != null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                ) {
                    val copy = Path().apply { addPath(parsedPath) }
                    NormCanvas.normalizePathToFlushBounds(copy, Rect(0f, 0f, size.width, size.height))
                    val isStrokePack = icon.prefix == "lucide" || icon.prefix == "feather" || icon.prefix == "tabler"
                    drawPath(
                        path = copy,
                        color = if (isStrokePack) ElectricCyan else ZenithEmerald,
                        style = if (isStrokePack) Stroke(width = 2.2.dp.toPx()) else Fill
                    )
                }
            } else if (isFetchingSvg && !isDownloading) {
                CircularProgressIndicator(
                    color = ZenithEmerald,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
            } else if (hasLoadError) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Retry SVG",
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "↻ Retry",
                        fontSize = 8.5.sp,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (isDownloading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBackground.copy(alpha = 0.75f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = ZenithEmerald,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Text(
            text = icon.name,
            fontSize = 10.sp,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = icon.prefix,
            fontSize = 8.5.sp,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun ThreeDStudioIconCard(
    entry: ThreeDIconEntry,
    angle: SvgAnd3DIconCatalogs.ThreeDAngle,
    style: SvgAnd3DIconCatalogs.ThreeDStyle,
    metallicFinish: com.zenith.studio.data.repository.ThreeDMetallicFinish = com.zenith.studio.data.repository.ThreeDMetallicFinish.ORIGINAL,
    isDownloading: Boolean,
    onClick: () -> Unit,
    onLoadFailed: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val primaryUrl = remember(entry.slug, angle.slug, style.slug) {
        SvgAnd3DIconCatalogs.build3DIconCdnUrl(entry.slug, angle.slug, style.slug)
    }
    val lowerFallbackUrl = remember(entry.slug, angle.slug, style.slug) {
        entry.buildFallbackLowerUrl(angle.slug, style.slug)
    }
    var activeUrl by remember(primaryUrl) { mutableStateOf(primaryUrl) }
    var retryToken by remember(primaryUrl) { androidx.compose.runtime.mutableIntStateOf(0) }
    var isImageLoading by remember(primaryUrl) { mutableStateOf(true) }
    var hasLoadError by remember(primaryUrl) { mutableStateOf(false) }

    val composeColorFilter = remember(metallicFinish) {
        if (metallicFinish != com.zenith.studio.data.repository.ThreeDMetallicFinish.ORIGINAL) {
            androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                androidx.compose.ui.graphics.ColorMatrix(metallicFinish.matrixValues)
            )
        } else {
            null
        }
    }

    val imageRequest = remember(activeUrl, retryToken) {
        ImageRequest.Builder(context)
            .data(if (retryToken > 0) "$activeUrl?retry=$retryToken" else activeUrl)
            .addHeader("User-Agent", AssetIngestionRepository.BROWSER_USER_AGENT)
            .addHeader("Accept", AssetIngestionRepository.BROWSER_ACCEPT_HEADER)
            .crossfade(true)
            .build()
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface)
            .border(
                width = if (isDownloading) 1.5.dp else 1.dp,
                color = if (isDownloading) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(cardRadius)
            )
            .clickable(enabled = !isDownloading) {
                if (hasLoadError) {
                    hasLoadError = false
                    isImageLoading = true
                    activeUrl = primaryUrl
                    retryToken++
                } else {
                    onClick()
                }
            }
            .padding(6.dp)
            .testTag("3d_icon_card_${entry.slug}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(btnRadius))
                .background(ObsidianBackground)
                .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius)),
            contentAlignment = Alignment.Center
        ) {
            AlphaCheckerboardBackdrop(modifier = Modifier.fillMaxSize())

            if (!hasLoadError) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = "${entry.displayName} 3D Icon",
                    contentScale = ContentScale.Fit,
                    colorFilter = composeColorFilter,
                    onLoading = {
                        isImageLoading = true
                        hasLoadError = false
                    },
                    onSuccess = {
                        isImageLoading = false
                        hasLoadError = false
                    },
                    onError = {
                        if (activeUrl != lowerFallbackUrl) {
                            activeUrl = lowerFallbackUrl
                        } else {
                            isImageLoading = false
                            hasLoadError = true
                            onLoadFailed("${entry.slug}_${angle.slug}_${style.slug}")
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                )
            }

            if (hasLoadError && !isDownloading) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Extension,
                        contentDescription = "3D Preview Retry",
                        tint = TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "↻ Tap to Retry",
                        fontSize = 9.sp,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else if (isImageLoading && !isDownloading) {
                CircularProgressIndicator(
                    color = ZenithEmerald,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(ObsidianBackground.copy(alpha = 0.85f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = if (metallicFinish != com.zenith.studio.data.repository.ThreeDMetallicFinish.ORIGINAL) {
                        metallicFinish.label.uppercase()
                    } else {
                        angle.slug.uppercase()
                    },
                    fontSize = 7.5.sp,
                    color = Color(metallicFinish.badgeColorArgb),
                    fontWeight = FontWeight.Bold
                )
            }

            if (isDownloading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBackground.copy(alpha = 0.75f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = ZenithEmerald,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Text(
            text = entry.displayName,
            fontSize = 11.sp,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (metallicFinish != com.zenith.studio.data.repository.ThreeDMetallicFinish.ORIGINAL) {
                "${style.label} • ${metallicFinish.label}"
            } else {
                "${style.label} • CC0"
            },
            fontSize = 9.sp,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun AlphaCheckerboardBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cell = 10.dp.toPx()
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val isLight = (r + c) % 2 == 0
                drawRect(
                    color = if (isLight) Color(0xFF1E293B) else Color(0xFF0F172A),
                    topLeft = Offset(c * cell, r * cell),
                    size = Size(cell, cell)
                )
            }
        }
    }
}
