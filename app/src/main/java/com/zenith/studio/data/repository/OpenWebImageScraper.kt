package com.zenith.studio.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Multi-Source Concurrent Open-Web Image & Transparent PNG Scraper.
 *
 * Queries 4 open-web sources concurrently on `Dispatchers.IO` with a spoofed Desktop Chrome 131
 * `User-Agent` and merges/deduplicates 50–100+ results per query with infinite scroll pagination (`page = 1, 2, 3...`):
 * 1. Bing Open-Web Async Image Scraper (`https://www.bing.com/images/async`) — extracts `a.iusc` `m` JSON (`murl`, `turl`, `t`)
 * 2. Google Images HTML Scraper (`https://www.google.com/search?tbm=isch`) — extracts high-res URLs & `encrypted-tbn0.gstatic.com` thumbnails
 * 3. Openverse REST API (`https://api.openverse.org/v1/images/`) — 30 results/page
 * 4. Wikimedia Commons Generator API (`https://commons.wikimedia.org/w/api.php`) — 30 results/page with 400px `iiurlwidth` thumbnails
 */
object OpenWebImageScraper {

    const val CHROME_131_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    const val IMAGE_ACCEPT_HEADER =
        "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8"

    const val HTML_ACCEPT_HEADER =
        "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8"

    /**
     * Executes a concurrent multi-source search across Bing Async, Google Images, Openverse,
     * and Wikimedia Commons for [query] at 1-indexed [page].
     */
    suspend fun searchOpenWebImages(
        query: String,
        page: Int = 1,
        transparentOnly: Boolean = false
    ): List<DiscoveredWebImage> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().ifEmpty { if (transparentOnly) "sticker cutout" else "portrait photography" }
        val safePage = page.coerceAtLeast(1)

        val merged = coroutineScope {
            val bingDeferred = async {
                runCatching { scrapeBingAsyncImages(cleanQuery, safePage, transparentOnly) }.getOrDefault(emptyList())
            }
            val googleDeferred = async {
                runCatching { scrapeGoogleImagesHtml(cleanQuery, safePage, transparentOnly) }.getOrDefault(emptyList())
            }
            val openverseDeferred = async {
                runCatching { queryOpenversePage(cleanQuery, safePage, transparentOnly) }.getOrDefault(emptyList())
            }
            val wikimediaDeferred = async {
                runCatching { queryWikimediaCommonsPage(cleanQuery, safePage, transparentOnly) }.getOrDefault(emptyList())
            }
            val wikimediaExpandedDeferred = async {
                // Secondary semantic query expansion on Wikimedia Commons to guarantee 60-100+ diverse results
                val expandedTerm = if (transparentOnly) "$cleanQuery icon" else "$cleanQuery photo"
                runCatching { queryWikimediaCommonsPage(expandedTerm, safePage, transparentOnly) }.getOrDefault(emptyList())
            }

            val allLists = listOf(
                bingDeferred.await(),
                googleDeferred.await(),
                openverseDeferred.await(),
                wikimediaDeferred.await(),
                wikimediaExpandedDeferred.await()
            )
            allLists.flatten()
        }

        // Deduplicate by normalized URL and filter out any empty/invalid URLs
        val seenUrls = HashSet<String>()
        val deduplicated = ArrayList<DiscoveredWebImage>(merged.size)
        for (item in merged) {
            val full = item.fullImageUrl.trim()
            val thumb = item.thumbnailUrl.trim()
            if (!full.startsWith("http") && !thumb.startsWith("http")) continue
            val key = full.ifEmpty { thumb }.lowercase(Locale.US)
            if (seenUrls.add(key)) {
                deduplicated.add(item)
            }
        }
        deduplicated
    }

    /**
     * 1. Bing Open-Web Async Image Scraper (35+ Results/Page):
     * - Regular Web Images URL:
     *   `https://www.bing.com/images/async?q=${encodedQuery}&first=${(page - 1) * 35}&count=35&adlt=moderate`
     * - Transparent PNG Cutouts URL:
     *   `https://www.bing.com/images/async?q=${encodedQuery}+png&first=${(page - 1) * 35}&count=35&qft=+filterui:photo-transparent`
     */
    fun scrapeBingAsyncImages(
        query: String,
        page: Int = 1,
        transparentOnly: Boolean = false
    ): List<DiscoveredWebImage> {
        val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")
        val firstOffset = ((page.coerceAtLeast(1) - 1) * 35).coerceAtLeast(0)
        val endpoint = if (transparentOnly) {
            "https://www.bing.com/images/async?q=$encodedQuery+png&first=$firstOffset&count=35&qft=+filterui:photo-transparent"
        } else {
            "https://www.bing.com/images/async?q=$encodedQuery&first=$firstOffset&count=35&adlt=moderate"
        }

        val html = fetchHtmlWithDesktopHeaders(endpoint) ?: return emptyList()
        return parseBingAsyncHtml(html, query, page, transparentOnly)
    }

    /**
     * Parses Bing `a.iusc` elements and their `m` JSON attribute (`murl`, `turl`, `t`).
     */
    fun parseBingAsyncHtml(
        html: String,
        fallbackQuery: String = "Web Image",
        page: Int = 1,
        transparentOnly: Boolean = false
    ): List<DiscoveredWebImage> {
        if (html.isBlank()) return emptyList()
        val results = mutableListOf<DiscoveredWebImage>()
        val seen = HashSet<String>()

        // Match <a ... class="...iusc..." ... m="{...}" ...> or any m="{&quot;...}" attribute in Bing async payload
        val mAttrRegex = Regex("""\bm\s*=\s*"([^"]*\{[^"]+\}[^"]*)"|\bm\s*=\s*'([^']*\{[^']+\}[^']*)'""", RegexOption.IGNORE_CASE)
        var index = 0
        for (match in mAttrRegex.findAll(html)) {
            val rawAttr = (match.groupValues.getOrNull(1)?.takeIf { it.isNotEmpty() }
                ?: match.groupValues.getOrNull(2).orEmpty())
            if (rawAttr.isBlank()) continue
            val unescapedJson = unescapeHtmlEntities(rawAttr)
            val parsed = parseBingMJsonAttribute(
                mJsonString = unescapedJson,
                fallbackTitle = fallbackQuery,
                itemIndex = (page - 1) * 35 + index,
                transparentOnly = transparentOnly
            )
            if (parsed != null && seen.add(parsed.fullImageUrl)) {
                results.add(parsed)
                index++
            }
        }
        return results
    }

    internal fun parseBingMJsonAttribute(
        mJsonString: String,
        fallbackTitle: String,
        itemIndex: Int,
        transparentOnly: Boolean
    ): DiscoveredWebImage? {
        var murl = ""
        var turl = ""
        var title = ""

        runCatching {
            val mJson = JSONObject(mJsonString)
            murl = mJson.optString("murl", "").trim()
            turl = mJson.optString("turl", "").trim()
            title = mJson.optString("t", "").trim()
        }

        // Pure-Kotlin regex fallback for JVM unit tests where android.jar JSONObject is stubbed
        if (murl.isBlank() && turl.isBlank()) {
            murl = Regex(""""murl"\s*:\s*"([^"]+)"""").find(mJsonString)?.groupValues?.getOrNull(1)
                ?.replace("\\/", "/").orEmpty().trim()
            turl = Regex(""""turl"\s*:\s*"([^"]+)"""").find(mJsonString)?.groupValues?.getOrNull(1)
                ?.replace("\\/", "/").orEmpty().trim()
            title = Regex(""""t"\s*:\s*"([^"]+)"""").find(mJsonString)?.groupValues?.getOrNull(1)
                .orEmpty().trim()
        }

        val resolvedFull = murl.ifBlank { turl }
        val resolvedThumb = turl.ifBlank { murl }
        if (!resolvedFull.startsWith("http")) return null

        val cleanTitle = title
            .replace("\uE000", "")
            .replace("\uE001", "")
            .replace(Regex("<[^>]*>"), "")
            .trim()
            .ifBlank { "${fallbackTitle.replaceFirstChar { it.uppercase() }} #${itemIndex + 1}" }

        val isPng = transparentOnly || resolvedFull.contains(".png", ignoreCase = true)
        return DiscoveredWebImage(
            id = "bing_${kotlin.math.abs((resolvedFull + "_" + itemIndex).hashCode())}",
            title = cleanTitle,
            thumbnailUrl = resolvedThumb,
            fullImageUrl = resolvedFull,
            mimeType = if (isPng) "image/png" else "image/jpeg",
            sourceLabel = if (transparentOnly) "Bing Transparent PNG" else "Bing Web Images",
            isTransparentPng = isPng
        )
    }

    /**
     * 2. Google Images HTML Scraper (Secondary Open-Web Source):
     * - Regular Web Images URL: `https://www.google.com/search?q=${encodedQuery}&tbm=isch&ijn=${page - 1}`
     * - Transparent PNG URL: `https://www.google.com/search?q=${encodedQuery}&tbm=isch&tbs=ic:trans&ijn=${page - 1}`
     */
    fun scrapeGoogleImagesHtml(
        query: String,
        page: Int = 1,
        transparentOnly: Boolean = false
    ): List<DiscoveredWebImage> {
        val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")
        val ijn = (page.coerceAtLeast(1) - 1).coerceAtLeast(0)
        val endpoint = if (transparentOnly) {
            "https://www.google.com/search?q=$encodedQuery&tbm=isch&tbs=ic:trans&ijn=$ijn"
        } else {
            "https://www.google.com/search?q=$encodedQuery&tbm=isch&ijn=$ijn"
        }

        val html = fetchHtmlWithDesktopHeaders(endpoint) ?: return emptyList()
        return parseGoogleImagesHtml(html, query, page, transparentOnly)
    }

    fun parseGoogleImagesHtml(
        html: String,
        fallbackQuery: String = "Web Image",
        page: Int = 1,
        transparentOnly: Boolean = false
    ): List<DiscoveredWebImage> {
        if (html.isBlank()) return emptyList()
        val results = mutableListOf<DiscoveredWebImage>()
        val seen = HashSet<String>()

        // Collect encrypted-tbn0.gstatic.com thumbnails
        val thumbs = Regex("""https://encrypted-tbn0\.gstatic\.com/images\?q=tbn:[^"'\s\\<>]+""")
            .findAll(html)
            .map { decodeUnicodeEscapes(unescapeHtmlEntities(it.value)) }
            .distinct()
            .toList()

        // Collect full-res image URLs embedded in Google Images script blocks: ["https://...",width,height]
        val fullUrls = Regex("""\["(https?://[^"\\]+\.(?:jpg|jpeg|png|webp)(?:\?[^"\\]*)?)",\s*\d+,\s*\d+\]""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .mapNotNull { it.groupValues.getOrNull(1)?.let { u -> decodeUnicodeEscapes(unescapeHtmlEntities(u)) } }
            .filterNot { it.contains("gstatic.com") || it.contains("google.com") }
            .distinct()
            .toList()

        val count = kotlin.math.max(thumbs.size, fullUrls.size).coerceAtMost(40)
        for (i in 0 until count) {
            val full = fullUrls.getOrNull(i) ?: thumbs.getOrNull(i) ?: continue
            val thumb = thumbs.getOrNull(i) ?: full
            if (!seen.add(full)) continue
            val isPng = transparentOnly || full.contains(".png", ignoreCase = true)
            results.add(
                DiscoveredWebImage(
                    id = "gimg_${page}_${i}_${kotlin.math.abs(full.hashCode())}",
                    title = "${fallbackQuery.replaceFirstChar { it.uppercase() }} ${i + 1}",
                    thumbnailUrl = thumb,
                    fullImageUrl = full,
                    mimeType = if (isPng) "image/png" else "image/jpeg",
                    sourceLabel = if (transparentOnly) "Web Transparent PNG" else "Google Web Images",
                    isTransparentPng = isPng
                )
            )
        }
        return results
    }

    /**
     * 3. Openverse REST API (`https://api.openverse.org/v1/images/?q=${encodedQuery}&page=${page}&page_size=30`).
     */
    fun queryOpenversePage(
        query: String,
        page: Int = 1,
        transparentOnly: Boolean = false
    ): List<DiscoveredWebImage> {
        val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")
        val extParam = if (transparentOnly) "&extension=png" else ""
        val endpoint = "https://api.openverse.org/v1/images/?q=$encodedQuery&page=${page.coerceAtLeast(1)}&page_size=30$extParam"
        val json = fetchHtmlWithDesktopHeaders(endpoint, acceptHeader = "application/json") ?: return emptyList()
        return AssetIngestionRepository.parseOpenverseJson(json, pngOnly = transparentOnly)
    }

    /**
     * 4. Wikimedia Commons Generator API (`gsrlimit=30&iiurlwidth=400&gsroffset=${(page - 1) * 30}`).
     */
    fun queryWikimediaCommonsPage(
        query: String,
        page: Int = 1,
        transparentOnly: Boolean = false
    ): List<DiscoveredWebImage> {
        val searchExpr = if (transparentOnly) "filetype:png ${query.trim()}" else "filetype:bitmap ${query.trim()}"
        val encodedSearch = URLEncoder.encode(searchExpr, "UTF-8")
        val offset = ((page.coerceAtLeast(1) - 1) * 30).coerceAtLeast(0)
        val endpoint = "https://commons.wikimedia.org/w/api.php" +
            "?action=query&generator=search&gsrnamespace=6" +
            "&gsrsearch=$encodedSearch&gsrlimit=30&gsroffset=$offset" +
            "&prop=imageinfo&iiprop=url|mime|extmetadata&iiurlwidth=400&format=json"

        val json = fetchHtmlWithDesktopHeaders(
            urlString = endpoint,
            acceptHeader = "application/json",
            includeWikimediaApiHeader = true
        ) ?: return emptyList()
        return AssetIngestionRepository.parseWikimediaPagesJson(json, pngOnly = transparentOnly)
    }

    internal fun fetchHtmlWithDesktopHeaders(
        urlString: String,
        acceptHeader: String = HTML_ACCEPT_HEADER,
        includeWikimediaApiHeader: Boolean = false
    ): String? {
        return runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", CHROME_131_USER_AGENT)
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                if (includeWikimediaApiHeader) {
                    setRequestProperty("Api-User-Agent", AssetIngestionRepository.ZENITH_USER_AGENT)
                }
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    internal fun unescapeHtmlEntities(input: String): String {
        return input
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&amp;", "&")
            .replace("&#38;", "&")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    internal fun decodeUnicodeEscapes(input: String): String {
        return input
            .replace("\\u003d", "=")
            .replace("\\u0026", "&")
            .replace("\\u002f", "/")
            .replace("\\/", "/")
    }
}
