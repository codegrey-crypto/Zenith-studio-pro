package com.zenith.studio.effects.styles

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Bevel & Emboss Blinn-Phong Surface Lighting Shader (`<300 LOC`).
 *
 * Evaluates surface normal vectors by sampling the alpha channel in an 8-neighborhood
 * cross-pattern to compute partial spatial derivatives `dAlpha/dx` and `dAlpha/dy`:
 * - `N = normalize(-dAlpha/dx, -dAlpha/dy, 1.0 / depth)`
 * - Evaluates `N` against directional light vector `L` and half-vector `H` using Blinn-Phong:
 *   `I = k_a + k_d * max(N . L, 0.0) + k_s * max(N . H, 0.0)^shininess`
 */
object BevelEmbossShader {

    const val BLINN_PHONG_BEVEL_AGSL = """
        uniform shader image;
        uniform float2 resolution;
        uniform float depth;
        uniform float3 lightDir;
        uniform float3 halfVec;
        uniform float kAmbient;
        uniform float kDiffuse;
        uniform float kSpecular;
        uniform float shininess;

        vec4 main(vec2 fragCoord) {
            vec4 center = image.eval(fragCoord);
            if (center.a <= 0.004) {
                return vec4(0.0);
            }
            vec3 straightRgb = clamp(center.rgb / max(center.a, 0.004), 0.0, 1.0);

            // 8-neighborhood Sobel/Cross Alpha Gradient Sampling
            float aTL = image.eval(fragCoord + vec2(-1.0, -1.0)).a;
            float aT  = image.eval(fragCoord + vec2( 0.0, -1.0)).a;
            float aTR = image.eval(fragCoord + vec2( 1.0, -1.0)).a;
            float aL  = image.eval(fragCoord + vec2(-1.0,  0.0)).a;
            float aR  = image.eval(fragCoord + vec2( 1.0,  0.0)).a;
            float aBL = image.eval(fragCoord + vec2(-1.0,  1.0)).a;
            float aB  = image.eval(fragCoord + vec2( 0.0,  1.0)).a;
            float aBR = image.eval(fragCoord + vec2( 1.0,  1.0)).a;

            float dAlphaDx = ((aTR + 2.0 * aR + aBR) - (aTL + 2.0 * aL + aBL)) * 0.25;
            float dAlphaDy = ((aBL + 2.0 * aB + aBR) - (aTL + 2.0 * aT + aTR)) * 0.25;

            // Surface normal vector N = normalize(-dAlpha/dx, -dAlpha/dy, 1.0 / depth)
            float invDepth = 1.0 / max(depth, 0.05);
            vec3 normal = normalize(vec3(-dAlphaDx, -dAlphaDy, invDepth));

            // Blinn-Phong Reflection Model with anti-aliased fringe shadow protection
            float nDotL = max(dot(normal, lightDir), 0.0);
            float nDotH = max(dot(normal, halfVec), 0.0);
            float spec = pow(nDotH, max(shininess, 1.0)) * kSpecular;
            float aaGuard = smoothstep(0.08, 0.42, center.a);
            float shadowTerm = clamp(max(dot(normal, -lightDir), 0.0) * kDiffuse * 0.55 * aaGuard, 0.0, 0.72);
            float litGain = clamp(0.85 + (kAmbient + kDiffuse * nDotL) * 0.35, 0.25, 1.35);
            vec3 litColor = clamp(straightRgb * litGain + vec3(spec) - straightRgb * shadowTerm, 0.0, 1.0);
            return vec4(litColor * center.a, center.a);
        }
    """

    const val BLINN_PHONG_BEVEL_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uResolution;
        uniform float uDepth;
        uniform vec3 uLightDir;
        uniform vec3 uHalfVec;
        uniform float uAmbient;
        uniform float uDiffuse;
        uniform float uSpecular;
        uniform float uShininess;

        void main() {
            vec4 center = texture2D(uTexture, vTexCoord);
            if (center.a <= 0.004) {
                gl_FragColor = vec4(0.0);
                return;
            }
            vec3 straightRgb = clamp(center.rgb / max(center.a, 0.004), 0.0, 1.0);
            vec2 texel = 1.0 / max(uResolution, vec2(1.0));
            float aTL = texture2D(uTexture, vTexCoord + vec2(-texel.x, -texel.y)).a;
            float aT  = texture2D(uTexture, vTexCoord + vec2( 0.0,     -texel.y)).a;
            float aTR = texture2D(uTexture, vTexCoord + vec2( texel.x, -texel.y)).a;
            float aL  = texture2D(uTexture, vTexCoord + vec2(-texel.x,  0.0)).a;
            float aR  = texture2D(uTexture, vTexCoord + vec2( texel.x,  0.0)).a;
            float aBL = texture2D(uTexture, vTexCoord + vec2(-texel.x,  texel.y)).a;
            float aB  = texture2D(uTexture, vTexCoord + vec2( 0.0,      texel.y)).a;
            float aBR = texture2D(uTexture, vTexCoord + vec2( texel.x,  texel.y)).a;

            float dAx = ((aTR + 2.0 * aR + aBR) - (aTL + 2.0 * aL + aBL)) * 0.25;
            float dAy = ((aBL + 2.0 * aB + aBR) - (aTL + 2.0 * aT + aTR)) * 0.25;

            vec3 normal = normalize(vec3(-dAx, -dAy, 1.0 / max(uDepth, 0.05)));
            float nDotL = max(dot(normal, uLightDir), 0.0);
            float nDotH = max(dot(normal, uHalfVec), 0.0);
            float spec = pow(nDotH, max(uShininess, 1.0)) * uSpecular;
            float aaGuard = smoothstep(0.08, 0.42, center.a);
            float shadowTerm = clamp(max(dot(normal, -uLightDir), 0.0) * uDiffuse * 0.55 * aaGuard, 0.0, 0.72);
            float litGain = clamp(0.85 + (uAmbient + uDiffuse * nDotL) * 0.35, 0.25, 1.35);
            vec3 litColor = clamp(straightRgb * litGain + vec3(spec) - straightRgb * shadowTerm, 0.0, 1.0);
            gl_FragColor = vec4(litColor * center.a, center.a);
        }
    """

    /**
     * Computes normalized directional light vector `L` and half-vector `H = normalize(L + V)`
     * where `V = (0, 0, 1)` is the orthographic view vector.
     */
    fun computeLightAndHalfVectors(lightAngleDeg: Float, elevationDeg: Float = 35f): Pair<FloatArray, FloatArray> {
        val azRad = Math.toRadians(lightAngleDeg.toDouble())
        val elRad = Math.toRadians(elevationDeg.coerceIn(10f, 85f).toDouble())
        val cosEl = cos(elRad).toFloat()
        val lx = (cos(azRad).toFloat() * cosEl)
        val ly = (sin(azRad).toFloat() * cosEl)
        val lz = sin(elRad).toFloat()
        val lLen = sqrt(lx * lx + ly * ly + lz * lz).coerceAtLeast(1e-5f)
        val lNorm = floatArrayOf(lx / lLen, ly / lLen, lz / lLen)

        // View vector V = (0, 0, 1) -> H = normalize(L + V)
        val hx = lNorm[0]
        val hy = lNorm[1]
        val hz = lNorm[2] + 1.0f
        val hLen = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(1e-5f)
        val hNorm = floatArrayOf(hx / hLen, hy / hLen, hz / hLen)
        return lNorm to hNorm
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun bindBevelUniforms(
        shader: RuntimeShader,
        depth: Float,
        lightAngleDeg: Float,
        ambient: Float = 0.25f,
        diffuse: Float = 0.65f,
        specular: Float = 0.60f,
        shininess: Float = 24f
    ) {
        val (lVec, hVec) = computeLightAndHalfVectors(lightAngleDeg)
        shader.setFloatUniform("depth", depth.coerceIn(0.1f, 32f))
        shader.setFloatUniform("lightDir", lVec[0], lVec[1], lVec[2])
        shader.setFloatUniform("halfVec", hVec[0], hVec[1], hVec[2])
        shader.setFloatUniform("kAmbient", ambient)
        shader.setFloatUniform("kDiffuse", diffuse)
        shader.setFloatUniform("kSpecular", specular)
        shader.setFloatUniform("shininess", shininess)
    }

    /**
     * Single-source-of-truth Blinn-Phong Smooth Bevel & Emboss pass onto [targetCanvas] over [sourceBitmap].
     * Always executes the identical [SmoothBevelEngine] heightmap pipeline on both hardware-accelerated
     * preview canvases and software offscreen export canvases so preview and export match pixel-for-pixel.
     */
    fun renderBevelEmboss(
        targetCanvas: Canvas,
        sourceBitmap: Bitmap,
        bounds: RectF,
        depth: Float,
        lightAngleDeg: Float = 135f,
        ambient: Float = 0.25f,
        diffuse: Float = 0.65f,
        specular: Float = 0.60f,
        shininess: Float = 24f,
        sizeLogicalPx: Float = 8f,
        pixelScale: Float = 1f
    ) {
        val w = sourceBitmap.width
        val h = sourceBitmap.height
        if (w < 2 || h < 2) return
        val outBmp = SmoothBevelEngine.renderSmoothBevelBitmap(
            src = sourceBitmap,
            depth = depth.coerceIn(0.2f, 12f) * 0.45f,
            sizeLogicalPx = sizeLogicalPx.coerceIn(2f, 48f),
            pixelScale = pixelScale,
            angleDeg = lightAngleDeg,
            altitudeDeg = 42f,
            highlightColorArgb = Color.WHITE,
            highlightOpacity = specular.coerceIn(0.1f, 1f),
            shadowOpacity = (diffuse * 0.8f).coerceIn(0.1f, 0.72f),
            shininess = shininess.coerceIn(4f, 48f)
        )
        try {
            val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            targetCanvas.drawBitmap(outBmp, null, bounds, drawPaint)
        } finally {
            com.zenith.studio.effects.memory.TexturePool.releaseBitmap(outBmp)
        }
    }
}
