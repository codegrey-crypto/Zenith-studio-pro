package com.zenith.studio.effects.gpu

import androidx.compose.ui.geometry.Rect
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShadowTypeMode
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Forward & Reverse Region-of-Interest (ROI) Bounds Calculator for GPU & Hybrid Effect Stacks.
 *
 * Implements:
 * - **Forward Expansion (`computeForwardBounds`)**: Expands each layer's local/world bounds by the
 *   exact mathematical footprint of every active effect (`ceil(3 * sigma)` for Gaussian/Kawase blurs,
 *   offset union + `ceil(3 * sigma)` for drop shadows, stroke radius for borders/outlines, glow spread).
 * - **Viewport Frustum Culling (`isVisibleInViewport`)**: Skips rasterization & effect evaluation
 *   when the fully expanded footprint does not intersect the visible canvas viewport.
 * - **Reverse ROI Propagation (`computeReverseROI`)**: Walks backward through the effect DAG from the
 *   clipped output ROI to compute the minimal upstream sample rect needed at each stage (including
 *   expanded capture + crop for backdrop-sampling glass/frosted blur effects).
 * - **Unrotated Local-Space Filtering (`computeUnrotatedLocalFilterBounds`)**: Computes axis-aligned
 *   unrotated bounding boxes so rotated layers filter cheaply before affine compositing.
 */
object ROICalculator {

    data class EffectExpansion(
        val padLeft: Float = 0f,
        val padTop: Float = 0f,
        val padRight: Float = 0f,
        val padBottom: Float = 0f
    ) {
        val maxPad: Float get() = max(max(padLeft, padRight), max(padTop, padBottom))
    }

    data class StageRoiRequirement(
        val stageIndex: Int,
        val effectId: String,
        val inputRoi: Rect,
        val outputRoi: Rect,
        val isBackdropSampling: Boolean
    )

    /**
     * Computes the exact directional padding expansion contributed by a single [FxEffectInstance].
     */
    fun computeEffectExpansion(fx: FxEffectInstance): EffectExpansion {
        if (!fx.enabled || fx.intensity <= 0.001f) return EffectExpansion()
        return when (fx.typeId) {
            "gaussian_blur", "box_blur", "lens_blur", "motion_blur", "radial_blur", "zoom_blur",
            "tilt_shift", "directional_blur", "surface_blur", "kawase_blur" -> {
                val rawRadius = fx.getParam("radius", fx.getParam("strength", 16f)) * fx.intensity
                // 3-sigma mathematical support for Gaussian / Dual Kawase tails
                val pad = ceil(rawRadius * 3f).coerceIn(0f, 512f)
                EffectExpansion(pad, pad, pad, pad)
            }
            "glass_morphism", "reeded_glass", "backdrop_blur", "frosted_glass" -> {
                val blur = fx.getParam("blur", fx.getParam("radius", 18f)) * fx.intensity
                val pad = ceil(blur * 3f).coerceIn(0f, 384f)
                EffectExpansion(pad, pad, pad, pad)
            }
            "drop_shadow" -> {
                val dist = fx.getParam("distance", 12f) * fx.intensity
                val angleRad = Math.toRadians(fx.getParam("angle", 135f).toDouble())
                val dx = cos(angleRad).toFloat() * dist
                val dy = sin(angleRad).toFloat() * dist
                val blur = fx.getParam("blur", fx.getParam("size", 18f)) * fx.intensity
                val spread = (fx.getParam("spread", 10f) / 100f) * 24f * fx.intensity
                val halo = ceil(blur * 3f + spread).coerceIn(0f, 512f)
                EffectExpansion(
                    padLeft = max(0f, halo - dx),
                    padTop = max(0f, halo - dy),
                    padRight = max(0f, halo + dx),
                    padBottom = max(0f, halo + dy)
                )
            }
            "outer_glow", "ibis_bloom", "bloom", "neon_glow", "glow" -> {
                val size = fx.getParam("size", fx.getParam("radius", 24f)) * fx.intensity
                val spread = (fx.getParam("spread", 12f) / 100f) * 20f * fx.intensity
                val halo = ceil(size * 3f + spread).coerceIn(0f, 512f)
                EffectExpansion(halo, halo, halo, halo)
            }
            "stroke", "outline", "border", "bevel_emboss" -> {
                val w = ceil(fx.getParam("width", fx.getParam("size", 8f)) * fx.intensity + 4f).coerceIn(0f, 256f)
                EffectExpansion(w, w, w, w)
            }
            "chromatic_aberration", "rgb_split", "glitch_shift", "wave_warp", "ripple", "swirl", "liquify" -> {
                val disp = ceil(fx.getParam("amount", fx.getParam("strength", 16f)) * fx.intensity * 1.5f).coerceIn(0f, 256f)
                EffectExpansion(disp, disp, disp, disp)
            }
            else -> EffectExpansion()
        }
    }

    /**
     * Computes forward-expanded bounds for [baseBounds] after applying all [effects] and [borderShadows].
     */
    fun computeForwardBounds(
        baseBounds: Rect,
        effects: List<FxEffectInstance>,
        borderShadows: List<BorderShadowItem> = emptyList(),
        strokeThickness: Float = 0f
    ): Rect {
        var left = baseBounds.left
        var top = baseBounds.top
        var right = baseBounds.right
        var bottom = baseBounds.bottom

        if (strokeThickness > 0.5f) {
            val halfStroke = ceil(strokeThickness * 0.5f + 2f)
            left -= halfStroke
            top -= halfStroke
            right += halfStroke
            bottom += halfStroke
        }

        for (bs in borderShadows) {
            if (!bs.enabled) continue
            if (bs.strokeEnabled && bs.strokeWidth > 0.5f) {
                val pad = ceil(bs.strokeWidth + 4f)
                left -= pad; top -= pad; right += pad; bottom += pad
            }
            if (bs.dropShadowEnabled) {
                val halo = ceil(bs.shadowRadius * 3f + bs.shadowSpread * 2f).coerceIn(0f, 512f)
                val rad = Math.toRadians(bs.shadowAngleDegrees.toDouble())
                val dx = cos(rad).toFloat() * bs.shadowDistancePx + bs.shadowOffsetX
                val dy = sin(rad).toFloat() * bs.shadowDistancePx + bs.shadowOffsetY
                val extraLong = if (bs.shadowType == ShadowTypeMode.LONG_SHADOW) bs.longShadowSize * 240f else 0f
                left = min(left, baseBounds.left + dx - halo - extraLong)
                top = min(top, baseBounds.top + dy - halo - extraLong)
                right = max(right, baseBounds.right + dx + halo + extraLong)
                bottom = max(bottom, baseBounds.bottom + dy + halo + extraLong)
            }
        }

        for (fx in effects) {
            val exp = computeEffectExpansion(fx)
            left -= exp.padLeft
            top -= exp.padTop
            right += exp.padRight
            bottom += exp.padBottom
        }

        return Rect(floor(left), floor(top), ceil(right), ceil(bottom))
    }

    fun computeForwardBoundsForLayer(layer: LayerModel): Rect {
        val t = layer.transform
        val base = Rect(t.posX, t.posY, t.posX + t.width.coerceAtLeast(1f), t.posY + t.height.coerceAtLeast(1f))
        return computeForwardBounds(base, layer.fxStack, layer.borderShadows, layer.strokeThickness)
    }

    /**
     * Viewport frustum culling: returns false if the fully expanded layer bounds do not overlap
     * the visible viewport rect.
     */
    fun isVisibleInViewport(expandedBounds: Rect, visibleViewportRect: Rect?): Boolean {
        if (visibleViewportRect == null) return true
        return expandedBounds.overlaps(visibleViewportRect)
    }

    /**
     * Walks backward through [effects] from the viewport-clamped final output ROI to compute
     * the minimal upstream input ROI required by every stage in the DAG.
     *
     * For backdrop-sampling effects (Glass Morphism / Reeded Glass), the upstream ROI is expanded
     * by `3 * sigma` so edge sampling captures real backdrop pixels without dark edge bleeding,
     * then cropped back to the clean output rect.
     */
    fun computeReverseROI(
        forwardBounds: Rect,
        viewportRect: Rect?,
        artboardBounds: Rect,
        effects: List<FxEffectInstance>
    ): List<StageRoiRequirement> {
        val clampedOutput = intersectRects(
            intersectRects(forwardBounds, artboardBounds),
            viewportRect ?: artboardBounds
        )
        if (clampedOutput.isEmpty) return emptyList()

        val activeEffects = effects.filter { it.enabled && it.intensity > 0.001f }
        if (activeEffects.isEmpty()) return emptyList()

        val requirements = ArrayList<StageRoiRequirement>(activeEffects.size)
        var currentNeeded = clampedOutput

        for (i in activeEffects.indices.reversed()) {
            val fx = activeEffects[i]
            val exp = computeEffectExpansion(fx)
            val isBackdrop = fx.typeId == "glass_morphism" ||
                fx.typeId == "reeded_glass" ||
                fx.typeId == "backdrop_blur" ||
                fx.typeId == "frosted_glass"

            val upstreamNeeded = Rect(
                left = floor((currentNeeded.left - exp.padLeft).coerceAtLeast(if (isBackdrop) 0f else forwardBounds.left)),
                top = floor((currentNeeded.top - exp.padTop).coerceAtLeast(if (isBackdrop) 0f else forwardBounds.top)),
                right = ceil((currentNeeded.right + exp.padRight).coerceAtMost(if (isBackdrop) artboardBounds.right else forwardBounds.right)),
                bottom = ceil((currentNeeded.bottom + exp.padBottom).coerceAtMost(if (isBackdrop) artboardBounds.bottom else forwardBounds.bottom))
            )
            requirements.add(
                StageRoiRequirement(
                    stageIndex = i,
                    effectId = fx.typeId,
                    inputRoi = upstreamNeeded,
                    outputRoi = currentNeeded,
                    isBackdropSampling = isBackdrop
                )
            )
            currentNeeded = upstreamNeeded
        }
        requirements.reverse()
        return requirements
    }

    /**
     * Computes transparent-zero decal halo padding needed around a standalone blurred layer
     * so Gaussian/Kawase kernels never clamp against opaque border pixels.
     */
    fun computeDecalHaloPaddingPx(effects: List<FxEffectInstance>): Int {
        var maxPad = 0f
        for (fx in effects) {
            val exp = computeEffectExpansion(fx)
            maxPad = max(maxPad, exp.maxPad)
        }
        return ceil(maxPad).toInt().coerceIn(0, 384)
    }

    /**
     * Returns an unrotated axis-aligned local-space bounding box for filtering rotated layers
     * before applying the final affine rotation/scale transform on screen.
     */
    fun computeUnrotatedLocalFilterBounds(
        localWidth: Float,
        localHeight: Float,
        effects: List<FxEffectInstance>
    ): Rect {
        val pad = computeDecalHaloPaddingPx(effects).toFloat()
        return Rect(
            left = -pad,
            top = -pad,
            right = localWidth.coerceAtLeast(1f) + pad,
            bottom = localHeight.coerceAtLeast(1f) + pad
        )
    }

    private fun intersectRects(a: Rect, b: Rect): Rect {
        val l = max(a.left, b.left)
        val t = max(a.top, b.top)
        val r = min(a.right, b.right)
        val bt = min(a.bottom, b.bottom)
        return if (r <= l || bt <= t) Rect.Zero else Rect(l, t, r, bt)
    }
}
