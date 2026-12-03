package com.zenith.studio.effects.gpu.shaders

import android.graphics.Bitmap
import android.graphics.Color
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Single-Pass O(1) Analytical Rounded-Rectangle Gaussian Shadow (Evan Wallace CC0 Method).
 *
 * Computes the exact Gaussian convolution of a rounded rectangle analytically using a fast
 * polynomial approximation of the error function `erf(x)` — eliminating offscreen FBO allocation
 * and multi-pass blur entirely for axis-aligned rounded rectangle UI cards and vector panels.
 *
 * Provides:
 * - [ROUNDED_RECT_SHADOW_GLSL300] for OpenGL ES 3.00 pipelines.
 * - [ROUNDED_RECT_SHADOW_AGSL] for Android 13+ Skia `RuntimeShader` rendering.
 * - [evaluateRoundedRectShadowAlpha] and [renderAnalyticalRoundedRectShadowBitmap] for deterministic
 *   O(1) per-pixel Canvas / headless evaluation.
 */
object AnalyticalShadowShader {

    const val ROUNDED_RECT_SHADOW_GLSL300: String = """#version 300 es
precision highp float;
in vec2 vLocalPos;
uniform vec4 uBoxRect;     // (left, top, right, bottom)
uniform float uCorner;     // clamped corner radius
uniform float uSigma;      // gaussian standard deviation in px
uniform vec4 uShadowColor; // premultiplied rgba
out vec4 fragColor;

vec4 erfApprox(vec4 x) {
    vec4 s = sign(x), a = abs(x);
    x = 1.0 + (0.278393 + (0.230389 + 0.078108 * (a * a)) * a) * a;
    x *= x;
    return s - s / (x * x);
}

vec2 roundedBoxShadowX(float x, float y, float sigma, float corner, vec2 halfSize) {
    float delta = min(halfSize.y - corner - abs(y), 0.0);
    float curved = halfSize.x - corner + sqrt(max(0.0, corner * corner - delta * delta));
    vec4 integral = 0.5 + 0.5 * erfApprox((x + vec2(-curved, curved)) * (sqrt(0.5) / max(sigma, 0.5)));
    return vec2(integral.y - integral.x, 0.0);
}

float roundedBoxShadow(vec2 lower, vec2 upper, vec2 point, float sigma, float corner) {
    vec2 center = (lower + upper) * 0.5;
    vec2 halfSize = (upper - lower) * 0.5;
    vec2 p = point - center;
    float low = p.y - halfSize.y;
    float high = p.y + halfSize.y;
    float start = clamp(-3.0 * sigma, low, high);
    float end = clamp(3.0 * sigma, low, high);
    float step = (end - start) / 4.0;
    float y = start + step * 0.5;
    float value = 0.0;
    for (int i = 0; i < 4; i++) {
        float xInt = roundedBoxShadowX(p.x, p.y - y, sigma, corner, halfSize).x;
        float g = exp(-0.5 * (y * y) / (sigma * sigma)) / (sqrt(6.2831853) * sigma);
        value += xInt * g * step;
        y += step;
    }
    return clamp(value, 0.0, 1.0);
}

void main() {
    float alpha = roundedBoxShadow(uBoxRect.xy, uBoxRect.zw, vLocalPos, max(uSigma, 0.5), uCorner);
    fragColor = uShadowColor * alpha;
}
"""

    const val ROUNDED_RECT_SHADOW_AGSL: String = """
uniform float4 uBoxRect;
uniform float uCorner;
uniform float uSigma;
uniform half4 uShadowColor;

float erfApproxScalar(float x) {
    float s = sign(x);
    float a = abs(x);
    float t = 1.0 + (0.278393 + (0.230389 + 0.078108 * (a * a)) * a) * a;
    t *= t;
    return s - s / (t * t);
}

float roundedBoxShadowX(float x, float y, float sigma, float corner, float2 halfSize) {
    float delta = min(halfSize.y - corner - abs(y), 0.0);
    float curved = halfSize.x - corner + sqrt(max(0.0, corner * corner - delta * delta));
    float invDenom = 0.70710678 / max(sigma, 0.5);
    float i0 = 0.5 + 0.5 * erfApproxScalar((x - curved) * invDenom);
    float i1 = 0.5 + 0.5 * erfApproxScalar((x + curved) * invDenom);
    return i1 - i0;
}

half4 main(float2 fragCoord) {
    float2 lower = uBoxRect.xy;
    float2 upper = uBoxRect.zw;
    float2 center = (lower + upper) * 0.5;
    float2 halfSize = (upper - lower) * 0.5;
    float2 p = fragCoord - center;
    float sigma = max(uSigma, 0.5);
    float corner = min(uCorner, min(halfSize.x, halfSize.y));
    float low = p.y - halfSize.y;
    float high = p.y + halfSize.y;
    float start = clamp(-3.0 * sigma, low, high);
    float end = clamp(3.0 * sigma, low, high);
    float step = (end - start) / 4.0;
    float y = start + step * 0.5;
    float value = 0.0;
    for (int i = 0; i < 4; i++) {
        float xInt = roundedBoxShadowX(p.x, p.y - y, sigma, corner, halfSize);
        float g = exp(-0.5 * (y * y) / (sigma * sigma)) / (2.50662827 * sigma);
        value += xInt * g * step;
        y += step;
    }
    return uShadowColor * half(clamp(value, 0.0, 1.0));
}
"""

    private const val SQRT_HALF = 0.70710678f
    private const val SQRT_TWO_PI = 2.50662827f

    fun erfApprox(x: Float): Float {
        val s = sign(x)
        val a = abs(x)
        var t = 1f + (0.278393f + (0.230389f + 0.078108f * (a * a)) * a) * a
        t *= t
        return s - s / (t * t)
    }

    /**
     * Evaluates the analytical Gaussian-blurred rounded-rectangle shadow alpha at `(px, py)`
     * in O(1) constant time (zero offscreen blur passes).
     */
    fun evaluateRoundedRectShadowAlpha(
        px: Float,
        py: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        sigma: Float,
        cornerRadius: Float
    ): Float {
        val halfW = ((right - left) * 0.5f).coerceAtLeast(0.5f)
        val halfH = ((bottom - top) * 0.5f).coerceAtLeast(0.5f)
        val cx = (left + right) * 0.5f
        val cy = (top + bottom) * 0.5f
        val x = px - cx
        val yRel = py - cy
        val s = sigma.coerceAtLeast(0.5f)
        val corner = cornerRadius.coerceIn(0f, min(halfW, halfH))

        // Fast-path exact 2D separable erf when corner radius is zero
        if (corner <= 0.01f) {
            val inv = SQRT_HALF / s
            val ix = 0.5f * (erfApprox((x + halfW) * inv) - erfApprox((x - halfW) * inv))
            val iy = 0.5f * (erfApprox((yRel + halfH) * inv) - erfApprox((yRel - halfH) * inv))
            return (ix * iy).coerceIn(0f, 1f)
        }

        val low = yRel - halfH
        val high = yRel + halfH
        val start = (-3f * s).coerceIn(low, high)
        val end = (3f * s).coerceIn(low, high)
        val step = (end - start) * 0.25f
        if (step <= 1e-4f) return 0f

        val inv = SQRT_HALF / s
        val invTwoSigmaSq = 0.5f / (s * s)
        val normG = 1f / (SQRT_TWO_PI * s)
        var y = start + step * 0.5f
        var value = 0f
        for (i in 0 until 4) {
            val sampleY = yRel - y
            val delta = min(halfH - corner - abs(sampleY), 0f)
            val curved = halfW - corner + sqrt(max(0f, corner * corner - delta * delta))
            val xInt = 0.5f * (erfApprox((x + curved) * inv) - erfApprox((x - curved) * inv))
            val g = exp(-(y * y) * invTwoSigmaSq) * normG
            value += xInt * g * step
            y += step
        }
        return value.coerceIn(0f, 1f)
    }

    /**
     * Renders a compact analytical rounded-rect shadow bitmap using [TexturePool], leveraging
     * quadrant symmetry (computing only 1/4 of pixels and mirroring across X/Y axes).
     */
    fun renderAnalyticalRoundedRectShadowBitmap(
        boxWidthPx: Float,
        boxHeightPx: Float,
        cornerRadiusPx: Float,
        sigmaPx: Float,
        shadowColorArgb: Int,
        shadowOpacity: Float,
        paddingPx: Int,
        scale: Float = 0.5f
    ): Bitmap {
        val safeScale = scale.coerceIn(0.25f, 1f)
        val totalW = ((boxWidthPx + paddingPx * 2f) * safeScale).toInt().coerceIn(16, 1024)
        val totalH = ((boxHeightPx + paddingPx * 2f) * safeScale).toInt().coerceIn(16, 1024)
        val out = TexturePool.acquireBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(totalW * totalH)

        val scaledPad = paddingPx * safeScale
        val scaledBoxW = boxWidthPx * safeScale
        val scaledBoxH = boxHeightPx * safeScale
        val scaledSigma = (sigmaPx * safeScale).coerceAtLeast(0.5f)
        val scaledCorner = cornerRadiusPx * safeScale

        val left = scaledPad
        val top = scaledPad
        val right = scaledPad + scaledBoxW
        val bottom = scaledPad + scaledBoxH

        val baseR = Color.red(shadowColorArgb)
        val baseG = Color.green(shadowColorArgb)
        val baseB = Color.blue(shadowColorArgb)
        val baseA = (Color.alpha(shadowColorArgb) / 255f) * shadowOpacity.coerceIn(0f, 1f)

        val halfW = (totalW + 1) / 2
        val halfH = (totalH + 1) / 2

        for (y in 0 until halfH) {
            val py = y + 0.5f
            val mirrorY = totalH - 1 - y
            val rowTop = y * totalW
            val rowBot = mirrorY * totalW
            for (x in 0 until halfW) {
                val px = x + 0.5f
                val alpha = evaluateRoundedRectShadowAlpha(
                    px = px,
                    py = py,
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    sigma = scaledSigma,
                    cornerRadius = scaledCorner
                )
                val a8 = (alpha * baseA * 255f + 0.5f).toInt().coerceIn(0, 255)
                val argb = if (a8 == 0) 0 else (a8 shl 24) or (baseR shl 16) or (baseG shl 8) or baseB
                val mirrorX = totalW - 1 - x
                pixels[rowTop + x] = argb
                pixels[rowTop + mirrorX] = argb
                pixels[rowBot + x] = argb
                pixels[rowBot + mirrorX] = argb
            }
        }
        out.setPixels(pixels, 0, totalW, 0, 0, totalW, totalH)
        return out
    }
}
