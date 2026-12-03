package com.zenith.studio.domain.geometry

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import com.zenith.studio.domain.geometry.NormCanvas.Companion.degToRad
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 20 Graphic & Reference Accents procedural vector generators with 100% schema-key parity.
 */
object ReferenceInspiredShapesEngine {

    fun generate(shapeId: String, nc: NormCanvas, p: Map<String, Float>, path: Path): Boolean {
        when (shapeId) {
            "ref_daisy_sun" -> buildRefDaisySun(nc, p, path)
            "ref_quad_sparkle" -> buildRefQuadSparkle(nc, p, path)
            "ref_orbit_trio" -> buildRefOrbitTrio(nc, p, path)
            "ref_speed_lines" -> buildRefSpeedLines(nc, p, path)
            "ref_ink_strokes" -> buildRefInkStrokes(nc, p, path)
            "ref_twinkle_stack" -> buildRefTwinkleStack(nc, p, path)
            "ref_burst_arrow" -> buildRefBurstArrow(nc, p, path)
            "ref_mini_sticker_flower" -> buildRefMiniStickerFlower(nc, p, path)
            "ref_staggered_squares" -> buildRefStaggeredSquares(nc, p, path)
            "ref_dot_swatch" -> buildRefDotSwatch(nc, p, path)
            "ref_aperture" -> buildRefAperture(nc, p, path)
            "ref_pin_spark" -> buildRefPinSpark(nc, p, path)
            "ref_rotor" -> buildRefRotor(nc, p, path)
            "ref_turbine" -> buildRefTurbine(nc, p, path)
            "ref_fluid_splat" -> buildRefFluidSplat(nc, p, path)
            "ref_windmill" -> buildRefWindmill(nc, p, path)
            "ref_saturn" -> buildRefSaturn(nc, p, path)
            "ref_comet_rays" -> buildRefCometRays(nc, p, path)
            "ref_spiky_splat" -> buildRefSpikySplat(nc, p, path)
            "ref_connected_dots" -> buildRefConnectedDots(nc, p, path)
            else -> return false
        }
        return true
    }

    private fun addFourPointSparkle(
        nc: NormCanvas,
        path: Path,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        pinch: Float = 0.22f
    ) {
        val px = rx * pinch
        val py = ry * pinch
        nc.moveTo(path, cx, cy - ry)
        nc.quadTo(path, cx + px, cy - py, cx + rx, cy)
        nc.quadTo(path, cx + px, cy + py, cx, cy + ry)
        nc.quadTo(path, cx - px, cy + py, cx - rx, cy)
        nc.quadTo(path, cx - px, cy - py, cx, cy - ry)
        path.close()
    }

    private fun buildRefDaisySun(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val petals = (p["petals"] ?: 20f).roundToInt().coerceIn(8, 32)
        val petalLen = (p["petalLength"] ?: 35f).coerceIn(12f, 42f)
        val petalWidth = (p["petalWidth"] ?: 7f).coerceIn(2f, 15f)

        val centerRadius = max(6f, 46f - petalLen * 0.85f).coerceIn(7f, 20f)
        path.fillType = PathFillType.EvenOdd
        nc.addCircle(path, 50f, 50f, centerRadius)
        nc.addCircle(path, 50f, 50f, max(3f, centerRadius * 0.45f))

        val rStart = centerRadius + 2.5f
        val actualLen = min(petalLen * 0.65f, 48f - rStart).coerceAtLeast(6f)
        val rMid = rStart + actualLen * 0.5f
        val rx = actualLen * 0.5f
        val ry = max(1.5f, petalWidth * 0.55f)
        for (i in 0 until petals) {
            val deg = (i * 360f) / petals.toFloat()
            val rad = degToRad(deg)
            val cx = 50f + rMid * cos(rad)
            val cy = 50f + rMid * sin(rad)
            nc.addEllipse(path, cx, cy, rx, ry, deg, steps = 20)
        }
    }

    private fun buildRefQuadSparkle(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val scale = (p["scale"] ?: 85f).coerceIn(40f, 100f) / 100f
        val gap = (p["gap"] ?: 6f).coerceIn(0f, 18f)

        val mainR = 26f * scale
        val accentR = 12f * scale
        val spread = 14f + gap * 1.15f

        addFourPointSparkle(nc, path, 44f, 44f, mainR, mainR, 0.2f)
        addFourPointSparkle(nc, path, 44f + spread, 44f - spread * 0.8f, accentR, accentR, 0.22f)
        addFourPointSparkle(nc, path, 44f + spread * 0.85f, 44f + spread * 0.9f, accentR * 0.82f, accentR * 0.82f, 0.22f)
        nc.addCircle(path, 44f - spread * 0.85f, 44f + spread * 0.75f, max(2f, accentR * 0.34f))
    }

    private fun buildRefOrbitTrio(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val strokeWidth = (p["ringThickness"] ?: p["strokeWidth"] ?: 9f).coerceIn(3f, 16f) * 0.55f
        val baseRot = p["rotation"] ?: 0f
        val rx = 42f
        val ry = 16f
        val angles = listOf(baseRot, baseRot + 60f, baseRot - 60f)

        for (deg in angles) {
            val rotRad = degToRad(deg)
            val cosR = cos(rotRad)
            val sinR = sin(rotRad)
            val steps = 40
            val pts = ArrayList<Offset>(steps + 1)
            for (s in 0..steps) {
                val a = (s.toFloat() / steps.toFloat()) * 2f * PI.toFloat()
                val ex = rx * cos(a)
                val ey = ry * sin(a)
                pts.add(Offset(50f + ex * cosR - ey * sinR, 50f + ex * sinR + ey * cosR))
            }
            nc.addPolylineRibbon(path, pts, strokeWidth, roundCaps = true)
        }
        nc.addCircle(path, 50f, 50f, max(4f, strokeWidth * 1.35f))
    }

    private fun buildRefSpeedLines(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val lines = (p["lines"] ?: 9f).roundToInt().coerceIn(4, 14)
        val thickness = (p["thickness"] ?: 3f).coerceIn(1f, 6f)
        val spread = (p["spread"] ?: 6f).coerceIn(3f, 9f)
        val angleDeg = -35f
        val rad = degToRad(angleDeg)
        val dx = cos(rad)
        val dy = sin(rad)
        val nx = -dy
        val ny = dx

        val maxSpacing = 74f / max(1, lines - 1).toFloat()
        val spacing = min(spread * 1.35f, maxSpacing)
        for (i in 0 until lines) {
            val offsetN = (i - (lines - 1) * 0.5f) * spacing
            val halfLen = if (i % 2 == 0) 34f else 22f
            val shiftT = if (i % 3 == 0) -5f else 5f
            val cx = 50f + nx * offsetN + dx * shiftT
            val cy = 50f + ny * offsetN + dy * shiftT
            nc.addLineSegmentRibbon(
                path,
                cx - dx * halfLen,
                cy - dy * halfLen,
                cx + dx * halfLen,
                cy + dy * halfLen,
                thickness,
                roundCaps = true
            )
            if (i % 2 == 1) {
                nc.addCircle(path, cx - dx * (halfLen + 7f), cy - dy * (halfLen + 7f), thickness * 0.55f)
            }
        }
    }

    private fun buildRefInkStrokes(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val strokes = (p["strokes"] ?: 6f).roundToInt().coerceIn(3, 9)
        val thickness = (p["strokeWidth"] ?: p["thickness"] ?: 5f).coerceIn(2f, 10f)
        val slant = (p["slant"] ?: p["arch"] ?: 12f).coerceIn(-30f, 30f)

        val spanY = 66f
        val y0 = 50f - spanY * 0.5f
        val stepY = if (strokes > 1) spanY / (strokes - 1).toFloat() else 0f

        for (i in 0 until strokes) {
            val baseY = if (strokes > 1) y0 + i * stepY else 50f
            val dir = if (i % 2 == 0) -1f else 1f
            val pts = ArrayList<Offset>(21)
            for (s in 0..20) {
                val t = s.toFloat() / 20f
                val x = 12f + 76f * t
                val bow = sin(t * PI.toFloat()) * abs(slant) * 0.55f * dir
                val slope = (t - 0.5f) * slant * 0.45f
                pts.add(Offset(x, (baseY + bow + slope).coerceIn(4f, 96f)))
            }
            nc.addPolylineRibbon(path, pts, thickness, taperStart = 1.15f, taperEnd = 0.35f)
        }
    }

    private fun buildRefTwinkleStack(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val sparkleSize = (p["sparkleSize"] ?: 11f).coerceIn(5f, 20f)
        val spacing = (p["spacing"] ?: 18f).coerceIn(10f, 28f)
        val pinch = 0.22f

        val mainRx = sparkleSize * 1.35f
        val mainRy = sparkleSize * 1.9f
        val subRx = sparkleSize * 0.9f
        val subRy = sparkleSize * 1.3f

        addFourPointSparkle(nc, path, (50f - spacing * 0.8f).coerceIn(14f, 86f), 52f, mainRx, mainRy, pinch)
        addFourPointSparkle(nc, path, (50f + spacing * 0.85f).coerceIn(14f, 86f), 30f, subRx, subRy, pinch)
        addFourPointSparkle(nc, path, (50f + spacing * 0.65f).coerceIn(14f, 86f), 72f, subRx * 0.8f, subRy * 0.8f, pinch)
    }

    private fun buildRefBurstArrow(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val headLength = (p["headLength"] ?: 28f).coerceIn(15f, 38f)
        val shaftThickness = (p["shaftThickness"] ?: 7f).coerceIn(3f, 14f)

        val originX = 16f
        val originY = 82f
        val tipX = 84f
        val tipY = 18f
        // Main diagonal arrow shaft + arrowhead
        val dx = tipX - originX
        val dy = tipY - originY
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val ux = dx / len
        val uy = dy / len
        val nx = -uy
        val ny = ux
        val baseHeadX = tipX - ux * headLength
        val baseHeadY = tipY - uy * headLength
        val halfHead = headLength * 0.62f
        val halfShaft = shaftThickness * 0.5f

        val arrowPts = listOf(
            Offset(originX + nx * halfShaft, originY + ny * halfShaft),
            Offset(baseHeadX + nx * halfShaft, baseHeadY + ny * halfShaft),
            Offset(baseHeadX + nx * halfHead, baseHeadY + ny * halfHead),
            Offset(tipX, tipY),
            Offset(baseHeadX - nx * halfHead, baseHeadY - ny * halfHead),
            Offset(baseHeadX - nx * halfShaft, baseHeadY - ny * halfShaft),
            Offset(originX - nx * halfShaft, originY - ny * halfShaft)
        )
        nc.addPolygon(path, arrowPts, 0f)

        // Burst accent rays radiating around the arrowhead tip
        val burstAngles = listOf(-105f, -75f, -15f, 15f)
        for (deg in burstAngles) {
            val rad = degToRad(deg)
            val r0 = headLength * 0.35f + 4f
            val r1 = r0 + 14f
            nc.addLineSegmentRibbon(
                path,
                tipX + r0 * cos(rad),
                tipY + r0 * sin(rad),
                tipX + r1 * cos(rad),
                tipY + r1 * sin(rad),
                max(2f, shaftThickness * 0.42f),
                roundCaps = true
            )
        }
    }

    private fun buildRefMiniStickerFlower(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val petals = (p["petals"] ?: 7f).roundToInt().coerceIn(5, 12)
        val centerRadius = (p["centerRadius"] ?: p["holeRadius"] ?: 10f).coerceIn(4f, 18f)
        val petalLength = (p["petalLength"] ?: 27f).coerceIn(15f, 35f)

        val steps = petals * 12
        val baseR = (centerRadius + petalLength * 0.35f).coerceIn(12f, 26f)
        val ampR = min(petalLength * 0.6f, 47f - baseR).coerceAtLeast(6f)
        val pts = ArrayList<Offset>(steps)
        for (i in 0 until steps) {
            val a = (i.toFloat() / steps.toFloat()) * 2f * PI.toFloat() - PI.toFloat() / 2f
            val r = baseR + ampR * (0.5f + 0.5f * cos(petals * a))
            pts.add(Offset(50f + r * cos(a), 50f + r * sin(a)))
        }
        path.fillType = PathFillType.EvenOdd
        nc.addSmoothClosed(path, pts, 0.24f)
        nc.addCircle(path, 50f, 50f, min(centerRadius, baseR - 2f))
    }

    private fun buildRefStaggeredSquares(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cols = (p["columns"] ?: 5f).roundToInt().coerceIn(3, 8)
        val rows = (p["rows"] ?: 5f).roundToInt().coerceIn(3, 8)
        val cellSize = (p["cellSize"] ?: 7f).coerceIn(3f, 11f)

        val stepX = min(cellSize * 1.7f, 84f / max(1, cols).toFloat())
        val stepY = min(cellSize * 1.7f, 84f / max(1, rows).toFloat())
        val totalW = (cols - 1) * stepX + cellSize + stepX * 0.5f
        val totalH = (rows - 1) * stepY + cellSize
        val startX = 50f - totalW * 0.5f
        val startY = 50f - totalH * 0.5f

        path.fillType = PathFillType.EvenOdd
        for (r in 0 until rows) {
            val rowShift = if (r % 2 == 1) stepX * 0.5f else 0f
            for (c in 0 until cols) {
                val x = startX + c * stepX + rowShift
                val y = startY + r * stepY
                nc.addRect(path, x, y, cellSize, cellSize, 0.8f)
            }
        }
    }

    private fun buildRefDotSwatch(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cols = (p["columns"] ?: p["grid"] ?: 6f).roundToInt().coerceIn(3, 9)
        val rows = (p["rows"] ?: p["grid"] ?: 6f).roundToInt().coerceIn(3, 9)
        val dotRadius = (p["dotRadius"] ?: 4f).coerceIn(2f, 7f)

        path.fillType = PathFillType.EvenOdd
        nc.addRect(path, 4f, 4f, 92f, 92f, 10f)
        nc.addRect(path, 10f, 10f, 80f, 80f, 7f)

        val span = 64f
        val startX = 50f - span * 0.5f
        val startY = 50f - span * 0.5f
        val dx = if (cols > 1) span / (cols - 1).toFloat() else 0f
        val dy = if (rows > 1) span / (rows - 1).toFloat() else 0f
        val safeRad = min(dotRadius, min(dx, dy) * 0.44f).coerceAtLeast(1f)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                nc.addCircle(path, startX + c * dx, startY + r * dy, safeRad)
            }
        }
    }

    private fun buildRefAperture(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val blades = (p["blades"] ?: 6f).roundToInt().coerceIn(5, 10)
        val apertureHole = (p["innerRadius"] ?: p["apertureHole"] ?: 22f).coerceIn(10f, 35f)
        val outerR = 46f
        val gapRad = 0.08f
        val stepRad = (2f * PI.toFloat()) / blades.toFloat()

        path.fillType = PathFillType.EvenOdd
        for (i in 0 until blades) {
            val a0 = i * stepRad + gapRad
            val a1 = (i + 1) * stepRad - gapRad
            val aInner = a0 + stepRad * 0.55f
            val pts = ArrayList<Offset>(10)
            pts.add(Offset(50f + apertureHole * cos(a0), 50f + apertureHole * sin(a0)))
            pts.add(Offset(50f + outerR * cos(a0 + 0.12f), 50f + outerR * sin(a0 + 0.12f)))
            val arcSteps = 6
            for (s in 1..arcSteps) {
                val aa = (a0 + 0.12f) + ((a1 - a0 - 0.12f) * s.toFloat() / arcSteps.toFloat())
                pts.add(Offset(50f + outerR * cos(aa), 50f + outerR * sin(aa)))
            }
            pts.add(Offset(50f + apertureHole * cos(aInner), 50f + apertureHole * sin(aInner)))
            nc.addPolygon(path, pts, 1.5f)
        }
    }

    private fun buildRefPinSpark(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val armLength = (p["armLength"] ?: p["outerRadius"] ?: 34f).coerceIn(15f, 45f)
        val waistWidth = (p["waistWidth"] ?: p["coreRadius"] ?: 4f).coerceIn(1f, 12f)
        val rays = 8
        val total = rays * 2
        val outerPct = (armLength * 2.15f).coerceIn(30f, 98f)
        val corePct = min(waistWidth * 2.4f, outerPct * 0.55f)

        val ptsPx = ArrayList<Offset>(total)
        for (i in 0 until total) {
            val a = (i.toFloat() * PI.toFloat()) / rays.toFloat() - PI.toFloat() / 2f
            val rPct = if (i % 2 == 0) {
                val rayIdx = i / 2
                if (rayIdx % 2 == 0) outerPct else outerPct * 0.65f
            } else {
                corePct
            }
            ptsPx.add(nc.radialPt(rPct, a))
        }
        NormCanvas.roundPolygonPath(path, ptsPx, 0f, closed = true)
    }

    private fun buildRefRotor(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val arms = (p["arms"] ?: p["blades"] ?: 8f).roundToInt().coerceIn(5, 12)
        val armWidth = (p["armWidth"] ?: 6f).coerceIn(3f, 12f)
        val innerR = 10f
        val outerR = 45f
        val step = (2f * PI.toFloat()) / arms.toFloat()
        val widthRad = (armWidth / 45f).coerceIn(0.06f, step * 0.45f)
        val sweepRad = degToRad(42f)

        for (i in 0 until arms) {
            val a0 = i * step
            val a1 = a0 + widthRad
            val x0 = 50f + innerR * cos(a0)
            val y0 = 50f + innerR * sin(a0)
            val xTip = 50f + outerR * cos(a0 + sweepRad)
            val yTip = 50f + outerR * sin(a0 + sweepRad)
            val x1 = 50f + innerR * cos(a1)
            val y1 = 50f + innerR * sin(a1)
            val c1x = 50f + outerR * 0.72f * cos(a0 + sweepRad * 0.4f)
            val c1y = 50f + outerR * 0.72f * sin(a0 + sweepRad * 0.4f)
            val c2x = 50f + outerR * 0.64f * cos(a1 + sweepRad * 0.55f)
            val c2y = 50f + outerR * 0.64f * sin(a1 + sweepRad * 0.55f)

            nc.moveTo(path, x0, y0)
            nc.quadTo(path, c1x, c1y, xTip, yTip)
            nc.quadTo(path, c2x, c2y, x1, y1)
            path.close()
        }
        nc.addCircle(path, 50f, 50f, innerR + 1.5f)
    }

    private fun buildRefTurbine(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val blades = (p["blades"] ?: p["vanes"] ?: 5f).roundToInt().coerceIn(3, 9)
        val twistParam = (p["twist"] ?: 18f).coerceIn(8f, 30f)
        val hubRadius = 14f
        val outerR = 45f
        val stepRad = (2f * PI.toFloat()) / blades.toFloat()
        val twistRad = degToRad(twistParam * 2.2f)

        path.fillType = PathFillType.EvenOdd
        for (i in 0 until blades) {
            val a0 = i * stepRad
            val a1 = a0 + stepRad * 0.55f
            val x0 = 50f + (hubRadius + 2f) * cos(a0)
            val y0 = 50f + (hubRadius + 2f) * sin(a0)
            val x1 = 50f + outerR * cos(a0 + twistRad)
            val y1 = 50f + outerR * sin(a0 + twistRad)
            val x2 = 50f + outerR * cos(a1 + twistRad)
            val y2 = 50f + outerR * sin(a1 + twistRad)
            val x3 = 50f + (hubRadius + 2f) * cos(a1)
            val y3 = 50f + (hubRadius + 2f) * sin(a1)
            nc.addPolygon(path, listOf(Offset(x0, y0), Offset(x1, y1), Offset(x2, y2), Offset(x3, y3)), 1.5f)
        }
        nc.addCircle(path, 50f, 50f, hubRadius - 1f)
        nc.addCircle(path, 50f, 50f, max(2.5f, hubRadius * 0.42f))
    }

    private fun buildRefFluidSplat(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val lobes = (p["lobes"] ?: 9f).roundToInt().coerceIn(5, 14)
        val depth = (p["depth"] ?: p["splashDepth"] ?: 12f).coerceIn(5f, 22f)
        val seed = 23
        val total = lobes * 2
        val pts = ArrayList<Offset>(total)
        for (i in 0 until total) {
            val a = (i.toFloat() * PI.toFloat()) / lobes.toFloat()
            val rnd = NormCanvas.pseudoRandom(seed * 17 + i * 5)
            val r = if (i % 2 == 0) {
                26f + depth * (0.45f + 0.55f * rnd)
            } else {
                20f - depth * 0.3f * rnd
            }
            val safeR = r.coerceIn(10f, 46f)
            pts.add(Offset(50f + safeR * cos(a), 50f + safeR * sin(a)))
        }
        nc.addSmoothClosed(path, pts, 0.24f)
        nc.addCircle(path, 86f, 18f, 4f)
        nc.addCircle(path, 14f, 80f, 3.2f)
    }

    private fun buildRefWindmill(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val blades = (p["blades"] ?: 6f).roundToInt().coerceIn(4, 12)
        val innerRadius = (p["innerRadius"] ?: 12f).coerceIn(5f, 22f)
        val outerR = 45f
        val step = (2f * PI.toFloat()) / blades.toFloat()

        path.fillType = PathFillType.EvenOdd
        for (i in 0 until blades) {
            val a0 = i * step
            val aMid = a0 + step * 0.5f
            val aTip = a0 + step * 0.82f
            val pts = listOf(
                Offset(50f + innerRadius * cos(a0), 50f + innerRadius * sin(a0)),
                Offset(50f + outerR * cos(a0), 50f + outerR * sin(a0)),
                Offset(50f + outerR * 0.78f * cos(aTip), 50f + outerR * 0.78f * sin(aTip)),
                Offset(50f + innerRadius * cos(aMid), 50f + innerRadius * sin(aMid))
            )
            nc.addPolygon(path, pts, 0f)
        }
    }

    private fun buildRefSaturn(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val orbitTilt = (p["orbitTilt"] ?: -22f).coerceIn(-35f, 35f)
        val starSize = (p["starSize"] ?: 12f).coerceIn(8f, 20f)

        path.fillType = PathFillType.EvenOdd
        nc.addCircle(path, 50f, 50f, starSize)
        addFourPointSparkle(nc, path, 50f, 50f, starSize * 1.65f, starSize * 1.65f, 0.2f)
        nc.addEllipse(path, 50f, 50f, 44f, 14f, orbitTilt)
        nc.addEllipse(path, 50f, 50f, 36f, 9.5f, orbitTilt)
    }

    private fun buildRefCometRays(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val rays = (p["rays"] ?: 5f).roundToInt().coerceIn(3, 10)
        val rayLength = (p["rayLength"] ?: 32f).coerceIn(15f, 45f)
        val headX = 76f
        val headY = 24f
        addFourPointSparkle(nc, path, headX, headY, 13f, 13f, 0.22f)

        for (i in 0 until rays) {
            val frac = if (rays > 1) (i.toFloat() / (rays - 1).toFloat()) - 0.5f else 0f
            val deg = 135f + frac * 42f
            val rad = degToRad(deg)
            val len = rayLength * (1.25f - 0.35f * abs(frac))
            val x0 = headX + 12f * cos(rad)
            val y0 = headY + 12f * sin(rad)
            val x1 = x0 + len * cos(rad)
            val y1 = y0 + len * sin(rad)
            nc.addPolylineRibbon(
                path,
                listOf(Offset(x0, y0), Offset(x1, y1)),
                thickness = 3.6f,
                taperStart = 1.1f,
                taperEnd = 0.25f
            )
        }
    }

    private fun buildRefSpikySplat(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val points = (p["points"] ?: 17f).roundToInt().coerceIn(9, 30)
        val innerRadius = (p["innerRadius"] ?: 20f).coerceIn(10f, 32f)
        CreativeBadgesShapesEngine.generate(
            "explosion_burst",
            nc,
            mapOf(
                "points" to points.toFloat(),
                "outerRadius" to 96f,
                "innerRadius" to (innerRadius * 2.1f).coerceIn(18f, 75f),
                "irregularity" to 20f,
                "roundness" to 0f,
                "seed" to 13f
            ),
            path
        )
    }

    private fun buildRefConnectedDots(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val rows = (p["rows"] ?: 4f).roundToInt().coerceIn(2, 6)
        val columns = (p["columns"] ?: 4f).roundToInt().coerceIn(2, 6)
        val dotRadius = (p["dotRadius"] ?: 5f).coerceIn(3f, 8f)
        val span = 72f
        val x0 = 50f - span * 0.5f
        val y0 = 50f - span * 0.5f
        val dx = if (columns > 1) span / (columns - 1).toFloat() else 0f
        val dy = if (rows > 1) span / (rows - 1).toFloat() else 0f

        path.fillType = PathFillType.EvenOdd
        for (r in 0 until rows) {
            for (c in 0 until columns) {
                val x = x0 + c * dx
                val y = y0 + r * dy
                if (c < columns - 1 && (r + c) % 2 == 0) {
                    nc.addLineSegmentRibbon(path, x, y, x + dx, y, 2.4f, false)
                }
                if (r < rows - 1 && (r * 2 + c) % 2 == 1) {
                    nc.addLineSegmentRibbon(path, x, y, x, y + dy, 2.4f, false)
                }
                if (r < rows - 1 && c < columns - 1 && r == c) {
                    nc.addLineSegmentRibbon(path, x, y, x + dx, y + dy, 2.2f, false)
                }
            }
        }
        for (r in 0 until rows) {
            for (c in 0 until columns) {
                val x = x0 + c * dx
                val y = y0 + r * dy
                nc.addCircle(path, x, y, dotRadius)
                if ((r + c) % 2 == 0 && dotRadius > 3.5f) {
                    nc.addCircle(path, x, y, dotRadius * 0.45f)
                }
            }
        }
    }
}
