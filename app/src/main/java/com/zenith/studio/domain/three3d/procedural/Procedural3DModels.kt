package com.zenith.studio.domain.three3d.procedural

import org.json.JSONArray
import org.json.JSONObject

/**
 * Deterministic tagged union for Procedural Three.js 3D Model loading lifecycle.
 * Zero conflicting booleans.
 */
sealed class ProceduralModelLoadState {
    data object Empty : ProceduralModelLoadState()
    data object Validating : ProceduralModelLoadState()
    data class SyntaxOrGuardrailError(
        val title: String,
        val detail: String,
        val line: Int? = null
    ) : ProceduralModelLoadState()

    data class Loaded(
        val modelId: String,
        val meta: Zenith3DModelMeta,
        val triangleCount: Int,
        val textureCount: Int,
        val mockupSlots: List<MockupSlotState>,
        val customControls: List<CustomControlDef>,
        val internalLights: List<InternalLightState>
    ) : ProceduralModelLoadState()
}

enum class MockupSurfaceType(val wireValue: String, val label: String) {
    EMISSIVE_SCREEN("emissiveScreen", "Emissive Screen"),
    BACKLIT_BILLBOARD("backlitBillboard", "Backlit Billboard"),
    MATTE_PRINT("mattePrint", "Matte Print"),
    GLOSSY_LABEL("glossyLabel", "Glossy Label"),
    CRT_GLASS("crtGlass", "CRT Glass");

    companion object {
        fun fromWire(value: String?): MockupSurfaceType =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: EMISSIVE_SCREEN
    }
}

enum class MockupSlotImageFit(val wireValue: String, val label: String) {
    COVER("cover", "Cover"),
    CONTAIN("contain", "Contain"),
    STRETCH("stretch", "Stretch");

    companion object {
        fun fromWire(value: String?): MockupSlotImageFit =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: COVER
    }
}

enum class StudioEnvironmentPreset(val wireValue: String, val label: String) {
    DARK_STUDIO("darkStudio", "Dark Studio"),
    SOFTBOX("softbox", "Softbox"),
    WARM_SUNSET("warmSunset", "Warm Sunset"),
    CYBER_NEON("cyberNeon", "Cyber Neon"),
    DAYLIGHT_OUTDOOR("daylightOutdoor", "Daylight Outdoor");

    companion object {
        fun fromWire(value: String?): StudioEnvironmentPreset =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: DARK_STUDIO
    }
}

enum class ProceduralCameraPreset(
    val label: String,
    val rotXDeg: Float,
    val rotYDeg: Float,
    val rotZDeg: Float,
    val zoom: Float,
    val fovDeg: Float
) {
    FRONT("Front", 4f, 0f, 0f, 1.0f, 38f),
    HERO_THREE_QUARTER("3/4 Hero", 16f, -32f, 0f, 1.05f, 36f),
    ISOMETRIC("Isometric", 35f, -45f, 0f, 0.96f, 24f),
    LOW_ANGLE("Low Angle", -12f, -24f, 0f, 1.08f, 44f),
    TOP_DOWN("Top Down", 68f, -15f, 0f, 1.0f, 36f)
}

enum class ProceduralPngScale(val multiplier: Int, val label: String, val maxDimPx: Int) {
    X1(1, "1x", 1024),
    X2(2, "2x", 2048),
    X4(4, "4x Transparent PNG", 3072);

    companion object {
        fun fromMultiplier(m: Int): ProceduralPngScale =
            entries.firstOrNull { it.multiplier == m } ?: X2
    }
}

enum class ShadowPlaneMode(val wireValue: String, val label: String) {
    FLOOR("floor", "Floor"),
    BACKDROP("backdrop", "Backdrop");

    companion object {
        fun fromWire(value: String?): ShadowPlaneMode =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: FLOOR
    }
}

data class Zenith3DModelMeta(
    val name: String = "Procedural 3D Model",
    val category: String = "Custom",
    val description: String = ""
)

data class MockupSlotConfig(
    val imageUri: String? = null,
    val imageLabel: String = "",
    val imageDataUrl: String? = null,
    val fit: MockupSlotImageFit = MockupSlotImageFit.COVER,
    val zoomPct: Float = 100f,
    val offsetXPct: Float = 0f,
    val offsetYPct: Float = 0f,
    val rotationDeg: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val backdropHex: String = "#0B0E14",
    val emissiveIntensityPct: Float = 120f,
    val spillIntensityPct: Float = 65f,
    val spillColorHex: String = "#55CCFF",
    val glareClearcoatPct: Float = 60f,
    val roughnessPct: Float = 14f,
    val scanlinesPct: Float = 0f,
    val crtVignettePct: Float = 0f,
    val pixelGridPct: Float = 0f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("imageUri", imageUri ?: "")
        put("imageLabel", imageLabel)
        put("imageDataUrl", imageDataUrl ?: "")
        put("fit", fit.wireValue)
        put("zoomPct", zoomPct.toDouble())
        put("offsetXPct", offsetXPct.toDouble())
        put("offsetYPct", offsetYPct.toDouble())
        put("rotationDeg", rotationDeg.toDouble())
        put("flipH", flipH)
        put("flipV", flipV)
        put("backdropHex", backdropHex)
        put("emissiveIntensityPct", emissiveIntensityPct.toDouble())
        put("spillIntensityPct", spillIntensityPct.toDouble())
        put("spillColorHex", spillColorHex)
        put("glareClearcoatPct", glareClearcoatPct.toDouble())
        put("roughnessPct", roughnessPct.toDouble())
        put("scanlinesPct", scanlinesPct.toDouble())
        put("crtVignettePct", crtVignettePct.toDouble())
        put("pixelGridPct", pixelGridPct.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): MockupSlotConfig {
            if (obj == null) return MockupSlotConfig()
            return MockupSlotConfig(
                imageUri = obj.optString("imageUri", "").takeIf { it.isNotBlank() },
                imageLabel = obj.optString("imageLabel", ""),
                imageDataUrl = obj.optString("imageDataUrl", "").takeIf { it.isNotBlank() },
                fit = MockupSlotImageFit.fromWire(obj.optString("fit", "cover")),
                zoomPct = obj.optDouble("zoomPct", 100.0).toFloat().coerceIn(25f, 300f),
                offsetXPct = obj.optDouble("offsetXPct", 0.0).toFloat().coerceIn(-100f, 100f),
                offsetYPct = obj.optDouble("offsetYPct", 0.0).toFloat().coerceIn(-100f, 100f),
                rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat().coerceIn(0f, 360f),
                flipH = obj.optBoolean("flipH", false),
                flipV = obj.optBoolean("flipV", false),
                backdropHex = obj.optString("backdropHex", "#0B0E14"),
                emissiveIntensityPct = obj.optDouble("emissiveIntensityPct", 120.0).toFloat().coerceIn(0f, 300f),
                spillIntensityPct = obj.optDouble("spillIntensityPct", 65.0).toFloat().coerceIn(0f, 100f),
                spillColorHex = obj.optString("spillColorHex", "#55CCFF"),
                glareClearcoatPct = obj.optDouble("glareClearcoatPct", 60.0).toFloat().coerceIn(0f, 100f),
                roughnessPct = obj.optDouble("roughnessPct", 14.0).toFloat().coerceIn(0f, 100f),
                scanlinesPct = obj.optDouble("scanlinesPct", 0.0).toFloat().coerceIn(0f, 100f),
                crtVignettePct = obj.optDouble("crtVignettePct", 0.0).toFloat().coerceIn(0f, 100f),
                pixelGridPct = obj.optDouble("pixelGridPct", 0.0).toFloat().coerceIn(0f, 100f)
            )
        }
    }
}

data class MockupSlotState(
    val id: String,
    val label: String,
    val surfaceType: MockupSurfaceType = MockupSurfaceType.EMISSIVE_SCREEN,
    val aspect: Float = 16f / 9f,
    val hasSpillLight: Boolean = false,
    val config: MockupSlotConfig = MockupSlotConfig()
)

sealed class CustomControlDef {
    abstract val id: String
    abstract val label: String

    data class ColorControl(
        override val id: String,
        override val label: String,
        val valueHex: String
    ) : CustomControlDef()

    data class RangeControl(
        override val id: String,
        override val label: String,
        val min: Float,
        val max: Float,
        val value: Float
    ) : CustomControlDef()

    data class ToggleControl(
        override val id: String,
        override val label: String,
        val value: Boolean
    ) : CustomControlDef()
}

data class InternalLightState(
    val id: String,
    val label: String,
    val enabled: Boolean = true,
    val colorHex: String = "#66CCFF",
    val intensity: Float = 1.4f,
    val isSpillLight: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("enabled", enabled)
        put("colorHex", colorHex)
        put("intensity", intensity.toDouble())
        put("isSpillLight", isSpillLight)
    }

    companion object {
        fun fromJson(obj: JSONObject): InternalLightState = InternalLightState(
            id = obj.optString("id", "internal_0"),
            label = obj.optString("label", "Object Light"),
            enabled = obj.optBoolean("enabled", true),
            colorHex = obj.optString("colorHex", "#66CCFF"),
            intensity = obj.optDouble("intensity", 1.4).toFloat().coerceIn(0f, 5f),
            isSpillLight = obj.optBoolean("isSpillLight", false)
        )
    }
}

data class StudioLightRigItem(
    val id: String,
    val label: String,
    val enabled: Boolean = true,
    val azimuthDeg: Float = 38f,
    val elevationDeg: Float = 48f,
    val colorHex: String = "#FFFFFF",
    val intensity: Float = 1.6f,
    val softness: Float = 0.55f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("enabled", enabled)
        put("azimuthDeg", azimuthDeg.toDouble())
        put("elevationDeg", elevationDeg.toDouble())
        put("colorHex", colorHex)
        put("intensity", intensity.toDouble())
        put("softness", softness.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): StudioLightRigItem = StudioLightRigItem(
            id = obj.optString("id", "key"),
            label = obj.optString("label", "Studio Light"),
            enabled = obj.optBoolean("enabled", true),
            azimuthDeg = obj.optDouble("azimuthDeg", 38.0).toFloat(),
            elevationDeg = obj.optDouble("elevationDeg", 48.0).toFloat(),
            colorHex = obj.optString("colorHex", "#FFFFFF"),
            intensity = obj.optDouble("intensity", 1.6).toFloat().coerceIn(0f, 5f),
            softness = obj.optDouble("softness", 0.55).toFloat().coerceIn(0f, 1f)
        )
    }
}

data class ProceduralShadowConfig(
    val enabled: Boolean = true,
    val planeMode: ShadowPlaneMode = ShadowPlaneMode.FLOOR,
    val softness: Float = 0.55f,
    val opacity: Float = 0.52f,
    val distance: Float = 0.14f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("planeMode", planeMode.wireValue)
        put("softness", softness.toDouble())
        put("opacity", opacity.toDouble())
        put("distance", distance.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): ProceduralShadowConfig {
            if (obj == null) return ProceduralShadowConfig()
            return ProceduralShadowConfig(
                enabled = obj.optBoolean("enabled", true),
                planeMode = ShadowPlaneMode.fromWire(obj.optString("planeMode", "floor")),
                softness = obj.optDouble("softness", 0.55).toFloat().coerceIn(0f, 1f),
                opacity = obj.optDouble("opacity", 0.52).toFloat().coerceIn(0f, 1f),
                distance = obj.optDouble("distance", 0.14).toFloat().coerceIn(0f, 1f)
            )
        }
    }
}

data class ProceduralCameraState(
    val rotXDeg: Float = 16f,
    val rotYDeg: Float = -32f,
    val rotZDeg: Float = 0f,
    val zoom: Float = 1.05f,
    val fovDeg: Float = 36f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("rotXDeg", rotXDeg.toDouble())
        put("rotYDeg", rotYDeg.toDouble())
        put("rotZDeg", rotZDeg.toDouble())
        put("zoom", zoom.toDouble())
        put("fovDeg", fovDeg.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): ProceduralCameraState {
            if (obj == null) return ProceduralCameraState()
            return ProceduralCameraState(
                rotXDeg = obj.optDouble("rotXDeg", 16.0).toFloat().coerceIn(-89f, 89f),
                rotYDeg = obj.optDouble("rotYDeg", -32.0).toFloat(),
                rotZDeg = obj.optDouble("rotZDeg", 0.0).toFloat().coerceIn(-180f, 180f),
                zoom = obj.optDouble("zoom", 1.05).toFloat().coerceIn(0.35f, 2.8f),
                fovDeg = obj.optDouble("fovDeg", 36.0).toFloat().coerceIn(20f, 75f)
            )
        }
    }
}

/**
 * Full non-destructive procedural Three.js 3D scene snapshot persisted on `LayerModel.procedural3DStateJson`.
 * Re-opening a committed 3D model layer restores exact source code, mockup images/UV transforms,
 * custom control values, camera angle, studio environment, hemisphere light dome, internal lights, and shadows.
 */
data class ZenithProcedural3DLayerData(
    val schemaVersion: Int = 1,
    val modelName: String = "Procedural 3D Model",
    val sourceCode: String = "",
    val camera: ProceduralCameraState = ProceduralCameraState(),
    val environmentPreset: StudioEnvironmentPreset = StudioEnvironmentPreset.DARK_STUDIO,
    val envReflectionIntensity: Float = 0.85f,
    val ambientIntensity: Float = 0.35f,
    val studioLights: List<StudioLightRigItem> = defaultStudioLights(),
    val internalLightOverrides: Map<String, InternalLightState> = emptyMap(),
    val shadow: ProceduralShadowConfig = ProceduralShadowConfig(),
    val mockupSlotConfigs: Map<String, MockupSlotConfig> = emptyMap(),
    val customControlValues: Map<String, String> = emptyMap(),
    val exportScale: ProceduralPngScale = ProceduralPngScale.X2,
    val includeCastShadow: Boolean = true
) {
    fun toJsonString(): String {
        val root = JSONObject()
        root.put("schemaVersion", schemaVersion)
        root.put("modelName", modelName)
        root.put("sourceCode", sourceCode)
        root.put("camera", camera.toJson())
        root.put("environmentPreset", environmentPreset.wireValue)
        root.put("envReflectionIntensity", envReflectionIntensity.toDouble())
        root.put("ambientIntensity", ambientIntensity.toDouble())
        root.put("studioLights", JSONArray().apply { studioLights.forEach { put(it.toJson()) } })
        root.put("internalLightOverrides", JSONObject().apply {
            internalLightOverrides.forEach { (k, v) -> put(k, v.toJson()) }
        })
        root.put("shadow", shadow.toJson())
        root.put("mockupSlotConfigs", JSONObject().apply {
            mockupSlotConfigs.forEach { (k, v) -> put(k, v.toJson()) }
        })
        root.put("customControlValues", JSONObject().apply {
            customControlValues.forEach { (k, v) -> put(k, v) }
        })
        root.put("exportScale", exportScale.multiplier)
        root.put("includeCastShadow", includeCastShadow)
        return root.toString()
    }

    companion object {
        fun defaultStudioLights(): List<StudioLightRigItem> = listOf(
            StudioLightRigItem(
                id = "key_light",
                label = "Key Light",
                enabled = true,
                azimuthDeg = 38f,
                elevationDeg = 52f,
                colorHex = "#FFF8EE",
                intensity = 1.85f,
                softness = 0.45f
            ),
            StudioLightRigItem(
                id = "rim_light",
                label = "Rim Light",
                enabled = true,
                azimuthDeg = 215f,
                elevationDeg = 34f,
                colorHex = "#78D6FF",
                intensity = 1.15f,
                softness = 0.65f
            )
        )

        fun fromJsonString(json: String?): ZenithProcedural3DLayerData? {
            if (json.isNullOrBlank()) return null
            return runCatching {
                val root = JSONObject(json)
                val lightsArr = root.optJSONArray("studioLights")
                val lights = if (lightsArr != null && lightsArr.length() > 0) {
                    (0 until lightsArr.length()).map { StudioLightRigItem.fromJson(lightsArr.getJSONObject(it)) }
                } else {
                    defaultStudioLights()
                }
                val internalObj = root.optJSONObject("internalLightOverrides")
                val internalMap = buildMap {
                    if (internalObj != null) {
                        val keys = internalObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            put(k, InternalLightState.fromJson(internalObj.getJSONObject(k)))
                        }
                    }
                }
                val slotsObj = root.optJSONObject("mockupSlotConfigs")
                val slotsMap = buildMap {
                    if (slotsObj != null) {
                        val keys = slotsObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            put(k, MockupSlotConfig.fromJson(slotsObj.optJSONObject(k)))
                        }
                    }
                }
                val controlsObj = root.optJSONObject("customControlValues")
                val controlsMap = buildMap {
                    if (controlsObj != null) {
                        val keys = controlsObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            put(k, controlsObj.optString(k, ""))
                        }
                    }
                }
                ZenithProcedural3DLayerData(
                    schemaVersion = root.optInt("schemaVersion", 1),
                    modelName = root.optString("modelName", "Procedural 3D Model"),
                    sourceCode = root.optString("sourceCode", ""),
                    camera = ProceduralCameraState.fromJson(root.optJSONObject("camera")),
                    environmentPreset = StudioEnvironmentPreset.fromWire(root.optString("environmentPreset", "darkStudio")),
                    envReflectionIntensity = root.optDouble("envReflectionIntensity", 0.85).toFloat().coerceIn(0f, 2.5f),
                    ambientIntensity = root.optDouble("ambientIntensity", 0.35).toFloat().coerceIn(0f, 2f),
                    studioLights = lights,
                    internalLightOverrides = internalMap,
                    shadow = ProceduralShadowConfig.fromJson(root.optJSONObject("shadow")),
                    mockupSlotConfigs = slotsMap,
                    customControlValues = controlsMap,
                    exportScale = ProceduralPngScale.fromMultiplier(root.optInt("exportScale", 2)),
                    includeCastShadow = root.optBoolean("includeCastShadow", true)
                )
            }.getOrNull()
        }
    }
}
