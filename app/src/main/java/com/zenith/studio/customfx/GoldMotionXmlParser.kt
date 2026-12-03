package com.zenith.studio.customfx

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipInputStream

data class CustomFxImportResult(
    val importedManifests: List<CustomEffectManifest>,
    val failedReports: List<ShaderDiagnosticReport>,
    val statusMessage: String
)

/**
 * Gold Motion / Alight Motion `.xml`, `.json`, and `.fxpack` / `.zip` Expansion Pack Parser.
 *
 * - Parses `<effect>`, all 6 `<params>` child tags (`<texture>`, `<spinner>`, `<switch>`,
 *   `<color>`, `<selector>` + `<choice>`, `<section>`), and `<![CDATA[ ... ]]>` `<shader>` blocks.
 * - Supports `.json` custom effect manifests.
 * - Extracts `.zip` / `.fxpack` archives into `context.filesDir/custom_fx/` and rewrites `thumb`
 *   attributes to persistent `file://` URIs inside `context.filesDir/custom_fx/thumbs/${effectId}.png`.
 */
object GoldMotionXmlParser {

    private const val CUSTOM_FX_DIR = "custom_fx"
    private const val THUMBS_SUBDIR = "thumbs"

    fun getCustomFxDir(context: Context): File {
        return File(context.filesDir, CUSTOM_FX_DIR).apply { mkdirs() }
    }

    fun getCustomThumbsDir(context: Context): File {
        return File(getCustomFxDir(context), THUMBS_SUBDIR).apply { mkdirs() }
    }

    /**
     * Parses a Gold Motion / Alight Motion `.xml` custom effect string into a [CustomEffectManifest].
     */
    fun parseXmlManifest(
        xmlContent: String,
        sourceFilePath: String? = null
    ): CustomEffectManifest? {
        val trimmed = xmlContent.trim()
        if (trimmed.isEmpty()) return null

        return runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(trimmed))

            var id = ""
            var name = ""
            var desc = ""
            var category = "Custom FX"
            var thumb = ""
            var tags = emptyList<String>()
            var experimental = false
            var shaderType = "fragment"
            var shaderPrecision = "high"
            val params = mutableListOf<CustomParamSpec>()
            val shaderBuilder = StringBuilder()

            var insideParams = false
            var insideShader = false
            var activeSelectorId = ""
            var activeSelectorLabel = ""
            var activeSelectorStyle = "dropdown"
            var activeSelectorDefault = 0
            var activeSelectorChoices: MutableList<SelectorChoice>? = null

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.lowercase(Locale.US)
                        when (tag) {
                            "effect" -> {
                                id = parser.getAttributeValue(null, "id")?.trim().orEmpty()
                                name = parser.getAttributeValue(null, "name")?.trim().orEmpty()
                                desc = (parser.getAttributeValue(null, "desc")
                                    ?: parser.getAttributeValue(null, "description"))?.trim().orEmpty()
                                val rawCat = parser.getAttributeValue(null, "category")?.trim().orEmpty()
                                category = if (rawCat.isBlank() || rawCat.equals("custom", ignoreCase = true)) {
                                    "Custom FX"
                                } else {
                                    rawCat
                                }
                                thumb = parser.getAttributeValue(null, "thumb")?.trim().orEmpty()
                                val rawTags = parser.getAttributeValue(null, "tags")?.trim().orEmpty()
                                tags = if (rawTags.isBlank()) {
                                    emptyList()
                                } else {
                                    rawTags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                                }
                                experimental = parser.getAttributeValue(null, "experimental")
                                    ?.trim()?.equals("true", ignoreCase = true) == true
                            }
                            "params" -> {
                                insideParams = true
                            }
                            "texture" -> if (insideParams) {
                                val texId = parser.getAttributeValue(null, "id")?.trim().ifNullOrBlank { "inputImg" }
                                val srcType = parser.getAttributeValue(null, "srcType")?.trim().ifNullOrBlank { "content" }
                                params.add(CustomParamSpec.Texture(id = texId, srcType = srcType))
                            }
                            "spinner" -> if (insideParams) {
                                val pId = parser.getAttributeValue(null, "id")?.trim().orEmpty()
                                if (pId.isNotEmpty()) {
                                    val defVal = parser.getAttributeValue(null, "default")?.toFloatOrNull() ?: 1.0f
                                    val minVal = parser.getAttributeValue(null, "min")?.toFloatOrNull() ?: 0.0f
                                    val maxVal = parser.getAttributeValue(null, "max")?.toFloatOrNull() ?: 1.0f
                                    val stepVal = parser.getAttributeValue(null, "step")?.toFloatOrNull() ?: 0.01f
                                    val label = parser.getAttributeValue(null, "label")?.trim().ifNullOrBlank { pId }
                                    val unit = parser.getAttributeValue(null, "unit")?.trim().orEmpty()
                                    params.add(
                                        CustomParamSpec.Spinner(
                                            id = pId,
                                            label = label,
                                            default = defVal.coerceIn(minVal, maxVal.coerceAtLeast(minVal)),
                                            min = minVal,
                                            max = maxVal.coerceAtLeast(minVal + 0.0001f),
                                            step = stepVal.coerceAtLeast(0.0001f),
                                            unitSuffix = unit
                                        )
                                    )
                                }
                            }
                            "switch" -> if (insideParams) {
                                val pId = parser.getAttributeValue(null, "id")?.trim().orEmpty()
                                if (pId.isNotEmpty()) {
                                    val defBool = parser.getAttributeValue(null, "default")
                                        ?.trim()?.equals("true", ignoreCase = true) == true
                                    val label = parser.getAttributeValue(null, "label")?.trim().ifNullOrBlank { pId }
                                    params.add(CustomParamSpec.Switch(id = pId, label = label, default = defBool))
                                }
                            }
                            "color" -> if (insideParams) {
                                val pId = parser.getAttributeValue(null, "id")?.trim().orEmpty()
                                if (pId.isNotEmpty()) {
                                    val defHex = parser.getAttributeValue(null, "default")?.trim().ifNullOrBlank { "#FF0B1B3A" }
                                    val label = parser.getAttributeValue(null, "label")?.trim().ifNullOrBlank { pId }
                                    val rgba = parseHexToRgbaNormalized(defHex)
                                    params.add(
                                        CustomParamSpec.Color(
                                            id = pId,
                                            label = label,
                                            defaultHex = defHex,
                                            defaultRgba = rgba
                                        )
                                    )
                                }
                            }
                            "selector" -> if (insideParams) {
                                activeSelectorId = parser.getAttributeValue(null, "id")?.trim().orEmpty()
                                activeSelectorStyle = parser.getAttributeValue(null, "style")?.trim().ifNullOrBlank { "dropdown" }
                                activeSelectorDefault = parser.getAttributeValue(null, "default")?.toIntOrNull() ?: 0
                                activeSelectorLabel = parser.getAttributeValue(null, "label")?.trim().ifNullOrBlank { activeSelectorId }
                                activeSelectorChoices = mutableListOf()
                            }
                            "choice" -> if (insideParams && activeSelectorChoices != null) {
                                val choiceVal = parser.getAttributeValue(null, "value")?.toIntOrNull()
                                    ?: activeSelectorChoices.size
                                val choiceLabel = parser.getAttributeValue(null, "label")?.trim()
                                    .ifNullOrBlank { "Option $choiceVal" }
                                activeSelectorChoices.add(SelectorChoice(value = choiceVal, label = choiceLabel))
                            }
                            "section" -> if (insideParams) {
                                val sectionText = (parser.getAttributeValue(null, "text")
                                    ?: parser.getAttributeValue(null, "label"))?.trim().orEmpty()
                                if (sectionText.isNotEmpty()) {
                                    params.add(CustomParamSpec.Section(text = sectionText))
                                }
                            }
                            "shader" -> {
                                insideShader = true
                                shaderType = parser.getAttributeValue(null, "type")?.trim().ifNullOrBlank { "fragment" }
                                shaderPrecision = parser.getAttributeValue(null, "precision")?.trim().ifNullOrBlank { "high" }
                            }
                        }
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                        if (insideShader) {
                            shaderBuilder.append(parser.text.orEmpty())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.lowercase(Locale.US)
                        when (tag) {
                            "params" -> insideParams = false
                            "selector" -> {
                                val choices = activeSelectorChoices
                                if (activeSelectorId.isNotEmpty() && choices != null) {
                                    params.add(
                                        CustomParamSpec.Selector(
                                            id = activeSelectorId,
                                            label = activeSelectorLabel,
                                            defaultInt = activeSelectorDefault,
                                            choices = choices.toList(),
                                            style = activeSelectorStyle
                                        )
                                    )
                                }
                                activeSelectorId = ""
                                activeSelectorChoices = null
                            }
                            "shader" -> insideShader = false
                        }
                    }
                }
                eventType = parser.next()
            }

            val rawShader = shaderBuilder.toString().trim()
            if (rawShader.isEmpty()) return null
            if (id.isBlank()) {
                val slug = name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "effect" }
                id = "gm.custom.$slug"
            }
            if (name.isBlank()) {
                name = id.substringAfterLast('.').replace('_', ' ')
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            }
            if (params.none { it is CustomParamSpec.Texture }) {
                params.add(0, CustomParamSpec.Texture("inputImg", "content"))
            }

            CustomEffectManifest(
                id = id,
                name = name,
                desc = desc,
                category = category,
                thumb = thumb,
                tags = tags,
                experimental = experimental,
                shaderType = shaderType,
                shaderPrecision = shaderPrecision,
                params = params,
                rawFragmentShader = rawShader,
                isBuiltInPro = name.contains("[PRO]", ignoreCase = true),
                sourceFilePath = sourceFilePath
            )
        }.getOrNull()
    }

    /**
     * Parses a `.json` custom effect manifest into a [CustomEffectManifest].
     */
    fun parseJsonManifest(
        jsonContent: String,
        sourceFilePath: String? = null
    ): CustomEffectManifest? {
        val trimmed = jsonContent.trim()
        if (!trimmed.startsWith("{")) return null

        return runCatching {
            val root = JSONObject(trimmed)
            val rawShader = (root.optString("fragmentShader").ifBlank { root.optString("shader") }).trim()
            if (rawShader.isEmpty()) return null

            val rawId = root.optString("id").trim()
            val rawName = root.optString("name").trim()
            val id = rawId.ifBlank {
                "gm.custom." + rawName.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "json_fx" }
            }
            val name = rawName.ifBlank { id.substringAfterLast('.') }
            val desc = root.optString("description").ifBlank { root.optString("desc") }.trim()
            val category = root.optString("category", "Custom FX").trim().ifBlank { "Custom FX" }
            val thumb = root.optString("thumb").trim()
            val experimental = root.optBoolean("experimental", false)

            val tags = mutableListOf<String>()
            val tagsNode = root.opt("tags")
            if (tagsNode is JSONArray) {
                for (i in 0 until tagsNode.length()) {
                    tagsNode.optString(i)?.trim()?.takeIf { it.isNotEmpty() }?.let { tags.add(it) }
                }
            } else if (tagsNode is String && tagsNode.isNotBlank()) {
                tags.addAll(tagsNode.split(",").map { it.trim() }.filter { it.isNotEmpty() })
            }

            val params = mutableListOf<CustomParamSpec>()
            params.add(CustomParamSpec.Texture("inputImg", "content"))

            val paramsArray = root.optJSONArray("parameters") ?: root.optJSONArray("params") ?: JSONArray()
            for (i in 0 until paramsArray.length()) {
                val pObj = paramsArray.optJSONObject(i) ?: continue
                val pType = pObj.optString("type").lowercase(Locale.US).trim()
                val pId = pObj.optString("id").trim()
                val pLabel = pObj.optString("label").trim().ifBlank { pId }
                when (pType) {
                    "texture" -> {
                        if (pId.isNotEmpty() && pId != "inputImg") {
                            params.add(CustomParamSpec.Texture(pId, pObj.optString("srcType", "content")))
                        }
                    }
                    "section" -> {
                        val text = pObj.optString("text").ifBlank { pLabel }
                        if (text.isNotBlank()) params.add(CustomParamSpec.Section(text))
                    }
                    "float", "spinner", "number" -> if (pId.isNotEmpty()) {
                        val min = pObj.optDouble("min", 0.0).toFloat()
                        val max = pObj.optDouble("max", 1.0).toFloat().coerceAtLeast(min + 0.0001f)
                        val def = pObj.optDouble("default", 1.0).toFloat().coerceIn(min, max)
                        val step = pObj.optDouble("step", 0.01).toFloat().coerceAtLeast(0.0001f)
                        params.add(CustomParamSpec.Spinner(pId, pLabel, def, min, max, step))
                    }
                    "boolean", "bool", "switch" -> if (pId.isNotEmpty()) {
                        val def = pObj.optBoolean("default", false)
                        params.add(CustomParamSpec.Switch(pId, pLabel, def))
                    }
                    "color" -> if (pId.isNotEmpty()) {
                        val defNode = pObj.opt("default")
                        if (defNode is JSONArray && defNode.length() >= 3) {
                            val r = defNode.optDouble(0, 1.0).toFloat().coerceIn(0f, 1f)
                            val g = defNode.optDouble(1, 1.0).toFloat().coerceIn(0f, 1f)
                            val b = defNode.optDouble(2, 1.0).toFloat().coerceIn(0f, 1f)
                            val a = defNode.optDouble(3, 1.0).toFloat().coerceIn(0f, 1f)
                            val hex = String.format(
                                Locale.US,
                                "#%02X%02X%02X%02X",
                                (a * 255f).toInt().coerceIn(0, 255),
                                (r * 255f).toInt().coerceIn(0, 255),
                                (g * 255f).toInt().coerceIn(0, 255),
                                (b * 255f).toInt().coerceIn(0, 255)
                            )
                            params.add(CustomParamSpec.Color(pId, pLabel, hex, floatArrayOf(r, g, b, a)))
                        } else {
                            val hex = pObj.optString("default", "#FF0B1B3A")
                            params.add(CustomParamSpec.Color(pId, pLabel, hex, parseHexToRgbaNormalized(hex)))
                        }
                    }
                    "int", "selector", "dropdown" -> if (pId.isNotEmpty()) {
                        val defInt = pObj.optInt("default", 0)
                        val choices = mutableListOf<SelectorChoice>()
                        val choicesArr = pObj.optJSONArray("choices")
                        if (choicesArr != null) {
                            for (c in 0 until choicesArr.length()) {
                                val cObj = choicesArr.optJSONObject(c)
                                if (cObj != null) {
                                    choices.add(
                                        SelectorChoice(
                                            value = cObj.optInt("value", c),
                                            label = cObj.optString("label", "Mode $c")
                                        )
                                    )
                                }
                            }
                        }
                        params.add(CustomParamSpec.Selector(pId, pLabel, defInt, choices))
                    }
                }
            }

            CustomEffectManifest(
                id = id,
                name = name,
                desc = desc,
                category = category,
                thumb = thumb,
                tags = tags,
                experimental = experimental,
                params = params,
                rawFragmentShader = rawShader,
                isBuiltInPro = name.contains("[PRO]", ignoreCase = true),
                sourceFilePath = sourceFilePath
            )
        }.getOrNull()
    }

    /**
     * Serializes a [CustomEffectManifest] back to canonical Gold Motion `.xml` format,
     * preserving the updated `thumb` URI attribute for persistent storage.
     */
    fun serializeManifestToXml(manifest: CustomEffectManifest): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        sb.append("<effect")
        sb.append(" id=\"").append(escapeXmlAttr(manifest.id)).append("\"")
        sb.append(" name=\"").append(escapeXmlAttr(manifest.name)).append("\"")
        sb.append(" desc=\"").append(escapeXmlAttr(manifest.desc)).append("\"")
        sb.append(" category=\"").append(escapeXmlAttr(manifest.category)).append("\"")
        sb.append(" thumb=\"").append(escapeXmlAttr(manifest.thumb)).append("\"")
        sb.append(" tags=\"").append(escapeXmlAttr(manifest.tags.joinToString(","))).append("\"")
        sb.append(" experimental=\"").append(manifest.experimental).append("\">\n")
        sb.append("    <params>\n")
        for (p in manifest.params) {
            when (p) {
                is CustomParamSpec.Texture -> {
                    sb.append("        <texture id=\"").append(escapeXmlAttr(p.id))
                        .append("\" srcType=\"").append(escapeXmlAttr(p.srcType)).append("\" />\n")
                }
                is CustomParamSpec.Section -> {
                    sb.append("        <section text=\"").append(escapeXmlAttr(p.text)).append("\" />\n")
                }
                is CustomParamSpec.Spinner -> {
                    sb.append("        <spinner id=\"").append(escapeXmlAttr(p.id))
                        .append("\" default=\"").append(p.default)
                        .append("\" min=\"").append(p.min)
                        .append("\" max=\"").append(p.max)
                        .append("\" step=\"").append(p.step)
                        .append("\" label=\"").append(escapeXmlAttr(p.label)).append("\" />\n")
                }
                is CustomParamSpec.Switch -> {
                    sb.append("        <switch id=\"").append(escapeXmlAttr(p.id))
                        .append("\" default=\"").append(p.default)
                        .append("\" label=\"").append(escapeXmlAttr(p.label)).append("\" />\n")
                }
                is CustomParamSpec.Color -> {
                    sb.append("        <color id=\"").append(escapeXmlAttr(p.id))
                        .append("\" default=\"").append(escapeXmlAttr(p.defaultHex))
                        .append("\" label=\"").append(escapeXmlAttr(p.label)).append("\" />\n")
                }
                is CustomParamSpec.Selector -> {
                    sb.append("        <selector id=\"").append(escapeXmlAttr(p.id))
                        .append("\" style=\"").append(escapeXmlAttr(p.style))
                        .append("\" default=\"").append(p.defaultInt)
                        .append("\" label=\"").append(escapeXmlAttr(p.label)).append("\">\n")
                    for (c in p.choices) {
                        sb.append("            <choice value=\"").append(c.value)
                            .append("\" label=\"").append(escapeXmlAttr(c.label)).append("\" />\n")
                    }
                    sb.append("        </selector>\n")
                }
            }
        }
        sb.append("    </params>\n")
        sb.append("    <shader type=\"").append(escapeXmlAttr(manifest.shaderType))
            .append("\" precision=\"").append(escapeXmlAttr(manifest.shaderPrecision)).append("\"><![CDATA[\n")
        sb.append(manifest.rawFragmentShader.trim()).append("\n")
        sb.append("    ]]></shader>\n")
        sb.append("</effect>\n")
        return sb.toString()
    }

    /**
     * Rewrites the `thumb` attribute for an effect, saving the bitmap into
     * `context.filesDir/custom_fx/thumbs/${effectId}.png` and updating the stored `.xml` manifest on disk.
     */
    fun assignCustomThumbnailAndRewriteXml(
        context: Context,
        effectId: String,
        thumbnailBitmap: Bitmap
    ): CustomEffectManifest? {
        val existing = CustomEffectRegistry.getManifest(effectId) ?: return null
        val safeFileSlug = existing.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val thumbFile = File(getCustomThumbsDir(context), "$safeFileSlug.png")
        FileOutputStream(thumbFile).use { out ->
            thumbnailBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val persistentUri = Uri.fromFile(thumbFile).toString()
        val xmlFile = existing.sourceFilePath?.let { File(it) }
            ?: File(getCustomFxDir(context), "$safeFileSlug.xml")

        val updatedManifest = existing.copy(
            thumb = persistentUri,
            sourceFilePath = xmlFile.absolutePath
        )
        xmlFile.writeText(serializeManifestToXml(updatedManifest))
        CustomEffectRegistry.register(updatedManifest)
        return updatedManifest
    }

    /**
     * Imports a single `.xml`, `.json`, or `.fxpack` / `.zip` archive from an Android [Uri],
     * validates each shader inside the crash-proof sandbox, persists into `context.filesDir/custom_fx/`,
     * and registers valid effects in [CustomEffectRegistry].
     */
    fun importFromUri(context: Context, uri: Uri): CustomFxImportResult {
        val rawBytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return CustomFxImportResult(
            emptyList(),
            emptyList(),
            "Unable to read selected effect file"
        )

        if (rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() &&
            rawBytes[1] == 0x4B.toByte()
        ) {
            return importZipBytes(context, rawBytes)
        }

        val text = rawBytes.toString(Charsets.UTF_8)
        return importSingleManifestString(context, text)
    }

    fun importSingleManifestString(
        context: Context,
        rawText: String,
        existingThumbFile: File? = null
    ): CustomFxImportResult {
        val trimmed = rawText.trim()
        val parsed = if (trimmed.startsWith("{")) {
            parseJsonManifest(trimmed)
        } else {
            parseXmlManifest(trimmed)
        } ?: return CustomFxImportResult(
            emptyList(),
            emptyList(),
            "Invalid Custom FX file (expected Zenith Studio <effect> XML or JSON manifest)"
        )

        val validation = GlslUniformInjectorBridge.validateShaderSandbox(parsed)
        if (!validation.isValid) {
            val report = ShaderDiagnosticReport(
                effectId = parsed.id,
                effectName = parsed.name,
                errorLog = validation.errorLog,
                errorLineNumber = validation.errorLineNumber,
                offendingLineText = validation.offendingLineText,
                synthesizedGlsl = validation.synthesizedGlsl
            )
            CustomEffectRegistry.reportShaderDiagnostic(report)
            return CustomFxImportResult(
                importedManifests = emptyList(),
                failedReports = listOf(report),
                statusMessage = "Shader compile error in '${parsed.name}' (Line ${validation.errorLineNumber ?: "?"})"
            )
        }

        val safeSlug = parsed.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val persistedThumbUri = if (existingThumbFile != null && existingThumbFile.exists()) {
            Uri.fromFile(existingThumbFile).toString()
        } else {
            parsed.thumb
        }
        val outXmlFile = File(getCustomFxDir(context), "$safeSlug.xml")
        val finalManifest = parsed.copy(
            thumb = persistedThumbUri,
            sourceFilePath = outXmlFile.absolutePath
        )
        outXmlFile.writeText(serializeManifestToXml(finalManifest))
        CustomEffectRegistry.register(finalManifest)

        return CustomFxImportResult(
            importedManifests = listOf(finalManifest),
            failedReports = emptyList(),
            statusMessage = "Imported Custom FX '${finalManifest.name}'"
        )
    }

    fun importZipBytes(context: Context, zipBytes: ByteArray): CustomFxImportResult {
        val textEntries = LinkedHashMap<String, String>()
        val pngBytesByStem = LinkedHashMap<String, ByteArray>()

        runCatching {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.substringAfterLast('/')
                        val lower = name.lowercase(Locale.US)
                        val stem = name.substringBeforeLast('.').lowercase(Locale.US)
                        when {
                            lower.endsWith(".xml") || lower.endsWith(".json") -> {
                                val content = zis.readBytes().toString(Charsets.UTF_8)
                                textEntries[stem] = content
                            }
                            lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".webp") -> {
                                pngBytesByStem[stem] = zis.readBytes()
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        val imported = mutableListOf<CustomEffectManifest>()
        val failed = mutableListOf<ShaderDiagnosticReport>()

        for ((stem, rawText) in textEntries) {
            val previewManifest = if (rawText.trim().startsWith("{")) {
                parseJsonManifest(rawText)
            } else {
                parseXmlManifest(rawText)
            } ?: continue

            val safeSlug = previewManifest.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val matchingPng = pngBytesByStem[stem]
                ?: pngBytesByStem[previewManifest.shortId.lowercase(Locale.US)]
                ?: pngBytesByStem[previewManifest.id.lowercase(Locale.US)]

            var savedThumbFile: File? = null
            if (matchingPng != null) {
                runCatching {
                    val bmp = BitmapFactory.decodeByteArray(matchingPng, 0, matchingPng.size)
                    if (bmp != null) {
                        val f = File(getCustomThumbsDir(context), "$safeSlug.png")
                        FileOutputStream(f).use { out ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                        savedThumbFile = f
                    }
                }
            }

            val singleResult = importSingleManifestString(context, rawText, savedThumbFile)
            imported.addAll(singleResult.importedManifests)
            failed.addAll(singleResult.failedReports)
        }

        val msg = when {
            imported.isNotEmpty() && failed.isEmpty() ->
                "Imported ${imported.size} Custom FX from pack"
            imported.isNotEmpty() && failed.isNotEmpty() ->
                "Imported ${imported.size} FX (${failed.size} skipped by shader sandbox)"
            failed.isNotEmpty() ->
                "Shader sandbox blocked ${failed.size} invalid FX"
            else ->
                "No valid .xml or .json effects found in archive"
        }
        return CustomFxImportResult(imported, failed, msg)
    }

    /**
     * Loads all previously imported `.xml` and `.json` custom effects from `context.filesDir/custom_fx/`.
     */
    fun loadPersistedCustomEffects(context: Context): List<CustomEffectManifest> {
        val dir = getCustomFxDir(context)
        val files = dir.listFiles().orEmpty()
        val loaded = mutableListOf<CustomEffectManifest>()
        for (file in files) {
            if (!file.isFile) continue
            val lower = file.name.lowercase(Locale.US)
            val text = runCatching { file.readText() }.getOrNull() ?: continue
            val manifest = when {
                lower.endsWith(".xml") -> parseXmlManifest(text, file.absolutePath)
                lower.endsWith(".json") -> parseJsonManifest(text, file.absolutePath)
                else -> null
            }
            if (manifest != null) {
                loaded.add(manifest)
            }
        }
        if (loaded.isNotEmpty()) {
            CustomEffectRegistry.registerBatch(loaded)
        }
        return loaded
    }

    private fun escapeXmlAttr(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    private inline fun String?.ifNullOrBlank(fallback: () -> String): String {
        return if (this == null || this.isBlank()) fallback() else this
    }
}
