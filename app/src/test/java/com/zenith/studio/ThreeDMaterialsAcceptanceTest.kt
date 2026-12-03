package com.zenith.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.ThreeDBevelStyle
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.data.models.ThreeDLightItem
import com.zenith.studio.data.models.ThreeDMode
import com.zenith.studio.data.models.ThreeDShadowPosition
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.domain.rendering.CanvasRenderContext
import com.zenith.studio.domain.rendering.RenderMode
import com.zenith.studio.domain.three3d.Layer3DGeometryEngine
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceIntentDelegate
import com.zenith.studio.presentation.workspace.WorkspacePropertyIntentDelegate
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.drawArtboardForExport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class ThreeDMaterialsAcceptanceTest {

    private val purpleArgb = 0xFF8B5CF6L
    private val purpleInt = Color.rgb(0x8B, 0x5C, 0xF6)

    @Before
    fun resetCaches() {
        Layer3DGeometryEngine.clearCache()
    }

    private fun roundedRectPath(bounds: RectF, cornerRadius: Float = 24f): Path =
        Path().apply { addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW) }

    private fun renderArtboardToBitmap(
        artboard: ArtboardModel,
        scale: Float = 1f
    ): Bitmap {
        val outW = (artboard.widthPx * scale).toInt().coerceAtLeast(1)
        val outH = (artboard.heightPx * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val androidCanvas = Canvas(bmp)
        androidCanvas.scale(scale, scale)
        val drawScope = CanvasDrawScope()
        drawScope.draw(
            density = Density(1f, 1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = ComposeCanvas(androidCanvas),
            size = Size(artboard.widthPx.toFloat(), artboard.heightPx.toFloat())
        ) {
            drawArtboardForExport(
                artboard = artboard,
                config = CanvasConfig(),
                transparentBackground = true,
                renderContext = CanvasRenderContext(mode = RenderMode.EXPORT, scale = scale)
            )
        }
        return bmp
    }

    private data class PixelStats(
        val opaqueCount: Int,
        val centroidX: Float,
        val centroidY: Float,
        val avgR: Float,
        val avgG: Float,
        val avgB: Float,
        val meanLuma: Float,
        val maxLuma: Float,
        val lumaStdDev: Float,
        val minX: Int,
        val maxX: Int,
        val minY: Int,
        val maxY: Int
    )

    private fun analyzeOpaquePixels(bmp: Bitmap, alphaThreshold: Int = 200): PixelStats {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var count = 0
        var sumX = 0.0
        var sumY = 0.0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var sumL = 0.0
        var sumL2 = 0.0
        var maxL = 0f
        var minX = w
        var maxX = -1
        var minY = h
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val c = px[row + x]
                if (Color.alpha(c) >= alphaThreshold) {
                    val r = Color.red(c).toFloat()
                    val g = Color.green(c).toFloat()
                    val b = Color.blue(c).toFloat()
                    val luma = 0.299f * r + 0.587f * g + 0.114f * b
                    count++
                    sumX += x
                    sumY += y
                    sumR += r
                    sumG += g
                    sumB += b
                    sumL += luma
                    sumL2 += luma * luma
                    if (luma > maxL) maxL = luma
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (count == 0) {
            return PixelStats(0, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0, 0, 0, 0)
        }
        val meanL = (sumL / count).toFloat()
        val variance = ((sumL2 / count) - meanL * meanL).coerceAtLeast(0.0)
        return PixelStats(
            opaqueCount = count,
            centroidX = (sumX / count).toFloat(),
            centroidY = (sumY / count).toFloat(),
            avgR = (sumR / count).toFloat(),
            avgG = (sumG / count).toFloat(),
            avgB = (sumB / count).toFloat(),
            meanLuma = meanL,
            maxLuma = maxL,
            lumaStdDev = sqrt(variance).toFloat(),
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY
        )
    }

    @Test
    fun transformAndBoundingBoxLockstep_allFourCornersScaleAndRotate() {
        val state = Layer3DGeometryEngine.applySmartDefaultTilt(
            ThreeDExtrusionState(
                enabled = true,
                mode = ThreeDMode.EXTRUDE,
                extrusionDepth = 120f,
                bevelStyle = ThreeDBevelStyle.ROUND,
                bevelWidth = 6f,
                bevelHeight = 6f,
                shadowsEnabled = false
            ),
            ThreeDMode.EXTRUDE
        )

        val originBounds = RectF(100f, 100f, 280f, 240f)
        val first = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "lockstep_shape",
            path = roundedRectPath(originBounds),
            bounds = originBounds,
            state = state,
            frontColorArgb = purpleInt,
            renderScale = 1f
        )
        assertNotNull("Initial 3D extrude render must succeed", first)
        first!!

        // Drag to all 4 canvas corners: cache must HIT (O(1) 60fps, same bitmap) AND drawLeft/drawTop must lock 1:1 to live bounds!
        val corners = listOf(
            RectF(40f, 40f, 220f, 180f),
            RectF(560f, 40f, 740f, 180f),
            RectF(40f, 560f, 220f, 700f),
            RectF(560f, 560f, 740f, 700f)
        )
        for (target in corners) {
            val moved = Layer3DGeometryEngine.renderLayer3DBitmap(
                cacheKeySeed = "lockstep_shape",
                path = roundedRectPath(target),
                bounds = target,
                state = state,
                frontColorArgb = purpleInt,
                renderScale = 1f
            )
            assertNotNull(moved)
            moved!!
            assertSame("Pure 2D translation must reuse cached 3D bitmap without mesh rebuild", first.bitmap, moved.bitmap)
            assertEquals("drawLeft must track live bounds.left 1:1", target.left - moved.padLeft, moved.drawLeft, 0.01f)
            assertEquals("drawTop must track live bounds.top 1:1", target.top - moved.padTop, moved.drawTop, 0.01f)
        }

        // Full artboard compositing proof: moving layer from (80, 90) to (480, 460) leaves ZERO ghost pixels at old spot
        // and centers the purple 3D shape strictly on the new bounding box.
        val baseLayer = LayerModel(
            id = "purple_3d_box",
            name = "Purple 3D Box",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.ROUNDED_RECT,
            transform = TransformState(posX = 80f, posY = 90f, width = 180f, height = 140f),
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = purpleArgb),
            threeD = state
        )
        val bmpBefore = renderArtboardToBitmap(ArtboardModel(widthPx = 800, heightPx = 800, layers = listOf(baseLayer)))
        val movedLayer = baseLayer.copy(
            transform = baseLayer.transform.copy(posX = 480f, posY = 460f)
        )
        val bmpAfter = renderArtboardToBitmap(ArtboardModel(widthPx = 800, heightPx = 800, layers = listOf(movedLayer)))

        val statsBefore = analyzeOpaquePixels(bmpBefore)
        val statsAfter = analyzeOpaquePixels(bmpAfter)
        assertTrue("Before move should have opaque 3D pixels", statsBefore.opaqueCount > 5000)
        assertTrue("After move should have opaque 3D pixels", statsAfter.opaqueCount > 5000)

        // Old center (170, 160) must be transparent after drag; new center (570, 530) must be opaque purple!
        assertEquals("Old center must have ZERO frozen pixels after dragging 3D layer", 0, Color.alpha(bmpAfter.getPixel(170, 160)))
        assertTrue("New center must be opaque after dragging 3D layer", Color.alpha(bmpAfter.getPixel(570, 530)) > 200)
        assertEquals("Centroid X must move by +400px in lockstep", statsBefore.centroidX + 400f, statsAfter.centroidX, 3.0f)
        assertEquals("Centroid Y must move by +370px in lockstep", statsBefore.centroidY + 370f, statsAfter.centroidY, 3.0f)

        // Scale + Rotate proof: scaled & rotated 3D layer expands pixel footprint and stays centered at new pivot
        val scaledRotated = movedLayer.copy(
            transform = movedLayer.transform.copy(width = 260f, height = 200f, rotation = 30f)
        )
        val bmpScaled = renderArtboardToBitmap(ArtboardModel(widthPx = 800, heightPx = 800, layers = listOf(scaledRotated)))
        val statsScaled = analyzeOpaquePixels(bmpScaled)
        assertTrue(
            "Scaled 3D layer must cover significantly larger area (${statsScaled.opaqueCount} vs ${statsAfter.opaqueCount})",
            statsScaled.opaqueCount > statsAfter.opaqueCount * 1.45f
        )
        assertEquals("Scaled/rotated centroid X stays anchored at bounds center", 480f + 130f, statsScaled.centroidX, 18f)
        assertEquals("Scaled/rotated centroid Y stays anchored at bounds center", 460f + 100f, statsScaled.centroidY, 18f)
    }

    @Test
    fun allFour3DModes_preservePurpleColor_andInflateAndRevolveStayCenteredAndUnclipped() {
        val bounds = RectF(160f, 160f, 340f, 340f)
        val path = roundedRectPath(bounds, cornerRadius = 32f)

        for (mode in listOf(ThreeDMode.PLANE, ThreeDMode.EXTRUDE, ThreeDMode.INFLATE, ThreeDMode.REVOLVE)) {
            val state = Layer3DGeometryEngine.applySmartDefaultTilt(
                ThreeDExtrusionState(
                    enabled = true,
                    mode = mode,
                    extrusionDepth = 64f,
                    inflateVolume = 0.85f,
                    inflateBothSides = true,
                    revolveAngleDeg = 360f,
                    shadowsEnabled = false
                ),
                mode
            )
            val rendered = Layer3DGeometryEngine.renderLayer3DBitmap(
                cacheKeySeed = "mode_test_${mode.name}",
                path = path,
                bounds = bounds,
                state = state,
                frontColorArgb = purpleInt,
                renderScale = 1f
            )
            assertNotNull("Mode $mode must render a valid bitmap", rendered)
            rendered!!
            val stats = analyzeOpaquePixels(rendered.bitmap)
            assertTrue("Mode $mode must render visible pixels (count=${stats.opaqueCount})", stats.opaqueCount > 2500)
            // Purple color preservation proof: Blue and Red dominate Green (never flat grey!)
            assertTrue(
                "Mode $mode must preserve purple fill hue (R=${stats.avgR}, G=${stats.avgG}, B=${stats.avgB})",
                stats.avgB > stats.avgG + 28f && stats.avgR > stats.avgG + 10f
            )

            // Zero edge clipping proof: outer 1px border of bitmap must be completely transparent
            val w = rendered.bitmap.width
            val h = rendered.bitmap.height
            var borderHits = 0
            for (x in 0 until w) {
                if (Color.alpha(rendered.bitmap.getPixel(x, 0)) > 10) borderHits++
                if (Color.alpha(rendered.bitmap.getPixel(x, h - 1)) > 10) borderHits++
            }
            for (y in 0 until h) {
                if (Color.alpha(rendered.bitmap.getPixel(0, y)) > 10) borderHits++
                if (Color.alpha(rendered.bitmap.getPixel(w - 1, y)) > 10) borderHits++
            }
            assertEquals("Mode $mode must NEVER clip against bitmap boundaries", 0, borderHits)

            // World-space centering proof: rendered centroid in artboard coords stays centered on bounds
            val worldCentroidX = rendered.drawLeft + stats.centroidX
            val worldCentroidY = rendered.drawTop + stats.centroidY
            assertEquals("Mode $mode world centroid X must match layer center", bounds.centerX(), worldCentroidX, 14f)
            assertEquals("Mode $mode world centroid Y must match layer center", bounds.centerY(), worldCentroidY, 14f)

            if (mode == ThreeDMode.REVOLVE) {
                val renderedW = (stats.maxX - stats.minX).toFloat()
                val renderedH = (stats.maxY - stats.minY).toFloat()
                assertTrue(
                    "Revolve width ($renderedW) must stay proportional to layer bounds (${bounds.width()}), never giant/exploded",
                    renderedW in (bounds.width() * 0.55f)..(bounds.width() * 1.45f)
                )
                assertTrue(
                    "Revolve height ($renderedH) must stay proportional to layer bounds (${bounds.height()})",
                    renderedH in (bounds.height() * 0.55f)..(bounds.height() * 1.45f)
                )
            }
        }
    }

    @Test
    fun materialPresets_produceDistinctSpecularAndReflectionSignatures() {
        val bounds = RectF(100f, 100f, 280f, 280f)
        val path = Path().apply { addOval(bounds, Path.Direction.CW) }
        val base = ThreeDExtrusionState(
            enabled = true,
            mode = ThreeDMode.INFLATE,
            rotateX = 18f,
            rotateY = 20f,
            extrusionDepth = 60f,
            inflateVolume = 0.9f,
            shadowsEnabled = false,
            lights = listOf(
                ThreeDLightItem(
                    id = "light_key",
                    enabled = true,
                    rotationDeg = 135f,
                    heightDeg = 48f,
                    intensity = 1.0f,
                    softness = 0.2f
                )
            )
        )

        val matte = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "mat_matte",
            path = path,
            bounds = bounds,
            state = base.copy(roughness = 0.85f, metallic = 0.0f, clearcoat = 0.0f),
            frontColorArgb = purpleInt
        )!!
        val glossy = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "mat_glossy",
            path = path,
            bounds = bounds,
            state = base.copy(roughness = 0.22f, metallic = 0.05f, clearcoat = 0.55f),
            frontColorArgb = purpleInt
        )!!
        val metal = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "mat_metal",
            path = path,
            bounds = bounds,
            state = base.copy(roughness = 0.32f, metallic = 0.92f, clearcoat = 0.15f),
            frontColorArgb = purpleInt
        )!!
        val glassy = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "mat_glassy",
            path = path,
            bounds = bounds,
            state = base.copy(roughness = 0.08f, metallic = 0.25f, clearcoat = 1.0f),
            frontColorArgb = purpleInt
        )!!

        val sMatte = analyzeOpaquePixels(matte.bitmap)
        val sGlossy = analyzeOpaquePixels(glossy.bitmap)
        val sMetal = analyzeOpaquePixels(metal.bitmap)
        val sGlassy = analyzeOpaquePixels(glassy.bitmap)

        assertTrue(
            "Glossy Plastic peak specular (${sGlossy.maxLuma}) must exceed Matte Clay (${sMatte.maxLuma})",
            sGlossy.maxLuma > sMatte.maxLuma + 18f
        )
        assertTrue(
            "Glassy Coat peak highlight (${sGlassy.maxLuma}) must exceed Matte Clay (${sMatte.maxLuma})",
            sGlassy.maxLuma > sMatte.maxLuma + 28f
        )
        assertTrue(
            "Brushed Metal must show higher tonal contrast (${sMetal.lumaStdDev}) or distinct reflection vs Matte Clay (${sMatte.lumaStdDev})",
            abs(sMetal.meanLuma - sMatte.meanLuma) > 8f || sMetal.lumaStdDev > sMatte.lumaStdDev + 4f
        )
    }

    @Test
    fun liveLightingAndCastShadows_produceVisibleDeltaAndUnclippedShadows() {
        val bounds = RectF(100f, 100f, 260f, 260f)
        val path = Path().apply { addOval(bounds, Path.Direction.CW) }
        val base = ThreeDExtrusionState(
            enabled = true,
            mode = ThreeDMode.INFLATE,
            rotateX = 16f,
            rotateY = 18f,
            extrusionDepth = 54f,
            inflateVolume = 0.9f,
            roughness = 0.25f,
            ambientEnabled = true,
            ambientLight = 0.22f,
            shadowsEnabled = false
        )

        // 1. Key Light OFF vs ON
        val lightOff = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "light_off",
            path = path,
            bounds = bounds,
            state = base.copy(lights = listOf(ThreeDLightItem(enabled = false, intensity = 0f))),
            frontColorArgb = purpleInt
        )!!
        val lightOn = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "light_on",
            path = path,
            bounds = bounds,
            state = base.copy(lights = listOf(ThreeDLightItem(enabled = true, rotationDeg = 135f, heightDeg = 45f, intensity = 1.2f))),
            frontColorArgb = purpleInt
        )!!
        val sOff = analyzeOpaquePixels(lightOff.bitmap)
        val sOn = analyzeOpaquePixels(lightOn.bitmap)
        assertTrue(
            "Turning Key Light ON (${sOn.meanLuma}) must dramatically brighten the 3D mesh over OFF (${sOff.meanLuma})",
            sOn.meanLuma > sOff.meanLuma + 28f
        )

        // 2. Rotating Key Light azimuth shifts highlight centroid horizontally
        val lightLeft = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "light_left",
            path = path,
            bounds = bounds,
            state = base.copy(lights = listOf(ThreeDLightItem(enabled = true, rotationDeg = 165f, heightDeg = 35f, intensity = 1.25f))),
            frontColorArgb = purpleInt
        )!!
        val lightRight = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "light_right",
            path = path,
            bounds = bounds,
            state = base.copy(lights = listOf(ThreeDLightItem(enabled = true, rotationDeg = 15f, heightDeg = 35f, intensity = 1.25f))),
            frontColorArgb = purpleInt
        )!!
        fun brightestX(bmp: Bitmap): Float {
            var sumX = 0.0
            var count = 0
            for (y in 0 until bmp.height) {
                for (x in 0 until bmp.width) {
                    val c = bmp.getPixel(x, y)
                    if (Color.alpha(c) > 220) {
                        val l = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                        if (l > 165f) {
                            sumX += x
                            count++
                        }
                    }
                }
            }
            return if (count > 0) (sumX / count).toFloat() else bmp.width * 0.5f
        }
        val hxLeft = brightestX(lightLeft.bitmap)
        val hxRight = brightestX(lightRight.bitmap)
        assertTrue(
            "Rotating Key Light from left ($hxLeft) to right ($hxRight) must shift specular highlight across the mesh",
            hxRight > hxLeft + 18f
        )

        // 3. Cast Shadows: Below Object & Behind Object render dark semi-transparent shadow pixels outside the shape
        for (pos in listOf(ThreeDShadowPosition.BELOW_OBJECT, ThreeDShadowPosition.BEHIND_OBJECT)) {
            val withShadow = Layer3DGeometryEngine.renderLayer3DBitmap(
                cacheKeySeed = "shadow_${pos.name}",
                path = path,
                bounds = bounds,
                state = base.copy(
                    mode = ThreeDMode.EXTRUDE,
                    rotateX = -20f,
                    rotateY = 25f,
                    shadowsEnabled = true,
                    shadowPosition = pos,
                    shadowDistancePx = 32f,
                    shadowSoftness = 0.35f,
                    shadowOpacity = 0.65f,
                    lights = listOf(ThreeDLightItem(enabled = true, rotationDeg = 135f, heightDeg = 45f, intensity = 1.0f))
                ),
                frontColorArgb = purpleInt
            )!!
            // Count dark translucent shadow pixels (alpha in 15..200 and dark neutral RGB)
            var shadowPixels = 0
            val bmp = withShadow.bitmap
            for (y in 0 until bmp.height) {
                for (x in 0 until bmp.width) {
                    val c = bmp.getPixel(x, y)
                    val a = Color.alpha(c)
                    if (a in 15..205 && Color.red(c) < 50 && Color.green(c) < 55 && Color.blue(c) < 70) {
                        shadowPixels++
                    }
                }
            }
            assertTrue("Shadow mode $pos must render visible cast shadow pixels (found=$shadowPixels)", shadowPixels > 250)
        }
    }

    @Test
    fun smartDefaultTilt_4xExportSharpness_andUndoCommit() {
        // 1. Smart default tilt activates from flat (0, 0, 0) but preserves manual user rotation
        val flat = ThreeDExtrusionState(enabled = false, mode = ThreeDMode.EXTRUDE, rotateX = 0f, rotateY = 0f, rotateZ = 0f)
        val tiltedExtrude = Layer3DGeometryEngine.applySmartDefaultTilt(flat, ThreeDMode.EXTRUDE)
        assertTrue("Smart default tilt must enable 3D", tiltedExtrude.enabled)
        assertTrue(
            "Smart default tilt must apply non-zero X/Y rotation on first enable",
            abs(tiltedExtrude.rotateX) > 10f && abs(tiltedExtrude.rotateY) > 10f
        )
        val manual = ThreeDExtrusionState(enabled = true, mode = ThreeDMode.EXTRUDE, rotateX = 42f, rotateY = -15f, rotateZ = 5f)
        val preserved = Layer3DGeometryEngine.applySmartDefaultTilt(manual, ThreeDMode.INFLATE)
        assertEquals(42f, preserved.rotateX, 0.01f)
        assertEquals(-15f, preserved.rotateY, 0.01f)
        assertEquals(5f, preserved.rotateZ, 0.01f)

        // 2. 4x Export produces ~4x higher resolution 3D bitmap than 1x preview
        val bounds = RectF(100f, 100f, 260f, 220f)
        val path = roundedRectPath(bounds)
        val state = tiltedExtrude.copy(extrusionDepth = 40f, shadowsEnabled = false)
        val bmp1x = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "export_scale_test",
            path = path,
            bounds = bounds,
            state = state,
            frontColorArgb = purpleInt,
            renderScale = 1f,
            isInteracting = false
        )!!
        val bmp4x = Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "export_scale_test",
            path = path,
            bounds = bounds,
            state = state,
            frontColorArgb = purpleInt,
            renderScale = 4f,
            isInteracting = false
        )!!
        assertTrue(
            "4x export bitmap (${bmp4x.bitmap.width}x${bmp4x.bitmap.height}) must be ~4x sharper than 1x (${bmp1x.bitmap.width}x${bmp1x.bitmap.height})",
            bmp4x.bitmap.width >= bmp1x.bitmap.width * 3.5f && bmp4x.bitmap.height >= bmp1x.bitmap.height * 3.5f
        )

        // 3. Committing UpdateThreeDState records exactly 1 Undo step and Undo restores previous 3D state
        val initialLayer = LayerModel(
            id = "undo_3d_layer",
            name = "Undo 3D Shape",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.ROUNDED_RECT,
            transform = TransformState(posX = 100f, posY = 100f, width = 180f, height = 140f),
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = purpleArgb)
        )
        val stateFlow = MutableStateFlow(
            WorkspaceUiState(
                document = StudioDocument(
                    artboards = listOf(ArtboardModel(id = "ab1", widthPx = 800, heightPx = 800, layers = listOf(initialLayer))),
                    selectedLayerId = initialLayer.id
                )
            )
        )
        val undoStack = ArrayDeque<StudioDocument>()
        val redoStack = ArrayDeque<StudioDocument>()
        val commitDoc: (StudioDocument, Boolean) -> Unit = { nextDoc, recordUndo ->
            if (recordUndo) {
                undoStack.addLast(stateFlow.value.document)
                redoStack.clear()
            }
            stateFlow.update {
                it.copy(
                    document = nextDoc,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty()
                )
            }
        }
        assertFalse("Fresh project should have no undo entries", stateFlow.value.canUndo)
        WorkspacePropertyIntentDelegate.handlePropertyIntent(
            intent = WorkspaceIntent.UpdateThreeDState(tiltedExtrude),
            stateFlow = stateFlow,
            commitDoc = commitDoc
        )
        assertTrue("Committing UpdateThreeDState must push 1 Undo entry", stateFlow.value.canUndo)
        assertEquals(1, undoStack.size)
        assertTrue(stateFlow.value.document.activeLayer!!.threeD.enabled)
        assertNotEquals(0f, stateFlow.value.document.activeLayer!!.threeD.rotateX)

        WorkspaceIntentDelegate.handleWorkspaceToolIntent(
            intent = WorkspaceIntent.Undo,
            stateFlow = stateFlow,
            undoStack = undoStack,
            redoStack = redoStack,
            commitDoc = commitDoc,
            onExport = {}
        )
        assertFalse("Undo must revert the 3D state cleanly", stateFlow.value.document.activeLayer!!.threeD.enabled)
    }
}
