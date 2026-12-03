package com.zenith.studio.domain.rendering

import androidx.compose.runtime.Immutable

/**
 * Identifies an image or shape-texture layer whose original full-resolution source file
 * could not be resolved on disk/storage during export hydration.
 */
@Immutable
data class MissingExportAsset(
    val layerId: String,
    val layerName: String,
    val expectedUri: String,
    val isShapeTexture: Boolean = false
)

/**
 * Explicit asset resolution state for image/merged/raster layers during merge & export hydration.
 */
@Immutable
sealed interface AssetResolutionState {
    data class FullResAvailable(
        val resolvedUri: String,
        val widthPx: Int,
        val heightPx: Int,
        val isSelfContainedMerged: Boolean = false
    ) : AssetResolutionState

    data class ProxyFallback(
        val proxyUri: String,
        val widthPx: Int,
        val heightPx: Int
    ) : AssetResolutionState

    data class Missing(
        val expectedUri: String
    ) : AssetResolutionState
}

/**
 * Deterministic sealed state machine governing the artboard export pipeline.
 * Replaces ad-hoc boolean flags (`isExporting`, `hasError`, `isLoadingAssets`) and guarantees:
 * 1. Full-resolution asset hydration completes before any canvas drawing begins.
 * 2. Missing original assets surface an explicit [Failure] state with [MissingExportAsset] details
 *    instead of silently degrading to a low-resolution viewport proxy.
 * 3. Duplicate export triggers are blocked whenever [isActive] is `true`.
 */
@Immutable
sealed interface ExportPipelineState {
    data object Idle : ExportPipelineState

    data class HydratingAssets(
        val loadedCount: Int,
        val totalCount: Int
    ) : ExportPipelineState

    data class Rendering(
        val progress: Float,
        val artboardIndex: Int = 1,
        val totalArtboards: Int = 1
    ) : ExportPipelineState

    data object Encoding : ExportPipelineState

    data class Success(
        val outputUri: String,
        val message: String
    ) : ExportPipelineState

    data class Failure(
        val error: String,
        val missingAssets: List<MissingExportAsset> = emptyList()
    ) : ExportPipelineState

    data class Cancelled(
        val message: String = "Export cancelled"
    ) : ExportPipelineState

    val isActive: Boolean
        get() = this is HydratingAssets || this is Rendering || this is Encoding
}
