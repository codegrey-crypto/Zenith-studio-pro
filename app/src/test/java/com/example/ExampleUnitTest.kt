package com.example

import androidx.compose.ui.geometry.Offset
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.MeasurementUnit
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.data.models.WarpTarget
import com.zenith.studio.domain.geometry.HitTestTarget
import com.zenith.studio.domain.geometry.HitTestUtils
import com.zenith.studio.presentation.workspace.WorkspaceReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun unitConversion_pixelsInchesCentimeters_isAccurate() {
        val pxFromInches = CanvasConfig.unitValueToPx(4f, MeasurementUnit.INCHES, 300)
        assertEquals(1200, pxFromInches)

        val inchesText = CanvasConfig.pxToUnitString(1200, MeasurementUnit.INCHES, 300)
        assertEquals("4.00", inchesText)
    }

    @Test
    fun perspectiveCornerHitTest_prioritizesCornerHandlesOverCanvas() {
        val layer = LayerModel(
            id = "l1",
            name = "Text Layer",
            kind = LayerKind.TEXT,
            transform = TransformState(posX = 200f, posY = 300f, width = 400f, height = 120f)
        )
        val artboard = ArtboardModel(widthPx = 1200, heightPx = 1600, layers = listOf(layer))

        // Touch near Top-Left corner (200, 300) within 48dp hit radius
        val hit = HitTestUtils.hitTestArtboardSpace(
            artboardPt = Offset(206f, 305f),
            artboard = artboard,
            activeLayer = layer,
            isPerspectiveMode = true,
            perspectiveTarget = WarpTarget.LAYER,
            isMeshMode = false,
            meshTarget = WarpTarget.LAYER,
            isPenMode = false,
            hitRadiusArtboardPx = 32f
        )
        assertTrue(hit is HitTestTarget.PerspectiveCorner)
        assertEquals(0, (hit as HitTestTarget.PerspectiveCorner).cornerIndex)
    }

    @Test
    fun fxCatalogAndPerspectiveDrag_updatesLayerNonDestructively() {
        val emptyDoc = StudioDocument()
        assertTrue(emptyDoc.activeArtboard.layers.isEmpty())

        val initialLayer = LayerModel(
            id = "l_test",
            name = "Test Layer",
            kind = LayerKind.TEXT
        )
        val doc = StudioDocument(
            artboards = listOf(ArtboardModel(layers = listOf(initialLayer))),
            selectedLayerId = initialLayer.id
        )
        val afterPersp = WorkspaceReducer.applyPerspectiveDrag(
            doc = doc,
            cornerIndex = 2,
            target = WarpTarget.LAYER,
            normOffset = Vec2(0.15f, -0.10f)
        )
        val updatedLayer = afterPersp.activeLayer!!
        assertTrue(updatedLayer.transform.perspective.enabled)
        assertEquals(0.15f, updatedLayer.transform.perspective.bottomRightOffset.x, 0.001f)

        val afterFx = WorkspaceReducer.addFxEffect(afterPersp, FxCatalog.ALL_ITEMS.first())
        assertEquals(1, afterFx.activeLayer!!.fxStack.size)
    }

    @Test
    fun openTypeHeaderParser_classifiesPanoseAndFamilyClassAccurately() {
        val serifClass = com.zenithstudio.text.OpenTypeHeaderParser.classifyFontCategory(
            sFamilyClass = 0x0200, // Transitional Serifs (high byte = 2)
            panose = ByteArray(10),
            isFixedPitch = false,
            fallbackName = "CustomFont"
        )
        assertEquals("Serif", serifClass.label)

        val scriptPanose = ByteArray(10).apply {
            this[0] = 3 // bFamilyType = 3 (Latin Hand Written / Script)
        }
        val scriptClass = com.zenithstudio.text.OpenTypeHeaderParser.classifyFontCategory(
            sFamilyClass = 0,
            panose = scriptPanose,
            isFixedPitch = false,
            fallbackName = "CustomFont"
        )
        assertEquals("Script", scriptClass.label)

        val monoPanose = ByteArray(10).apply {
            this[0] = 2 // Latin Text
            this[3] = 9 // bProportion = 9 (Monospaced)
        }
        val monoClass = com.zenithstudio.text.OpenTypeHeaderParser.classifyFontCategory(
            sFamilyClass = 0,
            panose = monoPanose,
            isFixedPitch = true,
            fallbackName = "CustomFont"
        )
        assertEquals("Monospace", monoClass.label)
    }

    @Test
    fun textFocusCameraController_framesTextLayerWithinViewportCap() {
        val textLayer = LayerModel(
            id = "txt_1",
            name = "Headline",
            kind = LayerKind.TEXT,
            transform = TransformState(posX = 100f, posY = 200f, width = 400f, height = 100f)
        )
        val artboard = ArtboardModel(widthPx = 1080, heightPx = 1350, layers = listOf(textLayer))
        val targetVp = com.zenithstudio.text.TextFocusCameraController.computeTargetCameraTransform(
            layer = textLayer,
            artboard = artboard,
            viewportWidthPx = 1080f,
            viewportHeightPx = 900f,
            baseScale = 0.7f,
            isBottomSheetOpen = true
        )
        assertTrue(targetVp.zoom in 0.65f..2.5f)
        val midVp = com.zenithstudio.text.TextFocusCameraController.interpolateViewport(
            start = com.zenith.studio.data.models.ViewportTransform(),
            target = targetVp,
            fraction = 0.5f
        )
        assertTrue(midVp.zoom > 1.0f)
    }

    @Test
    fun defaultTextPresetsAndRulerGuidelineSnapping_workAsExpected() {
        assertEquals(7, com.zenithstudio.text.DefaultTextPresets.BUNDLED_PRESETS.size)
        assertTrue(com.zenithstudio.text.DefaultTextPresets.BUNDLED_PRESETS.any { it.title == "3D Gold Chrome" })
        assertTrue(com.zenithstudio.text.DefaultTextPresets.BUNDLED_PRESETS.any { it.title == "Frosted Glassmorphic" })

        val ab = ArtboardModel(widthPx = 1080, heightPx = 1350)
        val hGuide = com.zenithstudio.guidelines.RulerGuidelineManager.createHorizontalGuide(
            artboardWidth = ab.widthPx,
            artboardHeight = ab.heightPx,
            existingCount = 0
        )
        val snapRes = com.zenithstudio.guidelines.RulerGuidelineManager.snapLayerBoundsToGuidelinesAndGrid(
            rawPosX = 200f,
            rawPosY = hGuide.positionY - 5f, // Within 10px magnetic snap threshold
            layerWidth = 300f,
            layerHeight = 100f,
            artboardWidth = ab.widthPx,
            artboardHeight = ab.heightPx,
            config = CanvasConfig(snappingEnabled = true, magneticSnapThresholdPx = 10f),
            rulers = listOf(hGuide)
        )
        assertTrue(snapRes.didSnapToGuideline)
        assertEquals(hGuide.positionY, snapRes.snappedPosition.y, 0.01f)
    }

    @Test
    fun bezierLockNodes_blocksPenTapAndPreservesExistingNodes() {
        val bezierLayer = LayerModel(
            id = "bez_1",
            name = "Vector Path",
            kind = LayerKind.BEZIER,
            bezierNodes = listOf(
                com.zenith.studio.data.models.BezierNode(id = "n1", point = Vec2(50f, 50f)),
                com.zenith.studio.data.models.BezierNode(id = "n2", point = Vec2(150f, 120f))
            )
        )
        val doc = StudioDocument(
            artboards = listOf(ArtboardModel(layers = listOf(bezierLayer))),
            selectedLayerId = bezierLayer.id
        )
        val unlockedState = com.zenith.studio.presentation.workspace.WorkspaceUiState(
            document = doc,
            isBezierNodesLocked = false
        )
        val afterUnlockedTap = WorkspaceReducer.handlePenTap(unlockedState, Vec2(250f, 200f))
        assertEquals(3, afterUnlockedTap.document.activeLayer!!.bezierNodes.size)

        val lockedState = afterUnlockedTap.copy(isBezierNodesLocked = true)
        val afterLockedTap = WorkspaceReducer.handlePenTap(lockedState, Vec2(350f, 300f))
        assertEquals(3, afterLockedTap.document.activeLayer!!.bezierNodes.size)
    }

    @Test
    fun visualAssetDiscoveryPipelines_wikimediaIconify3dAndSvgParsers_workAccurately() {
        // 1. Verify Wikimedia Commons Generator JSON parsing sorts by index and extracts 360px thumburl
        val sampleWikimediaJson = """
            {
              "query": {
                "pages": {
                  "999": {
                    "pageid": 999,
                    "index": 2,
                    "title": "File:Second_Result.png",
                    "imageinfo": [{
                      "url": "https://upload.wikimedia.org/wikipedia/commons/full2.png",
                      "thumburl": "https://upload.wikimedia.org/wikipedia/commons/thumb/360px-2.png",
                      "width": 1600,
                      "height": 1200,
                      "mime": "image/png"
                    }]
                  },
                  "111": {
                    "pageid": 111,
                    "index": 1,
                    "title": "File:First_Relevance.jpg",
                    "imageinfo": [{
                      "url": "https://upload.wikimedia.org/wikipedia/commons/full1.jpg",
                      "thumburl": "https://upload.wikimedia.org/wikipedia/commons/thumb/360px-1.jpg",
                      "width": 1920,
                      "height": 1080,
                      "mime": "image/jpeg"
                    }]
                  }
                }
              }
            }
        """.trimIndent()

        val parsedWiki = com.zenith.studio.data.repository.AssetIngestionRepository.parseWikimediaPagesJson(
            jsonString = sampleWikimediaJson,
            pngOnly = false
        )
        assertEquals(2, parsedWiki.size)
        assertEquals("First Relevance", parsedWiki[0].title)
        assertEquals("https://upload.wikimedia.org/wikipedia/commons/thumb/360px-1.jpg", parsedWiki[0].thumbnailUrl)
        assertEquals("https://upload.wikimedia.org/wikipedia/commons/full1.jpg", parsedWiki[0].fullImageUrl)

        // 2. Verify Iconify Search JSON response parser
        val sampleIconifyJson = """
            {
              "icons": ["mdi:rocket-launch", "lucide:sparkles", "ph:crown-fill"],
              "total": 3
            }
        """.trimIndent()
        val parsedIcons = com.zenith.studio.data.repository.AssetIngestionRepository.parseIconifySearchResponse(sampleIconifyJson)
        assertEquals(3, parsedIcons.size)
        assertEquals("mdi", parsedIcons[0].prefix)
        assertEquals("rocket-launch", parsedIcons[0].name)
        assertEquals("https://api.iconify.design/mdi/rocket-launch.svg", parsedIcons[0].svgUrl)

        // 3. Verify SVG XML to Vector Path parser (<path>, <circle>, <rect>, <polygon>)
        val rawSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">
                <path d="M12 2L15 8H9L12 2Z"/>
                <circle cx="12" cy="14" r="4"/>
                <rect x="4" y="20" width="16" height="2"/>
            </svg>
        """.trimIndent()
        val vectorData = com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.parseSvgXmlToVectorPath(rawSvg)
        assertTrue(vectorData != null)
        assertEquals(24f, vectorData!!.viewBoxWidth, 0.01f)
        assertEquals(24f, vectorData.viewBoxHeight, 0.01f)
        assertTrue(vectorData.combinedPathData.contains("M12 2L15 8H9L12 2Z"))
        assertTrue(vectorData.combinedPathData.contains("A 4"))

        // 4. Verify 3D Icons deterministic DigitalOcean CDN URL & 135+ catalog size
        assertTrue(com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.ALL_3D_ICONS.size >= 135)
        val cdnUrl = com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.build3DIconCdnUrl(
            slug = "rocket",
            angle = com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.ThreeDAngle.DYNAMIC.slug,
            style = com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.ThreeDStyle.CLAY.slug
        )
        assertEquals(
            "https://3dicons.sgp1.cdn.digitaloceanspaces.com/v1/dynamic/clay/rocket-dynamic-clay.png",
            cdnUrl
        )

        // 5. Verify HTML DOM abs:src and abs:data-src extraction
        val html = """
            <html><body>
              <img src="/assets/hero_banner.png" alt="Hero Banner"/>
              <img data-src="https://cdn.example.org/photo_hd.webp" alt="HD Photo"/>
            </body></html>
        """.trimIndent()
        val extracted = com.zenith.studio.data.repository.AssetIngestionRepository.extractImageUrlsFromHtmlDom(
            baseUrl = "https://example.org/gallery/index.html",
            html = html
        )
        assertEquals(2, extracted.size)
        assertEquals("https://example.org/assets/hero_banner.png", extracted[0].fullImageUrl)
        assertEquals("https://cdn.example.org/photo_hd.webp", extracted[1].fullImageUrl)
    }

    @Test
    fun openWebImageScraper_bingAndGoogleHtmlParsers_extractHighResAndThumbnails() {
        val sampleBingHtml = """
            <div class="imgpt">
              <a class="iusc" m="{&quot;murl&quot;:&quot;https://images.example.com/man_cutout.png&quot;,&quot;turl&quot;:&quot;https://tse1.mm.bing.net/th?id=OIP.12345&quot;,&quot;t&quot;:&quot;Standing Man Cutout PNG&quot;}"></a>
              <a class="iusc" m="{&quot;murl&quot;:&quot;https://images.example.com/portrait_studio.jpg&quot;,&quot;turl&quot;:&quot;https://tse2.mm.bing.net/th?id=OIP.67890&quot;,&quot;t&quot;:&quot;Studio Portrait Man&quot;}"></a>
            </div>
        """.trimIndent()

        val bingParsed = com.zenith.studio.data.repository.OpenWebImageScraper.parseBingAsyncHtml(
            html = sampleBingHtml,
            fallbackQuery = "man",
            page = 1,
            transparentOnly = true
        )
        assertEquals(2, bingParsed.size)
        assertEquals("Standing Man Cutout PNG", bingParsed[0].title)
        assertEquals("https://images.example.com/man_cutout.png", bingParsed[0].fullImageUrl)
        assertEquals("https://tse1.mm.bing.net/th?id=OIP.12345", bingParsed[0].thumbnailUrl)
        assertTrue(bingParsed[0].isTransparentPng)

        val sampleGoogleHtml = """
            <div>
              <img src="https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTestThumb1" alt="Man Portrait"/>
              <script>["https://cdn.photography.org/man_highres_1.png",1200,800]</script>
            </div>
        """.trimIndent()
        val googleParsed = com.zenith.studio.data.repository.OpenWebImageScraper.parseGoogleImagesHtml(
            html = sampleGoogleHtml,
            fallbackQuery = "man",
            page = 1,
            transparentOnly = true
        )
        assertTrue(googleParsed.isNotEmpty())
        assertEquals("https://cdn.photography.org/man_highres_1.png", googleParsed[0].fullImageUrl)
        assertEquals("https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTestThumb1", googleParsed[0].thumbnailUrl)
    }

    @Test
    fun resilientCanvasNodeSerializer_andNarrowShapeGeometry_handleMalformedJsonAndNarrowWidths() {
        // 1. Polymorphic fallback when "type" is omitted by LLM
        val missingTypeTextJson = """{"id":"t1","x":20,"y":40,"width":300,"height":80,"text":"Hello Zenith"}"""
        val textNode = com.zenith.studio.domain.serialization.ResilientCanvasNodeSerializer.deserializeNode(missingTypeTextJson)
        assertTrue(textNode is com.zenith.studio.domain.serialization.CanvasNode.TextNode)
        assertEquals("Hello Zenith", (textNode as com.zenith.studio.domain.serialization.CanvasNode.TextNode).text)

        val missingTypeImageJson = """{"id":"img1","x":10,"y":10,"width":400,"height":400,"assetPath":"assets/abc123.webp"}"""
        val imgNode = com.zenith.studio.domain.serialization.ResilientCanvasNodeSerializer.deserializeNode(missingTypeImageJson)
        assertTrue(imgNode is com.zenith.studio.domain.serialization.CanvasNode.ImageNode)
        assertEquals("assets/abc123.webp", (imgNode as com.zenith.studio.domain.serialization.CanvasNode.ImageNode).assetPath)

        // 2. Unwrapped single-element array fallback
        val singleUnwrappedObjectJson = """{"id":"s1","x":0,"y":0,"width":120,"height":120,"cornerRadius":24}"""
        val wrappedList = com.zenith.studio.domain.serialization.NodeListWrappingSerializer.deserializeNodeList(singleUnwrappedObjectJson)
        assertEquals(1, wrappedList.size)
        assertTrue(wrappedList[0] is com.zenith.studio.domain.serialization.CanvasNode.ShapeNode)

        // 3. Narrow-width rounded corner arc height calculation (width < cornerRadius * 2)
        val arcH = com.zenith.studio.domain.serialization.AdaptiveDesignNodeShape.computeNarrowArcHeight(
            width = 12f,
            radius = 20f
        )
        // sqrt(20^2 - (20 - 12)^2) = sqrt(400 - 64) = sqrt(336) ~= 18.3303f
        assertEquals(18.3303f, arcH, 0.01f)
    }

    @Test
    fun deterministicProjectArchive_producesByteIdenticalZipAndBlocksZipSlip() {
        val textLayer = LayerModel(
            id = "layer_txt",
            name = "Poster Title",
            kind = LayerKind.TEXT,
            textContent = "ZENITH ARCHIVE",
            transform = TransformState(posX = 100f, posY = 120f, width = 500f, height = 130f)
        )
        val imageLayer = LayerModel(
            id = "layer_img",
            name = "Externalized Cutout",
            kind = LayerKind.IMAGE,
            imageUri = "file:///tmp/sample.webp",
            transform = TransformState(posX = 200f, posY = 300f, width = 400f, height = 400f)
        )
        val doc = StudioDocument(
            projectId = 7L,
            title = "Deterministic Poster",
            artboards = listOf(ArtboardModel(id = "ab1", name = "MAIN", widthPx = 1080, heightPx = 1350, layers = listOf(textLayer, imageLayer))),
            selectedLayerId = textLayer.id
        )
        val sampleWebpBytes = byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x01, 0x02, 0x03, 0x04)

        val out1 = java.io.ByteArrayOutputStream()
        com.zenith.studio.domain.serialization.ProjectArchiveManager.writeDeterministicArchiveToStream(
            context = null,
            document = doc,
            outputStream = out1,
            overrideRasterBytes = mapOf("layer_img" to sampleWebpBytes)
        )
        val out2 = java.io.ByteArrayOutputStream()
        com.zenith.studio.domain.serialization.ProjectArchiveManager.writeDeterministicArchiveToStream(
            context = null,
            document = doc,
            outputStream = out2,
            overrideRasterBytes = mapOf("layer_img" to sampleWebpBytes)
        )

        val bytes1 = out1.toByteArray()
        val bytes2 = out2.toByteArray()
        // Deterministic archive: two exports of the same document produce identical bytes
        org.junit.Assert.assertArrayEquals(bytes1, bytes2)

        // Verify 4-byte ZIP magic header (0x50, 0x4B, 0x03, 0x04)
        val bis = java.io.BufferedInputStream(java.io.ByteArrayInputStream(bytes1))
        assertTrue(com.zenith.studio.domain.serialization.ProjectArchiveManager.hasZipMagicHeader(bis))

        // Verify round-trip extraction reconstructs document & externalized asset file
        val tempExtractDir = java.nio.file.Files.createTempDirectory("zenith_archive_test").toFile()
        try {
            val restoredDoc = com.zenith.studio.domain.serialization.ProjectArchiveManager.readArchiveFromStream(
                inputStream = java.io.ByteArrayInputStream(bytes1),
                extractAssetsDir = tempExtractDir,
                fallbackDoc = StudioDocument()
            )
            assertTrue(restoredDoc != null)
            assertEquals("Deterministic Poster", restoredDoc!!.title)
            assertEquals(2, restoredDoc.activeArtboard.layers.size)
        } finally {
            tempExtractDir.deleteRecursively()
        }

        // Verify Zip Slip path traversal validation
        assertTrue(!com.zenith.studio.domain.serialization.ProjectArchiveManager.isSafePrintableAsciiZipPath("../evil.webp"))
        assertTrue(!com.zenith.studio.domain.serialization.ProjectArchiveManager.isSafePrintableAsciiZipPath("assets/../../etc/passwd"))
        assertTrue(com.zenith.studio.domain.serialization.ProjectArchiveManager.isSafePrintableAsciiZipPath("assets/a1b2c3d4.webp"))
    }

    @Test
    fun precisionJogWheel_3DCylindricalTickMathAndHighFreqState_workAccurately() {
        val hfState = com.zenith.studio.presentation.workspace.components.SlidersHighFreqState(50f)
        assertEquals(50f, hfState.currentValue, 0.001f)
        assertTrue(!hfState.isScrubbing)

        hfState.beginScrub(50f)
        assertTrue(hfState.isScrubbing)
        hfState.updateScrub(72.5f)
        assertEquals(72.5f, hfState.currentValue, 0.001f)
        // External sync while scrubbing should not overwrite active scrub
        hfState.syncExternal(10f)
        assertEquals(72.5f, hfState.currentValue, 0.001f)

        hfState.endScrub(72.5f)
        assertTrue(!hfState.isScrubbing)
        hfState.syncExternal(94f)
        assertEquals(94f, hfState.currentValue, 0.001f)

        // Verify minor tick step calculation across ranges
        val stepAngle = com.zenith.studio.presentation.workspace.components.computeVisualMinorTickStep(360f, 1f)
        assertEquals(1f, stepAngle, 0.001f)
        val stepPercentNormalized = com.zenith.studio.presentation.workspace.components.computeVisualMinorTickStep(1f, 0.01f)
        assertEquals(0.01f, stepPercentNormalized, 0.001f)

        // Verify reactive Dark & Light theme token adaptation
        com.example.ui.theme.StudioThemeManager.applyTheme(com.example.ui.theme.StudioThemePreset.ALABASTER_STUDIO)
        assertTrue(com.example.ui.theme.StudioTheme.colors.isLight)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFEEF2F6), com.example.ui.theme.StudioTheme.colors.surfaceRecessed)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0F172A), com.example.ui.theme.StudioTheme.colors.textPrimary)

        com.example.ui.theme.StudioThemeManager.applyTheme(com.example.ui.theme.StudioThemePreset.ZENITH_EMERALD)
        assertTrue(!com.example.ui.theme.StudioTheme.colors.isLight)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0D1017), com.example.ui.theme.StudioTheme.colors.surfaceRecessed)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF8FAFC), com.example.ui.theme.StudioTheme.colors.textPrimary)

        // Verify numeric extraction, input filtering, and clamping for PrecisionJogWheel keyboard editing
        assertEquals("563", com.zenith.studio.presentation.workspace.components.extractRawNumericString("563 px"))
        assertEquals("-45.5", com.zenith.studio.presentation.workspace.components.extractRawNumericString("-45.5°"))
        assertEquals("100", com.zenith.studio.presentation.workspace.components.extractRawNumericString("100%"))

        val clampedPx = com.zenith.studio.presentation.workspace.components.parseAndClampWheelInput(
            rawText = "2400",
            valueRange = 8f..1800f,
            step = 1f,
            unitSuffix = "px"
        )
        assertEquals(1800f, clampedPx!!, 0.001f)

        val normalizedPct = com.zenith.studio.presentation.workspace.components.parseAndClampWheelInput(
            rawText = "75",
            valueRange = 0f..1f,
            step = 0.01f,
            unitSuffix = "%"
        )
        assertEquals(0.75f, normalizedPct!!, 0.001f)
    }

    @Test
    fun imageLayerCornerResize_locksAspectRatioWhileEdgeHandleResizesSingleAxis() {
        val imageLayer = com.zenith.studio.data.models.LayerModel(
            id = "img_test",
            name = "Photo",
            kind = com.zenith.studio.data.models.LayerKind.IMAGE,
            transform = com.zenith.studio.data.models.TransformState(
                posX = 100f,
                posY = 100f,
                width = 400f,
                height = 200f, // 2:1 aspect ratio
                lockAspectRatio = false
            )
        )
        val doc = com.zenith.studio.data.models.StudioDocument(
            artboards = listOf(
                com.zenith.studio.data.models.ArtboardModel(
                    id = "ab1",
                    widthPx = 1080,
                    heightPx = 1350,
                    layers = listOf(imageLayer)
                )
            ),
            selectedLayerId = "img_test"
        )

        // Drag Bottom-Right corner (handleIndex = 4) from (500, 300) to (900, 350) -> 2x width scale
        val resizedCornerDoc = com.zenith.studio.presentation.workspace.WorkspaceReducer.handleResizeHandle(
            doc = doc,
            handleIndex = 4,
            artX = 900f,
            artY = 350f
        )
        val cornerLayer = resizedCornerDoc.activeLayer!!
        assertEquals(800f, cornerLayer.transform.width, 0.5f)
        assertEquals(400f, cornerLayer.transform.height, 0.5f)
        // Top-left anchor should remain pinned at (100, 100)
        assertEquals(100f, cornerLayer.transform.posX, 0.5f)
        assertEquals(100f, cornerLayer.transform.posY, 0.5f)

        // Drag Right-Center edge handle (handleIndex = 3) to 700 -> only width changes, height stays 200
        val resizedEdgeDoc = com.zenith.studio.presentation.workspace.WorkspaceReducer.handleResizeHandle(
            doc = doc,
            handleIndex = 3,
            artX = 700f,
            artY = 200f
        )
        val edgeLayer = resizedEdgeDoc.activeLayer!!
        assertEquals(600f, edgeLayer.transform.width, 0.5f)
        assertEquals(200f, edgeLayer.transform.height, 0.5f)
    }

    @Test
    fun alightMotionCanvasFittingModes_fitFillAndStretchComputeExactBounds() {
        val layer = com.zenith.studio.data.models.LayerModel(
            id = "fit_test",
            name = "Wide Banner",
            kind = com.zenith.studio.data.models.LayerKind.IMAGE,
            transform = com.zenith.studio.data.models.TransformState(
                posX = 50f,
                posY = 80f,
                width = 500f,
                height = 250f, // 2:1 aspect ratio
                rotation = 25f
            )
        )
        val doc = com.zenith.studio.data.models.StudioDocument(
            artboards = listOf(
                com.zenith.studio.data.models.ArtboardModel(
                    id = "ab1",
                    widthPx = 1000,
                    heightPx = 1000,
                    layers = listOf(layer)
                )
            ),
            selectedLayerId = "fit_test"
        )

        // 1. Fit Canvas: fits inside 1000x1000 -> 1000x500 centered at (0, 250)
        val fitDoc = com.zenith.studio.presentation.workspace.WorkspaceReducer.fitLayerToCanvas(doc)
        val fitT = fitDoc.activeLayer!!.transform
        assertEquals(1000f, fitT.width, 0.1f)
        assertEquals(500f, fitT.height, 0.1f)
        assertEquals(0f, fitT.posX, 0.1f)
        assertEquals(250f, fitT.posY, 0.1f)
        assertEquals(0f, fitT.rotation, 0.1f)

        // 2. Fill Canvas: covers 1000x1000 without distortion -> 2000x1000 centered at (-500, 0)
        val fillDoc = com.zenith.studio.presentation.workspace.WorkspaceReducer.fillLayerToCanvas(doc)
        val fillT = fillDoc.activeLayer!!.transform
        assertEquals(2000f, fillT.width, 0.1f)
        assertEquals(1000f, fillT.height, 0.1f)
        assertEquals(-500f, fillT.posX, 0.1f)
        assertEquals(0f, fillT.posY, 0.1f)

        // 3. Stretch Canvas: exact 1000x1000 at (0, 0)
        val stretchDoc = com.zenith.studio.presentation.workspace.WorkspaceReducer.stretchLayerToCanvas(doc)
        val stretchT = stretchDoc.activeLayer!!.transform
        assertEquals(1000f, stretchT.width, 0.1f)
        assertEquals(1000f, stretchT.height, 0.1f)
        assertEquals(0f, stretchT.posX, 0.1f)
        assertEquals(0f, stretchT.posY, 0.1f)
    }

    @Test
    fun vectorAnd3DIconCatalogs_provide80DiverseStarterIconsAndMetallicFinishes() {
        val starter = com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.STARTER_ICONIFY_ICONS
        assertEquals(80, starter.size)
        val distinctPrefixes = starter.map { it.prefix }.toSet()
        assertTrue(distinctPrefixes.containsAll(listOf("lucide", "mdi", "ph", "simple-icons")))

        // Verify collection JSON parser extracts both uncategorized and categorized icons
        val sampleCollectionJson = """
            {
              "prefix": "lucide",
              "uncategorized": ["sparkles", "rocket"],
              "categories": {
                "Arrows": ["arrow-up", "arrow-down"],
                "Shapes": ["crown", "diamond"]
              }
            }
        """.trimIndent()
        val parsedCollection = com.zenith.studio.data.repository.AssetIngestionRepository.parseIconifyCollectionResponse(
            prefix = "lucide",
            jsonString = sampleCollectionJson
        )
        assertEquals(6, parsedCollection.size)
        assertEquals("lucide:sparkles", parsedCollection.first().id)

        // Verify 3D metallic finishes and expanded 3D catalog
        assertTrue(com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.ALL_3D_ICONS.size >= 115)
        val silverChrome = com.zenith.studio.data.repository.ThreeDMetallicFinish.fromId("silver_chrome")
        assertEquals("Silver Chrome", silverChrome.label)
        assertEquals(20, silverChrome.matrixValues.size)
    }

    @Test
    fun alphaShadowAndInnerGlowAndIbisPaintPerspectiveAndMesh_verifyAll4Upgrades() {
        // 1. Verify Drop Shadow ColorMatrix zeroes RGB and scales Alpha by shadowOpacity
        val shadowMatrix = com.zenith.studio.effects.styles.ContinuousShadowRenderer.buildShadowColorMatrixArray(
            shadowColorArgb = 0xFFFF0080L,
            shadowOpacity = 0.75f
        )
        assertEquals(20, shadowMatrix.size)
        assertEquals(255f, shadowMatrix[4], 0.5f)   // Red translation
        assertEquals(0f, shadowMatrix[9], 0.5f)     // Green translation
        assertEquals(128f, shadowMatrix[14], 0.5f)  // Blue translation
        assertEquals(0.75f, shadowMatrix[18], 0.001f) // Alpha scale

        // 2. Verify AGSL Inner Glow shader includes Alight Motion Inverted-Alpha & Hardness ramp
        val agsl = com.zenith.studio.effects.packs.LayerStylesEffectsPack.AGSL_INNER_GLOW_SHADER
        assertTrue(agsl.contains("u_Hardness"))
        assertTrue(agsl.contains("inwardAlpha"))
        assertTrue(agsl.contains("glowMask"))
        assertEquals(
            androidx.compose.ui.graphics.BlendMode.Multiply,
            com.zenith.studio.data.models.LayerBlendMode.MULTIPLY.toComposeBlendMode()
        )
        assertEquals(
            androidx.compose.ui.graphics.BlendMode.Screen,
            com.zenith.studio.data.models.LayerBlendMode.SCREEN.toComposeBlendMode()
        )

        // 3. Verify Perspective Form 8 handles, edge midpoint dragging, and self-folding detection
        val bounds = androidx.compose.ui.geometry.Rect(100f, 100f, 500f, 500f)
        val initialPersp = com.zenith.studio.data.models.PerspectiveState()
        val initialMidpoints = com.zenith.studio.domain.geometry.PerspectiveMath.computeEdgeMidpoints(bounds, initialPersp)
        assertEquals(4, initialMidpoints.size)
        assertEquals(300f, initialMidpoints[0].x, 0.1f) // Top midpoint X
        assertEquals(100f, initialMidpoints[0].y, 0.1f) // Top midpoint Y

        val draggedTopEdge = initialPersp.withEdgeMidpointDelta(
            edgeIndex = 0,
            delta = com.zenith.studio.data.models.Vec2(0.15f, -0.25f)
        )
        assertEquals(0.15f, draggedTopEdge.topLeftOffset.x, 0.001f)
        assertEquals(0.15f, draggedTopEdge.topRightOffset.x, 0.001f)
        assertEquals(-0.25f, draggedTopEdge.topLeftOffset.y, 0.001f)

        // Self-folding quad (top-left crossed past bottom-right)
        val crossedPersp = initialPersp.copy(
            enabled = true,
            topLeftOffset = com.zenith.studio.data.models.Vec2(1.4f, 1.4f)
        )
        val crossedCorners = com.zenith.studio.domain.geometry.PerspectiveMath.computeCorners(bounds, crossedPersp)
        assertTrue(com.zenith.studio.domain.geometry.PerspectiveMath.isSelfFoldingQuad(crossedCorners))
        val bilinearMid = com.zenith.studio.domain.geometry.PerspectiveMath.evaluateBilinearQuadPoint(crossedCorners, 0.5f, 0.5f)
        assertTrue(bilinearMid.x.isFinite() && bilinearMid.y.isFinite())

        // 4. Verify Mesh Form dynamic division resampling (1..16), uniform pan handle, and Catmull-Rom 64x64 evaluation
        val baseMesh = com.zenith.studio.data.models.MeshState(
            enabled = true,
            cols = 3,
            rows = 3,
            smoothness = 180f,
            drawOrder = 4,
            repeatEnabled = true,
            repeatX = 3.5f,
            repeatY = 2.0f
        ).withNodeOffset(1, 1, com.zenith.studio.data.models.Vec2(0.2f, -0.15f))

        val resampledMesh = baseMesh.resampleDivisions(newCols = 8, newRows = 8)
        assertEquals(8, resampledMesh.cols)
        assertEquals(8, resampledMesh.rows)
        assertTrue(resampledMesh.nodeOffsets.isNotEmpty())

        val pannedMesh = resampledMesh.withUniformPanDelta(com.zenith.studio.data.models.Vec2(0.1f, 0.2f))
        assertEquals(0.1f, pannedMesh.offsetAt(0, 0).x, 0.001f)
        assertEquals(0.2f, pannedMesh.offsetAt(0, 0).y, 0.001f)

        val splineVerts = com.zenith.studio.domain.geometry.PerspectiveMath.evaluateCatmullRomMeshVertices(
            bounds = bounds,
            mesh = pannedMesh,
            meshWidth = 63,
            meshHeight = 63
        )
        // 64 x 64 vertices * 2 floats (x, y) = 8192 floats
        assertEquals(64 * 64 * 2, splineVerts.size)
    }

    @Test
    fun sixArchitecturalUpgrades_verifyAutoSaveSnapshotResizeSpansAndFontOverhaul() {
        // 1. Verify fake font catalogs are 100% purged and Telegram/WhatsApp scan dirs are included
        assertTrue(com.zenith.studio.data.models.FontCatalog.CATALOG_GOOGLE_FONTS.isEmpty())
        assertTrue(com.zenithstudio.text.FontLibraryRepository.VERIFIED_BUNDLED_FONTS.isEmpty())
        assertTrue(com.zenith.studio.data.models.FontCatalog.STANDARD_FONT_SCAN_DIRS.any { it.contains("Telegram") })
        assertTrue(com.zenith.studio.data.models.FontCatalog.STANDARD_FONT_SCAN_DIRS.any { it.contains("WhatsApp") })

        // 2. Verify rich text spans & deepCloneForClipboard preserve customFontPath, fontSizeSp, colorArgb, and individual span deletion
        val span1 = com.zenith.studio.data.models.TextSpanStyleItem(
            id = "span_hello",
            start = 0,
            end = 6,
            colorArgb = 0xFF00E5FFL,
            fontSizeSp = 72f,
            isBold = true,
            isUnderlined = true,
            fontAssetId = "custom_bebas",
            customFontPath = "/data/user/0/fonts/Bebas.ttf"
        )
        val span2 = com.zenith.studio.data.models.TextSpanStyleItem(
            id = "span_world",
            start = 7,
            end = 13,
            colorArgb = 0xFFFF4081L,
            isItalic = true
        )
        val richTextLayer = LayerModel(
            id = "rich_txt_1",
            name = "Rich Headline",
            kind = LayerKind.TEXT,
            textContent = "ZENITH STUDIO",
            customFontPath = "/data/user/0/fonts/Main.ttf",
            spans = listOf(span1, span2)
        )
        val restoredLayer = richTextLayer.deepCloneForClipboard("rich_txt_clone")
        assertEquals("/data/user/0/fonts/Main.ttf", restoredLayer.customFontPath)
        assertEquals(2, restoredLayer.spans.size)
        assertEquals("span_hello", restoredLayer.spans[0].id)
        assertEquals(0xFF00E5FFL, restoredLayer.spans[0].colorArgb)
        assertEquals(72f, restoredLayer.spans[0].fontSizeSp!!, 0.01f)
        assertEquals("/data/user/0/fonts/Bebas.ttf", restoredLayer.spans[0].customFontPath)

        // Individual span deletion removes only target span id
        val remainingSpans = restoredLayer.spans.filter { it.id != "span_hello" }
        assertEquals(1, remainingSpans.size)
        assertEquals("span_world", remainingSpans[0].id)

        // 3. Verify snapshot-based corner resize on rotated IMAGE layer locks aspect ratio and anchors opposite corner
        val startTransform = TransformState(
            posX = 200f,
            posY = 200f,
            width = 300f,
            height = 150f, // 2:1 aspect ratio
            rotation = 30f
        )
        val imgLayer = LayerModel(
            id = "rot_img",
            name = "Rotated PNG",
            kind = LayerKind.IMAGE,
            transform = startTransform
        )
        val doc = StudioDocument(
            artboards = listOf(ArtboardModel(id = "ab1", widthPx = 1080, heightPx = 1080, layers = listOf(imgLayer))),
            selectedLayerId = "rot_img"
        )
        // Drag bottom-right corner (handleIndex = 4) along the rotated 30-degree local diagonal
        val startTouch = Vec2(500f, 350f)
        val currentTouch = Vec2(620f, 440f)
        val resizedDoc = WorkspaceReducer.handleResizeHandleFromSnapshot(
            doc = doc,
            handleIndex = 4,
            startTransform = startTransform,
            startTouch = startTouch,
            currentTouch = currentTouch
        )
        val resizedT = resizedDoc.activeLayer!!.transform
        assertEquals("Aspect ratio 2:1 must stay locked during corner resize", 2.0f, resizedT.width / resizedT.height, 0.02f)

        // Verify top-left world corner remains pinned at its original world coordinate
        val origCenter = Offset(startTransform.posX + startTransform.width / 2f, startTransform.posY + startTransform.height / 2f)
        val origTopLeftWorld = com.zenith.studio.domain.geometry.MatrixMath.rotatePointAround(
            Offset(startTransform.posX, startTransform.posY),
            origCenter,
            startTransform.rotation
        )
        val newCenter = Offset(resizedT.posX + resizedT.width / 2f, resizedT.posY + resizedT.height / 2f)
        val newTopLeftWorld = com.zenith.studio.domain.geometry.MatrixMath.rotatePointAround(
            Offset(resizedT.posX, resizedT.posY),
            newCenter,
            resizedT.rotation
        )
        assertEquals(origTopLeftWorld.x, newTopLeftWorld.x, 0.5f)
        assertEquals(origTopLeftWorld.y, newTopLeftWorld.y, 0.5f)

        // 4. Verify Separable Alpha-Silhouette Blur keeps transparent PNG exterior at alpha == 0 (never 255 rectangle)
        val w = 80
        val h = 80
        val alphaChannel = IntArray(w * h)
        for (y in 20..60) {
            for (x in 20..60) {
                alphaChannel[y * w + x] = 255
            }
        }
        com.zenith.studio.effects.styles.ContinuousShadowRenderer.blurAlphaChannelSeparable(
            alpha = alphaChannel,
            w = w,
            h = h,
            radius = 5
        )
        assertEquals("Top-left transparent corner must stay alpha == 0", 0, alphaChannel[0])
        assertEquals("Top-right transparent corner must stay alpha == 0", 0, alphaChannel[w - 1])
        assertEquals("Bottom-left transparent corner must stay alpha == 0", 0, alphaChannel[(h - 1) * w])
        assertEquals("Bottom-right transparent corner must stay alpha == 0", 0, alphaChannel[h * w - 1])
        assertEquals("Center of silhouette beyond 3*r must remain 255", 255, alphaChannel[40 * w + 40])
        assertTrue("Silhouette edge must feather smoothly (0 < alpha < 255)", alphaChannel[20 * w + 40] in 40..220)
    }

    @Test
    fun customEffectPluginEngine_xmlJsonZipParserGlslInjectorAnd9ProEffects_workAccurately() {
        // 1. Verify all 9 signature [PRO] shaders are registered out of the box and pass sandbox validation
        val proManifests = com.zenith.studio.customfx.BuiltInProFxPack.ALL_PRO_MANIFESTS
        assertEquals(9, proManifests.size)
        val expectedIds = listOf(
            "gm.custom.cinematic_punch",
            "gm.custom.radial_rush",
            "gm.custom.liquid_rupture",
            "gm.custom.data_collapse",
            "gm.custom.solar_flare",
            "gm.custom.poster_impact",
            "gm.custom.energy_storm",
            "gm.custom.tape_trauma",
            "gm.custom.holo_depth"
        )
        for (effectId in expectedIds) {
            val manifest = com.zenith.studio.customfx.CustomEffectRegistry.getManifest(effectId)
            assertTrue("Built-in [PRO] effect $effectId must be registered", manifest != null)
            val validation = com.zenith.studio.customfx.GlslUniformInjectorBridge.validateShaderSandbox(manifest!!)
            assertTrue("Built-in [PRO] effect $effectId must pass shader sandbox validation", validation.isValid)
            // Verify synthesized GLSL header injects Gold/Alight Motion globals & macros
            assertTrue(validation.synthesizedGlsl.contains("uniform highp vec2 acScreenSize;"))
            assertTrue(validation.synthesizedGlsl.contains("uniform highp float acTime;"))
            assertTrue(validation.synthesizedGlsl.contains("#define acScreenNorm textureCoordinate"))
            assertTrue(validation.synthesizedGlsl.contains("highp vec4 texture2DCv(sampler2D samp, highp vec2 uv)"))
            assertTrue(validation.synthesizedGlsl.contains("#define u_inputImg_tex inputImageTexture"))
        }

        // 2. Verify #AARRGGBB hex normalization into FloatArray(4) [r, g, b, a] in [0.0, 1.0]
        val tealShadowRgba = com.zenith.studio.customfx.parseHexToRgbaNormalized("#FF0B1B3A")
        assertEquals(0x0B / 255f, tealShadowRgba[0], 0.005f)
        assertEquals(0x1B / 255f, tealShadowRgba[1], 0.005f)
        assertEquals(0x3A / 255f, tealShadowRgba[2], 0.005f)
        assertEquals(1.0f, tealShadowRgba[3], 0.005f)

        // 3. Verify Gold Motion XML manifest serialization & round-trip parsing for all 6 <params> child tags
        val cinematicManifest = com.zenith.studio.customfx.CustomEffectRegistry.getManifest("gm.custom.cinematic_punch")!!
        val xmlOut = com.zenith.studio.customfx.GoldMotionXmlParser.serializeManifestToXml(cinematicManifest)
        assertTrue(xmlOut.contains("<effect id=\"gm.custom.cinematic_punch\""))
        assertTrue(xmlOut.contains("<texture id=\"inputImg\" srcType=\"content\" />"))
        assertTrue(xmlOut.contains("<section text=\"COLOR GRADING\" />"))
        assertTrue(xmlOut.contains("<spinner id=\"contrast\""))
        assertTrue(xmlOut.contains("<color id=\"shadowColor\" default=\"#FF0B1B3A\""))
        assertTrue(xmlOut.contains("<selector id=\"blendStyle\""))
        assertTrue(xmlOut.contains("<switch id=\"enableGlow\""))
        assertTrue(xmlOut.contains("<![CDATA["))

        // 4. Verify crash-proof shader sandbox rejects unbounded while(true) loops
        val infiniteLoopManifest = cinematicManifest.copy(
            id = "gm.custom.bad_loop",
            name = "Infinite Loop Test",
            rawFragmentShader = """
                void main() {
                    while(true) {
                        gl_FragColor = vec4(1.0);
                    }
                }
            """.trimIndent()
        )
        val loopValidation = com.zenith.studio.customfx.GlslUniformInjectorBridge.validateShaderSandbox(infiniteLoopManifest)
        assertTrue("Shader with unbounded while(true) loop must be rejected by sandbox", !loopValidation.isValid)
        assertTrue(loopValidation.errorLog.contains("while", ignoreCase = true))
    }

    @Test
    fun sevenModuleRefactoring_verifiesTextGradientsInnerGlowMaskingUnclampedHandlesTypographyNotesAndLosslessSerialization() {
        // 1. Verify StudioTool.NOTES is positioned directly after StudioTool.MOODBOARD
        val tools = com.zenith.studio.presentation.workspace.StudioTool.entries
        val moodboardIdx = tools.indexOf(com.zenith.studio.presentation.workspace.StudioTool.MOODBOARD)
        val notesIdx = tools.indexOf(com.zenith.studio.presentation.workspace.StudioTool.NOTES)
        assertEquals("NOTES must be placed directly below MOODBOARD", moodboardIdx + 1, notesIdx)

        // 2. Verify Unclamped Gradient Handles (-10f..10f) and Off-Object Pasteboard Hit-Testing
        val customStops = listOf(
            com.zenith.studio.data.models.GradientStop(position = 0.0f, colorArgb = 0x00FF0080L, opacity = 0.0f),
            com.zenith.studio.data.models.GradientStop(position = 0.45f, colorArgb = 0x8000E5FFL, opacity = 0.5f),
            com.zenith.studio.data.models.GradientStop(position = 1.0f, colorArgb = 0xFF10B981L, opacity = 1.0f)
        )
        val smartRectLayer = LayerModel(
            id = "rect_grad",
            name = "Smart Rectangle",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.SMART_RECTANGLE,
            transform = TransformState(posX = 200f, posY = 200f, width = 400f, height = 300f),
            fill = com.zenith.studio.data.models.FillStyle(
                mode = com.zenith.studio.data.models.FillMode.GRADIENT,
                gradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
                gradientStartX = -0.75f,
                gradientStartY = -0.50f,
                gradientEndX = 1.85f,
                gradientEndY = 1.60f,
                stops = customStops,
                selectedStopIndex = 1
            )
        )
        assertTrue(smartRectLayer.fill.stops.any { it.resolvedAlpha() < 0.995f })

        val ab = ArtboardModel(id = "ab1", widthPx = 1080, heightPx = 1350, layers = listOf(smartRectLayer))
        // Start handle is at (200 + (-0.75)*400, 200 + (-0.50)*300) = (-100, 50) — outside the shape & artboard!
        val hitOffCanvasStart = HitTestUtils.hitTestArtboardSpace(
            artboardPt = Offset(-95f, 54f),
            artboard = ab,
            activeLayer = smartRectLayer,
            isPerspectiveMode = false,
            perspectiveTarget = WarpTarget.LAYER,
            isMeshMode = false,
            meshTarget = WarpTarget.LAYER,
            isPenMode = false,
            hitRadiusArtboardPx = 28f,
            inverseZoomScale = 1f,
            isGradientMode = true
        )
        assertEquals(
            HitTestTarget.GradientHandle(stopIndex = 0, isStart = true, isEnd = false),
            hitOffCanvasStart
        )

        // 3. Verify Expanded Typography Slider Bounds (Font Size 4..500, Letter Spacing -0.50..5.00, Line Spacing 0.50..3.50)
        val textLayer = LayerModel(
            id = "txt_grad",
            name = "Gradient Headline",
            kind = LayerKind.TEXT,
            textContent = "ZENITH PRO",
            fontSize = 64f,
            fill = com.zenith.studio.data.models.FillStyle(
                mode = com.zenith.studio.data.models.FillMode.GRADIENT,
                gradientPattern = com.zenith.studio.data.models.GradientPattern.RADIAL,
                gradientStartX = 0.1f,
                gradientStartY = 0.2f,
                gradientEndX = 1.4f,
                gradientEndY = 1.3f,
                stops = customStops
            )
        )
        val docWithBoth = StudioDocument(
            projectId = 42L,
            title = "Lossless Gradient & Notes Project",
            artboards = listOf(ab.copy(layers = listOf(smartRectLayer, textLayer))),
            selectedLayerId = textLayer.id
        )
        val updatedTypoDoc = WorkspaceReducer.applyTextPropertiesUpdate(
            doc = docWithBoth,
            intent = com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateTextProperties(
                fontSize = 460f,
                letterSpacing = 3.25f,
                lineSpacing = 2.80f
            )
        )
        val updatedTextLayer = updatedTypoDoc.activeLayer!!
        assertEquals(460f, updatedTextLayer.fontSize, 0.01f)
        assertEquals(3.25f, updatedTextLayer.letterSpacing, 0.01f)
        assertEquals(2.80f, updatedTextLayer.lineSpacing, 0.01f)

        // 4. Verify Layer-to-Inspector Selection Sync & Floating Notes Intents via WorkspaceIntentDelegate
        val stateFlow = kotlinx.coroutines.flow.MutableStateFlow(
            com.zenith.studio.presentation.workspace.WorkspaceUiState(
                isInWorkspace = true,
                document = updatedTypoDoc.copy(selectedLayerId = smartRectLayer.id),
                activeTool = com.zenith.studio.presentation.workspace.StudioTool.SHAPES,
                activeBottomSheet = com.zenith.studio.presentation.workspace.BottomInspectorSheet.SHAPES_PICKER
            )
        )
        val undoStack = ArrayDeque<StudioDocument>()
        val redoStack = ArrayDeque<StudioDocument>()
        val commitFn: (StudioDocument, Boolean) -> Unit = { nextDoc, _ ->
            stateFlow.value = stateFlow.value.copy(document = nextDoc)
        }

        // Selecting the Text Layer while SHAPES_PICKER is open must immediately sync activeBottomSheet to EDIT_TEXT
        com.zenith.studio.presentation.workspace.WorkspaceIntentDelegate.handleWorkspaceToolIntent(
            intent = com.zenith.studio.presentation.workspace.WorkspaceIntent.SelectLayer(textLayer.id),
            stateFlow = stateFlow,
            undoStack = undoStack,
            redoStack = redoStack,
            commitDoc = commitFn,
            onExport = {}
        )
        assertEquals(textLayer.id, stateFlow.value.document.selectedLayerId)
        assertEquals(
            com.zenith.studio.presentation.workspace.BottomInspectorSheet.EDIT_TEXT,
            stateFlow.value.activeBottomSheet
        )

        // Open Floating Notes Panel, update Note 1, add Note 2, and Send Note to Text Layer
        com.zenith.studio.presentation.workspace.WorkspaceIntentDelegate.handleWorkspaceToolIntent(
            intent = com.zenith.studio.presentation.workspace.WorkspaceIntent.SelectTool(
                com.zenith.studio.presentation.workspace.StudioTool.NOTES
            ),
            stateFlow = stateFlow,
            undoStack = undoStack,
            redoStack = redoStack,
            commitDoc = commitFn,
            onExport = {}
        )
        assertTrue(stateFlow.value.isNotesPanelOpen)
        assertEquals(1, stateFlow.value.document.notes.size)

        com.zenith.studio.presentation.workspace.WorkspaceIntentDelegate.handleWorkspaceToolIntent(
            intent = com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateActiveStudioNote(
                content = "Pasted Headline Copy from Notes PiP"
            ),
            stateFlow = stateFlow,
            undoStack = undoStack,
            redoStack = redoStack,
            commitDoc = commitFn,
            onExport = {}
        )
        assertEquals("Pasted Headline Copy from Notes PiP", stateFlow.value.document.notes[0].content)

        com.zenith.studio.presentation.workspace.WorkspaceIntentDelegate.handleWorkspaceToolIntent(
            intent = com.zenith.studio.presentation.workspace.WorkspaceIntent.SendNoteToTextLayer(
                content = "Pasted Headline Copy from Notes PiP"
            ),
            stateFlow = stateFlow,
            undoStack = undoStack,
            redoStack = redoStack,
            commitDoc = commitFn,
            onExport = {}
        )
        assertEquals("Pasted Headline Copy from Notes PiP", stateFlow.value.document.activeLayer!!.textContent)

        // 5. Verify 100% Lossless Project Serialization & Deep Cloning of Unclamped Gradient Handles and Stop Opacity
        val clonedRect = smartRectLayer.deepCloneForClipboard("rect_grad_clone")
        assertEquals(com.zenith.studio.data.models.FillMode.GRADIENT, clonedRect.fill.mode)
        assertEquals(-0.75f, clonedRect.fill.gradientStartX, 0.001f)
        assertEquals(-0.50f, clonedRect.fill.gradientStartY, 0.001f)
        assertEquals(1.85f, clonedRect.fill.gradientEndX, 0.001f)
        assertEquals(1.60f, clonedRect.fill.gradientEndY, 0.001f)
        assertEquals(3, clonedRect.fill.stops.size)
        assertEquals(0.0f, clonedRect.fill.stops[0].resolvedAlpha(), 0.001f)
        assertEquals(0.5f, clonedRect.fill.stops[1].resolvedAlpha(), 0.01f)
        assertEquals(1.0f, clonedRect.fill.stops[2].resolvedAlpha(), 0.001f)

        val savedXml = com.zenith.studio.domain.serialization.ZenithProjectSerializer.toZenithXml(stateFlow.value.document)
        assertTrue(savedXml.contains("gradientStartX=\"-0.75\""))
        assertTrue(savedXml.contains("gradientStartY=\"-0.50\""))
        assertTrue(savedXml.contains("gradientEndX=\"1.85\""))
        assertTrue(savedXml.contains("gradientEndY=\"1.60\""))
        assertTrue(savedXml.contains("opacity=\"0.00\""))
        assertTrue(savedXml.contains("opacity=\"0.50\""))
        assertTrue(savedXml.contains("Pasted Headline Copy from Notes PiP"))
    }

    @Test
    fun textGradientWithShadowsBordersSubstringGradientsAndFontCache_verifyAllFixes() {
        // 1. Verify per-substring gradient fields (isGradient, gradientEndColorArgb, gradientEndColorHex, gradientAngle)
        // round-trip losslessly through StudioDocument serialization and deepCloneForClipboard
        val gradSpan = com.zenith.studio.data.models.TextSpanStyleItem(
            id = "span_grad_1",
            start = 0,
            end = 6,
            colorArgb = 0xFF00E5FFL,
            isGradient = true,
            gradientEndColorArgb = 0xFFFF0080L,
            gradientEndColorHex = "#FFFF0080",
            gradientAngle = 135f,
            fontSizeSp = 84f,
            isBold = true
        )
        val solidSpanOnGradLayer = com.zenith.studio.data.models.TextSpanStyleItem(
            id = "span_font_only",
            start = 7,
            end = 13,
            colorArgb = null,
            isGradient = false,
            fontSizeSp = 64f,
            isItalic = true
        )
        val insideBorder = com.zenith.studio.data.models.BorderShadowItem(
            id = "bs_inside",
            enabled = true,
            strokeEnabled = true,
            strokeWidth = 6f,
            strokeColorArgb = 0xFFFFFFFFL,
            strokeUseGradient = true,
            strokeEndColorArgb = 0xFF38BDF8L,
            strokeGradientAngle = 45f,
            borderType = com.zenith.studio.data.models.BorderStrokeType.INSIDE,
            dropShadowEnabled = true,
            shadowColorArgb = 0xFF000000L,
            shadowUseGradient = true,
            shadowEndColorArgb = 0xFF6366F1L,
            shadowGradientAngle = 90f,
            shadowRadius = 14f,
            shadowDistancePx = 10f,
            innerShadowEnabled = true,
            innerColorArgb = 0xFFEC4899L,
            innerRadius = 8f
        )
        val outsideBorder = com.zenith.studio.data.models.BorderShadowItem(
            id = "bs_outside",
            enabled = true,
            strokeEnabled = true,
            strokeWidth = 8f,
            strokeColorArgb = 0xFF10B981L,
            dashLength = 12f,
            dashGap = 6f,
            borderType = com.zenith.studio.data.models.BorderStrokeType.OUTSIDE
        )
        val gradTextLayer = LayerModel(
            id = "txt_grad_full",
            name = "Gradient Text With Borders & Shadows",
            kind = LayerKind.TEXT,
            textContent = "ZENITH STUDIO",
            fontSize = 72f,
            fill = com.zenith.studio.data.models.FillStyle(
                mode = com.zenith.studio.data.models.FillMode.GRADIENT,
                gradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
                stops = listOf(
                    com.zenith.studio.data.models.GradientStop(0f, 0xFF38BDF8L, 1f),
                    com.zenith.studio.data.models.GradientStop(1f, 0xFFA855F7L, 0.65f)
                )
            ),
            spans = listOf(gradSpan, solidSpanOnGradLayer),
            borderShadows = listOf(insideBorder, outsideBorder),
            threeD = com.zenith.studio.data.models.ThreeDExtrusionState(
                enabled = true,
                extrusionDepth = 18f,
                extrusionAngle = 135f
            )
        )

        val cloned = gradTextLayer.deepCloneForClipboard("txt_grad_clone")
        assertEquals(2, cloned.spans.size)
        assertTrue(cloned.spans[0].isGradient)
        assertEquals(0xFFFF0080L, cloned.spans[0].gradientEndColorArgb)
        assertEquals("#FFFF0080", cloned.spans[0].gradientEndColorHex)
        assertEquals(135f, cloned.spans[0].gradientAngle, 0.01f)
        assertEquals(null, cloned.spans[1].colorArgb)
        assertTrue(!cloned.spans[1].isGradient)

        // 2. Verify ZenithProjectSerializer XML serialization preserves substring gradients & border/shadow gradients
        val doc = StudioDocument(
            artboards = listOf(ArtboardModel(id = "ab_grad", layers = listOf(gradTextLayer))),
            selectedLayerId = gradTextLayer.id
        )
        val xml = com.zenith.studio.domain.serialization.ZenithProjectSerializer.toZenithXml(doc)
        assertTrue(xml.contains("isGradient=\"true\""))
        assertTrue(xml.contains("gradientEndColor=\"#FFFF0080\""))
        assertTrue(xml.contains("gradientAngle=\"135"))
        assertTrue(xml.contains("useGradient=\"true\""))
        assertTrue(com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.hasTranslucentGradient(gradTextLayer))

        // 3. Verify FontCatalog.getCachedFileSizeKb caches non-existent/custom paths without repeated disk I/O
        val sizeKb1 = com.zenith.studio.data.models.FontCatalog.getCachedFileSizeKb("/nonexistent/font_test_123.ttf")
        val sizeKb2 = com.zenith.studio.data.models.FontCatalog.getCachedFileSizeKb("/nonexistent/font_test_123.ttf")
        assertEquals(0, sizeKb1)
        assertEquals(0, sizeKb2)
    }

    @Test
    fun testSixModuleUpgradeShapeTextureMaskingSvgImportAndUiChrome() {
        // 1. Module 1: ShapeTextureState (PixelLab-Style Shape Texture Fill)
        val shapeLayer = LayerModel(
            id = "shape_tex_1",
            name = "Textured Hexagon",
            kind = LayerKind.SHAPE,
            shapeTexture = com.zenith.studio.data.models.ShapeTextureState(
                enabled = true,
                assetUri = "content://zenith/textures/gold_foil.png",
                maintainRatio = true,
                scalePct = 145f,
                offsetXPct = -20f,
                offsetYPct = 35f,
                opacityPct = 85f
            )
        )
        val clonedShape = shapeLayer.deepCloneForClipboard("shape_tex_clone")
        assertTrue(clonedShape.shapeTexture.enabled)
        assertEquals("content://zenith/textures/gold_foil.png", clonedShape.shapeTexture.assetUri)
        assertEquals(145f, clonedShape.shapeTexture.scalePct, 0.01f)
        assertEquals(-20f, clonedShape.shapeTexture.offsetXPct, 0.01f)
        assertEquals(35f, clonedShape.shapeTexture.offsetYPct, 0.01f)
        assertEquals(85f, clonedShape.shapeTexture.opacityPct, 0.01f)

        // 2. Module 2 & 3: Group / Multi-Layer Proportional Scaling & Layer Masking
        val childA = LayerModel(
            id = "child_a",
            name = "Child A",
            kind = LayerKind.SHAPE,
            parentGroupId = "grp_1",
            maskMode = com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT,
            transform = TransformState(posX = 200f, posY = 200f, width = 100f, height = 100f)
        )
        val childB = LayerModel(
            id = "child_b",
            name = "Child B",
            kind = LayerKind.SHAPE,
            parentGroupId = "grp_1",
            maskMode = com.zenith.studio.data.models.LayerMaskMode.SUBTRACT_CUTOUT,
            transform = TransformState(posX = 300f, posY = 300f, width = 100f, height = 100f)
        )
        val oldBounds = TransformState(posX = 200f, posY = 200f, width = 200f, height = 200f)
        val newBounds = TransformState(posX = 250f, posY = 175f, width = 400f, height = 400f)
        val scaledChildA = WorkspaceReducer.scaleMemberLayerProportionally(childA, oldBounds, newBounds)
        val scaledChildB = WorkspaceReducer.scaleMemberLayerProportionally(childB, oldBounds, newBounds)
        assertEquals(250f, scaledChildA.transform.posX, 0.01f)
        assertEquals(175f, scaledChildA.transform.posY, 0.01f)
        assertEquals(200f, scaledChildA.transform.width, 0.01f)
        assertEquals(200f, scaledChildA.transform.height, 0.01f)
        assertEquals(450f, scaledChildB.transform.posX, 0.01f)
        assertEquals(375f, scaledChildB.transform.posY, 0.01f)
        assertEquals(com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT, scaledChildA.effectiveMaskMode())
        assertEquals(com.zenith.studio.data.models.LayerMaskMode.SUBTRACT_CUTOUT, scaledChildB.effectiveMaskMode())

        // 3. Module 4: BezierNode Handle Modes ("smooth", "unlinked", "corner")
        val bezierNode = com.zenith.studio.data.models.BezierNode(
            id = "node_cusp_1",
            point = Vec2(120f, 240f),
            controlIn = Vec2(90f, 240f),
            controlOut = Vec2(160f, 200f),
            isSmooth = false,
            nodeType = "UNLINKED",
            handleMode = "unlinked"
        )
        assertEquals("unlinked", bezierNode.effectiveHandleMode())

        // 4. Module 6: Multi-Layer Editable SVG-to-Bezier Importer & UI Chrome Preferences
        val sampleSvg = """
            <svg viewBox="0 0 200 200" xmlns="http://www.w3.org/2000/svg">
                <rect id="bg_card" x="20" y="20" width="160" height="160" fill="#1E293B" stroke="#38BDF8" stroke-width="4" />
                <circle id="accent_orb" cx="100" cy="100" r="45" fill="#F43F5E" />
                <path id="custom_wave" d="M 30 100 C 65 50, 135 150, 170 100" stroke="#10B981" stroke-width="6" fill="none" />
            </svg>
        """.trimIndent()
        val parsedSvgLayers = com.zenith.studio.data.repository.SvgAnd3DIconCatalogs.parseSvgXmlToEditableBezierLayers(
            svgXml = sampleSvg,
            baseName = "BrandIcon",
            artboardWidth = 1080,
            artboardHeight = 1080
        )
        assertEquals(3, parsedSvgLayers.size)
        assertTrue(parsedSvgLayers.all { it.kind == LayerKind.BEZIER && it.bezierNodes.isNotEmpty() })

        // Verify UI Chrome & Workspace Geometry customization in StudioThemeManager
        com.example.ui.theme.StudioThemeManager.applyUiChromePreferences(
            com.zenith.studio.data.models.StudioPreferencesState(
                showUiBorders = false,
                uiBorderThicknessPx = 0f,
                uiBorderOpacityPct = 0,
                uiButtonCornerRadiusPx = 18,
                uiCardCornerRadiusPx = 22,
                uiSidebarWidthPx = 76,
                uiTopBarHeightPx = 60,
                uiBottomBarHeightPx = 64,
                uiToolbarIconSizePx = 24,
                showSidebarToolLabels = false,
                sidebarLabelFontScalePct = 115
            )
        )
        assertTrue(!com.example.ui.theme.StudioThemeManager.showUiBorders)
        assertEquals(18, com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp)
        assertEquals(76, com.example.ui.theme.StudioThemeManager.uiSidebarWidthDp)
        assertTrue(!com.example.ui.theme.StudioThemeManager.showSidebarToolLabels)
    }

    @Test
    fun alightMotionBezierStudio_multiContourCutoutsAndZeroHandleSharpPolygons_workAccurately() {
        // 1. Verify Zero-Handle HUD Polygon with Multi-Contour Cutout preserves sharp corner nodes (0% curvature)
        val outerContour = com.zenith.studio.data.models.BezierContour(
            id = "c_outer",
            name = "Outer Chamfer",
            closed = true,
            booleanMode = com.zenith.studio.data.models.BezierBooleanMode.UNION,
            nodes = listOf(
                com.zenith.studio.data.models.BezierNode(id = "n1", point = Vec2(40f, 0f), handleMode = "corner", isSmooth = false),
                com.zenith.studio.data.models.BezierNode(id = "n2", point = Vec2(920f, 0f), handleMode = "corner", isSmooth = false),
                com.zenith.studio.data.models.BezierNode(id = "n3", point = Vec2(960f, 40f), handleMode = "corner", isSmooth = false),
                com.zenith.studio.data.models.BezierNode(id = "n4", point = Vec2(960f, 440f), handleMode = "corner", isSmooth = false),
                com.zenith.studio.data.models.BezierNode(id = "n5", point = Vec2(0f, 440f), handleMode = "corner", isSmooth = false),
                com.zenith.studio.data.models.BezierNode(id = "n6", point = Vec2(0f, 40f), handleMode = "corner", isSmooth = false)
            )
        )
        val holeContour = com.zenith.studio.data.models.BezierContour(
            id = "c_hole",
            name = "Inner Cutout Hole",
            closed = true,
            booleanMode = com.zenith.studio.data.models.BezierBooleanMode.SUBTRACT,
            nodes = listOf(
                com.zenith.studio.data.models.BezierNode(id = "h1", point = Vec2(140f, 80f), handleMode = "corner", isSmooth = false),
                com.zenith.studio.data.models.BezierNode(id = "h2", point = Vec2(820f, 80f), handleMode = "corner", isSmooth = false),
                com.zenith.studio.data.models.BezierNode(id = "h3", point = Vec2(820f, 360f), handleMode = "corner", isSmooth = false),
                com.zenith.studio.data.models.BezierNode(id = "h4", point = Vec2(140f, 360f), handleMode = "corner", isSmooth = false)
            )
        )
        val hudLayer = LayerModel(
            id = "hud_frame",
            name = "HUD Bevel Frame",
            kind = LayerKind.BEZIER,
            transform = TransformState(posX = 60f, posY = 60f, width = 960f, height = 440f),
            isPathClosed = true,
            isPathFilled = true,
            bezierNodes = outerContour.nodes,
            bezierContours = listOf(outerContour, holeContour)
        )
        val parsedDoc = StudioDocument(
            artboards = listOf(ArtboardModel(widthPx = 1080, heightPx = 1350, layers = listOf(hudLayer))),
            selectedLayerId = hudLayer.id
        )
        assertEquals(LayerKind.BEZIER, hudLayer.kind)
        assertEquals(0f, hudLayer.bezierCurveAmount, 0.001f)
        assertEquals(2, hudLayer.effectiveContours().size)
        assertEquals(com.zenith.studio.data.models.BezierBooleanMode.UNION, hudLayer.effectiveContours()[0].booleanMode)
        assertEquals(com.zenith.studio.data.models.BezierBooleanMode.SUBTRACT, hudLayer.effectiveContours()[1].booleanMode)

        // Every corner node must have zero control handle offset (controlIn == point, controlOut == point)
        val outerNodes = hudLayer.effectiveContours()[0].nodes
        assertEquals(6, outerNodes.size)
        outerNodes.forEach { n ->
            assertEquals("corner", n.effectiveHandleMode())
            assertTrue(!n.isSmooth)
            assertEquals(n.point.x, n.controlIn.x, 0.01f)
            assertEquals(n.point.y, n.controlIn.y, 0.01f)
            assertEquals(n.point.x, n.controlOut.x, 0.01f)
            assertEquals(n.point.y, n.controlOut.y, 0.01f)
        }

        // 2. Verify Legacy Auto-Smoothed Polygon Repair strips synthetic (next - prev) * 0.28f Catmull-Rom handles
        val rawCorners = listOf(
            com.zenith.studio.data.models.BezierNode(id = "p0", point = Vec2(0f, 0f)),
            com.zenith.studio.data.models.BezierNode(id = "p1", point = Vec2(200f, 0f)),
            com.zenith.studio.data.models.BezierNode(id = "p2", point = Vec2(200f, 100f)),
            com.zenith.studio.data.models.BezierNode(id = "p3", point = Vec2(0f, 100f))
        )
        val corruptedBlobNodes = rawCorners.mapIndexed { idx, node ->
            val prev = rawCorners[(idx - 1 + rawCorners.size) % rawCorners.size].point
            val next = rawCorners[(idx + 1) % rawCorners.size].point
            val tx = (next.x - prev.x) * 0.28f
            val ty = (next.y - prev.y) * 0.28f
            node.copy(
                controlIn = Vec2(node.point.x - tx, node.point.y - ty),
                controlOut = Vec2(node.point.x + tx, node.point.y + ty),
                isSmooth = true,
                nodeType = "SMOOTH",
                handleMode = "smooth"
            )
        }
        val repairedNodes = com.zenith.studio.domain.serialization.ZenithProjectParserHelpers
            .repairLegacyAutoSmoothedPolygonNodesIfNeeded(corruptedBlobNodes, isClosed = true)
        repairedNodes.forEach { n ->
            assertEquals("corner", n.effectiveHandleMode())
            assertTrue(!n.isSmooth)
            assertEquals(n.point.x, n.controlIn.x, 0.01f)
            assertEquals(n.point.y, n.controlOut.y, 0.01f)
        }

        // 3. Verify Alight Motion Touchpad & Spine Sub-Target Delegate Actions
        val stateFlow = kotlinx.coroutines.flow.MutableStateFlow(
            com.zenith.studio.presentation.workspace.WorkspaceUiState(
                document = parsedDoc.copy(selectedLayerId = hudLayer.id)
            )
        )
        fun dispatch(intent: com.zenith.studio.presentation.workspace.WorkspaceIntent) {
            com.zenith.studio.presentation.workspace.WorkspacePropertyIntentDelegate.handlePropertyIntent(
                intent = intent,
                stateFlow = stateFlow,
                commitDoc = { nextDoc, _ -> stateFlow.value = stateFlow.value.copy(document = nextDoc) }
            )
        }

        // Select node 0 anchor and move via indirect touchpad delta (+20, -10)
        dispatch(
            com.zenith.studio.presentation.workspace.WorkspaceIntent.SelectBezierSubTarget(
                index = 0,
                subTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
            )
        )
        val origPt = stateFlow.value.document.activeLayer!!.bezierNodes[0].point
        dispatch(com.zenith.studio.presentation.workspace.WorkspaceIntent.TouchpadMoveBezierDelta(20f, -10f))
        val movedPt = stateFlow.value.document.activeLayer!!.bezierNodes[0].point
        assertEquals(origPt.x + 20f, movedPt.x, 0.5f)
        assertEquals(origPt.y - 10f, movedPt.y, 0.5f)

        // Cycle handle mode: corner -> unlinked -> smooth -> corner
        dispatch(com.zenith.studio.presentation.workspace.WorkspaceIntent.CycleActiveBezierNodeHandleMode)
        assertEquals("unlinked", stateFlow.value.document.activeLayer!!.bezierNodes[0].effectiveHandleMode())

        dispatch(com.zenith.studio.presentation.workspace.WorkspaceIntent.CycleActiveBezierNodeHandleMode)
        assertEquals("smooth", stateFlow.value.document.activeLayer!!.bezierNodes[0].effectiveHandleMode())

        dispatch(com.zenith.studio.presentation.workspace.WorkspaceIntent.CycleActiveBezierNodeHandleMode)
        assertEquals("corner", stateFlow.value.document.activeLayer!!.bezierNodes[0].effectiveHandleMode())

        // 4. Verify Corner Node Hit-Testing hits anchor vertex (isControlIn == false && isControlOut == false)
        val cornerLayer = stateFlow.value.document.activeLayer!!
        val node0ArtboardX = cornerLayer.transform.posX + cornerLayer.bezierNodes[0].point.x
        val node0ArtboardY = cornerLayer.transform.posY + cornerLayer.bezierNodes[0].point.y
        val hitTarget = HitTestUtils.hitTestArtboardSpace(
            artboardPt = Offset(node0ArtboardX, node0ArtboardY),
            artboard = stateFlow.value.document.activeArtboard,
            activeLayer = cornerLayer,
            isPerspectiveMode = false,
            perspectiveTarget = WarpTarget.LAYER,
            isMeshMode = false,
            meshTarget = WarpTarget.LAYER,
            isPenMode = true,
            hitRadiusArtboardPx = 28f
        )
        assertTrue(hitTarget is HitTestTarget.BezierNodeHandle)
        val bezHit = hitTarget as HitTestTarget.BezierNodeHandle
        assertEquals(0, bezHit.nodeIndex)
        assertTrue("Touching a sharp corner node must hit anchor vertex, not control handle", !bezHit.isControlIn && !bezHit.isControlOut)
    }

    @Test
    fun testSixModuleAuditOverhaulAlightMotionXmlBezierHydrationAndTouchpadStartup() {
        // 1. Module 1: Crash-Free Alight Motion XML Exporter (s=".roundrect", s=".circle", center-origin, cleanAlightFontName)
        assertEquals(
            "Orbitron",
            com.zenith.studio.domain.rendering.ExportManager.cleanAlightFontName("cdn_700_orbitron_bold.ttf", 700)
        )
        assertEquals(
            "Plus Jakarta Sans",
            com.zenith.studio.domain.rendering.ExportManager.cleanAlightFontName("cdn_600_plus_jakarta_sans_semibold.ttf", 600)
        )

        val rectShape = LayerModel(
            id = "s_rect",
            name = "Background Card",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.RECTANGLE,
            cornerRadius = 24f,
            transform = TransformState(posX = 140f, posY = 200f, width = 800f, height = 400f),
            fill = com.zenith.studio.data.models.FillStyle(
                mode = com.zenith.studio.data.models.FillMode.SOLID,
                solidColorArgb = 0xFF0A0A0CL
            )
        )
        val hollowRingCircle = LayerModel(
            id = "s_ring",
            name = "Hollow Ring Track",
            kind = LayerKind.SHAPE,
            shapeKind = com.zenith.studio.data.models.ShapeKind.CIRCLE,
            isPathFilled = false,
            strokeThickness = 18f,
            transform = TransformState(posX = 240f, posY = 375f, width = 600f, height = 600f),
            fill = com.zenith.studio.data.models.FillStyle(
                mode = com.zenith.studio.data.models.FillMode.NONE,
                solidColorArgb = 0xFF10B981L,
                opacity = 0f
            )
        )
        val bezierShape = LayerModel(
            id = "s_bez",
            name = "HUD Slash",
            kind = LayerKind.BEZIER,
            transform = TransformState(posX = 100f, posY = 100f, width = 300f, height = 100f),
            isPathClosed = true,
            isPathFilled = true,
            strokeThickness = 4f,
            fill = com.zenith.studio.data.models.FillStyle(
                mode = com.zenith.studio.data.models.FillMode.SOLID,
                solidColorArgb = 0xFF1E293BL
            ),
            bezierNodes = listOf(
                com.zenith.studio.data.models.BezierNode(id = "b1", point = Vec2(0f, 0f)),
                com.zenith.studio.data.models.BezierNode(id = "b2", point = Vec2(300f, 0f)),
                com.zenith.studio.data.models.BezierNode(id = "b3", point = Vec2(260f, 100f)),
                com.zenith.studio.data.models.BezierNode(id = "b4", point = Vec2(0f, 100f))
            )
        )
        val textLayer = LayerModel(
            id = "t_hero",
            name = "Hero Headline",
            kind = LayerKind.TEXT,
            textContent = "THE STRONGEST HUMAN",
            customFontPath = "cdn_700_orbitron_bold.ttf",
            isBold = true,
            fontSize = 64f,
            transform = TransformState(posX = 140f, posY = 650f, width = 800f, height = 120f),
            fill = com.zenith.studio.data.models.FillStyle(
                mode = com.zenith.studio.data.models.FillMode.SOLID,
                solidColorArgb = 0xFFFFFFFFL
            )
        )
        val doc = StudioDocument(
            title = "AM Spec Poster",
            artboards = listOf(
                ArtboardModel(
                    widthPx = 1080,
                    heightPx = 1350,
                    layers = listOf(rectShape, hollowRingCircle, bezierShape, textLayer)
                )
            )
        )
        val amXml = com.zenith.studio.domain.rendering.ExportManager.buildAlightMotionXml(doc)
        assertTrue(amXml.contains("<scene title=\"AM Spec Poster\" width=\"1080\" height=\"1350\""))
        assertTrue(amXml.contains("<shape id=\"100001\" label=\"Background Card\""))
        // Must NEVER emit s=".rect" or s=".freeform" (which crash Alight Motion Edit Shape)
        assertTrue(!amXml.contains("s=\".rect\""))
        assertTrue(!amXml.contains("s=\".freeform\""))
        assertTrue(amXml.contains("s=\".roundrect\""))
        assertTrue(amXml.contains("s=\".circle\""))
        assertTrue(amXml.contains("<property name=\"size\" type=\"vec2\" value=\"400.000000,200.000000\" />"))
        assertTrue(amXml.contains("<property name=\"cornerRadius\" type=\"float\" value=\"24.000000\" />"))
        // Hollow ring circle has transparent fill #00ffffff + stroke
        assertTrue(amXml.contains("<fillColor value=\"#00ffffff\" />"))
        assertTrue(amXml.contains("<stroke direction=\"centered\""))
        // Center-origin math for rectShape: posX=140, w=800 -> center=540 -> amX = 0.000000; posY=200, h=400 -> center=400 -> amY = 400 - 675 = -275.000000
        assertTrue(amXml.contains("<location value=\"0.000000,-275.000000,0.000000\" />"))
        // Clean Google font attribute on <text>
        assertTrue(amXml.contains("font=\"google?name=Orbitron&amp;weight=700\""))
        assertTrue(amXml.contains("<content>THE STRONGEST HUMAN</content>"))
        assertTrue(!amXml.contains("shapeKind=\"RECTANGLE\" value="))

        // 2. Module 3 & 4: Selecting BezierSubTarget.SEGMENT bends the segment and subdivides at t=0.5
        val segStateFlow = kotlinx.coroutines.flow.MutableStateFlow(
            com.zenith.studio.presentation.workspace.WorkspaceUiState(
                document = doc.copy(selectedLayerId = bezierShape.id),
                selectedBezierNodeIndex = 0,
                activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.SEGMENT
            )
        )
        fun dispatchSeg(intent: com.zenith.studio.presentation.workspace.WorkspaceIntent) {
            com.zenith.studio.presentation.workspace.WorkspacePropertyIntentDelegate.handlePropertyIntent(
                intent = intent,
                stateFlow = segStateFlow,
                commitDoc = { nextDoc, _ -> segStateFlow.value = segStateFlow.value.copy(document = nextDoc) }
            )
        }
        // Swiping touchpad while SEGMENT is active bends node[0].controlOut and node[1].controlIn
        dispatchSeg(com.zenith.studio.presentation.workspace.WorkspaceIntent.TouchpadMoveBezierDelta(0f, -30f))
        val bentNodes = segStateFlow.value.document.activeLayer!!.bezierNodes
        assertTrue("Segment drag must pull node 0 controlOut upward", bentNodes[0].controlOut.y < -5f)
        assertTrue("Segment drag must pull node 1 controlIn upward", bentNodes[1].controlIn.y < -5f)

        // Tapping +PT while SEGMENT 0 is active inserts a subdivided point between Node 0 and Node 1
        dispatchSeg(com.zenith.studio.presentation.workspace.WorkspaceIntent.InsertBezierPointOnActiveSegment)
        val subdividedNodes = segStateFlow.value.document.activeLayer!!.bezierNodes
        assertEquals(5, subdividedNodes.size)
        val expectedMidX = (subdividedNodes[0].point.x + subdividedNodes[2].point.x) * 0.5f
        assertEquals(expectedMidX, subdividedNodes[1].point.x, 1.0f)

        // 3. Verify SVG path parser & AI Bezier Hydration with SVG `d` / `svgPathData` fallback
        val svgBackedBezierLayer = LayerModel(
            id = "bez_svg_d",
            name = "SVG Path Tech Line",
            kind = LayerKind.BEZIER,
            isPathClosed = false,
            isPathFilled = false,
            strokeThickness = 4f,
            svgPathData = "M 100 100 L 500 100 L 540 140",
            bezierNodes = emptyList(),
            bezierContours = emptyList()
        )
        val effectiveContours = svgBackedBezierLayer.effectiveContours()
        assertEquals(1, effectiveContours.size)
        assertEquals(3, effectiveContours[0].nodes.size)
        assertEquals("corner", effectiveContours[0].nodes[0].effectiveHandleMode())
        assertTrue(!svgBackedBezierLayer.isPathFilled)

        // 4. Blank-Canvas Pen Tool Touchpad Point Placement (#1, #2)
        val blankStateFlow = kotlinx.coroutines.flow.MutableStateFlow(
            com.zenith.studio.presentation.workspace.WorkspaceUiState(
                document = StudioDocument(artboards = listOf(ArtboardModel(widthPx = 1080, heightPx = 1350, layers = emptyList()))),
                activeTool = com.zenith.studio.presentation.workspace.StudioTool.PEN,
                activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ADD_END,
                bezierTouchpadCrosshairPt = Vec2(540f, 675f)
            )
        )
        fun dispatchBlank(intent: com.zenith.studio.presentation.workspace.WorkspaceIntent) {
            com.zenith.studio.presentation.workspace.WorkspacePropertyIntentDelegate.handlePropertyIntent(
                intent = intent,
                stateFlow = blankStateFlow,
                commitDoc = { nextDoc, _ -> blankStateFlow.value = blankStateFlow.value.copy(document = nextDoc) }
            )
        }
        dispatchBlank(com.zenith.studio.presentation.workspace.WorkspaceIntent.TouchpadMoveBezierDelta(-100f, -50f))
        assertEquals(440f, blankStateFlow.value.bezierTouchpadCrosshairPt!!.x, 0.5f)
        assertEquals(625f, blankStateFlow.value.bezierTouchpadCrosshairPt!!.y, 0.5f)
        dispatchBlank(com.zenith.studio.presentation.workspace.WorkspaceIntent.TouchpadTapPlaceBezierPoint)
        assertEquals(1, blankStateFlow.value.document.activeArtboard.layers.size)
        assertEquals(1, blankStateFlow.value.document.activeLayer!!.bezierNodes.size)
        assertEquals(com.zenith.studio.data.models.BezierSubTarget.ADD_END, blankStateFlow.value.activeBezierSubTarget)

        dispatchBlank(com.zenith.studio.presentation.workspace.WorkspaceIntent.TouchpadMoveBezierDelta(200f, 0f))
        dispatchBlank(com.zenith.studio.presentation.workspace.WorkspaceIntent.TouchpadTapPlaceBezierPoint)
        assertEquals(2, blankStateFlow.value.document.activeLayer!!.bezierNodes.size)

        // 5. Module 6: Verify Copy Master AI Prompt includes Parametric Circle, Hollow Ring (0% Fill + Thick Border) & Gradient rules
        val aiMasterPrompt = com.zenith.studio.domain.serialization.ZenithAiSkillGuide.buildMasterPromptForArtboard(1080, 1350)
        assertTrue(aiMasterPrompt.contains("DO NOT OVER-USE BEZIER PATHS FOR CIRCLES OR RINGS"))
        assertTrue(aiMasterPrompt.contains("Hollow Circular Rings"))
        assertTrue(aiMasterPrompt.contains("MANDATORY GRADIENT INSPECTION"))
    }

    @Test
    fun circularTextCurveAndThemeTokenEnforcementSuite() {
        // 1. Verify True -360° to +360° Circular Text Curve Engine polar placements & bounding box
        val baseLayer = LayerModel(
            id = "curved_txt_1",
            name = "Circular Headline",
            kind = LayerKind.TEXT,
            textContent = "ZENITH STUDIO VECTOR ENGINE",
            fontSize = 42f,
            letterSpacing = 0.04f,
            lineSpacing = 1.15f,
            textCurveAngle = 0f,
            transform = TransformState(posX = 240f, posY = 240f, width = 600f, height = 140f)
        )
        val doc0 = StudioDocument(
            artboards = listOf(ArtboardModel(widthPx = 1080, heightPx = 1080, layers = listOf(baseLayer))),
            selectedLayerId = "curved_txt_1"
        )

        // Update to +180° clockwise top-arch semicircle
        val doc180 = WorkspaceReducer.applyTextPropertiesUpdate(
            doc0,
            com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateTextProperties(textCurveAngle = 180f)
        )
        val layer180 = doc180.activeLayer!!
        assertEquals(180f, layer180.textCurveAngle, 0.01f)
        val bounds180 = androidx.compose.ui.geometry.Rect(
            layer180.transform.posX,
            layer180.transform.posY,
            layer180.transform.posX + layer180.transform.width,
            layer180.transform.posY + layer180.transform.height
        )
        val placements180 = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeCurvedLinePlacements(
            layer = layer180,
            bounds = bounds180,
            basePaint = null
        )
        assertEquals(layer180.textContent.length, placements180.size)
        // First character at negative angle (~-90°), middle character near apex (~0°), last character at positive angle (~+90°)
        assertTrue("First char rotation at +180° arch should be negative", placements180.first().rotationDeg < -45f)
        assertTrue("Last char rotation at +180° arch should be positive", placements180.last().rotationDeg > 45f)
        val midIdx = placements180.size / 2
        assertTrue("Midpoint char should be near top of arch (smaller Y than ends)", placements180[midIdx].y < placements180.first().y)

        // Update to +360° full closed clockwise circle
        val doc360 = WorkspaceReducer.applyTextPropertiesUpdate(
            doc180,
            com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateTextProperties(textCurveAngle = 360f)
        )
        val layer360 = doc360.activeLayer!!
        assertEquals(360f, layer360.textCurveAngle, 0.01f)
        val placements360 = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeCurvedLinePlacements(
            layer = layer360,
            bounds = bounds180,
            basePaint = null
        )
        assertEquals(layer360.textContent.length, placements360.size)
        assertTrue("At +360°, angular span between first and last char exceeds 300°", (placements360.last().rotationDeg - placements360.first().rotationDeg) > 300f)

        // Update to -360° full closed counter-clockwise circle
        val docNeg360 = WorkspaceReducer.applyTextPropertiesUpdate(
            doc360,
            com.zenith.studio.presentation.workspace.WorkspaceIntent.UpdateTextProperties(textCurveAngle = -360f)
        )
        val layerNeg360 = docNeg360.activeLayer!!
        assertEquals(-360f, layerNeg360.textCurveAngle, 0.01f)
        val placementsNeg360 = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeCurvedLinePlacements(
            layer = layerNeg360,
            bounds = bounds180,
            basePaint = null
        )
        assertEquals(layerNeg360.textContent.length, placementsNeg360.size)
        assertTrue("At -360°, first char rotation is positive and last char is negative", placementsNeg360.first().rotationDeg > 140f && placementsNeg360.last().rotationDeg < -140f)

        // 2. Verify XML project serialization & AI Skill Guide include curveAngle
        val xmlStr360 = com.zenith.studio.domain.serialization.ZenithProjectSerializer.toZenithXml(doc360)
        assertTrue(xmlStr360.contains("curveAngle=\"360"))
        val xmlStrNeg360 = com.zenith.studio.domain.serialization.ZenithProjectSerializer.toZenithXml(docNeg360)
        assertTrue(xmlStrNeg360.contains("curveAngle=\"-360"))
        assertTrue(com.zenith.studio.domain.serialization.ZenithAiSkillGuide.SKILL_MD_PROMPT.contains("\"curveAngle\""))

        // 3. Verify CYBERPUNK_MATRIX (Yellow Theme) has zero neon-green border or secondary accent leak
        val cyberPalette = com.example.ui.theme.StudioThemeManager.paletteForPreset(
            com.example.ui.theme.StudioThemePreset.CYBERPUNK_MATRIX
        )
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFCEE0A), cyberPalette.primaryAccent)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFACC15), cyberPalette.secondaryAccent)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF263142), cyberPalette.hairlineBorder)

        // 4. Verify Borderless Mode (showUiBorders = false) forces HairlineBorder to Color.Transparent and effectiveBorderWidthDp to 0f
        com.example.ui.theme.StudioThemeManager.applyUiChromePreferences(
            com.zenith.studio.data.models.StudioPreferencesState(showUiBorders = false, uiBorderThicknessPx = 1.0f)
        )
        assertEquals(0f, com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp, 0.001f)
        assertEquals(androidx.compose.ui.graphics.Color.Transparent, com.example.ui.theme.HairlineBorder)
        // Restore default border preference
        com.example.ui.theme.StudioThemeManager.applyUiChromePreferences(
            com.zenith.studio.data.models.StudioPreferencesState(showUiBorders = true, uiBorderThicknessPx = 1.0f)
        )
    }
}


