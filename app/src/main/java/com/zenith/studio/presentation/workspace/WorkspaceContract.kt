package com.zenith.studio.presentation.workspace

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import com.example.ui.theme.StudioThemePreset
import com.zenith.studio.data.models.ArtboardPlacementDirection
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.ColorProfile
import com.zenith.studio.data.models.DpiPreset
import com.zenith.studio.data.models.EffectPresetBundle
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FxCatalogItem
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.data.models.GridType
import com.zenith.studio.data.models.ImageAdjustAndCropState
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.MeasurementUnit
import com.zenith.studio.data.models.PerspectiveRepeatMode
import com.zenith.studio.data.models.RulerType
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.models.StudioRuler
import com.zenith.studio.data.models.TextAlignMode
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.data.models.ViewportTransform
import com.zenith.studio.data.models.WarpTarget
import com.zenith.studio.data.repository.SavedElementEntity
import com.zenith.studio.data.repository.SavedProjectEntity
import com.zenith.studio.data.repository.WebCuratedAsset
import com.zenith.studio.domain.rendering.ExportFormat

val LocalToolPanelMaxHeightDp = compositionLocalOf { 304.dp }

enum class HomeTab(val label: String) {
    CREATE_CANVAS("Create Canvas"),
    PREVIOUS_PROJECTS("Previous Projects"),
    ELEMENTS("Elements"),
    SETTINGS("Settings"),
    IMPORT_LAYOUT("Import Layout")
}

enum class StudioTool(val label: String) {
    SELECT("Select"),
    BRUSH("Brush"),
    ERASER("Eraser"),
    IMPORT("Import"),
    TEXT("Text"),
    PEN("Pen"),
    GRIDS("Grids"),
    RULER("Ruler"),
    SHAPES("Shapes"),
    SHAPE_BUILDER("Shape Builder"),
    MOVE("Move"),
    REFERENCE("Reference"),
    HAND("Hand"),
    VISUALS("Visuals"),
    THREE_D("3D Studio"),
    PERSPECTIVE("Perspective"),
    MESH("Mesh"),
    MOODBOARD("Moodboard"),
    NOTES("Notes"),
    SHORTCUTS("Shortcuts")
}

enum class PenSubTool(val label: String) {
    PEN("Pen"),
    FREEFORM("Freeform"),
    ADD_NODE("+ Node"),
    REMOVE_NODE("- Node"),
    CONVERT("Convert")
}

enum class ShapeBuilderWorkflowMode(val label: String) {
    REGION_BUILDER("Region Builder"),
    LIVE_KNOCKOUT_FILLET("Live Knockout & Fillet")
}

/**
 * Deterministic tagged-union state machine for the left-sidebar Shape Builder Tool.
 */
@Immutable
sealed interface ShapeBuilderToolState {
    data object Inactive : ShapeBuilderToolState

    data class EmptySelection(
        val reason: String = "NeedTwoShapes"
    ) : ShapeBuilderToolState

    data class RegionBuilder(
        val action: String, // "merge" | "subtract"
        val roundCorners: Boolean,
        val filletRadiusPx: Float,
        val hoveredFaceIds: Set<String>,
        val swipedFaceIds: Set<String>
    ) : ShapeBuilderToolState

    data class LiveKnockout(
        val groupId: String?,
        val op: com.zenith.studio.data.models.LiveCompoundOp,
        val filletEnabled: Boolean,
        val filletRadiusPx: Float,
        val editChildren: Boolean
    ) : ShapeBuilderToolState
}

enum class BottomInspectorSheet(val label: String) {
    NONE("None"),
    COLOR_FILL("Color & Fill"),
    BORDER_SHADOW("Border & Shadows"),
    TRANSFORM("Transform"),
    EDIT_TEXT("Edit Text"),
    EFFECTS("Effects"),
    GRID_CONFIG("Grid Config"),
    RULER_CONFIG("Ruler & Guides"),
    BRUSH_STUDIO("Brush Studio"),
    PEN_STUDIO("Bezier Pen Studio"),
    PERSPECTIVE_FORM("Perspective Form"),
    MESH_FORM("Mesh Form"),
    MOODBOARD_STUDIO("Moodboard Studio"),
    SHAPES_PICKER("Vector Shapes"),
    SHAPE_BUILDER_SHEET("Shape Builder"),
    VISUALS_ADJUST("Visuals & 3D"),
    ERASER_STUDIO("Eraser Studio"),
    EDIT_GROUP("Edit Group"),
    BLEND_MODE("Blend"),
    SHORTCUTS_HELP("Shortcuts")
}

enum class AssetDiscoveryMode(val title: String, val subtitle: String) {
    SAVED_ELEMENTS("Import from Saved Elements", "Insert saved vector components & stamps from local library"),
    TRANSPARENT_PNGS("Search Transparent PNGs", "Find cutout PNGs & auto-remove backgrounds"),
    WEB_IMAGES("Search Web Images & Photos", "Search millions of open-licensed photos & web graphics"),
    VECTOR_ICONS_2D("Search 2D Vector Icons (300K+)", "Import scalable SVG icons via Iconify API"),
    STUDIO_ICONS_3D("Browse 3D Studio Icons", "Insert 4K CC0 3D rendered icons (Clay, Color, Gradient, Iso)"),
    LIGHT_AND_GRUNGE_OVERLAYS("Light Effects, Streaks & Grunge Overlays", "Import transparent light leaks, lens flares, grunge, film grain & glass textures")
}

/**
 * Deterministic tagged union for asset loading, canvas baking/rasterization, and export pipelines.
 * Replaces scattered loading/rendering/exporting booleans with an explicit state machine.
 */
@Immutable
sealed interface StudioPipelineState {
    data object Idle : StudioPipelineState
    data class Loading(val label: String) : StudioPipelineState
    data class Baking(val label: String) : StudioPipelineState
    data class Exporting(val label: String) : StudioPipelineState
    data class Ready(val message: String) : StudioPipelineState
    data class Error(
        val message: String,
        val retryActionLabel: String = "Retry",
        val canRetry: Boolean = false
    ) : StudioPipelineState
}

@Immutable
sealed interface CanvasInteractionState {
    data object Idle : CanvasInteractionState
    data object Dragging : CanvasInteractionState
    data object Scaling : CanvasInteractionState
    data object ScrubbingSlider : CanvasInteractionState
    data object Rasterizing : CanvasInteractionState
}

@Immutable
data class WorkspaceUiState(
    val isInWorkspace: Boolean = false,
    val pipelineState: StudioPipelineState = StudioPipelineState.Idle,
    val exportPipelineState: com.zenith.studio.domain.rendering.ExportPipelineState = com.zenith.studio.domain.rendering.ExportPipelineState.Idle,
    val interactionState: CanvasInteractionState = CanvasInteractionState.Idle,
    val activeHomeTab: HomeTab = HomeTab.CREATE_CANVAS,
    val isWelcomeModalOpen: Boolean = true,
    val dontShowWelcomeAgain: Boolean = false,
    val youtubeTutorialsUrl: String = "https://www.youtube.com/@ZenithStudioOfficial",
    val whatsappCommunityUrl: String = "https://chat.whatsapp.com/ZenithStudioCreators",
    val freeAssetsUrl: String = "https://zenithstudio.design/free-assets",
    val themePreset: StudioThemePreset = StudioThemePreset.DARK_DEFAULT,
    val customPrimaryColorArgb: Long? = null,
    val customSecondaryColorArgb: Long? = null,
    val customSurfaceColorArgb: Long? = null,
    val dashboardConfig: CanvasConfig = CanvasConfig(),
    val document: StudioDocument = StudioDocument(),
    val viewport: ViewportTransform = ViewportTransform(),
    val activeTool: StudioTool = StudioTool.MOVE,
    val penSubTool: PenSubTool = PenSubTool.PEN,
    val selectedBezierNodeIndex: Int = 0,
    val activeBottomSheet: BottomInspectorSheet = BottomInspectorSheet.NONE,
    val isLayerDrawerOpen: Boolean = false,
    val isImportDialogOpen: Boolean = false,
    val isWebHubDialogOpen: Boolean = false,
    val activeAssetDiscoveryMode: AssetDiscoveryMode = AssetDiscoveryMode.TRANSPARENT_PNGS,
    val isRichTextModalOpen: Boolean = false,
    val isExportDialogOpen: Boolean = false,
    val isArtboardPopoverOpen: Boolean = false,
    val isArtboardManagerOpen: Boolean = false,
    val isPerformanceModalOpen: Boolean = false,
    val isEffectPresetModalOpen: Boolean = false,
    val isFontEngineModalOpen: Boolean = false,
    val isTextPresetsModalOpen: Boolean = false,
    val customTextPresets: List<com.zenithstudio.text.TextStylePresetModel> = emptyList(),
    val isFxBrowserModalOpen: Boolean = false,
    val isShapesBrowserModalOpen: Boolean = false,
    val shapeBuilderSubtractMode: Boolean = false,
    val shapeBuilderConvertToPath: Boolean = true,
    val shapeBuilderSwipePoints: List<Vec2> = emptyList(),
    val shapeBuilderWorkflowMode: ShapeBuilderWorkflowMode = ShapeBuilderWorkflowMode.REGION_BUILDER,
    val isShapeBuilderFloating: Boolean = false,
    val shapeBuilderRoundCornersMode: Boolean = false,
    val shapeBuilderFilletRadiusPx: Float = 20f,
    val shapeBuilderHoveredFaceIds: Set<String> = emptySet(),
    val isSelectiveMaskWindowOpen: Boolean = false,
    val isEyedropperActive: Boolean = false,
    val activeDraggedRulerId: String? = null,
    val focusCameraTrigger: Int = 0,
    val isReferencePanelOpen: Boolean = false,
    val referenceImageUris: List<String> = emptyList(),
    val activeReferenceIndex: Int = 0,
    val isNotesPanelOpen: Boolean = false,
    val activeNoteIndex: Int = 0,
    val isInteracting: Boolean = false,
    val isUserInteracting: Boolean = false,
    val isUserDragging: Boolean = false,
    val isScaling: Boolean = false,
    val isScrubbingSlider: Boolean = false,
    val isRasterizingLayer: Boolean = false,
    val sliderChangeCounter: Int = 0,
    val strokeDrawTrigger: Int = 0,
    val isLowRamMode: Boolean = false,
    val isHardwareShaderEnabled: Boolean = true,
    val previewQualityMode: com.zenith.studio.effects.gpu.PreviewQualityMode = com.zenith.studio.effects.gpu.PreviewQualityMode.AUTO,
    val blendPickerState: com.zenith.studio.effects.blending.BlendPickerState = com.zenith.studio.effects.blending.BlendPickerState.Closed,
    val performanceSnapshot: com.zenith.studio.domain.rendering.PerformanceSnapshot = com.zenith.studio.domain.rendering.PerformanceSnapshot(),
    val autoSaveOnExit: Boolean = true,
    val scannedSystemFontCount: Int = 14,
    val favoriteFontIds: Set<String> = emptySet(),
    val importedFonts: List<com.zenith.studio.data.models.FontAssetItem> = emptyList(),
    val missingProjectFonts: List<String> = emptyList(),
    val initialWebFontSearchQuery: String? = null,
    val customScanPaths: List<String> = emptyList(),
    val selectedScanPaths: Set<String> = setOf(
        "/storage/emulated/0/Download",
        "/storage/emulated/0/Fonts",
        "/storage/emulated/0/Documents",
        "/storage/emulated/0/Telegram/Telegram Documents",
        "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"
    ),
    val activeBrushPresetId: Int = 0,
    val activeBrushSize: Float = 18f,
    val activeBrushHardness: Float = 0.8f,
    val activeBrushOpacity: Float = 1f,
    val activeBrushFlow: Float = 1f,
    val activeBrushSpacing: Float = 0.10f,
    val activeBrushStabilizer: Int = 5,
    val activeBrushSmoothness: Float = 0.5f,
    val activeBrushSmoothing: Boolean = true,
    val activeScratchpadStroke: com.zenith.studio.data.models.RasterBrushStroke? = null,
    val isToolDockOnRight: Boolean = false,
    val isToolDockCollapsed: Boolean = false,
    val isBottomBarRetracted: Boolean = true,
    val activeSnapGuides: List<SnapGuideLine> = emptyList(),
    val bottomPanelHeightPct: Int = 38,
    val perspectiveTarget: WarpTarget = WarpTarget.LAYER,
    val meshTarget: WarpTarget = WarpTarget.LAYER,
    val favoriteFxIds: Set<String> = setOf("drop_shadow", "outer_glow", "gaussian_blur", "glass_morphism"),
    val recentFxIds: List<String> = emptyList(),
    val clipboardLayer: LayerModel? = null,
    val isBezierNodesLocked: Boolean = false,
    val activeBezierSubTarget: com.zenith.studio.data.models.BezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR,
    val bezierTouchpadCrosshairPt: Vec2? = null,
    val bezierDirectCanvasDragEnabled: Boolean = true,
    val isBezierContoursPopoverOpen: Boolean = false,
    val moodboards: List<com.zenith.studio.domain.moodboard.MoodboardData> = emptyList(),
    val activeMoodboardIndex: Int = 0,
    val isCreateMoodboardDialogOpen: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val statusBannerMessage: String? = null,
    val savedProjects: List<SavedProjectEntity> = emptyList(),
    val savedElements: List<SavedElementEntity> = emptyList(),
    val studioPrefs: com.zenith.studio.data.models.StudioPreferencesState = com.zenith.studio.data.models.DEFAULT_STUDIO_SETTINGS,
    val customFontInstallState: com.zenith.studio.data.models.CustomFontInstallState = com.zenith.studio.data.models.CustomFontInstallState.Idle,
    val multiSelectedLayerIds: Set<String> = emptySet(),
    val replacingMediaForLayerId: String? = null,
    val pdfEditableImportMode: Boolean = true,
    val isColorHelperPanelOpen: Boolean = false,
    val isSwatchesModalOpen: Boolean = false,
    val customSwatchesArgb: List<Long> = listOf(
        0xFFFF3D57L, 0xFFFF9100L, 0xFFFFEA00L, 0xFF00E676L, 0xFF00E5FFL,
        0xFF2979FFL, 0xFF651FFFL, 0xFFD500F9L, 0xFFFFFFFFL, 0xFF0F172AL
    ),
    val customPaletteSections: List<SavedPaletteSection> = emptyList(),
    val pickingShapeTextureForLayerId: String? = null,
    val exportTargetDocumentOverride: StudioDocument? = null,
    val activeTimeLapseProject: SavedProjectEntity? = null,
    val activeTimeLapseDocument: StudioDocument? = null,
    val isText3DModalOpen: Boolean = false,
    val editingText3DLayerId: String? = null,
    val editingText3DInitialStateJson: String? = null,
    val isProcedural3DModalOpen: Boolean = false,
    val editingProcedural3DLayerId: String? = null,
    val editingProcedural3DInitialStateJson: String? = null,
    val procedural3DInitialCodeMode: Boolean = false,
    val inspectorViewState: InspectorViewState = InspectorViewState.Collapsed,
    val layersSheetState: LayersSheetState = LayersSheetState.Closed,
    val styleClipboardState: StyleClipboardState = StyleClipboardState.Empty,
    val isCopyEffectsModalOpen: Boolean = false,
    val isFullScreenColorWheelOpen: Boolean = false,
    val isOptimizationPopoverOpen: Boolean = false,
    val draftRecoveryState: com.zenith.studio.data.repository.DraftRecoveryState =
        com.zenith.studio.data.repository.DraftRecoveryState.Clean
) {
    val isAnyInteractionActive: Boolean
        get() = interactionState != CanvasInteractionState.Idle ||
            isInteracting ||
            isUserInteracting ||
            isUserDragging ||
            isScaling ||
            isScrubbingSlider ||
            isRasterizingLayer

    fun deriveShapeBuilderToolState(): ShapeBuilderToolState {
        val effectiveSheet = (inspectorViewState as? InspectorViewState.Panel)?.sheet ?: activeBottomSheet
        val isActive = activeTool == StudioTool.SHAPE_BUILDER ||
            effectiveSheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET ||
            isShapeBuilderFloating
        if (!isActive) return ShapeBuilderToolState.Inactive

        val layers = document.activeArtboard.layers
        val activeLayer = document.activeLayer
        val activeLiveGroup = when {
            activeLayer?.kind == com.zenith.studio.data.models.LayerKind.GROUP && activeLayer.liveCompoundGroup.enabled -> activeLayer
            activeLayer?.parentGroupId != null -> layers.firstOrNull {
                it.id == activeLayer.parentGroupId && it.kind == com.zenith.studio.data.models.LayerKind.GROUP && it.liveCompoundGroup.enabled
            }
            else -> layers.lastOrNull { it.kind == com.zenith.studio.data.models.LayerKind.GROUP && it.liveCompoundGroup.enabled }
        }
        val topLevelVectorCount = layers.count {
            it.visible && it.parentGroupId == null && (
                it.kind == com.zenith.studio.data.models.LayerKind.SHAPE ||
                    it.kind == com.zenith.studio.data.models.LayerKind.BEZIER
                )
        }

        return if (shapeBuilderWorkflowMode == ShapeBuilderWorkflowMode.LIVE_KNOCKOUT_FILLET) {
            if (activeLiveGroup == null && topLevelVectorCount < 2) {
                ShapeBuilderToolState.EmptySelection(reason = "NeedTwoShapes")
            } else {
                val cfg = activeLiveGroup?.liveCompoundGroup
                ShapeBuilderToolState.LiveKnockout(
                    groupId = activeLiveGroup?.id,
                    op = cfg?.operation ?: com.zenith.studio.data.models.LiveCompoundOp.SUBTRACT,
                    filletEnabled = cfg?.filletEnabled ?: true,
                    filletRadiusPx = cfg?.filletRadiusPx ?: shapeBuilderFilletRadiusPx,
                    editChildren = cfg?.editChildrenMode ?: true
                )
            }
        } else {
            if (topLevelVectorCount < 2) {
                ShapeBuilderToolState.EmptySelection(reason = "NeedTwoShapes")
            } else {
                ShapeBuilderToolState.RegionBuilder(
                    action = if (shapeBuilderSubtractMode) "subtract" else "merge",
                    roundCorners = shapeBuilderRoundCornersMode,
                    filletRadiusPx = shapeBuilderFilletRadiusPx,
                    hoveredFaceIds = shapeBuilderHoveredFaceIds,
                    swipedFaceIds = shapeBuilderHoveredFaceIds
                )
            }
        }
    }
}

@Immutable
data class SnapGuideLine(
    val isVertical: Boolean,
    val position: Float,
    val start: Float,
    val end: Float
)

@Immutable
data class SavedPaletteSection(
    val id: String,
    val name: String,
    val colorsArgb: List<Long>
)

sealed interface WorkspaceIntent {
    data class SelectHomeTab(val tab: HomeTab) : WorkspaceIntent
    data class SelectSettingsSubTab(val subTab: com.zenith.studio.data.models.SettingsSubTab) : WorkspaceIntent
    data class UpdateStudioPreferences(
        val transform: (com.zenith.studio.data.models.StudioPreferencesState) -> com.zenith.studio.data.models.StudioPreferencesState
    ) : WorkspaceIntent
    data class SelectAppUiFont(
        val preset: com.zenith.studio.data.models.UiFontPreset,
        val customFont: com.zenith.studio.data.models.FontAssetItem? = null
    ) : WorkspaceIntent
    data class SelectAppUiFontScale(val scale: com.zenith.studio.data.models.UiFontScale) : WorkspaceIntent
    data class InstallCustomFontFiles(val uriStrings: List<String>) : WorkspaceIntent
    data class RemoveInstalledCustomFont(val fontItem: com.zenith.studio.data.models.FontAssetItem) : WorkspaceIntent
    data object DismissFontInstallerBanner : WorkspaceIntent
    data class ResetSettingsCategory(val category: com.zenith.studio.data.models.SettingsSubTab) : WorkspaceIntent
    data object ResetAllStudioSettings : WorkspaceIntent
    data class SetWelcomeModalOpen(val open: Boolean, val dontShowAgain: Boolean? = null) : WorkspaceIntent
    data class UpdateCommunityLinks(val youtube: String, val whatsapp: String, val freeAssets: String) : WorkspaceIntent
    data class SelectStudioTheme(
        val preset: StudioThemePreset,
        val customPrimaryArgb: Long? = null,
        val customSecondaryArgb: Long? = null,
        val customSurfaceArgb: Long? = null,
        val resetCustom: Boolean = false
    ) : WorkspaceIntent
    data class SelectCanvasPreset(val presetId: String) : WorkspaceIntent
    data class SelectMeasurementUnit(val unit: MeasurementUnit) : WorkspaceIntent
    data class UpdateCustomDimensions(val widthText: String, val heightText: String) : WorkspaceIntent
    data object ToggleDashboardAspectRatioLock : WorkspaceIntent
    data class SelectDpiPreset(val preset: DpiPreset, val customDpi: Int = 300) : WorkspaceIntent
    data class SelectColorProfile(val profile: ColorProfile) : WorkspaceIntent
    data object InitializeCreativeCanvas : WorkspaceIntent
    data object ExitToDashboard : WorkspaceIntent
    data object ToggleLowRamMode : WorkspaceIntent
    data object ToggleHardwareShader : WorkspaceIntent
    data class SetPreviewQualityMode(val mode: com.zenith.studio.effects.gpu.PreviewQualityMode) : WorkspaceIntent
    data object RetryGraphicsBackend : WorkspaceIntent
    data object ToggleAutoSaveOnExit : WorkspaceIntent
    data class UpdateBottomPanelHeightLimit(val percent: Int) : WorkspaceIntent
    data object RunDeepCleanCache : WorkspaceIntent
    data object ScanDeviceSystemFonts : WorkspaceIntent
    data object ClearAllProjects : WorkspaceIntent
    data object ClearAllElements : WorkspaceIntent

    data class OpenSavedProject(val project: SavedProjectEntity) : WorkspaceIntent
    data class OpenTimeLapseForSavedProject(val project: SavedProjectEntity) : WorkspaceIntent
    data object CloseTimeLapseModal : WorkspaceIntent
    data class DeleteSavedProject(val projectId: Long) : WorkspaceIntent
    data class RenameSavedProject(val project: SavedProjectEntity, val newName: String) : WorkspaceIntent
    data class QuickExportSavedProject(val project: SavedProjectEntity) : WorkspaceIntent
    data class InsertSavedElement(val element: SavedElementEntity) : WorkspaceIntent
    data class DeleteSavedElement(val elementId: Long) : WorkspaceIntent
    data object SaveActiveLayerToElements : WorkspaceIntent
    data class ImportCuratedWebAsset(val asset: WebCuratedAsset) : WorkspaceIntent
    data class DownloadAndInsertTransparentWebPng(val asset: WebCuratedAsset) : WorkspaceIntent
    data class OpenAssetDiscoveryModal(val mode: AssetDiscoveryMode) : WorkspaceIntent
    data class InsertDiscoveredWebImage(
        val item: com.zenith.studio.data.repository.DiscoveredWebImage,
        val autoStripBackground: Boolean = false,
        val enforceAlphaVerification: Boolean = false,
        val metallicFinishId: String = "original"
    ) : WorkspaceIntent
    data class InsertIconifyVectorIcon(
        val icon: com.zenith.studio.data.repository.VectorIconSearchResult
    ) : WorkspaceIntent
    data class Insert3DStudioIcon(
        val slug: String,
        val displayName: String,
        val angle: String,
        val style: String,
        val cdnUrl: String,
        val metallicFinishId: String = "original"
    ) : WorkspaceIntent
    data class ImportImageUri(val uriString: String, val name: String = "Image Layer") : WorkspaceIntent
    data class ImportAlightXmlString(val xml: String) : WorkspaceIntent
    data class ImportDeclarativeProjectString(val content: String) : WorkspaceIntent

    data class SelectTool(val tool: StudioTool) : WorkspaceIntent
    data class SelectBottomSheet(val sheet: BottomInspectorSheet) : WorkspaceIntent
    data class SetToolDockSide(val onRight: Boolean) : WorkspaceIntent
    data object ToggleToolDockSide : WorkspaceIntent
    data object ToggleToolDockCollapsed : WorkspaceIntent
    data object ToggleLayerDrawer : WorkspaceIntent
    data class SetImportDialogOpen(val open: Boolean) : WorkspaceIntent
    data class SetWebHubDialogOpen(val open: Boolean) : WorkspaceIntent
    data class SetRichTextModalOpen(val open: Boolean) : WorkspaceIntent
    data class SetExportDialogOpen(val open: Boolean) : WorkspaceIntent
    data class SetArtboardPopoverOpen(val open: Boolean) : WorkspaceIntent
    data class SetArtboardManagerOpen(val open: Boolean) : WorkspaceIntent
    data class SetPerformanceModalOpen(val open: Boolean) : WorkspaceIntent
    data class SetEffectPresetModalOpen(val open: Boolean) : WorkspaceIntent
    data class SetFontEngineModalOpen(val open: Boolean) : WorkspaceIntent
    data class OpenWebFontBrowserForMissingFont(val fontName: String? = null) : WorkspaceIntent
    data class SetTextPresetsModalOpen(val open: Boolean) : WorkspaceIntent
    data class ApplyTextStylePreset(val preset: com.zenithstudio.text.TextStylePresetModel) : WorkspaceIntent
    data class SaveCustomTextStylePreset(val preset: com.zenithstudio.text.TextStylePresetModel) : WorkspaceIntent
    data class SetFxBrowserModalOpen(val open: Boolean) : WorkspaceIntent
    data class SetShapesBrowserModalOpen(val open: Boolean) : WorkspaceIntent
    data class ToggleFavoriteFont(val fontId: String) : WorkspaceIntent
    data class DownloadCatalogFont(val fontItem: com.zenith.studio.data.models.FontAssetItem) : WorkspaceIntent
    data class SelectTypographyFont(val fontItem: com.zenith.studio.data.models.FontAssetItem) : WorkspaceIntent
    data class AddCustomScanPath(val path: String) : WorkspaceIntent
    data class ToggleScanPathSelection(val path: String) : WorkspaceIntent
    data object ScanSelectedFontFolders : WorkspaceIntent
    data class ImportFontFromUri(val uriString: String, val displayName: String) : WorkspaceIntent
    data object ToggleEyedropperMode : WorkspaceIntent
    data class SampleEyedropperAt(val artboardPt: Vec2) : WorkspaceIntent
    data class UpdateViewport(val zoom: Float, val panX: Float, val panY: Float, val rotation: Float) : WorkspaceIntent
    data class SetInteracting(
        val interacting: Boolean,
        val isDragging: Boolean = interacting,
        val isScaling: Boolean = false,
        val isScrubbing: Boolean = false
    ) : WorkspaceIntent
    data object ResetViewport : WorkspaceIntent
    data object FocusSelectedLayer : WorkspaceIntent
    data object ToggleViewportLock : WorkspaceIntent
    data class SetActiveDraggedRuler(val rulerId: String?) : WorkspaceIntent
    data class SetReferencePanelOpen(val open: Boolean) : WorkspaceIntent
    data class AddReferenceImages(val uris: List<String>) : WorkspaceIntent
    data class CycleReferenceImage(val delta: Int) : WorkspaceIntent
    data object RemoveCurrentReferenceImage : WorkspaceIntent
    data class ApplySampledReferenceColor(val colorArgb: Long) : WorkspaceIntent
    data class SetNotesPanelOpen(val open: Boolean) : WorkspaceIntent
    data object AddStudioNote : WorkspaceIntent
    data class UpdateActiveStudioNote(val content: String, val title: String? = null) : WorkspaceIntent
    data class CycleStudioNote(val delta: Int) : WorkspaceIntent
    data object DeleteCurrentStudioNote : WorkspaceIntent
    data class SendNoteToTextLayer(val content: String) : WorkspaceIntent
    data object RecordUndoSnapshot : WorkspaceIntent
    data object Undo : WorkspaceIntent
    data object Redo : WorkspaceIntent
    data class ShowStatusMessage(val message: String) : WorkspaceIntent
    data object ClearStatusMessage : WorkspaceIntent

    data class SelectArtboard(val index: Int) : WorkspaceIntent
    data class AddArtboard(
        val name: String,
        val direction: ArtboardPlacementDirection,
        val widthPx: Int = 1080,
        val heightPx: Int = 1350,
        val spacingMarginPx: Int = 100
    ) : WorkspaceIntent
    data class DuplicateArtboard(val index: Int) : WorkspaceIntent
    data class RenameArtboard(val index: Int, val newName: String) : WorkspaceIntent
    data class DeleteArtboard(val index: Int) : WorkspaceIntent
    data class AddStudioRuler(val type: RulerType) : WorkspaceIntent
    data class UpdateStudioRuler(val ruler: StudioRuler) : WorkspaceIntent
    data class RemoveStudioRuler(val rulerId: String) : WorkspaceIntent
    data object ClearAllStudioRulers : WorkspaceIntent

    data class SelectLayer(val layerId: String?) : WorkspaceIntent
    data object DeselectActiveLayer : WorkspaceIntent
    data object AddTextLayer : WorkspaceIntent
    data object AddEmptyRasterLayer : WorkspaceIntent
    data class AddShapeLayer(val kind: ShapeKind) : WorkspaceIntent
    data object AddAdjustmentLayer : WorkspaceIntent
    data class ExecuteShapeBuilderBoolean(val layerIds: List<String>, val isSubtract: Boolean) : WorkspaceIntent
    data class UpdateShapeBuilderMode(val isSubtract: Boolean? = null, val convertToPath: Boolean? = null) : WorkspaceIntent
    data class UpdateShapeBuilderSwipe(val points: List<Vec2>, val commitSwipe: Boolean = false) : WorkspaceIntent
    data object DuplicateActiveLayer : WorkspaceIntent
    data object MergeActiveLayerDown : WorkspaceIntent
    data object GroupSelectedLayers : WorkspaceIntent
    data class AppendBrushPoint(val pt: Vec2, val isNewStroke: Boolean, val isEraser: Boolean = false) : WorkspaceIntent
    data object CommitBrushStroke : WorkspaceIntent
    data class ToggleLayerVisibility(val layerId: String) : WorkspaceIntent
    data class ToggleLayerLock(val layerId: String) : WorkspaceIntent
    data class DeleteLayer(val layerId: String) : WorkspaceIntent
    data class MoveLayerOrder(val layerId: String, val moveUp: Boolean, val toExtreme: Boolean = false) : WorkspaceIntent
    data class ReorderLayer(val fromLayerIndex: Int, val toLayerIndex: Int, val commitToUndo: Boolean = false) : WorkspaceIntent
    data object CopyActiveLayer : WorkspaceIntent
    data object PasteLayer : WorkspaceIntent
    data class UpdateActiveLayerOpacity(val opacity: Float) : WorkspaceIntent
    data class UpdateActiveLayerFillOpacity(val fillOpacity: Float) : WorkspaceIntent
    data class UpdateActiveLayerBlendMode(val mode: LayerBlendMode) : WorkspaceIntent
    data class PreviewActiveLayerBlendMode(val mode: LayerBlendMode) : WorkspaceIntent
    data class CommitActiveLayerBlendMode(val mode: LayerBlendMode) : WorkspaceIntent
    data object CancelBlendModePreview : WorkspaceIntent
    data class UpdateActiveGroupCompositingMode(val mode: com.zenith.studio.effects.blending.GroupCompositingMode) : WorkspaceIntent
    data class ToggleActiveLayerAlphaLock(val enabled: Boolean) : WorkspaceIntent
    data class ToggleActiveLayerClipMask(val enabled: Boolean) : WorkspaceIntent

    data class DragActiveLayerBy(val dx: Float, val dy: Float) : WorkspaceIntent
    data class ResizeActiveLayerHandle(val handleIndex: Int, val artboardX: Float, val artboardY: Float) : WorkspaceIntent
    data class RotateActiveLayerTo(val angleDegrees: Float) : WorkspaceIntent
    data class UpdateTransformFields(
        val posX: Float? = null, val posY: Float? = null, val width: Float? = null, val height: Float? = null,
        val rotation: Float? = null, val scaleX: Float? = null, val scaleY: Float? = null, val lockAspect: Boolean? = null,
        val skewX: Float? = null, val skewY: Float? = null, val perspX: Float? = null, val perspY: Float? = null,
        val pivotX: Float? = null, val pivotY: Float? = null, val splitWarpEnabled: Boolean? = null,
        val splitYAxis: Float? = null, val warpWidth: Float? = null, val warpHeight: Float? = null,
        val ignoreAspectLock: Boolean = false
    ) : WorkspaceIntent
    data class NudgeActiveLayer(val dx: Float, val dy: Float) : WorkspaceIntent
    data class QuickAlignActiveLayer(val row: Int, val col: Int) : WorkspaceIntent
    data object FlipActiveLayerHorizontal : WorkspaceIntent
    data object FlipActiveLayerVertical : WorkspaceIntent
    data object FitActiveLayerToCanvas : WorkspaceIntent
    data object FillActiveLayerToCanvas : WorkspaceIntent
    data object StretchActiveLayerToCanvas : WorkspaceIntent
    data object StretchActiveLayerWidth : WorkspaceIntent
    data object StretchActiveLayerHeight : WorkspaceIntent
    data object ResetSkewAndPerspective : WorkspaceIntent
    data class SetPerspectiveTarget(val target: WarpTarget) : WorkspaceIntent
    data class SetPerspectiveRepeatMode(val mode: PerspectiveRepeatMode, val rx: Int, val ry: Int, val phaseX: Float = 0f, val phaseY: Float = 0f, val smooth: Boolean = true) : WorkspaceIntent
    data class UpdatePerspectiveSettings(
        val target: WarpTarget? = null,
        val perspectiveProjection: Boolean? = null,
        val repeatMode: PerspectiveRepeatMode? = null,
        val repeatXFloat: Float? = null,
        val repeatYFloat: Float? = null,
        val phaseX: Float? = null,
        val phaseY: Float? = null,
        val smoothInterpolation: Boolean? = null
    ) : WorkspaceIntent
    data class DragPerspectiveCorner(val cornerIndex: Int, val target: WarpTarget, val normOffset: Vec2) : WorkspaceIntent
    data class DragPerspectiveEdgeMidpoint(val edgeIndex: Int, val target: WarpTarget, val normDelta: Vec2) : WorkspaceIntent
    data class ResetPerspectiveCorners(val target: WarpTarget) : WorkspaceIntent
    data class SetMeshConfig(val target: WarpTarget, val cols: Int, val rows: Int, val smooth: Boolean = true) : WorkspaceIntent
    data class UpdateMeshSettings(
        val target: WarpTarget? = null,
        val drawOrder: Int? = null,
        val cols: Int? = null,
        val rows: Int? = null,
        val smoothness: Float? = null,
        val repeatEnabled: Boolean? = null,
        val repeatX: Float? = null,
        val repeatY: Float? = null,
        val phaseX: Float? = null,
        val phaseY: Float? = null,
        val smoothInterpolation: Boolean? = null
    ) : WorkspaceIntent
    data class DragMeshNode(val col: Int, val row: Int, val target: WarpTarget, val normOffset: Vec2) : WorkspaceIntent
    data class PanMeshUniformly(val target: WarpTarget, val normDelta: Vec2) : WorkspaceIntent
    data class ResetMeshNodes(val target: WarpTarget) : WorkspaceIntent
    data class SelectPenSubTool(val subTool: PenSubTool) : WorkspaceIntent
    data class SelectBezierNodeIndex(val index: Int) : WorkspaceIntent
    data class SelectBezierSubTarget(val index: Int, val subTarget: com.zenith.studio.data.models.BezierSubTarget) : WorkspaceIntent
    data class TouchpadMoveBezierDelta(val dxArtboard: Float, val dyArtboard: Float) : WorkspaceIntent
    data object TouchpadTapPlaceBezierPoint : WorkspaceIntent
    data object CycleActiveBezierNodeHandleMode : WorkspaceIntent
    data object InsertBezierPointOnActiveSegment : WorkspaceIntent
    data object DeleteActiveBezierPoint : WorkspaceIntent
    data class SetBezierDirectCanvasDrag(val enabled: Boolean) : WorkspaceIntent
    data class SetBezierContoursPopoverOpen(val open: Boolean) : WorkspaceIntent
    data class SelectBezierContour(val contourIndex: Int) : WorkspaceIntent
    data class AddBezierContour(
        val booleanMode: com.zenith.studio.data.models.BezierBooleanMode = com.zenith.studio.data.models.BezierBooleanMode.SUBTRACT
    ) : WorkspaceIntent
    data object DuplicateActiveBezierContour : WorkspaceIntent
    data object DeleteActiveBezierContour : WorkspaceIntent
    data class SetActiveBezierContourBooleanMode(
        val booleanMode: com.zenith.studio.data.models.BezierBooleanMode
    ) : WorkspaceIntent
    data object StraightenAllBezierNodes : WorkspaceIntent
    data class CanvasTapInPenMode(val artboardPt: Vec2) : WorkspaceIntent
    data class DragBezierNodeOrHandle(val nodeIndex: Int, val isControlOut: Boolean, val artboardPt: Vec2, val isControlIn: Boolean = false) : WorkspaceIntent
    data class ToggleBezierPathClosed(val closed: Boolean) : WorkspaceIntent
    data class ToggleBezierPathFilled(val filled: Boolean) : WorkspaceIntent
    data class SetBezierNodesLocked(val locked: Boolean) : WorkspaceIntent
    data object ToggleBezierNodesLocked : WorkspaceIntent
    data class UpdateBezierCurvature(
        val isSmooth: Boolean? = null,
        val curveAmount: Float? = null,
        val curveAngle: Float? = null,
        val handlesLinked: Boolean? = null,
        val handlesVisible: Boolean? = null,
        val simplifyAll: Boolean = false,
        val simplifyPart: Boolean = false
    ) : WorkspaceIntent
    data object ClearBezierPath : WorkspaceIntent
    data class UpdateBrushSettings(
        val presetId: Int? = null,
        val size: Float? = null,
        val hardness: Float? = null,
        val opacity: Float? = null,
        val flow: Float? = null,
        val spacing: Float? = null,
        val stabilizer: Int? = null,
        val smoothness: Float? = null,
        val smoothing: Boolean? = null
    ) : WorkspaceIntent
    data class UpdateShapeParameters(val cornerRadius: Float? = null, val polygonEdges: Int? = null, val innerRatio: Float? = null, val strokeThickness: Float? = null) : WorkspaceIntent
    data class UpdateShapeParamValue(val key: String, val value: Float) : WorkspaceIntent
    data object ResetShapeParameters : WorkspaceIntent
    data class ChangeActiveLayerShape(val kind: ShapeKind) : WorkspaceIntent
    data object ConvertActiveShapeToBezier : WorkspaceIntent
    data class UpdateThreeDState(val state: ThreeDExtrusionState) : WorkspaceIntent
    data class UpdateImageAdjustState(val state: ImageAdjustAndCropState) : WorkspaceIntent
    data class TraceActiveLayerToVector(
        val threshold: Int = 128,
        val epsilon: Float = 2.0f,
        val invert: Boolean = false,
        val traceMode: com.zenith.studio.domain.geometry.VectorTraceMode = com.zenith.studio.domain.geometry.VectorTraceMode.ALPHA_CUTOUT
    ) : WorkspaceIntent
    data class SetCreateMoodboardDialogOpen(val open: Boolean) : WorkspaceIntent
    data class CreateMoodboard(
        val name: String,
        val widthPx: Int = 1600,
        val heightPx: Int = 1600,
        val spacingMarginPx: Int = 150,
        val direction: ArtboardPlacementDirection = ArtboardPlacementDirection.RIGHT
    ) : WorkspaceIntent
    data class SelectMoodboard(val index: Int) : WorkspaceIntent
    data class UpdateMoodboardConfig(
        val layoutMode: com.zenith.studio.domain.moodboard.MoodboardLayoutMode? = null,
        val columns: Int? = null,
        val gapSpacingPx: Int? = null,
        val opacity: Float? = null,
        val visible: Boolean? = null,
        val bgTint: com.zenith.studio.domain.moodboard.MoodboardBgTint? = null
    ) : WorkspaceIntent
    data class ImportMoodboardFiles(val uriStrings: List<String>) : WorkspaceIntent
    data class ImportMoodboardZip(val zipUriString: String) : WorkspaceIntent
    data class SelectMoodboardPin(val moodboardIndex: Int, val pinId: String?) : WorkspaceIntent
    data class DragMoodboardPin(val moodboardIndex: Int, val pinId: String, val dx: Float, val dy: Float) : WorkspaceIntent
    data class SendMoodboardPinToArtboard(val pinId: String) : WorkspaceIntent
    data class RemoveMoodboardPin(val pinId: String) : WorkspaceIntent
    data class DeleteMoodboard(val index: Int = -1) : WorkspaceIntent
    data class UpdateGridConfig(val enabled: Boolean, val cols: Int, val rows: Int, val rulerEnabled: Boolean, val gridType: GridType? = null, val polarX: Float? = null, val polarY: Float? = null, val snapThreshold: Float? = null, val angleSnap: Float? = null, val snappingEnabled: Boolean? = null) : WorkspaceIntent
    data class UpdateFillStyle(
        val mode: FillMode? = null,
        val solidColorArgb: Long? = null,
        val opacity: Float? = null,
        val pattern: GradientPattern? = null,
        val angle: Float? = null,
        val scale: Float? = null,
        val stopCount: Int? = null,
        val selectedStopIdx: Int? = null,
        val stopColorArgb: Long? = null,
        val stopOpacity: Float? = null,
        val stopPosition: Float? = null,
        val gradientStartX: Float? = null,
        val gradientStartY: Float? = null,
        val gradientEndX: Float? = null,
        val gradientEndY: Float? = null,
        val radialOuterRadiusRatio: Float? = null,
        val radialInnerCoreRatio: Float? = null,
        val radialAspectRatio: Float? = null,
        val sweepStartAngleDeg: Float? = null,
        val sweepArcSpanDeg: Float? = null,
        val sweepSmoothSeam: Boolean? = null,
        val reflectedRepeatCount: Float? = null,
        val interpolationSpace: com.zenith.studio.domain.color.GradientInterpolationSpace? = null,
        val reverseStops: Boolean = false,
        val randomizeStops: Boolean = false
    ) : WorkspaceIntent
    data class UpdateAdjustmentParams(
        val params: com.zenith.studio.effects.photoshop.AdjustmentLayerParams,
        val recordUndo: Boolean = false
    ) : WorkspaceIntent
    data class DistributeLayers(val horizontal: Boolean) : WorkspaceIntent
    data object AddBorderShadowFx : WorkspaceIntent
    data object AddBorderItem : WorkspaceIntent
    data object AddStrokeItem : WorkspaceIntent
    data object AddShadowItem : WorkspaceIntent
    data object RestoreCrashedDraft : WorkspaceIntent
    data object DismissCrashedDraft : WorkspaceIntent
    data class ToggleBorderShadowCardExpanded(val id: String) : WorkspaceIntent
    data class UpdateBorderShadowFx(val item: BorderShadowItem) : WorkspaceIntent
    data class DuplicateBorderShadowFx(val id: String) : WorkspaceIntent
    data class RemoveBorderShadowFx(val id: String) : WorkspaceIntent
    data class UpdateTextProperties(
        val text: String? = null,
        val fontSize: Float? = null,
        val fontStep: Int? = null,
        val fontFamily: StudioFontFamily? = null,
        val fontAssetId: String? = null,
        val customFontPath: String? = null,
        val textAlign: TextAlignMode? = null,
        val isBold: Boolean? = null,
        val isItalic: Boolean? = null,
        val isUnderlined: Boolean? = null,
        val letterSpacing: Float? = null,
        val lineSpacing: Float? = null,
        val textCurveAngle: Float? = null,
        val textPathMode: com.zenith.studio.data.models.TextPathMode? = null,
        val targetPathLayerId: String? = null,
        val textPathProgressPct: Float? = null,
        val textPathRadiusPx: Float? = null,
        val textPathEdgeOffsetPx: Float? = null,
        val textPathAutoFitSpacing: Boolean? = null,
        val textPathFlipSide: Boolean? = null,
        val textPathShapeKind: ShapeKind? = null,
        val glowRadius: Float? = null,
        val glowColorArgb: Long? = null
    ) : WorkspaceIntent
    data class DeleteCustomTextStylePreset(val presetId: String) : WorkspaceIntent
    data class ImportCustomTextStylePresets(
        val presets: List<com.zenithstudio.text.TextStylePresetModel>,
        val applyFirst: Boolean = true
    ) : WorkspaceIntent
    data class ApplyRichTextSpan(val start: Int, val end: Int, val fontSize: Float, val fontFamily: StudioFontFamily, val colorArgb: Long, val isBold: Boolean, val glowRadius: Float, val rotationZ: Float = 0f, val skewX: Float = 0f, val depth3d: Float = 0f, val strokeWidth: Float = 0f) : WorkspaceIntent
    data class AddFxFromCatalog(val item: FxCatalogItem) : WorkspaceIntent
    data class ApplyEffectPresetBundle(val preset: EffectPresetBundle) : WorkspaceIntent
    data class ToggleFxFavorite(val typeId: String) : WorkspaceIntent
    data class ToggleFxCardExpanded(val effectId: String) : WorkspaceIntent
    data class UpdateFxInstance(
        val effectId: String,
        val enabled: Boolean,
        val intensity: Float,
        val secondaryParam: Float? = null,
        val tertiaryParam: Float? = null,
        val isExpanded: Boolean? = null,
        val blendMode: LayerBlendMode? = null
    ) : WorkspaceIntent
    data class UpdateFxParameter(
        val effectId: String,
        val key: String,
        val value: Float
    ) : WorkspaceIntent
    data class UpdateFxColorParameter(
        val effectId: String,
        val keyR: String,
        val keyG: String,
        val keyB: String,
        val keyOpacity: String,
        val colorArgb: Long,
        val opacity: Float
    ) : WorkspaceIntent
    data class ResetFxParameters(val effectId: String) : WorkspaceIntent
    data class DuplicateFxInstance(val effectId: String) : WorkspaceIntent
    data class RemoveFxInstance(val effectId: String) : WorkspaceIntent
    data class ExportCurrentStudio(
        val format: ExportFormat,
        val scaleMultiplier: Float = 1f,
        val quality: Int = 95,
        val transparentBg: Boolean = false,
        val allArtboards: Boolean = false,
        val selectedArtboardIds: Set<String>? = null,
        val allowProxyFallback: Boolean = false
    ) : WorkspaceIntent
    data object ResetExportState : WorkspaceIntent
    data object CancelActiveExport : WorkspaceIntent
    data object FlushAutoSaveOnLifecyclePause : WorkspaceIntent
    data class ResizeActiveLayerFromSnapshot(
        val handleIndex: Int,
        val startTransform: com.zenith.studio.data.models.TransformState,
        val startTouch: Vec2,
        val currentTouch: Vec2
    ) : WorkspaceIntent
    data class UpdateLayerTextAndSpans(
        val textContent: String,
        val spans: List<com.zenith.studio.data.models.TextSpanStyleItem>
    ) : WorkspaceIntent
    data class ScanFontTreeUri(val treeUriString: String) : WorkspaceIntent
    data class ImportMultipleFontUris(val uriStrings: List<String>) : WorkspaceIntent
    data class ImportFontFromWebDownload(
        val url: String,
        val userAgent: String = "",
        val contentDisposition: String = "",
        val mimeType: String = ""
    ) : WorkspaceIntent
    data class ImportCustomFxUri(val uriString: String) : WorkspaceIntent
    data class ImportCustomFxManifestString(
        val rawContent: String,
        val fileNameHint: String = "custom_effect.xml"
    ) : WorkspaceIntent
    data class AssignCustomFxThumbnail(
        val effectId: String,
        val imageUriString: String
    ) : WorkspaceIntent
    data class ReplaceActiveImageLayerUri(
        val newUriString: String,
        val newWidth: Float? = null,
        val newHeight: Float? = null
    ) : WorkspaceIntent
    data class InsertOverlayTextureLayer(
        val uriString: String,
        val name: String,
        val blendMode: com.zenith.studio.data.models.LayerBlendMode,
        val opacity: Float = 0.85f
    ) : WorkspaceIntent
    data object ResetActiveLayerErasedStrokes : WorkspaceIntent
    data class UpdateGridDimensionMode(
        val mode: com.zenith.studio.data.models.GridDimensionMode
    ) : WorkspaceIntent
    data class Update3DGridState(
        val transform: (com.zenith.studio.data.models.ThreeDPerspectiveGridState) -> com.zenith.studio.data.models.ThreeDPerspectiveGridState
    ) : WorkspaceIntent
    data object Bake3DGridAsEditableLayer : WorkspaceIntent
    data class SnapActiveLayerTo3DPlane(
        val planeId: String
    ) : WorkspaceIntent
    // Module 2, 3, 7, 9 New Intents
    data class ToggleLayerMultiSelect(val layerId: String) : WorkspaceIntent
    data object ClearMultiSelectedLayers : WorkspaceIntent
    data object DeleteMultiSelectedLayers : WorkspaceIntent
    data object DuplicateMultiSelectedLayers : WorkspaceIntent
    data object MergeMultiSelectedLayers : WorkspaceIntent
    data class ToggleGroupExpanded(val groupId: String) : WorkspaceIntent
    data class UngroupLayerFolder(val groupId: String) : WorkspaceIntent
    data class RenameLayerById(val layerId: String, val newName: String) : WorkspaceIntent
    data class FlipLayerById(val layerId: String, val horizontal: Boolean) : WorkspaceIntent
    data class ConvertLayerShapeBezier(val layerId: String) : WorkspaceIntent
    data class MergeLayerDown(val layerId: String) : WorkspaceIntent
    data class DuplicateLayerById(val layerId: String) : WorkspaceIntent
    data class RasterizeLayerById(val layerId: String) : WorkspaceIntent
    data class RequestReplaceLayerMedia(val layerId: String?) : WorkspaceIntent
    data class SetPdfImportEditableMode(val editable: Boolean) : WorkspaceIntent
    data class SetColorHelperPanelOpen(val open: Boolean) : WorkspaceIntent
    data class SetSwatchesModalOpen(val open: Boolean) : WorkspaceIntent
    data class AddCustomSwatch(val colorArgb: Long) : WorkspaceIntent
    data class RemoveCustomSwatch(val colorArgb: Long) : WorkspaceIntent
    data class AddCustomPaletteSection(val name: String, val colorsArgb: List<Long>) : WorkspaceIntent
    data class RenameCustomPaletteSection(val sectionId: String, val newName: String) : WorkspaceIntent
    data class DeleteCustomPaletteSection(val sectionId: String) : WorkspaceIntent
    data class PasteOcrTextToNotes(val text: String) : WorkspaceIntent
    data class UpdateShapeTexture(
        val enabled: Boolean? = null,
        val assetUri: String? = null,
        val maintainRatio: Boolean? = null,
        val scalePct: Float? = null,
        val offsetXPct: Float? = null,
        val offsetYPct: Float? = null,
        val opacityPct: Float? = null,
        val recordUndo: Boolean = true
    ) : WorkspaceIntent
    data class RequestPickShapeTexture(val layerId: String?) : WorkspaceIntent
    data object RemoveShapeTexture : WorkspaceIntent
    data class SetLayerMaskMode(val layerId: String, val maskMode: com.zenith.studio.data.models.LayerMaskMode) : WorkspaceIntent
    data class ApplyMultiSelectMaskGroup(val maskMode: com.zenith.studio.data.models.LayerMaskMode) : WorkspaceIntent
    data class SetSelectedBezierNodeHandleMode(val handleMode: String) : WorkspaceIntent
    data object StraightenSelectedBezierSegment : WorkspaceIntent
    data class OpenExportDialogForSavedProject(val project: SavedProjectEntity) : WorkspaceIntent
    data class SetLayerImageQualityMode(
        val layerId: String,
        val mode: com.zenith.studio.data.models.ImageQualityMode
    ) : WorkspaceIntent
    data class SetBackgroundProxySizePx(val sizePx: Int) : WorkspaceIntent
    data class InsertRendered3DLayer(
        val uriString: String,
        val modelName: String = "3D Model",
        val name: String = modelName,
        val posX: Float = 0f,
        val posY: Float = 0f,
        val width: Float = 512f,
        val height: Float = 512f
    ) : WorkspaceIntent
    data class OpenText3DStudio(
        val editingLayerId: String? = null,
        val initialStateJson: String? = null
    ) : WorkspaceIntent
    data object CloseText3DStudio : WorkspaceIntent
    data class CommitRendered3DTextLayer(
        val uriString: String,
        val displayName: String,
        val posX: Float,
        val posY: Float,
        val width: Float,
        val height: Float,
        val text3DStateJson: String,
        val replaceLayerId: String? = null
    ) : WorkspaceIntent
    data class OpenProcedural3DStudio(
        val editingLayerId: String? = null,
        val initialStateJson: String? = null,
        val openCodeDrawerInitially: Boolean = false
    ) : WorkspaceIntent
    data object CloseProcedural3DStudio : WorkspaceIntent
    data class CommitProcedural3DLayer(
        val uriString: String,
        val originalSourceUri: String,
        val displayName: String,
        val posX: Float,
        val posY: Float,
        val width: Float,
        val height: Float,
        val procedural3DStateJson: String,
        val replaceLayerId: String? = null
    ) : WorkspaceIntent
    data class SetBottomBarRetracted(val retracted: Boolean) : WorkspaceIntent
    data class UpdateActiveSnapGuides(val guides: List<SnapGuideLine>) : WorkspaceIntent
    data object ClearPipelineState : WorkspaceIntent
    data object RetryLastPipelineAction : WorkspaceIntent

    // Modular Inspector, Quick Layers, Optimization Popover, & Granular Copy/Paste Intents
    data class OpenInspectorHub(val page: Int = 0) : WorkspaceIntent
    data class OpenInspectorPanel(
        val sheet: BottomInspectorSheet,
        val subTab: String = ""
    ) : WorkspaceIntent
    data object BackToInspectorHub : WorkspaceIntent
    data object CollapseInspector : WorkspaceIntent
    data class OpenLayersSheet(val anchor: LayersSheetAnchor) : WorkspaceIntent
    data object CloseLayersSheet : WorkspaceIntent
    data class SetOptimizationPopoverOpen(val open: Boolean) : WorkspaceIntent
    data class SetFullScreenColorWheelOpen(val open: Boolean) : WorkspaceIntent
    data class SetCopyEffectsModalOpen(val open: Boolean) : WorkspaceIntent
    data class CopyLayerStyle(val layerId: String) : WorkspaceIntent
    data class PasteLayerStyle(
        val targetLayerId: String,
        val target: PasteStyleTarget
    ) : WorkspaceIntent
    data class CopySelectedEffects(
        val layerId: String,
        val selectedEffectIds: Set<String>
    ) : WorkspaceIntent
    data class PasteCopiedEffects(val targetLayerId: String) : WorkspaceIntent

    // 4-Side Independent Edge-Clipping Pop-Out Mask Intents
    data class SetSelectiveMaskWindowOpen(val open: Boolean) : WorkspaceIntent
    data class ToggleSelectiveMaskEdge(val edge: String) : WorkspaceIntent
    data class ApplyPopOutMaskEdges(val edges: com.zenith.studio.data.models.PopOutMaskEdges) : WorkspaceIntent
    data class SetSelectiveMaskClipAll(val clipAll: Boolean) : WorkspaceIntent
    data object ResetSelectiveMask : WorkspaceIntent
    data class UpdatePopOutMaskParams(
        val featherPx: Float? = null,
        val edgeOffsetPx: Float? = null,
        val commitUndo: Boolean = true
    ) : WorkspaceIntent

    // Phase 6: Upgraded Shape Builder (Planar Faces + Live Knockout & Fillet) Intents
    data class SetShapeBuilderWorkflowMode(val mode: ShapeBuilderWorkflowMode) : WorkspaceIntent
    data class SetShapeBuilderFloating(val floating: Boolean) : WorkspaceIntent
    data class SetShapeBuilderRoundCornersMode(val enabled: Boolean) : WorkspaceIntent
    data class SetShapeBuilderFilletRadius(val radiusPx: Float) : WorkspaceIntent
    data object CloseShapeBuilderTool : WorkspaceIntent
    data class ApplyVertexCornerFillet(val radiusPx: Float, val commitUndo: Boolean = true) : WorkspaceIntent
    data class CreateLiveCompoundGroup(
        val op: com.zenith.studio.data.models.LiveCompoundOp = com.zenith.studio.data.models.LiveCompoundOp.SUBTRACT,
        val filletRadiusPx: Float = 30f
    ) : WorkspaceIntent
    data class UpdateLiveCompoundGroup(
        val op: com.zenith.studio.data.models.LiveCompoundOp? = null,
        val filletEnabled: Boolean? = null,
        val filletRadiusPx: Float? = null,
        val editChildrenMode: Boolean? = null,
        val commitUndo: Boolean = true
    ) : WorkspaceIntent
    data object AddCutoutBlockToLiveCompound : WorkspaceIntent
    data object DuplicateSelectedLiveCompoundChild : WorkspaceIntent
    data object BakeLiveCompoundGroupToStaticPath : WorkspaceIntent
    data object OpenPenEditPointsForActiveLayer : WorkspaceIntent
}


