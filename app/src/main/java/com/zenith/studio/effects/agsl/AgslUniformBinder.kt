package com.zenith.studio.effects.agsl

import android.graphics.Color
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.zenith.studio.effects.core.EffectType
import com.zenith.studio.effects.core.StudioEffect
import com.zenith.studio.effects.styles.BevelEmbossShader

/**
 * Dedicated AGSL Uniform Binder (`<220 LOC`) extracted from [AgslShaderCompiler]
 * to keep each module strictly single-responsibility and under 300 LOC.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
object AgslUniformBinder {

    fun bindEffectUniforms(
        shader: RuntimeShader,
        effect: StudioEffect,
        isUpsamplePass: Boolean
    ) {
        val intensity = effect.intensity.coerceIn(-1f, 1f)
        val absStrength = effect.intensity.coerceIn(0.01f, 1f)
        val secondary = effect.secondary.coerceIn(0.01f, 1f)

        when (effect.type) {
            EffectType.ANISOTROPIC_KUWAHARA,
            EffectType.OIL_PAINT,
            EffectType.WATERCOLOR_PAINT,
            EffectType.DRY_BRUSH,
            EffectType.PALETTE_KNIFE -> {
                shader.setFloatUniform("radius", (1f + absStrength * 4f).coerceIn(1f, 5f))
            }

            EffectType.COMIC_BOOK_TOON,
            EffectType.POSTER_EDGES,
            EffectType.FIND_EDGES_SOBEL -> {
                shader.setFloatUniform("quantLevels", (3f + (1f - absStrength) * 9f).coerceIn(2f, 16f))
                shader.setFloatUniform("edgeThreshold", (0.45f - secondary * 0.3f).coerceIn(0.08f, 0.8f))
            }

            EffectType.NEON_GLOW,
            EffectType.GLOWING_EDGES,
            EffectType.CHROME_LIQUID,
            EffectType.PLASTIC_WRAP -> {
                val c = effect.primaryColorArgb.toInt()
                shader.setFloatUniform("accentColor", Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
                shader.setFloatUniform("intensity", absStrength)
                shader.setIntUniform(
                    "isChrome",
                    if (effect.type == EffectType.CHROME_LIQUID || effect.type == EffectType.PLASTIC_WRAP) 1 else 0
                )
            }

            EffectType.CMYK_PRESS_HALFTONE,
            EffectType.COLOR_HALFTONE_DOTS,
            EffectType.CLASSIC_DOT_HALFTONE,
            EffectType.SHAPED_HALFTONE,
            EffectType.RETRO_NEWSPAPER,
            EffectType.MANGA_SCREEN_TONE -> {
                val freq = (18f + (1f - absStrength) * 72f).coerceIn(12f, 120f)
                shader.setFloatUniform("frequency", freq)
            }

            EffectType.VORONOI_STAINED_GLASS,
            EffectType.VORONOI_CRYSTALLIZE,
            EffectType.VORONOI_POINTILLIZE,
            EffectType.MOSAIC_TILES,
            EffectType.CRAQUELURE,
            EffectType.RETICULATION -> {
                val cellScale = (8f + absStrength * 44f).coerceIn(6f, 64f)
                val borderThickness = if (effect.type == EffectType.VORONOI_CRYSTALLIZE) {
                    0.001f
                } else {
                    (0.04f + secondary * 0.18f).coerceIn(0.02f, 0.30f)
                }
                shader.setFloatUniform("cellScale", cellScale)
                shader.setFloatUniform("borderThickness", borderThickness)
            }

            EffectType.FBM_CLOUDS,
            EffectType.FBM_FIBERS,
            EffectType.FILM_GRAIN -> {
                val sx = if (effect.type == EffectType.FBM_FIBERS) 1.0f else 6.0f
                val sy = if (effect.type == EffectType.FBM_FIBERS) 32.0f else 6.0f
                shader.setFloatUniform("scaleAnisotropy", sx, sy)
                shader.setFloatUniform("persistence", (0.4f + secondary * 0.35f).coerceIn(0.2f, 0.85f))
                shader.setFloatUniform("mixStrength", absStrength * 0.65f)
            }

            EffectType.GAUSSIAN_BLUR,
            EffectType.BOX_BLUR,
            EffectType.LENS_BLUR_BOKEH,
            EffectType.DROP_SHADOW,
            EffectType.INNER_SHADOW,
            EffectType.OUTER_GLOW -> {
                val offset = (0.75f + absStrength * 4.5f) * (if (isUpsamplePass) 1.25f else 1.0f)
                shader.setFloatUniform("offset", offset)
            }

            EffectType.MOTION_BLUR -> {
                shader.setFloatUniform("radius", absStrength * 32f)
                shader.setFloatUniform("angleRad", Math.toRadians(effect.angleDegrees.toDouble()).toFloat())
            }

            EffectType.RADIAL_BLUR,
            EffectType.RADIAL_ZOOM_BLUR,
            EffectType.SPIN_BLUR -> {
                shader.setFloatUniform("center", effect.centerNormX, effect.centerNormY)
                shader.setFloatUniform("strength", absStrength)
                shader.setIntUniform("isSpin", if (effect.type == EffectType.SPIN_BLUR || effect.type == EffectType.RADIAL_BLUR) 1 else 0)
            }

            EffectType.BILATERAL_FILTER,
            EffectType.SMART_BLUR,
            EffectType.SURFACE_BLUR -> {
                shader.setFloatUniform("sigmaSpatial", 1.5f + absStrength * 5.0f)
                shader.setFloatUniform("sigmaRange", (0.06f + secondary * 0.25f).coerceIn(0.03f, 0.45f))
            }

            EffectType.PINCH,
            EffectType.BULGE_WARP,
            EffectType.SPHERIZE -> {
                shader.setFloatUniform("center", effect.centerNormX, effect.centerNormY)
                shader.setFloatUniform("radius", (0.25f + secondary * 0.45f).coerceIn(0.15f, 0.85f))
                val scale = if (effect.type == EffectType.PINCH) {
                    (0.4f + (1f - intensity) * 1.1f).coerceIn(0.25f, 2.5f)
                } else {
                    (1.0f - absStrength * 0.55f).coerceIn(0.25f, 1.8f)
                }
                shader.setFloatUniform("scale", scale)
            }

            EffectType.TWIRL,
            EffectType.SWIRL_DISTORTION -> {
                shader.setFloatUniform("center", effect.centerNormX, effect.centerNormY)
                shader.setFloatUniform("radius", (0.3f + secondary * 0.4f).coerceIn(0.15f, 0.85f))
                shader.setFloatUniform("angleRad", absStrength * 6.283185f)
            }

            EffectType.RIPPLE,
            EffectType.WAVE,
            EffectType.OCEAN_RIPPLE,
            EffectType.REFRACTIVE_WAVES,
            EffectType.REEDED_GLASS,
            EffectType.FRACTAL_GLASS -> {
                shader.setFloatUniform("center", effect.centerNormX, effect.centerNormY)
                shader.setFloatUniform("amplitude", absStrength * 0.035f)
                shader.setFloatUniform("frequency", 16f + secondary * 48f)
                shader.setFloatUniform("phase", effect.tertiary * 6.283185f)
                val mode = when (effect.type) {
                    EffectType.REEDED_GLASS, EffectType.FRACTAL_GLASS -> 2
                    EffectType.WAVE -> 1
                    else -> 0
                }
                shader.setIntUniform("mode", mode)
            }

            EffectType.POLAR_COORDINATES,
            EffectType.KALEIDOSCOPE -> {
                shader.setFloatUniform("center", effect.centerNormX, effect.centerNormY)
                shader.setFloatUniform("maxRadius", (0.35f + absStrength * 0.4f).coerceIn(0.2f, 0.9f))
            }

            EffectType.CHROMATIC_ABERRATION,
            EffectType.GLITCH_DISTORTION,
            EffectType.HOLOGRAM_SCANLINES -> {
                shader.setFloatUniform("shiftAmount", absStrength)
                shader.setFloatUniform("glitchSlice", if (effect.type == EffectType.GLITCH_DISTORTION) absStrength else 0f)
            }

            EffectType.BEVEL_EMBOSS,
            EffectType.BEVEL_LIGHT,
            EffectType.EMBOSS_PRO -> {
                BevelEmbossShader.bindBevelUniforms(
                    shader = shader,
                    depth = 1f + absStrength * 14f,
                    lightAngleDeg = effect.angleDegrees,
                    ambient = 0.25f,
                    diffuse = 0.65f * absStrength,
                    specular = 0.55f * absStrength,
                    shininess = 16f + secondary * 32f
                )
            }

            EffectType.CHROMA_KEY,
            EffectType.REPLACE_COLOR -> {
                val c = effect.primaryColorArgb.toInt()
                shader.setFloatUniform("keyColorRgb", Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
                shader.setFloatUniform("threshold", (0.08f + absStrength * 0.35f).coerceIn(0.02f, 0.6f))
                shader.setFloatUniform("tolerance", (0.04f + secondary * 0.2f).coerceIn(0.01f, 0.35f))
            }

            EffectType.HIGHLIGHT_LEVELS,
            EffectType.SHADOW_RECOVERY,
            EffectType.POSTERIZE,
            EffectType.THRESHOLD -> {
                shader.setFloatUniform("highlights", if (effect.type == EffectType.HIGHLIGHT_LEVELS) intensity else 0f)
                shader.setFloatUniform("shadows", if (effect.type == EffectType.SHADOW_RECOVERY) intensity else 0f)
                shader.setFloatUniform("levels", (2f + (1f - absStrength) * 10f).coerceIn(2f, 16f))
                shader.setFloatUniform("thresholdStep", absStrength.coerceIn(0.05f, 0.95f))
                val mode = when (effect.type) {
                    EffectType.POSTERIZE -> 1
                    EffectType.THRESHOLD -> 2
                    else -> 0
                }
                shader.setIntUniform("mode", mode)
            }

            EffectType.VIGNETTE,
            EffectType.VIGNETTE_FOCUS_2 -> {
                shader.setFloatUniform("center", effect.centerNormX, effect.centerNormY)
                shader.setFloatUniform("intensity", absStrength)
                shader.setFloatUniform("feather", (0.15f + secondary * 0.45f))
            }

            else -> {
                val b = if (effect.type == EffectType.BRIGHTNESS || effect.type == EffectType.EXPOSURE) intensity * 0.4f else 0f
                val c = if (effect.type == EffectType.CONTRAST) (1f + intensity * 0.8f).coerceAtLeast(0.1f) else 1f
                val s = when (effect.type) {
                    EffectType.GRAYSCALE -> 0f
                    EffectType.SATURATION -> (1f + intensity).coerceAtLeast(0f)
                    else -> 1f
                }
                val h = if (effect.type == EffectType.HUE_SHIFT) intensity * 3.1415926f else 0f
                shader.setFloatUniform("brightness", b)
                shader.setFloatUniform("contrast", c)
                shader.setFloatUniform("saturation", s)
                shader.setFloatUniform("hueAngleRad", h)
            }
        }
    }
}
