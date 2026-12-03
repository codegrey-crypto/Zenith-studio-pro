package com.zenith.studio.presentation.tools.fx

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.StudioFontFamily
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.engine.DeviceTier
import com.zenith.studio.engine.DeviceTierProfiler
import com.zenith.studio.engine.EngineTelemetryStore
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import java.util.Locale

@Composable
fun PerformanceOptimizerModal(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    val runtime = remember { Runtime.getRuntime() }
    val usedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)).coerceAtLeast(16L)
    val maxMb = (runtime.maxMemory() / (1024 * 1024)).coerceAtLeast(128L)
    val ratio = (usedMb.toFloat() / maxMb.toFloat()).coerceIn(0.05f, 0.95f)
    val hwProfile = DevicePerformanceProfile.currentProfile
    val telemetryEnabled by EngineTelemetryStore.isEnabled.collectAsStateWithLifecycle()
    val activeDeviceTier by DeviceTierProfiler.activeTier.collectAsStateWithLifecycle()
    val activeBudget by DeviceTierProfiler.activeBudget.collectAsStateWithLifecycle()
    val debugTierOverride by DeviceTierProfiler.debugTierOverride.collectAsStateWithLifecycle()
    val modalSurface = if (state.isLowRamMode) DevicePerformanceProfile.LiteModeModalSurface else ElevatedSlate

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(modalSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Speed, contentDescription = null, tint = ZenithEmerald)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(text = "Performance Optimizer", style = MaterialTheme.typography.titleLarge, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${hwProfile.tierBadge} • ${hwProfile.cpuCores} Cores • ${hwProfile.totalRamMb} MB RAM",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary) }
            }

            PerformanceControlsCard(
                state = state,
                onIntent = onIntent
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = String.format(Locale.US, "Live Render Rate: %d FPS (%.1f ms)", hwProfile.estimatedFps, hwProfile.emaFrameDurationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = ZenithEmerald,
                    fontWeight = FontWeight.Bold
                )
                Text(text = "$usedMb MB / $maxMb MB", style = MaterialTheme.typography.labelMedium, color = ElectricCyan, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = ZenithEmerald,
                trackColor = ObsidianBackground
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Baked Layer Cache: ${LayerBitmapCacheManager.cachedLayerCount()} layers (${LayerBitmapCacheManager.cachedKilobytes()} KB)",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Text(
                    text = "Proxy: ${if (state.isInteracting) "0.5x Active" else "1.0x Crisp"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenithEmerald,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Low-End Optimization Mode (Lite Mode)", style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(text = "0.5x proxy scaling, 0.25x fast shadow blur, 1024px tiled 4K export & #141619 (96%) opaque modals", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(checked = state.isLowRamMode, onCheckedChange = { onIntent(WorkspaceIntent.ToggleLowRamMode) })
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Hardware AGSL / OpenGL Shaders", style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(text = "Real-time GPU Glass Morphism & Filter Gallery pipeline", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(checked = state.isHardwareShaderEnabled, onCheckedChange = { onIntent(WorkspaceIntent.ToggleHardwareShader) })
            }

            // Background Proxy Compression Selector (128px Ultra-Low RAM | 256px Low | 512px Balanced)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Background Proxy Compression (Dual-Resolution Engine)",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Original 100% lossless blobs are preserved on disk for HD Focus & Exports.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                val currentProxyPx = state.studioPrefs.backgroundProxySizePx
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        128 to "128px Ultra-Low RAM",
                        256 to "256px Low",
                        512 to "512px Balanced"
                    ).forEach { (pxVal, label) ->
                        val selected = currentProxyPx == pxVal
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) ZenithEmerald else CardSurface)
                                .border(1.dp, if (selected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                .clickable { onIntent(WorkspaceIntent.SetBackgroundProxySizePx(pxVal)) }
                                .padding(vertical = 7.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) ObsidianBackground else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Dev Telemetry HUD", style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(text = "Disabled by default • Shows frame ms, draws, textures/geometries, heap, tier & pipeline state", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                    checked = telemetryEnabled,
                    onCheckedChange = { EngineTelemetryStore.setEnabled(it) },
                    modifier = Modifier.testTag("perf_modal_dev_telemetry_switch")
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Hardware Tier Debug Override (Active: ${activeDeviceTier.name})",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Preview DPR ${activeBudget.previewDPR}x • Max Tex ${activeBudget.maxPreviewTexturePx}px • Cache ${activeBudget.maxCachedLayers} layers • Exports always 100% full-res",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val tierOptions: List<Pair<DeviceTier?, String>> = listOf(
                        null to "Auto",
                        DeviceTier.LOW to "LOW",
                        DeviceTier.MID to "MID",
                        DeviceTier.HIGH to "HIGH"
                    )
                    tierOptions.forEach { (overrideTier, label) ->
                        val selected = debugTierOverride == overrideTier
                        val tagSuffix = overrideTier?.name?.lowercase() ?: "auto"
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) ElectricCyan else CardSurface)
                                .border(1.dp, if (selected) ElectricCyan else HairlineBorder, RoundedCornerShape(8.dp))
                                .clickable { DeviceTierProfiler.setDebugTierOverride(overrideTier) }
                                .padding(horizontal = 4.dp)
                                .testTag("perf_modal_tier_override_$tagSuffix"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) ObsidianBackground else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Button(
                onClick = { onIntent(WorkspaceIntent.RunDeepCleanCache); onDismiss() },
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.CleaningServices, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("One-Tap Deep Clean Memory & Cache", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun EffectPresetLibraryModal(
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(24.dp))
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Multi-Effect Preset Library", style = MaterialTheme.typography.titleLarge, color = TextPrimary, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary) }
            }
            Text(text = "Curated Photoshop Layer Styles + Zenith Filter stacks:", style = MaterialTheme.typography.bodyMedium, color = TextMuted)

            FxCatalog.BUILT_IN_PRESETS.forEach { preset ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                        .clickable { onIntent(WorkspaceIntent.ApplyEffectPresetBundle(preset)) }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = preset.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(text = "${preset.category} • ${preset.effects.size} stacked shaders", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                    }
                    Text(text = "APPLY", style = MaterialTheme.typography.labelMedium, color = ZenithEmerald, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun OnlineFontEngineModal(
    scannedFontCount: Int,
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    val curatedTextPresets = listOf(
        Triple("Cyberpunk Neon Glow", StudioFontFamily.CYBER_DISPLAY, 0xFF00E676),
        Triple("Brutalist Heavy Poster", StudioFontFamily.BRUTALIST_HEAVY, 0xFFFFFFFF),
        Triple("Luxury Editorial Serif", StudioFontFamily.EDITORIAL_SERIF, 0xFFFFD600),
        Triple("Chrome Liquid 3D", StudioFontFamily.CLEAN_SANS, 0xFF00E5FF),
        Triple("Terminal HUD Matrix", StudioFontFamily.CODE_MONO, 0xFF00E676),
        Triple("Signature Script Glow", StudioFontFamily.HANDWRITING, 0xFFFF5252),
        Triple("Esport Championship", StudioFontFamily.BRUTALIST_HEAVY, 0xFFFF6D00),
        Triple("Minimal Frosted Title", StudioFontFamily.CLEAN_SANS, 0xFFE2E8F0)
    )

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(24.dp))
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Online Font & Text Preset Engine", style = MaterialTheme.typography.titleLarge, color = TextPrimary, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary) }
            }
            Button(
                onClick = { onIntent(WorkspaceIntent.ScanDeviceSystemFonts) },
                colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = ZenithEmerald),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.FontDownload, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Scan /system/fonts ($scannedFontCount local .ttf/.otf found)", fontWeight = FontWeight.Bold)
            }
            Text(text = "ONE-CLICK CURATED TYPOGRAPHY PRESETS", style = MaterialTheme.typography.labelSmall, color = TextMuted, fontWeight = FontWeight.Bold)
            curatedTextPresets.forEach { (title, fam, col) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.UpdateTextProperties(fontFamily = fam, fontSize = 56f, isBold = true, glowRadius = 14f, glowColorArgb = col))
                            onIntent(WorkspaceIntent.UpdateFillStyle(solidColorArgb = col))
                            onDismiss()
                        }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(text = "${fam.label} • ${fam.category}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Box(modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(ActiveBorderWhite).padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text(text = "USE", style = MaterialTheme.typography.labelSmall, color = ObsidianBackground, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
