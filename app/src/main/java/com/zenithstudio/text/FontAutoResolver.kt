package com.zenithstudio.text

import android.content.Context
import android.widget.Toast
import com.zenith.studio.data.models.FontAssetItem
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.repository.StudioDatabase
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.domain.rendering.LazyFontTypefaceCache
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Automatic Missing Font Resolver & Open-Source Font CDN Downloader (`FontAutoResolver.kt`).
 *
 * Implements the 2-Tier Missing Font Resolution Pipeline on Project Import:
 * - **Step 1**: Scans all `TEXT` layers in an imported [StudioDocument] for real-world font family names
 *   (e.g., `"Playfair Display"`, `"Montserrat"`, `"Great Vibes"`, `"Oswald"`, `"Edith Script"`).
 * - **Step 2 (Local Check)**: Matches against already-installed custom fonts in SQLite (`custom_fonts`)
 *   and binds matching `.ttf`/`.otf` files immediately.
 * - **Step 3 (Tier 1 — Silent CDN Auto-Download)**: Queries the official Google Fonts GitHub `.ttf`
 *   repository (`raw.githubusercontent.com/google/fonts/main/ofl/{slug}/{FontName}-Regular.ttf`,
 *   `-Bold.ttf`, `-Italic.ttf`, and variable `%5Bwght%5D.ttf` files), downloads found `.ttf` files into
 *   `filesDir/imported_fonts/`, registers them in Room/SQLite, binds `layer.customFontPath` on all
 *   matching `TEXT` layers, refreshes the canvas, and shows a confirmation Toast.
 * - **Step 4 (Tier 2 — Web Font Browser Fallback)**: Returns any remaining custom display/script fonts
 *   not found on the Google Fonts CDN so the workspace can offer one-tap / automatic search in the
 *   `Web Font Browser` (`https://www.dafont.com/search.php?q=...`).
 */
object FontAutoResolver {

    data class FontResolutionResult(
        val updatedDocument: StudioDocument,
        val newlyDownloadedFonts: List<FontAssetItem>,
        val matchedLocalFonts: List<FontAssetItem>,
        val unresolvedFontNames: List<String>
    )

    private val KNOWN_ID_TO_FAMILY_MAP: Map<String, String> = mapOf(
        "gf_playfair" to "Playfair Display",
        "gf_cinzel" to "Cinzel",
        "gf_cormorant" to "Cormorant Garamond",
        "gf_lora" to "Lora",
        "gf_merriweather" to "Merriweather",
        "gf_abril" to "Abril Fatface",
        "gf_montserrat" to "Montserrat",
        "gf_poppins" to "Poppins",
        "gf_space_grotesk" to "Space Grotesk",
        "gf_inter" to "Inter",
        "gf_outfit" to "Outfit",
        "gf_syne" to "Syne",
        "gf_bebas" to "Bebas Neue",
        "gf_anton" to "Anton",
        "gf_oswald" to "Oswald",
        "gf_teko" to "Teko",
        "gf_righteous" to "Righteous",
        "gf_orbitron" to "Orbitron",
        "gf_rajdhani" to "Rajdhani",
        "gf_audiowide" to "Audiowide",
        "gf_unbounded" to "Unbounded",
        "gf_russo" to "Russo One",
        "gf_pacifico" to "Pacifico",
        "gf_dancing_script" to "Dancing Script",
        "gf_great_vibes" to "Great Vibes",
        "gf_sacramento" to "Sacramento",
        "gf_satisfy" to "Satisfy",
        "gf_caveat" to "Caveat",
        "gf_jetbrains_mono" to "JetBrains Mono",
        "gf_space_mono" to "Space Mono",
        "gf_fira_code" to "Fira Code"
    )

    /**
     * Parses a numeric CSS/OpenType font weight (`100`..`900`) from a font name/ID string
     * and the layer's `isBold` flag.
     */
    fun parseRequestedFontWeight(rawFontNameOrId: String, isBold: Boolean): Int {
        val lower = rawFontNameOrId.lowercase(Locale.US)
        return when {
            lower.contains("900") || lower.contains("black") || lower.contains("heavy") && lower.contains("ultra") -> 900
            lower.contains("800") || lower.contains("extrabold") || lower.contains("extra bold") || lower.contains("extra-bold") || lower.contains("heavy") || lower.contains("ultrabold") -> 800
            lower.contains("700") || (lower.contains("bold") && !lower.contains("semi") && !lower.contains("demi") && !lower.contains("extra")) -> 700
            lower.contains("600") || lower.contains("semibold") || lower.contains("semi bold") || lower.contains("semi-bold") || lower.contains("demibold") -> 600
            lower.contains("500") || lower.contains("medium") -> 500
            lower.contains("200") || lower.contains("extralight") || lower.contains("extra light") || lower.contains("ultralight") -> 200
            lower.contains("100") || lower.contains("thin") || lower.contains("hairline") -> 100
            lower.contains("300") || lower.contains("light") -> if (isBold) 700 else 300
            isBold -> 700
            else -> 400
        }
    }

    fun weightToSuffixLabel(weight: Int): String = when {
        weight >= 900 -> "Black"
        weight >= 800 -> "ExtraBold"
        weight >= 700 -> "Bold"
        weight >= 600 -> "SemiBold"
        weight >= 500 -> "Medium"
        weight <= 100 -> "Thin"
        weight <= 200 -> "ExtraLight"
        weight <= 300 -> "Light"
        else -> "Regular"
    }

    /**
     * Applies the exact numeric weight (`100`..`900`) and italic slant to [baseTypeface]
     * so variable fonts and multi-weight families never collapse to Thin/Light (`100`/`300`)
     * when Bold (`700`), ExtraBold (`800`), or Black (`900`) is requested.
     */
    fun resolveTypefaceWithExactWeight(
        baseTypeface: android.graphics.Typeface,
        fontSpec: String,
        isBold: Boolean,
        isItalic: Boolean
    ): android.graphics.Typeface {
        val targetWeight = parseRequestedFontWeight(fontSpec, isBold)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            return android.graphics.Typeface.create(baseTypeface, targetWeight.coerceIn(100, 900), isItalic)
        }
        val styleFlags = when {
            (isBold || targetWeight >= 600) && isItalic -> android.graphics.Typeface.BOLD_ITALIC
            isBold || targetWeight >= 600 -> android.graphics.Typeface.BOLD
            isItalic -> android.graphics.Typeface.ITALIC
            else -> android.graphics.Typeface.NORMAL
        }
        return android.graphics.Typeface.create(baseTypeface, styleFlags)
    }

    private fun stripWeightSuffixFromFamily(rawName: String): String {
        val cleaned = rawName.trim()
            .replace(
                Regex("(?i)[-\\s_]+(thin|extralight|extra\\s*light|ultralight|light|regular|normal|medium|semibold|semi\\s*bold|demibold|extrabold|extra\\s*bold|ultrabold|heavy|black|bold|italic|[1-9]00)+$"),
                ""
            )
            .trim()
        return cleaned.ifBlank { rawName.trim() }
    }

    /**
     * Extracts a human-readable real-world font family name requested by a `TEXT` layer,
     * or `null` if the layer only uses a generic system default (`sys_roboto`, `CLEAN_SANS`, etc.).
     */
    fun extractRequestedFontName(rawFontAssetId: String, isBold: Boolean = false): String? {
        val trimmed = rawFontAssetId.trim()
        if (trimmed.isBlank()) return null

        val lower = trimmed.lowercase(Locale.US)
        KNOWN_ID_TO_FAMILY_MAP[lower]?.let { baseFam ->
            return if (isBold) "$baseFam Bold" else baseFam
        }

        val upper = trimmed.uppercase(Locale.US).replace("-", "_").replace(" ", "_")
        if (StudioFontFamily.entries.any { it.name == upper }) return null
        if (lower in setOf(
                "sys_roboto",
                "sys_serif",
                "sys_mono",
                "sys_cursive",
                "default",
                "system",
                "sans-serif",
                "sans_serif",
                "serif",
                "monospace",
                "roboto"
            )
        ) {
            return null
        }
        // Ignore internal generated custom IDs like "custom_1730000_..." or "cdn_1730000_..."
        if (lower.startsWith("custom_") || lower.startsWith("web_") || lower.startsWith("cdn_") || lower.startsWith("zip_")) {
            return null
        }
        // Clean up `gf_` prefix if present (e.g. "gf_playfair_display" -> "Playfair Display")
        val baseFamily = if (lower.startsWith("gf_")) {
            trimmed.removePrefix("gf_").removePrefix("GF_")
                .split("_", "-", " ")
                .filter { it.isNotBlank() }
                .joinToString(" ") { word ->
                    word.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
                }
        } else {
            stripWeightSuffixFromFamily(trimmed)
        }
        val weight = parseRequestedFontWeight(trimmed, isBold)
        val weightSuffix = weightToSuffixLabel(weight)
        return if (weight != 400) "$baseFamily $weightSuffix" else baseFamily
    }

    /**
     * Collects all unique real-world font family + weight specs referenced by `TEXT` layers in [document]
     * that do not yet have a valid local `customFontPath`.
     */
    fun scanRequiredFonts(document: StudioDocument): List<String> {
        val result = linkedSetOf<String>()
        for (ab in document.artboards) {
            for (layer in ab.layers) {
                if (layer.kind != LayerKind.TEXT) continue
                val hasExistingValidFile = !layer.customFontPath.isNullOrBlank() && File(layer.customFontPath).exists()
                if (hasExistingValidFile) continue
                val requested = extractRequestedFontName(layer.fontAssetId, layer.isBold)
                if (!requested.isNullOrBlank()) {
                    result.add(requested)
                }
            }
        }
        return result.toList()
    }

    private fun normalizeFontKey(name: String): String =
        stripWeightSuffixFromFamily(name)
            .lowercase(Locale.US)
            .replace(Regex("\\b(ttf|otf)\\b"), "")
            .replace(Regex("[^a-z0-9]"), "")

    fun doesFontMatchRequest(asset: FontAssetItem, requestedFontName: String): Boolean {
        val reqKey = normalizeFontKey(requestedFontName)
        if (reqKey.isBlank()) return false
        val reqWeight = parseRequestedFontWeight(requestedFontName, false)
        val assetWeight = parseRequestedFontWeight("${asset.name} ${asset.id} ${asset.customFilePath.orEmpty()}", false)
        val assetKey = normalizeFontKey(asset.name)
        val idKey = normalizeFontKey(asset.id)
        val familyMatches = assetKey == reqKey ||
            (assetKey.isNotBlank() && (assetKey.contains(reqKey) || reqKey.contains(assetKey))) ||
            idKey == reqKey
        if (!familyMatches) return false
        return kotlin.math.abs(assetWeight - reqWeight) <= 100
    }

    /**
     * Binds a newly downloaded or locally matched [FontAssetItem] to all `TEXT` layers in [document]
     * that requested [requestedFontName] (matching both family and weight tier).
     */
    fun bindFontToMatchingTextLayers(
        document: StudioDocument,
        requestedFontName: String,
        asset: FontAssetItem
    ): Pair<StudioDocument, Int> {
        var updatedCount = 0
        val reqNorm = normalizeFontKey(requestedFontName)
        val reqWeight = parseRequestedFontWeight(requestedFontName, false)
        val updatedArtboards = document.artboards.map { ab ->
            val nextLayers = ab.layers.map { layer ->
                if (layer.kind != LayerKind.TEXT) {
                    layer
                } else {
                    val req = extractRequestedFontName(layer.fontAssetId, layer.isBold)
                    val layerWeight = parseRequestedFontWeight(layer.fontAssetId, layer.isBold)
                    val matches = req != null &&
                        normalizeFontKey(req) == reqNorm &&
                        kotlin.math.abs(layerWeight - reqWeight) <= 100
                    if (matches) {
                        updatedCount++
                        layer.copy(
                            fontFamily = asset.mappedStudioFamily,
                            fontAssetId = asset.id,
                            customFontPath = asset.customFilePath,
                            isBold = layer.isBold || reqWeight >= 600
                        )
                    } else {
                        layer
                    }
                }
            }
            ab.copy(layers = nextLayers)
        }
        return document.copy(artboards = updatedArtboards) to updatedCount
    }

    /**
     * Executes Tier 1 (Local SQLite check + Silent Weight-Aware Fontsource / Google Fonts `.ttf` Auto-Download)
     * and returns [FontResolutionResult] containing the updated [StudioDocument], newly downloaded fonts,
     * and any remaining unresolved font names for Tier 2 (`Web Font Browser` fallback).
     */
    suspend fun resolveAndAutoDownloadMissingFonts(
        context: Context,
        document: StudioDocument,
        existingImportedFonts: List<FontAssetItem>
    ): FontResolutionResult = withContext(Dispatchers.IO) {
        val requiredFontNames = scanRequiredFonts(document)
        if (requiredFontNames.isEmpty()) {
            return@withContext FontResolutionResult(
                updatedDocument = document,
                newlyDownloadedFonts = emptyList(),
                matchedLocalFonts = emptyList(),
                unresolvedFontNames = emptyList()
            )
        }

        val dao = StudioDatabase.getInstance(context).studioDao()
        val dbFonts = runCatching { dao.getAllCustomFontsOnce() }.getOrDefault(emptyList())
        val allLocalFonts = (existingImportedFonts + dbFonts).distinctBy { it.customFilePath ?: it.id }

        var workingDoc = document
        val newlyDownloaded = mutableListOf<FontAssetItem>()
        val matchedLocal = mutableListOf<FontAssetItem>()
        val unresolved = mutableListOf<String>()

        for (fontName in requiredFontNames) {
            // 1. Check if exact family + weight is already installed locally on device
            val localMatch = allLocalFonts.firstOrNull { asset ->
                !asset.customFilePath.isNullOrBlank() &&
                    File(asset.customFilePath).exists() &&
                    doesFontMatchRequest(asset, fontName)
            }
            if (localMatch != null) {
                LazyFontTypefaceCache.loadAsync(localMatch.customFilePath)
                val (nextDoc, count) = bindFontToMatchingTextLayers(workingDoc, fontName, localMatch)
                if (count > 0) {
                    workingDoc = nextDoc
                    matchedLocal.add(localMatch)
                }
                continue
            }

            // 2. Tier 1: Silent Weight-Aware Auto-Download from Fontsource & Google Fonts Static `.ttf` CDNs
            val downloadedAsset = downloadFontFromGoogleFontsCdn(context, fontName)
            if (downloadedAsset != null && !downloadedAsset.customFilePath.isNullOrBlank()) {
                runCatching { dao.upsertCustomFont(downloadedAsset) }
                LazyFontTypefaceCache.loadAsync(downloadedAsset.customFilePath)
                val (nextDoc, _) = bindFontToMatchingTextLayers(workingDoc, fontName, downloadedAsset)
                workingDoc = nextDoc
                newlyDownloaded.add(downloadedAsset)

                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        "Auto-downloaded & applied font: ${downloadedAsset.name}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                // 3. Tier 2: Mark for Web Font Browser (DaFont / FontSpace) auto-search
                unresolved.add(stripWeightSuffixFromFamily(fontName))
            }
        }

        if (newlyDownloaded.isNotEmpty() || matchedLocal.isNotEmpty()) {
            LayerBitmapCacheManager.clearAllCaches()
            CanvasRenderer.clearArtboardCompositeCache()
        }

        FontResolutionResult(
            updatedDocument = workingDoc,
            newlyDownloadedFonts = newlyDownloaded,
            matchedLocalFonts = matchedLocal,
            unresolvedFontNames = unresolved.distinct()
        )
    }

    /**
     * Weight-Aware Auto-Font Downloader (`100`..`900`):
     * Prioritizes static weight-specific `.ttf` binaries from Fontsource CDN (`latin-${weight}-normal.ttf`)
     * and Google Fonts static directories (`${PascalName}-${WeightLabel}.ttf`) so requesting
     * `Montserrat Bold` (`700`), `Montserrat ExtraBold` (`800`), or `Montserrat Black` (`900`)
     * downloads the true heavy/bold binary instead of a Light (`300`) or Thin (`100`) variable default.
     */
    private fun downloadFontFromGoogleFontsCdn(
        context: Context,
        fontNameWithOptionalWeight: String
    ): FontAssetItem? {
        val requestedWeight = parseRequestedFontWeight(fontNameWithOptionalWeight, false)
        val weightLabel = weightToSuffixLabel(requestedWeight)
        val cleanFamily = stripWeightSuffixFromFamily(fontNameWithOptionalWeight)
            .replace(Regex("\\s+"), " ")
            .trim()
        val fontSlug = cleanFamily.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        val kebabSlug = cleanFamily.lowercase(Locale.US).trim().replace(Regex("[^a-z0-9]+"), "-")
        if (fontSlug.isBlank()) return null

        val pascalFileName = cleanFamily
            .split(" ", "-", "_")
            .filter { it.isNotBlank() }
            .joinToString("") { word ->
                word.replaceFirstChar { c -> c.titlecase(Locale.US) }
            }

        val fallbackWeights = when {
            requestedWeight >= 800 -> listOf(requestedWeight, 700, 900, 600, 400)
            requestedWeight >= 600 -> listOf(requestedWeight, 700, 800, 500, 400)
            requestedWeight <= 300 -> listOf(requestedWeight, 300, 400)
            else -> listOf(requestedWeight, 400, 500, 700)
        }.distinct()

        val candidateUrls = mutableListOf<String>()
        // 1. Fontsource Static Weight-Matched TTFs (exact 100..900 weight binary!)
        for (w in fallbackWeights) {
            candidateUrls.add("https://cdn.jsdelivr.net/fontsource/fonts/$kebabSlug@latest/latin-$w-normal.ttf")
        }
        // 2. Google Fonts Static Weight-Matched TTFs
        candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/ofl/$fontSlug/static/$pascalFileName-$weightLabel.ttf")
        candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/ofl/$fontSlug/$pascalFileName-$weightLabel.ttf")
        if (requestedWeight >= 600) {
            candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/ofl/$fontSlug/static/$pascalFileName-Bold.ttf")
            candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/ofl/$fontSlug/$pascalFileName-Bold.ttf")
        }
        candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/ofl/$fontSlug/$pascalFileName-Regular.ttf")
        candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/apache/$fontSlug/$pascalFileName-$weightLabel.ttf")
        candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/apache/$fontSlug/$pascalFileName-Regular.ttf")
        candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/ufl/$fontSlug/$pascalFileName-$weightLabel.ttf")
        // 3. Variable font fallback
        candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/ofl/$fontSlug/$pascalFileName%5Bwght%5D.ttf")
        candidateUrls.add("https://raw.githubusercontent.com/google/fonts/main/ofl/$fontSlug/$pascalFileName%5Bopsz,wght%5D.ttf")

        val destDir = FontLibraryRepository.getCustomFontsDir(context)
        val displayTitle = if (requestedWeight == 400) cleanFamily else "$cleanFamily $weightLabel"

        for (urlStr in candidateUrls.distinct()) {
            val downloadedFile = runCatching {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 10000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ZenithStudio-FontAutoResolver/2.0")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val tempFile = File(context.cacheDir, "gf_cdn_${fontSlug}_${requestedWeight}_${System.currentTimeMillis()}.ttf")
                    conn.inputStream.use { input ->
                        tempFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    conn.disconnect()
                    if (OpenTypeHeaderParser.isValidFontFile(tempFile)) {
                        val finalFile = File(destDir, "${pascalFileName}_${weightLabel}.ttf")
                        tempFile.copyTo(finalFile, overwrite = true)
                        tempFile.delete()
                        finalFile
                    } else {
                        tempFile.delete()
                        null
                    }
                } else {
                    conn.disconnect()
                    null
                }
            }.getOrNull()

            if (downloadedFile != null && downloadedFile.exists()) {
                return FontLibraryRepository.inspectAndBuildFontAsset(
                    file = downloadedFile,
                    idPrefix = "cdn_${requestedWeight}"
                ).copy(name = displayTitle)
            }
        }
        return null
    }
}
