package com.zenith.studio.domain.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Guaranteed in-bounds integer rectangle within a source bitmap of size `(srcWidth, srcHeight)`.
 * Invariants (for any `srcWidth >= 1 && srcHeight >= 1`):
 * - `0 <= x < srcWidth`
 * - `0 <= y < srcHeight`
 * - `width >= 1` and `x + width <= srcWidth`
 * - `height >= 1` and `y + height <= srcHeight`
 */
data class SafeSubBitmapRect(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
) {
    val right: Int get() = x + width
    val bottom: Int get() = y + height

    fun toAndroidRect(): Rect = Rect(x, y, right, bottom)
    fun toComposeOffset(): IntOffset = IntOffset(x, y)
    fun toComposeSize(): IntSize = IntSize(width, height)
}

/**
 * Pure bitmap bounds clamping & sub-bitmap cropping guard.
 * Eliminates `IllegalArgumentException: x + width must be <= bitmap.width()` and
 * `y + height must be <= bitmap.height()` across 1x–4x exports, Proxy Fallback rendering,
 * shadow extraction, background stripping, PDF extraction, and 3D texture cropping.
 */
object BitmapBoundsGuard {

    /**
     * Pure deterministic clamping helper that maps any requested crop `(x, y, width, height)`
     * strictly inside `[0, srcWidth) x [0, srcHeight)` with positive dimensions.
     */
    fun safeSubBitmapRect(
        srcWidth: Int,
        srcHeight: Int,
        x: Int,
        y: Int,
        width: Int,
        height: Int
    ): SafeSubBitmapRect {
        val safeSrcW = srcWidth.coerceAtLeast(1)
        val safeSrcH = srcHeight.coerceAtLeast(1)
        val clampedX = x.coerceIn(0, safeSrcW - 1)
        val clampedY = y.coerceIn(0, safeSrcH - 1)
        val maxAvailW = (safeSrcW - clampedX).coerceAtLeast(1)
        val maxAvailH = (safeSrcH - clampedY).coerceAtLeast(1)
        val clampedW = width.coerceIn(1, maxAvailW)
        val clampedH = height.coerceIn(1, maxAvailH)
        return SafeSubBitmapRect(
            x = clampedX,
            y = clampedY,
            width = clampedW,
            height = clampedH
        )
    }

    /**
     * Converts normalized crop fractions `[0f..1f]` directly into the actual source bitmap's
     * pixel coordinate space (`srcWidth x srcHeight`) rather than artboard or 4x export target dimensions.
     */
    fun safeSrcRectForNormalizedCrop(
        srcWidth: Int,
        srcHeight: Int,
        cropLeft: Float,
        cropTop: Float,
        cropRight: Float,
        cropBottom: Float
    ): SafeSubBitmapRect {
        val safeSrcW = srcWidth.coerceAtLeast(1)
        val safeSrcH = srcHeight.coerceAtLeast(1)
        val cl = if (cropLeft.isFinite()) cropLeft.coerceIn(0f, 0.95f) else 0f
        val ct = if (cropTop.isFinite()) cropTop.coerceIn(0f, 0.95f) else 0f
        val cr = if (cropRight.isFinite()) cropRight.coerceIn(0f, (0.98f - cl).coerceAtLeast(0f)) else 0f
        val cb = if (cropBottom.isFinite()) cropBottom.coerceIn(0f, (0.98f - ct).coerceAtLeast(0f)) else 0f

        val leftPx = floor((cl * safeSrcW).toDouble()).toInt()
        val topPx = floor((ct * safeSrcH).toDouble()).toInt()
        val rightInsetPx = (cr * safeSrcW).roundToInt()
        val bottomInsetPx = (cb * safeSrcH).roundToInt()
        val reqW = (safeSrcW - leftPx - rightInsetPx).coerceAtLeast(1)
        val reqH = (safeSrcH - topPx - bottomInsetPx).coerceAtLeast(1)
        return safeSubBitmapRect(
            srcWidth = safeSrcW,
            srcHeight = safeSrcH,
            x = leftPx,
            y = topPx,
            width = reqW,
            height = reqH
        )
    }

    /**
     * Crash-proof wrapper around `Bitmap.createBitmap(source, x, y, width, height)`.
     */
    fun safeCreateSubBitmap(
        source: Bitmap,
        x: Int,
        y: Int,
        width: Int,
        height: Int
    ): Bitmap {
        val rect = safeSubBitmapRect(
            srcWidth = source.width,
            srcHeight = source.height,
            x = x,
            y = y,
            width = width,
            height = height
        )
        return Bitmap.createBitmap(source, rect.x, rect.y, rect.width, rect.height)
    }

    /**
     * Crash-proof wrapper around `Bitmap.getPixels(...)`.
     */
    fun safeGetPixels(
        source: Bitmap,
        x: Int = 0,
        y: Int = 0,
        width: Int = source.width,
        height: Int = source.height
    ): IntArray {
        val rect = safeSubBitmapRect(source.width, source.height, x, y, width, height)
        val out = IntArray(rect.width * rect.height)
        source.getPixels(out, 0, rect.width, rect.x, rect.y, rect.width, rect.height)
        return out
    }

    /**
     * Draws a normalized crop of [source] into [dstRect] safely clamped to [source]'s true pixel bounds.
     */
    fun safeDrawBitmapCrop(
        canvas: Canvas,
        source: Bitmap,
        cropLeft: Float,
        cropTop: Float,
        cropRight: Float,
        cropBottom: Float,
        dstRect: RectF,
        paint: Paint
    ) {
        val safeSrc = safeSrcRectForNormalizedCrop(
            srcWidth = source.width,
            srcHeight = source.height,
            cropLeft = cropLeft,
            cropTop = cropTop,
            cropRight = cropRight,
            cropBottom = cropBottom
        )
        canvas.drawBitmap(source, safeSrc.toAndroidRect(), dstRect, paint)
    }
}
