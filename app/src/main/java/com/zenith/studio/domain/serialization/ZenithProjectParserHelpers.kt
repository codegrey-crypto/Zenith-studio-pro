package com.zenith.studio.domain.serialization

import com.zenith.studio.data.models.BezierBooleanMode
import com.zenith.studio.data.models.BezierContour
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.BorderShadowKind
import com.zenith.studio.data.models.BorderStrokeType
import com.zenith.studio.data.models.BrushCatalog
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LongShadowFadeType
import com.zenith.studio.data.models.PerspectiveRepeatMode
import com.zenith.studio.data.models.PerspectiveState
import com.zenith.studio.data.models.ProceduralShapeSchemas
import com.zenith.studio.data.models.ShadowTypeMode
import com.zenith.studio.data.models.ShadowZOrderMode
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.models.TextSpanStyleItem
import com.zenith.studio.data.models.Vec2
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Shared parsing, normalization, and geometry helpers for [ZenithProjectParser].
 */
object ZenithProjectParserHelpers {

    data class ShapeResolution(
        val kind: ShapeKind,
        val overrideEdges: Int? = null,
        val overrideInnerRatio: Float? = null,
        val forcePillRadius: Boolean = false
    )

    fun resolveLayerKind(
        rawKind: String,
        hasTextObj: Boolean,
        hasBezierObj: Boolean,
        hasBrushObj: Boolean,
        hasImageSource: Boolean,
        hasExplicitShapeObj: Boolean
    ): LayerKind {
        val norm = rawKind.trim().lowercase(Locale.US)
        when (norm) {
            "text", "typography", "title", "headline", "label" -> return LayerKind.TEXT
            "bezier", "bezier_path", "vector_pen", "pen", "path", "vector_path", "curve", "flourish", "line_art" -> return LayerKind.BEZIER
            "brush", "paint", "freehand", "stroke_brush" -> return LayerKind.BRUSH
            "raster", "image", "png", "photo", "bitmap" -> return LayerKind.IMAGE
            "adjustment", "filter" -> return LayerKind.ADJUSTMENT
            "group" -> return LayerKind.GROUP
        }
        // Smart auto-detection when AI omits "type"/"kind" or leaves default "shape" on a text/bezier/brush layer
        if (hasTextObj && !hasExplicitShapeObj) return LayerKind.TEXT
        if (hasBezierObj) return LayerKind.BEZIER
        if (hasBrushObj) return LayerKind.BRUSH
        if (hasImageSource && !hasExplicitShapeObj) return LayerKind.IMAGE
        return LayerKind.SHAPE
    }

    fun isStrokeOnlyModeString(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val clean = raw.trim().uppercase(Locale.US).replace("-", "_")
        return clean in listOf(
            "STROKE",
            "STROKE_ONLY",
            "OUTLINE",
            "LINE",
            "WIREFRAME",
            "NONE",
            "NO_FILL",
            "HOLLOW",
            "TRANSPARENT",
            "EMPTY"
        )
    }

    fun isRealWorldFontFamilyName(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val clean = raw.trim()
        val upper = clean.uppercase(Locale.US).replace("-", "_").replace(" ", "_")
        if (StudioFontFamily.entries.any { it.name == upper }) return false
        if (upper in listOf("SYS_ROBOTO", "DEFAULT", "SYSTEM", "SANS_SERIF", "SERIF", "MONOSPACE")) return false
        return true
    }

    fun encodeShapeParamsAttr(params: Map<String, Float>): String {
        if (params.isEmpty()) return ""
        return params.entries.joinToString(";") { (k, v) -> "$k=$v" }
    }

    fun decodeShapeParamsAttr(raw: String?): Map<String, Float> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = mutableMapOf<String, Float>()
        raw.split(";").forEach { pair ->
            val parts = pair.split("=")
            if (parts.size == 2) {
                val k = parts[0].trim()
                val v = parts[1].trim().toFloatOrNull()
                if (k.isNotEmpty() && v != null) {
                    out[k] = v
                }
            }
        }
        return out
    }

    fun parseJsonShapeParams(obj: JSONObject?, shapeKind: ShapeKind? = null): Map<String, Float> {
        if (obj == null) return emptyMap()
        val schema = shapeKind?.let { ProceduralShapeSchemas.getSchemaFor(it) }
        val out = mutableMapOf<String, Float>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val raw = obj.opt(k)
            when (raw) {
                is Boolean -> out[k] = if (raw) 1f else 0f
                is Number -> {
                    val d = raw.toDouble()
                    if (!d.isNaN() && !d.isInfinite()) out[k] = d.toFloat()
                }
                is String -> {
                    val trimmed = raw.trim()
                    val num = trimmed.toFloatOrNull()
                    if (num != null) {
                        out[k] = num
                    } else if (trimmed.equals("true", ignoreCase = true)) {
                        out[k] = 1f
                    } else if (trimmed.equals("false", ignoreCase = true)) {
                        out[k] = 0f
                    } else if (schema != null) {
                        val spec = schema.parameters.firstOrNull { it.key.equals(k, ignoreCase = true) }
                        val optIdx = spec?.options?.indexOfFirst {
                            it.value.equals(trimmed, ignoreCase = true) ||
                                it.label.equals(trimmed, ignoreCase = true)
                        } ?: -1
                        if (optIdx >= 0) {
                            out[spec!!.key] = optIdx.toFloat()
                        }
                    }
                }
            }
        }
        return out
    }

    fun resolveShape(raw: String): ShapeResolution {
        val norm = raw.trim().uppercase(Locale.US).replace("-", "_").replace(" ", "_")
        val cleanId = raw.trim().lowercase(Locale.US).replace("-", "_").replace(" ", "_")
        ShapeKind.entries.firstOrNull { it.canonicalShapeId == cleanId && it.showInCatalog }?.let { return ShapeResolution(it) }
        ShapeKind.entries.firstOrNull { it.name == norm }?.let { return ShapeResolution(it) }
        return when (norm) {
            "SMART_RECTANGLE", "SMART_RECT", "TICKET", "COUPON_FRAME" -> ShapeResolution(ShapeKind.SMART_RECTANGLE)
            "ROUNDED_RECTANGLE", "ROUND_RECT", "CARD", "BOX_ROUNDED" -> ShapeResolution(ShapeKind.ROUNDED_RECT)
            "PILL", "PILL_CAPSULE", "CAPSULE", "BADGE_PILL", "TAG_PILL" -> ShapeResolution(ShapeKind.ROUNDED_RECT, forcePillRadius = true)
            "ELLIPSE" -> ShapeResolution(ShapeKind.OVAL)
            "RIGHT_TRIANGLE", "EQUILATERAL_TRIANGLE" -> ShapeResolution(ShapeKind.TRIANGLE)
            "HEPTAGON" -> ShapeResolution(ShapeKind.PARAMETRIC_POLYGON, overrideEdges = 7)
            "DECAGON" -> ShapeResolution(ShapeKind.PARAMETRIC_POLYGON, overrideEdges = 10)
            "DODECAGON" -> ShapeResolution(ShapeKind.PARAMETRIC_POLYGON, overrideEdges = 12)
            "PARALLELOGRAM", "SLANTED_RECT", "SKEW_RECT" -> ShapeResolution(ShapeKind.TILTED_RECT)
            "STAR_4" -> ShapeResolution(ShapeKind.STAR, overrideEdges = 4, overrideInnerRatio = 0.42f)
            "STAR_5" -> ShapeResolution(ShapeKind.STAR, overrideEdges = 5, overrideInnerRatio = 0.48f)
            "STAR_6" -> ShapeResolution(ShapeKind.STAR, overrideEdges = 6, overrideInnerRatio = 0.52f)
            "STAR_8" -> ShapeResolution(ShapeKind.STAR, overrideEdges = 8, overrideInnerRatio = 0.52f)
            "STAR_12" -> ShapeResolution(ShapeKind.STAR, overrideEdges = 12, overrideInnerRatio = 0.55f)
            "STARBURST", "STARBURST_16", "SUNBURST", "BADGE_SEAL" -> ShapeResolution(ShapeKind.STAR, overrideEdges = 16, overrideInnerRatio = 0.68f)
            "STARBURST_24" -> ShapeResolution(ShapeKind.STAR, overrideEdges = 24, overrideInnerRatio = 0.72f)
            "SPARKLE", "SPARKLE_4", "SPARKLE_8", "RETICLE", "TARGET" -> ShapeResolution(ShapeKind.CROSSHAIR)
            "RING_DONUT", "DONUT", "HOLLOW_CIRCLE", "HALO" -> ShapeResolution(ShapeKind.RING)
            "HALF_CIRCLE", "QUARTER_ARC", "ARC" -> ShapeResolution(ShapeKind.RING_SEGMENT)
            "ARROW_RIGHT", "ARROW_LEFT", "ARROW_UP", "ARROW_DOWN", "CHEVRON_RIGHT", "PENTAGON_ARROW" -> ShapeResolution(ShapeKind.ARROW)
            "DOUBLE_ARROW_H", "DOUBLE_ARROW_V" -> ShapeResolution(ShapeKind.DOUBLE_ARROW)
            "DIVIDER", "HORIZONTAL_LINE", "RULE" -> ShapeResolution(ShapeKind.LINE)
            "PLUS" -> ShapeResolution(ShapeKind.CROSS)
            "LIGHTNING_BOLT", "BOLT" -> ShapeResolution(ShapeKind.LIGHTNING)
            "GEAR_COG", "COG" -> ShapeResolution(ShapeKind.GEAR)
            "WAVE_BANNER", "SINE_WAVE" -> ShapeResolution(ShapeKind.WAVE)
            "OCTAGON_STOP" -> ShapeResolution(ShapeKind.OCTAGON)
            "TICKET_STUB", "CUT_CORNER", "CHAMFER_RECT" -> ShapeResolution(ShapeKind.CUT_CORNER_SQUARE)
            "DIAMOND_GEM", "RHOMBUS" -> ShapeResolution(ShapeKind.DIAMOND)
            "CALLOUT" -> ShapeResolution(ShapeKind.SPEECH_BUBBLE)
            "BADGE", "HEX" -> ShapeResolution(ShapeKind.HEXAGON)
            else -> ShapeResolution(ShapeKind.RECTANGLE)
        }
    }

    fun resolveFillModeAndPattern(
        rawType: String?,
        rawPattern: String?,
        rawColor: String?,
        hasGradientStops: Boolean
    ): Pair<FillMode, GradientPattern> {
        val colorClean = rawColor?.trim()?.lowercase(Locale.US) ?: ""
        val typeClean = rawType?.trim()?.uppercase(Locale.US)?.replace("-", "_") ?: ""
        val patClean = rawPattern?.trim()?.uppercase(Locale.US)?.replace("-", "_") ?: ""

        if (typeClean in listOf("NONE", "TRANSPARENT", "EMPTY", "HOLLOW", "NO_FILL", "STROKE", "STROKE_ONLY", "OUTLINE", "WIREFRAME") ||
            (colorClean in listOf("none", "transparent", "clear") && !hasGradientStops)
        ) {
            return FillMode.NONE to GradientPattern.LINEAR
        }

        val pattern = when {
            patClean.contains("RADIAL") || typeClean.contains("RADIAL") -> GradientPattern.RADIAL
            patClean.contains("SWEEP") || patClean.contains("ANGULAR") || patClean.contains("CONIC") ||
                typeClean.contains("SWEEP") || typeClean.contains("CONIC") -> GradientPattern.SWEEP
            patClean.contains("REFLECT") || patClean.contains("MIRROR") || typeClean.contains("REFLECT") -> GradientPattern.REFLECTED
            patClean.contains("CONCENTRIC") || typeClean.contains("CONCENTRIC") -> GradientPattern.CONCENTRIC
            patClean.contains("DIAMOND") || typeClean.contains("DIAMOND") -> GradientPattern.DIAMOND
            patClean.contains("SPIRAL") || typeClean.contains("SPIRAL") -> GradientPattern.SPIRAL
            else -> GradientPattern.LINEAR
        }

        val isGradient = hasGradientStops ||
            typeClean.contains("GRADIENT") ||
            typeClean in listOf("LINEAR", "RADIAL", "SWEEP", "REFLECTED", "CONCENTRIC", "DIAMOND", "SPIRAL")

        return (if (isGradient) FillMode.GRADIENT else FillMode.SOLID) to pattern
    }

    fun parseStudioFontFamily(raw: String): StudioFontFamily {
        val norm = raw.trim().uppercase(Locale.US).replace("-", "_").replace(" ", "_")
        StudioFontFamily.entries.firstOrNull { it.name == norm }?.let { return it }
        return when {
            norm.contains("SERIF") || norm.contains("PLAYFAIR") || norm.contains("CINZEL") ||
                norm.contains("LORA") || norm.contains("MERRIWEATHER") || norm.contains("CORMORANT") ||
                norm.contains("BODONI") || norm.contains("PRATA") || norm.contains("GARAMOND") ||
                norm.contains("BASKERVILLE") || norm.contains("DIDOT") ||
                norm.contains("ABRIL") || norm.contains("EDITORIAL") -> StudioFontFamily.EDITORIAL_SERIF
            norm.contains("MONO") || norm.contains("CODE") || norm.contains("JETBRAINS") ||
                norm.contains("FIRA") || norm.contains("PRESS_START") || norm.contains("CONSOLAS") ||
                norm.contains("COURIER") -> StudioFontFamily.CODE_MONO
            norm.contains("HAND") || norm.contains("SCRIPT") || norm.contains("PACIFICO") ||
                norm.contains("CAVEAT") || norm.contains("DANCING") || norm.contains("MARKER") ||
                norm.contains("GREAT_VIBES") || norm.contains("VIBES") || norm.contains("ALEX_BRUSH") ||
                norm.contains("ALLURA") || norm.contains("PINYON") || norm.contains("CALLIGRAPH") ||
                norm.contains("SACRAMENTO") || norm.contains("SATISFY") -> StudioFontFamily.HANDWRITING
            norm.contains("CYBER") || norm.contains("DISPLAY") || norm.contains("ORBITRON") ||
                norm.contains("GROTESK") || norm.contains("SYNE") || norm.contains("CHAKRA") ||
                norm.contains("AUDIOWIDE") || norm.contains("RAJDHANI") ||
                norm.contains("RIGHTEOUS") || norm.contains("EXO") -> StudioFontFamily.CYBER_DISPLAY
            norm.contains("BRUTAL") || norm.contains("HEAVY") || norm.contains("BEBAS") ||
                norm.contains("OSWALD") || norm.contains("ANTON") || norm.contains("IMPACT") ||
                norm.contains("BUNGEE") || norm.contains("RUSSO") || norm.contains("TEKO") ||
                norm.contains("UNBOUNDED") -> StudioFontFamily.BRUTALIST_HEAVY
            else -> StudioFontFamily.CLEAN_SANS
        }
    }

    fun parseRepeatMode(raw: String): PerspectiveRepeatMode = when (raw.trim().lowercase(Locale.US)) {
        "repeat_tile", "inner", "tile", "repeat" -> PerspectiveRepeatMode.INNER
        "mirror_repeat", "horizon", "mirror" -> PerspectiveRepeatMode.HORIZON
        "full_grid", "full", "grid" -> PerspectiveRepeatMode.FULL
        else -> PerspectiveRepeatMode.OFF
    }

    fun parseBorderStrokeType(raw: String): BorderStrokeType = when (raw.trim().lowercase(Locale.US)) {
        "inside" -> BorderStrokeType.INSIDE
        "center", "centered", "middle" -> BorderStrokeType.CENTER
        "outside" -> BorderStrokeType.OUTSIDE
        "inner", "inner_border" -> BorderStrokeType.INNER_BORDER
        "inner_stroke" -> BorderStrokeType.INNER_STROKE
        "outer_stroke" -> BorderStrokeType.OUTER_STROKE
        else -> BorderStrokeType.OUTSIDE
    }

    fun parseBrushPresetId(rawPreset: Any?): Int {
        if (rawPreset is Number) return rawPreset.toInt().coerceIn(0, 40)
        val s = rawPreset?.toString()?.trim() ?: return 0
        s.toIntOrNull()?.let { return it.coerceIn(0, 40) }
        val match = BrushCatalog.ALL_AVAILABLE_BRUSHES.firstOrNull {
            it.name.equals(s, ignoreCase = true) || it.name.replace(" ", "_").equals(s, ignoreCase = true)
        }
        return match?.id ?: when {
            s.contains("neon", true) -> 38
            s.contains("laser", true) -> 39
            s.contains("airbrush", true) -> 32
            s.contains("splatter", true) -> 35
            s.contains("calligraphy", true) || s.contains("ribbon", true) -> 29
            s.contains("watercolor", true) -> 6
            s.contains("oil", true) -> 7
            s.contains("halftone", true) -> 20
            s.contains("chalk", true) -> 14
            s.contains("charcoal", true) -> 13
            else -> 0
        }
    }

    fun parseShaderFxInstance(fxObj: JSONObject): FxEffectInstance {
        val rawId = fxObj.optString(
            "typeId",
            fxObj.optString(
                "id",
                fxObj.optString(
                    "effect",
                    fxObj.optString("name", "ibis_bloom")
                )
            )
        ).trim().lowercase(Locale.US).replace(" ", "_").replace("-", "_")
        val catalogMatch = FxCatalog.ALL_ITEMS.firstOrNull {
            it.typeId.equals(rawId, ignoreCase = true) ||
                it.title.replace(" ", "_").equals(rawId, ignoreCase = true) ||
                it.typeId.replace("_", "").equals(rawId.replace("_", ""), ignoreCase = true) ||
                it.typeId.contains(rawId, ignoreCase = true)
        }
        val rawCat = fxObj.optString("category", "")
        val resolvedCat = catalogMatch?.category
            ?: FxCategory.entries.firstOrNull { it.name.equals(rawCat, ignoreCase = true) }
            ?: FxCategory.LIGHT_GLITCH
        val resolvedTypeId = catalogMatch?.typeId ?: rawId
        val defaultInstance = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance(
            typeId = resolvedTypeId,
            title = fxObj.optString("title", catalogMatch?.title ?: "Shader FX"),
            category = resolvedCat,
            defaultIntensity = fxObj.optDouble("intensity", catalogMatch?.defaultIntensity?.toDouble() ?: 0.55).toFloat().coerceIn(0f, 1f)
        )
        val mergedParams = defaultInstance.params.toMutableMap()
        val paramsObj = fxObj.optJSONObject("params")
        val explicitColorHex = fxObj.optString("colorHex", "").takeIf { it.isNotBlank() }
            ?: fxObj.optString("accentColor", "").takeIf { it.isNotBlank() }
            ?: fxObj.optString("color", "").takeIf { it.isNotBlank() }
        val resolvedAccentArgb = if (explicitColorHex != null) {
            parseHexColor(explicitColorHex, defaultInstance.accentColorArgb)
        } else {
            defaultInstance.accentColorArgb
        }
        if (explicitColorHex != null) {
            val r = ((resolvedAccentArgb shr 16) and 0xFFL).toFloat()
            val g = ((resolvedAccentArgb shr 8) and 0xFFL).toFloat()
            val b = (resolvedAccentArgb and 0xFFL).toFloat()
            mergedParams["color_r"] = r
            mergedParams["color_g"] = g
            mergedParams["color_b"] = b
            mergedParams["TintR"] = r
            mergedParams["TintG"] = g
            mergedParams["TintB"] = b
        }
        if (paramsObj != null) {
            val keys = paramsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val rawVal = paramsObj.opt(k)
                when (rawVal) {
                    is Boolean -> mergedParams[k] = if (rawVal) 1f else 0f
                    is Number -> mergedParams[k] = rawVal.toFloat()
                    is String -> rawVal.trim().toFloatOrNull()?.let { mergedParams[k] = it }
                }
            }
        }
        if (resolvedTypeId == "reeded_glass" && mergedParams["fill_opacity"] == 6f) {
            mergedParams["fill_opacity"] = 0f
        }
        if (resolvedTypeId == "glass_morphism") {
            if (mergedParams["fill_opacity"] == 5f) mergedParams["fill_opacity"] = 0f
            if (mergedParams["color_opacity"] == 12f) mergedParams["color_opacity"] = 0f
            if (mergedParams["TintA"] == 12f) mergedParams["TintA"] = 0f
        }
        val blendRaw = fxObj.optString("blendMode", "")
        val resolvedBlend = if (blendRaw.isNotBlank()) {
            LayerBlendMode.fromLabelOrName(blendRaw)
        } else {
            defaultInstance.blendMode
        }
        return FxEffectInstance(
            id = fxObj.optString("id", "").takeIf { it.isNotBlank() } ?: "fx_${UUID.randomUUID().toString().take(5)}",
            typeId = resolvedTypeId,
            title = fxObj.optString("title", catalogMatch?.title ?: "Shader FX"),
            category = resolvedCat,
            enabled = fxObj.optBoolean("enabled", true),
            intensity = fxObj.optDouble("intensity", catalogMatch?.defaultIntensity?.toDouble() ?: 0.55).toFloat().coerceIn(0f, 1f),
            secondaryParam = fxObj.optDouble("detail", fxObj.optDouble("secondaryParam", 0.35)).toFloat().coerceIn(0f, 1f),
            tertiaryParam = fxObj.optDouble("smoothness", fxObj.optDouble("tertiaryParam", 0.5)).toFloat().coerceIn(0f, 1f),
            blendMode = resolvedBlend,
            accentColorArgb = resolvedAccentArgb,
            params = mergedParams
        )
    }

    /**
     * Parses a full [BorderShadowItem] entry from a layer's `"borderShadows": [...]` JSON array,
     * supporting stackable borders (INSIDE/CENTER/OUTSIDE, solid/gradient, dashed) and all 7
     * shadow modes (DROP_SHADOW, INNER_SHADOW, LONG_SHADOW, PERSPECTIVE_CAST, RETRO_BLOCK,
     * CURVED_PAPER_LIFT, SMOOTH_MULTI_ELEVATION).
     */
    fun parseBorderShadowItemJson(obj: JSONObject, defaultCornerRadius: Float, index: Int): BorderShadowItem {
        val enableBorder = obj.optBoolean("enableBorder", obj.optBoolean("strokeEnabled", false))
        val rawShadowType = obj.optString("shadowType", "")
        val shadowType = ShadowTypeMode.fromWireValue(rawShadowType)
        val enableShadowExplicit = when {
            obj.has("enableShadow") -> obj.optBoolean("enableShadow", false)
            obj.has("dropShadowEnabled") -> obj.optBoolean("dropShadowEnabled", false)
            obj.has("innerShadowEnabled") -> obj.optBoolean("innerShadowEnabled", false)
            rawShadowType.isNotBlank() -> true
            else -> false
        }
        val isInnerShadow = shadowType == ShadowTypeMode.INNER_SHADOW ||
            (obj.optBoolean("innerShadowEnabled", false) && !obj.optBoolean("dropShadowEnabled", false))
        val dropEnabled = enableShadowExplicit && !isInnerShadow
        val innerEnabled = enableShadowExplicit && isInnerShadow

        val rawKind = obj.optString("itemKind", "").trim().uppercase(Locale.US)
        val itemKind = when (rawKind) {
            "BORDER" -> BorderShadowKind.BORDER
            "SHADOW" -> BorderShadowKind.SHADOW
            "COMBINED" -> BorderShadowKind.COMBINED
            else -> when {
                enableBorder && !enableShadowExplicit -> BorderShadowKind.BORDER
                !enableBorder && enableShadowExplicit -> BorderShadowKind.SHADOW
                else -> BorderShadowKind.COMBINED
            }
        }
        val zOrderRaw = obj.optString("shadowZOrder", "BEHIND_BORDER").trim().uppercase(Locale.US)
        val zOrder = if (zOrderRaw.contains("OVER")) ShadowZOrderMode.OVER_BORDER else ShadowZOrderMode.BEHIND_BORDER

        val borderColHex = obj.optString("borderColor", obj.optString("strokeColor", "#22C55E"))
        val borderEndHex = obj.optString("borderGradientEndColor", obj.optString("strokeEndColor", ""))
        val shadowColHex = obj.optString("shadowColor", obj.optString("color", "#000000"))
        val shadowEndHex = obj.optString("shadowGradientEndColor", obj.optString("shadowEndColor", ""))
        val innerColHex = obj.optString("innerColor", shadowColHex)
        val innerEndHex = obj.optString("innerEndColor", obj.optString("innerGradientEndColor", ""))
        val longColHex = obj.optString("longShadowColor", shadowColHex)
        val retroOutlineColHex = obj.optString("retroOutlineColor", "#0F172A")

        val bType = parseBorderStrokeType(obj.optString("borderType", obj.optString("strokeType", "OUTSIDE")))
        val sPos = when (bType) {
            BorderStrokeType.INSIDE, BorderStrokeType.INNER_BORDER, BorderStrokeType.INNER_STROKE -> 2
            BorderStrokeType.CENTER -> 1
            else -> 0
        }
        val longAngle = obj.optDouble("longShadowAngleDegrees", obj.optDouble("longShadowAngle", obj.optDouble("shadowAngle", 45.0))).toFloat()

        return BorderShadowItem(
            id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: "bs_${UUID.randomUUID().toString().take(5)}",
            name = obj.optString("name", "Border & Shadow #$index").ifBlank { "Border & Shadow #$index" },
            enabled = obj.optBoolean("enabled", true),
            itemKind = itemKind,
            shadowType = shadowType,
            shadowZOrder = zOrder,
            dropShadowEnabled = dropEnabled,
            shadowDistancePx = obj.optDouble("shadowDistance", obj.optDouble("shadowDistancePx", obj.optDouble("distance", 10.0))).toFloat(),
            shadowRadius = obj.optDouble("shadowSize", obj.optDouble("shadowRadius", obj.optDouble("blur", 16.0))).toFloat(),
            shadowAngleDegrees = obj.optDouble("shadowAngle", obj.optDouble("shadowAngleDegrees", obj.optDouble("angle", 45.0))).toFloat(),
            shadowEdgeHardness = obj.optDouble("shadowEdgeHardness", obj.optDouble("hardness", 0.0)).toFloat(),
            shadowSpread = obj.optDouble("shadowSpread", obj.optDouble("spread", 0.0)).toFloat(),
            shadowScaleZoom = obj.optDouble("shadowScaleZoom", obj.optDouble("scale", 1.0)).toFloat(),
            shadowOpacity = obj.optDouble("shadowOpacity", obj.optDouble("opacity", 0.75)).toFloat().coerceIn(0f, 1f),
            shadowUseGradient = obj.optBoolean("shadowIsGradient", obj.optBoolean("shadowUseGradient", shadowEndHex.isNotBlank())),
            shadowColorArgb = parseHexColor(shadowColHex, 0xFF000000L),
            shadowEndColorArgb = parseHexColor(shadowEndHex, 0xFF059669L),
            shadowGradientAngle = obj.optDouble("shadowGradientAngle", 45.0).toFloat(),
            innerShadowEnabled = innerEnabled,
            innerDistancePx = obj.optDouble("innerDistancePx", obj.optDouble("innerDistance", obj.optDouble("shadowDistance", 6.0))).toFloat(),
            innerRadius = obj.optDouble("innerRadius", obj.optDouble("innerBlur", obj.optDouble("shadowSize", 12.0))).toFloat(),
            innerAngleDegrees = obj.optDouble("innerAngleDegrees", obj.optDouble("innerAngle", obj.optDouble("shadowAngle", 135.0))).toFloat(),
            innerChoke = obj.optDouble("innerChoke", obj.optDouble("choke", 0.15)).toFloat(),
            innerOpacity = obj.optDouble("innerOpacity", obj.optDouble("shadowOpacity", 0.65)).toFloat().coerceIn(0f, 1f),
            innerUseGradient = obj.optBoolean("innerUseGradient", innerEndHex.isNotBlank()),
            innerColorArgb = parseHexColor(innerColHex, 0xFF000000L),
            innerEndColorArgb = parseHexColor(innerEndHex, 0xFF00E5FFL),
            innerGradientAngle = obj.optDouble("innerGradientAngle", 45.0).toFloat(),
            longShadowSize = obj.optDouble("longShadowSize", 0.15).toFloat().coerceIn(0f, 1f),
            longShadowAngle = longAngle,
            longShadowAngleDegrees = longAngle,
            longShadowColorArgb = parseHexColor(longColHex, 0xFF000000L),
            longShadowAlpha = obj.optDouble("longShadowAlpha", obj.optDouble("shadowOpacity", 0.25)).toFloat().coerceIn(0f, 1f),
            longShadowSolidity = obj.optDouble("longShadowSolidity", 1.0).toFloat().coerceIn(0f, 1f),
            longShadowFill = obj.optDouble("longShadowFill", 1.0).toFloat().coerceIn(0f, 1f),
            longShadowFade = obj.optDouble("longShadowFade", 0.0).toFloat().coerceIn(0f, 1f),
            longShadowFadeType = LongShadowFadeType.fromIdOrName(obj.optString("longShadowFadeType", "EXACT")),
            perspectiveSkewX = obj.optDouble("perspectiveSkewX", 25.0).toFloat().coerceIn(-75f, 75f),
            perspectiveScaleY = obj.optDouble("perspectiveScaleY", 0.5).toFloat().coerceIn(0.1f, 1.5f),
            perspectiveNearBlurPx = obj.optDouble("perspectiveNearBlurPx", 2.0).toFloat().coerceIn(0f, 30f),
            perspectiveFarBlurPx = obj.optDouble("perspectiveFarBlurPx", 36.0).toFloat().coerceIn(0f, 120f),
            perspectiveHorizonFade = obj.optDouble("perspectiveHorizonFade", 0.75).toFloat().coerceIn(0f, 1f),
            retroExtrusionDepthPx = obj.optDouble("retroExtrusionDepthPx", 16.0).toFloat().coerceIn(2f, 80f),
            retroOutlineWidthPx = obj.optDouble("retroOutlineWidthPx", 2.0).toFloat().coerceIn(0f, 16f),
            retroOffsetX = obj.optDouble("retroOffsetX", 14.0).toFloat().coerceIn(-100f, 100f),
            retroOffsetY = obj.optDouble("retroOffsetY", 14.0).toFloat().coerceIn(-100f, 100f),
            retroConnectCorners = obj.optBoolean("retroConnectCorners", true),
            retroOutlineThicknessPx = obj.optDouble("retroOutlineThicknessPx", 0.0).toFloat().coerceIn(0f, 16f),
            retroOutlineColorArgb = parseHexColor(retroOutlineColHex, 0xFF0F172AL),
            paperLiftBow = obj.optDouble("paperLiftBow", 0.55).toFloat().coerceIn(0.05f, 1f),
            paperLiftDistancePx = obj.optDouble("paperLiftDistancePx", 22.0).toFloat().coerceIn(4f, 80f),
            paperArchTightness = obj.optDouble("paperArchTightness", 0.45).toFloat().coerceIn(0.1f, 0.9f),
            paperCurlArchDepthPx = obj.optDouble("paperCurlArchDepthPx", 28.0).toFloat().coerceIn(5f, 80f),
            paperCornerDropOffsetPx = obj.optDouble("paperCornerDropOffsetPx", 18.0).toFloat().coerceIn(4f, 60f),
            paperCornerBlurPx = obj.optDouble("paperCornerBlurPx", 24.0).toFloat().coerceIn(4f, 60f),
            elevationLevelDp = obj.optDouble("elevationLevelDp", obj.optDouble("multiElevationHeight", 24.0)).toFloat().coerceIn(2f, 80f),
            ambientSoftness = obj.optDouble("ambientSoftness", 0.7).toFloat().coerceIn(0.1f, 1.5f),
            keyUmbraDarkness = obj.optDouble("keyUmbraDarkness", 0.45).toFloat().coerceIn(0.05f, 1f),
            multiElevationHeight = obj.optDouble("multiElevationHeight", obj.optDouble("elevationLevelDp", 24.0)).toFloat().coerceIn(1f, 100f),
            multiLightDirectionDeg = obj.optDouble("multiLightDirectionDeg", 135.0).toFloat(),
            multiColorTintSpread = obj.optDouble("multiColorTintSpread", 0.3).toFloat().coerceIn(0f, 1f),
            strokeEnabled = enableBorder,
            borderType = bType,
            strokePosition = sPos,
            strokeWidth = obj.optDouble("borderWidth", obj.optDouble("strokeWidth", 4.0)).toFloat(),
            borderCornerRadius = obj.optDouble("borderCornerRadius", obj.optDouble("cornerRadius", defaultCornerRadius.toDouble())).toFloat(),
            strokeOpacity = obj.optDouble("borderOpacity", obj.optDouble("strokeOpacity", 1.0)).toFloat().coerceIn(0f, 1f),
            strokeUseGradient = obj.optBoolean("borderIsGradient", obj.optBoolean("strokeUseGradient", borderEndHex.isNotBlank())),
            strokeColorArgb = parseHexColor(borderColHex, 0xFF22C55EL),
            strokeEndColorArgb = parseHexColor(borderEndHex, 0xFF00E5FFL),
            strokeGradientAngle = obj.optDouble("borderGradientAngle", obj.optDouble("strokeGradientAngle", 45.0)).toFloat(),
            dashLength = obj.optDouble("dashLength", 0.0).toFloat(),
            dashGap = obj.optDouble("dashGap", 0.0).toFloat()
        )
    }

    /**
     * Parses rich substring `text.spans` JSON array into [TextSpanStyleItem] entries.
     */
    fun parseTextSpansJson(spansArr: JSONArray?): List<TextSpanStyleItem> {
        if (spansArr == null || spansArr.length() == 0) return emptyList()
        val out = mutableListOf<TextSpanStyleItem>()
        for (i in 0 until spansArr.length()) {
            val s = spansArr.optJSONObject(i) ?: continue
            val start = s.optInt("start", 0).coerceAtLeast(0)
            val end = s.optInt("end", start).coerceAtLeast(start)
            if (end <= start) continue
            val rawFont = s.optString("font", s.optString("fontFamily", s.optString("fontAssetId", ""))).trim()
            val colHex = s.optString("color", "")
            val gradEndHex = s.optString("gradientEndColor", "")
            val bgHex = s.optString("bgHighlightColor", s.optString("highlightColor", ""))
            val strokeHex = s.optString("strokeColor", "#000000")
            val glowHex = s.optString("glowColor", "#00E676")
            out.add(
                TextSpanStyleItem(
                    id = s.optString("id", "span_$i").ifBlank { "span_$i" },
                    start = start,
                    end = end,
                    fontSizeSp = if (s.has("fontSize") || s.has("fontSizeSp")) {
                        s.optDouble("fontSize", s.optDouble("fontSizeSp", 36.0)).toFloat()
                    } else null,
                    sizeMultiplier = s.optDouble("sizeMultiplier", 1.0).toFloat().coerceIn(0.25f, 4f),
                    baselineShift = s.optDouble("baselineShift", 0.0).toFloat(),
                    letterSpacing = s.optDouble("letterSpacing", 0.0).toFloat(),
                    fontFamily = rawFont.takeIf { it.isNotBlank() }?.let { parseStudioFontFamily(it) },
                    fontAssetId = rawFont,
                    colorArgb = colHex.takeIf { it.isNotBlank() }?.let { parseHexColor(it, 0xFFFFFFFFL) },
                    isGradient = s.optBoolean("isGradient", gradEndHex.isNotBlank()),
                    gradientEndColorArgb = gradEndHex.takeIf { it.isNotBlank() }?.let { parseHexColor(it, 0xFF00E5FFL) },
                    gradientEndColorHex = gradEndHex.takeIf { it.isNotBlank() },
                    gradientAngle = s.optDouble("gradientAngle", 0.0).toFloat(),
                    isBold = s.optBoolean("bold", s.optBoolean("isBold", false)),
                    isItalic = s.optBoolean("italic", s.optBoolean("isItalic", false)),
                    isUnderlined = s.optBoolean("underline", s.optBoolean("isUnderlined", false)),
                    isStrikethrough = s.optBoolean("strikethrough", s.optBoolean("isStrikethrough", false)),
                    isUppercase = s.optBoolean("uppercase", s.optBoolean("isUppercase", false)),
                    strokeWidth = s.optDouble("strokeWidth", 0.0).toFloat(),
                    strokeColorArgb = parseHexColor(strokeHex, 0xFF000000L),
                    glowRadius = s.optDouble("glowRadius", 0.0).toFloat(),
                    glowColorArgb = parseHexColor(glowHex, 0xFF00E676L),
                    bgHighlightColorArgb = bgHex.takeIf { it.isNotBlank() }?.let { parseHexColor(it, 0x88000000L) },
                    rotationZ = s.optDouble("rotationZ", 0.0).toFloat(),
                    skewX = s.optDouble("skewX", 0.0).toFloat(),
                    depth3d = s.optDouble("depth3d", 0.0).toFloat()
                )
            )
        }
        return out
    }

    fun parseDropShadowJson(fxObj: JSONObject, index: Int): BorderShadowItem {
        val hasOffsets = fxObj.has("offsetX") || fxObj.has("offsetY")
        val ox = fxObj.optDouble("offsetX", 0.0).toFloat()
        val oy = fxObj.optDouble("offsetY", 14.0).toFloat()
        val computedDist = if (hasOffsets && !fxObj.has("distance")) hypot(ox, oy) else fxObj.optDouble("distance", 14.0).toFloat()
        val computedAngle = if (hasOffsets && !fxObj.has("angle")) {
            ((Math.toDegrees(atan2(oy.toDouble(), ox.toDouble())).toFloat() + 360f) % 360f)
        } else {
            fxObj.optDouble("angle", 135.0).toFloat()
        }
        val blur = fxObj.optDouble("blur", fxObj.optDouble("blurRadius", fxObj.optDouble("radius", 18.0))).toFloat()
        val colorHex = fxObj.optString("color", "#000000")
        val parsedArgb = parseHexColor(colorHex, 0xFF000000L)
        val extractedAlpha = extractAlphaFromHex(colorHex)
        val opacity = if (fxObj.has("opacity")) fxObj.optDouble("opacity", 0.7).toFloat() else (extractedAlpha ?: 0.7f)
        val endColorHex = fxObj.optString("endColor", fxObj.optString("gradientEndColor", ""))
        return BorderShadowItem(
            id = "bs_${UUID.randomUUID().toString().take(5)}",
            name = "Drop Shadow FX #$index",
            enabled = fxObj.optBoolean("enabled", true),
            dropShadowEnabled = true,
            innerShadowEnabled = false,
            strokeEnabled = false,
            shadowColorArgb = parsedArgb,
            shadowEndColorArgb = parseHexColor(endColorHex, 0xFF059669L),
            shadowUseGradient = fxObj.optBoolean("useGradient", endColorHex.isNotBlank()),
            shadowGradientAngle = fxObj.optDouble("gradientAngle", 45.0).toFloat(),
            shadowDistancePx = computedDist,
            shadowRadius = blur,
            shadowAngleDegrees = computedAngle,
            shadowSpread = fxObj.optDouble("spread", 0.1).toFloat(),
            shadowEdgeHardness = fxObj.optDouble("hardness", fxObj.optDouble("edgeHardness", 0.25)).toFloat(),
            shadowScaleZoom = fxObj.optDouble("scale", fxObj.optDouble("scaleZoom", 1.0)).toFloat(),
            shadowOpacity = opacity.coerceIn(0f, 1f)
        )
    }

    fun parseInnerShadowJson(fxObj: JSONObject, index: Int): BorderShadowItem {
        val blur = fxObj.optDouble("blur", fxObj.optDouble("blurRadius", fxObj.optDouble("radius", 12.0))).toFloat()
        val colorHex = fxObj.optString("color", "#000000")
        val parsedArgb = parseHexColor(colorHex, 0xFF000000L)
        val extractedAlpha = extractAlphaFromHex(colorHex)
        val opacity = if (fxObj.has("opacity")) fxObj.optDouble("opacity", 0.65).toFloat() else (extractedAlpha ?: 0.65f)
        val endColorHex = fxObj.optString("endColor", fxObj.optString("gradientEndColor", ""))
        return BorderShadowItem(
            id = "bs_${UUID.randomUUID().toString().take(5)}",
            name = "Inner Shadow FX #$index",
            enabled = fxObj.optBoolean("enabled", true),
            dropShadowEnabled = false,
            innerShadowEnabled = true,
            strokeEnabled = false,
            innerColorArgb = parsedArgb,
            innerEndColorArgb = parseHexColor(endColorHex, 0xFF00E5FFL),
            innerUseGradient = fxObj.optBoolean("useGradient", endColorHex.isNotBlank()),
            innerGradientAngle = fxObj.optDouble("gradientAngle", 45.0).toFloat(),
            innerDistancePx = fxObj.optDouble("distance", 6.0).toFloat(),
            innerRadius = blur,
            innerAngleDegrees = fxObj.optDouble("angle", 135.0).toFloat(),
            innerChoke = fxObj.optDouble("choke", 0.15).toFloat(),
            innerOpacity = opacity.coerceIn(0f, 1f)
        )
    }

    fun parseStrokeJson(fxObj: JSONObject, defaultCornerRadius: Float, index: Int): BorderShadowItem {
        val endColorHex = fxObj.optString("endColor", fxObj.optString("gradientEndColor", ""))
        return BorderShadowItem(
            id = "bs_${UUID.randomUUID().toString().take(5)}",
            name = "Border Stroke FX #$index",
            enabled = fxObj.optBoolean("enabled", true),
            dropShadowEnabled = false,
            innerShadowEnabled = false,
            strokeEnabled = true,
            borderType = parseBorderStrokeType(fxObj.optString("type", fxObj.optString("position", "outer"))),
            strokeWidth = fxObj.optDouble("width", fxObj.optDouble("strokeWidth", 4.0)).toFloat(),
            borderCornerRadius = fxObj.optDouble("cornerRadius", defaultCornerRadius.toDouble()).toFloat(),
            strokeColorArgb = parseHexColor(fxObj.optString("color", "#22C55E"), 0xFF22C55EL),
            strokeEndColorArgb = parseHexColor(endColorHex, 0xFF00E5FFL),
            strokeUseGradient = fxObj.optBoolean("useGradient", endColorHex.isNotBlank()),
            strokeGradientAngle = fxObj.optDouble("gradientAngle", 45.0).toFloat(),
            strokeOpacity = fxObj.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
            dashLength = fxObj.optDouble("dashLength", 0.0).toFloat(),
            dashGap = fxObj.optDouble("dashGap", 0.0).toFloat()
        )
    }

    /**
     * Applies a Hobby / Catmull-Rom Cubic Tangent Smoothing pass (`tangent = (next - prev) * 0.28f`)
     * ONLY when `autoSmooth == true` is explicitly requested on the Bezier path or an individual
     * node explicitly requests smooth tangent synthesis without zero-handle corner constraints.
     *
     * Nodes with omitted handles or `{0, 0}` handles default to sharp `CORNER` vertices (`handleIn = point`, `handleOut = point`)
     * so angular/chamfered HUD shapes, polygons, and tech circuit lines render with razor-sharp straight segments.
     */
    fun smoothBezierNodesIfNeeded(
        rawNodes: List<BezierNode>,
        isClosed: Boolean,
        autoSmooth: Boolean
    ): List<BezierNode> {
        if (rawNodes.size < 2 || !autoSmooth) return rawNodes

        return rawNodes.mapIndexed { i, node ->
            val inDist = hypot(node.controlIn.x - node.point.x, node.controlIn.y - node.point.y)
            val outDist = hypot(node.controlOut.x - node.point.x, node.controlOut.y - node.point.y)
            val hasNonZeroHandles = inDist >= 0.5f || outDist >= 0.5f

            if (!hasNonZeroHandles && node.effectiveHandleMode() != "corner") {
                val prev = if (i > 0) rawNodes[i - 1].point else if (isClosed) rawNodes.last().point else node.point
                val next = if (i < rawNodes.lastIndex) rawNodes[i + 1].point else if (isClosed) rawNodes.first().point else node.point
                val tension = 0.28f
                val dx = (next.x - prev.x) * tension
                val dy = (next.y - prev.y) * tension
                node.copy(
                    controlIn = Vec2(node.point.x - dx, node.point.y - dy),
                    controlOut = Vec2(node.point.x + dx, node.point.y + dy),
                    isSmooth = true,
                    nodeType = "SMOOTH",
                    handleMode = "smooth"
                )
            } else {
                node
            }
        }
    }

    /**
     * Detects and repairs Bezier node lists that were previously corrupted by automatic
     * `tension = 0.28f` Catmull-Rom tangent synthesis on zero-handle polygons/polylines.
     */
    fun repairLegacyAutoSmoothedPolygonNodesIfNeeded(
        nodes: List<BezierNode>,
        isClosed: Boolean
    ): List<BezierNode> {
        val realNodes = nodes.filterNot { it.isContourBreakSentinel() }
        if (realNodes.size < 2) return nodes
        var matchCount = 0
        var nonTrivialCount = 0
        for (i in realNodes.indices) {
            val node = realNodes[i]
            val prev = if (i > 0) realNodes[i - 1].point else if (isClosed) realNodes.last().point else node.point
            val next = if (i < realNodes.lastIndex) realNodes[i + 1].point else if (isClosed) realNodes.first().point else node.point
            val expectedDx = (next.x - prev.x) * 0.28f
            val expectedDy = (next.y - prev.y) * 0.28f
            if (hypot(expectedDx, expectedDy) > 1.0f) {
                nonTrivialCount++
                val expectedInX = node.point.x - expectedDx
                val expectedInY = node.point.y - expectedDy
                val expectedOutX = node.point.x + expectedDx
                val expectedOutY = node.point.y + expectedDy
                val inErr = hypot(node.controlIn.x - expectedInX, node.controlIn.y - expectedInY)
                val outErr = hypot(node.controlOut.x - expectedOutX, node.controlOut.y - expectedOutY)
                if (inErr <= 1.75f && outErr <= 1.75f) {
                    matchCount++
                }
            }
        }
        if (nonTrivialCount >= 2 && matchCount == nonTrivialCount) {
            return nodes.map { n ->
                if (n.isContourBreakSentinel()) {
                    n
                } else {
                    n.copy(
                        controlIn = n.point,
                        controlOut = n.point,
                        isSmooth = false,
                        nodeType = "CORNER",
                        handleMode = "corner"
                    )
                }
            }
        }
        return nodes
    }

    private fun resolveHandleCoordinate(
        anchor: Float,
        rawHandleVal: Float,
        isExplicitDeltaKey: Boolean
    ): Float {
        if (isExplicitDeltaKey) return anchor + rawHandleVal
        if (abs(rawHandleVal) < 0.001f && abs(anchor) > 1f) {
            return anchor
        }
        // Heuristic for `handleInX` / `handleOutX` which AI models may provide either as
        // relative offsets (e.g. -40.0) or absolute coordinates (e.g. 440.0 when anchor is 480.0):
        val distIfAbsolute = abs(rawHandleVal - anchor)
        val distIfRelative = abs(rawHandleVal)
        return if (abs(anchor) > 120f && distIfAbsolute < distIfRelative * 0.65f) {
            rawHandleVal
        } else {
            anchor + rawHandleVal
        }
    }

    /**
     * Parses an SVG path string (`M`, `L`, `H`, `V`, `C`, `Q`, `Z`) into sharp/curved [BezierNode]s.
     */
    fun parseSvgPathDataToBezierNodes(
        dStr: String?,
        idPrefix: String = "svg"
    ): List<BezierNode> {
        if (dStr.isNullOrBlank()) return emptyList()
        val tokenRegex = Regex("""([MmLlHhVvCcQqZz])|([-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?)""")
        val tokens = tokenRegex.findAll(dStr).map { it.value }.toList()
        if (tokens.isEmpty()) return emptyList()

        val nodes = mutableListOf<BezierNode>()
        var idx = 0
        var cmd = 'M'
        var curX = 0f
        var curY = 0f
        var startX = 0f
        var startY = 0f

        fun nextFloat(): Float? {
            if (idx >= tokens.size) return null
            val v = tokens[idx].toFloatOrNull() ?: return null
            idx++
            return v
        }

        while (idx < tokens.size) {
            val t = tokens[idx]
            val firstChar = t[0]
            if (firstChar.isLetter()) {
                cmd = firstChar
                idx++
                if (cmd == 'Z' || cmd == 'z') {
                    curX = startX
                    curY = startY
                    continue
                }
            }
            when (cmd) {
                'M', 'm' -> {
                    val x = nextFloat() ?: break
                    val y = nextFloat() ?: break
                    curX = if (cmd == 'm') curX + x else x
                    curY = if (cmd == 'm') curY + y else y
                    startX = curX
                    startY = curY
                    val pt = Vec2(curX, curY)
                    nodes.add(
                        BezierNode(
                            id = "${idPrefix}_${nodes.size}",
                            point = pt,
                            controlIn = pt,
                            controlOut = pt,
                            isSmooth = false,
                            nodeType = "CORNER",
                            handleMode = "corner"
                        )
                    )
                    cmd = if (cmd == 'm') 'l' else 'L'
                }
                'L', 'l' -> {
                    val x = nextFloat() ?: break
                    val y = nextFloat() ?: break
                    curX = if (cmd == 'l') curX + x else x
                    curY = if (cmd == 'l') curY + y else y
                    val pt = Vec2(curX, curY)
                    nodes.add(
                        BezierNode(
                            id = "${idPrefix}_${nodes.size}",
                            point = pt,
                            controlIn = pt,
                            controlOut = pt,
                            isSmooth = false,
                            nodeType = "CORNER",
                            handleMode = "corner"
                        )
                    )
                }
                'H', 'h' -> {
                    val x = nextFloat() ?: break
                    curX = if (cmd == 'h') curX + x else x
                    val pt = Vec2(curX, curY)
                    nodes.add(
                        BezierNode(
                            id = "${idPrefix}_${nodes.size}",
                            point = pt,
                            controlIn = pt,
                            controlOut = pt,
                            isSmooth = false,
                            nodeType = "CORNER",
                            handleMode = "corner"
                        )
                    )
                }
                'V', 'v' -> {
                    val y = nextFloat() ?: break
                    curY = if (cmd == 'v') curY + y else y
                    val pt = Vec2(curX, curY)
                    nodes.add(
                        BezierNode(
                            id = "${idPrefix}_${nodes.size}",
                            point = pt,
                            controlIn = pt,
                            controlOut = pt,
                            isSmooth = false,
                            nodeType = "CORNER",
                            handleMode = "corner"
                        )
                    )
                }
                'C', 'c' -> {
                    val x1 = nextFloat() ?: break
                    val y1 = nextFloat() ?: break
                    val x2 = nextFloat() ?: break
                    val y2 = nextFloat() ?: break
                    val x = nextFloat() ?: break
                    val y = nextFloat() ?: break
                    val cp1 = if (cmd == 'c') Vec2(curX + x1, curY + y1) else Vec2(x1, y1)
                    val cp2 = if (cmd == 'c') Vec2(curX + x2, curY + y2) else Vec2(x2, y2)
                    val endPt = if (cmd == 'c') Vec2(curX + x, curY + y) else Vec2(x, y)
                    if (nodes.isNotEmpty()) {
                        val prev = nodes.last()
                        val hasOut = hypot(cp1.x - prev.point.x, cp1.y - prev.point.y) > 0.5f
                        nodes[nodes.lastIndex] = prev.copy(
                            controlOut = cp1,
                            isSmooth = prev.isSmooth || hasOut,
                            nodeType = if (prev.isSmooth || hasOut) "SMOOTH" else "CORNER",
                            handleMode = if (prev.isSmooth || hasOut) "smooth" else "corner"
                        )
                    }
                    val hasIn = hypot(cp2.x - endPt.x, cp2.y - endPt.y) > 0.5f
                    nodes.add(
                        BezierNode(
                            id = "${idPrefix}_${nodes.size}",
                            point = endPt,
                            controlIn = cp2,
                            controlOut = endPt,
                            isSmooth = hasIn,
                            nodeType = if (hasIn) "SMOOTH" else "CORNER",
                            handleMode = if (hasIn) "smooth" else "corner"
                        )
                    )
                    curX = endPt.x
                    curY = endPt.y
                }
                'Q', 'q' -> {
                    val x1 = nextFloat() ?: break
                    val y1 = nextFloat() ?: break
                    val x = nextFloat() ?: break
                    val y = nextFloat() ?: break
                    val qCp = if (cmd == 'q') Vec2(curX + x1, curY + y1) else Vec2(x1, y1)
                    val endPt = if (cmd == 'q') Vec2(curX + x, curY + y) else Vec2(x, y)
                    val hasCurve = hypot(qCp.x - endPt.x, qCp.y - endPt.y) > 0.5f
                    nodes.add(
                        BezierNode(
                            id = "${idPrefix}_${nodes.size}",
                            point = endPt,
                            controlIn = qCp,
                            controlOut = endPt,
                            isSmooth = hasCurve,
                            nodeType = if (hasCurve) "SMOOTH" else "CORNER",
                            handleMode = if (hasCurve) "smooth" else "corner"
                        )
                    )
                    curX = endPt.x
                    curY = endPt.y
                }
                else -> {
                    idx++
                }
            }
        }
        // Remove duplicate closing point if coincident with start point
        if (nodes.size >= 3) {
            val first = nodes.first()
            val last = nodes.last()
            if (hypot(first.point.x - last.point.x, first.point.y - last.point.y) <= 0.5f) {
                nodes[0] = first.copy(
                    controlIn = last.controlIn,
                    isSmooth = first.isSmooth || last.isSmooth,
                    handleMode = if (first.isSmooth || last.isSmooth) "smooth" else first.handleMode
                )
                nodes.removeAt(nodes.lastIndex)
            }
        }
        return nodes
    }

    fun parseRawBezierNodeArray(
        nodesArr: JSONArray?,
        isClosed: Boolean,
        autoSmooth: Boolean,
        idPrefix: String = "node"
    ): List<BezierNode> {
        if (nodesArr == null || nodesArr.length() == 0) return emptyList()
        val rawNodes = mutableListOf<BezierNode>()

        for (nIdx in 0 until nodesArr.length()) {
            val arrItem = nodesArr.optJSONArray(nIdx)
            if (arrItem != null && arrItem.length() >= 2) {
                val nx = arrItem.optDouble(0, 0.0).toFloat()
                val ny = arrItem.optDouble(1, 0.0).toFloat()
                val inDx = if (arrItem.length() >= 4) arrItem.optDouble(2, 0.0).toFloat() else 0f
                val inDy = if (arrItem.length() >= 4) arrItem.optDouble(3, 0.0).toFloat() else 0f
                val outDx = if (arrItem.length() >= 6) arrItem.optDouble(4, 0.0).toFloat() else -inDx
                val outDy = if (arrItem.length() >= 6) arrItem.optDouble(5, 0.0).toFloat() else -inDy
                val hasHandles = hypot(inDx, inDy) > 0.5f || hypot(outDx, outDy) > 0.5f
                val pt = Vec2(nx, ny)
                rawNodes.add(
                    BezierNode(
                        id = "${idPrefix}_$nIdx",
                        point = pt,
                        controlIn = if (hasHandles) Vec2(nx + inDx, ny + inDy) else pt,
                        controlOut = if (hasHandles) Vec2(nx + outDx, ny + outDy) else pt,
                        isSmooth = hasHandles,
                        nodeType = if (hasHandles) "SMOOTH" else "CORNER",
                        handleMode = if (hasHandles) "smooth" else "corner"
                    )
                )
                continue
            }

            val nObj = nodesArr.optJSONObject(nIdx) ?: continue
            val posObj = nObj.optJSONObject("position") ?: nObj.optJSONObject("point")
            val handleInObj = nObj.optJSONObject("handleIn") ?: nObj.optJSONObject("controlIn")
            val handleOutObj = nObj.optJSONObject("handleOut") ?: nObj.optJSONObject("controlOut")

            val nx = when {
                posObj != null && posObj.has("x") -> posObj.optDouble("x", 0.0).toFloat()
                nObj.has("x") -> nObj.optDouble("x", 0.0).toFloat()
                nObj.has("px") -> nObj.optDouble("px", 0.0).toFloat()
                else -> 0f
            }
            val ny = when {
                posObj != null && posObj.has("y") -> posObj.optDouble("y", 0.0).toFloat()
                nObj.has("y") -> nObj.optDouble("y", 0.0).toFloat()
                nObj.has("py") -> nObj.optDouble("py", 0.0).toFloat()
                else -> 0f
            }

            val rawNodeType = nObj.optString("nodeType", nObj.optString("type", "")).trim().uppercase(Locale.US)
            val rawHandleMode = nObj.optString("handleMode", "").trim().lowercase(Locale.US)

            val inX = when {
                nObj.has("inDx") -> nx + nObj.optDouble("inDx", 0.0).toFloat()
                nObj.has("handleInX") -> resolveHandleCoordinate(nx, nObj.optDouble("handleInX", 0.0).toFloat(), false)
                handleInObj != null && handleInObj.has("x") -> resolveHandleCoordinate(nx, handleInObj.optDouble("x", 0.0).toFloat(), false)
                nObj.has("cp1x") -> nObj.optDouble("cp1x", nx.toDouble()).toFloat()
                nObj.has("inX") -> nObj.optDouble("inX", nx.toDouble()).toFloat()
                else -> nx
            }
            val inY = when {
                nObj.has("inDy") -> ny + nObj.optDouble("inDy", 0.0).toFloat()
                nObj.has("handleInY") -> resolveHandleCoordinate(ny, nObj.optDouble("handleInY", 0.0).toFloat(), false)
                handleInObj != null && handleInObj.has("y") -> resolveHandleCoordinate(ny, handleInObj.optDouble("y", 0.0).toFloat(), false)
                nObj.has("cp1y") -> nObj.optDouble("cp1y", ny.toDouble()).toFloat()
                nObj.has("inY") -> nObj.optDouble("inY", ny.toDouble()).toFloat()
                else -> ny
            }
            val outX = when {
                nObj.has("outDx") -> nx + nObj.optDouble("outDx", 0.0).toFloat()
                nObj.has("handleOutX") -> resolveHandleCoordinate(nx, nObj.optDouble("handleOutX", 0.0).toFloat(), false)
                handleOutObj != null && handleOutObj.has("x") -> resolveHandleCoordinate(nx, handleOutObj.optDouble("x", 0.0).toFloat(), false)
                nObj.has("cp2x") -> nObj.optDouble("cp2x", nx.toDouble()).toFloat()
                nObj.has("outX") -> nObj.optDouble("outX", nx.toDouble()).toFloat()
                else -> nx
            }
            val outY = when {
                nObj.has("outDy") -> ny + nObj.optDouble("outDy", 0.0).toFloat()
                nObj.has("handleOutY") -> resolveHandleCoordinate(ny, nObj.optDouble("handleOutY", 0.0).toFloat(), false)
                handleOutObj != null && handleOutObj.has("y") -> resolveHandleCoordinate(ny, handleOutObj.optDouble("y", 0.0).toFloat(), false)
                nObj.has("cp2y") -> nObj.optDouble("cp2y", ny.toDouble()).toFloat()
                nObj.has("outY") -> nObj.optDouble("outY", ny.toDouble()).toFloat()
                else -> ny
            }

            val hasNonZeroHandles = hypot(inX - nx, inY - ny) >= 0.5f || hypot(outX - nx, outY - ny) >= 0.5f
            val isExplicitCorner = rawHandleMode in listOf("corner", "sharp", "linear") ||
                rawNodeType in listOf("CORNER", "SHARP", "LINEAR") ||
                (nObj.has("smooth") && !nObj.optBoolean("smooth", true))
            val isExplicitUnlinked = rawHandleMode in listOf("unlinked", "cusp", "free") ||
                rawNodeType in listOf("UNLINKED", "CUSP")

            val resolvedHandleMode = when {
                isExplicitCorner -> "corner"
                isExplicitUnlinked -> "unlinked"
                hasNonZeroHandles -> "smooth"
                autoSmooth -> "smooth"
                else -> "corner"
            }
            val smoothFlag = resolvedHandleMode != "corner"
            val resolvedNodeType = when (resolvedHandleMode) {
                "unlinked" -> "UNLINKED"
                "smooth" -> "SMOOTH"
                else -> "CORNER"
            }
            val finalIn = if (resolvedHandleMode == "corner") Vec2(nx, ny) else Vec2(inX, inY)
            val finalOut = if (resolvedHandleMode == "corner") Vec2(nx, ny) else Vec2(outX, outY)

            rawNodes.add(
                BezierNode(
                    id = nObj.optString("id", "${idPrefix}_$nIdx").ifBlank { "${idPrefix}_$nIdx" },
                    point = Vec2(nx, ny),
                    controlIn = finalIn,
                    controlOut = finalOut,
                    isSmooth = smoothFlag,
                    nodeType = resolvedNodeType,
                    handleMode = resolvedHandleMode
                )
            )
        }

        return smoothBezierNodesIfNeeded(
            rawNodes = rawNodes,
            isClosed = isClosed,
            autoSmooth = autoSmooth
        )
    }

    /**
     * Parses Bezier nodes supporting:
     * 1. Explicit absolute local handles (`inX`, `inY`, `outX`, `outY` or `cp1x`, `cp1y`, `cp2x`, `cp2y`)
     * 2. Relative or absolute `handleIn: {x, y}`, `handleOut: {x, y}`, `handleInX`, `handleInY`, `handleOutX`, `handleOutY` and `inDx`, `inDy`, `outDx`, `outDy`
     * 3. Zero-handle preservation (`handleMode = "corner"`, `isSmooth = false`) so polygons, chamfered HUD containers,
     *    and circuit lines stay 100% straight unless `autoSmooth == true` or non-zero handles are provided.
     * 4. Automatic artboard-space -> layer-local bounding-box normalization.
     */
    fun parseAndNormalizeBezierNodes(
        nodesArr: JSONArray?,
        isClosed: Boolean,
        autoSmooth: Boolean,
        coordSpace: String,
        hasExplicitPosition: Boolean,
        initialPosX: Float,
        initialPosY: Float,
        initialW: Float,
        initialH: Float,
        fallbackSvgPathData: String? = null
    ): Triple<List<BezierNode>, Pair<Float, Float>, Pair<Float, Float>> {
        val parsedFromArr = parseRawBezierNodeArray(
            nodesArr = nodesArr,
            isClosed = isClosed,
            autoSmooth = autoSmooth,
            idPrefix = "node"
        )
        val smoothedNodes = if (parsedFromArr.isNotEmpty()) {
            parsedFromArr
        } else {
            parseSvgPathDataToBezierNodes(fallbackSvgPathData, idPrefix = "node")
        }
        if (smoothedNodes.isEmpty()) {
            return Triple(emptyList(), initialPosX to initialPosY, initialW to initialH)
        }

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (n in smoothedNodes) {
            minX = min(minX, min(n.point.x, min(n.controlIn.x, n.controlOut.x)))
            minY = min(minY, min(n.point.y, min(n.controlIn.y, n.controlOut.y)))
            maxX = max(maxX, max(n.point.x, max(n.controlIn.x, n.controlOut.x)))
            maxY = max(maxY, max(n.point.y, max(n.controlIn.y, n.controlOut.y)))
        }

        // Detect artboard-space coordinates even if AI also emitted explicit x/y on the layer
        val looksLikeArtboardSpaceWithExplicitPos = hasExplicitPosition &&
            minX >= initialPosX - 24f &&
            minY >= initialPosY - 24f &&
            (minX > 48f || minY > 48f)

        val isArtboardSpace = coordSpace.equals("artboard", ignoreCase = true) ||
            coordSpace.equals("canvas", ignoreCase = true) ||
            !hasExplicitPosition ||
            looksLikeArtboardSpaceWithExplicitPos
        if (!isArtboardSpace) {
            val calcW = max(initialW, (maxX - min(0f, minX) + 8f).coerceAtLeast(16f))
            val calcH = max(initialH, (maxY - min(0f, minY) + 8f).coerceAtLeast(16f))
            return Triple(smoothedNodes, initialPosX to initialPosY, calcW to calcH)
        }

        val pad = 8f
        val normPosX = minX - pad
        val normPosY = minY - pad
        val normW = (maxX - minX + pad * 2f).coerceAtLeast(32f)
        val normH = (maxY - minY + pad * 2f).coerceAtLeast(32f)
        val shifted = smoothedNodes.map { n ->
            n.copy(
                point = Vec2(n.point.x - normPosX, n.point.y - normPosY),
                controlIn = Vec2(n.controlIn.x - normPosX, n.controlIn.y - normPosY),
                controlOut = Vec2(n.controlOut.x - normPosX, n.controlOut.y - normPosY)
            )
        }
        return Triple(shifted, normPosX to normPosY, normW to normH)
    }

    /**
     * Parses multi-contour `contours: [...]` JSON array (or single `nodes: [...]` / `svgPathData` fallback)
     * and normalizes all contours into a shared layer-local coordinate frame.
     */
    fun parseAndNormalizeBezierContours(
        contoursArr: JSONArray?,
        fallbackNodesArr: JSONArray?,
        defaultClosed: Boolean,
        autoSmooth: Boolean,
        coordSpace: String,
        hasExplicitPosition: Boolean,
        initialPosX: Float,
        initialPosY: Float,
        initialW: Float,
        initialH: Float,
        layerId: String,
        fallbackSvgPathData: String? = null
    ): Triple<List<BezierContour>, Pair<Float, Float>, Pair<Float, Float>> {
        if (contoursArr == null || contoursArr.length() == 0) {
            val (nodes, posPair, sizePair) = parseAndNormalizeBezierNodes(
                nodesArr = fallbackNodesArr,
                isClosed = defaultClosed,
                autoSmooth = autoSmooth,
                coordSpace = coordSpace,
                hasExplicitPosition = hasExplicitPosition,
                initialPosX = initialPosX,
                initialPosY = initialPosY,
                initialW = initialW,
                initialH = initialH,
                fallbackSvgPathData = fallbackSvgPathData
            )
            val singleContour = if (nodes.isNotEmpty()) {
                listOf(
                    BezierContour(
                        id = "${layerId}_c1",
                        name = "Contour 1",
                        closed = defaultClosed,
                        booleanMode = BezierBooleanMode.UNION,
                        nodes = nodes
                    )
                )
            } else {
                emptyList()
            }
            return Triple(singleContour, posPair, sizePair)
        }

        val rawContours = mutableListOf<BezierContour>()
        for (cIdx in 0 until contoursArr.length()) {
            val cObj = contoursArr.optJSONObject(cIdx) ?: continue
            val cId = cObj.optString("id", "${layerId}_c${cIdx + 1}").ifBlank { "${layerId}_c${cIdx + 1}" }
            val cName = cObj.optString("name", "Contour ${cIdx + 1}").ifBlank { "Contour ${cIdx + 1}" }
            val cClosed = cObj.optBoolean("closed", cObj.optBoolean("isClosed", defaultClosed))
            val defaultMode = if (cIdx == 0) "union" else "subtract"
            val cMode = BezierBooleanMode.fromWireValue(
                cObj.optString("booleanMode", cObj.optString("mode", defaultMode))
            )
            val cAutoSmooth = cObj.optBoolean("autoSmooth", autoSmooth)
            val cNodesArr = cObj.optJSONArray("nodes")
                ?: cObj.optJSONArray("points")
                ?: cObj.optJSONArray("vertices")
            val cParsedNodes = parseRawBezierNodeArray(
                nodesArr = cNodesArr,
                isClosed = cClosed,
                autoSmooth = cAutoSmooth,
                idPrefix = "c${cIdx + 1}_node"
            )
            val cNodes = if (cParsedNodes.isNotEmpty()) {
                cParsedNodes
            } else {
                parseSvgPathDataToBezierNodes(
                    cObj.optString("d", cObj.optString("path", cObj.optString("svgPathData", ""))),
                    idPrefix = "c${cIdx + 1}_node"
                )
            }
            if (cNodes.isNotEmpty()) {
                rawContours.add(
                    BezierContour(
                        id = cId,
                        name = cName,
                        closed = cClosed,
                        booleanMode = cMode,
                        nodes = cNodes
                    )
                )
            }
        }

        if (rawContours.isEmpty()) {
            return Triple(emptyList(), initialPosX to initialPosY, initialW to initialH)
        }

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (c in rawContours) {
            for (n in c.nodes) {
                minX = min(minX, min(n.point.x, min(n.controlIn.x, n.controlOut.x)))
                minY = min(minY, min(n.point.y, min(n.controlIn.y, n.controlOut.y)))
                maxX = max(maxX, max(n.point.x, max(n.controlIn.x, n.controlOut.x)))
                maxY = max(maxY, max(n.point.y, max(n.controlIn.y, n.controlOut.y)))
            }
        }

        val looksLikeArtboardSpaceWithExplicitPos = hasExplicitPosition &&
            minX >= initialPosX - 24f &&
            minY >= initialPosY - 24f &&
            (minX > 48f || minY > 48f)

        val isArtboardSpace = coordSpace.equals("artboard", ignoreCase = true) ||
            coordSpace.equals("canvas", ignoreCase = true) ||
            !hasExplicitPosition ||
            looksLikeArtboardSpaceWithExplicitPos
        if (!isArtboardSpace) {
            val calcW = max(initialW, (maxX - min(0f, minX) + 8f).coerceAtLeast(16f))
            val calcH = max(initialH, (maxY - min(0f, minY) + 8f).coerceAtLeast(16f))
            return Triple(rawContours, initialPosX to initialPosY, calcW to calcH)
        }

        val pad = 8f
        val normPosX = minX - pad
        val normPosY = minY - pad
        val normW = (maxX - minX + pad * 2f).coerceAtLeast(32f)
        val normH = (maxY - minY + pad * 2f).coerceAtLeast(32f)
        val shiftedContours = rawContours.map { c ->
            c.copy(
                nodes = c.nodes.map { n ->
                    n.copy(
                        point = Vec2(n.point.x - normPosX, n.point.y - normPosY),
                        controlIn = Vec2(n.controlIn.x - normPosX, n.controlIn.y - normPosY),
                        controlOut = Vec2(n.controlOut.x - normPosX, n.controlOut.y - normPosY)
                    )
                }
            )
        }
        return Triple(shiftedContours, normPosX to normPosY, normW to normH)
    }

    fun resolvePerspective(
        base: PerspectiveState, corners: Map<Int, Vec2>, perspObj: JSONObject?,
        posX: Float, posY: Float, width: Float, height: Float
    ): PerspectiveState {
        if (corners.size < 4 && perspObj != null && (perspObj.has("tlX") || perspObj.has("topLeftX"))) {
            val tl = Vec2(perspObj.optDouble("tlX", perspObj.optDouble("topLeftX", 0.0)).toFloat(), perspObj.optDouble("tlY", perspObj.optDouble("topLeftY", 0.0)).toFloat())
            val tr = Vec2(perspObj.optDouble("trX", perspObj.optDouble("topRightX", 0.0)).toFloat(), perspObj.optDouble("trY", perspObj.optDouble("topRightY", 0.0)).toFloat())
            val br = Vec2(perspObj.optDouble("brX", perspObj.optDouble("bottomRightX", 0.0)).toFloat(), perspObj.optDouble("brY", perspObj.optDouble("bottomRightY", 0.0)).toFloat())
            val bl = Vec2(perspObj.optDouble("blX", perspObj.optDouble("bottomLeftX", 0.0)).toFloat(), perspObj.optDouble("blY", perspObj.optDouble("bottomLeftY", 0.0)).toFloat())
            return base.copy(enabled = true, topLeftOffset = tl, topRightOffset = tr, bottomRightOffset = br, bottomLeftOffset = bl)
        }
        if (corners.size < 4) return base
        val w = width.coerceAtLeast(1f)
        val h = height.coerceAtLeast(1f)
        val right = posX + w
        val bottom = posY + h
        val c0 = corners[0] ?: return base
        val c1 = corners[1] ?: return base
        val c2 = corners[2] ?: return base
        val c3 = corners[3] ?: return base
        val tl = Vec2((c0.x - posX) / w, (c0.y - posY) / h)
        val tr = Vec2((c1.x - right) / w, (c1.y - posY) / h)
        val br = Vec2((c2.x - right) / w, (c2.y - bottom) / h)
        val bl = Vec2((c3.x - posX) / w, (c3.y - bottom) / h)
        val hasDisp = abs(tl.x) > 0.001f || abs(tl.y) > 0.001f || abs(tr.x) > 0.001f || abs(tr.y) > 0.001f ||
            abs(br.x) > 0.001f || abs(br.y) > 0.001f || abs(bl.x) > 0.001f || abs(bl.y) > 0.001f
        return base.copy(enabled = base.enabled || hasDisp, topLeftOffset = tl, topRightOffset = tr, bottomRightOffset = br, bottomLeftOffset = bl)
    }

    fun parseHexColor(hex: String?, defaultArgb: Long): Long {
        if (hex.isNullOrBlank()) return defaultArgb
        val clean = hex.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        return runCatching {
            when (clean.length) {
                3 -> (0xFF000000L or "${clean[0]}${clean[0]}${clean[1]}${clean[1]}${clean[2]}${clean[2]}".toLong(16))
                6 -> (0xFF000000L or clean.toLong(16))
                8 -> clean.toLong(16)
                else -> defaultArgb
            }
        }.getOrDefault(defaultArgb)
    }

    fun extractAlphaFromHex(hex: String?): Float? {
        if (hex.isNullOrBlank()) return null
        val clean = hex.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        if (clean.length != 8) return null
        return runCatching { (clean.substring(0, 2).toInt(16) / 255f).coerceIn(0f, 1f) }.getOrNull()
    }
}
