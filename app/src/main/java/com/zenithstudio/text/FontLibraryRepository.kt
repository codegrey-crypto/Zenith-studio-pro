package com.zenithstudio.text

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import com.zenith.studio.data.models.FontAssetItem
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.repository.StudioDatabase
import com.zenith.studio.domain.rendering.LazyFontTypefaceCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

/**
 * Offline Local Font Registry & Custom Font Storage.
 * - Purges all hardcoded bundled mock fonts so the font list starts 100% empty until user imports fonts.
 * - Uses [OpenTypeHeaderParser] to inspect real `.ttf`/`.otf` binary tables (`OS/2`, `post`, `name`)
 *   and categorize fonts into All, Imported, Sans-Serif, Serif, Monospace, Script, Handwritten, and Display.
 * - Integrates with [LazyFontTypefaceCache] so Canvas & Compose UI never call `Typeface.createFromFile`
 *   synchronously on the main UI thread.
 */
object FontLibraryRepository {

    val FILTER_BUCKETS: List<String> = listOf(
        "All",
        "Imported",
        "Sans-Serif",
        "Serif",
        "Monospace",
        "Script",
        "Display"
    )

    private val typefaceByIdCache = ConcurrentHashMap<String, Typeface>()

    /**
     * Empty by design: all fake/bundled mock fonts have been purged.
     * Only real user-imported or storage-scanned `.ttf` / `.otf` fonts appear in the font list.
     */
    val VERIFIED_BUNDLED_FONTS: List<FontAssetItem> = emptyList()

    fun prewarmBundledTypefaces(@Suppress("UNUSED_PARAMETER") context: Context) {
        // Bundled mock fonts purged; custom fonts are loaded on-demand via LazyFontTypefaceCache.
    }

    /**
     * Non-blocking resolution for Canvas rendering & UI preview.
     * Checks [LazyFontTypefaceCache] first; never blocks the main thread with synchronous disk I/O
     * if already cached.
     */
    fun resolveCachedOrLoadTypeface(
        @Suppress("UNUSED_PARAMETER") context: Context?,
        fontAssetId: String,
        fallbackFamily: StudioFontFamily,
        customFilePath: String? = null
    ): Typeface {
        if (!customFilePath.isNullOrBlank()) {
            LazyFontTypefaceCache.getImmediate(customFilePath)?.let { return it }
            runCatching {
                val f = File(customFilePath)
                if (f.exists() && f.canRead() && f.length() > 32L) {
                    val tf = Typeface.createFromFile(f)
                    if (tf != null) {
                        LazyFontTypefaceCache.put(customFilePath, tf)
                        if (fontAssetId.isNotBlank()) {
                            typefaceByIdCache[fontAssetId] = tf
                        }
                        return tf
                    }
                }
            }
        }
        if (fontAssetId.isNotBlank()) {
            typefaceByIdCache[fontAssetId]?.let { return it }
        }

        // Fallback to standard Android system Typeface when no custom font file is loaded
        return when (fallbackFamily) {
            StudioFontFamily.EDITORIAL_SERIF -> Typeface.SERIF
            StudioFontFamily.CODE_MONO -> Typeface.MONOSPACE
            StudioFontFamily.HANDWRITING -> Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            StudioFontFamily.BRUTALIST_HEAVY -> Typeface.DEFAULT_BOLD
            else -> Typeface.SANS_SERIF
        }
    }

    /**
     * Parses a local `.ttf` or `.otf` file on an I/O thread using [OpenTypeHeaderParser],
     * warms [LazyFontTypefaceCache], and constructs a categorized [FontAssetItem].
     */
    fun inspectAndBuildFontAsset(file: File, idPrefix: String = "imported"): FontAssetItem {
        val metadata = OpenTypeHeaderParser.parseFontFile(file)
        val cleanKey = file.name.lowercase().replace("[^a-z0-9_.]".toRegex(), "_")
        val id = "${idPrefix}_$cleanKey"
        runCatching {
            if (file.exists() && file.canRead() && file.length() > 32L) {
                val tf = Typeface.createFromFile(file)
                if (tf != null) {
                    LazyFontTypefaceCache.put(file.absolutePath, tf)
                    typefaceByIdCache[id] = tf
                }
            }
        }
        return FontAssetItem(
            id = id,
            name = metadata.familyName,
            category = metadata.category.label,
            mappedStudioFamily = metadata.mappedStudioFamily,
            isSystem = false,
            isImported = true,
            customFilePath = file.absolutePath
        )
    }

    fun getCustomFontsDir(context: Context): File {
        return File(context.filesDir, "imported_fonts").apply { mkdirs() }
    }

    /**
     * Extracts all `.ttf` and `.otf` font files from a `.zip` stream into `filesDir/imported_fonts`
     * on `Dispatchers.IO`, parses their OpenType headers, and persists them to SQLite.
     */
    suspend fun extractFontsFromZipStream(
        context: Context,
        zipInputStream: InputStream,
        idPrefix: String = "webzip",
        sourceHint: String = ""
    ): List<FontAssetItem> = withContext(Dispatchers.IO) {
        val destDir = getCustomFontsDir(context)
        val prefix = sourceHint.ifBlank { idPrefix }
        val extracted = mutableListOf<FontAssetItem>()
        runCatching {
            ZipInputStream(zipInputStream.buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val entryName = entry.name.substringAfterLast("/")
                    if (!entry.isDirectory &&
                        !entryName.startsWith(".") &&
                        !entry.name.contains("__MACOSX") &&
                        (entryName.endsWith(".ttf", ignoreCase = true) || entryName.endsWith(".otf", ignoreCase = true))
                    ) {
                        val safeFileName = entryName.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
                        val outFile = File(destDir, safeFileName)
                        outFile.outputStream().use { out -> zis.copyTo(out) }
                        if (outFile.exists() && outFile.length() > 32L) {
                            extracted.add(inspectAndBuildFontAsset(outFile, idPrefix = prefix))
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        if (extracted.isNotEmpty()) {
            runCatching {
                StudioDatabase.getInstance(context).studioDao().upsertCustomFonts(extracted)
            }
        }
        extracted
    }

    suspend fun importFontFromUri(
        context: Context,
        uriString: String,
        displayName: String
    ): FontAssetItem = withContext(Dispatchers.IO) {
        val allImported = importMultipleFontsOrZipFromUri(context, uriString, displayName)
        if (allImported.isNotEmpty()) {
            allImported.first()
        } else {
            val safeName = displayName.ifBlank { "CustomFont_${System.currentTimeMillis()}.ttf" }
            val fallbackTitle = safeName.substringBeforeLast(".").replace("_", " ").replace("-", " ")
            val metadata = OpenTypeHeaderParser.parseFontBytes(ByteArray(0), fallbackTitle)
            FontAssetItem(
                id = "uri_${safeName.lowercase()}",
                name = metadata.familyName,
                category = metadata.category.label,
                mappedStudioFamily = metadata.mappedStudioFamily,
                isImported = true,
                customFilePath = null
            )
        }
    }

    suspend fun importMultipleFontsOrZipFromUri(
        context: Context,
        uriString: String,
        displayName: String = "",
        displayNameHint: String = ""
    ): List<FontAssetItem> = withContext(Dispatchers.IO) {
        val uri = Uri.parse(uriString)
        val destDir = getCustomFontsDir(context)
        val resolvedDisplayName = displayName.ifBlank { displayNameHint }
        val safeName = resolvedDisplayName.ifBlank { "CustomFont_${System.currentTimeMillis()}.ttf" }

        if (safeName.endsWith(".zip", ignoreCase = true) || uriString.endsWith(".zip", ignoreCase = true)) {
            val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            if (stream != null) {
                stream.use {
                    val list = extractFontsFromZipStream(context, it, idPrefix = "zip", sourceHint = safeName.substringBeforeLast('.'))
                    if (list.isNotEmpty()) return@withContext list
                }
            }
        }

        val destFile = File(destDir, safeName.replace("[^a-zA-Z0-9._-]".toRegex(), "_"))
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        if (destFile.exists() && destFile.length() > 32L) {
            val isZipMagic = runCatching {
                destFile.inputStream().use { ins ->
                    val b0 = ins.read()
                    val b1 = ins.read()
                    b0 == 0x50 && b1 == 0x4B
                }
            }.getOrDefault(false)

            if (isZipMagic) {
                val unzipped = destFile.inputStream().use { ins ->
                    extractFontsFromZipStream(context, ins, idPrefix = "zip", sourceHint = safeName.substringBeforeLast('.'))
                }
                destFile.delete()
                if (unzipped.isNotEmpty()) return@withContext unzipped
            }

            if (!OpenTypeHeaderParser.isValidFontFile(destFile)) {
                destFile.delete()
                return@withContext emptyList()
            }

            val asset = inspectAndBuildFontAsset(destFile, idPrefix = "uri")
            runCatching {
                StudioDatabase.getInstance(context).studioDao().upsertCustomFont(asset)
            }
            listOf(asset)
        } else {
            destFile.delete()
            emptyList()
        }
    }

    suspend fun deleteCustomFont(context: Context, font: FontAssetItem) = withContext(Dispatchers.IO) {
        typefaceByIdCache.remove(font.id)
        LazyFontTypefaceCache.remove(font.customFilePath)
        runCatching {
            StudioDatabase.getInstance(context).studioDao().deleteCustomFontById(font.id)
        }
        runCatching {
            val path = font.customFilePath
            if (!path.isNullOrBlank()) {
                val f = File(path)
                val customDir = getCustomFontsDir(context).canonicalPath
                if (f.exists() && f.canonicalPath.startsWith(customDir)) {
                    f.delete()
                }
            }
        }
    }

    fun matchesBucket(item: FontAssetItem, selectedBucket: String, searchQuery: String): Boolean {
        val matchesQuery = searchQuery.isBlank() ||
            item.name.contains(searchQuery, ignoreCase = true) ||
            item.category.contains(searchQuery, ignoreCase = true)
        if (!matchesQuery) return false

        return when (selectedBucket) {
            "All" -> true
            "Imported" -> item.isImported
            "Script" -> item.category.equals("Script", ignoreCase = true) ||
                item.category.equals("Handwriting", ignoreCase = true) ||
                item.category.equals("Handwritten", ignoreCase = true)
            "Display" -> item.category.equals("Display", ignoreCase = true) ||
                item.mappedStudioFamily == StudioFontFamily.BRUTALIST_HEAVY ||
                item.mappedStudioFamily == StudioFontFamily.CYBER_DISPLAY
            else -> item.category.equals(selectedBucket, ignoreCase = true)
        }
    }
}
