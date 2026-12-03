package com.zenith.studio.effects.gpu

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.opengl.EGL14
import android.opengl.GLES30
import android.os.Build
import com.zenith.studio.engine.DeviceTier
import com.zenith.studio.engine.DeviceTierProfiler
import com.zenith.studio.engine.DirtyReason
import com.zenith.studio.engine.InteractionGesture
import com.zenith.studio.engine.RenderPipelineController
import com.zenith.studio.engine.SettleRefineScheduler
import com.zenith.studio.engine.TierBudgetConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Target rendering backend chosen during hardware capability probing and crash-latch validation.
 */
enum class GraphicsBackendKind(val label: String) {
    GLES30_TBDR("GLES 3.0"),
    AGSL_RENDER_EFFECT("AGSL"),
    CANVAS_CPU_SAFE("Safe 2D")
}

/**
 * Hardware capability tier calibrated for mobile TBDR GPUs (Arm Mali / Qualcomm Adreno).
 */
enum class GpuHardwareTier(
    val label: String,
    val vramBudgetBytes: Long,
    val defaultScrubScale: Float,
    val maxWorkingTextureDim: Int
) {
    FAST(
        label = "Fast",
        vramBudgetBytes = 256L * 1024L * 1024L,
        defaultScrubScale = 0.5f,
        maxWorkingTextureDim = 4096
    ),
    GOOD(
        label = "Good",
        vramBudgetBytes = 128L * 1024L * 1024L,
        defaultScrubScale = 0.5f,
        maxWorkingTextureDim = 2048
    ),
    BASIC(
        label = "Basic",
        vramBudgetBytes = 64L * 1024L * 1024L,
        defaultScrubScale = 0.25f,
        maxWorkingTextureDim = 1536
    );

    companion object {
        fun fromDeviceTier(tier: DeviceTier): GpuHardwareTier = when (tier) {
            DeviceTier.LOW -> BASIC
            DeviceTier.MID -> GOOD
            DeviceTier.HIGH -> FAST
        }
    }
}

/**
 * User-selectable viewport preview resolution override.
 * Exports ALWAYS ignore this and force `1.0f` full precision.
 */
enum class PreviewQualityMode(val label: String, val fixedScale: Float?) {
    AUTO("Auto", null),
    FULL("Full 1x", 1.0f),
    HALF("Half 0.5x", 0.5f),
    QUARTER("Quarter 0.25x", 0.25f)
}

/**
 * State machine for the GPU backend lifecycle, including automatic crash-recovery latching.
 */
sealed interface GraphicsBackendState {
    data object Initializing : GraphicsBackendState

    data class Ready(
        val backend: GraphicsBackendKind,
        val tier: GpuHardwareTier,
        val gpuRenderer: String,
        val maxTextureSize: Int,
        val hasHalfFloat: Boolean,
        val vramBudgetBytes: Long,
        val shadersWarmedUp: Boolean = false
    ) : GraphicsBackendState

    data object ContextLost : GraphicsBackendState

    data class FallbackLatched(val reason: String) : GraphicsBackendState
}

/**
 * Interactive Level-of-Detail (LoD) state machine for pointer/slider scrubbing.
 */
sealed interface InteractionLodState {
    val scale: Float

    data class IdleFull(override val scale: Float = 1.0f) : InteractionLodState
    data class Scrubbing(override val scale: Float = 0.5f) : InteractionLodState
    data class Refining(override val scale: Float = 1.0f) : InteractionLodState
}

/**
 * Centralized GPU Hardware Tiering, Crash-Recovery Latch, Async Shader Warmup,
 * and Interactive LoD Controller.
 *
 * Crash-Recovery Protocol:
 * 1. Before touching EGL/GLES, [initialize] checks SharedPreferences for an uncleared `gpu_init_in_progress` flag.
 * 2. If set (a previous launch crashed inside a broken mobile GPU driver), it immediately boots into
 *    [GraphicsBackendState.FallbackLatched] so the app never enters a boot crash loop.
 * 3. Otherwise it sets the latch synchronously (`commit()`), probes hardware capabilities, and clears
 *    the latch via [markFirstFrameSucceeded] after the first frame completes.
 */
object GraphicsBackendController {

    private const val PREFS_NAME = "zenith_gpu_backend_latch_prefs"
    private const val KEY_INIT_IN_PROGRESS = "gpu_init_in_progress"
    private const val KEY_LAST_FAIL_REASON = "gpu_last_fail_reason"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var prefs: SharedPreferences? = null

    private val _backendState = MutableStateFlow<GraphicsBackendState>(GraphicsBackendState.Initializing)
    val backendState: StateFlow<GraphicsBackendState> = _backendState.asStateFlow()

    private val _lodState = MutableStateFlow<InteractionLodState>(InteractionLodState.IdleFull(1.0f))
    val lodState: StateFlow<InteractionLodState> = _lodState.asStateFlow()

    private val _previewQualityMode = MutableStateFlow(PreviewQualityMode.AUTO)
    val previewQualityMode: StateFlow<PreviewQualityMode> = _previewQualityMode.asStateFlow()

    private val _isExportInProgress = MutableStateFlow(false)
    val isExportInProgress: StateFlow<Boolean> = _isExportInProgress.asStateFlow()

    @Volatile
    private var initialized = false

    private val budgetListener: (TierBudgetConfig) -> Unit = { budget ->
        com.zenith.studio.effects.memory.TexturePool.configureVramBudgetBytes(budget.vramBudgetBytes)
        val cur = _backendState.value
        if (cur is GraphicsBackendState.Ready) {
            val mappedTier = GpuHardwareTier.fromDeviceTier(budget.tier)
            _backendState.value = cur.copy(
                tier = mappedTier,
                vramBudgetBytes = budget.vramBudgetBytes
            )
        }
    }

    init {
        DeviceTierProfiler.addBudgetChangeListener(budgetListener)
    }

    fun initialize(context: Context, forceRetry: Boolean = false) {
        if (initialized && !forceRetry) return
        val appCtx = context.applicationContext
        val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp

        if (forceRetry) {
            sp.edit()
                .putBoolean(KEY_INIT_IN_PROGRESS, false)
                .remove(KEY_LAST_FAIL_REASON)
                .commit()
            _backendState.value = GraphicsBackendState.Initializing
            RenderPipelineController.beginRecovery()
        } else if (sp.getBoolean(KEY_INIT_IN_PROGRESS, false)) {
            val prevReason = sp.getString(
                KEY_LAST_FAIL_REASON,
                "Previous GPU initialization crashed — running in Safe 2D Canvas mode"
            ) ?: "Previous GPU initialization crashed"
            _backendState.value = GraphicsBackendState.FallbackLatched(prevReason)
            com.zenith.studio.effects.memory.TexturePool.configureVramBudgetBytes(DeviceTierProfiler.LOW_BUDGET.vramBudgetBytes)
            initialized = true
            return
        }

        // Write crash-recovery latch BEFORE probing GPU / EGL
        sp.edit()
            .putBoolean(KEY_INIT_IN_PROGRESS, true)
            .putString(KEY_LAST_FAIL_REASON, "GPU driver interrupted during initialization")
            .commit()

        val hardwareLabel = detectRawHardwareDescriptor()
        val deviceTier = DeviceTierProfiler.detectDeviceTier(
            context = appCtx,
            gpuRenderer = hardwareLabel,
            maxTextureSize = 0
        )
        val budget = DeviceTierProfiler.getBudget(deviceTier)
        val tier = GpuHardwareTier.fromDeviceTier(deviceTier)
        val backend = selectBackendKind(tier)
        val rendererName = detectRendererLabel(tier)
        val maxTex = tier.maxWorkingTextureDim
        val halfFloat = tier != GpuHardwareTier.BASIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

        com.zenith.studio.effects.memory.TexturePool.configureVramBudgetBytes(budget.vramBudgetBytes)

        _backendState.value = GraphicsBackendState.Ready(
            backend = backend,
            tier = tier,
            gpuRenderer = rendererName,
            maxTextureSize = maxTex,
            hasHalfFloat = halfFloat,
            vramBudgetBytes = budget.vramBudgetBytes,
            shadersWarmedUp = false
        )
        initialized = true
        if (forceRetry) {
            RenderPipelineController.completeRecovery()
        }

        // Async shader catalog warmup (non-blocking)
        scope.launch {
            runCatching {
                warmUpShaderSources()
                val cur = _backendState.value
                if (cur is GraphicsBackendState.Ready) {
                    _backendState.value = cur.copy(shadersWarmedUp = true)
                }
            }
        }
    }

    /**
     * Must be invoked after the first successful frame render to disarm the crash-recovery latch.
     */
    fun markFirstFrameSucceeded() {
        prefs?.edit()
            ?.putBoolean(KEY_INIT_IN_PROGRESS, false)
            ?.remove(KEY_LAST_FAIL_REASON)
            ?.apply()
    }

    /**
     * Simulates or records a fatal driver/context loss and latches safe mode.
     */
    fun latchFallback(reason: String) {
        prefs?.edit()
            ?.putBoolean(KEY_INIT_IN_PROGRESS, true)
            ?.putString(KEY_LAST_FAIL_REASON, reason)
            ?.commit()
        _backendState.value = GraphicsBackendState.FallbackLatched(reason)
        com.zenith.studio.effects.memory.TexturePool.configureVramBudgetBytes(DeviceTierProfiler.LOW_BUDGET.vramBudgetBytes)
    }

    fun onContextLost(snapshotId: String = "gpu_backend_main") {
        _backendState.value = GraphicsBackendState.ContextLost
        RenderPipelineController.onContextLost(snapshotId)
    }

    fun retryBackend(context: Context) {
        initialized = false
        initialize(context, forceRetry = true)
    }

    fun setPreviewQualityMode(mode: PreviewQualityMode) {
        _previewQualityMode.value = mode
        RenderPipelineController.markDirty(DirtyReason.STYLE)
    }

    fun setExportInProgress(exporting: Boolean) {
        _isExportInProgress.value = exporting
        if (exporting) {
            RenderPipelineController.beginExport(0f)
        } else {
            RenderPipelineController.finishExport()
        }
    }

    /**
     * Called on pointer-down / slider-scrubbing start. Keeps simple single-shape transforms
     * at crisp `1.0x`, only engaging `0.5x` downscaling in AUTO mode when heavy blur/glow/shadow
     * effect stacks are active.
     */
    fun beginInteractionScrub(
        hasHeavyEffects: Boolean = false,
        activeLayerIds: List<String> = emptyList(),
        gesture: InteractionGesture = InteractionGesture.SLIDER
    ) {
        val scrubScale = when (_previewQualityMode.value) {
            PreviewQualityMode.FULL -> 1.0f
            PreviewQualityMode.HALF -> 0.5f
            PreviewQualityMode.QUARTER -> 0.25f
            PreviewQualityMode.AUTO -> if (hasHeavyEffects) 0.5f else 1.0f
        }
        _lodState.value = InteractionLodState.Scrubbing(scrubScale)
        SettleRefineScheduler.beginGesture(
            activeLayerIds = activeLayerIds,
            gesture = gesture,
            markDirtyProxy = hasHeavyEffects || gesture == InteractionGesture.SLIDER
        )
    }

    /**
     * Called on pointer-up / slider release. Delegates to the single deterministic engine
     * [SettleRefineScheduler] to transition `INTERACTING_PROXY -> REFINING_FULL_PREVIEW -> IDLE`.
     */
    fun endInteractionScrub(
        dirtyLayerIds: Collection<String> = emptyList(),
        onRefineReady: (() -> Unit)? = null
    ) {
        SettleRefineScheduler.scheduleSettleRefine(
            dirtyLayerIds = dirtyLayerIds,
            settleDelayMs = SettleRefineScheduler.DEFAULT_SETTLE_DELAY_MS
        ) {
            _lodState.value = InteractionLodState.Refining(1.0f)
            onRefineReady?.invoke()
            _lodState.value = InteractionLodState.IdleFull(1.0f)
        }
    }

    /**
     * Resolves the effective effect-stack scale multiplier.
     * Exports ALWAYS return `1.0f` regardless of preview quality mode, device tier, or scrubbing state.
     * Simple single-shape drags stay crisp at `1.0f`; heavy blur/glow effect stacks drop to `0.5f`
     * during active scrubs or on half-res blur preview tiers, and snap back to `1.0f` on release.
     */
    fun resolveEffectiveEffectScale(
        isExport: Boolean,
        isInteracting: Boolean,
        isLowRamMode: Boolean,
        hasHeavyEffects: Boolean = false
    ): Float {
        if (isExport || _isExportInProgress.value || RenderPipelineController.isExporting()) return 1.0f

        val explicit = _previewQualityMode.value.fixedScale
        if (explicit != null) return explicit

        val halfResPreviewTier = DeviceTierProfiler.activeBudget.value.halfResBlurShadowPreview
        val lod = _lodState.value
        return when {
            lod is InteractionLodState.Scrubbing -> if (hasHeavyEffects) lod.scale.coerceAtLeast(0.5f) else 1.0f
            isInteracting && hasHeavyEffects -> 0.5f
            isInteracting -> 1.0f
            (isLowRamMode || halfResPreviewTier) && hasHeavyEffects -> 0.5f
            else -> 1.0f
        }
    }

    fun activeTier(): GpuHardwareTier {
        return when (val st = _backendState.value) {
            is GraphicsBackendState.Ready -> st.tier
            else -> GpuHardwareTier.fromDeviceTier(DeviceTierProfiler.activeTier.value)
        }
    }

    private fun detectRawHardwareDescriptor(): String {
        return listOfNotNull(
            Build.HARDWARE?.takeIf { it.isNotBlank() },
            Build.BOARD?.takeIf { it.isNotBlank() }
        ).distinct().joinToString(" / ")
    }

    private fun selectBackendKind(tier: GpuHardwareTier): GraphicsBackendKind {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && tier != GpuHardwareTier.BASIC ->
                GraphicsBackendKind.GLES30_TBDR
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                GraphicsBackendKind.GLES30_TBDR
            else -> GraphicsBackendKind.CANVAS_CPU_SAFE
        }
    }

    private fun detectRendererLabel(tier: GpuHardwareTier): String {
        val hw = detectRawHardwareDescriptor().ifBlank { "Android TBDR GPU" }
        val apiTag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) "GLES 3.0 + AGSL" else "GLES 3.0"
        return "$hw ($apiTag • ${tier.label})"
    }

    private fun warmUpShaderSources() {
        // Pre-initialize lazy shader source templates off the UI thread so first effect draw has zero stalls
        com.zenith.studio.effects.gpu.shaders.DualKawaseShaders.DOWNSAMPLE_FRAGMENT_GLSL300.length
        com.zenith.studio.effects.gpu.shaders.DualKawaseShaders.UPSAMPLE_FRAGMENT_GLSL300.length
        com.zenith.studio.effects.gpu.shaders.AnalyticalShadowShader.ROUNDED_RECT_SHADOW_GLSL300.length
        com.zenith.studio.effects.gpu.shaders.SdfJfaShaders.JFA_STEP_FRAGMENT_GLSL300.length
        com.zenith.studio.effects.gpu.shaders.FusedColorGradeShader.buildFragmentShader(
            enableExposure = true,
            enableContrast = true,
            enableHsl = true,
            enableDither = true
        ).length
    }

    /**
     * Test helper allowing headless JVM tests to reset controller state cleanly.
     */
    internal fun resetForTest() {
        SettleRefineScheduler.cancelAll()
        initialized = false
        prefs = null
        _backendState.value = GraphicsBackendState.Initializing
        _lodState.value = InteractionLodState.IdleFull(1.0f)
        _previewQualityMode.value = PreviewQualityMode.AUTO
        _isExportInProgress.value = false
        RenderPipelineController.resetForTest()
    }
}
