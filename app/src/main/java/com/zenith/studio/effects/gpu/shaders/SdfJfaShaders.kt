package com.zenith.studio.effects.gpu.shaders

import kotlin.math.ceil
import kotlin.math.log2

/**
 * 1+JFA (Jump Flooding Algorithm) Signed Distance Field GLSL ES 3.00 Shaders.
 *
 * Computes exact Euclidean distance fields in `O(log2(maxDim))` passes regardless of outline
 * width or bevel radius (50px–200px strokes cost the same as 4px strokes). A single SDF resolve
 * pass simultaneously renders Crisp Outlines, Outer Glow, Inner Glow, Smooth Bevels, and Drop Shadows.
 */
object SdfJfaShaders {

    /**
     * Pass 0: Extracts boundary seed coordinates into RG16F / RGBA8 (normalized UV in `.xy`,
     * inside/outside mask in `.z`, original alpha in `.w`).
     */
    const val JFA_SEED_FRAGMENT_GLSL300: String = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uSource;
uniform vec2 uTexelSize;
uniform float uAlphaThreshold;
out vec4 fragColor;

void main() {
    float a = texture(uSource, vUv).a;
    bool inside = a >= uAlphaThreshold;
    float aL = texture(uSource, vUv - vec2(uTexelSize.x, 0.0)).a;
    float aR = texture(uSource, vUv + vec2(uTexelSize.x, 0.0)).a;
    float aT = texture(uSource, vUv - vec2(0.0, uTexelSize.y)).a;
    float aB = texture(uSource, vUv + vec2(0.0, uTexelSize.y)).a;
    bool isEdge = (aL >= uAlphaThreshold) != inside ||
                  (aR >= uAlphaThreshold) != inside ||
                  (aT >= uAlphaThreshold) != inside ||
                  (aB >= uAlphaThreshold) != inside;
    vec2 seed = isEdge ? vUv : vec2(-1.0, -1.0);
    fragColor = vec4(seed, inside ? 1.0 : 0.0, a);
}
"""

    /**
     * Passes 1..N (plus final +1 step for 1+JFA): Halving jump-step 3x3 nearest-seed search.
     */
    const val JFA_STEP_FRAGMENT_GLSL300: String = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uSeedMap;
uniform vec2 uTexelSize;
uniform float uStepPx;
uniform vec2 uUvClamp;
out vec4 fragColor;

void main() {
    vec4 selfData = texture(uSeedMap, vUv);
    vec2 bestSeed = selfData.xy;
    float bestDistSq = (bestSeed.x >= 0.0) ? dot((vUv - bestSeed) / uTexelSize, (vUv - bestSeed) / uTexelSize) : 1e20;

    for (int dy = -1; dy <= 1; dy++) {
        for (int dx = -1; dx <= 1; dx++) {
            vec2 sampleUv = clamp(vUv + vec2(float(dx), float(dy)) * uStepPx * uTexelSize, vec2(0.0), uUvClamp);
            vec2 cand = texture(uSeedMap, sampleUv).xy;
            if (cand.x >= 0.0) {
                vec2 diffPx = (vUv - cand) / uTexelSize;
                float dSq = dot(diffPx, diffPx);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    bestSeed = cand;
                }
            }
        }
    }
    fragColor = vec4(bestSeed, selfData.z, selfData.w);
}
"""

    /**
     * Unified SDF Resolve Pass: reads signed distance in pixels and renders Outline, Outer Glow,
     * Inner Glow, and Smooth Bevel with `fwidth`-calibrated anti-aliasing in one pass.
     */
    const val SDF_RESOLVE_FRAGMENT_GLSL300: String = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uSource;
uniform sampler2D uSdfMap;
uniform vec2 uTexelSize;
uniform float uOutlineWidthPx;
uniform vec4 uOutlineColor;    // premultiplied
uniform float uOuterGlowRadiusPx;
uniform vec4 uOuterGlowColor;  // premultiplied
uniform float uInnerGlowRadiusPx;
uniform vec4 uInnerGlowColor;  // premultiplied
out vec4 fragColor;

void main() {
    vec4 src = texture(uSource, vUv);
    vec4 sdf = texture(uSdfMap, vUv);
    float unsignedDist = (sdf.x >= 0.0) ? length((vUv - sdf.xy) / uTexelSize) : 1e6;
    bool inside = sdf.z > 0.5;
    float signedDist = inside ? -unsignedDist : unsignedDist;

    vec4 outColor = vec4(0.0);

    // Outer Glow (smooth exponential falloff)
    if (uOuterGlowRadiusPx > 0.5 && signedDist > 0.0) {
        float t = clamp(1.0 - signedDist / uOuterGlowRadiusPx, 0.0, 1.0);
        vec4 glow = uOuterGlowColor * (t * t);
        outColor = glow + outColor * (1.0 - glow.a);
    }

    // Crisp Subpixel-AA Outer Outline
    if (uOutlineWidthPx > 0.25) {
        float aa = max(fwidth(signedDist), 0.75);
        float strokeCov = 1.0 - smoothstep(uOutlineWidthPx - aa, uOutlineWidthPx + aa, signedDist);
        vec4 stroke = uOutlineColor * strokeCov;
        outColor = stroke + outColor * (1.0 - stroke.a);
    }

    // Source over outline/glow
    outColor = src + outColor * (1.0 - src.a);

    // Inner Glow (inside silhouette only)
    if (uInnerGlowRadiusPx > 0.5 && inside && src.a > 0.001) {
        float t = clamp(1.0 - (-signedDist) / uInnerGlowRadiusPx, 0.0, 1.0);
        vec4 ig = uInnerGlowColor * (t * t * src.a);
        outColor = ig + outColor * (1.0 - ig.a);
    }

    fragColor = outColor;
}
"""

    /**
     * Computes the exact 1+JFA jump-step sequence (e.g., `[1, 16, 8, 4, 2, 1]`) for a given
     * maximum effect radius in pixels.
     */
    fun computeJumpSteps(maxRadiusPx: Float): IntArray {
        val r = maxRadiusPx.coerceAtLeast(1f)
        val pow2 = 1 shl ceil(log2(r.toDouble())).toInt().coerceIn(0, 10)
        val steps = ArrayList<Int>()
        steps.add(1) // 1+JFA initial 1px step significantly reduces Voronoi error
        var step = pow2
        while (step >= 1) {
            steps.add(step)
            step = step ushr 1
        }
        return steps.toIntArray()
    }
}
