package com.zenith.studio.engine

import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.StudioNoteItem
import org.json.JSONArray
import org.json.JSONObject

/**
 * Granular JSON command-delta operation types stored in [UndoDeltaHistoryStore].
 * Never embeds decoded bitmaps or base64 dataUrl payloads.
 */
enum class UndoDeltaOpType {
    ADD_LAYER,
    REMOVE_LAYER,
    UPDATE_LAYER,
    REORDER_LAYERS,
    DOCUMENT_PATCH
}

/**
 * Single atomic layer-level JSON diff entry inside an [UndoCommandDeltaEntry].
 */
data class LayerDeltaOp(
    val opType: UndoDeltaOpType,
    val artboardIndex: Int,
    val layerId: String,
    val indexBefore: Int = -1,
    val indexAfter: Int = -1,
    val beforeLayerJson: String? = null,
    val afterLayerJson: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("opType", opType.name)
        put("artboardIndex", artboardIndex)
        put("layerId", layerId)
        put("indexBefore", indexBefore)
        put("indexAfter", indexAfter)
        if (beforeLayerJson != null) put("beforeLayerJson", beforeLayerJson)
        if (afterLayerJson != null) put("afterLayerJson", afterLayerJson)
    }

    companion object {
        fun fromJson(obj: JSONObject): LayerDeltaOp = LayerDeltaOp(
            opType = runCatching { UndoDeltaOpType.valueOf(obj.optString("opType", "UPDATE_LAYER")) }
                .getOrDefault(UndoDeltaOpType.UPDATE_LAYER),
            artboardIndex = obj.optInt("artboardIndex", 0),
            layerId = obj.optString("layerId", ""),
            indexBefore = obj.optInt("indexBefore", -1),
            indexAfter = obj.optInt("indexAfter", -1),
            beforeLayerJson = if (obj.has("beforeLayerJson") && !obj.isNull("beforeLayerJson")) obj.optString("beforeLayerJson") else null,
            afterLayerJson = if (obj.has("afterLayerJson") && !obj.isNull("afterLayerJson")) obj.optString("afterLayerJson") else null
        )
    }
}

/**
 * Compact JSON command delta capturing only changed layer records and lightweight metadata
 * between two consecutive document edits.
 *
 * Schema v1 Contract (Session 4 Handoff):
 * - Zero `Bitmap` references or inline data-URL base64 payloads (`backupDataUrl` stripped).
 * - Typical single-layer drag/style edit emits 1 [LayerDeltaOp] (~1-3 KB JSON) instead of
 *   duplicating the entire multi-artboard document or raster snapshots.
 * - Falls back cleanly to lean artboard JSON patch only when artboard count/dimensions change.
 */
data class UndoCommandDeltaEntry(
    val schemaVersion: Int = SCHEMA_VERSION,
    val timestampMs: Long = System.currentTimeMillis(),
    val projectId: Long,
    val titleBefore: String,
    val titleAfter: String,
    val configBefore: CanvasConfig,
    val configAfter: CanvasConfig,
    val activeArtboardIndexBefore: Int,
    val activeArtboardIndexAfter: Int,
    val selectedLayerIdBefore: String?,
    val selectedLayerIdAfter: String?,
    val referenceUrisBefore: List<String> = emptyList(),
    val referenceUrisAfter: List<String> = emptyList(),
    val notesBefore: List<StudioNoteItem> = emptyList(),
    val notesAfter: List<StudioNoteItem> = emptyList(),
    val ops: List<LayerDeltaOp> = emptyList(),
    val artboardsPatchBeforeJson: String? = null,
    val artboardsPatchAfterJson: String? = null
) {
    /**
     * Approximate UTF-16 memory footprint in bytes for leak & memory-budget assertions.
     */
    fun estimatedJsonByteSize(): Long {
        var chars = 128L + titleBefore.length + titleAfter.length
        for (op in ops) {
            chars += op.layerId.length + (op.beforeLayerJson?.length ?: 0) + (op.afterLayerJson?.length ?: 0)
        }
        chars += (artboardsPatchBeforeJson?.length ?: 0) + (artboardsPatchAfterJson?.length ?: 0)
        return chars * 2L
    }

    /**
     * Serializes the command delta into a compact JSON string for persistence or inspection.
     */
    fun toCompactJsonString(): String {
        val root = JSONObject().apply {
            put("schemaVersion", schemaVersion)
            put("timestampMs", timestampMs)
            put("projectId", projectId)
            put("titleBefore", titleBefore)
            put("titleAfter", titleAfter)
            put("activeArtboardIndexBefore", activeArtboardIndexBefore)
            put("activeArtboardIndexAfter", activeArtboardIndexAfter)
            put("selectedLayerIdBefore", selectedLayerIdBefore ?: JSONObject.NULL)
            put("selectedLayerIdAfter", selectedLayerIdAfter ?: JSONObject.NULL)
            put("ops", JSONArray().apply { ops.forEach { put(it.toJson()) } })
            if (artboardsPatchBeforeJson != null) put("artboardsPatchBeforeJson", artboardsPatchBeforeJson)
            if (artboardsPatchAfterJson != null) put("artboardsPatchAfterJson", artboardsPatchAfterJson)
        }
        return root.toString()
    }

    /**
     * Applies this delta in reverse (Undo) against [currentDoc].
     */
    fun applyInverse(currentDoc: StudioDocument): StudioDocument {
        val nextArtboards = if (artboardsPatchBeforeJson != null) {
            DocumentJsonCodec.decodeArtboards(
                rawJson = artboardsPatchBeforeJson,
                fallbackW = configBefore.widthPx,
                fallbackH = configBefore.heightPx
            )
        } else {
            applyOpsToArtboards(currentDoc, reverse = true)
        }
        val mergedArtboards = nextArtboards.mapIndexed { idx, ab ->
            val curRulers = currentDoc.artboards.getOrNull(idx)?.rulers ?: ab.rulers
            ab.copy(rulers = if (curRulers.isNotEmpty()) curRulers else ab.rulers)
        }
        return currentDoc.copy(
            projectId = projectId,
            title = titleBefore,
            config = configBefore,
            artboards = mergedArtboards,
            activeArtboardIndex = activeArtboardIndexBefore.coerceIn(0, (mergedArtboards.size - 1).coerceAtLeast(0)),
            selectedLayerId = selectedLayerIdBefore,
            referenceImageUris = referenceUrisBefore,
            notes = notesBefore
        )
    }

    /**
     * Applies this delta forward (Redo) against [currentDoc].
     */
    fun applyForward(currentDoc: StudioDocument): StudioDocument {
        val nextArtboards = if (artboardsPatchAfterJson != null) {
            DocumentJsonCodec.decodeArtboards(
                rawJson = artboardsPatchAfterJson,
                fallbackW = configAfter.widthPx,
                fallbackH = configAfter.heightPx
            )
        } else {
            applyOpsToArtboards(currentDoc, reverse = false)
        }
        val mergedArtboards = nextArtboards.mapIndexed { idx, ab ->
            val curRulers = currentDoc.artboards.getOrNull(idx)?.rulers ?: ab.rulers
            ab.copy(rulers = if (curRulers.isNotEmpty()) curRulers else ab.rulers)
        }
        return currentDoc.copy(
            projectId = projectId,
            title = titleAfter,
            config = configAfter,
            artboards = mergedArtboards,
            activeArtboardIndex = activeArtboardIndexAfter.coerceIn(0, (mergedArtboards.size - 1).coerceAtLeast(0)),
            selectedLayerId = selectedLayerIdAfter,
            referenceImageUris = referenceUrisAfter,
            notes = notesAfter
        )
    }

    private fun applyOpsToArtboards(currentDoc: StudioDocument, reverse: Boolean) =
        currentDoc.artboards.mapIndexed { abIdx, ab ->
            val abOps = ops.filter { it.artboardIndex == abIdx }
            if (abOps.isEmpty()) {
                ab
            } else {
                val mutableLayers = ab.layers.toMutableList()
                val orderedOps = if (reverse) abOps.asReversed() else abOps
                for (op in orderedOps) {
                    when (op.opType) {
                        UndoDeltaOpType.ADD_LAYER -> {
                            if (reverse) {
                                mutableLayers.removeAll { it.id == op.layerId }
                            } else {
                                val decoded = decodeSingleLayer(op.afterLayerJson)
                                if (decoded != null) {
                                    mutableLayers.removeAll { it.id == op.layerId }
                                    val insertAt = op.indexAfter.coerceIn(0, mutableLayers.size)
                                    mutableLayers.add(insertAt, decoded)
                                }
                            }
                        }

                        UndoDeltaOpType.REMOVE_LAYER -> {
                            if (reverse) {
                                val decoded = decodeSingleLayer(op.beforeLayerJson)
                                if (decoded != null) {
                                    mutableLayers.removeAll { it.id == op.layerId }
                                    val insertAt = op.indexBefore.coerceIn(0, mutableLayers.size)
                                    mutableLayers.add(insertAt, decoded)
                                }
                            } else {
                                mutableLayers.removeAll { it.id == op.layerId }
                            }
                        }

                        UndoDeltaOpType.UPDATE_LAYER -> {
                            val json = if (reverse) op.beforeLayerJson else op.afterLayerJson
                            val decoded = decodeSingleLayer(json)
                            if (decoded != null) {
                                val idx = mutableLayers.indexOfFirst { it.id == op.layerId }
                                if (idx >= 0) {
                                    mutableLayers[idx] = decoded
                                } else {
                                    val fallbackIdx = (if (reverse) op.indexBefore else op.indexAfter)
                                        .coerceIn(0, mutableLayers.size)
                                    mutableLayers.add(fallbackIdx, decoded)
                                }
                            }
                        }

                        UndoDeltaOpType.REORDER_LAYERS -> {
                            val targetOrderJson = if (reverse) op.beforeLayerJson else op.afterLayerJson
                            if (!targetOrderJson.isNullOrBlank()) {
                                val orderArr = runCatching { JSONArray(targetOrderJson) }.getOrNull()
                                if (orderArr != null) {
                                    val byId = mutableLayers.associateBy { it.id }
                                    val reordered = ArrayList<LayerModel>(mutableLayers.size)
                                    val placed = HashSet<String>()
                                    for (i in 0 until orderArr.length()) {
                                        val id = orderArr.optString(i)
                                        byId[id]?.let {
                                            reordered.add(it)
                                            placed.add(id)
                                        }
                                    }
                                    mutableLayers.forEach { if (it.id !in placed) reordered.add(it) }
                                    mutableLayers.clear()
                                    mutableLayers.addAll(reordered)
                                }
                            }
                        }

                        UndoDeltaOpType.DOCUMENT_PATCH -> Unit
                    }
                }
                ab.copy(layers = mutableLayers)
            }
        }

    companion object {
        const val SCHEMA_VERSION = 1

        private fun stripBitmapsFromLayer(layer: LayerModel): LayerModel {
            return if (layer.backupDataUrl.isNotEmpty() || layer.shapeTexture.backupDataUrl.isNotEmpty()) {
                layer.copy(
                    backupDataUrl = "",
                    shapeTexture = layer.shapeTexture.copy(backupDataUrl = "")
                )
            } else {
                layer
            }
        }

        private fun encodeSingleLayer(layer: LayerModel): String =
            DocumentJsonCodec.encodeLayers(
                layers = listOf(stripBitmapsFromLayer(layer)),
                includeInlineBackupDataUrls = false
            )

        private fun decodeSingleLayer(rawJson: String?): LayerModel? {
            if (rawJson.isNullOrBlank()) return null
            return runCatching { DocumentJsonCodec.decodeLayers(rawJson).firstOrNull() }.getOrNull()
        }

        /**
         * Computes a minimal JSON command delta from [before] to [after].
         * Strips all inline base64 data URLs (`backupDataUrl`) so zero bitmap payloads enter history.
         */
        fun computeDelta(before: StudioDocument, after: StudioDocument): UndoCommandDeltaEntry {
            val sameArtboardStructure = before.artboards.size == after.artboards.size &&
                before.artboards.indices.all { idx ->
                    val bAb = before.artboards[idx]
                    val aAb = after.artboards[idx]
                    bAb.id == aAb.id &&
                        bAb.name == aAb.name &&
                        bAb.widthPx == aAb.widthPx &&
                        bAb.heightPx == aAb.heightPx &&
                        bAb.spacingMarginPx == aAb.spacingMarginPx &&
                        bAb.placementDirection == aAb.placementDirection &&
                        bAb.backgroundColorArgb == aAb.backgroundColorArgb &&
                        bAb.perspective == aAb.perspective &&
                        bAb.mesh == aAb.mesh &&
                        bAb.offsetX == aAb.offsetX &&
                        bAb.offsetY == aAb.offsetY
                }

            if (!sameArtboardStructure) {
                val leanBefore = before.artboards.map { ab -> ab.copy(layers = ab.layers.map(::stripBitmapsFromLayer)) }
                val leanAfter = after.artboards.map { ab -> ab.copy(layers = ab.layers.map(::stripBitmapsFromLayer)) }
                return UndoCommandDeltaEntry(
                    projectId = after.projectId,
                    titleBefore = before.title,
                    titleAfter = after.title,
                    configBefore = before.config,
                    configAfter = after.config,
                    activeArtboardIndexBefore = before.activeArtboardIndex,
                    activeArtboardIndexAfter = after.activeArtboardIndex,
                    selectedLayerIdBefore = before.selectedLayerId,
                    selectedLayerIdAfter = after.selectedLayerId,
                    referenceUrisBefore = before.referenceImageUris,
                    referenceUrisAfter = after.referenceImageUris,
                    notesBefore = before.notes,
                    notesAfter = after.notes,
                    ops = listOf(
                        LayerDeltaOp(
                            opType = UndoDeltaOpType.DOCUMENT_PATCH,
                            artboardIndex = after.activeArtboardIndex,
                            layerId = "*"
                        )
                    ),
                    artboardsPatchBeforeJson = DocumentJsonCodec.encodeArtboards(
                        artboards = leanBefore,
                        includeInlineBackupDataUrls = false
                    ),
                    artboardsPatchAfterJson = DocumentJsonCodec.encodeArtboards(
                        artboards = leanAfter,
                        includeInlineBackupDataUrls = false
                    )
                )
            }

            val ops = ArrayList<LayerDeltaOp>()
            for (abIdx in before.artboards.indices) {
                val beforeLayers = before.artboards[abIdx].layers
                val afterLayers = after.artboards[abIdx].layers
                val beforeMap = beforeLayers.withIndex().associate { it.value.id to it }
                val afterMap = afterLayers.withIndex().associate { it.value.id to it }

                for ((idx, layer) in beforeLayers.withIndex()) {
                    if (layer.id !in afterMap) {
                        ops.add(
                            LayerDeltaOp(
                                opType = UndoDeltaOpType.REMOVE_LAYER,
                                artboardIndex = abIdx,
                                layerId = layer.id,
                                indexBefore = idx,
                                beforeLayerJson = encodeSingleLayer(layer)
                            )
                        )
                    }
                }
                for ((idx, afterLayer) in afterLayers.withIndex()) {
                    val beforeIndexed = beforeMap[afterLayer.id]
                    if (beforeIndexed == null) {
                        ops.add(
                            LayerDeltaOp(
                                opType = UndoDeltaOpType.ADD_LAYER,
                                artboardIndex = abIdx,
                                layerId = afterLayer.id,
                                indexAfter = idx,
                                afterLayerJson = encodeSingleLayer(afterLayer)
                            )
                        )
                    } else {
                        val leanBeforeLayer = stripBitmapsFromLayer(beforeIndexed.value)
                        val leanAfterLayer = stripBitmapsFromLayer(afterLayer)
                        if (leanBeforeLayer != leanAfterLayer) {
                            ops.add(
                                LayerDeltaOp(
                                    opType = UndoDeltaOpType.UPDATE_LAYER,
                                    artboardIndex = abIdx,
                                    layerId = afterLayer.id,
                                    indexBefore = beforeIndexed.index,
                                    indexAfter = idx,
                                    beforeLayerJson = encodeSingleLayer(leanBeforeLayer),
                                    afterLayerJson = encodeSingleLayer(leanAfterLayer)
                                )
                            )
                        }
                    }
                }
                val beforeOrder = beforeLayers.map { it.id }.filter { it in afterMap }
                val afterOrder = afterLayers.map { it.id }.filter { it in beforeMap }
                if (beforeOrder != afterOrder && afterOrder.size > 1) {
                    ops.add(
                        LayerDeltaOp(
                            opType = UndoDeltaOpType.REORDER_LAYERS,
                            artboardIndex = abIdx,
                            layerId = "*",
                            beforeLayerJson = JSONArray(beforeLayers.map { it.id }).toString(),
                            afterLayerJson = JSONArray(afterLayers.map { it.id }).toString()
                        )
                    )
                }
            }

            return UndoCommandDeltaEntry(
                projectId = after.projectId,
                titleBefore = before.title,
                titleAfter = after.title,
                configBefore = before.config,
                configAfter = after.config,
                activeArtboardIndexBefore = before.activeArtboardIndex,
                activeArtboardIndexAfter = after.activeArtboardIndex,
                selectedLayerIdBefore = before.selectedLayerId,
                selectedLayerIdAfter = after.selectedLayerId,
                referenceUrisBefore = before.referenceImageUris,
                referenceUrisAfter = after.referenceImageUris,
                notesBefore = before.notes,
                notesAfter = after.notes,
                ops = ops
            )
        }
    }
}

/**
 * Memory-bounded lightweight JSON command-delta Undo/Redo history store.
 *
 * Replaces full-document / bitmap snapshot history stacks so 2-4 GB Android phones
 * sustain dozens of edits with negligible RAM overhead.
 */
class UndoDeltaHistoryStore(
    private val maxDepthProvider: () -> Int = {
        when (DeviceTierProfiler.activeBudget.value.tier) {
            DeviceTier.LOW -> 20
            DeviceTier.MID -> 25
            DeviceTier.HIGH -> 30
        }
    }
) {
    private val undoStack = ArrayDeque<UndoCommandDeltaEntry>()
    private val redoStack = ArrayDeque<UndoCommandDeltaEntry>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoDepth: Int get() = undoStack.size
    val redoDepth: Int get() = redoStack.size

    fun recordTransition(before: StudioDocument, after: StudioDocument): UndoCommandDeltaEntry {
        val delta = UndoCommandDeltaEntry.computeDelta(before, after)
        val cap = maxDepthProvider().coerceIn(5, 50)
        while (undoStack.size >= cap) {
            undoStack.removeFirst()
        }
        undoStack.addLast(delta)
        redoStack.clear()
        return delta
    }

    fun undo(currentDoc: StudioDocument): StudioDocument? {
        if (undoStack.isEmpty()) return null
        val entry = undoStack.removeLast()
        redoStack.addLast(entry)
        return entry.applyInverse(currentDoc)
    }

    fun redo(currentDoc: StudioDocument): StudioDocument? {
        if (redoStack.isEmpty()) return null
        val entry = redoStack.removeLast()
        undoStack.addLast(entry)
        return entry.applyForward(currentDoc)
    }

    fun trimToMaxDepth(maxSteps: Int = maxDepthProvider()) {
        val cap = maxSteps.coerceAtLeast(1)
        while (undoStack.size > cap) {
            undoStack.removeFirst()
        }
        while (redoStack.size > cap) {
            redoStack.removeFirst()
        }
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }

    fun totalEstimatedBytes(): Long {
        var total = 0L
        for (e in undoStack) total += e.estimatedJsonByteSize()
        for (e in redoStack) total += e.estimatedJsonByteSize()
        return total
    }

    fun peekLatestUndoDelta(): UndoCommandDeltaEntry? = undoStack.lastOrNull()
}
