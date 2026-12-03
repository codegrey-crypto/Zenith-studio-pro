package com.zenith.studio.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Single deterministic engine scheduler governing post-gesture preview refinement:
 * `INTERACTING_PROXY -> REFINING_FULL_PREVIEW -> IDLE`.
 *
 * Replaces scattered UI `LaunchedEffect` / `delay` debouncers so only dirty layer(s) are
 * refined at [TierBudgetConfig.settledPreviewDPR] once a touch gesture or slider scrub settles.
 */
object SettleRefineScheduler {

    const val DEFAULT_SETTLE_DELAY_MS: Long = 100L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val refineListeners = CopyOnWriteArrayList<(Set<String>) -> Unit>()

    private val pendingDirtyLayerIds = LinkedHashSet<String>()
    private val pendingCallbacks = ArrayList<() -> Unit>()
    private var scheduledJob: Job? = null

    fun addRefineListener(listener: (Set<String>) -> Unit) {
        refineListeners.addIfAbsent(listener)
    }

    fun removeRefineListener(listener: (Set<String>) -> Unit) {
        refineListeners.remove(listener)
    }

    /**
     * Cancels any queued settle-refine pass and transitions the render pipeline cleanly into
     * [RenderPipelineState.InteractingProxy].
     */
    fun beginGesture(
        activeLayerIds: List<String>,
        gesture: InteractionGesture,
        markDirtyProxy: Boolean = false
    ) {
        synchronized(this) {
            scheduledJob?.cancel()
            scheduledJob = null
            if (activeLayerIds.isNotEmpty()) {
                pendingDirtyLayerIds.addAll(activeLayerIds)
            }
        }
        if (markDirtyProxy && activeLayerIds.isNotEmpty()) {
            LayerCacheManager.markDirtyProxy(activeLayerIds)
        }
        RenderPipelineController.beginInteraction(
            activeLayerIds = activeLayerIds,
            gesture = gesture
        )
    }

    /**
     * Coalesces gesture-end settle requests into a single deterministic refinement pass.
     * Invoking this repeatedly resets the single engine timer without spawning parallel jobs.
     */
    fun scheduleSettleRefine(
        dirtyLayerIds: Collection<String> = emptyList(),
        settleDelayMs: Long = DEFAULT_SETTLE_DELAY_MS,
        onRefined: (() -> Unit)? = null
    ) {
        val safeDelay = settleDelayMs.coerceIn(0L, 1000L)
        synchronized(this) {
            if (dirtyLayerIds.isNotEmpty()) {
                pendingDirtyLayerIds.addAll(dirtyLayerIds)
            }
            if (onRefined != null) {
                pendingCallbacks.add(onRefined)
            }
            scheduledJob?.cancel()
            scheduledJob = scope.launch {
                if (safeDelay > 0L) {
                    delay(safeDelay)
                }
                executeRefinePass()
            }
        }
    }

    /**
     * Executes any pending refine pass immediately on the caller thread (used when an export
     * starts or in deterministic JVM tests). Returns the refined layer ID set.
     */
    fun flushPendingRefineImmediately(): Set<String> {
        synchronized(this) {
            scheduledJob?.cancel()
            scheduledJob = null
        }
        return executeRefinePass()
    }

    @Synchronized
    fun hasPendingRefine(): Boolean = scheduledJob?.isActive == true

    fun cancelAll() {
        synchronized(this) {
            scheduledJob?.cancel()
            scheduledJob = null
            pendingDirtyLayerIds.clear()
            pendingCallbacks.clear()
        }
    }

    private fun executeRefinePass(): Set<String> {
        val dirtySnapshot: Set<String>
        val callbacksSnapshot: List<() -> Unit>
        synchronized(this) {
            dirtySnapshot = LinkedHashSet(pendingDirtyLayerIds)
            callbacksSnapshot = ArrayList(pendingCallbacks)
            pendingDirtyLayerIds.clear()
            pendingCallbacks.clear()
            scheduledJob = null
        }

        if (RenderPipelineController.isExporting() ||
            RenderPipelineController.state.value is RenderPipelineState.ContextLost
        ) {
            return dirtySnapshot
        }

        RenderPipelineController.beginRefiningFullPreview()

        for (layerId in dirtySnapshot) {
            if (LayerCacheManager.getLayerState(layerId) == LayerCacheState.DIRTY_PROXY) {
                LayerCacheManager.disposeLayer(layerId)
            }
        }

        for (listener in refineListeners) {
            runCatching { listener(dirtySnapshot) }
        }
        for (callback in callbacksSnapshot) {
            runCatching { callback() }
        }

        RenderPipelineController.settleToIdle()
        return dirtySnapshot
    }

    internal fun resetForTest() {
        cancelAll()
        refineListeners.clear()
    }
}
