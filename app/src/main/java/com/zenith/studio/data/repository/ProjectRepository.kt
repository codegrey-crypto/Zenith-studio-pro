package com.zenith.studio.data.repository

import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.ColorProfile
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.StudioDocument
import kotlinx.coroutines.flow.Flow

class ProjectRepository(private val dao: StudioDao) {
    val projectsFlow: Flow<List<SavedProjectEntity>> = dao.observeProjects()
    val elementsFlow: Flow<List<SavedElementEntity>> = dao.observeElements()

    suspend fun saveDocument(doc: StudioDocument): Long {
        val artboard = doc.activeArtboard
        val fullJson = com.zenith.studio.domain.serialization.ZenithProjectSerializer.toZenithJson(doc)
        val entity = SavedProjectEntity(
            id = doc.projectId,
            title = doc.title,
            widthPx = artboard.widthPx,
            heightPx = artboard.heightPx,
            dpi = doc.config.activeDpi,
            colorProfile = doc.config.colorProfile.name,
            layersJson = fullJson,
            updatedAt = System.currentTimeMillis()
        )
        return dao.upsertProject(entity)
    }

    suspend fun renameProject(project: SavedProjectEntity, newTitle: String) {
        dao.upsertProject(
            project.copy(
                title = newTitle.ifBlank { project.title },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteProject(id: Long) {
        dao.deleteProjectById(id)
    }

    suspend fun clearAllProjects() {
        dao.clearAllProjects()
    }

    suspend fun saveLayerAsElement(layer: LayerModel) {
        dao.upsertElement(
            SavedElementEntity(
                title = layer.name,
                category = layer.kind.name,
                layerJson = DocumentJsonCodec.encodeLayers(listOf(layer)),
                accentColorArgb = layer.fill.solidColorArgb
            )
        )
    }

    suspend fun deleteElement(id: Long) {
        dao.deleteElementById(id)
    }

    suspend fun clearAllElements() {
        dao.clearAllElements()
    }

    fun entityToDocument(entity: SavedProjectEntity): StudioDocument {
        val profile = runCatching { ColorProfile.valueOf(entity.colorProfile) }.getOrDefault(ColorProfile.RGB)
        val fallbackDoc = StudioDocument(
            projectId = entity.id,
            title = entity.title,
            config = CanvasConfig(
                widthPx = entity.widthPx,
                heightPx = entity.heightPx,
                customDpi = entity.dpi,
                colorProfile = profile
            )
        )
        val trimmed = entity.layersJson.trim()
        if (trimmed.startsWith("{")) {
            val parsed = com.zenith.studio.domain.serialization.ZenithProjectParser.parseZenithJson(trimmed, fallbackDoc)
            if (parsed != null) {
                return parsed.copy(projectId = entity.id, title = entity.title)
            }
        }
        val layers = DocumentJsonCodec.decodeLayers(entity.layersJson)
        return fallbackDoc.copy(
            artboards = listOf(
                ArtboardModel(
                    id = "artboard_1",
                    name = "ARTBOARD 1",
                    widthPx = entity.widthPx,
                    heightPx = entity.heightPx,
                    layers = layers
                )
            ),
            activeArtboardIndex = 0,
            selectedLayerId = layers.firstOrNull()?.id
        )
    }
}
