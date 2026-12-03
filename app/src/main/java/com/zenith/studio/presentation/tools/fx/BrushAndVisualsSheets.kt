package com.zenith.studio.presentation.tools.fx

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.zenith.studio.data.models.BrushCatalog
import com.zenith.studio.data.models.BrushCategory
import com.zenith.studio.data.models.BrushPreset
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import kotlin.math.sin

@Composable
fun BrushStudioSheet(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onPickStampImage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    com.zenithstudio.brushes.BrushLibraryBottomSheet(
        state = state,
        onIntent = onIntent,
        onPickStampImage = onPickStampImage,
        modifier = modifier
    )
}

@Composable
internal fun CompactBrushSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onScrubbingChanged: (Boolean) -> Unit = {},
    onChange: (Float) -> Unit
) {
    val unit = when {
        valueText.endsWith("%") -> "%"
        valueText.endsWith("°") -> "°"
        valueText.endsWith("px") -> "px"
        else -> ""
    }
    val step = when {
        unit == "%" && range.endInclusive <= 1.0f -> 0.01f
        range.endInclusive - range.start <= 25f -> 0.5f
        else -> 1f
    }
    com.zenith.studio.presentation.workspace.components.PrecisionJogWheel(
        label = label,
        value = value,
        onValueChange = {
            onScrubbingChanged(true)
            onChange(it)
        },
        onValueChangeFinished = {
            onScrubbingChanged(false)
        },
        valueRange = range,
        step = step,
        unitSuffix = unit,
        testTag = "slider_compact_${label.lowercase().replace(" ", "_")}",
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun BrushWavePreviewCanvas(
    preset: BrushPreset,
    strokeSize: Float,
    opacity: Float,
    usePrewarmedCache: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cachedBitmap = remember(preset.id, usePrewarmedCache) {
        if (usePrewarmedCache) {
            runCatching {
                com.zenith.studio.presentation.startup.StudioPrewarmCache.getOrGenerateBrushPreview(preset)
            }.getOrNull()
        } else null
    }
    Canvas(modifier = modifier) {
        if (cachedBitmap != null) {
            try {
                drawImage(
                    image = cachedBitmap,
                    dstSize = androidx.compose.ui.unit.IntSize(
                        size.width.toInt().coerceAtLeast(1),
                        size.height.toInt().coerceAtLeast(1)
                    )
                )
                return@Canvas
            } catch (_: Throwable) {
                // Fall through to standard vector wave rendering
            }
        }
        with(com.zenith.studio.presentation.startup.StudioPrewarmCache) {
            drawBrushWavePrimitive(preset = preset, strokeSize = strokeSize, opacity = opacity)
        }
    }
}
