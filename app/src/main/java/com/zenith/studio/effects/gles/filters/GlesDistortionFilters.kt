package com.zenith.studio.effects.gles.filters

import android.opengl.GLES20

/**
 * Modular GLES 2.0 Spatial Distortion Filters (`<300 LOC`).
 * Implements Pinch/Bulge exponential radial curves, Twirl/Vortex angular decay,
 * Sinusoidal Ripple/Wave, and Polar Coordinates mapping.
 */
object GlesDistortionFilters {

    private const val PINCH_BULGE_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uCenter;
        uniform float uRadius;
        uniform float uScale;

        void main() {
            vec2 p = vTexCoord - uCenter;
            float r = length(p);
            float safeR = max(uRadius, 0.01);
            vec2 uv = vTexCoord;
            if (r > 0.0001 && r < safeR) {
                float rPrime = r * pow(r / safeR, uScale);
                uv = uCenter + normalize(p) * rPrime;
            }
            gl_FragColor = texture2D(uTexture, clamp(uv, 0.0, 1.0));
        }
    """

    private const val TWIRL_VORTEX_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uCenter;
        uniform float uRadius;
        uniform float uAngleRad;

        void main() {
            vec2 p = vTexCoord - uCenter;
            float r = length(p);
            float safeR = max(uRadius, 0.01);
            vec2 uv = vTexCoord;
            if (r > 0.0001 && r < safeR) {
                float theta = atan(p.y, p.x) + uAngleRad * (1.0 - smoothstep(0.0, safeR, r));
                uv = uCenter + r * vec2(cos(theta), sin(theta));
            }
            gl_FragColor = texture2D(uTexture, clamp(uv, 0.0, 1.0));
        }
    """

    private const val RIPPLE_WAVE_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform float uAmplitude;
        uniform float uFrequency;
        uniform float uPhase;

        void main() {
            vec2 p = vTexCoord - vec2(0.5);
            float d = length(p);
            vec2 dir = d > 0.0001 ? p / d : vec2(0.0);
            vec2 uv = vTexCoord + dir * sin(d * uFrequency - uPhase) * uAmplitude;
            gl_FragColor = texture2D(uTexture, clamp(uv, 0.0, 1.0));
        }
    """

    private const val POLAR_COORDS_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uCenter;
        uniform float uMaxRadius;

        void main() {
            vec2 p = vTexCoord - uCenter;
            float r = length(p);
            float uPrime = atan(p.y, p.x) / 6.2831853 + 0.5;
            float vPrime = r / max(uMaxRadius, 0.01);
            gl_FragColor = texture2D(uTexture, clamp(vec2(uPrime, vPrime), 0.0, 1.0));
        }
    """

    class PinchBulgeFilter(
        private val centerX: Float,
        private val centerY: Float,
        private val radius: Float,
        private val scale: Float
    ) : GlesBaseFilter(PINCH_BULGE_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uCenter"), centerX, centerY)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uRadius"), radius)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uScale"), scale)
        }
    }

    class TwirlVortexFilter(
        private val centerX: Float,
        private val centerY: Float,
        private val radius: Float,
        private val angleRad: Float
    ) : GlesBaseFilter(TWIRL_VORTEX_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uCenter"), centerX, centerY)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uRadius"), radius)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uAngleRad"), angleRad)
        }
    }

    class RippleWaveFilter(
        private val amplitude: Float,
        private val frequency: Float,
        private val phase: Float
    ) : GlesBaseFilter(RIPPLE_WAVE_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uAmplitude"), amplitude)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uFrequency"), frequency)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uPhase"), phase)
        }
    }

    class PolarCoordinatesFilter(
        private val centerX: Float,
        private val centerY: Float,
        private val maxRadius: Float
    ) : GlesBaseFilter(POLAR_COORDS_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uCenter"), centerX, centerY)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uMaxRadius"), maxRadius)
        }
    }
}
