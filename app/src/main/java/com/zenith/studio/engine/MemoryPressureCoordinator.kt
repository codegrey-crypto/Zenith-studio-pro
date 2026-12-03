package com.zenith.studio.engine

import android.content.ComponentCallbacks2
import com.zenith.studio.effects.memory.TexturePool
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Normalized cross-runtime memory pressure classification.
 */
enum class MemoryPressureLevel {
    NORMAL,
    UI_HIDDEN,
    MODERATE,
    CRITICAL
}

/**
 * Diagnostic summary returned after every memory-pressure shedding sweep.
 */
data class MemoryTrimReport(
    val level: MemoryPressureLevel,
    val evictedNonVisibleLayers: Int,
    val trimmedScratchPool: Boolean,
    val notifiedWebGlHosts: Int,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Centralized Android + WebGL memory-pressure shedding coordinator.
 *
 * - Pure engine module (zero Compose / presentation UI imports).
 * - Hooks Android `ComponentCallbacks2.onTrimMemory(level)` and `onLowMemory()`,
 *   lifecycle visibility changes, and bridges pressure events into mounted WebGL2 hosts.
 * - Evicts non-visible layer caches and trims scratch bitmap pools without losing
 *   canonical document state or untouched original export media.
 */
object MemoryPressureCoordinator {

    private val _lastReport = MutableStateFlow<MemoryTrimReport?>(null)
    val lastReport: StateFlow<MemoryTrimReport?> = _lastReport.asStateFlow()

    @Volatile
    private var visibleLayerIds: Set<String> = emptySet()

    private val trimListeners = ConcurrentHashMap<String, (MemoryPressureLevel) -> Unit>()
    private val webGlPressureBridges = ConcurrentHashMap<String, (MemoryPressureLevel, Set<String>) -> Unit>()

    fun updateVisibleLayerIds(layerIds: Set<String>) {
        visibleLayerIds = HashSet(layerIds)
    }

    fun getVisibleLayerIds(): Set<String> = visibleLayerIds

    fun registerTrimListener(key: String, listener: (MemoryPressureLevel) -> Unit) {
        trimListeners[key] = listener
    }

    fun unregisterTrimListener(key: String) {
        trimListeners.remove(key)
    }

    fun registerWebGlPressureBridge(
        hostKey: String,
        callback: (MemoryPressureLevel, Set<String>) -> Unit
    ) {
        webGlPressureBridges[hostKey] = callback
    }

    fun unregisterWebGlPressureBridge(hostKey: String) {
        webGlPressureBridges.remove(hostKey)
    }

    /**
     * Translates Android `ComponentCallbacks2.onTrimMemory(level)` constants into normalized
     * [MemoryPressureLevel] and executes shedding immediately.
     *
     * Note on Android constant values:
     * - TRIM_MEMORY_RUNNING_MODERATE = 5
     * - TRIM_MEMORY_RUNNING_LOW = 10
     * - TRIM_MEMORY_RUNNING_CRITICAL = 15
     * - TRIM_MEMORY_UI_HIDDEN = 20
     * - TRIM_MEMORY_BACKGROUND = 40
     * - TRIM_MEMORY_MODERATE = 60
     * - TRIM_MEMORY_COMPLETE = 80
     */
    @Suppress("DEPRECATION")
    fun onTrimMemory(androidTrimLevel: Int): MemoryTrimReport {
        val level = when {
            androidTrimLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                androidTrimLevel >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> MemoryPressureLevel.CRITICAL
            androidTrimLevel == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                androidTrimLevel == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> MemoryPressureLevel.UI_HIDDEN
            androidTrimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> MemoryPressureLevel.MODERATE
            else -> MemoryPressureLevel.NORMAL
        }
        return handlePressure(level)
    }

    fun onLowMemory(): MemoryTrimReport = handlePressure(MemoryPressureLevel.CRITICAL)

    /**
     * Hooks foreground/background visibility transitions (equivalent to DOM `visibilitychange`).
     */
    fun onVisibilityChanged(isVisible: Boolean): MemoryTrimReport? {
        return if (!isVisible) {
            handlePressure(MemoryPressureLevel.UI_HIDDEN)
        } else {
            null
        }
    }

    fun handlePressure(level: MemoryPressureLevel): MemoryTrimReport {
        var evictedCount = 0
        var trimmedPool = false

        when (level) {
            MemoryPressureLevel.NORMAL -> Unit

            MemoryPressureLevel.UI_HIDDEN,
            MemoryPressureLevel.MODERATE -> {
                evictedCount = LayerCacheManager.evictNonVisibleLayers(visibleLayerIds)
                TexturePool.purgeUnassigned()
                trimmedPool = true
            }

            MemoryPressureLevel.CRITICAL -> {
                evictedCount = LayerCacheManager.cachedLayerCount()
                LayerCacheManager.disposeAll()
                TexturePool.trimMemory()
                trimmedPool = true
            }
        }

        val currentVisible = visibleLayerIds
        var webGlNotified = 0
        for (bridge in webGlPressureBridges.values) {
            runCatching { bridge(level, currentVisible) }
            webGlNotified++
        }
        for (listener in trimListeners.values) {
            runCatching { listener(level) }
        }

        val report = MemoryTrimReport(
            level = level,
            evictedNonVisibleLayers = evictedCount,
            trimmedScratchPool = trimmedPool,
            notifiedWebGlHosts = webGlNotified
        )
        _lastReport.value = report
        return report
    }

    internal fun resetForTest() {
        visibleLayerIds = emptySet()
        trimListeners.clear()
        webGlPressureBridges.clear()
        _lastReport.value = null
    }
}
