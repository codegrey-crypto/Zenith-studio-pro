package com.zenith.studio.domain.geometry

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.RulerType
import com.zenith.studio.data.models.StudioRuler
import com.zenith.studio.data.models.WarpTarget
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Immutable
sealed interface HitTestTarget {
    data object None : HitTestTarget
    data class GradientHandle(
        val stopIndex: Int,
        val isStart: Boolean,
        val isEnd: Boolean,
        val borderShadowItemId: String? = null,
        val borderShadowChannel: String = "STROKE"
    ) : HitTestTarget
    data class PerspectiveCorner(val cornerIndex: Int, val target: WarpTarget) : HitTestTarget
    data class PerspectiveEdgeMidpoint(val edgeIndex: Int, val target: WarpTarget) : HitTestTarget
    data class MeshIntersection(val col: Int, val row: Int, val target: WarpTarget) : HitTestTarget
    data class MeshPanHandle(val target: WarpTarget) : HitTestTarget
    data class BezierNodeHandle(
        val nodeIndex: Int,
        val isControlOut: Boolean = false,
        val isControlIn: Boolean = false
    ) : HitTestTarget
    data class PathBlurHandle(
        val fxId: String,
        val handleIndex: Int, // 0..N-1 curve points
        val isMidpointInsert: Boolean = false,
        val insertAfterIndex: Int = 0
    ) : HitTestTarget
    data class PathBlurFreehandDraw(val fxId: String) : HitTestTarget
    data class ResizeHandle(val handleIndex: Int) : HitTestTarget
    data object RotationKnob : HitTestTarget
    data class RulerGuide(val rulerId: String) : HitTestTarget
    data class ThreeDCageGizmoHandle(val handleIndex: Int) : HitTestTarget
    data class LayerBody(val layerId: String) : HitTestTarget
}

data class ActiveCanvasGradientGizmoState(
    val pattern: com.zenith.studio.data.models.GradientPattern,
    val stops: List<com.zenith.studio.data.models.GradientStop>,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val selectedStopIndex: Int,
    val borderShadowItemId: String? = null,
    val borderShadowChannel: String = "STROKE"
)

data class ActivePathBlurGizmoState(
    val fxId: String,
    val pointsNorm: List<Pair<Float, Float>>, // 2..16 curve points in normalized layer coords (-5.0 .. +6.0, freely outside shape)
    val curvatureBias: Float = 0f,
    val selectedPointIndex: Int = 0,
    val isDrawPathMode: Boolean = false
)

object HitTestUtils {

    fun resolveActivePathBlurGizmo(layer: LayerModel?): ActivePathBlurGizmoState? {
        if (layer == null || layer.locked || !layer.visible) return null
        val fx = layer.fxStack.firstOrNull { it.enabled && it.typeId == "blur_path" } ?: return null
        val pts = com.zenith.studio.effects.packs.BlurAndLightEffectsPack.extractPathBlurPointsNorm(fx)
        val selIdx = fx.getIntParam("selected_pt", 0).coerceIn(0, (pts.size - 1).coerceAtLeast(0))
        return ActivePathBlurGizmoState(
            fxId = fx.id,
            pointsNorm = pts,
            curvatureBias = (fx.getParam("curvature", 0f) / 100f).coerceIn(-1f, 1f),
            selectedPointIndex = selIdx,
            isDrawPathMode = fx.getIntParam("draw_mode", 0) == 1
        )
    }

    fun getPathBlurHandlePoints(
        layer: LayerModel,
        gizmo: ActivePathBlurGizmoState? = null
    ): List<Offset> {
        val t = layer.transform
        val resolved = gizmo ?: resolveActivePathBlurGizmo(layer) ?: return emptyList()
        return resolved.pointsNorm.map { (nx, ny) ->
            Offset(t.posX + t.width * nx, t.posY + t.height * ny)
        }
    }

    fun getPathBlurMidpointInsertPoints(
        layer: LayerModel,
        gizmo: ActivePathBlurGizmoState? = null
    ): List<Offset> {
        val t = layer.transform
        val resolved = gizmo ?: resolveActivePathBlurGizmo(layer) ?: return emptyList()
        val pts = resolved.pointsNorm
        if (pts.size < 2 || pts.size >= 16) return emptyList()
        val segCount = pts.size - 1
        return (0 until segCount).map { seg ->
            val u = (seg + 0.5f) / segCount.toFloat()
            val (nx, ny) = com.zenith.studio.effects.packs.BlurAndLightEffectsPack.evaluatePathBlurSpline(
                points = pts,
                u = u,
                curvatureBias = resolved.curvatureBias
            )
            Offset(t.posX + t.width * nx, t.posY + t.height * ny)
        }
    }

    private fun buildBorderShadowGradientGizmo(bsItem: com.zenith.studio.data.models.BorderShadowItem): ActiveCanvasGradientGizmoState {
        return when (bsItem.effectiveKind()) {
            com.zenith.studio.data.models.BorderShadowKind.BORDER,
            com.zenith.studio.data.models.BorderShadowKind.STROKE -> ActiveCanvasGradientGizmoState(
                pattern = bsItem.strokeGradientPattern,
                stops = bsItem.resolvedStrokeStops(),
                startX = bsItem.strokeGradientStartX,
                startY = bsItem.strokeGradientStartY,
                endX = bsItem.strokeGradientEndX,
                endY = bsItem.strokeGradientEndY,
                selectedStopIndex = bsItem.strokeSelectedStopIndex,
                borderShadowItemId = bsItem.id,
                borderShadowChannel = "STROKE"
            )
            else -> if (
                bsItem.shadowType == com.zenith.studio.data.models.ShadowTypeMode.INNER_SHADOW ||
                (bsItem.innerShadowEnabled && !bsItem.dropShadowEnabled)
            ) {
                ActiveCanvasGradientGizmoState(
                    pattern = bsItem.innerGradientPattern,
                    stops = bsItem.resolvedInnerStops(),
                    startX = bsItem.innerGradientStartX,
                    startY = bsItem.innerGradientStartY,
                    endX = bsItem.innerGradientEndX,
                    endY = bsItem.innerGradientEndY,
                    selectedStopIndex = bsItem.innerSelectedStopIndex,
                    borderShadowItemId = bsItem.id,
                    borderShadowChannel = "INNER"
                )
            } else {
                ActiveCanvasGradientGizmoState(
                    pattern = bsItem.shadowGradientPattern,
                    stops = bsItem.resolvedShadowStops(),
                    startX = bsItem.shadowGradientStartX,
                    startY = bsItem.shadowGradientStartY,
                    endX = bsItem.shadowGradientEndX,
                    endY = bsItem.shadowGradientEndY,
                    selectedStopIndex = bsItem.shadowSelectedStopIndex,
                    borderShadowItemId = bsItem.id,
                    borderShadowChannel = "SHADOW"
                )
            }
        }
    }

    fun resolveActiveGradientGizmo(
        layer: LayerModel?,
        isBorderShadowSheetOpen: Boolean = false
    ): ActiveCanvasGradientGizmoState? {
        if (layer == null || layer.locked || !layer.visible) return null
        if (isBorderShadowSheetOpen) {
            val bsItem = layer.borderShadows.firstOrNull { it.isExpanded && it.hasActiveCanvasGradient() }
                ?: layer.borderShadows.firstOrNull { it.hasActiveCanvasGradient() }
            if (bsItem != null) {
                return buildBorderShadowGradientGizmo(bsItem)
            }
        }
        if (layer.fill.mode == com.zenith.studio.data.models.FillMode.GRADIENT && layer.fill.stops.size >= 2) {
            return ActiveCanvasGradientGizmoState(
                pattern = layer.fill.gradientPattern,
                stops = layer.fill.stops,
                startX = layer.fill.gradientStartX,
                startY = layer.fill.gradientStartY,
                endX = layer.fill.gradientEndX,
                endY = layer.fill.gradientEndY,
                selectedStopIndex = layer.fill.selectedStopIndex,
                borderShadowItemId = null,
                borderShadowChannel = "FILL"
            )
        }
        // Fallback: if the layer fill is NOT a gradient, allow an active Border/Shadow gradient gizmo
        // to stay interactive on the canvas even when the Border & Shadow sheet is collapsed!
        val fallbackBs = layer.borderShadows.firstOrNull { it.isExpanded && it.hasActiveCanvasGradient() }
            ?: layer.borderShadows.firstOrNull { it.hasActiveCanvasGradient() }
        if (fallbackBs != null) {
            return buildBorderShadowGradientGizmo(fallbackBs)
        }
        return null
    }

    /**
     * Resolves touch priority so Gradient Handles, 3D Cage Gizmo Handles, Perspective/Mesh handles,
     * Bezier nodes, and Selection handles with generous >= 48dp screen hit radii ALWAYS intercept
     * before canvas pan/zoom or shape body drag.
     */
    fun hitTestArtboardSpace(
        artboardPt: Offset,
        artboard: ArtboardModel,
        activeLayer: LayerModel?,
        isPerspectiveMode: Boolean,
        perspectiveTarget: WarpTarget,
        isMeshMode: Boolean,
        meshTarget: WarpTarget,
        isPenMode: Boolean,
        hitRadiusArtboardPx: Float,
        inverseZoomScale: Float = 1f,
        isRulerMode: Boolean = false,
        isGradientMode: Boolean = false,
        isBorderShadowSheetOpen: Boolean = false,
        showPathBlurGizmo: Boolean = false,
        show3DCageGizmo: Boolean = false,
        threeDGrid: com.zenith.studio.data.models.ThreeDPerspectiveGridState? = null
    ): HitTestTarget {
        // 0A. Interactive 3D Perspective Cage Gizmo Handle Priority (when enabled in 3D Grid mode)
        if (show3DCageGizmo && threeDGrid != null) {
            val cageHandles = PerspectiveCageEngine.getCageGizmoHandlesInArtboard(
                state = threeDGrid,
                abW = artboard.widthPx.toFloat().coerceAtLeast(1f),
                abH = artboard.heightPx.toFloat().coerceAtLeast(1f)
            )
            val closestCageHandle = cageHandles.minByOrNull { (_, pt) -> distance(artboardPt, pt) }
            if (closestCageHandle != null && distance(artboardPt, closestCageHandle.second) <= hitRadiusArtboardPx * 1.45f) {
                return HitTestTarget.ThreeDCageGizmoHandle(closestCageHandle.first)
            }
        }
        // 0B. Interactive Path Blur Curve Handles Priority (2..16 Curve Points, '+' Midpoint Insertion, & Freehand Draw Path Mode)
        val activePathBlurGizmo = if (showPathBlurGizmo) {
            resolveActivePathBlurGizmo(activeLayer)
        } else null
        if (activeLayer != null && activePathBlurGizmo != null) {
            val t = activeLayer.transform
            val center = Offset(t.posX + t.width / 2f, t.posY + t.height / 2f)
            val unrotatedTouch = MatrixMath.rotatePointAround(artboardPt, center, -t.rotation)
            val pbPts = getPathBlurHandlePoints(activeLayer, activePathBlurGizmo)
            val pbHitRadius = maxOf(hitRadiusArtboardPx * 1.65f, 72f * inverseZoomScale)
            val closestPb = pbPts.withIndex().minByOrNull { distance(unrotatedTouch, it.value) }
            if (closestPb != null && distance(unrotatedTouch, closestPb.value) <= pbHitRadius) {
                return HitTestTarget.PathBlurHandle(
                    fxId = activePathBlurGizmo.fxId,
                    handleIndex = closestPb.index,
                    isMidpointInsert = false
                )
            }
            if (!activePathBlurGizmo.isDrawPathMode && activePathBlurGizmo.pointsNorm.size < 16) {
                val midPts = getPathBlurMidpointInsertPoints(activeLayer, activePathBlurGizmo)
                val midHitRadius = maxOf(hitRadiusArtboardPx * 1.35f, 56f * inverseZoomScale)
                val closestMid = midPts.withIndex().minByOrNull { distance(unrotatedTouch, it.value) }
                if (closestMid != null && distance(unrotatedTouch, closestMid.value) <= midHitRadius) {
                    return HitTestTarget.PathBlurHandle(
                        fxId = activePathBlurGizmo.fxId,
                        handleIndex = closestMid.index + 1,
                        isMidpointInsert = true,
                        insertAfterIndex = closestMid.index
                    )
                }
            }
            if (activePathBlurGizmo.isDrawPathMode) {
                return HitTestTarget.PathBlurFreehandDraw(activePathBlurGizmo.fxId)
            }
        }
        // 0. Interactive Gradient Handle Priority (Start Handle 1, End Handle 2 & Color Stops)
        val activeGradGizmo = if (isGradientMode) {
            resolveActiveGradientGizmo(activeLayer, isBorderShadowSheetOpen)
        } else null
        if (activeLayer != null && activeGradGizmo != null && activeGradGizmo.stops.size >= 2) {
            val t = activeLayer.transform
            val center = Offset(t.posX + t.width / 2f, t.posY + t.height / 2f)
            val unrotatedTouch = MatrixMath.rotatePointAround(artboardPt, center, -t.rotation)
            val gradHandlePts = getGradientHandlePoints(activeLayer, activeGradGizmo)
            // Generous >= 48.dp hit radius around Start, End, and Stop handles anywhere on artboard/pasteboard
            val gradHitRadius = maxOf(hitRadiusArtboardPx * 1.65f, 72f * inverseZoomScale)
            val closestStop = gradHandlePts.withIndex().minByOrNull { distance(unrotatedTouch, it.value) }
            if (closestStop != null && distance(unrotatedTouch, closestStop.value) <= gradHitRadius) {
                val idx = closestStop.index
                val lastIdx = activeGradGizmo.stops.lastIndex
                return HitTestTarget.GradientHandle(
                    stopIndex = idx,
                    isStart = idx == 0,
                    isEnd = idx == lastIdx,
                    borderShadowItemId = activeGradGizmo.borderShadowItemId,
                    borderShadowChannel = activeGradGizmo.borderShadowChannel
                )
            }
        }

        // 1. Perspective 8-Handle Priority (4 Corners + 4 Edge Midpoints)
        if (isPerspectiveMode) {
            val corners = PerspectiveMath.getPerspectiveCornersInArtboard(
                artboard = artboard,
                layer = activeLayer,
                target = perspectiveTarget
            )
            val closestCorner = corners.withIndex().minByOrNull { distance(artboardPt, it.value) }
            if (closestCorner != null && distance(artboardPt, closestCorner.value) <= hitRadiusArtboardPx * 1.35f) {
                return HitTestTarget.PerspectiveCorner(closestCorner.index, perspectiveTarget)
            }
            val midpoints = PerspectiveMath.getPerspectiveEdgeMidpointsInArtboard(
                artboard = artboard,
                layer = activeLayer,
                target = perspectiveTarget
            )
            val closestMid = midpoints.withIndex().minByOrNull { distance(artboardPt, it.value) }
            if (closestMid != null && distance(artboardPt, closestMid.value) <= hitRadiusArtboardPx * 1.3f) {
                return HitTestTarget.PerspectiveEdgeMidpoint(closestMid.index, perspectiveTarget)
            }
        }

        // 2. Mesh Grid Intersection & Floating 4-Way Pan Handle Priority
        if (isMeshMode) {
            val panHandlePt = PerspectiveMath.getMeshPanHandleInArtboard(
                artboard = artboard,
                layer = activeLayer,
                target = meshTarget,
                inverseZoomScale = inverseZoomScale
            )
            if (distance(artboardPt, panHandlePt) <= hitRadiusArtboardPx * 1.45f) {
                return HitTestTarget.MeshPanHandle(meshTarget)
            }
            val meshNodes = PerspectiveMath.getMeshNodesInArtboard(
                artboard = artboard,
                layer = activeLayer,
                target = meshTarget
            )
            val closestNode = meshNodes.minByOrNull { (_, _, pt) -> distance(artboardPt, pt) }
            if (closestNode != null && distance(artboardPt, closestNode.third) <= hitRadiusArtboardPx * 1.25f) {
                return HitTestTarget.MeshIntersection(closestNode.first, closestNode.second, meshTarget)
            }
        }

        // 3. Bezier Pen Anchor & Handle Priority
        if (isPenMode && activeLayer != null) {
            activeLayer.bezierNodes.forEachIndexed { idx, node ->
                if (node.isContourBreakSentinel()) return@forEachIndexed
                val nodePt = Offset(
                    activeLayer.transform.posX + node.point.x,
                    activeLayer.transform.posY + node.point.y
                )
                if (activeLayer.bezierHandlesVisible && node.effectiveHandleMode() != "corner") {
                    val outDistFromAnchor = hypot(node.controlOut.x - node.point.x, node.controlOut.y - node.point.y)
                    if (outDistFromAnchor > 2f) {
                        val ctrlOutPt = Offset(
                            activeLayer.transform.posX + node.controlOut.x,
                            activeLayer.transform.posY + node.controlOut.y
                        )
                        if (distance(artboardPt, ctrlOutPt) <= hitRadiusArtboardPx) {
                            return HitTestTarget.BezierNodeHandle(idx, isControlOut = true, isControlIn = false)
                        }
                    }
                    val inDistFromAnchor = hypot(node.controlIn.x - node.point.x, node.controlIn.y - node.point.y)
                    if (inDistFromAnchor > 2f) {
                        val ctrlInPt = Offset(
                            activeLayer.transform.posX + node.controlIn.x,
                            activeLayer.transform.posY + node.controlIn.y
                        )
                        if (distance(artboardPt, ctrlInPt) <= hitRadiusArtboardPx) {
                            return HitTestTarget.BezierNodeHandle(idx, isControlOut = false, isControlIn = true)
                        }
                    }
                }
                if (distance(artboardPt, nodePt) <= hitRadiusArtboardPx * 1.2f) {
                    return HitTestTarget.BezierNodeHandle(idx, isControlOut = false, isControlIn = false)
                }
            }
        }

        // 4. Active Layer Selection Handles & Rotation Knob (Zero-alloc scratch FloatArray(16) scan)
        if (activeLayer != null && !activeLayer.locked && activeLayer.visible) {
            val t = activeLayer.transform
            val center = Offset(t.posX + t.width * 0.5f, t.posY + t.height * 0.5f)
            val unrotatedTouch = MatrixMath.rotatePointAround(artboardPt, center, -t.rotation)

            val scratchHandles = com.zenith.studio.engine.EngineScratchPools.current().handlePointsXY
            fillSelectionHandlePointsInto(t.posX, t.posY, t.width, t.height, scratchHandles)

            var closestHandleIdx = -1
            var closestHandleDistSq = Float.MAX_VALUE
            val utx = unrotatedTouch.x
            val uty = unrotatedTouch.y
            for (hIdx in 0 until 8) {
                val dx = utx - scratchHandles[hIdx shl 1]
                val dy = uty - scratchHandles[(hIdx shl 1) + 1]
                val distSq = dx * dx + dy * dy
                if (distSq < closestHandleDistSq) {
                    closestHandleDistSq = distSq
                    closestHandleIdx = hIdx
                }
            }

            val rotOffset = (28f * inverseZoomScale).coerceIn(22f, 72f)
            val rdx = utx - (t.posX + t.width + rotOffset)
            val rdy = uty - (t.posY + t.height + rotOffset)
            val rotKnobDistSq = rdx * rdx + rdy * rdy

            val maxHandleHitDist = hitRadiusArtboardPx * 1.25f
            val maxHandleHitDistSq = maxHandleHitDist * maxHandleHitDist

            if (closestHandleIdx >= 0 && closestHandleDistSq <= maxHandleHitDistSq && closestHandleDistSq <= rotKnobDistSq) {
                return HitTestTarget.ResizeHandle(closestHandleIdx)
            }
            if (rotKnobDistSq <= maxHandleHitDistSq) {
                return HitTestTarget.RotationKnob
            }
        }

        // When Ruler panel/tool is active, prioritize unlocked ruler guidelines before layer bodies
        if (isRulerMode && artboard.rulers.isNotEmpty()) {
            findHitRulerGuide(artboardPt, artboard.rulers, hitRadiusArtboardPx * 0.85f)?.let {
                return HitTestTarget.RulerGuide(it.id)
            }
        }

        // 5. All Visible Unlocked Layers in Strict Top-Most to Bottom-Most Z-Order (front-to-back, index loop)
        val layers = artboard.layers
        for (i in layers.size - 1 downTo 0) {
            val layer = layers[i]
            if (!layer.visible || layer.locked) continue
            val t = layer.transform
            val center = Offset(t.posX + t.width * 0.5f, t.posY + t.height * 0.5f)
            val unrotatedTouch = MatrixMath.rotatePointAround(artboardPt, center, -t.rotation)
            val localX = unrotatedTouch.x - t.posX
            val localY = unrotatedTouch.y - t.posY
            if (localX in 0f..t.width && localY in 0f..t.height) {
                return HitTestTarget.LayerBody(layer.id)
            }
        }

        // 6. Unlocked Guidelines on the Artboard (when touching outside any layer body)
        if (artboard.rulers.isNotEmpty()) {
            findHitRulerGuide(artboardPt, artboard.rulers, hitRadiusArtboardPx * 0.75f)?.let {
                return HitTestTarget.RulerGuide(it.id)
            }
        }

        return HitTestTarget.None
    }

    private fun findHitRulerGuide(
        artboardPt: Offset,
        rulers: List<StudioRuler>,
        thresholdPx: Float
    ): StudioRuler? {
        for (i in rulers.size - 1 downTo 0) {
            val ruler = rulers[i]
            if (ruler.isLocked) continue
            val dist = when (ruler.type) {
                RulerType.HORIZONTAL -> abs(artboardPt.y - ruler.positionY)
                RulerType.VERTICAL -> abs(artboardPt.x - ruler.positionX)
                RulerType.DIAGONAL -> {
                    val rad = Math.toRadians(ruler.angleDegrees.toDouble())
                    val nx = -sin(rad).toFloat()
                    val ny = cos(rad).toFloat()
                    abs((artboardPt.x - ruler.positionX) * nx + (artboardPt.y - ruler.positionY) * ny)
                }
                else -> hypot(artboardPt.x - ruler.positionX, artboardPt.y - ruler.positionY)
            }
            if (dist <= thresholdPx) return ruler
        }
        return null
    }

    fun getGradientHandlePoints(
        layer: LayerModel,
        gizmo: ActiveCanvasGradientGizmoState? = null
    ): List<Offset> {
        val t = layer.transform
        val resolved = gizmo ?: resolveActiveGradientGizmo(layer, false) ?: return emptyList()
        val startPt = Offset(
            x = t.posX + t.width * resolved.startX,
            y = t.posY + t.height * resolved.startY
        )
        val endPt = Offset(
            x = t.posX + t.width * resolved.endX,
            y = t.posY + t.height * resolved.endY
        )
        val lastIdx = (resolved.stops.size - 1).coerceAtLeast(1)
        return resolved.stops.mapIndexed { idx, stop ->
            val frac = when (idx) {
                0 -> 0f
                lastIdx -> 1f
                else -> stop.position.coerceIn(0f, 1f)
            }
            Offset(
                x = startPt.x + (endPt.x - startPt.x) * frac,
                y = startPt.y + (endPt.y - startPt.y) * frac
            )
        }
    }

    /**
     * Zero-allocation population of the 8 selection handle points `(x0, y0, ..., x7, y7)` into [outXY] (`size >= 16`).
     */
    fun fillSelectionHandlePointsInto(x: Float, y: Float, w: Float, h: Float, outXY: FloatArray) {
        val hw = w * 0.5f
        val hh = h * 0.5f
        outXY[0] = x; outXY[1] = y                 // 0: Top-Left
        outXY[2] = x + hw; outXY[3] = y            // 1: Top-Center
        outXY[4] = x + w; outXY[5] = y             // 2: Top-Right
        outXY[6] = x + w; outXY[7] = y + hh        // 3: Middle-Right
        outXY[8] = x + w; outXY[9] = y + h         // 4: Bottom-Right
        outXY[10] = x + hw; outXY[11] = y + h      // 5: Bottom-Center
        outXY[12] = x; outXY[13] = y + h           // 6: Bottom-Left
        outXY[14] = x; outXY[15] = y + hh          // 7: Middle-Left
    }

    fun getSelectionHandlePoints(x: Float, y: Float, w: Float, h: Float): List<Offset> = listOf(
        Offset(x, y),                 // 0: Top-Left
        Offset(x + w / 2f, y),        // 1: Top-Center
        Offset(x + w, y),             // 2: Top-Right
        Offset(x + w, y + h / 2f),    // 3: Middle-Right
        Offset(x + w, y + h),         // 4: Bottom-Right
        Offset(x + w / 2f, y + h),    // 5: Bottom-Center
        Offset(x, y + h),             // 6: Bottom-Left
        Offset(x, y + h / 2f)         // 7: Middle-Left
    )

    fun getRotationKnobPoint(x: Float, y: Float, w: Float, h: Float, inverseZoomScale: Float = 1f): Offset {
        val offset = (28f * inverseZoomScale).coerceIn(22f, 72f)
        return Offset(x + w + offset, y + h + offset)
    }

    fun distance(a: Offset, b: Offset): Float = hypot(a.x - b.x, a.y - b.y)
}
