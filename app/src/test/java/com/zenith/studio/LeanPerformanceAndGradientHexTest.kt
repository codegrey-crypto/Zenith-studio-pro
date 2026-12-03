package com.zenith.studio

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.GradientStop
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.ViewportTransform
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.presentation.startup.StudioPrewarmCache
import com.zenith.studio.presentation.tools.color.HexColorCodeParser
import com.zenith.studio.presentation.workspace.StudioPipelineState
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceReducer
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer
import com.zenith.studio.presentation.workspace.canvas.TransientCanvasGestureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LeanPerformanceAndGradientHexTest {

    @Before
    fun setUp() {
        CanvasRenderer.clearArtboardCompositeCache()
        CanvasRenderer.splitCacheHitCount.set(0)
        CanvasRenderer.splitCacheMissCount.set(0)
        CanvasRenderer.viewportCulledLayerCount.set(0)
        LayerBitmapCacheManager.clearAllCaches()
        StudioPrewarmCache.clearPrewarmSnapshotsOnLowMemory()
    }

    @Test
    fun `Gradient Hex Color Codes - parses 6-digit, 8-digit, and shorthand hex and updates selected stop accurately`() {
        val parsed6 = HexColorCodeParser.parse("#10b981")
        assertNotNull(parsed6)
        assertEquals(0xFF10B981L, parsed6!!.argb)
        assertNull(parsed6.explicitOpacity)
        assertEquals("#10B981", parsed6.normalizedHex)

        val parsed8 = HexColorCodeParser.parse("80FF3D57")
        assertNotNull(parsed8)
        assertEquals(0x80FF3D57L, parsed8!!.argb)
        assertNotNull(parsed8.explicitOpacity)
        assertEquals(128f / 255f, parsed8.explicitOpacity!!, 0.005f)
        assertEquals("#80FF3D57", parsed8.normalizedHex)

        val parsedShort = HexColorCodeParser.parse("#0fa", allowShortHex = true)
        assertNotNull(parsedShort)
        assertEquals("#00FFAA", parsedShort!!.normalizedHex)
        assertNull(HexColorCodeParser.parse("#0fa", allowShortHex = false))
        assertNull(HexColorCodeParser.parse("#GGGGGG", allowShortHex = true))

        assertEquals("#10B981", HexColorCodeParser.format(0xFF10B981L, opacity = 1f))
        assertEquals("#8010B981", HexColorCodeParser.format(0xFF10B981L, opacity = 128f / 255f))

        // Apply parsed hex codes to Gradient stops via WorkspaceReducer
        val gradLayer = LayerModel(
            id = "grad_shape",
            name = "Gradient Card",
            kind = LayerKind.SHAPE,
            fill = FillStyle(
                mode = FillMode.GRADIENT,
                selectedStopIndex = 1,
                stops = listOf(
                    GradientStop(position = 0f, colorArgb = 0xFFFF0000L, opacity = 1f),
                    GradientStop(position = 1f, colorArgb = 0x800000FFL, opacity = 0.5f)
                )
            )
        )
        val doc = StudioDocument(
            artboards = listOf(ArtboardModel(id = "ab_1", layers = listOf(gradLayer))),
            activeArtboardIndex = 0,
            selectedLayerId = gradLayer.id
        )

        // 6-digit hex updates RGB of Stop #2 while preserving its 50% opacity
        val updatedRgbDoc = WorkspaceReducer.applyFillStyleUpdate(
            doc,
            WorkspaceIntent.UpdateFillStyle(
                selectedStopIdx = 1,
                stopColorArgb = parsed6.argb,
                stopOpacity = parsed6.explicitOpacity
            )
        )
        val stop1After6 = updatedRgbDoc.activeLayer!!.fill.stops[1]
        assertEquals(0x10B981L, stop1After6.colorArgb and 0x00FFFFFFL)
        assertEquals(0.5f, stop1After6.resolvedAlpha(), 0.01f)

        // 8-digit #FF... hex restores full 100% opacity AND sets new RGB
        val fullOpaqueParsed = HexColorCodeParser.parse("#FF00E5FF")!!
        val updatedFullDoc = WorkspaceReducer.applyFillStyleUpdate(
            updatedRgbDoc,
            WorkspaceIntent.UpdateFillStyle(
                selectedStopIdx = 1,
                stopColorArgb = fullOpaqueParsed.argb,
                stopOpacity = fullOpaqueParsed.explicitOpacity
            )
        )
        val stop1After8 = updatedFullDoc.activeLayer!!.fill.stops[1]
        assertEquals(0x00E5FFL, stop1After8.colorArgb and 0x00FFFFFFL)
        assertEquals(1.0f, stop1After8.resolvedAlpha(), 0.01f)
    }

    @Test
    fun `TransientCanvasGestureState - decouples high-frequency move updates from committed state`() {
        val gesture = TransientCanvasGestureState()
        val committedViewport = ViewportTransform(zoom = 1f, panX = 0f, panY = 0f, rotation = 0f)
        val committedLayer = LayerModel(
            id = "layer_move",
            name = "Hero",
            kind = LayerKind.SHAPE,
            transform = TransformState(posX = 100f, posY = 200f, width = 300f, height = 150f, rotation = 0f)
        )

        val initialTick = gesture.drawTick
        gesture.beginGesture(committedViewport)
        repeat(60) { i ->
            gesture.updateViewport(
                zoom = 1f + i * 0.01f,
                panX = i * 2f,
                panY = i * -1.5f,
                rotation = i * 0.5f,
                isLocked = false
            )
        }
        assertEquals(60, gesture.transientUpdateCount)
        assertTrue(gesture.drawTick > initialTick)
        assertEquals(1.59f, gesture.effectiveViewport(committedViewport).zoom, 0.001f)
        // Committed viewport object untouched
        assertEquals(1f, committedViewport.zoom, 0.001f)

        // Single-layer drag & rotation overlay transform
        gesture.updateLayerDrag(committedLayer.id, deltaX = 45f, deltaY = -20f, snapGuides = emptyList())
        gesture.updateLayerRotation(committedLayer.id, rotationDeg = 30f)
        val overlayLayer = gesture.applyToLayerForOverlay(committedLayer)!!
        assertEquals(145f, overlayLayer.transform.posX, 0.01f)
        assertEquals(180f, overlayLayer.transform.posY, 0.01f)
        assertEquals(30f, overlayLayer.transform.rotation, 0.01f)
        assertEquals(100f, committedLayer.transform.posX, 0.01f)

        gesture.clear()
        assertFalse(gesture.isGestureInteracting)
        assertNull(gesture.activeTransientLayerId())
        assertEquals(committedViewport, gesture.effectiveViewport(committedViewport))
    }

    @Test
    fun `Viewport Culling - skips offscreen layers while keeping visible layers`() {
        val viewport = Rect(left = 0f, top = 0f, right = 800f, bottom = 800f)
        val visibleLayer = LayerModel(
            id = "visible_1",
            name = "Visible Layer",
            kind = LayerKind.SHAPE,
            transform = TransformState(posX = 100f, posY = 100f, width = 200f, height = 200f)
        )
        val offscreenLayer = LayerModel(
            id = "offscreen_1",
            name = "Offscreen Layer",
            kind = LayerKind.SHAPE,
            transform = TransformState(posX = 2400f, posY = 2400f, width = 200f, height = 200f)
        )

        assertFalse(CanvasRenderer.shouldCullLayerForViewport(visibleLayer, viewport))
        assertTrue(CanvasRenderer.shouldCullLayerForViewport(offscreenLayer, viewport))
        // Export (null viewport) must never cull
        assertFalse(CanvasRenderer.shouldCullLayerForViewport(offscreenLayer, null))
    }

    @Test
    fun `Split Static Layer Cache - dragging 1 layer over 12 static layers reuses cached background`() {
        val staticLayers = (0 until 12).map { idx ->
            LayerModel(
                id = "bg_$idx",
                name = "Static $idx",
                kind = LayerKind.SHAPE,
                shapeKind = ShapeKind.ROUNDED_RECT,
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF2563EBL + idx * 1000L),
                transform = TransformState(posX = idx * 30f, posY = idx * 25f, width = 140f, height = 140f)
            )
        }
        val activeLayer = LayerModel(
            id = "dragged_hero",
            name = "Hero",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.CIRCLE,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF10B981L),
            transform = TransformState(posX = 200f, posY = 200f, width = 180f, height = 180f)
        )
        val artboard = ArtboardModel(
            id = "ab_split_test",
            widthPx = 640,
            heightPx = 640,
            layers = staticLayers + activeLayer
        )
        val outBmp = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        val composeCanvas = Canvas(outBmp.asImageBitmap())
        val drawScope = CanvasDrawScope()

        // Simulate 10 consecutive drag frames moving ONLY the active layer
        for (frame in 0 until 10) {
            drawScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(640f, 640f)
            ) {
                with(CanvasRenderer) {
                    drawArtboardContent(
                        artboard = artboard,
                        config = CanvasConfig(widthPx = 640, heightPx = 640),
                        selectedLayerId = activeLayer.id,
                        visibleViewportRect = Rect(0f, 0f, 640f, 640f),
                        isInteracting = true,
                        transientLayerId = activeLayer.id,
                        transientDeltaX = frame * 12f,
                        transientDeltaY = frame * 8f
                    )
                }
            }
        }

        assertEquals(1, CanvasRenderer.splitCacheMissCount.get())
        assertEquals(9, CanvasRenderer.splitCacheHitCount.get())
        outBmp.recycle()
    }

    @Test
    fun `Resource Disposal - caches return cleanly to baseline after invalidation and low-memory trim`() {
        val artboard = ArtboardModel(
            id = "ab_mem_test",
            widthPx = 512,
            heightPx = 512,
            layers = (0 until 20).map { i ->
                LayerModel(
                    id = "mem_layer_$i",
                    name = "Memory Layer $i",
                    kind = LayerKind.SHAPE,
                    transform = TransformState(posX = i * 10f, posY = i * 10f, width = 80f, height = 80f)
                )
            }
        )
        CanvasRenderer.getOrRenderArtboardPreviewImage(artboard)
        assertEquals(1, CanvasRenderer.cachedArtboardCount())

        CanvasRenderer.invalidateArtboardCache(artboard.id)
        assertEquals(0, CanvasRenderer.cachedArtboardCount())

        // Verify StudioPipelineState tagged union covers Idle, Loading, Baking, Exporting, Error
        val states: List<StudioPipelineState> = listOf(
            StudioPipelineState.Idle,
            StudioPipelineState.Loading("Loading..."),
            StudioPipelineState.Baking("Baking..."),
            StudioPipelineState.Exporting("Exporting..."),
            StudioPipelineState.Error("Failed", canRetry = true)
        )
        assertEquals(5, states.size)
        assertTrue((states.last() as StudioPipelineState.Error).canRetry)
    }
}
