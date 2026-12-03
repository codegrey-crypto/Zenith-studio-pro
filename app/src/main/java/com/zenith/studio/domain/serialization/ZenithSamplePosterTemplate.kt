package com.zenith.studio.domain.serialization

/**
 * Sample multi-layered `.zenith` JSON poster template (`<320 LOC`).
 */
internal object ZenithSamplePosterTemplate {

    val SAMPLE_AI_POSTER_JSON: String = """
{
  "format": "ZenithProject",
  "version": "1.0",
  "name": "Cyber_Emerald_Quantum_Poster",
  "dpi": 300,
  "artboards": [
    {
      "id": "artboard_1",
      "name": "POSTER ARTBOARD",
      "width": 1080,
      "height": 1350,
      "background": "#050B09",
      "layers": [
        {
          "id": "bg_card",
          "name": "Obsidian Emerald Frame",
          "type": "shape",
          "visible": true,
          "locked": false,
          "opacity": 1.0,
          "blendMode": "normal",
          "transform": { "x": 540.0, "y": 675.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
          "geometry": { "type": "rounded_rect", "width": 1000.0, "height": 1270.0, "cornerRadius": 40.0 },
          "fill": {
            "type": "gradient",
            "color": "#0D261F",
            "opacity": 1.0,
            "gradientPattern": "linear",
            "gradientAngle": 135.0,
            "stops": [
              { "offset": 0.0, "color": "#040D0A" },
              { "offset": 0.5, "color": "#0D3328" },
              { "offset": 1.0, "color": "#071224" }
            ]
          },
          "effectsStack": [
            { "effect": "InnerShadow", "enabled": true, "color": "#22C55E", "distance": 0.0, "blur": 28.0, "angle": 135.0, "choke": 0.1, "opacity": 0.45 },
            { "effect": "Stroke", "enabled": true, "type": "outer", "width": 3.0, "cornerRadius": 40.0, "color": "#22C55E", "opacity": 0.85 },
            { "effect": "DropShadow", "enabled": true, "color": "#000000", "distance": 20.0, "blur": 32.0, "angle": 135.0, "opacity": 0.9 }
          ]
        },
        {
          "id": "hud_frame_outer",
          "name": "Cyber HUD Corner Frame",
          "type": "shape",
          "visible": true,
          "locked": false,
          "opacity": 0.75,
          "blendMode": "screen",
          "transform": { "x": 540.0, "y": 675.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
          "geometry": { "type": "hud_frame_2", "width": 920.0, "height": 1180.0, "cornerRadius": 16.0 },
          "fill": { "type": "none", "color": "#00E5FF", "opacity": 0.0 },
          "effectsStack": [
            { "effect": "Stroke", "enabled": true, "type": "outer", "width": 2.5, "cornerRadius": 16.0, "color": "#00E5FF", "opacity": 0.8 }
          ]
        },
        {
          "id": "persp_grid_deck",
          "name": "Perspective Tiled Horizon Deck",
          "type": "shape",
          "visible": true,
          "locked": false,
          "opacity": 0.82,
          "blendMode": "screen",
          "transform": { "x": 540.0, "y": 985.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
          "geometry": { "type": "rounded_rect", "width": 760.0, "height": 330.0, "cornerRadius": 20.0 },
          "fill": {
            "type": "gradient",
            "color": "#22C55E",
            "opacity": 0.85,
            "gradientPattern": "linear",
            "gradientAngle": 90.0,
            "stops": [
              { "offset": 0.0, "color": "#10B981" },
              { "offset": 1.0, "color": "#00E5FF" }
            ]
          },
          "perspective": {
            "enabled": true,
            "repeatMode": "repeat_tile",
            "repeatX": 3,
            "repeatY": 2,
            "corners": [
              { "index": 0, "x": 290.0, "y": 820.0 },
              { "index": 1, "x": 790.0, "y": 820.0 },
              { "index": 2, "x": 960.0, "y": 1140.0 },
              { "index": 3, "x": 120.0, "y": 1140.0 }
            ]
          },
          "effectsStack": [
            { "effect": "Stroke", "enabled": true, "type": "outer", "width": 2.0, "cornerRadius": 20.0, "color": "#FFFFFF", "opacity": 0.75 }
          ]
        },
        {
          "id": "bezier_neon_wave_1",
          "name": "Pen Tool Neon Plasma Wave",
          "type": "bezier",
          "visible": true,
          "locked": false,
          "opacity": 0.95,
          "blendMode": "screen",
          "transform": { "x": 540.0, "y": 640.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
          "geometry": { "type": "rectangle", "width": 920.0, "height": 420.0, "cornerRadius": 0.0 },
          "fill": {
            "type": "gradient",
            "color": "#00E5FF",
            "opacity": 1.0,
            "gradientPattern": "linear",
            "gradientAngle": 0.0,
            "stops": [
              { "offset": 0.0, "color": "#22C55E" },
              { "offset": 0.5, "color": "#00E5FF" },
              { "offset": 1.0, "color": "#A855F7" }
            ]
          },
          "bezier": {
            "closed": false,
            "autoSmooth": false,
            "strokeThickness": 7.0,
            "nodes": [
              { "x": 20.0,  "y": 340.0, "inX": 20.0,  "inY": 340.0, "outX": 200.0, "outY": 40.0  },
              { "x": 460.0, "y": 210.0, "inX": 300.0, "inY": 390.0, "outX": 620.0, "outY": 30.0  },
              { "x": 900.0, "y": 80.0,  "inX": 760.0, "inY": 360.0, "outX": 900.0, "outY": 80.0  }
            ]
          },
          "effectsStack": [
            { "effect": "DropShadow", "enabled": true, "color": "#00E5FF", "distance": 0.0, "blur": 24.0, "angle": 90.0, "opacity": 0.9 }
          ]
        },
        {
          "id": "dashed_tech_orbit",
          "name": "Hollow Dashed Orbit Ring",
          "type": "shape",
          "visible": true,
          "locked": false,
          "opacity": 0.9,
          "blendMode": "normal",
          "transform": { "x": 540.0, "y": 560.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": -20.0 },
          "geometry": { "type": "circle", "width": 520.0, "height": 520.0, "cornerRadius": 0.0 },
          "fill": { "type": "none", "color": "#00E5FF", "opacity": 0.0 },
          "effectsStack": [
            { "effect": "Stroke", "enabled": true, "type": "outer", "width": 3.5, "dashLength": 22.0, "dashGap": 14.0, "color": "#00E5FF", "opacity": 0.85 },
            { "effect": "DropShadow", "enabled": true, "color": "#00E5FF", "distance": 0.0, "blur": 18.0, "angle": 90.0, "opacity": 0.65 }
          ]
        },
        {
          "id": "center_halo",
          "name": "Solar Cyan Sweep Ring",
          "type": "shape",
          "visible": true,
          "locked": false,
          "opacity": 0.95,
          "blendMode": "normal",
          "transform": { "x": 540.0, "y": 560.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 15.0 },
          "geometry": { "type": "ring", "width": 410.0, "height": 410.0, "cornerRadius": 0.0 },
          "fill": {
            "type": "gradient",
            "color": "#00E5FF",
            "opacity": 1.0,
            "gradientPattern": "sweep",
            "gradientAngle": 0.0,
            "stops": [
              { "offset": 0.0, "color": "#22C55E" },
              { "offset": 0.5, "color": "#00E5FF" },
              { "offset": 1.0, "color": "#22C55E" }
            ]
          },
          "effectsStack": [
            { "effect": "DropShadow", "enabled": true, "color": "#00E5FF", "distance": 0.0, "blur": 28.0, "angle": 90.0, "opacity": 0.75 }
          ]
        },
        {
          "id": "center_star",
          "name": "3D Extruded Prism Star",
          "type": "shape",
          "visible": true,
          "locked": false,
          "opacity": 1.0,
          "blendMode": "normal",
          "transform": { "x": 540.0, "y": 560.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
          "geometry": { "type": "star", "width": 250.0, "height": 250.0, "cornerRadius": 0.0, "polygonEdges": 8, "starInnerRatio": 0.44 },
          "fill": {
            "type": "gradient",
            "color": "#FFD600",
            "opacity": 1.0,
            "gradientPattern": "radial",
            "stops": [
              { "offset": 0.0, "color": "#FFFBEB" },
              { "offset": 0.55, "color": "#FACC15" },
              { "offset": 1.0, "color": "#EA580C" }
            ]
          },
          "extrusion3D": {
            "enabled": true,
            "depth": 18.0,
            "bevel": 4.0,
            "lightAngle": 135.0,
            "rotationX": 10.0,
            "rotationY": -12.0,
            "rotationZ": 0.0,
            "color": "#7C2D12"
          },
          "effectsStack": [
            { "effect": "Stroke", "enabled": true, "type": "outer", "width": 3.5, "cornerRadius": 0.0, "color": "#FFFFFF", "opacity": 1.0 },
            { "effect": "DropShadow", "enabled": true, "color": "#000000", "distance": 14.0, "blur": 24.0, "angle": 135.0, "opacity": 0.85 }
          ]
        },
        {
          "id": "kicker_text",
          "name": "Top Kicker Header",
          "type": "text",
          "visible": true,
          "locked": false,
          "opacity": 1.0,
          "blendMode": "normal",
          "transform": { "x": 540.0, "y": 135.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
          "geometry": { "type": "rectangle", "width": 880.0, "height": 70.0, "cornerRadius": 0.0 },
          "fill": { "type": "solid", "color": "#22C55E", "opacity": 1.0 },
          "text": {
            "content": "GLOBAL VECTOR & MOTION CONFERENCE • 2026",
            "fontSize": 25.0,
            "fontFamily": "CODE_MONO",
            "fontAssetId": "gf_jetbrains_mono",
            "align": "center",
            "bold": true,
            "letterSpacing": 0.12
          }
        },
        {
          "id": "headline_text",
          "name": "Hero Poster Title",
          "type": "text",
          "visible": true,
          "locked": false,
          "opacity": 1.0,
          "blendMode": "normal",
          "transform": { "x": 540.0, "y": 245.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
          "geometry": { "type": "rectangle", "width": 940.0, "height": 150.0, "cornerRadius": 0.0 },
          "fill": {
            "type": "gradient",
            "color": "#FFFFFF",
            "opacity": 1.0,
            "gradientPattern": "linear",
            "gradientAngle": 90.0,
            "stops": [
              { "offset": 0.0, "color": "#FFFFFF" },
              { "offset": 1.0, "color": "#A7F3D0" }
            ]
          },
          "text": {
            "content": "ZENITH STUDIO",
            "fontSize": 92.0,
            "fontFamily": "BRUTALIST_HEAVY",
            "fontAssetId": "gf_bebas",
            "align": "center",
            "bold": true,
            "letterSpacing": 0.08,
            "glowRadius": 16.0,
            "glowColor": "#22C55E"
          },
          "effectsStack": [
            { "effect": "Stroke", "enabled": true, "type": "outer", "width": 2.5, "color": "#064E3B", "opacity": 0.9 },
            { "effect": "DropShadow", "enabled": true, "color": "#000000", "distance": 14.0, "blur": 22.0, "angle": 135.0, "opacity": 0.9 }
          ]
        },
        {
          "id": "footer_cta_pill",
          "name": "Footer CTA Pill",
          "type": "shape",
          "visible": true,
          "locked": false,
          "opacity": 0.95,
          "blendMode": "normal",
          "transform": { "x": 540.0, "y": 1220.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
          "geometry": { "type": "rounded_rect", "width": 780.0, "height": 76.0, "cornerRadius": 38.0 },
          "fill": { "type": "solid", "color": "#091E18", "opacity": 0.92 },
          "effectsStack": [
            { "effect": "Stroke", "enabled": true, "type": "outer", "width": 2.5, "cornerRadius": 38.0, "color": "#00E5FF", "opacity": 0.9 },
            { "effect": "DropShadow", "enabled": true, "color": "#000000", "distance": 8.0, "blur": 18.0, "angle": 135.0, "opacity": 0.8 }
          ]
        },
        {
          "id": "footer_cta_text",
          "name": "Footer Badge Text",
          "type": "text",
          "visible": true,
          "locked": false,
          "opacity": 1.0,
          "blendMode": "normal",
          "transform": { "x": 540.0, "y": 1220.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
          "geometry": { "type": "rectangle", "width": 760.0, "height": 64.0, "cornerRadius": 0.0 },
          "fill": { "type": "solid", "color": "#00E5FF", "opacity": 1.0 },
          "text": {
            "content": "DECLARATIVE AI GRAPHICS ENGINE • 4K ULTRA HD",
            "fontSize": 25.0,
            "fontFamily": "CYBER_DISPLAY",
            "fontAssetId": "gf_orbitron",
            "align": "center",
            "bold": true,
            "letterSpacing": 0.08
          }
        }
      ]
    }
  ]
}
""".trimIndent()
}
