package com.zenith.studio.domain.rendering

import androidx.compose.ui.graphics.Path
import com.zenith.studio.data.models.Vec2
import kotlin.math.hypot
import kotlin.math.max

/**
 * Sampled point along a C1-continuous Catmull-Rom / Cubic Bezier spline with
 * arc-length parameterization, instantaneous tangent direction, and normalized velocity.
 */
data class SplineSamplePoint(
    val x: Float,
    val y: Float,
    val tangentX: Float,
    val tangentY: Float,
    val arcLength: Float,
    val totalArcLength: Float,
    val velocityPxPerStep: Float,
    val sampleIndex: Int
)

/**
 * Catmull-Rom Spline Interpolation, Arc-Length Parameterization, and Ramer-Douglas-Peucker
 * Path Simplification (`<350 LOC`).
 */
object FreehandSplineMath {

    fun stabilizeTouchPoint(
        rawPt: Vec2,
        existingPoints: List<Vec2>,
        smoothness: Float
    ): Vec2 {
        if (existingPoints.isEmpty()) return rawPt
        val last = existingPoints.last()
        val dist = hypot(rawPt.x - last.x, rawPt.y - last.y)
        if (dist < 1.1f) return last

        val s = smoothness.coerceIn(0f, 1f)
        if (s <= 0.04f) return rawPt

        val alpha = (1f - s * 0.68f).coerceIn(0.24f, 0.96f)
        val prev2 = if (existingPoints.size >= 2) existingPoints[existingPoints.size - 2] else last
        val predictedX = last.x * 0.76f + prev2.x * 0.24f
        val predictedY = last.y * 0.76f + prev2.y * 0.24f

        return Vec2(
            x = predictedX * (1f - alpha) + rawPt.x * alpha,
            y = predictedY * (1f - alpha) + rawPt.y * alpha
        )
    }

    fun predictSubFrameTip(points: List<Vec2>, smoothness: Float = 0.35f): List<Vec2> {
        if (points.size < 3) return points
        val p0 = points[points.size - 3]
        val p1 = points[points.size - 2]
        val p2 = points[points.size - 1]

        val v1x = p1.x - p0.x
        val v1y = p1.y - p0.y
        val v2x = p2.x - p1.x
        val v2y = p2.y - p1.y

        val speed = hypot(v2x, v2y)
        if (speed < 1.5f || speed > 180f) return points

        val damping = (0.38f - smoothness.coerceIn(0f, 1f) * 0.14f).coerceIn(0.18f, 0.42f)
        val ax = (v2x - v1x) * 0.15f
        val ay = (v2y - v1y) * 0.15f
        val predX = p2.x + (v2x + ax) * damping
        val predY = p2.y + (v2y + ay) * damping

        val out = ArrayList<Vec2>(points.size + 1)
        out.addAll(points)
        out.add(Vec2(predX, predY))
        return out
    }

    fun buildSmoothedPath(points: List<Vec2>, smoothness: Float): Path {
        val path = Path()
        if (points.isEmpty()) return path
        val filtered = if (smoothness > 0.06f && points.size > 3) {
            smoothPoints(points, smoothness.coerceIn(0f, 1f))
        } else {
            points
        }
        path.moveTo(filtered[0].x, filtered[0].y)
        if (filtered.size == 1) {
            path.lineTo(filtered[0].x + 0.1f, filtered[0].y + 0.1f)
            return path
        }
        if (filtered.size == 2) {
            val midX = (filtered[0].x + filtered[1].x) * 0.5f
            val midY = (filtered[0].y + filtered[1].y) * 0.5f
            path.quadraticTo(filtered[0].x, filtered[0].y, midX, midY)
            path.lineTo(filtered[1].x, filtered[1].y)
            return path
        }

        val tension = 1.0f
        for (i in 0 until filtered.size - 1) {
            val p0 = if (i == 0) filtered[0] else filtered[i - 1]
            val p1 = filtered[i]
            val p2 = filtered[i + 1]
            val p3 = if (i + 2 < filtered.size) filtered[i + 2] else p2

            val c1x = p1.x + (p2.x - p0.x) / (6f * tension)
            val c1y = p1.y + (p2.y - p0.y) / (6f * tension)
            val c2x = p2.x - (p3.x - p1.x) / (6f * tension)
            val c2y = p2.y - (p3.y - p1.y) / (6f * tension)

            path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
        }
        return path
    }

    fun evalCatmullRomPoint(p0: Vec2, p1: Vec2, p2: Vec2, p3: Vec2, t: Float): Vec2 {
        val t2 = t * t
        val t3 = t2 * t
        val x = 0.5f * (
            (2f * p1.x) +
                (-p0.x + p2.x) * t +
                (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 +
                (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3
            )
        val y = 0.5f * (
            (2f * p1.y) +
                (-p0.y + p2.y) * t +
                (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 +
                (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3
            )
        return Vec2(x, y)
    }

    fun sampleSplineByArcLength(
        points: List<Vec2>,
        brushRadius: Float,
        spacingFactor: Float,
        smoothness: Float = 0.35f
    ): List<SplineSamplePoint> {
        if (points.isEmpty()) return emptyList()
        val deltaS = max(1.0f, brushRadius.coerceAtLeast(1f) * spacingFactor.coerceIn(0.05f, 2.5f))

        val smoothed = if (smoothness > 0.06f && points.size > 3) {
            smoothPoints(points, smoothness.coerceIn(0f, 1f))
        } else {
            points
        }

        if (smoothed.size == 1) {
            return listOf(
                SplineSamplePoint(
                    x = smoothed[0].x, y = smoothed[0].y,
                    tangentX = 1f, tangentY = 0f,
                    arcLength = 0f, totalArcLength = 0f,
                    velocityPxPerStep = 0f, sampleIndex = 0
                )
            )
        }

        val densePts = ArrayList<Vec2>(smoothed.size * 6)
        val denseVelocities = FloatArray(smoothed.size * 16 + 8)
        var denseCount = 0

        fun appendDense(pt: Vec2, vel: Float) {
            densePts.add(pt)
            if (denseCount < denseVelocities.size) {
                denseVelocities[denseCount] = vel
            }
            denseCount++
        }

        appendDense(smoothed[0], hypot(smoothed[1].x - smoothed[0].x, smoothed[1].y - smoothed[0].y))

        for (i in 0 until smoothed.size - 1) {
            val p0 = if (i == 0) smoothed[0] else smoothed[i - 1]
            val p1 = smoothed[i]
            val p2 = smoothed[i + 1]
            val p3 = if (i + 2 < smoothed.size) smoothed[i + 2] else p2

            val chordDist = hypot(p2.x - p1.x, p2.y - p1.y)
            val steps = (chordDist / max(1.5f, deltaS * 0.45f)).toInt().coerceIn(2, 16)
            for (step in 1..steps) {
                val t = step.toFloat() / steps.toFloat()
                val pt = evalCatmullRomPoint(p0, p1, p2, p3, t)
                appendDense(pt, chordDist)
            }
        }

        val cumLengths = FloatArray(densePts.size)
        var totalLen = 0f
        for (i in 1 until densePts.size) {
            val seg = hypot(densePts[i].x - densePts[i - 1].x, densePts[i].y - densePts[i - 1].y)
            totalLen += seg
            cumLengths[i] = totalLen
        }

        if (totalLen < 0.5f) {
            return listOf(
                SplineSamplePoint(
                    x = smoothed[0].x, y = smoothed[0].y,
                    tangentX = 1f, tangentY = 0f,
                    arcLength = 0f, totalArcLength = 0f,
                    velocityPxPerStep = 0f, sampleIndex = 0
                )
            )
        }

        val estimatedSamples = (totalLen / deltaS).toInt().coerceIn(1, 2400) + 2
        val result = ArrayList<SplineSamplePoint>(estimatedSamples)
        var currentTargetS = 0f
        var cursorIdx = 0
        var sampleIdx = 0

        while (currentTargetS <= totalLen && sampleIdx < 2400) {
            while (cursorIdx < densePts.lastIndex - 1 && cumLengths[cursorIdx + 1] < currentTargetS) {
                cursorIdx++
            }
            val s0 = cumLengths[cursorIdx]
            val s1 = cumLengths[(cursorIdx + 1).coerceAtMost(densePts.lastIndex)]
            val span = (s1 - s0).coerceAtLeast(0.0001f)
            val frac = ((currentTargetS - s0) / span).coerceIn(0f, 1f)

            val a = densePts[cursorIdx]
            val b = densePts[(cursorIdx + 1).coerceAtMost(densePts.lastIndex)]
            val ix = a.x + (b.x - a.x) * frac
            val iy = a.y + (b.y - a.y) * frac

            val dx = b.x - a.x
            val dy = b.y - a.y
            val dMag = hypot(dx, dy).coerceAtLeast(0.0001f)
            val tx = dx / dMag
            val ty = dy / dMag

            val v0 = denseVelocities[cursorIdx.coerceAtMost(denseVelocities.lastIndex)]
            val v1 = denseVelocities[(cursorIdx + 1).coerceAtMost(denseVelocities.lastIndex)]
            val vel = v0 + (v1 - v0) * frac

            result.add(
                SplineSamplePoint(
                    x = ix, y = iy,
                    tangentX = tx, tangentY = ty,
                    arcLength = currentTargetS, totalArcLength = totalLen,
                    velocityPxPerStep = vel, sampleIndex = sampleIdx
                )
            )
            sampleIdx++
            currentTargetS += deltaS
        }

        return result
    }

    fun smoothPoints(points: List<Vec2>, smoothness: Float): List<Vec2> {
        if (points.size < 3) return points
        val passes = if (smoothness > 0.55f) 2 else 1
        var current = points
        val weight = (smoothness * 0.68f).coerceIn(0.1f, 0.72f)
        repeat(passes) {
            val out = ArrayList<Vec2>(current.size)
            out.add(current.first())
            var prevX = current.first().x
            var prevY = current.first().y
            for (i in 1 until current.size - 1) {
                val raw = current[i]
                val next = current[i + 1]
                val avgX = prevX * 0.3f + raw.x * 0.4f + next.x * 0.3f
                val avgY = prevY * 0.3f + raw.y * 0.4f + next.y * 0.3f
                val sx = raw.x * (1f - weight) + avgX * weight
                val sy = raw.y * (1f - weight) + avgY * weight
                out.add(Vec2(sx, sy))
                prevX = sx
                prevY = sy
            }
            out.add(current.last())
            current = out
        }
        return current
    }

    fun simplifyPointsRDP(points: List<Vec2>, epsilon: Float = 1.65f): List<Vec2> {
        if (points.size <= 3) return points
        val keepFlags = BooleanArray(points.size)
        keepFlags[0] = true
        keepFlags[points.lastIndex] = true

        val stack = ArrayDeque<IntRange>()
        stack.addLast(0..points.lastIndex)

        while (stack.isNotEmpty()) {
            val range = stack.removeLast()
            val startIdx = range.first
            val endIdx = range.last
            if (endIdx - startIdx <= 1) continue

            val startPt = points[startIdx]
            val endPt = points[endIdx]
            var maxDist = 0f
            var maxIndex = startIdx

            for (i in (startIdx + 1) until endIdx) {
                val dist = perpendicularDistance(points[i], startPt, endPt)
                if (dist > maxDist) {
                    maxDist = dist
                    maxIndex = i
                }
            }

            if (maxDist > epsilon) {
                keepFlags[maxIndex] = true
                stack.addLast(startIdx..maxIndex)
                stack.addLast(maxIndex..endIdx)
            }
        }

        val simplified = ArrayList<Vec2>(points.size / 2)
        for (i in points.indices) {
            if (keepFlags[i]) {
                simplified.add(points[i])
            }
        }
        return if (simplified.size >= 2) simplified else listOf(points.first(), points.last())
    }

    private fun perpendicularDistance(pt: Vec2, lineStart: Vec2, lineEnd: Vec2): Float {
        val dx = lineEnd.x - lineStart.x
        val dy = lineEnd.y - lineStart.y
        val mag = hypot(dx, dy)
        if (mag < 0.0001f) {
            return hypot(pt.x - lineStart.x, pt.y - lineStart.y)
        }
        val u = (((pt.x - lineStart.x) * dx) + ((pt.y - lineStart.y) * dy)) / (mag * mag)
        val clampedU = u.coerceIn(0f, 1f)
        val projX = lineStart.x + clampedU * dx
        val projY = lineStart.y + clampedU * dy
        return hypot(pt.x - projX, pt.y - projY)
    }
}
