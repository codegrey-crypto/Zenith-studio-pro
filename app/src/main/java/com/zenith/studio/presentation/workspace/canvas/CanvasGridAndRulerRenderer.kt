package com.zenith.studio.presentation.workspace.canvas

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.GridType
import com.zenith.studio.data.models.RulerType
import com.zenith.studio.data.models.StudioRuler
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

object CanvasGridAndRulerRenderer {

    private const val PHI = 1.61803398875f
    private const val INV_PHI = 1f / PHI
    private const val COMP_INV_PHI = 1f - INV_PHI

    private val secondaryArtboardLabelPaint: Paint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.LTGRAY
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    fun DrawScope.drawSecondaryArtboardPreviews(
        artboards: List<ArtboardModel>,
        activeIndex: Int,
        config: CanvasConfig = CanvasConfig(),
        isLowRamMode: Boolean = false
    ) {
        if (artboards.size <= 1) return
        val activeAb = artboards.getOrElse(activeIndex) { artboards.first() }
        artboards.forEachIndexed { idx, other ->
            if (idx == activeIndex) return@forEachIndexed
            val relX = other.offsetX - activeAb.offsetX
            val relY = other.offsetY - activeAb.offsetY
            val secW = other.widthPx.toFloat().coerceAtLeast(1f)
            val secH = other.heightPx.toFloat().coerceAtLeast(1f)
            val secBg = Color(other.backgroundColorArgb.toInt())

            val compositeImg = runCatching {
                CanvasRenderer.getOrRenderArtboardPreviewImage(
                    artboard = other,
                    config = config,
                    isLowRamMode = isLowRamMode
                )
            }.getOrNull()

            if (compositeImg != null) {
                drawImage(
                    image = compositeImg,
                    srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                    srcSize = androidx.compose.ui.unit.IntSize(compositeImg.width, compositeImg.height),
                    dstOffset = androidx.compose.ui.unit.IntOffset(kotlin.math.round(relX).toInt(), kotlin.math.round(relY).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(kotlin.math.round(secW).toInt(), kotlin.math.round(secH).toInt()),
                    alpha = 0.96f,
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium
                )
            } else {
                drawRect(
                    color = secBg.copy(alpha = 0.92f),
                    topLeft = Offset(relX, relY),
                    size = Size(secW, secH)
                )
            }
            drawRect(
                color = Color(0xFF475569),
                topLeft = Offset(relX, relY),
                size = Size(secW, secH),
                style = Stroke(width = 3f)
            )
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawText(
                    "${other.name} (${other.widthPx}x${other.heightPx})",
                    relX,
                    relY - 12f,
                    secondaryArtboardLabelPaint
                )
            }
        }
    }

    /**
     * 4-System Mathematical Grid Renderer:
     * 1. SQUARE: Uniform/Cartesian column & row matrix (dx = W / cols, dy = H / rows).
     * 2. ISOMETRIC: True 30° / 60° equilateral diamond lattice dynamically bound to BOTH
     *    column density (dx = W / cols) and row density (dy = H / rows).
     * 3. GOLDEN_RATIO: Harmonic Phi (1 / 1.618034) section lines + recursive 8-chamber
     *    Fibonacci Golden Spiral overlay.
     * 4. POLAR: Concentric radial rings (gridRows) + angular ray subdivisions (gridColumns).
     */
    fun DrawScope.drawConfiguredGrid(
        abW: Float,
        abH: Float,
        config: CanvasConfig,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false
    ) {
        if (config.gridEnabled && config.gridDimensionMode == com.zenith.studio.data.models.GridDimensionMode.THREE_D) {
            with(com.zenith.studio.domain.geometry.PerspectiveCageEngine) {
                draw3DPerspectiveCage(
                    state = config.threeDGrid,
                    abW = abW,
                    abH = abH,
                    isInteracting = isInteracting
                )
            }
            if (config.rulerEnabled) {
                drawEdgeRulersAndBleed(abW, abH)
            }
            return
        }

        if (!config.gridEnabled) {
            if (config.rulerEnabled) {
                drawEdgeRulersAndBleed(abW, abH)
            }
            return
        }

        val baseAlpha = (config.gridOpacityPct.coerceIn(5, 60) / 100f)
        val gridColor = Color(0xFF0F172A).copy(alpha = (baseAlpha * 1.2f).coerceIn(0.05f, 0.70f))
        val accentGridColor = ElectricCyan.copy(alpha = (baseAlpha * 2.2f).coerceIn(0.15f, 0.85f))
        val emeraldGridColor = ZenithEmerald.copy(alpha = (baseAlpha * 2.2f).coerceIn(0.15f, 0.85f))
        // Lite Mode / Interaction Proxy: simplify grid subdivisions during live pan/zoom
        val maxSubdivisions = if (isInteracting && isLowRamMode) 16 else if (isInteracting || isLowRamMode) 28 else 64
        val cols = config.gridColumns.coerceIn(2, maxSubdivisions)
        val rows = config.gridRows.coerceIn(2, maxSubdivisions)

        when (config.activeGridType) {
            GridType.SQUARE -> {
                val stepX = abW / cols
                val stepY = abH / rows
                when (config.gridVisualStyle) {
                    com.zenith.studio.data.models.GridVisualStyle.DOTS -> {
                        for (c in 1 until cols) {
                            val x = c * stepX
                            val isCenterCol = (cols % 2 == 0 && c == cols / 2)
                            for (r in 1 until rows) {
                                val y = r * stepY
                                val isCenter = isCenterCol || (rows % 2 == 0 && r == rows / 2)
                                drawCircle(
                                    color = if (isCenter) accentGridColor else gridColor,
                                    radius = if (isCenter) 3.4f else 2.2f,
                                    center = Offset(x, y)
                                )
                            }
                        }
                    }
                    com.zenith.studio.data.models.GridVisualStyle.CROSSHAIRS -> {
                        val arm = 6f
                        for (c in 1 until cols) {
                            val x = c * stepX
                            val isCenterCol = (cols % 2 == 0 && c == cols / 2)
                            for (r in 1 until rows) {
                                val y = r * stepY
                                val isCenter = isCenterCol || (rows % 2 == 0 && r == rows / 2)
                                val col = if (isCenter) accentGridColor else gridColor
                                val sw = if (isCenter) 2.0f else 1.4f
                                drawLine(col, Offset(x - arm, y), Offset(x + arm, y), strokeWidth = sw)
                                drawLine(col, Offset(x, y - arm), Offset(x, y + arm), strokeWidth = sw)
                            }
                        }
                    }
                    com.zenith.studio.data.models.GridVisualStyle.LINES -> {
                        for (c in 1 until cols) {
                            val x = c * stepX
                            val isCenterCol = (cols % 2 == 0 && c == cols / 2)
                            drawLine(
                                color = if (isCenterCol) accentGridColor else gridColor,
                                start = Offset(x, 0f),
                                end = Offset(x, abH),
                                strokeWidth = if (isCenterCol) 2.2f else 1.4f
                            )
                        }
                        for (r in 1 until rows) {
                            val y = r * stepY
                            val isCenterRow = (rows % 2 == 0 && r == rows / 2)
                            drawLine(
                                color = if (isCenterRow) accentGridColor else gridColor,
                                start = Offset(0f, y),
                                end = Offset(abW, y),
                                strokeWidth = if (isCenterRow) 2.2f else 1.4f
                            )
                        }
                    }
                }
            }

            GridType.ISOMETRIC -> {
                // True 30° / 60° Isometric Lattice Formula bound to BOTH Columns and Rows:
                // - Column slider controls vertical rib spacing: dx = W / cols
                // - Row slider controls vertical diamond pitch: dy = H / rows
                // - Diagonal rays project at ±30° where slope m = ±tan(30°) = ±(1 / sqrt(3)) ≈ ±0.57735f,
                //   modulated by the ratio of (dy / dx) when columns and rows are independently adjusted.
                val dx = (abW / cols).coerceAtLeast(16f)
                val dy = (abH / rows).coerceAtLeast(16f)
                val tan30 = tan(Math.toRadians(30.0)).toFloat() // 0.57735026f
                // Effective isometric vertical rise across artboard width abW:
                // Combines 30° projection with user row density scaling (rows / 8f)
                val riseAcrossWidth = abW * tan30 * (rows / 8f).coerceIn(0.35f, 3.5f)

                // 1. Vertical 60°/90° structural columns controlled by gridColumns
                for (c in 0..cols) {
                    val x = c * dx
                    drawLine(
                        color = gridColor.copy(alpha = 0.20f),
                        start = Offset(x, 0f),
                        end = Offset(x, abH),
                        strokeWidth = if (c == cols / 2) 2.0f else 1.1f
                    )
                }

                // 2. +30° and -30° Isometric Diagonal Diamond Matrix controlled by gridRows & gridColumns
                val pitchY = min(dy, dx * tan30 * 2f).coerceAtLeast(14f)
                val startY = -riseAcrossWidth - pitchY
                val endY = abH + riseAcrossWidth + pitchY
                var y0 = startY
                var idx = 0
                while (y0 <= endY) {
                    val lineCol = if (idx % 4 == 0) accentGridColor else gridColor
                    val lineW = if (idx % 4 == 0) 2.0f else 1.3f
                    // +30° downward ray: y(x) = y0 + (x / W) * riseAcrossWidth
                    drawLine(
                        color = lineCol,
                        start = Offset(0f, y0),
                        end = Offset(abW, y0 + riseAcrossWidth),
                        strokeWidth = lineW
                    )
                    // -30° upward ray: y(x) = y0 - (x / W) * riseAcrossWidth
                    drawLine(
                        color = lineCol,
                        start = Offset(0f, y0),
                        end = Offset(abW, y0 - riseAcrossWidth),
                        strokeWidth = lineW
                    )
                    y0 += pitchY
                    idx++
                }
            }

            GridType.GOLDEN_RATIO -> {
                // 1. Primary Phi Grid Harmonic Section Lines:
                //    Phi = 1.618034 -> Primary splits at 1 - 1/Phi (0.381966) and 1/Phi (0.618034)
                val xPhi1 = abW * COMP_INV_PHI
                val xPhi2 = abW * INV_PHI
                val yPhi1 = abH * COMP_INV_PHI
                val yPhi2 = abH * INV_PHI

                listOf(xPhi1, abW * 0.5f, xPhi2).forEachIndexed { i, x ->
                    drawLine(
                        color = if (i == 1) gridColor else accentGridColor,
                        start = Offset(x, 0f),
                        end = Offset(x, abH),
                        strokeWidth = if (i == 1) 1.4f else 2.4f
                    )
                }
                listOf(yPhi1, abH * 0.5f, yPhi2).forEachIndexed { i, y ->
                    drawLine(
                        color = if (i == 1) gridColor else accentGridColor,
                        start = Offset(0f, y),
                        end = Offset(abW, y),
                        strokeWidth = if (i == 1) 1.4f else 2.4f
                    )
                }

                // 2. Secondary Harmonic Sub-Divisions bound to gridColumns & gridRows
                val subCols = (cols / 2).coerceIn(1, 12)
                val subRows = (rows / 2).coerceIn(1, 12)
                for (c in 1..subCols) {
                    val ratio = COMP_INV_PHI * (c.toFloat() / (subCols + 1))
                    drawLine(gridColor, Offset(abW * ratio, 0f), Offset(abW * ratio, abH), 1f)
                    drawLine(gridColor, Offset(abW * (1f - ratio), 0f), Offset(abW * (1f - ratio), abH), 1f)
                }
                for (r in 1..subRows) {
                    val ratio = COMP_INV_PHI * (r.toFloat() / (subRows + 1))
                    drawLine(gridColor, Offset(0f, abH * ratio), Offset(abW, abH * ratio), 1f)
                    drawLine(gridColor, Offset(0f, abH * (1f - ratio)), Offset(abW, abH * (1f - ratio)), 1f)
                }

                // 3. Recursive 8-Step Fibonacci Golden Spiral & Golden Chambers Overlay:
                //    Iteratively partitions the remaining rectangle by INV_PHI (0.618034)
                //    in a clockwise cycle (0=Left, 1=Top, 2=Right, 3=Bottom) and renders
                //    a 90° quarter-ellipse arc through each Golden Chamber.
                var rx = 0f
                var ry = 0f
                var rw = abW
                var rh = abH
                for (step in 0 until 8) {
                    when (step % 4) {
                        0 -> {
                            val splitW = rw * INV_PHI
                            drawLine(emeraldGridColor, Offset(rx + splitW, ry), Offset(rx + splitW, ry + rh), 1.8f)
                            drawArc(
                                color = emeraldGridColor,
                                startAngle = 180f,
                                sweepAngle = 90f,
                                useCenter = false,
                                topLeft = Offset(rx, ry),
                                size = Size(splitW * 2f, rh * 2f),
                                style = Stroke(width = 2.4f)
                            )
                            rx += splitW
                            rw -= splitW
                        }
                        1 -> {
                            val splitH = rh * INV_PHI
                            drawLine(emeraldGridColor, Offset(rx, ry + splitH), Offset(rx + rw, ry + splitH), 1.8f)
                            drawArc(
                                color = emeraldGridColor,
                                startAngle = 270f,
                                sweepAngle = 90f,
                                useCenter = false,
                                topLeft = Offset(rx - rw, ry),
                                size = Size(rw * 2f, splitH * 2f),
                                style = Stroke(width = 2.4f)
                            )
                            ry += splitH
                            rh -= splitH
                        }
                        2 -> {
                            val splitW = rw * INV_PHI
                            val remW = rw - splitW
                            drawLine(emeraldGridColor, Offset(rx + remW, ry), Offset(rx + remW, ry + rh), 1.8f)
                            drawArc(
                                color = emeraldGridColor,
                                startAngle = 0f,
                                sweepAngle = 90f,
                                useCenter = false,
                                topLeft = Offset(rx + remW - splitW, ry - rh),
                                size = Size(splitW * 2f, rh * 2f),
                                style = Stroke(width = 2.4f)
                            )
                            rw = remW
                        }
                        else -> {
                            val splitH = rh * INV_PHI
                            val remH = rh - splitH
                            drawLine(emeraldGridColor, Offset(rx, ry + remH), Offset(rx + rw, ry + remH), 1.8f)
                            drawArc(
                                color = emeraldGridColor,
                                startAngle = 90f,
                                sweepAngle = 90f,
                                useCenter = false,
                                topLeft = Offset(rx, ry + remH - splitH),
                                size = Size(rw * 2f, splitH * 2f),
                                style = Stroke(width = 2.4f)
                            )
                            rh = remH
                        }
                    }
                }
            }

            GridType.POLAR -> {
                // Polar Coordinate Grid Formula:
                // - Concentric rings (r_k = k * R_max / rows)
                // - Angular rays (theta_i = i * 360° / cols)
                val cx = abW * config.polarCenterX.coerceIn(0.1f, 0.9f)
                val cy = abH * config.polarCenterY.coerceIn(0.1f, 0.9f)
                val maxR = hypot(max(cx, abW - cx), max(cy, abH - cy))
                val rings = rows.coerceIn(2, 32)
                for (r in 1..rings) {
                    val radius = (maxR / rings) * r
                    drawCircle(
                        color = if (r % 2 == 0) accentGridColor else gridColor,
                        radius = radius,
                        center = Offset(cx, cy),
                        style = Stroke(width = if (r % 2 == 0) 1.8f else 1.2f)
                    )
                }
                val rays = cols.coerceIn(4, 36)
                for (i in 0 until rays) {
                    val ang = Math.toRadians((i * 360.0) / rays)
                    drawLine(
                        color = if (i % (rays / 4).coerceAtLeast(1) == 0) accentGridColor else gridColor,
                        start = Offset(cx, cy),
                        end = Offset(cx + cos(ang).toFloat() * maxR, cy + sin(ang).toFloat() * maxR),
                        strokeWidth = 1.4f
                    )
                }
            }
        }

        if (config.rulerEnabled) {
            drawEdgeRulersAndBleed(abW, abH)
        }
    }

    private fun DrawScope.drawEdgeRulersAndBleed(abW: Float, abH: Float) {
        val tickColor = Color(0xFF0F172A).copy(alpha = 0.65f)
        var tx = 0f
        while (tx <= abW) {
            val h = if (tx.toInt() % 100 == 0) 18f else 9f
            drawLine(tickColor, Offset(tx, 0f), Offset(tx, h), strokeWidth = 1.5f)
            tx += 25f
        }
        var ty = 0f
        while (ty <= abH) {
            val w = if (ty.toInt() % 100 == 0) 18f else 9f
            drawLine(tickColor, Offset(0f, ty), Offset(w, ty), strokeWidth = 1.5f)
            ty += 25f
        }
        val bleedMargin = min(abW, abH) * 0.05f
        if (bleedMargin >= 12f) {
            drawRect(
                color = CoralDanger.copy(alpha = 0.55f),
                topLeft = Offset(bleedMargin, bleedMargin),
                size = Size(abW - bleedMargin * 2f, abH - bleedMargin * 2f),
                style = Stroke(width = 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f))
            )
        }
    }

    fun DrawScope.drawStudioRulers(
        abW: Float,
        abH: Float,
        rulers: List<StudioRuler>,
        showRulerBadges: Boolean = false,
        activeDraggedRulerId: String? = null
    ) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
        for (ruler in rulers) {
            val col = if (ruler.isSymmetryEnabled) ZenithEmerald else ElectricCyan
            when (ruler.type) {
                RulerType.HORIZONTAL -> {
                    drawLine(col, Offset(0f, ruler.positionY), Offset(abW, ruler.positionY), strokeWidth = 2.6f, pathEffect = dash)
                }
                RulerType.VERTICAL -> {
                    drawLine(col, Offset(ruler.positionX, 0f), Offset(ruler.positionX, abH), strokeWidth = 2.6f, pathEffect = dash)
                }
                RulerType.DIAGONAL -> {
                    val rad = Math.toRadians(ruler.angleDegrees.toDouble())
                    val dx = cos(rad).toFloat() * 2000f
                    val dy = sin(rad).toFloat() * 2000f
                    drawLine(
                        col,
                        Offset(ruler.positionX - dx, ruler.positionY - dy),
                        Offset(ruler.positionX + dx, ruler.positionY + dy),
                        strokeWidth = 2.6f,
                        pathEffect = dash
                    )
                }
                RulerType.CIRCULAR -> {
                    for (mult in listOf(0.5f, 1f, 1.5f)) {
                        drawCircle(
                            col.copy(alpha = 0.7f),
                            radius = ruler.radiusX * mult,
                            center = Offset(ruler.positionX, ruler.positionY),
                            style = Stroke(width = 2.2f, pathEffect = dash)
                        )
                    }
                }
                RulerType.RADIAL -> {
                    val count = ruler.rayCount.coerceIn(6, 36)
                    for (i in 0 until count) {
                        val a = Math.toRadians((i * 360.0) / count)
                        drawLine(
                            col.copy(alpha = 0.65f),
                            Offset(ruler.positionX, ruler.positionY),
                            Offset(ruler.positionX + cos(a).toFloat() * 1800f, ruler.positionY + sin(a).toFloat() * 1800f),
                            strokeWidth = 1.6f
                        )
                    }
                }
                RulerType.PERSPECTIVE_1PT -> {
                    drawLine(AmberHandleGold, Offset(0f, ruler.horizonY), Offset(abW, ruler.horizonY), strokeWidth = 2.2f)
                    for (i in 0 until 16) {
                        val a = Math.toRadians((i * 360.0) / 16.0)
                        drawLine(
                            col.copy(alpha = 0.55f),
                            Offset(ruler.vp1X, ruler.vp1Y),
                            Offset(ruler.vp1X + cos(a).toFloat() * 2000f, ruler.vp1Y + sin(a).toFloat() * 2000f),
                            strokeWidth = 1.4f
                        )
                    }
                    drawCircle(AmberHandleGold, radius = 10f, center = Offset(ruler.vp1X, ruler.vp1Y))
                }
                RulerType.PERSPECTIVE_2PT -> {
                    drawLine(AmberHandleGold, Offset(0f, ruler.horizonY), Offset(abW, ruler.horizonY), strokeWidth = 2.2f)
                    for (step in -6..6) {
                        val targetY = ruler.horizonY + step * 140f
                        drawLine(col.copy(alpha = 0.5f), Offset(ruler.vp1X, ruler.vp1Y), Offset(abW, targetY), strokeWidth = 1.3f)
                        drawLine(ZenithEmerald.copy(alpha = 0.5f), Offset(ruler.vp2X, ruler.vp2Y), Offset(0f, targetY), strokeWidth = 1.3f)
                    }
                    drawCircle(AmberHandleGold, radius = 10f, center = Offset(ruler.vp1X, ruler.vp1Y))
                    drawCircle(ZenithEmerald, radius = 10f, center = Offset(ruler.vp2X, ruler.vp2Y))
                }
                RulerType.PERSPECTIVE_3PT -> {
                    drawLine(AmberHandleGold, Offset(0f, ruler.horizonY), Offset(abW, ruler.horizonY), strokeWidth = 2.2f)
                    for (step in -4..4) {
                        val targetY = ruler.horizonY + step * 160f
                        drawLine(col.copy(alpha = 0.45f), Offset(ruler.vp1X, ruler.vp1Y), Offset(abW, targetY), strokeWidth = 1.2f)
                        drawLine(ZenithEmerald.copy(alpha = 0.45f), Offset(ruler.vp2X, ruler.vp2Y), Offset(0f, targetY), strokeWidth = 1.2f)
                        val targetX = abW / 2f + step * 160f
                        drawLine(CoralDanger.copy(alpha = 0.45f), Offset(ruler.vp3X, ruler.vp3Y), Offset(targetX, 0f), strokeWidth = 1.2f)
                    }
                }
                RulerType.FISHEYE -> {
                    val r = ruler.radiusX.coerceAtLeast(120f)
                    drawCircle(col, radius = r, center = Offset(ruler.positionX, ruler.positionY), style = Stroke(width = 2.4f))
                    for (scale in listOf(0.35f, 0.7f)) {
                        withTransform({ scale(scaleX = 1f, scaleY = scale, pivot = Offset(ruler.positionX, ruler.positionY)) }) {
                            drawCircle(
                                col.copy(alpha = 0.55f),
                                radius = r,
                                center = Offset(ruler.positionX, ruler.positionY),
                                style = Stroke(width = 1.6f, pathEffect = dash)
                            )
                        }
                        withTransform({ scale(scaleX = scale, scaleY = 1f, pivot = Offset(ruler.positionX, ruler.positionY)) }) {
                            drawCircle(
                                col.copy(alpha = 0.55f),
                                radius = r,
                                center = Offset(ruler.positionX, ruler.positionY),
                                style = Stroke(width = 1.6f, pathEffect = dash)
                            )
                        }
                    }
                }
            }
        }
        with(com.zenithstudio.guidelines.RulerGuidelineOverlayView) {
            drawGuidelineCoordinateBadges(
                abW = abW,
                abH = abH,
                rulers = rulers,
                showAllBadges = showRulerBadges,
                activeDraggedRulerId = activeDraggedRulerId
            )
        }
    }
}
