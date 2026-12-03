package com.zenith.studio.customfx

import androidx.compose.runtime.Immutable
import com.zenith.studio.data.models.FxCatalogItem
import com.zenith.studio.data.models.FxCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class SelectorChoice(
    val value: Int,
    val label: String
)

/**
 * Declarative Parameter Schema covering all 6 Gold Motion / Alight Motion `<params>` child tags:
 * `<texture>`, `<spinner>`, `<switch>`, `<color>`, `<selector>`, and `<section>`.
 */
@Immutable
sealed interface CustomParamSpec {

    @Immutable
    data class Texture(
        val id: String = "inputImg",
        val srcType: String = "content"
    ) : CustomParamSpec

    @Immutable
    data class Spinner(
        val id: String,
        val label: String,
        val default: Float = 1.0f,
        val min: Float = 0.0f,
        val max: Float = 1.0f,
        val step: Float = 0.01f,
        val unitSuffix: String = ""
    ) : CustomParamSpec

    @Immutable
    data class Switch(
        val id: String,
        val label: String,
        val default: Boolean = false
    ) : CustomParamSpec

    @Immutable
    data class Color(
        val id: String,
        val label: String,
        val defaultHex: String = "#FF00E676",
        val defaultRgba: FloatArray = parseHexToRgbaNormalized(defaultHex)
    ) : CustomParamSpec {
        val defaultColorArgb: Long
            get() = parseHexToArgbLong(defaultHex)

        val defaultOpacityPct: Float
            get() = (defaultRgba.getOrElse(3) { 1f } * 100f).coerceIn(0f, 100f)

        fun keyR(): String = "${id}_r"
        fun keyG(): String = "${id}_g"
        fun keyB(): String = "${id}_b"
        fun keyA(): String = "${id}_a"
        fun keyH(): String = "${id}_h"
        fun keyS(): String = "${id}_s"
        fun keyV(): String = "${id}_v"

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Color) return false
            return id == other.id &&
                label == other.label &&
                defaultHex == other.defaultHex &&
                defaultRgba.contentEquals(other.defaultRgba)
        }

        override fun hashCode(): Int {
            var result = id.hashCode()
            result = 31 * result + label.hashCode()
            result = 31 * result + defaultHex.hashCode()
            result = 31 * result + defaultRgba.contentHashCode()
            return result
        }
    }

    @Immutable
    data class Selector(
        val id: String,
        val label: String,
        val defaultInt: Int = 0,
        val choices: List<SelectorChoice> = emptyList(),
        val style: String = "dropdown"
    ) : CustomParamSpec

    @Immutable
    data class Section(
        val text: String
    ) : CustomParamSpec
}

typealias TextureParam = CustomParamSpec.Texture
typealias SpinnerParam = CustomParamSpec.Spinner
typealias SwitchParam = CustomParamSpec.Switch
typealias ColorParam = CustomParamSpec.Color
typealias SelectorParam = CustomParamSpec.Selector
typealias SectionHeader = CustomParamSpec.Section

/**
 * Complete Declarative Custom Effect Manifest parsed from `.xml`, `.json`, or `.fxpack` / `.zip`.
 */
@Immutable
data class CustomEffectManifest(
    val id: String,
    val name: String,
    val desc: String,
    val category: String = "Custom FX",
    val thumb: String = "",
    val tags: List<String> = emptyList(),
    val experimental: Boolean = false,
    val shaderType: String = "fragment",
    val shaderPrecision: String = "high",
    val params: List<CustomParamSpec> = emptyList(),
    val rawFragmentShader: String,
    val isBuiltInPro: Boolean = false,
    val sourceFilePath: String? = null
) {
    val shortId: String
        get() = id
            .removePrefix("zenith.custom.")
            .removePrefix("gm.custom.")
            .removePrefix("am.custom.")
            .removePrefix("godmotion.custom.")
            .removePrefix("goldmotion.custom.")
            .removePrefix("custom.")

    fun toFxCatalogItem(): FxCatalogItem {
        val mixParam = params.filterIsInstance<CustomParamSpec.Spinner>()
            .firstOrNull { it.id == "mixAmt" }
        val cleanCategory = category.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { "Custom FX" }
        return FxCatalogItem(
            typeId = id,
            title = CustomEffectRegistry.sanitizeBrandingText(name.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { id }),
            subtitle = CustomEffectRegistry.sanitizeBrandingText(cleanCategory),
            category = FxCategory.CUSTOM_FX,
            defaultIntensity = mixParam?.default?.coerceIn(0f, 1f) ?: 1.0f,
            minVal = 0f,
            maxVal = 1f
        )
    }

    fun buildDefaultParamsMap(): Map<String, Float> {
        val map = LinkedHashMap<String, Float>()
        for (param in params) {
            when (param) {
                is CustomParamSpec.Spinner -> {
                    map[param.id] = param.default.coerceIn(param.min, param.max)
                }
                is CustomParamSpec.Switch -> {
                    map[param.id] = if (param.default) 1f else 0f
                }
                is CustomParamSpec.Selector -> {
                    map[param.id] = param.defaultInt.toFloat()
                }
                is CustomParamSpec.Color -> {
                    val rgba = param.defaultRgba
                    val r255 = (rgba.getOrElse(0) { 1f } * 255f).coerceIn(0f, 255f)
                    val g255 = (rgba.getOrElse(1) { 1f } * 255f).coerceIn(0f, 255f)
                    val b255 = (rgba.getOrElse(2) { 1f } * 255f).coerceIn(0f, 255f)
                    val aPct = (rgba.getOrElse(3) { 1f } * 100f).coerceIn(0f, 100f)
                    val hsv = rgbToHsvPure(r255.toInt(), g255.toInt(), b255.toInt())
                    map[param.keyR()] = r255
                    map[param.keyG()] = g255
                    map[param.keyB()] = b255
                    map[param.keyA()] = aPct
                    map[param.keyH()] = hsv[0]
                    map[param.keyS()] = hsv[1]
                    map[param.keyV()] = hsv[2]
                }
                is CustomParamSpec.Texture,
                is CustomParamSpec.Section -> Unit
            }
        }
        return map
    }
}

private fun rgbToHsvPure(rInt: Int, gInt: Int, bInt: Int): FloatArray {
    val r = rInt.coerceIn(0, 255) / 255f
    val g = gInt.coerceIn(0, 255) / 255f
    val b = bInt.coerceIn(0, 255) / 255f
    val maxCh = maxOf(r, g, b)
    val minCh = minOf(r, g, b)
    val delta = maxCh - minCh
    val h = when {
        delta <= 1e-6f -> 0f
        maxCh == r -> 60f * (((g - b) / delta) % 6f)
        maxCh == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val s = if (maxCh <= 1e-6f) 0f else (delta / maxCh)
    return floatArrayOf(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), maxCh.coerceIn(0f, 1f))
}

@Immutable
data class ShaderValidationResult(
    val isValid: Boolean,
    val synthesizedGlsl: String,
    val errorLog: String = "",
    val errorLineNumber: Int? = null,
    val offendingLineText: String? = null
)

@Immutable
data class ShaderDiagnosticReport(
    val effectId: String,
    val effectName: String,
    val errorLog: String,
    val errorLineNumber: Int?,
    val offendingLineText: String?,
    val synthesizedGlsl: String
)

/**
 * Parses an 8-digit `#AARRGGBB` (or 6-digit `#RRGGBB`) hex string into normalized
 * `FloatArray(4)` `[r, g, b, a]` in `[0.0, 1.0]`.
 */
fun parseHexToRgbaNormalized(hex: String): FloatArray {
    val clean = hex.trim().removePrefix("#").uppercase(Locale.US)
    return try {
        when (clean.length) {
            8 -> {
                val a = clean.substring(0, 2).toInt(16) / 255f
                val r = clean.substring(2, 4).toInt(16) / 255f
                val g = clean.substring(4, 6).toInt(16) / 255f
                val b = clean.substring(6, 8).toInt(16) / 255f
                floatArrayOf(
                    r.coerceIn(0f, 1f),
                    g.coerceIn(0f, 1f),
                    b.coerceIn(0f, 1f),
                    a.coerceIn(0f, 1f)
                )
            }
            6 -> {
                val r = clean.substring(0, 2).toInt(16) / 255f
                val g = clean.substring(2, 4).toInt(16) / 255f
                val b = clean.substring(4, 6).toInt(16) / 255f
                floatArrayOf(
                    r.coerceIn(0f, 1f),
                    g.coerceIn(0f, 1f),
                    b.coerceIn(0f, 1f),
                    1.0f
                )
            }
            else -> floatArrayOf(0.043f, 0.106f, 0.227f, 1.0f)
        }
    } catch (_: Throwable) {
        floatArrayOf(0.043f, 0.106f, 0.227f, 1.0f)
    }
}

fun parseHexToArgbLong(hex: String): Long {
    val rgba = parseHexToRgbaNormalized(hex)
    val a = (rgba[3] * 255f).toInt().coerceIn(0, 255).toLong()
    val r = (rgba[0] * 255f).toInt().coerceIn(0, 255).toLong()
    val g = (rgba[1] * 255f).toInt().coerceIn(0, 255).toLong()
    val b = (rgba[2] * 255f).toInt().coerceIn(0, 255).toLong()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

/**
 * Central in-memory and persistent registry for Built-in `[PRO]` Custom Effects and
 * user-imported `.xml`, `.json`, and `.fxpack` / `.zip` effects.
 */
object CustomEffectRegistry {

    private val byId = ConcurrentHashMap<String, CustomEffectManifest>()
    private val byAlias = ConcurrentHashMap<String, String>()

    private val _manifestsFlow = MutableStateFlow<List<CustomEffectManifest>>(emptyList())
    val manifestsFlow: StateFlow<List<CustomEffectManifest>> = _manifestsFlow.asStateFlow()

    private val _diagnosticErrorFlow = MutableStateFlow<ShaderDiagnosticReport?>(null)
    val diagnosticErrorFlow: StateFlow<ShaderDiagnosticReport?> = _diagnosticErrorFlow.asStateFlow()

    init {
        registerBatch(BuiltInProFxPack.ALL_PRO_MANIFESTS)
    }

    fun sanitizeBrandingText(raw: String): String {
        if (raw.isBlank()) return raw
        return raw
            .replace(Regex("(?i)GOLD\\s*MOTION\\s*-\\s*RADIAL\\s*STREAK"), "ZENITH FX - HYPER RADIAL STREAK")
            .replace(Regex("(?i)GOD\\s*MOTION\\s*-\\s*RADIAL\\s*STREAK"), "ZENITH FX - HYPER RADIAL STREAK")
            .replace(Regex("(?i)GOLD\\s*MOTION\\s*-\\s*"), "ZENITH FX - ")
            .replace(Regex("(?i)GOD\\s*MOTION\\s*-\\s*"), "ZENITH FX - ")
            .replace(Regex("(?i)Gold\\s*Motion"), "Zenith Studio")
            .replace(Regex("(?i)God\\s*Motion"), "Zenith Studio")
            .replace(Regex("(?i)Alight\\s*Motion"), "Zenith Studio")
    }

    private fun sanitizeManifest(m: CustomEffectManifest): CustomEffectManifest {
        return m.copy(
            name = sanitizeBrandingText(m.name),
            desc = sanitizeBrandingText(m.desc),
            category = sanitizeBrandingText(m.category),
            params = m.params.map { p ->
                when (p) {
                    is CustomParamSpec.Section -> p.copy(text = sanitizeBrandingText(p.text))
                    else -> p
                }
            }
        )
    }

    private fun registerAliases(manifest: CustomEffectManifest) {
        byId[manifest.id] = manifest
        byAlias[manifest.id] = manifest.id
        byAlias[manifest.shortId] = manifest.id
        byAlias["gm.custom.${manifest.shortId}"] = manifest.id
        byAlias["am.custom.${manifest.shortId}"] = manifest.id
        byAlias["zenith.custom.${manifest.shortId}"] = manifest.id
        byAlias["godmotion.custom.${manifest.shortId}"] = manifest.id
        byAlias["goldmotion.custom.${manifest.shortId}"] = manifest.id
    }

    @Synchronized
    fun register(manifest: CustomEffectManifest) {
        registerAliases(sanitizeManifest(manifest))
        refreshSnapshots()
    }

    @Synchronized
    fun registerBatch(manifests: List<CustomEffectManifest>) {
        for (m in manifests) {
            registerAliases(sanitizeManifest(m))
        }
        refreshSnapshots()
    }

    fun getManifest(idOrAlias: String): CustomEffectManifest? {
        byId[idOrAlias]?.let { return it }
        val canonical = byAlias[idOrAlias]
            ?: byAlias[
                idOrAlias
                    .removePrefix("zenith.custom.")
                    .removePrefix("gm.custom.")
                    .removePrefix("am.custom.")
                    .removePrefix("godmotion.custom.")
                    .removePrefix("goldmotion.custom.")
            ]
            ?: return null
        return byId[canonical]
    }

    fun isCustomEffect(typeId: String): Boolean {
        return getManifest(typeId) != null
    }

    fun allManifests(): List<CustomEffectManifest> {
        return _manifestsFlow.value
    }

    fun allCatalogItems(): List<FxCatalogItem> {
        return _manifestsFlow.value.map { it.toFxCatalogItem() }
    }

    fun reportShaderDiagnostic(report: ShaderDiagnosticReport?) {
        _diagnosticErrorFlow.value = report
    }

    fun clearShaderDiagnostic() {
        _diagnosticErrorFlow.value = null
    }

    private fun refreshSnapshots() {
        val sorted = byId.values.sortedWith(
            compareByDescending<CustomEffectManifest> { it.isBuiltInPro }
                .thenBy { it.name.lowercase(Locale.US) }
        )
        _manifestsFlow.value = sorted
    }
}
