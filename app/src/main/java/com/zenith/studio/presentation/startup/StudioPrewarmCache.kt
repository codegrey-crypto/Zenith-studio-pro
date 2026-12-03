package com.zenith.studio.presentation.startup

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.BrushPreset
import com.zenith.studio.data.models.FxCatalogItem
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.effects.packs.SharedEffectRenderEngine
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.sin

/**
 * Global In-Memory Pre-Warmed Asset & Shader Cache (`StudioPrewarmCache`).
 *
 * Replaces generic placeholder art with:
 * 1. Offscreen-filtered 96x96px reference botanical/portrait thumbnails for Color, Light, Blur,
 *    Distortion, Halftone, and Custom Shader effects (cached in [fxThumbnailMap]).
 * 2. Deterministic 96x96px vector/canvas diagrams for Layer Styles, Move/Transform, Repeat,
 *    and Procedural effects.
 */
object StudioPrewarmCache {

    private const val THUMB_DIM_PX = 96
    private const val MAX_BRUSH_PREVIEWS = 24
    private const val MAX_FX_THUMBNAILS = 36

    private val cacheLock = Any()
    private val brushPreviewCache = android.util.LruCache<Int, ImageBitmap>(MAX_BRUSH_PREVIEWS)
    private val fxThumbnailCache = android.util.LruCache<String, ImageBitmap>(MAX_FX_THUMBNAILS)

    @Volatile
    private var cachedReferenceBitmap: Bitmap? = null

    @Volatile
    var isBootPrewarmCompleted: Boolean = false
        internal set

    @Volatile
    var indexedProjectCount: Int = 0
        internal set

    @Volatile
    var indexedElementCount: Int = 0
        internal set

    fun getCachedBrushPreview(presetId: Int): ImageBitmap? = synchronized(cacheLock) {
        brushPreviewCache.get(presetId)
    }

    fun getOrGenerateBrushPreview(preset: BrushPreset): ImageBitmap? {
        getCachedBrushPreview(preset.id)?.let { return it }
        return generateBrushPreviewBitmap(preset)?.also { generated ->
            putBrushPreview(preset.id, generated)
        }
    }

    fun getCachedFxThumbnail(typeId: String): ImageBitmap? = synchronized(cacheLock) {
        fxThumbnailCache.get(typeId)
    }

    fun getOrGenerateFxThumbnail(item: FxCatalogItem): ImageBitmap? {
        getCachedFxThumbnail(item.typeId)?.let { return it }
        return generateFxThumbnailBitmap(item)?.also { generated ->
            putFxThumbnail(item.typeId, generated)
        }
    }

    internal fun putBrushPreview(presetId: Int, bitmap: ImageBitmap) = synchronized(cacheLock) {
        brushPreviewCache.put(presetId, bitmap)
    }

    internal fun putFxThumbnail(typeId: String, bitmap: ImageBitmap) = synchronized(cacheLock) {
        fxThumbnailCache.put(typeId, bitmap)
    }

    fun clearPrewarmSnapshotsOnLowMemory() = synchronized(cacheLock) {
        brushPreviewCache.evictAll()
        fxThumbnailCache.evictAll()
        cachedReferenceBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        cachedReferenceBitmap = null
    }

    fun cachedThumbnailCount(): Int = synchronized(cacheLock) {
        brushPreviewCache.size() + fxThumbnailCache.size()
    }

    /**
     * Builds a deterministic, high-contrast 96x96px vivid botanical flower + portrait-lit sphere
     * reference thumbnail used to evaluate Color, Light, Blur, Distortion, and Halftone filters.
     */
    private fun getOrBuildReferenceStockBitmap(): Bitmap {
        cachedReferenceBitmap?.let { if (!it.isRecycled) return it }
        val d = THUMB_DIM_PX
        val bmp = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Deep rich studio backdrop gradient
        p.shader = LinearGradient(
            0f, 0f, d.toFloat(), d.toFloat(),
            intArrayOf(
                AndroidColor.parseColor("#0F172A"),
                AndroidColor.parseColor("#1E1B4B"),
                AndroidColor.parseColor("#042F2E")
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, d.toFloat(), d.toFloat(), p)
        p.shader = null

        val cx = d * 0.5f
        val cy = d * 0.52f

        // Soft warm bokeh glow in upper-left
        p.shader = RadialGradient(
            d * 0.25f, d * 0.24f, d * 0.34f,
            intArrayOf(AndroidColor.argb(170, 56, 189, 248), AndroidColor.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawCircle(d * 0.25f, d * 0.24f, d * 0.34f, p)
        p.shader = null

        // Vivid 8-petal Dahlia / Lotus flower with high-contrast color spectrum
        val petalColors = intArrayOf(
            AndroidColor.parseColor("#FF2E54"),
            AndroidColor.parseColor("#FF6D00"),
            AndroidColor.parseColor("#FFD600"),
            AndroidColor.parseColor("#00E676"),
            AndroidColor.parseColor("#00E5FF"),
            AndroidColor.parseColor("#3B82F6"),
            AndroidColor.parseColor("#A855F7"),
            AndroidColor.parseColor("#EC4899")
        )
        for (i in 0 until 8) {
            val angleDeg = i * 45f
            c.save()
            c.rotate(angleDeg, cx, cy)
            val petalPath = AndroidPath().apply {
                moveTo(cx, cy)
                cubicTo(cx - d * 0.14f, cy - d * 0.16f, cx - d * 0.11f, cy - d * 0.38f, cx, cy - d * 0.41f)
                cubicTo(cx + d * 0.11f, cy - d * 0.38f, cx + d * 0.14f, cy - d * 0.16f, cx, cy)
                close()
            }
            p.style = Paint.Style.FILL
            p.color = petalColors[i]
            c.drawPath(petalPath, p)

            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.2f
            p.color = AndroidColor.argb(160, 255, 255, 255)
            c.drawPath(petalPath, p)
            c.restore()
        }

        // Inner golden core with crisp highlight ring for blur/sharpen/halftone clarity
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx - d * 0.04f, cy - d * 0.04f, d * 0.16f,
            intArrayOf(
                AndroidColor.parseColor("#FFFFFF"),
                AndroidColor.parseColor("#FACC15"),
                AndroidColor.parseColor("#EA580C")
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, d * 0.15f, p)
        p.shader = null

        cachedReferenceBitmap = bmp
        return bmp
    }

    fun isDiagrammaticEffect(item: FxCatalogItem): Boolean {
        val id = item.typeId.lowercase()
        if (item.category == FxCategory.REPEAT) return true
        if (id.contains("drop_shadow") || id.contains("inner_shadow") ||
            id.contains("outer_glow") || id.contains("bevel") ||
            id.contains("glass_morphism") || id.contains("long_shadow") ||
            id.contains("stroke_outline") || id.contains("chromatic") ||
            id.contains("rgb_split") || id.contains("swing") ||
            id.contains("oscillate") || id.contains("jitter") ||
            id.contains("transform") || id.contains("gradient_flow") ||
            id.contains("checkerboard") || id.contains("grid_overlay") ||
            id.contains("stripes") || id.contains("starfield")
        ) {
            return true
        }
        return false
    }

    fun generateBrushPreviewBitmap(preset: BrushPreset): ImageBitmap? {
        return try {
            val w = 160
            val h = 36
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val composeCanvas = ComposeCanvas(bmp.asImageBitmap())
            val drawScope = CanvasDrawScope()
            val strokeSize = (preset.defaultSize * 0.35f).coerceIn(3f, 12f)
            val opacity = preset.defaultOpacity
            drawScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(w.toFloat(), h.toFloat())
            ) {
                drawBrushWavePrimitive(preset = preset, strokeSize = strokeSize, opacity = opacity)
            }
            bmp.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    fun DrawScope.drawBrushWavePrimitive(
        preset: BrushPreset,
        strokeSize: Float,
        opacity: Float
    ) {
        val strokeColor = if (preset.isNeonGlow) Color(0xFFA855F7) else ActiveBorderWhite
        val w = size.width
        val cy = size.height / 2f
        val amp = size.height * 0.28f
        val sw = (strokeSize * 0.45f).coerceIn(2f, size.height * 0.55f)
        val path = Path()
        val steps = 28
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = w * 0.08f + t * (w * 0.84f)
            val y = cy + sin(t * Math.PI * 2.0).toFloat() * amp
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            if (preset.isSplatter && i % 3 == 0) {
                drawCircle(
                    strokeColor.copy(alpha = 0.6f * opacity),
                    radius = (sw * 0.35f).coerceAtLeast(1.5f),
                    center = Offset(x, y + (if (i % 2 == 0) -sw * 0.6f else sw * 0.6f))
                )
            }
        }
        val dash = if (preset.isDashed) PathEffect.dashPathEffect(floatArrayOf(sw * 1.2f, sw), 0f) else null
        if (preset.isNeonGlow) {
            drawPath(
                path = path,
                color = strokeColor.copy(alpha = 0.35f * opacity),
                style = Stroke(width = sw * 2.2f, cap = StrokeCap.Round)
            )
        }
        drawPath(
            path = path,
            color = (if (preset.isNeonGlow) Color.White else strokeColor).copy(alpha = opacity.coerceIn(0.15f, 1f)),
            style = Stroke(
                width = sw,
                cap = if (preset.isCalligraphy) StrokeCap.Square else StrokeCap.Round,
                pathEffect = dash
            )
        )
    }

    fun generateFxThumbnailBitmap(item: FxCatalogItem): ImageBitmap? {
        return try {
            val dim = THUMB_DIM_PX
            if (!isDiagrammaticEffect(item)) {
                val refBmp = getOrBuildReferenceStockBitmap()
                val fxInstance = SharedEffectRenderEngine.createDefaultEffectInstance(
                    typeId = item.typeId,
                    title = item.title,
                    category = item.category,
                    defaultIntensity = item.defaultIntensity.coerceIn(0.55f, 1f)
                )
                val filtered = runCatching {
                    SharedEffectRenderEngine.applySingleEffect(refBmp, fxInstance, isPreview = true)
                }.getOrNull()
                if (filtered != null) {
                    val outBmp = if (filtered === refBmp) {
                        refBmp.copy(Bitmap.Config.ARGB_8888, false)
                    } else {
                        filtered
                    }
                    return outBmp.asImageBitmap()
                }
            }

            val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
            val composeCanvas = ComposeCanvas(bmp.asImageBitmap())
            val drawScope = CanvasDrawScope()
            drawScope.draw(
                density = Density(1f, 1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = composeCanvas,
                size = Size(dim.toFloat(), dim.toFloat())
            ) {
                drawFxThumbnailPrimitive(item)
            }
            bmp.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    fun DrawScope.drawFxThumbnailPrimitive(item: FxCatalogItem) {
        // Check if cached bitmap exists first
        val cached = getCachedFxThumbnail(item.typeId)
        if (cached != null) {
            drawImage(
                image = cached,
                dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
            )
            return
        }

        val id = item.typeId.lowercase()
        val w = size.width
        val h = size.height

        // Dark Studio Blueprint Surface (#0B1120) with subtle 3x3 technical grid
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF0B1120), Color(0xFF111827)),
                start = Offset.Zero,
                end = Offset(w, h)
            )
        )
        val gridCol = Color.White.copy(alpha = 0.06f)
        for (i in 1..2) {
            val gx = w * i / 3f
            val gy = h * i / 3f
            drawLine(gridCol, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            drawLine(gridCol, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
        }

        when {
            // 1. Drop Shadow / Long Shadow: Offset shadow card diagram
            id.contains("drop_shadow") || id.contains("long_shadow") -> {
                val off = if (id.contains("long")) w * 0.16f else w * 0.11f
                drawRoundRect(
                    color = Color(0xFF00E5FF).copy(alpha = 0.28f),
                    topLeft = Offset(w * 0.22f + off, h * 0.22f + off),
                    size = Size(w * 0.50f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
                )
                drawRoundRect(
                    color = Color(0xFF1E293B),
                    topLeft = Offset(w * 0.20f, h * 0.20f),
                    size = Size(w * 0.50f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
                )
                drawRoundRect(
                    color = ZenithEmerald,
                    topLeft = Offset(w * 0.20f, h * 0.20f),
                    size = Size(w * 0.50f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = Stroke(width = 2f)
                )
            }

            // 2. Inner Shadow: Inset cutout ring diagram
            id.contains("inner_shadow") -> {
                val center = Offset(w * 0.5f, h * 0.5f)
                drawCircle(color = Color(0xFF1E293B), radius = w * 0.34f, center = center)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.72f),
                    radius = w * 0.31f,
                    center = Offset(w * 0.54f, h * 0.54f),
                    style = Stroke(width = w * 0.08f)
                )
                drawCircle(
                    color = ElectricCyan,
                    radius = w * 0.34f,
                    center = center,
                    style = Stroke(width = 2f)
                )
            }

            // 3. Outer Glow / Neon Glow: Multi-ring neon aura diagram
            id.contains("outer_glow") || id.contains("neon") -> {
                val center = Offset(w * 0.5f, h * 0.5f)
                drawCircle(color = Color(0xFF00E5FF).copy(alpha = 0.18f), radius = w * 0.38f, center = center)
                drawCircle(color = Color(0xFF00E5FF).copy(alpha = 0.38f), radius = w * 0.28f, center = center)
                drawCircle(color = Color.White, radius = w * 0.17f, center = center, style = Stroke(width = 2.5f))
            }

            // 4. Bevel & Emboss / Chrome / Glass: 3D specular beveled card diagram
            id.contains("bevel") || id.contains("chrome") || id.contains("glass") -> {
                val rectTl = Offset(w * 0.20f, h * 0.22f)
                val rectSz = Size(w * 0.60f, h * 0.56f)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF38BDF8).copy(alpha = 0.45f), Color(0xFF1E293B)),
                        start = rectTl,
                        end = Offset(rectTl.x + rectSz.width, rectTl.y + rectSz.height)
                    ),
                    topLeft = rectTl,
                    size = rectSz,
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
                )
                // Top-left specular highlight
                drawLine(
                    color = Color.White.copy(alpha = 0.9f),
                    start = Offset(w * 0.26f, h * 0.24f),
                    end = Offset(w * 0.74f, h * 0.24f),
                    strokeWidth = 2.2f,
                    cap = StrokeCap.Round
                )
                // Diagonal glass sheen
                drawLine(
                    color = Color.White.copy(alpha = 0.45f),
                    start = Offset(w * 0.30f, h * 0.68f),
                    end = Offset(w * 0.68f, h * 0.30f),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round
                )
            }

            // 5. Chromatic Aberration / RGB Split: Overlapping RGB offset circles
            id.contains("chromatic") || id.contains("rgb") || id.contains("prism") -> {
                val r = w * 0.22f
                drawCircle(color = Color(0xFFFF2E54).copy(alpha = 0.80f), radius = r, center = Offset(w * 0.38f, h * 0.46f))
                drawCircle(color = Color(0xFF00E676).copy(alpha = 0.80f), radius = r, center = Offset(w * 0.50f, h * 0.56f))
                drawCircle(color = Color(0xFF2979FF).copy(alpha = 0.80f), radius = r, center = Offset(w * 0.62f, h * 0.46f))
                drawCircle(color = Color.White.copy(alpha = 0.9f), radius = r * 0.45f, center = Offset(w * 0.50f, h * 0.49f))
            }

            // 6. Repeat Suite: Crisp geometric dot/card matrices
            item.category == FxCategory.REPEAT -> {
                when (id) {
                    "repeat_grid" -> {
                        for (gx in 1..3) {
                            for (gy in 1..3) {
                                drawCircle(
                                    color = ElectricCyan.copy(alpha = 0.9f),
                                    radius = w * 0.08f,
                                    center = Offset(w * gx / 4f, h * gy / 4f)
                                )
                            }
                        }
                    }
                    "repeat_radial" -> {
                        val cx = w * 0.5f
                        val cy = h * 0.5f
                        val r = w * 0.28f
                        for (i in 0 until 8) {
                            val ang = i * (Math.PI / 4.0)
                            drawCircle(
                                color = ZenithEmerald.copy(alpha = 0.92f),
                                radius = w * 0.068f,
                                center = Offset(
                                    x = cx + cos(ang).toFloat() * r,
                                    y = cy + sin(ang).toFloat() * r
                                )
                            )
                        }
                    }
                    "repeat_path" -> {
                        for (i in 0..5) {
                            val t = i / 5f
                            val px = w * (0.14f + 0.72f * t)
                            val py = h * 0.5f + sin(t * Math.PI * 2.0).toFloat() * (h * 0.22f)
                            drawCircle(
                                color = Color(0xFFF472B6).copy(alpha = 0.45f + 0.55f * (1f - t)),
                                radius = w * 0.075f,
                                center = Offset(px, py)
                            )
                        }
                    }
                    "repeat_scatter" -> {
                        val pts = listOf(
                            Offset(0.24f, 0.28f), Offset(0.72f, 0.24f), Offset(0.50f, 0.50f),
                            Offset(0.28f, 0.74f), Offset(0.76f, 0.68f), Offset(0.46f, 0.22f)
                        )
                        pts.forEachIndexed { idx, p ->
                            drawCircle(
                                color = Color(0xFFFBBF24).copy(alpha = 0.65f + (idx % 3) * 0.12f),
                                radius = w * (0.055f + (idx % 3) * 0.022f),
                                center = Offset(w * p.x, h * p.y)
                            )
                        }
                    }
                    else -> {
                        for (i in 3 downTo 0) {
                            val t = i / 3f
                            val off = t * w * 0.28f
                            drawCircle(
                                color = ElectricCyan.copy(alpha = 1f - t * 0.65f),
                                radius = w * (0.17f - t * 0.025f),
                                center = Offset(w * 0.34f + off, h * 0.36f + off * 0.8f)
                            )
                        }
                    }
                }
            }

            // 7. Move / Transform / Swing / Oscillate: Motion-trail spheres
            id.contains("swing") || id.contains("oscillate") || id.contains("jitter") || id.contains("transform") -> {
                for (i in 4 downTo 0) {
                    val t = i / 4f
                    val angle = -0.65f + t * 1.3f
                    val px = w * 0.5f + sin(angle) * w * 0.30f
                    val py = h * 0.24f + cos(angle) * h * 0.42f
                    drawCircle(
                        color = ZenithEmerald.copy(alpha = (1f - t * 0.75f).coerceIn(0.18f, 1f)),
                        radius = w * (0.13f - t * 0.015f),
                        center = Offset(px, py)
                    )
                }
            }

            // 8. Gradient Flow / Procedural Mesh
            id == "gradient_flow" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFFFF2E54), Color(0xFF306CF5), Color(0xFF00E676), Color(0xFF1E1B4B)),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                )
                val flowWave = Path().apply {
                    moveTo(0f, h * 0.55f)
                    cubicTo(w * 0.3f, h * 0.2f, w * 0.7f, h * 0.85f, w, h * 0.4f)
                }
                drawPath(flowWave, color = Color.White.copy(alpha = 0.75f), style = Stroke(width = 2.4f, cap = StrokeCap.Round))
            }

            // 9. Fallback: Vivid botanical flower diagram (never green hills/blue sky!)
            else -> {
                val refBmp = getOrBuildReferenceStockBitmap().asImageBitmap()
                drawImage(
                    image = refBmp,
                    dstSize = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
                )
            }
        }
    }
}
