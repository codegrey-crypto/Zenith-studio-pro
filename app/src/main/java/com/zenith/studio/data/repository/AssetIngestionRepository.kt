package com.zenith.studio.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

@Immutable
data class DiscoveredWebImage(
    val id: String,
    val title: String,
    val thumbnailUrl: String,
    val fullImageUrl: String,
    val mimeType: String = "image/jpeg",
    val sourceLabel: String = "Open Web",
    val isTransparentPng: Boolean = false,
    val fallbackCuratedAsset: WebCuratedAsset? = null
)

@Immutable
data class PreparedImageAssetResult(
    val fileUri: String,
    val bitmapWidth: Int,
    val bitmapHeight: Int,
    val wasBackgroundStripped: Boolean,
    val hasTrueAlpha: Boolean
)

/**
 * High-Speed, Keyless Visual Asset Discovery & Ingestion Engine.
 *
 * Implements:
 * - Pipeline A: Multi-Source Open-Web Image Search (Bing Async + Google Images + Openverse + Wikimedia Commons + Webpage Extractor)
 * - Pipeline B: Multi-Source Transparent PNG Search + On-Device Flood-Fill Background Cutout
 * - Pipeline C: Search 2D Vector Icons — 300,000+ SVG Icons (`api.iconify.design` + Direct SVG Vector Rendering)
 * - Pipeline D: Browse 3D Studio Icons (`3dicons` CC0 Deterministic CDN + Camera Angle & Material Style Selector)
 * - Strict Download Verification: Never inserts placeholder bitmaps onto the canvas; automatically falls back to
 *   the verified CDN thumbnail URL if the origin full-res URL times out or blocks hotlinking.
 */
object AssetIngestionRepository {

    const val ZENITH_USER_AGENT = "ZenithStudio/2.0 (https://zenithstudio.app; support@zenithstudio.app)"
    const val DESKTOP_USER_AGENT = OpenWebImageScraper.CHROME_131_USER_AGENT
    const val BROWSER_USER_AGENT = OpenWebImageScraper.CHROME_131_USER_AGENT
    const val BROWSER_ACCEPT_HEADER = "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8"

    private val webImagesCache = LruCache<String, List<DiscoveredWebImage>>(64)
    private val transparentPngCache = LruCache<String, List<DiscoveredWebImage>>(64)
    private val vectorIconSearchCache = LruCache<String, List<VectorIconSearchResult>>(64)
    private val svgContentCache = LruCache<String, ParsedSvgDocument>(256)

    // =========================================================================
    // PIPELINE A: Search Web Images & Photos (Multi-Source Open Web + Pagination)
    // =========================================================================

    suspend fun searchWebImagesAndPhotos(
        query: String,
        page: Int = 1
    ): List<DiscoveredWebImage> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().ifEmpty { "portrait photography" }
        val safePage = page.coerceAtLeast(1)
        val cacheKey = "${cleanQuery.lowercase(Locale.US)}|page=$safePage"
        synchronized(webImagesCache) {
            webImagesCache.get(cacheKey)?.let { if (it.isNotEmpty()) return@withContext it }
        }

        val scraped = OpenWebImageScraper.searchOpenWebImages(
            query = cleanQuery,
            page = safePage,
            transparentOnly = false
        )

        if (scraped.isNotEmpty()) {
            synchronized(webImagesCache) {
                webImagesCache.put(cacheKey, scraped)
            }
        }
        scraped
    }

    /**
     * Parses Wikimedia Commons `query.pages` dictionary, sorting strictly by `page.optInt("index")`
     * to preserve search relevance and selecting `thumburl` for grid thumbnails.
     */
    fun parseWikimediaPagesJson(jsonString: String, pngOnly: Boolean = false): List<DiscoveredWebImage> {
        if (jsonString.isBlank()) return emptyList()
        val fromAndroidJson = runCatching {
            val root = JSONObject(jsonString)
            val pagesObj = root.optJSONObject("query")?.optJSONObject("pages") ?: return@runCatching emptyList<DiscoveredWebImage>()
            val indexedResults = mutableListOf<Pair<Int, DiscoveredWebImage>>()
            val keys = pagesObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val page = pagesObj.optJSONObject(key) ?: continue
                val sortIndex = page.optInt("index", Int.MAX_VALUE)
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                val mime = info.optString("mime", "image/jpeg").lowercase(Locale.US)
                if (pngOnly && mime != "image/png") continue

                val fullUrl = info.optString("url", "")
                if (fullUrl.isBlank()) continue
                val thumbUrl = info.optString("thumburl", fullUrl).ifBlank { fullUrl }
                val rawTitle = page.optString("title", "Wikimedia Asset")
                    .removePrefix("File:")
                    .substringBeforeLast('.')
                    .replace('_', ' ')
                    .trim()
                val license = info.optJSONObject("extmetadata")
                    ?.optJSONObject("LicenseShortName")
                    ?.optString("value", "Wikimedia Open")
                    ?.replace(Regex("<[^>]*>"), "")
                    ?.trim()
                    .orEmpty()
                    .ifBlank { "Wikimedia Commons" }

                indexedResults.add(
                    sortIndex to DiscoveredWebImage(
                        id = "wiki_${page.optInt("pageid", fullUrl.hashCode())}",
                        title = rawTitle.ifBlank { "Wikimedia Image" },
                        thumbnailUrl = thumbUrl,
                        fullImageUrl = fullUrl,
                        mimeType = mime,
                        sourceLabel = license,
                        isTransparentPng = mime == "image/png"
                    )
                )
            }
            indexedResults.sortedBy { it.first }.map { it.second }
        }.getOrDefault(emptyList())

        if (fromAndroidJson.isNotEmpty()) return fromAndroidJson

        // Pure-Kotlin fallback for JVM environments where android.jar JSONObject is stubbed
        val indexedFallback = mutableListOf<Pair<Int, DiscoveredWebImage>>()
        val pageBlocks = jsonString.split(Regex("\"pageid\"\\s*:")).drop(1)
        for (block in pageBlocks) {
            val pageId = Regex("^\\s*(\\d+)").find(block)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: block.hashCode()
            val sortIndex = Regex("\"index\"\\s*:\\s*(\\d+)").find(block)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE
            val titleRaw = Regex("\"title\"\\s*:\\s*\"([^\"]+)\"").find(block)?.groupValues?.getOrNull(1).orEmpty()
            val fullUrl = Regex("\"url\"\\s*:\\s*\"([^\"]+)\"").find(block)?.groupValues?.getOrNull(1).orEmpty()
            if (fullUrl.isBlank()) continue
            val thumbUrl = Regex("\"thumburl\"\\s*:\\s*\"([^\"]+)\"").find(block)?.groupValues?.getOrNull(1).orEmpty().ifBlank { fullUrl }
            val mime = Regex("\"mime\"\\s*:\\s*\"([^\"]+)\"").find(block)?.groupValues?.getOrNull(1).orEmpty().ifBlank { "image/jpeg" }.lowercase(Locale.US)
            if (pngOnly && mime != "image/png") continue
            val cleanTitle = titleRaw.removePrefix("File:").substringBeforeLast('.').replace('_', ' ').trim().ifBlank { "Wikimedia Image" }
            indexedFallback.add(
                sortIndex to DiscoveredWebImage(
                    id = "wiki_$pageId",
                    title = cleanTitle,
                    thumbnailUrl = thumbUrl,
                    fullImageUrl = fullUrl,
                    mimeType = mime,
                    sourceLabel = "Wikimedia Commons",
                    isTransparentPng = mime == "image/png"
                )
            )
        }
        return indexedFallback.sortedBy { it.first }.map { it.second }
    }

    fun parseOpenverseJson(jsonString: String, pngOnly: Boolean = false): List<DiscoveredWebImage> {
        if (jsonString.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(jsonString)
            val resultsArr = root.optJSONArray("results") ?: return emptyList()
            val out = mutableListOf<DiscoveredWebImage>()
            for (i in 0 until resultsArr.length()) {
                val item = resultsArr.optJSONObject(i) ?: continue
                val fullUrl = item.optString("url", "")
                if (fullUrl.isBlank()) continue
                val thumbUrl = item.optString("thumbnail", fullUrl).ifBlank { fullUrl }
                val filetype = item.optString("filetype", if (pngOnly) "png" else "jpg").lowercase(Locale.US)
                if (pngOnly && filetype != "png" && !fullUrl.endsWith(".png", ignoreCase = true)) continue

                val license = item.optString("license", "cc0").uppercase(Locale.US)
                out.add(
                    DiscoveredWebImage(
                        id = "ov_${item.optString("id", i.toString())}",
                        title = item.optString("title", "Openverse Image").ifBlank { "Openverse Image" },
                        thumbnailUrl = thumbUrl,
                        fullImageUrl = fullUrl,
                        mimeType = "image/$filetype",
                        sourceLabel = "Openverse • $license",
                        isTransparentPng = filetype == "png" || pngOnly
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    /**
     * Static Webpage DOM Image Extractor (`abs:src` and `abs:data-src` resolution).
     */
    suspend fun extractImagesFromWebpageUrl(
        webpageUrl: String,
        transparentOnly: Boolean = false
    ): List<DiscoveredWebImage> = withContext(Dispatchers.IO) {
        val cleanUrl = webpageUrl.trim().let {
            if (!it.startsWith("http://") && !it.startsWith("https://")) "https://$it" else it
        }
        val html = httpGetWithHeaders(
            urlString = cleanUrl,
            userAgent = DESKTOP_USER_AGENT,
            includeApiUserAgent = false
        ) ?: return@withContext emptyList()

        extractImageUrlsFromHtmlDom(html = html, baseUrl = cleanUrl, transparentOnly = transparentOnly)
    }

    fun extractImageUrlsFromHtmlDom(
        html: String,
        baseUrl: String,
        transparentOnly: Boolean = false
    ): List<DiscoveredWebImage> {
        if (html.isBlank()) return emptyList()
        val baseUri = runCatching { URI(baseUrl) }.getOrNull()
        val imgTagRegex = Regex("<img\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val srcAttrRegex = Regex("\\b(?:data-src|data-lazy-src|src)\\s*=\\s*([\"'])(.*?)\\1", RegexOption.IGNORE_CASE)
        val altAttrRegex = Regex("\\balt\\s*=\\s*([\"'])(.*?)\\1", RegexOption.IGNORE_CASE)

        val discovered = mutableListOf<DiscoveredWebImage>()
        val seenUrls = HashSet<String>()

        for (match in imgTagRegex.findAll(html)) {
            val tagText = match.value
            val candidateUrls = srcAttrRegex.findAll(tagText).map { it.groupValues[2].trim() }.toList()
            val rawUrl = candidateUrls.firstOrNull { it.isNotBlank() && !it.startsWith("data:") } ?: continue
            val absUrl = resolveAbsoluteUrl(baseUri, rawUrl) ?: continue
            if (!absUrl.startsWith("http")) continue
            if (transparentOnly && !absUrl.contains(".png", ignoreCase = true)) continue
            if (!seenUrls.add(absUrl)) continue

            val altText = altAttrRegex.find(tagText)?.groupValues?.getOrNull(2)?.trim().orEmpty()
            val fallbackName = absUrl.substringAfterLast('/').substringBefore('?').substringBeforeLast('.')
                .replace('-', ' ').replace('_', ' ').trim()
            val title = altText.ifBlank { fallbackName }.ifBlank { "Extracted Web Image ${discovered.size + 1}" }

            discovered.add(
                DiscoveredWebImage(
                    id = "dom_${absUrl.hashCode()}",
                    title = title.take(48),
                    thumbnailUrl = absUrl,
                    fullImageUrl = absUrl,
                    mimeType = if (absUrl.contains(".png", true)) "image/png" else "image/jpeg",
                    sourceLabel = runCatching { baseUri?.host ?: "Webpage DOM" }.getOrDefault("Webpage DOM"),
                    isTransparentPng = absUrl.contains(".png", true)
                )
            )
            if (discovered.size >= 60) break
        }
        return discovered
    }

    private fun resolveAbsoluteUrl(baseUri: URI?, rawAttr: String): String? {
        val trimmed = rawAttr.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("data:") || trimmed.startsWith("javascript:")) return null
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        if (trimmed.startsWith("//")) return "https:$trimmed"
        return runCatching {
            baseUri?.resolve(trimmed)?.toString()
        }.getOrNull()
    }

    // =========================================================================
    // PIPELINE B: Search Transparent PNGs + Auto Background Cutout
    // =========================================================================

    suspend fun searchTransparentPngAssets(
        query: String,
        category: String = "All",
        page: Int = 1
    ): List<DiscoveredWebImage> = withContext(Dispatchers.IO) {
        val effectiveQuery = when {
            query.isNotBlank() -> query.trim()
            category != "All" && category.isNotBlank() -> category
            else -> "transparent cutout sticker"
        }
        val safePage = page.coerceAtLeast(1)
        val cacheKey = "${effectiveQuery.lowercase(Locale.US)}|${category.lowercase(Locale.US)}|page=$safePage"
        synchronized(transparentPngCache) {
            transparentPngCache.get(cacheKey)?.let { if (it.isNotEmpty()) return@withContext it }
        }

        val remotePngs = OpenWebImageScraper.searchOpenWebImages(
            query = effectiveQuery,
            page = safePage,
            transparentOnly = true
        )

        if (remotePngs.isNotEmpty()) {
            synchronized(transparentPngCache) {
                transparentPngCache.put(cacheKey, remotePngs)
            }
        }
        remotePngs
    }

    private val collectionIconsCache = LruCache<String, List<VectorIconSearchResult>>(16)

    /**
     * Strict Download Verification Before Canvas Insertion:
     * 1. Attempts to download and decode `item.fullImageUrl` on `Dispatchers.IO` (8-second timeout).
     * 2. Automatic Thumbnail Fallback: If `fullImageUrl` fails or is blocked, immediately downloads and decodes
     *    `item.thumbnailUrl` (hosted on the fast Bing/Wikimedia/Openverse CDN).
     * 3. Verifies `decodedBitmap != null && decodedBitmap.width > 1 && decodedBitmap.height > 1`.
     * 4. Optionally bakes a 3D Metallic Finish (`Silver Chrome`, `Gold Luxe`, `Platinum Ice`, etc.) into the bitmap.
     * 5. Returns `null` if both fail — NEVER inserts a placeholder bitmap onto the canvas!
     */
    suspend fun downloadAndPrepareImageAsset(
        context: Context,
        item: DiscoveredWebImage,
        autoStripBackground: Boolean,
        enforceAlphaVerification: Boolean,
        metallicFinishId: String = "original"
    ): PreparedImageAssetResult? = withContext(Dispatchers.IO) {
        val primaryBmp = downloadBitmapFromUrl(item.fullImageUrl)
        val rawBitmap = if (primaryBmp != null && primaryBmp.width > 1 && primaryBmp.height > 1) {
            primaryBmp
        } else {
            val fallbackThumb = if (item.thumbnailUrl.isNotBlank() && item.thumbnailUrl != item.fullImageUrl) {
                downloadBitmapFromUrl(item.thumbnailUrl)
            } else {
                null
            }
            if (fallbackThumb != null && fallbackThumb.width > 1 && fallbackThumb.height > 1) {
                fallbackThumb
            } else {
                null
            }
        } ?: return@withContext null

        val hasNativeAlpha = OnDeviceBackgroundStripper.hasGenuineTransparency(rawBitmap)
        val shouldStrip = autoStripBackground || (enforceAlphaVerification && !hasNativeAlpha)

        val alphaBitmap = if (shouldStrip) {
            OnDeviceBackgroundStripper.stripBackgroundToTransparent(
                source = rawBitmap,
                forceStrip = autoStripBackground
            )
        } else if (item.isTransparentPng || hasNativeAlpha) {
            OnDeviceBackgroundStripper.trimTransparentMargins(rawBitmap)
        } else {
            rawBitmap
        }

        val finish = ThreeDMetallicFinish.fromId(metallicFinishId)
        val processedBitmap = SvgAnd3DIconCatalogs.applyMetallicFinishToBitmap(alphaBitmap, finish)

        if (processedBitmap.width <= 1 || processedBitmap.height <= 1) {
            return@withContext null
        }

        val fileId = "ingested_${kotlin.math.abs((item.id + "_" + autoStripBackground + "_" + finish.id).hashCode())}.png"
        val blobDir = AssetImportEngine.getMediaBlobDir(context) ?: File(context.filesDir, "zenith_media_blobs").apply { mkdirs() }
        val outFile = File(blobDir, fileId)
        FileOutputStream(outFile).use { fos ->
            processedBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        val fileUri = Uri.fromFile(outFile).toString()
        AssetImportEngine.cacheBitmapDirectly(fileUri, processedBitmap, context)

        PreparedImageAssetResult(
            fileUri = fileUri,
            bitmapWidth = processedBitmap.width,
            bitmapHeight = processedBitmap.height,
            wasBackgroundStripped = shouldStrip,
            hasTrueAlpha = OnDeviceBackgroundStripper.hasGenuineTransparency(processedBitmap)
        )
    }

    // =========================================================================
    // PIPELINE C: Search 2D Vector Icons — 300,000+ SVG Icons (Iconify API)
    // =========================================================================

    suspend fun searchIconifyVectorIcons(
        query: String,
        prefixFilter: String = "",
        categoryQuery: String = "",
        offset: Int = 0,
        limit: Int = 96
    ): List<VectorIconSearchResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        val cleanPrefix = prefixFilter.trim()
        val cleanCategory = categoryQuery.trim()
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit.coerceIn(16, 120)

        val cacheKey = "${cleanQuery.lowercase(Locale.US)}|${cleanPrefix.lowercase(Locale.US)}|${cleanCategory.lowercase(Locale.US)}|$safeOffset|$safeLimit"
        synchronized(vectorIconSearchCache) {
            vectorIconSearchCache.get(cacheKey)?.let { if (it.isNotEmpty()) return@withContext it }
        }

        // Case 1: No search query and "Popular Mix" category selected
        if (cleanQuery.isEmpty() && cleanCategory.isEmpty()) {
            if (cleanPrefix.isEmpty()) {
                // Return our 80 diverse starter icons on page 0; on subsequent pages, browse Lucide/Phosphor collections
                if (safeOffset == 0) {
                    val starter = SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS
                    synchronized(vectorIconSearchCache) {
                        vectorIconSearchCache.put(cacheKey, starter)
                    }
                    return@withContext starter
                } else {
                    val collectionMore = fetchIconifyCollectionIcons(
                        prefix = "lucide",
                        offset = (safeOffset - SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS.size).coerceAtLeast(0),
                        limit = safeLimit
                    )
                    if (collectionMore.isNotEmpty()) {
                        synchronized(vectorIconSearchCache) {
                            vectorIconSearchCache.put(cacheKey, collectionMore)
                        }
                        return@withContext collectionMore
                    }
                }
            } else {
                // Specific pack chip selected (e.g., lucide, mdi, ph, solar, tabler, ri, simple-icons) -> Full Collection Browse!
                val packIcons = fetchIconifyCollectionIcons(
                    prefix = cleanPrefix,
                    offset = safeOffset,
                    limit = safeLimit
                )
                if (packIcons.isNotEmpty()) {
                    synchronized(vectorIconSearchCache) {
                        vectorIconSearchCache.put(cacheKey, packIcons)
                    }
                    return@withContext packIcons
                }
            }
        }

        // Case 2: User entered a search query or selected a Category Chip (never defaults to "star")
        val effectiveQuery = cleanQuery.ifEmpty { cleanCategory }
        val starterFiltered = SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS.filter { item ->
            val matchesPrefix = cleanPrefix.isEmpty() || item.prefix.equals(cleanPrefix, ignoreCase = true)
            val terms = effectiveQuery.split(" ").filter { it.isNotBlank() }
            val matchesQuery = terms.isEmpty() || terms.any { term ->
                item.name.contains(term, ignoreCase = true) || item.prefix.contains(term, ignoreCase = true)
            }
            matchesPrefix && matchesQuery
        }

        val remoteIcons = if (effectiveQuery.isNotEmpty()) {
            val terms = effectiveQuery.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (terms.size > 1 && cleanQuery.isEmpty()) {
                // Multi-keyword category chip: query the first 3 keywords or combined query and merge diverse results
                val combined = mutableListOf<VectorIconSearchResult>()
                val perTermLimit = (safeLimit / terms.take(3).size.coerceAtLeast(1)).coerceAtLeast(32)
                val perTermOffset = safeOffset / terms.take(3).size.coerceAtLeast(1)
                for (term in terms.take(3)) {
                    val encodedTerm = URLEncoder.encode(term, "UTF-8")
                    val prefixParam = if (cleanPrefix.isNotEmpty()) "&prefixes=${URLEncoder.encode(cleanPrefix, "UTF-8")}" else ""
                    val url = "https://api.iconify.design/search?query=$encodedTerm&limit=$perTermLimit&start=$perTermOffset$prefixParam"
                    val resp = httpGetWithHeaders(url, DESKTOP_USER_AGENT, false)
                    if (!resp.isNullOrBlank()) {
                        combined.addAll(parseIconifySearchResponse(resp))
                    }
                }
                combined.distinctBy { it.id }
            } else {
                val encodedQuery = URLEncoder.encode(effectiveQuery, "UTF-8")
                val prefixParam = if (cleanPrefix.isNotEmpty()) "&prefixes=${URLEncoder.encode(cleanPrefix, "UTF-8")}" else ""
                val endpoint = "https://api.iconify.design/search?query=$encodedQuery&limit=$safeLimit&start=$safeOffset$prefixParam"
                val responseText = httpGetWithHeaders(
                    urlString = endpoint,
                    userAgent = DESKTOP_USER_AGENT,
                    includeApiUserAgent = false
                )
                if (!responseText.isNullOrBlank()) {
                    parseIconifySearchResponse(responseText)
                } else {
                    emptyList()
                }
            }
        } else {
            emptyList()
        }

        val merged = if (safeOffset == 0) {
            (remoteIcons + starterFiltered).distinctBy { it.id }.take(safeLimit)
        } else {
            remoteIcons.distinctBy { it.id }.take(safeLimit)
        }
        val finalIcons = if (merged.isNotEmpty()) {
            hydrateIconifyBatchPreviews(merged)
        } else if (safeOffset == 0) {
            starterFiltered.ifEmpty { SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS }
        } else {
            emptyList()
        }

        if (finalIcons.isNotEmpty()) {
            synchronized(vectorIconSearchCache) {
                vectorIconSearchCache.put(cacheKey, finalIcons)
            }
        }
        finalIcons
    }

    private val svgFetchSemaphore = kotlinx.coroutines.sync.Semaphore(6)

    /**
     * Batch-hydrates `previewPathData` for a list of [VectorIconSearchResult] by grouping icons
     * with empty `previewPathData` by `prefix` and querying `https://api.iconify.design/{prefix}.json?icons=...`.
     * Prevents 96 individual `.svg` HTTP requests from firing simultaneously when the grid mounts.
     */
    private fun hydrateIconifyBatchPreviews(icons: List<VectorIconSearchResult>): List<VectorIconSearchResult> {
        val missingByPrefix = icons
            .filter { it.previewPathData.isBlank() }
            .groupBy { it.prefix }
        if (missingByPrefix.isEmpty()) return icons

        val hydratedPaths = HashMap<String, String>()
        for ((prefix, group) in missingByPrefix) {
            for (chunk in group.chunked(40)) {
                val namesCsv = chunk.joinToString(",") { it.name }
                val url = "https://api.iconify.design/${URLEncoder.encode(prefix, "UTF-8")}.json?icons=${URLEncoder.encode(namesCsv, "UTF-8")}"
                val jsonText = httpGetWithHeaders(url, DESKTOP_USER_AGENT, false) ?: continue
                runCatching {
                    val root = JSONObject(jsonText)
                    val defaultW = root.optInt("width", 24).toFloat().coerceAtLeast(1f)
                    val defaultH = root.optInt("height", 24).toFloat().coerceAtLeast(1f)
                    val iconsObj = root.optJSONObject("icons") ?: return@runCatching
                    val keys = iconsObj.keys()
                    while (keys.hasNext()) {
                        val iconName = keys.next()
                        val itemObj = iconsObj.optJSONObject(iconName) ?: continue
                        val body = itemObj.optString("body", "")
                        if (body.isBlank()) continue
                        val w = itemObj.optInt("width", defaultW.toInt()).toFloat().coerceAtLeast(1f)
                        val h = itemObj.optInt("height", defaultH.toInt()).toFloat().coerceAtLeast(1f)
                        val wrappedSvg = "<svg viewBox=\"0 0 $w $h\">$body</svg>"
                        val parsed = SvgAnd3DIconCatalogs.parseSvgXmlToVectorPath(wrappedSvg)
                        if (parsed != null && parsed.combinedPathData.isNotBlank()) {
                            val fullId = "$prefix:$iconName"
                            hydratedPaths[fullId] = parsed.combinedPathData
                            synchronized(svgContentCache) {
                                svgContentCache.put(fullId, parsed)
                            }
                        }
                    }
                }
            }
        }

        if (hydratedPaths.isEmpty()) return icons
        return icons.map { item ->
            val hydrated = hydratedPaths[item.id]
            if (!hydrated.isNullOrBlank()) item.copy(previewPathData = hydrated) else item
        }
    }

    /**
     * Fetches the full icon collection for a pack prefix from `https://api.iconify.design/collection?prefix=${prefix}`
     * and slices `[offset, offset + limit)` so users can browse thousands of icons in Lucide, Material, Phosphor, Solar, Tabler, Remix, and Simple Icons.
     */
    suspend fun fetchIconifyCollectionIcons(
        prefix: String,
        offset: Int = 0,
        limit: Int = 96
    ): List<VectorIconSearchResult> = withContext(Dispatchers.IO) {
        val cleanPrefix = prefix.trim().lowercase(Locale.US)
        if (cleanPrefix.isEmpty()) return@withContext SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS

        val fullList = synchronized(collectionIconsCache) {
            collectionIconsCache.get(cleanPrefix)
        } ?: run {
            val endpoint = "https://api.iconify.design/collection?prefix=${URLEncoder.encode(cleanPrefix, "UTF-8")}"
            val json = httpGetWithHeaders(
                urlString = endpoint,
                userAgent = DESKTOP_USER_AGENT,
                includeApiUserAgent = false
            )
            val parsed = if (!json.isNullOrBlank()) {
                parseIconifyCollectionResponse(cleanPrefix, json)
            } else {
                emptyList()
            }
            if (parsed.isNotEmpty()) {
                synchronized(collectionIconsCache) {
                    collectionIconsCache.put(cleanPrefix, parsed)
                }
            }
            parsed
        }

        if (fullList.isEmpty()) {
            val fallbackStarter = SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS.filter {
                it.prefix.equals(cleanPrefix, ignoreCase = true)
            }
            return@withContext if (offset == 0) fallbackStarter else emptyList()
        }

        val safeStart = offset.coerceAtLeast(0)
        if (safeStart >= fullList.size) return@withContext emptyList()
        val safeEnd = (safeStart + limit).coerceAtMost(fullList.size)
        hydrateIconifyBatchPreviews(fullList.subList(safeStart, safeEnd))
    }

    fun parseIconifyCollectionResponse(prefix: String, jsonString: String): List<VectorIconSearchResult> {
        if (jsonString.isBlank()) return emptyList()
        val starterMap = SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS.associateBy { it.id }
        val names = LinkedHashSet<String>()

        runCatching {
            val root = JSONObject(jsonString)
            val uncategorized = root.optJSONArray("uncategorized")
            if (uncategorized != null) {
                for (i in 0 until uncategorized.length()) {
                    val n = uncategorized.optString(i, "").trim()
                    if (n.isNotEmpty()) names.add(n)
                }
            }
            val categories = root.optJSONObject("categories")
            if (categories != null) {
                val keys = categories.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val arr = categories.optJSONArray(key) ?: continue
                    for (i in 0 until arr.length()) {
                        val n = arr.optString(i, "").trim()
                        if (n.isNotEmpty()) names.add(n)
                    }
                }
            }
        }

        if (names.isEmpty()) {
            // Regex fallback for JVM unit tests if org.json is stubbed
            val arrayBlocks = Regex("\\[([^\\[\\]]+)\\]").findAll(jsonString)
            for (block in arrayBlocks) {
                val content = block.groupValues[1]
                for (m in Regex("\"([a-z0-9-]+)\"").findAll(content)) {
                    val n = m.groupValues[1].trim()
                    if (n.isNotEmpty() && n != prefix) {
                        names.add(n)
                    }
                }
            }
        }

        return names.map { name ->
            val iconId = "$prefix:$name"
            VectorIconSearchResult(
                id = iconId,
                prefix = prefix,
                name = name,
                previewPathData = starterMap[iconId]?.previewPathData.orEmpty()
            )
        }
    }

    fun parseIconifySearchResponse(jsonString: String): List<VectorIconSearchResult> {
        if (jsonString.isBlank()) return emptyList()
        val starterMap = SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS.associateBy { it.id }
        val fromAndroidJson = runCatching {
            val root = JSONObject(jsonString)
            val iconsArr = root.optJSONArray("icons") ?: return@runCatching emptyList<VectorIconSearchResult>()
            val out = mutableListOf<VectorIconSearchResult>()
            for (i in 0 until iconsArr.length()) {
                val iconId = iconsArr.optString(i, "").trim()
                if (!iconId.contains(':')) continue
                val parts = iconId.split(':', limit = 2)
                val prefix = parts[0]
                val name = parts[1]
                val knownPreview = starterMap[iconId]?.previewPathData.orEmpty()
                out.add(
                    VectorIconSearchResult(
                        id = iconId,
                        prefix = prefix,
                        name = name,
                        previewPathData = knownPreview
                    )
                )
            }
            out
        }.getOrDefault(emptyList())

        if (fromAndroidJson.isNotEmpty()) return fromAndroidJson

        val iconsSection = Regex("\"icons\"\\s*:\\s*\\[([^\\]]+)\\]").find(jsonString)?.groupValues?.getOrNull(1) ?: return emptyList()
        return Regex("\"([a-zA-Z0-9_-]+:[a-zA-Z0-9_-]+)\"").findAll(iconsSection).mapNotNull { match ->
            val iconId = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (!iconId.contains(':')) return@mapNotNull null
            val parts = iconId.split(':', limit = 2)
            val prefix = parts[0]
            val name = parts[1]
            VectorIconSearchResult(
                id = iconId,
                prefix = prefix,
                name = name,
                previewPathData = starterMap[iconId]?.previewPathData.orEmpty()
            )
        }.toList()
    }

    /**
     * Fetches the standalone `.svg` XML from `https://api.iconify.design/${prefix}/${name}.svg`
     * on `Dispatchers.IO` (throttled with [svgFetchSemaphore]) and parses `<path>`, `<circle>`,
     * `<rect>`, `<polygon>`, `<polyline>`, `<ellipse>`, and `<line>` into a true vector [ParsedSvgDocument].
     */
    suspend fun fetchAndParseIconifySvg(
        iconId: String,
        svgUrl: String,
        fallbackPathData: String = ""
    ): ParsedSvgDocument? = withContext(Dispatchers.IO) {
        synchronized(svgContentCache) {
            svgContentCache.get(iconId)?.let { return@withContext it }
        }

        val svgXml = svgFetchSemaphore.acquire().let {
            try {
                httpGetWithHeaders(
                    urlString = svgUrl,
                    userAgent = DESKTOP_USER_AGENT,
                    includeApiUserAgent = false
                )
            } finally {
                svgFetchSemaphore.release()
            }
        }

        val parsed = if (!svgXml.isNullOrBlank()) {
            SvgAnd3DIconCatalogs.parseSvgXmlToVectorPath(svgXml)
        } else {
            null
        }

        val resolved = when {
            parsed != null && parsed.combinedPathData.isNotBlank() -> parsed
            fallbackPathData.isNotBlank() -> ParsedSvgDocument(
                combinedPathData = fallbackPathData,
                viewBoxWidth = 24f,
                viewBoxHeight = 24f
            )
            else -> {
                val starterMatch = SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS.firstOrNull { it.id == iconId }
                if (starterMatch != null && starterMatch.previewPathData.isNotBlank()) {
                    ParsedSvgDocument(starterMatch.previewPathData, 24f, 24f)
                } else {
                    null
                }
            }
        }

        if (resolved != null) {
            synchronized(svgContentCache) {
                svgContentCache.put(iconId, resolved)
            }
        }
        resolved
    }

    // =========================================================================
    // PIPELINE D: Browse 3D Studio Icons (3dicons CC0 CDN + Live Open-Web 3D PNG Search)
    // =========================================================================

    /**
     * Live Open-Web 3D Icon Search Fallback:
     * Queries the multi-source transparent PNG engine for `"${query} 3d icon render png"` so any search term
     * returns high-resolution transparent 3D renders even if it is not in the static 3dicons V1 catalog.
     */
    suspend fun searchLive3DIconsFromWeb(
        query: String,
        page: Int = 1
    ): List<DiscoveredWebImage> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        OpenWebImageScraper.searchOpenWebImages(
            query = "$clean 3d icon render png",
            page = page.coerceAtLeast(1),
            transparentOnly = true
        )
    }

    suspend fun downloadAndPrepare3DStudioIcon(
        context: Context,
        slug: String,
        angle: String,
        style: String,
        cdnUrl: String,
        metallicFinishId: String = "original"
    ): PreparedImageAssetResult? = withContext(Dispatchers.IO) {
        val cleanSlug = slug.trim()
        val lowerSlug = cleanSlug.lowercase(Locale.US)
        val candidateUrls = listOf(
            cdnUrl,
            "https://cdn.jsdelivr.net/gh/realvjy/3dicons@main/png/$angle/$lowerSlug-$angle-$style.png",
            "https://cdn.jsdelivr.net/gh/realvjy/3dicons@main/png/dynamic/$cleanSlug-dynamic-color.png",
            "https://cdn.jsdelivr.net/gh/realvjy/3dicons@main/png/dynamic/$lowerSlug-dynamic-color.png"
        ).distinct()

        var rawBmp: Bitmap? = null
        for (url in candidateUrls) {
            val bmp = downloadBitmapFromUrl(url)
            if (bmp != null && bmp.width > 1 && bmp.height > 1) {
                rawBmp = bmp
                break
            }
        }
        val validRaw = rawBmp ?: return@withContext null

        val trimmedBmp = OnDeviceBackgroundStripper.trimTransparentMargins(validRaw)
        if (trimmedBmp.width <= 1 || trimmedBmp.height <= 1) return@withContext null

        val finish = ThreeDMetallicFinish.fromId(metallicFinishId)
        val finishedBmp = SvgAnd3DIconCatalogs.applyMetallicFinishToBitmap(trimmedBmp, finish)

        val fileName = "3dicon_${lowerSlug}_${angle}_${style}_${finish.id}.png"
        val blobDir = AssetImportEngine.getMediaBlobDir(context) ?: File(context.filesDir, "zenith_media_blobs").apply { mkdirs() }
        val outFile = File(blobDir, fileName)
        FileOutputStream(outFile).use { fos ->
            finishedBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        val fileUri = Uri.fromFile(outFile).toString()
        AssetImportEngine.cacheBitmapDirectly(fileUri, finishedBmp, context)

        PreparedImageAssetResult(
            fileUri = fileUri,
            bitmapWidth = finishedBmp.width,
            bitmapHeight = finishedBmp.height,
            wasBackgroundStripped = false,
            hasTrueAlpha = true
        )
    }

    // =========================================================================
    // Low-Level HTTP & Bitmap Helpers (Spoofed Desktop Chrome 131 Headers)
    // =========================================================================

    private fun httpGetWithHeaders(
        urlString: String,
        userAgent: String,
        includeApiUserAgent: Boolean
    ): String? {
        return runCatching {
            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                if (includeApiUserAgent) {
                    setRequestProperty("Api-User-Agent", ZENITH_USER_AGENT)
                }
                setRequestProperty("Accept", "application/json, image/svg+xml, text/html, */*")
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            }
            try {
                if (connection.responseCode in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    null
                }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    fun downloadBitmapFromUrl(urlString: String): Bitmap? {
        val cleanUrl = urlString.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) return null
        return runCatching {
            val connection = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", OpenWebImageScraper.CHROME_131_USER_AGENT)
                setRequestProperty("Accept", OpenWebImageScraper.IMAGE_ACCEPT_HEADER)
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                if (cleanUrl.contains("wikimedia.org", ignoreCase = true)) {
                    setRequestProperty("Api-User-Agent", ZENITH_USER_AGENT)
                }
            }
            try {
                if (connection.responseCode !in 200..299) return null
                val bytes = connection.inputStream.use { it.readBytes() }
                if (bytes.isEmpty()) return null

                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
                if (boundsOpts.outWidth <= 1 || boundsOpts.outHeight <= 1) return null

                var sampleSize = 1
                val maxDim = 1600
                while (kotlin.math.max(boundsOpts.outWidth, boundsOpts.outHeight) / sampleSize > maxDim) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                if (decoded != null && decoded.width > 1 && decoded.height > 1) decoded else null
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }
}
