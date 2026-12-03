package com.zenith.studio.effects.agsl.shaders

/**
 * Category E: Painterly, Sketch & Non-Photorealistic Rendering (NPR) AGSL Shaders (`<300 LOC`).
 * Implements Structure-Tensor-Aligned Anisotropic Kuwahara Filtering and Comic Book Toon (Sobel Ink).
 */
object AgslPainterlyShaders {

    /**
     * Structure-Tensor-Aligned Anisotropic Kuwahara Painterly Shader:
     * 1. Calculates spatial gradients `(I_x, I_y)` via Sobel operator.
     * 2. Evaluates local structure tensor `J = [[<I_x^2>, <I_x*I_y>], [<I_x*I_y>, <I_y^2>]]`.
     * 3. Derives principal structural orientation angle `theta = 0.5 * atan(2*<I_x*I_y>, <I_x^2> - <I_y^2>)`.
     * 4. Rotates 4 sampling quadrants along `theta`, computes color mean `mu_k` and variance `sigma_k^2`,
     *    and outputs the mean of the quadrant with minimal variance.
     */
    const val ANISOTROPIC_KUWAHARA_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float radius;

        vec2 rotate(vec2 p, float angle) {
            float c = cos(angle);
            float s = sin(angle);
            return vec2(c * p.x - s * p.y, s * p.x + c * p.y);
        }

        float luma(vec3 rgb) {
            return dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        }

        vec4 main(vec2 fragCoord) {
            // 1. Calculate Spatial Gradient Vector (Sobel 3x3)
            float tl = luma(image.eval(fragCoord + vec2(-1.0, -1.0)).rgb);
            float tc = luma(image.eval(fragCoord + vec2( 0.0, -1.0)).rgb);
            float tr = luma(image.eval(fragCoord + vec2( 1.0, -1.0)).rgb);
            float ml = luma(image.eval(fragCoord + vec2(-1.0,  0.0)).rgb);
            float mr = luma(image.eval(fragCoord + vec2( 1.0,  0.0)).rgb);
            float bl = luma(image.eval(fragCoord + vec2(-1.0,  1.0)).rgb);
            float bc = luma(image.eval(fragCoord + vec2( 0.0,  1.0)).rgb);
            float br = luma(image.eval(fragCoord + vec2( 1.0,  1.0)).rgb);

            float ix = (tr + 2.0 * mr + br) - (tl + 2.0 * ml + bl);
            float iy = (bl + 2.0 * bc + br) - (tl + 2.0 * tc + tr);

            // 2. Local Structure Tensor J = [[ix2, ixy], [ixy, iy2]] & Principal Orientation Angle
            float ix2 = ix * ix;
            float iy2 = iy * iy;
            float ixy = ix * iy;
            float theta = 0.5 * atan(2.0 * ixy, ix2 - iy2);

            // 3. Evaluate Four Rotated Kuwahara Quadrants
            vec4 m0 = vec4(0.0); vec4 s0 = vec4(0.0);
            vec4 m1 = vec4(0.0); vec4 s1 = vec4(0.0);
            vec4 m2 = vec4(0.0); vec4 s2 = vec4(0.0);
            vec4 m3 = vec4(0.0); vec4 s3 = vec4(0.0);

            int r = int(clamp(radius, 1.0, 5.0));
            float n = float((r + 1) * (r + 1));
            float fr = float(r);

            for (int y = 0; y <= 5; ++y) {
                if (y > r) break;
                for (int x = 0; x <= 5; ++x) {
                    if (x > r) break;
                    vec2 xy = vec2(float(x), float(y));

                    vec4 c0 = image.eval(fragCoord + rotate(vec2(-fr, -fr) + xy, theta));
                    m0 += c0; s0 += c0 * c0;

                    vec4 c1 = image.eval(fragCoord + rotate(vec2(0.0, -fr) + xy, theta));
                    m1 += c1; s1 += c1 * c1;

                    vec4 c2 = image.eval(fragCoord + rotate(vec2(-fr, 0.0) + xy, theta));
                    m2 += c2; s2 += c2 * c2;

                    vec4 c3 = image.eval(fragCoord + rotate(xy, theta));
                    m3 += c3; s3 += c3 * c3;
                }
            }

            // 4. Select Mean of Quadrant with Minimal Variance
            m0 /= n; s0 = abs(s0 / n - m0 * m0);
            m1 /= n; s1 = abs(s1 / n - m1 * m1);
            m2 /= n; s2 = abs(s2 / n - m2 * m2);
            m3 /= n; s3 = abs(s3 / n - m3 * m3);

            float v0 = s0.r + s0.g + s0.b;
            float v1 = s1.r + s1.g + s1.b;
            float v2 = s2.r + s2.g + s2.b;
            float v3 = s3.r + s3.g + s3.b;

            float minVar = v0;
            vec4 finalColor = m0;
            if (v1 < minVar) { minVar = v1; finalColor = m1; }
            if (v2 < minVar) { minVar = v2; finalColor = m2; }
            if (v3 < minVar) { finalColor = m3; }

            return finalColor;
        }
    """

    /**
     * Comic Book Toon & Sobel Ink Style:
     * Quantizes color into stepping plates `C_quant = floor(C * N) / N` and outlines edges
     * where Sobel gradient magnitude `G = sqrt(G_x^2 + G_y^2)` exceeds `edgeThreshold`.
     */
    const val COMIC_TOON_SOBEL_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float quantLevels;
        uniform float edgeThreshold;

        float luma(vec3 c) {
            return dot(c, vec3(0.2126, 0.7152, 0.0722));
        }

        vec4 main(vec2 fragCoord) {
            vec4 src = image.eval(fragCoord);
            float tl = luma(image.eval(fragCoord + vec2(-1.0, -1.0)).rgb);
            float tc = luma(image.eval(fragCoord + vec2( 0.0, -1.0)).rgb);
            float tr = luma(image.eval(fragCoord + vec2( 1.0, -1.0)).rgb);
            float ml = luma(image.eval(fragCoord + vec2(-1.0,  0.0)).rgb);
            float mr = luma(image.eval(fragCoord + vec2( 1.0,  0.0)).rgb);
            float bl = luma(image.eval(fragCoord + vec2(-1.0,  1.0)).rgb);
            float bc = luma(image.eval(fragCoord + vec2( 0.0,  1.0)).rgb);
            float br = luma(image.eval(fragCoord + vec2( 1.0,  1.0)).rgb);

            float gx = (tr + 2.0 * mr + br) - (tl + 2.0 * ml + bl);
            float gy = (bl + 2.0 * bc + br) - (tl + 2.0 * tc + tr);
            float g = sqrt(gx * gx + gy * gy);

            float n = max(quantLevels, 2.0);
            vec3 cQuant = floor(src.rgb * n) / n;
            float inkMask = 1.0 - smoothstep(edgeThreshold * 0.85, edgeThreshold * 1.15, g);
            return vec4(cQuant * inkMask, src.a);
        }
    """

    /**
     * Neon Edge Glow & Liquid Chrome Horizon Mapping.
     */
    const val NEON_CHROME_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float3 accentColor;
        uniform float intensity;
        uniform int isChrome;

        float luma(vec3 c) {
            return dot(c, vec3(0.2126, 0.7152, 0.0722));
        }

        vec4 main(vec2 fragCoord) {
            vec4 src = image.eval(fragCoord);
            float gx = luma(image.eval(fragCoord + vec2(1.0, 0.0)).rgb) - luma(image.eval(fragCoord - vec2(1.0, 0.0)).rgb);
            float gy = luma(image.eval(fragCoord + vec2(0.0, 1.0)).rgb) - luma(image.eval(fragCoord - vec2(0.0, 1.0)).rgb);
            if (isChrome == 1) {
                vec3 normal = normalize(vec3(-gx * 4.0, -gy * 4.0, 1.0));
                float horizon = 0.5 + 0.5 * sin(normal.x * 12.0 + normal.y * 8.0 + luma(src.rgb) * 6.28318);
                vec3 chromeRgb = mix(src.rgb, vec3(horizon), clamp(intensity, 0.0, 1.0));
                return vec4(chromeRgb, src.a);
            }
            float edge = clamp(sqrt(gx * gx + gy * gy) * 4.0 * intensity, 0.0, 1.0);
            vec3 outRgb = mix(src.rgb * 0.25, accentColor, edge);
            return vec4(outRgb, src.a);
        }
    """
}
