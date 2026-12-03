package com.zenith.studio.text3d

import androidx.annotation.FontRes
import androidx.compose.runtime.Immutable
import com.example.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * Deterministic discriminated union for the 3D Text Studio lifecycle.
 * Eliminates conflicting boolean loading/parsing/exporting flags.
 */
@Immutable
sealed interface Text3DStudioStatus {
    data object Idle : Text3DStudioStatus
    data object ParsingFont : Text3DStudioStatus
    data object BuildingMesh : Text3DStudioStatus
    data object Exporting : Text3DStudioStatus
    data class Error(val message: String) : Text3DStudioStatus
}

enum class Text3DAlignment(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right");

    companion object {
        fun fromName(raw: String?): Text3DAlignment =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CENTER
    }
}

enum class Text3DPerformanceMode(val label: String, val exportResolutionPx: Int) {
    ECO("Eco", 1024),
    HIGH("High", 2048);

    companion object {
        fun fromName(raw: String?): Text3DPerformanceMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ECO
    }
}

enum class Text3DProjection(val label: String) {
    PERSPECTIVE("Perspective"),
    ORTHOGRAPHIC("Orthographic");

    companion object {
        fun fromName(raw: String?): Text3DProjection =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PERSPECTIVE
    }
}

enum class Text3DMaterialTarget(val label: String) {
    ALL("All"),
    FRONT_FACE("Front Face"),
    SIDES_BEVEL("Sides & Bevel");

    companion object {
        fun fromName(raw: String?): Text3DMaterialTarget =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ALL
    }
}

/**
 * Dual rendering engine selector per zone:
 * - [PBR]: Single-pass Cook-Torrance PBR with offline RoomEnvironment IBL + mobile-safe glass.
 * - [MATCAP]: Zero-light 256x256 spherical MatCap lookup (locked 60fps on budget Android GPUs).
 */
enum class Text3DRenderMode(val label: String) {
    PBR("PBR Studio"),
    MATCAP("MatCap Fast");

    companion object {
        fun fromName(raw: String?): Text3DRenderMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PBR
    }
}

/**
 * Top-level Material Engine selector in the Material & Texture tab:
 * - [PBR]: Standard PBR & MatCap material stack.
 * - [LIQUID_CHROME]: Single-pass Liquid Mirror Chrome GLSL shader with high-contrast 512x256 studio map.
 * - [CARVED_DIAMOND]: Single-pass Carved Chromatic Diamond GLSL shader with `dFdx/dFdy` facets & RGB dispersion.
 */
enum class Text3DShaderMode(val label: String, val jsonKey: String) {
    PBR("Standard PBR", "pbr"),
    LIQUID_CHROME("Liquid Chrome", "liquid_chrome"),
    CARVED_DIAMOND("Carved Diamond", "carved_diamond");

    companion object {
        fun fromName(raw: String?): Text3DShaderMode {
            if (raw.isNullOrBlank()) return PBR
            val clean = raw.trim()
            return entries.firstOrNull {
                it.name.equals(clean, ignoreCase = true) ||
                    it.jsonKey.equals(clean, ignoreCase = true) ||
                    it.label.equals(clean, ignoreCase = true)
            } ?: PBR
        }
    }
}

/**
 * Uniform parameter bundle for single-pass custom GLSL shaders (Liquid Mirror Chrome & Carved Chromatic Diamond).
 * Serialized non-destructively inside `Text3DStudioState` (`layer.text3DStateJson`).
 */
@Immutable
data class Text3DCustomShaderUniforms(
    // Shader A: Liquid Mirror Chrome
    val chromeContrast: Float = 1.6f,        // 0.8..2.5
    val chromeTintArgb: Long = 0xFFFFFFFFL,  // default pure white
    val chromeFresnelStrength: Float = 0.75f, // 0.0..1.5
    val chromeRidgeBoost: Float = 0.40f,     // 0.0..1.0
    // Shader B: Carved Chromatic Diamond
    val diamondDispersion: Float = 0.06f,    // 0.0..0.15
    val diamondIor: Float = 2.0f,            // 1.2..2.4
    val diamondFacetSharpness: Float = 0.85f, // 0.0..1.0
    val diamondClarity: Float = 0.75f,       // 0.2..1.0
    val diamondSparkle: Float = 1.2f         // 0.0..2.0
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("chromeContrast", chromeContrast.toDouble())
        put("chromeTintArgb", chromeTintArgb)
        put("chromeFresnelStrength", chromeFresnelStrength.toDouble())
        put("chromeRidgeBoost", chromeRidgeBoost.toDouble())
        put("diamondDispersion", diamondDispersion.toDouble())
        put("diamondIor", diamondIor.toDouble())
        put("diamondFacetSharpness", diamondFacetSharpness.toDouble())
        put("diamondClarity", diamondClarity.toDouble())
        put("diamondSparkle", diamondSparkle.toDouble())
    }

    companion object {
        fun fromJsonObject(o: JSONObject?): Text3DCustomShaderUniforms {
            if (o == null) return Text3DCustomShaderUniforms()
            return Text3DCustomShaderUniforms(
                chromeContrast = o.optDouble("chromeContrast", 1.6).toFloat().coerceIn(0.8f, 2.5f),
                chromeTintArgb = o.optLong("chromeTintArgb", 0xFFFFFFFFL),
                chromeFresnelStrength = o.optDouble("chromeFresnelStrength", 0.75).toFloat().coerceIn(0f, 1.5f),
                chromeRidgeBoost = o.optDouble("chromeRidgeBoost", 0.40).toFloat().coerceIn(0f, 1.0f),
                diamondDispersion = o.optDouble("diamondDispersion", 0.06).toFloat().coerceIn(0f, 0.15f),
                diamondIor = o.optDouble("diamondIor", 2.0).toFloat().coerceIn(1.2f, 2.4f),
                diamondFacetSharpness = o.optDouble("diamondFacetSharpness", 0.85).toFloat().coerceIn(0f, 1.0f),
                diamondClarity = o.optDouble("diamondClarity", 0.75).toFloat().coerceIn(0.2f, 1.0f),
                diamondSparkle = o.optDouble("diamondSparkle", 1.2).toFloat().coerceIn(0f, 2.0f)
            )
        }
    }
}

/**
 * Curated offline 256x256 studio MatCap sphere presets (inspired by open-source nidorx/matcaps).
 * Zero lights evaluated; runs in a single texture lookup for instant 60fps on low-end GPUs.
 */
enum class Text3DMatCapPreset(
    val label: String,
    val previewArgb: Long,
    val defaultOpacity: Float = 1.0f
) {
    CHROME("Chrome", 0xFFEFF4FAL, 1.0f),
    GOLD("Gold", 0xFFFFC947L, 1.0f),
    GLOSSY_PLASTIC("Glossy Plastic", 0xFF38BDF8L, 1.0f),
    FROSTED_GLASS("Frosted Glass", 0xFFBAE6FDL, 0.64f),
    IRIDESCENT("Iridescent", 0xFFC084FCL, 1.0f),
    CLAY("Clay", 0xFFE6D5C3L, 1.0f);

    companion object {
        fun fromName(raw: String?): Text3DMatCapPreset =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
                ?: CHROME
    }
}

enum class Text3DTextureFitMode(val label: String, val shaderMode: Int) {
    FIT_TO_TEXT("Fit to Text", 0),
    TILE_REPEAT("Tile / Repeat", 1),
    MIRROR("Mirror", 2);

    companion object {
        fun fromName(raw: String?): Text3DTextureFitMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
                ?: FIT_TO_TEXT
    }
}

enum class Text3DProceduralTexture(val label: String, val jsonKey: String) {
    NONE("None", "none"),
    BRUSHED_METAL("Brushed Metal", "brushed"),
    HAMMERED("Hammered", "hammered"),
    CARBON_FIBER("Carbon Fiber", "carbon"),
    MARBLE("Marble", "marble"),
    WOOD("Wood", "wood"),
    LIQUID_NOISE("Liquid Noise", "liquid_noise"),
    STRIPES("Stripes", "stripes"),
    DOTS("Dots", "dots"),
    GRID("Grid", "grid"),
    MICRO_NOISE("Micro-Noise", "micro_noise");

    companion object {
        fun fromName(raw: String?): Text3DProceduralTexture {
            if (raw.isNullOrBlank()) return NONE
            val clean = raw.trim().lowercase()
            return entries.firstOrNull {
                it.name.equals(clean, ignoreCase = true) ||
                    it.jsonKey.equals(clean, ignoreCase = true) ||
                    it.label.equals(clean, ignoreCase = true)
            } ?: when (clean) {
                "brushed_metal", "brushed" -> BRUSHED_METAL
                "carbon_fiber", "carbon" -> CARBON_FIBER
                "liquid", "noise", "liquid_noise" -> LIQUID_NOISE
                "micro", "micro-noise", "micro_noise" -> MICRO_NOISE
                else -> NONE
            }
        }
    }
}

/**
 * Offline Studio Environment presets:
 * Default [STUDIO_SOFTBOX] uses a ray-marched Three.js-style `RoomEnvironment` studio light box.
 */
enum class Text3DEnvPreset(
    val label: String,
    val accentArgb: Long
) {
    STUDIO_SOFTBOX("Room Studio", 0xFFF1F5F9L),
    CITY("City", 0xFF38BDF8L),
    DAWN("Dawn", 0xFFFF9E44L),
    FOREST("Forest", 0xFF4ADE80L),
    CHROME_RING("Chrome Ring", 0xFFE2E8F0L),
    CYBER_NEON("Cyber Neon", 0xFFD946EFL);

    companion object {
        fun fromName(raw: String?): Text3DEnvPreset {
            if (raw.isNullOrBlank()) return STUDIO_SOFTBOX
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
                ?: when (raw.trim().uppercase()) {
                    "WARM_SUNSET" -> DAWN
                    "CLEAN_DAYLIGHT", "ROOM", "STUDIO" -> STUDIO_SOFTBOX
                    else -> STUDIO_SOFTBOX
                }
        }
    }
}

enum class Text3DLightingMode(val label: String) {
    HDRI("HDRI"),
    COLOR("Color");

    companion object {
        fun fromName(raw: String?): Text3DLightingMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
                ?: HDRI
    }
}

enum class Text3DLightType(val label: String, val shaderType: Int) {
    POINT("Point", 0),
    DIRECTIONAL("Directional", 1),
    SPOT("Spot", 2),
    FLAT("Flat", 3);

    companion object {
        fun fromName(raw: String?): Text3DLightType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
                ?: POINT
    }
}

@Immutable
data class Text3DStudioLight(
    val id: String,
    val name: String,
    val type: Text3DLightType = Text3DLightType.POINT,
    val x: Float = -1.6f,
    val y: Float = 1.6f,
    val z: Float = 2.4f,
    val intensityPct: Float = 150f,
    val colorArgb: Long = 0xFFFFFFFFL
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("type", type.name)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("z", z.toDouble())
        put("intensityPct", intensityPct.toDouble())
        put("colorArgb", colorArgb)
    }

    companion object {
        const val MAX_LIGHTS = 4

        fun defaultRig(): List<Text3DStudioLight> = listOf(
            Text3DStudioLight(
                id = "light_1",
                name = "Light 1",
                type = Text3DLightType.DIRECTIONAL,
                x = -1.6f,
                y = 1.9f,
                z = 2.5f,
                intensityPct = 145f,
                colorArgb = 0xFFFFFFFFL
            ),
            Text3DStudioLight(
                id = "light_2",
                name = "Light 2",
                type = Text3DLightType.POINT,
                x = 1.8f,
                y = -0.8f,
                z = 1.6f,
                intensityPct = 110f,
                colorArgb = 0xFF38BDF8L
            )
        )

        fun fromJsonObject(o: JSONObject, fallbackIdx: Int): Text3DStudioLight = Text3DStudioLight(
            id = o.optString("id", "light_${fallbackIdx + 1}").ifBlank { "light_${fallbackIdx + 1}" },
            name = o.optString("name", "Light ${fallbackIdx + 1}").ifBlank { "Light ${fallbackIdx + 1}" },
            type = Text3DLightType.fromName(o.optString("type", Text3DLightType.POINT.name)),
            x = o.optDouble("x", -1.5).toFloat().coerceIn(-3.5f, 3.5f),
            y = o.optDouble("y", 1.5).toFloat().coerceIn(-3.5f, 3.5f),
            z = o.optDouble("z", 2.2).toFloat().coerceIn(-3.5f, 3.5f),
            intensityPct = o.optDouble("intensityPct", 140.0).toFloat().coerceIn(0f, 500f),
            colorArgb = o.optLong("colorArgb", 0xFFFFFFFFL)
        )
    }
}

@Immutable
data class Text3DUvTransform(
    val fitMode: Text3DTextureFitMode = Text3DTextureFitMode.FIT_TO_TEXT,
    val scale: Float = 1.0f,
    val offsetX: Float = 0.0f,
    val offsetY: Float = 0.0f,
    val rotationDeg: Float = 0.0f,
    val tintColorArgb: Long = 0xFFFFFFFFL
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("fitMode", fitMode.name)
        put("scale", scale.toDouble())
        put("offsetX", offsetX.toDouble())
        put("offsetY", offsetY.toDouble())
        put("rotationDeg", rotationDeg.toDouble())
        put("tintColorArgb", tintColorArgb)
    }

    companion object {
        fun fromJsonObject(o: JSONObject?): Text3DUvTransform {
            if (o == null) return Text3DUvTransform()
            return Text3DUvTransform(
                fitMode = Text3DTextureFitMode.fromName(o.optString("fitMode", Text3DTextureFitMode.FIT_TO_TEXT.name)),
                scale = o.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 5.0f),
                offsetX = o.optDouble("offsetX", 0.0).toFloat().coerceIn(-1.0f, 1.0f),
                offsetY = o.optDouble("offsetY", 0.0).toFloat().coerceIn(-1.0f, 1.0f),
                rotationDeg = o.optDouble("rotationDeg", 0.0).toFloat().coerceIn(0f, 360f),
                tintColorArgb = o.optLong("tintColorArgb", 0xFFFFFFFFL)
            )
        }
    }
}

@Immutable
data class Text3DInnerBevelConfig(
    val enabled: Boolean = false,
    val depth: Float = 0.024f,
    val rimColorArgb: Long = 0xFFFFFFFFL,
    val rimEmissive: Float = 0.40f
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("depth", depth.toDouble())
        put("rimColorArgb", rimColorArgb)
        put("rimEmissive", rimEmissive.toDouble())
    }

    companion object {
        fun fromJsonObject(o: JSONObject?): Text3DInnerBevelConfig {
            if (o == null) return Text3DInnerBevelConfig()
            return Text3DInnerBevelConfig(
                enabled = o.optBoolean("enabled", false),
                depth = o.optDouble("depth", 0.024).toFloat().coerceIn(0.005f, 0.08f),
                rimColorArgb = o.optLong("rimColorArgb", 0xFFFFFFFFL),
                rimEmissive = o.optDouble("rimEmissive", 0.40).toFloat().coerceIn(0f, 2.5f)
            )
        }
    }
}

/**
 * Clean PBR Material Archetypes modeled on 3daistudio.com/font3d.
 * Glass / Rough Glass / Frosted Acrylic use the mobile-safe single-pass recipe
 * (`opacity: 0.35–0.65`, `clearcoat: 0.6–1.0`, `envMapIntensity: 1.8–2.5`, ZERO extra FBOs).
 */
enum class Text3DMaterialPreset(
    val label: String,
    val baseColorArgb: Long,
    val metalness: Float,
    val roughness: Float,
    val clearcoat: Float,
    val clearcoatRoughness: Float,
    val proceduralTexture: Text3DProceduralTexture,
    val opacity: Float = 1.0f,
    val transmission: Float = 0.0f,
    val ior: Float = 1.5f,
    val thickness: Float = 0.5f,
    val envMapIntensity: Float = 1.45f,
    val iridescence: Float = 0.0f,
    val emissiveColorArgb: Long = 0xFF000000L,
    val emissiveIntensity: Float = 0.0f
) {
    METALLIC(
        label = "Metallic",
        baseColorArgb = 0xFFE8EEF7L,
        metalness = 0.95f,
        roughness = 0.15f,
        clearcoat = 0.30f,
        clearcoatRoughness = 0.12f,
        proceduralTexture = Text3DProceduralTexture.NONE,
        envMapIntensity = 1.65f
    ),
    PLASTIC(
        label = "Plastic",
        baseColorArgb = 0xFF38BDF8L,
        metalness = 0.04f,
        roughness = 0.28f,
        clearcoat = 0.80f,
        clearcoatRoughness = 0.09f,
        proceduralTexture = Text3DProceduralTexture.NONE,
        envMapIntensity = 1.45f
    ),
    CLAY_MATTE(
        label = "Clay / Matte",
        baseColorArgb = 0xFFE8DED1L,
        metalness = 0.0f,
        roughness = 0.85f,
        clearcoat = 0.0f,
        clearcoatRoughness = 0.85f,
        proceduralTexture = Text3DProceduralTexture.NONE,
        envMapIntensity = 1.0f
    ),
    GLASS(
        label = "Glass",
        baseColorArgb = 0xFFE0F2FEL,
        metalness = 0.08f,
        roughness = 0.04f,
        clearcoat = 1.0f,
        clearcoatRoughness = 0.04f,
        proceduralTexture = Text3DProceduralTexture.NONE,
        opacity = 0.34f,
        transmission = 0.0f,
        ior = 1.52f,
        envMapIntensity = 2.6f
    ),
    ROUGH_GLASS(
        label = "Rough Glass",
        baseColorArgb = 0xFFBAE6FDL,
        metalness = 0.08f,
        roughness = 0.30f,
        clearcoat = 0.65f,
        clearcoatRoughness = 0.18f,
        proceduralTexture = Text3DProceduralTexture.MICRO_NOISE,
        opacity = 0.58f,
        transmission = 0.0f,
        ior = 1.49f,
        envMapIntensity = 2.0f
    ),
    GOLD_24K(
        label = "24K Gold",
        baseColorArgb = 0xFFFFC947L,
        metalness = 0.98f,
        roughness = 0.12f,
        clearcoat = 0.50f,
        clearcoatRoughness = 0.08f,
        proceduralTexture = Text3DProceduralTexture.NONE,
        envMapIntensity = 1.75f
    ),
    LIQUID_CHROME(
        label = "Liquid Chrome",
        baseColorArgb = 0xFFF2F6FCL,
        metalness = 1.0f,
        roughness = 0.06f,
        clearcoat = 0.90f,
        clearcoatRoughness = 0.04f,
        proceduralTexture = Text3DProceduralTexture.NONE,
        envMapIntensity = 2.0f
    ),
    FROSTED_ACRYLIC(
        label = "Frosted Acrylic",
        baseColorArgb = 0xFFD9F99DL,
        metalness = 0.10f,
        roughness = 0.32f,
        clearcoat = 0.90f,
        clearcoatRoughness = 0.10f,
        proceduralTexture = Text3DProceduralTexture.MICRO_NOISE,
        opacity = 0.62f,
        transmission = 0.0f,
        ior = 1.49f,
        envMapIntensity = 2.1f,
        iridescence = 0.22f
    );

    fun toZoneMaterial(): Text3DZoneMaterial = Text3DZoneMaterial(
        renderMode = Text3DRenderMode.PBR,
        baseColorArgb = baseColorArgb,
        metalness = metalness,
        roughness = roughness,
        clearcoat = clearcoat,
        clearcoatRoughness = clearcoatRoughness,
        opacity = opacity,
        transmission = transmission,
        ior = ior,
        thickness = thickness,
        envMapIntensity = envMapIntensity,
        iridescence = iridescence,
        emissiveColorArgb = emissiveColorArgb,
        emissiveIntensity = emissiveIntensity,
        proceduralTexture = proceduralTexture
    )

    companion object {
        fun fromName(raw: String?): Text3DMaterialPreset {
            if (raw.isNullOrBlank()) return METALLIC
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
                ?: when (raw.trim().uppercase()) {
                    "OBSIDIAN_GLASS" -> GLASS
                    "BRUSHED_TITANIUM" -> METALLIC
                    "ANODIZED_MATTE" -> CLAY_MATTE
                    else -> METALLIC
                }
        }
    }
}

/**
 * Complete physical PBR + MatCap + Procedural + Image UV material configuration for a single mesh zone
 * (either Front/Back Face [group 0] or Extruded Sides & Bevel [group 1]).
 */
@Immutable
data class Text3DZoneMaterial(
    val renderMode: Text3DRenderMode = Text3DRenderMode.PBR,
    val matCapPreset: Text3DMatCapPreset = Text3DMatCapPreset.CHROME,
    val baseColorArgb: Long = Text3DMaterialPreset.METALLIC.baseColorArgb,
    val metalness: Float = Text3DMaterialPreset.METALLIC.metalness,
    val roughness: Float = Text3DMaterialPreset.METALLIC.roughness,
    val clearcoat: Float = Text3DMaterialPreset.METALLIC.clearcoat,
    val clearcoatRoughness: Float = Text3DMaterialPreset.METALLIC.clearcoatRoughness,
    // Single-pass mobile-safe glass, translucency & optical PBR
    val opacity: Float = 1.0f,
    val transmission: Float = 0.0f,
    val ior: Float = 1.50f,
    val thickness: Float = 0.50f,
    val envMapIntensity: Float = 1.65f,
    val attenuationColorArgb: Long = 0xFFFFFFFFL,
    val attenuationDistance: Float = 1.5f,
    val iridescence: Float = 0.0f,
    val iridescenceIor: Float = 1.30f,
    val sheen: Float = 0.0f,
    val sheenColorArgb: Long = 0xFFFFFFFFL,
    val emissiveColorArgb: Long = 0xFF000000L,
    val emissiveIntensity: Float = 0.0f,
    // Procedural Surface Pattern
    val proceduralTexture: Text3DProceduralTexture = Text3DProceduralTexture.NONE,
    val proceduralScale: Float = 1.0f,
    val proceduralContrast: Float = 1.0f,
    val proceduralColorAArgb: Long = 0xFFE2E8F0L,
    val proceduralColorBArgb: Long = 0xFF1E293BL,
    val useProceduralAlbedo: Boolean = false,
    val bumpStrength: Float = 0.45f,
    val roughnessStrength: Float = 1.0f,
    // Custom Phone Image Texture & Bump
    val customAlbedoUri: String? = null,
    val customBumpUri: String? = null,
    val uvTransform: Text3DUvTransform = Text3DUvTransform()
) {
    val isTranslucent: Boolean
        get() = opacity < 0.995f || transmission > 0.01f

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("renderMode", renderMode.name)
        put("matCapPreset", matCapPreset.name)
        put("baseColorArgb", baseColorArgb)
        put("metalness", metalness.toDouble())
        put("roughness", roughness.toDouble())
        put("clearcoat", clearcoat.toDouble())
        put("clearcoatRoughness", clearcoatRoughness.toDouble())
        put("opacity", opacity.toDouble())
        put("transmission", transmission.toDouble())
        put("ior", ior.toDouble())
        put("thickness", thickness.toDouble())
        put("envMapIntensity", envMapIntensity.toDouble())
        put("attenuationColorArgb", attenuationColorArgb)
        put("attenuationDistance", attenuationDistance.toDouble())
        put("iridescence", iridescence.toDouble())
        put("iridescenceIor", iridescenceIor.toDouble())
        put("sheen", sheen.toDouble())
        put("sheenColorArgb", sheenColorArgb)
        put("emissiveColorArgb", emissiveColorArgb)
        put("emissiveIntensity", emissiveIntensity.toDouble())
        put("proceduralTexture", proceduralTexture.name)
        put("proceduralScale", proceduralScale.toDouble())
        put("proceduralContrast", proceduralContrast.toDouble())
        put("proceduralColorAArgb", proceduralColorAArgb)
        put("proceduralColorBArgb", proceduralColorBArgb)
        put("useProceduralAlbedo", useProceduralAlbedo)
        put("bumpStrength", bumpStrength.toDouble())
        put("roughnessStrength", roughnessStrength.toDouble())
        put("customAlbedoUri", customAlbedoUri ?: "")
        put("customBumpUri", customBumpUri ?: "")
        put("uvTransform", uvTransform.toJsonObject())
    }

    companion object {
        fun fromJsonObject(o: JSONObject?, fallback: Text3DZoneMaterial = Text3DZoneMaterial()): Text3DZoneMaterial {
            if (o == null) return fallback
            return Text3DZoneMaterial(
                renderMode = Text3DRenderMode.fromName(o.optString("renderMode", fallback.renderMode.name)),
                matCapPreset = Text3DMatCapPreset.fromName(o.optString("matCapPreset", fallback.matCapPreset.name)),
                baseColorArgb = o.optLong("baseColorArgb", fallback.baseColorArgb),
                metalness = o.optDouble("metalness", fallback.metalness.toDouble()).toFloat().coerceIn(0f, 1f),
                roughness = o.optDouble("roughness", fallback.roughness.toDouble()).toFloat().coerceIn(0.02f, 1f),
                clearcoat = o.optDouble("clearcoat", fallback.clearcoat.toDouble()).toFloat().coerceIn(0f, 1f),
                clearcoatRoughness = o.optDouble("clearcoatRoughness", fallback.clearcoatRoughness.toDouble()).toFloat().coerceIn(0.02f, 1f),
                opacity = o.optDouble("opacity", fallback.opacity.toDouble()).toFloat().coerceIn(0f, 1f),
                transmission = o.optDouble("transmission", fallback.transmission.toDouble()).toFloat().coerceIn(0f, 1f),
                ior = o.optDouble("ior", fallback.ior.toDouble()).toFloat().coerceIn(1.0f, 2.4f),
                thickness = o.optDouble("thickness", fallback.thickness.toDouble()).toFloat().coerceIn(0f, 5.0f),
                envMapIntensity = o.optDouble("envMapIntensity", fallback.envMapIntensity.toDouble()).toFloat().coerceIn(0.2f, 3.5f),
                attenuationColorArgb = o.optLong("attenuationColorArgb", fallback.attenuationColorArgb),
                attenuationDistance = o.optDouble("attenuationDistance", fallback.attenuationDistance.toDouble()).toFloat().coerceIn(0.05f, 10f),
                iridescence = o.optDouble("iridescence", fallback.iridescence.toDouble()).toFloat().coerceIn(0f, 1f),
                iridescenceIor = o.optDouble("iridescenceIor", fallback.iridescenceIor.toDouble()).toFloat().coerceIn(1.0f, 2.3f),
                sheen = o.optDouble("sheen", fallback.sheen.toDouble()).toFloat().coerceIn(0f, 1f),
                sheenColorArgb = o.optLong("sheenColorArgb", fallback.sheenColorArgb),
                emissiveColorArgb = o.optLong("emissiveColorArgb", fallback.emissiveColorArgb),
                emissiveIntensity = o.optDouble("emissiveIntensity", fallback.emissiveIntensity.toDouble()).toFloat().coerceIn(0f, 2.0f),
                proceduralTexture = Text3DProceduralTexture.fromName(o.optString("proceduralTexture", fallback.proceduralTexture.name)),
                proceduralScale = o.optDouble("proceduralScale", fallback.proceduralScale.toDouble()).toFloat().coerceIn(0.1f, 6.0f),
                proceduralContrast = o.optDouble("proceduralContrast", fallback.proceduralContrast.toDouble()).toFloat().coerceIn(0.2f, 3.0f),
                proceduralColorAArgb = o.optLong("proceduralColorAArgb", fallback.proceduralColorAArgb),
                proceduralColorBArgb = o.optLong("proceduralColorBArgb", fallback.proceduralColorBArgb),
                useProceduralAlbedo = o.optBoolean("useProceduralAlbedo", fallback.useProceduralAlbedo),
                bumpStrength = o.optDouble("bumpStrength", fallback.bumpStrength.toDouble()).toFloat().coerceIn(0f, 1.5f),
                roughnessStrength = o.optDouble("roughnessStrength", fallback.roughnessStrength.toDouble()).toFloat().coerceIn(0f, 2.0f),
                customAlbedoUri = o.optString("customAlbedoUri", "").takeIf { it.isNotBlank() },
                customBumpUri = o.optString("customBumpUri", "").takeIf { it.isNotBlank() },
                uvTransform = Text3DUvTransform.fromJsonObject(o.optJSONObject("uvTransform"))
            )
        }
    }
}

@Immutable
data class Bundled3DFontOption(
    val id: String,
    val label: String,
    @FontRes val fontResId: Int
)

val BUNDLED_3D_FONTS: List<Bundled3DFontOption> = listOf(
    Bundled3DFontOption("montserrat", "Montserrat", R.font.montserrat),
    Bundled3DFontOption("oswald", "Oswald", R.font.oswald),
    Bundled3DFontOption("space_grotesk", "Space Grotesk", R.font.space_grotesk),
    Bundled3DFontOption("playfair_display", "Playfair", R.font.playfair_display),
    Bundled3DFontOption("jetbrains_mono", "JetBrains", R.font.jetbrains_mono),
    Bundled3DFontOption("pacifico", "Pacifico", R.font.pacifico)
)

val TEXT3D_BASE_COLOR_SWATCHES: List<Long> = listOf(
    0xFFF100B1L, // Neon Magenta
    0xFFFF2E4CL, // Crimson Red
    0xFF00E5FFL, // Electric Cyan
    0xFF2563EBL, // Royal Blue
    0xFF22C55EL, // Neon Green
    0xFFFACC15L, // Solar Yellow
    0xFFFFC947L, // 24K Gold
    0xFFA3E635L, // Studio Lime
    0xFFA855F7L, // Electric Violet
    0xFFEFF4FAL, // Chrome Silver
    0xFFFFFFFFL, // Pure White
    0xFF141824L  // Obsidian
)

val TEXT3D_RIM_COLOR_SWATCHES: List<Long> = listOf(
    0xFF38BDF8L, // Cyan
    0xFFA3E635L, // Lime
    0xFFFF9E44L, // Sunset Amber
    0xFFF43F5EL, // Neon Magenta
    0xFFC084FCL, // Violet
    0xFFFFFFFFL  // Pure White
)

/**
 * Full serializable state for a 3D Text Studio composition.
 * Defaults are tuned for crisp, self-intersection-free geometry (< 4,000 triangles on ZENITH 3D)
 * and smooth 60fps performance on budget 3-4GB RAM Android phones.
 */
@Immutable
data class Text3DStudioState(
    // 1. Text & Font
    val text: String = "ZENITH\n3D",
    val fontId: String = "montserrat",
    val customFontPath: String? = null,
    val customFontName: String? = null,
    val letterSpacing: Float = 0.04f,
    val lineHeight: Float = 1.15f,
    val alignment: Text3DAlignment = Text3DAlignment.CENTER,
    // 2. Geometry (Safe low-poly bevel defaults: curveSegments=4, bevelSegments=3)
    val extrusionDepth: Float = 0.28f,
    val bevelEnabled: Boolean = true,
    val bevelThickness: Float = 0.024f,
    val bevelSize: Float = 0.014f,
    val bevelSegments: Int = 3,
    val curveSegments: Int = 4,
    val innerBevel: Text3DInnerBevelConfig = Text3DInnerBevelConfig(),
    val performanceMode: Text3DPerformanceMode = Text3DPerformanceMode.ECO,
    // 3. Material & Texture (Standard PBR/MatCap or Single-Pass Custom GLSL Shaders)
    val shaderMode: Text3DShaderMode = Text3DShaderMode.PBR,
    val shaderUniforms: Text3DCustomShaderUniforms = Text3DCustomShaderUniforms(),
    val materialPreset: Text3DMaterialPreset = Text3DMaterialPreset.METALLIC,
    val customColorEnabled: Boolean = false,
    val activeMaterialTarget: Text3DMaterialTarget = Text3DMaterialTarget.ALL,
    val isDualZoneMaterial: Boolean = false,
    val faceMaterial: Text3DZoneMaterial = Text3DZoneMaterial(),
    val bevelMaterial: Text3DZoneMaterial = Text3DZoneMaterial(),
    val customPresetName: String? = null,
    // 4. Lighting & Env (HDRI vs Solid Color Mode + Bloom + up to 4 Custom Lights)
    val lightingMode: Text3DLightingMode = Text3DLightingMode.HDRI,
    val solidLightColorArgb: Long = 0xFFFFFFFFL,
    val solidLightIntensity: Float = 1.6f,
    val bloomEnabled: Boolean = false,
    val bloomIntensity: Float = 0.70f,
    val envPreset: Text3DEnvPreset = Text3DEnvPreset.STUDIO_SOFTBOX,
    val envRotationDeg: Float = 24f,
    val envIntensityPct: Float = 135f,
    val keyLightIntensityPct: Float = 120f,
    val rimLightColorArgb: Long = 0xFF38BDF8L,
    val customLights: List<Text3DStudioLight> = Text3DStudioLight.defaultRig(),
    val selectedLightId: String = "light_1",
    val showLightGizmos: Boolean = false,
    // 5. Camera & Pose (Default upright pose (0, 0, 0))
    val rotXDeg: Float = 0f,
    val rotYDeg: Float = 0f,
    val rotZDeg: Float = 0f,
    val cameraZoom: Float = 1.0f,
    val cameraFovDeg: Float = 38f,
    val panXNorm: Float = 0f,
    val panYNorm: Float = 0f,
    val projection: Text3DProjection = Text3DProjection.PERSPECTIVE
) {
    /** Convenience accessors pointing to the currently targeted zone material. */
    val activeZoneMaterial: Text3DZoneMaterial
        get() = when (activeMaterialTarget) {
            Text3DMaterialTarget.SIDES_BEVEL -> bevelMaterial
            else -> faceMaterial
        }

    /** Convenience read-only mirror of face material for backward-compatible callers/tests. */
    val baseColorArgb: Long get() = faceMaterial.baseColorArgb
    val metalness: Float get() = faceMaterial.metalness
    val roughness: Float get() = faceMaterial.roughness
    val clearcoat: Float get() = faceMaterial.clearcoat
    val clearcoatRoughness: Float get() = faceMaterial.clearcoatRoughness
    val proceduralTexture: Text3DProceduralTexture get() = faceMaterial.proceduralTexture
    val customAlbedoUri: String? get() = faceMaterial.customAlbedoUri
    val customBumpUri: String? get() = faceMaterial.customBumpUri
    val textureScale: Float get() = faceMaterial.uvTransform.scale
    val bumpStrength: Float get() = faceMaterial.bumpStrength

    /** Effective material rendered on Group 1 (Sides & Bevel). */
    fun resolvedBevelMaterial(): Text3DZoneMaterial =
        if (isDualZoneMaterial) bevelMaterial else faceMaterial

    /** Updates the currently targeted material zone (ALL updates both Face and Bevel). */
    fun updateTargetedMaterial(transform: (Text3DZoneMaterial) -> Text3DZoneMaterial): Text3DStudioState {
        return when (activeMaterialTarget) {
            Text3DMaterialTarget.ALL -> {
                val updated = transform(faceMaterial)
                copy(
                    isDualZoneMaterial = false,
                    faceMaterial = updated,
                    bevelMaterial = updated
                )
            }
            Text3DMaterialTarget.FRONT_FACE -> {
                val nextFace = transform(faceMaterial)
                copy(
                    isDualZoneMaterial = true,
                    faceMaterial = nextFace
                )
            }
            Text3DMaterialTarget.SIDES_BEVEL -> {
                val baseBevel = if (isDualZoneMaterial) bevelMaterial else faceMaterial
                val nextBevel = transform(baseBevel)
                copy(
                    isDualZoneMaterial = true,
                    bevelMaterial = nextBevel
                )
            }
        }
    }

    fun applyMaterialPreset(preset: Text3DMaterialPreset): Text3DStudioState {
        val zoneMat = preset.toZoneMaterial()
        return updateTargetedMaterial { existing ->
            zoneMat.copy(
                renderMode = Text3DRenderMode.PBR,
                baseColorArgb = if (customColorEnabled) existing.baseColorArgb else zoneMat.baseColorArgb,
                customAlbedoUri = existing.customAlbedoUri,
                customBumpUri = existing.customBumpUri,
                uvTransform = existing.uvTransform
            )
        }.copy(
            materialPreset = preset,
            customPresetName = null
        )
    }

    fun applyMatCapPreset(preset: Text3DMatCapPreset): Text3DStudioState {
        return updateTargetedMaterial { existing ->
            existing.copy(
                renderMode = Text3DRenderMode.MATCAP,
                matCapPreset = preset,
                baseColorArgb = if (customColorEnabled) existing.baseColorArgb else 0xFFFFFFFFL,
                opacity = preset.defaultOpacity,
                transmission = 0f
            )
        }.copy(customPresetName = null)
    }

    fun selectedLightOrFirst(): Text3DStudioLight? =
        customLights.firstOrNull { it.id == selectedLightId } ?: customLights.firstOrNull()

    fun updateSelectedLight(transform: (Text3DStudioLight) -> Text3DStudioLight): Text3DStudioState {
        val targetId = selectedLightOrFirst()?.id ?: return this
        return copy(
            customLights = customLights.map { if (it.id == targetId) transform(it) else it }
        )
    }

    fun addCustomLight(): Text3DStudioState {
        if (customLights.size >= Text3DStudioLight.MAX_LIGHTS) return this
        val nextNum = (1..16).first { idx -> customLights.none { it.id == "light_$idx" } }
        val presets = listOf(
            Triple(-1.6f, 1.8f, 2.4f) to 0xFFFFFFFFL,
            Triple(1.8f, -0.8f, 1.8f) to 0xFF38BDF8L,
            Triple(0.0f, 2.2f, -1.6f) to 0xFFA3E635L,
            Triple(-1.8f, -1.5f, 1.5f) to 0xFFFF9E44L
        )
        val (coords, col) = presets[customLights.size % presets.size]
        val newLight = Text3DStudioLight(
            id = "light_$nextNum",
            name = "Light $nextNum",
            type = Text3DLightType.POINT,
            x = coords.first,
            y = coords.second,
            z = coords.third,
            intensityPct = 150f,
            colorArgb = col
        )
        return copy(
            customLights = customLights + newLight,
            selectedLightId = newLight.id
        )
    }

    fun removeSelectedLight(): Text3DStudioState {
        val targetId = selectedLightOrFirst()?.id ?: return this
        val remaining = customLights.filterNot { it.id == targetId }
        return copy(
            customLights = remaining,
            selectedLightId = remaining.firstOrNull()?.id ?: ""
        )
    }

    /**
     * 1-tap Chiseled Ridge geometry preset tailored to the active shader:
     * - Carved Diamond: sharp 2-segment faceted bevels + max safe bevel size/thickness.
     * - Liquid Chrome / PBR: smooth 5-segment sculpted bevel ridge + max safe bevel size/thickness.
     */
    fun applyChiseledRidgePreset(): Text3DStudioState {
        val targetBevelSegments = when (shaderMode) {
            Text3DShaderMode.CARVED_DIAMOND -> 2
            else -> 5
        }
        return copy(
            bevelEnabled = true,
            bevelSegments = targetBevelSegments,
            bevelSize = 0.035f,
            bevelThickness = 0.055f,
            extrusionDepth = maxOf(extrusionDepth, 0.34f)
        )
    }

    fun resetCameraPose(): Text3DStudioState = copy(
        rotXDeg = 0f,
        rotYDeg = 0f,
        rotZDeg = 0f,
        cameraZoom = 1.0f,
        cameraFovDeg = 38f,
        panXNorm = 0f,
        panYNorm = 0f,
        projection = Text3DProjection.PERSPECTIVE
    )

    fun toJsonString(): String {
        val o = JSONObject()
        o.put("version", 3)
        o.put("text", text)
        o.put("fontId", fontId)
        o.put("customFontPath", customFontPath ?: "")
        o.put("customFontName", customFontName ?: "")
        o.put("letterSpacing", letterSpacing.toDouble())
        o.put("lineHeight", lineHeight.toDouble())
        o.put("alignment", alignment.name)
        o.put("extrusionDepth", extrusionDepth.toDouble())
        o.put("bevelEnabled", bevelEnabled)
        o.put("bevelThickness", bevelThickness.toDouble())
        o.put("bevelSize", bevelSize.toDouble())
        o.put("bevelSegments", bevelSegments)
        o.put("curveSegments", curveSegments)
        o.put("innerBevel", innerBevel.toJsonObject())
        o.put("performanceMode", performanceMode.name)
        o.put("shaderMode", shaderMode.jsonKey)
        o.put("shaderUniforms", shaderUniforms.toJsonObject())
        o.put("materialPreset", materialPreset.name)
        o.put("customColorEnabled", customColorEnabled)
        o.put("activeMaterialTarget", activeMaterialTarget.name)
        o.put("isDualZoneMaterial", isDualZoneMaterial)
        o.put("faceMaterial", faceMaterial.toJsonObject())
        o.put("bevelMaterial", bevelMaterial.toJsonObject())
        o.put("customPresetName", customPresetName ?: "")
        o.put("baseColorArgb", faceMaterial.baseColorArgb)
        o.put("metalness", faceMaterial.metalness.toDouble())
        o.put("roughness", faceMaterial.roughness.toDouble())
        o.put("clearcoat", faceMaterial.clearcoat.toDouble())
        o.put("clearcoatRoughness", faceMaterial.clearcoatRoughness.toDouble())
        o.put("proceduralTexture", faceMaterial.proceduralTexture.name)
        o.put("customAlbedoUri", faceMaterial.customAlbedoUri ?: "")
        o.put("customBumpUri", faceMaterial.customBumpUri ?: "")
        o.put("textureScale", faceMaterial.uvTransform.scale.toDouble())
        o.put("bumpStrength", faceMaterial.bumpStrength.toDouble())
        o.put("imageTextureUV", faceMaterial.uvTransform.toJsonObject())
        o.put("lightingMode", lightingMode.name)
        o.put("solidLightColorArgb", solidLightColorArgb)
        o.put("solidLightIntensity", solidLightIntensity.toDouble())
        o.put("bloomEnabled", bloomEnabled)
        o.put("bloomIntensity", bloomIntensity.toDouble())
        o.put("envPreset", envPreset.name)
        o.put("envRotationDeg", envRotationDeg.toDouble())
        o.put("envIntensityPct", envIntensityPct.toDouble())
        o.put("keyLightIntensityPct", keyLightIntensityPct.toDouble())
        o.put("rimLightColorArgb", rimLightColorArgb)
        val lightsArr = JSONArray()
        customLights.take(Text3DStudioLight.MAX_LIGHTS).forEach { lightsArr.put(it.toJsonObject()) }
        o.put("customLights", lightsArr)
        o.put("selectedLightId", selectedLightId)
        o.put("showLightGizmos", showLightGizmos)
        o.put("rotXDeg", rotXDeg.toDouble())
        o.put("rotYDeg", rotYDeg.toDouble())
        o.put("rotZDeg", rotZDeg.toDouble())
        o.put("cameraZoom", cameraZoom.toDouble())
        o.put("cameraFovDeg", cameraFovDeg.toDouble())
        o.put("panXNorm", panXNorm.toDouble())
        o.put("panYNorm", panYNorm.toDouble())
        o.put("projection", projection.name)
        return o.toString()
    }

    companion object {
        fun fromJsonString(raw: String?): Text3DStudioState {
            if (raw.isNullOrBlank()) return Text3DStudioState()
            return runCatching {
                val o = JSONObject(raw)
                val defaults = Text3DStudioState()
                val legacyFace = Text3DZoneMaterial(
                    baseColorArgb = o.optLong("baseColorArgb", defaults.faceMaterial.baseColorArgb),
                    metalness = o.optDouble("metalness", defaults.faceMaterial.metalness.toDouble()).toFloat().coerceIn(0f, 1f),
                    roughness = o.optDouble("roughness", defaults.faceMaterial.roughness.toDouble()).toFloat().coerceIn(0.02f, 1f),
                    clearcoat = o.optDouble("clearcoat", defaults.faceMaterial.clearcoat.toDouble()).toFloat().coerceIn(0f, 1f),
                    clearcoatRoughness = o.optDouble("clearcoatRoughness", defaults.faceMaterial.clearcoatRoughness.toDouble()).toFloat().coerceIn(0.02f, 1f),
                    proceduralTexture = Text3DProceduralTexture.fromName(o.optString("proceduralTexture", defaults.faceMaterial.proceduralTexture.name)),
                    bumpStrength = o.optDouble("bumpStrength", defaults.faceMaterial.bumpStrength.toDouble()).toFloat().coerceIn(0f, 1.5f),
                    customAlbedoUri = o.optString("customAlbedoUri", "").takeIf { it.isNotBlank() },
                    customBumpUri = o.optString("customBumpUri", "").takeIf { it.isNotBlank() },
                    uvTransform = o.optJSONObject("imageTextureUV")?.let { Text3DUvTransform.fromJsonObject(it) }
                        ?: Text3DUvTransform(scale = o.optDouble("textureScale", 1.0).toFloat().coerceIn(0.1f, 5.0f))
                )
                val faceMat = if (o.has("faceMaterial")) {
                    Text3DZoneMaterial.fromJsonObject(o.optJSONObject("faceMaterial"), legacyFace)
                } else legacyFace
                val isDual = o.optBoolean("isDualZoneMaterial", false)
                val bevelMat = if (o.has("bevelMaterial")) {
                    Text3DZoneMaterial.fromJsonObject(o.optJSONObject("bevelMaterial"), faceMat)
                } else faceMat

                val parsedLights = if (o.has("customLights")) {
                    val arr = o.optJSONArray("customLights")
                    if (arr != null) {
                        val list = ArrayList<Text3DStudioLight>(minOf(arr.length(), Text3DStudioLight.MAX_LIGHTS))
                        for (i in 0 until minOf(arr.length(), Text3DStudioLight.MAX_LIGHTS)) {
                            arr.optJSONObject(i)?.let { list.add(Text3DStudioLight.fromJsonObject(it, i)) }
                        }
                        list
                    } else Text3DStudioLight.defaultRig()
                } else {
                    Text3DStudioLight.defaultRig()
                }

                Text3DStudioState(
                    text = o.optString("text", defaults.text),
                    fontId = o.optString("fontId", defaults.fontId).ifBlank { defaults.fontId },
                    customFontPath = o.optString("customFontPath", "").takeIf { it.isNotBlank() },
                    customFontName = o.optString("customFontName", "").takeIf { it.isNotBlank() },
                    letterSpacing = o.optDouble("letterSpacing", defaults.letterSpacing.toDouble()).toFloat().coerceIn(-0.12f, 0.50f),
                    lineHeight = o.optDouble("lineHeight", defaults.lineHeight.toDouble()).toFloat().coerceIn(0.75f, 2.2f),
                    alignment = Text3DAlignment.fromName(o.optString("alignment", defaults.alignment.name)),
                    extrusionDepth = o.optDouble("extrusionDepth", defaults.extrusionDepth.toDouble()).toFloat().coerceIn(0.02f, 1.40f),
                    bevelEnabled = o.optBoolean("bevelEnabled", defaults.bevelEnabled),
                    bevelThickness = o.optDouble("bevelThickness", defaults.bevelThickness.toDouble()).toFloat().coerceIn(0f, 0.12f),
                    bevelSize = o.optDouble("bevelSize", defaults.bevelSize.toDouble()).toFloat().coerceIn(0f, 0.08f),
                    bevelSegments = o.optInt("bevelSegments", defaults.bevelSegments).coerceIn(1, 6),
                    curveSegments = o.optInt("curveSegments", defaults.curveSegments).coerceIn(3, 10),
                    innerBevel = Text3DInnerBevelConfig.fromJsonObject(o.optJSONObject("innerBevel")),
                    performanceMode = Text3DPerformanceMode.fromName(o.optString("performanceMode", defaults.performanceMode.name)),
                    shaderMode = Text3DShaderMode.fromName(o.optString("shaderMode", defaults.shaderMode.jsonKey)),
                    shaderUniforms = Text3DCustomShaderUniforms.fromJsonObject(o.optJSONObject("shaderUniforms")),
                    materialPreset = Text3DMaterialPreset.fromName(o.optString("materialPreset", defaults.materialPreset.name)),
                    customColorEnabled = o.optBoolean("customColorEnabled", defaults.customColorEnabled),
                    activeMaterialTarget = Text3DMaterialTarget.fromName(o.optString("activeMaterialTarget", defaults.activeMaterialTarget.name)),
                    isDualZoneMaterial = isDual,
                    faceMaterial = faceMat,
                    bevelMaterial = bevelMat,
                    customPresetName = o.optString("customPresetName", "").takeIf { it.isNotBlank() },
                    lightingMode = Text3DLightingMode.fromName(o.optString("lightingMode", defaults.lightingMode.name)),
                    solidLightColorArgb = o.optLong("solidLightColorArgb", defaults.solidLightColorArgb),
                    solidLightIntensity = o.optDouble("solidLightIntensity", defaults.solidLightIntensity.toDouble()).toFloat().coerceIn(0.2f, 3.5f),
                    bloomEnabled = o.optBoolean("bloomEnabled", defaults.bloomEnabled),
                    bloomIntensity = o.optDouble("bloomIntensity", defaults.bloomIntensity.toDouble()).toFloat().coerceIn(0f, 3.0f),
                    envPreset = Text3DEnvPreset.fromName(o.optString("envPreset", defaults.envPreset.name)),
                    envRotationDeg = o.optDouble("envRotationDeg", defaults.envRotationDeg.toDouble()).toFloat().coerceIn(0f, 360f),
                    envIntensityPct = o.optDouble("envIntensityPct", defaults.envIntensityPct.toDouble()).toFloat().coerceIn(0f, 300f),
                    keyLightIntensityPct = o.optDouble("keyLightIntensityPct", defaults.keyLightIntensityPct.toDouble()).toFloat().coerceIn(0f, 300f),
                    rimLightColorArgb = o.optLong("rimLightColorArgb", defaults.rimLightColorArgb),
                    customLights = parsedLights,
                    selectedLightId = o.optString("selectedLightId", parsedLights.firstOrNull()?.id ?: ""),
                    showLightGizmos = o.optBoolean("showLightGizmos", false),
                    rotXDeg = o.optDouble("rotXDeg", defaults.rotXDeg.toDouble()).toFloat().coerceIn(-180f, 180f),
                    rotYDeg = o.optDouble("rotYDeg", defaults.rotYDeg.toDouble()).toFloat().coerceIn(-180f, 180f),
                    rotZDeg = o.optDouble("rotZDeg", defaults.rotZDeg.toDouble()).toFloat().coerceIn(-180f, 180f),
                    cameraZoom = o.optDouble("cameraZoom", defaults.cameraZoom.toDouble()).toFloat().coerceIn(0.30f, 3.5f),
                    cameraFovDeg = o.optDouble("cameraFovDeg", defaults.cameraFovDeg.toDouble()).toFloat().coerceIn(18f, 75f),
                    panXNorm = o.optDouble("panXNorm", defaults.panXNorm.toDouble()).toFloat().coerceIn(-0.85f, 0.85f),
                    panYNorm = o.optDouble("panYNorm", defaults.panYNorm.toDouble()).toFloat().coerceIn(-0.85f, 0.85f),
                    projection = Text3DProjection.fromName(o.optString("projection", defaults.projection.name))
                )
            }.getOrDefault(Text3DStudioState())
        }
    }
}
