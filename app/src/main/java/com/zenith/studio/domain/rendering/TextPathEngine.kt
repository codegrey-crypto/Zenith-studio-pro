package com.zenith.studio.domain.rendering

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidPath
import com.zenith.studio.data.models.FontCatalog
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.TextPathMode
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.domain.geometry.ParametricShapesEngine
import com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.CurvedGlyphPlacement
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Character-Level "Draw Along Path" & Dynamic Shape Wrap Engine (`<350 LOC`).
 *
 * Evaluates a dense 1.5px arc-length parameterized Lookup Table (LUT) along:
 * - Circle / Arc (-360° to +360°)
 * - Any Custom Shape or Bezier Layer on the artboard (works even when target layer is hidden `visible = false`!)
 * - Rectangle / Square Perimeter
 * - Triangle Perimeter
 * - Polygon / Hexagon Perimeter
 * - Any of the 76+ Studio Shapes (`ShapeKind`)
 *
 * Includes 3-point Gaussian tangent/normal smoothing at corners, Inside/On-Edge/Outside normal offset,
 * continuous `0%..100%` path progress loop, Auto-Fit perimeter spacing, and Flip Side orientation.
 */
object TextPathEngine {

    private val activeArtboardLayersThreadLocal = ThreadLocal<List<LayerModel>>()

    fun <T> withArtboardLayers(layers: List<LayerModel>, block: () -> T): T {
        val prev = activeArtboardLayersThreadLocal.get()
        activeArtboardLayersThreadLocal.set(layers)
        return try {
            block()
        } finally {
            if (prev != null) {
                activeArtboardLayersThreadLocal.set(prev)
            } else {
                activeArtboardLayersThreadLocal.remove()
            }
        }
    }

    fun currentArtboardLayers(): List<LayerModel> =
        activeArtboardLayersThreadLocal.get() ?: emptyList()

    fun isTextPathActive(layer: LayerModel): Boolean {
        if (layer.kind != LayerKind.TEXT) return false
        return when (layer.effectiveTextPathMode()) {
            TextPathMode.NONE -> false
            TextPathMode.CIRCLE_ARC -> abs(layer.textCurveAngle) >= 0.5f || layer.textPathMode == TextPathMode.CIRCLE_ARC
            else -> true
        }
    }

    /**
     * Resolves the target Shape or Bezier layer on the artboard when `FOLLOW_CUSTOM_LAYER` is active.
     * Reads directly from `artboard.layers` so hiding the target layer (`visible = false`) still
     * wraps the text along the invisible path!
     */
    fun resolveTargetPathLayer(
        textLayer: LayerModel,
        artboardLayers: List<LayerModel> = currentArtboardLayers()
    ): LayerModel? {
        if (artboardLayers.isEmpty()) return null
        val eligible = artboardLayers.filter {
            it.id != textLayer.id && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER)
        }
        if (eligible.isEmpty()) return null

        val targetId = textLayer.targetPathLayerId.trim()
        if (targetId.isNotEmpty() && targetId != "__below__") {
            eligible.firstOrNull { it.id == targetId }?.let { return it }
        }

        // Default / "__below__": pick the closest Shape or Bezier layer immediately below textLayer in z-order
        val textIdx = artboardLayers.indexOfFirst { it.id == textLayer.id }
        if (textIdx > 0) {
            for (i in (textIdx - 1) downTo 0) {
                val cand = artboardLayers[i]
                if (cand.kind == LayerKind.SHAPE || cand.kind == LayerKind.BEZIER) {
                    return cand
                }
            }
        }
        return eligible.lastOrNull()
    }

    private data class LutSample(
        val s: Float,
        val x: Float,
        val y: Float,
        val tanX: Float,
        val tanY: Float,
        val tangentDeg: Float,
        val outNormalX: Float,
        val outNormalY: Float
    )

    /**
     * Computes character placements along the active path mode (`Circle / Arc`, `Follow Custom Layer`,
     * `Rectangle`, `Triangle`, `Polygon`, or `Studio Shape`).
     */
    internal fun computePathPlacements(
        layer: LayerModel,
        bounds: Rect,
        basePaint: Paint? = null,
        artboardLayers: List<LayerModel> = currentArtboardLayers()
    ): List<CurvedGlyphPlacement> {
        val mode = layer.effectiveTextPathMode()
        if (mode == TextPathMode.NONE) return emptyList()

        // If CIRCLE_ARC is selected and no custom offset/progress/autoFit overrides are active,
        // use the enhanced polar circle/arc solver that supports radius offset, progress %, and auto-fit.
        if (mode == TextPathMode.CIRCLE_ARC) {
            return computeCircleArcPlacements(layer, bounds, basePaint)
        }

        val contourPath = buildContourPathForMode(layer, bounds, mode, artboardLayers)
        val lut = buildArcLengthLut(contourPath)
        if (lut.size < 2) {
            return computeCircleArcPlacements(layer, bounds, basePaint)
        }

        val totalPerimeter = lut.last().s.coerceAtLeast(1f)
        val rawText = layer.textContent.ifEmpty { " " }
        val explicitLines = rawText.split("\n")
        val fontSizePx = layer.fontSize.coerceIn(4f, 500f)
        val letterSpacingPx = layer.letterSpacing.coerceIn(-0.50f, 5.00f) * fontSizePx
        val lineMult = layer.lineSpacing.coerceIn(0.50f, 3.50f)
        val lineHeightPx = fontSizePx * lineMult

        val measurePaint = runCatching {
            if (basePaint != null) {
                Paint(basePaint).apply {
                    textAlign = Paint.Align.LEFT
                    letterSpacing = 0f
                }
            } else null
        }.getOrNull()

        val baselineShift = runCatching {
            if (measurePaint != null) {
                val d = measurePaint.descent()
                val a = measurePaint.ascent()
                if (d != 0f || a != 0f) -(d + a) * 0.5f else fontSizePx * 0.34f
            } else {
                fontSizePx * 0.34f
            }
        }.getOrDefault(fontSizePx * 0.34f)

        val placements = ArrayList<CurvedGlyphPlacement>(rawText.length)
        var globalCursor = 0
        val lineCount = explicitLines.size
        val startOffsetPx = (layer.textPathProgressPct.coerceIn(0f, 100f) / 100f) * totalPerimeter
        val edgeOffsetPx = layer.textPathEdgeOffsetPx.coerceIn(-300f, 300f)
        val flipSide = layer.textPathFlipSide

        for ((lineIdx, line) in explicitLines.withIndex()) {
            if (line.isEmpty()) {
                globalCursor += 1
                continue
            }
            val n = line.length
            val charWidths = FloatArray(n)
            val charSpans = arrayOfNulls<com.zenith.studio.data.models.TextSpanStyleItem>(n)
            var rawAdvance = 0f
            for (i in 0 until n) {
                val gIdx = globalCursor + i
                val activeSpan = layer.spans.lastOrNull { gIdx >= it.start && gIdx < it.end }
                charSpans[i] = activeSpan
                val spanScale = if (activeSpan?.fontSizeSp != null && fontSizePx > 0f) {
                    (activeSpan.fontSizeSp / fontSizePx).coerceIn(0.25f, 4.0f)
                } else 1f
                val measured = runCatching {
                    measurePaint?.measureText(line, i, i + 1)?.times(spanScale) ?: 0f
                }.getOrDefault(0f)
                val w = if (measured > 0.1f) measured else (fontSizePx * 0.58f * spanScale)
                charWidths[i] = w
                rawAdvance += w
            }

            val effectiveLetterSpacing = if (layer.textPathAutoFitSpacing && n > 1) {
                ((totalPerimeter - rawAdvance) / n.toFloat()).coerceIn(-fontSizePx * 0.3f, totalPerimeter)
            } else {
                letterSpacingPx
            }
            val totalAdvance = if (layer.textPathAutoFitSpacing && n > 1) {
                totalPerimeter
            } else {
                rawAdvance + max(0, n - 1) * effectiveLetterSpacing
            }

            val lineNormalOffset = edgeOffsetPx + (lineIdx - (lineCount - 1) * 0.5f) * lineHeightPx * (if (flipSide) 1f else -1f)

            var cursorAdvance = 0f
            for (i in 0 until n) {
                val w = charWidths[i]
                val dCenter = cursorAdvance + w * 0.5f
                val signedDist = if (flipSide) {
                    startOffsetPx - (dCenter - totalAdvance * 0.5f)
                } else {
                    startOffsetPx + (dCenter - totalAdvance * 0.5f)
                }
                val wrappedS = ((signedDist % totalPerimeter) + totalPerimeter) % totalPerimeter
                val sample = sampleLutAt(lut, wrappedS)

                val xPos = sample.x + sample.outNormalX * lineNormalOffset
                val yPos = sample.y + sample.outNormalY * lineNormalOffset
                val rotDeg = if (flipSide) sample.tangentDeg + 180f else sample.tangentDeg

                placements.add(
                    CurvedGlyphPlacement(
                        ch = line.substring(i, i + 1),
                        globalIndex = globalCursor + i,
                        x = xPos,
                        y = yPos,
                        rotationDeg = rotDeg,
                        advanceW = w,
                        baselineShiftY = baselineShift,
                        span = charSpans[i]
                    )
                )
                cursorAdvance += w + effectiveLetterSpacing
            }
            globalCursor += n + 1
        }
        return placements
    }

    private fun computeCircleArcPlacements(
        layer: LayerModel,
        bounds: Rect,
        basePaint: Paint?
    ): List<CurvedGlyphPlacement> {
        val rawCurveDeg = layer.textCurveAngle.coerceIn(-360f, 360f)
        val curveDeg = if (abs(rawCurveDeg) < 0.5f && layer.textPathMode == TextPathMode.CIRCLE_ARC) {
            180f
        } else {
            rawCurveDeg
        }
        val absDeg = abs(curveDeg)
        if (absDeg < 0.5f) return emptyList()

        val rawText = layer.textContent.ifEmpty { " " }
        val explicitLines = rawText.split("\n")
        val fontSizePx = layer.fontSize.coerceIn(4f, 500f)
        val letterSpacingPx = layer.letterSpacing.coerceIn(-0.50f, 5.00f) * fontSizePx
        val lineMult = layer.lineSpacing.coerceIn(0.50f, 3.50f)
        val lineHeightPx = fontSizePx * lineMult
        val theta = max(absDeg, 0.5f) * (PI.toFloat() / 180f)
        val cx = bounds.center.x
        val cy = bounds.center.y

        val measurePaint = runCatching {
            if (basePaint != null) {
                Paint(basePaint).apply {
                    textAlign = Paint.Align.LEFT
                    letterSpacing = 0f
                }
            } else null
        }.getOrNull()
        val baselineShift = runCatching {
            if (measurePaint != null) {
                val d = measurePaint.descent()
                val a = measurePaint.ascent()
                if (d != 0f || a != 0f) -(d + a) * 0.5f else fontSizePx * 0.34f
            } else {
                fontSizePx * 0.34f
            }
        }.getOrDefault(fontSizePx * 0.34f)

        val placements = ArrayList<CurvedGlyphPlacement>(rawText.length)
        var globalCursor = 0
        val lineCount = explicitLines.size
        val startAngleRad = (layer.textPathProgressPct.coerceIn(0f, 100f) / 100f) * (2f * PI.toFloat())
        val edgeOffsetPx = layer.textPathEdgeOffsetPx.coerceIn(-300f, 300f)
        val flipSide = layer.textPathFlipSide

        for ((lineIdx, line) in explicitLines.withIndex()) {
            if (line.isEmpty()) {
                globalCursor += 1
                continue
            }
            val n = line.length
            val charWidths = FloatArray(n)
            val charSpans = arrayOfNulls<com.zenith.studio.data.models.TextSpanStyleItem>(n)
            var rawAdvance = 0f
            for (i in 0 until n) {
                val gIdx = globalCursor + i
                val activeSpan = layer.spans.lastOrNull { gIdx >= it.start && gIdx < it.end }
                charSpans[i] = activeSpan
                val spanScale = if (activeSpan?.fontSizeSp != null && fontSizePx > 0f) {
                    (activeSpan.fontSizeSp / fontSizePx).coerceIn(0.25f, 4.0f)
                } else 1f
                val measured = runCatching {
                    measurePaint?.measureText(line, i, i + 1)?.times(spanScale) ?: 0f
                }.getOrDefault(0f)
                val w = if (measured > 0.1f) measured else (fontSizePx * 0.58f * spanScale)
                charWidths[i] = w
                rawAdvance += w
            }
            val totalAdvanceWithoutSeam = rawAdvance + max(0, n - 1) * letterSpacingPx
            val seamExtra = if (absDeg >= 355f) fontSizePx * 0.35f else 0f
            val arcLengthForRadius = max(totalAdvanceWithoutSeam + seamExtra, 1f)
            val baseRadius = if (layer.textPathMode == TextPathMode.CIRCLE_ARC && layer.textPathRadiusPx != 220f) {
                max(24f, layer.textPathRadiusPx)
            } else {
                arcLengthForRadius / theta
            }
            val effectiveArcRadius = max(12f, baseRadius + edgeOffsetPx)
            val lineRadialOffset = (lineIdx - (lineCount - 1) * 0.5f) * lineHeightPx
            val centerInterp = if (layer.textPathMode == TextPathMode.CIRCLE_ARC && layer.textPathRadiusPx != 220f) {
                0f
            } else {
                (1f - (theta / PI.toFloat())).coerceIn(0f, 1f)
            }

            val cyCircle = if (curveDeg > 0f) {
                cy + baseRadius * centerInterp
            } else {
                cy - baseRadius * centerInterp
            }
            val effectiveRadius = if (curveDeg > 0f) {
                max(8f, effectiveArcRadius - lineRadialOffset)
            } else {
                max(8f, effectiveArcRadius + lineRadialOffset)
            }

            val effectiveLetterSpacing = if (layer.textPathAutoFitSpacing && n > 1) {
                val targetArcLen = effectiveRadius * theta
                ((targetArcLen - rawAdvance) / n.toFloat()).coerceIn(-fontSizePx * 0.3f, targetArcLen)
            } else {
                letterSpacingPx
            }
            val finalTotalAdvance = rawAdvance + max(0, n - 1) * effectiveLetterSpacing

            var cursorAdvance = 0f
            for (i in 0 until n) {
                val w = charWidths[i]
                val dCenter = cursorAdvance + w * 0.5f
                val sDist = if (flipSide) {
                    -(dCenter - finalTotalAdvance * 0.5f)
                } else {
                    dCenter - finalTotalAdvance * 0.5f
                }
                val alphaRad = (sDist / effectiveRadius) + startAngleRad
                val sinA = sin(alphaRad.toDouble()).toFloat()
                val cosA = cos(alphaRad.toDouble()).toFloat()
                val xPos = cx + effectiveRadius * sinA
                val yPos = if (curveDeg > 0f) {
                    cyCircle - effectiveRadius * cosA
                } else {
                    cyCircle + effectiveRadius * cosA
                }
                val baseRotDeg = if (curveDeg > 0f) {
                    Math.toDegrees(alphaRad.toDouble()).toFloat()
                } else {
                    -Math.toDegrees(alphaRad.toDouble()).toFloat()
                }
                val rotDeg = if (flipSide) baseRotDeg + 180f else baseRotDeg
                placements.add(
                    CurvedGlyphPlacement(
                        ch = line.substring(i, i + 1),
                        globalIndex = globalCursor + i,
                        x = xPos,
                        y = yPos,
                        rotationDeg = rotDeg,
                        advanceW = w,
                        baselineShiftY = baselineShift,
                        span = charSpans[i]
                    )
                )
                cursorAdvance += w + effectiveLetterSpacing
            }
            globalCursor += n + 1
        }
        return placements
    }

    private fun buildContourPathForMode(
        layer: LayerModel,
        bounds: Rect,
        mode: TextPathMode,
        artboardLayers: List<LayerModel>
    ): Path {
        val cx = bounds.center.x
        val cy = bounds.center.y
        val radius = layer.textPathRadiusPx.coerceIn(40f, 2000f)
        val shapeBox = Rect(cx - radius, cy - radius, cx + radius, cy + radius)

        return when (mode) {
            TextPathMode.FOLLOW_CUSTOM_LAYER -> {
                val target = resolveTargetPathLayer(layer, artboardLayers)
                if (target != null) {
                    buildTargetLayerPathInTextSpace(textLayer = layer, textBounds = bounds, target = target)
                } else {
                    val p = Path()
                    p.addCircle(cx, cy, radius, Path.Direction.CW)
                    p
                }
            }
            TextPathMode.RECTANGLE_PERIMETER -> {
                val p = Path()
                val rx = radius
                val ry = (radius * (bounds.height / bounds.width.coerceAtLeast(1f)).coerceIn(0.45f, 1.8f))
                val cr = layer.cornerRadius.coerceIn(0f, min(rx, ry) * 0.5f)
                p.addRoundRect(
                    RectF(cx - rx, cy - ry, cx + rx, cy + ry),
                    cr,
                    cr,
                    Path.Direction.CW
                )
                p
            }
            TextPathMode.TRIANGLE_PERIMETER -> {
                ParametricShapesEngine.buildProceduralShapePath(
                    kind = ShapeKind.TRIANGLE,
                    bounds = shapeBox,
                    params = mapOf(
                        "sides" to 3f,
                        "cornerRadius" to layer.cornerRadius
                    )
                ).asAndroidPath()
            }
            TextPathMode.POLYGON_PERIMETER -> {
                ParametricShapesEngine.buildProceduralShapePath(
                    kind = ShapeKind.POLYGON,
                    bounds = shapeBox,
                    params = mapOf(
                        "sides" to layer.polygonEdges.coerceIn(3, 12).toFloat(),
                        "cornerRadius" to layer.cornerRadius
                    )
                ).asAndroidPath()
            }
            TextPathMode.STUDIO_SHAPE -> {
                val baseParams = com.zenith.studio.data.models.ProceduralShapeSchemas.defaultParamsFor(layer.textPathShapeKind).toMutableMap()
                baseParams.putAll(layer.shapeParams)
                ParametricShapesEngine.buildProceduralShapePath(
                    kind = layer.textPathShapeKind,
                    bounds = shapeBox,
                    params = baseParams
                ).asAndroidPath()
            }
            else -> {
                val p = Path()
                p.addCircle(cx, cy, radius, Path.Direction.CW)
                p
            }
        }
    }

    /**
     * Extracts the geometric contour of [target] (even if `target.visible == false`)
     * and maps it into the coordinate space of [textBounds].
     */
    private fun buildTargetLayerPathInTextSpace(
        textLayer: LayerModel,
        textBounds: Rect,
        target: LayerModel
    ): Path {
        val tt = target.transform
        val targetWorldBounds = Rect(tt.posX, tt.posY, tt.posX + tt.width, tt.posY + tt.height)
        val composePath = if (target.kind == LayerKind.BEZIER) {
            BezierUtils.buildBezierLayerPath(
                layer = target,
                offsetX = tt.posX,
                offsetY = tt.posY
            )
        } else {
            ParametricShapesEngine.buildProceduralShapePath(
                kind = target.shapeKind,
                bounds = targetWorldBounds,
                params = target.resolvedShapeParams(),
                customShapeId = target.effectiveShapeId()
            )
        }
        val rawPath = Path(composePath.asAndroidPath())
        val m = Matrix()
        val tcx = targetWorldBounds.center.x
        val tcy = targetWorldBounds.center.y
        if (tt.scaleX != 1f || tt.scaleY != 1f) {
            m.postScale(tt.scaleX, tt.scaleY, tcx, tcy)
        }
        if (abs(tt.rotation) > 0.05f) {
            m.postRotate(tt.rotation, tcx, tcy)
        }
        // If textBounds is in local 0..width coordinates (e.g. during LayerBitmapCacheManager bake),
        // shift from world artboard space into textBounds space:
        val dx = textBounds.left - textLayer.transform.posX
        val dy = textBounds.top - textLayer.transform.posY
        if (abs(dx) > 0.5f || abs(dy) > 0.5f) {
            m.postTranslate(dx, dy)
        }
        rawPath.transform(m)
        return rawPath
    }

    private fun buildArcLengthLut(path: Path): List<LutSample> {
        val pm = PathMeasure(path, false)
        val totalLen = pm.length
        if (totalLen < 2f) return emptyList()

        val stepPx = 1.5f
        val count = (totalLen / stepPx).toInt().coerceIn(8, 3600)
        val rawX = FloatArray(count)
        val rawY = FloatArray(count)
        val rawTx = FloatArray(count)
        val rawTy = FloatArray(count)
        val sArr = FloatArray(count)
        val pos = FloatArray(2)
        val tan = FloatArray(2)

        for (i in 0 until count) {
            val s = (i.toFloat() / (count - 1).coerceAtLeast(1)) * totalLen
            sArr[i] = s
            pm.getPosTan(s, pos, tan)
            rawX[i] = pos[0]
            rawY[i] = pos[1]
            rawTx[i] = tan[0]
            rawTy[i] = tan[1]
        }

        // 3-point Gaussian smoothing across tangent vectors so sharp corners (rectangles, triangles, HUDs)
        // rotate characters smoothly without snapping
        val smoothTx = FloatArray(count)
        val smoothTy = FloatArray(count)
        for (i in 0 until count) {
            val prev = (i - 1 + count) % count
            val next = (i + 1) % count
            val prev2 = (i - 2 + count) % count
            val next2 = (i + 2) % count
            val gx = rawTx[prev2] * 0.1f + rawTx[prev] * 0.22f + rawTx[i] * 0.36f + rawTx[next] * 0.22f + rawTx[next2] * 0.1f
            val gy = rawTy[prev2] * 0.1f + rawTy[prev] * 0.22f + rawTy[i] * 0.36f + rawTy[next] * 0.22f + rawTy[next2] * 0.1f
            val len = hypot(gx, gy).coerceAtLeast(1e-4f)
            smoothTx[i] = gx / len
            smoothTy[i] = gy / len
        }

        // Determine centroid to ensure outward normal points away from shape center
        var cx = 0f
        var cy = 0f
        for (i in 0 until count) {
            cx += rawX[i]
            cy += rawY[i]
        }
        cx /= count.toFloat()
        cy /= count.toFloat()

        var orientSign = 0f
        for (i in 0 until count step max(1, count / 16)) {
            val vx = rawX[i] - cx
            val vy = rawY[i] - cy
            val nx = smoothTy[i]
            val ny = -smoothTx[i]
            orientSign += (vx * nx + vy * ny)
        }
        val normalFlip = if (orientSign >= 0f) 1f else -1f

        val result = ArrayList<LutSample>(count)
        for (i in 0 until count) {
            val tx = smoothTx[i]
            val ty = smoothTy[i]
            val deg = Math.toDegrees(atan2(ty.toDouble(), tx.toDouble())).toFloat()
            val nx = ty * normalFlip
            val ny = -tx * normalFlip
            result.add(
                LutSample(
                    s = sArr[i],
                    x = rawX[i],
                    y = rawY[i],
                    tanX = tx,
                    tanY = ty,
                    tangentDeg = deg,
                    outNormalX = nx,
                    outNormalY = ny
                )
            )
        }
        return result
    }

    private fun sampleLutAt(lut: List<LutSample>, s: Float): LutSample {
        if (lut.isEmpty()) return LutSample(0f, 0f, 0f, 1f, 0f, 0f, 0f, -1f)
        val total = lut.last().s.coerceAtLeast(1f)
        val fIdx = ((s / total).coerceIn(0f, 1f) * (lut.size - 1)).toInt().coerceIn(0, lut.lastIndex)
        return lut[fIdx]
    }
}
