package com.zenith.studio.presentation.workspace.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.repository.AssetImportEngine
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import kotlin.math.roundToInt

/**
 * Compact, Non-Blocking Floating Multi-Image "Reference Panel" Window hosted inside the unified
 * horizontal-bar [FloatingStudioWindow] shell.
 */
@Composable
fun FloatingReferencePanel(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.isReferencePanelOpen) return

    val context = LocalContext.current
    val multiImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onIntent(WorkspaceIntent.AddReferenceImages(uris.map { it.toString() }))
        }
    }

    var panelWidthDp by remember { mutableFloatStateOf(240f) }
    var panelHeightDp by remember { mutableFloatStateOf(240f) }

    var refZoom by remember(state.activeReferenceIndex) { mutableFloatStateOf(1f) }
    var refPanX by remember(state.activeReferenceIndex) { mutableFloatStateOf(0f) }
    var refPanY by remember(state.activeReferenceIndex) { mutableFloatStateOf(0f) }
    var flipHorizontal by remember { mutableStateOf(false) }
    var isGrayscale by remember { mutableStateOf(false) }
    var isSamplingColor by remember { mutableStateOf(false) }

    val uris = state.referenceImageUris
    val totalCount = uris.size
    val safeIndex = if (totalCount > 0) state.activeReferenceIndex.coerceIn(0, totalCount - 1) else 0
    val activeUri = uris.getOrNull(safeIndex)

    val activeBitmap: Bitmap? = remember(activeUri, state.isLowRamMode) {
        if (activeUri != null) {
            AssetImportEngine.decodeAndCacheUri(context, activeUri)
        } else null
    }

    val grayscaleFilter = remember(isGrayscale) {
        if (isGrayscale) {
            ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        } else null
    }

    val fallbackSwatches = remember {
        intArrayOf(
            0xFF10B981.toInt(), 0xFF00E5FF.toInt(), 0xFF7AA2F7.toInt(), 0xFFCBA6F7.toInt(),
            0xFFFCEE0A.toInt(), 0xFFFF6B4A.toInt(), 0xFFF8FAFC.toInt(), 0xFF1E293B.toInt()
        )
    }

    fun sampleColorAtNormalized(nx: Float, ny: Float) {
        val adjX = (if (flipHorizontal) 1f - nx else nx).coerceIn(0f, 0.999f)
        val adjY = ny.coerceIn(0f, 0.999f)
        val rawArgb: Int = if (activeBitmap != null && !activeBitmap.isRecycled) {
            val px = (adjX * activeBitmap.width).toInt().coerceIn(0, activeBitmap.width - 1)
            val py = (adjY * activeBitmap.height).toInt().coerceIn(0, activeBitmap.height - 1)
            activeBitmap.getPixel(px, py)
        } else {
            val colIdx = ((adjX * 4).toInt() + (if (adjY >= 0.5f) 4 else 0)).coerceIn(0, fallbackSwatches.lastIndex)
            fallbackSwatches[colIdx]
        }
        val finalArgb = if (isGrayscale) {
            val r = AndroidColor.red(rawArgb)
            val g = AndroidColor.green(rawArgb)
            val b = AndroidColor.blue(rawArgb)
            val lum = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
            AndroidColor.argb(255, lum, lum, lum)
        } else {
            rawArgb or (0xFF shl 24)
        }
        onIntent(WorkspaceIntent.ApplySampledReferenceColor(finalArgb.toLong() and 0xFFFFFFFFL))
    }

    FloatingStudioWindow(
        title = if (totalCount > 0) "REF ${safeIndex + 1}/$totalCount" else "REFERENCE",
        icon = Icons.Default.Collections,
        onClose = { onIntent(WorkspaceIntent.SetReferencePanelOpen(false)) },
        modifier = modifier,
        accentColor = ZenithEmerald,
        borderColor = if (isSamplingColor) ZenithEmerald else HairlineBorder,
        panelWidth = panelWidthDp.dp,
        panelHeight = panelHeightDp.dp,
        initialXFraction = 0.58f,
        initialYFraction = 0.08f,
        contentPadding = PaddingValues(0.dp),
        testTagPrefix = "reference_panel",
        containerTestTag = "floating_reference_panel",
        dragHeaderTestTag = "reference_panel_drag_header",
        titleTestTag = "reference_panel_index_label",
        minimizeButtonTestTag = "btn_reference_minimize",
        closeButtonTestTag = "btn_reference_close",
        headerActions = {
            FloatingStudioHeaderActionButton(
                icon = Icons.Default.Add,
                contentDescription = "Add Reference Images",
                tint = ZenithEmerald,
                testTag = "btn_reference_add_images",
                onClick = { multiImageLauncher.launch("image/*") }
            )
        }
    ) {
        // 1. Interactive Reference Viewport (Pinch-to-Zoom + Pan + Tap Eyedropper Sampling)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(ObsidianBackground)
                .pointerInput(isSamplingColor, activeBitmap, flipHorizontal, isGrayscale) {
                    detectTapGestures { tapOffset ->
                        if (isSamplingColor) {
                            val nx = (tapOffset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (tapOffset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            sampleColorAtNormalized(nx, ny)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        refZoom = (refZoom * zoom).coerceIn(0.5f, 6f)
                        refPanX += pan.x
                        refPanY += pan.y
                    }
                }
                .testTag("reference_panel_viewport")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                withTransform({
                    translate(left = refPanX, top = refPanY)
                    scale(
                        scaleX = refZoom * (if (flipHorizontal) -1f else 1f),
                        scaleY = refZoom,
                        pivot = Offset(size.width / 2f, size.height / 2f)
                    )
                }) {
                    if (activeBitmap != null && !activeBitmap.isRecycled) {
                        val img = activeBitmap.asImageBitmap()
                        val scale = minOf(
                            size.width / img.width.coerceAtLeast(1).toFloat(),
                            size.height / img.height.coerceAtLeast(1).toFloat()
                        )
                        val dstW = (img.width * scale).roundToInt().coerceAtLeast(1)
                        val dstH = (img.height * scale).roundToInt().coerceAtLeast(1)
                        val dstX = ((size.width - dstW) / 2f).roundToInt()
                        val dstY = ((size.height - dstH) / 2f).roundToInt()
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(dstX, dstY),
                            dstSize = IntSize(dstW, dstH),
                            colorFilter = grayscaleFilter
                        )
                    } else {
                        val cellW = size.width / 4f
                        val cellH = size.height / 2f
                        for (i in fallbackSwatches.indices) {
                            val col = i % 4
                            val row = i / 4
                            val raw = fallbackSwatches[i]
                            val drawCol = if (isGrayscale) {
                                val lum = (0.299f * AndroidColor.red(raw) + 0.587f * AndroidColor.green(raw) + 0.114f * AndroidColor.blue(raw)) / 255f
                                Color(lum, lum, lum, 1f)
                            } else Color(raw)
                            drawRect(
                                color = drawCol,
                                topLeft = Offset(col * cellW, row * cellH),
                                size = Size(cellW, cellH)
                            )
                        }
                    }
                }
            }

            if (totalCount > 1) {
                RefMiniIconButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous Reference",
                    tint = TextPrimary,
                    testTag = "btn_reference_prev",
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp),
                    onClick = { onIntent(WorkspaceIntent.CycleReferenceImage(delta = -1)) }
                )
                RefMiniIconButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next Reference",
                    tint = TextPrimary,
                    testTag = "btn_reference_next",
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp),
                    onClick = { onIntent(WorkspaceIntent.CycleReferenceImage(delta = 1)) }
                )
            }

            if (totalCount == 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSurface.copy(alpha = 0.88f))
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { multiImageLauncher.launch("image/*") }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "+ Tap to Load Reference",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2. Bottom Control Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(CardSurface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RefMiniIconButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Previous Reference Image",
                tint = if (totalCount > 1) TextPrimary else TextMuted,
                testTag = "btn_reference_footer_prev",
                onClick = { onIntent(WorkspaceIntent.CycleReferenceImage(delta = -1)) }
            )
            RefMiniIconButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Next Reference Image",
                tint = if (totalCount > 1) TextPrimary else TextMuted,
                testTag = "btn_reference_footer_next",
                onClick = { onIntent(WorkspaceIntent.CycleReferenceImage(delta = 1)) }
            )
            RefMiniIconButton(
                icon = Icons.Default.Remove,
                contentDescription = "Zoom Out Reference",
                tint = TextSecondary,
                testTag = "btn_reference_zoom_out",
                onClick = { refZoom = (refZoom / 1.25f).coerceIn(0.5f, 6f) }
            )
            RefMiniIconButton(
                icon = Icons.Default.Add,
                contentDescription = "Zoom In Reference",
                tint = TextSecondary,
                testTag = "btn_reference_zoom_in",
                onClick = { refZoom = (refZoom * 1.25f).coerceIn(0.5f, 6f) }
            )
            RefMiniIconButton(
                icon = Icons.Default.CenterFocusStrong,
                contentDescription = "Reset Reference Zoom",
                tint = TextSecondary,
                testTag = "btn_reference_zoom_reset",
                onClick = {
                    refZoom = 1f
                    refPanX = 0f
                    refPanY = 0f
                }
            )
            RefMiniIconButton(
                icon = Icons.Default.Flip,
                contentDescription = "Flip Reference Horizontal",
                tint = if (flipHorizontal) ZenithEmerald else TextSecondary,
                testTag = "btn_reference_flip",
                onClick = { flipHorizontal = !flipHorizontal }
            )
            RefMiniIconButton(
                icon = Icons.Default.Contrast,
                contentDescription = "Toggle Reference Grayscale",
                tint = if (isGrayscale) ZenithEmerald else TextSecondary,
                testTag = "btn_reference_grayscale",
                onClick = { isGrayscale = !isGrayscale }
            )
            RefMiniIconButton(
                icon = Icons.Default.Colorize,
                contentDescription = "Sample Color from Reference",
                tint = if (isSamplingColor) ZenithEmerald else TextSecondary,
                testTag = "btn_reference_eyedropper",
                onClick = {
                    isSamplingColor = !isSamplingColor
                    sampleColorAtNormalized(0.5f, 0.5f)
                }
            )
            RefMiniIconButton(
                icon = Icons.Default.Delete,
                contentDescription = "Delete Current Reference Image",
                tint = if (totalCount > 0) CoralDanger else TextMuted,
                testTag = "btn_reference_delete_current",
                onClick = { onIntent(WorkspaceIntent.RemoveCurrentReferenceImage) }
            )
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CardSurfaceElevated)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            panelWidthDp = (panelWidthDp + dragAmount.x / density).coerceIn(220f, 340f)
                            panelHeightDp = (panelHeightDp + dragAmount.y / density).coerceIn(180f, 360f)
                        }
                    }
                    .testTag("btn_reference_resize_grip"),
                contentAlignment = Alignment.Center
            ) {
                Spacer(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(2.dp)).background(ActiveBorderWhite))
            }
        }
    }
}

@Composable
private fun RefMiniIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(CardSurfaceElevated)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(12.dp)
        )
    }
}
