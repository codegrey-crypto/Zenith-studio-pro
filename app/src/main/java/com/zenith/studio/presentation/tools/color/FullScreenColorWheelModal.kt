package com.zenith.studio.presentation.tools.color

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.zenith.studio.domain.color.ColorMath
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val FULL_WHEEL_DEFAULT_SWATCHES = listOf(
    0xFFFFFFFFL, 0xFF0F172AL, 0xFFFF3D57L, 0xFFFF6D00L,
    0xFFFFD600L, 0xFF00E676L, 0xFF00E5FFL, 0xFF2979FFL,
    0xFF7C4DFFL, 0xFFD500F9L, 0xFFFF4081L, 0xFF94A3B8L
)

/**
 * Full-Screen Precision Color Studio Modal (`delphi.tools`-inspired, pure zero-dependency Kotlin).
 * Features:
 * - Circular 360° Hue Ring with centered preview swatch, copyable `#HEX (Alpha%)`, & live WCAG 2.1 contrast badge
 * - Multi-Space Precision Tabs: `RGB | HSL | HSV | OKLCH` with gradient-tinted channel sliders
 * - Live synced preview callbacks so Color Helper PiP, inline Fill panel, and Canvas never desync
 */
@Composable
fun FullScreenColorWheelModal(
    initialColorArgb: Long,
    initialAlpha: Float,
    savedSwatchesArgb: List<Long>,
    onLivePreview: (Long, Float) -> Unit,
    onCommitColor: (Long, Float) -> Unit,
    onEyedropperClick: () -> Unit,
    onDismiss: () -> Unit,
    backgroundColorArgb: Long = 0xFF0F172AL,
    onOpenColorHelper: (() -> Unit)? = null
) {
    val palette = StudioThemeManager.currentPalette
    val accent = palette.primaryAccent
    val onAccent = if ((accent.red * 0.299f + accent.green * 0.587f + accent.blue * 0.114f) > 0.55f) {
        Color(0xFF090D12)
    } else {
        Color.White
    }

    var currentRgb by remember { mutableLongStateOf(0xFF000000L or (initialColorArgb and 0xFFFFFFL)) }
    var alpha by remember { mutableFloatStateOf(initialAlpha.coerceIn(0f, 1f)) }
    var activeSpace by remember { mutableStateOf(ColorMath.ColorSpaceTab.OKLCH) }

    LaunchedEffect(initialColorArgb) {
        currentRgb = 0xFF000000L or (initialColorArgb and 0xFFFFFFL)
    }
    LaunchedEffect(initialAlpha) {
        alpha = initialAlpha.coerceIn(0f, 1f)
    }

    fun emitLive(nextRgb: Long, nextAlpha: Float = alpha) {
        val clean = 0xFF000000L or (nextRgb and 0xFFFFFFL)
        currentRgb = clean
        alpha = nextAlpha.coerceIn(0f, 1f)
        onLivePreview(clean, alpha)
    }

    val hsl = remember(currentRgb) { ColorMath.argbToHsl(currentRgb) }
    val hsv = remember(currentRgb) { ColorMath.argbToHsv(currentRgb) }
    val rgb = remember(currentRgb) { ColorMath.argbToRgb(currentRgb) }
    val oklch = remember(currentRgb) { ColorMath.argbToOklch(currentRgb) }
    val wcag = remember(currentRgb, backgroundColorArgb) {
        ColorMath.evaluateWcag(currentRgb, backgroundColorArgb)
    }

    val hexText = ColorMath.formatHex(currentRgb)
    val alphaPct = (alpha * 100f).roundToInt()
    val clipboard = LocalClipboardManager.current
    var copiedFeedback by remember(hexText) { mutableStateOf(false) }
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    val allSwatches = remember(savedSwatchesArgb) {
        (savedSwatchesArgb + FULL_WHEEL_DEFAULT_SWATCHES).distinct().take(16)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .verticalScroll(rememberScrollState())
                .testTag("fullscreen_color_wheel_modal"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Bar: Close, Title, Color Helper, Eyedropper, Done
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable(onClick = onDismiss)
                        .testTag("color_wheel_close_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Color Studio",
                        tint = TextPrimary
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "COLOR STUDIO",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = String.format(Locale.US, "WCAG %.1f:1 • %s", wcag.ratio, wcag.gradeLabel),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (wcag.aaNormal) accent else CoralDanger,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (onOpenColorHelper != null) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(btnRadius))
                                .background(CardSurface)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                                .clickable {
                                    onCommitColor(currentRgb, alpha)
                                    onOpenColorHelper()
                                }
                                .testTag("color_wheel_open_helper_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Palette,
                                contentDescription = "Open Color Helper",
                                tint = accent
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable {
                                onDismiss()
                                onEyedropperClick()
                            }
                            .testTag("color_wheel_eyedropper_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Colorize,
                            contentDescription = "Sample Color from Canvas",
                            tint = accent
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(accent)
                            .clickable {
                                onCommitColor(currentRgb, alpha)
                                onDismiss()
                            }
                            .testTag("color_wheel_done_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Apply Color",
                            tint = onAccent
                        )
                    }
                }
            }

            // Full-width Circular Hue Wheel with Centered Swatch, Copyable HEX, & Quick Auto-Fix AA
            val latestHsl by androidx.compose.runtime.rememberUpdatedState(hsl)
            val hueColors = remember {
                listOf(
                    Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(236.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .size(228.dp)
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val angle = Math.toDegrees(atan2((offset.y - cy).toDouble(), (offset.x - cx).toDouble())).toFloat()
                                val nextHue = (angle + 360f) % 360f
                                val cur = latestHsl
                                emitLive(ColorMath.hslToArgb(nextHue, cur.s.coerceAtLeast(0.15f), cur.l.coerceIn(0.08f, 0.92f)))
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val angle = Math.toDegrees(
                                    atan2((change.position.y - cy).toDouble(), (change.position.x - cx).toDouble())
                                ).toFloat()
                                val nextHue = (angle + 360f) % 360f
                                val cur = latestHsl
                                emitLive(ColorMath.hslToArgb(nextHue, cur.s.coerceAtLeast(0.15f), cur.l.coerceIn(0.08f, 0.92f)))
                            }
                        }
                        .testTag("color_wheel_hue_ring")
                ) {
                    val strokeW = 26.dp.toPx()
                    val radius = (size.minDimension - strokeW) / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        brush = Brush.sweepGradient(hueColors, center = center),
                        radius = radius,
                        center = center,
                        style = Stroke(width = strokeW)
                    )
                    val rad = Math.toRadians(hsl.h.toDouble())
                    val handleCenter = Offset(
                        x = center.x + (cos(rad) * radius).toFloat(),
                        y = center.y + (sin(rad) * radius).toFloat()
                    )
                    drawCircle(color = ObsidianBackground, radius = 14.dp.toPx(), center = handleCenter)
                    drawCircle(color = Color(ColorMath.hslToArgb(hsl.h, 1f, 0.5f).toInt()), radius = 11.dp.toPx(), center = handleCenter)
                    drawCircle(
                        color = Color.White,
                        radius = 12.dp.toPx(),
                        center = handleCenter,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(currentRgb.toInt()).copy(alpha = alpha))
                            .border(2.dp, ActiveBorderWhite, RoundedCornerShape(14.dp))
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardSurface)
                            .border(1.dp, if (copiedFeedback) accent else HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable {
                                clipboard.setText(AnnotatedString(hexText))
                                copiedFeedback = true
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("color_wheel_hex_copy_pill")
                    ) {
                        Text(
                            text = if (copiedFeedback) "Copied $hexText" else "$hexText ($alphaPct%)",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (copiedFeedback) accent else TextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    if (!wcag.aaNormal) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(accent.copy(alpha = 0.16f))
                                .border(1.dp, accent, RoundedCornerShape(7.dp))
                                .clickable {
                                    emitLive(ColorMath.autoFixContrast(currentRgb, backgroundColorArgb, 4.6f))
                                }
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                                .testTag("color_wheel_autofix_contrast_btn"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = accent, modifier = Modifier.size(11.dp))
                            Text(
                                text = "Fix AA",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = accent,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // Color Space Selector Tabs: RGB | HSL | HSV | OKLCH
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ColorMath.ColorSpaceTab.entries.forEach { tab ->
                    val isSel = activeSpace == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (isSel) accent else CardSurface)
                            .border(1.dp, if (isSel) accent else HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable { activeSpace = tab }
                            .testTag("color_space_tab_${tab.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) onAccent else TextSecondary,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Precision Channel Sliders for Active Color Space + Alpha
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(ElevatedSlate)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (activeSpace) {
                    ColorMath.ColorSpaceTab.RGB -> {
                        GradientChannelSliderRow(
                            label = "Red",
                            value = rgb.r / 255f,
                            valueLabel = "${rgb.r}",
                            gradientColors = listOf(
                                Color(ColorMath.rgbToArgb(0, rgb.g, rgb.b).toInt()),
                                Color(ColorMath.rgbToArgb(255, rgb.g, rgb.b).toInt())
                            ),
                            onValueChange = { v -> emitLive(ColorMath.rgbToArgb((v * 255f).roundToInt(), rgb.g, rgb.b)) },
                            testTag = "color_slider_rgb_r"
                        )
                        GradientChannelSliderRow(
                            label = "Green",
                            value = rgb.g / 255f,
                            valueLabel = "${rgb.g}",
                            gradientColors = listOf(
                                Color(ColorMath.rgbToArgb(rgb.r, 0, rgb.b).toInt()),
                                Color(ColorMath.rgbToArgb(rgb.r, 255, rgb.b).toInt())
                            ),
                            onValueChange = { v -> emitLive(ColorMath.rgbToArgb(rgb.r, (v * 255f).roundToInt(), rgb.b)) },
                            testTag = "color_slider_rgb_g"
                        )
                        GradientChannelSliderRow(
                            label = "Blue",
                            value = rgb.b / 255f,
                            valueLabel = "${rgb.b}",
                            gradientColors = listOf(
                                Color(ColorMath.rgbToArgb(rgb.r, rgb.g, 0).toInt()),
                                Color(ColorMath.rgbToArgb(rgb.r, rgb.g, 255).toInt())
                            ),
                            onValueChange = { v -> emitLive(ColorMath.rgbToArgb(rgb.r, rgb.g, (v * 255f).roundToInt())) },
                            testTag = "color_slider_rgb_b"
                        )
                    }
                    ColorMath.ColorSpaceTab.HSL -> {
                        GradientChannelSliderRow(
                            label = "Hue",
                            value = hsl.h / 360f,
                            valueLabel = "${hsl.h.roundToInt()}°",
                            gradientColors = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red),
                            onValueChange = { v -> emitLive(ColorMath.hslToArgb(v * 360f, hsl.s, hsl.l)) },
                            testTag = "color_slider_hsl_h"
                        )
                        GradientChannelSliderRow(
                            label = "Saturation",
                            value = hsl.s,
                            valueLabel = "${(hsl.s * 100f).roundToInt()}%",
                            gradientColors = listOf(
                                Color(ColorMath.hslToArgb(hsl.h, 0f, hsl.l).toInt()),
                                Color(ColorMath.hslToArgb(hsl.h, 1f, hsl.l).toInt())
                            ),
                            onValueChange = { v -> emitLive(ColorMath.hslToArgb(hsl.h, v, hsl.l)) },
                            testTag = "color_wheel_sat_slider"
                        )
                        GradientChannelSliderRow(
                            label = "Lightness",
                            value = hsl.l,
                            valueLabel = "${(hsl.l * 100f).roundToInt()}%",
                            gradientColors = listOf(
                                Color.Black,
                                Color(ColorMath.hslToArgb(hsl.h, hsl.s, 0.5f).toInt()),
                                Color.White
                            ),
                            onValueChange = { v -> emitLive(ColorMath.hslToArgb(hsl.h, hsl.s, v)) },
                            testTag = "color_wheel_light_slider"
                        )
                    }
                    ColorMath.ColorSpaceTab.HSV -> {
                        GradientChannelSliderRow(
                            label = "Hue",
                            value = hsv.h / 360f,
                            valueLabel = "${hsv.h.roundToInt()}°",
                            gradientColors = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red),
                            onValueChange = { v -> emitLive(ColorMath.hsvToArgb(v * 360f, hsv.s, hsv.v)) },
                            testTag = "color_slider_hsv_h"
                        )
                        GradientChannelSliderRow(
                            label = "Saturation",
                            value = hsv.s,
                            valueLabel = "${(hsv.s * 100f).roundToInt()}%",
                            gradientColors = listOf(
                                Color(ColorMath.hsvToArgb(hsv.h, 0f, hsv.v).toInt()),
                                Color(ColorMath.hsvToArgb(hsv.h, 1f, hsv.v).toInt())
                            ),
                            onValueChange = { v -> emitLive(ColorMath.hsvToArgb(hsv.h, v, hsv.v)) },
                            testTag = "color_slider_hsv_s"
                        )
                        GradientChannelSliderRow(
                            label = "Value / Brightness",
                            value = hsv.v,
                            valueLabel = "${(hsv.v * 100f).roundToInt()}%",
                            gradientColors = listOf(
                                Color.Black,
                                Color(ColorMath.hsvToArgb(hsv.h, hsv.s, 1f).toInt())
                            ),
                            onValueChange = { v -> emitLive(ColorMath.hsvToArgb(hsv.h, hsv.s, v)) },
                            testTag = "color_slider_hsv_v"
                        )
                    }
                    ColorMath.ColorSpaceTab.OKLCH -> {
                        GradientChannelSliderRow(
                            label = "Lightness (L)",
                            value = oklch.l,
                            valueLabel = "${(oklch.l * 100f).roundToInt()}%",
                            gradientColors = listOf(
                                Color.Black,
                                Color(ColorMath.oklchToArgb(0.55f, oklch.c, oklch.h).toInt()),
                                Color.White
                            ),
                            onValueChange = { v -> emitLive(ColorMath.oklchToArgb(v, oklch.c, oklch.h)) },
                            testTag = "color_slider_oklch_l"
                        )
                        GradientChannelSliderRow(
                            label = "Chroma (C)",
                            value = (oklch.c / 0.37f).coerceIn(0f, 1f),
                            valueLabel = String.format(Locale.US, "%.2f", oklch.c),
                            gradientColors = listOf(
                                Color(ColorMath.oklchToArgb(oklch.l, 0f, oklch.h).toInt()),
                                Color(ColorMath.oklchToArgb(oklch.l, 0.32f, oklch.h).toInt())
                            ),
                            onValueChange = { v -> emitLive(ColorMath.oklchToArgb(oklch.l, v * 0.37f, oklch.h)) },
                            testTag = "color_slider_oklch_c"
                        )
                        GradientChannelSliderRow(
                            label = "Perceptual Hue (H)",
                            value = oklch.h / 360f,
                            valueLabel = "${oklch.h.roundToInt()}°",
                            gradientColors = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { deg ->
                                Color(ColorMath.oklchToArgb(oklch.l.coerceIn(0.35f, 0.85f), oklch.c.coerceAtLeast(0.12f), deg).toInt())
                            },
                            onValueChange = { v -> emitLive(ColorMath.oklchToArgb(oklch.l, oklch.c, v * 360f)) },
                            testTag = "color_slider_oklch_h"
                        )
                    }
                }

                GradientChannelSliderRow(
                    label = "Alpha",
                    value = alpha,
                    valueLabel = "$alphaPct%",
                    gradientColors = listOf(Color(currentRgb.toInt()).copy(alpha = 0f), Color(currentRgb.toInt())),
                    onValueChange = { v -> emitLive(currentRgb, v) },
                    testTag = "color_wheel_alpha_slider"
                )
            }

            // Saved & Default Swatch Grid
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "SWATCHES",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontWeight = FontWeight.ExtraBold
                )
                allSwatches.chunked(8).forEach { rowSwatches ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowSwatches.forEach { swatchArgb ->
                            val isSelected = (swatchArgb and 0xFFFFFFL) == (currentRgb and 0xFFFFFFL)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(swatchArgb.toInt()))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) ActiveBorderWhite else HairlineBorder,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { emitLive(swatchArgb, alpha) }
                            )
                        }
                        repeat((8 - rowSwatches.size).coerceAtLeast(0)) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GradientChannelSliderRow(
    label: String,
    value: Float,
    valueLabel: String,
    gradientColors: List<Color>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = TextPrimary,
                fontWeight = FontWeight.ExtraBold
            )
        }
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .padding(horizontal = 6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.horizontalGradient(gradientColors))
                    .border(0.5.dp, HairlineBorder, RoundedCornerShape(5.dp))
            )
            Slider(
                value = value.coerceIn(0f, 1f),
                onValueChange = onValueChange,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = ActiveBorderWhite,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            )
        }
    }
}
