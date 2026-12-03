package com.zenith.studio.customfx

import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer
import java.util.concurrent.atomic.AtomicLong

/**
 * Deterministic state for `+ Import FX` validation & registration.
 */
sealed interface FxImportState {
    data object Idle : FxImportState
    data class Validating(val fileName: String) : FxImportState
    data class Imported(val effectIds: List<String>, val message: String) : FxImportState
    data class Invalid(val reason: String) : FxImportState
}

/**
 * Centralized FX & `[PRO]` Custom Shader cache invalidation coordinator.
 *
 * Ensures that adding, toggling, reordering, deleting, or tweaking any `[PRO]` Custom FX
 * immediately busts `GlslUniformInjectorBridge`, `LayerBitmapCacheManager`, and `CanvasRenderer`
 * caches so effects render visibly on the very first frame without needing to resize the layer.
 */
object FxCacheInvalidator {

    private val fxCacheEpoch = AtomicLong(1L)

    fun currentEpoch(): Long = fxCacheEpoch.get()

    /**
     * Computes a deterministic content-addressed hash for a layer's complete FX stack,
     * including every `[PRO]` custom shader's `id`, `typeId`, `enabled`, `intensity`,
     * `blendMode`, sorted `params`, and active shader source hash.
     */
    fun computeFxStackSignature(fxStack: List<FxEffectInstance>): Int {
        if (fxStack.isEmpty()) return 0
        var h = 17
        for (fx in fxStack) {
            h = 31 * h + fx.id.hashCode()
            h = 31 * h + fx.typeId.hashCode()
            h = 31 * h + if (fx.enabled) 1 else 0
            h = 31 * h + fx.intensity.toBits()
            h = 31 * h + fx.secondaryParam.toBits()
            h = 31 * h + fx.tertiaryParam.toBits()
            h = 31 * h + fx.blendMode.ordinal
            h = 31 * h + fx.accentColorArgb.hashCode()
            if (fx.params.isNotEmpty()) {
                val sortedKeys = fx.params.keys.sorted()
                for (k in sortedKeys) {
                    h = 31 * h + k.hashCode()
                    h = 31 * h + (fx.params[k] ?: 0f).toBits()
                }
            }
            val manifest = CustomEffectRegistry.getManifest(fx.typeId)
            if (manifest != null) {
                h = 31 * h + manifest.rawFragmentShader.hashCode()
            }
        }
        return h
    }

    /**
     * Returns true when [layer] has at least one enabled `[PRO]` or user-imported custom FX.
     */
    fun hasActiveCustomFx(layer: LayerModel): Boolean {
        return layer.fxStack.any { fx ->
            fx.enabled && fx.intensity > 0.001f && CustomEffectRegistry.isCustomEffect(fx.typeId)
        }
    }

    /**
     * Immediately invalidates per-layer bitmap caches, custom shader frame caches, and artboard
     * composite caches so newly added/edited `[PRO]` effects render on the very next draw frame.
     */
    fun invalidateForLayer(layerId: String?, effectTypeId: String? = null) {
        fxCacheEpoch.incrementAndGet()
        if (!effectTypeId.isNullOrBlank()) {
            GlslUniformInjectorBridge.invalidateEffectFrames(effectTypeId)
        }
        if (!layerId.isNullOrBlank()) {
            LayerBitmapCacheManager.invalidateLayer(layerId)
        } else {
            LayerBitmapCacheManager.clearAllCaches()
        }
        CanvasRenderer.clearArtboardCompositeCache()
    }

    /**
     * Validates a candidate imported FX string (`.xml`, `.json`, or raw `.glsl`) before persisting.
     */
    fun validateImportedFxText(rawText: String, fileName: String = "custom_fx"): FxImportState {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return FxImportState.Invalid("Imported FX file '$fileName' is empty.")
        }
        val looksXml = trimmed.startsWith("<") && trimmed.contains("shader", ignoreCase = true)
        val looksJson = trimmed.startsWith("{") || trimmed.startsWith("[")
        val looksGlsl = trimmed.contains("void main") && (trimmed.contains("gl_FragColor") || trimmed.contains("fragColor"))
        if (!looksXml && !looksJson && !looksGlsl) {
            return FxImportState.Invalid("Unsupported FX format in '$fileName'. Expected .xml, .json, or GLSL fragment shader.")
        }
        if (looksGlsl && !looksXml && !looksJson) {
            val probeManifest = CustomEffectManifest(
                id = "zenith.custom.probe",
                name = fileName,
                desc = "Validation probe",
                rawFragmentShader = trimmed
            )
            val sandbox = GlslUniformInjectorBridge.validateShaderSandbox(probeManifest)
            if (!sandbox.isValid) {
                return FxImportState.Invalid(sandbox.errorLog.ifBlank { "GLSL shader validation failed." })
            }
        }
        return FxImportState.Validating(fileName)
    }
}
