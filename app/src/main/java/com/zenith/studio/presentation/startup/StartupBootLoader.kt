package com.zenith.studio.presentation.startup

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.ElectricCyan
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.BrushCatalog
import com.zenith.studio.data.models.BrushPreset
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.FxCatalog
import com.zenith.studio.data.models.FxCatalogItem
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.GridType
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.PerspectiveState
import com.zenith.studio.data.repository.StudioDatabase
import com.zenith.studio.domain.geometry.PerspectiveMath
import com.zenith.studio.domain.rendering.ExportManager
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.presentation.workspace.canvas.CanvasGridAndRulerRenderer.drawConfiguredGrid
import com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.drawStackedDropShadows
import com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.drawStackedInnerShadowsAndBorders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlin.math.sin

private const val BOOT_FAILSAFE_TIMEOUT_MS = 4000L
private const val BATCH_SIZE_PER_FRAME = 6

/**
 * Yields 1 animation frame (`await new Promise(requestAnimationFrame)` equivalent) so the UI thread
 * and progress bar animate smoothly at 60 FPS between every pre-warming stage and sub-batch.
 */
private suspend fun yieldAnimationFrame() {
    try {
        withFrameNanos { }
    } catch (_: Throwable) {
        delay(16L)
    }
}

/**
 * Stage 2 (25% -> 55%): GPU Canvas & Shader Pre-Warming
 * Uses a tiny hidden `16x16` offscreen canvas in memory to execute a silent, non-blocking dummy draw
 * pass for the 4-System Grid, 4-Point Perspective transform matrix, and Drop/Inner Shadow blur pipelines.
 */
private suspend fun prewarmGpuShadersOffscreen(onProgressUpdate: (Float) -> Unit) {
    try {
        val dummyBitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            val composeCanvas = ComposeCanvas(dummyBitmap.asImageBitmap())
            val drawScope = CanvasDrawScope()
            val bounds = Rect(2f, 2f, 14f, 14f)
            val dummyPath = Path().apply { addRect(bounds) }

            // Sub-pass 2A: 4-System Grid Shaders (Square, Isometric 30°, Golden Ratio Phi, Polar Radial)
            for ((idx, gridType) in GridType.entries.withIndex()) {
                try {
                    val cfg = CanvasConfig(
                        widthPx = 16,
                        heightPx = 16,
                        gridEnabled = true,
                        activeGridType = gridType,
                        gridColumns = 4,
                        gridRows = 4
                    )
                    drawScope.draw(
                        density = Density(1f, 1f),
                        layoutDirection = LayoutDirection.Ltr,
                        canvas = composeCanvas,
                        size = Size(16f, 16f)
                    ) {
                        drawConfiguredGrid(
                            abW = 16f,
                            abH = 16f,
                            config = cfg,
                            isInteracting = false,
                            isLowRamMode = false
                        )
                    }
                } catch (_: Throwable) {
                }
                onProgressUpdate(0.28f + (idx + 1) * 0.03f)
                yieldAnimationFrame()
            }

            // Sub-pass 2B: 4-Point Perspective Homography & Path Warp Pipeline
            try {
                val pState = PerspectiveState(
                    enabled = true,
                    topLeftOffset = com.zenith.studio.data.models.Vec2(0.08f, 0.05f),
                    topRightOffset = com.zenith.studio.data.models.Vec2(-0.08f, 0.04f),
                    bottomRightOffset = com.zenith.studio.data.models.Vec2(0.05f, -0.05f),
                    bottomLeftOffset = com.zenith.studio.data.models.Vec2(-0.04f, 0.05f)
                )
                PerspectiveMath.buildHomographyMatrix(bounds, pState)
                PerspectiveMath.applyPerspectiveToPath(dummyPath, bounds, pState)
            } catch (_: Throwable) {
            }
            onProgressUpdate(0.46f)
            yieldAnimationFrame()

            // Sub-pass 2C: Drop Shadow, Inner Shadow, Border & 0.25x Bilinear Shadow Proxy Pipelines
            try {
                val dummyLayer = LayerModel(
                    id = "prewarm_layer",
                    name = "Prewarm",
                    kind = LayerKind.SHAPE,
                    borderShadows = listOf(
                        BorderShadowItem(
                            id = "prewarm_bs",
                            enabled = true,
                            strokeEnabled = true,
                            strokeWidth = 2f,
                            dropShadowEnabled = true,
                            shadowRadius = 8f,
                            shadowDistancePx = 4f,
                            innerShadowEnabled = true,
                            innerRadius = 6f,
                            innerDistancePx = 3f
                        )
                    )
                )
                drawScope.draw(
                    density = Density(1f, 1f),
                    layoutDirection = LayoutDirection.Ltr,
                    canvas = composeCanvas,
                    size = Size(16f, 16f)
                ) {
                    drawStackedDropShadows(
                        layer = dummyLayer,
                        bounds = bounds,
                        warpedShapePath = dummyPath,
                        isInteracting = false,
                        isLowRamMode = false
                    )
                    drawStackedInnerShadowsAndBorders(
                        layer = dummyLayer,
                        bounds = bounds,
                        warpedShapePath = dummyPath,
                        isInteracting = false,
                        isLowRamMode = false
                    )
                    LayerBitmapCacheManager.drawDownscaledBilinearShadowProxy(
                        drawScope = this,
                        bounds = bounds,
                        warpedShapePath = dummyPath,
                        shadowColorArgb = 0xFF000000L,
                        shadowAlpha = 0.5f,
                        dx = 2f,
                        dy = 2f,
                        blurRadiusPx = 6f,
                        spreadPx = 1f,
                        zoom = 1f
                    )
                }
            } catch (_: Throwable) {
            }
            onProgressUpdate(0.55f)
            yieldAnimationFrame()
        } finally {
            if (!dummyBitmap.isRecycled) {
                dummyBitmap.recycle()
            }
        }
    } catch (t: Throwable) {
        Log.w("StartupBootLoader", "Shader pre-warming skipped with fallback: ${t.message}")
        onProgressUpdate(0.55f)
    }
}

/**
 * Instant-Boot Host (`StartupBootLoaderHost`):
 * Mounts the core workspace immediately on Frame 1 with zero splash delay, while deferring
 * non-critical SQLite metadata hydration and orphaned export blob cleanup to `Dispatchers.IO`.
 * Heavy brush previews, FX thumbnails, and shader passes are generated lazily on-demand only
 * when their respective panels are opened.
 */
@Composable
fun StartupBootLoaderHost(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        if (!StudioPrewarmCache.isBootPrewarmCompleted) {
            withContext(Dispatchers.IO) {
                val (projCount, elemCount) = runCatching {
                    val db = StudioDatabase.getInstance(context.applicationContext)
                    db.ensureHydratedAsync()
                    val pCount = db.getProjectCount()
                    val eCount = db.getElementCount()
                    ExportManager.cleanupOrphanedExportBlobsAsync(context.applicationContext)
                    pCount to eCount
                }.getOrDefault(0 to 0)
                StudioPrewarmCache.indexedProjectCount = projCount
                StudioPrewarmCache.indexedElementCount = elemCount
                StudioPrewarmCache.isBootPrewarmCompleted = true
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(com.example.ui.theme.ObsidianBackground)) {
        content()
    }
}
