package com.zenith.studio.presentation.workspace

import android.app.Application
import android.net.Uri
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.FontAssetItem
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.ViewportTransform
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.data.repository.AssetIngestionRepository
import com.zenith.studio.data.repository.ProjectRepository
import com.zenith.studio.data.repository.SvgAnd3DIconCatalogs
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.domain.serialization.ZenithProjectSerializer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Lightweight Command Pattern Delta for Undo/Redo History Compression:
 * Never stores canvas bitmap snapshots in the Undo/Redo stack. Instead, stores compact
 * serialized JSON state diffs (`serializedArtboardsDeltaJson`) capped to 20 steps on
 * low-end devices (30 steps standard).
 */
internal data class UndoCommandDelta(
    val projectId: Long,
    val title: String,
    val config: CanvasConfig,
    val serializedArtboardsDeltaJson: String,
    val activeArtboardIndex: Int,
    val selectedLayerId: String?,
    val referenceImageUris: List<String> = emptyList(),
    val notes: List<com.zenith.studio.data.models.StudioNoteItem> = emptyList()
) {
    fun toDocument(): StudioDocument {
        val decodedArtboards = DocumentJsonCodec.decodeArtboards(
            rawJson = serializedArtboardsDeltaJson,
            fallbackW = config.widthPx,
            fallbackH = config.heightPx
        )
        return StudioDocument(
            projectId = projectId,
            title = title,
            config = config,
            artboards = decodedArtboards,
            activeArtboardIndex = activeArtboardIndex.coerceIn(0, (decodedArtboards.size - 1).coerceAtLeast(0)),
            selectedLayerId = selectedLayerId,
            referenceImageUris = referenceImageUris,
            notes = notes
        )
    }

    companion object {
        fun fromDocument(doc: StudioDocument): UndoCommandDelta {
            val leanArtboards = doc.artboards.map { ab ->
                ab.copy(
                    layers = ab.layers.map { l ->
                        if (l.backupDataUrl.isNotEmpty() || l.shapeTexture.backupDataUrl.isNotEmpty()) {
                            l.copy(
                                backupDataUrl = "",
                                shapeTexture = l.shapeTexture.copy(backupDataUrl = "")
                            )
                        } else l
                    }
                )
            }
            return UndoCommandDelta(
                projectId = doc.projectId,
                title = doc.title,
                config = doc.config,
                serializedArtboardsDeltaJson = DocumentJsonCodec.encodeArtboards(leanArtboards),
                activeArtboardIndex = doc.activeArtboardIndex,
                selectedLayerId = doc.selectedLayerId,
                referenceImageUris = doc.referenceImageUris,
                notes = doc.notes
            )
        }
    }
}

object WorkspaceAsyncImportDelegate {

    fun scanSelectedFontFolders(
        scope: CoroutineScope,
        app: Application,
        s: WorkspaceUiState,
        stateFlow: MutableStateFlow<WorkspaceUiState>
    ) {
        scope.launch(Dispatchers.IO) {
            stateFlow.update { it.copy(statusBannerMessage = "Scanning selected folders for .ttf, .otf & .zip fonts...") }
            val foundItems = mutableListOf<FontAssetItem>()
            val pathsToCheck = s.selectedScanPaths.toMutableList()
            if (pathsToCheck.isEmpty()) {
                pathsToCheck.add("/storage/emulated/0/Download")
                pathsToCheck.add("/storage/emulated/0/Fonts")
                pathsToCheck.add("/storage/emulated/0/Documents")
            }

            suspend fun collectFontsRecursive(dir: File, depth: Int) {
                if (depth > 3 || !dir.exists() || !dir.isDirectory) return
                val children = runCatching { dir.listFiles() }.getOrNull() ?: return
                for (child in children) {
                    if (child.isDirectory && !child.name.startsWith(".")) {
                        collectFontsRecursive(child, depth + 1)
                    } else if (child.isFile) {
                        val lower = child.name.lowercase()
                        when {
                            lower.endsWith(".ttf") || lower.endsWith(".otf") -> {
                                runCatching {
                                    com.zenithstudio.text.FontLibraryRepository.inspectAndBuildFontAsset(child, idPrefix = "scan")
                                }.getOrNull()?.let { foundItems.add(it) }
                            }
                            lower.endsWith(".zip") && child.length() in 100L..(35L * 1024L * 1024L) -> {
                                runCatching {
                                    child.inputStream().use { stream ->
                                        val extracted = com.zenithstudio.text.FontLibraryRepository.extractFontsFromZipStream(
                                            context = app,
                                            zipInputStream = stream,
                                            sourceHint = child.nameWithoutExtension
                                        )
                                        foundItems.addAll(extracted)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            for (path in pathsToCheck) {
                collectFontsRecursive(File(path), 0)
            }

            // Also scan app's internal custom_fonts directory so previously extracted/imported fonts are always indexed
            val internalDir = com.zenithstudio.text.FontLibraryRepository.getCustomFontsDir(app)
            internalDir.listFiles { f: File -> f.isFile && (f.name.endsWith(".ttf", true) || f.name.endsWith(".otf", true)) }
                ?.forEach { file: File ->
                    runCatching {
                        com.zenithstudio.text.FontLibraryRepository.inspectAndBuildFontAsset(file, idPrefix = "local")
                    }.getOrNull()?.let { foundItems.add(it) }
                }

            val dedupedNew = foundItems.distinctBy { it.customFilePath ?: it.id }
            if (dedupedNew.isNotEmpty()) {
                runCatching {
                    com.zenith.studio.data.repository.StudioDatabase.getInstance(app).studioDao().upsertCustomFonts(dedupedNew)
                }
            }
            stateFlow.update { cur ->
                val merged = (dedupedNew + cur.importedFonts).distinctBy { it.customFilePath ?: it.id }
                cur.copy(
                    importedFonts = merged,
                    scannedSystemFontCount = merged.size,
                    statusBannerMessage = if (dedupedNew.isNotEmpty()) {
                        "Indexed ${dedupedNew.size} custom font(s) (${merged.size} total in library)"
                    } else {
                        "No new fonts found in direct paths — tap 'System Browser' or 'Pick Font Files' to grant folder access"
                    }
                )
            }
        }
    }

    fun scanFontTreeUri(
        scope: CoroutineScope,
        app: Application,
        treeUriString: String,
        stateFlow: MutableStateFlow<WorkspaceUiState>
    ) {
        scope.launch(Dispatchers.IO) {
            stateFlow.update { it.copy(statusBannerMessage = "Scanning selected folder for .ttf, .otf, and .zip fonts...") }
            val imported = mutableListOf<FontAssetItem>()
            runCatching {
                val treeUri = Uri.parse(treeUriString)
                val rootDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)

                suspend fun walkDocumentTree(docId: String, depth: Int) {
                    if (depth > 3 || imported.size >= 250) return
                    val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                    val projection = arrayOf(
                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE
                    )
                    app.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idCol = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameCol = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeCol = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE)
                        while (cursor.moveToNext()) {
                            val childId = if (idCol >= 0) cursor.getString(idCol) else continue
                            val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                            val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                            if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                                walkDocumentTree(childId, depth + 1)
                            } else {
                                val lower = name.lowercase()
                                if (lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".zip")) {
                                    val docUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                                    val items = com.zenithstudio.text.FontLibraryRepository.importMultipleFontsOrZipFromUri(
                                        context = app,
                                        uriString = docUri.toString(),
                                        displayNameHint = name
                                    )
                                    imported.addAll(items)
                                }
                            }
                        }
                    }
                }

                walkDocumentTree(rootDocId, 0)
            }

            stateFlow.update { cur ->
                val merged = (imported + cur.importedFonts).distinctBy { it.customFilePath ?: it.id }
                cur.copy(
                    importedFonts = merged,
                    scannedSystemFontCount = merged.size,
                    statusBannerMessage = if (imported.isNotEmpty()) {
                        "Imported ${imported.size} font(s) from folder into Custom Font Library"
                    } else {
                        "No .ttf, .otf, or .zip font files found in the selected folder"
                    }
                )
            }
        }
    }

    fun importMultipleFontUris(
        scope: CoroutineScope,
        app: Application,
        uriStrings: List<String>,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        if (uriStrings.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            stateFlow.update { it.copy(statusBannerMessage = "Importing ${uriStrings.size} font/archive file(s)...") }
            val allImported = mutableListOf<FontAssetItem>()
            for (uriStr in uriStrings) {
                val items = com.zenithstudio.text.FontLibraryRepository.importMultipleFontsOrZipFromUri(
                    context = app,
                    uriString = uriStr,
                    displayNameHint = uriStr.substringAfterLast('/')
                )
                allImported.addAll(items)
            }
            if (allImported.isNotEmpty()) {
                val first = allImported.first()
                stateFlow.update { cur ->
                    val merged = (allImported + cur.importedFonts).distinctBy { it.customFilePath ?: it.id }
                    cur.copy(
                        importedFonts = merged,
                        scannedSystemFontCount = merged.size,
                        statusBannerMessage = "Loaded and compiled font: ${first.name} (${allImported.size} added)"
                    )
                }
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(stateFlow.value.document) { l ->
                        l.copy(
                            fontFamily = first.mappedStudioFamily,
                            fontAssetId = first.id,
                            customFontPath = first.customFilePath
                        )
                    },
                    true
                )
            } else {
                stateFlow.update { it.copy(statusBannerMessage = "No valid .ttf or .otf fonts found in selection") }
            }
        }
    }

    fun importFontFromWebDownload(
        scope: CoroutineScope,
        app: Application,
        intent: WorkspaceIntent.ImportFontFromWebDownload,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            stateFlow.update { it.copy(statusBannerMessage = "Downloading custom font from web...") }
            val importedItems = runCatching {
                val conn = (java.net.URL(intent.url).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 20000
                    instanceFollowRedirects = true
                    setRequestProperty(
                        "User-Agent",
                        intent.userAgent.ifBlank {
                            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        }
                    )
                    runCatching {
                        val cookie = android.webkit.CookieManager.getInstance().getCookie(intent.url)
                        if (!cookie.isNullOrBlank()) {
                            setRequestProperty("Cookie", cookie)
                        }
                    }
                }
                conn.connect()
                val fileNameHint = android.webkit.URLUtil.guessFileName(
                    intent.url,
                    intent.contentDisposition,
                    intent.mimeType
                ).ifBlank { "web_font_${System.currentTimeMillis()}.zip" }

                val tempFile = File(app.cacheDir, "dl_${System.currentTimeMillis()}_${fileNameHint.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
                conn.inputStream.use { input ->
                    tempFile.outputStream().use { output -> input.copyTo(output) }
                }
                conn.disconnect()

                val magic = ByteArray(4)
                val readBytes = tempFile.inputStream().use { it.read(magic) }
                val isZip = (readBytes >= 2 && magic[0] == 0x50.toByte() && magic[1] == 0x4B.toByte()) ||
                    fileNameHint.endsWith(".zip", ignoreCase = true)

                val result = if (isZip) {
                    stateFlow.update { it.copy(statusBannerMessage = "Extracting downloaded zip font package...") }
                    tempFile.inputStream().use { fis ->
                        com.zenithstudio.text.FontLibraryRepository.extractFontsFromZipStream(
                            context = app,
                            zipInputStream = fis,
                            sourceHint = fileNameHint.substringBeforeLast('.')
                        )
                    }
                } else {
                    val destDir = com.zenithstudio.text.FontLibraryRepository.getCustomFontsDir(app)
                    val ext = if (fileNameHint.endsWith(".otf", true)) ".otf" else ".ttf"
                    val base = fileNameHint.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "WebFont" }
                    val targetFile = File(destDir, "${base}_${System.currentTimeMillis()}$ext")
                    tempFile.copyTo(targetFile, overwrite = true)
                    val asset = com.zenithstudio.text.FontLibraryRepository.inspectAndBuildFontAsset(targetFile, idPrefix = "web")
                    runCatching {
                        com.zenith.studio.domain.rendering.LazyFontTypefaceCache.loadAsync(targetFile.absolutePath)
                        com.zenith.studio.data.repository.StudioDatabase.getInstance(app).studioDao().upsertCustomFont(asset)
                    }
                    listOf(asset)
                }
                tempFile.delete()
                result
            }.getOrDefault(emptyList())

            if (importedItems.isNotEmpty()) {
                val primary = importedItems.first()
                var nextDoc = WorkspaceReducer.updateActiveLayer(stateFlow.value.document) { l ->
                    l.copy(
                        fontFamily = primary.mappedStudioFamily,
                        fontAssetId = primary.id,
                        customFontPath = primary.customFilePath
                    )
                }
                val currentMissing = stateFlow.value.missingProjectFonts.toMutableList()
                val activeQuery = stateFlow.value.initialWebFontSearchQuery
                for (asset in importedItems) {
                    val matchedMissing = currentMissing.filter { missingName ->
                        com.zenithstudio.text.FontAutoResolver.doesFontMatchRequest(asset, missingName) ||
                            (!activeQuery.isNullOrBlank() && activeQuery.equals(missingName, ignoreCase = true))
                    }
                    for (missingName in matchedMissing) {
                        val (boundDoc, count) = com.zenithstudio.text.FontAutoResolver.bindFontToMatchingTextLayers(
                            document = nextDoc,
                            requestedFontName = missingName,
                            asset = asset
                        )
                        if (count > 0) {
                            nextDoc = boundDoc
                            currentMissing.remove(missingName)
                        }
                    }
                }
                LayerBitmapCacheManager.clearAllCaches()
                commitDoc(nextDoc, true)
                stateFlow.update { cur ->
                    val merged = (importedItems + cur.importedFonts).distinctBy { it.customFilePath ?: it.id }
                    cur.copy(
                        importedFonts = merged,
                        scannedSystemFontCount = merged.size,
                        missingProjectFonts = currentMissing,
                        initialWebFontSearchQuery = currentMissing.firstOrNull(),
                        statusBannerMessage = "Auto-installed & applied font: ${primary.name}"
                    )
                }
            } else {
                stateFlow.update {
                    it.copy(statusBannerMessage = "Could not extract .ttf/.otf font from download")
                }
            }
        }
    }

    fun importFontFromUri(
        scope: CoroutineScope,
        app: Application,
        intent: WorkspaceIntent.ImportFontFromUri,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            val items = com.zenithstudio.text.FontLibraryRepository.importMultipleFontsOrZipFromUri(
                context = app,
                uriString = intent.uriString,
                displayNameHint = intent.displayName
            )
            val item = items.firstOrNull() ?: com.zenithstudio.text.FontLibraryRepository.importFontFromUri(
                context = app,
                uriString = intent.uriString,
                displayName = intent.displayName
            )
            val addedList = if (items.isNotEmpty()) items else listOf(item)
            stateFlow.update { cur ->
                val merged = (addedList + cur.importedFonts).distinctBy { it.customFilePath ?: it.id }
                cur.copy(
                    importedFonts = merged,
                    scannedSystemFontCount = merged.size,
                    statusBannerMessage = "Loaded and compiled font: ${item.name} (${item.category})"
                )
            }
            commitDoc(
                WorkspaceReducer.updateActiveLayer(stateFlow.value.document) { l ->
                    l.copy(
                        fontFamily = item.mappedStudioFamily,
                        fontAssetId = item.id,
                        customFontPath = item.customFilePath
                    )
                },
                true
            )
        }
    }

    fun importImageUri(
        scope: CoroutineScope,
        app: Application,
        intent: WorkspaceIntent.ImportImageUri,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            val ab = stateFlow.value.document.activeArtboard

            // 1. Check if the user is picking a Shape Texture (Bitmap Fill) for an existing shape layer
            val shapeTexTargetId = stateFlow.value.pickingShapeTextureForLayerId
            if (!shapeTexTargetId.isNullOrBlank()) {
                val texImport = AssetImportEngine.importImageWithDownsampledPreview(
                    context = app,
                    uriString = intent.uriString,
                    ownerLayerId = shapeTexTargetId
                )
                val texBmp = texImport?.previewBitmap
                val persistedTexProxyUri = texImport?.assetPair?.previewProxyUri ?: intent.uriString
                val persistedTexOriginalUri = texImport?.assetPair?.originalSourceUri ?: intent.uriString
                val texBackupDataUrl = AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(texBmp)
                val targetLayer = ab.layers.firstOrNull { it.id == shapeTexTargetId }
                if (targetLayer != null) {
                    LayerBitmapCacheManager.invalidateLayer(targetLayer.id)
                    targetLayer.parentGroupId?.let { LayerBitmapCacheManager.invalidateLayer(it) }
                    com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(stateFlow.value.document) { a ->
                            a.copy(
                                layers = a.layers.map { l ->
                                    if (l.id == targetLayer.id) {
                                        l.copy(
                                            shapeTexture = l.shapeTexture.copy(
                                                enabled = true,
                                                assetUri = persistedTexProxyUri,
                                                originalSourceUri = persistedTexOriginalUri,
                                                backupDataUrl = texBackupDataUrl
                                            )
                                        )
                                    } else l
                                }
                            )
                        }.copy(selectedLayerId = targetLayer.id),
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            pickingShapeTextureForLayerId = null,
                            exportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.Idle,
                            statusBannerMessage = "Applied shape texture '${intent.name}' to '${targetLayer.name}'"
                        )
                    }
                    return@launch
                } else {
                    stateFlow.update { it.copy(pickingShapeTextureForLayerId = null) }
                }
            }

            // 2. Check if the local URI is an SVG file — convert into editable Bezier layers
            val svgText = runCatching {
                val uri = Uri.parse(intent.uriString)
                val mime = app.contentResolver.getType(uri).orEmpty()
                if (mime.contains("svg", ignoreCase = true) || intent.uriString.endsWith(".svg", ignoreCase = true)) {
                    app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } else null
            }.getOrNull()

            if (!svgText.isNullOrBlank() && svgText.contains("<svg", ignoreCase = true)) {
                val bezierLayers = SvgAnd3DIconCatalogs.parseSvgXmlToEditableBezierLayers(
                    svgXml = svgText,
                    baseName = intent.name.removeSuffix(".svg").removeSuffix(".SVG").ifBlank { "SVG Vector" },
                    artboardWidth = ab.widthPx,
                    artboardHeight = ab.heightPx
                )
                if (bezierLayers.isNotEmpty()) {
                    val primarySelectedId = bezierLayers.last().id
                    val multiIds = if (bezierLayers.size > 1) bezierLayers.map { it.id }.toSet() else emptySet()
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(stateFlow.value.document) { a ->
                            a.copy(layers = bezierLayers + a.layers)
                        }.copy(selectedLayerId = primarySelectedId),
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            isInWorkspace = true,
                            activeTool = StudioTool.MOVE,
                            multiSelectedLayerIds = multiIds,
                            isImportDialogOpen = false,
                            isWebHubDialogOpen = false,
                            statusBannerMessage = "Imported ${bezierLayers.size} editable Bezier vector layer(s) from '${intent.name}'"
                        )
                    }
                    return@launch
                }
            }

            val replaceTargetId = stateFlow.value.replacingMediaForLayerId
            val existingLayer = if (!replaceTargetId.isNullOrBlank()) {
                ab.layers.firstOrNull { it.id == replaceTargetId }
            } else null
            val assignedLayerId = existingLayer?.id ?: "img_${UUID.randomUUID().toString().take(6)}"
            if (existingLayer != null) {
                com.zenith.studio.engine.LayerCacheManager.disposeLayer(existingLayer.id)
                com.zenith.studio.engine.ResourceDisposalRegistry.disposeByOwner(existingLayer.id)
            }

            val importResult = AssetImportEngine.importImageWithDownsampledPreview(
                context = app,
                uriString = intent.uriString,
                ownerLayerId = assignedLayerId
            )
            val bmp = importResult?.previewBitmap
            val persistedProxyUri = importResult?.assetPair?.previewProxyUri ?: intent.uriString
            val persistedOriginalUri = importResult?.assetPair?.originalSourceUri ?: intent.uriString
            val backupDataUrl = AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(bmp)

            if (existingLayer != null) {
                LayerBitmapCacheManager.invalidateLayer(existingLayer.id)
                existingLayer.parentGroupId?.let { LayerBitmapCacheManager.invalidateLayer(it) }
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(stateFlow.value.document) { a ->
                        a.copy(
                            layers = a.layers.map { l ->
                                if (l.id == existingLayer.id) {
                                    l.copy(
                                        kind = LayerKind.IMAGE,
                                        imageUri = persistedProxyUri,
                                        originalSourceUri = persistedOriginalUri,
                                        backupDataUrl = backupDataUrl
                                    )
                                } else l
                            }
                        )
                    }.copy(selectedLayerId = existingLayer.id),
                    true
                )
                stateFlow.update {
                    it.copy(
                        replacingMediaForLayerId = null,
                        isImportDialogOpen = false,
                        isWebHubDialogOpen = false,
                        exportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.Idle,
                        statusBannerMessage = "Relinked full-res media for '${existingLayer.name}' (transform & effects preserved)"
                    )
                }
                return@launch
            }

            val initW = 500f
            val initH = if (bmp != null && bmp.width > 0) {
                (500f * (bmp.height.toFloat() / bmp.width.toFloat())).coerceAtLeast(32f)
            } else {
                500f
            }
            val layer = LayerModel(
                id = assignedLayerId,
                name = intent.name,
                kind = LayerKind.IMAGE,
                imageUri = persistedProxyUri,
                originalSourceUri = persistedOriginalUri,
                backupDataUrl = backupDataUrl,
                cornerRadius = 0f,
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFFFFFFF),
                transform = TransformState(
                    posX = (ab.widthPx - initW) / 2f,
                    posY = (ab.heightPx - initH) / 2f,
                    width = initW,
                    height = initH
                )
            )
            commitDoc(
                WorkspaceReducer.updateActiveArtboard(stateFlow.value.document) { a ->
                    a.copy(layers = a.layers + layer)
                }.copy(selectedLayerId = layer.id),
                true
            )
            stateFlow.update {
                it.copy(
                    isInWorkspace = true,
                    activeTool = StudioTool.MOVE,
                    replacingMediaForLayerId = null,
                    isImportDialogOpen = false,
                    isWebHubDialogOpen = false,
                    statusBannerMessage = "Imported '${intent.name}'"
                )
            }
        }
    }

    fun insertDiscoveredWebImage(
        scope: CoroutineScope,
        app: Application,
        intent: WorkspaceIntent.InsertDiscoveredWebImage,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            val res = AssetIngestionRepository.downloadAndPrepareImageAsset(
                context = app,
                item = intent.item,
                autoStripBackground = intent.autoStripBackground,
                enforceAlphaVerification = intent.enforceAlphaVerification,
                metallicFinishId = intent.metallicFinishId
            )
            if (res == null || res.bitmapWidth <= 1 || res.bitmapHeight <= 1) {
                withContext(Dispatchers.Main) {
                    runCatching {
                        android.widget.Toast.makeText(
                            app,
                            "Could not load image, please pick another result",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                stateFlow.update {
                    it.copy(
                        statusBannerMessage = "Could not load image, please pick another result"
                    )
                }
                return@launch
            }
            val ab = stateFlow.value.document.activeArtboard
            val initW = 500f
            val initH = (500f * (res.bitmapHeight.toFloat() / res.bitmapWidth.coerceAtLeast(1).toFloat())).coerceAtLeast(32f)
            val webBmp = AssetImportEngine.getCachedBitmap(res.fileUri)
            val webBackupUrl = AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(webBmp)
            val newLayer = LayerModel(
                id = "web_${UUID.randomUUID().toString().take(6)}",
                name = intent.item.title,
                kind = LayerKind.IMAGE,
                imageUri = res.fileUri,
                originalSourceUri = res.fileUri,
                backupDataUrl = webBackupUrl,
                cornerRadius = 0f,
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFFFFFFF),
                transform = TransformState(
                    posX = (ab.widthPx - initW) / 2f,
                    posY = (ab.heightPx - initH) / 2f,
                    width = initW,
                    height = initH
                )
            )
            commitDoc(
                WorkspaceReducer.updateActiveArtboard(stateFlow.value.document) { a ->
                    a.copy(layers = a.layers + newLayer)
                }.copy(selectedLayerId = newLayer.id),
                true
            )
            stateFlow.update {
                it.copy(
                    isInWorkspace = true,
                    activeTool = StudioTool.MOVE,
                    isImportDialogOpen = false,
                    isWebHubDialogOpen = false,
                    statusBannerMessage = "Inserted '${intent.item.title}' (${res.bitmapWidth}×${res.bitmapHeight})"
                )
            }
        }
    }

    fun insertIconifyVectorIcon(
        scope: CoroutineScope,
        intent: WorkspaceIntent.InsertIconifyVectorIcon,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            val parsed = AssetIngestionRepository.fetchAndParseIconifySvg(
                iconId = intent.icon.id,
                svgUrl = intent.icon.svgUrl,
                fallbackPathData = intent.icon.previewPathData
            )
            if (parsed == null || parsed.combinedPathData.isBlank()) {
                stateFlow.update {
                    it.copy(
                        statusBannerMessage = "Could not load vector icon, please pick another result"
                    )
                }
                return@launch
            }
            val ab = stateFlow.value.document.activeArtboard
            val initW = 360f
            val initH = (360f * (parsed.viewBoxHeight / parsed.viewBoxWidth.coerceAtLeast(1f))).coerceAtLeast(32f)
            val newLayer = LayerModel(
                id = "vec_${UUID.randomUUID().toString().take(6)}",
                name = "Icon: ${intent.icon.name}",
                kind = LayerKind.SHAPE,
                svgPathData = parsed.combinedPathData,
                cornerRadius = 0f,
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF00E676),
                transform = TransformState(
                    posX = (ab.widthPx - initW) / 2f,
                    posY = (ab.heightPx - initH) / 2f,
                    width = initW,
                    height = initH
                )
            )
            commitDoc(
                WorkspaceReducer.updateActiveArtboard(stateFlow.value.document) { a ->
                    a.copy(layers = a.layers + newLayer)
                }.copy(selectedLayerId = newLayer.id),
                true
            )
            stateFlow.update {
                it.copy(
                    isInWorkspace = true,
                    activeTool = StudioTool.MOVE,
                    isImportDialogOpen = false,
                    isWebHubDialogOpen = false,
                    statusBannerMessage = "Inserted 2D Vector Icon '${intent.icon.id}'"
                )
            }
        }
    }

    fun insert3DStudioIcon(
        scope: CoroutineScope,
        app: Application,
        intent: WorkspaceIntent.Insert3DStudioIcon,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            val res = AssetIngestionRepository.downloadAndPrepare3DStudioIcon(
                context = app,
                slug = intent.slug,
                angle = intent.angle,
                style = intent.style,
                cdnUrl = intent.cdnUrl,
                metallicFinishId = intent.metallicFinishId
            )
            if (res == null || res.bitmapWidth <= 1 || res.bitmapHeight <= 1) {
                withContext(Dispatchers.Main) {
                    runCatching {
                        android.widget.Toast.makeText(
                            app,
                            "Could not load image, please pick another result",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                stateFlow.update {
                    it.copy(
                        statusBannerMessage = "Could not load 3D icon, please pick another result"
                    )
                }
                return@launch
            }
            val ab = stateFlow.value.document.activeArtboard
            val initW = 500f
            val initH = (500f * (res.bitmapHeight.toFloat() / res.bitmapWidth.coerceAtLeast(1).toFloat())).coerceAtLeast(32f)
            val finishLabel = com.zenith.studio.data.repository.ThreeDMetallicFinish.fromId(intent.metallicFinishId)
                .takeIf { it != com.zenith.studio.data.repository.ThreeDMetallicFinish.ORIGINAL }
                ?.label
            val layerTitle = if (finishLabel != null) "3D ${intent.displayName} ($finishLabel)" else "3D ${intent.displayName}"
            val icon3dBmp = AssetImportEngine.getCachedBitmap(res.fileUri)
            val icon3dBackupUrl = AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(icon3dBmp)
            val newLayer = LayerModel(
                id = "3d_${UUID.randomUUID().toString().take(6)}",
                name = layerTitle,
                kind = LayerKind.IMAGE,
                imageUri = res.fileUri,
                originalSourceUri = res.fileUri,
                backupDataUrl = icon3dBackupUrl,
                cornerRadius = 0f,
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFFFFFFF),
                transform = TransformState(
                    posX = (ab.widthPx - initW) / 2f,
                    posY = (ab.heightPx - initH) / 2f,
                    width = initW,
                    height = initH
                )
            )
            commitDoc(
                WorkspaceReducer.updateActiveArtboard(stateFlow.value.document) { a ->
                    a.copy(layers = a.layers + newLayer)
                }.copy(selectedLayerId = newLayer.id),
                true
            )
            stateFlow.update {
                it.copy(
                    isInWorkspace = true,
                    activeTool = StudioTool.MOVE,
                    isImportDialogOpen = false,
                    isWebHubDialogOpen = false,
                    statusBannerMessage = "Inserted '$layerTitle'"
                )
            }
        }
    }

    private fun uniquifyArtboardLayers(artboard: ArtboardModel, artboardIndex: Int): ArtboardModel {
        val uniqueAbId = if (artboard.id.isBlank() || (artboardIndex > 0 && artboard.id == "artboard_1")) {
            "artboard_${artboardIndex + 1}_${UUID.randomUUID().toString().take(5)}"
        } else {
            artboard.id
        }
        val suffix = UUID.randomUUID().toString().take(5)
        val idRemap = artboard.layers.associate { l ->
            l.id to "${l.id.ifBlank { "layer" }}_${artboardIndex + 1}_$suffix"
        }
        val clonedLayers = artboard.layers.map { l ->
            val newId = idRemap[l.id] ?: "layer_${UUID.randomUUID().toString().take(6)}"
            l.deepCloneForClipboard(newId = newId).copy(
                parentGroupId = l.parentGroupId?.let { idRemap[it] ?: it }
            )
        }
        return artboard.copy(id = uniqueAbId, layers = clonedLayers)
    }

    fun importDeclarativeOrAlightString(
        scope: CoroutineScope,
        app: Application,
        rawContent: String,
        allowAlightFallback: Boolean,
        repository: ProjectRepository,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        if (rawContent.isBlank()) {
            android.widget.Toast.makeText(app, "Import failed: Empty project script", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        scope.launch(Dispatchers.Default) {
            try {
                val currentSnapshot = stateFlow.value
                val baseConfig = currentSnapshot.document.config
                val cleanBaseDoc = StudioDocument(
                    projectId = 0L,
                    title = "Imported Project",
                    config = baseConfig
                )
                val parsedDoc = com.zenith.studio.domain.serialization.ProjectArchiveManager.parseRawProjectTextOrThrow(
                    rawText = rawContent,
                    fallbackDoc = cleanBaseDoc
                )
                // If the user is already in a multi-artboard workspace and imports a 1-artboard script,
                // apply it strictly to the currently active artboard so sibling artboards are preserved!
                val mergedDoc = if (currentSnapshot.isInWorkspace &&
                    currentSnapshot.document.artboards.size > 1 &&
                    parsedDoc.artboards.size == 1
                ) {
                    val activeIdx = currentSnapshot.document.activeArtboardIndex
                        .coerceIn(0, currentSnapshot.document.artboards.lastIndex)
                    val targetAb = currentSnapshot.document.artboards[activeIdx]
                    val importedAb = uniquifyArtboardLayers(parsedDoc.artboards.first(), activeIdx)
                    val updatedAb = targetAb.copy(
                        widthPx = importedAb.widthPx,
                        heightPx = importedAb.heightPx,
                        backgroundColorArgb = importedAb.backgroundColorArgb,
                        perspective = importedAb.perspective,
                        mesh = importedAb.mesh,
                        layers = importedAb.layers
                    )
                    val nextArtboards = currentSnapshot.document.artboards.mapIndexed { idx, ab ->
                        if (idx == activeIdx) updatedAb else ab
                    }
                    currentSnapshot.document.copy(
                        artboards = nextArtboards,
                        activeArtboardIndex = activeIdx,
                        selectedLayerId = updatedAb.layers.firstOrNull()?.id
                    )
                } else {
                    val seenAbIds = mutableSetOf<String>()
                    val isolatedArtboards = parsedDoc.artboards.mapIndexed { idx, ab ->
                        val uniquified = uniquifyArtboardLayers(ab, idx)
                        val finalAbId = if (!seenAbIds.add(uniquified.id)) {
                            val alt = "artboard_${idx + 1}_${UUID.randomUUID().toString().take(5)}"
                            seenAbIds.add(alt)
                            alt
                        } else {
                            uniquified.id
                        }
                        uniquified.copy(id = finalAbId)
                    }
                    parsedDoc.copy(
                        artboards = isolatedArtboards,
                        selectedLayerId = isolatedArtboards.getOrNull(parsedDoc.activeArtboardIndex)?.layers?.firstOrNull()?.id
                    )
                }
                val savedId = withContext(Dispatchers.IO) {
                    repository.saveDocument(mergedDoc.copy(projectId = currentSnapshot.document.projectId.takeIf { currentSnapshot.isInWorkspace && currentSnapshot.document.artboards.size > 1 } ?: 0L))
                }
                val savedDoc = mergedDoc.copy(projectId = savedId)
                val replacedWholeProject = !(currentSnapshot.isInWorkspace && currentSnapshot.document.artboards.size > 1 && parsedDoc.artboards.size == 1)
                if (replacedWholeProject) {
                    val prevProjectKey = com.zenith.studio.engine.ResourceDisposalRegistry.getActiveProjectId()
                    com.zenith.studio.engine.ResourceDisposalRegistry.disposeByProject(prevProjectKey)
                    com.zenith.studio.engine.ResourceDisposalRegistry.setActiveProjectId("project_$savedId")
                }
                LayerBitmapCacheManager.clearAllCaches()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                commitDoc(savedDoc, true)
                stateFlow.update {
                    it.copy(
                        isInWorkspace = true,
                        viewport = if (currentSnapshot.isInWorkspace && currentSnapshot.document.artboards.size > 1) it.viewport else ViewportTransform(),
                        activeTool = StudioTool.MOVE,
                        isImportDialogOpen = false,
                        missingProjectFonts = emptyList(),
                        initialWebFontSearchQuery = null,
                        statusBannerMessage = "Imported '${savedDoc.title}' into ${savedDoc.activeArtboard.name} (${savedDoc.activeArtboard.layers.size} layers)"
                    )
                }
                resolveMissingFontsForImportedProject(
                    app = app,
                    importedDoc = savedDoc,
                    repository = repository,
                    stateFlow = stateFlow,
                    commitDoc = commitDoc
                )
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        app,
                        "Import failed: ${e.message ?: "Invalid project file"}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                stateFlow.update {
                    it.copy(statusBannerMessage = "Import failed: ${e.message ?: "Invalid project file"}")
                }
            }
        }
    }

    suspend fun resolveMissingFontsForImportedProject(
        app: Application,
        importedDoc: StudioDocument,
        repository: ProjectRepository,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        val resolution = com.zenithstudio.text.FontAutoResolver.resolveAndAutoDownloadMissingFonts(
            context = app,
            document = importedDoc,
            existingImportedFonts = stateFlow.value.importedFonts
        )
        val hasBoundFonts = resolution.newlyDownloadedFonts.isNotEmpty() || resolution.matchedLocalFonts.isNotEmpty()
        if (hasBoundFonts) {
            withContext(Dispatchers.IO) {
                if (resolution.updatedDocument.projectId > 0L) {
                    repository.saveDocument(resolution.updatedDocument)
                }
            }
            LayerBitmapCacheManager.clearAllCaches()
            commitDoc(resolution.updatedDocument, false)
        }
        if (hasBoundFonts || resolution.unresolvedFontNames.isNotEmpty()) {
            stateFlow.update { cur ->
                val mergedFonts = (resolution.newlyDownloadedFonts + cur.importedFonts)
                    .distinctBy { it.customFilePath ?: it.id }
                val downloadedSummary = if (resolution.newlyDownloadedFonts.isNotEmpty()) {
                    "Auto-downloaded & applied font(s): ${resolution.newlyDownloadedFonts.joinToString(", ") { it.name }}"
                } else null
                val missingSummary = if (resolution.unresolvedFontNames.isNotEmpty()) {
                    "Missing font(s): ${resolution.unresolvedFontNames.joinToString(", ")} — tap Find Missing Fonts"
                } else null
                val nextBanner = when {
                    missingSummary != null && downloadedSummary != null -> "$downloadedSummary • $missingSummary"
                    missingSummary != null -> missingSummary
                    downloadedSummary != null -> downloadedSummary
                    else -> cur.statusBannerMessage
                }
                cur.copy(
                    importedFonts = mergedFonts,
                    scannedSystemFontCount = mergedFonts.size,
                    missingProjectFonts = resolution.unresolvedFontNames,
                    initialWebFontSearchQuery = resolution.unresolvedFontNames.firstOrNull(),
                    isFontEngineModalOpen = resolution.unresolvedFontNames.isNotEmpty() || cur.isFontEngineModalOpen,
                    statusBannerMessage = nextBanner
                )
            }
        }
    }
}
