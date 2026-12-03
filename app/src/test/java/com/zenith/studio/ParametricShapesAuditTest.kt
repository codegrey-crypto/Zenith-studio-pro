package com.zenith.studio

import android.graphics.PathMeasure
import android.graphics.RectF
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ProceduralShapeSchemas
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.ShapeParameterSpec
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.domain.geometry.ParametricShapesEngine
import com.zenith.studio.domain.geometry.SmartRectangleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ParametricShapesAuditTest {

    private data class PathFingerprint(
        val contourCount: Int,
        val totalLength: Float,
        val bounds: RectF,
        val samples: List<Float>
    ) {
        fun differsFrom(other: PathFingerprint): Boolean {
            if (contourCount != other.contourCount) return true
            if (abs(totalLength - other.totalLength) > 0.15f) return true
            if (abs(bounds.left - other.bounds.left) > 0.15f ||
                abs(bounds.top - other.bounds.top) > 0.15f ||
                abs(bounds.right - other.bounds.right) > 0.15f ||
                abs(bounds.bottom - other.bounds.bottom) > 0.15f
            ) return true
            if (samples.size != other.samples.size) return true
            for (i in samples.indices) {
                if (abs(samples[i] - other.samples[i]) > 0.25f) return true
            }
            return false
        }
    }

    private fun fingerprint(shapeKind: ShapeKind, params: Map<String, Float>, size: Float = 320f): PathFingerprint {
        val bounds = Rect(0f, 0f, size, size)
        val path = ParametricShapesEngine.buildProceduralShapePath(shapeKind, bounds, params, shapeKind.canonicalShapeId)
        val androidPath = path.asAndroidPath()
        val rectF = RectF()
        androidPath.computeBounds(rectF, true)

        val pm = PathMeasure(androidPath, false)
        var contours = 0
        var totalLen = 0f
        val samples = mutableListOf<Float>()
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len > 0.01f) {
                contours++
                totalLen += len
                val sampleSteps = 37
                for (i in 0..sampleSteps) {
                    pm.getPosTan(len * (i.toFloat() / sampleSteps.toFloat()), pos, null)
                    samples.add(pos[0])
                    samples.add(pos[1])
                }
            }
        } while (pm.nextContour())

        return PathFingerprint(
            contourCount = contours,
            totalLength = totalLen,
            bounds = rectF,
            samples = samples
        )
    }

    private fun testValuesFor(spec: ShapeParameterSpec): List<Float> {
        val range = spec.max - spec.min
        if (range <= 0f) return listOf(spec.defaultVal)
        val candidates = linkedSetOf<Float>()
        candidates.add(spec.defaultVal)
        if (spec.options.isNotEmpty()) {
            for (i in spec.options.indices) candidates.add(i.toFloat())
        } else if (spec.min == 0f && spec.max == 1f && spec.step == 1f) {
            candidates.add(0f)
            candidates.add(1f)
        } else {
            candidates.add(spec.min)
            candidates.add(spec.max)
            candidates.add(spec.min + range * 0.13f)
            candidates.add(spec.min + range * 0.37f)
            candidates.add(spec.min + range * 0.73f)
        }
        return candidates.toList()
    }

    @Test
    fun all92Shapes_buildValidFiniteNonEmptyPaths_andEverySchemaParamIsWired() {
        val allKinds = ShapeKind.catalogEntries
        assertEquals("Expected 92 catalog shapes", 92, allKinds.size)

        val failures = mutableListOf<String>()
        for (shapeKind in allKinds) {
            val schema = ProceduralShapeSchemas.getSchemaFor(shapeKind)
            val defaults = ProceduralShapeSchemas.defaultParamsFor(shapeKind)
            val baseFp = fingerprint(shapeKind, defaults)

            if (baseFp.contourCount == 0 || baseFp.totalLength <= 1f ||
                !baseFp.bounds.width().isFinite() || !baseFp.bounds.height().isFinite()
            ) {
                failures.add("${schema.shapeId}: empty or non-finite default path")
                continue
            }

            for (spec in schema.parameters) {
                // Enable prerequisite toggle for conditional Smart Rectangle sub-params
                val env = defaults.toMutableMap()
                if (schema.shapeId == "smart_rectangle") {
                    when (spec.key) {
                        "tlRadius", "trRadius", "brRadius", "blRadius",
                        "tlStyle", "trStyle", "brStyle", "blStyle" -> {
                            env["cornersLinked"] = 0f
                            env["tlRadius"] = 28f
                            env["trRadius"] = 28f
                            env["brRadius"] = 28f
                            env["blRadius"] = 28f
                        }
                        "cornersLinked" -> {
                            env["tlRadius"] = 48f
                            env["trRadius"] = 0f
                            env["brRadius"] = 48f
                            env["blRadius"] = 0f
                        }
                        "notchShape", "notchRadius", "notchPosition" -> {
                            env["notchLeft"] = 1f
                            env["notchRight"] = 1f
                        }
                        "toothStyle", "toothCount", "toothDepth" -> {
                            env["perfLeft"] = 1f
                            env["perfRight"] = 1f
                        }
                        "stubOrientation", "stubPosition", "stubDashLength", "stubGap", "stubThickness", "stubRenderMode" -> {
                            env["stubEnabled"] = 1f
                            env["stubRenderMode"] = 0f
                        }
                    }
                }
                if (schema.shapeId == "hud_target" && spec.key == "tickLength") {
                    env["cornerTicks"] = 1f
                }

                val testVals = testValuesFor(spec)
                val firstMap = env.toMutableMap().apply { put(spec.key, testVals.first()) }
                val firstFp = fingerprint(shapeKind, firstMap)
                var changed = false
                for (v in testVals.drop(1)) {
                    val nextMap = env.toMutableMap().apply { put(spec.key, v) }
                    val nextFp = fingerprint(shapeKind, nextMap)
                    if (firstFp.differsFrom(nextFp)) {
                        changed = true
                        break
                    }
                }
                if (!changed) {
                    failures.add("${schema.shapeId}.${spec.key} (${spec.label}) had no measurable effect on path")
                }
            }
        }

        assertTrue(
            "Disconnected or broken shape parameters found:\n${failures.joinToString("\n")}",
            failures.isEmpty()
        )
    }

    @Test
    fun smartRectangle_movieTicketKnockout_andBezierConversionParity() {
        val params = ProceduralShapeSchemas.defaultParamsFor(ShapeKind.SMART_RECTANGLE).toMutableMap().apply {
            put("cornerRadius", 16f)
            put("notchLeft", 1f)
            put("notchRight", 1f)
            put("notchShape", 0f) // Semicircle
            put("notchRadius", 22f)
            put("notchPosition", 50f)
            put("stubEnabled", 1f)
            put("stubOrientation", 0f) // Vertical
            put("stubPosition", 75f)
            put("stubDashLength", 12f)
            put("stubGap", 8f)
            put("stubThickness", 4f)
            put("stubRenderMode", 0f) // Knockout
        }
        val bounds = Rect(0f, 0f, 400f, 220f)
        val path = ParametricShapesEngine.buildProceduralShapePath(ShapeKind.SMART_RECTANGLE, bounds, params, "smart_rectangle")
        assertEquals("Knockout stub divider must use EvenOdd fill type", PathFillType.EvenOdd, path.fillType)

        val pm = PathMeasure(path.asAndroidPath(), false)
        var contours = 0
        do {
            if (pm.length > 0.5f) contours++
        } while (pm.nextContour())
        assertTrue("Movie ticket with knockout stub divider should have outer contour + multiple dash holes (found $contours)", contours >= 4)

        // Verify Convert to Bezier Nodes handles multi-contour EvenOdd cleanly
        val layer = LayerModel(
            id = "ticket_1",
            name = "Movie Ticket",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.SMART_RECTANGLE,
            shapeId = "smart_rectangle",
            shapeParams = params,
            transform = TransformState(width = 400f, height = 220f)
        )
        val bezierNodes = BezierUtils.convertShapeLayerToBezierNodes(layer)
        assertTrue("Bezier conversion must emit nodes for ticket and dash contours", bezierNodes.size > 16)
        val rebuiltPath = BezierUtils.buildBezierPath(bezierNodes, offsetX = 0f, offsetY = 0f, isClosed = true)
        assertEquals("Rebuilt multi-contour Bezier path must preserve EvenOdd fill type", PathFillType.EvenOdd, rebuiltPath.fillType)
    }

    @Test
    fun smartRectangle_combinedMode_andOverlayStroke_andAsymmetricTag() {
        val base = ProceduralShapeSchemas.defaultParamsFor(ShapeKind.SMART_RECTANGLE)

        // 1. Vintage Stamp / Coupon Combined Mode (Scoop corners + L/R Perforations + L/R Notches)
        val combinedParams = base.toMutableMap().apply {
            put("cornerRadius", 24f)
            put("cornerStyle", 2f) // Scoop
            put("notchLeft", 1f)
            put("notchRight", 1f)
            put("notchRadius", 20f)
            put("perfLeft", 1f)
            put("perfRight", 1f)
            put("toothStyle", 0f) // Scallop
            put("toothCount", 12f)
            put("toothDepth", 8f)
        }
        val notchOnly = combinedParams.toMutableMap().apply {
            put("perfLeft", 0f)
            put("perfRight", 0f)
        }
        val perfOnly = combinedParams.toMutableMap().apply {
            put("notchLeft", 0f)
            put("notchRight", 0f)
        }
        val fpCombined = fingerprint(ShapeKind.SMART_RECTANGLE, combinedParams, 400f)
        val fpNotchOnly = fingerprint(ShapeKind.SMART_RECTANGLE, notchOnly, 400f)
        val fpPerfOnly = fingerprint(ShapeKind.SMART_RECTANGLE, perfOnly, 400f)
        assertTrue("Combined mode must differ from notch-only", fpCombined.differsFrom(fpNotchOnly))
        assertTrue("Combined mode must differ from perf-only", fpCombined.differsFrom(fpPerfOnly))
        assertTrue("Combined mode bounds must stay finite within canvas", fpCombined.bounds.width() <= 401f && fpCombined.bounds.height() <= 401f)

        // 2. Overlay Stroke Mode returns dedicated overlay path & keeps main path single-contour
        val overlayParams = base.toMutableMap().apply {
            put("stubEnabled", 1f)
            put("stubRenderMode", 1f) // Overlay Stroke
            put("stubPosition", 70f)
        }
        val rect = Rect(0f, 0f, 360f, 200f)
        val mainOverlayPath = ParametricShapesEngine.buildProceduralShapePath(ShapeKind.SMART_RECTANGLE, rect, overlayParams, "smart_rectangle")
        val overlaySubpath = SmartRectangleEngine.buildStubDividerOverlayPath(rect, overlayParams)
        assertNotNull("Overlay Stroke mode must return a non-null dashed overlay path", overlaySubpath)
        assertNull(
            "Knockout mode must NOT return an overlay path",
            SmartRectangleEngine.buildStubDividerOverlayPath(rect, overlayParams.toMutableMap().apply { put("stubRenderMode", 0f) })
        )
        val mainPm = PathMeasure(mainOverlayPath.asAndroidPath(), false)
        var mainContours = 0
        do { if (mainPm.length > 0.5f) mainContours++ } while (mainPm.nextContour())
        assertEquals("Overlay Stroke mode must keep main ticket path single-contour", 1, mainContours)

        // 3. Asymmetric Tag (unlinked corners + Left notch only)
        val asymParams = base.toMutableMap().apply {
            put("cornersLinked", 0f)
            put("tlRadius", 40f); put("tlStyle", 1f) // Chamfer
            put("trRadius", 8f); put("trStyle", 0f)  // Round
            put("brRadius", 28f); put("brStyle", 2f) // Scoop
            put("blRadius", 0f); put("blStyle", 0f)  // Sharp
            put("notchLeft", 1f)
            put("notchRight", 0f)
            put("notchRadius", 18f)
        }
        val fpAsym = fingerprint(ShapeKind.SMART_RECTANGLE, asymParams, 360f)
        assertEquals("Asymmetric tag without knockout divider is a single clean contour", 1, fpAsym.contourCount)
        assertTrue("Asymmetric tag path length should exceed plain perimeter", fpAsym.totalLength > 1000f)
    }

    @Test
    fun burstSticker_andStarburst_outerRadiusScalesAndRoundnessFilletsAnd1000pxUnclipped() {
        // 1. Burst Sticker Outer Radius actually scales size (no destructive flush-bounds normalization!)
        val burstDefaults = ProceduralShapeSchemas.defaultParamsFor(ShapeKind.BURST_STICKER)
        val burstHalf = fingerprint(
            ShapeKind.BURST_STICKER,
            burstDefaults.toMutableMap().apply { put("outerRadius", 50f); put("innerRadius", 35f) },
            size = 400f
        )
        val burstFull = fingerprint(
            ShapeKind.BURST_STICKER,
            burstDefaults.toMutableMap().apply { put("outerRadius", 100f); put("innerRadius", 70f) },
            size = 400f
        )
        val ratioW = burstHalf.bounds.width() / burstFull.bounds.width().coerceAtLeast(1f)
        assertTrue(
            "Burst Sticker outerRadius=50 should be ~50% width of outerRadius=100 (actual ratio=$ratioW)",
            ratioW in 0.45f..0.55f
        )

        // 2. Burst Sticker Point Roundness visibly curves corners via roundPolygonPath
        val burstSharp = fingerprint(
            ShapeKind.BURST_STICKER,
            burstDefaults.toMutableMap().apply { put("roundness", 0f) },
            size = 400f
        )
        val burstRounded = fingerprint(
            ShapeKind.BURST_STICKER,
            burstDefaults.toMutableMap().apply { put("roundness", 80f) },
            size = 400f
        )
        assertTrue("Burst Sticker roundness must visibly alter geometry", burstSharp.differsFrom(burstRounded))
        assertTrue(
            "Rounded polygon vertices should have shorter perimeter than sharp tips",
            burstRounded.totalLength < burstSharp.totalLength
        )

        // 3. Starburst at 1000x1000 px has valid unclipped symmetric bounds inside [0..1000]
        val starDefaults = ProceduralShapeSchemas.defaultParamsFor(ShapeKind.STARBURST)
        val star1000 = fingerprint(
            ShapeKind.STARBURST,
            starDefaults.toMutableMap().apply { put("outerRadius", 100f); put("rays", 20f) },
            size = 1000f
        )
        assertTrue("Starburst 1000px left bound unclipped", star1000.bounds.left >= -0.5f)
        assertTrue("Starburst 1000px top bound unclipped", star1000.bounds.top >= -0.5f)
        assertTrue("Starburst 1000px right bound unclipped", star1000.bounds.right <= 1000.5f)
        assertTrue("Starburst 1000px bottom bound unclipped", star1000.bounds.bottom <= 1000.5f)
        assertTrue("Starburst 1000px should span full diameter", star1000.bounds.width() > 950f)
    }
}
