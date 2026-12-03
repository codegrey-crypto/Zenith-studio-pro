package com.zenith.studio.presentation.workspace

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ui.theme.StudioThemeManager
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.ViewportTransform
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.data.repository.ProjectRepository
import com.zenith.studio.data.repository.StudioDatabase
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.domain.rendering.ExportFormat
import com.zenith.studio.domain.rendering.ExportManager
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.domain.rendering.ProjectThumbnailManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class WorkspaceViewModel(application: Application) : AndroidViewModel(application) {

    private val studioDao = StudioDatabase.getInstance(application).studioDao()
    private val repository = ProjectRepository(studioDao)
    private val undoHistoryStore = com.zenith.studio.engine.UndoDeltaHistoryStore(
        maxDepthProvider = ::maxUndoDepth
    )
    private var pendingGestureBeforeDoc: StudioDocument? = null

    private var interactionDebounceJob: Job? = null
    private var autoSaveJob: Job? = null
    private var fastDraftSaveJob: Job? = null
    private var lastRetryablePipelineAction: (() -> Unit)? = null
    private val nonCancellableSaveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(WorkspaceUiState())
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    private val themePrefs = application.getSharedPreferences("zenith_studio_theme_prefs", android.content.Context.MODE_PRIVATE)

    private val crashRecoveryFile: File
        get() = com.zenith.studio.data.repository.CrashSafeDraftManager.draftFile(getApplication<Application>().filesDir)

    private var hasRunStartupGarbageCollection = false

    private fun writeCrashRecoverySnapshot(doc: StudioDocument, isInWorkspace: Boolean) {
        val app = getApplication<Application>()
        val result = com.zenith.studio.data.repository.CrashSafeDraftManager.writeAtomicDraft(
            filesDir = app.filesDir,
            doc = doc,
            isInWorkspace = isInWorkspace
        )
        if (result is com.zenith.studio.data.repository.DraftRecoveryState.Saved) {
            com.zenith.studio.data.repository.CrashSafeDraftManager.markWorkspaceSessionActive(app)
        }
    }

    private fun tryRestoreCrashRecoverySnapshotOnBoot() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val wasClean = com.zenith.studio.data.repository.CrashSafeDraftManager.wasLastExitClean(app)
                val recovery = com.zenith.studio.data.repository.CrashSafeDraftManager.inspectRecoveryDraft(
                    filesDir = app.filesDir,
                    wasCleanExit = wasClean
                )
                if (recovery is com.zenith.studio.data.repository.DraftRecoveryState.RecoveryAvailable) {
                    withContext(Dispatchers.Main) {
                        _uiState.update { cur ->
                            cur.copy(draftRecoveryState = recovery)
                        }
                    }
                }
            }
        }
    }

    init {
        AssetImportEngine.initializeMediaBlobStore(application)
        com.zenithstudio.home.ProjectsCacheStore.warmUpAsync(application, viewModelScope)
        tryRestoreCrashRecoverySnapshotOnBoot()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                com.zenithstudio.text.FontLibraryRepository.prewarmBundledTypefaces(application)
            }
            runCatching {
                com.zenith.studio.customfx.GoldMotionXmlParser.loadPersistedCustomEffects(application)
            }
        }

        val savedPresetId = themePrefs.getString("theme_preset_id", null)
        val savedPreset = com.example.ui.theme.StudioThemePreset.fromId(savedPresetId)
        val savedPrimary = if (themePrefs.contains("custom_primary_argb")) themePrefs.getLong("custom_primary_argb", 0L) else null
        val savedSecondary = if (themePrefs.contains("custom_secondary_argb")) themePrefs.getLong("custom_secondary_argb", 0L) else null
        val savedSurface = if (themePrefs.contains("custom_surface_argb")) themePrefs.getLong("custom_surface_argb", 0L) else null
        StudioThemeManager.applyTheme(savedPreset, savedPrimary, savedSecondary, savedSurface)

        val savedPanelHeightPct = themePrefs.getInt("bottom_panel_height_pct", 38).coerceIn(25, 65)
        val savedDockOnRight = themePrefs.getBoolean("tool_dock_on_right", false)
        val loadedStudioPrefs = com.zenith.studio.data.models.StudioPreferencesPersistence.load(themePrefs)
        AssetImportEngine.setBackgroundProxySizePx(loadedStudioPrefs.backgroundProxySizePx)
        StudioThemeManager.applyUiChromePreferences(loadedStudioPrefs)
        if (!loadedStudioPrefs.activeCustomUiFontPath.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                com.zenith.studio.domain.rendering.LazyFontTypefaceCache.loadAsync(loadedStudioPrefs.activeCustomUiFontPath)
                withContext(Dispatchers.Main) {
                    com.example.ui.theme.StudioTypographyManager.applyTypography(
                        preset = loadedStudioPrefs.uiFontPreset,
                        scale = loadedStudioPrefs.uiFontScale,
                        customFontPath = loadedStudioPrefs.activeCustomUiFontPath
                    )
                }
            }
        }
        com.example.ui.theme.StudioTypographyManager.applyTypography(
            preset = loadedStudioPrefs.uiFontPreset,
            scale = loadedStudioPrefs.uiFontScale,
            customFontPath = loadedStudioPrefs.activeCustomUiFontPath
        )

        val initialProfile = DevicePerformanceProfile.detectProfile(application)
        _uiState.update { state ->
            val syncedConfig = state.document.config.copy(
                gridColumns = loadedStudioPrefs.defaultGridColumns,
                gridRows = loadedStudioPrefs.defaultGridRows,
                gridVisualStyle = loadedStudioPrefs.gridVisualStyle,
                gridOpacityPct = loadedStudioPrefs.gridOpacityPct,
                snappingEnabled = loadedStudioPrefs.smartGuidesSnapping,
                magneticSnapThresholdPx = loadedStudioPrefs.snapTolerancePx.toFloat(),
                rulerEnabled = loadedStudioPrefs.showCanvasRulersAndBleed,
                angleSnapStepDegrees = loadedStudioPrefs.rotationSnapIncrement.stepDegrees
            )
            state.copy(
                isWelcomeModalOpen = true,
                dontShowWelcomeAgain = false,
                isToolDockOnRight = savedDockOnRight,
                bottomPanelHeightPct = savedPanelHeightPct,
                themePreset = savedPreset,
                customPrimaryColorArgb = savedPrimary,
                customSecondaryColorArgb = savedSecondary,
                customSurfaceColorArgb = savedSurface,
                studioPrefs = loadedStudioPrefs,
                document = state.document.copy(config = syncedConfig),
                dashboardConfig = state.dashboardConfig.copy(
                    unit = loadedStudioPrefs.rulerUnit.toMeasurementUnit()
                ),
                autoSaveOnExit = loadedStudioPrefs.autoSaveInterval != com.zenith.studio.data.models.AutoSaveIntervalOption.OFF,
                isLowRamMode = initialProfile.isLowRamModeActive,
                performanceSnapshot = initialProfile
            )
        }

        viewModelScope.launch {
            DevicePerformanceProfile.currentSnapshot.collect { snapshot ->
                _uiState.update { state ->
                    state.copy(
                        isLowRamMode = snapshot.isLowRamModeActive,
                        performanceSnapshot = snapshot
                    )
                }
            }
        }

        viewModelScope.launch {
            repository.projectsFlow.collect { projects ->
                _uiState.update { it.copy(savedProjects = projects) }
                com.zenithstudio.home.ProjectsCacheStore.updateProjectsSnapshot(application, projects, viewModelScope)
                if (!hasRunStartupGarbageCollection) {
                    hasRunStartupGarbageCollection = true
                    viewModelScope.launch(Dispatchers.IO) {
                        delay(1500L)
                        val payloads = buildList {
                            projects.forEach { add(it.layersJson) }
                            _uiState.value.savedElements.forEach { add(it.layerJson) }
                            add(DocumentJsonCodec.encodeArtboards(_uiState.value.document.artboards))
                            if (crashRecoveryFile.exists()) {
                                runCatching { add(crashRecoveryFile.readText()) }
                            }
                        }
                        AssetImportEngine.collectOrphanedBlobsGarbage(
                            context = application,
                            activeJsonPayloads = payloads,
                            forceAggressiveCacheTrim = false
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            repository.elementsFlow.collect { elements ->
                _uiState.update { it.copy(savedElements = elements) }
            }
        }
        viewModelScope.launch {
            studioDao.observeCustomFonts().collect { dbFonts ->
                val currentPrefs = _uiState.value.studioPrefs
                val activeCustomId = currentPrefs.activeCustomUiFontId
                val matchedCustomFont = if (activeCustomId != null) {
                    dbFonts.firstOrNull { it.id == activeCustomId }
                } else null
                val activeCustomPath = matchedCustomFont?.customFilePath ?: currentPrefs.activeCustomUiFontPath
                if (currentPrefs.uiFontPreset == com.zenith.studio.data.models.UiFontPreset.CUSTOM && !activeCustomPath.isNullOrBlank()) {
                    withContext(Dispatchers.IO) {
                        com.zenith.studio.domain.rendering.LazyFontTypefaceCache.loadAsync(activeCustomPath)
                    }
                }
                _uiState.update { state ->
                    val merged = (dbFonts + state.importedFonts).distinctBy { f -> f.customFilePath ?: f.id }
                    val stateActiveId = state.studioPrefs.activeCustomUiFontId
                    val matched = if (stateActiveId != null) merged.firstOrNull { it.id == stateActiveId } else null
                    val nextPrefs = if (matched != null && matched.customFilePath != state.studioPrefs.activeCustomUiFontPath) {
                        state.studioPrefs.copy(activeCustomUiFontPath = matched.customFilePath)
                    } else {
                        state.studioPrefs
                    }
                    if (nextPrefs.uiFontPreset == com.zenith.studio.data.models.UiFontPreset.CUSTOM && !nextPrefs.activeCustomUiFontPath.isNullOrBlank()) {
                        com.example.ui.theme.StudioTypographyManager.applyTypography(
                            preset = nextPrefs.uiFontPreset,
                            scale = nextPrefs.uiFontScale,
                            customFontPath = nextPrefs.activeCustomUiFontPath
                        )
                    }
                    state.copy(
                        importedFonts = merged,
                        scannedSystemFontCount = merged.size,
                        studioPrefs = nextPrefs
                    )
                }
            }
        }
    }

    private fun maxUndoDepth(): Int {
        return if (_uiState.value.isLowRamMode) {
            DevicePerformanceProfile.LOW_END_MAX_UNDO_STEPS.coerceAtMost(25)
        } else {
            _uiState.value.studioPrefs.maxUndoHistorySteps.coerceIn(15, 35)
        }
    }

    private fun pushUndoTransition(before: StudioDocument, after: StudioDocument) {
        undoHistoryStore.recordTransition(before, after)
    }

    private fun disposeActiveProjectResources(nextProjectId: Long) {
        val currentProjectKey = com.zenith.studio.engine.ResourceDisposalRegistry.getActiveProjectId()
        com.zenith.studio.engine.ResourceDisposalRegistry.disposeByProject(currentProjectKey)
        com.zenith.studio.engine.LayerCacheManager.disposeAll()
        com.zenith.studio.engine.ResourceDisposalRegistry.setActiveProjectId("project_$nextProjectId")
    }

    private fun scheduleDebouncedAutoSave() {
        // 1. Ultra-fast (350ms) crash-safe atomic draft write so rapid multi-layer edits
        // (e.g. adding 3 layers quickly before an OS kill) are NEVER truncated to 1 layer!
        fastDraftSaveJob?.cancel()
        fastDraftSaveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(350L)
            val snap = _uiState.value
            if (snap.isInWorkspace && snap.document.artboards.any { it.layers.isNotEmpty() }) {
                writeCrashRecoverySnapshot(snap.document, true)
            }
        }

        // 2. Full SQLite + thumbnail persistence (1000ms debounce) — always updates Previous Projects
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(1000L)
            val snapshotState = _uiState.value
            val rawDoc = snapshotState.document
            val startedAt = System.currentTimeMillis()
            if (snapshotState.isInWorkspace && rawDoc.artboards.any { it.layers.isNotEmpty() }) {
                _uiState.update {
                    it.copy(
                        draftRecoveryState = com.zenith.studio.data.repository.DraftRecoveryState.Saving(startedAt)
                    )
                }
            }
            writeCrashRecoverySnapshot(rawDoc, snapshotState.isInWorkspace)
            if (rawDoc.projectId == 0L && !snapshotState.isInWorkspace && rawDoc.artboards.all { it.layers.isEmpty() }) return@launch
            val doc = rawDoc.copy(
                referenceImageUris = if (snapshotState.referenceImageUris.isNotEmpty()) {
                    snapshotState.referenceImageUris
                } else {
                    rawDoc.referenceImageUris
                }
            )
            val savedId = repository.saveDocument(doc)
            val persistedDoc = if (doc.projectId != savedId) {
                _uiState.update { cur ->
                    if (cur.document.projectId == 0L) {
                        cur.copy(document = cur.document.copy(projectId = savedId))
                    } else cur
                }
                doc.copy(projectId = savedId)
            } else {
                doc
            }
            writeCrashRecoverySnapshot(persistedDoc, snapshotState.isInWorkspace)
            val finishedAt = System.currentTimeMillis()
            if (snapshotState.isInWorkspace) {
                _uiState.update {
                    it.copy(
                        draftRecoveryState = com.zenith.studio.data.repository.DraftRecoveryState.Saved(finishedAt)
                    )
                }
            }
            ProjectThumbnailManager.scheduleSupersedingThumbnail(getApplication(), persistedDoc)
            com.zenith.studio.domain.timelapse.TimeLapseRecorder.recordStepFromWorkspaceState(
                context = getApplication(),
                doc = persistedDoc,
                uiState = snapshotState
            )
        }
    }

    private fun flushAutoSaveImmediateNonCancellable(markCleanExitAfterSave: Boolean = false) {
        fastDraftSaveJob?.cancel()
        autoSaveJob?.cancel()
        val snapshotState = _uiState.value
        val rawDoc = snapshotState.document
        val app = getApplication<Application>()
        if (rawDoc.projectId == 0L && !snapshotState.isInWorkspace && rawDoc.artboards.all { it.layers.isEmpty() }) {
            if (markCleanExitAfterSave) {
                com.zenith.studio.data.repository.CrashSafeDraftManager.markCleanExit(app, clearDraftFile = true)
            }
            return
        }
        val doc = rawDoc.copy(
            referenceImageUris = if (snapshotState.referenceImageUris.isNotEmpty()) {
                snapshotState.referenceImageUris
            } else {
                rawDoc.referenceImageUris
            }
        )
        nonCancellableSaveScope.launch(NonCancellable) {
            runCatching {
                if (!markCleanExitAfterSave) {
                    writeCrashRecoverySnapshot(doc, snapshotState.isInWorkspace)
                }
                val savedId = repository.saveDocument(doc)
                val persistedDoc = if (doc.projectId != savedId) {
                    _uiState.update { cur ->
                        if (cur.document.projectId == 0L) {
                            cur.copy(document = cur.document.copy(projectId = savedId))
                        } else cur
                    }
                    doc.copy(projectId = savedId)
                } else {
                    doc
                }
                ProjectThumbnailManager.generateAndSaveThumbnail(app, persistedDoc)
                com.zenith.studio.domain.timelapse.TimeLapseRecorder.recordStepFromWorkspaceState(
                    context = app,
                    doc = persistedDoc,
                    uiState = snapshotState
                )
                if (markCleanExitAfterSave) {
                    // Only clear crash-recovery draft AFTER durable SQLite & thumbnail save succeeds!
                    com.zenith.studio.data.repository.CrashSafeDraftManager.markCleanExit(app, clearDraftFile = true)
                } else {
                    writeCrashRecoverySnapshot(persistedDoc, snapshotState.isInWorkspace)
                }
            }
        }
    }

    private fun resolveSelectedLayerIds(state: WorkspaceUiState): Set<String> {
        val primary = state.document.selectedLayerId
        return if (primary.isNullOrBlank()) {
            state.multiSelectedLayerIds
        } else {
            state.multiSelectedLayerIds + primary
        }
    }

    private fun commitDoc(nextDoc: StudioDocument, recordUndo: Boolean = true) {
        if (!recordUndo) {
            interactionDebounceJob?.cancel()
            interactionDebounceJob = viewModelScope.launch {
                delay(150L)
                _uiState.update { cur ->
                    AssetImportEngine.updateCanvasInteractionState(
                        isUserDragging = false,
                        isScaling = false,
                        isScrubbingSlider = false,
                        selectedLayerIds = resolveSelectedLayerIds(cur)
                    )
                    cur.copy(
                        isInteracting = false,
                        isUserInteracting = false,
                        isUserDragging = false,
                        isScaling = false,
                        isScrubbingSlider = false
                    )
                }
            }
        }
        _uiState.update { state ->
            if (recordUndo) {
                val baselineBefore = pendingGestureBeforeDoc ?: state.document
                pendingGestureBeforeDoc = null
                pushUndoTransition(baselineBefore, nextDoc)
            }
            val nextSelectedIds = if (nextDoc.selectedLayerId.isNullOrBlank()) {
                state.multiSelectedLayerIds
            } else {
                state.multiSelectedLayerIds + nextDoc.selectedLayerId
            }
            val nextDragging = if (!recordUndo) state.isUserDragging else state.isUserDragging
            val nextScaling = if (!recordUndo) state.isScaling else state.isScaling
            val nextScrubbing = if (!recordUndo && !state.isUserDragging && !state.isScaling) true else state.isScrubbingSlider
            AssetImportEngine.syncActiveArtboardImageQualityModes(
                layers = nextDoc.activeArtboard.layers,
                selectedLayerIds = nextSelectedIds
            )
            com.zenith.studio.engine.MemoryPressureCoordinator.updateVisibleLayerIds(
                nextDoc.activeArtboard.layers.filter { it.visible }.map { it.id }.toSet()
            )
            if (!recordUndo) {
                AssetImportEngine.updateCanvasInteractionState(
                    isUserDragging = nextDragging,
                    isScaling = nextScaling,
                    isScrubbingSlider = nextScrubbing,
                    selectedLayerIds = nextSelectedIds
                )
            }
            state.copy(
                document = nextDoc,
                isInteracting = if (!recordUndo) true else state.isInteracting,
                isUserInteracting = if (!recordUndo) true else state.isUserInteracting,
                isScrubbingSlider = nextScrubbing,
                sliderChangeCounter = if (!recordUndo) state.sliderChangeCounter + 1 else state.sliderChangeCounter,
                canUndo = undoHistoryStore.canUndo,
                canRedo = undoHistoryStore.canRedo
            )
        }
        scheduleDebouncedAutoSave()
    }

    fun onIntent(intent: WorkspaceIntent) {
        val s = _uiState.value
        when (intent) {
            is WorkspaceIntent.FlushAutoSaveOnLifecyclePause -> {
                flushAutoSaveImmediateNonCancellable()
                com.zenith.studio.engine.MemoryPressureCoordinator.onVisibilityChanged(isVisible = false)
                LayerBitmapCacheManager.trimToLowMemoryBudget()
                com.zenith.studio.effects.memory.TexturePool.trimMemory()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
            }
            is WorkspaceIntent.RestoreCrashedDraft -> {
                viewModelScope.launch(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val cfg = _uiState.value.document.config
                    val recovered = com.zenith.studio.data.repository.CrashSafeDraftManager.loadDraftDocument(
                        filesDir = app.filesDir,
                        fallbackConfig = cfg
                    )
                    if (recovered != null) {
                        val savedId = repository.saveDocument(recovered)
                        val persisted = recovered.copy(projectId = savedId)
                        ProjectThumbnailManager.generateAndSaveThumbnail(app, persisted)
                        com.zenith.studio.data.repository.CrashSafeDraftManager.markWorkspaceSessionActive(app)
                        withContext(Dispatchers.Main) {
                            undoHistoryStore.clear()
                            pendingGestureBeforeDoc = null
                            disposeActiveProjectResources(savedId)
                            LayerBitmapCacheManager.clearAllCaches()
                            com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                            _uiState.update { cur ->
                                cur.copy(
                                    isInWorkspace = true,
                                    document = persisted,
                                    viewport = ViewportTransform(),
                                    activeBottomSheet = BottomInspectorSheet.NONE,
                                    inspectorViewState = InspectorViewState.Collapsed,
                                    draftRecoveryState = com.zenith.studio.data.repository.DraftRecoveryState.Clean,
                                    statusBannerMessage = "Restored session '${persisted.title}' (${persisted.artboards.sumOf { it.layers.size }} layers)"
                                )
                            }
                        }
                    } else {
                        com.zenith.studio.data.repository.CrashSafeDraftManager.markCleanExit(app, clearDraftFile = true)
                        withContext(Dispatchers.Main) {
                            _uiState.update {
                                it.copy(
                                    draftRecoveryState = com.zenith.studio.data.repository.DraftRecoveryState.Clean,
                                    statusBannerMessage = "No recoverable session draft found"
                                )
                            }
                        }
                    }
                }
            }
            is WorkspaceIntent.DismissCrashedDraft -> {
                com.zenith.studio.data.repository.CrashSafeDraftManager.markCleanExit(
                    getApplication(),
                    clearDraftFile = true
                )
                _uiState.update {
                    it.copy(draftRecoveryState = com.zenith.studio.data.repository.DraftRecoveryState.Clean)
                }
            }
            is WorkspaceIntent.OpenInspectorHub -> {
                _uiState.update {
                    it.copy(
                        inspectorViewState = InspectorViewState.Hub(page = intent.page.coerceIn(0, 1)),
                        activeBottomSheet = BottomInspectorSheet.NONE
                    )
                }
            }
            is WorkspaceIntent.OpenInspectorPanel -> {
                _uiState.update {
                    it.copy(
                        inspectorViewState = if (intent.sheet == BottomInspectorSheet.NONE) {
                            InspectorViewState.Collapsed
                        } else if (intent.sheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET) {
                            InspectorViewState.Collapsed
                        } else {
                            InspectorViewState.Panel(sheet = intent.sheet, subTab = intent.subTab)
                        },
                        activeBottomSheet = intent.sheet,
                        activeTool = if (intent.sheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET) {
                            StudioTool.SHAPE_BUILDER
                        } else {
                            it.activeTool
                        }
                    )
                }
            }
            is WorkspaceIntent.BackToInspectorHub -> {
                _uiState.update {
                    it.copy(
                        inspectorViewState = InspectorViewState.Hub(page = 0),
                        activeBottomSheet = BottomInspectorSheet.NONE,
                        activeTool = if (it.activeTool == StudioTool.SHAPE_BUILDER) StudioTool.SELECT else it.activeTool,
                        isShapeBuilderFloating = false,
                        shapeBuilderSwipePoints = emptyList(),
                        shapeBuilderHoveredFaceIds = emptySet(),
                        blendPickerState = com.zenith.studio.effects.blending.BlendPickerState.Closed
                    )
                }
            }
            is WorkspaceIntent.CollapseInspector -> {
                LayerBitmapCacheManager.trimToLowMemoryBudget()
                _uiState.update {
                    it.copy(
                        inspectorViewState = InspectorViewState.Collapsed,
                        activeBottomSheet = BottomInspectorSheet.NONE,
                        activeTool = if (it.activeTool == StudioTool.SHAPE_BUILDER) StudioTool.SELECT else it.activeTool,
                        isShapeBuilderFloating = false,
                        shapeBuilderSwipePoints = emptyList(),
                        shapeBuilderHoveredFaceIds = emptySet(),
                        blendPickerState = com.zenith.studio.effects.blending.BlendPickerState.Closed
                    )
                }
            }
            is WorkspaceIntent.OpenLayersSheet -> {
                _uiState.update { cur ->
                    val existing = cur.layersSheetState as? LayersSheetState.Open
                    if (existing != null && existing.anchor == intent.anchor) {
                        cur.copy(
                            layersSheetState = LayersSheetState.Closed,
                            isLayerDrawerOpen = false
                        )
                    } else {
                        cur.copy(
                            layersSheetState = LayersSheetState.Open(anchor = intent.anchor),
                            isLayerDrawerOpen = true
                        )
                    }
                }
            }
            is WorkspaceIntent.CloseLayersSheet -> {
                _uiState.update {
                    it.copy(
                        layersSheetState = LayersSheetState.Closed,
                        isLayerDrawerOpen = false
                    )
                }
            }
            is WorkspaceIntent.SetOptimizationPopoverOpen -> {
                _uiState.update { it.copy(isOptimizationPopoverOpen = intent.open) }
            }
            is WorkspaceIntent.SetFullScreenColorWheelOpen -> {
                _uiState.update { it.copy(isFullScreenColorWheelOpen = intent.open) }
            }
            is WorkspaceIntent.SetCopyEffectsModalOpen -> {
                _uiState.update { it.copy(isCopyEffectsModalOpen = intent.open) }
            }
            is WorkspaceIntent.CopyLayerStyle -> {
                val src = s.document.activeArtboard.layers.firstOrNull { it.id == intent.layerId }
                if (src == null) {
                    _uiState.update { it.copy(statusBannerMessage = "Layer not found to copy style") }
                } else {
                    val copied = StyleClipboardEngine.copyLayerStyle(src)
                    _uiState.update {
                        it.copy(
                            styleClipboardState = copied,
                            statusBannerMessage = "Copied layer style from '${src.name}'"
                        )
                    }
                }
            }
            is WorkspaceIntent.PasteLayerStyle -> {
                val clip = s.styleClipboardState
                val targetLayer = s.document.activeArtboard.layers.firstOrNull { it.id == intent.targetLayerId }
                if (clip is StyleClipboardState.Empty || targetLayer == null) {
                    _uiState.update { it.copy(statusBannerMessage = "Nothing in style clipboard to paste") }
                } else {
                    val updated = StyleClipboardEngine.applyLayerStylePaste(targetLayer, clip, intent.target)
                    if (updated == null) {
                        _uiState.update { it.copy(statusBannerMessage = "Clipboard does not contain ${intent.target.label}") }
                    } else {
                        LayerBitmapCacheManager.invalidateLayer(targetLayer.id)
                        val nextDoc = WorkspaceReducer.updateActiveArtboard(s.document) { ab ->
                            ab.copy(layers = ab.layers.map { if (it.id == targetLayer.id) updated else it })
                        }
                        commitDoc(nextDoc, recordUndo = true)
                        _uiState.update {
                            it.copy(statusBannerMessage = "Applied ${intent.target.label} to '${targetLayer.name}'")
                        }
                    }
                }
            }
            is WorkspaceIntent.CopySelectedEffects -> {
                val src = s.document.activeArtboard.layers.firstOrNull { it.id == intent.layerId }
                val copied = src?.let { StyleClipboardEngine.copySelectedEffects(it, intent.selectedEffectIds) }
                if (copied == null) {
                    _uiState.update {
                        it.copy(
                            isCopyEffectsModalOpen = false,
                            statusBannerMessage = "Select at least one effect to copy"
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            styleClipboardState = copied,
                            isCopyEffectsModalOpen = false,
                            statusBannerMessage = "Copied ${copied.effects.size} effect(s) from '${src.name}'"
                        )
                    }
                }
            }
            is WorkspaceIntent.PasteCopiedEffects -> {
                val effectsToPaste = s.styleClipboardState.effectsList()
                val targetLayer = s.document.activeArtboard.layers.firstOrNull { it.id == intent.targetLayerId }
                if (effectsToPaste.isEmpty() || targetLayer == null) {
                    _uiState.update { it.copy(statusBannerMessage = "No copied effects available to paste") }
                } else {
                    val updated = StyleClipboardEngine.appendEffects(targetLayer, effectsToPaste)
                    LayerBitmapCacheManager.invalidateLayer(targetLayer.id)
                    val nextDoc = WorkspaceReducer.updateActiveArtboard(s.document) { ab ->
                        ab.copy(layers = ab.layers.map { if (it.id == targetLayer.id) updated else it })
                    }
                    commitDoc(nextDoc, recordUndo = true)
                    _uiState.update {
                        it.copy(statusBannerMessage = "Pasted ${effectsToPaste.size} effect(s) onto '${targetLayer.name}'")
                    }
                }
            }
            is WorkspaceIntent.SetInteracting -> {
                if (intent.interacting) {
                    interactionDebounceJob?.cancel()
                    val activeLayer = s.document.activeLayer
                    val hasHeavyEffects = activeLayer != null && (
                        activeLayer.fxStack.any { it.enabled } ||
                            activeLayer.borderShadows.any {
                                it.enabled && (it.dropShadowEnabled || it.innerShadowEnabled || it.bevelEnabled)
                            }
                        )
                    com.zenith.studio.effects.gpu.GraphicsBackendController.beginInteractionScrub(
                        hasHeavyEffects = hasHeavyEffects
                    )
                    val selectedIds = resolveSelectedLayerIds(s)
                    AssetImportEngine.updateCanvasInteractionState(
                        isUserDragging = intent.isDragging,
                        isScaling = intent.isScaling,
                        isScrubbingSlider = intent.isScrubbing,
                        selectedLayerIds = selectedIds
                    )
                    if (!s.isInteracting ||
                        !s.isUserInteracting ||
                        s.isUserDragging != intent.isDragging ||
                        s.isScaling != intent.isScaling ||
                        s.isScrubbingSlider != intent.isScrubbing
                    ) {
                        _uiState.update {
                            it.copy(
                                isInteracting = true,
                                isUserInteracting = true,
                                isUserDragging = intent.isDragging,
                                isScaling = intent.isScaling,
                                isScrubbingSlider = intent.isScrubbing
                            )
                        }
                    }
                } else {
                    interactionDebounceJob?.cancel()
                    if (s.activeSnapGuides.isNotEmpty()) {
                        _uiState.update { it.copy(activeSnapGuides = emptyList()) }
                    }
                    com.zenith.studio.effects.gpu.GraphicsBackendController.endInteractionScrub {
                        _uiState.update { cur ->
                            cur.copy(sliderChangeCounter = cur.sliderChangeCounter + 1)
                        }
                    }
                    interactionDebounceJob = viewModelScope.launch {
                        delay(150L)
                        _uiState.update { cur ->
                            AssetImportEngine.updateCanvasInteractionState(
                                isUserDragging = false,
                                isScaling = false,
                                isScrubbingSlider = false,
                                selectedLayerIds = resolveSelectedLayerIds(cur)
                            )
                            cur.copy(
                                isInteracting = false,
                                isUserInteracting = false,
                                isUserDragging = false,
                                isScaling = false,
                                isScrubbingSlider = false,
                                activeSnapGuides = emptyList()
                            )
                        }
                    }
                }
            }
            is WorkspaceIntent.SetBottomBarRetracted -> {
                _uiState.update {
                    it.copy(
                        isBottomBarRetracted = intent.retracted
                    )
                }
            }
            is WorkspaceIntent.UpdateActiveSnapGuides -> {
                if (s.activeSnapGuides != intent.guides) {
                    _uiState.update { it.copy(activeSnapGuides = intent.guides) }
                }
            }
            is WorkspaceIntent.RecordUndoSnapshot -> {
                _uiState.update { state ->
                    if (pendingGestureBeforeDoc == null) {
                        pendingGestureBeforeDoc = state.document
                    } else if (pendingGestureBeforeDoc != state.document) {
                        pushUndoTransition(pendingGestureBeforeDoc!!, state.document)
                        pendingGestureBeforeDoc = state.document
                    }
                    state.copy(
                        canUndo = undoHistoryStore.canUndo,
                        canRedo = undoHistoryStore.canRedo
                    )
                }
            }
            is WorkspaceIntent.Undo -> {
                val restoredDoc = undoHistoryStore.undo(s.document)
                if (restoredDoc != null) {
                    pendingGestureBeforeDoc = null
                    LayerBitmapCacheManager.clearAllCaches()
                    _uiState.update { cur ->
                        WorkspaceBrushAndBooleanDelegate.reconcileActiveToolAndSheetAfterDocumentRestore(
                            state = cur,
                            restoredDoc = restoredDoc
                        ).copy(
                            canUndo = undoHistoryStore.canUndo,
                            canRedo = undoHistoryStore.canRedo
                        )
                    }
                    scheduleDebouncedAutoSave()
                }
            }
            is WorkspaceIntent.Redo -> {
                val restoredDoc = undoHistoryStore.redo(s.document)
                if (restoredDoc != null) {
                    pendingGestureBeforeDoc = null
                    LayerBitmapCacheManager.clearAllCaches()
                    _uiState.update { cur ->
                        WorkspaceBrushAndBooleanDelegate.reconcileActiveToolAndSheetAfterDocumentRestore(
                            state = cur,
                            restoredDoc = restoredDoc
                        ).copy(
                            canUndo = undoHistoryStore.canUndo,
                            canRedo = undoHistoryStore.canRedo
                        )
                    }
                    scheduleDebouncedAutoSave()
                }
            }
            is WorkspaceIntent.SelectHomeTab -> _uiState.update { it.copy(activeHomeTab = intent.tab) }
            is WorkspaceIntent.SetWelcomeModalOpen -> _uiState.update {
                it.copy(isWelcomeModalOpen = intent.open, dontShowWelcomeAgain = intent.dontShowAgain ?: it.dontShowWelcomeAgain)
            }
            is WorkspaceIntent.UpdateCommunityLinks -> _uiState.update {
                it.copy(
                    youtubeTutorialsUrl = intent.youtube.ifBlank { it.youtubeTutorialsUrl },
                    whatsappCommunityUrl = intent.whatsapp.ifBlank { it.whatsappCommunityUrl },
                    freeAssetsUrl = intent.freeAssets.ifBlank { it.freeAssetsUrl },
                    statusBannerMessage = "Updated community & resource links"
                )
            }
            is WorkspaceIntent.SelectStudioTheme -> {
                val nextPri = if (intent.resetCustom) null else (intent.customPrimaryArgb ?: s.customPrimaryColorArgb)
                val nextSec = if (intent.resetCustom) null else (intent.customSecondaryArgb ?: s.customSecondaryColorArgb)
                val nextSurf = if (intent.resetCustom) null else (intent.customSurfaceArgb ?: s.customSurfaceColorArgb)
                StudioThemeManager.applyTheme(intent.preset, nextPri, nextSec, nextSurf)
                themePrefs.edit().apply {
                    putString("theme_preset_id", intent.preset.id)
                    if (nextPri != null) putLong("custom_primary_argb", nextPri) else remove("custom_primary_argb")
                    if (nextSec != null) putLong("custom_secondary_argb", nextSec) else remove("custom_secondary_argb")
                    if (nextSurf != null) putLong("custom_surface_argb", nextSurf) else remove("custom_surface_argb")
                }.apply()
                _uiState.update {
                    it.copy(
                        themePreset = intent.preset,
                        customPrimaryColorArgb = nextPri,
                        customSecondaryColorArgb = nextSec,
                        customSurfaceColorArgb = nextSurf
                    )
                }
            }
            is WorkspaceIntent.SelectCanvasPreset -> _uiState.update { WorkspaceReducer.applyPresetSelection(it, intent.presetId) }
            is WorkspaceIntent.SelectMeasurementUnit -> _uiState.update { it.copy(dashboardConfig = it.dashboardConfig.copy(unit = intent.unit)) }
            is WorkspaceIntent.UpdateCustomDimensions -> {
                val cfg = s.dashboardConfig
                val wVal = intent.widthText.toFloatOrNull()
                val hVal = intent.heightText.toFloatOrNull()
                val newW = if (wVal != null) CanvasConfig.unitValueToPx(wVal, cfg.unit, cfg.activeDpi) else cfg.widthPx
                val newH = if (hVal != null) CanvasConfig.unitValueToPx(hVal, cfg.unit, cfg.activeDpi) else cfg.heightPx
                _uiState.update { it.copy(dashboardConfig = cfg.copy(widthPx = newW, heightPx = newH, selectedPresetId = "custom")) }
            }
            is WorkspaceIntent.ToggleDashboardAspectRatioLock -> _uiState.update {
                it.copy(dashboardConfig = it.dashboardConfig.copy(lockAspectRatio = !it.dashboardConfig.lockAspectRatio))
            }
            is WorkspaceIntent.SelectDpiPreset -> _uiState.update {
                it.copy(dashboardConfig = it.dashboardConfig.copy(dpiPreset = intent.preset, customDpi = intent.customDpi))
            }
            is WorkspaceIntent.SelectColorProfile -> _uiState.update {
                it.copy(dashboardConfig = it.dashboardConfig.copy(colorProfile = intent.profile))
            }
            is WorkspaceIntent.ToggleLowRamMode -> {
                val nextLowRam = !s.isLowRamMode
                DevicePerformanceProfile.setLowRamModeManual(nextLowRam)
                if (nextLowRam) {
                    LayerBitmapCacheManager.trimToLowMemoryBudget()
                    AssetImportEngine.trimMemoryOnModalClose(isLowRamMode = true)
                    undoHistoryStore.trimToMaxDepth(DevicePerformanceProfile.LOW_END_MAX_UNDO_STEPS)
                }
                _uiState.update {
                    it.copy(
                        isLowRamMode = nextLowRam,
                        performanceSnapshot = DevicePerformanceProfile.currentSnapshot.value,
                        statusBannerMessage = if (nextLowRam) {
                            "Low-End Optimization Mode Enabled (0.5x Proxy • 20-Step Delta Undo • Solid Modals)"
                        } else {
                            "Standard Studio Performance Mode Restored"
                        }
                    )
                }
            }
            is WorkspaceIntent.ToggleHardwareShader -> _uiState.update { it.copy(isHardwareShaderEnabled = !it.isHardwareShaderEnabled) }
            is WorkspaceIntent.SetPreviewQualityMode -> {
                com.zenith.studio.effects.gpu.GraphicsBackendController.setPreviewQualityMode(intent.mode)
                LayerBitmapCacheManager.clearAllCaches()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                _uiState.update {
                    it.copy(
                        previewQualityMode = intent.mode,
                        sliderChangeCounter = it.sliderChangeCounter + 1,
                        statusBannerMessage = "Viewport preview quality set to ${intent.mode.label}"
                    )
                }
            }
            is WorkspaceIntent.RetryGraphicsBackend -> {
                com.zenith.studio.effects.gpu.GraphicsBackendController.retryBackend(getApplication())
                LayerBitmapCacheManager.clearAllCaches()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                _uiState.update {
                    it.copy(
                        sliderChangeCounter = it.sliderChangeCounter + 1,
                        statusBannerMessage = "Re-initializing GPU rendering backend..."
                    )
                }
            }
            is WorkspaceIntent.ToggleAutoSaveOnExit -> _uiState.update { it.copy(autoSaveOnExit = !it.autoSaveOnExit) }
            is WorkspaceIntent.UpdateBottomPanelHeightLimit -> {
                val clamped = intent.percent.coerceIn(25, 65)
                themePrefs.edit().putInt("bottom_panel_height_pct", clamped).apply()
                _uiState.update { it.copy(bottomPanelHeightPct = clamped) }
            }
            is WorkspaceIntent.RunDeepCleanCache -> {
                LayerBitmapCacheManager.clearAllCaches()
                AssetImportEngine.clearAllMemoryCaches()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                viewModelScope.launch(Dispatchers.IO) {
                    val cur = _uiState.value
                    val payloads = buildList {
                        cur.savedProjects.forEach { add(it.layersJson) }
                        cur.savedElements.forEach { add(it.layerJson) }
                        add(DocumentJsonCodec.encodeArtboards(cur.document.artboards))
                        if (crashRecoveryFile.exists()) {
                            runCatching { add(crashRecoveryFile.readText()) }
                        }
                    }
                    val (deletedFiles, freedBytes) = AssetImportEngine.collectOrphanedBlobsGarbage(
                        context = getApplication(),
                        activeJsonPayloads = payloads,
                        forceAggressiveCacheTrim = true
                    )
                    System.gc()
                    val freedMb = String.format(java.util.Locale.US, "%.1f", freedBytes / (1024.0 * 1024.0))
                    _uiState.update {
                        it.copy(
                            performanceSnapshot = DevicePerformanceProfile.currentSnapshot.value,
                            statusBannerMessage = "Deep Clean Complete: Freed $freedMb MB ($deletedFiles orphaned blobs) & cleared texture pools"
                        )
                    }
                }
            }
            is WorkspaceIntent.ScanDeviceSystemFonts -> {
                WorkspaceAsyncImportDelegate.scanSelectedFontFolders(viewModelScope, getApplication(), s, _uiState)
            }
            is WorkspaceIntent.ScanSelectedFontFolders -> {
                WorkspaceAsyncImportDelegate.scanSelectedFontFolders(viewModelScope, getApplication(), s, _uiState)
            }
            is WorkspaceIntent.ScanFontTreeUri -> {
                WorkspaceAsyncImportDelegate.scanFontTreeUri(viewModelScope, getApplication(), intent.treeUriString, _uiState)
            }
            is WorkspaceIntent.ImportMultipleFontUris -> {
                WorkspaceAsyncImportDelegate.importMultipleFontUris(viewModelScope, getApplication(), intent.uriStrings, _uiState, ::commitDoc)
            }
            is WorkspaceIntent.ImportFontFromWebDownload -> {
                WorkspaceAsyncImportDelegate.importFontFromWebDownload(viewModelScope, getApplication(), intent, _uiState, ::commitDoc)
            }
            is WorkspaceIntent.ImportFontFromUri -> {
                WorkspaceAsyncImportDelegate.importFontFromUri(viewModelScope, getApplication(), intent, _uiState, ::commitDoc)
            }
            is WorkspaceIntent.ClearAllProjects -> viewModelScope.launch {
                repository.clearAllProjects()
                _uiState.update { it.copy(statusBannerMessage = "Cleared all saved projects") }
            }
            is WorkspaceIntent.ClearAllElements -> viewModelScope.launch {
                repository.clearAllElements()
                _uiState.update { it.copy(statusBannerMessage = "Cleared all saved elements") }
            }
            is WorkspaceIntent.InitializeCreativeCanvas -> {
                val cfg = s.dashboardConfig
                val initialDoc = StudioDocument(
                    projectId = 0L,
                    title = "Design ${cfg.widthPx}x${cfg.heightPx}",
                    config = cfg,
                    artboards = listOf(ArtboardModel(id = "artboard_1", name = "ARTBOARD 1", widthPx = cfg.widthPx, heightPx = cfg.heightPx, layers = emptyList())),
                    selectedLayerId = null
                )
                undoHistoryStore.clear()
                pendingGestureBeforeDoc = null
                disposeActiveProjectResources(0L)
                com.zenith.studio.domain.moodboard.MoodboardManager.recycleMoodboardBitmaps(s.moodboards)
                LayerBitmapCacheManager.clearAllCaches()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                viewModelScope.launch {
                    val assignedId = repository.saveDocument(initialDoc)
                    com.zenith.studio.engine.ResourceDisposalRegistry.setActiveProjectId("project_$assignedId")
                    val savedInitialDoc = initialDoc.copy(projectId = assignedId)
                    ProjectThumbnailManager.generateAndSaveThumbnail(getApplication(), savedInitialDoc)
                    com.zenith.studio.data.repository.CrashSafeDraftManager.markWorkspaceSessionActive(getApplication())
                    _uiState.update {
                        it.copy(
                            isInWorkspace = true,
                            document = savedInitialDoc,
                            viewport = ViewportTransform(),
                            activeTool = StudioTool.MOVE,
                            activeBottomSheet = BottomInspectorSheet.NONE,
                            inspectorViewState = InspectorViewState.Collapsed,
                            isBottomBarRetracted = true,
                            activeSnapGuides = emptyList(),
                            referenceImageUris = emptyList(),
                            activeReferenceIndex = 0,
                            isReferencePanelOpen = false,
                            isNotesPanelOpen = false,
                            activeNoteIndex = 0,
                            moodboards = emptyList(),
                            activeMoodboardIndex = 0,
                            canUndo = false,
                            canRedo = false
                        )
                    }
                }
            }
            is WorkspaceIntent.ExitToDashboard -> {
                flushAutoSaveImmediateNonCancellable(markCleanExitAfterSave = true)
                undoHistoryStore.clear()
                pendingGestureBeforeDoc = null
                disposeActiveProjectResources(0L)
                com.zenith.studio.domain.moodboard.MoodboardManager.recycleMoodboardBitmaps(s.moodboards)
                LayerBitmapCacheManager.trimToLowMemoryBudget()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                _uiState.update {
                    it.copy(
                        isInWorkspace = false,
                        activeBottomSheet = BottomInspectorSheet.NONE,
                        inspectorViewState = InspectorViewState.Collapsed,
                        isBottomBarRetracted = true,
                        activeSnapGuides = emptyList(),
                        isLayerDrawerOpen = false,
                        moodboards = emptyList(),
                        activeMoodboardIndex = 0,
                        draftRecoveryState = com.zenith.studio.data.repository.DraftRecoveryState.Clean
                    )
                }
            }
            is WorkspaceIntent.OpenSavedProject -> {
                viewModelScope.launch {
                    val doc = withContext(Dispatchers.Default) {
                        repository.entityToDocument(intent.project)
                    }
                    undoHistoryStore.clear()
                    pendingGestureBeforeDoc = null
                    disposeActiveProjectResources(doc.projectId)
                    com.zenith.studio.domain.moodboard.MoodboardManager.recycleMoodboardBitmaps(s.moodboards)
                    LayerBitmapCacheManager.clearAllCaches()
                    com.zenith.studio.data.repository.CrashSafeDraftManager.markWorkspaceSessionActive(getApplication())
                    _uiState.update {
                        it.copy(
                            isInWorkspace = true,
                            document = doc,
                            viewport = ViewportTransform(),
                            activeBottomSheet = BottomInspectorSheet.NONE,
                            inspectorViewState = InspectorViewState.Collapsed,
                            isBottomBarRetracted = true,
                            activeSnapGuides = emptyList(),
                            referenceImageUris = doc.referenceImageUris,
                            activeReferenceIndex = 0,
                            isReferencePanelOpen = doc.referenceImageUris.isNotEmpty(),
                            activeNoteIndex = 0,
                            isNotesPanelOpen = doc.notes.any { n -> n.content.isNotBlank() },
                            moodboards = emptyList(),
                            activeMoodboardIndex = 0,
                            canUndo = false,
                            canRedo = false
                        )
                    }
                }
            }
            is WorkspaceIntent.DeleteSavedProject -> viewModelScope.launch {
                repository.deleteProject(intent.projectId)
                ProjectThumbnailManager.deleteThumbnail(getApplication(), intent.projectId)
                com.zenith.studio.domain.timelapse.TimeLapseRecorder.deleteProjectTimeLapse(getApplication(), intent.projectId)
            }
            is WorkspaceIntent.OpenTimeLapseForSavedProject -> viewModelScope.launch {
                val fullEntity = _uiState.value.savedProjects.firstOrNull { it.id == intent.project.id } ?: intent.project
                val doc = withContext(Dispatchers.Default) {
                    repository.entityToDocument(fullEntity)
                }
                _uiState.update {
                    it.copy(
                        activeTimeLapseProject = fullEntity,
                        activeTimeLapseDocument = doc
                    )
                }
            }
            is WorkspaceIntent.CloseTimeLapseModal -> {
                _uiState.update {
                    it.copy(
                        activeTimeLapseProject = null,
                        activeTimeLapseDocument = null
                    )
                }
            }
            is WorkspaceIntent.RenameSavedProject -> viewModelScope.launch { repository.renameProject(intent.project, intent.newName) }
            is WorkspaceIntent.QuickExportSavedProject -> viewModelScope.launch(Dispatchers.IO) {
                val doc = repository.entityToDocument(intent.project)
                val msg = ExportManager.exportDocument(getApplication(), doc, ExportFormat.PNG)
                _uiState.update { it.copy(statusBannerMessage = msg) }
            }
            is WorkspaceIntent.OpenExportDialogForSavedProject -> viewModelScope.launch {
                val doc = withContext(Dispatchers.Default) {
                    repository.entityToDocument(intent.project)
                }
                _uiState.update {
                    it.copy(
                        exportTargetDocumentOverride = doc,
                        exportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.Idle,
                        isExportDialogOpen = true
                    )
                }
            }
            is WorkspaceIntent.InsertSavedElement -> {
                viewModelScope.launch {
                    val layers = withContext(Dispatchers.Default) {
                        DocumentJsonCodec.decodeLayers(intent.element.layerJson)
                    }
                    if (layers.isNotEmpty()) {
                        val cloned = layers.first().copy(id = "elem_${UUID.randomUUID().toString().take(6)}")
                        commitDoc(WorkspaceReducer.updateActiveArtboard(_uiState.value.document) { ab -> ab.copy(layers = ab.layers + cloned) }.copy(selectedLayerId = cloned.id))
                        _uiState.update {
                            it.copy(
                                isInWorkspace = true,
                                isWebHubDialogOpen = false,
                                isImportDialogOpen = false,
                                statusBannerMessage = "Inserted '${cloned.name}'"
                            )
                        }
                    }
                }
            }
            is WorkspaceIntent.DeleteSavedElement -> viewModelScope.launch { repository.deleteElement(intent.elementId) }
            is WorkspaceIntent.SaveActiveLayerToElements -> {
                val active = s.document.activeLayer ?: return
                viewModelScope.launch {
                    repository.saveLayerAsElement(active)
                    _uiState.update { it.copy(statusBannerMessage = "Saved '${active.name}' to Elements") }
                }
            }
            is WorkspaceIntent.ImportCuratedWebAsset -> {
                val newLayer = AssetImportEngine.createLayerFromWebAsset(intent.asset)
                commitDoc(WorkspaceReducer.updateActiveArtboard(s.document) { ab -> ab.copy(layers = ab.layers + newLayer) }.copy(selectedLayerId = newLayer.id))
                _uiState.update { it.copy(isInWorkspace = true, isWebHubDialogOpen = false, isImportDialogOpen = false, statusBannerMessage = "Imported '${intent.asset.title}'") }
            }
            is WorkspaceIntent.DownloadAndInsertTransparentWebPng -> {
                viewModelScope.launch(Dispatchers.IO) {
                    val ab = _uiState.value.document.activeArtboard
                    val newLayer = AssetImportEngine.createTransparentPngLayerFromWebAsset(
                        context = getApplication(),
                        asset = intent.asset,
                        artboardWidth = ab.widthPx,
                        artboardHeight = ab.heightPx
                    )
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(_uiState.value.document) { a ->
                            a.copy(layers = a.layers + newLayer)
                        }.copy(selectedLayerId = newLayer.id)
                    )
                    _uiState.update {
                        it.copy(
                            isInWorkspace = true,
                            activeTool = StudioTool.MOVE,
                            isWebHubDialogOpen = false,
                            isImportDialogOpen = false,
                            statusBannerMessage = "Inserted transparent PNG '${intent.asset.title}'"
                        )
                    }
                }
            }
            is WorkspaceIntent.InsertDiscoveredWebImage -> {
                WorkspaceAsyncImportDelegate.insertDiscoveredWebImage(
                    scope = viewModelScope,
                    app = getApplication(),
                    intent = intent,
                    stateFlow = _uiState,
                    commitDoc = ::commitDoc
                )
            }
            is WorkspaceIntent.InsertIconifyVectorIcon -> {
                WorkspaceAsyncImportDelegate.insertIconifyVectorIcon(
                    scope = viewModelScope,
                    intent = intent,
                    stateFlow = _uiState,
                    commitDoc = ::commitDoc
                )
            }
            is WorkspaceIntent.Insert3DStudioIcon -> {
                WorkspaceAsyncImportDelegate.insert3DStudioIcon(
                    scope = viewModelScope,
                    app = getApplication(),
                    intent = intent,
                    stateFlow = _uiState,
                    commitDoc = ::commitDoc
                )
            }
            is WorkspaceIntent.ImportImageUri -> {
                WorkspaceAsyncImportDelegate.importImageUri(viewModelScope, getApplication(), intent, _uiState, ::commitDoc)
            }
            is WorkspaceIntent.ImportDeclarativeProjectString -> {
                WorkspaceAsyncImportDelegate.importDeclarativeOrAlightString(
                    scope = viewModelScope,
                    app = getApplication(),
                    rawContent = intent.content,
                    allowAlightFallback = true,
                    repository = repository,
                    stateFlow = _uiState,
                    commitDoc = ::commitDoc
                )
            }
            is WorkspaceIntent.ImportAlightXmlString -> {
                WorkspaceAsyncImportDelegate.importDeclarativeOrAlightString(
                    scope = viewModelScope,
                    app = getApplication(),
                    rawContent = intent.xml,
                    allowAlightFallback = true,
                    repository = repository,
                    stateFlow = _uiState,
                    commitDoc = ::commitDoc
                )
            }
            is WorkspaceIntent.ImportMoodboardFiles -> {
                if (intent.uriStrings.isEmpty()) return
                viewModelScope.launch(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val importedPins = com.zenith.studio.domain.moodboard.MoodboardManager.importMoodboardFilesFromUris(
                        context = app,
                        uriStrings = intent.uriStrings
                    )
                    if (importedPins.isEmpty()) {
                        _uiState.update { it.copy(statusBannerMessage = "No valid image or SVG files found") }
                        return@launch
                    }
                    _uiState.update { cur ->
                        val boards = if (cur.moodboards.isEmpty()) {
                            listOf(
                                com.zenith.studio.domain.moodboard.MoodboardManager.createMoodboardRelativeToArtboard(
                                    name = "Moodboard 1",
                                    widthPx = 1600,
                                    heightPx = 1600,
                                    spacingMarginPx = 150,
                                    direction = com.zenith.studio.data.models.ArtboardPlacementDirection.RIGHT,
                                    activeArtboard = cur.document.activeArtboard,
                                    existingMoodboards = emptyList()
                                )
                            )
                        } else cur.moodboards
                        val targetIdx = cur.activeMoodboardIndex.coerceIn(0, boards.lastIndex)
                        val activeMb = boards[targetIdx]
                        val combinedPins = activeMb.pins + importedPins
                        val swatches = com.zenith.studio.domain.moodboard.MoodboardManager.extractTopSwatchesForPins(combinedPins)
                        val packedBoard = com.zenith.studio.domain.moodboard.MoodboardManager.packMoodboardPins(
                            activeMb.copy(
                                pins = combinedPins,
                                extractedSwatchesArgb = swatches,
                                selectedPinId = importedPins.lastOrNull()?.id ?: activeMb.selectedPinId
                            )
                        )
                        val nextBoards = boards.mapIndexed { i, mb -> if (i == targetIdx) packedBoard else mb }
                        val capMsg = if (importedPins.size >= com.zenith.studio.domain.moodboard.MoodboardManager.MAX_MOODBOARD_PIN_IMPORT_COUNT) {
                            "Imported first 20 images for optimal speed into '${packedBoard.name}'"
                        } else {
                            "Packed ${importedPins.size} image(s) into '${packedBoard.name}'"
                        }
                        cur.copy(
                            moodboards = nextBoards,
                            activeMoodboardIndex = targetIdx,
                            statusBannerMessage = capMsg
                        )
                    }
                }
            }
            is WorkspaceIntent.ImportMoodboardZip -> {
                viewModelScope.launch(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val uri = runCatching { Uri.parse(intent.zipUriString) }.getOrNull() ?: return@launch
                    val extractedPins = runCatching {
                        app.contentResolver.openInputStream(uri)?.use { stream ->
                            com.zenith.studio.domain.moodboard.MoodboardManager.extractMoodboardImagesFromZipStream(app, stream)
                        } ?: emptyList()
                    }.getOrDefault(emptyList())

                    if (extractedPins.isEmpty()) {
                        _uiState.update {
                            it.copy(statusBannerMessage = "No supported images (.jpg, .png, .webp, .svg) found in .ZIP archive")
                        }
                        return@launch
                    }

                    _uiState.update { cur ->
                        val boards = if (cur.moodboards.isEmpty()) {
                            listOf(
                                com.zenith.studio.domain.moodboard.MoodboardManager.createMoodboardRelativeToArtboard(
                                    name = "Moodboard 1",
                                    widthPx = 1600,
                                    heightPx = 1600,
                                    spacingMarginPx = 150,
                                    direction = com.zenith.studio.data.models.ArtboardPlacementDirection.RIGHT,
                                    activeArtboard = cur.document.activeArtboard,
                                    existingMoodboards = emptyList()
                                )
                            )
                        } else cur.moodboards
                        val targetIdx = cur.activeMoodboardIndex.coerceIn(0, boards.lastIndex)
                        val activeMb = boards[targetIdx]
                        val combinedPins = activeMb.pins + extractedPins
                        val swatches = com.zenith.studio.domain.moodboard.MoodboardManager.extractTopSwatchesForPins(combinedPins)
                        val packedBoard = com.zenith.studio.domain.moodboard.MoodboardManager.packMoodboardPins(
                            activeMb.copy(
                                pins = combinedPins,
                                extractedSwatchesArgb = swatches,
                                selectedPinId = extractedPins.firstOrNull()?.id ?: activeMb.selectedPinId
                            )
                        )
                        val nextBoards = boards.mapIndexed { i, mb -> if (i == targetIdx) packedBoard else mb }
                        val capMsg = if (extractedPins.size >= com.zenith.studio.domain.moodboard.MoodboardManager.MAX_MOODBOARD_PIN_IMPORT_COUNT) {
                            "Imported first 20 images for optimal speed from .ZIP into '${packedBoard.name}'"
                        } else {
                            "Extracted & packed ${extractedPins.size} image(s) from .ZIP into '${packedBoard.name}'"
                        }
                        cur.copy(
                            moodboards = nextBoards,
                            activeMoodboardIndex = targetIdx,
                            statusBannerMessage = capMsg
                        )
                    }
                }
            }
            is WorkspaceIntent.TraceActiveLayerToVector -> {
                val src = s.document.activeLayer
                if (src == null || (src.kind != com.zenith.studio.data.models.LayerKind.IMAGE && src.kind != com.zenith.studio.data.models.LayerKind.BRUSH)) {
                    _uiState.update { it.copy(statusBannerMessage = "Select an image or PNG layer to vectorize") }
                    return
                }
                viewModelScope.launch(Dispatchers.Default) {
                    val srcBmp = com.zenith.studio.domain.geometry.ImageToVectorTracer.extractLayerSourceBitmap(src)
                    if (srcBmp == null) {
                        _uiState.update { it.copy(statusBannerMessage = "Select an image or PNG layer to vectorize") }
                        return@launch
                    }
                    val nodes = com.zenith.studio.domain.geometry.ImageToVectorTracer.traceBitmapToBezierNodes(
                        sourceBitmap = srcBmp,
                        targetWidthPx = src.transform.width,
                        targetHeightPx = src.transform.height,
                        mode = intent.traceMode,
                        threshold = intent.threshold,
                        epsilon = intent.epsilon,
                        invert = intent.invert
                    )
                    if (nodes.isEmpty()) {
                        _uiState.update { it.copy(statusBannerMessage = "No contours detected at threshold ${intent.threshold}") }
                        return@launch
                    }
                    val editableCount = nodes.count { !it.isContourBreakSentinel() }
                    val traced = com.zenith.studio.data.models.LayerModel(
                        id = "vec_trace_${UUID.randomUUID().toString().take(5)}",
                        name = "${src.name} Vector Trace",
                        kind = com.zenith.studio.data.models.LayerKind.BEZIER,
                        bezierNodes = nodes,
                        polygonEdges = 1,
                        isPathClosed = true,
                        isPathFilled = true,
                        fill = src.fill,
                        transform = src.transform.copy()
                    )
                    withContext(Dispatchers.Main) {
                        commitDoc(
                            WorkspaceReducer.updateActiveArtboard(_uiState.value.document) { it.copy(layers = it.layers + traced) }
                                .copy(selectedLayerId = traced.id),
                            true
                        )
                        _uiState.update {
                            it.copy(
                                activeTool = StudioTool.PEN,
                                activeBottomSheet = BottomInspectorSheet.PEN_STUDIO,
                                statusBannerMessage = "Vectorized '${src.name}' into $editableCount Bezier nodes"
                            )
                        }
                    }
                }
            }
            is WorkspaceIntent.ImportCustomFxUri -> {
                viewModelScope.launch(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val uri = runCatching { Uri.parse(intent.uriString) }.getOrNull() ?: return@launch
                    val result = com.zenith.studio.customfx.GoldMotionXmlParser.importFromUri(app, uri)
                    if (result.importedManifests.isNotEmpty()) {
                        com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(
                            layerId = _uiState.value.document.selectedLayerId
                        )
                    }
                    _uiState.update {
                        it.copy(statusBannerMessage = result.statusMessage)
                    }
                }
            }
            is WorkspaceIntent.ImportCustomFxManifestString -> {
                viewModelScope.launch(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val validation = com.zenith.studio.customfx.FxCacheInvalidator.validateImportedFxText(intent.rawContent)
                    if (validation is com.zenith.studio.customfx.FxImportState.Invalid) {
                        _uiState.update { it.copy(statusBannerMessage = validation.reason) }
                        return@launch
                    }
                    val result = com.zenith.studio.customfx.GoldMotionXmlParser.importSingleManifestString(
                        context = app,
                        rawText = intent.rawContent
                    )
                    if (result.importedManifests.isNotEmpty()) {
                        com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(
                            layerId = _uiState.value.document.selectedLayerId
                        )
                    }
                    _uiState.update {
                        it.copy(statusBannerMessage = result.statusMessage)
                    }
                }
            }
            is WorkspaceIntent.AssignCustomFxThumbnail -> {
                viewModelScope.launch(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val uri = runCatching { Uri.parse(intent.imageUriString) }.getOrNull() ?: return@launch
                    val bmp = runCatching {
                        app.contentResolver.openInputStream(uri)?.use { stream ->
                            android.graphics.BitmapFactory.decodeStream(stream)
                        }
                    }.getOrNull() ?: return@launch
                    val updated = com.zenith.studio.customfx.GoldMotionXmlParser.assignCustomThumbnailAndRewriteXml(
                        context = app,
                        effectId = intent.effectId,
                        thumbnailBitmap = bmp
                    )
                    if (updated != null) {
                        _uiState.update {
                            it.copy(statusBannerMessage = "Saved custom thumbnail for '${updated.name}'")
                        }
                    }
                }
            }
            is WorkspaceIntent.SetToolDockSide -> {
                themePrefs.edit().putBoolean("tool_dock_on_right", intent.onRight).apply()
                _uiState.update { it.copy(isToolDockOnRight = intent.onRight) }
            }
            is WorkspaceIntent.SelectSettingsSubTab -> {
                val nextPrefs = s.studioPrefs.copy(activeSubTab = intent.subTab)
                com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, nextPrefs)
                _uiState.update { it.copy(studioPrefs = nextPrefs) }
            }
            is WorkspaceIntent.UpdateStudioPreferences -> {
                val nextPrefs = intent.transform(s.studioPrefs)
                com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, nextPrefs)
                StudioThemeManager.applyUiChromePreferences(nextPrefs)
                val targetCap = if (s.isLowRamMode) DevicePerformanceProfile.LOW_END_MAX_UNDO_STEPS else nextPrefs.maxUndoHistorySteps.coerceIn(15, 100)
                undoHistoryStore.trimToMaxDepth(targetCap)
                val updatedDocConfig = s.document.config.copy(
                    gridColumns = nextPrefs.defaultGridColumns,
                    gridRows = nextPrefs.defaultGridRows,
                    gridVisualStyle = nextPrefs.gridVisualStyle,
                    gridOpacityPct = nextPrefs.gridOpacityPct,
                    snappingEnabled = nextPrefs.smartGuidesSnapping,
                    magneticSnapThresholdPx = nextPrefs.snapTolerancePx.toFloat(),
                    rulerEnabled = nextPrefs.showCanvasRulersAndBleed,
                    angleSnapStepDegrees = nextPrefs.rotationSnapIncrement.stepDegrees
                )
                _uiState.update { cur ->
                    cur.copy(
                        studioPrefs = nextPrefs,
                        document = cur.document.copy(config = updatedDocConfig),
                        dashboardConfig = cur.dashboardConfig.copy(
                            unit = nextPrefs.rulerUnit.toMeasurementUnit()
                        ),
                        autoSaveOnExit = nextPrefs.autoSaveInterval != com.zenith.studio.data.models.AutoSaveIntervalOption.OFF,
                        canUndo = undoHistoryStore.canUndo
                    )
                }
            }
            is WorkspaceIntent.SelectAppUiFont -> {
                val customFont = intent.customFont
                val nextPrefs = s.studioPrefs.copy(
                    uiFontPreset = if (customFont != null) com.zenith.studio.data.models.UiFontPreset.CUSTOM else intent.preset,
                    activeCustomUiFontId = customFont?.id,
                    activeCustomUiFontPath = customFont?.customFilePath
                )
                com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, nextPrefs)
                if (customFont != null && !customFont.customFilePath.isNullOrBlank()) {
                    viewModelScope.launch(Dispatchers.IO) {
                        com.zenith.studio.domain.rendering.LazyFontTypefaceCache.loadAsync(customFont.customFilePath)
                        withContext(Dispatchers.Main) {
                            com.example.ui.theme.StudioTypographyManager.applyTypography(
                                preset = nextPrefs.uiFontPreset,
                                scale = nextPrefs.uiFontScale,
                                customFontPath = nextPrefs.activeCustomUiFontPath
                            )
                        }
                    }
                } else {
                    com.example.ui.theme.StudioTypographyManager.applyTypography(
                        preset = nextPrefs.uiFontPreset,
                        scale = nextPrefs.uiFontScale,
                        customFontPath = nextPrefs.activeCustomUiFontPath
                    )
                }
                _uiState.update {
                    it.copy(
                        studioPrefs = nextPrefs,
                        statusBannerMessage = "App UI Font set to '${customFont?.name ?: intent.preset.label}'"
                    )
                }
            }
            is WorkspaceIntent.SelectAppUiFontScale -> {
                val nextPrefs = s.studioPrefs.copy(uiFontScale = intent.scale)
                com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, nextPrefs)
                com.example.ui.theme.StudioTypographyManager.applyTypography(
                    preset = nextPrefs.uiFontPreset,
                    scale = nextPrefs.uiFontScale,
                    customFontPath = nextPrefs.activeCustomUiFontPath
                )
                _uiState.update {
                    it.copy(
                        studioPrefs = nextPrefs,
                        statusBannerMessage = "App UI Scale set to ${intent.scale.label}"
                    )
                }
            }
            is WorkspaceIntent.InstallCustomFontFiles -> {
                if (intent.uriStrings.isEmpty()) return
                _uiState.update {
                    it.copy(
                        customFontInstallState = com.zenith.studio.data.models.CustomFontInstallState.Validating(
                            fileName = "Validating ${intent.uriStrings.size} file(s)..."
                        )
                    )
                }
                viewModelScope.launch(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    _uiState.update {
                        it.copy(
                            customFontInstallState = com.zenith.studio.data.models.CustomFontInstallState.LoadingFont(
                                fileName = "Parsing ${intent.uriStrings.size} font file(s)..."
                            )
                        )
                    }
                    val imported = mutableListOf<com.zenith.studio.data.models.FontAssetItem>()
                    for (rawUri in intent.uriStrings) {
                        val uriObj = runCatching { Uri.parse(rawUri) }.getOrNull() ?: continue
                        val displayName = runCatching {
                            app.contentResolver.query(uriObj, null, null, null, null)?.use { cursor ->
                                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
                            }
                        }.getOrNull() ?: uriObj.lastPathSegment.orEmpty()
                        val batch = com.zenithstudio.text.FontLibraryRepository.importMultipleFontsOrZipFromUri(
                            context = app,
                            uriString = rawUri,
                            displayName = displayName
                        )
                        imported.addAll(batch)
                    }
                    if (imported.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                customFontInstallState = com.zenith.studio.data.models.CustomFontInstallState.Failure(
                                    "Failed to parse font file. Please upload a valid .ttf, .otf, or .woff2 file."
                                )
                            )
                        }
                        return@launch
                    }
                    imported.forEach { font ->
                        if (!font.customFilePath.isNullOrBlank()) {
                            com.zenith.studio.domain.rendering.LazyFontTypefaceCache.loadAsync(font.customFilePath)
                        }
                    }
                    val firstImported = imported.first()
                    _uiState.update { state ->
                        val merged = (state.importedFonts + imported).distinctBy { f -> f.customFilePath ?: f.id }
                        state.copy(
                            importedFonts = merged,
                            scannedSystemFontCount = merged.size,
                            customFontInstallState = com.zenith.studio.data.models.CustomFontInstallState.Success(
                                fontItem = firstImported,
                                formatBadge = firstImported.formatBadge,
                                sizeKb = firstImported.fileSizeKb
                            ),
                            statusBannerMessage = "Installed ${imported.size} custom font(s) (${firstImported.name})"
                        )
                    }
                }
            }
            is WorkspaceIntent.RemoveInstalledCustomFont -> {
                val font = intent.fontItem
                viewModelScope.launch(Dispatchers.IO) {
                    com.zenithstudio.text.FontLibraryRepository.deleteCustomFont(getApplication(), font)
                    withContext(Dispatchers.Main) {
                        _uiState.update { cur ->
                            val wasUiFont = cur.studioPrefs.activeCustomUiFontId == font.id
                            val nextPrefs = if (wasUiFont) {
                                cur.studioPrefs.copy(
                                    uiFontPreset = com.zenith.studio.data.models.UiFontPreset.SYSTEM_DEFAULT,
                                    activeCustomUiFontId = null,
                                    activeCustomUiFontPath = null
                                )
                            } else {
                                cur.studioPrefs
                            }
                            if (wasUiFont) {
                                com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, nextPrefs)
                                com.example.ui.theme.StudioTypographyManager.applyTypography(
                                    preset = nextPrefs.uiFontPreset,
                                    scale = nextPrefs.uiFontScale,
                                    customFontPath = null
                                )
                            }
                            val remaining = cur.importedFonts.filterNot { it.id == font.id }
                            cur.copy(
                                importedFonts = remaining,
                                scannedSystemFontCount = remaining.size,
                                studioPrefs = nextPrefs,
                                customFontInstallState = com.zenith.studio.data.models.CustomFontInstallState.Idle,
                                statusBannerMessage = if (wasUiFont) {
                                    "Removed '${font.name}' and reverted UI font to System Default"
                                } else {
                                    "Removed custom font '${font.name}'"
                                }
                            )
                        }
                    }
                }
            }
            is WorkspaceIntent.DismissFontInstallerBanner -> {
                _uiState.update { it.copy(customFontInstallState = com.zenith.studio.data.models.CustomFontInstallState.Idle) }
            }
            is WorkspaceIntent.ResetSettingsCategory -> {
                val def = com.zenith.studio.data.models.DEFAULT_STUDIO_SETTINGS
                when (intent.category) {
                    com.zenith.studio.data.models.SettingsSubTab.APPEARANCE -> {
                        val defaultPreset = com.example.ui.theme.StudioThemePreset.ZENITH_EMERALD
                        StudioThemeManager.applyTheme(defaultPreset, null, null, null)
                        val nextPrefs = s.studioPrefs.copy(
                            uiFontPreset = def.uiFontPreset,
                            activeCustomUiFontId = null,
                            activeCustomUiFontPath = null,
                            uiFontScale = def.uiFontScale,
                            showUiBorders = def.showUiBorders,
                            uiBorderThicknessPx = def.uiBorderThicknessPx,
                            uiBorderOpacityPct = def.uiBorderOpacityPct,
                            uiButtonCornerRadiusPx = def.uiButtonCornerRadiusPx,
                            uiCardCornerRadiusPx = def.uiCardCornerRadiusPx,
                            uiSidebarWidthPx = def.uiSidebarWidthPx,
                            uiTopBarHeightPx = def.uiTopBarHeightPx,
                            uiBottomBarHeightPx = def.uiBottomBarHeightPx,
                            uiToolbarIconSizePx = def.uiToolbarIconSizePx,
                            showSidebarToolLabels = def.showSidebarToolLabels,
                            sidebarLabelFontScalePct = def.sidebarLabelFontScalePct
                        )
                        StudioThemeManager.applyUiChromePreferences(nextPrefs)
                        themePrefs.edit().apply {
                            putString("theme_preset_id", defaultPreset.id)
                            remove("custom_primary_argb")
                            remove("custom_secondary_argb")
                            remove("custom_surface_argb")
                            putInt("bottom_panel_height_pct", 38)
                            putBoolean("tool_dock_on_right", false)
                        }.apply()
                        com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, nextPrefs)
                        com.example.ui.theme.StudioTypographyManager.applyTypography(
                            preset = nextPrefs.uiFontPreset,
                            scale = nextPrefs.uiFontScale,
                            customFontPath = null
                        )
                        _uiState.update {
                            it.copy(
                                themePreset = defaultPreset,
                                customPrimaryColorArgb = null,
                                customSecondaryColorArgb = null,
                                customSurfaceColorArgb = null,
                                isToolDockOnRight = false,
                                bottomPanelHeightPct = 38,
                                studioPrefs = nextPrefs,
                                statusBannerMessage = "Reset Appearance preferences to factory defaults"
                            )
                        }
                    }
                    com.zenith.studio.data.models.SettingsSubTab.CANVAS_GRID -> {
                        val nextPrefs = s.studioPrefs.copy(
                            defaultGridColumns = def.defaultGridColumns,
                            defaultGridRows = def.defaultGridRows,
                            gridVisualStyle = def.gridVisualStyle,
                            gridOpacityPct = def.gridOpacityPct,
                            smartGuidesSnapping = def.smartGuidesSnapping,
                            snapTolerancePx = def.snapTolerancePx,
                            rulerUnit = def.rulerUnit,
                            showCanvasRulersAndBleed = def.showCanvasRulersAndBleed,
                            canvasCheckerStyle = def.canvasCheckerStyle
                        )
                        com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, nextPrefs)
                        val updatedDocConfig = s.document.config.copy(
                            gridColumns = def.defaultGridColumns,
                            gridRows = def.defaultGridRows,
                            gridVisualStyle = def.gridVisualStyle,
                            gridOpacityPct = def.gridOpacityPct,
                            snappingEnabled = def.smartGuidesSnapping,
                            magneticSnapThresholdPx = def.snapTolerancePx.toFloat(),
                            rulerEnabled = def.showCanvasRulersAndBleed
                        )
                        _uiState.update {
                            it.copy(
                                studioPrefs = nextPrefs,
                                document = it.document.copy(config = updatedDocConfig),
                                dashboardConfig = it.dashboardConfig.copy(
                                    unit = def.rulerUnit.toMeasurementUnit()
                                ),
                                statusBannerMessage = "Reset Canvas & Grid preferences to factory defaults"
                            )
                        }
                    }
                    com.zenith.studio.data.models.SettingsSubTab.EXPORT_HISTORY -> {
                        val nextPrefs = s.studioPrefs.copy(
                            defaultExportFormat = def.defaultExportFormat,
                            exportQualityPct = def.exportQualityPct,
                            defaultExportScale = def.defaultExportScale,
                            includeTransparentBgDefault = def.includeTransparentBgDefault,
                            maxUndoHistorySteps = def.maxUndoHistorySteps,
                            autoSaveInterval = def.autoSaveInterval
                        )
                        com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, nextPrefs)
                        _uiState.update {
                            it.copy(
                                studioPrefs = nextPrefs,
                                autoSaveOnExit = true,
                                statusBannerMessage = "Reset Export & History preferences to factory defaults"
                            )
                        }
                    }
                    com.zenith.studio.data.models.SettingsSubTab.PERFORMANCE -> {
                        DevicePerformanceProfile.setLowRamModeManual(false)
                        val nextPrefs = s.studioPrefs.copy(
                            antiAliasingQuality = def.antiAliasingQuality,
                            rotationSnapIncrement = def.rotationSnapIncrement
                        )
                        com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, nextPrefs)
                        val updatedDocConfig = s.document.config.copy(
                            angleSnapStepDegrees = def.rotationSnapIncrement.stepDegrees
                        )
                        _uiState.update {
                            it.copy(
                                isLowRamMode = false,
                                performanceSnapshot = DevicePerformanceProfile.currentSnapshot.value,
                                studioPrefs = nextPrefs,
                                document = it.document.copy(config = updatedDocConfig),
                                statusBannerMessage = "Reset Performance preferences to factory defaults"
                            )
                        }
                    }
                }
            }
            is WorkspaceIntent.ResetAllStudioSettings -> {
                val def = com.zenith.studio.data.models.DEFAULT_STUDIO_SETTINGS.copy(
                    activeSubTab = s.studioPrefs.activeSubTab
                )
                val defaultPreset = com.example.ui.theme.StudioThemePreset.ZENITH_EMERALD
                StudioThemeManager.applyTheme(defaultPreset, null, null, null)
                StudioThemeManager.applyUiChromePreferences(def)
                DevicePerformanceProfile.setLowRamModeManual(false)
                themePrefs.edit().apply {
                    putString("theme_preset_id", defaultPreset.id)
                    remove("custom_primary_argb")
                    remove("custom_secondary_argb")
                    remove("custom_surface_argb")
                    putInt("bottom_panel_height_pct", 38)
                    putBoolean("tool_dock_on_right", false)
                }.apply()
                com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, def)
                com.example.ui.theme.StudioTypographyManager.applyTypography(
                    preset = def.uiFontPreset,
                    scale = def.uiFontScale,
                    customFontPath = null
                )
                val updatedDocConfig = s.document.config.copy(
                    gridColumns = def.defaultGridColumns,
                    gridRows = def.defaultGridRows,
                    gridVisualStyle = def.gridVisualStyle,
                    gridOpacityPct = def.gridOpacityPct,
                    snappingEnabled = def.smartGuidesSnapping,
                    magneticSnapThresholdPx = def.snapTolerancePx.toFloat(),
                    rulerEnabled = def.showCanvasRulersAndBleed,
                    angleSnapStepDegrees = def.rotationSnapIncrement.stepDegrees
                )
                _uiState.update {
                    it.copy(
                        themePreset = defaultPreset,
                        customPrimaryColorArgb = null,
                        customSecondaryColorArgb = null,
                        customSurfaceColorArgb = null,
                        isToolDockOnRight = false,
                        bottomPanelHeightPct = 38,
                        isLowRamMode = false,
                        performanceSnapshot = DevicePerformanceProfile.currentSnapshot.value,
                        studioPrefs = def,
                        document = it.document.copy(config = updatedDocConfig),
                        dashboardConfig = it.dashboardConfig.copy(
                            unit = def.rulerUnit.toMeasurementUnit()
                        ),
                        autoSaveOnExit = true,
                        statusBannerMessage = "All Studio settings restored to factory defaults (Custom fonts & projects preserved)"
                    )
                }
            }
            is WorkspaceIntent.ResetExportState -> {
                if (!_uiState.value.exportPipelineState.isActive) {
                    _uiState.update { it.copy(exportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.Idle) }
                }
            }
            is WorkspaceIntent.CancelActiveExport -> {
                com.zenith.studio.engine.StudioWorkerCoordinator.cancelActiveExport()
                _uiState.update {
                    it.copy(
                        exportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.Cancelled("Export cancelled"),
                        pipelineState = StudioPipelineState.Idle,
                        statusBannerMessage = "Export cancelled"
                    )
                }
            }
            is WorkspaceIntent.ClearPipelineState -> {
                _uiState.update { it.copy(pipelineState = StudioPipelineState.Idle) }
            }
            is WorkspaceIntent.RetryLastPipelineAction -> {
                val action = lastRetryablePipelineAction
                _uiState.update { it.copy(pipelineState = StudioPipelineState.Idle) }
                action?.invoke()
            }
            else -> {
                WorkspaceIntentDelegate.handleWorkspaceToolIntent(
                    intent = intent,
                    stateFlow = _uiState,
                    commitDoc = ::commitDoc,
                    onExport = { expIntent ->
                        // Deterministic concurrent guard: ignore duplicate taps while an export is in progress
                        if (_uiState.value.exportPipelineState.isActive) return@handleWorkspaceToolIntent
                        lastRetryablePipelineAction = { onIntent(expIntent) }
                        _uiState.update {
                            it.copy(
                                exportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.HydratingAssets(0, 0),
                                pipelineState = StudioPipelineState.Exporting("Hydrating full-res images...")
                            )
                        }
                        com.zenith.studio.engine.StudioWorkerCoordinator.launchCancellableExport(
                            scope = viewModelScope,
                            dispatcher = Dispatchers.Default
                        ) { isCancelled ->
                            try {
                                val curState = _uiState.value
                                val targetDoc = curState.exportTargetDocumentOverride ?: curState.document
                                val finalState = ExportManager.exportDocumentWithStateMachine(
                                    context = getApplication(),
                                    document = targetDoc,
                                    format = expIntent.format,
                                    scaleMultiplier = expIntent.scaleMultiplier,
                                    jpegQuality = expIntent.quality,
                                    transparentBg = expIntent.transparentBg,
                                    exportAllArtboards = expIntent.allArtboards,
                                    selectedArtboardIds = expIntent.selectedArtboardIds,
                                    allowProxyFallback = expIntent.allowProxyFallback,
                                    isCancelled = isCancelled
                                ) { nextState ->
                                    if (isCancelled() && nextState !is com.zenith.studio.domain.rendering.ExportPipelineState.Cancelled) {
                                        return@exportDocumentWithStateMachine
                                    }
                                    val pipelineLabel = when (nextState) {
                                        is com.zenith.studio.domain.rendering.ExportPipelineState.HydratingAssets ->
                                            if (nextState.totalCount > 0) "Hydrating full-res images (${nextState.loadedCount}/${nextState.totalCount})..."
                                            else "Hydrating full-res images..."
                                        is com.zenith.studio.domain.rendering.ExportPipelineState.Rendering ->
                                            "Rendering effects (${(nextState.progress * 100f).toInt()}%)..."
                                        is com.zenith.studio.domain.rendering.ExportPipelineState.Encoding ->
                                            "Saving lossless output..."
                                        else -> null
                                    }
                                    _uiState.update { s ->
                                        s.copy(
                                            exportPipelineState = nextState,
                                            pipelineState = if (pipelineLabel != null) {
                                                StudioPipelineState.Exporting(pipelineLabel)
                                            } else s.pipelineState
                                        )
                                    }
                                }

                                when (finalState) {
                                    is com.zenith.studio.domain.rendering.ExportPipelineState.Success -> {
                                        if (isCancelled()) return@launchCancellableExport
                                        if (curState.exportTargetDocumentOverride == null) {
                                            val savedId = kotlinx.coroutines.withContext(Dispatchers.IO) {
                                                repository.saveDocument(curState.document)
                                            }
                                            _uiState.update {
                                                it.copy(
                                                    document = it.document.copy(projectId = savedId),
                                                    exportPipelineState = finalState,
                                                    statusBannerMessage = finalState.message,
                                                    pipelineState = StudioPipelineState.Idle
                                                )
                                            }
                                        } else {
                                            _uiState.update {
                                                it.copy(
                                                    exportPipelineState = finalState,
                                                    statusBannerMessage = finalState.message,
                                                    pipelineState = StudioPipelineState.Idle
                                                )
                                            }
                                        }
                                    }
                                    is com.zenith.studio.domain.rendering.ExportPipelineState.Cancelled -> {
                                        _uiState.update {
                                            it.copy(
                                                exportPipelineState = finalState,
                                                statusBannerMessage = finalState.message,
                                                pipelineState = StudioPipelineState.Idle
                                            )
                                        }
                                    }
                                    is com.zenith.studio.domain.rendering.ExportPipelineState.Failure -> {
                                        _uiState.update {
                                            it.copy(
                                                exportPipelineState = finalState,
                                                statusBannerMessage = finalState.error,
                                                pipelineState = StudioPipelineState.Idle
                                            )
                                        }
                                    }
                                    else -> Unit
                                }
                            } catch (_: kotlinx.coroutines.CancellationException) {
                                _uiState.update {
                                    it.copy(
                                        exportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.Cancelled("Export cancelled"),
                                        statusBannerMessage = "Export cancelled",
                                        pipelineState = StudioPipelineState.Idle
                                    )
                                }
                            } catch (e: Throwable) {
                                val errMsg = e.message ?: "Unexpected export error"
                                _uiState.update {
                                    it.copy(
                                        exportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.Failure(error = errMsg),
                                        statusBannerMessage = "Export failed: $errMsg",
                                        pipelineState = StudioPipelineState.Idle
                                    )
                                }
                            }
                        }
                    }
                )
                if (intent is WorkspaceIntent.SaveCustomTextStylePreset ||
                    intent is WorkspaceIntent.DeleteCustomTextStylePreset ||
                    intent is WorkspaceIntent.ImportCustomTextStylePresets
                ) {
                    val currentCustomPresets = _uiState.value.customTextPresets
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching {
                            val json = com.zenithstudio.text.DefaultTextPresets.serializePresetsToJson(currentCustomPresets)
                            themePrefs.edit().putString("custom_text_style_presets_json", json).apply()
                        }
                    }
                }
                if (intent is WorkspaceIntent.SetBackgroundProxySizePx) {
                    com.zenith.studio.data.models.StudioPreferencesPersistence.save(themePrefs, _uiState.value.studioPrefs)
                }
            }
        }
    }

    fun importPdfFromUri(uri: Uri) {
        lastRetryablePipelineAction = { importPdfFromUri(uri) }
        _uiState.update { it.copy(pipelineState = StudioPipelineState.Loading("Importing PDF pages...")) }
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            try {
                val editableMode = _uiState.value.pdfEditableImportMode
                val artboards = AssetImportEngine.importPdfPagesAsArtboards(
                    context = app,
                    uri = uri,
                    editableLayersMode = editableMode
                )
                val firstAb = artboards.first()
                val doc = _uiState.value.document.copy(
                    projectId = 0L,
                    title = "PDF Artboard Project (${artboards.size} Pages)",
                    config = _uiState.value.document.config.copy(
                        widthPx = firstAb.widthPx,
                        heightPx = firstAb.heightPx
                    ),
                    artboards = artboards,
                    activeArtboardIndex = 0,
                    selectedLayerId = firstAb.layers.firstOrNull()?.id
                )
                val savedId = repository.saveDocument(doc)
                val savedDoc = doc.copy(projectId = savedId)
                undoHistoryStore.clear()
                pendingGestureBeforeDoc = null
                disposeActiveProjectResources(savedId)
                LayerBitmapCacheManager.clearAllCaches()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                commitDoc(savedDoc, true)
                val modeDesc = if (editableMode) "Editable Text + Vectors + Images" else "Flattened Page Render"
                _uiState.update {
                    it.copy(
                        isInWorkspace = true,
                        viewport = ViewportTransform(),
                        isImportDialogOpen = false,
                        pipelineState = StudioPipelineState.Idle,
                        statusBannerMessage = "Unstacked ${artboards.size} PDF page(s) side-by-side ($modeDesc)"
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
                val errMsg = "Import failed: ${e.message ?: "Unable to read PDF"}"
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        app,
                        errMsg,
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                _uiState.update {
                    it.copy(
                        pipelineState = StudioPipelineState.Error(errMsg, retryActionLabel = "Retry", canRetry = true),
                        statusBannerMessage = errMsg
                    )
                }
            }
        }
    }

    fun importProjectArchiveFromUri(uri: Uri) {
        lastRetryablePipelineAction = { importProjectArchiveFromUri(uri) }
        _uiState.update { it.copy(pipelineState = StudioPipelineState.Loading("Loading project archive...")) }
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            try {
                val metadata = com.zenith.studio.domain.serialization.ProjectArchiveManager.inspectInboundUri(app, uri)
                val defaultTitle = metadata.displayName
                    .substringBeforeLast('.')
                    .ifBlank { "Imported Project" }
                val cleanBaseDoc = StudioDocument(
                    projectId = 0L,
                    title = defaultTitle,
                    config = _uiState.value.document.config
                )
                val parsedDoc = com.zenith.studio.domain.serialization.ProjectArchiveManager.importProjectFileOrThrow(
                    context = app,
                    uri = uri,
                    fallbackDoc = cleanBaseDoc
                )
                val savedId = repository.saveDocument(parsedDoc.copy(projectId = 0L))
                val savedDoc = parsedDoc.copy(projectId = savedId)
                undoHistoryStore.clear()
                pendingGestureBeforeDoc = null
                disposeActiveProjectResources(savedId)
                LayerBitmapCacheManager.clearAllCaches()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                commitDoc(savedDoc, true)
                _uiState.update {
                    it.copy(
                        isInWorkspace = true,
                        viewport = ViewportTransform(),
                        activeTool = StudioTool.MOVE,
                        isImportDialogOpen = false,
                        missingProjectFonts = emptyList(),
                        initialWebFontSearchQuery = null,
                        pipelineState = StudioPipelineState.Idle,
                        statusBannerMessage = "Imported '${savedDoc.title}' (${savedDoc.activeArtboard.layers.size} layers)"
                    )
                }
                WorkspaceAsyncImportDelegate.resolveMissingFontsForImportedProject(
                    app = app,
                    importedDoc = savedDoc,
                    repository = repository,
                    stateFlow = _uiState,
                    commitDoc = ::commitDoc
                )
            } catch (e: Exception) {
                e.printStackTrace()
                val errMsg = "Import failed: ${e.message ?: "Unrecognized project file"}"
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        app,
                        errMsg,
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                _uiState.update {
                    it.copy(
                        pipelineState = StudioPipelineState.Error(errMsg, retryActionLabel = "Retry", canRetry = true),
                        statusBannerMessage = errMsg
                    )
                }
            }
        }
    }
}
