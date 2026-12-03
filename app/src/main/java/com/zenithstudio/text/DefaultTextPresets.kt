package com.zenithstudio.text

import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.BorderShadowKind
import com.zenith.studio.data.models.BorderStrokeType
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.data.models.GradientStop
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShadowTypeMode
import com.zenith.studio.data.models.ShadowZOrderMode
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.effects.packs.SharedEffectRenderEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Pre-configured composite typography presets + full `fxStack` custom preset serializer,
 * AI Text Preset Prompt generator, and resilient JSON / `.ZTP` preset parser.
 */
object DefaultTextPresets {

    val AI_TEXT_PRESET_SYSTEM_PROMPT: String = """
You are a Senior Typography & Visual Effects Preset Designer for Zenith Studio.
Generate a JSON array of 1 to 5 rich, non-destructive Text Style Presets that can be pasted directly into Zenith Studio's "Text Style Presets Library -> Import / AI".

Respond ONLY with valid JSON (no extra commentary outside JSON). Each preset object in the JSON array supports the following schema:
[
  {
    "title": "Cyber Chrome Overdrive",
    "category": "THREE_D_METALLIC",
    "fontFamily": "CYBER_DISPLAY",
    "fontAssetId": "ttf_space_grotesk",
    "isBold": true,
    "isItalic": false,
    "letterSpacing": 0.06,
    "lineSpacing": 1.0,
    "glowRadius": 18.0,
    "glowColorHex": "#00E5FF",
    "previewBadgeColorHex": "#00E5FF",
    "previewStrokeColorHex": "#0F172A",
    "fill": {
      "mode": "GRADIENT",
      "solidColorHex": "#FFFFFF",
      "opacity": 1.0,
      "gradientPattern": "LINEAR",
      "gradientAngle": 90.0,
      "stops": [
        { "position": 0.0, "colorHex": "#E0F7FA", "opacity": 1.0 },
        { "position": 0.5, "colorHex": "#00E5FF", "opacity": 1.0 },
        { "position": 1.0, "colorHex": "#1E3A8A", "opacity": 1.0 }
      ]
    },
    "borderShadows": [
      {
        "name": "Outer Neon Rim & Deep Drop Shadow",
        "strokeEnabled": true,
        "borderType": "OUTER_STROKE",
        "strokeWidth": 4.0,
        "strokeColorHex": "#FFFFFF",
        "dropShadowEnabled": true,
        "shadowDistancePx": 12.0,
        "shadowRadius": 20.0,
        "shadowAngleDegrees": 135.0,
        "shadowOpacity": 0.85,
        "shadowColorHex": "#001E3C"
      }
    ],
    "threeD": {
      "enabled": true,
      "extrusionDepth": 16.0,
      "bevelWidth": 5.0,
      "bevelHeight": 5.0,
      "lightAngle": 125.0,
      "specularIntensity": 0.85,
      "useCustomExtrusionColor": true,
      "extrusionColorHex": "#0A192F"
    },
    "fxStack": [
      {
        "typeId": "outer_glow",
        "title": "Outer Glow",
        "intensity": 0.85,
        "blendMode": "NORMAL",
        "params": {
          "radius": 28.0,
          "opacity": 85.0,
          "color_r": 0.0,
          "color_g": 229.0,
          "color_b": 255.0
        }
      },
      {
        "typeId": "chromatic_aberration",
        "title": "Chromatic Aberration",
        "intensity": 0.45,
        "blendMode": "NORMAL",
        "params": {
          "shift_x": 4.0,
          "shift_y": 1.5
        }
      }
    ]
  }
]

Supported Enum & Effect Values:
- "category": "CUSTOM_SAVED", "THREE_D_METALLIC", "NEON_GLOW", "RETRO_VINTAGE", "COMIC_POP", "GRADIENT_MODERN", "MINIMAL_ELEGANT", "GLITCH_SCI_FI"
- "fontFamily": "CLEAN_SANS", "EDITORIAL_SERIF", "CYBER_DISPLAY", "BRUTALIST_HEAVY", "CODE_MONO", "HANDWRITING"
- "fill.mode": "SOLID" or "GRADIENT" ("gradientPattern": "LINEAR", "RADIAL", "SWEEP", "DIAMOND", "REFLECTED")
- "fxStack[].typeId": "drop_shadow", "inner_shadow", "outer_glow", "inner_glow", "bevel_emboss", "stroke_fx", "chrome_metallic", "gold_foil", "glass_morphism", "reeded_glass", "chromatic_aberration", "glitch_displace", "halftone_dots", "crt_scanlines", "bloom_glow", "neon_edge", "grids"
Now generate the requested Zenith Studio Text Style Preset JSON:
""".trimIndent()

    val BUNDLED_PRESETS: List<TextStylePresetModel> = listOf(
        // 1. 3D Gold Chrome
        TextStylePresetModel(
            id = "preset_3d_gold_chrome",
            title = "3D Gold Chrome",
            category = TextPresetCategory.THREE_D_METALLIC,
            fxStyleCount = 3,
            fontFamily = StudioFontFamily.BRUTALIST_HEAVY,
            fontAssetId = "ttf_oswald",
            isBold = true,
            letterSpacing = 0.06f,
            fill = FillStyle(
                mode = FillMode.GRADIENT,
                gradientPattern = GradientPattern.LINEAR,
                gradientAngle = 90f,
                stops = listOf(
                    GradientStop(0f, 0xFFFFF6B7),
                    GradientStop(0.45f, 0xFFFFD700),
                    GradientStop(0.75f, 0xFFB8860B),
                    GradientStop(1f, 0xFFFFE066)
                )
            ),
            glowRadius = 8f,
            glowColorArgb = 0xFFFFD700,
            borderShadows = listOf(
                BorderShadowItem(
                    id = "bs_gold_1",
                    name = "Gold Chrome Bevel & Shadow",
                    dropShadowEnabled = true,
                    shadowDistancePx = 14f,
                    shadowRadius = 18f,
                    shadowAngleDegrees = 130f,
                    shadowOpacity = 0.85f,
                    shadowColorArgb = 0xFF1A1100,
                    strokeEnabled = true,
                    borderType = BorderStrokeType.OUTER_STROKE,
                    strokeWidth = 3.5f,
                    strokeColorArgb = 0xFFFFF3B0,
                    bevelEnabled = true,
                    bevelDepth = 75f
                )
            ),
            threeD = ThreeDExtrusionState(
                enabled = true,
                extrusionDepth = 22f,
                bevelWidth = 6f,
                bevelHeight = 6f,
                lightAngle = 125f,
                specularIntensity = 0.85f,
                useCustomExtrusionColor = true,
                extrusionColorArgb = 0xFF7A5600
            ),
            previewBadgeColorArgb = 0xFFFFD700,
            previewStrokeColorArgb = 0xFF7A5600
        ),

        // 2. Electric Cyan Glow
        TextStylePresetModel(
            id = "preset_electric_cyan_glow",
            title = "Electric Cyan Glow",
            category = TextPresetCategory.NEON_GLOW,
            fxStyleCount = 3,
            fontFamily = StudioFontFamily.CYBER_DISPLAY,
            fontAssetId = "ttf_space_grotesk",
            isBold = true,
            letterSpacing = 0.08f,
            fill = FillStyle(
                mode = FillMode.SOLID,
                solidColorArgb = 0xFF00E5FF,
                opacity = 1f
            ),
            glowRadius = 28f,
            glowColorArgb = 0xFF00E5FF,
            borderShadows = listOf(
                BorderShadowItem(
                    id = "bs_cyan_1",
                    name = "Cyan Neon Halo",
                    dropShadowEnabled = true,
                    shadowDistancePx = 8f,
                    shadowRadius = 24f,
                    shadowAngleDegrees = 90f,
                    shadowOpacity = 0.90f,
                    shadowColorArgb = 0xFF00B8D4,
                    strokeEnabled = true,
                    strokeWidth = 2.5f,
                    strokeColorArgb = 0xFFE0FFFF,
                    outerGlowEnabled = true
                )
            ),
            fxStack = listOf(
                SharedEffectRenderEngine.createDefaultEffectInstance(
                    typeId = "outer_glow",
                    title = "Outer Glow",
                    category = FxCategory.LAYER_STYLES,
                    defaultIntensity = 0.85f
                ).withColorAndOpacity("color_r", "color_g", "color_b", "opacity", 0xFF00E5FFL, 85f)
                    .withParam("radius", 24f)
            ),
            previewBadgeColorArgb = 0xFF00E5FF,
            previewStrokeColorArgb = 0xFF006064
        ),

        // 3. Synthwave 80s Pink
        TextStylePresetModel(
            id = "preset_synthwave_80s_pink",
            title = "Synthwave 80s Pink",
            category = TextPresetCategory.RETRO_VINTAGE,
            fxStyleCount = 3,
            fontFamily = StudioFontFamily.CYBER_DISPLAY,
            fontAssetId = "ttf_oswald",
            isBold = true,
            isItalic = true,
            letterSpacing = 0.05f,
            fill = FillStyle(
                mode = FillMode.GRADIENT,
                gradientPattern = GradientPattern.LINEAR,
                gradientAngle = 90f,
                stops = listOf(
                    GradientStop(0f, 0xFFFF2A85),
                    GradientStop(0.55f, 0xFFFF007F),
                    GradientStop(1f, 0xFF7928CA)
                )
            ),
            glowRadius = 16f,
            glowColorArgb = 0xFFFF2A85,
            borderShadows = listOf(
                BorderShadowItem(
                    id = "bs_synth_1",
                    name = "Retro Purple Border & Hard Shadow",
                    dropShadowEnabled = true,
                    shadowDistancePx = 12f,
                    shadowRadius = 4f,
                    shadowAngleDegrees = 135f,
                    shadowEdgeHardness = 0.9f,
                    shadowOpacity = 0.95f,
                    shadowColorArgb = 0xFF240046,
                    strokeEnabled = true,
                    borderType = BorderStrokeType.OUTER_BORDER,
                    strokeWidth = 4.5f,
                    strokeColorArgb = 0xFF9D4EDD
                )
            ),
            previewBadgeColorArgb = 0xFFFF2A85,
            previewStrokeColorArgb = 0xFF7928CA
        ),

        // 4. Comic Pop Yellow
        TextStylePresetModel(
            id = "preset_comic_pop_yellow",
            title = "Comic Pop Yellow",
            category = TextPresetCategory.COMIC_POP,
            fxStyleCount = 2,
            fontFamily = StudioFontFamily.BRUTALIST_HEAVY,
            fontAssetId = "ttf_oswald",
            isBold = true,
            letterSpacing = 0.03f,
            fill = FillStyle(
                mode = FillMode.SOLID,
                solidColorArgb = 0xFFFFD600,
                opacity = 1f
            ),
            glowRadius = 0f,
            borderShadows = listOf(
                BorderShadowItem(
                    id = "bs_comic_1",
                    name = "Comic Thick Ink & Offset Shadow",
                    dropShadowEnabled = true,
                    shadowDistancePx = 14f,
                    shadowRadius = 2f,
                    shadowAngleDegrees = 135f,
                    shadowEdgeHardness = 0.98f,
                    shadowOpacity = 1f,
                    shadowColorArgb = 0xFF000000,
                    strokeEnabled = true,
                    borderType = BorderStrokeType.OUTER_STROKE,
                    strokeWidth = 7f,
                    strokeColorArgb = 0xFF000000
                )
            ),
            previewBadgeColorArgb = 0xFFFFD600,
            previewStrokeColorArgb = 0xFF000000
        ),

        // 5. Sunset Amber Gradient
        TextStylePresetModel(
            id = "preset_sunset_amber_gradient",
            title = "Sunset Amber Gradient",
            category = TextPresetCategory.GRADIENT_MODERN,
            fxStyleCount = 2,
            fontFamily = StudioFontFamily.CLEAN_SANS,
            fontAssetId = "ttf_montserrat",
            isBold = true,
            letterSpacing = 0.04f,
            fill = FillStyle(
                mode = FillMode.GRADIENT,
                gradientPattern = GradientPattern.LINEAR,
                gradientAngle = 45f,
                stops = listOf(
                    GradientStop(0f, 0xFFFFB703),
                    GradientStop(0.5f, 0xFFFB8500),
                    GradientStop(1f, 0xFFFF006E)
                )
            ),
            glowRadius = 14f,
            glowColorArgb = 0xFFFB8500,
            borderShadows = listOf(
                BorderShadowItem(
                    id = "bs_sunset_1",
                    name = "Warm Glowing Border",
                    dropShadowEnabled = true,
                    shadowDistancePx = 10f,
                    shadowRadius = 18f,
                    shadowAngleDegrees = 120f,
                    shadowOpacity = 0.75f,
                    shadowColorArgb = 0xFF5A189A,
                    strokeEnabled = true,
                    strokeWidth = 3f,
                    strokeColorArgb = 0xFFFFD166
                )
            ),
            previewBadgeColorArgb = 0xFFFB8500,
            previewStrokeColorArgb = 0xFFFFD166
        ),

        // 6. Frosted Glassmorphic
        TextStylePresetModel(
            id = "preset_frosted_glassmorphic",
            title = "Frosted Glassmorphic",
            category = TextPresetCategory.MINIMAL_ELEGANT,
            fxStyleCount = 3,
            fontFamily = StudioFontFamily.CLEAN_SANS,
            fontAssetId = "ttf_montserrat",
            isBold = true,
            letterSpacing = 0.07f,
            fill = FillStyle(
                mode = FillMode.SOLID,
                solidColorArgb = 0xFFFFFFFF,
                opacity = 0.78f
            ),
            glowRadius = 8f,
            glowColorArgb = 0xFFE2E8F0,
            borderShadows = listOf(
                BorderShadowItem(
                    id = "bs_glass_1",
                    name = "Crisp Glass Rim & Soft Inner Shadow",
                    dropShadowEnabled = true,
                    shadowDistancePx = 8f,
                    shadowRadius = 20f,
                    shadowOpacity = 0.45f,
                    shadowColorArgb = 0xFF0F172A,
                    innerShadowEnabled = true,
                    innerDistancePx = 4f,
                    innerRadius = 10f,
                    innerOpacity = 0.55f,
                    innerColorArgb = 0xFF94A3B8,
                    strokeEnabled = true,
                    strokeWidth = 2f,
                    strokeColorArgb = 0xFFFFFFFF
                )
            ),
            fxStack = listOf(
                SharedEffectRenderEngine.createDefaultEffectInstance(
                    typeId = "glass_morphism",
                    title = "Glass Morphism",
                    category = FxCategory.LAYER_STYLES,
                    defaultIntensity = 0.80f
                )
            ),
            previewBadgeColorArgb = 0xFFE2E8F0,
            previewStrokeColorArgb = 0xFF94A3B8
        ),

        // 7. Cyber Glitch Sci-Fi
        TextStylePresetModel(
            id = "preset_cyber_glitch_scifi",
            title = "Cyber Glitch Overdrive",
            category = TextPresetCategory.GLITCH_SCI_FI,
            fxStyleCount = 4,
            fontFamily = StudioFontFamily.CODE_MONO,
            fontAssetId = "ttf_jetbrains_mono",
            isBold = true,
            letterSpacing = 0.10f,
            fill = FillStyle(
                mode = FillMode.SOLID,
                solidColorArgb = 0xFF00F5D4,
                opacity = 1f
            ),
            glowRadius = 18f,
            glowColorArgb = 0xFFFF007F,
            borderShadows = listOf(
                BorderShadowItem(
                    id = "bs_glitch_1",
                    name = "Chromatic Split Shadow",
                    dropShadowEnabled = true,
                    shadowDistancePx = 10f,
                    shadowRadius = 4f,
                    shadowAngleDegrees = 0f,
                    shadowColorArgb = 0xFFFF0055,
                    strokeEnabled = true,
                    strokeWidth = 3f,
                    strokeColorArgb = 0xFF00BBF9
                )
            ),
            fxStack = listOf(
                SharedEffectRenderEngine.createDefaultEffectInstance(
                    typeId = "chromatic_aberration",
                    title = "Chromatic Aberration",
                    category = FxCategory.DISTORT_GLASS,
                    defaultIntensity = 0.55f
                )
            ),
            previewBadgeColorArgb = 0xFF00F5D4,
            previewStrokeColorArgb = 0xFFFF0055
        )
    )

    fun createCustomPresetFromLayer(layer: LayerModel, customTitle: String): TextStylePresetModel {
        val cleanTitle = customTitle.trim().ifBlank { "${layer.name} Style" }
        val fxCount = (layer.fxStack.count { it.enabled } +
            layer.borderShadows.count { it.enabled } +
            (if (layer.glowRadius > 0f) 1 else 0) +
            (if (layer.threeD.enabled) 1 else 0))
            .coerceAtLeast(1)

        val clonedFxStack = layer.fxStack.map { fx ->
            fx.copy(
                id = "fx_${UUID.randomUUID().toString().take(6)}",
                params = fx.params.toMap()
            )
        }
        val clonedBorders = layer.borderShadows.map { bs ->
            bs.copy(id = "bs_${UUID.randomUUID().toString().take(6)}")
        }
        val clonedFill = layer.fill.copy(
            stops = layer.fill.stops.map { it.copy() }
        )

        val badgeColor = if (layer.fill.mode == FillMode.GRADIENT && layer.fill.stops.isNotEmpty()) {
            layer.fill.stops.first().colorArgb
        } else {
            layer.fill.solidColorArgb
        }
        val strokeColor = layer.borderShadows.firstOrNull { it.strokeEnabled }?.strokeColorArgb
            ?: layer.borderShadows.firstOrNull()?.shadowColorArgb
            ?: 0xFF10B981L

        return TextStylePresetModel(
            id = "custom_preset_${UUID.randomUUID().toString().take(8)}",
            title = cleanTitle,
            category = TextPresetCategory.CUSTOM_SAVED,
            fxStyleCount = fxCount,
            fontFamily = layer.fontFamily,
            fontAssetId = layer.fontAssetId,
            customFontPath = layer.customFontPath,
            isBold = layer.isBold,
            isItalic = layer.isItalic,
            isUnderlined = layer.isUnderlined,
            letterSpacing = layer.letterSpacing,
            lineSpacing = layer.lineSpacing,
            fill = clonedFill,
            glowRadius = layer.glowRadius,
            glowColorArgb = layer.glowColorArgb,
            borderShadows = clonedBorders,
            threeD = layer.threeD.copy(),
            fxStack = clonedFxStack,
            shapeTexture = layer.shapeTexture.copy(),
            previewBadgeColorArgb = badgeColor,
            previewStrokeColorArgb = strokeColor,
            isCustom = true
        )
    }

    fun serializePresetsToJson(presets: List<TextStylePresetModel>): String {
        val arr = JSONArray()
        presets.forEach { p ->
            arr.put(serializePresetObject(p))
        }
        return arr.toString(2)
    }

    fun serializePresetObject(p: TextStylePresetModel): JSONObject {
        return JSONObject().apply {
            put("id", p.id)
            put("title", p.title)
            put("category", p.category.name)
            put("fxStyleCount", p.fxStyleCount)
            put("fontFamily", p.fontFamily.name)
            put("fontAssetId", p.fontAssetId)
            put("customFontPath", p.customFontPath ?: JSONObject.NULL)
            put("isBold", p.isBold)
            put("isItalic", p.isItalic)
            put("isUnderlined", p.isUnderlined)
            put("letterSpacing", p.letterSpacing.toDouble())
            put("lineSpacing", p.lineSpacing.toDouble())
            put("glowRadius", p.glowRadius.toDouble())
            put("glowColorArgb", p.glowColorArgb)
            put("previewBadgeColorArgb", p.previewBadgeColorArgb)
            put("previewStrokeColorArgb", p.previewStrokeColorArgb)
            put("isCustom", p.isCustom)

            put("fill", JSONObject().apply {
                put("mode", p.fill.mode.name)
                put("solidColorArgb", p.fill.solidColorArgb)
                put("opacity", p.fill.opacity.toDouble())
                put("gradientPattern", p.fill.gradientPattern.name)
                put("gradientAngle", p.fill.gradientAngle.toDouble())
                put("gradientScale", p.fill.gradientScale.toDouble())
                val stopsArr = JSONArray()
                p.fill.stops.forEach { st ->
                    stopsArr.put(JSONObject().apply {
                        put("position", st.position.toDouble())
                        put("colorArgb", st.colorArgb)
                        put("opacity", st.opacity.toDouble())
                    })
                }
                put("stops", stopsArr)
            })

            val bsArr = JSONArray()
            p.borderShadows.forEach { bs ->
                bsArr.put(JSONObject().apply {
                    put("id", bs.id)
                    put("name", bs.name)
                    put("enabled", bs.enabled)
                    put("itemKind", bs.itemKind.name)
                    put("shadowType", bs.shadowType.name)
                    put("shadowZOrder", bs.shadowZOrder.name)
                    put("dropShadowEnabled", bs.dropShadowEnabled)
                    put("shadowDistancePx", bs.shadowDistancePx.toDouble())
                    put("shadowRadius", bs.shadowRadius.toDouble())
                    put("shadowAngleDegrees", bs.shadowAngleDegrees.toDouble())
                    put("shadowSpread", bs.shadowSpread.toDouble())
                    put("shadowEdgeHardness", bs.shadowEdgeHardness.toDouble())
                    put("shadowOpacity", bs.shadowOpacity.toDouble())
                    put("shadowColorArgb", bs.shadowColorArgb)
                    put("innerShadowEnabled", bs.innerShadowEnabled)
                    put("innerDistancePx", bs.innerDistancePx.toDouble())
                    put("innerRadius", bs.innerRadius.toDouble())
                    put("innerOpacity", bs.innerOpacity.toDouble())
                    put("innerColorArgb", bs.innerColorArgb)
                    put("strokeEnabled", bs.strokeEnabled)
                    put("borderType", bs.borderType.name)
                    put("strokeWidth", bs.strokeWidth.toDouble())
                    put("strokeOpacity", bs.strokeOpacity.toDouble())
                    put("strokeColorArgb", bs.strokeColorArgb)
                    put("bevelEnabled", bs.bevelEnabled)
                    put("bevelDepth", bs.bevelDepth.toDouble())
                    put("outerGlowEnabled", bs.outerGlowEnabled)
                })
            }
            put("borderShadows", bsArr)

            put("threeD", JSONObject().apply {
                put("enabled", p.threeD.enabled)
                put("extrusionDepth", p.threeD.extrusionDepth.toDouble())
                put("bevelWidth", p.threeD.bevelWidth.toDouble())
                put("bevelHeight", p.threeD.bevelHeight.toDouble())
                put("lightAngle", p.threeD.lightAngle.toDouble())
                put("specularIntensity", p.threeD.specularIntensity.toDouble())
                put("useCustomExtrusionColor", p.threeD.useCustomExtrusionColor)
                put("extrusionColorArgb", p.threeD.extrusionColorArgb)
            })

            val fxArr = JSONArray()
            p.fxStack.forEach { fx ->
                fxArr.put(JSONObject().apply {
                    put("id", fx.id)
                    put("typeId", fx.typeId)
                    put("title", fx.title)
                    put("category", fx.category.name)
                    put("enabled", fx.enabled)
                    put("intensity", fx.intensity.toDouble())
                    put("secondaryParam", fx.secondaryParam.toDouble())
                    put("tertiaryParam", fx.tertiaryParam.toDouble())
                    put("blendMode", fx.blendMode.name)
                    val paramsObj = JSONObject()
                    fx.params.forEach { (k, v) -> paramsObj.put(k, v.toDouble()) }
                    put("params", paramsObj)
                })
            }
            put("fxStack", fxArr)
        }
    }

    private fun parseHexOrArgb(obj: JSONObject, argbKey: String, hexKey: String, fallback: Long): Long {
        if (obj.has(argbKey) && !obj.isNull(argbKey)) {
            val raw = obj.opt(argbKey)
            if (raw is Number) return raw.toLong()
            if (raw is String && raw.startsWith("#")) return parseColorHex(raw, fallback)
        }
        if (obj.has(hexKey) && !obj.isNull(hexKey)) {
            return parseColorHex(obj.optString(hexKey, ""), fallback)
        }
        if (obj.has("color") && !obj.isNull("color")) {
            return parseColorHex(obj.optString("color", ""), fallback)
        }
        return fallback
    }

    private fun parseColorHex(hex: String, fallback: Long): Long {
        val clean = hex.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        if (clean.isEmpty()) return fallback
        return runCatching {
            when (clean.length) {
                6 -> 0xFF000000L or clean.toLong(16)
                8 -> clean.toLong(16)
                3 -> {
                    val r = clean[0].toString().repeat(2).toLong(16)
                    val g = clean[1].toString().repeat(2).toLong(16)
                    val b = clean[2].toString().repeat(2).toLong(16)
                    0xFF000000L or (r shl 16) or (g shl 8) or b
                }
                else -> fallback
            }
        }.getOrDefault(fallback)
    }

    fun parsePresetsFromJson(rawInput: String): List<TextStylePresetModel> {
        val cleaned = rawInput.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        if (cleaned.isEmpty()) return emptyList()

        val jsonObjects = mutableListOf<JSONObject>()
        runCatching {
            when {
                cleaned.startsWith("[") -> {
                    val arr = JSONArray(cleaned)
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { jsonObjects.add(it) }
                    }
                }
                cleaned.startsWith("{") -> {
                    val root = JSONObject(cleaned)
                    val presetsArr = root.optJSONArray("presets") ?: root.optJSONArray("items")
                    if (presetsArr != null) {
                        for (i in 0 until presetsArr.length()) {
                            presetsArr.optJSONObject(i)?.let { jsonObjects.add(it) }
                        }
                    } else {
                        jsonObjects.add(root)
                    }
                }
            }
        }

        return jsonObjects.mapNotNull { obj ->
            runCatching { parseSinglePresetObject(obj) }.getOrNull()
        }
    }

    private fun parseSinglePresetObject(obj: JSONObject): TextStylePresetModel {
        val id = obj.optString("id", "").ifBlank { "custom_preset_${UUID.randomUUID().toString().take(8)}" }
        val title = obj.optString("title", obj.optString("name", "Imported Style Preset")).ifBlank { "Imported Style Preset" }
        val catStr = obj.optString("category", "CUSTOM_SAVED")
        val category = runCatching { TextPresetCategory.valueOf(catStr.uppercase()) }.getOrDefault(TextPresetCategory.CUSTOM_SAVED)
        val fontFamily = runCatching {
            StudioFontFamily.valueOf(obj.optString("fontFamily", "CYBER_DISPLAY").uppercase())
        }.getOrDefault(StudioFontFamily.CYBER_DISPLAY)
        val fontAssetId = obj.optString("fontAssetId", "ttf_space_grotesk").ifBlank { "ttf_space_grotesk" }
        val customFontPath = if (obj.isNull("customFontPath")) null else obj.optString("customFontPath", "").takeIf { it.isNotBlank() }

        val fillObj = obj.optJSONObject("fill")
        val fill = if (fillObj != null) {
            val mode = runCatching { FillMode.valueOf(fillObj.optString("mode", "SOLID").uppercase()) }.getOrDefault(FillMode.SOLID)
            val solidColor = parseHexOrArgb(fillObj, "solidColorArgb", "solidColorHex", 0xFFFFFFFFL)
            val opacity = fillObj.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f)
            val pattern = runCatching {
                GradientPattern.valueOf(fillObj.optString("gradientPattern", "LINEAR").uppercase())
            }.getOrDefault(GradientPattern.LINEAR)
            val angle = fillObj.optDouble("gradientAngle", 90.0).toFloat()
            val scale = fillObj.optDouble("gradientScale", 1.0).toFloat()
            val stopsArr = fillObj.optJSONArray("stops")
            val stops = mutableListOf<GradientStop>()
            if (stopsArr != null) {
                for (i in 0 until stopsArr.length()) {
                    val st = stopsArr.optJSONObject(i) ?: continue
                    stops.add(
                        GradientStop(
                            position = st.optDouble("position", i.toDouble() / (stopsArr.length() - 1).coerceAtLeast(1)).toFloat().coerceIn(0f, 1f),
                            colorArgb = parseHexOrArgb(st, "colorArgb", "colorHex", 0xFF00E5FFL),
                            opacity = st.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f)
                        )
                    )
                }
            }
            FillStyle(
                mode = if (stops.size >= 2 && !fillObj.has("mode")) FillMode.GRADIENT else mode,
                solidColorArgb = solidColor,
                opacity = opacity,
                gradientPattern = pattern,
                gradientAngle = angle,
                gradientScale = scale,
                stops = if (stops.size >= 2) stops else FillStyle().stops
            )
        } else {
            FillStyle(solidColorArgb = parseHexOrArgb(obj, "solidColorArgb", "colorHex", 0xFFFFFFFFL))
        }

        val borderShadows = mutableListOf<BorderShadowItem>()
        val bsArr = obj.optJSONArray("borderShadows")
        if (bsArr != null) {
            for (i in 0 until bsArr.length()) {
                val bs = bsArr.optJSONObject(i) ?: continue
                val strokeEnabled = bs.optBoolean("strokeEnabled", bs.has("strokeWidth") || bs.has("strokeColorHex"))
                val dropShadowEnabled = bs.optBoolean("dropShadowEnabled", bs.has("shadowRadius") || bs.has("shadowColorHex"))
                val innerShadowEnabled = bs.optBoolean("innerShadowEnabled", false)
                val kind = runCatching {
                    BorderShadowKind.valueOf(bs.optString("itemKind", if (strokeEnabled && !dropShadowEnabled) "BORDER" else "SHADOW"))
                }.getOrDefault(BorderShadowKind.SHADOW)
                borderShadows.add(
                    BorderShadowItem(
                        id = bs.optString("id", "bs_${UUID.randomUUID().toString().take(6)}"),
                        name = bs.optString("name", "Layer Style #${i + 1}"),
                        enabled = bs.optBoolean("enabled", true),
                        itemKind = kind,
                        shadowType = runCatching { ShadowTypeMode.valueOf(bs.optString("shadowType", "DROP_SHADOW")) }.getOrDefault(ShadowTypeMode.DROP_SHADOW),
                        shadowZOrder = runCatching { ShadowZOrderMode.valueOf(bs.optString("shadowZOrder", "BEHIND_BORDER")) }.getOrDefault(ShadowZOrderMode.BEHIND_BORDER),
                        dropShadowEnabled = dropShadowEnabled,
                        shadowDistancePx = bs.optDouble("shadowDistancePx", 10.0).toFloat(),
                        shadowRadius = bs.optDouble("shadowRadius", 14.0).toFloat(),
                        shadowAngleDegrees = bs.optDouble("shadowAngleDegrees", 130.0).toFloat(),
                        shadowSpread = bs.optDouble("shadowSpread", 0.0).toFloat(),
                        shadowEdgeHardness = bs.optDouble("shadowEdgeHardness", 0.0).toFloat(),
                        shadowOpacity = bs.optDouble("shadowOpacity", 0.80).toFloat().coerceIn(0f, 1f),
                        shadowColorArgb = parseHexOrArgb(bs, "shadowColorArgb", "shadowColorHex", 0xFF000000L),
                        innerShadowEnabled = innerShadowEnabled,
                        innerDistancePx = bs.optDouble("innerDistancePx", 4.0).toFloat(),
                        innerRadius = bs.optDouble("innerRadius", 8.0).toFloat(),
                        innerOpacity = bs.optDouble("innerOpacity", 0.65).toFloat().coerceIn(0f, 1f),
                        innerColorArgb = parseHexOrArgb(bs, "innerColorArgb", "innerColorHex", 0xFF000000L),
                        strokeEnabled = strokeEnabled,
                        borderType = runCatching { BorderStrokeType.valueOf(bs.optString("borderType", "OUTER_STROKE")) }.getOrDefault(BorderStrokeType.OUTER_STROKE),
                        strokeWidth = bs.optDouble("strokeWidth", 3.0).toFloat(),
                        strokeOpacity = bs.optDouble("strokeOpacity", 1.0).toFloat().coerceIn(0f, 1f),
                        strokeColorArgb = parseHexOrArgb(bs, "strokeColorArgb", "strokeColorHex", 0xFFFFFFFFL),
                        bevelEnabled = bs.optBoolean("bevelEnabled", false),
                        bevelDepth = bs.optDouble("bevelDepth", 50.0).toFloat(),
                        outerGlowEnabled = bs.optBoolean("outerGlowEnabled", false)
                    )
                )
            }
        }

        val threeDObj = obj.optJSONObject("threeD")
        val threeD = if (threeDObj != null) {
            ThreeDExtrusionState(
                enabled = threeDObj.optBoolean("enabled", false),
                extrusionDepth = threeDObj.optDouble("extrusionDepth", 16.0).toFloat(),
                bevelWidth = threeDObj.optDouble("bevelWidth", 4.0).toFloat(),
                bevelHeight = threeDObj.optDouble("bevelHeight", 4.0).toFloat(),
                lightAngle = threeDObj.optDouble("lightAngle", 125.0).toFloat(),
                specularIntensity = threeDObj.optDouble("specularIntensity", 0.75).toFloat(),
                useCustomExtrusionColor = threeDObj.optBoolean("useCustomExtrusionColor", false),
                extrusionColorArgb = parseHexOrArgb(threeDObj, "extrusionColorArgb", "extrusionColorHex", 0xFF1E293BL)
            )
        } else {
            ThreeDExtrusionState()
        }

        val fxStack = mutableListOf<FxEffectInstance>()
        val fxArr = obj.optJSONArray("fxStack")
        if (fxArr != null) {
            for (i in 0 until fxArr.length()) {
                val fxObj = fxArr.optJSONObject(i) ?: continue
                val typeId = fxObj.optString("typeId", "outer_glow").lowercase()
                val defaultInst = SharedEffectRenderEngine.createDefaultEffectInstance(
                    typeId = typeId,
                    title = fxObj.optString("title", typeId.replace("_", " ").replaceFirstChar { it.uppercase() }),
                    category = runCatching {
                        FxCategory.valueOf(fxObj.optString("category", "LAYER_STYLES").uppercase())
                    }.getOrDefault(FxCategory.LAYER_STYLES),
                    defaultIntensity = fxObj.optDouble("intensity", 0.75).toFloat()
                )
                val mergedParams = defaultInst.params.toMutableMap()
                val paramsJson = fxObj.optJSONObject("params")
                if (paramsJson != null) {
                    val keys = paramsJson.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        mergedParams[k] = paramsJson.optDouble(k, mergedParams[k]?.toDouble() ?: 0.0).toFloat()
                    }
                }
                val blendMode = runCatching {
                    LayerBlendMode.valueOf(fxObj.optString("blendMode", "NORMAL").uppercase())
                }.getOrDefault(LayerBlendMode.NORMAL)
                fxStack.add(
                    defaultInst.copy(
                        id = fxObj.optString("id", "fx_${UUID.randomUUID().toString().take(6)}"),
                        enabled = fxObj.optBoolean("enabled", true),
                        intensity = fxObj.optDouble("intensity", defaultInst.intensity.toDouble()).toFloat().coerceIn(0f, 1f),
                        secondaryParam = fxObj.optDouble("secondaryParam", defaultInst.secondaryParam.toDouble()).toFloat(),
                        tertiaryParam = fxObj.optDouble("tertiaryParam", defaultInst.tertiaryParam.toDouble()).toFloat(),
                        blendMode = blendMode,
                        params = mergedParams
                    )
                )
            }
        }

        val glowRadius = obj.optDouble("glowRadius", 0.0).toFloat()
        val glowColorArgb = parseHexOrArgb(obj, "glowColorArgb", "glowColorHex", 0xFF00E5FFL)
        val defaultBadge = if (fill.mode == FillMode.GRADIENT && fill.stops.isNotEmpty()) fill.stops.first().colorArgb else fill.solidColorArgb
        val previewBadge = parseHexOrArgb(obj, "previewBadgeColorArgb", "previewBadgeColorHex", defaultBadge)
        val previewStroke = parseHexOrArgb(obj, "previewStrokeColorArgb", "previewStrokeColorHex", 0xFF10B981L)
        val fxCount = (fxStack.size + borderShadows.size + (if (glowRadius > 0f) 1 else 0) + (if (threeD.enabled) 1 else 0)).coerceAtLeast(1)

        return TextStylePresetModel(
            id = id,
            title = title,
            category = category,
            fxStyleCount = obj.optInt("fxStyleCount", fxCount).coerceAtLeast(1),
            fontFamily = fontFamily,
            fontAssetId = fontAssetId,
            customFontPath = customFontPath,
            isBold = obj.optBoolean("isBold", true),
            isItalic = obj.optBoolean("isItalic", false),
            isUnderlined = obj.optBoolean("isUnderlined", false),
            letterSpacing = obj.optDouble("letterSpacing", 0.04).toFloat(),
            lineSpacing = obj.optDouble("lineSpacing", 1.0).toFloat(),
            fill = fill,
            glowRadius = glowRadius,
            glowColorArgb = glowColorArgb,
            borderShadows = borderShadows,
            threeD = threeD,
            fxStack = fxStack,
            previewBadgeColorArgb = previewBadge,
            previewStrokeColorArgb = previewStroke,
            isCustom = obj.optBoolean("isCustom", true)
        )
    }
}
