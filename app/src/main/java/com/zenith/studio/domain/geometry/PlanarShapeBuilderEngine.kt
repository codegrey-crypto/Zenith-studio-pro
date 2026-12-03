package com.zenith.studio.domain.geometry

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidPath
import androidx.graphics.path.PathIterator
import androidx.graphics.path.PathSegment
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.LiveCompoundOp
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * Single planar computational geometry authority for Zenith Studio's Shape Builder Tool:
 * 1. Planar Face Arrangement (disjoint atomic closed faces across 2+ overlapping vector layers)
 * 2. Selective subset Merge / Subtract & Bulk Boolean (Bottom - Union(Upper)) with optional corner filleting
 * 3. Exact Cyclic Post-Boolean Corner Fillet Engine via PathIterator vertex extraction + cyclic seam cleaning
 *    (rounds convex outer corners, concave inner notches, AND perimeter edge-exit T-corners with exact circular-arc cubics)
 * 4. Real-time Non-Destructive Live Compound Group evaluator (`Subtract`/`Union`/`Intersect`/`Exclude` + Fillet)
 *    and pixel-identical static Bezier baker (shared by Bake to Static Path and Group Merge).
 */
object PlanarShapeBuilderEngine {

    private const val VERTEX_EPSILON_PX = 0.5f
    private const val MIN_FILLET_TURN_RAD = 0.034906585f // 2 degrees
    private const val MAX_FILLET_TURN_RAD = 3.106686f    // 178 degrees
    private const val COLLINEAR_PERP_EPS_PX = 0.25f

    data class PlanarFace(
        val id: String,
        val path: Path,
        val bounds: RectF,
        val centroid: Vec2,
        val sourceLayerIds: Set<String>,
        val polygon: List<Vec2> = emptyList()
    )

    data class FilletResult(
        val path: Path,
        val nodes: List<BezierNode>,
        val bounds: RectF,
        val convexFilletedCount: Int,
        val concaveFilletedCount: Int
    )

    /**
     * Builds the world-space Android [Path] for a vector [layer] (`SHAPE` or `BEZIER`),
     * including rotation and non-unit scale around its transform pivot.
     */
    fun buildWorldAndroidPath(layer: LayerModel): Path {
        val t = layer.transform
        val layerBounds = Rect(
            left = t.posX,
            top = t.posY,
            right = t.posX + t.width.coerceAtLeast(1f),
            bottom = t.posY + t.height.coerceAtLeast(1f)
        )
        val composePath = if (layer.kind == LayerKind.BEZIER && layer.bezierNodes.isNotEmpty()) {
            BezierUtils.buildBezierPath(layer.bezierNodes, t.posX, t.posY, layer.isPathClosed)
        } else {
            BezierUtils.buildLayerShapePath(layer, layerBounds)
        }
        val out = Path()
        out.set(composePath.asAndroidPath())
        val pivotX = layerBounds.left + layerBounds.width * t.pivotX.coerceIn(0f, 1f)
        val pivotY = layerBounds.top + layerBounds.height * t.pivotY.coerceIn(0f, 1f)
        if (abs(t.scaleX - 1f) > 0.001f || abs(t.scaleY - 1f) > 0.001f || abs(t.rotation) > 0.01f) {
            val m = Matrix()
            if (abs(t.scaleX - 1f) > 0.001f || abs(t.scaleY - 1f) > 0.001f) {
                m.postScale(t.scaleX, t.scaleY, pivotX, pivotY)
            }
            if (abs(t.rotation) > 0.01f) {
                m.postRotate(t.rotation, pivotX, pivotY)
            }
            out.transform(m)
        }
        return out
    }

    /**
     * Deterministic multi-child planar boolean evaluator:
     * - `base = vectorChildren[0]` (bottom-most child in stack order)
     * - `modifiers = vectorChildren.drop(1)`
     * - `SUBTRACT`: `M = union(modifiers)`, then `difference(base, M)` (zero duplicate-overlap corruption)
     * - `UNION`: `union([base, ...modifiers])` (single unified silhouette, zero internal seams)
     * - `INTERSECT`: `intersection(base, union(modifiers))`
     * - `EXCLUDE`: true even-odd symmetric difference `xor([base, ...modifiers])`
     */
    fun evaluateBooleanOperation(
        childLayers: List<LayerModel>,
        operation: LiveCompoundOp
    ): Path {
        val vectorChildren = childLayers.filter {
            it.visible && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER)
        }
        if (vectorChildren.isEmpty()) return Path()

        val basePath = buildWorldAndroidPath(vectorChildren.first())
        if (vectorChildren.size == 1) return basePath

        val modifierPaths = vectorChildren.drop(1).map { buildWorldAndroidPath(it) }
        val result = Path()

        when (operation) {
            LiveCompoundOp.SUBTRACT -> {
                val unifiedModifiers = unionPaths(modifierPaths)
                result.set(basePath)
                result.op(unifiedModifiers, Path.Op.DIFFERENCE)
                result.fillType = Path.FillType.EVEN_ODD
            }
            LiveCompoundOp.UNION -> {
                val unifiedModifiers = unionPaths(modifierPaths)
                result.set(basePath)
                result.op(unifiedModifiers, Path.Op.UNION)
            }
            LiveCompoundOp.INTERSECT -> {
                val unifiedModifiers = unionPaths(modifierPaths)
                result.set(basePath)
                result.op(unifiedModifiers, Path.Op.INTERSECT)
            }
            LiveCompoundOp.EXCLUDE -> {
                result.set(basePath)
                for (mp in modifierPaths) {
                    result.op(mp, Path.Op.XOR)
                }
                result.fillType = Path.FillType.EVEN_ODD
            }
        }
        return result
    }

    private fun unionPaths(paths: List<Path>): Path {
        val acc = Path()
        paths.forEachIndexed { idx, p ->
            if (idx == 0) acc.set(p) else acc.op(p, Path.Op.UNION)
        }
        return acc
    }

    /**
     * Computes disjoint atomic closed [PlanarFace] regions across all visible vector [layers].
     * For example, 2 overlapping rectangles A and B produce 3 disjoint atomic faces:
     * `[A \ B, A ∩ B, B \ A]`.
     */
    fun computePlanarFaces(layers: List<LayerModel>): List<PlanarFace> {
        val vectorLayers = layers.filter { it.visible && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER) }
        if (vectorLayers.isEmpty()) return emptyList()

        val rawFaces = mutableListOf<Pair<Path, Set<String>>>()
        for (layer in vectorLayers) {
            val layerPath = buildWorldAndroidPath(layer)
            val layerBounds = RectF()
            layerPath.computeBounds(layerBounds, true)
            if (layerBounds.width() < 1f || layerBounds.height() < 1f) continue

            val remainingNew = Path(layerPath)
            val nextFaces = ArrayList<Pair<Path, Set<String>>>(rawFaces.size + 4)

            for ((existingPath, existingIds) in rawFaces) {
                val existingBounds = RectF()
                existingPath.computeBounds(existingBounds, true)
                if (!RectF.intersects(existingBounds, layerBounds)) {
                    nextFaces.add(existingPath to existingIds)
                    continue
                }

                val inter = Path(existingPath)
                val opInterOk = inter.op(layerPath, Path.Op.INTERSECT)
                val interBounds = RectF()
                inter.computeBounds(interBounds, true)
                val hasInter = opInterOk && !inter.isEmpty && interBounds.width() > 1f && interBounds.height() > 1f

                if (!hasInter) {
                    nextFaces.add(existingPath to existingIds)
                    continue
                }

                // A ∩ B
                nextFaces.add(inter to (existingIds + layer.id))

                // A \ B
                val onlyExisting = Path(existingPath)
                if (onlyExisting.op(layerPath, Path.Op.DIFFERENCE)) {
                    val b = RectF()
                    onlyExisting.computeBounds(b, true)
                    if (!onlyExisting.isEmpty && b.width() > 1f && b.height() > 1f) {
                        nextFaces.add(onlyExisting to existingIds)
                    }
                }

                // Subtract intersection from B's remaining uncovered portion
                remainingNew.op(existingPath, Path.Op.DIFFERENCE)
            }

            val remBounds = RectF()
            remainingNew.computeBounds(remBounds, true)
            if (!remainingNew.isEmpty && remBounds.width() > 1f && remBounds.height() > 1f) {
                nextFaces.add(remainingNew to setOf(layer.id))
            }

            rawFaces.clear()
            rawFaces.addAll(nextFaces)
        }

        return rawFaces.mapIndexedNotNull { idx, (facePath, srcIds) ->
            val b = RectF()
            facePath.computeBounds(b, true)
            if (b.width() < 1.5f || b.height() < 1.5f) return@mapIndexedNotNull null
            val poly = extractPrimaryPolygon(facePath)
            val centroid = computeCentroid(poly, b)
            PlanarFace(
                id = "face_${idx}_${srcIds.sorted().joinToString("_")}",
                path = facePath,
                bounds = b,
                centroid = centroid,
                sourceLayerIds = srcIds,
                polygon = poly
            )
        }
    }

    /**
     * Hit-tests which atomic [PlanarFace] regions are crossed by a swipe polyline or single tap.
     */
    fun hitTestFacesBySwipe(
        faces: List<PlanarFace>,
        swipePoints: List<Vec2>
    ): Set<String> {
        if (faces.isEmpty() || swipePoints.isEmpty()) return emptySet()

        val samples = ArrayList<Vec2>(swipePoints.size * 3)
        samples.add(swipePoints.first())
        for (i in 1 until swipePoints.size) {
            val a = swipePoints[i - 1]
            val b = swipePoints[i]
            val dist = hypot(b.x - a.x, b.y - a.y)
            val steps = (dist / 6f).roundToInt().coerceIn(1, 32)
            for (s in 1..steps) {
                val f = s.toFloat() / steps.toFloat()
                samples.add(Vec2(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f))
            }
        }

        val hitIds = LinkedHashSet<String>()
        for (face in faces) {
            val r = face.bounds
            val clip = Region(
                r.left.toInt() - 2,
                r.top.toInt() - 2,
                r.right.toInt() + 2,
                r.bottom.toInt() + 2
            )
            val region = Region()
            val hasRegion = try {
                region.setPath(face.path, clip) && !region.isEmpty
            } catch (_: Throwable) {
                false
            }
            for (pt in samples) {
                if (!r.contains(pt.x, pt.y)) continue
                val hit = if (hasRegion) {
                    region.contains(pt.x.roundToInt(), pt.y.roundToInt())
                } else {
                    pointInPolygon(pt.x, pt.y, face.polygon)
                }
                if (hit) {
                    hitIds.add(face.id)
                    break
                }
            }
        }
        return hitIds
    }

    /**
     * Unions ONLY the [crossedFaceIds] into one merged editable vector layer while preserving
     * every untouched sibling face as an independent editable layer.
     * When [filletRadiusPx] > 0.5px, applies the exact cyclic corner fillet pass to the merged region.
     */
    fun executePlanarMerge(
        allLayers: List<LayerModel>,
        crossedFaceIds: Set<String>,
        allFaces: List<PlanarFace>,
        filletRadiusPx: Float = 0f
    ): Pair<List<LayerModel>, String?> {
        val crossedFaces = allFaces.filter { it.id in crossedFaceIds }
        if (crossedFaces.isEmpty()) return allLayers to null

        val touchedLayerIds = crossedFaces.flatMap { it.sourceLayerIds }.toSet()
        val templateLayer = allLayers.firstOrNull { it.id in touchedLayerIds } ?: return allLayers to null

        val mergedPath = Path()
        crossedFaces.forEachIndexed { idx, face ->
            if (idx == 0) mergedPath.set(face.path)
            else mergedPath.op(face.path, Path.Op.UNION)
        }
        val mergedLayer = buildResultBezierLayer(
            path = mergedPath,
            template = templateLayer,
            name = "Merged Region",
            filletRadiusPx = filletRadiusPx
        ) ?: return allLayers to null

        // Preserve every untouched sibling face belonging to the affected layers
        val untouchedSiblingFaces = allFaces.filter { face ->
            face.id !in crossedFaceIds && face.sourceLayerIds.any { it in touchedLayerIds }
        }
        val siblingLayers = untouchedSiblingFaces.mapIndexedNotNull { idx, face ->
            val srcTemplate = allLayers.firstOrNull { it.id in face.sourceLayerIds } ?: templateLayer
            pathToEditableBezierLayer(
                path = face.path,
                template = srcTemplate,
                name = "${srcTemplate.name} Part ${idx + 1}"
            )
        }

        val unaffectedLayers = allLayers.filterNot { it.id in touchedLayerIds }
        val resultLayers = unaffectedLayers + siblingLayers + mergedLayer
        return resultLayers to mergedLayer.id
    }

    /**
     * Deletes ONLY the [crossedFaceIds] while preserving every remaining atomic face.
     * When [filletRadiusPx] > 0.5px, rounds the corners of the surviving cut face(s).
     */
    fun executePlanarSubtract(
        allLayers: List<LayerModel>,
        crossedFaceIds: Set<String>,
        allFaces: List<PlanarFace>,
        filletRadiusPx: Float = 0f
    ): Pair<List<LayerModel>, String?> {
        val crossedFaces = allFaces.filter { it.id in crossedFaceIds }
        if (crossedFaces.isEmpty()) return allLayers to null

        val touchedLayerIds = crossedFaces.flatMap { it.sourceLayerIds }.toSet()
        val survivingFaces = allFaces.filter { face ->
            face.id !in crossedFaceIds && face.sourceLayerIds.any { it in touchedLayerIds }
        }

        val survivingLayers = survivingFaces.mapIndexedNotNull { idx, face ->
            val srcTemplate = allLayers.firstOrNull { it.id in face.sourceLayerIds }
                ?: allLayers.firstOrNull { it.id in touchedLayerIds }
                ?: return@mapIndexedNotNull null
            buildResultBezierLayer(
                path = face.path,
                template = srcTemplate,
                name = "${srcTemplate.name} Cut ${idx + 1}",
                filletRadiusPx = filletRadiusPx
            )
        }

        val unaffectedLayers = allLayers.filterNot { it.id in touchedLayerIds }
        val resultLayers = unaffectedLayers + survivingLayers
        return resultLayers to (survivingLayers.lastOrNull()?.id ?: unaffectedLayers.lastOrNull()?.id)
    }

    /**
     * Bulk Shape Builder action (`Merge (N)` / `Subtract (N)`):
     * - `isSubtract = false`: `Union(targets)`
     * - `isSubtract = true`: `BottomShape - Union(UpperShapes)`
     * Never wipes the canvas blank on degenerate empty results; returns `allLayers to null` instead.
     */
    fun executeBulkBoolean(
        allLayers: List<LayerModel>,
        targetIds: List<String>,
        isSubtract: Boolean,
        filletRadiusPx: Float = 0f
    ): Pair<List<LayerModel>, String?> {
        val targetIdSet = targetIds.toSet()
        val targets = allLayers.filter {
            it.id in targetIdSet && it.visible && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER)
        }
        if (targets.size < 2) return allLayers to null

        val op = if (isSubtract) LiveCompoundOp.SUBTRACT else LiveCompoundOp.UNION
        val resultPath = evaluateBooleanOperation(targets, op)
        val resultBounds = RectF()
        resultPath.computeBounds(resultBounds, true)
        if (resultPath.isEmpty || resultBounds.width() < 1f || resultBounds.height() < 1f) {
            return allLayers to null
        }

        val base = targets.first()
        val resultLayer = buildResultBezierLayer(
            path = resultPath,
            template = base,
            name = if (isSubtract) "Subtracted Shape" else "Merged Shape",
            filletRadiusPx = filletRadiusPx
        ) ?: return allLayers to null

        val insertIdx = allLayers.indexOfFirst { it.id == base.id }.coerceAtLeast(0)
        val remaining = allLayers.filterNot { it.id in targetIdSet }.toMutableList()
        remaining.add(insertIdx.coerceIn(0, remaining.size), resultLayer)
        return remaining to resultLayer.id
    }

    private fun buildResultBezierLayer(
        path: Path,
        template: LayerModel,
        name: String,
        filletRadiusPx: Float
    ): LayerModel? {
        return if (filletRadiusPx > 0.5f) {
            val filleted = applyPostBooleanCornerFillet(path, filletRadiusPx)
            if (filleted.nodes.isEmpty()) return null
            val b = filleted.bounds
            template.copy(
                id = "sb_${UUID.randomUUID().toString().take(6)}",
                name = name,
                kind = LayerKind.BEZIER,
                bezierNodes = filleted.nodes,
                isPathClosed = true,
                isPathFilled = true,
                cornerRadius = filletRadiusPx.coerceIn(0f, 200f),
                transform = TransformState(
                    posX = b.left,
                    posY = b.top,
                    width = b.width().coerceAtLeast(12f),
                    height = b.height().coerceAtLeast(12f)
                )
            )
        } else {
            pathToEditableBezierLayer(
                path = path,
                template = template,
                name = name
            )
        }
    }

    /**
     * Exact Cyclic Post-Boolean Corner Fillet Engine (`radiusPx` in `0..200px`).
     * Extracts exact vertices via [PathIterator], removes collinear boolean-seam artifacts cyclically,
     * and smoothly rounds EVERY corner (convex outer, concave inner notch, AND perimeter edge-exit
     * corners) using exact circular-arc cubic Bézier handles:
     * - `d = r * tan(α / 2)` clamped to `min(d, 0.49 * |e_in|, 0.49 * |e_out|)`
     * - `T1 = P_i - u_in * d_clamped`, `T2 = P_i + u_out * d_clamped`
     * - `r_eff = d_clamped / tan(α / 2)`
     * - `h = r_eff * (4/3) * tan(α / 4)`
     * - `C1 = T1 + u_in * h`, `C2 = T2 - u_out * h`
     */
    fun applyPostBooleanCornerFillet(
        androidPath: Path,
        radiusPx: Float
    ): FilletResult {
        val contours = extractCornerContoursFromPath(androidPath)
        return applyPostBooleanCornerFilletToContours(contours, radiusPx)
    }

    fun applyPostBooleanCornerFilletToContours(
        contours: List<List<Vec2>>,
        radiusPx: Float
    ): FilletResult {
        val r = radiusPx.coerceIn(0f, 200f)
        val outPath = Path()
        val cleanedContours = contours.mapNotNull { raw ->
            val cleaned = cleanCyclicRingVertices(raw)
            if (cleaned.size >= 3 && abs(signedAreaVec2(cleaned)) >= 1.0f) cleaned else null
        }
        if (cleanedContours.isEmpty()) {
            return FilletResult(outPath, emptyList(), RectF(), 0, 0)
        }
        if (cleanedContours.size > 1) {
            outPath.fillType = Path.FillType.EVEN_ODD
        }

        var convexCount = 0
        var concaveCount = 0

        // First pass: emit exact world-space path and collect world-space node tuples per contour
        // so we can re-anchor BezierNodes to exact filleted path bounds (zero drift on rotated/curved shapes)
        val worldContours = ArrayList<List<BezierNode>>(cleanedContours.size)

        cleanedContours.forEachIndexed { cIdx, pts ->
            val n = pts.size
            val areaSign = if (signedAreaVec2(pts) >= 0f) 1f else -1f

            if (r < 0.25f) {
                outPath.moveTo(pts[0].x, pts[0].y)
                for (i in 1 until n) outPath.lineTo(pts[i].x, pts[i].y)
                outPath.close()
                worldContours.add(pts.mapIndexed { i, p -> BezierNode("fn_${cIdx}_$i", p, p, p) })
                return@forEachIndexed
            }

            // Compute clamped tangent setback for every vertex along the closed cyclic ring
            val setbacks = FloatArray(n)
            val handleLengths = FloatArray(n)
            val isCornerFilleted = BooleanArray(n)
            val uInX = FloatArray(n); val uInY = FloatArray(n)
            val uOutX = FloatArray(n); val uOutY = FloatArray(n)

            for (i in 0 until n) {
                val prev = pts[(i - 1 + n) % n]
                val curr = pts[i]
                val next = pts[(i + 1) % n]

                // Incoming edge e_in = P_i - P_{i-1}, outgoing edge e_out = P_{i+1} - P_i
                val eInX = curr.x - prev.x; val eInY = curr.y - prev.y
                val lIn = hypot(eInX, eInY)
                val eOutX = next.x - curr.x; val eOutY = next.y - curr.y
                val lOut = hypot(eOutX, eOutY)
                if (lIn < VERTEX_EPSILON_PX || lOut < VERTEX_EPSILON_PX) continue

                val uxIn = eInX / lIn; val uyIn = eInY / lIn
                val uxOut = eOutX / lOut; val uyOut = eOutY / lOut
                uInX[i] = uxIn; uInY[i] = uyIn
                uOutX[i] = uxOut; uOutY[i] = uyOut

                // Exterior turn angle α = acos(dot(u_in, u_out)) in [0, π]
                val dot = (uxIn * uxOut + uyIn * uyOut).coerceIn(-1f, 1f)
                val turnAngle = acos(dot)
                if (turnAngle < MIN_FILLET_TURN_RAD || turnAngle > MAX_FILLET_TURN_RAD) continue

                val tanHalfTurn = tan(turnAngle * 0.5f).coerceAtLeast(1e-4f)
                val desiredD = r * tanHalfTurn
                val clampedD = min(desiredD, min(lIn, lOut) * 0.49f)
                if (clampedD < 0.25f) continue

                val rEff = clampedD / tanHalfTurn
                val h = (rEff * (4f / 3f) * tan(turnAngle * 0.25f)).coerceIn(0.05f, clampedD * 0.98f)

                setbacks[i] = clampedD
                handleLengths[i] = h
                isCornerFilleted[i] = true

                // Positive cross * areaSign => convex outer corner; negative => concave inner notch
                val cross = eInX * eOutY - eInY * eOutX
                if (cross * areaSign > 0f) convexCount++ else concaveCount++
            }

            var started = false
            var lastX = 0f
            var lastY = 0f
            val contourNodes = ArrayList<BezierNode>(n * 2)

            for (i in 0 until n) {
                val curr = pts[i]
                if (!isCornerFilleted[i]) {
                    if (!started) {
                        outPath.moveTo(curr.x, curr.y)
                        started = true
                    } else if (hypot(curr.x - lastX, curr.y - lastY) > 0.05f) {
                        outPath.lineTo(curr.x, curr.y)
                    }
                    lastX = curr.x; lastY = curr.y
                    contourNodes.add(BezierNode("fn_${cIdx}_$i", curr, curr, curr))
                } else {
                    val d = setbacks[i]
                    val h = handleLengths[i]
                    val uxIn = uInX[i]; val uyIn = uInY[i]
                    val uxOut = uOutX[i]; val uyOut = uOutY[i]

                    // T1 = P_i - u_in * d, T2 = P_i + u_out * d
                    val t1X = curr.x - uxIn * d
                    val t1Y = curr.y - uyIn * d
                    val t2X = curr.x + uxOut * d
                    val t2Y = curr.y + uyOut * d

                    // C1 = T1 + u_in * h, C2 = T2 - u_out * h
                    val c1X = t1X + uxIn * h
                    val c1Y = t1Y + uyIn * h
                    val c2X = t2X - uxOut * h
                    val c2Y = t2Y - uyOut * h

                    if (!started) {
                        outPath.moveTo(t1X, t1Y)
                        started = true
                    } else if (hypot(t1X - lastX, t1Y - lastY) > 0.05f) {
                        outPath.lineTo(t1X, t1Y)
                    }
                    outPath.cubicTo(c1X, c1Y, c2X, c2Y, t2X, t2Y)
                    lastX = t2X; lastY = t2Y

                    val p1 = Vec2(t1X, t1Y)
                    val c1 = Vec2(c1X, c1Y)
                    val p2 = Vec2(t2X, t2Y)
                    val c2 = Vec2(c2X, c2Y)
                    contourNodes.add(BezierNode("fn_${cIdx}_${i}_a", p1, p1, c1))
                    contourNodes.add(BezierNode("fn_${cIdx}_${i}_b", p2, c2, p2))
                }
            }
            if (started) outPath.close()
            if (contourNodes.isNotEmpty()) worldContours.add(contourNodes)
        }

        val outBounds = RectF()
        outPath.computeBounds(outBounds, true)
        if (outBounds.width() < 0.5f || outBounds.height() < 0.5f) {
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (c in cleanedContours) {
                for (p in c) {
                    if (p.x < minX) minX = p.x
                    if (p.y < minY) minY = p.y
                    if (p.x > maxX) maxX = p.x
                    if (p.y > maxY) maxY = p.y
                }
            }
            if (minX.isFinite()) outBounds.set(minX, minY, maxX, maxY)
        }

        val offsetX = outBounds.left
        val offsetY = outBounds.top
        val localNodes = ArrayList<BezierNode>(worldContours.sumOf { it.size + 1 })
        worldContours.forEachIndexed { cIdx, cNodes ->
            if (cIdx > 0 && localNodes.isNotEmpty()) {
                localNodes.add(BezierNode.contourBreakSentinel(cIdx))
            }
            for (node in cNodes) {
                localNodes.add(
                    node.copy(
                        point = Vec2(node.point.x - offsetX, node.point.y - offsetY),
                        controlIn = Vec2(node.controlIn.x - offsetX, node.controlIn.y - offsetY),
                        controlOut = Vec2(node.controlOut.x - offsetX, node.controlOut.y - offsetY)
                    )
                )
            }
        }

        return FilletResult(
            path = outPath,
            nodes = localNodes,
            bounds = outBounds,
            convexFilletedCount = convexCount,
            concaveFilletedCount = concaveCount
        )
    }

    data class CachedCompoundPathEntry(
        val signature: Long,
        val androidPath: Path,
        val composePath: androidx.compose.ui.graphics.Path,
        val bounds: androidx.compose.ui.geometry.Rect,
        val isEmpty: Boolean
    )

    val liveCompoundEvalCount = java.util.concurrent.atomic.AtomicInteger(0)
    val liveCompoundCacheHitCount = java.util.concurrent.atomic.AtomicInteger(0)

    private val liveCompoundPathCache = android.util.LruCache<String, CachedCompoundPathEntry>(32)

    fun clearCaches() {
        synchronized(liveCompoundPathCache) {
            liveCompoundPathCache.evictAll()
        }
        liveCompoundEvalCount.set(0)
        liveCompoundCacheHitCount.set(0)
    }

    private fun computeLiveCompoundSignature(
        groupLayer: LayerModel,
        childLayers: List<LayerModel>,
        liveFilletRadiusOverride: Float?
    ): Long {
        val cfg = groupLayer.liveCompoundGroup
        val effectiveRadius = liveFilletRadiusOverride ?: if (cfg.filletEnabled) cfg.filletRadiusPx else 0f
        var h = 1469598103934665603L
        h = 31L * h + groupLayer.id.hashCode()
        h = 31L * h + cfg.operation.ordinal
        h = 31L * h + (if (cfg.filletEnabled) 1 else 0)
        h = 31L * h + effectiveRadius.toBits()
        h = 31L * h + childLayers.size
        for (child in childLayers) {
            h = 31L * h + child.id.hashCode()
            h = 31L * h + (if (child.visible) 1 else 0)
            h = 31L * h + child.kind.ordinal
            h = 31L * h + child.shapeKind.ordinal
            h = 31L * h + child.shapeId.hashCode()
            h = 31L * h + child.shapeParams.hashCode()
            h = 31L * h + child.cornerRadius.toBits()
            h = 31L * h + child.bezierNodes.hashCode()
            h = 31L * h + child.bezierContours.hashCode()
            h = 31L * h + child.bezierCurveAmount.toBits()
            val t = child.transform
            h = 31L * h + t.posX.toBits()
            h = 31L * h + t.posY.toBits()
            h = 31L * h + t.width.toBits()
            h = 31L * h + t.height.toBits()
            h = 31L * h + t.rotation.toBits()
            h = 31L * h + t.scaleX.toBits()
            h = 31L * h + t.scaleY.toBits()
            h = 31L * h + t.skewX.toBits()
            h = 31L * h + t.skewY.toBits()
            h = 31L * h + t.pivotX.toBits()
            h = 31L * h + t.pivotY.toBits()
            h = 31L * h + t.perspective.hashCode()
            h = 31L * h + t.mesh.hashCode()
        }
        return h
    }

    /**
     * Hash-keyed cached 60fps evaluator for a non-destructive [LayerKind.GROUP] with
     * `liveCompoundGroup.enabled == true`. Avoids re-running `Path.op` and `PathIterator`
     * filleting during pan, zoom, color edits, or unrelated sibling drags.
     */
    fun evaluateLiveCompoundCached(
        groupLayer: LayerModel,
        childLayers: List<LayerModel>,
        liveFilletRadiusOverride: Float? = null
    ): CachedCompoundPathEntry {
        val sig = computeLiveCompoundSignature(groupLayer, childLayers, liveFilletRadiusOverride)
        val cacheKey = groupLayer.id.ifBlank { "compound_${sig}" }
        synchronized(liveCompoundPathCache) {
            val cached = liveCompoundPathCache.get(cacheKey)
            if (cached != null && cached.signature == sig) {
                liveCompoundCacheHitCount.incrementAndGet()
                return cached
            }
        }

        liveCompoundEvalCount.incrementAndGet()
        val cfg = groupLayer.liveCompoundGroup
        val combined = evaluateBooleanOperation(childLayers, cfg.operation)
        val combinedBounds = RectF()
        combined.computeBounds(combinedBounds, true)
        val entry = if (combined.isEmpty || combinedBounds.width() < 0.5f || combinedBounds.height() < 0.5f) {
            CachedCompoundPathEntry(
                signature = sig,
                androidPath = Path(),
                composePath = androidx.compose.ui.graphics.Path(),
                bounds = androidx.compose.ui.geometry.Rect.Zero,
                isEmpty = true
            )
        } else {
            val effectiveRadius = liveFilletRadiusOverride ?: if (cfg.filletEnabled) cfg.filletRadiusPx else 0f
            val finalAndroidPath = if (cfg.filletEnabled && effectiveRadius > 0.5f) {
                applyPostBooleanCornerFillet(combined, effectiveRadius).path
            } else {
                combined
            }
            val finalRectF = RectF()
            finalAndroidPath.computeBounds(finalRectF, true)
            val composePath = androidx.compose.ui.graphics.Path().apply {
                asAndroidPath().set(finalAndroidPath)
            }
            CachedCompoundPathEntry(
                signature = sig,
                androidPath = finalAndroidPath,
                composePath = composePath,
                bounds = androidx.compose.ui.geometry.Rect(
                    left = finalRectF.left,
                    top = finalRectF.top,
                    right = finalRectF.right,
                    bottom = finalRectF.bottom
                ),
                isEmpty = finalRectF.width() < 0.5f || finalRectF.height() < 0.5f
            )
        }
        synchronized(liveCompoundPathCache) {
            liveCompoundPathCache.put(cacheKey, entry)
        }
        return entry
    }

    /**
     * Real-time 60fps evaluator for a non-destructive [LayerKind.GROUP] with
     * `liveCompoundGroup.enabled == true`.
     */
    fun evaluateLiveCompoundPath(
        groupLayer: LayerModel,
        childLayers: List<LayerModel>,
        liveFilletRadiusOverride: Float? = null
    ): Path {
        val cached = evaluateLiveCompoundCached(groupLayer, childLayers, liveFilletRadiusOverride)
        return if (cached.isEmpty) Path() else Path(cached.androidPath)
    }

    /**
     * Bakes an active Live Compound Group (boolean + corner fillet + group transform + visual styling)
     * into a single static editable [LayerKind.BEZIER] layer that renders pixel-for-pixel identical
     * to the live compound group. Used by BOTH `Bake to Static Path` and `EDIT GROUP -> Merge Group`.
     */
    fun bakeLiveCompoundToBezierLayer(
        groupLayer: LayerModel,
        childLayers: List<LayerModel>,
        bakedName: String = "${groupLayer.name} (Baked)"
    ): LayerModel? {
        val vectorChildren = childLayers.filter {
            it.visible && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER)
        }
        if (vectorChildren.isEmpty()) return null

        val cfg = groupLayer.liveCompoundGroup
        val combined = evaluateBooleanOperation(vectorChildren, cfg.operation)
        val combinedBounds = RectF()
        combined.computeBounds(combinedBounds, true)
        if (combined.isEmpty || combinedBounds.width() < 0.5f || combinedBounds.height() < 0.5f) {
            return null
        }

        // Apply group-level rotation / scale if present (matching CanvasRenderer's group transform)
        val gt = groupLayer.transform
        val hasGroupTransform = abs(gt.rotation) > 0.01f ||
            abs(gt.scaleX - 1f) > 0.001f ||
            abs(gt.scaleY - 1f) > 0.001f
        val groupMatrix = if (hasGroupTransform) {
            val pivotX = gt.posX + gt.width.coerceAtLeast(1f) * gt.pivotX.coerceIn(0f, 1f)
            val pivotY = gt.posY + gt.height.coerceAtLeast(1f) * gt.pivotY.coerceIn(0f, 1f)
            Matrix().apply {
                if (abs(gt.scaleX - 1f) > 0.001f || abs(gt.scaleY - 1f) > 0.001f) {
                    postScale(gt.scaleX, gt.scaleY, pivotX, pivotY)
                }
                if (abs(gt.rotation) > 0.01f) {
                    postRotate(gt.rotation, pivotX, pivotY)
                }
            }
        } else {
            null
        }

        val baseChild = vectorChildren.first()
        val resolvedFill = if (groupLayer.fill.mode != FillMode.NONE) groupLayer.fill else baseChild.fill
        val resolvedBorderShadows = if (groupLayer.borderShadows.isNotEmpty()) groupLayer.borderShadows else baseChild.borderShadows
        val resolvedFx = if (groupLayer.fxStack.isNotEmpty()) groupLayer.fxStack else baseChild.fxStack

        val styledTemplate = baseChild.copy(
            fill = resolvedFill,
            borderShadows = resolvedBorderShadows,
            fxStack = resolvedFx,
            opacity = groupLayer.opacity,
            blendMode = groupLayer.blendMode,
            threeD = groupLayer.threeD,
            parentGroupId = groupLayer.parentGroupId
        )

        val effectiveRadius = if (cfg.filletEnabled) cfg.filletRadiusPx else 0f
        if (effectiveRadius > 0.5f) {
            val filleted = applyPostBooleanCornerFillet(combined, effectiveRadius)
            if (filleted.nodes.isEmpty()) return null
            if (groupMatrix != null) {
                val transformedPath = Path(filleted.path)
                transformedPath.transform(groupMatrix)
                val tb = RectF()
                transformedPath.computeBounds(tb, true)
                val mappedNodes = transformLocalBezierNodes(
                    localNodes = filleted.nodes,
                    oldOffsetX = filleted.bounds.left,
                    oldOffsetY = filleted.bounds.top,
                    matrix = groupMatrix,
                    newOffsetX = tb.left,
                    newOffsetY = tb.top
                )
                return styledTemplate.copy(
                    id = "baked_${UUID.randomUUID().toString().take(6)}",
                    name = bakedName,
                    kind = LayerKind.BEZIER,
                    bezierNodes = mappedNodes,
                    isPathClosed = true,
                    isPathFilled = true,
                    cornerRadius = effectiveRadius,
                    transform = TransformState(
                        posX = tb.left,
                        posY = tb.top,
                        width = tb.width().coerceAtLeast(12f),
                        height = tb.height().coerceAtLeast(12f)
                    )
                )
            }
            val b = filleted.bounds
            return styledTemplate.copy(
                id = "baked_${UUID.randomUUID().toString().take(6)}",
                name = bakedName,
                kind = LayerKind.BEZIER,
                bezierNodes = filleted.nodes,
                isPathClosed = true,
                isPathFilled = true,
                cornerRadius = effectiveRadius,
                transform = TransformState(
                    posX = b.left,
                    posY = b.top,
                    width = b.width().coerceAtLeast(12f),
                    height = b.height().coerceAtLeast(12f)
                )
            )
        } else {
            val finalPath = if (groupMatrix != null) {
                Path(combined).apply { transform(groupMatrix) }
            } else {
                combined
            }
            return pathToEditableBezierLayer(
                path = finalPath,
                template = styledTemplate,
                name = bakedName
            )
        }
    }

    private fun transformLocalBezierNodes(
        localNodes: List<BezierNode>,
        oldOffsetX: Float,
        oldOffsetY: Float,
        matrix: Matrix,
        newOffsetX: Float,
        newOffsetY: Float
    ): List<BezierNode> {
        val pt = FloatArray(2)
        fun mapVec(v: Vec2): Vec2 {
            pt[0] = v.x + oldOffsetX
            pt[1] = v.y + oldOffsetY
            matrix.mapPoints(pt)
            return Vec2(pt[0] - newOffsetX, pt[1] - newOffsetY)
        }
        return localNodes.map { node ->
            if (node.isContourBreakSentinel()) {
                node
            } else {
                node.copy(
                    point = mapVec(node.point),
                    controlIn = mapVec(node.controlIn),
                    controlOut = mapVec(node.controlOut)
                )
            }
        }
    }

    fun pathToEditableBezierLayer(
        path: Path,
        template: LayerModel,
        name: String
    ): LayerModel? {
        val bounds = RectF()
        path.computeBounds(bounds, true)
        if (bounds.width() < 1f || bounds.height() < 1f) return null
        val nodes = BezierUtils.extractExactBezierAnchorsFromPath(
            androidPath = path,
            offsetX = bounds.left,
            offsetY = bounds.top,
            idPrefix = "sb"
        )
        if (nodes.isEmpty()) return null
        return template.copy(
            id = "sb_${UUID.randomUUID().toString().take(6)}",
            name = name,
            kind = LayerKind.BEZIER,
            bezierNodes = nodes,
            isPathClosed = true,
            isPathFilled = true,
            transform = TransformState(
                posX = bounds.left,
                posY = bounds.top,
                width = bounds.width().coerceAtLeast(12f),
                height = bounds.height().coerceAtLeast(12f)
            )
        )
    }

    /**
     * Exact contour vertex extractor using [androidx.graphics.path.PathIterator].
     * Preserves exact line endpoints (zero uniform resampling chamfering of 90° corners or T-junctions)
     * and adaptively flattens ONLY genuine curved segments (quadratics/cubics).
     */
    fun extractCornerContoursFromPath(path: Path): List<List<Vec2>> {
        val contours = mutableListOf<List<Vec2>>()
        val iterator = try {
            PathIterator(path, PathIterator.ConicEvaluation.AsQuadratics, 0.25f)
        } catch (_: Throwable) {
            return extractCornerContoursPathMeasureFallback(path)
        }
        val p = FloatArray(8)
        var current = mutableListOf<Vec2>()

        fun flushCurrent() {
            if (current.size >= 3) {
                val cleaned = cleanCyclicRingVertices(current)
                if (cleaned.size >= 3 && abs(signedAreaVec2(cleaned)) >= 1.0f) {
                    contours.add(cleaned)
                }
            }
            current = mutableListOf()
        }

        while (iterator.hasNext()) {
            when (iterator.next(p, 0)) {
                PathSegment.Type.Move -> {
                    flushCurrent()
                    current.add(Vec2(p[0], p[1]))
                }
                PathSegment.Type.Line -> {
                    current.add(Vec2(p[2], p[3]))
                }
                PathSegment.Type.Quadratic -> {
                    val x0 = p[0]; val y0 = p[1]
                    val cx = p[2]; val cy = p[3]
                    val x1 = p[4]; val y1 = p[5]
                    val dev = pointToSegmentDistance(cx, cy, x0, y0, x1, y1)
                    val chord = hypot(x1 - x0, y1 - y0)
                    if (dev < 0.35f || chord < 1.5f) {
                        current.add(Vec2(x1, y1))
                    } else {
                        val steps = ceil(chord / 10f).toInt().coerceIn(4, 24)
                        for (s in 1..steps) {
                            val t = s.toFloat() / steps.toFloat()
                            val mt = 1f - t
                            val qx = mt * mt * x0 + 2f * mt * t * cx + t * t * x1
                            val qy = mt * mt * y0 + 2f * mt * t * cy + t * t * y1
                            current.add(Vec2(qx, qy))
                        }
                    }
                }
                PathSegment.Type.Cubic -> {
                    val x0 = p[0]; val y0 = p[1]
                    val c1x = p[2]; val c1y = p[3]
                    val c2x = p[4]; val c2y = p[5]
                    val x1 = p[6]; val y1 = p[7]
                    val dev = max(
                        pointToSegmentDistance(c1x, c1y, x0, y0, x1, y1),
                        pointToSegmentDistance(c2x, c2y, x0, y0, x1, y1)
                    )
                    val chord = hypot(x1 - x0, y1 - y0)
                    if (dev < 0.35f || chord < 1.5f) {
                        current.add(Vec2(x1, y1))
                    } else {
                        val steps = ceil(chord / 10f).toInt().coerceIn(4, 24)
                        for (s in 1..steps) {
                            val t = s.toFloat() / steps.toFloat()
                            val mt = 1f - t
                            val mt2 = mt * mt
                            val t2 = t * t
                            val bx = mt2 * mt * x0 + 3f * mt2 * t * c1x + 3f * mt * t2 * c2x + t2 * t * x1
                            val by = mt2 * mt * y0 + 3f * mt2 * t * c1y + 3f * mt * t2 * c2y + t2 * t * y1
                            current.add(Vec2(bx, by))
                        }
                    }
                }
                PathSegment.Type.Close -> {
                    flushCurrent()
                }
                PathSegment.Type.Done -> {
                    flushCurrent()
                    break
                }
                else -> Unit
            }
        }
        flushCurrent()
        return contours
    }

    private fun extractCornerContoursPathMeasureFallback(path: Path): List<List<Vec2>> {
        val contours = mutableListOf<List<Vec2>>()
        val pm = android.graphics.PathMeasure(path, false)
        val pos = FloatArray(2)
        var guard = 0
        do {
            val len = pm.length
            if (len > 2f) {
                val raw = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    val contourPath = Path()
                    val gotSegment = pm.getSegment(0f, len, contourPath, true)
                    if (gotSegment && !contourPath.isEmpty) {
                        val approx = contourPath.approximate(0.5f)
                        val pts = ArrayList<Vec2>(approx.size / 3)
                        var idx = 0
                        while (idx + 2 < approx.size) {
                            pts.add(Vec2(approx[idx + 1], approx[idx + 2]))
                            idx += 3
                        }
                        pts
                    } else {
                        emptyList()
                    }
                } else {
                    val samples = (len / 2.5f).roundToInt().coerceIn(16, 480)
                    val pts = ArrayList<Vec2>(samples)
                    for (i in 0 until samples) {
                        val dist = (i.toFloat() / samples.toFloat()) * len
                        if (pm.getPosTan(dist, pos, null)) {
                            pts.add(Vec2(pos[0], pos[1]))
                        }
                    }
                    pts
                }
                val cleaned = cleanCyclicRingVertices(raw)
                if (cleaned.size >= 3 && abs(signedAreaVec2(cleaned)) >= 1.0f) {
                    contours.add(cleaned)
                }
            }
            guard++
        } while (pm.nextContour() && guard < 64)
        return contours
    }

    /**
     * Two-stage iterative cyclic vertex cleaner:
     * 1. Removes near-duplicate vertices (`< 0.5px`), including wrap-around between last & first.
     * 2. Removes collinear boolean-seam vertices (`turn angle < 2°` or perpendicular drift `< 0.25px`)
     *    and 180° zero-area spikes across cyclic wrap-around so adjacent edges reflect true full lengths.
     */
    fun cleanCyclicRingVertices(
        rawPts: List<Vec2>,
        epsilon: Float = VERTEX_EPSILON_PX
    ): List<Vec2> {
        if (rawPts.size < 3) return rawPts
        var pts = ArrayList<Vec2>(rawPts)

        repeat(6) {
            // Stage 1: Cyclic near-duplicate removal
            val dedup = ArrayList<Vec2>(pts.size)
            for (p in pts) {
                if (dedup.isEmpty() || hypot(p.x - dedup.last().x, p.y - dedup.last().y) >= epsilon) {
                    dedup.add(p)
                }
            }
            while (dedup.size > 2 && hypot(dedup.first().x - dedup.last().x, dedup.first().y - dedup.last().y) < epsilon) {
                dedup.removeAt(dedup.lastIndex)
            }
            if (dedup.size < 3) return dedup

            // Stage 2: Cyclic collinear seam & micro-spike removal
            val filtered = ArrayList<Vec2>(dedup.size)
            val n = dedup.size
            for (i in 0 until n) {
                val prev = dedup[(i - 1 + n) % n]
                val curr = dedup[i]
                val next = dedup[(i + 1) % n]
                val eInX = curr.x - prev.x; val eInY = curr.y - prev.y
                val lIn = hypot(eInX, eInY)
                val eOutX = next.x - curr.x; val eOutY = next.y - curr.y
                val lOut = hypot(eOutX, eOutY)
                if (lIn < epsilon || lOut < epsilon) continue

                val dot = ((eInX * eOutX + eInY * eOutY) / (lIn * lOut)).coerceIn(-1f, 1f)
                val turnAngle = acos(dot)
                val isCollinearSeam = turnAngle < MIN_FILLET_TURN_RAD ||
                    (dot > 0.99f && pointToSegmentDistance(curr.x, curr.y, prev.x, prev.y, next.x, next.y) < COLLINEAR_PERP_EPS_PX)
                val isMicroSpike = dot < -0.998f
                if (!isCollinearSeam && !isMicroSpike) {
                    filtered.add(curr)
                }
            }
            if (filtered.size < 3) return dedup
            val changed = filtered.size != pts.size
            pts = filtered
            if (!changed) return pts
        }
        return pts
    }

    private fun pointToSegmentDistance(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float
    ): Float {
        val abx = bx - ax
        val aby = by - ay
        val lenSq = abx * abx + aby * aby
        if (lenSq < 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * abx + (py - ay) * aby) / lenSq).coerceIn(0f, 1f)
        val projX = ax + abx * t
        val projY = ay + aby * t
        return hypot(px - projX, py - projY)
    }

    private fun extractPrimaryPolygon(path: Path): List<Vec2> {
        val contours = extractCornerContoursFromPath(path)
        return contours.maxByOrNull { abs(signedAreaVec2(it)) } ?: emptyList()
    }

    private fun signedAreaVec2(pts: List<Vec2>): Float {
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += (a.x * b.y - b.x * a.y)
        }
        return sum * 0.5f
    }

    private fun computeCentroid(poly: List<Vec2>, fallback: RectF): Vec2 {
        if (poly.isEmpty()) return Vec2(fallback.centerX(), fallback.centerY())
        var sx = 0f
        var sy = 0f
        for (p in poly) {
            sx += p.x
            sy += p.y
        }
        return Vec2(sx / poly.size, sy / poly.size)
    }

    private fun pointInPolygon(px: Float, py: Float, poly: List<Vec2>): Boolean {
        if (poly.size < 3) return false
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
}
