package com.zenith.studio.domain.geometry

import androidx.compose.ui.geometry.Offset
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.GridType
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.data.models.ViewportTransform
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object MatrixMath {

    // Golden Ratio constant for magnetic snapping to Phi harmonic lines
    private const val INV_PHI = 0.61803398875f
    private const val COMP_INV_PHI = 1f - INV_PHI // 0.38196601125f

    fun screenToArtboard(
        screenPt: Offset,
        canvasCenter: Offset,
        artboardWidth: Int,
        artboardHeight: Int,
        baseScale: Float,
        viewport: ViewportTransform
    ): Offset {
        val totalScale = (baseScale * viewport.zoom).coerceAtLeast(0.05f)
        val dx = screenPt.x - canvasCenter.x - viewport.panX
        val dy = screenPt.y - canvasCenter.y - viewport.panY
        val rad = Math.toRadians(-viewport.rotation.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val rx = (dx * cosA - dy * sinA) / totalScale
        val ry = (dx * sinA + dy * cosA) / totalScale
        return Offset(
            x = rx + artboardWidth / 2f,
            y = ry + artboardHeight / 2f
        )
    }

    fun artboardToScreen(
        artboardPt: Offset,
        canvasCenter: Offset,
        artboardWidth: Int,
        artboardHeight: Int,
        baseScale: Float,
        viewport: ViewportTransform
    ): Offset {
        val totalScale = (baseScale * viewport.zoom).coerceAtLeast(0.05f)
        val localX = (artboardPt.x - artboardWidth / 2f) * totalScale
        val localY = (artboardPt.y - artboardHeight / 2f) * totalScale
        val rad = Math.toRadians(viewport.rotation.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val rx = localX * cosA - localY * sinA
        val ry = localX * sinA + localY * cosA
        return Offset(
            x = canvasCenter.x + viewport.panX + rx,
            y = canvasCenter.y + viewport.panY + ry
        )
    }

    fun rotatePointAround(pt: Offset, center: Offset, degrees: Float): Offset {
        if (degrees == 0f) return pt
        val rad = Math.toRadians(degrees.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val dx = pt.x - center.x
        val dy = pt.y - center.y
        return Offset(
            x = center.x + dx * cosA - dy * sinA,
            y = center.y + dx * sinA + dy * cosA
        )
    }

    /**
     * Calibrated Magnetic Snapping Engine (Radius: 8px - 12px):
     * Evaluates a shape's 3 horizontal anchor lines (Left, CenterX, Right) and
     * 3 vertical anchor lines (Top, CenterY, Bottom) against active 4-System Grid
     * intersections and artboard centerlines.
     *
     * Using absolute un-snapped gesture coordinates prevents frame-to-frame sticky lock/jitter.
     */
    // Thread-local scratch buffers to eliminate per-frame heap allocations during pointermove snapping
    private val scratchXBuf = ThreadLocal.withInitial { FloatArray(96) }
    private val scratchYBuf = ThreadLocal.withInitial { FloatArray(96) }

    fun snapLayerBoundsToGrid(
        rawPosX: Float,
        rawPosY: Float,
        layerWidth: Float,
        layerHeight: Float,
        artboardWidth: Int,
        artboardHeight: Int,
        config: CanvasConfig
    ): Offset {
        if (!config.snappingEnabled) {
            return Offset(rawPosX, rawPosY)
        }
        val threshold = config.magneticSnapThresholdPx.coerceIn(2f, 20f)
        val abW = artboardWidth.toFloat().coerceAtLeast(1f)
        val abH = artboardHeight.toFloat().coerceAtLeast(1f)

        val xCandidates = scratchXBuf.get()!!
        val xCount = if (config.gridEnabled || config.rulerEnabled) {
            fillAxisSnapCandidates(xCandidates, abW, config.gridColumns.coerceIn(1, 64), config.activeGridType, config.polarCenterX)
        } else {
            xCandidates[0] = 0f; xCandidates[1] = abW * 0.5f; xCandidates[2] = abW
            3
        }
        val yCandidates = scratchYBuf.get()!!
        val yCount = if (config.gridEnabled || config.rulerEnabled) {
            fillAxisSnapCandidates(yCandidates, abH, config.gridRows.coerceIn(1, 64), config.activeGridType, config.polarCenterY)
        } else {
            yCandidates[0] = 0f; yCandidates[1] = abH * 0.5f; yCandidates[2] = abH
            3
        }

        val halfW = layerWidth * 0.5f
        val halfH = layerHeight * 0.5f

        var bestPosX = rawPosX
        var minDx = threshold + 0.01f
        for (anchorIdx in 0..2) {
            val anchorOffset = when (anchorIdx) {
                0 -> 0f
                1 -> halfW
                else -> layerWidth
            }
            val featureX = rawPosX + anchorOffset
            for (i in 0 until xCount) {
                val candX = xCandidates[i]
                val dist = abs(featureX - candX)
                if (dist <= threshold && dist < minDx) {
                    minDx = dist
                    bestPosX = candX - anchorOffset
                }
            }
        }

        var bestPosY = rawPosY
        var minDy = threshold + 0.01f
        for (anchorIdx in 0..2) {
            val anchorOffset = when (anchorIdx) {
                0 -> 0f
                1 -> halfH
                else -> layerHeight
            }
            val featureY = rawPosY + anchorOffset
            for (i in 0 until yCount) {
                val candY = yCandidates[i]
                val dist = abs(featureY - candY)
                if (dist <= threshold && dist < minDy) {
                    minDy = dist
                    bestPosY = candY - anchorOffset
                }
            }
        }

        return Offset(bestPosX, bestPosY)
    }

    private fun fillAxisSnapCandidates(
        out: FloatArray,
        artboardExtent: Float,
        divisions: Int,
        gridType: GridType,
        polarCenterNorm: Float
    ): Int {
        var count = 0
        fun add(v: Float) {
            if (count < out.size) out[count++] = v
        }
        add(0f)
        add(artboardExtent * 0.5f)
        add(artboardExtent)

        when (gridType) {
            GridType.SQUARE, GridType.ISOMETRIC -> {
                val step = artboardExtent / divisions.toFloat()
                for (i in 1 until divisions) {
                    add(i * step)
                }
            }
            GridType.GOLDEN_RATIO -> {
                add(artboardExtent * COMP_INV_PHI)
                add(artboardExtent * INV_PHI)
                val subDivs = (divisions / 2).coerceIn(1, 12)
                for (i in 1..subDivs) {
                    val r = COMP_INV_PHI * (i.toFloat() / (subDivs + 1))
                    add(artboardExtent * r)
                    add(artboardExtent * (1f - r))
                }
            }
            GridType.POLAR -> {
                val center = artboardExtent * polarCenterNorm.coerceIn(0.1f, 0.9f)
                add(center)
                val step = artboardExtent / divisions.toFloat()
                for (i in 1 until divisions) {
                    add(i * step)
                }
            }
        }
        return count
    }

    fun snapCoordinate(
        value: Float,
        artboardSize: Int,
        gridDivisions: Int,
        snapThreshold: Float = 10f
    ): Float {
        if (gridDivisions <= 0) return value
        val threshold = snapThreshold.coerceIn(8f, 12f)
        val step = artboardSize.toFloat() / gridDivisions.toFloat()
        val nearestGrid = (value / step).roundToInt() * step
        if (abs(value - nearestGrid) <= threshold) {
            return nearestGrid
        }
        val center = artboardSize / 2f
        if (abs(value - center) <= threshold) {
            return center
        }
        return value
    }

    /**
     * 9-Point Quick Alignment Matrix:
     * row 0 = Top, row 1 = Middle, row 2 = Bottom
     * col 0 = Left, col 1 = Center, col 2 = Right
     */
    fun alignTransformInArtboard(
        transform: TransformState,
        row: Int,
        col: Int,
        artboardWidth: Int,
        artboardHeight: Int,
        margin: Float = 24f
    ): TransformState {
        val newX = when (col) {
            -1 -> transform.posX
            0 -> margin
            1 -> (artboardWidth - transform.width) / 2f
            else -> artboardWidth - transform.width - margin
        }
        val newY = when (row) {
            -1 -> transform.posY
            0 -> margin
            1 -> (artboardHeight - transform.height) / 2f
            else -> artboardHeight - transform.height - margin
        }
        return transform.copy(posX = newX, posY = newY)
    }

    fun toOffset(vec: Vec2): Offset = Offset(vec.x, vec.y)
    fun toVec2(offset: Offset): Vec2 = Vec2(offset.x, offset.y)
}
