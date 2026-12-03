package com.zenith.studio.effects.styles

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Single Source of Truth Smooth Bevel & Emboss renderer shared across:
 * - Live viewport preview (`RenderMode.PREVIEW`)
 * - Offscreen artboard export (`RenderMode.EXPORT` at `1x`, `2x`, `3x`, `4x`)
 * - Both FX Stack (`bevel_emboss` / `ibis_bevel`) and Border & Shadow (`bevelEnabled`) passes
 *
 * Key WYSIWYG parity invariants:
 * 1. **Artboard-Space Normalization**: Bevel width [sizeLogicalPx] is expressed in artboard logical
 *    units and scaled by [pixelScale] (`bitmapPixels / artboardLogicalUnits`). Gradient magnitudes
 *    are normalized by the scaled blur span so bevel slope, highlight breadth, and shading intensity
 *    remain visually identical across `1x`, `2x`, and `3x` exports.
 * 2. **C²-Continuous Heightmap**: Uses a 3-pass separable sliding-window box blur (fast Gaussian
 *    approximation) over the alpha silhouette instead of raw discrete alpha step sampling,
 *    eliminating black interior cracks and harsh step bands on serif typography.
 * 3. **Alpha-Preserving & Clamped Compositing**: All RGB highlight/shadow channels are strictly
 *    clamped to `[0, 255]`, shadow darkening is attenuated gracefully across semi-transparent
 *    anti-aliased fringe pixels, and the exact original glyph alpha channel is preserved verbatim.
 * 4. **Clean Scratch Buffers**: Always clears acquired scratch bitmaps to transparent black before
 *    writing pixels so recycled `TexturePool` memory never bleeds through.
 */
object SmoothBevelEngine {

    /**
     * Applies a smooth Blinn-Phong bevel directly onto [src] (straight ARGB pixels via `getPixels`),
     * returning a newly acquired `ARGB_8888` [Bitmap] from [TexturePool] with identical dimensions.
     *
     * @param src Source straight/premultiplied Android bitmap containing the layer/glyph pixels.
     * @param depth Bevel relief strength (typically `0.1f..10f`).
     * @param sizeLogicalPx Bevel radius/softness in **artboard logical pixels**.
     * @param pixelScale Ratio of bitmap pixels to artboard logical pixels (`targetW / artboardBoundsW`).
     * @param angleDeg Light azimuth angle in degrees.
     * @param altitudeDeg Light elevation/altitude angle in degrees (`10f..85f`).
     * @param highlightColorArgb Specular/highlight tint color (ARGB int).
     * @param highlightOpacity Specular/shading blend strength (`0f..1f`).
     * @param shadowOpacity Shadow shading strength relative to [highlightOpacity] (`0f..1f`).
     * @param shininess Specular highlight sharpness exponent.
     */
    fun renderSmoothBevelBitmap(
        src: Bitmap,
        depth: Float,
        sizeLogicalPx: Float,
        pixelScale: Float = 1f,
        angleDeg: Float = 135f,
        altitudeDeg: Float = 45f,
        highlightColorArgb: Int = AndroidColor.WHITE,
        highlightOpacity: Float = 0.75f,
        shadowOpacity: Float = 0.65f,
        shininess: Float = 14f
    ): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val total = w * h

        val inPx = IntArray(total)
        val outPx = IntArray(total)
        src.getPixels(inPx, 0, w, 0, 0, w, h)

        val safeScale = pixelScale.coerceIn(0.15f, 8f)
        val scaledSizePx = (sizeLogicalPx.coerceAtLeast(1f) * safeScale).coerceIn(1f, 240f)
        val blurRadius = (scaledSizePx * 0.55f).roundToInt().coerceIn(1, 96)

        // 1. Build continuous alpha silhouette heightmap in [0.0f, 1.0f]
        val heightA = FloatArray(total)
        val heightB = FloatArray(total)
        for (i in 0 until total) {
            heightA[i] = ((inPx[i] ushr 24) and 0xFF) * (1f / 255f)
        }

        // 2. Three-pass separable box blur -> smooth C² Gaussian bevel slope (O(W*H), radius-independent cost)
        boxBlurFloatHorizontal(heightA, heightB, w, h, blurRadius)
        boxBlurFloatVertical(heightB, heightA, w, h, blurRadius)
        boxBlurFloatHorizontal(heightA, heightB, w, h, blurRadius)
        boxBlurFloatVertical(heightB, heightA, w, h, blurRadius)
        boxBlurFloatHorizontal(heightA, heightB, w, h, max(1, blurRadius / 2))
        boxBlurFloatVertical(heightB, heightA, w, h, max(1, blurRadius / 2))

        // 3. Light & Blinn-Phong half-vector setup
        val azRad = Math.toRadians(angleDeg.toDouble())
        val altRad = Math.toRadians(altitudeDeg.coerceIn(8f, 86f).toDouble())
        val lx = (cos(azRad) * cos(altRad)).toFloat()
        val ly = (-sin(azRad) * cos(altRad)).toFloat()
        val lz = sin(altRad).toFloat()

        // Half-vector H = normalize(L + V) where view vector V = (0, 0, 1)
        val hxRaw = lx
        val hyRaw = ly
        val hzRaw = lz + 1f
        val hInv = 1f / sqrt(hxRaw * hxRaw + hyRaw * hyRaw + hzRaw * hzRaw).coerceAtLeast(1e-4f)
        val hx = hxRaw * hInv
        val hy = hyRaw * hInv
        val hz = hzRaw * hInv

        val hiR = (highlightColorArgb shr 16) and 0xFF
        val hiG = (highlightColorArgb shr 8) and 0xFF
        val hiB = highlightColorArgb and 0xFF

        val effHighlightOp = highlightOpacity.coerceIn(0f, 1f)
        val effShadowOp = shadowOpacity.coerceIn(0f, 0.85f)
        val safeShininess = shininess.coerceIn(2f, 64f)

        // Normalize gradient by the effective blur span so 1x, 2x, 3x produce identical surface slopes!
        val gradStep = max(1, (safeScale * 0.75f).roundToInt().coerceAtMost(4))
        val spanNorm = (blurRadius.toFloat() / gradStep.toFloat()).coerceAtLeast(1f)
        val slopeGain = depth.coerceIn(0.05f, 12f) * spanNorm * 0.85f

        // 4. Evaluate smooth Sobel gradient, Blinn-Phong shading, and strictly clamped alpha-safe compositing
        for (y in 0 until h) {
            val row = y * w
            val yM = (y - gradStep).coerceAtLeast(0) * w
            val yP = (y + gradStep).coerceAtMost(h - 1) * w
            for (x in 0 until w) {
                val idx = row + x
                val px = inPx[idx]
                val a = (px ushr 24) and 0xFF
                if (a == 0) {
                    outPx[idx] = 0
                    continue
                }

                val xM = (x - gradStep).coerceAtLeast(0)
                val xP = (x + gradStep).coerceAtMost(w - 1)

                // 3x3 Sobel gradient on the smooth blurred heightfield (outward-pointing slope)
                val gx = (
                    (heightA[yM + xM] + 2f * heightA[row + xM] + heightA[yP + xM]) -
                        (heightA[yM + xP] + 2f * heightA[row + xP] + heightA[yP + xP])
                    ) * 0.125f
                val gy = (
                    (heightA[yM + xM] + 2f * heightA[yM + x] + heightA[yM + xP]) -
                        (heightA[yP + xM] + 2f * heightA[yP + x] + heightA[yP + xP])
                    ) * 0.125f

                // Surface normal N = normalize(gx * slopeGain, gy * slopeGain, 1)
                var nx = (gx * slopeGain).coerceIn(-6f, 6f)
                var ny = (gy * slopeGain).coerceIn(-6f, 6f)
                var nz = 1f
                val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
                nx *= invLen
                ny *= invLen
                nz *= invLen

                val slopeMag = sqrt(nx * nx + ny * ny).coerceIn(0f, 1f)
                val nDotL = (nx * lx + ny * ly + nz * lz).coerceIn(-1f, 1f)
                val deltaDiffuse = (nDotL - lz) * 1.45f

                // Smooth specular rim only where surface actually curves (slopeMag > 0)
                val nDotH = max(0f, nx * hx + ny * hy + nz * hz)
                val spec = (nDotH.pow(safeShininess) * slopeMag * 0.65f).coerceIn(0f, 1f)

                val baseR = (px shr 16) and 0xFF
                val baseG = (px shr 8) and 0xFF
                val baseB = px and 0xFF

                // Smooth anti-aliasing protection: gently taper shadow darkening on semi-transparent
                // glyph fringe pixels (alpha < ~35%) so dark/black outlines never form along edges.
                val aNorm = a * (1f / 255f)
                val aaShadowGuard = smoothstep(0.08f, 0.42f, aNorm)

                val outR: Int
                val outG: Int
                val outB: Int

                if (deltaDiffuse >= 0f) {
                    val hiMix = ((deltaDiffuse * 0.85f + spec) * effHighlightOp).coerceIn(0f, 1f)
                    outR = (baseR + (hiR - baseR) * hiMix).roundToInt().coerceIn(0, 255)
                    outG = (baseG + (hiG - baseG) * hiMix).roundToInt().coerceIn(0, 255)
                    outB = (baseB + (hiB - baseB) * hiMix).roundToInt().coerceIn(0, 255)
                } else {
                    val shMix = (-deltaDiffuse * effShadowOp * aaShadowGuard).coerceIn(0f, 0.72f)
                    val specAdd = (spec * effHighlightOp * 0.35f).coerceIn(0f, 0.5f)
                    val darkFactor = 1f - shMix
                    outR = (baseR * darkFactor + (hiR - baseR * darkFactor) * specAdd).roundToInt().coerceIn(0, 255)
                    outG = (baseG * darkFactor + (hiG - baseG * darkFactor) * specAdd).roundToInt().coerceIn(0, 255)
                    outB = (baseB * darkFactor + (hiB - baseB * darkFactor) * specAdd).roundToInt().coerceIn(0, 255)
                }

                outPx[idx] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.eraseColor(AndroidColor.TRANSPARENT)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Renders a standalone shading overlay (highlights + shadows only, transparent on flat interior)
     * from a white/colored alpha silhouette [silhouetteBitmap] so it can be composited strictly
     * inside any vector shape or typography fill (`SRC_OVER` / `SRC_ATOP`) without mutating fill gradients.
     */
    fun renderSmoothBevelOverlayBitmap(
        silhouetteBitmap: Bitmap,
        depth: Float,
        sizeLogicalPx: Float,
        pixelScale: Float = 1f,
        angleDeg: Float = 135f,
        altitudeDeg: Float = 45f,
        highlightColorArgb: Int = AndroidColor.WHITE,
        shadowColorArgb: Int = AndroidColor.BLACK,
        highlightStrength: Float = 0.65f,
        shadowStrength: Float = 0.45f,
        shininess: Float = 16f
    ): Bitmap {
        val w = silhouetteBitmap.width.coerceAtLeast(1)
        val h = silhouetteBitmap.height.coerceAtLeast(1)
        val total = w * h

        val inPx = IntArray(total)
        val outPx = IntArray(total)
        silhouetteBitmap.getPixels(inPx, 0, w, 0, 0, w, h)

        val safeScale = pixelScale.coerceIn(0.15f, 8f)
        val scaledSizePx = (sizeLogicalPx.coerceAtLeast(1f) * safeScale).coerceIn(1f, 240f)
        val blurRadius = (scaledSizePx * 0.55f).roundToInt().coerceIn(1, 96)

        val heightA = FloatArray(total)
        val heightB = FloatArray(total)
        for (i in 0 until total) {
            heightA[i] = ((inPx[i] ushr 24) and 0xFF) * (1f / 255f)
        }

        boxBlurFloatHorizontal(heightA, heightB, w, h, blurRadius)
        boxBlurFloatVertical(heightB, heightA, w, h, blurRadius)
        boxBlurFloatHorizontal(heightA, heightB, w, h, blurRadius)
        boxBlurFloatVertical(heightB, heightA, w, h, blurRadius)
        boxBlurFloatHorizontal(heightA, heightB, w, h, max(1, blurRadius / 2))
        boxBlurFloatVertical(heightB, heightA, w, h, max(1, blurRadius / 2))

        val azRad = Math.toRadians(angleDeg.toDouble())
        val altRad = Math.toRadians(altitudeDeg.coerceIn(8f, 86f).toDouble())
        val lx = (cos(azRad) * cos(altRad)).toFloat()
        val ly = (-sin(azRad) * cos(altRad)).toFloat()
        val lz = sin(altRad).toFloat()

        val hxRaw = lx
        val hyRaw = ly
        val hzRaw = lz + 1f
        val hInv = 1f / sqrt(hxRaw * hxRaw + hyRaw * hyRaw + hzRaw * hzRaw).coerceAtLeast(1e-4f)
        val hx = hxRaw * hInv
        val hy = hyRaw * hInv
        val hz = hzRaw * hInv

        val hiR = (highlightColorArgb shr 16) and 0xFF
        val hiG = (highlightColorArgb shr 8) and 0xFF
        val hiB = highlightColorArgb and 0xFF

        val shR = (shadowColorArgb shr 16) and 0xFF
        val shG = (shadowColorArgb shr 8) and 0xFF
        val shB = shadowColorArgb and 0xFF

        val gradStep = max(1, (safeScale * 0.75f).roundToInt().coerceAtMost(4))
        val spanNorm = (blurRadius.toFloat() / gradStep.toFloat()).coerceAtLeast(1f)
        val slopeGain = depth.coerceIn(0.05f, 12f) * spanNorm * 0.85f
        val safeShininess = shininess.coerceIn(2f, 64f)

        for (y in 0 until h) {
            val row = y * w
            val yM = (y - gradStep).coerceAtLeast(0) * w
            val yP = (y + gradStep).coerceAtMost(h - 1) * w
            for (x in 0 until w) {
                val idx = row + x
                val a = (inPx[idx] ushr 24) and 0xFF
                if (a == 0) {
                    outPx[idx] = 0
                    continue
                }

                val xM = (x - gradStep).coerceAtLeast(0)
                val xP = (x + gradStep).coerceAtMost(w - 1)

                val gx = (
                    (heightA[yM + xM] + 2f * heightA[row + xM] + heightA[yP + xM]) -
                        (heightA[yM + xP] + 2f * heightA[row + xP] + heightA[yP + xP])
                    ) * 0.125f
                val gy = (
                    (heightA[yM + xM] + 2f * heightA[yM + x] + heightA[yM + xP]) -
                        (heightA[yP + xM] + 2f * heightA[yP + x] + heightA[yP + xP])
                    ) * 0.125f

                var nx = (gx * slopeGain).coerceIn(-6f, 6f)
                var ny = (gy * slopeGain).coerceIn(-6f, 6f)
                var nz = 1f
                val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
                nx *= invLen
                ny *= invLen
                nz *= invLen

                val slopeMag = sqrt(nx * nx + ny * ny).coerceIn(0f, 1f)
                val nDotL = (nx * lx + ny * ly + nz * lz).coerceIn(-1f, 1f)
                val deltaDiffuse = (nDotL - lz) * 1.45f
                val nDotH = max(0f, nx * hx + ny * hy + nz * hz)
                val spec = (nDotH.pow(safeShininess) * slopeMag * 0.65f).coerceIn(0f, 1f)

                val aNorm = a * (1f / 255f)
                val aaShadowGuard = smoothstep(0.08f, 0.42f, aNorm)

                if (deltaDiffuse >= 0f) {
                    val alphaF = ((deltaDiffuse * 0.85f + spec) * highlightStrength * aNorm).coerceIn(0f, 1f)
                    val outA = (alphaF * 255f).roundToInt().coerceIn(0, 255)
                    outPx[idx] = if (outA > 0) (outA shl 24) or (hiR shl 16) or (hiG shl 8) or hiB else 0
                } else {
                    val alphaF = (-deltaDiffuse * shadowStrength * aNorm * aaShadowGuard).coerceIn(0f, 0.72f)
                    val outA = (alphaF * 255f).roundToInt().coerceIn(0, 255)
                    outPx[idx] = if (outA > 0) (outA shl 24) or (shR shl 16) or (shG shl 8) or shB else 0
                }
            }
        }

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.eraseColor(AndroidColor.TRANSPARENT)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun boxBlurFloatHorizontal(
        src: FloatArray,
        dst: FloatArray,
        w: Int,
        h: Int,
        radius: Int
    ) {
        val r = radius.coerceAtLeast(1)
        val invDiv = 1f / (2 * r + 1).toFloat()
        for (y in 0 until h) {
            val row = y * w
            var acc = 0f
            // Out-of-bounds is treated as 0.0 (transparent exterior) so glyph edges always slope cleanly
            // down to 0 instead of clamping to opaque pixels at the bitmap boundary!
            for (k in -r..r) {
                if (k in 0 until w) {
                    acc += src[row + k]
                }
            }
            for (x in 0 until w) {
                dst[row + x] = acc * invDiv
                val removeIdx = x - r
                val addIdx = x + r + 1
                if (removeIdx in 0 until w) acc -= src[row + removeIdx]
                if (addIdx in 0 until w) acc += src[row + addIdx]
            }
        }
    }

    private fun boxBlurFloatVertical(
        src: FloatArray,
        dst: FloatArray,
        w: Int,
        h: Int,
        radius: Int
    ) {
        val r = radius.coerceAtLeast(1)
        val invDiv = 1f / (2 * r + 1).toFloat()
        for (x in 0 until w) {
            var acc = 0f
            for (k in -r..r) {
                if (k in 0 until h) {
                    acc += src[k * w + x]
                }
            }
            for (y in 0 until h) {
                dst[y * w + x] = acc * invDiv
                val removeY = y - r
                val addY = y + r + 1
                if (removeY in 0 until h) acc -= src[removeY * w + x]
                if (addY in 0 until h) acc += src[addY * w + x]
            }
        }
    }
}
