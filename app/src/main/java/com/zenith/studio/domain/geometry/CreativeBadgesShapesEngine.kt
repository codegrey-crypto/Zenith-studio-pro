package com.zenith.studio.domain.geometry

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import com.zenith.studio.domain.geometry.NormCanvas.Companion.degToRad
import com.zenith.studio.domain.geometry.NormCanvas.Companion.pseudoRandom
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 31 Creative & Badges procedural vector generators with 100% schema-key parity,
 * aspect-ratio-safe radial coordinate mapping, and universal vertex filleting via
 * [NormCanvas.roundPolygonPath].
 */
object CreativeBadgesShapesEngine {

    fun generate(shapeId: String, nc: NormCanvas, p: Map<String, Float>, path: Path): Boolean {
        when (shapeId) {
            "wavy_seal" -> buildWavySeal(nc, p, path)
            "scalloped_badge" -> buildScallopedBadge(nc, p, path)
            "burst_sticker" -> buildBurstSticker(nc, p, path)
            "starburst" -> buildStarburst(nc, p, path)
            "explosion_burst" -> buildExplosionBurst(nc, p, path)
            "liquid_blob" -> buildLiquidBlob(nc, p, path)
            "asymmetric_blob" -> buildAsymmetricBlob(nc, p, path)
            "organic_frame" -> buildOrganicFrame(nc, p, path)
            "organic_four_lobe" -> buildOrganicFourLobe(nc, p, path)
            "radial_organic" -> buildRadialOrganic(nc, p, path)
            "abstract_swirl" -> buildAbstractSwirl(nc, p, path)
            "directional_swirl" -> buildDirectionalSwirl(nc, p, path)
            "abstract_flower" -> buildAbstractFlower(nc, p, path)
            "flower_sticker" -> buildFlowerSticker(nc, p, path)
            "rounded_sticker" -> buildRoundedSticker(nc, p, path)
            "decorative_label" -> buildDecorativeLabel(nc, p, path)
            "arch_portal" -> buildArchPortal(nc, p, path)
            "double_arch" -> buildDoubleArch(nc, p, path)
            "editorial_window" -> buildEditorialWindow(nc, p, path)
            "geometric_frame" -> buildGeometricFrame(nc, p, path)
            "teardrop_pin" -> buildTeardropPin(nc, p, path)
            "shard" -> buildShard(nc, p, path)
            "asterisk" -> buildAsterisk(nc, p, path)
            "sparkle_four" -> buildSparkleFour(nc, p, path)
            "interlocking_mark" -> buildInterlockingMark(nc, p, path)
            "geometric_arrow" -> buildGeometricArrow(nc, p, path)
            "pattern_tile" -> buildPatternTile(nc, p, path)
            "halftone_field" -> buildHalftoneField(nc, p, path)
            "dot_matrix" -> buildDotMatrix(nc, p, path)
            "motion_streaks" -> buildMotionStreaks(nc, p, path)
            "radial_sunburst" -> buildRadialSunburst(nc, p, path)
            else -> return false
        }
        return true
    }

    private fun buildWavySeal(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val lobes = (p["lobes"] ?: p["waves"] ?: 14f).roundToInt().coerceIn(4, 36)
        val waveDepth = (p["waveDepth"] ?: 7f).coerceIn(1f, 18f)
        val innerRingRatio = (p["innerRingRatio"] ?: 0f).coerceIn(0f, 75f)
        val rotRad = degToRad(p["rotation"] ?: 0f)

        val ampPct = waveDepth * 1.15f
        val basePct = (98f - ampPct).coerceAtLeast(35f)
        val steps = lobes * 8
        val ptsPx = ArrayList<Offset>(steps)
        for (i in 0 until steps) {
            val a = (i.toFloat() / steps.toFloat()) * 2f * PI.toFloat()
            val rPct = basePct + ampPct * sin(lobes * a)
            ptsPx.add(nc.radialPt(rPct, a + rotRad))
        }
        addSmoothClosedPx(path, ptsPx, 0.2f)
        if (innerRingRatio > 1f) {
            path.fillType = PathFillType.EvenOdd
            val innerR = ((basePct - ampPct) * (innerRingRatio / 100f)).coerceIn(5f, basePct - ampPct - 4f)
            nc.addCirclePx(path, nc.cxPx, nc.cyPx, (innerR / 100f) * nc.halfMinPx)
        }
    }

    private fun buildScallopedBadge(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val scallops = (p["scallops"] ?: 16f).roundToInt().coerceIn(6, 32)
        val amplitude = (p["amplitude"] ?: p["scallopDepth"] ?: 8f).coerceIn(1f, 20f)
        val roundness = (p["cornerRadius"] ?: 6f).coerceIn(0f, 20f)
        val innerRingRatio = (p["innerRingRatio"] ?: 0f).coerceIn(0f, 75f)

        val outerPct = 98f
        val innerPct = (outerPct - amplitude * 1.8f).coerceIn(28f, outerPct - 2f)
        val total = scallops * 2
        val ptsPx = ArrayList<Offset>(total)
        for (i in 0 until total) {
            val a = (i.toFloat() * PI.toFloat()) / scallops.toFloat() - PI.toFloat() / 2f
            val rPct = if (i % 2 == 0) outerPct else innerPct
            ptsPx.add(nc.radialPt(rPct, a))
        }
        val radiusPx = (roundness / 100f) * nc.halfMinPx * 1.5f
        NormCanvas.roundPolygonPath(path, ptsPx, radiusPx, closed = true)
        if (innerRingRatio > 1f) {
            path.fillType = PathFillType.EvenOdd
            val holePct = (innerPct * (innerRingRatio / 100f)).coerceIn(5f, innerPct - 4f)
            nc.addCirclePx(path, nc.cxPx, nc.cyPx, (holePct / 100f) * nc.halfMinPx)
        }
    }

    private fun buildBurstSticker(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val points = (p["points"] ?: 14f).roundToInt().coerceIn(5, 36)
        val outerPct = (p["outerRadius"] ?: 100f).coerceIn(20f, 100f)
        val rawInnerPct = (p["innerRadius"] ?: 72f).coerceIn(5f, 95f)
        val innerPct = min(rawInnerPct, outerPct * 0.95f)
        val roundness = (p["roundness"] ?: 3f).coerceIn(0f, 25f)

        val total = points * 2
        val ptsPx = ArrayList<Offset>(total)
        for (i in 0 until total) {
            val a = (i.toFloat() * PI.toFloat()) / points.toFloat() - PI.toFloat() / 2f
            val rPct = if (i % 2 == 0) outerPct else innerPct
            ptsPx.add(nc.radialPt(rPct, a))
        }
        val radiusPx = (roundness / 100f) * nc.halfMinPx * 1.4f
        NormCanvas.roundPolygonPath(path, ptsPx, radiusPx, closed = true)
    }

    private fun buildStarburst(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val points = (p["points"] ?: p["rays"] ?: 8f).roundToInt().coerceIn(4, 36)
        val outerPct = (p["outerRadius"] ?: 100f).coerceIn(20f, 100f)
        val rawInnerPct = (p["innerRadius"] ?: 44f).coerceIn(5f, 95f)
        val innerPct = min(rawInnerPct, outerPct * 0.95f)
        val roundness = (p["cornerRadius"] ?: 0f).coerceIn(0f, 25f)

        val total = points * 2
        val ptsPx = ArrayList<Offset>(total)
        for (i in 0 until total) {
            val a = (i.toFloat() * PI.toFloat()) / points.toFloat() - PI.toFloat() / 2f
            val rPct = if (i % 2 == 0) outerPct else innerPct
            ptsPx.add(nc.radialPt(rPct, a))
        }
        val radiusPx = (roundness / 100f) * nc.halfMinPx * 1.4f
        NormCanvas.roundPolygonPath(path, ptsPx, radiusPx, closed = true)
    }

    private fun buildExplosionBurst(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val points = (p["points"] ?: p["rays"] ?: 13f).roundToInt().coerceIn(5, 30)
        val outerPct = (p["outerRadius"] ?: 100f).coerceIn(20f, 100f)
        val rawInnerPct = (p["innerRadius"] ?: 38f).coerceIn(5f, 95f)
        val innerPct = min(rawInnerPct, outerPct * 0.95f)
        val irregularity = (p["irregularity"] ?: p["randomness"] ?: 18f).coerceIn(0f, 35f)
        val roundness = (p["roundness"] ?: 0f).coerceIn(0f, 25f)
        val seed = (p["seed"] ?: 7f).roundToInt()

        val total = points * 2
        val ptsPx = ArrayList<Offset>(total)
        for (i in 0 until total) {
            val baseAngle = (i.toFloat() * PI.toFloat()) / points.toFloat() - PI.toFloat() / 2f
            val jitterFactor = irregularity / 35f
            val aJitter = (pseudoRandom(seed * 31 + i) - 0.5f) * 0.24f * jitterFactor
            val a = baseAngle + aJitter
            val isOuter = i % 2 == 0
            val rDelta = (pseudoRandom(seed * 17 + i * 3) - 0.45f) * irregularity * 1.25f
            val rPct = if (isOuter) {
                (outerPct + rDelta * 0.65f).coerceIn(max(12f, innerPct + 4f), 100f)
            } else {
                (innerPct + rDelta * 0.4f).coerceIn(5f, outerPct * 0.95f)
            }
            ptsPx.add(nc.radialPt(rPct, a))
        }
        val radiusPx = (roundness / 100f) * nc.halfMinPx * 1.4f
        NormCanvas.roundPolygonPath(path, ptsPx, radiusPx, closed = true)
    }

    private fun buildLiquidBlob(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val lobes = (p["complexity"] ?: p["points"] ?: 6f).roundToInt().coerceIn(3, 12)
        val irregularity = (p["irregularity"] ?: 8f).coerceIn(0f, 20f)
        val seed = (p["seed"] ?: 12f).roundToInt()
        val smoothness = (p["smoothness"] ?: 7f).coerceIn(1f, 10f)
        val tension = 0.08f + (smoothness / 10f) * 0.24f
        val basePct = 76f
        val ptsPx = ArrayList<Offset>(lobes)
        for (i in 0 until lobes) {
            val a = (i.toFloat() / lobes.toFloat()) * 2f * PI.toFloat()
            val offset = (pseudoRandom(seed * 19 + i * 7) - 0.5f) * 2.2f * irregularity
            val rPct = (basePct + offset).coerceIn(24f, 98f)
            ptsPx.add(nc.radialPt(rPct, a))
        }
        addSmoothClosedPx(path, ptsPx, tension)
    }

    private fun buildAsymmetricBlob(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val count = (p["complexity"] ?: 5f).roundToInt().coerceIn(3, 12)
        val seed = (p["seed"] ?: 21f).roundToInt()
        val rawSX = p["stretchX"] ?: 100f
        val rawSY = p["stretchY"] ?: 100f
        val stretchX = if (rawSX <= 2.5f) rawSX.coerceIn(0.5f, 1.3f) else (rawSX / 100f).coerceIn(0.5f, 1.3f)
        val stretchY = if (rawSY <= 2.5f) rawSY.coerceIn(0.5f, 1.3f) else (rawSY / 100f).coerceIn(0.5f, 1.3f)

        val ptsPx = ArrayList<Offset>(count)
        for (i in 0 until count) {
            val a = (i.toFloat() / count.toFloat()) * 2f * PI.toFloat()
            val n = (pseudoRandom(seed * 23 + i * 5) - 0.45f) * 24f
            val rxPx = ((66f + n) / 100f) * nc.halfMinPx * stretchX
            val ryPx = ((66f - n * 0.6f) / 100f) * nc.halfMinPx * stretchY
            val x = (nc.cxPx + rxPx * cos(a)).coerceIn(nc.l + 1f, nc.l + nc.w - 1f)
            val y = (nc.cyPx + ryPx * sin(a)).coerceIn(nc.t + 1f, nc.t + nc.h - 1f)
            ptsPx.add(Offset(x, y))
        }
        addSmoothClosedPx(path, ptsPx, 0.25f)
    }

    private fun buildOrganicFrame(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val count = (p["complexity"] ?: 7f).roundToInt().coerceIn(3, 12)
        val seed = (p["seed"] ?: 10f).roundToInt()
        val inset = (p["inset"] ?: p["ringThickness"] ?: 10f).coerceIn(3f, 20f)
        val smoothness = (p["smoothness"] ?: 7f).coerceIn(1f, 10f)
        val tension = 0.08f + (smoothness / 10f) * 0.22f

        val outerPts = ArrayList<Offset>(count)
        val innerPts = ArrayList<Offset>(count)
        for (i in 0 until count) {
            val a = (i.toFloat() / count.toFloat()) * 2f * PI.toFloat()
            val delta = (pseudoRandom(seed * 13 + i * 9) - 0.5f) * 20f
            val rOut = (84f + delta).coerceIn(45f, 98f)
            val rIn = max(14f, rOut - inset * 2.2f)
            outerPts.add(nc.radialPt(rOut, a))
            innerPts.add(nc.radialPt(rIn, a))
        }
        path.fillType = PathFillType.EvenOdd
        addSmoothClosedPx(path, outerPts, tension)
        addSmoothClosedPx(path, innerPts, tension)
    }

    private fun buildOrganicFourLobe(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val lobeSize = (p["lobeSize"] ?: 36f).coerceIn(15f, 45f)
        val waistDepth = (p["waistDepth"] ?: p["lobeDepth"] ?: 15f).coerceIn(0f, 30f)
        val rotRad = degToRad((p["rotation"] ?: 0f) + 45f)

        val outerPct = (lobeSize * 2.15f).coerceIn(30f, 98f)
        val ampPct = min(waistDepth * 1.2f, outerPct * 0.46f)
        val basePct = outerPct - ampPct
        val steps = 64
        val ptsPx = ArrayList<Offset>(steps)
        for (i in 0 until steps) {
            val a = (i.toFloat() / steps.toFloat()) * 2f * PI.toFloat()
            val rPct = (basePct + ampPct * cos(4f * (a - rotRad))).coerceAtLeast(8f)
            ptsPx.add(nc.radialPt(rPct, a))
        }
        addSmoothClosedPx(path, ptsPx, 0.2f)
    }

    private fun buildRadialOrganic(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val lobes = (p["lobes"] ?: p["petals"] ?: 5f).roundToInt().coerceIn(3, 12)
        val lobeDepth = (p["lobeDepth"] ?: 12f).coerceIn(2f, 20f)
        val centerRadius = (p["centerRadius"] ?: 27f).coerceIn(10f, 35f)

        val innerPct = (centerRadius * 1.9f).coerceIn(18f, 70f)
        val outerPct = (innerPct + lobeDepth * 2.1f).coerceIn(innerPct + 6f, 98f)
        val ptsPx = ArrayList<Offset>(lobes * 2)
        for (i in 0 until lobes * 2) {
            val a = (i.toFloat() * PI.toFloat()) / lobes.toFloat() - PI.toFloat() / 2f
            val rPct = if (i % 2 == 0) outerPct else innerPct
            ptsPx.add(nc.radialPt(rPct, a))
        }
        addSmoothClosedPx(path, ptsPx, 0.28f)
    }

    private fun buildAbstractSwirl(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val turns = (p["turns"] ?: 2f).coerceIn(1f, 5f)
        val spacing = (p["spacing"] ?: 10f).coerceIn(3f, 18f)
        val thickness = (p["thickness"] ?: 5f).coerceIn(1f, 12f)
        val rotRad = degToRad(p["rotation"] ?: 0f)

        val arms = 3
        val innerR = 6f
        val outerR = (14f + spacing * 1.85f).coerceIn(18f, 46f)
        val twistRad = turns * PI.toFloat() * 0.9f
        nc.addCircle(path, 50f, 50f, innerR + 1.5f)
        for (i in 0 until arms) {
            val a0 = rotRad + (i.toFloat() * 2f * PI.toFloat()) / arms.toFloat()
            val steps = (turns * 16f).roundToInt().coerceIn(18, 72)
            val armPts = ArrayList<Offset>(steps + 1)
            for (s in 0..steps) {
                val frac = s.toFloat() / steps.toFloat()
                val r = innerR + (outerR - innerR) * frac
                val ang = a0 + twistRad * frac * frac
                armPts.add(Offset(50f + nc.isoX(r) * cos(ang), 50f + nc.isoY(r) * sin(ang)))
            }
            nc.addPolylineRibbon(path, armPts, thickness, taperStart = 1.05f, taperEnd = 0.45f)
        }
    }

    private fun buildDirectionalSwirl(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val turns = (p["turns"] ?: 3f).coerceIn(1f, 6f)
        val spacing = (p["spacing"] ?: 10f).coerceIn(3f, 18f)
        val directionIdx = (p["direction"] ?: 0f).roundToInt() // 0=CW, 1=CCW
        val thickness = (p["thickness"] ?: 4f).coerceIn(1f, 10f)

        val dirSign = if (directionIdx == 1) -1f else 1f
        val steps = (turns * 28f).roundToInt().coerceIn(32, 180)
        val startR = 5f
        val maxR = (startR + spacing * 2.25f).coerceIn(18f, 46f)
        val pts = ArrayList<Offset>(steps + 1)
        for (i in 0..steps) {
            val frac = i.toFloat() / steps.toFloat()
            val theta = dirSign * frac * turns * 2f * PI.toFloat() - PI.toFloat() / 2f
            val r = startR + (maxR - startR) * frac
            pts.add(Offset(50f + nc.isoX(r) * cos(theta), 50f + nc.isoY(r) * sin(theta)))
        }
        nc.addPolylineRibbon(path, pts, thickness, taperStart = 0.55f, taperEnd = 1.15f, roundCaps = true)
    }

    private fun buildAbstractFlower(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val petals = (p["petals"] ?: 6f).roundToInt().coerceIn(3, 14)
        val petalLenPct = (p["petalLength"] ?: 32f).coerceIn(10f, 40f) * 2.4f
        val petalWidth = (p["petalWidth"] ?: 50f).coerceIn(10f, 80f)
        val rotRad = degToRad(p["rotation"] ?: 0f)

        val lenPx = (petalLenPct / 100f) * nc.halfMinPx
        val widthPx = (petalWidth / 100f) * lenPx * 0.52f
        for (i in 0 until petals) {
            val a = rotRad + (i.toFloat() * 2f * PI.toFloat()) / petals.toFloat() - PI.toFloat() / 2f
            val perp = a + PI.toFloat() / 2f
            val tipX = nc.cxPx + lenPx * cos(a)
            val tipY = nc.cyPx + lenPx * sin(a)
            val ctrlDist = lenPx * 0.62f
            val c1x = nc.cxPx + ctrlDist * cos(a) + widthPx * cos(perp)
            val c1y = nc.cyPx + ctrlDist * sin(a) + widthPx * sin(perp)
            val c2x = nc.cxPx + ctrlDist * cos(a) - widthPx * cos(perp)
            val c2y = nc.cyPx + ctrlDist * sin(a) - widthPx * sin(perp)

            path.moveTo(nc.cxPx, nc.cyPx)
            path.quadraticTo(c1x, c1y, tipX, tipY)
            path.quadraticTo(c2x, c2y, nc.cxPx, nc.cyPx)
            path.close()
        }
    }

    private fun buildFlowerSticker(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val petals = (p["petals"] ?: 8f).roundToInt().coerceIn(4, 16)
        val petalWidth = (p["petalWidth"] ?: 55f).coerceIn(10f, 80f)
        val petalLength = (p["petalLength"] ?: 40f).coerceIn(10f, 45f)
        val centerRadius = (p["centerRadius"] ?: 0f).coerceIn(0f, 20f)

        val outerPct = (petalLength * 2.15f).coerceIn(26f, 98f)
        val valleyRatio = (0.32f + (petalWidth / 80f) * 0.50f).coerceIn(0.32f, 0.85f)
        val innerPct = outerPct * valleyRatio
        val steps = petals * 12
        val ptsPx = ArrayList<Offset>(steps)
        for (i in 0 until steps) {
            val a = (i.toFloat() / steps.toFloat()) * 2f * PI.toFloat() - PI.toFloat() / 2f
            val wave = 0.5f + 0.5f * cos(petals * a)
            val rPct = innerPct + (outerPct - innerPct) * wave
            ptsPx.add(nc.radialPt(rPct, a))
        }
        addSmoothClosedPx(path, ptsPx, 0.22f)
        if (centerRadius > 0.5f) {
            path.fillType = PathFillType.EvenOdd
            val holePct = min(centerRadius * 2.1f, innerPct - 4f).coerceAtLeast(3f)
            nc.addCirclePx(path, nc.cxPx, nc.cyPx, (holePct / 100f) * nc.halfMinPx)
        }
    }

    private fun buildRoundedSticker(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cornerRadius = (p["cornerRadius"] ?: 14f).coerceIn(0f, 20f)
        val edgeVariation = (p["edgeVariation"] ?: 5f).coerceIn(0f, 15f)
        val rotRad = degToRad(p["rotation"] ?: 0f)

        val half = 42f
        val rNorm = (cornerRadius / 20f) * 20f
        // Build rounded squircle / sticker outline with optional organic edge variation & rotation
        val segsPerSide = 8
        val rawPts = ArrayList<Offset>(segsPerSide * 4)
        for (s in 0 until segsPerSide) {
            val t = s.toFloat() / segsPerSide.toFloat()
            val x = -half + t * half * 2f
            val y = -half - sin(t * PI.toFloat()) * edgeVariation * 0.55f
            rawPts.add(Offset(x, y))
        }
        for (s in 0 until segsPerSide) {
            val t = s.toFloat() / segsPerSide.toFloat()
            val x = half + sin(t * PI.toFloat()) * edgeVariation * 0.55f
            val y = -half + t * half * 2f
            rawPts.add(Offset(x, y))
        }
        for (s in 0 until segsPerSide) {
            val t = s.toFloat() / segsPerSide.toFloat()
            val x = half - t * half * 2f
            val y = half + sin(t * PI.toFloat()) * edgeVariation * 0.55f
            rawPts.add(Offset(x, y))
        }
        for (s in 0 until segsPerSide) {
            val t = s.toFloat() / segsPerSide.toFloat()
            val x = -half - sin(t * PI.toFloat()) * edgeVariation * 0.55f
            val y = half - t * half * 2f
            rawPts.add(Offset(x, y))
        }
        val cosR = cos(rotRad)
        val sinR = sin(rotRad)
        val pts = rawPts.map { pt ->
            val rx = pt.x * cosR - pt.y * sinR
            val ry = pt.x * sinR + pt.y * cosR
            Offset(50f + rx, 50f + ry)
        }
        nc.addPolygon(path, pts, rNorm)
    }

    private fun buildDecorativeLabel(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cutSize = (p["cutSize"] ?: 10f).coerceIn(0f, 20f)
        val sideNotch = (p["sideNotch"] ?: 6f).coerceIn(0f, 14f)
        val cornerRadius = (p["cornerRadius"] ?: 3f).coerceIn(0f, 15f)

        val cx = min(nc.isoX(cutSize), 28f)
        val cy = min(nc.isoY(cutSize), 28f)
        val nx = min(nc.isoX(sideNotch), 20f)
        val ny = min(nc.isoY(sideNotch), 20f)

        val pts = mutableListOf<Offset>()
        // Top edge
        pts.add(Offset(cx, 0f))
        pts.add(Offset(100f - cx, 0f))
        // Top-right stepped corner
        if (cx > 0.2f || cy > 0.2f) {
            pts.add(Offset(100f - cx, cy))
            pts.add(Offset(100f, cy))
        }
        // Right edge with optional center side notch
        if (sideNotch > 0.3f) {
            pts.add(Offset(100f, 50f - ny))
            pts.add(Offset(100f - nx, 50f))
            pts.add(Offset(100f, 50f + ny))
        }
        // Bottom-right stepped corner
        if (cx > 0.2f || cy > 0.2f) {
            pts.add(Offset(100f, 100f - cy))
            pts.add(Offset(100f - cx, 100f - cy))
        }
        pts.add(Offset(100f - cx, 100f))
        pts.add(Offset(cx, 100f))
        // Bottom-left stepped corner
        if (cx > 0.2f || cy > 0.2f) {
            pts.add(Offset(cx, 100f - cy))
            pts.add(Offset(0f, 100f - cy))
        }
        // Left edge with optional center side notch
        if (sideNotch > 0.3f) {
            pts.add(Offset(0f, 50f + ny))
            pts.add(Offset(nx, 50f))
            pts.add(Offset(0f, 50f - ny))
        }
        // Top-left stepped corner
        if (cx > 0.2f || cy > 0.2f) {
            pts.add(Offset(0f, cy))
            pts.add(Offset(cx, cy))
        }
        nc.addPolygon(path, pts, cornerRadius)
    }

    private fun buildArchPortal(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val widthPct = (p["width"] ?: 80f).coerceIn(20f, 98f)
        val heightPct = (p["height"] ?: 88f).coerceIn(30f, 98f)
        val archHeight = (p["archHeight"] ?: 38f).coerceIn(10f, 45f)
        val innerInset = (p["innerInset"] ?: p["innerWall"] ?: 0f).coerceIn(0f, 20f)

        val x0Base = 50f - widthPct * 0.5f
        val x1Base = 50f + widthPct * 0.5f
        val yTopBase = 50f - heightPct * 0.5f
        val yBotBase = 50f + heightPct * 0.5f

        fun addArch(insetUnits: Float) {
            val ix = nc.isoX(insetUnits)
            val iy = nc.isoY(insetUnits)
            val x0 = x0Base + ix
            val x1 = x1Base - ix
            val yTop = yTopBase + iy
            val yBot = yBotBase - iy
            if (x1 - x0 < 4f || yBot - yTop < 4f) return
            val rx = (x1 - x0) * 0.5f
            val ry = ((archHeight / 45f) * (yBot - yTop) * 0.65f).coerceIn(3f, (yBot - yTop) * 0.85f)
            val ySpring = yTop + ry

            nc.moveTo(path, x0, yBot)
            nc.lineTo(path, x0, ySpring)
            val steps = 32
            for (s in 1..steps) {
                val a = PI.toFloat() + (s.toFloat() / steps.toFloat()) * PI.toFloat()
                nc.lineTo(path, 50f + rx * cos(a), ySpring + ry * sin(a))
            }
            nc.lineTo(path, x1, yBot)
            path.close()
        }

        addArch(0f)
        if (innerInset > 0.8f) {
            path.fillType = PathFillType.EvenOdd
            addArch(innerInset)
        }
    }

    private fun buildDoubleArch(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val widthPct = (p["width"] ?: 80f).coerceIn(30f, 98f)
        val heightPct = (p["height"] ?: 85f).coerceIn(30f, 98f)
        val inset = (p["inset"] ?: p["frameWidth"] ?: 9f).coerceIn(3f, 18f)
        val archHeight = (p["archHeight"] ?: 30f).coerceIn(10f, 40f)
        buildArchPortal(
            nc,
            mapOf(
                "width" to widthPct,
                "height" to heightPct,
                "archHeight" to archHeight,
                "innerInset" to inset
            ),
            path
        )
    }

    private fun buildEditorialWindow(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cornerRadius = (p["cornerRadius"] ?: p["bottomRound"] ?: 8f).coerceIn(0f, 22f)
        val topCurve = (p["topCurve"] ?: 24f).coerceIn(0f, 30f)
        val sideInset = (p["sideInset"] ?: 5f).coerceIn(0f, 20f)

        val x0 = sideInset
        val x1 = 100f - sideInset
        val y0 = 2f
        val y1 = 98f
        val tcY = min(nc.isoY(topCurve * 1.4f), 46f)
        val brX = min(nc.isoX(cornerRadius), (x1 - x0) * 0.45f)
        val brY = min(nc.isoY(cornerRadius), (y1 - y0 - tcY) * 0.45f)

        nc.moveTo(path, x0, y0 + tcY)
        if (tcY > 0.5f) {
            nc.quadTo(path, x0, y0, 50f, y0)
            nc.quadTo(path, x1, y0, x1, y0 + tcY)
        } else {
            nc.lineTo(path, x1, y0)
        }
        nc.lineTo(path, x1, y1 - brY)
        if (brX > 0.5f && brY > 0.5f) {
            nc.quadTo(path, x1, y1, x1 - brX, y1)
        } else {
            nc.lineTo(path, x1, y1)
        }
        nc.lineTo(path, x0 + brX, y1)
        if (brX > 0.5f && brY > 0.5f) {
            nc.quadTo(path, x0, y1, x0, y1 - brY)
        } else {
            nc.lineTo(path, x0, y1)
        }
        path.close()
    }

    private fun buildGeometricFrame(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cutSize = (p["cutSize"] ?: 13f).coerceIn(2f, 25f)
        val inset = (p["inset"] ?: p["thickness"] ?: 9f).coerceIn(2f, 18f)
        val cornerStyle = (p["cornerStyle"] ?: 0f).roundToInt().coerceIn(0, 2) // 0=chamfer, 1=round, 2=scoop

        val innerRect = androidx.compose.ui.geometry.Rect(
            left = nc.bounds.left + (inset / 100f) * nc.minDim,
            top = nc.bounds.top + (inset / 100f) * nc.minDim,
            right = nc.bounds.right - (inset / 100f) * nc.minDim,
            bottom = nc.bounds.bottom - (inset / 100f) * nc.minDim
        )
        // Map cornerStyle: 0=chamfer(1), 1=round(0), 2=scoop(2) in SmartRectangleEngine
        val srStyle = when (cornerStyle) {
            1 -> 0f
            2 -> 2f
            else -> 1f
        }
        val cutPx = (cutSize / 100f) * nc.minDim
        val innerCutPx = max(1f, cutPx - (inset / 100f) * nc.minDim * 0.5f)

        path.fillType = PathFillType.EvenOdd
        SmartRectangleEngine.buildPath(
            nc.bounds,
            mapOf("cornerRadius" to cutPx, "cornerStyle" to srStyle),
            path
        )
        if (innerRect.width > 4f && innerRect.height > 4f) {
            SmartRectangleEngine.buildPath(
                innerRect,
                mapOf("cornerRadius" to innerCutPx, "cornerStyle" to srStyle),
                path
            )
        }
    }

    private fun buildTeardropPin(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val tipOffset = (p["tipOffset"] ?: 0f).coerceIn(-20f, 20f)
        val headRadius = (p["headRadius"] ?: p["radius"] ?: 30f).coerceIn(12f, 35f)
        val headWidth = (p["headWidth"] ?: 60f).coerceIn(20f, 80f)

        val rx = (headWidth * 0.5f).coerceIn(10f, 44f)
        val ry = headRadius.coerceIn(12f, 36f)
        val cy = (8f + ry).coerceIn(20f, 46f)
        val tipX = (50f + tipOffset).coerceIn(12f, 88f)
        val tipY = 94f

        nc.moveTo(path, tipX, tipY)
        nc.cubicTo(path, tipX - rx * 0.55f, tipY - 18f, 50f - rx, cy + ry * 0.55f, 50f - rx, cy)
        val steps = 28
        for (s in 1..steps) {
            val a = PI.toFloat() + (s.toFloat() / steps.toFloat()) * PI.toFloat()
            nc.lineTo(path, 50f + rx * cos(a), cy + ry * sin(a))
        }
        nc.cubicTo(path, 50f + rx, cy + ry * 0.55f, tipX + rx * 0.55f, tipY - 18f, tipX, tipY)
        path.close()
    }

    private fun buildShard(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val vertices = (p["points"] ?: p["vertices"] ?: 5f).roundToInt().coerceIn(3, 12)
        val spread = (p["spread"] ?: 40f).coerceIn(10f, 45f)
        val rotRad = degToRad(p["rotation"] ?: 0f)
        val asymmetry = (p["asymmetry"] ?: p["spikiness"] ?: 20f).coerceIn(0f, 35f)
        val roundness = (p["roundness"] ?: 0f).coerceIn(0f, 20f)

        val basePct = (spread * 2.1f).coerceIn(22f, 96f)
        val ptsPx = ArrayList<Offset>(vertices)
        for (i in 0 until vertices) {
            val a = rotRad + (i.toFloat() / vertices.toFloat()) * 2f * PI.toFloat() - PI.toFloat() / 2f
            val jitter = (pseudoRandom(3 * 29 + i * 11) - 0.5f) * asymmetry * 1.4f
            val rPct = (basePct + jitter).coerceIn(14f, 98f)
            ptsPx.add(nc.radialPt(rPct, a))
        }
        val radiusPx = (roundness / 100f) * nc.halfMinPx * 1.2f
        NormCanvas.roundPolygonPath(path, ptsPx, radiusPx, closed = true)
    }

    private fun buildAsterisk(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val arms = (p["arms"] ?: 8f).roundToInt().coerceIn(3, 16)
        val thickness = (p["armThickness"] ?: p["thickness"] ?: 5f).coerceIn(1f, 12f)
        val armLength = (p["armLength"] ?: p["radius"] ?: 42f).coerceIn(15f, 48f)
        val rotRad = degToRad(p["rotation"] ?: 0f)

        for (i in 0 until arms) {
            val a = rotRad + (i.toFloat() * 2f * PI.toFloat()) / arms.toFloat() - PI.toFloat() / 2f
            val x1 = 50f
            val y1 = 50f
            val x2 = 50f + nc.isoX(armLength) * cos(a)
            val y2 = 50f + nc.isoY(armLength) * sin(a)
            nc.addLineSegmentRibbon(path, x1, y1, x2, y2, thickness, roundCaps = true)
        }
    }

    private fun buildSparkleFour(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val armLength = (p["armLength"] ?: p["outerRadius"] ?: 45f).coerceIn(15f, 48f)
        val waistWidth = (p["waistWidth"] ?: p["pinch"] ?: 9f).coerceIn(2f, 24f)
        val roundness = (p["roundness"] ?: 3f).coerceIn(0f, 20f)
        val rotRad = degToRad(p["rotation"] ?: 0f)

        val outerPct = (armLength * 2.05f).coerceIn(30f, 98f)
        val innerPct = min(waistWidth * 2.1f, outerPct * 0.72f)
        val total = 8
        val ptsPx = ArrayList<Offset>(total)
        for (i in 0 until total) {
            val a = (i.toFloat() * PI.toFloat()) / 4f - PI.toFloat() / 2f + rotRad
            val rPct = if (i % 2 == 0) outerPct else innerPct
            ptsPx.add(nc.radialPt(rPct, a))
        }
        val radiusPx = (roundness / 100f) * nc.halfMinPx * 1.4f
        NormCanvas.roundPolygonPath(path, ptsPx, radiusPx, closed = true)
    }

    private fun buildInterlockingMark(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val segments = (p["segments"] ?: p["links"] ?: 3f).roundToInt().coerceIn(2, 8)
        val gapDeg = (p["gap"] ?: 6f).coerceIn(1f, 14f)
        val thickness = (p["thickness"] ?: p["strokeWidth"] ?: 7f).coerceIn(2f, 15f)
        val rotDeg = p["rotation"] ?: 0f

        val sectorDeg = 360f / segments.toFloat()
        val sweep = max(8f, sectorDeg - gapDeg * 2f)
        val midR = 32f
        for (i in 0 until segments) {
            val startDeg = rotDeg + i * sectorDeg + gapDeg
            nc.addArcRibbon(path, 50f, 50f, midR, startDeg, sweep, thickness, steps = 20)
        }
    }

    private fun buildGeometricArrow(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val headWidth = (p["headWidth"] ?: 52f).coerceIn(12f, 75f)
        val headLength = (p["headLength"] ?: 30f).coerceIn(10f, 40f)
        val shaftThickness = (p["shaftThickness"] ?: 16f).coerceIn(4f, 35f)
        val roundness = (p["roundness"] ?: 0f).coerceIn(0f, 18f)

        val halfHead = headWidth * 0.5f
        val halfShaft = min(halfHead - 1.5f, shaftThickness * 0.5f).coerceAtLeast(2f)
        val xLeft = 6f
        val xRight = 94f
        val notchDepth = min(14f, (xRight - xLeft - headLength) * 0.45f)
        val headX = (xRight - headLength).coerceIn(xLeft + notchDepth + 4f, xRight - 4f)

        val pts = listOf(
            Offset(xLeft, 50f - halfShaft),
            Offset(headX, 50f - halfShaft),
            Offset(headX, 50f - halfHead),
            Offset(xRight, 50f),
            Offset(headX, 50f + halfHead),
            Offset(headX, 50f + halfShaft),
            Offset(xLeft, 50f + halfShaft),
            Offset(xLeft + notchDepth, 50f)
        )
        nc.addPolygon(path, pts, roundness)
    }

    private fun buildPatternTile(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val motifIdx = (p["motif"] ?: p["style"] ?: 0f).roundToInt().coerceIn(0, 2) // 0=diamond, 1=cross, 2=dot
        val rows = (p["rows"] ?: p["grid"] ?: 5f).roundToInt().coerceIn(2, 9)
        val cols = (p["columns"] ?: p["grid"] ?: 5f).roundToInt().coerceIn(2, 9)
        val spacing = (p["spacing"] ?: p["gap"] ?: 8f).coerceIn(2f, 18f)

        val span = 88f
        val cellW = max(2f, (span - spacing * (cols - 1)) / cols.toFloat())
        val cellH = max(2f, (span - spacing * (rows - 1)) / rows.toFloat())
        val totalW = cellW * cols + spacing * (cols - 1)
        val totalH = cellH * rows + spacing * (rows - 1)
        val startX = 50f - totalW * 0.5f
        val startY = 50f - totalH * 0.5f

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val x = startX + c * (cellW + spacing)
                val y = startY + r * (cellH + spacing)
                val cx = x + cellW * 0.5f
                val cy = y + cellH * 0.5f
                when (motifIdx) {
                    1 -> {
                        val arm = min(cellW, cellH) * 0.28f
                        nc.addRect(path, cx - arm * 0.5f, y, arm, cellH, 0f)
                        nc.addRect(path, x, cy - arm * 0.5f, cellW, arm, 0f)
                    }
                    2 -> {
                        nc.addCircle(path, cx, cy, min(cellW, cellH) * 0.48f)
                    }
                    else -> {
                        val pts = listOf(
                            Offset(cx, y),
                            Offset(x + cellW, cy),
                            Offset(cx, y + cellH),
                            Offset(x, cy)
                        )
                        nc.addPolygon(path, pts, 0f)
                    }
                }
            }
        }
    }

    private fun buildHalftoneField(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val rows = (p["rows"] ?: p["grid"] ?: 9f).roundToInt().coerceIn(3, 12)
        val cols = (p["columns"] ?: p["grid"] ?: 9f).roundToInt().coerceIn(3, 12)
        val dotScale = (p["dotRadius"] ?: p["maxRadius"] ?: 4f).coerceIn(1f, 6f)
        val fadeDir = (p["fadeDirection"] ?: 0f).roundToInt().coerceIn(0, 3) // 0=left, 1=right, 2=top, 3=bottom

        val span = 84f
        val startX = 50f - span * 0.5f
        val startY = 50f - span * 0.5f
        val dx = if (cols > 1) span / (cols - 1).toFloat() else 0f
        val dy = if (rows > 1) span / (rows - 1).toFloat() else 0f

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val fx = if (cols > 1) c.toFloat() / (cols - 1).toFloat() else 0.5f
                val fy = if (rows > 1) r.toFloat() / (rows - 1).toFloat() else 0.5f
                val weight = when (fadeDir) {
                    1 -> fx
                    2 -> 1f - fy
                    3 -> fy
                    else -> 1f - fx
                }
                val rad = max(0.5f, dotScale * (0.2f + 0.8f * weight))
                nc.addCircle(path, startX + c * dx, startY + r * dy, rad)
            }
        }
    }

    private fun buildDotMatrix(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val rows = (p["rows"] ?: 6f).roundToInt().coerceIn(2, 12)
        val cols = (p["columns"] ?: p["cols"] ?: 6f).roundToInt().coerceIn(2, 12)
        val dotRadius = (p["dotRadius"] ?: 3f).coerceIn(1f, 6f)
        val spacing = (p["spacing"] ?: 11f).coerceIn(5f, 15f)

        val maxStepX = if (cols > 1) 88f / (cols - 1).toFloat() else 0f
        val maxStepY = if (rows > 1) 88f / (rows - 1).toFloat() else 0f
        val stepX = min(spacing, maxStepX)
        val stepY = min(spacing, maxStepY)
        val totalW = stepX * (cols - 1)
        val totalH = stepY * (rows - 1)
        val x0 = 50f - totalW * 0.5f
        val y0 = 50f - totalH * 0.5f

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                nc.addCircle(path, x0 + c * stepX, y0 + r * stepY, dotRadius)
            }
        }
    }

    private fun buildMotionStreaks(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val count = (p["count"] ?: p["lines"] ?: 4f).roundToInt().coerceIn(2, 9)
        val spacing = (p["spacing"] ?: 8f).coerceIn(3f, 13f)
        val length = (p["length"] ?: 65f).coerceIn(15f, 80f)
        val thickness = (p["thickness"] ?: 3f).coerceIn(1f, 8f)

        val maxStep = if (count > 1) 80f / (count - 1).toFloat() else 0f
        val stepY = min(spacing * 1.45f, maxStep)
        val totalH = stepY * (count - 1)
        val y0 = 50f - totalH * 0.5f

        for (i in 0 until count) {
            val y = y0 + i * stepY
            val halfLen = (length * 0.5f) * if (i % 2 == 0) 1f else 0.72f
            val shiftX = if (i % 3 == 0) -6f else 6f
            val xStart = (50f - halfLen + shiftX).coerceIn(4f, 96f)
            val xEnd = (50f + halfLen + shiftX).coerceIn(4f, 96f)
            nc.addLineSegmentRibbon(path, xStart, y, xEnd, y, thickness, roundCaps = true)
        }
    }

    private fun buildRadialSunburst(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val rays = (p["rays"] ?: p["beams"] ?: 16f).roundToInt().coerceIn(4, 32)
        val outerPct = (p["outerRadius"] ?: 100f).coerceIn(20f, 100f)
        val rawInnerPct = (p["innerRadius"] ?: 40f).coerceIn(0f, 85f)
        val innerPct = min(rawInnerPct, outerPct * 0.95f)
        val rayWidthPct = (p["rayWidth"] ?: 50f).coerceIn(10f, 85f)

        val dutyCycle = (rayWidthPct / 100f).coerceIn(0.1f, 0.88f)
        val sector = (2f * PI.toFloat()) / rays.toFloat()
        val halfBeam = (sector * dutyCycle) * 0.5f

        for (i in 0 until rays) {
            val a = i * sector - PI.toFloat() / 2f
            val a1 = a - halfBeam
            val a2 = a + halfBeam
            val o1 = nc.radialPt(outerPct, a1)
            val o2 = nc.radialPt(outerPct, a2)
            if (innerPct <= 1f) {
                path.moveTo(nc.cxPx, nc.cyPx)
                path.lineTo(o1.x, o1.y)
                path.lineTo(o2.x, o2.y)
                path.close()
            } else {
                val i1 = nc.radialPt(innerPct, a1)
                val i2 = nc.radialPt(innerPct, a2)
                path.moveTo(i1.x, i1.y)
                path.lineTo(o1.x, o1.y)
                path.lineTo(o2.x, o2.y)
                path.lineTo(i2.x, i2.y)
                path.close()
            }
        }
    }

    private fun addSmoothClosedPx(path: Path, pts: List<Offset>, tension: Float = 0.22f) {
        val n = pts.size
        if (n < 3) return
        path.moveTo(pts[0].x, pts[0].y)
        for (i in 0 until n) {
            val p0 = pts[(i - 1 + n) % n]
            val p1 = pts[i]
            val p2 = pts[(i + 1) % n]
            val p3 = pts[(i + 2) % n]
            val cp1x = p1.x + (p2.x - p0.x) * tension
            val cp1y = p1.y + (p2.y - p0.y) * tension
            val cp2x = p2.x - (p3.x - p1.x) * tension
            val cp2y = p2.y - (p3.y - p1.y) * tension
            path.cubicTo(cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
        }
        path.close()
    }
}
