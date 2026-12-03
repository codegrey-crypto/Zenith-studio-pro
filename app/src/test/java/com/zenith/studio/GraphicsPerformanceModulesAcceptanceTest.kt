package com.zenith.studio

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.GradientStop
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.effects.packs.SharedEffectRenderEngine
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceIntentDelegate
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GraphicsPerformanceModulesAcceptanceTest {

    @Before
    fun setUp() {
        LayerBitmapCacheManager.clearAllCaches()
        LayerBitmapCacheManager.resetDiagnosticsCounters()
        AssetImportEngine.updateCanvasInteractionState(
            isUserDragging = false,
            isScaling = false,
            isScrubbingSlider = false,
            selectedLayerIds = emptySet()
        )
    }

    @Test
    fun `Module 1 - Import generates 3 pyramidal proxy tiers and swaps Tier 3 during gesture drag`() {
        val highResBmp = Bitmap.createBitmap(2048, 1536, Bitmap.Config.ARGB_8888)
        highResBmp.eraseColor(Color.rgb(42, 168, 240))

        val stableUri = AssetImportEngine.persistBitmapAndReturnStableUri(
            context = null,
            keyHint = "pyramidal_test_asset_${System.nanoTime()}",
            bitmap = highResBmp
        )

        val tier1 = AssetImportEngine.getCachedBitmapForTier(
            uriString = stableUri,
            tier = AssetImportEngine.ProxyTier.TIER_1_ORIGINAL
        )
        val tier2 = AssetImportEngine.getCachedBitmapForTier(
            uriString = stableUri,
            tier = AssetImportEngine.ProxyTier.TIER_2_WORKING
        )
        val tier3 = AssetImportEngine.getCachedBitmapForTier(
            uriString = stableUri,
            tier = AssetImportEngine.ProxyTier.TIER_3_GESTURE
        )

        assertNotNull("Tier 1 (Original 1.0x) must be cached", tier1)
        assertNotNull("Tier 2 (Working 0.5x) must be cached", tier2)
        assertNotNull("Tier 3 (Gesture 0.25x) must be cached", tier3)

        assertEquals(2048, tier1!!.width)
        assertEquals(1536, tier1.height)
        assertTrue("Tier 2 max dimension must be <= 1024px", maxOf(tier2!!.width, tier2.height) <= 1024)
        assertEquals(1024, tier2.width)
        assertTrue("Tier 3 max dimension must be <= 512px", maxOf(tier3!!.width, tier3.height) <= 512)
        assertEquals(512, tier3.width)

        // When user starts dragging, layer renderer must bind Tier 3 (0.25x)
        AssetImportEngine.updateCanvasInteractionState(
            isUserDragging = true,
            isScaling = false,
            isScrubbingSlider = false,
            selectedLayerIds = setOf("layer_hero")
        )
        assertEquals(
            AssetImportEngine.ProxyTier.TIER_3_GESTURE,
            AssetImportEngine.resolveTargetProxyTier(layerId = "layer_hero", preferHdOriginal = true)
        )

        // When pointerUp + 150ms debounce completes, selected layer binds Tier 1 (1.0x) and unselected binds Tier 2 (0.5x)
        AssetImportEngine.updateCanvasInteractionState(
            isUserDragging = false,
            isScaling = false,
            isScrubbingSlider = false,
            selectedLayerIds = setOf("layer_hero")
        )
        assertEquals(
            AssetImportEngine.ProxyTier.TIER_1_ORIGINAL,
            AssetImportEngine.resolveTargetProxyTier(layerId = "layer_hero", preferHdOriginal = true)
        )
        assertEquals(
            AssetImportEngine.ProxyTier.TIER_2_WORKING,
            AssetImportEngine.resolveTargetProxyTier(layerId = "unselected_layer", preferHdOriginal = false)
        )
    }

    @Test
    fun `Module 2 - Stacking 3 heavy effects caches intermediate RenderNode stages and skips shader eval on pos or opacity change`() {
        val gradientFlowFx = SharedEffectRenderEngine.createDefaultEffectInstance("gradient_flow")
        val glowFx = SharedEffectRenderEngine.createDefaultEffectInstance("outer_glow")
        val distortFx = SharedEffectRenderEngine.createDefaultEffectInstance("distort_ripple")

        val baseLayer = LayerModel(
            id = "stacked_fx_layer",
            name = "Stacked FX Hero",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.ROUNDED_RECT,
            opacity = 1.0f,
            fill = FillStyle(
                mode = FillMode.GRADIENT,
                stops = listOf(
                    GradientStop(0f, 0xFF00E5FFL),
                    GradientStop(1f, 0xFFFF4081L)
                )
            ),
            transform = TransformState(posX = 120f, posY = 140f, width = 320f, height = 240f),
            fxStack = listOf(gradientFlowFx, glowFx, distortFx)
        )

        val targetBmp = Bitmap.createBitmap(800, 800, Bitmap.Config.ARGB_8888)
        val composeCanvas = Canvas(targetBmp.asImageBitmap())
        val drawScope = CanvasDrawScope()

        fun renderLayerOnce(layer: LayerModel, isInteracting: Boolean = false) {
            val bounds = Rect(
                layer.transform.posX,
                layer.transform.posY,
                layer.transform.posX + layer.transform.width,
                layer.transform.posY + layer.transform.height
            )
            val shapePath = BezierUtils.buildLayerShapePath(layer, bounds)
            drawScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(800f, 800f)
            ) {
                with(CanvasRenderer) {
                    val ab = ArtboardModel(
                        id = "ab_test",
                        name = "Test Artboard",
                        widthPx = 800,
                        heightPx = 800,
                        layers = listOf(layer)
                    )
                    drawArtboardForExport(
                        artboard = ab,
                        config = com.zenith.studio.data.models.CanvasConfig(widthPx = 800, heightPx = 800),
                        transparentBackground = true
                    )
                }
            }
        }

        LayerBitmapCacheManager.resetDiagnosticsCounters()
        // 1. Initial render of 3 stacked effects evaluates all 3 stages
        renderLayerOnce(baseLayer, isInteracting = false)
        val initialEvals = LayerBitmapCacheManager.getShaderEffectEvalCount()
        assertEquals("Initial render should evaluate all 3 effects", 3, initialEvals)

        // 2. Dirty-Flag Invalidation check: change ONLY position (posX, posY) and opacity
        LayerBitmapCacheManager.resetDiagnosticsCounters()
        val movedAndTranslucentLayer = baseLayer.copy(
            opacity = 0.65f,
            transform = baseLayer.transform.copy(posX = 220f, posY = 260f)
        )
        renderLayerOnce(movedAndTranslucentLayer, isInteracting = false)
        assertEquals(
            "Changing only layer position and opacity must reuse cached effect texture with 0 shader evaluations",
            0,
            LayerBitmapCacheManager.getShaderEffectEvalCount()
        )
        assertTrue(
            "Dirty-flag cache reuse count must increment when only position/opacity changes",
            LayerBitmapCacheManager.getDirtyFlagCacheReuseCount() >= 1
        )

        // 3. Intermediate stage VRAM cache check: modify ONLY the 3rd effect's parameter
        LayerBitmapCacheManager.resetDiagnosticsCounters()
        val modifiedThirdFx = distortFx.withParam("amount", 42f)
        val layerWithUpdated3rdFx = movedAndTranslucentLayer.copy(
            fxStack = listOf(gradientFlowFx, glowFx, modifiedThirdFx)
        )
        renderLayerOnce(layerWithUpdated3rdFx, isInteracting = false)
        assertTrue(
            "Intermediate stage cache must hit for prefix [Effect 0, Effect 1]",
            LayerBitmapCacheManager.getIntermediateStageCacheHitCount() >= 1
        )
        assertEquals(
            "Only the dirty 3rd effect should be re-evaluated when Effect #2 parameter changes",
            1,
            LayerBitmapCacheManager.getShaderEffectEvalCount()
        )
    }

    @Test
    fun `Module 3 - Async Layer Rasterization flattens stacked effect layer off main thread and swaps atomically`() = runBlocking {
        val gradientFlowFx = SharedEffectRenderEngine.createDefaultEffectInstance("gradient_flow")
        val glowFx = SharedEffectRenderEngine.createDefaultEffectInstance("outer_glow")
        val stackedLayer = LayerModel(
            id = "layer_to_rasterize",
            name = "Gradient Flow Shape",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.HEXAGON,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF7C4DFFL),
            transform = TransformState(posX = 100f, posY = 100f, width = 260f, height = 260f),
            fxStack = listOf(gradientFlowFx, glowFx)
        )
        val artboard = ArtboardModel(
            id = "ab_raster",
            name = "Main Artboard",
            widthPx = 800,
            heightPx = 800,
            layers = listOf(stackedLayer)
        )
        val initialDoc = StudioDocument(
            artboards = listOf(artboard),
            activeArtboardIndex = 0,
            selectedLayerId = stackedLayer.id
        )
        val stateFlow = MutableStateFlow(WorkspaceUiState(document = initialDoc))
        val undoStack = ArrayDeque<StudioDocument>()
        val redoStack = ArrayDeque<StudioDocument>()

        val beforeCount = WorkspaceIntentDelegate.getCompletedAsyncRasterizeCount()
        WorkspaceIntentDelegate.handleWorkspaceToolIntent(
            intent = WorkspaceIntent.RasterizeLayerById(stackedLayer.id),
            stateFlow = stateFlow,
            undoStack = undoStack,
            redoStack = redoStack,
            commitDoc = { nextDoc, _ ->
                stateFlow.value = stateFlow.value.copy(document = nextDoc)
            },
            onExport = {}
        )

        // Await background rasterization coroutine completion
        WorkspaceIntentDelegate.awaitPendingRasterizations()

        assertTrue(
            "Async background rasterization counter must increment",
            WorkspaceIntentDelegate.getCompletedAsyncRasterizeCount() > beforeCount
        )
        val resultingLayers = stateFlow.value.document.activeArtboard.layers
        assertEquals(1, resultingLayers.size)
        val flattened = resultingLayers.first()
        assertEquals("Flattened layer must be swapped to LayerKind.IMAGE", LayerKind.IMAGE, flattened.kind)
        assertTrue("Flattened layer must have a valid persisted imageUri", !flattened.imageUri.isNullOrBlank())
        assertEquals("Gradient Flow Shape (Raster)", flattened.name)
        assertEquals(false, stateFlow.value.isRasterizingLayer)
    }
}
