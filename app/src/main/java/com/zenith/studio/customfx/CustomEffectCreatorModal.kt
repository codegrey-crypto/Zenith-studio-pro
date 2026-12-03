package com.zenith.studio.customfx

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.WorkspaceIntent

private val STARTER_GOLD_MOTION_XML_TEMPLATE = """
<?xml version="1.0" encoding="utf-8"?>
<effect id="zenith.custom.neon_pulse_grade" name="Neon Pulse Grade" desc="Custom Zenith Studio GLSL shader with Premultiplied Alpha" category="Custom FX" tags="neon,grade,custom,glow" experimental="false">
    <params>
        <texture id="inputImg" srcType="content" />
        <section text="COLOR &amp; PULSE" />
        <spinner id="intensity" default="0.75" min="0.0" max="2.0" step="0.01" label="Pulse Intensity" />
        <spinner id="contrast" default="1.20" min="0.5" max="2.5" step="0.01" label="Contrast" />
        <color id="tintColor" default="#FF00E5FF" label="Neon Tint" />
        <selector id="toneMode" style="dropdown" default="0" label="Tone Curve">
            <choice value="0" label="Cyber Cyan" />
            <choice value="1" label="Solar Duo" />
            <choice value="2" label="High Contrast" />
        </selector>
        <switch id="invertLuma" default="false" label="Invert Luma Mask" />
        <spinner id="mixAmt" default="1.0" min="0.0" max="1.0" step="0.01" label="Effect Mix" />
    </params>
    <shader type="fragment" precision="high"><![CDATA[
void main() {
    highp vec2 uv = acScreenNorm;
    highp vec4 src = texture2DCv(inputImg.texture, uv);
    highp float a = src.a;
    if (a <= 0.0001) {
        gl_FragColor = vec4(0.0);
        return;
    }
    // 1. Unpack Premultiplied Alpha -> Straight RGB
    highp vec3 orig = clamp(src.rgb / max(a, 0.0001), 0.0, 1.0);

    // 2. Process in Straight RGB Space
    highp float luma = dot(orig, vec3(0.2126, 0.7152, 0.0722));
    if (invertLuma) {
        luma = 1.0 - luma;
    }
    highp vec3 graded = (orig - 0.5) * contrast + 0.5;
    highp vec3 tinted = mix(graded, tintColor.rgb, clamp(luma * intensity * tintColor.a, 0.0, 1.0));
    if (toneMode == 1) {
        tinted = mix(tinted, vec3(luma * 1.2, luma * 0.85, luma * 0.4), 0.35);
    } else if (toneMode == 2) {
        tinted = smoothstep(0.08, 0.92, tinted);
    }

    // 3. Mix & Repack Premultiplied Alpha
    highp vec3 finalRgb = clamp(mix(orig, tinted, clamp(mixAmt, 0.0, 1.0)), 0.0, 1.0);
    gl_FragColor = vec4(finalRgb * a, a);
}
    ]]></shader>
</effect>
""".trimIndent()

private val CHROMATIC_PRISM_XML_TEMPLATE = """
<?xml version="1.0" encoding="utf-8"?>
<effect id="gm.custom.chromatic_prism" name="Chromatic Prism Split" desc="RGB radial prism dispersion with angle control" category="Custom FX" tags="prism,chromatic,rgb,glitch" experimental="false">
    <params>
        <texture id="inputImg" srcType="content" />
        <section text="PRISM OPTICS" />
        <spinner id="shiftAmt" default="0.018" min="0.0" max="0.08" step="0.001" label="Prism Shift" />
        <spinner id="angleDeg" default="35.0" min="0.0" max="360.0" step="1.0" label="Angle" />
        <color id="edgeTint" default="#FFFF3D7F" label="Edge Tint" />
        <switch id="radialFalloff" default="true" label="Edge Falloff" />
        <spinner id="mixAmt" default="1.0" min="0.0" max="1.0" step="0.01" label="Effect Mix" />
    </params>
    <shader type="fragment" precision="high"><![CDATA[
void main() {
    highp vec2 uv = acScreenNorm;
    highp vec4 src = texture2DCv(inputImg.texture, uv);
    highp float a = src.a;
    if (a <= 0.0001) {
        gl_FragColor = vec4(0.0);
        return;
    }
    highp vec3 orig = clamp(src.rgb / max(a, 0.0001), 0.0, 1.0);
    highp float rad = angleDeg * 0.01745329;
    highp float weight = radialFalloff ? length(uv - vec2(0.5)) * 1.414 : 1.0;
    highp vec2 dir = vec2(cos(rad), sin(rad)) * shiftAmt * weight;

    highp vec4 sR = texture2DCv(inputImg.texture, uv + dir);
    highp vec4 sB = texture2DCv(inputImg.texture, uv - dir);
    highp float r = sR.a > 0.0001 ? sR.r / sR.a : orig.r;
    highp float b = sB.a > 0.0001 ? sB.b / sB.a : orig.b;

    highp vec3 proc = mix(vec3(r, orig.g, b), edgeTint.rgb, clamp(weight * 0.25 * edgeTint.a, 0.0, 1.0));
    highp vec3 finalRgb = clamp(mix(orig, proc, clamp(mixAmt, 0.0, 1.0)), 0.0, 1.0);
    gl_FragColor = vec4(finalRgb * a, a);
}
    ]]></shader>
</effect>
""".trimIndent()

@Composable
fun CustomEffectCreatorModal(
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    var xmlContent by remember { mutableStateOf(STARTER_GOLD_MOTION_XML_TEMPLATE) }
    var validationStatus by remember { mutableStateOf<ShaderValidationResult?>(null) }
    var validationBannerText by remember { mutableStateOf<String?>(null) }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            onIntent(WorkspaceIntent.ImportCustomFxUri(uri.toString()))
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground)
                .padding(top = 36.dp, bottom = 16.dp, start = 14.dp, end = 14.dp)
                .testTag("modal_create_custom_fx"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Bar: Title + Import File + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = ZenithEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Create / Import Custom FX",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Zenith Studio .XML, .JSON & .FXPACK Plugin Studio",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ElectricCyan.copy(alpha = 0.14f))
                            .border(1.dp, ElectricCyan, RoundedCornerShape(999.dp))
                            .clickable {
                                importFileLauncher.launch(
                                    arrayOf(
                                        "text/xml",
                                        "application/xml",
                                        "application/json",
                                        "application/zip",
                                        "application/octet-stream",
                                        "*/*"
                                    )
                                )
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("btn_creator_import_file"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileUpload,
                            contentDescription = "Import .XML / .FXPACK",
                            tint = ElectricCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Import .XML / .FXPACK",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, CircleShape)
                            .clickable(onClick = onDismiss)
                            .testTag("btn_close_create_fx_modal"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close",
                            tint = TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Starter Templates & Quick Parameter Snippet Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TemplateActionChip(
                    label = "Template: Neon Pulse",
                    accentColor = ZenithEmerald,
                    onClick = {
                        xmlContent = STARTER_GOLD_MOTION_XML_TEMPLATE
                        validationStatus = null
                    }
                )
                TemplateActionChip(
                    label = "Template: Chromatic Prism",
                    accentColor = ElectricCyan,
                    onClick = {
                        xmlContent = CHROMATIC_PRISM_XML_TEMPLATE
                        validationStatus = null
                    }
                )
                TemplateActionChip(
                    label = "+ <spinner>",
                    accentColor = TextSecondary,
                    onClick = {
                        xmlContent = insertParamSnippetIntoXml(
                            xmlContent,
                            """        <spinner id="customAmt" default="0.5" min="0.0" max="1.0" step="0.01" label="Custom Slider" />"""
                        )
                    }
                )
                TemplateActionChip(
                    label = "+ <color>",
                    accentColor = TextSecondary,
                    onClick = {
                        xmlContent = insertParamSnippetIntoXml(
                            xmlContent,
                            """        <color id="accentColor" default="#FF10B981" label="Accent Color" />"""
                        )
                    }
                )
                TemplateActionChip(
                    label = "+ <switch>",
                    accentColor = TextSecondary,
                    onClick = {
                        xmlContent = insertParamSnippetIntoXml(
                            xmlContent,
                            """        <switch id="enableBoost" default="false" label="Enable Boost" />"""
                        )
                    }
                )
                TemplateActionChip(
                    label = "+ <selector>",
                    accentColor = TextSecondary,
                    onClick = {
                        xmlContent = insertParamSnippetIntoXml(
                            xmlContent,
                            """        <selector id="modeSelect" style="dropdown" default="0" label="Style Mode">
            <choice value="0" label="Mode A" />
            <choice value="1" label="Mode B" />
        </selector>"""
                        )
                    }
                )
            }

            // Validation Status Banner (if run)
            val currentVal = validationStatus
            if (currentVal != null) {
                val borderCol = if (currentVal.isValid) ZenithEmerald else CoralDanger
                val bgCol = if (currentVal.isValid) ZenithEmerald.copy(alpha = 0.12f) else CoralDanger.copy(alpha = 0.12f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgCol)
                        .border(1.dp, borderCol, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (currentVal.isValid) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = borderCol,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = validationBannerText ?: if (currentVal.isValid) {
                                "Shader Sandbox Passed • Uniforms Injected"
                            } else {
                                "Shader Sandbox Blocked Compilation (Line ${currentVal.errorLineNumber ?: "?"})"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = borderCol,
                            fontWeight = FontWeight.Bold
                        )
                        if (!currentVal.isValid && currentVal.errorLog.isNotBlank()) {
                            Text(
                                text = currentVal.errorLog,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            // Monospace Gold Motion XML / GLSL Editor
            OutlinedTextField(
                value = xmlContent,
                onValueChange = {
                    xmlContent = it
                    validationStatus = null
                },
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = TextPrimary
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ZenithEmerald,
                    unfocusedBorderColor = HairlineBorder,
                    focusedContainerColor = ElevatedSlate,
                    unfocusedContainerColor = ElevatedSlate,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("input_custom_fx_xml_editor")
            )

            // Bottom Action Bar: Validate in Sandbox + Save & Apply Effect
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSurface)
                        .border(1.dp, ElectricCyan, RoundedCornerShape(12.dp))
                        .clickable {
                            val parsed = if (xmlContent.trim().startsWith("{")) {
                                GoldMotionXmlParser.parseJsonManifest(xmlContent)
                            } else {
                                GoldMotionXmlParser.parseXmlManifest(xmlContent)
                            }
                            if (parsed == null) {
                                validationStatus = ShaderValidationResult(
                                    isValid = false,
                                    synthesizedGlsl = "",
                                    errorLog = "Could not parse <effect>, <params>, or <shader> block. Check XML/JSON syntax."
                                )
                                validationBannerText = "Manifest Parse Error"
                            } else {
                                val res = GlslUniformInjectorBridge.validateShaderSandbox(parsed)
                                validationStatus = res
                                validationBannerText = if (res.isValid) {
                                    "Valid '${parsed.name}' (${parsed.params.size} params) • Ready for GPU"
                                } else {
                                    "Compile Error in '${parsed.name}' (Line ${res.errorLineNumber ?: "?"})"
                                }
                            }
                        }
                        .testTag("btn_validate_custom_fx_shader"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Validate Shader Sandbox",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ZenithEmerald)
                        .clickable {
                            val parsed = if (xmlContent.trim().startsWith("{")) {
                                GoldMotionXmlParser.parseJsonManifest(xmlContent)
                            } else {
                                GoldMotionXmlParser.parseXmlManifest(xmlContent)
                            }
                            if (parsed == null) {
                                validationStatus = ShaderValidationResult(
                                    isValid = false,
                                    synthesizedGlsl = "",
                                    errorLog = "Invalid <effect> XML or JSON structure."
                                )
                                validationBannerText = "Manifest Parse Error"
                                return@clickable
                            }
                            val res = GlslUniformInjectorBridge.validateShaderSandbox(parsed)
                            validationStatus = res
                            if (!res.isValid) {
                                validationBannerText = "Fix shader errors before saving"
                                return@clickable
                            }
                            CustomEffectRegistry.register(parsed)
                            onIntent(WorkspaceIntent.ImportCustomFxManifestString(xmlContent))
                            onIntent(WorkspaceIntent.AddFxFromCatalog(parsed.toFxCatalogItem()))
                            onDismiss()
                        }
                        .testTag("btn_save_and_apply_custom_fx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = ObsidianBackground,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Save & Apply Effect",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianBackground,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateActionChip(
    label: String,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(CardSurface)
            .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun insertParamSnippetIntoXml(rawXml: String, snippet: String): String {
    val closingTag = "</params>"
    val idx = rawXml.indexOf(closingTag, ignoreCase = true)
    return if (idx >= 0) {
        rawXml.substring(0, idx) + snippet + "\n    " + rawXml.substring(idx)
    } else {
        "$rawXml\n$snippet"
    }
}
