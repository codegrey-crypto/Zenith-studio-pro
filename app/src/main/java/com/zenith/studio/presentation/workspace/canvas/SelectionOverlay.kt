package com.zenith.studio.presentation.workspace.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.Vec2
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.WarpTarget
import com.zenith.studio.domain.geometry.HitTestUtils
import com.zenith.studio.domain.geometry.PerspectiveMath

object SelectionOverlay {

    fun DrawScope.drawOverlays(
        artboard: ArtboardModel,
        activeLayer: LayerModel?,
        isPerspectiveMode: Boolean,
        perspectiveTarget: WarpTarget,
        isMeshMode: Boolean,
        meshTarget: WarpTarget,
        isPenMode: Boolean,
        isBrushOrEraserMode: Boolean = false,
        selectedBezierNodeIndex: Int = 0,
        activeBezierSubTarget: com.zenith.studio.data.models.BezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR,
        bezierTouchpadCrosshairPt: Vec2? = null,
        shapeBuilderSwipePoints: List<Vec2> = emptyList(),
        isShapeBuilderSubtractMode: Boolean = false,
        show3DCageGizmo: Boolean = false,
        threeDGrid: com.zenith.studio.data.models.ThreeDPerspectiveGridState? = null,
        showGradientGizmo: Boolean = false,
        isBorderShadowSheetOpen: Boolean = false,
        showPathBlurGizmo: Boolean = false,
        activeSnapGuides: List<com.zenith.studio.presentation.workspace.SnapGuideLine> = emptyList(),
        inverseZoomScale: Float
    ) {
        val handleRadius = (10f * inverseZoomScale).coerceIn(6f, 22f)
        val strokeW = (2.2f * inverseZoomScale).coerceIn(1.5f, 5f)
        val crispGuideStrokeW = (1.15f * inverseZoomScale).coerceIn(1f, 3f)

        // Crisp 1px Solid Relative Alignment Snap Guides (theme-reactive accent, zero text clutter)
        if (activeSnapGuides.isNotEmpty()) {
            val snapColor = com.example.ui.theme.StudioThemeManager.currentPalette.primaryAccent
            activeSnapGuides.forEach { guide ->
                if (guide.isVertical) {
                    drawLine(
                        color = snapColor,
                        start = Offset(guide.position, guide.start),
                        end = Offset(guide.position, guide.end),
                        strokeWidth = crispGuideStrokeW
                    )
                } else {
                    drawLine(
                        color = snapColor,
                        start = Offset(guide.start, guide.position),
                        end = Offset(guide.end, guide.position),
                        strokeWidth = crispGuideStrokeW
                    )
                }
            }
        }

        // 0. Interactive On-Canvas 3D Perspective Cage Gizmo Handles (Inner Focal Frame + Center VP + Outer Ray Handles)
        if (show3DCageGizmo && threeDGrid != null) {
            val abW = artboard.widthPx.toFloat().coerceAtLeast(1f)
            val abH = artboard.heightPx.toFloat().coerceAtLeast(1f)
            val handles = com.zenith.studio.domain.geometry.PerspectiveCageEngine.getCageGizmoHandlesInArtboard(
                state = threeDGrid,
                abW = abW,
                abH = abH
            )
            handles.forEach { (idx, pt) ->
                when (idx) {
                    in 0..3 -> {
                        // Inner Focal Frame 4 Corner Handles (Amber Gold)
                        drawCircle(color = AmberHandleGold.copy(alpha = 0.26f), radius = handleRadius * 1.95f, center = pt)
                        drawCircle(color = AmberHandleGold, radius = handleRadius * 1.08f, center = pt)
                        drawCircle(color = Color.Black, radius = handleRadius * 1.08f, center = pt, style = Stroke(width = strokeW))
                    }
                    4 -> {
                        // Focal Center / Vanishing Point Handle (Electric Cyan Crosshair)
                        val r = handleRadius * 1.35f
                        drawCircle(color = ElectricCyan.copy(alpha = 0.24f), radius = r * 1.7f, center = pt)
                        drawCircle(color = Color.White, radius = r, center = pt)
                        drawCircle(color = ElectricCyan, radius = r, center = pt, style = Stroke(width = strokeW * 1.15f))
                        val arm = r * 0.62f
                        drawLine(Color(0xFF0F172A), Offset(pt.x - arm, pt.y), Offset(pt.x + arm, pt.y), strokeWidth = strokeW)
                        drawLine(Color(0xFF0F172A), Offset(pt.x, pt.y - arm), Offset(pt.x, pt.y + arm), strokeWidth = strokeW)
                    }
                    else -> {
                        // Outer Tunnel Ray Handles (Coral / White)
                        drawCircle(color = CoralDanger.copy(alpha = 0.22f), radius = handleRadius * 1.7f, center = pt)
                        drawCircle(color = CoralDanger, radius = handleRadius * 0.95f, center = pt)
                        drawCircle(color = Color.White, radius = handleRadius * 0.95f, center = pt, style = Stroke(width = strokeW * 0.85f))
                    }
                }
            }
        }

        // 1. Standard Selection Bounding Box + 8 Resize Handles + Coral Rotation Handle
        // Hide selection bounding box while actively painting on a full-artboard raster layer
        val hideBoundingBox = (isBrushOrEraserMode && activeLayer?.kind == LayerKind.BRUSH) ||
            (isPenMode && activeLayer?.kind == LayerKind.BEZIER) ||
            isPerspectiveMode ||
            isMeshMode
        if (activeLayer != null && activeLayer.visible && !hideBoundingBox) {
            val t = activeLayer.transform
            val cx = t.posX + t.width / 2f
            val cy = t.posY + t.height / 2f

            withTransform({
                rotate(degrees = t.rotation, pivot = Offset(cx, cy))
            }) {
                drawRect(
                    color = Color(0xFF64748B),
                    topLeft = Offset(t.posX, t.posY),
                    size = Size(t.width, t.height),
                    style = Stroke(
                        width = strokeW,
                        pathEffect = com.zenith.studio.domain.rendering.ComposePaintCache.selectionDashEffect
                    )
                )

                val handlePts = HitTestUtils.getSelectionHandlePoints(t.posX, t.posY, t.height.let { t.width }, t.height)
                handlePts.forEach { pt ->
                    drawCircle(color = Color.White, radius = handleRadius * 0.8f, center = pt)
                    drawCircle(
                        color = Color(0xFF475569),
                        radius = handleRadius * 0.8f,
                        center = pt,
                        style = Stroke(width = strokeW)
                    )
                }

                val rotPt = HitTestUtils.getRotationKnobPoint(t.posX, t.posY, t.width, t.height, inverseZoomScale)
                drawLine(
                    color = CoralDanger.copy(alpha = 0.65f),
                    start = Offset(t.posX + t.width, t.posY + t.height),
                    end = rotPt,
                    strokeWidth = strokeW * 0.8f
                )
                drawCircle(color = CoralDanger, radius = handleRadius * 0.85f, center = rotPt)
                drawCircle(color = Color.White, radius = handleRadius * 0.85f, center = rotPt, style = Stroke(width = strokeW * 0.8f))

                // Interactive Vector Gradient Axis & Numbered Stop Nodes on Canvas (for Color & Fill OR Border & Shadow gradient!)
                val activeGradGizmo = if (showGradientGizmo) {
                    HitTestUtils.resolveActiveGradientGizmo(activeLayer, isBorderShadowSheetOpen)
                } else null
                if (activeGradGizmo != null && activeGradGizmo.stops.size >= 2) {
                    val startPt = Offset(
                        x = t.posX + t.width * activeGradGizmo.startX,
                        y = t.posY + t.height * activeGradGizmo.startY
                    )
                    val endPt = Offset(
                        x = t.posX + t.width * activeGradGizmo.endX,
                        y = t.posY + t.height * activeGradGizmo.endY
                    )
                    if (activeGradGizmo.pattern != com.zenith.studio.data.models.GradientPattern.LINEAR &&
                        activeGradGizmo.pattern != com.zenith.studio.data.models.GradientPattern.REFLECTED
                    ) {
                        drawCircle(
                            color = ElectricCyan.copy(alpha = 0.78f),
                            radius = handleRadius * 2.15f,
                            center = startPt,
                            style = Stroke(width = strokeW * 1.15f)
                        )
                    }
                    drawLine(
                        color = Color.Black.copy(alpha = 0.55f),
                        start = startPt,
                        end = endPt,
                        strokeWidth = strokeW * 2.2f
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.92f),
                        start = startPt,
                        end = endPt,
                        strokeWidth = strokeW * 1.25f
                    )
                    activeGradGizmo.stops.forEachIndexed { idx, stop ->
                        val frac = when (idx) {
                            0 -> 0f
                            activeGradGizmo.stops.lastIndex -> 1f
                            else -> stop.position.coerceIn(0f, 1f)
                        }
                        val sx = startPt.x + (endPt.x - startPt.x) * frac
                        val sy = startPt.y + (endPt.y - startPt.y) * frac
                        val stopCenter = Offset(sx, sy)
                        val isSelStop = activeGradGizmo.selectedStopIndex == idx
                        val r = if (isSelStop) handleRadius * 1.35f else handleRadius * 1.15f
                        drawCircle(
                            color = (if (isSelStop) ElectricCyan else Color.White).copy(alpha = 0.18f),
                            radius = r * 1.85f,
                            center = stopCenter
                        )
                        if (isSelStop) {
                            drawCircle(color = ElectricCyan, radius = r + strokeW * 1.9f, center = stopCenter)
                        }
                        drawCircle(color = Color.Black.copy(alpha = 0.7f), radius = r + strokeW * 1.35f, center = stopCenter)
                        drawCircle(color = Color.White, radius = r + strokeW * 0.9f, center = stopCenter)
                        val swatchColor = Color((stop.colorArgb.toInt() or (0xFF shl 24)))
                        drawCircle(color = swatchColor, radius = r, center = stopCenter)
                    }
                }

                // Interactive Multi-Point Path Blur Curve Gizmo (2..16 Points Inside or Outside Shape + '+' Segment Midpoint Insert + Draw Mode)
                val activePathBlur = if (showPathBlurGizmo) {
                    HitTestUtils.resolveActivePathBlurGizmo(activeLayer)
                } else null
                if (activePathBlur != null) {
                    val pbPts = HitTestUtils.getPathBlurHandlePoints(activeLayer, activePathBlur)
                    if (pbPts.size >= 2) {
                        // 1. Dashed control polygon lines connecting P0 -> P1 -> ... -> P(N-1)
                        for (i in 0 until pbPts.size - 1) {
                            drawLine(
                                color = AmberHandleGold.copy(alpha = 0.65f),
                                start = pbPts[i],
                                end = pbPts[i + 1],
                                strokeWidth = strokeW * 0.9f,
                                pathEffect = com.zenith.studio.domain.rendering.ComposePaintCache.selectionDashEffect
                            )
                        }

                        // 2. Smooth Multi-Point Catmull-Rom Spline evaluated across 48 steps
                        val sampleSteps = 48
                        val curvePath = Path()
                        var prevSamplePt = pbPts.first()
                        var secondLastSamplePt = pbPts.first()
                        for (s in 0..sampleSteps) {
                            val u = s.toFloat() / sampleSteps.toFloat()
                            val (nx, ny) = com.zenith.studio.effects.packs.BlurAndLightEffectsPack.evaluatePathBlurSpline(
                                points = activePathBlur.pointsNorm,
                                u = u,
                                curvatureBias = activePathBlur.curvatureBias
                            )
                            val pt = Offset(t.posX + t.width * nx, t.posY + t.height * ny)
                            if (s == 0) {
                                curvePath.moveTo(pt.x, pt.y)
                            } else {
                                curvePath.lineTo(pt.x, pt.y)
                            }
                            if (s == sampleSteps - 2) {
                                secondLastSamplePt = pt
                            }
                            prevSamplePt = pt
                        }

                        val splineStrokeColor = if (activePathBlur.isDrawPathMode) {
                            com.example.ui.theme.ZenithEmerald
                        } else {
                            ElectricCyan
                        }
                        drawPath(
                            path = curvePath,
                            color = Color.Black.copy(alpha = 0.6f),
                            style = Stroke(width = strokeW * 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = curvePath,
                            color = splineStrokeColor,
                            style = Stroke(width = strokeW * 1.55f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        // 3. Directional arrowhead at End Point along spline tangent
                        val endPt = pbPts.last()
                        val refPt = if (HitTestUtils.distance(endPt, secondLastSamplePt) > 1f) {
                            secondLastSamplePt
                        } else {
                            pbPts[pbPts.size - 2]
                        }
                        val tdx = endPt.x - refPt.x
                        val tdy = endPt.y - refPt.y
                        val tLen = kotlin.math.hypot(tdx, tdy).coerceAtLeast(1f)
                        val ux = tdx / tLen
                        val uy = tdy / tLen
                        val px = -uy
                        val py = ux
                        val arrowLen = handleRadius * 1.85f
                        val arrowWing = handleRadius * 1.0f
                        val wing1 = Offset(endPt.x - ux * arrowLen + px * arrowWing, endPt.y - uy * arrowLen + py * arrowWing)
                        val wing2 = Offset(endPt.x - ux * arrowLen - px * arrowWing, endPt.y - uy * arrowLen - py * arrowWing)
                        drawLine(Color.White, endPt, wing1, strokeWidth = strokeW * 1.55f, cap = StrokeCap.Round)
                        drawLine(Color.White, endPt, wing2, strokeWidth = strokeW * 1.55f, cap = StrokeCap.Round)

                        // 4. Interactive '+' Midpoint Handles on each curve segment (tap/drag to add & bend a new curve point!)
                        if (!activePathBlur.isDrawPathMode && pbPts.size < 16) {
                            val midPts = HitTestUtils.getPathBlurMidpointInsertPoints(activeLayer, activePathBlur)
                            val midR = handleRadius * 0.78f
                            val arm = midR * 0.55f
                            midPts.forEach { mPt ->
                                drawCircle(Color(0xFF0F172A).copy(alpha = 0.88f), radius = midR + strokeW * 0.6f, center = mPt)
                                drawCircle(ElectricCyan.copy(alpha = 0.92f), radius = midR, center = mPt, style = Stroke(width = strokeW * 0.85f))
                                drawLine(Color.White, Offset(mPt.x - arm, mPt.y), Offset(mPt.x + arm, mPt.y), strokeWidth = strokeW * 0.85f)
                                drawLine(Color.White, Offset(mPt.x, mPt.y - arm), Offset(mPt.x, mPt.y + arm), strokeWidth = strokeW * 0.85f)
                            }
                        }

                        // 5. Primary Curve Control Handles (0 = Start Emerald, 1..N-2 = Amber Curve Nodes, N-1 = End Electric Cyan)
                        val lastIdx = pbPts.lastIndex
                        pbPts.forEachIndexed { idx, pt ->
                            val isSelected = idx == activePathBlur.selectedPointIndex
                            when (idx) {
                                0 -> {
                                    val r0 = handleRadius * (if (isSelected) 1.32f else 1.18f)
                                    drawCircle(com.example.ui.theme.ZenithEmerald.copy(alpha = 0.28f), radius = r0 * 1.8f, center = pt)
                                    if (isSelected) {
                                        drawCircle(ElectricCyan, radius = r0 + strokeW * 1.8f, center = pt)
                                    }
                                    drawCircle(Color.White, radius = r0 + strokeW * 0.85f, center = pt)
                                    drawCircle(com.example.ui.theme.ZenithEmerald, radius = r0, center = pt)
                                }
                                lastIdx -> {
                                    val rEnd = handleRadius * (if (isSelected) 1.35f else 1.22f)
                                    drawCircle(ElectricCyan.copy(alpha = 0.28f), radius = rEnd * 1.8f, center = pt)
                                    if (isSelected) {
                                        drawCircle(com.example.ui.theme.ZenithEmerald, radius = rEnd + strokeW * 1.8f, center = pt)
                                    }
                                    drawCircle(Color.White, radius = rEnd + strokeW * 0.9f, center = pt)
                                    drawCircle(ElectricCyan, radius = rEnd, center = pt)
                                }
                                else -> {
                                    val sqHalf = handleRadius * (if (isSelected) 1.12f else 0.95f)
                                    val sqSize = Size(sqHalf * 2f, sqHalf * 2f)
                                    drawCircle(AmberHandleGold.copy(alpha = 0.28f), radius = handleRadius * 1.85f, center = pt)
                                    if (isSelected) {
                                        drawCircle(ElectricCyan, radius = sqHalf * 1.55f, center = pt, style = Stroke(width = strokeW * 1.1f))
                                    }
                                    drawRect(
                                        color = AmberHandleGold,
                                        topLeft = Offset(pt.x - sqHalf, pt.y - sqHalf),
                                        size = sqSize
                                    )
                                    drawRect(
                                        color = Color.White,
                                        topLeft = Offset(pt.x - sqHalf, pt.y - sqHalf),
                                        size = sqSize,
                                        style = Stroke(width = strokeW * 0.9f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Shape Builder Planar Face Hatch Preview + Swipe Trail Overlay
        if (shapeBuilderSwipePoints.isNotEmpty()) {
            val vectorLayers = artboard.layers.filter {
                it.visible && it.parentGroupId == null && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER)
            }
            if (vectorLayers.isNotEmpty()) {
                val faces = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.computePlanarFaces(vectorLayers)
                val crossedIds = com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.hitTestFacesBySwipe(
                    faces = faces,
                    swipePoints = shapeBuilderSwipePoints
                )
                val highlightColor = if (isShapeBuilderSubtractMode) com.example.ui.theme.CoralDanger else ZenithEmerald
                faces.filter { it.id in crossedIds }.forEach { face ->
                    val composeFacePath = androidx.compose.ui.graphics.Path().apply {
                        asAndroidPath().set(face.path)
                    }
                    drawPath(
                        path = composeFacePath,
                        color = highlightColor.copy(alpha = 0.24f)
                    )
                    clipPath(composeFacePath) {
                        val b = face.bounds
                        val step = (14f * inverseZoomScale).coerceIn(8f, 28f)
                        val span = b.width() + b.height()
                        var d = -b.height()
                        while (d < span) {
                            drawLine(
                                color = highlightColor.copy(alpha = 0.52f),
                                start = Offset(b.left + d, b.top),
                                end = Offset(b.left + d + b.height(), b.bottom),
                                strokeWidth = strokeW * 0.75f
                            )
                            d += step
                        }
                    }
                    drawPath(
                        path = composeFacePath,
                        color = highlightColor,
                        style = Stroke(width = strokeW * 1.3f)
                    )
                }
            }
        }
        if (shapeBuilderSwipePoints.size >= 2) {
            val swipePath = com.zenith.studio.domain.rendering.ComposePaintCache.rewindSwipeOverlayPath().apply {
                moveTo(shapeBuilderSwipePoints.first().x, shapeBuilderSwipePoints.first().y)
                for (i in 1 until shapeBuilderSwipePoints.size) {
                    lineTo(shapeBuilderSwipePoints[i].x, shapeBuilderSwipePoints[i].y)
                }
            }
            val trailColor = if (isShapeBuilderSubtractMode) com.example.ui.theme.CoralDanger else ElectricCyan
            drawPath(
                path = swipePath,
                color = trailColor.copy(alpha = 0.35f),
                style = Stroke(width = strokeW * 5.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = swipePath,
                color = trailColor,
                style = Stroke(width = strokeW * 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // 2B. Live Knockout & Fillet Child Wireframe Overlay when Edit Child Shapes is active
        val activeLiveGrp = when {
            activeLayer?.kind == LayerKind.GROUP && activeLayer.liveCompoundGroup.enabled -> activeLayer
            activeLayer?.parentGroupId != null -> artboard.layers.firstOrNull {
                it.id == activeLayer.parentGroupId && it.kind == LayerKind.GROUP && it.liveCompoundGroup.enabled
            }
            else -> null
        }
        if (activeLiveGrp != null && activeLiveGrp.liveCompoundGroup.editChildrenMode) {
            val dashEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                floatArrayOf((8f * inverseZoomScale).coerceIn(4f, 16f), (6f * inverseZoomScale).coerceIn(3f, 12f)),
                0f
            )
            artboard.layers.filter { it.parentGroupId == activeLiveGrp.id && it.visible }.forEachIndexed { idx, child ->
                val childPath = androidx.compose.ui.graphics.Path().apply {
                    asAndroidPath().set(
                        com.zenith.studio.domain.geometry.PlanarShapeBuilderEngine.buildWorldAndroidPath(child)
                    )
                }
                val isSelectedChild = child.id == activeLayer?.id
                drawPath(
                    path = childPath,
                    color = if (isSelectedChild) ZenithEmerald else ElectricCyan.copy(alpha = 0.85f),
                    style = Stroke(
                        width = if (isSelectedChild) strokeW * 1.4f else strokeW * 0.95f,
                        pathEffect = if (idx == 0 && !isSelectedChild) null else dashEffect
                    )
                )
            }
        }

        // 3. Perspective Form 8-Handle Blue Cage (4 Corner Handles + 4 Edge Midpoint Handles)
        if (isPerspectiveMode) {
            val corners = PerspectiveMath.getPerspectiveCornersInArtboard(
                artboard = artboard,
                layer = activeLayer,
                target = perspectiveTarget
            )
            val midpoints = PerspectiveMath.getPerspectiveEdgeMidpointsInArtboard(
                artboard = artboard,
                layer = activeLayer,
                target = perspectiveTarget
            )
            if (corners.size == 4) {
                val quadPath = com.zenith.studio.domain.rendering.ComposePaintCache.rewindQuadOverlayPath().apply {
                    moveTo(corners[0].x, corners[0].y)
                    lineTo(corners[1].x, corners[1].y)
                    lineTo(corners[2].x, corners[2].y)
                    lineTo(corners[3].x, corners[3].y)
                    close()
                }
                // Internal 3x3 perspective guide lattice
                for (sub in 1..2) {
                    val t = sub / 3f
                    val topPt = PerspectiveMath.evaluateBilinearQuadPoint(corners, t, 0f)
                    val botPt = PerspectiveMath.evaluateBilinearQuadPoint(corners, t, 1f)
                    val leftPt = PerspectiveMath.evaluateBilinearQuadPoint(corners, 0f, t)
                    val rightPt = PerspectiveMath.evaluateBilinearQuadPoint(corners, 1f, t)
                    drawLine(ElectricCyan.copy(alpha = 0.42f), topPt, botPt, strokeWidth = strokeW * 0.75f)
                    drawLine(ElectricCyan.copy(alpha = 0.42f), leftPt, rightPt, strokeWidth = strokeW * 0.75f)
                }
                drawPath(
                    path = quadPath,
                    color = ElectricCyan,
                    style = Stroke(width = strokeW * 1.45f)
                )

                // 4 Edge Midpoint Handles (Top, Right, Bottom, Left)
                midpoints.forEach { mid ->
                    drawCircle(color = ElectricCyan.copy(alpha = 0.25f), radius = handleRadius * 1.65f, center = mid)
                    drawCircle(color = Color.White, radius = handleRadius * 0.92f, center = mid)
                    drawCircle(color = ElectricCyan, radius = handleRadius * 0.92f, center = mid, style = Stroke(width = strokeW * 1.1f))
                }

                // 4 Primary Corner Handles
                corners.forEach { corner ->
                    drawCircle(color = AmberHandleGold.copy(alpha = 0.28f), radius = handleRadius * 2.1f, center = corner)
                    drawCircle(color = AmberHandleGold, radius = handleRadius * 1.15f, center = corner)
                    drawCircle(color = Color.Black, radius = handleRadius * 1.15f, center = corner, style = Stroke(width = strokeW))
                }
            }
        }

        // 4. Mesh Form Catmull-Rom Spline Cage, Intersection Nodes & Floating 4-Way Pan Handle (✥)
        if (isMeshMode) {
            val meshState = if (meshTarget == WarpTarget.CANVAS || activeLayer == null) {
                artboard.mesh
            } else {
                activeLayer.transform.mesh
            }
            val bounds = PerspectiveMath.getTargetBounds(artboard, activeLayer, meshTarget)
            val splineCagePath = PerspectiveMath.buildCatmullRomCagePath(
                bounds = bounds,
                mesh = meshState,
                samplesPerSpan = 8
            )
            drawPath(
                path = splineCagePath,
                color = ElectricCyan.copy(alpha = 0.88f),
                style = Stroke(width = strokeW * 1.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            val nodes = PerspectiveMath.getMeshNodesInArtboard(artboard, activeLayer, meshTarget)
            val nodeDrawRadius = if (meshState.cols > 8 || meshState.rows > 8) handleRadius * 0.72f else handleRadius * 0.9f
            nodes.forEach { (_, _, pt) ->
                drawCircle(color = ElectricCyan.copy(alpha = 0.22f), radius = nodeDrawRadius * 1.6f, center = pt)
                drawCircle(color = Color.White, radius = nodeDrawRadius, center = pt)
                drawCircle(color = ElectricCyan, radius = nodeDrawRadius, center = pt, style = Stroke(width = strokeW * 0.95f))
            }

            // Floating 4-Way Pan Handle (✥) below the mesh cage
            val panPt = PerspectiveMath.getMeshPanHandleInArtboard(
                artboard = artboard,
                layer = activeLayer,
                target = meshTarget,
                inverseZoomScale = inverseZoomScale
            )
            val panRadius = handleRadius * 1.65f
            drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = panRadius + strokeW, center = panPt)
            drawCircle(color = Color.White, radius = panRadius, center = panPt)
            drawCircle(color = ElectricCyan, radius = panRadius, center = panPt, style = Stroke(width = strokeW * 1.2f))

            // 4-Way Crosshair Arrows (✥) inside the Pan Handle
            val arm = panRadius * 0.58f
            val tip = panRadius * 0.26f
            val arrowColor = Color(0xFF0F172A)
            drawLine(arrowColor, Offset(panPt.x - arm, panPt.y), Offset(panPt.x + arm, panPt.y), strokeWidth = strokeW * 1.05f)
            drawLine(arrowColor, Offset(panPt.x, panPt.y - arm), Offset(panPt.x, panPt.y + arm), strokeWidth = strokeW * 1.05f)
            // Left/Right/Up/Down arrowheads
            drawLine(arrowColor, Offset(panPt.x - arm, panPt.y), Offset(panPt.x - arm + tip, panPt.y - tip), strokeWidth = strokeW * 0.9f)
            drawLine(arrowColor, Offset(panPt.x - arm, panPt.y), Offset(panPt.x - arm + tip, panPt.y + tip), strokeWidth = strokeW * 0.9f)
            drawLine(arrowColor, Offset(panPt.x + arm, panPt.y), Offset(panPt.x + arm - tip, panPt.y - tip), strokeWidth = strokeW * 0.9f)
            drawLine(arrowColor, Offset(panPt.x + arm, panPt.y), Offset(panPt.x + arm - tip, panPt.y + tip), strokeWidth = strokeW * 0.9f)
            drawLine(arrowColor, Offset(panPt.x, panPt.y - arm), Offset(panPt.x - tip, panPt.y - arm + tip), strokeWidth = strokeW * 0.9f)
            drawLine(arrowColor, Offset(panPt.x, panPt.y - arm), Offset(panPt.x + tip, panPt.y - arm + tip), strokeWidth = strokeW * 0.9f)
            drawLine(arrowColor, Offset(panPt.x, panPt.y + arm), Offset(panPt.x - tip, panPt.y + arm - tip), strokeWidth = strokeW * 0.9f)
            drawLine(arrowColor, Offset(panPt.x, panPt.y + arm), Offset(panPt.x + tip, panPt.y + arm - tip), strokeWidth = strokeW * 0.9f)
        }

        // 5. Alight Motion-Style Bezier Pen Anchor Nodes (●), Square Handle Boxes (■), & Touchpad Crosshair (+)
        if (isPenMode) {
            val activeGreen = com.example.ui.theme.ZenithEmerald
            val isBezierLayer = activeLayer != null && activeLayer.kind == LayerKind.BEZIER
            if (isBezierLayer && activeLayer != null) {
                val ox = activeLayer.transform.posX
                val oy = activeLayer.transform.posY

                // Draw faint wireframe outlines for inactive sub-contours in multi-contour layers
                val allContours = activeLayer.effectiveContours()
                if (allContours.size > 1) {
                    val activeContourIdx = activeLayer.activeBezierContourIndex.coerceIn(0, allContours.lastIndex)
                    allContours.forEachIndexed { cIdx, contour ->
                        if (cIdx != activeContourIdx && contour.nodes.isNotEmpty()) {
                            val subPath = com.zenith.studio.domain.geometry.BezierUtils.buildBezierPath(
                                nodes = contour.nodes,
                                offsetX = ox,
                                offsetY = oy,
                                isClosed = contour.closed
                            )
                            val subColor = when (contour.booleanMode) {
                                com.zenith.studio.data.models.BezierBooleanMode.SUBTRACT -> CoralDanger.copy(alpha = 0.55f)
                                com.zenith.studio.data.models.BezierBooleanMode.INTERSECT -> AmberHandleGold.copy(alpha = 0.55f)
                                else -> ElectricCyan.copy(alpha = 0.45f)
                            }
                            drawPath(
                                path = subPath,
                                color = subColor,
                                style = Stroke(
                                    width = strokeW * 0.85f,
                                    pathEffect = com.zenith.studio.domain.rendering.ComposePaintCache.selectionDashEffect
                                )
                            )
                        }
                    }
                }

                // Highlight active segment on canvas when BezierSubTarget.SEGMENT is selected on the spine
                if (activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.SEGMENT && activeLayer.bezierNodes.size >= 2) {
                    val sIdx = selectedBezierNodeIndex.coerceIn(0, activeLayer.bezierNodes.lastIndex)
                    val eIdx = (sIdx + 1) % activeLayer.bezierNodes.size
                    val nStart = activeLayer.bezierNodes[sIdx]
                    val nEnd = activeLayer.bezierNodes[eIdx]
                    if (!nStart.isContourBreakSentinel() && !nEnd.isContourBreakSentinel()) {
                        val segPath = androidx.compose.ui.graphics.Path().apply {
                            moveTo(ox + nStart.point.x, oy + nStart.point.y)
                            cubicTo(
                                ox + nStart.controlOut.x, oy + nStart.controlOut.y,
                                ox + nEnd.controlIn.x, oy + nEnd.controlIn.y,
                                ox + nEnd.point.x, oy + nEnd.point.y
                            )
                        }
                        drawPath(
                            path = segPath,
                            color = activeGreen.copy(alpha = 0.35f),
                            style = Stroke(width = strokeW * 4.2f)
                        )
                        drawPath(
                            path = segPath,
                            color = activeGreen,
                            style = Stroke(width = strokeW * 2.0f)
                        )
                    }
                }

                activeLayer.bezierNodes.forEachIndexed { idx, node ->
                    if (node.isContourBreakSentinel()) return@forEachIndexed
                    val anchor = Offset(ox + node.point.x, oy + node.point.y)
                    val cIn = Offset(ox + node.controlIn.x, oy + node.controlIn.y)
                    val cOut = Offset(ox + node.controlOut.x, oy + node.controlOut.y)
                    val isSelectedNode = idx == selectedBezierNodeIndex
                    val mode = node.effectiveHandleMode()

                    // Only draw handle whiskers & square boxes for the selected non-corner node
                    if (activeLayer.bezierHandlesVisible && isSelectedNode && mode != "corner") {
                        val isHandleInActive = activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.HANDLE_IN
                        val isHandleOutActive = activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.HANDLE_OUT
                        val inLineCol = if (isHandleInActive) activeGreen else Color.White.copy(alpha = 0.85f)
                        val outLineCol = if (isHandleOutActive) activeGreen else Color.White.copy(alpha = 0.85f)

                        drawLine(inLineCol, anchor, cIn, strokeWidth = strokeW * 0.95f)
                        drawLine(outLineCol, anchor, cOut, strokeWidth = strokeW * 0.95f)

                        val sqHalf = handleRadius * 0.68f
                        val sqSize = Size(sqHalf * 2f, sqHalf * 2f)

                        // Handle In Square (■)
                        if (isHandleInActive) {
                            drawCircle(activeGreen.copy(alpha = 0.28f), radius = handleRadius * 1.45f, center = cIn)
                        }
                        drawRect(
                            color = if (isHandleInActive) activeGreen else Color(0xFF1E293B),
                            topLeft = Offset(cIn.x - sqHalf, cIn.y - sqHalf),
                            size = sqSize
                        )
                        drawRect(
                            color = if (isHandleInActive) Color.White else activeGreen,
                            topLeft = Offset(cIn.x - sqHalf, cIn.y - sqHalf),
                            size = sqSize,
                            style = Stroke(width = strokeW * 0.75f)
                        )

                        // Handle Out Square (■)
                        if (isHandleOutActive) {
                            drawCircle(activeGreen.copy(alpha = 0.28f), radius = handleRadius * 1.45f, center = cOut)
                        }
                        drawRect(
                            color = if (isHandleOutActive) activeGreen else Color(0xFF1E293B),
                            topLeft = Offset(cOut.x - sqHalf, cOut.y - sqHalf),
                            size = sqSize
                        )
                        drawRect(
                            color = if (isHandleOutActive) Color.White else activeGreen,
                            topLeft = Offset(cOut.x - sqHalf, cOut.y - sqHalf),
                            size = sqSize,
                            style = Stroke(width = strokeW * 0.75f)
                        )
                    }

                    val isAnchorActive = isSelectedNode && activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                    if (isAnchorActive) {
                        drawCircle(activeGreen.copy(alpha = 0.30f), radius = handleRadius * 1.65f, center = anchor)
                        drawCircle(activeGreen, radius = handleRadius * 0.98f, center = anchor)
                        drawCircle(Color.White, radius = handleRadius * 0.98f, center = anchor, style = Stroke(width = strokeW * 0.9f))
                    } else if (isSelectedNode) {
                        drawCircle(Color(0xFF0F172A), radius = handleRadius * 0.85f, center = anchor)
                        drawCircle(activeGreen, radius = handleRadius * 0.85f, center = anchor, style = Stroke(width = strokeW * 0.95f))
                    } else {
                        val r = handleRadius * 0.65f
                        drawCircle(Color(0xFF1E293B), radius = r, center = anchor)
                        drawCircle(Color.White.copy(alpha = 0.9f), radius = r, center = anchor, style = Stroke(width = strokeW * 0.75f))
                    }
                }
            }

            // Floating Crosshair Cursor (+) when in Add Point mode (ADD_START / ADD_END) or on a blank canvas
            val showCrosshair = !isBezierLayer ||
                activeLayer?.bezierNodes.isNullOrEmpty() ||
                activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_START ||
                activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_END
            if (showCrosshair) {
                val targetVec = bezierTouchpadCrosshairPt
                    ?: Vec2(artboard.widthPx * 0.5f, artboard.heightPx * 0.5f)
                val crossPt = Offset(targetVec.x, targetVec.y)
                if (isBezierLayer && activeLayer != null) {
                    val ox = activeLayer.transform.posX
                    val oy = activeLayer.transform.posY
                    val realNodes = activeLayer.bezierNodes.filterNot { it.isContourBreakSentinel() }
                    if (realNodes.isNotEmpty()) {
                        val refNode = if (activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_START) {
                            realNodes.first()
                        } else {
                            realNodes.last()
                        }
                        val refAnchor = Offset(ox + refNode.point.x, oy + refNode.point.y)
                        drawLine(
                            color = activeGreen.copy(alpha = 0.75f),
                            start = refAnchor,
                            end = crossPt,
                            strokeWidth = strokeW * 0.85f,
                            pathEffect = com.zenith.studio.domain.rendering.ComposePaintCache.selectionDashEffect
                        )
                    }
                }
                val arm = handleRadius * 1.45f
                drawCircle(activeGreen.copy(alpha = 0.24f), radius = arm * 1.2f, center = crossPt)
                drawLine(activeGreen, Offset(crossPt.x - arm, crossPt.y), Offset(crossPt.x + arm, crossPt.y), strokeWidth = strokeW * 1.15f)
                drawLine(activeGreen, Offset(crossPt.x, crossPt.y - arm), Offset(crossPt.x, crossPt.y + arm), strokeWidth = strokeW * 1.15f)
                drawCircle(Color.White, radius = strokeW * 0.9f, center = crossPt)
            }
        }
    }
}
