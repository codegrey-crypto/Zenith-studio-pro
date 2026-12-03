package com.zenith.studio.domain.three3d.procedural

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.Base64
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.data.repository.PersistedImageAssetPair
import com.zenith.studio.domain.rendering.BitmapBoundsGuard
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BakedProcedural3DResult(
    val assetPair: PersistedImageAssetPair,
    val trimmedWidthPx: Int,
    val trimmedHeightPx: Int,
    val targetLayerWidth: Float,
    val targetLayerHeight: Float,
    val targetPosX: Float,
    val targetPosY: Float
)

/**
 * Pure domain-layer Mockup Slot image compositor, dominant screen spill color analyzer (`8x8`),
 * and transparent PNG baker/trimmer for Procedural Three.js 3D models.
 */
object Procedural3DMockupCompositor {

    /**
     * Downsamples [bitmap] to `8x8` and computes its saturated average RGB color as `#RRGGBB`.
     * Used to automatically tint each screen mockup slot's dynamic `spillLight`.
     */
    fun computeDominantSpillColorHex(bitmap: Bitmap): String {
        val sample = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var weightSum = 0L
        val pixels = IntArray(64)
        sample.getPixels(pixels, 0, 8, 0, 0, 8, 8)
        for (px in pixels) {
            val a = (px ushr 24) and 0xFF
            if (a < 16) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val w = (a * (32 + max(r, max(g, b)))).toLong()
            rSum += r * w
            gSum += g * w
            bSum += b * w
            weightSum += w
        }
        if (sample !== bitmap) sample.recycle()
        if (weightSum <= 0L) return "#55CCFF"
        val rAvg = (rSum / weightSum).toInt().coerceIn(0, 255)
        val gAvg = (gSum / weightSum).toInt().coerceIn(0, 255)
        val bAvg = (bSum / weightSum).toInt().coerceIn(0, 255)
        return String.format("#%02X%02X%02X", rAvg, gAvg, bAvg)
    }

    /**
     * Composites a user mockup [sourceBitmap] onto an offscreen canvas of size `[targetWidth] x [targetHeight]`
     * applying Fit (`COVER`/`CONTAIN`/`STRETCH`), Zoom, Offset X/Y, Rotation, Flip H/V, Backdrop Color,
     * and optional Retro Screen FX (`Scanlines`, `CRT Vignette`, `Pixel Grid`).
     */
    fun compositeMockupTexture(
        sourceBitmap: Bitmap?,
        config: MockupSlotConfig,
        targetWidth: Int = 1024,
        targetHeight: Int = 576
    ): Bitmap {
        val w = targetWidth.coerceIn(64, Procedural3DCodeValidator.MAX_TEXTURE_DIM)
        val h = targetHeight.coerceIn(64, Procedural3DCodeValidator.MAX_TEXTURE_DIM)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val bgColor = runCatching { Color.parseColor(config.backdropHex) }.getOrDefault(Color.parseColor("#0B0E14"))
        canvas.drawColor(bgColor)

        if (sourceBitmap != null && !sourceBitmap.isRecycled && sourceBitmap.width > 0 && sourceBitmap.height > 0) {
            val sw = sourceBitmap.width.toFloat()
            val sh = sourceBitmap.height.toFloat()
            val zoom = (config.zoomPct / 100f).coerceIn(0.25f, 3.0f)

            val scaleX: Float
            val scaleY: Float
            when (config.fit) {
                MockupSlotImageFit.COVER -> {
                    val s = max(w / sw, h / sh) * zoom
                    scaleX = s
                    scaleY = s
                }
                MockupSlotImageFit.CONTAIN -> {
                    val s = min(w / sw, h / sh) * zoom
                    scaleX = s
                    scaleY = s
                }
                MockupSlotImageFit.STRETCH -> {
                    scaleX = (w / sw) * zoom
                    scaleY = (h / sh) * zoom
                }
            }

            val matrix = Matrix().apply {
                postTranslate(-sw * 0.5f, -sh * 0.5f)
                postScale(
                    if (config.flipH) -scaleX else scaleX,
                    if (config.flipV) -scaleY else scaleY
                )
                if (config.rotationDeg != 0f) {
                    postRotate(config.rotationDeg)
                }
                postTranslate(
                    w * 0.5f + (config.offsetXPct / 100f) * w * 0.5f,
                    h * 0.5f + (config.offsetYPct / 100f) * h * 0.5f
                )
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(sourceBitmap, matrix, paint)
        }

        // Optional Retro Screen FX: Scanlines
        val scanAmt = (config.scanlinesPct / 100f).coerceIn(0f, 1f)
        if (scanAmt > 0.01f) {
            val scanPaint = Paint().apply {
                color = Color.argb((scanAmt * 140f).roundToInt().coerceIn(0, 220), 0, 0, 0)
            }
            val pitch = max(3, h / 140)
            var y = 0
            while (y < h) {
                canvas.drawRect(0f, y.toFloat(), w.toFloat(), (y + max(1, pitch / 2)).toFloat(), scanPaint)
                y += pitch
            }
        }

        // Optional Retro Screen FX: Pixel Grid
        val gridAmt = (config.pixelGridPct / 100f).coerceIn(0f, 1f)
        if (gridAmt > 0.01f) {
            val gridPaint = Paint().apply {
                color = Color.argb((gridAmt * 110f).roundToInt().coerceIn(0, 180), 0, 0, 0)
                strokeWidth = 1f
            }
            val step = max(4, min(w, h) / 110)
            var x = 0
            while (x < w) {
                canvas.drawLine(x.toFloat(), 0f, x.toFloat(), h.toFloat(), gridPaint)
                x += step
            }
            var y = 0
            while (y < h) {
                canvas.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), gridPaint)
                y += step
            }
        }

        // Optional Retro Screen FX: CRT Vignette
        val vigAmt = (config.crtVignettePct / 100f).coerceIn(0f, 1f)
        if (vigAmt > 0.01f) {
            val rad = max(w, h) * 0.72f
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.5f,
                    h * 0.5f,
                    rad,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.argb((vigAmt * 65f).roundToInt(), 0, 0, 0),
                        Color.argb((vigAmt * 215f).roundToInt().coerceIn(0, 240), 0, 0, 0)
                    ),
                    floatArrayOf(0.45f, 0.78f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vigPaint)
        }

        return out
    }

    /**
     * Encodes [bitmap] (capped at [maxDimPx]) to a compact PNG data URL for transfer into the
     * sandboxed WebView Mockup Slot CanvasTexture.
     */
    fun bitmapToDataUrl(bitmap: Bitmap, maxDimPx: Int = 1024): String {
        val scaled = downscaleIfNeeded(bitmap, maxDimPx)
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.PNG, 95, baos)
        if (scaled !== bitmap) scaled.recycle()
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        return "data:image/png;base64,$b64"
    }

    /**
     * Decodes a `data:image/png;base64,...` string returned from the WebGL2 PNG baker into an ARGB_8888 Bitmap.
     */
    fun decodePngDataUrl(dataUrl: String?): Bitmap? {
        if (dataUrl.isNullOrBlank()) return null
        val comma = dataUrl.indexOf(',')
        val b64 = if (comma >= 0) dataUrl.substring(comma + 1) else dataUrl
        return runCatching {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    /**
     * Tightly trims excess transparent margins (preserving subtle soft shadow padding)
     * and persists the lossless full-res PNG via [AssetImportEngine.persistFullResMergedAssetPair].
     */
    fun trimAndPersistBakedPng(
        context: Context?,
        renderedBitmap: Bitmap,
        artboardWidthPx: Int,
        artboardHeightPx: Int,
        modelName: String
    ): BakedProcedural3DResult {
        val trimmed = trimTransparentWithMargin(renderedBitmap, marginPx = 12)
        val safeKey = "proc3d_${modelName.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24)}_${System.currentTimeMillis()}"
        val assetPair = AssetImportEngine.persistFullResMergedAssetPair(
            context = context,
            keyHint = safeKey,
            fullResBitmap = trimmed
        )

        val maxTargetW = artboardWidthPx.coerceAtLeast(256) * 0.68f
        val maxTargetH = artboardHeightPx.coerceAtLeast(256) * 0.68f
        val aspect = trimmed.width.toFloat() / trimmed.height.coerceAtLeast(1).toFloat()
        val layerW: Float
        val layerH: Float
        if (maxTargetW / aspect <= maxTargetH) {
            layerW = maxTargetW
            layerH = maxTargetW / aspect
        } else {
            layerH = maxTargetH
            layerW = maxTargetH * aspect
        }
        val posX = (artboardWidthPx - layerW) * 0.5f
        val posY = (artboardHeightPx - layerH) * 0.5f

        return BakedProcedural3DResult(
            assetPair = assetPair,
            trimmedWidthPx = trimmed.width,
            trimmedHeightPx = trimmed.height,
            targetLayerWidth = layerW,
            targetLayerHeight = layerH,
            targetPosX = posX,
            targetPosY = posY
        )
    }

    fun trimTransparentWithMargin(src: Bitmap, marginPx: Int = 12): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 2 || h <= 2) return src
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val a = (pixels[rowOff + x] ushr 24) and 0xFF
                if (a > 3) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return src
        val left = (minX - marginPx).coerceAtLeast(0)
        val top = (minY - marginPx).coerceAtLeast(0)
        val right = (maxX + marginPx + 1).coerceAtMost(w)
        val bottom = (maxY + marginPx + 1).coerceAtMost(h)
        val cropW = (right - left).coerceAtLeast(1)
        val cropH = (bottom - top).coerceAtLeast(1)
        if (left == 0 && top == 0 && cropW == w && cropH == h) return src
        return BitmapBoundsGuard.safeCreateSubBitmap(src, left, top, cropW, cropH)
    }

    private fun downscaleIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        val longest = max(w, h)
        if (longest <= maxDim) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        val nw = (w * ratio).roundToInt().coerceAtLeast(1)
        val nh = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, nw, nh, true)
    }
}
