package com.zenith.studio.effects.packs

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.domain.geometry.BezierUtils
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Singleton GPU/CPU Effect Render Engine & Live 96x96 Thumbnail Cache.
 *
 * Unifies all 6 Domain-Based Category Packs:
 * 1. [ColorAdjustEffectsPack] (22 effects, incl. 16-param Fast Adjusting & 4-mode Dithering)
 * 2. [LayerStylesEffectsPack] (14 effects, incl. Drop Shadow, Bevel, Reeded Glass)
 * 3. [BlurAndLightEffectsPack] (26 effects, incl. 18 Blurs & 8 Light/Glitch)
 * 4. [DistortAndStylizeEffectsPack] (27 effects, incl. Tiles 2, Twirl vs ZigZag, Fractal Glass)
 * 5. [ArtisticAndBrushEffectsPack] (26 effects, incl. Kuwahara Oil Paint, Spatter, Watercolor)
 * 6. [SketchTextureAndNoiseEffectsPack] (42 effects, incl. Liquid Chrome, CMYK Halftone, Voronoi Stained Glass)
 */
object SharedEffectRenderEngine {

    const val THUMBNAIL_SIZE_PX = 96
    const val INTERACTIVE_PROXY_MAX_DIM = 720

    val allDefinitions: Map<String, EffectPackDefinition> by lazy {
        buildMap {
            putAll(RepeatEffectsPack.DEFINITIONS)
            putAll(ColorAdjustEffectsPack.DEFINITIONS)
            putAll(LayerStylesEffectsPack.DEFINITIONS)
            putAll(BlurAndLightEffectsPack.DEFINITIONS)
            putAll(DistortAndStylizeEffectsPack.definitions)
            putAll(ArtisticAndBrushEffectsPack.definitions)
            putAll(SketchTextureAndNoiseEffectsPack.definitions)
        }
    }

    private val thumbnailLruCache by lazy {
        object : LruCache<String, ImageBitmap>(180) {
            override fun sizeOf(key: String, value: ImageBitmap): Int = 1
        }
    }

    @Volatile
    private var cachedBaseLayerKey: String = ""

    @Volatile
    private var cachedBaseLayerBitmap96: Bitmap? = null

    /**
     * Looks up the polymorphic [EffectPackDefinition] for any `typeId` across Custom FX and all 6 Category Packs.
     */
    fun getEffectDefinition(typeId: String): EffectPackDefinition {
        com.zenith.studio.customfx.CustomEffectRegistry.getManifest(typeId)?.let { manifest ->
            return buildCustomManifestDefinition(manifest)
        }
        allDefinitions[typeId]?.let { return it }
        val normalized = when (typeId) {
            "fast_adjust", "camera_raw_fx" -> "fast_adjusting"
            "tiles", "tiles_2" -> "stylize_tiles"
            "chrome", "liquid_chrome" -> "sketch_chrome"
            "spatter" -> "brush_spatter"
            "zigzag" -> "distort_zigzag"
            "twirl" -> "distort_twirl"
            "grayscale" -> "color_grayscale"
            "sepia" -> "color_sepia"
            "invert" -> "invert_tonal"
            "rgb_mixer" -> "color_rgb"
            "highlights" -> "color_highlights"
            "shadows" -> "color_shadows"
            "replace_color" -> "color_replace"
            else -> typeId
        }
        allDefinitions[normalized]?.let { return it }

        val meta = FxCatalog.ALL_ITEMS.firstOrNull { it.typeId == typeId }
        return EffectPackDefinition(
            typeId = typeId,
            title = meta?.title ?: typeId,
            category = meta?.category ?: FxCategory.COLOR_ADJUST,
            controls = listOf(
                EffectControlSpec.FloatSlider("amount", "Amount", 0f, 100f, 65f, 1f, "%"),
                EffectControlSpec.FloatSlider("radius", "Scale / Radius", 1f, 50f, 14f, 0.5f, " px")
            ),
            agslShaderSource = ColorAdjustEffectsPack.AGSL_PREMULTIPLIED_COLOR_ADJUST_SHADER,
            processor = { bmp, fx, isPreview ->
                ColorAdjustEffectsPack.DEFINITIONS["contrast"]!!.processor(bmp, fx, isPreview)
            }
        )
    }

    private fun buildCustomManifestDefinition(
        manifest: com.zenith.studio.customfx.CustomEffectManifest
    ): EffectPackDefinition {
        val controls = manifest.params.mapNotNull { param ->
            when (param) {
                is com.zenith.studio.customfx.CustomParamSpec.Spinner ->
                    EffectControlSpec.FloatSlider(
                        key = param.id,
                        label = param.label,
                        min = param.min,
                        max = param.max,
                        defaultValue = param.default,
                        step = param.step,
                        unitSuffix = param.unitSuffix
                    )
                is com.zenith.studio.customfx.CustomParamSpec.Switch ->
                    EffectControlSpec.DiscreteStepper(
                        key = param.id,
                        label = param.label,
                        options = listOf("Off", "On"),
                        defaultIndex = if (param.default) 1 else 0
                    )
                is com.zenith.studio.customfx.CustomParamSpec.Selector ->
                    EffectControlSpec.DiscreteStepper(
                        key = param.id,
                        label = param.label,
                        options = param.choices.map { it.label }.ifEmpty { listOf("Default") },
                        defaultIndex = param.defaultInt
                    )
                is com.zenith.studio.customfx.CustomParamSpec.Color ->
                    EffectControlSpec.ColorWheelAndPalette(
                        keyR = param.keyR(),
                        keyG = param.keyG(),
                        keyB = param.keyB(),
                        keyOpacity = param.keyA(),
                        label = param.label,
                        defaultColorArgb = param.defaultColorArgb,
                        defaultOpacity = param.defaultOpacityPct
                    )
                else -> null
            }
        }
        return EffectPackDefinition(
            typeId = manifest.id,
            title = manifest.name,
            category = FxCategory.CUSTOM_FX,
            controls = controls,
            glslShaderSource = com.zenith.studio.customfx.GlslUniformInjectorBridge.synthesizeFragmentShader(manifest),
            processor = { bmp, fx, isPreview ->
                com.zenith.studio.customfx.GlslUniformInjectorBridge.renderCustomEffect(
                    manifest = manifest,
                    sourceBitmap = bmp,
                    fx = fx,
                    isPreview = isPreview
                )
            }
        )
    }

    /**
     * Creates a new [FxEffectInstance] pre-populated with the authentic default parameter map
     * from its [EffectPackDefinition] or [com.zenith.studio.customfx.CustomEffectManifest].
     */
    fun createDefaultEffectInstance(
        typeId: String,
        title: String = "",
        category: FxCategory? = null,
        defaultIntensity: Float? = null
    ): FxEffectInstance {
        com.zenith.studio.customfx.CustomEffectRegistry.getManifest(typeId)?.let { manifest ->
            val defaults = manifest.buildDefaultParamsMap()
            val firstColor = manifest.params
                .filterIsInstance<com.zenith.studio.customfx.CustomParamSpec.Color>()
                .firstOrNull()?.defaultColorArgb ?: 0xFF00E676L
            return FxEffectInstance(
                id = "fx_${UUID.randomUUID().toString().take(6)}",
                typeId = manifest.id,
                title = title.ifBlank { manifest.name },
                category = FxCategory.CUSTOM_FX,
                enabled = true,
                intensity = defaultIntensity ?: 1.0f,
                secondaryParam = 0.5f,
                tertiaryParam = 0.5f,
                blendMode = LayerBlendMode.NORMAL,
                accentColorArgb = firstColor,
                params = defaults
            )
        }

        val def = getEffectDefinition(typeId)
        val catalogItem = FxCatalog.ALL_ITEMS.firstOrNull { it.typeId == typeId }
        val defaults = def.defaultParamsMap()
        val defaultColor = def.controls
            .filterIsInstance<EffectControlSpec.ColorWheelAndPalette>()
            .firstOrNull()?.defaultColorArgb?.toLong()?.and(0xFFFFFFFFL) ?: 0xFF00E676L
        val defaultBlendMode = if (typeId == "inner_glow" || typeId == "outer_glow") {
            LayerBlendMode.SCREEN
        } else {
            LayerBlendMode.NORMAL
        }
        return FxEffectInstance(
            id = "fx_${UUID.randomUUID().toString().take(6)}",
            typeId = typeId,
            title = title.ifBlank { catalogItem?.title ?: def.displayName },
            category = category ?: catalogItem?.category ?: FxCategory.COLOR_ADJUST,
            enabled = true,
            intensity = defaultIntensity ?: catalogItem?.defaultIntensity ?: 0.75f,
            secondaryParam = 0.35f,
            tertiaryParam = 0.5f,
            blendMode = defaultBlendMode,
            accentColorArgb = defaultColor,
            params = defaults
        )
    }

    /**
     * Ensures an existing [FxEffectInstance] has all default parameters from its pack definition
     * populated if any keys are missing.
     */
    fun ensureDefaultsPopulated(fx: FxEffectInstance): FxEffectInstance {
        val customManifest = com.zenith.studio.customfx.CustomEffectRegistry.getManifest(fx.typeId)
        val defaults = customManifest?.buildDefaultParamsMap() ?: getEffectDefinition(fx.typeId).defaultParamsMap()
        if (defaults.isEmpty()) return fx
        var needsMerge = false
        for (k in defaults.keys) {
            if (!fx.params.containsKey(k)) {
                needsMerge = true
                break
            }
        }
        if (!needsMerge) return fx
        val merged = LinkedHashMap<String, Float>(defaults.size + fx.params.size)
        merged.putAll(defaults)
        merged.putAll(fx.params)
        return fx.copy(params = merged)
    }

    /**
     * Applies a single [FxEffectInstance] to [source] using its Category Pack definition,
     * and composites the effect output with [source] using `fx.blendMode` and `fx.intensity`.
     */
    fun applySingleEffect(
        source: Bitmap,
        fx: FxEffectInstance,
        isPreview: Boolean = false
    ): Bitmap {
        if (!fx.enabled || fx.intensity <= 0.001f) return source
        val def = getEffectDefinition(fx.typeId)
        val hydrated = ensureDefaultsPopulated(fx)
        return try {
            if (hydrated.blendMode == LayerBlendMode.NORMAL || hydrated.typeId == "inner_glow") {
                def.applyCpu(source, hydrated, isPreview = isPreview)
            } else {
                val rawEffectBmp = def.processor(source, hydrated, isPreview)
                val blended = blendEffectBitmapWithBase(
                    base = source,
                    effectOut = rawEffectBmp,
                    blendMode = hydrated.blendMode,
                    intensity = hydrated.intensity.coerceIn(0f, 1f)
                )
                if (rawEffectBmp !== source && rawEffectBmp !== blended) {
                    com.zenith.studio.effects.memory.TexturePool.releaseBitmap(rawEffectBmp)
                }
                blended
            }
        } catch (_: Throwable) {
            source
        }
    }

    private fun blendEffectBitmapWithBase(
        base: Bitmap,
        effectOut: Bitmap,
        blendMode: LayerBlendMode,
        intensity: Float
    ): Bitmap {
        val w = base.width.coerceAtLeast(1)
        val h = base.height.coerceAtLeast(1)
        if (effectOut.width != w || effectOut.height != h) return effectOut
        val size = w * h
        val basePx = IntArray(size)
        val fxPx = IntArray(size)
        val outPx = IntArray(size)
        base.getPixels(basePx, 0, w, 0, 0, w, h)
        effectOut.getPixels(fxPx, 0, w, 0, 0, w, h)
        val mix = intensity.coerceIn(0f, 1f)

        for (i in 0 until size) {
            val bCol = basePx[i]
            val fCol = fxPx[i]
            val bA = (bCol ushr 24) and 0xFF
            val fA = (fCol ushr 24) and 0xFF
            if (bA == 0 && fA == 0) continue

            val dstR = (bCol shr 16) and 0xFF
            val dstG = (bCol shr 8) and 0xFF
            val dstB = bCol and 0xFF
            val srcR = (fCol shr 16) and 0xFF
            val srcG = (fCol shr 8) and 0xFF
            val srcB = fCol and 0xFF

            val br = LayerStylesEffectsPack.blendSingleChannel(dstR, srcR, blendMode)
            val bg = LayerStylesEffectsPack.blendSingleChannel(dstG, srcG, blendMode)
            val bb = LayerStylesEffectsPack.blendSingleChannel(dstB, srcB, blendMode)

            val outA = (bA + (fA - bA) * mix).roundToInt().coerceIn(0, 255)
            val outR = (dstR + (br - dstR) * mix).roundToInt().coerceIn(0, 255)
            val outG = (dstG + (bg - dstG) * mix).roundToInt().coerceIn(0, 255)
            val outB = (dstB + (bb - dstB) * mix).roundToInt().coerceIn(0, 255)
            outPx[i] = (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
        }
        val out = com.zenith.studio.effects.memory.TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private data class DirectStackStageEntry(
        val prefixHash: Int,
        val width: Int,
        val height: Int,
        val bitmap: Bitmap,
        val gpuRenderNode: android.graphics.RenderNode?
    )

    private val directStackStageCache by lazy {
        object : LruCache<String, DirectStackStageEntry>(24) {
            override fun sizeOf(key: String, value: DirectStackStageEntry): Int = 1
            override fun entryRemoved(
                evicted: Boolean,
                key: String?,
                oldValue: DirectStackStageEntry?,
                newValue: DirectStackStageEntry?
            ) {
                if (oldValue != null && oldValue.bitmap !== newValue?.bitmap) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        runCatching { oldValue.gpuRenderNode?.discardDisplayList() }
                    }
                    com.zenith.studio.effects.memory.TexturePool.releaseBitmap(oldValue.bitmap)
                }
            }
        }
    }

    /**
     * Evaluates a full [fxStack] on [source] sequentially in a zero-allocation Ping-Pong chain
     * (`Buffer A -> Effect #0 -> Buffer B -> Effect #1 -> Buffer A`) with RenderNode-backed
     * intermediate prefix stage caching so tweaking later effects reuses earlier stages.
     */
    fun applyFxStackToBitmap(
        source: Bitmap,
        fxStack: List<FxEffectInstance>,
        isInteracting: Boolean = false,
        cacheOwnerId: String = "direct_stack"
    ): Bitmap {
        val activeFx = fxStack.filter { it.enabled && it.intensity > 0.001f }
        if (activeFx.isEmpty()) return source

        val origW = source.width
        val origH = source.height
        if (origW <= 0 || origH <= 0) return source

        val modeSuffix = if (isInteracting) "preview" else "full"
        val prefixHashes = IntArray(activeFx.size)
        var runningHash = 31 * (31 * origW + origH) + source.generationId
        for (i in activeFx.indices) {
            val fx = activeFx[i]
            var fh = fx.id.hashCode()
            fh = 31 * fh + fx.typeId.hashCode()
            fh = 31 * fh + fx.intensity.toBits()
            fh = 31 * fh + fx.secondaryParam.toBits()
            fh = 31 * fh + fx.tertiaryParam.toBits()
            fh = 31 * fh + fx.blendMode.hashCode()
            fh = 31 * fh + fx.accentColorArgb.hashCode()
            fh = 31 * fh + fx.params.hashCode()
            runningHash = 31 * runningHash + fh
            prefixHashes[i] = runningHash
        }

        var startIdx = 0
        var working = source
        if (activeFx.size >= 2) {
            for (k in (activeFx.size - 1) downTo 0) {
                val stageKey = "${cacheOwnerId}_stage_${k}_$modeSuffix"
                val cached = directStackStageCache.get(stageKey)
                if (cached != null &&
                    !cached.bitmap.isRecycled &&
                    cached.prefixHash == prefixHashes[k] &&
                    cached.width == origW &&
                    cached.height == origH
                ) {
                    val clone = com.zenith.studio.effects.memory.TexturePool.acquireBitmap(origW, origH, Bitmap.Config.ARGB_8888)
                    Canvas(clone).drawBitmap(cached.bitmap, 0f, 0f, null)
                    working = clone
                    startIdx = k + 1
                    break
                }
            }
        }

        for (stageIdx in startIdx until activeFx.size) {
            val fx = activeFx[stageIdx]
            val next = applySingleEffect(working, fx, isPreview = isInteracting)
            if (next !== working && working !== source) {
                com.zenith.studio.effects.memory.TexturePool.releaseBitmap(working)
            }
            working = next

            if (activeFx.size >= 2) {
                val stageKey = "${cacheOwnerId}_stage_${stageIdx}_$modeSuffix"
                val stageCopy = com.zenith.studio.effects.memory.TexturePool.acquireBitmap(
                    working.width.coerceAtLeast(1),
                    working.height.coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888
                )
                Canvas(stageCopy).drawBitmap(working, 0f, 0f, null)
                val gpuNode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    runCatching {
                        val node = android.graphics.RenderNode("Stage_${cacheOwnerId}_$stageIdx")
                        node.setPosition(0, 0, stageCopy.width, stageCopy.height)
                        val rec = node.beginRecording(stageCopy.width, stageCopy.height)
                        rec.drawBitmap(stageCopy, 0f, 0f, null)
                        node.endRecording()
                        node
                    }.getOrNull()
                } else null
                directStackStageCache.put(
                    stageKey,
                    DirectStackStageEntry(
                        prefixHash = prefixHashes[stageIdx],
                        width = stageCopy.width,
                        height = stageCopy.height,
                        bitmap = stageCopy,
                        gpuRenderNode = gpuNode
                    )
                )
            }
        }

        return working
    }

    /**
     * Computes a stable cache key for the currently selected layer's base appearance
     * (excluding `fxStack` so the thumbnail shows each library effect applied to the raw layer).
     */
    fun buildLayerThumbnailKey(layer: LayerModel?): String {
        if (layer == null) return "default_studio_preview"
        return "${layer.id}_${layer.kind}_${layer.shapeKind}_${layer.shapeId}_${layer.shapeParams.hashCode()}_${layer.fill.solidColorArgb}_${layer.strokeThickness}_${layer.imageUri}_${layer.textContent}"
    }

    /**
     * Captures and rasterizes the currently selected [LayerModel] once into a `96x96 px`
     * preview bitmap in memory. Reuses the cached base bitmap unless the selected layer changes.
     */
    @Synchronized
    fun captureLayerBaseThumbnail96(layer: LayerModel?): Bitmap {
        val key = buildLayerThumbnailKey(layer)
        val existing = cachedBaseLayerBitmap96
        if (key == cachedBaseLayerKey && existing != null && !existing.isRecycled) {
            return existing
        }

        val bmp = Bitmap.createBitmap(THUMBNAIL_SIZE_PX, THUMBNAIL_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = THUMBNAIL_SIZE_PX.toFloat()

        // Studio dark backdrop so transparent shapes, glass refraction, and glows read clearly
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, s, s,
                intArrayOf(Color.rgb(24, 30, 38), Color.rgb(38, 48, 62), Color.rgb(18, 24, 32)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(0f, 0f, s, s), 14f, 14f, bgPaint)

        // Subtle reference horizon & color accents behind the layer so refraction/blur/color filters
        // show rich chromatic detail even if the selected layer is a flat monochrome shape
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                8f, 8f, s - 8f, s - 8f,
                intArrayOf(
                    Color.argb(120, 0, 229, 255),
                    Color.argb(120, 255, 110, 64),
                    Color.argb(120, 138, 86, 255)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(s * 0.28f, s * 0.28f, s * 0.20f, accentPaint)
        canvas.drawCircle(s * 0.74f, s * 0.72f, s * 0.18f, accentPaint)

        if (layer != null) {
            val baseSolid = layer.fill.solidColorArgb.toInt()
            when (layer.kind) {
                LayerKind.IMAGE -> {
                    val imgBmp = AssetImportEngine.getCachedBitmap(layer.imageUri)
                    if (imgBmp != null && !imgBmp.isRecycled) {
                        val srcRect = android.graphics.Rect(0, 0, imgBmp.width, imgBmp.height)
                        val pad = 8f
                        val dstRect = RectF(pad, pad, s - pad, s - pad)
                        canvas.drawBitmap(imgBmp, srcRect, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    } else {
                        drawRichPreviewSubject(canvas, s, baseSolid)
                    }
                }
                LayerKind.TEXT -> {
                    drawRichPreviewSubject(canvas, s, baseSolid)
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textSize = s * 0.34f
                        textAlign = Paint.Align.CENTER
                        isFakeBoldText = true
                    }
                    val label = layer.textContent.take(2).ifBlank { "Aa" }
                    canvas.drawText(label, s * 0.5f, s * 0.62f, textPaint)
                }
                else -> {
                    val pad = 14f
                    val shapeW = s - pad * 2f
                    val shapeH = s - pad * 2f
                    val composePath = BezierUtils.buildLayerShapePath(
                        layer = layer,
                        bounds = Rect(0f, 0f, shapeW, shapeH)
                    )
                    val r = Color.red(baseSolid)
                    val g = Color.green(baseSolid)
                    val b = Color.blue(baseSolid)
                    val hiColor = Color.rgb(
                        max(r + 95, 110).coerceAtMost(255),
                        max(g + 115, 165).coerceAtMost(255),
                        max(b + 135, 220).coerceAtMost(255)
                    )
                    val midColor = Color.rgb(
                        max(r + 35, 45).coerceAtMost(255),
                        max(g + 55, 85).coerceAtMost(255),
                        max(b + 75, 140).coerceAtMost(255)
                    )
                    val shPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        shader = LinearGradient(
                            0f, 0f, shapeW, shapeH,
                            intArrayOf(hiColor, midColor, baseSolid or (0xFF shl 24)),
                            floatArrayOf(0f, 0.5f, 1f),
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.save()
                    canvas.translate(pad, pad)
                    canvas.drawPath(composePath.asAndroidPath(), shPaint)
                    val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 3f
                        color = Color.argb(190, 255, 255, 255)
                    }
                    canvas.drawCircle(shapeW * 0.5f, shapeH * 0.5f, shapeW * 0.25f, detailPaint)
                    canvas.restore()
                }
            }
        } else {
            drawRichPreviewSubject(canvas, s, Color.rgb(0, 188, 212))
        }

        cachedBaseLayerKey = key
        cachedBaseLayerBitmap96 = bmp
        return bmp
    }

    private fun drawRichPreviewSubject(canvas: Canvas, s: Float, tintColor: Int) {
        val pad = 14f
        val rect = RectF(pad, pad, s - pad, s - pad)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                pad, pad, s - pad, s - pad,
                intArrayOf(
                    Color.rgb(0, 229, 255),
                    tintColor or (0xFF shl 24),
                    Color.rgb(255, 145, 0)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, 16f, 16f, paint)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            color = Color.argb(210, 255, 255, 255)
        }
        canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.22f, ringPaint)
    }

    /**
     * Returns a cached `96x96` [ImageBitmap] thumbnail if already rendered, or `null` if not yet cached.
     */
    fun getCachedThumbnail96(layer: LayerModel?, effectTypeId: String): ImageBitmap? {
        val cacheKey = "${buildLayerThumbnailKey(layer)}__$effectTypeId"
        return thumbnailLruCache.get(cacheKey)
    }

    /**
     * Synchronously or asynchronously renders the `96x96 px` preview thumbnail for [effectTypeId]
     * applied to [layer] and caches it in [thumbnailLruCache].
     */
    fun getOrRenderThumbnail96(layer: LayerModel?, effectTypeId: String): ImageBitmap {
        val cacheKey = "${buildLayerThumbnailKey(layer)}__$effectTypeId"
        thumbnailLruCache.get(cacheKey)?.let { return it }

        val base96 = captureLayerBaseThumbnail96(layer)
        val defaultInstance = createDefaultEffectInstance(effectTypeId, effectTypeId)
        val processed = applySingleEffect(base96, defaultInstance)
        val imageBitmap = processed.asImageBitmap()
        thumbnailLruCache.put(cacheKey, imageBitmap)
        return imageBitmap
    }

    fun clearThumbnailCache() {
        thumbnailLruCache.evictAll()
    }
}
