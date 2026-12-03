package com.zenith.studio.effects.headless

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.HardwareBufferRenderer
import android.graphics.RecordingCanvas
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.os.Build
import androidx.annotation.RequiresApi
import com.zenith.studio.effects.agsl.AgslRenderEffectFactory
import com.zenith.studio.effects.core.EffectRenderContext
import com.zenith.studio.effects.core.StudioEffect
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Android 14+ (API 34+) Headless Hardware Offscreen Export Pipeline (`<300 LOC`).
 *
 * Uses [HardwareBufferRenderer] to render a detached [RenderNode] tree containing AGSL
 * [android.graphics.RuntimeShader] and [android.graphics.RenderEffect] instances directly
 * into an allocated [HardwareBuffer], eliminating the lifecycle overhead of `ImageReader`.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
object HardwareBufferExportPipeline {

    private val renderExecutor = Executors.newSingleThreadExecutor()

    /**
     * Renders [recordCommands] (and optional [rootEffect]) into an offscreen [HardwareBuffer]
     * via [HardwareBufferRenderer] and returns a software-accessible [Bitmap].
     */
    fun renderDetachedNodeToBitmap(
        widthPx: Int,
        heightPx: Int,
        rootEffect: StudioEffect? = null,
        recordCommands: (RecordingCanvas) -> Unit
    ): Bitmap? {
        val safeW = widthPx.coerceIn(16, 4096)
        val safeH = heightPx.coerceIn(16, 4096)

        val usage = HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or
            HardwareBuffer.USAGE_CPU_READ_OFTEN

        return runCatching {
            HardwareBuffer.create(safeW, safeH, HardwareBuffer.RGBA_8888, 1, usage).use { hwBuffer ->
                val renderNode = RenderNode("ZenithHeadlessExportNode")
                renderNode.setPosition(0, 0, safeW, safeH)

                if (rootEffect != null && rootEffect.enabled) {
                    val context = EffectRenderContext(viewportWidthPx = safeW, viewportHeightPx = safeH)
                    renderNode.setRenderEffect(
                        AgslRenderEffectFactory.createPlatformRenderEffect(rootEffect, context)
                    )
                }

                val recordingCanvas = renderNode.beginRecording(safeW, safeH)
                try {
                    recordCommands(recordingCanvas)
                } finally {
                    renderNode.endRecording()
                }

                val renderer = HardwareBufferRenderer(hwBuffer)
                try {
                    renderer.setContentRoot(renderNode)
                    val latch = CountDownLatch(1)
                    renderer.obtainRenderRequest()
                        .setColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                        .draw(renderExecutor) {
                            latch.countDown()
                        }
                    latch.await(2500, TimeUnit.MILLISECONDS)

                    val wrapped = Bitmap.wrapHardwareBuffer(
                        hwBuffer,
                        ColorSpace.get(ColorSpace.Named.SRGB)
                    )
                    wrapped?.copy(Bitmap.Config.ARGB_8888, true)
                } finally {
                    renderer.close()
                }
            }
        }.getOrNull()
    }

    /**
     * Executes an already-recorded [RenderNode] (for example, one configured with a custom AGSL
     * [android.graphics.RuntimeShader] via [RenderNode.setRenderEffect]) into a GPU [HardwareBuffer]
     * and returns a software-readable ARGB_8888 [Bitmap].
     */
    fun renderExistingNodeToBitmap(
        renderNode: RenderNode,
        widthPx: Int,
        heightPx: Int
    ): Bitmap? {
        val safeW = widthPx.coerceIn(16, 4096)
        val safeH = heightPx.coerceIn(16, 4096)

        val usage = HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or
            HardwareBuffer.USAGE_CPU_READ_OFTEN

        return runCatching {
            HardwareBuffer.create(safeW, safeH, HardwareBuffer.RGBA_8888, 1, usage).use { hwBuffer ->
                val renderer = HardwareBufferRenderer(hwBuffer)
                try {
                    renderer.setContentRoot(renderNode)
                    val latch = CountDownLatch(1)
                    renderer.obtainRenderRequest()
                        .setColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                        .draw(renderExecutor) {
                            latch.countDown()
                        }
                    latch.await(2500, TimeUnit.MILLISECONDS)

                    val wrapped = Bitmap.wrapHardwareBuffer(
                        hwBuffer,
                        ColorSpace.get(ColorSpace.Named.SRGB)
                    )
                    wrapped?.copy(Bitmap.Config.ARGB_8888, true)
                } finally {
                    renderer.close()
                }
            }
        }.getOrNull()
    }
}
