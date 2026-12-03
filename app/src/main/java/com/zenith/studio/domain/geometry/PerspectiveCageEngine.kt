package com.zenith.studio.domain.geometry

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.PerspectiveRepeatMode
import com.zenith.studio.data.models.Poster3DPerspectiveArchetype
import com.zenith.studio.data.models.ThreeDPerspectiveGridState
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.data.models.WarpTarget
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 3D Perspective Room Cage, Tunnel Rig, 6 Poster Perspective Archetypes, On-Canvas Gizmo Handles,
 * Plane Quad Homography Resolver, and 3D Wireframe Layer Baker.
 *
 * Uses single-pass cached [Path] geometry for zero-lag 60fps canvas rendering.
 */
object PerspectiveCageEngine {

    data class CachedCagePaths(
        val signature: Int,
        val primaryStructurePath: Path,
        val subdivisionGridPath: Path,
        val innerQuad: List<Offset>,
        val outerQuad: List<Offset>,
        val focalCenter: Offset
    )

    @Volatile
    private var cachedPaths: CachedCagePaths? = null

    /**
     * Non-linear perspective depth foreshortening formula:
     * Maps linear step `t in [0, 1]` (where `0 = inner back wall` and `1 = outer viewer edge`)
     * so subdivisions bunch up realistically near the distant vanishing point and expand toward the viewer.
     */
    fun foreshortenDepth(t: Float, depthCompression: Float): Float {
        val clampedT = t.coerceIn(0f, 1f)
        val k = depthCompression.coerceIn(0.25f, 4.5f)
        val denom = clampedT + (1f - clampedT) * k
        return if (denom <= 0.0001f) clampedT else (clampedT / denom).coerceIn(0f, 1f)
    }

    private fun lerpOffset(a: Offset, b: Offset, t: Float): Offset = Offset(
        x = a.x + (b.x - a.x) * t,
        y = a.y + (b.y - a.y) * t
    )

    private fun rotateAround(pt: Offset, center: Offset, angleDeg: Float): Offset {
        if (kotlin.math.abs(angleDeg) < 0.01f) return pt
        val rad = Math.toRadians(angleDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val dx = pt.x - center.x
        val dy = pt.y - center.y
        return Offset(
            x = center.x + dx * c - dy * s,
            y = center.y + dx * s + dy * c
        )
    }

    /**
     * Resolves the 4 Inner Focal Frame corners (`TL, TR, BR, BL`) and 4 Outer Frame corners (`TL, TR, BR, BL`)
     * in artboard pixel coordinates `(0..abW, 0..abH)`, including `cameraRollDeg` rotation.
     */
    fun resolveInnerAndOuterQuads(
        state: ThreeDPerspectiveGridState,
        abW: Float,
        abH: Float
    ): Triple<List<Offset>, List<Offset>, Offset> {
        val artCenter = Offset(abW * 0.5f, abH * 0.5f)
        val roll = if (state.archetype == Poster3DPerspectiveArchetype.DIAMOND_TUNNEL_45) {
            state.cameraRollDeg + 45f
        } else {
            state.cameraRollDeg
        }

        val innerRaw = listOf(
            Offset(state.innerTopLeft.x * abW, state.innerTopLeft.y * abH),
            Offset(state.innerTopRight.x * abW, state.innerTopRight.y * abH),
            Offset(state.innerBottomRight.x * abW, state.innerBottomRight.y * abH),
            Offset(state.innerBottomLeft.x * abW, state.innerBottomLeft.y * abH)
        )
        val focalCenterRaw = Offset(
            x = (innerRaw[0].x + innerRaw[1].x + innerRaw[2].x + innerRaw[3].x) * 0.25f,
            y = (innerRaw[0].y + innerRaw[1].y + innerRaw[2].y + innerRaw[3].y) * 0.25f
        )

        // Expand outer frame slightly when rotated so tunnel rays always reach past the artboard edges
        val expand = if (kotlin.math.abs(roll) > 0.5f) 1.38f else 1.0f
        val halfW = (abW * 0.5f) * expand
        val halfH = (abH * 0.5f) * expand
        val outerRaw = listOf(
            Offset(artCenter.x + (state.outerTopLeft.x - 0.5f) * 2f * halfW, artCenter.y + (state.outerTopLeft.y - 0.5f) * 2f * halfH),
            Offset(artCenter.x + (state.outerTopRight.x - 0.5f) * 2f * halfW, artCenter.y + (state.outerTopRight.y - 0.5f) * 2f * halfH),
            Offset(artCenter.x + (state.outerBottomRight.x - 0.5f) * 2f * halfW, artCenter.y + (state.outerBottomRight.y - 0.5f) * 2f * halfH),
            Offset(artCenter.x + (state.outerBottomLeft.x - 0.5f) * 2f * halfW, artCenter.y + (state.outerBottomLeft.y - 0.5f) * 2f * halfH)
        )

        val innerRotated = innerRaw.map { rotateAround(it, focalCenterRaw, roll) }
        val outerRotated = outerRaw.map { rotateAround(it, focalCenterRaw, roll) }
        return Triple(innerRotated, outerRotated, focalCenterRaw)
    }

    /**
     * Builds or retrieves the cached single-pass wireframe paths for the active [ThreeDPerspectiveGridState].
     */
    fun getOrBuildCagePaths(
        state: ThreeDPerspectiveGridState,
        abW: Float,
        abH: Float,
        isInteracting: Boolean = false
    ): CachedCagePaths {
        val sig = ((abW.toInt() * 31 + abH.toInt()) * 31 + state.hashCode()) * 31 + (if (isInteracting) 1 else 0)
        cachedPaths?.let { if (it.signature == sig) return it }

        val primaryPath = Path()
        val subPath = Path()
        val (innerQ, outerQ, focalCenter) = resolveInnerAndOuterQuads(state, abW, abH)

        val depthRings = (if (isInteracting) min(state.depthSubdivisions, 14) else state.depthSubdivisions).coerceIn(2, 32)
        val wallDivs = (if (isInteracting) min(state.wallSubdivisions, 12) else state.wallSubdivisions).coerceIn(2, 24)
        val k = state.depthCompression.coerceIn(0.25f, 4.5f)

        when (state.archetype) {
            Poster3DPerspectiveArchetype.ROOM_BOX_1PT,
            Poster3DPerspectiveArchetype.DIAMOND_TUNNEL_45 -> {
                buildRoomOrDiamondTunnelPaths(
                    state = state,
                    innerQ = innerQ,
                    outerQ = outerQ,
                    depthRings = depthRings,
                    wallDivs = wallDivs,
                    depthCompression = k,
                    primaryPath = primaryPath,
                    subPath = subPath
                )
            }

            Poster3DPerspectiveArchetype.DEEP_VORTEX_WORMHOLE -> {
                buildDeepVortexWormholePaths(
                    state = state,
                    innerQ = innerQ,
                    outerQ = outerQ,
                    focalCenter = focalCenter,
                    depthRings = depthRings,
                    wallDivs = wallDivs,
                    depthCompression = k,
                    primaryPath = primaryPath,
                    subPath = subPath
                )
            }

            Poster3DPerspectiveArchetype.CORNER_ROOM_2PT -> {
                buildTwoPointCornerRoomPaths(
                    state = state,
                    abW = abW,
                    abH = abH,
                    depthRings = depthRings,
                    wallDivs = wallDivs,
                    depthCompression = k,
                    primaryPath = primaryPath,
                    subPath = subPath
                )
            }

            Poster3DPerspectiveArchetype.TOWER_BIRDS_EYE_3PT -> {
                buildThreePointTowerPaths(
                    state = state,
                    abW = abW,
                    abH = abH,
                    depthRings = depthRings,
                    wallDivs = wallDivs,
                    depthCompression = k,
                    primaryPath = primaryPath,
                    subPath = subPath
                )
            }

            Poster3DPerspectiveArchetype.HORIZON_FLOOR_STAGE -> {
                buildHorizonStagePaths(
                    state = state,
                    innerQ = innerQ,
                    outerQ = outerQ,
                    focalCenter = focalCenter,
                    abW = abW,
                    abH = abH,
                    depthRings = depthRings,
                    wallDivs = wallDivs,
                    depthCompression = k,
                    primaryPath = primaryPath,
                    subPath = subPath
                )
            }
        }

        val built = CachedCagePaths(
            signature = sig,
            primaryStructurePath = primaryPath,
            subdivisionGridPath = subPath,
            innerQuad = innerQ,
            outerQuad = outerQ,
            focalCenter = focalCenter
        )
        cachedPaths = built
        return built
    }

    private fun buildRoomOrDiamondTunnelPaths(
        state: ThreeDPerspectiveGridState,
        innerQ: List<Offset>,
        outerQ: List<Offset>,
        depthRings: Int,
        wallDivs: Int,
        depthCompression: Float,
        primaryPath: Path,
        subPath: Path
    ) {
        val iTL = innerQ[0]
        val iTR = innerQ[1]
        val iBR = innerQ[2]
        val iBL = innerQ[3]

        val oTL = outerQ[0]
        val oTR = outerQ[1]
        val oBR = outerQ[2]
        val oBL = outerQ[3]

        // 1. Back Wall Frame & Lattice
        if (state.showBackWall) {
            primaryPath.moveTo(iTL.x, iTL.y)
            primaryPath.lineTo(iTR.x, iTR.y)
            primaryPath.lineTo(iBR.x, iBR.y)
            primaryPath.lineTo(iBL.x, iBL.y)
            primaryPath.close()

            for (s in 1 until wallDivs) {
                val u = s.toFloat() / wallDivs.toFloat()
                // Vertical ribs on back wall
                val topPt = lerpOffset(iTL, iTR, u)
                val botPt = lerpOffset(iBL, iBR, u)
                subPath.moveTo(topPt.x, topPt.y)
                subPath.lineTo(botPt.x, botPt.y)
                // Horizontal ribs on back wall
                val leftPt = lerpOffset(iTL, iBL, u)
                val rightPt = lerpOffset(iTR, iBR, u)
                subPath.moveTo(leftPt.x, leftPt.y)
                subPath.lineTo(rightPt.x, rightPt.y)
            }
        }

        // 2. 4 Corner Seam Rays (TL, TR, BR, BL)
        if (state.showCeiling || state.showLeftWall) {
            primaryPath.moveTo(iTL.x, iTL.y); primaryPath.lineTo(oTL.x, oTL.y)
        }
        if (state.showCeiling || state.showRightWall) {
            primaryPath.moveTo(iTR.x, iTR.y); primaryPath.lineTo(oTR.x, oTR.y)
        }
        if (state.showFloor || state.showRightWall) {
            primaryPath.moveTo(iBR.x, iBR.y); primaryPath.lineTo(oBR.x, oBR.y)
        }
        if (state.showFloor || state.showLeftWall) {
            primaryPath.moveTo(iBL.x, iBL.y); primaryPath.lineTo(oBL.x, oBL.y)
        }

        // 3. Receding Wall Rays along Ceiling, Right Wall, Floor, Left Wall
        for (s in 1 until wallDivs) {
            val u = s.toFloat() / wallDivs.toFloat()
            if (state.showCeiling) {
                val pIn = lerpOffset(iTL, iTR, u)
                val pOut = lerpOffset(oTL, oTR, u)
                subPath.moveTo(pIn.x, pIn.y); subPath.lineTo(pOut.x, pOut.y)
            }
            if (state.showRightWall) {
                val pIn = lerpOffset(iTR, iBR, u)
                val pOut = lerpOffset(oTR, oBR, u)
                subPath.moveTo(pIn.x, pIn.y); subPath.lineTo(pOut.x, pOut.y)
            }
            if (state.showFloor) {
                val pIn = lerpOffset(iBL, iBR, u)
                val pOut = lerpOffset(oBL, oBR, u)
                subPath.moveTo(pIn.x, pIn.y); subPath.lineTo(pOut.x, pOut.y)
            }
            if (state.showLeftWall) {
                val pIn = lerpOffset(iTL, iBL, u)
                val pOut = lerpOffset(oTL, oBL, u)
                subPath.moveTo(pIn.x, pIn.y); subPath.lineTo(pOut.x, pOut.y)
            }
        }

        // 4. Perspective-Foreshortened Depth Rings along Z
        for (d in 1..depthRings) {
            val linearT = d.toFloat() / depthRings.toFloat()
            val tPersp = foreshortenDepth(linearT, depthCompression)
            val rTL = lerpOffset(iTL, oTL, tPersp)
            val rTR = lerpOffset(iTR, oTR, tPersp)
            val rBR = lerpOffset(iBR, oBR, tPersp)
            val rBL = lerpOffset(iBL, oBL, tPersp)
            val targetPath = if (d == depthRings) primaryPath else subPath

            if (state.showCeiling) {
                targetPath.moveTo(rTL.x, rTL.y); targetPath.lineTo(rTR.x, rTR.y)
            }
            if (state.showRightWall) {
                targetPath.moveTo(rTR.x, rTR.y); targetPath.lineTo(rBR.x, rBR.y)
            }
            if (state.showFloor) {
                targetPath.moveTo(rBR.x, rBR.y); targetPath.lineTo(rBL.x, rBL.y)
            }
            if (state.showLeftWall) {
                targetPath.moveTo(rBL.x, rBL.y); targetPath.lineTo(rTL.x, rTL.y)
            }
        }
    }

    private fun buildDeepVortexWormholePaths(
        state: ThreeDPerspectiveGridState,
        innerQ: List<Offset>,
        outerQ: List<Offset>,
        focalCenter: Offset,
        depthRings: Int,
        wallDivs: Int,
        depthCompression: Float,
        primaryPath: Path,
        subPath: Path
    ) {
        val innerRx = hypot(innerQ[1].x - innerQ[0].x, innerQ[1].y - innerQ[0].y) * 0.5f
        val innerRy = hypot(innerQ[3].x - innerQ[0].x, innerQ[3].y - innerQ[0].y) * 0.5f
        val outerRx = hypot(outerQ[1].x - outerQ[0].x, outerQ[1].y - outerQ[0].y) * 0.68f
        val outerRy = hypot(outerQ[3].x - outerQ[0].x, outerQ[3].y - outerQ[0].y) * 0.68f
        val rollRad = Math.toRadians(state.cameraRollDeg.toDouble())

        val spokes = (wallDivs * 4).coerceIn(8, 64)
        val ringSteps = 48

        // Concentric foreshortened elliptical vortex rings
        val startRing = if (state.showBackWall) 0 else 1
        for (d in startRing..depthRings) {
            val linearT = d.toFloat() / depthRings.toFloat()
            val tPersp = foreshortenDepth(linearT, depthCompression)
            val rx = innerRx + (outerRx - innerRx) * tPersp
            val ry = innerRy + (outerRy - innerRy) * tPersp
            val twistRad = rollRad + (1f - tPersp) * 0.35
            val target = if (d == 0 || d == depthRings) primaryPath else subPath

            for (i in 0..ringSteps) {
                val theta = (i.toDouble() / ringSteps.toDouble()) * Math.PI * 2.0
                val lx = cos(theta).toFloat() * rx
                val ly = sin(theta).toFloat() * ry
                val c = cos(twistRad).toFloat()
                val s = sin(twistRad).toFloat()
                val px = focalCenter.x + lx * c - ly * s
                val py = focalCenter.y + lx * s + ly * c
                if (i == 0) target.moveTo(px, py) else target.lineTo(px, py)
            }
        }

        // Curved vortex radial spokes
        for (sp in 0 until spokes) {
            val baseAngle = (sp.toDouble() / spokes.toDouble()) * Math.PI * 2.0
            val isPrimarySpoke = (sp % (spokes / 4).coerceAtLeast(1)) == 0
            val target = if (isPrimarySpoke) primaryPath else subPath
            for (d in 0..depthRings) {
                val linearT = d.toFloat() / depthRings.toFloat()
                val tPersp = foreshortenDepth(linearT, depthCompression)
                val rx = innerRx + (outerRx - innerRx) * tPersp
                val ry = innerRy + (outerRy - innerRy) * tPersp
                val twistRad = rollRad + (1f - tPersp) * 0.35
                val lx = cos(baseAngle).toFloat() * rx
                val ly = sin(baseAngle).toFloat() * ry
                val c = cos(twistRad).toFloat()
                val s = sin(twistRad).toFloat()
                val px = focalCenter.x + lx * c - ly * s
                val py = focalCenter.y + lx * s + ly * c
                if (d == 0) target.moveTo(px, py) else target.lineTo(px, py)
            }
        }
    }

    private fun buildTwoPointCornerRoomPaths(
        state: ThreeDPerspectiveGridState,
        abW: Float,
        abH: Float,
        depthRings: Int,
        wallDivs: Int,
        depthCompression: Float,
        primaryPath: Path,
        subPath: Path
    ) {
        val center = Offset(abW * 0.5f, abH * 0.5f)
        val roll = state.cameraRollDeg
        val spineX = ((state.innerTopLeft.x + state.innerTopRight.x) * 0.5f) * abW
        val spineTopY = state.innerTopLeft.y.coerceIn(0.05f, 0.85f) * abH
        val spineBotY = state.innerBottomLeft.y.coerceIn(0.15f, 0.95f) * abH
        val horizonY = state.vp1Y * abH

        val vpLeft = rotateAround(Offset(-abW * 0.35f, horizonY), center, roll)
        val vpRight = rotateAround(Offset(abW * 1.35f, horizonY), center, roll)
        val topSpine = rotateAround(Offset(spineX, spineTopY), center, roll)
        val botSpine = rotateAround(Offset(spineX, spineBotY), center, roll)

        // Central vertical corner spine
        primaryPath.moveTo(topSpine.x, topSpine.y)
        primaryPath.lineTo(botSpine.x, botSpine.y)

        // Left Wall & Right Wall receding rays from central spine toward VP1 / VP2
        for (s in 0..wallDivs) {
            val u = s.toFloat() / wallDivs.toFloat()
            val spinePt = lerpOffset(topSpine, botSpine, u)
            val target = if (s == 0 || s == wallDivs) primaryPath else subPath
            if (state.showLeftWall) {
                val farLeft = lerpOffset(spinePt, vpLeft, -1.2f)
                target.moveTo(spinePt.x, spinePt.y)
                target.lineTo(farLeft.x, farLeft.y)
            }
            if (state.showRightWall) {
                val farRight = lerpOffset(spinePt, vpRight, -1.2f)
                target.moveTo(spinePt.x, spinePt.y)
                target.lineTo(farRight.x, farRight.y)
            }
        }

        // Perspective-foreshortened vertical wall columns on Left and Right walls
        for (d in 1..depthRings) {
            val linearT = d.toFloat() / depthRings.toFloat()
            val tPersp = foreshortenDepth(linearT, depthCompression)
            if (state.showLeftWall) {
                val lTop = lerpOffset(topSpine, Offset(0f, topSpine.y - (horizonY - topSpine.y) * 0.85f), tPersp)
                val lBot = lerpOffset(botSpine, Offset(0f, botSpine.y + (botSpine.y - horizonY) * 0.85f), tPersp)
                subPath.moveTo(lTop.x, lTop.y)
                subPath.lineTo(lBot.x, lBot.y)
            }
            if (state.showRightWall) {
                val rTop = lerpOffset(topSpine, Offset(abW, topSpine.y - (horizonY - topSpine.y) * 0.85f), tPersp)
                val rBot = lerpOffset(botSpine, Offset(abW, botSpine.y + (botSpine.y - horizonY) * 0.85f), tPersp)
                subPath.moveTo(rTop.x, rTop.y)
                subPath.lineTo(rBot.x, rBot.y)
            }
        }

        // Floor & Ceiling cross-rays between VP1 and VP2
        if (state.showFloor) {
            for (d in 1..wallDivs) {
                val t = foreshortenDepth(d.toFloat() / wallDivs.toFloat(), depthCompression)
                val p1 = lerpOffset(botSpine, Offset(0f, abH * 1.15f), t)
                val p2 = lerpOffset(botSpine, Offset(abW, abH * 1.15f), t)
                subPath.moveTo(p1.x, p1.y); subPath.lineTo(vpRight.x, vpRight.y)
                subPath.moveTo(p2.x, p2.y); subPath.lineTo(vpLeft.x, vpLeft.y)
            }
        }
        if (state.showCeiling) {
            for (d in 1..wallDivs) {
                val t = foreshortenDepth(d.toFloat() / wallDivs.toFloat(), depthCompression)
                val p1 = lerpOffset(topSpine, Offset(0f, -abH * 0.15f), t)
                val p2 = lerpOffset(topSpine, Offset(abW, -abH * 0.15f), t)
                subPath.moveTo(p1.x, p1.y); subPath.lineTo(vpRight.x, vpRight.y)
                subPath.moveTo(p2.x, p2.y); subPath.lineTo(vpLeft.x, vpLeft.y)
            }
        }
    }

    private fun buildThreePointTowerPaths(
        state: ThreeDPerspectiveGridState,
        abW: Float,
        abH: Float,
        depthRings: Int,
        wallDivs: Int,
        depthCompression: Float,
        primaryPath: Path,
        subPath: Path
    ) {
        val center = Offset(abW * 0.5f, abH * 0.5f)
        val roll = state.cameraRollDeg
        val vp1 = rotateAround(Offset(state.vp1X * abW, state.vp1Y * abH), center, roll)
        val vp2 = rotateAround(Offset(state.vp2X * abW, state.vp2Y * abH), center, roll)
        val vp3 = rotateAround(Offset(state.vp3X * abW, state.vp3Y * abH), center, roll)
        val apex = rotateAround(
            Offset(
                ((state.innerTopLeft.x + state.innerTopRight.x) * 0.5f) * abW,
                state.innerTopLeft.y * abH
            ),
            center,
            roll
        )

        // Primary 3-Point Tower Spine toward VP3 (Nadir/Zenith)
        primaryPath.moveTo(apex.x, apex.y)
        primaryPath.lineTo(vp3.x, vp3.y)

        // Vertical structural columns converging to VP3
        for (s in 1..wallDivs) {
            val u = foreshortenDepth(s.toFloat() / wallDivs.toFloat(), depthCompression)
            if (state.showLeftWall) {
                val topLeft = lerpOffset(apex, vp1, u * 0.65f)
                subPath.moveTo(topLeft.x, topLeft.y)
                subPath.lineTo(vp3.x, vp3.y)
            }
            if (state.showRightWall) {
                val topRight = lerpOffset(apex, vp2, u * 0.65f)
                subPath.moveTo(topRight.x, topRight.y)
                subPath.lineTo(vp3.x, vp3.y)
            }
        }

        // Story / Floor levels converging toward VP1 (Left) and VP2 (Right)
        for (d in 0..depthRings) {
            val t = foreshortenDepth(d.toFloat() / depthRings.toFloat(), depthCompression)
            val spinePt = lerpOffset(apex, vp3, t * 0.78f)
            val target = if (d == 0 || d == depthRings) primaryPath else subPath
            if (state.showLeftWall) {
                val leftEdge = lerpOffset(spinePt, vp1, 0.68f)
                target.moveTo(spinePt.x, spinePt.y)
                target.lineTo(leftEdge.x, leftEdge.y)
            }
            if (state.showRightWall) {
                val rightEdge = lerpOffset(spinePt, vp2, 0.68f)
                target.moveTo(spinePt.x, spinePt.y)
                target.lineTo(rightEdge.x, rightEdge.y)
            }
        }
    }

    private fun buildHorizonStagePaths(
        state: ThreeDPerspectiveGridState,
        innerQ: List<Offset>,
        outerQ: List<Offset>,
        focalCenter: Offset,
        abW: Float,
        abH: Float,
        depthRings: Int,
        wallDivs: Int,
        depthCompression: Float,
        primaryPath: Path,
        subPath: Path
    ) {
        val roll = state.cameraRollDeg
        val hLeft = rotateAround(Offset(-abW * 0.25f, focalCenter.y), focalCenter, roll)
        val hRight = rotateAround(Offset(abW * 1.25f, focalCenter.y), focalCenter, roll)

        // Horizon Line
        primaryPath.moveTo(hLeft.x, hLeft.y)
        primaryPath.lineTo(hRight.x, hRight.y)

        val totalRays = (wallDivs * 3).coerceIn(6, 48)
        if (state.showFloor) {
            // Converging stage rays from focalCenter across bottom stage edge
            for (r in -totalRays..totalRays) {
                val norm = r.toFloat() / totalRays.toFloat()
                val bottomPt = rotateAround(
                    Offset(focalCenter.x + norm * abW * 1.6f, outerQ[2].y.coerceAtLeast(abH)),
                    focalCenter,
                    roll
                )
                val target = if (r == 0) primaryPath else subPath
                target.moveTo(focalCenter.x, focalCenter.y)
                target.lineTo(bottomPt.x, bottomPt.y)
            }
            // Foreshortened horizontal stage floor lines
            for (d in 1..depthRings) {
                val t = foreshortenDepth(d.toFloat() / depthRings.toFloat(), depthCompression)
                val y = focalCenter.y + (abH - focalCenter.y) * t
                val pL = rotateAround(Offset(-abW * 0.25f, y), focalCenter, roll)
                val pR = rotateAround(Offset(abW * 1.25f, y), focalCenter, roll)
                subPath.moveTo(pL.x, pL.y); subPath.lineTo(pR.x, pR.y)
            }
        }

        if (state.showCeiling) {
            for (r in -totalRays..totalRays) {
                val norm = r.toFloat() / totalRays.toFloat()
                val topPt = rotateAround(
                    Offset(focalCenter.x + norm * abW * 1.6f, outerQ[0].y.coerceAtMost(0f)),
                    focalCenter,
                    roll
                )
                subPath.moveTo(focalCenter.x, focalCenter.y)
                subPath.lineTo(topPt.x, topPt.y)
            }
            for (d in 1..depthRings) {
                val t = foreshortenDepth(d.toFloat() / depthRings.toFloat(), depthCompression)
                val y = focalCenter.y - focalCenter.y * t
                val pL = rotateAround(Offset(-abW * 0.25f, y), focalCenter, roll)
                val pR = rotateAround(Offset(abW * 1.25f, y), focalCenter, roll)
                subPath.moveTo(pL.x, pL.y); subPath.lineTo(pR.x, pR.y)
            }
        }
    }

    /**
     * Shades [baseArgb] by [brightnessMult] so each of the 5 3D room planes has realistic depth lighting.
     */
    fun shadePlaneColorArgb(baseArgb: Long, brightnessMult: Float): Long {
        val c = baseArgb.toInt()
        val r = (android.graphics.Color.red(c) * brightnessMult).roundToInt().coerceIn(0, 255)
        val g = (android.graphics.Color.green(c) * brightnessMult).roundToInt().coerceIn(0, 255)
        val b = (android.graphics.Color.blue(c) * brightnessMult).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or ((r.toLong() and 0xFFL) shl 16) or ((g.toLong() and 0xFFL) shl 8) or (b.toLong() and 0xFFL)
    }

    /**
     * Renders the 3D Perspective Cage wireframe (and optional shaded 3D Plane Surface Fills) onto a Compose [DrawScope].
     */
    fun DrawScope.draw3DPerspectiveCage(
        state: ThreeDPerspectiveGridState,
        abW: Float,
        abH: Float,
        isInteracting: Boolean = false
    ) {
        val paths = getOrBuildCagePaths(state, abW, abH, isInteracting)
        if (state.planeFillEnabled && state.planeFillOpacity > 0.01f) {
            val iTL = paths.innerQuad[0]
            val iTR = paths.innerQuad[1]
            val iBR = paths.innerQuad[2]
            val iBL = paths.innerQuad[3]
            val oTL = Offset(paths.outerQuad[0].x.coerceIn(0f, abW), paths.outerQuad[0].y.coerceIn(0f, abH))
            val oTR = Offset(paths.outerQuad[1].x.coerceIn(0f, abW), paths.outerQuad[1].y.coerceIn(0f, abH))
            val oBR = Offset(paths.outerQuad[2].x.coerceIn(0f, abW), paths.outerQuad[2].y.coerceIn(0f, abH))
            val oBL = Offset(paths.outerQuad[3].x.coerceIn(0f, abW), paths.outerQuad[3].y.coerceIn(0f, abH))
            val fillAlpha = state.planeFillOpacity.coerceIn(0.04f, 0.95f)
            val planeQuads = listOf(
                Triple(state.showCeiling, listOf(oTL, oTR, iTR, iTL), 0.72f),
                Triple(state.showLeftWall, listOf(oTL, iTL, iBL, oBL), 0.88f),
                Triple(state.showRightWall, listOf(iTR, oTR, oBR, iBR), 0.78f),
                Triple(state.showFloor, listOf(iBL, iBR, oBR, oBL), 0.65f),
                Triple(state.showBackWall, listOf(iTL, iTR, iBR, iBL), 1.08f)
            )
            for ((visible, quad, mult) in planeQuads) {
                if (!visible) continue
                val p = Path().apply {
                    moveTo(quad[0].x, quad[0].y)
                    lineTo(quad[1].x, quad[1].y)
                    lineTo(quad[2].x, quad[2].y)
                    lineTo(quad[3].x, quad[3].y)
                    close()
                }
                val shaded = Color(shadePlaneColorArgb(state.planeFillColorArgb, mult).toInt()).copy(alpha = fillAlpha)
                drawPath(path = p, color = shaded)
            }
        }

        val rawColor = Color(state.gridColorArgb.toInt())
        val baseOpacity = state.gridOpacity.coerceIn(0.05f, 1f)
        val primaryColor = rawColor.copy(alpha = (baseOpacity * 0.95f).coerceIn(0.08f, 1f))
        val subColor = rawColor.copy(alpha = (baseOpacity * 0.68f).coerceIn(0.05f, 0.92f))
        val strokeW = state.strokeThicknessPx.coerceIn(0.8f, 6f)

        drawPath(
            path = paths.subdivisionGridPath,
            color = subColor,
            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = paths.primaryStructurePath,
            color = primaryColor,
            style = Stroke(width = (strokeW * 1.38f).coerceAtMost(8f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    /**
     * Returns the interactive on-canvas 3D Cage Gizmo handle coordinates in Artboard space:
     * - `0..3`: Inner Focal Frame Corners (`TL, TR, BR, BL`)
     * - `4`: Focal Center / Vanishing Point Handle
     * - `5..8`: Outer Tunnel / Vanishing Point Handles (`Outer TL, Outer TR, Outer BR, Outer BL`)
     */
    fun getCageGizmoHandlesInArtboard(
        state: ThreeDPerspectiveGridState,
        abW: Float,
        abH: Float
    ): List<Pair<Int, Offset>> {
        val (innerQ, outerQ, focalCenter) = resolveInnerAndOuterQuads(state, abW, abH)
        return listOf(
            0 to innerQ[0],
            1 to innerQ[1],
            2 to innerQ[2],
            3 to innerQ[3],
            4 to focalCenter,
            5 to Offset(outerQ[0].x.coerceIn(18f, abW - 18f), outerQ[0].y.coerceIn(18f, abH - 18f)),
            6 to Offset(outerQ[1].x.coerceIn(18f, abW - 18f), outerQ[1].y.coerceIn(18f, abH - 18f)),
            7 to Offset(outerQ[2].x.coerceIn(18f, abW - 18f), outerQ[2].y.coerceIn(18f, abH - 18f)),
            8 to Offset(outerQ[3].x.coerceIn(18f, abW - 18f), outerQ[3].y.coerceIn(18f, abH - 18f))
        )
    }

    /**
     * Updates [ThreeDPerspectiveGridState] when the user drags an on-canvas 3D Cage Gizmo handle (`0..8`).
     */
    fun applyCageHandleDrag(
        state: ThreeDPerspectiveGridState,
        handleIndex: Int,
        currentArtboardPt: Offset,
        deltaArtboard: Offset,
        abW: Float,
        abH: Float
    ): ThreeDPerspectiveGridState {
        val normX = (currentArtboardPt.x / abW.coerceAtLeast(1f)).coerceIn(0.02f, 0.98f)
        val normY = (currentArtboardPt.y / abH.coerceAtLeast(1f)).coerceIn(0.02f, 0.98f)
        val dxNorm = deltaArtboard.x / abW.coerceAtLeast(1f)
        val dyNorm = deltaArtboard.y / abH.coerceAtLeast(1f)

        return when (handleIndex) {
            0 -> state.copy(innerTopLeft = Vec2(normX, normY))
            1 -> state.copy(innerTopRight = Vec2(normX, normY))
            2 -> state.copy(innerBottomRight = Vec2(normX, normY))
            3 -> state.copy(innerBottomLeft = Vec2(normX, normY))
            4 -> {
                // Dragging center translates the entire inner focal frame + vanishing point
                state.copy(
                    innerTopLeft = Vec2(
                        (state.innerTopLeft.x + dxNorm).coerceIn(0.02f, 0.92f),
                        (state.innerTopLeft.y + dyNorm).coerceIn(0.02f, 0.92f)
                    ),
                    innerTopRight = Vec2(
                        (state.innerTopRight.x + dxNorm).coerceIn(0.08f, 0.98f),
                        (state.innerTopRight.y + dyNorm).coerceIn(0.02f, 0.92f)
                    ),
                    innerBottomRight = Vec2(
                        (state.innerBottomRight.x + dxNorm).coerceIn(0.08f, 0.98f),
                        (state.innerBottomRight.y + dyNorm).coerceIn(0.08f, 0.98f)
                    ),
                    innerBottomLeft = Vec2(
                        (state.innerBottomLeft.x + dxNorm).coerceIn(0.02f, 0.92f),
                        (state.innerBottomLeft.y + dyNorm).coerceIn(0.08f, 0.98f)
                    ),
                    vp1X = (state.vp1X + dxNorm).coerceIn(0.05f, 0.95f),
                    vp1Y = (state.vp1Y + dyNorm).coerceIn(0.05f, 0.95f)
                )
            }
            5 -> state.copy(outerTopLeft = Vec2((currentArtboardPt.x / abW).coerceIn(-0.4f, 0.48f), (currentArtboardPt.y / abH).coerceIn(-0.4f, 0.48f)))
            6 -> state.copy(outerTopRight = Vec2((currentArtboardPt.x / abW).coerceIn(0.52f, 1.4f), (currentArtboardPt.y / abH).coerceIn(-0.4f, 0.48f)))
            7 -> state.copy(outerBottomRight = Vec2((currentArtboardPt.x / abW).coerceIn(0.52f, 1.4f), (currentArtboardPt.y / abH).coerceIn(0.52f, 1.4f)))
            8 -> state.copy(outerBottomLeft = Vec2((currentArtboardPt.x / abW).coerceIn(-0.4f, 0.48f), (currentArtboardPt.y / abH).coerceIn(0.52f, 1.4f)))
            else -> state
        }
    }

    /**
     * Computes a [TransformState] that maps a layer's 4 corners (`TL, TR, BR, BL`) directly onto
     * one of the 5 3D Room Cage planes (`BACK_WALL`, `FLOOR`, `LEFT_WALL`, `RIGHT_WALL`, `CEILING`)
     * or resets to flat 2D (`RESET_2D`).
     *
     * When [ThreeDPerspectiveGridState.archetype] is [Poster3DPerspectiveArchetype.DEEP_VORTEX_WORMHOLE]
     * and `planeId` is `FLOOR`, `CEILING`, `LEFT_WALL`, or `RIGHT_WALL`, generates a curved `4x4`
     * polar-ring [com.zenith.studio.data.models.MeshState] following the circular/elliptical tunnel rings
     * and twisted radial spokes.
     */
    fun snapTransformTo3DPlane(
        currentTransform: TransformState,
        planeId: String,
        threeDGrid: ThreeDPerspectiveGridState,
        abW: Float,
        abH: Float
    ): TransformState {
        if (planeId == "RESET_2D") {
            return currentTransform.copy(
                rotation = 0f,
                skewX = 0f,
                skewY = 0f,
                perspX = 0f,
                perspY = 0f,
                perspective = currentTransform.perspective.copy(
                    enabled = false,
                    topLeftOffset = Vec2(),
                    topRightOffset = Vec2(),
                    bottomRightOffset = Vec2(),
                    bottomLeftOffset = Vec2()
                ),
                mesh = currentTransform.mesh.copy(
                    enabled = false,
                    nodeOffsets = emptyMap()
                )
            )
        }

        val (innerQ, outerQ, focalCenter) = resolveInnerAndOuterQuads(threeDGrid, abW, abH)

        // Curved Polar-Ring Mesh Warp for Deep Vortex Wormhole outer tunnel walls/floor/ceiling
        if (threeDGrid.archetype == Poster3DPerspectiveArchetype.DEEP_VORTEX_WORMHOLE &&
            planeId in setOf("FLOOR", "CEILING", "LEFT_WALL", "RIGHT_WALL")
        ) {
            return snapVortexSectorMesh(
                currentTransform = currentTransform,
                planeId = planeId,
                threeDGrid = threeDGrid,
                innerQ = innerQ,
                outerQ = outerQ,
                focalCenter = focalCenter,
                abW = abW,
                abH = abH
            )
        }

        val iTL = innerQ[0]
        val iTR = innerQ[1]
        val iBR = innerQ[2]
        val iBL = innerQ[3]

        val oTL = Offset(outerQ[0].x.coerceIn(0f, abW), outerQ[0].y.coerceIn(0f, abH))
        val oTR = Offset(outerQ[1].x.coerceIn(0f, abW), outerQ[1].y.coerceIn(0f, abH))
        val oBR = Offset(outerQ[2].x.coerceIn(0f, abW), outerQ[2].y.coerceIn(0f, abH))
        val oBL = Offset(outerQ[3].x.coerceIn(0f, abW), outerQ[3].y.coerceIn(0f, abH))

        // Target quad corners (TL, TR, BR, BL) on the chosen 3D plane
        val targetQuad: List<Offset> = when (planeId) {
            "BACK_WALL" -> listOf(iTL, iTR, iBR, iBL)
            "FLOOR" -> listOf(iBL, iBR, oBR, oBL)
            "CEILING" -> listOf(oTL, oTR, iTR, iTL)
            "LEFT_WALL" -> listOf(oTL, iTL, iBL, oBL)
            "RIGHT_WALL" -> listOf(iTR, oTR, oBR, iBR)
            else -> listOf(iTL, iTR, iBR, iBL)
        }

        return applyPerspectiveQuadToTransform(currentTransform, targetQuad)
    }

    private fun applyPerspectiveQuadToTransform(
        currentTransform: TransformState,
        targetQuad: List<Offset>
    ): TransformState {
        val minX = targetQuad.minOf { it.x }
        val maxX = targetQuad.maxOf { it.x }
        val minY = targetQuad.minOf { it.y }
        val maxY = targetQuad.maxOf { it.y }
        val boxW = max(32f, maxX - minX)
        val boxH = max(32f, maxY - minY)

        val tlOff = Vec2((targetQuad[0].x - minX) / boxW, (targetQuad[0].y - minY) / boxH)
        val trOff = Vec2((targetQuad[1].x - (minX + boxW)) / boxW, (targetQuad[1].y - minY) / boxH)
        val brOff = Vec2((targetQuad[2].x - (minX + boxW)) / boxW, (targetQuad[2].y - (minY + boxH)) / boxH)
        val blOff = Vec2((targetQuad[3].x - minX) / boxW, (targetQuad[3].y - (minY + boxH)) / boxH)

        return currentTransform.copy(
            posX = minX,
            posY = minY,
            width = boxW,
            height = boxH,
            rotation = 0f,
            perspective = currentTransform.perspective.copy(
                enabled = true,
                target = WarpTarget.LAYER,
                perspectiveProjection = true,
                repeatMode = PerspectiveRepeatMode.OFF,
                topLeftOffset = tlOff,
                topRightOffset = trOff,
                bottomRightOffset = brOff,
                bottomLeftOffset = blOff,
                smoothInterpolation = true
            ),
            mesh = currentTransform.mesh.copy(
                enabled = false,
                nodeOffsets = emptyMap()
            )
        )
    }

    private fun snapVortexSectorMesh(
        currentTransform: TransformState,
        planeId: String,
        threeDGrid: ThreeDPerspectiveGridState,
        innerQ: List<Offset>,
        outerQ: List<Offset>,
        focalCenter: Offset,
        abW: Float,
        abH: Float
    ): TransformState {
        val innerRx = hypot(innerQ[1].x - innerQ[0].x, innerQ[1].y - innerQ[0].y) * 0.5f
        val innerRy = hypot(innerQ[3].x - innerQ[0].x, innerQ[3].y - innerQ[0].y) * 0.5f
        val outerRx = hypot(outerQ[1].x - outerQ[0].x, outerQ[1].y - outerQ[0].y) * 0.68f
        val outerRy = hypot(outerQ[3].x - outerQ[0].x, outerQ[3].y - outerQ[0].y) * 0.68f
        val rollRad = Math.toRadians(threeDGrid.cameraRollDeg.toDouble())
        val depthComp = threeDGrid.depthCompression.coerceIn(0.25f, 4.5f)

        val cols = 4
        val rows = 4
        val gridPts = Array(cols + 1) { Array(rows + 1) { Offset.Zero } }

        fun evalVortexPt(thetaRad: Double, depthU: Float): Offset {
            val tPersp = foreshortenDepth(depthU.coerceIn(0f, 1f), depthComp)
            val rx = innerRx + (outerRx - innerRx) * tPersp
            val ry = innerRy + (outerRy - innerRy) * tPersp
            val twistRad = rollRad + (1f - tPersp) * 0.35
            val lx = cos(thetaRad).toFloat() * rx
            val ly = sin(thetaRad).toFloat() * ry
            val c = cos(twistRad).toFloat()
            val s = sin(twistRad).toFloat()
            return Offset(
                x = (focalCenter.x + lx * c - ly * s).coerceIn(-abW * 0.25f, abW * 1.25f),
                y = (focalCenter.y + lx * s + ly * c).coerceIn(-abH * 0.25f, abH * 1.25f)
            )
        }

        for (c in 0..cols) {
            val u = c.toFloat() / cols.toFloat()
            for (r in 0..rows) {
                val v = r.toFloat() / rows.toFloat()
                gridPts[c][r] = when (planeId) {
                    "CEILING" -> {
                        // Top sector: u goes left-to-right (-3*PI/4 .. -PI/4), v goes outer-to-inner (1..0)
                        val theta = (-0.75 * Math.PI) + u * (0.5 * Math.PI)
                        evalVortexPt(theta, 1f - v)
                    }
                    "FLOOR" -> {
                        // Bottom sector: u goes left-to-right (3*PI/4 .. PI/4), v goes inner-to-outer (0..1)
                        val theta = (0.75 * Math.PI) - u * (0.5 * Math.PI)
                        evalVortexPt(theta, v)
                    }
                    "LEFT_WALL" -> {
                        // Left sector: u goes outer-to-inner (1..0), v goes top-to-bottom (-3*PI/4 .. -5*PI/4)
                        val theta = (-0.75 * Math.PI) - v * (0.5 * Math.PI)
                        evalVortexPt(theta, 1f - u)
                    }
                    else -> { // RIGHT_WALL
                        // Right sector: u goes inner-to-outer (0..1), v goes top-to-bottom (-PI/4 .. PI/4)
                        val theta = (-0.25 * Math.PI) + v * (0.5 * Math.PI)
                        evalVortexPt(theta, u)
                    }
                }
            }
        }

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (c in 0..cols) {
            for (r in 0..rows) {
                val p = gridPts[c][r]
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }
        }

        val boxW = max(32f, maxX - minX)
        val boxH = max(32f, maxY - minY)
        val nodeOffsets = mutableMapOf<String, Vec2>()
        for (c in 0..cols) {
            val baseX = minX + (c.toFloat() / cols.toFloat()) * boxW
            for (r in 0..rows) {
                val baseY = minY + (r.toFloat() / rows.toFloat()) * boxH
                val pt = gridPts[c][r]
                nodeOffsets["${c}_${r}"] = Vec2(
                    x = (pt.x - baseX) / boxW,
                    y = (pt.y - baseY) / boxH
                )
            }
        }

        return currentTransform.copy(
            posX = minX,
            posY = minY,
            width = boxW,
            height = boxH,
            rotation = 0f,
            perspective = currentTransform.perspective.copy(
                enabled = false,
                topLeftOffset = Vec2(),
                topRightOffset = Vec2(),
                bottomRightOffset = Vec2(),
                bottomLeftOffset = Vec2()
            ),
            mesh = currentTransform.mesh.copy(
                enabled = true,
                target = WarpTarget.LAYER,
                cols = cols,
                rows = rows,
                nodeOffsets = nodeOffsets,
                smoothness = 85f
            )
        )
    }

    /**
     * Dynamically projects a dragged layer's 4 corners (`TL, TR, BR, BL`) onto the active 3D plane
     * underneath its dragged center `(newPosX + width/2, newPosY + height/2)` when
     * [ThreeDPerspectiveGridState.constrainDragTo3DGrid] is enabled.
     */
    fun projectDraggedLayerOnto3DPlane(
        currentTransform: TransformState,
        newPosX: Float,
        newPosY: Float,
        threeDGrid: ThreeDPerspectiveGridState,
        abW: Float,
        abH: Float
    ): TransformState {
        val cx = (newPosX + currentTransform.width * 0.5f).coerceIn(0f, abW)
        val cy = (newPosY + currentTransform.height * 0.5f).coerceIn(0f, abH)
        val centerPt = Offset(cx, cy)

        val (innerQ, outerQ, focalCenter) = resolveInnerAndOuterQuads(threeDGrid, abW, abH)
        val iTL = innerQ[0]
        val iTR = innerQ[1]
        val iBR = innerQ[2]
        val iBL = innerQ[3]
        val oTL = Offset(outerQ[0].x.coerceIn(0f, abW), outerQ[0].y.coerceIn(0f, abH))
        val oTR = Offset(outerQ[1].x.coerceIn(0f, abW), outerQ[1].y.coerceIn(0f, abH))
        val oBR = Offset(outerQ[2].x.coerceIn(0f, abW), outerQ[2].y.coerceIn(0f, abH))
        val oBL = Offset(outerQ[3].x.coerceIn(0f, abW), outerQ[3].y.coerceIn(0f, abH))

        val planeId = hitTestActivePlane(centerPt, threeDGrid, innerQ, focalCenter)
        val planeQuad: List<Offset> = when (planeId) {
            "BACK_WALL" -> listOf(iTL, iTR, iBR, iBL)
            "FLOOR" -> listOf(iBL, iBR, oBR, oBL)
            "CEILING" -> listOf(oTL, oTR, iTR, iTL)
            "LEFT_WALL" -> listOf(oTL, iTL, iBL, oBL)
            "RIGHT_WALL" -> listOf(iTR, oTR, oBR, iBR)
            else -> listOf(iTL, iTR, iBR, iBL)
        }

        // Compute local normalized (u, v) of centerPt inside the plane's bounding box
        val pMinX = planeQuad.minOf { it.x }
        val pMaxX = planeQuad.maxOf { it.x }.coerceAtLeast(pMinX + 16f)
        val pMinY = planeQuad.minOf { it.y }
        val pMaxY = planeQuad.maxOf { it.y }.coerceAtLeast(pMinY + 16f)
        val pW = pMaxX - pMinX
        val pH = pMaxY - pMinY

        val uCenter = ((cx - pMinX) / pW).coerceIn(0.18f, 0.82f)
        val vCenter = ((cy - pMinY) / pH).coerceIn(0.18f, 0.82f)

        // Sub-patch span on the plane (keeps the layer proportional while gliding along the plane)
        val halfSpanU = 0.28f
        val halfSpanV = 0.28f
        val u0 = (uCenter - halfSpanU).coerceIn(0f, 0.85f)
        val u1 = (uCenter + halfSpanU).coerceIn(u0 + 0.12f, 1f)
        val v0 = (vCenter - halfSpanV).coerceIn(0f, 0.85f)
        val v1 = (vCenter + halfSpanV).coerceIn(v0 + 0.12f, 1f)

        fun bilerp(q: List<Offset>, u: Float, v: Float): Offset {
            val top = lerpOffset(q[0], q[1], u)
            val bot = lerpOffset(q[3], q[2], u)
            return lerpOffset(top, bot, v)
        }

        val patchQuad = listOf(
            bilerp(planeQuad, u0, v0),
            bilerp(planeQuad, u1, v0),
            bilerp(planeQuad, u1, v1),
            bilerp(planeQuad, u0, v1)
        )

        return applyPerspectiveQuadToTransform(currentTransform, patchQuad)
    }

    private fun hitTestActivePlane(
        pt: Offset,
        state: ThreeDPerspectiveGridState,
        innerQ: List<Offset>,
        focalCenter: Offset
    ): String {
        val iMinX = innerQ.minOf { it.x }
        val iMaxX = innerQ.maxOf { it.x }
        val iMinY = innerQ.minOf { it.y }
        val iMaxY = innerQ.maxOf { it.y }
        if (state.showBackWall && pt.x in iMinX..iMaxX && pt.y in iMinY..iMaxY) {
            return "BACK_WALL"
        }
        val dx = pt.x - focalCenter.x
        val dy = pt.y - focalCenter.y
        val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        return when {
            angleDeg in 45f..135f && state.showFloor -> "FLOOR"
            angleDeg in -135f..-45f && state.showCeiling -> "CEILING"
            (angleDeg > 135f || angleDeg < -135f) && state.showLeftWall -> "LEFT_WALL"
            angleDeg in -45f..45f && state.showRightWall -> "RIGHT_WALL"
            state.showFloor -> "FLOOR"
            state.showBackWall -> "BACK_WALL"
            state.showLeftWall -> "LEFT_WALL"
            state.showRightWall -> "RIGHT_WALL"
            else -> "CEILING"
        }
    }

    /**
     * Generates separate, independently fillable vector polygon (`LayerKind.BEZIER`) shape layers
     * for each visible 3D room plane (`Back Wall`, `Floor`, `Left Wall`, `Right Wall`, `Ceiling`).
     */
    fun buildEditablePlaneShapeLayers(
        state: ThreeDPerspectiveGridState,
        abW: Float,
        abH: Float
    ): List<LayerModel> {
        val (innerQ, outerQ, _) = resolveInnerAndOuterQuads(state, abW, abH)
        val iTL = innerQ[0]
        val iTR = innerQ[1]
        val iBR = innerQ[2]
        val iBL = innerQ[3]
        val oTL = Offset(outerQ[0].x.coerceIn(0f, abW), outerQ[0].y.coerceIn(0f, abH))
        val oTR = Offset(outerQ[1].x.coerceIn(0f, abW), outerQ[1].y.coerceIn(0f, abH))
        val oBR = Offset(outerQ[2].x.coerceIn(0f, abW), outerQ[2].y.coerceIn(0f, abH))
        val oBL = Offset(outerQ[3].x.coerceIn(0f, abW), outerQ[3].y.coerceIn(0f, abH))

        data class PlaneSpec(
            val name: String,
            val enabled: Boolean,
            val quad: List<Offset>,
            val fillArgb: Long
        )

        val baseFillArgb = state.planeFillColorArgb
        val fillOpacity = if (state.planeFillEnabled) state.planeFillOpacity.coerceIn(0.15f, 1f) else 0.78f

        val specs = listOf(
            PlaneSpec("3D Ceiling Plane", state.showCeiling, listOf(oTL, oTR, iTR, iTL), shadePlaneColorArgb(baseFillArgb, 0.72f)),
            PlaneSpec("3D Left Wall Plane", state.showLeftWall, listOf(oTL, iTL, iBL, oBL), shadePlaneColorArgb(baseFillArgb, 0.88f)),
            PlaneSpec("3D Right Wall Plane", state.showRightWall, listOf(iTR, oTR, oBR, iBR), shadePlaneColorArgb(baseFillArgb, 0.78f)),
            PlaneSpec("3D Floor Plane", state.showFloor, listOf(iBL, iBR, oBR, oBL), shadePlaneColorArgb(baseFillArgb, 0.65f)),
            PlaneSpec("3D Back Wall Plane", state.showBackWall, listOf(iTL, iTR, iBR, iBL), shadePlaneColorArgb(baseFillArgb, 1.08f))
        ).filter { it.enabled }

        return specs.map { spec ->
            val minX = spec.quad.minOf { it.x }
            val maxX = spec.quad.maxOf { it.x }
            val minY = spec.quad.minOf { it.y }
            val maxY = spec.quad.maxOf { it.y }
            val w = max(16f, maxX - minX)
            val h = max(16f, maxY - minY)

            // CRITICAL: BezierNode coordinates in BezierUtils.buildBezierPath are in LOCAL PIXELS (0..w, 0..h), NOT normalized 0..1!
            val nodes = spec.quad.mapIndexed { idx, pt ->
                val lx = (pt.x - minX).coerceIn(0f, w)
                val ly = (pt.y - minY).coerceIn(0f, h)
                val anchor = Vec2(lx, ly)
                BezierNode(
                    id = "pnode_${idx}",
                    point = anchor,
                    controlIn = anchor,
                    controlOut = anchor,
                    isSmooth = false
                )
            }

            LayerModel(
                id = "plane3d_${UUID.randomUUID().toString().take(6)}",
                name = spec.name,
                kind = LayerKind.BEZIER,
                bezierNodes = nodes,
                isPathClosed = true,
                isPathFilled = true,
                strokeThickness = state.strokeThicknessPx.coerceIn(1.5f, 5f),
                fill = FillStyle(
                    mode = FillMode.SOLID,
                    solidColorArgb = spec.fillArgb,
                    opacity = fillOpacity
                ),
                borderShadows = listOf(
                    BorderShadowItem(
                        id = "bs_${UUID.randomUUID().toString().take(5)}",
                        name = "Wireframe Edge",
                        itemKind = com.zenith.studio.data.models.BorderShadowKind.BORDER,
                        strokeEnabled = true,
                        strokeWidth = state.strokeThicknessPx.coerceIn(1.8f, 6f),
                        strokeColorArgb = state.gridColorArgb,
                        dropShadowEnabled = false
                    )
                ),
                transform = TransformState(
                    posX = minX,
                    posY = minY,
                    width = w,
                    height = h
                )
            )
        }
    }

    /**
     * Bakes the active 3D Perspective Cage wireframe into a full-resolution transparent [Bitmap]
     * using direct [AndroidCanvas] and [AndroidPaint] rendering so it works reliably across all
     * light and dark artboards when inserted as an editable `LayerKind.IMAGE` layer.
     */
    fun render3DGridToBitmap(
        state: ThreeDPerspectiveGridState,
        widthPx: Int,
        heightPx: Int
    ): Bitmap {
        val w = widthPx.coerceIn(128, 2048)
        val h = heightPx.coerceIn(128, 2048)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.TRANSPARENT)

        val paths = getOrBuildCagePaths(state, w.toFloat(), h.toFloat(), isInteracting = false)
        val canvas = AndroidCanvas(bmp)

        if (state.planeFillEnabled && state.planeFillOpacity > 0.01f) {
            val iTL = paths.innerQuad[0]
            val iTR = paths.innerQuad[1]
            val iBR = paths.innerQuad[2]
            val iBL = paths.innerQuad[3]
            val oTL = Offset(paths.outerQuad[0].x.coerceIn(0f, w.toFloat()), paths.outerQuad[0].y.coerceIn(0f, h.toFloat()))
            val oTR = Offset(paths.outerQuad[1].x.coerceIn(0f, w.toFloat()), paths.outerQuad[1].y.coerceIn(0f, h.toFloat()))
            val oBR = Offset(paths.outerQuad[2].x.coerceIn(0f, w.toFloat()), paths.outerQuad[2].y.coerceIn(0f, h.toFloat()))
            val oBL = Offset(paths.outerQuad[3].x.coerceIn(0f, w.toFloat()), paths.outerQuad[3].y.coerceIn(0f, h.toFloat()))
            val fillAlphaByte = (state.planeFillOpacity.coerceIn(0.05f, 0.95f) * 255f).roundToInt().coerceIn(0, 255)
            val planeQuads = listOf(
                Triple(state.showCeiling, listOf(oTL, oTR, iTR, iTL), 0.72f),
                Triple(state.showLeftWall, listOf(oTL, iTL, iBL, oBL), 0.88f),
                Triple(state.showRightWall, listOf(iTR, oTR, oBR, iBR), 0.78f),
                Triple(state.showFloor, listOf(iBL, iBR, oBR, oBL), 0.65f),
                Triple(state.showBackWall, listOf(iTL, iTR, iBR, iBL), 1.08f)
            )
            val fillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                style = AndroidPaint.Style.FILL
            }
            for ((visible, quad, mult) in planeQuads) {
                if (!visible) continue
                val shaded = shadePlaneColorArgb(state.planeFillColorArgb, mult).toInt()
                fillPaint.color = android.graphics.Color.argb(
                    fillAlphaByte,
                    android.graphics.Color.red(shaded),
                    android.graphics.Color.green(shaded),
                    android.graphics.Color.blue(shaded)
                )
                val androidPath = android.graphics.Path().apply {
                    moveTo(quad[0].x, quad[0].y)
                    lineTo(quad[1].x, quad[1].y)
                    lineTo(quad[2].x, quad[2].y)
                    lineTo(quad[3].x, quad[3].y)
                    close()
                }
                canvas.drawPath(androidPath, fillPaint)
            }
        }

        val baseColor = state.gridColorArgb.toInt()
        val r = android.graphics.Color.red(baseColor)
        val g = android.graphics.Color.green(baseColor)
        val b = android.graphics.Color.blue(baseColor)
        val baseOpacity = state.gridOpacity.coerceIn(0.15f, 1f)
        val strokeW = state.strokeThicknessPx.coerceIn(1.0f, 6f)

        val subPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.STROKE
            strokeCap = AndroidPaint.Cap.ROUND
            strokeJoin = AndroidPaint.Join.ROUND
            strokeWidth = strokeW
            color = android.graphics.Color.argb(
                ((baseOpacity * 0.72f).coerceIn(0.12f, 0.95f) * 255f).roundToInt(),
                r,
                g,
                b
            )
        }
        val primaryPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.STROKE
            strokeCap = AndroidPaint.Cap.ROUND
            strokeJoin = AndroidPaint.Join.ROUND
            strokeWidth = (strokeW * 1.4f).coerceAtMost(8f)
            color = android.graphics.Color.argb(
                ((baseOpacity * 0.96f).coerceIn(0.20f, 1.0f) * 255f).roundToInt(),
                r,
                g,
                b
            )
        }

        canvas.drawPath(paths.subdivisionGridPath.asAndroidPath(), subPaint)
        canvas.drawPath(paths.primaryStructurePath.asAndroidPath(), primaryPaint)
        return bmp
    }
}
