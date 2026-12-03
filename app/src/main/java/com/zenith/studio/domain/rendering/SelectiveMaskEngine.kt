package com.zenith.studio.domain.rendering

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.util.LruCache
import com.zenith.studio.data.models.LayerModel
import kotlin.math.roundToInt

/**
 * Facade & Base Silhouette Cache retained alongside [PopOutMaskEngine] for standard `CLIP_INTERSECT`
 * / `SUBTRACT_CUTOUT` mask chains and legacy acceptance-test contracts.
 *
 * All 4-side Pop-Out Mask boundary extraction, local-space OBB projection, and pixel/shader
 * compositing live cleanly in [PopOutMaskEngine].
 */
object SelectiveMaskEngine {

    private const val MAX_MASK_DIM = 1440

    private data class CachedBitmapEntry(
        val hash: Int,
        val bitmap: Bitmap
    )

    private val maxCacheKb: Int =
        (Runtime.getRuntime().maxMemory() / 1024L / 16L).toInt().coerceIn(4 * 1024, 16 * 1024)

    private val baseSilhouetteCache = object : LruCache<String, CachedBitmapEntry>(maxCacheKb) {
        override fun sizeOf(key: String, value: CachedBitmapEntry): Int =
            (value.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun clearAllCaches() {
        synchronized(baseSilhouetteCache) { baseSilhouetteCache.evictAll() }
        PopOutMaskEngine.clearAllCaches()
    }

    fun invalidateLayer(layerId: String) {
        synchronized(baseSilhouetteCache) {
            val keys = baseSilhouetteCache.snapshot().keys.filter { it.startsWith("${layerId}_") || it == layerId }
            keys.forEach { baseSilhouetteCache.remove(it) }
        }
        PopOutMaskEngine.invalidateLayer(layerId)
    }

    /**
     * Exact pure compositing alpha formula for Selective Region ("Pop-Out") Clipping Masks:
     * `alpha_final = alpha_upper * lerp(1.0, alpha_lowerMask, regionMask)`
     */
    fun computeSelectivePopOutAlpha(
        upperAlpha: Float,
        lowerMaskAlpha: Float,
        regionMask: Float
    ): Float {
        val u = upperAlpha.coerceIn(0f, 1f)
        val l = lowerMaskAlpha.coerceIn(0f, 1f)
        val r = regionMask.coerceIn(0f, 1f)
        val effectiveMask = 1f + (l - 1f) * r
        return (u * effectiveMask).coerceIn(0f, 1f)
    }

    /**
     * Computes a deterministic geometry/content hash for a base mask layer so dragging/scaling
     * a clipped child layer above it hits the cached silhouette with ZERO re-rasterization.
     */
    fun computeBaseLayerGeometryHash(
        baseLayer: LayerModel,
        targetW: Int,
        targetH: Int
    ): Int {
        var h = baseLayer.id.hashCode()
        h = 31 * h + targetW
        h = 31 * h + targetH
        h = 31 * h + baseLayer.kind.ordinal
        h = 31 * h + baseLayer.transform.hashCode()
        h = 31 * h + baseLayer.shapeKind.ordinal
        h = 31 * h + baseLayer.shapeId.hashCode()
        h = 31 * h + baseLayer.shapeParams.hashCode()
        h = 31 * h + baseLayer.cornerRadius.toBits()
        h = 31 * h + baseLayer.textContent.hashCode()
        h = 31 * h + baseLayer.fontSize.toBits()
        h = 31 * h + (baseLayer.imageUri?.hashCode() ?: 0)
        h = 31 * h + baseLayer.bezierNodes.hashCode()
        h = 31 * h + baseLayer.rasterStrokes.size
        h = 31 * h + baseLayer.eraserMaskStrokes.size
        h = 31 * h + baseLayer.opacity.toBits()
        return h
    }

    /**
     * Retrieves or builds the cached alpha silhouette of [baseLayer] in artboard space.
     */
    fun getOrRenderBaseMaskSilhouette(
        baseLayer: LayerModel,
        artboardWidth: Int,
        artboardHeight: Int,
        scale: Float = 1f,
        renderBaseIntoCanvas: (AndroidCanvas, Float) -> Unit
    ): Bitmap {
        val targetW = (artboardWidth * scale).roundToInt().coerceIn(32, MAX_MASK_DIM)
        val targetH = (artboardHeight * scale).roundToInt().coerceIn(32, MAX_MASK_DIM)
        val effectiveScale = targetW.toFloat() / artboardWidth.coerceAtLeast(1).toFloat()
        val geomHash = computeBaseLayerGeometryHash(baseLayer, targetW, targetH)
        val key = "${baseLayer.id}_${targetW}x${targetH}"

        synchronized(baseSilhouetteCache) {
            val cached = baseSilhouetteCache.get(key)
            if (cached != null && cached.hash == geomHash && !cached.bitmap.isRecycled) {
                return cached.bitmap
            }
        }

        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(AndroidColor.TRANSPARENT)
        val canvas = AndroidCanvas(bmp)
        renderBaseIntoCanvas(canvas, effectiveScale)
        synchronized(baseSilhouetteCache) {
            baseSilhouetteCache.put(key, CachedBitmapEntry(geomHash, bmp))
        }
        return bmp
    }
}
