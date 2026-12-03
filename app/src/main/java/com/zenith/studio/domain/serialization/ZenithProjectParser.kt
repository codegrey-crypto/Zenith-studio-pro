package com.zenith.studio.domain.serialization

import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.GradientStop
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.PerspectiveRepeatMode
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TextAlignMode
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.extractAlphaFromHex
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.isRealWorldFontFamilyName
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.isStrokeOnlyModeString
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseBorderStrokeType
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseHexColor
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseRepeatMode
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseShaderFxInstance
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseStudioFontFamily
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.resolveFillModeAndPattern
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.resolveLayerKind
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.resolvePerspective
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.resolveShape
import com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.smoothBezierNodesIfNeeded
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * Lossless parser for `<ZenithProject>` XML (.zml / .xml) and `.zenith` / `.json` project scripts.
 */
object ZenithProjectParser {

    fun parseZenithXml(xml: String, fallbackDoc: StudioDocument): StudioDocument? {
        return runCatching {
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            parser.setInput(StringReader(xml))
            var event = parser.eventType

            var docTitle = fallbackDoc.title
            var dpi = fallbackDoc.config.activeDpi
            val artboards = mutableListOf<ArtboardModel>()

            var curAbId = "artboard_1"
            var curAbName = "ARTBOARD 1"
            var curAbW = 1080
            var curAbH = 1350
            var curAbOx = 0f
            var curAbOy = 0f
            var curAbBg = 0xFF0B1310L
            var curLayers = mutableListOf<LayerModel>()

            var curLayer: LayerModel? = null
            var curCenterX: Float? = null
            var curCenterY: Float? = null
            var curPosX: Float? = null
            var curPosY: Float? = null
            var curW: Float? = null
            var curH: Float? = null
            var curAutoSmoothBezier = false
            var insideTextTag = false
            val curCorners = mutableMapOf<Int, Vec2>()
            val curShadows = mutableListOf<BorderShadowItem>()
            val curFxStack = mutableListOf<FxEffectInstance>()
            val curStops = mutableListOf<GradientStop>()
            val curBezierNodes = mutableListOf<BezierNode>()

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.lowercase(Locale.US)) {
                            "zenithproject", "zenith", "zml", "project" -> {
                                docTitle = parser.getAttributeValue(null, "name")
                                    ?: parser.getAttributeValue(null, "projectName")
                                    ?: parser.getAttributeValue(null, "title")
                                    ?: docTitle
                                dpi = parser.getAttributeValue(null, "dpi")?.toIntOrNull() ?: dpi
                                parser.getAttributeValue(null, "width")?.toIntOrNull()?.let { curAbW = it }
                                parser.getAttributeValue(null, "widthPx")?.toIntOrNull()?.let { curAbW = it }
                                parser.getAttributeValue(null, "height")?.toIntOrNull()?.let { curAbH = it }
                                parser.getAttributeValue(null, "heightPx")?.toIntOrNull()?.let { curAbH = it }
                                val rootBgAttr = parser.getAttributeValue(null, "background")
                                    ?: parser.getAttributeValue(null, "backgroundColor")
                                    ?: parser.getAttributeValue(null, "bgColor")
                                if (!rootBgAttr.isNullOrBlank()) {
                                    curAbBg = parseHexColor(rootBgAttr, 0xFF0B1310L)
                                }
                            }
                            "artboard", "canvas" -> {
                                curAbId = parser.getAttributeValue(null, "id") ?: "artboard_${artboards.size + 1}"
                                curAbName = parser.getAttributeValue(null, "name") ?: "ARTBOARD ${artboards.size + 1}"
                                curAbW = parser.getAttributeValue(null, "width")?.toIntOrNull()
                                    ?: parser.getAttributeValue(null, "widthPx")?.toIntOrNull() ?: 1080
                                curAbH = parser.getAttributeValue(null, "height")?.toIntOrNull()
                                    ?: parser.getAttributeValue(null, "heightPx")?.toIntOrNull() ?: 1350
                                curAbOx = parser.getAttributeValue(null, "offsetX")?.toFloatOrNull() ?: 0f
                                curAbOy = parser.getAttributeValue(null, "offsetY")?.toFloatOrNull() ?: 0f
                                val bgAttr = parser.getAttributeValue(null, "background")
                                    ?: parser.getAttributeValue(null, "backgroundColor")
                                    ?: parser.getAttributeValue(null, "bgColor")
                                curAbBg = parseHexColor(bgAttr, 0xFF0B1310L)
                                curLayers = mutableListOf()
                            }
                            "layer" -> {
                                val id = parser.getAttributeValue(null, "id") ?: "layer_${UUID.randomUUID().toString().take(5)}"
                                val name = parser.getAttributeValue(null, "name") ?: "Studio Layer"
                                val rawKind = parser.getAttributeValue(null, "type")
                                    ?: parser.getAttributeValue(null, "kind")
                                    ?: "shape"
                                val kind = resolveLayerKind(rawKind, false, false, false, false, false)
                                val opacity = parser.getAttributeValue(null, "opacity")?.toFloatOrNull() ?: 1f
                                val visible = parser.getAttributeValue(null, "visible")?.toBooleanStrictOrNull() ?: true
                                val locked = parser.getAttributeValue(null, "locked")?.toBooleanStrictOrNull() ?: false
                                val blendStr = parser.getAttributeValue(null, "blendMode")?.uppercase(Locale.US) ?: "NORMAL"
                                val blend = LayerBlendMode.entries.firstOrNull { it.name == blendStr } ?: LayerBlendMode.NORMAL

                                val fillModeAttr = parser.getAttributeValue(null, "fillMode")
                                val isFilledAttr = parser.getAttributeValue(null, "isFilled")?.toBooleanStrictOrNull()
                                    ?: parser.getAttributeValue(null, "filled")?.toBooleanStrictOrNull()
                                val isClosedAttr = parser.getAttributeValue(null, "isClosed")?.toBooleanStrictOrNull()
                                    ?: parser.getAttributeValue(null, "closed")?.toBooleanStrictOrNull() ?: true
                                val strokeWidthAttr = parser.getAttributeValue(null, "strokeWidth")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "strokeThickness")?.toFloatOrNull() ?: 0f
                                val strokeColorAttr = parser.getAttributeValue(null, "strokeColor")
                                    ?: parser.getAttributeValue(null, "stroke")
                                val layerPathFilled = when {
                                    isStrokeOnlyModeString(fillModeAttr) -> false
                                    isFilledAttr != null -> isFilledAttr
                                    kind == LayerKind.BEZIER && !isClosedAttr -> false
                                    else -> true
                                }
                                val initialStrokeW = if (!layerPathFilled && strokeWidthAttr <= 0.5f) 4.5f else strokeWidthAttr

                                curCorners.clear(); curShadows.clear(); curFxStack.clear(); curStops.clear(); curBezierNodes.clear()
                                curAutoSmoothBezier = parser.getAttributeValue(null, "autoSmooth")?.toBooleanStrictOrNull() ?: false
                                curCenterX = parser.getAttributeValue(null, "x")?.toFloatOrNull()
                                curCenterY = parser.getAttributeValue(null, "y")?.toFloatOrNull()
                                curPosX = parser.getAttributeValue(null, "posX")?.toFloatOrNull()
                                curPosY = parser.getAttributeValue(null, "posY")?.toFloatOrNull()
                                curW = parser.getAttributeValue(null, "width")?.toFloatOrNull()
                                curH = parser.getAttributeValue(null, "height")?.toFloatOrNull()
                                curLayer = LayerModel(
                                    id = id,
                                    name = name,
                                    kind = kind,
                                    visible = visible,
                                    locked = locked,
                                    opacity = opacity,
                                    blendMode = blend,
                                    isPathClosed = isClosedAttr,
                                    isPathFilled = layerPathFilled,
                                    strokeThickness = initialStrokeW,
                                    fill = if (!strokeColorAttr.isNullOrBlank()) {
                                        FillStyle(
                                            mode = if (!layerPathFilled && kind == LayerKind.SHAPE) FillMode.NONE else FillMode.SOLID,
                                            solidColorArgb = parseHexColor(strokeColorAttr, 0xFF22C55EL)
                                        )
                                    } else {
                                        FillStyle()
                                    }
                                )
                            }
                            "transform" -> {
                                parser.getAttributeValue(null, "x")?.toFloatOrNull()?.let { curCenterX = it }
                                parser.getAttributeValue(null, "y")?.toFloatOrNull()?.let { curCenterY = it }
                                parser.getAttributeValue(null, "posX")?.toFloatOrNull()?.let { curPosX = it }
                                parser.getAttributeValue(null, "posY")?.toFloatOrNull()?.let { curPosY = it }
                                parser.getAttributeValue(null, "width")?.toFloatOrNull()?.let { curW = it }
                                parser.getAttributeValue(null, "height")?.toFloatOrNull()?.let { curH = it }
                                val sx = parser.getAttributeValue(null, "scaleX")?.toFloatOrNull() ?: 1f
                                val sy = parser.getAttributeValue(null, "scaleY")?.toFloatOrNull() ?: 1f
                                val rot = parser.getAttributeValue(null, "rotation")?.toFloatOrNull() ?: 0f
                                val skX = parser.getAttributeValue(null, "skewX")?.toFloatOrNull() ?: 0f
                                val skY = parser.getAttributeValue(null, "skewY")?.toFloatOrNull() ?: 0f
                                curLayer = curLayer?.let { l ->
                                    l.copy(transform = l.transform.copy(scaleX = sx, scaleY = sy, rotation = rot, skewX = skX, skewY = skY))
                                }
                            }
                            "geometry", "shape" -> {
                                parser.getAttributeValue(null, "width")?.toFloatOrNull()?.let { curW = it }
                                parser.getAttributeValue(null, "height")?.toFloatOrNull()?.let { curH = it }
                                val cr = parser.getAttributeValue(null, "cornerRadius")?.toFloatOrNull() ?: 0f
                                val edges = parser.getAttributeValue(null, "polygonEdges")?.toIntOrNull()
                                    ?: parser.getAttributeValue(null, "starPoints")?.toIntOrNull() ?: 6
                                val starRatio = parser.getAttributeValue(null, "starInnerRatio")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "innerRadiusRatio")?.toFloatOrNull() ?: 0.5f
                                val strokeT = parser.getAttributeValue(null, "strokeThickness")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "strokeWidth")?.toFloatOrNull() ?: 0f
                                val rawShape = parser.getAttributeValue(null, "type")
                                    ?: parser.getAttributeValue(null, "kind")
                                    ?: parser.getAttributeValue(null, "shapeKind")
                                    ?: parser.getAttributeValue(null, "shapeId")
                                    ?: "RECTANGLE"
                                val rawShapeId = parser.getAttributeValue(null, "shapeId") ?: ""
                                val parsedParams = ZenithProjectParserHelpers.decodeShapeParamsAttr(
                                    parser.getAttributeValue(null, "shapeParams")
                                )
                                val shapeRes = resolveShape(rawShape)
                                curLayer = curLayer?.let { l ->
                                    val w = curW ?: 320f
                                    val h = curH ?: 320f
                                    val effCr = if (shapeRes.forcePillRadius && cr <= 0.5f) min(w, h) / 2f else cr
                                    l.copy(
                                        shapeKind = shapeRes.kind,
                                        shapeId = rawShapeId.ifBlank { shapeRes.kind.canonicalShapeId },
                                        shapeParams = parsedParams,
                                        cornerRadius = effCr,
                                        polygonEdges = shapeRes.overrideEdges ?: edges,
                                        starInnerRadiusRatio = shapeRes.overrideInnerRatio ?: starRatio,
                                        strokeThickness = if (strokeT > 0f) strokeT else l.strokeThickness
                                    )
                                }
                            }
                            "fill", "fillstyle" -> {
                                curStops.clear()
                                val rawCol = parser.getAttributeValue(null, "color")
                                    ?: parser.getAttributeValue(null, "fillColor")
                                    ?: parser.getAttributeValue(null, "strokeColor")
                                val col = parseHexColor(rawCol, curLayer?.fill?.solidColorArgb ?: 0xFF22C55EL)
                                val op = parser.getAttributeValue(null, "opacity")?.toFloatOrNull()
                                    ?: extractAlphaFromHex(rawCol) ?: 1f
                                val rawType = parser.getAttributeValue(null, "type")
                                    ?: parser.getAttributeValue(null, "fillType")
                                    ?: parser.getAttributeValue(null, "fillMode")
                                    ?: parser.getAttributeValue(null, "mode")
                                val rawPat = parser.getAttributeValue(null, "gradientPattern")
                                val (mode, pat) = resolveFillModeAndPattern(rawType, rawPat, rawCol, false)
                                val strokeModeFromFill = isStrokeOnlyModeString(rawType)
                                val ang = parser.getAttributeValue(null, "gradientAngle")?.toFloatOrNull() ?: 45f
                                val sc = parser.getAttributeValue(null, "gradientScale")?.toFloatOrNull() ?: 1f
                                val gStartX = parser.getAttributeValue(null, "gradientStartX")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "startX")?.toFloatOrNull() ?: 0.1f
                                val gStartY = parser.getAttributeValue(null, "gradientStartY")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "startY")?.toFloatOrNull() ?: 0.1f
                                val gEndX = parser.getAttributeValue(null, "gradientEndX")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "endX")?.toFloatOrNull() ?: 0.9f
                                val gEndY = parser.getAttributeValue(null, "gradientEndY")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "endY")?.toFloatOrNull() ?: 0.9f
                                val strokeW = parser.getAttributeValue(null, "strokeWidth")?.toFloatOrNull() ?: 0f
                                val strokeCol = parser.getAttributeValue(null, "strokeColor")
                                if (!strokeModeFromFill && strokeW > 0.5f && !strokeCol.isNullOrBlank()) {
                                    curShadows.add(
                                        BorderShadowItem(
                                            id = "bs_${UUID.randomUUID().toString().take(5)}",
                                            name = "Border Stroke FX #${curShadows.size + 1}",
                                            enabled = true, dropShadowEnabled = false, innerShadowEnabled = false, strokeEnabled = true,
                                            strokeWidth = strokeW, strokeColorArgb = parseHexColor(strokeCol, 0xFF22C55EL)
                                        )
                                    )
                                }
                                curLayer = curLayer?.let { l ->
                                    val nextPathFilled = if (strokeModeFromFill) false else l.isPathFilled
                                    val nextStrokeT = when {
                                        strokeW > 0f -> strokeW
                                        !nextPathFilled && l.strokeThickness <= 0.5f -> 4.5f
                                        else -> l.strokeThickness
                                    }
                                    l.copy(
                                        isPathFilled = nextPathFilled,
                                        strokeThickness = nextStrokeT,
                                        fill = FillStyle(
                                            mode = mode,
                                            solidColorArgb = col,
                                            opacity = op,
                                            gradientPattern = pat,
                                            gradientAngle = ang,
                                            gradientScale = sc,
                                            gradientStartX = gStartX,
                                            gradientStartY = gStartY,
                                            gradientEndX = gEndX,
                                            gradientEndY = gEndY
                                        )
                                    )
                                }
                            }
                            "stop", "gradientstop" -> {
                                val rawOff = parser.getAttributeValue(null, "offset")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "position")?.toFloatOrNull() ?: 0f
                                val off = if (rawOff > 1.001f) (rawOff / 100f).coerceIn(0f, 1f) else rawOff.coerceIn(0f, 1f)
                                val rawStopHex = parser.getAttributeValue(null, "color")
                                val parsedCol = parseHexColor(rawStopHex, 0xFF22C55EL)
                                val defaultOp = extractAlphaFromHex(rawStopHex) ?: 1f
                                val rawOp = parser.getAttributeValue(null, "opacity")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "alpha")?.toFloatOrNull()
                                    ?: defaultOp
                                val stopOp = if (rawOp > 1.001f) (rawOp / 100f).coerceIn(0f, 1f) else rawOp.coerceIn(0f, 1f)
                                val alphaByte = (stopOp * 255f).toInt().coerceIn(0, 255).toLong()
                                val finalCol = (alphaByte shl 24) or (parsedCol and 0x00FFFFFFL)
                                curStops.add(GradientStop(position = off, colorArgb = finalCol, opacity = stopOp))
                            }
                            "text" -> {
                                insideTextTag = true
                                val content = parser.getAttributeValue(null, "content") ?: ""
                                val fSize = parser.getAttributeValue(null, "fontSize")?.toFloatOrNull() ?: 48f
                                val rawFontAttr = parser.getAttributeValue(null, "font")
                                    ?: parser.getAttributeValue(null, "fontAssetId")
                                    ?: ""
                                val rawFamAttr = parser.getAttributeValue(null, "fontFamily")
                                    ?: parser.getAttributeValue(null, "fontName")
                                    ?: ""
                                val fAsset = when {
                                    rawFontAttr.isNotBlank() && rawFontAttr != "sys_roboto" -> rawFontAttr
                                    isRealWorldFontFamilyName(rawFamAttr) -> rawFamAttr.trim()
                                    rawFontAttr.isNotBlank() -> rawFontAttr
                                    else -> "sys_roboto"
                                }
                                val fFam = parseStudioFontFamily(rawFamAttr.ifBlank { fAsset })
                                val alignStr = parser.getAttributeValue(null, "align")?.uppercase(Locale.US) ?: "CENTER"
                                val align = TextAlignMode.entries.firstOrNull { it.name == alignStr } ?: TextAlignMode.CENTER
                                val bold = parser.getAttributeValue(null, "isBold")?.toBooleanStrictOrNull()
                                    ?: parser.getAttributeValue(null, "bold")?.toBooleanStrictOrNull() ?: true
                                val italic = parser.getAttributeValue(null, "isItalic")?.toBooleanStrictOrNull()
                                    ?: parser.getAttributeValue(null, "italic")?.toBooleanStrictOrNull() ?: false
                                val underline = parser.getAttributeValue(null, "underline")?.toBooleanStrictOrNull() ?: false
                                val rawLs = parser.getAttributeValue(null, "letterSpacing")?.toFloatOrNull() ?: 0f
                                val lSpacing = if (rawLs > 1.5f) (rawLs / fSize.coerceAtLeast(12f)).coerceIn(0f, 0.6f) else rawLs
                                val lnSpacing = parser.getAttributeValue(null, "lineSpacing")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "lineHeight")?.toFloatOrNull() ?: 1.05f
                                val curveAng = (parser.getAttributeValue(null, "curveAngle")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "textCurveAngle")?.toFloatOrNull() ?: 0f).coerceIn(-360f, 360f)
                                val glowR = parser.getAttributeValue(null, "glowRadius")?.toFloatOrNull() ?: 0f
                                val glowCol = parseHexColor(parser.getAttributeValue(null, "glowColor"), 0xFF00E676L)
                                curLayer = curLayer?.copy(
                                    kind = LayerKind.TEXT,
                                    textContent = content.ifBlank { curLayer?.textContent ?: "Text" },
                                    fontSize = fSize, fontAssetId = fAsset, fontFamily = fFam,
                                    textAlign = align, isBold = bold, isItalic = italic, isUnderlined = underline,
                                    letterSpacing = lSpacing, lineSpacing = lnSpacing, textCurveAngle = curveAng, glowRadius = glowR, glowColorArgb = glowCol
                                )
                            }
                            "source" -> {
                                curLayer = curLayer?.copy(kind = LayerKind.IMAGE, imageUri = parser.getAttributeValue(null, "url"))
                            }
                            "bezierpath", "bezier" -> {
                                val closed = parser.getAttributeValue(null, "closed")?.toBooleanStrictOrNull()
                                    ?: parser.getAttributeValue(null, "isClosed")?.toBooleanStrictOrNull()
                                    ?: curLayer?.isPathClosed ?: true
                                val fillModeAttr = parser.getAttributeValue(null, "fillMode")
                                val explicitFilled = parser.getAttributeValue(null, "filled")?.toBooleanStrictOrNull()
                                    ?: parser.getAttributeValue(null, "isFilled")?.toBooleanStrictOrNull()
                                val filled = when {
                                    isStrokeOnlyModeString(fillModeAttr) -> false
                                    explicitFilled != null -> explicitFilled
                                    curLayer?.isPathFilled == false -> false
                                    !closed -> false
                                    else -> true
                                }
                                curAutoSmoothBezier = parser.getAttributeValue(null, "autoSmooth")?.toBooleanStrictOrNull() ?: curAutoSmoothBezier
                                val sw = parser.getAttributeValue(null, "strokeWidth")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "strokeThickness")?.toFloatOrNull()
                                    ?: curLayer?.strokeThickness ?: 0f
                                val finalSw = if (!filled && sw <= 0.5f) 4.5f else sw
                                val strokeColAttr = parser.getAttributeValue(null, "strokeColor")
                                    ?: parser.getAttributeValue(null, "color")
                                curLayer = curLayer?.let { l ->
                                    val updatedFill = if (!strokeColAttr.isNullOrBlank()) {
                                        l.fill.copy(solidColorArgb = parseHexColor(strokeColAttr, l.fill.solidColorArgb))
                                    } else l.fill
                                    l.copy(
                                        kind = LayerKind.BEZIER,
                                        isPathClosed = closed,
                                        isPathFilled = filled,
                                        strokeThickness = finalSw,
                                        fill = updatedFill
                                    )
                                }
                            }
                            "node" -> {
                                val x = parser.getAttributeValue(null, "x")?.toFloatOrNull() ?: 0f
                                val y = parser.getAttributeValue(null, "y")?.toFloatOrNull() ?: 0f
                                val inX = parser.getAttributeValue(null, "inX")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "handleInX")?.toFloatOrNull()?.let { x + it }
                                    ?: x
                                val inY = parser.getAttributeValue(null, "inY")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "handleInY")?.toFloatOrNull()?.let { y + it }
                                    ?: y
                                val outX = parser.getAttributeValue(null, "outX")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "handleOutX")?.toFloatOrNull()?.let { x + it }
                                    ?: x
                                val outY = parser.getAttributeValue(null, "outY")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "handleOutY")?.toFloatOrNull()?.let { y + it }
                                    ?: y
                                val nodeTypeAttr = parser.getAttributeValue(null, "nodeType")?.uppercase(Locale.US).orEmpty()
                                val handleModeAttr = parser.getAttributeValue(null, "handleMode")?.lowercase(Locale.US).orEmpty()
                                val hasNonZeroHandles = kotlin.math.hypot(inX - x, inY - y) >= 0.5f || kotlin.math.hypot(outX - x, outY - y) >= 0.5f
                                val sm = when {
                                    handleModeAttr in listOf("corner", "sharp", "linear") -> false
                                    nodeTypeAttr in listOf("CORNER", "SHARP", "LINEAR") -> false
                                    nodeTypeAttr in listOf("SMOOTH", "CURVE", "SYMMETRIC") -> true
                                    else -> parser.getAttributeValue(null, "smooth")?.toBooleanStrictOrNull() ?: hasNonZeroHandles
                                }
                                val resolvedMode = when {
                                    handleModeAttr in listOf("unlinked", "cusp") || nodeTypeAttr in listOf("UNLINKED", "CUSP") -> "unlinked"
                                    sm -> "smooth"
                                    else -> "corner"
                                }
                                curBezierNodes.add(
                                    BezierNode(
                                        id = "node_${curBezierNodes.size}",
                                        point = Vec2(x, y),
                                        controlIn = if (sm) Vec2(inX, inY) else Vec2(x, y),
                                        controlOut = if (sm) Vec2(outX, outY) else Vec2(x, y),
                                        isSmooth = sm,
                                        nodeType = if (resolvedMode == "unlinked") "UNLINKED" else if (sm) "SMOOTH" else "CORNER",
                                        handleMode = resolvedMode
                                    )
                                )
                            }
                            "threed", "extrusion3d", "extrusion" -> {
                                val en = parser.getAttributeValue(null, "enabled")?.toBooleanStrictOrNull() ?: true
                                val depth = parser.getAttributeValue(null, "depth")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "extrusionDepth")?.toFloatOrNull() ?: 30f
                                val rx = parser.getAttributeValue(null, "rotateX")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "rotationX")?.toFloatOrNull() ?: 0f
                                val ry = parser.getAttributeValue(null, "rotateY")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "rotationY")?.toFloatOrNull() ?: 0f
                                val rz = parser.getAttributeValue(null, "rotateZ")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "rotationZ")?.toFloatOrNull() ?: 0f
                                val ang = parser.getAttributeValue(null, "lightAngle")?.toFloatOrNull() ?: 135f
                                val col = parser.getAttributeValue(null, "color")
                                curLayer = curLayer?.copy(
                                    threeD = ThreeDExtrusionState(
                                        enabled = en, extrusionDepth = depth, rotateX = rx, rotateY = ry, rotateZ = rz,
                                        lightAngle = ang, useCustomExtrusionColor = !col.isNullOrBlank(),
                                        extrusionColorArgb = parseHexColor(col, 0xFF059669L)
                                    )
                                )
                            }
                            "perspective" -> {
                                val en = parser.getAttributeValue(null, "enabled")?.toBooleanStrictOrNull() ?: false
                                val mode = parseRepeatMode(parser.getAttributeValue(null, "repeatMode") ?: "clamp_off")
                                val rx = parser.getAttributeValue(null, "repeatX")?.toIntOrNull() ?: 1
                                val ry = parser.getAttributeValue(null, "repeatY")?.toIntOrNull() ?: 1
                                curLayer = curLayer?.let { l ->
                                    l.copy(
                                        transform = l.transform.copy(
                                            perspective = l.transform.perspective.copy(
                                                enabled = en || mode != PerspectiveRepeatMode.OFF,
                                                repeatMode = mode, repeatX = rx.coerceIn(1, 10), repeatY = ry.coerceIn(1, 10)
                                            )
                                        )
                                    )
                                }
                            }
                            "corner" -> {
                                val idx = parser.getAttributeValue(null, "index")?.toIntOrNull() ?: 0
                                val cx = parser.getAttributeValue(null, "x")?.toFloatOrNull() ?: 0f
                                val cy = parser.getAttributeValue(null, "y")?.toFloatOrNull() ?: 0f
                                curCorners[idx] = Vec2(cx, cy)
                            }
                            "dropshadow" -> {
                                curShadows.add(
                                    BorderShadowItem(
                                        id = "bs_${UUID.randomUUID().toString().take(5)}",
                                        name = "Drop Shadow FX #${curShadows.size + 1}",
                                        enabled = parser.getAttributeValue(null, "enabled")?.toBooleanStrictOrNull() ?: true,
                                        dropShadowEnabled = true, innerShadowEnabled = false, strokeEnabled = false,
                                        shadowDistancePx = parser.getAttributeValue(null, "distance")?.toFloatOrNull() ?: 16f,
                                        shadowRadius = parser.getAttributeValue(null, "blur")?.toFloatOrNull()
                                            ?: parser.getAttributeValue(null, "blurRadius")?.toFloatOrNull() ?: 16f,
                                        shadowAngleDegrees = parser.getAttributeValue(null, "angle")?.toFloatOrNull() ?: 120f,
                                        shadowSpread = parser.getAttributeValue(null, "spread")?.toFloatOrNull() ?: 0.1f,
                                        shadowEdgeHardness = parser.getAttributeValue(null, "hardness")?.toFloatOrNull() ?: 0.25f,
                                        shadowScaleZoom = parser.getAttributeValue(null, "scale")?.toFloatOrNull() ?: 1.0f,
                                        shadowOpacity = parser.getAttributeValue(null, "opacity")?.toFloatOrNull() ?: 0.65f,
                                        shadowColorArgb = parseHexColor(parser.getAttributeValue(null, "color"), 0xFF000000L),
                                        shadowUseGradient = parser.getAttributeValue(null, "useGradient")?.toBooleanStrictOrNull() ?: false,
                                        shadowEndColorArgb = parseHexColor(parser.getAttributeValue(null, "endColor"), 0xFF059669L),
                                        shadowGradientAngle = parser.getAttributeValue(null, "gradientAngle")?.toFloatOrNull() ?: 45f
                                    )
                                )
                            }
                            "innershadow" -> {
                                curShadows.add(
                                    BorderShadowItem(
                                        id = "bs_${UUID.randomUUID().toString().take(5)}",
                                        name = "Inner Shadow FX #${curShadows.size + 1}",
                                        enabled = parser.getAttributeValue(null, "enabled")?.toBooleanStrictOrNull() ?: true,
                                        dropShadowEnabled = false, innerShadowEnabled = true, strokeEnabled = false,
                                        innerDistancePx = parser.getAttributeValue(null, "distance")?.toFloatOrNull() ?: 6f,
                                        innerRadius = parser.getAttributeValue(null, "blur")?.toFloatOrNull()
                                            ?: parser.getAttributeValue(null, "blurRadius")?.toFloatOrNull() ?: 12f,
                                        innerAngleDegrees = parser.getAttributeValue(null, "angle")?.toFloatOrNull() ?: 135f,
                                        innerChoke = parser.getAttributeValue(null, "choke")?.toFloatOrNull() ?: 0.15f,
                                        innerOpacity = parser.getAttributeValue(null, "opacity")?.toFloatOrNull() ?: 0.65f,
                                        innerColorArgb = parseHexColor(parser.getAttributeValue(null, "color"), 0xFF000000L),
                                        innerUseGradient = parser.getAttributeValue(null, "useGradient")?.toBooleanStrictOrNull() ?: false,
                                        innerEndColorArgb = parseHexColor(parser.getAttributeValue(null, "endColor"), 0xFF00E5FFL),
                                        innerGradientAngle = parser.getAttributeValue(null, "gradientAngle")?.toFloatOrNull() ?: 45f
                                    )
                                )
                            }
                            "stroke", "border" -> {
                                curShadows.add(
                                    BorderShadowItem(
                                        id = "bs_${UUID.randomUUID().toString().take(5)}",
                                        name = "Border Stroke FX #${curShadows.size + 1}",
                                        enabled = parser.getAttributeValue(null, "enabled")?.toBooleanStrictOrNull() ?: true,
                                        dropShadowEnabled = false, innerShadowEnabled = false, strokeEnabled = true,
                                        borderType = parseBorderStrokeType(parser.getAttributeValue(null, "type") ?: "outer"),
                                        strokeWidth = parser.getAttributeValue(null, "width")?.toFloatOrNull() ?: 4f,
                                        borderCornerRadius = parser.getAttributeValue(null, "cornerRadius")?.toFloatOrNull() ?: 0f,
                                        strokeOpacity = parser.getAttributeValue(null, "opacity")?.toFloatOrNull() ?: 1f,
                                        strokeColorArgb = parseHexColor(parser.getAttributeValue(null, "color"), 0xFFFFFFFFL),
                                        strokeUseGradient = parser.getAttributeValue(null, "useGradient")?.toBooleanStrictOrNull() ?: false,
                                        strokeEndColorArgb = parseHexColor(parser.getAttributeValue(null, "endColor"), 0xFF00E5FFL),
                                        strokeGradientAngle = parser.getAttributeValue(null, "gradientAngle")?.toFloatOrNull() ?: 45f,
                                        dashLength = parser.getAttributeValue(null, "dashLength")?.toFloatOrNull() ?: 0f,
                                        dashGap = parser.getAttributeValue(null, "dashGap")?.toFloatOrNull() ?: 0f
                                    )
                                )
                            }
                            "shaderfx" -> {
                                val fxJson = JSONObject().apply {
                                    put("id", parser.getAttributeValue(null, "id") ?: parser.getAttributeValue(null, "typeId") ?: "ibis_bloom")
                                    put("title", parser.getAttributeValue(null, "title") ?: "Shader FX")
                                    put("category", parser.getAttributeValue(null, "category") ?: "")
                                    put("enabled", parser.getAttributeValue(null, "enabled")?.toBooleanStrictOrNull() ?: true)
                                    put("intensity", (parser.getAttributeValue(null, "intensity")?.toFloatOrNull() ?: 0.5f).toDouble())
                                    put("detail", (parser.getAttributeValue(null, "detail")?.toFloatOrNull() ?: 0.35f).toDouble())
                                    put("smoothness", (parser.getAttributeValue(null, "smoothness")?.toFloatOrNull() ?: 0.5f).toDouble())
                                    put("accentColor", parser.getAttributeValue(null, "accentColor") ?: "#00E676")
                                }
                                curFxStack.add(parseShaderFxInstance(fxJson))
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (insideTextTag) {
                            val txt = parser.text?.trim()
                            if (!txt.isNullOrEmpty()) {
                                curLayer = curLayer?.copy(textContent = txt)
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name.lowercase(Locale.US)) {
                            "text" -> insideTextTag = false
                            "fill", "fillstyle" -> {
                                if (curStops.size >= 2) {
                                    curLayer = curLayer?.let { l ->
                                        l.copy(fill = l.fill.copy(mode = FillMode.GRADIENT, stops = curStops.toList()))
                                    }
                                }
                            }
                            "layer" -> {
                                curLayer?.let { l ->
                                    val t = l.transform
                                    val lines = l.textContent.split("\n").size.coerceAtLeast(1)
                                    val defaultW = if (l.kind == LayerKind.TEXT) (curAbW * 0.86f) else 320f
                                    val defaultH = if (l.kind == LayerKind.TEXT) (l.fontSize * l.lineSpacing * lines * 1.45f).coerceAtLeast(90f) else 320f
                                    val finalW = curW ?: defaultW
                                    val finalH = if (l.kind == LayerKind.TEXT) {
                                        max(curH ?: defaultH, l.fontSize * lines * 1.25f)
                                    } else {
                                        curH ?: defaultH
                                    }
                                    val finalPosX = curCenterX?.let { it - finalW / 2f } ?: curPosX ?: ((curAbW - finalW) / 2f)
                                    val finalPosY = curCenterY?.let { it - finalH / 2f } ?: curPosY ?: ((curAbH - finalH) / 2f)
                                    val persp = resolvePerspective(t.perspective, curCorners, null, finalPosX, finalPosY, finalW, finalH)
                                    val finalBezierNodes = if (curBezierNodes.isNotEmpty()) {
                                        smoothBezierNodesIfNeeded(
                                            rawNodes = curBezierNodes.toList(),
                                            isClosed = l.isPathClosed,
                                            autoSmooth = curAutoSmoothBezier
                                        )
                                    } else {
                                        l.bezierNodes
                                    }
                                    curLayers.add(
                                        l.copy(
                                            transform = t.copy(posX = finalPosX, posY = finalPosY, width = finalW, height = finalH, perspective = persp),
                                            borderShadows = curShadows.toList(),
                                            fxStack = curFxStack.toList(),
                                            bezierNodes = finalBezierNodes
                                        )
                                    )
                                }
                                curLayer = null
                            }
                            "artboard", "canvas" -> {
                                artboards.add(
                                    ArtboardModel(
                                        id = curAbId, name = curAbName, widthPx = curAbW, heightPx = curAbH,
                                        offsetX = curAbOx, offsetY = curAbOy,
                                        backgroundColorArgb = curAbBg, layers = curLayers.toList()
                                    )
                                )
                                curLayers = mutableListOf()
                            }
                        }
                    }
                }
                event = parser.next()
            }

            if (artboards.isEmpty() && curLayers.isNotEmpty()) {
                artboards.add(
                    ArtboardModel(
                        id = curAbId,
                        name = curAbName,
                        widthPx = curAbW,
                        heightPx = curAbH,
                        offsetX = curAbOx,
                        offsetY = curAbOy,
                        backgroundColorArgb = curAbBg,
                        layers = curLayers.toList()
                    )
                )
            }

            if (artboards.isEmpty()) return null
            val firstAb = artboards.first()
            fallbackDoc.copy(
                title = docTitle,
                config = fallbackDoc.config.copy(widthPx = firstAb.widthPx, heightPx = firstAb.heightPx, customDpi = dpi),
                artboards = artboards,
                activeArtboardIndex = 0,
                selectedLayerId = firstAb.layers.lastOrNull()?.id
            )
        }.onFailure { it.printStackTrace() }.getOrNull()
    }

    /**
     * Parses an Alight Motion `<scene>` or `<project>` XML document into a [StudioDocument]
     * without any hardcoded mock layers. Returns `null` if no valid `<scene>` or layers are found.
     */
    fun parseAlightMotionXmlToDocument(xml: String, fallbackDoc: StudioDocument): StudioDocument? {
        return runCatching {
            val (dimsAndMeta, layers) = com.zenith.studio.data.repository.AssetImportCatalogAndParsers.parseAlightMotionXmlWithMeta(xml)
            if (layers.isEmpty()) return null
            val (width, height) = dimsAndMeta.first
            val (title, bgColorArgb) = dimsAndMeta.second
            val ab = ArtboardModel(
                id = "artboard_1",
                name = title.ifBlank { "ALIGHT SCENE" },
                widthPx = width.coerceIn(64, 8192),
                heightPx = height.coerceIn(64, 8192),
                backgroundColorArgb = bgColorArgb,
                layers = layers
            )
            fallbackDoc.copy(
                title = title.ifBlank { "Alight Motion Project" },
                config = fallbackDoc.config.copy(widthPx = ab.widthPx, heightPx = ab.heightPx),
                artboards = listOf(ab),
                activeArtboardIndex = 0,
                selectedLayerId = layers.lastOrNull()?.id
            )
        }.onFailure { it.printStackTrace() }.getOrNull()
    }

    fun parseZenithJson(jsonStr: String, fallbackDoc: StudioDocument): StudioDocument? =
        ZenithJsonProjectParser.parseZenithJson(jsonStr, fallbackDoc)
}
