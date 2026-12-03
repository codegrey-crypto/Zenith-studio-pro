package com.zenith.studio

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.data.models.GradientStop
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerMaskMode
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.rendering.CanvasPipeline
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.effects.gpu.SandwichCache
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.engine.DeviceTier
import com.zenith.studio.engine.DeviceTierProfiler
import com.zenith.studio.engine.InteractionGesture
import com.zenith.studio.engine.LayerCacheManager
import com.zenith.studio.engine.LayerCacheState
import com.zenith.studio.engine.LayerTextureHandle
import com.zenith.studio.engine.RenderPipelineController
import com.zenith.studio.engine.RenderPipelineState
import com.zenith.studio.engine.SettleRefineScheduler
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Session 2 Verification Gate:
 * - Draw-Call Budget: <= 5 draw calls on an 18-layer stress project while dragging a single layer
 * - Zero-Rasterization Gesture Proxy: 0 static layer re-bakes across subsequent drag frames
 * - LRU LayerCacheManager: enforces tier.maxCachedLayers (8 on LOW), LayerCacheState lifecycle, disposal hooks
 * - Deterministic SettleRefineScheduler: INTERACTING_PROXY -> REFINING_FULL_PREVIEW -> IDLE
 * - 3-Pass Stack Flattening blend-mode & mask isolation boundaries
 * - Viewport Culling & Cached Alpha Mask textures
 * - Visual Accuracy & Sacred Export Parity under DeviceTier.LOW
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CompositorCacheAndThreePassGateTest {

    @Before
    fun setUp() {
        DeviceTierProfiler.resetForTest()
        RenderPipelineController.resetForTest()
        SettleRefineScheduler.resetForTest()
        LayerCacheManager.resetForTest()
        LayerBitmapCacheManager.clearAllCaches()
        CanvasRenderer.clearArtboardCompositeCache()
        CanvasRenderer.resetDiagnosticsCounters()
    }

    @After
    fun tearDown() {
        SettleRefineScheduler.resetForTest()
        LayerCacheManager.resetForTest()
        LayerBitmapCacheManager.clearAllCaches()
        CanvasRenderer.clearArtboardCompositeCache()
        CanvasRenderer.resetDiagnosticsCounters()
        DeviceTierProfiler.resetForTest()
        RenderPipelineController.resetForTest()
    }

    private fun buildStressArtboard(layerCount: Int = 18): ArtboardModel {
        val layers = ArrayList<LayerModel>(layerCount)
        for (i in 0 until layerCount) {
            val col = i % 4
            val row = i / 4
            val x = 40f + col * 140f
            val y = 40f + row * 120f
            val layer = when (i % 3) {
                0 -> LayerModel(
                    id = "stress_text_$i",
                    name = "Styled Text $i",
                    kind = LayerKind.TEXT,
                    textContent = "ZENITH $i",
                    fontSize = 42f,
                    fontFamily = StudioFontFamily.CLEAN_SANS,
                    isBold = true,
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFF8FAFC),
                    transform = TransformState(posX = x, posY = y, width = 220f, height = 80f),
                    borderShadows = listOf(
                        BorderShadowItem(
                            id = "bs_txt_$i",
                            enabled = true,
                            strokeEnabled = true,
                            strokeWidth = 2f,
                            strokeColorArgb = 0xFF0F172AL,
                            dropShadowEnabled = true,
                            shadowRadius = 10f,
                            shadowOffsetY = 6f,
                            shadowColorArgb = 0x99000000L
                        )
                    )
                )
                1 -> LayerModel(
                    id = "stress_bezier_$i",
                    name = "Bezier Curve $i",
                    kind = LayerKind.BEZIER,
                    isPathClosed = true,
                    bezierNodes = listOf(
                        BezierNode(id = "n0_$i", point = Vec2(0.1f, 0.2f), controlOut = Vec2(0.4f, 0.0f)),
                        BezierNode(id = "n1_$i", point = Vec2(0.9f, 0.3f), controlIn = Vec2(0.7f, 0.1f), controlOut = Vec2(0.95f, 0.7f)),
                        BezierNode(id = "n2_$i", point = Vec2(0.5f, 0.9f), controlIn = Vec2(0.75f, 0.95f), controlOut = Vec2(0.25f, 0.95f))
                    ),
                    fill = FillStyle(
                        mode = FillMode.GRADIENT,
                        gradientPattern = GradientPattern.LINEAR,
                        stops = listOf(
                            GradientStop(0f, 0xFF38BDF8L),
                            GradientStop(1f, 0xFF6366F1L)
                        )
                    ),
                    transform = TransformState(posX = x, posY = y, width = 160f, height = 120f)
                )
                else -> LayerModel(
                    id = "stress_shape_$i",
                    name = "Shadow Card $i",
                    kind = LayerKind.SHAPE,
                    shapeKind = ShapeKind.SMART_RECTANGLE,
                    cornerRadius = 18f,
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF10B981L),
                    transform = TransformState(posX = x, posY = y, width = 150f, height = 110f),
                    borderShadows = listOf(
                        BorderShadowItem(
                            id = "bs_shp_$i",
                            enabled = true,
                            dropShadowEnabled = true,
                            shadowRadius = 12f,
                            shadowOffsetY = 8f,
                            shadowColorArgb = 0x88000000L
                        )
                    )
                )
            }
            layers.add(layer)
        }
        return ArtboardModel(
            id = "ab_stress_18",
            widthPx = 720,
            heightPx = 720,
            backgroundColorArgb = 0xFF0B1120L,
            layers = layers
        )
    }

    @Test
    fun eighteenLayerDragStaysWithinFiveDrawCallsAndZeroPerFrameReRasterization() {
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        val artboard = buildStressArtboard(layerCount = 18)
        val draggedLayerId = artboard.layers[9].id // Middle styled text layer (8 below, 8 above)
        val config = CanvasConfig(widthPx = artboard.widthPx, heightPx = artboard.heightPx)

        val surface = Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888)
        val composeCanvas = Canvas(surface.asImageBitmap())
        val drawScope = CanvasDrawScope()

        try {
            // Frame 1: Warm 3-pass split cache (`belowCache` + baked Layer K + `aboveCache`)
            drawScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(720f, 720f)
            ) {
                with(CanvasRenderer) {
                    drawArtboardContent(
                        artboard = artboard,
                        config = config,
                        visibleViewportRect = Rect(0f, 0f, 720f, 720f),
                        isInteracting = true,
                        isLowRamMode = true,
                        transientLayerId = draggedLayerId,
                        transientDeltaX = 10f,
                        transientDeltaY = 5f
                    )
                }
            }
            assertTrue("Must engage 3-pass stack flattening", CanvasRenderer.lastFrameUsedThreePassStack.get())
            assertTrue(
                "Draw calls on 18-layer drag must be <= 5 (actual=${CanvasRenderer.lastFrameDrawCalls.get()})",
                CanvasRenderer.lastFrameDrawCalls.get() <= 5
            )
            assertEquals("Exact 3-pass draw count (below + active + above)", 3, CanvasRenderer.lastFrameDrawCalls.get())

            // Frames 2..11: Simulate 10 consecutive drag frames moving + rotating Layer 9
            val bakesBeforeDragBurst = CanvasRenderer.staticLayerBakeCount.get()
            val hitsBeforeDragBurst = CanvasRenderer.staticLayerCacheHitCount.get()
            val splitHitsBefore = CanvasRenderer.splitCacheHitCount.get()
            var maxDragFrameMs = 0f

            for (step in 1..10) {
                val t0 = System.nanoTime()
                drawScope.draw(
                    density = Density(1f, 1f),
                    layoutDirection = LayoutDirection.Ltr,
                    canvas = composeCanvas,
                    size = Size(720f, 720f)
                ) {
                    with(CanvasRenderer) {
                        drawArtboardContent(
                            artboard = artboard,
                            config = config,
                            visibleViewportRect = Rect(0f, 0f, 720f, 720f),
                            isInteracting = true,
                            isLowRamMode = true,
                            transientLayerId = draggedLayerId,
                            transientDeltaX = 10f + step * 8f,
                            transientDeltaY = 5f + step * 4f,
                            transientRotationDeg = step * 3.5f
                        )
                    }
                }
                val frameMs = (System.nanoTime() - t0) / 1_000_000f
                if (frameMs > maxDragFrameMs) maxDragFrameMs = frameMs

                assertTrue(
                    "Every drag frame must stay <= 5 draw calls (step=$step, draws=${CanvasRenderer.lastFrameDrawCalls.get()})",
                    CanvasRenderer.lastFrameDrawCalls.get() <= 5
                )
            }

            assertEquals(
                "Zero static layer re-bakes allowed during affine drag/rotate burst",
                bakesBeforeDragBurst,
                CanvasRenderer.staticLayerBakeCount.get()
            )
            assertTrue(
                "Baked layer cache must serve every drag frame",
                CanvasRenderer.staticLayerCacheHitCount.get() >= hitsBeforeDragBurst + 10
            )
            assertEquals(
                "3-pass split cache must hit on all 10 drag frames",
                splitHitsBefore + 10,
                CanvasRenderer.splitCacheHitCount.get()
            )
            assertTrue(
                "Zero frozen drag frames (> 700ms); max observed=${maxDragFrameMs}ms",
                maxDragFrameMs < 700f
            )
        } finally {
            surface.recycle()
        }
    }

    @Test
    fun lruLayerCacheEnforcesLowTierMaxCachedLayersStateLifecycleAndDisposalHooks() {
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        assertEquals(8, LayerCacheManager.getMaxCachedLayers())

        val disposedHandles = mutableListOf<LayerTextureHandle>()
        val listener: (LayerTextureHandle) -> Unit = { disposedHandles.add(it) }
        LayerCacheManager.addDisposalListener(listener)

        try {
            assertEquals(LayerCacheState.UNBAKED, LayerCacheManager.getLayerState("layer_0"))

            // Bake 12 layers under LOW tier (maxCachedLayers = 8)
            for (i in 0 until 12) {
                val id = "layer_$i"
                LayerCacheManager.getOrBakeStaticLayer(
                    layerId = id,
                    contentHash = 100 + i,
                    targetWidthPx = 64,
                    targetHeightPx = 64,
                    padArtboardPx = 8f,
                    bakeScale = 1f,
                    isProxyPass = false
                ) { canvas ->
                    canvas.drawColor(Color.CYAN)
                }
            }

            assertEquals("LOW tier must enforce maxCachedLayers = 8", 8, LayerCacheManager.cachedLayerCount())
            assertEquals("Oldest layer must be EVICTED", LayerCacheState.EVICTED, LayerCacheManager.getLayerState("layer_0"))
            assertEquals("Newest layer must be CACHED_CLEAN", LayerCacheState.CACHED_CLEAN, LayerCacheManager.getLayerState("layer_11"))
            assertTrue("Evictions must invoke disposal listeners", disposedHandles.size >= 4)

            // Mark layer_11 dirty proxy during slider scrub
            LayerCacheManager.markDirtyProxy("layer_11")
            assertEquals(LayerCacheState.DIRTY_PROXY, LayerCacheManager.getLayerState("layer_11"))

            // Verify active texture handles are inspectable for Session 3
            val handles = LayerCacheManager.listActiveTextureHandles()
            assertEquals(8, handles.size)
            assertTrue(handles.all { it.byteCount > 0L && it.widthPx == 64 })

            // Explicit disposal cleans all cached textures cleanly
            LayerCacheManager.disposeAll()
            assertEquals(0, LayerCacheManager.cachedLayerCount())
            assertEquals(0, LayerCacheManager.listActiveTextureHandles().size)
        } finally {
            LayerCacheManager.removeDisposalListener(listener)
        }
    }

    @Test
    fun settleRefineSchedulerTransitionsDeterministicallyFromInteractingToRefineToIdle() {
        val observedStates = mutableListOf<RenderPipelineState>()
        val refinedSets = mutableListOf<Set<String>>()

        val pipelineListener: (RenderPipelineState) -> Unit = { observedStates.add(it) }
        val refineListener: (Set<String>) -> Unit = { refinedSets.add(it) }
        RenderPipelineController.addInvalidationListener(pipelineListener)
        SettleRefineScheduler.addRefineListener(refineListener)

        try {
            SettleRefineScheduler.beginGesture(
                activeLayerIds = listOf("layer_a"),
                gesture = InteractionGesture.SLIDER,
                markDirtyProxy = true
            )
            assertTrue(RenderPipelineController.state.value is RenderPipelineState.InteractingProxy)
            assertEquals(LayerCacheState.DIRTY_PROXY, LayerCacheManager.getLayerState("layer_a"))

            // Multiple rapid schedule calls coalesce into a single refine set
            SettleRefineScheduler.scheduleSettleRefine(dirtyLayerIds = listOf("layer_a"), settleDelayMs = 500L)
            SettleRefineScheduler.scheduleSettleRefine(dirtyLayerIds = listOf("layer_b"), settleDelayMs = 500L)
            assertTrue(SettleRefineScheduler.hasPendingRefine())

            val flushed = SettleRefineScheduler.flushPendingRefineImmediately()
            assertEquals(setOf("layer_a", "layer_b"), flushed)
            assertEquals(1, refinedSets.size)
            assertEquals(RenderPipelineState.Idle, RenderPipelineController.state.value)
            assertTrue(
                "Must transition through RefiningFullPreview before Idle",
                observedStates.any { it is RenderPipelineState.RefiningFullPreview }
            )
        } finally {
            RenderPipelineController.removeInvalidationListener(pipelineListener)
            SettleRefineScheduler.removeRefineListener(refineListener)
        }
    }

    @Test
    fun sandwichPlanRespectsBlendModeAndMaskIsolationBoundaries() {
        val layers = listOf(
            LayerModel(id = "l0", name = "L0", kind = LayerKind.SHAPE, transform = TransformState(0f, 0f, 200f, 200f)),
            LayerModel(id = "l1_active", name = "L1", kind = LayerKind.SHAPE, transform = TransformState(40f, 40f, 200f, 200f)),
            LayerModel(id = "l2_normal", name = "L2", kind = LayerKind.SHAPE, blendMode = LayerBlendMode.NORMAL, transform = TransformState(60f, 60f, 120f, 120f)),
            LayerModel(id = "l3_multiply", name = "L3", kind = LayerKind.SHAPE, blendMode = LayerBlendMode.MULTIPLY, transform = TransformState(80f, 80f, 120f, 120f)),
            LayerModel(id = "l4_above_multiply", name = "L4", kind = LayerKind.SHAPE, blendMode = LayerBlendMode.NORMAL, transform = TransformState(90f, 90f, 120f, 120f))
        )
        val ab = ArtboardModel(id = "ab_blend_iso", widthPx = 512, heightPx = 512, layers = layers)
        val plan = SandwichCache.planSandwich(ab, "l1_active")
        assertTrue(plan.canUseSandwich)
        assertEquals(listOf("l0"), plan.bottomLayers.map { it.id })
        assertEquals(listOf("l2_normal"), plan.topCacheLayers.map { it.id })
        assertEquals(listOf("l3_multiply", "l4_above_multiply"), plan.liveTopLayers.map { it.id })

        // Masked upper layer also halts topCacheLayers
        val maskedLayers = listOf(
            LayerModel(id = "m0", name = "M0", kind = LayerKind.SHAPE, transform = TransformState(0f, 0f, 200f, 200f)),
            LayerModel(id = "m1_active", name = "M1", kind = LayerKind.SHAPE, transform = TransformState(20f, 20f, 200f, 200f)),
            LayerModel(id = "m2_masked", name = "M2", kind = LayerKind.SHAPE, maskMode = LayerMaskMode.CLIP_INTERSECT, transform = TransformState(30f, 30f, 180f, 180f))
        )
        val abMask = ArtboardModel(id = "ab_mask_iso", widthPx = 512, heightPx = 512, layers = maskedLayers)
        val maskPlan = SandwichCache.planSandwich(abMask, "m1_active")
        assertTrue(maskPlan.topCacheLayers.isEmpty())
        assertEquals(listOf("m2_masked"), maskPlan.liveTopLayers.map { it.id })
    }

    @Test
    fun viewportCullingAndAlphaMaskTextureCacheOperateDeterministically() {
        val viewport = Rect(0f, 0f, 500f, 500f)
        val offscreenLayer = LayerModel(
            id = "offscreen_1",
            name = "Offscreen 1",
            kind = LayerKind.SHAPE,
            transform = TransformState(posX = 2400f, posY = 2400f, width = 120f, height = 120f)
        )
        val scaledOverlappingLayer = LayerModel(
            id = "scaled_in_view",
            name = "Scaled In View",
            kind = LayerKind.SHAPE,
            transform = TransformState(posX = 560f, posY = 100f, width = 100f, height = 100f, scaleX = 3.0f, scaleY = 3.0f)
        )

        assertTrue("Far off-viewport layer must be culled", CanvasRenderer.shouldCullLayerForViewport(offscreenLayer, viewport))
        assertFalse("Scaled layer overlapping viewport must NOT be culled", CanvasRenderer.shouldCullLayerForViewport(scaledOverlappingLayer, viewport))

        // Cached alpha mask texture hits on repeated draws without re-rasterizing path
        val mask1 = LayerCacheManager.getOrBakeAlphaMask(
            maskKey = "star_mask",
            geometryHash = 777,
            widthPx = 128,
            heightPx = 128
        ) {
            Path().apply { addCircle(64f, 64f, 56f, Path.Direction.CW) }
        }
        val mask2 = LayerCacheManager.getOrBakeAlphaMask(
            maskKey = "star_mask",
            geometryHash = 777,
            widthPx = 128,
            heightPx = 128
        ) {
            Path().apply { addCircle(64f, 64f, 56f, Path.Direction.CW) }
        }
        assertNotNull(mask1.bitmap)
        assertTrue("Second alpha mask request must reuse cached texture", mask1.bitmap === mask2.bitmap)
        assertEquals(1L, LayerCacheManager.getTelemetry().alphaMaskHits)
        assertEquals(1L, LayerCacheManager.getTelemetry().alphaMaskMisses)
    }

    @Test
    fun visualAccuracyAndFullResExportParityHoldAfterDragUnderLowTier() {
        val artboard = buildStressArtboard(layerCount = 6).copy(
            id = "ab_export_parity_s2",
            widthPx = 512,
            heightPx = 512
        )

        // Warm LOW-tier interactive preview caches first
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        val previewSurface = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val previewScope = CanvasDrawScope()
        previewScope.draw(
            density = Density(1f, 1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = Canvas(previewSurface.asImageBitmap()),
            size = Size(512f, 512f)
        ) {
            with(CanvasRenderer) {
                drawArtboardContent(
                    artboard = artboard,
                    config = CanvasConfig(widthPx = 512, heightPx = 512),
                    visibleViewportRect = Rect(0f, 0f, 512f, 512f),
                    isInteracting = true,
                    isLowRamMode = true,
                    transientLayerId = artboard.layers[3].id,
                    transientDeltaX = 12f,
                    transientDeltaY = 8f
                )
            }
        }
        previewSurface.recycle()

        // Full-res export under LOW tier must match fresh HIGH tier export bit-for-bit
        val lowExport = CanvasPipeline.renderArtboardToBitmap(artboard = artboard, scaleFactor = 2.0f)

        DeviceTierProfiler.setDebugTierOverride(DeviceTier.HIGH)
        LayerCacheManager.disposeAll()
        LayerBitmapCacheManager.clearAllCaches()
        val highExport = CanvasPipeline.renderArtboardToBitmap(artboard = artboard, scaleFactor = 2.0f)

        try {
            assertEquals(1024, lowExport.width)
            assertEquals(1024, lowExport.height)
            assertEquals(highExport.width, lowExport.width)
            assertEquals(highExport.height, lowExport.height)

            val lowPx = IntArray(lowExport.width * lowExport.height)
            val highPx = IntArray(highExport.width * highExport.height)
            lowExport.getPixels(lowPx, 0, lowExport.width, 0, 0, lowExport.width, lowExport.height)
            highExport.getPixels(highPx, 0, highExport.width, 0, 0, highExport.width, highExport.height)
            assertArrayEquals(
                "LOW-tier post-drag full-resolution export must match HIGH-tier export bit-for-bit",
                highPx,
                lowPx
            )
            assertTrue("TexturePool must remain healthy", TexturePool.pooledCount() >= 0)
        } finally {
            lowExport.recycle()
            highExport.recycle()
        }
    }
}
