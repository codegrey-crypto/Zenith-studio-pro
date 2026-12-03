package com.zenith.studio.presentation.tools.text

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.FontCatalog
import com.zenith.studio.data.models.ScanFolderOption
import com.zenith.studio.presentation.workspace.WorkspaceIntent

@Composable
fun TypographyLocalScanTab(
    selectedScanPaths: Set<String>,
    customScanPaths: List<String>,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isCustomPathDialogOpen by remember { mutableStateOf(false) }

    // 1. SAF Directory Tree Picker ("System Browser" button) — scans all .ttf/.otf/.zip inside selected folder
    val folderTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onIntent(WorkspaceIntent.ScanFontTreeUri(treeUri.toString()))
        }
    }

    // 2. Direct Multi-File Picker ("Pick Font Files (.ttf/.otf/.zip)")
    val multipleFontFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onIntent(WorkspaceIntent.ImportMultipleFontUris(uris.map { it.toString() }))
        }
    }

    val allFolders = remember(customScanPaths) {
        val customOptions = customScanPaths.mapIndexed { idx, path ->
            val shortName = path.substringAfterLast("/").ifBlank { "Custom Folder ${idx + 1}" }
            ScanFolderOption("custom_$idx", shortName, path)
        }
        FontCatalog.DEFAULT_SCAN_FOLDERS + customOptions
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Scan device folders for .ttf, .otf, and .zip font archives, or pick a folder/files directly using Android's system picker.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )

        // Direct File Picker Button (.ttf / .otf / .zip)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ZenithEmerald.copy(alpha = 0.16f))
                .border(1.dp, ZenithEmerald, RoundedCornerShape(10.dp))
                .clickable {
                    multipleFontFilesLauncher.launch(
                        arrayOf(
                            "font/ttf",
                            "font/otf",
                            "application/x-font-ttf",
                            "application/x-font-otf",
                            "application/zip",
                            "*/*"
                        )
                    )
                }
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("btn_pick_multiple_font_files"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.Description, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Pick Font Files (.ttf / .otf / .zip)",
                style = MaterialTheme.typography.labelMedium,
                color = ZenithEmerald,
                fontWeight = FontWeight.ExtraBold
            )
        }

        // Top Action Row: Folders to Scan label + System Browser (OpenDocumentTree) + + Custom Path
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Folders to Scan:",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            folderTreeLauncher.launch(null)
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("btn_system_font_browser"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "System Browser",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSurface)
                        .border(1.dp, ZenithEmerald, RoundedCornerShape(8.dp))
                        .clickable { isCustomPathDialogOpen = true }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("btn_open_custom_path_dialog"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Custom Path",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Quick-toggle directory chips (Download, Fonts, Documents, Telegram, WhatsApp, DCIM, Root)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "Download" to "/storage/emulated/0/Download",
                "Fonts" to "/storage/emulated/0/Fonts",
                "Documents" to "/storage/emulated/0/Documents",
                "Telegram" to "/storage/emulated/0/Telegram/Telegram Documents",
                "WhatsApp" to "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents",
                "DCIM" to "/storage/emulated/0/DCIM",
                "Root" to "/storage/emulated/0"
            ).forEach { (chipLabel, path) ->
                val isSelected = path in selectedScanPaths
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.2f) else CardSurface)
                        .border(1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { onIntent(WorkspaceIntent.ToggleScanPathSelection(path)) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "+ $chipLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Scrollable checklist of target folders
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            allFolders.forEach { folder ->
                val isChecked = folder.path in selectedScanPaths
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardSurface)
                        .border(
                            width = 1.dp,
                            color = if (isChecked) ZenithEmerald else HairlineBorder,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onIntent(WorkspaceIntent.ToggleScanPathSelection(folder.path)) }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("scan_folder_${folder.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = { onIntent(WorkspaceIntent.ToggleScanPathSelection(folder.path)) },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ZenithEmerald,
                            checkmarkColor = ObsidianBackground,
                            uncheckedColor = TextMuted
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = folder.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = folder.path,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }
        }
    }

    if (isCustomPathDialogOpen) {
        AddCustomFolderPathDialog(
            onAddFolder = { path ->
                onIntent(WorkspaceIntent.AddCustomScanPath(path))
                isCustomPathDialogOpen = false
            },
            onDismiss = { isCustomPathDialogOpen = false }
        )
    }
}

@Composable
fun AddCustomFolderPathDialog(
    onAddFolder: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var folderPathText by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Add Custom Folder Path",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Enter a relative path (like Download/MyFonts) or full storage path to scan for TTF/OTF/ZIP files:",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            OutlinedTextField(
                value = folderPathText,
                onValueChange = { folderPathText = it },
                placeholder = {
                    Text(
                        text = "e.g. Download/MyFonts or /storage/emulated/0/Fonts",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ZenithEmerald,
                    unfocusedBorderColor = HairlineBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = CardSurface,
                    unfocusedContainerColor = CardSurface
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_custom_folder_path")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = TextPrimary),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cancel", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        val cleaned = folderPathText.trim()
                        if (cleaned.isNotEmpty()) {
                            val normalized = if (cleaned.startsWith("/")) {
                                cleaned
                            } else {
                                "/storage/emulated/0/$cleaned"
                            }
                            onAddFolder(normalized)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("btn_confirm_add_custom_folder")
                ) {
                    Text("Add Folder", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
