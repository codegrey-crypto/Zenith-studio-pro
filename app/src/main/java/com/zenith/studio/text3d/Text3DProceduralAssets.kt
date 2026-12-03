package com.zenith.studio.text3d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Baked offline PMREM-style Studio HDRI Environment Map.
 * Default [Text3DEnvPreset.STUDIO_SOFTBOX] is a ray-marched Three.js-style `RoomEnvironment`
 * light-box room with crisp rectangular softboxes and clean bounce walls (zero muddy gray).
 */
class ProceduralStudioEnvMap(
    val preset: Text3DEnvPreset,
    val width: Int,
    val height: Int,
    val sharpRgba: ByteArray,   // RGBA8888 (HDR tone-packed via gain 3.2x)
    val roughRgba: ByteArray    // Prefiltered low-frequency studio radiance map
) {
    fun sampleRgb(dirX: Float, dirY: Float, dirZ: Float, roughness: Float, outRgb: FloatArray) {
        val len = sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ).coerceAtLeast(1e-5f)
        val dx = dirX / len
        val dy = (dirY / len).coerceIn(-1f, 1f)
        val dz = dirZ / len

        val u = ((atan2(dx.toDouble(), dz.toDouble()) / (2.0 * PI)) + 0.5).toFloat()
        val v = (0.5 - (kotlin.math.asin(dy.toDouble()) / PI)).toFloat()
        val px = (((u % 1f) + 1f) % 1f * (width - 1)).toInt().coerceIn(0, width - 1)
        val py = (v.coerceIn(0f, 1f) * (height - 1)).toInt().coerceIn(0, height - 1)
        val idx = (py * width + px) * 4

        val t = roughness.coerceIn(0f, 1f)
        val invT = 1f - t
        val sr = (sharpRgba[idx].toInt() and 0xFF) / 255f
        val sg = (sharpRgba[idx + 1].toInt() and 0xFF) / 255f
        val sb = (sharpRgba[idx + 2].toInt() and 0xFF) / 255f
        val rr = (roughRgba[idx].toInt() and 0xFF) / 255f
        val rg = (roughRgba[idx + 1].toInt() and 0xFF) / 255f
        val rb = (roughRgba[idx + 2].toInt() and 0xFF) / 255f

        outRgb[0] = (sr * invT + rr * t) * 3.2f
        outRgb[1] = (sg * invT + rg * t) * 3.2f
        outRgb[2] = (sb * invT + rb * t) * 3.2f
    }
}

/**
 * Offline synthesized 256x256 spherical MatCap texture (zero-light, locked 60fps on low-end GPUs).
 */
class ProceduralMatCapMap(
    val preset: Text3DMatCapPreset,
    val size: Int,
    val rgbaBytes: ByteArray
) {
    fun sampleRgb(nx: Float, ny: Float, outRgb: FloatArray) {
        val u = (nx * 0.49f + 0.5f).coerceIn(0f, 1f)
        val v = (0.5f - ny * 0.49f).coerceIn(0f, 1f)
        val px = (u * (size - 1)).roundToInt().coerceIn(0, size - 1)
        val py = (v * (size - 1)).roundToInt().coerceIn(0, size - 1)
        val idx = (py * size + px) * 4
        outRgb[0] = (rgbaBytes[idx].toInt() and 0xFF) / 255f
        outRgb[1] = (rgbaBytes[idx + 1].toInt() and 0xFF) / 255f
        outRgb[2] = (rgbaBytes[idx + 2].toInt() and 0xFF) / 255f
    }
}

data class ProceduralSurfaceKey(
    val type: Text3DProceduralTexture,
    val contrastQ: Int = 10,
    val colorAArgb: Long = 0xFFE2E8F0L,
    val colorBArgb: Long = 0xFF1E293BL,
    val roughnessStrengthQ: Int = 10
)

class ProceduralSurfaceMap(
    val key: ProceduralSurfaceKey,
    val type: Text3DProceduralTexture,
    val size: Int,
    val rgbaBytes: ByteArray,
    val albedoRgbaBytes: ByteArray
)

/**
 * 100% Offline Procedural Asset Factory for 3D Text Studio.
 * Synthesizes:
 * 1. Ray-marched `RoomEnvironment` + City / Dawn / Forest / Chrome Ring / Cyber Neon studio HDRIs
 * 2. 6 Ultra-Fast `256×256` Studio MatCaps (`Chrome`, `Gold`, `Glossy Plastic`, `Frosted Glass`, `Iridescent`, `Clay`)
 * 3. 10 Procedural PBR normal/roughness/albedo surface patterns
 */
object Text3DProceduralAssets {

    private const val ENV_W = 256
    private const val ENV_H = 128
    private const val TEX_SIZE = 256
    private const val MAX_SURFACE_CACHE = 8

    private val envCache = HashMap<Text3DEnvPreset, ProceduralStudioEnvMap>()
    private val matCapCache = HashMap<Text3DMatCapPreset, ProceduralMatCapMap>()
    private val surfaceCache = LinkedHashMap<ProceduralSurfaceKey, ProceduralSurfaceMap>(12, 0.75f, true)

    @Synchronized
    fun getOrBakeEnvMap(preset: Text3DEnvPreset): ProceduralStudioEnvMap {
        return envCache.getOrPut(preset) { bakeStudioEnvMap(preset) }
    }

    @Synchronized
    fun getOrGenerateMatCap(preset: Text3DMatCapPreset): ProceduralMatCapMap {
        return matCapCache.getOrPut(preset) { synthesizeMatCap(preset) }
    }

    @Synchronized
    fun getOrGenerateSurfaceMap(
        type: Text3DProceduralTexture,
        contrast: Float = 1.0f,
        colorAArgb: Long = 0xFFE2E8F0L,
        colorBArgb: Long = 0xFF1E293BL,
        roughnessStrength: Float = 1.0f
    ): ProceduralSurfaceMap? {
        if (type == Text3DProceduralTexture.NONE) return null
        val key = ProceduralSurfaceKey(
            type = type,
            contrastQ = (contrast.coerceIn(0.2f, 3.0f) * 10f).roundToInt(),
            colorAArgb = colorAArgb,
            colorBArgb = colorBArgb,
            roughnessStrengthQ = (roughnessStrength.coerceIn(0f, 2.0f) * 10f).roundToInt()
        )
        surfaceCache[key]?.let { return it }
        val built = generateProceduralSurfaceMap(key, contrast, roughnessStrength)
        surfaceCache[key] = built
        if (surfaceCache.size > MAX_SURFACE_CACHE) {
            val eldest = surfaceCache.entries.firstOrNull()?.key
            if (eldest != null) surfaceCache.remove(eldest)
        }
        return built
    }

    @Synchronized
    fun disposeCaches() {
        envCache.clear()
        matCapCache.clear()
        surfaceCache.clear()
    }

    fun decodeCustomTextureSafely(context: Context, uri: Uri, maxDimPx: Int = 512): Bitmap {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: throw IllegalArgumentException("Could not open selected texture image.")

        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) {
            throw IllegalArgumentException("Selected file is not a valid image texture.")
        }

        var sample = 1
        while ((srcW / sample) > maxDimPx * 2 || (srcH / sample) > maxDimPx * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IllegalArgumentException("Failed to decode selected texture image.")

        if (decoded.width <= maxDimPx && decoded.height <= maxDimPx) {
            return decoded
        }
        val scale = min(maxDimPx.toFloat() / decoded.width, maxDimPx.toFloat() / decoded.height)
        val outW = (decoded.width * scale).roundToInt().coerceAtLeast(32)
        val outH = (decoded.height * scale).roundToInt().coerceAtLeast(32)
        val scaled = Bitmap.createScaledBitmap(decoded, outW, outH, true)
        if (scaled !== decoded && !decoded.isRecycled) decoded.recycle()
        return scaled
    }

    fun convertBumpBitmapToNormalRgba(bitmap: Bitmap): ByteArray {
        val w = bitmap.width.coerceAtLeast(2)
        val h = bitmap.height.coerceAtLeast(2)
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val heights = FloatArray(w * h) { i ->
            val c = pixels[i]
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            0.299f * r + 0.587f * g + 0.114f * b
        }
        return heightFieldToNormalRoughnessRgba(heights, w, h, strength = 2.6f, roughnessStrength = 1.0f)
    }

    // ---------------------------------------------------------------------------------------------
    // 1. Offline Ray-Marched RoomEnvironment + Crisp Studio HDRI Environments
    // ---------------------------------------------------------------------------------------------

    private data class VirtualLightPanel(
        val dirX: Float,
        val dirY: Float,
        val dirZ: Float,
        val radiusRad: Float,
        val sharpness: Float,
        val r: Float,
        val g: Float,
        val b: Float,
        val isStrip: Boolean = false
    )

    /**
     * Evaluates a physically modeled 3D Three.js `RoomEnvironment` light-box room:
     * Ray-intersects a virtual room `[-6..6] x [-3..6] x [-6..6]` with crisp rectangular emissive
     * overhead & side softbox panels and negative-fill studio walls for sharp metallic reflections.
     */
    private fun evaluateRoomEnvironmentRay(dx: Float, dy: Float, dz: Float, outRgb: FloatArray) {
        val tx = if (abs(dx) > 1e-5f) (if (dx > 0f) 6f else -6f) / dx else 1e6f
        val ty = if (abs(dy) > 1e-5f) (if (dy > 0f) 6f else -3.5f) / dy else 1e6f
        val tz = if (abs(dz) > 1e-5f) (if (dz > 0f) 6f else -6f) / dz else 1e6f
        val tHit = min(tx, min(ty, tz))
        val hx = dx * tHit
        val hy = dy * tHit
        val hz = dz * tHit

        // Neutral architectural studio walls with gentle gradient
        var rr = 0.24f + 0.16f * (dy * 0.5f + 0.5f)
        var gg = 0.26f + 0.17f * (dy * 0.5f + 0.5f)
        var bb = 0.30f + 0.20f * (dy * 0.5f + 0.5f)

        // Subtle dark floor horizon contrast band so chrome/metallic bevels pop cleanly
        if (dy < -0.04f && dy > -0.35f) {
            val band = 1f - abs(dy + 0.18f) / 0.18f
            val dark = (1f - 0.55f * band.coerceIn(0f, 1f))
            rr *= dark; gg *= dark; bb *= dark
        }

        // Ceiling primary overhead softbox (bright crisp white)
        if (ty <= tx && ty <= tz && dy > 0f) {
            if (abs(hx) < 3.4f && abs(hz) < 3.2f) {
                val edge = min((3.4f - abs(hx)) * 2.5f, (3.2f - abs(hz)) * 2.5f).coerceIn(0f, 1f)
                rr += 2.75f * edge; gg += 2.80f * edge; bb += 2.95f * edge
            }
        }
        // Left warm studio softbox panel
        if (tx <= ty && tx <= tz && dx < 0f) {
            if (hy > -0.2f && hy < 4.5f && abs(hz - 0.8f) < 3.1f) {
                val edge = min((3.1f - abs(hz - 0.8f)) * 2f, min((hy + 0.2f) * 2f, (4.5f - hy) * 2f)).coerceIn(0f, 1f)
                rr += 2.65f * edge; gg += 2.48f * edge; bb += 2.25f * edge
            }
        }
        // Right cool rim strip softbox panel
        if (tx <= ty && tx <= tz && dx > 0f) {
            if (hy > -1.0f && hy < 4.2f && abs(hz + 0.5f) < 2.2f) {
                val edge = min((2.2f - abs(hz + 0.5f)) * 2.5f, min((hy + 1.0f) * 2f, (4.2f - hy) * 2f)).coerceIn(0f, 1f)
                rr += 2.05f * edge; gg += 2.38f * edge; bb += 2.85f * edge
            }
        }
        // Front camera-side fill panel (keeps front face bright & metallic rather than black!)
        if (tz <= tx && tz <= ty && dz > 0f) {
            if (hy > 0.2f && hy < 4.4f && abs(hx) < 3.6f) {
                val edge = min((3.6f - abs(hx)) * 1.8f, min((hy - 0.2f) * 2f, (4.4f - hy) * 2f)).coerceIn(0f, 1f)
                rr += 2.35f * edge; gg += 2.42f * edge; bb += 2.55f * edge
            }
        }
        // Back wall accent bounce strip
        if (tz <= tx && tz <= ty && dz < 0f) {
            if (hy > 0.8f && hy < 3.6f && abs(hx) < 3.0f) {
                rr += 1.45f; gg += 1.50f; bb += 1.65f
            }
        }

        outRgb[0] = rr
        outRgb[1] = gg
        outRgb[2] = bb
    }

    private fun bakeStudioEnvMap(preset: Text3DEnvPreset): ProceduralStudioEnvMap {
        val panels = buildLightRig(preset)
        val sharpFloat = FloatArray(ENV_W * ENV_H * 3)
        val roomTmp = FloatArray(3)

        for (y in 0 until ENV_H) {
            val v = (y + 0.5f) / ENV_H
            val theta = (0.5f - v) * PI.toFloat()
            val cosT = cos(theta)
            val sinT = sin(theta)

            for (x in 0 until ENV_W) {
                val u = (x + 0.5f) / ENV_W
                val phi = (u - 0.5f) * (2f * PI.toFloat())
                val dx = sin(phi) * cosT
                val dy = sinT
                val dz = cos(phi) * cosT

                var rr: Float
                var gg: Float
                var bb: Float
                when (preset) {
                    Text3DEnvPreset.STUDIO_SOFTBOX -> {
                        evaluateRoomEnvironmentRay(dx, dy, dz, roomTmp)
                        rr = roomTmp[0]; gg = roomTmp[1]; bb = roomTmp[2]
                    }
                    Text3DEnvPreset.CITY -> {
                        val skyT = dy.coerceIn(0f, 1f)
                        val horizon = (1f - abs(dy)).pow(4f)
                        if (dy >= 0f) {
                            rr = 0.25f + 0.35f * horizon + 0.15f * skyT
                            gg = 0.36f + 0.42f * horizon + 0.28f * skyT
                            bb = 0.58f + 0.48f * horizon + 0.45f * skyT
                        } else {
                            // Urban ground + skyline window reflections
                            val cityGrid = (sin(phi * 14f) * sin(dy * 22f) * 0.5f + 0.5f).pow(3f)
                            rr = 0.10f + 0.35f * horizon + 0.45f * cityGrid
                            gg = 0.12f + 0.36f * horizon + 0.40f * cityGrid
                            bb = 0.18f + 0.42f * horizon + 0.32f * cityGrid
                        }
                    }
                    Text3DEnvPreset.DAWN -> {
                        val t = (dy * 0.5f + 0.5f).coerceIn(0f, 1f)
                        val horizon = (1f - abs(dy)).pow(3.2f)
                        rr = 0.22f + 0.85f * horizon + 0.12f * t
                        gg = 0.12f + 0.42f * horizon + 0.16f * t
                        bb = 0.18f + 0.28f * horizon + 0.42f * t
                    }
                    Text3DEnvPreset.FOREST -> {
                        val skyT = dy.coerceIn(0f, 1f)
                        val canopy = (sin(phi * 9f + dy * 5f) * 0.5f + 0.5f)
                        if (dy >= 0f) {
                            rr = 0.24f + 0.28f * skyT + 0.18f * canopy
                            gg = 0.42f + 0.42f * skyT + 0.26f * canopy
                            bb = 0.34f + 0.48f * skyT
                        } else {
                            rr = 0.10f + 0.08f * canopy
                            gg = 0.22f + 0.14f * canopy
                            bb = 0.10f
                        }
                    }
                    Text3DEnvPreset.CHROME_RING -> {
                        val horizon = (1f - abs(dy)).pow(5f)
                        rr = 0.05f + 0.16f * horizon
                        gg = 0.06f + 0.20f * horizon
                        bb = 0.10f + 0.26f * horizon
                        val ringWave = sin(phi * 3f + dy * 4f) * 0.5f + 0.5f
                        if (abs(dy) < 0.18f) {
                            val strip = (1f - abs(dy) / 0.18f).pow(2f) * ringWave
                            rr += strip * 1.65f; gg += strip * 1.80f; bb += strip * 2.05f
                        }
                    }
                    Text3DEnvPreset.CYBER_NEON -> {
                        val t = (dy * 0.5f + 0.5f).coerceIn(0f, 1f)
                        rr = 0.06f + 0.12f * (1f - t)
                        gg = 0.05f + 0.08f * t
                        bb = 0.13f + 0.22f * t
                    }
                }

                for (p in panels) {
                    val dot = (dx * p.dirX + dy * p.dirY + dz * p.dirZ).coerceIn(-1f, 1f)
                    val angle = kotlin.math.acos(dot)
                    val weight = if (p.isStrip) {
                        val band = (1f - abs(dy - p.dirY) / p.radiusRad).coerceIn(0f, 1f)
                        val az = (1f - abs(angle) / (p.radiusRad * 2.4f)).coerceIn(0f, 1f)
                        (band * az).pow(p.sharpness)
                    } else {
                        ((1f - angle / p.radiusRad).coerceIn(0f, 1f)).pow(p.sharpness)
                    }
                    if (weight > 1e-4f) {
                        rr += p.r * weight
                        gg += p.g * weight
                        bb += p.b * weight
                    }
                }

                val off = (y * ENV_W + x) * 3
                sharpFloat[off] = rr
                sharpFloat[off + 1] = gg
                sharpFloat[off + 2] = bb
            }
        }

        val roughFloat = boxBlurEquirectRgb(sharpFloat, ENV_W, ENV_H, radius = 7, passes = 2)
        return ProceduralStudioEnvMap(
            preset = preset,
            width = ENV_W,
            height = ENV_H,
            sharpRgba = packHdrFloatToRgbaBytes(sharpFloat, ENV_W * ENV_H),
            roughRgba = packHdrFloatToRgbaBytes(roughFloat, ENV_W * ENV_H)
        )
    }

    private fun buildLightRig(preset: Text3DEnvPreset): List<VirtualLightPanel> {
        fun normPanel(x: Float, y: Float, z: Float, rad: Float, sharp: Float, r: Float, g: Float, b: Float, strip: Boolean = false): VirtualLightPanel {
            val l = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-5f)
            return VirtualLightPanel(x / l, y / l, z / l, rad, sharp, r, g, b, strip)
        }
        return when (preset) {
            Text3DEnvPreset.STUDIO_SOFTBOX -> emptyList() // RoomEnvironment already ray-marched directly
            Text3DEnvPreset.CITY -> listOf(
                normPanel(-0.45f, 0.78f, 0.45f, 0.48f, 1.7f, 2.85f, 2.88f, 2.95f),
                normPanel(0.75f, 0.18f, 0.55f, 0.42f, 2.0f, 1.95f, 2.15f, 2.55f, strip = true),
                normPanel(-0.72f, 0.12f, 0.62f, 0.38f, 2.2f, 2.40f, 2.00f, 1.55f, strip = true)
            )
            Text3DEnvPreset.DAWN -> listOf(
                normPanel(-0.72f, 0.34f, 0.58f, 0.52f, 1.6f, 3.05f, 1.85f, 0.95f),
                normPanel(0.75f, 0.62f, 0.25f, 0.60f, 1.9f, 2.05f, 1.15f, 1.75f),
                normPanel(0.0f, -0.50f, 0.85f, 0.58f, 2.0f, 1.55f, 1.05f, 0.72f)
            )
            Text3DEnvPreset.FOREST -> listOf(
                normPanel(-0.32f, 0.86f, 0.42f, 0.58f, 1.5f, 2.95f, 2.88f, 2.45f),
                normPanel(0.68f, 0.48f, 0.54f, 0.65f, 1.8f, 1.55f, 2.15f, 1.65f),
                normPanel(0.0f, -0.60f, 0.78f, 0.65f, 2.0f, 0.75f, 1.10f, 0.70f)
            )
            Text3DEnvPreset.CHROME_RING -> listOf(
                normPanel(0.0f, 0.85f, 0.52f, 0.40f, 1.4f, 3.1f, 3.1f, 3.1f, strip = true),
                normPanel(-0.85f, 0.15f, 0.45f, 0.36f, 1.6f, 2.45f, 2.70f, 3.0f),
                normPanel(0.85f, -0.10f, 0.45f, 0.36f, 1.6f, 2.95f, 2.65f, 2.40f),
                normPanel(0.0f, -0.75f, 0.65f, 0.45f, 1.8f, 1.85f, 2.05f, 2.35f, strip = true)
            )
            Text3DEnvPreset.CYBER_NEON -> listOf(
                normPanel(-0.78f, 0.35f, 0.52f, 0.46f, 1.5f, 0.35f, 2.85f, 3.10f, strip = true),
                normPanel(0.78f, 0.28f, 0.55f, 0.46f, 1.5f, 3.10f, 0.35f, 2.55f, strip = true),
                normPanel(0.0f, 0.92f, 0.35f, 0.48f, 1.8f, 1.65f, 2.95f, 0.65f),
                normPanel(0.0f, -0.82f, 0.55f, 0.52f, 2.0f, 1.15f, 0.48f, 2.65f)
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Ultra-Fast Offline 256x256 MatCap Sphere Synthesizer (Zero-Light 60fps Engine)
    // ---------------------------------------------------------------------------------------------

    private fun synthesizeMatCap(preset: Text3DMatCapPreset): ProceduralMatCapMap {
        val s = TEX_SIZE
        val out = ByteArray(s * s * 4)
        val roomEnv = FloatArray(3)

        for (py in 0 until s) {
            val ny = 1f - ((py + 0.5f) / s) * 2f
            for (px in 0 until s) {
                val nx = ((px + 0.5f) / s) * 2f - 1f
                val r2 = nx * nx + ny * ny
                val clampedNx: Float
                val clampedNy: Float
                val nz: Float
                if (r2 >= 0.995f) {
                    val l = sqrt(r2).coerceAtLeast(1e-5f)
                    clampedNx = nx / l * 0.995f
                    clampedNy = ny / l * 0.995f
                    nz = 0.09f
                } else {
                    clampedNx = nx
                    clampedNy = ny
                    nz = sqrt((1f - r2).coerceAtLeast(0.0001f))
                }

                // Reflection vector R for V = (0, 0, 1)
                val rx = 2f * nz * clampedNx
                val ry = 2f * nz * clampedNy
                val rz = 2f * nz * nz - 1f
                val fresnel = (1f - nz).pow(3.2f)
                val keySpec = max(0f, clampedNx * -0.38f + clampedNy * 0.58f + nz * 0.72f)
                val fillDiff = max(0f, clampedNx * 0.50f + clampedNy * 0.25f + nz * 0.82f)

                var r: Float; var g: Float; var b: Float
                when (preset) {
                    Text3DMatCapPreset.CHROME -> {
                        evaluateRoomEnvironmentRay(rx, ry, rz, roomEnv)
                        val boost = 0.88f + 0.42f * fresnel
                        r = roomEnv[0] * boost + keySpec.pow(42f) * 1.6f
                        g = roomEnv[1] * boost + keySpec.pow(42f) * 1.65f
                        b = roomEnv[2] * boost + keySpec.pow(42f) * 1.75f
                    }
                    Text3DMatCapPreset.GOLD -> {
                        evaluateRoomEnvironmentRay(rx, ry, rz, roomEnv)
                        val spec = keySpec.pow(28f) * 1.45f
                        r = roomEnv[0] * 1.18f + spec * 1.15f
                        g = roomEnv[1] * 0.84f + spec * 0.88f
                        b = roomEnv[2] * 0.24f + spec * 0.35f
                    }
                    Text3DMatCapPreset.GLOSSY_PLASTIC -> {
                        evaluateRoomEnvironmentRay(rx, ry, rz, roomEnv)
                        val diff = 0.35f + 0.65f * keySpec + 0.25f * fillDiff
                        val coat = keySpec.pow(48f) * 2.1f + (0.06f + 0.75f * fresnel) * (roomEnv[0] + roomEnv[1] + roomEnv[2]) * 0.28f
                        r = diff * 0.88f + coat
                        g = diff * 0.90f + coat
                        b = diff * 0.94f + coat
                    }
                    Text3DMatCapPreset.FROSTED_GLASS -> {
                        evaluateRoomEnvironmentRay(rx, ry, rz, roomEnv)
                        val rim = (0.18f + 0.82f * fresnel)
                        val sheen = keySpec.pow(14f) * 1.15f
                        r = (0.28f + roomEnv[0] * 0.45f) * rim + sheen + 0.14f
                        g = (0.36f + roomEnv[1] * 0.52f) * rim + sheen + 0.22f
                        b = (0.46f + roomEnv[2] * 0.60f) * rim + sheen + 0.30f
                    }
                    Text3DMatCapPreset.IRIDESCENT -> {
                        evaluateRoomEnvironmentRay(rx, ry, rz, roomEnv)
                        val phase = (1f - nz) * 5.6f + clampedNx * 1.3f + clampedNy * 0.9f
                        val irR = 0.52f + 0.48f * cos(phase)
                        val irG = 0.52f + 0.48f * cos(phase + 2.094f)
                        val irB = 0.52f + 0.48f * cos(phase + 4.188f)
                        val envLum = (roomEnv[0] + roomEnv[1] + roomEnv[2]) * 0.38f + 0.35f
                        val spec = keySpec.pow(36f) * 1.5f
                        r = irR * envLum + spec
                        g = irG * envLum + spec
                        b = irB * envLum + spec
                    }
                    Text3DMatCapPreset.CLAY -> {
                        val key = max(0f, clampedNx * -0.45f + clampedNy * 0.62f + nz * 0.64f)
                        val bounce = max(0f, clampedNx * 0.40f - clampedNy * 0.55f + nz * 0.50f)
                        val rim = fresnel * 0.24f
                        r = 0.22f + key * 0.86f + bounce * 0.16f + rim * 0.70f
                        g = 0.20f + key * 0.80f + bounce * 0.18f + rim * 0.72f
                        b = 0.18f + key * 0.74f + bounce * 0.22f + rim * 0.78f
                    }
                }

                // ACES filmic tone map with exposure 1.1 + sRGB gamma
                val off = (py * s + px) * 4
                out[off] = (acesExposureGamma(r * 1.1f) * 255f).roundToInt().coerceIn(0, 255).toByte()
                out[off + 1] = (acesExposureGamma(g * 1.1f) * 255f).roundToInt().coerceIn(0, 255).toByte()
                out[off + 2] = (acesExposureGamma(b * 1.1f) * 255f).roundToInt().coerceIn(0, 255).toByte()
                out[off + 3] = 255.toByte()
            }
        }
        return ProceduralMatCapMap(preset, s, out)
    }

    private fun acesExposureGamma(x: Float): Float {
        val v = x.coerceAtLeast(0f)
        val mapped = ((v * (2.51f * v + 0.03f)) / (v * (2.43f * v + 0.59f) + 0.14f)).coerceIn(0f, 1f)
        return mapped.pow(1f / 2.2f)
    }

    private fun boxBlurEquirectRgb(src: FloatArray, w: Int, h: Int, radius: Int, passes: Int): FloatArray {
        var cur = src.copyOf()
        val tmp = FloatArray(src.size)
        val norm = 1f / (radius * 2 + 1)
        repeat(passes) {
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    var sr = 0f; var sg = 0f; var sb = 0f
                    for (k in -radius..radius) {
                        val sx = (x + k + w) % w
                        val off = (row + sx) * 3
                        sr += cur[off]; sg += cur[off + 1]; sb += cur[off + 2]
                    }
                    val dst = (row + x) * 3
                    tmp[dst] = sr * norm; tmp[dst + 1] = sg * norm; tmp[dst + 2] = sb * norm
                }
            }
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var sr = 0f; var sg = 0f; var sb = 0f
                    for (k in -radius..radius) {
                        val sy = (y + k).coerceIn(0, h - 1)
                        val off = (sy * w + x) * 3
                        sr += tmp[off]; sg += tmp[off + 1]; sb += tmp[off + 2]
                    }
                    val dst = (y * w + x) * 3
                    cur[dst] = sr * norm; cur[dst + 1] = sg * norm; cur[dst + 2] = sb * norm
                }
            }
        }
        return cur
    }

    private fun packHdrFloatToRgbaBytes(rgb: FloatArray, pixelCount: Int): ByteArray {
        val out = ByteArray(pixelCount * 4)
        for (i in 0 until pixelCount) {
            val s = i * 3
            val d = i * 4
            out[d] = ((rgb[s] / 3.2f).coerceIn(0f, 1f) * 255f).roundToInt().toByte()
            out[d + 1] = ((rgb[s + 1] / 3.2f).coerceIn(0f, 1f) * 255f).roundToInt().toByte()
            out[d + 2] = ((rgb[s + 2] / 3.2f).coerceIn(0f, 1f) * 255f).roundToInt().toByte()
            out[d + 3] = 255.toByte()
        }
        return out
    }

    // ---------------------------------------------------------------------------------------------
    // 3. 10 Offline 256x256 Procedural PBR Textures (Normal + Roughness + Dual-Color Albedo)
    // ---------------------------------------------------------------------------------------------

    private fun generateProceduralSurfaceMap(
        key: ProceduralSurfaceKey,
        contrast: Float,
        roughnessStrength: Float
    ): ProceduralSurfaceMap {
        val s = TEX_SIZE
        val heights = FloatArray(s * s)
        val cScale = contrast.coerceIn(0.2f, 3.0f)

        for (y in 0 until s) {
            val v = y.toFloat() / s
            for (x in 0 until s) {
                val u = x.toFloat() / s
                val rawH = when (key.type) {
                    Text3DProceduralTexture.BRUSHED_METAL -> {
                        val streak = valueNoise2D(u * 6f, v * 120f)
                        val micro = valueNoise2D(u * 18f, v * 210f)
                        0.68f * streak + 0.32f * micro
                    }
                    Text3DProceduralTexture.HAMMERED -> {
                        val gx = u * 10f
                        val gy = v * 10f
                        val ix = floor(gx).toInt()
                        val iy = floor(gy).toInt()
                        var minDist = 10f
                        for (dy in -1..1) {
                            for (dx in -1..1) {
                                val cx = (ix + dx + 10) % 10
                                val cy = (iy + dy + 10) % 10
                                val jx = hash2D(cx, cy, 11) * 0.72f + 0.14f
                                val jy = hash2D(cx, cy, 37) * 0.72f + 0.14f
                                val d = sqrt((gx - (ix + dx + jx)).pow(2) + (gy - (iy + dy + jy)).pow(2))
                                if (d < minDist) minDist = d
                            }
                        }
                        (1f - (minDist * 1.15f).coerceIn(0f, 1f)).pow(1.4f)
                    }
                    Text3DProceduralTexture.CARBON_FIBER -> {
                        val cellX = ((u * 24f) % 2f)
                        val cellY = ((v * 24f) % 2f)
                        val parity = ((floor(u * 24f).toInt() + floor(v * 24f).toInt()) and 1) == 0
                        val weave = if (parity) {
                            sin(cellX * PI.toFloat()) * 0.75f + 0.25f * sin(cellY * PI.toFloat())
                        } else {
                            sin(cellY * PI.toFloat()) * 0.75f + 0.25f * sin(cellX * PI.toFloat())
                        }
                        weave.coerceIn(0f, 1f)
                    }
                    Text3DProceduralTexture.MARBLE -> {
                        val warp = fbm2D(u * 5f, v * 5f) * 3.4f
                        val veins = sin((u * 4.5f + v * 2.2f + warp) * PI.toFloat()) * 0.5f + 0.5f
                        veins.pow(0.65f)
                    }
                    Text3DProceduralTexture.WOOD -> {
                        val turb = fbm2D(u * 6f, v * 2.5f) * 1.8f
                        val rings = sin(((u - 0.5f) * 16f + turb) * PI.toFloat()) * 0.5f + 0.5f
                        val fineGrain = valueNoise2D(u * 48f, v * 6f) * 0.22f
                        (rings * 0.78f + fineGrain).coerceIn(0f, 1f)
                    }
                    Text3DProceduralTexture.LIQUID_NOISE -> {
                        val w1 = fbm2D(u * 4.5f, v * 4.5f)
                        val w2 = fbm2D(u * 4.5f + w1 * 1.6f, v * 4.5f - w1 * 1.4f)
                        val ridge = 1f - abs(w2 * 2f - 1f)
                        ridge.pow(1.35f)
                    }
                    Text3DProceduralTexture.STRIPES -> {
                        val band = sin((u * 12f + v * 4f) * 2f * PI.toFloat()) * 0.5f + 0.5f
                        ((band - 0.5f) * 2.8f + 0.5f).coerceIn(0f, 1f)
                    }
                    Text3DProceduralTexture.DOTS -> {
                        val fx = ((u * 12f) % 1f) - 0.5f
                        val fy = ((v * 12f) % 1f) - 0.5f
                        val d = sqrt(fx * fx + fy * fy)
                        (1f - ((d - 0.16f) / 0.18f).coerceIn(0f, 1f))
                    }
                    Text3DProceduralTexture.GRID -> {
                        val fx = abs(((u * 10f) % 1f) - 0.5f)
                        val fy = abs(((v * 10f) % 1f) - 0.5f)
                        val lineX = if (fx > 0.44f) 1f else 0f
                        val lineY = if (fy > 0.44f) 1f else 0f
                        1f - max(lineX, lineY) * 0.85f
                    }
                    Text3DProceduralTexture.MICRO_NOISE -> {
                        val n1 = valueNoise2D(u * 52f, v * 52f)
                        val n2 = valueNoise2D(u * 116f, v * 116f)
                        0.6f * n1 + 0.4f * n2
                    }
                    Text3DProceduralTexture.NONE -> 0.5f
                }
                heights[y * s + x] = ((rawH - 0.5f) * cScale + 0.5f).coerceIn(0f, 1f)
            }
        }

        val bumpGain = when (key.type) {
            Text3DProceduralTexture.BRUSHED_METAL -> 1.9f
            Text3DProceduralTexture.HAMMERED -> 3.4f
            Text3DProceduralTexture.CARBON_FIBER -> 3.1f
            Text3DProceduralTexture.MARBLE -> 1.8f
            Text3DProceduralTexture.WOOD -> 2.3f
            Text3DProceduralTexture.LIQUID_NOISE -> 3.2f
            Text3DProceduralTexture.STRIPES -> 2.5f
            Text3DProceduralTexture.DOTS -> 3.0f
            Text3DProceduralTexture.GRID -> 2.8f
            Text3DProceduralTexture.MICRO_NOISE -> 1.7f
            Text3DProceduralTexture.NONE -> 0f
        }
        val normalRgba = heightFieldToNormalRoughnessRgba(heights, s, s, strength = bumpGain, roughnessStrength = roughnessStrength)
        val albedoRgba = heightFieldToDualColorAlbedoRgba(heights, s, s, key.colorAArgb, key.colorBArgb)
        return ProceduralSurfaceMap(
            key = key,
            type = key.type,
            size = s,
            rgbaBytes = normalRgba,
            albedoRgbaBytes = albedoRgba
        )
    }

    private fun heightFieldToNormalRoughnessRgba(
        heights: FloatArray,
        w: Int,
        h: Int,
        strength: Float,
        roughnessStrength: Float
    ): ByteArray {
        val out = ByteArray(w * h * 4)
        val rGain = roughnessStrength.coerceIn(0f, 2.0f)
        for (y in 0 until h) {
            val ym = (y - 1 + h) % h
            val yp = (y + 1) % h
            for (x in 0 until w) {
                val xm = (x - 1 + w) % w
                val xp = (x + 1) % w
                val hL = heights[y * w + xm]
                val hR = heights[y * w + xp]
                val hD = heights[ym * w + x]
                val hU = heights[yp * w + x]
                val hC = heights[y * w + x]

                val dx = (hL - hR) * strength
                val dy = (hD - hU) * strength
                val dz = 1.0f
                val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)

                val off = (y * w + x) * 4
                out[off] = (((dx / len) * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255).toByte()
                out[off + 1] = (((dy / len) * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255).toByte()
                out[off + 2] = (((dz / len) * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255).toByte()
                val roughMod = (0.66f + ((1f - hC) - 0.5f) * 0.45f * rGain).coerceIn(0.18f, 1.0f)
                out[off + 3] = (roughMod * 255f).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    private fun heightFieldToDualColorAlbedoRgba(
        heights: FloatArray,
        w: Int,
        h: Int,
        colorAArgb: Long,
        colorBArgb: Long
    ): ByteArray {
        val aR = ((colorAArgb ushr 16) and 0xFFL).toFloat()
        val aG = ((colorAArgb ushr 8) and 0xFFL).toFloat()
        val aB = (colorAArgb and 0xFFL).toFloat()
        val bR = ((colorBArgb ushr 16) and 0xFFL).toFloat()
        val bG = ((colorBArgb ushr 8) and 0xFFL).toFloat()
        val bB = (colorBArgb and 0xFFL).toFloat()

        val out = ByteArray(w * h * 4)
        for (i in 0 until w * h) {
            val t = heights[i].coerceIn(0f, 1f)
            val off = i * 4
            out[off] = (bR + (aR - bR) * t).roundToInt().coerceIn(0, 255).toByte()
            out[off + 1] = (bG + (aG - bG) * t).roundToInt().coerceIn(0, 255).toByte()
            out[off + 2] = (bB + (aB - bB) * t).roundToInt().coerceIn(0, 255).toByte()
            out[off + 3] = 255.toByte()
        }
        return out
    }

    private fun fbm2D(x: Float, y: Float): Float {
        var sum = 0f
        var amp = 0.55f
        var freq = 1f
        for (oct in 0 until 4) {
            sum += valueNoise2D(x * freq, y * freq) * amp
            freq *= 2.02f
            amp *= 0.48f
        }
        return sum.coerceIn(0f, 1f)
    }

    private fun valueNoise2D(x: Float, y: Float): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val sx = fx * fx * (3f - 2f * fx)
        val sy = fy * fy * (3f - 2f * fy)

        val n00 = hash2D(ix, iy, 17)
        val n10 = hash2D(ix + 1, iy, 17)
        val n01 = hash2D(ix, iy + 1, 17)
        val n11 = hash2D(ix + 1, iy + 1, 17)

        val nx0 = n00 + (n10 - n00) * sx
        val nx1 = n01 + (n11 - n01) * sx
        return nx0 + (nx1 - nx0) * sy
    }

    private fun hash2D(x: Int, y: Int, seed: Int): Float {
        var n = x * 374761393 + y * 668265263 + seed * 1442695041
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0x7FFFFFFF).toFloat() / 2147483647f
    }
}
