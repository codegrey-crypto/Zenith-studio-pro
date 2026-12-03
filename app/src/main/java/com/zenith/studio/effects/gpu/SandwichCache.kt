package com.zenith.studio.effects.gpu

import android.graphics.Rect
import android.graphics.RectF
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.effects.blending.BlendModeCatalog
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 3-Layer Sandwich Cache Partition Plan for interactive editing of a single active layer.
 *
 * Compositing invariant:
 * - [bottomLayers]: all layers strictly below the active layer (flattened once into `BottomCache`).
 * - [activeLayer]: the actively dragged/scrubbed layer (rendered live each frame over `BottomCache`,
 *   even when [activeLayer] itself uses a non-normal blend mode!).
 * - [topCacheLayers]: consecutive layers above [activeLayer] that are BOTH associative
 *   (`NORMAL` / `SOURCE_OVER` with no backdrop-sampling effect). Flattening halts strictly BEFORE
 *   the first upper layer that has a non-associative blend mode (e.g., `MULTIPLY`, `SCREEN`,
 *   `OVERLAY`, `COLOR_DODGE`, `DIFFERENCE`, `COLOR`, etc.) or a backdrop-sampling effect
 *   (`glass_morphism`, `reeded_glass`).
 * - [liveTopLayers]: that backdrop-dependent layer and every layer above it, composited live over
 *   the current canvas state so mathematical compositing order is 100% preserved!
 */
data class SandwichPlan(
    val activeIndex: Int,
    val bottomLayers: List<LayerModel>,
    val activeLayer: LayerModel?,
    val topCacheLayers: List<LayerModel>,
    val liveTopLayers: List<LayerModel>,
    val canUseSandwich: Boolean
)

object SandwichCache {

    /**
     * Computes a mathematically exact 3-Layer Sandwich partition for [artboard] when editing
     * [activeLayerId].
     */
    fun planSandwich(artboard: ArtboardModel, activeLayerId: String?): SandwichPlan {
        if (activeLayerId.isNullOrBlank()) {
            return SandwichPlan(
                activeIndex = -1,
                bottomLayers = emptyList(),
                activeLayer = null,
                topCacheLayers = emptyList(),
                liveTopLayers = emptyList(),
                canUseSandwich = false
            )
        }
        val layers = artboard.layers
        val activeIdx = layers.indexOfFirst { it.id == activeLayerId }
        if (activeIdx < 0) {
            return SandwichPlan(
                activeIndex = -1,
                bottomLayers = emptyList(),
                activeLayer = null,
                topCacheLayers = emptyList(),
                liveTopLayers = emptyList(),
                canUseSandwich = false
            )
        }

        val active = layers[activeIdx]
        val bottom = layers.subList(0, activeIdx)
        val above = if (activeIdx + 1 < layers.size) {
            layers.subList(activeIdx + 1, layers.size)
        } else {
            emptyList()
        }

        // Halt TopCache strictly BEFORE the first visible backdrop-dependent or masked upper layer
        var splitAboveIdx = above.size
        for (i in above.indices) {
            val upper = above[i]
            val isMaskedUpper = upper.effectiveMaskMode() != com.zenith.studio.data.models.LayerMaskMode.NONE
            if (upper.visible && upper.opacity > 0.002f &&
                (BlendModeCatalog.isBackdropDependentLayer(upper) || isMaskedUpper)
            ) {
                splitAboveIdx = i
                break
            }
        }
        val topCache = above.subList(0, splitAboveIdx)
        val liveTop = above.subList(splitAboveIdx, above.size)

        val hasVisibleBottom = bottom.any { it.visible && it.opacity > 0.002f }
        val hasVisibleTopCache = topCache.any { it.visible && it.opacity > 0.002f }
        return SandwichPlan(
            activeIndex = activeIdx,
            bottomLayers = bottom,
            activeLayer = active,
            topCacheLayers = topCache,
            liveTopLayers = liveTop,
            canUseSandwich = hasVisibleBottom || hasVisibleTopCache
        )
    }

    /**
     * Computes a stable signature for a list of static layers to detect when `BottomCache` or
     * `TopCache` must be invalidated.
     */
    fun computePartitionSignature(
        layers: List<LayerModel>,
        artboardWidth: Int,
        artboardHeight: Int,
        backgroundColorArgb: Long,
        includeBackground: Boolean
    ): Long {
        var h = 1469598103934665603L
        fun mix(v: Long) {
            h = (h xor v) * 1099598103934665603L
        }
        mix(artboardWidth.toLong())
        mix(artboardHeight.toLong())
        if (includeBackground) mix(backgroundColorArgb)
        mix(layers.size.toLong())
        for (layer in layers) {
            mix(layer.id.hashCode().toLong())
            mix(layer.hashCode().toLong())
        }
        return h
    }
}

/**
 * Tier-3 Spatial Dirty-Tile Bitmask (`LongArray` 64-bit chunks) for scissor-clamped partial repaints
 * during localized brush strokes, vector handles, or single-layer drags.
 */
class DirtyTileTracker(
    val widthPx: Int,
    val heightPx: Int,
    val tileSizePx: Int = 128
) {
    val cols: Int = ceil(widthPx.coerceAtLeast(1).toDouble() / tileSizePx).toInt().coerceAtLeast(1)
    val rows: Int = ceil(heightPx.coerceAtLeast(1).toDouble() / tileSizePx).toInt().coerceAtLeast(1)
    private val totalTiles: Int = cols * rows
    private val maskWords = LongArray((totalTiles + 63) / 64)

    fun markDirtyRect(rect: RectF) {
        if (rect.isEmpty) return
        val minCol = floor(rect.left / tileSizePx).toInt().coerceIn(0, cols - 1)
        val maxCol = floor((rect.right - 0.001f) / tileSizePx).toInt().coerceIn(0, cols - 1)
        val minRow = floor(rect.top / tileSizePx).toInt().coerceIn(0, rows - 1)
        val maxRow = floor((rect.bottom - 0.001f) / tileSizePx).toInt().coerceIn(0, rows - 1)
        for (r in minRow..maxRow) {
            val rowBase = r * cols
            for (c in minCol..maxCol) {
                val idx = rowBase + c
                maskWords[idx ushr 6] = maskWords[idx ushr 6] or (1L shl (idx and 63))
            }
        }
    }

    fun markAllDirty() {
        for (i in 0 until totalTiles) {
            maskWords[i ushr 6] = maskWords[i ushr 6] or (1L shl (i and 63))
        }
    }

    fun isTileDirty(col: Int, row: Int): Boolean {
        if (col !in 0 until cols || row !in 0 until rows) return false
        val idx = row * cols + col
        return (maskWords[idx ushr 6] and (1L shl (idx and 63))) != 0L
    }

    fun hasDirtyTiles(): Boolean {
        for (w in maskWords) {
            if (w != 0L) return true
        }
        return false
    }

    fun dirtyTileCount(): Int {
        var count = 0
        for (w in maskWords) {
            count += java.lang.Long.bitCount(w)
        }
        return count
    }

    fun getDirtyBounds(): Rect? {
        if (!hasDirtyTiles()) return null
        var minC = cols
        var maxC = -1
        var minR = rows
        var maxR = -1
        for (r in 0 until rows) {
            val rowBase = r * cols
            for (c in 0 until cols) {
                val idx = rowBase + c
                if ((maskWords[idx ushr 6] and (1L shl (idx and 63))) != 0L) {
                    if (c < minC) minC = c
                    if (c > maxC) maxC = c
                    if (r < minR) minR = r
                    if (r > maxR) maxR = r
                }
            }
        }
        if (maxC < minC || maxR < minR) return null
        return Rect(
            (minC * tileSizePx).coerceIn(0, widthPx),
            (minR * tileSizePx).coerceIn(0, heightPx),
            ((maxC + 1) * tileSizePx).coerceIn(0, widthPx),
            ((maxR + 1) * tileSizePx).coerceIn(0, heightPx)
        )
    }

    fun clear() {
        maskWords.fill(0L)
    }
}
