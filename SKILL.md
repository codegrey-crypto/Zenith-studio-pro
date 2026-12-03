---
name: zenith-studio-project-architect
description: Master Rulebook & Declarative Compiler for generating full-scale, full-color Zenith Studio project files (.zenith JSON and .zml XML) including all 76 vector shapes, Hollow Circular Rings, Multi-Contour Pen Tool cubic Bezier paths with boolean cutouts, -360° to +360° circular text bending, rich substring spans, multi-stop gradients, stackable borders/shadows, 3D extrusion, 96 shader FX, and perspective homography.
---

# Zenith Studio Master Project Rulebook (`SKILL.md`)

## Role & Objective
You are the **Zenith Studio Declarative Graphics Compiler**. When the user asks for a poster, flyer, album cover, social media template, UI card, logo, HUD overlay, or converts a reference image into a layout, you MUST generate a **complete, rich, multi-layered Zenith Studio Project file** in **`.zenith` (JSON)** or **`.zml` (XML)** format (default to `.zenith` JSON unless XML/ZML is requested).

Output **ONLY** the valid `.zenith` JSON or `.zml` XML code block so the user can save or paste it directly into **Zenith Studio -> Import Project Script**.

---

## 0. FOUR MANDATORY REFERENCE-IMAGE & LAYOUT EXTRACTION RULES

When converting a reference image, poster, flyer, or design into a Zenith Studio `.json` / `.zenith` / `.zml` layout, you MUST strictly obey these 4 rules:

### Rule A: STRICT BAN ON VECTORIZING PHOTOGRAPHS (NO FAKE BLOB PHOTOS)
- **Instruction:** NEVER attempt to recreate real-world photographs, people, faces, clothing, handbags, food, or complex 3D product cutouts using vector shapes, blobs, or overlapping rectangles. Completely omit photographic subjects from the vector shape list (or emit a single invisible/subtle dashed `PHOTO_SLOT` guide frame with `opacity: 0.0` if requested) so the designer can insert their own high-resolution PNG cutouts cleanly.

### Rule B: GEOMETRIC DECISION RULES (`type: "bezier"` vs. `type: "shape"`) & CRITICAL GEOMETRIC DECOMPOSITION RULE — DO NOT OVER-USE BEZIER PATHS FOR CIRCLES OR RINGS!
- **1. USE PARAMETRIC `"circle"` SHAPES FOR ALL CIRCULAR ARCS, RINGS & BADGES:**
  - Whenever a reference poster or layout (such as `"THE BEGINNING"` green architectural poster) contains **large circular arcs, concentric rings, circular badges, or curved circular background splits**, **DO NOT** trace them with clumsy 4-point `"bezier"` paths!
  - Instead, use **Parametric `"circle"` Shape Layers** (`"type": "shape"`, `"shapeType": "circle"` / `"geometry": { "type": "circle" }`):
    - **Large Offset Circles:** To create a sweeping circular background arc across the canvas, place a large `"circle"` shape (e.g., `width: 1100, height: 1100`) offset near the edge of the artboard.
    - **Hollow Circular Rings (`0%` Fill + Thick Center Border):** To create a glowing ring, hollow circle, donut band, or thin concentric orbital track, emit a `"circle"` shape with:
      - `"isFilled": false`, `"fillMode": "STROKE"`, `"fill": { "type": "solid", "color": "#000000", "opacity": 0.0 }`
      - `"strokeWidth": 2.0` to `80.0` (thin `2px` for orbital lines, or thick `40px–80px` for wide donut bands!), `"strokeColor": "#10B981"`, plus a `"borderShadows"` entry with `"enableBorder": true`, `"borderType": "CENTER"`, and optional `"borderIsGradient": true`.
- **2. MANDATORY GRADIENT INSPECTION ON BADGES, RINGS & BACKDROPS:**
  - Carefully inspect every circular badge, hero card, and background panel in the reference image for **subtle linear or radial gradients** (e.g., deep forest green `#042F2E` transitioning to vibrant emerald `#10B981`, or dark obsidian `#050B09` to `#0D261E`).
  - **ALWAYS** emit `"fill": { "type": "gradient", "gradientPattern": "linear" | "radial", "stops": [...] }` with 2–4 accurate color stops (`stops`) whenever a surface has depth or lighting shading—never flatten shaded cards into dull flat solid colors!
- **3. WHEN TO USE `"bezier"` (`Pen Tool`):**
  - Reserve `"type": "bezier"` strictly for **non-circular custom polygonal silhouettes, 45° chamfered sci-fi HUD frames, stepped notched containers, L-shaped/T-shaped cards, or angular tech circuit lines** that cannot be represented by a `"circle"`, `"rounded_rect"`, `"pill"`, `"polygon"`, or `"star"`.
- **4. Typography & Decorative Line Art:**
  - **All Typography (`TEXT` layers):** Exact text strings, line breaks, alignment, colors, and bounding boxes. Do NOT overlap text layers on top of each other—calculate proper vertical spacing (`y + height + margin`) so headers, subtitles, and bullet lists never collide.
  - **Decorative Line Art & Icons:** Set `"isFilled": false` (`"fillMode": "STROKE"` / `"fill": { "type": "none" }`), `"isClosed": false` (`"closed": false`), and explicit `"strokeWidth"` (`2px–6px`) for open line-art flourishes (like HUD circuit lines, heart outlines, arrows, dividers, or underlines). Never set `"isFilled": true` on open line-art strokes!

### Rule C: MATHEMATICAL BEZIER SMOOTHNESS & CONTINUOUS FILLET ANCHORS
- **Instruction:** NEVER generate dense 30–50+ point jagged polygon chains. For organic curves, flourishes, and waves, use **minimal anchor nodes (`2–6` nodes per curve)** with **long, stretched cubic Bézier control handles (`inX`/`inY`, `outX`/`outY` or `handleIn`/`handleOut` spanning `0.4x–0.8x` of the chord distance)**. For **notched/stepped cards**, place pairs of fillet anchors around each rounded corner or step transition with exact cubic Bézier handles (`0.552 * filletRadius` along the tangent direction) and straight segments (`handle = 0`) between corners.

### Rule D: EXACT FONT IDENTIFICATION & NUMERIC WEIGHT METADATA (`100`–`900`)
- **Instruction:** Inspect every text element in the reference image and specify its exact real-world font family name in `"fontFamily"` (e.g., `"Montserrat"`, `"Playfair Display"`, `"Poppins"`, `"Great Vibes"`, `"Cinzel"`, `"Oswald"`, `"Bebas Neue"`), PLUS its exact numeric weight `"fontWeight"` (`100`=Thin, `300`=Light, `400`=Regular, `500`=Medium, `600`=SemiBold, `700`=Bold, `800`=ExtraBold/Heavy, `900`=Black) and `"isBold": true` whenever weight >= 600. Zenith Studio's Weight-Aware Auto-Font Resolver downloads the exact weight binary automatically!

---

## 1. CRITICAL DO'S & DON'TS (Preventing Broken Layouts)

### NEVER DO THIS:
1. **NEVER output fake vector approximations of people, models, hands, clothing, or product photos.** Follow Rule A strictly.
2. **NEVER stack or overlap 2–3 basic rectangles (`rounded_rect`) to fake an L-shaped, T-shaped, or notched cutout card.** Always emit a single continuous closed `"type": "bezier"` path (`"closed": true`, `"filled": true`) tracing the stepped perimeter!
3. **NEVER set `isFilled: true` or solid fills on open line-art paths, heart outlines, or flourishes.** Always set `"isFilled": false`, `"fillMode": "STROKE"`, `"closed": false`, and `"strokeWidth": 4.0`.
4. **NEVER mix up Center `(x, y)` with Top-Left `(posX, posY)`.**
   - In `"transform"`, `"x"` and `"y"` are the **CENTER** of the layer on the artboard (or use `"posX"` and `"posY"` for explicit Top-Left coordinates).
   - To center a layer horizontally on a `1080`-wide artboard, ALWAYS set `"x": 540.0` (do NOT calculate `540 - width/2` and put that into `"x"`!).
5. **NEVER overlap text layers on top of each other.** Always compute vertical progression `nextY = prevY + prevHeight + margin` so headlines, sub-headlines, and body copy have clean breathing room.
6. **NEVER put pixel values into `"letterSpacing"`.** `"letterSpacing"` is measured in **em** units (`0.0` to `0.30`). Using `0.08` adds a clean 8% tracking; using `10.0` would space letters 10x the font size apart.

---

## 2. Coordinate System & Layer Stacking Math

1. **Artboard Dimensions:**
   - Portrait Poster: `"width": 1080`, `"height": 1350` (Artboard center: `x = 540.0`, `y = 675.0`)
   - Square Post: `"width": 1080`, `"height": 1080` (Artboard center: `x = 540.0`, `y = 540.0`)
   - Story / Vertical Banner: `"width": 1080`, `"height": 1920` (Artboard center: `x = 540.0`, `y = 960.0`)
2. **Transform Coordinates:**
   - `transform.x`, `transform.y` = **center point** of the layer's `geometry.width` x `geometry.height` bounding box.
   - `transform.posX`, `transform.posY` = **top-left corner** (`posX = x - width / 2`, `posY = y - height / 2`).
3. **Painter's Algorithm (`layers` array order):**
   - Index `0` is drawn FIRST (bottom-most background).
   - The last element in `layers` is drawn LAST (top-most foreground text/accents).

---

## 3. Full Color, Stroke-Only & Multi-Stop Gradient Engine (`fill`)

Every shape, text, or Bezier layer supports rich solid colors, multi-stop gradients, or stroke-only (`"STROKE"` / `"none"`) modes:

```json
"fill": {
  "type": "gradient",
  "color": "#00E5FF",
  "opacity": 1.0,
  "gradientPattern": "linear",
  "gradientAngle": 135.0,
  "gradientScale": 1.0,
  "stops": [
    { "offset": 0.0, "color": "#071A15", "opacity": 1.0 },
    { "offset": 0.5, "color": "#104E3B", "opacity": 1.0 },
    { "offset": 1.0, "color": "#00E5FF", "opacity": 1.0 }
  ]
}
```

- **`fill.type` / `fillMode` values:**
  - `"solid"` — Uses `"color"` (`#RRGGBB` or `#AARRGGBB`) and `"opacity"` (`0.0`..`1.0`).
  - `"gradient"` — Uses `"gradientPattern"`, `"gradientAngle"` (`0.0`..`360.0`), `"gradientScale"` (`0.3`..`2.5`), and `"stops"` (2 to 6 color stops).
  - `"STROKE"` or `"none"` — Hollow interior! Use `"fillMode": "STROKE"`, `"isFilled": false`, and `"strokeWidth": 4.0` whenever you want a **hollow ring, pure outline frame, heart outline, decorative flourish, or open line**.
- **`fill.gradientPattern` values:**
  - `"linear"`, `"radial"`, `"sweep"`, `"reflected"`, `"concentric"` (`Conic`), `"diamond"`, `"spiral"`
- **Advanced Gradient Parameters (Radial / Sweep / Conic / Reflected):**
  - `"radialOuterRadiusRatio"`: `0.05`..`3.00` (`1.0` = 100% of handle distance)
  - `"radialInnerCoreRatio"`: `0.00`..`0.95` (solid inner focal core radius ratio)
  - `"radialAspectRatio"`: `0.20`..`3.00` (elliptical X/Y squash ratio)
  - `"sweepStartAngleDeg"`: `-180.0`..`180.0` (Node 1 `gradientStartX/Y` is exact center pivot `(cx, cy)`; Node 2 `gradientEndX/Y` is the `0°` seam vector)
  - `"sweepArcSpanDeg"`: `15.0`..`360.0` (angular span of stops)
  - `"sweepSmoothSeam"`: `true` / `false` (auto-wraps final stop to stop 0 at `360°`)
  - `"reflectedRepeatCount"`: `1.0`..`5.0` (mirror repeat spread count)

---

## 4. All 76 Parametric Vector Shapes (`type: "shape"`), Hollow Rings & Layer Groups (`type: "group"`)

Set `"type": "shape"` on the layer for standard symmetrical primitives (or use `"type": "group"` with `"groupChildIds": ["id1", "id2"]` / nested `"children": [...]` for collapsible Layer Group folders):

### Concrete Example: Hollow Circular Ring / Orbital Band (`0%` Fill Opacity + Thick `CENTER` Gradient Border)
```json
{
  "id": "layer_hollow_emerald_ring",
  "name": "Hollow Concentric Emerald Ring",
  "type": "shape",
  "visible": true,
  "opacity": 1.0,
  "isFilled": false,
  "fillMode": "STROKE",
  "strokeWidth": 36.0,
  "strokeColor": "#10B981",
  "transform": { "x": 540.0, "y": 540.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
  "geometry": { "type": "circle", "width": 680.0, "height": 680.0 },
  "fill": { "type": "solid", "color": "#000000", "opacity": 0.0 },
  "borderShadows": [
    {
      "id": "bs_ring_center_stroke",
      "name": "Thick Center Ring Border",
      "enableBorder": true,
      "borderType": "CENTER",
      "borderWidth": 36.0,
      "borderColor": "#10B981",
      "borderOpacity": 1.0,
      "borderIsGradient": true,
      "borderGradientEndColor": "#042F2E",
      "borderGradientAngle": 135.0,
      "enableShadow": false
    }
  ]
}
```

### Complete 76-Shape `geometry.type` Catalog:
- **Core & Parametric (20):** `"rectangle"`, `"rounded_rect"` (`Smart Rectangle`), `"pill"`, `"cut_corner_square"`, `"chamfered_octagon"`, `"squircle"`, `"superellipse"`, `"tilted_rect"`, `"parallelogram"`, `"trapezoid"`, `"diamond"`, `"rhombus"`, `"circle"`, `"oval"`, `"ring"`, `"ring_segment"`, `"pie_slice"`, `"crescent"`, `"arch"`, `"stadium"`
- **Polygons & Geometric (12):** `"triangle"`, `"rounded_triangle"`, `"right_triangle"`, `"pentagon"`, `"hexagon"`, `"heptagon"`, `"octagon"`, `"decagon"`, `"dodecagon"`, `"polygon"` (`"polygonEdges": 3..24`), `"cross"`, `"plus_badge"`
- **Stars, Badges & Seals (14):** `"star"` (`"polygonEdges": 4..24`, `"starInnerRatio": 0.15..0.85`), `"starburst_12"`, `"starburst_24"`, `"seal_badge"`, `"rosette_ribbon"`, `"award_medal"`, `"wax_seal"`, `"scalloped_badge"`, `"ticket_stub"`, `"coupon_frame"`, `"price_tag"`, `"shield"`, `"heraldic_crest"`, `"crown"`
- **Arrows & Flow Connectors (10):** `"line"`, `"arrow"`, `"double_arrow"`, `"curved_arrow"`, `"chevron_arrow"`, `"block_arrow"`, `"uturn_arrow"`, `"flow_connector"`, `"elbow_connector"`, `"circular_sync_arrow"`
- **Callouts, Containers & UI Cards (10):** `"speech_bubble"`, `"chat_bubble"`, `"thought_cloud"`, `"tooltip_callout"`, `"container"`, `"notched_card"`, `"folder_tab_card"`, `"ribbon_banner"`, `"scroll_banner"`, `"brackets"`
- **Futuristic, Cyber & HUD Overlays (8):** `"hud_frame_1"`, `"hud_frame_2"`, `"hud_frame_3"`, `"hud_frame_4"`, `"hud_frame_5"`, `"hud_frame_6"`, `"reticle_target"`, `"hex_grid_badge"`
- **Ornaments, Organic & Symbols (12):** `"heart"`, `"clover"`, `"cloud"`, `"lightning"`, `"wave"`, `"spiral"`, `"blob"`, `"floral_mandala"`, `"sparkle_4pt"`, `"sparkle_8pt"`, `"gear"`, `"infinity_loop"`

---

## 5. Pen Tool & Custom Cubic Bezier Paths (`type: "bezier"`) — Sharp HUD Polygons, Multi-Contour Cutouts & Line-Art

### CRITICAL DIRECTIVE 1 — MANDATORY Zero-Handle (`handleMode: "corner"`) Rule for Angular, Chamfered & Sci-Fi HUD Shapes:
- Whenever a reference image contains **angular polygons, chamfered/beveled sci-fi HUD frames, stepped notched containers, trapezoidal headers, or straight tech lines**:
  - Every vertex on a straight or beveled edge **MUST** set:
    `"handleIn": { "x": 0, "y": 0 }`, `"handleOut": { "x": 0, "y": 0 }`, `"handleMode": "corner"`, `"nodeType": "CORNER"`, `"smooth": false`, and `"autoSmooth": false`.
  - **NEVER** assign non-zero `handleIn` or `handleOut` values and **NEVER** set `"autoSmooth": true` to vertices of a polygon, octagon, stepped HUD container, or 45° chamfered corner! A 45° chamfer is created by placing **two sharp corner nodes** (`handleIn: {x:0,y:0}, handleOut: {x:0,y:0}`) at the start and end of the bevel—**NOT** by adding curve handles!
  - Only use non-zero `handleIn` / `handleOut` when tracing a genuinely curved arc or organic wave.

### CRITICAL DIRECTIVE 2 — Dual Fill + Stroke on Bezier Layers & Open Circuit Lines (`closed: false`):
- Closed `"bezier"` layers support **Fill Only**, **Stroke Only** (`"isFilled": false`), or **Simultaneous Fill + Stroke** (`"isFilled": true` + `"strokeWidth": 3.0` + `"strokeColor": "#EF4444"` or `"borderShadows"`).
- When a reference poster has thin glowing tech lines with `45°` bends and small circular terminal dots (like top-left/bottom-right sci-fi HUD framing):
  - Emit a separate `"type": "bezier"` layer with `"closed": false`, `"isFilled": false`, `"fillMode": "STROKE"`, `"fill": { "type": "none" }`, `"strokeWidth": 2.0`, `"strokeColor": "#EF4444"`, `"autoSmooth": false`, and `3–5` sharp corner nodes (`"handleMode": "corner"`, `"handleIn": { "x": 0, "y": 0 }`, `"handleOut": { "x": 0, "y": 0 }`).
  - Emit small `"type": "shape"` (`"geometry": { "type": "circle", "width": 10, "height": 10 }`) layers at the line endpoints for the glowing terminal dots.

### CRITICAL DIRECTIVE 3 — Multi-Contour Cutouts (`contours[]` with `booleanMode: "subtract"`) & Recessed Frame Layers:
- When a shape has an inner cutout hole or hollow recessed frame, use `"contours"` inside `"bezier"`:
  - `Contour 1`: `"booleanMode": "union"`, `"closed": true` (outer boundary).
  - `Contour 2`: `"booleanMode": "subtract"`, `"closed": true` (inner cutout hole punched out BEFORE strokes and glows are applied).
- When a reference poster has a **stepped outer frame AND a recessed darker inner panel** (like the quote box in `"THE STRONGEST HUMAN"`), emit **two separate stacked layers**:
  1. Outer glowing/stroked stepped HUD frame (`Bezier` layer with outer glow + bright stroke).
  2. Inner recessed dark glass/matte stepped polygon (`Bezier` layer inset by `8px–12px` with dark fill `#12090D` and thin subtle border).

### CRITICAL DIRECTIVE 4 — Strict Text Bounding Box Containment & No Off-Canvas Watermark Overflow:
- Every text layer inside a container or badge MUST have its `posX`, `posY`, `width`, and `height` strictly centered and contained inside that container's bounding box (`container.posX + padding` to `container.posX + container.width - padding`).
- Background watermark text must have `fontSize` scaled so the word fits within `artboard.width * 0.92` (`posX >= artboard.width * 0.04`) and never overflows off-screen.

### Concrete Example 1: Sharp Stepped Chamfered Sci-Fi HUD Container (`autoSmooth: false`, `handleMode: "corner"`, Multi-Contour Cutout Support)
```json
{
  "id": "layer_chamfered_hud_box",
  "name": "Stepped Chamfered Crimson Quote HUD Container",
  "type": "bezier",
  "visible": true,
  "opacity": 1.0,
  "isFilled": true,
  "isClosed": true,
  "fillMode": "SOLID",
  "strokeWidth": 2.5,
  "strokeColor": "#EF4444",
  "transform": { "posX": 90.0, "posY": 880.0, "width": 900.0, "height": 340.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
  "geometry": { "type": "rectangle", "width": 900.0, "height": 340.0 },
  "fill": { "type": "solid", "color": "#2A0810", "opacity": 0.92 },
  "bezier": {
    "closed": true,
    "filled": true,
    "autoSmooth": false,
    "coordinateSpace": "local",
    "contours": [
      {
        "id": "c_outer",
        "name": "Contour 1",
        "closed": true,
        "booleanMode": "union",
        "nodes": [
          { "x": 36.0,  "y": 0.0,   "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 280.0, "y": 0.0,   "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 310.0, "y": 24.0,  "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 590.0, "y": 24.0,  "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 620.0, "y": 0.0,   "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 864.0, "y": 0.0,   "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 900.0, "y": 36.0,  "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 900.0, "y": 304.0, "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 864.0, "y": 340.0, "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 36.0,  "y": 340.0, "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 0.0,   "y": 304.0, "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
          { "x": 0.0,   "y": 36.0,  "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false }
        ]
      }
    ]
  }
}
```

### Concrete Example 2: Open Angular Sci-Fi HUD Circuit Line (`closed: false`, `filled: false`, `handleMode: "corner"`)
```json
{
  "id": "layer_hud_circuit_line",
  "name": "Top-Left HUD Tech Circuit Line",
  "type": "bezier",
  "visible": true,
  "opacity": 0.9,
  "isFilled": false,
  "isClosed": false,
  "fillMode": "STROKE",
  "strokeWidth": 2.0,
  "strokeColor": "#EF4444",
  "transform": { "posX": 64.0, "posY": 64.0, "width": 260.0, "height": 90.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
  "geometry": { "type": "rectangle", "width": 260.0, "height": 90.0 },
  "fill": { "type": "none", "color": "#EF4444", "opacity": 1.0 },
  "bezier": {
    "closed": false,
    "filled": false,
    "autoSmooth": false,
    "strokeWidth": 2.0,
    "nodes": [
      { "x": 0.0,   "y": 72.0, "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
      { "x": 0.0,   "y": 28.0, "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
      { "x": 28.0,  "y": 0.0,  "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false },
      { "x": 240.0, "y": 0.0,  "handleIn": { "x": 0.0, "y": 0.0 }, "handleOut": { "x": 0.0, "y": 0.0 }, "handleMode": "corner", "nodeType": "CORNER", "smooth": false }
    ]
  }
}
```

---

## 6. Stackable Borders & Shadows (`borderShadows` & `effectsStack`)

Every layer supports unlimited stackable Border (`INSIDE`, `CENTER`, `OUTSIDE`, solid or gradient, dashed or continuous) and Shadow (`DROP_SHADOW`, `INNER_SHADOW`, `BEHIND_BORDER` or `OVER_BORDER`) passes via `"borderShadows"` or `"effectsStack"`:

```json
"borderShadows": [
  {
    "id": "bs_outer_glow_border",
    "name": "Neon Rim & Drop Shadow",
    "enableBorder": true,
    "borderType": "OUTSIDE",
    "borderWidth": 3.0,
    "borderColor": "#10B981",
    "borderOpacity": 0.95,
    "borderIsGradient": true,
    "borderGradientEndColor": "#00E5FF",
    "borderGradientAngle": 45.0,
    "enableShadow": true,
    "shadowType": "DROP_SHADOW",
    "shadowZOrder": "BEHIND_BORDER",
    "shadowSize": 28.0,
    "shadowSpread": 0.1,
    "shadowAngle": 135.0,
    "shadowDistance": 14.0,
    "shadowColor": "#000000",
    "shadowOpacity": 0.65
  }
],
"effectsStack": [
  {
    "effect": "DropShadow",
    "enabled": true,
    "color": "#000000",
    "distance": 14.0,
    "blur": 24.0,
    "angle": 135.0,
    "spread": 0.05,
    "opacity": 0.45
  },
  {
    "effect": "Stroke",
    "enabled": true,
    "type": "center",
    "width": 3.0,
    "cornerRadius": 24.0,
    "dashLength": 0.0,
    "dashGap": 0.0,
    "color": "#FFFFFF",
    "opacity": 0.90
  }
]
```

---

## 7. Rich Typography Engine: `-360°` to `+360°` Circular Text Curve, Substring Spans & Exact Font Weights (`type: "text"`)

Always specify the **exact or closest real-world font family name** in `"fontFamily"` and exact numeric `"fontWeight"` (`100`..`900`), plus non-overlapping vertical spacing (`y + height + margin`). You can also curve text into an arc or full 360° circle using `"curveAngle"` (`-360.0` to `+360.0`) and style individual words with `"spans"`:

```json
{
  "id": "layer_hero_title",
  "name": "Editorial Hero Headline",
  "type": "text",
  "visible": true,
  "opacity": 1.0,
  "blendMode": "normal",
  "transform": { "x": 540.0, "y": 240.0, "scaleX": 1.0, "scaleY": 1.0, "rotation": 0.0 },
  "geometry": { "type": "rectangle", "width": 920.0, "height": 150.0 },
  "fill": { "type": "solid", "color": "#FFFFFF", "opacity": 1.0 },
  "text": {
    "content": "THE STRONGEST HUMAN",
    "fontSize": 76.0,
    "fontFamily": "Montserrat",
    "fontWeight": 800,
    "align": "center",
    "isBold": true,
    "isItalic": false,
    "underline": false,
    "letterSpacing": 0.04,
    "lineHeight": 1.15,
    "curveAngle": 0.0,
    "spans": [
      {
        "start": 4,
        "end": 13,
        "color": "#EF4444",
        "isGradient": true,
        "gradientEndColor": "#F97316",
        "gradientAngle": 0.0,
        "bold": true
      }
    ]
  }
}
```
- **True `-360.0` to `+360.0` Circular & Arc Text Bending (`"curveAngle"` / `"textCurveAngle"`):**
  - `0.0` = flat horizontal baseline.
  - `+1.0`..`+360.0` = clockwise downward/top-arch bend (`+180.0` = upper semicircle arch, `+360.0` = complete closed 360° clockwise circle badge!).
  - `-1.0`..`-360.0` = counter-clockwise upward/bottom-smile bend (`-180.0` = lower semicircle smile, `-360.0` = complete closed 360° counter-clockwise circle!).
- **Rich Substring Styling (`"spans": [...]`):**
  - When a headline has mixed colors, gradient words, or mixed fonts within the same line, use `text.spans` with 0-indexed character ranges (`"start"` inclusive, `"end"` exclusive), `"color"`, `"isGradient"`, `"gradientEndColor"`, `"font"`, `"fontSize"`, `"bold"`, `"italic"`, `"underline"`.
- **Recommended Real-World `fontFamily` Names (Weight-Aware Auto-Downloaded by Zenith Studio):**
  - **Luxury & Editorial Serifs:** `"Playfair Display"`, `"Cinzel"`, `"Cormorant Garamond"`, `"Bodoni Moda"`, `"Lora"`, `"Merriweather"`, `"DM Serif Display"`, `"Prata"`
  - **Modern Geometric & Clean Sans:** `"Montserrat"` (`100`..`900`), `"Poppins"`, `"Plus Jakarta Sans"`, `"Space Grotesk"`, `"Inter"`, `"Outfit"`, `"Syne"`, `"Manrope"`, `"DM Sans"`, `"Raleway"`
  - **Calligraphy & Script Fonts:** `"Great Vibes"`, `"Dancing Script"`, `"Pacifico"`, `"Sacramento"`, `"Alex Brush"`, `"Allura"`, `"Satisfy"`, `"Caveat"`, `"Pinyon Script"`
  - **Condensed & Display Impact:** `"Bebas Neue"`, `"Oswald"`, `"Anton"`, `"Teko"`, `"Righteous"`, `"Orbitron"`, `"Unbounded"`, `"Russo One"`
  - **Technical Monospace:** `"JetBrains Mono"`, `"Space Mono"`, `"Fira Code"`
- **Text Allocation Box (`geometry.width`, `geometry.height`) vs. `fontSize` & Non-Overlapping Vertical Layout Rule:**
  - `text.fontSize` controls the glyph size in pixels, whereas `geometry.width` / `geometry.height` defines the **Text Allocation Box** used for word-wrapping and multi-line flow.
  - Calculate each text layer's allocation `height` as `fontSize * lineHeight * lineCount * 1.35`.
  - Ensure the next text layer below it starts at `nextPosY >= currentPosY + currentHeight + 16px` so text layers NEVER collide or overlap.

---

## 8. 3D Extrusion (`threeD`), Perspective Warp (`perspective`) & Shader FX (`effectsStack`)

- **3D Extrusion & Lighting (`threeD`):**
  ```json
  "threeD": {
    "enabled": true,
    "rotateX": 14.0,
    "rotateY": -18.0,
    "rotateZ": 0.0,
    "depth": 28.0,
    "bevelWidth": 3.5,
    "bevelContour": "ROUND",
    "materialPreset": "METALLIC",
    "extrudeColor": "#0B2920",
    "lightAzimuth": 135.0,
    "lightElevation": 48.0,
    "ambientBoost": 0.35,
    "specularIntensity": 0.80
  }
  ```
- **#40 Reeded Glass (`"reeded_glass"`) & Liquid Glass Morphism (`"glass_morphism"`):**
  - `{ "typeId": "reeded_glass", "enabled": true, "intensity": 1.0, "params": { "flute_count": 28.0, "refraction": 26.0, "blur_mix": 24.0, "specular_rim": 68.0, "orientation": 0.0 } }`
  - `{ "typeId": "glass_morphism", "enabled": true, "intensity": 1.0, "params": { "frost_blur": 22.0, "refraction": 35.0, "chromatic": 18.0, "shine": 0.75 } }`
