package com.zenith.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.domain.three3d.procedural.MockupSlotConfig
import com.zenith.studio.domain.three3d.procedural.MockupSlotImageFit
import com.zenith.studio.domain.three3d.procedural.Procedural3DCodeValidator
import com.zenith.studio.domain.three3d.procedural.Procedural3DMockupCompositor
import com.zenith.studio.domain.three3d.procedural.ProceduralCameraState
import com.zenith.studio.domain.three3d.procedural.StudioEnvironmentPreset
import com.zenith.studio.domain.three3d.procedural.Zenith3DPromptSkill
import com.zenith.studio.domain.three3d.procedural.ZenithProcedural3DLayerData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Procedural3DImporterAcceptanceTest {

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        AssetImportEngine.initializeMediaBlobStore(appContext)
    }

    @Test
    fun validatorRejectsNetworkDomRendererAndLoopFootgunsWithExactLineNumbers() {
        val cases = listOf(
            "fetch('https://example.com')" to 2,
            "const xhr = new XMLHttpRequest();" to 2,
            "const r = new THREE.WebGLRenderer();" to 2,
            "requestAnimationFrame(() => {});" to 2,
            "setInterval(() => {}, 16);" to 2,
            "const c = document.cookie;" to 2,
            "localStorage.setItem('a','b');" to 2,
            "eval('1+1');" to 2,
            "const u = 'https://cdn.example.com/tex.png';" to 2
        )

        for ((badLine, expectedLine) in cases) {
            val script = "function createZenithModel(THREE, helpers) {\n  $badLine\n  return { group: new THREE.Group() };\n}"
            val result = Procedural3DCodeValidator.validateZenith3DCode(script)
            assertTrue("Expected guardrail rejection for: $badLine", result is Procedural3DCodeValidator.CodeValidationResult.Invalid)
            val err = (result as Procedural3DCodeValidator.CodeValidationResult.Invalid).error
            assertEquals("Expected exact line number for: $badLine", expectedLine, err.line)
            val fixPrompt = Procedural3DCodeValidator.formatCopyFixPrompt(err, script)
            assertTrue(fixPrompt.contains("Zenith3DModuleSpec v1"))
            assertTrue(fixPrompt.contains(err.title))
        }
    }

    @Test
    fun validatorAcceptsAllBuiltInOfflineProceduralModels() {
        assertTrue(Zenith3DPromptSkill.BUILT_IN_PRESETS.size >= 3)
        for (preset in Zenith3DPromptSkill.BUILT_IN_PRESETS) {
            val result = Procedural3DCodeValidator.validateZenith3DCode(preset.sourceCode)
            assertTrue(
                "Built-in preset '${preset.name}' must pass code validator",
                result is Procedural3DCodeValidator.CodeValidationResult.Valid
            )
            assertTrue(preset.sourceCode.contains("helpers.createMockupMaterial"))
            assertTrue(preset.sourceCode.contains("helpers.makeNoiseTexture"))
            assertTrue(preset.sourceCode.contains("helpers.makeRoundedBoxGeometry"))
        }
    }

    @Test
    fun promptSkillContainsVerbatimContractAndAllStarterChips() {
        val skill = Zenith3DPromptSkill.VERBATIM_PROMPT_SKILL_TEMPLATE
        assertTrue(skill.contains("# ZENITH STUDIO — PROCEDURAL THREE.JS 3D MODEL & MOCKUP SKILL (v1)"))
        assertTrue(skill.contains("function createZenithModel(THREE, helpers)"))
        assertTrue(skill.contains("helpers.createMockupMaterial"))
        assertTrue(skill.contains("spillLight"))
        assertEquals(5, Zenith3DPromptSkill.PROMPT_STARTER_PRESETS.size)

        val customized = Zenith3DPromptSkill.buildPromptWithRequest("A neon cyberpunk arcade cabinet")
        assertTrue(customized.contains("A neon cyberpunk arcade cabinet"))
    }

    @Test
    fun mockupCompositorComputesDominantSpillColorAndAppliesRetroFx() {
        val src = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(255, 64, 32))
        }
        val spillHex = Procedural3DMockupCompositor.computeDominantSpillColorHex(src)
        assertEquals("#FF4020", spillHex)

        val composited = Procedural3DMockupCompositor.compositeMockupTexture(
            sourceBitmap = src,
            config = MockupSlotConfig(
                fit = MockupSlotImageFit.COVER,
                zoomPct = 115f,
                scanlinesPct = 50f,
                crtVignettePct = 60f,
                pixelGridPct = 40f
            ),
            targetWidth = 256,
            targetHeight = 192
        )
        assertEquals(256, composited.width)
        assertEquals(192, composited.height)
        val centerAlpha = Color.alpha(composited.getPixel(128, 96))
        assertEquals(255, centerAlpha)
        src.recycle()
        composited.recycle()
    }

    @Test
    fun procedural3DLayerStateRoundTripsThroughArtboardDocumentSerialization() {
        val crtPreset = Zenith3DPromptSkill.BUILT_IN_PRESETS.first()
        val snapshot = ZenithProcedural3DLayerData(
            modelName = crtPreset.name,
            sourceCode = crtPreset.sourceCode,
            camera = ProceduralCameraState(rotXDeg = 22f, rotYDeg = -40f, zoom = 1.25f, fovDeg = 32f),
            environmentPreset = StudioEnvironmentPreset.CYBER_NEON,
            mockupSlotConfigs = mapOf(
                "crt_screen" to MockupSlotConfig(
                    fit = MockupSlotImageFit.CONTAIN,
                    zoomPct = 135f,
                    scanlinesPct = 45f,
                    spillColorHex = "#00E5FF"
                )
            )
        )
        val json = snapshot.toJsonString()
        val restored = ZenithProcedural3DLayerData.fromJsonString(json)
        assertNotNull(restored)
        assertEquals(crtPreset.name, restored!!.modelName)
        assertEquals(StudioEnvironmentPreset.CYBER_NEON, restored.environmentPreset)
        assertEquals(MockupSlotImageFit.CONTAIN, restored.mockupSlotConfigs["crt_screen"]?.fit)
        assertEquals("#00E5FF", restored.mockupSlotConfigs["crt_screen"]?.spillColorHex)

        val layers = listOf(
            LayerModel(
                id = "layer_crt",
                name = "Retro CRT Monitor",
                kind = LayerKind.IMAGE,
                procedural3DStateJson = json,
                isSelfContainedFullRes = true
            )
        )
        val encoded = DocumentJsonCodec.encodeLayers(layers)
        val decoded = DocumentJsonCodec.decodeLayers(encoded)
        val decodedLayer = decoded.first { it.id == "layer_crt" }
        assertNotNull(decodedLayer.procedural3DStateJson)
        assertEquals(crtPreset.name, ZenithProcedural3DLayerData.fromJsonString(decodedLayer.procedural3DStateJson)?.modelName)
    }

    @Test
    fun offlineWebGlRuntimeAssetExistsAndEnforcesGuardrails() {
        val html = appContext.assets.open("zenith_three_runtime.html").bufferedReader().use { it.readText() }
        assertTrue(html.contains("MAX_TRIANGLES = 120000"))
        assertTrue(html.contains("MAX_TEXTURES = 24"))
        assertTrue(html.contains("MAX_TEXTURE_DIM = 2048"))
        assertTrue(html.contains("window.Zenith3DHost"))
        assertTrue(html.contains("disposeCurrentModel"))
        assertTrue(html.contains("makeRoundedBoxGeometry"))
        assertTrue(html.contains("createMockupMaterial"))
        assertTrue(html.contains("renderPngDataUrl"))
    }
}
