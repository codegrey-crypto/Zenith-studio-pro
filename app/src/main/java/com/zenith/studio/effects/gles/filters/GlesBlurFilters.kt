package com.zenith.studio.effects.gles.filters

import android.opengl.GLES20

/**
 * Modular GLES 2.0 Blur Filters (`<300 LOC`).
 * Implements Dual-Kawase Downsample (4-tap), Dual-Kawase Upsample (8-tap),
 * Directional Motion Blur, and Edge-Preserving Bilateral Blur.
 */
object GlesBlurFilters {

    private const val DUAL_KAWASE_DOWN_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uResolution;
        uniform float uOffset;

        void main() {
            vec2 halfpixel = (0.5 / max(uResolution, vec2(1.0))) * uOffset;
            vec4 sum = texture2D(uTexture, vTexCoord) * 4.0;
            sum += texture2D(uTexture, vTexCoord - halfpixel);
            sum += texture2D(uTexture, vTexCoord + halfpixel);
            sum += texture2D(uTexture, vTexCoord + vec2(halfpixel.x, -halfpixel.y));
            sum += texture2D(uTexture, vTexCoord - vec2(halfpixel.x, -halfpixel.y));
            gl_FragColor = sum / 8.0;
        }
    """

    private const val DUAL_KAWASE_UP_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uResolution;
        uniform float uOffset;

        void main() {
            vec2 d = (0.5 / max(uResolution, vec2(1.0))) * uOffset;
            vec4 sum = texture2D(uTexture, vTexCoord + vec2(-d.x * 2.0, 0.0));
            sum += texture2D(uTexture, vTexCoord + vec2(-d.x, d.y)) * 2.0;
            sum += texture2D(uTexture, vTexCoord + vec2(0.0, d.y * 2.0));
            sum += texture2D(uTexture, vTexCoord + vec2(d.x, d.y)) * 2.0;
            sum += texture2D(uTexture, vTexCoord + vec2(d.x * 2.0, 0.0));
            sum += texture2D(uTexture, vTexCoord + vec2(d.x, -d.y)) * 2.0;
            sum += texture2D(uTexture, vTexCoord + vec2(0.0, -d.y * 2.0));
            sum += texture2D(uTexture, vTexCoord + vec2(-d.x, -d.y)) * 2.0;
            gl_FragColor = sum / 12.0;
        }
    """

    private const val MOTION_BLUR_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uResolution;
        uniform float uRadius;
        uniform float uAngleRad;

        void main() {
            vec2 stepVec = (vec2(cos(uAngleRad), sin(uAngleRad)) * uRadius) / max(uResolution, vec2(1.0));
            vec4 acc = vec4(0.0);
            for (int i = -5; i <= 5; ++i) {
                acc += texture2D(uTexture, clamp(vTexCoord + stepVec * (float(i) / 5.0), 0.0, 1.0));
            }
            gl_FragColor = acc / 11.0;
        }
    """

    private const val BILATERAL_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uResolution;
        uniform float uSigmaSpatial;
        uniform float uSigmaRange;

        void main() {
            vec4 center = texture2D(uTexture, vTexCoord);
            vec2 texel = 1.0 / max(uResolution, vec2(1.0));
            float twoSigmaS2 = 2.0 * max(uSigmaSpatial * uSigmaSpatial, 0.5);
            float twoSigmaR2 = 2.0 * max(uSigmaRange * uSigmaRange, 0.002);

            vec4 sum = vec4(0.0);
            float totalW = 0.0;
            for (int y = -2; y <= 2; ++y) {
                for (int x = -2; x <= 2; ++x) {
                    vec2 offPx = vec2(float(x), float(y));
                    vec4 s = texture2D(uTexture, clamp(vTexCoord + offPx * texel, 0.0, 1.0));
                    float ds2 = dot(offPx, offPx);
                    vec3 dc = s.rgb - center.rgb;
                    float dr2 = dot(dc, dc);
                    float w = exp(-ds2 / twoSigmaS2) * exp(-dr2 / twoSigmaR2);
                    sum += s * w;
                    totalW += w;
                }
            }
            gl_FragColor = sum / max(totalW, 0.0001);
        }
    """

    class DualKawaseDownsampleFilter(private val offset: Float) : GlesBaseFilter(DUAL_KAWASE_DOWN_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uOffset"), offset)
        }
    }

    class DualKawaseUpsampleFilter(private val offset: Float) : GlesBaseFilter(DUAL_KAWASE_UP_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uOffset"), offset)
        }
    }

    class MotionBlurFilter(
        private val radius: Float,
        private val angleRad: Float
    ) : GlesBaseFilter(MOTION_BLUR_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uRadius"), radius)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uAngleRad"), angleRad)
        }
    }

    class BilateralFilter(
        private val sigmaSpatial: Float,
        private val sigmaRange: Float
    ) : GlesBaseFilter(BILATERAL_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSigmaSpatial"), sigmaSpatial)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSigmaRange"), sigmaRange)
        }
    }
}
