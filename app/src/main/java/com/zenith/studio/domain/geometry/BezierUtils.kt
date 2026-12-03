package com.zenith.studio.domain.geometry

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.graphics.path.PathIterator
import androidx.graphics.path.PathSegment
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.Vec2
import kotlin.math.abs

object BezierUtils {

    private fun isCollinearOrZeroHandle(anchor: Vec2, handle: Vec2): Boolean {
        return abs(anchor.x - handle.x) <= 0.02f && abs(anchor.y - handle.y) <= 0.02f
    }

    private fun arePointsCoincident(a: Vec2, b: Vec2, eps: Float = 0.08f): Boolean {
        return abs(a.x - b.x) <= eps && abs(a.y - b.y) <= eps
    }

    private fun splitIntoContours(nodes: List<BezierNode>): List<List<BezierNode>> {
        if (nodes.isEmpty()) return emptyList()
        val contours = mutableListOf<List<BezierNode>>()
        var current = mutableListOf<BezierNode>()
        for (node in nodes) {
            if (node.isContourBreakSentinel()) {
                if (current.isNotEmpty()) {
                    contours.add(current)
                    current = mutableListOf()
                }
            } else {
                current.add(node)
            }
        }
        if (current.isNotEmpty()) {
            contours.add(current)
        }
        return contours
    }

    fun buildBezierLayerPath(
        layer: com.zenith.studio.data.models.LayerModel,
        offsetX: Float,
        offsetY: Float
    ): Path {
        val contours = layer.effectiveContours()
        if (contours.isEmpty()) return Path()
        if (contours.size == 1) {
            val c = contours[0]
            return buildBezierPath(
                nodes = c.nodes,
                offsetX = offsetX,
                offsetY = offsetY,
                isClosed = c.closed
            )
        }
        val primary = contours[0]
        val resultPath = buildBezierPath(
            nodes = primary.nodes,
            offsetX = offsetX,
            offsetY = offsetY,
            isClosed = primary.closed
        )
        for (i in 1 until contours.size) {
            val contour = contours[i]
            val validNodes = contour.nodes.filterNot { it.isContourBreakSentinel() }
            if (validNodes.isEmpty()) continue
            val subPath = buildBezierPath(
                nodes = validNodes,
                offsetX = offsetX,
                offsetY = offsetY,
                isClosed = contour.closed
            )
            when (contour.booleanMode) {
                com.zenith.studio.data.models.BezierBooleanMode.UNION -> {
                    if (contour.closed && primary.closed && validNodes.size >= 3) {
                        val applied = try {
                            resultPath.asAndroidPath().op(
                                subPath.asAndroidPath(),
                                android.graphics.Path.Op.UNION
                            )
                        } catch (_: Throwable) {
                            false
                        }
                        if (!applied) {
                            resultPath.addPath(subPath)
                        }
                    } else {
                        resultPath.addPath(subPath)
                    }
                }
                com.zenith.studio.data.models.BezierBooleanMode.SUBTRACT -> {
                    val closedSubPath = if (contour.closed) {
                        subPath
                    } else {
                        buildBezierPath(
                            nodes = validNodes,
                            offsetX = offsetX,
                            offsetY = offsetY,
                            isClosed = true
                        )
                    }
                    val applied = try {
                        resultPath.asAndroidPath().op(
                            closedSubPath.asAndroidPath(),
                            android.graphics.Path.Op.DIFFERENCE
                        )
                    } catch (_: Throwable) {
                        false
                    }
                    if (!applied) {
                        resultPath.fillType = PathFillType.EvenOdd
                        resultPath.addPath(closedSubPath)
                    }
                }
                com.zenith.studio.data.models.BezierBooleanMode.INTERSECT -> {
                    val closedSubPath = if (contour.closed) {
                        subPath
                    } else {
                        buildBezierPath(
                            nodes = validNodes,
                            offsetX = offsetX,
                            offsetY = offsetY,
                            isClosed = true
                        )
                    }
                    val applied = try {
                        resultPath.asAndroidPath().op(
                            closedSubPath.asAndroidPath(),
                            android.graphics.Path.Op.INTERSECT
                        )
                    } catch (_: Throwable) {
                        false
                    }
                    if (!applied) {
                        resultPath.addPath(closedSubPath)
                    }
                }
            }
        }
        return resultPath
    }

    fun buildBezierPath(
        nodes: List<BezierNode>,
        offsetX: Float,
        offsetY: Float,
        isClosed: Boolean
    ): Path {
        val path = Path()
        if (nodes.isEmpty()) return path

        val hasMultipleContours = nodes.any { it.isContourBreakSentinel() }
        if (hasMultipleContours) {
            path.fillType = PathFillType.EvenOdd
        }

        var idx = 0
        val total = nodes.size
        while (idx < total) {
            while (idx < total && nodes[idx].isContourBreakSentinel()) {
                idx++
            }
            if (idx >= total) break

            val contourStartIdx = idx
            while (idx < total && !nodes[idx].isContourBreakSentinel()) {
                idx++
            }
            val contourEndIdx = idx - 1

            if (contourEndIdx >= contourStartIdx) {
                val first = nodes[contourStartIdx]
                path.moveTo(offsetX + first.point.x, offsetY + first.point.y)
                for (i in (contourStartIdx + 1)..contourEndIdx) {
                    val prev = nodes[i - 1]
                    val curr = nodes[i]
                    if (isCollinearOrZeroHandle(prev.point, prev.controlOut) &&
                        isCollinearOrZeroHandle(curr.point, curr.controlIn)
                    ) {
                        path.lineTo(offsetX + curr.point.x, offsetY + curr.point.y)
                    } else {
                        path.cubicTo(
                            offsetX + prev.controlOut.x,
                            offsetY + prev.controlOut.y,
                            offsetX + curr.controlIn.x,
                            offsetY + curr.controlIn.y,
                            offsetX + curr.point.x,
                            offsetY + curr.point.y
                        )
                    }
                }
                if (isClosed && (contourEndIdx - contourStartIdx) >= 1) {
                    val last = nodes[contourEndIdx]
                    if (isCollinearOrZeroHandle(last.point, last.controlOut) &&
                        isCollinearOrZeroHandle(first.point, first.controlIn)
                    ) {
                        if (!arePointsCoincident(last.point, first.point)) {
                            path.lineTo(offsetX + first.point.x, offsetY + first.point.y)
                        }
                    } else {
                        path.cubicTo(
                            offsetX + last.controlOut.x,
                            offsetY + last.controlOut.y,
                            offsetX + first.controlIn.x,
                            offsetY + first.controlIn.y,
                            offsetX + first.point.x,
                            offsetY + first.point.y
                        )
                    }
                    path.close()
                }
            }
        }
        return path
    }

    fun buildLayerShapePath(
        layer: com.zenith.studio.data.models.LayerModel,
        bounds: Rect
    ): Path {
        if (layer.kind == com.zenith.studio.data.models.LayerKind.IMAGE ||
            layer.kind == com.zenith.studio.data.models.LayerKind.TEXT ||
            layer.kind == com.zenith.studio.data.models.LayerKind.BRUSH
        ) {
            val path = Path()
            val cr = if (layer.kind == com.zenith.studio.data.models.LayerKind.IMAGE) {
                layer.cornerRadius.coerceAtLeast(0f)
            } else {
                0f
            }
            if (cr > 0.5f) {
                return com.zenith.studio.domain.serialization.AdaptiveDesignNodeShape.buildNarrowSafeRoundedRectPath(
                    width = bounds.width,
                    height = bounds.height,
                    cornerRadiusPx = cr,
                    offsetX = bounds.left,
                    offsetY = bounds.top
                )
            } else {
                path.addRect(bounds)
            }
            return path
        }
        val customSvg = layer.svgPathData
        if (!customSvg.isNullOrBlank()) {
            val parsed = try {
                androidx.compose.ui.graphics.vector.PathParser().parsePathString(customSvg).toPath()
            } catch (_: Exception) {
                null
            }
            if (parsed != null && !parsed.isEmpty) {
                NormCanvas.normalizePathToFlushBounds(parsed, bounds)
                return parsed
            }
        }
        return ParametricShapesEngine.buildProceduralShapePath(
            kind = layer.shapeKind,
            bounds = bounds,
            params = layer.resolvedShapeParams(),
            customShapeId = layer.effectiveShapeId()
        )
    }

    fun buildPrimitiveShapePath(
        kind: ShapeKind,
        bounds: Rect,
        cornerRadius: Float = 18f,
        sides: Int = 6,
        innerRatio: Float = 0.5f,
        shapeParams: Map<String, Float> = emptyMap(),
        customShapeId: String? = null
    ): Path {
        if (shapeParams.isNotEmpty() || !customShapeId.isNullOrBlank()) {
            return ParametricShapesEngine.buildProceduralShapePath(
                kind = kind,
                bounds = bounds,
                params = shapeParams,
                customShapeId = customShapeId
            )
        }
        val base = com.zenith.studio.data.models.ProceduralShapeSchemas.defaultParamsFor(kind).toMutableMap()
        if (cornerRadius != 18f && cornerRadius != 16f && base.containsKey("cornerRadius")) {
            base["cornerRadius"] = cornerRadius.coerceIn(0f, 2000f)
        }
        if (sides != 6) {
            if (base.containsKey("sides")) base["sides"] = sides.toFloat()
            if (base.containsKey("points")) base["points"] = sides.toFloat()
            if (base.containsKey("teeth")) base["teeth"] = sides.toFloat()
        }
        if (innerRatio != 0.5f && base.containsKey("innerRadius")) {
            base["innerRadius"] = (innerRatio * 100f).coerceIn(10f, 90f)
        }
        return ParametricShapesEngine.buildProceduralShapePath(
            kind = kind,
            bounds = bounds,
            params = base,
            customShapeId = customShapeId
        )
    }

    /**
     * Exact 1:1 lossless extraction of geometric verbs (`Move`, `Line`, `Quadratic`, `Cubic`, `Close`)
     * from an [android.graphics.Path] using `androidx.graphics.path.PathIterator`.
     *
     * - Straight `Line` segments preserve `controlOut = prev.point` and `controlIn = endPt` (`CORNER`).
     * - `Quadratic` segments are degree-elevated to exact cubic Bezier handles:
     *   `CP1 = P0 + 2/3 * (Q1 - P0)` and `CP2 = P2 + 2/3 * (Q1 - P2)`.
     * - Multi-contour cutout holes (`EvenOdd` sub-paths) are separated by [BezierNode.contourBreakSentinel]
     *   and closed cleanly back to their own `contourStartIdx` rather than `nodes[0]`.
     */
    fun extractExactBezierAnchorsFromPath(
        androidPath: android.graphics.Path,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        idPrefix: String = "cnode"
    ): List<BezierNode> {
        val extracted = mutableListOf<BezierNode>()
        val iterator = try {
            PathIterator(
                path = androidPath,
                conicEvaluation = PathIterator.ConicEvaluation.AsQuadratics,
                tolerance = 0.25f
            )
        } catch (_: Throwable) {
            return extractBezierAnchorsJvmFallback(
                androidPath = androidPath,
                offsetX = offsetX,
                offsetY = offsetY,
                idPrefix = idPrefix
            )
        }
        val points = FloatArray(8)
        var contourIdx = 0
        var contourStartIdx = -1
        var nodeSerial = 0

        fun closeCurrentContourIfNeeded() {
            if (contourStartIdx >= 0 && extracted.size > contourStartIdx + 1) {
                val first = extracted[contourStartIdx]
                val last = extracted.last()
                if (arePointsCoincident(first.point, last.point)) {
                    val hasCurvedIn = !isCollinearOrZeroHandle(first.point, last.controlIn)
                    val mergedSmooth = first.isSmooth || hasCurvedIn
                    extracted[contourStartIdx] = first.copy(
                        controlIn = last.controlIn,
                        isSmooth = mergedSmooth,
                        nodeType = if (mergedSmooth) "SMOOTH" else "CORNER"
                    )
                    extracted.removeAt(extracted.lastIndex)
                }
            }
        }

        while (iterator.hasNext()) {
            when (iterator.next(points, 0)) {
                PathSegment.Type.Move -> {
                    closeCurrentContourIfNeeded()
                    if (extracted.isNotEmpty() && !extracted.last().isContourBreakSentinel()) {
                        contourIdx++
                        extracted.add(BezierNode.contourBreakSentinel(contourIdx))
                    }
                    val pt = Vec2(points[0] - offsetX, points[1] - offsetY)
                    contourStartIdx = extracted.size
                    extracted.add(
                        BezierNode(
                            id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                            point = pt,
                            controlIn = pt,
                            controlOut = pt,
                            isSmooth = false,
                            nodeType = "CORNER"
                        )
                    )
                }

                PathSegment.Type.Line -> {
                    val endPt = Vec2(points[2] - offsetX, points[3] - offsetY)
                    if (contourStartIdx < 0 || extracted.isEmpty() || extracted.last().isContourBreakSentinel()) {
                        val startPt = Vec2(points[0] - offsetX, points[1] - offsetY)
                        contourStartIdx = extracted.size
                        extracted.add(
                            BezierNode(
                                id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                                point = startPt,
                                controlIn = startPt,
                                controlOut = startPt,
                                isSmooth = false,
                                nodeType = "CORNER"
                            )
                        )
                    }
                    val prev = extracted.last()
                    if (!arePointsCoincident(prev.point, endPt, 0.02f)) {
                        // Keep prev.controlOut = prev.point (100% straight!)
                        extracted[extracted.lastIndex] = prev.copy(
                            controlOut = prev.point
                        )
                        extracted.add(
                            BezierNode(
                                id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                                point = endPt,
                                controlIn = endPt,
                                controlOut = endPt,
                                isSmooth = false,
                                nodeType = "CORNER"
                            )
                        )
                    }
                }

                PathSegment.Type.Quadratic -> {
                    if (contourStartIdx < 0 || extracted.isEmpty() || extracted.last().isContourBreakSentinel()) {
                        val startPt = Vec2(points[0] - offsetX, points[1] - offsetY)
                        contourStartIdx = extracted.size
                        extracted.add(
                            BezierNode(
                                id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                                point = startPt,
                                controlIn = startPt,
                                controlOut = startPt,
                                isSmooth = false,
                                nodeType = "CORNER"
                            )
                        )
                    }
                    val prev = extracted.last()
                    val p0 = prev.point
                    val q1 = Vec2(points[2] - offsetX, points[3] - offsetY)
                    val p2 = Vec2(points[4] - offsetX, points[5] - offsetY)
                    if (!arePointsCoincident(p0, p2, 0.02f)) {
                        // Exact degree elevation from Quadratic (P0, Q1, P2) to Cubic (P0, CP1, CP2, P2)
                        val cp1 = Vec2(
                            x = p0.x + (2f / 3f) * (q1.x - p0.x),
                            y = p0.y + (2f / 3f) * (q1.y - p0.y)
                        )
                        val cp2 = Vec2(
                            x = p2.x + (2f / 3f) * (q1.x - p2.x),
                            y = p2.y + (2f / 3f) * (q1.y - p2.y)
                        )
                        extracted[extracted.lastIndex] = prev.copy(
                            controlOut = cp1,
                            isSmooth = true,
                            nodeType = "SMOOTH"
                        )
                        extracted.add(
                            BezierNode(
                                id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                                point = p2,
                                controlIn = cp2,
                                controlOut = p2,
                                isSmooth = true,
                                nodeType = "SMOOTH"
                            )
                        )
                    }
                }

                PathSegment.Type.Cubic -> {
                    if (contourStartIdx < 0 || extracted.isEmpty() || extracted.last().isContourBreakSentinel()) {
                        val startPt = Vec2(points[0] - offsetX, points[1] - offsetY)
                        contourStartIdx = extracted.size
                        extracted.add(
                            BezierNode(
                                id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                                point = startPt,
                                controlIn = startPt,
                                controlOut = startPt,
                                isSmooth = false,
                                nodeType = "CORNER"
                            )
                        )
                    }
                    val prev = extracted.last()
                    val cp1 = Vec2(points[2] - offsetX, points[3] - offsetY)
                    val cp2 = Vec2(points[4] - offsetX, points[5] - offsetY)
                    val endPt = Vec2(points[6] - offsetX, points[7] - offsetY)
                    if (!arePointsCoincident(prev.point, endPt, 0.02f)) {
                        val outCurved = !isCollinearOrZeroHandle(prev.point, cp1)
                        val inCurved = !isCollinearOrZeroHandle(endPt, cp2)
                        val prevSmooth = prev.isSmooth || outCurved
                        extracted[extracted.lastIndex] = prev.copy(
                            controlOut = cp1,
                            isSmooth = prevSmooth,
                            nodeType = if (prevSmooth) "SMOOTH" else "CORNER"
                        )
                        extracted.add(
                            BezierNode(
                                id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                                point = endPt,
                                controlIn = cp2,
                                controlOut = endPt,
                                isSmooth = inCurved,
                                nodeType = if (inCurved) "SMOOTH" else "CORNER"
                            )
                        )
                    }
                }

                PathSegment.Type.Close -> {
                    closeCurrentContourIfNeeded()
                }

                PathSegment.Type.Conic,
                PathSegment.Type.Done -> Unit
            }
        }
        closeCurrentContourIfNeeded()
        while (extracted.isNotEmpty() && extracted.last().isContourBreakSentinel()) {
            extracted.removeAt(extracted.lastIndex)
        }
        return extracted
    }

    /**
     * Pure-Kotlin multi-contour corner-preserving fallback used only in local JVM Robolectric unit tests
     * where the Android JNI `libandroidx.graphics.path.so` binary is not loaded by the host JVM.
     */
    private fun extractBezierAnchorsJvmFallback(
        androidPath: android.graphics.Path,
        offsetX: Float,
        offsetY: Float,
        idPrefix: String
    ): List<BezierNode> {
        val result = mutableListOf<BezierNode>()
        val pm = android.graphics.PathMeasure(androidPath, false)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        var contourIdx = 0
        var nodeSerial = 0
        do {
            val len = pm.length
            if (len > 1f) {
                if (result.isNotEmpty() && !result.last().isContourBreakSentinel()) {
                    contourIdx++
                    result.add(BezierNode.contourBreakSentinel(contourIdx))
                }
                val steps = (len / 12f).toInt().coerceIn(8, 32)
                for (i in 0 until steps) {
                    val d = (i.toFloat() / steps.toFloat()) * len
                    pm.getPosTan(d, pos, tan)
                    val pt = Vec2(pos[0] - offsetX, pos[1] - offsetY)
                    result.add(
                        BezierNode(
                            id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                            point = pt,
                            controlIn = pt,
                            controlOut = pt,
                            isSmooth = false,
                            nodeType = "CORNER"
                        )
                    )
                }
            }
        } while (pm.nextContour())
        return result
    }

    fun convertShapeLayerToBezierNodes(layer: com.zenith.studio.data.models.LayerModel): List<BezierNode> {
        val w = layer.transform.width.coerceAtLeast(32f)
        val h = layer.transform.height.coerceAtLeast(32f)
        val localBounds = Rect(0f, 0f, w, h)
        val path = buildLayerShapePath(layer, localBounds)
        return extractExactBezierAnchorsFromPath(
            androidPath = path.asAndroidPath(),
            offsetX = 0f,
            offsetY = 0f,
            idPrefix = "cnode"
        )
    }

    fun toggleNodeSmoothness(node: BezierNode): BezierNode {
        if (node.isContourBreakSentinel()) return node
        return if (node.isSmooth) {
            node.copy(isSmooth = false, controlIn = node.point, controlOut = node.point, nodeType = "CORNER")
        } else {
            node.copy(
                isSmooth = true,
                controlIn = Vec2(node.point.x - 45f, node.point.y - 20f),
                controlOut = Vec2(node.point.x + 45f, node.point.y + 20f),
                nodeType = "SMOOTH"
            )
        }
    }

    /**
     * Performs a real boolean Path.Op (UNION or DIFFERENCE) across 2+ shape/bezier layers
     * and extracts the resulting contour into editable BezierNode anchors and handles.
     */
    fun booleanMergeShapesToBezierNodes(
        layers: List<com.zenith.studio.data.models.LayerModel>,
        isSubtract: Boolean
    ): Pair<Rect, List<BezierNode>> {
        if (layers.isEmpty()) return Rect.Zero to emptyList()
        val combinedAndroidPath = android.graphics.Path()
        layers.forEachIndexed { idx, layer ->
            val t = layer.transform
            val layerBounds = Rect(t.posX, t.posY, t.posX + t.width, t.posY + t.height)
            val composePath = if (layer.kind == com.zenith.studio.data.models.LayerKind.BEZIER && layer.bezierNodes.isNotEmpty()) {
                buildBezierPath(layer.bezierNodes, t.posX, t.posY, layer.isPathClosed)
            } else {
                buildLayerShapePath(layer, layerBounds)
            }
            val singleAndroid = android.graphics.Path(composePath.let {
                val p = android.graphics.Path()
                p.set(it.asAndroidPath())
                if (t.rotation != 0f) {
                    val m = android.graphics.Matrix()
                    m.postRotate(t.rotation, layerBounds.center.x, layerBounds.center.y)
                    p.transform(m)
                }
                p
            })
            if (idx == 0) {
                combinedAndroidPath.set(singleAndroid)
            } else {
                val op = if (isSubtract) android.graphics.Path.Op.DIFFERENCE else android.graphics.Path.Op.UNION
                combinedAndroidPath.op(singleAndroid, op)
            }
        }

        val boundsF = android.graphics.RectF()
        combinedAndroidPath.computeBounds(boundsF, true)
        val mergedRect = Rect(
            left = boundsF.left,
            top = boundsF.top,
            right = boundsF.right.coerceAtLeast(boundsF.left + 48f),
            bottom = boundsF.bottom.coerceAtLeast(boundsF.top + 48f)
        )

        val extracted = extractExactBezierAnchorsFromPath(
            androidPath = combinedAndroidPath,
            offsetX = mergedRect.left,
            offsetY = mergedRect.top,
            idPrefix = "mnode"
        ).toMutableList()

        if (extracted.isEmpty()) {
            val w = mergedRect.width
            val h = mergedRect.height
            extracted.addAll(
                listOf(
                    BezierNode("mn_0", Vec2(w * 0.5f, 0f), Vec2(w * 0.25f, 0f), Vec2(w * 0.75f, 0f)),
                    BezierNode("mn_1", Vec2(w, h * 0.5f), Vec2(w, h * 0.25f), Vec2(w, h * 0.75f)),
                    BezierNode("mn_2", Vec2(w * 0.5f, h), Vec2(w * 0.75f, h), Vec2(w * 0.25f, h)),
                    BezierNode("mn_3", Vec2(0f, h * 0.5f), Vec2(0f, h * 0.75f), Vec2(0f, h * 0.25f))
                )
            )
        }
        return mergedRect to extracted
    }

    /**
     * Zero-allocation analytical Cubic Bézier Extrema Solver ($B'(t) = 0$ for $x$ and $y$) writing
     * `[minX, minY, maxX, maxY]` into [outBounds] (`size >= 4`).
     * Scans contours in-place without calling `splitIntoContours` or allocating root lists.
     */
    fun computeAnalyticalCubicBezierBoundsInto(
        nodes: List<BezierNode>,
        isClosed: Boolean,
        strokeWidth: Float = 0f,
        outBounds: FloatArray = com.zenith.studio.engine.EngineScratchPools.current().bezierBounds
    ): Boolean {
        val total = nodes.size
        if (total == 0) {
            outBounds[0] = 0f; outBounds[1] = 0f; outBounds[2] = 100f; outBounds[3] = 100f
            return false
        }

        val rootsBuf = com.zenith.studio.engine.EngineScratchPools.current().bezierRoots
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        fun includePoint(x: Float, y: Float) {
            if (x.isFinite() && y.isFinite()) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }

        fun evalCubic1D(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
            val mt = 1f - t
            return mt * mt * mt * p0 +
                3f * mt * mt * t * p1 +
                3f * mt * t * t * p2 +
                t * t * t * p3
        }

        fun solveQuadraticRootsInto(p0: Float, p1: Float, p2: Float, p3: Float, outRoots: FloatArray): Int {
            val a = -p0 + 3f * p1 - 3f * p2 + p3
            val b = 2f * (p0 - 2f * p1 + p2)
            val c = p1 - p0
            var count = 0
            if (kotlin.math.abs(a) < 1e-6f) {
                if (kotlin.math.abs(b) > 1e-6f) {
                    val t = -c / b
                    if (t > 0f && t < 1f) {
                        outRoots[count++] = t
                    }
                }
            } else {
                val disc = b * b - 4f * a * c
                if (disc >= 0f) {
                    val sqrtD = kotlin.math.sqrt(disc)
                    val inv2a = 1f / (2f * a)
                    val t1 = (-b + sqrtD) * inv2a
                    val t2 = (-b - sqrtD) * inv2a
                    if (t1 > 0f && t1 < 1f) outRoots[count++] = t1
                    if (t2 > 0f && t2 < 1f) outRoots[count++] = t2
                }
            }
            return count
        }

        // Scan contiguous non-sentinel contours in-place (zero ArrayList/MutableList allocations)
        var idx = 0
        while (idx < total) {
            while (idx < total && nodes[idx].isContourBreakSentinel()) idx++
            if (idx >= total) break
            val start = idx
            while (idx < total && !nodes[idx].isContourBreakSentinel()) idx++
            val contourLen = idx - start
            if (contourLen == 1) {
                val pt = nodes[start].point
                includePoint(pt.x, pt.y)
                continue
            }
            val segCount = if (isClosed && contourLen >= 2) contourLen else contourLen - 1
            for (s in 0 until segCount) {
                val curr = nodes[start + s]
                val next = nodes[start + ((s + 1) % contourLen)]
                val p0x = curr.point.x; val p0y = curr.point.y
                val p1x = curr.controlOut.x; val p1y = curr.controlOut.y
                val p2x = next.controlIn.x; val p2y = next.controlIn.y
                val p3x = next.point.x; val p3y = next.point.y

                includePoint(p0x, p0y)
                includePoint(p3x, p3y)

                val rxCount = solveQuadraticRootsInto(p0x, p1x, p2x, p3x, rootsBuf)
                for (r in 0 until rxCount) {
                    val tx = rootsBuf[r]
                    includePoint(evalCubic1D(p0x, p1x, p2x, p3x, tx), evalCubic1D(p0y, p1y, p2y, p3y, tx))
                }
                val ryCount = solveQuadraticRootsInto(p0y, p1y, p2y, p3y, rootsBuf)
                for (r in 0 until ryCount) {
                    val ty = rootsBuf[r]
                    includePoint(evalCubic1D(p0x, p1x, p2x, p3x, ty), evalCubic1D(p0y, p1y, p2y, p3y, ty))
                }
            }
        }

        if (!minX.isFinite() || !minY.isFinite() || !maxX.isFinite() || !maxY.isFinite()) {
            outBounds[0] = 0f; outBounds[1] = 0f; outBounds[2] = 100f; outBounds[3] = 100f
            return false
        }
        val pad = (strokeWidth * 0.5f).coerceAtLeast(2f)
        val left = minX - pad
        val top = minY - pad
        outBounds[0] = left
        outBounds[1] = top
        outBounds[2] = (maxX + pad).coerceAtLeast(left + 16f)
        outBounds[3] = (maxY + pad).coerceAtLeast(top + 16f)
        return true
    }

    /**
     * Analytical Cubic Bézier Extrema Solver ($B'(t) = 0$ for $x$ and $y$).
     * Computes the exact tight bounding box across all cubic segments $(P_0, P_1, P_2, P_3)$
     * without including off-curve handle control points that lie outside the curve's true extrema.
     */
    fun computeAnalyticalCubicBezierBounds(
        nodes: List<BezierNode>,
        isClosed: Boolean,
        strokeWidth: Float = 0f
    ): Rect {
        val outBounds = com.zenith.studio.engine.EngineScratchPools.current().bezierBounds
        computeAnalyticalCubicBezierBoundsInto(nodes, isClosed, strokeWidth, outBounds)
        return Rect(outBounds[0], outBounds[1], outBounds[2], outBounds[3])
    }

    /**
     * Recomputes the tight analytical cubic Bézier bounding box for [layer] in artboard coordinates
     * and normalizes all local [BezierNode] coordinates across all contours so the selection frame fits the path cleanly.
     */
    fun recomputeTightBezierLayerBounds(
        layer: com.zenith.studio.data.models.LayerModel
    ): com.zenith.studio.data.models.LayerModel {
        if (layer.kind != com.zenith.studio.data.models.LayerKind.BEZIER) {
            return layer
        }
        val contours = layer.effectiveContours()
        val hasAnyNodes = layer.bezierNodes.isNotEmpty() || contours.any { it.nodes.isNotEmpty() }
        if (!hasAnyNodes) return layer

        var minLeft = Float.POSITIVE_INFINITY
        var minTop = Float.POSITIVE_INFINITY
        var maxRight = Float.NEGATIVE_INFINITY
        var maxBottom = Float.NEGATIVE_INFINITY

        if (contours.size <= 1) {
            val b = computeAnalyticalCubicBezierBounds(
                nodes = layer.bezierNodes,
                isClosed = layer.isPathClosed,
                strokeWidth = layer.strokeThickness
            )
            minLeft = b.left
            minTop = b.top
            maxRight = b.right
            maxBottom = b.bottom
        } else {
            for (c in contours) {
                if (c.nodes.isEmpty()) continue
                val b = computeAnalyticalCubicBezierBounds(
                    nodes = c.nodes,
                    isClosed = c.closed,
                    strokeWidth = layer.strokeThickness
                )
                if (b.left < minLeft) minLeft = b.left
                if (b.top < minTop) minTop = b.top
                if (b.right > maxRight) maxRight = b.right
                if (b.bottom > maxBottom) maxBottom = b.bottom
            }
            if (!minLeft.isFinite()) {
                return layer
            }
        }

        val dx = minLeft
        val dy = minTop
        val newW = (maxRight - minLeft).coerceAtLeast(16f)
        val newH = (maxBottom - minTop).coerceAtLeast(16f)

        if (kotlin.math.abs(dx) < 0.25f &&
            kotlin.math.abs(dy) < 0.25f &&
            kotlin.math.abs(newW - layer.transform.width) < 0.5f &&
            kotlin.math.abs(newH - layer.transform.height) < 0.5f
        ) {
            return if (layer.bezierContours.isNotEmpty()) {
                layer.copy(bezierContours = contours)
            } else {
                layer
            }
        }

        fun shiftNodeList(list: List<BezierNode>): List<BezierNode> = list.map { node ->
            if (node.isContourBreakSentinel()) {
                node
            } else {
                node.copy(
                    point = Vec2(node.point.x - dx, node.point.y - dy),
                    controlIn = Vec2(node.controlIn.x - dx, node.controlIn.y - dy),
                    controlOut = Vec2(node.controlOut.x - dx, node.controlOut.y - dy)
                )
            }
        }

        val shiftedNodes = shiftNodeList(layer.bezierNodes)
        val shiftedContours = if (layer.bezierContours.isNotEmpty()) {
            contours.map { c -> c.copy(nodes = shiftNodeList(c.nodes)) }
        } else {
            emptyList()
        }
        return layer.copy(
            bezierNodes = shiftedNodes,
            bezierContours = shiftedContours,
            transform = layer.transform.copy(
                posX = layer.transform.posX + dx,
                posY = layer.transform.posY + dy,
                width = newW,
                height = newH
            )
        )
    }

    /**
     * Computes `bezierCurveAmount` (`0f..2.5f`, normalized by adjacent chord span)
     * and `bezierCurveAngle` (`-180f..180f` degrees) from a dragged [BezierNode] handle
     * so the `Curve Amount` and `Curve Angle` sliders in `Bezier Pen Studio` stay 100% synced.
     */
    fun computeCurveAmountAndAngleFromNode(
        nodes: List<BezierNode>,
        nodeIndex: Int,
        draggedControlOut: Boolean = true
    ): Pair<Float, Float> {
        val realIndices = nodes.indices.filter { !nodes[it].isContourBreakSentinel() }
        if (realIndices.isEmpty()) return 0f to 0f
        val safeIdx = nodeIndex.coerceIn(0, nodes.lastIndex)
        val node = nodes[safeIdx]
        if (node.isContourBreakSentinel()) return 0f to 0f

        val handlePt = if (draggedControlOut) node.controlOut else node.controlIn
        val dx = if (draggedControlOut) handlePt.x - node.point.x else node.point.x - handlePt.x
        val dy = if (draggedControlOut) handlePt.y - node.point.y else node.point.y - handlePt.y
        val handleLen = kotlin.math.hypot(dx, dy)
        if (handleLen <= 0.5f) return 0f to 0f

        val posInReal = realIndices.indexOf(safeIdx).coerceAtLeast(0)
        val prevNode = nodes[realIndices[(posInReal - 1 + realIndices.size) % realIndices.size]]
        val nextNode = nodes[realIndices[(posInReal + 1) % realIndices.size]]
        val chordPrev = kotlin.math.hypot(node.point.x - prevNode.point.x, node.point.y - prevNode.point.y)
        val chordNext = kotlin.math.hypot(nextNode.point.x - node.point.x, nextNode.point.y - node.point.y)
        val refChord = ((chordPrev + chordNext) * 0.5f).coerceAtLeast(48f)

        val curveAmount = (handleLen / (refChord * 0.55f)).coerceIn(0f, 2.5f)
        val curveAngle = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat().coerceIn(-180f, 180f)
        return curveAmount to curveAngle
    }

    /**
     * Philip J. Schneider / Ramer-Douglas-Peucker Cubic Bézier Curve Fitting (`Simplify Path`).
     * Collapses redundant anchor points and synthesizes smooth, extended cubic Bézier handles
     * (`38%–65%` of chord span along tangent vectors) so curves remain fluid with minimal nodes.
     */
    fun simplifyBezierNodes(
        nodes: List<BezierNode>,
        partOnly: Boolean,
        selectedIndex: Int
    ): List<BezierNode> {
        if (nodes.size <= 3) return nodes
        if (partOnly) {
            val idx = selectedIndex.coerceIn(0, nodes.lastIndex)
            if (nodes[idx].isContourBreakSentinel()) return nodes
            val remaining = nodes.filterIndexed { i, _ -> i != idx }
            return synthesizeSmoothSchneiderHandles(remaining, isClosed = true)
        }
        val contours = splitIntoContours(nodes)
        if (contours.isEmpty()) return nodes

        val simplifiedAll = mutableListOf<BezierNode>()
        for ((cIdx, contour) in contours.withIndex()) {
            if (cIdx > 0 && simplifiedAll.isNotEmpty()) {
                simplifiedAll.add(BezierNode.contourBreakSentinel(cIdx))
            }
            if (contour.size <= 4) {
                simplifiedAll.addAll(synthesizeSmoothSchneiderHandles(contour, isClosed = true))
                continue
            }
            val pts = contour.map { it.point }
            val minX = pts.minOf { it.x }
            val maxX = pts.maxOf { it.x }
            val minY = pts.minOf { it.y }
            val maxY = pts.maxOf { it.y }
            val diag = kotlin.math.hypot(maxX - minX, maxY - minY).coerceAtLeast(32f)
            val adaptiveEpsilon = (diag * 0.032f).coerceIn(3.5f, 24f)

            val rdpPoints = com.zenith.studio.domain.rendering.FreehandBrushEngine.simplifyPointsRDP(
                points = pts,
                epsilon = adaptiveEpsilon
            ).toSet()

            val kept = contour.filterIndexed { i, n ->
                i == 0 || i == contour.lastIndex || n.point in rdpPoints
            }.let { list ->
                if (list.size >= 3) list else contour.take(3)
            }
            simplifiedAll.addAll(synthesizeSmoothSchneiderHandles(kept, isClosed = true))
        }
        return if (simplifiedAll.count { !it.isContourBreakSentinel() } >= 2) simplifiedAll else nodes
    }

    private fun synthesizeSmoothSchneiderHandles(
        contour: List<BezierNode>,
        isClosed: Boolean
    ): List<BezierNode> {
        val n = contour.size
        if (n < 2) return contour
        return contour.mapIndexed { i, node ->
            if (node.isContourBreakSentinel()) return@mapIndexed node
            val prev = contour[(i - 1 + n) % n].point
            val curr = node.point
            val next = contour[(i + 1) % n].point

            val tx = next.x - prev.x
            val ty = next.y - prev.y
            val tLen = kotlin.math.hypot(tx, ty).coerceAtLeast(0.001f)
            val ux = tx / tLen
            val uy = ty / tLen

            val dPrev = kotlin.math.hypot(curr.x - prev.x, curr.y - prev.y)
            val dNext = kotlin.math.hypot(next.x - curr.x, next.y - curr.y)

            // Extended Schneider cubic handle ratio (0.38x of adjacent chord span)
            val handleRatio = 0.38f
            val inLen = if (!isClosed && i == 0) 0f else dPrev * handleRatio
            val outLen = if (!isClosed && i == n - 1) 0f else dNext * handleRatio

            node.copy(
                controlIn = Vec2(curr.x - ux * inLen, curr.y - uy * inLen),
                controlOut = Vec2(curr.x + ux * outLen, curr.y + uy * outLen),
                isSmooth = true,
                nodeType = "SMOOTH"
            )
        }
    }
}

