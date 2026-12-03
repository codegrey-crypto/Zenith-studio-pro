package com.zenith.studio.effects

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.test.core.app.ApplicationProvider
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.effects.blending.BlendCategory
import com.zenith.studio.effects.blending.BlendModeCatalog
import com.zenith.studio.effects.blending.CompositingGroup
import com.zenith.studio.effects.blending.CpuBlendEngine
import com.zenith.studio.effects.blending.GroupCompositingMode
import com.zenith.studio.effects.gpu.CompiledStage
import com.zenith.studio.effects.gpu.DirtyTileTracker
import com.zenith.studio.effects.gpu.EffectDAG
import com.zenith.studio.effects.gpu.GraphicsBackendController
import com.zenith.studio.effects.gpu.GraphicsBackendState
import com.zenith.studio.effects.gpu.PreviewQualityMode
import com.zenith.studio.effects.gpu.ROICalculator
import com.zenith.studio.effects.gpu.SandwichCache
import com.zenith.studio.effects.gpu.shaders.AnalyticalShadowShader
import com.zenith.studio.effects.memory.TexturePool
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlendingAndGpuPipelineTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        GraphicsBackendController.resetForTest()
        TexturePool.resetMetricsForTest()
        EffectDAG.evictAll()
    }

    @After
    fun tearDown() {
        GraphicsBackendController.resetForTest()
        TexturePool.resetMetricsForTest()
        EffectDAG.evictAll()
    }

    // -------------------------------------------------------------------------
    // 1. W3C / ISO 32000 / Photoshop Blending Math Verification
    // -------------------------------------------------------------------------

    @Test
    fun `color dodge and color burn enforce backdrop-first divide-by-zero guards`() {
        // W3C Compositing Level 1: Color Dodge with Cb == 0 MUST yield 0 even if Cs == 1
        assertEquals(0f, CpuBlendEngine.evalSeparableChannel(LayerBlendMode.COLOR_DODGE, 0f, 1f), 1e-6f)
        // W3C Compositing Level 1: Color Burn with Cb == 1 MUST yield 1 even if Cs == 0
        assertEquals(1f, CpuBlendEngine.evalSeparableChannel(LayerBlendMode.COLOR_BURN, 1f, 0f), 1e-6f)
        // Normal non-degenerate boundaries
        assertEquals(1f, CpuBlendEngine.evalSeparableChannel(LayerBlendMode.COLOR_DODGE, 0.5f, 1f), 1e-6f)
        assertEquals(0f, CpuBlendEngine.evalSeparableChannel(LayerBlendMode.COLOR_BURN, 0.5f, 0f), 1e-6f)
    }

    @Test
    fun `component COLOR blend uses exact W3C Rec 601 luminance not Rec 709`() {
        // Pure Green (0, 1, 0) over Pure Blue (0, 0, 1):
        // lum601(0, 0, 1) = 0.11; lum601(0, 1, 0) = 0.59; d = -0.48
        // clipColor(-0.48, 0.52, -0.48): l=0.11, n=-0.48, denom=0.59
        // r = 0.11 + (-0.59 * 0.11)/0.59 = 0.0
        // g = 0.11 + (0.41 * 0.11)/0.59 = 0.18644068
        // b = 0.0
        // (Rec. 709 would have produced g ≈ 0.1010 — clearly distinguishable!)
        val out = FloatArray(4)
        CpuBlendEngine.compositePixelRgba(
            mode = LayerBlendMode.COLOR,
            cbR = 0f, cbG = 0f, cbB = 1f, ab = 1f,
            csR = 0f, csG = 1f, csB = 0f, rawAs = 1f,
            layerOpacity = 1f,
            fillOpacity = 1f,
            outRgba = out
        )
        assertEquals(0.0f, out[0], 1e-3f)
        assertEquals(0.1864f, out[1], 1e-3f)
        assertEquals(0.0f, out[2], 1e-3f)
        assertEquals(1.0f, out[3], 1e-4f)
    }

    @Test
    fun `photoshop special-8 fillOpacity diverges from master opacity on Color Dodge and Hard Mix`() {
        // Color Dodge: Cb = 0.4, Cs = 0.8
        // A) Opacity = 1.0, Fill = 0.5:
        //    Cs_eff = 0.0 + 0.8 * 0.5 = 0.4 -> ColorDodge(0.4, 0.4) = 0.4 / (1 - 0.4) = 0.6667
        val fillOut = FloatArray(4)
        CpuBlendEngine.compositePixelRgba(
            mode = LayerBlendMode.COLOR_DODGE,
            cbR = 0.4f, cbG = 0.4f, cbB = 0.4f, ab = 1f,
            csR = 0.8f, csG = 0.8f, csB = 0.8f, rawAs = 1f,
            layerOpacity = 1f,
            fillOpacity = 0.5f,
            outRgba = fillOut
        )
        assertEquals(0.6667f, fillOut[0], 1e-3f)

        // B) Opacity = 0.5, Fill = 1.0:
        //    ColorDodge(0.4, 0.8) = min(1, 0.4 / 0.2) = 1.0
        //    Alpha composite 50%: 0.5 * 1.0 + 0.5 * 0.4 = 0.7000
        val opOut = FloatArray(4)
        CpuBlendEngine.compositePixelRgba(
            mode = LayerBlendMode.COLOR_DODGE,
            cbR = 0.4f, cbG = 0.4f, cbB = 0.4f, ab = 1f,
            csR = 0.8f, csG = 0.8f, csB = 0.8f, rawAs = 1f,
            layerOpacity = 0.5f,
            fillOpacity = 1f,
            outRgba = opOut
        )
        assertEquals(0.7000f, opOut[0], 1e-3f)
        assertTrue("Fill Opacity must diverge from Opacity on Special-8", kotlin.math.abs(fillOut[0] - opOut[0]) > 0.03f)

        // Hard Mix at Fill = 1.0 is strict binary 0/1 threshold; at Fill = 0.5 it is smooth intermediate
        val hardFull = CpuBlendEngine.evalSeparableChannel(LayerBlendMode.HARD_MIX, 0.45f, 0.52f, hardMixFill = 1f)
        val hardHalf = CpuBlendEngine.evalSeparableChannel(LayerBlendMode.HARD_MIX, 0.45f, 0.52f, hardMixFill = 0.5f)
        assertEquals(0f, hardFull, 1e-6f)
        assertTrue("Hard Mix at 50% fill should produce smooth non-binary value, got $hardHalf", hardHalf > 0.05f && hardHalf < 0.95f)
    }

    @Test
    fun `fixed point div255 has zero error across all 65536 byte products`() {
        assertEquals(255, CpuBlendEngine.div255(255 * 255))
        assertEquals(0, CpuBlendEngine.div255(0))
        for (a in 0..255) {
            for (b in 0..255) {
                val t = a * b
                val exact = (t + 127) / 255
                val fast = CpuBlendEngine.div255(t)
                assertEquals("Mismatch for a=$a, b=$b (t=$t)", exact, fast)
            }
        }
    }

    @Test
    fun `iso 32000 knockout group knocks out lower siblings while blending against initial backdrop`() {
        // Initial backdrop: opaque White [1, 1, 1, 1]
        // Sibling 1: 50% Red [1, 0, 0] (shapeCoverage = 1, opacity = 0.5)
        // Sibling 2: 50% Blue [0, 0, 1] (shapeCoverage = 1, opacity = 0.5)
        // Knockout result MUST equal [0.50, 0.50, 1.00, 1.00] (Red is completely knocked out by Blue's full shape coverage)
        val whiteBackdrop = floatArrayOf(1f, 1f, 1f, 1f)
        val knockoutOut = CompositingGroup.evaluateKnockoutStackRgba(
            initialBackdropRgba = whiteBackdrop,
            siblings = listOf(
                CompositingGroup.KnockoutSiblingSample(r = 1f, g = 0f, b = 0f, shapeCoverage = 1f, opacity = 0.5f),
                CompositingGroup.KnockoutSiblingSample(r = 0f, g = 0f, b = 1f, shapeCoverage = 1f, opacity = 0.5f)
            )
        )
        assertEquals(0.50f, knockoutOut[0], 1e-3f)
        assertEquals(0.50f, knockoutOut[1], 1e-3f)
        assertEquals(1.00f, knockoutOut[2], 1e-3f)
        assertEquals(1.00f, knockoutOut[3], 1e-3f)

        // Contrast with non-knockout sequential SrcOver:
        // After 50% Red on White -> [1.0, 0.5, 0.5]
        // After 50% Blue on [1.0, 0.5, 0.5] -> [0.5, 0.25, 0.75]
        val step1 = FloatArray(4)
        CpuBlendEngine.compositePixelRgba(
            mode = LayerBlendMode.NORMAL,
            cbR = 1f, cbG = 1f, cbB = 1f, ab = 1f,
            csR = 1f, csG = 0f, csB = 0f, rawAs = 1f,
            layerOpacity = 0.5f, outRgba = step1
        )
        val step2 = FloatArray(4)
        CpuBlendEngine.compositePixelRgba(
            mode = LayerBlendMode.NORMAL,
            cbR = step1[0], cbG = step1[1], cbB = step1[2], ab = step1[3],
            csR = 0f, csG = 0f, csB = 1f, rawAs = 1f,
            layerOpacity = 0.5f, outRgba = step2
        )
        assertEquals(0.50f, step2[0], 1e-3f)
        assertEquals(0.25f, step2[1], 1e-3f)
        assertEquals(0.75f, step2[2], 1e-3f)
    }

    @Test
    fun `canonical catalog spans all 7 categories and distinguishes Modulate from Multiply`() {
        for (cat in BlendCategory.entries) {
            val modes = BlendModeCatalog.modesInCategory(cat)
            assertTrue("Category $cat must have modes", modes.isNotEmpty())
        }
        // Modulate vs Multiply: semi-transparent red (a=0.5) over transparent backdrop (a=0)
        val mulOut = FloatArray(4)
        val modOut = FloatArray(4)
        CpuBlendEngine.compositePixelRgba(
            mode = LayerBlendMode.MULTIPLY,
            cbR = 0f, cbG = 0f, cbB = 0f, ab = 0f,
            csR = 1f, csG = 0f, csB = 0f, rawAs = 0.5f,
            outRgba = mulOut
        )
        CpuBlendEngine.compositePixelRgba(
            mode = LayerBlendMode.MODULATE,
            cbR = 0f, cbG = 0f, cbB = 0f, ab = 0f,
            csR = 1f, csG = 0f, csB = 0f, rawAs = 0.5f,
            outRgba = modOut
        )
        assertEquals("W3C Multiply preserves source over transparent backdrop", 0.5f, mulOut[3], 1e-4f)
        assertEquals("Porter-Duff Modulate multiplies alphas -> 0", 0.0f, modOut[3], 1e-4f)
    }

    // -------------------------------------------------------------------------
    // 2. GPU Effect-Stack Optimization Engine Verification
    // -------------------------------------------------------------------------

    @Test
    fun `roi calculator performs 3-sigma forward expansion, frustum culling, and reverse backdrop expansion`() {
        val base = Rect(100f, 100f, 300f, 300f)
        val blurFx = FxEffectInstance(
            id = "fx_blur",
            typeId = "gaussian_blur",
            title = "Gaussian Blur",
            category = FxCategory.entries.first(),
            enabled = true,
            intensity = 1f,
            params = mapOf("radius" to 10f)
        )
        val expanded = ROICalculator.computeForwardBounds(base, listOf(blurFx))
        // ceil(3 * 10) = 30px expansion on all sides
        assertEquals(70f, expanded.left, 0.5f)
        assertEquals(70f, expanded.top, 0.5f)
        assertEquals(330f, expanded.right, 0.5f)
        assertEquals(330f, expanded.bottom, 0.5f)

        // Viewport frustum culling
        assertFalse(ROICalculator.isVisibleInViewport(expanded, Rect(500f, 500f, 900f, 900f)))
        assertTrue(ROICalculator.isVisibleInViewport(expanded, Rect(320f, 320f, 900f, 900f)))

        // Reverse ROI with backdrop-sampling glass_morphism expands input ROI beyond output ROI
        val glassFx = FxEffectInstance(
            id = "fx_glass",
            typeId = "glass_morphism",
            title = "Glass Morphism",
            category = FxCategory.entries.first(),
            enabled = true,
            intensity = 1f,
            params = mapOf("blur" to 12f)
        )
        val artboard = Rect(0f, 0f, 1080f, 1080f)
        val reverse = ROICalculator.computeReverseROI(
            forwardBounds = base,
            viewportRect = Rect(120f, 120f, 280f, 280f),
            artboardBounds = artboard,
            effects = listOf(glassFx)
        )
        assertEquals(1, reverse.size)
        assertTrue(reverse[0].isBackdropSampling)
        assertTrue(reverse[0].inputRoi.left < reverse[0].outputRoi.left)
        assertTrue(reverse[0].inputRoi.right > reverse[0].outputRoi.right)
    }

    @Test
    fun `sandwich cache halts TopCache strictly below non-associative or backdrop-sampling upper layer`() {
        val l0 = LayerModel(id = "l0", name = "Bottom", kind = LayerKind.SHAPE, blendMode = LayerBlendMode.NORMAL)
        val l1 = LayerModel(id = "l1", name = "Active", kind = LayerKind.SHAPE, blendMode = LayerBlendMode.NORMAL)
        val l2 = LayerModel(id = "l2", name = "NormalAbove", kind = LayerKind.SHAPE, blendMode = LayerBlendMode.NORMAL)
        val l3 = LayerModel(id = "l3", name = "MultiplyAbove", kind = LayerKind.SHAPE, blendMode = LayerBlendMode.MULTIPLY)
        val l4 = LayerModel(id = "l4", name = "NormalTopmost", kind = LayerKind.SHAPE, blendMode = LayerBlendMode.NORMAL)

        val artboard = ArtboardModel(
            id = "ab1",
            name = "AB1",
            widthPx = 1080,
            heightPx = 1080,
            layers = listOf(l0, l1, l2, l3, l4)
        )
        val plan = SandwichCache.planSandwich(artboard, activeLayerId = "l1")
        assertTrue(plan.canUseSandwich)
        assertEquals(listOf("l0"), plan.bottomLayers.map { it.id })
        assertEquals("l1", plan.activeLayer?.id)
        assertEquals(listOf("l2"), plan.topCacheLayers.map { it.id })
        assertEquals(listOf("l3", "l4"), plan.liveTopLayers.map { it.id })

        // Also test backdrop-sampling glass_morphism layer halts TopCache immediately
        val glassUpper = LayerModel(
            id = "l_glass",
            name = "Glass Card",
            kind = LayerKind.SHAPE,
            blendMode = LayerBlendMode.NORMAL,
            fxStack = listOf(
                FxEffectInstance(id = "g1", typeId = "glass_morphism", title = "Glass", category = FxCategory.entries.first(), enabled = true, intensity = 0.8f)
            )
        )
        val glassPlan = SandwichCache.planSandwich(
            artboard.copy(layers = listOf(l0, l1, glassUpper, l4)),
            activeLayerId = "l1"
        )
        assertTrue(glassPlan.topCacheLayers.isEmpty())
        assertEquals(listOf("l_glass", "l4"), glassPlan.liveTopLayers.map { it.id })
    }

    @Test
    fun `texture pool enforces 64px bucketing, ref-counting, uv scaling, and memory trim purging`() {
        assertEquals(128, TexturePool.bucketDimension(100))
        assertEquals(64, TexturePool.bucketDimension(64))
        assertEquals(192, TexturePool.bucketDimension(129))

        val handle = TexturePool.acquireBucketedHandle(100, 140, Bitmap.Config.ARGB_8888)
        assertEquals(128, handle.bucketWidth)
        assertEquals(192, handle.bucketHeight)
        assertEquals(100f / 128f, handle.uvScaleX, 1e-4f)
        assertEquals(140f / 192f, handle.uvScaleY, 1e-4f)
        assertEquals(1, handle.refCount)

        handle.retain()
        assertEquals(2, handle.refCount)
        handle.release()
        assertEquals(1, handle.refCount)
        assertFalse(handle.isReleased)

        handle.release()
        assertTrue(handle.isReleased)

        // Re-acquiring another size inside the same 128x192 bucket must hit the pool
        val handle2 = TexturePool.acquireBucketedHandle(115, 160, Bitmap.Config.ARGB_8888)
        val stats = TexturePool.getTelemetry()
        assertTrue("Expected at least 1 pool hit, got ${stats.totalHits}", stats.totalHits >= 1L)
        handle2.release()

        // Purging unassigned releases pooled bytes back to 0
        TexturePool.purgeUnassigned()
        assertEquals(0L, TexturePool.getTelemetry().pooledBytes)
    }

    @Test
    fun `effect DAG fuses consecutive point-wise color ops and hits prefix cache on downstream scrub`() {
        val cat = FxCategory.entries.first()
        val fx1 = FxEffectInstance(id = "e1", typeId = "exposure", title = "Exposure", category = cat, enabled = true, intensity = 0.6f)
        val fx2 = FxEffectInstance(id = "e2", typeId = "brightness_contrast", title = "BC", category = cat, enabled = true, intensity = 0.5f)
        val fx3 = FxEffectInstance(id = "e3", typeId = "hue_saturation", title = "HSL", category = cat, enabled = true, intensity = 0.4f)
        val fx4 = FxEffectInstance(id = "e4", typeId = "gaussian_blur", title = "Blur", category = cat, enabled = true, intensity = 1f, params = mapOf("radius" to 24f))
        val fx5 = FxEffectInstance(id = "e5", typeId = "vignette", title = "Vignette", category = cat, enabled = true, intensity = 0.7f)

        val stages = EffectDAG.compileStack(listOf(fx1, fx2, fx3, fx4, fx5))
        assertEquals(3, stages.size)
        assertTrue(stages[0] is CompiledStage.FusedPointWiseStage)
        assertEquals(3, (stages[0] as CompiledStage.FusedPointWiseStage).effects.size)
        assertTrue(stages[1] is CompiledStage.BlurStage)
        assertTrue("r=24px must select Dual Kawase", (stages[1] as CompiledStage.BlurStage).useDualKawase)
        assertTrue(stages[2] is CompiledStage.FusedPointWiseStage)

        // Prefix cache hit test when modifying downstream stage 2
        val key0 = EffectDAG.computeNodeKey(12345L, stages[0], 512, 512, 1f)
        val h0 = TexturePool.acquireBucketedHandle(64, 64)
        EffectDAG.storePrefix(key0, h0)
        h0.release()

        val stagesModified = EffectDAG.compileStack(listOf(fx1, fx2, fx3, fx4, fx5.copy(intensity = 0.25f)))
        val key0After = EffectDAG.computeNodeKey(12345L, stagesModified[0], 512, 512, 1f)
        val cached = EffectDAG.lookupPrefix(key0After)
        assertNotNull("Upstream fused stage key must hit prefix cache when downstream stage changes", cached)
        cached?.release()
    }

    @Test
    fun `graphics backend controller crash latch recovers to safe mode and export always forces 1x scale`() {
        // 1. Simulate crash: initialize sets latch, do NOT call markFirstFrameSucceeded, reset in-memory flag and re-init
        GraphicsBackendController.initialize(context)
        assertTrue(GraphicsBackendController.backendState.value is GraphicsBackendState.Ready)

        // Simulate next process boot with uncleared SharedPreferences crash latch
        GraphicsBackendController.resetForTest()
        GraphicsBackendController.initialize(context)
        assertTrue(
            "Uncleared crash latch must boot directly into FallbackLatched",
            GraphicsBackendController.backendState.value is GraphicsBackendState.FallbackLatched
        )

        // 2. Retry GPU clears latch and recovers to Ready, then markFirstFrameSucceeded disarms latch
        GraphicsBackendController.retryBackend(context)
        assertTrue(GraphicsBackendController.backendState.value is GraphicsBackendState.Ready)
        GraphicsBackendController.markFirstFrameSucceeded()

        // Next boot after first frame succeeded boots cleanly into Ready
        GraphicsBackendController.resetForTest()
        GraphicsBackendController.initialize(context)
        assertTrue(GraphicsBackendController.backendState.value is GraphicsBackendState.Ready)

        // 3. Export ALWAYS forces 1.0f even when user selects Quarter 0.25x preview mode
        GraphicsBackendController.setPreviewQualityMode(PreviewQualityMode.QUARTER)
        assertEquals(0.25f, GraphicsBackendController.resolveEffectiveEffectScale(isExport = false, isInteracting = false, isLowRamMode = false), 1e-4f)
        assertEquals(1.0f, GraphicsBackendController.resolveEffectiveEffectScale(isExport = true, isInteracting = true, isLowRamMode = true), 1e-4f)
    }

    @Test
    fun `analytical rounded rect shadow decreases monotonically from center to far field`() {
        val center = AnalyticalShadowShader.evaluateRoundedRectShadowAlpha(
            px = 100f, py = 100f, left = 50f, top = 50f, right = 150f, bottom = 150f, sigma = 12f, cornerRadius = 16f
        )
        val edge = AnalyticalShadowShader.evaluateRoundedRectShadowAlpha(
            px = 150f, py = 100f, left = 50f, top = 50f, right = 150f, bottom = 150f, sigma = 12f, cornerRadius = 16f
        )
        val far = AnalyticalShadowShader.evaluateRoundedRectShadowAlpha(
            px = 230f, py = 100f, left = 50f, top = 50f, right = 150f, bottom = 150f, sigma = 12f, cornerRadius = 16f
        )
        assertTrue("Center alpha ($center) should be near 1", center > 0.95f)
        assertTrue("Edge alpha ($edge) should be around 0.5", edge in 0.35f..0.65f)
        assertTrue("Far alpha ($far) should decay near 0", far < 0.02f)
        assertTrue(center > edge && edge > far)
    }

    @Test
    fun `dirty tile tracker tracks spatial rectangles and resets cleanly`() {
        val tracker = DirtyTileTracker(widthPx = 1024, heightPx = 1024, tileSizePx = 128)
        assertFalse(tracker.hasDirtyTiles())
        tracker.markDirtyRect(android.graphics.RectF(10f, 10f, 200f, 200f))
        assertTrue(tracker.hasDirtyTiles())
        assertEquals(4, tracker.dirtyTileCount())
        tracker.clear()
        assertFalse(tracker.hasDirtyTiles())
    }

    @Test
    fun `document json codec round-trips fillOpacity and groupCompositing without clobbering legacy fill opacity`() {
        val layer = LayerModel(
            id = "grp_1",
            name = "Knockout Group",
            kind = LayerKind.GROUP,
            opacity = 0.85f,
            fillOpacity = 0.42f,
            blendMode = LayerBlendMode.COLOR_DODGE,
            groupCompositing = GroupCompositingMode.KNOCKOUT,
            fill = FillStyle(opacity = 0.77f),
            transform = TransformState(width = 300f, height = 300f)
        )
        val encoded = DocumentJsonCodec.encodeLayers(listOf(layer))
        val decoded = DocumentJsonCodec.decodeLayers(encoded)
        assertEquals(1, decoded.size)
        val rt = decoded[0]
        assertEquals(0.85f, rt.opacity, 1e-4f)
        assertEquals(0.42f, rt.fillOpacity, 1e-4f)
        assertEquals(0.77f, rt.fill.opacity, 1e-4f)
        assertEquals(LayerBlendMode.COLOR_DODGE, rt.blendMode)
        assertEquals(GroupCompositingMode.KNOCKOUT, rt.groupCompositing)

        // Legacy JSON omitting layerFillOpacity & groupCompositing must decode with safe defaults
        val legacyJson = """[{"id":"old_1","name":"Legacy","kind":"SHAPE","opacity":0.9,"fillOpacity":0.6,"blendMode":"MULTIPLY"}]"""
        val legacyDecoded = DocumentJsonCodec.decodeLayers(legacyJson)
        assertEquals(1, legacyDecoded.size)
        assertEquals(1.0f, legacyDecoded[0].fillOpacity, 1e-4f)
        assertEquals(0.6f, legacyDecoded[0].fill.opacity, 1e-4f)
        assertEquals(GroupCompositingMode.PASS_THROUGH, legacyDecoded[0].groupCompositing)
        assertEquals(LayerBlendMode.MULTIPLY, legacyDecoded[0].blendMode)
    }
}
