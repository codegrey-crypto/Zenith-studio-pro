package com.zenith.studio.text3d

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Persisted AI-ready JSON Material & Texture preset saved locally offline.
 */
@Immutable
data class Text3DSavedMaterialPreset(
    val id: String,
    val name: String,
    val accentColorArgb: Long,
    val isDual: Boolean,
    val rawJson: String
)

/**
 * Validated payload produced by [Text3DMaterialJsonCodec.parseAndValidate].
 */
data class ParsedText3DMaterialJson(
    val name: String,
    val isDualMode: Boolean,
    val faceMaterial: Text3DZoneMaterial,
    val bevelMaterial: Text3DZoneMaterial,
    val innerBevel: Text3DInnerBevelConfig?,
    val canonicalJson: String
)

sealed interface MaterialJsonValidationResult {
    data class Success(val parsed: ParsedText3DMaterialJson) : MaterialJsonValidationResult
    data class Failure(val message: String) : MaterialJsonValidationResult
}

/**
 * AI-Ready JSON Material & Texture Preset Codec + Validator.
 *
 * Supports the full `Text3DMaterialJSON` schema:
 * ```json
 * {
 *   "name": "Holographic Jelly Gold",
 *   "mode": "dual",
 *   "face": {
 *     "pbr": { "color": "#38BDF8", "transmission": 0.9, "ior": 1.52, "iridescence": 0.8 },
 *     "proceduralTexture": { "type": "liquid_noise", "scale": 1.6, "bumpStrength": 0.45 }
 *   },
 *   "bevel": {
 *     "pbr": { "color": "#FFC947", "metalness": 1.0, "roughness": 0.12 }
 *   },
 *   "innerBevel": { "enabled": true, "depth": 0.04, "rimColor": "#A3E635", "rimEmissive": 0.6 }
 * }
 * ```
 * Also supports `mode: "single"` with top-level `pbr` & `proceduralTexture` blocks.
 */
object Text3DMaterialJsonCodec {

    private val ALLOWED_PROC_TYPES = setOf(
        "none", "brushed", "brushed_metal", "hammered", "carbon", "carbon_fiber",
        "marble", "wood", "liquid_noise", "stripes", "dots", "grid", "micro_noise"
    )

    fun parseAndValidate(rawText: String): MaterialJsonValidationResult {
        val trimmed = rawText.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) {
            return MaterialJsonValidationResult.Failure("Paste or upload a Material JSON object first.")
        }

        val root = runCatching { JSONObject(trimmed) }.getOrElse { err ->
            return MaterialJsonValidationResult.Failure(
                "Invalid JSON syntax: ${err.message?.take(90) ?: "malformed object"}"
            )
        }

        val name = root.optString("name", "").trim().ifBlank { "Custom Material" }
        val modeRaw = root.optString("mode", "single").trim().lowercase(Locale.US)
        if (modeRaw != "single" && modeRaw != "dual") {
            return MaterialJsonValidationResult.Failure(
                "Unsupported \"mode\": \"$modeRaw\". Expected \"single\" or \"dual\"."
            )
        }
        val isDual = modeRaw == "dual"

        if (!isDual && !root.has("pbr") && !root.has("proceduralTexture") && !root.has("face")) {
            return MaterialJsonValidationResult.Failure(
                "JSON must contain at least a \"pbr\" or \"proceduralTexture\" section."
            )
        }
        if (isDual && !root.has("face") && !root.has("bevel")) {
            return MaterialJsonValidationResult.Failure(
                "Dual mode JSON must define \"face\" and/or \"bevel\" material blocks."
            )
        }

        val sharedBase = parseZoneBlock(
            container = root,
            fallback = Text3DZoneMaterial()
        ).getOrElse { err ->
            return MaterialJsonValidationResult.Failure(err.message ?: "Invalid PBR block.")
        }

        val faceMat: Text3DZoneMaterial
        val bevelMat: Text3DZoneMaterial

        if (isDual) {
            val faceObj = root.optJSONObject("face")
            val bevelObj = root.optJSONObject("bevel")
            if (root.has("face") && faceObj == null) {
                return MaterialJsonValidationResult.Failure("\"face\" must be a JSON object.")
            }
            if (root.has("bevel") && bevelObj == null) {
                return MaterialJsonValidationResult.Failure("\"bevel\" must be a JSON object.")
            }
            faceMat = if (faceObj != null) {
                parseZoneBlock(faceObj, sharedBase).getOrElse { err ->
                    return MaterialJsonValidationResult.Failure("face: ${err.message}")
                }
            } else sharedBase

            bevelMat = if (bevelObj != null) {
                parseZoneBlock(bevelObj, sharedBase).getOrElse { err ->
                    return MaterialJsonValidationResult.Failure("bevel: ${err.message}")
                }
            } else sharedBase
        } else {
            val singleOverride = root.optJSONObject("face")
            faceMat = if (singleOverride != null) {
                parseZoneBlock(singleOverride, sharedBase).getOrElse { err ->
                    return MaterialJsonValidationResult.Failure(err.message ?: "Invalid material block.")
                }
            } else sharedBase
            bevelMat = faceMat
        }

        val innerBevel: Text3DInnerBevelConfig? = if (root.has("innerBevel")) {
            val ibObj = root.optJSONObject("innerBevel")
                ?: return MaterialJsonValidationResult.Failure("\"innerBevel\" must be a JSON object.")
            Text3DInnerBevelConfig(
                enabled = ibObj.optBoolean("enabled", true),
                depth = ibObj.optDouble("depth", 0.035).toFloat().coerceIn(0.005f, 0.14f),
                rimColorArgb = parseColorOrDefault(ibObj.opt("rimColor"), 0xFFFFFFFFL),
                rimEmissive = ibObj.optDouble("rimEmissive", 0.40).toFloat().coerceIn(0f, 2.5f)
            )
        } else null

        val canonical = buildMaterialJsonObject(
            name = name,
            isDual = isDual,
            face = faceMat,
            bevel = bevelMat,
            innerBevel = innerBevel
        ).toString(2)

        return MaterialJsonValidationResult.Success(
            ParsedText3DMaterialJson(
                name = name,
                isDualMode = isDual,
                faceMaterial = faceMat,
                bevelMaterial = bevelMat,
                innerBevel = innerBevel,
                canonicalJson = canonical
            )
        )
    }

    fun applyParsedPreset(state: Text3DStudioState, parsed: ParsedText3DMaterialJson): Text3DStudioState {
        // When user is targeting a single zone (Front Face or Sides & Bevel) and applies a single-mode JSON preset,
        // apply it strictly to the targeted zone instead of collapsing dual-zone mode.
        if (!parsed.isDualMode && state.activeMaterialTarget != Text3DMaterialTarget.ALL) {
            return state.updateTargetedMaterial { existing ->
                parsed.faceMaterial.copy(
                    customAlbedoUri = existing.customAlbedoUri,
                    customBumpUri = existing.customBumpUri,
                    uvTransform = existing.uvTransform
                )
            }.copy(
                innerBevel = parsed.innerBevel ?: state.innerBevel,
                customPresetName = parsed.name
            )
        }

        // Preserve any already-attached custom phone image URIs / UV transforms if not replaced
        val nextFace = parsed.faceMaterial.copy(
            customAlbedoUri = state.faceMaterial.customAlbedoUri,
            customBumpUri = state.faceMaterial.customBumpUri,
            uvTransform = state.faceMaterial.uvTransform
        )
        val nextBevel = parsed.bevelMaterial.copy(
            customAlbedoUri = if (parsed.isDualMode) state.bevelMaterial.customAlbedoUri else state.faceMaterial.customAlbedoUri,
            customBumpUri = if (parsed.isDualMode) state.bevelMaterial.customBumpUri else state.faceMaterial.customBumpUri,
            uvTransform = if (parsed.isDualMode) state.bevelMaterial.uvTransform else state.faceMaterial.uvTransform
        )
        return state.copy(
            isDualZoneMaterial = parsed.isDualMode,
            faceMaterial = nextFace,
            bevelMaterial = nextBevel,
            innerBevel = parsed.innerBevel ?: state.innerBevel,
            customPresetName = parsed.name
        )
    }

    fun exportStateToMaterialJson(state: Text3DStudioState, presetName: String? = null): String {
        val label = presetName?.trim()?.takeIf { it.isNotEmpty() }
            ?: state.customPresetName?.takeIf { it.isNotBlank() }
            ?: if (state.isDualZoneMaterial) "Dual ${state.materialPreset.label}" else state.materialPreset.label
        return buildMaterialJsonObject(
            name = label,
            isDual = state.isDualZoneMaterial,
            face = state.faceMaterial,
            bevel = state.resolvedBevelMaterial(),
            innerBevel = state.innerBevel.takeIf { it.enabled }
        ).toString(2)
    }

    private fun parseZoneBlock(container: JSONObject, fallback: Text3DZoneMaterial): Result<Text3DZoneMaterial> {
        // Allow either `{ "pbr": {...}, "proceduralTexture": {...} }` OR flat PBR fields inside face/bevel
        val pbrObj: JSONObject? = when {
            container.has("pbr") -> {
                container.optJSONObject("pbr")
                    ?: return Result.failure(IllegalArgumentException("\"pbr\" must be a JSON object."))
            }
            container.has("color") || container.has("metalness") || container.has("roughness") ||
                container.has("transmission") || container.has("opacity") || container.has("iridescence") ||
                container.has("emissive") -> container
            else -> null
        }

        var mat = fallback
        if (pbrObj != null) {
            val baseCol = parseColorOrDefault(pbrObj.opt("color") ?: pbrObj.opt("baseColor"), mat.baseColorArgb)
            val opacity = pbrObj.optDouble("opacity", mat.opacity.toDouble()).toFloat().coerceIn(0f, 1f)
            val transmission = pbrObj.optDouble("transmission", mat.transmission.toDouble()).toFloat().coerceIn(0f, 1f)
            val explicitTransparent = pbrObj.optBoolean("transparent", false)
            val resolvedOpacity = if (explicitTransparent && opacity >= 0.999f && transmission <= 0.01f) 0.75f else opacity

            val emissiveRaw = pbrObj.opt("emissive")
            val emissiveCol = if (emissiveRaw != null && emissiveRaw != JSONObject.NULL) {
                parseColorOrDefault(emissiveRaw, 0xFF000000L)
            } else mat.emissiveColorArgb
            val emissiveIntensity = pbrObj.optDouble(
                "emissiveIntensity",
                if (emissiveRaw != null && (emissiveCol and 0xFFFFFFL) != 0L) 0.85 else mat.emissiveIntensity.toDouble()
            ).toFloat().coerceIn(0f, 2.0f)

            mat = mat.copy(
                renderMode = Text3DRenderMode.PBR,
                baseColorArgb = baseCol,
                metalness = pbrObj.optDouble("metalness", mat.metalness.toDouble()).toFloat().coerceIn(0f, 1f),
                roughness = pbrObj.optDouble("roughness", mat.roughness.toDouble()).toFloat().coerceIn(0.02f, 1f),
                clearcoat = pbrObj.optDouble("clearcoat", mat.clearcoat.toDouble()).toFloat().coerceIn(0f, 1f),
                clearcoatRoughness = pbrObj.optDouble("clearcoatRoughness", mat.clearcoatRoughness.toDouble()).toFloat().coerceIn(0.02f, 1f),
                opacity = resolvedOpacity,
                transmission = transmission,
                ior = pbrObj.optDouble("ior", mat.ior.toDouble()).toFloat().coerceIn(1.0f, 2.4f),
                thickness = pbrObj.optDouble("thickness", mat.thickness.toDouble()).toFloat().coerceIn(0f, 5.0f),
                envMapIntensity = pbrObj.optDouble("envMapIntensity", mat.envMapIntensity.toDouble()).toFloat().coerceIn(0.2f, 3.5f),
                attenuationColorArgb = parseColorOrDefault(pbrObj.opt("attenuationColor"), mat.attenuationColorArgb),
                attenuationDistance = pbrObj.optDouble("attenuationDistance", mat.attenuationDistance.toDouble()).toFloat().coerceIn(0.05f, 10f),
                iridescence = pbrObj.optDouble("iridescence", mat.iridescence.toDouble()).toFloat().coerceIn(0f, 1f),
                iridescenceIor = pbrObj.optDouble("iridescenceIOR", pbrObj.optDouble("iridescenceIor", mat.iridescenceIor.toDouble())).toFloat().coerceIn(1.0f, 2.3f),
                sheen = pbrObj.optDouble("sheen", mat.sheen.toDouble()).toFloat().coerceIn(0f, 1f),
                sheenColorArgb = parseColorOrDefault(pbrObj.opt("sheenColor"), mat.sheenColorArgb),
                emissiveColorArgb = emissiveCol,
                emissiveIntensity = emissiveIntensity
            )
        }

        if (container.has("proceduralTexture")) {
            val ptObj = container.optJSONObject("proceduralTexture")
                ?: return Result.failure(IllegalArgumentException("\"proceduralTexture\" must be a JSON object."))
            val typeStr = ptObj.optString("type", "none").trim().lowercase(Locale.US)
            if (typeStr !in ALLOWED_PROC_TYPES) {
                return Result.failure(
                    IllegalArgumentException(
                        "Unknown proceduralTexture.type \"$typeStr\". Supported: none, brushed, hammered, carbon, marble, wood, liquid_noise, stripes, dots, grid."
                    )
                )
            }
            val procType = Text3DProceduralTexture.fromName(typeStr)
            val hasCustomColors = ptObj.has("colorA") || ptObj.has("colorB")
            mat = mat.copy(
                proceduralTexture = procType,
                proceduralScale = ptObj.optDouble("scale", mat.proceduralScale.toDouble()).toFloat().coerceIn(0.1f, 6.0f),
                proceduralContrast = ptObj.optDouble("contrast", mat.proceduralContrast.toDouble()).toFloat().coerceIn(0.2f, 3.0f),
                bumpStrength = ptObj.optDouble("bumpStrength", mat.bumpStrength.toDouble()).toFloat().coerceIn(0f, 1.5f),
                roughnessStrength = ptObj.optDouble("roughnessStrength", mat.roughnessStrength.toDouble()).toFloat().coerceIn(0f, 2.0f),
                proceduralColorAArgb = parseColorOrDefault(ptObj.opt("colorA"), mat.proceduralColorAArgb),
                proceduralColorBArgb = parseColorOrDefault(ptObj.opt("colorB"), mat.proceduralColorBArgb),
                useProceduralAlbedo = hasCustomColors || procType in setOf(
                    Text3DProceduralTexture.MARBLE,
                    Text3DProceduralTexture.WOOD,
                    Text3DProceduralTexture.STRIPES,
                    Text3DProceduralTexture.DOTS,
                    Text3DProceduralTexture.GRID
                )
            )
        }

        return Result.success(mat)
    }

    private fun buildMaterialJsonObject(
        name: String,
        isDual: Boolean,
        face: Text3DZoneMaterial,
        bevel: Text3DZoneMaterial,
        innerBevel: Text3DInnerBevelConfig?
    ): JSONObject = JSONObject().apply {
        put("name", name)
        put("mode", if (isDual) "dual" else "single")
        if (isDual) {
            put("face", buildZoneJson(face))
            put("bevel", buildZoneJson(bevel))
        } else {
            put("pbr", buildPbrJson(face))
            if (face.proceduralTexture != Text3DProceduralTexture.NONE) {
                put("proceduralTexture", buildProceduralJson(face))
            }
        }
        if (innerBevel != null && innerBevel.enabled) {
            put(
                "innerBevel",
                JSONObject().apply {
                    put("enabled", true)
                    put("depth", round3(innerBevel.depth))
                    put("rimColor", argbToHex(innerBevel.rimColorArgb))
                    put("rimEmissive", round3(innerBevel.rimEmissive))
                }
            )
        }
    }

    private fun buildZoneJson(mat: Text3DZoneMaterial): JSONObject = JSONObject().apply {
        put("pbr", buildPbrJson(mat))
        if (mat.proceduralTexture != Text3DProceduralTexture.NONE) {
            put("proceduralTexture", buildProceduralJson(mat))
        }
    }

    private fun buildPbrJson(mat: Text3DZoneMaterial): JSONObject = JSONObject().apply {
        put("color", argbToHex(mat.baseColorArgb))
        put("metalness", round3(mat.metalness))
        put("roughness", round3(mat.roughness))
        put("clearcoat", round3(mat.clearcoat))
        put("clearcoatRoughness", round3(mat.clearcoatRoughness))
        put("opacity", round3(mat.opacity))
        put("transparent", mat.isTranslucent)
        put("transmission", round3(mat.transmission))
        put("ior", round3(mat.ior))
        put("thickness", round3(mat.thickness))
        put("envMapIntensity", round3(mat.envMapIntensity))
        put("attenuationColor", argbToHex(mat.attenuationColorArgb))
        put("attenuationDistance", round3(mat.attenuationDistance))
        put("iridescence", round3(mat.iridescence))
        put("iridescenceIOR", round3(mat.iridescenceIor))
        put("sheen", round3(mat.sheen))
        put("sheenColor", argbToHex(mat.sheenColorArgb))
        put("emissive", argbToHex(mat.emissiveColorArgb))
        put("emissiveIntensity", round3(mat.emissiveIntensity))
    }

    private fun buildProceduralJson(mat: Text3DZoneMaterial): JSONObject = JSONObject().apply {
        put("type", mat.proceduralTexture.jsonKey)
        put("scale", round3(mat.proceduralScale))
        put("contrast", round3(mat.proceduralContrast))
        put("bumpStrength", round3(mat.bumpStrength))
        put("roughnessStrength", round3(mat.roughnessStrength))
        put("colorA", argbToHex(mat.proceduralColorAArgb))
        put("colorB", argbToHex(mat.proceduralColorBArgb))
    }

    private fun round3(v: Float): Double = kotlin.math.round(v * 1000.0) / 1000.0

    fun argbToHex(argb: Long): String =
        String.format(Locale.US, "#%06X", (argb and 0xFFFFFFL).toInt())

    internal fun parseColorOrDefault(raw: Any?, fallback: Long): Long {
        if (raw == null || raw == JSONObject.NULL) return fallback
        if (raw is Number) {
            val l = raw.toLong()
            return if ((l and 0xFF000000L) == 0L) (0xFF000000L or (l and 0xFFFFFFL)) else l
        }
        val s = raw.toString().trim()
        if (s.isEmpty()) return fallback
        val clean = s.removePrefix("#").removePrefix("0x").removePrefix("0X")
        return runCatching {
            when (clean.length) {
                3 -> {
                    val r = clean[0].toString().repeat(2)
                    val g = clean[1].toString().repeat(2)
                    val b = clean[2].toString().repeat(2)
                    0xFF000000L or ("$r$g$b".toLong(16) and 0xFFFFFFL)
                }
                6 -> 0xFF000000L or (clean.toLong(16) and 0xFFFFFFL)
                8 -> clean.toLong(16)
                else -> fallback
            }
        }.getOrDefault(fallback)
    }

    val SAMPLE_TEMPLATE_JSON: String = """
        {
          "name": "Iridescent Glass + 24K Bevel",
          "mode": "dual",
          "face": {
            "pbr": {
              "color": "#38BDF8",
              "metalness": 0.05,
              "roughness": 0.06,
              "transmission": 0.88,
              "opacity": 0.92,
              "ior": 1.54,
              "thickness": 1.8,
              "iridescence": 0.85,
              "iridescenceIOR": 1.38
            },
            "proceduralTexture": {
              "type": "liquid_noise",
              "scale": 1.8,
              "contrast": 1.2,
              "bumpStrength": 0.35
            }
          },
          "bevel": {
            "pbr": {
              "color": "#FFC947",
              "metalness": 1.0,
              "roughness": 0.12,
              "clearcoat": 0.8
            }
          },
          "innerBevel": {
            "enabled": true,
            "depth": 0.035,
            "rimColor": "#A3E635",
            "rimEmissive": 0.55
          }
        }
    """.trimIndent()
}

/**
 * Offline persistent store for user-imported JSON Material Presets (SharedPreferences-backed).
 */
object Text3DCustomPresetStore {
    private const val PREFS_NAME = "zenith_text3d_custom_presets_v1"
    private const val KEY_PRESETS = "saved_material_presets_json"
    private const val MAX_STORED_PRESETS = 24

    fun loadPresets(context: Context): List<Text3DSavedMaterialPreset> {
        val raw = runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_PRESETS, null)
        }.getOrNull() ?: return emptyList()

        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<Text3DSavedMaterialPreset>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").ifBlank { continue }
                val name = o.optString("name", "Custom").ifBlank { "Custom" }
                val json = o.optString("rawJson", "").ifBlank { continue }
                out.add(
                    Text3DSavedMaterialPreset(
                        id = id,
                        name = name,
                        accentColorArgb = o.optLong("accentColorArgb", 0xFFA3E635L),
                        isDual = o.optBoolean("isDual", false),
                        rawJson = json
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun savePreset(context: Context, parsed: ParsedText3DMaterialJson): List<Text3DSavedMaterialPreset> {
        val current = loadPresets(context)
        val entry = Text3DSavedMaterialPreset(
            id = "mat_${UUID.randomUUID().toString().take(8)}",
            name = parsed.name.take(28),
            accentColorArgb = parsed.faceMaterial.baseColorArgb,
            isDual = parsed.isDualMode,
            rawJson = parsed.canonicalJson
        )
        val updated = (listOf(entry) + current.filterNot { it.name.equals(entry.name, ignoreCase = true) })
            .take(MAX_STORED_PRESETS)
        persistList(context, updated)
        return updated
    }

    fun deletePreset(context: Context, presetId: String): List<Text3DSavedMaterialPreset> {
        val updated = loadPresets(context).filterNot { it.id == presetId }
        persistList(context, updated)
        return updated
    }

    private fun persistList(context: Context, list: List<Text3DSavedMaterialPreset>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("accentColorArgb", p.accentColorArgb)
                    put("isDual", p.isDual)
                    put("rawJson", p.rawJson)
                }
            )
        }
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PRESETS, arr.toString())
                .apply()
        }
    }
}
