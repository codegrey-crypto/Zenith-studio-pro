package com.zenith.studio.effects.agsl.shaders

/**
 * Category D: Spatial Coordinate Warping & Displacements AGSL Shaders (`<300 LOC`).
 * Implements Pinch/Bulge exponential curves, Twirl/Vortex angular decay, Ripple/Wave,
 * Polar coordinate mapping, and Chromatic Aberration.
 */
object AgslDistortionShaders {

    /**
     * Radial Pinch, Bulge, and Spherize Warp:
     * `P = UV - Center`, `r = ||P||`
     * `r' = r * (r / Radius)^Scale`, `UV' = Center + normalize(P) * r'`
     */
    const val PINCH_BULGE_WARP_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float2 center;
        uniform float radius;
        uniform float scale;

        vec4 main(vec2 fragCoord) {
            vec2 res = max(resolution, vec2(1.0));
            vec2 uv = fragCoord / res;
            vec2 p = uv - center;
            float r = length(p);
            float safeRadius = max(radius, 0.01);

            vec2 uvPrime = uv;
            if (r > 0.0001 && r < safeRadius) {
                float rPrime = r * pow(r / safeRadius, scale);
                uvPrime = center + normalize(p) * rPrime;
            }
            return image.eval(clamp(uvPrime, vec2(0.0), vec2(1.0)) * res);
        }
    """

    /**
     * Twirl and Vortex Coordinate Rotation:
     * `theta = atan(P_y, P_x) + Angle * (1.0 - smoothstep(0.0, Radius, r))`
     * `UV' = Center + r * (cos(theta), sin(theta))^T`
     */
    const val TWIRL_VORTEX_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float2 center;
        uniform float radius;
        uniform float angleRad;

        vec4 main(vec2 fragCoord) {
            vec2 res = max(resolution, vec2(1.0));
            vec2 uv = fragCoord / res;
            vec2 p = uv - center;
            float r = length(p);
            float safeRadius = max(radius, 0.01);

            if (r < safeRadius && r > 0.0001) {
                float theta = atan(p.y, p.x) + angleRad * (1.0 - smoothstep(0.0, safeRadius, r));
                vec2 uvPrime = center + r * vec2(cos(theta), sin(theta));
                return image.eval(clamp(uvPrime, vec2(0.0), vec2(1.0)) * res);
            }
            return image.eval(fragCoord);
        }
    """

    /**
     * Continuous Domain Ripple, Sinusoidal Wave, and Reeded Fluted Glass Refraction:
     * `displacement = sin(d * omega - phi)`
     */
    const val RIPPLE_WAVE_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float2 center;
        uniform float amplitude;
        uniform float frequency;
        uniform float phase;
        uniform int mode; // 0 = Radial Ripple, 1 = Bidirectional Wave, 2 = Reeded Glass

        vec4 main(vec2 fragCoord) {
            vec2 res = max(resolution, vec2(1.0));
            vec2 uv = fragCoord / res;
            vec2 displacedUv = uv;

            if (mode == 0) {
                vec2 p = uv - center;
                float d = length(p);
                vec2 dir = d > 0.0001 ? p / d : vec2(0.0);
                displacedUv = uv + dir * sin(d * frequency - phase) * amplitude;
            } else if (mode == 1) {
                displacedUv.x += sin(uv.y * frequency + phase) * amplitude;
                displacedUv.y += cos(uv.x * frequency + phase) * amplitude;
            } else {
                // Reeded Fluted Architectural Glass 1D sinusoidal horizontal warp
                float flute = sin(uv.x * frequency) * amplitude;
                displacedUv.x += flute;
            }
            return image.eval(clamp(displacedUv, vec2(0.0), vec2(1.0)) * res);
        }
    """

    /**
     * Polar Coordinate Transform:
     * Maps Cartesian `(x, y)` to radius & azimuth `(r, phi)`:
     * `u' = atan(P_y, P_x) / (2 * pi) + 0.5`, `v' = r / MaxRadius`
     */
    const val POLAR_COORDINATES_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float2 center;
        uniform float maxRadius;

        vec4 main(vec2 fragCoord) {
            vec2 res = max(resolution, vec2(1.0));
            vec2 uv = fragCoord / res;
            vec2 p = uv - center;
            float r = length(p);
            float uPrime = atan(p.y, p.x) / 6.28318530718 + 0.5;
            float vPrime = r / max(maxRadius, 0.01);
            vec2 polarUv = clamp(vec2(uPrime, vPrime), vec2(0.0), vec2(1.0));
            return image.eval(polarUv * res);
        }
    """

    /**
     * Optical Chromatic Aberration & Scanline Glitch Slice Displacement.
     */
    const val CHROMATIC_GLITCH_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float shiftAmount;
        uniform float glitchSlice;

        float hash1(float n) {
            return fract(sin(n * 127.1) * 43758.5453);
        }

        vec4 main(vec2 fragCoord) {
            vec2 res = max(resolution, vec2(1.0));
            vec2 uv = fragCoord / res;
            float sliceJitter = 0.0;
            if (glitchSlice > 0.01) {
                float band = floor(uv.y * 24.0);
                float h = hash1(band);
                if (h > 1.0 - glitchSlice * 0.45) {
                    sliceJitter = (h - 0.5) * glitchSlice * 40.0;
                }
            }
            vec2 basePos = fragCoord + vec2(sliceJitter, 0.0);
            vec2 dir = (uv - vec2(0.5)) * shiftAmount * 24.0;
            float r = image.eval(basePos + dir).r;
            vec4 g = image.eval(basePos);
            float b = image.eval(basePos - dir).b;
            return vec4(r, g.g, b, g.a);
        }
    """
}
