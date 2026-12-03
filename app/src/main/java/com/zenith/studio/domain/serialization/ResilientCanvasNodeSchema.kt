package com.zenith.studio.domain.serialization

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import java.util.Locale
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Hybrid JSON Canvas + Excalidraw v2 Node/Edge Graph Schema with Resilient Polymorphic
 * Deserialization and Narrow-Width Rounded-Corner Geometry Correction.
 */
sealed class CanvasNode {
    abstract val id: String
    abstract val x: Float
    abstract val y: Float
    abstract val width: Float
    abstract val height: Float
    abstract val rotation: Float

    data class TextNode(
        override val id: String,
        override val x: Float = 0f,
        override val y: Float = 0f,
        override val width: Float = 320f,
        override val height: Float = 120f,
        override val rotation: Float = 0f,
        val text: String = "",
        val fontSize: Float = 42f,
        val fontFamily: String = "SANS_SERIF",
        val colorHex: String = "#FFFFFF"
    ) : CanvasNode()

    data class ShapeNode(
        override val id: String,
        override val x: Float = 0f,
        override val y: Float = 0f,
        override val width: Float = 240f,
        override val height: Float = 240f,
        override val rotation: Float = 0f,
        val shapeKind: String = "RECTANGLE",
        val cornerRadius: Float = 16f,
        val colorHex: String = "#3B82F6",
        val strokeWidth: Float = 0f
    ) : CanvasNode()

    data class ImageNode(
        override val id: String,
        override val x: Float = 0f,
        override val y: Float = 0f,
        override val width: Float = 400f,
        override val height: Float = 400f,
        override val rotation: Float = 0f,
        val fileId: String = "",
        val assetPath: String = "",
        val imageUri: String = "",
        val cornerRadius: Float = 0f
    ) : CanvasNode()

    data class GroupNode(
        override val id: String,
        override val x: Float = 0f,
        override val y: Float = 0f,
        override val width: Float = 500f,
        override val height: Float = 500f,
        override val rotation: Float = 0f,
        val label: String = "Group",
        val children: List<CanvasNode> = emptyList()
    ) : CanvasNode()

    data class UnknownNode(
        override val id: String = "unknown",
        override val x: Float = 0f,
        override val y: Float = 0f,
        override val width: Float = 100f,
        override val height: Float = 100f,
        override val rotation: Float = 0f,
        val rawType: String = "unknown"
    ) : CanvasNode()
}

data class CanvasEdge(
    val id: String,
    val fromNode: String,
    val fromSide: String = "right",
    val toNode: String,
    val toSide: String = "left",
    val label: String = "",
    val colorHex: String = "#00E676"
)

data class ExternalAssetEntry(
    val fileId: String,
    val assetPath: String,
    val mimeType: String = "image/webp",
    val sha256: String = "",
    val width: Int = 0,
    val height: Int = 0
)

data class HybridCanvasDocument(
    val schemaVersion: String = "zenith-hybrid-canvas-2.0",
    val excalidrawVersion: Int = 2,
    val title: String = "Zenith Design",
    val widthPx: Int = 1080,
    val heightPx: Int = 1080,
    val nodes: List<CanvasNode> = emptyList(),
    val edges: List<CanvasEdge> = emptyList(),
    val files: Map<String, ExternalAssetEntry> = emptyMap()
)

/**
 * Tolerant Polymorphic Deserializer for [CanvasNode].
 * Inspects the JSON object's `"type"` discriminator first, and if missing or non-standard
 * (common in LLM-generated JSON), falls back to structural property inspection:
 * - `"text" in jsonObject` -> [CanvasNode.TextNode]
 * - `"imageUri" in jsonObject || "fileId" in jsonObject || "assetPath" in jsonObject` -> [CanvasNode.ImageNode]
 * - `"children" in jsonObject` -> [CanvasNode.GroupNode]
 * - `"shapeKind" in jsonObject || "cornerRadius" in jsonObject` -> [CanvasNode.ShapeNode]
 * - Otherwise -> [CanvasNode.UnknownNode]
 */
object ResilientCanvasNodeSerializer {

    fun deserializeNodeFromMap(fields: Map<String, Any?>): CanvasNode {
        val id = (fields["id"] as? String)?.ifBlank { null } ?: "node_${fields.hashCode().toUInt()}"
        val x = toFloat(fields["x"], 0f)
        val y = toFloat(fields["y"], 0f)
        val width = toFloat(fields["width"], 240f).coerceAtLeast(1f)
        val height = toFloat(fields["height"], 240f).coerceAtLeast(1f)
        val rotation = toFloat(fields["rotation"] ?: fields["angle"], 0f)
        val typeAttr = (fields["type"] as? String)?.trim()?.lowercase(Locale.US)

        return when {
            typeAttr == "text" || (typeAttr == null && ("text" in fields || "content" in fields)) -> {
                CanvasNode.TextNode(
                    id = id,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    rotation = rotation,
                    text = (fields["text"] as? String) ?: (fields["content"] as? String) ?: "",
                    fontSize = toFloat(fields["fontSize"], 42f),
                    fontFamily = (fields["fontFamily"] as? String) ?: "SANS_SERIF",
                    colorHex = (fields["color"] as? String) ?: (fields["colorHex"] as? String) ?: "#FFFFFF"
                )
            }
            typeAttr == "image" || typeAttr == "raster" || typeAttr == "file" ||
                (typeAttr == null && ("imageUri" in fields || "fileId" in fields || "assetPath" in fields)) -> {
                val rawAssetPath = (fields["assetPath"] as? String) ?: (fields["file"] as? String) ?: ""
                val rawUri = (fields["imageUri"] as? String) ?: ""
                // Reject inline data:image/...;base64 strings to enforce externalized binary assets
                val sanitizedUri = if (rawUri.startsWith("data:", ignoreCase = true)) "" else rawUri
                CanvasNode.ImageNode(
                    id = id,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    rotation = rotation,
                    fileId = (fields["fileId"] as? String) ?: id,
                    assetPath = rawAssetPath,
                    imageUri = sanitizedUri,
                    cornerRadius = toFloat(fields["cornerRadius"], 0f)
                )
            }
            typeAttr == "group" || (typeAttr == null && "children" in fields) -> {
                val rawChildren = fields["children"]
                val childNodes = NodeListWrappingSerializer.deserializeFromAny(rawChildren)
                CanvasNode.GroupNode(
                    id = id,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    rotation = rotation,
                    label = (fields["label"] as? String) ?: (fields["name"] as? String) ?: "Group",
                    children = childNodes
                )
            }
            typeAttr == "shape" || typeAttr == "rectangle" || typeAttr == "ellipse" || typeAttr == "diamond" ||
                (typeAttr == null && ("shapeKind" in fields || "cornerRadius" in fields)) -> {
                CanvasNode.ShapeNode(
                    id = id,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    rotation = rotation,
                    shapeKind = (fields["shapeKind"] as? String) ?: typeAttr?.uppercase(Locale.US) ?: "RECTANGLE",
                    cornerRadius = toFloat(fields["cornerRadius"], 16f),
                    colorHex = (fields["color"] as? String) ?: (fields["colorHex"] as? String) ?: "#3B82F6",
                    strokeWidth = toFloat(fields["strokeWidth"], 0f)
                )
            }
            else -> {
                CanvasNode.UnknownNode(
                    id = id,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    rotation = rotation,
                    rawType = typeAttr ?: "unknown"
                )
            }
        }
    }

    fun deserializeNode(rawJsonObject: String): CanvasNode {
        val parsed = MinimalJsonTokenizer.parseValue(rawJsonObject.trim())
        return if (parsed is Map<*, *>) {
            @Suppress("UNCHECKED_CAST")
            deserializeNodeFromMap(parsed as Map<String, Any?>)
        } else {
            CanvasNode.UnknownNode()
        }
    }

    private fun toFloat(value: Any?, defaultVal: Float): Float {
        return when (value) {
            is Number -> value.toFloat()
            is String -> value.toFloatOrNull() ?: defaultVal
            else -> defaultVal
        }
    }
}

/**
 * Unwrapped Array Fallback Serializer:
 * When an LLM returns a single JSON object `{...}` where a JSON array `[{...}]` was expected,
 * automatically wraps the single object into a 1-element list.
 */
object NodeListWrappingSerializer {

    fun deserializeNodeList(rawJson: String): List<CanvasNode> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        val parsed = MinimalJsonTokenizer.parseValue(trimmed)
        return deserializeFromAny(parsed)
    }

    internal fun deserializeFromAny(parsed: Any?): List<CanvasNode> {
        return when (parsed) {
            is List<*> -> {
                parsed.mapNotNull { elem ->
                    if (elem is Map<*, *>) {
                        @Suppress("UNCHECKED_CAST")
                        ResilientCanvasNodeSerializer.deserializeNodeFromMap(elem as Map<String, Any?>)
                    } else null
                }
            }
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                listOf(ResilientCanvasNodeSerializer.deserializeNodeFromMap(parsed as Map<String, Any?>))
            }
            is String -> {
                val inner = MinimalJsonTokenizer.parseValue(parsed.trim())
                if (inner != null && inner !is String) deserializeFromAny(inner) else emptyList()
            }
            else -> emptyList()
        }
    }
}

/**
 * Custom Geometric Path & Compose [Shape] that fixes the Compose `RoundedCornerShape` defect
 * on narrow nodes where `width < cornerRadius * 2`.
 *
 * When a node's width is narrower than `2 * cornerRadius`, standard `RoundedCornerShape`
 * clamps both horizontal and vertical radii equally, causing inner corner arcs to self-intersect
 * or flatten into a capsule. [AdaptiveDesignNodeShape] computes the exact vertical intersection
 * height `arcHeight = sqrt(r^2 - (r - w)^2)` so the left corners curve smoothly to the right edge.
 */
class AdaptiveDesignNodeShape(private val cornerRadius: Dp) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val r = with(density) { cornerRadius.toPx() }
        val path = buildNarrowSafeRoundedRectPath(size.width, size.height, r)
        return Outline.Generic(path)
    }

    companion object {
        fun computeNarrowArcHeight(width: Float, radius: Float): Float {
            if (radius <= 0f || width <= 0f) return 0f
            if (width >= radius) return radius
            val radicand = (radius * radius - (radius - width) * (radius - width)).coerceAtLeast(0f)
            return sqrt(radicand)
        }

        fun buildNarrowSafeRoundedRectPath(
            width: Float,
            height: Float,
            cornerRadiusPx: Float,
            offsetX: Float = 0f,
            offsetY: Float = 0f
        ): Path {
            val w = width.coerceAtLeast(1f)
            val h = height.coerceAtLeast(1f)
            val r = cornerRadiusPx.coerceIn(0f, h / 2f)

            return Path().apply {
                if (r <= 0.5f) {
                    addRect(Rect(offsetX, offsetY, offsetX + w, offsetY + h))
                } else if (w >= r * 2f) {
                    addRoundRect(
                        RoundRect(
                            rect = Rect(offsetX, offsetY, offsetX + w, offsetY + h),
                            cornerRadius = CornerRadius(r, r)
                        )
                    )
                } else {
                    val effectiveW = min(w, r)
                    val arcHeight = computeNarrowArcHeight(effectiveW, r).coerceIn(0f, h / 2f)
                    moveTo(offsetX, offsetY + r)
                    arcTo(
                        rect = Rect(offsetX, offsetY, offsetX + r * 2f, offsetY + r * 2f),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = 90f,
                        forceMoveTo = false
                    )
                    lineTo(offsetX + w, offsetY + r - arcHeight)
                    lineTo(offsetX + w, offsetY + h - r + arcHeight)
                    arcTo(
                        rect = Rect(offsetX, offsetY + h - r * 2f, offsetX + r * 2f, offsetY + h),
                        startAngleDegrees = 0f,
                        sweepAngleDegrees = 90f,
                        forceMoveTo = false
                    )
                    lineTo(offsetX, offsetY + r)
                    close()
                }
            }
        }
    }
}

/**
 * Pure-Kotlin lightweight JSON tokenizer & parser so [ResilientCanvasNodeSerializer] and
 * [NodeListWrappingSerializer] run identically on both Android and JVM unit tests without
 * relying on stubbed `org.json` methods.
 */
internal object MinimalJsonTokenizer {

    fun parseValue(json: String): Any? {
        val state = ParseCursor(json)
        state.skipWhitespace()
        return state.readNextValue()
    }

    private class ParseCursor(val src: String) {
        var pos: Int = 0

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun readNextValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) return null
            return when (val c = src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                else -> if (c == '-' || c.isDigit()) readNumber() else null
            }
        }

        private fun readObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            pos++ // skip '{'
            while (pos < src.length) {
                skipWhitespace()
                if (pos < src.length && src[pos] == '}') {
                    pos++
                    break
                }
                val key = readString()
                skipWhitespace()
                if (pos < src.length && src[pos] == ':') pos++
                val value = readNextValue()
                map[key] = value
                skipWhitespace()
                if (pos < src.length && src[pos] == ',') pos++
            }
            return map
        }

        private fun readArray(): List<Any?> {
            val list = ArrayList<Any?>()
            pos++ // skip '['
            while (pos < src.length) {
                skipWhitespace()
                if (pos < src.length && src[pos] == ']') {
                    pos++
                    break
                }
                list.add(readNextValue())
                skipWhitespace()
                if (pos < src.length && src[pos] == ',') pos++
            }
            return list
        }

        private fun readString(): String {
            if (pos >= src.length || src[pos] != '"') return ""
            pos++ // skip opening '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') break
                if (ch == '\\' && pos < src.length) {
                    when (val esc = src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 <= src.length) {
                                val hex = src.substring(pos, pos + 4)
                                hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                                pos += 4
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun readBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else if (src.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                pos++
                false
            }
        }

        private fun readNull(): Any? {
            if (src.startsWith("null", pos)) pos += 4 else pos++
            return null
        }

        private fun readNumber(): Number {
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] in "-+.eE")) {
                pos++
            }
            val token = src.substring(start, pos)
            return if ('.' in token || 'e' in token || 'E' in token) {
                token.toDoubleOrNull() ?: 0.0
            } else {
                token.toLongOrNull() ?: 0L
            }
        }
    }
}

/**
 * Bidirectional adapter between [StudioDocument] and [HybridCanvasDocument].
 */
object HybridCanvasDocumentMapper {

    fun fromStudioDocument(
        doc: StudioDocument,
        externalAssetPathsByLayerId: Map<String, ExternalAssetEntry> = emptyMap()
    ): HybridCanvasDocument {
        val ab = doc.activeArtboard
        val nodes = ab.layers.map { layer ->
            val t = layer.transform
            when (layer.kind) {
                LayerKind.TEXT -> CanvasNode.TextNode(
                    id = layer.id,
                    x = t.posX,
                    y = t.posY,
                    width = t.width,
                    height = t.height,
                    rotation = t.rotation,
                    text = layer.textContent,
                    fontSize = layer.fontSize,
                    fontFamily = layer.fontFamily.name,
                    colorHex = String.format(Locale.US, "#%06X", (0xFFFFFF and layer.fill.solidColorArgb.toInt()))
                )
                LayerKind.IMAGE -> {
                    val assetEntry = externalAssetPathsByLayerId[layer.id]
                    CanvasNode.ImageNode(
                        id = layer.id,
                        x = t.posX,
                        y = t.posY,
                        width = t.width,
                        height = t.height,
                        rotation = t.rotation,
                        fileId = assetEntry?.fileId ?: layer.id,
                        assetPath = assetEntry?.assetPath ?: "",
                        imageUri = assetEntry?.assetPath ?: (layer.imageUri ?: ""),
                        cornerRadius = layer.cornerRadius
                    )
                }
                LayerKind.GROUP -> CanvasNode.GroupNode(
                    id = layer.id,
                    x = t.posX,
                    y = t.posY,
                    width = t.width,
                    height = t.height,
                    rotation = t.rotation,
                    label = layer.name
                )
                else -> CanvasNode.ShapeNode(
                    id = layer.id,
                    x = t.posX,
                    y = t.posY,
                    width = t.width,
                    height = t.height,
                    rotation = t.rotation,
                    shapeKind = layer.shapeKind.name,
                    cornerRadius = layer.cornerRadius,
                    colorHex = String.format(Locale.US, "#%06X", (0xFFFFFF and layer.fill.solidColorArgb.toInt())),
                    strokeWidth = layer.strokeThickness
                )
            }
        }
        val filesMap = externalAssetPathsByLayerId.values.associateBy { it.fileId }
        return HybridCanvasDocument(
            title = doc.title,
            widthPx = ab.widthPx,
            heightPx = ab.heightPx,
            nodes = nodes,
            edges = emptyList(),
            files = filesMap
        )
    }

    fun toStudioDocument(
        hybrid: HybridCanvasDocument,
        fallbackDoc: StudioDocument,
        resolvedAssetUrisByFileId: Map<String, String> = emptyMap()
    ): StudioDocument {
        val layers = hybrid.nodes.mapIndexedNotNull { idx, node ->
            when (node) {
                is CanvasNode.TextNode -> LayerModel(
                    id = node.id,
                    name = node.text.take(24).ifBlank { "Text ${idx + 1}" },
                    kind = LayerKind.TEXT,
                    textContent = node.text,
                    fontSize = node.fontSize,
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = parseHexColor(node.colorHex, 0xFFFFFFFF)),
                    transform = TransformState(
                        posX = node.x,
                        posY = node.y,
                        width = node.width,
                        height = node.height,
                        rotation = node.rotation
                    )
                )
                is CanvasNode.ImageNode -> {
                    val uri = resolvedAssetUrisByFileId[node.fileId]
                        ?: resolvedAssetUrisByFileId[node.assetPath]
                        ?: node.imageUri
                    LayerModel(
                        id = node.id,
                        name = "Image ${idx + 1}",
                        kind = LayerKind.IMAGE,
                        imageUri = uri,
                        cornerRadius = node.cornerRadius,
                        transform = TransformState(
                            posX = node.x,
                            posY = node.y,
                            width = node.width,
                            height = node.height,
                            rotation = node.rotation
                        )
                    )
                }
                is CanvasNode.ShapeNode -> LayerModel(
                    id = node.id,
                    name = "Shape ${idx + 1}",
                    kind = LayerKind.SHAPE,
                    shapeKind = runCatching { ShapeKind.valueOf(node.shapeKind.uppercase(Locale.US)) }.getOrDefault(ShapeKind.RECTANGLE),
                    cornerRadius = node.cornerRadius,
                    strokeThickness = node.strokeWidth,
                    fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = parseHexColor(node.colorHex, 0xFF3B82F6)),
                    transform = TransformState(
                        posX = node.x,
                        posY = node.y,
                        width = node.width,
                        height = node.height,
                        rotation = node.rotation
                    )
                )
                is CanvasNode.GroupNode -> LayerModel(
                    id = node.id,
                    name = node.label,
                    kind = LayerKind.GROUP,
                    transform = TransformState(
                        posX = node.x,
                        posY = node.y,
                        width = node.width,
                        height = node.height,
                        rotation = node.rotation
                    )
                )
                is CanvasNode.UnknownNode -> null
            }
        }
        val ab = ArtboardModel(
            id = "ab_imported",
            name = hybrid.title.uppercase(Locale.US),
            widthPx = hybrid.widthPx.coerceIn(64, 8192),
            heightPx = hybrid.heightPx.coerceIn(64, 8192),
            layers = layers
        )
        return fallbackDoc.copy(
            title = hybrid.title,
            artboards = listOf(ab),
            activeArtboardIndex = 0,
            selectedLayerId = layers.lastOrNull()?.id
        )
    }

    private fun parseHexColor(hex: String, defaultColor: Long): Long {
        val cleaned = hex.trim().removePrefix("#")
        return when (cleaned.length) {
            6 -> cleaned.toLongOrNull(16)?.let { 0xFF000000L or it } ?: defaultColor
            8 -> cleaned.toLongOrNull(16) ?: defaultColor
            else -> defaultColor
        }
    }
}
