package com.zenith.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.zenith.studio.data.models.BrushCatalog
import com.zenith.studio.data.models.BrushCategory
import com.zenith.studio.data.models.RasterBrushStroke
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.rendering.AirbrushProfile
import com.zenith.studio.domain.rendering.LazyRasterTileBuffer
import com.zenith.studio.domain.rendering.RasterTileBrushEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RasterAirbrushUpgradeAcceptanceTest {

    @Test
    fun radialFalloffCurvesAreSmoothMonotonicAndZeroAtBoundary() {
        val profiles = listOf(
            AirbrushProfile.NORMAL_GAUSSIAN,
            AirbrushProfile.TRAPEZOID_20,
            AirbrushProfile.TRAPEZOID_40,
            AirbrushProfile.TRAPEZOID_60,
            AirbrushProfile.TRIANGLE,
            AirbrushProfile.SOFT_ROUND,
            AirbrushProfile.HARD_ROUND
        )
        for (p in profiles) {
            var prev = RasterTileBrushEngine.evaluateRadialFalloff(p, 0f, 0.5f)
            assertEquals("Center must be 1.0 for $p", 1.0f, prev, 0.001f)
            for (step in 1..100) {
                val r = step / 100f
                val v = RasterTileBrushEngine.evaluateRadialFalloff(p, r, 0.5f)
                assertTrue("Falloff must be monotonically non-increasing for $p at r=$r", v <= prev + 0.0001f)
                prev = v
            }
            assertEquals("Edge must taper to exact 0.0 for $p", 0f, RasterTileBrushEngine.evaluateRadialFalloff(p, 1f, 0.5f), 0.0001f)
        }
        // Trapezoid plateaus hold 1.0 across inner flat zone
        assertEquals(1.0f, RasterTileBrushEngine.evaluateRadialFalloff(AirbrushProfile.TRAPEZOID_60, 0.55f), 0.001f)
        assertTrue(RasterTileBrushEngine.evaluateRadialFalloff(AirbrushProfile.TRAPEZOID_60, 0.85f) < 0.5f)
    }

    @Test
    fun blueNoiseDitheredStampLutSupportsQuantizedSizesWithZeroEdgeRing() {
        val lut256 = RasterTileBrushEngine.getOrCreateRadialStampLut(AirbrushProfile.NORMAL_GAUSSIAN, 0.12f)
        assertEquals(256, lut256.width)
        assertEquals(256, lut256.height)
        assertTrue(Color.alpha(lut256.getPixel(128, 128)) >= 250)
        assertEquals(0, Color.alpha(lut256.getPixel(0, 0)))
        assertEquals(0, Color.alpha(lut256.getPixel(255, 128)))

        val lut512 = RasterTileBrushEngine.getOrCreateRadialStampLut(AirbrushProfile.TRAPEZOID_40, 0.4f, 512)
        assertEquals(512, lut512.width)
        assertEquals(512, lut512.height)
        assertEquals(0, Color.alpha(lut512.getPixel(0, 256)))
    }

    @Test
    fun logarithmicBrushSizeGivesFineLowEndPrecisionAndFull1000PxRange() {
        assertEquals(1f, RasterTileBrushEngine.brushSizeFromLogProgress(0f), 0.01f)
        assertEquals(1000f, RasterTileBrushEngine.brushSizeFromLogProgress(1f), 0.1f)
        // Halfway slider (~0.5) should sit around sqrt(1000) ~= 31.6 px (fine precision in 1..50px!)
        val midPx = RasterTileBrushEngine.brushSizeFromLogProgress(0.5f)
        assertTrue("Midpoint should be in 20..50px range, got $midPx", midPx in 25f..40f)
        val roundTrip = RasterTileBrushEngine.logProgressFromBrushSize(midPx)
        assertEquals(0.5f, roundTrip, 0.005f)
    }

    @Test
    fun flowNormalizationScalesSmoothlyAcrossSpacingRatios() {
        val flowTight = RasterTileBrushEngine.computeNormalizedFlow(0.5f, 0.05f)
        val flowBase = RasterTileBrushEngine.computeNormalizedFlow(0.5f, 0.10f)
        val flowWide = RasterTileBrushEngine.computeNormalizedFlow(0.5f, 0.25f)
        assertEquals(0.5f, flowBase, 0.005f)
        assertTrue("Tighter spacing must lower per-dab flow to avoid over-darkening", flowTight < flowBase)
        assertTrue("Wider spacing must raise per-dab flow to preserve density", flowWide > flowBase)
    }

    @Test
    fun lazyTileBufferAllocatesOnlyTouched256Tiles() {
        // 2048x2048 canvas = 8x8 = 64 potential tiles, stroke touches only top-left tile (0,0)
        val stroke = RasterBrushStroke(
            id = "lazy_1",
            brushPresetId = 32,
            strokeWidth = 40f,
            hardness = 0.2f,
            opacity = 0.6f,
            flow = 1.0f,
            colorArgb = 0xFF00E676L,
            points = listOf(Vec2(40f, 40f), Vec2(90f, 80f))
        )
        val buf = RasterTileBrushEngine.renderStrokesIntoLazyTileBuffer(
            widthPx = 2048,
            heightPx = 2048,
            strokes = listOf(stroke)
        )
        assertEquals(1, buf.allocatedTileCount)
        assertTrue(buf.hasTile(0, 0))
        assertFalse(buf.hasTile(7, 7))
        assertNotNull(buf.consumeDirtyRect())
        buf.dispose()
    }

    @Test
    fun singleStrokeAccumulationNeverDoubleDarkensOverlapWhileSecondStrokeDoes() {
        // Overlapping zig-zag self-crossing stroke at 20% opacity, 100% flow
        val zigzag = RasterBrushStroke(
            id = "zigzag_1",
            brushPresetId = 0, // Hard Round
            strokeWidth = 44f,
            hardness = 0.95f,
            opacity = 0.20f,
            flow = 1.0f,
            spacingRatio = 0.08f,
            colorArgb = 0xFFFF0000L,
            points = listOf(
                Vec2(40f, 100f),
                Vec2(180f, 100f),
                Vec2(40f, 100f),
                Vec2(180f, 100f)
            )
        )
        val buf1 = RasterTileBrushEngine.renderStrokesIntoLazyTileBuffer(256, 256, listOf(zigzag))
        val bmp1 = buf1.compositeToBitmap()
        val alphaOneStroke = Color.alpha(bmp1.getPixel(110, 100))
        // 20% of 255 is ~51 — single stroke must stay near ~51 despite crossing itself 3 times!
        assertTrue("Single stroke overlap alpha ($alphaOneStroke) must stay near 20% (~51), never double-darken", alphaOneStroke in 36..68)

        // Two separate strokes crossing the same point MUST darken past single-stroke opacity
        val secondStroke = zigzag.copy(id = "zigzag_2")
        val buf2 = RasterTileBrushEngine.renderStrokesIntoLazyTileBuffer(256, 256, listOf(zigzag, secondStroke))
        val bmp2 = buf2.compositeToBitmap()
        val alphaTwoStrokes = Color.alpha(bmp2.getPixel(110, 100))
        assertTrue("Second separate stroke ($alphaTwoStrokes) must build up darker than first ($alphaOneStroke)", alphaTwoStrokes > alphaOneStroke + 18)

        buf1.dispose()
        buf2.dispose()
        bmp1.recycle()
        bmp2.recycle()
    }

    @Test
    fun unifiedAlphaMaskEraserCreatesTrueTransparencyWithoutStreaks() {
        val eraseStroke = RasterBrushStroke(
            id = "er_1",
            brushPresetId = 32,
            strokeWidth = 80f,
            hardness = 0.2f,
            opacity = 1.0f,
            flow = 1.0f,
            isEraser = true,
            points = listOf(Vec2(128f, 128f), Vec2(129f, 128f))
        )
        val mask = RasterTileBrushEngine.getOrRenderLayerEraserAlphaMask(
            layerId = "layer_img_test",
            artboardWidth = 256,
            artboardHeight = 256,
            eraserStrokes = listOf(eraseStroke)
        )
        assertNotNull(mask)
        val untouchedAlpha = Color.alpha(mask!!.getPixel(10, 10))
        val erasedCenterAlpha = Color.alpha(mask.getPixel(128, 128))
        assertEquals(255, untouchedAlpha)
        assertTrue("Erased center alpha ($erasedCenterAlpha) must be reduced toward transparent", erasedCenterAlpha < 190)
    }

    @Test
    fun coreStudioBrushCategoryContainsAllRequiredPresets() {
        val core = BrushCatalog.brushesForCategory(BrushCategory.CORE_STUDIO)
        val names = core.map { it.name }
        assertTrue(names.any { it.contains("Airbrush (Normal)") })
        assertTrue(names.any { it.contains("Airbrush (Trapezoid 20%)") })
        assertTrue(names.any { it.contains("Airbrush (Trapezoid 40%)") })
        assertTrue(names.any { it.contains("Airbrush (Trapezoid 60%)") })
        assertTrue(names.any { it.contains("Airbrush (Triangle)") })
        assertTrue(names.any { it.contains("Soft Round") })
        assertTrue(names.any { it.contains("Hard Round") })
        assertTrue(names.any { it.contains("G-Pen / Ink") })
        assertTrue(names.any { it.contains("Textured Grain / Spray") })
    }
}
