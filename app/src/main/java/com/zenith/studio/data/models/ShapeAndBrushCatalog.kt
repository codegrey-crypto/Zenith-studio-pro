package com.zenith.studio.data.models

import androidx.compose.runtime.Immutable

enum class ShapeCategory(val label: String, val shortLabel: String) {
    CORE_PARAMETRIC("Core & Parametric", "Core"),
    CREATIVE_BADGES("Creative & Badges", "Creative"),
    FUTURISTIC_HUDS("Futuristic HUDs & Tech", "HUD & Tech"),
    REFERENCE_ACCENTS("Graphic & Reference Accents", "Accents");

    companion object {
        val BASIC: ShapeCategory get() = CORE_PARAMETRIC
        val STARS_RINGS: ShapeCategory get() = CORE_PARAMETRIC
        val ARROWS_CALLOUTS: ShapeCategory get() = CREATIVE_BADGES
        val SCIFI_HUD: ShapeCategory get() = FUTURISTIC_HUDS
    }
}

enum class ShapeKind(
    val label: String,
    val category: ShapeCategory = ShapeCategory.CORE_PARAMETRIC,
    val canonicalShapeId: String = "",
    val showInCatalog: Boolean = true
) {
    // 1. Core & Parametric (Consolidated + 11 Core + 4 Studio)
    SMART_RECTANGLE("Smart Rectangle", ShapeCategory.CORE_PARAMETRIC, "smart_rectangle", true),
    PARAMETRIC_POLYGON("Regular Polygon", ShapeCategory.CORE_PARAMETRIC, "parametric_polygon", true),
    PARAMETRIC_STAR("Star / Burst", ShapeCategory.CORE_PARAMETRIC, "parametric_star", true),
    CIRCLE("Circle", ShapeCategory.CORE_PARAMETRIC, "circle", true),
    OVAL("Ellipse / Oval", ShapeCategory.CORE_PARAMETRIC, "ellipse", true),
    HEART("Heart", ShapeCategory.CORE_PARAMETRIC, "heart", true),
    CROSS("Cross", ShapeCategory.CORE_PARAMETRIC, "cross", true),
    ARROW("Arrow / Bi-Arrow", ShapeCategory.CORE_PARAMETRIC, "arrow", true),
    SPIRAL("Spiral", ShapeCategory.CORE_PARAMETRIC, "spiral", true),
    WAVE("Sine Wave", ShapeCategory.CORE_PARAMETRIC, "wave", true),
    GEAR("Mechanical Gear", ShapeCategory.CORE_PARAMETRIC, "gear", true),
    RING("Ring", ShapeCategory.CORE_PARAMETRIC, "ring", true),
    PIE_SLICE("Pie Slice", ShapeCategory.CORE_PARAMETRIC, "pie_slice", true),
    SHIELD("Shield", ShapeCategory.CORE_PARAMETRIC, "shield", true),
    CRESCENT("Crescent", ShapeCategory.CORE_PARAMETRIC, "crescent", true),

    // 2. Creative & Badges (31 Procedural Shapes)
    WAVY_SEAL("Wavy Seal", ShapeCategory.CREATIVE_BADGES, "wavy_seal", true),
    SCALLOPED_BADGE("Scalloped Badge", ShapeCategory.CREATIVE_BADGES, "scalloped_badge", true),
    BURST_STICKER("Burst Sticker", ShapeCategory.CREATIVE_BADGES, "burst_sticker", true),
    STARBURST("Starburst", ShapeCategory.CREATIVE_BADGES, "starburst", true),
    EXPLOSION_BURST("Explosion Burst", ShapeCategory.CREATIVE_BADGES, "explosion_burst", true),
    LIQUID_BLOB("Liquid Blob", ShapeCategory.CREATIVE_BADGES, "liquid_blob", true),
    ASYMMETRIC_BLOB("Asymmetric Blob", ShapeCategory.CREATIVE_BADGES, "asymmetric_blob", true),
    ORGANIC_FRAME("Organic Frame", ShapeCategory.CREATIVE_BADGES, "organic_frame", true),
    ORGANIC_FOUR_LOBE("Four-Lobe Organic", ShapeCategory.CREATIVE_BADGES, "organic_four_lobe", true),
    RADIAL_ORGANIC("Radial Organic", ShapeCategory.CREATIVE_BADGES, "radial_organic", true),
    ABSTRACT_SWIRL("Abstract Swirl", ShapeCategory.CREATIVE_BADGES, "abstract_swirl", true),
    DIRECTIONAL_SWIRL("Directional Swirl", ShapeCategory.CREATIVE_BADGES, "directional_swirl", true),
    ABSTRACT_FLOWER("Abstract Flower", ShapeCategory.CREATIVE_BADGES, "abstract_flower", true),
    FLOWER_STICKER("Flower Sticker", ShapeCategory.CREATIVE_BADGES, "flower_sticker", true),
    ROUNDED_STICKER("Rounded Sticker", ShapeCategory.CREATIVE_BADGES, "rounded_sticker", true),
    DECORATIVE_LABEL("Decorative Label", ShapeCategory.CREATIVE_BADGES, "decorative_label", true),
    ARCH_PORTAL("Arch Portal", ShapeCategory.CREATIVE_BADGES, "arch_portal", true),
    DOUBLE_ARCH("Double Arch", ShapeCategory.CREATIVE_BADGES, "double_arch", true),
    EDITORIAL_WINDOW("Editorial Window", ShapeCategory.CREATIVE_BADGES, "editorial_window", true),
    GEOMETRIC_FRAME("Geometric Frame", ShapeCategory.CREATIVE_BADGES, "geometric_frame", true),
    TEARDROP_PIN("Teardrop Pin", ShapeCategory.CREATIVE_BADGES, "teardrop_pin", true),
    SHARD("Abstract Shard", ShapeCategory.CREATIVE_BADGES, "shard", true),
    ASTERISK("Asterisk", ShapeCategory.CREATIVE_BADGES, "asterisk", true),
    SPARKLE_FOUR("Four-Pt Sparkle", ShapeCategory.CREATIVE_BADGES, "sparkle_four", true),
    INTERLOCKING_MARK("Interlocking Mark", ShapeCategory.CREATIVE_BADGES, "interlocking_mark", true),
    GEOMETRIC_ARROW("Geometric Arrow", ShapeCategory.CREATIVE_BADGES, "geometric_arrow", true),
    PATTERN_TILE("Pattern Tile", ShapeCategory.CREATIVE_BADGES, "pattern_tile", true),
    HALFTONE_FIELD("Halftone Field", ShapeCategory.CREATIVE_BADGES, "halftone_field", true),
    DOT_MATRIX("Dot Matrix", ShapeCategory.CREATIVE_BADGES, "dot_matrix", true),
    MOTION_STREAKS("Motion Streaks", ShapeCategory.CREATIVE_BADGES, "motion_streaks", true),
    RADIAL_SUNBURST("Radial Sunburst", ShapeCategory.CREATIVE_BADGES, "radial_sunburst", true),

    // 3. Futuristic HUDs & Tech (26 Procedural Shapes — Solid Chamfered & Notched Sci-Fi Panels first)
    HUD_TECH_PANEL("HUD Tech Panel", ShapeCategory.FUTURISTIC_HUDS, "hud_tech_panel", true),
    HUD_ANGULAR("HUD Angular", ShapeCategory.FUTURISTIC_HUDS, "hud_angular", true),
    HUD_ASYMMETRIC_NOTCHED_CARD("HUD Asymmetric Notched Card", ShapeCategory.FUTURISTIC_HUDS, "hud_asymmetric_notched_card", true),
    HUD_DUAL_CHAMFER_BANNER("HUD Dual-Chamfer Banner", ShapeCategory.FUTURISTIC_HUDS, "hud_dual_chamfer_banner", true),
    HUD_CYBER_TITLE_RIBBON("HUD Cyber Title Ribbon", ShapeCategory.FUTURISTIC_HUDS, "hud_cyber_title_ribbon", true),
    HUD_TOP_TAB_CONTAINER("HUD Top-Tab Container", ShapeCategory.FUTURISTIC_HUDS, "hud_top_tab_container", true),
    HUD_MECHA_HEX_SHIELD("HUD Mecha Hex Shield", ShapeCategory.FUTURISTIC_HUDS, "hud_mecha_hex_shield", true),
    HUD_STEPPED_QUOTE_BOX("HUD Stepped Quote Box", ShapeCategory.FUTURISTIC_HUDS, "hud_stepped_quote_box", true),
    HUD_SPLIT_HEADER_PILL("HUD Split Header Pill", ShapeCategory.FUTURISTIC_HUDS, "hud_split_header_pill", true),
    HUD_CORNER_STEP_FRAME("HUD Corner-Step Frame", ShapeCategory.FUTURISTIC_HUDS, "hud_corner_step_frame", true),
    HUD_TACTICAL_TAG("HUD Tactical Tag", ShapeCategory.FUTURISTIC_HUDS, "hud_tactical_tag", true),
    HUD_TRAPEZOID_DOCK("HUD Trapezoid Dock", ShapeCategory.FUTURISTIC_HUDS, "hud_trapezoid_dock", true),
    HUD_OCTAGON_ARMOR_PLATE("HUD Octagon Armor Plate", ShapeCategory.FUTURISTIC_HUDS, "hud_octagon_armor_plate", true),
    HUD_CHEVRON_CALLOUT("HUD Chevron Callout", ShapeCategory.FUTURISTIC_HUDS, "hud_chevron_callout", true),
    HUD_RECESSED_SIDEBAR_FRAME("HUD Recessed Sidebar Frame", ShapeCategory.FUTURISTIC_HUDS, "hud_recessed_sidebar_frame", true),
    HUD_CUT_CORNER_PILL("HUD Cut-Corner Pill", ShapeCategory.FUTURISTIC_HUDS, "hud_cut_corner_pill", true),
    HUD_CYBER_TICKET("HUD Cyber Ticket", ShapeCategory.FUTURISTIC_HUDS, "hud_cyber_ticket", true),
    HUD_SCI_FI_CREST("HUD Sci-Fi Crest", ShapeCategory.FUTURISTIC_HUDS, "hud_sci_fi_crest", true),
    HUD_HEXAGONAL("HUD Hexagonal", ShapeCategory.FUTURISTIC_HUDS, "hud_hexagonal", true),
    HUD_BRACKET("HUD Brackets", ShapeCategory.FUTURISTIC_HUDS, "hud_bracket", true),
    HUD_TARGET("HUD Target", ShapeCategory.FUTURISTIC_HUDS, "hud_target", true),
    HUD_DOUBLE_FRAME("HUD Double Frame", ShapeCategory.FUTURISTIC_HUDS, "hud_double_frame", true),
    RADIAL_INTERFACE("Radial Interface", ShapeCategory.FUTURISTIC_HUDS, "radial_interface", true),
    TECH_GRID("Tech Grid", ShapeCategory.FUTURISTIC_HUDS, "tech_grid", true),
    CIRCUIT_MARK("Circuit Mark", ShapeCategory.FUTURISTIC_HUDS, "circuit_mark", true),
    TECH_CROSS("Tech Cross", ShapeCategory.FUTURISTIC_HUDS, "tech_cross", true),

    // 4. Graphic & Reference Accents (20 Procedural Shapes)
    REF_DAISY_SUN("Petal Daisy Sun", ShapeCategory.REFERENCE_ACCENTS, "ref_daisy_sun", true),
    REF_QUAD_SPARKLE("Quad Sparkles", ShapeCategory.REFERENCE_ACCENTS, "ref_quad_sparkle", true),
    REF_ORBIT_TRIO("Orbit Trio", ShapeCategory.REFERENCE_ACCENTS, "ref_orbit_trio", true),
    REF_SPEED_LINES("Speed Lines", ShapeCategory.REFERENCE_ACCENTS, "ref_speed_lines", true),
    REF_INK_STROKES("Ink Strokes", ShapeCategory.REFERENCE_ACCENTS, "ref_ink_strokes", true),
    REF_TWINKLE_STACK("Twinkle Stack", ShapeCategory.REFERENCE_ACCENTS, "ref_twinkle_stack", true),
    REF_BURST_ARROW("Burst Arrow", ShapeCategory.REFERENCE_ACCENTS, "ref_burst_arrow", true),
    REF_MINI_STICKER_FLOWER("Sticker Flower", ShapeCategory.REFERENCE_ACCENTS, "ref_mini_sticker_flower", true),
    REF_STAGGERED_SQUARES("Pixel Squares", ShapeCategory.REFERENCE_ACCENTS, "ref_staggered_squares", true),
    REF_DOT_SWATCH("Dot Swatch", ShapeCategory.REFERENCE_ACCENTS, "ref_dot_swatch", true),
    REF_APERTURE("Camera Aperture", ShapeCategory.REFERENCE_ACCENTS, "ref_aperture", true),
    REF_PIN_SPARK("Pin Spark", ShapeCategory.REFERENCE_ACCENTS, "ref_pin_spark", true),
    REF_ROTOR("Rotor Asterisk", ShapeCategory.REFERENCE_ACCENTS, "ref_rotor", true),
    REF_TURBINE("Swirl Turbine", ShapeCategory.REFERENCE_ACCENTS, "ref_turbine", true),
    REF_FLUID_SPLAT("Fluid Splat", ShapeCategory.REFERENCE_ACCENTS, "ref_fluid_splat", true),
    REF_WINDMILL("Windmill Shards", ShapeCategory.REFERENCE_ACCENTS, "ref_windmill", true),
    REF_SATURN("Saturn Star", ShapeCategory.REFERENCE_ACCENTS, "ref_saturn", true),
    REF_COMET_RAYS("Comet Rays", ShapeCategory.REFERENCE_ACCENTS, "ref_comet_rays", true),
    REF_SPIKY_SPLAT("Spiky Splat", ShapeCategory.REFERENCE_ACCENTS, "ref_spiky_splat", true),
    REF_CONNECTED_DOTS("Connected Dots", ShapeCategory.REFERENCE_ACCENTS, "ref_connected_dots", true),

    // Consolidated / Legacy Aliases (linked to unified parametric generators for 100% project compatibility)
    RECTANGLE("Rectangle", ShapeCategory.CORE_PARAMETRIC, "smart_rectangle", false),
    ROUNDED_RECT("Rounded Rect", ShapeCategory.CORE_PARAMETRIC, "smart_rectangle", false),
    CUT_CORNER_SQUARE("Cut Corner", ShapeCategory.CORE_PARAMETRIC, "smart_rectangle", false),
    TILTED_RECT("Tilted Rect", ShapeCategory.CORE_PARAMETRIC, "smart_rectangle", false),
    TRAPEZOID("Trapezoid", ShapeCategory.CORE_PARAMETRIC, "smart_rectangle", false),
    TRIANGLE("Triangle", ShapeCategory.CORE_PARAMETRIC, "parametric_polygon", false),
    ROUNDED_TRIANGLE("Round Triangle", ShapeCategory.CORE_PARAMETRIC, "parametric_polygon", false),
    PENTAGON("Pentagon", ShapeCategory.CORE_PARAMETRIC, "parametric_polygon", false),
    HEXAGON("Hexagon", ShapeCategory.CORE_PARAMETRIC, "parametric_polygon", false),
    OCTAGON("Octagon", ShapeCategory.CORE_PARAMETRIC, "parametric_polygon", false),
    POLYGON("Polygon", ShapeCategory.CORE_PARAMETRIC, "parametric_polygon", false),
    DIAMOND("Diamond", ShapeCategory.CORE_PARAMETRIC, "parametric_polygon", false),
    STAR("Star", ShapeCategory.CORE_PARAMETRIC, "parametric_star", false),
    BLOB("Liquid Blob", ShapeCategory.CREATIVE_BADGES, "liquid_blob", false),
    RING_SEGMENT("Ring Segment", ShapeCategory.CORE_PARAMETRIC, "ring", false),
    CLOVER("Clover", ShapeCategory.CREATIVE_BADGES, "organic_four_lobe", false),
    CLOUD("Cloud", ShapeCategory.CREATIVE_BADGES, "liquid_blob", false),
    LIGHTNING("Lightning", ShapeCategory.CREATIVE_BADGES, "shard", false),
    LINE("Line", ShapeCategory.CORE_PARAMETRIC, "motion_streaks", false),
    DOUBLE_ARROW("Double Arrow", ShapeCategory.CORE_PARAMETRIC, "arrow", false),
    SPEECH_BUBBLE("Speech Bubble", ShapeCategory.CREATIVE_BADGES, "decorative_label", false),
    CHAT_BUBBLE("Chat Bubble", ShapeCategory.CREATIVE_BADGES, "decorative_label", false),
    BRACKETS("Tech Brackets", ShapeCategory.FUTURISTIC_HUDS, "hud_bracket", false),
    CROSSHAIR("Crosshair", ShapeCategory.FUTURISTIC_HUDS, "hud_target", false),
    CONTAINER("HUD Container", ShapeCategory.FUTURISTIC_HUDS, "hud_tech_panel", false),
    FLOW_CONNECTOR("Flow Connector", ShapeCategory.FUTURISTIC_HUDS, "circuit_mark", false),
    NODE("Circuit Node", ShapeCategory.FUTURISTIC_HUDS, "circuit_mark", false),
    TIMELINE_MARKER("Timeline Marker", ShapeCategory.FUTURISTIC_HUDS, "tech_cross", false),
    HUD_FRAME_1("HUD Tech Panel", ShapeCategory.FUTURISTIC_HUDS, "hud_tech_panel", false),
    HUD_FRAME_2("HUD Angular Frame", ShapeCategory.FUTURISTIC_HUDS, "hud_angular", false),
    HUD_FRAME_3("HUD Target Reticle", ShapeCategory.FUTURISTIC_HUDS, "hud_target", false),
    HUD_FRAME_4("HUD Corner Brackets", ShapeCategory.FUTURISTIC_HUDS, "hud_bracket", false),
    HUD_FRAME_5("HUD Hexagonal", ShapeCategory.FUTURISTIC_HUDS, "hud_hexagonal", false),
    HUD_FRAME_6("HUD Double Frame", ShapeCategory.FUTURISTIC_HUDS, "hud_double_frame", false),
    BEZIER_PATH("Bezier Path", ShapeCategory.CORE_PARAMETRIC, "smart_rectangle", false);

    val id: String
        get() = name

    companion object {
        val catalogEntries: List<ShapeKind> by lazy {
            entries.filter { it.showInCatalog }
        }

        fun fromShapeId(id: String): ShapeKind {
            val clean = id.trim().lowercase()
            entries.firstOrNull { it.showInCatalog && it.canonicalShapeId == clean }?.let { return it }
            entries.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.let { return it }
            entries.firstOrNull { it.canonicalShapeId == clean }?.let { return it }
            return SMART_RECTANGLE
        }
    }
}

enum class BrushCategory(val label: String) {
    CORE_STUDIO("Core Studio"),
    ALL("All"),
    STANDARD("Standard"),
    ARTISTIC("Artistic"),
    TEXTURE("Texture"),
    PATTERNS("Patterns"),
    CALLIGRAPHY("Calligraphy"),
    AIRBRUSH("Airbrush"),
    SPLATTER("Splatter"),
    NEON("Neon"),
    ERASERS("Erasers")
}

@Immutable
data class BrushPreset(
    val id: Int,
    val name: String,
    val category: BrushCategory,
    val defaultSize: Float,
    val defaultHardness: Float = 0.8f,
    val defaultOpacity: Float = 1.0f,
    val defaultSmoothness: Float = 0.5f,
    val isDashed: Boolean = false,
    val isNeonGlow: Boolean = false,
    val isSplatter: Boolean = false,
    val isCalligraphy: Boolean = false,
    val isEraser: Boolean = false,
    val patternStamp: String? = null
)

typealias StudioBrushInfo = BrushPreset

object BrushCatalog {
    val CORE_STUDIO_PRESET_IDS: List<Int> = listOf(32, 34, 41, 42, 33, 1, 0, 44, 45)

    fun brushesForCategory(category: BrushCategory): List<BrushPreset> = when (category) {
        BrushCategory.CORE_STUDIO -> CORE_STUDIO_PRESET_IDS.mapNotNull { id ->
            ALL_AVAILABLE_BRUSHES.firstOrNull { it.id == id }
        }
        BrushCategory.ALL -> ALL_AVAILABLE_BRUSHES
        else -> ALL_AVAILABLE_BRUSHES.filter { it.category == category }
    }

    // All Studio Brushes including ibisPaint X-grade Core Studio presets
    val ALL_AVAILABLE_BRUSHES: List<BrushPreset> = listOf(
        // Standard (6)
        BrushPreset(0, "Hard Round (Anti-Aliased)", BrushCategory.STANDARD, 18f, 0.96f, 1.0f, 0.5f),
        BrushPreset(1, "Soft Round", BrushCategory.STANDARD, 28f, 0.35f, 0.85f, 0.6f),
        BrushPreset(2, "Pencil", BrushCategory.STANDARD, 8f, 0.85f, 0.9f, 0.3f),
        BrushPreset(3, "Technical Pen", BrushCategory.STANDARD, 5f, 1.0f, 1.0f, 0.8f),
        BrushPreset(4, "Flat Brush", BrushCategory.STANDARD, 32f, 0.9f, 0.95f, 0.5f, isCalligraphy = true),
        BrushPreset(5, "Highlighter", BrushCategory.STANDARD, 36f, 0.95f, 0.45f, 0.7f, isCalligraphy = true),
        // Artistic (7)
        BrushPreset(6, "Watercolor", BrushCategory.ARTISTIC, 44f, 0.25f, 0.55f, 0.65f),
        BrushPreset(7, "Oil Paint", BrushCategory.ARTISTIC, 38f, 0.8f, 0.95f, 0.55f),
        BrushPreset(8, "Acrylic", BrushCategory.ARTISTIC, 34f, 0.85f, 0.9f, 0.5f),
        BrushPreset(9, "Gouache", BrushCategory.ARTISTIC, 36f, 0.7f, 0.9f, 0.6f),
        BrushPreset(10, "Pastel", BrushCategory.ARTISTIC, 30f, 0.55f, 0.8f, 0.4f, isSplatter = true),
        BrushPreset(11, "Crayon", BrushCategory.ARTISTIC, 24f, 0.65f, 0.85f, 0.35f, isSplatter = true),
        BrushPreset(12, "Ink Wash", BrushCategory.ARTISTIC, 42f, 0.3f, 0.65f, 0.7f),
        // Texture (9)
        BrushPreset(13, "Charcoal", BrushCategory.TEXTURE, 28f, 0.5f, 0.85f, 0.35f, isSplatter = true),
        BrushPreset(14, "Chalk", BrushCategory.TEXTURE, 30f, 0.45f, 0.8f, 0.4f, isSplatter = true),
        BrushPreset(15, "Sponge", BrushCategory.TEXTURE, 48f, 0.3f, 0.6f, 0.3f, isSplatter = true),
        BrushPreset(16, "Stipple", BrushCategory.TEXTURE, 26f, 0.7f, 0.9f, 0.25f, isSplatter = true),
        BrushPreset(17, "Grunge", BrushCategory.TEXTURE, 46f, 0.4f, 0.75f, 0.3f, isSplatter = true),
        BrushPreset(18, "Noise Brush", BrushCategory.TEXTURE, 38f, 0.35f, 0.7f, 0.4f, isSplatter = true),
        BrushPreset(19, "Crosshatch", BrushCategory.TEXTURE, 24f, 0.9f, 0.85f, 0.4f, isDashed = true),
        BrushPreset(20, "Halftone Dots", BrushCategory.TEXTURE, 32f, 0.95f, 0.9f, 0.5f, isDashed = true, patternStamp = "DOT"),
        BrushPreset(21, "Pixel Brush", BrushCategory.TEXTURE, 16f, 1.0f, 1.0f, 0.1f, patternStamp = "PIXEL"),
        // Patterns (6)
        BrushPreset(22, "Chain Link", BrushCategory.PATTERNS, 24f, 0.95f, 1.0f, 0.6f, isDashed = true, patternStamp = "CHAIN"),
        BrushPreset(23, "Stitching", BrushCategory.PATTERNS, 16f, 0.95f, 1.0f, 0.65f, isDashed = true, patternStamp = "STITCH"),
        BrushPreset(24, "Star Stamp", BrushCategory.PATTERNS, 30f, 0.95f, 1.0f, 0.5f, isDashed = true, patternStamp = "STAR"),
        BrushPreset(25, "Heart Stamp", BrushCategory.PATTERNS, 30f, 0.95f, 1.0f, 0.5f, isDashed = true, patternStamp = "HEART"),
        BrushPreset(26, "Leaf Scatter", BrushCategory.PATTERNS, 34f, 0.85f, 0.9f, 0.45f, isSplatter = true, patternStamp = "LEAF"),
        BrushPreset(27, "Bubble Trail", BrushCategory.PATTERNS, 32f, 0.75f, 0.75f, 0.5f, isSplatter = true, patternStamp = "BUBBLE"),
        // Calligraphy (4)
        BrushPreset(28, "Fountain Pen", BrushCategory.CALLIGRAPHY, 16f, 0.98f, 1.0f, 0.8f, isCalligraphy = true),
        BrushPreset(29, "Ribbon Brush", BrushCategory.CALLIGRAPHY, 34f, 0.85f, 0.8f, 0.85f, isCalligraphy = true),
        BrushPreset(30, "Chisel Tip", BrushCategory.CALLIGRAPHY, 28f, 0.98f, 1.0f, 0.75f, isCalligraphy = true),
        BrushPreset(31, "Gothic Pen", BrushCategory.CALLIGRAPHY, 24f, 1.0f, 1.0f, 0.8f, isCalligraphy = true),
        // Airbrush (5 ibisPaint-class radial LUT profiles)
        BrushPreset(32, "Airbrush (Normal)", BrushCategory.AIRBRUSH, 120f, 0.12f, 0.45f, 0.7f),
        BrushPreset(33, "Airbrush (Triangle)", BrushCategory.AIRBRUSH, 140f, 0.25f, 0.65f, 0.68f),
        BrushPreset(34, "Airbrush (Trapezoid 20%)", BrushCategory.AIRBRUSH, 160f, 0.2f, 0.55f, 0.72f),
        BrushPreset(41, "Airbrush (Trapezoid 40%)", BrushCategory.AIRBRUSH, 180f, 0.4f, 0.65f, 0.72f),
        BrushPreset(42, "Airbrush (Trapezoid 60%)", BrushCategory.AIRBRUSH, 200f, 0.6f, 0.75f, 0.72f),
        // Splatter (3)
        BrushPreset(35, "Ink Splatter", BrushCategory.SPLATTER, 54f, 0.9f, 0.95f, 0.25f, isSplatter = true),
        BrushPreset(36, "Paint Droplets", BrushCategory.SPLATTER, 48f, 0.85f, 0.9f, 0.3f, isSplatter = true),
        BrushPreset(37, "Confetti Spray", BrushCategory.SPLATTER, 56f, 0.95f, 0.95f, 0.3f, isSplatter = true, patternStamp = "CONFETTI"),
        // Neon (2)
        BrushPreset(38, "Neon Glow", BrushCategory.NEON, 26f, 0.6f, 1.0f, 0.75f, isNeonGlow = true),
        BrushPreset(39, "Laser Beam", BrushCategory.NEON, 18f, 0.9f, 1.0f, 0.85f, isNeonGlow = true),
        // Erasers (2)
        BrushPreset(40, "Soft Eraser", BrushCategory.ERASERS, 64f, 0.30f, 1.0f, 0.5f, isEraser = true),
        BrushPreset(43, "Hard Eraser", BrushCategory.ERASERS, 48f, 0.96f, 1.0f, 0.5f, isEraser = true),
        // Core Studio Pro Inking & Grain (2)
        BrushPreset(44, "G-Pen / Ink", BrushCategory.STANDARD, 14f, 0.97f, 1.0f, 0.72f),
        BrushPreset(45, "Textured Grain / Spray", BrushCategory.AIRBRUSH, 110f, 0.25f, 0.65f, 0.55f, isSplatter = true)
    )
}
