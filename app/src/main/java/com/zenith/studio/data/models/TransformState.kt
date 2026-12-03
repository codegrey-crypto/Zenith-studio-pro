package com.zenith.studio.data.models

import androidx.compose.runtime.Immutable

enum class WarpTarget(val label: String) {
    LAYER("Current Layer"),
    CANVAS("Canvas")
}

enum class PerspectiveRepeatMode(val label: String) {
    OFF("Off"),
    INNER("Inner"),
    HORIZON("Horizon"),
    FULL("Full")
}

@Immutable
data class Vec2(
    val x: Float = 0f,
    val y: Float = 0f
) {
    operator fun plus(other: Vec2) = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2) = Vec2(x - other.x, y - other.y)
    operator fun times(scalar: Float) = Vec2(x * scalar, y * scalar)
}

@Immutable
data class PerspectiveState(
    val enabled: Boolean = false,
    val perspectiveProjection: Boolean = false,
    val target: WarpTarget = WarpTarget.LAYER,
    val repeatMode: PerspectiveRepeatMode = PerspectiveRepeatMode.OFF,
    val repeatX: Int = 1,
    val repeatY: Int = 1,
    val repeatXFloat: Float = 1f,
    val repeatYFloat: Float = 1f,
    val phaseX: Float = 0f,
    val phaseY: Float = 0f,
    val smoothInterpolation: Boolean = true,
    val topLeftOffset: Vec2 = Vec2(0f, 0f),
    val topRightOffset: Vec2 = Vec2(0f, 0f),
    val bottomRightOffset: Vec2 = Vec2(0f, 0f),
    val bottomLeftOffset: Vec2 = Vec2(0f, 0f)
) {
    fun effectiveRepeatX(): Float = if (repeatXFloat != 1f) {
        repeatXFloat.coerceIn(0.01f, 100f)
    } else {
        repeatX.toFloat().coerceIn(0.01f, 100f)
    }

    fun effectiveRepeatY(): Float = if (repeatYFloat != 1f) {
        repeatYFloat.coerceIn(0.01f, 100f)
    } else {
        repeatY.toFloat().coerceIn(0.01f, 100f)
    }

    fun cornerOffset(index: Int): Vec2 = when (index) {
        0 -> topLeftOffset
        1 -> topRightOffset
        2 -> bottomRightOffset
        else -> bottomLeftOffset
    }

    /**
     * Checks whether the 4 normalized quad corners `(TL, TR, BR, BL)` in `[0,1]^2 + offset`
     * form a strictly convex clockwise quad with all 4 interior cross-products > `minCross`.
     */
    private fun isStrictlyConvexNormalizedQuad(
        tl: Vec2,
        tr: Vec2,
        br: Vec2,
        bl: Vec2,
        minCross: Float = 0.018f
    ): Boolean {
        val p0x = 0f + tl.x; val p0y = 0f + tl.y
        val p1x = 1f + tr.x; val p1y = 0f + tr.y
        val p2x = 1f + br.x; val p2y = 1f + br.y
        val p3x = 0f + bl.x; val p3y = 1f + bl.y

        val xs = floatArrayOf(p0x, p1x, p2x, p3x)
        val ys = floatArrayOf(p0y, p1y, p2y, p3y)
        for (i in 0 until 4) {
            val ax = xs[i]; val ay = ys[i]
            val bx = xs[(i + 1) and 3]; val by = ys[(i + 1) and 3]
            val cx = xs[(i + 2) and 3]; val cy = ys[(i + 2) and 3]
            val cross = (bx - ax) * (cy - by) - (by - ay) * (cx - bx)
            if (cross < minCross) return false
        }
        // Also ensure diagonals (p0..p2) and (p1..p3) intersect strictly inside the quad
        val d1x = p2x - p0x; val d1y = p2y - p0y
        val d2x = p3x - p1x; val d2y = p3y - p1y
        val denom = d1x * d2y - d1y * d2x
        if (kotlin.math.abs(denom) < 1e-4f) return false
        val t = ((p1x - p0x) * d2y - (p1y - p0y) * d2x) / denom
        val u = ((p1x - p0x) * d1y - (p1y - p0y) * d1x) / denom
        return t in 0.04f..0.96f && u in 0.04f..0.96f
    }

    /**
     * Updates corner `index` (`0=TL, 1=TR, 2=BR, 3=BL`) while enforcing a strict Convex Quad
     * Constraint via binary search along `currentOffset -> targetOffset` so corners never cross
     * an opposite edge or fold into a self-intersecting bowtie.
     */
    fun withCornerOffset(index: Int, offset: Vec2): PerspectiveState {
        val clampedTarget = Vec2(offset.x.coerceIn(-2.5f, 2.5f), offset.y.coerceIn(-2.5f, 2.5f))
        val cur = cornerOffset(index)
        var lo = 0f
        var hi = 1f
        var best = cur

        fun candidateQuad( candidate: Vec2 ): Boolean = when (index) {
            0 -> isStrictlyConvexNormalizedQuad(candidate, topRightOffset, bottomRightOffset, bottomLeftOffset)
            1 -> isStrictlyConvexNormalizedQuad(topLeftOffset, candidate, bottomRightOffset, bottomLeftOffset)
            2 -> isStrictlyConvexNormalizedQuad(topLeftOffset, topRightOffset, candidate, bottomLeftOffset)
            else -> isStrictlyConvexNormalizedQuad(topLeftOffset, topRightOffset, bottomRightOffset, candidate)
        }

        if (candidateQuad(clampedTarget)) {
            best = clampedTarget
        } else {
            for (step in 0 until 10) {
                val mid = (lo + hi) * 0.5f
                val probe = Vec2(
                    x = cur.x + (clampedTarget.x - cur.x) * mid,
                    y = cur.y + (clampedTarget.y - cur.y) * mid
                )
                if (candidateQuad(probe)) {
                    best = probe
                    lo = mid
                } else {
                    hi = mid
                }
            }
        }

        return when (index) {
            0 -> copy(topLeftOffset = best, enabled = true)
            1 -> copy(topRightOffset = best, enabled = true)
            2 -> copy(bottomRightOffset = best, enabled = true)
            else -> copy(bottomLeftOffset = best, enabled = true)
        }
    }

    /**
     * Moves both endpoints of an edge (`0` = Top, `1` = Right, `2` = Bottom, `3` = Left)
     * by [delta] in normalized bounds coordinates while preserving quad convexity.
     */
    fun withEdgeMidpointDelta(edgeIndex: Int, delta: Vec2): PerspectiveState {
        fun clampVec(v: Vec2) = Vec2(v.x.coerceIn(-2.5f, 2.5f), v.y.coerceIn(-2.5f, 2.5f))
        var scale = 1f
        for (attempt in 0..6) {
            val d = Vec2(delta.x * scale, delta.y * scale)
            val nextTl = if (edgeIndex == 0 || edgeIndex == 3) clampVec(topLeftOffset + d) else topLeftOffset
            val nextTr = if (edgeIndex == 0 || edgeIndex == 1) clampVec(topRightOffset + d) else topRightOffset
            val nextBr = if (edgeIndex == 1 || edgeIndex == 2) clampVec(bottomRightOffset + d) else bottomRightOffset
            val nextBl = if (edgeIndex == 2 || edgeIndex == 3) clampVec(bottomLeftOffset + d) else bottomLeftOffset
            if (isStrictlyConvexNormalizedQuad(nextTl, nextTr, nextBr, nextBl)) {
                return copy(
                    enabled = true,
                    topLeftOffset = nextTl,
                    topRightOffset = nextTr,
                    bottomRightOffset = nextBr,
                    bottomLeftOffset = nextBl
                )
            }
            scale *= 0.5f
        }
        return this
    }
}

@Immutable
data class MeshState(
    val enabled: Boolean = false,
    val target: WarpTarget = WarpTarget.LAYER,
    val drawOrder: Int = 1,
    val cols: Int = 3,
    val rows: Int = 3,
    val smoothness: Float = 100f,
    val repeatEnabled: Boolean = false,
    val repeatX: Float = 1f,
    val repeatY: Float = 1f,
    val phaseX: Float = 0f,
    val phaseY: Float = 0f,
    val smoothInterpolation: Boolean = true,
    val nodeOffsets: Map<String, Vec2> = emptyMap()
) {
    fun offsetAt(col: Int, row: Int): Vec2 = nodeOffsets["${col}_${row}"] ?: Vec2(0f, 0f)

    fun withNodeOffset(col: Int, row: Int, offset: Vec2): MeshState {
        val next = LinkedHashMap(nodeOffsets)
        next["${col}_${row}"] = offset
        return copy(enabled = true, nodeOffsets = next)
    }

    fun withUniformPanDelta(delta: Vec2): MeshState {
        val safeCols = cols.coerceIn(1, 16)
        val safeRows = rows.coerceIn(1, 16)
        val next = LinkedHashMap<String, Vec2>((safeCols + 1) * (safeRows + 1))
        for (r in 0..safeRows) {
            for (c in 0..safeCols) {
                val cur = offsetAt(c, r)
                next["${c}_${r}"] = Vec2(
                    (cur.x + delta.x).coerceIn(-2.5f, 2.5f),
                    (cur.y + delta.y).coerceIn(-2.5f, 2.5f)
                )
            }
        }
        return copy(enabled = true, nodeOffsets = next)
    }

    /**
     * Dynamically re-interpolates existing node offsets when [newCols] or [newRows] changes
     * so the user never loses their warp when adjusting Division X or Division Y (1..16).
     */
    fun resampleDivisions(newCols: Int, newRows: Int): MeshState {
        val targetCols = newCols.coerceIn(1, 16)
        val targetRows = newRows.coerceIn(1, 16)
        if (targetCols == cols && targetRows == rows) return this
        if (nodeOffsets.isEmpty()) {
            return copy(cols = targetCols, rows = targetRows)
        }
        val oldCols = cols.coerceIn(1, 16)
        val oldRows = rows.coerceIn(1, 16)
        val resampled = LinkedHashMap<String, Vec2>((targetCols + 1) * (targetRows + 1))
        for (r in 0..targetRows) {
            val v = r.toFloat() / targetRows.toFloat()
            val oldY = v * oldRows
            val r0 = oldY.toInt().coerceIn(0, oldRows)
            val r1 = (r0 + 1).coerceAtMost(oldRows)
            val fy = (oldY - r0).coerceIn(0f, 1f)
            for (c in 0..targetCols) {
                val u = c.toFloat() / targetCols.toFloat()
                val oldX = u * oldCols
                val c0 = oldX.toInt().coerceIn(0, oldCols)
                val c1 = (c0 + 1).coerceAtMost(oldCols)
                val fx = (oldX - c0).coerceIn(0f, 1f)

                val p00 = offsetAt(c0, r0)
                val p10 = offsetAt(c1, r0)
                val p01 = offsetAt(c0, r1)
                val p11 = offsetAt(c1, r1)

                val topX = p00.x + (p10.x - p00.x) * fx
                val topY = p00.y + (p10.y - p00.y) * fx
                val botX = p01.x + (p11.x - p01.x) * fx
                val botY = p01.y + (p11.y - p01.y) * fx
                val interpX = topX + (botX - topX) * fy
                val interpY = topY + (botY - topY) * fy

                if (kotlin.math.abs(interpX) > 0.0001f || kotlin.math.abs(interpY) > 0.0001f) {
                    resampled["${c}_${r}"] = Vec2(interpX, interpY)
                }
            }
        }
        return copy(
            enabled = enabled || resampled.isNotEmpty(),
            cols = targetCols,
            rows = targetRows,
            nodeOffsets = resampled
        )
    }
}

@Immutable
data class TransformState(
    val posX: Float = 280f,
    val posY: Float = 450f,
    val width: Float = 360f,
    val height: Float = 110f,
    val rotation: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val lockAspectRatio: Boolean = false,
    val skewX: Float = 0f,
    val skewY: Float = 0f,
    val perspX: Float = 0f,
    val perspY: Float = 0f,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 0.5f,
    val splitWarpEnabled: Boolean = false,
    val splitYAxis: Float = 0.5f,
    val warpWidth: Float = 0f,
    val warpHeight: Float = 0f,
    val perspective: PerspectiveState = PerspectiveState(),
    val mesh: MeshState = MeshState()
)

@Immutable
data class ViewportTransform(
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val rotation: Float = 0f,
    val isLocked: Boolean = false
)
