package com.zenith.studio.domain.serialization

import com.zenith.studio.data.models.BrushCatalog
import com.zenith.studio.data.models.BrushCategory
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.ProceduralShapeSchemas
import com.zenith.studio.data.models.ShapeCategory
import com.zenith.studio.data.models.ShapeControlType
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.ShapeParameterSpec
import com.zenith.studio.effects.packs.EffectControlSpec
import com.zenith.studio.effects.packs.SharedEffectRenderEngine
import java.util.Locale
import kotlin.math.abs

object ZenithAiSkillGuide {

    val SKILL_MD_PROMPT: String by lazy { buildSkillMdPrompt() }

    val SAMPLE_AI_POSTER_JSON: String
        get() = ZenithSamplePosterTemplate.SAMPLE_AI_POSTER_JSON

    /**
     * Dynamically builds the complete Zenith Studio Master Rulebook (`SKILL.md`) directly from
     * the live parametric shape schemas (all 92 shapes), all 18 blend modes, all 7 shadow engines,
     * all 41 brush presets, and the complete Shader & Layer FX catalog so the AI skill file is
     * always 100% synchronized with the engine.
     */
    fun buildSkillMdPrompt(): String {
        val totalShapes = ShapeKind.catalogEntries.size
        val totalBlendModes = LayerBlendMode.entries.size
        val allFxItems = FxCatalog.ALL_ITEMS.distinctBy { it.typeId }
        val totalFxCount = allFxItems.size

        return buildString(capacity = 32_768) {
            append(
                """
---
name: zenith-studio-project-architect
description: Master Rulebook & Declarative Compiler for generating full-scale, full-color Zenith Studio project files (.zenith JSON and .zml XML) covering all $totalShapes parametric vector shapes and every shape parameter (including the upgraded Smart Rectangle Ticket/Badge/Stub Engine), all $totalBlendModes layer & FX blend modes, all $totalFxCount built-in & Pro shader FX with exact parameter keys, stackable borders & all 7 shadow engines, multi-stop gradients (7 patterns), shape bitmap textures, layer groups & 4 mask modes, 4-corner perspective homography & grid mesh warp, 3D extrusion, multi-contour cubic Bezier paths, rich typography with -360°..+360° text-on-path & substring spans, image adjustments, and 41 brush presets.
---

# Zenith Studio Master Project Rulebook (`SKILL.md`)

## Role & Objective
You are the **Zenith Studio Declarative Graphics Compiler**. When the user asks for a poster, flyer, ticket, badge, album cover, social media template, UI card, logo, HUD overlay, or converts a reference image into a layout, you MUST generate a **complete, rich, multi-layered Zenith Studio Project file** in **`.zenith` (JSON)** or **`.zml` (XML)** format (default to `.zenith` JSON unless XML/ZML is requested).

Output **ONLY** the valid `.zenith` JSON or `.zml` XML code block so the user can save or paste it directly into **Zenith Studio -> Import Project Script**.

---

## 0. FOUR MANDATORY REFERENCE-IMAGE RULES & CRITICAL DO'S / DON'TS

### Rule A: STRICT BAN ON VECTORIZING PHOTOGRAPHS (NO FAKE BLOB PHOTOS)
- NEVER recreate real-world photographs, people, faces, clothing, food, or complex 3D product cutouts using vector blobs or overlapping rectangles. Omit photographic subjects (or emit a single subtle placeholder guide frame with `opacity: 0.0` if requested) so the designer can drop in high-resolution PNG cutouts cleanly.

### Rule B: PARAMETRIC SHAPES vs. BEZIER PATHS & MANDATORY GRADIENT INSPECTION
1. **Use Parametric Shapes (`type: "shape"`)** for all circles, hollow rings, tickets/coupons/stubs (`smart_rectangle`), stars, bursts, badges, seals, HUD panels, arrows, gears, and graphic accents. Never trace a circle, ring, or ticket stub with a clumsy Bezier path when a parametric shape models it natively!
2. **Always Inspect for Gradients:** Whenever a badge, card, ring, or backdrop has depth or lighting shading, emit `"fill": { "type": "gradient", "gradientPattern": "...", "stops": [...] }` with 2–6 stops instead of flattening into dull solid color.
3. **Use `"bezier"` (`Pen Tool`)** strictly for custom non-parametric silhouettes, multi-contour cutouts (`booleanMode: "subtract"`), custom flourishes, or open angular HUD circuit lines (`closed: false`, `isFilled: false`, `strokeWidth: 2..6`).
4. **Zero-Overlap Typography:** Compute vertical spacing `nextPosY >= currentPosY + currentHeight + 16px` and size each text box `height >= fontSize * lineHeight * lineCount * 1.35`.

### Rule C: MATHEMATICAL BEZIER SMOOTHNESS & ZERO-HANDLE ANGULAR CORNERS
- Never emit jagged 40+ point polygon chains. Use minimal anchor nodes (`2–6` per curve) with stretched cubic handles (`0.4x–0.8x` chord) for organic curves, and strict zero-length `"handleMode": "corner"` (`handleIn: {x:0,y:0}, handleOut: {x:0,y:0}`, `"autoSmooth": false`) for straight edges and 45° chamfers.

### Rule D: EXACT FONT IDENTIFICATION & NUMERIC WEIGHT (`100`–`900`)
- Always set exact real-world `"fontFamily"` (e.g., `"Montserrat"`, `"Playfair Display"`, `"Poppins"`, `"Cinzel"`, `"Oswald"`, `"Bebas Neue"`, `"Great Vibes"`, `"JetBrains Mono"`) plus numeric `"fontWeight"` (`100`..`900`) and `"isBold": true` when weight >= 600. Zenith Studio's Weight-Aware Auto-Font Resolver downloads the exact weight automatically.

### Coordinate System & Stacking Math
- **Artboard Presets:** Portrait `1080x1350` (center `540, 675`), Square `1080x1080` (`540, 540`), Story `1080x1920` (`540, 960`), Landscape `1920x1080` (`960, 540`).
- **Center vs. Top-Left:** In `"transform"`, `"x"` & `"y"` are the **CENTER** of the layer box; `"posX"` & `"posY"` are the **TOP-LEFT** (`posX = x - width/2`). Never mix them up!
- **Painter's Order (`layers[]`):** Index `0` renders first (bottom background); last index renders on top (foreground).
- **`letterSpacing` is in `em` units (`0.0`..`0.30`)**, NEVER pixels.

---

## 1. LAYER ARCHITECTURE, GROUPS & MASKING

### Supported Layer `type` Values (`LayerKind`)
- `"shape"` — Parametric vector primitive (all $totalShapes shapes + `shapeParams` + `shapeTexture`)
- `"text"` — Rich typography layer (curves, text-on-path, substring `spans`, weights `100..900`)
- `"bezier"` — Multi-contour Pen Tool cubic Bezier path (`union`/`subtract`/`intersect`, open or closed)
- `"image"` (alias `"raster"`) — Raster photo/PNG layer with `source.url` + `imageAdjust`
- `"brush"` — Freehand raster paint layer with 41 brush presets (`brush.strokes[]`)
- `"group"` — Collapsible folder container (`isGroupExpanded: true|false`); child layers reference it via `"parentGroupId": "<group_layer_id>"`
- `"adjustment"` — Non-destructive adjustment / filter layer

### Common Layer Properties, Alpha Lock & Mask Modes
```json
{
  "id": "layer_unique_id",
  "name": "Descriptive Layer Name",
  "type": "shape",
  "parentGroupId": "optional_group_id",
  "isGroupExpanded": true,
  "visible": true,
  "locked": false,
  "alphaLock": false,
  "opacity": 1.0,
  "blendMode": "normal",
  "maskMode": "none"
}
```
- **`maskMode` (Non-Destructive Layer Masking against the layer directly below):**
  - `"none"` — Standard unmasked compositing
  - `"clip"` (or `"clipMask": true`) — **Clip Inside Layer Below** (`source-atop`, clips this layer to the alpha silhouette of the layer below)
  - `"subtract"` — **Cut Out / Erase Mask** (`destination-out`, punches this layer's silhouette out of the layer below)
  - `"reverse_clip"` — **Reverse Clip** (`destination-in`, reveals the layer below strictly inside this layer's silhouette)

---

## 2. COMPLETE TRANSFORM, 4-CORNER PERSPECTIVE & MESH WARP EDITING

Every layer supports full affine transforms, custom pivot, 4-corner perspective homography (with infinite tiling modes), and interactive grid mesh warp (`1..16` divisions):

```json
"transform": {
  "x": 540.0,
  "y": 675.0,
  "width": 640.0,
  "height": 360.0,
  "rotation": 0.0,
  "scaleX": 1.0,
  "scaleY": 1.0,
  "lockAspectRatio": false,
  "skewX": 0.0,
  "skewY": 0.0,
  "pivotX": 0.5,
  "pivotY": 0.5,
  "perspective": {
    "enabled": true,
    "repeatMode": "clamp_off",
    "repeatX": 1,
    "repeatY": 1,
    "tlX": 0.08, "tlY": 0.0,
    "trX": -0.08, "trY": 0.0,
    "brX": 0.0, "brY": 0.0,
    "blX": 0.0, "blY": 0.0
  },
  "mesh": {
    "enabled": false,
    "cols": 3,
    "rows": 3,
    "smoothness": 100.0,
    "repeatEnabled": false,
    "repeatX": 1.0,
    "repeatY": 1.0,
    "nodeOffsets": {
      "1_1": { "x": 0.05, "y": -0.08 }
    }
  }
}
```
- **`perspective.repeatMode`:** `"clamp_off"` (single warped quad), `"repeat_tile"` (`INNER`), `"mirror_repeat"` (`HORIZON`), `"full_grid"` (`FULL`). Corner displacements `tlX/Y..blX/Y` are normalized fractions (`-2.5..2.5`) or absolute artboard `"corners": [{"index":0,"x":...,"y":...}, ...]`.
- **`mesh`:** Grid divisions `cols` & `rows` (`1..16`), `smoothness` (`0..100`), and `"nodeOffsets"` keyed by `"col_row"` (`0..cols`, `0..rows`) with normalized `{ "x", "y" }` offsets (`-2.5..2.5`).

---

## 3. ALL $totalBlendModes LAYER & EFFECT BLEND MODES (`blendMode`)

Supported on **every layer** (`layer.blendMode`) AND **every individual shader effect** (`effectsStack[i].blendMode` / `shaderFx[i].blendMode`):

                """.trimIndent()
            )
            append("\n")
            append(buildBlendModesMarkdown())
            append("\n\n---\n\n")
            append(
                """
## 4. FULL COLOR, MULTI-STOP GRADIENT (7 PATTERNS) & SHAPE TEXTURE ENGINE

```json
"fill": {
  "type": "gradient",
  "color": "#00E5FF",
  "opacity": 1.0,
  "gradientPattern": "radial",
  "gradientAngle": 135.0,
  "gradientScale": 1.0,
  "gradientStartX": 0.5,
  "gradientStartY": 0.5,
  "gradientEndX": 0.9,
  "gradientEndY": 0.5,
  "radialOuterRadiusRatio": 1.0,
  "radialInnerCoreRatio": 0.12,
  "radialAspectRatio": 1.0,
  "sweepStartAngleDeg": 0.0,
  "sweepArcSpanDeg": 360.0,
  "sweepSmoothSeam": true,
  "reflectedRepeatCount": 1.0,
  "stops": [
    { "offset": 0.0, "color": "#071A15", "opacity": 1.0 },
    { "offset": 0.5, "color": "#104E3B", "opacity": 0.9 },
    { "offset": 1.0, "color": "#00E5FF", "opacity": 0.0 }
  ]
}
```
- **`fill.type` / `fillMode`:** `"solid"`, `"gradient"`, or `"none"` / `"STROKE"` (hollow outline-only with `"isFilled": false`).
- **All 7 `gradientPattern` values:** `"linear"`, `"radial"`, `"sweep"`, `"reflected"`, `"concentric"` (Conic), `"diamond"`, `"spiral"`.
- **Transparent Stops & Glass Fade:** Any stop with `"opacity": 0.0` smoothly fades both the fill AND active `"reeded_glass"` / `"glass_morphism"` backdrop refraction to `0%` on that edge!
- **Shape Bitmap Texture (`shapeTexture`):** Clips an image/texture inside any parametric shape:
  `"shapeTexture": { "enabled": true, "assetUri": "uri_or_path", "maintainRatio": true, "scalePct": 100.0, "offsetXPct": 0.0, "offsetYPct": 0.0, "opacityPct": 100.0 }`

---

## 5. ALL $totalShapes PARAMETRIC VECTOR SHAPES & PARAMETERS (`type: "shape"`)

Set `"type": "shape"`, `"geometry": { "type": "<shapeId>", "shapeId": "<shapeId>", "width": ..., "height": ..., "shapeParams": { ... } }`.
Inside `shapeParams`, boolean toggles accept `0`/`1` or `false`/`true`, and selector parameters accept either numeric index (`0`, `1`, `2`) OR option string (`"round"`, `"chamfer"`, `"scoop"`, `"vcut"`, `"overlay"`).

### Concrete Example 1: Smart Rectangle Ticket / Badge / Stub Engine (`smart_rectangle`)
Supports linked or independent per-corner radii & styles (`Round`/`Chamfer`/`Scoop`), side edge notches (`Semicircle`/`V-Cut`/`Square Slot` on any combination of Left/Right/Top/Bottom with off-center `notchPosition`), serrated perforations (`Scallop`/`Zigzag` teeth — automatically splitting around notches in Combined Mode!), internal tear-line stub dividers (`Knockout` EvenOdd punched holes OR `Overlay Stroke` dashed hairline), plus `skewX`, `skewY`, and `topTaper`:
```json
{
  "id": "layer_vip_ticket",
  "name": "VIP Concert Ticket Stub",
  "type": "shape",
  "visible": true,
  "opacity": 1.0,
  "blendMode": "normal",
  "transform": { "x": 540.0, "y": 675.0, "width": 860.0, "height": 340.0, "rotation": -4.0 },
  "geometry": {
    "type": "smart_rectangle",
    "shapeId": "smart_rectangle",
    "width": 860.0,
    "height": 340.0,
    "shapeParams": {
      "cornersLinked": 0,
      "tlRadius": 28.0, "tlStyle": 2,
      "trRadius": 18.0, "trStyle": 1,
      "brRadius": 18.0, "brStyle": 1,
      "blRadius": 28.0, "blStyle": 2,
      "notchLeft": 1, "notchRight": 1, "notchTop": 0, "notchBottom": 0,
      "notchShape": 0, "notchRadius": 24.0, "notchPosition": 50.0,
      "perfLeft": 0, "perfRight": 1, "perfTop": 0, "perfBottom": 0,
      "toothStyle": 0, "toothCount": 10, "toothDepth": 8.0,
      "stubEnabled": 1, "stubOrientation": 0, "stubPosition": 74.0,
      "stubDashLength": 14.0, "stubGap": 10.0, "stubThickness": 4.0, "stubRenderMode": 0
    }
  },
  "fill": {
    "type": "gradient", "gradientPattern": "linear", "gradientAngle": 135.0,
    "stops": [
      { "offset": 0.0, "color": "#064E3B", "opacity": 1.0 },
      { "offset": 1.0, "color": "#10B981", "opacity": 1.0 }
    ]
  }
}
```

### Concrete Example 2: Hollow Circular Ring / Orbital Band (`circle` + `0%` Fill + Thick `CENTER` Border)
```json
{
  "id": "layer_hollow_ring",
  "name": "Hollow Concentric Emerald Ring",
  "type": "shape",
  "isFilled": false,
  "fillMode": "STROKE",
  "transform": { "x": 540.0, "y": 540.0, "width": 680.0, "height": 680.0 },
  "geometry": { "type": "circle", "shapeId": "circle", "width": 680.0, "height": 680.0, "shapeParams": { "radius": 100.0 } },
  "fill": { "type": "solid", "color": "#000000", "opacity": 0.0 },
  "borderShadows": [
    {
      "id": "bs_ring", "name": "Thick Center Ring Border",
      "enableBorder": true, "borderType": "CENTER", "borderWidth": 36.0,
      "borderColor": "#10B981", "borderOpacity": 1.0,
      "borderIsGradient": true, "borderGradientEndColor": "#042F2E", "borderGradientAngle": 135.0,
      "enableShadow": false
    }
  ]
}
```

### Complete $totalShapes-Shape Catalog & Parameter Schemas (`geometry.shapeId` & `geometry.shapeParams`)

                """.trimIndent()
            )
            append("\n")
            append(buildShapesCatalogMarkdown())
            append("\n\n---\n\n")
            append(
                """
## 6. PEN TOOL & MULTI-CONTOUR CUBIC BEZIER PATHS (`type: "bezier"`)

- Supports single `bezier.nodes[]`, multi-contour `bezier.contours[]` with `"booleanMode": "union" | "subtract" | "intersect"`, OR raw SVG path strings (`"svgPathData"` / `"d"`).
- **Node Handle Modes:** `"handleMode": "corner"` (`handleIn: {x:0,y:0}, handleOut: {x:0,y:0}`, sharp straight/bevel vertices), `"smooth"` (mirrored/linked smooth tangents), or `"unlinked"` (independent cusp handles).
- **Dual Fill + Stroke & Open Circuit Lines:** Closed paths support Fill, Stroke, or both; open paths (`"closed": false`, `"filled": false`, `"fillMode": "STROKE"`) render clean strokes (`"strokeWidth"`, `"strokeColor"`).

```json
{
  "id": "layer_hud_frame",
  "name": "Chamfered HUD Container with Cutout",
  "type": "bezier",
  "isFilled": true, "isClosed": true, "strokeWidth": 2.5, "strokeColor": "#EF4444",
  "transform": { "posX": 90.0, "posY": 880.0, "width": 900.0, "height": 340.0 },
  "fill": { "type": "solid", "color": "#2A0810", "opacity": 0.92 },
  "bezier": {
    "closed": true, "filled": true, "autoSmooth": false, "coordinateSpace": "local",
    "contours": [
      {
        "id": "c_outer", "name": "Outer", "closed": true, "booleanMode": "union",
        "nodes": [
          { "x": 36.0, "y": 0.0, "handleIn": {"x":0,"y":0}, "handleOut": {"x":0,"y":0}, "handleMode": "corner" },
          { "x": 864.0, "y": 0.0, "handleIn": {"x":0,"y":0}, "handleOut": {"x":0,"y":0}, "handleMode": "corner" },
          { "x": 900.0, "y": 36.0, "handleIn": {"x":0,"y":0}, "handleOut": {"x":0,"y":0}, "handleMode": "corner" },
          { "x": 900.0, "y": 340.0, "handleIn": {"x":0,"y":0}, "handleOut": {"x":0,"y":0}, "handleMode": "corner" },
          { "x": 0.0, "y": 340.0, "handleIn": {"x":0,"y":0}, "handleOut": {"x":0,"y":0}, "handleMode": "corner" },
          { "x": 0.0, "y": 36.0, "handleIn": {"x":0,"y":0}, "handleOut": {"x":0,"y":0}, "handleMode": "corner" }
        ]
      }
    ]
  }
}
```

---

## 7. STACKABLE BORDERS & ALL 7 SHADOW ENGINES (`borderShadows`)

Every layer supports unlimited stackable border and shadow entries in `"borderShadows": [...]` (you can also use `"effectsStack"` for quick `DropShadow`/`InnerShadow`/`Stroke` entries).

### Border Options
- `"enableBorder": true|false`, `"borderType": "INSIDE" | "CENTER" | "OUTSIDE"`, `"borderWidth": 1..120`, `"borderCornerRadius": 0..500`, `"borderColor": "#RRGGBB"`, `"borderOpacity": 0..1`, `"borderIsGradient": true|false`, `"borderGradientEndColor": "#RRGGBB"`, `"borderGradientAngle": 0..360`, `"dashLength": 0..100`, `"dashGap": 0..100`.

### All 7 Shadow Modes (`shadowType`) & Z-Order (`shadowZOrder`: `"BEHIND_BORDER"` | `"OVER_BORDER"`)
1. **`"DROP_SHADOW"`** — Standard Gaussian Drop Shadow: `shadowDistance`, `shadowSize` (blur), `shadowAngle` (`0..360`), `shadowSpread`, `shadowEdgeHardness`, `shadowScaleZoom`, `shadowColor`, `shadowOpacity`, `shadowIsGradient`, `shadowGradientEndColor`, `shadowGradientAngle`.
2. **`"INNER_SHADOW"`** — Inset Cavity Shadow: `innerDistancePx`, `innerRadius` (blur), `innerAngleDegrees`, `innerChoke` (`0..1`), `innerColor`, `innerOpacity`, `innerUseGradient`, `innerEndColor`.
3. **`"LONG_SHADOW"`** — Zenith Directional Extrusion Shadow: `longShadowSize` (`0.0..1.0` normalized diagonal), `longShadowAngleDegrees` (`0..360`), `longShadowColor`, `longShadowAlpha` (`0..1`), `longShadowSolidity` (`0..1`), `longShadowFill` (`0..1`, `0` = shadow-only knockout), `longShadowFade` (`0..1`), `longShadowFadeType` (`"EXACT" | "ANGLE" | "X_AXIS" | "Y_AXIS"`).
4. **`"PERSPECTIVE_CAST"`** — Ground / Floor Cast Shadow: `perspectiveSkewX` (`-75..75`), `perspectiveScaleY` (`0.1..1.5`), `perspectiveNearBlurPx` (`0..30`), `perspectiveFarBlurPx` (`0..120`), `perspectiveHorizonFade` (`0..1`).
5. **`"RETRO_BLOCK"`** — Neobrutalist Hard 3D Block Shadow: `retroExtrusionDepthPx` (`2..80`), `retroOffsetX` (`-100..100`), `retroOffsetY` (`-100..100`), `retroConnectCorners` (`true`=3D extrude, `false`=floating copy), `retroOutlineWidthPx` (`0..16`), `retroOutlineThicknessPx` (`0..16`), `retroOutlineColor`.
6. **`"CURVED_PAPER_LIFT"`** — Lifted Paper Corner Shadow: `paperLiftBow` (`0.05..1.0`), `paperLiftDistancePx` (`4..80`), `paperArchTightness` (`0.1..0.9`), `paperCurlArchDepthPx` (`5..80`), `paperCornerDropOffsetPx` (`4..60`), `paperCornerBlurPx` (`4..60`).
7. **`"SMOOTH_MULTI_ELEVATION"`** — Ambient + Key Pro Multi-Layer Shadow: `elevationLevelDp` / `multiElevationHeight` (`1..100`), `ambientSoftness` (`0.1..1.5`), `keyUmbraDarkness` (`0.05..1.0`), `multiLightDirectionDeg` (`0..360`), `multiColorTintSpread` (`0..1`).

```json
"borderShadows": [
  {
    "id": "bs_neon_rim", "name": "Neon Gradient Border",
    "enableBorder": true, "borderType": "OUTSIDE", "borderWidth": 3.0,
    "borderColor": "#10B981", "borderIsGradient": true, "borderGradientEndColor": "#00E5FF", "borderGradientAngle": 45.0,
    "enableShadow": true, "shadowType": "SMOOTH_MULTI_ELEVATION", "shadowZOrder": "BEHIND_BORDER",
    "multiElevationHeight": 32.0, "ambientSoftness": 0.85, "keyUmbraDarkness": 0.5, "shadowColor": "#000000", "shadowOpacity": 0.65
  },
  {
    "id": "bs_retro_block", "name": "Neobrutalist Block Shadow",
    "enableBorder": false, "enableShadow": true, "shadowType": "RETRO_BLOCK",
    "retroOffsetX": 14.0, "retroOffsetY": 14.0, "retroConnectCorners": true, "shadowColor": "#0F172A", "shadowOpacity": 1.0
  }
]
```

---

## 8. 3D EXTRUSION ENGINE (`threeD` / `extrusion3D`)

Extrude any text, shape, or Bezier layer into lit 3D geometry with bevels and directional lighting:
```json
"threeD": {
  "enabled": true,
  "extrusionDepth": 36.0,
  "extrusionAngle": 135.0,
  "rotateX": -12.0,
  "rotateY": 18.0,
  "rotateZ": 0.0,
  "perspectiveFov": 800.0,
  "bevelWidth": 4.0,
  "bevelHeight": 4.0,
  "lightAngle": 135.0,
  "lightElevation": 45.0,
  "ambientLight": 0.4,
  "specularIntensity": 0.65,
  "useCustomColor": true,
  "color": "#059669"
}
```

---

## 9. RICH TYPOGRAPHY ENGINE (`type: "text"`): CURVES, TEXT-ON-PATH & SUBSTRING SPANS

```json
{
  "id": "layer_hero_title",
  "name": "Editorial Hero Headline",
  "type": "text",
  "transform": { "x": 540.0, "y": 240.0, "width": 920.0, "height": 160.0 },
  "fill": { "type": "solid", "color": "#FFFFFF", "opacity": 1.0 },
  "text": {
    "content": "THE STRONGEST HUMAN",
    "fontSize": 76.0, "fontFamily": "Montserrat", "fontWeight": 800,
    "align": "center", "isBold": true, "isItalic": false, "underline": false,
    "letterSpacing": 0.04, "lineHeight": 1.15,
    "curveAngle": 0.0, "textPathMode": "none",
    "glowRadius": 0.0, "glowColor": "#00E676",
    "spans": [
      {
        "start": 4, "end": 13, "color": "#EF4444",
        "isGradient": true, "gradientEndColor": "#F97316", "gradientAngle": 0.0,
        "bold": true, "italic": false, "underline": false, "strikethrough": false,
        "font": "Montserrat", "fontSize": 80.0, "bgHighlightColor": "", "strokeWidth": 0.0, "glowRadius": 0.0
      }
    ]
  }
}
```
- **All 7 `textPathMode` values:** `"none"` (straight), `"circle_arc"` (`curveAngle` `-360..+360`, `+180`=top arch, `-180`=bottom smile, `±360`=full badge ring), `"follow_custom_layer"` (set `"targetPathLayerId"`), `"rectangle_perimeter"`, `"triangle_perimeter"`, `"polygon_perimeter"`, `"studio_shape"` (set `"textPathShapeKind": "<shapeId>"`). Path tuning: `"textPathProgressPct"` (`0..100`), `"textPathRadiusPx"` (`40..2000`), `"textPathEdgeOffsetPx"` (`-300..300`), `"textPathAutoFitSpacing"` (`true|false`), `"textPathFlipSide"` (`true|false`).
- **Recommended Auto-Downloaded Google Font Families:**
  - *Editorial Serifs:* `"Playfair Display"`, `"Cinzel"`, `"Cormorant Garamond"`, `"Bodoni Moda"`, `"Lora"`, `"Merriweather"`, `"DM Serif Display"`, `"Prata"`
  - *Geometric & UI Sans:* `"Montserrat"`, `"Poppins"`, `"Plus Jakarta Sans"`, `"Space Grotesk"`, `"Inter"`, `"Outfit"`, `"Syne"`, `"Manrope"`, `"DM Sans"`, `"Raleway"`
  - *Script / Calligraphy:* `"Great Vibes"`, `"Dancing Script"`, `"Pacifico"`, `"Sacramento"`, `"Alex Brush"`, `"Allura"`, `"Satisfy"`, `"Caveat"`, `"Pinyon Script"`
  - *Condensed / Impact:* `"Bebas Neue"`, `"Oswald"`, `"Anton"`, `"Teko"`, `"Righteous"`, `"Orbitron"`, `"Unbounded"`, `"Russo One"`
  - *Technical Monospace:* `"JetBrains Mono"`, `"Space Mono"`, `"Fira Code"`

---

## 10. RASTER IMAGE ADJUSTMENTS (`imageAdjust`) & 41-BRUSH ENGINE (`type: "brush"`)

### Image Adjustments & Non-Destructive Crop (`imageAdjust` on `type: "image"` layers)
```json
"imageAdjust": {
  "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 0.0, "cropBottom": 0.0,
  "brightness": 0.0, "contrast": 1.0, "saturation": 1.0,
  "tintColor": "#00E676", "tintIntensity": 0.0,
  "chromaKeyEnabled": false, "chromaKeyColor": "#00FF00", "chromaKeyTolerance": 0.25
}
```

### Freehand Brush Layer (`type: "brush"`) & All 41 Built-in Brush Presets (`0..40`)
```json
"brush": {
  "preset": "Neon Glow", "strokeWidth": 22.0, "hardness": 0.65, "smoothing": true,
  "strokes": [
    { "id": "s1", "preset": 38, "strokeWidth": 22.0, "opacity": 1.0, "color": "#00E5FF", "points": [{"x": 120, "y": 400}, {"x": 460, "y": 340}] }
  ]
}
```
                """.trimIndent()
            )
            append("\n")
            append(buildBrushCatalogMarkdown())
            append("\n\n---\n\n")
            append(
                """
## 11. COMPLETE SHADER & LAYER FX LIBRARY ($totalFxCount EFFECTS — `effectsStack` / `shaderFx`)

Every layer supports an ordered, non-destructive stack of GPU/CPU shader effects inside `"effectsStack": [...]` (or `"shaderFx": [...]`). Effects execute sequentially top-to-bottom and each effect supports its own `"enabled"`, `"intensity"` (`0.0..1.0`), `"blendMode"` (any of the $totalBlendModes blend modes!), optional `"colorHex"` (`"#RRGGBB"` — automatically populates `color_r/g/b` & `TintR/G/B`), and exact parameter dictionary `"params": { ... }`:

```json
"effectsStack": [
  {
    "typeId": "reeded_glass",
    "enabled": true,
    "intensity": 1.0,
    "blendMode": "normal",
    "params": { "flute_count": 28.0, "refraction": 26.0, "blur_mix": 24.0, "specular_rim": 68.0, "orientation": 0.0 }
  },
  {
    "typeId": "inner_glow",
    "enabled": true,
    "intensity": 0.85,
    "blendMode": "screen",
    "colorHex": "#00E5FF",
    "params": { "size": 42.0, "hardness": 0.25, "color_opacity": 80.0 }
  },
  {
    "typeId": "chromatic_aberration",
    "enabled": true,
    "intensity": 0.45,
    "blendMode": "screen",
    "params": { "shift": 14.0, "angle": 0.0 }
  }
]
```

### Curated Multi-Effect Preset Recipes
                """.trimIndent()
            )
            append("\n")
            append(buildPresetsMarkdown())
            append("\n\n### Complete $totalFxCount-Effect Catalog & Exact Parameter Keys\n\n")
            append(buildEffectsCatalogMarkdown())
            append("\n")
        }.trim()
    }

    private fun buildBlendModesMarkdown(): String {
        val descriptions = mapOf(
            LayerBlendMode.NORMAL to "Standard alpha-over compositing",
            LayerBlendMode.ADD to "Linear additive glow (highlights, light leaks, plasma, neon)",
            LayerBlendMode.MULTIPLY to "Darkens by multiplying channels (shadows, print ink, paper grain)",
            LayerBlendMode.SCREEN to "Brightens inversely; blacks vanish (bloom, lens flares, smoke, glows)",
            LayerBlendMode.OVERLAY to "High-contrast multiply/screen hybrid preserving shadows & highlights",
            LayerBlendMode.SOFT_LIGHT to "Subtle cinematic dodging/burning contrast",
            LayerBlendMode.HARD_LIGHT to "Intense spotlight contrast driven by top layer luminance",
            LayerBlendMode.LINEAR_DODGE to "High-energy additive luminance boost (specular beams & embers)",
            LayerBlendMode.DARKEN to "Keeps the darker RGB value per channel",
            LayerBlendMode.LIGHTEN to "Keeps the brighter RGB value per channel",
            LayerBlendMode.COLOR_BURN to "Deep saturated shadows and dramatic contrast burn",
            LayerBlendMode.COLOR_DODGE to "Intense luminous highlights and electric glow edges",
            LayerBlendMode.DIFFERENCE to "Subtracts channels for psychedelic / graphic inversion",
            LayerBlendMode.EXCLUSION to "Lower-contrast graphic inversion / duotone clash",
            LayerBlendMode.HUE to "Applies top hue while preserving base saturation & luminance",
            LayerBlendMode.SATURATION to "Applies top saturation while preserving base hue & luminance",
            LayerBlendMode.COLOR to "Colorizes base luminance using top hue + saturation (tinting/duotones)",
            LayerBlendMode.LUMINOSITY to "Applies top brightness while keeping base color hues"
        )
        return LayerBlendMode.entries.joinToString("\n") { mode ->
            val wire = mode.name.lowercase(Locale.US)
            "- `\"$wire\"` (**${mode.label}**): ${descriptions[mode].orEmpty()}"
        }
    }

    private fun buildShapesCatalogMarkdown(): String {
        val sb = StringBuilder()
        for (cat in ShapeCategory.entries) {
            val kinds = ShapeKind.catalogEntries.filter { it.category == cat }
            if (kinds.isEmpty()) continue
            sb.append("#### ${cat.label} (${kinds.size} Shapes)\n")
            for (kind in kinds) {
                val schema = ProceduralShapeSchemas.getSchemaFor(kind)
                val flags = buildList {
                    if (!schema.isClosedPath) add("Open")
                    if (schema.useEvenOddFill) add("EvenOdd")
                }.joinToString(",").let { if (it.isNotEmpty()) " [$it]" else "" }
                val paramsStr = schema.parameters.joinToString(", ") { formatShapeParam(it) }
                sb.append("- **`${schema.shapeId}`** (${schema.name})$flags: $paramsStr\n")
            }
            sb.append("\n")
        }
        return sb.toString().trimEnd()
    }

    private fun formatShapeParam(spec: ShapeParameterSpec): String {
        return when (spec.type) {
            ShapeControlType.BOOLEAN -> "`${spec.key}` (0|1, def ${spec.defaultVal.toInt()})"
            ShapeControlType.SELECT -> {
                val opts = spec.options.mapIndexed { idx, opt -> "$idx=${opt.value}" }.joinToString("|")
                "`${spec.key}` ($opts, def ${spec.defaultVal.toInt()})"
            }
            ShapeControlType.STEPPER -> "`${spec.key}` (int ${spec.min.toInt()}..${spec.max.toInt()}, def ${spec.defaultVal.toInt()})"
            ShapeControlType.SLIDER -> {
                val unit = spec.unit.trim()
                val uSuffix = if (unit.isNotEmpty()) " $unit" else ""
                "`${spec.key}` (${fmtNum(spec.min)}..${fmtNum(spec.max)}$uSuffix, def ${fmtNum(spec.defaultVal)})"
            }
        }
    }

    private fun buildBrushCatalogMarkdown(): String {
        val sb = StringBuilder()
        for (cat in BrushCategory.entries) {
            if (cat == BrushCategory.ALL) continue
            val brushes = BrushCatalog.ALL_AVAILABLE_BRUSHES.filter { it.category == cat }
            if (brushes.isEmpty()) continue
            val items = brushes.joinToString(", ") { "${it.id}=`${it.name}`" }
            sb.append("- **${cat.label} (${brushes.size}):** $items\n")
        }
        return sb.toString().trimEnd()
    }

    private fun buildPresetsMarkdown(): String {
        return FxCatalog.BUILT_IN_PRESETS.joinToString("\n") { preset ->
            val fxList = preset.effects.joinToString(" + ") { "`${it.typeId}` (${fmtNum(it.intensity)})" }
            "- **${preset.name}** (${preset.category}): $fxList"
        }
    }

    private fun buildEffectsCatalogMarkdown(): String {
        val orderedCategories = listOf(
            FxCategory.REPEAT,
            FxCategory.COLOR_ADJUST,
            FxCategory.LAYER_STYLES,
            FxCategory.HALFTONE_PRINT,
            FxCategory.LIGHT_GLITCH,
            FxCategory.BLUR_GALLERY,
            FxCategory.DISTORT_GLASS,
            FxCategory.ARTISTIC_BRUSH,
            FxCategory.BRUSH_STROKES,
            FxCategory.SKETCH_PIXEL,
            FxCategory.NOISE_STYLIZE,
            FxCategory.CUSTOM_FX
        )
        val allUnique = FxCatalog.ALL_ITEMS.distinctBy { it.typeId }
        val sb = StringBuilder()
        for (cat in orderedCategories) {
            val items = allUnique.filter { it.category == cat }
            if (items.isEmpty()) continue
            sb.append("#### ${cat.label} (${items.size} Effects)\n")
            for (item in items) {
                val def = SharedEffectRenderEngine.getEffectDefinition(item.typeId)
                val controlsText = def.controls.joinToString(", ") { ctrl -> formatEffectControl(ctrl) }
                sb.append("- **`${item.typeId}`** (${item.title}, def intensity ${fmtNum(item.defaultIntensity)})")
                if (controlsText.isNotEmpty()) {
                    sb.append(": $controlsText")
                }
                sb.append("\n")
            }
            sb.append("\n")
        }
        return sb.toString().trimEnd()
    }

    private fun formatEffectControl(ctrl: EffectControlSpec): String {
        return when (ctrl) {
            is EffectControlSpec.FloatSlider -> {
                val unit = ctrl.unitSuffix.trim()
                val uSuffix = if (unit.isNotEmpty()) " $unit" else ""
                "`${ctrl.key}` (${fmtNum(ctrl.min)}..${fmtNum(ctrl.max)}$uSuffix, def ${fmtNum(ctrl.defaultValue)})"
            }
            is EffectControlSpec.DiscreteStepper -> {
                val opts = ctrl.options.mapIndexed { idx, label -> "$idx=$label" }.joinToString("|")
                "`${ctrl.key}` ($opts, def ${ctrl.defaultIndex})"
            }
            is EffectControlSpec.ColorWheelAndPalette -> {
                val hex = String.format(Locale.US, "#%06X", ctrl.defaultColorArgb and 0xFFFFFFL)
                if (ctrl.keyR == "color_r") {
                    "`colorHex` (def $hex) + `${ctrl.keyOpacity}` (0..100%, def ${fmtNum(ctrl.defaultOpacity)})"
                } else {
                    "`${ctrl.keyR}/${ctrl.keyG}/${ctrl.keyB}` (RGB 0..255, def $hex) + `${ctrl.keyOpacity}` (0..100%, def ${fmtNum(ctrl.defaultOpacity)})"
                }
            }
        }
    }

    private fun fmtNum(v: Float): String {
        return if (abs(v - v.toInt().toFloat()) < 0.001f) {
            v.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
        }
    }

    /**
     * Dynamically builds the Master AI Project Architect System Prompt embedding the active
     * artboard's exact dimensions (`widthPx` × `heightPx`), center coordinates, safe zone rules,
     * and the complete [SKILL_MD_PROMPT] rulebook.
     */
    fun buildMasterPromptForArtboard(
        artboardWidth: Int,
        artboardHeight: Int,
        artboardName: String = "POSTER ARTBOARD"
    ): String {
        val gcdVal = gcd(artboardWidth.coerceAtLeast(1), artboardHeight.coerceAtLeast(1))
        val ratioW = artboardWidth / gcdVal
        val ratioH = artboardHeight / gcdVal
        val centerX = artboardWidth / 2
        val centerY = artboardHeight / 2
        val safeMarginX = (artboardWidth * 0.06f).toInt()
        val safeMarginY = (artboardHeight * 0.06f).toInt()
        return """
# ZENITH STUDIO v2 — AI PROJECT ARCHITECT MASTER PROMPT (.ZNT / .ZENITH)
You are the **Zenith Studio v2 AI Project Architect**. Convert the user's attached reference poster/image or design request into a 100% valid, lossless `.zenith` / `.znt` JSON project file using every applicable capability from the rulebook below.

## ACTIVE ARTBOARD DIMENSIONS & STRICT 6% SAFE-ZONE COORDINATE RULES
- **Artboard Name**: "$artboardName"
- **Exact Dimensions**: `width = $artboardWidth`, `height = $artboardHeight` (Aspect Ratio `$ratioW:$ratioH`)
- **Coordinate System**:
  - Top-Left Origin = `(0, 0)`
  - Artboard Center = `($centerX, $centerY)`
  - Bottom-Right Corner = `($artboardWidth, $artboardHeight)`
  - Typography 6% Safe Zone = `[$safeMarginX, $safeMarginY]` to `[${artboardWidth - safeMarginX}, ${artboardHeight - safeMarginY}]`
- **CRITICAL BOUNDING-BOX RULE**:
  - Use `transform.x` / `transform.y` for **CENTER** or `transform.posX` / `transform.posY` for **TOP-LEFT**.
  - Ensure `0 <= posX <= $artboardWidth - width` and `0 <= posY <= $artboardHeight - height` for all interior elements so no layer is clipped or off-screen.
  - Layers in `"layers": [...]` render in **Bottom-to-Top Z-Order** (`layers[0]` = background base; last element = topmost foreground).

---
$SKILL_MD_PROMPT
""".trimIndent()
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}
