package com.zenithstudio.guidelines

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import com.zenith.studio.data.models.RulerType
import com.zenith.studio.data.models.StudioRuler

enum class GuidelineOrientation(val label: String) {
    HORIZONTAL("Horizontal"),
    VERTICAL("Vertical"),
    DIAGONAL("Diagonal")
}

/**
 * Immutable data class for Horizontal, Vertical, and Diagonal calibration guidelines (`<120 LOC`).
 * Seamless bidirectional mapping with [StudioRuler].
 */
@Immutable
data class GuidelineModel(
    val id: String,
    val label: String,
    val orientation: GuidelineOrientation,
    val positionPx: Float,
    val secondaryPositionPx: Float = 540f,
    val angleDegrees: Float = 0f,
    val isLocked: Boolean = false,
    val isSymmetryEnabled: Boolean = false,
    val colorArgb: Long = 0xFF00E5FF
) {
    fun toStudioRuler(): StudioRuler {
        val rType = when {
            angleDegrees != 0f && angleDegrees != 180f && angleDegrees != 90f && angleDegrees != 270f ->
                RulerType.DIAGONAL
            orientation == GuidelineOrientation.VERTICAL -> RulerType.VERTICAL
            orientation == GuidelineOrientation.DIAGONAL -> RulerType.DIAGONAL
            else -> RulerType.HORIZONTAL
        }
        return StudioRuler(
            id = id,
            type = rType,
            positionX = if (orientation == GuidelineOrientation.VERTICAL) positionPx else secondaryPositionPx,
            positionY = if (orientation == GuidelineOrientation.HORIZONTAL) positionPx else secondaryPositionPx,
            angleDegrees = angleDegrees,
            isLocked = isLocked,
            isSymmetryEnabled = isSymmetryEnabled,
            colorArgb = colorArgb
        )
    }

    companion object {
        fun fromStudioRuler(ruler: StudioRuler, index: Int): GuidelineModel {
            val orientation = when (ruler.type) {
                RulerType.VERTICAL -> GuidelineOrientation.VERTICAL
                RulerType.DIAGONAL -> GuidelineOrientation.DIAGONAL
                else -> GuidelineOrientation.HORIZONTAL
            }
            val pos = when (orientation) {
                GuidelineOrientation.VERTICAL -> ruler.positionX
                else -> ruler.positionY
            }
            val secPos = when (orientation) {
                GuidelineOrientation.VERTICAL -> ruler.positionY
                else -> ruler.positionX
            }
            val displayLabel = when (orientation) {
                GuidelineOrientation.HORIZONTAL ->
                    if (index == 0) "Top Guideline (Horizontal)" else "H-Guide ${index + 1} (Horizontal)"
                GuidelineOrientation.VERTICAL ->
                    "V-Guide ${index + 1} (Vertical)"
                GuidelineOrientation.DIAGONAL ->
                    "D-Guide ${index + 1} (${ruler.angleDegrees.toInt()}°)"
            }
            return GuidelineModel(
                id = ruler.id,
                label = displayLabel,
                orientation = orientation,
                positionPx = pos,
                secondaryPositionPx = secPos,
                angleDegrees = ruler.angleDegrees,
                isLocked = ruler.isLocked,
                isSymmetryEnabled = ruler.isSymmetryEnabled,
                colorArgb = ruler.colorArgb
            )
        }
    }
}

@Immutable
data class GuidelineSnapResult(
    val snappedPosition: Offset,
    val didSnapToGuideline: Boolean,
    val snappedGuideId: String? = null,
    val snapNotificationMessage: String? = null,
    val activeSnapGuides: List<com.zenith.studio.presentation.workspace.SnapGuideLine> = emptyList()
)
