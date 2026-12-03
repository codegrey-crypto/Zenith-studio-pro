package com.zenith.studio

import android.graphics.Color
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerMaskMode
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.PopOutMaskEdges
import com.zenith.studio.data.models.SelectiveMaskState
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.domain.rendering.CanvasPipeline
import com.zenith.studio.domain.rendering.PopOutMaskEngine
import com.zenith.studio.presentation.workspace.components.FloatingWindowPresentation
import com.zenith.studio.presentation.workspace.components.clampFloatingWindowPosition
import com.zenith.studio.presentation.workspace.components.expandFloatingWindow
import com.zenith.studio.presentation.workspace.components.minimizeFloatingWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PopOutMaskAndFloatingWindowAcceptanceTest {

    @Before
    fun setUp() {
        PopOutMaskEngine.clearAllCaches()
        PopOutMaskEngine.baseProfileRasterizationCount.set(0)
    }

    private fun buildSmartRectAndPortraitArtboard(
        edges: PopOutMaskEdges,
        featherPx: Float = 0f,
        edgeOffsetPx: Float = 0f,
        maskMode: LayerMaskMode = LayerMaskMode.SELECTIVE_POP_OUT,
        baseRotationDeg: Float = 0f,
        portraitDx: Float = 0f,
        portraitDy: Float = 0f,
        portraitRotationDeg: Float = 0f
    ): ArtboardModel {
        val baseRect = LayerModel(
            id = "base_smart_rect",
            name = "Smart Rectangle",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.ROUNDED_RECT,
            cornerRadius = 40f,
            transform = TransformState(
                posX = 100f,
                posY = 100f,
                width = 200f,
                height = 200f,
                rotation = baseRotationDeg
            ),
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF1D4ED8L)
        )
        val portrait = LayerModel(
            id = "portrait_layer",
            name = "Portrait Subject",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.RECTANGLE,
            transform = TransformState(
                posX = 60f + portraitDx,
                posY = 40f + portraitDy,
                width = 280f,
                height = 320f,
                rotation = portraitRotationDeg
            ),
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFEF4444L),
            maskMode = maskMode,
            selectiveMask = SelectiveMaskState(
                clipTop = edges.top,
                clipRight = edges.right,
                clipBottom = edges.bottom,
                clipLeft = edges.left,
                defaultFeatherPx = featherPx,
                edgeOffsetPx = edgeOffsetPx,
                targetMaskLayerId = baseRect.id
            )
        )
        return ArtboardModel(
            id = "ab_popout_test",
            name = "PopOut Test",
            widthPx = 400,
            heightPx = 400,
            backgroundColorArgb = 0x00000000L,
            layers = listOf(baseRect, portrait)
        )
    }

    private fun isOpaqueRed(pixel: Int): Boolean {
        val a = Color.alpha(pixel)
        val r = Color.red(pixel)
        val b = Color.blue(pixel)
        return a >= 240 && r >= 200 && b <= 90
    }

    private fun isTransparent(pixel: Int): Boolean = Color.alpha(pixel) <= 12

    @Test
    fun bottomOnlyClipsBottomAndRoundedBottomCornersWhileLeavingTopLeftRightPoppedOut() {
        val artboard = buildSmartRectAndPortraitArtboard(
            edges = PopOutMaskEdges(top = false, right = false, bottom = true, left = false)
        )
        val bmp = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 1f,
            transparentBackground = true
        )
        try {
            assertTrue("Bottom overhang should be clipped", isTransparent(bmp.getPixel(200, 330)))
            assertTrue("Top overhang should stay unclipped", isOpaqueRed(bmp.getPixel(200, 70)))
            assertTrue("Left overhang should stay unclipped", isOpaqueRed(bmp.getPixel(80, 200)))
            assertTrue("Right overhang should stay unclipped", isOpaqueRed(bmp.getPixel(320, 200)))
            assertTrue("Center interior should stay opaque red", isOpaqueRed(bmp.getPixel(200, 200)))
            assertTrue("Bottom-left rounded corner exterior should clip", isTransparent(bmp.getPixel(103, 297)))
            assertTrue("Bottom-right rounded corner exterior should clip", isTransparent(bmp.getPixel(297, 297)))
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun headPopOutClipsLeftRightBottomWhileKeepingHeadPoppingOutTop() {
        val artboard = buildSmartRectAndPortraitArtboard(edges = PopOutMaskEdges.HEAD_POP_OUT)
        val bmp = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 1f,
            transparentBackground = true
        )
        try {
            assertTrue("Top head pop-out must remain opaque red", isOpaqueRed(bmp.getPixel(200, 70)))
            assertTrue("Bottom overhang must clip", isTransparent(bmp.getPixel(200, 330)))
            assertTrue("Left overhang must clip", isTransparent(bmp.getPixel(80, 200)))
            assertTrue("Right overhang must clip", isTransparent(bmp.getPixel(320, 200)))
            assertTrue("Upper-left outside base width must clip", isTransparent(bmp.getPixel(75, 70)))
            assertTrue("Upper-right outside base width must clip", isTransparent(bmp.getPixel(325, 70)))
            assertTrue("Center must remain opaque red", isOpaqueRed(bmp.getPixel(200, 200)))
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun allFourEdgesOnMatchesStandardClipIntersectMasking() {
        val popOutAll4 = buildSmartRectAndPortraitArtboard(
            edges = PopOutMaskEdges.ALL_FOUR,
            maskMode = LayerMaskMode.SELECTIVE_POP_OUT
        )
        val standardClip = buildSmartRectAndPortraitArtboard(
            edges = PopOutMaskEdges.ALL_FOUR,
            maskMode = LayerMaskMode.CLIP_INTERSECT
        )
        val bmpPopOut = CanvasPipeline.renderArtboardToBitmap(
            artboard = popOutAll4,
            scaleFactor = 1f,
            transparentBackground = true
        )
        val bmpStandard = CanvasPipeline.renderArtboardToBitmap(
            artboard = standardClip,
            scaleFactor = 1f,
            transparentBackground = true
        )
        try {
            val clippedPoints = listOf(
                200 to 70, 200 to 330, 80 to 200, 320 to 200,
                103 to 103, 297 to 103, 103 to 297, 297 to 297
            )
            for ((x, y) in clippedPoints) {
                assertTrue("PopOut All-4 ($x,$y) must be clipped", isTransparent(bmpPopOut.getPixel(x, y)))
                assertTrue("Standard CLIP_INTERSECT ($x,$y) must be clipped", isTransparent(bmpStandard.getPixel(x, y)))
            }
            assertTrue("Center interior must be opaque red", isOpaqueRed(bmpPopOut.getPixel(200, 200)))
            assertTrue("Standard center interior must be opaque red", isOpaqueRed(bmpStandard.getPixel(200, 200)))
        } finally {
            bmpPopOut.recycle()
            bmpStandard.recycle()
        }
    }

    @Test
    fun allFourEdgesOffLeavesPortraitCompletelyUnclipped() {
        val artboard = buildSmartRectAndPortraitArtboard(edges = PopOutMaskEdges.NONE)
        val bmp = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 1f,
            transparentBackground = true
        )
        try {
            assertTrue("Top must be unclipped", isOpaqueRed(bmp.getPixel(200, 70)))
            assertTrue("Bottom must be unclipped", isOpaqueRed(bmp.getPixel(200, 330)))
            assertTrue("Left must be unclipped", isOpaqueRed(bmp.getPixel(80, 200)))
            assertTrue("Right must be unclipped", isOpaqueRed(bmp.getPixel(320, 200)))
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun featherAndEdgeOffsetProduceSmoothTransitionAndBoundaryShift() {
        val featheredArtboard = buildSmartRectAndPortraitArtboard(
            edges = PopOutMaskEdges(top = false, right = false, bottom = true, left = false),
            featherPx = 20f
        )
        val featheredBmp = CanvasPipeline.renderArtboardToBitmap(
            artboard = featheredArtboard,
            scaleFactor = 1f,
            transparentBackground = true
        )
        try {
            val alphaAboveBoundary = Color.alpha(featheredBmp.getPixel(200, 285))
            val alphaAtBoundary = Color.alpha(featheredBmp.getPixel(200, 300))
            val alphaBelowBoundary = Color.alpha(featheredBmp.getPixel(200, 320))
            assertTrue("Above feather zone should be opaque ($alphaAboveBoundary)", alphaAboveBoundary >= 230)
            assertTrue("Inside feather zone should be semi-transparent ($alphaAtBoundary)", alphaAtBoundary in 40..220)
            assertTrue("Below feather zone should be transparent ($alphaBelowBoundary)", alphaBelowBoundary <= 20)
        } finally {
            featheredBmp.recycle()
        }

        val expandedArtboard = buildSmartRectAndPortraitArtboard(
            edges = PopOutMaskEdges(top = false, right = false, bottom = true, left = false),
            edgeOffsetPx = 24f
        )
        val expandedBmp = CanvasPipeline.renderArtboardToBitmap(
            artboard = expandedArtboard,
            scaleFactor = 1f,
            transparentBackground = true
        )
        try {
            assertTrue("Offset +24px should keep y=315 unclipped", isOpaqueRed(expandedBmp.getPixel(200, 315)))
            assertTrue("Offset +24px should still clip y=340", isTransparent(expandedBmp.getPixel(200, 340)))
        } finally {
            expandedBmp.recycle()
        }
    }

    @Test
    fun draggingAndRotatingPortraitNeverReRasterizesBaseMaskProfile() {
        PopOutMaskEngine.clearAllCaches()
        PopOutMaskEngine.baseProfileRasterizationCount.set(0)

        for (step in 0 until 8) {
            val artboard = buildSmartRectAndPortraitArtboard(
                edges = PopOutMaskEdges.HEAD_POP_OUT,
                portraitDx = step * 7f,
                portraitDy = -step * 5f,
                portraitRotationDeg = step * 9f
            )
            val bmp = CanvasPipeline.renderArtboardToBitmap(
                artboard = artboard,
                scaleFactor = 1f,
                transparentBackground = true
            )
            bmp.recycle()
        }

        assertEquals(
            "Base mask silhouette + 1D boundary profile must be rasterized exactly once across upper-layer drag/rotate",
            1,
            PopOutMaskEngine.baseProfileRasterizationCount.get()
        )
    }

    @Test
    fun exportScale1xAnd2xHaveExactPopOutParity() {
        val artboard = buildSmartRectAndPortraitArtboard(edges = PopOutMaskEdges.HEAD_POP_OUT)
        val bmp1x = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 1f,
            transparentBackground = true
        )
        val bmp2x = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 2f,
            transparentBackground = true
        )
        try {
            assertEquals(400, bmp1x.width)
            assertEquals(800, bmp2x.width)

            val checkPoints = listOf(
                Triple(200, 70, true),
                Triple(200, 200, true),
                Triple(200, 330, false),
                Triple(80, 200, false),
                Triple(320, 200, false)
            )
            for ((x, y, expectOpaqueRed) in checkPoints) {
                val p1 = bmp1x.getPixel(x, y)
                val p2 = bmp2x.getPixel(x * 2, y * 2)
                if (expectOpaqueRed) {
                    assertTrue("1x ($x,$y) must be opaque red", isOpaqueRed(p1))
                    assertTrue("2x (${x * 2},${y * 2}) must be opaque red", isOpaqueRed(p2))
                } else {
                    assertTrue("1x ($x,$y) must be transparent", isTransparent(p1))
                    assertTrue("2x (${x * 2},${y * 2}) must be transparent", isTransparent(p2))
                }
            }
        } finally {
            bmp1x.recycle()
            bmp2x.recycle()
        }
    }

    @Test
    fun selectiveMaskStatePersistsThroughDocumentJsonRoundTrip() {
        val artboard = buildSmartRectAndPortraitArtboard(
            edges = PopOutMaskEdges(top = true, right = false, bottom = true, left = true),
            featherPx = 14f,
            edgeOffsetPx = -12f
        )
        val json = DocumentJsonCodec.encodeLayers(artboard.layers)
        val decodedLayers = DocumentJsonCodec.decodeLayers(json)
        val decodedPortrait = decodedLayers.first { it.id == "portrait_layer" }
        assertEquals(true, decodedPortrait.selectiveMask.clipTop)
        assertEquals(false, decodedPortrait.selectiveMask.clipRight)
        assertEquals(true, decodedPortrait.selectiveMask.clipBottom)
        assertEquals(true, decodedPortrait.selectiveMask.clipLeft)
        assertEquals(14f, decodedPortrait.selectiveMask.defaultFeatherPx, 0.01f)
        assertEquals(-12f, decodedPortrait.selectiveMask.edgeOffsetPx, 0.01f)
        assertEquals("base_smart_rect", decodedPortrait.selectiveMask.targetMaskLayerId)
    }

    @Test
    fun floatingWindowPresentationClampsBoundsAndTransitionsDeterministically() {
        val clampedOffscreen = clampFloatingWindowPosition(
            xPx = -500f,
            yPx = 2500f,
            windowWidthPx = 240f,
            windowHeightPx = 38f,
            viewportWidthPx = 1080f,
            viewportHeightPx = 1920f,
            marginPx = 8f,
            safeTopMarginPx = 44f
        )
        assertEquals(8f, clampedOffscreen.xPx, 0.01f)
        assertEquals(1920f - 38f - 8f, clampedOffscreen.yPx, 0.01f)

        val expanded = FloatingWindowPresentation.Expanded(xPx = 900f, yPx = 120f, widthDp = 276f)
        val minimized = minimizeFloatingWindow(
            current = expanded,
            minimizedWidthPx = 240f,
            barHeightPx = 38f,
            viewportWidthPx = 1080f,
            viewportHeightPx = 1920f,
            marginPx = 8f,
            safeTopMarginPx = 44f
        )
        assertTrue(minimized is FloatingWindowPresentation.MinimizedBar)
        val minBar = minimized as FloatingWindowPresentation.MinimizedBar
        assertTrue(minBar.xPx <= 1080f - 240f - 8f + 0.01f)

        val reExpanded = expandFloatingWindow(
            current = minBar,
            expandedWidthDp = 276f,
            expandedWidthPx = 276f,
            minVisibleHeightPx = 200f,
            viewportWidthPx = 1080f,
            viewportHeightPx = 1920f,
            marginPx = 8f,
            safeTopMarginPx = 44f
        )
        assertTrue(reExpanded is FloatingWindowPresentation.Expanded)
        val expAgain = reExpanded as FloatingWindowPresentation.Expanded
        assertTrue(expAgain.xPx <= 1080f - 276f - 8f + 0.01f)
    }

    @Test
    fun unifiedFloatingStudioWindowAndEngineBoundaryGuardrailsHold() {
        val root = File("src/main/java/com/zenith/studio").let { candidate ->
            if (candidate.exists()) candidate else File("app/src/main/java/com/zenith/studio")
        }
        assertTrue("Source root must exist: ${root.absolutePath}", root.exists())

        val shellFile = File(root, "presentation/workspace/components/FloatingPanelShell.kt")
        val shellText = shellFile.readText()
        assertFalse("Circular expand bubbles must be eliminated from FloatingPanelShell.kt", shellText.contains("CircleShape"))
        assertFalse("Legacy expand_pill must be eliminated", shellText.contains("expand_pill"))
        assertTrue("FloatingStudioWindow must exist", shellText.contains("fun FloatingStudioWindow("))

        val floatingToolFiles = listOf(
            "presentation/workspace/components/FloatingReferencePanel.kt",
            "presentation/workspace/components/FloatingNotesPanel.kt",
            "presentation/tools/color/FloatingColorHelperPanel.kt",
            "presentation/tools/layers/SelectiveMaskFloatingWindow.kt",
            "presentation/tools/fx/ShapeBuilderAndShortcutsSheets.kt"
        )
        for (relPath in floatingToolFiles) {
            val content = File(root, relPath).readText()
            assertTrue("$relPath must use unified FloatingStudioWindow", content.contains("FloatingStudioWindow("))
            assertFalse("$relPath must not use legacy FloatingPanelShell", content.contains("FloatingPanelShell("))
        }

        val engineText = File(root, "domain/rendering/PopOutMaskEngine.kt").readText()
        assertFalse("PopOutMaskEngine must never import presentation layer", engineText.contains("com.zenith.studio.presentation"))
        assertFalse("PopOutMaskEngine must not use Thread.sleep", engineText.contains("Thread.sleep"))
        assertFalse("PopOutMaskEngine must not use java.util.Timer", engineText.contains("java.util.Timer"))
    }
}
