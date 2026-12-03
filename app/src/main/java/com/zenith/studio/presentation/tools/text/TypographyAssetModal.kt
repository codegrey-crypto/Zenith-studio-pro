package com.zenith.studio.presentation.tools.text

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState

/**
 * Typography Asset System Modal (`TypographyAssetModal.kt`):
 *
 * Strictly exposes the 2 real font ingestion engines:
 * 1. `Web Font Browser` ([WebFontBrowserSheet]) — Browse DaFont, FontSpace, 1001 Fonts, Google Fonts, Fontesk & auto-extract `.zip/.ttf/.otf`.
 * 2. `Local Storage Scan` ([TypographyLocalScanTab]) — Scan device folders (`Download`, `Fonts`, `Documents`, `Telegram`, `WhatsApp`) or pick via SAF.
 */
@Composable
fun TypographyAssetModal(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
                .clip(RoundedCornerShape(22.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(22.dp))
                .padding(16.dp)
                .testTag("modal_typography_asset_system"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ZenithEmerald.copy(alpha = 0.18f))
                            .border(1.dp, ZenithEmerald, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "TT",
                            style = MaterialTheme.typography.labelMedium,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Typography Asset System",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tabs = listOf(
                    Triple(0, Icons.Default.Language, "Web Font Browser"),
                    Triple(1, Icons.Default.FolderOpen, "Local Storage Scan")
                )
                tabs.forEach { (idx, icon, title) ->
                    val isSelected = activeTab == idx
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) ZenithEmerald else CardSurface)
                            .border(1.dp, if (isSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable { activeTab = idx }
                            .padding(horizontal = 8.dp)
                            .testTag("tab_typo_asset_$idx"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = if (isSelected) ObsidianBackground else TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    0 -> WebFontBrowserSheet(
                        onIntent = onIntent,
                        onUploadLocalFont = { activeTab = 1 },
                        missingProjectFonts = state.missingProjectFonts,
                        initialSearchQuery = state.initialWebFontSearchQuery,
                        isLowRamMode = state.isLowRamMode
                    )
                    1 -> TypographyLocalScanTab(
                        selectedScanPaths = state.selectedScanPaths,
                        customScanPaths = state.customScanPaths,
                        onIntent = onIntent
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = TextPrimary),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Close", fontWeight = FontWeight.Bold)
                }
                if (activeTab == 1) {
                    Button(
                        onClick = {
                            onIntent(WorkspaceIntent.ScanSelectedFontFolders)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("btn_scan_and_import_fonts")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scan & Import", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}
