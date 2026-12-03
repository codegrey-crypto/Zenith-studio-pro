package com.zenith.studio.presentation.workspace.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.domain.rendering.ExportFormat
import com.zenith.studio.domain.rendering.ExportPipelineState
import com.zenith.studio.domain.rendering.MissingExportAsset
import com.zenith.studio.domain.serialization.ZenithProjectSerializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun ExportProjectDialog(
    document: StudioDocument = StudioDocument(),
    defaultFormat: ExportFormat = ExportFormat.PNG,
    defaultQuality: Int = 95,
    defaultScaleMultiplier: Float = 1f,
    defaultTransparentBg: Boolean = true,
    exportState: ExportPipelineState = ExportPipelineState.Idle,
    onExport: (ExportFormat, Float, Int, Boolean, Set<String>?, Boolean) -> Unit,
    onRelinkMissingAsset: ((MissingExportAsset) -> Unit)? = null,
    onResetExportState: () -> Unit = {},
    onCancelExport: () -> Unit = {},
    onCopyMessage: (String) -> Unit = {},
    isLowRamMode: Boolean = DevicePerformanceProfile.currentProfile.isLowEndDevice,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var selectedFormat by remember(defaultFormat) { mutableStateOf(defaultFormat) }
    var quality by remember(defaultQuality) { mutableIntStateOf(defaultQuality.coerceIn(10, 100)) }
    var scaleMultiplier by remember(defaultScaleMultiplier) { mutableFloatStateOf(defaultScaleMultiplier) }
    var transparentBg by remember(defaultTransparentBg) { mutableStateOf(defaultTransparentBg) }
    var showDeclarativePreview by remember { mutableStateOf(false) }
    var previewAsJson by remember { mutableStateOf(false) }
    var declarativePreviewText by remember { mutableStateOf("") }
    var selectedArtboardIds by remember(document.projectId, document.title, document.artboards.size) {
        mutableStateOf(document.artboards.map { it.id }.toSet())
    }
    val modalSurface = if (isLowRamMode) DevicePerformanceProfile.LiteModeModalSurface else ElevatedSlate
    val isBusy = exportState.isActive

    val gridFormats = remember {
        listOf(
            ExportFormat.PNG,
            ExportFormat.JPEG,
            ExportFormat.WEBP_LOSSLESS,
            ExportFormat.SVG,
            ExportFormat.PDF,
            ExportFormat.DPROJ_ARCHIVE,
            ExportFormat.XCF,
            ExportFormat.ALIGHT_XML
        )
    }

    LaunchedEffect(document, showDeclarativePreview, previewAsJson) {
        if (!showDeclarativePreview) {
            declarativePreviewText = ""
        } else {
            declarativePreviewText = withContext(Dispatchers.Default) {
                if (previewAsJson) ZenithProjectSerializer.toZenithJson(document)
                else ZenithProjectSerializer.toZenithXml(document)
            }
        }
    }

    val activeAb = document.activeArtboard
    val targetOutW = (activeAb.widthPx * scaleMultiplier).roundToInt()
    val targetOutH = (activeAb.heightPx * scaleMultiplier).roundToInt()

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isBusy,
            dismissOnClickOutside = !isBusy
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(modalSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Export",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    if (document.title.isNotBlank()) {
                        Text(
                            text = "${document.title} • ${targetOutW}×${targetOutH} px",
                            fontSize = 12.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (showDeclarativePreview) "Hide Code" else "Code",
                        fontSize = 12.sp,
                        color = if (isBusy) TextMuted else ZenithEmerald,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isBusy) { showDeclarativePreview = !showDeclarativePreview }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    )
                    IconButton(
                        onClick = { if (!isBusy) onDismiss() },
                        enabled = !isBusy,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_close_export_dialog")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close export dialog",
                            tint = if (isBusy) TextMuted else TextSecondary
                        )
                    }
                }
            }

            // Segmented quick project actions: Save .ZML, Save .ZENITH, Share .DPROJ
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onExport(ExportFormat.ZENITH_XML, 1f, 100, true, selectedArtboardIds, false) },
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_export_zenith_xml")
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save .ZML", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
                Button(
                    onClick = { onExport(ExportFormat.ZENITH_JSON, 1f, 100, true, selectedArtboardIds, false) },
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ElectricCyan),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_export_zenith_json")
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(".ZENITH", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
                Button(
                    onClick = { onExport(ExportFormat.SHARE_DPROJ_ARCHIVE, 1f, 100, true, selectedArtboardIds, false) },
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ZenithEmerald),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_share_dproj_archive")
                ) {
                    Icon(Icons.Default.IosShare, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(".DPROJ", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
            }

            if (showDeclarativePreview) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (!previewAsJson) ZenithEmerald else CardSurface)
                                    .clickable { previewAsJson = false }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(".ZML", fontSize = 11.sp, color = if (!previewAsJson) ObsidianBackground else TextSecondary, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (previewAsJson) ZenithEmerald else CardSurface)
                                    .clickable { previewAsJson = true }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(".ZENITH", fontSize = 11.sp, color = if (previewAsJson) ObsidianBackground else TextSecondary, fontWeight = FontWeight.Bold)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CardSurface)
                                .clickable {
                                    clipboard.setText(AnnotatedString(declarativePreviewText))
                                    onCopyMessage("Copied project code to clipboard")
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy project code", tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy", fontSize = 11.sp, color = ZenithEmerald, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 112.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardSurface)
                            .padding(8.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = declarativePreviewText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Multi-Artboard Selection Checklist (when project has 2+ artboards)
            if (document.artboards.size > 1) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .alpha(if (isBusy) 0.55f else 1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Artboards (${selectedArtboardIds.size}/${document.artboards.size})",
                            fontSize = 12.sp,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selectedArtboardIds.size == document.artboards.size) ZenithEmerald
                                        else ObsidianBackground
                                    )
                                    .clickable(enabled = !isBusy) {
                                        selectedArtboardIds = document.artboards.map { it.id }.toSet()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("btn_export_all_artboards")
                            ) {
                                Text(
                                    text = "All",
                                    fontSize = 11.sp,
                                    color = if (selectedArtboardIds.size == document.artboards.size) ObsidianBackground else TextSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selectedArtboardIds == setOf(document.activeArtboard.id)) ElectricCyan
                                        else ObsidianBackground
                                    )
                                    .clickable(enabled = !isBusy) {
                                        selectedArtboardIds = setOf(document.activeArtboard.id)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("btn_export_active_artboard_only")
                            ) {
                                Text(
                                    text = "Active",
                                    fontSize = 11.sp,
                                    color = if (selectedArtboardIds == setOf(document.activeArtboard.id)) ObsidianBackground else TextSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 96.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        document.artboards.forEachIndexed { idx, ab ->
                            val isChecked = ab.id in selectedArtboardIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isChecked) ElevatedSlate else ObsidianBackground)
                                    .clickable(enabled = !isBusy) {
                                        selectedArtboardIds = if (isChecked && selectedArtboardIds.size > 1) {
                                            selectedArtboardIds - ab.id
                                        } else {
                                            selectedArtboardIds + ab.id
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .testTag("chk_export_artboard_${ab.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (isChecked) ZenithEmerald else ObsidianBackground)
                                            .border(1.dp, if (isChecked) ZenithEmerald else HairlineBorder, RoundedCornerShape(4.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isChecked) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = ObsidianBackground,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${idx + 1}. ${ab.name}",
                                        fontSize = 12.sp,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${ab.widthPx}×${ab.heightPx}",
                                    fontSize = 11.sp,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                }
            }

            // Format selection grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (isBusy) 0.55f else 1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                gridFormats.chunked(3).forEach { rowFormats ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowFormats.forEach { fmt ->
                            val isSel = selectedFormat == fmt
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSel) CardSurfaceElevated else CardSurface)
                                    .border(
                                        width = if (isSel) 1.5.dp else 1.dp,
                                        color = if (isSel) ZenithEmerald else HairlineBorder,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable(enabled = !isBusy) {
                                        selectedFormat = fmt
                                        if (exportState !is ExportPipelineState.Idle) onResetExportState()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .testTag("export_tile_${fmt.ext}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = fmt.title,
                                    fontSize = 13.sp,
                                    color = if (isSel) ZenithEmerald else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = fmt.badge,
                                    fontSize = 10.sp,
                                    color = if (isSel) ElectricCyan else TextMuted,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        repeat(3 - rowFormats.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // Resolution scale selector (1x, 2x, 3x, 4x)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (isBusy) 0.55f else 1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(1f to "1x", 2f to "2x", 3f to "3x", 4f to "4x").forEach { (scale, label) ->
                    val isSel = scaleMultiplier == scale
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) CardSurfaceElevated else ObsidianBackground)
                            .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable(enabled = !isBusy) {
                                scaleMultiplier = scale
                                if (exportState !is ExportPipelineState.Idle) onResetExportState()
                            }
                            .testTag("btn_export_scale_${scale.toInt()}x"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSel) ElectricCyan else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (selectedFormat == ExportFormat.JPEG || selectedFormat == ExportFormat.WEBP_LOSSY || selectedFormat == ExportFormat.WEBP_LOSSLESS) {
                PrecisionJogWheel(
                    label = "Quality",
                    value = quality.toFloat(),
                    onValueChange = { if (!isBusy) quality = it.toInt() },
                    valueRange = 10f..100f,
                    step = 1f,
                    unitSuffix = "%",
                    accentColor = ZenithEmerald,
                    testTag = "slider_export_quality",
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (selectedFormat == ExportFormat.PNG || selectedFormat == ExportFormat.WEBP_LOSSLESS || selectedFormat == ExportFormat.SVG || selectedFormat == ExportFormat.XCF) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "Transparent Background", fontSize = 13.sp, color = TextPrimary)
                    com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                        checked = transparentBg,
                        onCheckedChange = { if (!isBusy) transparentBg = it },
                        enabled = !isBusy
                    )
                }
            }

            // Deterministic Zero-Layout-Shift Export Pipeline Status Feedback Area (180ms Operate Mode transitions)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("export_status_panel")
            ) {
                AnimatedContent(
                    targetState = exportState,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(durationMillis = 180)) togetherWith
                            fadeOut(animationSpec = tween(durationMillis = 150))
                    },
                    label = "export_pipeline_state_transition"
                ) { state ->
                    when (state) {
                        is ExportPipelineState.Idle -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CardSurface)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Full-res WYSIWYG export ready",
                                    fontSize = 12.sp,
                                    color = TextSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${targetOutW}×${targetOutH}",
                                    fontSize = 12.sp,
                                    color = ZenithEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        is ExportPipelineState.HydratingAssets -> {
                            val label = if (state.totalCount > 0) {
                                "Hydrating full-res images (${state.loadedCount}/${state.totalCount})..."
                            } else {
                                "Hydrating full-res images..."
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CardSurfaceElevated)
                                    .border(1.dp, ElectricCyan.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                                    .testTag("export_stage_hydrating"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (state.totalCount > 0) {
                                    LinearProgressIndicator(
                                        progress = { (state.loadedCount.toFloat() / state.totalCount.toFloat()).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                        color = ElectricCyan,
                                        trackColor = ObsidianBackground
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                        color = ElectricCyan,
                                        trackColor = ObsidianBackground
                                    )
                                }
                            }
                        }

                        is ExportPipelineState.Rendering -> {
                            val pct = (state.progress * 100f).roundToInt().coerceIn(0, 100)
                            val stageLabel = if (state.totalArtboards > 1) {
                                "Rendering effects • Artboard ${state.artboardIndex}/${state.totalArtboards} ($pct%)..."
                            } else {
                                "Rendering effects ($pct%)..."
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CardSurfaceElevated)
                                    .border(1.dp, ZenithEmerald.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                                    .testTag("export_stage_rendering"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stageLabel,
                                    fontSize = 12.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                LinearProgressIndicator(
                                    progress = { state.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                    color = ZenithEmerald,
                                    trackColor = ObsidianBackground
                                )
                            }
                        }

                        is ExportPipelineState.Encoding -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CardSurfaceElevated)
                                    .border(1.dp, ZenithEmerald.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                                    .testTag("export_stage_encoding"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Saving ${selectedFormat.title}...",
                                    fontSize = 12.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                    color = ZenithEmerald,
                                    trackColor = ObsidianBackground
                                )
                            }
                        }

                        is ExportPipelineState.Success -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ZenithEmerald.copy(alpha = 0.14f))
                                    .border(1.dp, ZenithEmerald.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                                    .testTag("export_stage_success"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Export succeeded",
                                    tint = ZenithEmerald,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = state.message,
                                    fontSize = 12.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        is ExportPipelineState.Failure -> {
                            // In-place danger-subtle error banner: never silently falls back to a proxy
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CoralDanger.copy(alpha = 0.14f))
                                    .border(1.dp, CoralDanger.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                                    .testTag("export_error_banner"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = "Export error",
                                        tint = CoralDanger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (state.missingAssets.isNotEmpty()) {
                                                "Full-Resolution Source Missing"
                                            } else {
                                                "Export Failed"
                                            },
                                            fontSize = 13.sp,
                                            color = CoralDanger,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = state.error,
                                            fontSize = 12.sp,
                                            color = TextPrimary
                                        )
                                        if (state.missingAssets.isNotEmpty()) {
                                            Text(
                                                text = "Affected: " + state.missingAssets.joinToString(", ") { it.layerName },
                                                fontSize = 11.sp,
                                                color = TextSecondary,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }

                                if (state.missingAssets.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (onRelinkMissingAsset != null) {
                                            Button(
                                                onClick = { onRelinkMissingAsset(state.missingAssets.first()) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = CoralDanger,
                                                    contentColor = TextPrimary
                                                ),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("btn_export_relink_asset")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.ImageSearch,
                                                    contentDescription = "Relink or re-import original image",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Relink", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onExport(
                                                    selectedFormat,
                                                    scaleMultiplier,
                                                    quality,
                                                    transparentBg,
                                                    selectedArtboardIds,
                                                    true
                                                )
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("btn_export_proxy_anyway")
                                        ) {
                                            Text(
                                                text = "Proxy Anyway",
                                                fontSize = 12.sp,
                                                color = TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        is ExportPipelineState.Cancelled -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CardSurfaceElevated)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                                    .testTag("export_stage_cancelled"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Export cancelled",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = state.message,
                                    fontSize = 12.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Primary Action Footer (>= 48dp touch targets)
            if (isBusy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancelExport,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralDanger),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CoralDanger.copy(alpha = 0.75f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_cancel_export")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel active export",
                            tint = CoralDanger,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Cancel Export",
                            fontSize = 14.sp,
                            color = CoralDanger,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            } else if (exportState is ExportPipelineState.Success) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onResetExportState,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_export_again")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextPrimary)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export Again", fontSize = 13.sp, color = TextPrimary, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_export_done")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Done", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            } else {
                Button(
                    onClick = {
                        onExport(
                            selectedFormat,
                            scaleMultiplier,
                            quality,
                            transparentBg,
                            selectedArtboardIds,
                            false
                        )
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZenithEmerald,
                        contentColor = ObsidianBackground,
                        disabledContainerColor = CardSurfaceElevated,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics { if (isBusy) disabled() }
                        .testTag("btn_confirm_export")
                ) {
                    Icon(Icons.Default.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    val countSuffix = if (document.artboards.size > 1) " • ${selectedArtboardIds.size} Artboard(s)" else ""
                    val btnLabel = when (exportState) {
                        is ExportPipelineState.HydratingAssets -> "Hydrating Full-Res Images..."
                        is ExportPipelineState.Rendering -> "Rendering Effects..."
                        is ExportPipelineState.Encoding -> "Saving..."
                        is ExportPipelineState.Failure -> "Retry Export ${selectedFormat.title} (${scaleMultiplier.toInt()}x)"
                        is ExportPipelineState.Cancelled -> "Export ${selectedFormat.title} (${scaleMultiplier.toInt()}x)$countSuffix"
                        else -> "Export ${selectedFormat.title} (${scaleMultiplier.toInt()}x)$countSuffix"
                    }
                    Text(
                        text = btnLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
