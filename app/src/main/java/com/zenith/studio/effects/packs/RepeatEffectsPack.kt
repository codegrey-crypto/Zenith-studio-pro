package com.zenith.studio.effects.packs

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Alight Motion Complete Repeat Suite (`FxCategory.REPEAT`):
 * 1. `repeat_linear` ("Linear Repeat")
 * 2. `repeat_cascade` ("Standard Cascade Repeat")
 * 3. `repeat_grid` ("Grid Repeat")
 * 4. `repeat_radial` ("Radial Repeat")
 * 5. `repeat_path` ("Repeat Along Path")
 * 6. `repeat_scatter` ("Scatter Repeat")
 *
 * Supports both:
 * - Unclipped Artboard-Space multi-instance rendering (`computeRepeatInstances`) so repeated copies
 *   extend freely across the entire artboard at 60 FPS without bounding-box clipping.
 * - Bitmap-space rendering (`applyRepeatToBitmap`) for live 96x96 thumbnails and bitmap chains.
 */
object RepeatEffectsPack {

    data class RepeatCopyTransform(
        val dxPx: Float,
        val dyPx: Float,
        val scaleX: Float,
        val scaleY: Float,
        val rotationDeg: Float,
        val alpha: Float,
        val hueShiftDeg: Float = 0f,
        val tintColorArgb: Int = 0,
        val tintMix: Float = 0f
    )

    private val REPEAT_TYPE_IDS = setOf(
        "repeat_linear",
        "repeat_cascade",
        "repeat_grid",
        "repeat_radial",
        "repeat_path",
        "repeat_scatter"
    )

    fun isRepeatEffect(typeId: String): Boolean = typeId in REPEAT_TYPE_IDS

    val DEFINITIONS: Map<String, EffectPackDefinition> by lazy {
        listOf(
            buildLinearRepeatDef(),
            buildCascadeRepeatDef(),
            buildGridRepeatDef(),
            buildRadialRepeatDef(),
            buildPathRepeatDef(),
            buildScatterRepeatDef()
        ).associateBy { it.typeId }
    }

    private fun buildLinearRepeatDef() = EffectPackDefinition(
        typeId = "repeat_linear",
        title = "Linear Repeat",
        category = FxCategory.REPEAT,
        controls = listOf(
            EffectControlSpec.FloatSlider("count", "Count", 1f, 50f, 5f, 1f),
            EffectControlSpec.FloatSlider("position_x", "Position X", -1000f, 1000f, 160f, 1f, " px"),
            EffectControlSpec.FloatSlider("position_y", "Position Y", -1000f, 1000f, 40f, 1f, " px"),
            EffectControlSpec.FloatSlider("offset_x", "Offset X", -500f, 500f, 0f, 1f, " px"),
            EffectControlSpec.FloatSlider("offset_y", "Offset Y", -500f, 500f, 0f, 1f, " px"),
            EffectControlSpec.FloatSlider("angle", "Angle", -360f, 360f, 0f, 1f, "°"),
            EffectControlSpec.FloatSlider("scale", "Scale", 0.10f, 3.00f, 1.00f, 0.05f, "x"),
            EffectControlSpec.FloatSlider("alpha", "End Alpha", 0f, 100f, 35f, 1f, "%"),
            EffectControlSpec.ColorWheelAndPalette(
                keyR = "color_r",
                keyG = "color_g",
                keyB = "color_b",
                keyOpacity = "color_opacity",
                label = "Color Fill Mix",
                defaultColorArgb = 0xFF38BDF8L,
                defaultOpacity = 0f
            ),
            EffectControlSpec.FloatSlider("progress_start", "Start", 0f, 100f, 0f, 1f, "%"),
            EffectControlSpec.FloatSlider("progress_end", "End", 0f, 100f, 100f, 1f, "%"),
            EffectControlSpec.FloatSlider("phase", "Phase", -360f, 360f, 0f, 1f, "°"),
            EffectControlSpec.FloatSlider("ease_in", "Ease In", -100f, 100f, 0f, 1f, "%"),
            EffectControlSpec.FloatSlider("ease_out", "Ease Out", -100f, 100f, 0f, 1f, "%"),
            EffectControlSpec.FloatSlider("overlap", "Overlap", 0f, 200f, 100f, 1f, "%"),
            EffectControlSpec.DiscreteStepper(
                key = "shape",
                label = "Envelope Shape",
                options = listOf("Ramp", "Triangle", "Gaussian", "Square", "Smooth"),
                defaultIndex = 0
            ),
            EffectControlSpec.DiscreteStepper(
                key = "order",
                label = "Stack Order",
                options = listOf("Source On Top", "Copies On Top", "Center Out"),
                defaultIndex = 0
            ),
            EffectControlSpec.DiscreteStepper(
                key = "random_order",
                label = "Random Order",
                options = listOf("Off", "On"),
                defaultIndex = 0
            ),
            EffectControlSpec.FloatSlider("seed", "Random Seed", 0f, 100f, 1f, 1f)
        ),
        processor = { src, fx, isPreview ->
            applyRepeatToBitmap(src, fx, isPreview)
        }
    )

    private fun buildCascadeRepeatDef() = EffectPackDefinition(
        typeId = "repeat_cascade",
        title = "Standard Cascade Repeat",
        category = FxCategory.REPEAT,
        controls = listOf(
            EffectControlSpec.FloatSlider("count", "Count", 1f, 40f, 7f, 1f),
            EffectControlSpec.FloatSlider("step_x", "Step Offset X", -400f, 400f, 36f, 1f, " px"),
            EffectControlSpec.FloatSlider("step_y", "Step Offset Y", -400f, 400f, 24f, 1f, " px"),
            EffectControlSpec.FloatSlider("step_scale", "Step Scale Multiplier", 0.50f, 1.50f, 0.88f, 0.01f, "x"),
            EffectControlSpec.FloatSlider("step_angle", "Step Rotation", -180f, 180f, 12f, 1f, "°"),
            EffectControlSpec.FloatSlider("alpha_decay", "Alpha Decay / Step", 0f, 50f, 10f, 1f, "%"),
            EffectControlSpec.FloatSlider("hue_step", "Hue Shift / Step", -180f, 180f, 18f, 1f, "°"),
            EffectControlSpec.DiscreteStepper(
                key = "order",
                label = "Cascade Order",
                options = listOf("Behind Original", "In Front of Original"),
                defaultIndex = 0
            )
        ),
        processor = { src, fx, isPreview ->
            applyRepeatToBitmap(src, fx, isPreview)
        }
    )

    private fun buildGridRepeatDef() = EffectPackDefinition(
        typeId = "repeat_grid",
        title = "Grid Repeat",
        category = FxCategory.REPEAT,
        controls = listOf(
            EffectControlSpec.FloatSlider("columns", "Columns (X)", 1f, 16f, 3f, 1f),
            EffectControlSpec.FloatSlider("rows", "Rows (Y)", 1f, 16f, 3f, 1f),
            EffectControlSpec.FloatSlider("spacing_x", "Spacing X", 0f, 800f, 180f, 1f, " px"),
            EffectControlSpec.FloatSlider("spacing_y", "Spacing Y", 0f, 800f, 180f, 1f, " px"),
            EffectControlSpec.FloatSlider("stagger_x", "Row Stagger (Brick)", -100f, 100f, 0f, 1f, "%"),
            EffectControlSpec.FloatSlider("scale", "Tile Scale", 0.10f, 2.50f, 0.75f, 0.05f, "x"),
            EffectControlSpec.FloatSlider("angle", "Tile Angle", -180f, 180f, 0f, 1f, "°"),
            EffectControlSpec.FloatSlider("alt_angle", "Checkerboard Angle", -180f, 180f, 0f, 1f, "°"),
            EffectControlSpec.FloatSlider("radial_falloff", "Edge Alpha Falloff", 0f, 100f, 0f, 1f, "%"),
            EffectControlSpec.DiscreteStepper(
                key = "center_grid",
                label = "Grid Alignment",
                options = listOf("Centered Around Layer", "Expand Right & Down"),
                defaultIndex = 0
            )
        ),
        processor = { src, fx, isPreview ->
            applyRepeatToBitmap(src, fx, isPreview)
        }
    )

    private fun buildRadialRepeatDef() = EffectPackDefinition(
        typeId = "repeat_radial",
        title = "Radial Repeat",
        category = FxCategory.REPEAT,
        controls = listOf(
            EffectControlSpec.FloatSlider("count", "Count", 1f, 36f, 8f, 1f),
            EffectControlSpec.FloatSlider("radius", "Radius", 0f, 1000f, 140f, 1f, " px"),
            EffectControlSpec.FloatSlider("start_angle", "Start Angle", -360f, 360f, 0f, 1f, "°"),
            EffectControlSpec.FloatSlider("sweep_angle", "Sweep Angle", 0f, 360f, 360f, 1f, "°"),
            EffectControlSpec.DiscreteStepper(
                key = "orient_to_center",
                label = "Orientation",
                options = listOf("Orient to Circle", "Keep Upright", "Counter-Rotate"),
                defaultIndex = 0
            ),
            EffectControlSpec.FloatSlider("item_angle", "Item Angle Offset", -180f, 180f, 0f, 1f, "°"),
            EffectControlSpec.FloatSlider("scale", "Copy Scale", 0.10f, 3.00f, 0.65f, 0.05f, "x"),
            EffectControlSpec.FloatSlider("scale_progression", "Scale Progression", 0.20f, 2.50f, 1.00f, 0.05f, "x"),
            EffectControlSpec.FloatSlider("pivot_offset_x", "Center Offset X", -600f, 600f, 0f, 1f, " px"),
            EffectControlSpec.FloatSlider("pivot_offset_y", "Center Offset Y", -600f, 600f, 0f, 1f, " px"),
            EffectControlSpec.FloatSlider("alpha_end", "End Alpha", 0f, 100f, 100f, 1f, "%"),
            EffectControlSpec.FloatSlider("hue_cycle", "Rainbow Hue Cycle", 0f, 100f, 0f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            applyRepeatToBitmap(src, fx, isPreview)
        }
    )

    private fun buildPathRepeatDef() = EffectPackDefinition(
        typeId = "repeat_path",
        title = "Repeat Along Path",
        category = FxCategory.REPEAT,
        controls = listOf(
            EffectControlSpec.DiscreteStepper(
                key = "path_preset",
                label = "Path Curve Shape",
                options = listOf("Sine Wave", "Ellipse Orbit", "Infinity Loop", "Arch Curve", "Spiral Helix", "S-Curve"),
                defaultIndex = 0
            ),
            EffectControlSpec.FloatSlider("count", "Count", 2f, 40f, 9f, 1f),
            EffectControlSpec.FloatSlider("path_width", "Path Span Width", 40f, 1500f, 380f, 1f, " px"),
            EffectControlSpec.FloatSlider("path_height", "Path Amplitude / Height", 0f, 1000f, 140f, 1f, " px"),
            EffectControlSpec.FloatSlider("phase", "Path Phase / Flow", 0f, 100f, 0f, 1f, "%"),
            EffectControlSpec.DiscreteStepper(
                key = "align_tangent",
                label = "Tangent Alignment",
                options = listOf("Align to Path Tangent", "Keep Upright"),
                defaultIndex = 0
            ),
            EffectControlSpec.FloatSlider("angle_offset", "Angle Offset", -180f, 180f, 0f, 1f, "°"),
            EffectControlSpec.FloatSlider("scale_start", "Start Scale", 0.10f, 2.50f, 0.85f, 0.05f, "x"),
            EffectControlSpec.FloatSlider("scale_end", "End Scale", 0.10f, 2.50f, 0.65f, 0.05f, "x"),
            EffectControlSpec.FloatSlider("alpha_start", "Start Alpha", 0f, 100f, 100f, 1f, "%"),
            EffectControlSpec.FloatSlider("alpha_end", "End Alpha", 0f, 100f, 55f, 1f, "%")
        ),
        processor = { src, fx, isPreview ->
            applyRepeatToBitmap(src, fx, isPreview)
        }
    )

    private fun buildScatterRepeatDef() = EffectPackDefinition(
        typeId = "repeat_scatter",
        title = "Scatter Repeat",
        category = FxCategory.REPEAT,
        controls = listOf(
            EffectControlSpec.FloatSlider("count", "Count", 1f, 60f, 14f, 1f),
            EffectControlSpec.FloatSlider("scatter_radius_x", "Scatter Radius X", 0f, 1200f, 240f, 1f, " px"),
            EffectControlSpec.FloatSlider("scatter_radius_y", "Scatter Radius Y", 0f, 1200f, 240f, 1f, " px"),
            EffectControlSpec.FloatSlider("min_scale", "Min Scale", 0.10f, 2.00f, 0.45f, 0.05f, "x"),
            EffectControlSpec.FloatSlider("max_scale", "Max Scale", 0.10f, 3.00f, 1.10f, 0.05f, "x"),
            EffectControlSpec.FloatSlider("random_rotation", "Random Rotation", 0f, 360f, 180f, 1f, "°"),
            EffectControlSpec.FloatSlider("alpha_variation", "Alpha Variation", 0f, 100f, 35f, 1f, "%"),
            EffectControlSpec.FloatSlider("hue_jitter", "Color Hue Jitter", 0f, 180f, 20f, 1f, "°"),
            EffectControlSpec.DiscreteStepper(
                key = "distribution",
                label = "Scatter Pattern",
                options = listOf("Golden Disc", "Uniform Box", "Ring / Halo"),
                defaultIndex = 0
            ),
            EffectControlSpec.DiscreteStepper(
                key = "keep_source_center",
                label = "Original Layer",
                options = listOf("Include Original Center", "Scattered Copies Only"),
                defaultIndex = 0
            ),
            EffectControlSpec.FloatSlider("seed", "Random Seed", 1f, 500f, 42f, 1f)
        ),
        processor = { src, fx, isPreview ->
            applyRepeatToBitmap(src, fx, isPreview)
        }
    )

    /**
     * Computes the ordered list of [RepeatCopyTransform] instances for a given [FxEffectInstance].
     * [spatialScale] scales pixel offsets when rendering inside a downscaled thumbnail or proxy.
     */
    fun computeRepeatInstances(
        fx: FxEffectInstance,
        spatialScale: Float = 1f,
        isPreview: Boolean = false
    ): List<RepeatCopyTransform> {
        val hydrated = SharedEffectRenderEngine.ensureDefaultsPopulated(fx)
        val mix = hydrated.intensity.coerceIn(0f, 1f)
        if (!hydrated.enabled || mix <= 0.001f) {
            return listOf(RepeatCopyTransform(0f, 0f, 1f, 1f, 0f, 1f))
        }

        val maxCap = if (isPreview) 32 else 64
        return when (hydrated.typeId) {
            "repeat_linear" -> computeLinearRepeat(hydrated, spatialScale, mix, maxCap)
            "repeat_cascade" -> computeCascadeRepeat(hydrated, spatialScale, mix, maxCap)
            "repeat_grid" -> computeGridRepeat(hydrated, spatialScale, mix, isPreview)
            "repeat_radial" -> computeRadialRepeat(hydrated, spatialScale, mix, maxCap)
            "repeat_path" -> computePathRepeat(hydrated, spatialScale, mix, maxCap)
            "repeat_scatter" -> computeScatterRepeat(hydrated, spatialScale, mix, maxCap)
            else -> listOf(RepeatCopyTransform(0f, 0f, 1f, 1f, 0f, 1f))
        }
    }

    private fun computeLinearRepeat(
        fx: FxEffectInstance,
        spatialScale: Float,
        mix: Float,
        maxCap: Int
    ): List<RepeatCopyTransform> {
        val count = fx.getIntParam("count", 5).coerceIn(1, maxCap)
        val posX = fx.getParam("position_x", 160f) * spatialScale * mix
        val posY = fx.getParam("position_y", 40f) * spatialScale * mix
        val offX = fx.getParam("offset_x", 0f) * spatialScale * mix
        val offY = fx.getParam("offset_y", 0f) * spatialScale * mix
        val angle = fx.getParam("angle", 0f) * mix
        val targetScale = 1f + (fx.getParam("scale", 1.0f) - 1f) * mix
        val endAlpha = 1f + ((fx.getParam("alpha", 35f) / 100f).coerceIn(0f, 1f) - 1f) * mix
        val startPct = (fx.getParam("progress_start", 0f) / 100f).coerceIn(0f, 1f)
        val endPct = (fx.getParam("progress_end", 100f) / 100f).coerceIn(0f, 1f)
        val phaseShift = fx.getParam("phase", 0f) / 360f
        val easeIn = (fx.getParam("ease_in", 0f) / 100f).coerceIn(-1f, 1f)
        val easeOut = (fx.getParam("ease_out", 0f) / 100f).coerceIn(-1f, 1f)
        val overlap = (fx.getParam("overlap", 100f) / 100f).coerceIn(0.1f, 2f)
        val shapeMode = fx.getIntParam("shape", 0).coerceIn(0, 4)
        val orderMode = fx.getIntParam("order", 0).coerceIn(0, 2)
        val randomOrder = fx.getIntParam("random_order", 0) == 1
        val seed = fx.getIntParam("seed", 1)

        val tintColor = fx.getColorArgb("color_r", "color_g", "color_b", 0xFF38BDF8L).toInt()
        val tintOpacity = (fx.getColorOpacityPercent("color_opacity", 0f) / 100f).coerceIn(0f, 1f) * mix

        val list = ArrayList<RepeatCopyTransform>(count)
        for (i in 0 until count) {
            val rawT = if (count <= 1) 0f else i.toFloat() / (count - 1).toFloat()
            if (rawT < startPct - 0.001f || rawT > endPct + 0.001f) continue

            val span = (endPct - startPct).coerceAtLeast(0.001f)
            var t = ((rawT - startPct) / (span * overlap) + phaseShift) % 1f
            if (t < 0f) t += 1f

            // Apply Ease In / Ease Out
            if (abs(easeIn) > 0.01f || abs(easeOut) > 0.01f) {
                val pIn = (1f + easeIn * 1.5f).coerceIn(0.25f, 3f)
                val pOut = (1f + easeOut * 1.5f).coerceIn(0.25f, 3f)
                t = (t.pow(pIn) / (t.pow(pIn) + (1f - t).coerceAtLeast(0f).pow(pOut)).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
            }

            val env = when (shapeMode) {
                0 -> t // Ramp
                1 -> 1f - abs(2f * t - 1f) // Triangle
                2 -> exp(-((t - 0.5f) * 3.2f).pow(2)) // Gaussian
                3 -> if (t >= 0.1f && t <= 0.9f) 1f else 0f // Square
                else -> t * t * (3f - 2f * t) // Smooth
            }

            val sc = (1f + (targetScale - 1f) * env).coerceIn(0.05f, 5f)
            val al = (1f + (endAlpha - 1f) * env).coerceIn(0.02f, 1f)
            list.add(
                RepeatCopyTransform(
                    dxPx = offX + posX * rawT,
                    dyPx = offY + posY * rawT,
                    scaleX = sc,
                    scaleY = sc,
                    rotationDeg = angle * env,
                    alpha = al,
                    tintColorArgb = tintColor,
                    tintMix = (tintOpacity * env).coerceIn(0f, 1f)
                )
            )
        }

        if (randomOrder && list.size > 1) {
            list.sortBy { hashFloat(it.hashCode(), seed) }
        } else {
            when (orderMode) {
                0 -> list.reverse() // Draw farthest copies first so Source (i=0) is drawn last on top
                1 -> { /* Copies on top (0 -> count-1) */ }
                2 -> {
                    val mid = list.size / 2
                    list.sortByDescending { abs(list.indexOf(it) - mid) }
                }
            }
        }
        return list
    }

    private fun computeCascadeRepeat(
        fx: FxEffectInstance,
        spatialScale: Float,
        mix: Float,
        maxCap: Int
    ): List<RepeatCopyTransform> {
        val count = fx.getIntParam("count", 7).coerceIn(1, maxCap)
        val stepX = fx.getParam("step_x", 36f) * spatialScale * mix
        val stepY = fx.getParam("step_y", 24f) * spatialScale * mix
        val stepScale = 1f + (fx.getParam("step_scale", 0.88f) - 1f) * mix
        val stepAngle = fx.getParam("step_angle", 12f) * mix
        val alphaDecay = (fx.getParam("alpha_decay", 10f) / 100f).coerceIn(0f, 0.5f) * mix
        val hueStep = fx.getParam("hue_step", 18f) * mix
        val orderBehind = fx.getIntParam("order", 0) == 0

        val list = ArrayList<RepeatCopyTransform>(count)
        for (i in 0 until count) {
            val sc = stepScale.pow(i.toFloat()).coerceIn(0.05f, 4f)
            val al = (1f - alphaDecay * i).coerceIn(0.05f, 1f)
            list.add(
                RepeatCopyTransform(
                    dxPx = stepX * i,
                    dyPx = stepY * i,
                    scaleX = sc,
                    scaleY = sc,
                    rotationDeg = stepAngle * i,
                    alpha = al,
                    hueShiftDeg = (hueStep * i) % 360f
                )
            )
        }
        if (orderBehind) {
            list.reverse()
        }
        return list
    }

    private fun computeGridRepeat(
        fx: FxEffectInstance,
        spatialScale: Float,
        mix: Float,
        isPreview: Boolean
    ): List<RepeatCopyTransform> {
        val maxAxis = if (isPreview) 6 else 16
        val cols = fx.getIntParam("columns", 3).coerceIn(1, maxAxis)
        val rows = fx.getIntParam("rows", 3).coerceIn(1, maxAxis)
        val spacingX = fx.getParam("spacing_x", 180f) * spatialScale * mix
        val spacingY = fx.getParam("spacing_y", 180f) * spatialScale * mix
        val staggerPct = (fx.getParam("stagger_x", 0f) / 100f).coerceIn(-1f, 1f)
        val tileScale = (1f + (fx.getParam("scale", 0.75f) - 1f) * mix).coerceIn(0.1f, 3f)
        val baseAngle = fx.getParam("angle", 0f) * mix
        val altAngle = fx.getParam("alt_angle", 0f) * mix
        val radialFalloff = (fx.getParam("radial_falloff", 0f) / 100f).coerceIn(0f, 1f) * mix
        val centered = fx.getIntParam("center_grid", 0) == 0

        val originCol = if (centered) (cols - 1) * 0.5f else 0f
        val originRow = if (centered) (rows - 1) * 0.5f else 0f
        val maxDist = hypot(originCol.coerceAtLeast(1f), originRow.coerceAtLeast(1f))

        val list = ArrayList<RepeatCopyTransform>(cols * rows)
        for (r in 0 until rows) {
            val rowStagger = if (r % 2 != 0) staggerPct * spacingX else 0f
            for (c in 0 until cols) {
                val dc = c - originCol
                val dr = r - originRow
                val dx = dc * spacingX + rowStagger
                val dy = dr * spacingY
                val isOdd = (r + c) % 2 != 0
                val rot = baseAngle + if (isOdd) altAngle else 0f
                val distNorm = (hypot(dc, dr) / maxDist).coerceIn(0f, 1f)
                val al = (1f - radialFalloff * distNorm * 0.85f).coerceIn(0.08f, 1f)
                list.add(
                    RepeatCopyTransform(
                        dxPx = dx,
                        dyPx = dy,
                        scaleX = tileScale,
                        scaleY = tileScale,
                        rotationDeg = rot,
                        alpha = al
                    )
                )
            }
        }
        return list
    }

    private fun computeRadialRepeat(
        fx: FxEffectInstance,
        spatialScale: Float,
        mix: Float,
        maxCap: Int
    ): List<RepeatCopyTransform> {
        val count = fx.getIntParam("count", 8).coerceIn(1, maxCap)
        val radius = fx.getParam("radius", 140f) * spatialScale * mix
        val startAngle = fx.getParam("start_angle", 0f)
        val sweepAngle = fx.getParam("sweep_angle", 360f)
        val orientMode = fx.getIntParam("orient_to_center", 0).coerceIn(0, 2)
        val itemAngle = fx.getParam("item_angle", 0f) * mix
        val baseScale = (1f + (fx.getParam("scale", 0.65f) - 1f) * mix).coerceIn(0.1f, 3f)
        val scaleProg = fx.getParam("scale_progression", 1.0f).coerceIn(0.2f, 2.5f)
        val pivotX = fx.getParam("pivot_offset_x", 0f) * spatialScale * mix
        val pivotY = fx.getParam("pivot_offset_y", 0f) * spatialScale * mix
        val alphaEnd = (fx.getParam("alpha_end", 100f) / 100f).coerceIn(0.05f, 1f)
        val hueCycle = (fx.getParam("hue_cycle", 0f) / 100f).coerceIn(0f, 1f) * mix

        val list = ArrayList<RepeatCopyTransform>(count)
        val stepDeg = if (count <= 1) 0f else if (abs(sweepAngle - 360f) < 0.5f) {
            sweepAngle / count.toFloat()
        } else {
            sweepAngle / (count - 1).toFloat()
        }

        for (i in 0 until count) {
            val t = if (count <= 1) 0f else i.toFloat() / (count - 1).toFloat()
            val thetaDeg = startAngle + i * stepDeg
            val thetaRad = Math.toRadians(thetaDeg.toDouble())
            val dx = pivotX + cos(thetaRad).toFloat() * radius
            val dy = pivotY + sin(thetaRad).toFloat() * radius
            val rot = when (orientMode) {
                0 -> thetaDeg + 90f + itemAngle
                1 -> itemAngle
                else -> -thetaDeg + itemAngle
            }
            val sc = (baseScale * (1f + (scaleProg - 1f) * t)).coerceIn(0.08f, 4f)
            val al = (1f + (alphaEnd - 1f) * t).coerceIn(0.05f, 1f)
            list.add(
                RepeatCopyTransform(
                    dxPx = dx,
                    dyPx = dy,
                    scaleX = sc,
                    scaleY = sc,
                    rotationDeg = rot,
                    alpha = al,
                    hueShiftDeg = t * 360f * hueCycle
                )
            )
        }
        return list
    }

    private fun computePathRepeat(
        fx: FxEffectInstance,
        spatialScale: Float,
        mix: Float,
        maxCap: Int
    ): List<RepeatCopyTransform> {
        val preset = fx.getIntParam("path_preset", 0).coerceIn(0, 5)
        val count = fx.getIntParam("count", 9).coerceIn(2, maxCap)
        val spanW = fx.getParam("path_width", 380f) * spatialScale * mix
        val ampH = fx.getParam("path_height", 140f) * spatialScale * mix
        val phase = (fx.getParam("phase", 0f) / 100f)
        val alignTangent = fx.getIntParam("align_tangent", 0) == 0
        val angleOffset = fx.getParam("angle_offset", 0f) * mix
        val scaleStart = (1f + (fx.getParam("scale_start", 0.85f) - 1f) * mix).coerceIn(0.1f, 3f)
        val scaleEnd = (1f + (fx.getParam("scale_end", 0.65f) - 1f) * mix).coerceIn(0.1f, 3f)
        val alphaStart = (fx.getParam("alpha_start", 100f) / 100f).coerceIn(0.05f, 1f)
        val alphaEnd = (fx.getParam("alpha_end", 55f) / 100f).coerceIn(0.05f, 1f)

        fun evalPathPoint(u: Float): Pair<Float, Float> {
            val t = (u + phase) % 1f
            val rad = t * 2f * PI.toFloat()
            return when (preset) {
                0 -> { // Sine Wave
                    val x = (u - 0.5f) * spanW
                    val y = sin(rad) * ampH * 0.5f
                    x to y
                }
                1 -> { // Ellipse Orbit
                    val x = cos(rad) * spanW * 0.5f
                    val y = sin(rad) * ampH * 0.5f
                    x to y
                }
                2 -> { // Infinity Loop (Lemniscate)
                    val x = sin(rad) * spanW * 0.5f
                    val y = sin(rad * 2f) * ampH * 0.5f
                    x to y
                }
                3 -> { // Arch Curve
                    val x = (u - 0.5f) * spanW
                    val normX = (u - 0.5f) * 2f
                    val y = -(1f - normX * normX) * ampH * 0.6f + ampH * 0.25f
                    x to y
                }
                4 -> { // Spiral Helix
                    val rScale = 0.2f + 0.8f * u
                    val spiralRad = (u * 2.5f + phase) * 2f * PI.toFloat()
                    val x = cos(spiralRad) * spanW * 0.5f * rScale
                    val y = sin(spiralRad) * ampH * 0.5f * rScale
                    x to y
                }
                else -> { // S-Curve
                    val x = (u - 0.5f) * spanW
                    val y = sin((u - 0.5f) * PI.toFloat()) * ampH * 0.5f
                    x to y
                }
            }
        }

        val list = ArrayList<RepeatCopyTransform>(count)
        val eps = 0.005f
        for (i in 0 until count) {
            val u = i.toFloat() / (count - 1).toFloat()
            val (px, py) = evalPathPoint(u)
            val tangentDeg = if (alignTangent) {
                val (nx, ny) = evalPathPoint((u + eps).coerceAtMost(1f))
                val (bx, by) = evalPathPoint((u - eps).coerceAtLeast(0f))
                Math.toDegrees(atan2((ny - by).toDouble(), (nx - bx).toDouble())).toFloat()
            } else 0f
            val sc = scaleStart + (scaleEnd - scaleStart) * u
            val al = alphaStart + (alphaEnd - alphaStart) * u
            list.add(
                RepeatCopyTransform(
                    dxPx = px,
                    dyPx = py,
                    scaleX = sc,
                    scaleY = sc,
                    rotationDeg = tangentDeg + angleOffset,
                    alpha = al.coerceIn(0.05f, 1f)
                )
            )
        }
        return list
    }

    private fun computeScatterRepeat(
        fx: FxEffectInstance,
        spatialScale: Float,
        mix: Float,
        maxCap: Int
    ): List<RepeatCopyTransform> {
        val count = fx.getIntParam("count", 14).coerceIn(1, maxCap)
        val radX = fx.getParam("scatter_radius_x", 240f) * spatialScale * mix
        val radY = fx.getParam("scatter_radius_y", 240f) * spatialScale * mix
        val minScale = fx.getParam("min_scale", 0.45f).coerceIn(0.1f, 2.5f)
        val maxScale = fx.getParam("max_scale", 1.10f).coerceIn(minScale, 3.0f)
        val rotSpread = fx.getParam("random_rotation", 180f) * mix
        val alphaVar = (fx.getParam("alpha_variation", 35f) / 100f).coerceIn(0f, 0.95f) * mix
        val hueJitter = fx.getParam("hue_jitter", 20f) * mix
        val distMode = fx.getIntParam("distribution", 0).coerceIn(0, 2)
        val includeCenter = fx.getIntParam("keep_source_center", 0) == 0
        val seed = fx.getIntParam("seed", 42)

        val list = ArrayList<RepeatCopyTransform>(count + 1)
        val goldenAngle = 2.3999632f // 137.508 degrees in radians

        for (i in 0 until count) {
            val r1 = hashFloat(i * 73 + 11, seed)
            val r2 = hashFloat(i * 151 + 37, seed)
            val r3 = hashFloat(i * 293 + 59, seed)
            val r4 = hashFloat(i * 419 + 83, seed)
            val r5 = hashFloat(i * 577 + 97, seed)

            val (dx, dy) = when (distMode) {
                0 -> { // Golden Disc (Phyllotaxis + jitter)
                    val normR = sqrt((i + 0.5f) / count.toFloat()) * (0.75f + 0.25f * r1)
                    val theta = i * goldenAngle + r2 * 0.45f
                    (cos(theta) * radX * normR) to (sin(theta) * radY * normR)
                }
                1 -> { // Uniform Box
                    ((r1 * 2f - 1f) * radX) to ((r2 * 2f - 1f) * radY)
                }
                else -> { // Ring / Halo
                    val ringR = 0.72f + 0.28f * r1
                    val theta = (i.toFloat() / count.toFloat()) * 2f * PI.toFloat() + (r2 - 0.5f) * 0.35f
                    (cos(theta) * radX * ringR) to (sin(theta) * radY * ringR)
                }
            }

            val sc = 1f + ((minScale + (maxScale - minScale) * r3) - 1f) * mix
            val rot = (r4 - 0.5f) * 2f * rotSpread
            val al = (1f - alphaVar * r5).coerceIn(0.1f, 1f)
            val hue = (r1 - 0.5f) * 2f * hueJitter

            list.add(
                RepeatCopyTransform(
                    dxPx = dx,
                    dyPx = dy,
                    scaleX = sc,
                    scaleY = sc,
                    rotationDeg = rot,
                    alpha = al,
                    hueShiftDeg = hue
                )
            )
        }

        if (includeCenter) {
            list.add(RepeatCopyTransform(0f, 0f, 1f, 1f, 0f, 1f))
        }
        return list
    }

    private fun hashFloat(index: Int, seed: Int): Float {
        var n = index * 374761393 + seed * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return ((n and 0x7fffffff).toFloat() / Int.MAX_VALUE.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Renders repeated copies of [src] into a new [Bitmap] of the same dimensions.
     * Used by [SharedEffectRenderEngine] for 96x96 thumbnails and bitmap-level effect stacks.
     */
    fun applyRepeatToBitmap(
        src: Bitmap,
        fx: FxEffectInstance,
        isPreview: Boolean
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.TRANSPARENT)

        val refDim = min(w, h).toFloat()
        val spatialScale = (refDim / 480f).coerceIn(0.12f, 2f)
        val instances = computeRepeatInstances(fx, spatialScale = spatialScale, isPreview = isPreview)

        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val matrix = Matrix()

        for (inst in instances) {
            if (inst.alpha <= 0.005f) continue
            matrix.reset()
            matrix.postTranslate(-cx, -cy)
            matrix.postScale(inst.scaleX, inst.scaleY)
            if (abs(inst.rotationDeg) > 0.01f) {
                matrix.postRotate(inst.rotationDeg)
            }
            matrix.postTranslate(cx + inst.dxPx, cy + inst.dyPx)

            paint.alpha = (inst.alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(1, 255)
            paint.colorFilter = when {
                inst.tintMix > 0.01f -> buildTintColorFilter(inst.tintColorArgb, inst.tintMix)
                abs(inst.hueShiftDeg) > 0.5f -> buildHueRotationColorFilter(inst.hueShiftDeg)
                else -> null
            }
            canvas.drawBitmap(src, matrix, paint)
        }
        paint.colorFilter = null
        return out
    }

    fun buildTintColorFilter(tintColorArgb: Int, mix: Float): ColorMatrixColorFilter {
        val m = mix.coerceIn(0f, 1f)
        val inv = 1f - m
        val tr = ((tintColorArgb shr 16) and 0xFF) * m
        val tg = ((tintColorArgb shr 8) and 0xFF) * m
        val tb = (tintColorArgb and 0xFF) * m
        val cm = ColorMatrix(
            floatArrayOf(
                inv, 0f, 0f, 0f, tr,
                0f, inv, 0f, 0f, tg,
                0f, 0f, inv, 0f, tb,
                0f, 0f, 0f, 1f, 0f
            )
        )
        return ColorMatrixColorFilter(cm)
    }

    fun buildHueRotationColorFilter(hueDeg: Float): ColorMatrixColorFilter {
        val rad = Math.toRadians(hueDeg.toDouble())
        val cosVal = cos(rad).toFloat()
        val sinVal = sin(rad).toFloat()
        val lumR = 0.213f
        val lumG = 0.715f
        val lumB = 0.072f
        val cm = ColorMatrix(
            floatArrayOf(
                lumR + cosVal * (1f - lumR) + sinVal * (-lumR),
                lumG + cosVal * (-lumG) + sinVal * (-lumG),
                lumB + cosVal * (-lumB) + sinVal * (1f - lumB),
                0f, 0f,
                lumR + cosVal * (-lumR) + sinVal * 0.143f,
                lumG + cosVal * (1f - lumG) + sinVal * 0.140f,
                lumB + cosVal * (-lumB) + sinVal * (-0.283f),
                0f, 0f,
                lumR + cosVal * (-lumR) + sinVal * (-(1f - lumR)),
                lumG + cosVal * (-lumG) + sinVal * lumG,
                lumB + cosVal * (1f - lumB) + sinVal * lumB,
                0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        return ColorMatrixColorFilter(cm)
    }
}
