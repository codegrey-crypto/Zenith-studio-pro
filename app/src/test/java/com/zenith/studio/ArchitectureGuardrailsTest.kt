package com.zenith.studio

import android.graphics.Bitmap
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.domain.rendering.ExportManager
import com.zenith.studio.domain.rendering.ExportPipelineState
import com.zenith.studio.domain.rendering.LayerBitmapCacheManager
import com.zenith.studio.effects.memory.TexturePool
import com.zenith.studio.presentation.workspace.CanvasInteractionState
import com.zenith.studio.presentation.workspace.StudioPipelineState
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Deterministic Architecture, Performance, and Memory-Safety Guardrails.
 *
 * Enforces structural boundaries, zero-timer UI discipline, themed switch usage,
 * zero-leak bitmap cache disposal, and state-machine invariants on every unit test run.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ArchitectureGuardrailsTest {

    private fun resolveMainSrcDir(): File {
        val candidates = listOf(
            File("src/main/java/com/zenith/studio"),
            File("app/src/main/java/com/zenith/studio")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate main source directory from ${File(".").absolutePath}")
    }

    private fun resolveMainAssetsDir(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate main assets directory from ${File(".").absolutePath}")
    }

    @Test
    fun pureEnginePackagesNeverImportPresentationUi() {
        val srcRoot = resolveMainSrcDir()
        val purePackages = listOf(
            File(srcRoot, "engine"),
            File(srcRoot, "domain/color"),
            File(srcRoot, "domain/geometry"),
            File(srcRoot, "domain/three3d"),
            File(srcRoot, "effects/agsl"),
            File(srcRoot, "effects/blending"),
            File(srcRoot, "effects/core"),
            File(srcRoot, "effects/gles"),
            File(srcRoot, "effects/gpu"),
            File(srcRoot, "effects/headless"),
            File(srcRoot, "effects/memory"),
            File(srcRoot, "effects/packs"),
            File(srcRoot, "effects/photoshop")
        )
        val violations = mutableListOf<String>()
        for (dir in purePackages) {
            if (!dir.isDirectory) continue
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("//") && !trimmed.startsWith("*") &&
                        (trimmed.contains("com.zenith.studio.presentation.") ||
                            trimmed.contains("com.example.ui."))
                    ) {
                        violations.add("${file.name}:${idx + 1}: $trimmed")
                    }
                }
            }
        }
        assertTrue(
            "Pure engine modules must not import presentation UI:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun presentationUiNeverMutatesRawGlContextsDirectly() {
        val presentationDir = File(resolveMainSrcDir(), "presentation")
        val glViolations = mutableListOf<String>()
        val bannedGlTokens = listOf("GLES20.", "GLES30.", "EGL14.")

        presentationDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            file.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                if (bannedGlTokens.any { trimmed.contains(it) }) {
                    glViolations.add("${file.name}:${idx + 1}: $trimmed")
                }
            }
        }
        assertTrue(
            "Presentation UI must not mutate raw OpenGL/EGL contexts directly:\n${glViolations.joinToString("\n")}",
            glViolations.isEmpty()
        )
    }

    @Test
    fun engineModulesAndWebGlRuntimeBanIdleLoopsAndTimeoutBandAids() {
        val engineDir = File(resolveMainSrcDir(), "engine")
        val engineViolations = mutableListOf<String>()
        val bannedEngineTokens = listOf("while (true)", "Thread.sleep(", "java.util.Timer(")

        engineDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            file.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                if (bannedEngineTokens.any { trimmed.contains(it) }) {
                    engineViolations.add("${file.name}:${idx + 1}: $trimmed")
                }
            }
        }
        assertTrue(
            "Engine modules must not contain blocking loops or timers:\n${engineViolations.joinToString("\n")}",
            engineViolations.isEmpty()
        )

        val webGlHtml = File(resolveMainAssetsDir(), "zenith_three_runtime.html")
        assertTrue("zenith_three_runtime.html must exist", webGlHtml.isFile)
        val htmlText = webGlHtml.readText()
        assertFalse("WebGL runtime must not use setTimeout band-aids", htmlText.contains("setTimeout("))
        assertFalse("WebGL runtime must not use setInterval loops", htmlText.contains("setInterval("))
        assertFalse("WebGL runtime must not use unbounded while(true) loops", htmlText.contains("while (true)"))
        assertTrue("WebGL runtime must expose TIER_BUDGET_CONFIG", htmlText.contains("TIER_BUDGET_CONFIG"))
        assertTrue("WebGL runtime must implement detectDeviceTier", htmlText.contains("detectDeviceTier"))
        assertTrue("WebGL runtime must implement event-driven markDirty", htmlText.contains("markDirty"))
        assertTrue("WebGL runtime must handle webglcontextlost", htmlText.contains("webglcontextlost"))
        assertTrue("WebGL runtime must handle webglcontextrestored", htmlText.contains("webglcontextrestored"))
        assertTrue("WebGL runtime must separate EXPORTING state", htmlText.contains("EXPORTING"))
        assertTrue(
            "WebGL runtime must query unmasked GPU renderer via WEBGL_debug_renderer_info",
            htmlText.contains("WEBGL_debug_renderer_info")
        )
        assertTrue("WebGL runtime must expose LayerCacheState", htmlText.contains("LayerCacheState"))
        assertTrue("WebGL runtime must expose WebGlLayerCacheManager", htmlText.contains("WebGlLayerCacheManager"))
        assertTrue("WebGL runtime must use deterministic scheduleSettleRefine", htmlText.contains("scheduleSettleRefine"))
    }

    @Test
    fun presentationUiBansBlockingTimersAndRawUnstyledSwitches() {
        val presentationDir = File(resolveMainSrcDir(), "presentation")
        val timerViolations = mutableListOf<String>()
        val rawSwitchViolations = mutableListOf<String>()
        val rawSwitchRegex = Regex("""(^|[^a-zA-Z0-9_.])Switch\s*\(""")

        presentationDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            file.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                if (trimmed.contains("Thread.sleep(") || trimmed.contains("java.util.Timer(")) {
                    timerViolations.add("${file.name}:${idx + 1}: $trimmed")
                }
                if (file.name != "ThemedSwitch.kt" && rawSwitchRegex.containsMatchIn(trimmed)) {
                    rawSwitchViolations.add("${file.name}:${idx + 1}: $trimmed")
                }
            }
        }

        assertTrue(
            "Blocking timer calls are forbidden in presentation UI:\n${timerViolations.joinToString("\n")}",
            timerViolations.isEmpty()
        )
        assertTrue(
            "Raw M3 Switch(...) calls must use ThemedSwitch:\n${rawSwitchViolations.joinToString("\n")}",
            rawSwitchViolations.isEmpty()
        )
    }

    @Test
    fun interactiveCanvasUsesDrawOnlyGestureAndShaderReadsWithoutPollingLoops() {
        val canvasFile = File(resolveMainSrcDir(), "presentation/workspace/canvas/InteractiveCanvas.kt")
        val text = canvasFile.readText()
        assertFalse("InteractiveCanvas must not run an unbounded while(true) loop", text.contains("while (true)"))
        assertFalse(
            "InteractiveCanvas must not allocate config.copy(...) inside draw loop",
            text.contains("config = config.copy(")
        )
        assertTrue(
            "InteractiveCanvas must defer asyncShaderTickState.value reads into DrawScope",
            text.contains("asyncShaderTickState.value")
        )
        assertTrue(
            "InteractiveCanvas must read transientGesture.drawTick inside DrawScope",
            text.contains("transientGesture.drawTick")
        )
    }

    @Test
    fun zeroWorkaroundSlopCommentsInCoreCanvasAndEngineModules() {
        val srcRoot = resolveMainSrcDir()
        val auditedFiles = listOf(
            File(srcRoot, "presentation/workspace/canvas/InteractiveCanvas.kt"),
            File(srcRoot, "presentation/workspace/canvas/CanvasGridAndRulerRenderer.kt"),
            File(srcRoot, "engine/DeviceTierProfiler.kt"),
            File(srcRoot, "engine/RenderPipelineController.kt"),
            File(srcRoot, "engine/EngineTelemetryStore.kt"),
            File(srcRoot, "engine/LayerCacheManager.kt"),
            File(srcRoot, "engine/SettleRefineScheduler.kt"),
            File(srcRoot, "engine/ResourceDisposalRegistry.kt"),
            File(srcRoot, "engine/UndoDeltaHistoryStore.kt"),
            File(srcRoot, "engine/MemoryPressureCoordinator.kt"),
            File(srcRoot, "domain/color/ColorMath.kt"),
            File(srcRoot, "domain/color/PerceptualGradientEngine.kt"),
            File(srcRoot, "effects/photoshop/AdjustmentLayerEngine.kt"),
            File(srcRoot, "customfx/FxCacheInvalidator.kt")
        )
        val slopPattern = Regex("""//.*\b(hack|workaround|band-aid|fix lag|wait for render)\b""", RegexOption.IGNORE_CASE)
        val hits = mutableListOf<String>()
        for (file in auditedFiles) {
            if (!file.isFile) continue
            file.readLines().forEachIndexed { idx, line ->
                if (slopPattern.containsMatchIn(line)) {
                    hits.add("${file.name}:${idx + 1}: ${line.trim()}")
                }
            }
        }
        assertTrue("Remove workaround/slop comments:\n${hits.joinToString("\n")}", hits.isEmpty())
    }

    @Test
    fun twentyFiveLayerAddDeleteChurnLeaksZeroCachedBitmaps() {
        LayerBitmapCacheManager.clearAllCaches()
        TexturePool.trimMemory()

        repeat(25) { idx ->
            val layerId = "churn_layer_$idx"
            val bmp = TexturePool.acquireBitmap(128, 128, Bitmap.Config.ARGB_8888)
            assertFalse(bmp.isRecycled)
            TexturePool.releaseBitmap(bmp)
            LayerBitmapCacheManager.invalidateLayer(layerId)
        }

        val telemetry = TexturePool.getTelemetry()
        assertTrue("TexturePool should reuse pooled bitmaps (${TexturePool.pooledCount()} pooled)", TexturePool.pooledCount() <= 4)
        assertTrue("TexturePool should register cache hits during 25x reuse churn", telemetry.totalHits >= 20L)
        LayerBitmapCacheManager.clearAllCaches()
        TexturePool.trimMemory()
        assertEquals(0, TexturePool.pooledCount())
    }

    @Test
    fun discriminatedUnionStateMachinesAndProjectXmlRoundTripRemainIntact() {
        val idle = WorkspaceUiState()
        assertFalse(idle.isAnyInteractionActive)
        assertTrue(idle.pipelineState is StudioPipelineState.Idle)
        assertTrue(idle.exportPipelineState is ExportPipelineState.Idle)

        val dragging = idle.copy(interactionState = CanvasInteractionState.Dragging)
        assertTrue(dragging.isAnyInteractionActive)

        val running = idle.copy(exportPipelineState = ExportPipelineState.Rendering(progress = 0.5f))
        assertTrue(running.exportPipelineState.isActive)

        val exportErr = idle.copy(
            exportPipelineState = ExportPipelineState.Failure(error = "Disk full")
        )
        assertTrue(exportErr.exportPipelineState is ExportPipelineState.Failure)
        assertFalse(exportErr.exportPipelineState.isActive)

        val doc = StudioDocument(
            title = "Guardrail Poster",
            artboards = listOf(
                ArtboardModel(
                    id = "ab_guard",
                    widthPx = 1080,
                    heightPx = 1920,
                    layers = listOf(
                        LayerModel(
                            id = "l_rect",
                            name = "Card",
                            kind = LayerKind.SHAPE,
                            shapeKind = ShapeKind.SMART_RECTANGLE,
                            transform = TransformState(posX = 120f, posY = 240f, width = 640f, height = 420f),
                            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF2563EBL)
                        ),
                        LayerModel(
                            id = "l_title",
                            name = "Title",
                            kind = LayerKind.TEXT,
                            textContent = "ZENITH 60FPS",
                            transform = TransformState(posX = 180f, posY = 320f, width = 520f, height = 140f)
                        )
                    )
                )
            )
        )
        val decodedLayers = DocumentJsonCodec.decodeLayers(
            DocumentJsonCodec.encodeLayers(doc.activeArtboard.layers)
        )
        assertEquals(2, decodedLayers.size)
        assertEquals("ZENITH 60FPS", decodedLayers[1].textContent)

        val xml = ExportManager.buildAlightMotionXml(doc)
        assertTrue("Alight Motion XML must contain scene root", xml.contains("<scene"))
        assertTrue("Alight Motion XML must preserve text content", xml.contains("ZENITH 60FPS"))
    }
}
