package com.zenith.studio.domain.rendering

import android.graphics.Bitmap

/**
 * Distinguishes live interactive viewport rendering from deterministic offscreen export rendering.
 */
enum class RenderMode {
    PREVIEW,
    EXPORT
}

/**
 * Single-source-of-truth rendering context threaded through both live preview and offscreen export.
 *
 * - [mode] selects whether image layers read viewport proxies ([RenderMode.PREVIEW]) or strictly
 *   hydrated full-resolution source bitmaps ([RenderMode.EXPORT]).
 * - [scale] is the uniform pixel-per-artboard-unit scale factor (e.g. `1f`, `2f`, `3f` during export)
 *   so blur radii, bevel depths, and sampling offsets normalize identically across multipliers.
 * - [hydratedBitmaps] maps layer IDs and canonical source URIs to decoded full-resolution bitmaps
 *   for the duration of an export pass.
 */
data class CanvasRenderContext(
    val mode: RenderMode = RenderMode.PREVIEW,
    val scale: Float = 1f,
    val hydratedBitmaps: Map<String, Bitmap> = emptyMap(),
    val allowProxyFallback: Boolean = true
) {
    val isExport: Boolean get() = mode == RenderMode.EXPORT

    fun resolveHydratedBitmap(
        layerId: String? = null,
        originalSourceUri: String? = null,
        imageUri: String? = null,
        isShapeTexture: Boolean = false
    ): Bitmap? {
        if (hydratedBitmaps.isEmpty()) return null
        if (!layerId.isNullOrBlank()) {
            val key = if (isShapeTexture) "tex:$layerId" else "layer:$layerId"
            hydratedBitmaps[key]?.takeIf { !it.isRecycled }?.let { return it }
            if (!isShapeTexture) {
                hydratedBitmaps[layerId]?.takeIf { !it.isRecycled }?.let { return it }
            }
        }
        if (!originalSourceUri.isNullOrBlank()) {
            hydratedBitmaps[originalSourceUri]?.takeIf { !it.isRecycled }?.let { return it }
        }
        if (!imageUri.isNullOrBlank()) {
            hydratedBitmaps[imageUri]?.takeIf { !it.isRecycled }?.let { return it }
        }
        return null
    }
}

/**
 * Thread-local holder for the active [CanvasRenderContext] so deep draw helpers
 * (primitive drawers, bevel/FX bakers, and layer style passes) share the exact same
 * artboard-space scaling and asset resolution context without duplicating rendering code.
 */
object CanvasRenderContextHolder {
    private val defaultPreviewContext = CanvasRenderContext(
        mode = RenderMode.PREVIEW,
        scale = 1f,
        hydratedBitmaps = emptyMap(),
        allowProxyFallback = true
    )

    @PublishedApi
    internal val threadLocal = ThreadLocal<CanvasRenderContext>()

    fun current(): CanvasRenderContext = threadLocal.get() ?: defaultPreviewContext

    inline fun <T> withContext(context: CanvasRenderContext, block: () -> T): T {
        val previous = threadLocal.get()
        threadLocal.set(context)
        return try {
            block()
        } finally {
            if (previous == null) {
                threadLocal.remove()
            } else {
                threadLocal.set(previous)
            }
        }
    }
}
