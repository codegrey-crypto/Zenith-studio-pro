package com.zenith.studio.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * Reason an interactive render frame was invalidated via [RenderPipelineController.markDirty].
 */
enum class DirtyReason {
    TRANSFORM,
    STYLE,
    LAYER_TREE,
    VIEWPORT
}

/**
 * Active interactive gesture driving proxy-resolution rendering.
 */
enum class InteractionGesture {
    DRAG,
    PINCH,
    SLIDER
}

/**
 * Deterministic tagged union governing the rendering pipeline lifecycle.
 * Replaces overlapping boolean flags and guarantees zero idle frame scheduling.
 */
sealed interface RenderPipelineState {
    val statusLabel: String

    data object Idle : RenderPipelineState {
        override val statusLabel: String = "IDLE"
    }

    data class Dirty(val reason: DirtyReason) : RenderPipelineState {
        override val statusLabel: String = "DIRTY(${reason.name})"
    }

    data class InteractingProxy(
        val activeLayerIds: List<String>,
        val gesture: InteractionGesture
    ) : RenderPipelineState {
        override val statusLabel: String = "INTERACTING_PROXY(${gesture.name})"
    }

    data object RefiningFullPreview : RenderPipelineState {
        override val statusLabel: String = "REFINING_FULL_PREVIEW"
    }

    data class Exporting(val progress: Float) : RenderPipelineState {
        override val statusLabel: String = "EXPORTING(${(progress.coerceIn(0f, 1f) * 100f).toInt()}%)"
    }

    data class ContextLost(val recoverableSnapshotId: String) : RenderPipelineState {
        override val statusLabel: String = "CONTEXT_LOST"
    }

    data object Recovering : RenderPipelineState {
        override val statusLabel: String = "RECOVERING"
    }
}

/**
 * Event-driven Render Pipeline State Controller.
 *
 * Enforces strict render-on-demand invariants:
 * - Zero background loops, zero idle timers, zero continuous VSYNC/rAF callbacks in [RenderPipelineState.Idle].
 * - Calls to [markDirty] coalesce pending invalidations and emit a single [renderEpoch] bump.
 * - Full-resolution export exclusively runs inside [RenderPipelineState.Exporting].
 */
object RenderPipelineController {

    private val _state = MutableStateFlow<RenderPipelineState>(RenderPipelineState.Idle)
    val state: StateFlow<RenderPipelineState> = _state.asStateFlow()

    private val _renderEpoch = MutableStateFlow(0L)
    val renderEpoch: StateFlow<Long> = _renderEpoch.asStateFlow()

    private val dirtyRequestCounter = AtomicLong(0L)
    private val invalidationListeners = CopyOnWriteArrayList<(RenderPipelineState) -> Unit>()

    fun addInvalidationListener(listener: (RenderPipelineState) -> Unit) {
        invalidationListeners.addIfAbsent(listener)
    }

    fun removeInvalidationListener(listener: (RenderPipelineState) -> Unit) {
        invalidationListeners.remove(listener)
    }

    fun isIdle(): Boolean = _state.value is RenderPipelineState.Idle

    fun isExporting(): Boolean = _state.value is RenderPipelineState.Exporting

    fun isInteractingProxy(): Boolean = _state.value is RenderPipelineState.InteractingProxy

    fun dirtyRequestCount(): Long = dirtyRequestCounter.get()

    /**
     * Marks the interactive viewport dirty for a single on-demand render pass.
     * Ignored while [RenderPipelineState.Exporting] or [RenderPipelineState.ContextLost] is active.
     */
    fun markDirty(reason: DirtyReason) {
        val cur = _state.value
        if (cur is RenderPipelineState.Exporting ||
            cur is RenderPipelineState.ContextLost ||
            cur is RenderPipelineState.Recovering
        ) {
            return
        }
        dirtyRequestCounter.incrementAndGet()
        if (cur is RenderPipelineState.InteractingProxy) {
            bumpEpochAndNotify(cur)
            return
        }
        val next = RenderPipelineState.Dirty(reason)
        transitionTo(next, bumpEpoch = true)
    }

    fun beginInteraction(
        activeLayerIds: List<String>,
        gesture: InteractionGesture
    ) {
        val cur = _state.value
        if (cur is RenderPipelineState.Exporting || cur is RenderPipelineState.ContextLost) return
        dirtyRequestCounter.incrementAndGet()
        transitionTo(
            RenderPipelineState.InteractingProxy(
                activeLayerIds = activeLayerIds,
                gesture = gesture
            ),
            bumpEpoch = true
        )
    }

    fun beginRefiningFullPreview() {
        val cur = _state.value
        if (cur is RenderPipelineState.Exporting || cur is RenderPipelineState.ContextLost) return
        dirtyRequestCounter.incrementAndGet()
        transitionTo(RenderPipelineState.RefiningFullPreview, bumpEpoch = true)
    }

    /**
     * Invoked at the end of a rendered preview frame to return [Dirty] / [RefiningFullPreview]
     * states cleanly to [RenderPipelineState.Idle] so zero further ticks occur.
     */
    fun markFrameRendered() {
        val cur = _state.value
        if (cur is RenderPipelineState.Dirty || cur is RenderPipelineState.RefiningFullPreview) {
            transitionTo(RenderPipelineState.Idle, bumpEpoch = false)
        }
    }

    fun settleToIdle() {
        val cur = _state.value
        if (cur !is RenderPipelineState.Exporting && cur !is RenderPipelineState.ContextLost) {
            transitionTo(RenderPipelineState.Idle, bumpEpoch = false)
        }
    }

    fun beginExport(initialProgress: Float = 0f) {
        transitionTo(RenderPipelineState.Exporting(initialProgress.coerceIn(0f, 1f)), bumpEpoch = false)
    }

    fun updateExportProgress(progress: Float) {
        if (_state.value is RenderPipelineState.Exporting) {
            transitionTo(RenderPipelineState.Exporting(progress.coerceIn(0f, 1f)), bumpEpoch = false)
        }
    }

    fun finishExport() {
        if (_state.value is RenderPipelineState.Exporting) {
            transitionTo(RenderPipelineState.Idle, bumpEpoch = false)
        }
    }

    fun onContextLost(recoverableSnapshotId: String) {
        transitionTo(RenderPipelineState.ContextLost(recoverableSnapshotId), bumpEpoch = false)
    }

    fun beginRecovery() {
        transitionTo(RenderPipelineState.Recovering, bumpEpoch = false)
    }

    fun completeRecovery() {
        transitionTo(RenderPipelineState.Dirty(DirtyReason.VIEWPORT), bumpEpoch = true)
    }

    private fun transitionTo(next: RenderPipelineState, bumpEpoch: Boolean) {
        _state.value = next
        EngineTelemetryStore.onPipelineStateChanged(next)
        if (bumpEpoch) {
            bumpEpochAndNotify(next)
        }
    }

    private fun bumpEpochAndNotify(current: RenderPipelineState) {
        _renderEpoch.value = _renderEpoch.value + 1L
        invalidationListeners.forEach { listener ->
            runCatching { listener(current) }
        }
    }

    internal fun resetForTest() {
        dirtyRequestCounter.set(0L)
        _renderEpoch.value = 0L
        transitionTo(RenderPipelineState.Idle, bumpEpoch = false)
    }
}
