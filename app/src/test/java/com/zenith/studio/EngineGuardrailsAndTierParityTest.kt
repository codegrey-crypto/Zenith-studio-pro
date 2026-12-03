package com.zenith.studio

import android.graphics.Bitmap
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.data.models.GradientStop
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.domain.rendering.CanvasPipeline
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.engine.DeviceTier
import com.zenith.studio.engine.DeviceTierProfiler
import com.zenith.studio.engine.DirtyReason
import com.zenith.studio.engine.EngineTelemetryStore
import com.zenith.studio.engine.HardwareProbeSignals
import com.zenith.studio.engine.InteractionGesture
import com.zenith.studio.engine.RenderPipelineController
import com.zenith.studio.engine.RenderPipelineState
import com.zenith.studio.effects.gpu.GraphicsBackendController
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Session 1 Verification Gate:
 * - Deterministic Hardware Tier Profiler & single TierBudgetConfig verification
 * - Zero-idle render loop & telemetry check (0 rAF callbacks and 0 draw calls in IDLE)
 * - Preview vs Export backing-buffer & 3D subdivision decoupling
 * - Sacred Export Parity: identical full-resolution export output under DeviceTier.LOW vs HIGH
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EngineGuardrailsAndTierParityTest {

    @Before
    fun setUp() {
        DeviceTierProfiler.resetForTest()
        RenderPipelineController.resetForTest()
        EngineTelemetryStore.resetForTest()
        LayerBitmapCacheManager.clearAllCaches()
    }

    @After
    fun tearDown() {
        DeviceTierProfiler.resetForTest()
        RenderPipelineController.resetForTest()
        EngineTelemetryStore.resetForTest()
        LayerBitmapCacheManager.clearAllCaches()
    }

    @Test
    fun hardwareTierProfilerFlagsLowEndGpusAndAssignsExactTierBudgets() {
        val lowEndRenderers = listOf(
            "Mali-G52 MC2",
            "Mali-G57",
            "Mali-T830 MP2",
            "Adreno (TM) 506",
            "Adreno (TM) 610",
            "PowerVR Rogue GE8320"
        )
        for (renderer in lowEndRenderers) {
            val classified = DeviceTierProfiler.classifySignals(
                HardwareProbeSignals(
                    totalRamMb = 8192L,
                    cpuCores = 8,
                    maxHeapMb = 512L,
                    maxTextureSize = 8192,
                    gpuRenderer = renderer
                )
            )
            assertEquals("Renderer '$renderer' must classify as LOW", DeviceTier.LOW, classified)
        }

        // Low MAX_TEXTURE_SIZE forces LOW tier
        assertEquals(
            DeviceTier.LOW,
            DeviceTierProfiler.classifySignals(
                HardwareProbeSignals(
                    totalRamMb = 8192L,
                    cpuCores = 8,
                    maxHeapMb = 512L,
                    maxTextureSize = 2048,
                    gpuRenderer = "Adreno (TM) 740"
                )
            )
        )

        // Midrange 6 GB / 8 core classifies MID
        assertEquals(
            DeviceTier.MID,
            DeviceTierProfiler.classifySignals(
                HardwareProbeSignals(
                    totalRamMb = 6144L,
                    cpuCores = 8,
                    maxHeapMb = 384L,
                    maxTextureSize = 8192,
                    gpuRenderer = "Adreno (TM) 650"
                )
            )
        )

        // Flagship 12 GB / 8 core / Adreno 750 / 16384 texture classifies HIGH
        assertEquals(
            DeviceTier.HIGH,
            DeviceTierProfiler.classifySignals(
                HardwareProbeSignals(
                    totalRamMb = 12288L,
                    cpuCores = 8,
                    maxHeapMb = 512L,
                    maxTextureSize = 16384,
                    gpuRenderer = "Adreno (TM) 750"
                )
            )
        )

        // Verify exact TierBudgetConfig values
        val low = DeviceTierProfiler.getBudget(DeviceTier.LOW)
        assertEquals(1.0f, low.previewDPR, 0.001f)
        assertEquals(1.25f, low.settledPreviewDPR, 0.001f)
        assertFalse(low.msaa)
        assertFalse(low.msaaDuringDrag)
        assertEquals(1024, low.maxPreviewTexturePx)
        assertEquals(8, low.maxCachedLayers)
        assertTrue(low.halfResBlurShadowPreview)
        assertEquals(0.5f, low.threeDSubdivisionScale, 0.001f)

        val mid = DeviceTierProfiler.getBudget(DeviceTier.MID)
        assertEquals(1.5f, mid.previewDPR, 0.001f)
        assertTrue(mid.msaa)
        assertFalse(mid.msaaDuringDrag)
        assertEquals(1536, mid.maxPreviewTexturePx)
        assertEquals(16, mid.maxCachedLayers)

        val high = DeviceTierProfiler.getBudget(DeviceTier.HIGH)
        assertEquals(2.0f, high.previewDPR, 0.001f)
        assertTrue(high.msaa)
        assertTrue(high.msaaDuringDrag)
        assertEquals(2048, high.maxPreviewTexturePx)

        // Debug Tier Override switches active budget deterministically
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        assertEquals(DeviceTier.LOW, DeviceTierProfiler.activeTier.value)
        assertEquals(1024, DeviceTierProfiler.activeBudget.value.maxPreviewTexturePx)
        DeviceTierProfiler.setDebugTierOverride(null)
        assertEquals(DeviceTierProfiler.detectedTier.value, DeviceTierProfiler.activeTier.value)
    }

    @Test
    fun idleStateExecutesZeroRafTicksAndZeroDrawCalls() {
        assertFalse("Dev Telemetry HUD must be disabled by default", EngineTelemetryStore.isEnabled.value)
        assertTrue("Pipeline must boot in IDLE", RenderPipelineController.state.value is RenderPipelineState.Idle)

        val rafStart = EngineTelemetryStore.totalRafCallbacks()
        val drawStart = EngineTelemetryStore.totalDrawCalls()
        val epochStart = RenderPipelineController.renderEpoch.value

        // Verify no implicit ticks or draws occur while remaining IDLE
        assertEquals(rafStart, EngineTelemetryStore.totalRafCallbacks())
        assertEquals(drawStart, EngineTelemetryStore.totalDrawCalls())
        assertEquals(epochStart, RenderPipelineController.renderEpoch.value)
        assertEquals(0, EngineTelemetryStore.activeDrawCalls())

        // Event-driven invalidation transitions IDLE -> DIRTY -> IDLE cleanly
        RenderPipelineController.markDirty(DirtyReason.TRANSFORM)
        assertEquals(RenderPipelineState.Dirty(DirtyReason.TRANSFORM), RenderPipelineController.state.value)
        assertEquals(epochStart + 1L, RenderPipelineController.renderEpoch.value)
        RenderPipelineController.markFrameRendered()
        assertEquals(RenderPipelineState.Idle, RenderPipelineController.state.value)
        assertEquals(0, EngineTelemetryStore.activeDrawCalls())

        // Interaction -> Refine -> Idle -> ContextLost -> Recovering -> Dirty lifecycle
        RenderPipelineController.beginInteraction(listOf("layer_1"), InteractionGesture.DRAG)
        assertTrue(RenderPipelineController.state.value is RenderPipelineState.InteractingProxy)
        RenderPipelineController.beginRefiningFullPreview()
        assertEquals(RenderPipelineState.RefiningFullPreview, RenderPipelineController.state.value)
        RenderPipelineController.markFrameRendered()
        assertEquals(RenderPipelineState.Idle, RenderPipelineController.state.value)

        RenderPipelineController.onContextLost("snap_01")
        assertEquals(RenderPipelineState.ContextLost("snap_01"), RenderPipelineController.state.value)
        RenderPipelineController.beginRecovery()
        assertEquals(RenderPipelineState.Recovering, RenderPipelineController.state.value)
        RenderPipelineController.completeRecovery()
        assertEquals(RenderPipelineState.Dirty(DirtyReason.VIEWPORT), RenderPipelineController.state.value)
    }

    @Test
    fun previewBackingBufferAnd3DSubdivisionAreCappedWhileExportsStayUncapped() {
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        val (lowDragW, lowDragH) = DeviceTierProfiler.resolvePreviewBackingSize(
            viewportCssWidth = 420,
            viewportCssHeight = 840,
            deviceDpr = 3.0f,
            isSettled = false
        )
        assertEquals(420, lowDragW)
        assertEquals(840, lowDragH)

        val (lowSettledW, lowSettledH) = DeviceTierProfiler.resolvePreviewBackingSize(
            viewportCssWidth = 420,
            viewportCssHeight = 840,
            deviceDpr = 3.0f,
            isSettled = true
        )
        assertTrue("Settled LOW preview must clamp longest side <= 1024px", maxOf(lowSettledW, lowSettledH) <= 1024)

        val (lowLargeW, lowLargeH) = DeviceTierProfiler.resolvePreviewBackingSize(
            viewportCssWidth = 1400,
            viewportCssHeight = 900,
            deviceDpr = 3.0f,
            isSettled = true
        )
        assertEquals(1024, maxOf(lowLargeW, lowLargeH))

        // 3D subdivision reduced by 50% on LOW preview, untouched for export
        assertEquals(4, DeviceTierProfiler.resolveThreeDSegments(baseSegments = 8, minSegments = 2, isExport = false))
        assertEquals(8, DeviceTierProfiler.resolveThreeDSegments(baseSegments = 8, minSegments = 2, isExport = true))

        // Export backing size is strictly independent of DeviceTier.LOW
        val (exportW, exportH) = DeviceTierProfiler.resolveExportBackingSize(2160, 3840, scaleMultiplier = 1f)
        assertEquals(2160, exportW)
        assertEquals(3840, exportH)

        // GraphicsBackendController effect scale is always 1.0f for exports even on LOW tier + Low-RAM mode
        assertEquals(
            1.0f,
            GraphicsBackendController.resolveEffectiveEffectScale(
                isExport = true,
                isInteracting = true,
                isLowRamMode = true,
                hasHeavyEffects = true
            ),
            0.0001f
        )
    }

    @Test
    fun exportParityMatchesFullResolutionBitForBitEvenWhenDeviceTierIsLow() {
        val artboard = ArtboardModel(
            id = "ab_parity_gate",
            widthPx = 640,
            heightPx = 640,
            backgroundColorArgb = 0xFF10141EL,
            layers = listOf(
                LayerModel(
                    id = "l_bg_card",
                    name = "Backdrop Card",
                    kind = LayerKind.SHAPE,
                    shapeKind = ShapeKind.SMART_RECTANGLE,
                    transform = TransformState(posX = 48f, posY = 64f, width = 544f, height = 512f),
                    fill = FillStyle(
                        mode = FillMode.GRADIENT,
                        solidColorArgb = 0xFF1E3A8AL,
                        gradientPattern = GradientPattern.LINEAR,
                        gradientAngle = 45f,
                        stops = listOf(
                            GradientStop(0f, 0xFF0EA5E9L),
                            GradientStop(1f, 0xFF6366F1L)
                        )
                    ),
                    borderShadows = listOf(
                        BorderShadowItem(
                            id = "bs_1",
                            enabled = true,
                            dropShadowEnabled = true,
                            shadowRadius = 18f,
                            shadowOffsetX = 0f,
                            shadowOffsetY = 10f,
                            shadowColorArgb = 0xAA000000L
                        )
                    )
                ),
                LayerModel(
                    id = "l_badge_circle",
                    name = "Accent Badge",
                    kind = LayerKind.SHAPE,
                    shapeKind = ShapeKind.CIRCLE,
                    transform = TransformState(posX = 180f, posY = 140f, width = 280f, height = 280f),
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF10B981L)
                ),
                LayerModel(
                    id = "l_hero_text",
                    name = "Hero Label",
                    kind = LayerKind.TEXT,
                    textContent = "ZENITH EXPORT",
                    fontSize = 54f,
                    fontFamily = StudioFontFamily.CLEAN_SANS,
                    isBold = true,
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFFFFFFFL),
                    transform = TransformState(posX = 96f, posY = 440f, width = 448f, height = 100f)
                )
            )
        )

        // Render full-resolution export under HIGH tier
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.HIGH)
        LayerBitmapCacheManager.clearAllCaches()
        val highExport: Bitmap = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 2.0f
        )

        // Render full-resolution export under LOW tier
        DeviceTierProfiler.setDebugTierOverride(DeviceTier.LOW)
        LayerBitmapCacheManager.clearAllCaches()
        val lowExport: Bitmap = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 2.0f
        )

        try {
            assertEquals("Export width must remain 1280px under LOW tier", 1280, lowExport.width)
            assertEquals("Export height must remain 1280px under LOW tier", 1280, lowExport.height)
            assertEquals(highExport.width, lowExport.width)
            assertEquals(highExport.height, lowExport.height)

            val highPixels = IntArray(highExport.width * highExport.height)
            val lowPixels = IntArray(lowExport.width * lowExport.height)
            highExport.getPixels(highPixels, 0, highExport.width, 0, 0, highExport.width, highExport.height)
            lowExport.getPixels(lowPixels, 0, lowExport.width, 0, 0, lowExport.width, lowExport.height)
            assertArrayEquals(
                "Full-resolution export output under DeviceTier.LOW must match DeviceTier.HIGH bit-for-bit",
                highPixels,
                lowPixels
            )
            // After export finishes, pipeline returns cleanly to IDLE
            assertEquals(RenderPipelineState.Idle, RenderPipelineController.state.value)
        } finally {
            highExport.recycle()
            lowExport.recycle()
        }
    }
}
