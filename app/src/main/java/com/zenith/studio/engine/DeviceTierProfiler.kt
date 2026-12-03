package com.zenith.studio.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Canonical mobile graphics hardware classification used across Canvas2D, OpenGL ES,
 * and Three.js/WebGL preview pipelines.
 */
enum class DeviceTier {
    LOW,
    MID,
    HIGH
}

/**
 * Single source of truth for interactive preview budgets per [DeviceTier].
 *
 * All resolution, DPR, MSAA, cache-count, blur/shadow, and 3D subdivision caps apply
 * EXCLUSIVELY to interactive viewport previews. Export pipelines MUST ignore this budget
 * and render at full artboard resolution.
 */
data class TierBudgetConfig(
    val tier: DeviceTier,
    val previewDPR: Float,
    val settledPreviewDPR: Float,
    val msaa: Boolean,
    val msaaDuringDrag: Boolean,
    val maxPreviewTexturePx: Int,
    val maxCachedLayers: Int,
    val halfResBlurShadowPreview: Boolean,
    val threeDSubdivisionScale: Float,
    val vramBudgetBytes: Long
) {
    fun effectiveDpr(deviceDpr: Float, isSettled: Boolean): Float {
        val safeDeviceDpr = deviceDpr.coerceAtLeast(1.0f)
        val cap = if (isSettled) settledPreviewDPR else previewDPR
        return min(safeDeviceDpr, cap)
    }

    fun effectiveMsaa(isInteracting: Boolean): Boolean {
        return if (isInteracting) msaaDuringDrag else msaa
    }
}

/**
 * Raw platform hardware signals fed into [DeviceTierProfiler.classifySignals].
 */
data class HardwareProbeSignals(
    val totalRamMb: Long,
    val cpuCores: Int,
    val maxHeapMb: Long,
    val isLowRamDevice: Boolean = false,
    val maxTextureSize: Int = 0,
    val gpuRenderer: String = "",
    val socDescriptor: String = ""
)

/**
 * Deterministic Hardware Tier Profiler with unmasked GPU renderer detection,
 * native RAM/CPU probing, and a runtime Debug Tier Override.
 */
object DeviceTierProfiler {

    val LOW_BUDGET = TierBudgetConfig(
        tier = DeviceTier.LOW,
        previewDPR = 1.0f,
        settledPreviewDPR = 1.25f,
        msaa = false,
        msaaDuringDrag = false,
        maxPreviewTexturePx = 1024,
        maxCachedLayers = 8,
        halfResBlurShadowPreview = true,
        threeDSubdivisionScale = 0.5f,
        vramBudgetBytes = 64L * 1024L * 1024L
    )

    val MID_BUDGET = TierBudgetConfig(
        tier = DeviceTier.MID,
        previewDPR = 1.5f,
        settledPreviewDPR = 1.5f,
        msaa = true,
        msaaDuringDrag = false,
        maxPreviewTexturePx = 1536,
        maxCachedLayers = 16,
        halfResBlurShadowPreview = false,
        threeDSubdivisionScale = 0.75f,
        vramBudgetBytes = 128L * 1024L * 1024L
    )

    val HIGH_BUDGET = TierBudgetConfig(
        tier = DeviceTier.HIGH,
        previewDPR = 2.0f,
        settledPreviewDPR = 2.0f,
        msaa = true,
        msaaDuringDrag = true,
        maxPreviewTexturePx = 2048,
        maxCachedLayers = 32,
        halfResBlurShadowPreview = false,
        threeDSubdivisionScale = 1.0f,
        vramBudgetBytes = 256L * 1024L * 1024L
    )

    private val LOW_END_GPU_PATTERNS = listOf(
        Regex("""mali[-\s]?g5[27]\b""", RegexOption.IGNORE_CASE),
        Regex("""mali[-\s]?t\d+""", RegexOption.IGNORE_CASE),
        Regex("""mali[-\s]?4[05]0""", RegexOption.IGNORE_CASE),
        Regex("""adreno\s*(\(tm\)\s*)?5\d\d\b""", RegexOption.IGNORE_CASE),
        Regex("""adreno\s*(\(tm\)\s*)?610\b""", RegexOption.IGNORE_CASE),
        Regex("""adreno\s*(\(tm\)\s*)?[34]\d\d\b""", RegexOption.IGNORE_CASE),
        Regex("""powervr""", RegexOption.IGNORE_CASE),
        Regex("""rogue\s+ge8\d\d\d""", RegexOption.IGNORE_CASE),
        Regex("""img\s*ge8\d\d\d""", RegexOption.IGNORE_CASE)
    )

    private val LOW_END_SOC_PATTERNS = listOf(
        Regex("""helio""", RegexOption.IGNORE_CASE),
        Regex("""\bmt67\d\d""", RegexOption.IGNORE_CASE),
        Regex("""\bmt6833\b""", RegexOption.IGNORE_CASE),
        Regex("""\bunisoc\b|\bsc98\d\d|\bt606\b|\bt612\b""", RegexOption.IGNORE_CASE)
    )

    private val _detectedTier = MutableStateFlow(DeviceTier.MID)
    val detectedTier: StateFlow<DeviceTier> = _detectedTier.asStateFlow()

    private val _debugTierOverride = MutableStateFlow<DeviceTier?>(null)
    val debugTierOverride: StateFlow<DeviceTier?> = _debugTierOverride.asStateFlow()

    private val _activeTier = MutableStateFlow(DeviceTier.MID)
    val activeTier: StateFlow<DeviceTier> = _activeTier.asStateFlow()

    private val _activeBudget = MutableStateFlow(MID_BUDGET)
    val activeBudget: StateFlow<TierBudgetConfig> = _activeBudget.asStateFlow()

    private val _lastSignals = MutableStateFlow(
        HardwareProbeSignals(totalRamMb = 4096L, cpuCores = 4, maxHeapMb = 256L)
    )
    val lastSignals: StateFlow<HardwareProbeSignals> = _lastSignals.asStateFlow()

    private val budgetListeners = java.util.concurrent.CopyOnWriteArrayList<(TierBudgetConfig) -> Unit>()

    fun addBudgetChangeListener(listener: (TierBudgetConfig) -> Unit) {
        budgetListeners.addIfAbsent(listener)
    }

    fun removeBudgetChangeListener(listener: (TierBudgetConfig) -> Unit) {
        budgetListeners.remove(listener)
    }

    fun getBudget(tier: DeviceTier = _activeTier.value): TierBudgetConfig = when (tier) {
        DeviceTier.LOW -> LOW_BUDGET
        DeviceTier.MID -> MID_BUDGET
        DeviceTier.HIGH -> HIGH_BUDGET
    }

    fun isLowEndGpuRenderer(gpuRenderer: String): Boolean {
        if (gpuRenderer.isBlank()) return false
        return LOW_END_GPU_PATTERNS.any { it.containsMatchIn(gpuRenderer) }
    }

    fun isLowEndSoc(socDescriptor: String): Boolean {
        if (socDescriptor.isBlank()) return false
        return LOW_END_SOC_PATTERNS.any { it.containsMatchIn(socDescriptor) }
    }

    /**
     * Pure deterministic hardware classifier for both runtime probing and unit tests.
     */
    fun classifySignals(signals: HardwareProbeSignals): DeviceTier {
        if (signals.isLowRamDevice) return DeviceTier.LOW
        if (signals.maxTextureSize in 1..4095) return DeviceTier.LOW
        if (isLowEndGpuRenderer(signals.gpuRenderer)) return DeviceTier.LOW
        if (isLowEndSoc(signals.socDescriptor)) return DeviceTier.LOW
        if (signals.totalRamMb <= 4200L || signals.cpuCores <= 4 || signals.maxHeapMb <= 192L) {
            return DeviceTier.LOW
        }
        if (signals.totalRamMb <= 7500L || signals.cpuCores <= 6 || signals.maxTextureSize in 4096..8191) {
            return DeviceTier.MID
        }
        return DeviceTier.HIGH
    }

    /**
     * Probes Android RAM, CPU cores, JVM heap, SoC metadata, and optional GL renderer/max texture size
     * to determine the baseline [DeviceTier]. Respects any active [debugTierOverride].
     */
    fun detectDeviceTier(
        context: Context?,
        gpuRenderer: String = "",
        maxTextureSize: Int = 0
    ): DeviceTier {
        val runtime = Runtime.getRuntime()
        val cores = runtime.availableProcessors().coerceAtLeast(1)
        val maxHeapMb = (runtime.maxMemory() / (1024L * 1024L)).coerceAtLeast(64L)

        var totalRamMb = 4096L
        var isLowRam = false
        if (context != null) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                if (am != null) {
                    isLowRam = am.isLowRamDevice
                    val memInfo = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(memInfo)
                    if (memInfo.totalMem > 0L) {
                        totalRamMb = memInfo.totalMem / (1024L * 1024L)
                    }
                }
            }
        }

        val socDescriptor = runCatching {
            listOfNotNull(
                Build.HARDWARE,
                Build.BOARD,
                Build.MODEL,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null
            ).joinToString(" ")
        }.getOrDefault("")

        val signals = HardwareProbeSignals(
            totalRamMb = totalRamMb,
            cpuCores = cores,
            maxHeapMb = maxHeapMb,
            isLowRamDevice = isLowRam,
            maxTextureSize = maxTextureSize,
            gpuRenderer = gpuRenderer,
            socDescriptor = socDescriptor
        )
        _lastSignals.value = signals

        val classified = classifySignals(signals)
        _detectedTier.value = classified
        recomputeActiveBudget()
        return _activeTier.value
    }

    /**
     * Sets or clears a runtime Debug Tier Override (`null` restores auto-detected hardware tier).
     */
    fun setDebugTierOverride(override: DeviceTier?) {
        _debugTierOverride.value = override
        recomputeActiveBudget()
    }

    /**
     * Computes capped interactive preview backing-buffer dimensions from viewport CSS/DP size and
     * active tier DPR. Must NEVER be used for export passes.
     */
    fun resolvePreviewBackingSize(
        viewportCssWidth: Int,
        viewportCssHeight: Int,
        deviceDpr: Float,
        isSettled: Boolean = false,
        budget: TierBudgetConfig = _activeBudget.value
    ): Pair<Int, Int> {
        val cssW = viewportCssWidth.coerceAtLeast(1)
        val cssH = viewportCssHeight.coerceAtLeast(1)
        val effectiveDpr = budget.effectiveDpr(deviceDpr, isSettled)
        var targetW = (cssW * effectiveDpr).roundToInt().coerceAtLeast(1)
        var targetH = (cssH * effectiveDpr).roundToInt().coerceAtLeast(1)

        val maxSide = max(targetW, targetH)
        if (maxSide > budget.maxPreviewTexturePx) {
            val scale = budget.maxPreviewTexturePx.toFloat() / maxSide.toFloat()
            targetW = (targetW * scale).roundToInt().coerceAtLeast(1)
            targetH = (targetH * scale).roundToInt().coerceAtLeast(1)
        }
        return targetW to targetH
    }

    /**
     * Resolves full-resolution export dimensions strictly independent of [DeviceTier].
     */
    fun resolveExportBackingSize(
        artboardWidthPx: Int,
        artboardHeightPx: Int,
        scaleMultiplier: Float = 1.0f
    ): Pair<Int, Int> {
        val safeMult = scaleMultiplier.coerceIn(0.25f, 4.0f)
        val w = (artboardWidthPx.coerceAtLeast(1) * safeMult).roundToInt().coerceIn(64, 8192)
        val h = (artboardHeightPx.coerceAtLeast(1) * safeMult).roundToInt().coerceIn(64, 8192)
        return w to h
    }

    /**
     * Applies tier subdivision scaling (e.g. 50% reduced 3D segments on [DeviceTier.LOW])
     * ONLY during interactive preview. Exports always receive the unmodified segment count.
     */
    fun resolveThreeDSegments(
        baseSegments: Int,
        minSegments: Int,
        isExport: Boolean,
        budget: TierBudgetConfig = _activeBudget.value
    ): Int {
        if (isExport) return baseSegments.coerceAtLeast(minSegments)
        return (baseSegments * budget.threeDSubdivisionScale).roundToInt().coerceAtLeast(minSegments)
    }

    private fun recomputeActiveBudget() {
        val resolved = _debugTierOverride.value ?: _detectedTier.value
        val budget = getBudget(resolved)
        _activeTier.value = resolved
        _activeBudget.value = budget
        EngineTelemetryStore.onTierChanged(resolved, budget)
        budgetListeners.forEach { listener ->
            runCatching { listener(budget) }
        }
    }

    internal fun resetForTest() {
        _debugTierOverride.value = null
        _detectedTier.value = DeviceTier.MID
        recomputeActiveBudget()
    }
}
