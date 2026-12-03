package com.zenith.studio.effects.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import com.zenith.studio.effects.agsl.AgslShaderCompiler
import com.zenith.studio.effects.gles.GlesFboPingPong
import com.zenith.studio.effects.memory.TexturePool

/**
 * Dynamic Dual-Pipeline Runtime Dispatcher (`<250 LOC`).
 *
 * Routes each [StudioEffect] to the optimal on-device execution engine while preventing
 * software-rendering crashes (`IllegalArgumentException: Software rendering doesn't support RuntimeShader`):
 * 1. **Primary Interactive Path (Android 13+ / API 33+ with Hardware Canvas)**:
 *    Executes native AGSL [android.graphics.RuntimeShader] via [AgslShaderCompiler].
 * 2. **Global Point-Wise Color Fast Path**:
 *    Uses Skia's hardware-accelerated 4x5 [android.graphics.ColorMatrixColorFilter] for basic
 *    point-tonal operations when no spatial neighborhood is needed.
 * 3. **Algorithmic CV Path**:
 *    Routes large-kernel statistical median, despeckle, and dust/scratches operations to
 *    [CpuAlgorithmicFallback].
 * 4. **Fallback & Legacy Path (API 21–32 or Software Canvas)**:
 *    Renders offscreen via standalone headless OpenGL ES 2.0/3.0 FBO ping-pong textures
 *    ([GlesFboPingPong]), catching any accidental CPU canvas invocations gracefully.
 */
object EffectPipelineDispatcher {

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /**
     * Primary entry point matching the architectural specification:
     * Dynamically dispatches between AGSL Hardware UI Path and Headless OpenGL ES FBO Fallback Path.
     */
    fun applyEffect(
        canvas: Canvas,
        effect: StudioEffect,
        sourceBitmap: Bitmap,
        context: EffectRenderContext = EffectRenderContext(
            viewportWidthPx = sourceBitmap.width,
            viewportHeightPx = sourceBitmap.height,
            targetBounds = RectF(0f, 0f, sourceBitmap.width.toFloat(), sourceBitmap.height.toFloat())
        )
    ): RenderResult {
        if (!effect.enabled) {
            canvas.drawBitmap(sourceBitmap, null, context.targetBounds, bitmapPaint)
            return RenderResult(
                pipelineUsed = ExecutionPipeline.SKIA_COLOR_MATRIX,
                outputBitmap = sourceBitmap,
                renderedDirectlyToCanvas = true
            )
        }

        // Algorithmic CV operations (Median, Despeckle, Dust & Scratches) execute on CPU statistical engine
        if (effect.type.category == EffectCategory.ALGORITHMIC_CV) {
            val startNs = System.nanoTime()
            val outBmp = CpuAlgorithmicFallback.executeCpuEffect(effect, sourceBitmap)
            canvas.drawBitmap(outBmp, null, context.targetBounds, bitmapPaint)
            return RenderResult(
                pipelineUsed = ExecutionPipeline.CPU_SIMD_TOOLKIT,
                outputBitmap = outBmp,
                renderedDirectlyToCanvas = true,
                executionDurationNs = System.nanoTime() - startNs
            )
        }

        // Primary Interactive Path: Android 13+ (API 33+) with Hardware-Accelerated Canvas
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated) {
            val agslResult = runCatching {
                AgslShaderCompiler.applyToCanvas(canvas, effect, sourceBitmap, context)
            }.getOrNull()
            if (agslResult != null) {
                return agslResult
            }
        }

        // Fallback & Legacy Path: Headless OpenGL ES FBO Ping-Pong Pipeline (or CPU fallback)
        val fallbackResult = GlesFboPingPong.renderOffscreen(effect, sourceBitmap, context)
        val outBmp = fallbackResult.outputBitmap
        if (outBmp != null && !outBmp.isRecycled) {
            canvas.drawBitmap(outBmp, null, context.targetBounds, bitmapPaint)
        }
        return fallbackResult
    }

    /**
     * Executes a sequential chain of [StudioEffect] passes using pre-allocated Ping-Pong buffers
     * from [TexturePool] with zero intermediate Bitmap allocations.
     */
    fun applyEffectChainOffscreen(
        effects: List<StudioEffect>,
        sourceBitmap: Bitmap,
        context: EffectRenderContext = EffectRenderContext(
            viewportWidthPx = sourceBitmap.width,
            viewportHeightPx = sourceBitmap.height
        )
    ): Bitmap {
        val activeEffects = effects.filter { it.enabled }
        if (activeEffects.isEmpty()) return sourceBitmap

        val w = sourceBitmap.width.coerceAtLeast(16)
        val h = sourceBitmap.height.coerceAtLeast(16)
        val (ping, pong) = TexturePool.acquirePingPongPair(w, h, Bitmap.Config.ARGB_8888)

        var currentInput = sourceBitmap
        var writeToPing = true

        for (effect in activeEffects) {
            val targetBuffer = if (writeToPing) ping else pong
            targetBuffer.eraseColor(android.graphics.Color.TRANSPARENT)
            val targetCanvas = Canvas(targetBuffer)
            val passContext = context.copy(
                viewportWidthPx = w,
                viewportHeightPx = h,
                targetBounds = RectF(0f, 0f, w.toFloat(), h.toFloat())
            )
            val result = applyEffect(targetCanvas, effect, currentInput, passContext)
            if (result.outputBitmap != null && result.outputBitmap !== targetBuffer && !result.renderedDirectlyToCanvas) {
                targetCanvas.drawBitmap(result.outputBitmap, 0f, 0f, bitmapPaint)
                TexturePool.releaseBitmap(result.outputBitmap)
            }
            currentInput = targetBuffer
            writeToPing = !writeToPing
        }

        val finalOutput = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(finalOutput).drawBitmap(currentInput, 0f, 0f, null)
        return finalOutput
    }
}
