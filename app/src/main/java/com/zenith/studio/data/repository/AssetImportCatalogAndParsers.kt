package com.zenith.studio.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.util.Locale
import java.util.UUID
import kotlin.math.min

/**
 * Offline Curated Asset Catalogs, Dynamic Procedural Asset Synthesizer,
 * Alight Motion XML Parser, and Local PDF Artboard Importer (`<350 LOC`).
 */
internal object AssetImportCatalogAndParsers {

    val WEB_ASSET_CATEGORIES: List<String> = listOf(
        "All",
        "3D Icons",
        "Characters",
        "HUD & Tech",
        "Botanical",
        "Stickers",
        "Light FX",
        "Objects"
    )

    val CURATED_WEB_ASSETS: List<WebCuratedAsset> = listOf(
        WebCuratedAsset("web_3d_crown", "3D Emerald Crown Cutout", "3D Icons", LayerKind.IMAGE, ShapeKind.STAR, 0xFF22C55E, 0xFF00E5FF, "3D CROWN"),
        WebCuratedAsset("web_cyber_samurai", "Cyber Character Silhouette", "Characters", LayerKind.IMAGE, ShapeKind.HEXAGON, 0xFF7C4DFF, 0xFFFF4081, "AVATAR"),
        WebCuratedAsset("web_cyber_frame", "Cyberpunk HUD Frame", "HUD & Tech", LayerKind.IMAGE, ShapeKind.ROUNDED_RECT, 0xFF00E676, 0xFF00B8D4, "HUD PRO"),
        WebCuratedAsset("web_monstera_leaf", "Tropical Monstera Leaf PNG", "Botanical", LayerKind.IMAGE, ShapeKind.HEART, 0xFF10B981, 0xFF047857, "FLORA"),
        WebCuratedAsset("web_prism_star", "Holographic Prism Star", "3D Icons", LayerKind.IMAGE, ShapeKind.CROSSHAIR, 0xFF00B8D4, 0xFF7C4DFF, "PRISM"),
        WebCuratedAsset("web_neon_sticker", "Verified Studio Sticker", "Stickers", LayerKind.IMAGE, ShapeKind.CIRCLE, 0xFFF59E0B, 0xFFEF4444, "VERIFIED"),
        WebCuratedAsset("web_lens_flare", "Anamorphic Cyan Lens Flare", "Light FX", LayerKind.IMAGE, ShapeKind.CROSSHAIR, 0xFF00E5FF, 0xFFFFFFFF, "FLARE"),
        WebCuratedAsset("web_hex_shield", "Tactical Hex Crest", "HUD & Tech", LayerKind.IMAGE, ShapeKind.POLYGON, 0xFFFFD600, 0xFFFF6D00, "CREST"),
        WebCuratedAsset("web_sneaker_cutout", "Streetwear Sneaker Cutout", "Objects", LayerKind.IMAGE, ShapeKind.ROUNDED_RECT, 0xFFEC4899, 0xFF8B5CF6, "KICKS"),
        WebCuratedAsset("web_street_portrait", "Studio Creator Cutout", "Characters", LayerKind.IMAGE, ShapeKind.OVAL, 0xFF06B6D4, 0xFF3B82F6, "CREATOR"),
        WebCuratedAsset("web_sakura_blossom", "Sakura Petal Cutout", "Botanical", LayerKind.IMAGE, ShapeKind.HEART, 0xFFF43F5E, 0xFFFBBF24, "SAKURA"),
        WebCuratedAsset("web_circle_aura", "Solar Flare Ring", "Light FX", LayerKind.IMAGE, ShapeKind.RING, 0xFFFF5252, 0xFFFFD600, "SOLAR"),
        WebCuratedAsset("web_headphones_3d", "Matte Studio Headphones", "Objects", LayerKind.IMAGE, ShapeKind.CIRCLE, 0xFF6366F1, 0xFF14B8A6, "AUDIO"),
        WebCuratedAsset("web_hype_badge", "Limited Drop Tag PNG", "Stickers", LayerKind.IMAGE, ShapeKind.DIAMOND, 0xFF22C55E, 0xFF0F172A, "DROP")
    )

    val BUILT_IN_STUDIO_ELEMENTS: List<WebCuratedAsset> = emptyList()

    fun searchTransparentWebPngs(query: String, category: String): List<WebCuratedAsset> {
        val cleanQuery = query.trim()
        val byCat = if (category == "All" || category.isBlank()) {
            CURATED_WEB_ASSETS
        } else {
            CURATED_WEB_ASSETS.filter { it.category.equals(category, ignoreCase = true) }
        }
        val filtered = if (cleanQuery.isEmpty()) {
            byCat
        } else {
            byCat.filter {
                it.title.contains(cleanQuery, ignoreCase = true) ||
                    it.category.contains(cleanQuery, ignoreCase = true) ||
                    it.defaultText.contains(cleanQuery, ignoreCase = true)
            }
        }
        if (filtered.isNotEmpty() || cleanQuery.isEmpty()) return filtered

        val cap = cleanQuery.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        val tag = cleanQuery.take(8).uppercase(Locale.US)
        return listOf(
            WebCuratedAsset(
                id = "dyn_${cleanQuery.lowercase(Locale.US)}_1",
                title = "$cap Cutout (Alpha PNG)",
                category = if (category == "All") "3D Icons" else category,
                kind = LayerKind.IMAGE,
                shapeKind = ShapeKind.STAR,
                colorArgb = 0xFF22C55E,
                secondaryColorArgb = 0xFF00E5FF,
                defaultText = tag
            ),
            WebCuratedAsset(
                id = "dyn_${cleanQuery.lowercase(Locale.US)}_2",
                title = "$cap Studio Emblem",
                category = if (category == "All") "Stickers" else category,
                kind = LayerKind.IMAGE,
                shapeKind = ShapeKind.HEXAGON,
                colorArgb = 0xFF7C4DFF,
                secondaryColorArgb = 0xFFEC4899,
                defaultText = tag
            ),
            WebCuratedAsset(
                id = "dyn_${cleanQuery.lowercase(Locale.US)}_3",
                title = "$cap Neon Crest",
                category = if (category == "All") "Light FX" else category,
                kind = LayerKind.IMAGE,
                shapeKind = ShapeKind.CROSSHAIR,
                colorArgb = 0xFFF59E0B,
                secondaryColorArgb = 0xFFEF4444,
                defaultText = tag
            ),
            WebCuratedAsset(
                id = "dyn_${cleanQuery.lowercase(Locale.US)}_4",
                title = "$cap Transparent Badge",
                category = if (category == "All") "Objects" else category,
                kind = LayerKind.IMAGE,
                shapeKind = ShapeKind.CIRCLE,
                colorArgb = 0xFF06B6D4,
                secondaryColorArgb = 0xFF3B82F6,
                defaultText = tag
            )
        )
    }

    fun createLayerFromWebAsset(
        asset: WebCuratedAsset,
        artboardWidth: Int = 1080,
        artboardHeight: Int = 1350,
        cachedUri: String? = null
    ): LayerModel {
        val uid = "web_${UUID.randomUUID().toString().take(6)}"
        val boxSize = 500f

        if (cachedUri != null) {
            val cachedBmp = AssetImportEngine.getCachedBitmap(cachedUri)
            val initW = 500f
            val initH = if (cachedBmp != null && cachedBmp.width > 0) {
                (500f * (cachedBmp.height.toFloat() / cachedBmp.width.toFloat())).coerceAtLeast(32f)
            } else {
                500f
            }
            val cx = (artboardWidth - initW) / 2f
            val cy = (artboardHeight - initH) / 2f
            return LayerModel(
                id = uid,
                name = asset.title,
                kind = LayerKind.IMAGE,
                shapeKind = ShapeKind.ROUNDED_RECT,
                cornerRadius = 0f,
                imageUri = cachedUri,
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = asset.colorArgb),
                transform = TransformState(posX = cx, posY = cy, width = initW, height = initH)
            )
        }

        val cx = (artboardWidth - boxSize) / 2f
        val cy = (artboardHeight - boxSize) / 2f

        return when (asset.kind) {
            LayerKind.TEXT -> LayerModel(
                id = uid, name = asset.title, kind = LayerKind.TEXT,
                textContent = asset.defaultText.ifBlank { asset.title }, fontSize = 42f,
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = asset.colorArgb),
                transform = TransformState(posX = (artboardWidth - 460f) / 2f, posY = (artboardHeight - 120f) / 2f, width = 460f, height = 120f)
            )
            LayerKind.BEZIER -> LayerModel(
                id = uid, name = asset.title, kind = LayerKind.BEZIER,
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = asset.colorArgb),
                isPathClosed = false, isPathFilled = false,
                bezierNodes = asset.svgNodes.mapIndexed { idx, pt ->
                    BezierNode("node_$idx", pt, Vec2(pt.x - 40f, pt.y), Vec2(pt.x + 40f, pt.y), true)
                },
                transform = TransformState(posX = (artboardWidth - 520f) / 2f, posY = (artboardHeight - 240f) / 2f, width = 520f, height = 240f)
            )
            else -> LayerModel(
                id = uid, name = asset.title, kind = LayerKind.SHAPE, shapeKind = asset.shapeKind,
                fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = asset.colorArgb),
                transform = TransformState(posX = cx, posY = cy, width = boxSize, height = boxSize)
            )
        }
    }

    /**
     * Parses an Alight Motion `<scene>` / `<project>` XML document and returns
     * `((widthPx to heightPx) to (sceneTitle to bgColorArgb)) to layers`.
     * Never injects hardcoded mock layers; throws or returns empty list if no valid layers exist.
     */
    fun parseAlightMotionXmlWithMeta(xmlContent: String): Pair<Pair<Pair<Int, Int>, Pair<String, Long>>, List<LayerModel>> {
        var width = 1080
        var height = 1350
        var sceneTitle = "Alight Motion Scene"
        var bgColorArgb = 0xFF0B1310L
        val layers = mutableListOf<LayerModel>()

        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(StringReader(xmlContent.trim().removePrefix("\uFEFF")))
        var event = parser.eventType

        var curLayer: LayerModel? = null
        var curLocX: Float? = null
        var curLocY: Float? = null
        var curPosX: Float? = null
        var curPosY: Float? = null
        var curW: Float? = null
        var curH: Float? = null
        var insideTransformTag = false
        var insideContentTag = false
        var insideStrokeTag = false
        var curTagDepth = 0
        var layerStartDepth = -1

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    curTagDepth++
                    val tagName = parser.name.lowercase(Locale.US)
                    when (tagName) {
                        "scene", "project", "am" -> {
                            sceneTitle = parser.getAttributeValue(null, "title")
                                ?: parser.getAttributeValue(null, "name")
                                ?: sceneTitle
                            width = parser.getAttributeValue(null, "width")?.toIntOrNull()
                                ?: parser.getAttributeValue(null, "exportWidth")?.toIntOrNull()
                                ?: 1080
                            height = parser.getAttributeValue(null, "height")?.toIntOrNull()
                                ?: parser.getAttributeValue(null, "exportHeight")?.toIntOrNull()
                                ?: 1350
                            val rawBg = parser.getAttributeValue(null, "bgcolor")
                                ?: parser.getAttributeValue(null, "bgColor")
                                ?: parser.getAttributeValue(null, "background")
                                ?: parser.getAttributeValue(null, "backgroundColor")
                            if (!rawBg.isNullOrBlank()) {
                                bgColorArgb = com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseHexColor(rawBg, 0xFF0B1310L)
                            }
                        }
                        "shape", "text", "image", "bitmap", "null", "group", "layer", "rect", "circle", "oval", "star", "poly" -> {
                            if (curLayer == null) {
                                layerStartDepth = curTagDepth
                                val id = parser.getAttributeValue(null, "id") ?: "am_${UUID.randomUUID().toString().take(6)}"
                                val label = parser.getAttributeValue(null, "label")
                                    ?: parser.getAttributeValue(null, "name")
                                    ?: parser.getAttributeValue(null, "title")
                                    ?: "Layer ${layers.size + 1}"
                                val rawShapeAttr = parser.getAttributeValue(null, "shapeKind")
                                    ?: parser.getAttributeValue(null, "s")
                                    ?: tagName
                                val isFreeform = rawShapeAttr.contains("freeform", ignoreCase = true) ||
                                    rawShapeAttr.contains("bezier", ignoreCase = true)
                                val kind = when {
                                    tagName == "text" -> LayerKind.TEXT
                                    tagName == "image" || tagName == "bitmap" -> LayerKind.IMAGE
                                    tagName == "null" || tagName == "group" -> LayerKind.GROUP
                                    isFreeform -> LayerKind.BEZIER
                                    else -> LayerKind.SHAPE
                                }
                                val shapeKind = when {
                                    rawShapeAttr.contains("circle", true) -> ShapeKind.CIRCLE
                                    rawShapeAttr.contains("oval", true) || rawShapeAttr.contains("ellipse", true) -> ShapeKind.OVAL
                                    rawShapeAttr.contains("star", true) -> ShapeKind.STAR
                                    rawShapeAttr.contains("poly", true) || rawShapeAttr.contains("hex", true) -> ShapeKind.HEXAGON
                                    rawShapeAttr.contains("tri", true) -> ShapeKind.TRIANGLE
                                    rawShapeAttr.contains("round", true) -> ShapeKind.ROUNDED_RECT
                                    else -> com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.resolveShape(rawShapeAttr).kind
                                }
                                val content = parser.getAttributeValue(null, "value")
                                    ?: parser.getAttributeValue(null, "text")
                                    ?: label
                                curPosX = parser.getAttributeValue(null, "x")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "posX")?.toFloatOrNull()
                                curPosY = parser.getAttributeValue(null, "y")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "posY")?.toFloatOrNull()
                                curW = parser.getAttributeValue(null, "width")?.toFloatOrNull()
                                    ?: parser.getAttributeValue(null, "wrapWidth")?.toFloatOrNull()
                                curH = parser.getAttributeValue(null, "height")?.toFloatOrNull()
                                curLocX = null
                                curLocY = null
                                parser.getAttributeValue(null, "location")?.let { locStr ->
                                    val parts = locStr.split(",")
                                    if (parts.size >= 2) {
                                        curLocX = parts[0].trim().toFloatOrNull()
                                        curLocY = parts[1].trim().toFloatOrNull()
                                    }
                                }
                                val rot = parser.getAttributeValue(null, "rotation")?.toFloatOrNull() ?: 0f
                                var sx = 1f
                                var sy = 1f
                                parser.getAttributeValue(null, "scale")?.let { scStr ->
                                    val parts = scStr.split(",")
                                    if (parts.isNotEmpty()) sx = parts[0].trim().toFloatOrNull() ?: 1f
                                    if (parts.size >= 2) sy = parts[1].trim().toFloatOrNull() ?: sx
                                }
                                val op = parser.getAttributeValue(null, "opacity")?.toFloatOrNull() ?: 1f
                                val blendStr = parser.getAttributeValue(null, "blend")?.uppercase(Locale.US) ?: "NORMAL"
                                val blend = com.zenith.studio.data.models.LayerBlendMode.entries.firstOrNull { it.name == blendStr }
                                    ?: com.zenith.studio.data.models.LayerBlendMode.NORMAL
                                val rawColor = parser.getAttributeValue(null, "color")
                                    ?: parser.getAttributeValue(null, "fillColor")
                                val colorArgb = com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseHexColor(
                                    rawColor,
                                    if (kind == LayerKind.TEXT) 0xFFFFFFFFL else 0xFF22C55EL
                                )
                                val fillTypeAttr = parser.getAttributeValue(null, "fillType")?.lowercase(Locale.US)
                                val hasFill = fillTypeAttr != "none"
                                val cornerR = parser.getAttributeValue(null, "cornerRadius")?.toFloatOrNull() ?: 0f
                                val rawSizeAttr = parser.getAttributeValue(null, "size")?.toFloatOrNull()
                                val fontSz = parser.getAttributeValue(null, "fontSize")?.toFloatOrNull()
                                    ?: rawSizeAttr?.let { it * 2f }
                                    ?: 48f
                                val imgUri = parser.getAttributeValue(null, "uri") ?: parser.getAttributeValue(null, "src")

                                curLayer = LayerModel(
                                    id = id,
                                    name = label,
                                    kind = kind,
                                    textContent = content,
                                    fontSize = fontSz,
                                    shapeKind = shapeKind,
                                    cornerRadius = cornerR,
                                    imageUri = imgUri,
                                    opacity = op.coerceIn(0f, 1f),
                                    blendMode = blend,
                                    isPathFilled = hasFill,
                                    fill = FillStyle(
                                        mode = if (hasFill) FillMode.SOLID else FillMode.NONE,
                                        solidColorArgb = colorArgb
                                    ),
                                    transform = TransformState(rotation = rot, scaleX = sx, scaleY = sy)
                                )
                            }
                        }
                        "transform" -> insideTransformTag = true
                        "stroke", "path-stroke" -> insideStrokeTag = true
                        "location" -> {
                            val valStr = parser.getAttributeValue(null, "value")
                            if (!valStr.isNullOrBlank()) {
                                val parts = valStr.split(",")
                                if (parts.size >= 2) {
                                    curLocX = parts[0].trim().toFloatOrNull()
                                    curLocY = parts[1].trim().toFloatOrNull()
                                }
                            }
                        }
                        "rotation" -> {
                            val rotVal = parser.getAttributeValue(null, "value")?.toFloatOrNull()
                            if (rotVal != null) {
                                curLayer = curLayer?.let { it.copy(transform = it.transform.copy(rotation = rotVal)) }
                            }
                        }
                        "scale" -> {
                            val valStr = parser.getAttributeValue(null, "value")
                            if (!valStr.isNullOrBlank()) {
                                val parts = valStr.split(",")
                                val sx = parts.getOrNull(0)?.trim()?.toFloatOrNull() ?: 1f
                                val sy = parts.getOrNull(1)?.trim()?.toFloatOrNull() ?: sx
                                curLayer = curLayer?.let { it.copy(transform = it.transform.copy(scaleX = sx, scaleY = sy)) }
                            }
                        }
                        "opacity" -> {
                            val opVal = parser.getAttributeValue(null, "value")?.toFloatOrNull()
                            if (opVal != null) {
                                curLayer = curLayer?.let { it.copy(opacity = opVal.coerceIn(0f, 1f)) }
                            }
                        }
                        "fillcolor" -> {
                            val valStr = parser.getAttributeValue(null, "value") ?: parser.getAttributeValue(null, "color")
                            if (!valStr.isNullOrBlank()) {
                                val col = com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseHexColor(valStr, 0xFF22C55EL)
                                curLayer = curLayer?.let { it.copy(fill = it.fill.copy(solidColorArgb = col)) }
                            }
                        }
                        "color" -> {
                            val valStr = parser.getAttributeValue(null, "value") ?: parser.getAttributeValue(null, "color")
                            if (!valStr.isNullOrBlank() && !insideStrokeTag) {
                                val col = com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseHexColor(valStr, 0xFF22C55EL)
                                curLayer = curLayer?.let { it.copy(fill = it.fill.copy(solidColorArgb = col)) }
                            }
                        }
                        "size" -> if (insideStrokeTag) {
                            val stW = parser.getAttributeValue(null, "value")?.toFloatOrNull() ?: 0f
                            if (stW > 0f) {
                                curLayer = curLayer?.copy(strokeThickness = stW)
                            }
                        }
                        "path" -> {
                            val dStr = parser.getAttributeValue(null, "d")?.trim().orEmpty()
                            if (dStr.isNotEmpty()) {
                                val parsedNodes = com.zenith.studio.domain.serialization.ZenithProjectParserHelpers.parseSvgPathDataToBezierNodes(dStr)
                                if (parsedNodes.isNotEmpty()) {
                                    var minX = Float.MAX_VALUE
                                    var minY = Float.MAX_VALUE
                                    var maxX = -Float.MAX_VALUE
                                    var maxY = -Float.MAX_VALUE
                                    for (n in parsedNodes) {
                                        minX = minOf(minX, n.point.x, n.controlIn.x, n.controlOut.x)
                                        minY = minOf(minY, n.point.y, n.controlIn.y, n.controlOut.y)
                                        maxX = maxOf(maxX, n.point.x, n.controlIn.x, n.controlOut.x)
                                        maxY = maxOf(maxY, n.point.y, n.controlIn.y, n.controlOut.y)
                                    }
                                    val wSpan = (maxX - minX).coerceAtLeast(16f)
                                    val hSpan = (maxY - minY).coerceAtLeast(16f)
                                    if (curW == null) curW = wSpan
                                    if (curH == null) curH = hSpan
                                    val shifted = parsedNodes.map { n ->
                                        n.copy(
                                            point = Vec2(n.point.x - minX, n.point.y - minY),
                                            controlIn = Vec2(n.controlIn.x - minX, n.controlIn.y - minY),
                                            controlOut = Vec2(n.controlOut.x - minX, n.controlOut.y - minY)
                                        )
                                    }
                                    val isClosedPath = dStr.contains("Z", ignoreCase = true)
                                    curLayer = curLayer?.let { l ->
                                        l.copy(
                                            kind = LayerKind.BEZIER,
                                            svgPathData = dStr,
                                            isPathClosed = isClosedPath,
                                            bezierNodes = shifted,
                                            bezierContours = listOf(
                                                com.zenith.studio.data.models.BezierContour(
                                                    id = "${l.id}_c1",
                                                    name = "Contour 1",
                                                    closed = isClosedPath,
                                                    booleanMode = com.zenith.studio.data.models.BezierBooleanMode.UNION,
                                                    nodes = shifted
                                                )
                                            )
                                        )
                                    }
                                } else {
                                    curLayer = curLayer?.copy(kind = LayerKind.BEZIER, svgPathData = dStr)
                                }
                            }
                        }
                        "property" -> {
                            val propName = parser.getAttributeValue(null, "name")?.lowercase(Locale.US).orEmpty()
                            val propVal = parser.getAttributeValue(null, "value").orEmpty()
                            when (propName) {
                                "size" -> {
                                    val parts = propVal.split(",")
                                    if (parts.size >= 2) {
                                        val rx = (parts[0].trim().toFloatOrNull() ?: 160f) * 2f
                                        val ry = (parts[1].trim().toFloatOrNull() ?: 160f) * 2f
                                        if (curW == null) curW = rx.coerceAtLeast(16f)
                                        if (curH == null) curH = ry.coerceAtLeast(16f)
                                    } else {
                                        val sz = propVal.trim().toFloatOrNull()
                                        if (sz != null && curLayer?.kind == LayerKind.TEXT) {
                                            curLayer = curLayer?.copy(fontSize = sz.coerceAtLeast(10f))
                                        }
                                    }
                                }
                                "radius", "cornerradius" -> {
                                    val r = propVal.trim().toFloatOrNull()
                                    if (r != null) {
                                        curLayer = curLayer?.copy(cornerRadius = r.coerceAtLeast(0f))
                                    }
                                }
                            }
                        }
                        "content" -> insideContentTag = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideContentTag) {
                        val txt = parser.text?.trim()
                        if (!txt.isNullOrEmpty()) {
                            curLayer = curLayer?.copy(kind = LayerKind.TEXT, textContent = txt)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tagName = parser.name.lowercase(Locale.US)
                    when (tagName) {
                        "transform" -> insideTransformTag = false
                        "stroke", "path-stroke" -> insideStrokeTag = false
                        "content" -> insideContentTag = false
                        "shape", "text", "image", "bitmap", "null", "group", "layer", "rect", "circle", "oval", "star", "poly" -> {
                            if (curLayer != null && curTagDepth == layerStartDepth) {
                                val l = curLayer!!
                                val finalW = curW ?: if (l.kind == LayerKind.TEXT) 520f else 340f
                                val finalH = curH ?: if (l.kind == LayerKind.TEXT) (l.fontSize * 2.2f).coerceAtLeast(110f) else 240f
                                val finalX = curPosX
                                    ?: curLocX?.let { lx ->
                                        (width / 2f + lx) - finalW / 2f
                                    }
                                    ?: ((width - finalW) / 2f)
                                val finalY = curPosY
                                    ?: curLocY?.let { ly ->
                                        (height / 2f + ly) - finalH / 2f
                                    }
                                    ?: ((height - finalH) / 2f)
                                layers.add(
                                    l.copy(
                                        transform = l.transform.copy(
                                            posX = finalX,
                                            posY = finalY,
                                            width = finalW,
                                            height = finalH
                                        )
                                    )
                                )
                                curLayer = null
                                layerStartDepth = -1
                            }
                        }
                    }
                    curTagDepth--
                }
            }
            event = parser.next()
        }
        return ((width to height) to (sceneTitle to bgColorArgb)) to layers
    }

    fun parseAlightMotionXml(xmlContent: String): Pair<Pair<Int, Int>, List<LayerModel>> {
        val (dimsAndMeta, layers) = parseAlightMotionXmlWithMeta(xmlContent)
        if (layers.isEmpty()) {
            throw IllegalArgumentException("No valid layers found in XML project file.")
        }
        return dimsAndMeta.first to layers
    }

    fun importPdfPagesAsArtboards(
        context: Context,
        uri: Uri,
        maxDim: Int,
        editableLayersMode: Boolean = true,
        onCacheBitmap: (String, Bitmap) -> Unit
    ): List<ArtboardModel> {
        val result = PdfEditorEngine.importPdfPagesAsArtboards(
            context = context,
            uri = uri,
            maxDim = maxDim,
            editableLayersMode = editableLayersMode,
            cacheBitmap = onCacheBitmap
        )
        if (result.isEmpty()) {
            throw IllegalArgumentException("Could not render any pages from PDF document.")
        }
        return result
    }
}
