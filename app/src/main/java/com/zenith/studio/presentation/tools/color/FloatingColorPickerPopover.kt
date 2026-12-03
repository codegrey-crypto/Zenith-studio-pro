package com.zenith.studio.presentation.tools.color

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import kotlin.math.roundToInt

private val STUDIO_QUICK_SWATCHES_ARGB = listOf(
    0xFFFFFFFFL, 0xFF0F172AL, 0xFFFF2E54L, 0xFFFF6D00L,
    0xFFFFD600L, 0xFF00E676L, 0xFF00E5FFL, 0xFF2979FFL,
    0xFF7C4DFFL, 0xFFD500F9L, 0xFFFF4081L, 0xFF94A3B8L
)

/**
 * Compact single-line trigger row replacing inline HSV color wheels and swatch grids
 * inside Effects and Border & Shadow panels:
 * [Parameter Label (flex-1)] + [Eyedropper Icon Button] + [Hex Readout + Color Swatch Pill (44x28dp, dynamic radius)]
 */
@Composable
fun CompactColorParameterRow(
    label: String,
    colorArgb: Long,
    opacity: Float = 1f,
    showOpacityInPopover: Boolean = false,
    onColorChanged: (newColorArgb: Long, newOpacity: Float) -> Unit,
    onEyedropperClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "compact_color_row"
) {
    var isPopoverOpen by remember { mutableStateOf(false) }
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp.coerceAtLeast(1.dp)

    val rgbMask = (colorArgb and 0xFFFFFFL).toInt()
    val hexString = remember(rgbMask) { String.format("#%06X", rgbMask) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface)
            .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTagPrefix),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (onEyedropperClick != null) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(ElevatedSlate)
                        .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onEyedropperClick() }
                        .testTag("${testTagPrefix}_eyedropper"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Colorize,
                        contentDescription = "Sample Color with Eyedropper",
                        tint = ZenithEmerald,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Text(
                text = hexString,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = TextSecondary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(btnRadius))
                    .clickable { isPopoverOpen = true }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            )

            // 44x28dp Swatch Pill bound to dynamic border radius
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(Color(colorArgb.toInt()))
                    .border(1.5.dp, ActiveBorderWhite.copy(alpha = 0.85f), RoundedCornerShape(btnRadius))
                    .clickable { isPopoverOpen = true }
                    .testTag("${testTagPrefix}_swatch_pill")
            )
        }
    }

    if (isPopoverOpen) {
        FloatingColorPickerPopover(
            title = label,
            initialColorArgb = colorArgb,
            initialOpacity = opacity,
            showAlphaSlider = showOpacityInPopover,
            onColorChanged = onColorChanged,
            onEyedropperClick = onEyedropperClick?.let {
                {
                    isPopoverOpen = false
                    it()
                }
            },
            onDismiss = { isPopoverOpen = false }
        )
    }
}

/**
 * Reusable, modular floating window component styled with Zenith Studio dark tokens
 * (`ElevatedSlate`, dynamic theme border radius, draggable header, close `✕` button,
 * and backdrop click-outside dismissal).
 */
@Composable
fun FloatingColorPickerPopover(
    title: String,
    initialColorArgb: Long,
    initialOpacity: Float = 1f,
    showAlphaSlider: Boolean = true,
    onColorChanged: (newColorArgb: Long, newOpacity: Float) -> Unit,
    onEyedropperClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp.coerceAtLeast(1.dp)

    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val initialHsv = remember(initialColorArgb) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(initialColorArgb.toInt(), hsv)
        hsv
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var bright by remember { mutableFloatStateOf(initialHsv[2]) }
    var alphaVal by remember {
        mutableFloatStateOf(
            if (showAlphaSlider) initialOpacity.coerceIn(0f, 1f)
            else (((initialColorArgb ushr 24) and 0xFFL) / 255f).coerceIn(0.05f, 1f)
        )
    }

    val currentColorInt = remember(hue, sat, bright, alphaVal, showAlphaSlider) {
        val aInt = if (showAlphaSlider) (alphaVal * 255f).roundToInt().coerceIn(0, 255) else 255
        android.graphics.Color.HSVToColor(aInt, floatArrayOf(hue, sat, bright))
    }
    val currentColorArgb = currentColorInt.toLong() and 0xFFFFFFFFL
    val hexDisplay = remember(currentColorInt) {
        String.format("%06X", currentColorInt and 0xFFFFFF)
    }
    var hexInput by remember(hexDisplay) { mutableStateOf(hexDisplay) }

    fun emitChange(h: Float, s: Float, b: Float, a: Float) {
        val aByte = if (showAlphaSlider) (a * 255f).roundToInt().coerceIn(0, 255) else 255
        val argb = android.graphics.Color.HSVToColor(aByte, floatArrayOf(h, s, b)).toLong() and 0xFFFFFFFFL
        onColorChanged(argb, a.coerceIn(0f, 1f))
    }

    LaunchedEffect(initialColorArgb) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(initialColorArgb.toInt(), hsv)
        // Avoid resetting hue when saturation or brightness is 0
        if (hsv[1] > 0.001f) hue = hsv[0]
        if (hsv[2] > 0.001f) sat = hsv[1]
        bright = hsv[2]
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .offset { IntOffset(dragOffsetX.roundToInt(), dragOffsetY.roundToInt()) }
                    .width(320.dp)
                    .clip(RoundedCornerShape(cardRadius))
                    .background(ElevatedSlate)
                    .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = {} // Consume clicks inside popover
                    )
                    .padding(12.dp)
                    .testTag("floating_color_picker_popover"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Draggable Header + Close '✕' button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                dragOffsetX += dragAmount.x
                                dragOffsetY += dragAmount.y
                            }
                        }
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragIndicator,
                            contentDescription = "Drag Color Picker",
                            tint = TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(RoundedCornerShape(btnRadius))
                                .background(Color(currentColorInt))
                                .border(1.dp, ActiveBorderWhite, RoundedCornerShape(btnRadius))
                        )
                        Text(
                            text = title.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (onEyedropperClick != null) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(btnRadius))
                                    .background(CardSurface)
                                    .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                                    .clickable { onEyedropperClick() }
                                    .testTag("popover_eyedropper_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Colorize,
                                    contentDescription = "Eyedropper",
                                    tint = ZenithEmerald,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(btnRadius))
                                .background(CardSurface)
                                .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                                .clickable { onDismiss() }
                                .testTag("popover_close_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close Color Picker",
                                tint = TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                // 2D HSV Color Wheel + Inner Saturation/Brightness Square
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    HueRingSatBrightWheel(
                        hue = hue,
                        saturation = sat,
                        brightness = bright,
                        wheelSize = 168.dp
                    ) { newH, newS, newB ->
                        hue = newH
                        sat = newS
                        bright = newB
                        emitChange(newH, newS, newB, alphaVal)
                    }
                }

                // Hue / Saturation / Brightness / Alpha Sliders
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CompactChannelSliderRow(
                        label = "HUE",
                        valueText = "${hue.roundToInt()}°",
                        value = hue,
                        valueRange = 0f..360f,
                        activeColor = ZenithEmerald,
                        onValueChange = {
                            hue = it
                            emitChange(hue, sat, bright, alphaVal)
                        }
                    )
                    CompactChannelSliderRow(
                        label = "SAT",
                        valueText = "${(sat * 100).roundToInt()}%",
                        value = sat,
                        valueRange = 0f..1f,
                        activeColor = ZenithEmerald,
                        onValueChange = {
                            sat = it
                            emitChange(hue, sat, bright, alphaVal)
                        }
                    )
                    CompactChannelSliderRow(
                        label = "BRI",
                        valueText = "${(bright * 100).roundToInt()}%",
                        value = bright,
                        valueRange = 0f..1f,
                        activeColor = ZenithEmerald,
                        onValueChange = {
                            bright = it
                            emitChange(hue, sat, bright, alphaVal)
                        }
                    )
                    if (showAlphaSlider) {
                        CompactChannelSliderRow(
                            label = "ALP",
                            valueText = "${(alphaVal * 100).roundToInt()}%",
                            value = alphaVal,
                            valueRange = 0f..1f,
                            activeColor = ZenithEmerald,
                            onValueChange = {
                                alphaVal = it
                                emitChange(hue, sat, bright, alphaVal)
                            }
                        )
                    }
                }

                // Hex Input + Copy / Paste + Live Swatch Preview
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "HEX #",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                    BasicTextField(
                        value = hexInput,
                        onValueChange = { raw ->
                            val clean = raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(8)
                            hexInput = clean
                            if (clean.length == 6 || clean.length == 8) {
                                val parsed = clean.toLongOrNull(16)
                                if (parsed != null) {
                                    val fullArgb = if (clean.length == 6) (0xFF000000L or parsed) else parsed
                                    val hsv = FloatArray(3)
                                    android.graphics.Color.colorToHSV(fullArgb.toInt(), hsv)
                                    hue = hsv[0]
                                    sat = hsv[1]
                                    bright = hsv[2]
                                    if (clean.length == 8 && showAlphaSlider) {
                                        alphaVal = (((fullArgb ushr 24) and 0xFFL) / 255f).coerceIn(0f, 1f)
                                    }
                                    emitChange(hue, sat, bright, alphaVal)
                                }
                            }
                        },
                        textStyle = TextStyle(
                            color = TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        ),
                        cursorBrush = SolidColor(ZenithEmerald),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .background(ObsidianBackground, RoundedCornerShape(btnRadius))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("popover_hex_input")
                    )

                    // Copy Hex
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(ElevatedSlate)
                            .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable {
                                clipboardManager.setText(AnnotatedString("#$hexDisplay"))
                            }
                            .testTag("popover_copy_hex"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy Hex",
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    // Paste Hex
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(ElevatedSlate)
                            .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable {
                                val clip = clipboardManager.getText()?.text.orEmpty()
                                val parsed = HexColorCodeParser.parse(clip, allowShortHex = true)
                                if (parsed != null) {
                                    hexInput = parsed.normalizedHex.removePrefix("#")
                                    val hsv = FloatArray(3)
                                    android.graphics.Color.colorToHSV(parsed.argb.toInt(), hsv)
                                    hue = hsv[0]
                                    sat = hsv[1]
                                    bright = hsv[2]
                                    if (parsed.explicitOpacity != null && showAlphaSlider) {
                                        alphaVal = parsed.explicitOpacity
                                    }
                                    emitChange(hue, sat, bright, alphaVal)
                                }
                            }
                            .testTag("popover_paste_hex"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = "Paste Hex",
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                // Swatch Palette Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    STUDIO_QUICK_SWATCHES_ARGB.forEach { swatchArgb ->
                        val isSelected = (swatchArgb and 0xFFFFFFL) == (currentColorArgb and 0xFFFFFFL)
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(btnRadius))
                                .background(Color(swatchArgb.toInt()))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) ZenithEmerald else HairlineBorder,
                                    shape = RoundedCornerShape(btnRadius)
                                )
                                .clickable {
                                    val hsv = FloatArray(3)
                                    android.graphics.Color.colorToHSV(swatchArgb.toInt(), hsv)
                                    hue = hsv[0]
                                    sat = hsv[1]
                                    bright = hsv[2]
                                    emitChange(hue, sat, bright, alphaVal)
                                }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactChannelSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    activeColor: Color,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(30.dp)
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = ActiveBorderWhite,
                activeTrackColor = activeColor,
                inactiveTrackColor = CardSurface
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(38.dp)
        )
    }
}
