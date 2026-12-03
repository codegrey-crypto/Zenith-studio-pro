package com.zenith.studio.customfx

/**
 * Bundles the 9 Signature `[PRO]` Zenith Studio Shaders out of the box:
 * 1. `cinematic_punch` — Cinematic Punch [PRO] (Color & Grade)
 * 2. `radial_rush`     — Radial Rush [PRO] (Blur & Focus)
 * 3. `liquid_rupture`  — Liquid Rupture [PRO] (Distort & Warp)
 * 4. `data_collapse`   — Data Collapse [PRO] (Glitch & Digital)
 * 5. `solar_flare`     — Solar Flare [PRO] (Light & Glow)
 * 6. `poster_impact`   — Poster Impact [PRO] (Stylize & Art)
 * 7. `energy_storm`    — Energy Storm [PRO] (Procedural)
 * 8. `tape_trauma`     — Tape Trauma [PRO] (Retro & Analog)
 * 9. `holo_depth`      — Holo Depth [PRO] (3D & Depth)
 *
 * Every shader follows the strict 3-step Premultiplied Alpha pipeline:
 * `straightColor = src.rgb / max(src.a, 1e-4)` -> BT.709 Luma & Analytical Hash ->
 * `mix(orig, proc, mixAmt)` -> `vec4(clamp(final, 0.0, 1.0) * a, a)`.
 */
object BuiltInProFxPack {

    val CINEMATIC_PUNCH_PRO = CustomEffectManifest(
        id = "gm.custom.cinematic_punch",
        name = "Cinematic Punch [PRO]",
        desc = "S-curve contrast, teal shadow / warm amber highlight split-toning, and vibrance boost.",
        category = "Color & Grade",
        tags = listOf("pro", "color", "grade", "teal", "orange", "contrast", "cinematic"),
        isBuiltInPro = true,
        params = listOf(
            CustomParamSpec.Texture("inputImg", "content"),
            CustomParamSpec.Section("COLOR GRADING"),
            CustomParamSpec.Spinner("contrast", "S-Curve Contrast", default = 1.35f, min = 0.5f, max = 2.5f, step = 0.01f),
            CustomParamSpec.Spinner("vibrance", "Chroma Vibrance", default = 0.45f, min = -1.0f, max = 1.5f, step = 0.01f),
            CustomParamSpec.Spinner("splitStrength", "Split Tone Amount", default = 0.42f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Section("Split-Toning Palette"),
            CustomParamSpec.Color("shadowColor", "Teal Shadow Tint", defaultHex = "#FF0B1B3A"),
            CustomParamSpec.Color("highlightColor", "Amber Highlight Tint", defaultHex = "#FFFF9E44"),
            CustomParamSpec.Selector(
                id = "blendStyle",
                label = "Grade Blend Style",
                defaultInt = 0,
                choices = listOf(
                    SelectorChoice(0, "Teal & Orange Pro"),
                    SelectorChoice(1, "Bleach Bypass"),
                    SelectorChoice(2, "Golden Anamorphic")
                )
            ),
            CustomParamSpec.Switch("enableGlow", "Halation Highlight Glow", default = true),
            CustomParamSpec.Section("Output"),
            CustomParamSpec.Spinner("mixAmt", "Wet / Dry Mix", default = 1.0f, min = 0.0f, max = 1.0f, step = 0.01f)
        ),
        rawFragmentShader = """
            float gmLum(vec3 c) {
                return dot(c, vec3(0.2126, 0.7152, 0.0722));
            }
            void main() {
                vec2 uv = acScreenNorm;
                vec4 src = texture2DCv(inputImg.texture, uv);
                float a = max(src.a, 1e-4);
                vec3 straightColor = src.rgb / a;

                // S-curve contrast around mid-gray
                vec3 curved = clamp((straightColor - 0.5) * contrast + 0.5, 0.0, 1.0);
                curved = curved * curved * (3.0 - 2.0 * curved);

                // BT.709 Luma & Split-Toning (Teal shadows / Warm Amber highlights)
                float luma = gmLum(curved);
                vec3 splitTint = mix(shadowColor.rgb, highlightColor.rgb, smoothstep(0.15, 0.85, luma));
                vec3 toned = mix(curved, curved * (splitTint * 1.35), splitStrength);
                if (blendStyle == 1) {
                    toned = mix(toned, vec3(luma), 0.45);
                } else if (blendStyle == 2) {
                    toned = clamp(toned * vec3(1.08, 1.02, 0.90), 0.0, 1.0);
                }

                // Vibrance boost (protects already-saturated skin/highlights)
                float maxCh = max(toned.r, max(toned.g, toned.b));
                float minCh = min(toned.r, min(toned.g, toned.b));
                float sat = maxCh - minCh;
                vec3 proc = mix(vec3(gmLum(toned)), toned, 1.0 + vibrance * (1.0 - sat * 0.65));
                if (enableGlow) {
                    float hi = smoothstep(0.72, 1.0, gmLum(proc));
                    proc += highlightColor.rgb * (hi * 0.14);
                }

                vec3 finalCol = mix(straightColor, clamp(proc, 0.0, 1.0), mixAmt);
                gl_FragColor = vec4(clamp(finalCol, 0.0, 1.0) * src.a, src.a);
            }
        """.trimIndent()
    )

    val RADIAL_RUSH_PRO = CustomEffectManifest(
        id = "gm.custom.radial_rush",
        name = "Radial Rush [PRO]",
        desc = "16-tap center-outward zoom streak blur with focus safe-zone radius.",
        category = "Blur & Focus",
        tags = listOf("pro", "blur", "radial", "zoom", "rush", "focus"),
        isBuiltInPro = true,
        params = listOf(
            CustomParamSpec.Texture("inputImg", "content"),
            CustomParamSpec.Section("ZENITH FX - HYPER RADIAL STREAK"),
            CustomParamSpec.Spinner("blurStrength", "Streak Strength", default = 0.38f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("safeRadius", "Safe-Zone Radius", default = 0.18f, min = 0.0f, max = 0.75f, step = 0.01f),
            CustomParamSpec.Spinner("centerX", "Pivot X", default = 0.5f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("centerY", "Pivot Y", default = 0.5f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Switch("boostHighlights", "Boost Streak Highlights", default = true),
            CustomParamSpec.Section("Output"),
            CustomParamSpec.Spinner("mixAmt", "Wet / Dry Mix", default = 1.0f, min = 0.0f, max = 1.0f, step = 0.01f)
        ),
        rawFragmentShader = """
            float gmLum(vec3 c) {
                return dot(c, vec3(0.2126, 0.7152, 0.0722));
            }
            void main() {
                vec2 uv = acScreenNorm;
                vec4 src = texture2DCv(inputImg.texture, uv);
                float a = max(src.a, 1e-4);
                vec3 straightColor = src.rgb / a;

                vec2 pivot = vec2(centerX, centerY);
                vec2 dir = uv - pivot;
                float dist = length(dir);
                float mask = smoothstep(safeRadius, safeRadius + 0.45, dist);
                float maxReach = blurStrength * 0.36 * mask;

                vec3 accumRgb = vec3(0.0);
                float accumW = 0.0;
                float accumA = 0.0;

                for (int i = 0; i < 16; i++) {
                    float t = float(i) / 15.0;
                    vec2 sampleUv = uv - dir * (t * maxReach);
                    vec4 s = texture2DCv(inputImg.texture, sampleUv);
                    float sa = max(s.a, 1e-4);
                    vec3 sc = s.rgb / sa;
                    float w = (1.0 - t * 0.45);
                    if (boostHighlights) {
                        w *= (1.0 + gmLum(sc) * 0.85);
                    }
                    accumRgb += sc * s.a * w;
                    accumA += s.a * w;
                    accumW += w;
                }

                float outA = clamp(accumA / max(accumW, 1e-4), 0.0, 1.0);
                vec3 proc = accumRgb / max(accumA, 1e-4);
                vec3 finalCol = mix(straightColor, clamp(proc, 0.0, 1.0), mixAmt);
                float finalA = mix(src.a, outA, mixAmt);
                gl_FragColor = vec4(clamp(finalCol, 0.0, 1.0) * finalA, finalA);
            }
        """.trimIndent()
    )

    val LIQUID_RUPTURE_PRO = CustomEffectManifest(
        id = "gm.custom.liquid_rupture",
        name = "Liquid Rupture [PRO]",
        desc = "Multi-octave domain-warped simplex/sine fluid tearing with chromatic edge split.",
        category = "Distort & Warp",
        tags = listOf("pro", "distort", "warp", "liquid", "fluid", "chromatic"),
        isBuiltInPro = true,
        params = listOf(
            CustomParamSpec.Texture("inputImg", "content"),
            CustomParamSpec.Section("ZENITH FX - FLUID DOMAIN WARP"),
            CustomParamSpec.Spinner("warpAmount", "Fluid Rupture Depth", default = 0.35f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("frequency", "Turbulence Scale", default = 6.5f, min = 1.0f, max = 20.0f, step = 0.1f),
            CustomParamSpec.Spinner("chromaSplit", "Chromatic Edge Split", default = 0.32f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Selector(
                id = "fluidMode",
                label = "Displacement Mode",
                defaultInt = 0,
                choices = listOf(
                    SelectorChoice(0, "Organic Swirl"),
                    SelectorChoice(1, "Tidal Shear"),
                    SelectorChoice(2, "Vortex Tear")
                )
            ),
            CustomParamSpec.Section("Output"),
            CustomParamSpec.Spinner("mixAmt", "Wet / Dry Mix", default = 1.0f, min = 0.0f, max = 1.0f, step = 0.01f)
        ),
        rawFragmentShader = """
            float gmHash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
            }
            void main() {
                vec2 uv = acScreenNorm;
                vec4 src = texture2DCv(inputImg.texture, uv);
                float a = max(src.a, 1e-4);
                vec3 straightColor = src.rgb / a;

                vec2 p = uv * frequency + vec2(acTime * 0.35, -acTime * 0.25);
                vec2 q = vec2(
                    sin(p.x + cos(p.y * 1.35)) + 0.5 * sin(p.y * 2.1),
                    cos(p.y + sin(p.x * 1.45)) + 0.5 * cos(p.x * 2.3)
                );
                vec2 r = vec2(
                    sin(p.x + 2.2 * q.x + 1.7) + 0.25 * gmHash(floor(p)),
                    cos(p.y + 2.2 * q.y + 4.3)
                );

                vec2 disp = (q + r) * 0.045 * warpAmount;
                if (fluidMode == 1) {
                    disp.y *= 0.25;
                    disp.x *= 1.65;
                } else if (fluidMode == 2) {
                    vec2 c = uv - 0.5;
                    disp += vec2(-c.y, c.x) * warpAmount * 0.22;
                }

                vec2 chromaOff = disp * chromaSplit * 0.45;
                vec4 sR = texture2DCv(inputImg.texture, uv + disp + chromaOff);
                vec4 sG = texture2DCv(inputImg.texture, uv + disp);
                vec4 sB = texture2DCv(inputImg.texture, uv + disp - chromaOff);

                vec3 colR = sR.rgb / max(sR.a, 1e-4);
                vec3 colG = sG.rgb / max(sG.a, 1e-4);
                vec3 colB = sB.rgb / max(sB.a, 1e-4);
                vec3 proc = vec3(colR.r, colG.g, colB.b);

                float warpedA = max(sG.a, max(sR.a, sB.a));
                vec3 finalCol = mix(straightColor, clamp(proc, 0.0, 1.0), mixAmt);
                float finalA = mix(src.a, warpedA, mixAmt);
                gl_FragColor = vec4(clamp(finalCol, 0.0, 1.0) * finalA, finalA);
            }
        """.trimIndent()
    )

    val DATA_COLLAPSE_PRO = CustomEffectManifest(
        id = "gm.custom.data_collapse",
        name = "Data Collapse [PRO]",
        desc = "Quantized macroblock displacement, horizontal scanline tear bars, and YUV chroma shift.",
        category = "Glitch & Digital",
        tags = listOf("pro", "glitch", "digital", "datamosh", "macroblock", "corrupt"),
        isBuiltInPro = true,
        params = listOf(
            CustomParamSpec.Texture("inputImg", "content"),
            CustomParamSpec.Section("ZENITH FX - PACKET COLLAPSE"),
            CustomParamSpec.Spinner("glitchAmt", "Packet Corruption", default = 0.48f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("blockDensity", "Macroblock Grid", default = 18.0f, min = 4.0f, max = 64.0f, step = 1.0f),
            CustomParamSpec.Spinner("chromaShift", "YUV Chroma Split", default = 0.35f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Switch("invertBursts", "Invert Corrupt Blocks", default = false),
            CustomParamSpec.Section("Output"),
            CustomParamSpec.Spinner("mixAmt", "Wet / Dry Mix", default = 1.0f, min = 0.0f, max = 1.0f, step = 0.01f)
        ),
        rawFragmentShader = """
            float gmLum(vec3 c) {
                return dot(c, vec3(0.2126, 0.7152, 0.0722));
            }
            float gmHash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
            }
            void main() {
                vec2 uv = acScreenNorm;
                vec4 src = texture2DCv(inputImg.texture, uv);
                float a = max(src.a, 1e-4);
                vec3 straightColor = src.rgb / a;

                float timeStep = floor(acTime * 12.0);
                vec2 blockId = floor(uv * blockDensity);
                float rndBlock = gmHash(blockId + vec2(timeStep, timeStep * 0.7));
                float rndLine = gmHash(vec2(floor(uv.y * blockDensity * 2.5), timeStep));

                vec2 tearOffset = vec2(0.0);
                if (rndBlock < glitchAmt * 0.55) {
                    tearOffset.x = (rndBlock - 0.25) * 0.28 * glitchAmt;
                }
                if (rndLine < glitchAmt * 0.4) {
                    tearOffset.x += (rndLine - 0.2) * 0.18 * glitchAmt;
                }

                float cOff = chromaShift * 0.045 * (0.4 + 0.6 * glitchAmt);
                vec4 sY = texture2DCv(inputImg.texture, uv + tearOffset);
                vec4 sU = texture2DCv(inputImg.texture, uv + tearOffset + vec2(cOff, 0.0));
                vec4 sV = texture2DCv(inputImg.texture, uv + tearOffset - vec2(cOff, 0.0));

                vec3 cY = sY.rgb / max(sY.a, 1e-4);
                vec3 cU = sU.rgb / max(sU.a, 1e-4);
                vec3 cV = sV.rgb / max(sV.a, 1e-4);

                vec3 proc = vec3(cU.r, cY.g, cV.b);
                if (invertBursts && rndBlock > (1.0 - glitchAmt * 0.28)) {
                    proc = 1.0 - proc;
                }

                float outA = max(sY.a, max(sU.a, sV.a));
                vec3 finalCol = mix(straightColor, clamp(proc, 0.0, 1.0), mixAmt);
                float finalA = mix(src.a, outA, mixAmt);
                gl_FragColor = vec4(clamp(finalCol, 0.0, 1.0) * finalA, finalA);
            }
        """.trimIndent()
    )

    val SOLAR_FLARE_PRO = CustomEffectManifest(
        id = "gm.custom.solar_flare",
        name = "Solar Flare [PRO]",
        desc = "Anamorphic horizontal streak, radial halo ring, and high-luma bloom composite.",
        category = "Light & Glow",
        tags = listOf("pro", "light", "glow", "flare", "anamorphic", "solar", "bloom"),
        isBuiltInPro = true,
        params = listOf(
            CustomParamSpec.Texture("inputImg", "content"),
            CustomParamSpec.Section("ZENITH FX - OPTICAL FLARE"),
            CustomParamSpec.Spinner("flareIntensity", "Flare Intensity", default = 0.72f, min = 0.0f, max = 2.0f, step = 0.01f),
            CustomParamSpec.Spinner("streakSpan", "Anamorphic Streak Span", default = 0.55f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("haloRadius", "Solar Halo Radius", default = 0.32f, min = 0.05f, max = 0.85f, step = 0.01f),
            CustomParamSpec.Color("flareTint", "Optical Flare Tint", defaultHex = "#FFFFA726"),
            CustomParamSpec.Section("Output"),
            CustomParamSpec.Spinner("mixAmt", "Wet / Dry Mix", default = 1.0f, min = 0.0f, max = 1.0f, step = 0.01f)
        ),
        rawFragmentShader = """
            float gmLum(vec3 c) {
                return dot(c, vec3(0.2126, 0.7152, 0.0722));
            }
            void main() {
                vec2 uv = acScreenNorm;
                vec4 src = texture2DCv(inputImg.texture, uv);
                float a = max(src.a, 1e-4);
                vec3 straightColor = src.rgb / a;

                // Horizontal anamorphic streak sampling
                vec3 streak = vec3(0.0);
                for (int i = -4; i <= 4; i++) {
                    float fi = float(i) / 4.0;
                    vec2 sUv = uv + vec2(fi * streakSpan * 0.22, 0.0);
                    vec4 tap = texture2DCv(inputImg.texture, sUv);
                    vec3 tapCol = tap.rgb / max(tap.a, 1e-4);
                    float bright = max(0.0, gmLum(tapCol) - 0.35);
                    float w = 1.0 - abs(fi) * 0.65;
                    streak += tapCol * bright * w;
                }
                streak *= 0.35 * flareTint.rgb;

                // Radial solar core + halo ring
                vec2 d = uv - vec2(0.5, 0.5);
                float r = length(d);
                float coreGlow = exp(-r * 6.5) * 0.55;
                float haloRing = exp(-pow((r - haloRadius) * 14.0, 2.0)) * 0.42;
                float anamorphicBar = exp(-abs(d.y) * 28.0) * exp(-abs(d.x) * 2.5) * streakSpan * 0.55;

                vec3 opticalAdd = (streak + flareTint.rgb * (coreGlow + haloRing + anamorphicBar)) * flareIntensity;
                vec3 proc = clamp(straightColor + opticalAdd, 0.0, 1.0);

                vec3 finalCol = mix(straightColor, proc, mixAmt);
                gl_FragColor = vec4(clamp(finalCol, 0.0, 1.0) * a, a);
            }
        """.trimIndent()
    )

    val POSTER_IMPACT_PRO = CustomEffectManifest(
        id = "gm.custom.poster_impact",
        name = "Poster Impact [PRO]",
        desc = "4-level silk-screen luminance posterization with bold Sobel ink outlines and halftone shadow dots.",
        category = "Stylize & Art",
        tags = listOf("pro", "stylize", "poster", "halftone", "ink", "comic", "silk"),
        isBuiltInPro = true,
        params = listOf(
            CustomParamSpec.Texture("inputImg", "content"),
            CustomParamSpec.Section("ZENITH FX - SILK-SCREEN PRINT"),
            CustomParamSpec.Spinner("posterLevels", "Posterize Levels", default = 4.0f, min = 2.0f, max = 10.0f, step = 1.0f),
            CustomParamSpec.Spinner("inkStrength", "Sobel Ink Outline", default = 0.78f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("dotFrequency", "Shadow Halftone Dots", default = 42.0f, min = 12.0f, max = 96.0f, step = 1.0f),
            CustomParamSpec.Color("inkColor", "Ink Outline Color", defaultHex = "#FF111827"),
            CustomParamSpec.Section("Output"),
            CustomParamSpec.Spinner("mixAmt", "Wet / Dry Mix", default = 1.0f, min = 0.0f, max = 1.0f, step = 0.01f)
        ),
        rawFragmentShader = """
            float gmLum(vec3 c) {
                return dot(c, vec3(0.2126, 0.7152, 0.0722));
            }
            void main() {
                vec2 uv = acScreenNorm;
                vec4 src = texture2DCv(inputImg.texture, uv);
                float a = max(src.a, 1e-4);
                vec3 straightColor = src.rgb / a;

                vec2 texel = 1.5 / max(acScreenSize, vec2(64.0));
                vec4 nL = texture2DCv(inputImg.texture, uv - vec2(texel.x, 0.0));
                vec4 nR = texture2DCv(inputImg.texture, uv + vec2(texel.x, 0.0));
                vec4 nT = texture2DCv(inputImg.texture, uv - vec2(0.0, texel.y));
                vec4 nB = texture2DCv(inputImg.texture, uv + vec2(0.0, texel.y));

                float lL = gmLum(nL.rgb / max(nL.a, 1e-4));
                float lR = gmLum(nR.rgb / max(nR.a, 1e-4));
                float lT = gmLum(nT.rgb / max(nT.a, 1e-4));
                float lB = gmLum(nB.rgb / max(nB.a, 1e-4));

                float edge = clamp(length(vec2(lR - lL, lB - lT)) * 3.8, 0.0, 1.0);
                float lv = max(posterLevels, 2.0);
                vec3 poster = floor(straightColor * lv + 0.5) / lv;

                // Halftone dot screen in shadows
                float luma = gmLum(straightColor);
                vec2 grid = fract(uv * dotFrequency) - 0.5;
                float dotDist = length(grid);
                float dotMask = smoothstep(0.38, 0.28, dotDist) * (1.0 - smoothstep(0.18, 0.58, luma));

                vec3 inked = mix(poster, inkColor.rgb, clamp(edge * inkStrength + dotMask * 0.55, 0.0, 1.0));
                vec3 finalCol = mix(straightColor, clamp(inked, 0.0, 1.0), mixAmt);
                gl_FragColor = vec4(clamp(finalCol, 0.0, 1.0) * a, a);
            }
        """.trimIndent()
    )

    val ENERGY_STORM_PRO = CustomEffectManifest(
        id = "gm.custom.energy_storm",
        name = "Energy Storm [PRO]",
        desc = "Fractal Brownian Motion (fBm) electric plasma filaments overlaid with additive glow.",
        category = "Procedural",
        tags = listOf("pro", "procedural", "plasma", "energy", "storm", "lightning", "fbm"),
        isBuiltInPro = true,
        params = listOf(
            CustomParamSpec.Texture("inputImg", "content"),
            CustomParamSpec.Section("ZENITH FX - ELECTRIC FBM PLASMA"),
            CustomParamSpec.Spinner("stormScale", "Filament Frequency", default = 5.5f, min = 1.0f, max = 16.0f, step = 0.1f),
            CustomParamSpec.Spinner("arcIntensity", "Electric Glow Intensity", default = 0.78f, min = 0.0f, max = 2.0f, step = 0.01f),
            CustomParamSpec.Color("coreColor", "Electric Core Color", defaultHex = "#FF00E5FF"),
            CustomParamSpec.Color("auraColor", "Plasma Aura Color", defaultHex = "#FF7C4DFF"),
            CustomParamSpec.Section("Output"),
            CustomParamSpec.Spinner("mixAmt", "Wet / Dry Mix", default = 1.0f, min = 0.0f, max = 1.0f, step = 0.01f)
        ),
        rawFragmentShader = """
            float gmHash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
            }
            float gmNoise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                vec2 u = f * f * (3.0 - 2.0 * f);
                return mix(
                    mix(gmHash(i + vec2(0.0, 0.0)), gmHash(i + vec2(1.0, 0.0)), u.x),
                    mix(gmHash(i + vec2(0.0, 1.0)), gmHash(i + vec2(1.0, 1.0)), u.x),
                    u.y
                );
            }
            void main() {
                vec2 uv = acScreenNorm;
                vec4 src = texture2DCv(inputImg.texture, uv);
                float a = max(src.a, 1e-4);
                vec3 straightColor = src.rgb / a;

                vec2 p = uv * stormScale + vec2(acTime * 0.4, -acTime * 0.3);
                float fbm = 0.500 * gmNoise(p);
                p = p * 2.03 + vec2(1.7, 9.2);
                fbm += 0.250 * gmNoise(p);
                p = p * 2.01 - vec2(acTime * 0.6, 2.8);
                fbm += 0.125 * gmNoise(p);

                float ridge = 1.0 - abs(fbm * 2.0 - 1.0);
                float arc = pow(clamp(ridge, 0.0, 1.0), 4.5);
                float aura = pow(clamp(ridge, 0.0, 1.0), 1.8);

                vec3 plasma = (auraColor.rgb * aura * 0.65 + coreColor.rgb * arc * 1.45) * arcIntensity;
                vec3 proc = clamp(straightColor + plasma, 0.0, 1.0);

                vec3 finalCol = mix(straightColor, proc, mixAmt);
                gl_FragColor = vec4(clamp(finalCol, 0.0, 1.0) * a, a);
            }
        """.trimIndent()
    )

    val TAPE_TRAUMA_PRO = CustomEffectManifest(
        id = "gm.custom.tape_trauma",
        name = "Tape Trauma [PRO]",
        desc = "VHS tracking wave distortion, luma/chroma delay bleed, film grain, and shadow fade.",
        category = "Retro & Analog",
        tags = listOf("pro", "retro", "analog", "vhs", "tape", "grain", "trauma"),
        isBuiltInPro = true,
        params = listOf(
            CustomParamSpec.Texture("inputImg", "content"),
            CustomParamSpec.Section("ZENITH FX - ANALOG VHS DECK"),
            CustomParamSpec.Spinner("trackingWave", "Tape Tracking Wobble", default = 0.42f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("chromaBleed", "Chroma Delay Bleed", default = 0.48f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("filmGrain", "Silver-Halide Grain", default = 0.26f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("shadowFade", "Milky Shadow Lift", default = 0.18f, min = 0.0f, max = 0.6f, step = 0.01f),
            CustomParamSpec.Switch("tearBarEnabled", "Bottom Head-Switch Bar", default = true),
            CustomParamSpec.Section("Output"),
            CustomParamSpec.Spinner("mixAmt", "Wet / Dry Mix", default = 1.0f, min = 0.0f, max = 1.0f, step = 0.01f)
        ),
        rawFragmentShader = """
            float gmLum(vec3 c) {
                return dot(c, vec3(0.2126, 0.7152, 0.0722));
            }
            float gmHash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
            }
            void main() {
                vec2 uv = acScreenNorm;
                vec4 src = texture2DCv(inputImg.texture, uv);
                float a = max(src.a, 1e-4);
                vec3 straightColor = src.rgb / a;

                float wave = sin(uv.y * 28.0 + acTime * 4.0) * 0.012 * trackingWave;
                if (tearBarEnabled && uv.y > 0.88) {
                    wave += (gmHash(vec2(floor(uv.y * 120.0), acTime)) - 0.5) * 0.08 * trackingWave;
                }

                vec2 warpedUv = uv + vec2(wave, 0.0);
                vec4 lumaTap = texture2DCv(inputImg.texture, warpedUv);
                vec4 chromaTap = texture2DCv(inputImg.texture, warpedUv + vec2(chromaBleed * 0.024, 0.0));

                vec3 cL = lumaTap.rgb / max(lumaTap.a, 1e-4);
                vec3 cC = chromaTap.rgb / max(chromaTap.a, 1e-4);

                float luma = gmLum(cL);
                vec3 bled = mix(vec3(luma), cC, 1.15);
                vec3 lifted = mix(bled, vec3(0.16, 0.14, 0.18), shadowFade * (1.0 - luma));

                float grain = (gmHash(uv * acScreenSize + vec2(acTime * 60.0)) - 0.5) * filmGrain * 0.35;
                vec3 proc = clamp(lifted + vec3(grain), 0.0, 1.0);

                float outA = max(lumaTap.a, chromaTap.a);
                vec3 finalCol = mix(straightColor, proc, mixAmt);
                float finalA = mix(src.a, outA, mixAmt);
                gl_FragColor = vec4(clamp(finalCol, 0.0, 1.0) * finalA, finalA);
            }
        """.trimIndent()
    )

    val HOLO_DEPTH_PRO = CustomEffectManifest(
        id = "gm.custom.holo_depth",
        name = "Holo Depth [PRO]",
        desc = "Luminance-driven RGB parallax displacement with holographic scanline interference.",
        category = "3D & Depth",
        tags = listOf("pro", "3d", "depth", "parallax", "hologram", "scanline"),
        isBuiltInPro = true,
        params = listOf(
            CustomParamSpec.Texture("inputImg", "content"),
            CustomParamSpec.Section("ZENITH FX - HOLOGRAPHIC PARALLAX"),
            CustomParamSpec.Spinner("depthShift", "3D Parallax Depth", default = 0.45f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Spinner("scanDensity", "Hologram Scanlines", default = 140.0f, min = 20.0f, max = 320.0f, step = 2.0f),
            CustomParamSpec.Spinner("holoGlow", "Interference Glow", default = 0.38f, min = 0.0f, max = 1.0f, step = 0.01f),
            CustomParamSpec.Color("holoTint", "Hologram Beam Tint", defaultHex = "#FF00E5FF"),
            CustomParamSpec.Section("Output"),
            CustomParamSpec.Spinner("mixAmt", "Wet / Dry Mix", default = 1.0f, min = 0.0f, max = 1.0f, step = 0.01f)
        ),
        rawFragmentShader = """
            float gmLum(vec3 c) {
                return dot(c, vec3(0.2126, 0.7152, 0.0722));
            }
            void main() {
                vec2 uv = acScreenNorm;
                vec4 src = texture2DCv(inputImg.texture, uv);
                float a = max(src.a, 1e-4);
                vec3 straightColor = src.rgb / a;

                float depth = gmLum(straightColor);
                vec2 parallaxVec = vec2(depthShift * 0.032 * (depth - 0.5), depthShift * 0.012 * (depth - 0.5));

                vec4 sR = texture2DCv(inputImg.texture, uv + parallaxVec);
                vec4 sG = texture2DCv(inputImg.texture, uv);
                vec4 sB = texture2DCv(inputImg.texture, uv - parallaxVec);

                vec3 colR = sR.rgb / max(sR.a, 1e-4);
                vec3 colG = sG.rgb / max(sG.a, 1e-4);
                vec3 colB = sB.rgb / max(sB.a, 1e-4);

                vec3 stereo = vec3(colR.r, colG.g, colB.b);
                float scan = 0.5 + 0.5 * sin(uv.y * scanDensity + acTime * 6.0);
                vec3 holoBeam = mix(stereo, holoTint.rgb * (0.4 + 0.8 * depth), holoGlow * (0.35 + 0.65 * scan));

                float outA = max(sG.a, max(sR.a, sB.a));
                vec3 finalCol = mix(straightColor, clamp(holoBeam, 0.0, 1.0), mixAmt);
                float finalA = mix(src.a, outA, mixAmt);
                gl_FragColor = vec4(clamp(finalCol, 0.0, 1.0) * finalA, finalA);
            }
        """.trimIndent()
    )

    val ALL_PRO_MANIFESTS: List<CustomEffectManifest> = listOf(
        CINEMATIC_PUNCH_PRO,
        RADIAL_RUSH_PRO,
        LIQUID_RUPTURE_PRO,
        DATA_COLLAPSE_PRO,
        SOLAR_FLARE_PRO,
        POSTER_IMPACT_PRO,
        ENERGY_STORM_PRO,
        TAPE_TRAUMA_PRO,
        HOLO_DEPTH_PRO
    )
}
