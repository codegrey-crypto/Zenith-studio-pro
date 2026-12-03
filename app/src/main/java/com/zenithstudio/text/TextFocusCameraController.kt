package com.zenithstudio.text

import androidx.compose.ui.geometry.Rect
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ViewportTransform
import kotlin.math.abs

/**
 * Automated Focus-to-Layer & Focus-to-Selection Camera Controller (`<250 LOC`).
 * Calculates and interpolates a smooth 280ms/300ms camera transform to center and frame
 * the active layer's bounding box (or active Artboard if no layer is selected)
 * with comfortable padding above any active bottom editing sheet.
 */
object TextFocusCameraController {

    const val FOCUS_ANIMATION_DURATION_MS = 280
    const val TARGET_VIEWPORT_FILL_RATIO = 0.65f
    const val MAX_AUTO_FOCUS_ZOOM = 2.5f
    const val MIN_AUTO_FOCUS_ZOOM = 0.65f
    const val MIN_FOCUS_SELECTION_ZOOM = 0.5f
    const val MAX_FOCUS_SELECTION_ZOOM = 3.5f

    /**
     * Computes the global bounding rectangle of a layer in artboard coordinates,
     * accounting for `posX`, `posY`, `width * scaleX`, and `height * scaleY`.
     */
    fun computeLayerGlobalBounds(layer: LayerModel): Rect {
        val t = layer.transform
        val sx = abs(t.scaleX).coerceAtLeast(0.05f)
        val sy = abs(t.scaleY).coerceAtLeast(0.05f)
        val baseW = t.width.coerceAtLeast(60f)
        val baseH = t.height.coerceAtLeast(30f)
        val scaledW = baseW * sx
        val scaledH = baseH * sy
        val px = t.pivotX.coerceIn(0f, 1f)
        val py = t.pivotY.coerceIn(0f, 1f)
        val pivotWorldX = t.posX + baseW * px
        val pivotWorldY = t.posY + baseH * py
        val left = pivotWorldX - scaledW * px
        val top = pivotWorldY - scaledH * py
        return Rect(left, top, left + scaledW, top + scaledH)
    }

    /**
     * Computes the target [ViewportTransform] for the "Focus Selected Layer" button:
     * - If [layer] is non-null, centers its world/artboard bounding box (`posX`, `posY`,
     *   `width * scaleX`, `height * scaleY`) in the visible canvas area at 65% (`60%-70%`)
     *   of the visible viewport width, clamped between `0.5f` and `3.5f`.
     * - If [layer] is null, centers and fits the active Artboard (`zoom = 1f, panX = 0f, panY = 0f, rotation = 0f`).
     */
    fun computeFocusSelectionOrArtboardTransform(
        layer: LayerModel?,
        artboard: ArtboardModel,
        viewportWidthPx: Float = 1080f,
        viewportHeightPx: Float = 960f,
        baseScale: Float = 0.65f,
        isBottomSheetOpen: Boolean = false,
        preserveLockState: Boolean = false
    ): ViewportTransform {
        if (layer == null) {
            return ViewportTransform(
                zoom = 1f,
                panX = 0f,
                panY = 0f,
                rotation = 0f,
                isLocked = preserveLockState
            )
        }
        val bounds = computeLayerGlobalBounds(layer)
        val layerCenterX = bounds.center.x
        val layerCenterY = bounds.center.y

        val abCenterX = artboard.widthPx / 2f
        val abCenterY = artboard.heightPx / 2f

        val safeViewportW = viewportWidthPx.coerceAtLeast(240f)
        val safeBaseScale = baseScale.coerceAtLeast(0.1f)
        val layerWidthArtboard = bounds.width.coerceAtLeast(60f)

        val desiredTotalScale = (safeViewportW * TARGET_VIEWPORT_FILL_RATIO) / layerWidthArtboard
        val targetZoom = (desiredTotalScale / safeBaseScale)
            .coerceIn(MIN_FOCUS_SELECTION_ZOOM, MAX_FOCUS_SELECTION_ZOOM)

        val effectiveTotalScale = safeBaseScale * targetZoom
        val verticalComfortBiasPx = if (isBottomSheetOpen) -24f else 0f
        val targetPanX = (abCenterX - layerCenterX) * effectiveTotalScale
        val targetPanY = (abCenterY - layerCenterY) * effectiveTotalScale + verticalComfortBiasPx

        return ViewportTransform(
            zoom = targetZoom,
            panX = targetPanX,
            panY = targetPanY,
            rotation = 0f,
            isLocked = preserveLockState
        )
    }

    /**
     * Computes the target [ViewportTransform] that centers the text layer inside the
     * visible workspace viewport and scales it to occupy ~65% of the visible width
     * (capped at 2.5x zoom).
     */
    fun computeTargetCameraTransform(
        layer: LayerModel,
        artboard: ArtboardModel,
        viewportWidthPx: Float = 1080f,
        viewportHeightPx: Float = 960f,
        baseScale: Float = 0.65f,
        isBottomSheetOpen: Boolean = true
    ): ViewportTransform {
        val bounds = computeLayerGlobalBounds(layer)
        val layerCenterX = bounds.center.x
        val layerCenterY = bounds.center.y

        val abCenterX = artboard.widthPx / 2f
        val abCenterY = artboard.heightPx / 2f

        val safeViewportW = viewportWidthPx.coerceAtLeast(240f)
        val safeBaseScale = baseScale.coerceAtLeast(0.1f)
        val layerWidthArtboard = bounds.width.coerceAtLeast(80f)

        val desiredTotalScale = (safeViewportW * TARGET_VIEWPORT_FILL_RATIO) / layerWidthArtboard
        val targetZoom = (desiredTotalScale / safeBaseScale)
            .coerceIn(MIN_AUTO_FOCUS_ZOOM, MAX_AUTO_FOCUS_ZOOM)

        val effectiveTotalScale = safeBaseScale * targetZoom

        val verticalComfortBiasPx = if (isBottomSheetOpen) -24f else 0f
        val targetPanX = (abCenterX - layerCenterX) * effectiveTotalScale
        val targetPanY = (abCenterY - layerCenterY) * effectiveTotalScale + verticalComfortBiasPx

        return ViewportTransform(
            zoom = targetZoom,
            panX = targetPanX,
            panY = targetPanY,
            rotation = 0f,
            isLocked = false
        )
    }

    /**
     * FastOutSlowIn / Cubic Hermite interpolation between two [ViewportTransform] states
     * over [fraction] in `0f..1f`.
     */
    fun interpolateViewport(
        start: ViewportTransform,
        target: ViewportTransform,
        fraction: Float
    ): ViewportTransform {
        val t = fraction.coerceIn(0f, 1f)
        val decel = 1f - (1f - t) * (1f - t)
        val hermite = t * t * (3f - 2f * t)
        val eased = (decel * 0.55f + hermite * 0.45f).coerceIn(0f, 1f)

        return ViewportTransform(
            zoom = lerp(start.zoom, target.zoom, eased),
            panX = lerp(start.panX, target.panX, eased),
            panY = lerp(start.panY, target.panY, eased),
            rotation = lerpAngle(start.rotation, target.rotation, eased),
            isLocked = target.isLocked
        )
    }

    fun shouldAutoFrameLayer(layer: LayerModel?): Boolean {
        return layer != null && layer.kind == LayerKind.TEXT && layer.visible
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun lerpAngle(startDeg: Float, endDeg: Float, t: Float): Float {
        var delta = (endDeg - startDeg) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return startDeg + delta * t
    }
}
