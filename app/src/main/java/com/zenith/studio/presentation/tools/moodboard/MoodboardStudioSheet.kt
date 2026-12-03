package com.zenith.studio.presentation.tools.moodboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.ArtboardPlacementDirection
import com.zenith.studio.domain.moodboard.MoodboardBgTint
import com.zenith.studio.domain.moodboard.MoodboardData
import com.zenith.studio.domain.moodboard.MoodboardLayoutMode
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun CreateMoodboardDialog(
    existingCount: Int,
    onCreate: (name: String, widthPx: Int, heightPx: Int, spacingMarginPx: Int, direction: ArtboardPlacementDirection) -> Unit,
    onDismiss: () -> Unit
) {
    var boardName by remember { mutableStateOf("Moodboard ${existingCount + 1}") }
    var widthText by remember { mutableStateOf("1600") }
    var heightText by remember { mutableStateOf("1600") }
    var spacingText by remember { mutableStateOf("150") }
    var direction by remember { mutableStateOf(ArtboardPlacementDirection.RIGHT) }

    fun submit(targetDirection: ArtboardPlacementDirection) {
        val w = widthText.toIntOrNull()?.coerceIn(320, 8192) ?: 1600
        val h = heightText.toIntOrNull()?.coerceIn(320, 8192) ?: 1600
        val margin = spacingText.toIntOrNull()?.coerceIn(0, 2000) ?: 150
        onCreate(
            boardName.ifBlank { "Moodboard ${existingCount + 1}" },
            w,
            h,
            margin,
            targetDirection
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.DashboardCustomize,
                        contentDescription = null,
                        tint = ZenithEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Create Moodboard Canvas",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(16.dp))
                }
            }

            Text(
                text = "Spawns an isolated side-by-side reference masonry board. Never exported with your main artboards.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Board Name", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = boardName,
                    onValueChange = { boardName = it },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("input_moodboard_name")
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Width (px)", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { widthText = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("input_moodboard_width")
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Height (px)", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("input_moodboard_height")
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Spacing Margin (px)", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = spacingText,
                    onValueChange = { spacingText = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("input_moodboard_spacing")
                )
            }

            Text(
                text = "Directional Placement (Relative to Active Artboard)",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )

            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MoodboardDirectionBtn(
                    label = "Up",
                    arrow = "^",
                    selected = direction == ArtboardPlacementDirection.ABOVE,
                    onClick = { direction = ArtboardPlacementDirection.ABOVE }
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MoodboardDirectionBtn(
                        label = "Left",
                        arrow = "<",
                        selected = direction == ArtboardPlacementDirection.LEFT,
                        onClick = { direction = ArtboardPlacementDirection.LEFT }
                    )
                    Box(
                        modifier = Modifier
                            .width(68.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianBackground)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("MAIN", style = MaterialTheme.typography.labelSmall, color = TextMuted, fontWeight = FontWeight.ExtraBold)
                    }
                    MoodboardDirectionBtn(
                        label = "Right",
                        arrow = ">",
                        selected = direction == ArtboardPlacementDirection.RIGHT,
                        onClick = { direction = ArtboardPlacementDirection.RIGHT }
                    )
                }
                MoodboardDirectionBtn(
                    label = "Down",
                    arrow = "v",
                    selected = direction == ArtboardPlacementDirection.BELOW,
                    onClick = { direction = ArtboardPlacementDirection.BELOW }
                )
            }

            Button(
                onClick = { submit(direction) },
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp).testTag("btn_confirm_create_moodboard")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Create Moodboard (${direction.label})", fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun MoodboardDirectionBtn(
    label: String,
    arrow: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(80.dp)
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) CardSurfaceElevated else CardSurface)
            .border(1.dp, if (selected) ZenithEmerald else HairlineBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(arrow, style = MaterialTheme.typography.labelMedium, color = if (selected) ZenithEmerald else TextPrimary, fontWeight = FontWeight.ExtraBold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) ZenithEmerald else TextSecondary, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun MoodboardStudioSheet(
    moodboards: List<MoodboardData>,
    activeMoodboardIndex: Int,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeBoard = moodboards.getOrNull(activeMoodboardIndex) ?: moodboards.firstOrNull()

    val multiImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onIntent(WorkspaceIntent.ImportMoodboardFiles(uris.map { it.toString() }))
        }
    }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onIntent(WorkspaceIntent.ImportMoodboardZip(uri.toString()))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DashboardCustomize, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = activeBoard?.let { "${it.name} (${it.pins.size} Pins)" } ?: "Moodboard Studio",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (activeBoard != null) {
                    Box(
                        modifier = Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CoralDanger.copy(alpha = 0.16f))
                            .border(1.dp, CoralDanger, RoundedCornerShape(8.dp))
                            .clickable { onIntent(WorkspaceIntent.DeleteMoodboard(activeMoodboardIndex)) }
                            .padding(horizontal = 8.dp)
                            .testTag("btn_delete_moodboard_header"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Delete Moodboard", style = MaterialTheme.typography.labelSmall, color = CoralDanger, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    modifier = Modifier
                        .height(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { onIntent(WorkspaceIntent.SetCreateMoodboardDialogOpen(true)) }
                        .padding(horizontal = 8.dp)
                        .testTag("btn_new_moodboard_board"),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+ Board", style = MaterialTheme.typography.labelSmall, color = ZenithEmerald, fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) },
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(15.dp))
                }
            }
        }

        if (activeBoard == null) {
            Button(
                onClick = { onIntent(WorkspaceIntent.SetCreateMoodboardDialogOpen(true)) },
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(38.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Create First Moodboard Canvas", fontWeight = FontWeight.Bold)
            }
            return@Column
        }

        // Board selector strip if multiple moodboards exist
        if (moodboards.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                moodboards.forEachIndexed { idx, mb ->
                    val isSel = idx == activeMoodboardIndex
                    Box(
                        modifier = Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) ActiveBorderWhite else CardSurface)
                            .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable { onIntent(WorkspaceIntent.SelectMoodboard(idx)) }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${mb.name} (${mb.pins.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 1. Primary Ingestion Actions: + Import Images / SVG  &  + Extract Image .ZIP
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    multiImagePicker.launch(
                        arrayOf("image/jpeg", "image/png", "image/webp", "image/svg+xml", "image/*")
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(36.dp).testTag("btn_moodboard_import_images")
            ) {
                Icon(Icons.Default.Collections, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("+ Import Images / SVG", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
            }

            Button(
                onClick = {
                    zipPicker.launch(
                        arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ElectricCyan),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(36.dp).testTag("btn_moodboard_extract_zip")
            ) {
                Icon(Icons.Default.FolderZip, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("+ Extract Image .ZIP", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
            }
        }

        // 2. Layout Mode Chips: Masonry Grid, Uniform Square Grid, Freeform Pinboard
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MoodboardLayoutMode.entries.forEach { mode ->
                val isSel = activeBoard.layoutMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) ActiveBorderWhite else CardSurface)
                        .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { onIntent(WorkspaceIntent.UpdateMoodboardConfig(layoutMode = mode)) }
                        .testTag("chip_moodboard_layout_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (isSel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3. 1-Line Scroll Wheels: Columns (1..10), Gap Spacing (0..120px), Board Opacity (10%..100%)
        PrecisionJogWheel(
            label = "Columns",
            value = activeBoard.columns.toFloat(),
            onValueChange = { onIntent(WorkspaceIntent.UpdateMoodboardConfig(columns = it.roundToInt().coerceIn(1, 10))) },
            valueRange = 1f..10f,
            step = 1f,
            unitSuffix = " cols",
            accentColor = ZenithEmerald,
            testTag = "wheel_moodboard_columns"
        )

        PrecisionJogWheel(
            label = "Gap Spacing",
            value = activeBoard.gapSpacingPx.toFloat(),
            onValueChange = { onIntent(WorkspaceIntent.UpdateMoodboardConfig(gapSpacingPx = it.roundToInt().coerceIn(0, 120))) },
            valueRange = 0f..120f,
            step = 1f,
            unitSuffix = " px",
            accentColor = ElectricCyan,
            testTag = "wheel_moodboard_gap"
        )

        PrecisionJogWheel(
            label = "Board Opacity",
            value = (activeBoard.opacity * 100f).coerceIn(10f, 100f),
            onValueChange = { onIntent(WorkspaceIntent.UpdateMoodboardConfig(opacity = (it / 100f).coerceIn(0.1f, 1f))) },
            valueRange = 10f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ZenithEmerald,
            testTag = "wheel_moodboard_opacity"
        )

        // 4. Show / Hide Moodboard Switch + Board Background Tint
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Show Moodboard", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                    checked = activeBoard.visible,
                    onCheckedChange = { onIntent(WorkspaceIntent.UpdateMoodboardConfig(visible = it)) },
                    modifier = Modifier.testTag("switch_moodboard_visible")
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MoodboardBgTint.entries.forEach { tint ->
                    val isSel = activeBoard.bgTint == tint
                    Box(
                        modifier = Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSel) ActiveBorderWhite else CardSurface)
                            .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(6.dp))
                            .clickable { onIntent(WorkspaceIntent.UpdateMoodboardConfig(bgTint = tint)) }
                            .padding(horizontal = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tint.label.substringBefore(' '),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = if (isSel) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 5. Auto-Extracted Color Palette Bar (AndroidX Palette)
        if (activeBoard.extractedSwatchesArgb.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "AUTO-EXTRACTED MOODBOARD PALETTE (TAP TO COPY #HEX & APPLY)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextMuted,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    activeBoard.extractedSwatchesArgb.forEachIndexed { idx, argb ->
                        val hexCode = String.format(Locale.US, "#%06X", (0xFFFFFF and argb.toInt()))
                        Row(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianBackground)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    copyHexToClipboard(context, hexCode)
                                    onIntent(WorkspaceIntent.ApplySampledReferenceColor(argb))
                                    onIntent(WorkspaceIntent.ShowStatusMessage("Copied $hexCode & applied to active brush/shape fill"))
                                }
                                .padding(horizontal = 6.dp)
                                .testTag("swatch_moodboard_$idx"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb.toInt()))
                                    .border(1.dp, ActiveBorderWhite, CircleShape)
                            )
                            Text(
                                text = hexCode,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 6. Selected Pin Actions
        val selectedPin = activeBoard.selectedPin
        if (selectedPin != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardSurfaceElevated)
                    .border(1.dp, ZenithEmerald.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onIntent(WorkspaceIntent.SendMoodboardPinToArtboard(selectedPin.id)) },
                    colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1.3f).height(32.dp).testTag("btn_moodboard_pin_send_to_artboard")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Send Copy to Main Artboard", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), fontWeight = FontWeight.ExtraBold)
                }

                Button(
                    onClick = {
                        val hex = String.format(Locale.US, "#%06X", (0xFFFFFF and selectedPin.dominantColorArgb.toInt()))
                        copyHexToClipboard(context, hex)
                        onIntent(WorkspaceIntent.ApplySampledReferenceColor(selectedPin.dominantColorArgb))
                        onIntent(WorkspaceIntent.ShowStatusMessage("Sampled $hex from '${selectedPin.name}'"))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = ElectricCyan),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(0.9f).height(32.dp).testTag("btn_moodboard_pin_sample_color")
                ) {
                    Icon(Icons.Default.Colorize, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sample Color", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), fontWeight = FontWeight.Bold)
                }

                IconButton(
                    onClick = { onIntent(WorkspaceIntent.RemoveMoodboardPin(selectedPin.id)) },
                    modifier = Modifier.size(32.dp).testTag("btn_moodboard_pin_remove")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove Pin", tint = CoralDanger, modifier = Modifier.size(16.dp))
                }
            }
        }

        // 7. Delete Moodboard Button (destroys active Moodboard and recycles its bitmaps)
        Button(
            onClick = { onIntent(WorkspaceIntent.DeleteMoodboard(activeMoodboardIndex)) },
            colors = ButtonDefaults.buttonColors(
                containerColor = CoralDanger.copy(alpha = 0.16f),
                contentColor = CoralDanger
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .border(1.dp, CoralDanger, RoundedCornerShape(10.dp))
                .testTag("btn_delete_moodboard")
        ) {
            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Delete Moodboard", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
        }
    }
}

private fun copyHexToClipboard(context: Context, hexCode: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Moodboard Hex Color", hexCode))
    }
}
