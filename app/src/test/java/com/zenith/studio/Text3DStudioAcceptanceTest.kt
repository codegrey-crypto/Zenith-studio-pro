package com.zenith.studio

import android.graphics.Bitmap
import android.graphics.Color
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.domain.serialization.ZenithJsonProjectParser
import com.zenith.studio.domain.serialization.ZenithProjectSerializer
import com.zenith.studio.text3d.Font3DExtruder
import com.zenith.studio.text3d.MaterialJsonValidationResult
import com.zenith.studio.text3d.Point2D
import com.zenith.studio.text3d.Text3DAlignment
import com.zenith.studio.text3d.Text3DEnvPreset
import com.zenith.studio.text3d.Text3DInnerBevelConfig
import com.zenith.studio.text3d.Text3DLightType
import com.zenith.studio.text3d.Text3DLightingMode
import com.zenith.studio.text3d.Text3DMatCapPreset
import com.zenith.studio.text3d.Text3DMaterialJsonCodec
import com.zenith.studio.text3d.Text3DMaterialPreset
import com.zenith.studio.text3d.Text3DMaterialTarget
import com.zenith.studio.text3d.Text3DPbrSession
import com.zenith.studio.text3d.Text3DPerformanceMode
import com.zenith.studio.text3d.Text3DProceduralAssets
import com.zenith.studio.text3d.Text3DProceduralTexture
import com.zenith.studio.text3d.Text3DCustomShaderUniforms
import com.zenith.studio.text3d.Text3DCustomShaders
import com.zenith.studio.text3d.Text3DProjection
import com.zenith.studio.text3d.Text3DRenderMode
import com.zenith.studio.text3d.Text3DShaderMode
import com.zenith.studio.text3d.Text3DStudioLight
import com.zenith.studio.text3d.Text3DStudioState
import com.zenith.studio.text3d.Text3DTextureFitMode
import com.zenith.studio.text3d.Text3DUvTransform
import com.zenith.studio.text3d.Text3DZoneMaterial
import com.zenith.studio.text3d.Text3DZoneTextureAssets
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Text3DStudioAcceptanceTest {

    @After
    fun tearDown() {
        Text3DProceduralAssets.disposeCaches()
    }

    @Test
    fun `Text3DStudioState v2 JSON round-trip preserves dual-zone materials, UV transforms, inner bevel, and custom lights`() {
        val faceMat = Text3DZoneMaterial(
            baseColorArgb = 0xFF38BDF8L,
            metalness = 0.08f,
            roughness = 0.09f,
            clearcoat = 0.85f,
            clearcoatRoughness = 0.06f,
            opacity = 0.86f,
            transmission = 0.82f,
            ior = 1.56f,
            thickness = 2.1f,
            attenuationColorArgb = 0xFF0EA5E9L,
            attenuationDistance = 1.4f,
            iridescence = 0.78f,
            iridescenceIor = 1.38f,
            sheen = 0.25f,
            sheenColorArgb = 0xFFFFFFFFL,
            emissiveColorArgb = 0xFF38BDF8L,
            emissiveIntensity = 0.45f,
            proceduralTexture = Text3DProceduralTexture.MARBLE,
            proceduralScale = 1.8f,
            proceduralContrast = 1.3f,
            proceduralColorAArgb = 0xFFFFFFFFL,
            proceduralColorBArgb = 0xFF1E293BL,
            useProceduralAlbedo = true,
            bumpStrength = 0.55f,
            roughnessStrength = 1.1f,
            customAlbedoUri = "content://media/photo_face",
            customBumpUri = "content://media/bump_face",
            uvTransform = Text3DUvTransform(
                fitMode = Text3DTextureFitMode.MIRROR,
                scale = 1.75f,
                offsetX = 0.22f,
                offsetY = -0.18f,
                rotationDeg = 45f,
                tintColorArgb = 0xFFEFF4FAL
            )
        )
        val bevelMat = Text3DMaterialPreset.GOLD_24K.toZoneMaterial()
        val customLights = listOf(
            Text3DStudioLight("light_1", "Light 1", Text3DLightType.SPOT, -2.0f, 1.8f, 2.2f, 220f, 0xFFFFC947L),
            Text3DStudioLight("light_2", "Light 2", Text3DLightType.POINT, 2.1f, -0.9f, 1.5f, 160f, 0xFF38BDF8L),
            Text3DStudioLight("light_3", "Light 3", Text3DLightType.FLAT, 0f, 0f, 2.0f, 80f, 0xFFFFFFFFL)
        )

        val original = Text3DStudioState(
            text = "ZENITH\n3D",
            fontId = "oswald",
            customFontPath = "/data/user/0/app/files/my_font.ttf",
            customFontName = "Custom Display",
            letterSpacing = 0.14f,
            lineHeight = 1.25f,
            alignment = Text3DAlignment.RIGHT,
            extrusionDepth = 0.65f,
            bevelThickness = 0.032f,
            bevelSize = 0.022f,
            bevelSegments = 4,
            curveSegments = 8,
            innerBevel = Text3DInnerBevelConfig(
                enabled = true,
                depth = 0.045f,
                rimColorArgb = 0xFFA3E635L,
                rimEmissive = 0.90f
            ),
            performanceMode = Text3DPerformanceMode.HIGH,
            materialPreset = Text3DMaterialPreset.GOLD_24K,
            activeMaterialTarget = Text3DMaterialTarget.SIDES_BEVEL,
            isDualZoneMaterial = true,
            faceMaterial = faceMat,
            bevelMaterial = bevelMat,
            customPresetName = "Jelly Gold",
            envPreset = Text3DEnvPreset.CYBER_NEON,
            envRotationDeg = 142f,
            envIntensityPct = 155f,
            keyLightIntensityPct = 135f,
            rimLightColorArgb = 0xFFFF2A85L,
            customLights = customLights,
            selectedLightId = "light_2",
            showLightGizmos = true,
            rotXDeg = 12f,
            rotYDeg = -24f,
            rotZDeg = 6f,
            cameraZoom = 1.35f,
            cameraFovDeg = 42f,
            panXNorm = 0.12f,
            panYNorm = -0.08f,
            projection = Text3DProjection.ORTHOGRAPHIC
        )

        val serialized = original.toJsonString()
        val restored = Text3DStudioState.fromJsonString(serialized)
        assertEquals(original, restored)
    }

    @Test
    fun `Upright orientation renders asymmetric T glyph right-side up at default rotation (0,0,0)`() {
        // T-shape in Y-up 3D coordinates: wide top bar (+40..+80), narrow bottom stem (-80..+40)
        val uprightT = listOf(
            Point2D(-90f, 80f),
            Point2D(90f, 80f),
            Point2D(90f, 40f),
            Point2D(20f, 40f),
            Point2D(20f, -80f),
            Point2D(-20f, -80f),
            Point2D(-20f, 40f),
            Point2D(-90f, 40f)
        )
        val mesh = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(uprightT),
            extrusionDepth = 0.35f,
            bevelThickness = 0.03f,
            bevelSize = 0.03f,
            bevelSegments = 2
        )

        val defaultState = Text3DStudioState()
        assertEquals(0f, defaultState.rotXDeg, 0.001f)
        assertEquals(0f, defaultState.rotYDeg, 0.001f)
        assertEquals(0f, defaultState.rotZDeg, 0.001f)

        val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val env = Text3DProceduralAssets.getOrBakeEnvMap(defaultState.envPreset)
        Text3DPbrSession.renderMeshSoftwarePbr(
            mesh = mesh,
            state = defaultState,
            w = 128,
            h = 128,
            envMap = env,
            faceProcMap = null,
            bevelProcMap = null,
            faceTextures = Text3DZoneTextureAssets(),
            bevelTextures = Text3DZoneTextureAssets(),
            targetBitmap = bmp
        )

        var topHalfOpaque = 0
        var bottomHalfOpaque = 0
        for (y in 0 until 128) {
            for (x in 0 until 128) {
                if (Color.alpha(bmp.getPixel(x, y)) > 200) {
                    if (y < 64) topHalfOpaque++ else bottomHalfOpaque++
                }
            }
        }
        assertTrue(
            "Upright T crossbar must render in top half (top=$topHalfOpaque, bottom=$bottomHalfOpaque)",
            topHalfOpaque > bottomHalfOpaque * 1.4
        )
        bmp.recycle()
    }

    @Test
    fun `Font3DExtruder builds dual-zone mesh with hole cavity, inner bevel rim, and normalized 0 to 1 UVs`() {
        val outer = listOf(
            Point2D(-100f, -100f),
            Point2D(100f, -100f),
            Point2D(100f, 100f),
            Point2D(-100f, 100f)
        )
        val innerHole = listOf(
            Point2D(-40f, -40f),
            Point2D(-40f, 40f),
            Point2D(40f, 40f),
            Point2D(40f, -40f)
        )

        val mesh = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(outer, innerHole),
            extrusionDepth = 0.5f,
            bevelThickness = 0.05f,
            bevelSize = 0.04f,
            bevelSegments = 2,
            innerBevelEnabled = true,
            innerBevelDepth = 0.035f
        )

        assertFalse("Hollow glyph mesh must not be empty", mesh.isEmpty)
        assertTrue("Group 0 (Face) indices must be populated", mesh.faceIndexCount >= 48)
        assertTrue("Group 1 (Bevel/Sides) indices must be populated", mesh.bevelIndexCount >= 48)
        assertTrue("Inner bevel rim flags must mark stepped ledge vertices", mesh.innerRimFlags.any { it > 0.5f })

        // Verify normalized [0, 1] UV bounding box
        var minU = Float.POSITIVE_INFINITY
        var maxU = Float.NEGATIVE_INFINITY
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY
        for (i in 0 until mesh.vertexCount) {
            val u = mesh.uvs[i * 2]
            val v = mesh.uvs[i * 2 + 1]
            assertTrue("U=$u must be in [0,1]", u in -1e-4f..1.0001f)
            assertTrue("V=$v must be in [0,1]", v in -1e-4f..1.0001f)
            if (u < minU) minU = u
            if (u > maxU) maxU = u
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        assertEquals(0f, minU, 0.01f)
        assertEquals(1f, maxU, 0.01f)
        assertEquals(0f, minV, 0.01f)
        assertEquals(1f, maxV, 0.01f)

        // Verify front cap does not cover interior hole center (0, 0)
        var tri = 0
        while (tri + 2 < mesh.faceIndexCount) {
            val i0 = mesh.indices[tri]
            val i1 = mesh.indices[tri + 1]
            val i2 = mesh.indices[tri + 2]
            tri += 3
            if (mesh.normals[i0 * 3 + 2] > 0.9f) {
                val cx = (mesh.positions[i0 * 3] + mesh.positions[i1 * 3] + mesh.positions[i2 * 3]) / 3f
                val cy = (mesh.positions[i0 * 3 + 1] + mesh.positions[i1 * 3 + 1] + mesh.positions[i2 * 3 + 1]) / 3f
                assertFalse("Hole cavity must remain open", abs(cx) < 0.25f && abs(cy) < 0.25f)
            }
        }
    }

    @Test
    fun `AI-Ready JSON Material Codec validates dual glass + procedural presets and rejects malformed inputs safely`() {
        val validJson = """
            {
              "name": "Iridescent Marble Glass",
              "mode": "dual",
              "face": {
                "pbr": {
                  "color": "#38BDF8",
                  "transmission": 0.9,
                  "opacity": 0.85,
                  "ior": 1.54,
                  "iridescence": 0.8,
                  "emissive": "#38BDF8",
                  "emissiveIntensity": 0.35
                },
                "proceduralTexture": {
                  "type": "marble",
                  "scale": 2.0,
                  "contrast": 1.4,
                  "bumpStrength": 0.45,
                  "colorA": "#FFFFFF",
                  "colorB": "#0F172A"
                }
              },
              "bevel": {
                "pbr": {
                  "color": "#FFC947",
                  "metalness": 1.0,
                  "roughness": 0.1
                }
              },
              "innerBevel": {
                "enabled": true,
                "depth": 0.04,
                "rimColor": "#A3E635",
                "rimEmissive": 0.65
              }
            }
        """.trimIndent()

        val result = Text3DMaterialJsonCodec.parseAndValidate(validJson)
        assertTrue("Expected valid Material JSON to succeed, got $result", result is MaterialJsonValidationResult.Success)
        val parsed = (result as MaterialJsonValidationResult.Success).parsed
        assertEquals("Iridescent Marble Glass", parsed.name)
        assertTrue(parsed.isDualMode)
        assertEquals(0.9f, parsed.faceMaterial.transmission, 0.001f)
        assertEquals(0.8f, parsed.faceMaterial.iridescence, 0.001f)
        assertEquals(Text3DProceduralTexture.MARBLE, parsed.faceMaterial.proceduralTexture)
        assertEquals(0xFFFFC947L, parsed.bevelMaterial.baseColorArgb)
        assertTrue(parsed.innerBevel?.enabled == true)

        // Apply to state and re-export -> re-parse round-trip
        val applied = Text3DMaterialJsonCodec.applyParsedPreset(Text3DStudioState(), parsed)
        val exported = Text3DMaterialJsonCodec.exportStateToMaterialJson(applied)
        val reparsed = Text3DMaterialJsonCodec.parseAndValidate(exported)
        assertTrue(reparsed is MaterialJsonValidationResult.Success)

        // Malformed & invalid schema cases return Failure cleanly (never crash)
        assertTrue(Text3DMaterialJsonCodec.parseAndValidate("{ broken json") is MaterialJsonValidationResult.Failure)
        assertTrue(
            Text3DMaterialJsonCodec.parseAndValidate("""{"name":"Bad","mode":"triple","pbr":{}}""")
                is MaterialJsonValidationResult.Failure
        )
        assertTrue(
            Text3DMaterialJsonCodec.parseAndValidate("""{"name":"BadTex","mode":"single","proceduralTexture":{"type":"invalid_pattern"}}""")
                is MaterialJsonValidationResult.Failure
        )
    }

    @Test
    fun `Offline procedural HDRI and all 10 procedural PBR textures generate valid normal and dual-color albedo maps`() {
        val sampleOut = FloatArray(3)
        Text3DEnvPreset.entries.forEach { preset ->
            val env = Text3DProceduralAssets.getOrBakeEnvMap(preset)
            assertEquals(256, env.width)
            assertEquals(128, env.height)
            env.sampleRgb(0f, 1f, 0.2f, 0.05f, sampleOut)
            assertTrue(sampleOut[0] + sampleOut[1] + sampleOut[2] > 0.1f)
        }

        val patterns = Text3DProceduralTexture.entries.filter { it != Text3DProceduralTexture.NONE }
        assertTrue("Expected 10 procedural surface textures", patterns.size >= 10)
        patterns.forEach { tex ->
            val map = Text3DProceduralAssets.getOrGenerateSurfaceMap(tex)
            assertNotNull("Expected surface map for ${tex.name}", map)
            assertEquals(256 * 256 * 4, map!!.rgbaBytes.size)
            assertEquals(256 * 256 * 4, map.albedoRgbaBytes.size)
        }
    }

    @Test
    fun `Dual-zone rendering, phone photo UV transforms, 4-light rig cap, and auto-trim all work accurately`() {
        // 1. Verify 4-light cap & light manipulation
        var rigState = Text3DStudioState()
        repeat(6) { rigState = rigState.addCustomLight() }
        assertEquals(Text3DStudioLight.MAX_LIGHTS, rigState.customLights.size)

        // 2. Verify UV-mapped phone photo changes rendered center pixel when offset shifts left/right halves
        val splitPhoto = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        for (y in 0 until 64) {
            for (x in 0 until 64) {
                splitPhoto.setPixel(x, y, if (x < 32) Color.RED else Color.BLUE)
            }
        }
        val quadMesh = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(
                listOf(Point2D(-80f, -40f), Point2D(80f, -40f), Point2D(80f, 40f), Point2D(-80f, 40f))
            ),
            extrusionDepth = 0.45f,
            bevelThickness = 0.04f,
            bevelSize = 0.04f,
            bevelSegments = 2
        )
        val env = Text3DProceduralAssets.getOrBakeEnvMap(Text3DEnvPreset.STUDIO_SOFTBOX)

        val photoFaceMat = Text3DZoneMaterial(
            baseColorArgb = 0xFFFFFFFFL,
            metalness = 0.05f,
            roughness = 0.55f,
            uvTransform = Text3DUvTransform(fitMode = Text3DTextureFitMode.FIT_TO_TEXT, scale = 1.0f, offsetX = 0f)
        )
        val photoState = Text3DStudioState(
            isDualZoneMaterial = true,
            faceMaterial = photoFaceMat,
            bevelMaterial = Text3DMaterialPreset.GOLD_24K.toZoneMaterial(),
            customLights = listOf(
                Text3DStudioLight("l1", "Light 1", Text3DLightType.FLAT, 0f, 0f, 2f, 200f, 0xFFFFFFFFL)
            )
        )

        val bmpA = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(
            mesh = quadMesh,
            state = photoState,
            w = 128,
            h = 128,
            envMap = env,
            faceProcMap = null,
            bevelProcMap = null,
            faceTextures = Text3DZoneTextureAssets(customAlbedoBitmap = splitPhoto),
            bevelTextures = Text3DZoneTextureAssets(),
            targetBitmap = bmpA
        )

        // Left side of rendered text should lean red; right side should lean blue
        val leftPx = bmpA.getPixel(44, 64)
        val rightPx = bmpA.getPixel(84, 64)
        assertTrue("Left side of split photo must be red-dominant", Color.red(leftPx) > Color.blue(leftPx) + 40)
        assertTrue("Right side of split photo must be blue-dominant", Color.blue(rightPx) > Color.red(rightPx) + 40)

        // Shift UV offsetX by +0.6 so left half of text now samples blue or shifted photo region
        val shiftedState = photoState.copy(
            faceMaterial = photoFaceMat.copy(
                uvTransform = photoFaceMat.uvTransform.copy(
                    fitMode = Text3DTextureFitMode.TILE_REPEAT,
                    offsetX = 0.5f
                )
            )
        )
        val bmpB = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(
            mesh = quadMesh,
            state = shiftedState,
            w = 128,
            h = 128,
            envMap = env,
            faceProcMap = null,
            bevelProcMap = null,
            faceTextures = Text3DZoneTextureAssets(customAlbedoBitmap = splitPhoto),
            bevelTextures = Text3DZoneTextureAssets(),
            targetBitmap = bmpB
        )
        val shiftedLeftPx = bmpB.getPixel(44, 64)
        assertTrue("Shifting UV offsetX by 0.5 in TILE_REPEAT must flip left pixel to blue-dominant", Color.blue(shiftedLeftPx) > Color.red(shiftedLeftPx) + 40)

        // 3. Verify light position / intensity visibly shifts luminance on non-flat light
        val dimLightState = Text3DStudioState(
            faceMaterial = Text3DZoneMaterial(baseColorArgb = 0xFFFFFFFFL, metalness = 0.1f, roughness = 0.6f),
            envIntensityPct = 20f,
            customLights = listOf(
                Text3DStudioLight("l1", "Light 1", Text3DLightType.POINT, 0f, 0f, 2.2f, 20f, 0xFFFFFFFFL)
            )
        )
        val brightLightState = dimLightState.copy(
            customLights = listOf(
                Text3DStudioLight("l1", "Light 1", Text3DLightType.POINT, 0f, 0f, 2.2f, 450f, 0xFFFFFFFFL)
            )
        )
        val bmpDim = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val bmpBright = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(quadMesh, dimLightState, 96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpDim)
        Text3DPbrSession.renderMeshSoftwarePbr(quadMesh, brightLightState, 96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpBright)
        val dimLum = Color.red(bmpDim.getPixel(48, 48)) + Color.green(bmpDim.getPixel(48, 48)) + Color.blue(bmpDim.getPixel(48, 48))
        val brightLum = Color.red(bmpBright.getPixel(48, 48)) + Color.green(bmpBright.getPixel(48, 48)) + Color.blue(bmpBright.getPixel(48, 48))
        assertTrue("Increasing custom light intensity must brighten shaded center pixel ($dimLum -> $brightLum)", brightLum > dimLum + 80)

        // 4. Auto-trim with exact 4px safety padding
        val trimInput = Bitmap.createBitmap(200, 160, Bitmap.Config.ARGB_8888)
        trimInput.eraseColor(Color.TRANSPARENT)
        for (y in 50..89) for (x in 60..119) trimInput.setPixel(x, y, Color.argb(255, 220, 230, 240))
        val trimmed = Text3DPbrSession.autoTrimTransparentBitmap(trimInput, 1080, 1350, safetyPaddingPx = 4)
        assertEquals(68, trimmed.bitmap.width)
        assertEquals(48, trimmed.bitmap.height)

        splitPhoto.recycle(); bmpA.recycle(); bmpB.recycle(); bmpDim.recycle(); bmpBright.recycle(); trimInput.recycle(); trimmed.bitmap.recycle()
    }

    @Test
    fun `ZenithProjectSerializer, ZenithJsonProjectParser, and DocumentJsonCodec round-trip v3 text3DStateJson`() {
        val stateJson = Text3DStudioState(
            text = "ZENITH 3D",
            isDualZoneMaterial = true,
            faceMaterial = Text3DMaterialPreset.GLASS.toZoneMaterial(),
            bevelMaterial = Text3DMaterialPreset.GOLD_24K.toZoneMaterial(),
            innerBevel = Text3DInnerBevelConfig(enabled = true, depth = 0.04f, rimColorArgb = 0xFFA3E635L, rimEmissive = 0.7f),
            envPreset = Text3DEnvPreset.DAWN
        ).toJsonString()

        // Verify legacy v1/v2 enum alias backward compatibility
        assertEquals(Text3DMaterialPreset.GLASS, Text3DMaterialPreset.fromName("OBSIDIAN_GLASS"))
        assertEquals(Text3DMaterialPreset.METALLIC, Text3DMaterialPreset.fromName("BRUSHED_TITANIUM"))
        assertEquals(Text3DMaterialPreset.CLAY_MATTE, Text3DMaterialPreset.fromName("ANODIZED_MATTE"))
        assertEquals(Text3DEnvPreset.DAWN, Text3DEnvPreset.fromName("WARM_SUNSET"))
        assertEquals(Text3DEnvPreset.STUDIO_SOFTBOX, Text3DEnvPreset.fromName("CLEAN_DAYLIGHT"))

        val layer = LayerModel(
            id = "text3d_test_v2",
            name = "3D: ZENITH 3D",
            kind = LayerKind.IMAGE,
            imageUri = "file:///tmp/text3d_test_v2.png",
            originalSourceUri = "file:///tmp/text3d_test_v2.png",
            text3DStateJson = stateJson
        )
        val doc = StudioDocument(
            title = "3D Text Project V2",
            artboards = listOf(ArtboardModel(id = "ab_1", name = "Main", layers = listOf(layer))),
            selectedLayerId = layer.id
        )

        val projectJson = ZenithProjectSerializer.toZenithJson(doc)
        val parsedDoc = ZenithJsonProjectParser.parseZenithJson(projectJson, StudioDocument())
        assertNotNull(parsedDoc)
        val restoredLayer = parsedDoc!!.activeArtboard.layers.firstOrNull { it.id == "text3d_test_v2" }
        assertNotNull(restoredLayer)
        assertEquals(stateJson, restoredLayer!!.text3DStateJson)
        val restoredState = Text3DStudioState.fromJsonString(restoredLayer.text3DStateJson)
        assertTrue(restoredState.isDualZoneMaterial)
        assertTrue(restoredState.innerBevel.enabled)
        assertEquals(0xFFFFC947L, restoredState.bevelMaterial.baseColorArgb)

        val encodedLayers = DocumentJsonCodec.encodeLayers(listOf(layer))
        val decodedLayers = DocumentJsonCodec.decodeLayers(encodedLayers)
        assertEquals(1, decodedLayers.size)
        assertEquals(stateJson, decodedLayers.first().text3DStateJson)
    }

    @Test
    fun `Low-poly glyph extruder clamps oversized bevels, keeps multi-glyph mesh under 5000 triangles, and aligns outward normals`() {
        // Build an H glyph with sharp reflex corners + redundant collinear points along stems
        fun makeH(offsetX: Float): List<Point2D> = listOf(
            Point2D(offsetX - 50f, -80f),
            Point2D(offsetX - 50f, 0f),   // collinear mid-stem vertex (should be stripped)
            Point2D(offsetX - 50f, 80f),
            Point2D(offsetX - 20f, 80f),
            Point2D(offsetX - 20f, 15f),
            Point2D(offsetX + 20f, 15f),
            Point2D(offsetX + 20f, 80f),
            Point2D(offsetX + 50f, 80f),
            Point2D(offsetX + 50f, 0f),   // collinear mid-stem vertex (should be stripped)
            Point2D(offsetX + 50f, -80f),
            Point2D(offsetX + 20f, -80f),
            Point2D(offsetX + 20f, -15f),
            Point2D(offsetX - 20f, -15f),
            Point2D(offsetX - 20f, -80f)
        )

        // 8 glyphs representing "ZENITH 3D" complexity
        val multiGlyphs = (0 until 8).map { i -> makeH(i * 120f) }
        val defaultState = Text3DStudioState()
        val mesh = Font3DExtruder.extrudeContoursToMesh(
            rawContours = multiGlyphs,
            extrusionDepth = defaultState.extrusionDepth,
            bevelThickness = defaultState.bevelThickness,
            bevelSize = defaultState.bevelSize,
            bevelSegments = defaultState.bevelSegments
        )

        assertFalse(mesh.isEmpty)
        assertTrue(
            "Default 8-glyph mesh must stay cleanly under 5,000 triangles (got ${mesh.triangleCount})",
            mesh.triangleCount < 5000
        )

        // Verify extreme oversized bevelSize (0.50f) is dynamically clamped so vertices never explode outward
        val clampedMesh = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(makeH(0f)),
            extrusionDepth = 0.35f,
            bevelThickness = 0.50f,
            bevelSize = 0.50f,
            bevelSegments = 3
        )
        assertFalse(clampedMesh.isEmpty)
        var maxAbsX = 0f
        var maxAbsY = 0f
        for (i in 0 until clampedMesh.vertexCount) {
            maxAbsX = maxOf(maxAbsX, abs(clampedMesh.positions[i * 3]))
            maxAbsY = maxOf(maxAbsY, abs(clampedMesh.positions[i * 3 + 1]))
        }
        assertTrue("Clamped bevel must not explode glyph bounds (maxX=$maxAbsX, maxY=$maxAbsY)", maxAbsX < 1.25f && maxAbsY < 1.25f)

        // Verify every triangle's geometric winding aligns with its vertex normals (no inverted faces under FrontSide culling)
        var invertedTris = 0
        var t = 0
        while (t + 2 < mesh.indices.size) {
            val i0 = mesh.indices[t]
            val i1 = mesh.indices[t + 1]
            val i2 = mesh.indices[t + 2]
            t += 3
            val ax = mesh.positions[i1 * 3] - mesh.positions[i0 * 3]
            val ay = mesh.positions[i1 * 3 + 1] - mesh.positions[i0 * 3 + 1]
            val az = mesh.positions[i1 * 3 + 2] - mesh.positions[i0 * 3 + 2]
            val bx = mesh.positions[i2 * 3] - mesh.positions[i0 * 3]
            val by = mesh.positions[i2 * 3 + 1] - mesh.positions[i0 * 3 + 1]
            val bz = mesh.positions[i2 * 3 + 2] - mesh.positions[i0 * 3 + 2]
            val cx = ay * bz - az * by
            val cy = az * bx - ax * bz
            val cz = ax * by - ay * bx
            val avgNx = mesh.normals[i0 * 3] + mesh.normals[i1 * 3] + mesh.normals[i2 * 3]
            val avgNy = mesh.normals[i0 * 3 + 1] + mesh.normals[i1 * 3 + 1] + mesh.normals[i2 * 3 + 1]
            val avgNz = mesh.normals[i0 * 3 + 2] + mesh.normals[i1 * 3 + 2] + mesh.normals[i2 * 3 + 2]
            if (cx * avgNx + cy * avgNy + cz * avgNz < -1e-6f) {
                invertedTris++
            }
        }
        assertEquals("Zero triangles should have inverted FrontSide winding", 0, invertedTris)
    }

    @Test
    fun `Single-pass mobile glass presets render clean translucent alpha with zero transmission FBO and MatCap + Base Color update immediately`() {
        // 1. Verify all Glass presets use single-pass mobile recipe (transmission == 0f, opacity < 1f)
        listOf(
            Text3DMaterialPreset.GLASS,
            Text3DMaterialPreset.ROUGH_GLASS,
            Text3DMaterialPreset.FROSTED_ACRYLIC
        ).forEach { preset ->
            assertEquals("Mobile glass ${preset.name} must keep transmission=0f to avoid OOM", 0f, preset.transmission, 0.0001f)
            assertTrue("Mobile glass ${preset.name} must have translucent opacity", preset.opacity in 0.30f..0.75f)
        }

        val quadMesh = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(
                listOf(Point2D(-80f, -50f), Point2D(80f, -50f), Point2D(80f, 50f), Point2D(-80f, 50f))
            ),
            extrusionDepth = 0.4f,
            bevelThickness = 0.02f,
            bevelSize = 0.015f,
            bevelSegments = 3
        )
        val env = Text3DProceduralAssets.getOrBakeEnvMap(Text3DEnvPreset.STUDIO_SOFTBOX)

        // 2. Render single-pass Clear Glass and confirm semi-transparent interior alpha (not 0 and not 255)
        val glassState = Text3DStudioState().applyMaterialPreset(Text3DMaterialPreset.GLASS)
        val bmpGlass = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(quadMesh, glassState, 96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpGlass)
        val centerGlassAlpha = Color.alpha(bmpGlass.getPixel(48, 48))
        assertTrue("Single-pass Glass center pixel must be semi-transparent (alpha=$centerGlassAlpha)", centerGlassAlpha in 40..220)

        // 3. Verify all 6 offline MatCap presets synthesize cleanly & base color tinting updates rendered pixels immediately
        val mcSample = FloatArray(3)
        Text3DMatCapPreset.entries.forEach { preset ->
            val mc = Text3DProceduralAssets.getOrGenerateMatCap(preset)
            assertEquals(256, mc.size)
            assertEquals(256 * 256 * 4, mc.rgbaBytes.size)
            mc.sampleRgb(0f, 0f, mcSample)
            assertTrue("MatCap ${preset.name} must produce non-black shading", mcSample[0] + mcSample[1] + mcSample[2] > 0.1f)
        }

        val matCapRedState = Text3DStudioState()
            .applyMatCapPreset(Text3DMatCapPreset.CHROME)
            .updateTargetedMaterial { it.copy(baseColorArgb = 0xFFFF3344L) }
        assertEquals(Text3DRenderMode.MATCAP, matCapRedState.faceMaterial.renderMode)

        val matCapBlueState = matCapRedState.updateTargetedMaterial { it.copy(baseColorArgb = 0xFF2266FFL) }

        // Verify v3 JSON preserves MatCap mode & preset
        val roundTrippedMc = Text3DStudioState.fromJsonString(matCapRedState.toJsonString())
        assertEquals(Text3DRenderMode.MATCAP, roundTrippedMc.faceMaterial.renderMode)
        assertEquals(Text3DMatCapPreset.CHROME, roundTrippedMc.faceMaterial.matCapPreset)

        val bmpRed = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val bmpBlue = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(quadMesh, matCapRedState, 96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpRed)
        Text3DPbrSession.renderMeshSoftwarePbr(quadMesh, matCapBlueState, 96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpBlue)

        val redPx = bmpRed.getPixel(48, 48)
        val bluePx = bmpBlue.getPixel(48, 48)
        assertTrue("Red-tinted MatCap must have red > blue", Color.red(redPx) > Color.blue(redPx) + 25)
        assertTrue("Blue-tinted MatCap must have blue > red", Color.blue(bluePx) > Color.red(bluePx) + 25)

        // 4. Verify Frosted Glass MatCap produces semi-transparent output
        val mcFrosted = Text3DStudioState().applyMatCapPreset(Text3DMatCapPreset.FROSTED_GLASS)
        val bmpFrosted = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(quadMesh, mcFrosted, 96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpFrosted)
        val frostedAlpha = Color.alpha(bmpFrosted.getPixel(48, 48))
        assertTrue("Frosted Glass MatCap must be semi-transparent (alpha=$frostedAlpha)", frostedAlpha in 80..220)

        bmpGlass.recycle(); bmpRed.recycle(); bmpBlue.recycle(); bmpFrosted.recycle()
    }

    @Test
    fun `Earcut triangulator keeps concave H and diagonal N air gaps and multi-hole B cavities completely open`() {
        // 1. Concave H glyph: wide open gaps above crossbar (y in 20..80, x in -18..18) and below (y in -80..-20, x in -18..18)
        val concaveH = listOf(
            Point2D(-50f, -80f),
            Point2D(-20f, -80f),
            Point2D(-20f, -15f),
            Point2D(20f, -15f),
            Point2D(20f, -80f),
            Point2D(50f, -80f),
            Point2D(50f, 80f),
            Point2D(20f, 80f),
            Point2D(20f, 15f),
            Point2D(-20f, 15f),
            Point2D(-20f, 80f),
            Point2D(-50f, 80f)
        )
        val meshH = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(concaveH),
            extrusionDepth = 0.4f,
            bevelThickness = 0.02f,
            bevelSize = 0.015f,
            bevelSegments = 2
        )
        assertFalse(meshH.isEmpty)

        // Check normalized bounds: raw H is [-50..50] x [-80..80], normalized by half-height ~80 -> x in [-0.625..0.625], y in [-1..1]
        // Open top gap center is around (0, +0.60); open bottom gap center is around (0, -0.60)
        var tri = 0
        while (tri + 2 < meshH.faceIndexCount) {
            val i0 = meshH.indices[tri]
            val i1 = meshH.indices[tri + 1]
            val i2 = meshH.indices[tri + 2]
            tri += 3
            if (meshH.normals[i0 * 3 + 2] > 0.9f) {
                val cx = (meshH.positions[i0 * 3] + meshH.positions[i1 * 3] + meshH.positions[i2 * 3]) / 3f
                val cy = (meshH.positions[i0 * 3 + 1] + meshH.positions[i1 * 3 + 1] + meshH.positions[i2 * 3 + 1]) / 3f
                assertFalse("H top air gap must not be bridged (cx=$cx, cy=$cy)", abs(cx) < 0.14f && cy > 0.35f)
                assertFalse("H bottom air gap must not be bridged (cx=$cx, cy=$cy)", abs(cx) < 0.14f && cy < -0.35f)
            }
        }

        // 2. Concave diagonal N glyph: sharp acute reflex notches at top-middle-right and bottom-middle-left
        val concaveN = listOf(
            Point2D(-55f, -80f),
            Point2D(-25f, -80f),
            Point2D(-25f, 25f),
            Point2D(25f, -80f),
            Point2D(55f, -80f),
            Point2D(55f, 80f),
            Point2D(25f, 80f),
            Point2D(25f, -25f),
            Point2D(-25f, 80f),
            Point2D(-55f, 80f)
        )
        val meshN = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(concaveN),
            extrusionDepth = 0.4f,
            bevelThickness = 0.02f,
            bevelSize = 0.015f,
            bevelSegments = 2
        )
        assertFalse(meshN.isEmpty)
        tri = 0
        while (tri + 2 < meshN.faceIndexCount) {
            val i0 = meshN.indices[tri]
            val i1 = meshN.indices[tri + 1]
            val i2 = meshN.indices[tri + 2]
            tri += 3
            if (meshN.normals[i0 * 3 + 2] > 0.9f) {
                val cx = (meshN.positions[i0 * 3] + meshN.positions[i1 * 3] + meshN.positions[i2 * 3]) / 3f
                val cy = (meshN.positions[i0 * 3 + 1] + meshN.positions[i1 * 3 + 1] + meshN.positions[i2 * 3 + 1]) / 3f
                // Upper-right V notch around (0.10, +0.65) and lower-left V notch around (-0.10, -0.65)
                assertFalse("N upper-right V notch must remain open (cx=$cx, cy=$cy)", cx in 0.02f..0.22f && cy > 0.50f)
                assertFalse("N lower-left V notch must remain open (cx=$cx, cy=$cy)", cx in -0.22f..-0.02f && cy < -0.50f)
            }
        }

        // 3. Multi-hole B / figure-8 polygon with 2 separate interior holes
        val outerB = listOf(
            Point2D(-60f, -90f),
            Point2D(60f, -90f),
            Point2D(60f, 90f),
            Point2D(-60f, 90f)
        )
        val topHole = listOf(
            Point2D(-30f, 15f),
            Point2D(-30f, 65f),
            Point2D(30f, 65f),
            Point2D(30f, 15f)
        )
        val bottomHole = listOf(
            Point2D(-30f, -65f),
            Point2D(-30f, -15f),
            Point2D(30f, -15f),
            Point2D(30f, -65f)
        )
        val meshB = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(outerB, topHole, bottomHole),
            extrusionDepth = 0.4f,
            bevelThickness = 0.015f,
            bevelSize = 0.012f,
            bevelSegments = 2
        )
        assertFalse(meshB.isEmpty)
        tri = 0
        while (tri + 2 < meshB.faceIndexCount) {
            val i0 = meshB.indices[tri]
            val i1 = meshB.indices[tri + 1]
            val i2 = meshB.indices[tri + 2]
            tri += 3
            if (meshB.normals[i0 * 3 + 2] > 0.9f) {
                val cx = (meshB.positions[i0 * 3] + meshB.positions[i1 * 3] + meshB.positions[i2 * 3]) / 3f
                val cy = (meshB.positions[i0 * 3 + 1] + meshB.positions[i1 * 3 + 1] + meshB.positions[i2 * 3 + 1]) / 3f
                assertFalse("Top B hole must remain open (cx=$cx, cy=$cy)", abs(cx) < 0.20f && cy in 0.28f..0.60f)
                assertFalse("Bottom B hole must remain open (cx=$cx, cy=$cy)", abs(cx) < 0.20f && cy in -0.60f..-0.28f)
            }
        }
    }

    @Test
    fun `Bevel toggle, custom color lock, dual-zone single JSON targeting, and v4 JSON serialization work accurately`() {
        // 1. Bevel enabled vs disabled produces fewer side/bevel vertices when disabled
        val rect = listOf(Point2D(-80f, -50f), Point2D(80f, -50f), Point2D(80f, 50f), Point2D(-80f, 50f))
        val beveled = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(rect),
            extrusionDepth = 0.4f,
            bevelThickness = 0.04f,
            bevelSize = 0.03f,
            bevelSegments = 3
        )
        val flat = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(rect),
            extrusionDepth = 0.4f,
            bevelThickness = 0f,
            bevelSize = 0f,
            bevelSegments = 1
        )
        assertTrue("Flat (bevel disabled) mesh should have fewer bevel/side indices than beveled mesh", flat.bevelIndexCount < beveled.bevelIndexCount)

        // 2. Custom color lock preserves Neon Magenta (#F100B1) across material archetype switches
        val neonMagenta = 0xFFF100B1L
        val lockedBase = Text3DStudioState(customColorEnabled = true)
            .updateTargetedMaterial { it.copy(baseColorArgb = neonMagenta) }
        val asGlass = lockedBase.applyMaterialPreset(Text3DMaterialPreset.GLASS)
        val asRoughGlass = asGlass.applyMaterialPreset(Text3DMaterialPreset.ROUGH_GLASS)
        val asPlastic = asRoughGlass.applyMaterialPreset(Text3DMaterialPreset.PLASTIC)
        val asMetallic = asPlastic.applyMaterialPreset(Text3DMaterialPreset.METALLIC)

        assertEquals(neonMagenta, asGlass.faceMaterial.baseColorArgb)
        assertEquals(Text3DMaterialPreset.GLASS.opacity, asGlass.faceMaterial.opacity, 0.001f)
        assertEquals(neonMagenta, asRoughGlass.faceMaterial.baseColorArgb)
        assertEquals(Text3DMaterialPreset.ROUGH_GLASS.roughness, asRoughGlass.faceMaterial.roughness, 0.001f)
        assertEquals(neonMagenta, asPlastic.faceMaterial.baseColorArgb)
        assertEquals(1.0f, asPlastic.faceMaterial.opacity, 0.001f)
        assertEquals(neonMagenta, asMetallic.faceMaterial.baseColorArgb)
        assertEquals(Text3DMaterialPreset.METALLIC.metalness, asMetallic.faceMaterial.metalness, 0.001f)

        // 3. Single-mode Custom JSON respects activeMaterialTarget in Dual-Zone mode (does not collapse dual-zone)
        val singleGoldJson = """
            {
              "name": "Pure Gold Rim",
              "mode": "single",
              "pbr": {
                "color": "#FFD700",
                "metalness": 1.0,
                "roughness": 0.12
              }
            }
        """.trimIndent()
        val parsed = (Text3DMaterialJsonCodec.parseAndValidate(singleGoldJson) as MaterialJsonValidationResult.Success).parsed
        val dualStart = Text3DStudioState(
            isDualZoneMaterial = true,
            activeMaterialTarget = Text3DMaterialTarget.SIDES_BEVEL,
            faceMaterial = Text3DZoneMaterial(baseColorArgb = 0xFF38BDF8L, metalness = 0.05f, roughness = 0.2f),
            bevelMaterial = Text3DZoneMaterial(baseColorArgb = 0xFF111111L, metalness = 0.5f, roughness = 0.5f)
        )
        val afterBevelJson = Text3DMaterialJsonCodec.applyParsedPreset(dualStart, parsed)
        assertTrue("Applying single-mode JSON to SIDES_BEVEL must preserve isDualZoneMaterial=true", afterBevelJson.isDualZoneMaterial)
        assertEquals("Face material must stay untouched when targeting SIDES_BEVEL", 0xFF38BDF8L, afterBevelJson.faceMaterial.baseColorArgb)
        assertEquals("Bevel material must update to Gold", 0xFFFFD700L, afterBevelJson.bevelMaterial.baseColorArgb)

        // 4. v4 state JSON round-trip preserves bevelEnabled, customColorEnabled, lightingMode, solidLight*, bloom*
        val v4State = Text3DStudioState(
            bevelEnabled = false,
            customColorEnabled = true,
            lightingMode = Text3DLightingMode.COLOR,
            solidLightColorArgb = 0xFF00E5FFL,
            solidLightIntensity = 1.65f,
            bloomEnabled = true,
            bloomIntensity = 1.45f
        )
        val restored = Text3DStudioState.fromJsonString(v4State.toJsonString())
        assertEquals(v4State, restored)
    }

    @Test
    fun `COLOR lighting mode tints shading, colored single-pass Glass renders translucent magenta, and Bloom boosts luminance`() {
        val quadMesh = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(
                listOf(Point2D(-80f, -50f), Point2D(80f, -50f), Point2D(80f, 50f), Point2D(-80f, 50f))
            ),
            extrusionDepth = 0.4f,
            bevelThickness = 0.03f,
            bevelSize = 0.02f,
            bevelSegments = 2
        )
        val env = Text3DProceduralAssets.getOrBakeEnvMap(Text3DEnvPreset.STUDIO_SOFTBOX)

        // 1. COLOR lighting mode: red vs blue solid light shifts matte white surface hue decisively
        val baseWhite = Text3DStudioState(
            faceMaterial = Text3DZoneMaterial(baseColorArgb = 0xFFFFFFFFL, metalness = 0.05f, roughness = 0.55f),
            lightingMode = Text3DLightingMode.COLOR,
            solidLightIntensity = 1.4f
        )
        val bmpRedLight = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val bmpBlueLight = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(
            quadMesh, baseWhite.copy(solidLightColorArgb = 0xFFFF2233L),
            96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpRedLight
        )
        Text3DPbrSession.renderMeshSoftwarePbr(
            quadMesh, baseWhite.copy(solidLightColorArgb = 0xFF2255FFL),
            96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpBlueLight
        )
        val redLitPx = bmpRedLight.getPixel(48, 48)
        val blueLitPx = bmpBlueLight.getPixel(48, 48)
        assertTrue("Red COLOR lighting must produce red > blue", Color.red(redLitPx) > Color.blue(redLitPx) + 30)
        assertTrue("Blue COLOR lighting must produce blue > red", Color.blue(blueLitPx) > Color.red(blueLitPx) + 30)

        // 2. Colored Neon Magenta single-pass Glass renders translucent magenta
        val magentaGlass = Text3DStudioState(customColorEnabled = true)
            .updateTargetedMaterial { it.copy(baseColorArgb = 0xFFF100B1L) }
            .applyMaterialPreset(Text3DMaterialPreset.GLASS)
        val bmpMagentaGlass = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(
            quadMesh, magentaGlass,
            96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpMagentaGlass
        )
        val mgPx = bmpMagentaGlass.getPixel(48, 48)
        assertTrue("Colored Glass must be semi-transparent (alpha=${Color.alpha(mgPx)})", Color.alpha(mgPx) in 35..220)
        assertTrue("Magenta Glass must keep red & blue higher than green", Color.red(mgPx) > Color.green(mgPx) + 20 && Color.blue(mgPx) > Color.green(mgPx) + 15)

        // 3. Bloom effect increases highlight brightness on metallic reflective surface
        val chromeNoBloom = Text3DStudioState(
            faceMaterial = Text3DMaterialPreset.METALLIC.toZoneMaterial(),
            bloomEnabled = false,
            bloomIntensity = 0f
        )
        val chromeWithBloom = chromeNoBloom.copy(bloomEnabled = true, bloomIntensity = 1.8f)
        val bmpNoBloom = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val bmpWithBloom = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(
            quadMesh, chromeNoBloom,
            96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpNoBloom
        )
        Text3DPbrSession.renderMeshSoftwarePbr(
            quadMesh, chromeWithBloom,
            96, 96, env, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpWithBloom
        )
        var sumNoBloom = 0L
        var sumWithBloom = 0L
        for (y in 20 until 76) {
            for (x in 20 until 76) {
                val p0 = bmpNoBloom.getPixel(x, y)
                val p1 = bmpWithBloom.getPixel(x, y)
                if (Color.alpha(p0) > 128) {
                    sumNoBloom += Color.red(p0) + Color.green(p0) + Color.blue(p0)
                    sumWithBloom += Color.red(p1) + Color.green(p1) + Color.blue(p1)
                }
            }
        }
        assertTrue("Bloom enabled must increase total highlight luminance ($sumNoBloom -> $sumWithBloom)", sumWithBloom > sumNoBloom)

        bmpRedLight.recycle(); bmpBlueLight.recycle(); bmpMagentaGlass.recycle(); bmpNoBloom.recycle(); bmpWithBloom.recycle()
    }

    @Test
    fun `Offline 512x256 high-contrast studio map, Liquid Mirror Chrome, Carved Chromatic Diamond, Chiseled Ridge, and JSON serialization all pass`() {
        // 1. Verify cached 512x256 offline studio reflection map has both pitch-black negative fill and razor-sharp white softboxes
        val hcEnv = Text3DCustomShaders.getOrBakeHighContrastEnvMap()
        assertEquals(512, hcEnv.width)
        assertEquals(256, hcEnv.height)
        assertEquals(512 * 256 * 4, hcEnv.rgbaBytes.size)
        var darkPixels = 0
        var brightPixels = 0
        for (i in hcEnv.rgbaBytes.indices step 4) {
            val r = hcEnv.rgbaBytes[i].toInt() and 0xFF
            val g = hcEnv.rgbaBytes[i + 1].toInt() and 0xFF
            val b = hcEnv.rgbaBytes[i + 2].toInt() and 0xFF
            val lum = (r * 30 + g * 59 + b * 11) / 100
            if (lum < 28) darkPixels++
            if (lum > 230) brightPixels++
        }
        assertTrue("High-contrast env map must contain pitch-black negative fill bands (dark=$darkPixels)", darkPixels > 5000)
        assertTrue("High-contrast env map must contain pure-white softbox strips (bright=$brightPixels)", brightPixels > 3000)

        // 2. Verify GLSL shader sources expose required uniforms, equirectangular sampleEnv, and dFdx/dFdy faceting
        assertTrue(Text3DCustomShaders.LIQUID_CHROME_FRAGMENT_SHADER.contains("sampleEnv"))
        assertTrue(Text3DCustomShaders.LIQUID_CHROME_FRAGMENT_SHADER.contains("uContrast"))
        assertTrue(Text3DCustomShaders.LIQUID_CHROME_FRAGMENT_SHADER.contains("uFresnelStrength"))
        assertTrue(Text3DCustomShaders.LIQUID_CHROME_FRAGMENT_SHADER.contains("uRidgeBoost"))
        assertTrue(Text3DCustomShaders.CARVED_DIAMOND_FRAGMENT_SHADER.contains("dFdx(vWorldPosition)"))
        assertTrue(Text3DCustomShaders.CARVED_DIAMOND_FRAGMENT_SHADER.contains("dFdy(vWorldPosition)"))
        assertTrue(Text3DCustomShaders.CARVED_DIAMOND_FRAGMENT_SHADER.contains("refract("))
        assertTrue(Text3DCustomShaders.CARVED_DIAMOND_FRAGMENT_SHADER.contains("uDispersion"))
        assertTrue(Text3DCustomShaders.CARVED_DIAMOND_FRAGMENT_SHADER.contains("uFacetSharpness"))

        // 3. Build a beveled quad mesh and verify Liquid Mirror Chrome reflections + Env Rotation sweep
        val mesh = Font3DExtruder.extrudeContoursToMesh(
            rawContours = listOf(
                listOf(Point2D(-75f, -55f), Point2D(75f, -55f), Point2D(75f, 55f), Point2D(-75f, 55f))
            ),
            extrusionDepth = 0.36f,
            bevelThickness = 0.05f,
            bevelSize = 0.032f,
            bevelSegments = 3
        )
        val dummyEnv = Text3DProceduralAssets.getOrBakeEnvMap(Text3DEnvPreset.STUDIO_SOFTBOX)

        val chromeRot0 = Text3DStudioState(
            shaderMode = Text3DShaderMode.LIQUID_CHROME,
            envRotationDeg = 10f,
            rotYDeg = 18f,
            rotXDeg = 10f
        )
        val chromeRot140 = chromeRot0.copy(envRotationDeg = 150f)

        val bmpChrome0 = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        val bmpChrome140 = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(mesh, chromeRot0, 120, 120, dummyEnv, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpChrome0)
        Text3DPbrSession.renderMeshSoftwarePbr(mesh, chromeRot140, 120, 120, dummyEnv, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpChrome140)

        var chromeOpaqueCount = 0
        var chromeDiffSum = 0L
        var minChromeLum = 255
        var maxChromeLum = 0
        for (y in 10 until 110) {
            for (x in 10 until 110) {
                val p0 = bmpChrome0.getPixel(x, y)
                val p1 = bmpChrome140.getPixel(x, y)
                if (Color.alpha(p0) == 255) {
                    chromeOpaqueCount++
                    val lum = (Color.red(p0) + Color.green(p0) + Color.blue(p0)) / 3
                    if (lum < minChromeLum) minChromeLum = lum
                    if (lum > maxChromeLum) maxChromeLum = lum
                    chromeDiffSum += abs(Color.red(p0) - Color.red(p1)) +
                        abs(Color.green(p0) - Color.green(p1)) +
                        abs(Color.blue(p0) - Color.blue(p1))
                }
            }
        }
        assertTrue("Liquid Chrome must render opaque glyph pixels (count=$chromeOpaqueCount)", chromeOpaqueCount > 400)
        assertTrue("Liquid Chrome must span wide black-to-white mirror contrast (min=$minChromeLum, max=$maxChromeLum)", maxChromeLum - minChromeLum > 90)
        assertTrue("Dragging Env Rotation must sweep reflections visibly across Liquid Chrome (diff=$chromeDiffSum)", chromeDiffSum > 5000L)

        // 4. Verify Carved Chromatic Diamond renders translucent crystal interiors AND visible RGB chromatic dispersion
        val diamondState = Text3DStudioState(
            shaderMode = Text3DShaderMode.CARVED_DIAMOND,
            shaderUniforms = Text3DCustomShaderUniforms(
                diamondDispersion = 0.09f,
                diamondIor = 2.1f,
                diamondFacetSharpness = 0.90f,
                diamondClarity = 0.80f,
                diamondSparkle = 1.4f
            ),
            envRotationDeg = 28f,
            rotYDeg = 20f,
            rotXDeg = 12f
        )
        val bmpDiamond = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        Text3DPbrSession.renderMeshSoftwarePbr(mesh, diamondState, 120, 120, dummyEnv, null, null, Text3DZoneTextureAssets(), Text3DZoneTextureAssets(), bmpDiamond)

        var translucentDiamondPixels = 0
        var maxChromaticSplit = 0
        for (y in 10 until 110) {
            for (x in 10 until 110) {
                val p = bmpDiamond.getPixel(x, y)
                val a = Color.alpha(p)
                if (a > 40) {
                    if (a in 60..240) translucentDiamondPixels++
                    val r = Color.red(p); val g = Color.green(p); val b = Color.blue(p)
                    val split = maxOf(abs(r - g), abs(g - b), abs(r - b))
                    if (split > maxChromaticSplit) maxChromaticSplit = split
                }
            }
        }
        assertTrue("Carved Diamond must retain translucent crystal interiors for PNG export (translucent=$translucentDiamondPixels)", translucentDiamondPixels > 200)
        assertTrue("Carved Diamond must produce visible RGB chromatic dispersion along facets (maxSplit=$maxChromaticSplit)", maxChromaticSplit >= 20)

        // 5. Verify Chiseled Ridge 1-tap quick preset adapts bevelSegments per shader (2 for Diamond, 5 for Liquid Chrome)
        val diamondChiseled = Text3DStudioState(shaderMode = Text3DShaderMode.CARVED_DIAMOND, bevelEnabled = false, bevelSegments = 4)
            .applyChiseledRidgePreset()
        assertTrue(diamondChiseled.bevelEnabled)
        assertEquals(2, diamondChiseled.bevelSegments)
        assertEquals(0.035f, diamondChiseled.bevelSize, 0.0001f)

        val chromeChiseled = Text3DStudioState(shaderMode = Text3DShaderMode.LIQUID_CHROME, bevelEnabled = false, bevelSegments = 1)
            .applyChiseledRidgePreset()
        assertTrue(chromeChiseled.bevelEnabled)
        assertEquals(5, chromeChiseled.bevelSegments)
        assertEquals(0.035f, chromeChiseled.bevelSize, 0.0001f)

        // 6. Verify non-destructive JSON serialization round-trips shaderMode and all shaderUniforms
        val roundTripped = Text3DStudioState.fromJsonString(diamondState.toJsonString())
        assertEquals(Text3DShaderMode.CARVED_DIAMOND, roundTripped.shaderMode)
        assertEquals(diamondState.shaderUniforms, roundTripped.shaderUniforms)

        bmpChrome0.recycle(); bmpChrome140.recycle(); bmpDiamond.recycle()
        Text3DCustomShaders.disposeCache()
    }
}
