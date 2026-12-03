package com.zenith.studio.domain.geometry

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import com.zenith.studio.domain.geometry.NormCanvas.Companion.degToRad
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * Deterministic, zero-dependency Ticket / Badge / Stub parametric geometry engine
 * for `Smart Rectangle`.
 *
 * Models corner profiles, edge notches, edge perforations/serrations (including combined
 * notch + perforation segment splitting), internal tear-line stub dividers (both Knockout
 * compound `EvenOdd` paths and Overlay Stroke paths), and affine skew/taper warping
 * purely via native `Path` commands (`moveTo`, `lineTo`, `cubicTo`, `close`).
 */
object SmartRectangleEngine {

    private const val KAPPA = 0.55228475f

    enum class CornerStyle { ROUND, CHAMFER, SCOOP }
    enum class NotchShape { SEMICIRCLE, V_CUT, SQUARE_SLOT }
    enum class ToothStyle { SCALLOP, ZIGZAG }
    enum class DividerOrientation { VERTICAL, HORIZONTAL }
    enum class DividerRenderMode { KNOCKOUT, OVERLAY_STROKE }
    enum class RectEdge { TOP, RIGHT, BOTTOM, LEFT }

    data class CornerSpec(
        val radiusPx: Float,
        val style: CornerStyle
    )

    /**
     * Explicit typed union modeling deterministic edge features instead of conflicting flags.
     */
    sealed interface EdgeFeature {
        data object None : EdgeFeature

        data class Notch(
            val shape: NotchShape,
            val radiusPx: Float,
            val positionPct: Float
        ) : EdgeFeature

        data class Serrated(
            val style: ToothStyle,
            val count: Int,
            val depthPx: Float
        ) : EdgeFeature

        data class Combined(
            val notch: Notch,
            val serrated: Serrated
        ) : EdgeFeature
    }

    data class StubDividerSpec(
        val enabled: Boolean,
        val orientation: DividerOrientation,
        val positionPct: Float,
        val dashLengthPx: Float,
        val gapPx: Float,
        val thicknessPx: Float,
        val renderMode: DividerRenderMode
    )

    data class SmartRectConfig(
        val cornersLinked: Boolean,
        val tl: CornerSpec,
        val tr: CornerSpec,
        val br: CornerSpec,
        val bl: CornerSpec,
        val topEdge: EdgeFeature,
        val rightEdge: EdgeFeature,
        val bottomEdge: EdgeFeature,
        val leftEdge: EdgeFeature,
        val stubDivider: StubDividerSpec,
        val skewXDeg: Float,
        val skewYDeg: Float,
        val topTaperPct: Float
    )

    fun parseConfig(p: Map<String, Float>): SmartRectConfig {
        val cornersLinked = (p["cornersLinked"] ?: 1f) >= 0.5f
        val linkedRadius = (p["cornerRadius"] ?: 10f).coerceIn(0f, 2000f)
        val linkedStyle = cornerStyleFromFloat(p["cornerStyle"] ?: 0f)

        val tl = if (cornersLinked) {
            CornerSpec(linkedRadius, linkedStyle)
        } else {
            CornerSpec(
                radiusPx = (p["tlRadius"] ?: linkedRadius).coerceIn(0f, 2000f),
                style = cornerStyleFromFloat(p["tlStyle"] ?: (p["cornerStyle"] ?: 0f))
            )
        }
        val tr = if (cornersLinked) {
            CornerSpec(linkedRadius, linkedStyle)
        } else {
            CornerSpec(
                radiusPx = (p["trRadius"] ?: linkedRadius).coerceIn(0f, 2000f),
                style = cornerStyleFromFloat(p["trStyle"] ?: (p["cornerStyle"] ?: 0f))
            )
        }
        val br = if (cornersLinked) {
            CornerSpec(linkedRadius, linkedStyle)
        } else {
            CornerSpec(
                radiusPx = (p["brRadius"] ?: linkedRadius).coerceIn(0f, 2000f),
                style = cornerStyleFromFloat(p["brStyle"] ?: (p["cornerStyle"] ?: 0f))
            )
        }
        val bl = if (cornersLinked) {
            CornerSpec(linkedRadius, linkedStyle)
        } else {
            CornerSpec(
                radiusPx = (p["blRadius"] ?: linkedRadius).coerceIn(0f, 2000f),
                style = cornerStyleFromFloat(p["blStyle"] ?: (p["cornerStyle"] ?: 0f))
            )
        }

        val notchShape = notchShapeFromFloat(p["notchShape"] ?: 0f)
        val notchRadius = (p["notchRadius"] ?: 18f).coerceIn(0f, 80f)
        val notchPosition = (p["notchPosition"] ?: 50f).coerceIn(10f, 90f)

        val toothStyle = toothStyleFromFloat(p["toothStyle"] ?: 0f)
        val toothCount = (p["toothCount"] ?: 8f).roundToInt().coerceIn(3, 30)
        val toothDepth = (p["toothDepth"] ?: 8f).coerceIn(2f, 24f)

        fun resolveEdgeFeature(notchKey: String, perfKey: String): EdgeFeature {
            val hasNotch = (p[notchKey] ?: 0f) >= 0.5f && notchRadius > 0.5f
            val hasPerf = (p[perfKey] ?: 0f) >= 0.5f && toothDepth > 0.5f
            return when {
                hasNotch && hasPerf -> EdgeFeature.Combined(
                    notch = EdgeFeature.Notch(notchShape, notchRadius, notchPosition),
                    serrated = EdgeFeature.Serrated(toothStyle, toothCount, toothDepth)
                )
                hasNotch -> EdgeFeature.Notch(notchShape, notchRadius, notchPosition)
                hasPerf -> EdgeFeature.Serrated(toothStyle, toothCount, toothDepth)
                else -> EdgeFeature.None
            }
        }

        val stubDivider = StubDividerSpec(
            enabled = (p["stubEnabled"] ?: 0f) >= 0.5f,
            orientation = if ((p["stubOrientation"] ?: 0f).roundToInt() == 1) {
                DividerOrientation.HORIZONTAL
            } else {
                DividerOrientation.VERTICAL
            },
            positionPct = (p["stubPosition"] ?: 75f).coerceIn(10f, 90f),
            dashLengthPx = (p["stubDashLength"] ?: 12f).coerceIn(4f, 40f),
            gapPx = (p["stubGap"] ?: 8f).coerceIn(2f, 32f),
            thicknessPx = (p["stubThickness"] ?: 4f).coerceIn(1f, 16f),
            renderMode = if ((p["stubRenderMode"] ?: 0f).roundToInt() == 1) {
                DividerRenderMode.OVERLAY_STROKE
            } else {
                DividerRenderMode.KNOCKOUT
            }
        )

        return SmartRectConfig(
            cornersLinked = cornersLinked,
            tl = tl,
            tr = tr,
            br = br,
            bl = bl,
            topEdge = resolveEdgeFeature("notchTop", "perfTop"),
            rightEdge = resolveEdgeFeature("notchRight", "perfRight"),
            bottomEdge = resolveEdgeFeature("notchBottom", "perfBottom"),
            leftEdge = resolveEdgeFeature("notchLeft", "perfLeft"),
            stubDivider = stubDivider,
            skewXDeg = (p["skewX"] ?: 0f).coerceIn(-85f, 85f),
            skewYDeg = (p["skewY"] ?: 0f).coerceIn(-85f, 85f),
            topTaperPct = (p["topTaper"] ?: 0f).coerceIn(-100f, 100f)
        )
    }

    /**
     * Builds the complete `Smart Rectangle` vector path directly in pixel space mapped
     * cleanly into [bounds]. When Stub Divider is enabled in `KNOCKOUT` mode, the tear-line
     * dash cutouts are emitted directly as compound subpaths with `PathFillType.EvenOdd`.
     */
    fun buildPath(bounds: Rect, params: Map<String, Float>, path: Path) {
        val w = bounds.width.coerceAtLeast(1f)
        val h = bounds.height.coerceAtLeast(1f)
        val cfg = parseConfig(params)
        val mapper = WarpMapper(bounds, w, h, cfg.skewXDeg, cfg.skewYDeg, cfg.topTaperPct)

        // Pairwise clamp corner radii so adjacent corners never overlap along any edge
        var rTL = cfg.tl.radiusPx.coerceAtLeast(0f)
        var rTR = cfg.tr.radiusPx.coerceAtLeast(0f)
        var rBR = cfg.br.radiusPx.coerceAtLeast(0f)
        var rBL = cfg.bl.radiusPx.coerceAtLeast(0f)

        val topSum = rTL + rTR
        if (topSum > w) {
            val s = w / topSum
            rTL *= s; rTR *= s
        }
        val botSum = rBL + rBR
        if (botSum > w) {
            val s = w / botSum
            rBL *= s; rBR *= s
        }
        val leftSum = rTL + rBL
        if (leftSum > h) {
            val s = h / leftSum
            rTL *= s; rBL *= s
        }
        val rightSum = rTR + rBR
        if (rightSum > h) {
            val s = h / rightSum
            rTR *= s; rBR *= s
        }

        // Start right after Top-Left corner on Top edge: (rTL, 0)
        val startPt = mapper.map(rTL, 0f)
        path.moveTo(startPt.x, startPt.y)

        // 1. TOP EDGE: (rTL, 0) -> (w - rTR, 0)
        emitEdge(
            path = path,
            mapper = mapper,
            edge = RectEdge.TOP,
            feature = cfg.topEdge,
            start = Offset(rTL, 0f),
            end = Offset(w - rTR, 0f),
            fullSpan = w,
            leadingCornerRadius = rTL,
            maxInwardDepth = h * 0.45f
        )

        // 2. TOP-RIGHT CORNER: C = (w, 0), p1 = (w - rTR, 0), p2 = (w, rTR)
        emitCorner(
            path = path,
            mapper = mapper,
            p1 = Offset(w - rTR, 0f),
            corner = Offset(w, 0f),
            p2 = Offset(w, rTR),
            radius = rTR,
            style = cfg.tr.style
        )

        // 3. RIGHT EDGE: (w, rTR) -> (w, h - rBR)
        emitEdge(
            path = path,
            mapper = mapper,
            edge = RectEdge.RIGHT,
            feature = cfg.rightEdge,
            start = Offset(w, rTR),
            end = Offset(w, h - rBR),
            fullSpan = h,
            leadingCornerRadius = rTR,
            maxInwardDepth = w * 0.45f
        )

        // 4. BOTTOM-RIGHT CORNER: C = (w, h), p1 = (w, h - rBR), p2 = (w - rBR, h)
        emitCorner(
            path = path,
            mapper = mapper,
            p1 = Offset(w, h - rBR),
            corner = Offset(w, h),
            p2 = Offset(w - rBR, h),
            radius = rBR,
            style = cfg.br.style
        )

        // 5. BOTTOM EDGE: (w - rBR, h) -> (rBL, h)
        emitEdge(
            path = path,
            mapper = mapper,
            edge = RectEdge.BOTTOM,
            feature = cfg.bottomEdge,
            start = Offset(w - rBR, h),
            end = Offset(rBL, h),
            fullSpan = w,
            leadingCornerRadius = rBR,
            maxInwardDepth = h * 0.45f
        )

        // 6. BOTTOM-LEFT CORNER: C = (0, h), p1 = (rBL, h), p2 = (0, h - rBL)
        emitCorner(
            path = path,
            mapper = mapper,
            p1 = Offset(rBL, h),
            corner = Offset(0f, h),
            p2 = Offset(0f, h - rBL),
            radius = rBL,
            style = cfg.bl.style
        )

        // 7. LEFT EDGE: (0, h - rBL) -> (0, rTL)
        emitEdge(
            path = path,
            mapper = mapper,
            edge = RectEdge.LEFT,
            feature = cfg.leftEdge,
            start = Offset(0f, h - rBL),
            end = Offset(0f, rTL),
            fullSpan = h,
            leadingCornerRadius = rBL,
            maxInwardDepth = w * 0.45f
        )

        // 8. TOP-LEFT CORNER: C = (0, 0), p1 = (0, rTL), p2 = (rTL, 0)
        emitCorner(
            path = path,
            mapper = mapper,
            p1 = Offset(0f, rTL),
            corner = Offset(0f, 0f),
            p2 = Offset(rTL, 0f),
            radius = rTL,
            style = cfg.tl.style
        )

        path.close()

        // 9. Internal Stub Divider (Knockout Mode punches transparent compound EvenOdd holes)
        if (cfg.stubDivider.enabled && cfg.stubDivider.renderMode == DividerRenderMode.KNOCKOUT) {
            path.fillType = PathFillType.EvenOdd
            emitStubDividerDashCutouts(path, mapper, w, h, cfg, rTL, rTR, rBR, rBL)
        }
    }

    /**
     * Builds the dashed Stub Divider overlay path when `stubEnabled == true` and
     * `stubRenderMode == OVERLAY_STROKE`. Returns `null` when disabled or in Knockout mode.
     */
    fun buildStubDividerOverlayPath(bounds: Rect, params: Map<String, Float>): Path? {
        if (bounds.width <= 1f || bounds.height <= 1f) return null
        val cfg = parseConfig(params)
        if (!cfg.stubDivider.enabled || cfg.stubDivider.renderMode != DividerRenderMode.OVERLAY_STROKE) {
            return null
        }
        val w = bounds.width
        val h = bounds.height
        val mapper = WarpMapper(bounds, w, h, cfg.skewXDeg, cfg.skewYDeg, cfg.topTaperPct)

        var rTL = cfg.tl.radiusPx.coerceAtLeast(0f)
        var rTR = cfg.tr.radiusPx.coerceAtLeast(0f)
        var rBR = cfg.br.radiusPx.coerceAtLeast(0f)
        var rBL = cfg.bl.radiusPx.coerceAtLeast(0f)
        if (rTL + rTR > w) { val s = w / (rTL + rTR); rTL *= s; rTR *= s }
        if (rBL + rBR > w) { val s = w / (rBL + rBR); rBL *= s; rBR *= s }
        if (rTL + rBL > h) { val s = h / (rTL + rBL); rTL *= s; rBL *= s }
        if (rTR + rBR > h) { val s = h / (rTR + rBR); rTR *= s; rBR *= s }

        val overlayPath = Path()
        emitStubDividerDashCutouts(overlayPath, mapper, w, h, cfg, rTL, rTR, rBR, rBL)
        return overlayPath
    }

    private fun emitCorner(
        path: Path,
        mapper: WarpMapper,
        p1: Offset,
        corner: Offset,
        p2: Offset,
        radius: Float,
        style: CornerStyle
    ) {
        if (radius <= 0.25f) {
            val c = mapper.map(corner.x, corner.y)
            path.lineTo(c.x, c.y)
            return
        }
        val end = mapper.map(p2.x, p2.y)
        when (style) {
            CornerStyle.ROUND -> {
                val cp1 = mapper.map(
                    p1.x + (corner.x - p1.x) * KAPPA,
                    p1.y + (corner.y - p1.y) * KAPPA
                )
                val cp2 = mapper.map(
                    p2.x + (corner.x - p2.x) * KAPPA,
                    p2.y + (corner.y - p2.y) * KAPPA
                )
                path.cubicTo(cp1.x, cp1.y, cp2.x, cp2.y, end.x, end.y)
            }
            CornerStyle.CHAMFER -> {
                path.lineTo(end.x, end.y)
            }
            CornerStyle.SCOOP -> {
                // Exact inward concave quarter-circle centered at `corner` with radius `radius`
                val cp1 = mapper.map(
                    p1.x + (p2.x - corner.x) * KAPPA,
                    p1.y + (p2.y - corner.y) * KAPPA
                )
                val cp2 = mapper.map(
                    p2.x + (p1.x - corner.x) * KAPPA,
                    p2.y + (p1.y - corner.y) * KAPPA
                )
                path.cubicTo(cp1.x, cp1.y, cp2.x, cp2.y, end.x, end.y)
            }
        }
    }

    private fun emitEdge(
        path: Path,
        mapper: WarpMapper,
        edge: RectEdge,
        feature: EdgeFeature,
        start: Offset,
        end: Offset,
        fullSpan: Float,
        leadingCornerRadius: Float,
        maxInwardDepth: Float
    ) {
        val dx = end.x - start.x
        val dy = end.y - start.y
        val segLen = hypot(dx, dy)
        if (segLen <= 0.5f) {
            val e = mapper.map(end.x, end.y)
            path.lineTo(e.x, e.y)
            return
        }

        val tx = dx / segLen
        val ty = dy / segLen
        // Clockwise in screen coords (Y-down): inward unit normal is (-ty, tx)
        val nx = -ty
        val ny = tx

        fun edgePt(t: Float, depth: Float = 0f): Offset =
            mapper.map(start.x + tx * t + nx * depth, start.y + ty * t + ny * depth)

        when (feature) {
            is EdgeFeature.None -> {
                val e = mapper.map(end.x, end.y)
                path.lineTo(e.x, e.y)
            }

            is EdgeFeature.Notch -> {
                val (notchStart, notchEnd, safeR) = computeClampedNotchSpan(
                    edge = edge,
                    notch = feature,
                    segLen = segLen,
                    fullSpan = fullSpan,
                    leadingCornerRadius = leadingCornerRadius,
                    maxInwardDepth = maxInwardDepth
                )
                if (safeR <= 0.5f) {
                    val e = mapper.map(end.x, end.y)
                    path.lineTo(e.x, e.y)
                    return
                }
                val pStart = edgePt(notchStart, 0f)
                path.lineTo(pStart.x, pStart.y)
                emitNotchCutout(path, ::edgePt, notchStart, notchEnd, safeR, feature.shape)
                val e = mapper.map(end.x, end.y)
                path.lineTo(e.x, e.y)
            }

            is EdgeFeature.Serrated -> {
                emitSerratedSegment(
                    path = path,
                    edgePt = ::edgePt,
                    segStart = 0f,
                    segEnd = segLen,
                    count = feature.count,
                    depth = min(feature.depthPx, min(segLen * 0.4f, maxInwardDepth)),
                    style = feature.style
                )
            }

            is EdgeFeature.Combined -> {
                val (notchStart, notchEnd, safeR) = computeClampedNotchSpan(
                    edge = edge,
                    notch = feature.notch,
                    segLen = segLen,
                    fullSpan = fullSpan,
                    leadingCornerRadius = leadingCornerRadius,
                    maxInwardDepth = maxInwardDepth
                )
                if (safeR <= 0.5f) {
                    emitSerratedSegment(
                        path = path,
                        edgePt = ::edgePt,
                        segStart = 0f,
                        segEnd = segLen,
                        count = feature.serrated.count,
                        depth = min(feature.serrated.depthPx, min(segLen * 0.4f, maxInwardDepth)),
                        style = feature.serrated.style
                    )
                    return
                }

                // Split straight edge cleanly into [0 .. notchStart] and [notchEnd .. segLen]
                val leftLen = notchStart.coerceAtLeast(0f)
                val rightLen = (segLen - notchEnd).coerceAtLeast(0f)
                val availLen = leftLen + rightLen
                val totalTeeth = feature.serrated.count
                val safeDepth = min(feature.serrated.depthPx, maxInwardDepth)

                val minToothSpan = 3.5f
                val leftTeeth = if (leftLen >= minToothSpan && availLen > 0.5f) {
                    max(1, (totalTeeth * (leftLen / availLen)).roundToInt())
                } else 0
                val rightTeeth = if (rightLen >= minToothSpan && availLen > 0.5f) {
                    max(1, (totalTeeth * (rightLen / availLen)).roundToInt())
                } else 0

                if (leftTeeth > 0) {
                    emitSerratedSegment(
                        path = path,
                        edgePt = ::edgePt,
                        segStart = 0f,
                        segEnd = notchStart,
                        count = leftTeeth,
                        depth = min(safeDepth, leftLen / (leftTeeth * 1.4f)),
                        style = feature.serrated.style
                    )
                } else {
                    val pStart = edgePt(notchStart, 0f)
                    path.lineTo(pStart.x, pStart.y)
                }

                emitNotchCutout(path, ::edgePt, notchStart, notchEnd, safeR, feature.notch.shape)

                if (rightTeeth > 0) {
                    emitSerratedSegment(
                        path = path,
                        edgePt = ::edgePt,
                        segStart = notchEnd,
                        segEnd = segLen,
                        count = rightTeeth,
                        depth = min(safeDepth, rightLen / (rightTeeth * 1.4f)),
                        style = feature.serrated.style
                    )
                } else {
                    val e = mapper.map(end.x, end.y)
                    path.lineTo(e.x, e.y)
                }
            }
        }
    }

    private fun computeClampedNotchSpan(
        edge: RectEdge,
        notch: EdgeFeature.Notch,
        segLen: Float,
        fullSpan: Float,
        leadingCornerRadius: Float,
        maxInwardDepth: Float
    ): Triple<Float, Float, Float> {
        val safeR = min(notch.radiusPx, min(segLen * 0.48f, maxInwardDepth))
        if (safeR <= 0.5f) return Triple(0f, 0f, 0f)

        // Align opposite edges symmetrically in canvas space:
        // Top & Bottom share X-percentage (left->right); Right & Left share Y-percentage (top->bottom).
        val posAlongFull = (notch.positionPct / 100f) * fullSpan
        val rawCenterT = when (edge) {
            RectEdge.TOP, RectEdge.RIGHT -> posAlongFull - leadingCornerRadius
            RectEdge.BOTTOM, RectEdge.LEFT -> (fullSpan - posAlongFull) - leadingCornerRadius
        }
        val clampedCenterT = rawCenterT.coerceIn(safeR, segLen - safeR)
        return Triple(clampedCenterT - safeR, clampedCenterT + safeR, safeR)
    }

    private fun emitNotchCutout(
        path: Path,
        edgePt: (Float, Float) -> Offset,
        notchStart: Float,
        notchEnd: Float,
        r: Float,
        shape: NotchShape
    ) {
        val midT = (notchStart + notchEnd) * 0.5f
        when (shape) {
            NotchShape.SEMICIRCLE -> {
                // Exact 2-cubic-segment inward circular arc of radius r
                val cp1 = edgePt(notchStart, r * KAPPA)
                val cp2 = edgePt(midT - r * KAPPA, r)
                val apex = edgePt(midT, r)
                val cp3 = edgePt(midT + r * KAPPA, r)
                val cp4 = edgePt(notchEnd, r * KAPPA)
                val endPt = edgePt(notchEnd, 0f)
                path.cubicTo(cp1.x, cp1.y, cp2.x, cp2.y, apex.x, apex.y)
                path.cubicTo(cp3.x, cp3.y, cp4.x, cp4.y, endPt.x, endPt.y)
            }
            NotchShape.V_CUT -> {
                val apex = edgePt(midT, r)
                val endPt = edgePt(notchEnd, 0f)
                path.lineTo(apex.x, apex.y)
                path.lineTo(endPt.x, endPt.y)
            }
            NotchShape.SQUARE_SLOT -> {
                val in1 = edgePt(notchStart, r)
                val in2 = edgePt(notchEnd, r)
                val endPt = edgePt(notchEnd, 0f)
                path.lineTo(in1.x, in1.y)
                path.lineTo(in2.x, in2.y)
                path.lineTo(endPt.x, endPt.y)
            }
        }
    }

    private fun emitSerratedSegment(
        path: Path,
        edgePt: (Float, Float) -> Offset,
        segStart: Float,
        segEnd: Float,
        count: Int,
        depth: Float,
        style: ToothStyle
    ) {
        val span = segEnd - segStart
        if (count <= 0 || span <= 1f || depth <= 0.3f) {
            val e = edgePt(segEnd, 0f)
            path.lineTo(e.x, e.y)
            return
        }
        val step = span / count.toFloat()
        val halfStep = step * 0.5f
        for (i in 0 until count) {
            val t0 = segStart + i * step
            val tMid = t0 + halfStep
            val t1 = if (i == count - 1) segEnd else t0 + step
            when (style) {
                ToothStyle.SCALLOP -> {
                    val cp1 = edgePt(t0, depth * KAPPA)
                    val cp2 = edgePt(tMid - halfStep * KAPPA, depth)
                    val apex = edgePt(tMid, depth)
                    val cp3 = edgePt(tMid + halfStep * KAPPA, depth)
                    val cp4 = edgePt(t1, depth * KAPPA)
                    val endPt = edgePt(t1, 0f)
                    path.cubicTo(cp1.x, cp1.y, cp2.x, cp2.y, apex.x, apex.y)
                    path.cubicTo(cp3.x, cp3.y, cp4.x, cp4.y, endPt.x, endPt.y)
                }
                ToothStyle.ZIGZAG -> {
                    val apex = edgePt(tMid, depth)
                    val endPt = edgePt(t1, 0f)
                    path.lineTo(apex.x, apex.y)
                    path.lineTo(endPt.x, endPt.y)
                }
            }
        }
    }

    private fun emitStubDividerDashCutouts(
        path: Path,
        mapper: WarpMapper,
        w: Float,
        h: Float,
        cfg: SmartRectConfig,
        rTL: Float,
        rTR: Float,
        rBR: Float,
        rBL: Float
    ) {
        val div = cfg.stubDivider
        val halfT = (div.thicknessPx * 0.5f).coerceIn(0.5f, min(w, h) * 0.12f)
        val dashLen = div.dashLengthPx.coerceAtLeast(2f)
        val gapLen = div.gapPx.coerceAtLeast(2f)
        val baseMargin = max(6f, halfT * 2f)

        fun edgeClearanceAt(edge: EdgeFeature, posAlongEdge: Float, fullEdgeLen: Float): Float {
            var clearance = baseMargin
            val notch = when (edge) {
                is EdgeFeature.Notch -> edge
                is EdgeFeature.Combined -> edge.notch
                else -> null
            }
            if (notch != null) {
                val notchCenter = (notch.positionPct / 100f) * fullEdgeLen
                if (abs(posAlongEdge - notchCenter) <= notch.radiusPx + halfT + 4f) {
                    clearance = max(clearance, notch.radiusPx + 4f)
                }
            }
            val serrated = when (edge) {
                is EdgeFeature.Serrated -> edge
                is EdgeFeature.Combined -> edge.serrated
                else -> null
            }
            if (serrated != null) {
                clearance = max(clearance, serrated.depthPx + 4f)
            }
            return clearance
        }

        if (div.orientation == DividerOrientation.VERTICAL) {
            val xPos = (w * (div.positionPct / 100f)).coerceIn(halfT + 4f, w - halfT - 4f)
            var topClear = edgeClearanceAt(cfg.topEdge, xPos, w)
            var botClear = edgeClearanceAt(cfg.bottomEdge, xPos, w)
            // Keep clear of scooped/chamfered/rounded corners if divider sits near edges
            if (xPos < rTL + halfT) topClear = max(topClear, rTL + 2f)
            if (xPos > w - rTR - halfT) topClear = max(topClear, rTR + 2f)
            if (xPos < rBL + halfT) botClear = max(botClear, rBL + 2f)
            if (xPos > w - rBR - halfT) botClear = max(botClear, rBR + 2f)

            val spanStart = topClear
            val spanEnd = h - botClear
            val usableSpan = spanEnd - spanStart
            if (usableSpan < 4f) return

            val pitch = dashLen + gapLen
            val count = max(1, ((usableSpan + gapLen) / pitch).toInt())
            val totalUsed = count * dashLen + (count - 1) * gapLen
            val startOffset = spanStart + max(0f, (usableSpan - totalUsed) * 0.5f)

            for (i in 0 until count) {
                val y0 = (startOffset + i * pitch).coerceIn(spanStart, spanEnd)
                val y1 = min(spanEnd, y0 + dashLen)
                if (y1 - y0 < 1.5f) continue
                addWarpedRoundedDashRect(
                    path = path,
                    mapper = mapper,
                    left = xPos - halfT,
                    top = y0,
                    right = xPos + halfT,
                    bottom = y1
                )
            }
        } else {
            val yPos = (h * (div.positionPct / 100f)).coerceIn(halfT + 4f, h - halfT - 4f)
            var leftClear = edgeClearanceAt(cfg.leftEdge, yPos, h)
            var rightClear = edgeClearanceAt(cfg.rightEdge, yPos, h)
            if (yPos < rTL + halfT) leftClear = max(leftClear, rTL + 2f)
            if (yPos > h - rBL - halfT) leftClear = max(leftClear, rBL + 2f)
            if (yPos < rTR + halfT) rightClear = max(rightClear, rTR + 2f)
            if (yPos > h - rBR - halfT) rightClear = max(rightClear, rBR + 2f)

            val spanStart = leftClear
            val spanEnd = w - rightClear
            val usableSpan = spanEnd - spanStart
            if (usableSpan < 4f) return

            val pitch = dashLen + gapLen
            val count = max(1, ((usableSpan + gapLen) / pitch).toInt())
            val totalUsed = count * dashLen + (count - 1) * gapLen
            val startOffset = spanStart + max(0f, (usableSpan - totalUsed) * 0.5f)

            for (i in 0 until count) {
                val x0 = (startOffset + i * pitch).coerceIn(spanStart, spanEnd)
                val x1 = min(spanEnd, x0 + dashLen)
                if (x1 - x0 < 1.5f) continue
                addWarpedRoundedDashRect(
                    path = path,
                    mapper = mapper,
                    left = x0,
                    top = yPos - halfT,
                    right = x1,
                    bottom = yPos + halfT
                )
            }
        }
    }

    /**
     * Emits a crisp pill/rounded dash rectangle subpath warped cleanly through [mapper].
     */
    private fun addWarpedRoundedDashRect(
        path: Path,
        mapper: WarpMapper,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ) {
        val rw = right - left
        val rh = bottom - top
        val r = min(rw, rh) * 0.45f

        val p0 = mapper.map(left + r, top)
        val p1 = mapper.map(right - r, top)
        val p2 = mapper.map(right, top + r)
        val p3 = mapper.map(right, bottom - r)
        val p4 = mapper.map(right - r, bottom)
        val p5 = mapper.map(left + r, bottom)
        val p6 = mapper.map(left, bottom - r)
        val p7 = mapper.map(left, top + r)

        val cTR = mapper.map(right, top)
        val cBR = mapper.map(right, bottom)
        val cBL = mapper.map(left, bottom)
        val cTL = mapper.map(left, top)

        path.moveTo(p0.x, p0.y)
        path.lineTo(p1.x, p1.y)
        path.quadraticTo(cTR.x, cTR.y, p2.x, p2.y)
        path.lineTo(p3.x, p3.y)
        path.quadraticTo(cBR.x, cBR.y, p4.x, p4.y)
        path.lineTo(p5.x, p5.y)
        path.quadraticTo(cBL.x, cBL.y, p6.x, p6.y)
        path.lineTo(p7.x, p7.y)
        path.quadraticTo(cTL.x, cTL.y, p0.x, p0.y)
        path.close()
    }

    /**
     * Maps local canonical `[0..w] x [0..h]` coordinates into final canvas [bounds],
     * applying trapezoid taper and skew cleanly. When skew is active, normalizes based
     * on the 4 outer rectangle corners (never on notch/serration cutouts) so toggling
     * notches or serrations never causes the bounding box to jump or scale.
     */
    private class WarpMapper(
        private val bounds: Rect,
        private val w: Float,
        private val h: Float,
        skewXDeg: Float,
        skewYDeg: Float,
        private val topTaperPct: Float
    ) {
        private val hasTransform = abs(skewXDeg) > 0.01f || abs(skewYDeg) > 0.01f || abs(topTaperPct) > 0.01f
        private val tanX = tan(degToRad(skewXDeg)) * 0.45f
        private val tanY = tan(degToRad(skewYDeg)) * 0.45f
        private val topInsetPx = if (topTaperPct > 0f) (topTaperPct / 100f) * w * 0.495f else 0f
        private val botInsetPx = if (topTaperPct < 0f) (-topTaperPct / 100f) * w * 0.495f else 0f

        private val rawMinX: Float
        private val rawMinY: Float
        private val scaleX: Float
        private val scaleY: Float

        init {
            if (!hasTransform) {
                rawMinX = 0f
                rawMinY = 0f
                scaleX = 1f
                scaleY = 1f
            } else {
                val c0 = rawWarp(0f, 0f)
                val c1 = rawWarp(w, 0f)
                val c2 = rawWarp(w, h)
                val c3 = rawWarp(0f, h)
                val minX = minOf(c0.x, c1.x, c2.x, c3.x)
                val maxX = maxOf(c0.x, c1.x, c2.x, c3.x)
                val minY = minOf(c0.y, c1.y, c2.y, c3.y)
                val maxY = maxOf(c0.y, c1.y, c2.y, c3.y)
                rawMinX = minX
                rawMinY = minY
                scaleX = w / (maxX - minX).coerceAtLeast(1f)
                scaleY = h / (maxY - minY).coerceAtLeast(1f)
            }
        }

        private fun rawWarp(x: Float, y: Float): Offset {
            val fy = (y / h).coerceIn(0f, 1f)
            val inset = topInsetPx * (1f - fy) + botInsetPx * fy
            val xTaper = inset + (x / w) * (w - 2f * inset)
            val dx = (y - h * 0.5f) * tanX
            val dy = (xTaper - w * 0.5f) * tanY
            return Offset(xTaper + dx, y + dy)
        }

        fun map(x: Float, y: Float): Offset {
            if (!hasTransform) {
                return Offset(bounds.left + x, bounds.top + y)
            }
            val raw = rawWarp(x, y)
            return Offset(
                bounds.left + (raw.x - rawMinX) * scaleX,
                bounds.top + (raw.y - rawMinY) * scaleY
            )
        }
    }

    private fun cornerStyleFromFloat(v: Float): CornerStyle = when (v.roundToInt().coerceIn(0, 2)) {
        1 -> CornerStyle.CHAMFER
        2 -> CornerStyle.SCOOP
        else -> CornerStyle.ROUND
    }

    private fun notchShapeFromFloat(v: Float): NotchShape = when (v.roundToInt().coerceIn(0, 2)) {
        1 -> NotchShape.V_CUT
        2 -> NotchShape.SQUARE_SLOT
        else -> NotchShape.SEMICIRCLE
    }

    private fun toothStyleFromFloat(v: Float): ToothStyle = when (v.roundToInt().coerceIn(0, 1)) {
        1 -> ToothStyle.ZIGZAG
        else -> ToothStyle.SCALLOP
    }
}
