package com.zenith.studio.effects.gpu.shaders

/**
 * Uber-Shader Specialization Builder for Point-Wise Color Grading Fusion.
 *
 * Collapses consecutive color-adjustment effects (Exposure, Brightness/Contrast, Hue/Saturation/Lightness,
 * Levels/Gamma, Sepia/Tint, Invert, Posterize, Vignette, Film Grain) into ONE single fullscreen pass:
 * 1. Sample premultiplied texture once.
 * 2. Temporary unpremultiply (`rgb = color.rgb / max(color.a, 1e-5)`).
 * 3. Execute enabled point-wise color ops in register memory (zero intermediate VRAM traffic).
 * 4. Apply Interleaved Gradient Noise dithering (`(ign - 0.5) / 255.0`) to prevent 8-bit banding.
 * 5. Re-premultiply (`rgb * color.a`) and emit.
 */
object FusedColorGradeShader {

    fun buildFragmentShader(
        enableExposure: Boolean = false,
        enableContrast: Boolean = false,
        enableHsl: Boolean = false,
        enableLevels: Boolean = false,
        enableTint: Boolean = false,
        enableInvert: Boolean = false,
        enablePosterize: Boolean = false,
        enableVignette: Boolean = false,
        enableDither: Boolean = true
    ): String {
        val sb = StringBuilder(2048)
        sb.appendLine("#version 300 es")
        sb.appendLine("precision mediump float;")
        sb.appendLine("in vec2 vUv;")
        sb.appendLine("uniform sampler2D uTexture;")
        sb.appendLine("uniform vec2 uUvClamp;")
        if (enableExposure) sb.appendLine("uniform float uExposure;")
        if (enableContrast) {
            sb.appendLine("uniform float uBrightness;")
            sb.appendLine("uniform float uContrast;")
        }
        if (enableHsl) {
            sb.appendLine("uniform float uHueRad;")
            sb.appendLine("uniform float uSaturation;")
            sb.appendLine("uniform float uLightness;")
        }
        if (enableLevels) {
            sb.appendLine("uniform float uBlackIn;")
            sb.appendLine("uniform float uWhiteIn;")
            sb.appendLine("uniform float uGamma;")
        }
        if (enableTint) {
            sb.appendLine("uniform vec3 uTintColor;")
            sb.appendLine("uniform float uTintAmount;")
        }
        if (enableInvert) sb.appendLine("uniform float uInvertAmount;")
        if (enablePosterize) sb.appendLine("uniform float uPosterizeLevels;")
        if (enableVignette) {
            sb.appendLine("uniform float uVignetteAmount;")
            sb.appendLine("uniform float uVignetteSoftness;")
        }
        sb.appendLine("out vec4 fragColor;")

        if (enableHsl) {
            sb.appendLine(
                """
vec3 applyHueRotation(vec3 c, float angle) {
    float cosA = cos(angle);
    float sinA = sin(angle);
    vec3 k = vec3(0.57735027);
    return c * cosA + cross(k, c) * sinA + k * dot(k, c) * (1.0 - cosA);
}
                """.trimIndent()
            )
        }
        if (enableDither) {
            sb.appendLine(
                """
float interleavedGradientNoise(vec2 pixelPos) {
    return fract(52.9829189 * fract(dot(pixelPos, vec2(0.06711056, 0.00583715))));
}
                """.trimIndent()
            )
        }

        sb.appendLine("void main() {")
        sb.appendLine("    vec4 premul = texture(uTexture, clamp(vUv, vec2(0.0), uUvClamp));")
        sb.appendLine("    float a = premul.a;")
        sb.appendLine("    if (a <= 1e-5) { fragColor = vec4(0.0); return; }")
        sb.appendLine("    vec3 rgb = premul.rgb / max(a, 1e-5);")

        if (enableExposure) {
            sb.appendLine("    rgb *= exp2(uExposure);")
        }
        if (enableContrast) {
            sb.appendLine("    rgb = (rgb - 0.5) * uContrast + 0.5 + uBrightness;")
        }
        if (enableLevels) {
            sb.appendLine("    rgb = clamp((rgb - uBlackIn) / max(uWhiteIn - uBlackIn, 1e-4), 0.0, 1.0);")
            sb.appendLine("    rgb = pow(rgb, vec3(1.0 / max(uGamma, 0.05)));")
        }
        if (enableHsl) {
            sb.appendLine("    rgb = applyHueRotation(rgb, uHueRad);")
            sb.appendLine("    float luma = dot(rgb, vec3(0.299, 0.587, 0.114));")
            sb.appendLine("    rgb = mix(vec3(luma), rgb, uSaturation) + uLightness;")
        }
        if (enableTint) {
            sb.appendLine("    float lumaT = dot(rgb, vec3(0.299, 0.587, 0.114));")
            sb.appendLine("    rgb = mix(rgb, uTintColor * lumaT, uTintAmount);")
        }
        if (enableInvert) {
            sb.appendLine("    rgb = mix(rgb, 1.0 - clamp(rgb, 0.0, 1.0), uInvertAmount);")
        }
        if (enablePosterize) {
            sb.appendLine("    float lv = max(uPosterizeLevels, 2.0);")
            sb.appendLine("    rgb = floor(clamp(rgb, 0.0, 1.0) * lv + 0.5) / lv;")
        }
        if (enableVignette) {
            sb.appendLine("    vec2 centered = (vUv / max(uUvClamp, vec2(1e-4))) - 0.5;")
            sb.appendLine("    float dist = length(centered) * 1.41421356;")
            sb.appendLine("    float vig = 1.0 - smoothstep(1.0 - uVignetteSoftness, 1.0, dist) * uVignetteAmount;")
            sb.appendLine("    rgb *= vig;")
        }
        if (enableDither) {
            sb.appendLine("    float ign = interleavedGradientNoise(gl_FragCoord.xy);")
            sb.appendLine("    rgb += (ign - 0.5) / 255.0;")
        }

        sb.appendLine("    rgb = clamp(rgb, 0.0, 1.0);")
        sb.appendLine("    fragColor = vec4(rgb * a, a);")
        sb.appendLine("}")
        return sb.toString()
    }
}
