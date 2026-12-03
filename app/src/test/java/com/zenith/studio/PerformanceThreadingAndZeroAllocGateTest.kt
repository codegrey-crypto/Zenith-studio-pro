package com.zenith.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.domain.geometry.HitTestUtils
import com.zenith.studio.domain.rendering.ExportFormat
import com.zenith.studio.domain.rendering.ExportManager
import com.zenith.studio.domain.rendering.ExportPipelineState
import com.zenith.studio.engine.EngineScratchPools
import com.zenith.studio.engine.StudioWorkerCoordinator
import com.zenith.studio.presentation.tools.inspector.TransformModularPanel
import com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState
import com.zenith.studio.presentation.workspace.canvas.TransientCanvasGestureState
import com.zenith.studio.presentation.workspace.components.ExportProjectDialog
import com.zenith.studio.text3d.Font3DExtruder
import com.zenith.studio.text3d.Point2D
import com.zenithstudio.guidelines.RulerGuidelineManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Session 4 Runtime & Threading Performance Verification Gate Suite:
 * - Gate 1: Zero 60Hz tree re-renders of outer shell, toolbar, and layer list during active drag/scrub.
 * - Gate 2: Preallocated scratch pools reused with zero buffer reallocations & exact math parity.
 * - Gate 3: Main-thread responsiveness (<100ms Cancel button) & deterministic superseding cancellation.
 * - Gate 4: Native Web Worker Transferable ArrayBuffers & zero-allocation JS WebGL hot loop checks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PerformanceThreadingAndZeroAllocGateTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun gate1_zero60HzOuterShellToolbarAndLayerListReRendersDuringTransientDragAndScrub() {
        val outerShellCount = AtomicInteger(0)
        val toolbarCount = AtomicInteger(0)
        val layerListCount = AtomicInteger(0)

        val transient = TransientCanvasGestureState()
        val sampleLayer = LayerModel(
            id = "hero_layer",
            name = "Hero Vector",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.ROUNDED_RECT,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF00E676L),
            transform = TransformState(posX = 100f, posY = 200f, width = 300f, height = 250f)
        )
        val layers = listOf(sampleLayer)

        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalTransientGestureState provides transient) {
                    // Outer Editor Shell (MUST have 0 recompositions during transient gesture)
                    SideEffect { outerShellCount.incrementAndGet() }
                    Column(modifier = Modifier.testTag("outer_editor_shell")) {
                        // Top Toolbar (MUST have 0 recompositions)
                        Row(modifier = Modifier.testTag("editor_toolbar")) {
                            SideEffect { toolbarCount.incrementAndGet() }
                            Text("Zenith Toolbar")
                        }
                        // Layer List (MUST have 0 recompositions)
                        Column(modifier = Modifier.testTag("editor_layer_list")) {
                            SideEffect { layerListCount.incrementAndGet() }
                            layers.forEach { l -> Text(l.name) }
                        }
                        // Inspector containing isolated leaf coordinate pills
                        TransformModularPanel(
                            activeLayer = sampleLayer,
                            initialSubTab = "move",
                            onIntent = {},
                            artboardWidthPx = 1080,
                            artboardHeightPx = 1350
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val baselineOuter = outerShellCount.get()
        val baselineToolbar = toolbarCount.get()
        val baselineLayerList = layerListCount.get()

        // Simulate 120 frames (2 full seconds at 60Hz) of continuous drag + slider + color + FX scrubs
        composeRule.runOnIdle {
            for (frame in 1..120) {
                val dx = frame * 1.5f
                val dy = frame * 0.5f
                transient.updateLayerDrag(sampleLayer.id, dx, dy)
                transient.updateInspectorOpacity(sampleLayer.id, opacity = (frame / 120f).coerceIn(0.1f, 1f))
                transient.updateInspectorFillColor(sampleLayer.id, colorArgb = 0xFF000000L or (frame * 0x010101L))
                transient.updateInspectorFxIntensity(sampleLayer.id, effectId = "fx_blur", intensity = frame / 120f)
            }
        }
        composeRule.waitForIdle()

        // Outer shell, toolbar, and layer list MUST perform strictly 0 re-renders during active gesture
        assertEquals("Outer editor shell must NOT recompose during 60Hz drag/scrub", baselineOuter, outerShellCount.get())
        assertEquals("Toolbar must NOT recompose during 60Hz drag/scrub", baselineToolbar, toolbarCount.get())
        assertEquals("Layer list must NOT recompose during 60Hz drag/scrub", baselineLayerList, layerListCount.get())

        // Meanwhile, the isolated leaf coordinate readout pill reflects the final live dragged X (100 + 180 = 280px)
        composeRule.onNodeWithTag("transform_coord_x_pill")
            .assertIsDisplayed()
            .assertTextContains("280px")
    }

    @Test
    fun gate2_preallocatedScratchPools_reusedIdentityAndMathParityAcross10kIterations() {
        val scratch = EngineScratchPools.current()
        val initialCandX = scratch.candX
        val initialHandleXY = scratch.handlePointsXY
        val initialBezierBounds = scratch.bezierBounds

        val sibling = LayerModel(
            id = "sib_1",
            name = "Sibling",
            kind = LayerKind.SHAPE,
            transform = TransformState(posX = 400f, posY = 300f, width = 200f, height = 200f)
        )
        val siblings = listOf(sibling)

        val bezierNodes = listOf(
            BezierNode(
                id = "bn_1",
                point = Vec2(0f, 0f),
                controlIn = Vec2(0f, 0f),
                controlOut = Vec2(80f, -60f)
            ),
            BezierNode(
                id = "bn_2",
                point = Vec2(200f, 100f),
                controlIn = Vec2(140f, 180f),
                controlOut = Vec2(200f, 100f)
            )
        )

        // Verify parity against legacy methods first
        val (legacyPos, legacyGuides) = RulerGuidelineManager.computeRelativeObjectSnap(
            rawPosX = 396f,
            rawPosY = 297f,
            layerWidth = 100f,
            layerHeight = 100f,
            movingLayerId = "active_1",
            otherLayers = siblings,
            artboardWidth = 1080,
            artboardHeight = 1350,
            inverseZoomScale = 1f
        )
        val pooledSnap = RulerGuidelineManager.computeRelativeObjectSnapInto(
            rawPosX = 396f,
            rawPosY = 297f,
            layerWidth = 100f,
            layerHeight = 100f,
            movingLayerId = "active_1",
            otherLayers = siblings,
            artboardWidth = 1080,
            artboardHeight = 1350,
            inverseZoomScale = 1f
        )
        assertEquals(legacyPos.x, pooledSnap.snappedX, 0.001f)
        assertEquals(legacyPos.y, pooledSnap.snappedY, 0.001f)
        assertEquals(legacyGuides.any { it.isVertical }, pooledSnap.didSnapX)
        assertEquals(legacyGuides.any { !it.isVertical }, pooledSnap.didSnapY)

        val legacyHandles = HitTestUtils.getSelectionHandlePoints(100f, 200f, 300f, 400f)
        HitTestUtils.fillSelectionHandlePointsInto(100f, 200f, 300f, 400f, initialHandleXY)
        for (i in 0 until 8) {
            assertEquals(legacyHandles[i].x, initialHandleXY[i * 2], 0.001f)
            assertEquals(legacyHandles[i].y, initialHandleXY[i * 2 + 1], 0.001f)
        }

        val legacyBounds = BezierUtils.computeAnalyticalCubicBezierBounds(bezierNodes, isClosed = false)
        val hasBounds = BezierUtils.computeAnalyticalCubicBezierBoundsInto(bezierNodes, isClosed = false, outBounds = initialBezierBounds)
        assertTrue(hasBounds)
        assertEquals(legacyBounds.left, initialBezierBounds[0], 0.01f)
        assertEquals(legacyBounds.top, initialBezierBounds[1], 0.01f)
        assertEquals(legacyBounds.right, initialBezierBounds[2], 0.01f)
        assertEquals(legacyBounds.bottom, initialBezierBounds[3], 0.01f)

        // Run 10,000 continuous hot-loop iterations and verify scratch buffers are strictly reused in-place
        for (iter in 0 until 10_000) {
            val offset = (iter % 120).toFloat()
            RulerGuidelineManager.computeRelativeObjectSnapInto(
                rawPosX = 350f + offset,
                rawPosY = 250f + offset,
                layerWidth = 120f,
                layerHeight = 120f,
                movingLayerId = "active_1",
                otherLayers = siblings,
                artboardWidth = 1080,
                artboardHeight = 1350,
                inverseZoomScale = 1f
            )
            HitTestUtils.fillSelectionHandlePointsInto(offset, offset * 2f, 300f, 200f, initialHandleXY)
            BezierUtils.computeAnalyticalCubicBezierBoundsInto(bezierNodes, isClosed = false, outBounds = initialBezierBounds)
        }

        assertSame("Snapping candidate pool must be reused without reallocation", initialCandX, scratch.candX)
        assertSame("Handle points scratch array must be reused without reallocation", initialHandleXY, scratch.handlePointsXY)
        assertSame("Bezier bounds scratch array must be reused without reallocation", initialBezierBounds, scratch.bezierBounds)
    }

    @Test
    fun gate3_supersedingCancellationAndUnder100msInteractiveCancelButton() {
        StudioWorkerCoordinator.resetTelemetryForTest()

        // 1. Rapidly queue 25 superseding 3D extrusion jobs — verify stale jobs supersede deterministically
        val finalResult = AtomicLong(0L)
        val completionLatch = CountDownLatch(1)
        val totalBurst = 25
        for (i in 1..totalBurst) {
            val step = i.toLong()
            StudioWorkerCoordinator.submitSuperseding(
                channelKey = StudioWorkerCoordinator.CHANNEL_TEXT_3D_EXTRUSION,
                dispatcher = Dispatchers.Default,
                onSuccess = { v ->
                    finalResult.set(v)
                    if (v == totalBurst.toLong()) {
                        completionLatch.countDown()
                    }
                }
            ) { isCancelled ->
                for (chunk in 0 until 4) {
                    if (isCancelled()) throw CancellationException("Superseded")
                    delay(5L)
                }
                step
            }
        }

        assertTrue("Final superseding job should complete promptly", completionLatch.await(3, TimeUnit.SECONDS))
        assertEquals("Only final generation should commit", totalBurst.toLong(), finalResult.get())
        val stats = StudioWorkerCoordinator.snapshotTelemetry()
        assertTrue("Rapid burst must supersede stale jobs (superseded=${stats.superseded})", stats.superseded >= 1L)
        assertTrue("Completed count must be far smaller than total burst (${stats.completed} < $totalBurst)", stats.completed < totalBurst)

        // 2. Verify Font3DExtruder honors immediate cancellation token
        val square = listOf(
            listOf(Point2D(0f, 0f), Point2D(100f, 0f), Point2D(100f, 100f), Point2D(0f, 100f))
        )
        var extrudedCancelled = false
        try {
            Font3DExtruder.extrudeContoursToMesh(
                rawContours = square,
                extrusionDepth = 0.4f,
                bevelThickness = 0.02f,
                bevelSize = 0.01f,
                bevelSegments = 3,
                isCancelled = { true }
            )
        } catch (_: CancellationException) {
            extrudedCancelled = true
        }
        assertTrue("Font3DExtruder must abort immediately when cancelled", extrudedCancelled)

        // 3. Verify ExportManager transitions cleanly to ExportPipelineState.Cancelled
        val context = RuntimeEnvironment.getApplication()
        val doc = StudioDocument(
            title = "CancelTest",
            artboards = listOf(ArtboardModel(id = "ab1", widthPx = 512, heightPx = 512))
        )
        val cancelResult = ExportManager.exportDocumentWithStateMachine(
            context = context,
            document = doc,
            format = ExportFormat.PNG,
            scaleMultiplier = 2f,
            isCancelled = { true }
        )
        assertTrue("ExportManager must return ExportPipelineState.Cancelled when cancelled", cancelResult is ExportPipelineState.Cancelled)

        // 4. Verify interactive Cancel Export button remains responsive during active heavy off-thread CPU work
        //    and deterministically aborts the running worker + flips UI state within < 100ms.
        val workerStartedLatch = CountDownLatch(1)
        val workerAbortedLatch = CountDownLatch(1)
        val cancelInvokedAtNs = AtomicLong(0L)
        val workerAbortedAtNs = AtomicLong(0L)

        StudioWorkerCoordinator.launchCancellableExport(dispatcher = Dispatchers.Default) { isCancelled ->
            workerStartedLatch.countDown()
            var acc = 0.0
            while (!isCancelled()) {
                // Simulate heavy CPU-bound raster/encoding loop on background dispatcher
                for (k in 0 until 4096) {
                    acc += kotlin.math.sin(k.toDouble() * 0.01)
                }
            }
            if (acc.isNaN()) throw IllegalStateException("Unreachable")
            workerAbortedAtNs.set(System.nanoTime())
            workerAbortedLatch.countDown()
        }
        assertTrue("Background export worker must start promptly", workerStartedLatch.await(2, TimeUnit.SECONDS))

        composeRule.setContent {
            var exportState by remember {
                mutableStateOf<ExportPipelineState>(
                    ExportPipelineState.Rendering(progress = 0.42f, artboardIndex = 1, totalArtboards = 1)
                )
            }
            MaterialTheme {
                ExportProjectDialog(
                    document = doc,
                    exportState = exportState,
                    onExport = { _, _, _, _, _, _ -> },
                    onCancelExport = {
                        cancelInvokedAtNs.set(System.nanoTime())
                        StudioWorkerCoordinator.cancelActiveExport()
                        exportState = ExportPipelineState.Cancelled("Export cancelled")
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        val cancelNode = composeRule.onNodeWithTag("btn_cancel_export").performScrollTo().assertIsDisplayed()
        cancelNode.performClick()
        composeRule.waitForIdle()

        assertTrue("Background CPU export worker must abort within 100ms of Cancel click", workerAbortedLatch.await(100, TimeUnit.MILLISECONDS))
        val abortLatencyMs = ((workerAbortedAtNs.get() - cancelInvokedAtNs.get()) / 1_000_000L).coerceAtLeast(0L)
        assertTrue("Worker cancel-to-abort latency must be <= 100ms (actual=${abortLatencyMs}ms)", abortLatencyMs <= 100L)
        assertTrue("StudioWorkerCoordinator export cancellation flag must be set", StudioWorkerCoordinator.isExportCancellationRequested())
        composeRule.onNodeWithTag("export_stage_cancelled").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun gate4_webWorkerTransferablesAndZeroAllocWebGlHotLoopAudit() {
        val assetDirCandidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        )
        val assetsDir = assetDirCandidates.firstOrNull { it.exists() }
            ?: error("Could not locate app/src/main/assets directory from ${File(".").absolutePath}")

        val workerFile = File(assetsDir, "zenith_geometry_worker.js")
        val runtimeFile = File(assetsDir, "zenith_three_runtime.html")
        assertTrue("Native Web Worker file zenith_geometry_worker.js must exist", workerFile.exists())
        assertTrue("WebGL runtime zenith_three_runtime.html must exist", runtimeFile.exists())

        val workerSrc = workerFile.readText()
        assertTrue("Worker must support off-thread 3D extrusion", workerSrc.contains("extrude_polygon"))
        assertTrue("Worker must support off-thread pixel filters", workerSrc.contains("pixel_filter"))
        assertTrue("Worker must support off-thread project serialization", workerSrc.contains("project_serialize"))
        assertTrue("Worker must enforce deterministic jobId superseding", workerSrc.contains("isSuperseded"))
        assertTrue("Worker must transfer ArrayBuffers zero-copy", workerSrc.contains("geo.positions.buffer"))
        assertTrue("Worker must transfer pixelBuffer zero-copy", workerSrc.contains("[filtered.buffer]"))

        val runtimeSrc = runtimeFile.readText()
        assertTrue("Runtime must preallocate _mat4ScratchMul", runtimeSrc.contains("_mat4ScratchMul"))
        assertTrue("Runtime must preallocate _dirDirsScratch", runtimeSrc.contains("_dirDirsScratch"))
        assertTrue("Runtime must preallocate _opaqueMeshesScratch", runtimeSrc.contains("_opaqueMeshesScratch"))
        assertTrue("Runtime must preallocate _pointerPool", runtimeSrc.contains("_pointerPool"))
        assertTrue("Runtime must expose ZenithWorkerBridge", runtimeSrc.contains("ZenithWorkerBridge"))
        assertTrue("Runtime must expose buildGeometryOffThread", runtimeSrc.contains("buildGeometryOffThread"))
        assertTrue("Runtime must expose cancelPendingWorkerJobs", runtimeSrc.contains("cancelPendingWorkerJobs"))

        // Verify renderToCurrentBuffer performs zero `new Float32Array` allocations
        val renderStart = runtimeSrc.indexOf("function renderToCurrentBuffer(")
        val renderEnd = runtimeSrc.indexOf("function emitTelemetryIfEnabled(")
        assertTrue("renderToCurrentBuffer section must be present", renderStart > 0 && renderEnd > renderStart)
        val renderBody = runtimeSrc.substring(renderStart, renderEnd)
        assertFalse(
            "renderToCurrentBuffer must NOT allocate Float32Array per frame",
            renderBody.contains("new Float32Array")
        )
        assertFalse(
            "renderToCurrentBuffer must NOT allocate temporary opaqueMeshes array per frame",
            renderBody.contains("const opaqueMeshes = []")
        )

        // Verify Worker Entry Boundaries inventory is populated for Session 5 lazy splitting
        assertTrue(
            "StudioWorkerCoordinator must publish worker boundary descriptors for Session 5",
            StudioWorkerCoordinator.WORKER_ENTRY_BOUNDARIES.size >= 6
        )
    }
}
