package com.zenith.studio.data.models

import androidx.compose.runtime.Immutable

enum class ShapeControlType {
    SLIDER,
    STEPPER,
    SELECT,
    BOOLEAN
}

@Immutable
data class ShapeSelectOption(
    val label: String,
    val value: String
)

@Immutable
data class ShapeParameterSpec(
    val key: String,
    val label: String,
    val type: ShapeControlType = ShapeControlType.SLIDER,
    val min: Float = 0f,
    val max: Float = 100f,
    val step: Float = 1f,
    val defaultVal: Float = 0f,
    val options: List<ShapeSelectOption> = emptyList(),
    val unit: String = ""
)

@Immutable
data class ShapeSchemaDef(
    val shapeId: String,
    val name: String,
    val category: ShapeCategory,
    val isClosedPath: Boolean = true,
    val useEvenOddFill: Boolean = false,
    val parameters: List<ShapeParameterSpec>
) {
    fun defaultParamsMap(): Map<String, Float> = parameters.associate { it.key to it.defaultVal }
}

object ProceduralShapeSchemas {

    private fun slider(key: String, label: String, min: Float, max: Float, defaultVal: Float, step: Float = 1f, unit: String = "") =
        ShapeParameterSpec(key, label, ShapeControlType.SLIDER, min, max, step, defaultVal, unit = unit)

    private fun stepper(key: String, label: String, min: Int, max: Int, defaultVal: Int) =
        ShapeParameterSpec(key, label, ShapeControlType.STEPPER, min.toFloat(), max.toFloat(), 1f, defaultVal.toFloat())

    private fun boolToggle(key: String, label: String, defaultBool: Boolean) =
        ShapeParameterSpec(key, label, ShapeControlType.BOOLEAN, 0f, 1f, 1f, if (defaultBool) 1f else 0f)

    private fun select(key: String, label: String, options: List<Pair<String, String>>, defaultIndex: Int = 0) =
        ShapeParameterSpec(
            key = key,
            label = label,
            type = ShapeControlType.SELECT,
            min = 0f,
            max = (options.size - 1).coerceAtLeast(0).toFloat(),
            step = 1f,
            defaultVal = defaultIndex.toFloat(),
            options = options.map { ShapeSelectOption(it.first, it.second) }
        )

    val ALL_SCHEMAS: Map<String, ShapeSchemaDef> by lazy {
        listOf(
            // ================= 1. CORE & PARAMETRIC (11 Core + 4 Studio) =================
            ShapeSchemaDef(
                shapeId = "smart_rectangle", name = "Smart Rectangle", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    // Corners
                    boolToggle("cornersLinked", "Link Corners", true),
                    slider("cornerRadius", "Corner Radius", 0f, 2000f, 10f, 1f, " px"),
                    select("cornerStyle", "Corner Style", listOf("Round" to "round", "Chamfer" to "chamfer", "Scoop" to "scoop"), 0),
                    slider("tlRadius", "Top-Left Radius", 0f, 2000f, 10f, 1f, " px"),
                    select("tlStyle", "Top-Left Style", listOf("Round" to "round", "Chamfer" to "chamfer", "Scoop" to "scoop"), 0),
                    slider("trRadius", "Top-Right Radius", 0f, 2000f, 10f, 1f, " px"),
                    select("trStyle", "Top-Right Style", listOf("Round" to "round", "Chamfer" to "chamfer", "Scoop" to "scoop"), 0),
                    slider("brRadius", "Bottom-Right Radius", 0f, 2000f, 10f, 1f, " px"),
                    select("brStyle", "Bottom-Right Style", listOf("Round" to "round", "Chamfer" to "chamfer", "Scoop" to "scoop"), 0),
                    slider("blRadius", "Bottom-Left Radius", 0f, 2000f, 10f, 1f, " px"),
                    select("blStyle", "Bottom-Left Style", listOf("Round" to "round", "Chamfer" to "chamfer", "Scoop" to "scoop"), 0),
                    // Edge Notches
                    boolToggle("notchLeft", "Left Notch", false),
                    boolToggle("notchRight", "Right Notch", false),
                    boolToggle("notchTop", "Top Notch", false),
                    boolToggle("notchBottom", "Bottom Notch", false),
                    select("notchShape", "Notch Shape", listOf("Semicircle" to "semicircle", "V-Cut" to "vcut", "Square Slot" to "slot"), 0),
                    slider("notchRadius", "Notch Radius", 0f, 80f, 18f, 1f, " px"),
                    slider("notchPosition", "Notch Position", 10f, 90f, 50f, 1f, "%"),
                    // Edge Perforations / Serrations
                    boolToggle("perfLeft", "Left Perforation", false),
                    boolToggle("perfRight", "Right Perforation", false),
                    boolToggle("perfTop", "Top Perforation", false),
                    boolToggle("perfBottom", "Bottom Perforation", false),
                    select("toothStyle", "Tooth Style", listOf("Scallop" to "scallop", "Zigzag" to "zigzag"), 0),
                    stepper("toothCount", "Tooth Count", 3, 30, 8),
                    slider("toothDepth", "Tooth Depth", 2f, 24f, 8f, 1f, " px"),
                    // Internal Stub Divider (Tear Line)
                    boolToggle("stubEnabled", "Stub Divider Line", false),
                    select("stubOrientation", "Orientation", listOf("Vertical" to "vertical", "Horizontal" to "horizontal"), 0),
                    slider("stubPosition", "Divider Position", 10f, 90f, 75f, 1f, "%"),
                    slider("stubDashLength", "Dash Length", 4f, 40f, 12f, 1f, " px"),
                    slider("stubGap", "Dash Gap", 2f, 32f, 8f, 1f, " px"),
                    slider("stubThickness", "Line Thickness", 1f, 16f, 4f, 0.5f, " px"),
                    select("stubRenderMode", "Render Mode", listOf("Knockout" to "knockout", "Overlay Stroke" to "overlay"), 0),
                    // Transform & Taper
                    slider("skewX", "Skew X", -85f, 85f, 0f, 1f, "°"),
                    slider("skewY", "Skew Y", -85f, 85f, 0f, 1f, "°"),
                    slider("topTaper", "Trapezoid Taper", -100f, 100f, 0f, 1f, "%")
                )
            ),
            ShapeSchemaDef(
                shapeId = "parametric_polygon", name = "Regular Polygon", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    stepper("sides", "Sides (3..24)", 3, 24, 6),
                    slider("cornerRadius", "Point Roundness", 0f, 2000f, 0f, 1f, " px"),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "parametric_star", name = "Star / Burst", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    stepper("points", "Points / Rays", 3, 32, 5),
                    slider("outerRadius", "Outer Radius", 20f, 100f, 100f, 1f, "%"),
                    slider("innerRadius", "Inner Radius", 10f, 95f, 45f, 1f, "%"),
                    slider("cornerRadius", "Point Roundness", 0f, 25f, 0f, 1f),
                    slider("asymmetry", "Asymmetry / Seed", 0f, 35f, 0f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "circle", name = "Circle", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    slider("radius", "Radius", 10f, 100f, 100f, 1f, "%")
                )
            ),
            ShapeSchemaDef(
                shapeId = "ellipse", name = "Ellipse / Oval", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    slider("radiusX", "Radius X", 10f, 100f, 100f, 1f, "%"),
                    slider("radiusY", "Radius Y", 10f, 100f, 70f, 1f, "%"),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "heart", name = "Heart", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    slider("width", "Width", 30f, 100f, 96f, 1f, "%"),
                    slider("height", "Height", 30f, 100f, 92f, 1f, "%"),
                    slider("cleftDepth", "Cleft Depth", 0f, 30f, 14f, 1f),
                    slider("tipSharpness", "Tip Sharpness", 0f, 100f, 50f, 1f, "%")
                )
            ),
            ShapeSchemaDef(
                shapeId = "cross", name = "Cross", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    slider("armThickness", "Arm Thickness", 10f, 85f, 32f, 1f, "%"),
                    slider("cornerRadius", "Corner Roundness", 0f, 20f, 0f, 1f),
                    slider("armRatio", "Crossbar Position", 20f, 80f, 50f, 1f, "%")
                )
            ),
            ShapeSchemaDef(
                shapeId = "arrow", name = "Arrow / Bi-Arrow", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    slider("headWidth", "Head Width", 20f, 96f, 64f, 1f, "%"),
                    slider("headLength", "Head Length", 10f, 60f, 34f, 1f, "%"),
                    slider("shaftThickness", "Shaft Thickness", 6f, 60f, 26f, 1f, "%"),
                    slider("cornerRadius", "Point Roundness", 0f, 20f, 0f, 1f),
                    boolToggle("doubleHeaded", "Double Headed", false)
                )
            ),
            ShapeSchemaDef(
                shapeId = "spiral", name = "Spiral", category = ShapeCategory.CORE_PARAMETRIC, isClosedPath = false,
                parameters = listOf(
                    stepper("turns", "Turns (1..15)", 1, 15, 3),
                    slider("spacing", "Tightness / Expansion", 0.2f, 3f, 1.5f, 0.1f),
                    slider("strokeWidth", "Stroke Width", 1.5f, 10f, 4.5f, 0.5f),
                    slider("innerRadius", "Start Radius", 0f, 30f, 5f, 1f),
                    select("spiralType", "Spiral Mode", listOf("Archimedean" to "archimedean", "Logarithmic" to "logarithmic"), 0)
                )
            ),
            ShapeSchemaDef(
                shapeId = "wave", name = "Sine Wave", category = ShapeCategory.CORE_PARAMETRIC, isClosedPath = false,
                parameters = listOf(
                    slider("amplitude", "Amplitude", 2f, 40f, 18f, 1f),
                    stepper("frequency", "Frequency / Cycles", 1, 10, 3),
                    slider("phase", "Phase Shift", 0f, 360f, 0f, 1f, "°"),
                    slider("thickness", "Thickness", 2f, 20f, 7f, 0.5f),
                    boolToggle("closedBottom", "Closed Bottom Fill", false)
                )
            ),
            ShapeSchemaDef(
                shapeId = "gear", name = "Mechanical Gear", category = ShapeCategory.CORE_PARAMETRIC, useEvenOddFill = true,
                parameters = listOf(
                    stepper("teeth", "Teeth Count (4..32)", 4, 32, 12),
                    slider("toothDepth", "Tooth Depth", 2f, 25f, 11f, 1f),
                    slider("bevel", "Tooth Taper", 0f, 10f, 3f, 0.5f),
                    slider("cornerRadius", "Point Roundness", 0f, 15f, 0f, 1f),
                    slider("shaftRadius", "Inner Bore / Hole Radius", 0f, 35f, 15f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ring", name = "Ring / Donut", category = ShapeCategory.CORE_PARAMETRIC, useEvenOddFill = true,
                parameters = listOf(
                    slider("outerRadius", "Outer Radius", 20f, 100f, 96f, 1f, "%"),
                    slider("innerRadius", "Inner Hole Radius", 5f, 92f, 54f, 1f, "%"),
                    slider("sweepAngle", "Sweep Angle", 30f, 360f, 360f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "pie_slice", name = "Pie Slice", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    slider("sweepAngle", "Slice Angle", 15f, 345f, 270f, 1f, "°"),
                    slider("startAngle", "Start Rotation", 0f, 360f, 35f, 1f, "°"),
                    slider("innerRadius", "Inner Cutout", 0f, 75f, 0f, 1f, "%")
                )
            ),
            ShapeSchemaDef(
                shapeId = "shield", name = "Shield Crest", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    slider("shoulderHeight", "Shoulder Drop", 5f, 45f, 20f, 1f),
                    slider("bellyCurve", "Crest Curvature", 10f, 60f, 28f, 1f),
                    slider("topDip", "Crown Dip", -15f, 15f, 0f, 1f),
                    slider("cornerRadius", "Point Roundness", 0f, 15f, 0f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "crescent", name = "Crescent Moon", category = ShapeCategory.CORE_PARAMETRIC,
                parameters = listOf(
                    slider("phaseOffset", "Crescent Thickness", 10f, 45f, 24f, 1f),
                    slider("cutoutScale", "Inner Cutout Scale", 55f, 115f, 88f, 1f, "%"),
                    slider("tiltAngle", "Tilt Angle", -180f, 180f, -15f, 1f, "°")
                )
            ),

            // ================= 2. CREATIVE & BADGES (31 Shapes) =================
            ShapeSchemaDef(
                shapeId = "wavy_seal", name = "Wavy Seal", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    stepper("lobes", "Scallop / Lobe Count", 4, 30, 14),
                    slider("waveDepth", "Wave Amplitude", 1f, 18f, 7f, 1f),
                    slider("innerRingRatio", "Inner Ring Ratio", 0f, 75f, 0f, 1f, "%"),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "scalloped_badge", name = "Scalloped Badge", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    stepper("scallops", "Scallop Count", 6, 32, 16),
                    slider("amplitude", "Ridge Depth", 1f, 20f, 8f, 1f),
                    slider("cornerRadius", "Point Roundness", 0f, 20f, 6f, 1f),
                    slider("innerRingRatio", "Inner Ring Ratio", 0f, 75f, 0f, 1f, "%")
                )
            ),
            ShapeSchemaDef(
                shapeId = "burst_sticker", name = "Burst Sticker", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("points", "Points", 5, 36, 14),
                    slider("outerRadius", "Outer Radius", 20f, 100f, 100f, 1f, "%"),
                    slider("innerRadius", "Inner Radius", 10f, 95f, 72f, 1f, "%"),
                    slider("roundness", "Point Roundness", 0f, 25f, 3f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "starburst", name = "Eight Point Starburst", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("points", "Points / Rays", 4, 36, 8),
                    slider("outerRadius", "Outer Radius", 20f, 100f, 100f, 1f, "%"),
                    slider("innerRadius", "Inner Radius", 5f, 95f, 44f, 1f, "%"),
                    slider("cornerRadius", "Point Roundness", 0f, 25f, 0f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "explosion_burst", name = "Sharp Explosion", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("points", "Points / Rays", 5, 30, 13),
                    slider("outerRadius", "Outer Radius", 20f, 100f, 100f, 1f, "%"),
                    slider("innerRadius", "Inner Radius", 5f, 95f, 38f, 1f, "%"),
                    slider("irregularity", "Asymmetry / Irregularity", 0f, 35f, 18f, 1f),
                    slider("roundness", "Point Roundness", 0f, 25f, 0f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "liquid_blob", name = "Liquid Blob", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("complexity", "Lobe Count", 3, 12, 6),
                    slider("irregularity", "Wobble / Irregularity", 0f, 20f, 8f, 1f),
                    slider("seed", "Seed", 0f, 999f, 12f, 1f),
                    slider("smoothness", "Smoothness", 1f, 10f, 7f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "asymmetric_blob", name = "Asymmetric Blob", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("complexity", "Lobe Count", 3, 12, 5),
                    slider("seed", "Seed", 0f, 999f, 21f, 1f),
                    slider("stretchX", "Stretch X", 50f, 130f, 100f, 1f, "%"),
                    slider("stretchY", "Stretch Y", 50f, 130f, 100f, 1f, "%")
                )
            ),
            ShapeSchemaDef(
                shapeId = "organic_frame", name = "Organic Frame", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    stepper("complexity", "Lobe Count", 3, 12, 7),
                    slider("seed", "Seed", 0f, 999f, 10f, 1f),
                    slider("inset", "Frame Thickness", 3f, 20f, 10f, 1f),
                    slider("smoothness", "Smoothness", 1f, 10f, 7f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "organic_four_lobe", name = "Four Lobed Organic", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    slider("lobeSize", "Lobe Size", 15f, 45f, 36f, 1f),
                    slider("waistDepth", "Waist Depth", 0f, 30f, 15f, 1f),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "radial_organic", name = "Radial Organic Mark", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("lobes", "Lobe Count", 3, 12, 5),
                    slider("lobeDepth", "Lobe Depth", 2f, 20f, 12f, 1f),
                    slider("centerRadius", "Center Radius", 10f, 35f, 27f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "abstract_swirl", name = "Abstract Swirl", category = ShapeCategory.CREATIVE_BADGES, isClosedPath = false,
                parameters = listOf(
                    slider("turns", "Turns", 1f, 5f, 2f, 0.5f),
                    slider("spacing", "Coil Spacing", 3f, 18f, 10f, 1f),
                    slider("thickness", "Ribbon Thickness", 1f, 12f, 5f, 0.5f),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "directional_swirl", name = "Directional Swirl", category = ShapeCategory.CREATIVE_BADGES, isClosedPath = false,
                parameters = listOf(
                    slider("turns", "Turns", 1f, 6f, 3f, 0.5f),
                    slider("spacing", "Coil Spacing", 3f, 18f, 10f, 1f),
                    select("direction", "Direction", listOf("Clockwise" to "clockwise", "Counter-Clockwise" to "counterclockwise"), 0),
                    slider("thickness", "Stroke Thickness", 1f, 10f, 4f, 0.5f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "abstract_flower", name = "Abstract Flower", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("petals", "Petals", 3, 14, 6),
                    slider("petalLength", "Petal Length", 10f, 40f, 32f, 1f),
                    slider("petalWidth", "Petal Width", 10f, 80f, 50f, 1f),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "flower_sticker", name = "Flower Sticker", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    stepper("petals", "Petals", 4, 16, 8),
                    slider("petalWidth", "Petal Width", 10f, 80f, 55f, 1f),
                    slider("petalLength", "Petal Length", 10f, 45f, 40f, 1f),
                    slider("centerRadius", "Center Hole Radius", 0f, 20f, 0f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "rounded_sticker", name = "Rounded Sticker", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    slider("cornerRadius", "Corner Radius", 0f, 20f, 14f, 1f),
                    slider("edgeVariation", "Edge Variation", 0f, 15f, 5f, 1f),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "decorative_label", name = "Decorative Label", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    slider("cutSize", "Corner Cut Size", 0f, 20f, 10f, 1f),
                    slider("sideNotch", "Side Notch Depth", 0f, 14f, 6f, 1f),
                    slider("cornerRadius", "Corner Roundness", 0f, 15f, 3f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "arch_portal", name = "Arch Portal", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    slider("width", "Pillar Width", 20f, 90f, 80f, 1f),
                    slider("height", "Portal Height", 30f, 90f, 88f, 1f),
                    slider("archHeight", "Arch Crown Ratio", 10f, 45f, 38f, 1f),
                    slider("innerInset", "Inner Frame Inset", 0f, 20f, 0f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "double_arch", name = "Double Arch", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    slider("width", "Pillar Width", 30f, 90f, 80f, 1f),
                    slider("height", "Portal Height", 30f, 90f, 85f, 1f),
                    slider("inset", "Inner Frame Inset", 3f, 18f, 9f, 1f),
                    slider("archHeight", "Arch Crown Ratio", 10f, 40f, 30f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "editorial_window", name = "Editorial Window", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    slider("cornerRadius", "Corner Radius", 0f, 22f, 8f, 1f),
                    slider("topCurve", "Arch Crown Ratio", 0f, 30f, 24f, 1f),
                    slider("sideInset", "Pillar Width Inset", 0f, 20f, 5f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "geometric_frame", name = "Geometric Frame", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "Chamfer / Corner Size", 2f, 25f, 13f, 1f),
                    slider("inset", "Frame Thickness", 2f, 18f, 9f, 1f),
                    select("cornerStyle", "Corner Style", listOf("Chamfer" to "chamfer", "Round" to "round", "Scoop" to "scoop"), 0)
                )
            ),
            ShapeSchemaDef(
                shapeId = "teardrop_pin", name = "Teardrop Pin", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    slider("tipOffset", "Tip Offset", -20f, 20f, 0f, 1f),
                    slider("headRadius", "Head Radius", 12f, 35f, 30f, 1f),
                    slider("headWidth", "Head Width", 20f, 80f, 60f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "shard", name = "Abstract Shard", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("points", "Vertices", 3, 12, 5),
                    slider("spread", "Radial Spread", 10f, 45f, 40f, 1f),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°"),
                    slider("asymmetry", "Asymmetry", 0f, 35f, 20f, 1f),
                    slider("roundness", "Point Roundness", 0f, 20f, 0f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "asterisk", name = "Decorative Asterisk", category = ShapeCategory.CREATIVE_BADGES, isClosedPath = false,
                parameters = listOf(
                    stepper("arms", "Arms", 3, 16, 8),
                    slider("armThickness", "Arm Thickness", 1f, 12f, 5f, 0.5f),
                    slider("armLength", "Arm Length", 15f, 48f, 42f, 1f),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "sparkle_four", name = "Four Point Sparkle", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    slider("armLength", "Arm Length", 15f, 48f, 45f, 1f),
                    slider("waistWidth", "Waist Width", 2f, 24f, 9f, 1f),
                    slider("roundness", "Roundness", 0f, 20f, 3f, 1f),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "interlocking_mark", name = "Interlocking Symbol", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("segments", "Segments", 2, 8, 3),
                    slider("gap", "Segment Gap", 1f, 14f, 6f, 1f, "°"),
                    slider("thickness", "Ring Thickness", 2f, 15f, 7f, 1f),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "geometric_arrow", name = "Geometric Arrow", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    slider("headWidth", "Head Width", 12f, 75f, 52f, 1f),
                    slider("headLength", "Head Length", 10f, 40f, 30f, 1f),
                    slider("shaftThickness", "Shaft Thickness", 4f, 35f, 16f, 1f),
                    slider("roundness", "Point Roundness", 0f, 18f, 0f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "pattern_tile", name = "Decorative Pattern Tile", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    select("motif", "Motif Style", listOf("Diamond" to "diamond", "Cross" to "cross", "Dot" to "dot"), 0),
                    stepper("rows", "Rows", 2, 9, 5),
                    stepper("columns", "Columns", 2, 9, 5),
                    slider("spacing", "Grid Spacing", 2f, 18f, 8f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "halftone_field", name = "Halftone Field", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    stepper("rows", "Rows", 3, 12, 9),
                    stepper("columns", "Columns", 3, 12, 9),
                    slider("dotRadius", "Dot Scale / Falloff", 1f, 6f, 4f, 0.5f),
                    select("fadeDirection", "Fade Direction", listOf("Left" to "left", "Right" to "right", "Top" to "top", "Bottom" to "bottom"), 0)
                )
            ),
            ShapeSchemaDef(
                shapeId = "dot_matrix", name = "Dot Matrix", category = ShapeCategory.CREATIVE_BADGES, useEvenOddFill = true,
                parameters = listOf(
                    stepper("rows", "Rows", 2, 12, 6),
                    stepper("columns", "Columns", 2, 12, 6),
                    slider("dotRadius", "Dot Scale", 1f, 6f, 3f, 0.5f),
                    slider("spacing", "Spacing", 5f, 15f, 11f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "motion_streaks", name = "Motion Streaks", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("count", "Streak Count", 2, 9, 4),
                    slider("spacing", "Vertical Spacing", 3f, 13f, 8f, 1f),
                    slider("length", "Streak Length", 15f, 80f, 65f, 1f),
                    slider("thickness", "Streak Thickness", 1f, 8f, 3f, 0.5f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "radial_sunburst", name = "Radial Sunburst", category = ShapeCategory.CREATIVE_BADGES,
                parameters = listOf(
                    stepper("rays", "Ray Count", 4, 32, 16),
                    slider("outerRadius", "Outer Radius", 20f, 100f, 100f, 1f, "%"),
                    slider("innerRadius", "Inner Radius", 0f, 85f, 40f, 1f, "%"),
                    slider("rayWidth", "Ray Width", 10f, 85f, 50f, 1f, "%")
                )
            ),

            // ================= 3. FUTURISTIC HUDS & TECH (26 Shapes) =================
            ShapeSchemaDef(
                shapeId = "hud_tech_panel", name = "HUD Tech Panel", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "Chamfer Size", 3f, 28f, 12f, 1f),
                    slider("notchWidth", "Notch Width", 5f, 45f, 22f, 1f),
                    slider("notchDepth", "Notch Depth", 3f, 18f, 8f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_angular", name = "HUD Angular", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "Chamfer Size", 3f, 28f, 14f, 1f),
                    slider("notchWidth", "Notch Width", 4f, 45f, 26f, 1f),
                    slider("notchDepth", "Notch Depth", 2f, 16f, 6f, 1f),
                    boolToggle("hollowFrame", "Hollow Frame Mode", false)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_asymmetric_notched_card", name = "HUD Asymmetric Notched Card", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "Top-Left / Bottom-Right Chamfer", 4f, 34f, 18f, 1f),
                    slider("notchWidth", "Bottom Step Span", 12f, 55f, 32f, 1f),
                    slider("notchDepth", "Bottom Step Depth", 2f, 18f, 8f, 1f),
                    slider("cornerRadius", "Corner Smoothing", 0f, 12f, 0f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_dual_chamfer_banner", name = "HUD Dual-Chamfer Banner", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "Diagonal Corner Cut", 4f, 36f, 20f, 1f),
                    slider("minorCut", "Opposite Corner Cut", 0f, 24f, 6f, 1f),
                    slider("notchWidth", "Edge Accent Width", 0f, 45f, 24f, 1f),
                    slider("notchDepth", "Edge Accent Depth", 0f, 14f, 5f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_cyber_title_ribbon", name = "HUD Cyber Title Ribbon", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("slant", "Side Slant Angle", 4f, 32f, 16f, 1f),
                    slider("notchWidth", "Top & Bottom Tab Width", 10f, 55f, 30f, 1f),
                    slider("notchDepth", "Tab Step Depth", 2f, 16f, 6f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_top_tab_container", name = "HUD Top-Tab Container", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("tabWidth", "Header Tab Width", 18f, 70f, 42f, 1f),
                    slider("tabHeight", "Header Tab Height", 4f, 22f, 11f, 1f),
                    slider("cutSize", "Corner Chamfer", 2f, 26f, 12f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_mecha_hex_shield", name = "HUD Mecha Hex Shield", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "Crown & Base Taper", 8f, 38f, 22f, 1f),
                    slider("sideNotch", "Side Armor Indent", 0f, 18f, 7f, 1f),
                    slider("notchDepth", "Crown Notch Depth", 0f, 16f, 6f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_stepped_quote_box", name = "HUD Stepped Quote Box", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("stepSpan", "Stepped Header Span", 15f, 65f, 38f, 1f),
                    slider("stepDepth", "Step Offset Depth", 3f, 20f, 9f, 1f),
                    slider("cutSize", "Corner Chamfer", 2f, 26f, 12f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_split_header_pill", name = "HUD Split Header Pill", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "End Cap Chamfer", 6f, 38f, 22f, 1f),
                    slider("notchWidth", "Center Split Width", 8f, 48f, 24f, 1f),
                    slider("notchDepth", "Split Notch Depth", 2f, 16f, 6f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_corner_step_frame", name = "HUD Corner-Step Frame", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("stepSize", "Corner L-Step Width", 6f, 34f, 16f, 1f),
                    slider("stepDepth", "Corner L-Step Depth", 3f, 22f, 8f, 1f),
                    slider("cutSize", "Inner Bevel", 0f, 16f, 4f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_tactical_tag", name = "HUD Tactical Tag", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("pointLength", "Right Arrow Tip Length", 8f, 40f, 22f, 1f),
                    slider("cutSize", "Left Corner Chamfer", 2f, 26f, 12f, 1f),
                    slider("holeRadius", "Keyhole Slot Size", 0f, 14f, 5f, 0.5f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_trapezoid_dock", name = "HUD Trapezoid Dock", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("taper", "Top/Bottom Taper", 4f, 36f, 18f, 1f),
                    slider("cutSize", "Corner Chamfer", 2f, 22f, 9f, 1f),
                    slider("notchDepth", "Center Dock Lip", 0f, 16f, 6f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_octagon_armor_plate", name = "HUD Octagon Armor Plate", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "Octagon Chamfer", 6f, 36f, 20f, 1f),
                    slider("sideNotch", "Side Bay Indent", 0f, 18f, 6f, 1f),
                    slider("notchWidth", "Side Bay Span", 8f, 44f, 24f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_chevron_callout", name = "HUD Chevron Callout", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("chevronDepth", "Chevron Nose Projection", 6f, 34f, 18f, 1f),
                    slider("cutSize", "Tail Corner Chamfer", 2f, 26f, 12f, 1f),
                    slider("tailNotch", "Tail Indent Depth", 0f, 24f, 10f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_recessed_sidebar_frame", name = "HUD Recessed Sidebar Frame", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("recessSpan", "Sidebar Recess Height", 16f, 68f, 44f, 1f),
                    slider("recessDepth", "Sidebar Recess Depth", 3f, 22f, 9f, 1f),
                    slider("cutSize", "Corner Chamfer", 4f, 28f, 14f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_cut_corner_pill", name = "HUD Cut-Corner Pill", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "Chamfer Size", 4f, 34f, 16f, 1f),
                    slider("cornerRadius", "Fillet Smoothing", 0f, 18f, 4f, 1f),
                    slider("notchWidth", "Top Accent Notch", 0f, 42f, 18f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_cyber_ticket", name = "HUD Cyber Ticket", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("StubNotch", "Ticket Stub Bite Depth", 4f, 22f, 11f, 1f),
                    slider("stubPos", "Ticket Stub Position", 20f, 80f, 70f, 1f, "%"),
                    slider("cutSize", "Outer Corner Chamfer", 2f, 26f, 12f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_sci_fi_crest", name = "HUD Sci-Fi Crest", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("crownCut", "Crown Bevel Width", 6f, 36f, 18f, 1f),
                    slider("pointHeight", "Bottom Point Start", 45f, 85f, 66f, 1f, "%"),
                    slider("notchDepth", "Top Crown Dip", 0f, 18f, 7f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_hexagonal", name = "Hexagonal HUD Panel", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("cutSize", "Chamfer Size", 8f, 32f, 24f, 1f),
                    slider("notchDepth", "Notch Depth", 2f, 15f, 7f, 1f),
                    boolToggle("cornerTicks", "Corner Brackets / Ticks", true)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_bracket", name = "Floating Corner Brackets", category = ShapeCategory.FUTURISTIC_HUDS, isClosedPath = false,
                parameters = listOf(
                    slider("bracketGap", "Bracket Gap", 5f, 35f, 16f, 1f),
                    slider("bracketLength", "Bracket Length", 10f, 38f, 26f, 1f),
                    slider("strokeWidth", "Stroke Width", 1.5f, 8f, 3.5f, 0.5f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_target", name = "Target Acquisition Brackets", category = ShapeCategory.FUTURISTIC_HUDS, isClosedPath = false,
                parameters = listOf(
                    slider("bracketGap", "Bracket Gap", 5f, 35f, 16f, 1f),
                    slider("tickLength", "Tick Marks Length", 3f, 18f, 10f, 1f),
                    boolToggle("cornerTicks", "Tick Marks", true)
                )
            ),
            ShapeSchemaDef(
                shapeId = "hud_double_frame", name = "Dual Outline Tech Frame", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("inset", "Frame Inset", 4f, 16f, 9f, 1f),
                    slider("lineGap", "Line Gap", 2f, 10f, 5f, 1f),
                    slider("cutSize", "Chamfer Size", 2f, 16f, 9f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "radial_interface", name = "Radial Interface", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    stepper("segments", "Ring Divisions", 3, 24, 12),
                    slider("outerRadius", "Outer Radius", 30f, 100f, 96f, 1f, "%"),
                    slider("innerRadius", "Inner Radius", 10f, 88f, 60f, 1f, "%"),
                    slider("gap", "Division Gap", 1f, 20f, 7f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "tech_grid", name = "Tech Grid", category = ShapeCategory.FUTURISTIC_HUDS, isClosedPath = false, useEvenOddFill = true,
                parameters = listOf(
                    stepper("rows", "Rows", 2, 12, 7),
                    stepper("columns", "Columns", 2, 12, 7),
                    slider("lineThickness", "Line Thickness", 1f, 8f, 2.5f, 0.5f),
                    slider("spacing", "Spacing", 5f, 15f, 12f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "circuit_mark", name = "Circuit Mark", category = ShapeCategory.FUTURISTIC_HUDS, isClosedPath = false, useEvenOddFill = true,
                parameters = listOf(
                    stepper("branches", "Branches", 2, 8, 4),
                    slider("lineThickness", "Trace Thickness", 1f, 8f, 3f, 0.5f),
                    slider("nodeRadius", "Node Radius", 1f, 7f, 4f, 0.5f),
                    slider("spacing", "Branch Spacing", 5f, 15f, 11f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "tech_cross", name = "Tech Cross", category = ShapeCategory.FUTURISTIC_HUDS, useEvenOddFill = true,
                parameters = listOf(
                    slider("armThickness", "Arm Thickness", 8f, 40f, 23f, 1f),
                    slider("notchDepth", "Notch Depth", 0f, 12f, 6f, 1f),
                    boolToggle("cornerTicks", "Corner Ticks", true)
                )
            ),

            // ================= 4. GRAPHIC & REFERENCE ACCENTS (20 Shapes) =================
            ShapeSchemaDef(
                shapeId = "ref_daisy_sun", name = "Petal Daisy Sun", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    stepper("petals", "Petals", 8, 32, 20),
                    slider("petalLength", "Petal Length", 12f, 42f, 35f, 1f),
                    slider("petalWidth", "Petal Width", 2f, 15f, 7f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_quad_sparkle", name = "Four Diamond Sparkles", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    slider("scale", "Sparkle Scale", 40f, 100f, 85f, 1f, "%"),
                    slider("gap", "Cluster Gap", 0f, 18f, 6f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_orbit_trio", name = "Orbit Ribbon Trio", category = ShapeCategory.REFERENCE_ACCENTS, isClosedPath = false, useEvenOddFill = true,
                parameters = listOf(
                    slider("ringThickness", "Ring Thickness", 3f, 16f, 9f, 1f),
                    slider("rotation", "Rotation", 0f, 360f, 0f, 1f, "°")
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_speed_lines", name = "Speed Lines", category = ShapeCategory.REFERENCE_ACCENTS, isClosedPath = false,
                parameters = listOf(
                    stepper("lines", "Line Count", 4, 14, 9),
                    slider("thickness", "Line Thickness", 1f, 6f, 3f, 0.5f),
                    slider("spread", "Spread", 3f, 9f, 6f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_ink_strokes", name = "Ink Stroke Bundle", category = ShapeCategory.REFERENCE_ACCENTS, isClosedPath = false,
                parameters = listOf(
                    stepper("strokes", "Strokes", 3, 9, 6),
                    slider("strokeWidth", "Stroke Width", 2f, 10f, 5f, 0.5f),
                    slider("slant", "Curve Slant", -30f, 30f, 12f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_twinkle_stack", name = "Stacked Twinkles", category = ShapeCategory.REFERENCE_ACCENTS,
                parameters = listOf(
                    slider("sparkleSize", "Sparkle Size", 5f, 20f, 11f, 1f),
                    slider("spacing", "Horizontal Spacing", 10f, 28f, 18f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_burst_arrow", name = "Burst Arrow", category = ShapeCategory.REFERENCE_ACCENTS,
                parameters = listOf(
                    slider("headLength", "Head Length", 15f, 38f, 28f, 1f),
                    slider("shaftThickness", "Shaft Thickness", 3f, 14f, 7f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_mini_sticker_flower", name = "Mini Sticker Flower", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    stepper("petals", "Petals", 5, 12, 7),
                    slider("centerRadius", "Center Hole Radius", 4f, 18f, 10f, 1f),
                    slider("petalLength", "Petal Length", 15f, 35f, 27f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_staggered_squares", name = "Staggered Pixel Squares", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    stepper("columns", "Columns", 3, 8, 5),
                    stepper("rows", "Rows", 3, 8, 5),
                    slider("cellSize", "Cell Size", 3f, 11f, 7f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_dot_swatch", name = "Dot Swatch", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    stepper("columns", "Columns", 3, 9, 6),
                    stepper("rows", "Rows", 3, 9, 6),
                    slider("dotRadius", "Dot Radius", 2f, 7f, 4f, 0.5f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_aperture", name = "Camera Aperture", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    stepper("blades", "Aperture Blades", 5, 10, 6),
                    slider("innerRadius", "Iris Opening Radius", 10f, 35f, 22f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_pin_spark", name = "Pin Spark", category = ShapeCategory.REFERENCE_ACCENTS,
                parameters = listOf(
                    slider("armLength", "Arm Length", 15f, 42f, 34f, 1f),
                    slider("waistWidth", "Waist Width", 1f, 10f, 4f, 0.5f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_rotor", name = "Rotor Asterisk", category = ShapeCategory.REFERENCE_ACCENTS,
                parameters = listOf(
                    stepper("arms", "Rotor Arms", 5, 12, 8),
                    slider("armWidth", "Arm Width", 3f, 12f, 6f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_turbine", name = "Swirl Turbine", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    stepper("blades", "Turbine Blades", 3, 9, 5),
                    slider("twist", "Blade Twist", 8f, 30f, 18f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_fluid_splat", name = "Fluid Splat", category = ShapeCategory.REFERENCE_ACCENTS,
                parameters = listOf(
                    stepper("lobes", "Splat Lobes", 5, 14, 9),
                    slider("depth", "Splat Depth", 5f, 22f, 12f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_windmill", name = "Windmill Shards", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    stepper("blades", "Windmill Blades", 4, 12, 6),
                    slider("innerRadius", "Inner Hub Radius", 5f, 22f, 12f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_saturn", name = "Saturn Star", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    slider("orbitTilt", "Orbit Tilt", -35f, 35f, -22f, 1f, "°"),
                    slider("starSize", "Core Star Size", 8f, 20f, 12f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_comet_rays", name = "Comet Rays", category = ShapeCategory.REFERENCE_ACCENTS, isClosedPath = false,
                parameters = listOf(
                    stepper("rays", "Comet Rays", 3, 10, 5),
                    slider("rayLength", "Ray Length", 15f, 45f, 32f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_spiky_splat", name = "Spiky Splat", category = ShapeCategory.REFERENCE_ACCENTS,
                parameters = listOf(
                    stepper("points", "Spikes", 9, 30, 17),
                    slider("innerRadius", "Core Radius", 10f, 32f, 20f, 1f)
                )
            ),
            ShapeSchemaDef(
                shapeId = "ref_connected_dots", name = "Connected Dot Matrix", category = ShapeCategory.REFERENCE_ACCENTS, useEvenOddFill = true,
                parameters = listOf(
                    stepper("rows", "Rows", 2, 6, 4),
                    stepper("columns", "Columns", 2, 6, 4),
                    slider("dotRadius", "Node Radius", 3f, 8f, 5f, 0.5f)
                )
            )
        ).associateBy { it.shapeId }
    }

    fun getSchemaFor(kind: ShapeKind, customShapeId: String? = null): ShapeSchemaDef {
        val targetId = customShapeId?.takeIf { it.isNotBlank() } ?: kind.canonicalShapeId
        return ALL_SCHEMAS[targetId] ?: ALL_SCHEMAS["smart_rectangle"]!!
    }

    fun defaultParamsFor(kind: ShapeKind): Map<String, Float> {
        val schema = getSchemaFor(kind)
        val base = schema.defaultParamsMap().toMutableMap()
        when (kind) {
            ShapeKind.RECTANGLE -> base["cornerRadius"] = 0f
            ShapeKind.ROUNDED_RECT -> { base["cornerRadius"] = 14f; base["cornerStyle"] = 0f }
            ShapeKind.CUT_CORNER_SQUARE -> { base["cornerRadius"] = 14f; base["cornerStyle"] = 1f }
            ShapeKind.TILTED_RECT -> { base["cornerRadius"] = 0f; base["skewX"] = 16f }
            ShapeKind.TRAPEZOID -> { base["cornerRadius"] = 0f; base["topTaper"] = 22f }
            ShapeKind.TRIANGLE -> { base["sides"] = 3f; base["cornerRadius"] = 0f }
            ShapeKind.ROUNDED_TRIANGLE -> { base["sides"] = 3f; base["cornerRadius"] = 8f }
            ShapeKind.DIAMOND -> { base["sides"] = 4f; base["cornerRadius"] = 0f }
            ShapeKind.PENTAGON -> { base["sides"] = 5f; base["cornerRadius"] = 0f }
            ShapeKind.HEXAGON -> { base["sides"] = 6f; base["cornerRadius"] = 0f }
            ShapeKind.OCTAGON -> { base["sides"] = 8f; base["cornerRadius"] = 0f }
            ShapeKind.DOUBLE_ARROW -> { base["doubleHeaded"] = 1f }
            ShapeKind.RING_SEGMENT -> { base["sweepAngle"] = 220f }
            else -> Unit
        }
        return base
    }
}
