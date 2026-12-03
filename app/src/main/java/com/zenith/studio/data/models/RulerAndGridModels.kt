package com.zenith.studio.data.models

import androidx.compose.runtime.Immutable

enum class ArtboardPlacementDirection(val label: String) {
    RIGHT("Right"),
    LEFT("Left"),
    BELOW("Below"),
    ABOVE("Above")
}

enum class RulerType(val label: String) {
    HORIZONTAL("Horizontal"),
    VERTICAL("Vertical"),
    DIAGONAL("Diagonal"),
    CIRCULAR("Circular"),
    RADIAL("Radial Starburst"),
    PERSPECTIVE_1PT("1-Point Perspective"),
    PERSPECTIVE_2PT("2-Point Perspective"),
    PERSPECTIVE_3PT("3-Point Perspective"),
    FISHEYE("Fisheye Sphere")
}

@Immutable
data class StudioRuler(
    val id: String,
    val type: RulerType = RulerType.HORIZONTAL,
    val positionX: Float = 540f,
    val positionY: Float = 675f,
    val angleDegrees: Float = 0f,
    val radiusX: Float = 220f,
    val radiusY: Float = 160f,
    val vp1X: Float = 540f,
    val vp1Y: Float = 400f,
    val vp2X: Float = 930f,
    val vp2Y: Float = 400f,
    val vp3X: Float = 540f,
    val vp3Y: Float = 950f,
    val horizonY: Float = 400f,
    val rayCount: Int = 12,
    val isLocked: Boolean = false,
    val isSymmetryEnabled: Boolean = false,
    val colorArgb: Long = 0xFF00E5FF
)

enum class ThreeDMode(val label: String) {
    OFF("Off"),
    PLANE("Plane"),
    EXTRUDE("Extrude"),
    REVOLVE("Revolve"),
    INFLATE("Inflate")
}

enum class ThreeDBevelStyle(val label: String) {
    NONE("None"),
    CLASSIC("Classic"),
    ROUND("Round"),
    CONCAVE("Concave"),
    STEP("Step")
}

enum class ThreeDSideColorMode(val label: String) {
    MATCH_FRONT("Match Front"),
    CUSTOM_COLOR("Custom Color"),
    CUSTOM_GRADIENT("Custom Gradient")
}

enum class ThreeDShadowPosition(val label: String) {
    BEHIND_OBJECT("Behind Object"),
    BELOW_OBJECT("Below Object")
}

@Immutable
data class ThreeDLightItem(
    val id: String = "light_key",
    val name: String = "Key Light",
    val enabled: Boolean = true,
    val rotationDeg: Float = 135f,
    val heightDeg: Float = 45f,
    val colorArgb: Long = 0xFFFFFFFFL,
    val intensity: Float = 0.9f,
    val softness: Float = 0.35f
)

@Immutable
data class ThreeDExtrusionState(
    val enabled: Boolean = false,
    val mode: ThreeDMode = ThreeDMode.EXTRUDE,
    val rotateX: Float = 0f,
    val rotateY: Float = 0f,
    val rotateZ: Float = 0f,
    val extrusionDepth: Float = 30f,
    val extrusionAngle: Float = 135f,
    val perspectiveFov: Float = 800f,
    val twistDeg: Float = 0f,
    val taper: Float = 1f,
    val capSolid: Boolean = true,
    val bevelStyle: ThreeDBevelStyle = ThreeDBevelStyle.CLASSIC,
    val bevelWidth: Float = 4f,
    val bevelHeight: Float = 4f,
    val inflateVolume: Float = 0.65f,
    val inflateBothSides: Boolean = false,
    val revolveAngleDeg: Float = 360f,
    val revolveOffsetPx: Float = 0f,
    val lightAngle: Float = 135f,
    val lightElevation: Float = 45f,
    val ambientEnabled: Boolean = true,
    val ambientLight: Float = 0.4f,
    val specularIntensity: Float = 0.6f,
    val roughness: Float = 0.35f,
    val metallic: Float = 0.1f,
    val clearcoat: Float = 0.25f,
    val useCustomExtrusionColor: Boolean = false,
    val sideColorMode: ThreeDSideColorMode = ThreeDSideColorMode.MATCH_FRONT,
    val extrusionColorArgb: Long = 0xFF059669,
    val sideGradientEndArgb: Long = 0xFF064E3B,
    val useCustomBevelColor: Boolean = false,
    val bevelColorArgb: Long = 0xFF34D399,
    val useCustomFrontColor: Boolean = false,
    val frontColorArgb: Long = 0xFFFFFFFFL,
    val materialTextureUri: String? = null,
    val materialTextureScale: Float = 1f,
    val lights: List<ThreeDLightItem> = listOf(
        ThreeDLightItem(
            id = "light_key",
            name = "Key Light",
            enabled = true,
            rotationDeg = 135f,
            heightDeg = 48f,
            colorArgb = 0xFFFFFFFFL,
            intensity = 0.92f,
            softness = 0.35f
        )
    ),
    val shadowsEnabled: Boolean = true,
    val shadowPosition: ThreeDShadowPosition = ThreeDShadowPosition.BELOW_OBJECT,
    val shadowDistancePx: Float = 18f,
    val shadowSoftness: Float = 0.45f,
    val shadowOpacity: Float = 0.48f,
    val shadowBoundsExpansion: Float = 1.45f
) {
    fun effectiveMode(): ThreeDMode = if (!enabled) ThreeDMode.OFF else mode

    fun activeLights(): List<ThreeDLightItem> =
        if (lights.isEmpty()) {
            listOf(
                ThreeDLightItem(
                    id = "light_key",
                    name = "Key Light",
                    enabled = true,
                    rotationDeg = lightAngle,
                    heightDeg = lightElevation,
                    intensity = 0.9f
                )
            )
        } else {
            lights
        }
}

@Immutable
data class ImageAdjustAndCropState(
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 0f,
    val cropBottom: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val tintColorArgb: Long = 0xFF00E676,
    val tintIntensity: Float = 0f,
    val chromaKeyEnabled: Boolean = false,
    val chromaKeyColorArgb: Long = 0xFF00FF00,
    val chromaKeyTolerance: Float = 0.25f
)
