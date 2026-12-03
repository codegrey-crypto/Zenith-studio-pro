package com.zenith.studio.effects.gles.filters

import android.opengl.GLES20

/**
 * Modular GLES 2.0 Procedural Filters (`<300 LOC`).
 * Implements 4-Plate Rotated CMYK Lithographic Halftone, Two-Pass Voronoi Stained Glass,
 * and Fractional Brownian Motion (fBm) Procedural Noise.
 */
object GlesProceduralFilters {

    private const val CMYK_HALFTONE_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uResolution;
        uniform float uFrequency;

        vec2 rotateGrid(vec2 p, float rad) {
            float c = cos(rad);
            float s = sin(rad);
            return vec2(c * p.x - s * p.y, s * p.x + c * p.y);
        }

        float halftoneTile(vec2 p, float luma) {
            vec2 gridPos = fract(p * uFrequency) - vec2(0.5);
            float dist = length(gridPos);
            float radius = sqrt(clamp(1.0 - luma, 0.0, 1.0)) * 0.7071;
            return step(dist, radius);
        }

        void main() {
            vec4 color = texture2D(uTexture, vTexCoord);
            float k = 1.0 - max(max(color.r, color.g), color.b);
            float invK = 1.0 / (1.0 - k + 1e-6);
            float c = (1.0 - color.r - k) * invK;
            float m = (1.0 - color.g - k) * invK;
            float y = (1.0 - color.b - k) * invK;

            vec2 fragCoord = vTexCoord * uResolution;
            vec2 normCoord = fragCoord / max(min(uResolution.x, uResolution.y), 1.0);

            float dotC = halftoneTile(rotateGrid(normCoord, 0.2618), 1.0 - c);
            float dotM = halftoneTile(rotateGrid(normCoord, 1.3090), 1.0 - m);
            float dotY = halftoneTile(rotateGrid(normCoord, 0.0000), 1.0 - y);
            float dotK = halftoneTile(rotateGrid(normCoord, 0.7854), 1.0 - k);

            vec3 cmyk = vec3(1.0);
            cmyk *= (1.0 - vec3(0.0, 1.0, 1.0) * dotC);
            cmyk *= (1.0 - vec3(1.0, 0.0, 1.0) * dotM);
            cmyk *= (1.0 - vec3(1.0, 1.0, 0.0) * dotY);
            cmyk *= (1.0 - vec3(1.0, 1.0, 1.0) * dotK);

            gl_FragColor = vec4(clamp(cmyk, 0.0, 1.0), color.a);
        }
    """

    private const val VORONOI_STAINED_GLASS_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uResolution;
        uniform float uCellScale;
        uniform float uBorderThickness;

        vec2 hash2(vec2 p) {
            p = vec2(dot(p, vec2(127.1, 311.7)), dot(p, vec2(269.5, 183.3)));
            return fract(sin(p) * 43758.5453123);
        }

        void main() {
            float safeScale = max(uCellScale, 4.0);
            vec2 fragCoord = vTexCoord * uResolution;
            vec2 p = fragCoord / safeScale;
            vec2 baseCell = floor(p);
            vec2 fraction = fract(p);

            vec2 primaryCenter = vec2(0.0);
            float minDist = 1e5;

            // Pass 1: Search 9 Neighboring Cells for F_1
            for (int y = -1; y <= 1; ++y) {
                for (int x = -1; x <= 1; ++x) {
                    vec2 neighbor = vec2(float(x), float(y));
                    vec2 featurePoint = hash2(baseCell + neighbor);
                    vec2 diff = neighbor + featurePoint - fraction;
                    float dist = dot(diff, diff);
                    if (dist < minDist) {
                        minDist = dist;
                        primaryCenter = baseCell + neighbor + featurePoint;
                    }
                }
            }

            // Pass 2: Search 25 Neighboring Cells for Orthogonal Border Distance (F_2 - F_1)
            float minBorderDist = 1e5;
            for (int y = -2; y <= 2; ++y) {
                for (int x = -2; x <= 2; ++x) {
                    vec2 neighbor = vec2(float(x), float(y));
                    vec2 featurePoint = hash2(baseCell + neighbor);
                    vec2 pointPos = baseCell + neighbor + featurePoint;
                    if (length(pointPos - primaryCenter) > 1e-4) {
                        vec2 midPoint = (primaryCenter + pointPos) * 0.5;
                        vec2 lineDir = normalize(pointPos - primaryCenter);
                        float distToEdge = dot((midPoint - p), lineDir);
                        minBorderDist = min(minBorderDist, distToEdge);
                    }
                }
            }

            vec2 centerUv = clamp((primaryCenter * safeScale) / max(uResolution, vec2(1.0)), 0.0, 1.0);
            vec4 cellColor = texture2D(uTexture, centerUv);
            float edgeFactor = smoothstep(0.0, uBorderThickness, minBorderDist);
            vec3 leadBorderColor = vec3(0.08, 0.08, 0.09);
            gl_FragColor = vec4(mix(leadBorderColor, cellColor.rgb, edgeFactor), cellColor.a);
        }
    """

    private const val FBM_NOISE_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uScaleAnisotropy;
        uniform float uPersistence;
        uniform float uMixStrength;

        float hash(vec2 p) {
            return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
        }

        float valueNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(hash(i + vec2(0.0, 0.0)), hash(i + vec2(1.0, 0.0)), u.x),
                mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x),
                u.y
            );
        }

        void main() {
            vec4 src = texture2D(uTexture, vTexCoord);
            vec2 uv = vTexCoord * uScaleAnisotropy;
            float fbm = 0.0;
            float amp = 0.5;
            float freq = 1.0;
            for (int octave = 0; octave < 5; ++octave) {
                fbm += amp * valueNoise(uv * freq);
                freq *= 2.0;
                amp *= uPersistence;
            }
            gl_FragColor = vec4(mix(src.rgb, vec3(fbm), uMixStrength), src.a);
        }
    """

    class CmykHalftoneFilter(private val frequency: Float) : GlesBaseFilter(CMYK_HALFTONE_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uFrequency"), frequency)
        }
    }

    class VoronoiStainedGlassFilter(
        private val cellScale: Float,
        private val borderThickness: Float
    ) : GlesBaseFilter(VORONOI_STAINED_GLASS_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uCellScale"), cellScale)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uBorderThickness"), borderThickness)
        }
    }

    class FbmNoiseFilter(
        private val scaleX: Float,
        private val scaleY: Float,
        private val persistence: Float,
        private val mixStrength: Float
    ) : GlesBaseFilter(FBM_NOISE_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uScaleAnisotropy"), scaleX, scaleY)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uPersistence"), persistence)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uMixStrength"), mixStrength)
        }
    }
}
