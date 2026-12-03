package com.zenith.studio.effects.agsl.shaders

/**
 * Category A: Primary and Secondary Color Adjustment AGSL Shaders.
 * Uses native `uniform shader image;` and `.eval(fragCoord)` syntax with strict
 * Premultiplied Alpha unpremultiply/re-premultiply protection.
 */
object AgslColorShaders {

    /**
     * Primary Color Grading + Rodrigues' Hue Rotation around grayscale diagonal
     * `w = (1/sqrt(3)) * (1, 1, 1)^T`:
     * `C_rot = C*cos(theta) + (w x C)*sin(theta) + w*(w . C)*(1 - cos(theta))`
     */
    const val PRIMARY_COLOR_GRADE_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float brightness;
        uniform float contrast;
        uniform float saturation;
        uniform float hueAngleRad;

        vec4 main(vec2 fragCoord) {
            vec4 src = image.eval(fragCoord);
            if (src.a <= 0.0001) return vec4(0.0);
            vec3 unpremultiplied = src.rgb / src.a;
            vec3 c = (unpremultiplied - 0.5) * contrast + 0.5 + brightness;
            float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
            c = mix(vec3(luma), c, saturation);

            // Rodrigues' Rotation Formula around normalized diagonal w = (0.57735, 0.57735, 0.57735)
            vec3 w = vec3(0.577350269);
            float cosA = cos(hueAngleRad);
            float sinA = sin(hueAngleRad);
            vec3 cRot = c * cosA + cross(w, c) * sinA + w * dot(w, c) * (1.0 - cosA);

            return vec4(clamp(cRot, 0.0, 1.0) * src.a, src.a);
        }
    """

    /**
     * Secondary Color: Chroma Key Knockout in YCbCr color space with anti-aliased edge falloff:
     * `DeltaE = ||P_chroma - K_chroma||`, `Alpha = clamp((DeltaE - threshold) / tolerance, 0.0, 1.0)`
     */
    const val CHROMA_KEY_YCBCR_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float3 keyColorRgb;
        uniform float threshold;
        uniform float tolerance;

        vec2 rgbToCbCr(vec3 rgb) {
            float y = dot(rgb, vec3(0.2989, 0.5866, 0.1145));
            return vec2((rgb.b - y) * 0.5647, (rgb.r - y) * 0.7132);
        }

        vec4 main(vec2 fragCoord) {
            vec4 src = image.eval(fragCoord);
            if (src.a <= 0.0001) return vec4(0.0);
            vec3 unpremultiplied = src.rgb / src.a;
            vec2 pChroma = rgbToCbCr(unpremultiplied);
            vec2 kChroma = rgbToCbCr(keyColorRgb);
            float deltaE = distance(pChroma, kChroma);
            float maskAlpha = clamp((deltaE - threshold) / max(tolerance, 0.0001), 0.0, 1.0);
            float outA = src.a * maskAlpha;
            return vec4(unpremultiplied * outA, outA);
        }
    """

    /**
     * Secondary Color: Selective Highlight Compression, Shadow Recovery, and Posterize Quantization.
     */
    const val SECONDARY_TONAL_MIXER_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float highlights;
        uniform float shadows;
        uniform float levels;
        uniform float thresholdStep;
        uniform int mode; // 0 = Highlights/Shadows, 1 = Posterize, 2 = Threshold

        vec4 main(vec2 fragCoord) {
            vec4 src = image.eval(fragCoord);
            if (src.a <= 0.0001) return vec4(0.0);
            vec3 rgb = src.rgb / src.a;
            float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));

            if (mode == 1) {
                float q = max(levels, 2.0);
                vec3 post = floor(rgb * q) / q;
                return vec4(clamp(post, 0.0, 1.0) * src.a, src.a);
            }
            if (mode == 2) {
                float bit = step(thresholdStep, luma);
                return vec4(vec3(bit) * src.a, src.a);
            }

            float shadowWeight = 1.0 - smoothstep(0.0, 0.55, luma);
            float highlightWeight = smoothstep(0.45, 1.0, luma);
            vec3 adjusted = rgb + shadowWeight * shadows * 0.45 - highlightWeight * highlights * 0.45;
            return vec4(clamp(adjusted, 0.0, 1.0) * src.a, src.a);
        }
    """

    /**
     * Radial Vignette Focus & Peripheral Exposure Falloff.
     */
    const val VIGNETTE_FOCUS_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float2 center;
        uniform float intensity;
        uniform float feather;

        vec4 main(vec2 fragCoord) {
            vec4 src = image.eval(fragCoord);
            if (src.a <= 0.0001) return vec4(0.0);
            vec3 unpremultiplied = src.rgb / src.a;
            vec2 uv = fragCoord / max(resolution, vec2(1.0));
            float dist = distance(uv, center);
            float vig = smoothstep(0.8 - intensity * 0.45, max(0.85 - intensity * 0.45 + feather, 0.1), dist);
            vec3 outRgb = clamp(unpremultiplied * (1.0 - vig * intensity), 0.0, 1.0);
            return vec4(outRgb * src.a, src.a);
        }
    """
}
