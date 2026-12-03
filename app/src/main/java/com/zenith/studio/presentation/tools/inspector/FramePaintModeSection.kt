package com.zenith.studio.presentation.tools.inspector

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.GradientPattern
import com.zenith.studio.presentation.tools.color.CompactColorParameterRow

/**
 * Reusable compact Solid | Gradient paint picker shared across Stroke, Border, and Shadow
 * inside [FrameShadowModularPanel].
 */
@Composable
internal fun FramePaintModeSection(
    titlePrefix: String,
    useGradient: Boolean,
    solidColorArgb: Long,
    endColorArgb: Long,
    opacity: Float,
    gradientAngle: Float,
    gradientPattern: GradientPattern,
    testTagPrefix: String,
    onToggleGradient: (Boolean) -> Unit,
    onSolidColorChanged: (Long, Float) -> Unit,
    onEndColorChanged: (Long) -> Unit,
    onPatternChanged: (GradientPattern) -> Unit,
    onAngleCommit: (Float) -> Unit,
    onEyedropperClick: () -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Solid | Gradient segmented mode pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FramePillOption(
                label = "Solid",
                selected = !useGradient,
                modifier = Modifier.weight(1f),
                testTag = "${testTagPrefix}_mode_solid",
                onClick = { if (useGradient) onToggleGradient(false) }
            )
            FramePillOption(
                label = "Gradient",
                selected = useGradient,
                modifier = Modifier.weight(1f),
                testTag = "${testTagPrefix}_mode_gradient",
                onClick = { if (!useGradient) onToggleGradient(true) }
            )
        }

        if (!useGradient) {
            CompactColorParameterRow(
                label = "$titlePrefix Color",
                colorArgb = solidColorArgb,
                opacity = opacity,
                showOpacityInPopover = true,
                onColorChanged = onSolidColorChanged,
                onEyedropperClick = onEyedropperClick,
                testTagPrefix = "${testTagPrefix}_solid_color"
            )
        } else {
            // Live Gradient Bar Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(solidColorArgb.toInt()).copy(alpha = opacity.coerceIn(0.15f, 1f)),
                                Color(endColorArgb.toInt()).copy(alpha = opacity.coerceIn(0.15f, 1f))
                            )
                        )
                    )
                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                    .testTag("${testTagPrefix}_gradient_preview_bar")
            )

            // Gradient Pattern Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                listOf(
                    GradientPattern.LINEAR to "Linear",
                    GradientPattern.RADIAL to "Radial",
                    GradientPattern.SWEEP to "Sweep",
                    GradientPattern.REFLECTED to "Reflected"
                ).forEach { (pat, label) ->
                    val isSel = gradientPattern == pat
                    Box(
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (isSel) ElectricCyan else CardSurface)
                            .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable { onPatternChanged(pat) }
                            .padding(horizontal = 9.dp)
                            .testTag("${testTagPrefix}_grad_pat_${label.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            CompactColorParameterRow(
                label = "Start Stop",
                colorArgb = solidColorArgb,
                opacity = opacity,
                showOpacityInPopover = true,
                onColorChanged = onSolidColorChanged,
                onEyedropperClick = onEyedropperClick,
                testTagPrefix = "${testTagPrefix}_grad_start"
            )

            CompactColorParameterRow(
                label = "End Stop",
                colorArgb = endColorArgb,
                opacity = opacity,
                showOpacityInPopover = false,
                onColorChanged = { argb, _ -> onEndColorChanged(argb) },
                onEyedropperClick = onEyedropperClick,
                testTagPrefix = "${testTagPrefix}_grad_end"
            )

            HorizontalRulerScrubber(
                label = "Gradient Angle",
                value = gradientAngle,
                valueRange = 0f..360f,
                sensitivityPerPx = 0.5f,
                unitSuffix = "°",
                accentColor = ElectricCyan,
                onLiveChange = {},
                onCommit = onAngleCommit,
                testTag = "${testTagPrefix}_grad_angle_ruler"
            )
        }
    }
}

@Composable
internal fun FramePillOption(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    testTag: String,
    onClick: () -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    Box(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (selected) ZenithEmerald else CardSurface)
            .border(1.dp, if (selected) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) ObsidianBackground else TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
internal fun FrameAddItemButton(
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(ZenithEmerald)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = ObsidianBackground,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
