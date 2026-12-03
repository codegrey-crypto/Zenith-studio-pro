package com.zenith.studio.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.zenith.studio.effects.memory.TexturePool
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * Deterministic lifecycle state for every renderable layer managed by [LayerCacheManager].
 */
enum class LayerCacheState {
    UNBAKED,
    BAKING,
    CACHED_CLEAN,
    DIRTY_PROXY,
    EVICTED
}

/**
 * Texture classification tracked for Session 3 disposal and VRAM auditing.
 */
enum class LayerTextureKind {
    STATIC_LAYER_BITMAP,
    ALPHA_MASK_TEXTURE
}

/**
 * Inspectable GPU/bitmap texture handle exposed for deterministic eviction,
 * lifecycle telemetry, and Session 3 memory/context-loss disposal hooks.
 */
data class LayerTextureHandle(
    val handleId: String,
    val layerId: String,
    val kind: LayerTextureKind,
    val widthPx: Int,
    val heightPx: Int,
    val byteCount: Long,
    val bakeScale: Float,
    val contentHash: Int,
    val state: LayerCacheState
)

/**
 * Baked static layer texture entry. Transform properties (posX, posY, rotation, scaleX, scaleY,
 * opacity) are intentionally excluded from [contentHash] so gestures apply pure affine matrices
 * without re-rasterizing text, Bezier paths, shadows, or stacked FX.
 */
data class CachedStaticLayerTexture(
    val handle: LayerTextureHandle,
    val bitmap: Bitmap,
    val padArtboardPx: Float,
    val bakeScale: Float,
    val contentHash: Int,
    val registryId: String = ""
)

/**
 * Cached single-channel alpha mask texture replacing repeated per-frame non-rectangular
 * `clipPath` rasterizations during interactive previews.
 */
data class CachedAlphaMaskTexture(
    val handle: LayerTextureHandle,
    val bitmap: Bitmap,
    val geometryHash: Int,
    val registryId: String = ""
)

/**
 * Live cache diagnostics snapshot.
 */
data class LayerCacheTelemetry(
    val cachedLayers: Int,
    val maxCachedLayers: Int,
    val cachedAlphaMasks: Int,
    val totalCachedBytes: Long,
    val staticHits: Long,
    val staticMisses: Long,
    val proxyReuseHits: Long,
    val alphaMaskHits: Long,
    val alphaMaskMisses: Long,
    val evictions: Long
)

/**
 * Access-order LRU offscreen layer & alpha-mask cache enforcing [TierBudgetConfig.maxCachedLayers].
 *
 * - Pure engine module (zero UI / Compose presentation imports).
 * - Backed by [TexturePool] so evicted or invalidated buffers are recycled immediately.
 * - Exposes explicit disposal hooks ([disposeLayer], [disposeAlphaMask], [disposeAll],
 *   [addDisposalListener]) and handle enumeration ([listActiveTextureHandles]) for Session 3.
 */
object LayerCacheManager {

    private const val MAX_ALPHA_MASKS_FLOOR = 8

    private val handleSequence = AtomicLong(1L)
    private val disposalListeners = CopyOnWriteArrayList<(LayerTextureHandle) -> Unit>()

    private val layerStates = HashMap<String, LayerCacheState>()
    private val staticLayerLru = LinkedHashMap<String, CachedStaticLayerTexture>(32, 0.75f, true)
    private val alphaMaskLru = LinkedHashMap<String, CachedAlphaMaskTexture>(16, 0.75f, true)

    private var staticHits: Long = 0L
    private var staticMisses: Long = 0L
    private var proxyReuseHits: Long = 0L
    private var alphaMaskHits: Long = 0L
    private var alphaMaskMisses: Long = 0L
    private var evictions: Long = 0L

    private val _stateSnapshot = MutableStateFlow<Map<String, LayerCacheState>>(emptyMap())
    val stateSnapshot: StateFlow<Map<String, LayerCacheState>> = _stateSnapshot.asStateFlow()

    private val tierListener: (TierBudgetConfig) -> Unit = { budget ->
        enforceTierLimits(budget.maxCachedLayers)
    }

    init {
        DeviceTierProfiler.addBudgetChangeListener(tierListener)
    }

    fun addDisposalListener(listener: (LayerTextureHandle) -> Unit) {
        disposalListeners.addIfAbsent(listener)
    }

    fun removeDisposalListener(listener: (LayerTextureHandle) -> Unit) {
        disposalListeners.remove(listener)
    }

    fun getMaxCachedLayers(): Int =
        DeviceTierProfiler.activeBudget.value.maxCachedLayers.coerceAtLeast(1)

    @Synchronized
    fun getLayerState(layerId: String): LayerCacheState =
        layerStates[layerId] ?: LayerCacheState.UNBAKED

    @Synchronized
    fun syncExternalLayerState(layerId: String, state: LayerCacheState) {
        layerStates[layerId] = state
        publishStatesLocked()
    }

    @Synchronized
    fun markDirtyProxy(layerId: String) {
        layerStates[layerId] = LayerCacheState.DIRTY_PROXY
        staticLayerLru[layerId]?.let { existing ->
            staticLayerLru[layerId] = existing.copy(
                handle = existing.handle.copy(state = LayerCacheState.DIRTY_PROXY)
            )
        }
        publishStatesLocked()
    }

    @Synchronized
    fun markDirtyProxy(layerIds: Collection<String>) {
        if (layerIds.isEmpty()) return
        for (id in layerIds) {
            layerStates[id] = LayerCacheState.DIRTY_PROXY
            staticLayerLru[id]?.let { existing ->
                staticLayerLru[id] = existing.copy(
                    handle = existing.handle.copy(state = LayerCacheState.DIRTY_PROXY)
                )
            }
        }
        publishStatesLocked()
    }

    /**
     * Zero-rasterization gesture proxy lookup: returns an existing valid baked texture for
     * [layerId] without re-rasterizing fonts, Bezier paths, or shadows during active drag/pinch.
     */
    @Synchronized
    fun getReusableProxyForInteraction(
        layerId: String,
        expectedContentHash: Int
    ): CachedStaticLayerTexture? {
        val entry = staticLayerLru[layerId] ?: return null
        if (entry.bitmap.isRecycled) {
            staticLayerLru.remove(layerId)
            layerStates[layerId] = LayerCacheState.EVICTED
            publishStatesLocked()
            return null
        }
        if (entry.contentHash == expectedContentHash) {
            proxyReuseHits++
            return entry
        }
        return null
    }

    /**
     * Returns a clean cached static layer bitmap matching [contentHash] and target dimensions,
     * or bakes once via [baker] into a pooled [Bitmap], enforcing LRU capacity from
     * [DeviceTierProfiler.activeBudget].
     */
    fun getOrBakeStaticLayer(
        layerId: String,
        contentHash: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
        padArtboardPx: Float,
        bakeScale: Float,
        isProxyPass: Boolean,
        baker: (Canvas) -> Unit
    ): CachedStaticLayerTexture {
        val maxDim = DeviceTierProfiler.activeBudget.value.maxPreviewTexturePx.coerceAtLeast(256)
        val clampedW = targetWidthPx.coerceIn(16, maxDim)
        val clampedH = targetHeightPx.coerceIn(16, maxDim)

        synchronized(this) {
            val existing = staticLayerLru[layerId]
            if (existing != null && !existing.bitmap.isRecycled) {
                val exactMatch = existing.contentHash == contentHash &&
                    existing.bitmap.width == clampedW &&
                    existing.bitmap.height == clampedH &&
                    kotlin.math.abs(existing.bakeScale - bakeScale) < 0.01f
                if (exactMatch) {
                    staticHits++
                    if (!isProxyPass && existing.handle.state != LayerCacheState.CACHED_CLEAN) {
                        val clean = existing.copy(
                            handle = existing.handle.copy(state = LayerCacheState.CACHED_CLEAN)
                        )
                        staticLayerLru[layerId] = clean
                        layerStates[layerId] = LayerCacheState.CACHED_CLEAN
                        publishStatesLocked()
                        return clean
                    }
                    return existing
                }
            }
            staticMisses++
            layerStates[layerId] = LayerCacheState.BAKING
            publishStatesLocked()
        }

        val bitmap = TexturePool.acquireBitmap(clampedW, clampedH, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bitmap)
        baker(canvas)

        val finalState = if (isProxyPass) LayerCacheState.DIRTY_PROXY else LayerCacheState.CACHED_CLEAN
        val handle = LayerTextureHandle(
            handleId = "tex_layer_${handleSequence.getAndIncrement()}",
            layerId = layerId,
            kind = LayerTextureKind.STATIC_LAYER_BITMAP,
            widthPx = bitmap.width,
            heightPx = bitmap.height,
            byteCount = bitmap.allocationByteCount.toLong(),
            bakeScale = bakeScale,
            contentHash = contentHash,
            state = finalState
        )
        val regId = ResourceDisposalRegistry.register(
            ownerId = layerId,
            kind = ResourceKind.LAYER_BITMAP,
            byteEstimate = handle.byteCount,
            label = "StaticLayer:$layerId(${bitmap.width}x${bitmap.height})",
            explicitId = handle.handleId
        ) {
            disposeLayer(layerId)
        }
        val entry = CachedStaticLayerTexture(
            handle = handle,
            bitmap = bitmap,
            padArtboardPx = padArtboardPx,
            bakeScale = bakeScale,
            contentHash = contentHash,
            registryId = regId
        )

        val disposed = ArrayList<LayerTextureHandle>(2)
        val replacedRegIds = ArrayList<String>(2)
        synchronized(this) {
            val replaced = staticLayerLru.put(layerId, entry)
            if (replaced != null && replaced.bitmap !== bitmap) {
                TexturePool.releaseBitmap(replaced.bitmap)
                if (replaced.registryId.isNotBlank() && replaced.registryId != regId) {
                    replacedRegIds.add(replaced.registryId)
                }
                disposed.add(replaced.handle.copy(state = LayerCacheState.EVICTED))
            }
            layerStates[layerId] = finalState
            evictOverflowLocked(getMaxCachedLayers(), disposed, replacedRegIds)
            publishStatesLocked()
        }
        replacedRegIds.forEach { ResourceDisposalRegistry.unregister(it) }
        notifyDisposed(disposed)
        return entry
    }

    /**
     * Returns or rasterizes a cached alpha mask texture (`ALPHA_8`) for non-rectangular layer
     * clipping during interactive previews, avoiding per-frame path rasterization overhead.
     */
    fun getOrBakeAlphaMask(
        maskKey: String,
        geometryHash: Int,
        widthPx: Int,
        heightPx: Int,
        pathProvider: () -> Path
    ): CachedAlphaMaskTexture {
        val maxDim = DeviceTierProfiler.activeBudget.value.maxPreviewTexturePx.coerceAtLeast(256)
        val clampedW = widthPx.coerceIn(16, maxDim)
        val clampedH = heightPx.coerceIn(16, maxDim)

        synchronized(this) {
            val existing = alphaMaskLru[maskKey]
            if (existing != null &&
                !existing.bitmap.isRecycled &&
                existing.geometryHash == geometryHash &&
                existing.bitmap.width == clampedW &&
                existing.bitmap.height == clampedH
            ) {
                alphaMaskHits++
                return existing
            }
            alphaMaskMisses++
        }

        val maskBitmap = TexturePool.acquireBitmap(clampedW, clampedH, Bitmap.Config.ALPHA_8)
        maskBitmap.eraseColor(Color.TRANSPARENT)
        val maskCanvas = Canvas(maskBitmap)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        maskCanvas.drawPath(pathProvider(), maskPaint)

        val handle = LayerTextureHandle(
            handleId = "tex_mask_${handleSequence.getAndIncrement()}",
            layerId = maskKey,
            kind = LayerTextureKind.ALPHA_MASK_TEXTURE,
            widthPx = maskBitmap.width,
            heightPx = maskBitmap.height,
            byteCount = maskBitmap.allocationByteCount.toLong(),
            bakeScale = 1f,
            contentHash = geometryHash,
            state = LayerCacheState.CACHED_CLEAN
        )
        val maskRegId = ResourceDisposalRegistry.register(
            ownerId = maskKey,
            kind = ResourceKind.ALPHA_MASK,
            byteEstimate = handle.byteCount,
            label = "AlphaMask:$maskKey(${maskBitmap.width}x${maskBitmap.height})",
            explicitId = handle.handleId
        ) {
            disposeAlphaMask(maskKey)
        }
        val entry = CachedAlphaMaskTexture(
            handle = handle,
            bitmap = maskBitmap,
            geometryHash = geometryHash,
            registryId = maskRegId
        )

        val disposed = ArrayList<LayerTextureHandle>(2)
        val unregisteredIds = ArrayList<String>(2)
        synchronized(this) {
            val replaced = alphaMaskLru.put(maskKey, entry)
            if (replaced != null && replaced.bitmap !== maskBitmap) {
                TexturePool.releaseBitmap(replaced.bitmap)
                if (replaced.registryId.isNotBlank() && replaced.registryId != maskRegId) {
                    unregisteredIds.add(replaced.registryId)
                }
                disposed.add(replaced.handle.copy(state = LayerCacheState.EVICTED))
            }
            val maxMasks = maxOf(MAX_ALPHA_MASKS_FLOOR, getMaxCachedLayers())
            while (alphaMaskLru.size > maxMasks) {
                val eldest = alphaMaskLru.entries.firstOrNull() ?: break
                alphaMaskLru.remove(eldest.key)
                TexturePool.releaseBitmap(eldest.value.bitmap)
                if (eldest.value.registryId.isNotBlank()) unregisteredIds.add(eldest.value.registryId)
                evictions++
                disposed.add(eldest.value.handle.copy(state = LayerCacheState.EVICTED))
            }
        }
        unregisteredIds.forEach { ResourceDisposalRegistry.unregister(it) }
        notifyDisposed(disposed)
        return entry
    }

    /**
     * Applies a cached [CachedAlphaMaskTexture] to [targetCanvas] via `DST_IN` masking.
     */
    fun applyAlphaMaskToCanvas(
        targetCanvas: Canvas,
        mask: CachedAlphaMaskTexture,
        left: Float = 0f,
        top: Float = 0f
    ) {
        if (mask.bitmap.isRecycled) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        targetCanvas.drawBitmap(mask.bitmap, left, top, paint)
    }

    /**
     * Explicit disposal hook for a single layer's baked texture and any associated alpha mask.
     */
    fun disposeLayer(layerId: String) {
        val disposed = ArrayList<LayerTextureHandle>(2)
        val regIds = ArrayList<String>(2)
        synchronized(this) {
            staticLayerLru.remove(layerId)?.let { removed ->
                TexturePool.releaseBitmap(removed.bitmap)
                if (removed.registryId.isNotBlank()) regIds.add(removed.registryId)
                disposed.add(removed.handle.copy(state = LayerCacheState.EVICTED))
            }
            alphaMaskLru.remove(layerId)?.let { removedMask ->
                TexturePool.releaseBitmap(removedMask.bitmap)
                if (removedMask.registryId.isNotBlank()) regIds.add(removedMask.registryId)
                disposed.add(removedMask.handle.copy(state = LayerCacheState.EVICTED))
            }
            layerStates[layerId] = LayerCacheState.EVICTED
            publishStatesLocked()
        }
        regIds.forEach { ResourceDisposalRegistry.unregister(it) }
        notifyDisposed(disposed)
    }

    /**
     * Explicit disposal hook for a specific cached alpha mask texture.
     */
    fun disposeAlphaMask(maskKey: String) {
        var disposed: LayerTextureHandle? = null
        var regId = ""
        synchronized(this) {
            alphaMaskLru.remove(maskKey)?.let { removed ->
                TexturePool.releaseBitmap(removed.bitmap)
                regId = removed.registryId
                disposed = removed.handle.copy(state = LayerCacheState.EVICTED)
            }
        }
        if (regId.isNotBlank()) ResourceDisposalRegistry.unregister(regId)
        disposed?.let { notifyDisposed(listOf(it)) }
    }

    /**
     * Evicts all cached layer textures and alpha masks whose owner ID is not in [visibleLayerIds].
     * Invoked during memory-pressure shedding (`onTrimMemory` / `UI_HIDDEN`).
     */
    fun evictNonVisibleLayers(visibleLayerIds: Set<String>): Int {
        val disposed = ArrayList<LayerTextureHandle>()
        val regIds = ArrayList<String>()
        var evictedLayers = 0
        synchronized(this) {
            val layerIter = staticLayerLru.entries.iterator()
            while (layerIter.hasNext()) {
                val (layerId, entry) = layerIter.next()
                if (layerId !in visibleLayerIds) {
                    layerIter.remove()
                    TexturePool.releaseBitmap(entry.bitmap)
                    if (entry.registryId.isNotBlank()) regIds.add(entry.registryId)
                    layerStates[layerId] = LayerCacheState.EVICTED
                    evictions++
                    evictedLayers++
                    disposed.add(entry.handle.copy(state = LayerCacheState.EVICTED))
                }
            }
            val maskIter = alphaMaskLru.entries.iterator()
            while (maskIter.hasNext()) {
                val (maskKey, maskEntry) = maskIter.next()
                if (maskKey !in visibleLayerIds) {
                    maskIter.remove()
                    TexturePool.releaseBitmap(maskEntry.bitmap)
                    if (maskEntry.registryId.isNotBlank()) regIds.add(maskEntry.registryId)
                    evictions++
                    disposed.add(maskEntry.handle.copy(state = LayerCacheState.EVICTED))
                }
            }
            if (disposed.isNotEmpty()) {
                publishStatesLocked()
            }
        }
        regIds.forEach { ResourceDisposalRegistry.unregister(it) }
        notifyDisposed(disposed)
        return evictedLayers
    }

    /**
     * Explicit full disposal hook (Session 3 memory pressure / project close / WebGL context loss).
     */
    fun disposeAll() {
        val disposed = ArrayList<LayerTextureHandle>()
        val regIds = ArrayList<String>()
        synchronized(this) {
            for ((layerId, entry) in staticLayerLru) {
                TexturePool.releaseBitmap(entry.bitmap)
                if (entry.registryId.isNotBlank()) regIds.add(entry.registryId)
                layerStates[layerId] = LayerCacheState.EVICTED
                disposed.add(entry.handle.copy(state = LayerCacheState.EVICTED))
            }
            staticLayerLru.clear()

            for ((_, maskEntry) in alphaMaskLru) {
                TexturePool.releaseBitmap(maskEntry.bitmap)
                if (maskEntry.registryId.isNotBlank()) regIds.add(maskEntry.registryId)
                disposed.add(maskEntry.handle.copy(state = LayerCacheState.EVICTED))
            }
            alphaMaskLru.clear()
            publishStatesLocked()
        }
        regIds.forEach { ResourceDisposalRegistry.unregister(it) }
        notifyDisposed(disposed)
    }

    /**
     * Enforces an updated [maxCachedLayers] ceiling immediately when [DeviceTier] changes.
     */
    fun enforceTierLimits(maxCachedLayers: Int = getMaxCachedLayers()) {
        val disposed = ArrayList<LayerTextureHandle>()
        val regIds = ArrayList<String>()
        synchronized(this) {
            evictOverflowLocked(maxCachedLayers.coerceAtLeast(1), disposed, regIds)
            val maxMasks = maxOf(MAX_ALPHA_MASKS_FLOOR, maxCachedLayers.coerceAtLeast(1))
            while (alphaMaskLru.size > maxMasks) {
                val eldest = alphaMaskLru.entries.firstOrNull() ?: break
                alphaMaskLru.remove(eldest.key)
                TexturePool.releaseBitmap(eldest.value.bitmap)
                if (eldest.value.registryId.isNotBlank()) regIds.add(eldest.value.registryId)
                evictions++
                disposed.add(eldest.value.handle.copy(state = LayerCacheState.EVICTED))
            }
            if (disposed.isNotEmpty()) {
                publishStatesLocked()
            }
        }
        regIds.forEach { ResourceDisposalRegistry.unregister(it) }
        notifyDisposed(disposed)
    }

    @Synchronized
    fun cachedLayerCount(): Int = staticLayerLru.size

    @Synchronized
    fun cachedAlphaMaskCount(): Int = alphaMaskLru.size

    @Synchronized
    fun listActiveTextureHandles(): List<LayerTextureHandle> {
        val out = ArrayList<LayerTextureHandle>(staticLayerLru.size + alphaMaskLru.size)
        for (entry in staticLayerLru.values) {
            if (!entry.bitmap.isRecycled) out.add(entry.handle)
        }
        for (mask in alphaMaskLru.values) {
            if (!mask.bitmap.isRecycled) out.add(mask.handle)
        }
        return out
    }

    @Synchronized
    fun getTelemetry(): LayerCacheTelemetry {
        var totalBytes = 0L
        for (entry in staticLayerLru.values) {
            if (!entry.bitmap.isRecycled) totalBytes += entry.handle.byteCount
        }
        for (mask in alphaMaskLru.values) {
            if (!mask.bitmap.isRecycled) totalBytes += mask.handle.byteCount
        }
        return LayerCacheTelemetry(
            cachedLayers = staticLayerLru.size,
            maxCachedLayers = getMaxCachedLayers(),
            cachedAlphaMasks = alphaMaskLru.size,
            totalCachedBytes = totalBytes,
            staticHits = staticHits,
            staticMisses = staticMisses,
            proxyReuseHits = proxyReuseHits,
            alphaMaskHits = alphaMaskHits,
            alphaMaskMisses = alphaMaskMisses,
            evictions = evictions
        )
    }

    private fun evictOverflowLocked(
        limit: Int,
        disposedOut: MutableList<LayerTextureHandle>,
        regIdsOut: MutableList<String> = mutableListOf()
    ) {
        while (staticLayerLru.size > limit) {
            val eldest = staticLayerLru.entries.firstOrNull() ?: break
            staticLayerLru.remove(eldest.key)
            TexturePool.releaseBitmap(eldest.value.bitmap)
            if (eldest.value.registryId.isNotBlank()) regIdsOut.add(eldest.value.registryId)
            layerStates[eldest.key] = LayerCacheState.EVICTED
            evictions++
            disposedOut.add(eldest.value.handle.copy(state = LayerCacheState.EVICTED))
        }
    }

    private fun publishStatesLocked() {
        _stateSnapshot.value = HashMap(layerStates)
    }

    private fun notifyDisposed(handles: List<LayerTextureHandle>) {
        if (handles.isEmpty()) return
        for (handle in handles) {
            for (listener in disposalListeners) {
                runCatching { listener(handle) }
            }
        }
    }

    internal fun resetForTest() {
        disposeAll()
        synchronized(this) {
            layerStates.clear()
            staticHits = 0L
            staticMisses = 0L
            proxyReuseHits = 0L
            alphaMaskHits = 0L
            alphaMaskMisses = 0L
            evictions = 0L
            _stateSnapshot.value = emptyMap()
        }
    }
}
