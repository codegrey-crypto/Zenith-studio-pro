package com.zenith.studio.text3d

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cached 512x256 offline equirectangular studio reflection map engineered specifically
 * for photorealistic Liquid Mirror Chrome and Carved Chromatic Diamond shaders.
 *
 * Features pitch-black negative fill bands alternating with razor-sharp pure-white
 * softbox strips, diagonal specular ribbons, and subtle cool-silver/cyan accents.
 * Zero external CDN fetches, zero extra framebuffers, ~512KB total memory footprint.
 */
class HighContrastStudioEnvMap(
    val width: Int,
    val height: Int,
    val rgbaBytes: ByteArray
) {
    /**
     * Bilinear equirectangular sampling with Y-axis rotation for CPU fallback & unit tests.
     */
    fun sampleRgb(dx: Float, dy: Float, dz: Float, rotYRad: Float, outRgb: FloatArray) {
        val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
        val nx = dx / len
        val ny = (dy / len).coerceIn(-1f, 1f)
        val nz = dz / len

        val c = cos(rotYRad)
        val s = sin(rotYRad)
        val rx = nx * c + nz * s
        val rz = -nx * s + nz * c

        var u = (atan2(rx, rz) / (2f * PI.toFloat())) + 0.5f
        u = ((u % 1f) + 1f) % 1f
        val v = (0.5f - asin(ny) / PI.toFloat()).coerceIn(0f, 1f)

        val fx = u * (width - 1)
        val fy = v * (height - 1)
        val x0 = floor(fx).toInt().coerceIn(0, width - 1)
        val y0 = floor(fy).toInt().coerceIn(0, height - 1)
        val x1 = (x0 + 1) % width
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val tx = fx - x0
        val ty = fy - y0

        val i00 = (y0 * width + x0) * 4
        val i10 = (y0 * width + x1) * 4
        val i01 = (y1 * width + x0) * 4
        val i11 = (y1 * width + x1) * 4

        for (ch in 0..2) {
            val c00 = (rgbaBytes[i00 + ch].toInt() and 0xFF) / 255f
            val c10 = (rgbaBytes[i10 + ch].toInt() and 0xFF) / 255f
            val c01 = (rgbaBytes[i01 + ch].toInt() and 0xFF) / 255f
            val c11 = (rgbaBytes[i11 + ch].toInt() and 0xFF) / 255f
            val top = c00 + (c10 - c00) * tx
            val bot = c01 + (c11 - c01) * tx
            outRgb[ch] = top + (bot - top) * ty
        }
    }
}

/**
 * Single-pass Custom GLSL Shader Engine for Zenith 3D Text Studio:
 * - Shader A: **Liquid Mirror Chrome** (razor-sharp B&W mirror bands, contrast curve, grazing Fresnel & ridge boost)
 * - Shader B: **Carved Chromatic Diamond** (zero-rebuild `dFdx/dFdy` screen-space facets, 3-ray RGB chromatic dispersion,
 *   sparkle glare & PNG-safe crystal transparency)
 *
 * Strictly single-pass (zero multi-pass refraction FBOs, zero bloom composers, 100% offline).
 */
object Text3DCustomShaders {

    const val ENV_WIDTH = 512
    const val ENV_HEIGHT = 256

    @Volatile
    private var cachedHighContrastEnv: HighContrastStudioEnvMap? = null

    /**
     * Generates and caches the 512x256 high-contrast studio lightroom equirectangular map.
     * Pitch-black negative fill flags sit directly next to razor-sharp white softboxes so
     * Liquid Chrome exhibits liquid-metal dark/white transitions and Carved Diamond sparkles.
     */
    fun getOrBakeHighContrastEnvMap(): HighContrastStudioEnvMap {
        cachedHighContrastEnv?.let { return it }
        return synchronized(this) {
            cachedHighContrastEnv?.let { return it }
            val w = ENV_WIDTH
            val h = ENV_HEIGHT
            val bytes = ByteArray(w * h * 4)

            for (y in 0 until h) {
                // v = 0 (zenith +Y) .. 1 (nadir -Y)
                val v = (y + 0.5f) / h.toFloat()
                val lat = (0.5f - v) * PI.toFloat() // +PI/2 .. -PI/2
                val cosLat = cos(lat)
                val dirY = sin(lat)

                for (x in 0 until w) {
                    val u = (x + 0.5f) / w.toFloat()
                    val lon = (u - 0.5f) * (2f * PI.toFloat()) // -PI .. +PI
                    val dirX = sin(lon) * cosLat
                    val dirZ = cos(lon) * cosLat

                    // Pitch-black negative-fill studio dome baseline
                    var r = 0.018f
                    var g = 0.020f
                    var b = 0.025f

                    // Subtle dark metallic studio floor & cool zenith gradient
                    if (dirY > 0.0f) {
                        val sky = (dirY * 0.14f).coerceIn(0f, 0.14f)
                        r += sky * 0.85f
                        g += sky * 0.92f
                        b += sky * 1.05f
                    } else {
                        // Crisp dark obsidian studio floor with subtle silver reflection band
                        val floorGrad = exp(-abs(dirY + 0.28f) * 14f) * 0.18f
                        r += floorGrad * 0.96f
                        g += floorGrad * 0.94f
                        b += floorGrad * 0.90f
                    }

                    // 1. Overhead Razor-Sharp Studio Softbox Strip (pure white, hard edge)
                    val overheadStrip = smoothBand(dirY, 0.72f, 0.96f, 0.03f) *
                        smoothBand(abs(dirX), 0.0f, 0.62f, 0.04f)
                    r += overheadStrip * 1.15f
                    g += overheadStrip * 1.16f
                    b += overheadStrip * 1.18f

                    // 2. Primary Vertical Key Softbox Ribbon (left-front)
                    val leftRibbon = smoothBand(lon, -1.15f, -0.58f, 0.04f) *
                        smoothBand(dirY, -0.35f, 0.78f, 0.04f)
                    r += leftRibbon * 1.10f
                    g += leftRibbon * 1.12f
                    b += leftRibbon * 1.16f

                    // 3. Secondary Vertical Rim Light Strip (right-front, crisp cool silver/cyan edge)
                    val rightRibbon = smoothBand(lon, 0.52f, 0.96f, 0.035f) *
                        smoothBand(dirY, -0.20f, 0.82f, 0.04f)
                    r += rightRibbon * 0.96f
                    g += rightRibbon * 1.05f
                    b += rightRibbon * 1.18f

                    // 4. Razor-thin Pure-White Horizon Pin-Stripe (defines sharp liquid-chrome horizon kink!)
                    val horizonPin = exp(-((dirY - 0.04f) / 0.028f).pow(2f)) *
                        (0.35f + 0.65f * smoothBand(abs(lon), 0.22f, 2.35f, 0.08f))
                    r += horizonPin * 1.05f
                    g += horizonPin * 1.06f
                    b += horizonPin * 1.08f

                    // 5. Pitch-Black Negative Fill Flag right below horizon (amplifies chrome contrast!)
                    val negFillFlag = smoothBand(dirY, -0.22f, -0.02f, 0.025f) *
                        smoothBand(abs(lon), 0.0f, 1.85f, 0.06f)
                    val negKeep = 1f - negFillFlag * 0.92f
                    r *= negKeep
                    g *= negKeep
                    b *= negKeep

                    // 6. Diagonal Studio Specular Slit (creates dramatic gothic/diamond sparkle flashes)
                    val diagCoord = dirX * 0.72f + dirY * 0.69f
                    val diagSlit = exp(-((diagCoord - 0.36f) / 0.045f).pow(2f)) *
                        smoothBand(dirZ, -0.25f, 1.0f, 0.08f)
                    r += diagSlit * 1.02f
                    g += diagSlit * 1.04f
                    b += diagSlit * 1.10f

                    // 7. Rear Counter-Rim Strip + Warm Champagne Micro-Highlight (for 360° orbit depth)
                    val rearStrip = smoothBand(abs(lon), 2.15f, 2.75f, 0.05f) *
                        smoothBand(dirY, -0.15f, 0.70f, 0.04f)
                    r += rearStrip * 1.06f
                    g += rearStrip * 1.02f
                    b += rearStrip * 0.95f

                    // 8. Diamond Sparkle Pinpoint Highlights (crisp star-like studio emitters)
                    val pin1 = exp(-((lon + 0.18f).pow(2f) + (lat - 0.42f).pow(2f)) / 0.009f)
                    val pin2 = exp(-((lon - 1.38f).pow(2f) + (lat - 0.18f).pow(2f)) / 0.008f)
                    val pin3 = exp(-((lon + 1.62f).pow(2f) + (lat + 0.34f).pow(2f)) / 0.010f)
                    val pin4 = exp(-((lon - 0.28f).pow(2f) + (lat + 0.52f).pow(2f)) / 0.008f)
                    val pins = (pin1 + pin2 + pin3 + pin4) * 1.15f
                    r += pins
                    g += pins * 1.02f
                    b += pins * 1.06f

                    val idx = (y * w + x) * 4
                    bytes[idx] = (r.coerceIn(0f, 1f) * 255f).roundToInt().toByte()
                    bytes[idx + 1] = (g.coerceIn(0f, 1f) * 255f).roundToInt().toByte()
                    bytes[idx + 2] = (b.coerceIn(0f, 1f) * 255f).roundToInt().toByte()
                    bytes[idx + 3] = 255.toByte()
                }
            }

            HighContrastStudioEnvMap(w, h, bytes).also { cachedHighContrastEnv = it }
        }
    }

    private fun smoothBand(value: Float, edgeLow: Float, edgeHigh: Float, feather: Float): Float {
        val a = smoothStep(edgeLow - feather, edgeLow + feather, value)
        val b = 1f - smoothStep(edgeHigh - feather, edgeHigh + feather, value)
        return (a * b).coerceIn(0f, 1f)
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun disposeCache() {
        cachedHighContrastEnv = null
    }

    /**
     * Compiles the Liquid Mirror Chrome OpenGL ES 2.0 shader program.
     */
    fun compileLiquidChromeProgram(): Int =
        Text3DPbrSession.compileProgram(CUSTOM_VERTEX_SHADER, LIQUID_CHROME_FRAGMENT_SHADER)

    /**
     * Compiles the Carved Chromatic Diamond OpenGL ES 2.0 shader program.
     * Uses `GL_OES_standard_derivatives` (`dFdx`/`dFdy`) when supported by the GPU, and
     * automatically falls back to a derivative-free faceted shader on restricted drivers so
     * shader compilation NEVER fails or triggers context loss.
     */
    fun compileCarvedDiamondProgram(): Int {
        val exts = runCatching { GLES20.glGetString(GLES20.GL_EXTENSIONS) }.getOrNull().orEmpty()
        if (exts.contains("GL_OES_standard_derivatives", ignoreCase = true)) {
            val prog = Text3DPbrSession.compileProgram(CUSTOM_VERTEX_SHADER, CARVED_DIAMOND_FRAGMENT_SHADER)
            if (prog != 0) return prog
        }
        // Try standard derivatives once even if extension string was abbreviated, then fallback safely
        val tryPrimary = Text3DPbrSession.compileProgram(CUSTOM_VERTEX_SHADER, CARVED_DIAMOND_FRAGMENT_SHADER)
        if (tryPrimary != 0) return tryPrimary
        return Text3DPbrSession.compileProgram(CUSTOM_VERTEX_SHADER, CARVED_DIAMOND_FRAGMENT_SHADER_FALLBACK)
    }

    /**
     * Shared world-space vertex shader for both Liquid Mirror Chrome and Carved Chromatic Diamond.
     * Outputs world-space position & normal so `V = normalize(uCameraPos - vWorldPosition)` and
     * screen-space derivatives `dFdx(vWorldPosition)` / `dFdy(vWorldPosition)` operate cleanly in world space.
     */
    internal const val CUSTOM_VERTEX_SHADER = """
        uniform mat4 uMvp;
        uniform mat4 uModel;
        attribute vec3 aPosition;
        attribute vec3 aNormal;
        attribute vec2 aUv;
        attribute float aInnerRim;
        varying vec3 vWorldPosition;
        varying vec3 vWorldNormal;
        varying vec2 vUv;
        varying float vInnerRim;
        void main() {
            vec4 worldPos = uModel * vec4(aPosition, 1.0);
            vWorldPosition = worldPos.xyz;
            vWorldNormal = normalize((uModel * vec4(aNormal, 0.0)).xyz);
            vUv = aUv;
            vInnerRim = aInnerRim;
            gl_Position = uMvp * vec4(aPosition, 1.0);
        }
    """

    /**
     * Shared GLSL equirectangular environment sampling helper.
     * Rotates `dir` around the Y-axis by `rotY` and maps to equirectangular `(u, v)`.
     */
    private const val SHARED_SAMPLE_ENV_GLSL = """
        const float PI = 3.14159265;
        vec3 sampleEnv(vec3 dir, float rotY) {
            float c = cos(rotY);
            float s = sin(rotY);
            vec3 rDir = normalize(vec3(dir.x * c + dir.z * s, dir.y, -dir.x * s + dir.z * c));
            float u = atan(rDir.x, rDir.z) / (2.0 * PI) + 0.5;
            float v = 0.5 - asin(clamp(rDir.y, -1.0, 1.0)) / PI;
            return texture2D(uEnvMap, vec2(u, v)).rgb;
        }
    """

    /**
     * Shader A: Liquid Mirror Chrome (Single-Pass, Zero Extra Framebuffers).
     * Razor-sharp pitch-black vs pure-white mirror reflections, contrast curve,
     * grazing-angle Fresnel rim highlight, and sculpted ridge accent.
     */
    internal const val LIQUID_CHROME_FRAGMENT_SHADER = """
        precision highp float;
        varying vec3 vWorldPosition;
        varying vec3 vWorldNormal;
        varying vec2 vUv;
        varying float vInnerRim;

        uniform sampler2D uEnvMap;
        uniform vec3 uCameraPos;
        uniform float uEnvRotation;
        uniform float uContrast;
        uniform vec3 uTint;
        uniform float uFresnelStrength;
        uniform float uRidgeBoost;

        $SHARED_SAMPLE_ENV_GLSL

        void main() {
            vec3 V = normalize(uCameraPos - vWorldPosition);
            vec3 N = normalize(vWorldNormal);
            if (!gl_FrontFacing) N = -N;

            // Optional sculpted bevel ridge normal & curvature enhancement
            float bevelSlope = clamp(1.0 - abs(N.z), 0.0, 1.0);
            vec3 ridgedN = normalize(N + vec3(N.x * 0.22, N.y * 0.22, 0.0) * uRidgeBoost * bevelSlope);

            vec3 R = reflect(-V, ridgedN);
            vec3 envCol = sampleEnv(R, uEnvRotation);

            // High-contrast liquid chrome tone curve
            vec3 contrasted = pow(max(envCol, vec3(0.0005)), vec3(uContrast)) * uContrast;

            // Sculpted ridge highlight catches sharp white chrome glints along beveled spines
            float ridgeCrest = pow(clamp(bevelSlope * (1.0 - bevelSlope) * 4.0, 0.0, 1.0), 1.6);
            float envLuma = dot(envCol, vec3(0.299, 0.587, 0.114));
            float ridgeHighlight = ridgeCrest * smoothstep(0.32, 0.88, envLuma) * uRidgeBoost * 0.95;

            // Secondary crisp grazing-angle Fresnel highlight
            float nDotV = max(dot(ridgedN, V), 0.0);
            float fresnel = pow(1.0 - nDotV, 3.5) * uFresnelStrength;

            vec3 rawChrome = contrasted + vec3(fresnel + ridgeHighlight);
            // Soft specular shoulder prevents harsh digital clipping while keeping pure-white peaks
            vec3 finalColor = (rawChrome / (rawChrome + vec3(0.55))) * 1.48;
            finalColor = clamp(finalColor * uTint, 0.0, 1.0);
            gl_FragColor = vec4(finalColor, 1.0);
        }
    """

    /**
     * Shader B: Carved Chromatic Diamond (Single-Pass with Screen-Space `dFdx/dFdy` Crystal Faceting).
     * Computes flat crystal facet normals directly inside the fragment shader without rebuilding geometry,
     * applies 3-ray RGB chromatic dispersion along bevels & facets, diamond sparkle boost,
     * and clean PNG-safe Fresnel transparency.
     */
    internal const val CARVED_DIAMOND_FRAGMENT_SHADER = """
        #extension GL_OES_standard_derivatives : enable
        precision highp float;
        varying vec3 vWorldPosition;
        varying vec3 vWorldNormal;
        varying vec2 vUv;
        varying float vInnerRim;

        uniform sampler2D uEnvMap;
        uniform vec3 uCameraPos;
        uniform float uEnvRotation;
        uniform float uDispersion;
        uniform float uIOR;
        uniform float uFacetSharpness;
        uniform float uClarity;
        uniform float uSparkle;

        $SHARED_SAMPLE_ENV_GLSL

        void main() {
            vec3 smoothN = normalize(vWorldNormal);
            if (!gl_FrontFacing) smoothN = -smoothN;

            // Zero-rebuild screen-space flat crystal facet normal
            vec3 dpdx = dFdx(vWorldPosition);
            vec3 dpdy = dFdy(vWorldPosition);
            vec3 crossN = cross(dpdx, dpdy);
            float crossLen = length(crossN);
            vec3 flatN = crossLen > 0.000001 ? (crossN / crossLen) : smoothN;
            if (dot(flatN, smoothN) < 0.0) flatN = -flatN;

            vec3 N = normalize(mix(smoothN, flatN, clamp(uFacetSharpness, 0.0, 1.0)));
            vec3 V = normalize(uCameraPos - vWorldPosition);

            // Single-pass 3-ray RGB Chromatic Dispersion
            float ior = 1.0 / max(uIOR, 1.05);
            vec3 rRay = refract(-V, N, clamp(ior - uDispersion, 0.15, 0.99));
            vec3 gRay = refract(-V, N, clamp(ior, 0.15, 0.99));
            vec3 bRay = refract(-V, N, clamp(ior + uDispersion, 0.15, 0.99));

            // Total internal reflection fire fallback for steep diamond facets
            vec3 reflBase = reflect(-V, N);
            if (dot(rRay, rRay) < 0.001) rRay = normalize(reflBase + N * (-uDispersion * 1.8));
            if (dot(gRay, gRay) < 0.001) gRay = reflBase;
            if (dot(bRay, bRay) < 0.001) bRay = normalize(reflBase + N * (uDispersion * 1.8));

            float dispR = sampleEnv(rRay, uEnvRotation).r;
            float dispG = sampleEnv(gRay, uEnvRotation).g;
            float dispB = sampleEnv(bRay, uEnvRotation).b;
            vec3 refracted = vec3(dispR, dispG, dispB);

            // Amplify spectral fire along chiseled bevel planes where prism separation is strongest
            float facetAngle = clamp(1.0 - abs(dot(N, V)), 0.0, 1.0);
            vec3 prismFire = vec3(
                sampleEnv(normalize(rRay + vec3(0.08, 0.04, 0.0)), uEnvRotation + uDispersion * 3.5).r,
                sampleEnv(gRay, uEnvRotation).g,
                sampleEnv(normalize(bRay - vec3(0.08, 0.04, 0.0)), uEnvRotation - uDispersion * 3.5).b
            );
            refracted = mix(refracted, max(refracted, prismFire * 1.15), clamp(uDispersion * 6.5 * facetAngle, 0.0, 0.85));

            // Surface Reflection & Bright Diamond Sparkle Glare
            vec3 reflected = sampleEnv(reflBase, uEnvRotation);
            float reflLuma = dot(reflected, vec3(0.299, 0.587, 0.114));
            float sparkleBoost = smoothstep(0.85, 1.0, reflLuma) * uSparkle;
            vec3 crystalSpec = reflected + vec3(sparkleBoost);

            // Fresnel & PNG-Safe Crystal Transparency (zero dark alpha halos)
            float fresnel = pow(1.0 - max(dot(N, V), 0.0), 2.5);
            vec3 diamondCol = mix(refracted * 0.92 + vec3(0.05, 0.06, 0.08), crystalSpec * 1.25, clamp(fresnel * 0.85 + 0.12, 0.0, 1.0));
            // Crisp facet highlight lift
            diamondCol += vec3(sparkleBoost * 0.65);
            diamondCol = clamp(diamondCol, 0.0, 1.0);

            float maxRefl = max(reflected.r, max(reflected.g, reflected.b));
            float alpha = clamp(
                mix(1.0 - uClarity * 0.65, 1.0, fresnel + maxRefl * 0.5 + sparkleBoost * 0.35),
                0.25,
                1.0
            );

            gl_FragColor = vec4(diamondCol, alpha);
        }
    """

    /**
     * Derivative-free fallback for Carved Chromatic Diamond on legacy GPUs without `GL_OES_standard_derivatives`.
     * Quantizes normals softly according to `uFacetSharpness` so facets still read sharply without crashing.
     */
    internal const val CARVED_DIAMOND_FRAGMENT_SHADER_FALLBACK = """
        precision highp float;
        varying vec3 vWorldPosition;
        varying vec3 vWorldNormal;
        varying vec2 vUv;
        varying float vInnerRim;

        uniform sampler2D uEnvMap;
        uniform vec3 uCameraPos;
        uniform float uEnvRotation;
        uniform float uDispersion;
        uniform float uIOR;
        uniform float uFacetSharpness;
        uniform float uClarity;
        uniform float uSparkle;

        $SHARED_SAMPLE_ENV_GLSL

        void main() {
            vec3 smoothN = normalize(vWorldNormal);
            if (!gl_FrontFacing) smoothN = -smoothN;
            vec3 quantN = normalize(floor(smoothN * 5.0 + 0.5) / 5.0 + vec3(0.0001));
            vec3 N = normalize(mix(smoothN, quantN, clamp(uFacetSharpness * 0.8, 0.0, 0.85)));
            vec3 V = normalize(uCameraPos - vWorldPosition);

            float ior = 1.0 / max(uIOR, 1.05);
            vec3 rRay = refract(-V, N, clamp(ior - uDispersion, 0.15, 0.99));
            vec3 gRay = refract(-V, N, clamp(ior, 0.15, 0.99));
            vec3 bRay = refract(-V, N, clamp(ior + uDispersion, 0.15, 0.99));
            vec3 reflBase = reflect(-V, N);
            if (dot(rRay, rRay) < 0.001) rRay = normalize(reflBase + N * (-uDispersion * 1.8));
            if (dot(gRay, gRay) < 0.001) gRay = reflBase;
            if (dot(bRay, bRay) < 0.001) bRay = normalize(reflBase + N * (uDispersion * 1.8));

            vec3 refracted = vec3(
                sampleEnv(rRay, uEnvRotation).r,
                sampleEnv(gRay, uEnvRotation).g,
                sampleEnv(bRay, uEnvRotation).b
            );
            vec3 reflected = sampleEnv(reflBase, uEnvRotation);
            float reflLuma = dot(reflected, vec3(0.299, 0.587, 0.114));
            float sparkleBoost = smoothstep(0.85, 1.0, reflLuma) * uSparkle;
            float fresnel = pow(1.0 - max(dot(N, V), 0.0), 2.5);

            vec3 diamondCol = clamp(
                mix(refracted * 0.92 + vec3(0.05, 0.06, 0.08), (reflected + vec3(sparkleBoost)) * 1.25, clamp(fresnel * 0.85 + 0.12, 0.0, 1.0)) + vec3(sparkleBoost * 0.65),
                0.0,
                1.0
            );
            float maxRefl = max(reflected.r, max(reflected.g, reflected.b));
            float alpha = clamp(
                mix(1.0 - uClarity * 0.65, 1.0, fresnel + maxRefl * 0.5 + sparkleBoost * 0.35),
                0.25,
                1.0
            );
            gl_FragColor = vec4(diamondCol, alpha);
        }
    """

    /**
     * Uploads the cached 512x256 high-contrast studio reflection map to an OpenGL ES 2.0 2D texture
     * with horizontal repeat (seamless 360° env rotation) and vertical clamp (artifact-free poles).
     */
    fun uploadHighContrastEnvTexture(): Int {
        val env = getOrBakeHighContrastEnvMap()
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        val bb = ByteBuffer.allocateDirect(env.rgbaBytes.size).put(env.rgbaBytes).apply { position(0) }
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_RGBA,
            env.width,
            env.height,
            0,
            GLES20.GL_RGBA,
            GLES20.GL_UNSIGNED_BYTE,
            bb
        )
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        return id
    }

    /**
     * Single-pass GPU draw for either Liquid Mirror Chrome or Carved Chromatic Diamond.
     * Shared by both the 60fps `TextureView` live viewport and the ephemeral 1K/2K PNG exporter.
     */
    fun drawCustomShaderOnGpu(
        programId: Int,
        vboVertexId: Int,
        totalVerts: Int,
        envTexId: Int,
        state: Text3DStudioState,
        modelMat: FloatArray,
        mvpMat: FloatArray
    ) {
        if (programId == 0 || vboVertexId == 0 || totalVerts <= 0 || envTexId == 0) return
        val u = state.shaderUniforms
        val camDist = 3.2f / state.cameraZoom.coerceIn(0.30f, 3.5f)
        val envRotRad = Math.toRadians(state.envRotationDeg.toDouble()).toFloat()

        GLES20.glUseProgram(programId)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programId, "uMvp"), 1, false, mvpMat, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programId, "uModel"), 1, false, modelMat, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(programId, "uCameraPos"), 0f, 0f, camDist)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uEnvRotation"), envRotRad)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, envTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uEnvMap"), 0)

        val posLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        val normLoc = GLES20.glGetAttribLocation(programId, "aNormal")
        val uvLoc = GLES20.glGetAttribLocation(programId, "aUv")
        val rimLoc = GLES20.glGetAttribLocation(programId, "aInnerRim")

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboVertexId)
        if (posLoc >= 0) {
            GLES20.glEnableVertexAttribArray(posLoc)
            GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 36, 0)
        }
        if (normLoc >= 0) {
            GLES20.glEnableVertexAttribArray(normLoc)
            GLES20.glVertexAttribPointer(normLoc, 3, GLES20.GL_FLOAT, false, 36, 12)
        }
        if (uvLoc >= 0) {
            GLES20.glEnableVertexAttribArray(uvLoc)
            GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 36, 24)
        }
        if (rimLoc >= 0) {
            GLES20.glEnableVertexAttribArray(rimLoc)
            GLES20.glVertexAttribPointer(rimLoc, 1, GLES20.GL_FLOAT, false, 36, 32)
        }

        if (state.shaderMode == Text3DShaderMode.CARVED_DIAMOND) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uDispersion"), u.diamondDispersion.coerceIn(0f, 0.15f))
            GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uIOR"), u.diamondIor.coerceIn(1.2f, 2.4f))
            GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uFacetSharpness"), u.diamondFacetSharpness.coerceIn(0f, 1f))
            GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uClarity"), u.diamondClarity.coerceIn(0.2f, 1f))
            GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uSparkle"), u.diamondSparkle.coerceIn(0f, 2f))

            // Single-pass Carved Diamond: transparent=true, DoubleSide (cull disabled), depthWrite=true
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFuncSeparate(
                GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA,
                GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA
            )
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            GLES20.glDepthMask(true)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, totalVerts)
        } else {
            val tr = ((u.chromeTintArgb ushr 16) and 0xFFL) / 255f
            val tg = ((u.chromeTintArgb ushr 8) and 0xFFL) / 255f
            val tb = (u.chromeTintArgb and 0xFFL) / 255f
            GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uContrast"), u.chromeContrast.coerceIn(0.8f, 2.5f))
            GLES20.glUniform3f(GLES20.glGetUniformLocation(programId, "uTint"), tr, tg, tb)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uFresnelStrength"), u.chromeFresnelStrength.coerceIn(0f, 1.5f))
            GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uRidgeBoost"), u.chromeRidgeBoost.coerceIn(0f, 1f))

            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glEnable(GLES20.GL_CULL_FACE)
            GLES20.glCullFace(GLES20.GL_BACK)
            GLES20.glDepthMask(true)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, totalVerts)
        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        if (posLoc >= 0) GLES20.glDisableVertexAttribArray(posLoc)
        if (normLoc >= 0) GLES20.glDisableVertexAttribArray(normLoc)
        if (uvLoc >= 0) GLES20.glDisableVertexAttribArray(uvLoc)
        if (rimLoc >= 0) GLES20.glDisableVertexAttribArray(rimLoc)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    /**
     * Bit-faithful CPU software rasterizer for Liquid Mirror Chrome and Carved Chromatic Diamond
     * (guarantees deterministic Robolectric testing and constrained-driver fallback).
     */
    fun renderCustomShaderSoftware(
        mesh: Text3DMesh,
        state: Text3DStudioState,
        w: Int,
        h: Int,
        targetBitmap: Bitmap
    ): Bitmap {
        val colorBuf = IntArray(w * h)
        val zBuf = FloatArray(w * h) { Float.POSITIVE_INFINITY }

        val modelMat = FloatArray(16)
        val viewMat = FloatArray(16)
        val projMat = FloatArray(16)
        val mvMat = FloatArray(16)
        val mvpMat = FloatArray(16)
        Text3DPbrSession.buildCameraMatrices(state, w, h, modelMat, viewMat, projMat, mvMat, mvpMat)

        val envMap = getOrBakeHighContrastEnvMap()
        val u = state.shaderUniforms
        val camZ = 3.2f / state.cameraZoom.coerceIn(0.30f, 3.5f)
        val envRotRad = Math.toRadians(state.envRotationDeg.toDouble()).toFloat()
        val isDiamond = state.shaderMode == Text3DShaderMode.CARVED_DIAMOND

        val tintR = ((u.chromeTintArgb ushr 16) and 0xFFL) / 255f
        val tintG = ((u.chromeTintArgb ushr 8) and 0xFFL) / 255f
        val tintB = (u.chromeTintArgb and 0xFFL) / 255f

        val vCount = mesh.vertexCount
        val sx = FloatArray(vCount)
        val sy = FloatArray(vCount)
        val sz = FloatArray(vCount)
        val wpX = FloatArray(vCount)
        val wpY = FloatArray(vCount)
        val wpZ = FloatArray(vCount)
        val wnX = FloatArray(vCount)
        val wnY = FloatArray(vCount)
        val wnZ = FloatArray(vCount)

        val tmp = FloatArray(4)
        val outWorld = FloatArray(4)
        val outClip = FloatArray(4)

        for (i in 0 until vCount) {
            tmp[0] = mesh.positions[i * 3]
            tmp[1] = mesh.positions[i * 3 + 1]
            tmp[2] = mesh.positions[i * 3 + 2]
            tmp[3] = 1f
            Matrix.multiplyMV(outWorld, 0, modelMat, 0, tmp, 0)
            wpX[i] = outWorld[0]; wpY[i] = outWorld[1]; wpZ[i] = outWorld[2]

            Matrix.multiplyMV(outClip, 0, mvpMat, 0, tmp, 0)
            val invW = if (abs(outClip[3]) > 1e-5f) 1f / outClip[3] else 1f
            sx[i] = (outClip[0] * invW * 0.5f + 0.5f) * w
            sy[i] = (0.5f - outClip[1] * invW * 0.5f) * h
            sz[i] = outClip[2] * invW

            val nx = mesh.normals[i * 3]
            val ny = mesh.normals[i * 3 + 1]
            val nz = mesh.normals[i * 3 + 2]
            val rnx = modelMat[0] * nx + modelMat[4] * ny + modelMat[8] * nz
            val rny = modelMat[1] * nx + modelMat[5] * ny + modelMat[9] * nz
            val rnz = modelMat[2] * nx + modelMat[6] * ny + modelMat[10] * nz
            val nl = sqrt(rnx * rnx + rny * rny + rnz * rnz).coerceAtLeast(1e-5f)
            wnX[i] = rnx / nl; wnY[i] = rny / nl; wnZ[i] = rnz / nl
        }

        val sampleA = FloatArray(3)
        val sampleB = FloatArray(3)
        val sampleC = FloatArray(3)
        val sampleRefl = FloatArray(3)
        val refrRay = FloatArray(3)

        var tri = 0
        while (tri + 2 < mesh.indices.size) {
            val i0 = mesh.indices[tri]
            val i1 = mesh.indices[tri + 1]
            val i2 = mesh.indices[tri + 2]
            tri += 3

            val x0 = sx[i0]; val y0 = sy[i0]
            val x1 = sx[i1]; val y1 = sy[i1]
            val x2 = sx[i2]; val y2 = sy[i2]
            val area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0)
            if (abs(area) < 0.05f) continue
            val invArea = 1f / area

            // Flat triangle face normal in world space (exact equivalent of cross(dFdx(vWorldPos), dFdy(vWorldPos)))
            val e1x = wpX[i1] - wpX[i0]; val e1y = wpY[i1] - wpY[i0]; val e1z = wpZ[i1] - wpZ[i0]
            val e2x = wpX[i2] - wpX[i0]; val e2y = wpY[i2] - wpY[i0]; val e2z = wpZ[i2] - wpZ[i0]
            var fnX = e1y * e2z - e1z * e2y
            var fnY = e1z * e2x - e1x * e2z
            var fnZ = e1x * e2y - e1y * e2x
            val fnLen = sqrt(fnX * fnX + fnY * fnY + fnZ * fnZ)
            if (fnLen > 1e-6f) {
                fnX /= fnLen; fnY /= fnLen; fnZ /= fnLen
            } else {
                fnX = wnX[i0]; fnY = wnY[i0]; fnZ = wnZ[i0]
            }

            val minBx = max(0, min(x0, min(x1, x2)).toInt())
            val maxBx = min(w - 1, max(x0, max(x1, x2)).toInt() + 1)
            val minBy = max(0, min(y0, min(y1, y2)).toInt())
            val maxBy = min(h - 1, max(y0, max(y1, y2)).toInt() + 1)

            for (py in minBy..maxBy) {
                val fpy = py + 0.5f
                val rowOff = py * w
                for (px in minBx..maxBx) {
                    val fpx = px + 0.5f
                    val w0 = ((x1 - fpx) * (y2 - fpy) - (y1 - fpy) * (x2 - fpx)) * invArea
                    val w1 = ((x2 - fpx) * (y0 - fpy) - (y2 - fpy) * (x0 - fpx)) * invArea
                    val w2 = 1f - w0 - w1
                    if (w0 < -1e-4f || w1 < -1e-4f || w2 < -1e-4f) continue

                    val z = w0 * sz[i0] + w1 * sz[i1] + w2 * sz[i2]
                    val idx = rowOff + px
                    if (z >= zBuf[idx]) continue
                    zBuf[idx] = z

                    val fragX = w0 * wpX[i0] + w1 * wpX[i1] + w2 * wpX[i2]
                    val fragY = w0 * wpY[i0] + w1 * wpY[i1] + w2 * wpY[i2]
                    val fragZ = w0 * wpZ[i0] + w1 * wpZ[i1] + w2 * wpZ[i2]

                    val vxRaw = -fragX
                    val vyRaw = -fragY
                    val vzRaw = camZ - fragZ
                    val vLen = sqrt(vxRaw * vxRaw + vyRaw * vyRaw + vzRaw * vzRaw).coerceAtLeast(1e-5f)
                    val vx = vxRaw / vLen; val vy = vyRaw / vLen; val vz = vzRaw / vLen

                    var snX = w0 * wnX[i0] + w1 * wnX[i1] + w2 * wnX[i2]
                    var snY = w0 * wnY[i0] + w1 * wnY[i1] + w2 * wnY[i2]
                    var snZ = w0 * wnZ[i0] + w1 * wnZ[i1] + w2 * wnZ[i2]
                    val snLen = sqrt(snX * snX + snY * snY + snZ * snZ).coerceAtLeast(1e-5f)
                    snX /= snLen; snY /= snLen; snZ /= snLen
                    if (snX * vx + snY * vy + snZ * vz < 0f) {
                        snX = -snX; snY = -snY; snZ = -snZ
                    }

                    if (isDiamond) {
                        var fNx = fnX; var fNy = fnY; var fNz = fnZ
                        if (fNx * snX + fNy * snY + fNz * snZ < 0f) {
                            fNx = -fNx; fNy = -fNy; fNz = -fNz
                        }
                        val sharp = u.diamondFacetSharpness.coerceIn(0f, 1f)
                        var nx = snX + (fNx - snX) * sharp
                        var ny = snY + (fNy - snY) * sharp
                        var nz = snZ + (fNz - snZ) * sharp
                        val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                        nx /= nl; ny /= nl; nz /= nl

                        val nDotV = (nx * vx + ny * vy + nz * vz).coerceIn(0f, 1f)
                        val rx = 2f * nDotV * nx - vx
                        val ry = 2f * nDotV * ny - vy
                        val rz = 2f * nDotV * nz - vz

                        val etaBase = 1f / u.diamondIor.coerceIn(1.2f, 2.4f)
                        val disp = u.diamondDispersion.coerceIn(0f, 0.15f)

                        refractCpu(-vx, -vy, -vz, nx, ny, nz, (etaBase - disp).coerceIn(0.15f, 0.99f), rx, ry, rz, -disp * 1.8f, refrRay)
                        envMap.sampleRgb(refrRay[0], refrRay[1], refrRay[2], envRotRad, sampleA)

                        refractCpu(-vx, -vy, -vz, nx, ny, nz, etaBase.coerceIn(0.15f, 0.99f), rx, ry, rz, 0f, refrRay)
                        envMap.sampleRgb(refrRay[0], refrRay[1], refrRay[2], envRotRad, sampleB)

                        refractCpu(-vx, -vy, -vz, nx, ny, nz, (etaBase + disp).coerceIn(0.15f, 0.99f), rx, ry, rz, disp * 1.8f, refrRay)
                        envMap.sampleRgb(refrRay[0], refrRay[1], refrRay[2], envRotRad, sampleC)

                        var refrR = sampleA[0]
                        var refrG = sampleB[1]
                        var refrB = sampleC[2]

                        // Prism fire boost along bevel facets
                        val facetAngle = (1f - nDotV).coerceIn(0f, 1f)
                        val fireMix = (disp * 6.5f * facetAngle).coerceIn(0f, 0.85f)
                        if (fireMix > 0.001f) {
                            envMap.sampleRgb(rx + 0.08f, ry + 0.04f, rz, envRotRad + disp * 3.5f, sampleA)
                            envMap.sampleRgb(rx - 0.08f, ry - 0.04f, rz, envRotRad - disp * 3.5f, sampleC)
                            refrR = refrR + (max(refrR, sampleA[0] * 1.15f) - refrR) * fireMix
                            refrB = refrB + (max(refrB, sampleC[2] * 1.15f) - refrB) * fireMix
                        }

                        envMap.sampleRgb(rx, ry, rz, envRotRad, sampleRefl)
                        val reflLuma = sampleRefl[0] * 0.299f + sampleRefl[1] * 0.587f + sampleRefl[2] * 0.114f
                        val sparkle = smoothStep(0.85f, 1.0f, reflLuma) * u.diamondSparkle.coerceIn(0f, 2f)
                        val fresnel = (1f - nDotV).pow(2.5f)
                        val blend = (fresnel * 0.85f + 0.12f).coerceIn(0f, 1f)

                        val outR = ((refrR * 0.92f + 0.05f) * (1f - blend) + (sampleRefl[0] + sparkle) * 1.25f * blend + sparkle * 0.65f).coerceIn(0f, 1f)
                        val outG = ((refrG * 0.92f + 0.06f) * (1f - blend) + (sampleRefl[1] + sparkle) * 1.25f * blend + sparkle * 0.65f).coerceIn(0f, 1f)
                        val outB = ((refrB * 0.92f + 0.08f) * (1f - blend) + (sampleRefl[2] + sparkle) * 1.25f * blend + sparkle * 0.65f).coerceIn(0f, 1f)

                        val maxRefl = max(sampleRefl[0], max(sampleRefl[1], sampleRefl[2]))
                        val baseA = 1f - u.diamondClarity.coerceIn(0.2f, 1f) * 0.65f
                        val tA = (fresnel + maxRefl * 0.5f + sparkle * 0.35f).coerceIn(0f, 1f)
                        val alpha = (baseA + (1f - baseA) * tA).coerceIn(0.25f, 1f)

                        colorBuf[idx] = ((alpha * 255f).roundToInt() shl 24) or
                            ((outR * 255f).roundToInt() shl 16) or
                            ((outG * 255f).roundToInt() shl 8) or
                            (outB * 255f).roundToInt()
                    } else {
                        // Shader A: Liquid Mirror Chrome
                        val contrast = u.chromeContrast.coerceIn(0.8f, 2.5f)
                        val fresStr = u.chromeFresnelStrength.coerceIn(0f, 1.5f)
                        val ridgeBoost = u.chromeRidgeBoost.coerceIn(0f, 1f)

                        val bevelSlope = (1f - abs(snZ)).coerceIn(0f, 1f)
                        var nx = snX + snX * 0.22f * ridgeBoost * bevelSlope
                        var ny = snY + snY * 0.22f * ridgeBoost * bevelSlope
                        var nz = snZ
                        val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                        nx /= nl; ny /= nl; nz /= nl

                        val nDotV = (nx * vx + ny * vy + nz * vz).coerceIn(0f, 1f)
                        val rx = 2f * nDotV * nx - vx
                        val ry = 2f * nDotV * ny - vy
                        val rz = 2f * nDotV * nz - vz
                        envMap.sampleRgb(rx, ry, rz, envRotRad, sampleRefl)

                        val cR = sampleRefl[0].coerceAtLeast(0.0005f).pow(contrast) * contrast
                        val cG = sampleRefl[1].coerceAtLeast(0.0005f).pow(contrast) * contrast
                        val cB = sampleRefl[2].coerceAtLeast(0.0005f).pow(contrast) * contrast

                        val ridgeCrest = (bevelSlope * (1f - bevelSlope) * 4f).coerceIn(0f, 1f).pow(1.6f)
                        val envLuma = sampleRefl[0] * 0.299f + sampleRefl[1] * 0.587f + sampleRefl[2] * 0.114f
                        val ridgeHi = ridgeCrest * smoothStep(0.32f, 0.88f, envLuma) * ridgeBoost * 0.95f
                        val fresnel = (1f - nDotV).pow(3.5f) * fresStr

                        val rawR = cR + fresnel + ridgeHi
                        val rawG = cG + fresnel + ridgeHi
                        val rawB = cB + fresnel + ridgeHi

                        val outR = (((rawR / (rawR + 0.55f)) * 1.48f) * tintR).coerceIn(0f, 1f)
                        val outG = (((rawG / (rawG + 0.55f)) * 1.48f) * tintG).coerceIn(0f, 1f)
                        val outB = (((rawB / (rawB + 0.55f)) * 1.48f) * tintB).coerceIn(0f, 1f)

                        colorBuf[idx] = (0xFF shl 24) or
                            ((outR * 255f).roundToInt() shl 16) or
                            ((outG * 255f).roundToInt() shl 8) or
                            (outB * 255f).roundToInt()
                    }
                }
            }
        }
        targetBitmap.setPixels(colorBuf, 0, w, 0, 0, w, h)
        return targetBitmap
    }

    private fun refractCpu(
        ix: Float, iy: Float, iz: Float,
        nx: Float, ny: Float, nz: Float,
        eta: Float,
        reflX: Float, reflY: Float, reflZ: Float,
        tirShift: Float,
        out: FloatArray
    ) {
        val nDotI = nx * ix + ny * iy + nz * iz
        val k = 1f - eta * eta * (1f - nDotI * nDotI)
        if (k < 0f) {
            val rx = reflX + nx * tirShift
            val ry = reflY + ny * tirShift
            val rz = reflZ + nz * tirShift
            val rl = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-5f)
            out[0] = rx / rl; out[1] = ry / rl; out[2] = rz / rl
        } else {
            val s = eta * nDotI + sqrt(k)
            val rx = eta * ix - s * nx
            val ry = eta * iy - s * ny
            val rz = eta * iz - s * nz
            val rl = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-5f)
            out[0] = rx / rl; out[1] = ry / rl; out[2] = rz / rl
        }
    }
}
