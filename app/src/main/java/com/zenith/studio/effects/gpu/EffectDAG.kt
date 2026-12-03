package com.zenith.studio.effects.gpu

import android.graphics.Bitmap
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.effects.memory.PooledBitmapHandle
import com.zenith.studio.effects.memory.TexturePool
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Effect classification driving automatic GPU/CPU Shader Fusion:
 * - [POINT_WISE]: depends only on the current pixel `(x, y)` color — consecutive ops fuse into 1 pass.
 * - [COORDINATE_WARP]: remaps UV coordinates (Wave, Pinch, Twirl, Ripple) — breaks point-wise fusion.
 * - [NEIGHBORHOOD_GATHER]: samples neighbor pixels (Blur, Glow, Halftone, Kuwahara) — breaks fusion.
 */
enum class EffectKind {
    POINT_WISE,
    COORDINATE_WARP,
    NEIGHBORHOOD_GATHER
}

/**
 * Compiled execution stage emitted by [EffectDAG.compileStack].
 */
sealed interface CompiledStage {
    val stageId: String

    data class FusedPointWiseStage(
        val effects: List<FxEffectInstance>
    ) : CompiledStage {
        override val stageId: String = "fused_pw_${effects.joinToString("_") { it.typeId }}"
    }

    data class BlurStage(
        val effect: FxEffectInstance,
        val useDualKawase: Boolean
    ) : CompiledStage {
        override val stageId: String = "blur_${effect.typeId}_${if (useDualKawase) "dk" else "gauss"}"
    }

    data class BloomStage(
        val effect: FxEffectInstance
    ) : CompiledStage {
        override val stageId: String = "bloom_${effect.typeId}"
    }

    data class SpatialEffectStage(
        val effect: FxEffectInstance
    ) : CompiledStage {
        override val stageId: String = "spatial_${effect.typeId}"
    }
}

/**
 * Content-addressed intra-stack DAG prefix key:
 * `Hash(UpstreamKey, EffectID, QuantizedParams, ViewportFootprint)`.
 */
data class DagNodeKey(
    val upstreamHash: Long,
    val stageId: String,
    val quantizedParamsHash: Long,
    val viewportFootprintHash: Long
)

data class DagCacheStats(
    val entries: Int,
    val hits: Long,
    val misses: Long
)

/**
 * Effect Stack Compiler & Content-Hashed Intra-Stack Prefix DAG Cache.
 *
 * 1. **Point-Wise Shader Fusion**: scans enabled [FxEffectInstance] entries and merges every contiguous
 *    run of [EffectKind.POINT_WISE] effects into ONE [CompiledStage.FusedPointWiseStage], executing
 *    with temporary unpremultiply -> color math -> Interleaved Gradient Noise dither -> re-premultiply.
 * 2. **Algorithmic Blur Routing**: selects Linear-Sampled Separable Gaussian for `r <= 12 px` and
 *    Dual Kawase Pyramid for `r > 12 px`; routes Glow/Bloom to Jimenez Karis Bloom.
 * 3. **Content-Hashed Prefix Cache**: caches intermediate stage outputs in evictable [PooledBitmapHandle]
 *    entries so scrubbing Effect #5 reuses the cached output of Effects #1–#4 in `O(1)`!
 */
object EffectDAG {

    private const val MAX_PREFIX_ENTRIES = 24
    private const val SMALL_BLUR_THRESHOLD_PX = 12f

    private val pointWiseIds = setOf(
        "brightness_contrast",
        "exposure",
        "hue_saturation",
        "hsl",
        "vibrance",
        "levels",
        "invert",
        "sepia",
        "grayscale",
        "tint",
        "color_balance",
        "posterize",
        "threshold",
        "vignette",
        "film_grain",
        "duotone",
        "color_grade"
    )

    private val coordinateWarpIds = setOf(
        "pinch",
        "bulge_warp",
        "spherize",
        "twirl",
        "swirl",
        "ripple",
        "distort_ripple",
        "wave",
        "distort_wave",
        "distort_zigzag",
        "ocean_ripple",
        "polar_coordinates",
        "kaleidoscope",
        "perspective_warp",
        "mesh_warp",
        "liquify"
    )

    private val prefixCache = object : LinkedHashMap<DagNodeKey, PooledBitmapHandle>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<DagNodeKey, PooledBitmapHandle>?): Boolean {
            if (size > MAX_PREFIX_ENTRIES) {
                eldest?.value?.release()
                return true
            }
            return false
        }
    }

    private var cacheHits: Long = 0L
    private var cacheMisses: Long = 0L

    fun classifyEffect(typeId: String): EffectKind {
        val id = typeId.lowercase()
        return when {
            id in pointWiseIds -> EffectKind.POINT_WISE
            id in coordinateWarpIds -> EffectKind.COORDINATE_WARP
            else -> EffectKind.NEIGHBORHOOD_GATHER
        }
    }

    /**
     * Compiles a layer's [effects] into an optimized sequence of [CompiledStage] nodes by fusing
     * consecutive [EffectKind.POINT_WISE] effects into single passes.
     */
    fun compileStack(effects: List<FxEffectInstance>): List<CompiledStage> {
        val enabled = effects.filter { it.enabled && it.intensity > 0.001f }
        if (enabled.isEmpty()) return emptyList()

        val stages = ArrayList<CompiledStage>(enabled.size)
        val pendingPointWise = ArrayList<FxEffectInstance>()

        fun flushPointWise() {
            if (pendingPointWise.isNotEmpty()) {
                stages.add(CompiledStage.FusedPointWiseStage(pendingPointWise.toList()))
                pendingPointWise.clear()
            }
        }

        for (fx in enabled) {
            when (classifyEffect(fx.typeId)) {
                EffectKind.POINT_WISE -> pendingPointWise.add(fx)
                EffectKind.COORDINATE_WARP, EffectKind.NEIGHBORHOOD_GATHER -> {
                    flushPointWise()
                    val id = fx.typeId.lowercase()
                    when {
                        id == "gaussian_blur" || id == "box_blur" || id == "lens_blur" || id == "blur" -> {
                            val radiusPx = fx.getParam("radius", fx.intensity * 36f)
                            stages.add(
                                CompiledStage.BlurStage(
                                    effect = fx,
                                    useDualKawase = radiusPx > SMALL_BLUR_THRESHOLD_PX
                                )
                            )
                        }
                        id == "bloom" || id == "ibis_bloom" || id == "glow" || id == "outer_glow" -> {
                            stages.add(CompiledStage.BloomStage(fx))
                        }
                        else -> stages.add(CompiledStage.SpatialEffectStage(fx))
                    }
                }
            }
        }
        flushPointWise()
        return stages
    }

    /**
     * Computes deterministic quantized parameter hash for a [CompiledStage] to prevent float noise
     * from thrashing the prefix cache.
     */
    fun computeStageParamsHash(stage: CompiledStage): Long {
        var h = 1469598103934665603L
        fun mix(v: Long) { h = (h xor v) * 1099511628211L }

        fun mixEffect(fx: FxEffectInstance) {
            mix(fx.id.hashCode().toLong())
            mix(fx.typeId.hashCode().toLong())
            mix((fx.intensity * 1000f).roundToInt().toLong())
            mix((fx.secondaryParam * 1000f).roundToInt().toLong())
            mix((fx.tertiaryParam * 1000f).roundToInt().toLong())
            mix(fx.blendMode.ordinal.toLong())
            mix(fx.accentColorArgb)
            val sortedKeys = fx.params.keys.sorted()
            for (k in sortedKeys) {
                mix(k.hashCode().toLong())
                val q = ((fx.params[k] ?: 0f) * 1000f).roundToInt().toLong()
                mix(q)
            }
        }

        when (stage) {
            is CompiledStage.FusedPointWiseStage -> stage.effects.forEach(::mixEffect)
            is CompiledStage.BlurStage -> {
                mix(if (stage.useDualKawase) 1L else 0L)
                mixEffect(stage.effect)
            }
            is CompiledStage.BloomStage -> mixEffect(stage.effect)
            is CompiledStage.SpatialEffectStage -> mixEffect(stage.effect)
        }
        return h
    }

    fun computeNodeKey(
        upstreamHash: Long,
        stage: CompiledStage,
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        effectScale: Float
    ): DagNodeKey {
        val fpHash = (viewportWidthPx.toLong() shl 24) xor
            (viewportHeightPx.toLong() shl 8) xor
            (effectScale * 100f).roundToInt().toLong()
        return DagNodeKey(
            upstreamHash = upstreamHash,
            stageId = stage.stageId,
            quantizedParamsHash = computeStageParamsHash(stage),
            viewportFootprintHash = fpHash
        )
    }

    fun chainHash(key: DagNodeKey): Long {
        var h = key.upstreamHash
        h = (h xor key.stageId.hashCode().toLong()) * 1099511628211L
        h = (h xor key.quantizedParamsHash) * 1099511628211L
        h = (h xor key.viewportFootprintHash) * 1099511628211L
        return h
    }

    @Synchronized
    fun lookupPrefix(key: DagNodeKey): PooledBitmapHandle? {
        val hit = prefixCache[key]
        if (hit != null && !hit.isReleased && !hit.bitmap.isRecycled) {
            cacheHits++
            return hit.retain()
        }
        if (hit != null) {
            prefixCache.remove(key)
        }
        cacheMisses++
        return null
    }

    @Synchronized
    fun storePrefix(key: DagNodeKey, handle: PooledBitmapHandle) {
        val existing = prefixCache.put(key, handle.retain())
        existing?.release()
    }

    @Synchronized
    fun evictAll() {
        for (handle in prefixCache.values) {
            handle.release()
        }
        prefixCache.clear()
    }

    @Synchronized
    fun getStats(): DagCacheStats = DagCacheStats(
        entries = prefixCache.size,
        hits = cacheHits,
        misses = cacheMisses
    )

    @Synchronized
    internal fun resetForTest() {
        evictAll()
        cacheHits = 0L
        cacheMisses = 0L
    }

    /**
     * Executes a [CompiledStage.FusedPointWiseStage] in ONE single pass over [bitmap] pixels,
     * applying all consecutive point-wise color adjustments in register memory with
     * unpremultiply -> color math -> Interleaved Gradient Noise dithering -> re-premultiply.
     */
    fun applyFusedPointWiseGroupCpu(bitmap: Bitmap, effects: List<FxEffectInstance>): Bitmap {
        if (effects.isEmpty() || bitmap.isRecycled) return bitmap
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val invW = 1f / w.coerceAtLeast(1).toFloat()
        val invH = 1f / h.coerceAtLeast(1).toFloat()

        var idx = 0
        for (y in 0 until h) {
            val ny = (y + 0.5f) * invH - 0.5f
            for (x in 0 until w) {
                val px = pixels[idx]
                val a8 = (px ushr 24) and 0xFF
                if (a8 == 0) {
                    idx++
                    continue
                }
                var r = ((px ushr 16) and 0xFF) / 255f
                var g = ((px ushr 8) and 0xFF) / 255f
                var b = (px and 0xFF) / 255f

                for (fx in effects) {
                    val inten = fx.intensity.coerceIn(0f, 1f)
                    when (fx.typeId.lowercase()) {
                        "exposure" -> {
                            val ev = fx.getParam("exposure", (inten - 0.5f) * 2f)
                            val gain = 2f.pow(ev.coerceIn(-4f, 4f))
                            r *= gain; g *= gain; b *= gain
                        }
                        "brightness_contrast" -> {
                            val br = fx.getParam("brightness", 0f) * inten
                            val ct = 1f + (fx.getParam("contrast", 1f) - 1f) * inten
                            r = (r - 0.5f) * ct + 0.5f + br
                            g = (g - 0.5f) * ct + 0.5f + br
                            b = (b - 0.5f) * ct + 0.5f + br
                        }
                        "hue_saturation", "hsl", "vibrance" -> {
                            val hueDeg = fx.getParam("hue", 0f) * inten
                            val sat = 1f + (fx.getParam("saturation", 1f + fx.getParam("vibrance", 0f)) - 1f) * inten
                            val light = fx.getParam("lightness", 0f) * inten
                            if (abs(hueDeg) > 0.01f) {
                                val rad = hueDeg * (PI.toFloat() / 180f)
                                val cosA = cos(rad)
                                val sinA = sin(rad)
                                val k = 0.57735027f
                                val dotK = (r + g + b) * k
                                val cx = k * b - k * g
                                val cy = k * r - k * b
                                val cz = k * g - k * r
                                r = r * cosA + cx * sinA + k * dotK * (1f - cosA)
                                g = g * cosA + cy * sinA + k * dotK * (1f - cosA)
                                b = b * cosA + cz * sinA + k * dotK * (1f - cosA)
                            }
                            val luma = 0.299f * r + 0.587f * g + 0.114f * b
                            r = luma + (r - luma) * sat + light
                            g = luma + (g - luma) * sat + light
                            b = luma + (b - luma) * sat + light
                        }
                        "levels" -> {
                            val blackIn = fx.getParam("black", 0f).coerceIn(0f, 0.95f)
                            val whiteIn = fx.getParam("white", 1f).coerceIn(blackIn + 0.02f, 1f)
                            val gamma = fx.getParam("gamma", 1f).coerceIn(0.1f, 5f)
                            val invSpan = 1f / (whiteIn - blackIn)
                            val invGamma = 1f / gamma
                            r = ((r - blackIn) * invSpan).coerceIn(0f, 1f).pow(invGamma)
                            g = ((g - blackIn) * invSpan).coerceIn(0f, 1f).pow(invGamma)
                            b = ((b - blackIn) * invSpan).coerceIn(0f, 1f).pow(invGamma)
                        }
                        "invert" -> {
                            val amt = fx.getParam("amount", inten).coerceIn(0f, 1f)
                            r += ((1f - r.coerceIn(0f, 1f)) - r) * amt
                            g += ((1f - g.coerceIn(0f, 1f)) - g) * amt
                            b += ((1f - b.coerceIn(0f, 1f)) - b) * amt
                        }
                        "grayscale" -> {
                            val amt = fx.getParam("amount", inten).coerceIn(0f, 1f)
                            val l = 0.299f * r + 0.587f * g + 0.114f * b
                            r += (l - r) * amt
                            g += (l - g) * amt
                            b += (l - b) * amt
                        }
                        "sepia" -> {
                            val amt = fx.getParam("amount", inten).coerceIn(0f, 1f)
                            val sr = (0.393f * r + 0.769f * g + 0.189f * b).coerceIn(0f, 1f)
                            val sg = (0.349f * r + 0.686f * g + 0.168f * b).coerceIn(0f, 1f)
                            val sb = (0.272f * r + 0.534f * g + 0.131f * b).coerceIn(0f, 1f)
                            r += (sr - r) * amt
                            g += (sg - g) * amt
                            b += (sb - b) * amt
                        }
                        "posterize" -> {
                            val lv = fx.getParam("levels", 6f).coerceIn(2f, 32f)
                            r = floor(r.coerceIn(0f, 1f) * lv + 0.5f) / lv
                            g = floor(g.coerceIn(0f, 1f) * lv + 0.5f) / lv
                            b = floor(b.coerceIn(0f, 1f) * lv + 0.5f) / lv
                        }
                        "threshold" -> {
                            val th = fx.getParam("threshold", 0.5f).coerceIn(0f, 1f)
                            val l = 0.299f * r + 0.587f * g + 0.114f * b
                            val v = if (l >= th) 1f else 0f
                            r = v; g = v; b = v
                        }
                        "vignette" -> {
                            val amt = fx.getParam("amount", inten * 0.65f).coerceIn(0f, 1f)
                            val nx = (x + 0.5f) * invW - 0.5f
                            val dist = sqrt(nx * nx + ny * ny) * 1.4142135f
                            val vig = (1f - (dist * dist * amt)).coerceIn(0f, 1f)
                            r *= vig; g *= vig; b *= vig
                        }
                    }
                }

                // Interleaved Gradient Noise dithering to prevent 8-bit banding
                val ignRaw = 52.9829189f * fract(x * 0.06711056f + y * 0.00583715f)
                val dither = (fract(ignRaw) - 0.5f) / 255f
                val r8 = ((r + dither).coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val g8 = ((g + dither).coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val b8 = ((b + dither).coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
                pixels[idx] = (a8 shl 24) or (r8 shl 16) or (g8 shl 8) or b8
                idx++
            }
        }

        val out = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun fract(v: Float): Float = v - floor(v)
}
