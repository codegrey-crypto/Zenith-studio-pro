package com.zenith.studio.data.models

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt

enum class MeasurementUnit(val label: String, val suffix: String) {
    PIXELS("PIXELS", "px"),
    INCHES("INCHES", "in"),
    CENTIMETERS("CENTIMETERS", "cm")
}

enum class ColorProfile(val title: String, val subtitle: String) {
    RGB("RGB (DIGITAL DISPLAY)", "Web, Social, Screens"),
    CMYK("CMYK (PHYSICAL PRINT)", "Printers, Books, Press")
}

enum class DpiPreset(val dpi: Int, val label: String, val subtitle: String, val isCustom: Boolean = false) {
    DPI_72(72, "72 DPI", "(Digital/Web)"),
    DPI_150(150, "150 DPI", "(Draft Print)"),
    DPI_300(300, "300 DPI", "(Pro HD Print)"),
    CUSTOM(300, "Custom", "DPI", isCustom = true)
}

enum class GridType(val label: String) {
    SQUARE("Square"),
    GOLDEN_RATIO("Golden Ratio"),
    ISOMETRIC("Isometric"),
    POLAR("Polar")
}

@Immutable
data class CanvasPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val widthPx: Int,
    val heightPx: Int,
    val isCustom: Boolean = false
) {
    companion object {
        val DEFAULT_PRESETS = listOf(
            CanvasPreset("perfect_fit", "Perfect Fit", "1080 x 2178 px", 1080, 2178),
            CanvasPreset("ig_portrait", "4:5 Portrait", "1080 x 1350 px", 1080, 1350),
            CanvasPreset("ig_story", "9:16 Story / Reel", "1080 x 1920 px", 1080, 1920),
            CanvasPreset("square_grid", "1:1 Square", "1080 x 1080 px", 1080, 1080),
            CanvasPreset("fhd_landscape", "16:9 YouTube / HD", "1920 x 1080 px", 1920, 1080),
            CanvasPreset("modern_poster", "Modern Poster", "1200 x 1600 px", 1200, 1600),
            CanvasPreset("classic_3_4", "3:4 Classic Portrait", "1080 x 1440 px", 1080, 1440),
            CanvasPreset("banner_2_1", "2:1 Banner", "2000 x 1000 px", 2000, 1000),
            CanvasPreset("a4_print", "A4 Print (300 DPI)", "2480 x 3508 px", 2480, 3508),
            CanvasPreset("uhd_4k", "4K UHD", "3840 x 2160 px", 3840, 2160),
            CanvasPreset("custom", "Custom Dimensions", "Custom pixels", 1080, 1350, isCustom = true)
        )
    }
}

enum class GridDimensionMode(val label: String) {
    TWO_D("2D Grid"),
    THREE_D("3D Grid")
}

enum class Poster3DPerspectiveArchetype(
    val id: String,
    val label: String,
    val badge: String,
    val description: String
) {
    ROOM_BOX_1PT(
        id = "room_box_1pt",
        label = "Room Box (1-Pt Tunnel)",
        badge = "1-PT ROOM",
        description = "5-plane interior room cage (Back Wall, Floor, Ceiling, Left & Right Walls)"
    ),
    DIAMOND_TUNNEL_45(
        id = "diamond_tunnel_45",
        label = "Diamond Tunnel (45°)",
        badge = "45° ROLL",
        description = "5-plane 1-point corridor rotated 45° for dynamic diamond poster compositions"
    ),
    DEEP_VORTEX_WORMHOLE(
        id = "deep_vortex_wormhole",
        label = "Deep Vortex / Wormhole",
        badge = "WORMHOLE",
        description = "Ultra-small center focal frame with extreme z-axis depth compression"
    ),
    CORNER_ROOM_2PT(
        id = "corner_room_2pt",
        label = "Corner Room (2-Point)",
        badge = "2-PT CORNER",
        description = "Left Wall, Right Wall & Floor meeting along a vertical corner seam with 2 VPs"
    ),
    TOWER_BIRDS_EYE_3PT(
        id = "tower_3pt",
        label = "3-Point Tower / Zenith",
        badge = "3-PT ZENITH",
        description = "3-Point architectural perspective with Left, Right, and Vertical Zenith/Nadir VPs"
    ),
    HORIZON_FLOOR_STAGE(
        id = "horizon_floor_stage",
        label = "Horizon Floor / Stage",
        badge = "STAGE",
        description = "Infinite perspective ground floor & ceiling sky grid converging to horizon"
    );

    val subtitle: String get() = description
}

@Immutable
data class ThreeDPerspectiveGridState(
    val archetype: Poster3DPerspectiveArchetype = Poster3DPerspectiveArchetype.ROOM_BOX_1PT,
    val showBackWall: Boolean = true,
    val showFloor: Boolean = true,
    val showLeftWall: Boolean = true,
    val showRightWall: Boolean = true,
    val showCeiling: Boolean = true,
    val depthSubdivisions: Int = 16,
    val wallSubdivisions: Int = 12,
    val depthCompression: Float = 1.45f,
    val cameraRollDeg: Float = 0f,
    val innerFrameScalePct: Float = 32f,
    val strokeThicknessPx: Float = 1.4f,
    val gridColorArgb: Long = 0xFFFF3B30L,
    val gridOpacity: Float = 0.78f,
    val planeFillEnabled: Boolean = false,
    val planeFillOpacity: Float = 0.35f,
    val planeFillColorArgb: Long = 0xFF6366F1L,
    val editCageHandlesOnCanvas: Boolean = false,
    val constrainDragTo3DGrid: Boolean = false,
    val bakeAsSeparatePlaneShapes: Boolean = false,
    val innerTopLeft: Vec2 = Vec2(0.32f, 0.34f),
    val innerTopRight: Vec2 = Vec2(0.68f, 0.34f),
    val innerBottomRight: Vec2 = Vec2(0.68f, 0.66f),
    val innerBottomLeft: Vec2 = Vec2(0.32f, 0.66f),
    val outerTopLeft: Vec2 = Vec2(0f, 0f),
    val outerTopRight: Vec2 = Vec2(1f, 0f),
    val outerBottomRight: Vec2 = Vec2(1f, 1f),
    val outerBottomLeft: Vec2 = Vec2(0f, 1f),
    val vp1X: Float = 0.50f,
    val vp1Y: Float = 0.50f,
    val vp2X: Float = 1.25f,
    val vp2Y: Float = 0.50f,
    val vp3X: Float = 0.50f,
    val vp3Y: Float = 1.30f
)

@Immutable
data class CanvasConfig(
    val selectedPresetId: String = "perfect_fit",
    val widthPx: Int = 1080,
    val heightPx: Int = 2178,
    val unit: MeasurementUnit = MeasurementUnit.PIXELS,
    val dpiPreset: DpiPreset = DpiPreset.DPI_300,
    val customDpi: Int = 300,
    val colorProfile: ColorProfile = ColorProfile.RGB,
    val lockAspectRatio: Boolean = false,
    val gridEnabled: Boolean = false,
    val gridDimensionMode: GridDimensionMode = GridDimensionMode.TWO_D,
    val activeGridType: GridType = GridType.SQUARE,
    val gridVisualStyle: GridVisualStyle = GridVisualStyle.LINES,
    val gridOpacityPct: Int = 20,
    val gridColumns: Int = 8,
    val gridRows: Int = 8,
    val polarCenterX: Float = 0.5f,
    val polarCenterY: Float = 0.5f,
    val threeDGrid: ThreeDPerspectiveGridState = ThreeDPerspectiveGridState(),
    val rulerEnabled: Boolean = false,
    val snappingEnabled: Boolean = true,
    val magneticSnapThresholdPx: Float = 10f,
    val angleSnapStepDegrees: Float = 15f
) {
    val activeDpi: Int get() = if (dpiPreset == DpiPreset.CUSTOM) customDpi.coerceIn(72, 600) else dpiPreset.dpi
    val gridType: GridType get() = activeGridType
    val snapThresholdPx: Float get() = magneticSnapThresholdPx

    fun formatWidthInUnit(): String = pxToUnitString(widthPx, unit, activeDpi)
    fun formatHeightInUnit(): String = pxToUnitString(heightPx, unit, activeDpi)

    companion object {
        fun pxToUnitString(px: Int, unit: MeasurementUnit, dpi: Int): String {
            return when (unit) {
                MeasurementUnit.PIXELS -> px.toString()
                MeasurementUnit.INCHES -> String.format(java.util.Locale.US, "%.2f", px.toFloat() / dpi.toFloat())
                MeasurementUnit.CENTIMETERS -> String.format(
                    java.util.Locale.US,
                    "%.2f",
                    (px.toFloat() / dpi.toFloat()) * 2.54f
                )
            }
        }

        fun unitValueToPx(value: Float, unit: MeasurementUnit, dpi: Int): Int {
            val rawPx = when (unit) {
                MeasurementUnit.PIXELS -> value
                MeasurementUnit.INCHES -> value * dpi
                MeasurementUnit.CENTIMETERS -> (value / 2.54f) * dpi
            }
            return rawPx.roundToInt().coerceIn(1, 8000)
        }
    }
}
