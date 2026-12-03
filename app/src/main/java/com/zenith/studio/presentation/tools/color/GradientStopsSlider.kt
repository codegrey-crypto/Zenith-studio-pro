package com.zenith.studio.presentation.tools.color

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

data class ParsedHexColor(
    val argb: Long,
    val explicitOpacity: Float?,
    val normalizedHex: String
)

object HexColorCodeParser {
    fun parse(raw: String, allowShortHex: Boolean = false): ParsedHexColor? {
        val trimmed = raw.trim().removePrefix("#").trim()
        if (trimmed.isEmpty()) return null
        if (!trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val upper = trimmed.uppercase(Locale.US)
        return when (upper.length) {
            3 -> if (!allowShortHex) null else {
                val expanded = buildString(6) {
                    for (c in upper) {
                        append(c)
                        append(c)
                    }
                }
                val rgb = expanded.toLongOrNull(16) ?: return null
                ParsedHexColor(
                    argb = 0xFF000000L or rgb,
                    explicitOpacity = null,
                    normalizedHex = "#$expanded"
                )
            }
            6 -> {
                val rgb = upper.toLongOrNull(16) ?: return null
                ParsedHexColor(
                    argb = 0xFF000000L or rgb,
                    explicitOpacity = null,
                    normalizedHex = "#$upper"
                )
            }
            8 -> {
                val argb = upper.toLongOrNull(16) ?: return null
                val alpha = (((argb ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f)
                ParsedHexColor(
                    argb = argb,
                    explicitOpacity = alpha,
                    normalizedHex = "#$upper"
                )
            }
            else -> null
        }
    }

    fun format(
        argb: Long,
        opacity: Float = 1f,
        includeAlphaIfTranslucent: Boolean = true
    ): String {
        val rgb = (argb and 0x00FFFFFFL).toInt()
        val alphaByte = (opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return if (includeAlphaIfTranslucent && alphaByte < 255) {
            String.format(Locale.US, "#%02X%06X", alphaByte, rgb)
        } else {
            String.format(Locale.US, "#%06X", rgb)
        }
    }
}

private val QUICK_SWATCHES = listOf(
    0xFFFF3D57L, 0xFFFF9100L, 0xFFFFEA00L, 0xFF00E676L, 0xFF00E5FFL,
    0xFF2979FFL, 0xFF651FFFL, 0xFFD500F9L, 0xFFFFFFFFL, 0xFF0F172AL
)

@Composable
fun HueRingSatBrightWheel(
    hue: Float,
    saturation: Float,
    brightness: Float,
    wheelSize: Dp = 152.dp,
    onHsbChanged: (Float, Float, Float) -> Unit
) {
    val currentHue by rememberUpdatedState(hue)
    val currentSat by rememberUpdatedState(saturation)
    val currentBri by rememberUpdatedState(brightness)
    val currentCallback by rememberUpdatedState(onHsbChanged)

    var dragMode by remember { mutableStateOf(0) } // 0 = undecided, 1 = ring, 2 = inner square

    val sweepColors = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000)
        )
    }

    fun handlePointer(pos: Offset, w: Float, h: Float, isStart: Boolean) {
        val cx = w / 2f
        val cy = h / 2f
        val outerR = w / 2f - 4f
        val ringStroke = w * 0.14f
        val innerR = outerR - ringStroke
        val sqHalf = innerR * 0.66f
        val dx = pos.x - cx
        val dy = pos.y - cy
        val dist = hypot(dx, dy)

        if (isStart) {
            dragMode = if (dist >= innerR - 8f) 1 else 2
        }

        if (dragMode == 1) {
            val ang = (Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 360f) % 360f
            currentCallback(ang, currentSat, currentBri)
        } else {
            val s = ((dx + sqHalf) / (sqHalf * 2f)).coerceIn(0f, 1f)
            val b = (1f - (dy + sqHalf) / (sqHalf * 2f)).coerceIn(0f, 1f)
            currentCallback(currentHue, s, b)
        }
    }

    Canvas(
        modifier = Modifier
            .size(wheelSize)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    handlePointer(offset, size.width.toFloat(), size.height.toFloat(), isStart = true)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        handlePointer(offset, size.width.toFloat(), size.height.toFloat(), isStart = true)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        handlePointer(change.position, size.width.toFloat(), size.height.toFloat(), isStart = false)
                    }
                )
            }
            .testTag("interactive_hsb_color_wheel")
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerR = size.width / 2f - 6f
        val ringStroke = size.width * 0.14f
        val ringMidR = outerR - ringStroke / 2f
        val innerR = outerR - ringStroke
        val sqHalf = innerR * 0.66f
        val sqLeft = cx - sqHalf
        val sqTop = cy - sqHalf
        val sqSize = sqHalf * 2f

        // 1. 360° Hue Ring
        drawCircle(
            brush = Brush.sweepGradient(sweepColors, center = Offset(cx, cy)),
            radius = ringMidR,
            center = Offset(cx, cy),
            style = Stroke(width = ringStroke)
        )

        // 2. Inner Square Saturation/Brightness Plane
        val pureHueInt = android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
        val pureHueColor = Color(pureHueInt)
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.White, pureHueColor),
                startX = sqLeft,
                endX = sqLeft + sqSize
            ),
            topLeft = Offset(sqLeft, sqTop),
            size = Size(sqSize, sqSize)
        )
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startY = sqTop,
                endY = sqTop + sqSize
            ),
            topLeft = Offset(sqLeft, sqTop),
            size = Size(sqSize, sqSize)
        )
        drawRect(
            color = HairlineBorder,
            topLeft = Offset(sqLeft, sqTop),
            size = Size(sqSize, sqSize),
            style = Stroke(width = 1.5f)
        )

        // 3. Hue Ring Handle
        val hueRad = Math.toRadians(hue.toDouble())
        val hx = cx + ringMidR * cos(hueRad).toFloat()
        val hy = cy + ringMidR * sin(hueRad).toFloat()
        drawCircle(color = Color.White, radius = ringStroke * 0.48f, center = Offset(hx, hy))
        drawCircle(color = pureHueColor, radius = ringStroke * 0.34f, center = Offset(hx, hy))
        drawCircle(color = Color.Black, radius = ringStroke * 0.48f, center = Offset(hx, hy), style = Stroke(width = 1.5f))

        // 4. Inner SB Square Handle
        val sx = sqLeft + saturation.coerceIn(0f, 1f) * sqSize
        val sy = sqTop + (1f - brightness.coerceIn(0f, 1f)) * sqSize
        val activeColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
        drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(sx, sy))
        drawCircle(color = activeColor, radius = 5.5.dp.toPx(), center = Offset(sx, sy))
        drawCircle(color = Color.Black, radius = 8.dp.toPx(), center = Offset(sx, sy), style = Stroke(width = 1.5f))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GradientStopsSlider(
    fill: FillStyle,
    onIntent: (WorkspaceIntent) -> Unit,
    customSwatchesArgb: List<Long> = QUICK_SWATCHES,
    modifier: Modifier = Modifier
) {
    val activeStopIdx = fill.selectedStopIndex.coerceIn(0, (fill.stops.size - 1).coerceAtLeast(0))
    val activeStop = fill.stops.getOrNull(activeStopIdx)
    val stopArgb = activeStop?.colorArgb ?: 0xFFFF3D57L
    val activeStopOpacity = activeStop?.resolvedAlpha() ?: 1f
    val clipboardManager = LocalClipboardManager.current
    val currentStopHex = remember(stopArgb, activeStopOpacity) {
        HexColorCodeParser.format(stopArgb, activeStopOpacity, includeAlphaIfTranslucent = true)
    }
    var stopHexInput by remember(activeStopIdx, currentStopHex) { mutableStateOf(currentStopHex) }

    val hsv = remember(stopArgb) {
        FloatArray(3).also {
            android.graphics.Color.colorToHSV(stopArgb.toInt(), it)
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Context-Specific Gradient Geometry & Shader Controls (Module 2)
        when (fill.gradientPattern) {
            GradientPattern.RADIAL, GradientPattern.DIAMOND -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (fill.gradientPattern == GradientPattern.DIAMOND) "Diamond Falloff & Squash Controls" else "Radial Radius, Focal Core & Elliptical Squash",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                        value = (fill.radialOuterRadiusRatio * 100f).coerceIn(5f, 300f),
                        onValueChange = { pct ->
                            onIntent(WorkspaceIntent.UpdateFillStyle(radialOuterRadiusRatio = (pct / 100f).coerceIn(0.05f, 3.0f)))
                        },
                        label = "Outer Radius (%)",
                        valueRange = 5f..300f,
                        step = 1f,
                        unitSuffix = "%",
                        accentColor = ZenithEmerald
                    )
                    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                        value = (fill.radialInnerCoreRatio * 100f).coerceIn(0f, 95f),
                        onValueChange = { pct ->
                            onIntent(WorkspaceIntent.UpdateFillStyle(radialInnerCoreRatio = (pct / 100f).coerceIn(0f, 0.95f)))
                        },
                        label = "Inner Focal Core (%)",
                        valueRange = 0f..95f,
                        step = 1f,
                        unitSuffix = "%",
                        accentColor = ZenithEmerald
                    )
                    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                        value = fill.radialAspectRatio.coerceIn(0.20f, 3.00f),
                        onValueChange = { ratio ->
                            onIntent(WorkspaceIntent.UpdateFillStyle(radialAspectRatio = ratio.coerceIn(0.20f, 3.00f)))
                        },
                        label = "Aspect Ratio / Elliptical Squash",
                        valueRange = 0.20f..3.00f,
                        step = 0.05f,
                        unitSuffix = "x",
                        accentColor = ZenithEmerald
                    )
                }
            }
            GradientPattern.SWEEP, GradientPattern.CONCENTRIC, GradientPattern.SPIRAL -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Center Pivot (Node 1) & Angular Seam (Node 2)",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.Bold
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (fill.sweepSmoothSeam) ZenithEmerald else ObsidianBackground)
                                .border(1.dp, if (fill.sweepSmoothSeam) ZenithEmerald else HairlineBorder, RoundedCornerShape(6.dp))
                                .clickable {
                                    onIntent(WorkspaceIntent.UpdateFillStyle(sweepSmoothSeam = !fill.sweepSmoothSeam))
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (fill.sweepSmoothSeam) "Smooth Seam ✓" else "Hard Seam",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (fill.sweepSmoothSeam) ObsidianBackground else TextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                        value = fill.sweepStartAngleDeg.coerceIn(-180f, 180f),
                        onValueChange = { deg ->
                            onIntent(WorkspaceIntent.UpdateFillStyle(sweepStartAngleDeg = deg.coerceIn(-180f, 180f)))
                        },
                        label = "Start Angle (°)",
                        valueRange = -180f..180f,
                        step = 1f,
                        unitSuffix = "°",
                        accentColor = ZenithEmerald
                    )
                    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                        value = fill.sweepArcSpanDeg.coerceIn(15f, 360f),
                        onValueChange = { span ->
                            onIntent(WorkspaceIntent.UpdateFillStyle(sweepArcSpanDeg = span.coerceIn(15f, 360f)))
                        },
                        label = "Sweep Arc Span (°)",
                        valueRange = 15f..360f,
                        step = 1f,
                        unitSuffix = "°",
                        accentColor = ZenithEmerald
                    )
                }
            }
            GradientPattern.REFLECTED -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
                        value = fill.reflectedRepeatCount.coerceIn(1f, 5f),
                        onValueChange = { rep ->
                            onIntent(WorkspaceIntent.UpdateFillStyle(reflectedRepeatCount = rep.coerceIn(1f, 5f)))
                        },
                        label = "Spread / Mirror Repeat (1x – 5x)",
                        valueRange = 1f..5f,
                        step = 0.25f,
                        unitSuffix = "x",
                        accentColor = ZenithEmerald
                    )
                }
            }
            GradientPattern.LINEAR -> Unit
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Multi-Stop Color Bar", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
            Text(text = "Click on any color block to select & edit its color!", style = MaterialTheme.typography.labelSmall, color = ZenithEmerald)
        }

        val expandedPreviewPairs = remember(fill.stops, fill.gradientInterpolationSpace) {
            com.zenith.studio.domain.color.PerceptualGradientEngine.expandStopsForShader(
                stops = fill.stops,
                space = fill.gradientInterpolationSpace
            ).map { (pos, argb) -> pos to Color(argb.toInt()) }
                .ifEmpty { listOf(0f to Color.Red, 1f to Color.Cyan) }
        }
        val previewBrush = remember(expandedPreviewPairs) {
            Brush.horizontalGradient(colorStops = expandedPreviewPairs.toTypedArray())
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(previewBrush)
                .border(1.dp, ActiveBorderWhite, RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            fill.stops.forEachIndexed { idx, stop ->
                val isStopSel = activeStopIdx == idx
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(stop.colorArgb.toInt()).copy(alpha = stop.resolvedAlpha()))
                        .border(2.dp, if (isStopSel) ActiveBorderWhite else ObsidianBackground, RoundedCornerShape(6.dp))
                        .clickable { onIntent(WorkspaceIntent.UpdateFillStyle(selectedStopIdx = idx)) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "${idx + 1}", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Perceptual Interpolation Space Selector + Reverse & Randomize
        val accent = com.example.ui.theme.StudioThemeManager.currentPalette.primaryAccent
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            com.zenith.studio.domain.color.GradientInterpolationSpace.entries.forEach { space ->
                val isSel = fill.gradientInterpolationSpace == space
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isSel) accent else CardSurface)
                        .border(1.dp, if (isSel) accent else HairlineBorder, RoundedCornerShape(7.dp))
                        .clickable { onIntent(WorkspaceIntent.UpdateFillStyle(interpolationSpace = space)) }
                        .testTag("btn_grad_space_${space.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = space.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(7.dp))
                    .clickable { onIntent(WorkspaceIntent.UpdateFillStyle(reverseStops = true)) }
                    .padding(horizontal = 8.dp)
                    .testTag("btn_grad_reverse"),
                contentAlignment = Alignment.Center
            ) {
                Text("⇄", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(7.dp))
                    .clickable { onIntent(WorkspaceIntent.UpdateFillStyle(randomizeStops = true)) }
                    .padding(horizontal = 8.dp)
                    .testTag("btn_grad_randomize"),
                contentAlignment = Alignment.Center
            ) {
                Text("🎲", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
            }
        }

        // Steps: 2 Way .. 6 Way
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(text = "Steps:", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
            (2..6).forEach { count ->
                val isSel = fill.stops.size == count
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) ZenithEmerald else CardSurface)
                        .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { onIntent(WorkspaceIntent.UpdateFillStyle(stopCount = count)) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$count Way",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Active Gradient Stop #HEX Color Code Bar (Supports #RRGGBB & #AARRGGBB + Copy + Paste)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(stopArgb.toInt()).copy(alpha = activeStopOpacity.coerceIn(0f, 1f)))
                    .border(2.dp, ActiveBorderWhite, RoundedCornerShape(10.dp))
                    .testTag("swatch_gradient_active_stop"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "#${activeStopIdx + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            OutlinedTextField(
                value = stopHexInput,
                onValueChange = { raw ->
                    val filtered = raw.uppercase(Locale.US).filter {
                        it == '#' || it in '0'..'9' || it in 'A'..'F'
                    }.take(9)
                    stopHexInput = filtered
                    val parsed = HexColorCodeParser.parse(filtered, allowShortHex = false)
                    if (parsed != null) {
                        onIntent(
                            WorkspaceIntent.UpdateFillStyle(
                                selectedStopIdx = activeStopIdx,
                                stopColorArgb = parsed.argb,
                                stopOpacity = parsed.explicitOpacity
                            )
                        )
                    }
                },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "#RRGGBB",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                },
                textStyle = TextStyle(
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                ),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ZenithEmerald,
                    unfocusedBorderColor = HairlineBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = ZenithEmerald
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("input_gradient_stop_hex")
            )

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                    .clickable {
                        clipboardManager.setText(AnnotatedString(currentStopHex))
                        onIntent(
                            WorkspaceIntent.ShowStatusMessage(
                                "Stop #${activeStopIdx + 1} hex copied: $currentStopHex"
                            )
                        )
                    }
                    .testTag("btn_gradient_copy_hex"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy Gradient Stop Hex",
                    tint = TextPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                    .clickable {
                        val clipText = clipboardManager.getText()?.text.orEmpty()
                        val parsed = HexColorCodeParser.parse(clipText, allowShortHex = true)
                        if (parsed != null) {
                            stopHexInput = parsed.normalizedHex
                            onIntent(
                                WorkspaceIntent.UpdateFillStyle(
                                    selectedStopIdx = activeStopIdx,
                                    stopColorArgb = parsed.argb,
                                    stopOpacity = parsed.explicitOpacity
                                )
                            )
                            onIntent(
                                WorkspaceIntent.ShowStatusMessage(
                                    "Stop #${activeStopIdx + 1} hex pasted: ${parsed.normalizedHex}"
                                )
                            )
                        } else {
                            onIntent(WorkspaceIntent.ShowStatusMessage("Clipboard does not contain a valid #HEX code"))
                        }
                    }
                    .testTag("btn_gradient_paste_hex"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = "Paste Gradient Stop Hex",
                    tint = TextPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Side-by-Side Color Wheel + Swatches & Eyedropper (no narrow-screen collision)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HueRingSatBrightWheel(
                hue = hsv[0],
                saturation = hsv[1],
                brightness = hsv[2],
                wheelSize = 122.dp
            ) { nh, ns, nb ->
                val cInt = android.graphics.Color.HSVToColor(floatArrayOf(nh, ns, nb))
                val nextArgb = cInt.toLong() and 0xFFFFFFFFL
                onIntent(WorkspaceIntent.UpdateFillStyle(selectedStopIdx = activeStopIdx, stopColorArgb = nextArgb))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Stop #${activeStopIdx + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(ZenithEmerald)
                                .clickable { onIntent(WorkspaceIntent.AddCustomSwatch(stopArgb)) }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("+", style = MaterialTheme.typography.labelSmall, color = ObsidianBackground, fontWeight = FontWeight.ExtraBold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(CardSurface)
                                .border(1.dp, ZenithEmerald, RoundedCornerShape(5.dp))
                                .clickable { onIntent(WorkspaceIntent.SetSwatchesModalOpen(true)) }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .testTag("btn_gradient_expand_swatches")
                        ) {
                            Text("Expand", style = MaterialTheme.typography.labelSmall, color = ZenithEmerald, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    customSwatchesArgb.take(10).chunked(5).forEach { rowSwatches ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            rowSwatches.forEach { swArgb ->
                                val isSameRgb = (swArgb and 0x00FFFFFFL) == (stopArgb and 0x00FFFFFFL)
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color(swArgb.toInt()))
                                        .border(
                                            width = if (isSameRgb) 2.dp else 1.dp,
                                            color = if (isSameRgb) ActiveBorderWhite else HairlineBorder,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            onIntent(WorkspaceIntent.UpdateFillStyle(selectedStopIdx = activeStopIdx, stopColorArgb = swArgb))
                                        }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { onIntent(WorkspaceIntent.ToggleEyedropperMode) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Colorize, contentDescription = "Eyedropper", tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(text = "Eyedropper", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Full-width Stop Opacity Scrubber below so it never collides with Expand or Swatches
        com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
            value = activeStopOpacity.coerceIn(0f, 1f),
            onValueChange = {
                onIntent(
                    WorkspaceIntent.UpdateFillStyle(
                        selectedStopIdx = activeStopIdx,
                        stopOpacity = it
                    )
                )
            },
            label = "Stop Opacity / Alpha",
            valueRange = 0f..1f,
            step = 0.01f,
            unitSuffix = "%",
            accentColor = ZenithEmerald,
            modifier = Modifier.fillMaxWidth().testTag("slider_gradient_stop_opacity")
        )
    }
}
