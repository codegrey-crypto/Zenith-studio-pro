package com.zenith.studio.domain.geometry

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.domain.rendering.FreehandBrushEngine.drawRasterBrushLayer
import java.util.UUID
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class VectorTraceMode(val label: String) {
    ALPHA_CUTOUT("Alpha Cutout"),
    LUMINANCE("Luminance (B&W)"),
    EDGE_CONTOURS("Edge Contours")
}

/**
 * On-Device Raster-to-Vector Contour Tracer:
 * Marching Squares Contour Extraction -> Ramer-Douglas-Peucker (RDP) Simplification ->
 * Catmull-Rom / Cubic Bezier Tangent Fitting (adapted from Potrace / VTracer).
 */
object ImageToVectorTracer {

    private const val MAX_TRACE_DIMENSION_PX = 512
    private const val MIN_CONTOUR_AREA_PX = 16f
    private const val SHARP_CORNER_THRESHOLD_DEG = 125f

    /**
     * Resolves a valid source [Bitmap] from [layer] (`LayerKind.IMAGE` or `LayerKind.BRUSH`).
     * Returns `null` if the layer is not an image/raster layer or has no bitmap content.
     */
    fun extractLayerSourceBitmap(layer: LayerModel?): Bitmap? {
        if (layer == null) return null
        return when (layer.kind) {
            LayerKind.IMAGE -> {
                AssetImportEngine.getCachedBitmap(layer.imageUri)?.takeIf { !it.isRecycled }
            }
            LayerKind.BRUSH -> {
                if (layer.rasterStrokes.isEmpty()) return null
                val w = layer.transform.width.roundToInt().coerceIn(32, MAX_TRACE_DIMENSION_PX)
                val h = layer.transform.height.roundToInt().coerceIn(32, MAX_TRACE_DIMENSION_PX)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val composeCanvas = androidx.compose.ui.graphics.Canvas(bmp.asImageBitmap())
                val scope = CanvasDrawScope()
                scope.draw(
                    density = Density(1f, 1f),
                    layoutDirection = LayoutDirection.Ltr,
                    canvas = composeCanvas,
                    size = Size(w.toFloat(), h.toFloat())
                ) {
                    drawRasterBrushLayer(
                        layer = layer,
                        artboardBgColor = androidx.compose.ui.graphics.Color.Transparent,
                        fallbackColor = androidx.compose.ui.graphics.Color.White
                    )
                }
                bmp
            }
            else -> null
        }
    }

    /**
     * Generates a fast live binary preview [Bitmap] (`maxDim = 180px`) showing the thresholded
     * foreground mask (`#00E676` emerald foreground over `#0B0E14` dark background) before committing.
     */
    fun generateBinaryPreviewBitmap(
        sourceBitmap: Bitmap,
        mode: VectorTraceMode,
        threshold: Int,
        invert: Boolean,
        maxPreviewDim: Int = 180
    ): Bitmap {
        val scaled = downsampleBitmapIfNeeded(sourceBitmap, maxPreviewDim)
        val w = scaled.width.coerceAtLeast(1)
        val h = scaled.height.coerceAtLeast(1)
        val mask = buildBinaryMaskGrid(scaled, mode, threshold.coerceIn(1, 254), invert)
        val outPixels = IntArray(w * h)
        val fgColor = Color.argb(255, 0, 230, 118)
        val bgColor = Color.argb(255, 14, 18, 26)
        for (i in outPixels.indices) {
            outPixels[i] = if (mask[i]) fgColor else bgColor
        }
        val preview = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        preview.setPixels(outPixels, 0, w, 0, 0, w, h)
        if (scaled !== sourceBitmap) scaled.recycle()
        return preview
    }

    /**
     * Full Marching Squares -> RDP -> Cubic Bezier tracing pipeline.
     *
     * @param sourceBitmap The image or raster bitmap to vectorize.
     * @param targetWidthPx Target layer width in artboard pixels.
     * @param targetHeightPx Target layer height in artboard pixels.
     * @param mode `ALPHA_CUTOUT`, `LUMINANCE`, or `EDGE_CONTOURS`.
     * @param threshold Binary threshold (`1..254`, default `128`).
     * @param epsilon Ramer-Douglas-Peucker simplification tolerance (`0.5..10.0`, default `2.0`).
     * @param invert Invert foreground/background mask (`false` / `true`).
     * @return List of [BezierNode]s (with `BezierNode.contourBreakSentinel()` between multiple contours).
     */
    fun traceBitmapToBezierNodes(
        sourceBitmap: Bitmap,
        targetWidthPx: Float,
        targetHeightPx: Float,
        mode: VectorTraceMode = VectorTraceMode.ALPHA_CUTOUT,
        threshold: Int = 128,
        epsilon: Float = 2.0f,
        invert: Boolean = false
    ): List<BezierNode> {
        val workingBmp = downsampleBitmapIfNeeded(sourceBitmap, MAX_TRACE_DIMENSION_PX)
        val w = workingBmp.width.coerceAtLeast(2)
        val h = workingBmp.height.coerceAtLeast(2)

        val mask = buildBinaryMaskGrid(
            bitmap = workingBmp,
            mode = mode,
            threshold = threshold.coerceIn(1, 254),
            invert = invert
        )
        if (workingBmp !== sourceBitmap) {
            workingBmp.recycle()
        }

        // 1. Extract all closed outer and inner hole contours via Marching Squares
        val rawLoops = extractMarchingSquaresContours(mask, w, h)
        if (rawLoops.isEmpty()) return emptyList()

        // 2. Filter out tiny speckle noise contours (< 16 px^2) and sort largest contours first
        val validLoops = rawLoops
            .map { loop -> loop to abs(computeSignedPolygonArea(loop)) }
            .filter { (_, area) -> area >= MIN_CONTOUR_AREA_PX }
            .sortedByDescending { (_, area) -> area }
            .take(48)
            .map { it.first }

        if (validLoops.isEmpty()) return emptyList()

        val scaleX = targetWidthPx.coerceAtLeast(8f) / w.toFloat()
        val scaleY = targetHeightPx.coerceAtLeast(8f) / h.toFloat()
        val safeEpsilon = epsilon.coerceIn(0.5f, 10.0f)

        val resultNodes = mutableListOf<BezierNode>()

        for (loop in validLoops) {
            val simplified = simplifyClosedLoopRDP(loop, safeEpsilon)
            if (simplified.size < 3) continue

            // Scale simplified points from trace grid space (0..w, 0..h) to layer local space (0..targetW, 0..targetH)
            val scaledPts = simplified.map { pt ->
                Vec2(pt.x * scaleX, pt.y * scaleY)
            }

            val contourNodes = fitCubicBezierNodesToClosedLoop(scaledPts)
            if (contourNodes.size >= 3) {
                if (resultNodes.isNotEmpty()) {
                    resultNodes.add(BezierNode.contourBreakSentinel())
                }
                resultNodes.addAll(contourNodes)
            }
        }

        return resultNodes
    }

    private fun downsampleBitmapIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val largest = max(w, h)
        if (largest <= maxDim) return src
        val ratio = maxDim.toFloat() / largest.toFloat()
        val dstW = (w * ratio).roundToInt().coerceAtLeast(2)
        val dstH = (h * ratio).roundToInt().coerceAtLeast(2)
        val scaled = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scaled)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, null, android.graphics.RectF(0f, 0f, dstW.toFloat(), dstH.toFloat()), paint)
        return scaled
    }

    /**
     * Builds a 1-bit boolean mask (`w * h`) according to [mode], [threshold], and [invert].
     */
    internal fun buildBinaryMaskGrid(
        bitmap: Bitmap,
        mode: VectorTraceMode,
        threshold: Int,
        invert: Boolean
    ): BooleanArray {
        val w = bitmap.width
        val h = bitmap.height
        val size = w * h
        val pixels = IntArray(size)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val mask = BooleanArray(size)

        when (mode) {
            VectorTraceMode.ALPHA_CUTOUT -> {
                for (i in 0 until size) {
                    val a = (pixels[i] ushr 24) and 0xFF
                    val fg = a >= threshold
                    mask[i] = if (invert) !fg else fg
                }
            }
            VectorTraceMode.LUMINANCE -> {
                for (i in 0 until size) {
                    val px = pixels[i]
                    val a = (px ushr 24) and 0xFF
                    if (a < 20) {
                        mask[i] = invert
                    } else {
                        val r = (px ushr 16) and 0xFF
                        val g = (px ushr 8) and 0xFF
                        val b = px and 0xFF
                        val luma = (r * 77 + g * 150 + b * 29) shr 8
                        val fg = luma <= threshold
                        mask[i] = if (invert) !fg else fg
                    }
                }
            }
            VectorTraceMode.EDGE_CONTOURS -> {
                val luma = IntArray(size)
                for (i in 0 until size) {
                    val px = pixels[i]
                    val a = (px ushr 24) and 0xFF
                    val r = (px ushr 16) and 0xFF
                    val g = (px ushr 8) and 0xFF
                    val b = px and 0xFF
                    luma[i] = (((r * 77 + g * 150 + b * 29) shr 8) * a) / 255
                }
                val edgeCutoff = (255 - threshold).coerceIn(8, 245)
                for (y in 1 until h - 1) {
                    val row = y * w
                    for (x in 1 until w - 1) {
                        val gx = -luma[row - w + x - 1] + luma[row - w + x + 1] -
                            2 * luma[row + x - 1] + 2 * luma[row + x + 1] -
                            luma[row + w + x - 1] + luma[row + w + x + 1]
                        val gy = -luma[row - w + x - 1] - 2 * luma[row - w + x] - luma[row - w + x + 1] +
                            luma[row + w + x - 1] + 2 * luma[row + w + x] + luma[row + w + x + 1]
                        val mag = sqrt((gx * gx + gy * gy).toDouble()).toInt().coerceAtMost(255)
                        val fg = mag >= edgeCutoff
                        mask[row + x] = if (invert) !fg else fg
                    }
                }
            }
        }
        return mask
    }

    /**
     * Marching Squares Directed Boundary Edge Extractor:
     * Treats each foreground pixel `(x, y)` as covering unit square `[x, x+1] x [y, y+1]`.
     * Collects all directed unit boundary segments where a foreground pixel meets background,
     * then stitches them into closed loops (both outer CW/CCW boundaries and interior holes).
     */
    internal fun extractMarchingSquaresContours(
        mask: BooleanArray,
        w: Int,
        h: Int
    ): List<List<Vec2>> {
        val gridW = w + 1
        fun packVertex(vx: Int, vy: Int): Int = vy * gridW + vx
        fun unpackX(v: Int): Float = (v % gridW).toFloat()
        fun unpackY(v: Int): Float = (v / gridW).toFloat()
        fun isFg(x: Int, y: Int): Boolean {
            if (x < 0 || x >= w || y < 0 || y >= h) return false
            return mask[y * w + x]
        }

        // Adjacency list of directed boundary edges: startVertex -> mutable list of endVertices
        val outgoingEdges = HashMap<Int, IntArrayList>(1024)
        fun addDirectedEdge(u: Int, v: Int) {
            val list = outgoingEdges.getOrPut(u) { IntArrayList(2) }
            list.add(v)
        }

        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!isFg(x, y)) continue
                // Top edge: (x, y) -> (x + 1, y) if (x, y - 1) is background
                if (!isFg(x, y - 1)) {
                    addDirectedEdge(packVertex(x, y), packVertex(x + 1, y))
                }
                // Right edge: (x + 1, y) -> (x + 1, y + 1) if (x + 1, y) is background
                if (!isFg(x + 1, y)) {
                    addDirectedEdge(packVertex(x + 1, y), packVertex(x + 1, y + 1))
                }
                // Bottom edge: (x + 1, y + 1) -> (x, y + 1) if (x, y + 1) is background
                if (!isFg(x, y + 1)) {
                    addDirectedEdge(packVertex(x + 1, y + 1), packVertex(x, y + 1))
                }
                // Left edge: (x, y + 1) -> (x, y) if (x - 1, y) is background
                if (!isFg(x - 1, y)) {
                    addDirectedEdge(packVertex(x, y + 1), packVertex(x, y))
                }
            }
        }

        if (outgoingEdges.isEmpty()) return emptyList()

        val loops = mutableListOf<List<Vec2>>()
        val startVertices = outgoingEdges.keys.sorted()

        for (startV in startVertices) {
            while (true) {
                val startAdj = outgoingEdges[startV] ?: break
                if (startAdj.isEmpty) break

                val loopVertices = ArrayList<Vec2>(64)
                var curr = startV
                var prevDirX = 1
                var prevDirY = 0
                var steps = 0
                val maxSteps = (w + h) * 8

                while (steps < maxSteps) {
                    loopVertices.add(Vec2(unpackX(curr), unpackY(curr)))
                    val adj = outgoingEdges[curr]
                    if (adj == null || adj.isEmpty) break

                    val nextV = if (adj.size == 1) {
                        adj.removeAt(0)
                    } else {
                        // Saddle-point disambiguation: prefer right/straight turn to keep contours manifold
                        var bestIdx = 0
                        var bestScore = -999
                        val cx = curr % gridW
                        val cy = curr / gridW
                        for (i in 0 until adj.size) {
                            val cand = adj.get(i)
                            val dx = (cand % gridW) - cx
                            val dy = (cand / gridW) - cy
                            val cross = prevDirX * dy - prevDirY * dx
                            val dot = prevDirX * dx + prevDirY * dy
                            val score = cross * 4 + dot * 2
                            if (score > bestScore) {
                                bestScore = score
                                bestIdx = i
                            }
                        }
                        adj.removeAt(bestIdx)
                    }

                    val cx = curr % gridW
                    val cy = curr / gridW
                    prevDirX = (nextV % gridW) - cx
                    prevDirY = (nextV / gridW) - cy
                    curr = nextV
                    steps++
                    if (curr == startV) break
                }

                if (loopVertices.size >= 4) {
                    loops.add(smoothStaircaseMidpoints(loopVertices))
                }
            }
        }

        return loops
    }

    /**
     * Converts pixel-grid staircase corners into smooth 45-degree / sub-pixel contour midpoints
     * before RDP simplification so diagonal/curved edges don't retain pixel stair-stepping.
     */
    private fun smoothStaircaseMidpoints(rawLoop: List<Vec2>): List<Vec2> {
        val n = rawLoop.size
        if (n < 4) return rawLoop
        // First collapse collinear consecutive vertices
        val nonCollinear = ArrayList<Vec2>(n)
        for (i in 0 until n) {
            val prev = rawLoop[(i - 1 + n) % n]
            val curr = rawLoop[i]
            val next = rawLoop[(i + 1) % n]
            val cross = (curr.x - prev.x) * (next.y - curr.y) - (curr.y - prev.y) * (next.x - curr.x)
            if (abs(cross) > 0.001f) {
                nonCollinear.add(curr)
            }
        }
        if (nonCollinear.size < 4) return rawLoop

        // Corner-cutting pass to remove 1px staircase jitter while preserving long straight segments
        val smoothed = ArrayList<Vec2>(nonCollinear.size)
        val m = nonCollinear.size
        for (i in 0 until m) {
            val prev = nonCollinear[(i - 1 + m) % m]
            val curr = nonCollinear[i]
            val next = nonCollinear[(i + 1) % m]
            val dPrev = hypot(curr.x - prev.x, curr.y - prev.y)
            val dNext = hypot(next.x - curr.x, next.y - curr.y)
            if (dPrev <= 2.2f && dNext <= 2.2f) {
                smoothed.add(
                    Vec2(
                        x = curr.x * 0.5f + (prev.x + next.x) * 0.25f,
                        y = curr.y * 0.5f + (prev.y + next.y) * 0.25f
                    )
                )
            } else {
                smoothed.add(curr)
            }
        }
        return smoothed
    }

    /**
     * Ramer-Douglas-Peucker simplification for closed polygon loops.
     * Splits the closed loop at its two farthest antipodal vertices, runs RDP on both halves,
     * and rejoins them without duplicate endpoints.
     */
    fun simplifyClosedLoopRDP(loop: List<Vec2>, epsilon: Float): List<Vec2> {
        if (loop.size <= 4) return loop
        var idxA = 0
        var idxB = loop.size / 2
        var maxDistSq = -1f
        for (i in loop.indices) {
            val p0 = loop[0]
            val pi = loop[i]
            val dx = pi.x - p0.x
            val dy = pi.y - p0.y
            val dSq = dx * dx + dy * dy
            if (dSq > maxDistSq) {
                maxDistSq = dSq
                idxB = i
            }
        }
        for (i in loop.indices) {
            val pb = loop[idxB]
            val pi = loop[i]
            val dx = pi.x - pb.x
            val dy = pi.y - pb.y
            val dSq = dx * dx + dy * dy
            if (dSq > maxDistSq) {
                maxDistSq = dSq
                idxA = i
            }
        }

        val startIdx = minOf(idxA, idxB)
        val splitIdx = maxOf(idxA, idxB)
        if (startIdx == splitIdx) {
            return FreehandBrushEngineSimplify(loop, epsilon)
        }

        val chain1 = loop.subList(startIdx, splitIdx + 1)
        val chain2 = buildList {
            addAll(loop.subList(splitIdx, loop.size))
            addAll(loop.subList(0, startIdx + 1))
        }

        val simp1 = FreehandBrushEngineSimplify(chain1, epsilon)
        val simp2 = FreehandBrushEngineSimplify(chain2, epsilon)

        return buildList {
            addAll(simp1.dropLast(1))
            addAll(simp2.dropLast(1))
        }
    }

    private fun FreehandBrushEngineSimplify(points: List<Vec2>, epsilon: Float): List<Vec2> {
        if (points.size <= 2) return points
        var maxDist = 0f
        var index = 0
        val start = points.first()
        val end = points.last()

        for (i in 1 until points.lastIndex) {
            val d = perpendicularDistance(points[i], start, end)
            if (d > maxDist) {
                index = i
                maxDist = d
            }
        }

        return if (maxDist > epsilon) {
            val left = FreehandBrushEngineSimplify(points.subList(0, index + 1), epsilon)
            val right = FreehandBrushEngineSimplify(points.subList(index, points.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun perpendicularDistance(pt: Vec2, lineStart: Vec2, lineEnd: Vec2): Float {
        val dx = lineEnd.x - lineStart.x
        val dy = lineEnd.y - lineStart.y
        val mag = hypot(dx, dy)
        if (mag < 0.0001f) return hypot(pt.x - lineStart.x, pt.y - lineStart.y)
        val u = ((pt.x - lineStart.x) * dx + (pt.y - lineStart.y) * dy) / (mag * mag)
        val clampedU = u.coerceIn(0f, 1f)
        val projX = lineStart.x + clampedU * dx
        val projY = lineStart.y + clampedU * dy
        return hypot(pt.x - projX, pt.y - projY)
    }

    /**
     * Converts simplified closed-loop vertices into [BezierNode]s:
     * - If the interior angle between `(prev - pos)` and `(next - pos)` is sharp (`< 125°`),
     *   marks the node as a sharp corner (`controlIn = pos`, `controlOut = pos`, `isSmooth = false`).
     * - Otherwise, computes smooth Catmull-Rom tangent handles:
     *   `tangent = (next - prev) * 0.25f`, `controlIn = pos - tangent`, `controlOut = pos + tangent`.
     */
    private fun fitCubicBezierNodesToClosedLoop(vertices: List<Vec2>): List<BezierNode> {
        val n = vertices.size
        if (n < 3) return emptyList()
        val nodes = ArrayList<BezierNode>(n)

        for (i in 0 until n) {
            val prev = vertices[(i - 1 + n) % n]
            val pos = vertices[i]
            val next = vertices[(i + 1) % n]

            val v1x = prev.x - pos.x
            val v1y = prev.y - pos.y
            val v2x = next.x - pos.x
            val v2y = next.y - pos.y
            val len1 = hypot(v1x, v1y)
            val len2 = hypot(v2x, v2y)

            val angleDeg = if (len1 > 0.001f && len2 > 0.001f) {
                val cosTheta = ((v1x * v2x + v1y * v2y) / (len1 * len2)).coerceIn(-1f, 1f)
                Math.toDegrees(acos(cosTheta.toDouble())).toFloat()
            } else {
                0f
            }

            if (angleDeg < SHARP_CORNER_THRESHOLD_DEG) {
                nodes.add(
                    BezierNode(
                        id = "tr_${UUID.randomUUID().toString().take(5)}",
                        point = pos,
                        controlIn = pos,
                        controlOut = pos,
                        isSmooth = false
                    )
                )
            } else {
                val tanX = (next.x - prev.x) * 0.25f
                val tanY = (next.y - prev.y) * 0.25f
                // Clamp handle length to 40% of adjacent segment length so handles never self-intersect
                val maxHandleLen = minOf(len1, len2) * 0.42f
                val rawTanLen = hypot(tanX, tanY)
                val scale = if (rawTanLen > maxHandleLen && rawTanLen > 0.001f) maxHandleLen / rawTanLen else 1f
                val fx = tanX * scale
                val fy = tanY * scale

                nodes.add(
                    BezierNode(
                        id = "tr_${UUID.randomUUID().toString().take(5)}",
                        point = pos,
                        controlIn = Vec2(pos.x - fx, pos.y - fy),
                        controlOut = Vec2(pos.x + fx, pos.y + fy),
                        isSmooth = true
                    )
                )
            }
        }
        return nodes
    }

    private fun computeSignedPolygonArea(loop: List<Vec2>): Float {
        val n = loop.size
        if (n < 3) return 0f
        var sum = 0f
        for (i in 0 until n) {
            val p1 = loop[i]
            val p2 = loop[(i + 1) % n]
            sum += (p1.x * p2.y - p2.x * p1.y)
        }
        return sum * 0.5f
    }

    private class IntArrayList(capacity: Int = 4) {
        private var data = IntArray(capacity.coerceAtLeast(2))
        var size: Int = 0
            private set
        val isEmpty: Boolean
            get() = size == 0

        fun add(element: Int) {
            if (size == data.size) {
                data = data.copyOf(data.size * 2)
            }
            data[size++] = element
        }

        fun get(index: Int): Int = data[index]

        fun removeAt(index: Int): Int {
            val v = data[index]
            val moveCount = size - index - 1
            if (moveCount > 0) {
                System.arraycopy(data, index + 1, data, index, moveCount)
            }
            size--
            return v
        }
    }
}
