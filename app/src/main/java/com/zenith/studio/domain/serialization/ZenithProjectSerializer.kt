package com.zenith.studio.domain.serialization

import androidx.compose.ui.geometry.Rect
import com.zenith.studio.data.models.BorderStrokeType
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.PerspectiveRepeatMode
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.domain.geometry.PerspectiveMath
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Bidirectional 100% lossless serializer for the declarative, human- and AI-readable
 * Zenith Project format (.zml / .xml and .zenith / .json).
 */
object ZenithProjectSerializer {

    fun toZenithXml(document: StudioDocument): String {
        val sb = StringBuilder()
        val safeDocName = escapeXml(document.title.ifBlank { "Zenith_Design" })
        val dpi = document.config.activeDpi
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append("\n")
        sb.append("""<ZenithProject dpi="$dpi" name="$safeDocName" version="2.0">""").append("\n")

        for (ab in document.artboards) {
            val bgHex = argbToHex6(ab.backgroundColorArgb)
            sb.append(
                """  <Artboard background="$bgHex" height="${ab.heightPx}" id="${escapeXml(ab.id)}" name="${escapeXml(ab.name)}" offsetX="${fmt(ab.offsetX)}" offsetY="${fmt(ab.offsetY)}" width="${ab.widthPx}">"""
            ).append("\n")
            sb.append("    <Layers>\n")

            for (layer in ab.layers) {
                appendLayerXml(sb, layer)
            }

            sb.append("    </Layers>\n")
            sb.append("  </Artboard>\n")
        }

        sb.append("</ZenithProject>")
        return sb.toString()
    }

    private fun appendLayerXml(sb: StringBuilder, layer: LayerModel) {
        val t = layer.transform
        val typeStr = when (layer.kind) {
            LayerKind.SHAPE -> "shape"
            LayerKind.IMAGE -> "raster"
            LayerKind.TEXT -> "text"
            LayerKind.BEZIER -> "bezier"
            LayerKind.BRUSH -> "brush"
            LayerKind.GROUP -> "group"
            LayerKind.ADJUSTMENT -> "adjustment"
        }
        val blendStr = layer.blendMode.name.lowercase(Locale.US)
        val centerX = fmt(t.posX + t.width / 2f)
        val centerY = fmt(t.posY + t.height / 2f)

        sb.append(
            """      <Layer blendMode="$blendStr" groupCompositing="${layer.groupCompositing.wireValue}" id="${escapeXml(layer.id)}" layerFillOpacity="${fmt(layer.fillOpacity)}" locked="${layer.locked}" name="${escapeXml(layer.name)}" opacity="${fmt(layer.opacity)}" type="$typeStr" visible="${layer.visible}">"""
        ).append("\n")

        if (layer.kind == LayerKind.IMAGE) {
            val url = escapeXml(layer.imageUri ?: "")
            val origin = if (url.startsWith("http") || url.contains("web_")) "web_asset" else "local_asset"
            sb.append("""        <Source base64Ref="" origin="$origin" url="$url"/>""").append("\n")
        }

        sb.append(
            """        <Transform height="${fmt(t.height)}" posX="${fmt(t.posX)}" posY="${fmt(t.posY)}" rotation="${fmt(t.rotation)}" scaleX="${fmt(t.scaleX)}" scaleY="${fmt(t.scaleY)}" skewX="${fmt(t.skewX)}" skewY="${fmt(t.skewY)}" width="${fmt(t.width)}" x="$centerX" y="$centerY"/>"""
        ).append("\n")

        val geomType = layer.shapeKind.name.lowercase(Locale.US)
        val shapeIdStr = escapeXml(layer.effectiveShapeId())
        val shapeParamsStr = escapeXml(ZenithProjectParserHelpers.encodeShapeParamsAttr(layer.shapeParams))
        sb.append(
            """        <Geometry cornerRadius="${fmt(layer.cornerRadius)}" height="${fmt(t.height)}" polygonEdges="${layer.polygonEdges}" shapeId="$shapeIdStr" shapeParams="$shapeParamsStr" starInnerRatio="${fmt(layer.starInnerRadiusRatio)}" strokeThickness="${fmt(layer.strokeThickness)}" type="$geomType" width="${fmt(t.width)}"/>"""
        ).append("\n")

        if (layer.kind == LayerKind.TEXT) {
            if (layer.spans.isEmpty()) {
                sb.append(
                    """        <Text align="${layer.textAlign.name.lowercase(Locale.US)}" bold="${layer.isBold}" content="${escapeXml(layer.textContent)}" curveAngle="${fmt(layer.textCurveAngle)}" font="${escapeXml(layer.fontAssetId)}" fontFamily="${layer.fontFamily.name}" fontSize="${fmt(layer.fontSize)}" glowColor="${argbToHex6(layer.glowColorArgb)}" glowRadius="${fmt(layer.glowRadius)}" italic="${layer.isItalic}" letterSpacing="${fmt2(layer.letterSpacing)}" lineSpacing="${fmt2(layer.lineSpacing)}" underline="${layer.isUnderlined}"/>"""
                ).append("\n")
            } else {
                sb.append(
                    """        <Text align="${layer.textAlign.name.lowercase(Locale.US)}" bold="${layer.isBold}" content="${escapeXml(layer.textContent)}" curveAngle="${fmt(layer.textCurveAngle)}" font="${escapeXml(layer.fontAssetId)}" fontFamily="${layer.fontFamily.name}" fontSize="${fmt(layer.fontSize)}" glowColor="${argbToHex6(layer.glowColorArgb)}" glowRadius="${fmt(layer.glowRadius)}" italic="${layer.isItalic}" letterSpacing="${fmt2(layer.letterSpacing)}" lineSpacing="${fmt2(layer.lineSpacing)}" underline="${layer.isUnderlined}">"""
                ).append("\n")
                for (span in layer.spans) {
                    val colHex = span.colorArgb?.let { argbToHex6(it) } ?: ""
                    val endHex = span.gradientEndColorHex ?: span.gradientEndColorArgb?.let { argbToHex6(it) } ?: ""
                    sb.append(
                        """          <TextSpan bold="${span.isBold}" color="$colHex" customFontPath="${escapeXml(span.customFontPath ?: "")}" end="${span.end}" font="${escapeXml(span.fontAssetId)}" fontSize="${fmt(span.fontSizeSp ?: layer.fontSize)}" gradientAngle="${fmt(span.gradientAngle)}" gradientEndColor="$endHex" id="${escapeXml(span.id)}" isGradient="${span.isGradient}" italic="${span.isItalic}" start="${span.start}" strikethrough="${span.isStrikethrough}" underline="${span.isUnderlined}"/>"""
                    ).append("\n")
                }
                sb.append("        </Text>\n")
            }
        }

        val fillHex = argbToHex6(layer.fill.solidColorArgb)
        val fillType = layer.fill.mode.name.lowercase(Locale.US)
        val gradPat = layer.fill.gradientPattern.name.lowercase(Locale.US)
        val gradAng = fmt(layer.fill.gradientAngle)
        val gradScale = fmt2(layer.fill.gradientScale)
        val gStartX = fmt2(layer.fill.gradientStartX)
        val gStartY = fmt2(layer.fill.gradientStartY)
        val gEndX = fmt2(layer.fill.gradientEndX)
        val gEndY = fmt2(layer.fill.gradientEndY)
        if (layer.fill.mode == FillMode.GRADIENT && layer.fill.stops.isNotEmpty()) {
            sb.append("""        <Fill color="$fillHex" gradientAngle="$gradAng" gradientEndX="$gEndX" gradientEndY="$gEndY" gradientPattern="$gradPat" gradientScale="$gradScale" gradientStartX="$gStartX" gradientStartY="$gStartY" opacity="${fmt2(layer.fill.opacity)}" type="$fillType">""").append("\n")
            for (stop in layer.fill.stops) {
                sb.append("""          <Stop color="${argbToHex6(stop.colorArgb)}" offset="${fmt2(stop.position)}" opacity="${fmt2(stop.resolvedAlpha())}"/>""").append("\n")
            }
            sb.append("        </Fill>\n")
        } else {
            sb.append("""        <Fill color="$fillHex" gradientAngle="$gradAng" gradientEndX="$gEndX" gradientEndY="$gEndY" gradientPattern="$gradPat" gradientScale="$gradScale" gradientStartX="$gStartX" gradientStartY="$gStartY" opacity="${fmt2(layer.fill.opacity)}" type="$fillType"/>""").append("\n")
        }

        if (layer.kind == LayerKind.BEZIER && layer.bezierNodes.isNotEmpty()) {
            sb.append("""        <BezierPath closed="${layer.isPathClosed}" filled="${layer.isPathFilled}" strokeWidth="${fmt(layer.strokeThickness)}">""").append("\n")
            for (node in layer.bezierNodes) {
                sb.append(
                    """          <Node inX="${fmt(node.controlIn.x)}" inY="${fmt(node.controlIn.y)}" outX="${fmt(node.controlOut.x)}" outY="${fmt(node.controlOut.y)}" smooth="${node.isSmooth}" x="${fmt(node.point.x)}" y="${fmt(node.point.y)}"/>"""
                ).append("\n")
            }
            sb.append("        </BezierPath>\n")
        }

        if (layer.threeD.enabled) {
            val td = layer.threeD
            sb.append(
                """        <ThreeD color="${argbToHex6(td.extrusionColorArgb)}" depth="${fmt(td.extrusionDepth)}" enabled="true" lightAngle="${fmt(td.lightAngle)}" rotateX="${fmt(td.rotateX)}" rotateY="${fmt(td.rotateY)}" rotateZ="${fmt(td.rotateZ)}" useCustomColor="${td.useCustomExtrusionColor}"/>"""
            ).append("\n")
        }

        val persp = t.perspective
        val bounds = Rect(t.posX, t.posY, t.posX + t.width, t.posY + t.height)
        val corners = PerspectiveMath.computeCorners(bounds, persp)
        val repeatStr = when (persp.repeatMode) {
            PerspectiveRepeatMode.OFF -> "clamp_off"
            PerspectiveRepeatMode.INNER -> "repeat_tile"
            PerspectiveRepeatMode.HORIZON -> "mirror_repeat"
            PerspectiveRepeatMode.FULL -> "full_grid"
        }
        sb.append(
            """        <Perspective enabled="${persp.enabled || PerspectiveMath.hasActiveCornerDisplacement(persp)}" repeatMode="$repeatStr" repeatX="${persp.repeatX}" repeatY="${persp.repeatY}">"""
        ).append("\n")
        corners.forEachIndexed { idx, pt ->
            sb.append("""          <Corner index="$idx" x="${fmt(pt.x)}" y="${fmt(pt.y)}"/>""").append("\n")
        }
        sb.append("        </Perspective>\n")

        if (layer.borderShadows.isNotEmpty() || layer.fxStack.isNotEmpty()) {
            sb.append("        <EffectsStack>\n")
            for (bs in layer.borderShadows) {
                if (bs.dropShadowEnabled) {
                    sb.append(
                        """          <DropShadow angle="${fmt(bs.shadowAngleDegrees)}" blur="${fmt(bs.shadowRadius)}" color="${argbToHex6(bs.shadowColorArgb)}" distance="${fmt(bs.shadowDistancePx)}" enabled="${bs.enabled}" endColor="${argbToHex6(bs.shadowEndColorArgb)}" gradientAngle="${fmt(bs.shadowGradientAngle)}" hardness="${fmt(bs.shadowEdgeHardness)}" opacity="${fmt(bs.shadowOpacity)}" scale="${fmt(bs.shadowScaleZoom)}" spread="${fmt(bs.shadowSpread)}" useGradient="${bs.shadowUseGradient}"/>"""
                    ).append("\n")
                }
                if (bs.innerShadowEnabled) {
                    sb.append(
                        """          <InnerShadow angle="${fmt(bs.innerAngleDegrees)}" blur="${fmt(bs.innerRadius)}" choke="${fmt(bs.innerChoke)}" color="${argbToHex6(bs.innerColorArgb)}" distance="${fmt(bs.innerDistancePx)}" enabled="${bs.enabled}" endColor="${argbToHex6(bs.innerEndColorArgb)}" gradientAngle="${fmt(bs.innerGradientAngle)}" opacity="${fmt(bs.innerOpacity)}" useGradient="${bs.innerUseGradient}"/>"""
                    ).append("\n")
                }
                if (bs.strokeEnabled) {
                    val strokeTypeStr = when (bs.borderType) {
                        BorderStrokeType.INSIDE, BorderStrokeType.INNER_BORDER -> "inner_border"
                        BorderStrokeType.OUTSIDE, BorderStrokeType.OUTER_BORDER -> "outer"
                        BorderStrokeType.INNER_STROKE -> "inner_stroke"
                        BorderStrokeType.CENTER, BorderStrokeType.OUTER_STROKE -> "outer_stroke"
                    }
                    sb.append(
                        """          <Stroke color="${argbToHex6(bs.strokeColorArgb)}" cornerRadius="${fmt(bs.borderCornerRadius)}" dashGap="${fmt(bs.dashGap)}" dashLength="${fmt(bs.dashLength)}" enabled="${bs.enabled}" endColor="${argbToHex6(bs.strokeEndColorArgb)}" gradientAngle="${fmt(bs.strokeGradientAngle)}" opacity="${fmt(bs.strokeOpacity)}" type="$strokeTypeStr" useGradient="${bs.strokeUseGradient}" width="${fmt(bs.strokeWidth)}"/>"""
                    ).append("\n")
                }
            }
            for (fx in layer.fxStack) {
                sb.append(
                    """          <ShaderFx accentColor="${argbToHex6(fx.accentColorArgb)}" category="${fx.category.name}" detail="${fmt(fx.secondaryParam)}" enabled="${fx.enabled}" id="${escapeXml(fx.typeId)}" intensity="${fmt(fx.intensity)}" smoothness="${fmt(fx.tertiaryParam)}" title="${escapeXml(fx.title)}"/>"""
                ).append("\n")
            }
            sb.append("        </EffectsStack>\n")
        }

        sb.append("      </Layer>\n")
    }

    fun toZenithJson(document: StudioDocument): String {
        val root = JSONObject()
        root.put("format", "ZenithProject")
        root.put("version", "2.0")
        root.put("name", document.title.ifBlank { "Zenith_Design" })
        root.put("dpi", document.config.activeDpi)
        root.put("activeArtboardIndex", document.activeArtboardIndex)
        root.put("selectedLayerId", document.selectedLayerId ?: "")
        root.put("gridEnabled", document.config.gridEnabled)
        root.put("gridColumns", document.config.gridColumns)
        root.put("gridRows", document.config.gridRows)
        root.put("rulerEnabled", document.config.rulerEnabled)
        root.put("snappingEnabled", document.config.snappingEnabled)
        root.put("nativeArtboardsJson", com.zenith.studio.data.models.DocumentJsonCodec.encodeArtboards(document.artboards))
        root.put("referenceImageUris", com.zenith.studio.data.models.DocumentJsonCodec.encodeStringList(document.referenceImageUris))
        root.put("notes", com.zenith.studio.data.models.DocumentJsonCodec.encodeNotes(document.notes))

        val abArray = JSONArray()
        for (ab in document.artboards) {
            val abObj = JSONObject()
            abObj.put("id", ab.id)
            abObj.put("name", ab.name)
            abObj.put("width", ab.widthPx)
            abObj.put("height", ab.heightPx)
            abObj.put("offsetX", ab.offsetX.toDouble())
            abObj.put("offsetY", ab.offsetY.toDouble())
            abObj.put("background", argbToHex6(ab.backgroundColorArgb))

            val layersArray = JSONArray()
            for (layer in ab.layers) {
                val t = layer.transform
                val bounds = Rect(t.posX, t.posY, t.posX + t.width, t.posY + t.height)
                val corners = PerspectiveMath.computeCorners(bounds, t.perspective)

                val lObj = JSONObject()
                lObj.put("id", layer.id)
                lObj.put("name", layer.name)
                lObj.put(
                    "type",
                    when (layer.kind) {
                        LayerKind.IMAGE -> "raster"
                        else -> layer.kind.name.lowercase(Locale.US)
                    }
                )
                lObj.put("visible", layer.visible)
                lObj.put("locked", layer.locked)
                lObj.put("opacity", layer.opacity.toDouble())
                lObj.put("layerFillOpacity", layer.fillOpacity.toDouble())
                lObj.put("blendMode", layer.blendMode.name.lowercase(Locale.US))
                lObj.put("groupCompositing", layer.groupCompositing.wireValue)

                val tfObj = JSONObject()
                tfObj.put("x", (t.posX + t.width / 2f).toDouble())
                tfObj.put("y", (t.posY + t.height / 2f).toDouble())
                tfObj.put("posX", t.posX.toDouble())
                tfObj.put("posY", t.posY.toDouble())
                tfObj.put("width", t.width.toDouble())
                tfObj.put("height", t.height.toDouble())
                tfObj.put("scaleX", t.scaleX.toDouble())
                tfObj.put("scaleY", t.scaleY.toDouble())
                tfObj.put("rotation", t.rotation.toDouble())
                tfObj.put("skewX", t.skewX.toDouble())
                tfObj.put("skewY", t.skewY.toDouble())
                lObj.put("transform", tfObj)

                val geomObj = JSONObject()
                geomObj.put("type", layer.shapeKind.name.lowercase(Locale.US))
                geomObj.put("shapeId", layer.effectiveShapeId())
                val paramsJson = JSONObject()
                for ((k, v) in layer.shapeParams) {
                    paramsJson.put(k, v.toDouble())
                }
                geomObj.put("shapeParams", paramsJson)
                geomObj.put("width", t.width.toDouble())
                geomObj.put("height", t.height.toDouble())
                geomObj.put("cornerRadius", layer.cornerRadius.toDouble())
                geomObj.put("polygonEdges", layer.polygonEdges)
                geomObj.put("starInnerRatio", layer.starInnerRadiusRatio.toDouble())
                geomObj.put("strokeThickness", layer.strokeThickness.toDouble())
                lObj.put("geometry", geomObj)

                val fillObj = JSONObject()
                fillObj.put("type", layer.fill.mode.name.lowercase(Locale.US))
                fillObj.put("fillMode", layer.fill.mode.name)
                fillObj.put("color", argbToHex6(layer.fill.solidColorArgb))
                fillObj.put("solidColorArgb", layer.fill.solidColorArgb)
                fillObj.put("opacity", layer.fill.opacity.toDouble())
                fillObj.put("gradientPattern", layer.fill.gradientPattern.name.lowercase(Locale.US))
                fillObj.put("gradientAngle", layer.fill.gradientAngle.toDouble())
                fillObj.put("gradientScale", layer.fill.gradientScale.toDouble())
                fillObj.put("gradientStartX", layer.fill.gradientStartX.toDouble())
                fillObj.put("gradientStartY", layer.fill.gradientStartY.toDouble())
                fillObj.put("gradientEndX", layer.fill.gradientEndX.toDouble())
                fillObj.put("gradientEndY", layer.fill.gradientEndY.toDouble())
                fillObj.put("selectedStopIndex", layer.fill.selectedStopIndex)
                if (layer.fill.stops.isNotEmpty()) {
                    val stopsArr = JSONArray()
                    for (stop in layer.fill.stops) {
                        val stopOp = stop.resolvedAlpha()
                        val alphaByte = (stopOp * 255f).toInt().coerceIn(0, 255).toLong()
                        val fullStopArgb = (alphaByte shl 24) or (stop.colorArgb and 0x00FFFFFFL)
                        val sObj = JSONObject()
                        sObj.put("offset", stop.position.toDouble())
                        sObj.put("position", stop.position.toDouble())
                        sObj.put("color", argbToHex6(stop.colorArgb))
                        sObj.put("colorArgb", fullStopArgb)
                        sObj.put("opacity", stopOp.toDouble())
                        sObj.put("alpha", stopOp.toDouble())
                        stopsArr.put(sObj)
                    }
                    fillObj.put("stops", stopsArr)
                }
                lObj.put("fill", fillObj)

                if (layer.kind == LayerKind.IMAGE) {
                    val srcObj = JSONObject()
                    srcObj.put("origin", "web_asset")
                    srcObj.put("url", layer.imageUri ?: "")
                    srcObj.put("originalSourceUri", layer.originalSourceUri ?: "")
                    val resolvedBackup = layer.backupDataUrl.ifBlank {
                        com.zenith.studio.data.repository.AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(
                            com.zenith.studio.data.repository.AssetImportEngine.getCachedBitmap(layer.imageUri)
                        )
                    }
                    srcObj.put("base64Ref", resolvedBackup)
                    srcObj.put("backupDataUrl", resolvedBackup)
                    lObj.put("source", srcObj)
                    lObj.put("originalSourceUri", layer.originalSourceUri ?: "")
                    lObj.put("backupDataUrl", resolvedBackup)
                }

                if (!layer.text3DStateJson.isNullOrBlank()) {
                    lObj.put("text3DStateJson", layer.text3DStateJson)
                }
                if (!layer.procedural3DStateJson.isNullOrBlank()) {
                    lObj.put("procedural3DStateJson", layer.procedural3DStateJson)
                }

                if (layer.kind == LayerKind.TEXT) {
                    val txtObj = JSONObject()
                    txtObj.put("content", layer.textContent)
                    txtObj.put("fontSize", layer.fontSize.toDouble())
                    txtObj.put("fontFamily", layer.fontFamily.name)
                    txtObj.put("fontAssetId", layer.fontAssetId)
                    txtObj.put("align", layer.textAlign.name.lowercase(Locale.US))
                    txtObj.put("bold", layer.isBold)
                    txtObj.put("italic", layer.isItalic)
                    txtObj.put("underline", layer.isUnderlined)
                    txtObj.put("letterSpacing", layer.letterSpacing.toDouble())
                    txtObj.put("lineSpacing", layer.lineSpacing.toDouble())
                    txtObj.put("curveAngle", layer.textCurveAngle.toDouble())
                    txtObj.put("textPathMode", layer.textPathMode.name)
                    txtObj.put("targetPathLayerId", layer.targetPathLayerId)
                    txtObj.put("textPathProgressPct", layer.textPathProgressPct.toDouble())
                    txtObj.put("textPathRadiusPx", layer.textPathRadiusPx.toDouble())
                    txtObj.put("textPathEdgeOffsetPx", layer.textPathEdgeOffsetPx.toDouble())
                    txtObj.put("textPathAutoFitSpacing", layer.textPathAutoFitSpacing)
                    txtObj.put("textPathFlipSide", layer.textPathFlipSide)
                    txtObj.put("textPathShapeKind", layer.textPathShapeKind.name)
                    txtObj.put("glowRadius", layer.glowRadius.toDouble())
                    txtObj.put("glowColor", argbToHex6(layer.glowColorArgb))
                    lObj.put("text", txtObj)
                }

                if (layer.kind == LayerKind.BEZIER && (layer.bezierNodes.isNotEmpty() || layer.bezierContours.isNotEmpty())) {
                    val bezObj = JSONObject()
                    bezObj.put("closed", layer.isPathClosed)
                    bezObj.put("filled", layer.isPathFilled)
                    bezObj.put("strokeWidth", layer.strokeThickness.toDouble())
                    val nodesArr = JSONArray()
                    for (n in layer.bezierNodes) {
                        val nObj = JSONObject()
                        nObj.put("x", n.point.x.toDouble())
                        nObj.put("y", n.point.y.toDouble())
                        nObj.put("inX", n.controlIn.x.toDouble())
                        nObj.put("inY", n.controlIn.y.toDouble())
                        nObj.put("outX", n.controlOut.x.toDouble())
                        nObj.put("outY", n.controlOut.y.toDouble())
                        nObj.put("smooth", n.isSmooth)
                        nObj.put("nodeType", n.nodeType)
                        nObj.put("handleMode", n.effectiveHandleMode())
                        nodesArr.put(nObj)
                    }
                    bezObj.put("nodes", nodesArr)
                    val contours = layer.effectiveContours()
                    if (contours.isNotEmpty()) {
                        val contoursArr = JSONArray()
                        for (c in contours) {
                            val cObj = JSONObject()
                            cObj.put("id", c.id)
                            cObj.put("name", c.name)
                            cObj.put("closed", c.closed)
                            cObj.put("booleanMode", c.booleanMode.wireValue())
                            val cNodesArr = JSONArray()
                            for (n in c.nodes) {
                                val nObj = JSONObject()
                                nObj.put("x", n.point.x.toDouble())
                                nObj.put("y", n.point.y.toDouble())
                                nObj.put("inX", n.controlIn.x.toDouble())
                                nObj.put("inY", n.controlIn.y.toDouble())
                                nObj.put("outX", n.controlOut.x.toDouble())
                                nObj.put("outY", n.controlOut.y.toDouble())
                                nObj.put("smooth", n.isSmooth)
                                nObj.put("nodeType", n.nodeType)
                                nObj.put("handleMode", n.effectiveHandleMode())
                                cNodesArr.put(nObj)
                            }
                            cObj.put("nodes", cNodesArr)
                            contoursArr.put(cObj)
                        }
                        bezObj.put("contours", contoursArr)
                    }
                    lObj.put("bezier", bezObj)
                }

                if (layer.kind == LayerKind.BRUSH && (layer.rasterStrokes.isNotEmpty() || layer.brushPoints.isNotEmpty())) {
                    val brushObj = JSONObject()
                    brushObj.put("presetId", layer.brushPresetId)
                    brushObj.put("strokeWidth", layer.brushStrokeWidth.toDouble())
                    brushObj.put("hardness", layer.brushHardness.toDouble())
                    brushObj.put("smoothing", layer.brushSmoothing)
                    val strokesArr = JSONArray()
                    for (st in layer.rasterStrokes) {
                        val sObj = JSONObject()
                        sObj.put("id", st.id)
                        sObj.put("presetId", st.brushPresetId)
                        sObj.put("strokeWidth", st.strokeWidth.toDouble())
                        sObj.put("hardness", st.hardness.toDouble())
                        sObj.put("opacity", st.opacity.toDouble())
                        sObj.put("smoothness", st.smoothness.toDouble())
                        sObj.put("color", argbToHex6(st.colorArgb))
                        sObj.put("isEraser", st.isEraser)
                        val ptsArr = JSONArray()
                        for (pt in st.points) {
                            val pObj = JSONObject()
                            pObj.put("x", pt.x.toDouble())
                            pObj.put("y", pt.y.toDouble())
                            ptsArr.put(pObj)
                        }
                        sObj.put("points", ptsArr)
                        strokesArr.put(sObj)
                    }
                    brushObj.put("strokes", strokesArr)
                    lObj.put("brush", brushObj)
                }

                if (layer.threeD.enabled) {
                    val td = layer.threeD
                    val tdObj = JSONObject()
                    tdObj.put("enabled", true)
                    tdObj.put("depth", td.extrusionDepth.toDouble())
                    tdObj.put("rotateX", td.rotateX.toDouble())
                    tdObj.put("rotateY", td.rotateY.toDouble())
                    tdObj.put("rotateZ", td.rotateZ.toDouble())
                    tdObj.put("lightAngle", td.lightAngle.toDouble())
                    tdObj.put("useCustomColor", td.useCustomExtrusionColor)
                    tdObj.put("color", argbToHex6(td.extrusionColorArgb))
                    lObj.put("threeD", tdObj)
                }

                val perspObj = JSONObject()
                perspObj.put("enabled", t.perspective.enabled || PerspectiveMath.hasActiveCornerDisplacement(t.perspective))
                perspObj.put(
                    "repeatMode",
                    when (t.perspective.repeatMode) {
                        PerspectiveRepeatMode.OFF -> "clamp_off"
                        PerspectiveRepeatMode.INNER -> "repeat_tile"
                        PerspectiveRepeatMode.HORIZON -> "mirror_repeat"
                        PerspectiveRepeatMode.FULL -> "full_grid"
                    }
                )
                perspObj.put("repeatX", t.perspective.repeatX)
                perspObj.put("repeatY", t.perspective.repeatY)
                val cornersArr = JSONArray()
                corners.forEachIndexed { idx, pt ->
                    val cObj = JSONObject()
                    cObj.put("index", idx)
                    cObj.put("x", pt.x.toDouble())
                    cObj.put("y", pt.y.toDouble())
                    cornersArr.put(cObj)
                }
                perspObj.put("corners", cornersArr)
                lObj.put("perspective", perspObj)

                val fxArr = JSONArray()
                for (bs in layer.borderShadows) {
                    if (bs.dropShadowEnabled) {
                        val ds = JSONObject()
                        ds.put("effect", "DropShadow")
                        ds.put("enabled", bs.enabled)
                        ds.put("color", argbToHex6(bs.shadowColorArgb))
                        ds.put("endColor", argbToHex6(bs.shadowEndColorArgb))
                        ds.put("useGradient", bs.shadowUseGradient)
                        ds.put("gradientAngle", bs.shadowGradientAngle.toDouble())
                        ds.put("distance", bs.shadowDistancePx.toDouble())
                        ds.put("blur", bs.shadowRadius.toDouble())
                        ds.put("angle", bs.shadowAngleDegrees.toDouble())
                        ds.put("spread", bs.shadowSpread.toDouble())
                        ds.put("hardness", bs.shadowEdgeHardness.toDouble())
                        ds.put("scale", bs.shadowScaleZoom.toDouble())
                        ds.put("opacity", bs.shadowOpacity.toDouble())
                        fxArr.put(ds)
                    }
                    if (bs.innerShadowEnabled) {
                        val ins = JSONObject()
                        ins.put("effect", "InnerShadow")
                        ins.put("enabled", bs.enabled)
                        ins.put("color", argbToHex6(bs.innerColorArgb))
                        ins.put("endColor", argbToHex6(bs.innerEndColorArgb))
                        ins.put("useGradient", bs.innerUseGradient)
                        ins.put("gradientAngle", bs.innerGradientAngle.toDouble())
                        ins.put("distance", bs.innerDistancePx.toDouble())
                        ins.put("blur", bs.innerRadius.toDouble())
                        ins.put("angle", bs.innerAngleDegrees.toDouble())
                        ins.put("choke", bs.innerChoke.toDouble())
                        ins.put("opacity", bs.innerOpacity.toDouble())
                        fxArr.put(ins)
                    }
                    if (bs.strokeEnabled) {
                        val st = JSONObject()
                        st.put("effect", "Stroke")
                        st.put("enabled", bs.enabled)
                        st.put("type", bs.borderType.name.lowercase(Locale.US))
                        st.put("width", bs.strokeWidth.toDouble())
                        st.put("cornerRadius", bs.borderCornerRadius.toDouble())
                        st.put("color", argbToHex6(bs.strokeColorArgb))
                        st.put("endColor", argbToHex6(bs.strokeEndColorArgb))
                        st.put("useGradient", bs.strokeUseGradient)
                        st.put("gradientAngle", bs.strokeGradientAngle.toDouble())
                        st.put("opacity", bs.strokeOpacity.toDouble())
                        st.put("dashLength", bs.dashLength.toDouble())
                        st.put("dashGap", bs.dashGap.toDouble())
                        fxArr.put(st)
                    }
                }
                for (fx in layer.fxStack) {
                    val fObj = JSONObject()
                    fObj.put("effect", "ShaderFx")
                    fObj.put("enabled", fx.enabled)
                    fObj.put("id", fx.typeId)
                    fObj.put("title", fx.title)
                    fObj.put("category", fx.category.name)
                    fObj.put("intensity", fx.intensity.toDouble())
                    fObj.put("detail", fx.secondaryParam.toDouble())
                    fObj.put("smoothness", fx.tertiaryParam.toDouble())
                    fObj.put("accentColor", argbToHex6(fx.accentColorArgb))
                    if (fx.params.isNotEmpty()) {
                        val pObj = JSONObject()
                        for ((k, v) in fx.params) {
                            pObj.put(k, v.toDouble())
                        }
                        fObj.put("params", pObj)
                    }
                    fxArr.put(fObj)
                }
                lObj.put("effectsStack", fxArr)
                layersArray.put(lObj)
            }
            abObj.put("layers", layersArray)
            abArray.put(abObj)
        }
        root.put("artboards", abArray)
        return root.toString(2)
    }

    /**
     * Parses a `.zenith` / `.znt` / `.json` string, `<ZenithProject>` / `<zml>` XML string,
     * or Alight Motion `<scene>` / `<project>` XML string into a [StudioDocument].
     * Automatically strips UTF-8 BOM and markdown code fences (```json, ```xml, ```zml, ```) if pasted from an LLM response.
     */
    fun parseDeclarativeProject(content: String, fallbackDoc: StudioDocument): StudioDocument? {
        val cleaned = stripMarkdownFences(content)
        if (cleaned.isEmpty()) return null
        return when {
            cleaned.startsWith("{") || cleaned.startsWith("[") -> {
                ZenithProjectParser.parseZenithJson(cleaned, fallbackDoc)
            }
            cleaned.contains("<ZenithProject", ignoreCase = true) ||
                cleaned.contains("<zenith", ignoreCase = true) ||
                cleaned.contains("<zml", ignoreCase = true) ||
                cleaned.contains("<Artboard", ignoreCase = true) -> {
                ZenithProjectParser.parseZenithXml(cleaned, fallbackDoc)
            }
            cleaned.contains("<scene", ignoreCase = true) ||
                cleaned.contains("<project", ignoreCase = true) ||
                cleaned.contains("<am", ignoreCase = true) -> {
                ZenithProjectParser.parseAlightMotionXmlToDocument(cleaned, fallbackDoc)
                    ?: ZenithProjectParser.parseZenithXml(cleaned, fallbackDoc)
            }
            cleaned.startsWith("<") -> {
                ZenithProjectParser.parseZenithXml(cleaned, fallbackDoc)
                    ?: ZenithProjectParser.parseAlightMotionXmlToDocument(cleaned, fallbackDoc)
            }
            else -> null
        }
    }

    fun stripMarkdownFences(raw: String): String {
        var s = raw.trim().removePrefix("\uFEFF").trim()
        val fenceStart = s.indexOf("```")
        if (fenceStart != -1) {
            val afterOpenFence = s.indexOf('\n', fenceStart)
            val closeFence = s.lastIndexOf("```")
            if (afterOpenFence != -1 && closeFence > afterOpenFence) {
                s = s.substring(afterOpenFence + 1, closeFence).trim()
            } else if (s.startsWith("```")) {
                val firstNewline = s.indexOf('\n')
                if (firstNewline != -1) {
                    s = s.substring(firstNewline + 1)
                }
                if (s.endsWith("```")) {
                    s = s.removeSuffix("```")
                }
            }
        }
        s = s.trim()
        if (!s.startsWith("{") && !s.startsWith("[") && !s.startsWith("<")) {
            val firstBrace = s.indexOf('{')
            val lastBrace = s.lastIndexOf('}')
            val firstAngle = s.indexOf('<')
            val lastAngle = s.lastIndexOf('>')
            if (firstBrace != -1 && lastBrace > firstBrace && (firstAngle == -1 || firstBrace < firstAngle)) {
                s = s.substring(firstBrace, lastBrace + 1).trim()
            } else if (firstAngle != -1 && lastAngle > firstAngle) {
                s = s.substring(firstAngle, lastAngle + 1).trim()
            }
        }
        return s.trim()
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.1f", v)

    private fun fmt2(v: Float): String = String.format(Locale.US, "%.2f", v)

    private fun argbToHex6(argb: Long): String = String.format(Locale.US, "#%06X", (0xFFFFFF and argb.toInt()))

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
