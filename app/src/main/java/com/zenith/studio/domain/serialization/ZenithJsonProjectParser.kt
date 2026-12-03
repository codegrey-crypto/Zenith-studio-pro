package com.zenith.studio.domain.serialization

import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.GradientStop
import com.zenith.studio.data.models.ImageAdjustAndCropState
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerMaskMode
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.MeshState
import com.zenith.studio.data.models.PerspectiveRepeatMode
import com.zenith.studio.data.models.RasterBrushStroke
import com.zenith.studio.data.models.ShapeTextureState
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TextAlignMode
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.extractAlphaFromHex
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.isRealWorldFontFamilyName
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.isStrokeOnlyModeString
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseAndNormalizeBezierNodes
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseBorderShadowItemJson
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseBrushPresetId
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseDropShadowJson
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseHexColor
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseInnerShadowJson
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseRepeatMode
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseShaderFxInstance
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseStrokeJson
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseStudioFontFamily
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseTextSpansJson
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.resolveFillModeAndPattern
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.resolveLayerKind
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.resolvePerspective
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.resolveShape
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * Lossless JSON (`.zenith` / `.json`) project parser.
 */
internal object ZenithJsonProjectParser {

    fun parseZenithJson(jsonStr: String, fallbackDoc: StudioDocument): StudioDocument? {
        return runCatching {
            val trimmed = jsonStr.trim().removePrefix("\uFEFF")
            val root: JSONObject = if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                val firstObj = arr.optJSONObject(0)
                if (firstObj != null && (firstObj.has("layers") || firstObj.has("elements") || firstObj.has("artboard"))) {
                    JSONObject().put("artboards", arr)
                } else {
                    JSONObject().put("layers", arr)
                }
            } else {
                JSONObject(trimmed)
            }

            val singleAbObj = root.optJSONObject("artboard") ?: root.optJSONObject("canvas")
            val title = root.optString(
                "name",
                root.optString(
                    "projectName",
                    root.optString(
                        "title",
                        singleAbObj?.optString("name", fallbackDoc.title) ?: fallbackDoc.title
                    )
                )
            )
            val dpi = root.optInt("dpi", singleAbObj?.optInt("dpi", fallbackDoc.config.activeDpi) ?: fallbackDoc.config.activeDpi)
            val refUris = com.zenith.studio.data.models.DocumentJsonCodec.decodeStringList(root.optJSONArray("referenceImageUris"))
            val notesList = com.zenith.studio.data.models.DocumentJsonCodec.decodeNotes(root.optJSONArray("notes"))

            val nativeAbJson = root.optString("nativeArtboardsJson", "")
            if (nativeAbJson.isNotBlank()) {
                val nativeArtboards = com.zenith.studio.data.models.DocumentJsonCodec.decodeArtboards(
                    rawJson = nativeAbJson,
                    fallbackW = fallbackDoc.config.widthPx,
                    fallbackH = fallbackDoc.config.heightPx
                )
                if (nativeArtboards.isNotEmpty()) {
                    val activeAbIdx = root.optInt("activeArtboardIndex", 0).coerceIn(0, nativeArtboards.lastIndex)
                    val activeAb = nativeArtboards[activeAbIdx]
                    val savedSelId = root.optString("selectedLayerId", "").takeIf { id ->
                        id.isNotBlank() && activeAb.layers.any { it.id == id }
                    } ?: activeAb.layers.lastOrNull()?.id
                    val updatedConfig = fallbackDoc.config.copy(
                        widthPx = activeAb.widthPx,
                        heightPx = activeAb.heightPx,
                        customDpi = dpi,
                        gridEnabled = root.optBoolean("gridEnabled", fallbackDoc.config.gridEnabled),
                        gridColumns = root.optInt("gridColumns", fallbackDoc.config.gridColumns),
                        gridRows = root.optInt("gridRows", fallbackDoc.config.gridRows),
                        rulerEnabled = root.optBoolean("rulerEnabled", fallbackDoc.config.rulerEnabled),
                        snappingEnabled = root.optBoolean("snappingEnabled", fallbackDoc.config.snappingEnabled)
                    )
                    return@runCatching fallbackDoc.copy(
                        title = title,
                        config = updatedConfig,
                        artboards = nativeArtboards,
                        activeArtboardIndex = activeAbIdx,
                        selectedLayerId = savedSelId,
                        referenceImageUris = refUris.ifEmpty { fallbackDoc.referenceImageUris },
                        notes = notesList.ifEmpty { fallbackDoc.notes }
                    )
                }
            }

            // Support:
            // 1. "artboards": [ ... ]
            // 2. "artboard": { ... } (with "layers" inside "artboard" OR at root)
            // 3. Flat root object { "width": ..., "height": ..., "layers": [ ... ] }
            val abArr: JSONArray = when {
                root.optJSONArray("artboards")?.let { it.length() > 0 } == true -> {
                    root.getJSONArray("artboards")
                }
                singleAbObj != null -> {
                    val mergedAb = JSONObject(singleAbObj.toString())
                    if (!mergedAb.has("layers")) {
                        val rootLayers = root.optJSONArray("layers")
                            ?: root.optJSONArray("elements")
                            ?: root.optJSONArray("children")
                        if (rootLayers != null) {
                            mergedAb.put("layers", rootLayers)
                        }
                    }
                    JSONArray().put(mergedAb)
                }
                root.has("layers") || root.has("elements") || root.has("children") -> {
                    val synthAb = JSONObject()
                    synthAb.put("id", root.optString("id", "artboard_1"))
                    synthAb.put("name", root.optString("artboardName", root.optString("name", "ARTBOARD 1")))
                    synthAb.put("width", root.optInt("width", root.optInt("widthPx", fallbackDoc.config.widthPx.takeIf { it > 0 } ?: 1080)))
                    synthAb.put("height", root.optInt("height", root.optInt("heightPx", fallbackDoc.config.heightPx.takeIf { it > 0 } ?: 1350)))
                    synthAb.put(
                        "background",
                        root.optString(
                            "background",
                            root.optString("backgroundColor", root.optString("bgColor", "#0B1310"))
                        )
                    )
                    val rootLayers = root.optJSONArray("layers")
                        ?: root.optJSONArray("elements")
                        ?: root.optJSONArray("children")
                        ?: JSONArray()
                    synthAb.put("layers", rootLayers)
                    JSONArray().put(synthAb)
                }
                else -> return null
            }

            val artboards = mutableListOf<ArtboardModel>()

            for (i in 0 until abArr.length()) {
                val abObj = abArr.optJSONObject(i) ?: continue
                val abId = abObj.optString("id", "artboard_${i + 1}")
                val abName = abObj.optString("name", "ARTBOARD ${i + 1}")
                val abW = abObj.optInt("width", abObj.optInt("widthPx", 1080)).coerceIn(64, 8192)
                val abH = abObj.optInt("height", abObj.optInt("heightPx", 1350)).coerceIn(64, 8192)
                val abOx = abObj.optDouble("offsetX", 0.0).toFloat()
                val abOy = abObj.optDouble("offsetY", 0.0).toFloat()
                val rawBg = abObj.optString(
                    "background",
                    abObj.optString("backgroundColor", abObj.optString("bgColor", "#0B1310"))
                )
                val abBg = parseHexColor(rawBg, 0xFF0B1310L)
                val lArr = abObj.optJSONArray("layers")
                    ?: abObj.optJSONArray("elements")
                    ?: abObj.optJSONArray("children")
                    ?: JSONArray()
                val layers = mutableListOf<LayerModel>()

                for (j in 0 until lArr.length()) {
                    runCatching {
                        val lObj = lArr.getJSONObject(j)
                        parseJsonLayer(lObj, j, abW, abH)
                    }.onFailure { it.printStackTrace() }.getOrNull()?.let { layers.add(it) }
                }
                artboards.add(
                    ArtboardModel(
                        id = abId, name = abName, widthPx = abW, heightPx = abH,
                        offsetX = abOx, offsetY = abOy,
                        backgroundColorArgb = abBg, layers = layers
                    )
                )
            }
            if (artboards.isEmpty()) return null
            val activeAbIdx = root.optInt("activeArtboardIndex", 0).coerceIn(0, artboards.lastIndex)
            val firstAb = artboards[activeAbIdx]
            val savedSelId = root.optString("selectedLayerId", "").takeIf { id ->
                id.isNotBlank() && firstAb.layers.any { it.id == id }
            } ?: firstAb.layers.lastOrNull()?.id
            fallbackDoc.copy(
                title = title,
                config = fallbackDoc.config.copy(
                    widthPx = firstAb.widthPx,
                    heightPx = firstAb.heightPx,
                    customDpi = dpi,
                    gridEnabled = root.optBoolean("gridEnabled", fallbackDoc.config.gridEnabled),
                    gridColumns = root.optInt("gridColumns", fallbackDoc.config.gridColumns),
                    gridRows = root.optInt("gridRows", fallbackDoc.config.gridRows),
                    rulerEnabled = root.optBoolean("rulerEnabled", fallbackDoc.config.rulerEnabled),
                    snappingEnabled = root.optBoolean("snappingEnabled", fallbackDoc.config.snappingEnabled)
                ),
                artboards = artboards,
                activeArtboardIndex = activeAbIdx,
                selectedLayerId = savedSelId,
                referenceImageUris = refUris.ifEmpty { fallbackDoc.referenceImageUris },
                notes = notesList.ifEmpty { fallbackDoc.notes }
            )
        }.onFailure { it.printStackTrace() }.getOrNull()
    }

    private fun parseJsonLayer(lObj: JSONObject, index: Int, abW: Int, abH: Int): LayerModel {
        val id = lObj.optString("id", "layer_${UUID.randomUUID().toString().take(5)}")
        val name = lObj.optString("name", "Layer ${index + 1}")
        val blendStr = lObj.optString("blendMode", "normal").replace("-", "_")
        val blend = LayerBlendMode.fromLabelOrName(blendStr)
        val parentGroupId = lObj.optString("parentGroupId", "").takeIf { it.isNotBlank() }
        val isGroupExpanded = lObj.optBoolean("isGroupExpanded", true)
        val alphaLock = lObj.optBoolean("alphaLock", false)
        val rawMaskMode = lObj.optString("maskMode", "")
        val clipMaskFlag = lObj.optBoolean("clipMask", false)
        val maskMode = when {
            rawMaskMode.isNotBlank() -> LayerMaskMode.fromId(rawMaskMode)
            clipMaskFlag -> LayerMaskMode.CLIP_INTERSECT
            else -> LayerMaskMode.NONE
        }

        val tfObj = lObj.optJSONObject("transform")
        val geomObj = lObj.optJSONObject("geometry") ?: lObj.optJSONObject("shape")
        val fillObj = lObj.optJSONObject("fill") ?: lObj.optJSONObject("fillStyle")
        val txtObj = lObj.optJSONObject("text")
        val srcObj = lObj.optJSONObject("source")
        val perspObj = lObj.optJSONObject("perspective") ?: tfObj?.optJSONObject("perspective")
        val meshObj = lObj.optJSONObject("mesh") ?: tfObj?.optJSONObject("mesh")
        val imgAdjObj = lObj.optJSONObject("imageAdjust")
        val texObj = lObj.optJSONObject("shapeTexture")
        val bezObj = lObj.optJSONObject("bezier") ?: lObj.optJSONObject("bezierPath")
        val brushObj = lObj.optJSONObject("brush")
        val threeDObj = lObj.optJSONObject("extrusion3D") ?: lObj.optJSONObject("threeD") ?: lObj.optJSONObject("extrusion")
        val borderShadowsArr = lObj.optJSONArray("borderShadows")
        val fxArr = lObj.optJSONArray("effectsStack") ?: lObj.optJSONArray("effects")
        val topShaderFxArr = lObj.optJSONArray("shaderFx")
        val fxMapObj = lObj.optJSONObject("effects")

        val rawKindStr = lObj.optString("type", lObj.optString("kind", lObj.optString("layerType", "shape")))
        val kind = resolveLayerKind(
            rawKind = rawKindStr,
            hasTextObj = txtObj != null || lObj.has("textContent") || lObj.has("text") && lObj.optJSONObject("text") == null,
            hasBezierObj = bezObj != null || lObj.has("bezierNodes") || lObj.has("nodes") || lObj.has("contours") || lObj.has("bezierContours"),
            hasBrushObj = brushObj != null || lObj.has("rasterStrokes"),
            hasImageSource = srcObj != null || lObj.has("imageUri"),
            hasExplicitShapeObj = lObj.has("geometry") || lObj.has("shape")
        )

        val textContent = txtObj?.optString("content", txtObj.optString("text", name))
            ?: lObj.optString("textContent", if (lObj.optJSONObject("text") == null) lObj.optString("text", name) else name)
        val fontSize = (txtObj?.optDouble("fontSize", lObj.optDouble("fontSize", 48.0))
            ?: lObj.optDouble("fontSize", 48.0)).toFloat()

        val rawFontFamilyStr = txtObj?.optString("fontFamily")?.takeIf { it.isNotBlank() }
            ?: txtObj?.optString("fontName")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("fontFamily")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("fontName")?.takeIf { it.isNotBlank() }
            ?: ""
        val rawFontAssetId = txtObj?.optString("fontAssetId")?.takeIf { it.isNotBlank() }
            ?: txtObj?.optString("font")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("fontAssetId")?.takeIf { it.isNotBlank() }
            ?: ""

        // Preserve exact real-world font family names (Rule D, e.g., "Playfair Display", "Montserrat", "Great Vibes")
        // inside `fontAssetId` when no explicit custom `fontAssetId` is set, so FontAutoResolver can resolve/download it!
        val fontAssetId = when {
            rawFontAssetId.isNotBlank() && rawFontAssetId != "sys_roboto" -> rawFontAssetId
            isRealWorldFontFamilyName(rawFontFamilyStr) -> rawFontFamilyStr.trim()
            rawFontAssetId.isNotBlank() -> rawFontAssetId
            else -> "sys_roboto"
        }
        val fontFamily = parseStudioFontFamily(
            rawFontFamilyStr.ifBlank { fontAssetId }
        )
        val rawAlignStr = txtObj?.optString("align", txtObj.optString("textAlign", lObj.optString("textAlign", "center")))
            ?: lObj.optString("textAlign", "center")
        val textAlign = TextAlignMode.entries.firstOrNull {
            it.name.equals(rawAlignStr, ignoreCase = true)
        } ?: TextAlignMode.CENTER

        val rawFontWeight = txtObj?.optString("fontWeight", lObj.optString("fontWeight", ""))?.lowercase(Locale.US).orEmpty()
        val weightImpliesBold = rawFontWeight == "bold" || rawFontWeight == "black" || rawFontWeight == "heavy" ||
            (rawFontWeight.toIntOrNull()?.let { it >= 600 } == true)
        val isBold = when {
            txtObj != null && txtObj.has("isBold") -> txtObj.optBoolean("isBold", true)
            txtObj != null && txtObj.has("bold") -> txtObj.optBoolean("bold", true)
            lObj.has("isBold") -> lObj.optBoolean("isBold", true)
            lObj.has("bold") -> lObj.optBoolean("bold", true)
            rawFontWeight.isNotBlank() -> weightImpliesBold
            else -> true
        }
        val rawFontStyle = txtObj?.optString("fontStyle", lObj.optString("fontStyle", ""))?.lowercase(Locale.US).orEmpty()
        val isItalic = when {
            txtObj != null && txtObj.has("isItalic") -> txtObj.optBoolean("isItalic", false)
            txtObj != null && txtObj.has("italic") -> txtObj.optBoolean("italic", false)
            lObj.has("isItalic") -> lObj.optBoolean("isItalic", false)
            lObj.has("italic") -> lObj.optBoolean("italic", false)
            rawFontStyle.contains("italic") -> true
            else -> false
        }
        val isUnderline = txtObj?.optBoolean("underline", txtObj.optBoolean("isUnderlined", lObj.optBoolean("underline", false))) ?: false
        val rawLetterSpacing = (txtObj?.optDouble("letterSpacing", lObj.optDouble("letterSpacing", 0.0))
            ?: lObj.optDouble("letterSpacing", 0.0)).toFloat()
        val letterSpacing = if (rawLetterSpacing > 1.2f) {
            (rawLetterSpacing / fontSize.coerceAtLeast(12f)).coerceIn(0f, 0.6f)
        } else {
            rawLetterSpacing
        }
        val rawLineSpacing = (txtObj?.optDouble(
            "lineSpacing",
            txtObj.optDouble("lineHeight", lObj.optDouble("lineHeight", lObj.optDouble("lineSpacing", 1.05)))
        ) ?: lObj.optDouble("lineHeight", 1.05)).toFloat()
        val lineSpacing = if (rawLineSpacing > 4.0f) {
            (rawLineSpacing / fontSize.coerceAtLeast(12f)).coerceIn(0.8f, 2.5f)
        } else {
            rawLineSpacing.coerceIn(0.75f, 3.0f)
        }
        val glowRadius = txtObj?.optDouble("glowRadius", 0.0)?.toFloat() ?: 0f
        val glowColor = parseHexColor(txtObj?.optString("glowColor", "#00E676"), 0xFF00E676L)
        val textCurveAngle = (txtObj?.optDouble(
            "curveAngle",
            txtObj.optDouble("textCurveAngle", lObj.optDouble("curveAngle", lObj.optDouble("textCurveAngle", 0.0)))
        ) ?: lObj.optDouble("curveAngle", lObj.optDouble("textCurveAngle", 0.0))).toFloat().coerceIn(-360f, 360f)
        val rawPathMode = txtObj?.optString("textPathMode", txtObj.optString("pathMode", lObj.optString("textPathMode", "")))
            ?: lObj.optString("textPathMode", "")
        val textPathMode = if (rawPathMode.isNotBlank()) {
            com.zenith.studio.data.models.TextPathMode.fromIdOrName(rawPathMode)
        } else if (kotlin.math.abs(textCurveAngle) > 0.5f) {
            com.zenith.studio.data.models.TextPathMode.CIRCLE_ARC
        } else {
            com.zenith.studio.data.models.TextPathMode.NONE
        }
        val targetPathLayerId = txtObj?.optString("targetPathLayerId", lObj.optString("targetPathLayerId", ""))
            ?: lObj.optString("targetPathLayerId", "")
        val textPathProgressPct = (txtObj?.optDouble("textPathProgressPct", lObj.optDouble("textPathProgressPct", 0.0))
            ?: lObj.optDouble("textPathProgressPct", 0.0)).toFloat().coerceIn(0f, 100f)
        val textPathRadiusPx = (txtObj?.optDouble("textPathRadiusPx", lObj.optDouble("textPathRadiusPx", 220.0))
            ?: lObj.optDouble("textPathRadiusPx", 220.0)).toFloat().coerceIn(40f, 2000f)
        val textPathEdgeOffsetPx = (txtObj?.optDouble("textPathEdgeOffsetPx", lObj.optDouble("textPathEdgeOffsetPx", 0.0))
            ?: lObj.optDouble("textPathEdgeOffsetPx", 0.0)).toFloat().coerceIn(-300f, 300f)
        val textPathAutoFitSpacing = txtObj?.optBoolean("textPathAutoFitSpacing", lObj.optBoolean("textPathAutoFitSpacing", false)) ?: false
        val textPathFlipSide = txtObj?.optBoolean("textPathFlipSide", lObj.optBoolean("textPathFlipSide", false)) ?: false
        val textPathShapeKind = runCatching {
            val sStr = txtObj?.optString("textPathShapeKind", lObj.optString("textPathShapeKind", "STAR")) ?: "STAR"
            resolveShape(sStr).kind
        }.getOrDefault(com.zenith.studio.data.models.ShapeKind.STAR)
        val textSpans = parseTextSpansJson(txtObj?.optJSONArray("spans") ?: lObj.optJSONArray("spans"))

        val lineCount = textContent.split("\n").size.coerceAtLeast(1)
        val defaultW = if (kind == LayerKind.TEXT) (abW * 0.86) else 320.0
        val defaultH = if (kind == LayerKind.TEXT) {
            (fontSize * lineSpacing * lineCount * 1.45).coerceAtLeast(90.0)
        } else 320.0

        val explicitW = when {
            geomObj != null && geomObj.has("width") -> geomObj.optDouble("width", defaultW).toFloat()
            tfObj != null && tfObj.has("width") -> tfObj.optDouble("width", defaultW).toFloat()
            lObj.has("width") -> lObj.optDouble("width", defaultW).toFloat()
            lObj.has("w") -> lObj.optDouble("w", defaultW).toFloat()
            else -> defaultW.toFloat()
        }
        val explicitH = when {
            geomObj != null && geomObj.has("height") -> geomObj.optDouble("height", defaultH).toFloat()
            tfObj != null && tfObj.has("height") -> tfObj.optDouble("height", defaultH).toFloat()
            lObj.has("height") -> lObj.optDouble("height", defaultH).toFloat()
            lObj.has("h") -> lObj.optDouble("h", defaultH).toFloat()
            else -> defaultH.toFloat()
        }
        var w = explicitW.coerceAtLeast(12f)
        var h = if (kind == LayerKind.TEXT) {
            max(explicitH, fontSize * lineCount * 1.25f)
        } else {
            explicitH.coerceAtLeast(4f)
        }

        val hasExplicitPos = (tfObj != null && (tfObj.has("x") || tfObj.has("posX") || tfObj.has("centerX") || tfObj.has("left"))) ||
            lObj.has("x") || lObj.has("posX") || lObj.has("centerX") || lObj.has("left")

        var posX = when {
            tfObj != null && tfObj.has("x") -> tfObj.optDouble("x", abW / 2.0).toFloat() - w / 2f
            tfObj != null && tfObj.has("centerX") -> tfObj.optDouble("centerX", abW / 2.0).toFloat() - w / 2f
            tfObj != null && tfObj.has("posX") -> tfObj.optDouble("posX", (abW - w) / 2.0).toFloat()
            tfObj != null && tfObj.has("left") -> tfObj.optDouble("left", (abW - w) / 2.0).toFloat()
            lObj.has("x") -> lObj.optDouble("x", abW / 2.0).toFloat() - w / 2f
            lObj.has("centerX") -> lObj.optDouble("centerX", abW / 2.0).toFloat() - w / 2f
            lObj.has("posX") -> lObj.optDouble("posX", (abW - w) / 2.0).toFloat()
            lObj.has("left") -> lObj.optDouble("left", (abW - w) / 2.0).toFloat()
            else -> (abW - w) / 2f
        }
        var posY = when {
            tfObj != null && tfObj.has("y") -> tfObj.optDouble("y", abH / 2.0).toFloat() - h / 2f
            tfObj != null && tfObj.has("centerY") -> tfObj.optDouble("centerY", abH / 2.0).toFloat() - h / 2f
            tfObj != null && tfObj.has("posY") -> tfObj.optDouble("posY", (abH - h) / 2.0).toFloat()
            tfObj != null && tfObj.has("top") -> tfObj.optDouble("top", (abH - h) / 2.0).toFloat()
            lObj.has("y") -> lObj.optDouble("y", abH / 2.0).toFloat() - h / 2f
            lObj.has("centerY") -> lObj.optDouble("centerY", abH / 2.0).toFloat() - h / 2f
            lObj.has("posY") -> lObj.optDouble("posY", (abH - h) / 2.0).toFloat()
            lObj.has("top") -> lObj.optDouble("top", (abH - h) / 2.0).toFloat()
            else -> (abH - h) / 2f
        }

        // AI Project Architect Bounding-Box Sanitizer:
        w = w.coerceIn(12f, abW * 1.35f)
        h = h.coerceIn(4f, abH * 1.35f)
        if (posX + w < 16f || posX > abW - 16f) {
            posX = posX.coerceIn(0f, (abW - min(w, abW.toFloat())).coerceAtLeast(0f))
        }
        if (posY + h < 16f || posY > abH - 16f) {
            posY = posY.coerceIn(0f, (abH - min(h, abH.toFloat())).coerceAtLeast(0f))
        }

        val stopsList = mutableListOf<GradientStop>()
        val stopsArr = fillObj?.optJSONArray("stops")
            ?: fillObj?.optJSONArray("gradientStops")
            ?: lObj.optJSONArray("gradientStops")
        if (stopsArr != null && stopsArr.length() >= 2) {
            for (sIdx in 0 until stopsArr.length()) {
                val sObj = stopsArr.getJSONObject(sIdx)
                val rawOff = sObj.optDouble("offset", sObj.optDouble("position", sIdx.toDouble() / (stopsArr.length() - 1))).toFloat()
                val off = if (rawOff > 1.001f) (rawOff / 100f).coerceIn(0f, 1f) else rawOff.coerceIn(0f, 1f)
                val rawStopHex = sObj.optString("color", "#22C55E")
                val parsedCol = if (sObj.has("colorArgb")) sObj.optLong("colorArgb", 0xFF22C55EL) else parseHexColor(rawStopHex, 0xFF22C55EL)
                val defaultStopOp = extractAlphaFromHex(rawStopHex) ?: (((parsedCol ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f)
                val rawStopOp = when {
                    sObj.has("opacity") -> sObj.optDouble("opacity", defaultStopOp.toDouble()).toFloat()
                    sObj.has("alpha") -> sObj.optDouble("alpha", defaultStopOp.toDouble()).toFloat()
                    else -> defaultStopOp
                }
                val stopOp = if (rawStopOp > 1.001f) (rawStopOp / 100f).coerceIn(0f, 1f) else rawStopOp.coerceIn(0f, 1f)
                val alphaByte = (stopOp * 255f).toInt().coerceIn(0, 255).toLong()
                val finalStopArgb = (alphaByte shl 24) or (parsedCol and 0x00FFFFFFL)
                stopsList.add(GradientStop(position = off, colorArgb = finalStopArgb, opacity = stopOp))
            }
        }

        val rawFillType = fillObj?.optString("type", fillObj.optString("fillType", fillObj.optString("fillMode", fillObj.optString("mode", ""))))
            ?.takeIf { it.isNotBlank() }
            ?: lObj.optString("fillMode", lObj.optString("fillType", "solid"))
        val rawGradPattern = fillObj?.optString("gradientPattern", fillObj.optString("pattern", "linear")) ?: "linear"
        val explicitStrokeColorHex = bezObj?.optString("strokeColor")?.takeIf { it.isNotBlank() }
            ?: bezObj?.optString("color")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("strokeColor")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("stroke")?.takeIf { it.isNotBlank() && it.startsWith("#") }
            ?: fillObj?.optString("strokeColor")?.takeIf { it.isNotBlank() }
            ?: txtObj?.optString("color")?.takeIf { it.isNotBlank() }
        val rawFillColor = fillObj?.optString("color")?.takeIf { it.isNotBlank() }
            ?: fillObj?.optString("fillColor")?.takeIf { it.isNotBlank() }
            ?: fillObj?.optString("solidColor")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("color")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("fillColor")?.takeIf { it.isNotBlank() }
            ?: explicitStrokeColorHex
            ?: "#22C55E"

        val (fillMode, gradPat) = resolveFillModeAndPattern(
            rawType = rawFillType,
            rawPattern = rawGradPattern,
            rawColor = rawFillColor,
            hasGradientStops = stopsList.size >= 2
        )
        val colorForSolid = if (rawFillColor.equals("none", ignoreCase = true) || rawFillColor.equals("transparent", ignoreCase = true)) {
            explicitStrokeColorHex ?: "#22C55E"
        } else {
            rawFillColor
        }
        val fillCol = if (fillObj != null && fillObj.has("solidColorArgb")) {
            fillObj.optLong("solidColorArgb", 0xFF22C55EL)
        } else {
            parseHexColor(colorForSolid, if (kind == LayerKind.TEXT) 0xFFFFFFFFL else 0xFF22C55EL)
        }
        val fillOp = if (fillObj != null && fillObj.has("opacity")) {
            fillObj.optDouble("opacity", 1.0).toFloat()
        } else {
            extractAlphaFromHex(colorForSolid) ?: 1f
        }
        val gradAng = fillObj?.optDouble("gradientAngle", fillObj.optDouble("angle", 45.0))?.toFloat() ?: 45f
        val gradScale = fillObj?.optDouble("gradientScale", fillObj.optDouble("scale", 1.0))?.toFloat() ?: 1f
        val startObj = fillObj?.optJSONObject("start")
        val endObj = fillObj?.optJSONObject("end")
        val gradStartX = when {
            fillObj != null && fillObj.has("gradientStartX") -> fillObj.optDouble("gradientStartX", 0.1).toFloat()
            startObj != null && startObj.has("x") -> startObj.optDouble("x", 0.1).toFloat()
            else -> 0.1f
        }
        val gradStartY = when {
            fillObj != null && fillObj.has("gradientStartY") -> fillObj.optDouble("gradientStartY", 0.1).toFloat()
            startObj != null && startObj.has("y") -> startObj.optDouble("y", 0.1).toFloat()
            else -> 0.1f
        }
        val gradEndX = when {
            fillObj != null && fillObj.has("gradientEndX") -> fillObj.optDouble("gradientEndX", 0.9).toFloat()
            endObj != null && endObj.has("x") -> endObj.optDouble("x", 0.9).toFloat()
            else -> 0.9f
        }
        val gradEndY = when {
            fillObj != null && fillObj.has("gradientEndY") -> fillObj.optDouble("gradientEndY", 0.9).toFloat()
            endObj != null && endObj.has("y") -> endObj.optDouble("y", 0.9).toFloat()
            else -> 0.9f
        }
        val selectedStopIdx = fillObj?.optInt("selectedStopIndex", 0) ?: 0

        val rawShapeStr = geomObj?.optString("type")?.takeIf { it.isNotBlank() }
            ?: geomObj?.optString("shapeId")?.takeIf { it.isNotBlank() }
            ?: geomObj?.optString("shapeKind")?.takeIf { it.isNotBlank() }
            ?: geomObj?.optString("kind")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("shapeKind", lObj.optString("shape", "rectangle"))
        val rawShapeId = geomObj?.optString("shapeId")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("shapeId", "")
        val shapeRes = resolveShape(rawShapeStr)
        val parsedShapeParams = ZenithProjectParserHelpers.parseJsonShapeParams(
            obj = geomObj?.optJSONObject("shapeParams") ?: geomObj?.optJSONObject("params") ?: lObj.optJSONObject("shapeParams"),
            shapeKind = shapeRes.kind
        )
        val rawCornerRadius = geomObj?.optDouble("cornerRadius", geomObj.optDouble("radius", 0.0))?.toFloat()
            ?: lObj.optDouble("cornerRadius", 0.0).toFloat()
        val cornerRadius = if (shapeRes.forcePillRadius && rawCornerRadius <= 0.5f) min(w, h) / 2f else rawCornerRadius
        val polyEdges = shapeRes.overrideEdges
            ?: geomObj?.optInt("polygonEdges", geomObj.optInt("starPoints", geomObj.optInt("sides", 6)))
            ?: 6
        val starRatio = shapeRes.overrideInnerRatio
            ?: geomObj?.optDouble("starInnerRatio", geomObj.optDouble("innerRadiusRatio", 0.5))?.toFloat()
            ?: 0.5f

        var strokeThickness = listOfNotNull(
            geomObj?.optDouble("strokeThickness", Double.NaN)?.takeIf { !it.isNaN() }?.toFloat(),
            geomObj?.optDouble("strokeWidth", Double.NaN)?.takeIf { !it.isNaN() }?.toFloat(),
            bezObj?.optDouble("strokeWidth", Double.NaN)?.takeIf { !it.isNaN() }?.toFloat(),
            bezObj?.optDouble("strokeThickness", Double.NaN)?.takeIf { !it.isNaN() }?.toFloat(),
            lObj.optDouble("strokeThickness", Double.NaN).takeIf { !it.isNaN() }?.toFloat(),
            lObj.optDouble("strokeWidth", Double.NaN).takeIf { !it.isNaN() }?.toFloat(),
            fillObj?.optDouble("strokeWidth", Double.NaN)?.takeIf { !it.isNaN() }?.toFloat()
        ).firstOrNull { it > 0f } ?: 0f

        val svgPathData = geomObj?.optString("svgPathData")?.takeIf { it.isNotBlank() }
            ?: geomObj?.optString("pathData")?.takeIf { it.isNotBlank() }
            ?: geomObj?.optString("path")?.takeIf { it.isNotBlank() }
            ?: geomObj?.optString("d")?.takeIf { it.isNotBlank() }
            ?: bezObj?.optString("svgPathData")?.takeIf { it.isNotBlank() }
            ?: bezObj?.optString("pathData")?.takeIf { it.isNotBlank() }
            ?: bezObj?.optString("path")?.takeIf { it.isNotBlank() }
            ?: bezObj?.optString("d")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("svgPathData")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("pathData")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("path")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("d")?.takeIf { it.isNotBlank() }

        val imageUri = srcObj?.optString("url") ?: lObj.optString("imageUri").takeIf { it.isNotEmpty() }
        val originalSourceUri = srcObj?.optString("originalSourceUri")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("originalSourceUri").takeIf { it.isNotBlank() }
        val backupDataUrl = srcObj?.optString("backupDataUrl")?.takeIf { it.isNotBlank() }
            ?: srcObj?.optString("base64Ref")?.takeIf { it.isNotBlank() }
            ?: lObj.optString("backupDataUrl", "")
        if (backupDataUrl.isNotBlank() && !imageUri.isNullOrBlank()) {
            com.zenith.studio.data.repository.AssetImportEngine.warmPreviewProxyCacheOnly(imageUri, backupDataUrl)
        }

        val isClosed = when {
            bezObj != null && bezObj.has("closed") -> bezObj.optBoolean("closed", true)
            bezObj != null && bezObj.has("isClosed") -> bezObj.optBoolean("isClosed", true)
            lObj.has("isClosed") -> lObj.optBoolean("isClosed", true)
            lObj.has("closed") -> lObj.optBoolean("closed", true)
            lObj.has("isPathClosed") -> lObj.optBoolean("isPathClosed", true)
            else -> true
        }

        // Determine Stroke-only vs Fill mode for Bezier & Vector paths:
        val strokeModeRequested = isStrokeOnlyModeString(rawFillType) ||
            isStrokeOnlyModeString(lObj.optString("fillMode")) ||
            isStrokeOnlyModeString(bezObj?.optString("fillMode")) ||
            fillMode == FillMode.NONE ||
            (bezObj != null && bezObj.has("filled") && !bezObj.optBoolean("filled", true)) ||
            (bezObj != null && bezObj.has("isFilled") && !bezObj.optBoolean("isFilled", true)) ||
            (bezObj != null && bezObj.has("fillEnabled") && !bezObj.optBoolean("fillEnabled", true)) ||
            (lObj.has("isFilled") && !lObj.optBoolean("isFilled", true)) ||
            (lObj.has("fillEnabled") && !lObj.optBoolean("fillEnabled", true)) ||
            (lObj.has("isBezierFilled") && !lObj.optBoolean("isBezierFilled", true)) ||
            (lObj.has("isPathFilled") && !lObj.optBoolean("isPathFilled", true))

        val explicitFilledTrue = (bezObj != null && bezObj.has("filled") && bezObj.optBoolean("filled", false)) ||
            (bezObj != null && bezObj.has("isFilled") && bezObj.optBoolean("isFilled", false)) ||
            (bezObj != null && bezObj.has("fillEnabled") && bezObj.optBoolean("fillEnabled", false)) ||
            (lObj.has("isFilled") && lObj.optBoolean("isFilled", false)) ||
            (lObj.has("fillEnabled") && lObj.optBoolean("fillEnabled", false)) ||
            (lObj.has("isPathFilled") && lObj.optBoolean("isPathFilled", false))

        val hasExplicitFillColor = (fillObj != null && (fillObj.has("color") || fillObj.has("fillColor") || fillObj.has("solidColor") || fillObj.has("stops") || fillObj.has("gradientStops"))) ||
            lObj.has("fillColor") || lObj.has("color")

        val isFilled = when {
            strokeModeRequested -> false
            explicitFilledTrue -> true
            kind == LayerKind.BEZIER && !isClosed -> false
            kind == LayerKind.BEZIER && strokeThickness > 0.5f && !hasExplicitFillColor -> false
            else -> true
        }

        if (!isFilled && strokeThickness <= 0.5f) {
            strokeThickness = 4.5f
        }

        val fillStyle = FillStyle(
            mode = if (!isFilled && kind == LayerKind.SHAPE && stopsList.size < 2) FillMode.NONE else fillMode,
            solidColorArgb = fillCol,
            opacity = fillOp.coerceIn(0f, 1f),
            gradientPattern = gradPat,
            gradientAngle = gradAng,
            gradientScale = gradScale,
            gradientStartX = gradStartX,
            gradientStartY = gradStartY,
            gradientEndX = gradEndX,
            gradientEndY = gradEndY,
            radialOuterRadiusRatio = (fillObj?.optDouble("radialOuterRadiusRatio", 1.0)?.toFloat() ?: 1f).coerceIn(0.05f, 3f),
            radialInnerCoreRatio = (fillObj?.optDouble("radialInnerCoreRatio", 0.0)?.toFloat() ?: 0f).coerceIn(0f, 0.95f),
            radialAspectRatio = (fillObj?.optDouble("radialAspectRatio", 1.0)?.toFloat() ?: 1f).coerceIn(0.2f, 3f),
            sweepStartAngleDeg = (fillObj?.optDouble("sweepStartAngleDeg", 0.0)?.toFloat() ?: 0f).coerceIn(-180f, 180f),
            sweepArcSpanDeg = (fillObj?.optDouble("sweepArcSpanDeg", 360.0)?.toFloat() ?: 360f).coerceIn(15f, 360f),
            sweepSmoothSeam = fillObj?.optBoolean("sweepSmoothSeam", false) ?: false,
            reflectedRepeatCount = (fillObj?.optDouble("reflectedRepeatCount", 1.0)?.toFloat() ?: 1f).coerceIn(1f, 5f),
            stops = if (stopsList.size >= 2) stopsList else listOf(GradientStop(0f, fillCol), GradientStop(1f, 0xFF00E5FFL)),
            selectedStopIndex = selectedStopIdx
        )

        val autoSmooth = bezObj?.optBoolean("autoSmooth", lObj.optBoolean("autoSmooth", false)) ?: false
        val coordSpace = bezObj?.optString("coordinateSpace", lObj.optString("coordinateSpace", "local")) ?: "local"
        val contoursArr = bezObj?.optJSONArray("contours")
            ?: geomObj?.optJSONArray("contours")
            ?: lObj.optJSONArray("bezierContours")
            ?: lObj.optJSONArray("contours")
        val nodesArr = bezObj?.optJSONArray("nodes")
            ?: bezObj?.optJSONArray("points")
            ?: bezObj?.optJSONArray("vertices")
            ?: geomObj?.optJSONArray("nodes")
            ?: geomObj?.optJSONArray("points")
            ?: geomObj?.optJSONArray("vertices")
            ?: lObj.optJSONArray("bezierNodes")
            ?: lObj.optJSONArray("nodes")
            ?: lObj.optJSONArray("points")
            ?: lObj.optJSONArray("vertices")
        val (bezierContours, normPos, normSize) = ZenithProjectParserHelpers.parseAndNormalizeBezierContours(
            contoursArr = contoursArr,
            fallbackNodesArr = nodesArr,
            defaultClosed = isClosed,
            autoSmooth = autoSmooth,
            coordSpace = coordSpace,
            hasExplicitPosition = hasExplicitPos,
            initialPosX = posX,
            initialPosY = posY,
            initialW = w,
            initialH = h,
            layerId = id,
            fallbackSvgPathData = svgPathData
        )
        val bezierNodes = bezierContours.firstOrNull()?.nodes ?: emptyList()
        val effectiveClosed = bezierContours.firstOrNull()?.closed ?: isClosed
        if (kind == LayerKind.BEZIER && bezierNodes.isNotEmpty()) {
            posX = normPos.first
            posY = normPos.second
            w = normSize.first
            h = normSize.second
            if (!isFilled && strokeThickness <= 0.5f) strokeThickness = 4.5f
        }

        val brushPresetId = parseBrushPresetId(brushObj?.opt("preset") ?: brushObj?.opt("presetId") ?: lObj.opt("brushPresetId"))
        val brushStrokeW = brushObj?.optDouble("strokeWidth", 22.0)?.toFloat() ?: 22f
        val brushHardness = brushObj?.optDouble("hardness", 0.85)?.toFloat() ?: 0.85f
        val brushSmoothing = brushObj?.optBoolean("smoothing", true) ?: true
        val rasterStrokes = parseRasterStrokes(brushObj, lObj, brushPresetId, brushStrokeW, brushHardness, fillCol)

        val threeDState = if (threeDObj != null) {
            val colStr = threeDObj.optString("color", threeDObj.optString("extrusionColor", ""))
            ThreeDExtrusionState(
                enabled = threeDObj.optBoolean("enabled", true),
                extrusionDepth = threeDObj.optDouble("depth", threeDObj.optDouble("extrusionDepth", 30.0)).toFloat(),
                extrusionAngle = threeDObj.optDouble("extrusionAngle", 135.0).toFloat(),
                perspectiveFov = threeDObj.optDouble("perspectiveFov", 800.0).toFloat(),
                bevelWidth = threeDObj.optDouble("bevelWidth", 4.0).toFloat(),
                bevelHeight = threeDObj.optDouble("bevelHeight", 4.0).toFloat(),
                rotateX = threeDObj.optDouble("rotateX", threeDObj.optDouble("rotationX", 0.0)).toFloat(),
                rotateY = threeDObj.optDouble("rotateY", threeDObj.optDouble("rotationY", 0.0)).toFloat(),
                rotateZ = threeDObj.optDouble("rotateZ", threeDObj.optDouble("rotationZ", 0.0)).toFloat(),
                lightAngle = threeDObj.optDouble("lightAngle", threeDObj.optDouble("angle", 135.0)).toFloat(),
                lightElevation = threeDObj.optDouble("lightElevation", 45.0).toFloat(),
                ambientLight = threeDObj.optDouble("ambientLight", 0.4).toFloat(),
                specularIntensity = threeDObj.optDouble("specularIntensity", 0.6).toFloat(),
                useCustomExtrusionColor = threeDObj.optBoolean("useCustomColor", threeDObj.optBoolean("useCustomExtrusionColor", colStr.isNotBlank())),
                extrusionColorArgb = parseHexColor(colStr, 0xFF059669L)
            )
        } else ThreeDExtrusionState()

        val imageAdjustState = if (imgAdjObj != null) {
            ImageAdjustAndCropState(
                cropLeft = imgAdjObj.optDouble("cropLeft", 0.0).toFloat().coerceIn(0f, 0.9f),
                cropTop = imgAdjObj.optDouble("cropTop", 0.0).toFloat().coerceIn(0f, 0.9f),
                cropRight = imgAdjObj.optDouble("cropRight", 0.0).toFloat().coerceIn(0f, 0.9f),
                cropBottom = imgAdjObj.optDouble("cropBottom", 0.0).toFloat().coerceIn(0f, 0.9f),
                brightness = imgAdjObj.optDouble("brightness", 0.0).toFloat().coerceIn(-1f, 1f),
                contrast = imgAdjObj.optDouble("contrast", 1.0).toFloat().coerceIn(0f, 3f),
                saturation = imgAdjObj.optDouble("saturation", 1.0).toFloat().coerceIn(0f, 3f),
                tintColorArgb = parseHexColor(imgAdjObj.optString("tintColor", "#00E676"), 0xFF00E676L),
                tintIntensity = imgAdjObj.optDouble("tintIntensity", 0.0).toFloat().coerceIn(0f, 1f),
                chromaKeyEnabled = imgAdjObj.optBoolean("chromaKeyEnabled", false),
                chromaKeyColorArgb = parseHexColor(imgAdjObj.optString("chromaKeyColor", "#00FF00"), 0xFF00FF00L),
                chromaKeyTolerance = imgAdjObj.optDouble("chromaKeyTolerance", 0.25).toFloat().coerceIn(0f, 1f)
            )
        } else ImageAdjustAndCropState()

        val shapeTextureState = if (texObj != null) {
            val texAsset = texObj.optString("assetUri", texObj.optString("url", ""))
            ShapeTextureState(
                enabled = texObj.optBoolean("enabled", texAsset.isNotBlank()),
                assetUri = texAsset,
                originalSourceUri = texObj.optString("originalSourceUri", texAsset),
                backupDataUrl = texObj.optString("backupDataUrl", ""),
                maintainRatio = texObj.optBoolean("maintainRatio", true),
                scalePct = texObj.optDouble("scalePct", 100.0).toFloat().coerceIn(10f, 300f),
                offsetXPct = texObj.optDouble("offsetXPct", 0.0).toFloat().coerceIn(-100f, 100f),
                offsetYPct = texObj.optDouble("offsetYPct", 0.0).toFloat().coerceIn(-100f, 100f),
                opacityPct = texObj.optDouble("opacityPct", 100.0).toFloat().coerceIn(0f, 100f)
            )
        } else ShapeTextureState()

        val cornerMap = mutableMapOf<Int, Vec2>()
        val rotation = tfObj?.optDouble("rotation", tfObj.optDouble("angle", 0.0))?.toFloat()
            ?: lObj.optDouble("rotation", lObj.optDouble("angle", 0.0)).toFloat()
        val scaleX = tfObj?.optDouble("scaleX", 1.0)?.toFloat() ?: lObj.optDouble("scaleX", 1.0).toFloat()
        val scaleY = tfObj?.optDouble("scaleY", 1.0)?.toFloat() ?: lObj.optDouble("scaleY", 1.0).toFloat()
        val skewX = tfObj?.optDouble("skewX", 0.0)?.toFloat() ?: lObj.optDouble("skewX", 0.0).toFloat()
        val skewY = tfObj?.optDouble("skewY", 0.0)?.toFloat() ?: lObj.optDouble("skewY", 0.0).toFloat()
        val pivotX = tfObj?.optDouble("pivotX", 0.5)?.toFloat() ?: 0.5f
        val pivotY = tfObj?.optDouble("pivotY", 0.5)?.toFloat() ?: 0.5f
        val lockAspect = tfObj?.optBoolean("lockAspectRatio", false) ?: false

        val meshState = if (meshObj != null) {
            val offsetsMap = LinkedHashMap<String, Vec2>()
            meshObj.optJSONObject("nodeOffsets")?.let { noObj ->
                val keys = noObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    noObj.optJSONObject(k)?.let { vObj ->
                        offsetsMap[k] = Vec2(
                            vObj.optDouble("x", 0.0).toFloat().coerceIn(-2.5f, 2.5f),
                            vObj.optDouble("y", 0.0).toFloat().coerceIn(-2.5f, 2.5f)
                        )
                    }
                }
            }
            MeshState(
                enabled = meshObj.optBoolean("enabled", offsetsMap.isNotEmpty()),
                cols = meshObj.optInt("cols", 3).coerceIn(1, 16),
                rows = meshObj.optInt("rows", 3).coerceIn(1, 16),
                smoothness = meshObj.optDouble("smoothness", 100.0).toFloat().coerceIn(0f, 100f),
                repeatEnabled = meshObj.optBoolean("repeatEnabled", false),
                repeatX = meshObj.optDouble("repeatX", 1.0).toFloat().coerceIn(0.01f, 100f),
                repeatY = meshObj.optDouble("repeatY", 1.0).toFloat().coerceIn(0.01f, 100f),
                phaseX = meshObj.optDouble("phaseX", 0.0).toFloat(),
                phaseY = meshObj.optDouble("phaseY", 0.0).toFloat(),
                smoothInterpolation = meshObj.optBoolean("smoothInterpolation", true),
                nodeOffsets = offsetsMap
            )
        } else MeshState()

        val baseTransform = TransformState(
            posX = posX, posY = posY, width = w, height = h,
            rotation = rotation, scaleX = scaleX, scaleY = scaleY,
            lockAspectRatio = lockAspect, skewX = skewX, skewY = skewY,
            pivotX = pivotX, pivotY = pivotY, mesh = meshState
        )
        var persp = baseTransform.perspective
        if (perspObj != null) {
            val repMode = parseRepeatMode(perspObj.optString("repeatMode", "clamp_off"))
            val rx = perspObj.optInt("repeatX", 1).coerceIn(1, 10)
            val ry = perspObj.optInt("repeatY", 1).coerceIn(1, 10)
            val en = perspObj.optBoolean("enabled", repMode != PerspectiveRepeatMode.OFF)
            persp = persp.copy(enabled = en, repeatMode = repMode, repeatX = rx, repeatY = ry)
            val cArr = perspObj.optJSONArray("corners")
            if (cArr != null) {
                for (cIdx in 0 until cArr.length()) {
                    val cObj = cArr.getJSONObject(cIdx)
                    cornerMap[cObj.optInt("index", cIdx)] = Vec2(
                        cObj.optDouble("x", 0.0).toFloat(),
                        cObj.optDouble("y", 0.0).toFloat()
                    )
                }
            }
        }
        persp = resolvePerspective(persp, cornerMap, perspObj, posX, posY, w, h)

        val borderShadows = mutableListOf<BorderShadowItem>()
        val fxStack = mutableListOf<FxEffectInstance>()

        val fillStrokeW = fillObj?.optDouble("strokeWidth", 0.0)?.toFloat() ?: 0f
        val fillStrokeCol = fillObj?.optString("strokeColor", "") ?: ""
        if (isFilled && fillStrokeW > 0.5f && fillStrokeCol.isNotBlank() && !fillStrokeCol.equals("#00000000", true)) {
            borderShadows.add(
                BorderShadowItem(
                    id = "bs_${UUID.randomUUID().toString().take(5)}",
                    name = "Border Stroke FX #1",
                    enabled = true, dropShadowEnabled = false, innerShadowEnabled = false, strokeEnabled = true,
                    strokeWidth = fillStrokeW, borderCornerRadius = cornerRadius,
                    strokeColorArgb = parseHexColor(fillStrokeCol, 0xFF22C55EL)
                )
            )
        }

        if (borderShadowsArr != null) {
            for (bIdx in 0 until borderShadowsArr.length()) {
                borderShadowsArr.optJSONObject(bIdx)?.let { bObj ->
                    borderShadows.add(parseBorderShadowItemJson(bObj, cornerRadius, borderShadows.size + 1))
                }
            }
        }

        if (fxArr != null) {
            for (fIdx in 0 until fxArr.length()) {
                val fxObj = fxArr.optJSONObject(fIdx) ?: continue
                val rawEffectKind = fxObj.optString(
                    "effect",
                    fxObj.optString("type", fxObj.optString("typeId", fxObj.optString("id", "")))
                ).lowercase(Locale.US)
                when (rawEffectKind) {
                    "dropshadow", "drop_shadow" -> {
                        if (fxObj.has("typeId")) fxStack.add(parseShaderFxInstance(fxObj))
                        else borderShadows.add(parseDropShadowJson(fxObj, borderShadows.size + 1))
                    }
                    "innershadow", "inner_shadow" -> {
                        if (fxObj.has("typeId")) fxStack.add(parseShaderFxInstance(fxObj))
                        else borderShadows.add(parseInnerShadowJson(fxObj, borderShadows.size + 1))
                    }
                    "stroke", "border", "outer_stroke", "inner_border", "inner_stroke" ->
                        borderShadows.add(parseStrokeJson(fxObj, cornerRadius, borderShadows.size + 1))
                    "" -> Unit
                    else -> fxStack.add(parseShaderFxInstance(fxObj))
                }
            }
        }

        if (topShaderFxArr != null) {
            for (k in 0 until topShaderFxArr.length()) {
                topShaderFxArr.optJSONObject(k)?.let { fxStack.add(parseShaderFxInstance(it)) }
            }
        }

        if (fxMapObj != null) {
            fxMapObj.optJSONObject("dropShadow")?.let { borderShadows.add(parseDropShadowJson(it, borderShadows.size + 1)) }
            fxMapObj.optJSONObject("innerShadow")?.let { borderShadows.add(parseInnerShadowJson(it, borderShadows.size + 1)) }
            (fxMapObj.optJSONObject("stroke") ?: fxMapObj.optJSONObject("border"))?.let {
                borderShadows.add(parseStrokeJson(it, cornerRadius, borderShadows.size + 1))
            }
            fxMapObj.optJSONArray("shaderFx")?.let { sArr ->
                for (k in 0 until sArr.length()) {
                    sArr.optJSONObject(k)?.let { fxStack.add(parseShaderFxInstance(it)) }
                }
            }
        }

        return LayerModel(
            id = id, name = name, kind = kind,
            parentGroupId = parentGroupId,
            isGroupExpanded = isGroupExpanded,
            visible = lObj.optBoolean("visible", true),
            locked = lObj.optBoolean("locked", false),
            alphaLock = alphaLock,
            clipMask = maskMode == LayerMaskMode.CLIP_INTERSECT || clipMaskFlag,
            maskMode = maskMode,
            opacity = lObj.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
            fillOpacity = lObj.optDouble("layerFillOpacity", 1.0).toFloat().coerceIn(0f, 1f),
            blendMode = blend,
            groupCompositing = com.zenith.studio.effects.blending.GroupCompositingMode.fromWireValue(
                lObj.optString("groupCompositing", "pass_through")
            ),
            shapeKind = shapeRes.kind,
            shapeId = rawShapeId.ifBlank { shapeRes.kind.canonicalShapeId },
            shapeParams = parsedShapeParams,
            svgPathData = svgPathData,
            cornerRadius = cornerRadius, polygonEdges = polyEdges, starInnerRadiusRatio = starRatio,
            strokeThickness = strokeThickness,
            fill = fillStyle,
            shapeTexture = shapeTextureState,
            textContent = textContent, fontSize = fontSize,
            fontAssetId = fontAssetId, fontFamily = fontFamily, textAlign = textAlign,
            isBold = isBold, isItalic = isItalic, isUnderlined = isUnderline,
            letterSpacing = letterSpacing, lineSpacing = lineSpacing,
            textCurveAngle = textCurveAngle,
            textPathMode = textPathMode,
            targetPathLayerId = targetPathLayerId,
            textPathProgressPct = textPathProgressPct,
            textPathRadiusPx = textPathRadiusPx,
            textPathEdgeOffsetPx = textPathEdgeOffsetPx,
            textPathAutoFitSpacing = textPathAutoFitSpacing,
            textPathFlipSide = textPathFlipSide,
            textPathShapeKind = textPathShapeKind,
            glowRadius = glowRadius, glowColorArgb = glowColor,
            spans = textSpans,
            imageUri = imageUri,
            originalSourceUri = originalSourceUri,
            backupDataUrl = backupDataUrl,
            imageAdjust = imageAdjustState,
            text3DStateJson = lObj.optString("text3DStateJson", "").takeIf { it.isNotBlank() },
            procedural3DStateJson = lObj.optString("procedural3DStateJson", "").takeIf { it.isNotBlank() },
            isPathClosed = effectiveClosed, isPathFilled = isFilled,
            bezierNodes = bezierNodes,
            bezierContours = bezierContours,
            activeBezierContourIndex = 0,
            bezierCurveAmount = 0f,
            brushPresetId = brushPresetId, brushStrokeWidth = brushStrokeW,
            brushHardness = brushHardness, brushSmoothing = brushSmoothing,
            rasterStrokes = rasterStrokes,
            threeD = threeDState,
            borderShadows = borderShadows, fxStack = fxStack,
            transform = baseTransform.copy(perspective = persp)
        )
    }

    private fun parseRasterStrokes(
        brushObj: JSONObject?,
        lObj: JSONObject,
        brushPresetId: Int,
        brushStrokeW: Float,
        brushHardness: Float,
        fillCol: Long
    ): List<RasterBrushStroke> {
        val rasterStrokes = mutableListOf<RasterBrushStroke>()
        val strokesArr = brushObj?.optJSONArray("strokes") ?: lObj.optJSONArray("rasterStrokes")
        if (strokesArr != null) {
            for (sIdx in 0 until strokesArr.length()) {
                val sObj = strokesArr.getJSONObject(sIdx)
                val pts = mutableListOf<Vec2>()
                val ptsArr = sObj.optJSONArray("points")
                if (ptsArr != null) {
                    for (pIdx in 0 until ptsArr.length()) {
                        val pObj = ptsArr.getJSONObject(pIdx)
                        pts.add(Vec2(pObj.optDouble("x", 0.0).toFloat(), pObj.optDouble("y", 0.0).toFloat()))
                    }
                }
                rasterStrokes.add(
                    RasterBrushStroke(
                        id = sObj.optString("id", "stroke_$sIdx"),
                        brushPresetId = parseBrushPresetId(sObj.opt("preset") ?: sObj.opt("presetId") ?: brushPresetId),
                        strokeWidth = sObj.optDouble("strokeWidth", brushStrokeW.toDouble()).toFloat(),
                        hardness = sObj.optDouble("hardness", brushHardness.toDouble()).toFloat(),
                        opacity = sObj.optDouble("opacity", 1.0).toFloat(),
                        smoothness = sObj.optDouble("smoothness", 0.55).toFloat(),
                        colorArgb = parseHexColor(sObj.optString("color"), fillCol),
                        isEraser = sObj.optBoolean("isEraser", false),
                        points = pts
                    )
                )
            }
        } else if (brushObj?.optJSONArray("points") != null) {
            val ptsArr = brushObj.getJSONArray("points")
            val pts = mutableListOf<Vec2>()
            for (pIdx in 0 until ptsArr.length()) {
                val pObj = ptsArr.getJSONObject(pIdx)
                pts.add(Vec2(pObj.optDouble("x", 0.0).toFloat(), pObj.optDouble("y", 0.0).toFloat()))
            }
            rasterStrokes.add(
                RasterBrushStroke(
                    id = "stroke_0",
                    brushPresetId = brushPresetId,
                    strokeWidth = brushStrokeW,
                    hardness = brushHardness,
                    opacity = 1f,
                    smoothness = 0.55f,
                    colorArgb = parseHexColor(brushObj.optString("color"), fillCol),
                    isEraser = false,
                    points = pts
                )
            )
        }
        return rasterStrokes
    }
}
