package com.zenith.studio.effects.memory

import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.HardwareBuffer
import android.os.Build
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicInteger

/**
 * Live memory and cache telemetry for the Operate-Mode Performance HUD & VRAM Budget Badge.
 */
data class PoolTelemetry(
    val pooledBytes: Long,
    val activeBytes: Long,
    val budgetBytes: Long,
    val bucketCount: Int,
    val totalHits: Long,
    val totalMisses: Long
) {
    val totalTrackedBytes: Long get() = pooledBytes + activeBytes
    val usageFraction: Float
        get() = if (budgetBytes <= 0L) 0f else (totalTrackedBytes.toFloat() / budgetBytes.toFloat()).coerceIn(0f, 1.5f)
}

/**
 * Reference-counted handle wrapping a 64px-bucketed [Bitmap] backing allocation.
 *
 * Consumers render only into the active `(0..logicalWidth, 0..logicalHeight)` subregion and sample
 * using `(uvScaleX, uvScaleY)` so resizing during live scrubbing reuses existing buckets without
 * triggering VRAM/heap churn.
 */
class PooledBitmapHandle internal constructor(
    val bitmap: Bitmap,
    val logicalWidth: Int,
    val logicalHeight: Int,
    val bucketWidth: Int,
    val bucketHeight: Int,
    private val onReleaseToPool: (Bitmap) -> Unit
) {
    val uvScaleX: Float = (logicalWidth.toFloat() / bucketWidth.coerceAtLeast(1).toFloat()).coerceIn(0.01f, 1f)
    val uvScaleY: Float = (logicalHeight.toFloat() / bucketHeight.coerceAtLeast(1).toFloat()).coerceIn(0.01f, 1f)

    private val refCountAtomic = AtomicInteger(1)

    val refCount: Int get() = refCountAtomic.get()
    val isReleased: Boolean get() = refCountAtomic.get() <= 0
    val byteCount: Long get() = if (bitmap.isRecycled) 0L else bitmap.allocationByteCount.toLong()

    fun retain(): PooledBitmapHandle {
        while (true) {
            val current = refCountAtomic.get()
            if (current <= 0) return this
            if (refCountAtomic.compareAndSet(current, current + 1)) {
                return this
            }
        }
    }

    fun release() {
        while (true) {
            val current = refCountAtomic.get()
            if (current <= 0) return
            if (refCountAtomic.compareAndSet(current, current - 1)) {
                if (current == 1) {
                    onReleaseToPool(bitmap)
                }
                return
            }
        }
    }
}

/**
 * Reference-Counted, 64px-Bucketed Texture & Ping-Pong Buffer Pool.
 *
 * Features:
 * - **64px Dimension Bucketing**: rounds requested dimensions up to multiples of 64 px so
 *   continuous layer/viewport resizing reuses pooled buffers with zero GC churn.
 * - **Reference-Counted Handles**: supports shared DAG prefix cache entries without premature recycling.
 * - **Tier-Calibrated VRAM Budget**: enforces hardware-tier byte ceilings (`64 MB / 128 MB / 256 MB`)
 *   with LRU eviction of unassigned buffers.
 * - **Deterministic Pressure Purging**: [purgeUnassigned] responds immediately to Android
 *   `onTrimMemory` / `onLowMemory` callbacks.
 */
object TexturePool {

    const val BUCKET_ALIGNMENT_PX = 64
    private const val MAX_POOLED_BITMAPS = 24
    private const val DEFAULT_BUDGET_BYTES = 128L * 1024L * 1024L

    private val bitmapPool = ConcurrentLinkedDeque<Bitmap>()
    private val bucketPool = LinkedHashMap<Long, ArrayDeque<Bitmap>>()

    private var vramBudgetBytes: Long = DEFAULT_BUDGET_BYTES
    private var pooledBytes: Long = 0L
    private var activeHandleBytes: Long = 0L
    private var totalHits: Long = 0L
    private var totalMisses: Long = 0L

    // Persistent Ping-Pong Pair for zero-allocation multi-pass slider scrubbing
    private var pingBitmap: Bitmap? = null
    private var pongBitmap: Bitmap? = null
    private var alphaPingBitmap: Bitmap? = null
    private var alphaPongBitmap: Bitmap? = null

    private var hardwarePingBuffer: HardwareBuffer? = null
    private var hardwarePongBuffer: HardwareBuffer? = null

    /**
     * Rounds [px] up to the nearest multiple of [BUCKET_ALIGNMENT_PX] (64 px), clamped to `[64, 4096]`.
     */
    fun bucketDimension(px: Int): Int {
        val clamped = px.coerceIn(1, 4096)
        return (((clamped + BUCKET_ALIGNMENT_PX - 1) / BUCKET_ALIGNMENT_PX) * BUCKET_ALIGNMENT_PX)
            .coerceIn(BUCKET_ALIGNMENT_PX, 4096)
    }

    private fun bucketKey(bucketW: Int, bucketH: Int, config: Bitmap.Config): Long {
        return (bucketW.toLong() shl 20) or (bucketH.toLong() shl 4) or (config.ordinal.toLong() and 0xFL)
    }

    @Synchronized
    fun configureVramBudgetBytes(budgetBytes: Long) {
        vramBudgetBytes = budgetBytes.coerceIn(32L * 1024L * 1024L, 512L * 1024L * 1024L)
        enforceBudgetLocked()
    }

    /**
     * Acquires a reference-counted 64px-bucketed [PooledBitmapHandle] for ROI / DAG effect stages.
     */
    @Synchronized
    fun acquireBucketedHandle(
        logicalWidth: Int,
        logicalHeight: Int,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888
    ): PooledBitmapHandle {
        val safeLogicalW = logicalWidth.coerceIn(1, 4096)
        val safeLogicalH = logicalHeight.coerceIn(1, 4096)
        val bucketW = bucketDimension(safeLogicalW)
        val bucketH = bucketDimension(safeLogicalH)
        val key = bucketKey(bucketW, bucketH, config)

        val queue = bucketPool[key]
        var bitmap: Bitmap? = null
        if (queue != null) {
            while (queue.isNotEmpty() && bitmap == null) {
                val candidate = queue.removeFirst()
                if (!candidate.isRecycled && candidate.width == bucketW && candidate.height == bucketH) {
                    pooledBytes = (pooledBytes - candidate.allocationByteCount.toLong()).coerceAtLeast(0L)
                    candidate.eraseColor(Color.TRANSPARENT)
                    bitmap = candidate
                    totalHits++
                }
            }
            if (queue.isEmpty()) {
                bucketPool.remove(key)
            }
        }

        if (bitmap == null) {
            totalMisses++
            bitmap = Bitmap.createBitmap(bucketW, bucketH, config)
        }

        val bytes = bitmap.allocationByteCount.toLong()
        activeHandleBytes += bytes
        return PooledBitmapHandle(
            bitmap = bitmap,
            logicalWidth = safeLogicalW,
            logicalHeight = safeLogicalH,
            bucketWidth = bucketW,
            bucketHeight = bucketH,
            onReleaseToPool = { releasedBmp -> returnBucketedBitmap(releasedBmp, key, bytes) }
        )
    }

    @Synchronized
    private fun returnBucketedBitmap(bitmap: Bitmap, key: Long, bytes: Long) {
        activeHandleBytes = (activeHandleBytes - bytes).coerceAtLeast(0L)
        if (bitmap.isRecycled || !bitmap.isMutable) return
        if (bytes > vramBudgetBytes / 3L) {
            runCatching { bitmap.recycle() }
            return
        }
        val queue = bucketPool.getOrPut(key) { ArrayDeque() }
        if (queue.size < 4 && (pooledBytes + bytes) <= vramBudgetBytes) {
            queue.addLast(bitmap)
            pooledBytes += bytes
            enforceBudgetLocked()
        } else {
            runCatching { bitmap.recycle() }
        }
    }

    /**
     * Acquires a recycled [Bitmap] matching exact [width], [height], and [config], or allocates
     * a new buffer if none is available in the pool. Preserved for backward compatibility with
     * exact-size Canvas callers.
     */
    @Synchronized
    fun acquireBitmap(
        width: Int,
        height: Int,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888
    ): Bitmap {
        val safeW = width.coerceIn(16, 4096)
        val safeH = height.coerceIn(16, 4096)
        val iterator = bitmapPool.iterator()
        while (iterator.hasNext()) {
            val candidate = iterator.next()
            if (candidate.isRecycled) {
                iterator.remove()
                continue
            }
            if (candidate.width == safeW && candidate.height == safeH && candidate.config == config) {
                iterator.remove()
                pooledBytes = (pooledBytes - candidate.allocationByteCount.toLong()).coerceAtLeast(0L)
                candidate.eraseColor(Color.TRANSPARENT)
                totalHits++
                return candidate
            }
        }
        totalMisses++
        return Bitmap.createBitmap(safeW, safeH, config)
    }

    /**
     * Returns a [Bitmap] back to the pool for subsequent frames without triggering GC,
     * or immediately recycles it when the pool or VRAM cap is full.
     */
    @Synchronized
    fun releaseBitmap(bitmap: Bitmap?) {
        if (bitmap == null || bitmap.isRecycled) return
        if (bitmap === pingBitmap || bitmap === pongBitmap ||
            bitmap === alphaPingBitmap || bitmap === alphaPongBitmap
        ) {
            return
        }
        val bytes = bitmap.allocationByteCount.toLong()
        if (bitmap.isMutable &&
            bitmapPool.size < MAX_POOLED_BITMAPS &&
            bytes <= 16L * 1024L * 1024L &&
            (pooledBytes + bytes) <= vramBudgetBytes
        ) {
            bitmapPool.addLast(bitmap)
            pooledBytes += bytes
            enforceBudgetLocked()
        } else {
            runCatching {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
    }

    @Synchronized
    fun recycleBitmapImmediate(bitmap: Bitmap?) {
        if (bitmap == null || bitmap.isRecycled) return
        if (bitmap === pingBitmap || bitmap === pongBitmap ||
            bitmap === alphaPingBitmap || bitmap === alphaPongBitmap
        ) {
            return
        }
        if (bitmapPool.remove(bitmap)) {
            pooledBytes = (pooledBytes - bitmap.allocationByteCount.toLong()).coerceAtLeast(0L)
        }
        runCatching {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    /**
     * Returns a persistent, pre-allocated Ping-Pong [Bitmap] pair of at least [minWidth] x [minHeight].
     */
    @Synchronized
    fun acquirePingPongPair(
        minWidth: Int,
        minHeight: Int,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888
    ): Pair<Bitmap, Bitmap> {
        val targetW = bucketDimension(minWidth.coerceIn(32, 2048))
        val targetH = bucketDimension(minHeight.coerceIn(32, 2048))

        if (config == Bitmap.Config.ALPHA_8) {
            var aPing = alphaPingBitmap
            var aPong = alphaPongBitmap
            if (aPing == null || aPing.isRecycled || aPing.width < targetW || aPing.height < targetH) {
                val allocW = maxOf(targetW, 256)
                val allocH = maxOf(targetH, 256)
                runCatching { if (aPing != null && !aPing.isRecycled) aPing.recycle() }
                runCatching { if (aPong != null && !aPong.isRecycled) aPong.recycle() }
                aPing = Bitmap.createBitmap(allocW, allocH, Bitmap.Config.ALPHA_8)
                aPong = Bitmap.createBitmap(allocW, allocH, Bitmap.Config.ALPHA_8)
                alphaPingBitmap = aPing
                alphaPongBitmap = aPong
            } else {
                aPing.eraseColor(Color.TRANSPARENT)
                aPong?.eraseColor(Color.TRANSPARENT)
            }
            return Pair(aPing!!, aPong!!)
        }

        var ping = pingBitmap
        var pong = pongBitmap
        if (ping == null || ping.isRecycled || pong == null || pong.isRecycled ||
            ping.width < targetW || ping.height < targetH
        ) {
            val allocW = maxOf(targetW, 256)
            val allocH = maxOf(targetH, 256)
            runCatching { if (ping != null && !ping.isRecycled) ping.recycle() }
            runCatching { if (pong != null && !pong.isRecycled) pong.recycle() }
            ping = Bitmap.createBitmap(allocW, allocH, Bitmap.Config.ARGB_8888)
            pong = Bitmap.createBitmap(allocW, allocH, Bitmap.Config.ARGB_8888)
            pingBitmap = ping
            pongBitmap = pong
        } else {
            ping.eraseColor(Color.TRANSPARENT)
            pong.eraseColor(Color.TRANSPARENT)
        }
        return Pair(ping, pong)
    }

    @Synchronized
    fun acquireHardwarePingPongPair(width: Int, height: Int): Pair<HardwareBuffer, HardwareBuffer>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val safeW = bucketDimension(width.coerceIn(32, 4096))
        val safeH = bucketDimension(height.coerceIn(32, 4096))
        return runCatching {
            val existingPing = hardwarePingBuffer
            val existingPong = hardwarePongBuffer
            if (existingPing != null && !existingPing.isClosed &&
                existingPong != null && !existingPong.isClosed &&
                existingPing.width == safeW && existingPing.height == safeH
            ) {
                return Pair(existingPing, existingPong)
            }
            existingPing?.close()
            existingPong?.close()
            val usage = HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or
                HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or
                HardwareBuffer.USAGE_CPU_READ_OFTEN
            val newPing = HardwareBuffer.create(safeW, safeH, HardwareBuffer.RGBA_8888, 1, usage)
            val newPong = HardwareBuffer.create(safeW, safeH, HardwareBuffer.RGBA_8888, 1, usage)
            hardwarePingBuffer = newPing
            hardwarePongBuffer = newPong
            Pair(newPing, newPong)
        }.getOrNull()
    }

    /**
     * Immediately frees all unassigned pooled buffers in response to Android `onTrimMemory` /
     * `onLowMemory` pressure while keeping currently retained [PooledBitmapHandle] allocations safe.
     */
    @Synchronized
    fun purgeUnassigned() {
        while (bitmapPool.isNotEmpty()) {
            val bmp = bitmapPool.pollFirst()
            runCatching {
                if (bmp != null && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
        }
        for (queue in bucketPool.values) {
            while (queue.isNotEmpty()) {
                val bmp = queue.removeFirst()
                runCatching {
                    if (!bmp.isRecycled) {
                        bmp.recycle()
                    }
                }
            }
        }
        bucketPool.clear()
        pooledBytes = 0L
    }

    @Synchronized
    fun trimMemory() {
        purgeUnassigned()
        runCatching { if (pingBitmap != null && !pingBitmap!!.isRecycled) pingBitmap!!.recycle() }
        runCatching { if (pongBitmap != null && !pongBitmap!!.isRecycled) pongBitmap!!.recycle() }
        runCatching { if (alphaPingBitmap != null && !alphaPingBitmap!!.isRecycled) alphaPingBitmap!!.recycle() }
        runCatching { if (alphaPongBitmap != null && !alphaPongBitmap!!.isRecycled) alphaPongBitmap!!.recycle() }
        pingBitmap = null
        pongBitmap = null
        alphaPingBitmap = null
        alphaPongBitmap = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                hardwarePingBuffer?.close()
                hardwarePongBuffer?.close()
            }
            hardwarePingBuffer = null
            hardwarePongBuffer = null
        }
    }

    private fun enforceBudgetLocked() {
        while ((pooledBytes + activeHandleBytes) > vramBudgetBytes) {
            val evictedExact = bitmapPool.pollFirst()
            if (evictedExact != null) {
                val bytes = if (evictedExact.isRecycled) 0L else evictedExact.allocationByteCount.toLong()
                pooledBytes = (pooledBytes - bytes).coerceAtLeast(0L)
                runCatching { if (!evictedExact.isRecycled) evictedExact.recycle() }
                continue
            }
            val firstEntry = bucketPool.entries.firstOrNull() ?: break
            val queue = firstEntry.value
            val evictedBucket = if (queue.isNotEmpty()) queue.removeFirst() else null
            if (queue.isEmpty()) {
                bucketPool.remove(firstEntry.key)
            }
            if (evictedBucket != null) {
                val bytes = if (evictedBucket.isRecycled) 0L else evictedBucket.allocationByteCount.toLong()
                pooledBytes = (pooledBytes - bytes).coerceAtLeast(0L)
                runCatching { if (!evictedBucket.isRecycled) evictedBucket.recycle() }
            }
        }
    }

    @Synchronized
    fun pooledCount(): Int = bitmapPool.size + bucketPool.values.sumOf { it.size }

    @Synchronized
    fun getTelemetry(): PoolTelemetry {
        val persistentBytes = listOfNotNull(pingBitmap, pongBitmap, alphaPingBitmap, alphaPongBitmap)
            .filter { !it.isRecycled }
            .sumOf { it.allocationByteCount.toLong() }
        return PoolTelemetry(
            pooledBytes = pooledBytes + persistentBytes,
            activeBytes = activeHandleBytes,
            budgetBytes = vramBudgetBytes,
            bucketCount = bucketPool.size + if (bitmapPool.isNotEmpty()) 1 else 0,
            totalHits = totalHits,
            totalMisses = totalMisses
        )
    }

    @Synchronized
    internal fun resetMetricsForTest() {
        trimMemory()
        activeHandleBytes = 0L
        totalHits = 0L
        totalMisses = 0L
        vramBudgetBytes = DEFAULT_BUDGET_BYTES
    }
}
