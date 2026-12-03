package com.zenith.studio.domain.geometry

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.MeshState
import com.zenith.studio.data.models.PerspectiveRepeatMode
import com.zenith.studio.data.models.PerspectiveState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.data.models.WarpTarget
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object PerspectiveMath {

    fun getTargetBounds(
        artboard: ArtboardModel,
        layer: LayerModel?,
        target: WarpTarget
    ): Rect {
        return if (target == WarpTarget.CANVAS || layer == null) {
            Rect(0f, 0f, artboard.widthPx.toFloat(), artboard.heightPx.toFloat())
        } else {
            val t = layer.transform
            Rect(t.posX, t.posY, t.posX + t.width, t.posY + t.height)
        }
    }

    fun getPerspectiveCornersInArtboard(
        artboard: ArtboardModel,
        layer: LayerModel?,
        target: WarpTarget
    ): List<Offset> {
        val bounds = getTargetBounds(artboard, layer, target)
        val state = if (target == WarpTarget.CANVAS || layer == null) {
            artboard.perspective
        } else {
            layer.transform.perspective
        }
        return computeCorners(bounds, state)
    }

    /**
     * Returns the 4 edge midpoint handles (0 = Top, 1 = Right, 2 = Bottom, 3 = Left)
     * on the perspective quad in artboard coordinates.
     */
    fun getPerspectiveEdgeMidpointsInArtboard(
        artboard: ArtboardModel,
        layer: LayerModel?,
        target: WarpTarget
    ): List<Offset> {
        val corners = getPerspectiveCornersInArtboard(artboard, layer, target)
        return computeEdgeMidpointsFromCorners(corners)
    }

    fun computeEdgeMidpoints(bounds: Rect, state: PerspectiveState): List<Offset> {
        return computeEdgeMidpointsFromCorners(computeCorners(bounds, state))
    }

    fun computeEdgeMidpointsFromCorners(corners: List<Offset>): List<Offset> {
        if (corners.size < 4) return emptyList()
        return listOf(
            Offset((corners[0].x + corners[1].x) * 0.5f, (corners[0].y + corners[1].y) * 0.5f), // Top (0)
            Offset((corners[1].x + corners[2].x) * 0.5f, (corners[1].y + corners[2].y) * 0.5f), // Right (1)
            Offset((corners[2].x + corners[3].x) * 0.5f, (corners[2].y + corners[3].y) * 0.5f), // Bottom (2)
            Offset((corners[3].x + corners[0].x) * 0.5f, (corners[3].y + corners[0].y) * 0.5f)  // Left (3)
        )
    }

    /**
     * Computes the 4 displaced quad vertices (TL, TR, BR, BL) in artboard space from
     * normalized corner offsets.
     */
    fun computeCorners(bounds: Rect, state: PerspectiveState): List<Offset> {
        val w = bounds.width.coerceAtLeast(1f)
        val h = bounds.height.coerceAtLeast(1f)
        return listOf(
            Offset(bounds.left + state.topLeftOffset.x * w, bounds.top + state.topLeftOffset.y * h),
            Offset(bounds.right + state.topRightOffset.x * w, bounds.top + state.topRightOffset.y * h),
            Offset(bounds.right + state.bottomRightOffset.x * w, bounds.bottom + state.bottomRightOffset.y * h),
            Offset(bounds.left + state.bottomLeftOffset.x * w, bounds.bottom + state.bottomLeftOffset.y * h)
        )
    }

    /**
     * Detects whether the 4 quad corners are non-convex or self-folding (crossed edges).
     * Instead of blocking self-folding, Zenith Studio uses this to switch to a 32x32 subdivided
     * bilinear/projective mesh so crossed corners fold smoothly into themselves like ibisPaint X.
     */
    fun isSelfFoldingQuad(corners: List<Offset>): Boolean {
        if (corners.size < 4) return false
        var pos = 0
        var neg = 0
        for (i in 0 until 4) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            val c = corners[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (cross > 1e-3f) pos++
            else if (cross < -1e-3f) neg++
        }
        return (pos > 0 && neg > 0) || (pos == 0 && neg == 0)
    }

    fun buildHomographyMatrix(bounds: Rect, state: PerspectiveState): Matrix {
        val matrix = Matrix()
        if (!state.enabled && !hasActivePerspectiveDeform(state)) return matrix
        val corners = computeCorners(bounds, state)
        val src = floatArrayOf(
            bounds.left, bounds.top,
            bounds.right, bounds.top,
            bounds.right, bounds.bottom,
            bounds.left, bounds.bottom
        )
        val dst = floatArrayOf(
            corners[0].x, corners[0].y,
            corners[1].x, corners[1].y,
            corners[2].x, corners[2].y,
            corners[3].x, corners[3].y
        )
        runCatching {
            matrix.setPolyToPoly(src, 0, dst, 0, 4)
        }
        return matrix
    }

    fun hasActiveCornerDisplacement(state: PerspectiveState): Boolean {
        return state.topLeftOffset.x != 0f || state.topLeftOffset.y != 0f ||
            state.topRightOffset.x != 0f || state.topRightOffset.y != 0f ||
            state.bottomRightOffset.x != 0f || state.bottomRightOffset.y != 0f ||
            state.bottomLeftOffset.x != 0f || state.bottomLeftOffset.y != 0f
    }

    fun hasActivePerspectiveDeform(state: PerspectiveState): Boolean {
        if (hasActiveCornerDisplacement(state)) return true
        if (state.repeatMode != PerspectiveRepeatMode.OFF) return true
        if (abs(state.effectiveRepeatX() - 1f) > 0.001f || abs(state.effectiveRepeatY() - 1f) > 0.001f) return true
        if (abs(state.phaseX) > 0.001f || abs(state.phaseY) > 0.001f) return true
        return false
    }

    fun requiresBitmapPerspectiveRender(state: PerspectiveState, isVectorLayer: Boolean): Boolean {
        if (!hasActivePerspectiveDeform(state) && !state.enabled) return false
        if (!isVectorLayer) return hasActivePerspectiveDeform(state)
        if (!state.perspectiveProjection) return hasActivePerspectiveDeform(state)
        if (state.repeatMode != PerspectiveRepeatMode.OFF) return true
        if (abs(state.effectiveRepeatX() - 1f) > 0.001f || abs(state.effectiveRepeatY() - 1f) > 0.001f) return true
        if (abs(state.phaseX) > 0.001f || abs(state.phaseY) > 0.001f) return true
        return false
    }

    /**
     * Evaluates a bilinear Coons-patch point for normalized (u, v) in [0, 1]^2 across 4 corners (TL, TR, BR, BL).
     * Supports arbitrary self-folding / crossed corners without disappearing.
     */
    fun evaluateBilinearQuadPoint(corners: List<Offset>, u: Float, v: Float): Offset {
        val p0 = corners[0]
        val p1 = corners[1]
        val p2 = corners[2]
        val p3 = corners[3]
        val omt = 1f - u
        val omv = 1f - v
        val x = omt * omv * p0.x + u * omv * p1.x + u * v * p2.x + omt * v * p3.x
        val y = omt * omv * p0.y + u * omv * p1.y + u * v * p2.y + omt * v * p3.y
        return Offset(x, y)
    }

    /**
     * Solves for the 3x3 Projective Homography Matrix H mapping unit square (u, v) in [0, 1]^2
     * to quad corners (x, y) = (p0, p1, p2, p3).
     * Returns a 9-element FloatArray [h00, h01, h02, h10, h11, h12, h20, h21, h22].
     */
    fun solveUnitSquareToQuadHomography(corners: List<Offset>): FloatArray {
        val x0 = corners[0].x; val y0 = corners[0].y
        val x1 = corners[1].x; val y1 = corners[1].y
        val x2 = corners[2].x; val y2 = corners[2].y
        val x3 = corners[3].x; val y3 = corners[3].y

        val dx1 = x1 - x2
        val dx2 = x3 - x2
        val sx = x0 - x1 + x2 - x3
        val dy1 = y1 - y2
        val dy2 = y3 - y2
        val sy = y0 - y1 + y2 - y3

        val det = dx1 * dy2 - dx2 * dy1
        if (abs(det) < 1e-5f) {
            return floatArrayOf(
                x1 - x0, x3 - x0, x0,
                y1 - y0, y3 - y0, y0,
                0f, 0f, 1f
            )
        }
        val g = (sx * dy2 - dx2 * sy) / det
        val h = (dx1 * sy - sx * dy1) / det
        val a = x1 - x0 + g * x1
        val b = x3 - x0 + h * x3
        val c = x0
        val d = y1 - y0 + g * y1
        val e = y3 - y0 + h * y3
        val f = y0
        return floatArrayOf(a, b, c, d, e, f, g, h, 1f)
    }

    /**
     * Computes the adjugate (scaled inverse) of a 3x3 matrix H.
     * Used for inverse projective mapping from screen space (x, y, 1) back to texture UVW (u', v', w').
     */
    fun invert3x3Homography(m: FloatArray): FloatArray {
        val a = m[0]; val b = m[1]; val c = m[2]
        val d = m[3]; val e = m[4]; val f = m[5]
        val g = m[6]; val h = m[7]; val i = m[8]

        val A = e * i - f * h
        val B = -(d * i - f * g)
        val C = d * h - e * g
        val D = -(b * i - c * h)
        val E = a * i - c * g
        val F = -(a * h - b * g)
        val G = b * f - c * e
        val H = -(a * f - c * d)
        val I = a * e - b * d

        val det = a * A + b * B + c * C
        if (abs(det) < 1e-8f) {
            return floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        }
        val invDet = 1f / det
        return floatArrayOf(
            A * invDet, D * invDet, G * invDet,
            B * invDet, E * invDet, H * invDet,
            C * invDet, F * invDet, I * invDet
        )
    }

    /**
     * Non-destructively transforms a Compose vector Path through the perspective quad.
     * If the quad is self-folding or `perspectiveProjection` is OFF, uses bilinear Coons-patch
     * mapping so the path never disappears when corners cross over each other.
     */
    fun applyPerspectiveToPath(path: Path, bounds: Rect, state: PerspectiveState): Path {
        if (!state.enabled && !hasActiveCornerDisplacement(state)) return path
        val corners = computeCorners(bounds, state)
        if (state.perspectiveProjection && !isSelfFoldingQuad(corners)) {
            val homography = buildHomographyMatrix(bounds, state)
            if (!homography.isIdentity) {
                val warped = Path()
                warped.fillType = path.fillType
                warped.addPath(path)
                runCatching {
                    warped.asAndroidPath().transform(homography)
                }
                return warped
            }
        }
        // Self-folding or Bilinear mode: sample path contours and map via bilinear quad interpolation
        val androidPath = path.asAndroidPath()
        val measure = android.graphics.PathMeasure(androidPath, false)
        val outPath = Path()
        outPath.fillType = path.fillType
        val pos = FloatArray(2)
        val w = bounds.width.coerceAtLeast(1f)
        val h = bounds.height.coerceAtLeast(1f)
        do {
            val len = measure.length
            if (len > 0.1f) {
                val steps = (len / 4f).roundToInt().coerceIn(8, 160)
                for (i in 0..steps) {
                    val dist = (i.toFloat() / steps.toFloat()) * len
                    measure.getPosTan(dist, pos, null)
                    val u = (pos[0] - bounds.left) / w
                    val v = (pos[1] - bounds.top) / h
                    val pt = evaluateBilinearQuadPoint(corners, u, v)
                    if (i == 0) outPath.moveTo(pt.x, pt.y) else outPath.lineTo(pt.x, pt.y)
                }
            }
        } while (measure.nextContour())
        return outPath
    }

    fun mapPointWithHomography(pt: Offset, bounds: Rect, state: PerspectiveState): Offset {
        if (!state.enabled && !hasActiveCornerDisplacement(state)) return pt
        val corners = computeCorners(bounds, state)
        val w = bounds.width.coerceAtLeast(1f)
        val h = bounds.height.coerceAtLeast(1f)
        val u = (pt.x - bounds.left) / w
        val v = (pt.y - bounds.top) / h
        if (!state.perspectiveProjection || isSelfFoldingQuad(corners)) {
            return evaluateBilinearQuadPoint(corners, u, v)
        }
        val matrix = buildHomographyMatrix(bounds, state)
        val pts = floatArrayOf(pt.x, pt.y)
        matrix.mapPoints(pts)
        return Offset(pts[0], pts[1])
    }

    /**
     * Renders a bitmap deformed by `PerspectiveState` (ibisPaint X specification):
     * - Supports `perspectiveProjection = true` (3D Homography) and `false` (Bilinear Coons-Patch)
     * - Supports self-folding / crossed corners via a 32x32 subdivided mesh (`drawBitmapMesh`)
     * - Supports `RepeatMode`:
     *   * `OFF`: Clamps/renders inside quad; outside is transparent
     *   * `INNER`: Clips strictly to quad and repeats texture using `repeatXFloat`, `repeatYFloat`, `phaseX`, `phaseY`
     *   * `HORIZON`: Projects infinite 3D ground plane (`w > 0`) up to the vanishing horizon line across `dstViewportBounds`
     *   * `FULL`: Projects infinite 3D plane across both sides of the horizon line (`w != 0`) across `dstViewportBounds`
     * - Supports `smoothInterpolation` (`ON` = Bilinear, `OFF` = Nearest Neighbor)
     */
    fun renderPerspectiveDeformedBitmap(
        srcBitmap: Bitmap,
        srcBounds: Rect,
        dstViewportBounds: Rect,
        state: PerspectiveState
    ): Pair<Bitmap, Offset> {
        val corners = computeCorners(srcBounds, state)
        val repeatX = state.effectiveRepeatX().coerceIn(0.01f, 100f)
        val repeatY = state.effectiveRepeatY().coerceIn(0.01f, 100f)
        val phaseX = (state.phaseX / 100f)
        val phaseY = (state.phaseY / 100f)
        val selfFolding = isSelfFoldingQuad(corners)

        // HORIZON and FULL modes project across the full artboard/viewport using inverse homography
        if ((state.repeatMode == PerspectiveRepeatMode.HORIZON || state.repeatMode == PerspectiveRepeatMode.FULL) && !selfFolding) {
            return renderHorizonOrFullPerspective(
                srcBitmap = srcBitmap,
                corners = corners,
                dstViewportBounds = dstViewportBounds,
                repeatMode = state.repeatMode,
                repeatX = repeatX,
                repeatY = repeatY,
                phaseX = phaseX,
                phaseY = phaseY,
                bilinearFilter = state.smoothInterpolation
            )
        }

        // OFF or INNER mode (including self-folding quads and Bilinear mode):
        // Compute tight bounding box of the 4 deformed corners
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (c in corners) {
            if (c.x < minX) minX = c.x
            if (c.y < minY) minY = c.y
            if (c.x > maxX) maxX = c.x
            if (c.y > maxY) maxY = c.y
        }
        val pad = 4f
        val left = floor(minX - pad)
        val top = floor(minY - pad)
        val right = ceil(maxX + pad)
        val bottom = ceil(maxY + pad)
        val outW = (right - left).roundToInt().coerceIn(1, 1440)
        val outH = (bottom - top).roundToInt().coerceIn(1, 1440)
        val scaleDown = if (right - left > outW || bottom - top > outH) {
            min(outW.toFloat() / (right - left).coerceAtLeast(1f), outH.toFloat() / (bottom - top).coerceAtLeast(1f))
        } else {
            1f
        }

        val effectiveTexture = if (
            state.repeatMode != PerspectiveRepeatMode.OFF ||
            abs(repeatX - 1f) > 0.001f ||
            abs(repeatY - 1f) > 0.001f ||
            abs(phaseX) > 0.001f ||
            abs(phaseY) > 0.001f
        ) {
            buildRepeatedPhaseTexture(
                src = srcBitmap,
                repeatX = repeatX,
                repeatY = repeatY,
                phaseX = phaseX,
                phaseY = phaseY,
                clampEdges = state.repeatMode == PerspectiveRepeatMode.OFF,
                bilinearFilter = state.smoothInterpolation
            )
        } else {
            srcBitmap
        }

        val outBmp = TexturePool.acquireBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        outBmp.eraseColor(android.graphics.Color.TRANSPARENT)
        val canvas = Canvas(outBmp)
        canvas.scale(scaleDown, scaleDown)
        canvas.translate(-left, -top)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = state.smoothInterpolation
        }

        // Build a 32x32 subdivided grid so both self-folding quads and projective/bilinear quads render cleanly
        val subDiv = 32
        val verts = FloatArray((subDiv + 1) * (subDiv + 1) * 2)
        val homography = if (state.perspectiveProjection && !selfFolding) {
            solveUnitSquareToQuadHomography(corners)
        } else {
            null
        }
        var idx = 0
        for (ry in 0..subDiv) {
            val v = ry.toFloat() / subDiv.toFloat()
            for (cx in 0..subDiv) {
                val u = cx.toFloat() / subDiv.toFloat()
                if (homography != null) {
                    val denom = homography[6] * u + homography[7] * v + homography[8]
                    if (abs(denom) > 1e-4f) {
                        verts[idx++] = (homography[0] * u + homography[1] * v + homography[2]) / denom
                        verts[idx++] = (homography[3] * u + homography[4] * v + homography[5]) / denom
                    } else {
                        val pt = evaluateBilinearQuadPoint(corners, u, v)
                        verts[idx++] = pt.x
                        verts[idx++] = pt.y
                    }
                } else {
                    val pt = evaluateBilinearQuadPoint(corners, u, v)
                    verts[idx++] = pt.x
                    verts[idx++] = pt.y
                }
            }
        }
        canvas.drawBitmapMesh(effectiveTexture, subDiv, subDiv, verts, 0, null, 0, paint)

        if (effectiveTexture !== srcBitmap) {
            TexturePool.releaseBitmap(effectiveTexture)
        }
        return outBmp to Offset(left, top)
    }

    private fun renderHorizonOrFullPerspective(
        srcBitmap: Bitmap,
        corners: List<Offset>,
        dstViewportBounds: Rect,
        repeatMode: PerspectiveRepeatMode,
        repeatX: Float,
        repeatY: Float,
        phaseX: Float,
        phaseY: Float,
        bilinearFilter: Boolean
    ): Pair<Bitmap, Offset> {
        val outW = dstViewportBounds.width.roundToInt().coerceIn(1, 1440)
        val outH = dstViewportBounds.height.roundToInt().coerceIn(1, 1440)
        val scaleX = dstViewportBounds.width.coerceAtLeast(1f) / outW.toFloat()
        val scaleY = dstViewportBounds.height.coerceAtLeast(1f) / outH.toFloat()

        val srcW = srcBitmap.width.coerceAtLeast(1)
        val srcH = srcBitmap.height.coerceAtLeast(1)
        val srcPx = IntArray(srcW * srcH)
        srcBitmap.getPixels(srcPx, 0, srcW, 0, 0, srcW, srcH)

        val hForward = solveUnitSquareToQuadHomography(corners)
        val hInv = invert3x3Homography(hForward)

        // Check orientation of w' at quad centroid so Horizon mode always keeps the visible quad half-plane (w' * sign > 0)
        val centroidX = (corners[0].x + corners[1].x + corners[2].x + corners[3].x) * 0.25f
        val centroidY = (corners[0].y + corners[1].y + corners[2].y + corners[3].y) * 0.25f
        val centroidW = hInv[6] * centroidX + hInv[7] * centroidY + hInv[8]
        val wSign = if (centroidW >= 0f) 1f else -1f

        val outPx = IntArray(outW * outH)
        for (py in 0 until outH) {
            val worldY = dstViewportBounds.top + (py + 0.5f) * scaleY
            val rowOffset = py * outW
            val baseU = hInv[1] * worldY + hInv[2]
            val baseV = hInv[4] * worldY + hInv[5]
            val baseW = hInv[7] * worldY + hInv[8]

            for (px in 0 until outW) {
                val worldX = dstViewportBounds.left + (px + 0.5f) * scaleX
                val wPrime = hInv[6] * worldX + baseW
                val signedW = wPrime * wSign

                if (repeatMode == PerspectiveRepeatMode.HORIZON) {
                    if (signedW <= 0.002f) continue
                } else {
                    if (abs(wPrime) <= 0.002f) continue
                }

                val invW = 1f / wPrime
                val uRaw = (hInv[0] * worldX + baseU) * invW
                val vRaw = (hInv[3] * worldX + baseV) * invW

                val uTiled = fractPositive(uRaw * repeatX + phaseX)
                val vTiled = fractPositive(vRaw * repeatY + phaseY)

                val sampled = sampleTexturePixel(srcPx, srcW, srcH, uTiled, vTiled, bilinearFilter)
                // Subtle horizon distance anti-aliasing fade near the vanishing line
                val horizonFade = (abs(wPrime) / 0.015f).coerceIn(0f, 1f)
                if (horizonFade < 0.999f) {
                    val a = (((sampled ushr 24) and 0xFF) * horizonFade).roundToInt().coerceIn(0, 255)
                    outPx[rowOffset + px] = (a shl 24) or (sampled and 0x00FFFFFF)
                } else {
                    outPx[rowOffset + px] = sampled
                }
            }
        }

        val outBmp = TexturePool.acquireBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(outPx, 0, outW, 0, 0, outW, outH)
        return outBmp to Offset(dstViewportBounds.left, dstViewportBounds.top)
    }

    fun buildRepeatedPhaseTexture(
        src: Bitmap,
        repeatX: Float,
        repeatY: Float,
        phaseX: Float,
        phaseY: Float,
        clampEdges: Boolean,
        bilinearFilter: Boolean
    ): Bitmap {
        val w = src.width.coerceIn(1, 1024)
        val h = src.height.coerceIn(1, 1024)
        val srcW = src.width.coerceAtLeast(1)
        val srcH = src.height.coerceAtLeast(1)
        val srcPx = IntArray(srcW * srcH)
        src.getPixels(srcPx, 0, srcW, 0, 0, srcW, srcH)

        val outPx = IntArray(w * h)
        for (y in 0 until h) {
            val vNorm = (y + 0.5f) / h.toFloat()
            val vMapped = vNorm * repeatY + phaseY
            val row = y * w
            for (x in 0 until w) {
                val uNorm = (x + 0.5f) / w.toFloat()
                val uMapped = uNorm * repeatX + phaseX
                if (clampEdges && (uMapped < 0f || uMapped > 1f || vMapped < 0f || vMapped > 1f)) {
                    outPx[row + x] = 0
                } else {
                    val uTiled = fractPositive(uMapped)
                    val vTiled = fractPositive(vMapped)
                    outPx[row + x] = sampleTexturePixel(srcPx, srcW, srcH, uTiled, vTiled, bilinearFilter)
                }
            }
        }
        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun fractPositive(value: Float): Float {
        val f = value - floor(value)
        return if (f < 0f) f + 1f else f.coerceIn(0f, 0.999999f)
    }

    private fun sampleTexturePixel(
        px: IntArray,
        w: Int,
        h: Int,
        u: Float,
        v: Float,
        bilinear: Boolean
    ): Int {
        if (!bilinear) {
            val ix = (u * w).toInt().coerceIn(0, w - 1)
            val iy = (v * h).toInt().coerceIn(0, h - 1)
            return px[iy * w + ix]
        }
        val fx = (u * (w - 1)).coerceIn(0f, (w - 1).toFloat())
        val fy = (v * (h - 1)).coerceIn(0f, (h - 1).toFloat())
        val x0 = fx.toInt().coerceIn(0, w - 1)
        val y0 = fy.toInt().coerceIn(0, h - 1)
        val x1 = (x0 + 1).coerceAtMost(w - 1)
        val y1 = (y0 + 1).coerceAtMost(h - 1)
        val tx = fx - x0
        val ty = fy - y0

        val c00 = px[y0 * w + x0]
        val c10 = px[y0 * w + x1]
        val c01 = px[y1 * w + x0]
        val c11 = px[y1 * w + x1]

        val w00 = (1f - tx) * (1f - ty)
        val w10 = tx * (1f - ty)
        val w01 = (1f - tx) * ty
        val w11 = tx * ty

        val a = (((c00 ushr 24) and 0xFF) * w00 + ((c10 ushr 24) and 0xFF) * w10 + ((c01 ushr 24) and 0xFF) * w01 + ((c11 ushr 24) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val r = (((c00 shr 16) and 0xFF) * w00 + ((c10 shr 16) and 0xFF) * w10 + ((c01 shr 16) and 0xFF) * w01 + ((c11 shr 16) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val g = (((c00 shr 8) and 0xFF) * w00 + ((c10 shr 8) and 0xFF) * w10 + ((c01 shr 8) and 0xFF) * w01 + ((c11 shr 8) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 + (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    // =========================================================================
    // MESH FORM ENGINE (ibisPaint X Catmull-Rom Spline Lattice Specification)
    // =========================================================================

    fun getMeshNodesInArtboard(
        artboard: ArtboardModel,
        layer: LayerModel?,
        target: WarpTarget
    ): List<Triple<Int, Int, Offset>> {
        val bounds = getTargetBounds(artboard, layer, target)
        val mesh = if (target == WarpTarget.CANVAS || layer == null) {
            artboard.mesh
        } else {
            layer.transform.mesh
        }
        return computeMeshNodes(bounds, mesh)
    }

    fun computeMeshNodes(bounds: Rect, mesh: MeshState): List<Triple<Int, Int, Offset>> {
        val cols = mesh.cols.coerceIn(1, 16)
        val rows = mesh.rows.coerceIn(1, 16)
        val w = bounds.width.coerceAtLeast(1f)
        val h = bounds.height.coerceAtLeast(1f)
        val out = ArrayList<Triple<Int, Int, Offset>>((cols + 1) * (rows + 1))
        for (r in 0..rows) {
            val baseRatioY = r.toFloat() / rows.toFloat()
            for (c in 0..cols) {
                val baseRatioX = c.toFloat() / cols.toFloat()
                val off: Vec2 = mesh.offsetAt(c, r)
                val px = bounds.left + (baseRatioX + off.x) * w
                val py = bounds.top + (baseRatioY + off.y) * h
                out.add(Triple(c, r, Offset(px, py)))
            }
        }
        return out
    }

    /**
     * Returns the floating 4-Way Pan Handle (`✥`) position in artboard coordinates,
     * placed cleanly below the bottom-center of the active mesh lattice.
     */
    fun getMeshPanHandleInArtboard(
        artboard: ArtboardModel,
        layer: LayerModel?,
        target: WarpTarget,
        inverseZoomScale: Float = 1f
    ): Offset {
        val nodes = getMeshNodesInArtboard(artboard, layer, target)
        if (nodes.isEmpty()) {
            val bounds = getTargetBounds(artboard, layer, target)
            return Offset(bounds.center.x, bounds.bottom + 36f * inverseZoomScale)
        }
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for ((_, _, pt) in nodes) {
            if (pt.x < minX) minX = pt.x
            if (pt.x > maxX) maxX = pt.x
            if (pt.y > maxY) maxY = pt.y
        }
        return Offset((minX + maxX) * 0.5f, maxY + 38f * inverseZoomScale.coerceIn(0.25f, 4f))
    }

    fun hasActiveMeshDeform(mesh: MeshState): Boolean {
        if (mesh.nodeOffsets.values.any { abs(it.x) > 0.0005f || abs(it.y) > 0.0005f }) return true
        if (mesh.repeatEnabled) {
            if (abs(mesh.repeatX - 1f) > 0.001f || abs(mesh.repeatY - 1f) > 0.001f) return true
            if (abs(mesh.phaseX) > 0.001f || abs(mesh.phaseY) > 0.001f) return true
        }
        return false
    }

    /**
     * Evaluates a 1D Cardinal / Catmull-Rom cubic spline segment between P1 and P2
     * with neighbors P0 and P3 at local parameter t in [0, 1].
     * `smoothnessPct` (0%..400%):
     * - 0% = pure linear interpolation between P1 and P2
     * - 100% = standard Catmull-Rom spline (tension scale = 0.5)
     * - 100%..400% = amplified spline tangents for extra-curvy organic warps
     */
    private fun catmullRom1D(
        p0: Float,
        p1: Float,
        p2: Float,
        p3: Float,
        t: Float,
        smoothnessPct: Float
    ): Float {
        val linear = p1 + (p2 - p1) * t
        if (smoothnessPct <= 0.01f) return linear

        val s = (smoothnessPct.coerceIn(0f, 400f) / 100f) * 0.5f
        val m1 = (p2 - p0) * s
        val m2 = (p3 - p1) * s
        val t2 = t * t
        val t3 = t2 * t
        val h00 = 2f * t3 - 3f * t2 + 1f
        val h10 = t3 - 2f * t2 + t
        val h01 = -2f * t3 + 3f * t2
        val h11 = t3 - t2
        return h00 * p1 + h10 * m1 + h01 * p2 + h11 * m2
    }

    /**
     * Evaluates a 2D bicubic Catmull-Rom point on the `(cols + 1) x (rows + 1)` control lattice
     * at normalized coordinates `(u, v)` in `[0, 1]^2`.
     */
    fun evaluateCatmullRomMeshPoint(
        bounds: Rect,
        mesh: MeshState,
        u: Float,
        v: Float
    ): Offset {
        val cols = mesh.cols.coerceIn(1, 16)
        val rows = mesh.rows.coerceIn(1, 16)
        val w = bounds.width.coerceAtLeast(1f)
        val h = bounds.height.coerceAtLeast(1f)
        val smoothness = mesh.smoothness.coerceIn(0f, 400f)

        val gx = (u.coerceIn(0f, 1f) * cols).coerceIn(0f, cols.toFloat())
        val gy = (v.coerceIn(0f, 1f) * rows).coerceIn(0f, rows.toFloat())
        val c1 = floor(gx).toInt().coerceIn(0, cols - 1)
        val r1 = floor(gy).toInt().coerceIn(0, rows - 1)
        val tx = (gx - c1).coerceIn(0f, 1f)
        val ty = (gy - r1).coerceIn(0f, 1f)

        fun nodeX(c: Int, r: Int): Float {
            val cc = c.coerceIn(0, cols)
            val rr = r.coerceIn(0, rows)
            val baseRatioX = cc.toFloat() / cols.toFloat()
            return bounds.left + (baseRatioX + mesh.offsetAt(cc, rr).x) * w
        }

        fun nodeY(c: Int, r: Int): Float {
            val cc = c.coerceIn(0, cols)
            val rr = r.coerceIn(0, rows)
            val baseRatioY = rr.toFloat() / rows.toFloat()
            return bounds.top + (baseRatioY + mesh.offsetAt(cc, rr).y) * h
        }

        val colX = FloatArray(4)
        val colY = FloatArray(4)
        for (j in -1..2) {
            val rIdx = r1 + j
            val x0 = nodeX(c1 - 1, rIdx)
            val x1 = nodeX(c1, rIdx)
            val x2 = nodeX(c1 + 1, rIdx)
            val x3 = nodeX(c1 + 2, rIdx)
            colX[j + 1] = catmullRom1D(x0, x1, x2, x3, tx, smoothness)

            val y0 = nodeY(c1 - 1, rIdx)
            val y1 = nodeY(c1, rIdx)
            val y2 = nodeY(c1 + 1, rIdx)
            val y3 = nodeY(c1 + 2, rIdx)
            colY[j + 1] = catmullRom1D(y0, y1, y2, y3, tx, smoothness)
        }

        val finalX = catmullRom1D(colX[0], colX[1], colX[2], colX[3], ty, smoothness)
        val finalY = catmullRom1D(colY[0], colY[1], colY[2], colY[3], ty, smoothness)
        return Offset(finalX, finalY)
    }

    /**
     * Evaluates a high-density `(meshWidth + 1) x (meshHeight + 1)` (default 64x64 vertices)
     * Catmull-Rom sub-mesh array suitable for `android.graphics.Canvas.drawBitmapMesh`.
     */
    fun evaluateCatmullRomMeshVertices(
        bounds: Rect,
        mesh: MeshState,
        meshWidth: Int = 63,
        meshHeight: Int = 63
    ): FloatArray {
        val mw = meshWidth.coerceIn(4, 63)
        val mh = meshHeight.coerceIn(4, 63)
        val verts = FloatArray((mw + 1) * (mh + 1) * 2)
        var idx = 0
        for (ry in 0..mh) {
            val v = ry.toFloat() / mh.toFloat()
            for (cx in 0..mw) {
                val u = cx.toFloat() / mw.toFloat()
                val pt = evaluateCatmullRomMeshPoint(bounds, mesh, u, v)
                verts[idx++] = pt.x
                verts[idx++] = pt.y
            }
        }
        return verts
    }

    /**
     * Builds the curved blue Catmull-Rom spline cage Path for `SelectionOverlay`
     * so the user sees smooth spline curves when `Smoothness > 0%` and straight segments at `0%`.
     */
    fun buildCatmullRomCagePath(
        bounds: Rect,
        mesh: MeshState,
        samplesPerSpan: Int = 10
    ): Path {
        val cols = mesh.cols.coerceIn(1, 16)
        val rows = mesh.rows.coerceIn(1, 16)
        val totalU = cols * samplesPerSpan
        val totalV = rows * samplesPerSpan
        val path = Path()

        // Horizontal spline lines
        for (r in 0..rows) {
            val v = r.toFloat() / rows.toFloat()
            for (step in 0..totalU) {
                val u = step.toFloat() / totalU.toFloat()
                val pt = evaluateCatmullRomMeshPoint(bounds, mesh, u, v)
                if (step == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
        }

        // Vertical spline lines
        for (c in 0..cols) {
            val u = c.toFloat() / cols.toFloat()
            for (step in 0..totalV) {
                val v = step.toFloat() / totalV.toFloat()
                val pt = evaluateCatmullRomMeshPoint(bounds, mesh, u, v)
                if (step == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
        }
        return path
    }

    /**
     * Renders a bitmap deformed by `MeshState` (ibisPaint X Catmull-Rom Spline Lattice):
     * - Evaluates a 64x64 vertex sub-grid (`meshWidth = 63, meshHeight = 63`)
     * - Supports `Draw Order (1..8)` when cells fold over each other
     * - Supports `Repeat` (`repeatEnabled`, `repeatX`, `repeatY`, `phaseX`, `phaseY`)
     * - Supports `Interpolation` (`ON` = Bilinear, `OFF` = Nearest Neighbor)
     */
    fun renderMeshDeformedBitmap(
        srcBitmap: Bitmap,
        srcBounds: Rect,
        mesh: MeshState,
        meshSubDivisions: Int = 63
    ): Pair<Bitmap, Offset> {
        val mw = meshSubDivisions.coerceIn(8, 63)
        val mh = meshSubDivisions.coerceIn(8, 63)
        val verts = evaluateCatmullRomMeshVertices(srcBounds, mesh, mw, mh)

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var i = 0
        while (i < verts.size) {
            val vx = verts[i]
            val vy = verts[i + 1]
            if (vx < minX) minX = vx
            if (vy < minY) minY = vy
            if (vx > maxX) maxX = vx
            if (vy > maxY) maxY = vy
            i += 2
        }

        val pad = 4f
        val left = floor(minX - pad)
        val top = floor(minY - pad)
        val right = ceil(maxX + pad)
        val bottom = ceil(maxY + pad)
        val outW = (right - left).roundToInt().coerceIn(1, 1440)
        val outH = (bottom - top).roundToInt().coerceIn(1, 1440)
        val scaleDown = if (right - left > outW || bottom - top > outH) {
            min(outW.toFloat() / (right - left).coerceAtLeast(1f), outH.toFloat() / (bottom - top).coerceAtLeast(1f))
        } else {
            1f
        }

        val repeatX = if (mesh.repeatEnabled) mesh.repeatX.coerceIn(1f, 20f) else 1f
        val repeatY = if (mesh.repeatEnabled) mesh.repeatY.coerceIn(1f, 20f) else 1f
        val phaseX = if (mesh.repeatEnabled) (mesh.phaseX / 100f) else 0f
        val phaseY = if (mesh.repeatEnabled) (mesh.phaseY / 100f) else 0f

        val effectiveTexture = if (
            mesh.repeatEnabled && (
                abs(repeatX - 1f) > 0.001f ||
                    abs(repeatY - 1f) > 0.001f ||
                    abs(phaseX) > 0.001f ||
                    abs(phaseY) > 0.001f
                )
        ) {
            buildRepeatedPhaseTexture(
                src = srcBitmap,
                repeatX = repeatX,
                repeatY = repeatY,
                phaseX = phaseX,
                phaseY = phaseY,
                clampEdges = false,
                bilinearFilter = mesh.smoothInterpolation
            )
        } else {
            srcBitmap
        }

        val order = mesh.drawOrder.coerceIn(1, 8)
        val flipX = (order - 1) and 1 != 0
        val flipY = (order - 1) and 2 != 0
        val transposeOrder = (order - 1) and 4 != 0

        val drawTexture: Bitmap
        val orderedVerts: FloatArray
        val drawMw: Int
        val drawMh: Int

        if (!flipX && !flipY && !transposeOrder) {
            drawTexture = effectiveTexture
            orderedVerts = verts
            drawMw = mw
            drawMh = mh
        } else {
            // Re-orient the texture and mesh vertex traversal order so self-overlapping cells
            // stack according to the selected Draw Order (1..8)
            val mat = Matrix()
            if (transposeOrder) {
                mat.postConcat(Matrix().apply {
                    setValues(floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
                })
            }
            val tw = if (transposeOrder) effectiveTexture.height else effectiveTexture.width
            val th = if (transposeOrder) effectiveTexture.width else effectiveTexture.height
            if (flipX || flipY) {
                mat.postScale(if (flipX) -1f else 1f, if (flipY) -1f else 1f, tw * 0.5f, th * 0.5f)
            }
            val orientedBmp = TexturePool.acquireBitmap(tw.coerceAtLeast(1), th.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            orientedBmp.eraseColor(android.graphics.Color.TRANSPARENT)
            Canvas(orientedBmp).drawBitmap(effectiveTexture, mat, null)
            drawTexture = orientedBmp
            drawMw = if (transposeOrder) mh else mw
            drawMh = if (transposeOrder) mw else mh
            orderedVerts = FloatArray((drawMw + 1) * (drawMh + 1) * 2)
            var outIdx = 0
            for (ry in 0..drawMh) {
                for (cx in 0..drawMw) {
                    val srcCx = if (transposeOrder) ry else cx
                    val srcRy = if (transposeOrder) cx else ry
                    val finalCx = if (flipX) mw - srcCx else srcCx
                    val finalRy = if (flipY) mh - srcRy else srcRy
                    val srcIdx = (finalRy * (mw + 1) + finalCx) * 2
                    orderedVerts[outIdx++] = verts[srcIdx]
                    orderedVerts[outIdx++] = verts[srcIdx + 1]
                }
            }
        }

        val outBmp = TexturePool.acquireBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        outBmp.eraseColor(android.graphics.Color.TRANSPARENT)
        val canvas = Canvas(outBmp)
        canvas.scale(scaleDown, scaleDown)
        canvas.translate(-left, -top)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = mesh.smoothInterpolation
        }
        canvas.drawBitmapMesh(drawTexture, drawMw, drawMh, orderedVerts, 0, null, 0, paint)

        if (drawTexture !== effectiveTexture && drawTexture !== srcBitmap) {
            TexturePool.releaseBitmap(drawTexture)
        }
        if (effectiveTexture !== srcBitmap) {
            TexturePool.releaseBitmap(effectiveTexture)
        }
        return outBmp to Offset(left, top)
    }
}
