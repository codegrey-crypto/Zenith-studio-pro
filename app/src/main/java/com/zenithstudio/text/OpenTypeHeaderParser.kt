package com.zenithstudio.text

import androidx.compose.runtime.Immutable
import com.zenith.studio.data.models.StudioFontFamily
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

enum class OpenTypeFontCategory(val label: String) {
    SANS_SERIF("Sans-Serif"),
    SERIF("Serif"),
    MONOSPACE("Monospace"),
    SCRIPT("Script"),
    DISPLAY("Display")
}

@Immutable
data class OpenTypeFontMetadata(
    val familyName: String,
    val category: OpenTypeFontCategory,
    val sFamilyClass: Int,
    val panose: ByteArray,
    val isFixedPitch: Boolean,
    val mappedStudioFamily: StudioFontFamily
)

/**
 * Offline Binary TTF/OTF Header & Table Parser (`<300 LOC`).
 * Inspects the OpenType/TrueType `OS/2`, `post`, and `name` tables to automatically
 * classify fonts into Sans-Serif, Serif, Monospace, Script, or Display.
 */
object OpenTypeHeaderParser {

    fun parseFontFile(file: File): OpenTypeFontMetadata {
        val fallbackName = file.nameWithoutExtension
            .replace("_", " ")
            .replace("-", " ")
            .trim()
            .ifBlank { "Custom Font" }

        if (!file.exists() || !file.canRead() || file.length() < 32L) {
            return fallbackMetadata(fallbackName)
        }

        return runCatching {
            val maxBytes = file.length().coerceAtMost(256 * 1024L).toInt()
            val bytes = ByteArray(maxBytes)
            RandomAccessFile(file, "r").use { raf ->
                raf.readFully(bytes)
            }
            parseFontBytes(bytes, fallbackName)
        }.getOrElse {
            fallbackMetadata(fallbackName)
        }
    }

    fun isValidFontFile(file: File): Boolean {
        if (!file.exists() || !file.canRead() || file.length() < 32L) return false
        return runCatching {
            val header = ByteArray(12)
            RandomAccessFile(file, "r").use { raf ->
                raf.readFully(header)
            }
            val buf = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
            val magic = buf.getInt(0)
            magic == 0x00010000 ||
                magic == 0x74727565 || // 'true'
                magic == 0x4F54544F || // 'OTTO'
                magic == 0x774F4646 || // 'wOFF'
                magic == 0x774F4632    // 'wOF2'
        }.getOrDefault(false)
    }

    fun parseFontBytes(bytes: ByteArray, fallbackName: String = "Custom Font"): OpenTypeFontMetadata {
        if (bytes.size < 12) return fallbackMetadata(fallbackName)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)

        val sfntVersion = buf.getInt(0)
        // Valid TrueType (0x00010000, 'true'), OpenType CFF ('OTTO'), or WOFF/WOFF2
        val isValidSfnt = sfntVersion == 0x00010000 ||
            sfntVersion == 0x74727565 ||
            sfntVersion == 0x4F54544F
        if (!isValidSfnt) return fallbackMetadata(fallbackName)

        val numTables = buf.getShort(4).toInt() and 0xFFFF
        var os2Offset = -1
        var os2Length = 0
        var postOffset = -1
        var postLength = 0
        var nameOffset = -1
        var nameLength = 0

        val tableDirStart = 12
        for (i in 0 until numTables) {
            val entryPos = tableDirStart + i * 16
            if (entryPos + 16 > bytes.size) break
            val tag = String(bytes, entryPos, 4, StandardCharsets.US_ASCII)
            val offset = buf.getInt(entryPos + 8)
            val length = buf.getInt(entryPos + 12)
            if (offset <= 0 || length <= 0) continue
            when (tag) {
                "OS/2" -> {
                    os2Offset = offset
                    os2Length = length
                }
                "post" -> {
                    postOffset = offset
                    postLength = length
                }
                "name" -> {
                    nameOffset = offset
                    nameLength = length
                }
            }
        }

        // 1. Read post.isFixedPitch (uint32 at offset 12 in post table)
        var isFixedPitch = false
        if (postOffset >= 0 && postOffset + 16 <= bytes.size && postLength >= 16) {
            val fixedPitchVal = buf.getInt(postOffset + 12)
            isFixedPitch = (fixedPitchVal != 0)
        }

        // 2. Read OS/2 sFamilyClass (bytes 30..31) and panose (bytes 32..41)
        var sFamilyClass = 0
        val panose = ByteArray(10)
        if (os2Offset >= 0 && os2Offset + 42 <= bytes.size && os2Length >= 42) {
            sFamilyClass = buf.getShort(os2Offset + 30).toInt() and 0xFFFF
            for (p in 0 until 10) {
                panose[p] = bytes[os2Offset + 32 + p]
            }
        }

        // 3. Extract font family name from 'name' table if present within read window
        val parsedName = if (nameOffset >= 0 && nameOffset + 6 <= bytes.size) {
            extractFamilyNameFromNameTable(buf, bytes, nameOffset, nameLength)
        } else null
        val finalName = parsedName?.takeIf { it.isNotBlank() } ?: fallbackName

        // 4. Classify according to OS/2 sFamilyClass, Panose array, and post.isFixedPitch
        val category = classifyFontCategory(
            sFamilyClass = sFamilyClass,
            panose = panose,
            isFixedPitch = isFixedPitch,
            fallbackName = finalName
        )

        return OpenTypeFontMetadata(
            familyName = finalName,
            category = category,
            sFamilyClass = sFamilyClass,
            panose = panose,
            isFixedPitch = isFixedPitch,
            mappedStudioFamily = mapCategoryToStudioFamily(category)
        )
    }

    fun classifyFontCategory(
        sFamilyClass: Int,
        panose: ByteArray,
        isFixedPitch: Boolean,
        fallbackName: String = ""
    ): OpenTypeFontCategory {
        val familyClassId = (sFamilyClass ushr 8) and 0xFF
        val panoseFamilyType = if (panose.isNotEmpty()) panose[0].toInt() and 0xFF else 0
        val panoseSerifStyle = if (panose.size > 1) panose[1].toInt() and 0xFF else 0
        val panoseProportion = if (panose.size > 3) panose[3].toInt() and 0xFF else 0

        // 1. Monospace: post.isFixedPitch != 0 or Panose proportion byte == 9
        if (isFixedPitch || panoseProportion == 9) {
            return OpenTypeFontCategory.MONOSPACE
        }

        // 2. Script / Calligraphy: sFamilyClass high byte == 10 or Panose family byte == 3
        if (familyClassId == 10 || panoseFamilyType == 3) {
            return OpenTypeFontCategory.SCRIPT
        }

        // 3. Serif: Panose Serif Style byte in 2..10 or sFamilyClass high byte in {1, 2, 3, 4, 5, 7}
        if (panoseSerifStyle in 2..10 || familyClassId in setOf(1, 2, 3, 4, 5, 7)) {
            return OpenTypeFontCategory.SERIF
        }

        // 4. Sans-Serif: Panose Serif Style byte in 11..13 or sFamilyClass high byte == 8
        if (panoseSerifStyle in 11..13 || familyClassId == 8) {
            return OpenTypeFontCategory.SANS_SERIF
        }

        // 5. Display / Decorative: novelty classes (9, 12) or Panose decorative (4, 5)
        if (familyClassId == 9 || familyClassId == 12 || panoseFamilyType == 4 || panoseFamilyType == 5) {
            return OpenTypeFontCategory.DISPLAY
        }

        // Heuristic fallback when binary OS/2 fields are zeroed (0)
        return when {
            fallbackName.contains("Mono", ignoreCase = true) ||
                fallbackName.contains("Code", ignoreCase = true) -> OpenTypeFontCategory.MONOSPACE
            fallbackName.contains("Script", ignoreCase = true) ||
                fallbackName.contains("Pacifico", ignoreCase = true) ||
                fallbackName.contains("Caveat", ignoreCase = true) -> OpenTypeFontCategory.SCRIPT
            fallbackName.contains("Serif", ignoreCase = true) &&
                !fallbackName.contains("Sans", ignoreCase = true) -> OpenTypeFontCategory.SERIF
            fallbackName.contains("Playfair", ignoreCase = true) ||
                fallbackName.contains("Cinzel", ignoreCase = true) -> OpenTypeFontCategory.SERIF
            fallbackName.contains("Display", ignoreCase = true) ||
                fallbackName.contains("Oswald", ignoreCase = true) -> OpenTypeFontCategory.DISPLAY
            familyClassId != 0 || panoseFamilyType != 0 -> OpenTypeFontCategory.DISPLAY
            else -> OpenTypeFontCategory.SANS_SERIF
        }
    }

    fun mapCategoryToStudioFamily(category: OpenTypeFontCategory): StudioFontFamily {
        return when (category) {
            OpenTypeFontCategory.MONOSPACE -> StudioFontFamily.CODE_MONO
            OpenTypeFontCategory.SERIF -> StudioFontFamily.EDITORIAL_SERIF
            OpenTypeFontCategory.SCRIPT -> StudioFontFamily.HANDWRITING
            OpenTypeFontCategory.DISPLAY -> StudioFontFamily.CYBER_DISPLAY
            OpenTypeFontCategory.SANS_SERIF -> StudioFontFamily.CLEAN_SANS
        }
    }

    private fun extractFamilyNameFromNameTable(
        buf: ByteBuffer,
        bytes: ByteArray,
        nameOffset: Int,
        nameLength: Int
    ): String? {
        val count = buf.getShort(nameOffset + 2).toInt() and 0xFFFF
        val stringStorageOffset = nameOffset + (buf.getShort(nameOffset + 4).toInt() and 0xFFFF)
        val maxRecords = count.coerceAtMost(64)
        for (i in 0 until maxRecords) {
            val recOffset = nameOffset + 6 + i * 12
            if (recOffset + 12 > bytes.size || recOffset + 12 > nameOffset + nameLength) break
            val platformId = buf.getShort(recOffset).toInt() and 0xFFFF
            val nameId = buf.getShort(recOffset + 6).toInt() and 0xFFFF
            val length = buf.getShort(recOffset + 8).toInt() and 0xFFFF
            val strOffset = stringStorageOffset + (buf.getShort(recOffset + 10).toInt() and 0xFFFF)
            if (nameId == 1 && length in 1..120 && strOffset >= 0 && strOffset + length <= bytes.size) {
                val rawStr = if (platformId == 3 || platformId == 0) {
                    String(bytes, strOffset, length, StandardCharsets.UTF_16BE)
                } else {
                    String(bytes, strOffset, length, StandardCharsets.ISO_8859_1)
                }.replace("\u0000", "").trim()
                if (rawStr.isNotBlank()) return rawStr
            }
        }
        return null
    }

    private fun fallbackMetadata(fallbackName: String): OpenTypeFontMetadata {
        val cat = classifyFontCategory(0, ByteArray(10), false, fallbackName)
        return OpenTypeFontMetadata(
            familyName = fallbackName,
            category = cat,
            sFamilyClass = 0,
            panose = ByteArray(10),
            isFixedPitch = cat == OpenTypeFontCategory.MONOSPACE,
            mappedStudioFamily = mapCategoryToStudioFamily(cat)
        )
    }
}
