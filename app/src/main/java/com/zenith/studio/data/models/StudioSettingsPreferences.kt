package com.zenith.studio.data.models

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.example.ui.theme.StudioThemePreset

enum class SettingsSubTab(val id: String, val label: String) {
    APPEARANCE("appearance", "Appearance"),
    CANVAS_GRID("canvas_grid", "Canvas & Grid"),
    EXPORT_HISTORY("export_history", "Export & History"),
    PERFORMANCE("performance", "Performance")
}

enum class UiFontPreset(val id: String, val label: String) {
    SYSTEM_DEFAULT("system_default", "System Default"),
    INTER_SANS("inter_sans", "Inter / Sans Studio"),
    JETBRAINS_MONO("jetbrains_mono", "JetBrains Mono"),
    SPACE_GROTESK("space_grotesk", "Space Grotesk"),
    CUSTOM("custom", "Custom Installed Font");

    companion object {
        fun fromId(id: String?): UiFontPreset =
            entries.firstOrNull { it.id == id } ?: SPACE_GROTESK
    }
}

enum class UiFontScale(val id: String, val label: String, val scaleFactor: Float) {
    SMALL("small_90", "Small (90%)", 0.90f),
    DEFAULT("default_100", "Default (100%)", 1.00f),
    LARGE("large_110", "Large (110%)", 1.10f);

    companion object {
        fun fromId(id: String?): UiFontScale =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

enum class GridVisualStyle(val id: String, val label: String) {
    LINES("lines", "Lines"),
    DOTS("dots", "Dots"),
    CROSSHAIRS("crosshairs", "Crosshairs");

    companion object {
        fun fromId(id: String?): GridVisualStyle =
            entries.firstOrNull { it.id == id } ?: LINES
    }
}

enum class RulerUnitOption(val id: String, val label: String) {
    PX("px", "px"),
    DP("dp", "dp"),
    MM("mm", "mm"),
    IN("in", "in");

    fun toMeasurementUnit(): MeasurementUnit = when (this) {
        PX, DP -> MeasurementUnit.PIXELS
        MM -> MeasurementUnit.CENTIMETERS
        IN -> MeasurementUnit.INCHES
    }

    companion object {
        fun fromId(id: String?): RulerUnitOption =
            entries.firstOrNull { it.id == id } ?: PX
    }
}

enum class CanvasCheckerStyle(val id: String, val label: String) {
    DARK_CHECKER("dark_checker", "Dark Checker"),
    LIGHT_CHECKER("light_checker", "Light Checker"),
    SOLID_THEME("solid_theme", "Solid Theme");

    companion object {
        fun fromId(id: String?): CanvasCheckerStyle =
            entries.firstOrNull { it.id == id } ?: DARK_CHECKER
    }
}

enum class DefaultExportFormatOption(val id: String, val label: String) {
    PNG("png", "PNG"),
    JPG("jpg", "JPG"),
    WEBP("webp", "WebP"),
    SVG("svg", "SVG");

    companion object {
        fun fromId(id: String?): DefaultExportFormatOption =
            entries.firstOrNull { it.id == id } ?: PNG
    }
}

enum class ExportScaleOption(val id: String, val label: String, val multiplier: Float, val dpiHint: Int) {
    SCALE_1X("1x", "1x (72 DPI)", 1f, 72),
    SCALE_2X("2x", "2x (144 DPI)", 2f, 144),
    SCALE_3X("3x", "3x (300 DPI)", 3f, 300),
    SCALE_4X("4x", "4x (Ultra)", 4f, 600);

    companion object {
        fun fromId(id: String?): ExportScaleOption =
            entries.firstOrNull { it.id == id } ?: SCALE_1X
    }
}

enum class AutoSaveIntervalOption(val id: String, val label: String, val intervalSeconds: Int) {
    OFF("off", "Off", 0),
    SEC_30("30s", "30s", 30),
    MIN_1("1m", "1m", 60),
    MIN_5("5m", "5m", 300);

    companion object {
        fun fromId(id: String?): AutoSaveIntervalOption =
            entries.firstOrNull { it.id == id } ?: SEC_30
    }
}

enum class AntiAliasingQuality(val id: String, val label: String) {
    FAST("fast", "Fast"),
    BALANCED("balanced", "Balanced"),
    CRISP_SUBPIXEL("crisp_subpixel", "Crisp Subpixel");

    companion object {
        fun fromId(id: String?): AntiAliasingQuality =
            entries.firstOrNull { it.id == id } ?: CRISP_SUBPIXEL
    }
}

enum class RotationSnapIncrement(val id: String, val label: String, val stepDegrees: Float) {
    FREE("free_0", "Free (0°)", 0f),
    STEPS_15("steps_15", "15° Steps", 15f),
    STEPS_45("steps_45", "45° Steps", 45f);

    companion object {
        fun fromId(id: String?): RotationSnapIncrement =
            entries.firstOrNull { it.id == id } ?: STEPS_15
    }
}

/**
 * Deterministic discriminated union / state machine for the Custom Font Installer.
 */
@Immutable
sealed interface CustomFontInstallState {
    data object Idle : CustomFontInstallState
    data class Validating(val fileName: String) : CustomFontInstallState
    data class LoadingFont(val fileName: String) : CustomFontInstallState
    data class Success(
        val fontItem: FontAssetItem,
        val formatBadge: String,
        val sizeKb: Int
    ) : CustomFontInstallState
    data class Failure(val errorReason: String) : CustomFontInstallState
}

@Immutable
data class StudioPreferencesState(
    val activeSubTab: SettingsSubTab = SettingsSubTab.APPEARANCE,
    // Appearance & Typography
    val uiFontPreset: UiFontPreset = UiFontPreset.SPACE_GROTESK,
    val activeCustomUiFontId: String? = null,
    val activeCustomUiFontPath: String? = null,
    val uiFontScale: UiFontScale = UiFontScale.DEFAULT,
    // UI Chrome, Borders & Bar Geometry Studio (Module 4)
    val showUiBorders: Boolean = true,
    val uiBorderThicknessPx: Float = 1.0f, // 0.0f..3.0f, step 0.5f
    val uiBorderOpacityPct: Int = 100, // 0..100
    val uiButtonCornerRadiusPx: Int = 8, // 0..24
    val uiCardCornerRadiusPx: Int = 12, // 0..32
    val uiSidebarWidthPx: Int = 44, // 42..84
    val uiTopBarHeightPx: Int = 40, // 38..68
    val uiBottomBarHeightPx: Int = 44, // 38..72
    val uiToolbarIconSizePx: Int = 16, // 12..26
    val showSidebarToolLabels: Boolean = true,
    val sidebarLabelFontScalePct: Int = 100, // 75..120
    // Canvas & Grid
    val defaultGridColumns: Int = 3,
    val defaultGridRows: Int = 3,
    val gridVisualStyle: GridVisualStyle = GridVisualStyle.LINES,
    val gridOpacityPct: Int = 20,
    val smartGuidesSnapping: Boolean = true,
    val snapTolerancePx: Int = 8,
    val rulerUnit: RulerUnitOption = RulerUnitOption.PX,
    val showCanvasRulersAndBleed: Boolean = false,
    val canvasCheckerStyle: CanvasCheckerStyle = CanvasCheckerStyle.DARK_CHECKER,
    // Export & History
    val defaultExportFormat: DefaultExportFormatOption = DefaultExportFormatOption.PNG,
    val exportQualityPct: Int = 92,
    val defaultExportScale: ExportScaleOption = ExportScaleOption.SCALE_1X,
    val includeTransparentBgDefault: Boolean = true,
    val maxUndoHistorySteps: Int = 50,
    val autoSaveInterval: AutoSaveIntervalOption = AutoSaveIntervalOption.SEC_30,
    // Performance
    val antiAliasingQuality: AntiAliasingQuality = AntiAliasingQuality.CRISP_SUBPIXEL,
    val rotationSnapIncrement: RotationSnapIncrement = RotationSnapIncrement.STEPS_15,
    val backgroundProxySizePx: Int = 512, // 128 = Ultra-Low RAM, 256 = Low, 512 = Balanced
    // Module 3: ibisPaint X-Style Time-Lapse & Process Recorder
    val enableProcessRecording: Boolean = true,
    val defaultTimeLapseTutorialMode: Boolean = false
) {
    fun isAppearanceDefault(
        themePreset: StudioThemePreset,
        customPrimaryArgb: Long?,
        customSurfaceArgb: Long?,
        isToolDockOnRight: Boolean,
        bottomPanelHeightPct: Int
    ): Boolean {
        val d = DEFAULT_STUDIO_SETTINGS
        return themePreset == StudioThemePreset.ZENITH_EMERALD &&
            customPrimaryArgb == null &&
            customSurfaceArgb == null &&
            !isToolDockOnRight &&
            bottomPanelHeightPct == 38 &&
            uiFontPreset == d.uiFontPreset &&
            activeCustomUiFontId == null &&
            uiFontScale == d.uiFontScale &&
            showUiBorders == d.showUiBorders &&
            uiBorderThicknessPx == d.uiBorderThicknessPx &&
            uiBorderOpacityPct == d.uiBorderOpacityPct &&
            uiButtonCornerRadiusPx == d.uiButtonCornerRadiusPx &&
            uiCardCornerRadiusPx == d.uiCardCornerRadiusPx &&
            uiSidebarWidthPx == d.uiSidebarWidthPx &&
            uiTopBarHeightPx == d.uiTopBarHeightPx &&
            uiBottomBarHeightPx == d.uiBottomBarHeightPx &&
            uiToolbarIconSizePx == d.uiToolbarIconSizePx &&
            showSidebarToolLabels == d.showSidebarToolLabels &&
            sidebarLabelFontScalePct == d.sidebarLabelFontScalePct &&
            enableProcessRecording == d.enableProcessRecording &&
            defaultTimeLapseTutorialMode == d.defaultTimeLapseTutorialMode
    }

    fun isCanvasGridDefault(gridCols: Int, gridRows: Int): Boolean {
        val d = DEFAULT_STUDIO_SETTINGS
        return gridCols == 3 &&
            gridRows == 3 &&
            gridVisualStyle == d.gridVisualStyle &&
            gridOpacityPct == d.gridOpacityPct &&
            smartGuidesSnapping == d.smartGuidesSnapping &&
            snapTolerancePx == d.snapTolerancePx &&
            rulerUnit == d.rulerUnit &&
            showCanvasRulersAndBleed == d.showCanvasRulersAndBleed &&
            canvasCheckerStyle == d.canvasCheckerStyle
    }

    fun isExportHistoryDefault(): Boolean {
        val d = DEFAULT_STUDIO_SETTINGS
        return defaultExportFormat == d.defaultExportFormat &&
            exportQualityPct == d.exportQualityPct &&
            defaultExportScale == d.defaultExportScale &&
            includeTransparentBgDefault == d.includeTransparentBgDefault &&
            maxUndoHistorySteps == d.maxUndoHistorySteps &&
            autoSaveInterval == d.autoSaveInterval
    }

    fun isPerformanceDefault(isLowRamMode: Boolean): Boolean {
        val d = DEFAULT_STUDIO_SETTINGS
        return !isLowRamMode &&
            antiAliasingQuality == d.antiAliasingQuality &&
            rotationSnapIncrement == d.rotationSnapIncrement &&
            backgroundProxySizePx == d.backgroundProxySizePx
    }
}

val DEFAULT_STUDIO_SETTINGS = StudioPreferencesState()

object StudioPreferencesPersistence {

    fun load(prefs: SharedPreferences): StudioPreferencesState {
        return runCatching {
            val d = DEFAULT_STUDIO_SETTINGS
            StudioPreferencesState(
                activeSubTab = SettingsSubTab.APPEARANCE,
                uiFontPreset = UiFontPreset.fromId(prefs.getString("ui_font_preset", d.uiFontPreset.id)),
                activeCustomUiFontId = prefs.getString("active_custom_ui_font_id", null)?.takeIf { it.isNotBlank() },
                activeCustomUiFontPath = prefs.getString("active_custom_ui_font_path", null)?.takeIf { it.isNotBlank() },
                uiFontScale = UiFontScale.fromId(prefs.getString("ui_font_scale", d.uiFontScale.id)),
                showUiBorders = prefs.getBoolean("show_ui_borders", d.showUiBorders),
                uiBorderThicknessPx = prefs.getFloat("ui_border_thickness_px", d.uiBorderThicknessPx).coerceIn(0f, 3f),
                uiBorderOpacityPct = prefs.getInt("ui_border_opacity_pct", d.uiBorderOpacityPct).coerceIn(0, 100),
                uiButtonCornerRadiusPx = prefs.getInt("ui_button_corner_radius_px", d.uiButtonCornerRadiusPx).coerceIn(0, 24),
                uiCardCornerRadiusPx = prefs.getInt("ui_card_corner_radius_px", d.uiCardCornerRadiusPx).coerceIn(0, 32),
                uiSidebarWidthPx = prefs.getInt("ui_sidebar_width_px", d.uiSidebarWidthPx).coerceIn(42, 84),
                uiTopBarHeightPx = prefs.getInt("ui_top_bar_height_px", d.uiTopBarHeightPx).coerceIn(38, 68),
                uiBottomBarHeightPx = prefs.getInt("ui_bottom_bar_height_px", d.uiBottomBarHeightPx).coerceIn(38, 72),
                uiToolbarIconSizePx = prefs.getInt("ui_toolbar_icon_size_px", d.uiToolbarIconSizePx).coerceIn(12, 26),
                showSidebarToolLabels = prefs.getBoolean("show_sidebar_tool_labels", d.showSidebarToolLabels),
                sidebarLabelFontScalePct = prefs.getInt("sidebar_label_font_scale_pct", d.sidebarLabelFontScalePct).coerceIn(75, 120),
                defaultGridColumns = prefs.getInt("default_grid_columns", d.defaultGridColumns).coerceIn(1, 24),
                defaultGridRows = prefs.getInt("default_grid_rows", d.defaultGridRows).coerceIn(1, 24),
                gridVisualStyle = GridVisualStyle.fromId(prefs.getString("grid_visual_style", d.gridVisualStyle.id)),
                gridOpacityPct = prefs.getInt("grid_opacity_pct", d.gridOpacityPct).coerceIn(5, 60),
                smartGuidesSnapping = prefs.getBoolean("smart_guides_snapping", d.smartGuidesSnapping),
                snapTolerancePx = prefs.getInt("snap_tolerance_px", d.snapTolerancePx).coerceIn(2, 20),
                rulerUnit = RulerUnitOption.fromId(prefs.getString("ruler_unit_option", d.rulerUnit.id)),
                showCanvasRulersAndBleed = prefs.getBoolean("show_canvas_rulers_bleed", d.showCanvasRulersAndBleed),
                canvasCheckerStyle = CanvasCheckerStyle.fromId(prefs.getString("canvas_checker_style", d.canvasCheckerStyle.id)),
                defaultExportFormat = DefaultExportFormatOption.fromId(prefs.getString("default_export_format", d.defaultExportFormat.id)),
                exportQualityPct = prefs.getInt("export_quality_pct", d.exportQualityPct).coerceIn(60, 100),
                defaultExportScale = ExportScaleOption.fromId(prefs.getString("default_export_scale", d.defaultExportScale.id)),
                includeTransparentBgDefault = prefs.getBoolean("include_transparent_bg_default", d.includeTransparentBgDefault),
                maxUndoHistorySteps = prefs.getInt("max_undo_history_steps", d.maxUndoHistorySteps).coerceIn(15, 100),
                autoSaveInterval = AutoSaveIntervalOption.fromId(prefs.getString("auto_save_interval", d.autoSaveInterval.id)),
                antiAliasingQuality = AntiAliasingQuality.fromId(prefs.getString("anti_aliasing_quality", d.antiAliasingQuality.id)),
                rotationSnapIncrement = RotationSnapIncrement.fromId(prefs.getString("rotation_snap_increment", d.rotationSnapIncrement.id)),
                backgroundProxySizePx = prefs.getInt("background_proxy_size_px", d.backgroundProxySizePx).coerceIn(128, 1024),
                enableProcessRecording = prefs.getBoolean("enable_process_recording", d.enableProcessRecording),
                defaultTimeLapseTutorialMode = prefs.getBoolean("default_timelapse_tutorial_mode", d.defaultTimeLapseTutorialMode)
            )
        }.getOrDefault(DEFAULT_STUDIO_SETTINGS)
    }

    fun save(prefs: SharedPreferences, state: StudioPreferencesState) {
        prefs.edit().apply {
            putString("ui_font_preset", state.uiFontPreset.id)
            if (state.activeCustomUiFontId != null) {
                putString("active_custom_ui_font_id", state.activeCustomUiFontId)
            } else {
                remove("active_custom_ui_font_id")
            }
            if (state.activeCustomUiFontPath != null) {
                putString("active_custom_ui_font_path", state.activeCustomUiFontPath)
            } else {
                remove("active_custom_ui_font_path")
            }
            putString("ui_font_scale", state.uiFontScale.id)
            putBoolean("show_ui_borders", state.showUiBorders)
            putFloat("ui_border_thickness_px", state.uiBorderThicknessPx)
            putInt("ui_border_opacity_pct", state.uiBorderOpacityPct)
            putInt("ui_button_corner_radius_px", state.uiButtonCornerRadiusPx)
            putInt("ui_card_corner_radius_px", state.uiCardCornerRadiusPx)
            putInt("ui_sidebar_width_px", state.uiSidebarWidthPx)
            putInt("ui_top_bar_height_px", state.uiTopBarHeightPx)
            putInt("ui_bottom_bar_height_px", state.uiBottomBarHeightPx)
            putInt("ui_toolbar_icon_size_px", state.uiToolbarIconSizePx)
            putBoolean("show_sidebar_tool_labels", state.showSidebarToolLabels)
            putInt("sidebar_label_font_scale_pct", state.sidebarLabelFontScalePct)
            putInt("default_grid_columns", state.defaultGridColumns)
            putInt("default_grid_rows", state.defaultGridRows)
            putString("grid_visual_style", state.gridVisualStyle.id)
            putInt("grid_opacity_pct", state.gridOpacityPct)
            putBoolean("smart_guides_snapping", state.smartGuidesSnapping)
            putInt("snap_tolerance_px", state.snapTolerancePx)
            putString("ruler_unit_option", state.rulerUnit.id)
            putBoolean("show_canvas_rulers_bleed", state.showCanvasRulersAndBleed)
            putString("canvas_checker_style", state.canvasCheckerStyle.id)
            putString("default_export_format", state.defaultExportFormat.id)
            putInt("export_quality_pct", state.exportQualityPct)
            putString("default_export_scale", state.defaultExportScale.id)
            putBoolean("include_transparent_bg_default", state.includeTransparentBgDefault)
            putInt("max_undo_history_steps", state.maxUndoHistorySteps)
            putString("auto_save_interval", state.autoSaveInterval.id)
            putString("anti_aliasing_quality", state.antiAliasingQuality.id)
            putString("rotation_snap_increment", state.rotationSnapIncrement.id)
            putInt("background_proxy_size_px", state.backgroundProxySizePx)
            putBoolean("enable_process_recording", state.enableProcessRecording)
            putBoolean("default_timelapse_tutorial_mode", state.defaultTimeLapseTutorialMode)
        }.apply()
    }
}

