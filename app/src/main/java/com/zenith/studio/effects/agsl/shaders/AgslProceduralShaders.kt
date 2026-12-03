package com.zenith.studio.effects.agsl.shaders

/**
 * Category C & F: Print Halftone Screens, Two-Pass Voronoi Stained Glass, and fBm Procedural Noise AGSL Shaders (`<300 LOC`).
 */
object AgslProceduralShaders {

    /**
     * Rotated CMYK Four-Plate Lithographic Halftone Shader:
     * Decomposes input RGB into subtractive CMYK ink plates and evaluates 4 rotated dot grids
     * at industry-standard lithographic angles to eliminate moire interference:
     * - Cyan: 15 deg (0.2618 rad)
     * - Magenta: 75 deg (1.3090 rad)
     * - Yellow: 0 deg (0.0000 rad)
     * - Black: 45 deg (0.7854 rad)
     * `Dot = step(length(fract(u', v') - 0.5), sqrt(1.0 - PlateDensity) * 0.7071)`
     */
    const val CMYK_HALFTONE_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float frequency;

        vec2 rotateGrid(vec2 p, float rad) {
            float c = cos(rad);
            float s = sin(rad);
            return vec2(c * p.x - s * p.y, s * p.x + c * p.y);
        }

        float halftoneTile(vec2 p, float plateDensity) {
            vec2 gridPos = fract(p * frequency) - vec2(0.5);
            float dist = length(gridPos);
            float radius = sqrt(clamp(1.0 - plateDensity, 0.0, 1.0)) * 0.7071;
            return step(dist, radius);
        }

        vec4 main(vec2 fragCoord) {
            vec4 color = image.eval(fragCoord);

            // 1. Transform RGB to Subtractive CMYK Space
            float k = 1.0 - max(max(color.r, color.g), color.b);
            float invK = 1.0 / (1.0 - k + 1e-6);
            float c = (1.0 - color.r - k) * invK;
            float m = (1.0 - color.g - k) * invK;
            float y = (1.0 - color.b - k) * invK;

            vec2 normCoord = fragCoord / max(min(resolution.x, resolution.y), 1.0);

            // 2. Lithographic Screen Angles (radians: C=15 deg, M=75 deg, Y=0 deg, K=45 deg)
            float dotC = halftoneTile(rotateGrid(normCoord, 0.2618), 1.0 - c);
            float dotM = halftoneTile(rotateGrid(normCoord, 1.3090), 1.0 - m);
            float dotY = halftoneTile(rotateGrid(normCoord, 0.0000), 1.0 - y);
            float dotK = halftoneTile(rotateGrid(normCoord, 0.7854), 1.0 - k);

            // 3. Subtractive Recombination
            vec3 cmykComposite = vec3(1.0);
            cmykComposite *= (1.0 - vec3(0.0, 1.0, 1.0) * dotC);
            cmykComposite *= (1.0 - vec3(1.0, 0.0, 1.0) * dotM);
            cmykComposite *= (1.0 - vec3(1.0, 1.0, 0.0) * dotY);
            cmykComposite *= (1.0 - vec3(1.0, 1.0, 1.0) * dotK);

            return vec4(clamp(cmykComposite, 0.0, 1.0) * color.a, color.a);
        }
    """

    /**
     * Two-Pass Procedural Voronoi Stained Glass Mosaic Shader:
     * - Pass 1: Searches 9 neighboring cells `[-1..1]` to locate closest feature point `F_1` (`primaryCenter`).
     * - Pass 2: Searches 25 neighboring cells `[-2..2]` to compute orthogonal distance to the closest
     *   cell border line (`F_2 - F_1`), rendering lead came borders via `smoothstep(0.0, borderThickness, minBorderDist)`.
     */
    const val VORONOI_STAINED_GLASS_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float cellScale;
        uniform float borderThickness;

        vec2 hash2(vec2 p) {
            p = vec2(dot(p, vec2(127.1, 311.7)), dot(p, vec2(269.5, 183.3)));
            return fract(sin(p) * 43758.5453123);
        }

        vec4 main(vec2 fragCoord) {
            float safeScale = max(cellScale, 4.0);
            vec2 p = fragCoord / safeScale;
            vec2 baseCell = floor(p);
            vec2 fraction = fract(p);

            vec2 primaryCenter = vec2(0.0);
            float minDist = 1e5;

            // Pass 1: Search 9 Neighboring Cells to Find Closest Feature Point (F_1)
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

            // Pass 2: Search 25 Neighboring Cells to Compute Orthogonal Distance to Cell Boundary (F_2 - F_1)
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

            // Sample texture at cell center F_1 to flatten interior tones
            vec2 centerPixelCoord = clamp(primaryCenter * safeScale, vec2(0.0), max(resolution - 1.0, vec2(1.0)));
            vec4 cellColor = image.eval(centerPixelCoord);

            // Render Smooth Lead Came Borders
            float edgeFactor = smoothstep(0.0, borderThickness, minBorderDist);
            vec3 leadBorderColor = vec3(0.08, 0.08, 0.09);

            return vec4(mix(leadBorderColor, cellColor.rgb, edgeFactor) * cellColor.a, cellColor.a);
        }
    """

    /**
     * Fractional Brownian Motion (fBm) Procedural Noise Synthesis:
     * `fBm(x) = sum_{i=0}^{O-1} gamma^i * Noise(2^i * x)`
     * Supports isotropic atmospheric clouds and anisotropic wood/paper fibers (`scaleX = 1.0, scaleY = 32.0`).
     */
    const val FBM_PROCEDURAL_NOISE_SHADER = """
        uniform shader image;
        uniform float2 resolution;
        uniform float2 scaleAnisotropy;
        uniform float persistence;
        uniform float mixStrength;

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

        vec4 main(vec2 fragCoord) {
            vec4 src = image.eval(fragCoord);
            vec2 uv = (fragCoord / max(resolution, vec2(1.0))) * scaleAnisotropy;

            float fbm = 0.0;
            float amp = 0.5;
            float freq = 1.0;
            for (int octave = 0; octave < 5; ++octave) {
                fbm += amp * valueNoise(uv * freq);
                freq *= 2.0;
                amp *= persistence;
            }
            vec3 blended = mix(src.rgb, vec3(fbm), clamp(mixStrength, 0.0, 1.0));
            return vec4(blended * src.a, src.a);
        }
    """
}
