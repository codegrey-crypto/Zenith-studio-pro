package com.zenith.studio.effects.agsl

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import com.zenith.studio.effects.agsl.shaders.AgslBlurShaders
import com.zenith.studio.effects.agsl.shaders.AgslColorShaders
import com.zenith.studio.effects.agsl.shaders.AgslDistortionShaders
import com.zenith.studio.effects.agsl.shaders.AgslPainterlyShaders
import com.zenith.studio.effects.agsl.shaders.AgslProceduralShaders
import com.zenith.studio.effects.core.EffectCategory
import com.zenith.studio.effects.core.EffectRenderContext
import com.zenith.studio.effects.core.EffectType
import com.zenith.studio.effects.core.ExecutionPipeline
import com.zenith.studio.effects.core.RenderResult
import com.zenith.studio.effects.core.StudioEffect
import com.zenith.studio.effects.styles.BevelEmbossShader

/**
 * Platform-native AGSL [RuntimeShader] Factory and Hardware Canvas Executor (`<200 LOC`).
 *
 * Strictly enforces AGSL rules:
 * - Binds source bitmaps via `setInputShader("image", BitmapShader(bitmap, CLAMP, CLAMP))`
 * - Uses `.eval(coord)` inside shaders
 * - Verifies `canvas.isHardwareAccelerated` before invoking `canvas.drawRect` to prevent
 *   `IllegalArgumentException: Software rendering doesn't support RuntimeShader`.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
object AgslShaderCompiler {

    private val shaderCache = LruCache<String, RuntimeShader>(32)
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * Resolves the AGSL source string for a given [EffectType].
     */
    fun resolveAgslSource(type: EffectType, isUpsamplePass: Boolean = false): String {
        return when (type) {
            EffectType.ANISOTROPIC_KUWAHARA,
            EffectType.OIL_PAINT,
            EffectType.WATERCOLOR_PAINT,
            EffectType.DRY_BRUSH,
            EffectType.PALETTE_KNIFE -> AgslPainterlyShaders.ANISOTROPIC_KUWAHARA_SHADER

            EffectType.COMIC_BOOK_TOON,
            EffectType.POSTER_EDGES,
            EffectType.FIND_EDGES_SOBEL -> AgslPainterlyShaders.COMIC_TOON_SOBEL_SHADER

            EffectType.NEON_GLOW,
            EffectType.GLOWING_EDGES,
            EffectType.CHROME_LIQUID,
            EffectType.PLASTIC_WRAP -> AgslPainterlyShaders.NEON_CHROME_SHADER

            EffectType.CMYK_PRESS_HALFTONE,
            EffectType.COLOR_HALFTONE_DOTS,
            EffectType.CLASSIC_DOT_HALFTONE,
            EffectType.SHAPED_HALFTONE,
            EffectType.RETRO_NEWSPAPER,
            EffectType.MANGA_SCREEN_TONE -> AgslProceduralShaders.CMYK_HALFTONE_SHADER

            EffectType.VORONOI_STAINED_GLASS,
            EffectType.VORONOI_CRYSTALLIZE,
            EffectType.VORONOI_POINTILLIZE,
            EffectType.MOSAIC_TILES,
            EffectType.CRAQUELURE,
            EffectType.RETICULATION -> AgslProceduralShaders.VORONOI_STAINED_GLASS_SHADER

            EffectType.FBM_CLOUDS,
            EffectType.FBM_FIBERS,
            EffectType.FILM_GRAIN -> AgslProceduralShaders.FBM_PROCEDURAL_NOISE_SHADER

            EffectType.GAUSSIAN_BLUR,
            EffectType.BOX_BLUR,
            EffectType.LENS_BLUR_BOKEH,
            EffectType.DROP_SHADOW,
            EffectType.INNER_SHADOW,
            EffectType.OUTER_GLOW -> {
                if (isUpsamplePass) {
                    AgslBlurShaders.DUAL_KAWASE_UPSAMPLE_SHADER
                } else {
                    AgslBlurShaders.DUAL_KAWASE_DOWNSAMPLE_SHADER
                }
            }

            EffectType.MOTION_BLUR -> AgslBlurShaders.MOTION_BLUR_SHADER
            EffectType.RADIAL_BLUR,
            EffectType.RADIAL_ZOOM_BLUR,
            EffectType.SPIN_BLUR -> AgslBlurShaders.RADIAL_ZOOM_BLUR_SHADER

            EffectType.BILATERAL_FILTER,
            EffectType.SMART_BLUR,
            EffectType.SURFACE_BLUR -> AgslBlurShaders.BILATERAL_SURFACE_BLUR_SHADER

            EffectType.PINCH,
            EffectType.BULGE_WARP,
            EffectType.SPHERIZE -> AgslDistortionShaders.PINCH_BULGE_WARP_SHADER

            EffectType.TWIRL,
            EffectType.SWIRL_DISTORTION -> AgslDistortionShaders.TWIRL_VORTEX_SHADER

            EffectType.RIPPLE,
            EffectType.WAVE,
            EffectType.OCEAN_RIPPLE,
            EffectType.REFRACTIVE_WAVES,
            EffectType.REEDED_GLASS,
            EffectType.FRACTAL_GLASS -> AgslDistortionShaders.RIPPLE_WAVE_SHADER

            EffectType.POLAR_COORDINATES,
            EffectType.KALEIDOSCOPE -> AgslDistortionShaders.POLAR_COORDINATES_SHADER

            EffectType.CHROMATIC_ABERRATION,
            EffectType.GLITCH_DISTORTION,
            EffectType.HOLOGRAM_SCANLINES -> AgslDistortionShaders.CHROMATIC_GLITCH_SHADER

            EffectType.BEVEL_EMBOSS,
            EffectType.BEVEL_LIGHT,
            EffectType.EMBOSS_PRO -> BevelEmbossShader.BLINN_PHONG_BEVEL_AGSL

            EffectType.CHROMA_KEY,
            EffectType.REPLACE_COLOR -> AgslColorShaders.CHROMA_KEY_YCBCR_SHADER

            EffectType.HIGHLIGHT_LEVELS,
            EffectType.SHADOW_RECOVERY,
            EffectType.POSTERIZE,
            EffectType.THRESHOLD -> AgslColorShaders.SECONDARY_TONAL_MIXER_SHADER

            EffectType.VIGNETTE,
            EffectType.VIGNETTE_FOCUS_2 -> AgslColorShaders.VIGNETTE_FOCUS_SHADER

            else -> AgslColorShaders.PRIMARY_COLOR_GRADE_SHADER
        }
    }

    /**
     * Compiles or retrieves a cached [RuntimeShader] and binds all uniforms for [effect].
     */
    @Synchronized
    fun buildConfiguredShader(
        effect: StudioEffect,
        sourceBitmap: Bitmap,
        context: EffectRenderContext,
        isUpsamplePass: Boolean = false
    ): RuntimeShader {
        val cacheKey = "${effect.type.typeId}_${isUpsamplePass}"
        val agslSource = resolveAgslSource(effect.type, isUpsamplePass)
        val shader = shaderCache.get(cacheKey) ?: RuntimeShader(agslSource).also {
            shaderCache.put(cacheKey, it)
        }

        val bitmapShader = BitmapShader(
            sourceBitmap,
            Shader.TileMode.CLAMP,
            Shader.TileMode.CLAMP
        )
        shader.setInputShader("image", bitmapShader)
        shader.setFloatUniform(
            "resolution",
            sourceBitmap.width.toFloat().coerceAtLeast(1f),
            sourceBitmap.height.toFloat().coerceAtLeast(1f)
        )

        AgslUniformBinder.bindEffectUniforms(shader, effect, isUpsamplePass)
        return shader
    }

    /**
     * Applies [effect] directly onto a hardware-accelerated [Canvas] using AGSL [RuntimeShader].
     */
    fun applyToCanvas(
        canvas: Canvas,
        effect: StudioEffect,
        sourceBitmap: Bitmap,
        context: EffectRenderContext
    ): RenderResult {
        val startNs = System.nanoTime()
        require(canvas.isHardwareAccelerated) {
            "Software rendering doesn't support RuntimeShader"
        }
        val runtimeShader = buildConfiguredShader(effect, sourceBitmap, context)
        synchronized(shaderPaint) {
            shaderPaint.shader = runtimeShader
            canvas.drawRect(context.targetBounds, shaderPaint)
            shaderPaint.shader = null
        }
        return RenderResult(
            pipelineUsed = ExecutionPipeline.AGSL_HARDWARE_SHADER,
            outputBitmap = null,
            renderedDirectlyToCanvas = true,
            executionDurationNs = System.nanoTime() - startNs,
            passCount = if (effect.type.category == EffectCategory.BLUR_GALLERY) 2 else 1
        )
    }
}
