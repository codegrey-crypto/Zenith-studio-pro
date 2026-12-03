package com.zenith.studio.domain.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.zenith.studio.data.models.Vec2
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Variable-Width Velocity Ribbon, Calligraphy Nib, Stochastic Polar Dispersion, and
 * Arc-Length Pattern Stamping Renderers (`<320 LOC`).
 */
object FreehandRibbonAndDispersionRenderer {

    fun DrawScope.drawVelocityTaperedStroke(
        pts: List<Vec2>,
        baseWidth: Float,
        color: Color,
        smoothness: Float,
        enableEndTaper: Boolean = true
    ) {
        val radius = (baseWidth * 0.5f).coerceAtLeast(1f)
        if (pts.size == 1) {
            drawCircle(color = color, radius = radius, center = Offset(pts[0].x, pts[0].y))
            return
        }

        val samples = FreehandSplineMath.sampleSplineByArcLength(
            points = pts,
            brushRadius = radius,
            spacingFactor = 0.14f,
            smoothness = smoothness
        )

        if (samples.size < 2) {
            drawCircle(color = color, radius = radius, center = Offset(pts[0].x, pts[0].y))
            return
        }

        val n = samples.size
        val leftX = FloatArray(n)
        val leftY = FloatArray(n)
        val rightX = FloatArray(n)
        val rightY = FloatArray(n)
        val radii = FloatArray(n)

        val totalLen = samples.last().totalArcLength.coerceAtLeast(1f)
        val taperDistance = min(baseWidth * 3.2f, totalLen * 0.28f).coerceAtLeast(2f)
        var smoothedRadius = radius

        for (i in 0 until n) {
            val s = samples[i]
            val velFactor = 0.66f + 0.38f * exp(-s.velocityPxPerStep * 0.022f)

            val startT = (s.arcLength / taperDistance).coerceIn(0f, 1f)
            val startHermite = 0.28f + 0.72f * (startT * startT * (3f - 2f * startT))

            val endHermite = if (enableEndTaper) {
                val distFromEnd = (totalLen - s.arcLength).coerceAtLeast(0f)
                val endT = (distFromEnd / taperDistance).coerceIn(0f, 1f)
                0.24f + 0.76f * (endT * endT * (3f - 2f * endT))
            } else {
                1f
            }

            val taper = min(startHermite, endHermite)
            val targetR = (radius * velFactor * taper).coerceAtLeast(0.75f)
            smoothedRadius = if (i == 0) targetR else (smoothedRadius * 0.55f + targetR * 0.45f)
            radii[i] = smoothedRadius

            val nx = -s.tangentY
            val ny = s.tangentX
            leftX[i] = s.x + nx * smoothedRadius
            leftY[i] = s.y + ny * smoothedRadius
            rightX[i] = s.x - nx * smoothedRadius
            rightY[i] = s.y - ny * smoothedRadius
        }

        val ribbonPath = Path().apply {
            moveTo(leftX[0], leftY[0])
            for (i in 1 until n) {
                val midX = (leftX[i - 1] + leftX[i]) * 0.5f
                val midY = (leftY[i - 1] + leftY[i]) * 0.5f
                quadraticTo(leftX[i - 1], leftY[i - 1], midX, midY)
            }
            lineTo(leftX[n - 1], leftY[n - 1])
            lineTo(rightX[n - 1], rightY[n - 1])
            for (i in n - 2 downTo 0) {
                val midX = (rightX[i + 1] + rightX[i]) * 0.5f
                val midY = (rightY[i + 1] + rightY[i]) * 0.5f
                quadraticTo(rightX[i + 1], rightY[i + 1], midX, midY)
            }
            close()
        }

        drawPath(path = ribbonPath, color = color)
        drawCircle(color = color, radius = radii[0], center = Offset(samples[0].x, samples[0].y))
        drawCircle(color = color, radius = radii[n - 1], center = Offset(samples[n - 1].x, samples[n - 1].y))
    }

    fun DrawScope.drawStochasticPolarDispersion(
        pts: List<Vec2>,
        w: Float,
        color: Color,
        isHeavyDispersion: Boolean,
        smoothness: Float
    ) {
        val brushRadius = (w * 0.5f).coerceAtLeast(2f)
        val spacingFactor = if (isHeavyDispersion) 0.22f else 0.16f
        val samples = FreehandSplineMath.sampleSplineByArcLength(
            points = pts,
            brushRadius = brushRadius,
            spacingFactor = spacingFactor,
            smoothness = smoothness
        )

        val scatterRadius = if (isHeavyDispersion) brushRadius * 1.85f else brushRadius * 0.92f
        val particlesPerStep = if (isHeavyDispersion) 5 else 3
        val baseDotRadius = (if (isHeavyDispersion) brushRadius * 0.22f else brushRadius * 0.15f).coerceAtLeast(1.1f)

        for (s in samples) {
            val stepSeedBase = s.sampleIndex * 7919 + (s.x * 17f).toInt() * 31 + (s.y * 13f).toInt() * 19
            for (p in 0 until particlesPerStep) {
                val hash1 = deterministicHash01(stepSeedBase + p * 1013)
                val hash2 = deterministicHash01(stepSeedBase + p * 2749 + 617)
                val hash3 = deterministicHash01(stepSeedBase + p * 4211 + 1291)

                val theta = hash1 * (Math.PI.toFloat() * 2f)
                val normalizedR = sqrt(hash2) * (0.35f + 0.65f * hash3)
                val r = normalizedR * scatterRadius

                val px = s.x + cos(theta) * r
                val py = s.y + sin(theta) * r

                val radialFalloff = exp(-normalizedR * normalizedR * 1.45f)
                val particleAlpha = (color.alpha * radialFalloff * (0.45f + 0.55f * hash3)).coerceIn(0.03f, 0.92f)
                val particleRadius = (baseDotRadius * (0.45f + 0.85f * (1f - normalizedR * 0.45f))).coerceAtLeast(0.9f)

                drawCircle(
                    color = color.copy(alpha = particleAlpha),
                    radius = particleRadius,
                    center = Offset(px, py)
                )
            }
        }
    }

    fun DrawScope.drawCalligraphyRibbon(
        pts: List<Vec2>,
        w: Float,
        color: Color,
        smoothness: Float
    ) {
        val radius = (w * 0.5f).coerceAtLeast(1.5f)
        val samples = FreehandSplineMath.sampleSplineByArcLength(
            points = pts,
            brushRadius = radius,
            spacingFactor = 0.12f,
            smoothness = smoothness
        )
        val angleRad = Math.toRadians(35.0)
        val dx = (cos(angleRad) * radius).toFloat()
        val dy = (sin(angleRad) * radius).toFloat()

        if (samples.size < 2) {
            if (samples.isNotEmpty()) {
                val s = samples[0]
                drawLine(
                    color = color,
                    start = Offset(s.x - dx, s.y - dy),
                    end = Offset(s.x + dx, s.y + dy),
                    strokeWidth = (w * 0.22f).coerceAtLeast(2f),
                    cap = StrokeCap.Round
                )
            }
            return
        }

        val ribbon = Path().apply {
            moveTo(samples[0].x - dx, samples[0].y - dy)
            for (i in 1 until samples.size) {
                lineTo(samples[i].x - dx, samples[i].y - dy)
            }
            for (i in samples.size - 1 downTo 0) {
                lineTo(samples[i].x + dx, samples[i].y + dy)
            }
            close()
        }
        drawPath(ribbon, color)
    }

    fun DrawScope.drawArcLengthStampedStroke(
        pts: List<Vec2>,
        w: Float,
        color: Color,
        stamp: String,
        smoothness: Float
    ) {
        val brushRadius = (w * 0.5f).coerceAtLeast(3f)
        val spacingFactor = when (stamp) {
            "CHAIN", "STITCH" -> 1.35f
            "CONFETTI", "LEAF", "STAR" -> 1.45f
            else -> 1.15f
        }
        val samples = FreehandSplineMath.sampleSplineByArcLength(
            points = pts,
            brushRadius = brushRadius,
            spacingFactor = spacingFactor,
            smoothness = smoothness
        )
        val r = (w * 0.45f).coerceAtLeast(3f)

        for (s in samples) {
            val c = Offset(s.x, s.y)
            val tangentAngleDeg = Math.toDegrees(atan2(s.tangentY.toDouble(), s.tangentX.toDouble())).toFloat()
            when (stamp) {
                "CHAIN", "BUBBLE" -> {
                    drawCircle(
                        color = color,
                        radius = r,
                        center = c,
                        style = Stroke(width = (r * 0.35f).coerceAtLeast(1.8f))
                    )
                }
                "STITCH" -> {
                    withTransform({ rotate(degrees = tangentAngleDeg, pivot = c) }) {
                        drawLine(
                            color = color,
                            start = Offset(c.x - r * 0.65f, c.y),
                            end = Offset(c.x + r * 0.65f, c.y),
                            strokeWidth = (r * 0.36f).coerceAtLeast(2f),
                            cap = StrokeCap.Round
                        )
                    }
                }
                "CONFETTI", "LEAF" -> {
                    val seed = s.sampleIndex * 997 + (s.x * 11f).toInt()
                    val rotJitter = deterministicHash01(seed) * 360f
                    val ox = (deterministicHash01(seed + 101) - 0.5f) * r * 1.1f
                    val oy = (deterministicHash01(seed + 307) - 0.5f) * r * 1.1f
                    val stampCenter = Offset(c.x + ox, c.y + oy)
                    withTransform({ rotate(degrees = rotJitter, pivot = stampCenter) }) {
                        drawRect(
                            color = color,
                            topLeft = Offset(stampCenter.x - r * 0.5f, stampCenter.y - r * 0.3f),
                            size = Size(r, r * 0.6f)
                        )
                    }
                }
                else -> {
                    drawCircle(color = color, radius = r * 0.75f, center = c)
                }
            }
        }
    }

    fun deterministicHash01(seed: Int): Float {
        var x = seed
        x = ((x ushr 16) xor x) * 0x45d9f3b
        x = ((x ushr 16) xor x) * 0x45d9f3b
        x = (x ushr 16) xor x
        return ((x and 0x7FFFFFFF).toFloat() / Int.MAX_VALUE.toFloat()).coerceIn(0f, 1f)
    }
}
