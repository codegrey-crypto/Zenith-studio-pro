package com.zenith.studio.domain.rendering

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.effects.packs.SharedEffectRenderEngine
import com.zenith.studio.effects.styles.ContinuousShadowRenderer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-Performance Layer Bitmap Cache, 720p Interaction Proxy & Scratchpad Buffer Manager.
 *
 * - **Zero-Allocation Slider Scrubbing (`720p` Interaction Proxy)**: While `isInteracting == true`,
 *   layers with active `fxStack` filters are evaluated at a capped `720p` proxy resolution so 16-slider
 *   Camera Raw, Kuwahara, Chrome, Spatter, Reeded Glass, and Dithering run at 60 FPS without lag or OOM.
 * - **Deferred DisplayList Safety**: Evicted bitmaps are never `.recycle()`d while HWUI's `RecordingCanvas`
 *   may still hold a reference to them in the current frame.
 */
object LayerBitmapCacheManager {

    private data class CachedLayerEntry(
        val stateHash: Int,
        val bitmap: Bitmap,
        val imageBitmap: ImageBitmap,
        val isProxyResolution: Boolean,
        val padArtboardPx: Float = 0f,
        val renderNode: Any? = null
    )

    private data class IntermediateStageEntry(
        val stageHash: Int,
        val bitmap: Bitmap,
        val renderNode: Any? = null
    )

    private val maxCacheKb: Int =
        (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(8 * 1024, 36 * 1024)

    private val maxIntermediateStageCacheKb: Int =
        (Runtime.getRuntime().maxMemory() / 1024L / 10L).toInt().coerceIn(6 * 1024, 24 * 1024)

    @Volatile
    private var maxCachedLayersLimit: Int = com.zenith.studio.engine.DeviceTierProfiler.activeBudget.value.maxCachedLayers

    init {
        com.zenith.studio.engine.DeviceTierProfiler.addBudgetChangeListener { budget ->
            setMaxCachedLayers(budget.maxCachedLayers)
        }
    }

    fun setMaxCachedLayers(maxLayers: Int) {
        val clamped = maxLayers.coerceIn(4, 64)
        maxCachedLayersLimit = clamped
        enforceMaxCachedLayersLimit(clamped)
    }

    private fun enforceMaxCachedLayersLimit(maxLayers: Int = maxCachedLayersLimit) {
        runCatching {
            synchronized(layerCache) {
                val snap = layerCache.snapshot()
                val excess = snap.size - maxLayers
                if (excess > 0) {
                    var removed = 0
                    for (key in snap.keys) {
                        if (removed >= excess) break
                        layerCache.remove(key)
                        val baseLayerId = key.removeSuffix("_proxy").removeSuffix("_full")
                        com.zenith.studio.engine.LayerCacheManager.syncExternalLayerState(
                            baseLayerId,
                            com.zenith.studio.engine.LayerCacheState.EVICTED
                        )
                        removed++
                    }
                }
            }
        }
        com.zenith.studio.engine.LayerCacheManager.enforceTierLimits(maxLayers)
    }

    private val layerCache by lazy {
        object : LruCache<String, CachedLayerEntry>(maxCacheKb) {
            override fun sizeOf(key: String, value: CachedLayerEntry): Int {
                return (value.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    /**
     * Intermediate VRAM / RenderNode Stage Cache:
     * Caches intermediate outputs of stacked effect chains (`[Base]`, `[Base + Effect #0]`, `[Base + Effect #0 + #1]`)
     * so adjusting parameters on Effect #k reuses cached Stage #(k-1) without re-evaluating earlier effects.
     */
    private val intermediateStageCache by lazy {
        object : LruCache<String, IntermediateStageEntry>(maxIntermediateStageCacheKb) {
            override fun sizeOf(key: String, value: IntermediateStageEntry): Int {
                return (value.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
            }

            override fun entryRemoved(
                evicted: Boolean,
                key: String,
                oldValue: IntermediateStageEntry,
                newValue: IntermediateStageEntry?
            ) {
                if (evicted && !oldValue.bitmap.isRecycled && oldValue.bitmap !== newValue?.bitmap) {
                    val usedInMainCache = synchronized(layerCache) {
                        layerCache.snapshot().values.any { it.bitmap === oldValue.bitmap }
                    }
                    if (!usedInMainCache) {
                        TexturePool.releaseBitmap(oldValue.bitmap)
                    }
                }
            }
        }
    }

    private val shaderEffectEvalCount = java.util.concurrent.atomic.AtomicInteger(0)
    private val intermediateStageCacheHitCount = java.util.concurrent.atomic.AtomicInteger(0)
    private val dirtyFlagCacheReuseCount = java.util.concurrent.atomic.AtomicInteger(0)

    fun getShaderEffectEvalCount(): Int = shaderEffectEvalCount.get()
    fun getIntermediateStageCacheHitCount(): Int = intermediateStageCacheHitCount.get()
    fun getDirtyFlagCacheReuseCount(): Int = dirtyFlagCacheReuseCount.get()

    fun resetDiagnosticsCounters() {
        shaderEffectEvalCount.set(0)
        intermediateStageCacheHitCount.set(0)
        dirtyFlagCacheReuseCount.set(0)
        backdropCaptureCountForDiagnostics = 0
    }

    private fun buildGpuRenderNodeForTexture(nodeName: String, bitmap: Bitmap): Any? {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return null
        return runCatching {
            val w = bitmap.width.coerceAtLeast(1)
            val h = bitmap.height.coerceAtLeast(1)
            val node = android.graphics.RenderNode(nodeName).apply {
                setPosition(0, 0, w, h)
            }
            val rec = node.beginRecording(w, h)
            try {
                rec.drawBitmap(bitmap, 0f, 0f, null)
            } finally {
                node.endRecording()
            }
            node
        }.getOrNull()
    }

    private fun cloneBitmapViaTexturePool(src: Bitmap): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val copy = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        copy.eraseColor(AndroidColor.TRANSPARENT)
        val c = AndroidCanvas(copy)
        c.drawBitmap(src, 0f, 0f, null)
        return copy
    }

    // Scratchpad incremental buffer state for FreehandBrushEngine
    private var scratchpadBitmap: Bitmap? = null
    private var scratchpadImageBitmap: ImageBitmap? = null
    private var scratchpadStrokeId: String = ""
    private var scratchpadRenderedPoints: Int = 0

    fun cachedLayerCount(): Int = runCatching {
        synchronized(layerCache) {
            layerCache.snapshot().size
        }
    }.getOrDefault(0)

    fun cachedKilobytes(): Int = runCatching {
        synchronized(layerCache) {
            layerCache.size()
        }
    }.getOrDefault(0)

    fun acquireBitmap(
        width: Int,
        height: Int,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888
    ): Bitmap {
        return TexturePool.acquireBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), config)
    }

    fun offerToTexturePool(bitmap: Bitmap?) {
        TexturePool.releaseBitmap(bitmap)
    }

    fun evictNonVisibleLayers(visibleLayerIds: Set<String>): Int {
        var evicted = 0
        runCatching {
            synchronized(layerCache) {
                val keysToDrop = layerCache.snapshot().keys.filter { slotKey ->
                    val baseId = slotKey.removeSuffix("_proxy").removeSuffix("_full")
                    baseId !in visibleLayerIds
                }
                for (k in keysToDrop) {
                    if (layerCache.remove(k) != null) evicted++
                }
            }
            synchronized(intermediateStageCache) {
                val keysToDrop = intermediateStageCache.snapshot().keys.filter { stageKey ->
                    val baseId = stageKey.substringBefore("_stage_")
                    baseId !in visibleLayerIds
                }
                for (k in keysToDrop) {
                    intermediateStageCache.remove(k)
                }
            }
        }
        lockedGestureBackdropEntry = null
        return evicted
    }

    fun trimToLowMemoryBudget() {
        runCatching {
            synchronized(layerCache) {
                layerCache.trimToSize((layerCache.maxSize() / 3).coerceAtLeast(1024))
            }
            synchronized(intermediateStageCache) {
                intermediateStageCache.trimToSize((intermediateStageCache.maxSize() / 3).coerceAtLeast(1024))
            }
        }
        lockedGestureBackdropEntry = null
        runCatching { SharedEffectRenderEngine.clearThumbnailCache() }
        runCatching { ContinuousShadowRenderer.clearShadowCache() }
        runCatching { com.zenith.studio.effects.styles.AlphaSilhouetteStyleRenderer.clearCache() }
        runCatching { com.zenith.studio.effects.gpu.EffectDAG.evictAll() }
    }

    fun clearAllCaches() {
        runCatching {
            synchronized(layerCache) {
                layerCache.evictAll()
            }
            synchronized(intermediateStageCache) {
                intermediateStageCache.evictAll()
            }
        }
        synchronized(backdropCache) {
            backdropCache.clear()
        }
        synchronized(glassMaskCache) {
            glassMaskCache.clear()
        }
        lockedGestureBackdropEntry = null
        backdropCaptureCountForDiagnostics = 0
        resetScratchpadBuffer()
        runCatching { SharedEffectRenderEngine.clearThumbnailCache() }
        runCatching { ContinuousShadowRenderer.clearShadowCache() }
        runCatching { com.zenith.studio.effects.styles.AlphaSilhouetteStyleRenderer.clearCache() }
        runCatching { ComposePaintCache.clearLayerGeometryCache() }
        runCatching { com.zenith.studio.effects.gpu.EffectDAG.evictAll() }
        runCatching { com.zenith.studio.engine.LayerCacheManager.disposeAll() }
    }

    fun invalidateLayer(layerId: String) {
        runCatching {
            synchronized(layerCache) {
                layerCache.remove(layerId)
                layerCache.remove("${layerId}_proxy")
                layerCache.remove("${layerId}_full")
            }
            synchronized(intermediateStageCache) {
                val keysToRemove = intermediateStageCache.snapshot().keys.filter { it.startsWith("${layerId}_") }
                for (k in keysToRemove) {
                    intermediateStageCache.remove(k)
                }
            }
        }
        runCatching { com.zenith.studio.engine.LayerCacheManager.disposeLayer(layerId) }
    }

    fun resetScratchpadBuffer() {
        scratchpadStrokeId = ""
        scratchpadRenderedPoints = 0
        scratchpadBitmap?.eraseColor(AndroidColor.TRANSPARENT)
    }

    fun drawIncrementalScratchpadBuffer(
        drawScope: DrawScope,
        artboardWidth: Int,
        artboardHeight: Int,
        strokeId: String,
        totalPointsCount: Int,
        drawSegmentRange: DrawScope.(startIdx: Int, endIdx: Int) -> Unit
    ) {
        val targetW = artboardWidth.coerceIn(64, 2048)
        val targetH = artboardHeight.coerceIn(64, 2048)
        var bmp = scratchpadBitmap
        if (bmp == null || bmp.isRecycled || bmp.width != targetW || bmp.height != targetH) {
            if (bmp != null && !bmp.isRecycled) {
                TexturePool.releaseBitmap(bmp)
            }
            bmp = TexturePool.acquireBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            scratchpadBitmap = bmp
            scratchpadImageBitmap = bmp.asImageBitmap()
            scratchpadStrokeId = ""
            scratchpadRenderedPoints = 0
        }

        if (scratchpadStrokeId != strokeId || totalPointsCount < scratchpadRenderedPoints) {
            bmp.eraseColor(AndroidColor.TRANSPARENT)
            scratchpadStrokeId = strokeId
            scratchpadRenderedPoints = 0
        }

        val safeEndIdx = (totalPointsCount - 2).coerceAtLeast(0)
        if (safeEndIdx > scratchpadRenderedPoints) {
            val composeCanvas = Canvas(scratchpadImageBitmap!!)
            val subScope = CanvasDrawScope()
            val scaleX = targetW.toFloat() / artboardWidth.coerceAtLeast(1).toFloat()
            val scaleY = targetH.toFloat() / artboardHeight.coerceAtLeast(1).toFloat()
            subScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(targetW.toFloat(), targetH.toFloat())
            ) {
                withTransform({
                    scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
                }) {
                    drawSegmentRange(scratchpadRenderedPoints, safeEndIdx)
                }
            }
            scratchpadRenderedPoints = safeEndIdx
        }

        scratchpadImageBitmap?.let { img ->
            drawScope.drawImage(
                image = img,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(targetW, targetH),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(artboardWidth.coerceAtLeast(1), artboardHeight.coerceAtLeast(1))
            )
        }
    }

    fun drawDownscaledBilinearShadowProxy(
        drawScope: DrawScope,
        bounds: Rect,
        warpedShapePath: Path,
        shadowColorArgb: Long,
        shadowAlpha: Float,
        dx: Float,
        dy: Float,
        blurRadiusPx: Float,
        spreadPx: Float,
        zoom: Float
    ) {
        ContinuousShadowRenderer.drawContinuousDropShadow(
            drawScope = drawScope,
            bounds = bounds,
            warpedShapePath = warpedShapePath,
            shadowColorArgb = shadowColorArgb,
            shadowEndColorArgb = shadowColorArgb,
            useGradient = false,
            gradientAngleDeg = 0f,
            shadowAlpha = shadowAlpha,
            dx = dx,
            dy = dy,
            blurRadiusPx = blurRadiusPx,
            spreadPx = spreadPx,
            edgeHardness = 0.25f,
            zoom = zoom,
            isHollow = false,
            baseStrokeWidth = 0f,
            isInteracting = true,
            isLowRamMode = true
        )
    }

    // Shared reusable shape-mask buffer for chained glass effects
    private var reusableShapeMaskBitmap: Bitmap? = null
    private var reusableShapeMaskImageBitmap: ImageBitmap? = null

    private class BackdropSnapshotEntry(
        val keyHash: Int,
        val width: Int,
        val height: Int,
        val rawPx: IntArray,
        var blurredPx: IntArray? = null,
        var blurRadiusProxy: Int = -1,
        var blurPassesUsed: Int = -1
    )

    private class GlassShapeMaskEntry(
        val maskHash: Int,
        val width: Int,
        val height: Int,
        val maskPx: IntArray,
        var sdfField: com.zenith.studio.effects.packs.LayerStylesEffectsPack.SdfBevelField? = null
    )

    // Multi-entry Scene Accumulator cache (prevents cache thrashing when stacking Glass-on-Glass)
    private val backdropCache = LinkedHashMap<Int, BackdropSnapshotEntry>(6, 0.75f, true)
    private val glassMaskCache = LinkedHashMap<Int, GlassShapeMaskEntry>(6, 0.75f, true)
    // Static Gesture Backdrop Lock: locked on ACTION_DOWN (isInteracting = true) so ACTION_MOVE never re-renders or re-blurs background layers!
    @Volatile
    private var lockedGestureBackdropEntry: BackdropSnapshotEntry? = null
    private var backdropCaptureCountForDiagnostics: Int = 0

    fun getBackdropCaptureCount(): Int = backdropCaptureCountForDiagnostics

    private fun acquireOrResizeShapeMaskBuffer(targetW: Int, targetH: Int): Pair<Bitmap, ImageBitmap> {
        val w = targetW.coerceIn(16, 1440)
        val h = targetH.coerceIn(16, 1440)
        var bmp = reusableShapeMaskBitmap
        if (bmp == null || bmp.isRecycled || bmp.width != w || bmp.height != h) {
            bmp = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
            reusableShapeMaskBitmap = bmp
            reusableShapeMaskImageBitmap = bmp.asImageBitmap()
        } else {
            bmp.eraseColor(AndroidColor.TRANSPARENT)
        }
        return bmp to reusableShapeMaskImageBitmap!!
    }

    private fun getOrCapture05xBackdropAndBlur(
        artboardWidth: Float,
        artboardHeight: Float,
        backdropStateHash: Int,
        frostBlurRadiusPx: Float,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = DevicePerformanceProfile.isLiteModeActive,
        drawBackdrop: DrawScope.() -> Unit
    ): Triple<IntArray, IntArray, IntSize> {
        val proxyScale = DevicePerformanceProfile.activeBackdropProxyScale(
            isInteracting = isInteracting,
            isLowRamMode = isLowRamMode
        )
        val maxDimCap = DevicePerformanceProfile.activeBackdropMaxDimPx(
            isInteracting = isInteracting,
            isLowRamMode = isLowRamMode
        )
        val rawW = (artboardWidth * proxyScale).coerceAtLeast(64f)
        val rawH = (artboardHeight * proxyScale).coerceAtLeast(64f)
        val largestSide = max(rawW, rawH)
        val fitScale = min(1f, maxDimCap.toFloat() / largestSide)
        val backdropW = (rawW * fitScale).roundToInt().coerceIn(64, maxDimCap)
        val backdropH = (rawH * fitScale).roundToInt().coerceIn(64, maxDimCap)

        if (!isInteracting) {
            // ACTION_UP: release static drag proxy lock so full-res crisp backdrop is evaluated once
            lockedGestureBackdropEntry = null
        } else {
            // ACTION_MOVE: if a static proxy backdrop is already locked for this gesture and background state,
            // return it immediately without re-rendering or re-blurring background layers!
            val locked = lockedGestureBackdropEntry
            if (locked != null && locked.keyHash == backdropStateHash && locked.rawPx.size == locked.width * locked.height) {
                val lockedScaleRatio = locked.width.toFloat() / artboardWidth.coerceAtLeast(1f)
                val blurRad = (frostBlurRadiusPx * lockedScaleRatio).roundToInt().coerceIn(0, 24)
                val lockedBlur = if (blurRad <= 0) {
                    locked.rawPx
                } else {
                    locked.blurredPx ?: com.zenith.studio.effects.packs.LayerStylesEffectsPack.dualKawaseBlurPixels(
                        srcPx = locked.rawPx,
                        w = locked.width,
                        h = locked.height,
                        radius = blurRad,
                        passes = DevicePerformanceProfile.LIVE_DRAG_BLUR_PASSES
                    ).also {
                        locked.blurredPx = it
                        locked.blurRadiusProxy = blurRad
                        locked.blurPassesUsed = DevicePerformanceProfile.LIVE_DRAG_BLUR_PASSES
                    }
                }
                return Triple(lockedBlur, locked.rawPx, IntSize(locked.width, locked.height))
            }
        }

        val keyHash = ((backdropStateHash * 31 + backdropW) * 31 + backdropH) or 1

        var entry = synchronized(backdropCache) { backdropCache[keyHash] }
        if (
            entry == null ||
            entry.width != backdropW ||
            entry.height != backdropH ||
            entry.rawPx.size != backdropW * backdropH
        ) {
            // Use an isolated pooled Bitmap so nested Glass-on-Glass captures never overwrite each other
            val bmp = TexturePool.acquireBitmap(backdropW, backdropH, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(AndroidColor.TRANSPARENT)
            val composeCanvas = Canvas(bmp.asImageBitmap())
            val backdropScope = CanvasDrawScope()
            val scaleX = backdropW.toFloat() / artboardWidth.coerceAtLeast(1f)
            val scaleY = backdropH.toFloat() / artboardHeight.coerceAtLeast(1f)
            backdropScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(backdropW.toFloat(), backdropH.toFloat())
            ) {
                withTransform({
                    scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
                }) {
                    drawBackdrop()
                }
            }
            val rawPx = IntArray(backdropW * backdropH)
            bmp.getPixels(rawPx, 0, backdropW, 0, 0, backdropW, backdropH)
            TexturePool.releaseBitmap(bmp)

            val newEntry = BackdropSnapshotEntry(
                keyHash = backdropStateHash,
                width = backdropW,
                height = backdropH,
                rawPx = rawPx
            )
            synchronized(backdropCache) {
                if (backdropCache.size >= 6) {
                    val eldestKey = backdropCache.keys.firstOrNull()
                    if (eldestKey != null) backdropCache.remove(eldestKey)
                }
                backdropCache[keyHash] = newEntry
            }
            entry = newEntry
            backdropCaptureCountForDiagnostics++
        }

        val effectiveScaleRatio = backdropW.toFloat() / artboardWidth.coerceAtLeast(1f)
        val blurRadiusProxy = (frostBlurRadiusPx * effectiveScaleRatio).roundToInt().coerceIn(0, 28)
        val targetBlurPasses = DevicePerformanceProfile.activeBlurPasses(
            isInteracting = isInteracting,
            isLowRamMode = isLowRamMode
        )
        val blurredPx: IntArray = if (blurRadiusProxy <= 0) {
            entry.rawPx
        } else {
            val existingBlur = entry.blurredPx
            if (
                existingBlur != null &&
                entry.blurRadiusProxy == blurRadiusProxy &&
                entry.blurPassesUsed >= targetBlurPasses &&
                existingBlur.size == backdropW * backdropH
            ) {
                existingBlur
            } else {
                val computed = com.zenith.studio.effects.packs.LayerStylesEffectsPack.dualKawaseBlurPixels(
                    srcPx = entry.rawPx,
                    w = backdropW,
                    h = backdropH,
                    radius = blurRadiusProxy,
                    passes = targetBlurPasses
                )
                entry.blurredPx = computed
                entry.blurRadiusProxy = blurRadiusProxy
                entry.blurPassesUsed = targetBlurPasses
                computed
            }
        }

        if (isInteracting) {
            lockedGestureBackdropEntry = entry
        }

        return Triple(blurredPx, entry.rawPx, IntSize(backdropW, backdropH))
    }

    private fun getOrComputeGlassShapeMaskAndSdf(
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        targetW: Int,
        targetH: Int,
        needSdf: Boolean = true
    ): Pair<IntArray, com.zenith.studio.effects.packs.LayerStylesEffectsPack.SdfBevelField?> {
        var mh = layer.id.hashCode()
        mh = 31 * mh + targetW
        mh = 31 * mh + targetH
        mh = 31 * mh + layer.transform.width.toBits()
        mh = 31 * mh + layer.transform.height.toBits()
        mh = 31 * mh + layer.transform.perspective.hashCode()
        mh = 31 * mh + layer.shapeKind.hashCode()
        mh = 31 * mh + layer.shapeId.hashCode()
        mh = 31 * mh + layer.shapeParams.hashCode()
        mh = 31 * mh + layer.cornerRadius.toBits()
        mh = 31 * mh + layer.polygonEdges
        mh = 31 * mh + layer.starInnerRadiusRatio.toBits()
        mh = 31 * mh + layer.textContent.hashCode()
        mh = 31 * mh + layer.fontSize.toBits()
        mh = 31 * mh + layer.fontFamily.hashCode()
        mh = 31 * mh + layer.fontAssetId.hashCode()
        mh = 31 * mh + (layer.customFontPath?.hashCode() ?: 0)
        mh = 31 * mh + layer.spans.hashCode()
        mh = 31 * mh + layer.bezierNodes.hashCode()
        mh = 31 * mh + layer.bezierContours.hashCode()
        mh = 31 * mh + layer.activeBezierContourIndex
        mh = mh or 1

        var entry = synchronized(glassMaskCache) { glassMaskCache[mh] }
        if (
            entry == null ||
            entry.width != targetW ||
            entry.height != targetH ||
            entry.maskPx.size != targetW * targetH
        ) {
            val scaleX = targetW.toFloat() / bounds.width.coerceAtLeast(1f)
            val scaleY = targetH.toFloat() / bounds.height.coerceAtLeast(1f)
            val (shapeMaskBmp, shapeMaskImg) = acquireOrResizeShapeMaskBuffer(targetW, targetH)
            val maskCanvas = Canvas(shapeMaskImg)
            val maskScope = CanvasDrawScope()
            maskScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = maskCanvas,
                size = Size(targetW.toFloat(), targetH.toFloat())
            ) {
                withTransform({
                    scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
                    translate(left = -bounds.left, top = -bounds.top)
                }) {
                    if (layer.kind == LayerKind.TEXT) {
                        with(com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer) {
                            drawTypographyLayer(
                                layer = layer,
                                bounds = bounds,
                                solidColor = androidx.compose.ui.graphics.Color.White,
                                forceOpaqueSilhouette = true
                            )
                        }
                    } else {
                        drawPath(
                            path = warpedShapePath,
                            color = androidx.compose.ui.graphics.Color.White
                        )
                    }
                }
            }
            val maskPx = IntArray(targetW * targetH)
            shapeMaskBmp.getPixels(maskPx, 0, targetW, 0, 0, targetW, targetH)
            val newEntry = GlassShapeMaskEntry(
                maskHash = mh,
                width = targetW,
                height = targetH,
                maskPx = maskPx
            )
            synchronized(glassMaskCache) {
                if (glassMaskCache.size >= 6) {
                    val eldestKey = glassMaskCache.keys.firstOrNull()
                    if (eldestKey != null) glassMaskCache.remove(eldestKey)
                }
                glassMaskCache[mh] = newEntry
            }
            entry = newEntry
        }

        if (needSdf && entry.sdfField == null) {
            entry.sdfField = com.zenith.studio.effects.packs.LayerStylesEffectsPack.computeSdfBevelField(
                maskPx = entry.maskPx,
                w = targetW,
                h = targetH
            )
        }
        return entry.maskPx to entry.sdfField
    }

    /**
     * Renders and caches a layer's interior primitive + its active `fxStack` filters.
     * Note: Exterior Drop Shadows and Outer Glows are rendered BEFORE this method is called
     * so they are never clipped to `bounds` or `warpedShapePath` when the layer is selected!
     */
    fun drawCachedOrBakeLayer(
        drawScope: DrawScope,
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        isInteracting: Boolean,
        isLowRamMode: Boolean,
        backdropStateHash: Int = 0,
        artboardWidth: Float = 1080f,
        artboardHeight: Float = 1080f,
        drawBackdrop: (DrawScope.() -> Unit)? = null,
        drawInterior: DrawScope.() -> Unit
    ) {
        val interiorFx = layer.fxStack.filter {
            it.enabled &&
                it.intensity > 0.001f &&
                it.typeId != "drop_shadow" &&
                it.typeId != "outer_glow"
        }

        // Fast path: if there are no interior bitmap FX and we are interacting, draw vector primitives directly
        if (interiorFx.isEmpty() && isInteracting) {
            drawScope.drawInterior()
            return
        }

        val hasGlassFx = interiorFx.any {
            it.typeId == "glass_morphism" || it.typeId == "reeded_glass"
        }
        val hasCustomShaderFx = interiorFx.any {
            it.category == com.zenith.studio.data.models.FxCategory.CUSTOM_FX ||
                com.zenith.studio.customfx.CustomEffectRegistry.getManifest(it.typeId) != null
        }
        val hasExteriorLayerStyles = hasActiveExteriorStyles(layer)
        val hasBlurOrEdgeExpandingFx = hasCustomShaderFx || hasExteriorLayerStyles || interiorFx.any {
            it.category == com.zenith.studio.data.models.FxCategory.BLUR_GALLERY ||
                it.typeId.startsWith("blur") ||
                it.typeId == "gaussian_blur" ||
                it.typeId == "stroke_fx" ||
                it.typeId == "bevel_emboss" ||
                it.typeId == "ibis_bevel" ||
                it.typeId == "chromatic_aberration" ||
                it.typeId == "ibis_glitch" ||
                it.typeId == "ibis_bloom" ||
                it.typeId == "ibis_cross_filter" ||
                it.typeId == "brush_spatter" ||
                it.typeId == "brush_sprayed" ||
                it.typeId == "distort_ripple" ||
                it.typeId == "distort_wave" ||
                it.typeId == "distort_zigzag" ||
                it.typeId == "stylize_tiles" ||
                it.typeId == "stylize_extrude"
        }
        val padArtboardPx = if (hasBlurOrEdgeExpandingFx && !hasGlassFx) {
            computeRequiredBlurHaloPaddingPx(layer, interiorFx)
        } else {
            0f
        }
        val paddedBounds = if (padArtboardPx > 0f) {
            Rect(
                left = bounds.left - padArtboardPx,
                top = bounds.top - padArtboardPx,
                right = bounds.right + padArtboardPx,
                bottom = bounds.bottom + padArtboardPx
            )
        } else {
            bounds
        }

        val renderCtx = CanvasRenderContextHolder.current()
        val isExportMode = renderCtx.isExport || com.zenith.studio.engine.RenderPipelineController.isExporting()
        val effectiveInteracting = if (isExportMode) false else isInteracting
        val effectiveLowRam = if (isExportMode) false else isLowRamMode
        val tierBudget = com.zenith.studio.engine.DeviceTierProfiler.activeBudget.value
        val tierPreviewMaxPx = tierBudget.maxPreviewTexturePx

        val isActivelyDraggingOrScaling = !isExportMode && (
            com.zenith.studio.data.repository.AssetImportEngine.isUserDragging() ||
                com.zenith.studio.data.repository.AssetImportEngine.isScaling()
            )

        val maxDimCap = when {
            isExportMode -> 4096f
            effectiveInteracting && hasGlassFx -> min(tierPreviewMaxPx.toFloat(), if (effectiveLowRam) 260f else 320f)
            effectiveInteracting && hasCustomShaderFx -> min(tierPreviewMaxPx.toFloat(), DevicePerformanceProfile.SHADER_SCRUB_CAP_360P.toFloat())
            effectiveInteracting && isActivelyDraggingOrScaling -> min(tierPreviewMaxPx.toFloat(), 512f)
            effectiveInteracting && effectiveLowRam -> min(tierPreviewMaxPx.toFloat(), 360f)
            effectiveInteracting -> min(tierPreviewMaxPx.toFloat(), 512f)
            effectiveLowRam && hasCustomShaderFx -> min(tierPreviewMaxPx.toFloat(), DevicePerformanceProfile.SHADER_IDLE_CAP_720P.toFloat())
            effectiveLowRam -> min(tierPreviewMaxPx.toFloat(), 960f)
            else -> tierPreviewMaxPx.toFloat()
        }

        // Gesture-Driven LoD & Preview Quality Multiplier in PREVIEW; ALWAYS full precision in EXPORT.
        val lodScale = com.zenith.studio.effects.gpu.GraphicsBackendController.resolveEffectiveEffectScale(
            isExport = isExportMode,
            isInteracting = effectiveInteracting,
            isLowRamMode = effectiveLowRam,
            hasHeavyEffects = hasBlurOrEdgeExpandingFx
        )
        val resolutionMultiplier = when {
            isExportMode -> renderCtx.scale.coerceIn(0.5f, 4f)
            effectiveInteracting && hasGlassFx -> min(lodScale, if (effectiveLowRam) 0.35f else 0.42f)
            effectiveInteracting && isActivelyDraggingOrScaling -> min(lodScale, 0.35f)
            tierBudget.halfResBlurShadowPreview && hasBlurOrEdgeExpandingFx -> min(lodScale, 0.5f)
            else -> lodScale
        }
        val rawW = (paddedBounds.width.coerceAtLeast(16f) * resolutionMultiplier).coerceAtLeast(16f)
        val rawH = (paddedBounds.height.coerceAtLeast(16f) * resolutionMultiplier).coerceAtLeast(16f)
        val largestSide = max(rawW, rawH)
        val proxyScale = min(1f, maxDimCap / largestSide).coerceIn(0.15f, 1f)

        val maxSideInt = if (isExportMode) 4096 else tierPreviewMaxPx
        val targetW = (rawW * proxyScale).roundToInt().coerceIn(16, maxSideInt)
        val targetH = (rawH * proxyScale).roundToInt().coerceIn(16, maxSideInt)

        if (isExportMode) {
            val exportBmp = renderAndProcessLayerInterior(
                layer = layer,
                targetW = targetW,
                targetH = targetH,
                bounds = paddedBounds,
                warpedShapePath = warpedShapePath,
                interiorFx = interiorFx,
                isInteracting = false,
                isLowRamMode = false,
                backdropStateHash = backdropStateHash,
                artboardWidth = artboardWidth,
                artboardHeight = artboardHeight,
                drawBackdrop = drawBackdrop,
                drawInterior = drawInterior,
                bypassIntermediateCache = true
            )
            try {
                val transientEntry = CachedLayerEntry(
                    stateHash = 0,
                    bitmap = exportBmp,
                    imageBitmap = exportBmp.asImageBitmap(),
                    isProxyResolution = false,
                    padArtboardPx = padArtboardPx,
                    renderNode = null
                )
                drawLayerEntryToScope(
                    drawScope = drawScope,
                    layer = layer,
                    bounds = bounds,
                    warpedShapePath = warpedShapePath,
                    interiorFx = interiorFx,
                    hasCustomShaderFx = hasCustomShaderFx,
                    hasGlassFx = hasGlassFx,
                    validEntry = transientEntry,
                    isExportMode = true
                )
            } finally {
                TexturePool.releaseBitmap(exportBmp)
            }
            return
        }

        val fullSlotKey = "${layer.id}_full"
        val proxySlotKey = "${layer.id}_proxy"
        val cacheSlotKey = if (effectiveInteracting) proxySlotKey else fullSlotKey

        val stateHash = computeLayerInteriorStateHash(
            layer = layer,
            targetW = targetW,
            targetH = targetH,
            hasGlassFx = hasGlassFx,
            backdropStateHash = backdropStateHash
        )

        val existing = synchronized(layerCache) { layerCache.get(cacheSlotKey) }
        val validEntry = if (
            existing != null &&
            existing.stateHash == stateHash &&
            !existing.bitmap.isRecycled &&
            existing.bitmap.width == targetW &&
            existing.bitmap.height == targetH &&
            existing.padArtboardPx == padArtboardPx
        ) {
            dirtyFlagCacheReuseCount.incrementAndGet()
            existing
        } else {
            // Dirty-Flag Invalidation + Gesture Low-Res Proxy Fast Path:
            // When dragging/rotating/changing opacity on a non-glass layer whose effect parameters haven't changed,
            // if a clean full-res texture is already cached in `_full`, downscale it once into `_proxy` (max 512px)
            // without re-running ANY shader effect calculations!
            var fastDerivedProxyEntry: CachedLayerEntry? = null
            if (!hasGlassFx && isInteracting) {
                val fullResRawW = paddedBounds.width.coerceAtLeast(16f)
                val fullResRawH = paddedBounds.height.coerceAtLeast(16f)
                val fullCap = when {
                    isLowRamMode && hasCustomShaderFx -> DevicePerformanceProfile.SHADER_IDLE_CAP_720P.toFloat()
                    isLowRamMode -> 960f
                    else -> 1440f
                }
                val fullScale = min(1f, fullCap / max(fullResRawW, fullResRawH)).coerceIn(0.15f, 1f)
                val fullW = (fullResRawW * fullScale).roundToInt().coerceIn(16, 1440)
                val fullH = (fullResRawH * fullScale).roundToInt().coerceIn(16, 1440)
                val fullStateHash = computeLayerInteriorStateHash(
                    layer = layer,
                    targetW = fullW,
                    targetH = fullH,
                    hasGlassFx = false,
                    backdropStateHash = 0
                )
                val existingFull = synchronized(layerCache) { layerCache.get(fullSlotKey) }
                if (
                    existingFull != null &&
                    existingFull.stateHash == fullStateHash &&
                    !existingFull.bitmap.isRecycled
                ) {
                    dirtyFlagCacheReuseCount.incrementAndGet()
                    val proxyBmp = TexturePool.acquireBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    proxyBmp.eraseColor(AndroidColor.TRANSPARENT)
                    val c = AndroidCanvas(proxyBmp)
                    val p = Paint(Paint.FILTER_BITMAP_FLAG)
                    c.drawBitmap(
                        existingFull.bitmap,
                        null,
                        android.graphics.RectF(0f, 0f, targetW.toFloat(), targetH.toFloat()),
                        p
                    )
                    val entry = CachedLayerEntry(
                        stateHash = stateHash,
                        bitmap = proxyBmp,
                        imageBitmap = proxyBmp.asImageBitmap(),
                        isProxyResolution = true,
                        padArtboardPx = padArtboardPx,
                        renderNode = buildGpuRenderNodeForTexture("${layer.id}_proxy_node", proxyBmp)
                    )
                    synchronized(layerCache) {
                        layerCache.put(proxySlotKey, entry)
                    }
                    com.zenith.studio.engine.LayerCacheManager.syncExternalLayerState(
                        layer.id,
                        com.zenith.studio.engine.LayerCacheState.DIRTY_PROXY
                    )
                    enforceMaxCachedLayersLimit(tierBudget.maxCachedLayers)
                    fastDerivedProxyEntry = entry
                }
            }

            if (fastDerivedProxyEntry != null) {
                fastDerivedProxyEntry
            } else {
                com.zenith.studio.engine.LayerCacheManager.syncExternalLayerState(
                    layer.id,
                    com.zenith.studio.engine.LayerCacheState.BAKING
                )
                val renderedBmp = renderAndProcessLayerInterior(
                    layer = layer,
                    targetW = targetW,
                    targetH = targetH,
                    bounds = paddedBounds,
                    warpedShapePath = warpedShapePath,
                    interiorFx = interiorFx,
                    isInteracting = isInteracting || isLowRamMode,
                    isLowRamMode = isLowRamMode,
                    backdropStateHash = backdropStateHash,
                    artboardWidth = artboardWidth,
                    artboardHeight = artboardHeight,
                    drawBackdrop = drawBackdrop,
                    drawInterior = drawInterior
                )
                val newEntry = CachedLayerEntry(
                    stateHash = stateHash,
                    bitmap = renderedBmp,
                    imageBitmap = renderedBmp.asImageBitmap(),
                    isProxyResolution = isInteracting,
                    padArtboardPx = padArtboardPx,
                    renderNode = buildGpuRenderNodeForTexture("${layer.id}_node", renderedBmp)
                )
                synchronized(layerCache) {
                    layerCache.put(cacheSlotKey, newEntry)
                }
                com.zenith.studio.engine.LayerCacheManager.syncExternalLayerState(
                    layer.id,
                    if (effectiveInteracting) {
                        com.zenith.studio.engine.LayerCacheState.DIRTY_PROXY
                    } else {
                        com.zenith.studio.engine.LayerCacheState.CACHED_CLEAN
                    }
                )
                enforceMaxCachedLayersLimit(tierBudget.maxCachedLayers)
                newEntry
            }
        }

        drawLayerEntryToScope(
            drawScope = drawScope,
            layer = layer,
            bounds = bounds,
            warpedShapePath = warpedShapePath,
            interiorFx = interiorFx,
            hasCustomShaderFx = hasCustomShaderFx,
            hasGlassFx = hasGlassFx,
            validEntry = validEntry
        )
    }

    private fun hasActiveExteriorStyles(layer: LayerModel): Boolean {
        if (layer.threeD.enabled || layer.strokeThickness > 0.5f || layer.glowRadius > 0.5f) return true
        if (layer.borderShadows.any {
                it.enabled && (
                    it.strokeEnabled ||
                        it.dropShadowEnabled ||
                        it.shadowType != com.zenith.studio.data.models.ShadowTypeMode.DROP_SHADOW ||
                        it.innerShadowEnabled ||
                        it.bevelEnabled
                    )
            }
        ) {
            return true
        }
        if (layer.fxStack.any {
                it.enabled && it.intensity > 0.001f && (it.typeId == "drop_shadow" || it.typeId == "outer_glow")
            }
        ) {
            return true
        }
        return false
    }

    private fun computeRequiredBlurHaloPaddingPx(
        layer: LayerModel,
        interiorFx: List<com.zenith.studio.data.models.FxEffectInstance>
    ): Float {
        var cumulativeOutsideBorder = 0f
        var maxCenterBorderHalf = 0f
        var maxShadowReach = 0f
        for (bs in layer.borderShadows) {
            if (!bs.enabled) continue
            if (bs.strokeEnabled && bs.strokeWidth > 0.5f) {
                when (bs.resolvedBorderPlacement()) {
                    com.zenith.studio.data.models.BorderStrokeType.OUTSIDE ->
                        cumulativeOutsideBorder += bs.strokeWidth
                    com.zenith.studio.data.models.BorderStrokeType.CENTER,
                    com.zenith.studio.data.models.BorderStrokeType.OUTER_STROKE ->
                        maxCenterBorderHalf = max(maxCenterBorderHalf, bs.strokeWidth * 0.5f)
                    else -> {}
                }
            }
            if (!bs.isBorderOrStroke() &&
                bs.shadowType != com.zenith.studio.data.models.ShadowTypeMode.INNER_SHADOW &&
                (bs.dropShadowEnabled || bs.shadowType != com.zenith.studio.data.models.ShadowTypeMode.DROP_SHADOW)
            ) {
                val reach = when (bs.shadowType) {
                    com.zenith.studio.data.models.ShadowTypeMode.LONG_SHADOW ->
                        bs.longShadowSize.coerceIn(0f, 1f) * 1500f + 16f
                    com.zenith.studio.data.models.ShadowTypeMode.RETRO_BLOCK ->
                        bs.retroExtrusionDepthPx.coerceAtLeast(0f) + bs.retroOutlineWidthPx.coerceAtLeast(0f) + 16f
                    com.zenith.studio.data.models.ShadowTypeMode.PERSPECTIVE_CAST ->
                        bs.perspectiveFarBlurPx.coerceAtLeast(0f) + 64f
                    com.zenith.studio.data.models.ShadowTypeMode.CURVED_PAPER_LIFT ->
                        bs.paperLiftDistancePx.coerceAtLeast(0f) + bs.paperCornerBlurPx.coerceAtLeast(0f) * 2.5f + 24f
                    else ->
                        bs.shadowDistancePx.coerceAtLeast(0f) + bs.shadowRadius.coerceAtLeast(0f) * 2.5f + bs.shadowSpread.coerceIn(0f, 1f) * 36f + 20f
                }
                maxShadowReach = max(maxShadowReach, reach)
            }
        }
        val borderShadowPad = max(cumulativeOutsideBorder, maxCenterBorderHalf) + maxShadowReach

        var fxShadowGlowPad = 0f
        for (fx in layer.fxStack) {
            if (!fx.enabled || fx.intensity <= 0.001f) continue
            if (fx.typeId == "drop_shadow") {
                val dist = fx.getParam("distance", 16f).coerceAtLeast(0f)
                val blur = fx.getParam("blur", 20f).coerceAtLeast(0f)
                val spread = fx.getParam("spread", 0f).coerceIn(0f, 100f) * 0.4f
                fxShadowGlowPad = max(fxShadowGlowPad, dist + blur * 2.5f + spread + 20f)
            } else if (fx.typeId == "outer_glow") {
                val size = fx.getParam("size", 24f).coerceAtLeast(0f)
                val spread = fx.getParam("spread", 30f).coerceIn(0f, 100f) * 0.4f
                fxShadowGlowPad = max(fxShadowGlowPad, size * 2.2f + spread + 20f)
            }
        }

        val threeDPad = if (layer.threeD.enabled) {
            com.zenith.studio.domain.three3d.Layer3DGeometryEngine.computeShadowCanvasPadding(
                state = layer.threeD,
                boundsW = layer.transform.width,
                boundsH = layer.transform.height
            )
        } else 0f
        val baseStrokeGlowPad = layer.strokeThickness.coerceAtLeast(0f) + layer.glowRadius.coerceAtLeast(0f) * 2f

        var strokeFxPad = 0f
        var blurDistortPad = 0f
        for (fx in interiorFx) {
            if (!fx.enabled || fx.intensity <= 0.001f) continue
            if (fx.typeId == "stroke_fx") {
                strokeFxPad += fx.getParam("width", 6f).coerceAtLeast(0f) + 14f
            }
            val candidate = maxOf(
                fx.getParam("radius", 0f),
                fx.getParam("radius_x", 0f),
                fx.getParam("radius_y", 0f),
                fx.getParam("distance", 0f),
                fx.getParam("speed", 0f),
                fx.getParam("top_blur", 0f),
                fx.getParam("bottom_blur", 0f),
                fx.getParam("blur", 0f),
                fx.getParam("size", 0f),
                fx.getParam("sigma_spatial", 0f),
                fx.getParam("shift_px", 0f),
                fx.getParam("ray_length", 0f),
                fx.getParam("amount", 0f),
                fx.getParam("strength", 0f)
            ) * fx.intensity.coerceIn(0.1f, 1f)
            if (candidate * 1.15f > blurDistortPad) {
                blurDistortPad = candidate * 1.15f
            }
        }
        val combinedSpread = max(borderShadowPad, fxShadowGlowPad) +
            threeDPad +
            baseStrokeGlowPad +
            strokeFxPad +
            blurDistortPad
        return max(84f, combinedSpread).coerceIn(84f, 960f)
    }

    private fun drawLayerEntryToScope(
        drawScope: DrawScope,
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        interiorFx: List<com.zenith.studio.data.models.FxEffectInstance>,
        hasCustomShaderFx: Boolean,
        hasGlassFx: Boolean = false,
        validEntry: CachedLayerEntry,
        isExportMode: Boolean = false
    ) {
        val p = validEntry.padArtboardPx
        val dstOff = IntOffset((bounds.left - p).roundToInt(), (bounds.top - p).roundToInt())
        val dstSz = IntSize(
            (bounds.width + p * 2f).roundToInt().coerceAtLeast(1),
            (bounds.height + p * 2f).roundToInt().coerceAtLeast(1)
        )
        // Layer opacity is applied at draw time for all non-glass cached effect textures so
        // scrubbing layer opacity never invalidates or re-evaluates shader effects.
        val drawAlpha = if (hasGlassFx) 1f else layer.opacity.coerceIn(0f, 1f)
        val filterQuality = if (isExportMode) {
            androidx.compose.ui.graphics.FilterQuality.High
        } else {
            androidx.compose.ui.graphics.FilterQuality.Medium
        }

        val shouldClipToShape = when (layer.kind) {
            LayerKind.SHAPE -> true
            LayerKind.IMAGE -> layer.cornerRadius > 0.5f || layer.transform.perspective.enabled
            else -> false
        }

        // Check if any active filter intentionally displaces pixels outside the original silhouette
        // (including Blurs, Light/Glitch trails, Stroke/Border FX, exterior Shadows, and 3D Custom XML Shaders)
        val hasEdgeExpandingEffect = p > 0.5f || hasCustomShaderFx || hasActiveExteriorStyles(layer) || interiorFx.any {
            it.category == com.zenith.studio.data.models.FxCategory.BLUR_GALLERY ||
                it.typeId.startsWith("blur") ||
                it.typeId == "gaussian_blur" ||
                it.typeId == "stroke_fx" ||
                it.typeId == "bevel_emboss" ||
                it.typeId == "ibis_bevel" ||
                it.typeId == "brush_spatter" ||
                it.typeId == "brush_sprayed" ||
                it.typeId == "distort_ripple" ||
                it.typeId == "distort_wave" ||
                it.typeId == "distort_zigzag" ||
                it.typeId == "stylize_tiles" ||
                it.typeId == "stylize_extrude"
        }

        if (shouldClipToShape && !hasEdgeExpandingEffect) {
            if (isExportMode) {
                drawScope.clipPath(warpedShapePath) {
                    drawImage(
                        image = validEntry.imageBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(validEntry.bitmap.width, validEntry.bitmap.height),
                        dstOffset = dstOff,
                        dstSize = dstSz,
                        alpha = drawAlpha,
                        filterQuality = filterQuality
                    )
                }
            } else {
                val maskW = validEntry.bitmap.width.coerceAtLeast(16)
                val maskH = validEntry.bitmap.height.coerceAtLeast(16)
                val geomHash = computeMaskGeometryHash(layer, maskW, maskH)
                val cachedMask = com.zenith.studio.engine.LayerCacheManager.getOrBakeAlphaMask(
                    maskKey = "${layer.id}_clip_mask",
                    geometryHash = geomHash,
                    widthPx = maskW,
                    heightPx = maskH
                ) {
                    val scaleX = maskW.toFloat() / bounds.width.coerceAtLeast(1f)
                    val scaleY = maskH.toFloat() / bounds.height.coerceAtLeast(1f)
                    val androidPath = android.graphics.Path(warpedShapePath.asAndroidPath())
                    val matrix = android.graphics.Matrix().apply {
                        postTranslate(-bounds.left, -bounds.top)
                        postScale(scaleX, scaleY)
                    }
                    androidPath.transform(matrix)
                    androidPath
                }
                val nativeCanvas = drawScope.drawContext.canvas.nativeCanvas
                val saveRect = android.graphics.RectF(
                    dstOff.x.toFloat(),
                    dstOff.y.toFloat(),
                    (dstOff.x + dstSz.width).toFloat(),
                    (dstOff.y + dstSz.height).toFloat()
                )
                val layerSave = nativeCanvas.saveLayer(saveRect, null)
                try {
                    val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = (drawAlpha * 255f).roundToInt().coerceIn(0, 255)
                    }
                    nativeCanvas.drawBitmap(validEntry.bitmap, null, saveRect, imgPaint)
                    val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
                    }
                    nativeCanvas.drawBitmap(cachedMask.bitmap, null, saveRect, maskPaint)
                } finally {
                    nativeCanvas.restoreToCount(layerSave)
                }
            }
        } else {
            drawScope.drawImage(
                image = validEntry.imageBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(validEntry.bitmap.width, validEntry.bitmap.height),
                dstOffset = dstOff,
                dstSize = dstSz,
                alpha = drawAlpha,
                filterQuality = filterQuality
            )
        }
    }

    private fun computeMaskGeometryHash(layer: LayerModel, maskW: Int, maskH: Int): Int {
        var h = layer.id.hashCode()
        h = 31 * h + maskW
        h = 31 * h + maskH
        h = 31 * h + layer.shapeKind.hashCode()
        h = 31 * h + layer.shapeId.hashCode()
        h = 31 * h + layer.shapeParams.hashCode()
        h = 31 * h + layer.cornerRadius.toBits()
        h = 31 * h + layer.polygonEdges
        h = 31 * h + layer.starInnerRadiusRatio.toBits()
        h = 31 * h + layer.transform.width.toBits()
        h = 31 * h + layer.transform.height.toBits()
        h = 31 * h + layer.transform.perspective.hashCode()
        return h
    }

    private fun computeSingleFxDirtyHash(fx: com.zenith.studio.data.models.FxEffectInstance): Int {
        var h = fx.id.hashCode()
        h = 31 * h + fx.typeId.hashCode()
        h = 31 * h + fx.enabled.hashCode()
        h = 31 * h + fx.intensity.toBits()
        h = 31 * h + fx.secondaryParam.toBits()
        h = 31 * h + fx.tertiaryParam.toBits()
        h = 31 * h + fx.blendMode.hashCode()
        h = 31 * h + fx.accentColorArgb.hashCode()
        h = 31 * h + fx.params.hashCode()
        return h
    }

    private fun computeBasePrimitiveOnlyHash(
        layer: LayerModel,
        targetW: Int,
        targetH: Int,
        primaryGlassFx: com.zenith.studio.data.models.FxEffectInstance?,
        backdropStateHash: Int
    ): Int {
        val layerWithoutStack = layer.copy(fxStack = emptyList())
        var h = computeLayerInteriorStateHash(
            layer = layerWithoutStack,
            targetW = targetW,
            targetH = targetH,
            hasGlassFx = primaryGlassFx != null,
            backdropStateHash = backdropStateHash
        )
        if (primaryGlassFx != null) {
            h = 31 * h + computeSingleFxDirtyHash(primaryGlassFx)
        }
        return h
    }

    private fun renderAndProcessLayerInterior(
        layer: LayerModel,
        targetW: Int,
        targetH: Int,
        bounds: Rect,
        warpedShapePath: Path,
        interiorFx: List<com.zenith.studio.data.models.FxEffectInstance>,
        isInteracting: Boolean,
        isLowRamMode: Boolean = DevicePerformanceProfile.isLiteModeActive,
        backdropStateHash: Int,
        artboardWidth: Float,
        artboardHeight: Float,
        drawBackdrop: (DrawScope.() -> Unit)?,
        drawInterior: DrawScope.() -> Unit,
        bypassIntermediateCache: Boolean = false
    ): Bitmap {
        val scaleX = targetW.toFloat() / bounds.width.coerceAtLeast(1f)
        val scaleY = targetH.toFloat() / bounds.height.coerceAtLeast(1f)

        val isGradientFill = layer.fill.mode == com.zenith.studio.data.models.FillMode.GRADIENT && layer.fill.stops.size >= 2
        val rawSolidAlpha = ((layer.fill.solidColorArgb ushr 24) and 0xFFL).toFloat() / 255f
        val primaryGlassFx = if (drawBackdrop != null) {
            interiorFx.firstOrNull { it.typeId == "glass_morphism" || it.typeId == "reeded_glass" }
        } else {
            null
        }
        val effectiveLayerOpacityForBase = if (primaryGlassFx != null) layer.opacity else 1f
        val layerFillOpacity = when {
            layer.fill.mode == com.zenith.studio.data.models.FillMode.NONE -> 0f
            isGradientFill -> 0f // Gradient layers never tint using leftover solidColorArgb
            else -> (rawSolidAlpha * layer.fill.opacity * effectiveLayerOpacityForBase).coerceIn(0f, 1f)
        }

        val hasTranslucentGrad = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.hasTranslucentGradient(layer)
        val localBounds = Rect(0f, 0f, targetW.toFloat(), targetH.toFloat())
        val modeSuffix = if (isInteracting) "preview" else "full"
        val basePrimitiveHash = if (bypassIntermediateCache) 0 else computeBasePrimitiveOnlyHash(
            layer = layer,
            targetW = targetW,
            targetH = targetH,
            primaryGlassFx = primaryGlassFx,
            backdropStateHash = backdropStateHash
        )
        val baseStageKey = "${layer.id}_base_$modeSuffix"

        val activeRemainingFx = (if (primaryGlassFx != null) {
            interiorFx.filter { it.id != primaryGlassFx.id }
        } else {
            interiorFx
        }).filter { it.enabled && it.intensity > 0.001f }

        // Build cumulative prefix hashes for each stacked effect stage:
        // Stage k hash depends only on BasePrimitive + Effect[0..k].
        // When user scrubs Effect[k]'s parameter, Stage[k-1] is fetched directly from VRAM/intermediateStageCache!
        val stagePrefixHashes = IntArray(activeRemainingFx.size)
        var runningHash = basePrimitiveHash
        for (i in activeRemainingFx.indices) {
            runningHash = 31 * runningHash + computeSingleFxDirtyHash(activeRemainingFx[i])
            stagePrefixHashes[i] = runningHash
        }

        // Probe highest cached intermediate effect stage from top of stack down to 0
        var resumeFromEffectIndex = 0
        var resumedStageBitmap: Bitmap? = null
        if (!bypassIntermediateCache && activeRemainingFx.size >= 2) {
            for (k in (activeRemainingFx.size - 1) downTo 0) {
                val stageKey = "${layer.id}_stage_${k}_$modeSuffix"
                val cachedStage = intermediateStageCache.get(stageKey)
                if (cachedStage != null &&
                    !cachedStage.bitmap.isRecycled &&
                    cachedStage.stageHash == stagePrefixHashes[k] &&
                    cachedStage.bitmap.width == targetW &&
                    cachedStage.bitmap.height == targetH
                ) {
                    intermediateStageCacheHitCount.incrementAndGet()
                    resumedStageBitmap = cloneBitmapViaTexturePool(cachedStage.bitmap)
                    resumeFromEffectIndex = k + 1
                    break
                }
            }
        }

        var currentBmp: Bitmap = if (resumedStageBitmap != null) {
            resumedStageBitmap
        } else {
            val cachedBase = if (!bypassIntermediateCache && activeRemainingFx.isNotEmpty()) intermediateStageCache.get(baseStageKey) else null
            if (cachedBase != null &&
                !cachedBase.bitmap.isRecycled &&
                cachedBase.stageHash == basePrimitiveHash &&
                cachedBase.bitmap.width == targetW &&
                cachedBase.bitmap.height == targetH
            ) {
                intermediateStageCacheHitCount.incrementAndGet()
                cloneBitmapViaTexturePool(cachedBase.bitmap)
            } else {
                val renderedBase = if (primaryGlassFx != null && drawBackdrop != null) {
                    shaderEffectEvalCount.incrementAndGet()
                    val glassBmp = if (primaryGlassFx.typeId == "glass_morphism") {
                        // Static Locked Proxy Scene Accumulator Snapshot + Pre-Blurred Dual-Kawase + Cached SDF 3D Lens Bevel Field
                        val (preBlurredBackdropPx, rawBackdropPx, backdropSize) = getOrCapture05xBackdropAndBlur(
                            artboardWidth = artboardWidth,
                            artboardHeight = artboardHeight,
                            backdropStateHash = backdropStateHash,
                            frostBlurRadiusPx = primaryGlassFx.getParam("frost_blur", 0f),
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode,
                            drawBackdrop = drawBackdrop
                        )
                        val (maskPx, sdfField) = getOrComputeGlassShapeMaskAndSdf(
                            layer = layer,
                            bounds = bounds,
                            warpedShapePath = warpedShapePath,
                            targetW = targetW,
                            targetH = targetH,
                            needSdf = true
                        )
                        com.zenith.studio.effects.packs.LayerStylesEffectsPack.renderLiquidGlassFromCachedBackdrop(
                            preBlurredBackdropPx = preBlurredBackdropPx,
                            rawBackdropPx = rawBackdropPx,
                            backdropW = backdropSize.width,
                            backdropH = backdropSize.height,
                            maskPx = maskPx,
                            sdfField = sdfField!!,
                            layerLeft = bounds.left,
                            layerTop = bounds.top,
                            layerWidth = bounds.width,
                            layerHeight = bounds.height,
                            artboardWidth = artboardWidth,
                            artboardHeight = artboardHeight,
                            targetW = targetW,
                            targetH = targetH,
                            baseColorArgb = layer.fill.solidColorArgb,
                            fx = primaryGlassFx,
                            isPreview = isInteracting,
                            layerFillOpacity = layerFillOpacity
                        )
                    } else {
                        // 60 FPS Cached Static Proxy Scene Accumulator Reeded Glass path (no per-frame full-artboard re-render!)
                        val fluteBlurPx = (primaryGlassFx.getParam("blur_mix", 20f) * 0.25f).coerceIn(0f, 24f)
                        val (preBlurredBackdropPx, rawBackdropPx, backdropSize) = getOrCapture05xBackdropAndBlur(
                            artboardWidth = artboardWidth,
                            artboardHeight = artboardHeight,
                            backdropStateHash = backdropStateHash,
                            frostBlurRadiusPx = fluteBlurPx,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode,
                            drawBackdrop = drawBackdrop
                        )
                        val (maskPx, _) = getOrComputeGlassShapeMaskAndSdf(
                            layer = layer,
                            bounds = bounds,
                            warpedShapePath = warpedShapePath,
                            targetW = targetW,
                            targetH = targetH,
                            needSdf = false
                        )
                        com.zenith.studio.effects.packs.LayerStylesEffectsPack.renderReededGlassFromCachedBackdrop(
                            preBlurredBackdropPx = preBlurredBackdropPx,
                            rawBackdropPx = rawBackdropPx,
                            backdropW = backdropSize.width,
                            backdropH = backdropSize.height,
                            maskPx = maskPx,
                            layerLeft = bounds.left,
                            layerTop = bounds.top,
                            layerWidth = bounds.width,
                            layerHeight = bounds.height,
                            artboardWidth = artboardWidth,
                            artboardHeight = artboardHeight,
                            targetW = targetW,
                            targetH = targetH,
                            baseColorArgb = layer.fill.solidColorArgb,
                            fx = primaryGlassFx,
                            isPreview = isInteracting,
                            layerFillOpacity = layerFillOpacity
                        )
                    }

                    if (isGradientFill) {
                        val nativeCanvas = android.graphics.Canvas(glassBmp)
                        val glassFillPct = (primaryGlassFx.getParam("fill_opacity", 0f) / 100f).coerceIn(0f, 1f)
                        if (glassFillPct > 0.001f) {
                            val gradShader = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.buildAndroidGradientShader(
                                layer = layer,
                                bounds = localBounds
                            )
                            if (gradShader != null) {
                                val tintPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                    style = android.graphics.Paint.Style.FILL
                                    shader = gradShader
                                    alpha = (layer.fill.opacity.coerceIn(0f, 1f) * glassFillPct * 255f).roundToInt().coerceIn(0, 255)
                                    xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
                                }
                                nativeCanvas.drawRect(0f, 0f, targetW.toFloat(), targetH.toFloat(), tintPaint)
                            }
                        }
                        if (hasTranslucentGrad) {
                            com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.applyGradientAlphaMaskToCanvas(
                                nativeCanvas = nativeCanvas,
                                layer = layer,
                                bounds = localBounds
                            )
                        }
                    }
                    glassBmp
                } else {
                    val rawBitmap = TexturePool.acquireBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    rawBitmap.eraseColor(AndroidColor.TRANSPARENT)
                    val composeCanvas = Canvas(rawBitmap.asImageBitmap())
                    val subScope = CanvasDrawScope()
                    subScope.draw(
                        density = Density(1f, 1f),
                        layoutDirection = LayoutDirection.Ltr,
                        canvas = composeCanvas,
                        size = Size(targetW.toFloat(), targetH.toFloat())
                    ) {
                        withTransform({
                            scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
                            translate(left = -bounds.left, top = -bounds.top)
                        }) {
                            drawInterior()
                        }
                    }
                    rawBitmap
                }

                // Cache base primitive texture into intermediateStageCache only in PREVIEW mode
                if (!bypassIntermediateCache && activeRemainingFx.isNotEmpty()) {
                    val baseCopy = cloneBitmapViaTexturePool(renderedBase)
                    intermediateStageCache.put(
                        baseStageKey,
                        IntermediateStageEntry(
                            stageHash = basePrimitiveHash,
                            bitmap = baseCopy,
                            renderNode = buildGpuRenderNodeForTexture("${layer.id}_base", baseCopy)
                        )
                    )
                }
                renderedBase
            }
        }

        if (activeRemainingFx.isEmpty()) {
            return currentBmp
        }

        // If the layer uses a translucent gradient and has edge-contour effects (Inner Glow, Inner Shadow, Stroke),
        // rasterize its 100% opaque geometric silhouette so the effect computes its perimeter distance field strictly
        // from the outer shape/glyph contour instead of bleeding across translucent gradient stops in the middle!
        val needsOpaqueSilhouetteMask = hasTranslucentGrad &&
            activeRemainingFx.any { it.typeId == "inner_glow" || it.typeId == "inner_shadow" || it.typeId == "stroke_fx" }

        val opaqueSilhouetteMaskPx: IntArray? = if (needsOpaqueSilhouetteMask && resumeFromEffectIndex < activeRemainingFx.size) {
            val (shapeMaskBmp, shapeMaskImg) = acquireOrResizeShapeMaskBuffer(targetW, targetH)
            val maskCanvas = Canvas(shapeMaskImg)
            val maskScope = CanvasDrawScope()
            maskScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = maskCanvas,
                size = Size(targetW.toFloat(), targetH.toFloat())
            ) {
                withTransform({
                    scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
                    translate(left = -bounds.left, top = -bounds.top)
                }) {
                    if (layer.kind == LayerKind.TEXT) {
                        with(com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer) {
                            drawTypographyLayer(
                                layer = layer,
                                bounds = bounds,
                                solidColor = androidx.compose.ui.graphics.Color.White,
                                forceOpaqueSilhouette = true
                            )
                        }
                    } else {
                        drawPath(
                            path = warpedShapePath,
                            color = androidx.compose.ui.graphics.Color.White
                        )
                    }
                }
            }
            val maskPx = IntArray(targetW * targetH)
            shapeMaskBmp.getPixels(maskPx, 0, targetW, 0, 0, targetW, targetH)
            maskPx
        } else {
            null
        }

        // Sequential Ping-Pong Chaining (#0 -> #1 -> #2) with Point-Wise Shader Fusion & Intermediate Stage Caching:
        // Resumes from `resumeFromEffectIndex`, collapses consecutive point-wise color ops into ONE pass,
        // and caches each stage output in GPU RenderNode memory.
        val avgBitmapScale = ((scaleX + scaleY) * 0.5f).coerceIn(0.1f, 4f)
        com.zenith.studio.effects.packs.LayerStylesEffectsPack.withSilhouetteMask(
            maskPx = opaqueSilhouetteMaskPx,
            bitmapScale = avgBitmapScale
        ) {
            var stageIdx = resumeFromEffectIndex
            while (stageIdx < activeRemainingFx.size) {
                val fx = activeRemainingFx[stageIdx]

                // Automatic Point-Wise Shader Fusion: merge >=2 consecutive point-wise color ops into 1 pixel pass
                if (com.zenith.studio.effects.gpu.EffectDAG.classifyEffect(fx.typeId) ==
                    com.zenith.studio.effects.gpu.EffectKind.POINT_WISE
                ) {
                    var endIdx = stageIdx
                    while (endIdx + 1 < activeRemainingFx.size &&
                        com.zenith.studio.effects.gpu.EffectDAG.classifyEffect(activeRemainingFx[endIdx + 1].typeId) ==
                        com.zenith.studio.effects.gpu.EffectKind.POINT_WISE
                    ) {
                        endIdx++
                    }
                    if (endIdx > stageIdx) {
                        val fusedGroup = activeRemainingFx.subList(stageIdx, endIdx + 1)
                        shaderEffectEvalCount.incrementAndGet()
                        val fusedOut = runCatching {
                            com.zenith.studio.effects.gpu.EffectDAG.applyFusedPointWiseGroupCpu(currentBmp, fusedGroup)
                        }.getOrDefault(currentBmp)
                        if (fusedOut !== currentBmp) {
                            TexturePool.releaseBitmap(currentBmp)
                            currentBmp = fusedOut
                        }
                        if (activeRemainingFx.size >= 2) {
                            val stageKey = "${layer.id}_stage_${endIdx}_$modeSuffix"
                            val stageCopy = cloneBitmapViaTexturePool(currentBmp)
                            intermediateStageCache.put(
                                stageKey,
                                IntermediateStageEntry(
                                    stageHash = stagePrefixHashes[endIdx],
                                    bitmap = stageCopy,
                                    renderNode = buildGpuRenderNodeForTexture("${layer.id}_s$endIdx", stageCopy)
                                )
                            )
                        }
                        stageIdx = endIdx + 1
                        continue
                    }
                }

                shaderEffectEvalCount.incrementAndGet()
                val nextBmp = runCatching {
                    if (fx.typeId == "glass_morphism" || fx.typeId == "reeded_glass") {
                        val (shapeMaskBmp, shapeMaskImg) = acquireOrResizeShapeMaskBuffer(targetW, targetH)
                        val maskCanvas = Canvas(shapeMaskImg)
                        val maskScope = CanvasDrawScope()
                        maskScope.draw(
                            density = Density(1f, 1f),
                            layoutDirection = LayoutDirection.Ltr,
                            canvas = maskCanvas,
                            size = Size(targetW.toFloat(), targetH.toFloat())
                        ) {
                            withTransform({
                                scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
                                translate(left = -bounds.left, top = -bounds.top)
                            }) {
                                if (layer.kind == LayerKind.TEXT) {
                                    with(com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer) {
                                        drawTypographyLayer(
                                            layer = layer,
                                            bounds = bounds,
                                            solidColor = androidx.compose.ui.graphics.Color.White,
                                            forceOpaqueSilhouette = true
                                        )
                                    }
                                } else {
                                    drawPath(
                                        path = warpedShapePath,
                                        color = androidx.compose.ui.graphics.Color.White
                                    )
                                }
                            }
                        }
                        if (hasTranslucentGrad) {
                            com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.applyGradientAlphaMaskToCanvas(
                                nativeCanvas = android.graphics.Canvas(shapeMaskBmp),
                                layer = layer,
                                bounds = localBounds
                            )
                        }
                        com.zenith.studio.effects.packs.LayerStylesEffectsPack.renderBackdropGlassEffect(
                            backdropBmp = currentBmp,
                            shapeMaskBmp = shapeMaskBmp,
                            baseColorArgb = layer.fill.solidColorArgb,
                            fx = fx,
                            isPreview = isInteracting,
                            layerFillOpacity = layerFillOpacity
                        )
                    } else {
                        SharedEffectRenderEngine.applySingleEffect(
                            source = currentBmp,
                            fx = fx,
                            isPreview = isInteracting
                        )
                    }
                }.getOrDefault(currentBmp)

                if (nextBmp !== currentBmp) {
                    TexturePool.releaseBitmap(currentBmp)
                    currentBmp = nextBmp
                }

                // Cache intermediate stage into RenderNode-backed intermediateStageCache
                if (activeRemainingFx.size >= 2) {
                    val stageKey = "${layer.id}_stage_${stageIdx}_$modeSuffix"
                    val stageCopy = cloneBitmapViaTexturePool(currentBmp)
                    intermediateStageCache.put(
                        stageKey,
                        IntermediateStageEntry(
                            stageHash = stagePrefixHashes[stageIdx],
                            bitmap = stageCopy,
                            renderNode = buildGpuRenderNodeForTexture("${layer.id}_s$stageIdx", stageCopy)
                        )
                    )
                }
                stageIdx++
            }
        }

        // Final Gradient Alpha Map pass: ensure any surface/backdrop effect on a translucent-gradient shape
        // respects the gradient stop opacity falloff (0% opacity stop = 0% effect visibility),
        // unless the bitmap includes baked exterior shadows/borders or an exterior/center stroke_fx.
        val hasStrokeFx = activeRemainingFx.any { it.typeId == "stroke_fx" }
        if (hasTranslucentGrad && !hasActiveExteriorStyles(layer) && !hasStrokeFx) {
            com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.applyGradientAlphaMaskToCanvas(
                nativeCanvas = android.graphics.Canvas(currentBmp),
                layer = layer,
                bounds = localBounds
            )
        }

        return currentBmp
    }

    private fun computeLayerInteriorStateHash(
        layer: LayerModel,
        targetW: Int,
        targetH: Int,
        hasGlassFx: Boolean,
        backdropStateHash: Int = 0
    ): Int {
        var h = layer.id.hashCode()
        h = 31 * h + layer.kind.hashCode()
        h = 31 * h + targetW
        h = 31 * h + targetH
        // Only backdrop-sampling Glass effects depend on artboard position (posX, posY) and backdropStateHash!
        // All local layer effects & Custom XML Shaders (e.g., GM CRT TV Styles 3D V2) evaluate in local [0..1]
        // layer UV coordinates and rotate/translate in place via the canvas matrix without re-baking!
        if (hasGlassFx) {
            h = 31 * h + backdropStateHash
            h = 31 * h + layer.transform.posX.toBits()
            h = 31 * h + layer.transform.posY.toBits()
        }
        h = 31 * h + layer.transform.width.toBits()
        h = 31 * h + layer.transform.height.toBits()
        h = 31 * h + layer.transform.perspective.hashCode()
        h = 31 * h + layer.transform.mesh.hashCode()
        h = 31 * h + layer.fill.hashCode()
        h = 31 * h + layer.fillOpacity.toBits()
        h = 31 * h + layer.borderShadows.hashCode()
        h = 31 * h + com.zenith.studio.customfx.FxCacheInvalidator.computeFxStackSignature(layer.fxStack)
        if (com.zenith.studio.customfx.FxCacheInvalidator.hasActiveCustomFx(layer)) {
            h = 31 * h + com.zenith.studio.customfx.GlslUniformInjectorBridge.asyncRenderTickFlow.value.hashCode()
            h = 31 * h + com.zenith.studio.customfx.FxCacheInvalidator.currentEpoch().toInt()
        }
        h = 31 * h + layer.imageAdjust.hashCode()
        h = 31 * h + layer.threeD.hashCode()
        h = 31 * h + layer.shapeKind.hashCode()
        h = 31 * h + layer.shapeId.hashCode()
        h = 31 * h + layer.shapeParams.hashCode()
        h = 31 * h + layer.shapeTexture.hashCode()
        h = 31 * h + layer.cornerRadius.toBits()
        h = 31 * h + layer.polygonEdges
        h = 31 * h + layer.starInnerRadiusRatio.toBits()
        h = 31 * h + layer.strokeThickness.toBits()
        h = 31 * h + layer.textContent.hashCode()
        h = 31 * h + layer.fontSize.toBits()
        h = 31 * h + layer.fontFamily.hashCode()
        h = 31 * h + layer.fontAssetId.hashCode()
        h = 31 * h + (layer.customFontPath?.hashCode() ?: 0)
        h = 31 * h + layer.spans.hashCode()
        h = 31 * h + layer.textAlign.hashCode()
        h = 31 * h + layer.isBold.hashCode()
        h = 31 * h + layer.isItalic.hashCode()
        h = 31 * h + layer.isUnderlined.hashCode()
        h = 31 * h + layer.letterSpacing.toBits()
        h = 31 * h + layer.lineSpacing.toBits()
        h = 31 * h + layer.textCurveAngle.toBits()
        h = 31 * h + layer.textPathMode.hashCode()
        h = 31 * h + layer.targetPathLayerId.hashCode()
        h = 31 * h + layer.textPathProgressPct.toBits()
        h = 31 * h + layer.textPathRadiusPx.toBits()
        h = 31 * h + layer.textPathEdgeOffsetPx.toBits()
        h = 31 * h + layer.textPathAutoFitSpacing.hashCode()
        h = 31 * h + layer.textPathFlipSide.hashCode()
        h = 31 * h + layer.textPathShapeKind.hashCode()
        if (layer.effectiveTextPathMode() == com.zenith.studio.data.models.TextPathMode.FOLLOW_CUSTOM_LAYER) {
            val allLayers = TextPathEngine.currentArtboardLayers()
            val target = allLayers.firstOrNull { it.id == layer.targetPathLayerId } ?: allLayers.firstOrNull {
                it.id != layer.id && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER)
            }
            if (target != null) {
                h = 31 * h + target.shapeKind.hashCode()
                h = 31 * h + target.shapeParams.hashCode()
                h = 31 * h + target.transform.width.toBits()
                h = 31 * h + target.transform.height.toBits()
                h = 31 * h + target.bezierNodes.hashCode()
                h = 31 * h + target.bezierContours.hashCode()
                h = 31 * h + target.isPathClosed.hashCode()
            }
        }
        h = 31 * h + layer.glowRadius.toBits()
        h = 31 * h + layer.glowColorArgb.hashCode()
        h = 31 * h + (layer.imageUri?.hashCode() ?: 0)
        h = 31 * h + layer.bezierNodes.hashCode()
        h = 31 * h + layer.bezierContours.hashCode()
        h = 31 * h + layer.activeBezierContourIndex
        h = 31 * h + layer.isPathClosed.hashCode()
        h = 31 * h + layer.isPathFilled.hashCode()
        h = 31 * h + layer.rasterStrokes.size
        h = 31 * h + layer.brushPoints.size
        return h
    }
}
