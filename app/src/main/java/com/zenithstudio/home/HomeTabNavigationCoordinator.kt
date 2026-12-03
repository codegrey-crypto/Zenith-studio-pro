package com.zenithstudio.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorder
import com.zenith.studio.data.repository.SavedProjectEntity
import com.zenith.studio.presentation.home.CanvasPresetPicker
import com.zenith.studio.presentation.home.ElementsSection
import com.zenith.studio.presentation.home.HomeSettingsSection
import com.zenith.studio.presentation.home.ImportLayoutSection
import com.zenith.studio.presentation.home.PreviousProjectsSection
import com.zenith.studio.presentation.home.UnitPlaneConfig
import com.zenith.studio.presentation.workspace.HomeTab
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Instant, zero-lag tab navigation coordinator using a direct `when (state.activeHomeTab)` switch
 * and cached metadata from [ProjectsCacheStore] so inactive tabs (`Settings`, `Previous Projects`, etc.)
 * are never pre-composed in the background.
 */
@Composable
fun HomeTabNavigationCoordinator(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit,
    onPickPdfDocument: () -> Unit,
    onPickXmlDocument: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Warm metadata index asynchronously on IO thread without blocking tab switch frames
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            ProjectsCacheStore.loadIndexFromDisk(context)
        }
    }

    val cachedSummaries by ProjectsCacheStore.cachedSummaries.collectAsState()
    val displayProjects = remember(state.savedProjects, cachedSummaries) {
        if (state.savedProjects.isNotEmpty()) {
            state.savedProjects
        } else {
            cachedSummaries.map { summary ->
                SavedProjectEntity(
                    id = summary.id,
                    title = summary.title,
                    widthPx = summary.widthPx,
                    heightPx = summary.heightPx,
                    dpi = summary.dpi,
                    colorProfile = summary.colorProfile,
                    layersJson = "[]",
                    updatedAt = summary.updatedAt
                )
            }
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        when (state.activeHomeTab) {
            HomeTab.CREATE_CANVAS -> CreateCanvasTabPage(state = state, onIntent = onIntent)
            HomeTab.PREVIOUS_PROJECTS -> PreviousProjectsSection(
                projects = displayProjects,
                onOpenProject = { onIntent(WorkspaceIntent.OpenSavedProject(it)) },
                onExportProject = { onIntent(WorkspaceIntent.OpenExportDialogForSavedProject(it)) },
                onDeleteProject = { onIntent(WorkspaceIntent.DeleteSavedProject(it)) },
                onImportProjectFile = onPickXmlDocument,
                onPlayTimeLapseProject = { onIntent(WorkspaceIntent.OpenTimeLapseForSavedProject(it)) }
            )
            HomeTab.ELEMENTS -> ElementsSection(
                elements = state.savedElements,
                onInsertElement = { onIntent(WorkspaceIntent.InsertSavedElement(it)) },
                onDeleteElement = { onIntent(WorkspaceIntent.DeleteSavedElement(it)) }
            )
            HomeTab.SETTINGS -> HomeSettingsSection(state = state, onIntent = onIntent)
            HomeTab.IMPORT_LAYOUT -> ImportLayoutSection(
                onBrowseAlightXml = onPickXmlDocument,
                onBrowsePdfPages = onPickPdfDocument,
                onLaunchWebHub = { onIntent(WorkspaceIntent.SetWebHubDialogOpen(true)) },
                onIntent = onIntent
            )
        }
    }
}

@Composable
private fun CreateCanvasTabPage(
    state: WorkspaceUiState,
    onIntent: (WorkspaceIntent) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
                .padding(12.dp)
        ) {
            CanvasPresetPicker(
                selectedPresetId = state.dashboardConfig.selectedPresetId,
                onSelectPreset = { onIntent(WorkspaceIntent.SelectCanvasPreset(it)) }
            )
        }
        UnitPlaneConfig(
            config = state.dashboardConfig,
            onSelectUnit = { onIntent(WorkspaceIntent.SelectMeasurementUnit(it)) },
            onDimensionsChanged = { w, h -> onIntent(WorkspaceIntent.UpdateCustomDimensions(w, h)) },
            onToggleAspectRatioLock = { onIntent(WorkspaceIntent.ToggleDashboardAspectRatioLock) },
            onSelectDpi = { preset, customDpi -> onIntent(WorkspaceIntent.SelectDpiPreset(preset, customDpi)) },
            onSelectColorProfile = { onIntent(WorkspaceIntent.SelectColorProfile(it)) },
            onInitializeCanvas = { onIntent(WorkspaceIntent.InitializeCreativeCanvas) }
        )
    }
}
