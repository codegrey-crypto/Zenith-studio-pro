package com.zenith.studio.domain.geometry

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import com.zenith.studio.data.models.ProceduralShapeSchemas
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.domain.geometry.NormCanvas.Companion.degToRad
import com.zenith.studio.domain.geometry.NormCanvas.Companion.pseudoRandom
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

object ParametricShapesEngine {

    /**
     * Master entry point for generating any of the 92 catalog shapes (or legacy aliases)
     * from its dynamic parameter map.
     *
     * Note: We do NOT blindly apply `normalizePathToFlushBounds` to parametric shapes because
     * post-normalizing erases radius/scale/outerRadius/rotation/taper/notch geometry.
     * Only the 4 legacy non-catalog primitives normalize to flush bounds.
     */
    fun buildProceduralShapePath(
        kind: ShapeKind,
        bounds: Rect,
        params: Map<String, Float> = emptyMap(),
        customShapeId: String? = null
    ): Path {
        val path = Path()
        if (bounds.width <= 0.5f || bounds.height <= 0.5f) return path

        val schema = ProceduralShapeSchemas.getSchemaFor(kind, customShapeId)
        val mergedParams = ProceduralShapeSchemas.defaultParamsFor(kind).toMutableMap()
        mergedParams.putAll(params)
        val targetId = customShapeId?.takeIf { it.isNotBlank() } ?: kind.canonicalShapeId
        val nc = NormCanvas(bounds)

        if (schema.useEvenOddFill) {
            path.fillType = PathFillType.EvenOdd
        }

        // Legacy non-catalog primitives still supported for existing saved projects
        when (kind) {
            ShapeKind.CLOUD -> {
                buildLegacyCloud(nc, path)
                NormCanvas.normalizePathToFlushBounds(path, bounds)
                return path
            }
            ShapeKind.LIGHTNING -> {
                buildLegacyLightning(nc, path)
                NormCanvas.normalizePathToFlushBounds(path, bounds)
                return path
            }
            ShapeKind.SPEECH_BUBBLE, ShapeKind.CHAT_BUBBLE -> {
                buildLegacySpeechBubble(nc, mergedParams, path)
                NormCanvas.normalizePathToFlushBounds(path, bounds)
                return path
            }
            ShapeKind.LINE, ShapeKind.FLOW_CONNECTOR -> {
                nc.addLineSegmentRibbon(path, 0f, 50f, 100f, 50f, 6f, true)
                NormCanvas.normalizePathToFlushBounds(path, bounds)
                return path
            }
            else -> Unit
        }

        // 1. Core & Studio shapes (15 shapes)
        if (generateCoreOrStudioShape(targetId, nc, mergedParams, path)) {
            return path
        }
        // 2. Creative & Badges (31 shapes)
        if (CreativeBadgesShapesEngine.generate(targetId, nc, mergedParams, path)) {
            return path
        }
        // 3. Futuristic HUDs & Tech (26 shapes)
        if (FuturisticHudShapesEngine.generate(targetId, nc, mergedParams, path)) {
            return path
        }
        // 4. Graphic & Reference Accents (20 shapes)
        if (ReferenceInspiredShapesEngine.generate(targetId, nc, mergedParams, path)) {
            return path
        }

        // Fallback to smart_rectangle
        SmartRectangleEngine.buildPath(nc.bounds, mergedParams, path)
        return path
    }

    private fun generateCoreOrStudioShape(
        shapeId: String,
        nc: NormCanvas,
        p: Map<String, Float>,
        path: Path
    ): Boolean {
        when (shapeId) {
            "smart_rectangle" -> SmartRectangleEngine.buildPath(nc.bounds, p, path)
            "parametric_polygon" -> buildParametricPolygon(nc, p, path)
            "parametric_star" -> buildParametricStar(nc, p, path)
            "circle" -> buildCircle(nc, p, path)
            "ellipse" -> buildEllipse(nc, p, path)
            "heart" -> buildHeart(nc, p, path)
            "cross" -> buildCross(nc, p, path)
            "arrow" -> buildArrow(nc, p, path)
            "spiral" -> buildSpiral(nc, p, path)
            "wave" -> buildWave(nc, p, path)
            "gear" -> buildGear(nc, p, path)
            "ring" -> buildRing(nc, p, path)
            "pie_slice" -> buildPieSlice(nc, p, path)
            "shield" -> buildShield(nc, p, path)
            "crescent" -> buildCrescent(nc, p, path)
            else -> return false
        }
        return true
    }

    private fun buildParametricPolygon(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val sides = (p["sides"] ?: 6f).roundToInt().coerceIn(3, 24)
        val cornerRadiusPx = (p["cornerRadius"] ?: 0f).coerceIn(0f, 2000f)
        val rotationDeg = p["rotation"] ?: 0f
        val rotRad = degToRad(rotationDeg - 90f)
        val ptsPx = ArrayList<Offset>(sides)
        for (i in 0 until sides) {
            val a = rotRad + (i.toFloat() * 2f * PI.toFloat()) / sides.toFloat()
            ptsPx.add(nc.radialPt(100f, a))
        }
        NormCanvas.roundPolygonPath(path, ptsPx, cornerRadiusPx, closed = true)
    }

    private fun buildParametricStar(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val points = (p["points"] ?: 5f).roundToInt().coerceIn(3, 32)
        val outerPct = (p["outerRadius"] ?: 100f).coerceIn(20f, 100f)
        val rawInnerPct = (p["innerRadius"] ?: 45f).coerceIn(5f, 95f)
        val innerPct = min(rawInnerPct, outerPct * 0.95f)
        val roundness = (p["cornerRadius"] ?: 0f).coerceIn(0f, 25f)
        val asymmetry = (p["asymmetry"] ?: 0f).coerceIn(0f, 35f)

        val total = points * 2
        val ptsPx = ArrayList<Offset>(total)
        for (i in 0 until total) {
            val a = (i.toFloat() * PI.toFloat()) / points.toFloat() - PI.toFloat() / 2f
            val basePct = if (i % 2 == 0) outerPct else innerPct
            val jitter = if (asymmetry > 0.1f && i % 2 == 0) {
                (pseudoRandom(i * 17 + points * 3) - 0.5f) * asymmetry * 1.15f
            } else {
                0f
            }
            val pct = (basePct + jitter).coerceIn(6f, 100f)
            ptsPx.add(nc.radialPt(pct, a))
        }
        val radiusPx = (roundness / 100f) * nc.halfMinPx * 1.4f
        NormCanvas.roundPolygonPath(path, ptsPx, radiusPx, closed = true)
    }

    private fun buildCircle(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val radiusPct = (p["radius"] ?: 100f).coerceIn(10f, 100f)
        val rPx = (radiusPct / 100f) * nc.halfMinPx
        nc.addCirclePx(path, nc.cxPx, nc.cyPx, rPx)
    }

    private fun buildEllipse(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val rxPct = (p["radiusX"] ?: p["rx"]?.let { it * 2f } ?: 100f).coerceIn(10f, 100f)
        val ryPct = (p["radiusY"] ?: p["ry"]?.let { it * 2f } ?: 70f).coerceIn(10f, 100f)
        val rotation = p["rotation"] ?: 0f
        val rxPx = (rxPct / 100f) * (nc.w * 0.5f)
        val ryPx = (ryPct / 100f) * (nc.h * 0.5f)
        nc.addEllipsePx(path, nc.cxPx, nc.cyPx, rxPx, ryPx, rotation)
    }

    private fun buildHeart(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val widthPct = (p["width"] ?: 96f).coerceIn(30f, 100f)
        val heightPct = (p["height"] ?: 92f).coerceIn(30f, 100f)
        val cleftDepth = (p["cleftDepth"] ?: 14f).coerceIn(0f, 30f)
        val tipSharpnessPct = (p["tipSharpness"] ?: 50f).coerceIn(0f, 100f)

        val halfW = widthPct * 0.5f
        val topEdge = 50f - heightPct * 0.5f
        val bottomY = 50f + heightPct * 0.5f
        val cleftY = topEdge + (heightPct * 0.12f) + (cleftDepth * (heightPct / 100f) * 0.85f)
        val lobeShoulderY = topEdge + heightPct * 0.30f
        val lowerBellyY = topEdge + heightPct * 0.62f
        val tipCtrlY = topEdge + heightPct * 0.80f
        val tipFactor = 1f - (tipSharpnessPct / 100f) * 0.72f

        nc.moveTo(path, 50f, cleftY)
        nc.cubicTo(
            path,
            50f - halfW * 0.28f, topEdge - heightPct * 0.04f,
            50f - halfW, topEdge + heightPct * 0.02f,
            50f - halfW, lobeShoulderY
        )
        nc.cubicTo(
            path,
            50f - halfW, lowerBellyY,
            50f - halfW * tipFactor, tipCtrlY,
            50f, bottomY
        )
        nc.cubicTo(
            path,
            50f + halfW * tipFactor, tipCtrlY,
            50f + halfW, lowerBellyY,
            50f + halfW, lobeShoulderY
        )
        nc.cubicTo(
            path,
            50f + halfW, topEdge + heightPct * 0.02f,
            50f + halfW * 0.28f, topEdge - heightPct * 0.04f,
            50f, cleftY
        )
        path.close()
    }

    private fun buildCross(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val armThickness = (p["armThickness"] ?: 32f).coerceIn(10f, 85f)
        val cornerRadius = (p["cornerRadius"] ?: 0f).coerceIn(0f, 20f)
        val rawArmRatio = p["armRatio"] ?: 50f
        val armRatioFrac = if (rawArmRatio <= 1f) rawArmRatio.coerceIn(0.2f, 0.8f) else (rawArmRatio / 100f).coerceIn(0.2f, 0.8f)

        val halfX = nc.isoX(armThickness * 0.5f).coerceAtMost(45f)
        val halfY = nc.isoY(armThickness * 0.5f).coerceAtMost(45f)
        val crossY = (100f * armRatioFrac).coerceIn(halfY + 2f, 100f - halfY - 2f)
        val topY = max(0f, crossY - halfY)
        val botY = min(100f, crossY + halfY)
        val leftX = 50f - halfX
        val rightX = 50f + halfX

        val pts = listOf(
            Offset(leftX, 0f),
            Offset(rightX, 0f),
            Offset(rightX, topY),
            Offset(100f, topY),
            Offset(100f, botY),
            Offset(rightX, botY),
            Offset(rightX, 100f),
            Offset(leftX, 100f),
            Offset(leftX, botY),
            Offset(0f, botY),
            Offset(0f, topY),
            Offset(leftX, topY)
        )
        nc.addPolygon(path, pts, cornerRadius)
    }

    private fun buildArrow(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val headWidth = (p["headWidth"] ?: 64f).coerceIn(20f, 96f)
        val headLength = (p["headLength"] ?: 34f).coerceIn(10f, 60f)
        val shaftThickness = (p["shaftThickness"] ?: 26f).coerceIn(6f, 60f)
        val cornerRadius = (p["cornerRadius"] ?: 0f).coerceIn(0f, 20f)
        val doubleHeaded = (p["doubleHeaded"] ?: 0f) >= 0.5f

        val halfHead = headWidth * 0.5f
        val halfShaft = min(halfHead - 1.5f, shaftThickness * 0.5f).coerceAtLeast(2f)
        val xLeft = 2f
        val xRight = 98f
        val span = xRight - xLeft

        val pts = if (doubleHeaded) {
            val headLen = min(headLength, span * 0.44f)
            val hLeft = xLeft + headLen
            val hRight = xRight - headLen
            listOf(
                Offset(xLeft, 50f),
                Offset(hLeft, 50f - halfHead),
                Offset(hLeft, 50f - halfShaft),
                Offset(hRight, 50f - halfShaft),
                Offset(hRight, 50f - halfHead),
                Offset(xRight, 50f),
                Offset(hRight, 50f + halfHead),
                Offset(hRight, 50f + halfShaft),
                Offset(hLeft, 50f + halfShaft),
                Offset(hLeft, 50f + halfHead)
            )
        } else {
            val headXRight = (xRight - min(headLength, span * 0.85f)).coerceIn(xLeft + 4f, xRight - 4f)
            listOf(
                Offset(xLeft, 50f - halfShaft),
                Offset(headXRight, 50f - halfShaft),
                Offset(headXRight, 50f - halfHead),
                Offset(xRight, 50f),
                Offset(headXRight, 50f + halfHead),
                Offset(headXRight, 50f + halfShaft),
                Offset(xLeft, 50f + halfShaft)
            )
        }
        nc.addPolygon(path, pts, cornerRadius)
    }

    private fun buildSpiral(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val turns = (p["turns"] ?: 3f).coerceIn(1f, 15f)
        val spacing = (p["spacing"] ?: 1.5f).coerceIn(0.2f, 3f)
        val strokeWidth = (p["strokeWidth"] ?: 4.5f).coerceIn(1.5f, 10f)
        val innerRadius = (p["innerRadius"] ?: 5f).coerceIn(0f, 30f)
        val spiralType = (p["spiralType"] ?: 0f).roundToInt() // 0=archimedean, 1=logarithmic

        val steps = (turns * 32f).roundToInt().coerceIn(36, 360)
        val maxTargetR = (innerRadius + (46f - innerRadius) * (spacing / 3f).coerceIn(0.15f, 1f)).coerceIn(innerRadius + 4f, 47f)
        val pts = ArrayList<Offset>(steps + 1)

        for (i in 0..steps) {
            val frac = i.toFloat() / steps.toFloat()
            val theta = frac * turns * 2f * PI.toFloat()
            val r = if (spiralType == 1) {
                val expFactor = frac.pow(1.65f)
                innerRadius + (maxTargetR - innerRadius) * expFactor
            } else {
                innerRadius + (maxTargetR - innerRadius) * frac
            }
            pts.add(Offset(50f + nc.isoX(r) * cos(theta), 50f + nc.isoY(r) * sin(theta)))
        }
        nc.addPolylineRibbon(path, pts, strokeWidth, taperStart = 0.85f, taperEnd = 1f, roundCaps = true)
    }

    private fun buildWave(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val amplitude = (p["amplitude"] ?: 18f).coerceIn(2f, 40f)
        val frequency = (p["frequency"] ?: 3f).coerceIn(1f, 10f)
        val phaseRad = degToRad(p["phase"] ?: 0f)
        val thickness = (p["thickness"] ?: 7f).coerceIn(2f, 20f)
        val closedBottom = (p["closedBottom"] ?: 0f) >= 0.5f

        val steps = (frequency * 24f).roundToInt().coerceIn(48, 180)
        if (closedBottom) {
            val baseMidY = 50f - amplitude * 0.25f
            val bottomY = min(98f, baseMidY + amplitude + thickness)
            nc.moveTo(path, 2f, bottomY)
            for (i in 0..steps) {
                val frac = i.toFloat() / steps.toFloat()
                val x = 2f + 96f * frac
                val y = (baseMidY + amplitude * sin(frac * frequency * 2f * PI.toFloat() + phaseRad)).coerceIn(2f, bottomY - 1f)
                nc.lineTo(path, x, y)
            }
            nc.lineTo(path, 98f, bottomY)
            path.close()
        } else {
            val pts = ArrayList<Offset>(steps + 1)
            for (i in 0..steps) {
                val frac = i.toFloat() / steps.toFloat()
                val x = 2f + 96f * frac
                val y = (50f + amplitude * sin(frac * frequency * 2f * PI.toFloat() + phaseRad)).coerceIn(4f, 96f)
                pts.add(Offset(x, y))
            }
            nc.addPolylineRibbon(path, pts, thickness, roundCaps = true)
        }
    }

    private fun buildGear(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val teeth = (p["teeth"] ?: 12f).roundToInt().coerceIn(4, 32)
        val toothDepth = (p["toothDepth"] ?: 11f).coerceIn(2f, 25f)
        val bevelParam = (p["bevel"] ?: 3f).coerceIn(0f, 10f)
        val roundness = (p["cornerRadius"] ?: 0f).coerceIn(0f, 15f)
        val shaftRadius = (p["shaftRadius"] ?: 15f).coerceIn(0f, 35f)

        val outerPct = 98f
        val rootPct = max(22f, outerPct - toothDepth * 2f)
        // Map bevel 0..10 cleanly into tooth tip taper fraction 0.04..0.44
        val bevelFrac = 0.04f + (bevelParam / 10f) * 0.40f
        val step = (2f * PI.toFloat()) / teeth.toFloat()
        val ptsPx = ArrayList<Offset>(teeth * 4)

        for (i in 0 until teeth) {
            val a0 = i * step - PI.toFloat() / 2f
            val a1 = a0 + step * bevelFrac * 0.5f
            val a2 = a0 + step * (0.5f - bevelFrac * 0.5f)
            val a3 = a0 + step * 0.5f

            ptsPx.add(nc.radialPt(rootPct, a0))
            ptsPx.add(nc.radialPt(outerPct, a1))
            ptsPx.add(nc.radialPt(outerPct, a2))
            ptsPx.add(nc.radialPt(rootPct, a3))
        }

        path.fillType = PathFillType.EvenOdd
        val radiusPx = (roundness / 100f) * nc.halfMinPx * 0.8f
        NormCanvas.roundPolygonPath(path, ptsPx, radiusPx, closed = true)

        if (shaftRadius > 0.5f) {
            val borePct = min(shaftRadius * 2f, rootPct - 8f).coerceAtLeast(3f)
            nc.addCirclePx(path, nc.cxPx, nc.cyPx, (borePct / 100f) * nc.halfMinPx)
        }
    }

    private fun buildRing(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val outerPct = (p["outerRadius"] ?: 96f).coerceIn(20f, 100f)
        val rawInnerPct = (p["innerRadius"] ?: 54f).coerceIn(5f, 92f)
        val innerPct = min(rawInnerPct, outerPct * 0.95f)
        val sweepAngle = (p["sweepAngle"] ?: 360f).coerceIn(30f, 360f)

        val outerPx = (outerPct / 100f) * nc.halfMinPx
        val innerPx = (innerPct / 100f) * nc.halfMinPx

        if (sweepAngle >= 359f) {
            path.fillType = PathFillType.EvenOdd
            nc.addCirclePx(path, nc.cxPx, nc.cyPx, outerPx)
            nc.addCirclePx(path, nc.cxPx, nc.cyPx, innerPx)
        } else {
            val steps = 48
            val startDeg = -90f
            for (i in 0..steps) {
                val rad = degToRad(startDeg + sweepAngle * (i.toFloat() / steps.toFloat()))
                val x = nc.cxPx + outerPx * cos(rad)
                val y = nc.cyPx + outerPx * sin(rad)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            for (i in steps downTo 0) {
                val rad = degToRad(startDeg + sweepAngle * (i.toFloat() / steps.toFloat()))
                val x = nc.cxPx + innerPx * cos(rad)
                val y = nc.cyPx + innerPx * sin(rad)
                path.lineTo(x, y)
            }
            path.close()
        }
    }

    private fun buildPieSlice(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val startDeg = (p["startAngle"] ?: 35f) - 90f
        val sweepDeg = (p["sweepAngle"] ?: 270f).coerceIn(15f, 345f)
        val innerPct = (p["innerRadius"] ?: 0f).coerceIn(0f, 75f)
        val outerPx = nc.halfMinPx * 0.98f
        val innerPx = (innerPct / 100f) * outerPx
        val steps = 48

        if (innerPx <= 1f) {
            path.moveTo(nc.cxPx, nc.cyPx)
            for (i in 0..steps) {
                val rad = degToRad(startDeg + sweepDeg * (i.toFloat() / steps.toFloat()))
                path.lineTo(nc.cxPx + outerPx * cos(rad), nc.cyPx + outerPx * sin(rad))
            }
            path.close()
        } else {
            for (i in 0..steps) {
                val rad = degToRad(startDeg + sweepDeg * (i.toFloat() / steps.toFloat()))
                val x = nc.cxPx + outerPx * cos(rad)
                val y = nc.cyPx + outerPx * sin(rad)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            for (i in steps downTo 0) {
                val rad = degToRad(startDeg + sweepDeg * (i.toFloat() / steps.toFloat()))
                path.lineTo(nc.cxPx + innerPx * cos(rad), nc.cyPx + innerPx * sin(rad))
            }
            path.close()
        }
    }

    private fun buildShield(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val shoulderDrop = (p["shoulderHeight"] ?: p["shoulderDrop"] ?: 20f).coerceIn(5f, 45f)
        val bellyCurve = (p["bellyCurve"] ?: 28f).coerceIn(10f, 60f)
        val topDip = (p["topDip"] ?: 0f).coerceIn(-15f, 15f)
        val roundness = (p["cornerRadius"] ?: 0f).coerceIn(0f, 15f)

        val topY = 4f
        val shoulderY = (topY + shoulderDrop).coerceIn(12f, 60f)
        val bottomY = 96f
        val leftX = 6f
        val rightX = 94f

        if (roundness <= 0.1f) {
            nc.moveTo(path, 50f, topY + max(0f, topDip * 0.4f))
            nc.quadTo(path, 72f, topY + topDip, rightX, shoulderY)
            nc.cubicTo(path, rightX, bottomY - bellyCurve, 70f, bottomY - 8f, 50f, bottomY)
            nc.cubicTo(path, 30f, bottomY - 8f, leftX, bottomY - bellyCurve, leftX, shoulderY)
            nc.quadTo(path, 28f, topY + topDip, 50f, topY + max(0f, topDip * 0.4f))
            path.close()
        } else {
            // Sample smooth crest perimeter and apply universal vertex filleting to soften corners & tip
            val pts = ArrayList<Offset>(32)
            val crownCenterY = topY + max(0f, topDip * 0.4f)
            // Top-right crown arc
            val crownSteps = 6
            for (i in 0..crownSteps) {
                val t = i.toFloat() / crownSteps.toFloat()
                val mt = 1f - t
                val x = mt * mt * 50f + 2f * mt * t * 72f + t * t * rightX
                val y = mt * mt * crownCenterY + 2f * mt * t * (topY + topDip) + t * t * shoulderY
                pts.add(Offset(x, y))
            }
            // Right belly cubic to tip
            val sideSteps = 8
            for (i in 1..sideSteps) {
                val t = i.toFloat() / sideSteps.toFloat()
                val mt = 1f - t
                val x = mt * mt * mt * rightX + 3f * mt * mt * t * rightX + 3f * mt * t * t * 70f + t * t * t * 50f
                val y = mt * mt * mt * shoulderY + 3f * mt * mt * t * (bottomY - bellyCurve) + 3f * mt * t * t * (bottomY - 8f) + t * t * t * bottomY
                pts.add(Offset(x, y))
            }
            // Tip to left shoulder
            for (i in 1..sideSteps) {
                val t = i.toFloat() / sideSteps.toFloat()
                val mt = 1f - t
                val x = mt * mt * mt * 50f + 3f * mt * mt * t * 30f + 3f * mt * t * t * leftX + t * t * t * leftX
                val y = mt * mt * mt * bottomY + 3f * mt * mt * t * (bottomY - 8f) + 3f * mt * t * t * (bottomY - bellyCurve) + t * t * t * shoulderY
                pts.add(Offset(x, y))
            }
            // Left shoulder to crown center
            for (i in 1 until crownSteps) {
                val t = i.toFloat() / crownSteps.toFloat()
                val mt = 1f - t
                val x = mt * mt * leftX + 2f * mt * t * 28f + t * t * 50f
                val y = mt * mt * shoulderY + 2f * mt * t * (topY + topDip) + t * t * crownCenterY
                pts.add(Offset(x, y))
            }
            // Fillet only the sharp anchor vertices cleanly via roundPolygonPath on the sampled contour
            nc.addPolygon(path, pts, roundness * 1.1f)
        }
    }

    private fun buildCrescent(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val offsetUnits = (p["phaseOffset"] ?: p["cutoutOffset"] ?: 24f).coerceIn(10f, 45f)
        val cutoutScale = (p["cutoutScale"] ?: 88f).coerceIn(55f, 115f) / 100f
        val rotRad = degToRad(p["tiltAngle"] ?: p["rotation"] ?: -15f)

        val outerPx = nc.halfMinPx * 0.96f
        val cutPx = outerPx * cutoutScale
        val offsetPx = (offsetUnits / 50f) * outerPx
        val cutCx = nc.cxPx + offsetPx * cos(rotRad)
        val cutCy = nc.cyPx + offsetPx * sin(rotRad)

        val outerPath = Path()
        nc.addCirclePx(outerPath, nc.cxPx, nc.cyPx, outerPx)
        val innerPath = Path()
        nc.addCirclePx(innerPath, cutCx, cutCy, cutPx)
        path.op(outerPath, innerPath, androidx.compose.ui.graphics.PathOperation.Difference)
    }

    private fun buildLegacyCloud(nc: NormCanvas, path: Path) {
        nc.addCircle(path, 30f, 58f, 18f)
        nc.addCircle(path, 48f, 44f, 22f)
        nc.addCircle(path, 70f, 56f, 17f)
        nc.addRect(path, 28f, 52f, 44f, 24f, 6f)
    }

    private fun buildLegacyLightning(nc: NormCanvas, path: Path) {
        val pts = listOf(
            Offset(58f, 8f),
            Offset(22f, 54f),
            Offset(48f, 54f),
            Offset(38f, 92f),
            Offset(78f, 44f),
            Offset(52f, 44f)
        )
        nc.addPolygon(path, pts, 0f)
    }

    private fun buildLegacySpeechBubble(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cut = (p["cornerRadius"] ?: 12f).coerceIn(2f, 22f)
        val pts = listOf(
            Offset(10f, 12f),
            Offset(90f, 12f),
            Offset(90f, 68f),
            Offset(52f, 68f),
            Offset(32f, 88f),
            Offset(36f, 68f),
            Offset(10f, 68f)
        )
        nc.addPolygon(path, pts, cut * 0.4f)
    }

    /**
     * Backward-compatible entry point for legacy callers.
     */
    fun buildSpecializedShape(
        kind: ShapeKind,
        bounds: Rect,
        cut: Float,
        sides: Int,
        innerRatio: Float
    ): Path {
        val params = ProceduralShapeSchemas.defaultParamsFor(kind).toMutableMap()
        if (cut > 0f && params.containsKey("cornerRadius")) {
            params["cornerRadius"] = cut.coerceIn(0f, 40f)
        }
        if (sides > 0) {
            if (params.containsKey("sides")) params["sides"] = sides.toFloat()
            if (params.containsKey("points")) params["points"] = sides.toFloat()
            if (params.containsKey("teeth")) params["teeth"] = sides.toFloat()
        }
        if (innerRatio > 0f && params.containsKey("innerRadius")) {
            params["innerRadius"] = (innerRatio * 100f).coerceIn(10f, 90f)
        }
        return buildProceduralShapePath(kind, bounds, params)
    }
}
