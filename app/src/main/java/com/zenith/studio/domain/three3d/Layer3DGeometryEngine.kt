package com.zenith.studio.domain.three3d

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.os.Build
import android.util.LruCache
import com.zenith.studio.data.models.ThreeDBevelStyle
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.data.models.ThreeDLightItem
import com.zenith.studio.data.models.ThreeDMode
import com.zenith.studio.data.models.ThreeDShadowPosition
import com.zenith.studio.data.models.ThreeDSideColorMode
import com.zenith.studio.text3d.EarcutTriangulator
import com.zenith.studio.text3d.Point2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure geometric 3D mesh, offline studio-softbox PBR lighting, and unclipped cast-shadow engine
 * for any Zenith layer (vector shapes, Bezier paths, text glyphs, raster images, and groups).
 *
 * Transform authority contract:
 * - All geometry is normalized into centered layer-local coordinates `(0, 0)` prior to meshing
 *   and rasterization.
 * - Cached [Rendered3DLayer] entries store local padding `(padLeft, padTop, padRight, padBottom)`
 *   so 2D translation is an O(1) cache hit whose `drawLeft` / `drawTop` always lock 1:1 to the
 *   layer's live bounding box without detachment or mesh rebuilds.
 */
object Layer3DGeometryEngine {

    const val PART_FRONT = 0
    const val PART_SIDE = 1
    const val PART_BEVEL = 2
    const val PART_BACK = 3

    data class Contour2D(
        val points: List<Point2D>,
        val isHole: Boolean = false
    )

    data class Mesh3D(
        val vertices: FloatArray,
        val normals: FloatArray,
        val uvs: FloatArray,
        val partIds: IntArray,
        val indices: IntArray
    ) {
        val vertexCount: Int get() = vertices.size / 3
        val triangleCount: Int get() = indices.size / 3
        val isEmpty: Boolean get() = indices.size < 3
    }

    data class Rendered3DLayer(
        val bitmap: Bitmap,
        val drawLeft: Float,
        val drawTop: Float,
        val drawWidth: Float,
        val drawHeight: Float,
        val padLeft: Float = 0f,
        val padTop: Float = 0f,
        val padRight: Float = 0f,
        val padBottom: Float = 0f
    )

    private val renderCache = object : LruCache<String, Rendered3DLayer>(28) {
        override fun entryRemoved(
            evicted: Boolean,
            key: String?,
            oldValue: Rendered3DLayer?,
            newValue: Rendered3DLayer?
        ) {
            // Let GC reclaim old bitmaps safely without recycling while Compose may hold a frame ref.
        }
    }

    fun clearCache() {
        renderCache.evictAll()
    }

    /**
     * Applies a subtle non-zero default camera angle the first time a flat 2D layer enables
     * 3D (`Extrude`, `Inflate`, `Revolve`, or `Plane`) so depth, bevels, and PBR highlights are
     * immediately visible instead of looking dead-on flat.
     */
    fun applySmartDefaultTilt(
        state: ThreeDExtrusionState,
        targetMode: ThreeDMode = state.mode
    ): ThreeDExtrusionState {
        if (targetMode == ThreeDMode.OFF) {
            return state.copy(enabled = false, mode = ThreeDMode.OFF)
        }
        val isFlat = abs(state.rotateX) < 0.5f &&
            abs(state.rotateY) < 0.5f &&
            abs(state.rotateZ) < 0.5f
        if (!isFlat) {
            return state.copy(enabled = true, mode = targetMode)
        }
        return when (targetMode) {
            ThreeDMode.EXTRUDE, ThreeDMode.REVOLVE -> state.copy(
                enabled = true,
                mode = targetMode,
                rotateX = -20f,
                rotateY = 25f,
                rotateZ = 0f
            )
            ThreeDMode.INFLATE -> state.copy(
                enabled = true,
                mode = targetMode,
                rotateX = 22f,
                rotateY = 24f,
                rotateZ = -8f
            )
            ThreeDMode.PLANE -> state.copy(
                enabled = true,
                mode = targetMode,
                rotateX = -14f,
                rotateY = 18f,
                rotateZ = 0f
            )
            ThreeDMode.OFF -> state.copy(enabled = false, mode = ThreeDMode.OFF)
        }
    }

    /**
     * Smooth pillow/ellipsoid elevation profile for 3D Inflate:
     * `z(d) = volume * sqrt(1 - (1 - d)^2)` where `d in [0, 1]` is normalized interior SDF distance.
     */
    fun computeInflatePillowHeight(normalizedDist: Float, volume: Float): Float {
        val d = normalizedDist.coerceIn(0f, 1f)
        val v = volume.coerceIn(0f, 1.5f)
        val oneMinusD = 1f - d
        val profile = sqrt(max(0f, 1f - oneMinusD * oneMinusD))
        return v * profile
    }

    /**
     * Computes conservative auto-expanded padding around the layer bounds for viewport culling
     * and shadow estimation so extruded/inflated/revolved geometry and cast shadows never clip.
     */
    fun computeShadowCanvasPadding(
        state: ThreeDExtrusionState,
        boundsW: Float,
        boundsH: Float
    ): Float {
        val maxDim = max(boundsW, boundsH).coerceAtLeast(32f)
        val depthPad = when (state.effectiveMode()) {
            ThreeDMode.REVOLVE -> maxDim * 0.35f + state.revolveOffsetPx.coerceIn(0f, maxDim * 0.65f) * 1.15f
            ThreeDMode.INFLATE -> max(state.extrusionDepth * 0.65f, maxDim * 0.32f) * state.inflateVolume.coerceIn(0.1f, 1.3f)
            else -> state.extrusionDepth.coerceIn(0f, 300f) * 0.95f
        }
        val rotRad = Math.toRadians(max(abs(state.rotateX), abs(state.rotateY)).coerceIn(0f, 85f).toDouble())
        val rotPad = maxDim * sin(rotRad).toFloat() * 0.42f
        val shadowPad = if (state.shadowsEnabled) {
            (state.shadowDistancePx.coerceIn(0f, 200f) + state.shadowSoftness.coerceIn(0f, 1f) * 52f + maxDim * 0.24f) *
                state.shadowBoundsExpansion.coerceIn(1f, 2.5f)
        } else 0f
        return (28f + depthPad + rotPad + shadowPad).coerceIn(28f, maxDim * 2.0f + 280f)
    }

    /**
     * Extracts clean closed 2D contours from an Android [Path], preserving exact sharp corners
     * while adaptively subdividing curves smoothly via Skia `Path.approximate` on API 26+.
     */
    fun extractContoursFromPath(
        path: Path,
        maxPointsPerContour: Int = 112
    ): List<Contour2D> {
        val rawPolys = mutableListOf<List<Point2D>>()
        val pm = PathMeasure(path, false)
        var contourGuard = 0
        do {
            val len = pm.length
            if (len > 1.5f) {
                val pts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    extractContourAdaptiveApi26(pm, len, maxPointsPerContour)
                } else {
                    extractContourUniformFallback(pm, len, maxPointsPerContour)
                }
                if (pts.size >= 3 && abs(signedArea(pts)) > 4f) {
                    rawPolys.add(pts)
                }
            }
            contourGuard++
        } while (pm.nextContour() && contourGuard < 128)

        if (rawPolys.isEmpty()) return emptyList()
        return classifyOuterAndHoleContours(rawPolys)
    }

    private fun extractContourAdaptiveApi26(
        pm: PathMeasure,
        len: Float,
        maxPointsPerContour: Int
    ): List<Point2D> {
        val sub = Path()
        if (!pm.getSegment(0f, len, sub, true)) {
            return extractContourUniformFallback(pm, len, maxPointsPerContour)
        }
        val approx = sub.approximate(0.65f)
        val raw = ArrayList<Point2D>(approx.size / 3)
        var idx = 0
        while (idx + 2 < approx.size) {
            val px = approx[idx + 1]
            val py = approx[idx + 2]
            if (px.isFinite() && py.isFinite()) {
                val pt = Point2D(px, py)
                if (raw.isEmpty() || hypot(pt.x - raw.last().x, pt.y - raw.last().y) > 0.65f) {
                    raw.add(pt)
                }
            }
            idx += 3
        }
        if (raw.size >= 3 && hypot(raw.first().x - raw.last().x, raw.first().y - raw.last().y) < 0.75f) {
            raw.removeAt(raw.lastIndex)
        }
        if (raw.size < 3) return extractContourUniformFallback(pm, len, maxPointsPerContour)
        return simplifyOrCapContour(raw, maxPointsPerContour)
    }

    private fun extractContourUniformFallback(
        pm: PathMeasure,
        len: Float,
        maxPointsPerContour: Int
    ): List<Point2D> {
        val pos = FloatArray(2)
        val sampleCount = (len / 5f).roundToInt().coerceIn(16, maxPointsPerContour)
        val pts = ArrayList<Point2D>(sampleCount)
        for (i in 0 until sampleCount) {
            val dist = (i.toFloat() / sampleCount.toFloat()) * len
            if (pm.getPosTan(dist, pos, null)) {
                val pt = Point2D(pos[0], pos[1])
                if (pts.isEmpty() || hypot(pt.x - pts.last().x, pt.y - pts.last().y) > 0.65f) {
                    pts.add(pt)
                }
            }
        }
        if (pts.size >= 3 && hypot(pts.first().x - pts.last().x, pts.first().y - pts.last().y) < 0.75f) {
            pts.removeAt(pts.lastIndex)
        }
        return pts
    }

    private fun simplifyOrCapContour(raw: List<Point2D>, maxPts: Int): List<Point2D> {
        if (raw.size <= maxPts) return removeNearlyCollinear(raw)
        val cleaned = removeNearlyCollinear(raw)
        if (cleaned.size <= maxPts) return cleaned
        val step = cleaned.size.toFloat() / maxPts.toFloat()
        val out = ArrayList<Point2D>(maxPts)
        var acc = 0f
        while (out.size < maxPts && acc.toInt() < cleaned.size) {
            out.add(cleaned[acc.toInt()])
            acc += step
        }
        return out
    }

    private fun removeNearlyCollinear(pts: List<Point2D>): List<Point2D> {
        if (pts.size <= 4) return pts
        val n = pts.size
        val out = ArrayList<Point2D>(n)
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val cur = pts[i]
            val next = pts[(i + 1) % n]
            val ax = cur.x - prev.x
            val ay = cur.y - prev.y
            val bx = next.x - cur.x
            val by = next.y - cur.y
            val la = hypot(ax, ay)
            val lb = hypot(bx, by)
            if (la < 0.2f || lb < 0.2f) continue
            val cross = abs(ax * by - ay * bx) / (la * lb)
            val dot = (ax * bx + ay * by) / (la * lb)
            // Keep vertices with meaningful turn or long span
            if (cross > 0.008f || dot < 0.995f || (la > 24f && lb > 24f)) {
                out.add(cur)
            }
        }
        return if (out.size >= 3) out else pts
    }

    /**
     * Extracts an outer silhouette contour from a raster [Bitmap]'s alpha channel so raster
     * images can be extruded, inflated, or revolved in true 3D.
     */
    fun extractAlphaContoursFromBitmap(bitmap: Bitmap, alphaThreshold: Int = 28): List<Contour2D> {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 2 || h < 2) return emptyList()
        val gw = min(64, w)
        val gh = min(64, h)
        val mask = BooleanArray(gw * gh)
        var anyOpaque = false
        var allOpaque = true
        for (gy in 0 until gh) {
            val sy = ((gy + 0.5f) * h / gh).toInt().coerceIn(0, h - 1)
            for (gx in 0 until gw) {
                val sx = ((gx + 0.5f) * w / gw).toInt().coerceIn(0, w - 1)
                val a = Color.alpha(bitmap.getPixel(sx, sy))
                if (a >= alphaThreshold) {
                    mask[gy * gw + gx] = true
                    anyOpaque = true
                } else {
                    allOpaque = false
                }
            }
        }
        if (!anyOpaque || allOpaque) {
            return listOf(
                Contour2D(
                    listOf(
                        Point2D(0f, 0f),
                        Point2D(w.toFloat(), 0f),
                        Point2D(w.toFloat(), h.toFloat()),
                        Point2D(0f, h.toFloat())
                    ),
                    isHole = false
                )
            )
        }
        var cx = 0f
        var cy = 0f
        var count = 0
        for (gy in 0 until gh) {
            for (gx in 0 until gw) {
                if (mask[gy * gw + gx]) {
                    cx += gx + 0.5f
                    cy += gy + 0.5f
                    count++
                }
            }
        }
        cx /= count.coerceAtLeast(1)
        cy /= count.coerceAtLeast(1)
        val rays = 56
        val maxR = hypot(gw.toFloat(), gh.toFloat())
        val pts = ArrayList<Point2D>(rays)
        val scaleX = w.toFloat() / gw.toFloat()
        val scaleY = h.toFloat() / gh.toFloat()
        for (i in 0 until rays) {
            val ang = (2.0 * PI * i / rays).toFloat()
            val dx = cos(ang)
            val dy = sin(ang)
            var hitR = 1f
            var r = maxR
            while (r >= 0.5f) {
                val gx = (cx + dx * r).toInt()
                val gy = (cy + dy * r).toInt()
                if (gx in 0 until gw && gy in 0 until gh && mask[gy * gw + gx]) {
                    hitR = r + 0.5f
                    break
                }
                r -= 0.75f
            }
            pts.add(
                Point2D(
                    ((cx + dx * hitR) * scaleX).coerceIn(0f, w.toFloat()),
                    ((cy + dy * hitR) * scaleY).coerceIn(0f, h.toFloat())
                )
            )
        }
        return listOf(Contour2D(ensureWinding(pts, wantCcwYUp = true), isHole = false))
    }

    fun buildMeshForMode(
        contours: List<Contour2D>,
        bounds: RectF,
        state: ThreeDExtrusionState,
        isInteracting: Boolean = false
    ): Mesh3D {
        if (contours.isEmpty() || bounds.width() < 1f || bounds.height() < 1f) {
            return Mesh3D(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0), IntArray(0))
        }
        return when (state.effectiveMode()) {
            ThreeDMode.OFF -> Mesh3D(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0), IntArray(0))
            ThreeDMode.PLANE -> buildPlaneMesh(contours, bounds)
            ThreeDMode.EXTRUDE -> buildExtrudeMesh(contours, bounds, state)
            ThreeDMode.INFLATE -> buildInflateMesh(contours, bounds, state, gridResolution = if (isInteracting) 24 else 36)
            ThreeDMode.REVOLVE -> buildRevolveMesh(contours, bounds, state, radialSegmentsCap = if (isInteracting) 26 else 44)
        }
    }

    fun buildPlaneMesh(contours: List<Contour2D>, bounds: RectF): Mesh3D {
        val builder = MeshBuilder(bounds)
        val groups = groupContoursWithHoles(contours)
        for ((outer, holes) in groups) {
            val (verts, tris) = EarcutTriangulator.triangulate(outer, holes)
            val baseIdx = builder.vertexCount
            for (p in verts) {
                builder.addVertex(p.x, p.y, 0f, 0f, 0f, 1f, PART_FRONT)
            }
            for (i in tris.indices step 3) {
                builder.addTriangle(baseIdx + tris[i], baseIdx + tris[i + 1], baseIdx + tris[i + 2])
            }
        }
        return builder.build()
    }

    fun buildExtrudeMesh(
        contours: List<Contour2D>,
        bounds: RectF,
        state: ThreeDExtrusionState
    ): Mesh3D {
        val builder = MeshBuilder(bounds)
        val depth = state.extrusionDepth.coerceIn(1f, 300f)
        val halfD = depth * 0.5f
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val twistRad = Math.toRadians(state.twistDeg.coerceIn(-360f, 360f).toDouble()).toFloat()
        val taperEnd = state.taper.coerceIn(0.15f, 2.0f)

        val bevelEnabled = state.bevelStyle != ThreeDBevelStyle.NONE &&
            state.bevelWidth > 0.25f && state.bevelHeight > 0.25f
        val maxBevel = min(bounds.width(), bounds.height()) * 0.14f
        val bW = if (bevelEnabled) state.bevelWidth.coerceIn(0.5f, min(28f, maxBevel)) else 0f
        val bH = if (bevelEnabled) state.bevelHeight.coerceIn(0.5f, min(depth * 0.35f, 28f)) else 0f

        val groups = groupContoursWithHoles(contours)

        // 1. Front & Back caps (flat crisp normals)
        if (state.capSolid) {
            for ((outer, holes) in groups) {
                val frontOuter = if (bevelEnabled) insetPolygon(outer, bW) else outer
                val frontHoles = if (bevelEnabled) holes.map { insetPolygon(it, -bW * 0.6f) } else holes
                val (fVerts, fTris) = EarcutTriangulator.triangulate(frontOuter, frontHoles)
                val frontBase = builder.vertexCount
                for (p in fVerts) {
                    builder.addVertex(p.x, p.y, halfD, 0f, 0f, 1f, PART_FRONT)
                }
                for (i in fTris.indices step 3) {
                    builder.addTriangle(frontBase + fTris[i], frontBase + fTris[i + 1], frontBase + fTris[i + 2])
                }

                val (bVerts, bTris) = EarcutTriangulator.triangulate(outer, holes)
                val backBase = builder.vertexCount
                for (p in bVerts) {
                    val (tx, ty) = applyTwistAndTaper(p.x, p.y, cx, cy, twistRad, taperEnd)
                    builder.addVertex(tx, ty, -halfD, 0f, 0f, -1f, PART_BACK)
                }
                for (i in bTris.indices step 3) {
                    builder.addTriangle(backBase + bTris[i], backBase + bTris[i + 2], backBase + bTris[i + 1])
                }
            }
        }

        // 2. Bevel profile rings + extruded side walls with crease-aware smooth normals
        val bevelSteps = if (!bevelEnabled) 0 else when (state.bevelStyle) {
            ThreeDBevelStyle.CLASSIC -> 1
            ThreeDBevelStyle.ROUND, ThreeDBevelStyle.CONCAVE -> 4
            ThreeDBevelStyle.STEP -> 2
            ThreeDBevelStyle.NONE -> 0
        }
        val sideSlices = if (abs(twistRad) > 0.02f || abs(taperEnd - 1f) > 0.02f) 8 else 2

        for (contour in contours) {
            val pts = contour.points
            val n = pts.size
            if (n < 3) continue
            val insetSign = if (contour.isHole) -1f else 1f
            val rings = ArrayList<Triple<List<Point2D>, Float, Int>>()

            if (bevelEnabled) {
                for (s in 0..bevelSteps) {
                    val t = s.toFloat() / bevelSteps.toFloat()
                    val (insetFrac, zFrac) = when (state.bevelStyle) {
                        ThreeDBevelStyle.ROUND -> (cos(t * PI * 0.5).toFloat()) to (1f - sin(t * PI * 0.5).toFloat())
                        ThreeDBevelStyle.CONCAVE -> (1f - sin(t * PI * 0.5).toFloat()) to (cos(t * PI * 0.5).toFloat())
                        ThreeDBevelStyle.STEP -> (if (s == 0) 1f else if (s == 1) 0.5f else 0f) to (if (s < 2) 1f else 0f)
                        else -> (1f - t) to (1f - t)
                    }
                    val ringPts = insetPolygon(pts, bW * insetFrac * insetSign)
                    val zVal = (halfD - bH) + bH * zFrac
                    rings.add(Triple(ringPts, zVal, PART_BEVEL))
                }
            } else {
                rings.add(Triple(pts, halfD, PART_SIDE))
            }

            val sideTopZ = halfD - bH
            val sideBotZ = -halfD
            for (s in 1..sideSlices) {
                val frac = s.toFloat() / sideSlices.toFloat()
                val zVal = sideTopZ + (sideBotZ - sideTopZ) * frac
                val curTwist = twistRad * frac
                val curScale = 1f + (taperEnd - 1f) * frac
                val ringPts = pts.map { p ->
                    val (tx, ty) = applyTwistAndTaper(p.x, p.y, cx, cy, curTwist, curScale)
                    Point2D(tx, ty)
                }
                rings.add(Triple(ringPts, zVal, PART_SIDE))
            }

            val ringCount = rings.size
            for (r in 0 until ringCount - 1) {
                val (r0, z0, _) = rings[r]
                val (r1, z1, partId) = rings[r + 1]
                val vTop = ((halfD - z0) / depth.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val vBot = ((halfD - z1) / depth.coerceAtLeast(1f)).coerceIn(0f, 1f)

                // Precompute per-edge outward normals for this strip so curved edges get smooth
                // Phong interpolation while sharp polygon corners keep crisp crease normals.
                val edgeNormals = Array(n) { i ->
                    val j = (i + 1) % n
                    computeQuadNormal(
                        r0[i].x, r0[i].y, z0,
                        r0[j].x, r0[j].y, z0,
                        r1[i].x, r1[i].y, z1,
                        flip = contour.isHole
                    )
                }

                for (i in 0 until n) {
                    val j = (i + 1) % n
                    val prevEdge = (i - 1 + n) % n
                    val nextEdge = j
                    val curN = edgeNormals[i]
                    val prevN = edgeNormals[prevEdge]
                    val nextN = edgeNormals[nextEdge]

                    val nStart = if (dot3(curN, prevN) > 0.72f) {
                        normalize3(curN.first + prevN.first, curN.second + prevN.second, curN.third + prevN.third)
                    } else curN
                    val nEnd = if (dot3(curN, nextN) > 0.72f) {
                        normalize3(curN.first + nextN.first, curN.second + nextN.second, curN.third + nextN.third)
                    } else curN

                    val u0 = i.toFloat() / n.toFloat()
                    val u1 = (i + 1).toFloat() / n.toFloat()
                    val p00 = r0[i]
                    val p01 = r0[j]
                    val p10 = r1[i]
                    val p11 = r1[j]
                    val base = builder.vertexCount
                    builder.addVertexWithUv(p00.x, p00.y, z0, nStart.first, nStart.second, nStart.third, u0, vTop, partId)
                    builder.addVertexWithUv(p01.x, p01.y, z0, nEnd.first, nEnd.second, nEnd.third, u1, vTop, partId)
                    builder.addVertexWithUv(p11.x, p11.y, z1, nEnd.first, nEnd.second, nEnd.third, u1, vBot, partId)
                    builder.addVertexWithUv(p10.x, p10.y, z1, nStart.first, nStart.second, nStart.third, u0, vBot, partId)
                    builder.addTriangle(base, base + 1, base + 2)
                    builder.addTriangle(base, base + 2, base + 3)
                }
            }
        }
        return builder.build()
    }

    /**
     * Builds a smooth volumetric pillow-inflated 3D mesh using an interior Signed Distance Field
     * with contour-snapped silhouette vertices so the inflated shape stays razor-clean, centered,
     * and free of grid-cell overhangs.
     */
    fun buildInflateMesh(
        contours: List<Contour2D>,
        bounds: RectF,
        state: ThreeDExtrusionState,
        gridResolution: Int = 34
    ): Mesh3D {
        val builder = MeshBuilder(bounds)
        val w = bounds.width().coerceAtLeast(4f)
        val h = bounds.height().coerceAtLeast(4f)
        val depth = state.extrusionDepth.coerceIn(6f, 260f)
        val volume = state.inflateVolume.coerceIn(0.05f, 1.25f)
        val cols = gridResolution.coerceIn(18, 42)
        val rows = gridResolution.coerceIn(18, 42)
        val cellW = w / cols
        val cellH = h / rows

        val totalVerts = (cols + 1) * (rows + 1)
        val inside = BooleanArray(totalVerts)
        val sdf = FloatArray(totalVerts)
        val snappedX = FloatArray(totalVerts)
        val snappedY = FloatArray(totalVerts)
        val rimOutX = FloatArray(totalVerts)
        val rimOutY = FloatArray(totalVerts)
        var maxDist = 0.001f

        for (r in 0..rows) {
            val py = bounds.top + r * cellH
            for (c in 0..cols) {
                val px = bounds.left + c * cellW
                val idx = r * (cols + 1) + c
                snappedX[idx] = px
                snappedY[idx] = py
                val isIn = pointInsideContours(px, py, contours)
                inside[idx] = isIn
                if (isIn) {
                    val d = minDistanceToContours(px, py, contours)
                    sdf[idx] = d
                    if (d > maxDist) maxDist = d
                }
            }
        }

        // Snap outside boundary-adjacent vertices onto the exact contour curve so silhouette is crisp
        for (r in 0..rows) {
            val py = bounds.top + r * cellH
            for (c in 0..cols) {
                val idx = r * (cols + 1) + c
                if (inside[idx]) continue
                val hasInsideNeighbor =
                    (c > 0 && inside[idx - 1]) || (c < cols && inside[idx + 1]) ||
                        (r > 0 && inside[idx - (cols + 1)]) || (r < rows && inside[idx + (cols + 1)]) ||
                        (c > 0 && r > 0 && inside[idx - (cols + 1) - 1]) ||
                        (c < cols && r > 0 && inside[idx - (cols + 1) + 1]) ||
                        (c > 0 && r < rows && inside[idx + (cols + 1) - 1]) ||
                        (c < cols && r < rows && inside[idx + (cols + 1) + 1])
                if (hasInsideNeighbor) {
                    val px = bounds.left + c * cellW
                    val (cxPt, cyPt) = closestPointOnContours(px, py, contours)
                    snappedX[idx] = cxPt
                    snappedY[idx] = cyPt
                    val ox = px - cxPt
                    val oy = py - cyPt
                    val ol = hypot(ox, oy).coerceAtLeast(0.001f)
                    rimOutX[idx] = ox / ol
                    rimOutY[idx] = oy / ol
                }
            }
        }

        val zFront = FloatArray(totalVerts)
        val maxElevation = max(depth * 0.58f, min(w, h) * 0.24f) * volume
        for (i in zFront.indices) {
            if (inside[i]) {
                val normD = (sdf[i] / maxDist).coerceIn(0f, 1f)
                zFront[i] = computeInflatePillowHeight(normD, 1f) * maxElevation
            }
        }

        // Front pillow surface with smooth finite-difference + rim normals
        val frontMap = IntArray(totalVerts) { -1 }
        for (r in 0..rows) {
            for (c in 0..cols) {
                val idx = r * (cols + 1) + c
                val hasInsideNeighbor = inside[idx] ||
                    (c > 0 && inside[idx - 1]) || (c < cols && inside[idx + 1]) ||
                    (r > 0 && inside[idx - (cols + 1)]) || (r < rows && inside[idx + (cols + 1)]) ||
                    (c > 0 && r > 0 && inside[idx - (cols + 1) - 1]) ||
                    (c < cols && r > 0 && inside[idx - (cols + 1) + 1]) ||
                    (c > 0 && r < rows && inside[idx + (cols + 1) - 1]) ||
                    (c < cols && r < rows && inside[idx + (cols + 1) + 1])
                if (!hasInsideNeighbor) continue

                val (nx, ny, nz) = if (!inside[idx]) {
                    normalize3(rimOutX[idx] * 0.88f, rimOutY[idx] * 0.88f, 0.46f)
                } else {
                    val zl = if (c > 0) zFront[idx - 1] else 0f
                    val zr = if (c < cols) zFront[idx + 1] else 0f
                    val zu = if (r > 0) zFront[idx - (cols + 1)] else 0f
                    val zd = if (r < rows) zFront[idx + (cols + 1)] else 0f
                    val dzdx = (zr - zl) / (2f * cellW)
                    val dzdy = (zd - zu) / (2f * cellH)
                    normalize3(-dzdx, -dzdy, 1f)
                }
                frontMap[idx] = builder.vertexCount
                builder.addVertex(snappedX[idx], snappedY[idx], zFront[idx], nx, ny, nz, PART_FRONT)
            }
        }

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val i00 = r * (cols + 1) + c
                val i10 = i00 + 1
                val i01 = i00 + (cols + 1)
                val i11 = i01 + 1
                if (!inside[i00] && !inside[i10] && !inside[i01] && !inside[i11]) continue
                val v00 = frontMap[i00]
                val v10 = frontMap[i10]
                val v01 = frontMap[i01]
                val v11 = frontMap[i11]
                if (v00 >= 0 && v10 >= 0 && v11 >= 0 && v01 >= 0) {
                    builder.addTriangle(v00, v10, v11)
                    builder.addTriangle(v00, v11, v01)
                }
            }
        }

        // Optional back-side mirror pillow (inflateBothSides)
        if (state.inflateBothSides) {
            val backMap = IntArray(totalVerts) { -1 }
            for (r in 0..rows) {
                for (c in 0..cols) {
                    val idx = r * (cols + 1) + c
                    if (frontMap[idx] < 0) continue
                    val (nx, ny, nz) = if (!inside[idx]) {
                        normalize3(rimOutX[idx] * 0.88f, rimOutY[idx] * 0.88f, -0.46f)
                    } else {
                        val zl = if (c > 0) zFront[idx - 1] else 0f
                        val zr = if (c < cols) zFront[idx + 1] else 0f
                        val zu = if (r > 0) zFront[idx - (cols + 1)] else 0f
                        val zd = if (r < rows) zFront[idx + (cols + 1)] else 0f
                        val dzdx = (zr - zl) / (2f * cellW)
                        val dzdy = (zd - zu) / (2f * cellH)
                        normalize3(-dzdx, -dzdy, -1f)
                    }
                    backMap[idx] = builder.vertexCount
                    builder.addVertex(snappedX[idx], snappedY[idx], -zFront[idx], nx, ny, nz, PART_BACK)
                }
            }
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val i00 = r * (cols + 1) + c
                    val i10 = i00 + 1
                    val i01 = i00 + (cols + 1)
                    val i11 = i01 + 1
                    val v00 = backMap[i00]
                    val v10 = backMap[i10]
                    val v01 = backMap[i01]
                    val v11 = backMap[i11]
                    if (v00 >= 0 && v10 >= 0 && v11 >= 0 && v01 >= 0) {
                        builder.addTriangle(v00, v11, v10)
                        builder.addTriangle(v00, v01, v11)
                    }
                }
            }
        }
        return builder.build()
    }

    /**
     * Builds a centered, bounds-normalized 3D lathe revolution mesh around the layer's vertical
     * center axis with smooth cylindrical vertex normals, `PART_FRONT` color/texture inheritance,
     * and solid start/end caps for partial revolutions.
     */
    fun buildRevolveMesh(
        contours: List<Contour2D>,
        bounds: RectF,
        state: ThreeDExtrusionState,
        radialSegmentsCap: Int = 44
    ): Mesh3D {
        val builder = MeshBuilder(bounds)
        val w = bounds.width().coerceAtLeast(4f)
        val h = bounds.height().coerceAtLeast(4f)
        val centerX = bounds.centerX()
        val totalAngleDeg = state.revolveAngleDeg.coerceIn(15f, 360f)
        val totalAngleRad = Math.toRadians(totalAngleDeg.toDouble()).toFloat()
        val segments = ((totalAngleDeg / 360f) * radialSegmentsCap.toFloat()).roundToInt().coerceIn(10, radialSegmentsCap)
        val extraOffset = state.revolveOffsetPx.coerceIn(0f, w * 0.65f)

        for (contour in contours) {
            val pts = contour.points
            val n = pts.size
            if (n < 3) continue

            // Map contour horizontal span cleanly to [extraOffset, w * 0.5f + extraOffset]
            // so at revolveOffsetPx == 0 the revolved 3D lathe fits 1:1 inside bounds.width().
            val radii = FloatArray(n) { i ->
                val normX = ((pts[i].x - bounds.left) / w).coerceIn(0f, 1f)
                (normX * (w * 0.5f) + extraOffset).coerceAtLeast(0.5f)
            }

            // Compute smooth 2D profile normals (outward in (r, y) plane)
            val edgeNr = FloatArray(n)
            val edgeNy = FloatArray(n)
            val flipSign = if (contour.isHole) -1f else 1f
            for (i in 0 until n) {
                val j = (i + 1) % n
                val dr = radii[j] - radii[i]
                val dy = pts[j].y - pts[i].y
                val len = hypot(dr, dy).coerceAtLeast(0.0001f)
                // Outward perpendicular to (dr, dy) for CCW Y-down contour
                edgeNr[i] = (dy / len) * flipSign
                edgeNy[i] = (-dr / len) * flipSign
            }

            val stepRad = totalAngleRad / segments.toFloat()
            for (s in 0 until segments) {
                val a0 = s * stepRad
                val a1 = (s + 1) * stepRad
                val cos0 = cos(a0)
                val sin0 = sin(a0)
                val cos1 = cos(a1)
                val sin1 = sin(a1)
                val u0 = s.toFloat() / segments.toFloat()
                val u1 = (s + 1).toFloat() / segments.toFloat()

                for (i in 0 until n) {
                    val j = (i + 1) % n
                    val prevEdge = (i - 1 + n) % n
                    val nextEdge = j

                    val dotPrev = edgeNr[i] * edgeNr[prevEdge] + edgeNy[i] * edgeNy[prevEdge]
                    val dotNext = edgeNr[i] * edgeNr[nextEdge] + edgeNy[i] * edgeNy[nextEdge]

                    val (nr0, ny0) = if (dotPrev > 0.72f) {
                        val sr = edgeNr[i] + edgeNr[prevEdge]
                        val sy = edgeNy[i] + edgeNy[prevEdge]
                        val sl = hypot(sr, sy).coerceAtLeast(0.0001f)
                        (sr / sl) to (sy / sl)
                    } else edgeNr[i] to edgeNy[i]

                    val (nr1, ny1) = if (dotNext > 0.72f) {
                        val sr = edgeNr[i] + edgeNr[nextEdge]
                        val sy = edgeNy[i] + edgeNy[nextEdge]
                        val sl = hypot(sr, sy).coerceAtLeast(0.0001f)
                        (sr / sl) to (sy / sl)
                    } else edgeNr[i] to edgeNy[i]

                    val r0 = radii[i]
                    val r1 = radii[j]
                    val y0 = pts[i].y
                    val y1 = pts[j].y
                    val v0 = ((y0 - bounds.top) / h).coerceIn(0f, 1f)
                    val v1 = ((y1 - bounds.top) / h).coerceIn(0f, 1f)

                    val x00 = centerX + r0 * cos0
                    val z00 = r0 * sin0
                    val x01 = centerX + r0 * cos1
                    val z01 = r0 * sin1
                    val x10 = centerX + r1 * cos0
                    val z10 = r1 * sin0
                    val x11 = centerX + r1 * cos1
                    val z11 = r1 * sin1

                    val n00 = normalize3(nr0 * cos0, ny0, nr0 * sin0)
                    val n01 = normalize3(nr0 * cos1, ny0, nr0 * sin1)
                    val n10 = normalize3(nr1 * cos0, ny1, nr1 * sin0)
                    val n11 = normalize3(nr1 * cos1, ny1, nr1 * sin1)

                    val base = builder.vertexCount
                    builder.addVertexWithUv(x00, y0, z00, n00.first, n00.second, n00.third, u0, v0, PART_FRONT)
                    builder.addVertexWithUv(x01, y0, z01, n01.first, n01.second, n01.third, u1, v0, PART_FRONT)
                    builder.addVertexWithUv(x11, y1, z11, n11.first, n11.second, n11.third, u1, v1, PART_FRONT)
                    builder.addVertexWithUv(x10, y1, z10, n10.first, n10.second, n10.third, u0, v1, PART_FRONT)
                    builder.addTriangle(base, base + 1, base + 2)
                    builder.addTriangle(base, base + 2, base + 3)
                }
            }
        }

        // Solid cross-section caps for partial revolutions (< 358°)
        if (totalAngleDeg < 358f && state.capSolid) {
            val groups = groupContoursWithHoles(contours)
            val cosEnd = cos(totalAngleRad)
            val sinEnd = sin(totalAngleRad)
            for ((outer, holes) in groups) {
                val (verts, tris) = EarcutTriangulator.triangulate(outer, holes)
                // Start slice cap (angle = 0, normal = (0, 0, -1))
                val startBase = builder.vertexCount
                for (p in verts) {
                    val r = (((p.x - bounds.left) / w).coerceIn(0f, 1f) * (w * 0.5f) + extraOffset).coerceAtLeast(0.5f)
                    builder.addVertex(centerX + r, p.y, 0f, 0f, 0f, -1f, PART_FRONT)
                }
                for (i in tris.indices step 3) {
                    builder.addTriangle(startBase + tris[i], startBase + tris[i + 2], startBase + tris[i + 1])
                }
                // End slice cap (angle = totalAngleRad, normal = (-sinEnd, 0, cosEnd))
                val endBase = builder.vertexCount
                for (p in verts) {
                    val r = (((p.x - bounds.left) / w).coerceIn(0f, 1f) * (w * 0.5f) + extraOffset).coerceAtLeast(0.5f)
                    builder.addVertex(centerX + r * cosEnd, p.y, r * sinEnd, -sinEnd, 0f, cosEnd, PART_FRONT)
                }
                for (i in tris.indices step 3) {
                    builder.addTriangle(endBase + tris[i], endBase + tris[i + 1], endBase + tris[i + 2])
                }
            }
        }

        return builder.build()
    }

    /**
     * Renders any layer's 2D vector [path] (or raster [frontTextureBitmap]) through the true
     * geometric 3D mesh + studio-softbox PBR lighting + unclipped cast-shadow pipeline.
     *
     * Caches strictly by layer-local geometry + dimensions + [state] + albedo/texture + scale,
     * and anchors the returned [Rendered3DLayer] to the live `[bounds.left, bounds.top]` on
     * every frame so 2D translation is O(1) with zero bounding-box detachment.
     */
    fun renderLayer3DBitmap(
        cacheKeySeed: String,
        path: Path?,
        bounds: RectF,
        state: ThreeDExtrusionState,
        frontColorArgb: Int,
        frontTextureBitmap: Bitmap? = null,
        renderScale: Float = 1f,
        isInteracting: Boolean = false
    ): Rendered3DLayer? {
        if (!state.enabled || state.effectiveMode() == ThreeDMode.OFF) return null
        val w = bounds.width()
        val h = bounds.height()
        if (w < 2f || h < 2f) return null

        val effScale = if (isInteracting) {
            min(renderScale, 0.72f).coerceAtLeast(0.45f)
        } else {
            renderScale.coerceIn(0.6f, 4f)
        }
        val cacheKey = buildString {
            append(cacheKeySeed)
            append('|').append(w.roundToInt()).append('x').append(h.roundToInt())
            append('|').append(state.hashCode())
            append('|').append(frontColorArgb)
            append('|').append(frontTextureBitmap?.generationId ?: 0)
            append('|').append((effScale * 100f).roundToInt())
            append('|').append(if (isInteracting) 1 else 0)
        }
        renderCache.get(cacheKey)?.let { cached ->
            if (!cached.bitmap.isRecycled) {
                return cached.copy(
                    drawLeft = bounds.left - cached.padLeft,
                    drawTop = bounds.top - cached.padTop
                )
            }
        }

        // Normalize contours into centered layer-local coordinates `[-w/2, w/2] x [-h/2, h/2]`
        val cxWorld = bounds.centerX()
        val cyWorld = bounds.centerY()
        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val localBounds = RectF(-halfW, -halfH, halfW, halfH)

        val localContours = when {
            path != null -> extractContoursFromPath(path).map { c ->
                Contour2D(
                    points = c.points.map { Point2D(it.x - cxWorld, it.y - cyWorld) },
                    isHole = c.isHole
                )
            }
            frontTextureBitmap != null -> extractAlphaContoursFromBitmap(frontTextureBitmap).map { c ->
                val sx = w / frontTextureBitmap.width.coerceAtLeast(1)
                val sy = h / frontTextureBitmap.height.coerceAtLeast(1)
                Contour2D(
                    points = c.points.map { Point2D(-halfW + it.x * sx, -halfH + it.y * sy) },
                    isHole = c.isHole
                )
            }
            else -> emptyList()
        }
        if (localContours.isEmpty()) return null

        val mesh = buildMeshForMode(localContours, localBounds, state, isInteracting = isInteracting)
        if (mesh.isEmpty) return null

        val fov = state.perspectiveFov.coerceIn(280f, 3000f)
        val rx = Math.toRadians(state.rotateX.toDouble()).toFloat()
        val ry = Math.toRadians(state.rotateY.toDouble()).toFloat()
        val rz = Math.toRadians(state.rotateZ.toDouble()).toFloat()
        val rotMat = buildRotationMatrix(rx, ry, rz)

        val vCount = mesh.vertexCount
        val scratch3d = com.zenith.studio.engine.EngineScratchPools.current()
        scratch3d.ensureVertexCapacity(vCount)
        val worldX = scratch3d.worldX
        val worldY = scratch3d.worldY
        val worldZ = scratch3d.worldZ
        val normX = scratch3d.normX
        val normY = scratch3d.normY
        val normZ = scratch3d.normZ
        val localProjX = scratch3d.localProjX
        val localProjY = scratch3d.localProjY
        val projZ = scratch3d.projZ

        var maxWorldY = Float.NEGATIVE_INFINITY
        var minLocalX = -halfW
        var maxLocalX = halfW
        var minLocalY = -halfH
        var maxLocalY = halfH

        val r0 = rotMat[0]; val r1 = rotMat[1]; val r2 = rotMat[2]
        val r3 = rotMat[3]; val r4 = rotMat[4]; val r5 = rotMat[5]
        val r6 = rotMat[6]; val r7 = rotMat[7]; val r8 = rotMat[8]
        val verts = mesh.vertices
        val norms = mesh.normals

        for (i in 0 until vCount) {
            val base = i * 3
            val lx = verts[base]
            val ly = verts[base + 1]
            val lz = verts[base + 2]
            val wx = r0 * lx + r1 * ly + r2 * lz
            val wy = r3 * lx + r4 * ly + r5 * lz
            val wz = r6 * lx + r7 * ly + r8 * lz
            worldX[i] = wx
            worldY[i] = wy
            worldZ[i] = wz
            if (wy > maxWorldY) maxWorldY = wy

            val nx0 = norms[base]
            val ny0 = norms[base + 1]
            val nz0 = norms[base + 2]
            val rnx = r0 * nx0 + r1 * ny0 + r2 * nz0
            val rny = r3 * nx0 + r4 * ny0 + r5 * nz0
            val rnz = r6 * nx0 + r7 * ny0 + r8 * nz0
            val invLen = 1f / sqrt(rnx * rnx + rny * rny + rnz * rnz).coerceAtLeast(1e-6f)
            normX[i] = rnx * invLen
            normY[i] = rny * invLen
            normZ[i] = rnz * invLen

            val persp = fov / (fov - wz).coerceAtLeast(120f)
            val pxLocal = wx * persp
            val pyLocal = wy * persp
            localProjX[i] = pxLocal
            localProjY[i] = pyLocal
            projZ[i] = wz

            if (pxLocal < minLocalX) minLocalX = pxLocal
            if (pxLocal > maxLocalX) maxLocalX = pxLocal
            if (pyLocal < minLocalY) minLocalY = pyLocal
            if (pyLocal > maxLocalY) maxLocalY = pyLocal
        }

        // Expand exact projected bounds to include unclipped cast shadows + blur halo
        val keyLight = state.activeLights().firstOrNull { it.enabled } ?: ThreeDLightItem()
        val (klx, kly, _) = lightToVector(keyLight)
        val shadowDist = state.shadowDistancePx.coerceIn(0f, 200f)
        val shadowBlurLogical = state.shadowSoftness.coerceIn(0f, 1f) * 32f
        val shadowMargin = (shadowBlurLogical * 1.45f + 12f) * state.shadowBoundsExpansion.coerceIn(1f, 2.5f)
        if (state.shadowsEnabled && state.shadowOpacity > 0.01f) {
            val floorY = maxWorldY + shadowDist * 0.65f + 8f
            for (i in 0 until vCount) {
                val sxLocal: Float
                val syLocal: Float
                if (state.shadowPosition == ThreeDShadowPosition.BELOW_OBJECT) {
                    val shiftX = -klx * shadowDist * 0.8f
                    val p = fov / (fov - worldZ[i]).coerceAtLeast(140f)
                    sxLocal = (worldX[i] + shiftX) * p
                    syLocal = (floorY + worldZ[i] * 0.24f) * p
                } else {
                    val offX = -klx * (shadowDist + state.extrusionDepth * 0.45f)
                    val offY = -kly * (shadowDist + state.extrusionDepth * 0.45f)
                    val backZ = -state.extrusionDepth * 0.55f - shadowDist * 0.35f
                    val p = fov / (fov - backZ).coerceAtLeast(140f)
                    sxLocal = (worldX[i] + offX) * p
                    syLocal = (worldY[i] + offY) * p
                }
                if (sxLocal - shadowMargin < minLocalX) minLocalX = sxLocal - shadowMargin
                if (sxLocal + shadowMargin > maxLocalX) maxLocalX = sxLocal + shadowMargin
                if (syLocal - shadowMargin < minLocalY) minLocalY = syLocal - shadowMargin
                if (syLocal + shadowMargin > maxLocalY) maxLocalY = syLocal + shadowMargin
            }
        }

        val safetyPad = 12f
        val padLeft = (-halfW - minLocalX + safetyPad).coerceIn(8f, max(w, h) * 2.2f + 260f)
        val padTop = (-halfH - minLocalY + safetyPad).coerceIn(8f, max(w, h) * 2.2f + 260f)
        val padRight = (maxLocalX - halfW + safetyPad).coerceIn(8f, max(w, h) * 2.2f + 260f)
        val padBottom = (maxLocalY - halfH + safetyPad).coerceIn(8f, max(w, h) * 2.2f + 260f)

        val logicalW = w + padLeft + padRight
        val logicalH = h + padTop + padBottom
        val originLocalX = -halfW - padLeft
        val originLocalY = -halfH - padTop

        // Allow up to 4096px when exporting at 2x-4x for razor-sharp export fidelity
        val maxDimPx = when {
            isInteracting -> 768
            effScale > 1.5f -> 4096
            else -> 2200
        }
        val pixelScale = min(effScale, maxDimPx.toFloat() / max(logicalW, logicalH).coerceAtLeast(1f))
        val bmpW = ceil(logicalW * pixelScale).toInt().coerceIn(8, maxDimPx)
        val bmpH = ceil(logicalH * pixelScale).toInt().coerceIn(8, maxDimPx)

        // Transform localProjX/Y into pixel-space in-place (zero FloatArray allocations)
        for (i in 0 until vCount) {
            localProjX[i] = (localProjX[i] - originLocalX) * pixelScale
            localProjY[i] = (localProjY[i] - originLocalY) * pixelScale
        }
        val projX = localProjX
        val projY = localProjY

        val outBitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(bmpW * bmpH)
        val zBuffer = FloatArray(bmpW * bmpH) { Float.NEGATIVE_INFINITY }

        // 1. Real Unclipped Cast Shadow Pass (Behind Object or Below Object)
        if (state.shadowsEnabled && state.shadowOpacity > 0.01f) {
            renderCastShadow(
                outBitmap = outBitmap,
                mesh = mesh,
                worldX = worldX,
                worldY = worldY,
                worldZ = worldZ,
                maxWorldY = maxWorldY,
                originLocalX = originLocalX,
                originLocalY = originLocalY,
                fov = fov,
                pixelScale = pixelScale,
                state = state
            )
            outBitmap.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
        }

        // 2. PBR Lighting Setup (multi-light + studio softbox env + ambient + metallic/roughness/clearcoat)
        val enabledLights = state.activeLights().filter { it.enabled && it.intensity > 0.005f }
        val lightDirs = enabledLights.map { lightToVector(it) }
        val frontBaseColor = if (state.useCustomFrontColor) state.frontColorArgb.toInt() else frontColorArgb
        val sideBaseColor = when (state.sideColorMode) {
            ThreeDSideColorMode.CUSTOM_COLOR, ThreeDSideColorMode.CUSTOM_GRADIENT -> state.extrusionColorArgb.toInt()
            ThreeDSideColorMode.MATCH_FRONT -> if (state.useCustomExtrusionColor) {
                state.extrusionColorArgb.toInt()
            } else {
                darkenColor(frontBaseColor, 0.76f)
            }
        }
        val sideGradEnd = state.sideGradientEndArgb.toInt()
        val bevelBaseColor = if (state.useCustomBevelColor) {
            state.bevelColorArgb.toInt()
        } else {
            brightenColor(sideBaseColor, 1.16f)
        }

        val roughness = state.roughness.coerceIn(0.04f, 1f)
        val metallic = state.metallic.coerceIn(0f, 1f)
        val clearcoat = state.clearcoat.coerceIn(0f, 1f)
        val shininess = (3f + (1f - roughness).pow(2.1f) * 118f)
        val ambientFactor = if (state.ambientEnabled) state.ambientLight.coerceIn(0.05f, 1f) else 0.06f
        val texW = frontTextureBitmap?.width ?: 0
        val texH = frontTextureBitmap?.height ?: 0
        val texPixels = if (frontTextureBitmap != null && !frontTextureBitmap.isRecycled && texW > 0 && texH > 0) {
            IntArray(texW * texH).also { frontTextureBitmap.getPixels(it, 0, texW, 0, 0, texW, texH) }
        } else null

        // 3. Z-Buffered Software Rasterization with Per-Pixel Interpolated PBR Shading
        val indices = mesh.indices
        for (t in indices.indices step 3) {
            val i0 = indices[t]
            val i1 = indices[t + 1]
            val i2 = indices[t + 2]

            val x0 = projX[i0]; val y0 = projY[i0]; val z0 = projZ[i0]
            val x1 = projX[i1]; val y1 = projY[i1]; val z1 = projZ[i1]
            val x2 = projX[i2]; val y2 = projY[i2]; val z2 = projZ[i2]

            val area = edgeFunction(x0, y0, x1, y1, x2, y2)
            if (abs(area) < 0.01f) continue
            val invArea = 1f / area

            val minX = max(0, floor(min(x0, min(x1, x2))).toInt())
            val maxX = min(bmpW - 1, ceil(max(x0, max(x1, x2))).toInt())
            val minY = max(0, floor(min(y0, min(y1, y2))).toInt())
            val maxY = min(bmpH - 1, ceil(max(y0, max(y1, y2))).toInt())
            if (minX > maxX || minY > maxY) continue

            val partId = mesh.partIds[i0]
            val u0 = mesh.uvs[i0 * 2]; val v0 = mesh.uvs[i0 * 2 + 1]
            val u1 = mesh.uvs[i1 * 2]; val v1 = mesh.uvs[i1 * 2 + 1]
            val u2 = mesh.uvs[i2 * 2]; val v2 = mesh.uvs[i2 * 2 + 1]

            for (py in minY..maxY) {
                val fy = py + 0.5f
                val rowOff = py * bmpW
                for (px in minX..maxX) {
                    val fx = px + 0.5f
                    var w0 = edgeFunction(x1, y1, x2, y2, fx, fy) * invArea
                    var w1 = edgeFunction(x2, y2, x0, y0, fx, fy) * invArea
                    var w2 = 1f - w0 - w1
                    if (w0 < -0.0005f || w1 < -0.0005f || w2 < -0.0005f) continue
                    w0 = w0.coerceIn(0f, 1f); w1 = w1.coerceIn(0f, 1f); w2 = w2.coerceIn(0f, 1f)

                    val z = w0 * z0 + w1 * z1 + w2 * z2
                    val pIdx = rowOff + px
                    if (z <= zBuffer[pIdx]) continue

                    val u = (w0 * u0 + w1 * u1 + w2 * u2).coerceIn(0f, 1f)
                    val v = (w0 * v0 + w1 * v1 + w2 * v2).coerceIn(0f, 1f)

                    val albedo = if ((partId == PART_FRONT || partId == PART_BACK) && texPixels != null) {
                        val tx = (u * (texW - 1)).roundToInt().coerceIn(0, texW - 1)
                        val ty = (v * (texH - 1)).roundToInt().coerceIn(0, texH - 1)
                        val sample = texPixels[ty * texW + tx]
                        if (Color.alpha(sample) < 12) continue
                        sample
                    } else {
                        when (partId) {
                            PART_FRONT, PART_BACK -> frontBaseColor
                            PART_BEVEL -> bevelBaseColor
                            else -> if (state.sideColorMode == ThreeDSideColorMode.CUSTOM_GRADIENT) {
                                lerpColor(sideBaseColor, sideGradEnd, v)
                            } else {
                                sideBaseColor
                            }
                        }
                    }

                    zBuffer[pIdx] = z
                    var nx = w0 * normX[i0] + w1 * normX[i1] + w2 * normX[i2]
                    var ny = w0 * normY[i0] + w1 * normY[i1] + w2 * normY[i2]
                    var nz = w0 * normZ[i0] + w1 * normZ[i1] + w2 * normZ[i2]
                    val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
                    nx /= nLen; ny /= nLen; nz /= nLen
                    if (nz < 0f) {
                        nx = -nx; ny = -ny; nz = -nz
                    }

                    val shaded = shadePbrPixel(
                        albedoArgb = albedo,
                        nx = nx,
                        ny = ny,
                        nz = nz,
                        lights = enabledLights,
                        lightDirs = lightDirs,
                        ambient = ambientFactor,
                        metallic = metallic,
                        roughness = roughness,
                        shininess = shininess,
                        clearcoat = clearcoat,
                        specularScale = state.specularIntensity.coerceIn(0f, 1.5f)
                    )
                    pixels[pIdx] = alphaOver(shaded, pixels[pIdx])
                }
            }
        }

        outBitmap.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
        val result = Rendered3DLayer(
            bitmap = outBitmap,
            drawLeft = bounds.left - padLeft,
            drawTop = bounds.top - padTop,
            drawWidth = logicalW,
            drawHeight = logicalH,
            padLeft = padLeft,
            padTop = padTop,
            padRight = padRight,
            padBottom = padBottom
        )
        renderCache.put(cacheKey, result)
        return result
    }

    private fun renderCastShadow(
        outBitmap: Bitmap,
        mesh: Mesh3D,
        worldX: FloatArray,
        worldY: FloatArray,
        worldZ: FloatArray,
        maxWorldY: Float,
        originLocalX: Float,
        originLocalY: Float,
        fov: Float,
        pixelScale: Float,
        state: ThreeDExtrusionState
    ) {
        val keyLight = state.activeLights().firstOrNull { it.enabled } ?: ThreeDLightItem()
        val (lx, ly, _) = lightToVector(keyLight)
        val dist = state.shadowDistancePx.coerceIn(0f, 200f)
        val shadowPath = Path()
        val floorY = maxWorldY + dist * 0.65f + 8f

        val indices = mesh.indices
        for (t in indices.indices step 3) {
            val i0 = indices[t]
            val i1 = indices[t + 1]
            val i2 = indices[t + 2]
            val sx0: Float; val sy0: Float
            val sx1: Float; val sy1: Float
            val sx2: Float; val sy2: Float
            if (state.shadowPosition == ThreeDShadowPosition.BELOW_OBJECT) {
                val shiftX = -lx * dist * 0.8f
                val compressY = 0.24f
                val p0 = fov / (fov - worldZ[i0]).coerceAtLeast(140f)
                val p1 = fov / (fov - worldZ[i1]).coerceAtLeast(140f)
                val p2 = fov / (fov - worldZ[i2]).coerceAtLeast(140f)
                sx0 = ((worldX[i0] + shiftX) * p0 - originLocalX) * pixelScale
                sy0 = ((floorY + worldZ[i0] * compressY) * p0 - originLocalY) * pixelScale
                sx1 = ((worldX[i1] + shiftX) * p1 - originLocalX) * pixelScale
                sy1 = ((floorY + worldZ[i1] * compressY) * p1 - originLocalY) * pixelScale
                sx2 = ((worldX[i2] + shiftX) * p2 - originLocalX) * pixelScale
                sy2 = ((floorY + worldZ[i2] * compressY) * p2 - originLocalY) * pixelScale
            } else {
                val offX = -lx * (dist + state.extrusionDepth * 0.45f)
                val offY = -ly * (dist + state.extrusionDepth * 0.45f)
                val backZ = -state.extrusionDepth * 0.55f - dist * 0.35f
                val p = fov / (fov - backZ).coerceAtLeast(140f)
                sx0 = ((worldX[i0] + offX) * p - originLocalX) * pixelScale
                sy0 = ((worldY[i0] + offY) * p - originLocalY) * pixelScale
                sx1 = ((worldX[i1] + offX) * p - originLocalX) * pixelScale
                sy1 = ((worldY[i1] + offY) * p - originLocalY) * pixelScale
                sx2 = ((worldX[i2] + offX) * p - originLocalX) * pixelScale
                sy2 = ((worldY[i2] + offY) * p - originLocalY) * pixelScale
            }
            shadowPath.moveTo(sx0, sy0)
            shadowPath.lineTo(sx1, sy1)
            shadowPath.lineTo(sx2, sy2)
            shadowPath.close()
        }

        val canvas = Canvas(outBitmap)
        val blurPx = (state.shadowSoftness.coerceIn(0f, 1f) * 28f * pixelScale).coerceAtLeast(0.5f)
        val alphaInt = (state.shadowOpacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 225)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(alphaInt, 8, 12, 22)
            if (blurPx > 0.8f) {
                maskFilter = BlurMaskFilter(blurPx.coerceAtMost(96f), BlurMaskFilter.Blur.NORMAL)
            }
        }
        canvas.drawPath(shadowPath, paint)
    }

    /**
     * Procedural offline studio-softbox environment lookup for realistic metallic & glossy
     * reflections without external HDRI files.
     */
    private fun sampleStudioEnvironment(
        rx: Float,
        ry: Float,
        rz: Float,
        roughness: Float
    ): Triple<Float, Float, Float> {
        val sharpness = (1f - roughness).coerceIn(0.05f, 1f)
        // Overhead studio softbox strip (-ry points upward in Y-down space)
        val upFactor = (-ry).coerceIn(0f, 1f)
        val topSoftbox = ((upFactor - 0.28f) * 2.4f).coerceIn(0f, 1f).pow(1.4f + sharpness * 1.6f) *
            (1f - abs(rx) * 0.45f).coerceIn(0.25f, 1f)
        // Side fill softbox reflector
        val sideReflector = (rx.coerceIn(0f, 1f) * (1f - abs(ry) * 1.1f).coerceIn(0f, 1f)).pow(1.6f + sharpness)
        // Subtle horizon band + studio floor bounce
        val horizonBand = (1f - abs(ry) * 2.2f).coerceIn(0f, 1f) * 0.32f
        val frontFill = (rz.coerceIn(0f, 1f)) * 0.16f

        val baseR = 0.11f + horizonBand * 0.55f + frontFill + topSoftbox * 1.05f + sideReflector * 0.58f
        val baseG = 0.12f + horizonBand * 0.58f + frontFill + topSoftbox * 1.08f + sideReflector * 0.68f
        val baseB = 0.16f + horizonBand * 0.68f + frontFill * 1.15f + topSoftbox * 1.14f + sideReflector * 0.82f

        // Rough surfaces average out the softbox toward neutral ambient studio dome
        val avg = 0.34f
        val envBlend = 0.25f + sharpness * 0.75f
        val er = avg + (baseR - avg) * envBlend
        val eg = avg + (baseG - avg) * envBlend
        val eb = avg + (baseB - avg) * envBlend
        return Triple(er, eg, eb)
    }

    private fun shadePbrPixel(
        albedoArgb: Int,
        nx: Float,
        ny: Float,
        nz: Float,
        lights: List<ThreeDLightItem>,
        lightDirs: List<Triple<Float, Float, Float>>,
        ambient: Float,
        metallic: Float,
        roughness: Float,
        shininess: Float,
        clearcoat: Float,
        specularScale: Float
    ): Int {
        val a = Color.alpha(albedoArgb)
        val ar = Color.red(albedoArgb) / 255f
        val ag = Color.green(albedoArgb) / 255f
        val ab = Color.blue(albedoArgb) / 255f

        val diffScale = 1f - metallic * 0.72f
        val hemi = 0.76f + 0.24f * (-ny)
        var r = ar * ambient * hemi * (1f - metallic * 0.35f)
        var g = ag * ambient * hemi * (1f - metallic * 0.35f)
        var b = ab * ambient * hemi * (1f - metallic * 0.35f)

        val f0r = 0.04f + (ar - 0.04f) * metallic
        val f0g = 0.04f + (ag - 0.04f) * metallic
        val f0b = 0.04f + (ab - 0.04f) * metallic
        val fresnel = (1f - nz.coerceIn(0f, 1f)).pow(4f)

        // Procedural studio softbox IBL reflection (gives metallic & glossy materials real pop offline)
        val refX = 2f * nz * nx
        val refY = 2f * nz * ny
        val refZ = 2f * nz * nz - 1f
        val (envR, envG, envB) = sampleStudioEnvironment(refX, refY, refZ, roughness)
        val lightPresence = if (lights.isEmpty()) 0.22f else 1f
        val envStrength = (1f - roughness * 0.82f).coerceIn(0.05f, 1f) * (0.28f + metallic * 0.88f) * lightPresence
        r += envR * (f0r + (1f - f0r) * fresnel) * envStrength
        g += envG * (f0g + (1f - f0g) * fresnel) * envStrength
        b += envB * (f0b + (1f - f0b) * fresnel) * envStrength

        if (clearcoat > 0.02f) {
            val (coatEnvR, coatEnvG, coatEnvB) = sampleStudioEnvironment(refX, refY, refZ, 0.08f)
            val coatEnvStrength = clearcoat * (0.08f + 0.55f * fresnel) * lightPresence
            r += coatEnvR * coatEnvStrength
            g += coatEnvG * coatEnvStrength
            b += coatEnvB * coatEnvStrength
        }

        for (idx in lights.indices) {
            val light = lights[idx]
            val (lx, ly, lz) = lightDirs[idx]
            val lr = Color.red(light.colorArgb.toInt()) / 255f
            val lg = Color.green(light.colorArgb.toInt()) / 255f
            val lb = Color.blue(light.colorArgb.toInt()) / 255f
            val intensity = light.intensity.coerceIn(0f, 2f)

            val rawNdotL = nx * lx + ny * ly + nz * lz
            val wrap = light.softness.coerceIn(0f, 1f) * 0.45f
            val ndotl = ((rawNdotL + wrap) / (1f + wrap)).coerceIn(0f, 1f)

            r += ar * diffScale * ndotl * lr * intensity
            g += ag * diffScale * ndotl * lg * intensity
            b += ab * diffScale * ndotl * lb * intensity

            if (rawNdotL > 0f) {
                val (hx, hy, hz) = normalize3(lx, ly, lz + 1f)
                val ndoth = (nx * hx + ny * hy + nz * hz).coerceIn(0f, 1f)
                val spec = ndoth.pow(shininess) * specularScale * (1.28f - roughness * 0.8f) * intensity
                r += (f0r + (1f - f0r) * fresnel) * spec * lr
                g += (f0g + (1f - f0g) * fresnel) * spec * lg
                b += (f0b + (1f - f0b) * fresnel) * spec * lb

                if (clearcoat > 0.02f) {
                    val coatSpec = ndoth.pow(148f) * clearcoat * 0.95f * intensity
                    r += coatSpec * lr
                    g += coatSpec * lg
                    b += coatSpec * lb
                }
            }
        }

        val rim = fresnel * (0.10f + metallic * 0.24f) * lightPresence
        r = (r + rim * (0.38f + ar * 0.62f)).coerceIn(0f, 1f)
        g = (g + rim * (0.38f + ag * 0.62f)).coerceIn(0f, 1f)
        b = (b + rim * (0.38f + ab * 0.62f)).coerceIn(0f, 1f)
        return Color.argb(a, (r * 255f).roundToInt(), (g * 255f).roundToInt(), (b * 255f).roundToInt())
    }

    private fun lightToVector(light: ThreeDLightItem): Triple<Float, Float, Float> {
        val az = Math.toRadians(light.rotationDeg.toDouble()).toFloat()
        val el = Math.toRadians(light.heightDeg.coerceIn(5f, 89f).toDouble()).toFloat()
        val cosEl = cos(el)
        return normalize3(cos(az) * cosEl, -sin(az) * cosEl, sin(el))
    }

    private fun buildRotationMatrix(rx: Float, ry: Float, rz: Float): FloatArray {
        val cx = cos(rx); val sx = sin(rx)
        val cy = cos(ry); val sy = sin(ry)
        val cz = cos(rz); val sz = sin(rz)
        // R = Rz * Ry * Rx
        return floatArrayOf(
            cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx,
            sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx,
            -sy, cy * sx, cy * cx
        )
    }

    private fun applyTwistAndTaper(
        x: Float,
        y: Float,
        cx: Float,
        cy: Float,
        twistRad: Float,
        scale: Float
    ): Pair<Float, Float> {
        val dx = (x - cx) * scale
        val dy = (y - cy) * scale
        if (abs(twistRad) < 0.0001f) return (cx + dx) to (cy + dy)
        val c = cos(twistRad); val s = sin(twistRad)
        return (cx + dx * c - dy * s) to (cy + dx * s + dy * c)
    }

    private fun classifyOuterAndHoleContours(polys: List<List<Point2D>>): List<Contour2D> {
        return polys.mapIndexed { idx, poly ->
            var containmentDepth = 0
            val probe = poly[0]
            for (otherIdx in polys.indices) {
                if (otherIdx == idx) continue
                if (pointInPolygon(probe.x, probe.y, polys[otherIdx])) containmentDepth++
            }
            val isHole = (containmentDepth % 2) == 1
            Contour2D(ensureWinding(poly, wantCcwYUp = !isHole), isHole = isHole)
        }
    }

    private fun groupContoursWithHoles(contours: List<Contour2D>): List<Pair<List<Point2D>, List<List<Point2D>>>> {
        val outers = contours.filter { !it.isHole }
        val holes = contours.filter { it.isHole }
        if (outers.isEmpty()) return contours.map { it.points to emptyList() }
        return outers.map { outer ->
            val ownedHoles = holes.filter { h -> pointInPolygon(h.points[0].x, h.points[0].y, outer.points) }.map { it.points }
            outer.points to ownedHoles
        }
    }

    private fun insetPolygon(pts: List<Point2D>, amount: Float): List<Point2D> {
        if (abs(amount) < 0.01f || pts.size < 3) return pts
        val n = pts.size
        val out = ArrayList<Point2D>(n)
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val cur = pts[i]
            val next = pts[(i + 1) % n]
            val e1x = cur.x - prev.x; val e1y = cur.y - prev.y
            val l1 = hypot(e1x, e1y).coerceAtLeast(0.001f)
            val e2x = next.x - cur.x; val e2y = next.y - cur.y
            val l2 = hypot(e2x, e2y).coerceAtLeast(0.001f)
            val n1x = -e1y / l1; val n1y = e1x / l1
            val n2x = -e2y / l2; val n2y = e2x / l2
            var bx = n1x + n2x; var by = n1y + n2y
            val bl = hypot(bx, by).coerceAtLeast(0.001f)
            bx /= bl; by /= bl
            val miter = (1f / max(0.35f, bx * n1x + by * n1y)).coerceAtMost(2.0f)
            val clamped = min(abs(amount) * miter, min(l1, l2) * 0.38f) * if (amount >= 0f) 1f else -1f
            out.add(Point2D(cur.x + bx * clamped, cur.y + by * clamped))
        }
        return out
    }

    private fun signedArea(pts: List<Point2D>): Float {
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += (a.x * b.y - b.x * a.y)
        }
        return sum * 0.5f
    }

    private fun ensureWinding(pts: List<Point2D>, wantCcwYUp: Boolean): List<Point2D> {
        val area = signedArea(pts)
        val isCcw = area > 0f
        return if (isCcw == wantCcwYUp) pts else pts.asReversed()
    }

    private fun pointInPolygon(px: Float, py: Float, poly: List<Point2D>): Boolean {
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val xi = poly[i].x; val yi = poly[i].y
            val xj = poly[j].x; val yj = poly[j].y
            if (((yi > py) != (yj > py)) && (px < (xj - xi) * (py - yi) / ((yj - yi).takeIf { it != 0f } ?: 1e-6f) + xi)) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    private fun pointInsideContours(px: Float, py: Float, contours: List<Contour2D>): Boolean {
        var hits = 0
        for (c in contours) {
            if (pointInPolygon(px, py, c.points)) hits++
        }
        return (hits % 2) == 1
    }

    private fun minDistanceToContours(px: Float, py: Float, contours: List<Contour2D>): Float {
        var best = Float.POSITIVE_INFINITY
        for (c in contours) {
            val pts = c.points
            for (i in pts.indices) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                val d = distPointToSegment(px, py, a.x, a.y, b.x, b.y)
                if (d < best) best = d
            }
        }
        return if (best.isFinite()) best else 0f
    }

    private fun closestPointOnContours(px: Float, py: Float, contours: List<Contour2D>): Pair<Float, Float> {
        var bestDistSq = Float.POSITIVE_INFINITY
        var bestX = px
        var bestY = py
        for (c in contours) {
            val pts = c.points
            for (i in pts.indices) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val lenSq = dx * dx + dy * dy
                val cx: Float
                val cy: Float
                if (lenSq < 1e-6f) {
                    cx = a.x; cy = a.y
                } else {
                    val t = (((px - a.x) * dx + (py - a.y) * dy) / lenSq).coerceIn(0f, 1f)
                    cx = a.x + t * dx
                    cy = a.y + t * dy
                }
                val dSq = (px - cx) * (px - cx) + (py - cy) * (py - cy)
                if (dSq < bestDistSq) {
                    bestDistSq = dSq
                    bestX = cx
                    bestY = cy
                }
            }
        }
        return bestX to bestY
    }

    private fun distPointToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    private fun dot3(a: Triple<Float, Float, Float>, b: Triple<Float, Float, Float>): Float =
        a.first * b.first + a.second * b.second + a.third * b.third

    private fun computeQuadNormal(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        flip: Boolean
    ): Triple<Float, Float, Float> {
        val ux = bx - ax; val uy = by - ay; val uz = bz - az
        val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        if (flip) {
            nx = -nx; ny = -ny; nz = -nz
        }
        return normalize3(nx, ny, nz)
    }

    private fun normalize3(x: Float, y: Float, z: Float): Triple<Float, Float, Float> {
        val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6f)
        return Triple(x / len, y / len, z / len)
    }

    private fun edgeFunction(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float): Float =
        (cx - ax) * (by - ay) - (cy - ay) * (bx - ax)

    private fun darkenColor(c: Int, factor: Float): Int = Color.argb(
        Color.alpha(c),
        (Color.red(c) * factor).roundToInt().coerceIn(0, 255),
        (Color.green(c) * factor).roundToInt().coerceIn(0, 255),
        (Color.blue(c) * factor).roundToInt().coerceIn(0, 255)
    )

    private fun brightenColor(c: Int, factor: Float): Int = Color.argb(
        Color.alpha(c),
        (Color.red(c) * factor).roundToInt().coerceIn(0, 255),
        (Color.green(c) * factor).roundToInt().coerceIn(0, 255),
        (Color.blue(c) * factor).roundToInt().coerceIn(0, 255)
    )

    private fun lerpColor(c0: Int, c1: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        return Color.argb(
            (Color.alpha(c0) + (Color.alpha(c1) - Color.alpha(c0)) * f).roundToInt().coerceIn(0, 255),
            (Color.red(c0) + (Color.red(c1) - Color.red(c0)) * f).roundToInt().coerceIn(0, 255),
            (Color.green(c0) + (Color.green(c1) - Color.green(c0)) * f).roundToInt().coerceIn(0, 255),
            (Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * f).roundToInt().coerceIn(0, 255)
        )
    }

    private fun alphaOver(src: Int, dst: Int): Int {
        val sa = Color.alpha(src)
        if (sa >= 254) return src
        if (sa <= 0) return dst
        val da = Color.alpha(dst)
        if (da <= 0) return src
        val sf = sa / 255f
        val inv = 1f - sf
        val oa = (sf + (da / 255f) * inv).coerceIn(0f, 1f)
        val r = ((Color.red(src) * sf + Color.red(dst) * (da / 255f) * inv) / oa.coerceAtLeast(0.001f)).roundToInt().coerceIn(0, 255)
        val g = ((Color.green(src) * sf + Color.green(dst) * (da / 255f) * inv) / oa.coerceAtLeast(0.001f)).roundToInt().coerceIn(0, 255)
        val b = ((Color.blue(src) * sf + Color.blue(dst) * (da / 255f) * inv) / oa.coerceAtLeast(0.001f)).roundToInt().coerceIn(0, 255)
        return Color.argb((oa * 255f).roundToInt(), r, g, b)
    }

    private class MeshBuilder(private val bounds: RectF) {
        private val verts = ArrayList<Float>(512)
        private val norms = ArrayList<Float>(512)
        private val uvs = ArrayList<Float>(384)
        private val parts = ArrayList<Int>(192)
        private val tris = ArrayList<Int>(768)
        private val invW = 1f / bounds.width().coerceAtLeast(1f)
        private val invH = 1f / bounds.height().coerceAtLeast(1f)

        val vertexCount: Int get() = verts.size / 3

        fun addVertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, partId: Int) {
            verts.add(x); verts.add(y); verts.add(z)
            norms.add(nx); norms.add(ny); norms.add(nz)
            uvs.add(((x - bounds.left) * invW).coerceIn(0f, 1f))
            uvs.add(((y - bounds.top) * invH).coerceIn(0f, 1f))
            parts.add(partId)
        }

        fun addVertexWithUv(
            x: Float,
            y: Float,
            z: Float,
            nx: Float,
            ny: Float,
            nz: Float,
            u: Float,
            v: Float,
            partId: Int
        ) {
            verts.add(x); verts.add(y); verts.add(z)
            norms.add(nx); norms.add(ny); norms.add(nz)
            uvs.add(u.coerceIn(0f, 1f))
            uvs.add(v.coerceIn(0f, 1f))
            parts.add(partId)
        }

        fun addTriangle(i0: Int, i1: Int, i2: Int) {
            tris.add(i0); tris.add(i1); tris.add(i2)
        }

        fun build(): Mesh3D = Mesh3D(
            vertices = verts.toFloatArray(),
            normals = norms.toFloatArray(),
            uvs = uvs.toFloatArray(),
            partIds = parts.toIntArray(),
            indices = tris.toIntArray()
        )
    }
}
