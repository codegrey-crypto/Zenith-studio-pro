package com.zenith.studio.presentation.tools.fx

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.effects.gpu.GraphicsBackendController
import com.zenith.studio.effects.gpu.GraphicsBackendState
import com.zenith.studio.effects.gpu.InteractionLodState
import com.zenith.studio.effects.gpu.PreviewQualityMode
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import java.util.Locale

/**
 * Compact Operate-Mode GPU Performance HUD Pill anchored in the workspace overlay.
 * Keeps the canvas completely unobstructed while surfacing real-time LoD scale, hardware tier,
 * VRAM pool usage, and Safe-Mode fallback warnings. Tapping toggles an inline popover.
 */
@Composable
fun PerformanceHudPill(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onOpenFullModal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backendState by GraphicsBackendController.backendState.collectAsState()
    val lodState by GraphicsBackendController.lodState.collectAsState()
    val previewMode by GraphicsBackendController.previewQualityMode.collectAsState()
    val isExporting by GraphicsBackendController.isExportInProgress.collectAsState()

    var expanded by remember { mutableStateOf(false) }

    val telemetry = remember(state.sliderChangeCounter, state.isInteracting, expanded, backendState) {
        TexturePool.getTelemetry()
    }
    val effectiveScale = GraphicsBackendController.resolveEffectiveEffectScale(
        isExport = isExporting,
        isInteracting = state.isInteracting,
        isLowRamMode = state.isLowRamMode
    )
    val isFallbackOrLost = backendState is GraphicsBackendState.FallbackLatched ||
        backendState is GraphicsBackendState.ContextLost
    val tierLabel = when (val bs = backendState) {
        is GraphicsBackendState.Ready -> bs.tier.label
        is GraphicsBackendState.Initializing -> "..."
        else -> "Safe"
    }
    val trackedMb = telemetry.totalTrackedBytes / (1024f * 1024f)
    val scaleLabel = String.format(Locale.US, "%.2gx", effectiveScale)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(20.dp))
                .background(ElevatedSlate.copy(alpha = 0.94f))
                .border(
                    width = 1.dp,
                    color = when {
                        isFallbackOrLost -> CoralDanger
                        expanded -> ActiveBorderWhite
                        else -> HairlineBorder
                    },
                    shape = RoundedCornerShape(20.dp)
                )
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("perf_hud_pill"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isFallbackOrLost) Icons.Default.Warning else Icons.Default.Speed,
                    contentDescription = if (isFallbackOrLost) "GPU Safe Mode Warning" else "GPU Performance Controls",
                    tint = if (isFallbackOrLost) CoralDanger else ZenithEmerald,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isExporting) "1x Export" else scaleLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isFallbackOrLost) CoralDanger.copy(alpha = 0.2f) else CardSurface
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = tierLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (isFallbackOrLost) CoralDanger else ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Text(
                    text = if (telemetry.totalTrackedBytes == 0L) "0 MB" else String.format(Locale.US, "%.0f MB", trackedMb),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextSecondary,
                    maxLines = 1
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(150)) + expandVertically(tween(160)),
            exit = fadeOut(tween(130)) + shrinkVertically(tween(140))
        ) {
            PerformanceControlsCard(
                state = state,
                backendState = backendState,
                lodState = lodState,
                previewMode = previewMode,
                isExporting = isExporting,
                onIntent = onIntent,
                onClosePopover = { expanded = false },
                onOpenFullModal = {
                    expanded = false
                    onOpenFullModal()
                },
                modifier = Modifier
                    .padding(top = 8.dp)
                    .widthIn(min = 280.dp, max = 336.dp)
                    .testTag("perf_hud_popover")
            )
        }
    }
}

/**
 * Full 7-state GPU Performance & Preview Quality control card.
 * Embeddable inside both the Operate-Mode [PerformanceHudPill] popover and [PerformanceOptimizerModal].
 */
@Composable
fun PerformanceControlsCard(
    state: WorkspaceUiState,
    backendState: GraphicsBackendState = GraphicsBackendController.backendState.collectAsState().value,
    lodState: InteractionLodState = GraphicsBackendController.lodState.collectAsState().value,
    previewMode: PreviewQualityMode = GraphicsBackendController.previewQualityMode.collectAsState().value,
    isExporting: Boolean = GraphicsBackendController.isExportInProgress.collectAsState().value,
    onIntent: (WorkspaceIntent) -> Unit,
    onClosePopover: (() -> Unit)? = null,
    onOpenFullModal: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val telemetry = remember(state.sliderChangeCounter, state.isInteracting, backendState, previewMode) {
        TexturePool.getTelemetry()
    }
    var showGpuDetails by remember { mutableStateOf(false) }

    val cardShape = RoundedCornerShape(16.dp)
    val effectiveScale = GraphicsBackendController.resolveEffectiveEffectScale(
        isExport = isExporting,
        isInteracting = state.isInteracting,
        isLowRamMode = state.isLowRamMode
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(ElevatedSlate.copy(alpha = 0.98f))
            .border(1.dp, HairlineBorder, cardShape)
            .padding(12.dp)
            .testTag("perf_controls_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Memory,
                    contentDescription = "GPU Effect Pipeline",
                    tint = ZenithEmerald,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "GPU Effect Pipeline",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onOpenFullModal != null) {
                    IconButton(
                        onClick = onOpenFullModal,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("perf_open_full_modal_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Open Full Performance Optimizer",
                            tint = ElectricCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (onClosePopover != null) {
                    IconButton(
                        onClick = onClosePopover,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("perf_close_popover_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Performance Popover",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // State 3: Loading skeleton while GPU backend probes & warms up shaders
        when (val bs = backendState) {
            is GraphicsBackendState.Initializing -> {
                val infiniteTransition = rememberInfiniteTransition(label = "gpu_init_shimmer")
                val shimmerAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.3f,
                    targetValue = 0.75f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(700, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "shimmer_alpha"
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface.copy(alpha = shimmerAlpha))
                        .padding(12.dp)
                        .testTag("perf_state_loading"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Probing GPU tier & warming shaders...",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(HairlineBorder)
                    )
                }
            }

            // State 5: Error / Safe-Mode Latch banner with Retry GPU button
            is GraphicsBackendState.FallbackLatched,
            is GraphicsBackendState.ContextLost -> {
                val reason = when (bs) {
                    is GraphicsBackendState.FallbackLatched -> bs.reason
                    else -> "GPU rendering context was lost by the OS."
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CoralDanger.copy(alpha = 0.14f))
                        .border(1.dp, CoralDanger.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .testTag("perf_state_error_banner"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Safe Mode Active",
                            tint = CoralDanger,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Safe 2D Mode Active",
                            style = MaterialTheme.typography.labelLarge,
                            color = CoralDanger,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    Button(
                        onClick = { onIntent(WorkspaceIntent.RetryGraphicsBackend) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CoralDanger,
                            contentColor = ObsidianBackground
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("perf_retry_gpu_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Retry GPU Initialization",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Retry GPU", fontWeight = FontWeight.Bold)
                    }
                }
            }

            // State 1 & State 4: Ready with single-line ellipsized GPU renderer + tap-to-expand detail
            is GraphicsBackendState.Ready -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { showGpuDetails = !showGpuDetails }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("perf_gpu_renderer_row"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(ZenithEmerald)
                            )
                            Text(
                                text = bs.gpuRenderer,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = if (showGpuDetails) 3 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (showGpuDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showGpuDetails) "Collapse GPU details" else "Expand GPU details",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${bs.backend.label} • Tier: ${bs.tier.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold
                        )
                        val lodLabel = when (lodState) {
                            is InteractionLodState.Scrubbing -> String.format(Locale.US, "%.2gx Scrubbing", lodState.scale)
                            is InteractionLodState.Refining -> "Refining 1.0x"
                            is InteractionLodState.IdleFull -> String.format(Locale.US, "%.2gx Crisp", effectiveScale)
                        }
                        Text(
                            text = lodLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("perf_lod_badge")
                        )
                    }

                    if (showGpuDetails) {
                        Text(
                            text = "Max Tex: ${bs.maxTextureSize}px • FP16: ${if (bs.hasHalfFloat) "Yes" else "No"} • Shaders: ${if (bs.shadersWarmedUp) "Warmed" else "Warming"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier.testTag("perf_gpu_details_expanded")
                        )
                    }
                }
            }
        }

        // State 2 (Empty/Zero) vs Ideal VRAM Pool Telemetry bar
        val budgetMb = (telemetry.budgetBytes / (1024f * 1024f)).coerceAtLeast(1f)
        val usedMb = telemetry.totalTrackedBytes / (1024f * 1024f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                .padding(10.dp)
                .testTag("perf_vram_telemetry_card"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (telemetry.totalTrackedBytes == 0L) {
                        "Idle — 0 MB pooled"
                    } else {
                        String.format(Locale.US, "VRAM Pool: %.1f / %.0f MB", usedMb, budgetMb)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (telemetry.totalTrackedBytes == 0L) TextMuted else TextPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("perf_vram_status_text")
                )
                val totalOps = telemetry.totalHits + telemetry.totalMisses
                val hitPct = if (totalOps > 0L) ((telemetry.totalHits * 100L) / totalOps).toInt() else 0
                Text(
                    text = if (totalOps > 0L) "${hitPct}% hits" else "${telemetry.bucketCount} buckets",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
            }
            LinearProgressIndicator(
                progress = { telemetry.usageFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (telemetry.usageFraction > 0.85f) CoralDanger else ZenithEmerald,
                trackColor = ObsidianBackground
            )
        }

        // State 6 (Interactive) & State 7 (Disabled during export) Preview Quality Selector
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (isExporting) 0.48f else 1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Viewport Preview Quality",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (isExporting) {
                    Text(
                        text = "Locked at 1.0x for Export",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("perf_export_locked_label")
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("perf_quality_selector_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PreviewQualityMode.entries.forEach { mode ->
                    val selected = previewMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) ActiveBorderWhite else CardSurface)
                            .border(
                                width = 1.dp,
                                color = if (selected) ActiveBorderWhite else HairlineBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable(enabled = !isExporting) {
                                onIntent(WorkspaceIntent.SetPreviewQualityMode(mode))
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("perf_quality_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (selected) ObsidianBackground else TextPrimary,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
