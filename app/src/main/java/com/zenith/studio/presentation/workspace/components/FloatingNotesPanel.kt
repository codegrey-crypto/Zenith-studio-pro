package com.zenith.studio.presentation.workspace.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState

/**
 * Compact, Non-Blocking Floating Multi-Note "Notes" PiP Window hosted inside the unified
 * horizontal-bar [FloatingStudioWindow] shell.
 */
@Composable
fun FloatingNotesPanel(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.isNotesPanelOpen) return

    val context = LocalContext.current
    val clipboardManager = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }

    var panelWidthDp by remember { mutableFloatStateOf(244f) }
    var panelHeightDp by remember { mutableFloatStateOf(244f) }

    val notes = state.document.notes
    val totalCount = notes.size.coerceAtLeast(1)
    val safeIndex = if (notes.isNotEmpty()) state.activeNoteIndex.coerceIn(0, notes.lastIndex) else 0
    val activeNote = notes.getOrNull(safeIndex)
    val noteContent = activeNote?.content.orEmpty()

    FloatingStudioWindow(
        title = "NOTE ${safeIndex + 1}/$totalCount",
        icon = Icons.Default.StickyNote2,
        onClose = { onIntent(WorkspaceIntent.SetNotesPanelOpen(false)) },
        modifier = modifier,
        accentColor = ZenithEmerald,
        panelWidth = panelWidthDp.dp,
        panelHeight = panelHeightDp.dp,
        initialXFraction = 0.58f,
        initialYFraction = 0.42f,
        contentPadding = PaddingValues(0.dp),
        testTagPrefix = "notes_panel",
        containerTestTag = "floating_notes_panel",
        dragHeaderTestTag = "notes_panel_drag_header",
        titleTestTag = "notes_panel_index_label",
        minimizeButtonTestTag = "btn_notes_minimize",
        closeButtonTestTag = "btn_notes_close",
        headerActions = {
            if (notes.size > 1) {
                FloatingStudioHeaderActionButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous Note",
                    tint = TextPrimary,
                    testTag = "btn_notes_prev",
                    onClick = { onIntent(WorkspaceIntent.CycleStudioNote(delta = -1)) }
                )
                FloatingStudioHeaderActionButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next Note",
                    tint = TextPrimary,
                    testTag = "btn_notes_next",
                    onClick = { onIntent(WorkspaceIntent.CycleStudioNote(delta = 1)) }
                )
            }
            FloatingStudioHeaderActionButton(
                icon = Icons.Default.Add,
                contentDescription = "Add New Note",
                tint = ZenithEmerald,
                testTag = "btn_notes_add",
                onClick = { onIntent(WorkspaceIntent.AddStudioNote) }
            )
        }
    ) {
        // 1. Distraction-free Multi-Line Editable Note Body
        val scrollState = rememberScrollState()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(ObsidianBackground)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .verticalScroll(scrollState)
                .testTag("notes_panel_editor_container")
        ) {
            BasicTextField(
                value = noteContent,
                onValueChange = { updatedText ->
                    onIntent(WorkspaceIntent.UpdateActiveStudioNote(content = updatedText))
                },
                textStyle = TextStyle(
                    color = TextPrimary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Normal
                ),
                cursorBrush = SolidColor(ZenithEmerald),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("notes_panel_text_input"),
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (noteContent.isEmpty()) {
                            Text(
                                text = "Paste or type reference copy, client briefs, hex codes, or typography snippets here...",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.5.sp
                                ),
                                color = TextMuted
                            )
                        }
                        innerTextField()
                    }
                }
            )
        }

        // 2. Bottom Action Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(CardSurface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                NotesMiniIconButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous Note",
                    tint = if (notes.size > 1) TextPrimary else TextMuted,
                    testTag = "btn_notes_footer_prev",
                    onClick = { onIntent(WorkspaceIntent.CycleStudioNote(delta = -1)) }
                )
                NotesMiniIconButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next Note",
                    tint = if (notes.size > 1) TextPrimary else TextMuted,
                    testTag = "btn_notes_footer_next",
                    onClick = { onIntent(WorkspaceIntent.CycleStudioNote(delta = 1)) }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                NotesMiniActionChip(
                    icon = Icons.Default.ContentPaste,
                    label = "Paste",
                    tint = TextPrimary,
                    testTag = "btn_notes_paste",
                    onClick = {
                        val clipText = clipboardManager
                            ?.primaryClip
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.coerceToText(context)
                            ?.toString()
                            .orEmpty()
                        if (clipText.isNotEmpty()) {
                            val combined = if (noteContent.isBlank()) {
                                clipText
                            } else {
                                "$noteContent\n$clipText"
                            }
                            onIntent(WorkspaceIntent.UpdateActiveStudioNote(content = combined))
                            onIntent(WorkspaceIntent.ShowStatusMessage("Pasted clipboard into Note ${safeIndex + 1}"))
                        } else {
                            onIntent(WorkspaceIntent.ShowStatusMessage("Clipboard is empty"))
                        }
                    }
                )
                NotesMiniActionChip(
                    icon = Icons.Default.ContentCopy,
                    label = "Copy",
                    tint = TextSecondary,
                    testTag = "btn_notes_copy",
                    onClick = {
                        if (noteContent.isNotEmpty()) {
                            clipboardManager?.setPrimaryClip(
                                ClipData.newPlainText("Zenith Studio Note", noteContent)
                            )
                            onIntent(WorkspaceIntent.ShowStatusMessage("Copied Note ${safeIndex + 1} to clipboard"))
                        }
                    }
                )
                NotesMiniActionChip(
                    icon = Icons.Default.Title,
                    label = "To Text",
                    tint = ZenithEmerald,
                    testTag = "btn_notes_send_to_text",
                    onClick = {
                        val payload = noteContent.trim()
                        if (payload.isNotEmpty()) {
                            onIntent(WorkspaceIntent.SendNoteToTextLayer(content = payload))
                        } else {
                            onIntent(WorkspaceIntent.ShowStatusMessage("Type or paste note text first"))
                        }
                    }
                )
                NotesMiniIconButton(
                    icon = Icons.Default.Delete,
                    contentDescription = "Delete Current Note",
                    tint = CoralDanger,
                    testTag = "btn_notes_delete",
                    onClick = { onIntent(WorkspaceIntent.DeleteCurrentStudioNote) }
                )
            }

            // Corner Resize Handle
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CardSurfaceElevated)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            panelWidthDp = (panelWidthDp + dragAmount.x / density).coerceIn(220f, 380f)
                            panelHeightDp = (panelHeightDp + dragAmount.y / density).coerceIn(170f, 380f)
                        }
                    }
                    .testTag("btn_notes_resize_grip"),
                contentAlignment = Alignment.Center
            ) {
                Spacer(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(2.dp)).background(ActiveBorderWhite))
            }
        }
    }
}

@Composable
private fun NotesMiniIconButton(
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

@Composable
private fun NotesMiniActionChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(20.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(CardSurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(10.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
            color = tint,
            fontWeight = FontWeight.Bold
        )
    }
}
