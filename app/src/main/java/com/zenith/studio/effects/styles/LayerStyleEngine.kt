package com.zenith.studio.effects.styles

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.BorderShadowKind
import com.zenith.studio.data.models.BorderStrokeType
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.LongShadowFadeType
import com.zenith.studio.data.models.ShadowTypeMode
import com.zenith.studio.data.models.ShadowZOrderMode
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.domain.geometry.PerspectiveMath
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Unified 3-Stage Coordinator for Vector Geometry Layer Styles:
 *
 * Strictly enforces the 3-stage rendering order for Shadow Z-Order:
 * - **When `Shadow Z-Order == Behind Border (Standard)`:**
 *   1. **Pass 1 (Bottom):** Render the `Drop Shadow` behind everything (cast from the combined silhouette
 *      of the Shape + Outer Border so the shadow sits outside the border).
 *   2. **Pass 2 (Middle):** Render the `Outer Border` / `Center Border` (underneath the main shape fill).
 *   3. **Pass 3 (Top):** Render the **Main Shape Fill / Image** and `Inner Border` / `Inner Shadow`.
 *
 * - **When `Shadow Z-Order == Over Border (3D Cutout / Between Shape & Border)`:**
 *   1. **Pass 1 (Bottom):** Render the `Outer Border` first.
 *   2. **Pass 2 (Middle):** Render the `Drop Shadow` (cast from the Main Shape's silhouette)
 *      **ON TOP OF the Outer Border**.
 *   3. **Pass 3 (Top):** Render the **Main Shape Fill / Image** **ON TOP OF the Drop Shadow**!
 *      This ensures the shadow falls across the colored outer border while the main shape in the
 *      center remains 100% crisp, clean, and un-darkened.
 */
object LayerStyleEngine {

    /**
     * Executed BEFORE the Main Shape Fill / Image is drawn (`drawStackedDropShadows`):
     * 1. Renders all `BEHIND_BORDER` Drop Shadows (cast from the combined silhouette of Shape + Outer Border).
     * 2. Renders all `OUTSIDE` and `CENTER` Borders.
     * 3. Renders all `OVER_BORDER` Drop Shadows (cast from the Main Shape's silhouette) ON TOP OF the Outer Border,
     *    right BEFORE the Main Shape Fill / Image is drawn on top.
     */
    fun renderDropShadows(
        drawScope: DrawScope,
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false
    ) {
        if (layer.kind == LayerKind.TEXT) return

        val isHollow = layer.fill.mode == FillMode.NONE ||
            layer.fill.opacity <= 0.005f ||
            (layer.kind == LayerKind.BEZIER && !layer.isPathFilled) ||
            layer.shapeKind == ShapeKind.LINE ||
            layer.shapeKind == ShapeKind.FLOW_CONNECTOR

        val behindBorderShadows = layer.borderShadows.filter {
            it.enabled &&
                !it.isBorderOrStroke() &&
                it.shadowType != ShadowTypeMode.INNER_SHADOW &&
                (it.dropShadowEnabled || it.shadowType != ShadowTypeMode.DROP_SHADOW) &&
                it.shadowZOrder == ShadowZOrderMode.BEHIND_BORDER
        }
        val outerAndCenterBorders = layer.borderShadows.filter {
            it.enabled && it.strokeEnabled && it.strokeWidth > 0.5f &&
                it.resolvedBorderPlacement() != BorderStrokeType.INSIDE
        }
        val overBorderShadows = layer.borderShadows.filter {
            it.enabled &&
                !it.isBorderOrStroke() &&
                it.shadowType != ShadowTypeMode.INNER_SHADOW &&
                (it.dropShadowEnabled || it.shadowType != ShadowTypeMode.DROP_SHADOW) &&
                it.shadowZOrder == ShadowZOrderMode.OVER_BORDER
        }

        // Compute cumulative widths for stacked OUTSIDE borders:
        // Border #1 (17px) -> 17px; Border #2 (15px) -> 17 + 15 = 32px; Border #N -> sum(w_1..w_N)
        var cumulativeOutsideWidth = 0f
        val stackedOuterBorders = outerAndCenterBorders.map { item ->
            if (item.resolvedBorderPlacement() == BorderStrokeType.OUTSIDE) {
                cumulativeOutsideWidth += item.strokeWidth
                item.copy(strokeWidth = cumulativeOutsideWidth)
            } else {
                item
            }
        }

        // Compute maximum active outer/center border expansion so BEHIND_BORDER shadows cast from the combined silhouette
        val maxCenterHalfWidth = outerAndCenterBorders
            .filter { it.resolvedBorderPlacement() == BorderStrokeType.CENTER }
            .maxOfOrNull { it.strokeWidth * 0.5f } ?: 0f
        val outerBorderExpansion = max(cumulativeOutsideWidth, maxCenterHalfWidth)

        // PASS 1 (Bottom): Render BEHIND_BORDER Drop Shadows behind everything (combined Shape + Outer Border silhouette)
        for (item in behindBorderShadows) {
            drawSingleDropShadowItem(
                drawScope = drawScope,
                layer = layer,
                bounds = bounds,
                warpedShapePath = warpedShapePath,
                item = item,
                isHollow = isHollow,
                extraSilhouetteExpansionPx = outerBorderExpansion,
                isInteracting = isInteracting,
                isLowRamMode = isLowRamMode
            )
        }

        // PASS 2A (Middle): Render OUTSIDE and CENTER Borders from outermost (#N) down to innermost (#1)
        // so Border #2 wraps around the outside of Border #1 instead of painting over it!
        for (borderItem in stackedOuterBorders.asReversed()) {
            if (layer.kind == LayerKind.IMAGE) {
                AlphaSilhouetteStyleRenderer.drawImageAlphaContourBorder(
                    drawScope = drawScope,
                    layer = layer,
                    bounds = bounds,
                    item = borderItem,
                    isPostFillPass = false,
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode
                )
            } else {
                renderVectorStrokeBorder(drawScope, layer, bounds, warpedShapePath, borderItem)
            }
        }

        // PASS 2B (Middle): Render OVER_BORDER (3D Cutout / Between Shape & Border) Drop Shadows
        // ON TOP OF the Outer Border and UNDERNEATH the Main Shape Fill / Image!
        if (overBorderShadows.isNotEmpty()) {
            for (item in overBorderShadows) {
                if (isHollow || layer.kind == LayerKind.IMAGE) {
                    drawSingleDropShadowItem(
                        drawScope = drawScope,
                        layer = layer,
                        bounds = bounds,
                        warpedShapePath = warpedShapePath,
                        item = item,
                        isHollow = isHollow,
                        extraSilhouetteExpansionPx = 0f,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode
                    )
                } else {
                    // Clip out the interior of warpedShapePath so even semi-transparent fills are never darkened in the center,
                    // while the shadow falls crisply across the Outer Border!
                    drawScope.clipPath(warpedShapePath, clipOp = ClipOp.Difference) {
                        drawSingleDropShadowItem(
                            drawScope = this,
                            layer = layer,
                            bounds = bounds,
                            warpedShapePath = warpedShapePath,
                            item = item,
                            isHollow = false,
                            extraSilhouetteExpansionPx = 0f,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                }
            }
        }
    }

    /**
     * Executed AFTER the Main Shape Fill / Image is drawn (`drawStackedInnerShadowsAndBorders`):
     * Renders all enabled Inner Shadows, Bevel & Emboss passes, and `INSIDE` (plus inner-half of `CENTER`) Borders.
     */
    fun renderInnerShadowsBordersAndBevel(
        drawScope: DrawScope,
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false
    ) {
        if (layer.kind == LayerKind.TEXT) return

        for (item in layer.borderShadows) {
            if (!item.enabled) continue

            if (item.innerShadowEnabled) {
                val rad = Math.toRadians(item.innerAngleDegrees.toDouble())
                val dx = cos(rad).toFloat() * item.innerDistancePx
                val dy = sin(rad).toFloat() * item.innerDistancePx
                val baseAlpha = (item.innerOpacity * layer.opacity).coerceIn(0f, 1f)
                ContinuousShadowRenderer.drawContinuousInnerShadow(
                    drawScope = drawScope,
                    bounds = bounds,
                    warpedShapePath = warpedShapePath,
                    innerColorArgb = item.innerColorArgb,
                    innerEndColorArgb = item.innerEndColorArgb,
                    useGradient = item.innerUseGradient,
                    gradientAngleDeg = item.innerGradientAngle,
                    innerAlpha = baseAlpha,
                    dx = dx,
                    dy = dy,
                    blurRadiusPx = item.innerRadius.coerceIn(0f, 120f),
                    chokeFraction = item.innerChoke.coerceIn(0f, 1f),
                    isInteracting = isInteracting,
                    isLowRamMode = isLowRamMode,
                    layer = layer,
                    gradientPattern = item.innerGradientPattern,
                    gradientStops = item.resolvedInnerStops(),
                    startX = item.innerGradientStartX,
                    startY = item.innerGradientStartY,
                    endX = item.innerGradientEndX,
                    endY = item.innerGradientEndY
                )
            }

            if (item.bevelEnabled && !isInteracting) {
                renderVectorBevelPass(drawScope, layer, bounds, warpedShapePath, item)
            }

            if (item.strokeEnabled && item.strokeWidth > 0.5f) {
                val placement = item.resolvedBorderPlacement()
                if (layer.kind == LayerKind.IMAGE) {
                    if (placement == BorderStrokeType.INSIDE ||
                        placement == BorderStrokeType.INNER_BORDER ||
                        placement == BorderStrokeType.INNER_STROKE ||
                        placement == BorderStrokeType.CENTER ||
                        placement == BorderStrokeType.OUTER_STROKE
                    ) {
                        AlphaSilhouetteStyleRenderer.drawImageAlphaContourBorder(
                            drawScope = drawScope,
                            layer = layer,
                            bounds = bounds,
                            item = item,
                            isPostFillPass = true,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode
                        )
                    }
                } else {
                    if (placement == BorderStrokeType.INSIDE ||
                        placement == BorderStrokeType.INNER_BORDER ||
                        placement == BorderStrokeType.INNER_STROKE
                    ) {
                        renderVectorStrokeBorder(drawScope, layer, bounds, warpedShapePath, item)
                    } else if (placement == BorderStrokeType.CENTER || placement == BorderStrokeType.OUTER_STROKE) {
                        // Draw the inner half of the CENTER border on top of the main fill so CENTER straddles the edge
                        drawScope.clipPath(warpedShapePath) {
                            renderVectorStrokeBorder(this, layer, bounds, warpedShapePath, item)
                        }
                    }
                }
            }
        }
    }

    private fun drawSingleDropShadowItem(
        drawScope: DrawScope,
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        item: BorderShadowItem,
        isHollow: Boolean,
        extraSilhouetteExpansionPx: Float,
        isInteracting: Boolean,
        isLowRamMode: Boolean
    ) {
        val pathBounds = ContinuousShadowRenderer.computeExactPathBounds(warpedShapePath, bounds)
        val geomRect = Rect(pathBounds.left, pathBounds.top, pathBounds.right, pathBounds.bottom)
        val baseStroke = if (isHollow) layer.strokeThickness.coerceAtLeast(4f) else 0f

        when (item.shadowType) {
            ShadowTypeMode.LONG_SHADOW -> {
                val lengthPx = (item.longShadowSize.coerceIn(0f, 1f) * 1500f)
                if (lengthPx <= 0.5f) return
                val rad = Math.toRadians(item.longShadowAngle.toDouble())
                val ux = cos(rad).toFloat()
                val uy = sin(rad).toFloat()
                val solidity = item.longShadowSolidity.coerceIn(0f, 1f)
                val fade = item.longShadowFade.coerceIn(0f, 1f)
                val baseAlpha = (item.longShadowAlpha * layer.opacity).coerceIn(0.02f, 1f)
                val stepPx = if (isInteracting || isLowRamMode) 5.5f else 2.5f
                val steps = (lengthPx / stepPx).roundToInt().coerceIn(6, if (isInteracting || isLowRamMode) 48 else 140)
                val longCol = Color(item.longShadowColorArgb.toInt())

                if (layer.kind == LayerKind.IMAGE) {
                    val imgSteps = steps.coerceIn(6, 28)
                    for (s in imgSteps downTo 1) {
                        val t = s.toFloat() / imgSteps.toFloat()
                        val fadeFactor = computeLongShadowFadeFactor(t, fade, item.longShadowFadeType, ux, uy)
                        val sliceAlpha = (baseAlpha * (0.35f + 0.65f * solidity) * fadeFactor).coerceIn(0.01f, 1f)
                        ContinuousShadowRenderer.drawContinuousDropShadow(
                            drawScope = drawScope,
                            bounds = bounds,
                            warpedShapePath = warpedShapePath,
                            shadowColorArgb = item.longShadowColorArgb,
                            shadowAlpha = sliceAlpha,
                            dx = ux * lengthPx * t,
                            dy = uy * lengthPx * t,
                            blurRadiusPx = 0f,
                            spreadPx = extraSilhouetteExpansionPx,
                            edgeHardness = 1f,
                            zoom = 1f,
                            isHollow = isHollow,
                            baseStrokeWidth = baseStroke,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode,
                            layer = layer
                        )
                    }
                } else {
                    for (s in steps downTo 1) {
                        val t = s.toFloat() / steps.toFloat()
                        val fadeFactor = computeLongShadowFadeFactor(t, fade, item.longShadowFadeType, ux, uy)
                        val sliceAlpha = (baseAlpha * (0.25f + 0.75f * solidity) * fadeFactor).coerceIn(0.01f, 1f)
                        val stepColor = longCol.copy(alpha = sliceAlpha)
                        drawScope.withTransform({
                            translate(left = ux * lengthPx * t, top = uy * lengthPx * t)
                        }) {
                            if (extraSilhouetteExpansionPx > 0.5f || isHollow) {
                                drawPath(
                                    path = warpedShapePath,
                                    color = stepColor,
                                    style = Stroke(
                                        width = baseStroke + extraSilhouetteExpansionPx * 2f,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                            if (!isHollow) {
                                drawPath(
                                    path = warpedShapePath,
                                    color = stepColor
                                )
                            }
                        }
                    }
                }
                return
            }

            ShadowTypeMode.RETRO_BLOCK -> {
                val depthPx = item.retroExtrusionDepthPx.coerceIn(1f, 300f)
                val rad = Math.toRadians(item.shadowAngleDegrees.toDouble())
                val ux = cos(rad).toFloat()
                val uy = sin(rad).toFloat()
                val baseAlpha = (item.shadowOpacity * layer.opacity).coerceIn(0.02f, 1f)
                val stepPx = if (isInteracting || isLowRamMode) 3.5f else 1.75f
                val steps = (depthPx / stepPx).roundToInt().coerceIn(4, 120)
                val shadowBrush = buildDirectionalBrush(
                    bounds = geomRect,
                    useGradient = item.shadowUseGradient,
                    startArgb = item.shadowColorArgb,
                    endArgb = item.shadowEndColorArgb,
                    angleDeg = item.shadowGradientAngle,
                    alpha = baseAlpha,
                    pattern = item.shadowGradientPattern,
                    stops = item.resolvedShadowStops(),
                    startX = item.shadowGradientStartX,
                    startY = item.shadowGradientStartY,
                    endX = item.shadowGradientEndX,
                    endY = item.shadowGradientEndY
                )
                val outlineW = item.retroOutlineWidthPx.coerceIn(0f, 20f)
                val outlineCol = Color(item.retroOutlineColorArgb.toInt()).copy(alpha = baseAlpha)

                if (layer.kind == LayerKind.IMAGE) {
                    val imgSteps = steps.coerceIn(4, 24)
                    for (s in imgSteps downTo 1) {
                        val t = s.toFloat() / imgSteps.toFloat()
                        ContinuousShadowRenderer.drawContinuousDropShadow(
                            drawScope = drawScope,
                            bounds = bounds,
                            warpedShapePath = warpedShapePath,
                            shadowColorArgb = item.shadowColorArgb,
                            shadowEndColorArgb = item.shadowEndColorArgb,
                            useGradient = item.shadowUseGradient,
                            gradientAngleDeg = item.shadowGradientAngle,
                            shadowAlpha = baseAlpha,
                            dx = ux * depthPx * t,
                            dy = uy * depthPx * t,
                            blurRadiusPx = 0f,
                            spreadPx = extraSilhouetteExpansionPx + outlineW * 0.5f,
                            edgeHardness = 1f,
                            zoom = 1f,
                            isHollow = isHollow,
                            baseStrokeWidth = baseStroke,
                            isInteracting = isInteracting,
                            isLowRamMode = isLowRamMode,
                            layer = layer,
                            gradientPattern = item.shadowGradientPattern,
                            gradientStops = item.resolvedShadowStops(),
                            startX = item.shadowGradientStartX,
                            startY = item.shadowGradientStartY,
                            endX = item.shadowGradientEndX,
                            endY = item.shadowGradientEndY
                        )
                    }
                } else {
                    for (s in steps downTo 1) {
                        val t = s.toFloat() / steps.toFloat()
                        val ox = ux * depthPx * t
                        val oy = uy * depthPx * t
                        drawScope.withTransform({
                            translate(left = ox, top = oy)
                        }) {
                            if (outlineW > 0.5f && (s == steps || s % 3 == 0)) {
                                drawPath(
                                    path = warpedShapePath,
                                    color = outlineCol,
                                    style = Stroke(
                                        width = baseStroke + (extraSilhouetteExpansionPx + outlineW) * 2f,
                                        cap = StrokeCap.Square,
                                        join = StrokeJoin.Miter
                                    )
                                )
                            }
                            if (extraSilhouetteExpansionPx > 0.5f || isHollow) {
                                drawPath(
                                    path = warpedShapePath,
                                    brush = shadowBrush,
                                    style = Stroke(
                                        width = baseStroke + extraSilhouetteExpansionPx * 2f,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                            if (!isHollow) {
                                drawPath(
                                    path = warpedShapePath,
                                    brush = shadowBrush
                                )
                            }
                        }
                    }
                }
                return
            }

            ShadowTypeMode.PERSPECTIVE_CAST -> {
                val skewX = item.perspectiveSkewX.coerceIn(-2f, 2f)
                val scaleY = item.perspectiveScaleY.coerceIn(0.1f, 2.0f)
                val horizonFade = item.perspectiveHorizonFade.coerceIn(0f, 1f)
                val farBlur = item.perspectiveFarBlurPx.coerceIn(0f, 1150f)
                val baseAlpha = (item.shadowOpacity * layer.opacity).coerceIn(0.02f, 1f)
                val pivotX = geomRect.center.x
                val pivotY = geomRect.bottom

                drawScope.drawIntoCanvas { composeCanvas ->
                    val native = composeCanvas.nativeCanvas
                    native.save()
                    native.translate(pivotX, pivotY)
                    native.skew(skewX, 0f)
                    native.scale(1f, scaleY)
                    native.translate(-pivotX, -pivotY)

                    val startAlpha = (baseAlpha * (1f - horizonFade * 0.85f)).coerceIn(0.02f, 1f)
                    ContinuousShadowRenderer.drawContinuousDropShadow(
                        drawScope = drawScope,
                        bounds = bounds,
                        warpedShapePath = warpedShapePath,
                        shadowColorArgb = item.shadowColorArgb,
                        shadowEndColorArgb = item.shadowEndColorArgb,
                        useGradient = item.shadowUseGradient || horizonFade > 0.01f,
                        gradientAngleDeg = if (item.shadowUseGradient) item.shadowGradientAngle else 90f,
                        shadowAlpha = (baseAlpha + startAlpha) * 0.5f,
                        dx = 0f,
                        dy = 0f,
                        blurRadiusPx = farBlur * 0.65f,
                        spreadPx = extraSilhouetteExpansionPx,
                        edgeHardness = 0.2f,
                        zoom = 1f,
                        isHollow = isHollow,
                        baseStrokeWidth = baseStroke,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode,
                        layer = layer,
                        gradientPattern = if (item.shadowUseGradient) item.shadowGradientPattern else com.zenith.studio.data.models.GradientPattern.LINEAR,
                        gradientStops = if (item.shadowUseGradient) item.resolvedShadowStops() else emptyList(),
                        startX = item.shadowGradientStartX,
                        startY = item.shadowGradientStartY,
                        endX = item.shadowGradientEndX,
                        endY = item.shadowGradientEndY
                    )
                    native.restore()
                }
                return
            }

            ShadowTypeMode.CURVED_PAPER_LIFT -> {
                val bow = item.paperLiftBow.coerceIn(0f, 1f)
                val liftDist = item.paperLiftDistancePx.coerceIn(2f, 120f)
                val cornerBlur = item.paperCornerBlurPx.coerceIn(2f, 1080f)
                val archTightness = item.paperArchTightness.coerceIn(0f, 1f)
                val baseAlpha = (item.shadowOpacity * layer.opacity).coerceIn(0.02f, 1f)

                val leftX = geomRect.left + geomRect.width * 0.04f
                val rightX = geomRect.right - geomRect.width * 0.04f
                val midX = geomRect.center.x
                val baseY = geomRect.bottom - geomRect.height * 0.06f
                val cornerDropY = geomRect.bottom + liftDist
                val centerArchY = geomRect.bottom - liftDist * (0.15f + bow * 0.85f) * (0.4f + archTightness * 0.6f)

                val curvedShadowPath = Path().apply {
                    moveTo(leftX, baseY - geomRect.height * 0.18f)
                    lineTo(rightX, baseY - geomRect.height * 0.18f)
                    lineTo(rightX + liftDist * 0.22f, cornerDropY)
                    quadraticBezierTo(midX, centerArchY, leftX - liftDist * 0.22f, cornerDropY)
                    close()
                }

                drawScope.drawIntoCanvas { composeCanvas ->
                    val native = composeCanvas.nativeCanvas
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        if (item.shadowUseGradient) {
                            color = android.graphics.Color.WHITE
                            shader = buildNativeGradientShader(
                                bounds = geomRect,
                                startArgb = item.shadowColorArgb,
                                endArgb = item.shadowEndColorArgb,
                                angleDeg = item.shadowGradientAngle,
                                alpha = baseAlpha,
                                pattern = item.shadowGradientPattern,
                                stops = item.resolvedShadowStops(),
                                startX = item.shadowGradientStartX,
                                startY = item.shadowGradientStartY,
                                endX = item.shadowGradientEndX,
                                endY = item.shadowGradientEndY
                            )
                        } else {
                            color = item.shadowColorArgb.toInt()
                            alpha = (baseAlpha * 255f).roundToInt().coerceIn(4, 255)
                        }
                        maskFilter = android.graphics.BlurMaskFilter(
                            cornerBlur.coerceIn(2f, 240f),
                            android.graphics.BlurMaskFilter.Blur.NORMAL
                        )
                    }
                    native.drawPath(curvedShadowPath.asAndroidPath(), paint)
                }
                return
            }

            ShadowTypeMode.SMOOTH_MULTI_ELEVATION -> {
                val z = item.elevationLevelDp.coerceIn(1f, 64f)
                val rad = Math.toRadians(item.shadowAngleDegrees.toDouble())
                val ux = cos(rad).toFloat()
                val uy = sin(rad).toFloat()
                val softness = item.ambientSoftness.coerceIn(0.1f, 2f)
                val umbra = item.keyUmbraDarkness.coerceIn(0.05f, 1f)
                val baseAlpha = (item.shadowOpacity * layer.opacity).coerceIn(0.05f, 1f)

                val passes = listOf(
                    Triple(z * 0.18f, z * 0.28f * softness, baseAlpha * 0.42f * umbra),
                    Triple(z * 0.52f, z * 0.82f * softness, baseAlpha * 0.32f * umbra),
                    Triple(z * 0.95f, z * 1.60f * softness, baseAlpha * 0.24f),
                    Triple(z * 1.45f, z * 2.40f * softness, baseAlpha * 0.15f)
                )
                for ((dist, blur, passAlpha) in passes) {
                    ContinuousShadowRenderer.drawContinuousDropShadow(
                        drawScope = drawScope,
                        bounds = bounds,
                        warpedShapePath = warpedShapePath,
                        shadowColorArgb = item.shadowColorArgb,
                        shadowEndColorArgb = item.shadowEndColorArgb,
                        useGradient = item.shadowUseGradient,
                        gradientAngleDeg = item.shadowGradientAngle,
                        shadowAlpha = passAlpha.coerceIn(0.01f, 1f),
                        dx = ux * dist,
                        dy = uy * dist,
                        blurRadiusPx = blur.coerceIn(1f, 360f),
                        spreadPx = extraSilhouetteExpansionPx,
                        edgeHardness = 0f,
                        zoom = 1f,
                        isHollow = isHollow,
                        baseStrokeWidth = baseStroke,
                        isInteracting = isInteracting,
                        isLowRamMode = isLowRamMode,
                        layer = layer,
                        gradientPattern = item.shadowGradientPattern,
                        gradientStops = item.resolvedShadowStops(),
                        startX = item.shadowGradientStartX,
                        startY = item.shadowGradientStartY,
                        endX = item.shadowGradientEndX,
                        endY = item.shadowGradientEndY
                    )
                }
                return
            }

            ShadowTypeMode.DROP_SHADOW, ShadowTypeMode.INNER_SHADOW -> Unit
        }

        val rad = Math.toRadians(item.shadowAngleDegrees.toDouble())
        val dx = cos(rad).toFloat() * item.shadowDistancePx
        val dy = sin(rad).toFloat() * item.shadowDistancePx
        val zoom = item.shadowScaleZoom.coerceIn(0.5f, 2.0f)
        val spreadPx = item.shadowSpread.coerceIn(0f, 1f) * 28f + extraSilhouetteExpansionPx
        val blurPx = item.shadowRadius.coerceIn(0f, 1500f)
        val hardness = item.shadowEdgeHardness.coerceIn(0f, 1f)
        val baseAlpha = (item.shadowOpacity * layer.opacity).coerceIn(0f, 1f)

        if (blurPx > 0.5f || layer.kind == LayerKind.IMAGE) {
            ContinuousShadowRenderer.drawContinuousDropShadow(
                drawScope = drawScope,
                bounds = bounds,
                warpedShapePath = warpedShapePath,
                shadowColorArgb = item.shadowColorArgb,
                shadowEndColorArgb = item.shadowEndColorArgb,
                useGradient = item.shadowUseGradient,
                gradientAngleDeg = item.shadowGradientAngle,
                shadowAlpha = baseAlpha,
                dx = dx,
                dy = dy,
                blurRadiusPx = blurPx,
                spreadPx = spreadPx,
                edgeHardness = hardness,
                zoom = zoom,
                isHollow = isHollow,
                baseStrokeWidth = baseStroke,
                isInteracting = isInteracting,
                isLowRamMode = isLowRamMode,
                layer = layer,
                gradientPattern = item.shadowGradientPattern,
                gradientStops = item.resolvedShadowStops(),
                startX = item.shadowGradientStartX,
                startY = item.shadowGradientStartY,
                endX = item.shadowGradientEndX,
                endY = item.shadowGradientEndY
            )
        } else {
            val shadowBrush = buildDirectionalBrush(
                bounds = geomRect,
                useGradient = item.shadowUseGradient,
                startArgb = item.shadowColorArgb,
                endArgb = item.shadowEndColorArgb,
                angleDeg = item.shadowGradientAngle,
                alpha = baseAlpha,
                pattern = item.shadowGradientPattern,
                stops = item.resolvedShadowStops(),
                startX = item.shadowGradientStartX,
                startY = item.shadowGradientStartY,
                endX = item.shadowGradientEndX,
                endY = item.shadowGradientEndY
            )
            drawScope.withTransform({
                translate(left = dx, top = dy)
                scale(scaleX = zoom, scaleY = zoom, pivot = geomRect.center)
            }) {
                if (spreadPx > 0.5f || isHollow) {
                    drawPath(
                        path = warpedShapePath,
                        brush = shadowBrush,
                        alpha = baseAlpha.coerceIn(0.02f, 1f),
                        style = Stroke(width = baseStroke + spreadPx * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                if (!isHollow) {
                    drawPath(
                        path = warpedShapePath,
                        brush = shadowBrush,
                        alpha = baseAlpha.coerceIn(0.02f, 1f)
                    )
                }
            }
        }
    }

    internal fun computeLongShadowFadeFactor(
        t: Float,
        fade: Float,
        fadeType: LongShadowFadeType,
        ux: Float,
        uy: Float
    ): Float {
        if (fade <= 0.001f) return 1f
        val clampedT = t.coerceIn(0f, 1f)
        return when (fadeType) {
            LongShadowFadeType.EXACT -> (1f - clampedT * fade).coerceIn(0f, 1f)
            LongShadowFadeType.ANGLE -> (1f - clampedT.pow(1.45f) * fade).coerceIn(0f, 1f)
            LongShadowFadeType.X_AXIS -> (1f - clampedT * abs(ux).coerceAtLeast(0.25f) * fade).coerceIn(0f, 1f)
            LongShadowFadeType.Y_AXIS -> (1f - clampedT * abs(uy).coerceAtLeast(0.25f) * fade).coerceIn(0f, 1f)
        }
    }

    private fun renderVectorBevelPass(
        drawScope: DrawScope,
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        item: BorderShadowItem
    ) {
        val renderCtx = com.zenith.studio.domain.rendering.CanvasRenderContextHolder.current()
        val pathBounds = ContinuousShadowRenderer.computeExactPathBounds(warpedShapePath, bounds)
        val geomW = pathBounds.width().coerceAtLeast(8f)
        val geomH = pathBounds.height().coerceAtLeast(8f)
        val bevelSizeLogical = (4f + (item.bevelDepth / 100f) * 14f).coerceIn(3f, 24f)
        val bleedPad = (bevelSizeLogical * 1.6f).coerceIn(6f, 40f)
        val paddedW = geomW + bleedPad * 2f
        val paddedH = geomH + bleedPad * 2f
        val maxSideCap = if (renderCtx.isExport) 2048f else 1024f
        val desiredScale = renderCtx.scale.coerceIn(0.5f, 4f)
        val effectiveScale = kotlin.math.min(desiredScale, maxSideCap / kotlin.math.max(paddedW, paddedH).coerceAtLeast(1f))
            .coerceIn(0.25f, 4f)
        val w = (paddedW * effectiveScale).roundToInt().coerceIn(24, maxSideCap.toInt())
        val h = (paddedH * effectiveScale).roundToInt().coerceIn(24, maxSideCap.toInt())
        val silBmp = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        silBmp.eraseColor(android.graphics.Color.TRANSPARENT)
        var overlayBmp: Bitmap? = null
        try {
            val c = AndroidCanvas(silBmp)
            c.scale(w / paddedW, h / paddedH)
            c.translate(-(pathBounds.left - bleedPad), -(pathBounds.top - bleedPad))
            val fillPaint = com.zenith.studio.domain.rendering.ComposePaintCache.bevelFillPaint.apply {
                color = android.graphics.Color.WHITE
                alpha = 255
                style = Paint.Style.FILL
            }
            c.drawPath(warpedShapePath.asAndroidPath(), fillPaint)

            val actualPixelScale = w / paddedW
            overlayBmp = SmoothBevelEngine.renderSmoothBevelOverlayBitmap(
                silhouetteBitmap = silBmp,
                depth = (item.bevelDepth / 25f).coerceIn(0.4f, 6f),
                sizeLogicalPx = bevelSizeLogical,
                pixelScale = actualPixelScale,
                angleDeg = item.shadowAngleDegrees,
                altitudeDeg = 42f,
                highlightColorArgb = android.graphics.Color.WHITE,
                shadowColorArgb = android.graphics.Color.BLACK,
                highlightStrength = (0.68f * layer.opacity).coerceIn(0f, 1f),
                shadowStrength = (0.48f * layer.opacity).coerceIn(0f, 0.72f),
                shininess = 18f
            )

            drawScope.drawIntoCanvas { composeCanvas ->
                composeCanvas.save()
                composeCanvas.clipPath(warpedShapePath)
                val bevelRect = com.zenith.studio.domain.rendering.ComposePaintCache.reusableDstRectF.apply {
                    set(
                        pathBounds.left - bleedPad,
                        pathBounds.top - bleedPad,
                        pathBounds.right + bleedPad,
                        pathBounds.bottom + bleedPad
                    )
                }
                val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                composeCanvas.nativeCanvas.drawBitmap(overlayBmp, null, bevelRect, drawPaint)
                composeCanvas.restore()
            }
        } finally {
            overlayBmp?.let { TexturePool.releaseBitmap(it) }
            TexturePool.releaseBitmap(silBmp)
        }
    }

    private fun renderVectorStrokeBorder(
        drawScope: DrawScope,
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        item: BorderShadowItem
    ) {
        val pathBounds = ContinuousShadowRenderer.computeExactPathBounds(warpedShapePath, bounds)
        val geomRect = Rect(pathBounds.left, pathBounds.top, pathBounds.right, pathBounds.bottom)
        val baseAlpha = (item.strokeOpacity * layer.opacity).coerceIn(0f, 1f)
        val borderBrush = buildDirectionalBrush(
            bounds = geomRect,
            useGradient = item.strokeUseGradient,
            startArgb = item.strokeColorArgb,
            endArgb = item.strokeEndColorArgb,
            angleDeg = item.strokeGradientAngle,
            alpha = baseAlpha,
            pattern = item.strokeGradientPattern,
            stops = item.resolvedStrokeStops(),
            startX = item.strokeGradientStartX,
            startY = item.strokeGradientStartY,
            endX = item.strokeGradientEndX,
            endY = item.strokeGradientEndY
        )
        val dashEffect = if (item.dashLength > 0.5f && item.dashGap > 0.5f) {
            PathEffect.dashPathEffect(floatArrayOf(item.dashLength, item.dashGap), 0f)
        } else null
        val cornerEffect = if (item.borderCornerRadius > 0.5f) {
            PathEffect.cornerPathEffect(item.borderCornerRadius.coerceIn(0.5f, 100f))
        } else null
        val combinedPathEffect = when {
            dashEffect != null && cornerEffect != null -> PathEffect.chainPathEffect(dashEffect, cornerEffect)
            dashEffect != null -> dashEffect
            else -> cornerEffect
        }
        val capStyle = when (item.strokeCapStyle) {
            0 -> StrokeCap.Butt
            2 -> StrokeCap.Square
            else -> StrokeCap.Round
        }
        val joinStyle = when {
            item.borderCornerRadius > 0.5f -> StrokeJoin.Round
            item.strokeJoinStyle == 0 -> StrokeJoin.Miter
            item.strokeJoinStyle == 2 -> StrokeJoin.Bevel
            else -> StrokeJoin.Round
        }

        val customPath = if (
            layer.kind == LayerKind.SHAPE &&
            layer.effectiveShapeId() == "smart_rectangle" &&
            item.borderCornerRadius > 0.5f &&
            (layer.resolvedShapeParams()["cornerRadius"] ?: 0f) <= 0.5f
        ) {
            val overridden = layer.copy(
                shapeParams = layer.resolvedShapeParams() + ("cornerRadius" to item.borderCornerRadius.coerceIn(0f, 100f))
            )
            val raw = BezierUtils.buildLayerShapePath(overridden, bounds)
            PerspectiveMath.applyPerspectiveToPath(raw, bounds, layer.transform.perspective)
        } else {
            warpedShapePath
        }

        val trimStart = item.strokeTrimStart.coerceIn(0f, 1f)
        val trimEnd = item.strokeTrimEnd.coerceIn(0f, 1f)
        val trimOffset = item.strokeTrimOffset
        // Strict safe trim: if Trim End <= Trim Start, skip rendering completely (never wrap-around or draw full contour!)
        if (trimEnd <= trimStart + 0.0005f) return

        val hasTrim = trimStart > 0.001f || trimEnd < 0.999f || kotlin.math.abs(trimOffset) > 0.001f
        val strokePath = if (hasTrim) {
            val trimmed = extractTrimmedPath(
                sourcePath = customPath.asAndroidPath(),
                trimStart = trimStart,
                trimEnd = trimEnd,
                trimOffset = trimOffset
            ) ?: return
            trimmed.asComposePath()
        } else {
            customPath
        }

        val hasOffset = kotlin.math.abs(item.borderOffsetX) > 0.05f || kotlin.math.abs(item.borderOffsetY) > 0.05f
        val maskByGradientAlpha = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.hasTranslucentGradient(layer)
        val pad = (item.strokeWidth * 2f + max(kotlin.math.abs(item.borderOffsetX), kotlin.math.abs(item.borderOffsetY)) + 16f).coerceAtLeast(16f)

        val drawBorderBlock: DrawScope.() -> Unit = {
            val renderTranslated: DrawScope.() -> Unit = {
                when (item.resolvedBorderPlacement()) {
                    BorderStrokeType.INSIDE, BorderStrokeType.INNER_BORDER, BorderStrokeType.INNER_STROKE -> {
                        if (hasOffset) {
                            drawPath(
                                path = strokePath,
                                brush = borderBrush,
                                alpha = baseAlpha,
                                style = Stroke(
                                    width = item.strokeWidth.coerceAtLeast(1f),
                                    cap = capStyle,
                                    join = joinStyle,
                                    pathEffect = combinedPathEffect
                                )
                            )
                        } else {
                            clipPath(customPath) {
                                drawPath(
                                    path = strokePath,
                                    brush = borderBrush,
                                    alpha = baseAlpha,
                                    style = Stroke(
                                        width = (item.strokeWidth * 2f).coerceAtLeast(1f),
                                        cap = capStyle,
                                        join = joinStyle,
                                        pathEffect = combinedPathEffect
                                    )
                                )
                            }
                        }
                    }
                    BorderStrokeType.OUTSIDE, BorderStrokeType.OUTER_BORDER -> {
                        if (hasOffset) {
                            // Drawn behind the main fill at exact shifted coordinates so even a 1px offset border is crisp & visible
                            drawPath(
                                path = strokePath,
                                brush = borderBrush,
                                alpha = baseAlpha,
                                style = Stroke(
                                    width = item.strokeWidth.coerceAtLeast(1f),
                                    cap = capStyle,
                                    join = joinStyle,
                                    pathEffect = combinedPathEffect
                                )
                            )
                        } else {
                            clipPath(customPath, clipOp = ClipOp.Difference) {
                                drawPath(
                                    path = strokePath,
                                    brush = borderBrush,
                                    alpha = baseAlpha,
                                    style = Stroke(
                                        width = (item.strokeWidth * 2f).coerceAtLeast(1f),
                                        cap = capStyle,
                                        join = joinStyle,
                                        pathEffect = combinedPathEffect
                                    )
                                )
                            }
                        }
                    }
                    BorderStrokeType.CENTER, BorderStrokeType.OUTER_STROKE -> {
                        drawPath(
                            path = strokePath,
                            brush = borderBrush,
                            alpha = baseAlpha,
                            style = Stroke(
                                width = item.strokeWidth.coerceAtLeast(1f),
                                cap = capStyle,
                                join = joinStyle,
                                pathEffect = combinedPathEffect
                            )
                        )
                    }
                }
            }
            if (hasOffset) {
                withTransform({
                    translate(left = item.borderOffsetX, top = item.borderOffsetY)
                }) {
                    renderTranslated()
                }
            } else {
                renderTranslated()
            }
        }

        if (maskByGradientAlpha) {
            drawScope.drawIntoCanvas { composeCanvas ->
                val native = composeCanvas.nativeCanvas
                val saveCount = native.saveLayer(
                    geomRect.left - pad,
                    geomRect.top - pad,
                    geomRect.right + pad,
                    geomRect.bottom + pad,
                    null
                )
                drawScope.drawBorderBlock()
                com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.applyGradientAlphaMaskToCanvas(
                    nativeCanvas = native,
                    layer = layer,
                    bounds = bounds,
                    drawRectLeft = geomRect.left - pad,
                    drawRectTop = geomRect.top - pad,
                    drawRectRight = geomRect.right + pad,
                    drawRectBottom = geomRect.bottom + pad
                )
                native.restoreToCount(saveCount)
            }
        } else {
            drawScope.drawBorderBlock()
        }
    }

    /**
     * Pure, safe contour trim extractor:
     * - Clamps `trimStart` and `trimEnd` into `[0f, 1f]`.
     * - Returns `null` when `trimEnd <= trimStart` or the resolved visible length is `< 0.5f` px
     *   so inverted/zero-length trims NEVER wrap around or render corrupted strokes.
     * - Supports normalized `trimOffset` wrapping seamlessly when `trimEnd > trimStart`.
     */
    fun computeSafeTrimNormalizedSpan(trimStart: Float, trimEnd: Float): Float {
        val s = trimStart.coerceIn(0f, 1f)
        val e = trimEnd.coerceIn(0f, 1f)
        return if (e <= s + 0.0005f) 0f else (e - s)
    }

    fun extractTrimmedPath(
        sourcePath: android.graphics.Path,
        trimStart: Float,
        trimEnd: Float,
        trimOffset: Float = 0f
    ): android.graphics.Path? {
        val span = computeSafeTrimNormalizedSpan(trimStart, trimEnd)
        if (span <= 0f) return null
        val s = trimStart.coerceIn(0f, 1f)
        val off = ((trimOffset % 1f) + 1f) % 1f
        val shiftedStart = (s + off) % 1f
        val shiftedEnd = shiftedStart + span

        val pm = android.graphics.PathMeasure(sourcePath, false)
        val trimmedAndroid = android.graphics.Path()
        var drewAny = false
        do {
            val len = pm.length
            val visibleLen = span * len
            if (len > 0.5f && visibleLen >= 0.5f) {
                if (shiftedEnd <= 1f + 0.0001f) {
                    if (pm.getSegment(len * shiftedStart, len * shiftedEnd.coerceAtMost(1f), trimmedAndroid, true)) {
                        drewAny = true
                    }
                } else {
                    val seg1 = pm.getSegment(len * shiftedStart, len, trimmedAndroid, true)
                    val wrapEnd = (shiftedEnd - 1f).coerceIn(0f, 1f)
                    val seg2 = if (wrapEnd * len >= 0.5f) {
                        pm.getSegment(0f, len * wrapEnd, trimmedAndroid, true)
                    } else false
                    if (seg1 || seg2) drewAny = true
                }
            }
        } while (pm.nextContour())
        return if (drewAny) trimmedAndroid else null
    }

    /**
     * Builds a sanitized, strictly monotonic stop array `(colors, positions)` for Android hardware Shaders
     * (`LinearGradient`, `RadialGradient`, `SweepGradient`) so duplicate or out-of-order stop positions
     * never stall or crash Skia/HWUI.
     */
    internal fun buildSanitizedColorsAndPositions(
        startArgb: Long,
        endArgb: Long,
        alpha: Float,
        stops: List<com.zenith.studio.data.models.GradientStop>
    ): Pair<IntArray, FloatArray> {
        val clampedAlpha = if (alpha.isFinite()) alpha.coerceIn(0f, 1f) else 1f
        val alphaByte = (clampedAlpha * 255f).roundToInt().coerceIn(0, 255)
        val sortedStops = if (stops.size >= 2) {
            stops.sortedBy { if (it.position.isFinite()) it.position else 0f }
        } else {
            listOf(
                com.zenith.studio.data.models.GradientStop(0f, startArgb),
                com.zenith.studio.data.models.GradientStop(1f, endArgb)
            )
        }
        val count = sortedStops.size.coerceAtLeast(2)
        val baseColors = IntArray(count) { i ->
            val raw = sortedStops[i].colorArgb.toInt()
            val stopA = (raw ushr 24) and 0xFF
            val effA = if (stopA == 0) alphaByte else ((stopA * alphaByte) / 255).coerceIn(0, 255)
            (effA shl 24) or (raw and 0x00FFFFFF)
        }
        val basePos = FloatArray(count)
        for (i in 0 until count) {
            val rawPos = when (i) {
                0 -> 0f
                count - 1 -> 1f
                else -> {
                    val p = sortedStops[i].position
                    if (p.isFinite()) p.coerceIn(0.001f, 0.999f) else (i.toFloat() / (count - 1).toFloat())
                }
            }
            basePos[i] = if (i == 0) {
                0f
            } else {
                max(rawPos, basePos[i - 1] + 0.0005f).coerceAtMost(if (i == count - 1) 1f else 0.999f)
            }
        }
        basePos[0] = 0f
        basePos[count - 1] = 1f
        return baseColors to basePos
    }

    /**
     * Unified, zero-freeze native Android [android.graphics.Shader] builder for Borders and Shadows
     * supporting all 6 gradient patterns (`LINEAR`, `REFLECTED`, `RADIAL`, `DIAMOND`, `SWEEP`, `CONCENTRIC`).
     */
    fun buildNativeGradientShader(
        bounds: Rect,
        startArgb: Long,
        endArgb: Long,
        angleDeg: Float,
        alpha: Float,
        pattern: com.zenith.studio.data.models.GradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
        stops: List<com.zenith.studio.data.models.GradientStop> = emptyList(),
        startX: Float = 0.15f,
        startY: Float = 0.15f,
        endX: Float = 0.85f,
        endY: Float = 0.85f
    ): android.graphics.Shader {
        val (baseColors, basePos) = buildSanitizedColorsAndPositions(
            startArgb = startArgb,
            endArgb = endArgb,
            alpha = alpha,
            stops = stops
        )
        val safeW = if (bounds.width.isFinite() && bounds.width > 1f) bounds.width else 64f
        val safeH = if (bounds.height.isFinite() && bounds.height > 1f) bounds.height else 64f
        val safeLeft = if (bounds.left.isFinite()) bounds.left else 0f
        val safeTop = if (bounds.top.isFinite()) bounds.top else 0f
        val sx = if (startX.isFinite()) startX.coerceIn(-10f, 10f) else 0.15f
        val sy = if (startY.isFinite()) startY.coerceIn(-10f, 10f) else 0.15f
        val ex = if (endX.isFinite()) endX.coerceIn(-10f, 10f) else 0.85f
        val ey = if (endY.isFinite()) endY.coerceIn(-10f, 10f) else 0.85f

        val p0 = Offset(safeLeft + safeW * sx, safeTop + safeH * sy)
        val rawP1 = Offset(safeLeft + safeW * ex, safeTop + safeH * ey)
        val dx = rawP1.x - p0.x
        val dy = rawP1.y - p0.y
        val rawDist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val handleDist = if (rawDist.isFinite() && rawDist >= 8f) rawDist else max(safeW, safeH) * 0.35f
        val p1 = if (rawDist < 8f || !rawDist.isFinite()) {
            val safeAng = if (angleDeg.isFinite()) angleDeg else 45f
            val rad = Math.toRadians(safeAng.toDouble())
            Offset(
                p0.x + cos(rad).toFloat() * handleDist,
                p0.y + sin(rad).toFloat() * handleDist
            )
        } else {
            rawP1
        }
        val handleAngleDeg = if (rawDist >= 8f && rawDist.isFinite()) {
            Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
        } else {
            if (angleDeg.isFinite()) angleDeg else 45f
        }

        return when (pattern) {
            com.zenith.studio.data.models.GradientPattern.LINEAR -> {
                android.graphics.LinearGradient(
                    p0.x, p0.y, p1.x, p1.y,
                    baseColors, basePos,
                    android.graphics.Shader.TileMode.CLAMP
                )
            }
            com.zenith.studio.data.models.GradientPattern.REFLECTED -> {
                val midX = p0.x + (p1.x - p0.x) * 0.5f
                val midY = p0.y + (p1.y - p0.y) * 0.5f
                val midDist = kotlin.math.hypot((midX - p0.x).toDouble(), (midY - p0.y).toDouble())
                android.graphics.LinearGradient(
                    p0.x, p0.y,
                    if (midDist < 4.0) p0.x + 8f else midX,
                    if (midDist < 4.0) p0.y + 8f else midY,
                    baseColors, basePos,
                    android.graphics.Shader.TileMode.MIRROR
                )
            }
            com.zenith.studio.data.models.GradientPattern.RADIAL -> {
                val radius = max(handleDist, max(safeW, safeH) * 0.18f).coerceAtLeast(12f)
                android.graphics.RadialGradient(
                    p0.x, p0.y, radius,
                    baseColors, basePos,
                    android.graphics.Shader.TileMode.CLAMP
                )
            }
            com.zenith.studio.data.models.GradientPattern.DIAMOND -> {
                val radius = max(handleDist, max(safeW, safeH) * 0.22f).coerceAtLeast(12f)
                buildDiamondBitmapShader(
                    centerX = p0.x,
                    centerY = p0.y,
                    radius = radius,
                    angleDeg = handleAngleDeg,
                    colors = baseColors,
                    positions = basePos
                )
            }
            com.zenith.studio.data.models.GradientPattern.SWEEP,
            com.zenith.studio.data.models.GradientPattern.SPIRAL -> {
                val n = baseColors.size + 1
                val cList = IntArray(n)
                val pList = FloatArray(n)
                for (i in baseColors.indices) {
                    cList[i] = baseColors[i]
                    val scaled = (basePos[i] * 0.96f).coerceIn(0f, 0.96f)
                    pList[i] = if (i == 0) 0f else max(scaled, pList[i - 1] + 0.0005f).coerceAtMost(0.96f)
                }
                cList[n - 1] = baseColors.first()
                pList[n - 1] = 1f
                android.graphics.SweepGradient(p0.x, p0.y, cList, pList).apply {
                    val m = scratchShaderMatrixTl.get()!!
                    m.setRotate(handleAngleDeg, p0.x, p0.y)
                    setLocalMatrix(m)
                }
            }
            com.zenith.studio.data.models.GradientPattern.CONCENTRIC -> {
                val forwardAndBack = baseColors.toList() + baseColors.reversed().drop(1)
                val twoCycle = forwardAndBack + forwardAndBack.drop(1)
                val n = twoCycle.size.coerceAtLeast(2)
                val pList = FloatArray(n) { i -> i.toFloat() / (n - 1).toFloat() }
                android.graphics.SweepGradient(p0.x, p0.y, twoCycle.toIntArray(), pList).apply {
                    val m = scratchShaderMatrixTl.get()!!
                    m.setRotate(handleAngleDeg, p0.x, p0.y)
                    setLocalMatrix(m)
                }
            }
        }
    }

    fun buildDirectionalBrush(
        bounds: Rect,
        useGradient: Boolean,
        startArgb: Long,
        endArgb: Long,
        angleDeg: Float,
        alpha: Float,
        pattern: com.zenith.studio.data.models.GradientPattern = com.zenith.studio.data.models.GradientPattern.LINEAR,
        stops: List<com.zenith.studio.data.models.GradientStop> = emptyList(),
        startX: Float = 0.15f,
        startY: Float = 0.15f,
        endX: Float = 0.85f,
        endY: Float = 0.85f
    ): Brush {
        val clampedAlpha = if (alpha.isFinite()) alpha.coerceIn(0f, 1f) else 1f
        val c1 = Color(startArgb.toInt()).copy(alpha = clampedAlpha)
        if (!useGradient) {
            return Brush.linearGradient(colors = listOf(c1, c1))
        }
        val nativeShader = buildNativeGradientShader(
            bounds = bounds,
            startArgb = startArgb,
            endArgb = endArgb,
            angleDeg = angleDeg,
            alpha = clampedAlpha,
            pattern = pattern,
            stops = stops,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY
        )
        return androidx.compose.ui.graphics.ShaderBrush(nativeShader)
    }

    private const val DIAMOND_LUT_SIZE = 64
    private val diamondLutCache = android.util.LruCache<Int, Bitmap>(24)
    private val scratchShaderMatrixTl = ThreadLocal.withInitial { android.graphics.Matrix() }

    internal fun buildDiamondBitmapShader(
        centerX: Float,
        centerY: Float,
        radius: Float,
        angleDeg: Float,
        colors: IntArray,
        positions: FloatArray
    ): android.graphics.Shader {
        val lutSize = DIAMOND_LUT_SIZE
        val half = lutSize * 0.5f
        val cacheKey = colors.contentHashCode() * 31 + positions.contentHashCode()
        var bmp = synchronized(diamondLutCache) { diamondLutCache.get(cacheKey) }
        if (bmp == null || bmp.isRecycled) {
            val created = Bitmap.createBitmap(lutSize, lutSize, Bitmap.Config.ARGB_8888)
            val px = IntArray(lutSize * lutSize)
            val ramp = IntArray(256) { idx ->
                sampleMultiStopColor(idx / 255f, colors, positions)
            }
            for (y in 0 until lutSize) {
                val dy = abs(y + 0.5f - half) / half
                val row = y * lutSize
                for (x in 0 until lutSize) {
                    val dx = abs(x + 0.5f - half) / half
                    val d = (dx + dy).coerceAtMost(2f)
                    val t = if (d <= 1f) d else (2f - d)
                    px[row + x] = ramp[(t * 255f).roundToInt().coerceIn(0, 255)]
                }
            }
            created.setPixels(px, 0, lutSize, 0, 0, lutSize, lutSize)
            synchronized(diamondLutCache) {
                diamondLutCache.put(cacheKey, created)
            }
            bmp = created
        }
        val shader = android.graphics.BitmapShader(
            bmp,
            android.graphics.Shader.TileMode.MIRROR,
            android.graphics.Shader.TileMode.MIRROR
        )
        val safeRadius = if (radius.isFinite() && radius >= 8f) radius else 32f
        val scale = safeRadius / half
        val matrix = scratchShaderMatrixTl.get()!!
        matrix.setTranslate(-half, -half)
        matrix.postScale(scale, scale)
        matrix.postRotate(if (angleDeg.isFinite()) angleDeg else 0f)
        matrix.postTranslate(
            if (centerX.isFinite()) centerX else 0f,
            if (centerY.isFinite()) centerY else 0f
        )
        shader.setLocalMatrix(matrix)
        return shader
    }

    private fun sampleMultiStopColor(t: Float, colors: IntArray, positions: FloatArray): Int {
        if (colors.isEmpty()) return android.graphics.Color.WHITE
        if (colors.size == 1 || t <= positions.first()) return colors.first()
        if (t >= positions.last()) return colors.last()
        for (i in 0 until colors.size - 1) {
            val p0 = positions[i]
            val p1 = positions[i + 1]
            if (t in p0..p1) {
                val span = (p1 - p0).coerceAtLeast(0.0001f)
                val f = ((t - p0) / span).coerceIn(0f, 1f)
                val c0 = colors[i]
                val c1 = colors[i + 1]
                val a = (((c0 ushr 24) and 0xFF) + ((((c1 ushr 24) and 0xFF) - ((c0 ushr 24) and 0xFF)) * f)).roundToInt().coerceIn(0, 255)
                val r = (((c0 shr 16) and 0xFF) + ((((c1 shr 16) and 0xFF) - ((c0 shr 16) and 0xFF)) * f)).roundToInt().coerceIn(0, 255)
                val g = (((c0 shr 8) and 0xFF) + ((((c1 shr 8) and 0xFF) - ((c0 shr 8) and 0xFF)) * f)).roundToInt().coerceIn(0, 255)
                val b = ((c0 and 0xFF) + (((c1 and 0xFF) - (c0 and 0xFF)) * f)).roundToInt().coerceIn(0, 255)
                return (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return colors.last()
    }
}
