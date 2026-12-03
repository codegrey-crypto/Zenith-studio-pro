package com.zenith.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.LiveCompoundGroupConfig
import com.zenith.studio.data.models.LiveCompoundOp
import com.zenith.studio.data.models.RasterBrushStroke
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.ThreeDBevelStyle
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.data.models.ThreeDMode
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine
import com.zenith.studio.domain.rendering.AirbrushProfile
import com.zenith.studio.domain.rendering.AssetResolutionState
import com.zenith.studio.domain.rendering.BitmapBoundsGuard
import com.zenith.studio.domain.rendering.RasterTileBrushEngine
import com.zenith.studio.domain.rendering.SelectiveMaskEngine
import com.zenith.studio.domain.three3d.Layer3DGeometryEngine
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.StudioTool
import com.zenith.studio.presentation.workspace.WorkspaceBrushAndBooleanDelegate
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.canvas.TransientCanvasGestureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ZenithEngineUpgradeAcceptanceTest {

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        AssetImportEngine.initializeMediaBlobStore(appContext)
        AssetImportEngine.clearAllInMemoryCachesAndMaps()
        Layer3DGeometryEngine.clearCache()
        RasterTileBrushEngine.clearAllCaches()
    }

    // ------------------------------------------------------------------------
    // PHASE 1: Full-Res Merge Pipeline & Crash-Proof Bounds Guard
    // ------------------------------------------------------------------------

    @Test
    fun phase1_bitmapBoundsGuard_clampsNegativeAndOutOfRangeCropsSafely() {
        val clamped = BitmapBoundsGuard.safeSubBitmapRect(
            srcWidth = 200,
            srcHeight = 150,
            x = -40,
            y = -15,
            width = 900,
            height = 700
        )
        assertEquals(0, clamped.x)
        assertEquals(0, clamped.y)
        assertEquals(200, clamped.width)
        assertEquals(150, clamped.height)

        val src = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.MAGENTA)
        val cropped = BitmapBoundsGuard.safeCreateSubBitmap(src, 100, 60, 500, 500)
        assertTrue(cropped.width in 1..20)
        assertTrue(cropped.height in 1..20)
        src.recycle()
        cropped.recycle()
    }

    @Test
    fun phase1_mergedSelfContainedAsset_neverTriggersFalseMissingSource() {
        val bmp = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.CYAN)
        }
        val pair = AssetImportEngine.persistFullResMergedAssetPair(appContext, "merged_test", bmp)

        val mergedLayer = LayerModel(
            id = "merged_layer_1",
            name = "Merged Layer",
            kind = LayerKind.IMAGE,
            imageUri = pair.previewProxyUri,
            originalSourceUri = pair.originalSourceUri,
            isSelfContainedFullRes = true,
            transform = TransformState(0f, 0f, 160f, 120f)
        )
        val resolution = AssetImportEngine.resolveLayerAssetState(appContext, mergedLayer)
        assertTrue(
            "Self-contained merged layer must resolve to FullResAvailable, got $resolution",
            resolution is AssetResolutionState.FullResAvailable
        )
        bmp.recycle()
    }

    // ------------------------------------------------------------------------
    // PHASE 2: ibisPaint-Class Airbrush Falloff LUTs & Non-Destructive Eraser
    // ------------------------------------------------------------------------

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun phase2_airbrushLuts_arePrebakedSmoothMonotonicAndSupport1000px() {
        for (profile in AirbrushProfile.entries) {
            val lut = RasterTileBrushEngine.getOrCreateRadialStampLut(profile, hardness = 0.2f)
            assertEquals(256, lut.width)
            assertEquals(256, lut.height)
            val centerAlpha = Color.alpha(lut.getPixel(128, 128))
            val midAlpha = Color.alpha(lut.getPixel(192, 128))
            val edgeAlpha = Color.alpha(lut.getPixel(255, 128))
            assertTrue("Center alpha should be high for $profile", centerAlpha >= 220)
            assertTrue("Mid alpha should decay smoothly for $profile (center=$centerAlpha, mid=$midAlpha)", centerAlpha >= midAlpha)
            assertEquals("Outer edge alpha should reach 0 for $profile", 0, edgeAlpha)
        }

        // Verify 1000px stroke renders cleanly without OOM or clamping down to 200px
        val hugeStroke = RasterBrushStroke(
            id = "huge_airbrush",
            brushPresetId = 32,
            strokeWidth = 1000f,
            hardness = 0.1f,
            opacity = 0.6f,
            flow = 0.5f,
            colorArgb = 0xFF00E676,
            isEraser = false,
            points = listOf(Vec2(100f, 100f), Vec2(220f, 140f))
        )
        val target = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(target)
        RasterTileBrushEngine.drawStrokeOntoCanvas(canvas, hugeStroke, scale = 1f)
        assertTrue("1000px airbrush stroke should deposit visible alpha", Color.alpha(target.getPixel(150, 120)) > 0)
        target.recycle()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun phase2_nonDestructiveEraserMask_punchesTransparentHoleWithZeroWhiteStreaks() {
        val eraserStroke = RasterBrushStroke(
            id = "erase_1",
            brushPresetId = 43,
            strokeWidth = 40f,
            hardness = 1f,
            opacity = 1f,
            colorArgb = 0xFFFFFFFF,
            isEraser = true,
            points = listOf(Vec2(50f, 50f), Vec2(100f, 50f))
        )
        val maskBmp = RasterTileBrushEngine.getOrRenderLayerEraserAlphaMask(
            layerId = "shape_erase_test",
            artboardWidth = 150,
            artboardHeight = 100,
            eraserStrokes = listOf(eraserStroke),
            activeScratchpadEraserStroke = null
        )
        assertNotNull(maskBmp)
        // Eraser mask uses DST_IN: untouched areas stay opaque (255), erased center becomes transparent (0)
        assertEquals(255, Color.alpha(maskBmp!!.getPixel(10, 10)))
        assertEquals(0, Color.alpha(maskBmp.getPixel(75, 50)))
    }

    // ------------------------------------------------------------------------
    // PHASE 3: Selective Region ("Pop-Out") Clipping Mask Formula & Cache
    // ------------------------------------------------------------------------

    @Test
    fun phase3_selectivePopOutFormula_andBaseSilhouetteCacheHashStability() {
        // alpha_final = alpha_upper * lerp(1.0, alpha_lowerMask, regionMask)
        assertEquals(1.0f, SelectiveMaskEngine.computeSelectivePopOutAlpha(1.0f, 0.0f, 0.0f), 0.001f)
        assertEquals(0.0f, SelectiveMaskEngine.computeSelectivePopOutAlpha(1.0f, 0.0f, 1.0f), 0.001f)
        assertEquals(0.5f, SelectiveMaskEngine.computeSelectivePopOutAlpha(1.0f, 0.0f, 0.5f), 0.001f)
        assertEquals(0.4f, SelectiveMaskEngine.computeSelectivePopOutAlpha(0.8f, 0.5f, 1.0f), 0.001f)
        assertEquals(0.8f, SelectiveMaskEngine.computeSelectivePopOutAlpha(0.8f, 0.5f, 0.0f), 0.001f)

        val base = LayerModel(
            id = "base_circle",
            name = "Circle",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.CIRCLE,
            transform = TransformState(100f, 100f, 300f, 300f)
        )
        val hashA = SelectiveMaskEngine.computeBaseLayerGeometryHash(base, 512, 512)
        val hashB = SelectiveMaskEngine.computeBaseLayerGeometryHash(base.copy(), 512, 512)
        val hashMoved = SelectiveMaskEngine.computeBaseLayerGeometryHash(
            base.copy(transform = base.transform.copy(posX = 180f)),
            512,
            512
        )
        assertEquals("Unchanged base mask must produce identical geometry hash", hashA, hashB)
        assertNotEquals("Moving base mask must invalidate geometry hash", hashA, hashMoved)
    }

    // ------------------------------------------------------------------------
    // PHASE 4: Live Transient Scrubber State & Frame/Shadow Guardrails
    // ------------------------------------------------------------------------

    @Test
    fun phase4_transientGestureState_updatesLiveBorderThreeDAndFilletImmediately() {
        val bsItem = BorderShadowItem(id = "bs_1", strokeWidth = 4f, shadowRadius = 10f)
        val layer = LayerModel(
            id = "layer_live",
            name = "Card",
            kind = LayerKind.GROUP,
            borderShadows = listOf(bsItem),
            threeD = ThreeDExtrusionState(enabled = true, extrusionDepth = 20f),
            liveCompoundGroup = LiveCompoundGroupConfig(enabled = true, filletEnabled = true, filletRadiusPx = 20f)
        )
        val transient = TransientCanvasGestureState()

        transient.updateLiveBorderShadow(layer.id, bsItem.copy(shadowRadius = 48f))
        val withLiveShadow = transient.applyToLayerForOverlay(layer)!!
        assertEquals(48f, withLiveShadow.borderShadows.first().shadowRadius, 0.01f)

        transient.updateLiveThreeD(layer.id, layer.threeD.copy(extrusionDepth = 115f))
        val withLive3D = transient.applyToLayerForOverlay(layer)!!
        assertEquals(115f, withLive3D.threeD.extrusionDepth, 0.01f)

        transient.updateLiveFilletRadius(layer.id, 72f)
        val withLiveFillet = transient.applyToLayerForOverlay(layer)!!
        assertEquals(72f, withLiveFillet.liveCompoundGroup.filletRadiusPx, 0.01f)

        transient.clear()
        val afterClear = transient.applyToLayerForOverlay(layer)!!
        assertEquals(10f, afterClear.borderShadows.first().shadowRadius, 0.01f)
        assertEquals(20f, afterClear.threeD.extrusionDepth, 0.01f)
    }

    @Test
    fun phase4_frameShadowSubTabs_hasNoEmptyLiveHandlersAndHasPinnedDeleteButton() {
        val file = resolveSourceFile("app/src/main/java/com/zenith/studio/presentation/tools/inspector/FrameShadowSubTabs.kt")
        val text = file.readText()
        assertFalse("FrameShadowSubTabs must not contain empty onLiveChange = {} stubs", text.contains("onLiveChange = {}"))
        assertTrue("FrameShadowSubTabs must include pinned shadow_delete_btn testTag", text.contains("shadow_delete_btn"))
    }

    // ------------------------------------------------------------------------
    // PHASE 5: True Geometric 3D Engine & Deleted Legacy 2.5D Slice Loops
    // ------------------------------------------------------------------------

    @Test
    fun phase5_layer3DGeometryEngine_buildsTrueMeshesForAllModesAndShadows() {
        val path = Path().apply { addRect(20f, 20f, 140f, 120f, Path.Direction.CW) }
        val bounds = RectF(20f, 20f, 140f, 120f)
        val contours = Layer3DGeometryEngine.extractContoursFromPath(path)
        assertTrue("Should extract closed contour from rectangle path", contours.isNotEmpty())

        val plane = Layer3DGeometryEngine.buildMeshForMode(contours, bounds, ThreeDExtrusionState(enabled = true, mode = ThreeDMode.PLANE))
        val extrude = Layer3DGeometryEngine.buildMeshForMode(
            contours, bounds,
            ThreeDExtrusionState(enabled = true, mode = ThreeDMode.EXTRUDE, extrusionDepth = 45f, bevelStyle = ThreeDBevelStyle.ROUND, bevelWidth = 6f, bevelHeight = 6f)
        )
        val inflate = Layer3DGeometryEngine.buildMeshForMode(
            contours, bounds,
            ThreeDExtrusionState(enabled = true, mode = ThreeDMode.INFLATE, extrusionDepth = 40f, inflateVolume = 0.8f, inflateBothSides = true)
        )
        val revolve = Layer3DGeometryEngine.buildMeshForMode(
            contours, bounds,
            ThreeDExtrusionState(enabled = true, mode = ThreeDMode.REVOLVE, revolveAngleDeg = 360f)
        )

        assertTrue("Plane mesh must have triangles", plane.triangleCount > 0)
        assertTrue("Extrude mesh must have front, bevel, side, and back triangles", extrude.triangleCount > plane.triangleCount)
        assertTrue("Inflate mesh must have subdivided pillow triangles", inflate.triangleCount > 100)
        assertTrue("Revolve mesh must have lathe triangles", revolve.triangleCount > 100)

        // Inflate SDF pillow monotonicity check
        val h0 = Layer3DGeometryEngine.computeInflatePillowHeight(0f, 1f)
        val hMid = Layer3DGeometryEngine.computeInflatePillowHeight(0.5f, 1f)
        val hCenter = Layer3DGeometryEngine.computeInflatePillowHeight(1f, 1f)
        assertEquals(0f, h0, 0.001f)
        assertTrue(hMid > h0 && hCenter > hMid)

        // Auto-expanded shadow padding grows with shadow distance & expansion
        val padSmall = Layer3DGeometryEngine.computeShadowCanvasPadding(
            ThreeDExtrusionState(enabled = true, shadowsEnabled = false), 120f, 100f
        )
        val padShadow = Layer3DGeometryEngine.computeShadowCanvasPadding(
            ThreeDExtrusionState(enabled = true, shadowsEnabled = true, shadowDistancePx = 50f, shadowBoundsExpansion = 1.8f), 120f, 100f
        )
        assertTrue("Shadow bounds padding must auto-expand when cast shadows are enabled", padShadow > padSmall)

        // Full rasterization test
        val rendered = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "test_3d_rect",
            path = path,
            bounds = bounds,
            state = ThreeDExtrusionState(enabled = true, mode = ThreeDMode.EXTRUDE, rotateX = 20f, rotateY = -25f, extrusionDepth = 36f),
            frontColorArgb = Color.rgb(16, 185, 129),
            renderScale = 1f
        )
        assertNotNull("Layer3DGeometryEngine should render a valid bitmap", rendered)
        assertTrue(rendered!!.bitmap.width > 120)
        assertTrue(rendered.bitmap.height > 100)
    }

    @Test
    fun phase5_legacy25DSliceStackingLoops_areDeletedFromPrimitiveDrawer() {
        val file = resolveSourceFile("app/src/main/java/com/zenith/studio/presentation/workspace/canvas/CanvasLayerPrimitiveDrawer.kt")
        val text = file.readText()
        assertFalse("Legacy render3DExtrusionPass must be deleted", text.contains("render3DExtrusionPass("))
        assertFalse("Legacy 2.5D slice-stacking loop 'for (s in steps downTo 1)' must be deleted", text.contains("for (s in steps downTo 1)"))
    }

    // ------------------------------------------------------------------------
    // PHASE 6: Planar Shape Builder, Clamped Post-Boolean Fillet & Undo Sync
    // ------------------------------------------------------------------------

    @Test
    fun phase6_clampedPostBooleanFillet_roundsBothConvexOuterAndConcaveInnerCorners() {
        // Classic L-shaped polygon (simulating a rectangle with top-right rectangular cutout):
        // Has 5 convex outer 90-degree corners + 1 concave inner 270-degree notch corner!
        val lShape = listOf(
            Vec2(0f, 0f),
            Vec2(120f, 0f),
            Vec2(120f, 80f),   // <-- concave inner cutout corner!
            Vec2(200f, 80f),
            Vec2(200f, 200f),
            Vec2(0f, 200f)
        )
        val result = PlanarShapeBuilderEngine.applyPostBooleanCornerFilletToContours(
            contours = listOf(lShape),
            radiusPx = 30f
        )
        assertEquals("Should fillet all 5 convex outer corners", 5, result.convexFilletedCount)
        assertEquals("Should fillet the 1 concave inner cutout corner", 1, result.concaveFilletedCount)
        assertTrue("Filleted Bezier nodes should be emitted for tangent arcs", result.nodes.size >= 12)

        // Extreme radius (200px) must clamp cleanly without NaN or bounds explosion
        val extreme = PlanarShapeBuilderEngine.applyPostBooleanCornerFilletToContours(
            contours = listOf(lShape),
            radiusPx = 200f
        )
        assertTrue(extreme.nodes.all { it.point.x.isFinite() && it.point.y.isFinite() })
        assertTrue("Extreme fillet must clamp within original bounding box", extreme.bounds.width() <= 201f && extreme.bounds.height() <= 201f)
    }

    @Test
    fun phase6_undoReconciliation_neverLeavesZombiePenStudioOnSmartShapeLayer() {
        val smartRect = LayerModel(
            id = "rect_1",
            name = "Smart Rectangle",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.RECTANGLE,
            shapeId = "smart_rectangle",
            transform = TransformState(50f, 50f, 200f, 150f)
        )
        val restoredDoc = StudioDocument(
            artboards = listOf(ArtboardModel(id = "ab1", name = "Main", widthPx = 1080, heightPx = 1350, layers = listOf(smartRect))),
            selectedLayerId = smartRect.id
        )
        val stalePenUiState = WorkspaceUiState(
            document = restoredDoc,
            activeTool = StudioTool.PEN,
            activeBottomSheet = BottomInspectorSheet.PEN_STUDIO
        )
        val reconciled = WorkspaceBrushAndBooleanDelegate.reconcileActiveToolAndSheetAfterDocumentRestore(
            state = stalePenUiState,
            restoredDoc = restoredDoc
        )
        assertNotEquals("Undo to SHAPE layer must never leave PEN tool active", StudioTool.PEN, reconciled.activeTool)
        assertNotEquals("Undo to SHAPE layer must never leave zombie PEN_STUDIO open", BottomInspectorSheet.PEN_STUDIO, reconciled.activeBottomSheet)
    }

    @Test
    fun phase6_liveCompoundGroup_evaluatesSubtractWithFillet() {
        val base = LayerModel(
            id = "base_rect",
            name = "Base",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.RECTANGLE,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF10B981),
            transform = TransformState(0f, 0f, 200f, 200f)
        )
        val cutout = LayerModel(
            id = "cutout_rect",
            name = "Cutout",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.RECTANGLE,
            transform = TransformState(120f, -20f, 100f, 100f)
        )
        val group = LayerModel(
            id = "live_grp_1",
            name = "Live Knockout Group",
            kind = LayerKind.GROUP,
            liveCompoundGroup = LiveCompoundGroupConfig(
                enabled = true,
                operation = LiveCompoundOp.SUBTRACT,
                filletEnabled = true,
                filletRadiusPx = 28f,
                editChildrenMode = true
            )
        )
        val livePath = PlanarShapeBuilderEngine.evaluateLiveCompoundPath(group, listOf(base, cutout))
        val bounds = RectF()
        livePath.computeBounds(bounds, true)
        assertFalse("Evaluated LiveCompoundGroup path must not be empty", livePath.isEmpty)
        assertTrue("Evaluated LiveCompoundGroup bounds must be valid", bounds.width() > 50f && bounds.height() > 50f)
    }

    private fun resolveSourceFile(relativeFromRepoRoot: String): File {
        val candidates = listOf(
            File(relativeFromRepoRoot),
            File("../$relativeFromRepoRoot"),
            File(relativeFromRepoRoot.removePrefix("app/"))
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate source file: $relativeFromRepoRoot (cwd=${File(".").absolutePath})")
    }
}
