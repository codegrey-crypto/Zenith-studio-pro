package com.zenith.studio.presentation.workspace.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.effects.gpu.GraphicsBackendController
import com.zenith.studio.effects.gpu.GraphicsBackendState
import com.zenith.studio.effects.gpu.PreviewQualityMode
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.engine.DeviceTier
import com.zenith.studio.engine.DeviceTierProfiler
import com.zenith.studio.engine.EngineTelemetryStore
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState

/**
 * Compact 48x48dp Optimization icon trigger docked at the very bottom of the left tool sidebar
 * (below Notes). Replaces the intrusive top-right PerformanceHudPill that occluded canvas controls.
 */
@Composable
fun OptimizationIconTrigger(
    isOpen: Boolean,
    isLowRamMode: Boolean,
    btnSize: Dp,
    btnRadius: Dp,
    borderW: Dp,
    iconSize: Dp,
    showLabels: Boolean,
    labelScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backendState by GraphicsBackendController.backendState.collectAsStateWithLifecycle()
    val dotColor = when {
        backendState is GraphicsBackendState.FallbackLatched || backendState is GraphicsBackendState.ContextLost -> AmberHandleGold
        isLowRamMode -> ElectricCyan
        else -> ZenithEmerald
    }

    Box(
        modifier = modifier
            .size(btnSize.coerceAtLeast(48.dp))
            .clip(RoundedCornerShape(btnRadius))
            .background(if (isOpen) ActiveBorderWhite else CardSurface)
            .let {
                if (borderW > 0.dp) {
                    it.border(
                        width = borderW,
                        color = if (isOpen) ZenithEmerald else HairlineBorder,
                        shape = RoundedCornerShape(btnRadius)
                    )
                } else it
            }
            .clickable(onClick = onClick)
            .testTag("sidebar_optimization_trigger"),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = "Optimization & Performance Settings",
                    tint = if (isOpen) ObsidianBackground else dotColor,
                    modifier = Modifier.size(iconSize)
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                        .border(1.dp, ObsidianBackground, CircleShape)
                )
            }
            if (showLabels) {
                Text(
                    text = "Opt",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = (7f * labelScale).sp),
                    color = if (isOpen) ObsidianBackground else TextSecondary,
                    fontWeight = if (isOpen) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Anchored Optimization & Performance Popover opened from [OptimizationIconTrigger].
 * Surfaces Preview Resolution, Hardware Tier, Proxy/Compression status, live VRAM/FBO MB,
 * and one-tap Clear Cache without blocking any top-right canvas icons.
 */
@Composable
fun OptimizationPopover(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backendState by GraphicsBackendController.backendState.collectAsStateWithLifecycle()
    val qualityMode by GraphicsBackendController.previewQualityMode.collectAsStateWithLifecycle()
    val telemetryEnabled by EngineTelemetryStore.isEnabled.collectAsStateWithLifecycle()
    val activeDeviceTier by DeviceTierProfiler.activeTier.collectAsStateWithLifecycle()
    val debugTierOverride by DeviceTierProfiler.debugTierOverride.collectAsStateWithLifecycle()
    val tier = GraphicsBackendController.activeTier()
    val poolTelemetry = TexturePool.getTelemetry()
    val vramMb = (poolTelemetry.totalTrackedBytes / (1024.0 * 1024.0)) + state.performanceSnapshot.usedHeapMb.toDouble()
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    val backendLabel = when (val b = backendState) {
        is GraphicsBackendState.Ready -> "${b.tier.label} • ${b.backend.label}"
        is GraphicsBackendState.FallbackLatched -> "Safe 2D Fallback"
        is GraphicsBackendState.ContextLost -> "GPU Recovering"
        GraphicsBackendState.Initializing -> "Probing GPU"
    }

    Column(
        modifier = modifier
            .width(276.dp)
            .clip(RoundedCornerShape(cardRadius))
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
            .padding(12.dp)
            .testTag("optimization_popover"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = null,
                    tint = ZenithEmerald,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "OPTIMIZATION",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurface)
                    .clickable(onClick = onDismiss)
                    .testTag("optimization_popover_close"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Optimization Popover",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Telemetry Summary Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(btnRadius))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = backendLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (state.isLowRamMode) "Proxy: Low-RAM Active" else "Proxy: Auto Smart LoD",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(CardSurfaceElevated)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = String.format("%.1f MB", vramMb),
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Preview Resolution Selector
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "PREVIEW RESOLUTION (TIER: ${tier.label.uppercase()})",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PreviewQualityMode.entries.forEach { mode ->
                    val selected = qualityMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (selected) ZenithEmerald else CardSurface)
                            .border(
                                width = 1.dp,
                                color = if (selected) ZenithEmerald else HairlineBorder,
                                shape = RoundedCornerShape(btnRadius)
                            )
                            .clickable {
                                onIntent(WorkspaceIntent.SetPreviewQualityMode(mode))
                            }
                            .padding(horizontal = 4.dp)
                            .testTag("opt_quality_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (mode) {
                                PreviewQualityMode.AUTO -> "Auto"
                                PreviewQualityMode.FULL -> "1x"
                                PreviewQualityMode.HALF -> "0.5x"
                                PreviewQualityMode.QUARTER -> "0.25x"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Dev Telemetry HUD Toggle (Disabled by default)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(btnRadius))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Dev Telemetry HUD",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Frame ms, draws, GPU & state",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            ThemedSwitch(
                checked = telemetryEnabled,
                onCheckedChange = { EngineTelemetryStore.setEnabled(it) },
                modifier = Modifier.testTag("opt_dev_telemetry_switch")
            )
        }

        // Hardware Tier Debug Override
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "TIER OVERRIDE (ACTIVE: ${activeDeviceTier.name})",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val options: List<Pair<DeviceTier?, String>> = listOf(
                    null to "Auto",
                    DeviceTier.LOW to "LOW",
                    DeviceTier.MID to "MID",
                    DeviceTier.HIGH to "HIGH"
                )
                options.forEach { (overrideTier, label) ->
                    val selected = debugTierOverride == overrideTier
                    val tagSuffix = overrideTier?.name?.lowercase() ?: "auto"
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (selected) ElectricCyan else CardSurface)
                            .border(
                                width = 1.dp,
                                color = if (selected) ElectricCyan else HairlineBorder,
                                shape = RoundedCornerShape(btnRadius)
                            )
                            .clickable {
                                DeviceTierProfiler.setDebugTierOverride(overrideTier)
                            }
                            .padding(horizontal = 4.dp)
                            .testTag("opt_tier_override_$tagSuffix"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Action Row: Clear Cache + Full Optimizer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                    .clickable {
                        TexturePool.purgeUnassigned()
                        com.zenith.studio.domain.rendering.LayerBitmapCacheManager.clearAllCaches()
                        com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                        onIntent(WorkspaceIntent.ShowStatusMessage("VRAM & bitmap caches cleared"))
                    }
                    .padding(horizontal = 8.dp)
                    .testTag("opt_clear_cache_btn"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CleaningServices,
                    contentDescription = "Clear VRAM and Bitmap Cache",
                    tint = ElectricCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Clear Cache",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurfaceElevated)
                    .border(1.dp, ZenithEmerald.copy(alpha = 0.5f), RoundedCornerShape(btnRadius))
                    .clickable {
                        onDismiss()
                        onIntent(WorkspaceIntent.SetPerformanceModalOpen(true))
                    }
                    .padding(horizontal = 8.dp)
                    .testTag("opt_full_modal_btn"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Open Full Performance Optimizer",
                    tint = ZenithEmerald,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Optimizer",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenithEmerald,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}
