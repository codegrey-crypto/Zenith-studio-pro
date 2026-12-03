package com.zenith.studio.presentation.tools.fx

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.engine.DeviceTier
import com.zenith.studio.engine.DeviceTierProfiler
import com.zenith.studio.engine.EngineTelemetryStore
import java.util.Locale

/**
 * Disabled-by-default zero-overhead Dev Telemetry HUD overlay.
 *
 * When [EngineTelemetryStore.isEnabled] is `false`, returns immediately without subscribing
 * to live telemetry snapshots or laying out any nodes.
 */
@Composable
fun DevTelemetryHudOverlay(
    modifier: Modifier = Modifier
) {
    val enabled by EngineTelemetryStore.isEnabled.collectAsStateWithLifecycle()
    if (!enabled) return

    val snap by EngineTelemetryStore.snapshot.collectAsStateWithLifecycle()
    val overrideTier by DeviceTierProfiler.debugTierOverride.collectAsStateWithLifecycle()
    val detectedTier by DeviceTierProfiler.detectedTier.collectAsStateWithLifecycle()

    val tierAccent = when (snap.deviceTier) {
        DeviceTier.LOW -> AmberHandleGold
        DeviceTier.MID -> ElectricCyan
        DeviceTier.HIGH -> ZenithEmerald
    }

    Column(
        modifier = modifier
            .width(248.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ElevatedSlate.copy(alpha = 0.94f))
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(10.dp)
            .testTag("dev_telemetry_hud"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.width(228.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DEV TELEMETRY • ${snap.deviceTier.name}${if (overrideTier != null) "*" else ""}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                ),
                color = tierAccent,
                fontWeight = FontWeight.ExtraBold
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { EngineTelemetryStore.setEnabled(false) }
                    .testTag("dev_telemetry_hud_close"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Hide Dev Telemetry HUD",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        TelemetryMetricRow("State", snap.pipelineState.statusLabel, ElectricCyan)
        TelemetryMetricRow(
            "Frame",
            String.format(Locale.US, "%.2f ms  (DPR %.2fx)", snap.frameTimeMs, snap.previewDpr),
            if (snap.frameTimeMs > 16.6f) AmberHandleGold else ZenithEmerald
        )
        TelemetryMetricRow(
            "Draws / rAF",
            "${snap.activeDrawCalls} active • ${snap.totalDrawCalls} tot • ${snap.rafCallbacksCount} rAF",
            TextPrimary
        )
        TelemetryMetricRow(
            "GPU Tex / Geo",
            "${snap.gpuTextureCount} tex • ${snap.gpuGeometryCount} geo • ${snap.maxPreviewTexturePx}px",
            TextPrimary
        )
        TelemetryMetricRow(
            "Layer Cache",
            "${snap.cachedLayerCount} / ${snap.maxCachedLayers} layers",
            TextPrimary
        )
        TelemetryMetricRow(
            "Heap (JVM/JS)",
            String.format(Locale.US, "%.1f/%.0f MB • JS %.1f MB", snap.heapUsedMb, snap.heapMaxMb, snap.jsHeapMb),
            TextSecondary
        )

        Text(
            text = "TIER OVERRIDE (AUTO: ${detectedTier.name})",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = TextMuted,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.width(228.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val options = listOf<Pair<String, DeviceTier?>>(
                "AUTO" to null,
                "LOW" to DeviceTier.LOW,
                "MID" to DeviceTier.MID,
                "HIGH" to DeviceTier.HIGH
            )
            options.forEach { (label, tierVal) ->
                val selected = overrideTier == tierVal
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) ZenithEmerald else CardSurface)
                        .border(1.dp, if (selected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { DeviceTierProfiler.setDebugTierOverride(tierVal) }
                        .testTag("telemetry_tier_override_${label.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = if (selected) ObsidianBackground else TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryMetricRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.width(228.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp
            ),
            color = TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp
            ),
            color = valueColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
