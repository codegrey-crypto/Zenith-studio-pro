package com.zenithstudio.guidelines

import androidx.compose.ui.geometry.Offset
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.RulerType
import com.zenith.studio.data.models.StudioRuler
import com.zenith.studio.domain.geometry.MatrixMath
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Core State & Magnetic Snap Calculation Engine for Ruler Guidelines (`<350 LOC`).
 * - Spawns Horizontal, Vertical, and Angled guidelines.
 * - Evaluates 8px–12px magnetic snapping against active guidelines when moving any
 *   vector shape, text layer, or image cutout on canvas.
 * - Emits brief toast notification ("Snapped to Guideline") on new snap engagement.
 */
object RulerGuidelineManager {

    const val DEFAULT_SNAP_THRESHOLD_PX = 10f
    private const val SNAP_TOAST_COOLDOWN_MS = 1400L

    @Volatile
    private var lastSnapToastTimestampMs: Long = 0L

    @Volatile
    private var lastSnappedGuideId: String? = null

    fun createHorizontalGuide(artboardWidth: Int, artboardHeight: Int, existingCount: Int): StudioRuler {
        val offsetStep = ((existingCount * 85f) % (artboardHeight * 0.6f).coerceAtLeast(100f))
        val yPos = ((artboardHeight * 0.35f) + offsetStep).coerceIn(40f, (artboardHeight - 40f).coerceAtLeast(40f))
        return StudioRuler(
            id = "guide_h_${UUID.randomUUID().toString().take(5)}",
            type = RulerType.HORIZONTAL,
            positionX = artboardWidth / 2f,
            positionY = yPos,
            angleDegrees = 0f,
            isLocked = false,
            colorArgb = 0xFF00E5FF
        )
    }

    fun createVerticalGuide(artboardWidth: Int, artboardHeight: Int, existingCount: Int): StudioRuler {
        val offsetStep = ((existingCount * 85f) % (artboardWidth * 0.6f).coerceAtLeast(100f))
        val xPos = ((artboardWidth * 0.35f) + offsetStep).coerceIn(40f, (artboardWidth - 40f).coerceAtLeast(40f))
        return StudioRuler(
            id = "guide_v_${UUID.randomUUID().toString().take(5)}",
            type = RulerType.VERTICAL,
            positionX = xPos,
            positionY = artboardHeight / 2f,
            angleDegrees = 90f,
            isLocked = false,
            colorArgb = 0xFF10B981
        )
    }

    fun areAllGuidesLocked(rulers: List<StudioRuler>): Boolean {
        return rulers.isNotEmpty() && rulers.all { it.isLocked }
    }

    fun setAllGuidesLocked(rulers: List<StudioRuler>, locked: Boolean): List<StudioRuler> {
        return rulers.map { it.copy(isLocked = locked) }
    }

    fun updateGuidePosition(
        ruler: StudioRuler,
        newPositionPx: Float,
        artboardWidth: Int,
        artboardHeight: Int
    ): StudioRuler {
        if (ruler.isLocked) return ruler
        return when (ruler.type) {
            RulerType.VERTICAL -> ruler.copy(
                positionX = newPositionPx.coerceIn(0f, artboardWidth.toFloat())
            )
            else -> ruler.copy(
                positionY = newPositionPx.coerceIn(0f, artboardHeight.toFloat()),
                horizonY = newPositionPx.coerceIn(0f, artboardHeight.toFloat())
            )
        }
    }

    fun updateGuideAngle(
        ruler: StudioRuler,
        newAngleDegrees: Float
    ): StudioRuler {
        if (ruler.isLocked) return ruler
        val normalized = ((newAngleDegrees % 360f) + 360f) % 360f
        val nextType = when {
            abs(normalized - 0f) < 0.5f || abs(normalized - 180f) < 0.5f || abs(normalized - 360f) < 0.5f ->
                if (ruler.type == RulerType.DIAGONAL) RulerType.HORIZONTAL else ruler.type
            abs(normalized - 90f) < 0.5f || abs(normalized - 270f) < 0.5f ->
                if (ruler.type == RulerType.DIAGONAL) RulerType.VERTICAL else ruler.type
            ruler.type == RulerType.HORIZONTAL || ruler.type == RulerType.VERTICAL ->
                RulerType.DIAGONAL
            else -> ruler.type
        }
        return ruler.copy(
            type = nextType,
            angleDegrees = normalized
        )
    }

    private data class CandidateLineX(
        val x: Float,
        val minY: Float,
        val maxY: Float,
        val isArtboardBound: Boolean
    )

    private data class CandidateLineY(
        val y: Float,
        val minX: Float,
        val maxX: Float,
        val isArtboardBound: Boolean
    )

    /**
     * Zero-allocation SoA snapping pass writing directly into [outResult].
     * Uses thread-local preallocated primitive arrays in [com.zenith.studio.engine.EngineScratchPools]
     * so 60–120Hz `ACTION_MOVE` drags allocate zero heap objects.
     */
    fun computeRelativeObjectSnapInto(
        rawPosX: Float,
        rawPosY: Float,
        layerWidth: Float,
        layerHeight: Float,
        movingLayerId: String?,
        otherLayers: List<com.zenith.studio.data.models.LayerModel>,
        artboardWidth: Int,
        artboardHeight: Int,
        inverseZoomScale: Float = 1f,
        outResult: com.zenith.studio.engine.EngineScratchPools.MutableSnapResult =
            com.zenith.studio.engine.EngineScratchPools.current().snapResult
    ): com.zenith.studio.engine.EngineScratchPools.MutableSnapResult {
        val scratch = com.zenith.studio.engine.EngineScratchPools.current()
        val threshold = (6f * inverseZoomScale.coerceAtLeast(0.1f)).coerceIn(2f, 24f)
        val abW = artboardWidth.toFloat().coerceAtLeast(1f)
        val abH = artboardHeight.toFloat().coerceAtLeast(1f)

        val maxRequired = otherLayers.size * 3 + 3
        scratch.ensureSnapCandidateCapacity(maxRequired)

        val candX = scratch.candX
        val candXMinY = scratch.candXMinY
        val candXMaxY = scratch.candXMaxY
        val candXIsBound = scratch.candXIsBound

        val candY = scratch.candY
        val candYMinX = scratch.candYMinX
        val candYMaxX = scratch.candYMaxX
        val candYIsBound = scratch.candYIsBound

        var xCount = 0
        var yCount = 0

        // Artboard bounds { 0, W/2, W } and { 0, H/2, H }
        candX[0] = 0f; candXMinY[0] = 0f; candXMaxY[0] = abH; candXIsBound[0] = true
        candX[1] = abW * 0.5f; candXMinY[1] = 0f; candXMaxY[1] = abH; candXIsBound[1] = true
        candX[2] = abW; candXMinY[2] = 0f; candXMaxY[2] = abH; candXIsBound[2] = true
        xCount = 3

        candY[0] = 0f; candYMinX[0] = 0f; candYMaxX[0] = abW; candYIsBound[0] = true
        candY[1] = abH * 0.5f; candYMinX[1] = 0f; candYMaxX[1] = abW; candYIsBound[1] = true
        candY[2] = abH; candYMinX[2] = 0f; candYMaxX[2] = abW; candYIsBound[2] = true
        yCount = 3

        // Other visible, unlocked layers on the active artboard (index loop avoids iterator allocation)
        for (i in 0 until otherLayers.size) {
            val layer = otherLayers[i]
            if (!layer.visible || layer.locked || layer.id == movingLayerId) continue
            val t = layer.transform
            val left = t.posX
            val right = t.posX + t.width
            val centerX = t.posX + t.width * 0.5f
            val top = t.posY
            val bottom = t.posY + t.height
            val centerY = t.posY + t.height * 0.5f

            candX[xCount] = left; candXMinY[xCount] = top; candXMaxY[xCount] = bottom; candXIsBound[xCount] = false; xCount++
            candX[xCount] = centerX; candXMinY[xCount] = top; candXMaxY[xCount] = bottom; candXIsBound[xCount] = false; xCount++
            candX[xCount] = right; candXMinY[xCount] = top; candXMaxY[xCount] = bottom; candXIsBound[xCount] = false; xCount++

            candY[yCount] = top; candYMinX[yCount] = left; candYMaxX[yCount] = right; candYIsBound[yCount] = false; yCount++
            candY[yCount] = centerY; candYMinX[yCount] = left; candYMaxX[yCount] = right; candYIsBound[yCount] = false; yCount++
            candY[yCount] = bottom; candYMinX[yCount] = left; candYMaxX[yCount] = right; candYIsBound[yCount] = false; yCount++
        }

        val anchorsX = scratch.anchorsX
        anchorsX[0] = 0f; anchorsX[1] = layerWidth * 0.5f; anchorsX[2] = layerWidth
        val anchorsY = scratch.anchorsY
        anchorsY[0] = 0f; anchorsY[1] = layerHeight * 0.5f; anchorsY[2] = layerHeight

        var bestPosX = rawPosX
        var bestPosY = rawPosY
        var minDx = threshold + 0.001f
        var minDy = threshold + 0.001f
        var matchedXIdx = -1
        var matchedYIdx = -1

        for (i in 0 until xCount) {
            val cx = candX[i]
            for (a in 0 until 3) {
                val anchor = anchorsX[a]
                val dist = abs((rawPosX + anchor) - cx)
                if (dist <= threshold && dist < minDx) {
                    minDx = dist
                    bestPosX = cx - anchor
                    matchedXIdx = i
                }
            }
        }

        for (i in 0 until yCount) {
            val cy = candY[i]
            for (a in 0 until 3) {
                val anchor = anchorsY[a]
                val dist = abs((rawPosY + anchor) - cy)
                if (dist <= threshold && dist < minDy) {
                    minDy = dist
                    bestPosY = cy - anchor
                    matchedYIdx = i
                }
            }
        }

        outResult.reset(bestPosX, bestPosY)
        val snappedTop = bestPosY
        val snappedBottom = bestPosY + layerHeight
        val snappedLeft = bestPosX
        val snappedRight = bestPosX + layerWidth

        if (matchedXIdx >= 0) {
            outResult.didSnapX = true
            outResult.hasVerticalGuide = true
            outResult.verticalPos = candX[matchedXIdx]
            outResult.verticalStart = if (candXIsBound[matchedXIdx]) 0f else minOf(snappedTop, candXMinY[matchedXIdx])
            outResult.verticalEnd = if (candXIsBound[matchedXIdx]) abH else maxOf(snappedBottom, candXMaxY[matchedXIdx])
        }

        if (matchedYIdx >= 0) {
            outResult.didSnapY = true
            outResult.hasHorizontalGuide = true
            outResult.horizontalPos = candY[matchedYIdx]
            outResult.horizontalStart = if (candYIsBound[matchedYIdx]) 0f else minOf(snappedLeft, candYMinX[matchedYIdx])
            outResult.horizontalEnd = if (candYIsBound[matchedYIdx]) abW else maxOf(snappedRight, candYMaxX[matchedYIdx])
        }

        return outResult
    }

    /**
     * Evaluates relative object-to-object and artboard bounding-box snapping within a 6px screen-space threshold
     * (`6f * inverseZoomScale`) against all other visible, unlocked layers on the active artboard plus artboard bounds.
     * Emits crisp 1px solid alignment guide lines (`SnapGuideLine`) with zero text labels.
     */
    fun computeRelativeObjectSnap(
        rawPosX: Float,
        rawPosY: Float,
        layerWidth: Float,
        layerHeight: Float,
        movingLayerId: String?,
        otherLayers: List<com.zenith.studio.data.models.LayerModel>,
        artboardWidth: Int,
        artboardHeight: Int,
        inverseZoomScale: Float = 1f
    ): Pair<Offset, List<com.zenith.studio.presentation.workspace.SnapGuideLine>> {
        val snap = computeRelativeObjectSnapInto(
            rawPosX = rawPosX,
            rawPosY = rawPosY,
            layerWidth = layerWidth,
            layerHeight = layerHeight,
            movingLayerId = movingLayerId,
            otherLayers = otherLayers,
            artboardWidth = artboardWidth,
            artboardHeight = artboardHeight,
            inverseZoomScale = inverseZoomScale
        )
        val guides = if (!snap.hasVerticalGuide && !snap.hasHorizontalGuide) {
            emptyList()
        } else {
            ArrayList<com.zenith.studio.presentation.workspace.SnapGuideLine>(2).apply {
                if (snap.hasVerticalGuide) {
                    add(
                        com.zenith.studio.presentation.workspace.SnapGuideLine(
                            isVertical = true,
                            position = snap.verticalPos,
                            start = snap.verticalStart,
                            end = snap.verticalEnd
                        )
                    )
                }
                if (snap.hasHorizontalGuide) {
                    add(
                        com.zenith.studio.presentation.workspace.SnapGuideLine(
                            isVertical = false,
                            position = snap.horizontalPos,
                            start = snap.horizontalStart,
                            end = snap.horizontalEnd
                        )
                    )
                }
            }
        }
        return Offset(snap.snappedX, snap.snappedY) to guides
    }

    /**
     * Evaluates magnetic snapping against active [StudioRuler] guidelines, relative object bounding boxes,
     * and the artboard grid.
     */
    fun snapLayerBoundsToGuidelinesAndGrid(
        rawPosX: Float,
        rawPosY: Float,
        layerWidth: Float,
        layerHeight: Float,
        artboardWidth: Int,
        artboardHeight: Int,
        config: CanvasConfig,
        rulers: List<StudioRuler>,
        movingLayerId: String? = null,
        otherLayers: List<com.zenith.studio.data.models.LayerModel> = emptyList(),
        inverseZoomScale: Float = 1f
    ): GuidelineSnapResult {
        if (!config.snappingEnabled) {
            lastSnappedGuideId = null
            return GuidelineSnapResult(Offset(rawPosX, rawPosY), didSnapToGuideline = false)
        }

        val scratch = com.zenith.studio.engine.EngineScratchPools.current()
        val threshold = config.magneticSnapThresholdPx.coerceIn(2f, 20f)
        var bestX = rawPosX
        var bestY = rawPosY
        var minDx = threshold + 0.01f
        var minDy = threshold + 0.01f
        var snappedGuideId: String? = null

        // Reuse preallocated 3-slot anchor buffers (zero floatArrayOf allocations per frame)
        val xAnchors = scratch.anchorsX
        xAnchors[0] = 0f; xAnchors[1] = layerWidth * 0.5f; xAnchors[2] = layerWidth
        val yAnchors = scratch.anchorsY
        yAnchors[0] = 0f; yAnchors[1] = layerHeight * 0.5f; yAnchors[2] = layerHeight

        for (rIdx in 0 until rulers.size) {
            val ruler = rulers[rIdx]
            when (ruler.type) {
                RulerType.HORIZONTAL,
                RulerType.PERSPECTIVE_1PT,
                RulerType.PERSPECTIVE_2PT,
                RulerType.PERSPECTIVE_3PT -> {
                    val guideY = if (ruler.type == RulerType.HORIZONTAL) ruler.positionY else ruler.horizonY
                    for (a in 0 until 3) {
                        val anchorY = yAnchors[a]
                        val dist = abs((rawPosY + anchorY) - guideY)
                        if (dist <= threshold && dist < minDy) {
                            minDy = dist
                            bestY = guideY - anchorY
                            snappedGuideId = ruler.id
                        }
                    }
                }
                RulerType.VERTICAL -> {
                    val guideX = ruler.positionX
                    for (a in 0 until 3) {
                        val anchorX = xAnchors[a]
                        val dist = abs((rawPosX + anchorX) - guideX)
                        if (dist <= threshold && dist < minDx) {
                            minDx = dist
                            bestX = guideX - anchorX
                            snappedGuideId = ruler.id
                        }
                    }
                }
                RulerType.DIAGONAL,
                RulerType.CIRCULAR,
                RulerType.RADIAL,
                RulerType.FISHEYE -> {
                    // Snap layer center to diagonal line or radial origin within threshold
                    val centerX = rawPosX + layerWidth * 0.5f
                    val centerY = rawPosY + layerHeight * 0.5f
                    if (ruler.type == RulerType.DIAGONAL) {
                        val rad = Math.toRadians(ruler.angleDegrees.toDouble())
                        val nx = -sin(rad).toFloat()
                        val ny = cos(rad).toFloat()
                        val signedDist = (centerX - ruler.positionX) * nx + (centerY - ruler.positionY) * ny
                        if (abs(signedDist) <= threshold) {
                            bestX = rawPosX - signedDist * nx
                            bestY = rawPosY - signedDist * ny
                            snappedGuideId = ruler.id
                        }
                    } else {
                        val dx = abs(centerX - ruler.positionX)
                        val dy = abs(centerY - ruler.positionY)
                        if (dx <= threshold && dx < minDx) {
                            minDx = dx
                            bestX = ruler.positionX - layerWidth * 0.5f
                            snappedGuideId = ruler.id
                        }
                        if (dy <= threshold && dy < minDy) {
                            minDy = dy
                            bestY = ruler.positionY - layerHeight * 0.5f
                            snappedGuideId = ruler.id
                        }
                    }
                }
            }
        }

        if (snappedGuideId != null) {
            val now = System.currentTimeMillis()
            val shouldEmitToast = (snappedGuideId != lastSnappedGuideId) ||
                (now - lastSnapToastTimestampMs > SNAP_TOAST_COOLDOWN_MS)
            lastSnappedGuideId = snappedGuideId
            if (shouldEmitToast) {
                lastSnapToastTimestampMs = now
            }
            return GuidelineSnapResult(
                snappedPosition = Offset(bestX, bestY),
                didSnapToGuideline = true,
                snappedGuideId = snappedGuideId,
                snapNotificationMessage = if (shouldEmitToast) "Snapped to Guideline" else null
            )
        }

        lastSnappedGuideId = null

        // Evaluate Relative Object-to-Object & Artboard Bounding-Box Snapping (Module 7)
        val (objSnappedPos, objSnapGuides) = computeRelativeObjectSnap(
            rawPosX = rawPosX,
            rawPosY = rawPosY,
            layerWidth = layerWidth,
            layerHeight = layerHeight,
            movingLayerId = movingLayerId,
            otherLayers = otherLayers,
            artboardWidth = artboardWidth,
            artboardHeight = artboardHeight,
            inverseZoomScale = inverseZoomScale
        )
        if (objSnapGuides.isNotEmpty()) {
            return GuidelineSnapResult(
                snappedPosition = objSnappedPos,
                didSnapToGuideline = false,
                activeSnapGuides = objSnapGuides
            )
        }

        // Fallback to standard 4-system grid snapping if grid/ruler ticks are enabled
        val gridSnapped = MatrixMath.snapLayerBoundsToGrid(
            rawPosX = rawPosX,
            rawPosY = rawPosY,
            layerWidth = layerWidth,
            layerHeight = layerHeight,
            artboardWidth = artboardWidth,
            artboardHeight = artboardHeight,
            config = config
        )
        return GuidelineSnapResult(
            snappedPosition = gridSnapped,
            didSnapToGuideline = false
        )
    }
}
