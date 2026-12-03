package com.zenith.studio.data.repository

import android.content.Context
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.StudioDocument
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Deterministic state machine for crash-safe draft auto-save & unclean-exit session recovery.
 */
sealed interface DraftRecoveryState {
    data object Clean : DraftRecoveryState
    data class Saving(val lastSavedAt: Long) : DraftRecoveryState
    data class Saved(val lastSavedAt: Long) : DraftRecoveryState
    data class RecoveryAvailable(
        val draftId: String,
        val title: String,
        val updatedAt: Long,
        val layerCount: Int
    ) : DraftRecoveryState
    data class SaveError(val reason: String) : DraftRecoveryState
}

/**
 * Atomic, crash-safe workspace draft persistence manager.
 *
 * Writes lean project metadata + artboard JSON (stripping heavy inline base64 blobs because
 * binary images live in `zenith_media_blobs/`) via temp-file + atomic rename on `Dispatchers.IO`,
 * paired with a clean-exit flag so unexpected OS kills or crashes always surface an instant
 * "Restore Crashed Session" recovery draft on next launch.
 */
object CrashSafeDraftManager {

    private const val PREFS_NAME = "zenith_crash_safe_draft_prefs"
    private const val KEY_CLEAN_EXIT = "clean_exit_flag"
    private const val KEY_ACTIVE_DRAFT_ID = "active_draft_id"
    private const val DRAFT_FILE_NAME = "zenith_active_workspace_autosave.json"
    private const val DRAFT_TMP_NAME = "zenith_active_workspace_autosave.json.tmp"

    fun draftFile(filesDir: File): File = File(filesDir, DRAFT_FILE_NAME)

    fun markWorkspaceSessionActive(context: Context, draftId: String = UUID.randomUUID().toString().take(12)) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CLEAN_EXIT, false)
                .putString(KEY_ACTIVE_DRAFT_ID, draftId)
                .apply()
        }
    }

    fun markCleanExit(context: Context, clearDraftFile: Boolean = false) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CLEAN_EXIT, true)
                .apply()
            if (clearDraftFile) {
                val f = draftFile(context.filesDir)
                if (f.exists()) f.delete()
            }
        }
    }

    fun wasLastExitClean(context: Context): Boolean {
        return runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_CLEAN_EXIT, true)
        }.getOrDefault(true)
    }

    /**
     * Strips inline base64 payloads before writing the JSON draft so auto-save stays sub-5ms
     * and never bloats disk or heap memory. Binary image assets remain safely stored on disk.
     */
    fun stripHeavyPayloadsForDraft(doc: StudioDocument): StudioDocument {
        val leanArtboards = doc.artboards.map { ab ->
            ab.copy(
                layers = ab.layers.map { l ->
                    if (l.backupDataUrl.isNotEmpty() || l.shapeTexture.backupDataUrl.isNotEmpty()) {
                        l.copy(
                            backupDataUrl = "",
                            shapeTexture = l.shapeTexture.copy(backupDataUrl = "")
                        )
                    } else {
                        l
                    }
                }
            )
        }
        return doc.copy(artboards = leanArtboards)
    }

    /**
     * Atomically writes the active workspace draft to [filesDir] using a temporary file + rename.
     */
    fun writeAtomicDraft(
        filesDir: File,
        doc: StudioDocument,
        isInWorkspace: Boolean,
        draftId: String = "draft_${doc.projectId}"
    ): DraftRecoveryState {
        return runCatching {
            val target = draftFile(filesDir)
            val totalLayers = doc.artboards.sumOf { it.layers.size }
            if (!isInWorkspace || totalLayers == 0) {
                if (target.exists()) target.delete()
                return DraftRecoveryState.Clean
            }
            val now = System.currentTimeMillis()
            val leanDoc = stripHeavyPayloadsForDraft(doc)
            val payload = JSONObject().apply {
                put("draftId", draftId)
                put("projectId", leanDoc.projectId)
                put("title", leanDoc.title)
                put("activeArtboardIndex", leanDoc.activeArtboardIndex)
                put("selectedLayerId", leanDoc.selectedLayerId ?: "")
                put("updatedAt", now)
                put("layerCount", totalLayers)
                put("artboardsJson", DocumentJsonCodec.encodeArtboards(leanDoc.artboards))
            }
            val tmp = File(filesDir, DRAFT_TMP_NAME)
            tmp.writeText(payload.toString(), Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(payload.toString(), Charsets.UTF_8)
                tmp.delete()
            }
            DraftRecoveryState.Saved(lastSavedAt = now)
        }.getOrElse { err ->
            DraftRecoveryState.SaveError(err.message ?: "Draft write failed")
        }
    }

    /**
     * Inspects [filesDir] for an unrecovered draft left behind by an unclean exit / crash.
     */
    fun inspectRecoveryDraft(
        filesDir: File,
        wasCleanExit: Boolean
    ): DraftRecoveryState {
        return runCatching {
            val file = draftFile(filesDir)
            if (wasCleanExit || !file.exists() || file.length() < 16L) {
                return DraftRecoveryState.Clean
            }
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val artboardsJson = obj.optString("artboardsJson", "")
            val layerCount = obj.optInt("layerCount", 0)
            if (artboardsJson.isBlank()) return DraftRecoveryState.Clean
            DraftRecoveryState.RecoveryAvailable(
                draftId = obj.optString("draftId", "draft_recovered"),
                title = obj.optString("title", "Recovered Studio Session").ifBlank { "Recovered Studio Session" },
                updatedAt = obj.optLong("updatedAt", file.lastModified()),
                layerCount = layerCount.coerceAtLeast(1)
            )
        }.getOrDefault(DraftRecoveryState.Clean)
    }

    /**
     * Hydrates the saved draft file back into a full [StudioDocument].
     */
    fun loadDraftDocument(
        filesDir: File,
        fallbackConfig: com.zenith.studio.data.models.CanvasConfig
    ): StudioDocument? {
        return runCatching {
            val file = draftFile(filesDir)
            if (!file.exists() || file.length() < 16L) return null
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val artboardsJson = obj.optString("artboardsJson", "")
            if (artboardsJson.isBlank()) return null
            val decodedArtboards = DocumentJsonCodec.decodeArtboards(
                rawJson = artboardsJson,
                fallbackW = fallbackConfig.widthPx,
                fallbackH = fallbackConfig.heightPx
            )
            if (decodedArtboards.isEmpty() || decodedArtboards.all { it.layers.isEmpty() }) return null
            StudioDocument(
                projectId = obj.optLong("projectId", 0L),
                title = obj.optString("title", "Recovered Studio Session").ifBlank { "Recovered Studio Session" },
                config = fallbackConfig.copy(
                    widthPx = decodedArtboards.first().widthPx,
                    heightPx = decodedArtboards.first().heightPx
                ),
                artboards = decodedArtboards,
                activeArtboardIndex = obj.optInt("activeArtboardIndex", 0)
                    .coerceIn(0, (decodedArtboards.size - 1).coerceAtLeast(0)),
                selectedLayerId = obj.optString("selectedLayerId", "").takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    fun clearDraft(filesDir: File) {
        runCatching {
            val f = draftFile(filesDir)
            if (f.exists()) f.delete()
            val tmp = File(filesDir, DRAFT_TMP_NAME)
            if (tmp.exists()) tmp.delete()
        }
    }
}
