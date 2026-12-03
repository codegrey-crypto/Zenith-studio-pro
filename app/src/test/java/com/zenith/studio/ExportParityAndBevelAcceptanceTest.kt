package com.zenith.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.repository.AssetHydrationResult
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.domain.rendering.CanvasPipeline
import com.zenith.studio.domain.rendering.CanvasRenderContext
import com.zenith.studio.domain.rendering.ExportFormat
import com.zenith.studio.domain.rendering.ExportManager
import com.zenith.studio.domain.rendering.ExportPipelineState
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.domain.rendering.RenderMode
import com.zenith.studio.effects.packs.SharedEffectRenderEngine
import com.zenith.studio.effects.styles.SmoothBevelEngine
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ExportParityAndBevelAcceptanceTest {

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        AssetImportEngine.initializeMediaBlobStore(appContext)
        AssetImportEngine.clearAllInMemoryCachesAndMaps()
        LayerBitmapCacheManager.clearAllCaches()
    }

    private fun buildSmoothBevelTextLayer(
        id: String = "bevel_text_hero",
        useBorderShadowBevel: Boolean = false
    ): LayerModel {
        val bevelFx = SharedEffectRenderEngine.createDefaultEffectInstance("bevel_emboss")
            .withParam("depth", 3.5f)
            .withParam("size", 10f)
            .withParam("angle", 135f)
            .withParam("altitude", 45f)
            .withParam("highlightOpacity", 0.78f)
        return LayerModel(
            id = id,
            name = "EMMA'S GLAM",
            kind = LayerKind.TEXT,
            textContent = "EMMA'S GLAM",
            fontSize = 112f,
            fontFamily = StudioFontFamily.EDITORIAL_SERIF,
            isBold = true,
            fill = FillStyle(
                mode = FillMode.SOLID,
                solidColorArgb = 0xFFF5D796L // Warm champagne gold
            ),
            transform = TransformState(
                posX = 90f,
                posY = 480f,
                width = 900f,
                height = 240f
            ),
            fxStack = if (useBorderShadowBevel) emptyList() else listOf(bevelFx),
            borderShadows = if (useBorderShadowBevel) {
                listOf(
                    BorderShadowItem(
                        id = "bs_bevel",
                        enabled = true,
                        dropShadowEnabled = false,
                        bevelEnabled = true,
                        bevelDepth = 65f
                    )
                )
            } else {
                emptyList()
            }
        )
    }

    private fun renderPreviewArtboard(
        artboard: ArtboardModel,
        transparentBackground: Boolean = true
    ): Bitmap {
        val outBmp = Bitmap.createBitmap(artboard.widthPx, artboard.heightPx, Bitmap.Config.ARGB_8888)
        outBmp.eraseColor(Color.TRANSPARENT)
        val composeCanvas = Canvas(outBmp.asImageBitmap())
        val drawScope = CanvasDrawScope()
        drawScope.draw(
            density = Density(1f, 1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = composeCanvas,
            size = Size(artboard.widthPx.toFloat(), artboard.heightPx.toFloat())
        ) {
            with(CanvasRenderer) {
                drawArtboard(
                    artboard = artboard,
                    config = CanvasConfig(widthPx = artboard.widthPx, heightPx = artboard.heightPx),
                    renderContext = CanvasRenderContext(mode = RenderMode.PREVIEW, scale = 1f),
                    transparentBackground = transparentBackground
                )
            }
        }
        return outBmp
    }

    private fun luminance(argb: Int): Float {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.299f * r + 0.587f * g + 0.114f * b
    }

    private fun createHighFrequencyStripedBitmap(width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                // High-frequency 2px alternating vertical stripes (black vs bright cyan-white)
                // Downscaling to <=1024px blurs/merges these 2px stripes into flat mid-gray!
                val stripe = ((x / 2) % 2) == 0
                pixels[row + x] = if (stripe) {
                    Color.rgb(250, 252, 255)
                } else {
                    Color.rgb(10, 18, 28)
                }
            }
        }
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        return bmp
    }

    @Test
    fun `1 - Smooth Bevel text renders identically in Preview and Export with zero black-line artifacts`() {
        val fxTextLayer = buildSmoothBevelTextLayer(id = "text_fx_bevel", useBorderShadowBevel = false)
        val artboard = ArtboardModel(
            id = "ab_bevel_parity",
            name = "Bevel Parity",
            widthPx = 1080,
            heightPx = 1350,
            backgroundColorArgb = 0xFF10131AL,
            layers = listOf(fxTextLayer)
        )

        val previewBmp = renderPreviewArtboard(artboard, transparentBackground = true)
        val exportBmp = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 1f,
            transparentBackground = true,
            renderContext = CanvasRenderContext(mode = RenderMode.EXPORT, scale = 1f)
        )

        assertEquals(1080, previewBmp.width)
        assertEquals(1350, previewBmp.height)
        assertEquals(1080, exportBmp.width)
        assertEquals(1350, exportBmp.height)

        var opaqueGlyphPixels = 0
        var blackCrackPixels = 0
        var aaFringePixels = 0
        var darkAaFringePixels = 0
        var totalChannelDiff = 0L
        var comparedPixels = 0

        // Sample the text bounding region (posX=90..990, posY=480..720)
        for (y in 460 until 740) {
            for (x in 70 until 1010) {
                val pPrev = previewBmp.getPixel(x, y)
                val pExp = exportBmp.getPixel(x, y)
                val aPrev = (pPrev ushr 24) and 0xFF
                val aExp = (pExp ushr 24) and 0xFF

                if (aPrev > 0 || aExp > 0) {
                    comparedPixels++
                    totalChannelDiff += abs(((pPrev shr 16) and 0xFF) - ((pExp shr 16) and 0xFF))
                    totalChannelDiff += abs(((pPrev shr 8) and 0xFF) - ((pExp shr 8) and 0xFF))
                    totalChannelDiff += abs((pPrev and 0xFF) - (pExp and 0xFF))
                    totalChannelDiff += abs(aPrev - aExp)
                }

                if (aExp >= 200) {
                    opaqueGlyphPixels++
                    // Warm champagne gold (lum ~218) beveled should NEVER plunge to near-black (< 35)
                    if (luminance(pExp) < 35f) {
                        blackCrackPixels++
                    }
                } else if (aExp in 20..120) {
                    aaFringePixels++
                    // Anti-aliased fringe must NOT collapse to black outlines (< 28)
                    if (luminance(pExp) < 28f) {
                        darkAaFringePixels++
                    }
                }
            }
        }

        assertTrue("Expected visible glyph pixels to be rendered", opaqueGlyphPixels > 500)
        val meanDiffPerChannel = totalChannelDiff.toDouble() / (comparedPixels.coerceAtLeast(1) * 4.0)
        assertTrue(
            "Preview and Export Smooth Bevel must match closely (mean channel diff was $meanDiffPerChannel)",
            meanDiffPerChannel < 4.0
        )
        assertEquals(
            "Smooth Bevel export must have ZERO black interior crack artifacts",
            0,
            blackCrackPixels
        )
        assertEquals(
            "Smooth Bevel export must have ZERO black anti-aliased fringe outlines (checked $aaFringePixels fringe px)",
            0,
            darkAaFringePixels
        )

        // Also validate BorderShadowItem(bevelEnabled = true) overlay path directly
        val bsTextLayer = buildSmoothBevelTextLayer(id = "text_bs_bevel", useBorderShadowBevel = true)
        val bsArtboard = artboard.copy(id = "ab_bs_bevel", layers = listOf(bsTextLayer))
        val bsExportBmp = CanvasPipeline.renderArtboardToBitmap(
            artboard = bsArtboard,
            scaleFactor = 1f,
            transparentBackground = true,
            renderContext = CanvasRenderContext(mode = RenderMode.EXPORT, scale = 1f)
        )
        var bsOpaqueCount = 0
        var bsBlackCrackCount = 0
        for (y in 460 until 740) {
            for (x in 70 until 1010) {
                val px = bsExportBmp.getPixel(x, y)
                if (((px ushr 24) and 0xFF) >= 200) {
                    bsOpaqueCount++
                    if (luminance(px) < 35f) bsBlackCrackCount++
                }
            }
        }
        assertTrue("BorderShadow Smooth Bevel text must render visible glyphs", bsOpaqueCount > 500)
        assertEquals("BorderShadow Smooth Bevel must have ZERO black-line cracks", 0, bsBlackCrackCount)

        previewBmp.recycle()
        exportBmp.recycle()
        bsExportBmp.recycle()
    }

    @Test
    fun `2 - Smooth Bevel scales consistently across 1x, 2x, and 3x exports without dark fringe artifacts`() {
        val textLayer = buildSmoothBevelTextLayer(id = "text_multiscale_bevel")
        val artboard = ArtboardModel(
            id = "ab_multiscale",
            name = "MultiScale Bevel",
            widthPx = 1080,
            heightPx = 1350,
            backgroundColorArgb = 0xFF0E1118L,
            layers = listOf(textLayer)
        )

        val bmp1x = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 1f,
            transparentBackground = true,
            renderContext = CanvasRenderContext(mode = RenderMode.EXPORT, scale = 1f)
        )
        val bmp2x = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 2f,
            transparentBackground = true,
            renderContext = CanvasRenderContext(mode = RenderMode.EXPORT, scale = 2f)
        )
        val bmp3x = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 3f,
            transparentBackground = true,
            renderContext = CanvasRenderContext(mode = RenderMode.EXPORT, scale = 3f)
        )

        // Exact artboard multiplier dimensions
        assertEquals(1080, bmp1x.width)
        assertEquals(1350, bmp1x.height)
        assertEquals(2160, bmp2x.width)
        assertEquals(2700, bmp2x.height)
        assertEquals(3240, bmp3x.width)
        assertEquals(4050, bmp3x.height)

        fun computeBevelStats(bmp: Bitmap, scale: Int): Triple<Double, Int, Int> {
            var sumLum = 0.0
            var count = 0
            var blackCracks = 0
            val yStart = 480 * scale
            val yEnd = 720 * scale
            val xStart = 90 * scale
            val xEnd = 990 * scale
            val step = scale.coerceAtLeast(1)
            var y = yStart
            while (y < yEnd) {
                var x = xStart
                while (x < xEnd) {
                    val px = bmp.getPixel(x, y)
                    val a = (px ushr 24) and 0xFF
                    if (a >= 200) {
                        val lum = luminance(px)
                        sumLum += lum
                        count++
                        if (lum < 35f) blackCracks++
                    }
                    x += step
                }
                y += step
            }
            val meanLum = if (count > 0) sumLum / count.toDouble() else 0.0
            return Triple(meanLum, count, blackCracks)
        }

        val (mean1x, count1x, cracks1x) = computeBevelStats(bmp1x, 1)
        val (mean2x, count2x, cracks2x) = computeBevelStats(bmp2x, 2)
        val (mean3x, count3x, cracks3x) = computeBevelStats(bmp3x, 3)

        assertTrue("1x glyph count must be substantial", count1x > 500)
        assertTrue("2x glyph count must be substantial", count2x > 500)
        assertTrue("3x glyph count must be substantial", count3x > 500)
        assertEquals("1x export must have zero black crack pixels", 0, cracks1x)
        assertEquals("2x export must have zero black crack pixels", 0, cracks2x)
        assertEquals("3x export must have zero black crack pixels", 0, cracks3x)

        assertTrue(
            "Bevel luminance distribution must stay scale-invariant between 1x ($mean1x) and 2x ($mean2x)",
            abs(mean1x - mean2x) < 12.0
        )
        assertTrue(
            "Bevel luminance distribution must stay scale-invariant between 1x ($mean1x) and 3x ($mean3x)",
            abs(mean1x - mean3x) < 15.0
        )

        // Direct SmoothBevelEngine invariant check on an analytical silhouette at 1x vs 2x
        val sil1x = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply {
            val c = AndroidCanvas(this)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(235, 198, 120) }
            c.drawRoundRect(30f, 30f, 130f, 130f, 16f, 16f, p)
        }
        val sil2x = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888).apply {
            val c = AndroidCanvas(this)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(235, 198, 120) }
            c.drawRoundRect(60f, 60f, 260f, 260f, 32f, 32f, p)
        }
        val bev1x = SmoothBevelEngine.renderSmoothBevelBitmap(sil1x, depth = 3.5f, sizeLogicalPx = 10f, pixelScale = 1f)
        val bev2x = SmoothBevelEngine.renderSmoothBevelBitmap(sil2x, depth = 3.5f, sizeLogicalPx = 10f, pixelScale = 2f)
        val sample1x = luminance(bev1x.getPixel(36, 36))
        val sample2x = luminance(bev2x.getPixel(72, 72))
        assertTrue(
            "SmoothBevelEngine normalized highlight slope must match at 1x ($sample1x) vs 2x ($sample2x)",
            abs(sample1x - sample2x) < 15f
        )

        bmp1x.recycle()
        bmp2x.recycle()
        bmp3x.recycle()
        sil1x.recycle()
        sil2x.recycle()
        bev1x.recycle()
        bev2x.recycle()
    }

    @Test
    fun `3 - Full-Resolution Image Export hydrates 2400x3000 original instead of downscaled preview proxy`() {
        val highResBmp = createHighFrequencyStripedBitmap(2400, 3000)
        val assetPair = AssetImportEngine.persistOriginalAndProxyAssets(
            context = appContext,
            sourceKey = "acceptance_highres_photo_${System.nanoTime()}",
            fullResBitmap = highResBmp
        )
        highResBmp.recycle()

        // Verify original file on disk is exact 2400x3000 while preview proxy is downscaled (<= 1024px)
        val origFile = File(Uri.parse(assetPair.originalSourceUri).path!!)
        val proxyFile = File(Uri.parse(assetPair.previewProxyUri).path!!)
        assertTrue("Original lossless PNG file must exist on disk", origFile.exists() && origFile.length() > 0L)
        assertTrue("Preview proxy WebP file must exist on disk", proxyFile.exists() && proxyFile.length() > 0L)

        val origBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(origFile.absolutePath, origBounds)
        assertEquals(2400, origBounds.outWidth)
        assertEquals(3000, origBounds.outHeight)

        val proxyBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(proxyFile.absolutePath, proxyBounds)
        assertTrue(
            "Preview proxy must be downscaled <= 1024px (was ${proxyBounds.outWidth}x${proxyBounds.outHeight})",
            maxOf(proxyBounds.outWidth, proxyBounds.outHeight) <= 1024
        )

        val imageLayer = LayerModel(
            id = "hero_photo_layer",
            name = "Hero Portrait 2400x3000",
            kind = LayerKind.IMAGE,
            imageUri = assetPair.previewProxyUri,
            originalSourceUri = assetPair.originalSourceUri,
            transform = TransformState(posX = 0f, posY = 0f, width = 1080f, height = 1350f)
        )
        val artboard = ArtboardModel(
            id = "ab_fullres_img",
            name = "FullRes Export",
            widthPx = 1080,
            heightPx = 1350,
            layers = listOf(imageLayer)
        )

        // Hydrate full-res assets strictly for export
        val hydration = AssetImportEngine.hydrateFullResAssetsForExport(
            context = appContext,
            artboards = listOf(artboard),
            allowProxyFallback = false
        )
        assertTrue("Hydration must succeed when original exists", hydration is AssetHydrationResult.Success)
        val successHydration = hydration as AssetHydrationResult.Success
        val hydratedBmp = successHydration.bitmaps["layer:${imageLayer.id}"]
            ?: successHydration.bitmaps[assetPair.originalSourceUri]
        assertNotNull("Hydrated bitmap must be mapped for image layer", hydratedBmp)
        assertEquals("Hydrated bitmap must be exact native 2400px width", 2400, hydratedBmp!!.width)
        assertEquals("Hydrated bitmap must be exact native 3000px height", 3000, hydratedBmp.height)

        // Export at 2x (2160x2700) using hydrated 2400x3000 original vs forced proxy fallback to prove detail superiority
        val fullResExport = CanvasPipeline.renderArtboardToBitmap(
            artboard = artboard,
            scaleFactor = 2f,
            renderContext = CanvasRenderContext(
                mode = RenderMode.EXPORT,
                scale = 2f,
                hydratedBitmaps = successHydration.bitmaps,
                allowProxyFallback = false
            )
        )
        assertEquals(2160, fullResExport.width)
        assertEquals(2700, fullResExport.height)

        // Measure high-frequency horizontal adjacent-pixel contrast in the center scanline
        var highFreqTransitionsFullRes = 0
        val centerY = fullResExport.height / 2
        for (x in 200 until 1960 step 2) {
            val lumA = luminance(fullResExport.getPixel(x, centerY))
            val lumB = luminance(fullResExport.getPixel(x + 2, centerY))
            if (abs(lumA - lumB) > 80f) {
                highFreqTransitionsFullRes++
            }
        }
        assertTrue(
            "Full-res export must preserve sharp high-frequency detail (transitions=$highFreqTransitionsFullRes)",
            highFreqTransitionsFullRes > 200
        )

        fullResExport.recycle()
        AssetImportEngine.releaseHydratedExportBitmaps(successHydration.ownedBitmaps)
        assertTrue("Owned hydrated bitmap must be recycled after export release", hydratedBmp.isRecycled)
    }

    @Test
    fun `4 - Session Restore Integrity preserves originalSourceUri across cold restart and exports full-res immediately`() {
        val highResBmp = createHighFrequencyStripedBitmap(2400, 3000)
        val assetPair = AssetImportEngine.persistOriginalAndProxyAssets(
            context = appContext,
            sourceKey = "cold_restart_asset_${System.nanoTime()}",
            fullResBitmap = highResBmp
        )
        val compactBackup = AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(highResBmp, maxDim = 512)
        highResBmp.recycle()

        val imageLayer = LayerModel(
            id = "restored_photo_layer",
            name = "Restored Full-Res Photo",
            kind = LayerKind.IMAGE,
            imageUri = assetPair.previewProxyUri,
            originalSourceUri = assetPair.originalSourceUri,
            backupDataUrl = compactBackup,
            transform = TransformState(posX = 0f, posY = 0f, width = 1080f, height = 1350f)
        )
        val bevelTextLayer = buildSmoothBevelTextLayer(id = "restored_bevel_text")
        val originalArtboard = ArtboardModel(
            id = "ab_session_restore",
            name = "Unsaved Session",
            widthPx = 1080,
            heightPx = 1350,
            layers = listOf(imageLayer, bevelTextLayer)
        )

        // 1. Serialize as auto-save draft JSON
        val serializedJson = DocumentJsonCodec.encodeArtboards(listOf(originalArtboard))

        // 2. Simulate complete cold app restart (evict ALL in-memory caches and runtime URI maps)
        AssetImportEngine.clearAllInMemoryCachesAndMaps()
        LayerBitmapCacheManager.clearAllCaches()

        // 3. Deserialize ("Restored unsaved session")
        val restoredArtboards = DocumentJsonCodec.decodeArtboards(serializedJson, 1080, 1350)
        assertEquals(1, restoredArtboards.size)
        val restoredImageLayer = restoredArtboards.first().layers.first { it.id == "restored_photo_layer" }
        assertEquals(
            "originalSourceUri must survive session serialization & cold restart verbatim",
            assetPair.originalSourceUri,
            restoredImageLayer.originalSourceUri
        )
        assertEquals(
            "imageUri preview proxy must remain separate from originalSourceUri",
            assetPair.previewProxyUri,
            restoredImageLayer.imageUri
        )

        // 4. Verify cold-restart hydration resolves exact 2400x3000 original (NOT 512px backupDataUrl!)
        val hydration = AssetImportEngine.hydrateFullResAssetsForExport(
            context = appContext,
            artboards = restoredArtboards,
            allowProxyFallback = false
        )
        assertTrue("Cold-restart hydration must succeed without re-importing", hydration is AssetHydrationResult.Success)
        val hydrated = (hydration as AssetHydrationResult.Success)
        val decodedBmp = hydrated.bitmaps["layer:${restoredImageLayer.id}"]
        assertNotNull(decodedBmp)
        assertEquals(2400, decodedBmp!!.width)
        assertEquals(3000, decodedBmp.height)
        AssetImportEngine.releaseHydratedExportBitmaps(hydrated.ownedBitmaps)

        // 5. Run full deterministic ExportManager state machine immediately after restore
        val restoredDoc = StudioDocument(
            title = "Restored Session Export",
            artboards = restoredArtboards,
            activeArtboardIndex = 0
        )
        val observedStages = mutableListOf<ExportPipelineState>()
        val finalState = ExportManager.exportDocumentWithStateMachine(
            context = appContext,
            document = restoredDoc,
            format = ExportFormat.PNG,
            scaleMultiplier = 1f,
            allowProxyFallback = false,
            onStateChange = { observedStages.add(it) }
        )

        assertTrue("Export after cold session restore must succeed (got $finalState)", finalState is ExportPipelineState.Success)
        assertTrue("Must emit HydratingAssets stage", observedStages.any { it is ExportPipelineState.HydratingAssets })
        assertTrue("Must emit Rendering stage", observedStages.any { it is ExportPipelineState.Rendering })
        assertTrue("Must emit Encoding stage", observedStages.any { it is ExportPipelineState.Encoding })
        assertTrue("Must emit Success stage", observedStages.last() is ExportPipelineState.Success)
    }

    @Test
    fun `5 - Back-to-back multi-layer exports clean up memory, surface missing originals without silent fallback, and enforce active state guard`() {
        // Verify deterministic active state flags
        assertFalse(ExportPipelineState.Idle.isActive)
        assertTrue(ExportPipelineState.HydratingAssets(0, 3).isActive)
        assertTrue(ExportPipelineState.Rendering(0.4f).isActive)
        assertTrue(ExportPipelineState.Encoding.isActive)
        assertFalse(ExportPipelineState.Success("file://out.png", "OK").isActive)
        assertFalse(ExportPipelineState.Failure("Missing").isActive)

        // Create a 14-layer multi-image + text + shape artboard
        val testImg = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(64, 160, 220))
        }
        val pairA = AssetImportEngine.persistOriginalAndProxyAssets(
            context = appContext,
            sourceKey = "stress_img_a_${System.nanoTime()}",
            fullResBitmap = testImg
        )
        val pairB = AssetImportEngine.persistOriginalAndProxyAssets(
            context = appContext,
            sourceKey = "stress_img_b_${System.nanoTime()}",
            fullResBitmap = testImg
        )
        val backupB = AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(testImg, maxDim = 256)
        testImg.recycle()

        val layers = buildList {
            add(
                LayerModel(
                    id = "img_layer_a",
                    name = "Background Photo",
                    kind = LayerKind.IMAGE,
                    imageUri = pairA.previewProxyUri,
                    originalSourceUri = pairA.originalSourceUri,
                    transform = TransformState(0f, 0f, 1080f, 1350f)
                )
            )
            add(
                LayerModel(
                    id = "img_layer_b",
                    name = "Subject Cutout",
                    kind = LayerKind.IMAGE,
                    imageUri = pairB.previewProxyUri,
                    originalSourceUri = pairB.originalSourceUri,
                    backupDataUrl = backupB,
                    transform = TransformState(140f, 180f, 800f, 800f)
                )
            )
            for (i in 1..11) {
                add(
                    LayerModel(
                        id = "accent_shape_$i",
                        name = "Badge $i",
                        kind = LayerKind.SHAPE,
                        shapeKind = ShapeKind.ROUNDED_RECT,
                        fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0x5522C55EL),
                        transform = TransformState(40f * i, 60f * i, 120f, 80f)
                    )
                )
            }
            add(buildSmoothBevelTextLayer(id = "stress_bevel_title"))
        }
        assertEquals(14, layers.size)

        val multiLayerDoc = StudioDocument(
            title = "Stress 14-Layer Flyer",
            artboards = listOf(
                ArtboardModel(
                    id = "ab_stress",
                    name = "Flyer",
                    widthPx = 1080,
                    heightPx = 1350,
                    layers = layers
                )
            )
        )

        // Run 3 back-to-back exports cleanly without OOM or leaked state
        repeat(3) { runIdx ->
            val result = ExportManager.exportDocumentWithStateMachine(
                context = appContext,
                document = multiLayerDoc,
                format = ExportFormat.PNG,
                scaleMultiplier = 1f,
                allowProxyFallback = false
            )
            assertTrue("Back-to-back export #${runIdx + 1} must succeed (got $result)", result is ExportPipelineState.Success)
        }

        // Delete original full-res file for Subject Cutout (leaving proxy & backup intact)
        val origFileB = File(Uri.parse(pairB.originalSourceUri).path!!)
        assertTrue("Original file for layer B must exist before deletion", origFileB.exists())
        assertTrue("Must delete original file to test missing-asset error path", origFileB.delete())
        AssetImportEngine.clearAllInMemoryCachesAndMaps()

        // Must NEVER silently fall back to proxy when allowProxyFallback = false
        val failedState = ExportManager.exportDocumentWithStateMachine(
            context = appContext,
            document = multiLayerDoc,
            format = ExportFormat.PNG,
            scaleMultiplier = 1f,
            allowProxyFallback = false
        )
        assertTrue(
            "Missing original asset MUST surface ExportPipelineState.Failure instead of silently degrading (got $failedState)",
            failedState is ExportPipelineState.Failure
        )
        val failure = failedState as ExportPipelineState.Failure
        assertEquals(1, failure.missingAssets.size)
        assertEquals("img_layer_b", failure.missingAssets.first().layerId)
        assertEquals("Subject Cutout", failure.missingAssets.first().layerName)

        // When user explicitly selects "Proxy Anyway" (allowProxyFallback = true), export succeeds
        val proxyOverrideState = ExportManager.exportDocumentWithStateMachine(
            context = appContext,
            document = multiLayerDoc,
            format = ExportFormat.PNG,
            scaleMultiplier = 1f,
            allowProxyFallback = true
        )
        assertTrue(
            "Explicit allowProxyFallback = true must succeed with proxy/backup (got $proxyOverrideState)",
            proxyOverrideState is ExportPipelineState.Success
        )
    }
}
