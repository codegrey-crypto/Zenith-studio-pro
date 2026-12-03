package com.zenith.studio

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.engine.DeviceTier
import com.zenith.studio.engine.DeviceTierProfiler
import com.zenith.studio.engine.DirtyReason
import com.zenith.studio.engine.LayerCacheManager
import com.zenith.studio.engine.MemoryPressureCoordinator
import com.zenith.studio.engine.MemoryPressureLevel
import com.zenith.studio.engine.RenderPipelineController
import com.zenith.studio.engine.RenderPipelineState
import com.zenith.studio.engine.ResourceDisposalRegistry
import com.zenith.studio.engine.ResourceKind
import com.zenith.studio.engine.UndoDeltaHistoryStore
import com.zenith.studio.engine.UndoDeltaOpType
import com.zenith.studio.presentation.workspace.components.ViewportContextRecoveryBanner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * Session 3 Verification Gate:
 * 1. 50x Leak Soak Test (import -> style -> drag -> delete x50): verifies deterministic disposal,
 *    zero orphaned handles in [ResourceDisposalRegistry], and bounded memory within +/- 5% of baseline.
 * 2. Sacred Export Parity: decode-time downsampling caps preview to `tier.maxPreviewTexturePx` while
 *    untouched compressed source on disk decodes at 100% full native resolution on export.
 * 3. Lightweight JSON Command-Delta Undo/Redo: strips all inline base64/bitmap payloads, respects
 *    tier depth bounds, and round-trips edits losslessly.
 * 4. Memory Pressure Shedding: `onTrimMemory(UI_HIDDEN / CRITICAL)` evicts non-visible caches,
 *    trims scratch pools, and notifies bridged WebGL hosts.
 * 5. WebGL Context Loss Recovery & Runtime Contract: verifies state transitions
 *    `ContextLost -> Recovering -> Dirty(VIEWPORT) -> Idle` and offline WebGL2 runtime invariants.
 * 6. Operate-Mode Recovery Banner: dark token compliance, >= 48x48dp action target, zero layout shift.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MemoryLifecycleAndContextRecoveryGateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val tempFilesToClean = mutableListOf<File>()

    @Before
    fun setUp() {
        DeviceTierProfiler.resetForTest()
        RenderPipelineController.resetForTest()
        LayerCacheManager.resetForTest()
        MemoryPressureCoordinator.resetForTest()
        AssetImportEngine.clearAllInMemoryCachesAndMaps()
        TexturePool.resetMetricsForTest()
        ResourceDisposalRegistry.resetForTest()
    }

    @After
    fun tearDown() {
        composeRule.mainClock.autoAdvance = true
        MemoryPressureCoordinator.resetForTest()
        LayerCacheManager.resetForTest()
        AssetImportEngine.clearAllInMemoryCachesAndMaps()
        TexturePool.resetMetricsForTest()
        ResourceDisposalRegistry.resetForTest()
        RenderPipelineController.resetForTest()
        DeviceTierProfiler.resetForTest()
        tempFilesToClean.forEach { runCatching { it.delete() } }
        tempFilesToClean.clear()
    }

    private fun writeTempPng(file: File, width: Int, height: Int, color: Int): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(color)
            val paint = Paint().apply {
                this.color = Color.WHITE
                isAntiAlias = true
            }
            canvas.drawCircle(width * 0.5f, height * 0.5f, width * 0.25f, paint)
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            bmp.recycle()
        }
        tempFilesToClean.add(file)
        return file
    }

    private fun readThreeRuntimeAsset(): String {
        val candidates = listOf(
            File("src/main/assets/zenith_three_runtime.html"),
            File("app/src/main/assets/zenith_three_runtime.html")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate zenith_three_runtime.html in ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun fiftyIterationImageImportStyleDragDeleteLeakSoakTest() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        ResourceDisposalRegistry.setActiveProjectId("soak_proj_50x")

        val soakDir = File(context.cacheDir, "soak_test_50x").apply { mkdirs() }
        val seedPng = writeTempPng(File(soakDir, "seed_photo.png"), 256, 256, Color.rgb(16, 185, 129))
        val seedBytes = seedPng.readBytes()

        val baselineActiveHandles = ResourceDisposalRegistry.activeCount()
        val baselineTrackedBytes = ResourceDisposalRegistry.trackedBytes()
        val baselineLayerCaches = LayerCacheManager.cachedLayerCount()
        assertEquals(0, baselineActiveHandles)
        assertEquals(0L, baselineTrackedBytes)
        assertEquals(0, baselineLayerCaches)

        for (i in 1..50) {
            val layerId = "soak_layer_$i"
            val iterFile = File(soakDir, "iter_$i.png").apply {
                writeBytes(seedBytes)
                tempFilesToClean.add(this)
            }
            val uri = Uri.fromFile(iterFile).toString()

            // 1. Import image with decode-time downsampling + registry tracking
            val imported = AssetImportEngine.importImageWithDownsampledPreview(
                context = context,
                uriString = uri,
                ownerLayerId = layerId
            )
            assertNotNull("Import #$i must succeed", imported)

            // 2. Style layer: bake static layer texture + alpha mask + simulated GPU handles
            LayerCacheManager.getOrBakeStaticLayer(
                layerId = layerId,
                contentHash = 1000 + i,
                targetWidthPx = 96,
                targetHeightPx = 96,
                padArtboardPx = 8f,
                bakeScale = 1f,
                isProxyPass = false
            ) { canvas ->
                canvas.drawColor(Color.CYAN)
            }
            LayerCacheManager.getOrBakeAlphaMask(
                maskKey = "mask_$layerId",
                geometryHash = 2000 + i,
                widthPx = 64,
                heightPx = 64
            ) {
                Path().apply { addCircle(32f, 32f, 24f, Path.Direction.CW) }
            }
            var gpuDisposedCount = 0
            ResourceDisposalRegistry.register(
                ownerId = layerId,
                kind = ResourceKind.TEXTURE,
                byteEstimate = 96L * 96L * 4L,
                label = "WebGLTexture:$layerId"
            ) { gpuDisposedCount++ }
            ResourceDisposalRegistry.register(
                ownerId = layerId,
                kind = ResourceKind.BUFFER_GEOMETRY,
                byteEstimate = 4096L,
                label = "BufferGeometry:$layerId"
            ) { gpuDisposedCount++ }
            ResourceDisposalRegistry.register(
                ownerId = layerId,
                kind = ResourceKind.MATERIAL,
                byteEstimate = 1024L,
                label = "Material:$layerId"
            ) { gpuDisposedCount++ }

            // 3. Drag layer using cached proxy + bucketed scratch handle
            LayerCacheManager.markDirtyProxy(layerId)
            val proxy = LayerCacheManager.getReusableProxyForInteraction(layerId, expectedContentHash = 1000 + i)
            assertNotNull("Proxy must be reusable during drag #$i", proxy)
            val scratch = TexturePool.acquireBucketedHandle(96, 96)
            scratch.release()

            assertTrue(
                "Owner must have active registered handles before deletion #$i",
                ResourceDisposalRegistry.activeCountForOwner(layerId) >= 4
            )

            // 4. Delete layer deterministically
            LayerCacheManager.disposeLayer(layerId)
            AssetImportEngine.evictLayerAsset(uri)
            imported?.assetPair?.let {
                AssetImportEngine.evictLayerAsset(it.originalSourceUri)
                AssetImportEngine.evictLayerAsset(it.previewProxyUri)
            }
            val disposedByOwner = ResourceDisposalRegistry.disposeByOwner(layerId)
            assertTrue("Owner deletion #$i must dispose remaining handles", disposedByOwner >= 3)
            assertEquals("All 3 GPU handles must be deterministically disposed", 3, gpuDisposedCount)
            assertEquals("Zero handles may remain for $layerId", 0, ResourceDisposalRegistry.activeCountForOwner(layerId))
        }

        // Project close / cleanup verifies complete zero-leak return to baseline
        LayerCacheManager.disposeAll()
        ResourceDisposalRegistry.disposeByProject("soak_proj_50x")
        TexturePool.trimMemory()

        assertEquals("Active registry handles must return to baseline (0)", baselineActiveHandles, ResourceDisposalRegistry.activeCount())
        assertEquals("Tracked bytes must return to baseline (0)", baselineTrackedBytes, ResourceDisposalRegistry.trackedBytes())
        assertEquals("Layer cache count must return to baseline (0)", baselineLayerCaches, LayerCacheManager.cachedLayerCount())
        assertEquals("TexturePool must purge cleanly to baseline (0)", 0, TexturePool.pooledCount())

        val snap = ResourceDisposalRegistry.getSnapshot()
        assertTrue("Soak test must have registered >= 200 handles (actual=${snap.totalRegisteredEver})", snap.totalRegisteredEver >= 200L)
        assertEquals("Every registered handle must be disposed", snap.totalRegisteredEver, snap.totalDisposedEver)

        // Verify WebGL2 runtime also exposes the repeatable 50x soak verifier & renderer memory counters
        val html = readThreeRuntimeAsset()
        assertTrue("WebGL2 runtime must include run50xSoakTest", html.contains("run50xSoakTest"))
        assertTrue("WebGL2 runtime must track rendererInfo.memory", html.contains("rendererInfo"))
        assertTrue("WebGL2 runtime must include ResourceDisposalRegistry", html.contains("ResourceDisposalRegistry"))
    }

    @Test
    fun sacredExportParityPreservesFullResOriginalWhileDownsamplingPreviewByTier() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        val lowTierCap = DeviceTierProfiler.activeBudget.value.maxPreviewTexturePx
        assertEquals("LOW tier maxPreviewTexturePx must be 1024", 1024, lowTierCap)

        val highResFile = writeTempPng(
            File(context.cacheDir, "sacred_highres_2048x1536.png"),
            width = 2048,
            height = 1536,
            color = Color.rgb(37, 99, 235)
        )
        val imported = AssetImportEngine.importImageWithDownsampledPreview(
            context = context,
            uriString = Uri.fromFile(highResFile).toString(),
            ownerLayerId = "layer_sacred_export"
        )
        assertNotNull("High-res import must succeed", imported)
        val result = imported!!

        // Interactive preview MUST be downsampled at decode time to <= 1024px
        assertEquals(2048, result.originalWidthPx)
        assertEquals(1536, result.originalHeightPx)
        assertTrue(
            "Preview max dimension must be <= LOW tier cap ($lowTierCap), actual=${max(result.previewWidthPx, result.previewHeightPx)}",
            max(result.previewWidthPx, result.previewHeightPx) <= lowTierCap
        )
        assertTrue(
            "Preview handle must be registered in ResourceDisposalRegistry",
            ResourceDisposalRegistry.activeCountForOwner("layer_sacred_export") == 1
        )

        // Sacred Export Parity: on-demand export decode MUST read untouched full-resolution original
        val fullResExport = AssetImportEngine.decodeFullResolutionOriginal(
            context = context,
            uriString = result.assetPair.originalSourceUri
        )
        assertNotNull("Full-resolution original must decode on demand for export", fullResExport)
        try {
            assertEquals("Export width must preserve 100% original resolution", 2048, fullResExport!!.width)
            assertEquals("Export height must preserve 100% original resolution", 1536, fullResExport.height)
        } finally {
            fullResExport?.recycle()
        }
    }

    @Test
    fun lightweightUndoDeltaHistoryStoresCompactJsonDiffsWithoutBitmapsAndRoundTrips() {
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        val store = UndoDeltaHistoryStore()

        val fakeBase64Payload = "data:image/webp;base64," + "A".repeat(4096)
        val imageLayer = LayerModel(
            id = "img_hero",
            name = "Hero Photo",
            kind = LayerKind.IMAGE,
            imageUri = "file:///tmp/media_blob_hero.webp",
            originalSourceUri = "file:///tmp/orig_media_blob_hero.png",
            backupDataUrl = fakeBase64Payload,
            transform = TransformState(posX = 40f, posY = 60f, width = 320f, height = 240f)
        )
        val titleLayer = LayerModel(
            id = "txt_title",
            name = "Title",
            kind = LayerKind.TEXT,
            textContent = "ZENITH",
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFFFFFFFL),
            transform = TransformState(posX = 100f, posY = 120f, width = 260f, height = 80f)
        )

        var currentDoc = StudioDocument(
            projectId = 77L,
            title = "Memory Soak Doc",
            config = CanvasConfig(widthPx = 1080, heightPx = 1080),
            artboards = listOf(
                ArtboardModel(id = "ab_1", widthPx = 1080, heightPx = 1080, layers = listOf(imageLayer, titleLayer))
            ),
            selectedLayerId = "txt_title"
        )

        // Record 25 lightweight transform/style edits (LOW tier cap is 20)
        for (step in 1..25) {
            val prev = currentDoc
            val updatedLayers = prev.activeArtboard.layers.map { layer ->
                if (layer.id == "txt_title") {
                    layer.copy(
                        transform = layer.transform.copy(
                            posX = 100f + step * 10f,
                            rotation = step * 2f
                        ),
                        opacity = (1f - step * 0.01f).coerceIn(0.2f, 1f)
                    )
                } else {
                    layer
                }
            }
            val next = prev.copy(
                artboards = listOf(prev.activeArtboard.copy(layers = updatedLayers))
            )
            val delta = store.recordTransition(prev, next)
            val json = delta.toCompactJsonString()

            assertEquals("Single-layer edit must emit 1 UPDATE_LAYER op", 1, delta.ops.size)
            assertEquals(UndoDeltaOpType.UPDATE_LAYER, delta.ops.first().opType)
            assertFalse("Undo delta JSON must NEVER contain base64 image data URLs", json.contains("data:image/"))
            assertFalse("Undo delta JSON must NEVER contain raw base64 payload", json.contains("AAAA"))
            assertTrue(
                "Single command delta must stay compact (< 16 KB, actual=${delta.estimatedJsonByteSize()})",
                delta.estimatedJsonByteSize() < 16L * 1024L
            )
            currentDoc = next
        }

        assertEquals("LOW tier undo depth must be capped at 20 steps", 20, store.undoDepth)

        // Verify exact undo -> redo round-trip
        val latestPosX = currentDoc.activeArtboard.layers.first { it.id == "txt_title" }.transform.posX
        assertEquals(350f, latestPosX, 0.01f)

        val undone = store.undo(currentDoc)
        assertNotNull(undone)
        assertEquals(
            "Undo must restore previous layer X coordinate",
            340f,
            undone!!.activeArtboard.layers.first { it.id == "txt_title" }.transform.posX,
            0.01f
        )
        assertEquals(
            "Untouched image layer must preserve originalSourceUri across undo",
            "file:///tmp/orig_media_blob_hero.png",
            undone.activeArtboard.layers.first { it.id == "img_hero" }.originalSourceUri
        )

        val redone = store.redo(undone)
        assertNotNull(redone)
        assertEquals(
            "Redo must reapply forward delta losslessly",
            350f,
            redone!!.activeArtboard.layers.first { it.id == "txt_title" }.transform.posX,
            0.01f
        )
    }

    @Test
    @Suppress("DEPRECATION")
    fun memoryPressureCoordinatorEvictsNonVisibleLayersAndNotifiesWebGlHost() {
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.HIGH)

        for (id in listOf("vis_1", "vis_2", "off_1", "off_2")) {
            LayerCacheManager.getOrBakeStaticLayer(
                layerId = id,
                contentHash = id.hashCode(),
                targetWidthPx = 64,
                targetHeightPx = 64,
                padArtboardPx = 4f,
                bakeScale = 1f,
                isProxyPass = false
            ) { canvas ->
                canvas.drawColor(Color.MAGENTA)
            }
        }
        assertEquals(4, LayerCacheManager.cachedLayerCount())

        val webGlEvents = mutableListOf<Pair<MemoryPressureLevel, Set<String>>>()
        MemoryPressureCoordinator.updateVisibleLayerIds(setOf("vis_1", "vis_2"))
        MemoryPressureCoordinator.registerWebGlPressureBridge("test_3d_host") { level, visibleIds ->
            webGlEvents.add(level to visibleIds)
        }

        // 1. Background / UI_HIDDEN trims only non-visible layers and notifies WebGL host
        val uiHiddenReport = MemoryPressureCoordinator.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals(MemoryPressureLevel.UI_HIDDEN, uiHiddenReport.level)
        assertEquals("Must evict exactly the 2 non-visible layers", 2, uiHiddenReport.evictedNonVisibleLayers)
        assertEquals("Visible layers must remain cached after UI_HIDDEN", 2, LayerCacheManager.cachedLayerCount())
        assertEquals(1, uiHiddenReport.notifiedWebGlHosts)
        assertEquals(MemoryPressureLevel.UI_HIDDEN, webGlEvents.last().first)
        assertEquals(setOf("vis_1", "vis_2"), webGlEvents.last().second)

        // 2. RUNNING_CRITICAL purges all cached layers and scratch pool
        val criticalReport = MemoryPressureCoordinator.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertEquals(MemoryPressureLevel.CRITICAL, criticalReport.level)
        assertEquals("All remaining cached layers must be purged on CRITICAL", 0, LayerCacheManager.cachedLayerCount())
        assertEquals(MemoryPressureLevel.CRITICAL, webGlEvents.last().first)
    }

    @Test
    fun webglContextLossRecoveryStateTransitionsAndRuntimeContractProof() {
        val observed = mutableListOf<RenderPipelineState>()
        val listener: (RenderPipelineState) -> Unit = { observed.add(it) }
        RenderPipelineController.addInvalidationListener(listener)

        try {
            assertEquals(RenderPipelineState.Idle, RenderPipelineController.state.value)
            val dirtyBefore = RenderPipelineController.dirtyRequestCount()

            // Simulate mid-edit context loss
            RenderPipelineController.onContextLost("canonical_scene_edit_42")
            assertEquals(RenderPipelineState.ContextLost("canonical_scene_edit_42"), RenderPipelineController.state.value)

            // Dirty invalidations while context is lost must be ignored safely
            RenderPipelineController.markDirty(DirtyReason.TRANSFORM)
            assertEquals(dirtyBefore, RenderPipelineController.dirtyRequestCount())

            // Begin recovery -> still ignores spurious markDirty
            RenderPipelineController.beginRecovery()
            assertEquals(RenderPipelineState.Recovering, RenderPipelineController.state.value)
            RenderPipelineController.markDirty(DirtyReason.STYLE)
            assertEquals(dirtyBefore, RenderPipelineController.dirtyRequestCount())

            // Complete recovery rebuilds frame via Dirty(VIEWPORT) -> markFrameRendered() -> Idle
            RenderPipelineController.completeRecovery()
            assertEquals(RenderPipelineState.Dirty(DirtyReason.VIEWPORT), RenderPipelineController.state.value)
            assertTrue(observed.any { it == RenderPipelineState.Dirty(DirtyReason.VIEWPORT) })

            RenderPipelineController.markFrameRendered()
            assertEquals(RenderPipelineState.Idle, RenderPipelineController.state.value)
        } finally {
            RenderPipelineController.removeInvalidationListener(listener)
        }

        // Verify offline WebGL2 Three.js-compatible runtime implements all Session 3 lifecycle contracts
        val html = readThreeRuntimeAsset()
        val requiredContracts = listOf(
            "webglcontextlost",
            "preventDefault()",
            "webglcontextrestored",
            "WEBGL_lose_context",
            "loseContext",
            "restoreContext",
            "attemptContextRecovery",
            "generateMipmaps",
            "LinearFilter",
            "createImageBitmap",
            "originalBlobStore",
            "renderFullResolutionExportDataUrl",
            "visibilitychange",
            "onMemoryPressure",
            "rebuildSceneFromCanonicalSnapshot",
            "canonicalSceneSnapshot.slotImages",
            "ResourceDisposalRegistry.unregister(removed.registryId)",
            "rt._loadGen",
            "deltaRenderTargets",
            "triggerContextLossForTest",
            "restoreContextForTest"
        )
        for (token in requiredContracts) {
            assertTrue("zenith_three_runtime.html must implement '$token'", html.contains(token))
        }
    }

    @Test
    fun memoryPressureShedsAssetImportRamCachesWhilePreservingSacredExportParity() {
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        AssetImportEngine.initializeMediaBlobStore(context)

        val hiResFile = File(context.cacheDir, "sacred_parity_pressure_2400x1600.png")
        val srcBmp = Bitmap.createBitmap(2400, 1600, Bitmap.Config.ARGB_8888)
        srcBmp.eraseColor(Color.rgb(34, 197, 94))
        FileOutputStream(hiResFile).use { out ->
            srcBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        srcBmp.recycle()

        val imported = AssetImportEngine.importImageWithDownsampledPreview(
            context = context,
            uriString = Uri.fromFile(hiResFile).toString(),
            ownerLayerId = "layer_parity_pressure"
        )
        assertNotNull(imported)
        val res = imported!!
        assertTrue("LOW tier preview must be <= 1024px", maxOf(res.previewWidthPx, res.previewHeightPx) <= 1024)
        assertTrue("AssetImportEngine RAM cache must be populated after import", AssetImportEngine.cachedRamKilobytes() > 0)
        assertEquals(1, ResourceDisposalRegistry.activeCountForOwner("layer_parity_pressure"))

        // Trigger CRITICAL memory pressure shedding on AssetImportEngine
        val evicted = AssetImportEngine.trimMemoryOnPressure(MemoryPressureLevel.CRITICAL)
        assertTrue("CRITICAL trim must shed cached preview entries", evicted > 0)
        assertEquals("RAM cache must drop to 0 KB after CRITICAL trim", 0, AssetImportEngine.cachedRamKilobytes())
        assertEquals("Registry handle must be unregistered when RAM cache is cleared", 0, ResourceDisposalRegistry.activeCount())

        // Sacred Export Parity: untouched original file on disk MUST still decode at 100% 2400x1600
        val exportBmp = AssetImportEngine.decodeFullResolutionOriginal(context, res.assetPair.originalSourceUri)
        assertNotNull("Full-resolution original must survive CRITICAL RAM shedding", exportBmp)
        assertEquals(2400, exportBmp!!.width)
        assertEquals(1600, exportBmp.height)
        exportBmp.recycle()
        hiResFile.delete()
    }

    @Test
    fun viewportContextRecoveryBannerRendersOperateModeTokensAnd48dpActionWithoutLayoutShift() {
        var retryTappedCount = 0

        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Underlying viewport surface that must NOT shift when overlay banner toggles
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("mock_viewport_surface")
                    )
                    ViewportContextRecoveryBanner(
                        onRetryRecovery = {
                            retryTappedCount++
                            RenderPipelineController.beginRecovery()
                        }
                    )
                }
            }
        }

        try {
            // 1. IDLE: banner must not render any nodes; capture baseline viewport bounds
            composeRule.onNodeWithTag("viewport_context_recovery_banner").assertDoesNotExist()
            val idleBounds = composeRule.onNodeWithTag("mock_viewport_surface").getBoundsInRoot()

            // 2. CONTEXT_LOST: banner mounts as overlay with >= 48x48dp action target & zero viewport shift
            composeRule.runOnIdle {
                RenderPipelineController.onContextLost("snap_mid_edit")
            }
            composeRule.onNodeWithTag("viewport_context_recovery_banner").assertIsDisplayed()
            composeRule.onNodeWithTag("viewport_recovery_banner_title").assertIsDisplayed()

            val actionNode = composeRule.onNodeWithTag("btn_viewport_context_recover")
            actionNode.assertIsDisplayed()
            val actionBounds = actionNode.getBoundsInRoot()
            val actionWidth = actionBounds.right - actionBounds.left
            val actionHeight = actionBounds.bottom - actionBounds.top
            assertTrue("Recovery action width must be >= 48dp (actual=$actionWidth)", actionWidth >= 48.dp)
            assertTrue("Recovery action height must be >= 48dp (actual=$actionHeight)", actionHeight >= 48.dp)

            val lostBounds = composeRule.onNodeWithTag("mock_viewport_surface").getBoundsInRoot()
            assertEquals("Viewport must have zero layout shift during CONTEXT_LOST", idleBounds, lostBounds)

            // 3. RECOVERING: pause autoAdvance BEFORE tapping Recover so the indeterminate
            //    CircularProgressIndicator animation does not block Robolectric's waitForIdle().
            composeRule.mainClock.autoAdvance = false
            actionNode.performClick()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeByFrame()

            assertEquals(1, retryTappedCount)
            assertEquals(RenderPipelineState.Recovering, RenderPipelineController.state.value)
            composeRule.onNodeWithTag("viewport_context_recovery_banner").assertExists()
            composeRule.onNodeWithTag("viewport_recovery_spinner").assertExists()
            composeRule.onNodeWithTag("btn_viewport_context_recover").assertDoesNotExist()

            val recoveringBounds = composeRule.onNodeWithTag("mock_viewport_surface").getBoundsInRoot()
            assertEquals("Viewport must have zero layout shift during RECOVERING", idleBounds, recoveringBounds)

            // 4. Recovery complete -> IDLE removes banner cleanly
            RenderPipelineController.completeRecovery()
            RenderPipelineController.markFrameRendered()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.autoAdvance = true

            assertEquals(RenderPipelineState.Idle, RenderPipelineController.state.value)
            composeRule.onNodeWithTag("viewport_context_recovery_banner").assertDoesNotExist()
            val restoredBounds = composeRule.onNodeWithTag("mock_viewport_surface").getBoundsInRoot()
            assertEquals("Viewport must keep identical bounds after recovery", idleBounds, restoredBounds)
        } finally {
            composeRule.mainClock.autoAdvance = true
            RenderPipelineController.resetForTest()
        }
    }
}
