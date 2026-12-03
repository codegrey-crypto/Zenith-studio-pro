package com.zenith.studio.data.models

import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.font.FontFamily
import com.zenith.studio.domain.rendering.LazyFontTypefaceCache

@Immutable
data class FontAssetItem(
    val id: String,
    val name: String,
    val category: String, // "Sans-Serif", "Serif", "Monospace", "Display", "Script", "Handwritten"
    val mappedStudioFamily: StudioFontFamily = StudioFontFamily.CLEAN_SANS,
    val isSystem: Boolean = false,
    val isImported: Boolean = false,
    val customFilePath: String? = null
) {
    val formatBadge: String
        get() {
            val lower = customFilePath?.lowercase().orEmpty()
            return when {
                lower.endsWith(".otf") -> "OTF"
                lower.endsWith(".woff2") -> "WOFF2"
                lower.endsWith(".woff") -> "WOFF"
                else -> "TTF"
            }
        }

    val fileSizeKb: Int
        get() {
            val p = customFilePath ?: return 0
            return FontCatalog.getCachedFileSizeKb(p)
        }
}

@Immutable
data class ScanFolderOption(
    val id: String,
    val label: String,
    val path: String
)

object FontCatalog {

    private val fileSizeCache = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun getCachedFileSizeKb(path: String): Int {
        fileSizeCache[path]?.let { return it }
        val computed = runCatching {
            val f = java.io.File(path)
            if (f.exists()) ((f.length() + 512L) / 1024L).toInt().coerceAtLeast(1) else 0
        }.getOrDefault(0)
        fileSizeCache[path] = computed
        return computed
    }

    val DEFAULT_SCAN_FOLDERS: List<ScanFolderOption> = listOf(
        ScanFolderOption("download", "Download", "/storage/emulated/0/Download"),
        ScanFolderOption("fonts", "Fonts", "/storage/emulated/0/Fonts"),
        ScanFolderOption("documents", "Documents", "/storage/emulated/0/Documents"),
        ScanFolderOption("telegram", "Telegram", "/storage/emulated/0/Download/Telegram"),
        ScanFolderOption("whatsapp", "WhatsApp", "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"),
        ScanFolderOption("dcim", "DCIM", "/storage/emulated/0/DCIM"),
        ScanFolderOption("root", "Root", "/storage/emulated/0")
    )

    val STANDARD_FONT_SCAN_DIRS: List<String> = DEFAULT_SCAN_FOLDERS.map { it.path }

    val SYSTEM_FONTS: List<FontAssetItem>
        get() = com.zenithstudio.text.FontLibraryRepository.VERIFIED_BUNDLED_FONTS

    /**
     * Purged of all fake/hardcoded catalog mock fonts.
     * Fonts are discovered and imported via the in-app Web Font Browser or Local Storage Scan.
     */
    val CATALOG_GOOGLE_FONTS: List<FontAssetItem> = emptyList()

    fun resolveComposeFontFamily(font: FontAssetItem): FontFamily {
        LazyFontTypefaceCache.getComposeFontFamilyImmediate(font.customFilePath)?.let { return it }
        return when (font.mappedStudioFamily) {
            StudioFontFamily.EDITORIAL_SERIF -> FontFamily.Serif
            StudioFontFamily.CODE_MONO -> FontFamily.Monospace
            StudioFontFamily.HANDWRITING -> FontFamily.Cursive
            else -> FontFamily.SansSerif
        }
    }

    fun resolveComposeFontFamily(
        @Suppress("UNUSED_PARAMETER") fontAssetId: String,
        fallbackFamily: StudioFontFamily,
        customFilePath: String? = null
    ): FontFamily {
        LazyFontTypefaceCache.getComposeFontFamilyImmediate(customFilePath)?.let { return it }
        return when (fallbackFamily) {
            StudioFontFamily.EDITORIAL_SERIF -> FontFamily.Serif
            StudioFontFamily.CODE_MONO -> FontFamily.Monospace
            StudioFontFamily.HANDWRITING -> FontFamily.Cursive
            else -> FontFamily.SansSerif
        }
    }

    fun resolveAndroidTypeface(
        context: Context?,
        fontAssetId: String,
        fallbackFamily: StudioFontFamily,
        customFilePath: String? = null
    ): Typeface {
        return com.zenithstudio.text.FontLibraryRepository.resolveCachedOrLoadTypeface(
            context = context,
            fontAssetId = fontAssetId,
            fallbackFamily = fallbackFamily,
            customFilePath = customFilePath
        )
    }
}
