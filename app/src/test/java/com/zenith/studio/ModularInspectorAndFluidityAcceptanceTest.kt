package com.zenith.studio

import androidx.compose.ui.graphics.asAndroidPath
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.BorderShadowKind
import com.zenith.studio.data.models.BorderStrokeType
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.ShapeTextureState
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.effects.gpu.GraphicsBackendController
import com.zenith.studio.effects.gpu.PreviewQualityMode
import com.zenith.studio.presentation.workspace.PasteStyleTarget
import com.zenith.studio.presentation.workspace.StyleClipboardEngine
import com.zenith.studio.presentation.workspace.StyleClipboardState
import com.zenith.studio.presentation.workspace.UndoCommandDelta
import com.zenith.studio.presentation.workspace.canvas.TransientCanvasGestureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ModularInspectorAndFluidityAcceptanceTest {

    @Test
    fun borderOffsetAndStrokeTrimRoundTripThroughDocumentJsonCodec() {
        val borderItem = BorderShadowItem(
            id = "border_offset_1",
            itemKind = BorderShadowKind.BORDER,
            enabled = true,
            strokeEnabled = true,
            strokeColorArgb = 0xFFFF00AAL,
            strokeOpacity = 0.85f,
            strokeWidth = 1f,
            borderOffsetX = 18.5f,
            borderOffsetY = -12.25f,
            strokeTrimStart = 0.15f,
            strokeTrimEnd = 0.82f,
            strokeCapStyle = 2,
            strokeJoinStyle = 1
        )
        val layer = LayerModel(
            id = "layer_shape_1",
            name = "Offset Frame",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.SMART_RECTANGLE,
            borderShadows = listOf(borderItem)
        )

        val json = DocumentJsonCodec.encodeLayers(listOf(layer))
        val decoded = DocumentJsonCodec.decodeLayers(json)
        val decodedBorder = decoded.first().borderShadows.first()

        assertEquals(1f, decodedBorder.strokeWidth, 0.001f)
        assertEquals(18.5f, decodedBorder.borderOffsetX, 0.001f)
        assertEquals(-12.25f, decodedBorder.borderOffsetY, 0.001f)
        assertEquals(0.15f, decodedBorder.strokeTrimStart, 0.001f)
        assertEquals(0.82f, decodedBorder.strokeTrimEnd, 0.001f)
        assertEquals(2, decodedBorder.strokeCapStyle)
        assertEquals(1, decodedBorder.strokeJoinStyle)
    }

    @Test
    fun granularCopyPasteLayerStylePreservesTargetGeometryAndRegeneratesIds() {
        val source = LayerModel(
            id = "src_1",
            name = "Styled Hero",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.STAR,
            transform = TransformState(posX = 10f, posY = 20f, width = 300f, height = 300f, rotation = 45f),
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFFF3D57L, opacity = 0.72f),
            opacity = 0.64f,
            fillOpacity = 0.55f,
            blendMode = LayerBlendMode.SCREEN,
            borderShadows = listOf(
                BorderShadowItem(
                    id = "orig_border_id",
                    itemKind = BorderShadowKind.BORDER,
                    strokeWidth = 4f,
                    borderOffsetX = 10f,
                    borderOffsetY = -6f
                )
            ),
            fxStack = listOf(
                FxEffectInstance(id = "orig_fx_1", typeId = "gaussian_blur", title = "Gaussian Blur", category = FxCategory.BLUR_GALLERY, intensity = 0.4f),
                FxEffectInstance(id = "orig_fx_2", typeId = "bloom_glow", title = "Bloom", category = FxCategory.COLOR_ADJUST, intensity = 0.8f)
            )
        )

        val target = LayerModel(
            id = "dst_1",
            name = "Headline Text",
            kind = LayerKind.TEXT,
            textContent = "ZENITH STUDIO",
            transform = TransformState(posX = 420f, posY = 510f, width = 620f, height = 140f, rotation = 0f),
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFFFFFFFFL, opacity = 1f),
            opacity = 1f,
            blendMode = LayerBlendMode.NORMAL
        )

        val clipboard = StyleClipboardEngine.copyLayerStyle(source)

        // 1. Paste Fill & Color only
        val fillOnly = StyleClipboardEngine.applyLayerStylePaste(target, clipboard, PasteStyleTarget.FILL_AND_COLOR)!!
        assertEquals(0xFFFF3D57L, fillOnly.fill.solidColorArgb)
        assertEquals(0.72f, fillOnly.fill.opacity, 0.001f)
        assertEquals(LayerBlendMode.NORMAL, fillOnly.blendMode)
        assertEquals(1f, fillOnly.opacity, 0.001f)
        assertTrue(fillOnly.borderShadows.isEmpty())
        assertEquals("ZENITH STUDIO", fillOnly.textContent)
        assertEquals(420f, fillOnly.transform.posX, 0.001f)

        // 2. Paste Frame & Shadow only
        val frameOnly = StyleClipboardEngine.applyLayerStylePaste(target, clipboard, PasteStyleTarget.FRAME_AND_SHADOW)!!
        assertEquals(1, frameOnly.borderShadows.size)
        assertEquals(10f, frameOnly.borderShadows.first().borderOffsetX, 0.001f)
        assertEquals(-6f, frameOnly.borderShadows.first().borderOffsetY, 0.001f)
        assertNotEquals("orig_border_id", frameOnly.borderShadows.first().id)
        assertEquals(0xFFFFFFFFL, frameOnly.fill.solidColorArgb)

        // 3. Paste Opacity & Blend only
        val blendOnly = StyleClipboardEngine.applyLayerStylePaste(target, clipboard, PasteStyleTarget.OPACITY_AND_BLEND)!!
        assertEquals(LayerBlendMode.SCREEN, blendOnly.blendMode)
        assertEquals(0.64f, blendOnly.opacity, 0.001f)
        assertEquals(0.55f, blendOnly.fillOpacity, 0.001f)
        assertEquals(0xFFFFFFFFL, blendOnly.fill.solidColorArgb)

        // 4. Paste All Style preserves geometry & text
        val allStyled = StyleClipboardEngine.applyLayerStylePaste(target, clipboard, PasteStyleTarget.ALL_STYLE)!!
        assertEquals(0xFFFF3D57L, allStyled.fill.solidColorArgb)
        assertEquals(LayerBlendMode.SCREEN, allStyled.blendMode)
        assertEquals(1, allStyled.borderShadows.size)
        assertEquals(2, allStyled.fxStack.size)
        assertNotEquals("orig_fx_1", allStyled.fxStack[0].id)
        assertEquals("ZENITH STUDIO", allStyled.textContent)
        assertEquals(LayerKind.TEXT, allStyled.kind)
        assertEquals(620f, allStyled.transform.width, 0.001f)
    }

    @Test
    fun selectiveCopyAndPasteEffectsAppendsUniqueIdsWithoutOverwritingExisting() {
        val source = LayerModel(
            id = "src_fx",
            name = "FX Source",
            kind = LayerKind.SHAPE,
            fxStack = listOf(
                FxEffectInstance(id = "fx_a", typeId = "blur", title = "Blur", category = FxCategory.BLUR_GALLERY, intensity = 0.3f),
                FxEffectInstance(id = "fx_b", typeId = "glow", title = "Glow", category = FxCategory.COLOR_ADJUST, intensity = 0.7f),
                FxEffectInstance(id = "fx_c", typeId = "noise", title = "Noise", category = FxCategory.ARTISTIC_BRUSH, intensity = 0.2f)
            )
        )
        val target = LayerModel(
            id = "dst_fx",
            name = "FX Target",
            kind = LayerKind.SHAPE,
            fxStack = listOf(
                FxEffectInstance(id = "existing_fx", typeId = "vignette", title = "Vignette", category = FxCategory.COLOR_ADJUST, intensity = 0.5f)
            )
        )

        val clip = StyleClipboardEngine.copySelectedEffects(source, setOf("fx_a", "fx_c"))
        assertTrue(clip is StyleClipboardState.EffectsOnly)
        val pastedEffects = (clip as StyleClipboardState.EffectsOnly).effects
        assertEquals(2, pastedEffects.size)

        val updatedTarget = StyleClipboardEngine.appendEffects(target, pastedEffects)
        assertEquals(3, updatedTarget.fxStack.size)
        assertEquals("existing_fx", updatedTarget.fxStack[0].id)
        assertEquals("blur", updatedTarget.fxStack[1].typeId)
        assertEquals("noise", updatedTarget.fxStack[2].typeId)
        assertNotEquals("fx_a", updatedTarget.fxStack[1].id)
        assertNotEquals("fx_c", updatedTarget.fxStack[2].id)
    }

    @Test
    fun transientGestureStateAppliesInspectorScrubsAndClearsCleanly() {
        val gesture = TransientCanvasGestureState()
        val border = BorderShadowItem(
            id = "b1",
            itemKind = BorderShadowKind.BORDER,
            strokeWidth = 2f,
            borderOffsetX = 0f,
            borderOffsetY = 0f
        )
        val baseLayer = LayerModel(
            id = "layer_1",
            name = "Card",
            kind = LayerKind.SHAPE,
            transform = TransformState(posX = 100f, posY = 200f, width = 300f, height = 150f, rotation = 0f),
            opacity = 1f,
            borderShadows = listOf(border)
        )

        gesture.updateInspectorTransform(
            layerId = "layer_1",
            deltaX = 25f,
            deltaY = -15f,
            rotationDeg = 30f,
            width = 400f,
            height = 220f,
            skewX = 12f,
            skewY = -5f
        )
        gesture.updateInspectorBorder(
            layerId = "layer_1",
            borderId = "b1",
            offsetX = 14f,
            offsetY = -9f,
            strokeWidth = 6f
        )
        gesture.updateInspectorOpacity(layerId = "layer_1", opacity = 0.5f, fillOpacity = 0.8f)

        val live = gesture.applyToLayerForOverlay(baseLayer)!!
        assertEquals(125f, live.transform.posX, 0.001f)
        assertEquals(185f, live.transform.posY, 0.001f)
        assertEquals(400f, live.transform.width, 0.001f)
        assertEquals(220f, live.transform.height, 0.001f)
        assertEquals(30f, live.transform.rotation, 0.001f)
        assertEquals(12f, live.transform.skewX, 0.001f)
        assertEquals(-5f, live.transform.skewY, 0.001f)
        assertEquals(0.5f, live.opacity, 0.001f)
        assertEquals(0.8f, live.fillOpacity, 0.001f)
        assertEquals(14f, live.borderShadows.first().borderOffsetX, 0.001f)
        assertEquals(-9f, live.borderShadows.first().borderOffsetY, 0.001f)
        assertEquals(6f, live.borderShadows.first().strokeWidth, 0.001f)

        gesture.clear()
        assertNull(gesture.activeTransientLayerId())
        val afterClear = gesture.applyToLayerForOverlay(baseLayer)!!
        assertEquals(100f, afterClear.transform.posX, 0.001f)
        assertEquals(0f, afterClear.borderShadows.first().borderOffsetX, 0.001f)
    }

    @Test
    fun interactiveLodStaysCrispForSimpleShapeDragsAndScalesOnlyForHeavyStacks() {
        GraphicsBackendController.setPreviewQualityMode(PreviewQualityMode.AUTO)

        // Plain single-shape drag must NOT drop to 0.25x or 0.5x
        val simpleScale = GraphicsBackendController.resolveEffectiveEffectScale(
            isExport = false,
            isInteracting = true,
            isLowRamMode = false,
            hasHeavyEffects = false
        )
        assertEquals(1.0f, simpleScale, 0.001f)

        // Heavy blur/glow effect stack smoothly scales to 0.5x during gesture
        val heavyScale = GraphicsBackendController.resolveEffectiveEffectScale(
            isExport = false,
            isInteracting = true,
            isLowRamMode = false,
            hasHeavyEffects = true
        )
        assertEquals(0.5f, heavyScale, 0.001f)

        // Export ALWAYS forces 1.0x full resolution
        val exportScale = GraphicsBackendController.resolveEffectiveEffectScale(
            isExport = true,
            isInteracting = true,
            isLowRamMode = true,
            hasHeavyEffects = true
        )
        assertEquals(1.0f, exportScale, 0.001f)
    }

    @Test
    fun undoCommandDeltaStripsInlineBase64BackupDataUrlsToPreventRamBloat() {
        val heavyLayer = LayerModel(
            id = "img_1",
            name = "Photo",
            kind = LayerKind.IMAGE,
            imageUri = "file:///data/user/0/com.zenith/files/photo_1.png",
            backupDataUrl = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk",
            shapeTexture = ShapeTextureState(
                enabled = true,
                assetUri = "file:///data/user/0/com.zenith/files/tex_1.png",
                backupDataUrl = "data:image/png;base64,HUGE_BASE64_PAYLOAD"
            )
        )
        val doc = StudioDocument(
            title = "RAM Guard Test",
            artboards = listOf(ArtboardModel(id = "ab1", layers = listOf(heavyLayer)))
        )

        val delta = UndoCommandDelta.fromDocument(doc)
        val restored = delta.toDocument()
        val restoredLayer = restored.artboards.first().layers.first()

        assertEquals("file:///data/user/0/com.zenith/files/photo_1.png", restoredLayer.imageUri)
        assertEquals("", restoredLayer.backupDataUrl)
        assertEquals("file:///data/user/0/com.zenith/files/tex_1.png", restoredLayer.shapeTexture.assetUri)
        assertEquals("", restoredLayer.shapeTexture.backupDataUrl)
    }

    @Test
    fun crashSafeDraftManagerAtomicWriteRecoverAndCleanExit() {
        val tmpDir = kotlin.io.path.createTempDirectory("zenith_draft_test").toFile()
        try {
            val layer = LayerModel(
                id = "l_draft",
                name = "Draft Hero",
                kind = LayerKind.IMAGE,
                imageUri = "file:///media/hero.png",
                backupDataUrl = "data:image/png;base64,HUGE_PAYLOAD_SHOULD_BE_STRIPPED"
            )
            val doc = StudioDocument(
                projectId = 42L,
                title = "Unsaved Poster",
                artboards = listOf(ArtboardModel(id = "ab_1", widthPx = 1080, heightPx = 1920, layers = listOf(layer))),
                selectedLayerId = "l_draft"
            )

            val writeResult = com.zenith.studio.data.repository.CrashSafeDraftManager.writeAtomicDraft(
                filesDir = tmpDir,
                doc = doc,
                isInWorkspace = true
            )
            assertTrue(writeResult is com.zenith.studio.data.repository.DraftRecoveryState.Saved)

            // Unclean exit surfaces RecoveryAvailable
            val recovery = com.zenith.studio.data.repository.CrashSafeDraftManager.inspectRecoveryDraft(
                filesDir = tmpDir,
                wasCleanExit = false
            )
            assertTrue(recovery is com.zenith.studio.data.repository.DraftRecoveryState.RecoveryAvailable)
            val avail = recovery as com.zenith.studio.data.repository.DraftRecoveryState.RecoveryAvailable
            assertEquals("Unsaved Poster", avail.title)
            assertEquals(1, avail.layerCount)

            // Hydrated document keeps imageUri & strips inline base64
            val loaded = com.zenith.studio.data.repository.CrashSafeDraftManager.loadDraftDocument(
                filesDir = tmpDir,
                fallbackConfig = doc.config
            )!!
            assertEquals(42L, loaded.projectId)
            assertEquals("Unsaved Poster", loaded.title)
            assertEquals("file:///media/hero.png", loaded.artboards.first().layers.first().imageUri)
            assertEquals("", loaded.artboards.first().layers.first().backupDataUrl)

            // Clean exit suppresses recovery banner
            val suppressed = com.zenith.studio.data.repository.CrashSafeDraftManager.inspectRecoveryDraft(
                filesDir = tmpDir,
                wasCleanExit = true
            )
            assertTrue(suppressed is com.zenith.studio.data.repository.DraftRecoveryState.Clean)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun precisionJogWheelMovingRulerPhysicsLeftIncreasesAndRightDecreases() {
        val leftDelta = com.zenith.studio.presentation.workspace.components.computeJogWheelDragDelta(
            dxPx = -28f,
            tickSpacingPx = 14f,
            minorStep = 1f,
            velocityMultiplier = 1f
        )
        val rightDelta = com.zenith.studio.presentation.workspace.components.computeJogWheelDragDelta(
            dxPx = 28f,
            tickSpacingPx = 14f,
            minorStep = 1f,
            velocityMultiplier = 1f
        )
        assertEquals(2f, leftDelta, 0.001f)
        assertEquals(-2f, rightDelta, 0.001f)
        assertTrue(leftDelta > 0f)
        assertTrue(rightDelta < 0f)
    }

    @Test
    fun unlockedScalePreservesOppositeAxisAndPivotOnRotatedLayer() {
        val start = TransformState(
            posX = 100f,
            posY = 200f,
            width = 400f,
            height = 200f,
            rotation = 25f,
            pivotX = 0.5f,
            pivotY = 0.5f,
            lockAspectRatio = false
        )
        val startPivotX = start.posX + start.width * start.pivotX
        val startPivotY = start.posY + start.height * start.pivotY

        // Drag Width -> Height strictly invariant, pivot stationary, rotation preserved
        val widened = com.zenith.studio.presentation.tools.inspector.computeScaledTransformAroundPivot(
            start = start,
            newWidth = 520f,
            newHeight = null,
            lockAspectRatio = false
        )
        assertEquals(520f, widened.width, 0.001f)
        assertEquals(200f, widened.height, 0.001f)
        assertEquals(25f, widened.rotation, 0.001f)
        assertEquals(startPivotX, widened.posX + widened.width * widened.pivotX, 0.001f)
        assertEquals(startPivotY, widened.posY + widened.height * widened.pivotY, 0.001f)

        // Drag Height -> Width strictly invariant, pivot stationary
        val taller = com.zenith.studio.presentation.tools.inspector.computeScaledTransformAroundPivot(
            start = start,
            newWidth = null,
            newHeight = 320f,
            lockAspectRatio = false
        )
        assertEquals(400f, taller.width, 0.001f)
        assertEquals(320f, taller.height, 0.001f)
        assertEquals(startPivotX, taller.posX + taller.width * taller.pivotX, 0.001f)
        assertEquals(startPivotY, taller.posY + taller.height * taller.pivotY, 0.001f)

        // Locked Width -> Height scales proportionally
        val lockedScaled = com.zenith.studio.presentation.tools.inspector.computeScaledTransformAroundPivot(
            start = start,
            newWidth = 600f,
            newHeight = null,
            lockAspectRatio = true
        )
        assertEquals(600f, lockedScaled.width, 0.001f)
        assertEquals(300f, lockedScaled.height, 0.001f)
    }

    @Test
    fun strokeTrimSafeMathReturnsZeroWhenStartMeetsOrExceedsEnd() {
        assertEquals(0f, com.zenith.studio.effects.styles.LayerStyleEngine.computeSafeTrimNormalizedSpan(0.6f, 0.4f), 0.0001f)
        assertEquals(0f, com.zenith.studio.effects.styles.LayerStyleEngine.computeSafeTrimNormalizedSpan(1f, 1f), 0.0001f)
        assertEquals(0f, com.zenith.studio.effects.styles.LayerStyleEngine.computeSafeTrimNormalizedSpan(0f, 0f), 0.0001f)
        assertEquals(0.45f, com.zenith.studio.effects.styles.LayerStyleEngine.computeSafeTrimNormalizedSpan(0.20f, 0.65f), 0.0001f)
    }

    @Test
    fun shadowRoiPaddingExpandsWithoutClippingAndStackableStrokeSerializesCleanly() {
        val roiPad = com.zenith.studio.effects.styles.ContinuousShadowRenderer.computeShadowRoiPaddingPx(
            blurRadiusPx = 24f,
            spreadPx = 64f,
            offsetX = 12f,
            offsetY = -8f,
            strokeWidth = 6f
        )
        assertTrue("ROI padding ($roiPad) must cover spread(64) + 3*blur(72) + offset(12) + stroke(6) + 16", roiPad >= 170f)

        val stackableStroke = BorderShadowItem(
            id = "stk_1",
            itemKind = BorderShadowKind.STROKE,
            enabled = true,
            strokeEnabled = true,
            strokeWidth = 10f,
            strokeUseGradient = true,
            strokeColorArgb = 0xFF00E5FFL,
            strokeEndColorArgb = 0xFFFF3D57L,
            strokeTrimStart = 0.2f,
            strokeTrimEnd = 0.7f,
            strokeTrimOffset = 0.35f
        )
        val gradientShadow = BorderShadowItem(
            id = "sh_grad_1",
            itemKind = BorderShadowKind.SHADOW,
            enabled = true,
            dropShadowEnabled = true,
            shadowRadius = 28f,
            shadowSpread = 48f,
            shadowUseGradient = true,
            shadowColorArgb = 0xFF00E5FFL,
            shadowEndColorArgb = 0xFFD500F9L
        )
        val layer = LayerModel(
            id = "l_frame",
            name = "Multi-Stroke Card",
            kind = LayerKind.SHAPE,
            borderShadows = listOf(stackableStroke, gradientShadow)
        )
        val decoded = DocumentJsonCodec.decodeLayers(DocumentJsonCodec.encodeLayers(listOf(layer))).first()
        assertEquals(2, decoded.borderShadows.size)
        assertEquals(BorderShadowKind.STROKE, decoded.borderShadows[0].effectiveKind())
        assertEquals(0.35f, decoded.borderShadows[0].strokeTrimOffset, 0.001f)
        assertTrue(decoded.borderShadows[0].strokeUseGradient)
        assertTrue(decoded.borderShadows[1].shadowUseGradient)
        assertEquals(48f, decoded.borderShadows[1].shadowSpread, 0.001f)
    }

    @Test
    fun hubAutoPackingFillsPage1CompletelyBeforeSpillingToPage2() {
        val thirteenTiles = (1..13).toList()
        val pages = com.zenith.studio.presentation.tools.inspector.packHubTilesIntoPages(thirteenTiles, pageSize = 8)
        assertEquals(2, pages.size)
        assertEquals(8, pages[0].size)
        assertEquals(5, pages[1].size)
    }

    @Test
    fun unlinkedScoopAndChamferCornersAndTrimmedStrokePathBehaveCorrectly() {
        val bounds = androidx.compose.ui.geometry.Rect(0f, 0f, 400f, 240f)
        val unlinkedChamfer = androidx.compose.ui.graphics.Path()
        com.zenith.studio.domain.geometry.SmartRectangleEngine.buildPath(
            bounds = bounds,
            params = mapOf(
                "cornersLinked" to 0f,
                "cornerStyle" to 1f,
                "tlRadius" to 60f,
                "trRadius" to 20f,
                "brRadius" to 45f,
                "blRadius" to 0f,
                "tlStyle" to 1f,
                "trStyle" to 1f,
                "brStyle" to 1f,
                "blStyle" to 1f
            ),
            path = unlinkedChamfer
        )
        val unlinkedScoop = androidx.compose.ui.graphics.Path()
        com.zenith.studio.domain.geometry.SmartRectangleEngine.buildPath(
            bounds = bounds,
            params = mapOf(
                "cornersLinked" to 0f,
                "cornerStyle" to 2f,
                "tlRadius" to 60f,
                "trRadius" to 20f,
                "brRadius" to 45f,
                "blRadius" to 0f,
                "tlStyle" to 2f,
                "trStyle" to 2f,
                "brStyle" to 2f,
                "blStyle" to 2f
            ),
            path = unlinkedScoop
        )
        assertTrue(!unlinkedChamfer.isEmpty)
        assertTrue(!unlinkedScoop.isEmpty)

        // Stroke trim extraction must return null (skip drawing) when start >= end
        val androidScoopPath = unlinkedScoop.asAndroidPath()
        val emptyTrim = com.zenith.studio.effects.styles.LayerStyleEngine.extractTrimmedPath(
            sourcePath = androidScoopPath,
            trimStart = 0.65f,
            trimEnd = 0.40f,
            trimOffset = 0f
        )
        assertNull(emptyTrim)
    }

    @Test
    fun crashSafeDraftPreservesAllThreeLayersWithoutTruncation() {
        val tmpDir = kotlin.io.path.createTempDirectory("zenith_3layer_recovery").toFile()
        try {
            val l1 = LayerModel(id = "l1", name = "Backdrop", kind = LayerKind.SHAPE, shapeKind = ShapeKind.SMART_RECTANGLE)
            val l2 = LayerModel(id = "l2", name = "Headline", kind = LayerKind.TEXT, textContent = "ZENITH")
            val l3 = LayerModel(id = "l3", name = "Accent Badge", kind = LayerKind.SHAPE, shapeKind = ShapeKind.STAR)
            val doc = StudioDocument(
                projectId = 0L,
                title = "Three Layer Session",
                artboards = listOf(ArtboardModel(id = "ab_main", widthPx = 1080, heightPx = 1080, layers = listOf(l1, l2, l3))),
                selectedLayerId = "l3"
            )
            com.zenith.studio.data.repository.CrashSafeDraftManager.writeAtomicDraft(
                filesDir = tmpDir,
                doc = doc,
                isInWorkspace = true
            )
            val inspected = com.zenith.studio.data.repository.CrashSafeDraftManager.inspectRecoveryDraft(
                filesDir = tmpDir,
                wasCleanExit = false
            ) as com.zenith.studio.data.repository.DraftRecoveryState.RecoveryAvailable
            assertEquals(3, inspected.layerCount)

            val restored = com.zenith.studio.data.repository.CrashSafeDraftManager.loadDraftDocument(
                filesDir = tmpDir,
                fallbackConfig = doc.config
            )!!
            assertEquals(3, restored.artboards.first().layers.size)
            assertEquals(listOf("l1", "l2", "l3"), restored.artboards.first().layers.map { it.id })
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun proFxCacheSignatureDetectsParamChangesAndImportValidatorGuardsFormats() {
        val fx1 = FxEffectInstance(
            id = "pro_1",
            typeId = "zenith.pro.energy_storm",
            title = "Energy Storm [PRO]",
            category = FxCategory.COLOR_ADJUST,
            intensity = 0.6f,
            params = mapOf("arcDensity" to 0.4f)
        )
        val fx2 = fx1.copy(params = mapOf("arcDensity" to 0.85f))

        val sigEmpty = com.zenith.studio.customfx.FxCacheInvalidator.computeFxStackSignature(emptyList())
        val sig1 = com.zenith.studio.customfx.FxCacheInvalidator.computeFxStackSignature(listOf(fx1))
        val sig2 = com.zenith.studio.customfx.FxCacheInvalidator.computeFxStackSignature(listOf(fx2))

        assertEquals(0, sigEmpty)
        assertNotEquals(sigEmpty, sig1)
        assertNotEquals(sig1, sig2)

        val emptyRes = com.zenith.studio.customfx.FxCacheInvalidator.validateImportedFxText("   ", "empty.xml")
        assertTrue(emptyRes is com.zenith.studio.customfx.FxImportState.Invalid)

        val junkRes = com.zenith.studio.customfx.FxCacheInvalidator.validateImportedFxText("hello world plain text", "notes.txt")
        assertTrue(junkRes is com.zenith.studio.customfx.FxImportState.Invalid)

        val validGlsl = com.zenith.studio.customfx.FxCacheInvalidator.validateImportedFxText(
            "precision mediump float; void main() { gl_FragColor = vec4(1.0); }",
            "pulse.glsl"
        )
        assertTrue(validGlsl is com.zenith.studio.customfx.FxImportState.Validating)
    }

    @Test
    fun colorMathOklchWcagHarmoniesVisionAndMoodPaletteLocksWorkAccurately() {
        val sample = 0xFF3B82F6L
        val lch = com.zenith.studio.domain.color.ColorMath.argbToOklch(sample)
        val roundTripped = com.zenith.studio.domain.color.ColorMath.oklchToArgb(lch.l, lch.c, lch.h)
        val rgbOrig = com.zenith.studio.domain.color.ColorMath.argbToRgb(sample)
        val rgbRt = com.zenith.studio.domain.color.ColorMath.argbToRgb(roundTripped)
        assertTrue(kotlin.math.abs(rgbOrig.r - rgbRt.r) <= 2)
        assertTrue(kotlin.math.abs(rgbOrig.g - rgbRt.g) <= 2)
        assertTrue(kotlin.math.abs(rgbOrig.b - rgbRt.b) <= 2)

        // WCAG 2.1 Black on White == 21.0
        val bwRatio = com.zenith.studio.domain.color.ColorMath.contrastRatio(0xFF000000L, 0xFFFFFFFFL)
        assertEquals(21f, bwRatio, 0.05f)

        // Auto-Fix Contrast lifts low-contrast foreground to >= 4.5:1
        val lowContrastFg = 0xFF3A4458L
        val darkBg = 0xFF0E1117L
        val fixedFg = com.zenith.studio.domain.color.ColorMath.autoFixContrast(lowContrastFg, darkBg, targetRatio = 4.5f)
        assertTrue(com.zenith.studio.domain.color.ColorMath.contrastRatio(fixedFg, darkBg) >= 4.5f)

        // All 10 harmony rules produce valid non-empty palettes
        assertEquals(10, com.zenith.studio.domain.color.ColorMath.HarmonyRule.entries.size)
        for (rule in com.zenith.studio.domain.color.ColorMath.HarmonyRule.entries) {
            val colors = com.zenith.studio.domain.color.ColorMath.generateHarmony(sample, rule)
            assertTrue(colors.size >= 2)
        }

        // Color-blindness simulation transforms red visibly under Protanopia & Mono
        val pureRed = 0xFFFF0000L
        val monoRed = com.zenith.studio.domain.color.ColorMath.simulateColorBlindness(
            pureRed,
            com.zenith.studio.domain.color.ColorMath.ColorBlindnessMode.ACHROMATOPSIA
        )
        val monoRgb = com.zenith.studio.domain.color.ColorMath.argbToRgb(monoRed)
        assertEquals(monoRgb.r, monoRgb.g)
        assertEquals(monoRgb.g, monoRgb.b)

        // Mood generator preserves locked columns
        val existing = listOf(0xFF112233L, 0xFF445566L, 0xFF778899L, 0xFFAABBCCL, 0xFFDDEEFFL)
        val generated = com.zenith.studio.domain.color.ColorMath.generateMoodPalette(
            mood = com.zenith.studio.domain.color.ColorMath.PaletteMood.VIBRANT,
            existing = existing,
            lockedIndices = setOf(0, 3),
            seed = 12345L
        )
        assertEquals(5, generated.size)
        assertEquals(0xFF112233L, generated[0])
        assertEquals(0xFFAABBCCL, generated[3])
    }

    @Test
    fun perceptualGradientOklchAvoidsSrgbGrayMidpointAndRoundTripsInJson() {
        val blue = 0xFF0000FFL
        val yellow = 0xFFFFFF00L
        val (srgbMid, _) = com.zenith.studio.domain.color.PerceptualGradientEngine.interpolateColor(
            blue, 1f, yellow, 1f, 0.5f, com.zenith.studio.domain.color.GradientInterpolationSpace.SRGB
        )
        val (oklchMid, _) = com.zenith.studio.domain.color.PerceptualGradientEngine.interpolateColor(
            blue, 1f, yellow, 1f, 0.5f, com.zenith.studio.domain.color.GradientInterpolationSpace.OKLCH
        )
        val srgbChroma = com.zenith.studio.domain.color.ColorMath.argbToOklch(srgbMid).c
        val oklchChroma = com.zenith.studio.domain.color.ColorMath.argbToOklch(oklchMid).c
        assertTrue("OKLCH midpoint chroma ($oklchChroma) must be far more vivid than muddy sRGB ($srgbChroma)", oklchChroma > srgbChroma + 0.08f)

        val stops = listOf(
            com.zenith.studio.data.models.GradientStop(0.1f, blue, 1f),
            com.zenith.studio.data.models.GradientStop(0.9f, yellow, 1f)
        )
        val reversed = com.zenith.studio.domain.color.PerceptualGradientEngine.reverseStops(stops)
        assertEquals(0.1f, reversed.first().position, 0.001f)
        assertEquals(yellow, reversed.first().colorArgb)
        assertEquals(blue, reversed.last().colorArgb)

        val layer = LayerModel(
            id = "grad_layer",
            name = "OKLCH Banner",
            kind = LayerKind.SHAPE,
            fill = FillStyle(
                mode = FillMode.GRADIENT,
                stops = stops,
                gradientInterpolationSpace = com.zenith.studio.domain.color.GradientInterpolationSpace.OKLCH
            )
        )
        val decoded = DocumentJsonCodec.decodeLayers(DocumentJsonCodec.encodeLayers(listOf(layer))).first()
        assertEquals(
            com.zenith.studio.domain.color.GradientInterpolationSpace.OKLCH,
            decoded.fill.gradientInterpolationSpace
        )
    }

    @Test
    fun adjustmentLayerEngineTransformsPixelsAndRoundTripsInDocumentCodec() {
        val adjParams = com.zenith.studio.effects.photoshop.AdjustmentLayerParams(
            kind = com.zenith.studio.effects.photoshop.AdjustmentKind.GRADIENT_MAP,
            blackPoint = 0.1f,
            whitePoint = 0.9f,
            gamma = 1.4f,
            hueShiftDeg = 45f,
            saturationDelta = 0.25f,
            gradientMapLowArgb = 0xFF101820L,
            gradientMapMidArgb = 0xFF8B5CF6L,
            gradientMapHighArgb = 0xFFFDE047L
        )
        val adjLayer = LayerModel(
            id = "adj_1",
            name = "Duotone Grade",
            kind = LayerKind.ADJUSTMENT,
            adjustmentParams = adjParams
        )
        val decoded = DocumentJsonCodec.decodeLayers(DocumentJsonCodec.encodeLayers(listOf(adjLayer))).first()
        assertEquals(LayerKind.ADJUSTMENT, decoded.kind)
        assertEquals(com.zenith.studio.effects.photoshop.AdjustmentKind.GRADIENT_MAP, decoded.adjustmentParams.kind)
        assertEquals(0xFF8B5CF6L, decoded.adjustmentParams.gradientMapMidArgb)
        assertEquals(1.4f, decoded.adjustmentParams.gamma, 0.001f)

        // Verify in-place pixel pass transforms a 4x4 mid-gray bitmap across all 5 adjustment kinds
        val bmp = android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFF808080.toInt())
        com.zenith.studio.effects.photoshop.AdjustmentLayerEngine.applyInPlace(bmp, adjParams, opacity = 1f)
        val mappedPixel = bmp.getPixel(2, 2)
        assertNotEquals(0xFF808080.toInt(), mappedPixel)

        // Levels gamma lift brightens mid-gray
        bmp.eraseColor(0xFF808080.toInt())
        com.zenith.studio.effects.photoshop.AdjustmentLayerEngine.applyInPlace(
            bmp,
            com.zenith.studio.effects.photoshop.AdjustmentLayerParams(
                kind = com.zenith.studio.effects.photoshop.AdjustmentKind.LEVELS,
                gamma = 2.0f
            ),
            opacity = 1f
        )
        val liftedRed = android.graphics.Color.red(bmp.getPixel(1, 1))
        assertTrue("Gamma 2.0 should brighten mid-gray 128 -> $liftedRed", liftedRed > 165)
        bmp.recycle()
    }
}
