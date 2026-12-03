package com.zenithstudio.home

import android.content.Context
import androidx.compose.runtime.Immutable
import com.zenith.studio.data.repository.SavedElementEntity
import com.zenith.studio.data.repository.SavedProjectEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lightweight project metadata summary cached in `projects_index.json`
 * so switching Home tabs never blocks the UI thread on full JSON/SQLite blobs.
 */
@Immutable
data class ProjectMetadataSummary(
    val id: Long,
    val title: String,
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int,
    val colorProfile: String,
    val updatedAt: Long
)

object ProjectsCacheStore {

    private const val INDEX_FILE_NAME = "projects_index.json"

    private val _cachedSummaries = MutableStateFlow<List<ProjectMetadataSummary>>(emptyList())
    val cachedSummaries: StateFlow<List<ProjectMetadataSummary>> = _cachedSummaries.asStateFlow()

    private val _cachedProjects = MutableStateFlow<List<SavedProjectEntity>>(emptyList())
    val cachedProjects: StateFlow<List<SavedProjectEntity>> = _cachedProjects.asStateFlow()

    private val _cachedElements = MutableStateFlow<List<SavedElementEntity>>(emptyList())
    val cachedElements: StateFlow<List<SavedElementEntity>> = _cachedElements.asStateFlow()

    @Volatile
    private var isWarm = false

    fun warmUpAsync(context: Context, scope: CoroutineScope) {
        if (isWarm) return
        scope.launch(Dispatchers.IO) {
            loadIndexFromDisk(context)
            isWarm = true
        }
    }

    fun updateProjectsSnapshot(
        context: Context?,
        projects: List<SavedProjectEntity>,
        scope: CoroutineScope
    ) {
        _cachedProjects.value = projects
        val summaries = projects.map {
            ProjectMetadataSummary(
                id = it.id,
                title = it.title,
                widthPx = it.widthPx,
                heightPx = it.heightPx,
                dpi = it.dpi,
                colorProfile = it.colorProfile,
                updatedAt = it.updatedAt
            )
        }
        _cachedSummaries.value = summaries
        isWarm = true
        if (context != null) {
            scope.launch(Dispatchers.IO) {
                writeIndexToDisk(context, summaries)
            }
        }
    }

    fun updateElementsSnapshot(elements: List<SavedElementEntity>) {
        _cachedElements.value = elements
    }

    suspend fun loadIndexFromDisk(context: Context): List<ProjectMetadataSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(context.filesDir, INDEX_FILE_NAME)
            if (!file.exists() || !file.canRead()) return@withContext emptyList()
            val raw = file.readText()
            val arr = JSONArray(raw)
            val list = ArrayList<ProjectMetadataSummary>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    ProjectMetadataSummary(
                        id = obj.optLong("id", 0L),
                        title = obj.optString("title", "Untitled Design"),
                        widthPx = obj.optInt("widthPx", 1080),
                        heightPx = obj.optInt("heightPx", 1350),
                        dpi = obj.optInt("dpi", 300),
                        colorProfile = obj.optString("colorProfile", "RGB"),
                        updatedAt = obj.optLong("updatedAt", 0L)
                    )
                )
            }
            _cachedSummaries.value = list
            list
        }.getOrDefault(emptyList())
    }

    private fun writeIndexToDisk(context: Context, summaries: List<ProjectMetadataSummary>) {
        runCatching {
            val arr = JSONArray()
            summaries.forEach { item ->
                val obj = JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("widthPx", item.widthPx)
                    put("heightPx", item.heightPx)
                    put("dpi", item.dpi)
                    put("colorProfile", item.colorProfile)
                    put("updatedAt", item.updatedAt)
                }
                arr.put(obj)
            }
            val file = File(context.filesDir, INDEX_FILE_NAME)
            file.writeText(arr.toString())
        }
    }
}
