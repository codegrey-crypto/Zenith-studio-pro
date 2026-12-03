package com.zenith.studio.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.ColorProfile
import com.zenith.studio.data.models.DpiPreset
import com.zenith.studio.data.models.MeasurementUnit

@Composable
fun UnitPlaneConfig(
    config: CanvasConfig,
    onSelectUnit: (MeasurementUnit) -> Unit,
    onDimensionsChanged: (String, String) -> Unit,
    onToggleAspectRatioLock: () -> Unit,
    onSelectDpi: (DpiPreset, Int) -> Unit,
    onSelectColorProfile: (ColorProfile) -> Unit,
    onInitializeCanvas: () -> Unit,
    modifier: Modifier = Modifier
) {
    var widthInput by remember(config.widthPx, config.unit, config.activeDpi) { mutableStateOf(config.formatWidthInUnit()) }
    var heightInput by remember(config.heightPx, config.unit, config.activeDpi) { mutableStateOf(config.formatHeightInUnit()) }
    var customDpiInput by remember(config.customDpi) { mutableStateOf(config.customDpi.toString()) }

    LaunchedEffect(config.widthPx, config.heightPx, config.unit) {
        widthInput = config.formatWidthInUnit()
        heightInput = config.formatHeightInUnit()
    }

    val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val onAccentColor = if (com.example.ui.theme.StudioThemeManager.currentPalette.isLight) Color.White else ObsidianBackground

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = com.example.ui.theme.ZenithEmerald,
        unfocusedBorderColor = HairlineBorder,
        focusedContainerColor = ObsidianBackground,
        unfocusedContainerColor = ObsidianBackground
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(CardSurface)
            .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = "UNIT & PLANE CONFIGURATION", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(btnRadius))
                .background(ObsidianBackground)
                .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MeasurementUnit.entries.forEach { unit ->
                val selected = config.unit == unit
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (selected) com.example.ui.theme.ZenithEmerald else Color.Transparent)
                        .clickable { onSelectUnit(unit) }
                        .padding(vertical = 7.dp)
                        .testTag("unit_tab_${unit.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = unit.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) onAccentColor else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = widthInput,
                onValueChange = { widthInput = it; onDimensionsChanged(it, heightInput) },
                label = { Text("Width") },
                suffix = { Text(config.unit.suffix, color = TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(btnRadius),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = fieldColors,
                modifier = Modifier.weight(1f).testTag("input_canvas_width")
            )
            IconButton(
                onClick = onToggleAspectRatioLock,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(40.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ObsidianBackground)
                    .border(borderW, if (config.lockAspectRatio) com.example.ui.theme.ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
            ) {
                Icon(
                    imageVector = if (config.lockAspectRatio) Icons.Default.Link else Icons.Default.LinkOff,
                    contentDescription = "Lock aspect ratio",
                    tint = if (config.lockAspectRatio) com.example.ui.theme.ZenithEmerald else TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
            OutlinedTextField(
                value = heightInput,
                onValueChange = { heightInput = it; onDimensionsChanged(widthInput, it) },
                label = { Text("Height") },
                suffix = { Text(config.unit.suffix, color = TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(btnRadius),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = fieldColors,
                modifier = Modifier.weight(1f).testTag("input_canvas_height")
            )
        }

        Text(text = "TARGET RESOLUTION DENSITY (DPI)", style = MaterialTheme.typography.labelMedium, color = TextSecondary, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DpiPreset.entries.forEach { dpi ->
                val selected = config.dpiPreset == dpi
                val labelText = when (dpi) {
                    DpiPreset.DPI_72 -> "72 DPI"
                    DpiPreset.DPI_150 -> "150 DPI"
                    DpiPreset.DPI_300 -> "300 DPI"
                    DpiPreset.CUSTOM -> if (selected) "Custom (${config.customDpi})" else "Custom DPI"
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (selected) com.example.ui.theme.ZenithEmerald else ObsidianBackground)
                        .border(borderW, if (selected) com.example.ui.theme.ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onSelectDpi(dpi, config.customDpi) }
                        .padding(vertical = 9.dp, horizontal = 4.dp)
                        .testTag("dpi_chip_${dpi.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) onAccentColor else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (config.dpiPreset == DpiPreset.CUSTOM) {
            OutlinedTextField(
                value = customDpiInput,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(4)
                    customDpiInput = digits
                    val parsed = digits.toIntOrNull()?.coerceIn(72, 1200)
                    if (parsed != null) {
                        onSelectDpi(DpiPreset.CUSTOM, parsed)
                    }
                },
                label = { Text("Custom DPI (72–1200)") },
                suffix = { Text("DPI", color = TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(btnRadius),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth().testTag("input_custom_dpi")
            )
        }

        Text(text = "COLOR PROFILE SYSTEM", style = MaterialTheme.typography.labelMedium, color = TextSecondary, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorProfile.entries.forEach { profile ->
                val selected = config.colorProfile == profile
                val shortLabel = when (profile) {
                    ColorProfile.RGB -> "RGB"
                    ColorProfile.CMYK -> "CMYK"
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (selected) com.example.ui.theme.ZenithEmerald else ObsidianBackground)
                        .border(borderW, if (selected) com.example.ui.theme.ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onSelectColorProfile(profile) }
                        .padding(vertical = 10.dp, horizontal = 6.dp)
                        .testTag("color_profile_${profile.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) onAccentColor else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Button(
            onClick = onInitializeCanvas,
            shape = RoundedCornerShape(btnRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = com.example.ui.theme.ZenithEmerald,
                contentColor = onAccentColor
            ),
            modifier = Modifier.fillMaxWidth().height(44.dp).testTag("initialize_canvas_button")
        ) {
            Icon(imageVector = Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Create Canvas", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}
