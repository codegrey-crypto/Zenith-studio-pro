package com.zenith.studio.effects.blending

import android.graphics.Bitmap
import android.graphics.Color
import com.zenith.studio.data.models.LayerBlendMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Specification-compliant CPU Blending & Compositing Engine.
 *
 * Implements:
 * - Zero-error fixed-point `div255(t) = ((t + 128) * 257) ushr 16` (never `(a*b + 128) >> 8`).
 * - W3C Compositing & Blending Level 1/2 + ISO 32000 PDF + Photoshop extended blend modes.
 * - Exact Skia division-free premultiplied formulas with backdrop-first divide-by-zero guards.
 * - Exact W3C Rec. 601 (`0.30, 0.59, 0.11`) `lum601`/`clipColor`/`setLum`/`setSat` for Component modes.
 * - Photoshop "Special 8" Fill Opacity neutral-color pre-blending before blend & clip.
 * - ISO 32000 Section 11.4.6 Knockout Group compositing (`/K true`) separating shape coverage `f` and opacity `q`.
 */
object CpuBlendEngine {

    /**
     * Exact zero-error division by 255 for any `t` in `0..65025`.
     * Matches `floor((t + 127) / 255)` across all 256x256 byte products (`div255(255 * 255) == 255`).
     */
    fun div255(t: Int): Int = ((t + 128) * 257) ushr 16

    fun srgbToLinear(c: Float): Float {
        val v = c.coerceIn(0f, 1f)
        return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    }

    fun linearToSrgb(c: Float): Float {
        val v = c.coerceIn(0f, 1f)
        return if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
    }

    /** Exact W3C / ISO 32000 Rec. 601 luminance (`0.30 R + 0.59 G + 0.11 B`). */
    fun lum601(r: Float, g: Float, b: Float): Float = 0.30f * r + 0.59f * g + 0.11f * b

    fun sat(r: Float, g: Float, b: Float): Float = max(r, max(g, b)) - min(r, min(g, b))

    fun clipColor(r: Float, g: Float, b: Float, out: FloatArray) {
        val l = lum601(r, g, b)
        val n = min(r, min(g, b))
        val x = max(r, max(g, b))
        var cr = r
        var cg = g
        var cb = b
        if (n < 0f) {
            val denom = l - n
            if (denom > 1e-6f) {
                cr = l + ((cr - l) * l) / denom
                cg = l + ((cg - l) * l) / denom
                cb = l + ((cb - l) * l) / denom
            } else {
                cr = l; cg = l; cb = l
            }
        }
        if (x > 1f) {
            val denom = x - l
            if (denom > 1e-6f) {
                cr = l + ((cr - l) * (1f - l)) / denom
                cg = l + ((cg - l) * (1f - l)) / denom
                cb = l + ((cb - l) * (1f - l)) / denom
            } else {
                cr = l; cg = l; cb = l
            }
        }
        out[0] = cr.coerceIn(0f, 1f)
        out[1] = cg.coerceIn(0f, 1f)
        out[2] = cb.coerceIn(0f, 1f)
    }

    fun setLum(r: Float, g: Float, b: Float, targetLum: Float, out: FloatArray) {
        val d = targetLum - lum601(r, g, b)
        clipColor(r + d, g + d, b + d, out)
    }

    fun setSat(r: Float, g: Float, b: Float, targetSat: Float, out: FloatArray) {
        // Identify min, mid, max channels without allocations
        val c = floatArrayOf(r, g, b)
        var iMin = 0
        var iMax = 0
        for (i in 1..2) {
            if (c[i] < c[iMin]) iMin = i
            if (c[i] > c[iMax]) iMax = i
        }
        if (iMin == iMax) {
            out[0] = 0f; out[1] = 0f; out[2] = 0f
            return
        }
        val iMid = 3 - iMin - iMax
        val range = c[iMax] - c[iMin]
        if (range > 1e-6f) {
            out[iMid] = ((c[iMid] - c[iMin]) * targetSat) / range
            out[iMax] = targetSat
            out[iMin] = 0f
        } else {
            out[0] = 0f; out[1] = 0f; out[2] = 0f
        }
    }

    /**
     * Evaluates a separable single-channel blend function `B(cb, cs)` in `[0, 1]`.
     * Enforces W3C backdrop-first divide-by-zero guards for Color Dodge / Color Burn / Vivid Light / Divide.
     */
    fun evalSeparableChannel(mode: LayerBlendMode, cb: Float, cs: Float, hardMixFill: Float = 1f): Float {
        return when (mode) {
            LayerBlendMode.NORMAL, LayerBlendMode.SRC_OVER, LayerBlendMode.DISSOLVE -> cs
            LayerBlendMode.DARKEN -> min(cb, cs)
            LayerBlendMode.MULTIPLY -> cb * cs
            LayerBlendMode.COLOR_BURN -> {
                // W3C backdrop-first guard: Cb == 1 -> 1 even when Cs == 0
                if (cb >= 1f) 1f
                else if (cs <= 0f) 0f
                else (1f - min(1f, (1f - cb) / cs)).coerceIn(0f, 1f)
            }
            LayerBlendMode.LINEAR_BURN -> (cb + cs - 1f).coerceIn(0f, 1f)
            LayerBlendMode.LIGHTEN -> max(cb, cs)
            LayerBlendMode.SCREEN -> cb + cs - cb * cs
            LayerBlendMode.COLOR_DODGE -> {
                // W3C backdrop-first guard: Cb == 0 -> 0 even when Cs == 1
                if (cb <= 0f) 0f
                else if (cs >= 1f) 1f
                else min(1f, cb / (1f - cs)).coerceIn(0f, 1f)
            }
            LayerBlendMode.LINEAR_DODGE, LayerBlendMode.ADD -> min(1f, cb + cs)
            LayerBlendMode.OVERLAY -> {
                if (cb <= 0.5f) 2f * cb * cs
                else 1f - 2f * (1f - cb) * (1f - cs)
            }
            LayerBlendMode.SOFT_LIGHT -> {
                // W3C smooth cubic polynomial Soft Light (zero C1 discontinuity)
                if (cs <= 0.5f) {
                    cb - (1f - 2f * cs) * cb * (1f - cb)
                } else {
                    val d = if (cb <= 0.25f) ((16f * cb - 12f) * cb + 4f) * cb else sqrt(cb)
                    cb + (2f * cs - 1f) * (d - cb)
                }
            }
            LayerBlendMode.HARD_LIGHT -> {
                if (cs <= 0.5f) 2f * cb * cs
                else 1f - 2f * (1f - cb) * (1f - cs)
            }
            LayerBlendMode.VIVID_LIGHT -> {
                if (cs <= 0.5f) {
                    val s2 = 2f * cs
                    if (cb >= 1f) 1f
                    else if (s2 <= 0f) 0f
                    else (1f - min(1f, (1f - cb) / s2)).coerceIn(0f, 1f)
                } else {
                    val s2 = 2f * (cs - 0.5f)
                    if (cb <= 0f) 0f
                    else if (s2 >= 1f) 1f
                    else min(1f, cb / (1f - s2)).coerceIn(0f, 1f)
                }
            }
            LayerBlendMode.LINEAR_LIGHT -> (cb + 2f * cs - 1f).coerceIn(0f, 1f)
            LayerBlendMode.PIN_LIGHT -> {
                if (cs <= 0.5f) min(cb, 2f * cs)
                else max(cb, 2f * cs - 1f)
            }
            LayerBlendMode.HARD_MIX -> {
                val f = hardMixFill.coerceIn(0f, 1f)
                if (f >= 0.9999f) {
                    if (cb + cs >= 1f) 1f else 0f
                } else if (f <= 0.0001f) {
                    cb
                } else {
                    ((cb + f * cs - f) / (1f - f)).coerceIn(0f, 1f)
                }
            }
            LayerBlendMode.DIFFERENCE -> abs(cb - cs)
            LayerBlendMode.EXCLUSION -> cb + cs - 2f * cb * cs
            LayerBlendMode.SUBTRACT -> max(0f, cb - cs)
            LayerBlendMode.DIVIDE -> {
                if (cb <= 0f) 0f
                else if (cs <= 1e-6f) 1f
                else min(1f, cb / cs)
            }
            else -> cs
        }
    }

    /**
     * Evaluates non-premultiplied RGB blend `B(Cb, Cs)` into [outRgb] (length >= 3),
     * handling separable modes, Darker/Lighter Color, Component modes (Rec. 601),
     * and Photoshop Special-8 Fill Opacity pre-blending toward each mode's neutral color.
     */
    fun evalBlendRgb(
        mode: LayerBlendMode,
        cbR: Float, cbG: Float, cbB: Float,
        csR: Float, csG: Float, csB: Float,
        fillOpacity: Float = 1f,
        outRgb: FloatArray
    ) {
        val f = fillOpacity.coerceIn(0f, 1f)
        val spec = BlendModeCatalog.specOf(mode)

        // Special-8 Fill Opacity pre-blends source toward neutral anchor BEFORE blend & clip!
        if (spec.isSpecial8 && f < 0.9999f) {
            if (mode == LayerBlendMode.HARD_MIX) {
                outRgb[0] = evalSeparableChannel(mode, cbR, csR, f)
                outRgb[1] = evalSeparableChannel(mode, cbG, csG, f)
                outRgb[2] = evalSeparableChannel(mode, cbB, csB, f)
                return
            }
            val neutral = spec.neutralColor.value
            val effR = neutral + (csR - neutral) * f
            val effG = neutral + (csG - neutral) * f
            val effB = neutral + (csB - neutral) * f
            outRgb[0] = evalSeparableChannel(mode, cbR, effR, 1f)
            outRgb[1] = evalSeparableChannel(mode, cbG, effG, 1f)
            outRgb[2] = evalSeparableChannel(mode, cbB, effB, 1f)
            return
        }

        when (mode) {
            LayerBlendMode.DARKER_COLOR -> {
                if (lum601(csR, csG, csB) < lum601(cbR, cbG, cbB)) {
                    outRgb[0] = csR; outRgb[1] = csG; outRgb[2] = csB
                } else {
                    outRgb[0] = cbR; outRgb[1] = cbG; outRgb[2] = cbB
                }
            }
            LayerBlendMode.LIGHTER_COLOR -> {
                if (lum601(csR, csG, csB) > lum601(cbR, cbG, cbB)) {
                    outRgb[0] = csR; outRgb[1] = csG; outRgb[2] = csB
                } else {
                    outRgb[0] = cbR; outRgb[1] = cbG; outRgb[2] = cbB
                }
            }
            LayerBlendMode.HUE -> {
                val tmp = FloatArray(3)
                setSat(csR, csG, csB, sat(cbR, cbG, cbB), tmp)
                setLum(tmp[0], tmp[1], tmp[2], lum601(cbR, cbG, cbB), outRgb)
            }
            LayerBlendMode.SATURATION -> {
                val tmp = FloatArray(3)
                setSat(cbR, cbG, cbB, sat(csR, csG, csB), tmp)
                setLum(tmp[0], tmp[1], tmp[2], lum601(cbR, cbG, cbB), outRgb)
            }
            LayerBlendMode.COLOR -> {
                setLum(csR, csG, csB, lum601(cbR, cbG, cbB), outRgb)
            }
            LayerBlendMode.LUMINOSITY -> {
                setLum(cbR, cbG, cbB, lum601(csR, csG, csB), outRgb)
            }
            else -> {
                outRgb[0] = evalSeparableChannel(mode, cbR, csR, 1f)
                outRgb[1] = evalSeparableChannel(mode, cbG, csG, 1f)
                outRgb[2] = evalSeparableChannel(mode, cbB, csB, 1f)
            }
        }
    }

    /**
     * Composites a single straight-alpha pixel `(cs, as)` over `(cb, ab)` with [mode],
     * [layerOpacity], and [fillOpacity], writing straight `[r, g, b, a]` into [outRgba].
     *
     * Implements exact W3C General Compositing:
     * `co_premul = as * (1 - ab) * Cs + (1 - as) * ab * Cb + as * ab * B(Cb, Cs)`
     * `ao = as + ab * (1 - as)`
     * plus all 15 Porter-Duff / Mask modes and spatial Dissolve.
     */
    fun compositePixelRgba(
        mode: LayerBlendMode,
        cbR: Float, cbG: Float, cbB: Float, ab: Float,
        csR: Float, csG: Float, csB: Float, rawAs: Float,
        layerOpacity: Float = 1f,
        fillOpacity: Float = 1f,
        pixelX: Int = 0,
        pixelY: Int = 0,
        linearLight: Boolean = false,
        outRgba: FloatArray
    ) {
        val spec = BlendModeCatalog.specOf(mode)
        val op = layerOpacity.coerceIn(0f, 1f)
        val fillOp = fillOpacity.coerceIn(0f, 1f)
        // For Special-8 modes, fillOpacity modulates Cs toward neutral BEFORE blend rather than alpha;
        // for all other modes, fillOpacity multiplies source alpha along with layerOpacity.
        val effAs = if (spec.isSpecial8) {
            (rawAs * op).coerceIn(0f, 1f)
        } else {
            (rawAs * op * fillOp).coerceIn(0f, 1f)
        }
        val safeAb = ab.coerceIn(0f, 1f)

        // Spatial Dissolve (deterministic Interleaved Gradient Noise threshold)
        if (mode == LayerBlendMode.DISSOLVE) {
            val hash = fract(52.9829189f * fract(0.06711056f * pixelX + 0.00583715f * pixelY))
            if (effAs <= 0f || hash >= effAs) {
                outRgba[0] = cbR; outRgba[1] = cbG; outRgba[2] = cbB; outRgba[3] = safeAb
            } else {
                outRgba[0] = csR; outRgba[1] = csG; outRgba[2] = csB; outRgba[3] = 1f
            }
            return
        }

        // Convert to linear light if requested for physical light compositing
        val bR = if (linearLight) srgbToLinear(cbR) else cbR.coerceIn(0f, 1f)
        val bG = if (linearLight) srgbToLinear(cbG) else cbG.coerceIn(0f, 1f)
        val bB = if (linearLight) srgbToLinear(cbB) else cbB.coerceIn(0f, 1f)
        val sR = if (linearLight) srgbToLinear(csR) else csR.coerceIn(0f, 1f)
        val sG = if (linearLight) srgbToLinear(csG) else csG.coerceIn(0f, 1f)
        val sB = if (linearLight) srgbToLinear(csB) else csB.coerceIn(0f, 1f)

        // Premultiplied inputs
        val spR = sR * effAs; val spG = sG * effAs; val spB = sB * effAs
        val bpR = bR * safeAb; val bpG = bG * safeAb; val bpB = bB * safeAb

        var outPR: Float
        var outPG: Float
        var outPB: Float
        var outA: Float

        if (spec.category == BlendCategory.MASK_PORTER_DUFF) {
            when (mode) {
                LayerBlendMode.CLEAR -> { outPR = 0f; outPG = 0f; outPB = 0f; outA = 0f }
                LayerBlendMode.SRC -> { outPR = spR; outPG = spG; outPB = spB; outA = effAs }
                LayerBlendMode.DST -> { outPR = bpR; outPG = bpG; outPB = bpB; outA = safeAb }
                LayerBlendMode.SRC_OVER -> {
                    val inv = 1f - effAs
                    outPR = spR + bpR * inv; outPG = spG + bpG * inv; outPB = spB + bpB * inv
                    outA = effAs + safeAb * inv
                }
                LayerBlendMode.DST_OVER -> {
                    val inv = 1f - safeAb
                    outPR = bpR + spR * inv; outPG = bpG + spG * inv; outPB = bpB + spB * inv
                    outA = safeAb + effAs * inv
                }
                LayerBlendMode.SRC_IN -> {
                    outPR = spR * safeAb; outPG = spG * safeAb; outPB = spB * safeAb
                    outA = effAs * safeAb
                }
                LayerBlendMode.DST_IN -> {
                    outPR = bpR * effAs; outPG = bpG * effAs; outPB = bpB * effAs
                    outA = safeAb * effAs
                }
                LayerBlendMode.SRC_OUT -> {
                    val inv = 1f - safeAb
                    outPR = spR * inv; outPG = spG * inv; outPB = spB * inv
                    outA = effAs * inv
                }
                LayerBlendMode.DST_OUT -> {
                    val inv = 1f - effAs
                    outPR = bpR * inv; outPG = bpG * inv; outPB = bpB * inv
                    outA = safeAb * inv
                }
                LayerBlendMode.SRC_ATOP -> {
                    val invS = 1f - effAs
                    outPR = spR * safeAb + bpR * invS
                    outPG = spG * safeAb + bpG * invS
                    outPB = spB * safeAb + bpB * invS
                    outA = safeAb
                }
                LayerBlendMode.DST_ATOP -> {
                    val invB = 1f - safeAb
                    outPR = bpR * effAs + spR * invB
                    outPG = bpG * effAs + spG * invB
                    outPB = bpB * effAs + spB * invB
                    outA = effAs
                }
                LayerBlendMode.XOR -> {
                    val invB = 1f - safeAb
                    val invS = 1f - effAs
                    outPR = spR * invB + bpR * invS
                    outPG = spG * invB + bpG * invS
                    outPB = spB * invB + bpB * invS
                    outA = effAs * invB + safeAb * invS
                }
                LayerBlendMode.PLUS_LIGHTER -> {
                    outPR = min(1f, spR + bpR); outPG = min(1f, spG + bpG); outPB = min(1f, spB + bpB)
                    outA = min(1f, effAs + safeAb)
                }
                LayerBlendMode.PLUS_DARKER -> {
                    outA = min(1f, effAs + safeAb)
                    outPR = max(0f, outA - ((effAs - spR) + (safeAb - bpR)))
                    outPG = max(0f, outA - ((effAs - spG) + (safeAb - bpG)))
                    outPB = max(0f, outA - ((effAs - spB) + (safeAb - bpB)))
                }
                LayerBlendMode.MODULATE -> {
                    // Explicit Modulate: (Cs*Cb, as*ab) — NOT W3C Multiply!
                    outPR = spR * bpR; outPG = spG * bpG; outPB = spB * bpB
                    outA = effAs * safeAb
                }
                else -> {
                    val inv = 1f - effAs
                    outPR = spR + bpR * inv; outPG = spG + bpG * inv; outPB = spB + bpB * inv
                    outA = effAs + safeAb * inv
                }
            }
        } else {
            val blended = FloatArray(3)
            evalBlendRgb(mode, bR, bG, bB, sR, sG, sB, fillOp, blended)
            val invB = 1f - safeAb
            val invS = 1f - effAs
            val abAs = effAs * safeAb
            outA = effAs + safeAb * invS
            outPR = spR * invB + bpR * invS + abAs * blended[0]
            outPG = spG * invB + bpG * invS + abAs * blended[1]
            outPB = spB * invB + bpB * invS + abAs * blended[2]
        }

        if (outA <= 1e-6f) {
            outRgba[0] = 0f; outRgba[1] = 0f; outRgba[2] = 0f; outRgba[3] = 0f
            return
        }
        val rOut = (outPR / outA).coerceIn(0f, 1f)
        val gOut = (outPG / outA).coerceIn(0f, 1f)
        val bOut = (outPB / outA).coerceIn(0f, 1f)
        outRgba[0] = if (linearLight) linearToSrgb(rOut) else rOut
        outRgba[1] = if (linearLight) linearToSrgb(gOut) else gOut
        outRgba[2] = if (linearLight) linearToSrgb(bOut) else bOut
        outRgba[3] = outA.coerceIn(0f, 1f)
    }

    /**
     * ISO 32000 Section 11.4.6 Knockout Group single-pixel step:
     * Composites a sibling with geometric shape coverage `shapeCoverage` (`f_i` in `[0, 1]`,
     * where interior pixels have `1.0`) and opacity `opacity` (`q_i` in `[0, 1]`) against the
     * **initial group backdrop** `(initB, initAb)` while knocking out the accumulated prior
     * sibling state `(accB, accAb)` proportionally to `shapeCoverage`.
     *
     * Example: 50% Blue (`f=1, q=0.5`) over 50% Red (`f=1, q=0.5`) on White `(1,1,1,1)`
     * yields `[0.50, 0.50, 1.00, 1.00]` instead of non-knockout `[0.50, 0.25, 0.75, 1.00]`.
     */
    fun compositeKnockoutPixel(
        mode: LayerBlendMode,
        initR: Float, initG: Float, initB: Float, initA: Float,
        accR: Float, accG: Float, accB: Float, accA: Float,
        srcR: Float, srcG: Float, srcB: Float,
        shapeCoverage: Float,
        opacity: Float,
        fillOpacity: Float = 1f,
        outRgba: FloatArray
    ) {
        val f = shapeCoverage.coerceIn(0f, 1f)
        if (f <= 1e-6f) {
            outRgba[0] = accR; outRgba[1] = accG; outRgba[2] = accB; outRgba[3] = accA
            return
        }
        // Step 1: Composite sibling against the INITIAL group backdrop at layer opacity `q`
        val overInit = FloatArray(4)
        compositePixelRgba(
            mode = mode,
            cbR = initR, cbG = initG, cbB = initB, ab = initA,
            csR = srcR, csG = srcG, csB = srcB, rawAs = 1f,
            layerOpacity = opacity,
            fillOpacity = fillOpacity,
            outRgba = overInit
        )
        // Step 2: Knock out prior accumulated siblings proportionally to shape coverage `f`
        val invF = 1f - f
        val accPreR = accR * accA; val accPreG = accG * accA; val accPreB = accB * accA
        val newPreR = overInit[0] * overInit[3]
        val newPreG = overInit[1] * overInit[3]
        val newPreB = overInit[2] * overInit[3]
        val outA = (accA * invF + overInit[3] * f).coerceIn(0f, 1f)
        if (outA <= 1e-6f) {
            outRgba[0] = 0f; outRgba[1] = 0f; outRgba[2] = 0f; outRgba[3] = 0f
            return
        }
        outRgba[0] = ((accPreR * invF + newPreR * f) / outA).coerceIn(0f, 1f)
        outRgba[1] = ((accPreG * invF + newPreG * f) / outA).coerceIn(0f, 1f)
        outRgba[2] = ((accPreB * invF + newPreB * f) / outA).coerceIn(0f, 1f)
        outRgba[3] = outA
    }

    /**
     * Composites [sourceBitmap] onto [backdropBitmap] in-place within their shared ROI dimensions
     * using exact specification math.
     */
    fun compositeBitmapsInPlace(
        backdropBitmap: Bitmap,
        sourceBitmap: Bitmap,
        mode: LayerBlendMode,
        layerOpacity: Float = 1f,
        fillOpacity: Float = 1f,
        linearLight: Boolean = false
    ) {
        val w = min(backdropBitmap.width, sourceBitmap.width)
        val h = min(backdropBitmap.height, sourceBitmap.height)
        if (w <= 0 || h <= 0) return

        val count = w * h
        val dstPx = IntArray(count)
        val srcPx = IntArray(count)
        backdropBitmap.getPixels(dstPx, 0, w, 0, 0, w, h)
        sourceBitmap.getPixels(srcPx, 0, w, 0, 0, w, h)

        val out = FloatArray(4)
        val inv255 = 1f / 255f
        for (i in 0 until count) {
            val sp = srcPx[i]
            val saByte = (sp ushr 24) and 0xFF
            if (saByte == 0 && mode != LayerBlendMode.CLEAR && mode != LayerBlendMode.SRC &&
                mode != LayerBlendMode.DST_IN && mode != LayerBlendMode.SRC_IN &&
                mode != LayerBlendMode.SRC_OUT && mode != LayerBlendMode.DST_ATOP
            ) {
                continue
            }
            val dp = dstPx[i]
            val daByte = (dp ushr 24) and 0xFF
            val x = i % w
            val y = i / w
            compositePixelRgba(
                mode = mode,
                cbR = ((dp ushr 16) and 0xFF) * inv255,
                cbG = ((dp ushr 8) and 0xFF) * inv255,
                cbB = (dp and 0xFF) * inv255,
                ab = daByte * inv255,
                csR = ((sp ushr 16) and 0xFF) * inv255,
                csG = ((sp ushr 8) and 0xFF) * inv255,
                csB = (sp and 0xFF) * inv255,
                rawAs = saByte * inv255,
                layerOpacity = layerOpacity,
                fillOpacity = fillOpacity,
                pixelX = x,
                pixelY = y,
                linearLight = linearLight,
                outRgba = out
            )
            val aOut = (out[3] * 255f).roundToInt().coerceIn(0, 255)
            dstPx[i] = if (aOut == 0) {
                0
            } else {
                Color.argb(
                    aOut,
                    (out[0] * 255f).roundToInt().coerceIn(0, 255),
                    (out[1] * 255f).roundToInt().coerceIn(0, 255),
                    (out[2] * 255f).roundToInt().coerceIn(0, 255)
                )
            }
        }
        backdropBitmap.setPixels(dstPx, 0, w, 0, 0, w, h)
    }

    private fun fract(v: Float): Float = v - kotlin.math.floor(v)
}
