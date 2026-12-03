package com.zenith.studio.presentation.home

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.zenith.studio.data.models.CanvasPreset

@Composable
fun CanvasPresetPicker(
    selectedPresetId: String,
    onSelectPreset: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val presets = CanvasPreset.DEFAULT_PRESETS
    val pairs = presets.filter { !it.isCustom }.chunked(2)
    val customPreset = presets.first { it.isCustom }

    Column(modifier = modifier.fillMaxWidth()) {
        pairs.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { preset ->
                    PresetCard(
                        preset = preset,
                        isSelected = preset.id == selectedPresetId,
                        onClick = { onSelectPreset(preset.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        PresetCard(
            preset = customPreset,
            isSelected = customPreset.id == selectedPresetId,
            onClick = { onSelectPreset(customPreset.id) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PresetCard(
    preset: CanvasPreset,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val borderColor = if (isSelected) ActiveBorderWhite else HairlineBorder
    val borderWidth = if (isSelected) 1.5.dp else 1.dp

    Column(
        modifier = modifier
            .clip(shape)
            .background(CardSurface)
            .border(borderWidth, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 8.dp)
            .testTag("preset_card_${preset.id}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurfaceElevated)
                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (preset.isCustom) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = preset.title,
                    tint = if (isSelected) ActiveBorderWhite else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                AspectRatioPreviewIcon(preset.widthPx, preset.heightPx, isSelected)
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = preset.title,
            style = MaterialTheme.typography.titleMedium,
            color = if (isSelected) TextPrimary else TextSecondary,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = preset.subtitle, style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
}

@Composable
private fun AspectRatioPreviewIcon(
    widthPx: Int,
    heightPx: Int,
    isSelected: Boolean
) {
    val strokeColor = if (isSelected) ActiveBorderWhite else TextMuted
    Canvas(modifier = Modifier.size(22.dp)) {
        val ratio = widthPx.toFloat() / heightPx.toFloat()
        val maxDim = size.minDimension * 0.85f
        val rectW = if (ratio >= 1f) maxDim else (maxDim * ratio).coerceAtLeast(8f)
        val rectH = if (ratio >= 1f) (maxDim / ratio).coerceAtLeast(8f) else maxDim
        val topLeft = Offset((size.width - rectW) / 2f, (size.height - rectH) / 2f)

        drawRoundRect(
            color = strokeColor,
            topLeft = topLeft,
            size = Size(rectW, rectH),
            cornerRadius = CornerRadius(3f, 3f),
            style = Stroke(width = 2.2f)
        )
        drawRoundRect(
            color = strokeColor.copy(alpha = 0.55f),
            topLeft = Offset(topLeft.x + 3f, topLeft.y + 3f),
            size = Size((rectW - 6f).coerceAtLeast(3f), (rectH - 6f).coerceAtLeast(3f)),
            cornerRadius = CornerRadius(1.5f, 1.5f),
            style = Stroke(width = 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 3f), 0f))
        )
    }
}
