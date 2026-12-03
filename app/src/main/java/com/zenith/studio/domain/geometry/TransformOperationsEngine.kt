package com.zenith.studio.domain.geometry

import com.zenith.studio.data.models.TransformState

/**
 * Input view modes for the Move sub-tab of the Transform inspector.
 */
enum class MoveInputView(val label: String) {
    SPLIT("Split"),
    PAD("Pad"),
    NUDGE("Nudge")
}

/**
 * Deterministic tagged union for the active Transform inspector sub-mode.
 */
sealed interface TransformSubMode {
    data class Move(
        val inputView: MoveInputView = MoveInputView.SPLIT,
        val nudgeStepPx: Float = 1f,
        val customStepDraft: String = "10"
    ) : TransformSubMode

    data object Rotate : TransformSubMode
    data object Scale : TransformSubMode
    data object Skew : TransformSubMode
}

/**
 * Pure domain math for Transform panel actions (Stretch to Canvas W/H/Full,
 * Precision Pixel Nudge, and Custom Nudge Step validation).
 */
object TransformOperationsEngine {

    const val MIN_NUDGE_STEP_PX = 0.5f
    const val MAX_NUDGE_STEP_PX = 500f

    val PRESET_NUDGE_STEPS_PX: List<Float> = listOf(1f, 2f, 5f, 10f)

    /**
     * Stretches the layer horizontally edge-to-edge across the artboard (`posX = 0f`,
     * `width = artboardWidthPx`), strictly preserving `posY`, `height`, and `rotation`.
     */
    fun stretchWidthToCanvas(
        transform: TransformState,
        artboardWidthPx: Float
    ): TransformState {
        val safeW = artboardWidthPx.coerceAtLeast(1f)
        return transform.copy(
            posX = 0f,
            width = safeW,
            scaleX = 1f
        )
    }

    /**
     * Stretches the layer vertically edge-to-edge across the artboard (`posY = 0f`,
     * `height = artboardHeightPx`), strictly preserving `posX`, `width`, and `rotation`.
     */
    fun stretchHeightToCanvas(
        transform: TransformState,
        artboardHeightPx: Float
    ): TransformState {
        val safeH = artboardHeightPx.coerceAtLeast(1f)
        return transform.copy(
            posY = 0f,
            height = safeH,
            scaleY = 1f
        )
    }

    /**
     * Stretches the layer to cover the entire artboard (`0, 0, artboardW, artboardH`).
     */
    fun stretchFullToCanvas(
        transform: TransformState,
        artboardWidthPx: Float,
        artboardHeightPx: Float
    ): TransformState {
        val safeW = artboardWidthPx.coerceAtLeast(1f)
        val safeH = artboardHeightPx.coerceAtLeast(1f)
        return transform.copy(
            posX = 0f,
            posY = 0f,
            width = safeW,
            height = safeH,
            scaleX = 1f,
            scaleY = 1f
        )
    }

    /**
     * Applies an exact pixel nudge `(dx, dy)` to the transform position.
     */
    fun nudgeTransform(
        transform: TransformState,
        dx: Float,
        dy: Float
    ): TransformState {
        return transform.copy(
            posX = transform.posX + dx,
            posY = transform.posY + dy
        )
    }

    /**
     * Parses a user-entered custom nudge step string, clamping to `[MIN_NUDGE_STEP_PX, MAX_NUDGE_STEP_PX]`.
     * Falls back to [fallback] if blank or unparseable.
     */
    fun parseCustomNudgeStep(raw: String, fallback: Float = 1f): Float {
        val cleaned = raw.trim().replace("px", "", ignoreCase = true).trim()
        val parsed = cleaned.toFloatOrNull()
        return if (parsed != null && parsed.isFinite() && parsed > 0f) {
            parsed.coerceIn(MIN_NUDGE_STEP_PX, MAX_NUDGE_STEP_PX)
        } else {
            fallback.coerceIn(MIN_NUDGE_STEP_PX, MAX_NUDGE_STEP_PX)
        }
    }

    /**
     * Formats a nudge step cleanly (`1px`, `2.5px`, `10px`).
     */
    fun formatNudgeStep(stepPx: Float): String {
        val rounded = kotlin.math.round(stepPx)
        return if (kotlin.math.abs(stepPx - rounded) < 0.01f) {
            "${rounded.toInt()}px"
        } else {
            "${String.format(java.util.Locale.US, "%.1f", stepPx)}px"
        }
    }
}
