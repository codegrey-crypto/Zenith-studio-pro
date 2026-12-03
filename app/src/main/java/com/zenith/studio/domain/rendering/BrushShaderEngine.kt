package com.zenith.studio.domain.rendering

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.zenith.studio.data.models.Vec2
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Module 8: Continuous Directional, Paper-Grain, Impasto & Wet-Edge Brush Shader Engine.
 *
 * Replaces sparse circular dab stamping with:
 * 1. Continuous sub-pixel Catmull-Rom arc-length interpolation (`spacingFactor = 0.03f..0.09f`)
 *    with tangent rotation `theta = atan2(dy, dx)`.
 * 2. World-space 2D Simplex / FBM paper-tooth noise modulation (`paperGrainScale`, `paperGrainContrast`)
 *    so Chalk (#14), Crayon (#11), Pastel (#10), Charcoal (#13), Pencil (#2), Sponge (#15),
 *    Grunge (#17), and Noise Brush (#18) render continuous, authentic dry-media strokes.
 * 3. Multi-filament bristle impasto with wet color pickup and specular edge ridges for
 *    Oil Paint (#7), Acrylic (#8), and Gouache (#9).
 * 4. Translucent pigment core + organic darkened wet-edge ring diffusion (`waterEdgeIntensity`)
 *    for Watercolor (#6) and Ink Wash (#12).
 * 5. Crisp constant-width anti-aliased spline tube (`spacing <= 0.03f`) for Technical Pen (#3)
 *    and continuous variable-density stipple cluster ribbon for Stipple (#16).
 */
object BrushShaderEngine {

    private const val GRAIN_STAMP_DIM = 96
    private val dryMediaStampCache = object : LruCache<Int, ImageBitmap>(24) {}

    /**
     * World-space 2D Value/Simplex FBM noise in [0..1] for authentic paper tooth modulation.
     */
    fun evalWorldPaperToothNoise(worldX: Float, worldY: Float, scale: Float): Float {
        val sx = worldX * scale
        val sy = worldY * scale
        val n1 = smoothNoise2D(sx, sy)
        val n2 = smoothNoise2D(sx * 2.17f + 19.3f, sy * 2.17f - 11.7f)
        val n3 = smoothNoise2D(sx * 4.53f - 7.1f, sy * 4.53f + 23.9f)
        return (n1 * 0.52f + n2 * 0.31f + n3 * 0.17f).coerceIn(0f, 1f)
    }

    private fun smoothNoise2D(x: Float, y: Float): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - floor(x)
        val fy = y - floor(y)
        val u = fx * fx * (3f - 2f * fx)
        val v = fy * fy * (3f - 2f * fy)

        val a = hash2D(ix, iy)
        val b = hash2D(ix + 1, iy)
        val c = hash2D(ix, iy + 1)
        val d = hash2D(ix + 1, iy + 1)

        val x1 = a + u * (b - a)
        val x2 = c + u * (d - c)
        return x1 + v * (x2 - x1)
    }

    private fun hash2D(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0x7FFFFFFF).toFloat() / Int.MAX_VALUE.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Pre-bakes a high-resolution anisotropic / fibrous dry-media tip stamp texture with organic
     * edge breakup and internal tooth voids so oriented stamping along the stroke tangent
     * forms a seamless, continuous dry-media ribbon with zero visible circles.
     */
    private fun getOrBakeDryMediaTipStamp(presetId: Int, contrast: Float, aspectRatio: Float): ImageBitmap {
        val key = (presetId shl 16) or ((contrast * 100f).roundToInt() shl 8) or (aspectRatio * 50f).roundToInt()
        synchronized(dryMediaStampCache) {
            dryMediaStampCache.get(key)?.let { return it }
        }

        val bmp = Bitmap.createBitmap(GRAIN_STAMP_DIM, GRAIN_STAMP_DIM, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(GRAIN_STAMP_DIM * GRAIN_STAMP_DIM)
        val half = GRAIN_STAMP_DIM * 0.5f
        val invAspect = (1f / aspectRatio.coerceIn(0.45f, 1.8f))

        for (py in 0 until GRAIN_STAMP_DIM) {
            val ny = ((py - half) / half) * invAspect
            for (px in 0 until GRAIN_STAMP_DIM) {
                val nx = (px - half) / half
                val radialSq = nx * nx + ny * ny
                if (radialSq >= 1f) {
                    pixels[py * GRAIN_STAMP_DIM + px] = 0
                    continue
                }
                val radialDist = sqrt(radialSq)
                val baseFalloff = (1f - radialDist * radialDist).coerceIn(0f, 1f)
                val tooth = evalWorldPaperToothNoise(
                    worldX = px.toFloat() + presetId * 37f,
                    worldY = py.toFloat() + presetId * 53f,
                    scale = 0.24f
                )
                val microGrain = hash2D(px + presetId * 131, py + presetId * 197)
                val combined = (tooth * 0.65f + microGrain * 0.35f)
                val threshold = (1f - baseFalloff) * (0.45f + contrast * 0.42f)
                val alpha01 = ((combined - threshold) / (1f - threshold).coerceAtLeast(0.15f)).coerceIn(0f, 1f)
                val alphaByte = (alpha01 * baseFalloff * 255f).roundToInt().coerceIn(0, 255)
                pixels[py * GRAIN_STAMP_DIM + px] = (alphaByte shl 24) or 0x00FFFFFF
            }
        }
        bmp.setPixels(pixels, 0, GRAIN_STAMP_DIM, 0, 0, GRAIN_STAMP_DIM, GRAIN_STAMP_DIM)
        val image = bmp.asImageBitmap()
        synchronized(dryMediaStampCache) {
            dryMediaStampCache.put(key, image)
        }
        return image
    }

    /**
     * 1. Dry Media & Paper-Tooth Shader:
     *    - #2 Pencil, #10 Pastel, #11 Crayon, #13 Charcoal, #14 Chalk, #15 Sponge, #17 Grunge, #18 Noise Brush
     *    Uses continuous sub-pixel spacing (`0.055f..0.085f`), tangent rotation `theta = atan2(dy, dx)`,
     *    and world-space paper-tooth noise modulation so strokes never degrade into spaced-out circles.
     */
    fun DrawScope.drawDryMediaPaperGrainStroke(
        pts: List<Vec2>,
        presetId: Int,
        strokeWidth: Float,
        color: Color,
        smoothness: Float,
        enableEndTaper: Boolean
    ) {
        val radius = (strokeWidth * 0.5f).coerceAtLeast(1.5f)
        // Continuous core ribbon underneath so the stroke body is 100% cohesive
        val coreAlpha = when (presetId) {
            2 -> 0.58f   // Pencil: crisp graphite core
            10 -> 0.46f  // Pastel: soft powdery core
            11 -> 0.54f  // Crayon: waxy core
            13 -> 0.50f  // Charcoal: rich velvety core
            14 -> 0.42f  // Chalk: dusty core
            15 -> 0.24f  // Sponge: porous core
            else -> 0.38f
        }
        FreehandRibbonAndDispersionRenderer.run {
            drawVelocityTaperedStroke(
                pts = pts,
                baseWidth = strokeWidth * (if (presetId == 2) 0.85f else 0.92f),
                color = color.copy(alpha = (color.alpha * coreAlpha).coerceIn(0.03f, 0.92f)),
                smoothness = smoothness,
                enableEndTaper = enableEndTaper
            )
        }

        // Dense arc-length sampling (spacing = 0.06f..0.085f of radius -> zero circle stepping)
        val spacingFactor = when (presetId) {
            2 -> 0.055f  // Pencil
            11 -> 0.065f // Crayon
            14 -> 0.068f // Chalk
            10 -> 0.070f // Pastel
            13 -> 0.065f // Charcoal
            else -> 0.085f
        }
        val contrast = when (presetId) {
            11 -> 0.88f // Crayon: high wax/paper tooth contrast
            14 -> 0.82f // Chalk: high dusty contrast
            13 -> 0.78f // Charcoal
            10 -> 0.72f // Pastel
            2 -> 0.65f  // Pencil
            else -> 0.80f
        }
        val aspect = when (presetId) {
            13, 14 -> 0.72f // Directional broad-edge chalk/charcoal stick
            11, 10 -> 0.82f
            else -> 0.92f
        }

        val stampImg = getOrBakeDryMediaTipStamp(presetId, contrast, aspect)
        val samples = FreehandSplineMath.sampleSplineByArcLength(
            points = pts,
            brushRadius = radius,
            spacingFactor = spacingFactor,
            smoothness = smoothness
        )

        val grainScale = when (presetId) {
            2 -> 0.22f
            11 -> 0.16f
            14 -> 0.15f
            else -> 0.14f
        }

        for (s in samples) {
            val tooth = evalWorldPaperToothNoise(s.x, s.y, grainScale)
            val pressureSim = (0.72f + 0.28f * exp(-s.velocityPxPerStep * 0.02f)).coerceIn(0.35f, 1f)
            val grainGate = ((tooth * pressureSim - (1f - contrast) * 0.32f) / contrast.coerceAtLeast(0.25f))
                .coerceIn(0.08f, 1f)

            val dabAlpha = (color.alpha * 0.34f * grainGate).coerceIn(0.02f, 0.85f)
            val jitter = (hash2D(s.sampleIndex * 31, presetId * 17) - 0.5f) * radius * 0.16f
            val nx = -s.tangentY * jitter
            val ny = s.tangentX * jitter
            val cx = s.x + nx
            val cy = s.y + ny
            val dabRadius = (radius * (0.94f + 0.16f * tooth)).coerceAtLeast(2f)
            val dstDim = (dabRadius * 2f).roundToInt().coerceAtLeast(2)
            val angleDeg = Math.toDegrees(atan2(s.tangentY.toDouble(), s.tangentX.toDouble())).toFloat()

            withTransform({
                rotate(degrees = angleDeg, pivot = Offset(cx, cy))
            }) {
                drawImage(
                    image = stampImg,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(stampImg.width, stampImg.height),
                    dstOffset = IntOffset((cx - dabRadius).roundToInt(), (cy - dabRadius).roundToInt()),
                    dstSize = IntSize(dstDim, dstDim),
                    colorFilter = ColorFilter.tint(color.copy(alpha = dabAlpha))
                )
            }
        }
    }

    /**
     * 2. Wet Paint & Bristle Impasto Shader:
     *    - #7 Oil Paint, #8 Acrylic, #9 Gouache
     *    Renders a rich directional bristle ribbon with multi-filament impasto ridges,
     *    specular wet edge highlights, and subtle color mixing along the stroke tangent.
     */
    fun DrawScope.drawBristleImpastoStroke(
        pts: List<Vec2>,
        presetId: Int,
        strokeWidth: Float,
        color: Color,
        smoothness: Float,
        enableEndTaper: Boolean
    ) {
        val radius = (strokeWidth * 0.5f).coerceAtLeast(2f)
        // Base pigment body
        FreehandRibbonAndDispersionRenderer.run {
            drawVelocityTaperedStroke(
                pts = pts,
                baseWidth = strokeWidth,
                color = color,
                smoothness = smoothness,
                enableEndTaper = enableEndTaper
            )
        }

        val samples = FreehandSplineMath.sampleSplineByArcLength(
            points = pts,
            brushRadius = radius,
            spacingFactor = 0.05f,
            smoothness = smoothness
        )
        if (samples.size < 2) return

        // Multi-filament bristle grooves & impasto specular ridges
        val bristleCount = when (presetId) {
            7 -> 9 // Oil Paint: deep bristle tracks
            8 -> 7 // Acrylic: medium sleek bristle tracks
            else -> 5 // Gouache: velvety matte tracks
        }
        val impastoContrast = when (presetId) {
            7 -> 0.26f // Oil Paint
            8 -> 0.19f // Acrylic
            else -> 0.12f // Gouache
        }

        val highlightColor = Color(
            red = (color.red + (1f - color.red) * 0.38f).coerceIn(0f, 1f),
            green = (color.green + (1f - color.green) * 0.38f).coerceIn(0f, 1f),
            blue = (color.blue + (1f - color.blue) * 0.38f).coerceIn(0f, 1f),
            alpha = (color.alpha * impastoContrast).coerceIn(0.03f, 0.45f)
        )
        val grooveShadowColor = Color(
            red = (color.red * 0.65f).coerceIn(0f, 1f),
            green = (color.green * 0.65f).coerceIn(0f, 1f),
            blue = (color.blue * 0.65f).coerceIn(0f, 1f),
            alpha = (color.alpha * (impastoContrast * 0.85f)).coerceIn(0.03f, 0.38f)
        )

        val totalLen = samples.last().totalArcLength.coerceAtLeast(1f)
        val taperDist = min(strokeWidth * 2.8f, totalLen * 0.25f).coerceAtLeast(2f)

        for (b in 0 until bristleCount) {
            val normOffset = -0.82f + (1.64f * b / (bristleCount - 1).coerceAtLeast(1))
            val filamentPath = Path()
            for (i in samples.indices) {
                val s = samples[i]
                val endTaper = if (enableEndTaper) {
                    val dEnd = (totalLen - s.arcLength).coerceAtLeast(0f)
                    val t = (dEnd / taperDist).coerceIn(0f, 1f)
                    0.25f + 0.75f * (t * t * (3f - 2f * t))
                } else 1f
                val wave = sin(s.arcLength * 0.08f + b * 1.7f) * 0.04f
                val effectiveOffset = (normOffset + wave) * radius * endTaper
                val px = s.x - s.tangentY * effectiveOffset
                val py = s.y + s.tangentX * effectiveOffset
                if (i == 0) filamentPath.moveTo(px, py) else filamentPath.lineTo(px, py)
            }
            drawPath(
                path = filamentPath,
                color = if (b % 2 == 0) highlightColor else grooveShadowColor,
                style = Stroke(
                    width = (strokeWidth / (bristleCount * 1.35f)).coerceAtLeast(1.1f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }

    /**
     * 3. Watercolor & Ink Wash Wet-Edge Shader:
     *    - #6 Watercolor, #12 Ink Wash
     *    Renders a translucent inner pigment wash surrounded by a darkened organic wet-edge
     *    capillary ring (`waterEdgeIntensity`) modulated by low-frequency paper grain.
     */
    fun DrawScope.drawWetEdgeWatercolorStroke(
        pts: List<Vec2>,
        presetId: Int,
        strokeWidth: Float,
        color: Color,
        smoothness: Float
    ) {
        val radius = (strokeWidth * 0.5f).coerceAtLeast(2.5f)
        val samples = FreehandSplineMath.sampleSplineByArcLength(
            points = pts,
            brushRadius = radius,
            spacingFactor = 0.06f,
            smoothness = smoothness
        )
        if (samples.isEmpty()) return

        if (samples.size == 1) {
            val c = Offset(samples[0].x, samples[0].y)
            drawCircle(color = color.copy(alpha = color.alpha * 0.35f), radius = radius, center = c)
            drawCircle(
                color = color.copy(alpha = (color.alpha * 0.62f).coerceIn(0.05f, 0.9f)),
                radius = radius,
                center = c,
                style = Stroke(width = (radius * 0.22f).coerceAtLeast(1.5f))
            )
            return
        }

        // Build organic bleed ribbon envelope modulated by world paper tooth
        val n = samples.size
        val leftX = FloatArray(n)
        val leftY = FloatArray(n)
        val rightX = FloatArray(n)
        val rightY = FloatArray(n)

        val bleedFactor = if (presetId == 6) 0.18f else 0.12f
        for (i in 0 until n) {
            val s = samples[i]
            val paperBleed = (evalWorldPaperToothNoise(s.x, s.y, 0.045f) - 0.5f) * 2f * bleedFactor
            val rLeft = (radius * (1f + paperBleed)).coerceAtLeast(1.5f)
            val rRight = (radius * (1f - paperBleed * 0.8f)).coerceAtLeast(1.5f)
            val nx = -s.tangentY
            val ny = s.tangentX
            leftX[i] = s.x + nx * rLeft
            leftY[i] = s.y + ny * rLeft
            rightX[i] = s.x - nx * rRight
            rightY[i] = s.y - ny * rRight
        }

        val washPath = Path().apply {
            moveTo(leftX[0], leftY[0])
            for (i in 1 until n) {
                val mx = (leftX[i - 1] + leftX[i]) * 0.5f
                val my = (leftY[i - 1] + leftY[i]) * 0.5f
                quadraticTo(leftX[i - 1], leftY[i - 1], mx, my)
            }
            lineTo(leftX[n - 1], leftY[n - 1])
            lineTo(rightX[n - 1], rightY[n - 1])
            for (i in n - 2 downTo 0) {
                val mx = (rightX[i + 1] + rightX[i]) * 0.5f
                val my = (rightY[i + 1] + rightY[i]) * 0.5f
                quadraticTo(rightX[i + 1], rightY[i + 1], mx, my)
            }
            close()
        }

        // Translucent luminous interior wash
        val washAlpha = (color.alpha * (if (presetId == 6) 0.38f else 0.46f)).coerceIn(0.04f, 0.78f)
        drawPath(path = washPath, color = color.copy(alpha = washAlpha))

        // Inner soft granulation layer
        val corePath = FreehandSplineMath.buildSmoothedPath(pts, smoothness)
        drawPath(
            path = corePath,
            color = color.copy(alpha = (washAlpha * 0.55f).coerceIn(0.02f, 0.5f)),
            style = Stroke(width = strokeWidth * 0.68f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Characteristic darkened wet-edge pigment ring (capillary coffee-ring effect)
        val wetEdgeColor = Color(
            red = (color.red * 0.76f).coerceIn(0f, 1f),
            green = (color.green * 0.76f).coerceIn(0f, 1f),
            blue = (color.blue * 0.76f).coerceIn(0f, 1f),
            alpha = (color.alpha * (if (presetId == 6) 0.58f else 0.48f)).coerceIn(0.06f, 0.88f)
        )
        drawPath(
            path = washPath,
            color = wetEdgeColor,
            style = Stroke(
                width = (strokeWidth * 0.11f).coerceAtLeast(1.4f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }

    /**
     * 4. Technical Pen (#3) & Stipple Liner (#16):
     *    - Technical Pen (#3): Ultra-crisp, constant-width anti-aliased spline tube (`spacing <= 0.03f`)
     *      with zero opacity pulsing or width wobble.
     *    - Stipple (#16): Dense variable-density micro-dot stipple ribbon along the spline.
     */
    fun DrawScope.drawTechnicalPenStroke(
        pts: List<Vec2>,
        strokeWidth: Float,
        color: Color,
        smoothness: Float
    ) {
        val w = strokeWidth.coerceAtLeast(1.5f)
        if (pts.size == 1) {
            drawCircle(color = color, radius = w * 0.5f, center = Offset(pts[0].x, pts[0].y))
            return
        }
        val smoothedPath = FreehandSplineMath.buildSmoothedPath(pts, smoothness.coerceAtLeast(0.55f))
        drawPath(
            path = smoothedPath,
            color = color,
            style = Stroke(
                width = w,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }

    fun DrawScope.drawStippleClusterStroke(
        pts: List<Vec2>,
        strokeWidth: Float,
        color: Color,
        smoothness: Float
    ) {
        val radius = (strokeWidth * 0.5f).coerceAtLeast(2f)
        val samples = FreehandSplineMath.sampleSplineByArcLength(
            points = pts,
            brushRadius = radius,
            spacingFactor = 0.09f,
            smoothness = smoothness
        )
        val dotsPerStep = 7
        val baseDotR = (radius * 0.14f).coerceAtLeast(0.95f)
        for (s in samples) {
            val seedBase = s.sampleIndex * 6151 + (s.x * 19f).toInt() * 41 + (s.y * 23f).toInt() * 29
            for (d in 0 until dotsPerStep) {
                val h1 = FreehandRibbonAndDispersionRenderer.deterministicHash01(seedBase + d * 911)
                val h2 = FreehandRibbonAndDispersionRenderer.deterministicHash01(seedBase + d * 1873 + 313)
                val h3 = FreehandRibbonAndDispersionRenderer.deterministicHash01(seedBase + d * 3571 + 887)
                val angle = h1 * (Math.PI.toFloat() * 2f)
                val dist = sqrt(h2) * radius * 0.95f
                val px = s.x + cos(angle) * dist
                val py = s.y + sin(angle) * dist
                val dotR = (baseDotR * (0.65f + 0.65f * h3)).coerceAtLeast(0.85f)
                val dotAlpha = (color.alpha * (0.55f + 0.45f * (1f - dist / radius))).coerceIn(0.08f, 1f)
                drawCircle(
                    color = color.copy(alpha = dotAlpha),
                    radius = dotR,
                    center = Offset(px, py)
                )
            }
        }
    }
}
