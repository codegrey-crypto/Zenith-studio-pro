package com.zenith.studio.effects.core

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.runtime.Immutable

/**
 * Encapsulates viewport resolution, proxy scaling factor, coordinate bounds, and
 * execution telemetry for an individual effect pass.
 */
@Immutable
data class EffectRenderContext(
    val viewportWidthPx: Int,
    val viewportHeightPx: Int,
    val targetBounds: RectF = RectF(0f, 0f, viewportWidthPx.toFloat(), viewportHeightPx.toFloat()),
    val resolutionScale: Float = 1.0f,
    val isInteractiveScrubbing: Boolean = false,
    val isLowRamMode: Boolean = false,
    val timeSeconds: Float = 0f
) {
    val scaledWidthPx: Int
        get() = (viewportWidthPx * resolutionScale).toInt().coerceAtLeast(16)

    val scaledHeightPx: Int
        get() = (viewportHeightPx * resolutionScale).toInt().coerceAtLeast(16)

    val texelSizeX: Float
        get() = 1.0f / scaledWidthPx.toFloat()

    val texelSizeY: Float
        get() = 1.0f / scaledHeightPx.toFloat()
}

/**
 * Execution backend selected by [EffectPipelineDispatcher].
 */
enum class ExecutionPipeline {
    AGSL_HARDWARE_SHADER,
    SKIA_COLOR_MATRIX,
    GLES_HEADLESS_FBO,
    CPU_SIMD_TOOLKIT
}

/**
 * Result of executing a [StudioEffect] through [EffectPipelineDispatcher].
 */
data class RenderResult(
    val pipelineUsed: ExecutionPipeline,
    val outputBitmap: Bitmap? = null,
    val renderedDirectlyToCanvas: Boolean = false,
    val executionDurationNs: Long = 0L,
    val passCount: Int = 1
) {
    val executionTimeMs: Float
        get() = executionDurationNs / 1_000_000f
}
