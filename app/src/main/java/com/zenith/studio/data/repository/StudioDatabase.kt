package com.zenith.studio.data.repository

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.Immutable
import com.zenith.studio.data.models.FontAssetItem
import com.zenith.studio.data.models.StudioFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class SavedProjectEntity(
    val id: Long = 0L,
    val title: String,
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int,
    val colorProfile: String,
    val layersJson: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
data class SavedElementEntity(
    val id: Long = 0L,
    val title: String,
    val category: String,
    val layerJson: String,
    val accentColorArgb: Long = 0xFF00E676,
    val createdAt: Long = System.currentTimeMillis()
)

interface StudioDao {
    fun observeProjects(): Flow<List<SavedProjectEntity>>
    suspend fun getProjectCount(): Int
    suspend fun upsertProject(project: SavedProjectEntity): Long
    suspend fun deleteProjectById(id: Long)
    suspend fun clearAllProjects()

    fun observeElements(): Flow<List<SavedElementEntity>>
    suspend fun getElementCount(): Int
    suspend fun upsertElement(element: SavedElementEntity): Long
    suspend fun deleteElementById(id: Long)
    suspend fun clearAllElements()

    fun observeCustomFonts(): Flow<List<FontAssetItem>>
    suspend fun getAllCustomFontsOnce(): List<FontAssetItem>
    suspend fun upsertCustomFont(font: FontAssetItem)
    suspend fun upsertCustomFonts(fonts: List<FontAssetItem>)
    suspend fun deleteCustomFontById(id: String)
}

class StudioDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "zenith_studio_v2.db", null, 3),
    StudioDao {

    private val projectsFlow = MutableStateFlow<List<SavedProjectEntity>>(emptyList())
    private val elementsFlow = MutableStateFlow<List<SavedElementEntity>>(emptyList())
    private val customFontsFlow = MutableStateFlow<List<FontAssetItem>>(emptyList())
    @Volatile
    private var isInitialHydrated = false

    init {
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            ensureHydratedAsync()
        }
    }

    fun studioDao(): StudioDao = this

    suspend fun ensureHydratedAsync() = withContext(Dispatchers.IO) {
        if (!isInitialHydrated) {
            synchronized(this@StudioDatabase) {
                if (!isInitialHydrated) {
                    refreshFlowsSync()
                    isInitialHydrated = true
                }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        ensureSchemaTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Non-destructive migration: preserve existing saved_projects and saved_elements
        ensureSchemaTables(db)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        ensureSchemaTables(db)
    }

    private fun ensureSchemaTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_projects (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                widthPx INTEGER NOT NULL,
                heightPx INTEGER NOT NULL,
                dpi INTEGER NOT NULL,
                colorProfile TEXT NOT NULL,
                layersJson TEXT NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_elements (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                category TEXT NOT NULL,
                layerJson TEXT NOT NULL,
                accentColorArgb INTEGER NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS custom_fonts (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                filePath TEXT NOT NULL,
                category TEXT NOT NULL,
                mappedFamily TEXT NOT NULL,
                isFavorite INTEGER NOT NULL DEFAULT 0,
                addedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_custom_fonts_category ON custom_fonts(category)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_custom_fonts_name ON custom_fonts(name)")
    }

    private fun refreshFlowsSync() {
        runCatching {
            val db = readableDatabase
            val pList = mutableListOf<SavedProjectEntity>()
            db.rawQuery("SELECT id, title, widthPx, heightPx, dpi, colorProfile, layersJson, updatedAt FROM saved_projects ORDER BY updatedAt DESC", null).use { c ->
                while (c.moveToNext()) {
                    pList.add(
                        SavedProjectEntity(
                            id = c.getLong(0),
                            title = c.getString(1),
                            widthPx = c.getInt(2),
                            heightPx = c.getInt(3),
                            dpi = c.getInt(4),
                            colorProfile = c.getString(5),
                            layersJson = c.getString(6),
                            updatedAt = c.getLong(7)
                        )
                    )
                }
            }
            projectsFlow.value = pList

            val eList = mutableListOf<SavedElementEntity>()
            db.rawQuery("SELECT id, title, category, layerJson, accentColorArgb, createdAt FROM saved_elements ORDER BY createdAt DESC", null).use { c ->
                while (c.moveToNext()) {
                    eList.add(
                        SavedElementEntity(
                            id = c.getLong(0),
                            title = c.getString(1),
                            category = c.getString(2),
                            layerJson = c.getString(3),
                            accentColorArgb = c.getLong(4),
                            createdAt = c.getLong(5)
                        )
                    )
                }
            }
            elementsFlow.value = eList

            val fList = mutableListOf<FontAssetItem>()
            db.rawQuery("SELECT id, name, filePath, category, mappedFamily FROM custom_fonts ORDER BY name COLLATE NOCASE ASC", null).use { c ->
                while (c.moveToNext()) {
                    val rawFam = c.getString(4)
                    val mapped = StudioFontFamily.entries.firstOrNull { it.name == rawFam } ?: StudioFontFamily.CLEAN_SANS
                    val filePath = c.getString(2).takeIf { it.isNotBlank() }
                    fList.add(
                        FontAssetItem(
                            id = c.getString(0),
                            name = c.getString(1),
                            category = c.getString(3),
                            mappedStudioFamily = mapped,
                            isSystem = false,
                            isImported = true,
                            customFilePath = filePath
                        )
                    )
                }
            }
            customFontsFlow.value = fList
        }
    }

    override fun observeProjects(): Flow<List<SavedProjectEntity>> = projectsFlow.asStateFlow()

    override suspend fun getProjectCount(): Int = withContext(Dispatchers.IO) {
        projectsFlow.value.size
    }

    override suspend fun upsertProject(project: SavedProjectEntity): Long = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            if (project.id > 0L) put("id", project.id)
            put("title", project.title)
            put("widthPx", project.widthPx)
            put("heightPx", project.heightPx)
            put("dpi", project.dpi)
            put("colorProfile", project.colorProfile)
            put("layersJson", project.layersJson)
            put("updatedAt", project.updatedAt)
        }
        val rowId = writableDatabase.insertWithOnConflict("saved_projects", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        refreshFlowsSync()
        rowId
    }

    override suspend fun deleteProjectById(id: Long) = withContext(Dispatchers.IO) {
        writableDatabase.delete("saved_projects", "id = ?", arrayOf(id.toString()))
        refreshFlowsSync()
    }

    override suspend fun clearAllProjects() = withContext(Dispatchers.IO) {
        writableDatabase.delete("saved_projects", null, null)
        refreshFlowsSync()
    }

    override fun observeElements(): Flow<List<SavedElementEntity>> = elementsFlow.asStateFlow()

    override suspend fun getElementCount(): Int = withContext(Dispatchers.IO) {
        elementsFlow.value.size
    }

    override suspend fun upsertElement(element: SavedElementEntity): Long = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            if (element.id > 0L) put("id", element.id)
            put("title", element.title)
            put("category", element.category)
            put("layerJson", element.layerJson)
            put("accentColorArgb", element.accentColorArgb)
            put("createdAt", element.createdAt)
        }
        val rowId = writableDatabase.insertWithOnConflict("saved_elements", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        refreshFlowsSync()
        rowId
    }

    override suspend fun deleteElementById(id: Long) = withContext(Dispatchers.IO) {
        writableDatabase.delete("saved_elements", "id = ?", arrayOf(id.toString()))
        refreshFlowsSync()
    }

    override suspend fun clearAllElements() = withContext(Dispatchers.IO) {
        writableDatabase.delete("saved_elements", null, null)
        refreshFlowsSync()
    }

    override fun observeCustomFonts(): Flow<List<FontAssetItem>> = customFontsFlow.asStateFlow()

    override suspend fun getAllCustomFontsOnce(): List<FontAssetItem> = withContext(Dispatchers.IO) {
        ensureHydratedAsync()
        customFontsFlow.value
    }

    override suspend fun upsertCustomFont(font: FontAssetItem) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("id", font.id)
            put("name", font.name)
            put("filePath", font.customFilePath.orEmpty())
            put("category", font.category)
            put("mappedFamily", font.mappedStudioFamily.name)
            put("addedAt", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("custom_fonts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        refreshFlowsSync()
    }

    override suspend fun upsertCustomFonts(fonts: List<FontAssetItem>) = withContext(Dispatchers.IO) {
        if (fonts.isEmpty()) return@withContext
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            for (font in fonts) {
                val cv = ContentValues().apply {
                    put("id", font.id)
                    put("name", font.name)
                    put("filePath", font.customFilePath.orEmpty())
                    put("category", font.category)
                    put("mappedFamily", font.mappedStudioFamily.name)
                    put("addedAt", now)
                }
                db.insertWithOnConflict("custom_fonts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refreshFlowsSync()
    }

    override suspend fun deleteCustomFontById(id: String) = withContext(Dispatchers.IO) {
        writableDatabase.delete("custom_fonts", "id = ?", arrayOf(id))
        refreshFlowsSync()
    }

    companion object {
        @Volatile
        private var INSTANCE: StudioDatabase? = null

        fun getInstance(context: Context): StudioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: StudioDatabase(context).also { INSTANCE = it }
            }
        }
    }
}
