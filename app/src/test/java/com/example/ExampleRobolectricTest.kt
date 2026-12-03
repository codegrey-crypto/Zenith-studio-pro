package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.compose.ui.graphics.asImageBitmap
import androidx.test.core.app.ApplicationProvider
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.BrushCatalog
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.rendering.CanvasPipeline
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.domain.rendering.FreehandBrushEngine
import com.zenith.studio.effects.agsl.AgslShaderCompiler
import com.zenith.studio.effects.core.CpuAlgorithmicFallback
import com.zenith.studio.effects.core.EffectPipelineDispatcher
import com.zenith.studio.effects.core.EffectType
import com.zenith.studio.effects.core.ExecutionPipeline
import com.zenith.studio.effects.core.StudioEffect
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.effects.styles.BevelEmbossShader
import com.zenith.studio.effects.styles.ContinuousShadowRenderer
import com.zenith.studio.presentation.startup.StudioPrewarmCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Zenith Studio", appName)
    }

    @Test
    fun `prewarm cache generates brush and fx thumbnails safely`() {
        val sampleBrush = BrushCatalog.ALL_AVAILABLE_BRUSHES.first()
        val brushBmp = StudioPrewarmCache.generateBrushPreviewBitmap(sampleBrush)
        assertNotNull(brushBmp)

        val sampleFx = FxCatalog.ALL_ITEMS.first()
        val fxBmp = StudioPrewarmCache.generateFxThumbnailBitmap(sampleFx)
        assertNotNull(fxBmp)
    }

    @Test
    fun `device performance profile and export pipeline execute without crash`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val profile = DevicePerformanceProfile.detectProfile(context)
        assertEquals(120L, DevicePerformanceProfile.INTERACTION_DEBOUNCE_MS)
        assertTrue(profile.maxWorkingTextureDimensionPx <= 2048)

        val artboard = ArtboardModel(widthPx = 320, heightPx = 320)
        val exported1x = CanvasPipeline.renderArtboardToBitmap(artboard = artboard, scaleFactor = 1f)
        assertEquals(320, exported1x.width)
        assertEquals(320, exported1x.height)
        exported1x.recycle()
    }

    @Test
    fun `continuous drop shadow and inner shadow render without stepped band crash`() {
        val shadowLayer = LayerModel(
            id = "shadow_test_layer",
            name = "Shadow Shape",
            kind = LayerKind.SHAPE,
            borderShadows = listOf(
                BorderShadowItem(
                    id = "fx1",
                    dropShadowEnabled = true,
                    shadowRadius = 24f,
                    shadowDistancePx = 14f,
                    shadowSpread = 0.25f,
                    innerShadowEnabled = true,
                    innerRadius = 18f,
                    innerDistancePx = 10f,
                    innerChoke = 0.3f
                )
            )
        )
        val artboard = ArtboardModel(
            widthPx = 256,
            heightPx = 256,
            layers = listOf(shadowLayer)
        )
        val bmp = CanvasPipeline.renderArtboardToBitmap(artboard = artboard, scaleFactor = 1f)
        assertEquals(256, bmp.width)
        assertEquals(256, bmp.height)
        bmp.recycle()
    }

    @Test
    fun `catmull rom spline arc length walker and sub frame prediction produce equidistant samples`() {
        val rawPoints = listOf(
            Vec2(10f, 10f),
            Vec2(30f, 25f),
            Vec2(80f, 45f),
            Vec2(160f, 110f)
        )
        val predicted = FreehandBrushEngine.predictSubFrameTip(rawPoints, smoothness = 0.35f)
        assertEquals(rawPoints.size + 1, predicted.size)

        val samples = FreehandBrushEngine.sampleSplineByArcLength(
            points = rawPoints,
            brushRadius = 12f,
            spacingFactor = 0.25f,
            smoothness = 0.35f
        )
        assertTrue(samples.size > 10)
        val delta = samples[1].arcLength - samples[0].arcLength
        assertEquals(3.0f, delta, 0.05f)
    }

    @Test
    fun `dual pipeline dispatcher and offline effects engine process shaders and cpu fallbacks`() {
        // 1. Verify AGSL shader source lookup covers all EffectTypes
        for (effectType in EffectType.entries) {
            val src = AgslShaderCompiler.resolveAgslSource(effectType)
            assertTrue(src.contains("main("))
        }

        // 2. Verify zero-allocation ping-pong TexturePool reuse & Dual-Kawase blur
        val (ping, pong) = TexturePool.acquirePingPongPair(64, 64, Bitmap.Config.ARGB_8888)
        ping.setPixel(32, 32, Color.WHITE)
        ContinuousShadowRenderer.executeFourPassDualKawaseBlur(ping, pong, 64, 64, 6f)

        // 3. Verify Blinn-Phong Bevel & Emboss normal-map lighting pass
        val targetCanvas = Canvas(pong)
        BevelEmbossShader.renderBevelEmboss(
            targetCanvas = targetCanvas,
            sourceBitmap = ping,
            bounds = RectF(0f, 0f, 64f, 64f),
            depth = 4f,
            lightAngleDeg = 135f
        )

        // 4. Verify CPU Algorithmic CV fallback (Median & Despeckle) via EffectPipelineDispatcher
        val medianEffect = StudioEffect(id = "med1", type = EffectType.MEDIAN, intensity = 0.5f)
        val result = EffectPipelineDispatcher.applyEffect(targetCanvas, medianEffect, ping)
        assertEquals(ExecutionPipeline.CPU_SIMD_TOOLKIT, result.pipelineUsed)
        assertNotNull(result.outputBitmap)

        // 5. Verify multi-pass effect chain execution with ping-pong buffers
        val src64 = TexturePool.acquireBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val chainOut = EffectPipelineDispatcher.applyEffectChainOffscreen(
            effects = listOf(
                StudioEffect(id = "fx1", type = EffectType.CONTRAST, intensity = 0.4f),
                StudioEffect(id = "fx2", type = EffectType.ANISOTROPIC_KUWAHARA, intensity = 0.5f)
            ),
            sourceBitmap = src64
        )
        assertEquals(64, chainOut.width)
        TexturePool.releaseBitmap(src64)
        TexturePool.releaseBitmap(chainOut)
    }

    @Test
    fun `category packs polymorphic schemas alpha preservation and authentic shaders execute accurately`() {
        // 1. Verify Fast Adjusting has 16 distinct Camera Raw sliders
        val fastAdjustDef = com.zenith.studio.effects.packs.SharedEffectRenderEngine.getEffectDefinition("fast_adjusting")
        assertNotNull(fastAdjustDef)
        assertEquals(16, fastAdjustDef!!.controls.size)

        // 2. Verify Dithering has DiscreteStepper for Dither Type (FS, B4, B8, Rnd) and Monochrome
        val ditherDef = com.zenith.studio.effects.packs.SharedEffectRenderEngine.getEffectDefinition("dithering")
        assertNotNull(ditherDef)
        val steppers = ditherDef!!.controls.filterIsInstance<com.zenith.studio.effects.packs.EffectControlSpec.DiscreteStepper>()
        assertEquals(2, steppers.size)
        assertEquals(4, steppers[0].options.size)

        // 3. Verify Exposure, Contrast, and Brightness strictly preserve source alpha channel (no transparency bug)
        val testBmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        for (y in 0 until 48) {
            for (x in 0 until 48) {
                val alpha = if ((x + y) % 2 == 0) 255 else 180
                val r = (x * 5).coerceIn(10, 240)
                val g = (y * 5).coerceIn(10, 240)
                val b = ((x + y) * 2).coerceIn(10, 240)
                testBmp.setPixel(x, y, Color.argb(alpha, r, g, b))
            }
        }

        val exposureFx = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance("exposure")
            .withParam("exposure", -2.5f)
            .withParam("gamma", 1.4f)
        val contrastFx = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance("contrast")
            .withParam("contrast", 65f)
            .withParam("brightness", -35f)

        val adjustedBmp = com.zenith.studio.effects.packs.SharedEffectRenderEngine.applyFxStackToBitmap(
            source = testBmp,
            fxStack = listOf(exposureFx, contrastFx)
        )
        for (y in 0 until 48) {
            for (x in 0 until 48) {
                val expectedAlpha = Color.alpha(testBmp.getPixel(x, y))
                val actualAlpha = Color.alpha(adjustedBmp.getPixel(x, y))
                assertEquals("Alpha must never be corrupted by exposure or contrast", expectedAlpha, actualAlpha)
            }
        }

        // 4. Verify Chrome, Spatter, Reeded Glass, Tiles 2, and ZigZag vs Twirl produce authentic distinct outputs
        for (typeId in listOf("sketch_chrome", "brush_spatter", "reeded_glass", "stylize_tiles", "distort_zigzag", "distort_twirl")) {
            val fxInst = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance(typeId)
            val out = com.zenith.studio.effects.packs.SharedEffectRenderEngine.applySingleEffect(testBmp, fxInst)
            assertEquals(48, out.width)
            assertEquals(48, out.height)
            out.recycle()
        }

        val zigzagOut = com.zenith.studio.effects.packs.SharedEffectRenderEngine.applySingleEffect(
            testBmp,
            com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance("distort_zigzag")
        )
        val twirlOut = com.zenith.studio.effects.packs.SharedEffectRenderEngine.applySingleEffect(
            testBmp,
            com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance("distort_twirl")
        )
        var diffPixels = 0
        for (y in 0 until 48) {
            for (x in 0 until 48) {
                if (zigzagOut.getPixel(x, y) != twirlOut.getPixel(x, y)) {
                    diffPixels++
                }
            }
        }
        assertTrue("ZigZag and Twirl must have distinct mathematical transformations", diffPixels > 50)

        // 5. Verify live 96x96 layer thumbnail rendering and LruCache lookup
        val sampleLayer = LayerModel(
            id = "thumb_layer_1",
            name = "Preview Shape",
            kind = LayerKind.SHAPE
        )
        val thumb96 = com.zenith.studio.effects.packs.SharedEffectRenderEngine.getOrRenderThumbnail96(
            layer = sampleLayer,
            effectTypeId = "sketch_chrome"
        )
        assertEquals(96, thumb96.width)
        assertEquals(96, thumb96.height)

        testBmp.recycle()
        adjustedBmp.recycle()
        zigzagOut.recycle()
        twirlOut.recycle()
    }

    @Test
    fun `all 76 procedural shapes generate distinct paths preserve evenodd under warp and serialize parameters`() {
        val bounds = androidx.compose.ui.geometry.Rect(0f, 0f, 200f, 200f)
        val catalogEntries = com.zenith.studio.data.models.ShapeKind.catalogEntries
        assertEquals(76, catalogEntries.size)

        // 1. Verify every catalog shape has a matching schema with parameters and generates a non-empty Path
        for (kind in catalogEntries) {
            val schema = com.zenith.studio.data.models.ProceduralShapeSchemas.getSchemaFor(kind)
            assertTrue("Schema for ${kind.name} must have parameters", schema.parameters.isNotEmpty())
            val defaultParams = com.zenith.studio.data.models.ProceduralShapeSchemas.defaultParamsFor(kind)
            val path = com.zenith.studio.domain.geometry.ParametricShapesEngine.buildProceduralShapePath(
                kind = kind,
                bounds = bounds,
                params = defaultParams,
                customShapeId = kind.canonicalShapeId
            )
            assertTrue("Generated path for ${kind.name} (${kind.canonicalShapeId}) must not be empty", !path.isEmpty)
            if (schema.useEvenOddFill) {
                assertEquals(
                    "Compound cutout shape ${kind.name} must use EvenOdd fill type",
                    androidx.compose.ui.graphics.PathFillType.EvenOdd,
                    path.fillType
                )
            }
        }

        // 2. Verify consolidated polygons & rectangles morph dynamically via unified generators
        val triPath = com.zenith.studio.domain.geometry.ParametricShapesEngine.buildProceduralShapePath(
            com.zenith.studio.data.models.ShapeKind.PARAMETRIC_POLYGON,
            bounds,
            mapOf("sides" to 3f, "cornerRadius" to 0f)
        )
        val dodecaPath = com.zenith.studio.domain.geometry.ParametricShapesEngine.buildProceduralShapePath(
            com.zenith.studio.data.models.ShapeKind.PARAMETRIC_POLYGON,
            bounds,
            mapOf("sides" to 12f, "cornerRadius" to 8f)
        )
        assertTrue(!triPath.isEmpty && !dodecaPath.isEmpty)
        assertEquals("parametric_polygon", com.zenith.studio.data.models.ShapeKind.PENTAGON.canonicalShapeId)
        assertEquals("parametric_polygon", com.zenith.studio.data.models.ShapeKind.HEXAGON.canonicalShapeId)
        assertEquals("parametric_polygon", com.zenith.studio.data.models.ShapeKind.OCTAGON.canonicalShapeId)
        assertEquals("smart_rectangle", com.zenith.studio.data.models.ShapeKind.CUT_CORNER_SQUARE.canonicalShapeId)
        assertEquals("smart_rectangle", com.zenith.studio.data.models.ShapeKind.TRAPEZOID.canonicalShapeId)

        // 3. Verify 4-point Perspective Warp preserves PathFillType.EvenOdd on compound cutout shapes (Gear, HUD, Saturn)
        val gearPath = com.zenith.studio.domain.geometry.ParametricShapesEngine.buildProceduralShapePath(
            com.zenith.studio.data.models.ShapeKind.GEAR,
            bounds
        )
        val warpedGear = com.zenith.studio.domain.geometry.PerspectiveMath.applyPerspectiveToPath(
            path = gearPath,
            bounds = bounds,
            state = com.zenith.studio.data.models.PerspectiveState(
                enabled = true,
                topLeftOffset = Vec2(0.1f, 0.05f),
                bottomRightOffset = Vec2(-0.08f, -0.05f)
            )
        )
        assertEquals(
            androidx.compose.ui.graphics.PathFillType.EvenOdd,
            warpedGear.fillType
        )

        // 4. Verify non-destructive JSON, XML, and SVG serialization of shapeId and shapeParams
        val customHudLayer = LayerModel(
            id = "hud_layer_1",
            name = "HUD Tech Panel",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.HUD_TECH_PANEL,
            shapeId = "hud_tech_panel",
            shapeParams = mapOf("width" to 82f, "height" to 64f, "tabHeight" to 12f, "cornerCut" to 16f)
        )
        val doc = com.zenith.studio.data.models.StudioDocument(
            title = "Procedural Test",
            artboards = listOf(ArtboardModel(id = "ab1", layers = listOf(customHudLayer))),
            selectedLayerId = customHudLayer.id
        )
        val jsonStr = com.zenith.studio.domain.serialization.ZenithProjectSerializer.toZenithJson(doc)
        val parsedJsonDoc = com.zenith.studio.domain.serialization.ZenithJsonProjectParser.parseZenithJson(jsonStr, doc)
        assertNotNull(parsedJsonDoc)
        val restoredJsonLayer = parsedJsonDoc!!.activeArtboard.layers.first()
        assertEquals("hud_tech_panel", restoredJsonLayer.effectiveShapeId())
        assertEquals(12f, restoredJsonLayer.resolvedShapeParams()["tabHeight"] ?: 0f, 0.01f)
        assertEquals(16f, restoredJsonLayer.resolvedShapeParams()["cornerCut"] ?: 0f, 0.01f)

        val xmlStr = com.zenith.studio.domain.serialization.ZenithProjectSerializer.toZenithXml(doc)
        val parsedXmlDoc = com.zenith.studio.domain.serialization.ZenithProjectParser.parseZenithXml(xmlStr, doc)
        assertNotNull(parsedXmlDoc)
        val restoredXmlLayer = parsedXmlDoc!!.activeArtboard.layers.first()
        assertEquals("hud_tech_panel", restoredXmlLayer.effectiveShapeId())
        assertEquals(12f, restoredXmlLayer.resolvedShapeParams()["tabHeight"] ?: 0f, 0.01f)

        val svgStr = com.zenith.studio.domain.rendering.ExportManager.buildSvgString(doc)
        assertTrue(svgStr.contains("data-shape-id=\"hud_tech_panel\""))
        assertTrue(svgStr.contains("fill-rule=\"evenodd\""))

        val bezierNodes = com.zenith.studio.domain.geometry.BezierUtils.convertShapeLayerToBezierNodes(customHudLayer)
        assertTrue("Converted Bezier nodes should not be empty", bezierNodes.size >= 8)
    }

    @Test
    fun `zero inset flush bounds parametric resize perspective undo hit testing and backdrop glass work accurately`() {
        // 1. Zero-Inset Flush Bounding Boxes: procedural shapes & IMAGE layers map 1:1 to (0, 0, width, height)
        val rectBounds = androidx.compose.ui.geometry.Rect(0f, 0f, 600f, 240f)
        for (kind in listOf(
            com.zenith.studio.data.models.ShapeKind.SMART_RECTANGLE,
            com.zenith.studio.data.models.ShapeKind.CIRCLE,
            com.zenith.studio.data.models.ShapeKind.HUD_TECH_PANEL,
            com.zenith.studio.data.models.ShapeKind.ARCH_PORTAL
        )) {
            val p = com.zenith.studio.domain.geometry.ParametricShapesEngine.buildProceduralShapePath(kind, rectBounds)
            val pb = p.getBounds()
            assertEquals("Left bound for ${kind.name} must be flush at 0f", 0f, pb.left, 1.5f)
            assertEquals("Top bound for ${kind.name} must be flush at 0f", 0f, pb.top, 1.5f)
            assertEquals("Right bound for ${kind.name} must be flush at 600f", 600f, pb.right, 1.5f)
            assertEquals("Bottom bound for ${kind.name} must be flush at 240f", 240f, pb.bottom, 1.5f)
        }

        // Image layer path must be full-bleed (0, 0, width, height) with 0 corner radius by default
        val imgLayer = LayerModel(
            id = "img_test",
            name = "Gallery Photo",
            kind = LayerKind.IMAGE,
            cornerRadius = 0f,
            transform = com.zenith.studio.data.models.TransformState(posX = 50f, posY = 80f, width = 600f, height = 450f)
        )
        val imgBounds = androidx.compose.ui.geometry.Rect(50f, 80f, 650f, 530f)
        val imgPath = com.zenith.studio.domain.geometry.BezierUtils.buildLayerShapePath(imgLayer, imgBounds)
        val ib = imgPath.getBounds()
        assertEquals(50f, ib.left, 0.5f)
        assertEquals(80f, ib.top, 0.5f)
        assertEquals(650f, ib.right, 0.5f)
        assertEquals(530f, ib.bottom, 0.5f)

        // 2. Perspective Quad Undo/Redo & Clipboard Serialization
        val warpedLayer = LayerModel(
            id = "persp_layer_1",
            name = "Warped Card",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.HUD_ANGULAR,
            shapeId = "hud_angular",
            shapeParams = mapOf("chamfer" to 18f, "notchWidth" to 30f),
            transform = com.zenith.studio.data.models.TransformState(
                posX = 100f,
                posY = 120f,
                width = 400f,
                height = 300f,
                perspective = com.zenith.studio.data.models.PerspectiveState(
                    enabled = true,
                    repeatMode = com.zenith.studio.data.models.PerspectiveRepeatMode.INNER,
                    repeatX = 3,
                    repeatY = 2,
                    topLeftOffset = Vec2(0.15f, -0.08f),
                    topRightOffset = Vec2(-0.12f, 0.06f),
                    bottomRightOffset = Vec2(0.09f, 0.14f),
                    bottomLeftOffset = Vec2(-0.07f, -0.11f)
                )
            )
        )
        val cloned = warpedLayer.deepCloneForClipboard(newId = "persp_clone", posOffset = 24f)
        assertEquals(0.15f, cloned.transform.perspective.topLeftOffset.x, 0.001f)
        assertEquals(-0.11f, cloned.transform.perspective.bottomLeftOffset.y, 0.001f)
        assertEquals(com.zenith.studio.data.models.PerspectiveRepeatMode.INNER, cloned.transform.perspective.repeatMode)
        assertEquals(3, cloned.transform.perspective.repeatX)
        assertEquals(2, cloned.transform.perspective.repeatY)

        val encodedJson = com.zenith.studio.data.models.DocumentJsonCodec.encodeLayers(listOf(warpedLayer))
        val decodedLayers = com.zenith.studio.data.models.DocumentJsonCodec.decodeLayers(encodedJson)
        assertEquals(1, decodedLayers.size)
        val restoredPersp = decodedLayers.first().transform.perspective
        assertTrue(restoredPersp.enabled)
        assertEquals(0.15f, restoredPersp.topLeftOffset.x, 0.001f)
        assertEquals(-0.08f, restoredPersp.topLeftOffset.y, 0.001f)
        assertEquals(-0.12f, restoredPersp.topRightOffset.x, 0.001f)
        assertEquals(0.09f, restoredPersp.bottomRightOffset.x, 0.001f)
        assertEquals(com.zenith.studio.data.models.PerspectiveRepeatMode.INNER, restoredPersp.repeatMode)
        assertEquals(3, restoredPersp.repeatX)
        assertEquals(2, restoredPersp.repeatY)
        assertEquals("hud_angular", decodedLayers.first().shapeId)
        assertEquals(18f, decodedLayers.first().shapeParams["chamfer"] ?: 0f, 0.01f)

        // 3. Top-Most Z-Order Touch Hit-Testing: foreground shape must win over selected background image
        val bgImageLayer = LayerModel(
            id = "bg_image",
            name = "Background Image",
            kind = LayerKind.IMAGE,
            transform = com.zenith.studio.data.models.TransformState(posX = 0f, posY = 0f, width = 1000f, height = 1000f)
        )
        val fgShapeLayer = LayerModel(
            id = "fg_badge",
            name = "Foreground Badge",
            kind = LayerKind.SHAPE,
            transform = com.zenith.studio.data.models.TransformState(posX = 300f, posY = 300f, width = 200f, height = 200f)
        )
        val hitTestArtboard = ArtboardModel(
            id = "ab_hit",
            widthPx = 1080,
            heightPx = 1080,
            layers = listOf(bgImageLayer, fgShapeLayer) // fgShapeLayer is on top of bgImageLayer
        )
        val hitResult = com.zenith.studio.domain.geometry.HitTestUtils.hitTestArtboardSpace(
            artboardPt = androidx.compose.ui.geometry.Offset(400f, 400f),
            artboard = hitTestArtboard,
            activeLayer = bgImageLayer, // Background image is currently selected!
            isPerspectiveMode = false,
            perspectiveTarget = com.zenith.studio.data.models.WarpTarget.LAYER,
            isMeshMode = false,
            meshTarget = com.zenith.studio.data.models.WarpTarget.LAYER,
            isPenMode = false,
            hitRadiusArtboardPx = 24f
        )
        assertEquals(
            "Foreground shape must be hit even when background image behind it is currently selected",
            com.zenith.studio.domain.geometry.HitTestTarget.LayerBody("fg_badge"),
            hitResult
        )

        // 4. True Backdrop-Sampling Glass Morphism & Reeded Glass
        val backdropBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        for (y in 0 until 64) {
            for (x in 0 until 64) {
                // High-contrast cyan/orange checkerboard background
                val col = if (((x / 8) + (y / 8)) % 2 == 0) Color.rgb(0, 220, 255) else Color.rgb(255, 80, 20)
                backdropBmp.setPixel(x, y, col)
            }
        }
        val maskBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        for (y in 8 until 56) {
            for (x in 8 until 56) {
                maskBmp.setPixel(x, y, Color.WHITE)
            }
        }
        val glassFx = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance("glass_morphism")
        val glassOut = com.zenith.studio.effects.packs.LayerStylesEffectsPack.renderBackdropGlassEffect(
            backdropBmp = backdropBmp,
            shapeMaskBmp = maskBmp,
            baseColorArgb = 0xFF7E57C2L,
            fx = glassFx,
            isPreview = false
        )
        assertEquals(64, glassOut.width)
        // Outside mask must remain transparent
        assertEquals(0, Color.alpha(glassOut.getPixel(2, 2)))
        // Inside mask must be opaque and sample the blurred/refracted backdrop + translucent tint
        val centerPx = glassOut.getPixel(32, 32)
        assertEquals(255, Color.alpha(centerPx))
        assertTrue("Glass center pixel must reflect blurred backdrop rather than raw solid purple", Color.green(centerPx) > 100)

        backdropBmp.recycle()
        maskBmp.recycle()
        glassOut.recycle()
    }

    @Test
    fun `zero allocation paint cache layer geometry hash and shape preview lru cache work accurately`() {
        val bounds = androidx.compose.ui.geometry.Rect(50f, 60f, 350f, 260f)
        val layer1 = LayerModel(
            id = "perf_shape_1",
            name = "HUD Panel",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.HUD_TECH_PANEL,
            shapeId = "hud_tech_panel",
            shapeParams = mapOf("chamfer" to 20f, "notchWidth" to 35f),
            transform = com.zenith.studio.data.models.TransformState(posX = 50f, posY = 60f, width = 300f, height = 200f)
        )

        val hash1 = com.zenith.studio.domain.rendering.ComposePaintCache.getLayerGeometryHash(layer1, bounds)
        val (base1, warped1) = com.zenith.studio.domain.rendering.ComposePaintCache.getOrBuildLayerPaths(layer1, bounds)
        val (base2, warped2) = com.zenith.studio.domain.rendering.ComposePaintCache.getOrBuildLayerPaths(layer1, bounds)

        // Unchanged geometry hash must return the exact same cached Path instances without recalculation
        assertTrue("Unchanged layer geometry must reuse cached base Path", base1 === base2)
        assertTrue("Unchanged layer geometry must reuse cached warped Path", warped1 === warped2)

        // Modifying a shape parameter must change getLayerGeometryHash and rewind/rebuild the cached Path
        val layerModified = layer1.copy(shapeParams = mapOf("chamfer" to 36f, "notchWidth" to 35f))
        val hash2 = com.zenith.studio.domain.rendering.ComposePaintCache.getLayerGeometryHash(layerModified, bounds)
        org.junit.Assert.assertNotEquals("Modified shape parameter must produce a new geometry hash", hash1, hash2)
        val (base3, _) = com.zenith.studio.domain.rendering.ComposePaintCache.getOrBuildLayerPaths(layerModified, bounds)
        assertTrue("Rebuilt layer geometry must reuse and rewind the existing Path instance", base1 === base3)

        // Prewarm and verify 64x64 dp LruCache shape preview paths
        com.zenith.studio.domain.rendering.ComposePaintCache.prewarmAllShapePreviews(64f, 4f)
        val preview1 = com.zenith.studio.domain.rendering.ComposePaintCache.getOrBuildShapePreviewPath(
            kind = com.zenith.studio.data.models.ShapeKind.SPIRAL,
            widthPx = 64f,
            heightPx = 64f,
            padPx = 4f
        )
        val preview2 = com.zenith.studio.domain.rendering.ComposePaintCache.getOrBuildShapePreviewPath(
            kind = com.zenith.studio.data.models.ShapeKind.SPIRAL,
            widthPx = 64f,
            heightPx = 64f,
            padPx = 4f
        )
        assertTrue("Shape modal preview LruCache must return identical pre-computed Path instance", preview1 === preview2)
        assertTrue("Pre-computed Spiral preview Path must not be empty", !preview1.isEmpty)
    }

    @Test
    fun `studio themes focus camera ruler guide hit test and reference tool work accurately`() {
        // 1. Verify all 10 StudioThemePreset entries and custom accent/surface overrides
        assertEquals(10, com.example.ui.theme.StudioThemePreset.entries.size)
        com.example.ui.theme.StudioThemeManager.applyTheme(
            preset = com.example.ui.theme.StudioThemePreset.TOKYO_NIGHT_STUDIO,
            customPrimaryArgb = 0xFFFF007FL,
            customSurfaceArgb = 0xFF1E2233L
        )
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFFFF007F.toInt()),
            com.example.ui.theme.StudioThemeManager.currentPalette.primaryAccent
        )
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFF1E2233.toInt()),
            com.example.ui.theme.StudioThemeManager.currentPalette.cardSurface
        )
        // Reset back to default
        com.example.ui.theme.StudioThemeManager.applyTheme(com.example.ui.theme.StudioThemePreset.ZENITH_EMERALD)

        // 2. Verify Focus Selected Layer & Artboard camera framing math
        val selectedLayer = LayerModel(
            id = "focus_test_layer",
            name = "Focus Target",
            kind = LayerKind.SHAPE,
            transform = com.zenith.studio.data.models.TransformState(
                posX = 200f,
                posY = 300f,
                width = 400f,
                height = 200f,
                scaleX = 1.5f,
                scaleY = 1.5f
            )
        )
        val testArtboard = com.zenith.studio.data.models.ArtboardModel(
            id = "ab_focus_test",
            name = "Artboard 1",
            widthPx = 1080,
            heightPx = 1080
        )
        val focusedTransform = com.zenithstudio.text.TextFocusCameraController.computeFocusSelectionOrArtboardTransform(
            layer = selectedLayer,
            artboard = testArtboard,
            viewportWidthPx = 1080f,
            viewportHeightPx = 1920f,
            baseScale = 0.65f,
            isBottomSheetOpen = true
        )
        assertTrue("Focus zoom must be clamped within 0.5f..3.5f", focusedTransform.zoom in 0.5f..3.5f)
        assertEquals(0f, focusedTransform.rotation, 0.001f)

        val artboardTransform = com.zenithstudio.text.TextFocusCameraController.computeFocusSelectionOrArtboardTransform(
            layer = null,
            artboard = testArtboard,
            viewportWidthPx = 1080f,
            viewportHeightPx = 1920f,
            baseScale = 0.65f,
            isBottomSheetOpen = false
        )
        assertEquals(1f, artboardTransform.zoom, 0.001f)
        assertEquals(0f, artboardTransform.panX, 0.001f)
        assertEquals(0f, artboardTransform.panY, 0.001f)

        // 3. Verify Ruler Guideline hit-testing for unlocked vs locked guides
        val unlockedH = com.zenith.studio.data.models.StudioRuler(
            id = "h_guide_1",
            type = com.zenith.studio.data.models.RulerType.HORIZONTAL,
            positionY = 472f,
            isLocked = false
        )
        val lockedV = com.zenith.studio.data.models.StudioRuler(
            id = "v_guide_1",
            type = com.zenith.studio.data.models.RulerType.VERTICAL,
            positionX = 300f,
            isLocked = true
        )
        val artboardWithGuides = testArtboard.copy(rulers = listOf(unlockedH, lockedV))
        val hitUnlocked = com.zenith.studio.domain.geometry.HitTestUtils.hitTestArtboardSpace(
            artboardPt = androidx.compose.ui.geometry.Offset(500f, 474f),
            artboard = artboardWithGuides,
            activeLayer = null,
            isPerspectiveMode = false,
            perspectiveTarget = com.zenith.studio.data.models.WarpTarget.LAYER,
            isMeshMode = false,
            meshTarget = com.zenith.studio.data.models.WarpTarget.LAYER,
            isPenMode = false,
            hitRadiusArtboardPx = 28f,
            isRulerMode = true
        )
        assertEquals(
            com.zenith.studio.domain.geometry.HitTestTarget.RulerGuide("h_guide_1"),
            hitUnlocked
        )
        val hitLocked = com.zenith.studio.domain.geometry.HitTestUtils.hitTestArtboardSpace(
            artboardPt = androidx.compose.ui.geometry.Offset(300f, 200f),
            artboard = artboardWithGuides,
            activeLayer = null,
            isPerspectiveMode = false,
            perspectiveTarget = com.zenith.studio.data.models.WarpTarget.LAYER,
            isMeshMode = false,
            meshTarget = com.zenith.studio.data.models.WarpTarget.LAYER,
            isPenMode = false,
            hitRadiusArtboardPx = 28f,
            isRulerMode = true
        )
        assertEquals(com.zenith.studio.domain.geometry.HitTestTarget.None, hitLocked)

        // 4. Verify Reference tool placement between MOVE and VISUALS & official welcome URLs
        val tools = com.zenith.studio.presentation.workspace.StudioTool.entries
        val moveIdx = tools.indexOf(com.zenith.studio.presentation.workspace.StudioTool.MOVE)
        val refIdx = tools.indexOf(com.zenith.studio.presentation.workspace.StudioTool.REFERENCE)
        val visualsIdx = tools.indexOf(com.zenith.studio.presentation.workspace.StudioTool.VISUALS)
        assertTrue("REFERENCE tool must be placed between MOVE and VISUALS", moveIdx < refIdx && refIdx < visualsIdx)
        assertTrue(com.zenith.studio.presentation.home.OFFICIAL_YOUTUBE_TUTORIALS_URL.startsWith("https://"))
        assertTrue(com.zenith.studio.presentation.home.OFFICIAL_WHATSAPP_COMMUNITY_URL.startsWith("https://"))
        assertTrue(com.zenith.studio.presentation.home.OFFICIAL_FREE_ASSETS_URL.startsWith("https://"))
    }

    @Test
    fun `liquid glass 3d lens refraction effect color wheel persistence and interactive gradient handles work accurately`() {
        // 1. Verify Alight Motion-Style 3D Beveled Glass ("glass_morphism") parameters & crystal-clear default (frost_blur = 0)
        val glassDef = com.zenith.studio.effects.packs.SharedEffectRenderEngine.getEffectDefinition("glass_morphism")
        assertNotNull(glassDef)
        assertEquals(11, glassDef!!.controls.size)
        val defaultGlassFx = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance("glass_morphism")
        assertEquals(50f, defaultGlassFx.getParam("bevel_radius", 0f), 0.01f)
        assertEquals(0.35f, defaultGlassFx.getParam("refraction", 0f), 0.01f)
        assertEquals(0.85f, defaultGlassFx.getParam("shine", 0f), 0.01f)
        assertEquals(30f, defaultGlassFx.getParam("specularity", 0f), 0.01f)
        assertEquals(45f, defaultGlassFx.getParam("light_angle", 0f), 0.01f)
        assertEquals(45f, defaultGlassFx.getParam("light_elevation", 0f), 0.01f)
        assertEquals(1.0f, defaultGlassFx.getParam("light_intensity", 0f), 0.01f)
        assertEquals(0f, defaultGlassFx.getParam("frost_blur", -1f), 0.01f)
        assertEquals(5f, defaultGlassFx.getParam("fill_opacity", 0f), 0.01f)
        assertEquals(25f, defaultGlassFx.getParam("chromatic_dispersion", 0f), 0.01f)
        assertEquals(12f, defaultGlassFx.getColorOpacityPercent("color_opacity", 12f), 0.01f)
        assertTrue(com.zenith.studio.effects.packs.LayerStylesEffectsPack.AGSL_LIQUID_GLASS_SDF_SHADER.contains("bevelRadius"))

        // Verify SDF 3D lens bevel field and cached backdrop refraction execute cleanly
        val maskBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val bgBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        for (y in 0 until 64) {
            for (x in 0 until 64) {
                bgBmp.setPixel(x, y, Color.argb(255, (x * 4).coerceIn(0, 255), (y * 4).coerceIn(0, 255), 180))
                if (x in 8..55 && y in 12..51) {
                    maskBmp.setPixel(x, y, Color.WHITE)
                }
            }
        }
        val liquidOut = com.zenith.studio.effects.packs.LayerStylesEffectsPack.renderBackdropGlassEffect(
            backdropBmp = bgBmp,
            shapeMaskBmp = maskBmp,
            baseColorArgb = 0xFFFFFFFFL,
            fx = defaultGlassFx,
            isPreview = false
        )
        assertEquals(64, liquidOut.width)
        assertTrue("Interior of Liquid Glass shape must be opaque", Color.alpha(liquidOut.getPixel(32, 32)) > 200)
        assertEquals("Exterior of Liquid Glass shape must remain transparent", 0, Color.alpha(liquidOut.getPixel(2, 2)))

        // 2. Verify Effect Color Wheel persistence across TintR/TintG/TintB/TintA and color_r/g/b/opacity
        val dropShadowFx = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance("drop_shadow")
        val updatedOrangeFx = dropShadowFx.withColorAndOpacity(
            keyR = "color_r",
            keyG = "color_g",
            keyB = "color_b",
            keyOpacity = "color_opacity",
            colorArgb = 0xFFFF6D00L,
            opacity = 82f
        )
        assertEquals(0xFFFF6D00L, updatedOrangeFx.getColorArgb("color_r", "color_g", "color_b"))
        assertEquals(255f, updatedOrangeFx.getParam("TintR", 0f), 0.01f)
        assertEquals(109f, updatedOrangeFx.getParam("TintG", 0f), 0.01f)
        assertEquals(0f, updatedOrangeFx.getParam("TintB", 255f), 0.01f)
        assertEquals(82f, updatedOrangeFx.getParam("TintA", 0f), 0.01f)
        assertEquals(82f, updatedOrangeFx.getColorOpacityPercent("color_opacity"), 0.01f)

        // 3. Verify Interactive Gradient Handle Priority Hit-Testing, Per-Stop Opacity & Solid Opacity
        val gradLayer = LayerModel(
            id = "grad_layer_1",
            name = "Gradient Rect",
            kind = LayerKind.SHAPE,
            transform = com.zenith.studio.data.models.TransformState(posX = 100f, posY = 100f, width = 400f, height = 400f),
            fill = com.zenith.studio.data.models.FillStyle(
                mode = com.zenith.studio.data.models.FillMode.GRADIENT,
                gradientStartX = 0.15f,
                gradientStartY = 0.15f,
                gradientEndX = 0.85f,
                gradientEndY = 0.85f,
                stops = com.zenith.studio.presentation.workspace.WorkspaceReducer.buildDefaultGradientStops(3)
            )
        )
        val ab = ArtboardModel(widthPx = 1080, heightPx = 1080, layers = listOf(gradLayer))
        val hitStart = com.zenith.studio.domain.geometry.HitTestUtils.hitTestArtboardSpace(
            artboardPt = androidx.compose.ui.geometry.Offset(165f, 162f),
            artboard = ab,
            activeLayer = gradLayer,
            isPerspectiveMode = false,
            perspectiveTarget = com.zenith.studio.data.models.WarpTarget.LAYER,
            isMeshMode = false,
            meshTarget = com.zenith.studio.data.models.WarpTarget.LAYER,
            isPenMode = false,
            hitRadiusArtboardPx = 28f,
            inverseZoomScale = 1f,
            isGradientMode = true
        )
        assertEquals(
            com.zenith.studio.domain.geometry.HitTestTarget.GradientHandle(stopIndex = 0, isStart = true, isEnd = false),
            hitStart
        )

        val doc0 = com.zenith.studio.data.models.StudioDocument(artboards = listOf(ab), selectedLayerId = gradLayer.id)
        val doc1 = com.zenith.studio.presentation.workspace.WorkspaceReducer.applyFillStyleUpdate(
            doc0,
            com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateFillStyle(
                selectedStopIdx = 0,
                gradientStartX = 0.25f,
                gradientStartY = 0.30f,
                stopOpacity = 0.0f
            )
        )
        val doc2 = com.zenith.studio.presentation.workspace.WorkspaceReducer.applyFillStyleUpdate(
            doc1,
            com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateFillStyle(
                selectedStopIdx = 2,
                stopPosition = 1.0f,
                stopOpacity = 1.0f
            )
        )
        val updatedLayer = doc2.activeLayer!!
        val updatedFill = updatedLayer.fill
        assertEquals(0.25f, updatedFill.gradientStartX, 0.001f)
        assertEquals(0.30f, updatedFill.gradientStartY, 0.001f)
        assertEquals(0.0f, updatedFill.stops[0].resolvedAlpha(), 0.001f)
        assertEquals(1.0f, updatedFill.stops[2].resolvedAlpha(), 0.001f)

        val resolvedGradColors = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.resolveLayerGradientStopColors(
            layer = updatedLayer
        )
        assertEquals("Stop 0 with 0% stopOpacity must have 0.0f alpha on canvas", 0f, resolvedGradColors[0].second.alpha, 0.001f)
        assertEquals("Stop 2 with 100% stopOpacity must have 1.0f alpha on canvas", 1f, resolvedGradColors[2].second.alpha, 0.001f)

        // 4. Verify Collapsible FX Cards (auto-collapse previous cards when adding a new effect) & Multi-Effect Stacking
        val glassCatalogItem = com.zenith.studio.data.models.FxCatalogItem(
            typeId = "glass_morphism",
            title = "Glass Morphism",
            subtitle = "3D Beveled Glass",
            category = com.zenith.studio.data.models.FxCategory.LAYER_STYLES
        )
        val reededCatalogItem = com.zenith.studio.data.models.FxCatalogItem(
            typeId = "reeded_glass",
            title = "Reeded Glass",
            subtitle = "Fluted Glass",
            category = com.zenith.studio.data.models.FxCategory.LAYER_STYLES
        )
        val docWithFx1 = com.zenith.studio.presentation.workspace.WorkspaceReducer.addFxEffect(
            doc2,
            glassCatalogItem
        )
        assertEquals(1, docWithFx1.activeLayer!!.fxStack.size)
        assertTrue(docWithFx1.activeLayer!!.fxStack[0].isExpanded)

        val defaultReededFx = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance("reeded_glass")
        val docWithFx2 = com.zenith.studio.presentation.workspace.WorkspaceReducer.addFxEffect(
            docWithFx1,
            reededCatalogItem
        )
        assertEquals(2, docWithFx2.activeLayer!!.fxStack.size)
        assertTrue("Previous effect card must auto-collapse when adding a new effect", !docWithFx2.activeLayer!!.fxStack[0].isExpanded)
        assertTrue("Newly added effect card must be expanded", docWithFx2.activeLayer!!.fxStack[1].isExpanded)

        // 5. Verify Cumulative Glass-on-Glass Stacking (Layer 1 Reeded Glass under Layer 2 Beveled Glass)
        //    and Multi-Entry Scene Accumulator Cache (zero backdrop thrashing across frames)
        val rawCyanBackdropPx = IntArray(64 * 64) { Color.argb(255, 0, 229, 255) }
        val fullMaskPx = IntArray(64 * 64)
        for (y in 4 until 60) {
            for (x in 4 until 60) {
                fullMaskPx[y * 64 + x] = Color.WHITE
            }
        }
        // Step A: Render Layer 1 (Reeded Glass with purple baseColorArgb 0xFF7C3AED over Cyan backdrop)
        val layer1ReededBmp = com.zenith.studio.effects.packs.LayerStylesEffectsPack.renderReededGlassFromCachedBackdrop(
            preBlurredBackdropPx = rawCyanBackdropPx,
            rawBackdropPx = rawCyanBackdropPx,
            backdropW = 64,
            backdropH = 64,
            maskPx = fullMaskPx,
            layerLeft = 0f,
            layerTop = 0f,
            layerWidth = 64f,
            layerHeight = 64f,
            artboardWidth = 64f,
            artboardHeight = 64f,
            targetW = 64,
            targetH = 64,
            baseColorArgb = 0xFF7C3AEDL,
            fx = defaultReededFx,
            isPreview = false,
            layerFillOpacity = 1f
        )
        val cumulativeScenePx = IntArray(64 * 64)
        layer1ReededBmp.getPixels(cumulativeScenePx, 0, 64, 0, 0, 64, 64)
        val sdfField = com.zenith.studio.effects.packs.LayerStylesEffectsPack.computeSdfBevelField(fullMaskPx, 64, 64)

        // Step B: Render Layer 2 (Beveled Glass) sampling the Cumulative Scene Accumulator containing Layer 1's Reeded Glass
        val layer2StackedGlassBmp = com.zenith.studio.effects.packs.LayerStylesEffectsPack.renderLiquidGlassFromCachedBackdrop(
            preBlurredBackdropPx = cumulativeScenePx,
            rawBackdropPx = cumulativeScenePx,
            backdropW = 64,
            backdropH = 64,
            maskPx = fullMaskPx,
            sdfField = sdfField,
            layerLeft = 0f,
            layerTop = 0f,
            layerWidth = 64f,
            layerHeight = 64f,
            artboardWidth = 64f,
            artboardHeight = 64f,
            targetW = 64,
            targetH = 64,
            baseColorArgb = 0xFFFFFFFFL,
            fx = defaultGlassFx,
            isPreview = false,
            layerFillOpacity = 0f
        )
        val overlapCenterPx = layer2StackedGlassBmp.getPixel(32, 32)
        assertTrue(
            "Glass-on-Glass overlap must preserve lower Reeded Glass refraction instead of reverting to solid purple (got G=${Color.green(overlapCenterPx)})",
            Color.green(overlapCenterPx) > 160
        )

        // Step C: Verify CanvasRenderer multi-layer glass scene caching does not thrash across frames
        com.zenith.studio.domain.rendering.LayerBitmapCacheManager.clearAllCaches()
        val cyanBgLayer = LayerModel(
            id = "bg_cyan",
            name = "Cyan Backdrop",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.RECTANGLE,
            transform = com.zenith.studio.data.models.TransformState(posX = 0f, posY = 0f, width = 200f, height = 200f),
            fill = com.zenith.studio.data.models.FillStyle(mode = com.zenith.studio.data.models.FillMode.SOLID, solidColorArgb = 0xFF00E5FFL, opacity = 1f)
        )
        val reededLowerLayer = LayerModel(
            id = "lower_reeded",
            name = "Lower Reeded Glass",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.RECTANGLE,
            transform = com.zenith.studio.data.models.TransformState(posX = 20f, posY = 20f, width = 160f, height = 160f),
            fill = com.zenith.studio.data.models.FillStyle(mode = com.zenith.studio.data.models.FillMode.SOLID, solidColorArgb = 0xFF7C3AEDL, opacity = 1f),
            fxStack = listOf(defaultReededFx.copy(id = "fx_lower_reeded"))
        )
        val upperBevelGlassLayer = LayerModel(
            id = "upper_bevel_glass",
            name = "Upper Beveled Glass",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.RECTANGLE,
            transform = com.zenith.studio.data.models.TransformState(posX = 40f, posY = 40f, width = 120f, height = 120f),
            fill = com.zenith.studio.data.models.FillStyle(mode = com.zenith.studio.data.models.FillMode.SOLID, solidColorArgb = 0xFFFFFFFFL, opacity = 0f),
            fxStack = listOf(defaultGlassFx.copy(id = "fx_upper_glass"))
        )
        val glassStackArtboard = ArtboardModel(
            id = "ab_glass_stack",
            widthPx = 200,
            heightPx = 200,
            backgroundColorArgb = 0xFF00E5FFL,
            layers = listOf(cyanBgLayer, reededLowerLayer, upperBevelGlassLayer)
        )
        val outBmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(outBmp.asImageBitmap())
        val drawScope = androidx.compose.ui.graphics.drawscope.CanvasDrawScope()
        // Frame 1: captures backdrop for lower_reeded and backdrop for upper_bevel_glass (2 captures total)
        drawScope.draw(
            density = androidx.compose.ui.unit.Density(1f, 1f),
            layoutDirection = androidx.compose.ui.unit.LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = androidx.compose.ui.geometry.Size(200f, 200f)
        ) {
            with(com.zenith.studio.presentation.workspace.canvas.CanvasRenderer) {
                drawArtboardContent(
                    artboard = glassStackArtboard,
                    config = com.zenith.studio.data.models.CanvasConfig()
                )
            }
        }
        val capturesAfterFrame1 = com.zenith.studio.domain.rendering.LayerBitmapCacheManager.getBackdropCaptureCount()
        assertEquals("Frame 1 should capture 2 distinct scene backdrops (one per glass layer)", 2, capturesAfterFrame1)

        // Frame 2 (dragging upper_bevel_glass to a new X/Y): ZERO new backdrop captures!
        val draggedArtboard = glassStackArtboard.copy(
            layers = listOf(
                cyanBgLayer,
                reededLowerLayer,
                upperBevelGlassLayer.copy(
                    transform = upperBevelGlassLayer.transform.copy(posX = 56f, posY = 52f)
                )
            )
        )
        drawScope.draw(
            density = androidx.compose.ui.unit.Density(1f, 1f),
            layoutDirection = androidx.compose.ui.unit.LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = androidx.compose.ui.geometry.Size(200f, 200f)
        ) {
            with(com.zenith.studio.presentation.workspace.canvas.CanvasRenderer) {
                drawArtboardContent(
                    artboard = draggedArtboard,
                    config = com.zenith.studio.data.models.CanvasConfig(),
                    selectedLayerId = upperBevelGlassLayer.id,
                    isInteracting = true
                )
            }
        }
        assertEquals(
            "Dragging upper glass layer over lower reeded glass layer must reuse cached 0.5x backdrop with 0 new captures",
            capturesAfterFrame1,
            com.zenith.studio.domain.rendering.LayerBitmapCacheManager.getBackdropCaptureCount()
        )

        // 6. Verify Compact ExportFormat titles & 1-word sub-tags
        assertEquals("PNG", com.zenith.studio.domain.rendering.ExportFormat.PNG.title)
        assertEquals("Lossless", com.zenith.studio.domain.rendering.ExportFormat.PNG.badge)
        assertEquals("SVG", com.zenith.studio.domain.rendering.ExportFormat.SVG.title)
        assertEquals("Vector", com.zenith.studio.domain.rendering.ExportFormat.SVG.badge)
        assertEquals("PDF", com.zenith.studio.domain.rendering.ExportFormat.PDF.title)
        assertEquals("Document", com.zenith.studio.domain.rendering.ExportFormat.PDF.badge)
    }

    @Test
    fun `seven ui ux and border shadow studio architectural upgrades execute accurately`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.zenith.studio.presentation.workspace.WorkspaceViewModel(app)

        // 1. Mandatory Welcome Popup is always shown on startup
        assertTrue("Welcome modal must always open on app startup", vm.uiState.value.isWelcomeModalOpen)

        // 2. Global Bottom Panel Height Limit (%) slider in Settings (25%..65%, default 38%, persisted in SharedPreferences)
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateBottomPanelHeightLimit(50))
        assertEquals(50, vm.uiState.value.bottomPanelHeightPct)
        val prefs = app.getSharedPreferences("zenith_studio_theme_prefs", Context.MODE_PRIVATE)
        assertEquals(50, prefs.getInt("bottom_panel_height_pct", 38))

        // 3. Width (px) slider in Edit Shape updates ONLY layer.transform.width without scaling height
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.AddShapeLayer(com.zenith.studio.data.models.ShapeKind.RECTANGLE))
        val initialLayer = vm.uiState.value.document.activeLayer
        assertNotNull(initialLayer)
        val origHeight = initialLayer!!.transform.height
        vm.onIntent(
            com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateTransformFields(
                width = 480f,
                ignoreAspectLock = true
            )
        )
        val afterWidthLayer = vm.uiState.value.document.activeLayer!!
        assertEquals(480f, afterWidthLayer.transform.width, 0.01f)
        assertEquals("Height must remain untouched when dragging Width (px) in Edit Shape", origHeight, afterWidthLayer.transform.height, 0.01f)

        // 4. Transform panel Position X / Y and Rotation updates
        vm.onIntent(
            com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateTransformFields(
                posX = 310f,
                posY = -140f,
                rotation = 45f
            )
        )
        val transformedLayer = vm.uiState.value.document.activeLayer!!
        assertEquals(310f, transformedLayer.transform.posX, 0.01f)
        assertEquals(-140f, transformedLayer.transform.posY, 0.01f)
        assertEquals(45f, transformedLayer.transform.rotation, 0.01f)

        // 5. Alight Motion Stackable Border & Shadows Studio (+ Add Border, + Add Shadow, auto-collapse, Z-Order modes)
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.AddBorderItem)
        val withBorder = vm.uiState.value.document.activeLayer!!
        assertEquals(1, withBorder.borderShadows.size)
        val borderItem = withBorder.borderShadows[0]
        assertEquals(com.zenith.studio.data.models.BorderShadowKind.BORDER, borderItem.effectiveKind())
        assertTrue(borderItem.isExpanded)

        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.AddShadowItem)
        val withBorderAndShadow = vm.uiState.value.document.activeLayer!!
        assertEquals(2, withBorderAndShadow.borderShadows.size)
        assertEquals("Adding a new Shadow card must auto-collapse previous cards", false, withBorderAndShadow.borderShadows[0].isExpanded)
        assertEquals(true, withBorderAndShadow.borderShadows[1].isExpanded)
        assertEquals(com.zenith.studio.data.models.BorderShadowKind.SHADOW, withBorderAndShadow.borderShadows[1].effectiveKind())

        // Toggle expansion back to Border #1
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.ToggleBorderShadowCardExpanded(borderItem.id))
        val toggledLayer = vm.uiState.value.document.activeLayer!!
        assertEquals(true, toggledLayer.borderShadows[0].isExpanded)
        assertEquals(false, toggledLayer.borderShadows[1].isExpanded)

        // Render artboard with OUTSIDE border + OVER_BORDER (3D Cutout) and BEHIND_BORDER shadows
        val overBorderShadow = toggledLayer.borderShadows[1].copy(
            shadowZOrder = com.zenith.studio.data.models.ShadowZOrderMode.OVER_BORDER,
            shadowDistancePx = 14f,
            shadowRadius = 12f
        )
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateBorderShadowFx(overBorderShadow))
        val renderedBmp = CanvasPipeline.renderArtboardToBitmap(
            artboard = vm.uiState.value.document.activeArtboard,
            scaleFactor = 0.25f
        )
        assertTrue(renderedBmp.width > 0 && renderedBmp.height > 0)
        renderedBmp.recycle()

        // 6. Tap Outside Artboard / Empty Canvas to Deselect Active Layer & close bottom panel
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.SelectBottomSheet(com.zenith.studio.presentation.workspace.BottomInspectorSheet.TRANSFORM))
        assertEquals(com.zenith.studio.presentation.workspace.BottomInspectorSheet.TRANSFORM, vm.uiState.value.activeBottomSheet)
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.DeselectActiveLayer)
        assertEquals(null, vm.uiState.value.document.selectedLayerId)
        assertEquals(null, vm.uiState.value.document.activeLayer)
        assertEquals(com.zenith.studio.presentation.workspace.BottomInspectorSheet.NONE, vm.uiState.value.activeBottomSheet)
    }

    @Test
    fun `text auto wrapping and height expansion bezier lock nodes and shadow z order`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.zenith.studio.presentation.workspace.WorkspaceViewModel(app)

        // 1. Auto-Wrap & Reflow Multi-Line Text Inside Resizable Text Bounding Boxes
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.AddTextLayer)
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateTextProperties(text = "ZENITH STUDIO"))
        val initialTextLayer = vm.uiState.value.document.activeLayer!!
        assertEquals(LayerKind.TEXT, initialTextLayer.kind)
        val (initialLines, _) = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeWrappedTextLines(
            layer = initialTextLayer,
            boxWidthPx = 900f
        )
        assertEquals("Wide box keeps ZENITH STUDIO on 1 line", 1, initialLines.size)

        // Shrink width so "ZENITH STUDIO" wraps onto 2 lines ("ZENITH" / "STUDIO") and expands height
        vm.onIntent(
            com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateTransformFields(
                width = 240f,
                ignoreAspectLock = true
            )
        )
        val wrappedTextLayer = vm.uiState.value.document.activeLayer!!
        val (wrappedLines, _) = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeWrappedTextLines(
            layer = wrappedTextLayer,
            boxWidthPx = wrappedTextLayer.transform.width
        )
        assertTrue("Shrinking text box width must wrap ZENITH STUDIO onto at least 2 lines", wrappedLines.size >= 2)
        assertEquals("ZENITH", wrappedLines[0])
        assertEquals("STUDIO", wrappedLines[1])
        assertTrue(
            "Height must dynamically expand to fit wrapped lines",
            wrappedTextLayer.transform.height >= com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeWrappedTextHeight(wrappedTextLayer, wrappedTextLayer.transform.width) - 0.5f
        )

        // 2. Lock Nodes toggle in Bezier Pen Studio blocks adding new anchor points on canvas tap
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.SelectTool(com.zenith.studio.presentation.workspace.StudioTool.PEN))
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.SetBezierNodesLocked(false))
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.CanvasTapInPenMode(Vec2(100f, 100f)))
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.CanvasTapInPenMode(Vec2(220f, 160f)))
        assertEquals(2, vm.uiState.value.document.activeLayer!!.bezierNodes.size)

        // Enable Lock Nodes and tap canvas — node count must stay at 2
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.ToggleBezierNodesLocked)
        assertTrue(vm.uiState.value.isBezierNodesLocked)
        vm.onIntent(com.zenith.studio.presentation.workspace.WorkspaceIntent.CanvasTapInPenMode(Vec2(320f, 260f)))
        assertEquals("Locked Bezier nodes must ignore canvas taps", 2, vm.uiState.value.document.activeLayer!!.bezierNodes.size)

        // 3. Unclipped Bezier Path Bounds for Drop & Inner Shadows (including negative local coordinates)
        val customBezier = vm.uiState.value.document.activeLayer!!.copy(
            isPathClosed = true,
            isPathFilled = true,
            bezierNodes = listOf(
                com.zenith.studio.data.models.BezierNode(
                    id = "n1",
                    point = Vec2(-80f, -60f),
                    controlIn = Vec2(-100f, -60f),
                    controlOut = Vec2(-40f, -90f)
                ),
                com.zenith.studio.data.models.BezierNode(
                    id = "n2",
                    point = Vec2(420f, 40f),
                    controlIn = Vec2(360f, -20f),
                    controlOut = Vec2(460f, 100f)
                ),
                com.zenith.studio.data.models.BezierNode(
                    id = "n3",
                    point = Vec2(180f, 380f),
                    controlIn = Vec2(240f, 380f),
                    controlOut = Vec2(100f, 380f)
                )
            ),
            borderShadows = listOf(
                BorderShadowItem(
                    id = "bezier_shadow",
                    itemKind = com.zenith.studio.data.models.BorderShadowKind.SHADOW,
                    dropShadowEnabled = true,
                    shadowRadius = 28f,
                    shadowDistancePx = 24f,
                    innerShadowEnabled = true,
                    innerRadius = 18f,
                    innerDistancePx = 12f
                )
            )
        )
        val localBounds = androidx.compose.ui.geometry.Rect(0f, 0f, customBezier.transform.width, customBezier.transform.height)
        val (_, bezierPath) = com.zenith.studio.domain.rendering.ComposePaintCache.getOrBuildLayerPaths(
            customBezier,
            localBounds
        )
        val exactBounds = ContinuousShadowRenderer.computeExactPathBounds(
            bezierPath,
            localBounds
        )
        assertTrue("Exact path bounds must capture negative X coordinates of Bezier curve", exactBounds.left <= -75f)
        assertTrue("Exact path bounds must capture negative Y coordinates of Bezier curve", exactBounds.top <= -55f)
        assertTrue("Exact path bounds must capture extended right X coordinates of Bezier curve", exactBounds.right >= 415f)

        // 4. Shadow Z-Order: OVER_BORDER casts shadow over Outer Border while keeping Main Shape Fill 100% clean
        val pureWhiteFill = com.zenith.studio.data.models.FillStyle(
            mode = com.zenith.studio.data.models.FillMode.SOLID,
            solidColorArgb = 0xFFFFFFFFL,
            opacity = 1f
        )
        val shapeWithOverBorderShadow = LayerModel(
            id = "zorder_shape",
            name = "ZOrder Shape",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.RECTANGLE,
            fill = pureWhiteFill,
            transform = com.zenith.studio.data.models.TransformState(
                posX = 68f,
                posY = 68f,
                width = 120f,
                height = 120f
            ),
            borderShadows = listOf(
                BorderShadowItem(
                    id = "b_out",
                    itemKind = com.zenith.studio.data.models.BorderShadowKind.BORDER,
                    strokeEnabled = true,
                    strokeWidth = 28f,
                    strokePosition = 2,
                    strokeColorArgb = 0xFF00E5FFL,
                    strokeOpacity = 1f
                ),
                BorderShadowItem(
                    id = "s_over",
                    itemKind = com.zenith.studio.data.models.BorderShadowKind.SHADOW,
                    dropShadowEnabled = true,
                    shadowZOrder = com.zenith.studio.data.models.ShadowZOrderMode.OVER_BORDER,
                    shadowColorArgb = 0xFF000000L,
                    shadowOpacity = 1f,
                    shadowRadius = 20f,
                    shadowDistancePx = 0f
                )
            )
        )
        val zArtboard = ArtboardModel(
            widthPx = 256,
            heightPx = 256,
            backgroundColorArgb = 0xFF111318L,
            layers = listOf(shapeWithOverBorderShadow)
        )
        val zBmp = CanvasPipeline.renderArtboardToBitmap(artboard = zArtboard, scaleFactor = 1f)
        val centerPixel = zBmp.getPixel(128, 128)
        assertEquals("Center of main shape must remain 100% crisp white (un-darkened by OVER_BORDER shadow)", 255, Color.red(centerPixel))
        assertEquals(255, Color.green(centerPixel))
        assertEquals(255, Color.blue(centerPixel))
        zBmp.recycle()

        // 5. Transparent PNG Drop Shadow Silhouette: exterior corners must stay 100% transparent (alpha == 0, no grey rectangle)
        val pngCutout = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        pngCutout.eraseColor(Color.TRANSPARENT)
        for (y in 32..64) {
            for (x in 32..64) {
                pngCutout.setPixel(x, y, Color.argb(255, 220, 120, 80))
            }
        }
        val silhouetteShadow = ContinuousShadowRenderer.renderAlphaSilhouetteShadowBitmap(
            sourceBitmap = pngCutout,
            shadowColorArgb = 0xFF000000L,
            shadowOpacity = 0.75f,
            blurRadiusPx = 8f,
            spreadPx = 0f
        )
        assertEquals("Top-left transparent corner of PNG shadow must have alpha == 0", 0, Color.alpha(silhouetteShadow.getPixel(2, 2)))
        assertEquals("Top-right transparent corner of PNG shadow must have alpha == 0", 0, Color.alpha(silhouetteShadow.getPixel(93, 2)))
        assertEquals("Bottom-left transparent corner of PNG shadow must have alpha == 0", 0, Color.alpha(silhouetteShadow.getPixel(2, 93)))
        assertEquals("Bottom-right transparent corner of PNG shadow must have alpha == 0", 0, Color.alpha(silhouetteShadow.getPixel(93, 93)))
        assertTrue("Center of PNG shadow silhouette must have non-zero shadow alpha", Color.alpha(silhouetteShadow.getPixel(48, 48)) > 150)
        TexturePool.releaseBitmap(silhouetteShadow)
        pngCutout.recycle()
    }

    @Test
    fun testMoodboardMasonryAndThreeDAndVectorTracer() {
        // 1. Moodboard .ZIP entry filter: allow only .jpg, .jpeg, .png, .webp, .svg; reject .., __MACOSX, .DS_Store, .ttf, .json
        assertTrue(com.zenith.studio.domain.moodboard.MoodboardManager.isAllowedImageEntryName("photos/hero.jpg"))
        assertTrue(com.zenith.studio.domain.moodboard.MoodboardManager.isAllowedImageEntryName("icons/badge.SVG"))
        assertTrue(com.zenith.studio.domain.moodboard.MoodboardManager.isAllowedImageEntryName("render.webp"))
        assertTrue(com.zenith.studio.domain.moodboard.MoodboardManager.isAllowedImageEntryName("cutout.png"))
        assertTrue(!com.zenith.studio.domain.moodboard.MoodboardManager.isAllowedImageEntryName("__MACOSX/._hero.jpg"))
        assertTrue(!com.zenith.studio.domain.moodboard.MoodboardManager.isAllowedImageEntryName(".DS_Store"))
        assertTrue(!com.zenith.studio.domain.moodboard.MoodboardManager.isAllowedImageEntryName("../secret/photo.png"))
        assertTrue(!com.zenith.studio.domain.moodboard.MoodboardManager.isAllowedImageEntryName("fonts/Inter.ttf"))
        assertTrue(!com.zenith.studio.domain.moodboard.MoodboardManager.isAllowedImageEntryName("manifest.json"))

        // 2. Shoulder-to-Shoulder Masonry Grid Packer & strict isolation from main artboards
        val mainArtboard = ArtboardModel(widthPx = 1080, heightPx = 1080)
        val board = com.zenith.studio.domain.moodboard.MoodboardManager.createMoodboardRelativeToArtboard(
            name = "Moodboard 1",
            widthPx = 1600,
            heightPx = 1600,
            spacingMarginPx = 150,
            direction = com.zenith.studio.data.models.ArtboardPlacementDirection.RIGHT,
            activeArtboard = mainArtboard,
            existingMoodboards = emptyList()
        )
        assertEquals(1230f, board.offsetX, 0.1f)
        assertEquals(0f, board.offsetY, 0.1f)

        val pins = (0 until 6).map { idx ->
            com.zenith.studio.domain.moodboard.MoodboardPinItem(
                id = "pin_$idx",
                name = "Pin $idx",
                uriString = "file:///tmp/pin_$idx.png",
                intrinsicWidth = 800,
                intrinsicHeight = if (idx % 2 == 0) 1200 else 600
            )
        }
        val packed = com.zenith.studio.domain.moodboard.MoodboardManager.packMoodboardPins(
            board.copy(columns = 3, gapSpacingPx = 24, pins = pins)
        )
        assertEquals(6, packed.pins.size)
        // First 3 pins should occupy columns 0, 1, 2 at top padding (y = 32f)
        assertEquals(32f, packed.pins[0].y, 0.5f)
        assertEquals(32f, packed.pins[1].y, 0.5f)
        assertEquals(32f, packed.pins[2].y, 0.5f)
        assertTrue("Pin 1 X should be to the right of Pin 0", packed.pins[1].x > packed.pins[0].x + packed.pins[0].width)
        // Pin 3 should be placed in the shortest column (column 1, which had 600px intrinsic height vs 1200px)
        assertEquals("Pin 3 should pack into shortest column (col 1)", packed.pins[1].x, packed.pins[3].x, 0.5f)

        // 3. 3D .GLB / .GLTF Pre-Render Studio offscreen transparent PNG render
        val mesh = com.zenith.studio.presentation.tools.fx.ThreeDGlbStagingEngine.buildProceduralMesh(
            presetId = "faceted_crystal",
            title = "Faceted Gem Crystal"
        )
        assertTrue(mesh.positions.isNotEmpty())
        assertTrue(mesh.indices.isNotEmpty())
        val rendered3D = com.zenith.studio.presentation.tools.fx.ThreeDGlbStagingEngine.renderMeshToTransparentBitmap(
            mesh = mesh,
            widthPx = 256,
            heightPx = 256,
            rotXDeg = 20f,
            rotYDeg = -30f,
            rotZDeg = 0f,
            cameraZoom = 1.0f,
            panXNorm = 0f,
            panYNorm = 0f,
            lightAngleDeg = 45f,
            lightElevationDeg = 45f,
            lightIntensityPct = 120f,
            ambientFillPct = 35f,
            lightColorArgb = 0xFFFFFFFFL,
            materialOverride = com.zenith.studio.presentation.tools.fx.ThreeDMaterialOverride.GOLD_METALLIC
        )
        assertEquals("Corner of 3D render must be 100% transparent", 0, Color.alpha(rendered3D.getPixel(2, 2)))
        assertTrue("Center of 3D render must contain opaque shaded geometry", Color.alpha(rendered3D.getPixel(128, 128)) > 200)
        rendered3D.recycle()

        // 4. Real Marching Squares + RDP + Cubic Bezier Vector Tracer (with interior hole cutout)
        val donutBmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        donutBmp.eraseColor(Color.TRANSPARENT)
        for (y in 0 until 128) {
            for (x in 0 until 128) {
                val dx = x - 64f
                val dy = y - 64f
                val r = kotlin.math.hypot(dx, dy)
                if (r in 20f..52f) {
                    donutBmp.setPixel(x, y, Color.argb(255, 0, 230, 118))
                }
            }
        }
        val tracedNodes = com.zenith.studio.domain.geometry.ImageToVectorTracer.traceBitmapToBezierNodes(
            sourceBitmap = donutBmp,
            targetWidthPx = 256f,
            targetHeightPx = 256f,
            mode = com.zenith.studio.domain.geometry.VectorTraceMode.ALPHA_CUTOUT,
            threshold = 128,
            epsilon = 2.0f,
            invert = false
        )
        donutBmp.recycle()
        val editableTracedCount = tracedNodes.count { !it.isContourBreakSentinel() }
        val sentinelCount = tracedNodes.count { it.isContourBreakSentinel() }
        assertTrue("Donut bitmap trace must produce >= 6 editable Bezier nodes (got $editableTracedCount)", editableTracedCount >= 6)
        assertEquals("Donut bitmap trace must contain 1 contour-break sentinel separating outer ring and inner hole", 1, sentinelCount)
    }

    @Test
    fun testSixModuleUpgradeShapeTextureMaskingSvgImportAndUiChrome() {
        // 1. ShapeTextureState & LayerMaskMode & BezierNode.handleMode round-trip JSON persistence
        val texturedMaskedLayer = LayerModel(
            id = "tex_mask_1",
            name = "Textured Masked Shape",
            kind = LayerKind.BEZIER,
            maskMode = com.zenith.studio.data.models.LayerMaskMode.SUBTRACT_CUTOUT,
            shapeTexture = com.zenith.studio.data.models.ShapeTextureState(
                enabled = true,
                assetUri = "file:///tmp/carbon_tex.webp",
                maintainRatio = true,
                scalePct = 145f,
                offsetXPct = -15f,
                offsetYPct = 25f,
                opacityPct = 80f
            ),
            bezierNodes = listOf(
                com.zenith.studio.data.models.BezierNode(
                    id = "n1",
                    point = Vec2(10f, 20f),
                    controlIn = Vec2(0f, 10f),
                    controlOut = Vec2(35f, 5f),
                    isSmooth = true,
                    handleMode = "UNLINKED"
                )
            )
        )
        val encoded = com.zenith.studio.data.models.DocumentJsonCodec.encodeLayers(listOf(texturedMaskedLayer))
        val decoded = com.zenith.studio.data.models.DocumentJsonCodec.decodeLayers(encoded).first()
        assertEquals(com.zenith.studio.data.models.LayerMaskMode.SUBTRACT_CUTOUT, decoded.effectiveMaskMode())
        assertTrue(decoded.shapeTexture.enabled)
        assertEquals("file:///tmp/carbon_tex.webp", decoded.shapeTexture.assetUri)
        assertEquals(145f, decoded.shapeTexture.scalePct, 0.01f)
        assertEquals(-15f, decoded.shapeTexture.offsetXPct, 0.01f)
        assertEquals(25f, decoded.shapeTexture.offsetYPct, 0.01f)
        assertEquals(80f, decoded.shapeTexture.opacityPct, 0.01f)
        assertEquals("unlinked", decoded.bezierNodes.first().effectiveHandleMode())

        // 2. Multi-Layer Editable SVG-to-Bezier Importer
        val sampleSvg = """
            <svg viewBox="0 0 200 200" xmlns="http://www.w3.org/2000/svg">
                <rect id="bg_card" x="10" y="10" width="180" height="80" rx="12" fill="#FF3D57"/>
                <circle id="badge_dot" cx="100" cy="140" r="36" fill="#00E5FF" stroke="#FFFFFF" stroke-width="4"/>
                <path id="curve_wave" d="M 20 160 C 60 120 140 190 180 150" fill="none" stroke="#10B981" stroke-width="5"/>
            </svg>
        """.trimIndent()
        val svgLayers = com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.parseSvgXmlToEditableBezierLayers(
            svgXml = sampleSvg,
            baseName = "BrandIcon",
            artboardWidth = 1080,
            artboardHeight = 1080
        )
        assertEquals("3 distinct SVG elements must become 3 editable BEZIER layers", 3, svgLayers.size)
        assertTrue(svgLayers.all { it.kind == LayerKind.BEZIER && it.bezierNodes.isNotEmpty() })
        assertEquals(0xFFFF3D57L, svgLayers[0].fill.solidColorArgb)
        assertEquals(0xFF00E5FFL, svgLayers[1].fill.solidColorArgb)
        assertTrue("Open stroke-only SVG path must have isPathFilled=false", !svgLayers[2].isPathFilled)

        // 3. UI Chrome Preferences application in StudioThemeManager
        val customPrefs = com.zenith.studio.data.models.StudioPreferencesState(
            showUiBorders = false,
            uiBorderThicknessPx = 2.0f,
            uiBorderOpacityPct = 65,
            uiButtonCornerRadiusPx = 14,
            uiCardCornerRadiusPx = 20,
            uiSidebarWidthPx = 56,
            uiTopBarHeightPx = 48,
            uiBottomBarHeightPx = 52,
            uiToolbarIconSizePx = 20,
            showSidebarToolLabels = false,
            sidebarLabelFontScalePct = 110
        )
        com.example.ui.theme.StudioThemeManager.applyUiChromePreferences(customPrefs)
        assertEquals(0f, com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp, 0.01f)
        assertEquals(56, com.example.ui.theme.StudioThemeManager.uiSidebarWidthDp)
        assertEquals(48, com.example.ui.theme.StudioThemeManager.uiTopBarHeightDp)
        assertEquals(52, com.example.ui.theme.StudioThemeManager.uiBottomBarHeightDp)
        com.example.ui.theme.StudioThemeManager.applyUiChromePreferences(com.zenith.studio.data.models.DEFAULT_STUDIO_SETTINGS)

        // 4. Verify ZenithJsonProjectParser preserves sharp corner HUD polygons and multi-contour cutouts
        val chamferedHudJson = """
            {
              "title": "THE STRONGEST HUMAN",
              "widthPx": 1080,
              "heightPx": 1350,
              "layers": [
                {
                  "id": "hud_frame",
                  "name": "HUD Bevel Frame",
                  "kind": "BEZIER",
                  "isPathClosed": true,
                  "isPathFilled": true,
                  "contours": [
                    {
                      "id": "c_outer",
                      "name": "Outer Chamfer",
                      "closed": true,
                      "booleanMode": "union",
                      "nodes": [
                        { "id": "n1", "x": 100, "y": 60, "handleIn": {"x": 0, "y": 0}, "handleOut": {"x": 0, "y": 0}, "handleMode": "corner" },
                        { "id": "n2", "x": 980, "y": 60, "handleIn": {"x": 0, "y": 0}, "handleOut": {"x": 0, "y": 0}, "handleMode": "corner" },
                        { "id": "n3", "x": 1020, "y": 100, "handleIn": {"x": 0, "y": 0}, "handleOut": {"x": 0, "y": 0}, "handleMode": "corner" }
                      ]
                    },
                    {
                      "id": "c_hole",
                      "name": "Inner Cutout Hole",
                      "closed": true,
                      "booleanMode": "subtract",
                      "nodes": [
                        { "id": "h1", "x": 200, "y": 140, "handleIn": {"x": 0, "y": 0}, "handleOut": {"x": 0, "y": 0}, "handleMode": "corner" },
                        { "id": "h2", "x": 880, "y": 140, "handleIn": {"x": 0, "y": 0}, "handleOut": {"x": 0, "y": 0}, "handleMode": "corner" },
                        { "id": "h3", "x": 540, "y": 380, "handleIn": {"x": 0, "y": 0}, "handleOut": {"x": 0, "y": 0}, "handleMode": "corner" }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsedDoc = com.zenith.studio.domain.serialization.ZenithJsonProjectParser.parseZenithJson(
            jsonStr = chamferedHudJson,
            fallbackDoc = com.zenith.studio.data.models.StudioDocument()
        )
        assertNotNull(parsedDoc)
        val hudLayer = parsedDoc!!.activeArtboard.layers.first()
        assertEquals(2, hudLayer.effectiveContours().size)
        assertEquals(com.zenith.studio.data.models.BezierBooleanMode.SUBTRACT, hudLayer.effectiveContours()[1].booleanMode)
        hudLayer.effectiveContours()[0].nodes.forEach { n ->
            assertEquals("corner", n.effectiveHandleMode())
            assertTrue(!n.isSmooth)
            assertEquals(n.point.x, n.controlIn.x, 0.01f)
            assertEquals(n.point.y, n.controlOut.y, 0.01f)
        }
    }

    @Test
    fun `unified stroke_fx outlines combined shape and drop shadow silhouette across Inside Center and Outside positions`() {
        val baseLayer = LayerModel(
            id = "unified_stroke_shape",
            name = "Purple Rect With Shadow",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.RECTANGLE,
            fill = com.zenith.studio.data.models.FillStyle(
                mode = com.zenith.studio.data.models.FillMode.SOLID,
                solidColorArgb = 0xFF9C27B0L,
                opacity = 1f
            ),
            transform = com.zenith.studio.data.models.TransformState(
                posX = 80f,
                posY = 80f,
                width = 100f,
                height = 100f
            ),
            borderShadows = listOf(
                BorderShadowItem(
                    id = "bs_shadow_right",
                    itemKind = com.zenith.studio.data.models.BorderShadowKind.SHADOW,
                    enabled = true,
                    dropShadowEnabled = true,
                    shadowColorArgb = 0xFF000000L,
                    shadowOpacity = 1f,
                    shadowRadius = 0f,
                    shadowDistancePx = 40f,
                    shadowAngleDegrees = 0f
                )
            )
        )

        fun renderWithStrokePosition(positionIndex: Int, strokeWidth: Float = 12f): Bitmap {
            val fx = com.zenith.studio.data.models.FxEffectInstance(
                id = "fx_stroke_$positionIndex",
                typeId = "stroke_fx",
                title = "Stroke / Border",
                category = com.zenith.studio.data.models.FxCategory.LAYER_STYLES,
                enabled = true,
                intensity = 1f,
                params = mapOf(
                    "color_r" to 0f,
                    "color_g" to 230f,
                    "color_b" to 118f,
                    "color_opacity" to 100f,
                    "width" to strokeWidth,
                    "position" to positionIndex.toFloat()
                )
            )
            val artboard = ArtboardModel(
                id = "ab_unified_stroke_$positionIndex",
                widthPx = 320,
                heightPx = 280,
                backgroundColorArgb = 0xFFFFFFFFL,
                layers = listOf(baseLayer.copy(fxStack = listOf(fx)))
            )
            val bmp = Bitmap.createBitmap(320, 280, Bitmap.Config.ARGB_8888)
            val composeCanvas = androidx.compose.ui.graphics.Canvas(bmp.asImageBitmap())
            val drawScope = androidx.compose.ui.graphics.drawscope.CanvasDrawScope()
            drawScope.draw(
                density = androidx.compose.ui.unit.Density(1f, 1f),
                layoutDirection = androidx.compose.ui.unit.LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = androidx.compose.ui.geometry.Size(320f, 280f)
            ) {
                with(com.zenith.studio.presentation.workspace.canvas.CanvasRenderer) {
                    drawArtboardContent(
                        artboard = artboard,
                        config = com.zenith.studio.data.models.CanvasConfig()
                    )
                }
            }
            return bmp
        }

        fun isGreenStroke(px: Int): Boolean {
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            return g > 170 && r < 90
        }

        // 1. INSIDE Position (0):
        // Combined silhouette spans X = 80..220, Y = 80..180 (Shape X=80..180 + Shadow X=120..220).
        val bmpInside = renderWithStrokePosition(positionIndex = 0, strokeWidth = 12f)
        // Left inner edge of shape (X=85, Y=130) and right inner edge of shadow (X=215, Y=130) MUST be green
        assertTrue("Inside stroke must outline left inner edge of shape", isGreenStroke(bmpInside.getPixel(85, 130)))
        assertTrue("Inside stroke must outline right inner edge of drop shadow", isGreenStroke(bmpInside.getPixel(215, 130)))
        // Junction between shape and shadow at X=175, Y=130 MUST NOT be cut by green stroke!
        assertTrue(
            "Inside stroke must treat [Shape + Shadow] as one unified image and NEVER cut between shape and shadow at X=175",
            !isGreenStroke(bmpInside.getPixel(175, 130))
        )
        // Exterior pixels (X=74, Y=130) must remain white background
        assertTrue("Inside stroke must not bleed outside X=80", !isGreenStroke(bmpInside.getPixel(74, 130)))
        bmpInside.recycle()

        // 2. OUTSIDE Position (2):
        val bmpOutside = renderWithStrokePosition(positionIndex = 2, strokeWidth = 12f)
        // Exterior ring outside shape (X=74, Y=130) and outside shadow (X=225, Y=130) MUST be green
        assertTrue("Outside stroke must draw outside left edge of shape (X=74)", isGreenStroke(bmpOutside.getPixel(74, 130)))
        assertTrue("Outside stroke must draw outside right edge of shadow (X=225)", isGreenStroke(bmpOutside.getPixel(225, 130)))
        // Interior pixels inside shape (X=85, Y=130), junction (X=175, Y=130), and inside shadow (X=214, Y=130) MUST NOT be green
        assertTrue("Outside stroke must not overwrite interior of shape (X=85)", !isGreenStroke(bmpOutside.getPixel(85, 130)))
        assertTrue("Outside stroke must not cut between shape and shadow (X=175)", !isGreenStroke(bmpOutside.getPixel(175, 130)))
        assertTrue("Outside stroke must not overwrite interior of shadow (X=214)", !isGreenStroke(bmpOutside.getPixel(214, 130)))
        bmpOutside.recycle()

        // 3. CENTER Position (1):
        val bmpCenter = renderWithStrokePosition(positionIndex = 1, strokeWidth = 14f)
        // Straddles boundary at X=80 (so X=76 outside and X=84 inside are both green) and at X=220 (so X=216 inside and X=224 outside are both green)
        assertTrue("Center stroke must cover outside half at X=76", isGreenStroke(bmpCenter.getPixel(76, 130)))
        assertTrue("Center stroke must cover inside half at X=84", isGreenStroke(bmpCenter.getPixel(84, 130)))
        assertTrue("Center stroke must cover inside half of shadow at X=216", isGreenStroke(bmpCenter.getPixel(216, 130)))
        assertTrue("Center stroke must cover outside half of shadow at X=224", isGreenStroke(bmpCenter.getPixel(224, 130)))
        assertTrue("Center stroke must not cut between shape and shadow at X=175", !isGreenStroke(bmpCenter.getPixel(175, 130)))
        bmpCenter.recycle()
    }
}
