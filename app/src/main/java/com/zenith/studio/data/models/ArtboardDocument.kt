package com.zenith.studio.data.models

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class ArtboardModel(
    val id: String = "artboard_1",
    val name: String = "ARTBOARD 1",
    val widthPx: Int = 1080,
    val heightPx: Int = 1350,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val spacingMarginPx: Int = 100,
    val placementDirection: ArtboardPlacementDirection = ArtboardPlacementDirection.RIGHT,
    val backgroundColorArgb: Long = 0xFFFFFFFF,
    val perspective: PerspectiveState = PerspectiveState(target = WarpTarget.CANVAS),
    val mesh: MeshState = MeshState(target = WarpTarget.CANVAS),
    val rulers: List<StudioRuler> = emptyList(),
    val layers: List<LayerModel> = emptyList()
)

@Immutable
data class StudioNoteItem(
    val id: String = "note_1",
    val title: String = "Note 1",
    val content: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
data class StudioDocument(
    val projectId: Long = 0L,
    val title: String = "Design 1080x1350",
    val config: CanvasConfig = CanvasConfig(),
    val artboards: List<ArtboardModel> = listOf(
        ArtboardModel(
            id = "artboard_1",
            name = "ARTBOARD 1",
            widthPx = 1080,
            heightPx = 1350,
            layers = emptyList()
        )
    ),
    val activeArtboardIndex: Int = 0,
    val selectedLayerId: String? = null,
    val multiSelectedLayerIds: Set<String> = emptySet(),
    val isMultiSelectMode: Boolean = false,
    val referenceImageUris: List<String> = emptyList(),
    val notes: List<StudioNoteItem> = emptyList()
) {
    val activeArtboard: ArtboardModel
        get() = artboards.getOrElse(activeArtboardIndex) { artboards.first() }

    val activeLayer: LayerModel?
        get() = if (selectedLayerId.isNullOrBlank()) {
            null
        } else {
            activeArtboard.layers.firstOrNull { it.id == selectedLayerId }
        }
}

object DocumentJsonCodec {
    fun encodeLayers(
        layers: List<LayerModel>,
        includeInlineBackupDataUrls: Boolean = true
    ): String {
        val arr = JSONArray()
        for (layer in layers) {
            val obj = JSONObject()
            obj.put("id", layer.id)
            obj.put("name", layer.name)
            obj.put("kind", layer.kind.name)
            obj.put("parentGroupId", layer.parentGroupId ?: "")
            obj.put("isGroupExpanded", layer.isGroupExpanded)
            obj.put("visible", layer.visible)
            obj.put("locked", layer.locked)
            obj.put("alphaLock", layer.alphaLock)
            obj.put("clipMask", layer.clipMask || layer.maskMode == LayerMaskMode.CLIP_INTERSECT)
            obj.put("maskMode", layer.maskMode.name)
            obj.put("selectiveMask", JSONObject().apply {
                put("clipTop", layer.selectiveMask.clipTop)
                put("clipRight", layer.selectiveMask.clipRight)
                put("clipBottom", layer.selectiveMask.clipBottom)
                put("clipLeft", layer.selectiveMask.clipLeft)
                put("featherPx", layer.selectiveMask.defaultFeatherPx.toDouble())
                put("edgeOffsetPx", layer.selectiveMask.edgeOffsetPx.toDouble())
                put("targetMaskLayerId", layer.selectiveMask.targetMaskLayerId)
            })
            obj.put("opacity", layer.opacity.toDouble())
            obj.put("layerFillOpacity", layer.fillOpacity.toDouble())
            obj.put("blendMode", layer.blendMode.name)
            obj.put("groupCompositing", layer.groupCompositing.wireValue)
            obj.put("posX", layer.transform.posX.toDouble())
            obj.put("posY", layer.transform.posY.toDouble())
            obj.put("width", layer.transform.width.toDouble())
            obj.put("height", layer.transform.height.toDouble())
            obj.put("textWidth", layer.transform.width.toDouble())
            obj.put("textHeight", layer.transform.height.toDouble())
            obj.put("rotation", layer.transform.rotation.toDouble())
            obj.put("scaleX", layer.transform.scaleX.toDouble())
            obj.put("scaleY", layer.transform.scaleY.toDouble())
            obj.put("skewX", layer.transform.skewX.toDouble())
            obj.put("skewY", layer.transform.skewY.toDouble())
            obj.put("perspX", layer.transform.perspX.toDouble())
            obj.put("perspY", layer.transform.perspY.toDouble())
            obj.put("perspectiveJson", encodePerspectiveState(layer.transform.perspective))
            obj.put("meshJson", encodeMeshState(layer.transform.mesh))
            obj.put("fillMode", layer.fill.mode.name)
            obj.put("solidColorArgb", layer.fill.solidColorArgb)
            obj.put("fillOpacity", layer.fill.opacity.toDouble())
            obj.put("gradientPattern", layer.fill.gradientPattern.name)
            obj.put("gradientInterpolationSpace", layer.fill.gradientInterpolationSpace.name)
            obj.put("gradientAngle", layer.fill.gradientAngle.toDouble())
            obj.put("gradientScale", layer.fill.gradientScale.toDouble())
            obj.put("gradientStartX", layer.fill.gradientStartX.toDouble())
            obj.put("gradientStartY", layer.fill.gradientStartY.toDouble())
            obj.put("gradientEndX", layer.fill.gradientEndX.toDouble())
            obj.put("gradientEndY", layer.fill.gradientEndY.toDouble())
            obj.put("selectedStopIndex", layer.fill.selectedStopIndex)
            val stopsArr = JSONArray()
            for (st in layer.fill.stops) {
                val stObj = JSONObject()
                stObj.put("position", st.position.toDouble())
                stObj.put("colorArgb", st.colorArgb)
                stObj.put("opacity", st.resolvedAlpha().toDouble())
                stopsArr.put(stObj)
            }
            obj.put("gradientStops", stopsArr)
            obj.put("textContent", layer.textContent)
            obj.put("fontSize", layer.fontSize.toDouble())
            obj.put("fontStep", layer.fontStep)
            obj.put("fontFamily", layer.fontFamily.name)
            obj.put("fontAssetId", layer.fontAssetId)
            obj.put("customFontPath", layer.customFontPath ?: "")
            obj.put("textAlign", layer.textAlign.name)
            obj.put("isBold", layer.isBold)
            obj.put("isItalic", layer.isItalic)
            obj.put("isUnderlined", layer.isUnderlined)
            obj.put("letterSpacing", layer.letterSpacing.toDouble())
            obj.put("lineSpacing", layer.lineSpacing.toDouble())
            obj.put("textCurveAngle", layer.textCurveAngle.toDouble())
            obj.put("textPathMode", layer.textPathMode.name)
            obj.put("targetPathLayerId", layer.targetPathLayerId)
            obj.put("textPathProgressPct", layer.textPathProgressPct.toDouble())
            obj.put("textPathRadiusPx", layer.textPathRadiusPx.toDouble())
            obj.put("textPathEdgeOffsetPx", layer.textPathEdgeOffsetPx.toDouble())
            obj.put("textPathAutoFitSpacing", layer.textPathAutoFitSpacing)
            obj.put("textPathFlipSide", layer.textPathFlipSide)
            obj.put("textPathShapeKind", layer.textPathShapeKind.name)
            obj.put("glowRadius", layer.glowRadius.toDouble())
            obj.put("glowColorArgb", layer.glowColorArgb)
            obj.put("spans", encodeSpans(layer.spans))
            obj.put("imageAdjust", encodeImageAdjust(layer.imageAdjust))
            obj.put("shapeKind", layer.shapeKind.name)
            obj.put("shapeId", layer.shapeId)
            val spObj = JSONObject()
            for ((k, v) in layer.shapeParams) {
                spObj.put(k, v.toDouble())
            }
            obj.put("shapeParams", spObj)
            obj.put("cornerRadius", layer.cornerRadius.toDouble())
            obj.put("polygonEdges", layer.polygonEdges)
            obj.put("starInnerRadiusRatio", layer.starInnerRadiusRatio.toDouble())
            obj.put("strokeThickness", layer.strokeThickness.toDouble())
            obj.put("enable3D", layer.threeD.enabled)
            obj.put("extrusionDepth", layer.threeD.extrusionDepth.toDouble())
            obj.put("extrusionAngle", layer.threeD.extrusionAngle.toDouble())
            obj.put("lightAngle3D", layer.threeD.lightAngle.toDouble())
            obj.put("rot3DX", layer.threeD.rotateX.toDouble())
            obj.put("rot3DY", layer.threeD.rotateY.toDouble())
            obj.put("rot3DZ", layer.threeD.rotateZ.toDouble())
            obj.put("svgPathData", layer.svgPathData ?: "")
            obj.put("text3DStateJson", layer.text3DStateJson ?: "")
            obj.put("procedural3DStateJson", layer.procedural3DStateJson ?: "")
            obj.put("isPathClosed", layer.isPathClosed)
            obj.put("isPathFilled", layer.isPathFilled)
            val stexObj = JSONObject().apply {
                put("enabled", layer.shapeTexture.enabled)
                put("assetUri", layer.shapeTexture.assetUri)
                put("originalSourceUri", layer.shapeTexture.originalSourceUri)
                val resolvedTexBackup = if (!includeInlineBackupDataUrls) {
                    ""
                } else {
                    layer.shapeTexture.backupDataUrl.ifBlank {
                        if (layer.shapeTexture.enabled && layer.shapeTexture.assetUri.isNotBlank()) {
                            com.zenith.studio.data.repository.AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(
                                com.zenith.studio.data.repository.AssetImportEngine.getCachedBitmap(layer.shapeTexture.assetUri)
                            )
                        } else ""
                    }
                }
                put("backupDataUrl", resolvedTexBackup)
                put("maintainRatio", layer.shapeTexture.maintainRatio)
                put("scalePct", layer.shapeTexture.scalePct.toDouble())
                put("offsetXPct", layer.shapeTexture.offsetXPct.toDouble())
                put("offsetYPct", layer.shapeTexture.offsetYPct.toDouble())
                put("opacityPct", layer.shapeTexture.opacityPct.toDouble())
            }
            obj.put("shapeTexture", stexObj)
            val nodesArr = JSONArray()
            for (n in layer.bezierNodes) {
                val nObj = JSONObject()
                nObj.put("id", n.id)
                nObj.put("x", n.point.x.toDouble())
                nObj.put("y", n.point.y.toDouble())
                nObj.put("cp1x", n.controlIn.x.toDouble())
                nObj.put("cp1y", n.controlIn.y.toDouble())
                nObj.put("cp2x", n.controlOut.x.toDouble())
                nObj.put("cp2y", n.controlOut.y.toDouble())
                nObj.put("smooth", n.isSmooth)
                nObj.put("nodeType", n.nodeType)
                nObj.put("handleMode", n.handleMode)
                nodesArr.put(nObj)
            }
            obj.put("bezierNodes", nodesArr)
            obj.put("activeBezierContourIndex", layer.activeBezierContourIndex)
            if (layer.bezierContours.isNotEmpty()) {
                val contoursArr = JSONArray()
                for (c in layer.effectiveContours()) {
                    val cObj = JSONObject()
                    cObj.put("id", c.id)
                    cObj.put("name", c.name)
                    cObj.put("closed", c.closed)
                    cObj.put("booleanMode", c.booleanMode.wireValue())
                    val cNodesArr = JSONArray()
                    for (n in c.nodes) {
                        val nObj = JSONObject()
                        nObj.put("id", n.id)
                        nObj.put("x", n.point.x.toDouble())
                        nObj.put("y", n.point.y.toDouble())
                        nObj.put("cp1x", n.controlIn.x.toDouble())
                        nObj.put("cp1y", n.controlIn.y.toDouble())
                        nObj.put("cp2x", n.controlOut.x.toDouble())
                        nObj.put("cp2y", n.controlOut.y.toDouble())
                        nObj.put("smooth", n.isSmooth)
                        nObj.put("nodeType", n.nodeType)
                        nObj.put("handleMode", n.handleMode)
                        cNodesArr.put(nObj)
                    }
                    cObj.put("nodes", cNodesArr)
                    contoursArr.put(cObj)
                }
                obj.put("bezierContours", contoursArr)
            }

            val strokesArr = JSONArray()
            for (st in layer.rasterStrokes) {
                val sObj = JSONObject()
                sObj.put("id", st.id)
                sObj.put("brushPresetId", st.brushPresetId)
                sObj.put("colorArgb", st.colorArgb)
                sObj.put("strokeWidth", st.strokeWidth.toDouble())
                sObj.put("opacity", st.opacity.toDouble())
                sObj.put("hardness", st.hardness.toDouble())
                sObj.put("smoothness", st.smoothness.toDouble())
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
            obj.put("rasterStrokes", strokesArr)
            val fxArr = JSONArray()
            for (fx in layer.fxStack) {
                val fObj = JSONObject()
                fObj.put("id", fx.id)
                fObj.put("typeId", fx.typeId)
                fObj.put("title", fx.title)
                fObj.put("category", fx.category.name)
                fObj.put("enabled", fx.enabled)
                fObj.put("isExpanded", fx.isExpanded)
                fObj.put("intensity", fx.intensity.toDouble())
                fObj.put("secondaryParam", fx.secondaryParam.toDouble())
                fObj.put("tertiaryParam", fx.tertiaryParam.toDouble())
                fObj.put("blendMode", fx.blendMode.name)
                fObj.put("accentColorArgb", fx.accentColorArgb)
                val pObj = JSONObject()
                for ((k, v) in fx.params) {
                    pObj.put(k, v.toDouble())
                }
                fObj.put("params", pObj)
                fxArr.put(fObj)
            }
            obj.put("fxStack", fxArr)

            val bsArr = JSONArray()
            for (bs in layer.borderShadows) {
                val bObj = JSONObject()
                bObj.put("id", bs.id)
                bObj.put("name", bs.name)
                bObj.put("enabled", bs.enabled)
                bObj.put("isExpanded", bs.isExpanded)
                bObj.put("itemKind", bs.itemKind.name)
                bObj.put("shadowType", bs.shadowType.name)
                bObj.put("shadowZOrder", bs.shadowZOrder.name)
                bObj.put("dropShadowEnabled", bs.dropShadowEnabled)
                bObj.put("shadowDistancePx", bs.shadowDistancePx.toDouble())
                bObj.put("shadowRadius", bs.shadowRadius.toDouble())
                bObj.put("shadowAngleDegrees", bs.shadowAngleDegrees.toDouble())
                bObj.put("shadowOffsetX", bs.shadowOffsetX.toDouble())
                bObj.put("shadowOffsetY", bs.shadowOffsetY.toDouble())
                bObj.put("shadowEdgeHardness", bs.shadowEdgeHardness.toDouble())
                bObj.put("shadowSpread", bs.shadowSpread.toDouble())
                bObj.put("shadowScaleZoom", bs.shadowScaleZoom.toDouble())
                bObj.put("shadowOpacity", bs.shadowOpacity.toDouble())
                bObj.put("shadowColorArgb", bs.shadowColorArgb)
                bObj.put("shadowEndColorArgb", bs.shadowEndColorArgb)
                bObj.put("shadowUseGradient", bs.shadowUseGradient)
                bObj.put("shadowGradientAngle", bs.shadowGradientAngle.toDouble())
                bObj.put("innerShadowEnabled", bs.innerShadowEnabled)
                bObj.put("innerDistancePx", bs.innerDistancePx.toDouble())
                bObj.put("innerRadius", bs.innerRadius.toDouble())
                bObj.put("innerAngleDegrees", bs.innerAngleDegrees.toDouble())
                bObj.put("innerChoke", bs.innerChoke.toDouble())
                bObj.put("innerOpacity", bs.innerOpacity.toDouble())
                bObj.put("innerColorArgb", bs.innerColorArgb)
                bObj.put("innerEndColorArgb", bs.innerEndColorArgb)
                bObj.put("innerUseGradient", bs.innerUseGradient)
                bObj.put("innerGradientAngle", bs.innerGradientAngle.toDouble())
                bObj.put("longShadowSize", bs.longShadowSize.toDouble())
                bObj.put("longShadowAngleDegrees", bs.longShadowAngleDegrees.toDouble())
                bObj.put("longShadowColorArgb", bs.longShadowColorArgb)
                bObj.put("longShadowAlpha", bs.longShadowAlpha.toDouble())
                bObj.put("longShadowSolidity", bs.longShadowSolidity.toDouble())
                bObj.put("longShadowFill", bs.longShadowFill.toDouble())
                bObj.put("longShadowFade", bs.longShadowFade.toDouble())
                bObj.put("longShadowFadeType", bs.longShadowFadeType.name)
                bObj.put("perspectiveSkewX", bs.perspectiveSkewX.toDouble())
                bObj.put("perspectiveScaleY", bs.perspectiveScaleY.toDouble())
                bObj.put("perspectiveNearBlurPx", bs.perspectiveNearBlurPx.toDouble())
                bObj.put("perspectiveFarBlurPx", bs.perspectiveFarBlurPx.toDouble())
                bObj.put("perspectiveHorizonFade", bs.perspectiveHorizonFade.toDouble())
                bObj.put("retroOffsetX", bs.retroOffsetX.toDouble())
                bObj.put("retroOffsetY", bs.retroOffsetY.toDouble())
                bObj.put("retroConnectCorners", bs.retroConnectCorners)
                bObj.put("retroOutlineThicknessPx", bs.retroOutlineThicknessPx.toDouble())
                bObj.put("retroOutlineColorArgb", bs.retroOutlineColorArgb)
                bObj.put("paperCurlArchDepthPx", bs.paperCurlArchDepthPx.toDouble())
                bObj.put("paperCornerDropOffsetPx", bs.paperCornerDropOffsetPx.toDouble())
                bObj.put("paperCornerBlurPx", bs.paperCornerBlurPx.toDouble())
                bObj.put("multiElevationHeight", bs.multiElevationHeight.toDouble())
                bObj.put("multiLightDirectionDeg", bs.multiLightDirectionDeg.toDouble())
                bObj.put("multiColorTintSpread", bs.multiColorTintSpread.toDouble())
                bObj.put("strokeEnabled", bs.strokeEnabled)
                bObj.put("borderType", bs.borderType.name)
                bObj.put("strokePosition", bs.strokePosition)
                bObj.put("strokeWidth", bs.strokeWidth.toDouble())
                bObj.put("borderCornerRadius", bs.borderCornerRadius.toDouble())
                bObj.put("strokeOpacity", bs.strokeOpacity.toDouble())
                bObj.put("strokeColorArgb", bs.strokeColorArgb)
                bObj.put("strokeEndColorArgb", bs.strokeEndColorArgb)
                bObj.put("strokeUseGradient", bs.strokeUseGradient)
                bObj.put("strokeGradientAngle", bs.strokeGradientAngle.toDouble())
                bObj.put("strokeGradientPattern", bs.strokeGradientPattern.name)
                bObj.put("strokeSelectedStopIndex", bs.strokeSelectedStopIndex)
                bObj.put("strokeGradientStartX", bs.strokeGradientStartX.toDouble())
                bObj.put("strokeGradientStartY", bs.strokeGradientStartY.toDouble())
                bObj.put("strokeGradientEndX", bs.strokeGradientEndX.toDouble())
                bObj.put("strokeGradientEndY", bs.strokeGradientEndY.toDouble())
                val stStopsArr = JSONArray()
                for (st in bs.strokeStops) {
                    stStopsArr.put(JSONObject().apply {
                        put("position", st.position.toDouble())
                        put("colorArgb", st.colorArgb)
                    })
                }
                bObj.put("strokeStops", stStopsArr)
                bObj.put("shadowGradientPattern", bs.shadowGradientPattern.name)
                bObj.put("shadowSelectedStopIndex", bs.shadowSelectedStopIndex)
                bObj.put("shadowGradientStartX", bs.shadowGradientStartX.toDouble())
                bObj.put("shadowGradientStartY", bs.shadowGradientStartY.toDouble())
                bObj.put("shadowGradientEndX", bs.shadowGradientEndX.toDouble())
                bObj.put("shadowGradientEndY", bs.shadowGradientEndY.toDouble())
                val shStopsArr = JSONArray()
                for (st in bs.shadowStops) {
                    shStopsArr.put(JSONObject().apply {
                        put("position", st.position.toDouble())
                        put("colorArgb", st.colorArgb)
                    })
                }
                bObj.put("shadowStops", shStopsArr)
                bObj.put("dashLength", bs.dashLength.toDouble())
                bObj.put("dashGap", bs.dashGap.toDouble())
                bObj.put("bevelEnabled", bs.bevelEnabled)
                bObj.put("bevelDepth", bs.bevelDepth.toDouble())
                bObj.put("borderOffsetX", bs.borderOffsetX.toDouble())
                bObj.put("borderOffsetY", bs.borderOffsetY.toDouble())
                bObj.put("strokeTrimStart", bs.strokeTrimStart.toDouble())
                bObj.put("strokeTrimEnd", bs.strokeTrimEnd.toDouble())
                bObj.put("strokeTrimOffset", bs.strokeTrimOffset.toDouble())
                bObj.put("strokeCapStyle", bs.strokeCapStyle)
                bObj.put("strokeJoinStyle", bs.strokeJoinStyle)
                bsArr.put(bObj)
            }
            obj.put("borderShadows", bsArr)
            obj.put("imageUri", layer.imageUri ?: "")
            obj.put("originalSourceUri", layer.originalSourceUri ?: "")
            obj.put("qualityMode", layer.qualityMode.wireValue)
            val resolvedBackupDataUrl = if (!includeInlineBackupDataUrls) {
                ""
            } else {
                layer.backupDataUrl.ifBlank {
                    if (layer.kind == LayerKind.IMAGE && !layer.imageUri.isNullOrBlank()) {
                        com.zenith.studio.data.repository.AssetImportEngine.encodeBitmapToTransparentWebpDataUrl(
                            com.zenith.studio.data.repository.AssetImportEngine.getCachedBitmap(layer.imageUri)
                        )
                    } else ""
                }
            }
            obj.put("backupDataUrl", resolvedBackupDataUrl)
            obj.put("lockAspectRatio", layer.transform.lockAspectRatio)
            if (layer.kind == LayerKind.ADJUSTMENT || layer.adjustmentParams != com.zenith.studio.effects.photoshop.AdjustmentLayerParams()) {
                val adj = layer.adjustmentParams
                val adjObj = JSONObject()
                adjObj.put("kind", adj.kind.name)
                adjObj.put("blackPoint", adj.blackPoint.toDouble())
                adjObj.put("whitePoint", adj.whitePoint.toDouble())
                adjObj.put("gamma", adj.gamma.toDouble())
                adjObj.put("curveShadows", adj.curveShadows.toDouble())
                adjObj.put("curveMidtones", adj.curveMidtones.toDouble())
                adjObj.put("curveHighlights", adj.curveHighlights.toDouble())
                adjObj.put("hueShiftDeg", adj.hueShiftDeg.toDouble())
                adjObj.put("saturationDelta", adj.saturationDelta.toDouble())
                adjObj.put("lightnessDelta", adj.lightnessDelta.toDouble())
                adjObj.put("balanceCyanRed", adj.balanceCyanRed.toDouble())
                adjObj.put("balanceMagentaGreen", adj.balanceMagentaGreen.toDouble())
                adjObj.put("balanceYellowBlue", adj.balanceYellowBlue.toDouble())
                adjObj.put("gradientMapLowArgb", adj.gradientMapLowArgb)
                adjObj.put("gradientMapMidArgb", adj.gradientMapMidArgb)
                adjObj.put("gradientMapHighArgb", adj.gradientMapHighArgb)
                obj.put("adjustmentParams", adjObj)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeLayers(json: String): List<LayerModel> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val list = ArrayList<LayerModel>(arr.length())
            for (i in 0 until arr.length()) {
                val decodedLayer = runCatching {
                    val o = arr.optJSONObject(i) ?: return@runCatching null
                    decodeSingleLayerObject(o, i)
                }.getOrNull()
                if (decodedLayer != null) {
                    list.add(decodedLayer)
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun decodeSingleLayerObject(o: JSONObject, i: Int): LayerModel {
        fun decodeBezierNodeJsonArray(arr: JSONArray?): ArrayList<BezierNode> {
            val list = ArrayList<BezierNode>()
            if (arr == null) return list
            for (ni in 0 until arr.length()) {
                runCatching {
                    val no = arr.getJSONObject(ni)
                    val nx = no.optDouble("x", 0.0).toFloat()
                    val ny = no.optDouble("y", 0.0).toFloat()
                    val isSmooth = no.optBoolean("smooth", false)
                    val nodeType = no.optString("nodeType", if (isSmooth) "SMOOTH" else "CORNER")
                    val handleMode = no.optString(
                        "handleMode",
                        when {
                            nodeType.equals("UNLINKED", ignoreCase = true) || nodeType.equals("CUSP", ignoreCase = true) -> "unlinked"
                            !isSmooth || nodeType.equals("CORNER", ignoreCase = true) -> "corner"
                            else -> "smooth"
                        }
                    )
                    list.add(
                        BezierNode(
                            id = no.optString("id", "n_$ni"),
                            point = Vec2(nx, ny),
                            controlIn = Vec2(
                                no.optDouble("cp1x", nx.toDouble()).toFloat(),
                                no.optDouble("cp1y", ny.toDouble()).toFloat()
                            ),
                            controlOut = Vec2(
                                no.optDouble("cp2x", nx.toDouble()).toFloat(),
                                no.optDouble("cp2y", ny.toDouble()).toFloat()
                            ),
                            isSmooth = isSmooth,
                            nodeType = nodeType,
                            handleMode = handleMode
                        )
                    )
                }
            }
            return list
        }
        val isPathClosed = o.optBoolean("isPathClosed", true)
        val rawDecodedNodes = decodeBezierNodeJsonArray(
            o.optJSONArray("bezierNodes")
                ?: o.optJSONArray("nodes")
                ?: o.optJSONArray("points")
        )
        var decodedNodes = com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.repairLegacyAutoSmoothedPolygonNodesIfNeeded(
            nodes = rawDecodedNodes,
            isClosed = isPathClosed
        )
        val decodedContours = ArrayList<BezierContour>()
        val contoursArr = o.optJSONArray("bezierContours") ?: o.optJSONArray("contours")
        if (contoursArr != null) {
            for (ci in 0 until contoursArr.length()) {
                runCatching {
                    val co = contoursArr.getJSONObject(ci)
                    val cClosed = co.optBoolean("closed", isPathClosed)
                    val cRawNodes = decodeBezierNodeJsonArray(co.optJSONArray("nodes") ?: co.optJSONArray("points"))
                    val cRepairedNodes = com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.repairLegacyAutoSmoothedPolygonNodesIfNeeded(
                        nodes = cRawNodes,
                        isClosed = cClosed
                    )
                    if (cRepairedNodes.isNotEmpty()) {
                        decodedContours.add(
                            BezierContour(
                                id = co.optString("id", "c_${ci + 1}"),
                                name = co.optString("name", "Contour ${ci + 1}"),
                                closed = cClosed,
                                booleanMode = BezierBooleanMode.fromWireValue(co.optString("booleanMode", if (ci == 0) "union" else "subtract")),
                                nodes = cRepairedNodes
                            )
                        )
                    }
                }
            }
        }
        val activeContourIdx = o.optInt("activeBezierContourIndex", 0)
        if (decodedNodes.isEmpty() && decodedContours.isNotEmpty()) {
            val idx = activeContourIdx.coerceIn(0, decodedContours.lastIndex)
            decodedNodes = decodedContours[idx].nodes
        }
        val rawSvgPath = o.optString("svgPathData", o.optString("d", o.optString("path", ""))).takeIf { it.isNotBlank() }
        if (decodedNodes.isEmpty() && !rawSvgPath.isNullOrBlank()) {
            val fromSvg = com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseSvgPathDataToBezierNodes(rawSvgPath)
            if (fromSvg.isNotEmpty()) {
                decodedNodes = fromSvg
                if (decodedContours.isEmpty()) {
                    decodedContours.add(
                        BezierContour(
                            id = "c_1",
                            name = "Contour 1",
                            closed = isPathClosed,
                            booleanMode = BezierBooleanMode.UNION,
                            nodes = fromSvg
                        )
                    )
                }
            }
        }
        val decodedStrokes = ArrayList<RasterBrushStroke>()
        val strokesArr = o.optJSONArray("rasterStrokes")
        if (strokesArr != null) {
            for (si in 0 until strokesArr.length()) {
                runCatching {
                    val so = strokesArr.getJSONObject(si)
                    val pts = ArrayList<Vec2>()
                    val ptsArr = so.optJSONArray("points")
                    if (ptsArr != null) {
                        for (pi in 0 until ptsArr.length()) {
                            val po = ptsArr.getJSONObject(pi)
                            pts.add(
                                Vec2(
                                    po.optDouble("x", 0.0).toFloat(),
                                    po.optDouble("y", 0.0).toFloat()
                                )
                            )
                        }
                    }
                    decodedStrokes.add(
                        RasterBrushStroke(
                            id = so.optString("id", "s_$si"),
                            brushPresetId = so.optInt("brushPresetId", 0),
                            strokeWidth = so.optDouble("strokeWidth", 18.0).toFloat(),
                            hardness = so.optDouble("hardness", 0.8).toFloat(),
                            opacity = so.optDouble("opacity", 1.0).toFloat(),
                            smoothness = so.optDouble("smoothness", 0.5).toFloat(),
                            colorArgb = so.optLong("colorArgb", 0xFF0F172A),
                            isEraser = so.optBoolean("isEraser", false),
                            points = pts
                        )
                    )
                }
            }
        }
        val decodedFxStack = ArrayList<FxEffectInstance>()
        val fxArr = o.optJSONArray("fxStack")
        if (fxArr != null) {
            for (fi in 0 until fxArr.length()) {
                runCatching {
                    val fo = fxArr.getJSONObject(fi)
                    val pMap = mutableMapOf<String, Float>()
                    val po = fo.optJSONObject("params")
                    if (po != null) {
                        val keys = po.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            pMap[k] = po.optDouble(k, 0.0).toFloat()
                        }
                    }
                    decodedFxStack.add(
                        FxEffectInstance(
                            id = fo.optString("id", "fx_$fi"),
                            typeId = fo.optString("typeId", "ibis_bloom"),
                            title = fo.optString("title", "FX"),
                            category = runCatching {
                                FxCategory.valueOf(fo.optString("category", "LIGHT_GLITCH"))
                            }.getOrDefault(FxCategory.LIGHT_GLITCH),
                            enabled = fo.optBoolean("enabled", true),
                            isExpanded = fo.optBoolean("isExpanded", true),
                            intensity = fo.optDouble("intensity", 0.65).toFloat(),
                            secondaryParam = fo.optDouble("secondaryParam", 0.4).toFloat(),
                            tertiaryParam = fo.optDouble("tertiaryParam", 0.5).toFloat(),
                            blendMode = runCatching {
                                LayerBlendMode.valueOf(fo.optString("blendMode", "NORMAL"))
                            }.getOrDefault(LayerBlendMode.NORMAL),
                            accentColorArgb = fo.optLong("accentColorArgb", 0xFF00E676L),
                            params = pMap
                        )
                    )
                }
            }
        }
        val decodedStops = ArrayList<GradientStop>()
        val stopsArr = o.optJSONArray("gradientStops")
        if (stopsArr != null) {
            for (gi in 0 until stopsArr.length()) {
                runCatching {
                    val go = stopsArr.getJSONObject(gi)
                    val cArgb = go.optLong("colorArgb", 0xFF06B6D4L)
                    val defaultOp = (((cArgb ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f)
                    decodedStops.add(
                        GradientStop(
                            position = go.optDouble("position", 0.0).toFloat(),
                            colorArgb = cArgb,
                            opacity = go.optDouble("opacity", defaultOp.toDouble()).toFloat()
                        )
                    )
                }
            }
        }
        val decodedBorderShadows = ArrayList<BorderShadowItem>()
        val bsArr = o.optJSONArray("borderShadows")
        if (bsArr != null) {
            for (bi in 0 until bsArr.length()) {
                runCatching {
                    val bo = bsArr.getJSONObject(bi)
                    decodedBorderShadows.add(
                        BorderShadowItem(
                            id = bo.optString("id", "bs_$bi"),
                            name = bo.optString("name", "Borders & Shadows FX #${bi + 1}"),
                            enabled = bo.optBoolean("enabled", true),
                            isExpanded = bo.optBoolean("isExpanded", true),
                            itemKind = runCatching {
                                BorderShadowKind.valueOf(bo.optString("itemKind", "COMBINED"))
                            }.getOrDefault(BorderShadowKind.COMBINED),
                            shadowType = ShadowTypeMode.fromWireValue(bo.optString("shadowType", "DROP_SHADOW")),
                            shadowZOrder = runCatching {
                                ShadowZOrderMode.valueOf(bo.optString("shadowZOrder", "BEHIND_BORDER"))
                            }.getOrDefault(ShadowZOrderMode.BEHIND_BORDER),
                            dropShadowEnabled = bo.optBoolean("dropShadowEnabled", true),
                            shadowDistancePx = bo.optDouble("shadowDistancePx", 10.0).toFloat(),
                            shadowRadius = bo.optDouble("shadowRadius", 16.0).toFloat(),
                            shadowAngleDegrees = bo.optDouble("shadowAngleDegrees", 135.0).toFloat(),
                            shadowOffsetX = bo.optDouble("shadowOffsetX", 7.0).toFloat(),
                            shadowOffsetY = bo.optDouble("shadowOffsetY", 7.0).toFloat(),
                            shadowEdgeHardness = bo.optDouble("shadowEdgeHardness", 0.25).toFloat(),
                            shadowSpread = bo.optDouble("shadowSpread", 0.1).toFloat(),
                            shadowScaleZoom = bo.optDouble("shadowScaleZoom", 1.0).toFloat(),
                            shadowOpacity = bo.optDouble("shadowOpacity", 0.75).toFloat(),
                            shadowColorArgb = bo.optLong("shadowColorArgb", 0xFF000000L),
                            shadowEndColorArgb = bo.optLong("shadowEndColorArgb", 0xFF059669L),
                            shadowUseGradient = bo.optBoolean("shadowUseGradient", false),
                            shadowGradientAngle = bo.optDouble("shadowGradientAngle", 45.0).toFloat(),
                            innerShadowEnabled = bo.optBoolean("innerShadowEnabled", false),
                            innerDistancePx = bo.optDouble("innerDistancePx", 6.0).toFloat(),
                            innerRadius = bo.optDouble("innerRadius", 12.0).toFloat(),
                            innerAngleDegrees = bo.optDouble("innerAngleDegrees", 135.0).toFloat(),
                            innerChoke = bo.optDouble("innerChoke", 0.15).toFloat(),
                            innerOpacity = bo.optDouble("innerOpacity", 0.65).toFloat(),
                            innerColorArgb = bo.optLong("innerColorArgb", 0xFF000000L),
                            innerEndColorArgb = bo.optLong("innerEndColorArgb", 0xFF00E5FFL),
                            innerUseGradient = bo.optBoolean("innerUseGradient", false),
                            innerGradientAngle = bo.optDouble("innerGradientAngle", 45.0).toFloat(),
                            longShadowSize = bo.optDouble("longShadowSize", 0.150).toFloat().coerceIn(0f, 1f),
                            longShadowAngleDegrees = bo.optDouble("longShadowAngleDegrees", 45.0).toFloat(),
                            longShadowColorArgb = bo.optLong("longShadowColorArgb", 0xFF000000L),
                            longShadowAlpha = bo.optDouble("longShadowAlpha", 0.25).toFloat().coerceIn(0f, 1f),
                            longShadowSolidity = bo.optDouble("longShadowSolidity", 1.00).toFloat().coerceIn(0f, 1f),
                            longShadowFill = bo.optDouble("longShadowFill", 1.00).toFloat().coerceIn(0f, 1f),
                            longShadowFade = bo.optDouble("longShadowFade", 0.00).toFloat().coerceIn(0f, 1f),
                            longShadowFadeType = LongShadowFadeType.fromIdOrName(bo.optString("longShadowFadeType", "EXACT")),
                            perspectiveSkewX = bo.optDouble("perspectiveSkewX", 25.0).toFloat().coerceIn(-75f, 75f),
                            perspectiveScaleY = bo.optDouble("perspectiveScaleY", 0.50).toFloat().coerceIn(0.10f, 1.50f),
                            perspectiveNearBlurPx = bo.optDouble("perspectiveNearBlurPx", 2.0).toFloat().coerceIn(0f, 30f),
                            perspectiveFarBlurPx = bo.optDouble("perspectiveFarBlurPx", 36.0).toFloat().coerceIn(0f, 120f),
                            perspectiveHorizonFade = bo.optDouble("perspectiveHorizonFade", 0.75).toFloat().coerceIn(0f, 1f),
                            retroOffsetX = bo.optDouble("retroOffsetX", 14.0).toFloat().coerceIn(-100f, 100f),
                            retroOffsetY = bo.optDouble("retroOffsetY", 14.0).toFloat().coerceIn(-100f, 100f),
                            retroConnectCorners = bo.optBoolean("retroConnectCorners", true),
                            retroOutlineThicknessPx = bo.optDouble("retroOutlineThicknessPx", 0.0).toFloat().coerceIn(0f, 16f),
                            retroOutlineColorArgb = bo.optLong("retroOutlineColorArgb", 0xFF0F172AL),
                            paperCurlArchDepthPx = bo.optDouble("paperCurlArchDepthPx", 28.0).toFloat().coerceIn(5f, 80f),
                            paperCornerDropOffsetPx = bo.optDouble("paperCornerDropOffsetPx", 18.0).toFloat().coerceIn(4f, 60f),
                            paperCornerBlurPx = bo.optDouble("paperCornerBlurPx", 24.0).toFloat().coerceIn(4f, 60f),
                            multiElevationHeight = bo.optDouble("multiElevationHeight", 24.0).toFloat().coerceIn(1f, 100f),
                            multiLightDirectionDeg = bo.optDouble("multiLightDirectionDeg", 135.0).toFloat(),
                            multiColorTintSpread = bo.optDouble("multiColorTintSpread", 0.30).toFloat().coerceIn(0f, 1f),
                            strokeEnabled = bo.optBoolean("strokeEnabled", false),
                            borderType = runCatching {
                                BorderStrokeType.valueOf(bo.optString("borderType", "OUTSIDE"))
                            }.getOrDefault(BorderStrokeType.OUTSIDE),
                            strokePosition = bo.optInt("strokePosition", 0),
                            strokeWidth = bo.optDouble("strokeWidth", 4.0).toFloat(),
                            borderCornerRadius = bo.optDouble("borderCornerRadius", 16.0).toFloat(),
                            strokeOpacity = bo.optDouble("strokeOpacity", 1.0).toFloat(),
                            strokeColorArgb = bo.optLong("strokeColorArgb", 0xFF22C55EL),
                            strokeEndColorArgb = bo.optLong("strokeEndColorArgb", 0xFF00E5FFL),
                            strokeUseGradient = bo.optBoolean("strokeUseGradient", false),
                            strokeGradientAngle = bo.optDouble("strokeGradientAngle", 45.0).toFloat(),
                            strokeGradientPattern = runCatching {
                                GradientPattern.valueOf(bo.optString("strokeGradientPattern", "LINEAR"))
                            }.getOrDefault(GradientPattern.LINEAR),
                            strokeSelectedStopIndex = bo.optInt("strokeSelectedStopIndex", 0),
                            strokeGradientStartX = bo.optDouble("strokeGradientStartX", 0.15).toFloat(),
                            strokeGradientStartY = bo.optDouble("strokeGradientStartY", 0.15).toFloat(),
                            strokeGradientEndX = bo.optDouble("strokeGradientEndX", 0.85).toFloat(),
                            strokeGradientEndY = bo.optDouble("strokeGradientEndY", 0.85).toFloat(),
                            strokeStops = buildList {
                                val arrStops = bo.optJSONArray("strokeStops")
                                if (arrStops != null) {
                                    for (si in 0 until arrStops.length()) {
                                        val so = arrStops.optJSONObject(si) ?: continue
                                        add(
                                            GradientStop(
                                                position = so.optDouble("position", 0.0).toFloat(),
                                                colorArgb = so.optLong("colorArgb", 0xFFFFFFFFL)
                                            )
                                        )
                                    }
                                }
                            },
                            shadowGradientPattern = runCatching {
                                GradientPattern.valueOf(bo.optString("shadowGradientPattern", "LINEAR"))
                            }.getOrDefault(GradientPattern.LINEAR),
                            shadowSelectedStopIndex = bo.optInt("shadowSelectedStopIndex", 0),
                            shadowGradientStartX = bo.optDouble("shadowGradientStartX", 0.15).toFloat(),
                            shadowGradientStartY = bo.optDouble("shadowGradientStartY", 0.15).toFloat(),
                            shadowGradientEndX = bo.optDouble("shadowGradientEndX", 0.85).toFloat(),
                            shadowGradientEndY = bo.optDouble("shadowGradientEndY", 0.85).toFloat(),
                            shadowStops = buildList {
                                val arrStops = bo.optJSONArray("shadowStops")
                                if (arrStops != null) {
                                    for (si in 0 until arrStops.length()) {
                                        val so = arrStops.optJSONObject(si) ?: continue
                                        add(
                                            GradientStop(
                                                position = so.optDouble("position", 0.0).toFloat(),
                                                colorArgb = so.optLong("colorArgb", 0xFFFFFFFFL)
                                            )
                                        )
                                    }
                                }
                            },
                            dashLength = bo.optDouble("dashLength", 0.0).toFloat(),
                            dashGap = bo.optDouble("dashGap", 0.0).toFloat(),
                            bevelEnabled = bo.optBoolean("bevelEnabled", false),
                            bevelDepth = bo.optDouble("bevelDepth", 50.0).toFloat(),
                            borderOffsetX = bo.optDouble("borderOffsetX", 0.0).toFloat().coerceIn(-250f, 250f),
                            borderOffsetY = bo.optDouble("borderOffsetY", 0.0).toFloat().coerceIn(-250f, 250f),
                            strokeTrimStart = bo.optDouble("strokeTrimStart", 0.0).toFloat().coerceIn(0f, 1f),
                            strokeTrimEnd = bo.optDouble("strokeTrimEnd", 1.0).toFloat().coerceIn(0f, 1f),
                            strokeTrimOffset = bo.optDouble("strokeTrimOffset", 0.0).toFloat().coerceIn(-1f, 1f),
                            strokeCapStyle = bo.optInt("strokeCapStyle", 1).coerceIn(0, 2),
                            strokeJoinStyle = bo.optInt("strokeJoinStyle", 1).coerceIn(0, 2)
                        )
                    )
                }
            }
        }
        val stexObj = o.optJSONObject("shapeTexture")
        val decodedShapeTexture = if (stexObj != null) {
            val stUri = stexObj.optString("assetUri", "")
            val stOriginalUri = stexObj.optString("originalSourceUri", "")
            val stBackup = stexObj.optString("backupDataUrl", "")
            if (stBackup.isNotBlank() && stUri.isNotBlank()) {
                com.zenith.studio.data.repository.AssetImportEngine.warmPreviewProxyCacheOnly(stUri, stBackup)
            }
            ShapeTextureState(
                enabled = stexObj.optBoolean("enabled", false),
                assetUri = stUri,
                originalSourceUri = stOriginalUri,
                backupDataUrl = stBackup,
                maintainRatio = stexObj.optBoolean("maintainRatio", true),
                scalePct = stexObj.optDouble("scalePct", 100.0).toFloat().coerceIn(10f, 300f),
                offsetXPct = stexObj.optDouble("offsetXPct", 0.0).toFloat().coerceIn(-100f, 100f),
                offsetYPct = stexObj.optDouble("offsetYPct", 0.0).toFloat().coerceIn(-100f, 100f),
                opacityPct = stexObj.optDouble("opacityPct", 100.0).toFloat().coerceIn(0f, 100f)
            )
        } else ShapeTextureState()

        val legacyClip = o.optBoolean("clipMask", false)
        val parsedMaskMode = LayerMaskMode.fromId(o.optString("maskMode", if (legacyClip) "CLIP_INTERSECT" else "NONE"))
        val decodedW = o.optDouble("width", o.optDouble("textWidth", 350.0)).toFloat()
        val decodedH = o.optDouble("height", o.optDouble("textHeight", 100.0)).toFloat()
        val decodedImageUri = o.optString("imageUri").takeIf { it.isNotEmpty() }
        val decodedOriginalSourceUri = o.optString("originalSourceUri").takeIf { it.isNotEmpty() }
        val decodedBackupDataUrl = o.optString("backupDataUrl", "")
        val decodedQualityMode = ImageQualityMode.fromWireValue(o.optString("qualityMode", "auto_low_proxy"))
        if (decodedBackupDataUrl.isNotBlank() && !decodedImageUri.isNullOrBlank()) {
            com.zenith.studio.data.repository.AssetImportEngine.warmPreviewProxyCacheOnly(decodedImageUri, decodedBackupDataUrl)
        }
        val decodedCurveAngle = o.optDouble("textCurveAngle", o.optDouble("curveAngle", 0.0)).toFloat().coerceIn(-360f, 360f)
        val decodedPathMode = if (o.has("textPathMode")) {
            TextPathMode.fromIdOrName(o.optString("textPathMode", "NONE"))
        } else if (kotlin.math.abs(decodedCurveAngle) > 0.5f) {
            TextPathMode.CIRCLE_ARC
        } else {
            TextPathMode.NONE
        }

        return LayerModel(
            id = o.optString("id", "layer_$i"),
            name = o.optString("name", "Layer ${i + 1}"),
            kind = runCatching { LayerKind.valueOf(o.optString("kind", "TEXT")) }.getOrDefault(LayerKind.TEXT),
            parentGroupId = o.optString("parentGroupId").takeIf { it.isNotEmpty() },
            isGroupExpanded = o.optBoolean("isGroupExpanded", true),
            visible = o.optBoolean("visible", true),
            locked = o.optBoolean("locked", false),
            alphaLock = o.optBoolean("alphaLock", false),
            clipMask = legacyClip || parsedMaskMode == LayerMaskMode.CLIP_INTERSECT,
            maskMode = parsedMaskMode,
            selectiveMask = o.optJSONObject("selectiveMask")?.let { smObj ->
                val top = smObj.optBoolean("clipTop", false)
                val right = smObj.optBoolean("clipRight", true)
                val bottom = smObj.optBoolean("clipBottom", true)
                val left = smObj.optBoolean("clipLeft", true)
                SelectiveMaskState(
                    clipAllBase = top && right && bottom && left,
                    clipTop = top,
                    clipRight = right,
                    clipBottom = bottom,
                    clipLeft = left,
                    defaultFeatherPx = smObj.optDouble("featherPx", 0.0).toFloat().coerceIn(0f, 32f),
                    edgeOffsetPx = smObj.optDouble("edgeOffsetPx", 0.0).toFloat().coerceIn(-40f, 40f),
                    targetMaskLayerId = smObj.optString("targetMaskLayerId", "")
                )
            } ?: SelectiveMaskState(),
            opacity = o.optDouble("opacity", 1.0).toFloat(),
            fillOpacity = o.optDouble("layerFillOpacity", 1.0).toFloat().coerceIn(0f, 1f),
            blendMode = LayerBlendMode.fromLabelOrName(o.optString("blendMode", "NORMAL")),
            groupCompositing = com.zenith.studio.effects.blending.GroupCompositingMode.fromWireValue(
                o.optString("groupCompositing", "pass_through")
            ),
            transform = TransformState(
                posX = o.optDouble("posX", 280.0).toFloat(),
                posY = o.optDouble("posY", 450.0).toFloat(),
                width = decodedW,
                height = decodedH,
                rotation = o.optDouble("rotation", 0.0).toFloat(),
                scaleX = o.optDouble("scaleX", 1.0).toFloat(),
                scaleY = o.optDouble("scaleY", 1.0).toFloat(),
                skewX = o.optDouble("skewX", 0.0).toFloat(),
                skewY = o.optDouble("skewY", 0.0).toFloat(),
                perspX = o.optDouble("perspX", 0.0).toFloat(),
                perspY = o.optDouble("perspY", 0.0).toFloat(),
                lockAspectRatio = o.optBoolean("lockAspectRatio", false),
                perspective = decodePerspectiveState(o.optJSONObject("perspectiveJson"), WarpTarget.LAYER),
                mesh = decodeMeshState(o.optJSONObject("meshJson"), WarpTarget.LAYER)
            ),
            fill = FillStyle(
                mode = runCatching { FillMode.valueOf(o.optString("fillMode", "SOLID")) }.getOrDefault(FillMode.SOLID),
                solidColorArgb = o.optLong("solidColorArgb", 0xFF0F172A),
                opacity = o.optDouble("fillOpacity", 1.0).toFloat(),
                gradientPattern = runCatching {
                    GradientPattern.valueOf(o.optString("gradientPattern", "LINEAR"))
                }.getOrDefault(GradientPattern.LINEAR),
                gradientAngle = o.optDouble("gradientAngle", 45.0).toFloat(),
                gradientScale = o.optDouble("gradientScale", 1.0).toFloat(),
                gradientStartX = o.optDouble("gradientStartX", 0.1).toFloat(),
                gradientStartY = o.optDouble("gradientStartY", 0.1).toFloat(),
                gradientEndX = o.optDouble("gradientEndX", 0.9).toFloat(),
                gradientEndY = o.optDouble("gradientEndY", 0.9).toFloat(),
                stops = if (decodedStops.size >= 2) decodedStops else FillStyle().stops,
                selectedStopIndex = o.optInt("selectedStopIndex", 0),
                gradientInterpolationSpace = runCatching {
                    com.zenith.studio.domain.color.GradientInterpolationSpace.valueOf(
                        o.optString("gradientInterpolationSpace", "SRGB")
                    )
                }.getOrDefault(com.zenith.studio.domain.color.GradientInterpolationSpace.SRGB)
            ),
            shapeTexture = decodedShapeTexture,
            borderShadows = decodedBorderShadows,
            fxStack = decodedFxStack,
            imageAdjust = decodeImageAdjust(o.optJSONObject("imageAdjust")),
            adjustmentParams = o.optJSONObject("adjustmentParams")?.let { aObj ->
                com.zenith.studio.effects.photoshop.AdjustmentLayerParams(
                    kind = com.zenith.studio.effects.photoshop.AdjustmentKind.fromWireName(aObj.optString("kind", "LEVELS")),
                    blackPoint = aObj.optDouble("blackPoint", 0.0).toFloat(),
                    whitePoint = aObj.optDouble("whitePoint", 1.0).toFloat(),
                    gamma = aObj.optDouble("gamma", 1.0).toFloat(),
                    curveShadows = aObj.optDouble("curveShadows", 0.25).toFloat(),
                    curveMidtones = aObj.optDouble("curveMidtones", 0.50).toFloat(),
                    curveHighlights = aObj.optDouble("curveHighlights", 0.75).toFloat(),
                    hueShiftDeg = aObj.optDouble("hueShiftDeg", 0.0).toFloat(),
                    saturationDelta = aObj.optDouble("saturationDelta", 0.0).toFloat(),
                    lightnessDelta = aObj.optDouble("lightnessDelta", 0.0).toFloat(),
                    balanceCyanRed = aObj.optDouble("balanceCyanRed", 0.0).toFloat(),
                    balanceMagentaGreen = aObj.optDouble("balanceMagentaGreen", 0.0).toFloat(),
                    balanceYellowBlue = aObj.optDouble("balanceYellowBlue", 0.0).toFloat(),
                    gradientMapLowArgb = aObj.optLong("gradientMapLowArgb", 0xFF141E30L),
                    gradientMapMidArgb = aObj.optLong("gradientMapMidArgb", 0xFF9333EAL),
                    gradientMapHighArgb = aObj.optLong("gradientMapHighArgb", 0xFFFDE047L)
                )
            } ?: com.zenith.studio.effects.photoshop.AdjustmentLayerParams(),
            textContent = o.optString("textContent", "Text Layer"),
            fontSize = o.optDouble("fontSize", 48.0).toFloat(),
            fontStep = o.optInt("fontStep", 1),
            fontFamily = runCatching {
                StudioFontFamily.valueOf(o.optString("fontFamily", "CLEAN_SANS"))
            }.getOrDefault(StudioFontFamily.CLEAN_SANS),
            fontAssetId = o.optString("fontAssetId", "sys_roboto"),
            customFontPath = o.optString("customFontPath").takeIf { it.isNotBlank() },
            textAlign = runCatching {
                TextAlignMode.valueOf(o.optString("textAlign", "CENTER"))
            }.getOrDefault(TextAlignMode.CENTER),
            isBold = o.optBoolean("isBold", true),
            isItalic = o.optBoolean("isItalic", false),
            isUnderlined = o.optBoolean("isUnderlined", false),
            letterSpacing = o.optDouble("letterSpacing", 0.0).toFloat(),
            lineSpacing = o.optDouble("lineSpacing", 1.2).toFloat(),
            textCurveAngle = decodedCurveAngle,
            textPathMode = decodedPathMode,
            targetPathLayerId = o.optString("targetPathLayerId", ""),
            textPathProgressPct = o.optDouble("textPathProgressPct", 0.0).toFloat().coerceIn(0f, 100f),
            textPathRadiusPx = o.optDouble("textPathRadiusPx", 220.0).toFloat().coerceIn(40f, 2000f),
            textPathEdgeOffsetPx = o.optDouble("textPathEdgeOffsetPx", 0.0).toFloat().coerceIn(-300f, 300f),
            textPathAutoFitSpacing = o.optBoolean("textPathAutoFitSpacing", false),
            textPathFlipSide = o.optBoolean("textPathFlipSide", false),
            textPathShapeKind = runCatching {
                ShapeKind.valueOf(o.optString("textPathShapeKind", "STAR"))
            }.getOrDefault(ShapeKind.STAR),
            glowRadius = o.optDouble("glowRadius", 0.0).toFloat(),
            glowColorArgb = o.optLong("glowColorArgb", 0xFF00E676),
            spans = decodeSpans(o.optJSONArray("spans")),
            shapeKind = runCatching {
                ShapeKind.valueOf(o.optString("shapeKind", "RECTANGLE"))
            }.getOrDefault(ShapeKind.RECTANGLE),
            shapeId = o.optString("shapeId", ""),
            shapeParams = decodeShapeParamsMap(o.optJSONObject("shapeParams")),
            cornerRadius = o.optDouble("cornerRadius", 16.0).toFloat(),
            polygonEdges = o.optInt("polygonEdges", 6),
            starInnerRadiusRatio = o.optDouble("starInnerRadiusRatio", 0.5).toFloat(),
            strokeThickness = o.optDouble("strokeThickness", 0.0).toFloat(),
            threeD = ThreeDExtrusionState(
                enabled = o.optBoolean("enable3D", false),
                extrusionDepth = o.optDouble("extrusionDepth", 30.0).toFloat(),
                extrusionAngle = o.optDouble("extrusionAngle", 135.0).toFloat(),
                lightAngle = o.optDouble("lightAngle3D", 135.0).toFloat(),
                rotateX = o.optDouble("rot3DX", 0.0).toFloat(),
                rotateY = o.optDouble("rot3DY", 0.0).toFloat(),
                rotateZ = o.optDouble("rot3DZ", 0.0).toFloat()
            ),
            imageUri = decodedImageUri,
            originalSourceUri = decodedOriginalSourceUri,
            backupDataUrl = decodedBackupDataUrl,
            qualityMode = decodedQualityMode,
            svgPathData = o.optString("svgPathData").takeIf { it.isNotEmpty() },
            text3DStateJson = o.optString("text3DStateJson").takeIf { it.isNotBlank() },
            procedural3DStateJson = o.optString("procedural3DStateJson").takeIf { it.isNotBlank() },
            bezierNodes = decodedNodes,
            bezierContours = decodedContours,
            activeBezierContourIndex = activeContourIdx.coerceIn(0, (decodedContours.size - 1).coerceAtLeast(0)),
            bezierCurveAmount = 0f,
            isPathClosed = isPathClosed,
            isPathFilled = o.optBoolean("isPathFilled", true),
            rasterStrokes = decodedStrokes
        )
    }

    private fun encodeSpans(spans: List<TextSpanStyleItem>): JSONArray {
        val arr = JSONArray()
        for (sp in spans) {
            val o = JSONObject()
            o.put("id", sp.id)
            o.put("start", sp.start)
            o.put("end", sp.end)
            if (sp.fontSizeSp != null) o.put("fontSizeSp", sp.fontSizeSp.toDouble())
            o.put("sizeMultiplier", sp.sizeMultiplier.toDouble())
            o.put("baselineShift", sp.baselineShift.toDouble())
            o.put("letterSpacing", sp.letterSpacing.toDouble())
            if (sp.fontFamily != null) o.put("fontFamily", sp.fontFamily.name)
            o.put("fontAssetId", sp.fontAssetId)
            o.put("customFontPath", sp.customFontPath ?: "")
            if (sp.colorArgb != null) o.put("colorArgb", sp.colorArgb)
            o.put("isGradient", sp.isGradient)
            if (sp.gradientEndColorArgb != null) o.put("gradientEndColorArgb", sp.gradientEndColorArgb)
            if (sp.gradientEndColorHex != null) o.put("gradientEndColorHex", sp.gradientEndColorHex)
            o.put("gradientAngle", sp.gradientAngle.toDouble())
            o.put("isBold", sp.isBold)
            o.put("isItalic", sp.isItalic)
            o.put("isUnderlined", sp.isUnderlined)
            o.put("isStrikethrough", sp.isStrikethrough)
            o.put("isUppercase", sp.isUppercase)
            o.put("strokeWidth", sp.strokeWidth.toDouble())
            o.put("strokeColorArgb", sp.strokeColorArgb)
            o.put("glowRadius", sp.glowRadius.toDouble())
            o.put("glowColorArgb", sp.glowColorArgb)
            if (sp.bgHighlightColorArgb != null) o.put("bgHighlightColorArgb", sp.bgHighlightColorArgb)
            o.put("rotationZ", sp.rotationZ.toDouble())
            o.put("skewX", sp.skewX.toDouble())
            o.put("depth3d", sp.depth3d.toDouble())
            arr.put(o)
        }
        return arr
    }

    private fun decodeSpans(arr: JSONArray?): List<TextSpanStyleItem> {
        if (arr == null) return emptyList()
        val list = ArrayList<TextSpanStyleItem>(arr.length())
        for (i in 0 until arr.length()) {
            runCatching {
                val o = arr.getJSONObject(i)
                val fs = if (o.has("fontSizeSp")) o.optDouble("fontSizeSp", 36.0).toFloat() else null
                val fam = if (o.has("fontFamily")) {
                    runCatching { StudioFontFamily.valueOf(o.getString("fontFamily")) }.getOrNull()
                } else null
                val col = if (o.has("colorArgb")) o.optLong("colorArgb") else null
                val endCol = if (o.has("gradientEndColorArgb")) o.optLong("gradientEndColorArgb") else null
                val endHex = o.optString("gradientEndColorHex").takeIf { it.isNotBlank() }
                val bgCol = if (o.has("bgHighlightColorArgb")) o.optLong("bgHighlightColorArgb") else null
                list.add(
                    TextSpanStyleItem(
                        id = o.optString("id", "span_$i"),
                        start = o.optInt("start", 0).coerceAtLeast(0),
                        end = o.optInt("end", 1).coerceAtLeast(0),
                        fontSizeSp = fs,
                        sizeMultiplier = o.optDouble("sizeMultiplier", 1.0).toFloat(),
                        baselineShift = o.optDouble("baselineShift", 0.0).toFloat(),
                        letterSpacing = o.optDouble("letterSpacing", 0.0).toFloat(),
                        fontFamily = fam,
                        fontAssetId = o.optString("fontAssetId", ""),
                        customFontPath = o.optString("customFontPath").takeIf { it.isNotBlank() },
                        colorArgb = col,
                        isGradient = o.optBoolean("isGradient", false),
                        gradientEndColorArgb = endCol,
                        gradientEndColorHex = endHex,
                        gradientAngle = o.optDouble("gradientAngle", 0.0).toFloat(),
                        isBold = o.optBoolean("isBold", false),
                        isItalic = o.optBoolean("isItalic", false),
                        isUnderlined = o.optBoolean("isUnderlined", false),
                        isStrikethrough = o.optBoolean("isStrikethrough", false),
                        isUppercase = o.optBoolean("isUppercase", false),
                        strokeWidth = o.optDouble("strokeWidth", 0.0).toFloat(),
                        strokeColorArgb = o.optLong("strokeColorArgb", 0xFF000000L),
                        glowRadius = o.optDouble("glowRadius", 0.0).toFloat(),
                        glowColorArgb = o.optLong("glowColorArgb", 0xFF00E676L),
                        bgHighlightColorArgb = bgCol,
                        rotationZ = o.optDouble("rotationZ", 0.0).toFloat(),
                        skewX = o.optDouble("skewX", 0.0).toFloat(),
                        depth3d = o.optDouble("depth3d", 0.0).toFloat()
                    )
                )
            }
        }
        return list
    }

    private fun encodeImageAdjust(ia: ImageAdjustAndCropState): JSONObject {
        val o = JSONObject()
        o.put("brightness", ia.brightness.toDouble())
        o.put("contrast", ia.contrast.toDouble())
        o.put("saturation", ia.saturation.toDouble())
        o.put("tintColorArgb", ia.tintColorArgb)
        o.put("tintIntensity", ia.tintIntensity.toDouble())
        o.put("chromaKeyEnabled", ia.chromaKeyEnabled)
        o.put("chromaKeyColorArgb", ia.chromaKeyColorArgb)
        o.put("chromaKeyTolerance", ia.chromaKeyTolerance.toDouble())
        o.put("cropLeft", ia.cropLeft.toDouble())
        o.put("cropTop", ia.cropTop.toDouble())
        o.put("cropRight", ia.cropRight.toDouble())
        o.put("cropBottom", ia.cropBottom.toDouble())
        return o
    }

    private fun decodeImageAdjust(o: JSONObject?): ImageAdjustAndCropState {
        if (o == null) return ImageAdjustAndCropState()
        return ImageAdjustAndCropState(
            brightness = o.optDouble("brightness", 0.0).toFloat(),
            contrast = o.optDouble("contrast", 1.0).toFloat(),
            saturation = o.optDouble("saturation", 1.0).toFloat(),
            tintColorArgb = o.optLong("tintColorArgb", 0xFF00E676L),
            tintIntensity = o.optDouble("tintIntensity", 0.0).toFloat(),
            chromaKeyEnabled = o.optBoolean("chromaKeyEnabled", false),
            chromaKeyColorArgb = o.optLong("chromaKeyColorArgb", 0xFF00FF00L),
            chromaKeyTolerance = o.optDouble("chromaKeyTolerance", 0.25).toFloat(),
            cropLeft = o.optDouble("cropLeft", 0.0).toFloat(),
            cropTop = o.optDouble("cropTop", 0.0).toFloat(),
            cropRight = o.optDouble("cropRight", 0.0).toFloat(),
            cropBottom = o.optDouble("cropBottom", 0.0).toFloat()
        )
    }

    private fun decodeShapeParamsMap(obj: JSONObject?): Map<String, Float> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, Float>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optDouble(k, Double.NaN)
            if (!v.isNaN()) {
                out[k] = v.toFloat()
            }
        }
        return out
    }

    private fun encodePerspectiveState(p: PerspectiveState): JSONObject {
        val obj = JSONObject()
        obj.put("enabled", p.enabled)
        obj.put("perspectiveProjection", p.perspectiveProjection)
        obj.put("target", p.target.name)
        obj.put("repeatMode", p.repeatMode.name)
        obj.put("repeatX", p.repeatX)
        obj.put("repeatY", p.repeatY)
        obj.put("repeatXFloat", p.repeatXFloat.toDouble())
        obj.put("repeatYFloat", p.repeatYFloat.toDouble())
        obj.put("phaseX", p.phaseX.toDouble())
        obj.put("phaseY", p.phaseY.toDouble())
        obj.put("smoothInterpolation", p.smoothInterpolation)
        obj.put("tlX", p.topLeftOffset.x.toDouble())
        obj.put("tlY", p.topLeftOffset.y.toDouble())
        obj.put("trX", p.topRightOffset.x.toDouble())
        obj.put("trY", p.topRightOffset.y.toDouble())
        obj.put("brX", p.bottomRightOffset.x.toDouble())
        obj.put("brY", p.bottomRightOffset.y.toDouble())
        obj.put("blX", p.bottomLeftOffset.x.toDouble())
        obj.put("blY", p.bottomLeftOffset.y.toDouble())
        return obj
    }

    private fun decodePerspectiveState(obj: JSONObject?, defaultTarget: WarpTarget): PerspectiveState {
        if (obj == null) return PerspectiveState(target = defaultTarget)
        val rxInt = obj.optInt("repeatX", 1).coerceAtLeast(1)
        val ryInt = obj.optInt("repeatY", 1).coerceAtLeast(1)
        val rxFloat = obj.optDouble("repeatXFloat", rxInt.toDouble()).toFloat().coerceIn(0.01f, 100f)
        val ryFloat = obj.optDouble("repeatYFloat", ryInt.toDouble()).toFloat().coerceIn(0.01f, 100f)
        return PerspectiveState(
            enabled = obj.optBoolean("enabled", false),
            perspectiveProjection = obj.optBoolean("perspectiveProjection", true),
            target = runCatching { WarpTarget.valueOf(obj.optString("target", defaultTarget.name)) }.getOrDefault(defaultTarget),
            repeatMode = runCatching {
                PerspectiveRepeatMode.valueOf(obj.optString("repeatMode", PerspectiveRepeatMode.OFF.name))
            }.getOrDefault(PerspectiveRepeatMode.OFF),
            repeatX = rxInt,
            repeatY = ryInt,
            repeatXFloat = rxFloat,
            repeatYFloat = ryFloat,
            phaseX = obj.optDouble("phaseX", 0.0).toFloat(),
            phaseY = obj.optDouble("phaseY", 0.0).toFloat(),
            smoothInterpolation = obj.optBoolean("smoothInterpolation", true),
            topLeftOffset = Vec2(obj.optDouble("tlX", 0.0).toFloat(), obj.optDouble("tlY", 0.0).toFloat()),
            topRightOffset = Vec2(obj.optDouble("trX", 0.0).toFloat(), obj.optDouble("trY", 0.0).toFloat()),
            bottomRightOffset = Vec2(obj.optDouble("brX", 0.0).toFloat(), obj.optDouble("brY", 0.0).toFloat()),
            bottomLeftOffset = Vec2(obj.optDouble("blX", 0.0).toFloat(), obj.optDouble("blY", 0.0).toFloat())
        )
    }

    private fun encodeMeshState(m: MeshState): JSONObject {
        val obj = JSONObject()
        obj.put("enabled", m.enabled)
        obj.put("target", m.target.name)
        obj.put("drawOrder", m.drawOrder)
        obj.put("cols", m.cols)
        obj.put("rows", m.rows)
        obj.put("smoothness", m.smoothness.toDouble())
        obj.put("repeatEnabled", m.repeatEnabled)
        obj.put("repeatX", m.repeatX.toDouble())
        obj.put("repeatY", m.repeatY.toDouble())
        obj.put("phaseX", m.phaseX.toDouble())
        obj.put("phaseY", m.phaseY.toDouble())
        obj.put("smoothInterpolation", m.smoothInterpolation)
        val nodesObj = JSONObject()
        for ((k, v) in m.nodeOffsets) {
            val ptObj = JSONObject()
            ptObj.put("x", v.x.toDouble())
            ptObj.put("y", v.y.toDouble())
            nodesObj.put(k, ptObj)
        }
        obj.put("nodeOffsets", nodesObj)
        return obj
    }

    private fun decodeMeshState(obj: JSONObject?, defaultTarget: WarpTarget): MeshState {
        if (obj == null) return MeshState(target = defaultTarget)
        val offsets = LinkedHashMap<String, Vec2>()
        val nodesObj = obj.optJSONObject("nodeOffsets")
        if (nodesObj != null) {
            val keys = nodesObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val ptObj = nodesObj.optJSONObject(k)
                if (ptObj != null) {
                    offsets[k] = Vec2(
                        ptObj.optDouble("x", 0.0).toFloat(),
                        ptObj.optDouble("y", 0.0).toFloat()
                    )
                }
            }
        }
        return MeshState(
            enabled = obj.optBoolean("enabled", false),
            target = runCatching { WarpTarget.valueOf(obj.optString("target", defaultTarget.name)) }.getOrDefault(defaultTarget),
            drawOrder = obj.optInt("drawOrder", 1).coerceIn(1, 8),
            cols = obj.optInt("cols", 3).coerceIn(1, 16),
            rows = obj.optInt("rows", 3).coerceIn(1, 16),
            smoothness = obj.optDouble("smoothness", 100.0).toFloat().coerceIn(0f, 400f),
            repeatEnabled = obj.optBoolean("repeatEnabled", false),
            repeatX = obj.optDouble("repeatX", 1.0).toFloat().coerceIn(1f, 20f),
            repeatY = obj.optDouble("repeatY", 1.0).toFloat().coerceIn(1f, 20f),
            phaseX = obj.optDouble("phaseX", 0.0).toFloat(),
            phaseY = obj.optDouble("phaseY", 0.0).toFloat(),
            smoothInterpolation = obj.optBoolean("smoothInterpolation", true),
            nodeOffsets = offsets
        )
    }

    private fun encodeRulers(rulers: List<StudioRuler>): JSONArray {
        val arr = JSONArray()
        for (r in rulers) {
            val ro = JSONObject()
            ro.put("id", r.id)
            ro.put("type", r.type.name)
            ro.put("positionX", r.positionX.toDouble())
            ro.put("positionY", r.positionY.toDouble())
            ro.put("angleDegrees", r.angleDegrees.toDouble())
            ro.put("radiusX", r.radiusX.toDouble())
            ro.put("radiusY", r.radiusY.toDouble())
            ro.put("vp1X", r.vp1X.toDouble())
            ro.put("vp1Y", r.vp1Y.toDouble())
            ro.put("vp2X", r.vp2X.toDouble())
            ro.put("vp2Y", r.vp2Y.toDouble())
            ro.put("vp3X", r.vp3X.toDouble())
            ro.put("vp3Y", r.vp3Y.toDouble())
            ro.put("horizonY", r.horizonY.toDouble())
            ro.put("rayCount", r.rayCount)
            ro.put("isLocked", r.isLocked)
            ro.put("isSymmetryEnabled", r.isSymmetryEnabled)
            ro.put("colorArgb", r.colorArgb)
            arr.put(ro)
        }
        return arr
    }

    private fun decodeRulers(arr: JSONArray?): List<StudioRuler> {
        if (arr == null) return emptyList()
        val list = ArrayList<StudioRuler>(arr.length())
        for (i in 0 until arr.length()) {
            runCatching {
                val ro = arr.getJSONObject(i)
                list.add(
                    StudioRuler(
                        id = ro.optString("id", "ruler_$i"),
                        type = runCatching { RulerType.valueOf(ro.optString("type", "HORIZONTAL")) }.getOrDefault(RulerType.HORIZONTAL),
                        positionX = ro.optDouble("positionX", 540.0).toFloat(),
                        positionY = ro.optDouble("positionY", 675.0).toFloat(),
                        angleDegrees = ro.optDouble("angleDegrees", 0.0).toFloat(),
                        radiusX = ro.optDouble("radiusX", 220.0).toFloat(),
                        radiusY = ro.optDouble("radiusY", 160.0).toFloat(),
                        vp1X = ro.optDouble("vp1X", 540.0).toFloat(),
                        vp1Y = ro.optDouble("vp1Y", 400.0).toFloat(),
                        vp2X = ro.optDouble("vp2X", 930.0).toFloat(),
                        vp2Y = ro.optDouble("vp2Y", 400.0).toFloat(),
                        vp3X = ro.optDouble("vp3X", 540.0).toFloat(),
                        vp3Y = ro.optDouble("vp3Y", 950.0).toFloat(),
                        horizonY = ro.optDouble("horizonY", 400.0).toFloat(),
                        rayCount = ro.optInt("rayCount", 12),
                        isLocked = ro.optBoolean("isLocked", false),
                        isSymmetryEnabled = ro.optBoolean("isSymmetryEnabled", false),
                        colorArgb = ro.optLong("colorArgb", 0xFF00E5FFL)
                    )
                )
            }
        }
        return list
    }

    fun encodeArtboards(
        artboards: List<ArtboardModel>,
        includeInlineBackupDataUrls: Boolean = true
    ): String {
        val arr = JSONArray()
        for (ab in artboards) {
            val obj = JSONObject()
            obj.put("id", ab.id)
            obj.put("name", ab.name)
            obj.put("widthPx", ab.widthPx)
            obj.put("heightPx", ab.heightPx)
            obj.put("offsetX", ab.offsetX.toDouble())
            obj.put("offsetY", ab.offsetY.toDouble())
            obj.put("spacingMarginPx", ab.spacingMarginPx)
            obj.put("placementDirection", ab.placementDirection.name)
            obj.put("backgroundColorArgb", ab.backgroundColorArgb)
            obj.put("perspectiveJson", encodePerspectiveState(ab.perspective))
            obj.put("meshJson", encodeMeshState(ab.mesh))
            obj.put("rulersJson", encodeRulers(ab.rulers))
            obj.put("layersJson", encodeLayers(ab.layers, includeInlineBackupDataUrls = includeInlineBackupDataUrls))
            arr.put(obj)
        }
        return arr.toString()
    }

    fun encodeNotes(notes: List<StudioNoteItem>): JSONArray {
        val arr = JSONArray()
        for (n in notes) {
            val o = JSONObject()
            o.put("id", n.id)
            o.put("title", n.title)
            o.put("content", n.content)
            o.put("updatedAt", n.updatedAt)
            arr.put(o)
        }
        return arr
    }

    fun decodeNotes(arr: JSONArray?): List<StudioNoteItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<StudioNoteItem>(arr.length())
        for (i in 0 until arr.length()) {
            runCatching {
                val o = arr.getJSONObject(i)
                out.add(
                    StudioNoteItem(
                        id = o.optString("id", "note_${i + 1}"),
                        title = o.optString("title", "Note ${i + 1}"),
                        content = o.optString("content", ""),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
            }
        }
        return out
    }

    fun encodeStringList(items: List<String>): JSONArray {
        val arr = JSONArray()
        for (s in items) {
            arr.put(s)
        }
        return arr
    }

    fun decodeStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "")
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }

    fun decodeArtboards(rawJson: String, fallbackW: Int, fallbackH: Int): List<ArtboardModel> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                val nativeAbStr = root.optString("nativeArtboardsJson", "")
                if (nativeAbStr.isNotBlank()) {
                    return@runCatching decodeArtboards(nativeAbStr, fallbackW, fallbackH)
                }
                val parsedDoc = com.zenith.studio.domain.serialization.ZenithProjectParser.parseZenithJson(
                    trimmed,
                    StudioDocument(
                        config = CanvasConfig(widthPx = fallbackW, heightPx = fallbackH),
                        artboards = listOf(ArtboardModel(widthPx = fallbackW, heightPx = fallbackH))
                    )
                )
                if (parsedDoc != null && parsedDoc.artboards.isNotEmpty()) {
                    return@runCatching parsedDoc.artboards
                }
            }
            if (trimmed.startsWith("[") && trimmed.contains("\"layersJson\"")) {
                val arr = JSONArray(trimmed)
                val out = mutableListOf<ArtboardModel>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val w = o.optInt("widthPx", fallbackW).coerceAtLeast(64)
                    val h = o.optInt("heightPx", fallbackH).coerceAtLeast(64)
                    val layersRaw = o.optString("layersJson", "[]")
                    out.add(
                        ArtboardModel(
                            id = o.optString("id", "artboard_${i + 1}"),
                            name = o.optString("name", "ARTBOARD ${i + 1}"),
                            widthPx = w,
                            heightPx = h,
                            offsetX = o.optDouble("offsetX", 0.0).toFloat(),
                            offsetY = o.optDouble("offsetY", 0.0).toFloat(),
                            spacingMarginPx = o.optInt("spacingMarginPx", 100),
                            placementDirection = runCatching {
                                ArtboardPlacementDirection.valueOf(o.optString("placementDirection", "RIGHT"))
                            }.getOrDefault(ArtboardPlacementDirection.RIGHT),
                            backgroundColorArgb = o.optLong("backgroundColorArgb", 0xFFFFFFFFL),
                            perspective = decodePerspectiveState(o.optJSONObject("perspectiveJson"), WarpTarget.CANVAS),
                            mesh = decodeMeshState(o.optJSONObject("meshJson"), WarpTarget.CANVAS),
                            rulers = decodeRulers(o.optJSONArray("rulersJson")),
                            layers = decodeLayers(layersRaw)
                        )
                    )
                }
                out
            } else {
                listOf(
                    ArtboardModel(
                        id = "artboard_1",
                        name = "ARTBOARD 1",
                        widthPx = fallbackW.coerceAtLeast(64),
                        heightPx = fallbackH.coerceAtLeast(64),
                        layers = decodeLayers(trimmed)
                    )
                )
            }
        }.getOrDefault(emptyList())
    }
}

