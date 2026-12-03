package com.zenith.studio.domain.rendering

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.zenith.studio.data.models.BrushCatalog
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.RasterBrushStroke
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.rendering.FreehandRibbonAndDispersionRenderer.drawArcLengthStampedStroke
import com.zenith.studio.domain.rendering.FreehandRibbonAndDispersionRenderer.drawCalligraphyRibbon
import com.zenith.studio.domain.rendering.FreehandRibbonAndDispersionRenderer.drawStochasticPolarDispersion
import com.zenith.studio.domain.rendering.FreehandRibbonAndDispersionRenderer.drawVelocityTaperedStroke
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Freehand Brush & Eraser Engine Coordinator with Pre-Baked Stamp Tip Cache (`brushTipCache`).
 * Delegates spline math to [FreehandSplineMath] and ribbon/dispersion rendering to
 * [FreehandRibbonAndDispersionRenderer].
 */
object FreehandBrushEngine {

    private val dstOutLayerPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }

    private val dstInMaskPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    fun stabilizeTouchPoint(rawPt: Vec2, existingPoints: List<Vec2>, smoothness: Float): Vec2 =
        FreehandSplineMath.stabilizeTouchPoint(rawPt, existingPoints, smoothness)

    fun predictSubFrameTip(points: List<Vec2>, smoothness: Float = 0.35f): List<Vec2> =
        FreehandSplineMath.predictSubFrameTip(points, smoothness)

    fun buildSmoothedPath(points: List<Vec2>, smoothness: Float): Path =
        FreehandSplineMath.buildSmoothedPath(points, smoothness)

    fun evalCatmullRomPoint(p0: Vec2, p1: Vec2, p2: Vec2, p3: Vec2, t: Float): Vec2 =
        FreehandSplineMath.evalCatmullRomPoint(p0, p1, p2, p3, t)

    fun sampleSplineByArcLength(
        points: List<Vec2>,
        brushRadius: Float,
        spacingFactor: Float,
        smoothness: Float = 0.35f
    ): List<SplineSamplePoint> =
        FreehandSplineMath.sampleSplineByArcLength(points, brushRadius, spacingFactor, smoothness)

    fun smoothPoints(points: List<Vec2>, smoothness: Float): List<Vec2> =
        FreehandSplineMath.smoothPoints(points, smoothness)

    fun simplifyPointsRDP(points: List<Vec2>, epsilon: Float = 1.65f): List<Vec2> =
        FreehandSplineMath.simplifyPointsRDP(points, epsilon)

    fun DrawScope.drawScratchpadStroke(
        stroke: RasterBrushStroke,
        @Suppress("UNUSED_PARAMETER") artboardBgColor: Color,
        artboardWidth: Int = 1080,
        artboardHeight: Int = 1350
    ) {
        val isEraser = stroke.isEraser || stroke.brushPresetId == 40 || stroke.brushPresetId == 43
        if (isEraser) {
            drawEraserStrokeMask(stroke.copy(isEraser = true), offsetX = 0f, offsetY = 0f)
            return
        }
        val pts = stroke.points
        if (pts.isEmpty()) return

        // High-performance single-stroke LUT path for ibisPaint Airbrushes & Soft Round (1px..1000px)
        if (RasterTileBrushEngine.isAirbrushOrSoftRasterPreset(stroke.brushPresetId, stroke.hardness, isEraser = false)) {
            RasterTileBrushEngine.drawStrokeOntoCanvas(
                targetCanvas = drawContext.canvas.nativeCanvas,
                stroke = stroke,
                scale = 1f
            )
            return
        }

        val c = Color(stroke.colorArgb.toInt())
        val baseColor = c.copy(alpha = (c.alpha * stroke.opacity).coerceIn(0.04f, 1f))

        if (pts.size <= 6) {
            val predictedPts = predictSubFrameTip(pts, stroke.smoothness)
            drawSingleRasterStroke(stroke.copy(points = predictedPts), baseColor)
            return
        }

        LayerBitmapCacheManager.drawIncrementalScratchpadBuffer(
            drawScope = this,
            artboardWidth = artboardWidth,
            artboardHeight = artboardHeight,
            strokeId = "${stroke.id}_${stroke.brushPresetId}_${stroke.strokeWidth.toInt()}_${stroke.colorArgb}",
            totalPointsCount = pts.size,
            drawSegmentRange = { startIdx, endIdx ->
                val windowStart = (startIdx - 3).coerceAtLeast(0)
                val subPoints = pts.subList(windowStart, (endIdx + 1).coerceAtMost(pts.size))
                drawSingleRasterStroke(
                    stroke = stroke.copy(points = subPoints),
                    color = baseColor,
                    isIncrementalChunk = true
                )
            }
        )

        val tipWindow = pts.subList((pts.size - 4).coerceAtLeast(0), pts.size)
        val predictedTip = predictSubFrameTip(tipWindow, stroke.smoothness)
        if (predictedTip.size > tipWindow.size) {
            val tailPair = predictedTip.subList(predictedTip.size - 3, predictedTip.size)
            drawSingleRasterStroke(
                stroke = stroke.copy(points = tailPair),
                color = baseColor,
                isIncrementalChunk = true
            )
        }
    }

    /**
     * Renders a genuine non-destructive Eraser stroke via `DST_OUT` using the micro-dithered
     * radial LUT in [RasterTileBrushEngine] so erased pixels become 100% transparent with zero streaks.
     */
    fun DrawScope.drawEraserStrokeMask(
        stroke: RasterBrushStroke,
        offsetX: Float = 0f,
        offsetY: Float = 0f
    ) {
        val rawPts = stroke.points
        if (rawPts.isEmpty()) return
        val shiftedPts = if (offsetX != 0f || offsetY != 0f) {
            rawPts.map { Vec2(it.x + offsetX, it.y + offsetY) }
        } else {
            rawPts
        }
        RasterTileBrushEngine.drawStrokeOntoCanvas(
            targetCanvas = drawContext.canvas.nativeCanvas,
            stroke = stroke.copy(isEraser = true, points = shiftedPts),
            scale = 1f
        )
    }

    fun DrawScope.drawRasterBrushLayer(
        layer: LayerModel,
        @Suppress("UNUSED_PARAMETER") artboardBgColor: Color,
        @Suppress("UNUSED_PARAMETER") fallbackColor: Color
    ) {
        val strokesToDraw = if (layer.rasterStrokes.isNotEmpty()) {
            layer.rasterStrokes
        } else if (layer.brushPoints.isNotEmpty()) {
            listOf(
                RasterBrushStroke(
                    id = layer.id,
                    brushPresetId = layer.brushPresetId,
                    strokeWidth = layer.brushStrokeWidth,
                    hardness = layer.brushHardness,
                    opacity = layer.opacity,
                    smoothness = if (layer.brushSmoothing) 0.5f else 0f,
                    colorArgb = layer.fill.solidColorArgb,
                    isEraser = layer.brushPresetId == 40 || layer.brushPresetId == 43,
                    points = layer.brushPoints
                )
            )
        } else {
            emptyList()
        }
        if (strokesToDraw.isEmpty()) return

        // Fast cached offscreen raster composite when all strokes are LUT-accelerated airbrushes/soft-round/erasers
        val allLutAccelerated = strokesToDraw.all {
            RasterTileBrushEngine.isAirbrushOrSoftRasterPreset(it.brushPresetId, it.hardness, it.isEraser || it.brushPresetId == 40 || it.brushPresetId == 43)
        }
        if (allLutAccelerated) {
            val abW = size.width.roundToInt().coerceAtLeast(64)
            val abH = size.height.roundToInt().coerceAtLeast(64)
            val cachedBmp = RasterTileBrushEngine.getOrRenderCommittedBrushLayerBitmap(
                layerId = layer.id,
                artboardWidth = abW,
                artboardHeight = abH,
                strokes = strokesToDraw,
                exportScale = CanvasRenderContextHolder.current().scale.coerceIn(1f, 2f)
            )
            if (cachedBmp != null && !cachedBmp.isRecycled) {
                val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG).apply {
                    alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                }
                drawContext.canvas.nativeCanvas.drawBitmap(
                    cachedBmp,
                    null,
                    android.graphics.RectF(0f, 0f, size.width, size.height),
                    p
                )
                return
            }
        }

        val hasEraser = strokesToDraw.any { it.isEraser || it.brushPresetId == 40 || it.brushPresetId == 43 }
        val native = drawContext.canvas.nativeCanvas
        val saveCount = if (hasEraser) {
            native.saveLayer(null, null)
        } else -1

        try {
            for (stroke in strokesToDraw) {
                if (stroke.isEraser || stroke.brushPresetId == 40 || stroke.brushPresetId == 43) {
                    drawEraserStrokeMask(stroke.copy(isEraser = true), offsetX = 0f, offsetY = 0f)
                } else if (RasterTileBrushEngine.isAirbrushOrSoftRasterPreset(stroke.brushPresetId, stroke.hardness, isEraser = false)) {
                    RasterTileBrushEngine.drawStrokeOntoCanvas(
                        targetCanvas = native,
                        stroke = stroke.copy(opacity = (stroke.opacity * layer.opacity).coerceIn(0.01f, 1f)),
                        scale = 1f
                    )
                } else {
                    val c = Color(stroke.colorArgb.toInt())
                    val baseColor = c.copy(alpha = (c.alpha * stroke.opacity * layer.opacity).coerceIn(0.04f, 1f))
                    drawSingleRasterStroke(stroke, baseColor)
                }
            }
        } finally {
            if (saveCount != -1) {
                native.restoreToCount(saveCount)
            }
        }
    }

    /**
     * Applies any non-destructive per-layer Raster Alpha Mask Buffer (`eraserMaskStrokes` or
     * legacy `rasterStrokes.filter { it.isEraser }` plus active scratchpad eraser) onto ANY layer
     * (`IMAGE`, `SHAPE`, `TEXT`, `BEZIER`, `GROUP`) via `PorterDuff.Mode.DST_IN`, guaranteeing
     * pure alpha transparency with ZERO white/grey streak artifacts.
     */
    fun DrawScope.applyLayerEraserStrokesIfPresent(
        layer: LayerModel,
        activeScratchpadStroke: RasterBrushStroke?,
        isSelectedLayer: Boolean
    ) {
        if (layer.kind == LayerKind.BRUSH) return
        val ox = layer.transform.posX
        val oy = layer.transform.posY
        val committedErasers = buildList {
            for (st in layer.rasterStrokes) {
                if (st.isEraser) {
                    add(st.copy(points = st.points.map { Vec2(it.x + ox, it.y + oy) }))
                }
            }
            for (st in layer.eraserMaskStrokes) {
                add(st.copy(isEraser = true, points = st.points.map { Vec2(it.x + ox, it.y + oy) }))
            }
        }
        val liveEraser = activeScratchpadStroke?.takeIf { it.isEraser && isSelectedLayer }
        if (committedErasers.isEmpty() && liveEraser == null) return

        val abW = size.width.roundToInt().coerceAtLeast(64)
        val abH = size.height.roundToInt().coerceAtLeast(64)
        val maskBmp = RasterTileBrushEngine.getOrRenderLayerEraserAlphaMask(
            layerId = layer.id,
            artboardWidth = abW,
            artboardHeight = abH,
            eraserStrokes = committedErasers,
            activeScratchpadEraserStroke = liveEraser,
            scaleCap = if (CanvasRenderContextHolder.current().isExport) 1.5f else 1f
        )
        if (maskBmp != null && !maskBmp.isRecycled) {
            drawContext.canvas.nativeCanvas.drawBitmap(
                maskBmp,
                null,
                android.graphics.RectF(0f, 0f, size.width, size.height),
                dstInMaskPaint
            )
        }
    }

    private fun DrawScope.drawSingleRasterStroke(
        stroke: RasterBrushStroke,
        color: Color,
        isIncrementalChunk: Boolean = false
    ) {
        val pts = stroke.points
        if (pts.isEmpty()) return

        val preset = BrushCatalog.ALL_AVAILABLE_BRUSHES.firstOrNull { it.id == stroke.brushPresetId }
        val w = stroke.strokeWidth.coerceAtLeast(2f)
        val radius = w * 0.5f
        val path = buildSmoothedPath(pts, stroke.smoothness)

        if (stroke.isEraser) {
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = BlendMode.DstOut
            )
            return
        }

        if (RasterTileBrushEngine.isAirbrushOrSoftRasterPreset(stroke.brushPresetId, stroke.hardness, stroke.isEraser)) {
            RasterTileBrushEngine.drawStrokeOntoCanvas(
                targetCanvas = drawContext.canvas.nativeCanvas,
                stroke = stroke,
                scale = 1f
            )
            return
        }

        when (preset?.id) {
            1, 32, 33, 34, 41, 42 -> {
                RasterTileBrushEngine.drawStrokeOntoCanvas(
                    targetCanvas = drawContext.canvas.nativeCanvas,
                    stroke = stroke,
                    scale = 1f
                )
            }
            3 -> {
                BrushShaderEngine.run {
                    drawTechnicalPenStroke(pts, w, color, stroke.smoothness)
                }
            }
            6, 12 -> {
                BrushShaderEngine.run {
                    drawWetEdgeWatercolorStroke(pts, preset.id, w, color, stroke.smoothness)
                }
            }
            7, 8, 9 -> {
                BrushShaderEngine.run {
                    drawBristleImpastoStroke(pts, preset.id, w, color, stroke.smoothness, !isIncrementalChunk)
                }
            }
            38, 39 -> {
                drawPath(path, color.copy(alpha = 0.16f), style = Stroke(width = w * 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path, color.copy(alpha = 0.36f), style = Stroke(width = w * 1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path, color.copy(alpha = 0.72f), style = Stroke(width = w * 0.95f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path, Color.White.copy(alpha = 0.95f), style = Stroke(width = (w * 0.38f).coerceAtLeast(1.8f), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            21 -> {
                val cell = w.coerceAtLeast(4f)
                val samples = sampleSplineByArcLength(pts, cell * 0.5f, spacingFactor = 0.45f, smoothness = 0f)
                var lastGx = Float.NaN
                var lastGy = Float.NaN
                for (s in samples) {
                    val gx = floor(s.x / cell) * cell
                    val gy = floor(s.y / cell) * cell
                    if (gx != lastGx || gy != lastGy) {
                        drawRect(color = color, topLeft = Offset(gx, gy), size = Size(cell, cell))
                        lastGx = gx
                        lastGy = gy
                    }
                }
            }
            19 -> {
                drawVelocityTaperedStroke(pts, (w * 0.36f).coerceAtLeast(1.5f), color.copy(alpha = color.alpha * 0.75f), stroke.smoothness, !isIncrementalChunk)
                val samples = sampleSplineByArcLength(pts, radius, spacingFactor = 0.42f, smoothness = stroke.smoothness)
                for (s in samples) {
                    val nx = -s.tangentY * (w * 0.68f)
                    val ny = s.tangentX * (w * 0.68f)
                    drawLine(
                        color = color.copy(alpha = color.alpha * 0.82f),
                        start = Offset(s.x - nx, s.y - ny),
                        end = Offset(s.x + nx, s.y + ny),
                        strokeWidth = (w * 0.16f).coerceAtLeast(1.2f),
                        cap = StrokeCap.Round
                    )
                }
            }
            20, 22, 23, 24, 25, 26, 27, 37 -> {
                drawArcLengthStampedStroke(pts, w, color, preset.patternStamp ?: "DOT", stroke.smoothness)
            }
            16 -> {
                BrushShaderEngine.run {
                    drawStippleClusterStroke(pts, w, color, stroke.smoothness)
                }
            }
            2, 10, 11, 13, 14, 15, 17, 18 -> {
                BrushShaderEngine.run {
                    drawDryMediaPaperGrainStroke(
                        pts = pts,
                        presetId = preset.id,
                        strokeWidth = w,
                        color = color,
                        smoothness = stroke.smoothness,
                        enableEndTaper = !isIncrementalChunk
                    )
                }
            }
            35, 36 -> {
                drawVelocityTaperedStroke(
                    pts = pts,
                    baseWidth = w * 0.55f,
                    color = color.copy(alpha = (color.alpha * 0.18f).coerceIn(0.02f, 1f)),
                    smoothness = stroke.smoothness,
                    enableEndTaper = !isIncrementalChunk
                )
                drawStochasticPolarDispersion(pts, w, color, isHeavyDispersion = true, smoothness = stroke.smoothness)
            }
            4, 5, 28, 29, 30, 31 -> {
                val nibAlpha = if (preset.id == 5) (color.alpha * 0.48f).coerceIn(0.1f, 0.65f) else color.alpha
                drawCalligraphyRibbon(pts, w, color.copy(alpha = nibAlpha), stroke.smoothness)
            }
            else -> {
                val dashEffect = if (preset?.isDashed == true) {
                    PathEffect.dashPathEffect(floatArrayOf(w * 1.2f, w * 0.9f), 0f)
                } else null
                if (dashEffect != null) {
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(
                            width = w,
                            cap = if (preset?.isCalligraphy == true) StrokeCap.Square else StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = dashEffect
                        )
                    )
                } else {
                    drawVelocityTaperedStroke(pts, w, color, stroke.smoothness, !isIncrementalChunk)
                }
            }
        }
    }
}
