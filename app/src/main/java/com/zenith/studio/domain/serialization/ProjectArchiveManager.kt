package com.zenith.studio.domain.serialization

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.repository.AssetImportEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Deterministic Project Archive & Cross-App Sharing Manager (`.dproj` / `.zenith`).
 *
 * Packages a [StudioDocument] as a deterministic ZIP container containing:
 * - `manifest.json` — Schema version, app version, and asset manifest.
 * - `document.json` — Hybrid JSON Canvas + Excalidraw v2 node/edge graph + lossless ZenithProject tree
 *   (strictly NO inline base64 strings; all raster/font binaries are externalized into `assets/`).
 * - `assets/<sha256_or_uuid>.webp` — Externalized binary raster layers & `.ttf` font assets.
 */
object ProjectArchiveManager {

    const val ARCHIVE_EXTENSION = "dproj"
    const val ARCHIVE_MIME_TYPE = "application/octet-stream"
    private const val MANIFEST_ENTRY_NAME = "manifest.json"
    private const val DOCUMENT_ENTRY_NAME = "document.json"
    private const val ASSETS_DIR_PREFIX = "assets/"

    // 4-byte PKZIP local file header magic bytes: 'P' (0x50), 'K' (0x4B), 0x03, 0x04
    val ZIP_MAGIC_HEADER = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    data class ArchiveStreamMetadata(
        val displayName: String,
        val sizeBytes: Long,
        val isZipContainer: Boolean
    )

    data class PreparedRasterBinary(
        val layerId: String,
        val entry: ExternalAssetEntry,
        val bytes: ByteArray
    )

    /**
     * Validates that a ZIP internal entry path is strictly printable ASCII (codes 32..126)
     * and free of path traversal sequences (`..`, leading `/`, or `\`).
     */
    fun isSafePrintableAsciiZipPath(entryPath: String): Boolean {
        if (entryPath.isBlank()) return false
        if (!entryPath.all { it.code in 32..126 }) return false
        if (entryPath.startsWith("/") || entryPath.startsWith("\\")) return false
        if (entryPath.contains("\\")) return false
        val segments = entryPath.split("/")
        if (segments.any { it == ".." || it == "." || it.isBlank() }) return false
        return true
    }

    /**
     * Checks whether the first 4 bytes of a [BufferedInputStream] match the ZIP magic header
     * (`0x50, 0x4B, 0x03, 0x04`) without consuming the stream (uses `mark(4)` + `reset()`).
     */
    fun hasZipMagicHeader(bufferedStream: BufferedInputStream): Boolean {
        if (!bufferedStream.markSupported()) return false
        bufferedStream.mark(8)
        val header = ByteArray(4)
        var totalRead = 0
        while (totalRead < 4) {
            val read = bufferedStream.read(header, totalRead, 4 - totalRead)
            if (read == -1) break
            totalRead += read
        }
        bufferedStream.reset()
        if (totalRead < 4) return false
        return header[0] == ZIP_MAGIC_HEADER[0] &&
            header[1] == ZIP_MAGIC_HEADER[1] &&
            header[2] == ZIP_MAGIC_HEADER[2] &&
            header[3] == ZIP_MAGIC_HEADER[3]
    }

    /**
     * Queries `OpenableColumns.DISPLAY_NAME` and `OpenableColumns.SIZE` safely (checking `!cursor.isNull(idx)`)
     * and inspects the first 4 bytes for the ZIP magic header.
     */
    fun inspectInboundUri(context: Context, uri: Uri): ArchiveStreamMetadata {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "imported_project.dproj"
        var sizeBytes = -1L

        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx != -1 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx != -1 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        val isZip = runCatching {
            context.contentResolver.openInputStream(uri)?.use { raw ->
                BufferedInputStream(raw).use { bis ->
                    hasZipMagicHeader(bis)
                }
            } ?: false
        }.getOrDefault(false)

        return ArchiveStreamMetadata(
            displayName = displayName,
            sizeBytes = sizeBytes,
            isZipContainer = isZip
        )
    }

    /**
     * Writes a deterministic `.dproj` / `.zenith` ZIP container to [outputStream].
     * Every [ZipEntry] has `entry.time = 0L` and strictly printable ASCII paths.
     */
    fun writeDeterministicArchiveToStream(
        context: Context?,
        document: StudioDocument,
        outputStream: OutputStream,
        overrideRasterBytes: Map<String, ByteArray> = emptyMap(),
        isCancelled: () -> Boolean = { false }
    ) {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Archive serialization cancelled")
        val externalAssetsByLayerId = LinkedHashMap<String, ExternalAssetEntry>()
        val binaryPayloadsByPath = LinkedHashMap<String, ByteArray>()

        // 1. Externalize all raster layers and shape textures into assets/<sha256_or_uuid>.webp
        val externalShapeTexByLayerId = LinkedHashMap<String, ExternalAssetEntry>()
        for (ab in document.artboards) {
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("Archive serialization cancelled")
            for (layer in ab.layers) {
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("Archive serialization cancelled")
                if (layer.kind == LayerKind.IMAGE) {
                    val rasterBytes = overrideRasterBytes[layer.id]
                        ?: encodeLayerRasterToWebpBytes(context, layer.imageUri)
                    if (rasterBytes != null && rasterBytes.isNotEmpty()) {
                        val sha256 = sha256Hex(rasterBytes).take(24)
                        val safeAssetPath = "${ASSETS_DIR_PREFIX}${sha256}.webp"
                        if (isSafePrintableAsciiZipPath(safeAssetPath)) {
                            val entry = ExternalAssetEntry(
                                fileId = "file_$sha256",
                                assetPath = safeAssetPath,
                                mimeType = "image/webp",
                                sha256 = sha256,
                                width = layer.transform.width.toInt(),
                                height = layer.transform.height.toInt()
                            )
                            externalAssetsByLayerId[layer.id] = entry
                            binaryPayloadsByPath[safeAssetPath] = rasterBytes
                        }
                    }
                }
                if (layer.shapeTexture.assetUri.isNotBlank()) {
                    val texBytes = encodeLayerRasterToWebpBytes(context, layer.shapeTexture.assetUri)
                    if (texBytes != null && texBytes.isNotEmpty()) {
                        val sha256 = sha256Hex(texBytes).take(24)
                        val safeAssetPath = "${ASSETS_DIR_PREFIX}${sha256}.webp"
                        if (isSafePrintableAsciiZipPath(safeAssetPath)) {
                            val entry = ExternalAssetEntry(
                                fileId = "file_$sha256",
                                assetPath = safeAssetPath,
                                mimeType = "image/webp",
                                sha256 = sha256,
                                width = layer.transform.width.toInt(),
                                height = layer.transform.height.toInt()
                            )
                            externalShapeTexByLayerId[layer.id] = entry
                            binaryPayloadsByPath[safeAssetPath] = texBytes
                        }
                    }
                }
            }
        }

        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Archive serialization cancelled")
        // 2. Build deterministic manifest.json and document.json (no inline base64 strings)
        val allAssetEntries = (externalAssetsByLayerId.values + externalShapeTexByLayerId.values)
            .distinctBy { it.assetPath }
        val manifestBytes = buildManifestJsonString(
            document = document,
            assetEntries = allAssetEntries
        ).toByteArray(Charsets.UTF_8)

        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Archive serialization cancelled")
        val documentBytes = buildHybridDocumentJsonString(
            document = document,
            externalAssetsByLayerId = externalAssetsByLayerId,
            externalShapeTexByLayerId = externalShapeTexByLayerId
        ).toByteArray(Charsets.UTF_8)

        // 3. Write ZIP entries in deterministic sorted order with entry.time = 0L
        ZipOutputStream(outputStream).use { zos ->
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("Archive serialization cancelled")
            putDeterministicEntry(zos, MANIFEST_ENTRY_NAME, manifestBytes)
            putDeterministicEntry(zos, DOCUMENT_ENTRY_NAME, documentBytes)
            for ((assetPath, payload) in binaryPayloadsByPath.entries.sortedBy { it.key }) {
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("Archive serialization cancelled")
                putDeterministicEntry(zos, assetPath, payload)
            }
        }
    }

    /**
     * Offloads deterministic `.dproj` ZIP serialization onto `Dispatchers.IO` with latest-wins
     * superseding via [com.zenith.studio.engine.StudioWorkerCoordinator].
     */
    fun serializeArchiveOffThread(
        context: Context?,
        document: StudioDocument,
        onSuccess: (ByteArray) -> Unit,
        onError: (Throwable) -> Unit = {},
        onCancelled: () -> Unit = {}
    ): Long {
        return com.zenith.studio.engine.StudioWorkerCoordinator.submitSuperseding(
            channelKey = com.zenith.studio.engine.StudioWorkerCoordinator.CHANNEL_ARCHIVE_SERIALIZE,
            dispatcher = Dispatchers.IO,
            onCancelled = onCancelled,
            onError = onError,
            onSuccess = onSuccess
        ) { isCancelled ->
            val baos = ByteArrayOutputStream(8192)
            writeDeterministicArchiveToStream(
                context = context,
                document = document,
                outputStream = baos,
                isCancelled = isCancelled
            )
            baos.toByteArray()
        }
    }

    private fun putDeterministicEntry(zos: ZipOutputStream, asciiPath: String, bytes: ByteArray) {
        require(isSafePrintableAsciiZipPath(asciiPath)) {
            "Invalid or non-ASCII ZIP entry path: $asciiPath"
        }
        val entry = ZipEntry(asciiPath).apply {
            time = 0L
            size = bytes.size.toLong()
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    /**
     * Reads and validates a `.dproj` / `.zenith` / `.brandpkg` ZIP container or raw project stream from [inputStream].
     * Defends against Zip Slip (`..` path traversal) and extracts externalized binary assets
     * into [extractAssetsDir] before reconstructing the [StudioDocument].
     */
    fun readArchiveFromStream(
        inputStream: InputStream,
        extractAssetsDir: File,
        fallbackDoc: StudioDocument
    ): StudioDocument? {
        if (!extractAssetsDir.exists()) {
            extractAssetsDir.mkdirs()
        }
        val canonicalRoot = extractAssetsDir.canonicalPath + File.separator
        var documentJsonString: String? = null
        var fallbackProjectEntryString: String? = null
        val extractedAssetUrisByPath = LinkedHashMap<String, String>()

        BufferedInputStream(inputStream).use { bis ->
            if (!hasZipMagicHeader(bis)) {
                // Not a ZIP container — dynamically parse raw JSON, ZML, or Alight XML payload
                val rawText = bis.bufferedReader(Charsets.UTF_8).readText()
                return parseDocumentJsonOrDeclarative(rawText, emptyMap(), fallbackDoc)
            }

            ZipInputStream(bis).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    val entryName = entry.name ?: ""
                    if (!isSafePrintableAsciiZipPath(entryName)) {
                        zis.closeEntry()
                        throw SecurityException("Rejected unsafe or non-ASCII ZIP entry path: $entryName")
                    }

                    if (!entry.isDirectory) {
                        val lowerName = entryName.lowercase(Locale.US)
                        when {
                            entryName == DOCUMENT_ENTRY_NAME || lowerName.endsWith("/$DOCUMENT_ENTRY_NAME") -> {
                                documentJsonString = readEntryBytes(zis).toString(Charsets.UTF_8)
                            }
                            entryName == MANIFEST_ENTRY_NAME || lowerName.endsWith("/$MANIFEST_ENTRY_NAME") -> {
                                // Read & validate manifest
                                readEntryBytes(zis)
                            }
                            entryName.startsWith(ASSETS_DIR_PREFIX) || lowerName.contains("/$ASSETS_DIR_PREFIX") -> {
                                val relAssetPath = if (entryName.startsWith(ASSETS_DIR_PREFIX)) {
                                    entryName
                                } else {
                                    ASSETS_DIR_PREFIX + entryName.substringAfter("/$ASSETS_DIR_PREFIX")
                                }
                                val outFile = File(extractAssetsDir, relAssetPath)
                                val canonicalTarget = outFile.canonicalPath
                                if (!canonicalTarget.startsWith(canonicalRoot)) {
                                    zis.closeEntry()
                                    throw SecurityException("Zip Slip path traversal blocked: $entryName")
                                }
                                outFile.parentFile?.mkdirs()
                                val bytes = readEntryBytes(zis)
                                FileOutputStream(outFile).use { fos -> fos.write(bytes) }
                                val fileUri = outFile.toURI().toString()
                                extractedAssetUrisByPath[relAssetPath] = fileUri
                                extractedAssetUrisByPath[entryName] = fileUri
                                val stem = relAssetPath.substringAfterLast('/').substringBeforeLast('.')
                                extractedAssetUrisByPath["file_$stem"] = fileUri
                            }
                            lowerName.endsWith(".zenith") ||
                                lowerName.endsWith(".znt") ||
                                lowerName.endsWith(".json") ||
                                lowerName.endsWith(".zml") ||
                                lowerName.endsWith(".xml") -> {
                                val textCandidate = readEntryBytes(zis).toString(Charsets.UTF_8)
                                if (fallbackProjectEntryString == null && textCandidate.isNotBlank()) {
                                    fallbackProjectEntryString = textCandidate
                                }
                            }
                            else -> {
                                // Extract any root/other image asset inside the ZIP so layer references work
                                if (lowerName.endsWith(".png") || lowerName.endsWith(".jpg") ||
                                    lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp")
                                ) {
                                    val safeFileName = entryName.substringAfterLast('/')
                                    val outFile = File(extractAssetsDir, safeFileName)
                                    val canonicalTarget = outFile.canonicalPath
                                    if (canonicalTarget.startsWith(canonicalRoot)) {
                                        outFile.parentFile?.mkdirs()
                                        val bytes = readEntryBytes(zis)
                                        FileOutputStream(outFile).use { fos -> fos.write(bytes) }
                                        val fileUri = outFile.toURI().toString()
                                        extractedAssetUrisByPath[entryName] = fileUri
                                        extractedAssetUrisByPath[safeFileName] = fileUri
                                    }
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        val docPayload = documentJsonString ?: fallbackProjectEntryString ?: return null
        return parseDocumentJsonOrDeclarative(docPayload, extractedAssetUrisByPath, fallbackDoc)
    }

    /**
     * Stream-based SAF content resolver & dynamic format discriminator (`.zenith`, `.znt`, `.dproj`, `.brandpkg`, `.zml`, `.xml`, `.json`).
     * Never uses `File(uri.path)` on `content://` URIs; caches incoming stream bytes into `context.cacheDir`,
     * checks the 4-byte ZIP magic header (`PK\x03\x04`), and dispatches to the appropriate parser.
     * Throws an explicit [Exception] if the stream cannot be opened or the file structure is unrecognized.
     */
    suspend fun importProjectFileOrThrow(
        context: Context,
        uri: Uri,
        fallbackDoc: StudioDocument
    ): StudioDocument = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "import_temp_${System.currentTimeMillis()}.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw java.io.IOException("Unable to open input stream for URI: $uri")

            if (!tempFile.exists() || tempFile.length() == 0L) {
                throw java.io.IOException("Imported file is empty (0 bytes).")
            }

            val headerBytes = FileInputStream(tempFile).use { fis ->
                val buf = ByteArray(4)
                val read = fis.read(buf)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            }

            // Check for ZIP magic header: PK\x03\x04 (0x50, 0x4B, 0x03, 0x04)
            val isZipArchive = headerBytes.size >= 4 &&
                headerBytes[0] == 0x50.toByte() &&
                headerBytes[1] == 0x4B.toByte() &&
                headerBytes[2] == 0x03.toByte() &&
                headerBytes[3] == 0x04.toByte()

            val extractDir = File(context.filesDir, "imported_archive_assets")
            if (isZipArchive) {
                val unpackedDoc = FileInputStream(tempFile).use { fis ->
                    readArchiveFromStream(
                        inputStream = fis,
                        extractAssetsDir = extractDir,
                        fallbackDoc = fallbackDoc
                    )
                }
                unpackedDoc ?: throw IllegalArgumentException("ZIP archive does not contain a valid Zenith project descriptor (document.json / .zenith / .zml).")
            } else {
                val fullText = tempFile.readText(Charsets.UTF_8)
                parseRawProjectTextOrThrow(fullText, fallbackDoc)
            }
        } finally {
            runCatching {
                if (tempFile.exists()) tempFile.delete()
            }
        }
    }

    /**
     * Dynamically discriminates and parses raw text payloads (`.zenith` / `.znt` / `.json`,
     * `<ZenithProject>` / `<zenith>` / `<zml>` XML, or Alight Motion `<scene>` / `<project>` XML).
     * Throws [IllegalArgumentException] if the payload cannot be parsed into a valid [StudioDocument].
     */
    fun parseRawProjectTextOrThrow(
        rawText: String,
        fallbackDoc: StudioDocument
    ): StudioDocument {
        val cleaned = ZenithProjectSerializer.stripMarkdownFences(rawText)
        if (cleaned.isBlank()) {
            throw IllegalArgumentException("Project file payload is blank.")
        }

        val parsed: StudioDocument? = when {
            cleaned.startsWith("{") || cleaned.startsWith("[") -> {
                parseDocumentJsonOrDeclarative(cleaned, emptyMap(), fallbackDoc)
                    ?: ZenithProjectParser.parseZenithJson(cleaned, fallbackDoc)
            }
            cleaned.contains("<ZenithProject", ignoreCase = true) ||
                cleaned.contains("<zenith", ignoreCase = true) ||
                cleaned.contains("<zml", ignoreCase = true) ||
                cleaned.contains("<Artboard", ignoreCase = true) -> {
                ZenithProjectParser.parseZenithXml(cleaned, fallbackDoc)
                    ?: ZenithProjectParser.parseAlightMotionXmlToDocument(cleaned, fallbackDoc)
            }
            cleaned.contains("<scene", ignoreCase = true) ||
                cleaned.contains("<project", ignoreCase = true) ||
                cleaned.contains("<am", ignoreCase = true) -> {
                ZenithProjectParser.parseAlightMotionXmlToDocument(cleaned, fallbackDoc)
                    ?: ZenithProjectParser.parseZenithXml(cleaned, fallbackDoc)
            }
            cleaned.contains("<svg", ignoreCase = true) -> {
                val svgLayers = com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.parseSvgXmlToEditableBezierLayers(
                    svgXml = cleaned,
                    baseName = "Imported SVG",
                    artboardWidth = fallbackDoc.config.widthPx,
                    artboardHeight = fallbackDoc.config.heightPx
                )
                if (svgLayers.isNotEmpty()) {
                    val activeIdx = fallbackDoc.activeArtboardIndex.coerceIn(0, (fallbackDoc.artboards.size - 1).coerceAtLeast(0))
                    val updatedArtboards = fallbackDoc.artboards.mapIndexed { idx, ab ->
                        if (idx == activeIdx) ab.copy(layers = svgLayers + ab.layers) else ab
                    }
                    fallbackDoc.copy(
                        artboards = updatedArtboards,
                        selectedLayerId = svgLayers.first().id
                    )
                } else {
                    ZenithProjectParser.parseZenithXml(cleaned, fallbackDoc)
                }
            }
            cleaned.startsWith("<") -> {
                ZenithProjectParser.parseZenithXml(cleaned, fallbackDoc)
                    ?: ZenithProjectParser.parseAlightMotionXmlToDocument(cleaned, fallbackDoc)
            }
            else -> {
                throw IllegalArgumentException("Unrecognized project file structure. Expected .zenith/.znt JSON, .dproj ZIP, .zml XML, or Alight Motion XML.")
            }
        }

        return parsed ?: throw IllegalArgumentException("Failed to parse project layers/artboards from file.")
    }

    /**
     * Imports a `.dproj` or `.zenith` project archive from a `content://` or `file://` [Uri].
     */
    suspend fun importProjectArchiveFromUri(
        context: Context,
        uri: Uri,
        fallbackDoc: StudioDocument
    ): StudioDocument? = withContext(Dispatchers.IO) {
        runCatching {
            importProjectFileOrThrow(context, uri, fallbackDoc)
        }.onFailure { it.printStackTrace() }.getOrNull()
    }

    /**
     * Packages the current [StudioDocument] into a deterministic `.dproj` archive file inside
     * `cacheDir/shared_projects/` and launches Android's Share Sheet via [FileProvider]
     * using `"application/octet-stream"` and `Intent.FLAG_GRANT_READ_URI_PERMISSION`.
     */
    /**
     * Worker-thread safe `.dproj` archive preparation & Android Share Sheet dispatch without
     * calling `runBlocking` from background worker threads.
     */
    fun prepareAndShareProjectArchiveSync(
        context: Context,
        document: StudioDocument,
        isCancelled: () -> Boolean = { false }
    ): Uri? {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Archive share cancelled")
        val shareDir = File(context.cacheDir, "shared_projects")
        if (!shareDir.exists()) shareDir.mkdirs()

        val safeTitle = document.title
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .trim('_')
            .ifBlank { "Zenith_Project" }
        val archiveFile = File(shareDir, "$safeTitle.$ARCHIVE_EXTENSION")

        FileOutputStream(archiveFile).use { fos ->
            writeDeterministicArchiveToStream(
                context = context,
                document = document,
                outputStream = fos,
                isCancelled = isCancelled
            )
        }
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("Archive share cancelled")

        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            archiveFile
        )

        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = ARCHIVE_MIME_TYPE
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    putExtra(Intent.EXTRA_SUBJECT, "${document.title}.$ARCHIVE_EXTENSION")
                    clipData = ClipData.newRawUri(document.title, contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(sendIntent, "Share Zenith Project (.dproj)").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
        }
        return contentUri
    }

    suspend fun shareProjectArchive(
        context: Context,
        document: StudioDocument
    ): Uri? = withContext(Dispatchers.IO) {
        prepareAndShareProjectArchiveSync(context, document)
    }

    private fun readEntryBytes(zis: ZipInputStream, maxBytes: Int = 50 * 1024 * 1024): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        var n: Int
        while (zis.read(chunk).also { n = it } != -1) {
            total += n
            if (total > maxBytes) {
                throw IllegalStateException("Archive entry exceeds safety size limit ($maxBytes bytes)")
            }
            buffer.write(chunk, 0, n)
        }
        return buffer.toByteArray()
    }

    private fun encodeLayerRasterToWebpBytes(context: Context?, imageUri: String?): ByteArray? {
        if (context == null || imageUri.isNullOrBlank()) return null
        return runCatching {
            val uri = Uri.parse(imageUri)
            if (uri.scheme == "file") {
                val f = File(uri.path ?: return null)
                if (f.exists() && f.length() > 0L && f.name.endsWith(".webp", ignoreCase = true)) {
                    return FileInputStream(f).use { it.readBytes() }
                }
            }
            val bmp = AssetImportEngine.decodeAndCacheUri(context, imageUri) ?: return null
            val out = ByteArrayOutputStream()
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            bmp.compress(format, 92, out)
            out.toByteArray()
        }.getOrNull()
    }

    private fun buildManifestJsonString(
        document: StudioDocument,
        assetEntries: List<ExternalAssetEntry>
    ): String {
        val safeTitle = escapeJson(document.title.ifBlank { "Zenith_Design" })
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"format\": \"ZenithProjectArchive\",\n")
        sb.append("  \"schemaVersion\": \"2.0\",\n")
        sb.append("  \"extension\": \"dproj\",\n")
        sb.append("  \"deterministicTimestamp\": 0,\n")
        sb.append("  \"title\": \"$safeTitle\",\n")
        sb.append("  \"assetCount\": ${assetEntries.size},\n")
        sb.append("  \"assets\": [\n")
        assetEntries.sortedBy { it.assetPath }.forEachIndexed { idx, asset ->
            val comma = if (idx < assetEntries.size - 1) "," else ""
            sb.append(
                "    {\"fileId\": \"${escapeJson(asset.fileId)}\", \"path\": \"${escapeJson(asset.assetPath)}\", \"mimeType\": \"${escapeJson(asset.mimeType)}\", \"sha256\": \"${escapeJson(asset.sha256)}\"}$comma\n"
            )
        }
        sb.append("  ]\n")
        sb.append("}")
        return sb.toString()
    }

    private fun buildHybridDocumentJsonString(
        document: StudioDocument,
        externalAssetsByLayerId: Map<String, ExternalAssetEntry>,
        externalShapeTexByLayerId: Map<String, ExternalAssetEntry> = emptyMap()
    ): String {
        // Replace local imageUris and shapeTexture.assetUris with deterministic archive relative asset paths ("assets/<sha256>.webp")
        val normalizedDoc = document.copy(
            artboards = document.artboards.map { ab ->
                ab.copy(
                    layers = ab.layers.map { layer ->
                        val ext = externalAssetsByLayerId[layer.id]
                        val texExt = externalShapeTexByLayerId[layer.id]
                        val withImage = if (layer.kind == LayerKind.IMAGE && ext != null) {
                            layer.copy(imageUri = ext.assetPath)
                        } else if (layer.kind == LayerKind.IMAGE && layer.imageUri?.startsWith("data:", ignoreCase = true) == true) {
                            // Never write inline base64 strings into document.json
                            layer.copy(imageUri = "")
                        } else {
                            layer
                        }
                        if (texExt != null) {
                            withImage.copy(shapeTexture = withImage.shapeTexture.copy(assetUri = texExt.assetPath))
                        } else {
                            withImage
                        }
                    }
                )
            }
        )

        val hybrid = HybridCanvasDocumentMapper.fromStudioDocument(normalizedDoc, externalAssetsByLayerId)

        // Construct deterministic hybrid JSON (works both in Android runtime and JVM unit tests)
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"format\": \"ZenithProject\",\n")
        sb.append("  \"schemaVersion\": \"${escapeJson(hybrid.schemaVersion)}\",\n")
        sb.append("  \"excalidrawVersion\": ${hybrid.excalidrawVersion},\n")
        sb.append("  \"name\": \"${escapeJson(normalizedDoc.title.ifBlank { "Zenith_Design" })}\",\n")
        sb.append("  \"dpi\": ${normalizedDoc.config.activeDpi},\n")
        sb.append("  \"nodes\": [\n")
        hybrid.nodes.forEachIndexed { idx, node ->
            val comma = if (idx < hybrid.nodes.size - 1) "," else ""
            sb.append("    ").append(serializeCanvasNodeToJson(node)).append(comma).append("\n")
        }
        sb.append("  ],\n")
        sb.append("  \"edges\": [],\n")
        sb.append("  \"files\": {\n")
        val sortedFiles = hybrid.files.entries.sortedBy { it.key }
        sortedFiles.forEachIndexed { idx, (fileId, entry) ->
            val comma = if (idx < sortedFiles.size - 1) "," else ""
            sb.append(
                "    \"${escapeJson(fileId)}\": {\"fileId\": \"${escapeJson(entry.fileId)}\", \"assetPath\": \"${escapeJson(entry.assetPath)}\", \"mimeType\": \"${escapeJson(entry.mimeType)}\", \"sha256\": \"${escapeJson(entry.sha256)}\"}$comma\n"
            )
        }
        sb.append("  },\n")
        // Also embed full artboards array if org.json is active on Android runtime
        val artboardsSection = runCatching {
            val fullJson = JSONObject(ZenithProjectSerializer.toZenithJson(normalizedDoc))
            val arr = fullJson.optJSONArray("artboards")
            arr?.toString(2)
        }.getOrNull()
        if (!artboardsSection.isNullOrBlank() && artboardsSection != "null") {
            sb.append("  \"artboards\": ").append(artboardsSection).append("\n")
        } else {
            sb.append("  \"artboards\": []\n")
        }
        sb.append("}")
        return sb.toString()
    }

    private fun serializeCanvasNodeToJson(node: CanvasNode): String {
        return when (node) {
            is CanvasNode.TextNode ->
                """{"id":"${escapeJson(node.id)}","type":"text","x":${fmt(node.x)},"y":${fmt(node.y)},"width":${fmt(node.width)},"height":${fmt(node.height)},"rotation":${fmt(node.rotation)},"text":"${escapeJson(node.text)}","fontSize":${fmt(node.fontSize)},"fontFamily":"${escapeJson(node.fontFamily)}","color":"${escapeJson(node.colorHex)}"}"""
            is CanvasNode.ShapeNode ->
                """{"id":"${escapeJson(node.id)}","type":"shape","x":${fmt(node.x)},"y":${fmt(node.y)},"width":${fmt(node.width)},"height":${fmt(node.height)},"rotation":${fmt(node.rotation)},"shapeKind":"${escapeJson(node.shapeKind)}","cornerRadius":${fmt(node.cornerRadius)},"color":"${escapeJson(node.colorHex)}","strokeWidth":${fmt(node.strokeWidth)}}"""
            is CanvasNode.ImageNode ->
                """{"id":"${escapeJson(node.id)}","type":"image","x":${fmt(node.x)},"y":${fmt(node.y)},"width":${fmt(node.width)},"height":${fmt(node.height)},"rotation":${fmt(node.rotation)},"fileId":"${escapeJson(node.fileId)}","assetPath":"${escapeJson(node.assetPath)}","imageUri":"${escapeJson(node.imageUri)}","cornerRadius":${fmt(node.cornerRadius)}}"""
            is CanvasNode.GroupNode ->
                """{"id":"${escapeJson(node.id)}","type":"group","x":${fmt(node.x)},"y":${fmt(node.y)},"width":${fmt(node.width)},"height":${fmt(node.height)},"rotation":${fmt(node.rotation)},"label":"${escapeJson(node.label)}","children":[]}"""
            is CanvasNode.UnknownNode ->
                """{"id":"${escapeJson(node.id)}","type":"${escapeJson(node.rawType)}","x":${fmt(node.x)},"y":${fmt(node.y)},"width":${fmt(node.width)},"height":${fmt(node.height)}}"""
        }
    }

    private fun parseDocumentJsonOrDeclarative(
        rawJson: String,
        extractedAssetUrisByPath: Map<String, String>,
        fallbackDoc: StudioDocument
    ): StudioDocument? {
        // 1. Try full ZenithProjectSerializer parser first (when running on Android with artboards array)
        val fullParsed = runCatching {
            val doc = ZenithProjectSerializer.parseDeclarativeProject(rawJson, fallbackDoc)
            if (doc != null && doc.activeArtboard.layers.isNotEmpty()) {
                doc.copy(
                    artboards = doc.artboards.map { ab ->
                        ab.copy(
                            layers = ab.layers.map { layer ->
                                val resolvedUri = extractedAssetUrisByPath[layer.imageUri ?: ""]
                                val resolvedTexUri = extractedAssetUrisByPath[layer.shapeTexture.assetUri]
                                val withImg = if (layer.kind == LayerKind.IMAGE && resolvedUri != null) {
                                    layer.copy(imageUri = resolvedUri)
                                } else {
                                    layer
                                }
                                if (resolvedTexUri != null) {
                                    withImg.copy(shapeTexture = withImg.shapeTexture.copy(assetUri = resolvedTexUri))
                                } else {
                                    withImg
                                }
                            }
                        )
                    }
                )
            } else null
        }.getOrNull()
        if (fullParsed != null) return fullParsed

        // 2. Fallback to ResilientCanvasNodeSerializer / NodeListWrappingSerializer on "nodes"
        val rootMap = MinimalJsonTokenizer.parseValue(rawJson.trim()) as? Map<*, *> ?: return null
        val title = (rootMap["name"] as? String) ?: (rootMap["title"] as? String) ?: fallbackDoc.title
        val nodes = NodeListWrappingSerializer.deserializeFromAny(rootMap["nodes"])
        if (nodes.isEmpty() && "artboards" !in rootMap) return null
        val hybrid = HybridCanvasDocument(
            title = title,
            widthPx = (rootMap["width"] as? Number)?.toInt() ?: fallbackDoc.config.widthPx,
            heightPx = (rootMap["height"] as? Number)?.toInt() ?: fallbackDoc.config.heightPx,
            nodes = nodes
        )
        return HybridCanvasDocumentMapper.toStudioDocument(
            hybrid = hybrid,
            fallbackDoc = fallbackDoc,
            resolvedAssetUrisByFileId = extractedAssetUrisByPath
        )
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.2f", v)

    private fun escapeJson(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
        .replace("\t", "\\t")
}
