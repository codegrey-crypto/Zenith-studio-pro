package com.zenith.studio.effects.blending

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.graphics.RectF
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * ISO 32000 / Photoshop Layer Group Compositing Engine.
 *
 * Supports:
 * - [GroupCompositingMode.PASS_THROUGH]: children blend directly against the outer artboard backdrop.
 * - [GroupCompositingMode.ISOLATED]: children composite inside a tightly bounded transparent offscreen buffer.
 * - [GroupCompositingMode.KNOCKOUT]: ISO 32000 `/K true` semantics — each sibling renders at 100% shape
 *   coverage into a pooled scratch buffer, blends against the **initial group backdrop** at its own
 *   opacity/fillOpacity/blendMode, and knocks out prior siblings proportionally to its shape coverage.
 */
object CompositingGroup {

    /**
     * Renders a [GroupCompositingMode.KNOCKOUT] group tightly clamped to [groupRoi] onto the target
     * [DrawScope]. Every child is drawn via [drawChildOpaqueShape] at 100% shape coverage (`opacity = 1f`)
     * so geometric coverage `f_i` is cleanly separated from layer opacity `q_i`.
     */
    fun DrawScope.renderKnockoutGroup(
        groupLayer: LayerModel,
        children: List<LayerModel>,
        groupRoi: Rect,
        maxDimensionPx: Int = 1024,
        drawInitialBackdrop: DrawScope.() -> Unit,
        drawChildOpaqueShape: DrawScope.(LayerModel) -> Unit
    ) {
        if (children.isEmpty()) return
        val roiW = groupRoi.width.coerceAtLeast(1f)
        val roiH = groupRoi.height.coerceAtLeast(1f)
        val longest = maxOf(roiW, roiH)
        val scale = if (longest > maxDimensionPx) (maxDimensionPx / longest).coerceIn(0.25f, 1f) else 1f
        val bufW = (roiW * scale).roundToInt().coerceIn(1, maxDimensionPx)
        val bufH = (roiH * scale).roundToInt().coerceIn(1, maxDimensionPx)
        val count = bufW * bufH

        val initBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
        val childBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
        val outBmp = TexturePool.acquireBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
        try {
            initBmp.eraseColor(Color.TRANSPARENT)
            val subScope = CanvasDrawScope()
            subScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = Canvas(initBmp.asImageBitmap()),
                size = androidx.compose.ui.geometry.Size(bufW.toFloat(), bufH.toFloat())
            ) {
                withTransform({
                    scale(scaleX = scale, scaleY = scale, pivot = androidx.compose.ui.geometry.Offset.Zero)
                    translate(left = -groupRoi.left, top = -groupRoi.top)
                }) {
                    drawInitialBackdrop()
                }
            }

            val initPx = IntArray(count)
            initBmp.getPixels(initPx, 0, bufW, 0, 0, bufW, bufH)
            val accPx = initPx.copyOf()
            val childPx = IntArray(count)
            val out = FloatArray(4)
            val inv255 = 1f / 255f

            for (child in children) {
                if (!child.visible || child.opacity <= 0.002f) continue
                childBmp.eraseColor(Color.TRANSPARENT)
                subScope.draw(
                    density = Density(1f, 1f),
                    layoutDirection = LayoutDirection.Ltr,
                    canvas = Canvas(childBmp.asImageBitmap()),
                    size = androidx.compose.ui.geometry.Size(bufW.toFloat(), bufH.toFloat())
                ) {
                    withTransform({
                        scale(scaleX = scale, scaleY = scale, pivot = androidx.compose.ui.geometry.Offset.Zero)
                        translate(left = -groupRoi.left, top = -groupRoi.top)
                    }) {
                        drawChildOpaqueShape(child.copy(opacity = 1f))
                    }
                }
                childBmp.getPixels(childPx, 0, bufW, 0, 0, bufW, bufH)

                for (i in 0 until count) {
                    val cp = childPx[i]
                    val fByte = (cp ushr 24) and 0xFF
                    if (fByte == 0) continue

                    val ip = initPx[i]
                    val ap = accPx[i]
                    CpuBlendEngine.compositeKnockoutPixel(
                        mode = child.blendMode,
                        initR = ((ip ushr 16) and 0xFF) * inv255,
                        initG = ((ip ushr 8) and 0xFF) * inv255,
                        initB = (ip and 0xFF) * inv255,
                        initA = ((ip ushr 24) and 0xFF) * inv255,
                        accR = ((ap ushr 16) and 0xFF) * inv255,
                        accG = ((ap ushr 8) and 0xFF) * inv255,
                        accB = (ap and 0xFF) * inv255,
                        accA = ((ap ushr 24) and 0xFF) * inv255,
                        srcR = ((cp ushr 16) and 0xFF) * inv255,
                        srcG = ((cp ushr 8) and 0xFF) * inv255,
                        srcB = (cp and 0xFF) * inv255,
                        shapeCoverage = fByte * inv255,
                        opacity = child.opacity.coerceIn(0f, 1f),
                        fillOpacity = child.fillOpacity.coerceIn(0f, 1f),
                        outRgba = out
                    )
                    val outA = (out[3] * 255f).roundToInt().coerceIn(0, 255)
                    accPx[i] = if (outA == 0) 0 else Color.argb(
                        outA,
                        (out[0] * 255f).roundToInt().coerceIn(0, 255),
                        (out[1] * 255f).roundToInt().coerceIn(0, 255),
                        (out[2] * 255f).roundToInt().coerceIn(0, 255)
                    )
                }
            }

            // Apply group-level opacity by lerping final knockout result against initial backdrop
            val groupOp = groupLayer.opacity.coerceIn(0f, 1f)
            if (groupOp < 0.999f) {
                val invG = 1f - groupOp
                for (i in 0 until count) {
                    val ip = initPx[i]
                    val ap = accPx[i]
                    val r = (((ip ushr 16) and 0xFF) * invG + ((ap ushr 16) and 0xFF) * groupOp).roundToInt().coerceIn(0, 255)
                    val g = (((ip ushr 8) and 0xFF) * invG + ((ap ushr 8) and 0xFF) * groupOp).roundToInt().coerceIn(0, 255)
                    val b = ((ip and 0xFF) * invG + (ap and 0xFF) * groupOp).roundToInt().coerceIn(0, 255)
                    val a = (((ip ushr 24) and 0xFF) * invG + ((ap ushr 24) and 0xFF) * groupOp).roundToInt().coerceIn(0, 255)
                    accPx[i] = Color.argb(a, r, g, b)
                }
            }

            outBmp.setPixels(accPx, 0, bufW, 0, 0, bufW, bufH)
            val srcRect = AndroidRect(0, 0, bufW, bufH)
            val dstRect = RectF(groupRoi.left, groupRoi.top, groupRoi.right, groupRoi.bottom)
            drawContext.canvas.nativeCanvas.drawBitmap(outBmp, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
        } finally {
            TexturePool.releaseBitmap(outBmp)
            TexturePool.releaseBitmap(childBmp)
            TexturePool.releaseBitmap(initBmp)
        }
    }

    /**
     * Pure numeric ISO 32000 knockout evaluator for a list of uniform-coverage layers over an
     * initial RGBA backdrop (useful for headless testing and shader parity checks).
     */
    fun evaluateKnockoutStackRgba(
        initialBackdropRgba: FloatArray,
        siblings: List<KnockoutSiblingSample>
    ): FloatArray {
        val acc = initialBackdropRgba.copyOf(4)
        val out = FloatArray(4)
        for (sib in siblings) {
            CpuBlendEngine.compositeKnockoutPixel(
                mode = sib.blendMode,
                initR = initialBackdropRgba[0],
                initG = initialBackdropRgba[1],
                initB = initialBackdropRgba[2],
                initA = initialBackdropRgba[3],
                accR = acc[0],
                accG = acc[1],
                accB = acc[2],
                accA = acc[3],
                srcR = sib.r,
                srcG = sib.g,
                srcB = sib.b,
                shapeCoverage = sib.shapeCoverage,
                opacity = sib.opacity,
                fillOpacity = sib.fillOpacity,
                outRgba = out
            )
            System.arraycopy(out, 0, acc, 0, 4)
        }
        return acc
    }

    data class KnockoutSiblingSample(
        val r: Float,
        val g: Float,
        val b: Float,
        val shapeCoverage: Float = 1f,
        val opacity: Float = 1f,
        val fillOpacity: Float = 1f,
        val blendMode: com.zenith.studio.data.models.LayerBlendMode = com.zenith.studio.data.models.LayerBlendMode.NORMAL
    )
}
