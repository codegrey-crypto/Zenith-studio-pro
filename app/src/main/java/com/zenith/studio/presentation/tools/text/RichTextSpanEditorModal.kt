package com.zenith.studio.presentation.tools.text

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FontAssetItem
import com.zenith.studio.data.models.FontCatalog
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.data.models.TextSpanStyleItem
import com.zenith.studio.domain.rendering.LazyFontTypefaceCache
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import java.util.Locale
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Live Multi-Span Substring & Selected Text Editor Modal (`RichTextSpanEditorModal.kt`).
 *
 * Implements:
 * 1. Interactive Selectable Text Input Box bound to [TextFieldValue] with `Select All`, `Word`, and `Clear` buttons.
 * 2. Real-Time Multi-Span [AnnotatedString] Live Preview Box with `DARK`, `LIGHT`, and `GRID` background toggles.
 * 3. 4 Sub-Tabs (`Font & Size`, `Color Wheel`, `Style & Glow`, `Spans (N)`) applying strictly to `selection.min until selection.max`.
 *    - `Font & Size` includes an instant real-time Font Search Bar (`Search 300+ fonts...`) + virtualized `LazyRow`.
 *    - `Color Wheel` includes a `Solid Color` | `Gradient Fill` toggle with `Stop 1 (Start Color)`, `Stop 2 (End Color)`, and `Gradient Angle (0°..360°)`.
 * 4. Individual Span Deletion (trash icon removes ONLY `span.id`) plus a separate `Clear All` button.
 */
@Composable
fun RichTextSpanEditorModal(
    layer: LayerModel,
    importedFonts: List<FontAssetItem> = emptyList(),
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    var textFieldValue by remember(layer.id) {
        mutableStateOf(
            TextFieldValue(
                text = layer.textContent,
                selection = TextRange(0, layer.textContent.length)
            )
        )
    }
    var workingSpans by remember(layer.id) {
        mutableStateOf(layer.spans)
    }

    var previewTheme by remember { mutableIntStateOf(0) } // 0 = DARK, 1 = LIGHT, 2 = GRID
    var activeTab by remember { mutableIntStateOf(0) }
    var fontSearchQuery by remember { mutableStateOf("") }

    val currentText = textFieldValue.text
    val rawSelMin = textFieldValue.selection.min.coerceIn(0, currentText.length)
    val rawSelMax = textFieldValue.selection.max.coerceIn(0, currentText.length)
    val effectiveStart = if (rawSelMax > rawSelMin) rawSelMin else 0
    val effectiveEnd = if (rawSelMax > rawSelMin) rawSelMax else currentText.length
    val selectedSubstring = if (effectiveEnd > effectiveStart && currentText.isNotEmpty()) {
        currentText.substring(effectiveStart, effectiveEnd)
    } else ""

    // Inspect active span covering the current selection, or fall back to layer defaults
    val matchingSpan = workingSpans.lastOrNull { it.start == effectiveStart && it.end == effectiveEnd }
        ?: workingSpans.lastOrNull { it.start <= effectiveStart && it.end >= effectiveEnd }

    var selectedSize by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableFloatStateOf(matchingSpan?.fontSizeSp ?: layer.fontSize)
    }
    var selectedFamily by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableStateOf(matchingSpan?.fontFamily ?: layer.fontFamily)
    }
    var selectedFontAssetId by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableStateOf(matchingSpan?.fontAssetId ?: layer.fontAssetId)
    }
    var selectedCustomFontPath by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableStateOf(matchingSpan?.customFontPath ?: layer.customFontPath)
    }
    var hasExplicitSpanColor by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableStateOf(matchingSpan?.colorArgb != null || matchingSpan?.isGradient == true)
    }
    var selectedColorArgb by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        val defaultLayerStart = if (layer.fill.mode == FillMode.GRADIENT && layer.fill.stops.isNotEmpty()) {
            layer.fill.stops.first().colorArgb
        } else {
            layer.fill.solidColorArgb
        }
        mutableLongStateOf(matchingSpan?.colorArgb ?: defaultLayerStart)
    }
    var selectedIsGradient by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableStateOf(matchingSpan?.isGradient ?: false)
    }
    var selectedGradientEndColorArgb by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        val defaultLayerEnd = if (layer.fill.mode == FillMode.GRADIENT && layer.fill.stops.size >= 2) {
            layer.fill.stops.last().colorArgb
        } else {
            0xFF00E5FFL
        }
        mutableLongStateOf(matchingSpan?.gradientEndColorArgb ?: defaultLayerEnd)
    }
    var selectedGradientAngle by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableFloatStateOf(matchingSpan?.gradientAngle ?: 0f)
    }
    var activeGradientStopIndex by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableIntStateOf(0) // 0 = Stop 1 (Start Color), 1 = Stop 2 (End Color)
    }
    var selectedHighlightArgb by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableLongStateOf(matchingSpan?.bgHighlightColorArgb ?: 0x00000000L)
    }
    var selectedBold by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableStateOf(matchingSpan?.isBold ?: layer.isBold)
    }
    var selectedItalic by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableStateOf(matchingSpan?.isItalic ?: layer.isItalic)
    }
    var selectedUnderline by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableStateOf(matchingSpan?.isUnderlined ?: layer.isUnderlined)
    }
    var selectedStrikethrough by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableStateOf(matchingSpan?.isStrikethrough ?: false)
    }
    var selectedGlow by remember(matchingSpan?.id, effectiveStart, effectiveEnd) {
        mutableFloatStateOf(matchingSpan?.glowRadius ?: layer.glowRadius)
    }

    fun syncAndCommit(nextText: String, nextSpans: List<TextSpanStyleItem>) {
        val clamped = nextSpans
            .map { s ->
                s.copy(
                    start = s.start.coerceIn(0, nextText.length),
                    end = s.end.coerceIn(0, nextText.length)
                )
            }
            .filter { it.end > it.start }
        workingSpans = clamped
        onIntent(WorkspaceIntent.UpdateLayerTextAndSpans(nextText, clamped))
    }

    fun applyStyleToSelection(
        fontSize: Float = selectedSize,
        fontFamily: StudioFontFamily = selectedFamily,
        fontAssetId: String = selectedFontAssetId,
        customFontPath: String? = selectedCustomFontPath,
        explicitColor: Boolean = hasExplicitSpanColor,
        colorArgb: Long = selectedColorArgb,
        isGradient: Boolean = selectedIsGradient,
        gradientEndColorArgb: Long = selectedGradientEndColorArgb,
        gradientAngle: Float = selectedGradientAngle,
        highlightArgb: Long = selectedHighlightArgb,
        isBold: Boolean = selectedBold,
        isItalic: Boolean = selectedItalic,
        isUnderline: Boolean = selectedUnderline,
        isStrikethrough: Boolean = selectedStrikethrough,
        glowRadius: Float = selectedGlow
    ) {
        if (currentText.isEmpty() || effectiveEnd <= effectiveStart) return
        val existingExact = workingSpans.firstOrNull { it.start == effectiveStart && it.end == effectiveEnd }
        val endHex = String.format(Locale.US, "#%06X", (gradientEndColorArgb and 0xFFFFFFL))
        val updatedSpan = TextSpanStyleItem(
            id = existingExact?.id ?: "span_${UUID.randomUUID().toString().take(6)}",
            start = effectiveStart,
            end = effectiveEnd,
            fontSizeSp = fontSize.coerceIn(8f, 1000f),
            fontFamily = fontFamily,
            fontAssetId = fontAssetId,
            customFontPath = customFontPath,
            colorArgb = if (explicitColor || isGradient) colorArgb else existingExact?.colorArgb,
            isGradient = isGradient,
            gradientEndColorArgb = if (isGradient) gradientEndColorArgb else existingExact?.gradientEndColorArgb,
            gradientEndColorHex = if (isGradient) endHex else existingExact?.gradientEndColorHex,
            gradientAngle = gradientAngle,
            bgHighlightColorArgb = highlightArgb,
            isBold = isBold,
            isItalic = isItalic,
            isUnderlined = isUnderline,
            isStrikethrough = isStrikethrough,
            glowRadius = glowRadius.coerceIn(0f, 80f)
        )
        val nextList = workingSpans.filterNot { it.start == effectiveStart && it.end == effectiveEnd } + updatedSpan
        syncAndCommit(currentText, nextList)
    }

    // Build real-time multi-span AnnotatedString for the Live Preview card
    val annotatedPreview: AnnotatedString = remember(
        currentText,
        workingSpans,
        layer.fontSize,
        layer.fontFamily,
        layer.fontAssetId,
        layer.customFontPath,
        layer.fill,
        layer.isBold,
        layer.isItalic,
        layer.isUnderlined,
        layer.glowRadius,
        previewTheme
    ) {
        buildAnnotatedString {
            val displayStr = currentText.ifEmpty { " " }
            append(displayStr)

            val baseFont = FontCatalog.resolveComposeFontFamily(
                fontAssetId = layer.fontAssetId,
                fallbackFamily = layer.fontFamily,
                customFilePath = layer.customFontPath
            )
            val baseColor = Color(layer.fill.solidColorArgb.toInt()).let { c ->
                if (previewTheme == 1 && layer.fill.solidColorArgb == 0xFFFFFFFFL) Color(0xFF0F172A) else c.copy(alpha = 1f)
            }
            val baseScale = 0.55f
            val baseFontSize = (layer.fontSize * baseScale).coerceIn(12f, 54f).sp
            val baseWeight = if (layer.isBold) FontWeight.Bold else FontWeight.Normal
            val baseStyle = if (layer.isItalic) FontStyle.Italic else FontStyle.Normal
            val baseDeco = if (layer.isUnderlined) TextDecoration.Underline else TextDecoration.None
            val baseShadow = if (layer.glowRadius > 0.5f) {
                Shadow(color = baseColor, offset = Offset.Zero, blurRadius = layer.glowRadius)
            } else null

            if (layer.fill.mode == FillMode.GRADIENT && layer.fill.stops.size >= 2) {
                val gradColors = layer.fill.stops.sortedBy { it.position }.map {
                    Color(it.colorArgb.toInt()).copy(alpha = it.resolvedAlpha().coerceIn(0.15f, 1f))
                }
                addStyle(
                    style = SpanStyle(
                        brush = Brush.linearGradient(colors = gradColors),
                        fontFamily = baseFont,
                        fontSize = baseFontSize,
                        fontWeight = baseWeight,
                        fontStyle = baseStyle,
                        textDecoration = baseDeco,
                        shadow = baseShadow
                    ),
                    start = 0,
                    end = displayStr.length
                )
            } else {
                addStyle(
                    style = SpanStyle(
                        fontFamily = baseFont,
                        fontSize = baseFontSize,
                        color = baseColor,
                        fontWeight = baseWeight,
                        fontStyle = baseStyle,
                        textDecoration = baseDeco,
                        shadow = baseShadow
                    ),
                    start = 0,
                    end = displayStr.length
                )
            }

            for (span in workingSpans) {
                val s = span.start.coerceIn(0, displayStr.length)
                val e = span.end.coerceIn(0, displayStr.length)
                if (e > s) {
                    val spanFont = FontCatalog.resolveComposeFontFamily(
                        fontAssetId = span.fontAssetId.ifBlank { layer.fontAssetId },
                        fallbackFamily = span.fontFamily ?: layer.fontFamily,
                        customFilePath = span.customFontPath ?: layer.customFontPath
                    )
                    val startCol = Color((span.colorArgb ?: layer.fill.solidColorArgb).toInt()).copy(alpha = 1f)
                    val bgArgb = span.bgHighlightColorArgb ?: 0L
                    val bgHighlight = if ((bgArgb ushr 24) > 0L) {
                        Color(bgArgb.toInt())
                    } else Color.Unspecified
                    val decorations = mutableListOf<TextDecoration>()
                    if (span.isUnderlined) decorations.add(TextDecoration.Underline)
                    if (span.isStrikethrough) decorations.add(TextDecoration.LineThrough)
                    val combinedDeco = if (decorations.isEmpty()) TextDecoration.None else TextDecoration.combine(decorations)
                    val spanSizeSp = span.fontSizeSp ?: layer.fontSize
                    val shadowSpec = if (span.glowRadius > 0.5f) {
                        Shadow(color = startCol, offset = Offset.Zero, blurRadius = span.glowRadius * 1.2f)
                    } else null

                    if (span.isGradient) {
                        val endCol = Color((span.gradientEndColorArgb ?: 0xFF00E5FFL).toInt()).copy(alpha = 1f)
                        val rad = Math.toRadians(span.gradientAngle.toDouble())
                        val gx = cos(rad).toFloat() * 160f
                        val gy = sin(rad).toFloat() * 160f
                        val spanBrush = Brush.linearGradient(
                            colors = listOf(startCol, endCol),
                            start = Offset(80f - gx, 40f - gy),
                            end = Offset(80f + gx, 40f + gy)
                        )
                        addStyle(
                            style = SpanStyle(
                                brush = spanBrush,
                                fontFamily = spanFont,
                                fontSize = (spanSizeSp * baseScale).coerceIn(10f, 64f).sp,
                                background = bgHighlight,
                                fontWeight = if (span.isBold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (span.isItalic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = combinedDeco,
                                shadow = shadowSpec
                            ),
                            start = s,
                            end = e
                        )
                    } else if (span.colorArgb != null || layer.fill.mode != FillMode.GRADIENT) {
                        addStyle(
                            style = SpanStyle(
                                fontFamily = spanFont,
                                fontSize = (spanSizeSp * baseScale).coerceIn(10f, 64f).sp,
                                color = startCol,
                                background = bgHighlight,
                                fontWeight = if (span.isBold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (span.isItalic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = combinedDeco,
                                shadow = shadowSpec
                            ),
                            start = s,
                            end = e
                        )
                    } else {
                        // Preserve layer's full-layer gradient when span only modifies font/size/style!
                        addStyle(
                            style = SpanStyle(
                                fontFamily = spanFont,
                                fontSize = (spanSizeSp * baseScale).coerceIn(10f, 64f).sp,
                                background = bgHighlight,
                                fontWeight = if (span.isBold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (span.isItalic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = combinedDeco,
                                shadow = shadowSpec
                            ),
                            start = s,
                            end = e
                        )
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 690.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(24.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
                .testTag("modal_rich_text_span_editor"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Text & Font Editor",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ZenithEmerald)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "LIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianBackground,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            // 1. INTERACTIVE SELECTABLE TEXT INPUT BOX (TOP)
            OutlinedTextField(
                value = textFieldValue,
                onValueChange = { nextVal ->
                    val textChanged = nextVal.text != textFieldValue.text
                    textFieldValue = nextVal
                    if (textChanged) {
                        syncAndCommit(nextVal.text, workingSpans)
                    }
                },
                label = {
                    Text(
                        text = "Drag handles or tap to select words/letters to style",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                },
                singleLine = false,
                minLines = 2,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ZenithEmerald,
                    unfocusedBorderColor = HairlineBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = CardSurface,
                    unfocusedContainerColor = CardSurface
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_rich_span_selectable_text")
            )

            // Selection range indicator + Select All | Word | Clear buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val previewClipped = if (selectedSubstring.length > 18) {
                    selectedSubstring.take(18) + "…"
                } else selectedSubstring
                Text(
                    text = "Selected: \"$previewClipped\" ($effectiveStart..$effectiveEnd)",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenithEmerald,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable {
                                textFieldValue = textFieldValue.copy(
                                    selection = TextRange(0, currentText.length)
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("btn_span_select_all")
                    ) {
                        Text(text = "Select All", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable {
                                if (currentText.isNotEmpty()) {
                                    val cursor = rawSelMin.coerceIn(0, (currentText.length - 1).coerceAtLeast(0))
                                    var wStart = cursor
                                    var wEnd = cursor
                                    while (wStart > 0 && !currentText[wStart - 1].isWhitespace()) wStart--
                                    while (wEnd < currentText.length && !currentText[wEnd].isWhitespace()) wEnd++
                                    if (wEnd > wStart) {
                                        textFieldValue = textFieldValue.copy(selection = TextRange(wStart, wEnd))
                                    }
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("btn_span_select_word")
                    ) {
                        Text(text = "Word", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CoralDanger.copy(alpha = 0.22f))
                            .border(1.dp, CoralDanger, RoundedCornerShape(8.dp))
                            .clickable {
                                val nextSpans = workingSpans.filterNot {
                                    it.start == effectiveStart && it.end == effectiveEnd
                                }
                                syncAndCommit(currentText, nextSpans)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("btn_span_clear_selection")
                    ) {
                        Text(text = "Clear", style = MaterialTheme.typography.labelSmall, color = CoralDanger, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 2. REAL-TIME LIVE PREVIEW BOX (MIDDLE)
            val previewBgColor = when (previewTheme) {
                1 -> Color(0xFFF1F5F9)
                2 -> Color(0xFF141E28)
                else -> ObsidianBackground
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(previewBgColor)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            ) {
                if (previewTheme == 2) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val step = 18.dp.toPx()
                        var x = 0f
                        while (x < size.width) {
                            drawLine(Color.White.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, size.height), 1f)
                            x += step
                        }
                        var y = 0f
                        while (y < size.height) {
                            drawLine(Color.White.copy(alpha = 0.06f), Offset(0f, y), Offset(size.width, y), 1f)
                            y += step
                        }
                    }
                }
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "REAL-TIME LIVE PREVIEW",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (previewTheme == 1) Color(0xFF475569) else TextMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("DARK", "LIGHT", "GRID").forEachIndexed { idx, tName ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (previewTheme == idx) ZenithEmerald else Color.Transparent)
                                        .clickable { previewTheme = idx }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = tName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (previewTheme == idx) ObsidianBackground else if (previewTheme == 1) Color(0xFF1E293B) else TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = annotatedPreview,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rich_span_live_preview_text")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Length: ${currentText.length} chars   Spans: ${workingSpans.size}   Size: ${selectedSize.roundToInt()}pt",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (previewTheme == 1) Color(0xFF64748B) else TextMuted
                    )
                }
            }

            // 3. 4 SUB-TABS APPLYING STRICTLY TO THE ACTIVE SELECTION RANGE
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Font & Size", "Color Wheel", "Style & Glow", "Spans (${workingSpans.size})").forEachIndexed { idx, tabTitle ->
                    val isSel = activeTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) ActiveBorderWhite else CardSurface)
                            .clickable { activeTab = idx }
                            .padding(vertical = 8.dp)
                            .testTag("tab_rich_span_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tabTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            when (activeTab) {
                0 -> {
                    // TAB 0: FONT & SIZE
                    PrecisionJogWheel(
                        label = "Size for Selection",
                        value = selectedSize.coerceIn(12f, 1000f),
                        onValueChange = {
                            selectedSize = it
                            applyStyleToSelection(fontSize = it)
                        },
                        valueRange = 12f..1000f,
                        step = 1f,
                        unitSuffix = " pt",
                        testTag = "slider_typo_preset_size",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(16f, 32f, 64f, 100f, 200f, 500f, 1000f).forEach { pt ->
                            val isPtSel = kotlin.math.abs(selectedSize - pt) < 0.5f
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isPtSel) ZenithEmerald else CardSurface)
                                    .border(1.dp, if (isPtSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedSize = pt
                                        applyStyleToSelection(fontSize = pt)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("chip_span_size_${pt.toInt()}")
                            ) {
                                Text(
                                    text = "${pt.toInt()}pt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isPtSel) ObsidianBackground else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (importedFonts.isNotEmpty()) {
                        val filteredCustomFonts = remember(fontSearchQuery, importedFonts) {
                            val q = fontSearchQuery.trim()
                            if (q.isEmpty()) {
                                importedFonts
                            } else {
                                importedFonts.filter { font ->
                                    font.name.contains(q, ignoreCase = true) ||
                                        font.category.contains(q, ignoreCase = true)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "CUSTOM & DOWNLOADED FONTS (${filteredCustomFonts.size}/${importedFonts.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Instant Font Search Bar directly above CUSTOM & DOWNLOADED FONTS
                        OutlinedTextField(
                            value = fontSearchQuery,
                            onValueChange = { fontSearchQuery = it },
                            placeholder = {
                                Text(
                                    text = "Search ${importedFonts.size}+ fonts...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search Custom Fonts",
                                    tint = ZenithEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            trailingIcon = {
                                if (fontSearchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { fontSearchQuery = "" },
                                        modifier = Modifier.size(28.dp).testTag("btn_clear_span_font_search")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear Font Search",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ZenithEmerald,
                                unfocusedBorderColor = HairlineBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedContainerColor = CardSurface,
                                unfocusedContainerColor = CardSurface
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_search_span_custom_fonts")
                        )

                        if (filteredCustomFonts.isEmpty()) {
                            Text(
                                text = "No custom fonts matching \"$fontSearchQuery\".",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        } else {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lazy_row_span_custom_fonts"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(
                                    items = filteredCustomFonts,
                                    key = { it.id },
                                    contentType = { "span_font_chip" }
                                ) { fontItem ->
                                    val chipFamily = LazyFontTypefaceCache.rememberComposeFontFamilyAsync(
                                        path = fontItem.customFilePath,
                                        fallback = FontFamily.SansSerif
                                    )
                                    val isSelFont = selectedFontAssetId == fontItem.id
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSelFont) ZenithEmerald.copy(alpha = 0.2f) else CardSurface)
                                            .border(1.dp, if (isSelFont) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                                            .clickable {
                                                selectedFamily = fontItem.mappedStudioFamily
                                                selectedFontAssetId = fontItem.id
                                                selectedCustomFontPath = fontItem.customFilePath
                                                applyStyleToSelection(
                                                    fontFamily = fontItem.mappedStudioFamily,
                                                    fontAssetId = fontItem.id,
                                                    customFontPath = fontItem.customFilePath
                                                )
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("span_custom_font_chip_${fontItem.id}")
                                    ) {
                                        Text(
                                            text = fontItem.name,
                                            fontFamily = chipFamily,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (isSelFont) ZenithEmerald else TextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(text = "STANDARD FONT FAMILIES", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioFontFamily.entries.forEach { fam ->
                            val isFam = selectedFamily == fam && selectedCustomFontPath == null
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isFam) CardSurfaceElevated else CardSurface)
                                    .border(1.dp, if (isFam) ActiveBorderWhite else HairlineBorder, RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedFamily = fam
                                        selectedFontAssetId = ""
                                        selectedCustomFontPath = null
                                        applyStyleToSelection(
                                            fontFamily = fam,
                                            fontAssetId = "",
                                            customFontPath = null
                                        )
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = fam.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                1 -> {
                    // TAB 1: COLOR WHEEL + SOLID COLOR | GRADIENT FILL TOGGLE
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(false to "Solid Color", true to "Gradient Fill").forEach { (isGradMode, modeLabel) ->
                            val isModeSelected = selectedIsGradient == isGradMode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isModeSelected) ZenithEmerald else CardSurface)
                                    .border(1.dp, if (isModeSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedIsGradient = isGradMode
                                        hasExplicitSpanColor = true
                                        applyStyleToSelection(
                                            explicitColor = true,
                                            isGradient = isGradMode
                                        )
                                    }
                                    .padding(vertical = 8.dp)
                                    .testTag(if (isGradMode) "btn_span_fill_gradient" else "btn_span_fill_solid"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = modeLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isModeSelected) ObsidianBackground else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (selectedIsGradient) {
                        // Two selectable Color Stop pills: Stop 1 (Start Color) & Stop 2 (End Color)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                0 to ("Stop 1 (Start Color)" to selectedColorArgb),
                                1 to ("Stop 2 (End Color)" to selectedGradientEndColorArgb)
                            ).forEach { (stopIdx, pair) ->
                                val (stopLabel, stopArgb) = pair
                                val isStopSel = activeGradientStopIndex == stopIdx
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isStopSel) CardSurfaceElevated else CardSurface)
                                        .border(
                                            width = if (isStopSel) 1.5.dp else 1.dp,
                                            color = if (isStopSel) ActiveBorderWhite else HairlineBorder,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable { activeGradientStopIndex = stopIdx }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("btn_span_stop_${stopIdx + 1}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(Color(stopArgb.toInt()).copy(alpha = 1f))
                                            .border(1.dp, ActiveBorderWhite, CircleShape)
                                    )
                                    Text(
                                        text = stopLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isStopSel) TextPrimary else TextSecondary,
                                        fontWeight = if (isStopSel) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }

                        PrecisionJogWheel(
                            label = "Gradient Angle",
                            value = selectedGradientAngle.coerceIn(0f, 360f),
                            onValueChange = { nextAngle ->
                                selectedGradientAngle = nextAngle
                                hasExplicitSpanColor = true
                                applyStyleToSelection(
                                    explicitColor = true,
                                    isGradient = true,
                                    gradientAngle = nextAngle
                                )
                            },
                            valueRange = 0f..360f,
                            step = 1f,
                            unitSuffix = "°",
                            accentColor = ElectricCyan,
                            testTag = "slider_span_gradient_angle",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    val activeWheelColorArgb = if (selectedIsGradient && activeGradientStopIndex == 1) {
                        selectedGradientEndColorArgb
                    } else {
                        selectedColorArgb
                    }

                    SpanHsvColorWheelSection(
                        selectedColorArgb = activeWheelColorArgb,
                        onColorChanged = { nextColor ->
                            hasExplicitSpanColor = true
                            if (selectedIsGradient && activeGradientStopIndex == 1) {
                                selectedGradientEndColorArgb = nextColor
                                applyStyleToSelection(
                                    explicitColor = true,
                                    isGradient = true,
                                    gradientEndColorArgb = nextColor
                                )
                            } else {
                                selectedColorArgb = nextColor
                                applyStyleToSelection(
                                    explicitColor = true,
                                    colorArgb = nextColor
                                )
                            }
                        }
                    )
                }

                2 -> {
                    // TAB 2: STYLE & GLOW (B, I, U, S + Highlight Background Chips + Neon Glow)
                    Text(text = "Substring Format Toggles", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormatToggleBox(
                            label = "B",
                            isActive = selectedBold,
                            isBold = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedBold = !selectedBold
                                applyStyleToSelection(isBold = selectedBold)
                            }
                        )
                        FormatToggleBox(
                            label = "I",
                            isActive = selectedItalic,
                            isItalic = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedItalic = !selectedItalic
                                applyStyleToSelection(isItalic = selectedItalic)
                            }
                        )
                        FormatToggleBox(
                            label = "U",
                            isActive = selectedUnderline,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedUnderline = !selectedUnderline
                                applyStyleToSelection(isUnderline = selectedUnderline)
                            }
                        )
                        FormatToggleBox(
                            label = "S",
                            isActive = selectedStrikethrough,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedStrikethrough = !selectedStrikethrough
                                applyStyleToSelection(isStrikethrough = selectedStrikethrough)
                            }
                        )
                    }

                    Text(text = "Text Highlight / Background Color", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val highlightOptions = listOf(
                            "Yellow" to 0xFFFFEA00L,
                            "Cyan" to 0xFF00E5FFL,
                            "Magenta" to 0xFFFF4081L,
                            "Emerald" to 0xFF00E676L,
                            "Dark" to 0xFF0F172AL,
                            "Custom" to (selectedColorArgb or 0xFF000000L),
                            "Clear" to 0x00000000L
                        )
                        highlightOptions.forEach { (lbl, argb) ->
                            val isHiSel = selectedHighlightArgb == argb
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isHiSel) ZenithEmerald.copy(alpha = 0.22f) else CardSurface)
                                    .border(1.dp, if (isHiSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedHighlightArgb = argb
                                        applyStyleToSelection(highlightArgb = argb)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    if (argb != 0x00000000L) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(Color(argb.toInt()))
                                        )
                                    }
                                    Text(
                                        text = lbl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isHiSel) ZenithEmerald else TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    PrecisionJogWheel(
                        label = "Neon Glow Radius",
                        value = selectedGlow.coerceIn(0f, 60f),
                        onValueChange = {
                            selectedGlow = it
                            applyStyleToSelection(glowRadius = it)
                        },
                        valueRange = 0f..60f,
                        step = 1f,
                        unitSuffix = " px",
                        accentColor = ElectricCyan,
                        testTag = "slider_typo_preset_glow",
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                3 -> {
                    // TAB 3: SPANS (N) — Individual Span Deletion + Clear All
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${workingSpans.size} Active Substring Span(s)",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        if (workingSpans.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CoralDanger.copy(alpha = 0.2f))
                                    .border(1.dp, CoralDanger, RoundedCornerShape(8.dp))
                                    .clickable {
                                        syncAndCommit(currentText, emptyList())
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("btn_clear_all_spans")
                            ) {
                                Text(
                                    text = "Clear All",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CoralDanger,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (workingSpans.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CardSurface)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Select any word or characters above and adjust Font, Size, Color, or Style to create a span.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            workingSpans.forEach { span ->
                                val s = span.start.coerceIn(0, currentText.length)
                                val e = span.end.coerceIn(0, currentText.length)
                                val snippet = if (e > s) currentText.substring(s, e) else ""
                                val isRangeSelected = effectiveStart == s && effectiveEnd == e
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isRangeSelected) CardSurfaceElevated else CardSurface)
                                        .border(1.dp, if (isRangeSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                                        .clickable {
                                            textFieldValue = textFieldValue.copy(selection = TextRange(s, e))
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                        .testTag("span_row_${span.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        val startSwCol = Color((span.colorArgb ?: layer.fill.solidColorArgb).toInt()).copy(alpha = 1f)
                                        if (span.isGradient) {
                                            val endSwCol = Color((span.gradientEndColorArgb ?: 0xFF00E5FFL).toInt()).copy(alpha = 1f)
                                            Box(
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .background(Brush.linearGradient(listOf(startSwCol, endSwCol)))
                                                    .border(1.dp, HairlineBorder, CircleShape)
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .background(startSwCol)
                                                    .border(1.dp, HairlineBorder, CircleShape)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = "\"$snippet\" [$s..$e]",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = TextPrimary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${(span.fontSizeSp ?: layer.fontSize).roundToInt()}pt • ${(span.fontFamily ?: layer.fontFamily).label}" +
                                                    (if (span.isGradient) " • Gradient (${span.gradientAngle.roundToInt()}°)" else "") +
                                                    (if (span.isBold) " • Bold" else "") +
                                                    (if (span.isItalic) " • Italic" else "") +
                                                    (if (span.isUnderlined) " • Underline" else "") +
                                                    (if (span.isStrikethrough) " • Strike" else ""),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            // Delete ONLY this single span by id
                                            val remaining = workingSpans.filter { it.id != span.id }
                                            syncAndCommit(currentText, remaining)
                                        },
                                        modifier = Modifier
                                            .size(30.dp)
                                            .testTag("btn_delete_span_${span.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete Span",
                                            tint = CoralDanger,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    syncAndCommit(currentText, workingSpans)
                    onDismiss()
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ActiveBorderWhite, contentColor = ObsidianBackground),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_rich_span_done")
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "DONE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SpanHsvColorWheelSection(
    selectedColorArgb: Long,
    onColorChanged: (Long) -> Unit
) {
    val initialHsv = remember(selectedColorArgb) {
        val out = FloatArray(3)
        android.graphics.Color.colorToHSV(selectedColorArgb.toInt(), out)
        out
    }
    var hue by remember(selectedColorArgb) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(selectedColorArgb) { mutableFloatStateOf(initialHsv[1]) }
    var valueBr by remember(selectedColorArgb) { mutableFloatStateOf(initialHsv[2].coerceAtLeast(0.15f)) }
    var hexText by remember(selectedColorArgb) {
        mutableStateOf(String.format(Locale.US, "#%06X", (selectedColorArgb and 0xFFFFFFL)))
    }

    fun emitHsv(h: Float, s: Float, v: Float) {
        val argbInt = android.graphics.Color.HSVToColor(255, floatArrayOf(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))
        val longArgb = argbInt.toLong() and 0xFFFFFFFFL
        hexText = String.format(Locale.US, "#%06X", (longArgb and 0xFFFFFFL))
        onColorChanged(longArgb)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Interactive HSV Wheel Canvas
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .pointerInput(selectedColorArgb) {
                        fun updateFromOffset(pt: Offset) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val r = min(cx, cy).coerceAtLeast(1f)
                            val dx = pt.x - cx
                            val dy = pt.y - cy
                            val deg = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 360f) % 360f)
                            val sat = (hypot(dx.toDouble(), dy.toDouble()).toFloat() / r).coerceIn(0f, 1f)
                            hue = deg
                            saturation = sat
                            emitHsv(hue, saturation, valueBr)
                        }
                        detectTapGestures { updateFromOffset(it) }
                    }
                    .pointerInput(selectedColorArgb) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val pt = change.position
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val r = min(cx, cy).coerceAtLeast(1f)
                            val dx = pt.x - cx
                            val dy = pt.y - cy
                            hue = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 360f) % 360f)
                            saturation = (hypot(dx.toDouble(), dy.toDouble()).toFloat() / r).coerceIn(0f, 1f)
                            emitHsv(hue, saturation, valueBr)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(110.dp)) {
                    val radius = size.minDimension / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val sweepColors = listOf(
                        Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                    )
                    drawCircle(brush = Brush.sweepGradient(sweepColors, center = center), radius = radius, center = center)
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color.White, Color.Transparent), center = center, radius = radius),
                        radius = radius,
                        center = center
                    )
                    val rad = Math.toRadians(hue.toDouble())
                    val dist = saturation * radius
                    val thumb = Offset(
                        center.x + (cos(rad) * dist).toFloat(),
                        center.y + (sin(rad) * dist).toFloat()
                    )
                    drawCircle(color = Color.Black, radius = 7.dp.toPx(), center = thumb)
                    drawCircle(color = Color.White, radius = 5.dp.toPx(), center = thumb)
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { raw ->
                        hexText = raw
                        val cleaned = raw.trim().removePrefix("#")
                        if (cleaned.length == 6) {
                            cleaned.toLongOrNull(16)?.let { rgb ->
                                onColorChanged(0xFF000000L or rgb)
                            }
                        }
                    },
                    label = { Text("HEX Color", style = MaterialTheme.typography.labelSmall) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ZenithEmerald,
                        unfocusedBorderColor = HairlineBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = CardSurface,
                        unfocusedContainerColor = CardSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                PrecisionJogWheel(
                    label = "Brightness",
                    value = (valueBr * 100f).coerceIn(0f, 100f),
                    onValueChange = { pct ->
                        valueBr = (pct / 100f).coerceIn(0f, 1f)
                        emitHsv(hue, saturation, valueBr)
                    },
                    valueRange = 0f..100f,
                    step = 1f,
                    unitSuffix = "%",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Quick Swatches
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                0xFF0F172AL, 0xFFFFFFFFL, 0xFF00E676L, 0xFF00E5FFL,
                0xFFFFD600L, 0xFFFF5252L, 0xFFFF4081L, 0xFF7C4DFFL, 0xFFFF9100L
            ).forEach { col ->
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(col.toInt()))
                        .border(
                            width = 2.dp,
                            color = if ((selectedColorArgb and 0xFFFFFFL) == (col and 0xFFFFFFL)) ActiveBorderWhite else HairlineBorder,
                            shape = CircleShape
                        )
                        .clickable { onColorChanged(col) }
                )
            }
        }
    }
}
