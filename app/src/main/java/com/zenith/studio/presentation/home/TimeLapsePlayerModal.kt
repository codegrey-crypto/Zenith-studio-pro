package com.zenith.studio.presentation.home

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.repository.SavedProjectEntity
import com.zenith.studio.domain.timelapse.TimeLapseRecorder
import com.zenith.studio.domain.timelapse.TimeLapseStepEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Event-Sourced Time-Lapse & Full Studio UI Replay Modal.
 *
 * - Zero-lag event-sourced playback of a project's creation steps.
 * - Live View Mode Switcher:
 *   - `Canvas Only (Clean Artwork)`: Renders the clean artboard at 100% color accuracy.
 *   - `Full UI + Tools & Parameters`: Renders the **actual Zenith Studio workspace interface**
 *     (Top Header Bar, Secondary Artboard Bar, Left Tool Dock Sidebar, Center Artboard with
 *     selection bounding box & handles, Bottom Inspector Bar, open Parameter Bottom Sheets,
 *     and full Modal Popups such as the `Shapes` Catalog Modal grid).
 * - Transport Controls: `[ Play / Pause ]`, `[ Restart ]`, **Interactive Timeline Scrubber**,
 *   **Speed Multiplier (`1x`, `2x`, `4x`, `8x`, `16x`)**, and **`[ Export Time-Lapse MP4 ]`**.
 */
@Composable
fun TimeLapsePlayerModal(
    project: SavedProjectEntity,
    hydratedDocument: StudioDocument,
    initialTutorialMode: Boolean,
    onExportStatusMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var steps by remember(project.id) { mutableStateOf<List<TimeLapseStepEvent>>(emptyList()) }
    var isLoadingSteps by remember(project.id) { mutableStateOf(true) }
    var currentStepIndex by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var speedMultiplier by remember { mutableFloatStateOf(2f) }
    var showTutorialHud by remember { mutableStateOf(initialTutorialMode) }

    var currentFrameBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isExportingMp4 by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }
    var exportDoneBanner by remember { mutableStateOf<String?>(null) }

    // Load or synthesize event-sourced replay steps on background thread
    LaunchedEffect(project.id, hydratedDocument) {
        isLoadingSteps = true
        val loaded = withContext(Dispatchers.Default) {
            TimeLapseRecorder.loadOrSynthesizeEvents(
                context = context,
                project = project,
                hydratedDoc = hydratedDocument
            )
        }
        steps = loaded
        currentStepIndex = 0
        isLoadingSteps = false
        isPlaying = true
    }

    // Render current step frame bitmap whenever currentStepIndex or view mode (showTutorialHud) changes
    LaunchedEffect(steps, currentStepIndex, showTutorialHud) {
        val step = steps.getOrNull(currentStepIndex) ?: return@LaunchedEffect
        val rendered = withContext(Dispatchers.Default) {
            TimeLapseRecorder.renderReplayFrameBitmap(
                step = step,
                totalSteps = steps.size,
                colorProfile = hydratedDocument.config.colorProfile,
                includeTutorialHud = showTutorialHud,
                maxDimensionPx = if (showTutorialHud) 960 else 720
            )
        }
        currentFrameBitmap = rendered
    }

    // Automatic playback loop locked to speedMultiplier (1x, 2x, 4x, 8x, 16x)
    LaunchedEffect(isPlaying, speedMultiplier, steps.size, isLoadingSteps) {
        if (isLoadingSteps || !isPlaying || steps.isEmpty()) return@LaunchedEffect
        while (isPlaying && steps.isNotEmpty()) {
            val delayMs = (680f / speedMultiplier.coerceIn(1f, 16f)).toLong().coerceAtLeast(42L)
            delay(delayMs)
            if (!isPlaying) break
            if (currentStepIndex < steps.lastIndex) {
                currentStepIndex += 1
            } else {
                delay(900L)
                isPlaying = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            currentFrameBitmap = null
        }
    }

    val activeStep = steps.getOrNull(currentStepIndex)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .clip(RoundedCornerShape(22.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(22.dp))
                .padding(14.dp)
                .verticalScroll(rememberScrollState())
                .testTag("modal_timelapse_player"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ZenithEmerald.copy(alpha = 0.16f))
                            .border(1.dp, ZenithEmerald, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = ZenithEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Time-Lapse Replay • ${project.title}",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (steps.isNotEmpty()) {
                                "Step ${currentStepIndex + 1} of ${steps.size} • ${project.widthPx}×${project.heightPx} px • ${if (showTutorialHud) "Full Studio UI Replay" else "Clean Canvas"}"
                            } else {
                                "Hydrating event-sourced timeline..."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(30.dp).testTag("btn_close_timelapse_modal")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }

            // View Mode Switcher: [ Canvas Only (Clean Artwork) ] <-> [ Full UI + Tools & Parameters ]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    false to "Canvas Only (Clean Artwork)",
                    true to "Full UI + Tools & Parameters"
                ).forEach { (isTutorial, label) ->
                    val isSel = showTutorialHud == isTutorial
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) ZenithEmerald else Color.Transparent)
                            .clickable { showTutorialHud = isTutorial }
                            .padding(horizontal = 8.dp)
                            .testTag(if (isTutorial) "btn_timelapse_view_tutorial" else "btn_timelapse_view_canvas"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            tint = if (isSel) ObsidianBackground else TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (isSel) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Replay Viewport: Shows either Clean Canvas or Full Portrait Zenith Studio Interface (Zero Fake Text Banners!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (showTutorialHud) 390.dp else 300.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianBackground)
                    .border(
                        width = 1.dp,
                        color = if (showTutorialHud) ZenithEmerald.copy(alpha = 0.65f) else HairlineBorder,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .testTag("timelapse_replay_viewport"),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingSteps) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(color = ZenithEmerald, modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        Text("Reconstructing Event-Sourced Timeline...", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    }
                } else {
                    val bmp = currentFrameBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Time-Lapse Frame ${currentStepIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp)
                        )
                    }
                }
            }

            // Scrubber Timeline Slider
            if (steps.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = activeStep?.actionTitle ?: "Timeline",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        val pct = ((currentStepIndex.toFloat() / (steps.size - 1).coerceAtLeast(1)) * 100f).roundToInt()
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Slider(
                        value = currentStepIndex.toFloat(),
                        onValueChange = { v ->
                            isPlaying = false
                            currentStepIndex = v.roundToInt().coerceIn(0, steps.lastIndex)
                        },
                        valueRange = 0f..steps.lastIndex.coerceAtLeast(1).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = ZenithEmerald,
                            activeTrackColor = ZenithEmerald,
                            inactiveTrackColor = CardSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .testTag("slider_timelapse_scrubber")
                    )
                }
            }

            // Transport Controls Row: [ Play / Pause ], [ Restart ], Speed Selector (1x, 2x, 4x, 8x, 16x)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Play / Pause Button
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ZenithEmerald)
                            .clickable {
                                if (!isPlaying && currentStepIndex >= steps.lastIndex) {
                                    currentStepIndex = 0
                                }
                                isPlaying = !isPlaying
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("btn_timelapse_play_pause"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = ObsidianBackground,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isPlaying) "Pause" else "Play",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianBackground,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // Restart Button
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                currentStepIndex = 0
                                isPlaying = true
                            }
                            .testTag("btn_timelapse_restart"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = "Restart Time-Lapse",
                            tint = TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Speed Selector Pills: 1x, 2x, 4x, 8x, 16x
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(1f, 2f, 4f, 8f, 16f).forEach { spd ->
                        val isSel = speedMultiplier == spd
                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) ActiveBorderWhite else CardSurface)
                                .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                .clickable { speedMultiplier = spd }
                                .padding(horizontal = 8.dp)
                                .testTag("chip_timelapse_speed_${spd.toInt()}x"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${spd.toInt()}x",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (isSel) ObsidianBackground else TextSecondary,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            if (exportDoneBanner != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ZenithEmerald.copy(alpha = 0.16f))
                        .border(1.dp, ZenithEmerald, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = exportDoneBanner!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (isExportingMp4) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { exportProgress.coerceIn(0f, 1f) },
                        color = ElectricCyan,
                        trackColor = CardSurface,
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        text = "Encoding H.264 MP4 (${(exportProgress * 100).roundToInt()}%)...",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Export Time-Lapse MP4 Button
            Button(
                onClick = {
                    if (isExportingMp4 || steps.isEmpty()) return@Button
                    isExportingMp4 = true
                    exportProgress = 0f
                    exportDoneBanner = null
                    scope.launch(Dispatchers.Default) {
                        val msg = TimeLapseRecorder.exportTimeLapseMp4(
                            context = context,
                            projectTitle = project.title,
                            steps = steps,
                            colorProfile = hydratedDocument.config.colorProfile,
                            includeTutorialHud = showTutorialHud,
                            speedMultiplier = speedMultiplier,
                            onProgress = { p -> exportProgress = p }
                        )
                        withContext(Dispatchers.Main) {
                            isExportingMp4 = false
                            exportDoneBanner = msg
                            onExportStatusMessage(msg)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBackground
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("btn_export_timelapse_mp4")
            ) {
                Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (showTutorialHud) {
                        "Export Time-Lapse MP4 (Full Studio UI)"
                    } else {
                        "Export Time-Lapse MP4 (Clean Artwork)"
                    },
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}
