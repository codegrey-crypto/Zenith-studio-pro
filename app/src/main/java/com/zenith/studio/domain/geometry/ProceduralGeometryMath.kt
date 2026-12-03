package com.zenith.studio.domain.geometry

import android.graphics.Matrix
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Aspect-aware vector coordinate mapper and procedural curve utilities.
 * Uses actual layer pixel dimensions (`bounds.width`, `bounds.height`) so corner radii,
 * 45° chamfers, and notch depths remain geometrically proportional at any aspect ratio,
 * and normalizes final paths so `computeBounds()` maps 1:1 flush to `bounds`.
 */
class NormCanvas(val bounds: Rect) {
    val l: Float get() = bounds.left
    val t: Float get() = bounds.top
    val w: Float get() = bounds.width.coerceAtLeast(1f)
    val h: Float get() = bounds.height.coerceAtLeast(1f)
    val minDim: Float get() = min(w, h).coerceAtLeast(1f)
    val cxPx: Float get() = l + w * 0.5f
    val cyPx: Float get() = t + h * 0.5f
    val halfMinPx: Float get() = minDim * 0.5f

    /**
     * Converts an isotropic 0..100 length (relative to `min(width, height)`) into
     * normalized X or Y units so 45° chamfers, corner cuts, and notches remain
     * true 45° and circular regardless of `width / height` aspect ratio.
     */
    fun isoX(units: Float): Float = units * (minDim / w)
    fun isoY(units: Float): Float = units * (minDim / h)

    fun px(x: Float): Float = l + (x / 100f) * w
    fun py(y: Float): Float = t + (y / 100f) * h
    fun pt(x: Float, y: Float): Offset = Offset(px(x), py(y))

    /**
     * Aspect-ratio-safe radial point centered at `(cxPx, cyPx)` where `radiusPct` (`0..100`)
     * maps directly to `(radiusPct / 100f) * (min(width, height) / 2f)`.
     */
    fun radialPt(radiusPct: Float, angleRad: Float): Offset {
        val rPx = (radiusPct.coerceAtLeast(0f) / 100f) * halfMinPx
        return Offset(cxPx + rPx * cos(angleRad), cyPx + rPx * sin(angleRad))
    }

    /**
     * Pixel-space circle centered at `(cx, cy)` with pixel radius [radiusPx].
     */
    fun addCirclePx(path: Path, cx: Float, cy: Float, radiusPx: Float, ccw: Boolean = false) {
        val rad = max(0.25f, radiusPx)
        addEllipsePx(path, cx, cy, rad, rad, 0f, ccw)
    }

    /**
     * Pixel-space ellipse centered at `(cx, cy)` with pixel semi-axes `(rxPx, ryPx)` and rotation [rotDeg].
     */
    fun addEllipsePx(
        path: Path,
        cx: Float,
        cy: Float,
        rxPx: Float,
        ryPx: Float,
        rotDeg: Float = 0f,
        ccw: Boolean = false,
        steps: Int = 56
    ) {
        val rotRad = rotDeg * (PI.toFloat() / 180f)
        val cosR = cos(rotRad)
        val sinR = sin(rotRad)
        val safeRx = max(0.25f, rxPx)
        val safeRy = max(0.25f, ryPx)
        for (i in 0..steps) {
            val idx = if (ccw) (steps - i) else i
            val a = (idx.toFloat() / steps.toFloat()) * 2f * PI.toFloat()
            val ex = safeRx * cos(a)
            val ey = safeRy * sin(a)
            val x = cx + ex * cosR - ey * sinR
            val y = cy + ex * sinR + ey * cosR
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    fun moveTo(path: Path, x: Float, y: Float) {
        path.moveTo(px(x), py(y))
    }

    fun lineTo(path: Path, x: Float, y: Float) {
        path.lineTo(px(x), py(y))
    }

    fun quadTo(path: Path, x1: Float, y1: Float, x2: Float, y2: Float) {
        path.quadraticTo(px(x1), py(y1), px(x2), py(y2))
    }

    fun cubicTo(path: Path, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        path.cubicTo(px(x1), py(y1), px(x2), py(y2), px(x3), py(y3))
    }

    fun addCircle(path: Path, cx: Float, cy: Float, r: Float, ccw: Boolean = false) {
        val rad = max(0.2f, r)
        addEllipse(path, cx, cy, rad, rad, 0f, ccw)
    }

    fun addEllipse(
        path: Path,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        rotDeg: Float = 0f,
        ccw: Boolean = false,
        steps: Int = 48
    ) {
        val rotRad = rotDeg * (PI.toFloat() / 180f)
        val cosR = cos(rotRad)
        val sinR = sin(rotRad)
        for (i in 0..steps) {
            val idx = if (ccw) (steps - i) else i
            val a = (idx.toFloat() / steps.toFloat()) * 2f * PI.toFloat()
            val ex = rx * cos(a)
            val ey = ry * sin(a)
            val x = cx + ex * cosR - ey * sinR
            val y = cy + ex * sinR + ey * cosR
            if (i == 0) moveTo(path, x, y) else lineTo(path, x, y)
        }
        path.close()
    }

    fun addRect(path: Path, x: Float, y: Float, width: Float, height: Float, cornerRadius: Float = 0f) {
        val pts = listOf(
            Offset(x, y),
            Offset(x + width, y),
            Offset(x + width, y + height),
            Offset(x, y + height)
        )
        addPolygon(path, pts, cornerRadius)
    }

    /**
     * Adds a polygon with true pixel-space vertex filleting using the universal
     * [roundPolygonPath] quadratic Bézier vertex-chamfer algorithm so corner radii
     * never stretch into ellipses when `bounds.width != bounds.height` and never
     * self-intersect on sharp star/burst spikes.
     *
     * When [isPixelRadius] is true, [cornerRadius] is in direct pixel units (`0..2000 px`),
     * dynamically clamped to `min(distPrev * 0.5f, distNext * 0.5f)` per vertex.
     * When [isPixelRadius] is false, [cornerRadius] is in normalized 0..100 units scaled by [minDim].
     */
    fun addPolygon(
        path: Path,
        pts: List<Offset>,
        cornerRadius: Float = 0f,
        isPixelRadius: Boolean = false
    ) {
        if (pts.size < 3) return
        val pxPts = pts.map { pt(it.x, it.y) }
        val radiusPx = if (cornerRadius <= 0.05f) {
            0f
        } else if (isPixelRadius) {
            min(cornerRadius, minDim * 0.5f)
        } else {
            min((cornerRadius / 100f) * minDim, minDim * 0.5f)
        }
        roundPolygonPath(path = path, points = pxPts, radiusPx = radiusPx, closed = true)
    }

    /**
     * Adds a closed or open polygon already in pixel coordinates through the universal
     * vertex-fillet utility [roundPolygonPath].
     */
    fun addPixelPolygon(
        path: Path,
        ptsPx: List<Offset>,
        radiusPx: Float = 0f,
        closed: Boolean = true
    ) {
        roundPolygonPath(path = path, points = ptsPx, radiusPx = radiusPx, closed = closed)
    }

    /**
     * Smooth closed Catmull-Rom spline converted to cubic Bezier segments.
     */
    fun addSmoothClosed(path: Path, pts: List<Offset>, tension: Float = 0.22f) {
        val n = pts.size
        if (n < 3) return
        moveTo(path, pts[0].x, pts[0].y)
        for (i in 0 until n) {
            val p0 = pts[(i - 1 + n) % n]
            val p1 = pts[i]
            val p2 = pts[(i + 1) % n]
            val p3 = pts[(i + 2) % n]

            val cp1x = p1.x + (p2.x - p0.x) * tension
            val cp1y = p1.y + (p2.y - p0.y) * tension
            val cp2x = p2.x - (p3.x - p1.x) * tension
            val cp2y = p2.y - (p3.y - p1.y) * tension
            cubicTo(path, cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
        }
        path.close()
    }

    /**
     * Converts an open polyline in 0..100 coordinates into a closed vector ribbon
     * contour of [thickness] width so stroke/open shapes render with solid/gradient fills,
     * borders, drop shadows, 3D extrusion, and boolean operations.
     */
    fun addPolylineRibbon(
        path: Path,
        pts: List<Offset>,
        thickness: Float,
        taperStart: Float = 1f,
        taperEnd: Float = 1f,
        roundCaps: Boolean = true
    ) {
        if (pts.size < 2) return
        val halfW = max(0.6f, thickness * 0.5f)
        val leftPts = ArrayList<Offset>(pts.size)
        val rightPts = ArrayList<Offset>(pts.size)

        for (i in pts.indices) {
            val p = pts[i]
            val prev = if (i > 0) pts[i - 1] else pts[i]
            val next = if (i < pts.lastIndex) pts[i + 1] else pts[i]
            var tx = next.x - prev.x
            var ty = next.y - prev.y
            val len = hypot(tx, ty)
            if (len < 0.001f) {
                tx = 1f
                ty = 0f
            } else {
                tx /= len
                ty /= len
            }
            val nx = -ty
            val ny = tx
            val frac = if (pts.size > 1) i.toFloat() / (pts.size - 1).toFloat() else 0.5f
            val scale = taperStart + (taperEnd - taperStart) * frac
            val hw = max(0.25f, halfW * scale)
            leftPts.add(Offset(p.x + nx * hw, p.y + ny * hw))
            rightPts.add(Offset(p.x - nx * hw, p.y - ny * hw))
        }

        moveTo(path, leftPts[0].x, leftPts[0].y)
        for (i in 1 until leftPts.size) {
            lineTo(path, leftPts[i].x, leftPts[i].y)
        }
        val lastR = rightPts.last()
        if (roundCaps) {
            val endPt = pts.last()
            val lastL = leftPts.last()
            val dx = lastL.x - lastR.x
            val dy = lastL.y - lastR.y
            val capX = endPt.x - dy * 0.55f
            val capY = endPt.y + dx * 0.55f
            quadTo(path, capX, capY, lastR.x, lastR.y)
        } else {
            lineTo(path, lastR.x, lastR.y)
        }
        for (i in rightPts.lastIndex - 1 downTo 0) {
            lineTo(path, rightPts[i].x, rightPts[i].y)
        }
        if (roundCaps) {
            val startPt = pts.first()
            val firstL = leftPts.first()
            val firstR = rightPts.first()
            val dx = firstR.x - firstL.x
            val dy = firstR.y - firstL.y
            val capX = startPt.x - dy * 0.55f
            val capY = startPt.y + dx * 0.55f
            quadTo(path, capX, capY, firstL.x, firstL.y)
        }
        path.close()
    }

    fun addLineSegmentRibbon(
        path: Path,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        thickness: Float,
        roundCaps: Boolean = true
    ) {
        addPolylineRibbon(path, listOf(Offset(x1, y1), Offset(x2, y2)), thickness, 1f, 1f, roundCaps)
    }

    fun addArcRibbon(
        path: Path,
        cx: Float,
        cy: Float,
        r: Float,
        startDeg: Float,
        sweepDeg: Float,
        thickness: Float,
        steps: Int = 28
    ) {
        if (abs(sweepDeg) < 0.5f) return
        val pts = ArrayList<Offset>(steps + 1)
        for (i in 0..steps) {
            val deg = startDeg + sweepDeg * (i.toFloat() / steps.toFloat())
            val rad = deg * (PI.toFloat() / 180f)
            pts.add(Offset(cx + r * cos(rad), cy + r * sin(rad)))
        }
        addPolylineRibbon(path, pts, thickness)
    }

    companion object {
        /**
         * Universal pure-math vertex fillet utility (`svg-round-corners` quadratic Bézier
         * vertex-chamfer algorithm).
         *
         * Clamps `r` per vertex to `min(radiusPx, min(distPrev * 0.5f, distNext * 0.5f))`
         * and replaces each sharp vertex `P_i` with:
         * `L (P_i - u_prev * r) Q P_i (P_i + u_next * r)`.
         *
         * Zero dependencies, deterministic, and completely immune to self-intersection on
         * high-point stars, bursts, gears, arrows, and sharp badges.
         */
        fun roundPolygonPath(
            path: Path,
            points: List<Offset>,
            radiusPx: Float,
            closed: Boolean = true
        ) {
            val n = points.size
            if (n < 2) return
            if (radiusPx <= 0.05f || n < 3) {
                path.moveTo(points[0].x, points[0].y)
                for (i in 1 until n) {
                    path.lineTo(points[i].x, points[i].y)
                }
                if (closed) path.close()
                return
            }

            if (closed) {
                for (i in 0 until n) {
                    val prev = points[(i - 1 + n) % n]
                    val curr = points[i]
                    val next = points[(i + 1) % n]

                    val vPrevX = prev.x - curr.x
                    val vPrevY = prev.y - curr.y
                    val vNextX = next.x - curr.x
                    val vNextY = next.y - curr.y
                    val distPrev = hypot(vPrevX, vPrevY)
                    val distNext = hypot(vNextX, vNextY)

                    if (distPrev < 0.001f || distNext < 0.001f) {
                        if (i == 0) path.moveTo(curr.x, curr.y) else path.lineTo(curr.x, curr.y)
                        continue
                    }

                    val r = min(radiusPx, min(distPrev, distNext) * 0.5f)
                    val startX = curr.x + (vPrevX / distPrev) * r
                    val startY = curr.y + (vPrevY / distPrev) * r
                    val endX = curr.x + (vNextX / distNext) * r
                    val endY = curr.y + (vNextY / distNext) * r

                    if (i == 0) {
                        path.moveTo(startX, startY)
                    } else {
                        path.lineTo(startX, startY)
                    }
                    path.quadraticTo(curr.x, curr.y, endX, endY)
                }
                path.close()
            } else {
                path.moveTo(points[0].x, points[0].y)
                for (i in 1 until n - 1) {
                    val prev = points[i - 1]
                    val curr = points[i]
                    val next = points[i + 1]

                    val vPrevX = prev.x - curr.x
                    val vPrevY = prev.y - curr.y
                    val vNextX = next.x - curr.x
                    val vNextY = next.y - curr.y
                    val distPrev = hypot(vPrevX, vPrevY)
                    val distNext = hypot(vNextX, vNextY)

                    if (distPrev < 0.001f || distNext < 0.001f) {
                        path.lineTo(curr.x, curr.y)
                        continue
                    }

                    val r = min(radiusPx, min(distPrev, distNext) * 0.5f)
                    val startX = curr.x + (vPrevX / distPrev) * r
                    val startY = curr.y + (vPrevY / distPrev) * r
                    val endX = curr.x + (vNextX / distNext) * r
                    val endY = curr.y + (vNextY / distNext) * r

                    path.lineTo(startX, startY)
                    path.quadraticTo(curr.x, curr.y, endX, endY)
                }
                path.lineTo(points.last().x, points.last().y)
            }
        }

        fun pseudoRandom(seed: Int): Float {
            val x = sin(seed * 12.9898 + 78.233) * 43758.5453
            return (x - floor(x)).toFloat()
        }

        fun degToRad(deg: Float): Float = deg * (PI.toFloat() / 180f)

        /**
         * Normalizes [path] in-place so its exact geometric min/max bounds (`computeBounds()`)
         * map 1:1 flush to `(targetBounds.left, targetBounds.top, targetBounds.right, targetBounds.bottom)`
         * with zero internal viewBox margin.
         */
        fun normalizePathToFlushBounds(path: Path, targetBounds: Rect): Path {
            if (targetBounds.width <= 0.5f || targetBounds.height <= 0.5f) return path
            val androidPath = path.asAndroidPath()
            val rawBounds = com.zenith.studio.domain.rendering.ComposePaintCache.reusableBoundsRectF
            androidPath.computeBounds(rawBounds, true)
            val rawW = rawBounds.width()
            val rawH = rawBounds.height()
            if (rawW <= 0.001f || rawH <= 0.001f) return path

            val sx = targetBounds.width / rawW
            val sy = targetBounds.height / rawH
            val matrix = com.zenith.studio.domain.rendering.ComposePaintCache.reusableMatrix
            matrix.reset()
            matrix.postTranslate(-rawBounds.left, -rawBounds.top)
            matrix.postScale(sx, sy)
            matrix.postTranslate(targetBounds.left, targetBounds.top)
            androidPath.transform(matrix)
            return path
        }
    }
}
