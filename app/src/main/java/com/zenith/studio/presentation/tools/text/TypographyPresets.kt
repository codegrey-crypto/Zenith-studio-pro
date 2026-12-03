package com.zenith.studio.presentation.tools.text

import androidx.compose.runtime.Composable
import com.zenith.studio.data.models.FontAssetItem
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.presentation.workspace.WorkspaceIntent

@Composable
fun RichTextEditorModal(
    layer: LayerModel,
    importedFonts: List<FontAssetItem> = emptyList(),
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    RichTextSpanEditorModal(
        layer = layer,
        importedFonts = importedFonts,
        onIntent = onIntent,
        onDismiss = onDismiss
    )
}
