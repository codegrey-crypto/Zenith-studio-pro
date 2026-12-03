package com.zenith.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.ImageQualityMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.LiveCompoundGroupConfig
import com.zenith.studio.data.models.LiveCompoundOp
import com.zenith.studio.data.models.PopOutMaskConfig
import com.zenith.studio.data.models.PopOutMaskEdges
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.ViewportTransform
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.domain.geometry.MoveInputView
import com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine
import com.zenith.studio.domain.geometry.TransformOperationsEngine
import com.zenith.studio.domain.geometry.TransformSubMode
import com.zenith.studio.domain.rendering.AssetResolutionState
import com.zenith.studio.domain.rendering.PopOutMaskEngine
import com.zenith.studio.presentation.workspace.WorkspaceReducer
import com.zenith.studio.presentation.workspace.canvas.TransientCanvasGestureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PerformanceAndTransformUpgradeAcceptanceTest {

    @Before
    fun setUp() {
        PopOutMaskEngine.clearAllCaches()
        PlanarShapeBuilderEngine.clearCaches()
        AssetImportEngine.clearAllInMemoryCachesAndMaps()
    }

    @Test
    fun liveCompoundGroup_hashKeyedCacheHitsOnRepeatedFrames_andInvalidatesOnChildEdit() {
        val childA = LayerModel(
            id = "shape_a",
            name = "Rect A",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.RECTANGLE,
            parentGroupId = "grp_1",
            transform = TransformState(posX = 100f, posY = 100f, width = 200f, height = 200f)
        )
        val childB = LayerModel(
            id = "shape_b",
            name = "Rect B",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.CIRCLE,
            parentGroupId = "grp_1",
            transform = TransformState(posX = 200f, posY = 150f, width = 180f, height = 180f)
        )
        val group = LayerModel(
            id = "grp_1",
            name = "Union Group",
            kind = LayerKind.GROUP,
            liveCompoundGroup = LiveCompoundGroupConfig(
                enabled = true,
                operation = LiveCompoundOp.UNION,
                filletEnabled = true,
                filletRadiusPx = 12f
            )
        )

        val first = PlanarShapeBuilderEngine.evaluateLiveCompoundCached(group, listOf(childA, childB))
        assertFalse(first.isEmpty)
        assertEquals(1, PlanarShapeBuilderEngine.liveCompoundEvalCount.get())
        assertEquals(0, PlanarShapeBuilderEngine.liveCompoundCacheHitCount.get())

        // Simulate 10 pan/zoom/unrelated frames with identical geometry -> zero recomputations
        repeat(10) {
            val hit = PlanarShapeBuilderEngine.evaluateLiveCompoundCached(group, listOf(childA, childB))
            assertEquals(first.signature, hit.signature)
            assertEquals(first.bounds, hit.bounds)
        }
        assertEquals(1, PlanarShapeBuilderEngine.liveCompoundEvalCount.get())
        assertEquals(10, PlanarShapeBuilderEngine.liveCompoundCacheHitCount.get())

        // Mutating child position invalidates cache cleanly
        val movedB = childB.copy(transform = childB.transform.copy(posX = 240f))
        val second = PlanarShapeBuilderEngine.evaluateLiveCompoundCached(group, listOf(childA, movedB))
        assertFalse(second.isEmpty)
        assertEquals(2, PlanarShapeBuilderEngine.liveCompoundEvalCount.get())
    }

    @Test
    fun popOutMaskEngine_stabilizesPreviewResolutionAcrossIdleAndDrag_zeroCacheThrash() {
        val baseLayer = LayerModel(
            id = "base_circle",
            name = "Base Circle",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.CIRCLE,
            transform = TransformState(posX = 100f, posY = 100f, width = 400f, height = 400f)
        )
        val config = PopOutMaskConfig(
            enabled = true,
            targetMaskLayerId = baseLayer.id,
            edges = PopOutMaskEdges(top = false, right = true, bottom = true, left = true),
            featherPx = 4f,
            edgeOffsetPx = 0f
        )
        val outBmp = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(outBmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED }

        val renderBase: (Canvas, android.graphics.Matrix) -> Unit = { c, m ->
            c.save()
            c.concat(m)
            c.drawCircle(300f, 300f, 200f, paint)
            c.restore()
        }

        // Frame 1: idle renderScale = 1.0f
        PopOutMaskEngine.applyPopOutMaskToCanvas(
            nativeCanvas = outCanvas,
            baseLayer = baseLayer,
            config = config,
            abW = 600f,
            abH = 600f,
            renderScale = 1.0f,
            isExport = false,
            isHardwareShaderEnabled = false,
            renderBaseIntoCanvas = renderBase
        )
        // Frame 2: drag splitScale = 0.71f (previously caused cache miss on every drag start/end!)
        PopOutMaskEngine.applyPopOutMaskToCanvas(
            nativeCanvas = outCanvas,
            baseLayer = baseLayer,
            config = config,
            abW = 600f,
            abH = 600f,
            renderScale = 0.71f,
            isExport = false,
            isHardwareShaderEnabled = false,
            renderBaseIntoCanvas = renderBase
        )
        // Frame 3: zoom/idle renderScale = 1.25f
        PopOutMaskEngine.applyPopOutMaskToCanvas(
            nativeCanvas = outCanvas,
            baseLayer = baseLayer,
            config = config,
            abW = 600f,
            abH = 600f,
            renderScale = 1.25f,
            isExport = false,
            isHardwareShaderEnabled = false,
            renderBaseIntoCanvas = renderBase
        )

        assertEquals(1, PopOutMaskEngine.baseProfileRasterizationCount.get())
        assertEquals(1, PopOutMaskEngine.effectiveMaskEvalCount.get())

        // Verify export still honors high-resolution export scaling (not capped to preview 512px)
        val exportMatrices = PopOutMaskEngine.computeLocalObbMatrices(
            baseLayer = baseLayer,
            renderScale = 3.0f,
            isExport = true
        )
        assertTrue(exportMatrices.maskWidth > 512)
        outBmp.recycle()
    }

    @Test
    fun mergedLayerDualTierProxy_keepsFullResOnDisk_evictsHdRam_andServes64pxThumbnail() {
        val fullRes = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        fullRes.eraseColor(Color.BLUE)

        val pair = AssetImportEngine.persistFullResMergedAssetPair(
            context = null,
            keyHint = "test_merged_asset",
            fullResBitmap = fullRes
        )

        // Full-res master must NOT be pinned in hdFocusedBitmapCache once saved on disk
        assertFalse(AssetImportEngine.isInHdFocusedMemoryCache(pair.originalSourceUri))
        assertFalse(AssetImportEngine.isInHdFocusedMemoryCache(pair.previewProxyUri))

        // 64x64 thumbnail must be strictly <= 64px in both dimensions
        val thumb = AssetImportEngine.getThumbnailBitmap(pair.previewProxyUri)
        assertNotNull(thumb)
        assertTrue(thumb!!.width <= 64 && thumb.height <= 64)

        // Merged layer defaults to AUTO_LOW_PROXY yet resolves FullResAvailable from disk for 4x export
        val mergedLayer = LayerModel(
            id = "merged_1",
            name = "Merged",
            kind = LayerKind.IMAGE,
            imageUri = pair.previewProxyUri,
            originalSourceUri = pair.originalSourceUri,
            qualityMode = ImageQualityMode.AUTO_LOW_PROXY,
            isSelfContainedFullRes = true
        )
        val state = AssetImportEngine.resolveLayerAssetState(context = null, layer = mergedLayer)
        assertTrue(state is AssetResolutionState.FullResAvailable)
        val fullState = state as AssetResolutionState.FullResAvailable
        assertEquals(1600, fullState.widthPx)
        assertEquals(1200, fullState.heightPx)

        // Selecting an AUTO_LOW_PROXY layer must NOT promote it to HD in RAM
        AssetImportEngine.syncActiveArtboardImageQualityModes(
            layers = listOf(mergedLayer),
            selectedLayerIds = setOf(mergedLayer.id)
        )
        assertFalse(AssetImportEngine.isInHdFocusedMemoryCache(pair.previewProxyUri))
        fullRes.recycle()
    }

    @Test
    fun transientCanvasGestureState_colorTickIsIsolatedFromPanZoomAndLayerDrag() {
        val gesture = TransientCanvasGestureState()
        val initialColorTick = gesture.colorTick
        val initialDrawTick = gesture.drawTick

        gesture.beginGesture(ViewportTransform())
        gesture.updateViewport(zoom = 2.0f, panX = 120f, panY = -40f, rotation = 5f, isLocked = false)
        gesture.updateLayerDrag("layer_1", 25f, -15f)
        gesture.updateLayerRotation("layer_1", 30f)
        gesture.clear()

        assertTrue(gesture.drawTick > initialDrawTick)
        assertEquals("Pan/zoom/drag must never bump colorTick", initialColorTick, gesture.colorTick)

        gesture.updateInspectorFillColor("layer_1", 0xFFFF00FFL, fillOpacity = 0.8f)
        assertEquals(initialColorTick + 1, gesture.colorTick)

        gesture.clear()
        assertEquals(initialColorTick + 2, gesture.colorTick)
    }

    @Test
    fun transformOperationsEngineAndReducer_stretchWidthHeightFull_andCustomNudgeSteps() {
        val start = TransformState(
            posX = 120f,
            posY = 240f,
            width = 300f,
            height = 180f,
            rotation = 15f,
            scaleX = 1.2f,
            scaleY = 0.9f
        )

        val stretchedW = TransformOperationsEngine.stretchWidthToCanvas(start, artboardWidthPx = 1080f)
        assertEquals(0f, stretchedW.posX, 0.001f)
        assertEquals(1080f, stretchedW.width, 0.001f)
        assertEquals(240f, stretchedW.posY, 0.001f)
        assertEquals(180f, stretchedW.height, 0.001f)
        assertEquals(15f, stretchedW.rotation, 0.001f)

        val stretchedH = TransformOperationsEngine.stretchHeightToCanvas(start, artboardHeightPx = 1350f)
        assertEquals(0f, stretchedH.posY, 0.001f)
        assertEquals(1350f, stretchedH.height, 0.001f)
        assertEquals(120f, stretchedH.posX, 0.001f)
        assertEquals(300f, stretchedH.width, 0.001f)
        assertEquals(15f, stretchedH.rotation, 0.001f)

        val stretchedFull = TransformOperationsEngine.stretchFullToCanvas(start, 1080f, 1350f)
        assertEquals(0f, stretchedFull.posX, 0.001f)
        assertEquals(0f, stretchedFull.posY, 0.001f)
        assertEquals(1080f, stretchedFull.width, 0.001f)
        assertEquals(1350f, stretchedFull.height, 0.001f)

        val nudged = TransformOperationsEngine.nudgeTransform(start, dx = 5f, dy = -2.5f)
        assertEquals(125f, nudged.posX, 0.001f)
        assertEquals(237.5f, nudged.posY, 0.001f)

        // Custom step parsing & clamping
        assertEquals(12.5f, TransformOperationsEngine.parseCustomNudgeStep("12.5px", 1f), 0.001f)
        assertEquals(0.5f, TransformOperationsEngine.parseCustomNudgeStep("0.1", 1f), 0.001f)
        assertEquals(500f, TransformOperationsEngine.parseCustomNudgeStep("9999", 1f), 0.001f)
        assertEquals(2f, TransformOperationsEngine.parseCustomNudgeStep("abc", fallback = 2f), 0.001f)

        // Tagged union TransformSubMode state integrity
        val moveMode = TransformSubMode.Move(inputView = MoveInputView.NUDGE, nudgeStepPx = 5f, customStepDraft = "16")
        assertEquals(MoveInputView.NUDGE, moveMode.inputView)
        assertEquals(5f, moveMode.nudgeStepPx, 0.001f)

        // WorkspaceReducer integration for Stretch W & Stretch H
        val layer = LayerModel(
            id = "l1",
            name = "Card",
            kind = LayerKind.SHAPE,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF00E676L),
            transform = start
        )
        val doc = StudioDocument(
            artboards = listOf(ArtboardModel(id = "ab1", widthPx = 1080, heightPx = 1350, layers = listOf(layer))),
            selectedLayerId = "l1"
        )
        val docW = WorkspaceReducer.stretchLayerWidthToCanvas(doc)
        val tW = docW.activeLayer!!.transform
        assertEquals(0f, tW.posX, 0.001f)
        assertEquals(1080f, tW.width, 0.001f)
        assertEquals(240f, tW.posY, 0.001f)
        assertEquals(180f, tW.height, 0.001f)

        val docH = WorkspaceReducer.stretchLayerHeightToCanvas(doc)
        val tH = docH.activeLayer!!.transform
        assertEquals(0f, tH.posY, 0.001f)
        assertEquals(1350f, tH.height, 0.001f)
        assertEquals(120f, tH.posX, 0.001f)
        assertEquals(300f, tH.width, 0.001f)
    }
}
