package com.zenith.studio.presentation.workspace.canvas

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.zenith.studio.data.models.ColorProfile
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.FontCatalog
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.TextAlignMode
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.domain.geometry.SmartRectangleEngine
import com.zenith.studio.domain.rendering.ColorProfileEngine
import com.zenith.studio.domain.rendering.FreehandBrushEngine.drawRasterBrushLayer
import com.zenith.studio.effects.styles.ContinuousShadowRenderer
import com.zenith.studio.effects.styles.LayerStyleEngine
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Vector, Raster, Image, and Typography Primitive Drawer for Artboard Layers.
 *
 * Strictly separates:
 * 1. Exterior Drop Shadows & Outer Glows ([drawStackedDropShadows]) — drawn BEFORE any layer clipping.
 * 2. Layer Interior Primitives ([drawLayerPrimitiveInterior]) — drawn inside the layer's local coordinate space.
 * 3. Inner Shadows, Borders & Bevel Passes ([drawStackedInnerShadowsAndBorders]) — drawn on top of the interior.
 */
object CanvasLayerPrimitiveDrawer {

    private val scratchMatrixTl = ThreadLocal.withInitial { android.graphics.Matrix() }
    private val identityMatrixTl = ThreadLocal.withInitial { android.graphics.Matrix() }
    private val scratchCurvedCharPaintTl = ThreadLocal.withInitial { Paint(Paint.ANTI_ALIAS_FLAG) }
    private val threeDAlbedoCache = android.util.LruCache<Int, android.graphics.Bitmap>(12)

    private fun getOrBuildGradientAlbedoBitmap(
        layer: LayerModel,
        colorProfile: ColorProfile
    ): android.graphics.Bitmap? {
        if (layer.fill.mode != FillMode.GRADIENT || layer.fill.stops.size < 2) return null
        val key = 31 * layer.fill.hashCode() + colorProfile.hashCode()
        threeDAlbedoCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val size = 256
        val localRect = Rect(0f, 0f, size.toFloat(), size.toFloat())
        val shader = buildAndroidGradientShader(layer, localRect, colorProfile) ?: return null
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        threeDAlbedoCache.put(key, bmp)
        return bmp
    }

    /**
     * Renders all enabled Drop Shadows from [layer.borderShadows] AND any exterior
     * `drop_shadow` / `outer_glow` instances from [layer.fxStack].
     * MUST be invoked BEFORE any `clipRect` or `clipPath` is applied to the layer bounds.
     */
    fun DrawScope.drawStackedDropShadows(
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false
    ) {
        if (layer.kind == LayerKind.TEXT) {
            drawTypographyExteriorDropShadowsAndBorders(
                layer = layer,
                bounds = bounds,
                isInteracting = isInteracting
            )
            return
        }

        LayerStyleEngine.renderDropShadows(
            drawScope = this,
            layer = layer,
            bounds = bounds,
            warpedShapePath = warpedShapePath,
            isInteracting = isInteracting,
            isLowRamMode = isLowRamMode
        )

        ContinuousShadowRenderer.renderFxStackExteriorDropShadowsAndGlows(
            drawScope = this,
            layer = layer,
            bounds = bounds,
            warpedShapePath = warpedShapePath,
            isInteracting = isInteracting,
            isLowRamMode = isLowRamMode
        )
    }

    /**
     * Renders all enabled Inner Shadows, Bevel & Emboss, and Vector Borders/Strokes on top of the layer.
     */
    fun DrawScope.drawStackedInnerShadowsAndBorders(
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        isInteracting: Boolean = false,
        isLowRamMode: Boolean = false
    ) {
        if (layer.kind == LayerKind.TEXT) {
            drawTypographyInnerShadowsAndInsideBorders(
                layer = layer,
                bounds = bounds,
                isInteracting = isInteracting
            )
            return
        }

        LayerStyleEngine.renderInnerShadowsBordersAndBevel(
            drawScope = this,
            layer = layer,
            bounds = bounds,
            warpedShapePath = warpedShapePath,
            isInteracting = isInteracting,
            isLowRamMode = isLowRamMode
        )
    }

    /**
     * Draws the unclipped/clipped interior content of [layer] inside [bounds].
     */
    fun DrawScope.drawLayerPrimitiveInterior(
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        artboardBgColor: Color,
        colorProfile: ColorProfile,
        isInteracting: Boolean,
        isLowRamMode: Boolean
    ) {
        val longShadowFillMult = layer.borderShadows
            .filter {
                it.enabled &&
                    !it.isBorderOrStroke() &&
                    it.shadowType == com.zenith.studio.data.models.ShadowTypeMode.LONG_SHADOW
            }
            .fold(1f) { acc, s -> acc * s.longShadowFill.coerceIn(0f, 1f) }
        val interiorFillOpacityMult = if (layer.blendMode.isSpecial8) {
            1f // Special-8 fillOpacity is mathematically pre-blended in BlendTierRouter/CpuBlendEngine
        } else {
            layer.fillOpacity.coerceIn(0f, 1f)
        }
        val effectiveLayerOpacity = (layer.opacity * longShadowFillMult * interiorFillOpacityMult).coerceIn(0f, 1f)

        val fillBrush = buildLayerFillBrush(layer, bounds, colorProfile)
        val rawSolid = Color(layer.fill.solidColorArgb.toInt())
        val effectiveFillAlpha = if (layer.fill.mode == FillMode.NONE) {
            0f
        } else {
            (rawSolid.alpha * layer.fill.opacity * effectiveLayerOpacity).coerceIn(0f, 1f)
        }
        val solidColor = ColorProfileEngine.applyColorProfile(
            rawSolid,
            colorProfile
        ).copy(alpha = effectiveFillAlpha)

        val isTrue3DActive = layer.threeD.enabled &&
            layer.threeD.effectiveMode() != com.zenith.studio.data.models.ThreeDMode.OFF

        val hasNonBrushErasers = layer.kind != LayerKind.BRUSH &&
            (layer.eraserMaskStrokes.isNotEmpty() || layer.rasterStrokes.any { it.isEraser })
        val eraseSavePad = max(24f, layer.strokeThickness + 16f)
        val eraseSaveCount = if (hasNonBrushErasers) {
            drawContext.canvas.nativeCanvas.saveLayer(
                bounds.left - eraseSavePad,
                bounds.top - eraseSavePad,
                bounds.right + eraseSavePad,
                bounds.bottom + eraseSavePad,
                null
            )
        } else -1

        try {
            val renderCtx = com.zenith.studio.domain.rendering.CanvasRenderContextHolder.current()
            val preferHd = renderCtx.isExport || layer.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL
            val targetProxyTier = if (renderCtx.isExport) {
                AssetImportEngine.ProxyTier.TIER_1_ORIGINAL
            } else {
                AssetImportEngine.resolveTargetProxyTier(
                    layerId = layer.id,
                    preferHdOriginal = preferHd
                )
            }
            val isTier1Hd = targetProxyTier == AssetImportEngine.ProxyTier.TIER_1_ORIGINAL
            val activeFilterQuality = when (targetProxyTier) {
                AssetImportEngine.ProxyTier.TIER_1_ORIGINAL -> androidx.compose.ui.graphics.FilterQuality.High
                AssetImportEngine.ProxyTier.TIER_2_WORKING -> androidx.compose.ui.graphics.FilterQuality.Medium
                AssetImportEngine.ProxyTier.TIER_3_GESTURE -> androidx.compose.ui.graphics.FilterQuality.Low
            }
            val rendered3DHandled = isTrue3DActive && (
                layer.kind == LayerKind.SHAPE ||
                    layer.kind == LayerKind.BEZIER ||
                    layer.kind == LayerKind.IMAGE
                ) && renderTrueGeometric3DLayer(
                layer = layer,
                bounds = bounds,
                warpedShapePath = warpedShapePath,
                solidColor = ColorProfileEngine.applyColorProfile(rawSolid, colorProfile),
                colorProfile = colorProfile,
                effectiveLayerOpacity = effectiveLayerOpacity,
                renderCtx = renderCtx,
                isTier1Hd = isTier1Hd,
                targetProxyTier = targetProxyTier,
                activeFilterQuality = activeFilterQuality,
                isInteracting = isInteracting
            )
            if (!rendered3DHandled) when (layer.kind) {
                LayerKind.SHAPE -> {
                    val isLineOrStrokeOnly = layer.shapeKind == ShapeKind.LINE ||
                        layer.shapeKind == ShapeKind.FLOW_CONNECTOR ||
                        !layer.isPathFilled
                    val strokeWCheck = if (isLineOrStrokeOnly) layer.strokeThickness.coerceAtLeast(4f) else layer.strokeThickness
                    val hasBothFillAndStroke = !isLineOrStrokeOnly &&
                        layer.fill.mode != FillMode.NONE &&
                        layer.fill.opacity > 0.002f &&
                        strokeWCheck > 0.5f
                    val needsShapeFillStrokeIsolation = hasBothFillAndStroke &&
                        (effectiveLayerOpacity < 0.995f || layer.blendMode != com.zenith.studio.data.models.LayerBlendMode.NORMAL)
                    val shapeIsoPad = strokeWCheck + 8f
                    val shapeIsoSave = if (needsShapeFillStrokeIsolation) {
                        val isoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            alpha = (effectiveLayerOpacity * 255f).roundToInt().coerceIn(0, 255)
                        }
                        drawContext.canvas.nativeCanvas.saveLayer(
                            bounds.left - shapeIsoPad,
                            bounds.top - shapeIsoPad,
                            bounds.right + shapeIsoPad,
                            bounds.bottom + shapeIsoPad,
                            isoPaint
                        )
                    } else -1
                    val drawOpacity = if (shapeIsoSave != -1) 1f else effectiveLayerOpacity
                    val drawFillAlpha = if (shapeIsoSave != -1) {
                        if (layer.fill.mode == FillMode.NONE) 0f else (rawSolid.alpha * layer.fill.opacity).coerceIn(0f, 1f)
                    } else effectiveFillAlpha
                    val drawSolidColor = solidColor.copy(alpha = drawFillAlpha)
                    try {
                    if (!isLineOrStrokeOnly && layer.fill.mode != FillMode.NONE && layer.fill.opacity > 0.002f && drawOpacity > 0.002f) {
                        if (fillBrush != null) {
                            drawPath(
                                path = warpedShapePath,
                                brush = fillBrush,
                                alpha = if (shapeIsoSave != -1) 1f else (longShadowFillMult * interiorFillOpacityMult).coerceIn(0f, 1f)
                            )
                        } else if (drawFillAlpha > 0.002f) {
                            drawPath(
                                path = warpedShapePath,
                                color = drawSolidColor
                            )
                        }
                    }

                    // Stage B: PixelLab-Style Shape Texture (Bitmap Fill) Clipped to Exact Parametric Shape Path
                    val shapeTex = layer.shapeTexture
                    if (!isLineOrStrokeOnly && shapeTex.enabled && (shapeTex.assetUri.isNotBlank() || shapeTex.originalSourceUri.isNotBlank() || shapeTex.backupDataUrl.isNotBlank()) && shapeTex.opacityPct > 0.1f && effectiveLayerOpacity > 0.002f) {
                        val texBmp = if (renderCtx.isExport) {
                            renderCtx.resolveHydratedBitmap(
                                layerId = layer.id,
                                originalSourceUri = shapeTex.resolvedOriginalSourceUri(),
                                imageUri = shapeTex.assetUri,
                                isShapeTexture = true
                            ) ?: if (renderCtx.allowProxyFallback) {
                                AssetImportEngine.getCachedBitmap(
                                    uriString = shapeTex.resolvedOriginalSourceUri(),
                                    backupDataUrl = shapeTex.backupDataUrl,
                                    preferHdOriginal = true,
                                    forceTier = AssetImportEngine.ProxyTier.TIER_1_ORIGINAL
                                )
                            } else null
                        } else {
                            AssetImportEngine.getCachedBitmap(
                                uriString = shapeTex.assetUri.ifBlank { shapeTex.originalSourceUri },
                                backupDataUrl = shapeTex.backupDataUrl,
                                preferHdOriginal = isTier1Hd,
                                forceTier = targetProxyTier
                            )
                        }
                        if (texBmp != null && !texBmp.isRecycled) {
                            clipPath(warpedShapePath) {
                                val scaleFactor = (shapeTex.scalePct / 100f).coerceIn(0.1f, 3.0f)
                                val (dstW, dstH) = if (shapeTex.maintainRatio) {
                                    val imgAspect = texBmp.width.toFloat() / texBmp.height.coerceAtLeast(1).toFloat()
                                    val boxAspect = bounds.width / bounds.height.coerceAtLeast(1f)
                                    val baseW = if (imgAspect >= boxAspect) bounds.height * imgAspect else bounds.width
                                    val baseH = if (imgAspect >= boxAspect) bounds.height else bounds.width / imgAspect.coerceAtLeast(0.01f)
                                    (baseW * scaleFactor) to (baseH * scaleFactor)
                                } else {
                                    (bounds.width * scaleFactor) to (bounds.height * scaleFactor)
                                }
                                val dx = (shapeTex.offsetXPct / 100f) * bounds.width
                                val dy = (shapeTex.offsetYPct / 100f) * bounds.height
                                val dstLeft = bounds.center.x - dstW * 0.5f + dx
                                val dstTop = bounds.center.y - dstH * 0.5f + dy
                                val texAlpha = ((shapeTex.opacityPct / 100f) * effectiveLayerOpacity).coerceIn(0f, 1f)
                                drawImage(
                                    image = texBmp.asImageBitmap(),
                                    dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                                    dstSize = IntSize(
                                        dstW.roundToInt().coerceAtLeast(1),
                                        dstH.roundToInt().coerceAtLeast(1)
                                    ),
                                    alpha = texAlpha,
                                    filterQuality = activeFilterQuality
                                )
                            }
                        }
                    }

                    // Smart Rectangle Internal Stub Divider (Overlay Stroke Mode)
                    if (layer.effectiveShapeId() == "smart_rectangle" && effectiveLayerOpacity > 0.002f) {
                        val overlayDividerPath = SmartRectangleEngine.buildStubDividerOverlayPath(
                            bounds = bounds,
                            params = layer.resolvedShapeParams()
                        )
                        if (overlayDividerPath != null) {
                            val activeBorderColor = layer.borderShadows
                                .firstOrNull {
                                    it.enabled && it.strokeEnabled && it.isBorderOrStroke()
                                }
                                ?.let { Color(it.strokeColorArgb.toInt()) }
                            val fillLuma = 0.299f * rawSolid.red + 0.587f * rawSolid.green + 0.114f * rawSolid.blue
                            val overlayColor = (activeBorderColor ?: if (fillLuma > 0.55f) Color(0xFF0F172A) else Color.White)
                                .copy(alpha = (0.72f * effectiveLayerOpacity).coerceIn(0f, 1f))
                            clipPath(warpedShapePath) {
                                drawPath(
                                    path = overlayDividerPath,
                                    color = overlayColor
                                )
                            }
                        }
                    }

                    val strokeW = if (isLineOrStrokeOnly) layer.strokeThickness.coerceAtLeast(4f) else layer.strokeThickness
                    if (strokeW > 0.5f && drawOpacity > 0.002f) {
                        val strokeAlpha = (rawSolid.alpha * layer.fill.opacity.coerceAtLeast(0.05f) * drawOpacity).coerceIn(0.05f, 1f)
                        if (fillBrush != null && isLineOrStrokeOnly) {
                            drawPath(
                                path = warpedShapePath,
                                brush = fillBrush,
                                alpha = if (shapeIsoSave != -1) 1f else (longShadowFillMult * interiorFillOpacityMult).coerceIn(0f, 1f),
                                style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        } else {
                            drawPath(
                                path = warpedShapePath,
                                color = drawSolidColor.copy(alpha = strokeAlpha),
                                style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                    } finally {
                        if (shapeIsoSave != -1) {
                            drawContext.canvas.nativeCanvas.restoreToCount(shapeIsoSave)
                        }
                    }
                }

                LayerKind.BEZIER -> {
                    val fillEnabled = layer.isPathFilled && layer.fill.mode != FillMode.NONE
                    if (fillEnabled && layer.fill.opacity > 0.002f && effectiveLayerOpacity > 0.002f) {
                        if (fillBrush != null) {
                            drawPath(
                                path = warpedShapePath,
                                brush = fillBrush,
                                alpha = longShadowFillMult
                            )
                        } else if (effectiveFillAlpha > 0.002f) {
                            drawPath(
                                path = warpedShapePath,
                                color = solidColor
                            )
                        }
                    }
                    // Shape Texture / Pattern Fill Clipped to Bezier Path
                    val shapeTex = layer.shapeTexture
                    if (layer.isPathFilled && shapeTex.enabled && (shapeTex.assetUri.isNotBlank() || shapeTex.originalSourceUri.isNotBlank() || shapeTex.backupDataUrl.isNotBlank()) && shapeTex.opacityPct > 0.1f && effectiveLayerOpacity > 0.002f) {
                        val texBmp = if (renderCtx.isExport) {
                            renderCtx.resolveHydratedBitmap(
                                layerId = layer.id,
                                originalSourceUri = shapeTex.resolvedOriginalSourceUri(),
                                imageUri = shapeTex.assetUri,
                                isShapeTexture = true
                            ) ?: if (renderCtx.allowProxyFallback) {
                                AssetImportEngine.getCachedBitmap(
                                    uriString = shapeTex.resolvedOriginalSourceUri(),
                                    backupDataUrl = shapeTex.backupDataUrl,
                                    preferHdOriginal = true,
                                    forceTier = AssetImportEngine.ProxyTier.TIER_1_ORIGINAL
                                )
                            } else null
                        } else {
                            AssetImportEngine.getCachedBitmap(
                                uriString = shapeTex.assetUri.ifBlank { shapeTex.originalSourceUri },
                                backupDataUrl = shapeTex.backupDataUrl,
                                preferHdOriginal = isTier1Hd,
                                forceTier = targetProxyTier
                            )
                        }
                        if (texBmp != null && !texBmp.isRecycled) {
                            clipPath(warpedShapePath) {
                                val scaleFactor = (shapeTex.scalePct / 100f).coerceIn(0.1f, 3.0f)
                                val (dstW, dstH) = if (shapeTex.maintainRatio) {
                                    val imgAspect = texBmp.width.toFloat() / texBmp.height.coerceAtLeast(1).toFloat()
                                    val boxAspect = bounds.width / bounds.height.coerceAtLeast(1f)
                                    val baseW = if (imgAspect >= boxAspect) bounds.height * imgAspect else bounds.width
                                    val baseH = if (imgAspect >= boxAspect) bounds.height else bounds.width / imgAspect.coerceAtLeast(0.01f)
                                    (baseW * scaleFactor) to (baseH * scaleFactor)
                                } else {
                                    (bounds.width * scaleFactor) to (bounds.height * scaleFactor)
                                }
                                val dx = (shapeTex.offsetXPct / 100f) * bounds.width
                                val dy = (shapeTex.offsetYPct / 100f) * bounds.height
                                val dstLeft = bounds.center.x - dstW * 0.5f + dx
                                val dstTop = bounds.center.y - dstH * 0.5f + dy
                                val texAlpha = ((shapeTex.opacityPct / 100f) * effectiveLayerOpacity).coerceIn(0f, 1f)
                                drawImage(
                                    image = texBmp.asImageBitmap(),
                                    dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                                    dstSize = IntSize(
                                        dstW.roundToInt().coerceAtLeast(1),
                                        dstH.roundToInt().coerceAtLeast(1)
                                    ),
                                    alpha = texAlpha,
                                    filterQuality = activeFilterQuality
                                )
                            }
                        }
                    }
                    val strokeW = layer.strokeThickness.coerceAtLeast(if (fillEnabled) 0f else 4f)
                    if (strokeW > 0.5f && effectiveLayerOpacity > 0.002f) {
                        val strokeAlpha = (rawSolid.alpha * layer.fill.opacity.coerceAtLeast(0.05f) * effectiveLayerOpacity).coerceIn(0.05f, 1f)
                        if (fillBrush != null && !fillEnabled) {
                            drawPath(
                                path = warpedShapePath,
                                brush = fillBrush,
                                alpha = longShadowFillMult,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        } else {
                            drawPath(
                                path = warpedShapePath,
                                color = solidColor.copy(alpha = strokeAlpha),
                                style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                }

                LayerKind.IMAGE -> {
                    val bmp = if (renderCtx.isExport) {
                        renderCtx.resolveHydratedBitmap(
                            layerId = layer.id,
                            originalSourceUri = layer.resolvedOriginalSourceUri(),
                            imageUri = layer.imageUri,
                            isShapeTexture = false
                        ) ?: if (renderCtx.allowProxyFallback) {
                            AssetImportEngine.getCachedBitmap(
                                uriString = layer.resolvedOriginalSourceUri(),
                                backupDataUrl = layer.backupDataUrl,
                                preferHdOriginal = true,
                                forceTier = AssetImportEngine.ProxyTier.TIER_1_ORIGINAL
                            )
                        } else null
                    } else {
                        AssetImportEngine.getCachedBitmap(
                            uriString = layer.imageUri ?: layer.originalSourceUri,
                            backupDataUrl = layer.backupDataUrl,
                            preferHdOriginal = isTier1Hd,
                            forceTier = targetProxyTier
                        )
                    }
                    if (effectiveLayerOpacity > 0.002f) {
                        clipPath(warpedShapePath) {
                            if (bmp != null && !bmp.isRecycled) {
                                val imageFilter = ColorProfileEngine.buildColorFilterForFxStack(
                                    fxStack = emptyList(),
                                    imageAdjust = layer.imageAdjust
                                )
                                val safeSrc = com.zenith.studio.domain.rendering.BitmapBoundsGuard.safeSrcRectForNormalizedCrop(
                                    srcWidth = bmp.width,
                                    srcHeight = bmp.height,
                                    cropLeft = layer.imageAdjust.cropLeft,
                                    cropTop = layer.imageAdjust.cropTop,
                                    cropRight = layer.imageAdjust.cropRight,
                                    cropBottom = layer.imageAdjust.cropBottom
                                )

                                drawImage(
                                    image = bmp.asImageBitmap(),
                                    srcOffset = safeSrc.toComposeOffset(),
                                    srcSize = safeSrc.toComposeSize(),
                                    dstOffset = IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()),
                                    dstSize = IntSize(
                                        bounds.width.roundToInt().coerceAtLeast(1),
                                        bounds.height.roundToInt().coerceAtLeast(1)
                                    ),
                                    alpha = effectiveLayerOpacity,
                                    colorFilter = imageFilter,
                                    filterQuality = activeFilterQuality
                                )
                            }
                        }
                    }
                }

                LayerKind.BRUSH -> {
                    drawRasterBrushLayer(
                        layer = layer,
                        artboardBgColor = artboardBgColor,
                        fallbackColor = solidColor
                    )
                }

                LayerKind.TEXT -> {
                    drawTypographyLayer(
                        layer = layer,
                        bounds = bounds,
                        solidColor = solidColor,
                        colorProfile = colorProfile,
                        forceOpaqueSilhouette = false
                    )
                }

                LayerKind.GROUP, LayerKind.ADJUSTMENT -> Unit
            }

            if (hasNonBrushErasers) {
                with(com.zenith.studio.domain.rendering.FreehandBrushEngine) {
                    applyLayerEraserStrokesIfPresent(
                        layer = layer,
                        activeScratchpadStroke = null,
                        isSelectedLayer = false
                    )
                }
            }
        } finally {
            if (eraseSaveCount != -1) {
                drawContext.canvas.nativeCanvas.restoreToCount(eraseSaveCount)
            }
        }
    }

    private fun DrawScope.renderTrueGeometric3DLayer(
        layer: LayerModel,
        bounds: Rect,
        warpedShapePath: Path,
        solidColor: Color,
        colorProfile: ColorProfile,
        effectiveLayerOpacity: Float,
        renderCtx: com.zenith.studio.domain.rendering.CanvasRenderContext,
        isTier1Hd: Boolean,
        targetProxyTier: AssetImportEngine.ProxyTier,
        activeFilterQuality: androidx.compose.ui.graphics.FilterQuality,
        isInteracting: Boolean
    ): Boolean {
        val td = layer.threeD
        val rectF = android.graphics.RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
        val primaryColor = if (layer.fill.mode == FillMode.GRADIENT && layer.fill.stops.isNotEmpty()) {
            ColorProfileEngine.applyColorProfile(Color(layer.fill.stops.first().colorArgb.toInt()), colorProfile)
        } else {
            solidColor
        }
        val frontArgb = android.graphics.Color.argb(
            255,
            (primaryColor.red * 255f).roundToInt().coerceIn(0, 255),
            (primaryColor.green * 255f).roundToInt().coerceIn(0, 255),
            (primaryColor.blue * 255f).roundToInt().coerceIn(0, 255)
        )
        val frontTextureBmp = when {
            layer.kind == LayerKind.IMAGE -> {
                if (renderCtx.isExport) {
                    renderCtx.resolveHydratedBitmap(
                        layerId = layer.id,
                        originalSourceUri = layer.resolvedOriginalSourceUri(),
                        imageUri = layer.imageUri,
                        isShapeTexture = false
                    ) ?: AssetImportEngine.getCachedBitmap(
                        uriString = layer.resolvedOriginalSourceUri(),
                        backupDataUrl = layer.backupDataUrl,
                        preferHdOriginal = true,
                        forceTier = AssetImportEngine.ProxyTier.TIER_1_ORIGINAL
                    )
                } else {
                    AssetImportEngine.getCachedBitmap(
                        uriString = layer.imageUri ?: layer.originalSourceUri,
                        backupDataUrl = layer.backupDataUrl,
                        preferHdOriginal = isTier1Hd,
                        forceTier = targetProxyTier
                    )
                }
            }
            layer.shapeTexture.enabled && (
                layer.shapeTexture.assetUri.isNotBlank() ||
                    layer.shapeTexture.originalSourceUri.isNotBlank() ||
                    layer.shapeTexture.backupDataUrl.isNotBlank()
                ) -> {
                val shapeTex = layer.shapeTexture
                if (renderCtx.isExport) {
                    renderCtx.resolveHydratedBitmap(
                        layerId = layer.id,
                        originalSourceUri = shapeTex.resolvedOriginalSourceUri(),
                        imageUri = shapeTex.assetUri,
                        isShapeTexture = true
                    ) ?: AssetImportEngine.getCachedBitmap(
                        uriString = shapeTex.resolvedOriginalSourceUri(),
                        backupDataUrl = shapeTex.backupDataUrl,
                        preferHdOriginal = true,
                        forceTier = AssetImportEngine.ProxyTier.TIER_1_ORIGINAL
                    )
                } else {
                    AssetImportEngine.getCachedBitmap(
                        uriString = shapeTex.assetUri.ifBlank { shapeTex.originalSourceUri },
                        backupDataUrl = shapeTex.backupDataUrl,
                        preferHdOriginal = isTier1Hd,
                        forceTier = targetProxyTier
                    )
                }
            }
            layer.fill.mode == FillMode.GRADIENT && layer.fill.stops.size >= 2 -> {
                getOrBuildGradientAlbedoBitmap(layer, colorProfile)
            }
            else -> null
        }

        val rendered = com.zenith.studio.domain.three3d.Layer3DGeometryEngine.renderLayer3DBitmap(
            cacheKeySeed = "${layer.id}_${layer.kind}_${layer.shapeId}_${layer.shapeParams.hashCode()}_${layer.bezierNodes.hashCode()}_${layer.fill.mode}",
            path = if (layer.kind == LayerKind.IMAGE) null else warpedShapePath.asAndroidPath(),
            bounds = rectF,
            state = td,
            frontColorArgb = frontArgb,
            frontTextureBitmap = frontTextureBmp,
            renderScale = renderCtx.scale,
            isInteracting = isInteracting
        ) ?: return false

        drawImage(
            image = rendered.bitmap.asImageBitmap(),
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(rendered.bitmap.width, rendered.bitmap.height),
            dstOffset = IntOffset(rendered.drawLeft.roundToInt(), rendered.drawTop.roundToInt()),
            dstSize = IntSize(
                rendered.drawWidth.roundToInt().coerceAtLeast(1),
                rendered.drawHeight.roundToInt().coerceAtLeast(1)
            ),
            alpha = effectiveLayerOpacity,
            filterQuality = activeFilterQuality
        )
        return true
    }

    /**
     * Wraps [layer.textContent] to fit inside [boxWidthPx] using Android `StaticLayout.Builder`
     * (`BreakStrategy.SIMPLE`, matching `layer.textAlign`) plus a deterministic word-wrap check
     * so shrinking a text box's width automatically wraps words onto multiple lines (`"ZENITH"\n"STUDIO"`).
     */
    fun computeWrappedTextLines(
        layer: LayerModel,
        boxWidthPx: Float = layer.transform.width,
        configuredPaint: Paint? = null
    ): Pair<List<String>, Float> {
        val fontSizePx = layer.fontSize.coerceIn(4f, 500f)
        val lineMult = layer.lineSpacing.coerceIn(0.50f, 3.50f)
        val lineHeight = fontSizePx * lineMult
        val usableWidthPx = (boxWidthPx - 16f).coerceAtLeast(fontSizePx * 0.65f)
        val widthInt = usableWidthPx.roundToInt().coerceAtLeast(1)

        val baseTypeface = FontCatalog.resolveAndroidTypeface(
            context = null,
            fontAssetId = layer.fontAssetId,
            fallbackFamily = layer.fontFamily,
            customFilePath = layer.customFontPath
        )
        val tf = com.zenithstudio.text.FontAutoResolver.resolveTypefaceWithExactWeight(
            baseTypeface = baseTypeface,
            fontSpec = "${layer.fontAssetId} ${layer.name}",
            isBold = layer.isBold,
            isItalic = layer.isItalic
        )

        val textPaint = android.text.TextPaint(configuredPaint ?: Paint(Paint.ANTI_ALIAS_FLAG)).apply {
            typeface = tf
            textSize = fontSizePx
            letterSpacing = layer.letterSpacing.coerceIn(-0.50f, 5.00f)
        }

        val rawText = layer.textContent.ifEmpty { " " }
        val alignment = when (layer.textAlign) {
            TextAlignMode.LEFT -> android.text.Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.CENTER -> android.text.Layout.Alignment.ALIGN_CENTER
            TextAlignMode.RIGHT -> android.text.Layout.Alignment.ALIGN_OPPOSITE
        }

        val staticLayout = android.text.StaticLayout.Builder
            .obtain(rawText, 0, rawText.length, textPaint, widthInt)
            .setAlignment(alignment)
            .setLineSpacing(0f, lineMult)
            .setIncludePad(false)
            .setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE)
            .build()

        val layoutLines = mutableListOf<String>()
        for (i in 0 until staticLayout.lineCount) {
            val start = staticLayout.getLineStart(i)
            val end = staticLayout.getLineEnd(i)
            val sub = rawText.substring(start, end).trimEnd('\n', '\r')
            layoutLines.add(sub)
        }

        // Measure helper that falls back to character-width estimation if running under a stubbed JVM font metric
        fun measureSegmentPx(segment: String): Float {
            if (segment.isEmpty()) return 0f
            val measured = textPaint.measureText(segment)
            val fallbackCharW = fontSizePx * (0.58f + layer.letterSpacing.coerceIn(-0.50f, 5.00f).coerceAtLeast(0f) * 0.5f)
            return max(measured, segment.length * fallbackCharW)
        }

        val finalLines = mutableListOf<String>()
        for (candidate in layoutLines) {
            if (measureSegmentPx(candidate.trim()) <= usableWidthPx || candidate.trim().length <= 1) {
                finalLines.add(candidate.trim().ifEmpty { " " })
            } else {
                // Reflow words onto new lines when candidate exceeds usableWidthPx
                val words = candidate.trim().split(Regex("\\s+"))
                var currentLine = ""
                for (word in words) {
                    val testLine = if (currentLine.isEmpty()) word else "$currentLine $word"
                    if (measureSegmentPx(testLine) <= usableWidthPx) {
                        currentLine = testLine
                    } else {
                        if (currentLine.isNotEmpty()) {
                            finalLines.add(currentLine)
                            currentLine = ""
                        }
                        if (measureSegmentPx(word) <= usableWidthPx || word.length <= 1) {
                            currentLine = word
                        } else {
                            // Word itself is wider than the narrow box: break by characters
                            var charChunk = ""
                            for (ch in word) {
                                val nextChunk = charChunk + ch
                                if (measureSegmentPx(nextChunk) <= usableWidthPx || charChunk.isEmpty()) {
                                    charChunk = nextChunk
                                } else {
                                    finalLines.add(charChunk)
                                    charChunk = ch.toString()
                                }
                            }
                            currentLine = charChunk
                        }
                    }
                }
                if (currentLine.isNotEmpty()) {
                    finalLines.add(currentLine)
                }
            }
        }

        if (finalLines.isEmpty()) {
            finalLines.add(" ")
        }
        val computedHeight = max(
            staticLayout.height.toFloat(),
            finalLines.size * lineHeight + 16f
        )
        return finalLines to computedHeight
    }

    private class CustomSpanMetricAffectingSpan(
        private val customTypeface: Typeface,
        private val glowRadiusPx: Float,
        private val glowColorInt: Int,
        private val explicitSolidColorInt: Int? = null,
        private val clearLayerShader: Boolean = false,
        private val gradientShader: android.graphics.Shader? = null,
        private val strokeWidthPx: Float = 0f
    ) : android.text.style.MetricAffectingSpan() {
        override fun updateMeasureState(textPaint: android.text.TextPaint) {
            textPaint.typeface = customTypeface
        }

        override fun updateDrawState(tp: android.text.TextPaint) {
            tp.typeface = customTypeface
            when {
                gradientShader != null -> {
                    tp.color = android.graphics.Color.WHITE
                    tp.shader = gradientShader
                }
                clearLayerShader && explicitSolidColorInt != null -> {
                    tp.shader = null
                    tp.color = explicitSolidColorInt
                }
                explicitSolidColorInt != null -> {
                    tp.color = explicitSolidColorInt
                }
            }
            if (strokeWidthPx > 0.5f) {
                tp.style = Paint.Style.FILL_AND_STROKE
                tp.strokeWidth = strokeWidthPx
            }
            if (glowRadiusPx > 0.5f) {
                tp.setShadowLayer(glowRadiusPx, 0f, 0f, glowColorInt)
            }
        }
    }

    /**
     * Builds an Android [android.text.SpannableStringBuilder] applying all substring [LayerModel.spans]
     * (`fontSizeSp`, `fontFamily` / `customFontPath`, `colorArgb`, `isGradient`, `gradientEndColorArgb`,
     * `gradientAngle`, `backgroundColorArgb`, `isBold`, `isItalic`, `isUnderline`, `isStrikethrough`, `glowRadius`).
     */
    fun buildSpannableForTextLayer(
        layer: LayerModel,
        defaultColorInt: Int,
        hasGradientShader: Boolean = false,
        bounds: Rect? = null,
        forceUniformColorAndClearShader: Boolean = false
    ): android.text.SpannableStringBuilder {
        val rawText = layer.textContent.ifEmpty { " " }
        val ssb = android.text.SpannableStringBuilder(rawText)
        val len = rawText.length
        val layerOpacity = layer.opacity.coerceIn(0f, 1f)

        for (span in layer.spans) {
            val s = span.start.coerceIn(0, len)
            val e = span.end.coerceIn(0, len)
            if (e <= s) continue

            val sizePx = (span.fontSizeSp ?: layer.fontSize).coerceIn(4f, 1000f).roundToInt()
            ssb.setSpan(
                android.text.style.AbsoluteSizeSpan(sizePx, false),
                s,
                e,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            val rawCol = Color((span.colorArgb ?: defaultColorInt.toLong()).toInt())
            val fgInt = android.graphics.Color.argb(
                (rawCol.alpha * layerOpacity * 255f).roundToInt().coerceIn(0, 255),
                (rawCol.red * 255f).roundToInt().coerceIn(0, 255),
                (rawCol.green * 255f).roundToInt().coerceIn(0, 255),
                (rawCol.blue * 255f).roundToInt().coerceIn(0, 255)
            )

            var spanGradientShader: android.graphics.Shader? = null
            var explicitSolidColor: Int? = null
            var clearShaderForSpan = false

            if (!forceUniformColorAndClearShader) {
                if (span.isGradient) {
                    val endRawCol = Color((span.gradientEndColorArgb ?: 0xFFA855F7L).toInt())
                    val endInt = android.graphics.Color.argb(
                        (endRawCol.alpha * layerOpacity * 255f).roundToInt().coerceIn(0, 255),
                        (endRawCol.red * 255f).roundToInt().coerceIn(0, 255),
                        (endRawCol.green * 255f).roundToInt().coerceIn(0, 255),
                        (endRawCol.blue * 255f).roundToInt().coerceIn(0, 255)
                    )
                    val spanBoxW = (bounds?.width ?: (sizePx * (e - s) * 0.65f)).coerceAtLeast(32f)
                    val spanBoxH = (bounds?.height ?: sizePx.toFloat()).coerceAtLeast(32f)
                    val rad = Math.toRadians(span.gradientAngle.toDouble())
                    val cx = spanBoxW * 0.5f
                    val cy = spanBoxH * 0.5f
                    val halfSpan = max(spanBoxW, spanBoxH) * 0.5f
                    val gx0 = cx - cos(rad).toFloat() * halfSpan
                    val gy0 = cy - sin(rad).toFloat() * halfSpan
                    val gx1 = cx + cos(rad).toFloat() * halfSpan
                    val gy1 = cy + sin(rad).toFloat() * halfSpan
                    spanGradientShader = android.graphics.LinearGradient(
                        gx0,
                        gy0,
                        gx1,
                        gy1,
                        intArrayOf(fgInt, endInt),
                        floatArrayOf(0f, 1f),
                        android.graphics.Shader.TileMode.CLAMP
                    )
                } else if (span.colorArgb != null) {
                    explicitSolidColor = fgInt
                    clearShaderForSpan = true
                } else if (!hasGradientShader) {
                    explicitSolidColor = fgInt
                }

                val bgArgb = span.bgHighlightColorArgb ?: 0L
                if ((bgArgb ushr 24) > 0L) {
                    val bgCol = Color(bgArgb.toInt())
                    val bgInt = android.graphics.Color.argb(
                        (bgCol.alpha * layerOpacity * 255f).roundToInt().coerceIn(0, 255),
                        (bgCol.red * 255f).roundToInt().coerceIn(0, 255),
                        (bgCol.green * 255f).roundToInt().coerceIn(0, 255),
                        (bgCol.blue * 255f).roundToInt().coerceIn(0, 255)
                    )
                    ssb.setSpan(
                        android.text.style.BackgroundColorSpan(bgInt),
                        s,
                        e,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }

            if (span.isUnderlined) {
                ssb.setSpan(
                    android.text.style.UnderlineSpan(),
                    s,
                    e,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            if (span.isStrikethrough) {
                ssb.setSpan(
                    android.text.style.StrikethroughSpan(),
                    s,
                    e,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }

            val spanBaseTf = FontCatalog.resolveAndroidTypeface(
                context = null,
                fontAssetId = span.fontAssetId.ifBlank { layer.fontAssetId },
                fallbackFamily = span.fontFamily ?: layer.fontFamily,
                customFilePath = span.customFontPath ?: layer.customFontPath
            )
            val resolvedSpanTf = com.zenithstudio.text.FontAutoResolver.resolveTypefaceWithExactWeight(
                baseTypeface = spanBaseTf,
                fontSpec = span.fontAssetId.ifBlank { layer.fontAssetId },
                isBold = span.isBold,
                isItalic = span.isItalic
            )
            ssb.setSpan(
                CustomSpanMetricAffectingSpan(
                    customTypeface = resolvedSpanTf,
                    glowRadiusPx = if (forceUniformColorAndClearShader) 0f else span.glowRadius,
                    glowColorInt = fgInt,
                    explicitSolidColorInt = explicitSolidColor,
                    clearLayerShader = clearShaderForSpan,
                    gradientShader = spanGradientShader,
                    strokeWidthPx = if (forceUniformColorAndClearShader) 0f else span.strokeWidth
                ),
                s,
                e,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return ssb
    }

    fun computeWrappedTextHeight(layer: LayerModel, boxWidthPx: Float = layer.transform.width): Float {
        return runCatching {
            if (layer.spans.isNotEmpty()) {
                val baseHeight = computeWrappedTextLines(layer, boxWidthPx).second
                val maxSpanSize = layer.spans.maxOfOrNull { it.fontSizeSp ?: layer.fontSize } ?: layer.fontSize
                val ratio = (maxSpanSize / layer.fontSize.coerceIn(4f, 500f)).coerceAtLeast(1f)
                return@runCatching max(baseHeight, baseHeight * minOf(ratio, 2.5f))
            }
            computeWrappedTextLines(layer, boxWidthPx).second
        }.getOrElse {
            layer.transform.height
        }
    }

    private fun buildLinearGradientShaderForAngle(
        bounds: Rect,
        startColorArgb: Long,
        endColorArgb: Long,
        opacity: Float,
        angleDeg: Float
    ): android.graphics.Shader {
        val c1 = Color(startColorArgb.toInt())
        val c2 = Color(endColorArgb.toInt())
        val a1 = (c1.alpha * opacity * 255f).roundToInt().coerceIn(0, 255)
        val a2 = (c2.alpha * opacity * 255f).roundToInt().coerceIn(0, 255)
        val col1Int = android.graphics.Color.argb(a1, (c1.red * 255f).roundToInt(), (c1.green * 255f).roundToInt(), (c1.blue * 255f).roundToInt())
        val col2Int = android.graphics.Color.argb(a2, (c2.red * 255f).roundToInt(), (c2.green * 255f).roundToInt(), (c2.blue * 255f).roundToInt())
        val rad = Math.toRadians(angleDeg.toDouble())
        val cx = bounds.center.x
        val cy = bounds.center.y
        val halfSpan = max(bounds.width, bounds.height).coerceAtLeast(16f) * 0.5f
        val x0 = cx - cos(rad).toFloat() * halfSpan
        val y0 = cy - sin(rad).toFloat() * halfSpan
        val x1 = cx + cos(rad).toFloat() * halfSpan
        val y1 = cy + sin(rad).toFloat() * halfSpan
        return android.graphics.LinearGradient(
            x0, y0, x1, y1,
            intArrayOf(col1Int, col2Int),
            floatArrayOf(0f, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
    }

    internal data class CurvedGlyphPlacement(
        val ch: String,
        val globalIndex: Int,
        val x: Float,
        val y: Float,
        val rotationDeg: Float,
        val advanceW: Float,
        val baselineShiftY: Float,
        val span: com.zenith.studio.data.models.TextSpanStyleItem? = null
    )

    /**
     * Computes the required selection bounding box `(width, height)` for a curved or path-wrapped text layer.
     */
    fun computeCurvedTextBoundingSize(layer: LayerModel): Pair<Float, Float> {
        val mode = layer.effectiveTextPathMode()
        if (mode != com.zenith.studio.data.models.TextPathMode.NONE &&
            mode != com.zenith.studio.data.models.TextPathMode.CIRCLE_ARC
        ) {
            val r = layer.textPathRadiusPx.coerceIn(40f, 2000f)
            val edgeOff = kotlin.math.abs(layer.textPathEdgeOffsetPx)
            val pad = layer.fontSize.coerceIn(8f, 500f) * 2.5f + edgeOff * 2f
            val boxDim = (r * 2f + pad).coerceAtLeast(220f)
            return Pair(max(layer.transform.width, boxDim), max(layer.transform.height, boxDim))
        }
        val curveDeg = layer.textCurveAngle.coerceIn(-360f, 360f)
        val absDeg = kotlin.math.abs(curveDeg)
        if (absDeg < 0.5f && mode != com.zenith.studio.data.models.TextPathMode.CIRCLE_ARC) {
            return Pair(layer.transform.width, computeWrappedTextHeight(layer, layer.transform.width))
        }
        val fontSizePx = layer.fontSize.coerceIn(4f, 500f)
        val letterSpacingEm = layer.letterSpacing.coerceIn(-0.50f, 5.00f)
        val letterSpacingPx = letterSpacingEm * fontSizePx
        val lineMult = layer.lineSpacing.coerceIn(0.50f, 3.50f)
        val lineHeightPx = fontSizePx * lineMult
        val rawLines = layer.textContent.ifEmpty { "Text" }.split("\n")
        val maxChars = rawLines.maxOfOrNull { it.length }?.coerceAtLeast(1) ?: 1
        // Estimate advance length using Paint or conservative 0.62 * fontSize fallback in pure JVM
        val approxLineAdvance = runCatching {
            val baseTypeface = FontCatalog.resolveAndroidTypeface(
                context = null,
                fontAssetId = layer.fontAssetId,
                fallbackFamily = layer.fontFamily,
                customFilePath = layer.customFontPath
            )
            val tf = com.zenithstudio.text.FontAutoResolver.resolveTypefaceWithExactWeight(
                baseTypeface = baseTypeface,
                fontSpec = "${layer.fontAssetId} ${layer.name}",
                isBold = layer.isBold,
                isItalic = layer.isItalic
            )
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf
                textSize = fontSizePx
            }
            rawLines.maxOfOrNull { ln ->
                var sum = 0f
                for (i in ln.indices) {
                    val w = p.measureText(ln, i, i + 1)
                    sum += if (w > 0f) w else fontSizePx * 0.6f
                }
                sum + max(0, ln.length - 1) * letterSpacingPx
            } ?: (maxChars * fontSizePx * 0.62f)
        }.getOrDefault(maxChars * fontSizePx * 0.62f + max(0, maxChars - 1) * letterSpacingPx)
            .let { raw -> if (absDeg >= 355f) raw + fontSizePx * 0.35f else raw }
            .coerceAtLeast(fontSizePx * 1.5f)

        val effectiveDeg = if (absDeg < 0.5f) 180f else absDeg
        val theta = max(effectiveDeg, 0.5f) * (Math.PI.toFloat() / 180f)
        val radius = max(approxLineAdvance, 1f) / theta + kotlin.math.abs(layer.textPathEdgeOffsetPx)
        val halfTheta = theta * 0.5f
        val sinHalf = if (halfTheta >= (Math.PI * 0.5).toFloat()) 1f else sin(halfTheta.toDouble()).toFloat()
        val cosHalf = if (halfTheta >= Math.PI.toFloat()) -1f else cos(halfTheta.toDouble()).toFloat()
        val multiLineExpand = (rawLines.size - 1).coerceAtLeast(0) * lineHeightPx
        val pad = fontSizePx * 2.5f + multiLineExpand
        val reqW = (2f * radius * sinHalf + pad).coerceAtLeast(fontSizePx * 3.0f)
        val reqH = (radius * (1f - cosHalf) + pad).coerceAtLeast(fontSizePx * 2.5f)
        return Pair(reqW, reqH)
    }

    /**
     * Computes exact polar or arbitrary contour arc-length character placements for curved & path-wrapped text.
     */
    internal fun computeCurvedLinePlacements(
        layer: LayerModel,
        bounds: Rect,
        basePaint: Paint? = null
    ): List<CurvedGlyphPlacement> {
        if (com.zenith.studio.domain.rendering.TextPathEngine.isTextPathActive(layer)) {
            return com.zenith.studio.domain.rendering.TextPathEngine.computePathPlacements(
                layer = layer,
                bounds = bounds,
                basePaint = basePaint
            )
        }
        return emptyList()
    }

    @Suppress("unused")
    private fun legacyComputeCurvedLinePlacementsUnused(
        layer: LayerModel,
        bounds: Rect,
        basePaint: Paint? = null
    ): List<CurvedGlyphPlacement> {
        val curveDeg = layer.textCurveAngle.coerceIn(-360f, 360f)
        val absDeg = kotlin.math.abs(curveDeg)
        if (absDeg < 0.5f) return emptyList()

        val rawText = layer.textContent.ifEmpty { " " }
        val explicitLines = rawText.split("\n")
        val fontSizePx = layer.fontSize.coerceIn(4f, 500f)
        val letterSpacingPx = layer.letterSpacing.coerceIn(-0.50f, 5.00f) * fontSizePx
        val lineMult = layer.lineSpacing.coerceIn(0.50f, 3.50f)
        val lineHeightPx = fontSizePx * lineMult
        val theta = max(absDeg, 0.5f) * (Math.PI.toFloat() / 180f)
        val cx = bounds.center.x
        val cy = bounds.center.y
        val measurePaint = runCatching {
            if (basePaint != null) {
                Paint(basePaint).apply {
                    textAlign = Paint.Align.LEFT
                    letterSpacing = 0f
                }
            } else null
        }.getOrNull()
        val baselineShift = runCatching {
            if (measurePaint != null) {
                val d = measurePaint.descent()
                val a = measurePaint.ascent()
                if (d != 0f || a != 0f) -(d + a) * 0.5f else fontSizePx * 0.34f
            } else {
                fontSizePx * 0.34f
            }
        }.getOrDefault(fontSizePx * 0.34f)

        val placements = ArrayList<CurvedGlyphPlacement>(rawText.length)
        var globalCursor = 0
        val lineCount = explicitLines.size

        for ((lineIdx, line) in explicitLines.withIndex()) {
            if (line.isEmpty()) {
                globalCursor += 1
                continue
            }
            val n = line.length
            val charWidths = FloatArray(n)
            val charSpans = arrayOfNulls<com.zenith.studio.data.models.TextSpanStyleItem>(n)
            var rawAdvance = 0f
            for (i in 0 until n) {
                val gIdx = globalCursor + i
                val activeSpan = layer.spans.lastOrNull { gIdx >= it.start && gIdx < it.end }
                charSpans[i] = activeSpan
                val spanScale = if (activeSpan?.fontSizeSp != null && fontSizePx > 0f) {
                    (activeSpan.fontSizeSp / fontSizePx).coerceIn(0.25f, 4.0f)
                } else 1f
                val measured = runCatching {
                    measurePaint?.measureText(line, i, i + 1)?.times(spanScale) ?: 0f
                }.getOrDefault(0f)
                val w = if (measured > 0.1f) measured else (fontSizePx * 0.58f * spanScale)
                charWidths[i] = w
                rawAdvance += w
            }
            val totalAdvanceWithoutSeam = rawAdvance + max(0, n - 1) * letterSpacingPx
            val seamExtra = if (absDeg >= 355f) fontSizePx * 0.35f else 0f
            val arcLengthForRadius = max(totalAdvanceWithoutSeam + seamExtra, 1f)
            val baseRadius = arcLengthForRadius / theta
            val lineRadialOffset = (lineIdx - (lineCount - 1) * 0.5f) * lineHeightPx
            val centerInterp = (1f - (theta / Math.PI.toFloat())).coerceIn(0f, 1f)

            val cyCircle = if (curveDeg > 0f) {
                cy + baseRadius * centerInterp
            } else {
                cy - baseRadius * centerInterp
            }
            val effectiveRadius = if (curveDeg > 0f) {
                max(8f, baseRadius - lineRadialOffset)
            } else {
                max(8f, baseRadius + lineRadialOffset)
            }

            var cursorAdvance = 0f
            for (i in 0 until n) {
                val w = charWidths[i]
                val dCenter = cursorAdvance + w * 0.5f
                val sDist = dCenter - totalAdvanceWithoutSeam * 0.5f
                val alphaRad = sDist / baseRadius
                val sinA = sin(alphaRad.toDouble()).toFloat()
                val cosA = cos(alphaRad.toDouble()).toFloat()
                val xPos = cx + effectiveRadius * sinA
                val yPos = if (curveDeg > 0f) {
                    cyCircle - effectiveRadius * cosA
                } else {
                    cyCircle + effectiveRadius * cosA
                }
                val rotDeg = if (curveDeg > 0f) {
                    Math.toDegrees(alphaRad.toDouble()).toFloat()
                } else {
                    -Math.toDegrees(alphaRad.toDouble()).toFloat()
                }
                placements.add(
                    CurvedGlyphPlacement(
                        ch = line.substring(i, i + 1),
                        globalIndex = globalCursor + i,
                        x = xPos,
                        y = yPos,
                        rotationDeg = rotDeg,
                        advanceW = w,
                        baselineShiftY = baselineShift,
                        span = charSpans[i]
                    )
                )
                cursorAdvance += w + letterSpacingPx
            }
            globalCursor += n + 1
        }
        return placements
    }

    private fun buildTypographyGlyphPath(
        lines: List<String>,
        textPaint: Paint,
        anchorX: Float,
        startBaselineY: Float,
        lineHeight: Float,
        layer: LayerModel? = null,
        bounds: Rect? = null
    ): android.graphics.Path {
        val fullPath = android.graphics.Path()
        if (layer != null && bounds != null && com.zenith.studio.domain.rendering.TextPathEngine.isTextPathActive(layer)) {
            val placements = computeCurvedLinePlacements(layer, bounds, textPaint)
            val charPath = android.graphics.Path()
            val matrix = android.graphics.Matrix()
            val glyphPaint = Paint(textPaint).apply {
                textAlign = Paint.Align.LEFT
                letterSpacing = 0f
            }
            for (p in placements) {
                if (p.ch.isBlank()) continue
                charPath.reset()
                glyphPaint.getTextPath(p.ch, 0, p.ch.length, -p.advanceW * 0.5f, p.baselineShiftY, charPath)
                matrix.reset()
                matrix.postRotate(p.rotationDeg)
                matrix.postTranslate(p.x, p.y)
                charPath.transform(matrix)
                fullPath.addPath(charPath)
            }
            return fullPath
        }
        val linePath = android.graphics.Path()
        var by = startBaselineY
        for (line in lines) {
            if (line.isNotEmpty()) {
                linePath.reset()
                textPaint.getTextPath(line, 0, line.length, anchorX, by, linePath)
                fullPath.addPath(linePath)
            }
            by += lineHeight
        }
        return fullPath
    }

    private fun drawTypographyPassLinesOrSpans(
        native: android.graphics.Canvas,
        layer: LayerModel,
        bounds: Rect,
        lines: List<String>,
        anchorX: Float,
        startBaselineY: Float,
        lineHeight: Float,
        paint: Paint,
        dx: Float = 0f,
        dy: Float = 0f
    ) {
        if (com.zenith.studio.domain.rendering.TextPathEngine.isTextPathActive(layer)) {
            val placements = computeCurvedLinePlacements(layer, bounds, paint)
            val curvedPaint = Paint(paint).apply {
                textAlign = Paint.Align.LEFT
                letterSpacing = 0f
            }
            val existingShader = curvedPaint.shader
            val shaderMatrix = android.graphics.Matrix()
            val identityMatrix = android.graphics.Matrix()
            val baseFontSize = layer.fontSize.coerceIn(4f, 500f)
            for (p in placements) {
                curvedPaint.textSize = p.span?.fontSizeSp?.coerceIn(4f, 500f) ?: baseFontSize
                val drawX = p.x + dx
                val drawY = p.y + dy
                if (existingShader != null) {
                    shaderMatrix.reset()
                    shaderMatrix.postTranslate(-drawX, -drawY)
                    shaderMatrix.postRotate(-p.rotationDeg)
                    existingShader.setLocalMatrix(shaderMatrix)
                }
                native.save()
                native.translate(drawX, drawY)
                native.rotate(p.rotationDeg)
                native.drawText(p.ch, -p.advanceW * 0.5f, p.baselineShiftY, curvedPaint)
                native.restore()
            }
            if (existingShader != null) {
                existingShader.setLocalMatrix(identityMatrix)
            }
            return
        }
        if (layer.spans.isNotEmpty()) {
            val fontSizePx = layer.fontSize.coerceIn(4f, 500f)
            val lineMult = layer.lineSpacing.coerceIn(0.50f, 3.50f)
            val usableWidthInt = (bounds.width - 16f).coerceAtLeast(fontSizePx * 0.65f).roundToInt().coerceAtLeast(1)
            val alignment = when (layer.textAlign) {
                TextAlignMode.LEFT -> android.text.Layout.Alignment.ALIGN_NORMAL
                TextAlignMode.CENTER -> android.text.Layout.Alignment.ALIGN_CENTER
                TextAlignMode.RIGHT -> android.text.Layout.Alignment.ALIGN_OPPOSITE
            }
            val layoutPaint = android.text.TextPaint(paint).apply {
                textAlign = Paint.Align.LEFT
            }
            val spannable = buildSpannableForTextLayer(
                layer = layer,
                defaultColorInt = paint.color,
                hasGradientShader = paint.shader != null,
                bounds = bounds,
                forceUniformColorAndClearShader = true
            )
            val staticLayout = android.text.StaticLayout.Builder
                .obtain(spannable, 0, spannable.length, layoutPaint, usableWidthInt)
                .setAlignment(alignment)
                .setLineSpacing(0f, lineMult)
                .setIncludePad(false)
                .setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE)
                .build()
            val topY = bounds.center.y - (staticLayout.height / 2f) + dy
            val leftX = bounds.left + 8f + dx
            val existingShader = layoutPaint.shader
            if (existingShader != null) {
                val m = scratchMatrixTl.get()!!
                m.setTranslate(-leftX, -topY)
                existingShader.setLocalMatrix(m)
            }
            native.save()
            native.translate(leftX, topY)
            staticLayout.draw(native)
            native.restore()
            if (existingShader != null) {
                existingShader.setLocalMatrix(identityMatrixTl.get()!!)
            }
        } else {
            var by = startBaselineY + dy
            val ax = anchorX + dx
            for (line in lines) {
                native.drawText(line, ax, by, paint)
                by += lineHeight
            }
        }
    }

    /**
     * Stage 1 (Exterior Shadow & Outer Border Pass) for `LayerKind.TEXT`:
     * Executed BEFORE `LayerBitmapCacheManager.drawCachedOrBakeLayer` so exterior Drop Shadows,
     * `fxStack` `drop_shadow` / `outer_glow`, 3D Extrusion, and `OUTSIDE` / `CENTER` Borders are never
     * baked into the interior bitmap or misinterpreted by `Inner Glow` as part of the glyph contour!
     */
    fun DrawScope.drawTypographyExteriorDropShadowsAndBorders(
        layer: LayerModel,
        bounds: Rect,
        colorProfile: ColorProfile = ColorProfile.RGB,
        isInteracting: Boolean = false
    ) {
        val rawSolid = Color(layer.fill.solidColorArgb.toInt())
        val effectiveFillAlpha = if (layer.fill.mode == FillMode.NONE) {
            0f
        } else {
            (rawSolid.alpha * layer.fill.opacity * layer.opacity).coerceIn(0f, 1f)
        }
        val solidColor = ColorProfileEngine.applyColorProfile(rawSolid, colorProfile).copy(alpha = effectiveFillAlpha)

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val baseTypeface = FontCatalog.resolveAndroidTypeface(
                context = null,
                fontAssetId = layer.fontAssetId,
                fallbackFamily = layer.fontFamily,
                customFilePath = layer.customFontPath
            )
            val tf = com.zenithstudio.text.FontAutoResolver.resolveTypefaceWithExactWeight(
                baseTypeface = baseTypeface,
                fontSpec = "${layer.fontAssetId} ${layer.name}",
                isBold = layer.isBold,
                isItalic = layer.isItalic
            )
            val fontSizePx = layer.fontSize.coerceIn(4f, 500f)
            val lineMult = layer.lineSpacing.coerceIn(0.50f, 3.50f)
            val letterSpacingEm = layer.letterSpacing.coerceIn(-0.50f, 5.00f)
            val defaultColorInt = android.graphics.Color.argb(
                (solidColor.alpha * 255f).roundToInt().coerceIn(0, 255),
                (solidColor.red * 255f).roundToInt().coerceIn(0, 255),
                (solidColor.green * 255f).roundToInt().coerceIn(0, 255),
                (solidColor.blue * 255f).roundToInt().coerceIn(0, 255)
            )

            val textPaint = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextFillPaint(
                tf = tf,
                fontSizePx = fontSizePx,
                isUnderlined = layer.isUnderlined,
                letterSpacingEm = letterSpacingEm,
                colorArgbInt = defaultColorInt,
                align = layer.textAlign
            )

            val (lines, _) = computeWrappedTextLines(layer, bounds.width, textPaint)
            val lineHeight = textPaint.textSize * lineMult
            val totalTextHeight = lines.size * lineHeight
            val anchorX = when (layer.textAlign) {
                TextAlignMode.LEFT -> bounds.left + 8f
                TextAlignMode.CENTER -> bounds.center.x
                TextAlignMode.RIGHT -> bounds.right - 8f
            }
            val startBaselineY = bounds.center.y - (totalTextHeight / 2f) + (textPaint.textSize * 0.82f)
            val isTranslucentGrad = hasTranslucentGradient(layer)
            val glyphPath = if (isTranslucentGrad && layer.spans.isEmpty()) {
                buildTypographyGlyphPath(lines, textPaint, anchorX, startBaselineY, lineHeight, layer, bounds)
            } else null

            val activeBorders = layer.borderShadows.filter {
                it.enabled && it.strokeEnabled && it.strokeWidth > 0.5f &&
                    it.resolvedBorderPlacement() != com.zenith.studio.data.models.BorderStrokeType.INSIDE
            }
            var cumulativeTextOutsideWidth = 0f
            val stackedTextBorders = activeBorders.map { item ->
                if (item.resolvedBorderPlacement() == com.zenith.studio.data.models.BorderStrokeType.OUTSIDE) {
                    cumulativeTextOutsideWidth += item.strokeWidth * 2f
                    item to cumulativeTextOutsideWidth
                } else {
                    item to item.strokeWidth
                }
            }

            val behindShadows = layer.borderShadows.filter {
                it.enabled &&
                    !it.isBorderOrStroke() &&
                    it.shadowType != com.zenith.studio.data.models.ShadowTypeMode.INNER_SHADOW &&
                    (it.dropShadowEnabled || it.shadowType != com.zenith.studio.data.models.ShadowTypeMode.DROP_SHADOW) &&
                    it.shadowZOrder == com.zenith.studio.data.models.ShadowZOrderMode.BEHIND_BORDER
            }
            val overShadows = layer.borderShadows.filter {
                it.enabled &&
                    !it.isBorderOrStroke() &&
                    it.shadowType != com.zenith.studio.data.models.ShadowTypeMode.INNER_SHADOW &&
                    (it.dropShadowEnabled || it.shadowType != com.zenith.studio.data.models.ShadowTypeMode.DROP_SHADOW) &&
                    it.shadowZOrder == com.zenith.studio.data.models.ShadowZOrderMode.OVER_BORDER
            }
            val fxDropShadowsAndGlows = layer.fxStack.filter {
                it.enabled && it.intensity > 0.001f && (it.typeId == "drop_shadow" || it.typeId == "outer_glow")
            }
            val maxOuterBorderWidth = stackedTextBorders.maxOfOrNull { it.second } ?: layer.strokeThickness

            // 0. True Geometric 3D Mesh + PBR Lighting + Cast Shadows for Typography Glyphs
            if (layer.threeD.enabled && layer.threeD.effectiveMode() != com.zenith.studio.data.models.ThreeDMode.OFF) {
                val fullGlyphPath = glyphPath ?: buildTypographyGlyphPath(
                    lines = lines,
                    textPaint = textPaint,
                    anchorX = anchorX,
                    startBaselineY = startBaselineY,
                    lineHeight = lineHeight,
                    layer = layer,
                    bounds = bounds
                )
                val glyphBounds = android.graphics.RectF()
                fullGlyphPath.computeBounds(glyphBounds, true)
                if (glyphBounds.width() < 2f || glyphBounds.height() < 2f) {
                    glyphBounds.set(bounds.left, bounds.top, bounds.right, bounds.bottom)
                }
                val frontColor = if (layer.fill.mode == FillMode.GRADIENT && layer.fill.stops.isNotEmpty()) {
                    ColorProfileEngine.applyColorProfile(Color(layer.fill.stops.first().colorArgb.toInt()), colorProfile)
                } else {
                    solidColor
                }
                val frontArgb = android.graphics.Color.argb(
                    255,
                    (frontColor.red * 255f).roundToInt().coerceIn(0, 255),
                    (frontColor.green * 255f).roundToInt().coerceIn(0, 255),
                    (frontColor.blue * 255f).roundToInt().coerceIn(0, 255)
                )
                val renderCtx = com.zenith.studio.domain.rendering.CanvasRenderContextHolder.current()
                val textGradBmp = if (layer.fill.mode == FillMode.GRADIENT && layer.fill.stops.size >= 2) {
                    getOrBuildGradientAlbedoBitmap(layer, colorProfile)
                } else null
                val rendered3D = com.zenith.studio.domain.three3d.Layer3DGeometryEngine.renderLayer3DBitmap(
                    cacheKeySeed = "text3d_${layer.id}_${layer.textContent.hashCode()}_${layer.fontAssetId}_${layer.fontSize.roundToInt()}_${layer.fill.mode}",
                    path = fullGlyphPath,
                    bounds = glyphBounds,
                    state = layer.threeD,
                    frontColorArgb = frontArgb,
                    frontTextureBitmap = textGradBmp,
                    renderScale = renderCtx.scale,
                    isInteracting = false
                )
                if (rendered3D != null) {
                    val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = (layer.opacity * 255f).roundToInt().coerceIn(0, 255)
                    }
                    val dstRect = android.graphics.RectF(
                        rendered3D.drawLeft,
                        rendered3D.drawTop,
                        rendered3D.drawLeft + rendered3D.drawWidth,
                        rendered3D.drawTop + rendered3D.drawHeight
                    )
                    native.drawBitmap(rendered3D.bitmap, null, dstRect, bmpPaint)
                    return@drawIntoCanvas
                }
            }

            // 1A. Render fxStack drop_shadow and outer_glow instances on the true text glyph silhouette!
            for (fx in fxDropShadowsAndGlows) {
                val isOuterGlow = fx.typeId == "outer_glow"
                val dist = if (isOuterGlow) 0f else fx.getParam("distance", 12f) * fx.intensity
                val angleDeg = fx.getParam("angle", 135f)
                val rad = Math.toRadians(angleDeg.toDouble())
                val dx = cos(rad).toFloat() * dist
                val dy = sin(rad).toFloat() * dist
                val blurPx = if (isOuterGlow) {
                    fx.getParam("size", 24f).coerceIn(0f, 500f) * fx.intensity
                } else {
                    fx.getParam("blur", fx.getParam("size", 18f)).coerceIn(0f, 500f) * fx.intensity
                }
                val spreadPx = (fx.getParam("spread", if (isOuterGlow) 15f else 10f) / 100f) * 20f * fx.intensity
                val colOpacity = (fx.getParam("color_opacity", if (isOuterGlow) 85f else 75f) / 100f).coerceIn(0.05f, 1f)
                val defaultCol = if (isOuterGlow) fx.accentColorArgb else 0xFF000000L
                val rawCol = Color(fx.getColorArgb("color_r", "color_g", "color_b", defaultCol).toInt())
                val sa = (colOpacity * layer.opacity * fx.intensity * 255f).roundToInt().coerceIn(0, 255)
                val shadowColorInt = android.graphics.Color.argb(sa, (rawCol.red * 255).toInt(), (rawCol.green * 255).toInt(), (rawCol.blue * 255).toInt())
                val shadowPaint = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextStrokePaint(
                    fillPaint = textPaint,
                    strokeWidthPx = (maxOuterBorderWidth + spreadPx).coerceAtLeast(0f),
                    strokeColorArgbInt = shadowColorInt
                ).apply {
                    style = if (maxOuterBorderWidth + spreadPx > 0.5f) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
                    shader = null
                    clearShadowLayer()
                    maskFilter = if (blurPx > 0.5f) {
                        android.graphics.BlurMaskFilter(blurPx.coerceAtMost(240f), android.graphics.BlurMaskFilter.Blur.NORMAL)
                    } else {
                        null
                    }
                }
                drawTypographyPassLinesOrSpans(
                    native = native,
                    layer = layer,
                    bounds = bounds,
                    lines = lines,
                    anchorX = anchorX,
                    startBaselineY = startBaselineY,
                    lineHeight = lineHeight,
                    paint = shadowPaint,
                    dx = dx,
                    dy = dy
                )
                shadowPaint.maskFilter = null
            }

            fun drawTextExteriorShadowPass(shadow: com.zenith.studio.data.models.BorderShadowItem, baseOuterBorderW: Float) {
                when (shadow.shadowType) {
                    com.zenith.studio.data.models.ShadowTypeMode.LONG_SHADOW -> {
                        val lengthPx = (shadow.longShadowSize.coerceIn(0f, 1f) * 1500f)
                        if (lengthPx <= 0.5f) return
                        val rad = Math.toRadians(shadow.longShadowAngle.toDouble())
                        val ux = cos(rad).toFloat()
                        val uy = sin(rad).toFloat()
                        val solidity = shadow.longShadowSolidity.coerceIn(0f, 1f)
                        val fade = shadow.longShadowFade.coerceIn(0f, 1f)
                        val baseAlpha = (shadow.longShadowAlpha * layer.opacity).coerceIn(0.02f, 1f)
                        val steps = (lengthPx / 3f).roundToInt().coerceIn(8, 120)
                        val sc = Color(shadow.longShadowColorArgb.toInt())
                        val sp = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextStrokePaint(
                            fillPaint = textPaint,
                            strokeWidthPx = baseOuterBorderW,
                            strokeColorArgbInt = android.graphics.Color.BLACK
                        ).apply {
                            style = if (baseOuterBorderW > 0.5f) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
                            shader = null
                            clearShadowLayer()
                            maskFilter = null
                        }
                        for (s in steps downTo 1) {
                            val t = s.toFloat() / steps.toFloat()
                            val fadeFactor = com.zenith.studio.effects.styles.LayerStyleEngine.computeLongShadowFadeFactor(
                                t = t,
                                fade = fade,
                                fadeType = shadow.longShadowFadeType,
                                ux = ux,
                                uy = uy
                            )
                            val sa = (baseAlpha * (0.28f + 0.72f * solidity) * fadeFactor * 255f).roundToInt().coerceIn(2, 255)
                            sp.color = android.graphics.Color.argb(sa, (sc.red * 255).toInt(), (sc.green * 255).toInt(), (sc.blue * 255).toInt())
                            drawTypographyPassLinesOrSpans(
                                native = native,
                                layer = layer,
                                bounds = bounds,
                                lines = lines,
                                anchorX = anchorX,
                                startBaselineY = startBaselineY,
                                lineHeight = lineHeight,
                                paint = sp,
                                dx = ux * lengthPx * t,
                                dy = uy * lengthPx * t
                            )
                        }
                    }

                    com.zenith.studio.data.models.ShadowTypeMode.RETRO_BLOCK -> {
                        val depthPx = shadow.retroExtrusionDepthPx.coerceIn(1f, 300f)
                        val rad = Math.toRadians(shadow.shadowAngleDegrees.toDouble())
                        val ux = cos(rad).toFloat()
                        val uy = sin(rad).toFloat()
                        val sc = Color(shadow.shadowColorArgb.toInt())
                        val sa = (shadow.shadowOpacity * layer.opacity * 255f).roundToInt().coerceIn(4, 255)
                        val retroShader = if (shadow.shadowUseGradient) {
                            com.zenith.studio.effects.styles.LayerStyleEngine.buildNativeGradientShader(
                                bounds = bounds,
                                startArgb = shadow.shadowColorArgb,
                                endArgb = shadow.shadowEndColorArgb,
                                alpha = (shadow.shadowOpacity * layer.opacity).coerceIn(0f, 1f),
                                angleDeg = shadow.shadowGradientAngle,
                                pattern = shadow.shadowGradientPattern,
                                stops = shadow.resolvedShadowStops(),
                                startX = shadow.shadowGradientStartX,
                                startY = shadow.shadowGradientStartY,
                                endX = shadow.shadowGradientEndX,
                                endY = shadow.shadowGradientEndY
                            )
                        } else null
                        val steps = (depthPx / 2.2f).roundToInt().coerceIn(4, 96)
                        val sp = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextStrokePaint(
                            fillPaint = textPaint,
                            strokeWidthPx = baseOuterBorderW + shadow.retroOutlineWidthPx,
                            strokeColorArgbInt = if (retroShader != null) {
                                android.graphics.Color.WHITE
                            } else {
                                android.graphics.Color.argb(sa, (sc.red * 255).toInt(), (sc.green * 255).toInt(), (sc.blue * 255).toInt())
                            }
                        ).apply {
                            style = if (baseOuterBorderW + shadow.retroOutlineWidthPx > 0.5f) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
                            shader = retroShader
                            clearShadowLayer()
                            maskFilter = null
                        }
                        for (s in steps downTo 1) {
                            val t = s.toFloat() / steps.toFloat()
                            drawTypographyPassLinesOrSpans(
                                native = native,
                                layer = layer,
                                bounds = bounds,
                                lines = lines,
                                anchorX = anchorX,
                                startBaselineY = startBaselineY,
                                lineHeight = lineHeight,
                                paint = sp,
                                dx = ux * depthPx * t,
                                dy = uy * depthPx * t
                            )
                        }
                        sp.shader = null
                    }

                    else -> {
                        val rad = Math.toRadians(shadow.shadowAngleDegrees.toDouble())
                        val dx = cos(rad).toFloat() * shadow.shadowDistancePx
                        val dy = sin(rad).toFloat() * shadow.shadowDistancePx
                        val sc = Color(shadow.shadowColorArgb.toInt())
                        val sa = (shadow.shadowOpacity * layer.opacity * 255f).roundToInt().coerceIn(0, 255)
                        val shadowColorInt = android.graphics.Color.argb(sa, (sc.red * 255).toInt(), (sc.green * 255).toInt(), (sc.blue * 255).toInt())
                        val shadowStrokeW = baseOuterBorderW + shadow.shadowSpread * 16f
                        val shadowShader = if (shadow.shadowUseGradient) {
                            com.zenith.studio.effects.styles.LayerStyleEngine.buildNativeGradientShader(
                                bounds = bounds,
                                startArgb = shadow.shadowColorArgb,
                                endArgb = shadow.shadowEndColorArgb,
                                alpha = (shadow.shadowOpacity * layer.opacity).coerceIn(0f, 1f),
                                angleDeg = shadow.shadowGradientAngle,
                                pattern = shadow.shadowGradientPattern,
                                stops = shadow.resolvedShadowStops(),
                                startX = shadow.shadowGradientStartX,
                                startY = shadow.shadowGradientStartY,
                                endX = shadow.shadowGradientEndX,
                                endY = shadow.shadowGradientEndY
                            )
                        } else null
                        val blurR = when (shadow.shadowType) {
                            com.zenith.studio.data.models.ShadowTypeMode.SMOOTH_MULTI_ELEVATION -> shadow.elevationLevelDp * 1.4f
                            com.zenith.studio.data.models.ShadowTypeMode.PERSPECTIVE_CAST -> shadow.perspectiveFarBlurPx * 0.65f
                            com.zenith.studio.data.models.ShadowTypeMode.CURVED_PAPER_LIFT -> shadow.paperCornerBlurPx
                            else -> shadow.shadowRadius
                        }
                        val shadowPaint = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextStrokePaint(
                            fillPaint = textPaint,
                            strokeWidthPx = shadowStrokeW,
                            strokeColorArgbInt = if (shadowShader != null) android.graphics.Color.WHITE else shadowColorInt
                        ).apply {
                            style = if (shadowStrokeW > 0.5f) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
                            shader = shadowShader
                            clearShadowLayer()
                            maskFilter = if (blurR > 0.5f) {
                                android.graphics.BlurMaskFilter(blurR, android.graphics.BlurMaskFilter.Blur.NORMAL)
                            } else {
                                null
                            }
                        }
                        if (shadow.shadowType == com.zenith.studio.data.models.ShadowTypeMode.PERSPECTIVE_CAST) {
                            native.save()
                            native.translate(bounds.center.x, bounds.bottom)
                            native.skew(shadow.perspectiveSkewX.coerceIn(-2f, 2f), 0f)
                            native.scale(1f, shadow.perspectiveScaleY.coerceIn(0.1f, 2.0f))
                            native.translate(-bounds.center.x, -bounds.bottom)
                        }
                        drawTypographyPassLinesOrSpans(
                            native = native,
                            layer = layer,
                            bounds = bounds,
                            lines = lines,
                            anchorX = anchorX,
                            startBaselineY = startBaselineY,
                            lineHeight = lineHeight,
                            paint = shadowPaint,
                            dx = dx,
                            dy = dy
                        )
                        if (shadow.shadowType == com.zenith.studio.data.models.ShadowTypeMode.PERSPECTIVE_CAST) {
                            native.restore()
                        }
                        shadowPaint.maskFilter = null
                        shadowPaint.shader = null
                    }
                }
            }

            // 1B. Render BEHIND_BORDER Drop Shadows from borderShadows
            for (shadow in behindShadows) {
                drawTextExteriorShadowPass(shadow, maxOuterBorderWidth)
            }

            // 2. Render Cumulative Stacked OUTSIDE / CENTER Borders from Outermost (#N) down to Innermost (#1)
            val maskBordersByGradient = isTranslucentGrad && (stackedTextBorders.isNotEmpty() || layer.strokeThickness > 0.5f)
            val borderSaveCount = if (maskBordersByGradient) {
                val pad = (maxOuterBorderWidth + 24f).coerceAtLeast(24f)
                native.saveLayer(
                    bounds.left - pad,
                    bounds.top - pad,
                    bounds.right + pad,
                    bounds.bottom + pad,
                    null
                )
            } else -1

            for ((border, effectiveStrokeW) in stackedTextBorders.asReversed()) {
                val sCol = Color(border.strokeColorArgb.toInt())
                val sAlpha = (border.strokeOpacity * layer.opacity * 255f).roundToInt().coerceIn(0, 255)
                val borderShader = if (border.strokeUseGradient) {
                    com.zenith.studio.effects.styles.LayerStyleEngine.buildNativeGradientShader(
                        bounds = bounds,
                        startArgb = border.strokeColorArgb,
                        endArgb = border.strokeEndColorArgb,
                        alpha = (border.strokeOpacity * layer.opacity).coerceIn(0f, 1f),
                        angleDeg = border.strokeGradientAngle,
                        pattern = border.strokeGradientPattern,
                        stops = border.resolvedStrokeStops(),
                        startX = border.strokeGradientStartX,
                        startY = border.strokeGradientStartY,
                        endX = border.strokeGradientEndX,
                        endY = border.strokeGradientEndY
                    )
                } else null
                val strokePaint = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextStrokePaint(
                    fillPaint = textPaint,
                    strokeWidthPx = effectiveStrokeW,
                    strokeColorArgbInt = if (borderShader != null) {
                        android.graphics.Color.WHITE
                    } else {
                        android.graphics.Color.argb(
                            sAlpha,
                            (sCol.red * 255).toInt(),
                            (sCol.green * 255).toInt(),
                            (sCol.blue * 255).toInt()
                        )
                    }
                ).apply {
                    shader = borderShader
                    pathEffect = if (border.dashLength > 0.5f) {
                        android.graphics.DashPathEffect(
                            floatArrayOf(border.dashLength.coerceAtLeast(1f), border.dashGap.coerceAtLeast(1f)),
                            0f
                        )
                    } else null
                }
                val clipOutInterior = isTranslucentGrad &&
                    border.resolvedBorderPlacement() == com.zenith.studio.data.models.BorderStrokeType.OUTSIDE &&
                    glyphPath != null && !glyphPath.isEmpty &&
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                if (clipOutInterior && glyphPath != null) {
                    native.save()
                    native.clipOutPath(glyphPath)
                }
                drawTypographyPassLinesOrSpans(
                    native = native,
                    layer = layer,
                    bounds = bounds,
                    lines = lines,
                    anchorX = anchorX,
                    startBaselineY = startBaselineY,
                    lineHeight = lineHeight,
                    paint = strokePaint
                )
                if (clipOutInterior) {
                    native.restore()
                }
                strokePaint.shader = null
                strokePaint.pathEffect = null
            }
            if (activeBorders.isEmpty() && layer.strokeThickness > 0.5f) {
                val strokePaint = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextStrokePaint(
                    fillPaint = textPaint,
                    strokeWidthPx = layer.strokeThickness,
                    strokeColorArgbInt = android.graphics.Color.argb(
                        (layer.opacity * 255f).roundToInt().coerceIn(0, 255),
                        0,
                        0,
                        0
                    )
                ).apply {
                    shader = null
                    pathEffect = null
                }
                drawTypographyPassLinesOrSpans(
                    native = native,
                    layer = layer,
                    bounds = bounds,
                    lines = lines,
                    anchorX = anchorX,
                    startBaselineY = startBaselineY,
                    lineHeight = lineHeight,
                    paint = strokePaint
                )
            }
            if (maskBordersByGradient && borderSaveCount >= 0) {
                val pad = (maxOuterBorderWidth + 24f).coerceAtLeast(24f)
                applyGradientAlphaMaskToCanvas(
                    nativeCanvas = native,
                    layer = layer,
                    bounds = bounds,
                    drawRectLeft = bounds.left - pad,
                    drawRectTop = bounds.top - pad,
                    drawRectRight = bounds.right + pad,
                    drawRectBottom = bounds.bottom + pad
                )
                native.restoreToCount(borderSaveCount)
            }

            // 3. Render OVER_BORDER Drop Shadows and legacy glowRadius right before Stage 2 interior glyph fill
            for (shadow in overShadows) {
                drawTextExteriorShadowPass(shadow, 0f)
            }

            if (overShadows.isEmpty() && behindShadows.isEmpty() && layer.glowRadius > 0.5f) {
                val gc = Color(layer.glowColorArgb.toInt())
                val glowColorInt = android.graphics.Color.argb(
                    (layer.opacity * 230f).roundToInt().coerceIn(0, 255),
                    (gc.red * 255).toInt(),
                    (gc.green * 255).toInt(),
                    (gc.blue * 255).toInt()
                )
                val glowPaint = Paint(textPaint).apply {
                    style = Paint.Style.FILL
                    shader = null
                    color = glowColorInt
                    maskFilter = android.graphics.BlurMaskFilter(
                        layer.glowRadius.coerceAtLeast(1f),
                        android.graphics.BlurMaskFilter.Blur.NORMAL
                    )
                }
                drawTypographyPassLinesOrSpans(
                    native = native,
                    layer = layer,
                    bounds = bounds,
                    lines = lines,
                    anchorX = anchorX,
                    startBaselineY = startBaselineY,
                    lineHeight = lineHeight,
                    paint = glowPaint
                )
            }
        }
    }

    /**
     * Stage 3 (Post-Fill Inner Shadow & Inside Border Pass) for `LayerKind.TEXT`:
     * Renders any `borderShadows` with `innerShadowEnabled == true` or `INSIDE` border placement
     * strictly on top of the text glyphs WITHOUT drawing a white mask over the text gradient!
     */
    fun DrawScope.drawTypographyInnerShadowsAndInsideBorders(
        layer: LayerModel,
        bounds: Rect,
        isInteracting: Boolean = false
    ) {
        val insideBorders = layer.borderShadows.filter {
            it.enabled && it.strokeEnabled && it.strokeWidth > 0.5f &&
                it.resolvedBorderPlacement() == com.zenith.studio.data.models.BorderStrokeType.INSIDE
        }
        val innerShadows = layer.borderShadows.filter {
            it.enabled && it.innerShadowEnabled
        }
        val bevelItems = layer.borderShadows.filter {
            it.enabled && it.bevelEnabled
        }
        if (insideBorders.isEmpty() && innerShadows.isEmpty() && bevelItems.isEmpty()) return

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val baseTypeface = FontCatalog.resolveAndroidTypeface(
                context = null,
                fontAssetId = layer.fontAssetId,
                fallbackFamily = layer.fontFamily,
                customFilePath = layer.customFontPath
            )
            val tf = com.zenithstudio.text.FontAutoResolver.resolveTypefaceWithExactWeight(
                baseTypeface = baseTypeface,
                fontSpec = "${layer.fontAssetId} ${layer.name}",
                isBold = layer.isBold,
                isItalic = layer.isItalic
            )
            val fontSizePx = layer.fontSize.coerceIn(4f, 500f)
            val lineMult = layer.lineSpacing.coerceIn(0.50f, 3.50f)
            val letterSpacingEm = layer.letterSpacing.coerceIn(-0.50f, 5.00f)

            val textPaint = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextFillPaint(
                tf = tf,
                fontSizePx = fontSizePx,
                isUnderlined = layer.isUnderlined,
                letterSpacingEm = letterSpacingEm,
                colorArgbInt = android.graphics.Color.WHITE,
                align = layer.textAlign
            )
            val (lines, _) = computeWrappedTextLines(layer, bounds.width, textPaint)
            val lineHeight = textPaint.textSize * lineMult
            val totalTextHeight = lines.size * lineHeight
            val anchorX = when (layer.textAlign) {
                TextAlignMode.LEFT -> bounds.left + 8f
                TextAlignMode.CENTER -> bounds.center.x
                TextAlignMode.RIGHT -> bounds.right - 8f
            }
            val startBaselineY = bounds.center.y - (totalTextHeight / 2f) + (textPaint.textSize * 0.82f)

            // 1. Render borderShadows innerShadowEnabled items on a transparent overlay using the glyph silhouette mask
            // so colored and dark inner shadows composite cleanly with SRC_OVER over any gradient text!
            if (innerShadows.isNotEmpty()) {
                val scale = if (isInteracting) 0.5f else 1.0f
                val w = (bounds.width * scale).roundToInt().coerceIn(16, 1024)
                val h = (bounds.height * scale).roundToInt().coerceIn(16, 1024)
                val silBmp = com.zenith.studio.effects.memory.TexturePool.acquireBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                val overlayBmp = com.zenith.studio.effects.memory.TexturePool.acquireBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                silBmp.eraseColor(android.graphics.Color.TRANSPARENT)
                overlayBmp.eraseColor(android.graphics.Color.TRANSPARENT)
                try {
                    val silCanvas = android.graphics.Canvas(silBmp)
                    silCanvas.save()
                    silCanvas.scale(scale, scale)
                    silCanvas.translate(-bounds.left, -bounds.top)
                    val silPaint = Paint(textPaint).apply {
                        color = android.graphics.Color.WHITE
                        style = Paint.Style.FILL
                        shader = null
                    }
                    drawTypographyPassLinesOrSpans(
                        native = silCanvas,
                        layer = layer,
                        bounds = bounds,
                        lines = lines,
                        anchorX = anchorX,
                        startBaselineY = startBaselineY,
                        lineHeight = lineHeight,
                        paint = silPaint
                    )
                    silCanvas.restore()

                    val silMaskPx = IntArray(w * h)
                    silBmp.getPixels(silMaskPx, 0, w, 0, 0, w, h)

                    var currentBmp = overlayBmp
                    com.zenith.studio.effects.packs.LayerStylesEffectsPack.withSilhouetteMask(silMaskPx) {
                        for (item in innerShadows) {
                            val rad = Math.toRadians(item.innerAngleDegrees.toDouble())
                            val dx = (cos(rad).toFloat() * item.innerDistancePx * scale).roundToInt()
                            val dy = (sin(rad).toFloat() * item.innerDistancePx * scale).roundToInt()
                            val blurR = (item.innerRadius * scale).roundToInt().coerceIn(1, 200)
                            val op = (item.innerOpacity * layer.opacity).coerceIn(0f, 1f)
                            val next = com.zenith.studio.effects.packs.LayerStylesEffectsPack.renderInnerEdgeShadowOrGlow(
                                src = currentBmp,
                                glowColor = if (item.innerUseGradient) android.graphics.Color.WHITE else item.innerColorArgb.toInt(),
                                opacity = op,
                                dx = dx,
                                dy = dy,
                                radius = blurR,
                                centerMode = false,
                                chokePct = (item.innerChoke * 100f).coerceIn(0f, 100f)
                            )
                            if (item.innerUseGradient) {
                                val tintCanvas = android.graphics.Canvas(next)
                                val tintBounds = Rect(0f, 0f, next.width.toFloat(), next.height.toFloat())
                                val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    style = Paint.Style.FILL
                                    xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
                                    shader = com.zenith.studio.effects.styles.LayerStyleEngine.buildNativeGradientShader(
                                        bounds = tintBounds,
                                        startArgb = item.innerColorArgb,
                                        endArgb = item.innerEndColorArgb,
                                        alpha = 1f,
                                        angleDeg = item.innerGradientAngle,
                                        pattern = item.innerGradientPattern,
                                        stops = item.resolvedInnerStops(),
                                        startX = item.innerGradientStartX,
                                        startY = item.innerGradientStartY,
                                        endX = item.innerGradientEndX,
                                        endY = item.innerGradientEndY
                                    )
                                }
                                tintCanvas.drawRect(0f, 0f, next.width.toFloat(), next.height.toFloat(), tintPaint)
                            }
                            if (currentBmp !== overlayBmp) {
                                com.zenith.studio.effects.memory.TexturePool.releaseBitmap(currentBmp)
                            }
                            currentBmp = next
                        }
                    }

                    val srcRect = android.graphics.Rect(0, 0, currentBmp.width, currentBmp.height)
                    val dstRect = android.graphics.RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
                    val saveCount = if (hasTranslucentGradient(layer)) {
                        native.saveLayer(bounds.left, bounds.top, bounds.right, bounds.bottom, null)
                    } else -1
                    val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    native.drawBitmap(currentBmp, srcRect, dstRect, drawPaint)
                    if (saveCount >= 0) {
                        applyGradientAlphaMaskToCanvas(
                            nativeCanvas = native,
                            layer = layer,
                            bounds = bounds,
                            drawRectLeft = bounds.left,
                            drawRectTop = bounds.top,
                            drawRectRight = bounds.right,
                            drawRectBottom = bounds.bottom
                        )
                        native.restoreToCount(saveCount)
                    }
                    if (currentBmp !== overlayBmp) {
                        com.zenith.studio.effects.memory.TexturePool.releaseBitmap(currentBmp)
                    }
                } finally {
                    com.zenith.studio.effects.memory.TexturePool.releaseBitmap(overlayBmp)
                    com.zenith.studio.effects.memory.TexturePool.releaseBitmap(silBmp)
                }
            }

            // 1B. Render borderShadows Smooth Bevel items on Typography using the unified SmoothBevelEngine
            if (bevelItems.isNotEmpty() && !isInteracting) {
                val renderCtx = com.zenith.studio.domain.rendering.CanvasRenderContextHolder.current()
                val maxBevelSize = bevelItems.maxOf { (4f + (it.bevelDepth / 100f) * 14f).coerceIn(3f, 24f) }
                val bleedPad = (maxBevelSize * 1.6f).coerceIn(6f, 40f)
                val paddedW = (bounds.width + bleedPad * 2f).coerceAtLeast(16f)
                val paddedH = (bounds.height + bleedPad * 2f).coerceAtLeast(16f)
                val maxCap = if (renderCtx.isExport) 2048f else 1024f
                val effScale = kotlin.math.min(
                    renderCtx.scale.coerceIn(0.5f, 4f),
                    maxCap / kotlin.math.max(paddedW, paddedH).coerceAtLeast(1f)
                ).coerceIn(0.25f, 4f)
                val w = (paddedW * effScale).roundToInt().coerceIn(24, maxCap.toInt())
                val h = (paddedH * effScale).roundToInt().coerceIn(24, maxCap.toInt())
                val silBmp = com.zenith.studio.effects.memory.TexturePool.acquireBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                silBmp.eraseColor(android.graphics.Color.TRANSPARENT)
                try {
                    val silCanvas = android.graphics.Canvas(silBmp)
                    silCanvas.save()
                    silCanvas.scale(w / paddedW, h / paddedH)
                    silCanvas.translate(-(bounds.left - bleedPad), -(bounds.top - bleedPad))
                    val silPaint = Paint(textPaint).apply {
                        color = android.graphics.Color.WHITE
                        style = Paint.Style.FILL
                        shader = null
                    }
                    drawTypographyPassLinesOrSpans(
                        native = silCanvas,
                        layer = layer,
                        bounds = bounds,
                        lines = lines,
                        anchorX = anchorX,
                        startBaselineY = startBaselineY,
                        lineHeight = lineHeight,
                        paint = silPaint
                    )
                    silCanvas.restore()

                    val actualPixelScale = w / paddedW
                    val dstRect = android.graphics.RectF(
                        bounds.left - bleedPad,
                        bounds.top - bleedPad,
                        bounds.right + bleedPad,
                        bounds.bottom + bleedPad
                    )
                    val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    for (item in bevelItems) {
                        val bevelSizeLogical = (4f + (item.bevelDepth / 100f) * 14f).coerceIn(3f, 24f)
                        val bevelOverlay = com.zenith.studio.effects.styles.SmoothBevelEngine.renderSmoothBevelOverlayBitmap(
                            silhouetteBitmap = silBmp,
                            depth = (item.bevelDepth / 25f).coerceIn(0.4f, 6f),
                            sizeLogicalPx = bevelSizeLogical,
                            pixelScale = actualPixelScale,
                            angleDeg = item.shadowAngleDegrees,
                            altitudeDeg = 42f,
                            highlightColorArgb = android.graphics.Color.WHITE,
                            shadowColorArgb = android.graphics.Color.BLACK,
                            highlightStrength = (0.68f * layer.opacity).coerceIn(0f, 1f),
                            shadowStrength = (0.48f * layer.opacity).coerceIn(0f, 0.72f),
                            shininess = 18f
                        )
                        try {
                            native.drawBitmap(bevelOverlay, null, dstRect, drawPaint)
                        } finally {
                            com.zenith.studio.effects.memory.TexturePool.releaseBitmap(bevelOverlay)
                        }
                    }
                } finally {
                    com.zenith.studio.effects.memory.TexturePool.releaseBitmap(silBmp)
                }
            }

            // 2. Render INSIDE text borders clipped strictly to the glyph interior without overwriting the text fill!
            if (insideBorders.isNotEmpty()) {
                val maxInsideW = insideBorders.maxOf { it.strokeWidth } * 2f + 16f
                val saveCount = native.saveLayer(
                    bounds.left - maxInsideW,
                    bounds.top - maxInsideW,
                    bounds.right + maxInsideW,
                    bounds.bottom + maxInsideW,
                    null
                )
                val glyphPath = if (layer.spans.isEmpty()) {
                    buildTypographyGlyphPath(lines, textPaint, anchorX, startBaselineY, lineHeight, layer, bounds)
                } else null
                if (glyphPath != null && !glyphPath.isEmpty) {
                    native.clipPath(glyphPath)
                }

                // Draw the border strokes first into the isolated offscreen layer
                for (border in insideBorders) {
                    val sCol = Color(border.strokeColorArgb.toInt())
                    val sAlpha = (border.strokeOpacity * layer.opacity * 255f).roundToInt().coerceIn(0, 255)
                    val borderShader = if (border.strokeUseGradient) {
                        com.zenith.studio.effects.styles.LayerStyleEngine.buildNativeGradientShader(
                            bounds = bounds,
                            startArgb = border.strokeColorArgb,
                            endArgb = border.strokeEndColorArgb,
                            alpha = (border.strokeOpacity * layer.opacity).coerceIn(0f, 1f),
                            angleDeg = border.strokeGradientAngle,
                            pattern = border.strokeGradientPattern,
                            stops = border.resolvedStrokeStops(),
                            startX = border.strokeGradientStartX,
                            startY = border.strokeGradientStartY,
                            endX = border.strokeGradientEndX,
                            endY = border.strokeGradientEndY
                        )
                    } else null
                    val strokePaint = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextStrokePaint(
                        fillPaint = textPaint,
                        strokeWidthPx = border.strokeWidth * 2f,
                        strokeColorArgbInt = if (borderShader != null) {
                            android.graphics.Color.WHITE
                        } else {
                            android.graphics.Color.argb(
                                sAlpha,
                                (sCol.red * 255).toInt(),
                                (sCol.green * 255).toInt(),
                                (sCol.blue * 255).toInt()
                            )
                        }
                    ).apply {
                        shader = borderShader
                        xfermode = null
                        pathEffect = if (border.dashLength > 0.5f) {
                            android.graphics.DashPathEffect(
                                floatArrayOf(border.dashLength.coerceAtLeast(1f), border.dashGap.coerceAtLeast(1f)),
                                0f
                            )
                        } else null
                    }
                    drawTypographyPassLinesOrSpans(
                        native = native,
                        layer = layer,
                        bounds = bounds,
                        lines = lines,
                        anchorX = anchorX,
                        startBaselineY = startBaselineY,
                        lineHeight = lineHeight,
                        paint = strokePaint
                    )
                    strokePaint.shader = null
                    strokePaint.pathEffect = null
                }

                // Multiply the border-only layer by the glyph silhouette using DST_IN so only the interior half
                // of the stroke survives (leaving the glyph center 100% transparent so the gradient text shines through!)
                if (glyphPath == null || glyphPath.isEmpty) {
                    val maskLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
                    }
                    val maskSave = native.saveLayer(
                        bounds.left - maxInsideW,
                        bounds.top - maxInsideW,
                        bounds.right + maxInsideW,
                        bounds.bottom + maxInsideW,
                        maskLayerPaint
                    )
                    val maskFillPaint = Paint(textPaint).apply {
                        color = android.graphics.Color.WHITE
                        style = Paint.Style.FILL
                        shader = null
                    }
                    drawTypographyPassLinesOrSpans(
                        native = native,
                        layer = layer,
                        bounds = bounds,
                        lines = lines,
                        anchorX = anchorX,
                        startBaselineY = startBaselineY,
                        lineHeight = lineHeight,
                        paint = maskFillPaint
                    )
                    native.restoreToCount(maskSave)
                }

                if (hasTranslucentGradient(layer)) {
                    applyGradientAlphaMaskToCanvas(
                        nativeCanvas = native,
                        layer = layer,
                        bounds = bounds,
                        drawRectLeft = bounds.left - maxInsideW,
                        drawRectTop = bounds.top - maxInsideW,
                        drawRectRight = bounds.right + maxInsideW,
                        drawRectBottom = bounds.bottom + maxInsideW
                    )
                }
                native.restoreToCount(saveCount)
            }
        }
    }

    /**
     * Stage 2 (Interior Glyph Fill Pass) for `LayerKind.TEXT`:
     * Renders the crisp solid or multi-stop gradient-filled text glyphs without exterior drop shadows
     * so `LayerBitmapCacheManager` and `Inner Glow` operate on the pure glyph fill.
     */
    internal fun DrawScope.drawTypographyLayer(
        layer: LayerModel,
        bounds: Rect,
        solidColor: Color,
        colorProfile: ColorProfile = ColorProfile.RGB,
        forceOpaqueSilhouette: Boolean = false
    ) {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            // Text Run-Level Atomic Isolation & Subpixel AA Guard:
            // When text is blended or has partial opacity/fillOpacity, render glyph run at full
            // coverage into an isolated tight offscreen layer with grayscale AA (no RGB subpixel fringes)
            // so overlapping italic/ligature/kerned glyphs never double-darken.
            val needsTextRunIsolation = !forceOpaqueSilhouette && (
                layer.blendMode != com.zenith.studio.data.models.LayerBlendMode.NORMAL ||
                    solidColor.alpha < 0.995f ||
                    layer.fillOpacity < 0.995f
                )
            val textIsoSave = if (needsTextRunIsolation) {
                val runPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = (solidColor.alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                }
                val pad = max(24f, layer.fontSize * 0.35f)
                native.saveLayer(
                    bounds.left - pad,
                    bounds.top - pad,
                    bounds.right + pad,
                    bounds.bottom + pad,
                    runPaint
                )
            } else -1
            try {
            val baseTypeface = FontCatalog.resolveAndroidTypeface(
                context = null,
                fontAssetId = layer.fontAssetId,
                fallbackFamily = layer.fontFamily,
                customFilePath = layer.customFontPath
            )
            val tf = com.zenithstudio.text.FontAutoResolver.resolveTypefaceWithExactWeight(
                baseTypeface = baseTypeface,
                fontSpec = "${layer.fontAssetId} ${layer.name}",
                isBold = layer.isBold,
                isItalic = layer.isItalic
            )
            val defaultColorInt = if (forceOpaqueSilhouette) {
                android.graphics.Color.WHITE
            } else {
                android.graphics.Color.argb(
                    if (textIsoSave != -1) 255 else (solidColor.alpha * 255f).roundToInt().coerceIn(0, 255),
                    (solidColor.red * 255f).roundToInt().coerceIn(0, 255),
                    (solidColor.green * 255f).roundToInt().coerceIn(0, 255),
                    (solidColor.blue * 255f).roundToInt().coerceIn(0, 255)
                )
            }
            val gradientShader = if (forceOpaqueSilhouette) {
                null
            } else {
                buildAndroidGradientShader(layer, bounds, colorProfile)
            }

            val fontSizePx = layer.fontSize.coerceIn(4f, 500f)
            val lineMult = layer.lineSpacing.coerceIn(0.50f, 3.50f)
            val letterSpacingEm = layer.letterSpacing.coerceIn(-0.50f, 5.00f)

            // Circular / Arc / Custom Contour Text Bending Path:
            if (com.zenith.studio.domain.rendering.TextPathEngine.isTextPathActive(layer)) {
                val baseCurvedPaint = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextFillPaint(
                    tf = tf,
                    fontSizePx = fontSizePx,
                    isUnderlined = layer.isUnderlined,
                    letterSpacingEm = 0f,
                    colorArgbInt = if (gradientShader != null) android.graphics.Color.WHITE else defaultColorInt,
                    align = TextAlignMode.LEFT
                ).apply {
                    clearShadowLayer()
                    maskFilter = null
                    if (needsTextRunIsolation) isSubpixelText = false
                }
                val placements = computeCurvedLinePlacements(layer, bounds, baseCurvedPaint)
                val shaderMatrix = scratchMatrixTl.get()!!
                val identityMatrix = identityMatrixTl.get()!!
                val charPaint = scratchCurvedCharPaintTl.get()!!
                for (p in placements) {
                    val span = p.span
                    charPaint.set(baseCurvedPaint)
                    charPaint.textSize = span?.fontSizeSp?.coerceIn(4f, 500f) ?: fontSizePx
                    charPaint.isUnderlineText = span?.isUnderlined ?: layer.isUnderlined
                    charPaint.isStrikeThruText = span?.isStrikethrough ?: false
                    if (needsTextRunIsolation) charPaint.isSubpixelText = false
                    if (!forceOpaqueSilhouette && span != null && span.colorArgb != null) {
                        val sCol = Color(span.colorArgb.toInt())
                        charPaint.color = android.graphics.Color.argb(
                            (sCol.alpha * (if (textIsoSave != -1) 1f else layer.opacity) * 255f).roundToInt().coerceIn(0, 255),
                            (sCol.red * 255f).roundToInt().coerceIn(0, 255),
                            (sCol.green * 255f).roundToInt().coerceIn(0, 255),
                            (sCol.blue * 255f).roundToInt().coerceIn(0, 255)
                        )
                        charPaint.shader = null
                    } else {
                        charPaint.color = if (gradientShader != null) android.graphics.Color.WHITE else defaultColorInt
                        charPaint.shader = gradientShader
                    }
                    val activeShader = charPaint.shader
                    if (activeShader != null) {
                        shaderMatrix.reset()
                        shaderMatrix.postTranslate(-p.x, -p.y)
                        shaderMatrix.postRotate(-p.rotationDeg)
                        activeShader.setLocalMatrix(shaderMatrix)
                    }
                    native.save()
                    native.translate(p.x, p.y)
                    native.rotate(p.rotationDeg)
                    native.drawText(p.ch, -p.advanceW * 0.5f, p.baselineShiftY, charPaint)
                    native.restore()
                }
                if (gradientShader != null) {
                    gradientShader.setLocalMatrix(identityMatrix)
                }
                return@drawIntoCanvas
            }

            // Multi-Span Rich Substring Path: render via SpannableStringBuilder + StaticLayout
            if (layer.spans.isNotEmpty()) {
                val usableWidthInt = (bounds.width - 16f).coerceAtLeast(fontSizePx * 0.65f).roundToInt().coerceAtLeast(1)
                val alignment = when (layer.textAlign) {
                    TextAlignMode.LEFT -> android.text.Layout.Alignment.ALIGN_NORMAL
                    TextAlignMode.CENTER -> android.text.Layout.Alignment.ALIGN_CENTER
                    TextAlignMode.RIGHT -> android.text.Layout.Alignment.ALIGN_OPPOSITE
                }
                val layoutPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = tf
                    textSize = fontSizePx
                    isUnderlineText = layer.isUnderlined
                    letterSpacing = letterSpacingEm
                    color = if (gradientShader != null) android.graphics.Color.WHITE else defaultColorInt
                    style = Paint.Style.FILL
                    if (needsTextRunIsolation) isSubpixelText = false
                }
                val spannable = buildSpannableForTextLayer(
                    layer = layer,
                    defaultColorInt = defaultColorInt,
                    hasGradientShader = gradientShader != null,
                    bounds = bounds,
                    forceUniformColorAndClearShader = forceOpaqueSilhouette
                )
                val staticLayout = android.text.StaticLayout.Builder
                    .obtain(spannable, 0, spannable.length, layoutPaint, usableWidthInt)
                    .setAlignment(alignment)
                    .setLineSpacing(0f, lineMult)
                    .setIncludePad(false)
                    .setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE)
                    .build()

                val topY = bounds.center.y - (staticLayout.height / 2f)
                val leftX = bounds.left + 8f
                if (gradientShader != null) {
                    val m = scratchMatrixTl.get()!!
                    m.setTranslate(-leftX, -topY)
                    gradientShader.setLocalMatrix(m)
                    layoutPaint.shader = gradientShader
                }
                native.save()
                native.translate(leftX, topY)
                staticLayout.draw(native)
                native.restore()
                layoutPaint.shader = null
                return@drawIntoCanvas
            }

            val textPaint = com.zenith.studio.domain.rendering.ComposePaintCache.configureTextFillPaint(
                tf = tf,
                fontSizePx = fontSizePx,
                isUnderlined = layer.isUnderlined,
                letterSpacingEm = letterSpacingEm,
                colorArgbInt = if (gradientShader != null) android.graphics.Color.WHITE else defaultColorInt,
                align = layer.textAlign
            )
            if (needsTextRunIsolation) {
                textPaint.isSubpixelText = false
            }

            val (lines, _) = computeWrappedTextLines(layer, bounds.width, textPaint)
            val lineHeight = textPaint.textSize * lineMult
            val totalTextHeight = lines.size * lineHeight
            val anchorX = when (layer.textAlign) {
                TextAlignMode.LEFT -> bounds.left + 8f
                TextAlignMode.CENTER -> bounds.center.x
                TextAlignMode.RIGHT -> bounds.right - 8f
            }
            val startBaselineY = bounds.center.y - (totalTextHeight / 2f) + (textPaint.textSize * 0.82f)

            textPaint.clearShadowLayer()
            textPaint.maskFilter = null
            textPaint.shader = gradientShader

            var baselineY = startBaselineY
            for (line in lines) {
                native.drawText(line, anchorX, baselineY, textPaint)
                baselineY += lineHeight
            }
            textPaint.shader = null
            textPaint.clearShadowLayer()
            } finally {
                if (textIsoSave != -1) {
                    native.restoreToCount(textIsoSave)
                }
            }
        }
    }

    /**
     * Returns true when [layer] uses a gradient fill that contains at least one translucent or transparent stop
     * (`resolvedAlpha() < 0.995f` or `fill.opacity < 0.995f`).
     */
    fun hasTranslucentGradient(layer: LayerModel): Boolean {
        val fill = layer.fill
        if (fill.mode != FillMode.GRADIENT || fill.stops.size < 2) return false
        if (fill.opacity < 0.995f) return true
        return fill.stops.any { it.resolvedAlpha() < 0.995f }
    }

    /**
     * Builds a native Android [android.graphics.Shader] for [layer]'s multi-stop gradient
     * (`LINEAR`, `REFLECTED`, `RADIAL`, `CONCENTRIC`, `SWEEP`) in [bounds] coordinate space,
     * supporting unclamped handle coordinates (`gradientStartX/Y`, `gradientEndX/Y` outside `0..1`).
     */
    private fun buildConfiguredGradientShader(
        fill: FillStyle,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        baseColors: IntArray,
        rawPositions: FloatArray
    ): android.graphics.Shader {
        val sx = if (startX.isFinite()) startX else 0f
        val sy = if (startY.isFinite()) startY else 0f
        val ex = if (endX.isFinite()) endX else sx + 12f
        val ey = if (endY.isFinite()) endY else sy + 12f
        val dx = ex - sx
        val dy = ey - sy
        val handleDist = kotlin.math.hypot(dx, dy).coerceAtLeast(12f)
        val handleAngleDeg = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val safeEndX = if (kotlin.math.hypot(dx, dy) < 4f) sx + 12f else ex
        val safeEndY = if (kotlin.math.hypot(dx, dy) < 4f) sy + 12f else ey

        val basePositions = FloatArray(rawPositions.size)
        for (i in rawPositions.indices) {
            val p = if (rawPositions[i].isFinite()) rawPositions[i].coerceIn(0f, 1f) else (i.toFloat() / (rawPositions.size - 1).coerceAtLeast(1))
            basePositions[i] = if (i == 0) p.coerceAtMost(0.98f) else maxOf(p, basePositions[i - 1] + 0.0005f).coerceAtMost(1f)
        }
        if (basePositions.size >= 2) {
            basePositions[0] = basePositions[0].coerceIn(0f, 0.98f)
            basePositions[basePositions.lastIndex] = maxOf(basePositions[basePositions.lastIndex], basePositions[basePositions.lastIndex - 1] + 0.0005f).coerceAtMost(1f)
        }

        return when (fill.gradientPattern) {
            GradientPattern.LINEAR -> {
                android.graphics.LinearGradient(
                    sx, sy, safeEndX, safeEndY,
                    baseColors, basePositions,
                    android.graphics.Shader.TileMode.CLAMP
                )
            }
            GradientPattern.REFLECTED -> {
                val repeat = fill.reflectedRepeatCount.coerceIn(1f, 5f)
                val segEndX = startX + dx / repeat
                val segEndY = startY + dy / repeat
                val mirroredColors = baseColors.toList() + baseColors.reversed().drop(1)
                val n = mirroredColors.size.coerceAtLeast(2)
                val mirroredPos = FloatArray(n) { i -> i.toFloat() / (n - 1).toFloat() }
                android.graphics.LinearGradient(
                    startX, startY,
                    if (kotlin.math.hypot(segEndX - startX, segEndY - startY) < 4f) startX + 8f else segEndX,
                    if (kotlin.math.hypot(segEndX - startX, segEndY - startY) < 4f) startY + 8f else segEndY,
                    mirroredColors.toIntArray(),
                    mirroredPos,
                    if (repeat > 1.01f) android.graphics.Shader.TileMode.MIRROR else android.graphics.Shader.TileMode.CLAMP
                )
            }
            GradientPattern.RADIAL, GradientPattern.DIAMOND -> {
                val outerR = (handleDist * fill.radialOuterRadiusRatio.coerceIn(0.05f, 3.0f) * fill.gradientScale.coerceIn(0.25f, 3f)).coerceAtLeast(8f)
                val innerCore = fill.radialInnerCoreRatio.coerceIn(0f, 0.95f)
                val (radColors, radPositions) = if (innerCore > 0.005f) {
                    val cList = IntArray(baseColors.size + 1)
                    val pList = FloatArray(basePositions.size + 1)
                    cList[0] = baseColors.first()
                    pList[0] = 0f
                    for (i in baseColors.indices) {
                        cList[i + 1] = baseColors[i]
                        pList[i + 1] = (innerCore + basePositions[i] * (1f - innerCore)).coerceIn(0.001f, 1f)
                    }
                    cList to pList
                } else {
                    baseColors to basePositions
                }
                val shader = android.graphics.RadialGradient(
                    startX, startY, outerR,
                    radColors, radPositions,
                    android.graphics.Shader.TileMode.CLAMP
                )
                val aspect = fill.radialAspectRatio.coerceIn(0.20f, 3.00f)
                val matrix = scratchMatrixTl.get()!!
                val squashY = if (fill.gradientPattern == GradientPattern.DIAMOND) (1f / aspect) * 0.82f else (1f / aspect)
                val extraRot = if (fill.gradientPattern == GradientPattern.DIAMOND) 45f else 0f
                matrix.setScale(1f, squashY, startX, startY)
                matrix.postRotate(handleAngleDeg + extraRot, startX, startY)
                shader.setLocalMatrix(matrix)
                shader
            }
            GradientPattern.SWEEP, GradientPattern.CONCENTRIC, GradientPattern.SPIRAL -> {
                val arcSpanRatio = (fill.sweepArcSpanDeg.coerceIn(15f, 360f) / 360f).coerceIn(0.04f, 1f)
                val smoothSeam = fill.sweepSmoothSeam || fill.gradientPattern == GradientPattern.CONCENTRIC || fill.gradientPattern == GradientPattern.SPIRAL
                val cList = ArrayList<Int>(baseColors.size + 2)
                val pList = ArrayList<Float>(basePositions.size + 2)
                for (i in baseColors.indices) {
                    cList.add(baseColors[i])
                    val mappedP = (basePositions[i] * arcSpanRatio).coerceIn(0f, if (smoothSeam) 0.96f else 0.999f)
                    pList.add(if (i > 0 && mappedP <= pList.last()) (pList.last() + 0.001f).coerceAtMost(0.999f) else mappedP)
                }
                if (arcSpanRatio < 0.995f && !smoothSeam) {
                    cList.add(baseColors.last())
                    pList.add(0.999f)
                }
                if (smoothSeam) {
                    cList.add(baseColors.first())
                    pList.add(1.0f)
                }
                val shader = android.graphics.SweepGradient(
                    startX, startY,
                    cList.toIntArray(),
                    pList.toFloatArray()
                )
                val totalAngleDeg = handleAngleDeg + fill.sweepStartAngleDeg +
                    (if (fill.gradientPattern == GradientPattern.SPIRAL) 25f else 0f)
                val matrix = scratchMatrixTl.get()!!
                matrix.setRotate(totalAngleDeg, startX, startY)
                shader.setLocalMatrix(matrix)
                shader
            }
        }
    }

    fun buildAndroidGradientShader(
        layer: LayerModel,
        bounds: Rect,
        colorProfile: ColorProfile = ColorProfile.RGB
    ): android.graphics.Shader? {
        val fill = layer.fill
        if (fill.mode != FillMode.GRADIENT || fill.stops.size < 2) return null

        val stopPairs = resolveLayerGradientStopColors(layer, colorProfile)
        if (stopPairs.size < 2) return null

        val startX = bounds.left + bounds.width * fill.gradientStartX
        val startY = bounds.top + bounds.height * fill.gradientStartY
        val rawEndX = bounds.left + bounds.width * fill.gradientEndX
        val rawEndY = bounds.top + bounds.height * fill.gradientEndY
        val dist = kotlin.math.hypot(rawEndX - startX, rawEndY - startY)
        val endX = if (dist < 4f) startX + 8f else rawEndX
        val endY = if (dist < 4f) startY + 8f else rawEndY

        val colorsInt = IntArray(stopPairs.size) { idx ->
            val c = stopPairs[idx].second
            android.graphics.Color.argb(
                (c.alpha * 255f).roundToInt().coerceIn(0, 255),
                (c.red * 255f).roundToInt().coerceIn(0, 255),
                (c.green * 255f).roundToInt().coerceIn(0, 255),
                (c.blue * 255f).roundToInt().coerceIn(0, 255)
            )
        }
        val positionsFloat = FloatArray(stopPairs.size) { idx ->
            stopPairs[idx].first.coerceIn(0f, 1f)
        }

        return buildConfiguredGradientShader(
            fill = fill,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            baseColors = colorsInt,
            rawPositions = positionsFloat
        )
    }

    /**
     * Builds a pure alpha-channel Android [android.graphics.Shader] (white RGB with each stop's
     * interpolated alpha `stop.resolvedAlpha() * fill.opacity`) for masking Borders, Inner Shadows,
     * and Effects via `PorterDuff.Mode.DST_IN` when a gradient has transparent stops.
     */
    fun buildGradientAlphaMaskShader(
        layer: LayerModel,
        bounds: Rect
    ): android.graphics.Shader? {
        val fill = layer.fill
        if (fill.mode != FillMode.GRADIENT || fill.stops.size < 2) return null

        val sortedStops = fill.stops.sortedBy { it.position }
        val fillAlpha = fill.opacity.coerceIn(0f, 1f)
        val colorsInt = IntArray(sortedStops.size) { idx ->
            val a = (sortedStops[idx].resolvedAlpha() * fillAlpha * 255f).roundToInt().coerceIn(0, 255)
            android.graphics.Color.argb(a, 255, 255, 255)
        }
        val positionsFloat = FloatArray(sortedStops.size) { idx ->
            sortedStops[idx].position.coerceIn(0f, 1f)
        }

        val startX = bounds.left + bounds.width * fill.gradientStartX
        val startY = bounds.top + bounds.height * fill.gradientStartY
        val rawEndX = bounds.left + bounds.width * fill.gradientEndX
        val rawEndY = bounds.top + bounds.height * fill.gradientEndY
        val dist = kotlin.math.hypot(rawEndX - startX, rawEndY - startY)
        val endX = if (dist < 4f) startX + 8f else rawEndX
        val endY = if (dist < 4f) startY + 8f else rawEndY

        return buildConfiguredGradientShader(
            fill = fill,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            baseColors = colorsInt,
            rawPositions = positionsFloat
        )
    }

    private val dstInGradientMaskPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
        }
    }

    /**
     * Multiplies the current offscreen `saveLayer` on [nativeCanvas] by [layer]'s gradient alpha ramp
     * (`PorterDuff.Mode.DST_IN`) so Borders, Inner Shadows, and Surface Effects smoothly fade out to `0%`
     * on the transparent side of a gradient.
     */
    fun applyGradientAlphaMaskToCanvas(
        nativeCanvas: android.graphics.Canvas,
        layer: LayerModel,
        bounds: Rect,
        drawRectLeft: Float = bounds.left,
        drawRectTop: Float = bounds.top,
        drawRectRight: Float = bounds.right,
        drawRectBottom: Float = bounds.bottom
    ) {
        val shader = buildGradientAlphaMaskShader(layer, bounds) ?: return
        dstInGradientMaskPaint.shader = shader
        nativeCanvas.drawRect(drawRectLeft, drawRectTop, drawRectRight, drawRectBottom, dstInGradientMaskPaint)
        dstInGradientMaskPaint.shader = null
    }

    fun resolveLayerGradientStopColors(
        layer: LayerModel,
        colorProfile: ColorProfile = ColorProfile.RGB
    ): List<Pair<Float, Color>> {
        val fill = layer.fill
        val alphaScale = (fill.opacity * layer.opacity).coerceIn(0f, 1f)
        val expanded = com.zenith.studio.domain.color.PerceptualGradientEngine.expandStopsForShader(
            stops = fill.stops,
            space = fill.gradientInterpolationSpace
        )
        return expanded.map { (pos, argb) ->
            val stopAlpha = (((argb ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f)
            val raw = Color(argb.toInt())
            val profiled = ColorProfileEngine.applyColorProfile(raw, colorProfile)
            pos.coerceIn(0f, 1f) to profiled.copy(alpha = (stopAlpha * alphaScale).coerceIn(0f, 1f))
        }
    }

    private fun buildLayerFillBrush(
        layer: LayerModel,
        bounds: Rect,
        colorProfile: ColorProfile
    ): Brush? {
        val fill = layer.fill
        if (fill.mode == FillMode.NONE) return null
        if (fill.mode != FillMode.GRADIENT || fill.stops.size < 2) return null
        val shader = buildAndroidGradientShader(layer, bounds, colorProfile) ?: return null
        return androidx.compose.ui.graphics.ShaderBrush(shader)
    }
}

