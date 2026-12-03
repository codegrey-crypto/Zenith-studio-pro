package com.zenith.studio.effects.gles.filters

import android.graphics.Color
import android.opengl.GLES20

/**
 * Modular GLES 2.0 Color Adjustment Filters (`<300 LOC`).
 * Implements Primary Color Grading (including Rodrigues' Hue Rotation) and Chroma Key Knockout.
 */
object GlesColorFilters {

    private const val PRIMARY_COLOR_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform float uBrightness;
        uniform float uContrast;
        uniform float uSaturation;
        uniform float uHueAngleRad;

        void main() {
            vec4 src = texture2D(uTexture, vTexCoord);
            vec3 c = (src.rgb - 0.5) * uContrast + 0.5 + uBrightness;
            float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
            c = mix(vec3(luma), c, uSaturation);

            // Rodrigues' Rotation Formula around w = (1/sqrt(3)) * (1, 1, 1)^T
            vec3 w = vec3(0.577350269);
            float cosA = cos(uHueAngleRad);
            float sinA = sin(uHueAngleRad);
            vec3 cRot = c * cosA + cross(w, c) * sinA + w * dot(w, c) * (1.0 - cosA);

            gl_FragColor = vec4(clamp(cRot, 0.0, 1.0), src.a);
        }
    """

    private const val CHROMA_KEY_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec3 uKeyColorRgb;
        uniform float uThreshold;
        uniform float uTolerance;

        vec2 rgbToCbCr(vec3 rgb) {
            float y = dot(rgb, vec3(0.2989, 0.5866, 0.1145));
            return vec2((rgb.b - y) * 0.5647, (rgb.r - y) * 0.7132);
        }

        void main() {
            vec4 src = texture2D(uTexture, vTexCoord);
            vec2 pChroma = rgbToCbCr(src.rgb);
            vec2 kChroma = rgbToCbCr(uKeyColorRgb);
            float deltaE = distance(pChroma, kChroma);
            float alpha = clamp((deltaE - uThreshold) / max(uTolerance, 0.0001), 0.0, 1.0);
            gl_FragColor = vec4(src.rgb * alpha, src.a * alpha);
        }
    """

    class PrimaryColorGradeFilter(
        private val brightness: Float,
        private val contrast: Float,
        private val saturation: Float,
        private val hueAngleRad: Float
    ) : GlesBaseFilter(PRIMARY_COLOR_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uBrightness"), brightness)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uContrast"), contrast)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSaturation"), saturation)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uHueAngleRad"), hueAngleRad)
        }
    }

    class ChromaKeyFilter(
        private val keyColorArgb: Long,
        private val threshold: Float,
        private val tolerance: Float
    ) : GlesBaseFilter(CHROMA_KEY_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            val c = keyColorArgb.toInt()
            GLES20.glUniform3f(
                GLES20.glGetUniformLocation(program, "uKeyColorRgb"),
                Color.red(c) / 255f,
                Color.green(c) / 255f,
                Color.blue(c) / 255f
            )
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uThreshold"), threshold)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uTolerance"), tolerance)
        }
    }
}
