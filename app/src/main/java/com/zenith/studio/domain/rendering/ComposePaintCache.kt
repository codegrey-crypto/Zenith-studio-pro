package com.zenith.studio.domain.rendering

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect as AndroidRect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asAndroidPath
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ProceduralShapeSchemas
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.TextAlignMode
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.domain.geometry.ParametricShapesEngine
import com.zenith.studio.domain.geometry.PerspectiveMath

/**
 * Zero-Allocation Canvas Draw Loop Cache (`ComposePaintCache`).
 *
 * 1. Hoists all `Paint`, `Path`, `Matrix`, `RectF`, `AndroidRect`, `PathEffect`, and
 *    `PorterDuffXfermode` instances out of the 60/120 FPS `Canvas` draw pass.
 * 2. Caches per-layer procedural vector & Bezier `Path` instances, calling `.asAndroidPath().rewind()`
 *    and only regenerating geometry when [getLayerGeometryHash] changes.
 * 3. Pre-computes and caches normalized `64x64 dp` shape modal preview `Path`s in an `LruCache`
 *    so scrolling the Shapes catalog performs zero math on the UI thread.
 */
@Stable
object ComposePaintCache {

    // Hoisted Xfermodes (never re-allocated per frame)
    val srcOutXfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OUT)
    val dstInXfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)

    // Hoisted PathEffect for selection bounding box
    val selectionDashEffect: PathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)

    // Hoisted reusable Rect / RectF / Matrix for draw loop & path normalization
    val reusableDstRectF = RectF()
    val reusableSrcRect = AndroidRect()
    val reusableBoundsRectF = RectF()
    val reusableMatrix = Matrix()

    // Hoisted reusable overlay Paths for SelectionOverlay (rewound before each frame)
    val reusableSwipeOverlayPath = Path()
    val reusableQuadOverlayPath = Path()

    // Hoisted reusable Paint instances for Typography, Drop Shadows, Inner Shadows, and Bevels
    val textFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val textStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val shadowDrawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val shadowOffscreenPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val innerShadowFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val innerShadowCutoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = srcOutXfermode
    }
    val innerShadowBlurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = dstInXfermode
    }
    val bevelFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val layerBlendPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun configureLayerBlendPaint(blendMode: com.zenith.studio.data.models.LayerBlendMode): Paint {
        return layerBlendPaint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
            alpha = 255
            blendMode.applyToAndroidPaint(this)
        }
    }

    fun rewindSwipeOverlayPath(): Path {
        reusableSwipeOverlayPath.asAndroidPath().rewind()
        return reusableSwipeOverlayPath
    }

    fun rewindQuadOverlayPath(): Path {
        reusableQuadOverlayPath.asAndroidPath().rewind()
        return reusableQuadOverlayPath
    }

    fun configureTextFillPaint(
        tf: Typeface,
        fontSizePx: Float,
        isUnderlined: Boolean,
        letterSpacingEm: Float,
        colorArgbInt: Int,
        align: TextAlignMode
    ): Paint {
        return textFillPaint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG
            typeface = tf
            textSize = fontSizePx
            isUnderlineText = isUnderlined
            letterSpacing = letterSpacingEm
            color = colorArgbInt
            textAlign = when (align) {
                TextAlignMode.LEFT -> Paint.Align.LEFT
                TextAlignMode.CENTER -> Paint.Align.CENTER
                TextAlignMode.RIGHT -> Paint.Align.RIGHT
            }
        }
    }

    fun configureTextStrokePaint(
        fillPaint: Paint,
        strokeWidthPx: Float,
        strokeColorArgbInt: Int
    ): Paint {
        return textStrokePaint.apply {
            set(fillPaint)
            clearShadowLayer()
            style = Paint.Style.STROKE
            strokeWidth = strokeWidthPx
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = strokeColorArgbInt
        }
    }

    /**
     * Per-layer cached geometry entry holding reusable base and perspective-warped Compose [Path]s.
     */
    class CachedLayerGeometryEntry(
        var geometryHash: Int = 0,
        val basePath: Path = Path(),
        val warpedPath: Path = Path()
    )

    private val layerGeometryCache = object : LruCache<String, CachedLayerGeometryEntry>(128) {
        override fun sizeOf(key: String, value: CachedLayerGeometryEntry): Int = 1
    }

    /**
     * Computes a deterministic geometry hash for [layer] and [bounds].
     * When this hash is unchanged between frames, the cached `android.graphics.Path` is reused directly
     * without recalculating procedural vector math or perspective homography.
     */
    fun getLayerGeometryHash(
        layer: LayerModel,
        bounds: Rect = Rect(
            left = layer.transform.posX,
            top = layer.transform.posY,
            right = layer.transform.posX + layer.transform.width.coerceAtLeast(8f),
            bottom = layer.transform.posY + layer.transform.height.coerceAtLeast(8f)
        )
    ): Int {
        var h = layer.id.hashCode()
        h = 31 * h + layer.kind.hashCode()
        h = 31 * h + layer.shapeKind.hashCode()
        h = 31 * h + layer.shapeId.hashCode()
        h = 31 * h + bounds.left.toBits()
        h = 31 * h + bounds.top.toBits()
        h = 31 * h + bounds.right.toBits()
        h = 31 * h + bounds.bottom.toBits()
        h = 31 * h + layer.cornerRadius.toBits()
        h = 31 * h + layer.polygonEdges
        h = 31 * h + layer.starInnerRadiusRatio.toBits()
        h = 31 * h + (layer.svgPathData?.hashCode() ?: 0)
        if (layer.shapeParams.isNotEmpty()) {
            for ((k, v) in layer.shapeParams) {
                h = 31 * h + k.hashCode()
                h = 31 * h + v.toBits()
            }
        }
        if (layer.kind == LayerKind.BEZIER) {
            h = 31 * h + layer.isPathClosed.hashCode()
            h = 31 * h + layer.activeBezierContourIndex
            for (node in layer.bezierNodes) {
                h = 31 * h + node.point.x.toBits()
                h = 31 * h + node.point.y.toBits()
                h = 31 * h + node.controlIn.x.toBits()
                h = 31 * h + node.controlIn.y.toBits()
                h = 31 * h + node.controlOut.x.toBits()
                h = 31 * h + node.controlOut.y.toBits()
            }
            for (contour in layer.bezierContours) {
                h = 31 * h + contour.id.hashCode()
                h = 31 * h + contour.closed.hashCode()
                h = 31 * h + contour.booleanMode.hashCode()
                for (node in contour.nodes) {
                    h = 31 * h + node.point.x.toBits()
                    h = 31 * h + node.point.y.toBits()
                    h = 31 * h + node.controlIn.x.toBits()
                    h = 31 * h + node.controlIn.y.toBits()
                    h = 31 * h + node.controlOut.x.toBits()
                    h = 31 * h + node.controlOut.y.toBits()
                }
            }
        }
        val p = layer.transform.perspective
        h = 31 * h + p.enabled.hashCode()
        h = 31 * h + p.perspectiveProjection.hashCode()
        h = 31 * h + p.repeatMode.hashCode()
        h = 31 * h + p.effectiveRepeatX().toBits()
        h = 31 * h + p.effectiveRepeatY().toBits()
        h = 31 * h + p.phaseX.toBits()
        h = 31 * h + p.phaseY.toBits()
        h = 31 * h + p.smoothInterpolation.hashCode()
        h = 31 * h + p.topLeftOffset.x.toBits()
        h = 31 * h + p.topLeftOffset.y.toBits()
        h = 31 * h + p.topRightOffset.x.toBits()
        h = 31 * h + p.topRightOffset.y.toBits()
        h = 31 * h + p.bottomRightOffset.x.toBits()
        h = 31 * h + p.bottomRightOffset.y.toBits()
        h = 31 * h + p.bottomLeftOffset.x.toBits()
        h = 31 * h + p.bottomLeftOffset.y.toBits()
        h = 31 * h + layer.transform.mesh.hashCode()
        return h
    }

    /**
     * Returns the cached `(baseShapePath, warpedShapePath)` for [layer] inside [bounds],
     * rewinding and regenerating the underlying `android.graphics.Path` only when [getLayerGeometryHash] changes.
     */
    fun getOrBuildLayerPaths(
        layer: LayerModel,
        bounds: Rect
    ): Pair<Path, Path> {
        val targetHash = getLayerGeometryHash(layer, bounds)
        val existing = synchronized(layerGeometryCache) {
            layerGeometryCache.get(layer.id)
        }
        if (existing != null && existing.geometryHash == targetHash && !existing.warpedPath.isEmpty) {
            return existing.basePath to existing.warpedPath
        }

        val entry = existing ?: CachedLayerGeometryEntry()
        entry.basePath.asAndroidPath().rewind()
        entry.warpedPath.asAndroidPath().rewind()

        val generatedBase = when (layer.kind) {
            LayerKind.BEZIER -> BezierUtils.buildBezierLayerPath(
                layer = layer,
                offsetX = bounds.left,
                offsetY = bounds.top
            )
            else -> BezierUtils.buildLayerShapePath(
                layer = layer,
                bounds = bounds
            )
        }
        entry.basePath.asAndroidPath().set(generatedBase.asAndroidPath())

        val persp = layer.transform.perspective
        if (persp.enabled || PerspectiveMath.hasActiveCornerDisplacement(persp)) {
            val generatedWarped = PerspectiveMath.applyPerspectiveToPath(entry.basePath, bounds, persp)
            entry.warpedPath.asAndroidPath().set(generatedWarped.asAndroidPath())
        } else {
            entry.warpedPath.asAndroidPath().set(entry.basePath.asAndroidPath())
        }

        entry.geometryHash = targetHash
        synchronized(layerGeometryCache) {
            layerGeometryCache.put(layer.id, entry)
        }
        return entry.basePath to entry.warpedPath
    }

    fun clearLayerGeometryCache() {
        synchronized(layerGeometryCache) {
            layerGeometryCache.evictAll()
        }
    }

    // Pre-computed LruCache for 64x64 dp Shape Modal previews (78 shapes)
    private val shapeModalPreviewCache = object : LruCache<String, Path>(96) {
        override fun sizeOf(key: String, value: Path): Int = 1
    }

    /**
     * Returns a pre-computed or cached vector [Path] for [kind] at `[widthPx] x [heightPx]`
     * so scrolling the Shapes catalog modal does zero mathematical path generation on the UI thread.
     */
    fun getOrBuildShapePreviewPath(
        kind: ShapeKind,
        widthPx: Float,
        heightPx: Float,
        padPx: Float = 4f
    ): Path {
        val wInt = widthPx.toInt().coerceAtLeast(16)
        val hInt = heightPx.toInt().coerceAtLeast(16)
        val key = "${kind.name}_${wInt}x${hInt}"
        synchronized(shapeModalPreviewCache) {
            shapeModalPreviewCache.get(key)?.let { return it }
        }
        val rect = Rect(
            left = padPx,
            top = padPx,
            right = (widthPx - padPx).coerceAtLeast(padPx + 8f),
            bottom = (heightPx - padPx).coerceAtLeast(padPx + 8f)
        )
        val defaultParams = ProceduralShapeSchemas.defaultParamsFor(kind)
        val built = ParametricShapesEngine.buildProceduralShapePath(
            kind = kind,
            bounds = rect,
            params = defaultParams,
            customShapeId = kind.canonicalShapeId
        )
        synchronized(shapeModalPreviewCache) {
            shapeModalPreviewCache.put(key, built)
        }
        return built
    }

    /**
     * Prewarms all catalog shape `64x64 dp` preview paths into [shapeModalPreviewCache]
     * for a given pixel box dimension.
     */
    fun prewarmAllShapePreviews(boxSizePx: Float, padPx: Float = 4f): LruCache<String, Path> {
        for (kind in ShapeKind.catalogEntries) {
            getOrBuildShapePreviewPath(kind, boxSizePx, boxSizePx, padPx)
        }
        return shapeModalPreviewCache
    }
}
