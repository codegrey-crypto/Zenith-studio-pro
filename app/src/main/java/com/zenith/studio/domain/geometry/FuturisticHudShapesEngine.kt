package com.zenith.studio.domain.geometry

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import com.zenith.studio.domain.geometry.NormCanvas.Companion.degToRad
import com.zenith.studio.domain.geometry.NormCanvas.Companion.pseudoRandom
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 26 Futuristic HUDs & Tech procedural vector generators:
 * Includes 18 solid, closed, fillable & strokable sci-fi UI panels, cards, ribbons, and shields
 * modeled after `HUD Tech Panel` and `HUD Angular`, plus 8 technical HUD reticle/circuit shapes.
 *
 * 9-SLICE NON-STRETCHING ANGULAR GEOMETRY:
 * All 45° corner chamfers, notch ramps, tab bevels, step transitions, and chevron noses/tails
 * are computed using [hudX], [hudY], and [hudPair] anchored to a capped reference pixel size
 * (`refDim = min(280f, nc.minDim)`). When the user increases the width, height, or overall size
 * of a HUD shape, ONLY the flat straight horizontal/vertical edges lengthen — the angular cuts,
 * chamfers, notches, and steps never stretch or distort.
 */
object FuturisticHudShapesEngine {

    private const val HUD_REF_SIZE_PX = 280f

    private fun NormCanvas.refDim(): Float = min(HUD_REF_SIZE_PX, minDim)

    /**
     * Converts a HUD feature size (`0..100` parameter units) into normalized `0..100` X/Y coordinates
     * such that the resulting pixel length `(units / 100f) * refDim()` remains fixed when
     * increasing width, height, or size.
     */
    private fun NormCanvas.hudX(units: Float): Float = units * (refDim() / w)
    private fun NormCanvas.hudY(units: Float): Float = units * (refDim() / h)

    private fun NormCanvas.hudPair(units: Float, maxUnits: Float = 38f): Pair<Float, Float> {
        val safe = units.coerceIn(0f, maxUnits)
        return hudX(safe) to hudY(safe)
    }

    fun generate(shapeId: String, nc: NormCanvas, p: Map<String, Float>, path: Path): Boolean {
        when (shapeId) {
            "hud_angular" -> buildHudAngular(nc, p, path)
            "hud_tech_panel" -> buildHudTechPanel(nc, p, path)
            "hud_asymmetric_notched_card" -> buildHudAsymmetricNotchedCard(nc, p, path)
            "hud_dual_chamfer_banner" -> buildHudDualChamferBanner(nc, p, path)
            "hud_cyber_title_ribbon" -> buildHudCyberTitleRibbon(nc, p, path)
            "hud_top_tab_container" -> buildHudTopTabContainer(nc, p, path)
            "hud_mecha_hex_shield" -> buildHudMechaHexShield(nc, p, path)
            "hud_stepped_quote_box" -> buildHudSteppedQuoteBox(nc, p, path)
            "hud_split_header_pill" -> buildHudSplitHeaderPill(nc, p, path)
            "hud_corner_step_frame" -> buildHudCornerStepFrame(nc, p, path)
            "hud_tactical_tag" -> buildHudTacticalTag(nc, p, path)
            "hud_trapezoid_dock" -> buildHudTrapezoidDock(nc, p, path)
            "hud_octagon_armor_plate" -> buildHudOctagonArmorPlate(nc, p, path)
            "hud_chevron_callout" -> buildHudChevronCallout(nc, p, path)
            "hud_recessed_sidebar_frame" -> buildHudRecessedSidebarFrame(nc, p, path)
            "hud_cut_corner_pill" -> buildHudCutCornerPill(nc, p, path)
            "hud_cyber_ticket" -> buildHudCyberTicket(nc, p, path)
            "hud_sci_fi_crest" -> buildHudSciFiCrest(nc, p, path)
            "hud_bracket" -> buildHudBracket(nc, p, path)
            "hud_double_frame" -> buildHudDoubleFrame(nc, p, path)
            "hud_target" -> buildHudTarget(nc, p, path)
            "hud_hexagonal" -> buildHudHexagonal(nc, p, path)
            "radial_interface" -> buildRadialInterface(nc, p, path)
            "tech_grid" -> buildTechGrid(nc, p, path)
            "circuit_mark" -> buildCircuitMark(nc, p, path)
            "tech_cross" -> buildTechCross(nc, p, path)
            else -> return false
        }
        return true
    }

    private fun buildHudAngular(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val chamfer = (p["cutSize"] ?: p["chamfer"] ?: 14f).coerceIn(3f, 32f)
        val notchWidth = (p["notchWidth"] ?: 26f).coerceIn(0f, 48f)
        val notchDepth = (p["notchDepth"] ?: 6f).coerceIn(0f, 18f)
        val hollowFrame = (p["hollowFrame"] ?: 0f) >= 0.5f

        fun buildFramePts(insetUnits: Float, ch: Float, nw: Float, nd: Float): List<Offset> {
            val (ix, iy) = nc.hudPair(insetUnits, 24f)
            val x0 = ix
            val y0 = iy
            val x1 = 100f - ix
            val y1 = 100f - iy
            val wSpan = (x1 - x0).coerceAtLeast(10f)
            val safeCh = min(ch, 34f)
            val (cx, cy) = nc.hudPair(safeCh, 34f)
            val (ndx, ndy) = nc.hudPair(nd, 18f)
            val nHalf = nc.hudX(nw * 0.5f)
            val pts = ArrayList<Offset>(14)
            pts.add(Offset(x0 + cx, y0))
            if (nw > 4f && nd > 0.5f && nHalf * 2f < wSpan - (cx + ndx) * 2f - 4f) {
                pts.add(Offset(50f - nHalf - ndx, y0))
                pts.add(Offset(50f - nHalf, y0 + ndy))
                pts.add(Offset(50f + nHalf, y0 + ndy))
                pts.add(Offset(50f + nHalf + ndx, y0))
            }
            pts.add(Offset(x1 - cx * 0.4f, y0))
            pts.add(Offset(x1, y0 + cy * 0.4f))
            pts.add(Offset(x1, y1 - cy))
            pts.add(Offset(x1 - cx, y1))
            if (nw > 4f && nd > 0.5f && nHalf * 2f < wSpan - (cx + ndx) * 2f - 4f) {
                val bHalf = nHalf * 0.84f
                pts.add(Offset(50f + bHalf + ndx * 0.8f, y1))
                pts.add(Offset(50f + bHalf, y1 - ndy * 0.8f))
                pts.add(Offset(50f - bHalf, y1 - ndy * 0.8f))
                pts.add(Offset(50f - bHalf - ndx * 0.8f, y1))
            }
            pts.add(Offset(x0 + cx * 0.4f, y1))
            pts.add(Offset(x0, y1 - cy * 0.4f))
            pts.add(Offset(x0, y0 + cy))
            return pts
        }

        nc.addPolygon(path, buildFramePts(0f, chamfer, notchWidth, notchDepth), 0f)
        if (hollowFrame) {
            path.fillType = PathFillType.EvenOdd
            val wall = 8f
            nc.addPolygon(
                path,
                buildFramePts(
                    wall,
                    max(2f, chamfer - wall * 0.6f),
                    max(0f, notchWidth - wall),
                    max(0f, notchDepth - 2f)
                ),
                0f
            )
        }
    }

    private fun buildHudTechPanel(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val tabHeight = (p["notchDepth"] ?: p["tabHeight"] ?: 8f).coerceIn(3f, 18f)
        val cornerCut = (p["cutSize"] ?: p["cornerCut"] ?: 12f).coerceIn(3f, 28f)
        val topSpanUnits = (p["notchWidth"] ?: 22f).coerceIn(5f, 45f) + 20f
        val x0 = 0f
        val x1 = 100f
        val y0 = 0f
        val y1 = 100f
        val (cutX, cutY) = nc.hudPair(cornerCut, 32f)
        val (tabX, tabY) = nc.hudPair(tabHeight, 20f)
        val (botStepX, botStepY) = nc.hudPair(5f, 12f)

        val topSpanEnd = (x0 + cutX + nc.hudX(topSpanUnits * 0.65f))
            .coerceIn(cutX + 4f, 100f - tabX - cutX * 0.5f - 4f)
        val botSpanStart = (x0 + cutX * 0.5f + botStepX + nc.hudX(24f))
            .coerceIn(cutX * 0.5f + botStepX + 4f, 100f - cutX - 4f)

        path.fillType = PathFillType.EvenOdd
        val pts = listOf(
            Offset(x0 + cutX, y0),
            Offset(topSpanEnd, y0),
            Offset(topSpanEnd + tabX, y0 + tabY),
            Offset(x1 - cutX * 0.5f, y0 + tabY),
            Offset(x1, y0 + tabY + cutY * 0.5f),
            Offset(x1, y1 - cutY),
            Offset(x1 - cutX, y1),
            Offset(botSpanStart, y1),
            Offset(botSpanStart - botStepX, y1 - botStepY),
            Offset(x0 + cutX * 0.5f, y1 - botStepY),
            Offset(x0, y1 - botStepY - cutY * 0.5f),
            Offset(x0, y0 + cutY)
        )
        nc.addPolygon(path, pts, 0f)
        // Sci-fi status slots cutout in top-right header
        val slotY = y0 + tabY + nc.hudY(5f)
        val slotW = nc.hudX(4f)
        val slotH = nc.hudY(4f)
        val slotStepX = nc.hudX(7f)
        val slotStartX = x1 - nc.hudX(12f)
        for (i in 0..2) {
            val sx = slotStartX - i * slotStepX
            nc.addRect(path, sx, slotY, slotW, slotH, 0.5f)
        }
    }

    // 1. HUD Asymmetric Notched Card
    private fun buildHudAsymmetricNotchedCard(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cut = (p["cutSize"] ?: 18f).coerceIn(4f, 34f)
        val notchW = (p["notchWidth"] ?: 32f).coerceIn(12f, 55f)
        val notchD = (p["notchDepth"] ?: 8f).coerceIn(2f, 18f)
        val cr = (p["cornerRadius"] ?: 0f).coerceIn(0f, 12f)

        val (cx, cy) = nc.hudPair(cut, 34f)
        val (ndx, ndy) = nc.hudPair(notchD, 18f)
        val (microX, microY) = nc.hudPair(4f, 10f)
        val safeNotchEnd = (microX + nc.hudX(notchW)).coerceIn(microX + ndx + 4f, 100f - cx - ndx - 4f)

        val pts = listOf(
            Offset(cx, 0f),
            Offset(100f - microX, 0f),
            Offset(100f, microY),
            Offset(100f, 100f - cy),
            Offset(100f - cx, 100f),
            Offset(safeNotchEnd + ndx, 100f),
            Offset(safeNotchEnd, 100f - ndy),
            Offset(microX, 100f - ndy),
            Offset(0f, 100f - ndy - microY),
            Offset(0f, cy)
        )
        nc.addPolygon(path, pts, cr)
    }

    // 2. HUD Dual-Chamfer Banner
    private fun buildHudDualChamferBanner(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val major = (p["cutSize"] ?: 20f).coerceIn(4f, 36f)
        val minor = (p["minorCut"] ?: 6f).coerceIn(0f, 24f)
        val nw = (p["notchWidth"] ?: 24f).coerceIn(0f, 45f)
        val nd = (p["notchDepth"] ?: 5f).coerceIn(0f, 14f)

        val (majX, majY) = nc.hudPair(major, 36f)
        val (minX, minY) = nc.hudPair(minor, 24f)
        val (ndx, ndy) = nc.hudPair(nd, 14f)

        val pts = ArrayList<Offset>(14)
        pts.add(Offset(majX, 0f))
        val maxHalfW = (50f - max(majX, minX) - ndx - 3f).coerceAtLeast(0f)
        val h = min(nc.hudX(nw * 0.5f), maxHalfW)
        if (h > 1.5f && nd > 0.5f) {
            pts.add(Offset(50f - h - ndx, 0f))
            pts.add(Offset(50f - h, ndy))
            pts.add(Offset(50f + h, ndy))
            pts.add(Offset(50f + h + ndx, 0f))
        }
        pts.add(Offset(100f - minX, 0f))
        if (minX > 0.3f || minY > 0.3f) pts.add(Offset(100f, minY))
        pts.add(Offset(100f, 100f - majY))
        pts.add(Offset(100f - majX, 100f))
        pts.add(Offset(minX, 100f))
        if (minX > 0.3f || minY > 0.3f) pts.add(Offset(0f, 100f - minY))
        pts.add(Offset(0f, majY))
        nc.addPolygon(path, pts, 0f)
    }

    // 3. HUD Cyber Title Ribbon
    private fun buildHudCyberTitleRibbon(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val slant = (p["slant"] ?: 18f).coerceIn(4f, 34f)
        val nw = (p["notchWidth"] ?: 30f).coerceIn(10f, 55f)
        val nd = (p["notchDepth"] ?: 6f).coerceIn(2f, 16f)

        val (slX, slY) = nc.hudPair(slant, 34f)
        val (minX, minY) = nc.hudPair(6f, 14f)
        val (ndx, ndy) = nc.hudPair(nd, 16f)
        val maxHalfW = (50f - max(slX, minX) - ndx - 3f).coerceAtLeast(2f)
        val halfW = min(nc.hudX(nw * 0.5f), maxHalfW)

        val pts = listOf(
            Offset(slX, 0f),
            Offset(50f - halfW - ndx, 0f),
            Offset(50f - halfW, ndy),
            Offset(50f + halfW, ndy),
            Offset(50f + halfW + ndx, 0f),
            Offset(100f - minX, 0f),
            Offset(100f, minY),
            Offset(100f, 100f - slY),
            Offset(100f - slX, 100f),
            Offset(50f + halfW + ndx, 100f),
            Offset(50f + halfW, 100f - ndy),
            Offset(50f - halfW, 100f - ndy),
            Offset(50f - halfW - ndx, 100f),
            Offset(minX, 100f),
            Offset(0f, 100f - minY),
            Offset(0f, slY)
        )
        nc.addPolygon(path, pts, 0f)
    }

    // 4. HUD Top-Tab Container
    private fun buildHudTopTabContainer(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val tabW = (p["tabWidth"] ?: 42f).coerceIn(18f, 70f)
        val tabH = (p["tabHeight"] ?: 11f).coerceIn(4f, 22f)
        val cut = (p["cutSize"] ?: 12f).coerceIn(2f, 26f)

        val (cx, cy) = nc.hudPair(cut, 26f)
        val (tx, ty) = nc.hudPair(tabH, 22f)
        val safeTabW = (cx + nc.hudX(tabW * 0.85f)).coerceIn(cx + 4f, 100f - cx - tx - 4f)

        val pts = listOf(
            Offset(cx, 0f),
            Offset(safeTabW, 0f),
            Offset(safeTabW + tx, ty),
            Offset(100f - cx, ty),
            Offset(100f, ty + cy),
            Offset(100f, 100f - cy),
            Offset(100f - cx, 100f),
            Offset(cx, 100f),
            Offset(0f, 100f - cy),
            Offset(0f, cy)
        )
        nc.addPolygon(path, pts, 0f)
    }

    // 5. HUD Mecha Hex Shield
    private fun buildHudMechaHexShield(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cut = (p["cutSize"] ?: 22f).coerceIn(8f, 36f)
        val sideNotch = (p["sideNotch"] ?: 7f).coerceIn(0f, 16f)
        val crownNotch = (p["notchDepth"] ?: 6f).coerceIn(0f, 16f)

        val (cx, cy) = nc.hudPair(cut, 36f)
        val (snX, snY) = nc.hudPair(sideNotch, 16f)
        val (cnX, cnY) = nc.hudPair(crownNotch, 16f)
        val crownHalfW = nc.hudX(9f).coerceAtMost((50f - cx - cnX - 2f).coerceAtLeast(2f))
        val sideHalfH = nc.hudY(8f).coerceAtMost((50f - cy - snY - 2f).coerceAtLeast(2f))

        val pts = listOf(
            Offset(cx, 0f),
            Offset(50f - crownHalfW - cnX, 0f),
            Offset(50f - crownHalfW, cnY),
            Offset(50f + crownHalfW, cnY),
            Offset(50f + crownHalfW + cnX, 0f),
            Offset(100f - cx, 0f),
            Offset(100f, cy),
            Offset(100f, 50f - sideHalfH - snY),
            Offset(100f - snX, 50f - sideHalfH),
            Offset(100f - snX, 50f + sideHalfH),
            Offset(100f, 50f + sideHalfH + snY),
            Offset(100f, 100f - cy),
            Offset(100f - cx, 100f),
            Offset(cx, 100f),
            Offset(0f, 100f - cy),
            Offset(0f, 50f + sideHalfH + snY),
            Offset(snX, 50f + sideHalfH),
            Offset(snX, 50f - sideHalfH),
            Offset(0f, 50f - sideHalfH - snY),
            Offset(0f, cy)
        )
        nc.addPolygon(path, pts, 0f)
    }

    // 6. HUD Stepped Quote Box
    private fun buildHudSteppedQuoteBox(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val span = (p["stepSpan"] ?: 38f).coerceIn(15f, 65f)
        val depth = (p["stepDepth"] ?: 9f).coerceIn(3f, 20f)
        val cut = (p["cutSize"] ?: 12f).coerceIn(2f, 26f)

        val (cx, cy) = nc.hudPair(cut, 26f)
        val (dx, dy) = nc.hudPair(depth, 20f)
        val safeSpan = nc.hudX(span).coerceIn(cx * 0.5f + 4f, 100f - cx - dx - 4f)

        val pts = listOf(
            Offset(cx, dy),
            Offset(100f - safeSpan - dx, dy),
            Offset(100f - safeSpan, 0f),
            Offset(100f - cx * 0.5f, 0f),
            Offset(100f, cy * 0.5f),
            Offset(100f, 100f - dy - cy),
            Offset(100f - cx, 100f - dy),
            Offset(safeSpan + dx, 100f - dy),
            Offset(safeSpan, 100f),
            Offset(cx * 0.5f, 100f),
            Offset(0f, 100f - cy * 0.5f),
            Offset(0f, dy + cy)
        )
        nc.addPolygon(path, pts, 0f)
    }

    // 7. HUD Split Header Pill
    private fun buildHudSplitHeaderPill(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cut = (p["cutSize"] ?: 22f).coerceIn(6f, 36f)
        val nw = (p["notchWidth"] ?: 24f).coerceIn(8f, 48f)
        val nd = (p["notchDepth"] ?: 6f).coerceIn(2f, 16f)

        val (cx, cy) = nc.hudPair(cut, 36f)
        val (ndx, ndy) = nc.hudPair(nd, 16f)
        val maxHalfW = (50f - cx - ndx - 3f).coerceAtLeast(2f)
        val halfW = min(nc.hudX(nw * 0.5f), maxHalfW)

        val pts = listOf(
            Offset(cx, 0f),
            Offset(50f - halfW - ndx, 0f),
            Offset(50f - halfW, ndy),
            Offset(50f + halfW, ndy),
            Offset(50f + halfW + ndx, 0f),
            Offset(100f - cx, 0f),
            Offset(100f, cy),
            Offset(100f, 100f - cy),
            Offset(100f - cx, 100f),
            Offset(50f + halfW + ndx, 100f),
            Offset(50f + halfW, 100f - ndy),
            Offset(50f - halfW, 100f - ndy),
            Offset(50f - halfW - ndx, 100f),
            Offset(cx, 100f),
            Offset(0f, 100f - cy),
            Offset(0f, cy)
        )
        nc.addPolygon(path, pts, 0f)
    }

    // 8. HUD Corner-Step Frame
    private fun buildHudCornerStepFrame(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val stepW = (p["stepSize"] ?: 16f).coerceIn(6f, 34f)
        val stepD = (p["stepDepth"] ?: 8f).coerceIn(3f, 20f)
        val cut = (p["cutSize"] ?: 4f).coerceIn(0f, 12f)

        val safeStepW = stepW.coerceIn(6f, 34f)
        val safeStepD = min(stepD, safeStepW * 0.75f)
        val safeCut = min(cut, safeStepD * 0.85f)

        val (sx, sy) = nc.hudPair(safeStepW, 34f)
        val (dx, dy) = nc.hudPair(safeStepD, 22f)
        val (bx, by) = nc.hudPair(safeCut, 14f)

        val stepPts = listOf(
            Offset(sx, 0f),
            Offset(100f - sx, 0f),
            Offset(100f - sx + bx, by),
            Offset(100f - sx + bx, dy),
            Offset(100f - dx, dy),
            Offset(100f - dx, sy - by),
            Offset(100f - dx + bx, sy),
            Offset(100f, sy),
            Offset(100f, 100f - sy),
            Offset(100f - dx + bx, 100f - sy),
            Offset(100f - dx, 100f - sy + by),
            Offset(100f - dx, 100f - dy),
            Offset(100f - sx + bx, 100f - dy),
            Offset(100f - sx + bx, 100f - by),
            Offset(100f - sx, 100f),
            Offset(sx, 100f),
            Offset(sx - bx, 100f - by),
            Offset(sx - bx, 100f - dy),
            Offset(dx, 100f - dy),
            Offset(dx, 100f - sy + by),
            Offset(dx - bx, 100f - sy),
            Offset(0f, 100f - sy),
            Offset(0f, sy),
            Offset(dx - bx, sy),
            Offset(dx, sy - by),
            Offset(dx, dy),
            Offset(sx - bx, dy),
            Offset(sx - bx, by)
        )
        nc.addPolygon(path, stepPts, 0f)
    }

    // 9. HUD Tactical Tag
    private fun buildHudTacticalTag(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val tip = (p["pointLength"] ?: 26f).coerceIn(8f, 44f)
        val cut = (p["cutSize"] ?: 12f).coerceIn(2f, 26f)
        val holeR = (p["holeRadius"] ?: 5f).coerceIn(0f, 14f)

        val (tipX, tipY) = nc.hudPair(tip, 44f)
        val (cx, cy) = nc.hudPair(cut, 26f)

        path.fillType = PathFillType.EvenOdd
        val pts = listOf(
            Offset(cx, 0f),
            Offset(100f - tipX, 0f),
            Offset(100f, tipY),
            Offset(100f, 100f - tipY),
            Offset(100f - tipX, 100f),
            Offset(cx, 100f),
            Offset(0f, 100f - cy),
            Offset(0f, cy)
        )
        nc.addPolygon(path, pts, 0f)
        if (holeR > 0.8f) {
            val holeOffsetX = nc.hudX((tip * 0.55f).coerceAtLeast(holeR * 2.2f))
            nc.addEllipse(
                path = path,
                cx = (100f - holeOffsetX).coerceIn(20f, 92f),
                cy = 50f,
                rx = nc.hudX(holeR),
                ry = nc.hudY(holeR)
            )
        }
    }

    // 10. HUD Trapezoid Dock
    private fun buildHudTrapezoidDock(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val taper = (p["taper"] ?: 18f).coerceIn(4f, 34f)
        val cut = (p["cutSize"] ?: 9f).coerceIn(2f, 22f)
        val lip = (p["notchDepth"] ?: 6f).coerceIn(0f, 16f)

        val (tx, ty) = nc.hudPair(taper, 34f)
        val (cx, cy) = nc.hudPair(cut, 22f)
        val (lx, ly) = nc.hudPair(lip, 16f)
        val lipHalfW = nc.hudX(14f).coerceAtMost((50f - tx - cx - lx - 2f).coerceAtLeast(2f))

        val pts = listOf(
            Offset(tx + cx, 0f),
            Offset(50f - lipHalfW - lx, 0f),
            Offset(50f - lipHalfW, ly),
            Offset(50f + lipHalfW, ly),
            Offset(50f + lipHalfW + lx, 0f),
            Offset(100f - tx - cx, 0f),
            Offset(100f - tx, cy),
            Offset(100f, cy + ty),
            Offset(100f, 100f - cy),
            Offset(100f - cx, 100f),
            Offset(cx, 100f),
            Offset(0f, 100f - cy),
            Offset(0f, cy + ty),
            Offset(tx, cy)
        )
        nc.addPolygon(path, pts, 0f)
    }

    // 11. HUD Octagon Armor Plate
    private fun buildHudOctagonArmorPlate(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cut = (p["cutSize"] ?: 20f).coerceIn(6f, 36f)
        val sideNotch = (p["sideNotch"] ?: 6f).coerceIn(0f, 18f)
        val notchSpan = (p["notchWidth"] ?: 24f).coerceIn(8f, 44f)

        val (cx, cy) = nc.hudPair(cut, 36f)
        val (snX, snY) = nc.hudPair(sideNotch, 18f)
        val maxHalfSpan = (50f - cy - snY - 2f).coerceAtLeast(2f)
        val halfSpan = min(nc.hudY(notchSpan * 0.5f), maxHalfSpan)

        val pts = listOf(
            Offset(cx, 0f),
            Offset(100f - cx, 0f),
            Offset(100f, cy),
            Offset(100f, 50f - halfSpan - snY),
            Offset(100f - snX, 50f - halfSpan),
            Offset(100f - snX, 50f + halfSpan),
            Offset(100f, 50f + halfSpan + snY),
            Offset(100f, 100f - cy),
            Offset(100f - cx, 100f),
            Offset(cx, 100f),
            Offset(0f, 100f - cy),
            Offset(0f, 50f + halfSpan + snY),
            Offset(snX, 50f + halfSpan),
            Offset(snX, 50f - halfSpan),
            Offset(0f, 50f - halfSpan - snY),
            Offset(0f, cy)
        )
        nc.addPolygon(path, pts, 0f)
    }

    // 12. HUD Chevron Callout
    private fun buildHudChevronCallout(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val nose = (p["chevronDepth"] ?: 22f).coerceIn(6f, 38f)
        val cut = (p["cutSize"] ?: 12f).coerceIn(2f, 26f)
        val tail = (p["tailNotch"] ?: 12f).coerceIn(0f, 24f)

        val (nx, ny) = nc.hudPair(nose, 38f)
        val (cx, cy) = nc.hudPair(cut, 26f)
        val safeTail = min(tail, (50f - cut - 4f).coerceAtLeast(0f))
        val (tx, ty) = nc.hudPair(safeTail, 24f)

        val pts = ArrayList<Offset>(10)
        pts.add(Offset(cx, 0f))
        pts.add(Offset(100f - nx, 0f))
        pts.add(Offset(100f, ny))
        pts.add(Offset(100f, 100f - ny))
        pts.add(Offset(100f - nx, 100f))
        pts.add(Offset(cx, 100f))
        pts.add(Offset(0f, 100f - cy))
        if (tx > 0.5f && ty > 0.5f && 50f + ty < 100f - cy) {
            pts.add(Offset(0f, 50f + ty))
            pts.add(Offset(tx, 50f))
            pts.add(Offset(0f, 50f - ty))
        }
        pts.add(Offset(0f, cy))
        nc.addPolygon(path, pts, 0f)
    }

    // 13. HUD Recessed Sidebar Frame
    private fun buildHudRecessedSidebarFrame(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val span = (p["recessSpan"] ?: 44f).coerceIn(16f, 68f)
        val depth = (p["recessDepth"] ?: 9f).coerceIn(3f, 22f)
        val cut = (p["cutSize"] ?: 14f).coerceIn(4f, 28f)

        val (cx, cy) = nc.hudPair(cut, 28f)
        val (rx, ry) = nc.hudPair(depth, 22f)
        val maxHalfS = (50f - cy - ry - 2f).coerceAtLeast(4f)
        val halfS = min(nc.hudY(span * 0.5f), maxHalfS)

        val pts = listOf(
            Offset(cx, 0f),
            Offset(100f - cx, 0f),
            Offset(100f, cy),
            Offset(100f, 100f - cy),
            Offset(100f - cx, 100f),
            Offset(cx, 100f),
            Offset(0f, 100f - cy),
            Offset(0f, 50f + halfS + ry),
            Offset(rx, 50f + halfS),
            Offset(rx, 50f - halfS),
            Offset(0f, 50f - halfS - ry),
            Offset(0f, cy)
        )
        nc.addPolygon(path, pts, 0f)
    }

    // 14. HUD Cut-Corner Pill
    private fun buildHudCutCornerPill(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cut = (p["cutSize"] ?: 16f).coerceIn(4f, 34f)
        val cr = (p["cornerRadius"] ?: 4f).coerceIn(0f, 18f)
        val nw = (p["notchWidth"] ?: 18f).coerceIn(0f, 42f)

        val (cx, cy) = nc.hudPair(cut, 34f)
        val (ndx, ndy) = nc.hudPair(4f, 10f)
        val maxHalfW = (50f - cx - ndx - 3f).coerceAtLeast(0f)
        val h = min(nc.hudX(nw * 0.5f), maxHalfW)

        val pts = ArrayList<Offset>(12)
        pts.add(Offset(cx, 0f))
        if (h > 1.5f) {
            pts.add(Offset(50f - h - ndx, 0f))
            pts.add(Offset(50f - h, ndy))
            pts.add(Offset(50f + h, ndy))
            pts.add(Offset(50f + h + ndx, 0f))
        }
        pts.add(Offset(100f - cx, 0f))
        pts.add(Offset(100f, cy))
        pts.add(Offset(100f, 100f - cy))
        pts.add(Offset(100f - cx, 100f))
        pts.add(Offset(cx, 100f))
        pts.add(Offset(0f, 100f - cy))
        pts.add(Offset(0f, cy))
        nc.addPolygon(path, pts, cr)
    }

    // 15. HUD Cyber Ticket
    private fun buildHudCyberTicket(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val bite = (p["StubNotch"] ?: 11f).coerceIn(4f, 20f)
        val stubPos = (p["stubPos"] ?: 70f).coerceIn(22f, 78f)
        val cut = (p["cutSize"] ?: 12f).coerceIn(2f, 24f)

        val (cx, cy) = nc.hudPair(cut, 24f)
        val (bx, by) = nc.hudPair(bite, 20f)
        val stubOffsetFromRight = nc.hudX(100f - stubPos)
        val safeStubPos = (100f - stubOffsetFromRight).coerceIn(cx + bx + 4f, 100f - cx - bx - 4f)

        val pts = listOf(
            Offset(cx, 0f),
            Offset(safeStubPos - bx, 0f),
            Offset(safeStubPos, by),
            Offset(safeStubPos + bx, 0f),
            Offset(100f - cx, 0f),
            Offset(100f, cy),
            Offset(100f, 100f - cy),
            Offset(100f - cx, 100f),
            Offset(safeStubPos + bx, 100f),
            Offset(safeStubPos, 100f - by),
            Offset(safeStubPos - bx, 100f),
            Offset(cx, 100f),
            Offset(0f, 100f - cy),
            Offset(0f, cy)
        )
        nc.addPolygon(path, pts, 0f)
    }

    // 16. HUD Sci-Fi Crest
    private fun buildHudSciFiCrest(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val crownCut = (p["crownCut"] ?: 18f).coerceIn(6f, 34f)
        val botChamfer = (100f - (p["pointHeight"] ?: 66f).coerceIn(52f, 88f)).coerceIn(12f, 44f)
        val dip = (p["notchDepth"] ?: 7f).coerceIn(0f, 18f)

        val (cx, cy) = nc.hudPair(crownCut, 34f)
        val (botX, botY) = nc.hudPair(botChamfer, 44f)
        val (dx, dy) = nc.hudPair(dip, 18f)
        val notchHalfW = nc.hudX(9f).coerceAtMost((50f - cx - dx - 2f).coerceAtLeast(2f))

        val pts = listOf(
            Offset(cx, 0f),
            Offset(50f - notchHalfW - dx, 0f),
            Offset(50f - notchHalfW, dy),
            Offset(50f + notchHalfW, dy),
            Offset(50f + notchHalfW + dx, 0f),
            Offset(100f - cx, 0f),
            Offset(100f, cy),
            Offset(100f, 100f - botY),
            Offset(100f - botX, 100f),
            Offset(botX, 100f),
            Offset(0f, 100f - botY),
            Offset(0f, cy)
        )
        nc.addPolygon(path, pts, 0f)
    }

    private fun buildHudBracket(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val bracketGap = (p["bracketGap"] ?: 16f).coerceIn(5f, 35f)
        val armLength = (p["bracketLength"] ?: p["armLength"] ?: 26f).coerceIn(10f, 38f)
        val strokeWidth = (p["strokeWidth"] ?: 3.5f).coerceIn(1.5f, 10f)
        val inset = ((bracketGap - 5f) * 0.45f).coerceIn(0f, 18f)
        val (mX, mY) = nc.hudPair(strokeWidth * 0.6f + inset, 22f)
        val x0 = mX
        val y0 = mY
        val x1 = 100f - mX
        val y1 = 100f - mY
        val availX = ((x1 - x0) * 0.46f).coerceAtLeast(6f)
        val availY = ((y1 - y0) * 0.46f).coerceAtLeast(6f)
        val armX = min(nc.hudX(armLength), availX)
        val armY = min(nc.hudY(armLength), availY)
        val cX = min(armX * 0.3f, nc.hudX(8f))
        val cY = min(armY * 0.3f, nc.hudY(8f))

        // Top-Left Bracket
        nc.addPolylineRibbon(
            path,
            listOf(Offset(x0, y0 + armY), Offset(x0, y0 + cY), Offset(x0 + cX, y0), Offset(x0 + armX, y0)),
            strokeWidth,
            roundCaps = false
        )
        // Top-Right Bracket
        nc.addPolylineRibbon(
            path,
            listOf(Offset(x1 - armX, y0), Offset(x1 - cX, y0), Offset(x1, y0 + cY), Offset(x1, y0 + armY)),
            strokeWidth,
            roundCaps = false
        )
        // Bottom-Right Bracket
        nc.addPolylineRibbon(
            path,
            listOf(Offset(x1, y1 - armY), Offset(x1, y1 - cY), Offset(x1 - cX, y1), Offset(x1 - armX, y1)),
            strokeWidth,
            roundCaps = false
        )
        // Bottom-Left Bracket
        nc.addPolylineRibbon(
            path,
            listOf(Offset(x0 + armX, y1), Offset(x0 + cX, y1), Offset(x0, y1 - cY), Offset(x0, y1 - armY)),
            strokeWidth,
            roundCaps = false
        )
    }

    private fun buildHudDoubleFrame(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val gap = (p["lineGap"] ?: p["gap"] ?: 5f).coerceIn(2f, 16f)
        val chamfer = (p["cutSize"] ?: p["chamfer"] ?: 9f).coerceIn(2f, 24f)
        val strokeWidth = (p["strokeWidth"] ?: 3.5f).coerceIn(2f, 8f)
        val baseInset = (p["inset"] ?: 9f).coerceIn(4f, 16f)

        fun addChamferLoop(inset: Float, cut: Float) {
            val (ix, iy) = nc.hudPair(inset, 38f)
            val x0 = ix
            val y0 = iy
            val x1 = 100f - ix
            val y1 = 100f - iy
            val (cx, cy) = nc.hudPair(max(2f, cut), 32f)
            val pts = listOf(
                Offset(x0 + cx, y0),
                Offset(x1 - cx, y0),
                Offset(x1, y0 + cy),
                Offset(x1, y1 - cy),
                Offset(x1 - cx, y1),
                Offset(x0 + cx, y1),
                Offset(x0, y1 - cy),
                Offset(x0, y0 + cy)
            )
            nc.addPolygon(path, pts, 0f)
        }

        path.fillType = PathFillType.EvenOdd
        val delta = max(0f, baseInset - 4f)
        addChamferLoop(delta, chamfer)
        addChamferLoop(delta + strokeWidth, max(1.5f, chamfer - strokeWidth * 0.6f))
        val innerInset = delta + strokeWidth + gap
        addChamferLoop(innerInset, max(2f, chamfer - gap * 0.6f))
        addChamferLoop(innerInset + strokeWidth * 0.85f, max(1.5f, chamfer - gap * 0.8f))
    }

    private fun buildHudTarget(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val bracketGap = (p["bracketGap"] ?: 16f).coerceIn(5f, 35f)
        val tickLength = (p["tickLength"] ?: 10f).coerceIn(3f, 18f)
        val cornerTicks = (p["cornerTicks"] ?: 1f) >= 0.5f
        val strokeWidth = 3.5f

        val outerR = (44f - (bracketGap - 5f) * 0.25f).coerceIn(26f, 46f)
        val innerR = (outerR * 0.52f).coerceIn(10f, 28f)
        val arcGapDeg = (bracketGap * 1.15f).coerceIn(8f, 44f)
        val arcSweep = max(18f, 90f - arcGapDeg)

        path.fillType = PathFillType.EvenOdd
        for (q in 0 until 4) {
            nc.addArcRibbon(path, 50f, 50f, outerR, q * 90f + arcGapDeg * 0.5f, arcSweep, strokeWidth)
        }
        nc.addCircle(path, 50f, 50f, innerR + strokeWidth * 0.4f)
        nc.addCircle(path, 50f, 50f, max(2f, innerR - strokeWidth * 0.4f))

        // Cardinal crosshair ticks always controlled by tickLength
        val tickCount = if (cornerTicks) 8 else 4
        for (i in 0 until tickCount) {
            val a = (i.toFloat() * 2f * PI.toFloat()) / tickCount.toFloat()
            val r0 = max(innerR + 2f, outerR - tickLength * 0.65f)
            val r1 = min(49f, outerR + tickLength * 0.35f)
            nc.addLineSegmentRibbon(
                path,
                50f + r0 * cos(a),
                50f + r0 * sin(a),
                50f + r1 * cos(a),
                50f + r1 * sin(a),
                max(2f, strokeWidth * 0.7f),
                false
            )
        }
        nc.addCircle(path, 50f, 50f, max(2.5f, strokeWidth * 0.8f))
    }

    private fun buildHudHexagonal(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val cutSize = (p["cutSize"] ?: 24f).coerceIn(8f, 32f)
        val notchDepth = (p["notchDepth"] ?: 7f).coerceIn(2f, 15f)
        val cornerTicks = (p["cornerTicks"] ?: p["sideTicks"] ?: 1f) >= 0.5f

        val (cx, cy) = nc.hudPair(cutSize, 38f)
        val (nx, ny) = nc.hudPair(notchDepth, 18f)
        val outerPts = listOf(
            Offset(cx, 6f),
            Offset(100f - cx, 6f),
            Offset(94f, 50f),
            Offset(100f - cx, 94f),
            Offset(cx, 94f),
            Offset(6f, 50f)
        )
        val innerPts = listOf(
            Offset(cx + nx * 0.8f, 6f + ny),
            Offset(100f - cx - nx * 0.8f, 6f + ny),
            Offset(94f - nx * 1.15f, 50f),
            Offset(100f - cx - nx * 0.8f, 94f - ny),
            Offset(cx + nx * 0.8f, 94f - ny),
            Offset(6f + nx * 1.15f, 50f)
        )

        path.fillType = PathFillType.EvenOdd
        nc.addPolygon(path, outerPts, 0f)
        nc.addPolygon(path, innerPts, 0f)

        if (cornerTicks) {
            nc.addRect(path, 1f, 45f, 4f, 10f, 0.5f)
            nc.addRect(path, 95f, 45f, 4f, 10f, 0.5f)
            nc.addRect(path, 45f, 1f, 10f, 3f, 0.5f)
            nc.addRect(path, 45f, 96f, 10f, 3f, 0.5f)
        }
    }

    private fun buildRadialInterface(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val segments = (p["segments"] ?: 12f).roundToInt().coerceIn(3, 24)
        val outerPct = (p["outerRadius"] ?: 96f).coerceIn(30f, 100f)
        val rawInnerPct = (p["innerRadius"] ?: 60f).coerceIn(10f, 88f)
        val innerPct = min(rawInnerPct, outerPct * 0.92f)
        val gapAngle = (p["gap"] ?: p["gapAngle"] ?: 7f).coerceIn(1f, 20f)

        val sweep = max(4f, (360f / segments.toFloat()) - gapAngle)
        val outerPx = (outerPct / 100f) * nc.halfMinPx
        val innerPx = (innerPct / 100f) * nc.halfMinPx
        val steps = 16

        for (i in 0 until segments) {
            val startDeg = i * (360f / segments.toFloat()) + gapAngle * 0.5f
            val rOut = if (i % 2 == 0) outerPx else max(innerPx + 2f, outerPx * 0.93f)
            val rIn = if (i % 2 == 0) innerPx else min(rOut - 2f, innerPx * 1.06f)
            for (s in 0..steps) {
                val rad = degToRad(startDeg + sweep * (s.toFloat() / steps.toFloat()))
                val x = nc.cxPx + rOut * cos(rad)
                val y = nc.cyPx + rOut * sin(rad)
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            for (s in steps downTo 0) {
                val rad = degToRad(startDeg + sweep * (s.toFloat() / steps.toFloat()))
                path.lineTo(nc.cxPx + rIn * cos(rad), nc.cyPx + rIn * sin(rad))
            }
            path.close()
        }
        path.fillType = PathFillType.EvenOdd
        nc.addCirclePx(path, nc.cxPx, nc.cyPx, max(4f, innerPx * 0.55f))
        nc.addCirclePx(path, nc.cxPx, nc.cyPx, max(1.5f, innerPx * 0.3f))
    }

    private fun buildTechGrid(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val rows = (p["rows"] ?: p["divisions"] ?: 7f).roundToInt().coerceIn(2, 12)
        val cols = (p["columns"] ?: p["divisions"] ?: 7f).roundToInt().coerceIn(2, 12)
        val strokeWidth = (p["lineThickness"] ?: p["strokeWidth"] ?: 2.5f).coerceIn(1f, 8f)
        val spacing = (p["spacing"] ?: 12f).coerceIn(5f, 15f)

        val maxW = 86f
        val maxH = 86f
        val spanW = min(maxW, spacing * cols)
        val spanH = min(maxH, spacing * rows)
        val x0 = 50f - spanW * 0.5f
        val y0 = 50f - spanH * 0.5f
        val stepX = spanW / cols.toFloat()
        val stepY = spanH / rows.toFloat()

        for (c in 0..cols) {
            val x = x0 + c * stepX
            nc.addLineSegmentRibbon(path, x, y0, x, y0 + spanH, strokeWidth, false)
        }
        for (r in 0..rows) {
            val y = y0 + r * stepY
            nc.addLineSegmentRibbon(path, x0, y, x0 + spanW, y, strokeWidth, false)
        }
    }

    private fun buildCircuitMark(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val branches = (p["branches"] ?: p["traces"] ?: 4f).roundToInt().coerceIn(2, 10)
        val strokeWidth = (p["lineThickness"] ?: p["strokeWidth"] ?: 3f).coerceIn(1f, 8f)
        val nodeRadius = (p["nodeRadius"] ?: 4f).coerceIn(1f, 8f)
        val spacing = (p["spacing"] ?: 11f).coerceIn(5f, 15f)

        path.fillType = PathFillType.EvenOdd
        nc.addRect(path, 38f, 38f, 24f, 24f, 3f)
        nc.addRect(path, 43f, 43f, 14f, 14f, 1.5f)

        val reach = (24f + spacing * 1.45f).coerceIn(24f, 46f)
        val midReach = (16f + spacing * 0.7f).coerceIn(16f, reach - 4f)
        for (i in 0 until branches) {
            val a = (i.toFloat() * 2f * PI.toFloat()) / branches.toFloat() - PI.toFloat() / 4f
            val bendA = a + if (i % 2 == 0) 0.30f else -0.30f

            val p0 = Offset(50f + 12f * cos(a), 50f + 12f * sin(a))
            val p1 = Offset(50f + midReach * cos(a), 50f + midReach * sin(a))
            val p2 = Offset(50f + reach * cos(bendA), 50f + reach * sin(bendA))

            nc.addPolylineRibbon(path, listOf(p0, p1, p2), strokeWidth, roundCaps = true)
            nc.addCircle(path, p2.x, p2.y, nodeRadius)
            nc.addCircle(path, p2.x, p2.y, max(1f, nodeRadius * 0.45f))
        }
    }

    private fun buildTechCross(nc: NormCanvas, p: Map<String, Float>, path: Path) {
        val armWidth = (p["armThickness"] ?: p["armWidth"] ?: 23f).coerceIn(8f, 40f)
        val centerGap = (p["notchDepth"] ?: p["centerGap"] ?: 6f).coerceIn(0f, 16f)
        val cornerTicks = (p["cornerTicks"] ?: 1f) >= 0.5f
        val chamfer = 5f
        val safeHalf = armWidth / 2f
        val (halfX, halfY) = nc.hudPair(safeHalf, 25f)
        val (mX, mY) = nc.hudPair(8f, 14f)
        val safeChamfer = min(chamfer, safeHalf * 0.7f)
        val (cx, cy) = nc.hudPair(safeChamfer, 14f)

        if (centerGap > 1f) {
            val (gxOff, gyOff) = nc.hudPair(centerGap, 18f)
            val gx0 = 50f - gxOff
            val gx1 = 50f + gxOff
            val gy0 = 50f - gyOff
            val gy1 = 50f + gyOff
            // Top arm
            nc.addPolygon(
                path,
                listOf(
                    Offset(50f - halfX + cx, mY),
                    Offset(50f + halfX - cx, mY),
                    Offset(50f + halfX, mY + cy),
                    Offset(50f + halfX, gy0),
                    Offset(50f - halfX, gy0),
                    Offset(50f - halfX, mY + cy)
                )
            )
            // Bottom arm
            nc.addPolygon(
                path,
                listOf(
                    Offset(50f - halfX, gy1),
                    Offset(50f + halfX, gy1),
                    Offset(50f + halfX, 100f - mY - cy),
                    Offset(50f + halfX - cx, 100f - mY),
                    Offset(50f - halfX + cx, 100f - mY),
                    Offset(50f - halfX, 100f - mY - cy)
                )
            )
            // Left arm
            nc.addPolygon(
                path,
                listOf(
                    Offset(mX + cx, 50f - halfY),
                    Offset(gx0, 50f - halfY),
                    Offset(gx0, 50f + halfY),
                    Offset(mX + cx, 50f + halfY),
                    Offset(mX, 50f + halfY - cy),
                    Offset(mX, 50f - halfY + cy)
                )
            )
            // Right arm
            nc.addPolygon(
                path,
                listOf(
                    Offset(gx1, 50f - halfY),
                    Offset(100f - mX - cx, 50f - halfY),
                    Offset(100f - mX, 50f - halfY + cy),
                    Offset(100f - mX, 50f + halfY - cy),
                    Offset(100f - mX - cx, 50f + halfY),
                    Offset(gx1, 50f + halfY)
                )
            )
            val dotR = max(2f, centerGap * 0.35f)
            nc.addEllipse(path, 50f, 50f, nc.hudX(dotR), nc.hudY(dotR))
        } else {
            val pts = listOf(
                Offset(50f - halfX, mY),
                Offset(50f + halfX, mY),
                Offset(50f + halfX, 50f - halfY),
                Offset(100f - mX, 50f - halfY),
                Offset(100f - mX, 50f + halfY),
                Offset(50f + halfX, 50f + halfY),
                Offset(50f + halfX, 100f - mY),
                Offset(50f - halfX, 100f - mY),
                Offset(50f - halfX, 50f + halfY),
                Offset(mX, 50f + halfY),
                Offset(mX, 50f - halfY),
                Offset(50f - halfX, 50f - halfY)
            )
            nc.addPolygon(path, pts, safeChamfer)
        }

        if (cornerTicks) {
            val t = nc.hudX(6f)
            val th = nc.hudY(6f)
            nc.addRect(path, mX, mY, t, th, 0f)
            nc.addRect(path, 100f - mX - t, mY, t, th, 0f)
            nc.addRect(path, mX, 100f - mY - th, t, th, 0f)
            nc.addRect(path, 100f - mX - t, 100f - mY - th, t, th, 0f)
        }
    }
}
