package com.zenith.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.LiveCompoundGroupConfig
import com.zenith.studio.data.models.LiveCompoundOp
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.InspectorViewState
import com.zenith.studio.presentation.workspace.ShapeBuilderToolState
import com.zenith.studio.presentation.workspace.ShapeBuilderWorkflowMode
import com.zenith.studio.presentation.workspace.StudioTool
import com.zenith.studio.presentation.workspace.WorkspaceBrushAndBooleanDelegate
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceIntentDelegate
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShapeBuilderAcceptanceTest {

    private fun makeRect(
        id: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        color: Long = 0xFF10B981L,
        parentGroupId: String? = null
    ) = LayerModel(
        id = id,
        name = id,
        kind = LayerKind.SHAPE,
        shapeKind = ShapeKind.RECTANGLE,
        shapeId = "smart_rectangle",
        cornerRadius = 0f,
        parentGroupId = parentGroupId,
        fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = color, opacity = 1f),
        transform = TransformState(posX = x, posY = y, width = w, height = h)
    )

    private fun makeWorkspaceState(layers: List<LayerModel>, selectedId: String? = layers.lastOrNull()?.id): WorkspaceUiState {
        val doc = StudioDocument(
            artboards = listOf(
                ArtboardModel(
                    id = "ab_1",
                    name = "Main",
                    widthPx = 600,
                    heightPx = 600,
                    layers = layers
                )
            ),
            selectedLayerId = selectedId
        )
        return WorkspaceUiState(document = doc)
    }

    private fun dispatch(
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        intent: WorkspaceIntent,
        undoHistory: ArrayDeque<StudioDocument> = ArrayDeque(),
        redoHistory: ArrayDeque<StudioDocument> = ArrayDeque()
    ) {
        WorkspaceIntentDelegate.handleWorkspaceToolIntent(
            intent = intent,
            stateFlow = stateFlow,
            undoStack = undoHistory,
            redoStack = redoHistory,
            commitDoc = { nextDoc, recordUndo ->
                if (recordUndo) {
                    undoHistory.addLast(stateFlow.value.document)
                    redoHistory.clear()
                }
                stateFlow.update {
                    it.copy(
                        document = nextDoc,
                        canUndo = undoHistory.isNotEmpty(),
                        canRedo = redoHistory.isNotEmpty()
                    )
                }
            },
            onExport = {}
        )
    }

    private fun renderPathToBitmap(path: Path, width: Int = 520, height: Int = 520): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        canvas.drawPath(path, paint)
        return bmp
    }

    private fun countOpaquePixels(bmp: Bitmap): Int {
        var count = 0
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        for (px in pixels) {
            if (Color.alpha(px) > 128) count++
        }
        return count
    }

    private fun pixelMatchRatio(a: Bitmap, b: Bitmap): Float {
        assertEquals(a.width, b.width)
        assertEquals(a.height, b.height)
        val pa = IntArray(a.width * a.height)
        val pb = IntArray(b.width * b.height)
        a.getPixels(pa, 0, a.width, 0, 0, a.width, a.height)
        b.getPixels(pb, 0, b.width, 0, 0, b.width, b.height)
        var unionCount = 0
        var matchCount = 0
        for (i in pa.indices) {
            val oa = Color.alpha(pa[i]) > 128
            val ob = Color.alpha(pb[i]) > 128
            if (oa || ob) {
                unionCount++
                if (oa == ob) matchCount++
            }
        }
        return if (unionCount == 0) 1f else matchCount.toFloat() / unionCount.toFloat()
    }

    @Test
    fun panelLifecycle_opensEmptyStateEvenOverHub_andClosesCleanly() {
        val initial = makeWorkspaceState(emptyList(), null).copy(
            inspectorViewState = InspectorViewState.Hub(page = 0)
        )
        val flow = MutableStateFlow(initial)

        // 1. Clicking left-sidebar Shape Builder icon on empty canvas MUST open panel (never silent no-op!)
        dispatch(flow, WorkspaceIntent.SelectTool(StudioTool.SHAPE_BUILDER))
        assertEquals(StudioTool.SHAPE_BUILDER, flow.value.activeTool)
        assertEquals(BottomInspectorSheet.SHAPE_BUILDER_SHEET, flow.value.activeBottomSheet)
        assertEquals(InspectorViewState.Collapsed, flow.value.inspectorViewState)
        assertEquals(ShapeBuilderToolState.EmptySelection("NeedTwoShapes"), flow.value.deriveShapeBuilderToolState())

        // 2. Adding 2 shapes from empty state keeps Shape Builder active and transitions to RegionBuilder
        dispatch(flow, WorkspaceIntent.AddShapeLayer(ShapeKind.RECTANGLE))
        dispatch(flow, WorkspaceIntent.AddShapeLayer(ShapeKind.RECTANGLE))
        assertEquals(StudioTool.SHAPE_BUILDER, flow.value.activeTool)
        assertEquals(BottomInspectorSheet.SHAPE_BUILDER_SHEET, flow.value.activeBottomSheet)
        assertTrue(flow.value.deriveShapeBuilderToolState() is ShapeBuilderToolState.RegionBuilder)

        // 3. Tapping Shape Builder sidebar icon again cleanly exits to Select tool
        dispatch(flow, WorkspaceIntent.SelectTool(StudioTool.SHAPE_BUILDER))
        assertEquals(StudioTool.SELECT, flow.value.activeTool)
        assertEquals(BottomInspectorSheet.NONE, flow.value.activeBottomSheet)
        assertEquals(ShapeBuilderToolState.Inactive, flow.value.deriveShapeBuilderToolState())

        // 4. Re-open, pop out to floating window, then click Close (×) -> exits cleanly
        dispatch(flow, WorkspaceIntent.SelectTool(StudioTool.SHAPE_BUILDER))
        dispatch(flow, WorkspaceIntent.SetShapeBuilderFloating(true))
        assertTrue(flow.value.isShapeBuilderFloating)
        dispatch(flow, WorkspaceIntent.CloseShapeBuilderTool)
        assertEquals(StudioTool.SELECT, flow.value.activeTool)
        assertEquals(BottomInspectorSheet.NONE, flow.value.activeBottomSheet)
        assertFalse(flow.value.isShapeBuilderFloating)
        assertEquals(ShapeBuilderToolState.Inactive, flow.value.deriveShapeBuilderToolState())
    }

    @Test
    fun regionBuilder_planarSubdivision_roundCornersMerge_selectiveSubtract_bulkSubtract_andUndo() {
        val rectA = makeRect("rect_a", 100f, 100f, 200f, 200f, 0xFF10B981L)
        val rectB = makeRect("rect_b", 200f, 150f, 200f, 200f, 0xFF00E5FFL)

        // 1. Planar face arrangement must extract 3 distinct atomic faces: A\B, A∩B, B\A
        val faces = PlanarShapeBuilderEngine.computePlanarFaces(listOf(rectA, rectB))
        assertEquals("2 overlapping rectangles must yield exactly 3 atomic faces", 3, faces.size)

        val undoStack = ArrayDeque<StudioDocument>()
        val flow = MutableStateFlow(makeWorkspaceState(listOf(rectA, rectB), rectB.id))
        dispatch(flow, WorkspaceIntent.SelectTool(StudioTool.SHAPE_BUILDER), undoStack)
        dispatch(flow, WorkspaceIntent.SetShapeBuilderRoundCornersMode(true), undoStack)
        dispatch(flow, WorkspaceIntent.SetShapeBuilderFilletRadius(20f), undoStack)

        // 2. Swipe across A\B (140, 160) -> A∩B (250, 220) in + Merge mode with Round Corners 20px
        dispatch(
            flow,
            WorkspaceIntent.UpdateShapeBuilderSwipe(
                points = listOf(Vec2(140f, 160f), Vec2(250f, 220f)),
                commitSwipe = true
            ),
            undoStack
        )
        // Must stay inside Shape Builder (never forced to PEN) and leave untouched sibling B\A intact!
        assertEquals(StudioTool.SHAPE_BUILDER, flow.value.activeTool)
        assertEquals(BottomInspectorSheet.SHAPE_BUILDER_SHEET, flow.value.activeBottomSheet)
        assertEquals("Merging 2 of 3 faces must produce 2 layers (merged + untouched sibling)", 2, flow.value.document.activeArtboard.layers.size)
        val mergedLayer = flow.value.document.activeArtboard.layers.firstOrNull { it.name == "Merged Region" }
        assertNotNull("Merged Region layer must exist", mergedLayer)
        val hasCurvedHandles = mergedLayer!!.bezierNodes.any {
            hypot(it.controlOut.x - it.point.x, it.controlOut.y - it.point.y) > 1.5f
        }
        assertTrue("Region Builder Round Corners (20px) must produce curved Bezier fillet handles", hasCurvedHandles)

        // 3. Switch to - Subtract and tap untouched sibling B\A at (350, 280) -> deletes ONLY B\A!
        dispatch(flow, WorkspaceIntent.UpdateShapeBuilderMode(isSubtract = true), undoStack)
        dispatch(
            flow,
            WorkspaceIntent.UpdateShapeBuilderSwipe(
                points = listOf(Vec2(350f, 280f)),
                commitSwipe = true
            ),
            undoStack
        )
        assertEquals("Subtracting sibling B\\A must keep Merged Region intact", 1, flow.value.document.activeArtboard.layers.size)
        assertEquals(StudioTool.SHAPE_BUILDER, flow.value.activeTool)

        // 4. Undo twice back to original 2 shapes; even if PEN_STUDIO had been opened, reconciliation clears it
        flow.update {
            it.copy(
                activeTool = StudioTool.PEN,
                activeBottomSheet = BottomInspectorSheet.PEN_STUDIO,
                inspectorViewState = InspectorViewState.Panel(BottomInspectorSheet.PEN_STUDIO)
            )
        }
        dispatch(flow, WorkspaceIntent.Undo, undoStack)
        dispatch(flow, WorkspaceIntent.Undo, undoStack)
        assertEquals(2, flow.value.document.activeArtboard.layers.size)
        assertNotEquals(StudioTool.PEN, flow.value.activeTool)
        assertNotEquals(BottomInspectorSheet.PEN_STUDIO, flow.value.activeBottomSheet)
        assertEquals(InspectorViewState.Collapsed, flow.value.inspectorViewState)

        // 5. Bulk Subtract (BottomShape - UpperShape) must NEVER wipe canvas blank
        dispatch(flow, WorkspaceIntent.SelectTool(StudioTool.SHAPE_BUILDER), undoStack)
        dispatch(flow, WorkspaceIntent.SetShapeBuilderRoundCornersMode(false), undoStack)
        dispatch(
            flow,
            WorkspaceIntent.ExecuteShapeBuilderBoolean(
                layerIds = listOf(rectA.id, rectB.id),
                isSubtract = true
            ),
            undoStack
        )
        val bulkLayers = flow.value.document.activeArtboard.layers
        assertEquals("Bulk Subtract must emit 1 subtracted shape layer", 1, bulkLayers.size)
        val subBmp = renderPathToBitmap(PlanarShapeBuilderEngine.buildWorldAndroidPath(bulkLayers.first()))
        assertTrue("Subtracted region (A \\ B) inside A-only (140, 140) must be opaque", Color.alpha(subBmp.getPixel(140, 140)) > 200)
        assertTrue("Overlap area (250, 220) must be cut out (transparent)", Color.alpha(subBmp.getPixel(250, 220)) < 20)
        assertTrue("B-only area (350, 280) must be transparent", Color.alpha(subBmp.getPixel(350, 280)) < 20)
    }

    @Test
    fun liveKnockoutMultiChild_roundsAllConvexConcaveAndEdgeExitCorners_andSupportsAllFourOps() {
        val groupId = "live_grp_multi"
        // Base 300x300 at (100, 100) -> spans [100..400] x [100..400]
        val base = makeRect("base", 100f, 100f, 300f, 300f, 0xFF10B981L, groupId)
        // Cutout 1: bites right edge [300..440] x [180..320]
        val cut1 = makeRect("cut1", 300f, 180f, 140f, 140f, 0xFF00E5FFL, groupId)
        // Cutout 2: overlapping duplicate of cutout 1 biting right edge higher [280..440] x [140..250]
        val cut2 = makeRect("cut2", 280f, 140f, 160f, 110f, 0xFF00E5FFL, groupId)
        // Cutout 3: interior hole centered at [160..230] x [210..280]
        val cut3 = makeRect("cut3", 160f, 210f, 70f, 70f, 0xFF00E5FFL, groupId)

        val children = listOf(base, cut1, cut2, cut3)
        val group = LayerModel(
            id = groupId,
            name = "Live Knockout Group",
            kind = LayerKind.GROUP,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF10B981L),
            liveCompoundGroup = LiveCompoundGroupConfig(
                enabled = true,
                operation = LiveCompoundOp.SUBTRACT,
                filletEnabled = true,
                filletRadiusPx = 40f,
                editChildrenMode = true
            ),
            transform = TransformState(100f, 100f, 340f, 300f)
        )

        // 1. Verify raw boolean + exact cyclic corner fillet counts BOTH convex & concave corners
        val rawBool = PlanarShapeBuilderEngine.evaluateBooleanOperation(children, LiveCompoundOp.SUBTRACT)
        val filletResult = PlanarShapeBuilderEngine.applyPostBooleanCornerFillet(rawBool, 40f)
        assertTrue("Must fillet outer convex & edge-exit corners (>= 4)", filletResult.convexFilletedCount >= 4)
        assertTrue("Must fillet inner concave notch corners (>= 2)", filletResult.concaveFilletedCount >= 2)

        // 2. Render Live Knockout Subtract + 40px Fillet and verify pixel geometry:
        val subPath = PlanarShapeBuilderEngine.evaluateLiveCompoundPath(group, children)
        val subBmp = renderPathToBitmap(subPath)

        // Outer top-left sharp corner (100,100) must be rounded off -> pixel at (102, 102) MUST be transparent!
        assertTrue("Outer top-left corner must be filleted (102,102 transparent)", Color.alpha(subBmp.getPixel(102, 102)) < 20)
        // Perimeter edge-exit corner where cut2 exits right edge at (400, 140):
        // With 40px fillet, sharp 90° tip at (398, 138) MUST be smoothly rounded away (transparent)!
        assertTrue(
            "Perimeter edge-exit corner at (400,140) must be rounded, NOT sharp 90° (398,138 transparent)",
            Color.alpha(subBmp.getPixel(398, 138)) < 20
        )
        // Perimeter edge-exit corner where cut1 exits right edge at (400, 320):
        // With 40px fillet, sharp 90° tip at (398, 322) MUST be smoothly rounded away (transparent)!
        assertTrue(
            "Perimeter edge-exit corner at (400,320) must be rounded, NOT sharp 90° (398,322 transparent)",
            Color.alpha(subBmp.getPixel(398, 322)) < 20
        )
        // Body interior must remain opaque
        assertTrue("Solid body interior (140, 160) must be opaque", Color.alpha(subBmp.getPixel(140, 160)) > 200)
        // Cutout notch and interior hole must be hollow (transparent)
        assertTrue("Overlapping edge cutout interior (350, 220) must be cut out", Color.alpha(subBmp.getPixel(350, 220)) < 20)
        assertTrue("Interior hole center (195, 245) must be hollow", Color.alpha(subBmp.getPixel(195, 245)) < 20)

        // 3. Verify all 4 LiveCompoundOp modes produce valid, non-empty, distinct results
        val opPixelCounts = mutableMapOf<LiveCompoundOp, Int>()
        for (op in LiveCompoundOp.entries) {
            val opGroup = group.copy(liveCompoundGroup = group.liveCompoundGroup.copy(operation = op, filletRadiusPx = 28f))
            val opPath = PlanarShapeBuilderEngine.evaluateLiveCompoundPath(opGroup, children)
            val bounds = RectF()
            opPath.computeBounds(bounds, true)
            assertFalse("Operation $op must produce non-empty path", opPath.isEmpty)
            assertTrue("Operation $op bounds must be valid", bounds.width() > 30f && bounds.height() > 30f)
            opPixelCounts[op] = countOpaquePixels(renderPathToBitmap(opPath))
        }
        assertTrue("UNION area must exceed SUBTRACT area", opPixelCounts[LiveCompoundOp.UNION]!! > opPixelCounts[LiveCompoundOp.SUBTRACT]!!)
        assertTrue("SUBTRACT area must exceed INTERSECT area", opPixelCounts[LiveCompoundOp.SUBTRACT]!! > opPixelCounts[LiveCompoundOp.INTERSECT]!!)
        assertNotEquals("EXCLUDE area must differ from UNION", opPixelCounts[LiveCompoundOp.EXCLUDE], opPixelCounts[LiveCompoundOp.UNION])
    }

    @Test
    fun editGroupMerge_andBakeToStaticPath_preserveExactFilletedLiveKnockoutGeometry() {
        val groupId = "live_grp_merge"
        val base = makeRect("base", 100f, 100f, 300f, 300f, 0xFF7E57C2L, groupId)
        val cut1 = makeRect("cut1", 300f, 180f, 140f, 140f, 0xFF00E5FFL, groupId)
        val cut2 = makeRect("cut2", 160f, 200f, 80f, 80f, 0xFF00E5FFL, groupId)
        val liveGroup = LayerModel(
            id = groupId,
            name = "Live Knockout Group",
            kind = LayerKind.GROUP,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF7E57C2L),
            liveCompoundGroup = LiveCompoundGroupConfig(
                enabled = true,
                operation = LiveCompoundOp.SUBTRACT,
                filletEnabled = true,
                filletRadiusPx = 36f,
                editChildrenMode = true
            ),
            transform = TransformState(100f, 100f, 340f, 300f)
        )

        // Render live compound silhouette BEFORE merging
        val livePath = PlanarShapeBuilderEngine.evaluateLiveCompoundPath(liveGroup, listOf(base, cut1, cut2))
        val liveBmp = renderPathToBitmap(livePath)

        // Dispatch EDIT GROUP -> Merge Group (`WorkspaceIntent.MergeLayerDown(liveGroup.id)`)
        val flow = MutableStateFlow(makeWorkspaceState(listOf(liveGroup, base, cut1, cut2), liveGroup.id))
        dispatch(flow, WorkspaceIntent.MergeLayerDown(liveGroup.id))

        val postMergeLayers = flow.value.document.activeArtboard.layers
        assertEquals("Merge Group must collapse LiveCompoundGroup + children into 1 layer", 1, postMergeLayers.size)
        val mergedLayer = postMergeLayers.first()
        assertEquals("Merged LiveCompoundGroup must become an editable BEZIER vector layer", LayerKind.BEZIER, mergedLayer.kind)
        assertEquals("Merged layer must preserve fill color", 0xFF7E57C2L, mergedLayer.fill.solidColorArgb)

        val mergedPath = PlanarShapeBuilderEngine.buildWorldAndroidPath(mergedLayer)
        val mergedBmp = renderPathToBitmap(mergedPath)
        val match = pixelMatchRatio(liveBmp, mergedBmp)
        assertTrue(
            "EDIT GROUP -> Merge Group must be pixel-identical to Live Compound Group (got match=$match)",
            match > 0.995f
        )

        // Verify BakeLiveCompoundGroupToStaticPath matches identically as well
        val flow2 = MutableStateFlow(makeWorkspaceState(listOf(liveGroup, base, cut1, cut2), liveGroup.id))
        dispatch(flow2, WorkspaceIntent.BakeLiveCompoundGroupToStaticPath)
        val bakedLayer = flow2.value.document.activeArtboard.layers.single()
        val bakedBmp = renderPathToBitmap(PlanarShapeBuilderEngine.buildWorldAndroidPath(bakedLayer))
        val bakeMatch = pixelMatchRatio(liveBmp, bakedBmp)
        assertTrue(
            "Bake to Static Path must be pixel-identical to Live Compound Group (got match=$bakeMatch)",
            bakeMatch > 0.995f
        )
    }
}
