package com.zenith.studio.effects.gles.filters

import android.opengl.GLES20

/**
 * Modular GLES 2.0 Painterly & NPR Filters (`<300 LOC`).
 * Implements Structure-Tensor-Aligned Anisotropic Kuwahara and Comic Book Toon (Sobel Ink).
 */
object GlesPainterlyFilters {

    private const val ANISOTROPIC_KUWAHARA_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uResolution;
        uniform float uRadius;

        vec2 rotate(vec2 p, float angle) {
            float c = cos(angle);
            float s = sin(angle);
            return vec2(c * p.x - s * p.y, s * p.x + c * p.y);
        }

        float luma(vec3 rgb) {
            return dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        }

        void main() {
            vec2 texel = 1.0 / max(uResolution, vec2(1.0));
            float tl = luma(texture2D(uTexture, vTexCoord + vec2(-texel.x, -texel.y)).rgb);
            float tc = luma(texture2D(uTexture, vTexCoord + vec2( 0.0,     -texel.y)).rgb);
            float tr = luma(texture2D(uTexture, vTexCoord + vec2( texel.x, -texel.y)).rgb);
            float ml = luma(texture2D(uTexture, vTexCoord + vec2(-texel.x,  0.0)).rgb);
            float mr = luma(texture2D(uTexture, vTexCoord + vec2( texel.x,  0.0)).rgb);
            float bl = luma(texture2D(uTexture, vTexCoord + vec2(-texel.x,  texel.y)).rgb);
            float bc = luma(texture2D(uTexture, vTexCoord + vec2( 0.0,      texel.y)).rgb);
            float br = luma(texture2D(uTexture, vTexCoord + vec2( texel.x,  texel.y)).rgb);

            float ix = (tr + 2.0 * mr + br) - (tl + 2.0 * ml + bl);
            float iy = (bl + 2.0 * bc + br) - (tl + 2.0 * tc + tr);
            float theta = 0.5 * atan(2.0 * ix * iy, ix * ix - iy * iy);

            vec4 m0 = vec4(0.0); vec4 s0 = vec4(0.0);
            vec4 m1 = vec4(0.0); vec4 s1 = vec4(0.0);
            vec4 m2 = vec4(0.0); vec4 s2 = vec4(0.0);
            vec4 m3 = vec4(0.0); vec4 s3 = vec4(0.0);

            int r = int(clamp(uRadius, 1.0, 4.0));
            float fr = float(r);
            float n = float((r + 1) * (r + 1));

            for (int y = 0; y <= 4; ++y) {
                if (y > r) break;
                for (int x = 0; x <= 4; ++x) {
                    if (x > r) break;
                    vec2 xy = vec2(float(x), float(y));

                    vec4 c0 = texture2D(uTexture, clamp(vTexCoord + rotate(vec2(-fr, -fr) + xy, theta) * texel, 0.0, 1.0));
                    m0 += c0; s0 += c0 * c0;

                    vec4 c1 = texture2D(uTexture, clamp(vTexCoord + rotate(vec2(0.0, -fr) + xy, theta) * texel, 0.0, 1.0));
                    m1 += c1; s1 += c1 * c1;

                    vec4 c2 = texture2D(uTexture, clamp(vTexCoord + rotate(vec2(-fr, 0.0) + xy, theta) * texel, 0.0, 1.0));
                    m2 += c2; s2 += c2 * c2;

                    vec4 c3 = texture2D(uTexture, clamp(vTexCoord + rotate(xy, theta) * texel, 0.0, 1.0));
                    m3 += c3; s3 += c3 * c3;
                }
            }

            m0 /= n; s0 = abs(s0 / n - m0 * m0);
            m1 /= n; s1 = abs(s1 / n - m1 * m1);
            m2 /= n; s2 = abs(s2 / n - m2 * m2);
            m3 /= n; s3 = abs(s3 / n - m3 * m3);

            float v0 = s0.r + s0.g + s0.b;
            float v1 = s1.r + s1.g + s1.b;
            float v2 = s2.r + s2.g + s2.b;
            float v3 = s3.r + s3.g + s3.b;

            float minVar = v0;
            vec4 outCol = m0;
            if (v1 < minVar) { minVar = v1; outCol = m1; }
            if (v2 < minVar) { minVar = v2; outCol = m2; }
            if (v3 < minVar) { outCol = m3; }
            gl_FragColor = outCol;
        }
    """

    private const val COMIC_TOON_GLSL = """
        precision mediump float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uResolution;
        uniform float uQuantLevels;
        uniform float uEdgeThreshold;

        float luma(vec3 c) {
            return dot(c, vec3(0.2126, 0.7152, 0.0722));
        }

        void main() {
            vec2 texel = 1.0 / max(uResolution, vec2(1.0));
            vec4 src = texture2D(uTexture, vTexCoord);
            float tl = luma(texture2D(uTexture, vTexCoord + vec2(-texel.x, -texel.y)).rgb);
            float tc = luma(texture2D(uTexture, vTexCoord + vec2( 0.0,     -texel.y)).rgb);
            float tr = luma(texture2D(uTexture, vTexCoord + vec2( texel.x, -texel.y)).rgb);
            float ml = luma(texture2D(uTexture, vTexCoord + vec2(-texel.x,  0.0)).rgb);
            float mr = luma(texture2D(uTexture, vTexCoord + vec2( texel.x,  0.0)).rgb);
            float bl = luma(texture2D(uTexture, vTexCoord + vec2(-texel.x,  texel.y)).rgb);
            float bc = luma(texture2D(uTexture, vTexCoord + vec2( 0.0,      texel.y)).rgb);
            float br = luma(texture2D(uTexture, vTexCoord + vec2( texel.x,  texel.y)).rgb);

            float gx = (tr + 2.0 * mr + br) - (tl + 2.0 * ml + bl);
            float gy = (bl + 2.0 * bc + br) - (tl + 2.0 * tc + tr);
            float g = sqrt(gx * gx + gy * gy);

            float n = max(uQuantLevels, 2.0);
            vec3 cQuant = floor(src.rgb * n) / n;
            float ink = 1.0 - smoothstep(uEdgeThreshold * 0.85, uEdgeThreshold * 1.15, g);
            gl_FragColor = vec4(cQuant * ink, src.a);
        }
    """

    class AnisotropicKuwaharaFilter(private val radius: Float) : GlesBaseFilter(ANISOTROPIC_KUWAHARA_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uRadius"), radius)
        }
    }

    class ComicToonSobelFilter(
        private val quantLevels: Float,
        private val edgeThreshold: Float
    ) : GlesBaseFilter(COMIC_TOON_GLSL) {
        override fun onBindUniforms(program: Int, width: Int, height: Int) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uQuantLevels"), quantLevels)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uEdgeThreshold"), edgeThreshold)
        }
    }
}
