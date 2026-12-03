package com.zenith.studio.presentation.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FilePresent
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianGridLine
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.HomeTab
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState

@Composable
fun HomeScreen(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onPickPdfDocument: () -> Unit,
    onPickXmlDocument: () -> Unit,
    onPickGalleryAsset: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val verticalScroll = rememberScrollState()
    val tabScroll = rememberScrollState()
    val gridColor = ObsidianGridLine

    if (state.isWelcomeModalOpen) {
        WelcomeModal(
            youtubeUrl = OFFICIAL_YOUTUBE_TUTORIALS_URL,
            whatsappUrl = OFFICIAL_WHATSAPP_COMMUNITY_URL,
            freeAssetsUrl = OFFICIAL_FREE_ASSETS_URL,
            initialDontShowAgain = false,
            onDismiss = { onIntent(WorkspaceIntent.SetWelcomeModalOpen(false, false)) }
        )
    }

    if (state.isExportDialogOpen) {
        val defaultExportFmt = when (state.studioPrefs.defaultExportFormat) {
            com.zenith.studio.data.models.DefaultExportFormatOption.PNG -> com.zenith.studio.domain.rendering.ExportFormat.PNG
            com.zenith.studio.data.models.DefaultExportFormatOption.JPG -> com.zenith.studio.domain.rendering.ExportFormat.JPEG
            com.zenith.studio.data.models.DefaultExportFormatOption.WEBP -> com.zenith.studio.domain.rendering.ExportFormat.WEBP_LOSSLESS
            com.zenith.studio.data.models.DefaultExportFormatOption.SVG -> com.zenith.studio.domain.rendering.ExportFormat.SVG
        }
        val targetDoc = state.exportTargetDocumentOverride ?: state.document
        com.zenith.studio.presentation.workspace.components.ExportProjectDialog(
            document = targetDoc,
            defaultFormat = defaultExportFmt,
            defaultQuality = state.studioPrefs.exportQualityPct,
            defaultScaleMultiplier = state.studioPrefs.defaultExportScale.multiplier,
            defaultTransparentBg = state.studioPrefs.includeTransparentBgDefault,
            exportState = state.exportPipelineState,
            onExport = { fmt, scale, qual, trans, selectedArtboardIds, allowProxyFallback ->
                onIntent(
                    WorkspaceIntent.ExportCurrentStudio(
                        format = fmt,
                        scaleMultiplier = scale,
                        quality = qual,
                        transparentBg = trans,
                        allArtboards = selectedArtboardIds != null && selectedArtboardIds.size > 1,
                        selectedArtboardIds = selectedArtboardIds,
                        allowProxyFallback = allowProxyFallback
                    )
                )
            },
            onRelinkMissingAsset = if (state.exportTargetDocumentOverride == null) {
                { missing ->
                    if (missing.isShapeTexture) {
                        onIntent(WorkspaceIntent.RequestPickShapeTexture(missing.layerId))
                    } else {
                        onIntent(WorkspaceIntent.RequestReplaceLayerMedia(missing.layerId))
                    }
                    onIntent(WorkspaceIntent.SetExportDialogOpen(false))
                    onPickGalleryAsset()
                }
            } else null,
            onResetExportState = { onIntent(WorkspaceIntent.ResetExportState) },
            onCancelExport = { onIntent(WorkspaceIntent.CancelActiveExport) },
            onCopyMessage = { msg -> onIntent(WorkspaceIntent.ShowStatusMessage(msg)) },
            isLowRamMode = state.isLowRamMode,
            onDismiss = { onIntent(WorkspaceIntent.SetExportDialogOpen(false)) }
        )
    }

    if (state.activeTimeLapseProject != null && state.activeTimeLapseDocument != null) {
        TimeLapsePlayerModal(
            project = state.activeTimeLapseProject,
            hydratedDocument = state.activeTimeLapseDocument,
            initialTutorialMode = state.studioPrefs.defaultTimeLapseTutorialMode,
            onExportStatusMessage = { msg -> onIntent(WorkspaceIntent.ShowStatusMessage(msg)) },
            onDismiss = { onIntent(WorkspaceIntent.CloseTimeLapseModal) }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .drawBehind {
                val step = 36.dp.toPx()
                var x = 0f
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }
            .verticalScroll(verticalScroll)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.Top
    ) {
        val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
        val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(cardRadius))
                .background(CardSurface)
                .border(borderW, HairlineBorder, RoundedCornerShape(cardRadius))
        ) {
            Text(
                text = "Z E N I T H\nS T U D I O",
                style = MaterialTheme.typography.displayMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center)
            )
            IconButton(
                onClick = { onIntent(WorkspaceIntent.SelectHomeTab(HomeTab.SETTINGS)) },
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(36.dp).testTag("btn_header_settings")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Studio Settings",
                    tint = if (state.activeHomeTab == HomeTab.SETTINGS) ZenithEmerald else TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        val recoveryDraft = state.draftRecoveryState as? com.zenith.studio.data.repository.DraftRecoveryState.RecoveryAvailable
        if (recoveryDraft != null) {
            Spacer(modifier = Modifier.height(8.dp))
            val onAccent = if (com.example.ui.theme.StudioThemeManager.currentPalette.isLight) {
                androidx.compose.ui.graphics.Color.White
            } else {
                ObsidianBackground
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ZenithEmerald.copy(alpha = 0.14f))
                    .border(1.5.dp, ZenithEmerald.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("banner_crash_recovery"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unsaved Session Detected",
                        style = MaterialTheme.typography.labelMedium,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${recoveryDraft.title} • ${recoveryDraft.layerCount} layers",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ZenithEmerald)
                        .clickable { onIntent(WorkspaceIntent.RestoreCrashedDraft) }
                        .padding(horizontal = 14.dp)
                        .testTag("btn_restore_crashed_draft"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Restore",
                        style = MaterialTheme.typography.labelMedium,
                        color = onAccent,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { onIntent(WorkspaceIntent.DismissCrashedDraft) }
                        .padding(horizontal = 10.dp)
                        .testTag("btn_dismiss_crashed_draft"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        com.zenith.studio.presentation.workspace.components.StudioToastBanner(
            message = state.statusBannerMessage,
            onDismiss = { onIntent(WorkspaceIntent.ClearStatusMessage) },
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth().height(38.dp).horizontalScroll(tabScroll),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HomeTabPill(HomeTab.CREATE_CANVAS, state.activeHomeTab == HomeTab.CREATE_CANVAS, Icons.Default.AddCircleOutline, null) {
                onIntent(WorkspaceIntent.SelectHomeTab(HomeTab.CREATE_CANVAS))
            }
            HomeTabPill(HomeTab.PREVIOUS_PROJECTS, state.activeHomeTab == HomeTab.PREVIOUS_PROJECTS, Icons.Default.FolderOpen, state.savedProjects.size) {
                onIntent(WorkspaceIntent.SelectHomeTab(HomeTab.PREVIOUS_PROJECTS))
            }
            HomeTabPill(HomeTab.ELEMENTS, state.activeHomeTab == HomeTab.ELEMENTS, Icons.Default.Extension, state.savedElements.size) {
                onIntent(WorkspaceIntent.SelectHomeTab(HomeTab.ELEMENTS))
            }
            HomeTabPill(HomeTab.SETTINGS, state.activeHomeTab == HomeTab.SETTINGS, Icons.Default.Settings, null) {
                onIntent(WorkspaceIntent.SelectHomeTab(HomeTab.SETTINGS))
            }
            HomeTabPill(HomeTab.IMPORT_LAYOUT, state.activeHomeTab == HomeTab.IMPORT_LAYOUT, Icons.Default.FilePresent, null) {
                onIntent(WorkspaceIntent.SelectHomeTab(HomeTab.IMPORT_LAYOUT))
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        com.zenithstudio.home.HomeTabNavigationCoordinator(
            state = state,
            onIntent = onIntent,
            onPickPdfDocument = onPickPdfDocument,
            onPickXmlDocument = onPickXmlDocument,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun HomeTabPill(
    tab: HomeTab,
    selected: Boolean,
    icon: ImageVector,
    badgeCount: Int?,
    onClick: () -> Unit
) {
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val onAccentColor = if (com.example.ui.theme.StudioThemeManager.currentPalette.isLight) androidx.compose.ui.graphics.Color.White else ObsidianBackground
    val bg = if (selected) ZenithEmerald else CardSurface
    val contentColor = if (selected) onAccentColor else TextSecondary

    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(btnRadius))
            .background(bg)
            .border(borderW, if (selected) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp)
            .testTag("home_tab_${tab.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(text = tab.label, style = MaterialTheme.typography.titleMedium, color = contentColor, fontWeight = FontWeight.Bold)
        if (badgeCount != null) {
            Spacer(modifier = Modifier.width(5.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) onAccentColor else CardSurfaceElevated)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) ZenithEmerald else TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
