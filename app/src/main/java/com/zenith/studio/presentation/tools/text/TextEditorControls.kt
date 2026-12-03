package com.zenith.studio.presentation.tools.text

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald

@Composable
internal fun StepIconButton(
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(CardSurface)
            .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = tag, tint = TextPrimary, modifier = Modifier.size(14.dp))
    }
}

@Composable
internal fun StepPill(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    Box(
        modifier = modifier
            .height(26.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (isSelected) ZenithEmerald else CardSurface)
            .border(borderW, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) ObsidianBackground else TextSecondary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun FormatToggleBox(
    label: String,
    isActive: Boolean,
    isBold: Boolean = false,
    isItalic: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(if (isActive) ZenithEmerald else CardSurface)
            .border(borderW, if (isActive) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isActive) ObsidianBackground else TextPrimary,
            fontWeight = if (isBold || isActive) FontWeight.ExtraBold else FontWeight.Medium,
            fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal
        )
    }
}

@Composable
internal fun BoundsFineAdjustPair(
    title: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FormatToggleBox(label = "-", isActive = false, modifier = Modifier.weight(1f), onClick = onMinus)
            FormatToggleBox(label = "+", isActive = false, modifier = Modifier.weight(1f), onClick = onPlus)
        }
    }
}
