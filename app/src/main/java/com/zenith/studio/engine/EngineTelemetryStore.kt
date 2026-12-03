package com.zenith.studio.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Snapshot rendered by the disabled-by-default Dev Telemetry HUD.
 */
data class EngineTelemetrySnapshot(
    val frameTimeMs: Float = 0f,
    val activeDrawCalls: Int = 0,
    val totalDrawCalls: Long = 0L,
    val rafCallbacksCount: Long = 0L,
    val gpuTextureCount: Int = 0,
    val gpuGeometryCount: Int = 0,
    val heapUsedMb: Float = 0f,
    val heapMaxMb: Float = 0f,
    val jsHeapMb: Float = 0f,
    val deviceTier: DeviceTier = DeviceTier.MID,
    val pipelineState: RenderPipelineState = RenderPipelineState.Idle,
    val previewDpr: Float = 1.5f,
    val maxPreviewTexturePx: Int = 1536,
    val cachedLayerCount: Int = 0,
    val maxCachedLayers: Int = 16
)

/**
 * Zero-overhead engine telemetry store (disabled by default).
 *
 * When [isEnabled] is `false`, recording hooks perform only atomic counter increments for
 * idle-verification gates and skip all allocations, heap queries, and [StateFlow] emissions.
 */
object EngineTelemetryStore {

    @Volatile
    private var enabledFlag: Boolean = false

    private val _isEnabled = MutableStateFlow(false)
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _snapshot = MutableStateFlow(EngineTelemetrySnapshot())
    val snapshot: StateFlow<EngineTelemetrySnapshot> = _snapshot.asStateFlow()

    private val totalDrawCallsCounter = AtomicLong(0L)
    private val rafCallbacksCounter = AtomicLong(0L)
    private val lastFrameDrawCalls = AtomicInteger(0)
    private val gpuTextureCount = AtomicInteger(0)
    private val gpuGeometryCount = AtomicInteger(0)

    fun setEnabled(enabled: Boolean) {
        enabledFlag = enabled
        _isEnabled.value = enabled
        if (enabled) {
            refreshHeapAndBudgetSnapshot()
        }
    }

    fun toggleEnabled() {
        setEnabled(!enabledFlag)
    }

    fun totalDrawCalls(): Long = totalDrawCallsCounter.get()

    fun totalRafCallbacks(): Long = rafCallbacksCounter.get()

    fun activeDrawCalls(): Int = lastFrameDrawCalls.get()

    fun recordScheduledFrameTick() {
        val total = rafCallbacksCounter.incrementAndGet()
        if (!enabledFlag) return
        _snapshot.value = _snapshot.value.copy(rafCallbacksCount = total)
    }

    fun recordCanvasFrame(
        frameTimeMs: Float,
        drawCalls: Int,
        cachedLayerCount: Int,
        pooledTextureCount: Int
    ) {
        val totalDraws = totalDrawCallsCounter.addAndGet(drawCalls.coerceAtLeast(0).toLong())
        lastFrameDrawCalls.set(drawCalls.coerceAtLeast(0))
        if (!enabledFlag) return

        val runtime = Runtime.getRuntime()
        val usedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024f * 1024f)).coerceAtLeast(0f)
        val maxMb = (runtime.maxMemory() / (1024f * 1024f)).coerceAtLeast(1f)
        val budget = DeviceTierProfiler.activeBudget.value

        _snapshot.value = _snapshot.value.copy(
            frameTimeMs = frameTimeMs.coerceIn(0f, 250f),
            activeDrawCalls = drawCalls.coerceAtLeast(0),
            totalDrawCalls = totalDraws,
            rafCallbacksCount = rafCallbacksCounter.get(),
            gpuTextureCount = pooledTextureCount + gpuTextureCount.get(),
            gpuGeometryCount = gpuGeometryCount.get(),
            heapUsedMb = usedMb,
            heapMaxMb = maxMb,
            deviceTier = budget.tier,
            pipelineState = RenderPipelineController.state.value,
            previewDpr = budget.previewDPR,
            maxPreviewTexturePx = budget.maxPreviewTexturePx,
            cachedLayerCount = cachedLayerCount,
            maxCachedLayers = budget.maxCachedLayers
        )
    }

    fun recordGpuPass(
        frameTimeMs: Float,
        drawCalls: Int,
        textures: Int,
        geometries: Int,
        jsHeapMb: Float = 0f,
        rafDelta: Long = 0L
    ) {
        val totalDraws = totalDrawCallsCounter.addAndGet(drawCalls.coerceAtLeast(0).toLong())
        val totalRafs = if (rafDelta > 0L) rafCallbacksCounter.addAndGet(rafDelta) else rafCallbacksCounter.get()
        lastFrameDrawCalls.set(drawCalls.coerceAtLeast(0))
        gpuTextureCount.set(textures.coerceAtLeast(0))
        gpuGeometryCount.set(geometries.coerceAtLeast(0))
        if (!enabledFlag) return

        val runtime = Runtime.getRuntime()
        val usedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024f * 1024f)).coerceAtLeast(0f)
        val maxMb = (runtime.maxMemory() / (1024f * 1024f)).coerceAtLeast(1f)
        val budget = DeviceTierProfiler.activeBudget.value

        _snapshot.value = _snapshot.value.copy(
            frameTimeMs = frameTimeMs.coerceIn(0f, 250f),
            activeDrawCalls = drawCalls.coerceAtLeast(0),
            totalDrawCalls = totalDraws,
            rafCallbacksCount = totalRafs,
            gpuTextureCount = textures.coerceAtLeast(0),
            gpuGeometryCount = geometries.coerceAtLeast(0),
            heapUsedMb = usedMb,
            heapMaxMb = maxMb,
            jsHeapMb = jsHeapMb.coerceAtLeast(0f),
            deviceTier = budget.tier,
            pipelineState = RenderPipelineController.state.value,
            previewDpr = budget.previewDPR,
            maxPreviewTexturePx = budget.maxPreviewTexturePx,
            maxCachedLayers = budget.maxCachedLayers
        )
    }

    internal fun onTierChanged(tier: DeviceTier, budget: TierBudgetConfig) {
        if (!enabledFlag) return
        _snapshot.value = _snapshot.value.copy(
            deviceTier = tier,
            previewDpr = budget.previewDPR,
            maxPreviewTexturePx = budget.maxPreviewTexturePx,
            maxCachedLayers = budget.maxCachedLayers
        )
    }

    internal fun onPipelineStateChanged(state: RenderPipelineState) {
        if (state is RenderPipelineState.Idle) {
            lastFrameDrawCalls.set(0)
        }
        if (!enabledFlag) return
        _snapshot.value = _snapshot.value.copy(
            pipelineState = state,
            activeDrawCalls = if (state is RenderPipelineState.Idle) 0 else _snapshot.value.activeDrawCalls
        )
    }

    private fun refreshHeapAndBudgetSnapshot() {
        val runtime = Runtime.getRuntime()
        val usedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024f * 1024f)).coerceAtLeast(0f)
        val maxMb = (runtime.maxMemory() / (1024f * 1024f)).coerceAtLeast(1f)
        val budget = DeviceTierProfiler.activeBudget.value
        _snapshot.value = _snapshot.value.copy(
            totalDrawCalls = totalDrawCallsCounter.get(),
            rafCallbacksCount = rafCallbacksCounter.get(),
            gpuTextureCount = gpuTextureCount.get(),
            gpuGeometryCount = gpuGeometryCount.get(),
            heapUsedMb = usedMb,
            heapMaxMb = maxMb,
            deviceTier = budget.tier,
            pipelineState = RenderPipelineController.state.value,
            previewDpr = budget.previewDPR,
            maxPreviewTexturePx = budget.maxPreviewTexturePx,
            maxCachedLayers = budget.maxCachedLayers
        )
    }

    internal fun resetForTest() {
        enabledFlag = false
        _isEnabled.value = false
        totalDrawCallsCounter.set(0L)
        rafCallbacksCounter.set(0L)
        lastFrameDrawCalls.set(0)
        gpuTextureCount.set(0)
        gpuGeometryCount.set(0)
        _snapshot.value = EngineTelemetrySnapshot()
    }
}
