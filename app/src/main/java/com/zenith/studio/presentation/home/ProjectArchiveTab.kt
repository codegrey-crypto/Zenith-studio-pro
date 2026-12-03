package com.zenith.studio.presentation.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.repository.SavedElementEntity
import com.zenith.studio.data.repository.SavedProjectEntity

@Composable
fun PreviousProjectsSection(
    projects: List<SavedProjectEntity>,
    onOpenProject: (SavedProjectEntity) -> Unit,
    onExportProject: (SavedProjectEntity) -> Unit,
    onDeleteProject: (Long) -> Unit,
    onImportProjectFile: () -> Unit = {},
    onPlayTimeLapseProject: (SavedProjectEntity) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var pendingDeleteProject by remember { mutableStateOf<SavedProjectEntity?>(null) }
    var selectedProjectIds by remember { mutableStateOf(setOf<Long>()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val isSelectionMode = selectedProjectIds.isNotEmpty()
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp

    pendingDeleteProject?.let { target ->
        ProjectDeleteConfirmationDialog(
            project = target,
            onConfirmDelete = {
                onDeleteProject(target.id)
                selectedProjectIds = selectedProjectIds - target.id
                pendingDeleteProject = null
            },
            onDismiss = { pendingDeleteProject = null }
        )
    }

    if (showBatchDeleteConfirm && selectedProjectIds.isNotEmpty()) {
        BatchDeleteProjectsConfirmationDialog(
            selectedCount = selectedProjectIds.size,
            onConfirmDelete = {
                val idsToRemove = selectedProjectIds.toList()
                selectedProjectIds = emptySet()
                showBatchDeleteConfirm = false
                idsToRemove.forEach { id -> onDeleteProject(id) }
            },
            onDismiss = { showBatchDeleteConfirm = false }
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(text = "SAVED GRAPHICS ARCHIVE", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                Text(
                    text = if (isSelectionMode) {
                        "${selectedProjectIds.size} of ${projects.size} Selected"
                    } else {
                        "${projects.size} Designs Stored • Hold any card to multi-select"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelectionMode) ZenithEmerald else TextSecondary
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ZenithEmerald)
                    .clickable { onImportProjectFile() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("btn_archive_import_project"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(imageVector = Icons.Default.FolderOpen, contentDescription = null, tint = ObsidianBackground, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(text = "IMPORT .JSON / .ZML", style = MaterialTheme.typography.labelSmall, color = ObsidianBackground, fontWeight = FontWeight.ExtraBold)
            }
        }

        // Sticky Selection Mode Action Bar (Select All, Cancel, Delete Selected)
        if (isSelectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(CardSurfaceElevated)
                    .border(
                        width = if (borderW > 0.dp) borderW else 1.dp,
                        color = ZenithEmerald,
                        shape = RoundedCornerShape(cardRadius)
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("bar_project_multi_select_actions"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. [ Select All (N) ]
                val allSelected = selectedProjectIds.size == projects.size && projects.isNotEmpty()
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (allSelected) ZenithEmerald else CardSurface)
                        .border(borderW, ZenithEmerald, RoundedCornerShape(btnRadius))
                        .clickable {
                            selectedProjectIds = if (allSelected) {
                                emptySet()
                            } else {
                                projects.map { it.id }.toSet()
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                        .testTag("btn_select_all_projects"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.DoneAll,
                        contentDescription = null,
                        tint = if (allSelected) ObsidianBackground else ZenithEmerald,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Select All (${projects.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (allSelected) ObsidianBackground else ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }

                // 2. [ Cancel ]
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(borderW, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { selectedProjectIds = emptySet() }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                        .testTag("btn_cancel_project_selection"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // 3. [ Delete Selected (N) ]
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CoralDanger)
                        .clickable { showBatchDeleteConfirm = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("btn_delete_selected_projects"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = ObsidianBackground,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Delete Selected (${selectedProjectIds.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianBackground,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        if (projects.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(CardSurface)
                    .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
                    .padding(vertical = 28.dp, horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(imageVector = Icons.Default.FolderOpen, contentDescription = null, tint = TextMuted, modifier = Modifier.size(28.dp))
                Text(text = "No Saved Projects Yet", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                Text(
                    text = "Initialize a new canvas in 'Create Canvas' and your saved projects will appear here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            if (!isSelectionMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(cardRadius))
                        .background(CardSurface)
                        .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Tip: Tap and hold any project card to select and delete multiple projects at once!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }

            projects.forEach { project ->
                val isSelected = selectedProjectIds.contains(project.id)
                ProjectArchiveRowCard(
                    project = project,
                    isSelectionMode = isSelectionMode,
                    isSelected = isSelected,
                    onOpenProject = {
                        if (isSelectionMode) {
                            selectedProjectIds = if (isSelected) {
                                selectedProjectIds - project.id
                            } else {
                                selectedProjectIds + project.id
                            }
                        } else {
                            onOpenProject(project)
                        }
                    },
                    onLongPressProject = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        selectedProjectIds = if (isSelected) {
                            selectedProjectIds - project.id
                        } else {
                            selectedProjectIds + project.id
                        }
                    },
                    onExportProject = { onExportProject(project) },
                    onDeleteProject = { pendingDeleteProject = project },
                    onPlayTimeLapseProject = { onPlayTimeLapseProject(project) }
                )
            }
        }
    }
}

@Composable
private fun BatchDeleteProjectsConfirmationDialog(
    selectedCount: Int,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cardRadius))
                .background(ElevatedSlate)
                .border(1.dp, CoralDanger.copy(alpha = 0.65f), RoundedCornerShape(cardRadius))
                .padding(16.dp)
                .testTag("dialog_confirm_batch_delete_projects"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = CoralDanger,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Delete $selectedCount Selected Project${if (selectedCount == 1) "" else "s"}?",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "This action permanently removes the $selectedCount selected project${if (selectedCount == 1) "" else "s"} and their thumbnails from your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(btnRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianBackground,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("btn_cancel_batch_delete_projects")
                ) {
                    Text("Cancel", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onConfirmDelete,
                    shape = RoundedCornerShape(btnRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoralDanger,
                        contentColor = ObsidianBackground
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("btn_confirm_batch_delete_projects")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete ($selectedCount)", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

@Composable
private fun ProjectDeleteConfirmationDialog(
    project: SavedProjectEntity,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val thumbFile = remember(project.id) {
        com.zenith.studio.domain.rendering.ProjectThumbnailManager.getThumbnailFile(context, project.id)
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(ElevatedSlate)
                .border(1.dp, CoralDanger.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                .padding(16.dp)
                .testTag("dialog_confirm_delete_project"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = CoralDanger,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Delete Project?",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 52.dp, height = 64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbFile.exists() && thumbFile.length() > 64L) {
                        coil.compose.AsyncImage(
                            model = thumbFile,
                            contentDescription = "Thumbnail of ${project.title}",
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${project.widthPx} × ${project.heightPx} px",
                        style = MaterialTheme.typography.labelMedium,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "This action permanently removes the saved project.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianBackground,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("btn_cancel_delete_project")
                ) {
                    Text("Cancel", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onConfirmDelete,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoralDanger,
                        contentColor = ObsidianBackground
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("btn_confirm_delete_project")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectArchiveRowCard(
    project: SavedProjectEntity,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onOpenProject: () -> Unit,
    onLongPressProject: () -> Unit,
    onExportProject: () -> Unit,
    onDeleteProject: () -> Unit,
    onPlayTimeLapseProject: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val borderW = StudioThemeManager.effectiveBorderWidthDp.dp
    val thumbFile = androidx.compose.runtime.remember(project.id) {
        com.zenith.studio.domain.rendering.ProjectThumbnailManager.getThumbnailFile(context, project.id)
    }
    var thumbVersion by androidx.compose.runtime.remember(project.id, project.updatedAt) {
        androidx.compose.runtime.mutableLongStateOf(
            if (thumbFile.exists() && thumbFile.length() > 64L) project.updatedAt else 0L
        )
    }

    androidx.compose.runtime.LaunchedEffect(project.id, project.updatedAt) {
        val ensured = com.zenith.studio.domain.rendering.ProjectThumbnailManager.ensureThumbnailForEntity(context, project)
        if (ensured != null && ensured.exists()) {
            thumbVersion = maxOf(project.updatedAt, ensured.lastModified())
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(if (isSelected) ZenithEmerald.copy(alpha = 0.14f) else CardSurface)
            .border(
                width = if (isSelected) 1.5.dp else borderW,
                color = if (isSelected) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(cardRadius)
            )
            .combinedClickable(
                onClick = { onOpenProject() },
                onLongClick = { onLongPressProject() }
            )
            .padding(10.dp)
            .testTag("project_card_${project.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) ZenithEmerald else CardSurfaceElevated)
                    .border(
                        width = 1.5.dp,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        shape = CircleShape
                    )
                    .testTag("checkbox_project_${project.id}"),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = ObsidianBackground,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
        }

        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 70.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurfaceElevated)
                .border(borderW, HairlineBorder, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (thumbVersion > 0L && thumbFile.exists()) {
                val request = androidx.compose.runtime.remember(project.id, thumbVersion) {
                    coil.request.ImageRequest.Builder(context)
                        .data(thumbFile)
                        .memoryCacheKey("thumb_${project.id}_$thumbVersion")
                        .diskCacheKey("thumb_${project.id}_$thumbVersion")
                        .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                        .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                        .crossfade(false)
                        .build()
                }
                coil.compose.AsyncImage(
                    model = request,
                    contentDescription = "Preview of ${project.title}",
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .testTag("project_thumb_${project.id}")
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = project.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(3.dp))
            Text(text = "${project.widthPx} x ${project.heightPx} px", style = MaterialTheme.typography.labelMedium, color = ZenithEmerald, fontWeight = FontWeight.Bold)
        }
        IconButton(
            onClick = onPlayTimeLapseProject,
            modifier = Modifier.size(34.dp).testTag("btn_play_timelapse_project_${project.id}")
        ) {
            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Play Time-Lapse", tint = ZenithEmerald, modifier = Modifier.size(18.dp))
        }
        IconButton(
            onClick = onExportProject,
            modifier = Modifier.size(34.dp).testTag("btn_export_saved_project_${project.id}")
        ) {
            Icon(imageVector = Icons.Default.Download, contentDescription = "Export Project", tint = AmberHandleGold, modifier = Modifier.size(16.dp))
        }
        IconButton(
            onClick = onOpenProject,
            modifier = Modifier.size(34.dp).testTag("btn_open_saved_project_${project.id}")
        ) {
            Icon(imageVector = Icons.Default.Edit, contentDescription = "Open Project", tint = TextSecondary, modifier = Modifier.size(16.dp))
        }
        IconButton(
            onClick = onDeleteProject,
            modifier = Modifier.size(34.dp).testTag("btn_delete_saved_project_${project.id}")
        ) {
            Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete Project", tint = CoralDanger, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
fun ElementsSection(
    elements: List<SavedElementEntity>,
    onInsertElement: (SavedElementEntity) -> Unit,
    onDeleteElement: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = "REUSABLE VECTOR & LAYER ELEMENTS", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
        if (elements.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "No saved elements yet. Save any configured layer from the studio to reuse it across projects.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            elements.forEach { elem ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onInsertElement(elem) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(elem.accentColorArgb.toInt()).copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(imageVector = Icons.Default.Extension, contentDescription = null, tint = Color(elem.accentColorArgb.toInt()), modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = elem.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(text = "Tap to launch in active canvas • ${elem.category}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                    IconButton(onClick = { onDeleteElement(elem.id) }, modifier = Modifier.size(34.dp)) {
                        Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete Element", tint = CoralDanger, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
