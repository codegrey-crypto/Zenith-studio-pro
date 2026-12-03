package com.zenith.studio.data.models

import android.graphics.PorterDuff
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.BlendMode

enum class LayerBlendMode(val label: String) {
    // 1. Normal
    NORMAL("Normal"),
    DISSOLVE("Dissolve"),

    // 2. Darken (Neutral: White)
    DARKEN("Darken"),
    MULTIPLY("Multiply"),
    COLOR_BURN("Color Burn"),
    LINEAR_BURN("Linear Burn"),
    DARKER_COLOR("Darker Color"),

    // 3. Lighten (Neutral: Black)
    LIGHTEN("Lighten"),
    SCREEN("Screen"),
    COLOR_DODGE("Color Dodge"),
    LINEAR_DODGE("Linear Dodge (Add)"),
    ADD("Add"),
    LIGHTER_COLOR("Lighter Color"),

    // 4. Contrast (Neutral: 50% Gray)
    OVERLAY("Overlay"),
    SOFT_LIGHT("Soft Light"),
    HARD_LIGHT("Hard Light"),
    VIVID_LIGHT("Vivid Light"),
    LINEAR_LIGHT("Linear Light"),
    PIN_LIGHT("Pin Light"),
    HARD_MIX("Hard Mix"),

    // 5. Inversion (Neutral: Black / White)
    DIFFERENCE("Difference"),
    EXCLUSION("Exclusion"),
    SUBTRACT("Subtract"),
    DIVIDE("Divide"),

    // 6. Component (Non-Separable Rec. 601)
    HUE("Hue"),
    SATURATION("Saturation"),
    COLOR("Color"),
    LUMINOSITY("Luminosity"),

    // 7. Mask / Porter-Duff
    CLEAR("Clear"),
    SRC("Src"),
    DST("Dst"),
    SRC_OVER("Src Over"),
    DST_OVER("Dst Over"),
    SRC_IN("Src In"),
    DST_IN("Dst In"),
    SRC_OUT("Src Out"),
    DST_OUT("Dst Out"),
    SRC_ATOP("Src Atop"),
    DST_ATOP("Dst Atop"),
    XOR("Xor"),
    PLUS_LIGHTER("Plus Lighter"),
    PLUS_DARKER("Plus Darker"),
    MODULATE("Modulate");

    val isSpecial8: Boolean
        get() = com.zenith.studio.effects.blending.BlendModeCatalog.specOf(this).isSpecial8

    val isAssociative: Boolean
        get() = com.zenith.studio.effects.blending.BlendModeCatalog.specOf(this).isAssociative

    fun requiresCustomBlendEngine(fillOpacity: Float = 1f): Boolean {
        if (isSpecial8 && fillOpacity < 0.999f) return true
        return when (this) {
            DISSOLVE,
            LINEAR_BURN,
            DARKER_COLOR,
            LIGHTER_COLOR,
            VIVID_LIGHT,
            LINEAR_LIGHT,
            PIN_LIGHT,
            HARD_MIX,
            SUBTRACT,
            DIVIDE,
            PLUS_DARKER -> true
            MULTIPLY,
            COLOR_BURN,
            COLOR_DODGE,
            SOFT_LIGHT,
            HARD_LIGHT,
            DIFFERENCE,
            EXCLUSION,
            HUE,
            SATURATION,
            COLOR,
            LUMINOSITY -> Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
            else -> false
        }
    }

    fun toComposeBlendMode(): BlendMode = when (this) {
        NORMAL, SRC_OVER -> BlendMode.SrcOver
        DISSOLVE -> BlendMode.SrcOver
        ADD, LINEAR_DODGE, PLUS_LIGHTER -> BlendMode.Plus
        MULTIPLY -> BlendMode.Multiply
        MODULATE -> BlendMode.Modulate
        SCREEN -> BlendMode.Screen
        OVERLAY -> BlendMode.Overlay
        SOFT_LIGHT -> BlendMode.Softlight
        HARD_LIGHT -> BlendMode.Hardlight
        DARKEN, DARKER_COLOR, LINEAR_BURN, PLUS_DARKER -> BlendMode.Darken
        LIGHTEN, LIGHTER_COLOR -> BlendMode.Lighten
        COLOR_BURN -> BlendMode.ColorBurn
        COLOR_DODGE -> BlendMode.ColorDodge
        DIFFERENCE, SUBTRACT -> BlendMode.Difference
        EXCLUSION -> BlendMode.Exclusion
        VIVID_LIGHT, LINEAR_LIGHT, PIN_LIGHT, HARD_MIX -> BlendMode.Hardlight
        DIVIDE -> BlendMode.ColorDodge
        HUE -> BlendMode.Hue
        SATURATION -> BlendMode.Saturation
        COLOR -> BlendMode.Color
        LUMINOSITY -> BlendMode.Luminosity
        CLEAR -> BlendMode.Clear
        SRC -> BlendMode.Src
        DST -> BlendMode.Dst
        DST_OVER -> BlendMode.DstOver
        SRC_IN -> BlendMode.SrcIn
        DST_IN -> BlendMode.DstIn
        SRC_OUT -> BlendMode.SrcOut
        DST_OUT -> BlendMode.DstOut
        SRC_ATOP -> BlendMode.SrcAtop
        DST_ATOP -> BlendMode.DstAtop
        XOR -> BlendMode.Xor
    }

    fun applyToAndroidPaint(paint: android.graphics.Paint) {
        if (this == NORMAL || this == SRC_OVER) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                paint.blendMode = android.graphics.BlendMode.SRC_OVER
            }
            paint.xfermode = null
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            paint.xfermode = null
            paint.blendMode = when (this) {
                NORMAL, SRC_OVER, DISSOLVE -> android.graphics.BlendMode.SRC_OVER
                ADD, LINEAR_DODGE, PLUS_LIGHTER -> android.graphics.BlendMode.PLUS
                MULTIPLY -> android.graphics.BlendMode.MULTIPLY
                MODULATE -> android.graphics.BlendMode.MODULATE
                SCREEN -> android.graphics.BlendMode.SCREEN
                OVERLAY -> android.graphics.BlendMode.OVERLAY
                SOFT_LIGHT -> android.graphics.BlendMode.SOFT_LIGHT
                HARD_LIGHT, VIVID_LIGHT, LINEAR_LIGHT, PIN_LIGHT, HARD_MIX -> android.graphics.BlendMode.HARD_LIGHT
                DARKEN, DARKER_COLOR, LINEAR_BURN, PLUS_DARKER -> android.graphics.BlendMode.DARKEN
                LIGHTEN, LIGHTER_COLOR -> android.graphics.BlendMode.LIGHTEN
                COLOR_BURN -> android.graphics.BlendMode.COLOR_BURN
                COLOR_DODGE, DIVIDE -> android.graphics.BlendMode.COLOR_DODGE
                DIFFERENCE, SUBTRACT -> android.graphics.BlendMode.DIFFERENCE
                EXCLUSION -> android.graphics.BlendMode.EXCLUSION
                HUE -> android.graphics.BlendMode.HUE
                SATURATION -> android.graphics.BlendMode.SATURATION
                COLOR -> android.graphics.BlendMode.COLOR
                LUMINOSITY -> android.graphics.BlendMode.LUMINOSITY
                CLEAR -> android.graphics.BlendMode.CLEAR
                SRC -> android.graphics.BlendMode.SRC
                DST -> android.graphics.BlendMode.DST
                DST_OVER -> android.graphics.BlendMode.DST_OVER
                SRC_IN -> android.graphics.BlendMode.SRC_IN
                DST_IN -> android.graphics.BlendMode.DST_IN
                SRC_OUT -> android.graphics.BlendMode.SRC_OUT
                DST_OUT -> android.graphics.BlendMode.DST_OUT
                SRC_ATOP -> android.graphics.BlendMode.SRC_ATOP
                DST_ATOP -> android.graphics.BlendMode.DST_ATOP
                XOR -> android.graphics.BlendMode.XOR
            }
        } else {
            // Note: On API < 29, PorterDuff.Mode.MULTIPLY is actually kModulate (Cs*Cb, as*ab).
            // True W3C MULTIPLY is routed via BlendTierRouter / CpuBlendEngine!
            val pdMode = when (this) {
                ADD, LINEAR_DODGE, PLUS_LIGHTER -> PorterDuff.Mode.ADD
                MODULATE -> PorterDuff.Mode.MULTIPLY
                SCREEN -> PorterDuff.Mode.SCREEN
                OVERLAY -> PorterDuff.Mode.OVERLAY
                DARKEN -> PorterDuff.Mode.DARKEN
                LIGHTEN -> PorterDuff.Mode.LIGHTEN
                CLEAR -> PorterDuff.Mode.CLEAR
                SRC -> PorterDuff.Mode.SRC
                DST -> PorterDuff.Mode.DST
                DST_OVER -> PorterDuff.Mode.DST_OVER
                SRC_IN -> PorterDuff.Mode.SRC_IN
                DST_IN -> PorterDuff.Mode.DST_IN
                SRC_OUT -> PorterDuff.Mode.SRC_OUT
                DST_OUT -> PorterDuff.Mode.DST_OUT
                SRC_ATOP -> PorterDuff.Mode.SRC_ATOP
                DST_ATOP -> PorterDuff.Mode.DST_ATOP
                XOR -> PorterDuff.Mode.XOR
                else -> PorterDuff.Mode.SRC_OVER
            }
            paint.xfermode = android.graphics.PorterDuffXfermode(pdMode)
        }
    }

    companion object {
        fun fromLabelOrName(raw: String): LayerBlendMode {
            val clean = raw.trim()
            if (clean.isEmpty()) return NORMAL
            val norm = clean.lowercase().replace('-', '_').replace(' ', '_')
            return entries.firstOrNull {
                it.name.equals(clean, ignoreCase = true) ||
                    it.name.equals(norm, ignoreCase = true) ||
                    it.label.equals(clean, ignoreCase = true)
            } ?: when (norm) {
                "linear_dodge", "linear_dodge_(add)", "plus", "add" -> LINEAR_DODGE
                "color_burn", "burn", "colorburn" -> COLOR_BURN
                "linear_burn", "linearburn" -> LINEAR_BURN
                "darker_color", "darkercolor" -> DARKER_COLOR
                "color_dodge", "dodge", "colordodge" -> COLOR_DODGE
                "lighter_color", "lightercolor" -> LIGHTER_COLOR
                "soft_light", "softlight" -> SOFT_LIGHT
                "hard_light", "hardlight" -> HARD_LIGHT
                "vivid_light", "vividlight" -> VIVID_LIGHT
                "linear_light", "linearlight" -> LINEAR_LIGHT
                "pin_light", "pinlight" -> PIN_LIGHT
                "hard_mix", "hardmix" -> HARD_MIX
                "plus_lighter", "pluslighter" -> PLUS_LIGHTER
                "plus_darker", "plusdarker" -> PLUS_DARKER
                "src_over", "srcover" -> SRC_OVER
                "dst_over", "dstover" -> DST_OVER
                "src_in", "srcin" -> SRC_IN
                "dst_in", "dstin" -> DST_IN
                "src_out", "srcout" -> SRC_OUT
                "dst_out", "dstout" -> DST_OUT
                "src_atop", "srcatop" -> SRC_ATOP
                "dst_atop", "dstatop" -> DST_ATOP
                else -> NORMAL
            }
        }
    }
}

enum class FillMode(val label: String) {
    NONE("None"),
    SOLID("Solid"),
    GRADIENT("Gradient"),
    PATTERN("Pattern")
}

enum class GradientPattern(val label: String) {
    LINEAR("Linear"),
    RADIAL("Radial"),
    SWEEP("Sweep"),
    REFLECTED("Reflected"),
    CONCENTRIC("Conic"),
    DIAMOND("Diamond"),
    SPIRAL("Spiral")
}

@Immutable
data class GradientStop(
    val position: Float,
    val colorArgb: Long,
    val opacity: Float = 1f
) {
    fun resolvedAlpha(): Float {
        val rawByte = ((colorArgb ushr 24) and 0xFFL).toInt()
        val byteAlpha = rawByte / 255f
        return when {
            opacity < 0.999f && rawByte == 255 -> opacity.coerceIn(0f, 1f)
            opacity < 0.999f && kotlin.math.abs(byteAlpha - opacity) < 0.02f -> opacity.coerceIn(0f, 1f)
            rawByte < 255 && opacity >= 0.999f -> byteAlpha.coerceIn(0f, 1f)
            else -> (opacity * byteAlpha).coerceIn(0f, 1f)
        }
    }
}

@Immutable
data class FillStyle(
    val mode: FillMode = FillMode.SOLID,
    val solidColorArgb: Long = 0xFF0F172A,
    val opacity: Float = 1f,
    val gradientPattern: GradientPattern = GradientPattern.LINEAR,
    val gradientAngle: Float = 0f,
    val gradientScale: Float = 1f,
    val gradientStartX: Float = 0.15f,
    val gradientStartY: Float = 0.15f,
    val gradientEndX: Float = 0.85f,
    val gradientEndY: Float = 0.85f,
    val radialOuterRadiusRatio: Float = 1.0f,
    val radialInnerCoreRatio: Float = 0.0f,
    val radialAspectRatio: Float = 1.0f,
    val sweepStartAngleDeg: Float = 0.0f,
    val sweepArcSpanDeg: Float = 360.0f,
    val sweepSmoothSeam: Boolean = false,
    val reflectedRepeatCount: Float = 1.0f,
    val stops: List<GradientStop> = listOf(
        GradientStop(0f, 0xFFFF3D57),
        GradientStop(1f, 0xFF00E5FF)
    ),
    val selectedStopIndex: Int = 0,
    val gradientInterpolationSpace: com.zenith.studio.domain.color.GradientInterpolationSpace =
        com.zenith.studio.domain.color.GradientInterpolationSpace.SRGB
)

enum class BorderStrokeType(val label: String) {
    INSIDE("INSIDE"),
    CENTER("CENTER"),
    OUTSIDE("OUTSIDE"),
    INNER_BORDER("Inner Border"),
    OUTER_BORDER("Outer Border"),
    INNER_STROKE("Inner Stroke"),
    OUTER_STROKE("Outer Stroke")
}

enum class BorderShadowKind(val label: String) {
    BORDER("Border"),
    STROKE("Stroke"),
    SHADOW("Shadow"),
    COMBINED("Borders & Shadows")
}

enum class ShadowTypeMode(val label: String, val shortBadge: String) {
    DROP_SHADOW("Drop Shadow (Standard Gaussian)", "Drop"),
    INNER_SHADOW("Inner Shadow (Inset Cavity)", "Inner"),
    LONG_SHADOW("Long Shadow (Zenith Directional Extrusion)", "Long Shadow"),
    PERSPECTIVE_CAST("Perspective / Ground Cast Shadow", "Perspective Cast"),
    RETRO_BLOCK("Retro Block / Neobrutalist Hard Shadow", "Retro Block"),
    CURVED_PAPER_LIFT("Curved / Lifted Paper Corner Shadow", "Paper Lift"),
    SMOOTH_MULTI_ELEVATION("Smooth Multi-Elevation Shadow (Ambient + Key Pro)", "Multi-Elevation");

    companion object {
        fun fromWireValue(raw: String?): ShadowTypeMode {
            if (raw.isNullOrBlank()) return DROP_SHADOW
            val clean = raw.trim()
            return entries.firstOrNull {
                it.name.equals(clean, ignoreCase = true) ||
                    it.label.equals(clean, ignoreCase = true) ||
                    it.shortBadge.equals(clean, ignoreCase = true)
            } ?: when (clean.lowercase()) {
                "inner", "inner_shadow" -> INNER_SHADOW
                "long", "long_shadow" -> LONG_SHADOW
                "perspective", "perspective_cast", "ground_cast" -> PERSPECTIVE_CAST
                "retro", "retro_block", "neobrutalist" -> RETRO_BLOCK
                "curved", "paper", "paper_lift", "curved_paper_lift" -> CURVED_PAPER_LIFT
                "multi", "smooth_multi", "smooth_multi_elevation", "multi_elevation" -> SMOOTH_MULTI_ELEVATION
                else -> DROP_SHADOW
            }
        }
    }
}

enum class LongShadowFadeType(val id: Int, val label: String) {
    EXACT(0, "Exact (Along Shadow Angle)"),
    ANGLE(1, "Angle"),
    X_AXIS(2, "X (Horizontal)"),
    Y_AXIS(3, "Y (Vertical)");

    companion object {
        fun fromIdOrName(raw: String?): LongShadowFadeType {
            if (raw.isNullOrBlank()) return EXACT
            return entries.firstOrNull {
                it.name.equals(raw.trim(), ignoreCase = true) ||
                    it.id.toString() == raw.trim()
            } ?: EXACT
        }
    }
}

enum class ImageQualityMode(val wireValue: String, val label: String, val shortBadge: String) {
    AUTO_LOW_PROXY("auto_low_proxy", "Proxy Mode (Fast)", "Proxy"),
    HD_ORIGINAL("hd_original", "HD Focus (100% Original Quality)", "HD Focus");

    companion object {
        fun fromWireValue(raw: String?): ImageQualityMode {
            return if (raw?.trim()?.lowercase() == "hd_original" || raw?.trim()?.uppercase() == "HD_ORIGINAL") {
                HD_ORIGINAL
            } else {
                AUTO_LOW_PROXY
            }
        }
    }
}

enum class ShadowZOrderMode(val label: String) {
    BEHIND_BORDER("Behind Border (Standard)"),
    OVER_BORDER("Over Border (3D Cutout)")
}

@Immutable
data class BorderShadowItem(
    val id: String,
    val name: String = "Borders & Shadows FX #1",
    val enabled: Boolean = true,
    val isExpanded: Boolean = true,
    val itemKind: BorderShadowKind = BorderShadowKind.COMBINED,
    val shadowType: ShadowTypeMode = ShadowTypeMode.DROP_SHADOW,
    val shadowZOrder: ShadowZOrderMode = ShadowZOrderMode.BEHIND_BORDER,
    // 1. Drop Shadow parameters
    val dropShadowEnabled: Boolean = true,
    val shadowDistancePx: Float = 10f,
    val shadowRadius: Float = 16f,
    val shadowAngleDegrees: Float = 45f,
    val shadowEdgeHardness: Float = 0.0f,
    val shadowSpread: Float = 0.0f,
    val shadowScaleZoom: Float = 1.0f,
    val shadowOpacity: Float = 0.75f,
    val shadowOffsetX: Float = 7f,
    val shadowOffsetY: Float = 7f,
    val shadowUseGradient: Boolean = false,
    val shadowColorArgb: Long = 0xFF000000,
    val shadowEndColorArgb: Long = 0xFF059669,
    val shadowGradientAngle: Float = 45f,
    val shadowGradientPattern: GradientPattern = GradientPattern.LINEAR,
    val shadowStops: List<GradientStop> = emptyList(),
    val shadowGradientStartX: Float = 0.15f,
    val shadowGradientStartY: Float = 0.15f,
    val shadowGradientEndX: Float = 0.85f,
    val shadowGradientEndY: Float = 0.85f,
    val shadowSelectedStopIndex: Int = 0,
    // 2. Inner Shadow parameters
    val innerShadowEnabled: Boolean = false,
    val innerDistancePx: Float = 6f,
    val innerRadius: Float = 12f,
    val innerAngleDegrees: Float = 135f,
    val innerChoke: Float = 0.15f,
    val innerOpacity: Float = 0.65f,
    val innerUseGradient: Boolean = false,
    val innerColorArgb: Long = 0xFF000000,
    val innerEndColorArgb: Long = 0xFF00E5FF,
    val innerGradientAngle: Float = 45f,
    val innerGradientPattern: GradientPattern = GradientPattern.LINEAR,
    val innerStops: List<GradientStop> = emptyList(),
    val innerGradientStartX: Float = 0.15f,
    val innerGradientStartY: Float = 0.15f,
    val innerGradientEndX: Float = 0.85f,
    val innerGradientEndY: Float = 0.85f,
    val innerSelectedStopIndex: Int = 0,
    // 3. Long Shadow (Zenith Directional Extrusion) parameters
    val longShadowSize: Float = 0.150f, // 0.000f..1.000f normalized diagonal length
    val longShadowAngle: Float = 45f, // 0f..360f
    val longShadowAngleDegrees: Float = 45f, // 0f..360f
    val longShadowColorArgb: Long = 0xFF000000,
    val longShadowAlpha: Float = 0.25f, // 0f..1f (default 25%)
    val longShadowSolidity: Float = 1.00f, // 0f..1f (default 100%)
    val longShadowFill: Float = 1.00f, // 0f..1f (default 100%, 0% = shadow only knockout)
    val longShadowFade: Float = 0.00f, // 0f..1f (default 0%)
    val longShadowFadeType: LongShadowFadeType = LongShadowFadeType.EXACT,
    // 4. Perspective / Ground Cast Shadow parameters
    val perspectiveSkewX: Float = 25f, // -75f..75f
    val perspectiveScaleY: Float = 0.50f, // 0.10f..1.50f (10%..150%)
    val perspectiveNearBlurPx: Float = 2f, // 0f..30f
    val perspectiveFarBlurPx: Float = 36f, // 0f..120f
    val perspectiveHorizonFade: Float = 0.75f, // 0f..1f
    // 5. Retro Block / Neobrutalist Hard Shadow parameters
    val retroExtrusionDepthPx: Float = 16f, // 2f..80f
    val retroOutlineWidthPx: Float = 2f, // 0f..16f
    val retroOffsetX: Float = 14f, // -100f..100f
    val retroOffsetY: Float = 14f, // -100f..100f
    val retroConnectCorners: Boolean = true, // 3D Extrude vs Floating Copy
    val retroOutlineThicknessPx: Float = 0f, // 0f..16f
    val retroOutlineColorArgb: Long = 0xFF0F172A,
    // 6. Curved / Lifted Paper Corner Shadow parameters
    val paperLiftBow: Float = 0.55f, // 0.05f..1.00f
    val paperLiftDistancePx: Float = 22f, // 4f..80f
    val paperArchTightness: Float = 0.45f, // 0.10f..0.90f
    val paperCurlArchDepthPx: Float = 28f, // 5f..80f
    val paperCornerDropOffsetPx: Float = 18f, // 4f..60f
    val paperCornerBlurPx: Float = 24f, // 4f..60f
    // 7. Smooth Multi-Elevation Shadow (Ambient + Key Pro) parameters
    val elevationLevelDp: Float = 24f, // 2f..80f
    val ambientSoftness: Float = 0.70f, // 0.10f..1.50f
    val keyUmbraDarkness: Float = 0.45f, // 0.05f..1.00f
    val multiElevationHeight: Float = 24f, // 1f..100f
    val multiLightDirectionDeg: Float = 135f, // 0f..360f
    val multiColorTintSpread: Float = 0.30f, // 0f..1f
    // 8. Borders & Strokes parameters
    val strokeEnabled: Boolean = false,
    val borderType: BorderStrokeType = BorderStrokeType.OUTSIDE,
    val strokeWidth: Float = 4f,
    val borderCornerRadius: Float = 16f,
    val strokeOpacity: Float = 1.0f,
    val strokeUseGradient: Boolean = false,
    val strokeColorArgb: Long = 0xFF22C55E,
    val strokeEndColorArgb: Long = 0xFF00E5FF,
    val strokeGradientAngle: Float = 45f,
    val strokeGradientPattern: GradientPattern = GradientPattern.LINEAR,
    val strokeStops: List<GradientStop> = emptyList(),
    val strokeGradientStartX: Float = 0.15f,
    val strokeGradientStartY: Float = 0.15f,
    val strokeGradientEndX: Float = 0.85f,
    val strokeGradientEndY: Float = 0.85f,
    val strokeSelectedStopIndex: Int = 0,
    val strokePosition: Int = 0, // 0=Outside, 1=Center, 2=Inside
    val outerGlowEnabled: Boolean = false,
    val innerGlowEnabled: Boolean = false,
    val bevelEnabled: Boolean = false,
    val bevelDepth: Float = 50f,
    val dashLength: Float = 0f,
    val dashGap: Float = 0f,
    val borderOffsetX: Float = 0f,
    val borderOffsetY: Float = 0f,
    val strokeTrimStart: Float = 0f,
    val strokeTrimEnd: Float = 1f,
    val strokeTrimOffset: Float = 0f,
    val strokeCapStyle: Int = 1, // 0=Butt, 1=Round, 2=Square
    val strokeJoinStyle: Int = 1 // 0=Miter, 1=Round, 2=Bevel
) {
    fun resolvedStrokeStops(): List<GradientStop> {
        return if (strokeStops.size >= 2) strokeStops.sortedBy { it.position } else listOf(
            GradientStop(0f, strokeColorArgb),
            GradientStop(1f, strokeEndColorArgb)
        )
    }

    fun resolvedShadowStops(): List<GradientStop> {
        return if (shadowStops.size >= 2) shadowStops.sortedBy { it.position } else listOf(
            GradientStop(0f, shadowColorArgb),
            GradientStop(1f, shadowEndColorArgb)
        )
    }

    fun resolvedInnerStops(): List<GradientStop> {
        return if (innerStops.size >= 2) innerStops.sortedBy { it.position } else listOf(
            GradientStop(0f, innerColorArgb),
            GradientStop(1f, innerEndColorArgb)
        )
    }

    fun hasActiveCanvasGradient(): Boolean {
        if (!enabled) return false
        return when (effectiveKind()) {
            BorderShadowKind.BORDER, BorderShadowKind.STROKE -> strokeUseGradient
            else -> if (shadowType == ShadowTypeMode.INNER_SHADOW || (innerShadowEnabled && !dropShadowEnabled)) {
                innerUseGradient
            } else {
                shadowUseGradient
            }
        }
    }

    fun effectiveKind(): BorderShadowKind = when {
        itemKind != BorderShadowKind.COMBINED -> itemKind
        strokeEnabled && !dropShadowEnabled && !innerShadowEnabled -> BorderShadowKind.BORDER
        else -> BorderShadowKind.SHADOW
    }

    fun isBorderOrStroke(): Boolean {
        val k = effectiveKind()
        return k == BorderShadowKind.BORDER || k == BorderShadowKind.STROKE
    }

    /**
     * Resolves canonical placement: INSIDE, CENTER, or OUTSIDE
     */
    fun resolvedBorderPlacement(): BorderStrokeType = when (borderType) {
        BorderStrokeType.INSIDE, BorderStrokeType.INNER_BORDER, BorderStrokeType.INNER_STROKE -> BorderStrokeType.INSIDE
        BorderStrokeType.CENTER -> BorderStrokeType.CENTER
        BorderStrokeType.OUTSIDE, BorderStrokeType.OUTER_BORDER -> BorderStrokeType.OUTSIDE
        BorderStrokeType.OUTER_STROKE -> when (strokePosition) {
            2 -> BorderStrokeType.INSIDE
            1 -> BorderStrokeType.CENTER
            else -> BorderStrokeType.OUTSIDE
        }
    }

    fun resolvedPlacementLabel(): String = when (resolvedBorderPlacement()) {
        BorderStrokeType.INSIDE -> "Inside"
        BorderStrokeType.CENTER -> "Center"
        else -> "Outside"
    }

    fun summaryLabel(index: Int = 1): String = when (effectiveKind()) {
        BorderShadowKind.BORDER -> "Border #$index • ${strokeWidth.toInt()}px ${resolvedPlacementLabel()}"
        BorderShadowKind.STROKE -> "Stroke #$index • ${strokeWidth.toInt()}px"
        else -> when (shadowType) {
            ShadowTypeMode.INNER_SHADOW ->
                "Shadow #$index • Inner ${innerDistancePx.toInt()}px • ${innerRadius.toInt()}px Blur"
            ShadowTypeMode.LONG_SHADOW ->
                "Shadow #$index • Long Shadow (${String.format(java.util.Locale.US, "%.3f", longShadowSize)}) • ${longShadowAngleDegrees.toInt()}°"
            ShadowTypeMode.PERSPECTIVE_CAST ->
                "Shadow #$index • Perspective Cast • Skew ${perspectiveSkewX.toInt()}°"
            ShadowTypeMode.RETRO_BLOCK ->
                "Shadow #$index • Retro Block (${retroOffsetX.toInt()},${retroOffsetY.toInt()}px)"
            ShadowTypeMode.CURVED_PAPER_LIFT ->
                "Shadow #$index • Paper Lift • Arch ${paperCurlArchDepthPx.toInt()}px"
            ShadowTypeMode.SMOOTH_MULTI_ELEVATION ->
                "Shadow #$index • Multi-Elevation ${multiElevationHeight.toInt()}dp"
            ShadowTypeMode.DROP_SHADOW -> {
                if (innerShadowEnabled && !dropShadowEnabled) {
                    "Shadow #$index • Inner ${innerDistancePx.toInt()}px • ${innerRadius.toInt()}px Blur"
                } else {
                    val zLabel = if (shadowZOrder == ShadowZOrderMode.OVER_BORDER) "Over Border" else "Behind Border"
                    "Shadow #$index • ${shadowRadius.toInt()}px Blur • $zLabel"
                }
            }
        }
    }

    fun previewColorArgb(): Long = when (effectiveKind()) {
        BorderShadowKind.BORDER, BorderShadowKind.STROKE -> strokeColorArgb
        else -> when (shadowType) {
            ShadowTypeMode.INNER_SHADOW -> innerColorArgb
            ShadowTypeMode.LONG_SHADOW -> longShadowColorArgb
            else -> if (innerShadowEnabled && !dropShadowEnabled) innerColorArgb else shadowColorArgb
        }
    }
}

enum class StudioFontFamily(val label: String, val category: String = "Sans Serif") {
    CLEAN_SANS("Clean Sans", "Sans Serif"),
    EDITORIAL_SERIF("Editorial Serif", "Serif"),
    CODE_MONO("Code Mono", "Monospace"),
    HANDWRITING("Handwriting", "Handwriting"),
    CYBER_DISPLAY("Cyber Display", "Display"),
    BRUTALIST_HEAVY("Brutalist Heavy", "Display")
}

enum class TextAlignMode(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

@Immutable
data class TextSpanStyleItem(
    val id: String,
    val start: Int,
    val end: Int,
    val fontSizeSp: Float? = null,
    val sizeMultiplier: Float = 1f,
    val baselineShift: Float = 0f,
    val letterSpacing: Float = 0f,
    val fontFamily: StudioFontFamily? = null,
    val fontAssetId: String = "",
    val customFontPath: String? = null,
    val colorArgb: Long? = null,
    val isGradient: Boolean = false,
    val gradientEndColorArgb: Long? = null,
    val gradientEndColorHex: String? = null,
    val gradientAngle: Float = 0f,
    val gradientStops: List<Long> = emptyList(),
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderlined: Boolean = false,
    val isStrikethrough: Boolean = false,
    val isUppercase: Boolean = false,
    val strokeWidth: Float = 0f,
    val strokeColorArgb: Long = 0xFF000000,
    val glowRadius: Float = 0f,
    val glowColorArgb: Long = 0xFF00E676,
    val bgHighlightColorArgb: Long? = null,
    val rotationZ: Float = 0f,
    val skewX: Float = 0f,
    val depth3d: Float = 0f
) {
    val highlightColorArgb: Long?
        get() = bgHighlightColorArgb
}

typealias TextSubstringSpan = TextSpanStyleItem

@Immutable
data class ShapeTextureState(
    val enabled: Boolean = false,
    val assetUri: String = "",
    val originalSourceUri: String = "",
    val backupDataUrl: String = "",
    val maintainRatio: Boolean = true,
    val scalePct: Float = 100f, // 10f..300f
    val offsetXPct: Float = 0f, // -100f..100f
    val offsetYPct: Float = 0f, // -100f..100f
    val opacityPct: Float = 100f // 0f..100f
) {
    fun resolvedOriginalSourceUri(): String =
        originalSourceUri.ifBlank { assetUri }
}

enum class TextPathMode(val id: String, val label: String) {
    NONE("none", "None (Straight Line)"),
    CIRCLE_ARC("circle_arc", "Circle / Arc (-360° to +360°)"),
    FOLLOW_CUSTOM_LAYER("follow_custom_layer", "Follow Custom Layer / Bezier Outline (Draw Along Path)"),
    RECTANGLE_PERIMETER("rectangle_perimeter", "Rectangle / Square Perimeter"),
    TRIANGLE_PERIMETER("triangle_perimeter", "Triangle Perimeter"),
    POLYGON_PERIMETER("polygon_perimeter", "Polygon / Hexagon Perimeter"),
    STUDIO_SHAPE("studio_shape", "Any Studio Shape (Pick from 76+ Shapes...)");

    companion object {
        fun fromIdOrName(raw: String?): TextPathMode {
            if (raw.isNullOrBlank()) return NONE
            val clean = raw.trim()
            return entries.firstOrNull {
                it.id.equals(clean, ignoreCase = true) ||
                    it.name.equals(clean, ignoreCase = true) ||
                    it.label.equals(clean, ignoreCase = true)
            } ?: when (clean.lowercase()) {
                "circle", "arc" -> CIRCLE_ARC
                "custom", "bezier", "follow_layer", "follow_custom" -> FOLLOW_CUSTOM_LAYER
                "rect", "rectangle", "square" -> RECTANGLE_PERIMETER
                "triangle" -> TRIANGLE_PERIMETER
                "polygon", "hexagon" -> POLYGON_PERIMETER
                "shape", "any_shape" -> STUDIO_SHAPE
                else -> NONE
            }
        }
    }
}

enum class LayerMaskMode(
    val id: String,
    val label: String,
    val badgeText: String
) {
    NONE("none", "None (Unmasked)", ""),
    CLIP_INTERSECT("clip", "Clip Inside Layer Below (Alpha Intersect — source-atop)", "Mask: Clip ⤵"),
    SUBTRACT_CUTOUT("subtract", "Cut Out / Subtract from Layer Below (Erase Mask — destination-out)", "Mask: Cutout ⤵"),
    REVERSE_CLIP("reverse_clip", "Reverse Clip (Show Layer Below Inside This Layer — destination-in)", "Mask: Reverse ⤵"),
    SELECTIVE_POP_OUT("selective_pop_out", "Selective Region Mask (Pop-Out)", "Mask: Pop-Out ⤵");

    companion object {
        val EXCLUDE_SUBTRACT: LayerMaskMode
            get() = SUBTRACT_CUTOUT

        fun fromId(raw: String?): LayerMaskMode {
            if (raw.isNullOrBlank()) return NONE
            return entries.firstOrNull {
                it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            } ?: when (raw.trim().lowercase()) {
                "source-atop", "clip_inside", "intersect", "clip_intersect" -> CLIP_INTERSECT
                "destination-out", "cutout", "exclude", "erase", "subtract_cutout", "exclude_subtract" -> SUBTRACT_CUTOUT
                "destination-in", "reverse", "reverse_clip" -> REVERSE_CLIP
                "selective", "pop_out", "selective_pop_out", "popout" -> SELECTIVE_POP_OUT
                else -> NONE
            }
        }
    }
}

@Immutable
data class PopOutMaskEdges(
    val top: Boolean = false,
    val right: Boolean = true,
    val bottom: Boolean = true,
    val left: Boolean = true
) {
    val anyEnabled: Boolean
        get() = top || right || bottom || left

    val allEnabled: Boolean
        get() = top && right && bottom && left

    val enabledCount: Int
        get() = (if (top) 1 else 0) +
            (if (right) 1 else 0) +
            (if (bottom) 1 else 0) +
            (if (left) 1 else 0)

    fun toggled(edge: String): PopOutMaskEdges = when (edge.lowercase()) {
        "top" -> copy(top = !top)
        "right" -> copy(right = !right)
        "bottom" -> copy(bottom = !bottom)
        "left" -> copy(left = !left)
        else -> this
    }

    companion object {
        val HEAD_POP_OUT = PopOutMaskEdges(top = false, right = true, bottom = true, left = true)
        val ALL_FOUR = PopOutMaskEdges(top = true, right = true, bottom = true, left = true)
        val NONE = PopOutMaskEdges(top = false, right = false, bottom = false, left = false)
    }
}

@Immutable
data class PopOutMaskConfig(
    val enabled: Boolean = false,
    val targetMaskLayerId: String = "",
    val edges: PopOutMaskEdges = PopOutMaskEdges.HEAD_POP_OUT,
    val featherPx: Float = 0f,
    val edgeOffsetPx: Float = 0f
)

@Immutable
data class SelectiveMaskState(
    val clipAllBase: Boolean = false,
    val clipTop: Boolean = false,
    val clipBottom: Boolean = true,
    val clipLeft: Boolean = true,
    val clipRight: Boolean = true,
    val defaultFeatherPx: Float = 0f,
    val edgeOffsetPx: Float = 0f,
    val targetMaskLayerId: String = "",
    val revision: Int = 0
) {
    fun toPopOutMaskEdges(): PopOutMaskEdges = if (clipAllBase && !clipTop && !clipRight && !clipBottom && !clipLeft) {
        PopOutMaskEdges.ALL_FOUR
    } else {
        PopOutMaskEdges(
            top = clipTop,
            right = clipRight,
            bottom = clipBottom,
            left = clipLeft
        )
    }

    fun toPopOutMaskConfig(
        enabled: Boolean = true,
        resolvedTargetMaskLayerId: String = targetMaskLayerId
    ): PopOutMaskConfig = PopOutMaskConfig(
        enabled = enabled,
        targetMaskLayerId = resolvedTargetMaskLayerId,
        edges = toPopOutMaskEdges(),
        featherPx = defaultFeatherPx.coerceIn(0f, 32f),
        edgeOffsetPx = edgeOffsetPx.coerceIn(-40f, 40f)
    )

    fun withEdges(edges: PopOutMaskEdges): SelectiveMaskState = copy(
        clipAllBase = edges.allEnabled,
        clipTop = edges.top,
        clipRight = edges.right,
        clipBottom = edges.bottom,
        clipLeft = edges.left,
        revision = revision + 1
    )
}

enum class LiveCompoundOp(val label: String) {
    SUBTRACT("Subtract"),
    UNION("Union"),
    INTERSECT("Intersect"),
    EXCLUDE("Exclude")
}

@Immutable
data class LiveCompoundGroupConfig(
    val enabled: Boolean = false,
    val operation: LiveCompoundOp = LiveCompoundOp.SUBTRACT,
    val filletEnabled: Boolean = true,
    val filletRadiusPx: Float = 30f,
    val editChildrenMode: Boolean = false
)

enum class BezierBooleanMode {
    UNION,
    INTERSECT,
    SUBTRACT;

    fun wireValue(): String = when (this) {
        UNION -> "union"
        INTERSECT -> "intersect"
        SUBTRACT -> "subtract"
    }

    companion object {
        fun fromWireValue(raw: String?): BezierBooleanMode {
            return when (raw?.trim()?.lowercase()) {
                "subtract", "cutout", "hole", "difference", "exclude", "destination-out", "subtract_cutout" -> SUBTRACT
                "intersect", "mask", "clip", "destination-in" -> INTERSECT
                else -> UNION
            }
        }
    }
}

enum class BezierSubTarget {
    ANCHOR,
    HANDLE_IN,
    HANDLE_OUT,
    SEGMENT,
    ADD_START,
    ADD_END
}

@Immutable
data class BezierContour(
    val id: String,
    val name: String = "Contour 1",
    val closed: Boolean = true,
    val booleanMode: BezierBooleanMode = BezierBooleanMode.UNION,
    val nodes: List<BezierNode> = emptyList()
)

@Immutable
data class BezierNode(
    val id: String,
    val point: Vec2,
    val controlIn: Vec2 = point,
    val controlOut: Vec2 = point,
    val isSmooth: Boolean = (controlIn != point || controlOut != point),
    val nodeType: String = if (isSmooth) "SMOOTH" else "CORNER",
    val handleMode: String = when {
        nodeType.equals("UNLINKED", ignoreCase = true) || nodeType.equals("CUSP", ignoreCase = true) -> "unlinked"
        !isSmooth || nodeType.equals("CORNER", ignoreCase = true) -> "corner"
        else -> "smooth"
    }
) {
    fun isContourBreakSentinel(): Boolean =
        point.x.isNaN() || point.y.isNaN() || id.startsWith("sentinel_")

    fun hasNonZeroHandles(eps: Float = 0.25f): Boolean {
        if (isContourBreakSentinel()) return false
        return kotlin.math.hypot(controlIn.x - point.x, controlIn.y - point.y) > eps ||
            kotlin.math.hypot(controlOut.x - point.x, controlOut.y - point.y) > eps
    }

    fun effectiveHandleMode(): String = when (handleMode.trim().lowercase()) {
        "unlinked", "cusp" -> "unlinked"
        "corner", "sharp", "linear" -> "corner"
        "smooth", "mirrored", "linked" -> "smooth"
        else -> when (nodeType.trim().uppercase()) {
            "UNLINKED", "CUSP" -> "unlinked"
            "CORNER" -> "corner"
            else -> if (isSmooth) "smooth" else "corner"
        }
    }

    companion object {
        fun contourBreakSentinel(index: Int = 0): BezierNode = BezierNode(
            id = "sentinel_$index",
            point = Vec2(Float.NaN, Float.NaN),
            controlIn = Vec2(Float.NaN, Float.NaN),
            controlOut = Vec2(Float.NaN, Float.NaN),
            isSmooth = false,
            nodeType = "SENTINEL",
            handleMode = "corner"
        )
    }
}

@Immutable
data class RasterBrushStroke(
    val id: String,
    val brushPresetId: Int = 0,
    val strokeWidth: Float = 18f,
    val hardness: Float = 0.8f,
    val opacity: Float = 1f,
    val flow: Float = 1f,
    val smoothness: Float = 0.5f,
    val spacingRatio: Float = 0.10f,
    val stabilizerLevel: Int = 5,
    val colorArgb: Long = 0xFF0F172A,
    val isEraser: Boolean = false,
    val points: List<Vec2> = emptyList()
)

enum class LayerKind {
    TEXT,
    SHAPE,
    BEZIER,
    BRUSH,
    IMAGE,
    GROUP,
    ADJUSTMENT
}

@Immutable
data class LayerModel(
    val id: String,
    val name: String,
    val kind: LayerKind = LayerKind.TEXT,
    val parentGroupId: String? = null,
    val isGroupExpanded: Boolean = true,
    val visible: Boolean = true,
    val locked: Boolean = true.not(),
    val alphaLock: Boolean = false,
    val clipMask: Boolean = false,
    val maskMode: LayerMaskMode = LayerMaskMode.NONE,
    val opacity: Float = 1f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val transform: TransformState = TransformState(),
    val fill: FillStyle = FillStyle(),
    val shapeTexture: ShapeTextureState = ShapeTextureState(),
    val borderShadows: List<BorderShadowItem> = emptyList(),
    val fxStack: List<FxEffectInstance> = emptyList(),
    val threeD: ThreeDExtrusionState = ThreeDExtrusionState(),
    val imageAdjust: ImageAdjustAndCropState = ImageAdjustAndCropState(),
    val adjustmentParams: com.zenith.studio.effects.photoshop.AdjustmentLayerParams =
        com.zenith.studio.effects.photoshop.AdjustmentLayerParams(),
    // Text-specific payload
    val textContent: String = "Text Layer",
    val fontSize: Float = 36f,
    val fontStep: Int = 1,
    val fontFamily: StudioFontFamily = StudioFontFamily.CLEAN_SANS,
    val fontAssetId: String = "sys_roboto",
    val customFontPath: String? = null,
    val textAlign: TextAlignMode = TextAlignMode.CENTER,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val isUnderlined: Boolean = false,
    val letterSpacing: Float = 0f,
    val lineSpacing: Float = 1.0f,
    val textCurveAngle: Float = 0f,
    val textPathMode: TextPathMode = TextPathMode.NONE,
    val targetPathLayerId: String = "",
    val textPathProgressPct: Float = 0f,
    val textPathRadiusPx: Float = 220f,
    val textPathEdgeOffsetPx: Float = 0f,
    val textPathAutoFitSpacing: Boolean = false,
    val textPathFlipSide: Boolean = false,
    val textPathShapeKind: ShapeKind = ShapeKind.STAR,
    val glowRadius: Float = 0f,
    val glowColorArgb: Long = 0xFF00E676,
    val spans: List<TextSpanStyleItem> = emptyList(),
    // Parametric Vector / Bezier payload
    val shapeKind: ShapeKind = ShapeKind.RECTANGLE,
    val shapeId: String = "",
    val shapeParams: Map<String, Float> = emptyMap(),
    val cornerRadius: Float = 16f,
    val polygonEdges: Int = 6,
    val starInnerRadiusRatio: Float = 0.5f,
    val strokeThickness: Float = 0f,
    val bezierNodes: List<BezierNode> = emptyList(),
    val bezierContours: List<BezierContour> = emptyList(),
    val activeBezierContourIndex: Int = 0,
    val keepBezierSymmetrical: Boolean = true,
    val isPathClosed: Boolean = false,
    val isPathFilled: Boolean = true,
    val bezierCurveAmount: Float = 0f,
    val bezierCurveAngle: Float = 0f,
    val bezierHandlesLinked: Boolean = true,
    val bezierHandlesVisible: Boolean = true,
    // Brush / Raster / Image payload
    val brushPresetId: Int = 0,
    val brushPoints: List<Vec2> = emptyList(),
    val rasterStrokes: List<RasterBrushStroke> = emptyList(),
    val brushStrokeWidth: Float = 24f,
    val brushHardness: Float = 0.8f,
    val brushSmoothing: Boolean = true,
    val imageUri: String? = null,
    val originalSourceUri: String? = null,
    val backupDataUrl: String = "",
    val qualityMode: ImageQualityMode = ImageQualityMode.AUTO_LOW_PROXY,
    val svgPathData: String? = null,
    val text3DStateJson: String? = null,
    val procedural3DStateJson: String? = null,
    val fillOpacity: Float = 1f,
    val groupCompositing: com.zenith.studio.effects.blending.GroupCompositingMode =
        com.zenith.studio.effects.blending.GroupCompositingMode.PASS_THROUGH,
    val isSelfContainedFullRes: Boolean = false,
    val selectiveMask: SelectiveMaskState = SelectiveMaskState(),
    val eraserMaskStrokes: List<RasterBrushStroke> = emptyList(),
    val liveCompoundGroup: LiveCompoundGroupConfig = LiveCompoundGroupConfig()
) {
    val textWidth: Float
        get() = transform.width

    val textHeight: Float
        get() = transform.height

    /**
     * Returns the immutable full-resolution original asset reference for export hydration,
     * falling back to [imageUri] only for legacy projects created before strict source/proxy separation.
     */
    fun resolvedOriginalSourceUri(): String? =
        originalSourceUri?.takeIf { it.isNotBlank() } ?: imageUri?.takeIf { it.isNotBlank() }

    fun effectiveTextPathMode(): TextPathMode = when {
        textPathMode != TextPathMode.NONE -> textPathMode
        kotlin.math.abs(textCurveAngle) > 0.5f -> TextPathMode.CIRCLE_ARC
        else -> TextPathMode.NONE
    }

    fun effectiveMaskMode(): LayerMaskMode = when {
        maskMode != LayerMaskMode.NONE -> maskMode
        clipMask -> LayerMaskMode.CLIP_INTERSECT
        else -> LayerMaskMode.NONE
    }

    /**
     * Returns the list of contours for this Bezier layer, keeping the active contour's nodes
     * and closed state seamlessly synchronized with [bezierNodes] and [isPathClosed].
     */
    fun effectiveContours(): List<BezierContour> {
        if (bezierContours.isNotEmpty()) {
            val activeIdx = activeBezierContourIndex.coerceIn(0, bezierContours.lastIndex)
            return bezierContours.mapIndexed { idx, contour ->
                if (idx == activeIdx) {
                    val liveNodes = bezierNodes.filterNot { it.isContourBreakSentinel() }
                    contour.copy(
                        nodes = liveNodes,
                        closed = isPathClosed
                    )
                } else {
                    contour
                }
            }
        }
        if (bezierNodes.isEmpty()) {
            val fallbackNodes = if (!svgPathData.isNullOrBlank()) {
                com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseSvgPathDataToBezierNodes(svgPathData)
            } else {
                emptyList()
            }
            return listOf(
                BezierContour(
                    id = "${id}_c1",
                    name = "Contour 1",
                    closed = isPathClosed,
                    booleanMode = BezierBooleanMode.UNION,
                    nodes = fallbackNodes
                )
            )
        }
        // Check if legacy bezierNodes uses contour break sentinels
        val hasSentinels = bezierNodes.any { it.isContourBreakSentinel() }
        if (!hasSentinels) {
            return listOf(
                BezierContour(
                    id = "${id}_c1",
                    name = "Contour 1",
                    closed = isPathClosed,
                    booleanMode = BezierBooleanMode.UNION,
                    nodes = bezierNodes
                )
            )
        }
        val splitContours = mutableListOf<BezierContour>()
        var currentNodes = mutableListOf<BezierNode>()
        for (node in bezierNodes) {
            if (node.isContourBreakSentinel()) {
                if (currentNodes.isNotEmpty()) {
                    val cIdx = splitContours.size + 1
                    splitContours.add(
                        BezierContour(
                            id = "${id}_c$cIdx",
                            name = "Contour $cIdx",
                            closed = isPathClosed,
                            booleanMode = if (cIdx == 1) BezierBooleanMode.UNION else BezierBooleanMode.SUBTRACT,
                            nodes = currentNodes
                        )
                    )
                    currentNodes = mutableListOf()
                }
            } else {
                currentNodes.add(node)
            }
        }
        if (currentNodes.isNotEmpty()) {
            val cIdx = splitContours.size + 1
            splitContours.add(
                BezierContour(
                    id = "${id}_c$cIdx",
                    name = "Contour $cIdx",
                    closed = isPathClosed,
                    booleanMode = if (cIdx == 1) BezierBooleanMode.UNION else BezierBooleanMode.SUBTRACT,
                    nodes = currentNodes
                )
            )
        }
        return if (splitContours.isEmpty()) {
            listOf(
                BezierContour(
                    id = "${id}_c1",
                    name = "Contour 1",
                    closed = isPathClosed,
                    booleanMode = BezierBooleanMode.UNION,
                    nodes = emptyList()
                )
            )
        } else {
            splitContours
        }
    }

    /**
     * Returns a copy of this layer with [contours] and [newActiveIndex] applied,
     * keeping [bezierNodes] and [isPathClosed] synchronized with the active contour.
     */
    fun withContours(
        contours: List<BezierContour>,
        newActiveIndex: Int = activeBezierContourIndex
    ): LayerModel {
        val safeContours = if (contours.isEmpty()) {
            listOf(
                BezierContour(
                    id = "${id}_c1",
                    name = "Contour 1",
                    closed = isPathClosed,
                    booleanMode = BezierBooleanMode.UNION,
                    nodes = emptyList()
                )
            )
        } else {
            contours
        }
        val clampedIdx = newActiveIndex.coerceIn(0, safeContours.lastIndex)
        val activeContour = safeContours[clampedIdx]
        return copy(
            bezierContours = safeContours,
            activeBezierContourIndex = clampedIdx,
            bezierNodes = activeContour.nodes,
            isPathClosed = activeContour.closed
        )
    }

    fun effectiveShapeId(): String = shapeId.ifBlank { shapeKind.canonicalShapeId }

    fun resolvedShapeParams(): Map<String, Float> {
        val base = ProceduralShapeSchemas.defaultParamsFor(shapeKind).toMutableMap()
        if (shapeParams.isEmpty()) {
            if (cornerRadius != 16f && base.containsKey("cornerRadius")) {
                base["cornerRadius"] = cornerRadius.coerceIn(0f, 2000f)
            }
            if (polygonEdges != 6) {
                if (base.containsKey("sides")) base["sides"] = polygonEdges.toFloat()
                if (base.containsKey("points")) base["points"] = polygonEdges.toFloat()
                if (base.containsKey("teeth")) base["teeth"] = polygonEdges.toFloat()
            }
            if (starInnerRadiusRatio != 0.5f && base.containsKey("innerRadius")) {
                base["innerRadius"] = (starInnerRadiusRatio * 100f).coerceIn(5f, 95f)
            }
            return base
        }
        base.putAll(shapeParams)
        return base
    }

    fun deepCloneForClipboard(newId: String = id, posOffset: Float = 0f): LayerModel {
        val persp = transform.perspective
        val clonedPersp = persp.copy(
            topLeftOffset = persp.topLeftOffset.copy(),
            topRightOffset = persp.topRightOffset.copy(),
            bottomRightOffset = persp.bottomRightOffset.copy(),
            bottomLeftOffset = persp.bottomLeftOffset.copy()
        )
        val clonedMesh = transform.mesh.copy(
            nodeOffsets = LinkedHashMap(transform.mesh.nodeOffsets.mapValues { it.value.copy() })
        )
        return copy(
            id = newId,
            transform = transform.copy(
                posX = transform.posX + posOffset,
                posY = transform.posY + posOffset,
                perspective = clonedPersp,
                mesh = clonedMesh
            ),
            fill = fill.copy(stops = fill.stops.map { it.copy() }),
            shapeTexture = shapeTexture.copy(),
            borderShadows = borderShadows.map { it.copy() },
            fxStack = fxStack.map { it.copy(params = LinkedHashMap(it.params)) },
            threeD = threeD.copy(),
            imageAdjust = imageAdjust.copy(),
            adjustmentParams = adjustmentParams.copy(),
            spans = spans.map { it.copy(gradientStops = ArrayList(it.gradientStops)) },
            shapeParams = LinkedHashMap(shapeParams),
            bezierNodes = bezierNodes.map {
                it.copy(
                    point = it.point.copy(),
                    controlIn = it.controlIn.copy(),
                    controlOut = it.controlOut.copy()
                )
            },
            bezierContours = bezierContours.map { c ->
                c.copy(
                    nodes = c.nodes.map {
                        it.copy(
                            point = it.point.copy(),
                            controlIn = it.controlIn.copy(),
                            controlOut = it.controlOut.copy()
                        )
                    }
                )
            },
            brushPoints = brushPoints.map { it.copy() },
            rasterStrokes = rasterStrokes.map { st ->
                st.copy(points = st.points.map { it.copy() })
            }
        )
    }
}

typealias StudioLayer = LayerModel



