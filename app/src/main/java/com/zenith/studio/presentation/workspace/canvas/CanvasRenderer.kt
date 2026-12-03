package com.zenith.studio.presentation.workspace.canvas

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.PerspectiveRepeatMode
import com.zenith.studio.data.models.RasterBrushStroke
import com.zenith.studio.domain.geometry.PerspectiveMath
import com.zenith.studio.domain.rendering.CanvasRenderContext
import com.zenith.studio.domain.rendering.CanvasRenderContextHolder
import com.zenith.studio.domain.rendering.ColorProfileEngine
import com.zenith.studio.domain.rendering.ComposePaintCache
import com.zenith.studio.domain.rendering.FreehandBrushEngine.drawScratchpadStroke
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.domain.rendering.RenderMode
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.presentation.workspace.canvas.CanvasGridAndRulerRenderer.drawConfiguredGrid
import com.zenith.studio.presentation.workspace.canvas.CanvasGridAndRulerRenderer.drawStudioRulers
import com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.drawLayerPrimitiveInterior
import com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.drawStackedDropShadows
import com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.drawStackedInnerShadowsAndBorders
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Primary Artboard & Layer Stack Compositor.
 *
 * Ensures that for BOTH selected and unselected layers:
 * 1. Exterior Drop Shadows and Outer Glows ([drawStackedDropShadows]) are ALWAYS rendered BEFORE
 *    any interior `clipPath` or bitmap baking so selecting a layer NEVER clips or hides its Drop Shadow.
 * 2. Active `fxStack` filters are evaluated via [LayerBitmapCacheManager.drawCachedOrBakeLayer]
 *    and [com.zenith.studio.effects.packs.SharedEffectRenderEngine].
 * 3. Perspective Form (3D Homography, Bilinear Coons-Patch, Self-Folding, Off/Inner/Horizon/Full Repeat)
 *    and Mesh Form (Catmull-Rom 64x64 Spline Lattice) are evaluated for both `Current Layer` and `Canvas`.
 * 4. Inner Shadows, Borders, and Bevels ([drawStackedInnerShadowsAndBorders]) are rendered on top.
 */
object CanvasRenderer {

    private class CachedArtboardEntry(
        val bitmap: Bitmap,
        val imageBitmap: androidx.compose.ui.graphics.ImageBitmap,
        val signature: Long,
        val scale: Float
    )

    private class SplitLayerCacheEntry(
        val artboardId: String,
        val activeLayerId: String,
        val staticSignature: Long,
        val scale: Float,
        val belowBitmap: Bitmap,
        val belowImage: androidx.compose.ui.graphics.ImageBitmap,
        val aboveBitmap: Bitmap?,
        val aboveImage: androidx.compose.ui.graphics.ImageBitmap?
    ) {
        fun recycleSafely() {
            TexturePool.releaseBitmap(belowBitmap)
            if (aboveBitmap != null) TexturePool.releaseBitmap(aboveBitmap)
        }
    }

    private const val MAX_CACHED_ARTBOARDS = 4
    private val perArtboardCache = java.util.concurrent.ConcurrentHashMap<String, CachedArtboardEntry>()

    @Volatile
    private var splitLayerCache: SplitLayerCacheEntry? = null

    val splitCacheHitCount = java.util.concurrent.atomic.AtomicInteger(0)
    val splitCacheMissCount = java.util.concurrent.atomic.AtomicInteger(0)
    val viewportCulledLayerCount = java.util.concurrent.atomic.AtomicInteger(0)
    val lastFrameDrawCalls = java.util.concurrent.atomic.AtomicInteger(0)
    val lastFrameCulledLayers = java.util.concurrent.atomic.AtomicInteger(0)
    val lastFrameUsedThreePassStack = java.util.concurrent.atomic.AtomicBoolean(false)
    val staticLayerBakeCount = java.util.concurrent.atomic.AtomicInteger(0)
    val staticLayerCacheHitCount = java.util.concurrent.atomic.AtomicInteger(0)

    init {
        com.zenith.studio.engine.DeviceTierProfiler.addBudgetChangeListener {
            invalidateSplitCacheForLayer("")
        }
    }

    fun resetDiagnosticsCounters() {
        splitCacheHitCount.set(0)
        splitCacheMissCount.set(0)
        viewportCulledLayerCount.set(0)
        lastFrameDrawCalls.set(0)
        lastFrameCulledLayers.set(0)
        lastFrameUsedThreePassStack.set(false)
        staticLayerBakeCount.set(0)
        staticLayerCacheHitCount.set(0)
    }

    fun cachedArtboardCount(): Int = perArtboardCache.size

    fun invalidateArtboardCache(artboardId: String) {
        if (artboardId.isBlank()) return
        perArtboardCache.remove(artboardId)?.let { entry ->
            if (!entry.bitmap.isRecycled) entry.bitmap.recycle()
        }
        val curSplit = splitLayerCache
        if (curSplit != null && curSplit.artboardId == artboardId) {
            splitLayerCache = null
            curSplit.recycleSafely()
        }
    }

    fun invalidateSplitCacheForLayer(layerId: String) {
        val curSplit = splitLayerCache
        if (curSplit != null && (curSplit.activeLayerId == layerId || layerId.isBlank())) {
            splitLayerCache = null
            curSplit.recycleSafely()
        }
    }

    fun clearArtboardCompositeCache() {
        val entries = perArtboardCache.values.toList()
        perArtboardCache.clear()
        for (entry in entries) {
            if (!entry.bitmap.isRecycled) entry.bitmap.recycle()
        }
        val curSplit = splitLayerCache
        splitLayerCache = null
        curSplit?.recycleSafely()
    }

    /**
     * Viewport Culling predicate: returns true when a layer's scaled & rotated bounding box
     * (expanded with a generous safety margin for drop shadows, borders, FX blur/glow,
     * and 3D extrusion) falls completely outside [visibleViewportRect].
     */
    fun shouldCullLayerForViewport(
        layer: LayerModel,
        visibleViewportRect: Rect?
    ): Boolean {
        if (visibleViewportRect == null) return false
        if (layer.kind == LayerKind.ADJUSTMENT || layer.kind == LayerKind.GROUP) return false
        val t = layer.transform
        val effH = if (layer.kind == LayerKind.TEXT) {
            maxOf(t.height, CanvasLayerPrimitiveDrawer.computeWrappedTextHeight(layer, t.width))
        } else {
            t.height
        }
        val baseW = t.width.coerceAtLeast(8f)
        val baseH = effH.coerceAtLeast(8f)
        val sx = abs(t.scaleX).coerceAtLeast(0.05f)
        val sy = abs(t.scaleY).coerceAtLeast(0.05f)
        val scaledHalfW = baseW * sx * 0.5f
        val scaledHalfH = baseH * sy * 0.5f
        val pivotX = t.posX + baseW * t.pivotX.coerceIn(0f, 1f)
        val pivotY = t.posY + baseH * t.pivotY.coerceIn(0f, 1f)
        val cx = pivotX + (t.posX + baseW * 0.5f - pivotX) * sx
        val cy = pivotY + (t.posY + baseH * 0.5f - pivotY) * sy
        val maxShadowPad = layer.borderShadows.maxOfOrNull { bs ->
            if (!bs.enabled) 0f else {
                maxOf(
                    bs.strokeWidth * 2f + maxOf(kotlin.math.abs(bs.borderOffsetX), kotlin.math.abs(bs.borderOffsetY)),
                    bs.shadowRadius * 2.5f + bs.shadowDistancePx + bs.shadowSpread
                )
            }
        } ?: 0f
        val fxPad = if (layer.fxStack.any { it.enabled }) 140f else 0f
        val threeDPad = if (layer.threeD.enabled) {
            com.zenith.studio.domain.three3d.Layer3DGeometryEngine.computeShadowCanvasPadding(
                state = layer.threeD,
                boundsW = baseW * sx,
                boundsH = baseH * sy
            )
        } else 0f
        val extraMargin = maxOf(32f, maxShadowPad * maxOf(sx, sy), fxPad, threeDPad)
        val diagHalf = kotlin.math.hypot(scaledHalfW, scaledHalfH) + extraMargin
        val layerLeft = cx - diagHalf
        val layerRight = cx + diagHalf
        val layerTop = cy - diagHalf
        val layerBottom = cy + diagHalf
        return layerRight < visibleViewportRect.left ||
            layerLeft > visibleViewportRect.right ||
            layerBottom < visibleViewportRect.top ||
            layerTop > visibleViewportRect.bottom
    }

    private fun trimPerArtboardCacheIfNeeded(keepKey: String) {
        if (perArtboardCache.size <= MAX_CACHED_ARTBOARDS) return
        val toRemove = perArtboardCache.keys.firstOrNull { it != keepKey } ?: return
        perArtboardCache.remove(toRemove)?.let { old ->
            if (!old.bitmap.isRecycled) old.bitmap.recycle()
        }
    }

    /**
     * Renders or retrieves a cached offscreen composite [androidx.compose.ui.graphics.ImageBitmap]
     * for any artboard (active or secondary/inactive) so all artboards remain 100% visible side-by-side
     * and strictly isolated from one another.
     */
    fun getOrRenderArtboardPreviewImage(
        artboard: ArtboardModel,
        config: CanvasConfig = CanvasConfig(),
        isLowRamMode: Boolean = false
    ): androidx.compose.ui.graphics.ImageBitmap {
        val abW = artboard.widthPx.toFloat().coerceAtLeast(1f)
        val abH = artboard.heightPx.toFloat().coerceAtLeast(1f)
        val asyncTick = com.zenith.studio.customfx.GlslUniformInjectorBridge.asyncRenderTickFlow.value
        val sig = computeArtboardContentSignature(
            artboard = artboard,
            config = config,
            activeScratchpadStroke = null,
            isInteracting = false,
            isLowRamMode = isLowRamMode,
            asyncShaderTick = asyncTick
        )
        val cacheKey = artboard.id.ifBlank { "artboard_${artboard.offsetX.toInt()}_${artboard.offsetY.toInt()}" }
        val existing = perArtboardCache[cacheKey]
        if (existing != null && existing.signature == sig && !existing.bitmap.isRecycled) {
            return existing.imageBitmap
        }
        val tierMaxTex = com.zenith.studio.engine.DeviceTierProfiler.activeBudget.value.maxPreviewTexturePx.toFloat()
        val maxCap = min(tierMaxTex, if (isLowRamMode) 720f else 1080f)
        val scale = min(1f, maxCap / maxOf(abW, abH).coerceAtLeast(1f)).coerceIn(0.25f, 1f)
        val targetW = (abW * scale).roundToInt().coerceAtLeast(1)
        val targetH = (abH * scale).roundToInt().coerceAtLeast(1)
        val targetBmp = if (existing != null && !existing.bitmap.isRecycled &&
            existing.bitmap.width == targetW && existing.bitmap.height == targetH
        ) {
            existing.bitmap
        } else {
            if (existing != null && !existing.bitmap.isRecycled) {
                existing.bitmap.recycle()
            }
            Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        }
        targetBmp.eraseColor(AndroidColor.TRANSPARENT)
        val composeImg = targetBmp.asImageBitmap()
        val offscreenCanvas = Canvas(composeImg)
        val subScope = CanvasDrawScope()
        subScope.draw(
            density = Density(1f, 1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = offscreenCanvas,
            size = Size(targetW.toFloat(), targetH.toFloat())
        ) {
            withTransform({
                scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
            }) {
                drawArtboard(
                    artboard = artboard,
                    config = config,
                    renderContext = CanvasRenderContext(mode = RenderMode.PREVIEW, scale = scale),
                    activeScratchpadStroke = null,
                    selectedLayerId = null,
                    isInteracting = false,
                    isLowRamMode = isLowRamMode
                )
            }
        }
        perArtboardCache[cacheKey] = CachedArtboardEntry(targetBmp, composeImg, sig, scale)
        trimPerArtboardCacheIfNeeded(cacheKey)
        return composeImg
    }

    private fun computeArtboardContentSignature(
        artboard: ArtboardModel,
        config: CanvasConfig,
        activeScratchpadStroke: RasterBrushStroke?,
        isInteracting: Boolean,
        isLowRamMode: Boolean,
        asyncShaderTick: Long
    ): Long {
        var h = 1125899906842597L
        h = 31L * h + artboard.id.hashCode()
        h = 31L * h + artboard.widthPx
        h = 31L * h + artboard.heightPx
        h = 31L * h + artboard.backgroundColorArgb
        h = 31L * h + artboard.perspective.hashCode()
        h = 31L * h + artboard.mesh.hashCode()
        h = 31L * h + config.colorProfile.hashCode()
        h = 31L * h + if (isInteracting) 1L else 0L
        h = 31L * h + if (isLowRamMode) 1L else 0L
        h = 31L * h + asyncShaderTick
        h = 31L * h + com.zenith.studio.data.repository.AssetImportEngine.getActiveProxyGeneration()
        for (layer in artboard.layers) {
            h = 31L * h + layer.hashCode()
        }
        if (activeScratchpadStroke != null) {
            h = 31L * h + activeScratchpadStroke.points.size
            h = 31L * h + (activeScratchpadStroke.points.lastOrNull()?.hashCode() ?: 0)
            h = 31L * h + activeScratchpadStroke.colorArgb
            h = 31L * h + activeScratchpadStroke.strokeWidth.toBits()
            h = 31L * h + if (activeScratchpadStroke.isEraser) 1L else 0L
        }
        return h
    }

    private fun computeStaticLayersSignature(
        artboard: ArtboardModel,
        excludeLayerId: String,
        config: CanvasConfig,
        isLowRamMode: Boolean,
        asyncShaderTick: Long
    ): Long {
        var h = 1469598103934665603L
        h = 31L * h + artboard.id.hashCode()
        h = 31L * h + excludeLayerId.hashCode()
        h = 31L * h + artboard.widthPx
        h = 31L * h + artboard.heightPx
        h = 31L * h + artboard.backgroundColorArgb
        h = 31L * h + config.colorProfile.hashCode()
        h = 31L * h + if (isLowRamMode) 1L else 0L
        h = 31L * h + asyncShaderTick
        h = 31L * h + com.zenith.studio.data.repository.AssetImportEngine.getActiveProxyGeneration()
        for (layer in artboard.layers) {
            if (layer.id != excludeLayerId) {
                h = 31L * h + layer.hashCode()
            }
        }
        return h
    }

    private fun canUseSplitStaticLayerCache(
        artboard: ArtboardModel,
        transientLayerId: String?
    ): com.zenith.studio.effects.gpu.SandwichPlan? {
        if (transientLayerId.isNullOrBlank()) return null
        if (PerspectiveMath.hasActivePerspectiveDeform(artboard.perspective) ||
            PerspectiveMath.hasActiveMeshDeform(artboard.mesh) ||
            artboard.layers.any { it.visible && it.opacity > 0.002f && it.kind == LayerKind.ADJUSTMENT }
        ) {
            return null
        }
        val plan = com.zenith.studio.effects.gpu.SandwichCache.planSandwich(artboard, transientLayerId)
        val activeLayer = plan.activeLayer ?: return null
        if (!plan.canUseSandwich || !activeLayer.visible || activeLayer.kind == LayerKind.GROUP || activeLayer.parentGroupId != null) {
            return null
        }
        val activeMaskMode = activeLayer.effectiveMaskMode()
        if (activeMaskMode != com.zenith.studio.data.models.LayerMaskMode.NONE &&
            activeMaskMode != com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT
        ) {
            return null
        }
        val nextLayer = artboard.layers.getOrNull(plan.activeIndex + 1)
        if (nextLayer != null && nextLayer.effectiveMaskMode() != com.zenith.studio.data.models.LayerMaskMode.NONE) {
            return null
        }
        return plan
    }

    private fun renderLayerSliceToBitmap(
        artboard: ArtboardModel,
        layersSlice: List<LayerModel>,
        includeBackground: Boolean,
        abW: Float,
        abH: Float,
        scale: Float,
        targetW: Int,
        targetH: Int,
        config: CanvasConfig,
        isLowRamMode: Boolean
    ): Pair<Bitmap, androidx.compose.ui.graphics.ImageBitmap> {
        val bmp = TexturePool.acquireBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(AndroidColor.TRANSPARENT)
        val img = bmp.asImageBitmap()
        val offscreenCanvas = Canvas(img)
        val subScope = CanvasDrawScope()
        val sliceArtboard = artboard.copy(
            layers = layersSlice,
            backgroundColorArgb = if (includeBackground) artboard.backgroundColorArgb else 0x00000000L
        )
        subScope.draw(
            density = Density(1f, 1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = offscreenCanvas,
            size = Size(targetW.toFloat(), targetH.toFloat())
        ) {
            withTransform({
                scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
            }) {
                drawArtboard(
                    artboard = sliceArtboard,
                    config = config,
                    renderContext = CanvasRenderContext(mode = RenderMode.PREVIEW, scale = scale),
                    activeScratchpadStroke = null,
                    selectedLayerId = null,
                    visibleViewportRect = null,
                    isInteracting = false,
                    isLowRamMode = isLowRamMode
                )
            }
        }
        return bmp to img
    }

    private fun computeSafeUpperLayerSaveRect(
        layer: LayerModel,
        abW: Float,
        abH: Float
    ): android.graphics.RectF {
        val t = layer.transform
        if (t.perspective.enabled || t.mesh.enabled || t.splitWarpEnabled) {
            return android.graphics.RectF(0f, 0f, abW, abH)
        }
        val w = (t.width.coerceAtLeast(1f) * abs(t.scaleX).coerceAtLeast(0.05f))
        val h = (t.height.coerceAtLeast(1f) * abs(t.scaleY).coerceAtLeast(0.05f))
        val cx = t.posX + t.width * 0.5f
        val cy = t.posY + t.height * 0.5f
        val halfDiag = kotlin.math.hypot(w.toDouble(), h.toDouble()).toFloat() * 0.5f + 128f
        val l = (cx - halfDiag).coerceIn(0f, abW)
        val top = (cy - halfDiag).coerceIn(0f, abH)
        val r = (cx + halfDiag).coerceIn(l, abW)
        val b = (cy + halfDiag).coerceIn(top, abH)
        return android.graphics.RectF(l, top, r, b)
    }

    fun DrawScope.drawArtboardContent(
        artboard: ArtboardModel,
        config: CanvasConfig,
        activeScratchpadStroke: RasterBrushStroke? = null,
        selectedLayerId: String? = null,
        visibleViewportRect: Rect? = null,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false,
        showRulerBadges: Boolean = false,
        activeDraggedRulerId: String? = null,
        transientLayerId: String? = null,
        transientDeltaX: Float = 0f,
        transientDeltaY: Float = 0f,
        transientRotationDeg: Float? = null,
        transientGesture: TransientCanvasGestureState? = null,
        isViewportMoving: Boolean = false
    ) {
        val abW = artboard.widthPx.toFloat().coerceAtLeast(1f)
        val abH = artboard.heightPx.toFloat().coerceAtLeast(1f)
        val artboardBounds = Rect(0f, 0f, abW, abH)
        if (visibleViewportRect != null && !artboardBounds.overlaps(visibleViewportRect)) {
            viewportCulledLayerCount.addAndGet(artboard.layers.size)
            lastFrameCulledLayers.set(artboard.layers.size)
            lastFrameDrawCalls.set(0)
            lastFrameUsedThreePassStack.set(false)
            return
        }
        val asyncTick = com.zenith.studio.customfx.GlslUniformInjectorBridge.asyncRenderTickFlow.value

        // Fast Path: 3-Layer Sandwich Cache (`BottomCache` + live Active + associative `TopCache` + `liveTopLayers`).
        // Halts TopCache flattening strictly below any non-associative blend mode or backdrop-sampling glass layer!
        val sandwichPlan = if (activeScratchpadStroke == null) {
            canUseSplitStaticLayerCache(artboard, transientLayerId)
        } else null

        if (sandwichPlan != null && transientLayerId != null) {
            val splitActiveIdx = sandwichPlan.activeIndex
            val tierMaxTex = com.zenith.studio.engine.DeviceTierProfiler.activeBudget.value.maxPreviewTexturePx.toFloat()
            val splitMaxCap = min(tierMaxTex, if (isLowRamMode) 768f else 960f)
            val splitScale = min(1f, splitMaxCap / maxOf(abW, abH).coerceAtLeast(1f)).coerceIn(0.25f, 1f)
            val targetW = (abW * splitScale).roundToInt().coerceAtLeast(1)
            val targetH = (abH * splitScale).roundToInt().coerceAtLeast(1)
            val cacheKey = artboard.id.ifBlank { "artboard_${artboard.offsetX.toInt()}_${artboard.offsetY.toInt()}" }
            val staticSig = computeStaticLayersSignature(
                artboard = artboard,
                excludeLayerId = transientLayerId,
                config = config,
                isLowRamMode = isLowRamMode,
                asyncShaderTick = asyncTick
            )
            val existingSplit = splitLayerCache
            val entry = if (
                existingSplit != null &&
                existingSplit.artboardId == cacheKey &&
                existingSplit.activeLayerId == transientLayerId &&
                existingSplit.staticSignature == staticSig &&
                !existingSplit.belowBitmap.isRecycled &&
                (existingSplit.aboveBitmap == null || !existingSplit.aboveBitmap.isRecycled)
            ) {
                splitCacheHitCount.incrementAndGet()
                existingSplit
            } else {
                splitCacheMissCount.incrementAndGet()
                existingSplit?.recycleSafely()
                val belowLayers = sandwichPlan.bottomLayers
                val topCacheLayers = sandwichPlan.topCacheLayers
                val (belowBmp, belowImg) = renderLayerSliceToBitmap(
                    artboard = artboard,
                    layersSlice = belowLayers,
                    includeBackground = true,
                    abW = abW,
                    abH = abH,
                    scale = splitScale,
                    targetW = targetW,
                    targetH = targetH,
                    config = config,
                    isLowRamMode = isLowRamMode
                )
                val abovePair = if (topCacheLayers.any { it.visible && it.opacity > 0.002f }) {
                    renderLayerSliceToBitmap(
                        artboard = artboard,
                        layersSlice = topCacheLayers,
                        includeBackground = false,
                        abW = abW,
                        abH = abH,
                        scale = splitScale,
                        targetW = targetW,
                        targetH = targetH,
                        config = config,
                        isLowRamMode = isLowRamMode
                    )
                } else null
                SplitLayerCacheEntry(
                    artboardId = cacheKey,
                    activeLayerId = transientLayerId,
                    staticSignature = staticSig,
                    scale = splitScale,
                    belowBitmap = belowBmp,
                    belowImage = belowImg,
                    aboveBitmap = abovePair?.first,
                    aboveImage = abovePair?.second
                ).also { splitLayerCache = it }
            }

            var frameDraws = 0
            var frameCulled = 0

            // 1A. Composite cached static layers below active layer in <0.1ms
            drawImage(
                image = entry.belowImage,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(entry.belowImage.width, entry.belowImage.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(abW.roundToInt().coerceAtLeast(1), abH.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.Low
            )
            frameDraws++

            // 1B. Draw ONLY the moving/rotating/scrubbed active layer clipped to artboard
            val baseActiveLayer = artboard.layers[splitActiveIdx]
            val movedLayer = transientGesture?.applyToLayerForOverlay(baseActiveLayer) ?: baseActiveLayer.copy(
                transform = baseActiveLayer.transform.copy(
                    posX = baseActiveLayer.transform.posX + transientDeltaX,
                    posY = baseActiveLayer.transform.posY + transientDeltaY,
                    rotation = transientRotationDeg ?: baseActiveLayer.transform.rotation
                )
            )
            val bgColor = ColorProfileEngine.applyColorProfile(Color(artboard.backgroundColorArgb.toInt()), config.colorProfile)
            clipRect(left = 0f, top = 0f, right = abW, bottom = abH) {
                com.zenith.studio.domain.rendering.TextPathEngine.withArtboardLayers(artboard.layers) {
                    if (!shouldCullLayerForViewport(movedLayer, visibleViewportRect)) {
                        frameDraws++
                        val popOutBaseLayer = if (movedLayer.effectiveMaskMode() == com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT) {
                            com.zenith.studio.domain.rendering.PopOutMaskEngine.findTargetMaskLayerBelow(
                                layers = artboard.layers,
                                activeLayerId = movedLayer.id
                            )
                        } else null
                        if (popOutBaseLayer != null) {
                            val native = drawContext.canvas.nativeCanvas
                            val saveRect = computeSafeUpperLayerSaveRect(movedLayer, abW, abH)
                            val popSave = native.saveLayer(saveRect.left, saveRect.top, saveRect.right, saveRect.bottom, null)
                            try {
                                drawSingleArtboardLayer(
                                    layer = movedLayer,
                                    belowLayers = sandwichPlan.bottomLayers,
                                    artboardWidth = abW,
                                    artboardHeight = abH,
                                    artboardBgColor = bgColor,
                                    config = config,
                                    selectedLayerId = selectedLayerId,
                                    isInteracting = true,
                                    isLowRamMode = isLowRamMode
                                )
                                val popConfig = movedLayer.selectiveMask.toPopOutMaskConfig(
                                    enabled = true,
                                    resolvedTargetMaskLayerId = popOutBaseLayer.id
                                )
                                com.zenith.studio.domain.rendering.PopOutMaskEngine.applyPopOutMaskToCanvas(
                                    nativeCanvas = native,
                                    baseLayer = popOutBaseLayer,
                                    config = popConfig,
                                    abW = abW,
                                    abH = abH,
                                    renderScale = splitScale,
                                    isExport = false,
                                    tileClipRect = null,
                                    renderBaseIntoCanvas = { baseCanvas, artToLocal ->
                                        val save = baseCanvas.save()
                                        try {
                                            baseCanvas.concat(artToLocal)
                                            val subComposeCanvas = Canvas(baseCanvas)
                                            val subScope = CanvasDrawScope()
                                            subScope.draw(
                                                density = Density(1f, 1f),
                                                layoutDirection = LayoutDirection.Ltr,
                                                canvas = subComposeCanvas,
                                                size = Size(abW, abH)
                                            ) {
                                                drawSingleArtboardLayer(
                                                    layer = popOutBaseLayer,
                                                    belowLayers = emptyList(),
                                                    artboardWidth = abW,
                                                    artboardHeight = abH,
                                                    artboardBgColor = Color.Transparent,
                                                    config = config,
                                                    selectedLayerId = null,
                                                    isInteracting = false,
                                                    isLowRamMode = isLowRamMode
                                                )
                                            }
                                        } finally {
                                            baseCanvas.restoreToCount(save)
                                        }
                                    }
                                )
                            } finally {
                                native.restoreToCount(popSave)
                            }
                        } else {
                            drawSingleArtboardLayer(
                                layer = movedLayer,
                                belowLayers = sandwichPlan.bottomLayers,
                                artboardWidth = abW,
                                artboardHeight = abH,
                                artboardBgColor = bgColor,
                                config = config,
                                selectedLayerId = selectedLayerId,
                                isInteracting = true,
                                isLowRamMode = isLowRamMode
                            )
                        }
                    } else {
                        viewportCulledLayerCount.incrementAndGet()
                        frameCulled++
                    }
                }
            }

            // 1C. Composite associative cached TopCache layers above active layer (if any) in <0.1ms
            entry.aboveImage?.let { aboveImg ->
                drawImage(
                    image = aboveImg,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(aboveImg.width, aboveImg.height),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(abW.roundToInt().coerceAtLeast(1), abH.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Low
                )
                frameDraws++
            }

            // 1D. Composite liveTopLayers (starting from the first non-associative blend or backdrop-sampling glass layer)
            if (sandwichPlan.liveTopLayers.isNotEmpty()) {
                val runningBelow = ArrayList<LayerModel>(
                    sandwichPlan.bottomLayers.size + 1 + sandwichPlan.topCacheLayers.size + sandwichPlan.liveTopLayers.size
                )
                runningBelow.addAll(sandwichPlan.bottomLayers)
                runningBelow.add(movedLayer)
                runningBelow.addAll(sandwichPlan.topCacheLayers)
                clipRect(left = 0f, top = 0f, right = abW, bottom = abH) {
                    com.zenith.studio.domain.rendering.TextPathEngine.withArtboardLayers(artboard.layers) {
                        for (liveLayer in sandwichPlan.liveTopLayers) {
                            if (!liveLayer.visible || liveLayer.opacity <= 0.002f) continue
                            if (!shouldCullLayerForViewport(liveLayer, visibleViewportRect)) {
                                drawSingleArtboardLayer(
                                    layer = liveLayer,
                                    belowLayers = runningBelow.toList(),
                                    artboardWidth = abW,
                                    artboardHeight = abH,
                                    artboardBgColor = bgColor,
                                    config = config,
                                    selectedLayerId = selectedLayerId,
                                    isInteracting = true,
                                    isLowRamMode = isLowRamMode
                                )
                                frameDraws++
                            } else {
                                viewportCulledLayerCount.incrementAndGet()
                                frameCulled++
                            }
                            runningBelow.add(liveLayer)
                        }
                    }
                }
            }

            if (config.gridEnabled || config.rulerEnabled) {
                drawConfiguredGrid(
                    abW = abW,
                    abH = abH,
                    config = config,
                    isInteracting = true,
                    isLowRamMode = isLowRamMode
                )
                frameDraws++
            }
            if (artboard.rulers.isNotEmpty()) {
                drawStudioRulers(
                    abW = abW,
                    abH = abH,
                    rulers = artboard.rulers,
                    showRulerBadges = showRulerBadges,
                    activeDraggedRulerId = activeDraggedRulerId
                )
                frameDraws++
            }
            lastFrameDrawCalls.set(frameDraws)
            lastFrameCulledLayers.set(frameCulled)
            lastFrameUsedThreePassStack.set(true)
            return
        }

        // Standard Composite Path (with optional single-layer transient delta when split cache isn't eligible)
        val hasTransientOverride = transientLayerId != null && (
            transientDeltaX != 0f ||
                transientDeltaY != 0f ||
                transientRotationDeg != null ||
                transientGesture?.hasInspectorPropertyOverride() == true
            )
        val effectiveArtboard = if (hasTransientOverride) {
            artboard.copy(
                layers = artboard.layers.map { l ->
                    if (l.id == transientLayerId) {
                        transientGesture?.applyToLayerForOverlay(l) ?: l.copy(
                            transform = l.transform.copy(
                                posX = l.transform.posX + transientDeltaX,
                                posY = l.transform.posY + transientDeltaY,
                                rotation = transientRotationDeg ?: l.transform.rotation
                            )
                        )
                    } else l
                }
            )
        } else artboard

        // Check if we can draw from this specific artboard's isolated cached composite
        val contentSig = computeArtboardContentSignature(
            artboard = effectiveArtboard,
            config = config,
            activeScratchpadStroke = activeScratchpadStroke,
            isInteracting = isInteracting,
            isLowRamMode = isLowRamMode,
            asyncShaderTick = asyncTick
        )

        val hasHdFocusedImage = effectiveArtboard.layers.any {
            it.visible && it.kind == LayerKind.IMAGE && it.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL
        }
        val maxCap = when {
            isLowRamMode -> 960f
            isInteracting -> 960f
            hasHdFocusedImage -> 2048f
            else -> 1440f
        }
        val scale = min(1f, maxCap / maxOf(abW, abH).coerceAtLeast(1f)).coerceIn(0.25f, 1f)
        val targetW = (abW * scale).roundToInt().coerceAtLeast(1)
        val targetH = (abH * scale).roundToInt().coerceAtLeast(1)

        val cacheKey = effectiveArtboard.id.ifBlank { "artboard_${effectiveArtboard.offsetX.toInt()}_${effectiveArtboard.offsetY.toInt()}" }
        val existingEntry = perArtboardCache[cacheKey]
        val compositeImg: androidx.compose.ui.graphics.ImageBitmap = if (
            existingEntry != null &&
            existingEntry.signature == contentSig &&
            !existingEntry.bitmap.isRecycled &&
            existingEntry.bitmap.width == targetW &&
            existingEntry.bitmap.height == targetH
        ) {
            existingEntry.imageBitmap
        } else {
            val targetBmp = if (
                existingEntry != null &&
                !existingEntry.bitmap.isRecycled &&
                existingEntry.bitmap.width == targetW &&
                existingEntry.bitmap.height == targetH
            ) {
                existingEntry.bitmap
            } else {
                if (existingEntry != null && !existingEntry.bitmap.isRecycled) {
                    com.zenith.studio.effects.memory.TexturePool.releaseBitmap(existingEntry.bitmap)
                }
                com.zenith.studio.effects.memory.TexturePool.acquireBitmap(
                    targetW,
                    targetH,
                    Bitmap.Config.ARGB_8888
                )
            }
            targetBmp.eraseColor(AndroidColor.TRANSPARENT)

            val composeImg = targetBmp.asImageBitmap()
            val offscreenCanvas = Canvas(composeImg)
            val subScope = CanvasDrawScope()
            subScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = offscreenCanvas,
                size = Size(targetW.toFloat(), targetH.toFloat())
            ) {
                withTransform({
                    scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                }) {
                    drawArtboard(
                        artboard = effectiveArtboard,
                        config = config,
                        renderContext = CanvasRenderContext(mode = RenderMode.PREVIEW, scale = scale),
                        activeScratchpadStroke = activeScratchpadStroke,
                        selectedLayerId = selectedLayerId,
                        visibleViewportRect = artboardBounds,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode
                    )
                }
            }
            perArtboardCache[cacheKey] = CachedArtboardEntry(targetBmp, composeImg, contentSig, scale)
            trimPerArtboardCacheIfNeeded(cacheKey)
            composeImg
        }

        // 1. Draw the cached Artboard Content Layer in <0.05ms (zero layer/shader re-evaluation on pan/zoom/rotate!)
        drawImage(
            image = compositeImg,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(compositeImg.width, compositeImg.height),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(abW.roundToInt().coerceAtLeast(1), abH.roundToInt().coerceAtLeast(1)),
            filterQuality = if (isInteracting || isViewportMoving) FilterQuality.Low else FilterQuality.Medium
        )
        var standardDraws = 1

        // 2. Mathematical Grid Overlay & Studio Rulers (vector crisp at any zoom level)
        if (config.gridEnabled || config.rulerEnabled) {
            drawConfiguredGrid(
                abW = abW,
                abH = abH,
                config = config,
                isInteracting = isInteracting,
                isLowRamMode = isLowRamMode
            )
            standardDraws++
        }

        if (effectiveArtboard.rulers.isNotEmpty()) {
            drawStudioRulers(
                abW = abW,
                abH = abH,
                rulers = effectiveArtboard.rulers,
                showRulerBadges = showRulerBadges,
                activeDraggedRulerId = activeDraggedRulerId
            )
            standardDraws++
        }
        lastFrameDrawCalls.set(standardDraws)
        lastFrameCulledLayers.set(0)
        lastFrameUsedThreePassStack.set(false)
    }

    /**
     * Single Source of Truth Artboard Renderer.
     * Both interactive live preview ([RenderMode.PREVIEW]) and offscreen full-resolution export
     * ([RenderMode.EXPORT]) execute this exact same artboard-space pipeline parameterized by
     * [renderContext].
     */
    fun DrawScope.drawArtboard(
        artboard: ArtboardModel,
        config: CanvasConfig,
        renderContext: CanvasRenderContext = CanvasRenderContextHolder.current(),
        transparentBackground: Boolean = false,
        tileClipRect: Rect? = null,
        activeScratchpadStroke: RasterBrushStroke? = null,
        selectedLayerId: String? = null,
        visibleViewportRect: Rect? = null,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false
    ) = CanvasRenderContextHolder.withContext(renderContext) {
        com.zenith.studio.domain.rendering.TextPathEngine.withArtboardLayers(artboard.layers) {
            val isExport = renderContext.isExport
            if (!isExport) {
                com.zenith.studio.data.repository.AssetImportEngine.syncActiveArtboardImageQualityModes(artboard.layers)
            }
            val abW = artboard.widthPx.toFloat().coerceAtLeast(1f)
            val abH = artboard.heightPx.toFloat().coerceAtLeast(1f)
            val rawBg = Color(artboard.backgroundColorArgb.toInt())
            val bgColor = if (transparentBackground) {
                Color.Transparent
            } else {
                ColorProfileEngine.applyColorProfile(rawBg, config.colorProfile)
            }
            val effectiveInteracting = if (isExport) false else isInteracting
            val effectiveLowRam = if (isExport) false else isLowRamMode
            val effectiveSelectedId = if (isExport) null else selectedLayerId
            val effectiveScratchpad = if (isExport) null else activeScratchpadStroke

            val hasBlendedLayers = artboard.layers.any { it.visible && it.blendMode != LayerBlendMode.NORMAL }
            val artboardSaveCount = if (hasBlendedLayers) {
                drawContext.canvas.nativeCanvas.saveLayer(0f, 0f, abW, abH, null)
            } else {
                -1
            }
            try {
                if (!transparentBackground) {
                    drawRect(
                        color = bgColor,
                        topLeft = Offset.Zero,
                        size = Size(abW, abH)
                    )
                }

                val hasCanvasPerspective = PerspectiveMath.hasActivePerspectiveDeform(artboard.perspective)
                val hasCanvasMesh = PerspectiveMath.hasActiveMeshDeform(artboard.mesh)
                val hasAdjustmentLayers = artboard.layers.any {
                    it.visible && it.opacity > 0.002f && it.kind == LayerKind.ADJUSTMENT
                }

                clipRect(left = 0f, top = 0f, right = abW, bottom = abH) {
                    if (hasCanvasPerspective || hasCanvasMesh) {
                        drawCanvasWarpedLayerStack(
                            artboard = artboard,
                            abW = abW,
                            abH = abH,
                            bgColor = bgColor,
                            config = config,
                            activeScratchpadStroke = effectiveScratchpad,
                            selectedLayerId = effectiveSelectedId,
                            isInteracting = effectiveInteracting,
                            isLowRamMode = effectiveLowRam
                        )
                    } else if (hasAdjustmentLayers) {
                        drawArtboardWithAdjustmentLayers(
                            artboard = artboard,
                            abW = abW,
                            abH = abH,
                            bgColor = bgColor,
                            transparentBackground = transparentBackground,
                            config = config,
                            activeScratchpadStroke = effectiveScratchpad,
                            selectedLayerId = effectiveSelectedId,
                            isInteracting = effectiveInteracting,
                            isLowRamMode = effectiveLowRam
                        )
                    } else {
                        val liveEraserTargetId = if (effectiveScratchpad?.isEraser == true) {
                            effectiveSelectedId?.takeIf { selId -> artboard.layers.any { it.id == selId && it.visible && it.kind != LayerKind.ADJUSTMENT } }
                                ?: artboard.layers.lastOrNull {
                                    it.visible && it.kind != LayerKind.ADJUSTMENT
                                }?.id
                        } else null

                        val activeGroupIds = artboard.layers.asSequence()
                            .filter { it.kind == LayerKind.GROUP }
                            .map { it.id }
                            .toSet()

                        val topLevelEntries = artboard.layers.withIndex().filter { (_, layer) ->
                            (layer.parentGroupId == null || layer.parentGroupId !in activeGroupIds) &&
                                layer.visible && layer.opacity > 0.002f
                        }

                        fun DrawScope.renderOneTopLevelEntry(
                            indexedLayer: IndexedValue<LayerModel>,
                            allowTileFrustumCull: Boolean
                        ) {
                            val index = indexedLayer.index
                            val layer = indexedLayer.value
                            if (layer.kind == LayerKind.GROUP) {
                                val groupChildren = artboard.layers.filter { it.parentGroupId == layer.id && it.visible && it.opacity > 0.002f }
                                if (groupChildren.isNotEmpty()) {
                                    val belowGroupLayers = artboard.layers.subList(0, index).filter { it.parentGroupId != layer.id }
                                    drawGroupCompositeLayer(
                                        groupLayer = layer,
                                        childLayers = groupChildren,
                                        belowLayers = belowGroupLayers,
                                        artboardWidth = abW,
                                        artboardHeight = abH,
                                        artboardBgColor = bgColor,
                                        config = config,
                                        selectedLayerId = effectiveSelectedId,
                                        isInteracting = effectiveInteracting,
                                        isLowRamMode = effectiveLowRam
                                    )
                                }
                                return
                            }

                            if (tileClipRect != null && allowTileFrustumCull) {
                                val persp = layer.transform.perspective
                                val skipFrustumCull = layer.kind == LayerKind.BEZIER ||
                                    persp.repeatMode == PerspectiveRepeatMode.HORIZON ||
                                    persp.repeatMode == PerspectiveRepeatMode.FULL ||
                                    PerspectiveMath.hasActiveMeshDeform(layer.transform.mesh)
                                if (!skipFrustumCull) {
                                    val t = layer.transform
                                    val margin = 240f
                                    val layerRect = Rect(
                                        left = t.posX - margin,
                                        top = t.posY - margin,
                                        right = t.posX + t.width + margin,
                                        bottom = t.posY + t.height + margin
                                    )
                                    if (!tileClipRect.overlaps(layerRect)) return
                                }
                            }

                            val isLayerInteracting = effectiveInteracting && (effectiveSelectedId == null || layer.id == effectiveSelectedId)
                            val isLiveEraserTarget = liveEraserTargetId == layer.id && effectiveScratchpad != null
                            val liveEraseSave = if (isLiveEraserTarget) {
                                drawContext.canvas.nativeCanvas.saveLayer(0f, 0f, abW, abH, null)
                            } else -1
                            try {
                                drawSingleArtboardLayer(
                                    layer = layer,
                                    belowLayers = if (index > 0) artboard.layers.subList(0, index) else emptyList(),
                                    artboardWidth = abW,
                                    artboardHeight = abH,
                                    artboardBgColor = bgColor,
                                    config = config,
                                    selectedLayerId = effectiveSelectedId,
                                    isInteracting = isLayerInteracting,
                                    isLowRamMode = effectiveLowRam
                                )
                                if (isLiveEraserTarget && effectiveScratchpad != null) {
                                    with(com.zenith.studio.domain.rendering.FreehandBrushEngine) {
                                        drawEraserStrokeMask(effectiveScratchpad, offsetX = 0f, offsetY = 0f)
                                    }
                                }
                            } finally {
                                if (liveEraseSave != -1) {
                                    drawContext.canvas.nativeCanvas.restoreToCount(liveEraseSave)
                                }
                            }
                        }

                        var cursor = 0
                        while (cursor < topLevelEntries.size) {
                            val baseEntry = topLevelEntries[cursor]
                            var nextCursor = cursor + 1
                            while (nextCursor < topLevelEntries.size &&
                                topLevelEntries[nextCursor].value.effectiveMaskMode() != com.zenith.studio.data.models.LayerMaskMode.NONE
                            ) {
                                nextCursor++
                            }
                            if (nextCursor == cursor + 1) {
                                if (!isExport && visibleViewportRect != null &&
                                    shouldCullLayerForViewport(baseEntry.value, visibleViewportRect)
                                ) {
                                    viewportCulledLayerCount.incrementAndGet()
                                } else {
                                    renderOneTopLevelEntry(baseEntry, allowTileFrustumCull = true)
                                }
                            } else {
                                val maskedEntries = topLevelEntries.subList(cursor + 1, nextCursor)
                                drawMaskedLayerChainWithSelectiveSupport(
                                    baseEntry = baseEntry,
                                    maskedEntries = maskedEntries,
                                    abW = abW,
                                    abH = abH,
                                    renderScale = if (isExport) renderContext.scale.coerceIn(0.25f, 4f) else renderContext.scale.coerceIn(0.25f, 1.5f),
                                    isExport = isExport,
                                    tileClipRect = tileClipRect?.let {
                                        android.graphics.RectF(it.left, it.top, it.right, it.bottom)
                                    },
                                    renderEntry = { entry -> renderOneTopLevelEntry(entry, allowTileFrustumCull = false) }
                                )
                            }
                            cursor = nextCursor
                        }

                        // Live Freehand Brush Scratchpad Stroke (non-eraser, preview only)
                        if (effectiveScratchpad != null && !effectiveScratchpad.isEraser && effectiveScratchpad.points.isNotEmpty()) {
                            drawScratchpadStroke(
                                stroke = effectiveScratchpad,
                                artboardBgColor = bgColor,
                                artboardWidth = artboard.widthPx,
                                artboardHeight = artboard.heightPx
                            )
                        }
                    }
                }
            } finally {
                if (artboardSaveCount != -1) {
                    drawContext.canvas.nativeCanvas.restoreToCount(artboardSaveCount)
                }
                if (!isExport) {
                    com.zenith.studio.effects.gpu.GraphicsBackendController.markFirstFrameSucceeded()
                }
            }
        }
    }

    fun DrawScope.drawArtboardForExport(
        artboard: ArtboardModel,
        config: CanvasConfig,
        transparentBackground: Boolean = false,
        tileClipRect: Rect? = null,
        renderContext: CanvasRenderContext? = null
    ) {
        val activeCtx = renderContext ?: CanvasRenderContextHolder.current().let { cur ->
            if (cur.isExport) cur else CanvasRenderContext(mode = RenderMode.EXPORT, scale = 1f)
        }
        drawArtboard(
            artboard = artboard,
            config = config,
            renderContext = activeCtx,
            transparentBackground = transparentBackground,
            tileClipRect = tileClipRect
        )
    }

    /**
     * Renders the artboard through a pooled offscreen bitmap whenever one or more visible
     * non-destructive `LayerKind.ADJUSTMENT` layers (Levels, RGB Curves, Hue/Sat, Color Balance,
     * Gradient Map) are present, executing fused single-pass pixel transformations on the stack below.
     */
    private fun DrawScope.drawArtboardWithAdjustmentLayers(
        artboard: ArtboardModel,
        abW: Float,
        abH: Float,
        bgColor: Color,
        transparentBackground: Boolean,
        config: CanvasConfig,
        activeScratchpadStroke: RasterBrushStroke?,
        selectedLayerId: String?,
        isInteracting: Boolean,
        isLowRamMode: Boolean
    ) {
        val renderCtx = CanvasRenderContextHolder.current()
        val maxCap = when {
            renderCtx.isExport -> (maxOf(abW, abH) * renderCtx.scale).coerceIn(1080f, 4096f)
            isInteracting -> 640f
            isLowRamMode -> 720f
            else -> 1080f
        }
        val proxyScale = if (renderCtx.isExport) {
            min(renderCtx.scale, 4096f / maxOf(abW, abH).coerceAtLeast(1f)).coerceIn(0.25f, 4f)
        } else {
            min(1f, maxCap / maxOf(abW, abH).coerceAtLeast(1f)).coerceIn(0.25f, 1f)
        }
        val maxDimInt = if (renderCtx.isExport) 4096 else 1080
        val bmpW = (abW * proxyScale).roundToInt().coerceIn(32, maxDimInt)
        val bmpH = (abH * proxyScale).roundToInt().coerceIn(32, maxDimInt)

        val targetBmp = TexturePool.acquireBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        try {
            targetBmp.eraseColor(if (transparentBackground) AndroidColor.TRANSPARENT else artboard.backgroundColorArgb.toInt())
            val composeCanvas = Canvas(targetBmp.asImageBitmap())
            val subScope = CanvasDrawScope()

            val activeGroupIds = artboard.layers.asSequence()
                .filter { it.kind == LayerKind.GROUP }
                .map { it.id }
                .toSet()
            val topLevelEntries = artboard.layers.withIndex().filter { (_, layer) ->
                (layer.parentGroupId == null || layer.parentGroupId !in activeGroupIds) &&
                    layer.visible && layer.opacity > 0.002f
            }

            fun DrawScope.renderSingleEntry(indexedLayer: IndexedValue<LayerModel>) {
                val index = indexedLayer.index
                val layer = indexedLayer.value
                if (layer.kind == LayerKind.ADJUSTMENT) return
                if (layer.kind == LayerKind.GROUP) {
                    val groupChildren = artboard.layers.filter { it.parentGroupId == layer.id && it.visible && it.opacity > 0.002f }
                    if (groupChildren.isNotEmpty()) {
                        val belowGroupLayers = artboard.layers.subList(0, index).filter { it.parentGroupId != layer.id }
                        drawGroupCompositeLayer(
                            groupLayer = layer,
                            childLayers = groupChildren,
                            belowLayers = belowGroupLayers,
                            artboardWidth = abW,
                            artboardHeight = abH,
                            artboardBgColor = bgColor,
                            config = config,
                            selectedLayerId = selectedLayerId,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                    return
                }
                drawSingleArtboardLayer(
                    layer = layer,
                    belowLayers = if (index > 0) artboard.layers.subList(0, index) else emptyList(),
                    artboardWidth = abW,
                    artboardHeight = abH,
                    artboardBgColor = bgColor,
                    config = config,
                    selectedLayerId = selectedLayerId,
                    isInteracting = isInteracting && (selectedLayerId == null || layer.id == selectedLayerId),
                    isLowRamMode = isLowRamMode
                )
            }

            var cursor = 0
            while (cursor < topLevelEntries.size) {
                val baseEntry = topLevelEntries[cursor]
                var nextCursor = cursor + 1
                while (nextCursor < topLevelEntries.size &&
                    topLevelEntries[nextCursor].value.effectiveMaskMode() != com.zenith.studio.data.models.LayerMaskMode.NONE
                ) {
                    nextCursor++
                }

                if (nextCursor == cursor + 1) {
                    val layer = baseEntry.value
                    if (layer.kind == LayerKind.ADJUSTMENT) {
                        com.zenith.studio.effects.photoshop.AdjustmentLayerEngine.applyInPlace(
                            bitmap = targetBmp,
                            params = layer.adjustmentParams,
                            opacity = layer.opacity
                        )
                    } else {
                        subScope.draw(
                            density = Density(1f, 1f),
                            layoutDirection = LayoutDirection.Ltr,
                            canvas = composeCanvas,
                            size = Size(bmpW.toFloat(), bmpH.toFloat())
                        ) {
                            withTransform({
                                scale(scaleX = proxyScale, scaleY = proxyScale, pivot = Offset.Zero)
                            }) {
                                renderSingleEntry(baseEntry)
                            }
                        }
                    }
                } else {
                    val chainHasAdjustment = ((cursor + 1) until nextCursor).any {
                        topLevelEntries[it].value.kind == LayerKind.ADJUSTMENT
                    }
                    if (!chainHasAdjustment) {
                        subScope.draw(
                            density = Density(1f, 1f),
                            layoutDirection = LayoutDirection.Ltr,
                            canvas = composeCanvas,
                            size = Size(bmpW.toFloat(), bmpH.toFloat())
                        ) {
                            withTransform({
                                scale(scaleX = proxyScale, scaleY = proxyScale, pivot = Offset.Zero)
                            }) {
                                val chainSave = drawContext.canvas.nativeCanvas.saveLayer(0f, 0f, abW, abH, null)
                                try {
                                    renderSingleEntry(baseEntry)
                                    for (mIdx in (cursor + 1) until nextCursor) {
                                        val maskedEntry = topLevelEntries[mIdx]
                                        val xferMode = if (maskedEntry.value.effectiveMaskMode() == com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT) {
                                            android.graphics.PorterDuff.Mode.DST_OUT
                                        } else {
                                            android.graphics.PorterDuff.Mode.SRC_ATOP
                                        }
                                        val maskPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                            xfermode = android.graphics.PorterDuffXfermode(xferMode)
                                        }
                                        val subSave = drawContext.canvas.nativeCanvas.saveLayer(0f, 0f, abW, abH, maskPaint)
                                        try {
                                            renderSingleEntry(maskedEntry)
                                        } finally {
                                            drawContext.canvas.nativeCanvas.restoreToCount(subSave)
                                        }
                                    }
                                } finally {
                                    drawContext.canvas.nativeCanvas.restoreToCount(chainSave)
                                }
                            }
                        }
                    } else {
                        // Clipped Adjustment Layer chain: isolate base + clipped layers in scratch bitmap so adjustment only affects clipped base!
                        val scratchBmp = TexturePool.acquireBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                        try {
                            scratchBmp.eraseColor(AndroidColor.TRANSPARENT)
                            val scratchCanvas = Canvas(scratchBmp.asImageBitmap())
                            val scratchScope = CanvasDrawScope()
                            scratchScope.draw(
                                density = Density(1f, 1f),
                                layoutDirection = LayoutDirection.Ltr,
                                canvas = scratchCanvas,
                                size = Size(bmpW.toFloat(), bmpH.toFloat())
                            ) {
                                withTransform({
                                    scale(scaleX = proxyScale, scaleY = proxyScale, pivot = Offset.Zero)
                                }) {
                                    renderSingleEntry(baseEntry)
                                }
                            }
                            for (mIdx in (cursor + 1) until nextCursor) {
                                val maskedEntry = topLevelEntries[mIdx]
                                if (maskedEntry.value.kind == LayerKind.ADJUSTMENT) {
                                    com.zenith.studio.effects.photoshop.AdjustmentLayerEngine.applyInPlace(
                                        bitmap = scratchBmp,
                                        params = maskedEntry.value.adjustmentParams,
                                        opacity = maskedEntry.value.opacity
                                    )
                                } else {
                                    scratchScope.draw(
                                        density = Density(1f, 1f),
                                        layoutDirection = LayoutDirection.Ltr,
                                        canvas = scratchCanvas,
                                        size = Size(bmpW.toFloat(), bmpH.toFloat())
                                    ) {
                                        withTransform({
                                            scale(scaleX = proxyScale, scaleY = proxyScale, pivot = Offset.Zero)
                                        }) {
                                            val xferMode = if (maskedEntry.value.effectiveMaskMode() == com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT) {
                                                android.graphics.PorterDuff.Mode.DST_OUT
                                            } else {
                                                android.graphics.PorterDuff.Mode.SRC_ATOP
                                            }
                                            val maskPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                                xfermode = android.graphics.PorterDuffXfermode(xferMode)
                                            }
                                            val subSave = drawContext.canvas.nativeCanvas.saveLayer(0f, 0f, abW, abH, maskPaint)
                                            try {
                                                renderSingleEntry(maskedEntry)
                                            } finally {
                                                drawContext.canvas.nativeCanvas.restoreToCount(subSave)
                                            }
                                        }
                                    }
                                }
                            }
                            composeCanvas.nativeCanvas.drawBitmap(scratchBmp, 0f, 0f, null)
                        } finally {
                            TexturePool.releaseBitmap(scratchBmp)
                        }
                    }
                }
                cursor = nextCursor
            }

            if (activeScratchpadStroke != null && !activeScratchpadStroke.isEraser && activeScratchpadStroke.points.isNotEmpty()) {
                subScope.draw(
                    density = Density(1f, 1f),
                    layoutDirection = LayoutDirection.Ltr,
                    canvas = composeCanvas,
                    size = Size(bmpW.toFloat(), bmpH.toFloat())
                ) {
                    withTransform({
                        scale(scaleX = proxyScale, scaleY = proxyScale, pivot = Offset.Zero)
                    }) {
                        drawScratchpadStroke(
                            stroke = activeScratchpadStroke,
                            artboardBgColor = bgColor,
                            artboardWidth = artboard.widthPx,
                            artboardHeight = artboard.heightPx
                        )
                    }
                }
            }

            drawImage(
                image = targetBmp.asImageBitmap(),
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(bmpW, bmpH),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(abW.roundToInt().coerceAtLeast(1), abH.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.Medium
            )
        } finally {
            TexturePool.releaseBitmap(targetBmp)
        }
    }

    /**
     * Renders the entire artboard layer stack when `WarpTarget.CANVAS` Perspective or Mesh deformation is active.
     */
    private fun DrawScope.drawCanvasWarpedLayerStack(
        artboard: ArtboardModel,
        abW: Float,
        abH: Float,
        bgColor: Color,
        config: CanvasConfig,
        activeScratchpadStroke: RasterBrushStroke?,
        selectedLayerId: String?,
        isInteracting: Boolean,
        isLowRamMode: Boolean
    ) {
        val renderCtx = CanvasRenderContextHolder.current()
        val maxCap = when {
            renderCtx.isExport -> (maxOf(abW, abH) * renderCtx.scale).coerceIn(1080f, 4096f)
            isInteracting -> 640f
            else -> 1080f
        }
        val proxyScale = if (renderCtx.isExport) {
            min(renderCtx.scale, 4096f / maxOf(abW, abH).coerceAtLeast(1f)).coerceIn(0.25f, 4f)
        } else {
            min(1f, maxCap / maxOf(abW, abH).coerceAtLeast(1f)).coerceIn(0.25f, 1f)
        }
        val maxDimInt = if (renderCtx.isExport) 4096 else 1080
        val bmpW = (abW * proxyScale).roundToInt().coerceIn(32, maxDimInt)
        val bmpH = (abH * proxyScale).roundToInt().coerceIn(32, maxDimInt)

        val srcBmp = TexturePool.acquireBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        srcBmp.eraseColor(AndroidColor.TRANSPARENT)
        val composeCanvas = Canvas(srcBmp.asImageBitmap())
        val subScope = CanvasDrawScope()
        subScope.draw(
            density = Density(1f, 1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(bmpW.toFloat(), bmpH.toFloat())
        ) {
            withTransform({
                scale(scaleX = proxyScale, scaleY = proxyScale, pivot = Offset.Zero)
            }) {
                val activeGroupIds = artboard.layers.asSequence()
                    .filter { it.kind == LayerKind.GROUP }
                    .map { it.id }
                    .toSet()
                val topLevelEntries = artboard.layers.withIndex().filter { (_, layer) ->
                    (layer.parentGroupId == null || layer.parentGroupId !in activeGroupIds) &&
                        layer.visible && layer.opacity > 0.002f
                }
                fun DrawScope.renderWarpedEntry(indexedLayer: IndexedValue<LayerModel>) {
                    val index = indexedLayer.index
                    val layer = indexedLayer.value
                    if (layer.kind == LayerKind.GROUP) {
                        val groupChildren = artboard.layers.filter { it.parentGroupId == layer.id && it.visible && it.opacity > 0.002f }
                        if (groupChildren.isNotEmpty()) {
                            val belowGroupLayers = artboard.layers.subList(0, index).filter { it.parentGroupId != layer.id }
                            drawGroupCompositeLayer(
                                groupLayer = layer,
                                childLayers = groupChildren,
                                belowLayers = belowGroupLayers,
                                artboardWidth = abW,
                                artboardHeight = abH,
                                artboardBgColor = bgColor,
                                config = config,
                                selectedLayerId = selectedLayerId,
                                isInteracting = isInteracting,
                                isLowRamMode = isLowRamMode
                            )
                        }
                        return
                    }
                    drawSingleArtboardLayer(
                        layer = layer,
                        belowLayers = if (index > 0) artboard.layers.subList(0, index) else emptyList(),
                        artboardWidth = abW,
                        artboardHeight = abH,
                        artboardBgColor = bgColor,
                        config = config,
                        selectedLayerId = selectedLayerId,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode
                    )
                }
                var cursor = 0
                while (cursor < topLevelEntries.size) {
                    val baseEntry = topLevelEntries[cursor]
                    var nextCursor = cursor + 1
                    while (nextCursor < topLevelEntries.size &&
                        topLevelEntries[nextCursor].value.effectiveMaskMode() != com.zenith.studio.data.models.LayerMaskMode.NONE
                    ) {
                        nextCursor++
                    }
                    if (nextCursor == cursor + 1) {
                        renderWarpedEntry(baseEntry)
                    } else {
                        val chainSave = drawContext.canvas.nativeCanvas.saveLayer(0f, 0f, abW, abH, null)
                        try {
                            renderWarpedEntry(baseEntry)
                            for (mIdx in (cursor + 1) until nextCursor) {
                                val maskedEntry = topLevelEntries[mIdx]
                                val mode = maskedEntry.value.effectiveMaskMode()
                                val xferMode = if (mode == com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT) {
                                    android.graphics.PorterDuff.Mode.DST_OUT
                                } else {
                                    android.graphics.PorterDuff.Mode.SRC_ATOP
                                }
                                val maskPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                    xfermode = android.graphics.PorterDuffXfermode(xferMode)
                                }
                                val subSave = drawContext.canvas.nativeCanvas.saveLayer(0f, 0f, abW, abH, maskPaint)
                                try {
                                    renderWarpedEntry(maskedEntry)
                                } finally {
                                    drawContext.canvas.nativeCanvas.restoreToCount(subSave)
                                }
                            }
                        } finally {
                            drawContext.canvas.nativeCanvas.restoreToCount(chainSave)
                        }
                    }
                    cursor = nextCursor
                }
                if (activeScratchpadStroke != null && activeScratchpadStroke.points.isNotEmpty()) {
                    drawScratchpadStroke(
                        stroke = activeScratchpadStroke,
                        artboardBgColor = bgColor,
                        artboardWidth = artboard.widthPx,
                        artboardHeight = artboard.heightPx
                    )
                }
            }
        }

        val canvasRect = Rect(0f, 0f, abW, abH)
        var currentBmp = srcBmp
        var currentOffset = Offset.Zero

        if (PerspectiveMath.hasActivePerspectiveDeform(artboard.perspective)) {
            val (perspBmp, perspOff) = PerspectiveMath.renderPerspectiveDeformedBitmap(
                srcBitmap = currentBmp,
                srcBounds = canvasRect,
                dstViewportBounds = canvasRect,
                state = artboard.perspective
            )
            if (perspBmp !== currentBmp) {
                TexturePool.releaseBitmap(currentBmp)
                currentBmp = perspBmp
                currentOffset = perspOff
            }
        }

        if (PerspectiveMath.hasActiveMeshDeform(artboard.mesh)) {
            val subDiv = if (isInteracting) 31 else 63
            val (meshBmp, meshOff) = PerspectiveMath.renderMeshDeformedBitmap(
                srcBitmap = currentBmp,
                srcBounds = Rect(
                    currentOffset.x,
                    currentOffset.y,
                    currentOffset.x + currentBmp.width,
                    currentOffset.y + currentBmp.height
                ),
                mesh = artboard.mesh,
                meshSubDivisions = subDiv
            )
            if (meshBmp !== currentBmp) {
                TexturePool.releaseBitmap(currentBmp)
                currentBmp = meshBmp
                currentOffset = meshOff
            }
        }

        val smoothFilter = artboard.perspective.smoothInterpolation && artboard.mesh.smoothInterpolation
        drawImage(
            image = currentBmp.asImageBitmap(),
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(currentBmp.width, currentBmp.height),
            dstOffset = IntOffset(currentOffset.x.roundToInt(), currentOffset.y.roundToInt()),
            dstSize = IntSize(currentBmp.width, currentBmp.height),
            filterQuality = if (smoothFilter) FilterQuality.Medium else FilterQuality.None
        )
    }

    /**
     * Renders a collapsible [LayerKind.GROUP] folder and all of its [childLayers],
     * evaluating group-level Transform, Opacity, BlendMode, Border & Shadow, and FX Stack
     * (including `#40 Reeded Glass`, `Liquid Glass`, `Drop Shadow`, `Inner Glow`, `Stroke`)
     * over the unified composite of the children.
     */
    private fun DrawScope.drawGroupCompositeLayer(
        groupLayer: LayerModel,
        childLayers: List<LayerModel>,
        belowLayers: List<LayerModel>,
        artboardWidth: Float,
        artboardHeight: Float,
        artboardBgColor: Color,
        config: CanvasConfig,
        selectedLayerId: String?,
        isInteracting: Boolean,
        isLowRamMode: Boolean
    ) {
        if (childLayers.isEmpty()) return

        val minX = childLayers.minOf { it.transform.posX }
        val minY = childLayers.minOf { it.transform.posY }
        val maxX = childLayers.maxOf { it.transform.posX + it.transform.width.coerceAtLeast(8f) }
        val maxY = childLayers.maxOf { it.transform.posY + it.transform.height.coerceAtLeast(8f) }
        val groupBounds = Rect(
            left = minX,
            top = minY,
            right = maxX.coerceAtLeast(minX + 8f),
            bottom = maxY.coerceAtLeast(minY + 8f)
        )
        val gt = groupLayer.transform
        val pivot = Offset(
            x = groupBounds.left + groupBounds.width * gt.pivotX.coerceIn(0f, 1f),
            y = groupBounds.top + groupBounds.height * gt.pivotY.coerceIn(0f, 1f)
        )

        if (groupLayer.liveCompoundGroup.enabled) {
            val cachedCompound = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.evaluateLiveCompoundCached(
                groupLayer = groupLayer,
                childLayers = childLayers
            )
            if (!cachedCompound.isEmpty && cachedCompound.bounds.width >= 1f && cachedCompound.bounds.height >= 1f) {
                val liveComposePath = cachedCompound.composePath
                val liveBounds = cachedCompound.bounds
                val baseChild = childLayers.firstOrNull()
                val resolvedFill = if (groupLayer.fill.mode != com.zenith.studio.data.models.FillMode.NONE) groupLayer.fill else (baseChild?.fill ?: groupLayer.fill)
                val syntheticLayer = groupLayer.copy(
                    kind = LayerKind.SHAPE,
                    fill = resolvedFill,
                    transform = groupLayer.transform.copy(
                        posX = liveBounds.left,
                        posY = liveBounds.top,
                        width = liveBounds.width,
                        height = liveBounds.height
                    )
                )
                withTransform({
                    if (abs(gt.rotation) > 0.01f) rotate(degrees = gt.rotation, pivot = pivot)
                    if (abs(gt.scaleX - 1f) > 0.001f || abs(gt.scaleY - 1f) > 0.001f) {
                        scale(scaleX = gt.scaleX, scaleY = gt.scaleY, pivot = pivot)
                    }
                }) {
                    drawStackedDropShadows(
                        layer = syntheticLayer,
                        bounds = liveBounds,
                        warpedShapePath = liveComposePath,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode
                    )
                    with(CanvasLayerPrimitiveDrawer) {
                        drawLayerPrimitiveInterior(
                            layer = syntheticLayer,
                            bounds = liveBounds,
                            warpedShapePath = liveComposePath,
                            artboardBgColor = artboardBgColor,
                            colorProfile = config.colorProfile,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                    drawStackedInnerShadowsAndBorders(
                        layer = syntheticLayer,
                        bounds = liveBounds,
                        warpedShapePath = liveComposePath,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode
                    )
                }
            }
            return
        }

        val hasGroupShadowsOrBorders = groupLayer.borderShadows.any { it.enabled } ||
            groupLayer.fxStack.any { it.enabled && it.intensity > 0.001f && (it.typeId == "drop_shadow" || it.typeId == "outer_glow") }
        val unionPath by lazy(LazyThreadSafetyMode.NONE) {
            androidx.compose.ui.graphics.Path().apply {
                for (child in childLayers) {
                    val cb = Rect(
                        left = child.transform.posX,
                        top = child.transform.posY,
                        right = child.transform.posX + child.transform.width.coerceAtLeast(8f),
                        bottom = child.transform.posY + child.transform.height.coerceAtLeast(8f)
                    )
                    val (_, childPath) = ComposePaintCache.getOrBuildLayerPaths(child, cb)
                    addPath(childPath)
                }
            }
        }

        val hasGroupInteriorFx = groupLayer.fxStack.any {
            it.enabled && it.intensity > 0.001f && it.typeId != "drop_shadow" && it.typeId != "outer_glow"
        }
        val glassFx = groupLayer.fxStack.firstOrNull {
            it.enabled && it.intensity > 0.001f && (it.typeId == "glass_morphism" || it.typeId == "reeded_glass")
        }

        // ISO 32000 Section 11.4.6 Knockout Group Compositing (/K true):
        // Each child knocks out earlier group siblings directly against the group's initial backdrop.
        if (groupLayer.groupCompositing == com.zenith.studio.effects.blending.GroupCompositingMode.KNOCKOUT &&
            !hasGroupInteriorFx
        ) {
            val tightGroupRoi = com.zenith.studio.effects.blending.BlendTierRouter.clampTightRoi(
                layerBounds = groupBounds,
                artboardWidth = artboardWidth,
                artboardHeight = artboardHeight,
                haloPadPx = 48f
            )
            with(com.zenith.studio.effects.blending.CompositingGroup) {
                renderKnockoutGroup(
                    groupLayer = groupLayer,
                    children = childLayers,
                    groupRoi = tightGroupRoi,
                    drawInitialBackdrop = {
                        drawRect(
                            color = artboardBgColor,
                            topLeft = Offset.Zero,
                            size = Size(artboardWidth, artboardHeight)
                        )
                        for ((bIdx, bl) in belowLayers.withIndex()) {
                            if (!bl.visible || bl.opacity <= 0.002f) continue
                            if (bl.kind == LayerKind.GROUP || bl.kind == LayerKind.ADJUSTMENT) continue
                            drawSingleArtboardLayer(
                                layer = bl,
                                belowLayers = if (bIdx > 0) belowLayers.subList(0, bIdx) else emptyList(),
                                artboardWidth = artboardWidth,
                                artboardHeight = artboardHeight,
                                artboardBgColor = artboardBgColor,
                                config = config,
                                selectedLayerId = null,
                                isInteracting = false,
                                isLowRamMode = isLowRamMode
                            )
                        }
                    },
                    drawChildOpaqueShape = { opaqueChild ->
                        drawSingleArtboardLayer(
                            layer = opaqueChild.copy(opacity = 1f, blendMode = LayerBlendMode.NORMAL),
                            belowLayers = emptyList(),
                            artboardWidth = artboardWidth,
                            artboardHeight = artboardHeight,
                            artboardBgColor = Color.Transparent,
                            config = config,
                            selectedLayerId = null,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                )
            }
            return
        }

        val forceIsolated = groupLayer.groupCompositing == com.zenith.studio.effects.blending.GroupCompositingMode.ISOLATED
        val needsBlendOrAlphaLayer = forceIsolated ||
            groupLayer.blendMode != LayerBlendMode.NORMAL ||
            groupLayer.opacity < 0.999f
        val blendPaint = if (needsBlendOrAlphaLayer) {
            ComposePaintCache.configureLayerBlendPaint(groupLayer.blendMode).apply {
                alpha = (groupLayer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            }
        } else null

        val saveCount = if (blendPaint != null) {
            val tightRoi = com.zenith.studio.effects.blending.BlendTierRouter.clampTightRoi(
                layerBounds = groupBounds,
                artboardWidth = artboardWidth,
                artboardHeight = artboardHeight,
                haloPadPx = 64f
            )
            drawContext.canvas.nativeCanvas.saveLayer(
                tightRoi.left,
                tightRoi.top,
                tightRoi.right,
                tightRoi.bottom,
                blendPaint
            )
        } else -1

        try {
            withTransform({
                if (abs(gt.rotation) > 0.01f) {
                    rotate(degrees = gt.rotation, pivot = pivot)
                }
                if (abs(gt.scaleX - 1f) > 0.001f || abs(gt.scaleY - 1f) > 0.001f) {
                    scale(scaleX = gt.scaleX, scaleY = gt.scaleY, pivot = pivot)
                }
            }) {
                val bakeGroupStylesWithFx = hasGroupInteriorFx && glassFx == null

                // 1. Group-level Exterior Drop Shadows & Outer Glows (when not baked into unified FX image)
                if (!bakeGroupStylesWithFx && hasGroupShadowsOrBorders) {
                    drawStackedDropShadows(
                        layer = groupLayer,
                        bounds = groupBounds,
                        warpedShapePath = unionPath,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode
                    )
                }

                // 2. Group-level Interior FX or Direct Child Stack
                if (hasGroupInteriorFx) {
                    val backdropHash = belowLayers.fold(artboardBgColor.hashCode()) { acc, bl ->
                        31 * acc + bl.hashCode() + childLayers.hashCode()
                    }
                    val backdropDrawer: (DrawScope.() -> Unit)? = if (glassFx != null) {
                        {
                            drawRect(
                                color = artboardBgColor,
                                topLeft = Offset.Zero,
                                size = Size(artboardWidth, artboardHeight)
                            )
                            for ((bIdx, bl) in belowLayers.withIndex()) {
                                if (!bl.visible || bl.opacity <= 0.002f) continue
                                if (bl.kind == LayerKind.GROUP || bl.kind == LayerKind.ADJUSTMENT) continue
                                drawSingleArtboardLayer(
                                    layer = bl,
                                    belowLayers = if (bIdx > 0) belowLayers.subList(0, bIdx) else emptyList(),
                                    artboardWidth = artboardWidth,
                                    artboardHeight = artboardHeight,
                                    artboardBgColor = artboardBgColor,
                                    config = config,
                                    selectedLayerId = null,
                                    isInteracting = false,
                                    isLowRamMode = isLowRamMode
                                )
                            }
                        }
                    } else null

                    val syntheticGroupLayer = groupLayer.copy(
                        transform = gt.copy(
                            posX = groupBounds.left,
                            posY = groupBounds.top,
                            width = groupBounds.width,
                            height = groupBounds.height
                        )
                    )
                    LayerBitmapCacheManager.drawCachedOrBakeLayer(
                        drawScope = this,
                        layer = syntheticGroupLayer,
                        bounds = groupBounds,
                        warpedShapePath = unionPath,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode,
                        backdropStateHash = backdropHash,
                        artboardWidth = artboardWidth,
                        artboardHeight = artboardHeight,
                        drawBackdrop = backdropDrawer
                    ) {
                        if (bakeGroupStylesWithFx) {
                            drawStackedDropShadows(
                                layer = groupLayer,
                                bounds = groupBounds,
                                warpedShapePath = unionPath,
                                isInteracting = isInteracting,
                                isLowRamMode = isLowRamMode
                            )
                        }
                        for ((cIdx, child) in childLayers.withIndex()) {
                            drawSingleArtboardLayer(
                                layer = child,
                                belowLayers = belowLayers + childLayers.subList(0, cIdx),
                                artboardWidth = artboardWidth,
                                artboardHeight = artboardHeight,
                                artboardBgColor = artboardBgColor,
                                config = config,
                                selectedLayerId = selectedLayerId,
                                isInteracting = isInteracting,
                                isLowRamMode = isLowRamMode
                            )
                        }
                        if (bakeGroupStylesWithFx) {
                            drawStackedInnerShadowsAndBorders(
                                layer = groupLayer,
                                bounds = groupBounds,
                                warpedShapePath = unionPath,
                                isInteracting = isInteracting,
                                isLowRamMode = isLowRamMode
                            )
                        }
                    }
                } else if (groupLayer.threeD.enabled &&
                    groupLayer.threeD.effectiveMode() != com.zenith.studio.data.models.ThreeDMode.OFF
                ) {
                    val primaryChild = childLayers.firstOrNull()
                    val groupFrontArgb = primaryChild?.fill?.solidColorArgb?.toInt()
                        ?: groupLayer.fill.solidColorArgb.toInt()
                    val renderCtx = com.zenith.studio.domain.rendering.CanvasRenderContextHolder.current()
                    val renderedGroup3D = com.zenith.studio.domain.three3d.Layer3DGeometryEngine.renderLayer3DBitmap(
                        cacheKeySeed = "grp3d_${groupLayer.id}_${childLayers.hashCode()}",
                        path = unionPath.asAndroidPath(),
                        bounds = android.graphics.RectF(
                            groupBounds.left,
                            groupBounds.top,
                            groupBounds.right,
                            groupBounds.bottom
                        ),
                        state = groupLayer.threeD,
                        frontColorArgb = groupFrontArgb,
                        frontTextureBitmap = null,
                        renderScale = renderCtx.scale,
                        isInteracting = isInteracting
                    )
                    if (renderedGroup3D != null) {
                        drawImage(
                            image = renderedGroup3D.bitmap.asImageBitmap(),
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(renderedGroup3D.bitmap.width, renderedGroup3D.bitmap.height),
                            dstOffset = IntOffset(renderedGroup3D.drawLeft.roundToInt(), renderedGroup3D.drawTop.roundToInt()),
                            dstSize = IntSize(
                                renderedGroup3D.drawWidth.roundToInt().coerceAtLeast(1),
                                renderedGroup3D.drawHeight.roundToInt().coerceAtLeast(1)
                            ),
                            alpha = groupLayer.opacity.coerceIn(0f, 1f),
                            filterQuality = FilterQuality.Medium
                        )
                    } else {
                        for ((cIdx, child) in childLayers.withIndex()) {
                            drawSingleArtboardLayer(
                                layer = child,
                                belowLayers = belowLayers + childLayers.subList(0, cIdx),
                                artboardWidth = artboardWidth,
                                artboardHeight = artboardHeight,
                                artboardBgColor = artboardBgColor,
                                config = config,
                                selectedLayerId = selectedLayerId,
                                isInteracting = isInteracting,
                                isLowRamMode = isLowRamMode
                            )
                        }
                    }
                } else {
                    for ((cIdx, child) in childLayers.withIndex()) {
                        drawSingleArtboardLayer(
                            layer = child,
                            belowLayers = belowLayers + childLayers.subList(0, cIdx),
                            artboardWidth = artboardWidth,
                            artboardHeight = artboardHeight,
                            artboardBgColor = artboardBgColor,
                            config = config,
                            selectedLayerId = selectedLayerId,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                }

                // 3. Group-level Inner Shadows & Borders (when not baked into unified FX image)
                if (!bakeGroupStylesWithFx && hasGroupShadowsOrBorders) {
                    drawStackedInnerShadowsAndBorders(
                        layer = groupLayer,
                        bounds = groupBounds,
                        warpedShapePath = unionPath,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode
                    )
                }

                // 4. Non-destructive Group-level Eraser Alpha Mask (DST_IN)
                if (groupLayer.eraserMaskStrokes.isNotEmpty() || groupLayer.rasterStrokes.any { it.isEraser }) {
                    with(com.zenith.studio.domain.rendering.FreehandBrushEngine) {
                        applyLayerEraserStrokesIfPresent(
                            layer = groupLayer,
                            activeScratchpadStroke = null,
                            isSelectedLayer = false
                        )
                    }
                }
            }
        } finally {
            if (saveCount != -1) {
                drawContext.canvas.nativeCanvas.restoreToCount(saveCount)
            }
        }
    }

    /**
     * Composites a base mask layer together with one or more masked upper layers.
     * Supports standard `CLIP_INTERSECT` (`SRC_ATOP`), `EXCLUDE_SUBTRACT` (`DST_OUT`), and
     * deterministic 4-side local-space `SELECTIVE_POP_OUT` via [PopOutMaskEngine] with cached
     * local OBB silhouette + 1D boundary profiles (zero base re-rasterization when moving the subject).
     */
    private fun DrawScope.drawMaskedLayerChainWithSelectiveSupport(
        baseEntry: IndexedValue<LayerModel>,
        maskedEntries: List<IndexedValue<LayerModel>>,
        abW: Float,
        abH: Float,
        renderScale: Float,
        isExport: Boolean,
        tileClipRect: android.graphics.RectF?,
        renderEntry: DrawScope.(IndexedValue<LayerModel>) -> Unit
    ) {
        val hasSelective = maskedEntries.any {
            it.value.effectiveMaskMode() == com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT
        }
        val native = drawContext.canvas.nativeCanvas
        if (!hasSelective) {
            val chainSave = native.saveLayer(0f, 0f, abW, abH, null)
            try {
                renderEntry(baseEntry)
                for (maskedEntry in maskedEntries) {
                    val mode = maskedEntry.value.effectiveMaskMode()
                    val xferMode = if (mode == com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT ||
                        mode == com.zenith.studio.data.models.LayerMaskMode.SUBTRACT_CUTOUT
                    ) {
                        android.graphics.PorterDuff.Mode.DST_OUT
                    } else {
                        android.graphics.PorterDuff.Mode.SRC_ATOP
                    }
                    val maskPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        xfermode = android.graphics.PorterDuffXfermode(xferMode)
                    }
                    val subSave = native.saveLayer(0f, 0f, abW, abH, maskPaint)
                    try {
                        renderEntry(maskedEntry)
                    } finally {
                        native.restoreToCount(subSave)
                    }
                }
            } finally {
                native.restoreToCount(chainSave)
            }
            return
        }

        // Deterministic 4-Side Pop-Out Mask path: render base layer normally, then composite each
        // upper masked layer against the base layer's cached local-space OBB boundary profile.
        renderEntry(baseEntry)
        val baseLayer = baseEntry.value

        val renderBaseIntoLocalCanvas: (android.graphics.Canvas, android.graphics.Matrix) -> Unit =
            { androidCanvas, artboardToLocalMatrix ->
                val save = androidCanvas.save()
                try {
                    androidCanvas.concat(artboardToLocalMatrix)
                    val subComposeCanvas = Canvas(androidCanvas)
                    val subScope = CanvasDrawScope()
                    subScope.draw(
                        density = Density(1f, 1f),
                        layoutDirection = LayoutDirection.Ltr,
                        canvas = subComposeCanvas,
                        size = Size(abW, abH)
                    ) {
                        renderEntry(baseEntry)
                    }
                } finally {
                    androidCanvas.restoreToCount(save)
                }
            }

        for (maskedEntry in maskedEntries) {
            val layer = maskedEntry.value
            val mode = layer.effectiveMaskMode()

            when (mode) {
                com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT -> {
                    val popOutConfig = layer.selectiveMask.toPopOutMaskConfig(
                        enabled = true,
                        resolvedTargetMaskLayerId = baseLayer.id
                    )
                    if (!popOutConfig.edges.anyEnabled) {
                        // All 4 edges OFF -> completely unclipped pop-out fast path (zero saveLayer!)
                        renderEntry(maskedEntry)
                    } else {
                        val saveRect = if (isExport) android.graphics.RectF(0f, 0f, abW, abH)
                        else computeSafeUpperLayerSaveRect(layer, abW, abH)
                        val upperSave = native.saveLayer(saveRect.left, saveRect.top, saveRect.right, saveRect.bottom, null)
                        try {
                            renderEntry(maskedEntry)
                            com.zenith.studio.domain.rendering.PopOutMaskEngine.applyPopOutMaskToCanvas(
                                nativeCanvas = native,
                                baseLayer = baseLayer,
                                config = popOutConfig,
                                abW = abW,
                                abH = abH,
                                renderScale = renderScale,
                                isExport = isExport,
                                tileClipRect = tileClipRect,
                                renderBaseIntoCanvas = renderBaseIntoLocalCanvas
                            )
                        } finally {
                            native.restoreToCount(upperSave)
                        }
                    }
                }
                com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT,
                com.zenith.studio.data.models.LayerMaskMode.SUBTRACT_CUTOUT -> {
                    val matrices = com.zenith.studio.domain.rendering.PopOutMaskEngine.computeLocalObbMatrices(
                        baseLayer = baseLayer,
                        renderScale = renderScale,
                        isExport = isExport
                    )
                    val profile = com.zenith.studio.domain.rendering.PopOutMaskEngine.getOrBuildBaseMaskProfile(
                        baseLayer = baseLayer,
                        matrices = matrices,
                        renderBaseIntoCanvas = renderBaseIntoLocalCanvas
                    )
                    val upperSave = native.saveLayer(0f, 0f, abW, abH, null)
                    try {
                        renderEntry(maskedEntry)
                        val dstOutPaint = android.graphics.Paint(
                            android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG
                        ).apply {
                            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT)
                        }
                        val maskSave = native.saveLayer(0f, 0f, abW, abH, dstOutPaint)
                        try {
                            native.concat(matrices.localPxToArtboard)
                            native.drawBitmap(
                                profile.silhouetteBitmap,
                                0f,
                                0f,
                                android.graphics.Paint(
                                    android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG
                                )
                            )
                        } finally {
                            native.restoreToCount(maskSave)
                        }
                    } finally {
                        native.restoreToCount(upperSave)
                    }
                }
                else -> {
                    // Standard CLIP_INTERSECT (all 4 edges clipped, zero feather, zero offset)
                    val fullClipConfig = com.zenith.studio.data.models.PopOutMaskConfig(
                        enabled = true,
                        targetMaskLayerId = baseLayer.id,
                        edges = com.zenith.studio.data.models.PopOutMaskEdges.ALL_FOUR,
                        featherPx = 0f,
                        edgeOffsetPx = 0f
                    )
                    val upperSave = native.saveLayer(0f, 0f, abW, abH, null)
                    try {
                        renderEntry(maskedEntry)
                        com.zenith.studio.domain.rendering.PopOutMaskEngine.applyPopOutMaskToCanvas(
                            nativeCanvas = native,
                            baseLayer = baseLayer,
                            config = fullClipConfig,
                            abW = abW,
                            abH = abH,
                            renderScale = renderScale,
                            isExport = isExport,
                            tileClipRect = tileClipRect,
                            renderBaseIntoCanvas = renderBaseIntoLocalCanvas
                        )
                    } finally {
                        native.restoreToCount(upperSave)
                    }
                }
            }
        }
    }

    private fun DrawScope.drawSingleArtboardLayer(
        layer: LayerModel,
        belowLayers: List<LayerModel>,
        artboardWidth: Float,
        artboardHeight: Float,
        artboardBgColor: Color,
        config: CanvasConfig,
        selectedLayerId: String?,
        isInteracting: Boolean,
        isLowRamMode: Boolean
    ) {
        if (layer.kind == LayerKind.GROUP || layer.kind == LayerKind.ADJUSTMENT) return

        // Evaluate Alight Motion Repeat Suite effects (Linear, Cascade, Grid, Radial, Path, Scatter)
        // in unclipped artboard space so repeated copies extend freely across the entire canvas!
        val activeRepeatFx = layer.fxStack.filter {
            it.enabled &&
                it.intensity > 0.001f &&
                com.zenith.studio.effects.packs.RepeatEffectsPack.isRepeatEffect(it.typeId)
        }
        if (activeRepeatFx.isNotEmpty()) {
            val baseLayerWithoutRepeat = layer.copy(
                fxStack = layer.fxStack.filterNot {
                    com.zenith.studio.effects.packs.RepeatEffectsPack.isRepeatEffect(it.typeId)
                }
            )
            val t = layer.transform
            val effH = if (layer.kind == LayerKind.TEXT) {
                maxOf(t.height, CanvasLayerPrimitiveDrawer.computeWrappedTextHeight(layer, t.width))
            } else {
                t.height
            }
            val centerPivot = Offset(
                x = t.posX + t.width.coerceAtLeast(8f) * t.pivotX.coerceIn(0f, 1f),
                y = t.posY + effH.coerceAtLeast(8f) * t.pivotY.coerceIn(0f, 1f)
            )

            var combinedCopies = listOf(
                com.zenith.studio.effects.packs.RepeatEffectsPack.RepeatCopyTransform(
                    dxPx = 0f,
                    dyPx = 0f,
                    scaleX = 1f,
                    scaleY = 1f,
                    rotationDeg = 0f,
                    alpha = 1f
                )
            )
            for (rfx in activeRepeatFx) {
                val stageInstances = com.zenith.studio.effects.packs.RepeatEffectsPack.computeRepeatInstances(
                    fx = rfx,
                    spatialScale = 1f,
                    isPreview = isInteracting || isLowRamMode
                )
                val nextCombined = ArrayList<com.zenith.studio.effects.packs.RepeatEffectsPack.RepeatCopyTransform>(
                    (combinedCopies.size * stageInstances.size).coerceAtMost(96)
                )
                for (prev in combinedCopies) {
                    for (stage in stageInstances) {
                        if (nextCombined.size >= 96) break
                        nextCombined.add(
                            com.zenith.studio.effects.packs.RepeatEffectsPack.RepeatCopyTransform(
                                dxPx = prev.dxPx + stage.dxPx * prev.scaleX,
                                dyPx = prev.dyPx + stage.dyPx * prev.scaleY,
                                scaleX = (prev.scaleX * stage.scaleX).coerceIn(0.04f, 6f),
                                scaleY = (prev.scaleY * stage.scaleY).coerceIn(0.04f, 6f),
                                rotationDeg = prev.rotationDeg + stage.rotationDeg,
                                alpha = (prev.alpha * stage.alpha).coerceIn(0f, 1f),
                                hueShiftDeg = prev.hueShiftDeg + stage.hueShiftDeg,
                                tintColorArgb = if (stage.tintMix > 0.01f) stage.tintColorArgb else prev.tintColorArgb,
                                tintMix = maxOf(prev.tintMix, stage.tintMix)
                            )
                        )
                    }
                }
                if (nextCombined.isNotEmpty()) {
                    combinedCopies = nextCombined
                }
            }

            val nativeCanvas = drawContext.canvas.nativeCanvas
            val copyPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            for (inst in combinedCopies) {
                if (inst.alpha <= 0.005f) continue
                val needsColorOrAlphaSave = inst.tintMix > 0.01f || abs(inst.hueShiftDeg) > 0.5f || inst.alpha < 0.995f
                val copySave = if (needsColorOrAlphaSave) {
                    copyPaint.reset()
                    copyPaint.isAntiAlias = true
                    copyPaint.alpha = (inst.alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(1, 255)
                    copyPaint.colorFilter = when {
                        inst.tintMix > 0.01f ->
                            com.zenith.studio.effects.packs.RepeatEffectsPack.buildTintColorFilter(inst.tintColorArgb, inst.tintMix)
                        abs(inst.hueShiftDeg) > 0.5f ->
                            com.zenith.studio.effects.packs.RepeatEffectsPack.buildHueRotationColorFilter(inst.hueShiftDeg)
                        else -> null
                    }
                    nativeCanvas.saveLayer(0f, 0f, artboardWidth, artboardHeight, copyPaint)
                } else -1

                try {
                    withTransform({
                        translate(left = inst.dxPx, top = inst.dyPx)
                        if (abs(inst.rotationDeg) > 0.01f) {
                            rotate(degrees = inst.rotationDeg, pivot = centerPivot)
                        }
                        if (abs(inst.scaleX - 1f) > 0.001f || abs(inst.scaleY - 1f) > 0.001f) {
                            scale(scaleX = inst.scaleX, scaleY = inst.scaleY, pivot = centerPivot)
                        }
                    }) {
                        drawSingleArtboardLayer(
                            layer = baseLayerWithoutRepeat,
                            belowLayers = belowLayers,
                            artboardWidth = artboardWidth,
                            artboardHeight = artboardHeight,
                            artboardBgColor = artboardBgColor,
                            config = config,
                            selectedLayerId = selectedLayerId,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                } finally {
                    if (copySave != -1) {
                        nativeCanvas.restoreToCount(copySave)
                    }
                }
            }
            return
        }

        val t = layer.transform
        val effectiveHeight = if (layer.kind == LayerKind.TEXT) {
            maxOf(t.height, CanvasLayerPrimitiveDrawer.computeWrappedTextHeight(layer, t.width))
        } else {
            t.height
        }
        val bounds = Rect(
            left = t.posX,
            top = t.posY,
            right = t.posX + t.width.coerceAtLeast(8f),
            bottom = t.posY + effectiveHeight.coerceAtLeast(8f)
        )
        val pivot = Offset(
            x = bounds.left + bounds.width * t.pivotX.coerceIn(0f, 1f),
            y = bounds.top + bounds.height * t.pivotY.coerceIn(0f, 1f)
        )

        val isVectorLayer = layer.kind == LayerKind.SHAPE || layer.kind == LayerKind.BEZIER
        val needsBitmapPerspective = PerspectiveMath.requiresBitmapPerspectiveRender(t.perspective, isVectorLayer)
        val needsBitmapMesh = PerspectiveMath.hasActiveMeshDeform(t.mesh)

        // Route Photoshop Extended modes, Special-8 fillOpacity < 1, and pre-API-29 W3C MULTIPLY
        // through the exact tight-ROI BlendTierRouter compositor over the current backdrop!
        val blendPath = com.zenith.studio.effects.blending.BlendTierRouter.selectExecutionPath(
            mode = layer.blendMode,
            fillOpacity = layer.fillOpacity
        )
        if (blendPath == com.zenith.studio.effects.blending.BlendTierRouter.ExecutionPath.CUSTOM_ROI_EXACT_PATH) {
            val forwardBounds = com.zenith.studio.effects.gpu.ROICalculator.computeForwardBoundsForLayer(layer)
            val tightRoi = com.zenith.studio.effects.blending.BlendTierRouter.clampTightRoi(
                layerBounds = forwardBounds,
                artboardWidth = artboardWidth,
                artboardHeight = artboardHeight,
                haloPadPx = 24f
            )
            with(com.zenith.studio.effects.blending.BlendTierRouter) {
                compositeTightRoiCustomBlend(
                    roi = tightRoi,
                    mode = layer.blendMode,
                    layerOpacity = layer.opacity,
                    fillOpacity = layer.fillOpacity,
                    drawBackdrop = {
                        drawRect(
                            color = artboardBgColor,
                            topLeft = Offset.Zero,
                            size = Size(artboardWidth, artboardHeight)
                        )
                        for ((bIdx, bl) in belowLayers.withIndex()) {
                            if (!bl.visible || bl.opacity <= 0.002f) continue
                            if (bl.kind == LayerKind.GROUP || bl.kind == LayerKind.ADJUSTMENT) continue
                            drawSingleArtboardLayer(
                                layer = bl,
                                belowLayers = if (bIdx > 0) belowLayers.subList(0, bIdx) else emptyList(),
                                artboardWidth = artboardWidth,
                                artboardHeight = artboardHeight,
                                artboardBgColor = artboardBgColor,
                                config = config,
                                selectedLayerId = null,
                                isInteracting = false,
                                isLowRamMode = isLowRamMode
                            )
                        }
                    },
                    drawSource = {
                        drawSingleArtboardLayer(
                            layer = layer.copy(
                                blendMode = LayerBlendMode.NORMAL,
                                opacity = 1f,
                                fillOpacity = 1f
                            ),
                            belowLayers = belowLayers,
                            artboardWidth = artboardWidth,
                            artboardHeight = artboardHeight,
                            artboardBgColor = Color.Transparent,
                            config = config,
                            selectedLayerId = selectedLayerId,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                )
            }
            return
        }

        val needsBlendLayer = layer.blendMode != LayerBlendMode.NORMAL
        val blendSaveCount = if (needsBlendLayer) {
            val blendPaint = ComposePaintCache.configureLayerBlendPaint(layer.blendMode)
            val forwardBounds = com.zenith.studio.effects.gpu.ROICalculator.computeForwardBoundsForLayer(layer)
            val tightRoi = com.zenith.studio.effects.blending.BlendTierRouter.clampTightRoi(
                layerBounds = forwardBounds,
                artboardWidth = artboardWidth,
                artboardHeight = artboardHeight,
                haloPadPx = 32f
            )
            drawContext.canvas.nativeCanvas.saveLayer(
                tightRoi.left,
                tightRoi.top,
                tightRoi.right,
                tightRoi.bottom,
                blendPaint
            )
        } else {
            -1
        }

        try {
            if (needsBitmapPerspective || needsBitmapMesh) {
                drawPerspectiveOrMeshDeformedLayer(
                    layer = layer,
                    belowLayers = belowLayers,
                    bounds = bounds,
                    pivot = pivot,
                    artboardWidth = artboardWidth,
                    artboardHeight = artboardHeight,
                    artboardBgColor = artboardBgColor,
                    config = config,
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode
                )
                return
            }

            val (_, warpedShapePath) = ComposePaintCache.getOrBuildLayerPaths(
                layer = layer,
                bounds = bounds
            )

            val hasInteriorFx = layer.fxStack.any {
                it.enabled &&
                    it.intensity > 0.001f &&
                    it.typeId != "drop_shadow" &&
                    it.typeId != "outer_glow"
            }

            val glassFx = layer.fxStack.firstOrNull {
                it.enabled &&
                    it.intensity > 0.001f &&
                    (it.typeId == "glass_morphism" || it.typeId == "reeded_glass")
            }

            val backdropHash = if (glassFx != null) {
                var bh = artboardBgColor.hashCode()
                for (bl in belowLayers) {
                    if (!bl.visible) continue
                    bh = 31 * bh + bl.id.hashCode()
                    bh = 31 * bh + bl.opacity.toBits()
                    bh = 31 * bh + bl.blendMode.hashCode()
                    bh = 31 * bh + bl.transform.posX.toBits()
                    bh = 31 * bh + bl.transform.posY.toBits()
                    bh = 31 * bh + bl.transform.width.toBits()
                    bh = 31 * bh + bl.transform.height.toBits()
                    bh = 31 * bh + bl.transform.rotation.toBits()
                    bh = 31 * bh + bl.fill.hashCode()
                    bh = 31 * bh + bl.fxStack.hashCode()
                    bh = 31 * bh + bl.shapeKind.hashCode()
                    bh = 31 * bh + bl.shapeId.hashCode()
                    bh = 31 * bh + bl.shapeParams.hashCode()
                    bh = 31 * bh + (bl.imageUri?.hashCode() ?: 0)
                }
                bh
            } else {
                0
            }

            val totalRotZ = t.rotation
            val effScaleX = t.scaleX
            val effScaleY = t.scaleY

            val renderCtx = CanvasRenderContextHolder.current()
            val isExportMode = renderCtx.isExport || com.zenith.studio.engine.RenderPipelineController.isExporting()
            if (!isExportMode && shouldUseStaticLayerCache(layer, hasInteriorFx, glassFx != null)) {
                val contentHash = computeStaticLayerContentHash(layer, config.colorProfile.hashCode())
                val padArtboardPx = computeStaticLayerPadPx(layer)
                val paddedW = (bounds.width + padArtboardPx * 2f).coerceAtLeast(16f)
                val paddedH = (bounds.height + padArtboardPx * 2f).coerceAtLeast(16f)
                val tierBudget = com.zenith.studio.engine.DeviceTierProfiler.activeBudget.value
                val previewCap = tierBudget.maxPreviewTexturePx.toFloat()
                val desiredScale = if (isInteracting) {
                    min(1f, tierBudget.previewDPR)
                } else {
                    min(1f, tierBudget.settledPreviewDPR)
                }
                val fitScale = min(desiredScale, previewCap / maxOf(paddedW, paddedH).coerceAtLeast(1f))
                    .coerceIn(0.25f, 1.25f)
                val targetW = (paddedW * fitScale).roundToInt().coerceIn(16, tierBudget.maxPreviewTexturePx)
                val targetH = (paddedH * fitScale).roundToInt().coerceIn(16, tierBudget.maxPreviewTexturePx)

                val cachedProxy = if (isInteracting) {
                    com.zenith.studio.engine.LayerCacheManager.getReusableProxyForInteraction(
                        layerId = layer.id,
                        expectedContentHash = contentHash
                    )
                } else null

                val cachedTex = if (cachedProxy != null) {
                    staticLayerCacheHitCount.incrementAndGet()
                    cachedProxy
                } else {
                    var didBake = false
                    val resolved = com.zenith.studio.engine.LayerCacheManager.getOrBakeStaticLayer(
                        layerId = layer.id,
                        contentHash = contentHash,
                        targetWidthPx = targetW,
                        targetHeightPx = targetH,
                        padArtboardPx = padArtboardPx,
                        bakeScale = fitScale,
                        isProxyPass = isInteracting
                    ) { androidCanvas ->
                        didBake = true
                        staticLayerBakeCount.incrementAndGet()
                        val localBounds = Rect(
                            left = padArtboardPx,
                            top = padArtboardPx,
                            right = padArtboardPx + bounds.width,
                            bottom = padArtboardPx + bounds.height
                        )
                        val bakeLayer = layer.copy(
                            opacity = 1f,
                            transform = layer.transform.copy(
                                posX = padArtboardPx,
                                posY = padArtboardPx,
                                rotation = 0f,
                                scaleX = 1f,
                                scaleY = 1f
                            )
                        )
                        val (_, localShapePath) = ComposePaintCache.getOrBuildLayerPaths(
                            layer = bakeLayer,
                            bounds = localBounds
                        )
                        val composeCanvas = Canvas(androidCanvas)
                        val subScope = CanvasDrawScope()
                        val sx = targetW.toFloat() / paddedW
                        val sy = targetH.toFloat() / paddedH
                        subScope.draw(
                            density = Density(1f, 1f),
                            layoutDirection = LayoutDirection.Ltr,
                            canvas = composeCanvas,
                            size = Size(targetW.toFloat(), targetH.toFloat())
                        ) {
                            withTransform({
                                scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero)
                            }) {
                                drawStackedDropShadows(
                                    layer = bakeLayer,
                                    bounds = localBounds,
                                    warpedShapePath = localShapePath,
                                    isInteracting = false,
                                    isLowRamMode = isLowRamMode
                                )
                                drawLayerPrimitiveInterior(
                                    layer = bakeLayer,
                                    bounds = localBounds,
                                    warpedShapePath = localShapePath,
                                    artboardBgColor = artboardBgColor,
                                    colorProfile = config.colorProfile,
                                    isInteracting = false,
                                    isLowRamMode = isLowRamMode
                                )
                                drawStackedInnerShadowsAndBorders(
                                    layer = bakeLayer,
                                    bounds = localBounds,
                                    warpedShapePath = localShapePath,
                                    isInteracting = false,
                                    isLowRamMode = isLowRamMode
                                )
                            }
                        }
                    }
                    if (!didBake) {
                        staticLayerCacheHitCount.incrementAndGet()
                    }
                    resolved
                }

                withTransform({
                    if (abs(totalRotZ) > 0.01f) {
                        rotate(degrees = totalRotZ, pivot = pivot)
                    }
                    if (abs(effScaleX - 1f) > 0.001f || abs(effScaleY - 1f) > 0.001f) {
                        scale(scaleX = effScaleX, scaleY = effScaleY, pivot = pivot)
                    }
                }) {
                    val pad = cachedTex.padArtboardPx
                    drawImage(
                        image = cachedTex.bitmap.asImageBitmap(),
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(cachedTex.bitmap.width, cachedTex.bitmap.height),
                        dstOffset = IntOffset(
                            (bounds.left - pad).roundToInt(),
                            (bounds.top - pad).roundToInt()
                        ),
                        dstSize = IntSize(
                            (bounds.width + pad * 2f).roundToInt().coerceAtLeast(1),
                            (bounds.height + pad * 2f).roundToInt().coerceAtLeast(1)
                        ),
                        alpha = layer.opacity.coerceIn(0f, 1f),
                        filterQuality = if (isInteracting) FilterQuality.Low else FilterQuality.Medium
                    )
                }
                return
            }

            withTransform({
                if (abs(totalRotZ) > 0.01f) {
                    rotate(degrees = totalRotZ, pivot = pivot)
                }
                if (abs(effScaleX - 1f) > 0.001f || abs(effScaleY - 1f) > 0.001f) {
                    scale(scaleX = effScaleX, scaleY = effScaleY, pivot = pivot)
                }
            }) {
            // When non-glass FX are active on the layer, composite [Drop Shadows + Shape Interior + Borders/Inner Shadows]
            // inside the offscreen FX buffer so effects (such as #0 Stroke / Border) treat the layer and its shadow as ONE unified image!
            val bakeUnifiedStylesWithFx = hasInteriorFx && glassFx == null

            // STEP 1: Render exterior Drop Shadows & Outer Glows outside FX cache only when not unified into FX bake
            if (!bakeUnifiedStylesWithFx) {
                drawStackedDropShadows(
                    layer = layer,
                    bounds = bounds,
                    warpedShapePath = warpedShapePath,
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode
                )
            }

            // STEP 2: Render Layer Interior + Active Shader/Raster FX Stack
            if (hasInteriorFx) {
                val backdropDrawer: (DrawScope.() -> Unit)? = if (glassFx != null) {
                    {
                        drawRect(
                            color = artboardBgColor,
                            topLeft = Offset.Zero,
                            size = Size(artboardWidth, artboardHeight)
                        )
                        for ((bIdx, bl) in belowLayers.withIndex()) {
                            if (!bl.visible || bl.opacity <= 0.002f) continue
                            if (bl.kind == LayerKind.GROUP || bl.kind == LayerKind.ADJUSTMENT) continue
                            drawSingleArtboardLayer(
                                layer = bl,
                                belowLayers = if (bIdx > 0) belowLayers.subList(0, bIdx) else emptyList(),
                                artboardWidth = artboardWidth,
                                artboardHeight = artboardHeight,
                                artboardBgColor = artboardBgColor,
                                config = config,
                                selectedLayerId = null,
                                isInteracting = false,
                                isLowRamMode = isLowRamMode
                            )
                        }
                    }
                } else {
                    null
                }

                val unitOpacityLayer = if (glassFx == null && layer.opacity != 1f) {
                    layer.copy(opacity = 1f)
                } else {
                    layer
                }
                LayerBitmapCacheManager.drawCachedOrBakeLayer(
                    drawScope = this,
                    layer = layer,
                    bounds = bounds,
                    warpedShapePath = warpedShapePath,
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode,
                    backdropStateHash = backdropHash,
                    artboardWidth = artboardWidth,
                    artboardHeight = artboardHeight,
                    drawBackdrop = backdropDrawer
                ) {
                    if (bakeUnifiedStylesWithFx) {
                        drawStackedDropShadows(
                            layer = unitOpacityLayer,
                            bounds = bounds,
                            warpedShapePath = warpedShapePath,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                    drawLayerPrimitiveInterior(
                        layer = unitOpacityLayer,
                        bounds = bounds,
                        warpedShapePath = warpedShapePath,
                        artboardBgColor = artboardBgColor,
                        colorProfile = config.colorProfile,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode
                    )
                    if (bakeUnifiedStylesWithFx) {
                        drawStackedInnerShadowsAndBorders(
                            layer = unitOpacityLayer,
                            bounds = bounds,
                            warpedShapePath = warpedShapePath,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                }

                if (glassFx != null) {
                    val rimStrength = (
                        glassFx.params["shine"]?.let { it * 0.85f }
                            ?: glassFx.params["specular_rim"]?.let { it / 100f }
                            ?: 0.70f
                        ).coerceIn(0f, 1f)
                    val lightIntensity = (glassFx.params["light_intensity"] ?: 1f).coerceIn(0f, 2f)
                    val effectiveRim = (rimStrength * lightIntensity).coerceIn(0f, 1f)
                    if (effectiveRim > 0.02f) {
                        val isTranslucentGrad = CanvasLayerPrimitiveDrawer.hasTranslucentGradient(layer)
                        val nativeCanvas = drawContext.canvas.nativeCanvas
                        val rimSaveCount = if (isTranslucentGrad) {
                            nativeCanvas.saveLayer(
                                bounds.left - 4f,
                                bounds.top - 4f,
                                bounds.right + 4f,
                                bounds.bottom + 4f,
                                null
                            )
                        } else -1
                        try {
                            drawPath(
                                path = warpedShapePath,
                                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = (0.88f * effectiveRim).coerceIn(0f, 1f)),
                                        Color.White.copy(alpha = (0.18f * effectiveRim).coerceIn(0f, 1f)),
                                        Color.White.copy(alpha = (0.50f * effectiveRim).coerceIn(0f, 1f))
                                    ),
                                    start = Offset(bounds.left, bounds.top),
                                    end = Offset(bounds.right, bounds.bottom)
                                ),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f)
                            )
                            if (isTranslucentGrad) {
                                CanvasLayerPrimitiveDrawer.applyGradientAlphaMaskToCanvas(
                                    nativeCanvas = nativeCanvas,
                                    layer = layer,
                                    bounds = bounds,
                                    drawRectLeft = bounds.left - 4f,
                                    drawRectTop = bounds.top - 4f,
                                    drawRectRight = bounds.right + 4f,
                                    drawRectBottom = bounds.bottom + 4f
                                )
                            }
                        } finally {
                            if (rimSaveCount != -1) {
                                nativeCanvas.restoreToCount(rimSaveCount)
                            }
                        }
                    }
                }
            } else {
                drawLayerPrimitiveInterior(
                    layer = layer,
                    bounds = bounds,
                    warpedShapePath = warpedShapePath,
                    artboardBgColor = artboardBgColor,
                    colorProfile = config.colorProfile,
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode
                )
            }

            // STEP 3: Render Inner Shadows, Vector Borders & Bevels outside FX cache only when not unified into FX bake
            if (!bakeUnifiedStylesWithFx) {
                drawStackedInnerShadowsAndBorders(
                    layer = layer,
                    bounds = bounds,
                    warpedShapePath = warpedShapePath,
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode
                )
            }
            }
        } finally {
            if (blendSaveCount != -1) {
                drawContext.canvas.nativeCanvas.restoreToCount(blendSaveCount)
            }
        }
    }

    /**
     * Renders a layer into an un-warped local bitmap first, then applies `PerspectiveState`
     * (Homography / Bilinear Coons-Patch / Self-Folding / Repeat Off/Inner/Horizon/Full)
     * and/or `MeshState` (Catmull-Rom 64x64 Spline Lattice), plus alpha-silhouette Drop Shadows.
     */
    private fun DrawScope.drawPerspectiveOrMeshDeformedLayer(
        layer: LayerModel,
        belowLayers: List<LayerModel>,
        bounds: Rect,
        pivot: Offset,
        artboardWidth: Float,
        artboardHeight: Float,
        artboardBgColor: Color,
        config: CanvasConfig,
        isInteracting: Boolean,
        isLowRamMode: Boolean
    ) {
        val t = layer.transform
        val (baseShapePath, warpedShapePath) = ComposePaintCache.getOrBuildLayerPaths(
            layer = layer,
            bounds = bounds
        )

        val maxDim = if (isInteracting) 512f else 1024f
        val scale = min(1f, maxDim / maxOf(bounds.width, bounds.height).coerceAtLeast(1f)).coerceIn(0.25f, 1f)
        val localW = (bounds.width * scale).roundToInt().coerceIn(16, 1024)
        val localH = (bounds.height * scale).roundToInt().coerceIn(16, 1024)

        val unwarpedBmp = TexturePool.acquireBitmap(localW, localH, Bitmap.Config.ARGB_8888)
        unwarpedBmp.eraseColor(AndroidColor.TRANSPARENT)
        val composeCanvas = Canvas(unwarpedBmp.asImageBitmap())
        val subScope = CanvasDrawScope()
        val unwarpedLayer = layer.copy(
            transform = t.copy(
                perspective = t.perspective.copy(
                    enabled = false,
                    topLeftOffset = com.zenith.studio.data.models.Vec2(),
                    topRightOffset = com.zenith.studio.data.models.Vec2(),
                    bottomRightOffset = com.zenith.studio.data.models.Vec2(),
                    bottomLeftOffset = com.zenith.studio.data.models.Vec2()
                )
            )
        )

        subScope.draw(
            density = Density(1f, 1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(localW.toFloat(), localH.toFloat())
        ) {
            withTransform({
                scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                translate(left = -bounds.left, top = -bounds.top)
            }) {
                if (unwarpedLayer.kind == LayerKind.TEXT) {
                    drawStackedDropShadows(
                        layer = unwarpedLayer,
                        bounds = bounds,
                        warpedShapePath = baseShapePath,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode
                    )
                }
                drawLayerPrimitiveInterior(
                    layer = unwarpedLayer,
                    bounds = bounds,
                    warpedShapePath = baseShapePath,
                    artboardBgColor = artboardBgColor,
                    colorProfile = config.colorProfile,
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode
                )
                drawStackedInnerShadowsAndBorders(
                    layer = unwarpedLayer,
                    bounds = bounds,
                    warpedShapePath = baseShapePath,
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode
                )
            }
        }

        val viewportBounds = Rect(0f, 0f, artboardWidth, artboardHeight)
        var deformedBmp = unwarpedBmp
        var deformedOffset = Offset(bounds.left, bounds.top)
        var currentBounds = bounds

        if (PerspectiveMath.hasActivePerspectiveDeform(t.perspective)) {
            val (perspBmp, perspOff) = PerspectiveMath.renderPerspectiveDeformedBitmap(
                srcBitmap = deformedBmp,
                srcBounds = currentBounds,
                dstViewportBounds = viewportBounds,
                state = t.perspective
            )
            if (perspBmp !== deformedBmp) {
                TexturePool.releaseBitmap(deformedBmp)
                deformedBmp = perspBmp
                deformedOffset = perspOff
                currentBounds = Rect(
                    perspOff.x,
                    perspOff.y,
                    perspOff.x + perspBmp.width,
                    perspOff.y + perspBmp.height
                )
            }
        }

        if (PerspectiveMath.hasActiveMeshDeform(t.mesh)) {
            val subDiv = if (isInteracting) 31 else 63
            val (meshBmp, meshOff) = PerspectiveMath.renderMeshDeformedBitmap(
                srcBitmap = deformedBmp,
                srcBounds = currentBounds,
                mesh = t.mesh,
                meshSubDivisions = subDiv
            )
            if (meshBmp !== deformedBmp) {
                TexturePool.releaseBitmap(deformedBmp)
                deformedBmp = meshBmp
                deformedOffset = meshOff
            }
        }

        val totalRotZ = t.rotation
        val effScaleX = t.scaleX
        val effScaleY = t.scaleY

        withTransform({
            if (abs(totalRotZ) > 0.01f) {
                rotate(degrees = totalRotZ, pivot = pivot)
            }
            if (abs(effScaleX - 1f) > 0.001f || abs(effScaleY - 1f) > 0.001f) {
                scale(scaleX = effScaleX, scaleY = effScaleY, pivot = pivot)
            }
        }) {
            if (layer.kind != LayerKind.TEXT) {
                drawStackedDropShadows(
                    layer = layer,
                    bounds = bounds,
                    warpedShapePath = warpedShapePath,
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode
                )
            }

            val smoothFilter = t.perspective.smoothInterpolation && t.mesh.smoothInterpolation
            drawImage(
                image = deformedBmp.asImageBitmap(),
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(deformedBmp.width, deformedBmp.height),
                dstOffset = IntOffset(deformedOffset.x.roundToInt(), deformedOffset.y.roundToInt()),
                dstSize = IntSize(deformedBmp.width, deformedBmp.height),
                filterQuality = if (smoothFilter) FilterQuality.Medium else FilterQuality.None
            )
        }
    }

    private fun shouldUseStaticLayerCache(
        layer: LayerModel,
        hasInteriorFx: Boolean,
        hasGlassFx: Boolean
    ): Boolean {
        if (hasInteriorFx || hasGlassFx) return false
        if (layer.kind == LayerKind.GROUP || layer.kind == LayerKind.ADJUSTMENT) return false
        if (layer.effectiveTextPathMode() != com.zenith.studio.data.models.TextPathMode.NONE) return false
        if (layer.transform.perspective.enabled || PerspectiveMath.hasActiveMeshDeform(layer.transform.mesh)) {
            return false
        }
        val hasStyledBorderShadow = layer.borderShadows.any { it.enabled }
        val has3dOrGlowOrStroke = layer.threeD.enabled || layer.strokeThickness > 0.5f || layer.glowRadius > 0.5f
        return when (layer.kind) {
            LayerKind.TEXT -> true
            LayerKind.BEZIER -> true
            LayerKind.SHAPE -> hasStyledBorderShadow || has3dOrGlowOrStroke
            else -> hasStyledBorderShadow || has3dOrGlowOrStroke
        }
    }

    private fun computeStaticLayerPadPx(layer: LayerModel): Float {
        var pad = 12f
        for (bs in layer.borderShadows) {
            if (!bs.enabled) continue
            val strokePad = if (bs.strokeEnabled) {
                bs.strokeWidth * 1.5f + maxOf(abs(bs.borderOffsetX), abs(bs.borderOffsetY))
            } else 0f
            val shadowPad = if (bs.dropShadowEnabled || bs.shadowType != com.zenith.studio.data.models.ShadowTypeMode.DROP_SHADOW) {
                bs.shadowRadius * 2.5f +
                    bs.shadowDistancePx +
                    maxOf(abs(bs.shadowOffsetX), abs(bs.shadowOffsetY)) +
                    bs.shadowSpread * 24f + 16f
            } else 0f
            pad = maxOf(pad, strokePad + shadowPad)
        }
        if (layer.strokeThickness > 0.5f) {
            pad = maxOf(pad, layer.strokeThickness * 2f + 8f)
        }
        if (layer.glowRadius > 0.5f) {
            pad = maxOf(pad, layer.glowRadius * 2.5f + 12f)
        }
        if (layer.threeD.enabled) {
            pad = maxOf(
                pad,
                com.zenith.studio.domain.three3d.Layer3DGeometryEngine.computeShadowCanvasPadding(
                    state = layer.threeD,
                    boundsW = layer.transform.width,
                    boundsH = layer.transform.height
                )
            )
        }
        return pad.coerceIn(12f, 240f)
    }

    /**
     * Transform-invariant static layer content hash: intentionally excludes `posX`, `posY`,
     * `rotation`, `scaleX`, `scaleY`, and `opacity` so affine drag/rotate/pinch gestures hit
     * cached textures with zero re-rasterization.
     */
    private fun computeStaticLayerContentHash(
        layer: LayerModel,
        colorProfileHash: Int
    ): Int {
        var h = layer.id.hashCode()
        h = 31 * h + layer.kind.hashCode()
        h = 31 * h + colorProfileHash
        h = 31 * h + layer.transform.width.toBits()
        h = 31 * h + layer.transform.height.toBits()
        h = 31 * h + layer.fill.hashCode()
        h = 31 * h + layer.shapeKind.hashCode()
        h = 31 * h + layer.shapeId.hashCode()
        h = 31 * h + layer.shapeParams.hashCode()
        h = 31 * h + layer.cornerRadius.toBits()
        h = 31 * h + layer.polygonEdges
        h = 31 * h + layer.starInnerRadiusRatio.toBits()
        h = 31 * h + layer.strokeThickness.toBits()
        h = 31 * h + layer.glowRadius.toBits()
        h = 31 * h + layer.borderShadows.hashCode()
        h = 31 * h + layer.threeD.hashCode()
        h = 31 * h + layer.textContent.hashCode()
        h = 31 * h + layer.fontSize.toBits()
        h = 31 * h + layer.fontFamily.hashCode()
        h = 31 * h + layer.fontAssetId.hashCode()
        h = 31 * h + (layer.customFontPath?.hashCode() ?: 0)
        h = 31 * h + layer.isBold.hashCode()
        h = 31 * h + layer.isItalic.hashCode()
        h = 31 * h + layer.isUnderlined.hashCode()
        h = 31 * h + layer.letterSpacing.toBits()
        h = 31 * h + layer.lineSpacing.toBits()
        h = 31 * h + layer.textAlign.hashCode()
        h = 31 * h + layer.textCurveAngle.toBits()
        h = 31 * h + layer.effectiveTextPathMode().hashCode()
        h = 31 * h + layer.spans.hashCode()
        h = 31 * h + layer.bezierNodes.hashCode()
        h = 31 * h + layer.bezierContours.hashCode()
        h = 31 * h + layer.isPathClosed.hashCode()
        h = 31 * h + layer.isPathFilled.hashCode()
        h = 31 * h + (layer.imageUri?.hashCode() ?: 0)
        h = 31 * h + layer.shapeTexture.hashCode()
        return h
    }
}
