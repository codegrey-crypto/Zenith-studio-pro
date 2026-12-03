package com.zenith.studio

import com.zenith.studio.data.models.BorderStrokeType
import com.zenith.studio.data.models.BrushCatalog
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerMaskMode
import com.zenith.studio.data.models.ProceduralShapeSchemas
import com.zenith.studio.data.models.ShadowTypeMode
import com.zenith.studio.data.models.ShadowZOrderMode
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TextPathMode
import com.zenith.studio.domain.serialization.ZenithAiSkillGuide
import com.zenith.studio.domain.serialization.ZenithJsonProjectParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkillGuideAndParserTest {

    @Test
    fun skillPrompt_coversAll92Shapes_allParameters_all18BlendModes_allEffects_andEditingFeatures() {
        val prompt = ZenithAiSkillGuide.SKILL_MD_PROMPT
        assertTrue("Prompt should be substantial", prompt.length > 15_000)

        // 1. All 92 parametric shapes and every single declared parameter key
        val allShapes = ShapeKind.catalogEntries
        assertEquals(92, allShapes.size)
        for (kind in allShapes) {
            val schema = ProceduralShapeSchemas.getSchemaFor(kind)
            assertTrue("Missing shapeId `${schema.shapeId}` in SKILL.md", prompt.contains("`${schema.shapeId}`"))
            for (param in schema.parameters) {
                assertTrue(
                    "Missing param `${param.key}` for shape `${schema.shapeId}` in SKILL.md",
                    prompt.contains("`${param.key}`")
                )
            }
        }

        // 2. All 18 blend modes
        assertEquals(18, LayerBlendMode.entries.size)
        for (mode in LayerBlendMode.entries) {
            val wire = mode.name.lowercase(Locale.US)
            assertTrue("Missing blend mode `$wire` in SKILL.md", prompt.contains("\"$wire\""))
        }

        // 3. All 7 shadow modes & 7 gradient patterns & 4 mask modes & 7 text path modes
        for (shadow in ShadowTypeMode.entries) {
            assertTrue("Missing shadow mode `${shadow.name}` in SKILL.md", prompt.contains("\"${shadow.name}\""))
        }
        for (pat in GradientPattern.entries) {
            assertTrue(
                "Missing gradient pattern `${pat.name.lowercase(Locale.US)}` in SKILL.md",
                prompt.contains("\"${pat.name.lowercase(Locale.US)}\"")
            )
        }
        for (mask in LayerMaskMode.entries) {
            assertTrue("Missing mask mode `${mask.id}` in SKILL.md", prompt.contains("\"${mask.id}\""))
        }
        for (pathMode in TextPathMode.entries) {
            assertTrue("Missing text path mode `${pathMode.id}` in SKILL.md", prompt.contains("\"${pathMode.id}\""))
        }

        // 4. All built-in & Pro FX catalog items
        val fxItems = FxCatalog.ALL_ITEMS.distinctBy { it.typeId }
        assertTrue("Expected >150 FX items", fxItems.size > 150)
        for (fx in fxItems) {
            assertTrue("Missing FX typeId `${fx.typeId}` in SKILL.md", prompt.contains("`${fx.typeId}`"))
        }

        // 5. All 41 brush presets
        assertEquals(41, BrushCatalog.ALL_AVAILABLE_BRUSHES.size)
        for (brush in BrushCatalog.ALL_AVAILABLE_BRUSHES) {
            assertTrue("Missing brush `${brush.name}` in SKILL.md", prompt.contains("`${brush.name}`"))
        }

        // 6. Dynamic artboard prompt wraps SKILL_MD_PROMPT cleanly
        val master = ZenithAiSkillGuide.buildMasterPromptForArtboard(1080, 1350, "VIP CONCERT")
        assertTrue(master.contains("width = 1080"))
        assertTrue(master.contains("height = 1350"))
        assertTrue(master.contains("VIP CONCERT"))
        assertTrue(master.contains("`smart_rectangle`"))
    }

    @Test
    fun jsonParser_importsFullFeatureSetDocumentedInSkillFile() {
        val json = """
            {
              "name": "VIP Ticket Skill Verification",
              "artboard": {
                "width": 1080,
                "height": 1350,
                "background": "#050B09"
              },
              "layers": [
                {
                  "id": "grp_main",
                  "name": "Ticket Group",
                  "type": "group",
                  "isGroupExpanded": false
                },
                {
                  "id": "layer_ticket",
                  "name": "Smart Ticket",
                  "type": "shape",
                  "parentGroupId": "grp_main",
                  "alphaLock": true,
                  "blendMode": "linear_dodge",
                  "maskMode": "subtract",
                  "transform": {
                    "x": 540.0,
                    "y": 675.0,
                    "width": 840.0,
                    "height": 340.0,
                    "pivotX": 0.25,
                    "pivotY": 0.75,
                    "mesh": {
                      "enabled": true,
                      "cols": 4,
                      "rows": 4,
                      "smoothness": 85.0,
                      "nodeOffsets": {
                        "2_2": { "x": 0.12, "y": -0.06 }
                      }
                    }
                  },
                  "geometry": {
                    "type": "smart_rectangle",
                    "width": 840.0,
                    "height": 340.0,
                    "shapeParams": {
                      "cornersLinked": false,
                      "tlRadius": 28.0,
                      "tlStyle": "scoop",
                      "notchLeft": true,
                      "notchRight": true,
                      "notchShape": "vcut",
                      "notchRadius": 22.0,
                      "perfRight": 1,
                      "toothStyle": "zigzag",
                      "toothCount": 12,
                      "stubEnabled": true,
                      "stubRenderMode": "overlay",
                      "stubPosition": 72.0
                    }
                  },
                  "fill": {
                    "type": "gradient",
                    "gradientPattern": "diamond",
                    "radialOuterRadiusRatio": 1.4,
                    "sweepSmoothSeam": true,
                    "stops": [
                      { "offset": 0.0, "color": "#064E3B", "opacity": 1.0 },
                      { "offset": 1.0, "color": "#10B981", "opacity": 0.0 }
                    ]
                  },
                  "shapeTexture": {
                    "enabled": true,
                    "assetUri": "content://zenith/paper_grain.png",
                    "scalePct": 140.0,
                    "opacityPct": 65.0
                  },
                  "borderShadows": [
                    {
                      "id": "bs_center_border",
                      "name": "Center Border",
                      "enableBorder": true,
                      "borderType": "CENTER",
                      "borderWidth": 10.0,
                      "borderColor": "#10B981",
                      "enableShadow": true,
                      "shadowType": "LONG_SHADOW",
                      "shadowZOrder": "OVER_BORDER",
                      "longShadowSize": 0.35,
                      "longShadowAngleDegrees": 135.0,
                      "longShadowFade": 0.5
                    },
                    {
                      "id": "bs_retro",
                      "name": "Retro Block",
                      "enableBorder": false,
                      "enableShadow": true,
                      "shadowType": "RETRO_BLOCK",
                      "retroOffsetX": 18.0,
                      "retroOffsetY": 16.0,
                      "retroConnectCorners": false
                    }
                  ],
                  "threeD": {
                    "enabled": true,
                    "extrusionDepth": 42.0,
                    "extrusionAngle": 120.0,
                    "bevelWidth": 6.0,
                    "specularIntensity": 0.85,
                    "color": "#00E5FF"
                  },
                  "effectsStack": [
                    {
                      "typeId": "reeded_glass",
                      "enabled": true,
                      "intensity": 0.9,
                      "blendMode": "overlay",
                      "params": { "flute_count": 32.0, "refraction": 28.0 }
                    },
                    {
                      "typeId": "inner_glow",
                      "enabled": true,
                      "intensity": 0.8,
                      "blendMode": "color_dodge",
                      "colorHex": "#FF00AA",
                      "params": { "size": 36.0, "color_opacity": 85.0 }
                    }
                  ]
                },
                {
                  "id": "layer_headline",
                  "name": "Headline",
                  "type": "text",
                  "transform": { "x": 540.0, "y": 220.0, "width": 900.0, "height": 140.0 },
                  "text": {
                    "content": "ADMIT ONE VIP",
                    "fontSize": 72.0,
                    "fontFamily": "Montserrat",
                    "fontWeight": 800,
                    "textPathMode": "studio_shape",
                    "textPathShapeKind": "starburst",
                    "spans": [
                      {
                        "start": 10,
                        "end": 13,
                        "color": "#F59E0B",
                        "isGradient": true,
                        "gradientEndColor": "#EF4444",
                        "bold": true,
                        "underline": true
                      }
                    ]
                  }
                },
                {
                  "id": "layer_photo",
                  "name": "Poster Photo",
                  "type": "image",
                  "source": { "url": "content://zenith/hero.png" },
                  "imageAdjust": {
                    "cropLeft": 0.1,
                    "brightness": 0.2,
                    "contrast": 1.3,
                    "saturation": 1.15,
                    "chromaKeyEnabled": true,
                    "chromaKeyTolerance": 0.35
                  }
                }
              ]
            }
        """.trimIndent()

        val doc = ZenithJsonProjectParser.parseZenithJson(json, StudioDocument())
        assertNotNull("JSON document should parse cleanly", doc)
        val layers = doc!!.activeArtboard.layers
        assertEquals(4, layers.size)

        val ticket = layers[1]
        assertEquals(ShapeKind.SMART_RECTANGLE, ticket.shapeKind)
        assertEquals("grp_main", ticket.parentGroupId)
        assertTrue(ticket.alphaLock)
        assertEquals(LayerBlendMode.LINEAR_DODGE, ticket.blendMode)
        assertEquals(LayerMaskMode.SUBTRACT_CUTOUT, ticket.maskMode)
        assertEquals(0f, ticket.shapeParams["cornersLinked"] ?: -1f, 0.01f)
        assertEquals(2f, ticket.shapeParams["tlStyle"] ?: -1f, 0.01f) // scoop
        assertEquals(1f, ticket.shapeParams["notchShape"] ?: -1f, 0.01f) // vcut
        assertEquals(1f, ticket.shapeParams["toothStyle"] ?: -1f, 0.01f) // zigzag
        assertEquals(1f, ticket.shapeParams["stubRenderMode"] ?: -1f, 0.01f) // overlay
        assertEquals(GradientPattern.DIAMOND, ticket.fill.gradientPattern)
        assertEquals(1.4f, ticket.fill.radialOuterRadiusRatio, 0.01f)
        assertTrue(ticket.fill.sweepSmoothSeam)
        assertTrue(ticket.shapeTexture.enabled)
        assertEquals(140f, ticket.shapeTexture.scalePct, 0.01f)
        assertTrue(ticket.transform.mesh.enabled)
        assertEquals(4, ticket.transform.mesh.cols)
        assertEquals(0.12f, ticket.transform.mesh.offsetAt(2, 2).x, 0.001f)

        assertEquals(2, ticket.borderShadows.size)
        val bs0 = ticket.borderShadows[0]
        assertEquals(BorderStrokeType.CENTER, bs0.resolvedBorderPlacement())
        assertEquals(ShadowTypeMode.LONG_SHADOW, bs0.shadowType)
        assertEquals(ShadowZOrderMode.OVER_BORDER, bs0.shadowZOrder)
        assertEquals(0.35f, bs0.longShadowSize, 0.01f)
        val bs1 = ticket.borderShadows[1]
        assertEquals(ShadowTypeMode.RETRO_BLOCK, bs1.shadowType)
        assertEquals(18f, bs1.retroOffsetX, 0.01f)
        assertEquals(false, bs1.retroConnectCorners)

        assertTrue(ticket.threeD.enabled)
        assertEquals(42f, ticket.threeD.extrusionDepth, 0.01f)
        assertEquals(120f, ticket.threeD.extrusionAngle, 0.01f)
        assertEquals(6f, ticket.threeD.bevelWidth, 0.01f)

        assertEquals(2, ticket.fxStack.size)
        assertEquals("reeded_glass", ticket.fxStack[0].typeId)
        assertEquals(LayerBlendMode.OVERLAY, ticket.fxStack[0].blendMode)
        assertEquals("inner_glow", ticket.fxStack[1].typeId)
        assertEquals(LayerBlendMode.COLOR_DODGE, ticket.fxStack[1].blendMode)
        assertEquals(0xFFFF00AAL, ticket.fxStack[1].accentColorArgb)
        assertEquals(255f, ticket.fxStack[1].params["color_r"] ?: 0f, 0.01f)
        assertEquals(170f, ticket.fxStack[1].params["color_b"] ?: 0f, 0.01f)

        val headline = layers[2]
        assertEquals(TextPathMode.STUDIO_SHAPE, headline.textPathMode)
        assertEquals(ShapeKind.STARBURST, headline.textPathShapeKind)
        assertEquals(1, headline.spans.size)
        assertEquals(10, headline.spans[0].start)
        assertEquals(13, headline.spans[0].end)
        assertTrue(headline.spans[0].isGradient)
        assertTrue(headline.spans[0].isUnderlined)

        val photo = layers[3]
        assertEquals(0.1f, photo.imageAdjust.cropLeft, 0.01f)
        assertEquals(1.3f, photo.imageAdjust.contrast, 0.01f)
        assertTrue(photo.imageAdjust.chromaKeyEnabled)
    }
}
