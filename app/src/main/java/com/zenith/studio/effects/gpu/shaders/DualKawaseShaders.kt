package com.zenith.studio.effects.gpu.shaders

/**
 * High-performance Mobile TBDR Blur & Bloom GLSL ES 3.00 Shader Suite:
 * 1. Linear-Sampled Separable Gaussian (`r <= 12 px`, 5 hardware bilinear taps for 9-tap binomial).
 * 2. Dual Kawase Pyramid Blur (`r > 12 px`, 5-tap downsample + 8-tap upsample with fractional `uOffset`).
 * 3. Jorge Jimenez 13-Tap Anti-Flicker Karis Luminance-Weighted Bloom Downsample + 3x3 Tent Upsample.
 */
object DualKawaseShaders {

    const val VERTEX_GLSL300: String = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPosition;
layout(location = 1) in vec2 aTexCoord;
uniform vec2 uUvScale;
out vec2 vUv;
void main() {
    vUv = aTexCoord * uUvScale;
    gl_Position = vec4(aPosition, 0.0, 1.0);
}
"""

    /**
     * 5-tap Dual Kawase Downsample: `(4 * center + 4 corners) / 8`.
     */
    const val DOWNSAMPLE_FRAGMENT_GLSL300: String = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTexture;
uniform vec2 uHalfPixel;
uniform vec2 uUvClamp;
uniform float uOffset;
out vec4 fragColor;

vec2 clampUv(vec2 p) {
    return clamp(p, vec2(0.0), uUvClamp);
}

void main() {
    vec2 o = uHalfPixel * uOffset;
    vec4 sum = texture(uTexture, clampUv(vUv)) * 4.0;
    sum += texture(uTexture, clampUv(vUv - o));
    sum += texture(uTexture, clampUv(vUv + o));
    sum += texture(uTexture, clampUv(vUv + vec2(o.x, -o.y)));
    sum += texture(uTexture, clampUv(vUv - vec2(o.x, -o.y)));
    fragColor = sum * 0.125;
}
"""

    /**
     * 8-tap Dual Kawase Upsample: `(axial + 2 * diagonal) / 12` with fractional `uOffset`
     * for smooth continuous radius scrubbing without pyramid level popping.
     */
    const val UPSAMPLE_FRAGMENT_GLSL300: String = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTexture;
uniform vec2 uHalfPixel;
uniform vec2 uUvClamp;
uniform float uOffset;
out vec4 fragColor;

vec2 clampUv(vec2 p) {
    return clamp(p, vec2(0.0), uUvClamp);
}

void main() {
    vec2 o = uHalfPixel * uOffset;
    vec4 sum = texture(uTexture, clampUv(vUv + vec2(-o.x * 2.0, 0.0)));
    sum += texture(uTexture, clampUv(vUv + vec2(-o.x, o.y))) * 2.0;
    sum += texture(uTexture, clampUv(vUv + vec2(0.0, o.y * 2.0)));
    sum += texture(uTexture, clampUv(vUv + vec2(o.x, o.y))) * 2.0;
    sum += texture(uTexture, clampUv(vUv + vec2(o.x * 2.0, 0.0)));
    sum += texture(uTexture, clampUv(vUv + vec2(o.x, -o.y))) * 2.0;
    sum += texture(uTexture, clampUv(vUv + vec2(0.0, -o.y * 2.0)));
    sum += texture(uTexture, clampUv(vUv + vec2(-o.x, -o.y))) * 2.0;
    fragColor = sum / 12.0;
}
"""

    /**
     * Hardware-interpolated 5-tap separable Gaussian (equivalent to 9-tap binomial kernel)
     * for small crisp blurs (`radius <= 12 px`).
     */
    const val LINEAR_GAUSSIAN_SEPARABLE_GLSL300: String = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTexture;
uniform vec2 uDirection; // (1/w, 0) or (0, 1/h) scaled by blur step
uniform vec2 uUvClamp;
out vec4 fragColor;

vec2 clampUv(vec2 p) {
    return clamp(p, vec2(0.0), uUvClamp);
}

void main() {
    const float w0 = 0.2270270270;
    const float w1 = 0.3162162162;
    const float w2 = 0.0702702703;
    const float o1 = 1.3846153846;
    const float o2 = 3.2307692308;

    vec4 sum = texture(uTexture, clampUv(vUv)) * w0;
    sum += texture(uTexture, clampUv(vUv + uDirection * o1)) * w1;
    sum += texture(uTexture, clampUv(vUv - uDirection * o1)) * w1;
    sum += texture(uTexture, clampUv(vUv + uDirection * o2)) * w2;
    sum += texture(uTexture, clampUv(vUv - uDirection * o2)) * w2;
    fragColor = sum;
}
"""

    /**
     * Jorge Jimenez 13-tap Karis luminance-weighted downsample eliminating firefly flicker
     * on bright thin lines/typography during Glow/Bloom extraction.
     */
    const val JIMENEZ_BLOOM_DOWNSAMPLE_GLSL300: String = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTexture;
uniform vec2 uTexelSize;
uniform vec2 uUvClamp;
uniform float uUseKarisAverage;
out vec4 fragColor;

vec2 clampUv(vec2 p) { return clamp(p, vec2(0.0), uUvClamp); }
float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
float karisWeight(vec3 c) { return 1.0 / (1.0 + luma(c)); }

void main() {
    vec2 t = uTexelSize;
    vec4 a = texture(uTexture, clampUv(vUv + vec2(-2.0,  2.0) * t));
    vec4 b = texture(uTexture, clampUv(vUv + vec2( 0.0,  2.0) * t));
    vec4 c = texture(uTexture, clampUv(vUv + vec2( 2.0,  2.0) * t));
    vec4 d = texture(uTexture, clampUv(vUv + vec2(-1.0,  1.0) * t));
    vec4 e = texture(uTexture, clampUv(vUv + vec2( 1.0,  1.0) * t));
    vec4 f = texture(uTexture, clampUv(vUv + vec2(-2.0,  0.0) * t));
    vec4 g = texture(uTexture, clampUv(vUv));
    vec4 h = texture(uTexture, clampUv(vUv + vec2( 2.0,  0.0) * t));
    vec4 i = texture(uTexture, clampUv(vUv + vec2(-1.0, -1.0) * t));
    vec4 j = texture(uTexture, clampUv(vUv + vec2( 1.0, -1.0) * t));
    vec4 k = texture(uTexture, clampUv(vUv + vec2(-2.0, -2.0) * t));
    vec4 l = texture(uTexture, clampUv(vUv + vec2( 0.0, -2.0) * t));
    vec4 m = texture(uTexture, clampUv(vUv + vec2( 2.0, -2.0) * t));

    vec4 g0 = (d + e + i + j) * 0.25;
    vec4 g1 = (a + b + f + g) * 0.25;
    vec4 g2 = (b + c + g + h) * 0.25;
    vec4 g3 = (f + g + k + l) * 0.25;
    vec4 g4 = (g + h + l + m) * 0.25;

    if (uUseKarisAverage > 0.5) {
        float w0 = karisWeight(g0.rgb) * 0.5;
        float w1 = karisWeight(g1.rgb) * 0.125;
        float w2 = karisWeight(g2.rgb) * 0.125;
        float w3 = karisWeight(g3.rgb) * 0.125;
        float w4 = karisWeight(g4.rgb) * 0.125;
        float invW = 1.0 / max(w0 + w1 + w2 + w3 + w4, 1e-5);
        fragColor = (g0 * w0 + g1 * w1 + g2 * w2 + g3 * w3 + g4 * w4) * invW;
    } else {
        fragColor = g0 * 0.5 + (g1 + g2 + g3 + g4) * 0.125;
    }
}
"""

    /**
     * 3x3 Tent Filter Upsample (1/16, 2/16, 4/16 weights) for smooth Jimenez Bloom reconstruction.
     */
    const val JIMENEZ_BLOOM_UPSAMPLE_GLSL300: String = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTexture;
uniform vec2 uTexelSize;
uniform vec2 uUvClamp;
uniform float uFilterRadius;
out vec4 fragColor;

vec2 clampUv(vec2 p) { return clamp(p, vec2(0.0), uUvClamp); }

void main() {
    vec2 r = uTexelSize * uFilterRadius;
    vec4 sum = texture(uTexture, clampUv(vUv + vec2(-r.x,  r.y)));
    sum += texture(uTexture, clampUv(vUv + vec2( 0.0,  r.y))) * 2.0;
    sum += texture(uTexture, clampUv(vUv + vec2( r.x,  r.y)));
    sum += texture(uTexture, clampUv(vUv + vec2(-r.x,  0.0))) * 2.0;
    sum += texture(uTexture, clampUv(vUv)) * 4.0;
    sum += texture(uTexture, clampUv(vUv + vec2( r.x,  0.0))) * 2.0;
    sum += texture(uTexture, clampUv(vUv + vec2(-r.x, -r.y)));
    sum += texture(uTexture, clampUv(vUv + vec2( 0.0, -r.y))) * 2.0;
    sum += texture(uTexture, clampUv(vUv + vec2( r.x, -r.y)));
    fragColor = sum * (1.0 / 16.0);
}
"""
}
