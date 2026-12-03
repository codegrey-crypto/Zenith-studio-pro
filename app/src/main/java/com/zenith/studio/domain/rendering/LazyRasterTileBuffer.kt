package com.zenith.studio.domain.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Lazy `256×256` tiled offscreen raster buffer.
 *
 * Allocates offscreen tile bitmaps ONLY where strokes actually touch the canvas, keeping RAM
 * usage minimal on entry-level and mid-range Android devices even on large 4K artboards.
 * Tracks dirty tiles and dirty bounding rectangles for clipped VSync viewport compositing
 * and memory-light Undo tile deltas.
 */
class LazyRasterTileBuffer(
    val widthPx: Int,
    val heightPx: Int,
    val tileSizePx: Int = DEFAULT_TILE_SIZE_PX,
    val defaultFillColor: Int = Color.TRANSPARENT
) {
    companion object {
        const val DEFAULT_TILE_SIZE_PX = 256

        fun packTileKey(tx: Int, ty: Int): Long =
            (tx.toLong() shl 32) or (ty.toLong() and 0xFFFFFFFFL)

        fun unpackTileX(key: Long): Int = (key shr 32).toInt()
        fun unpackTileY(key: Long): Int = key.toInt()
    }

    private val tiles = HashMap<Long, Bitmap>()
    private val dirtyTileKeys = HashSet<Long>()
    private val dirtyRectBounds = RectF()
    private var hasDirtyRect = false

    val allocatedTileCount: Int
        get() = tiles.size

    val allocatedByteCount: Long
        get() = tiles.values.sumOf { it.allocationByteCount.toLong() }

    val cols: Int
        get() = ((widthPx + tileSizePx - 1) / tileSizePx).coerceAtLeast(1)

    val rows: Int
        get() = ((heightPx + tileSizePx - 1) / tileSizePx).coerceAtLeast(1)

    fun hasTile(tx: Int, ty: Int): Boolean = tiles.containsKey(packTileKey(tx, ty))

    fun getOrAllocateTile(tx: Int, ty: Int): Bitmap {
        val key = packTileKey(tx, ty)
        tiles[key]?.let { existing ->
            if (!existing.isRecycled) return existing
        }
        val bmp = Bitmap.createBitmap(tileSizePx, tileSizePx, Bitmap.Config.ARGB_8888)
        if (defaultFillColor != Color.TRANSPARENT) {
            bmp.eraseColor(defaultFillColor)
        }
        tiles[key] = bmp
        return bmp
    }

    /**
     * Stamps [strokeLayer] (positioned at [strokeBounds] in buffer coordinates) into ONLY the
     * `256×256` tiles intersected by [strokeBounds], allocating missing tiles lazily and
     * recording dirty tile keys + dirty rect for incremental compositing / undo deltas.
     */
    fun flattenIntoTouchedTiles(
        strokeLayer: Bitmap,
        strokeBounds: RectF,
        compositePaint: Paint
    ): Set<Long> {
        val left = max(0f, strokeBounds.left)
        val top = max(0f, strokeBounds.top)
        val right = min(widthPx.toFloat(), strokeBounds.right)
        val bottom = min(heightPx.toFloat(), strokeBounds.bottom)
        if (right <= left || bottom <= top) return emptySet()

        val minTx = floor(left / tileSizePx).toInt().coerceIn(0, cols - 1)
        val maxTx = floor((right - 0.001f) / tileSizePx).toInt().coerceIn(0, cols - 1)
        val minTy = floor(top / tileSizePx).toInt().coerceIn(0, rows - 1)
        val maxTy = floor((bottom - 0.001f) / tileSizePx).toInt().coerceIn(0, rows - 1)

        val touched = HashSet<Long>()
        val srcRect = Rect()
        val dstRect = Rect()
        val strokeLeftInt = kotlin.math.round(strokeBounds.left).toInt()
        val strokeTopInt = kotlin.math.round(strokeBounds.top).toInt()
        val strokeRightInt = strokeLeftInt + strokeLayer.width
        val strokeBottomInt = strokeTopInt + strokeLayer.height

        for (ty in minTy..maxTy) {
            val tileTop = ty * tileSizePx
            val tileBottom = tileTop + tileSizePx
            val interTop = max(tileTop, strokeTopInt)
            val interBottom = min(tileBottom, strokeBottomInt)
            if (interBottom <= interTop) continue

            for (tx in minTx..maxTx) {
                val tileLeft = tx * tileSizePx
                val tileRight = tileLeft + tileSizePx
                val interLeft = max(tileLeft, strokeLeftInt)
                val interRight = min(tileRight, strokeRightInt)
                if (interRight <= interLeft) continue

                val tileBmp = getOrAllocateTile(tx, ty)
                val tileCanvas = Canvas(tileBmp)
                srcRect.set(
                    interLeft - strokeLeftInt,
                    interTop - strokeTopInt,
                    interRight - strokeLeftInt,
                    interBottom - strokeTopInt
                )
                dstRect.set(
                    interLeft - tileLeft,
                    interTop - tileTop,
                    interRight - tileLeft,
                    interBottom - tileTop
                )
                tileCanvas.drawBitmap(strokeLayer, srcRect, dstRect, compositePaint)

                val key = packTileKey(tx, ty)
                touched.add(key)
                dirtyTileKeys.add(key)
            }
        }
        if (!hasDirtyRect) {
            dirtyRectBounds.set(left, top, right, bottom)
            hasDirtyRect = true
        } else {
            dirtyRectBounds.union(left, top, right, bottom)
        }
        return touched
    }

    /**
     * Composites only allocated tiles (clipped to [visibleViewportRect] if provided) onto [targetCanvas].
     * When [defaultFillColor] is non-transparent (e.g. an opaque white alpha mask), unallocated cells
     * draw the default fill while allocated cells draw their exact tile bitmap so erased holes stay transparent.
     */
    fun drawToCanvas(
        targetCanvas: Canvas,
        visibleViewportRect: RectF? = null,
        paint: Paint? = null
    ) {
        val tileRect = RectF()
        if (defaultFillColor != Color.TRANSPARENT) {
            val fillPaint = Paint().apply { color = defaultFillColor }
            for (ty in 0 until rows) {
                val oy = (ty * tileSizePx).toFloat()
                val cellBottom = min(heightPx.toFloat(), oy + tileSizePx)
                for (tx in 0 until cols) {
                    val ox = (tx * tileSizePx).toFloat()
                    val cellRight = min(widthPx.toFloat(), ox + tileSizePx)
                    tileRect.set(ox, oy, cellRight, cellBottom)
                    if (visibleViewportRect != null && !RectF.intersects(tileRect, visibleViewportRect)) {
                        continue
                    }
                    val bmp = tiles[packTileKey(tx, ty)]
                    if (bmp != null && !bmp.isRecycled) {
                        targetCanvas.drawBitmap(bmp, ox, oy, paint)
                    } else {
                        targetCanvas.drawRect(tileRect, fillPaint)
                    }
                }
            }
            return
        }
        for ((key, bmp) in tiles) {
            if (bmp.isRecycled) continue
            val tx = unpackTileX(key)
            val ty = unpackTileY(key)
            val ox = (tx * tileSizePx).toFloat()
            val oy = (ty * tileSizePx).toFloat()
            tileRect.set(ox, oy, ox + tileSizePx, oy + tileSizePx)
            if (visibleViewportRect != null && !RectF.intersects(tileRect, visibleViewportRect)) {
                continue
            }
            targetCanvas.drawBitmap(bmp, ox, oy, paint)
        }
    }

    /**
     * Flattens allocated tiles into a single full-bounds ARGB_8888 Bitmap for export or layer caching.
     * Uses [android.graphics.PorterDuff.Mode.SRC] when [defaultFillColor] is non-transparent so
     * `DST_OUT` erased transparent holes inside allocated tiles replace the default fill cleanly.
     */
    fun compositeToBitmap(): Bitmap {
        val out = Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        if (defaultFillColor != Color.TRANSPARENT) {
            out.eraseColor(defaultFillColor)
        }
        val canvas = Canvas(out)
        val blitPaint = if (defaultFillColor != Color.TRANSPARENT) {
            Paint().apply {
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC)
            }
        } else {
            null
        }
        val clipSrc = Rect()
        val dst = Rect()
        for ((key, bmp) in tiles) {
            if (bmp.isRecycled) continue
            val ox = unpackTileX(key) * tileSizePx
            val oy = unpackTileY(key) * tileSizePx
            val copyW = min(tileSizePx, widthPx - ox)
            val copyH = min(tileSizePx, heightPx - oy)
            if (copyW <= 0 || copyH <= 0) continue
            clipSrc.set(0, 0, copyW, copyH)
            dst.set(ox, oy, ox + copyW, oy + copyH)
            canvas.drawBitmap(bmp, clipSrc, dst, blitPaint)
        }
        return out
    }

    fun consumeDirtyRect(): RectF? {
        if (!hasDirtyRect) return null
        val copy = RectF(dirtyRectBounds)
        dirtyTileKeys.clear()
        hasDirtyRect = false
        return copy
    }

    fun dispose() {
        for (bmp in tiles.values) {
            if (!bmp.isRecycled) bmp.recycle()
        }
        tiles.clear()
        dirtyTileKeys.clear()
        hasDirtyRect = false
    }
}
