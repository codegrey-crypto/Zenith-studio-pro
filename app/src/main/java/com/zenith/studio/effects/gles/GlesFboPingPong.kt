package com.zenith.studio.effects.gles

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLES30
import com.zenith.studio.effects.core.CpuAlgorithmicFallback
import com.zenith.studio.effects.core.EffectRenderContext
import com.zenith.studio.effects.core.EffectType
import com.zenith.studio.effects.core.ExecutionPipeline
import com.zenith.studio.effects.core.RenderResult
import com.zenith.studio.effects.core.StudioEffect
import com.zenith.studio.effects.gles.filters.GlesBaseFilter
import com.zenith.studio.effects.gles.filters.GlesBlurFilters
import com.zenith.studio.effects.gles.filters.GlesColorFilters
import com.zenith.studio.effects.gles.filters.GlesDistortionFilters
import com.zenith.studio.effects.gles.filters.GlesPainterlyFilters
import com.zenith.studio.effects.gles.filters.GlesProceduralFilters
import com.zenith.studio.effects.memory.TexturePool
import java.nio.IntBuffer

/**
 * Dual-FBO Ping-Pong Texture Manager & Multi-Pass GLES 3.0 TBDR Execution Engine.
 *
 * Upgraded for mobile Tile-Based Deferred Renderers (Mali / Adreno):
 * - Rounds offscreen FBO allocations to 64px buckets via [TexturePool.bucketDimension] to eliminate
 *   VRAM reallocation churn during live scrubbing.
 * - Explicitly clears before draw (`glClear`) and invalidates scratch color attachments via
 *   `GLES30.glInvalidateFramebuffer` after reads to prevent unnecessary tile store/load bandwidth.
 * - Uses strict premultiplied alpha blending `(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)`.
 */
object GlesFboPingPong {

    private var cachedWidth: Int = 0
    private var cachedHeight: Int = 0
    private val fboIds = IntArray(2)
    private val fboTextureIds = IntArray(2)
    private var sourceTextureId: Int = 0
    private val colorAttachment0 = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)

    /**
     * Executes a single or multi-pass [StudioEffect] offscreen using the OpenGL ES FBO Ping-Pong
     * pipeline, falling back gracefully to [CpuAlgorithmicFallback] if the runtime has no EGL driver
     * (e.g., local JVM unit tests).
     */
    @Synchronized
    fun renderOffscreen(
        effect: StudioEffect,
        sourceBitmap: Bitmap,
        context: EffectRenderContext
    ): RenderResult {
        val startNs = System.nanoTime()
        val w = sourceBitmap.width.coerceAtLeast(16)
        val h = sourceBitmap.height.coerceAtLeast(16)
        val bucketW = TexturePool.bucketDimension(w)
        val bucketH = TexturePool.bucketDimension(h)

        val glesBitmap = runCatching {
            EglHeadlessContext(bucketW, bucketH).use { egl ->
                if (!egl.isInitialized) return@runCatching null
                ensurePingPongFbos(bucketW, bucketH)
                sourceTextureId = GlesProgramCompiler.uploadBitmapToTexture(sourceBitmap, sourceTextureId)

                val filterPasses = buildFilterChain(effect, w, h)
                if (filterPasses.isEmpty()) return@runCatching null

                // Enforce premultiplied alpha blending globally for offscreen compositing passes
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)

                var currentInputTex = sourceTextureId
                var lastWrittenFboIndex = 0
                for ((index, filter) in filterPasses.withIndex()) {
                    val targetFboIndex = index % 2
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIds[targetFboIndex])
                    GLES20.glViewport(0, 0, w, h)
                    // TBDR optimization: explicit full clear avoids loading prior tile memory from RAM
                    GLES20.glClearColor(0f, 0f, 0f, 0f)
                    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

                    filter.initializeIfNeeded()
                    filter.drawFrame(currentInputTex, w, h)
                    filter.destroy()

                    // Discard previous scratch FBO attachment once consumed (except on final output)
                    if (index > 0) {
                        val prevFboIndex = (index - 1) % 2
                        invalidateFboScratch(fboIds[prevFboIndex])
                        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIds[targetFboIndex])
                    }

                    currentInputTex = fboTextureIds[targetFboIndex]
                    lastWrittenFboIndex = targetFboIndex
                }

                // Read back active logical subregion from final FBO into ARGB_8888 Bitmap
                val pixelBuf = IntBuffer.allocate(w * h)
                GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuf)
                invalidateFboScratch(fboIds[lastWrittenFboIndex])
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

                val rgba = pixelBuf.array()
                val argb = IntArray(w * h)
                for (i in rgba.indices) {
                    val px = rgba[i]
                    val r = px and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = (px shr 16) and 0xFF
                    val a = (px ushr 24) and 0xFF
                    argb[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888)
            }
        }.getOrNull()

        if (glesBitmap != null) {
            return RenderResult(
                pipelineUsed = ExecutionPipeline.GLES_HEADLESS_FBO,
                outputBitmap = glesBitmap,
                renderedDirectlyToCanvas = false,
                executionDurationNs = System.nanoTime() - startNs,
                passCount = effect.type.defaultPasses
            )
        }

        // Software / JVM Fallback when EGL driver is unavailable
        val cpuOut = CpuAlgorithmicFallback.executeCpuEffect(effect, sourceBitmap)
        return RenderResult(
            pipelineUsed = ExecutionPipeline.CPU_SIMD_TOOLKIT,
            outputBitmap = cpuOut,
            renderedDirectlyToCanvas = false,
            executionDurationNs = System.nanoTime() - startNs,
            passCount = 1
        )
    }

    /**
     * Hints to mobile TBDR GPUs (Mali / Adreno) that the scratch FBO's color attachment is no longer
     * needed, skipping expensive tile-memory-to-main-RAM writebacks.
     */
    private fun invalidateFboScratch(fboId: Int) {
        if (fboId == 0) return
        runCatching {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
            GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, colorAttachment0, 0)
        }
    }

    private fun ensurePingPongFbos(width: Int, height: Int) {
        if (cachedWidth == width && cachedHeight == height && fboIds[0] != 0 && fboIds[1] != 0) {
            return
        }
        releaseFbos()
        GLES20.glGenFramebuffers(2, fboIds, 0)
        GLES20.glGenTextures(2, fboTextureIds, 0)

        for (i in 0..1) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTextureIds[i])
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                GLES20.GL_RGBA,
                width,
                height,
                0,
                GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE,
                null
            )
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIds[i])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER,
                GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D,
                fboTextureIds[i],
                0
            )
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        cachedWidth = width
        cachedHeight = height
    }

    fun releaseFbos() {
        runCatching {
            if (fboIds[0] != 0 || fboIds[1] != 0) {
                GLES20.glDeleteFramebuffers(2, fboIds, 0)
                fboIds[0] = 0
                fboIds[1] = 0
            }
            if (fboTextureIds[0] != 0 || fboTextureIds[1] != 0) {
                GLES20.glDeleteTextures(2, fboTextureIds, 0)
                fboTextureIds[0] = 0
                fboTextureIds[1] = 0
            }
            if (sourceTextureId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(sourceTextureId), 0)
                sourceTextureId = 0
            }
        }
        cachedWidth = 0
        cachedHeight = 0
    }

    /**
     * Resolves a single-pass or multi-pass chain of [GlesBaseFilter] instances for [effect].
     */
    fun buildFilterChain(effect: StudioEffect, width: Int, height: Int): List<GlesBaseFilter> {
        val s = effect.intensity.coerceIn(0.01f, 1f)
        return when (effect.type) {
            EffectType.GAUSSIAN_BLUR,
            EffectType.BOX_BLUR,
            EffectType.LENS_BLUR_BOKEH,
            EffectType.DROP_SHADOW,
            EffectType.INNER_SHADOW,
            EffectType.OUTER_GLOW -> {
                val baseOffset = 0.75f + s * 4.5f
                listOf(
                    GlesBlurFilters.DualKawaseDownsampleFilter(baseOffset),
                    GlesBlurFilters.DualKawaseDownsampleFilter(baseOffset * 1.4f),
                    GlesBlurFilters.DualKawaseUpsampleFilter(baseOffset * 1.4f),
                    GlesBlurFilters.DualKawaseUpsampleFilter(baseOffset)
                )
            }
            EffectType.MOTION_BLUR -> listOf(
                GlesBlurFilters.MotionBlurFilter(s * 28f, Math.toRadians(effect.angleDegrees.toDouble()).toFloat())
            )
            EffectType.BILATERAL_FILTER,
            EffectType.SMART_BLUR,
            EffectType.SURFACE_BLUR -> listOf(
                GlesBlurFilters.BilateralFilter(1.5f + s * 4.5f, 0.08f + effect.secondary * 0.2f)
            )
            EffectType.ANISOTROPIC_KUWAHARA,
            EffectType.OIL_PAINT,
            EffectType.WATERCOLOR_PAINT,
            EffectType.DRY_BRUSH,
            EffectType.PALETTE_KNIFE -> listOf(
                GlesPainterlyFilters.AnisotropicKuwaharaFilter((1f + s * 4f).coerceIn(1f, 4f))
            )
            EffectType.COMIC_BOOK_TOON,
            EffectType.POSTER_EDGES,
            EffectType.FIND_EDGES_SOBEL -> listOf(
                GlesPainterlyFilters.ComicToonSobelFilter(
                    quantLevels = (3f + (1f - s) * 8f).coerceIn(2f, 12f),
                    edgeThreshold = (0.4f - effect.secondary * 0.25f).coerceIn(0.1f, 0.75f)
                )
            )
            EffectType.CMYK_PRESS_HALFTONE,
            EffectType.COLOR_HALFTONE_DOTS,
            EffectType.CLASSIC_DOT_HALFTONE,
            EffectType.SHAPED_HALFTONE,
            EffectType.RETRO_NEWSPAPER,
            EffectType.MANGA_SCREEN_TONE -> listOf(
                GlesProceduralFilters.CmykHalftoneFilter(frequency = 18f + (1f - s) * 64f)
            )
            EffectType.VORONOI_STAINED_GLASS,
            EffectType.VORONOI_CRYSTALLIZE,
            EffectType.VORONOI_POINTILLIZE,
            EffectType.MOSAIC_TILES,
            EffectType.CRAQUELURE,
            EffectType.RETICULATION -> listOf(
                GlesProceduralFilters.VoronoiStainedGlassFilter(
                    cellScale = 8f + s * 40f,
                    borderThickness = if (effect.type == EffectType.VORONOI_CRYSTALLIZE) 0.001f else 0.05f + effect.secondary * 0.15f
                )
            )
            EffectType.FBM_CLOUDS,
            EffectType.FBM_FIBERS,
            EffectType.FILM_GRAIN -> listOf(
                GlesProceduralFilters.FbmNoiseFilter(
                    scaleX = if (effect.type == EffectType.FBM_FIBERS) 1f else 6f,
                    scaleY = if (effect.type == EffectType.FBM_FIBERS) 32f else 6f,
                    persistence = 0.5f,
                    mixStrength = s * 0.6f
                )
            )
            EffectType.PINCH,
            EffectType.BULGE_WARP,
            EffectType.SPHERIZE -> listOf(
                GlesDistortionFilters.PinchBulgeFilter(
                    centerX = effect.centerNormX,
                    centerY = effect.centerNormY,
                    radius = 0.35f + effect.secondary * 0.35f,
                    scale = if (effect.type == EffectType.PINCH) 1.4f else 0.65f
                )
            )
            EffectType.TWIRL,
            EffectType.SWIRL_DISTORTION -> listOf(
                GlesDistortionFilters.TwirlVortexFilter(
                    centerX = effect.centerNormX,
                    centerY = effect.centerNormY,
                    radius = 0.4f,
                    angleRad = s * 6.283185f
                )
            )
            EffectType.RIPPLE,
            EffectType.WAVE,
            EffectType.REEDED_GLASS,
            EffectType.OCEAN_RIPPLE -> listOf(
                GlesDistortionFilters.RippleWaveFilter(
                    amplitude = s * 0.03f,
                    frequency = 24f + effect.secondary * 36f,
                    phase = effect.tertiary * 6.283185f
                )
            )
            EffectType.POLAR_COORDINATES,
            EffectType.KALEIDOSCOPE -> listOf(
                GlesDistortionFilters.PolarCoordinatesFilter(
                    centerX = effect.centerNormX,
                    centerY = effect.centerNormY,
                    maxRadius = 0.5f + s * 0.3f
                )
            )
            EffectType.CHROMA_KEY,
            EffectType.REPLACE_COLOR -> listOf(
                GlesColorFilters.ChromaKeyFilter(
                    keyColorArgb = effect.primaryColorArgb,
                    threshold = 0.1f + s * 0.3f,
                    tolerance = 0.05f + effect.secondary * 0.15f
                )
            )
            else -> listOf(
                GlesColorFilters.PrimaryColorGradeFilter(
                    brightness = if (effect.type == EffectType.BRIGHTNESS) effect.intensity * 0.35f else 0f,
                    contrast = if (effect.type == EffectType.CONTRAST) 1f + effect.intensity * 0.7f else 1f,
                    saturation = when (effect.type) {
                        EffectType.GRAYSCALE -> 0f
                        EffectType.SATURATION -> (1f + effect.intensity).coerceAtLeast(0f)
                        else -> 1f
                    },
                    hueAngleRad = if (effect.type == EffectType.HUE_SHIFT) effect.intensity * 3.1415926f else 0f
                )
            )
        }
    }
}
