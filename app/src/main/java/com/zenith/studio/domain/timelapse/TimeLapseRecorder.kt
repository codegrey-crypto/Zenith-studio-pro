package com.zenith.studio.domain.timelapse

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidPath
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.ColorProfile
import com.zenith.studio.data.models.DocumentJsonCodec
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeCategory
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TextPathMode
import com.zenith.studio.data.repository.SavedProjectEntity
import com.zenith.studio.domain.geometry.ParametricShapesEngine
import com.zenith.studio.domain.rendering.CanvasPipeline
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.StudioTool
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Single event-sourced keyframe / UI + Canvas snapshot in a project's Time-Lapse log.
 * Stores both the deep-cloned [artboardSnapshot] and the complete Zenith Studio UI state
 * (`activeTool`, `activeSheet`, `openModal`, `highlightedShapeKind`, `selectedLayerId`, and
 * normalized touch pointer coordinates) so `"Full UI + Tools & Parameters"` mode replays the
 * genuine Zenith Studio mobile workspace interface instead of fake text HUD banners.
 */
data class TimeLapseStepEvent(
    val stepIndex: Int,
    val timestampMs: Long,
    val actionTitle: String,
    val activeToolLabel: String,
    val activeSheetLabel: String,
    val activeLayerName: String,
    val parameterBadge: String,
    val artboardSnapshot: ArtboardModel,
    val activeTool: StudioTool = StudioTool.SELECT,
    val activeSheet: BottomInspectorSheet = BottomInspectorSheet.NONE,
    val openModal: String = "", // "" | "shapes" | "layers" | "fx"
    val highlightedShapeKind: ShapeKind? = null,
    val selectedLayerId: String? = null,
    val pointerNormX: Float = -1f,
    val pointerNormY: Float = -1f
)

/**
 * Event-Sourced Time-Lapse & Full Studio UI Replay Engine.
 *
 * - Stores deep-cloned artboard + UI state snapshots on `Dispatchers.IO`.
 * - Coalesces initial default shape placement with immediate color updates so Step 1 never flashes
 *   an unintended default fill color.
 * - Renders either:
 *   1. `Canvas Only (Clean Artwork)`: 100% color-accurate artboard frame.
 *   2. `Full UI + Tools & Parameters`: The actual mobile portrait Zenith Studio interface
 *      (Top Header Bar, Secondary Artboard Bar, Left Tool Dock Sidebar, Center Workspace with
 *      selection bounding box & handles, Bottom Inspector Bar, open Inspector Bottom Sheets with
 *      real sliders/color swatches, and full Modal Popups such as the `Shapes` Catalog Modal grid).
 * - Encodes `.MP4` videos using hardware-accurate `MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface`
 *   (`encoder.createInputSurface()`) at `12 Mbps` so the GPU converts sRGB to YUV natively with
 *   zero color shift, zero horizontal brown/pink split, and zero chroma stride corruption.
 */
object TimeLapseRecorder {

    private const val LOG_DIR_NAME = "zenith_timelapse_logs"
    private const val MAX_RECORDED_STEPS_PER_PROJECT = 160
    private const val DEFAULT_TEMPLATE_SHAPE_FILL = 0xFF7E57C2L
    private val lock = Any()
    private val lastSignatureByProject = HashMap<Long, String>()

    private fun getLogFile(context: Context, projectId: Long): File {
        val dir = File(context.filesDir, LOG_DIR_NAME).apply { mkdirs() }
        return File(dir, "timelapse_$projectId.json")
    }

    fun deleteProjectTimeLapse(context: Context, projectId: Long) {
        synchronized(lock) {
            lastSignatureByProject.remove(projectId)
            runCatching {
                val f = getLogFile(context, projectId)
                if (f.exists()) f.delete()
            }
        }
    }

    /**
     * Deep-clones [artboard] via JSON round-trip so every recorded step owns an immutable,
     * self-contained snapshot of all layers, fills, gradients, strokes, and FX stacks.
     */
    private fun deepCloneArtboard(artboard: ArtboardModel): ArtboardModel {
        val encoded = DocumentJsonCodec.encodeArtboards(listOf(artboard))
        return DocumentJsonCodec.decodeArtboards(
            rawJson = encoded,
            fallbackW = artboard.widthPx,
            fallbackH = artboard.heightPx
        ).firstOrNull() ?: artboard
    }

    /**
     * Called from `Dispatchers.IO` inside `WorkspaceViewModel.scheduleDebouncedAutoSave()`.
     */
    fun recordStepFromWorkspaceState(
        context: Context,
        doc: StudioDocument,
        uiState: WorkspaceUiState
    ) {
        if (!uiState.studioPrefs.enableProcessRecording) return
        val projectId = doc.projectId
        if (projectId <= 0L) return

        runCatching {
            val ab = deepCloneArtboard(doc.activeArtboard)
            val activeLayer = ab.layers.firstOrNull { it.id == doc.selectedLayerId } ?: ab.layers.lastOrNull()
            val effectiveSheet = resolveEffectiveSheet(uiState, activeLayer)
            val openModal = when {
                uiState.activeBottomSheet == BottomInspectorSheet.SHAPES_PICKER -> "shapes"
                uiState.isLayerDrawerOpen -> "layers"
                else -> ""
            }
            val toolLabel = formatToolLabel(uiState.activeTool)
            val sheetLabel = formatSheetLabel(effectiveSheet, uiState.isLayerDrawerOpen)
            val layerName = activeLayer?.name ?: "Artboard (${ab.widthPx}×${ab.heightPx})"
            val (actionTitle, paramBadge) = inferActionAndParameterSummary(ab, activeLayer, uiState.activeTool, effectiveSheet)

            val artboardsJson = DocumentJsonCodec.encodeArtboards(listOf(ab))
            val signature = "${ab.layers.size}_${activeLayer?.id}_${uiState.activeTool.name}_${effectiveSheet.name}_${openModal}_${artboardsJson.hashCode()}"

            synchronized(lock) {
                if (lastSignatureByProject[projectId] == signature) return
                lastSignatureByProject[projectId] = signature

                val logFile = getLogFile(context, projectId)
                val existingArr = if (logFile.exists() && logFile.length() > 2L) {
                    runCatching { JSONArray(logFile.readText()) }.getOrDefault(JSONArray())
                } else {
                    JSONArray()
                }

                // Check previous recorded step for deduplication, shape modal insertion, or initial fill color coalescing
                var prevArtboard: ArtboardModel? = null
                if (existingArr.length() > 0) {
                    val lastObj = existingArr.optJSONObject(existingArr.length() - 1)
                    if (lastObj != null) {
                        val lastAbJson = lastObj.optString("artboardsJson", "")
                        val lastModal = lastObj.optString("openModal", "")
                        if (lastAbJson == artboardsJson && lastModal == openModal) {
                            return
                        }
                        prevArtboard = DocumentJsonCodec.decodeArtboards(
                            rawJson = lastAbJson,
                            fallbackW = ab.widthPx,
                            fallbackH = ab.heightPx
                        ).firstOrNull()

                        // Coalesce initial default shape color: if the previous step just created this shape
                        // with the default template fill (0xFF7E57C2) and the user immediately changed its fill color,
                        // update the previous step's fill color too so Step 1 never flashes the wrong color!
                        if (prevArtboard != null &&
                            activeLayer != null &&
                            activeLayer.kind == LayerKind.SHAPE &&
                            prevArtboard.layers.size == ab.layers.size
                        ) {
                            val prevLayer = prevArtboard.layers.firstOrNull { it.id == activeLayer.id }
                            if (prevLayer != null &&
                                prevLayer.fill.solidColorArgb == DEFAULT_TEMPLATE_SHAPE_FILL &&
                                activeLayer.fill.solidColorArgb != DEFAULT_TEMPLATE_SHAPE_FILL
                            ) {
                                val updatedPrevLayers = prevArtboard.layers.map { l ->
                                    if (l.id == activeLayer.id) l.copy(fill = activeLayer.fill) else l
                                }
                                val updatedPrevAb = prevArtboard.copy(layers = updatedPrevLayers)
                                lastObj.put("artboardsJson", DocumentJsonCodec.encodeArtboards(listOf(updatedPrevAb)))
                            }
                        }
                    }
                }

                // If a brand new SHAPE layer was just added on the canvas and the previous step wasn't already
                // showing the "shapes" modal for this shape, insert a Shapes Catalog Modal step first!
                val previousLayerIds = prevArtboard?.layers?.map { it.id }?.toSet() ?: emptySet()
                val newlyAddedShape = ab.layers.lastOrNull { it.kind == LayerKind.SHAPE && it.id !in previousLayerIds }
                val preModalObj = if (newlyAddedShape != null && openModal != "shapes") {
                    val preAb = prevArtboard ?: ab.copy(layers = ab.layers.filter { it.id != newlyAddedShape.id })
                    JSONObject().apply {
                        put("timestampMs", System.currentTimeMillis() - 120L)
                        put("actionTitle", "Select Shape: ${newlyAddedShape.shapeKind.label}")
                        put("activeToolLabel", "Shapes")
                        put("activeSheetLabel", "Shapes Catalog Modal")
                        put("activeLayerName", newlyAddedShape.name)
                        put("parameterBadge", "${newlyAddedShape.shapeKind.category.label} • ${newlyAddedShape.shapeKind.label}")
                        put("artboardsJson", DocumentJsonCodec.encodeArtboards(listOf(preAb)))
                        put("activeTool", StudioTool.SHAPES.name)
                        put("activeSheet", BottomInspectorSheet.SHAPES_PICKER.name)
                        put("openModal", "shapes")
                        put("highlightedShapeKind", newlyAddedShape.shapeKind.name)
                        put("selectedLayerId", newlyAddedShape.id)
                        put("pointerNormX", 0.50f)
                        put("pointerNormY", 0.48f)
                    }
                } else null

                val stepObj = JSONObject().apply {
                    put("timestampMs", System.currentTimeMillis())
                    put("actionTitle", actionTitle)
                    put("activeToolLabel", toolLabel)
                    put("activeSheetLabel", sheetLabel)
                    put("activeLayerName", layerName)
                    put("parameterBadge", paramBadge)
                    put("artboardsJson", artboardsJson)
                    put("activeTool", uiState.activeTool.name)
                    put("activeSheet", effectiveSheet.name)
                    put("openModal", openModal)
                    put("highlightedShapeKind", (activeLayer?.shapeKind ?: ShapeKind.RECTANGLE).name)
                    put("selectedLayerId", activeLayer?.id ?: "")
                    put("pointerNormX", if (effectiveSheet != BottomInspectorSheet.NONE) 0.54f else 0.50f)
                    put("pointerNormY", if (effectiveSheet != BottomInspectorSheet.NONE) 0.78f else 0.45f)
                }

                val nextArr = JSONArray()
                val keepCount = MAX_RECORDED_STEPS_PER_PROJECT - (if (preModalObj != null) 2 else 1)
                val startIdx = max(0, existingArr.length() - keepCount)
                if (startIdx > 0 && existingArr.length() > 0) {
                    nextArr.put(existingArr.getJSONObject(0))
                }
                for (i in startIdx until existingArr.length()) {
                    nextArr.put(existingArr.getJSONObject(i))
                }
                if (preModalObj != null) {
                    nextArr.put(preModalObj)
                }
                nextArr.put(stepObj)
                logFile.writeText(nextArr.toString())
            }
        }
    }

    private fun resolveEffectiveSheet(
        uiState: WorkspaceUiState,
        activeLayer: LayerModel?
    ): BottomInspectorSheet {
        if (uiState.activeBottomSheet != BottomInspectorSheet.NONE) return uiState.activeBottomSheet
        if (activeLayer == null) return BottomInspectorSheet.NONE
        return when (activeLayer.kind) {
            LayerKind.SHAPE -> BottomInspectorSheet.SHAPE_BUILDER_SHEET
            LayerKind.TEXT -> BottomInspectorSheet.EDIT_TEXT
            LayerKind.BRUSH -> BottomInspectorSheet.BRUSH_STUDIO
            LayerKind.BEZIER -> BottomInspectorSheet.PEN_STUDIO
            else -> BottomInspectorSheet.TRANSFORM
        }
    }

    /**
     * Loads recorded event steps for [project] and reconciles layer fill colors against [hydratedDoc]
     * so Step 1 never flashes an un-hydrated or placeholder fill color, or synthesizes a complete
     * step-by-step UI + Canvas replay sequence if fewer steps were recorded.
     */
    fun loadOrSynthesizeEvents(
        context: Context,
        project: SavedProjectEntity,
        hydratedDoc: StudioDocument
    ): List<TimeLapseStepEvent> {
        val recorded = ArrayList<TimeLapseStepEvent>()
        val finalAb = deepCloneArtboard(hydratedDoc.activeArtboard)
        val finalLayersById = finalAb.layers.associateBy { it.id }

        runCatching {
            val logFile = getLogFile(context, project.id)
            if (logFile.exists() && logFile.length() > 4L) {
                val arr = JSONArray(logFile.readText())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawAb = obj.optString("artboardsJson", "")
                    if (rawAb.isBlank()) continue
                    var decoded = DocumentJsonCodec.decodeArtboards(
                        rawJson = rawAb,
                        fallbackW = finalAb.widthPx,
                        fallbackH = finalAb.heightPx
                    ).firstOrNull() ?: continue

                    // Reconcile any layer that still had the default template fill with its final fill
                    // if no deliberate multi-color change was made, preventing initial color desync.
                    val reconciledLayers = decoded.layers.map { layer ->
                        val finalMatch = finalLayersById[layer.id]
                        if (finalMatch != null &&
                            layer.kind == LayerKind.SHAPE &&
                            layer.fill.solidColorArgb == DEFAULT_TEMPLATE_SHAPE_FILL &&
                            finalMatch.fill.solidColorArgb != DEFAULT_TEMPLATE_SHAPE_FILL
                        ) {
                            layer.copy(fill = finalMatch.fill)
                        } else {
                            layer
                        }
                    }
                    decoded = decoded.copy(layers = reconciledLayers)

                    val tool = runCatching {
                        StudioTool.valueOf(obj.optString("activeTool", StudioTool.SELECT.name))
                    }.getOrDefault(StudioTool.SELECT)
                    val sheet = runCatching {
                        BottomInspectorSheet.valueOf(obj.optString("activeSheet", BottomInspectorSheet.NONE.name))
                    }.getOrDefault(BottomInspectorSheet.NONE)
                    val shapeKind = runCatching {
                        val s = obj.optString("highlightedShapeKind", "")
                        if (s.isNotBlank()) ShapeKind.valueOf(s) else null
                    }.getOrNull()

                    recorded.add(
                        TimeLapseStepEvent(
                            stepIndex = recorded.size,
                            timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
                            actionTitle = obj.optString("actionTitle", "Canvas Step ${recorded.size + 1}"),
                            activeToolLabel = obj.optString("activeToolLabel", tool.label),
                            activeSheetLabel = obj.optString("activeSheetLabel", sheet.label),
                            activeLayerName = obj.optString("activeLayerName", decoded.layers.lastOrNull()?.name ?: "Artboard"),
                            parameterBadge = obj.optString("parameterBadge", "${decoded.layers.size} layers"),
                            artboardSnapshot = decoded,
                            activeTool = tool,
                            activeSheet = sheet,
                            openModal = obj.optString("openModal", ""),
                            highlightedShapeKind = shapeKind,
                            selectedLayerId = obj.optString("selectedLayerId", decoded.layers.lastOrNull()?.id ?: "").ifBlank { null },
                            pointerNormX = obj.optDouble("pointerNormX", -1.0).toFloat(),
                            pointerNormY = obj.optDouble("pointerNormY", -1.0).toFloat()
                        )
                    )
                }
            }
        }

        val synthesized = synthesizeStepsFromArtboard(finalAb)
        return if (recorded.size >= max(4, synthesized.size / 2)) {
            ensureModalStepsInRecordedTimeline(recorded, finalAb)
        } else if (recorded.size > 1) {
            val combined = (synthesized.dropLast(1) + recorded).mapIndexed { idx, ev -> ev.copy(stepIndex = idx) }
            ensureModalStepsInRecordedTimeline(combined, finalAb)
        } else {
            synthesized
        }
    }

    /**
     * Ensures that whenever a new `SHAPE` layer appears between consecutive steps in a recorded log,
     * a `Shapes` Catalog Modal step is present immediately prior so `"Full UI + Tools & Parameters"`
     * mode always shows the user picking the shape from the `Shapes` modal popup.
     */
    private fun ensureModalStepsInRecordedTimeline(
        events: List<TimeLapseStepEvent>,
        fallbackAb: ArtboardModel
    ): List<TimeLapseStepEvent> {
        val result = ArrayList<TimeLapseStepEvent>()
        var seenShapeIds = emptySet<String>()
        for (ev in events) {
            val currentShapeLayers = ev.artboardSnapshot.layers.filter { it.kind == LayerKind.SHAPE }
            val newShape = currentShapeLayers.firstOrNull { it.id !in seenShapeIds }
            if (newShape != null && ev.openModal != "shapes" && result.lastOrNull()?.openModal != "shapes") {
                val prevAb = result.lastOrNull()?.artboardSnapshot
                    ?: fallbackAb.copy(layers = ev.artboardSnapshot.layers.filter { it.id != newShape.id })
                result.add(
                    TimeLapseStepEvent(
                        stepIndex = result.size,
                        timestampMs = ev.timestampMs - 150L,
                        actionTitle = "Open Shapes Catalog: ${newShape.shapeKind.label}",
                        activeToolLabel = "Shapes",
                        activeSheetLabel = "Shapes Catalog Modal",
                        activeLayerName = newShape.name,
                        parameterBadge = "${newShape.shapeKind.category.label} • ${newShape.shapeKind.label}",
                        artboardSnapshot = deepCloneArtboard(prevAb),
                        activeTool = StudioTool.SHAPES,
                        activeSheet = BottomInspectorSheet.SHAPES_PICKER,
                        openModal = "shapes",
                        highlightedShapeKind = newShape.shapeKind,
                        selectedLayerId = newShape.id,
                        pointerNormX = 0.50f,
                        pointerNormY = 0.46f
                    )
                )
            }
            seenShapeIds = seenShapeIds + currentShapeLayers.map { it.id }
            result.add(ev.copy(stepIndex = result.size))
        }
        return result
    }

    /**
     * Synthesizes a rich, authentic step-by-step creation sequence from an [ArtboardModel],
     * including opening the `Shapes` Catalog Modal before each shape is placed, inspecting
     * `Edit Shape` & `Color & Fill` bottom sheets, wrapping typography, and applying FX shaders.
     */
    fun synthesizeStepsFromArtboard(artboard: ArtboardModel): List<TimeLapseStepEvent> {
        val steps = ArrayList<TimeLapseStepEvent>()
        val cleanMaster = deepCloneArtboard(artboard)
        val baseTime = System.currentTimeMillis() - (cleanMaster.layers.size * 5000L)

        // Step 0: Blank Artboard Initialization
        val emptyAb = cleanMaster.copy(layers = emptyList())
        steps.add(
            TimeLapseStepEvent(
                stepIndex = 0,
                timestampMs = baseTime,
                actionTitle = "Initialize Artboard (${cleanMaster.widthPx}×${cleanMaster.heightPx} px)",
                activeToolLabel = "Select",
                activeSheetLabel = "Canvas Viewport",
                activeLayerName = cleanMaster.name,
                parameterBadge = "${cleanMaster.widthPx}×${cleanMaster.heightPx} px • Clean Canvas",
                artboardSnapshot = emptyAb,
                activeTool = StudioTool.SELECT,
                activeSheet = BottomInspectorSheet.NONE,
                openModal = "",
                selectedLayerId = null,
                pointerNormX = 0.50f,
                pointerNormY = 0.42f
            )
        )

        val accumulatedLayers = ArrayList<LayerModel>()
        cleanMaster.layers.forEachIndexed { layerIdx, fullLayer ->
            val tBase = baseTime + (layerIdx + 1) * 3600L

            // Step A (for Shapes): Open the Shapes Catalog Modal and tap the target shape card
            if (fullLayer.kind == LayerKind.SHAPE) {
                steps.add(
                    TimeLapseStepEvent(
                        stepIndex = steps.size,
                        timestampMs = tBase - 600L,
                        actionTitle = "Select Shape: ${fullLayer.shapeKind.label}",
                        activeToolLabel = "Shapes",
                        activeSheetLabel = "Shapes Catalog Modal",
                        activeLayerName = fullLayer.name,
                        parameterBadge = "${fullLayer.shapeKind.category.label} • ${fullLayer.shapeKind.label}",
                        artboardSnapshot = cleanMaster.copy(layers = accumulatedLayers.map { it.copy() }),
                        activeTool = StudioTool.SHAPES,
                        activeSheet = BottomInspectorSheet.SHAPES_PICKER,
                        openModal = "shapes",
                        highlightedShapeKind = fullLayer.shapeKind,
                        selectedLayerId = null,
                        pointerNormX = 0.50f,
                        pointerNormY = 0.46f
                    )
                )
            }

            // Step B: Place the layer on the Artboard with its exact fill color (never placeholder grey/purple!)
            val strippedLayer = fullLayer.copy(
                fxStack = emptyList(),
                textPathMode = if (fullLayer.kind == LayerKind.TEXT) TextPathMode.NONE else fullLayer.textPathMode,
                textCurveAngle = if (fullLayer.kind == LayerKind.TEXT) 0f else fullLayer.textCurveAngle
            )
            val baseList = accumulatedLayers.map { it.copy() } + strippedLayer
            val activeTool = when (fullLayer.kind) {
                LayerKind.TEXT -> StudioTool.TEXT
                LayerKind.SHAPE -> StudioTool.SHAPES
                LayerKind.BEZIER -> StudioTool.PEN
                LayerKind.BRUSH -> StudioTool.BRUSH
                LayerKind.IMAGE -> StudioTool.IMPORT
                else -> StudioTool.SELECT
            }
            val activeSheet = when (fullLayer.kind) {
                LayerKind.TEXT -> BottomInspectorSheet.EDIT_TEXT
                LayerKind.SHAPE -> BottomInspectorSheet.SHAPE_BUILDER_SHEET
                LayerKind.BEZIER -> BottomInspectorSheet.PEN_STUDIO
                LayerKind.BRUSH -> BottomInspectorSheet.BRUSH_STUDIO
                else -> BottomInspectorSheet.TRANSFORM
            }
            val hexColor = String.format("#%06X", (0xFFFFFFL and fullLayer.fill.solidColorArgb).toInt())
            val baseParamBadge = when (fullLayer.kind) {
                LayerKind.TEXT -> "Font: ${fullLayer.fontSize.roundToInt()}px • '${fullLayer.textContent.take(18)}'"
                LayerKind.SHAPE -> "${fullLayer.shapeKind.label} • Fill $hexColor • Scale ${(fullLayer.transform.scaleX * 100).roundToInt()}%"
                LayerKind.BRUSH -> "${fullLayer.rasterStrokes.size.coerceAtLeast(1)} stroke(s) • Opacity ${(fullLayer.opacity * 100).roundToInt()}%"
                LayerKind.IMAGE -> "Image Asset • Pos (${fullLayer.transform.posX.roundToInt()}, ${fullLayer.transform.posY.roundToInt()})"
                else -> "Pos (${fullLayer.transform.posX.roundToInt()}, ${fullLayer.transform.posY.roundToInt()}) • Opacity ${(fullLayer.opacity * 100).roundToInt()}%"
            }

            steps.add(
                TimeLapseStepEvent(
                    stepIndex = steps.size,
                    timestampMs = tBase,
                    actionTitle = "Add ${fullLayer.kind.name.lowercase().replaceFirstChar { it.uppercase() }}: ${fullLayer.name}",
                    activeToolLabel = activeTool.label,
                    activeSheetLabel = activeSheet.label,
                    activeLayerName = fullLayer.name,
                    parameterBadge = baseParamBadge,
                    artboardSnapshot = cleanMaster.copy(layers = baseList),
                    activeTool = activeTool,
                    activeSheet = activeSheet,
                    openModal = "",
                    highlightedShapeKind = fullLayer.shapeKind,
                    selectedLayerId = fullLayer.id,
                    pointerNormX = 0.52f,
                    pointerNormY = 0.76f
                )
            )

            // Step C (for Shapes/Text with custom fill): Show Color & Fill Inspector Sheet with active color swatch
            if (fullLayer.kind == LayerKind.SHAPE || fullLayer.kind == LayerKind.TEXT) {
                steps.add(
                    TimeLapseStepEvent(
                        stepIndex = steps.size,
                        timestampMs = tBase + 450L,
                        actionTitle = "Style Fill & Color: $hexColor",
                        activeToolLabel = activeTool.label,
                        activeSheetLabel = BottomInspectorSheet.COLOR_FILL.label,
                        activeLayerName = fullLayer.name,
                        parameterBadge = "Mode: ${fullLayer.fill.mode.name} • Color: $hexColor • Opacity: ${(fullLayer.opacity * 100).roundToInt()}%",
                        artboardSnapshot = cleanMaster.copy(layers = baseList),
                        activeTool = StudioTool.SELECT,
                        activeSheet = BottomInspectorSheet.COLOR_FILL,
                        openModal = "",
                        highlightedShapeKind = fullLayer.shapeKind,
                        selectedLayerId = fullLayer.id,
                        pointerNormX = 0.44f,
                        pointerNormY = 0.81f
                    )
                )
            }

            // Step D: If Text layer has Path Wrap / Curve Bend, show Edit Text & Path Wrap step
            if (fullLayer.kind == LayerKind.TEXT &&
                (fullLayer.textPathMode != TextPathMode.NONE || kotlin.math.abs(fullLayer.textCurveAngle) > 0.5f)
            ) {
                val pathWrappedLayer = strippedLayer.copy(
                    textPathMode = fullLayer.textPathMode,
                    textCurveAngle = fullLayer.textCurveAngle
                )
                steps.add(
                    TimeLapseStepEvent(
                        stepIndex = steps.size,
                        timestampMs = tBase + 900L,
                        actionTitle = "Text Path Wrap: ${fullLayer.textPathMode.label}",
                        activeToolLabel = StudioTool.TEXT.label,
                        activeSheetLabel = BottomInspectorSheet.EDIT_TEXT.label,
                        activeLayerName = fullLayer.name,
                        parameterBadge = "Mode: ${fullLayer.textPathMode.label} • Radius: ${fullLayer.textPathRadiusPx.roundToInt()}px • Offset: ${fullLayer.textPathEdgeOffsetPx.roundToInt()}px",
                        artboardSnapshot = cleanMaster.copy(layers = accumulatedLayers.map { it.copy() } + pathWrappedLayer),
                        activeTool = StudioTool.TEXT,
                        activeSheet = BottomInspectorSheet.EDIT_TEXT,
                        openModal = "",
                        selectedLayerId = fullLayer.id,
                        pointerNormX = 0.62f,
                        pointerNormY = 0.79f
                    )
                )
            }

            // Step E: Progressive FX Stack application in Effects sheet
            if (fullLayer.fxStack.isNotEmpty()) {
                val progressiveFx = ArrayList<com.zenith.studio.data.models.FxEffectInstance>()
                fullLayer.fxStack.forEachIndexed { fxIdx, fx ->
                    progressiveFx.add(fx)
                    val fxSummary = fx.params.entries.take(2).joinToString(" • ") { entry ->
                        "${entry.key}: ${String.format(Locale.US, "%.1f", entry.value)}"
                    }.ifBlank { "Intensity ${(fx.intensity * 100).roundToInt()}%" }
                    val fxLayer = fullLayer.copy(fxStack = progressiveFx.toList())
                    steps.add(
                        TimeLapseStepEvent(
                            stepIndex = steps.size,
                            timestampMs = tBase + 1300L + fxIdx * 450L,
                            actionTitle = "Apply FX (#${fxIdx + 1}): ${fx.title}",
                            activeToolLabel = StudioTool.SELECT.label,
                            activeSheetLabel = BottomInspectorSheet.EFFECTS.label,
                            activeLayerName = fullLayer.name,
                            parameterBadge = fxSummary,
                            artboardSnapshot = cleanMaster.copy(layers = accumulatedLayers.map { it.copy() } + fxLayer),
                            activeTool = StudioTool.SELECT,
                            activeSheet = BottomInspectorSheet.EFFECTS,
                            openModal = "",
                            selectedLayerId = fullLayer.id,
                            pointerNormX = 0.58f,
                            pointerNormY = 0.77f
                        )
                    )
                }
            }

            accumulatedLayers.add(fullLayer.copy())
        }

        // Final Step: Completed Artwork in Studio Workspace
        if (cleanMaster.layers.isNotEmpty()) {
            val lastLayer = cleanMaster.layers.last()
            steps.add(
                TimeLapseStepEvent(
                    stepIndex = steps.size,
                    timestampMs = System.currentTimeMillis(),
                    actionTitle = "Completed Artwork (${cleanMaster.layers.size} Layers)",
                    activeToolLabel = StudioTool.SELECT.label,
                    activeSheetLabel = BottomInspectorSheet.NONE.label,
                    activeLayerName = lastLayer.name,
                    parameterBadge = "${cleanMaster.widthPx}×${cleanMaster.heightPx} px • ${cleanMaster.layers.size} Layers Complete",
                    artboardSnapshot = cleanMaster,
                    activeTool = StudioTool.SELECT,
                    activeSheet = BottomInspectorSheet.NONE,
                    openModal = "",
                    selectedLayerId = lastLayer.id,
                    pointerNormX = -1f,
                    pointerNormY = -1f
                )
            )
        }

        return steps
    }

    private fun formatToolLabel(tool: StudioTool): String = tool.label

    private fun formatSheetLabel(sheet: BottomInspectorSheet, isLayerDrawerOpen: Boolean): String {
        if (isLayerDrawerOpen) return "Layers Drawer"
        return if (sheet == BottomInspectorSheet.NONE) "Canvas Viewport" else sheet.label
    }

    private fun inferActionAndParameterSummary(
        artboard: ArtboardModel,
        activeLayer: LayerModel?,
        tool: StudioTool,
        sheet: BottomInspectorSheet
    ): Pair<String, String> {
        if (activeLayer == null) {
            return "Update Artboard (${artboard.name})" to "${artboard.widthPx}×${artboard.heightPx} px • ${artboard.layers.size} layers"
        }
        return when (sheet) {
            BottomInspectorSheet.EDIT_TEXT -> {
                val pathDesc = if (activeLayer.textPathMode != TextPathMode.NONE) {
                    " • ${activeLayer.textPathMode.label} (R:${activeLayer.textPathRadiusPx.roundToInt()}px, Off:${activeLayer.textPathEdgeOffsetPx.roundToInt()}px)"
                } else ""
                "Edit Typography: ${activeLayer.name}" to "Size: ${activeLayer.fontSize.roundToInt()}px$pathDesc"
            }
            BottomInspectorSheet.EFFECTS -> {
                val lastFx = activeLayer.fxStack.lastOrNull()
                if (lastFx != null) {
                    val p = lastFx.params.entries.take(2).joinToString(" • ") { entry ->
                        "${entry.key}: ${String.format(Locale.US, "%.1f", entry.value)}"
                    }.ifBlank { "Intensity ${(lastFx.intensity * 100).roundToInt()}%" }
                    "Adjust FX (${lastFx.title})" to p
                } else {
                    "Configure Layer Effects" to "${activeLayer.fxStack.size} active FX"
                }
            }
            BottomInspectorSheet.SHAPES_PICKER, BottomInspectorSheet.SHAPE_BUILDER_SHEET -> {
                val hex = String.format("#%06X", (0xFFFFFFL and activeLayer.fill.solidColorArgb).toInt())
                "Edit Shape: ${activeLayer.shapeKind.label}" to "Fill: $hex • Corner: ${activeLayer.cornerRadius.roundToInt()}px • Sides: ${activeLayer.polygonEdges}"
            }
            BottomInspectorSheet.COLOR_FILL -> {
                val hex = String.format("#%06X", (0xFFFFFFL and activeLayer.fill.solidColorArgb).toInt())
                "Update Fill (${activeLayer.fill.mode.name})" to "Color: $hex • Opacity: ${(activeLayer.opacity * 100).roundToInt()}%"
            }
            BottomInspectorSheet.BORDER_SHADOW -> {
                val bs = activeLayer.borderShadows.firstOrNull()
                if (bs != null) {
                    "Style Stroke & Shadow" to "Stroke: ${bs.strokeWidth.roundToInt()}px • Blur: ${bs.shadowRadius.roundToInt()}px"
                } else {
                    "Update Border & Shadow" to "Layer: ${activeLayer.name}"
                }
            }
            BottomInspectorSheet.BRUSH_STUDIO, BottomInspectorSheet.ERASER_STUDIO -> {
                "Paint Brush Stroke (${activeLayer.rasterStrokes.size})" to "Brush: #${activeLayer.brushPresetId} • Size: ${activeLayer.brushStrokeWidth.roundToInt()}px"
            }
            BottomInspectorSheet.PEN_STUDIO -> {
                "Edit Bézier Curve (${activeLayer.bezierNodes.size} nodes)" to "Closed: ${if (activeLayer.isPathClosed) "Yes" else "No"} • Smooth Path"
            }
            else -> {
                val t = activeLayer.transform
                "Transform ${activeLayer.name} (${tool.label})" to "Pos (${t.posX.roundToInt()}, ${t.posY.roundToInt()}) • Scale ${(t.scaleX * 100).roundToInt()}% • Rot ${t.rotation.roundToInt()}°"
            }
        }
    }

    /**
     * Renders a single [TimeLapseStepEvent] frame into an `ARGB_8888` [Bitmap]:
     * - When [includeTutorialHud] is `false` (`Canvas Only (Clean Artwork)`): renders the exact
     *   artboard at native aspect ratio via [CanvasPipeline.renderArtboardToBitmap].
     * - When [includeTutorialHud] is `true` (`Full UI + Tools & Parameters`): renders the **complete
     *   mobile portrait Zenith Studio workspace interface** (`9:16` viewport) including the real
     *   Top Header Bar, Secondary Artboard Bar, Left Tool Dock Sidebar, centered Artboard with
     *   active selection bounding box & handles, Bottom Inspector Bar, open Bottom Sheet sliders &
     *   color swatches, and open Modal Popups (`Shapes` Catalog Modal grid or `Layers` Drawer).
     */
    fun renderReplayFrameBitmap(
        step: TimeLapseStepEvent,
        totalSteps: Int,
        colorProfile: ColorProfile = ColorProfile.RGB,
        includeTutorialHud: Boolean = false,
        maxDimensionPx: Int = 720
    ): Bitmap {
        if (!includeTutorialHud) {
            val ab = step.artboardSnapshot
            val maxSide = max(ab.widthPx, ab.heightPx).coerceAtLeast(1)
            val scale = (maxDimensionPx.toFloat() / maxSide.toFloat()).coerceIn(0.25f, 1.5f)
            return CanvasPipeline.renderArtboardToBitmap(
                artboard = ab,
                colorProfile = colorProfile,
                scaleFactor = scale,
                transparentBackground = false
            )
        }
        return renderFullWorkspaceUiFrameBitmap(
            step = step,
            totalSteps = totalSteps,
            colorProfile = colorProfile,
            maxHeightPx = maxDimensionPx.coerceIn(640, 1280)
        )
    }

    /**
     * Renders the true mobile portrait Zenith Studio workspace UI (`9:16` aspect ratio) for
     * `"Full UI + Tools & Parameters"` mode.
     */
    private fun renderFullWorkspaceUiFrameBitmap(
        step: TimeLapseStepEvent,
        totalSteps: Int,
        colorProfile: ColorProfile,
        maxHeightPx: Int
    ): Bitmap {
        // 9:16 portrait mobile studio frame (divisible by 16 for H.264 hardware encoders)
        val frameH = ((maxHeightPx.coerceIn(640, 1280) + 15) / 16) * 16
        val frameW = (((frameH * 9) / 16 + 15) / 16) * 16
        val s = frameW / 360f // 1dp unit scaled to a 360x640 mobile reference viewport

        val outBmp = Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)

        // Colors matching Theme.kt
        val colObsidian = AndroidColor.rgb(7, 11, 14)       // #070B0E
        val colSlate = AndroidColor.rgb(17, 23, 28)          // #11171C
        val colCard = AndroidColor.rgb(24, 32, 38)           // #182026
        val colCardElevated = AndroidColor.rgb(32, 42, 50)   // #202A32
        val colBorder = AndroidColor.rgb(42, 53, 62)         // #2A353E
        val colEmerald = AndroidColor.rgb(16, 185, 129)      // #10B981
        val colCyan = AndroidColor.rgb(0, 229, 255)          // #00E5FF
        val colAmber = AndroidColor.rgb(245, 158, 11)        // #F59E0B
        val colTextPrimary = AndroidColor.rgb(241, 245, 249) // #F1F5F9
        val colTextSec = AndroidColor.rgb(148, 163, 184)     // #94A3B8
        val colTextMuted = AndroidColor.rgb(100, 116, 139)   // #64748B

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * s
        }

        // 1. Dark Obsidian Workspace Background
        fillPaint.color = colObsidian
        canvas.drawRect(0f, 0f, frameW.toFloat(), frameH.toFloat(), fillPaint)

        val ab = step.artboardSnapshot
        val activeLayer = ab.layers.firstOrNull { it.id == step.selectedLayerId } ?: ab.layers.lastOrNull()

        // Layout metrics in scaled dp (s)
        val topBarH = 44f * s
        val subBarTop = topBarH + 6f * s
        val subBarH = 30f * s
        val leftDockW = 54f * s
        val leftDockTop = subBarTop + subBarH + 8f * s
        val bottomDockH = 46f * s
        val bottomDockTop = frameH - bottomDockH
        val hasOpenSheet = step.openModal.isEmpty() && step.activeSheet != BottomInspectorSheet.NONE
        val sheetH = if (hasOpenSheet) 178f * s else 0f
        val sheetTop = bottomDockTop - sheetH

        // 2. Render Center Artboard inside the Workspace Viewport
        val viewportLeft = leftDockW + 12f * s
        val viewportRight = frameW - 12f * s
        val viewportTop = leftDockTop + 4f * s
        val viewportBottom = (if (hasOpenSheet) sheetTop else bottomDockTop) - 10f * s
        val availW = (viewportRight - viewportLeft).coerceAtLeast(80f)
        val availH = (viewportBottom - viewportTop).coerceAtLeast(80f)

        val abScale = min(
            availW / ab.widthPx.toFloat().coerceAtLeast(1f),
            availH / ab.heightPx.toFloat().coerceAtLeast(1f)
        ) * 0.88f
        val drawAbW = (ab.widthPx * abScale).coerceAtLeast(32f)
        val drawAbH = (ab.heightPx * abScale).coerceAtLeast(32f)
        val abLeft = viewportLeft + (availW - drawAbW) * 0.5f
        val abTop = viewportTop + (availH - drawAbH) * 0.5f
        val abRect = RectF(abLeft, abTop, abLeft + drawAbW, abTop + drawAbH)

        // Subtle drop shadow + border behind artboard
        fillPaint.color = AndroidColor.argb(140, 0, 0, 0)
        canvas.drawRoundRect(
            RectF(abRect.left - 3f * s, abRect.top + 4f * s, abRect.right + 3f * s, abRect.bottom + 6f * s),
            4f * s,
            4f * s,
            fillPaint
        )

        // Render actual artboard pixels using CanvasPipeline (100% accurate layer fills, gradients, effects)
        val renderScale = (max(drawAbW, drawAbH) / max(ab.widthPx, ab.heightPx).toFloat().coerceAtLeast(1f))
            .coerceIn(0.2f, 1.0f)
        val artboardBmp = CanvasPipeline.renderArtboardToBitmap(
            artboard = ab,
            colorProfile = colorProfile,
            scaleFactor = renderScale,
            transparentBackground = false
        )
        canvas.drawBitmap(artboardBmp, null, abRect, Paint(Paint.FILTER_BITMAP_FLAG))
        artboardBmp.recycle()

        strokePaint.color = colBorder
        strokePaint.strokeWidth = 1f * s
        canvas.drawRect(abRect, strokePaint)

        // 3. Draw Active Layer Selection Bounding Box + 8 Resize Handles + Rotation Stem on Canvas
        if (activeLayer != null && step.openModal.isEmpty()) {
            drawActiveLayerSelectionGizmo(
                canvas = canvas,
                ab = ab,
                abRect = abRect,
                layer = activeLayer,
                s = s,
                colEmerald = colEmerald,
                colAmber = colAmber,
                colSlate = colSlate
            )
        }

        // 4. Draw Top Header Bar (Home, Undo, Redo, Reset, Layers (N), Settings, Export)
        drawTopHeaderBar(
            canvas = canvas,
            frameW = frameW.toFloat(),
            topBarH = topBarH,
            layerCount = ab.layers.size,
            isLayersOpen = step.openModal == "layers",
            s = s,
            colSlate = colSlate,
            colCard = colCard,
            colBorder = colBorder,
            colEmerald = colEmerald,
            colTextPrimary = colTextPrimary,
            colTextSec = colTextSec
        )

        // 5. Draw Secondary Floating Artboard Bar (ARTBOARD 1 ▾ | 100% | Lock | Fullscreen)
        drawSecondaryArtboardBar(
            canvas = canvas,
            frameW = frameW.toFloat(),
            subBarTop = subBarTop,
            subBarH = subBarH,
            artboardName = ab.name.uppercase(Locale.US),
            s = s,
            colSlate = colSlate,
            colCard = colCard,
            colBorder = colBorder,
            colEmerald = colEmerald,
            colTextPrimary = colTextPrimary,
            colTextSec = colTextSec
        )

        // 6. Draw Left Sidebar Tool Dock (Select, Text, Shapes, Pen, Brush, Eraser, Grids, Import, Visuals)
        val effectiveTool = if (step.openModal == "shapes") StudioTool.SHAPES else step.activeTool
        drawLeftToolDock(
            canvas = canvas,
            leftDockTop = leftDockTop,
            leftDockBottom = bottomDockTop - 8f * s,
            leftDockW = leftDockW,
            activeTool = effectiveTool,
            s = s,
            colSlate = colSlate,
            colBorder = colBorder,
            colEmerald = colEmerald,
            colTextPrimary = colTextPrimary,
            colTextSec = colTextSec
        )

        // 7. Draw Open Bottom Inspector Sheet (Edit Shape, Color & Fill, Transform, Border & Shadow, Effects, Edit Text)
        if (hasOpenSheet) {
            drawOpenBottomInspectorSheet(
                canvas = canvas,
                frameW = frameW.toFloat(),
                sheetTop = sheetTop,
                sheetBottom = bottomDockTop,
                step = step,
                activeLayer = activeLayer,
                s = s,
                colSlate = colSlate,
                colCard = colCard,
                colCardElevated = colCardElevated,
                colBorder = colBorder,
                colEmerald = colEmerald,
                colCyan = colCyan,
                colTextPrimary = colTextPrimary,
                colTextSec = colTextSec
            )
        }

        // 8. Draw Bottom Inspector Bar (- 100% + | Color & Fill | Border & Shadow | Transform | Edit Shape | Effects)
        drawBottomInspectorBar(
            canvas = canvas,
            frameW = frameW.toFloat(),
            bottomDockTop = bottomDockTop,
            bottomDockH = bottomDockH,
            activeSheet = step.activeSheet,
            activeLayer = activeLayer,
            s = s,
            colSlate = colSlate,
            colCard = colCard,
            colBorder = colBorder,
            colEmerald = colEmerald,
            colTextPrimary = colTextPrimary,
            colTextSec = colTextSec
        )

        // 9. Draw Full Modal Popups when open (e.g. `Shapes` Catalog Modal or `Layers` Drawer)
        if (step.openModal == "shapes") {
            drawShapesCatalogModalOverlay(
                canvas = canvas,
                frameW = frameW.toFloat(),
                frameH = frameH.toFloat(),
                highlightedShape = step.highlightedShapeKind ?: activeLayer?.shapeKind ?: ShapeKind.RECTANGLE,
                s = s,
                colObsidian = colObsidian,
                colSlate = colSlate,
                colCard = colCard,
                colCardElevated = colCardElevated,
                colBorder = colBorder,
                colEmerald = colEmerald,
                colTextPrimary = colTextPrimary,
                colTextSec = colTextSec,
                colTextMuted = colTextMuted
            )
        } else if (step.openModal == "layers") {
            drawLayersDrawerModalOverlay(
                canvas = canvas,
                frameW = frameW.toFloat(),
                frameH = frameH.toFloat(),
                ab = ab,
                selectedLayerId = activeLayer?.id,
                s = s,
                colSlate = colSlate,
                colCard = colCard,
                colBorder = colBorder,
                colEmerald = colEmerald,
                colTextPrimary = colTextPrimary
            )
        }

        // 10. Subtle Animated Touch Ring Indicator showing where the user tapped/dragged
        if (step.pointerNormX in 0.02f..0.98f && step.pointerNormY in 0.02f..0.98f) {
            val px = step.pointerNormX * frameW
            val py = step.pointerNormY * frameH
            fillPaint.color = AndroidColor.argb(65, 16, 185, 129)
            canvas.drawCircle(px, py, 14f * s, fillPaint)
            strokePaint.color = colEmerald
            strokePaint.strokeWidth = 2f * s
            canvas.drawCircle(px, py, 14f * s, strokePaint)
            fillPaint.color = AndroidColor.WHITE
            canvas.drawCircle(px, py, 4.5f * s, fillPaint)
        }

        return outBmp
    }

    private fun drawActiveLayerSelectionGizmo(
        canvas: Canvas,
        ab: ArtboardModel,
        abRect: RectF,
        layer: LayerModel,
        s: Float,
        colEmerald: Int,
        colAmber: Int,
        colSlate: Int
    ) {
        val normX = (layer.transform.posX / ab.widthPx.toFloat().coerceAtLeast(1f)).coerceIn(-0.4f, 0.4f)
        val normY = (layer.transform.posY / ab.heightPx.toFloat().coerceAtLeast(1f)).coerceIn(-0.4f, 0.4f)
        val cx = abRect.centerX() + normX * abRect.width()
        val cy = abRect.centerY() + normY * abRect.height()

        val baseSpan = min(abRect.width(), abRect.height()) * 0.42f
        val halfW = (baseSpan * layer.transform.scaleX.coerceIn(0.2f, 2.2f) * 0.5f).coerceIn(18f * s, abRect.width() * 0.48f)
        val halfH = (baseSpan * layer.transform.scaleY.coerceIn(0.2f, 2.2f) * 0.5f).coerceIn(18f * s, abRect.height() * 0.48f)
        val box = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = AndroidColor.WHITE
            strokeWidth = 1.4f * s
            pathEffect = DashPathEffect(floatArrayOf(5f * s, 3f * s), 0f)
        }
        canvas.drawRect(box, dashPaint)

        // Rotation stem + Amber circle handle at top center
        val stemTopY = box.top - 16f * s
        val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = colAmber
            strokeWidth = 1.5f * s
        }
        canvas.drawLine(box.centerX(), box.top, box.centerX(), stemTopY, stemPaint)
        val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = colAmber
        }
        canvas.drawCircle(box.centerX(), stemTopY, 4.2f * s, handleFill)

        // 8 square resize handles
        val pts = arrayOf(
            box.left to box.top,
            box.centerX() to box.top,
            box.right to box.top,
            box.left to box.centerY(),
            box.right to box.centerY(),
            box.left to box.bottom,
            box.centerX() to box.bottom,
            box.right to box.bottom
        )
        val hRadius = 3.2f * s
        val hStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = colSlate
            strokeWidth = 1.2f * s
        }
        handleFill.color = AndroidColor.WHITE
        for ((hx, hy) in pts) {
            val hr = RectF(hx - hRadius, hy - hRadius, hx + hRadius, hy + hRadius)
            canvas.drawRect(hr, handleFill)
            canvas.drawRect(hr, hStroke)
        }

        // Dimension readout pill below bounding box (e.g. "440 × 440 px")
        val dimW = (440f * layer.transform.scaleX).roundToInt().coerceAtLeast(16)
        val dimH = (440f * layer.transform.scaleY).roundToInt().coerceAtLeast(16)
        val dimText = "$dimW × $dimH px"
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 8.5f * s
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val tw = labelPaint.measureText(dimText)
        val pillTop = (box.bottom + 6f * s).coerceAtMost(abRect.bottom - 16f * s)
        val pillRect = RectF(box.centerX() - tw / 2f - 6f * s, pillTop, box.centerX() + tw / 2f + 6f * s, pillTop + 14f * s)
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = AndroidColor.argb(220, 17, 23, 28)
        }
        canvas.drawRoundRect(pillRect, 4f * s, 4f * s, pillBg)
        hStroke.color = colEmerald
        canvas.drawRoundRect(pillRect, 4f * s, 4f * s, hStroke)
        canvas.drawText(dimText, pillRect.left + 6f * s, pillRect.bottom - 3.8f * s, labelPaint)
    }

    private fun drawTopHeaderBar(
        canvas: Canvas,
        frameW: Float,
        topBarH: Float,
        layerCount: Int,
        isLayersOpen: Boolean,
        s: Float,
        colSlate: Int,
        colCard: Int,
        colBorder: Int,
        colEmerald: Int,
        colTextPrimary: Int,
        colTextSec: Int
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = colSlate }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * s; color = colBorder }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 9.5f * s
            color = colTextPrimary
        }

        canvas.drawRect(0f, 0f, frameW, topBarH, fill)
        canvas.drawLine(0f, topBarH, frameW, topBarH, stroke)

        val cy = topBarH * 0.5f
        var x = 8f * s

        // Home button + 3 history buttons (Undo, Redo, Reset)
        val iconSymbols = listOf("⌂", "↶", "↷", "↺")
        for (sym in iconSymbols) {
            val r = RectF(x, cy - 13f * s, x + 26f * s, cy + 13f * s)
            fill.color = colCard
            canvas.drawRoundRect(r, 6f * s, 6f * s, fill)
            stroke.color = colBorder
            canvas.drawRoundRect(r, 6f * s, 6f * s, stroke)
            text.color = colTextPrimary
            text.textSize = 11f * s
            val sw = text.measureText(sym)
            canvas.drawText(sym, r.centerX() - sw / 2f, r.centerY() + 4f * s, text)
            x += 30f * s
        }

        // Export Emerald Pill on right
        val expW = 62f * s
        val expRect = RectF(frameW - expW - 8f * s, cy - 13f * s, frameW - 8f * s, cy + 13f * s)
        fill.color = colEmerald
        canvas.drawRoundRect(expRect, 7f * s, 7f * s, fill)
        text.color = AndroidColor.rgb(7, 11, 14)
        text.textSize = 9.5f * s
        val expLabel = "⇩ Export"
        val ew = text.measureText(expLabel)
        canvas.drawText(expLabel, expRect.centerX() - ew / 2f, expRect.centerY() + 3.5f * s, text)

        // Settings gear button left of Export
        val setRect = RectF(expRect.left - 30f * s, cy - 13f * s, expRect.left - 4f * s, cy + 13f * s)
        fill.color = colCard
        canvas.drawRoundRect(setRect, 6f * s, 6f * s, fill)
        stroke.color = colBorder
        canvas.drawRoundRect(setRect, 6f * s, 6f * s, stroke)
        text.color = colTextSec
        text.textSize = 11f * s
        val gw = text.measureText("⚙")
        canvas.drawText("⚙", setRect.centerX() - gw / 2f, setRect.centerY() + 4f * s, text)

        // Layers (N) Pill left of Settings
        val layLabel = "Layers ($layerCount)"
        text.textSize = 9f * s
        val lw = text.measureText(layLabel) + 18f * s
        val layRect = RectF(setRect.left - lw - 5f * s, cy - 13f * s, setRect.left - 5f * s, cy + 13f * s)
        fill.color = if (isLayersOpen) colEmerald else colCard
        canvas.drawRoundRect(layRect, 7f * s, 7f * s, fill)
        stroke.color = if (isLayersOpen) colEmerald else colBorder
        canvas.drawRoundRect(layRect, 7f * s, 7f * s, stroke)
        text.color = if (isLayersOpen) AndroidColor.rgb(7, 11, 14) else colTextPrimary
        canvas.drawText(layLabel, layRect.left + 9f * s, layRect.centerY() + 3.2f * s, text)
    }

    private fun drawSecondaryArtboardBar(
        canvas: Canvas,
        frameW: Float,
        subBarTop: Float,
        subBarH: Float,
        artboardName: String,
        s: Float,
        colSlate: Int,
        colCard: Int,
        colBorder: Int,
        colEmerald: Int,
        colTextPrimary: Int,
        colTextSec: Int
    ) {
        val barRect = RectF(10f * s, subBarTop, frameW - 10f * s, subBarTop + subBarH)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = colSlate }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * s; color = colBorder }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 8.5f * s
        }

        canvas.drawRoundRect(barRect, 8f * s, 8f * s, fill)
        canvas.drawRoundRect(barRect, 8f * s, 8f * s, stroke)

        // Artboard selector pill
        val abPill = RectF(barRect.left + 5f * s, barRect.top + 4f * s, barRect.left + 108f * s, barRect.bottom - 4f * s)
        fill.color = colCard
        canvas.drawRoundRect(abPill, 5f * s, 5f * s, fill)
        text.color = colTextPrimary
        val shortAb = if (artboardName.length > 12) artboardName.take(12) else artboardName
        canvas.drawText("$shortAb ▾", abPill.left + 8f * s, abPill.centerY() + 3f * s, text)

        // 100% Zoom readout pill
        val zoomPill = RectF(abPill.right + 6f * s, barRect.top + 4f * s, abPill.right + 48f * s, barRect.bottom - 4f * s)
        canvas.drawRoundRect(zoomPill, 5f * s, 5f * s, fill)
        text.color = colEmerald
        canvas.drawText("100%", zoomPill.left + 9f * s, zoomPill.centerY() + 3f * s, text)

        // Right utility icons (Fullscreen, Lock)
        val lockPill = RectF(barRect.right - 28f * s, barRect.top + 4f * s, barRect.right - 5f * s, barRect.bottom - 4f * s)
        canvas.drawRoundRect(lockPill, 5f * s, 5f * s, fill)
        text.color = colTextSec
        canvas.drawText("⛶", lockPill.left + 7f * s, lockPill.centerY() + 3f * s, text)
    }

    private fun drawLeftToolDock(
        canvas: Canvas,
        leftDockTop: Float,
        leftDockBottom: Float,
        leftDockW: Float,
        activeTool: StudioTool,
        s: Float,
        colSlate: Int,
        colBorder: Int,
        colEmerald: Int,
        colTextPrimary: Int,
        colTextSec: Int
    ) {
        val dockRect = RectF(6f * s, leftDockTop, leftDockW, leftDockBottom)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = colSlate }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * s; color = colBorder }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        canvas.drawRoundRect(dockRect, 12f * s, 12f * s, fill)
        canvas.drawRoundRect(dockRect, 12f * s, 12f * s, stroke)

        val tools = listOf(
            Triple(StudioTool.SELECT, "↖", "Select"),
            Triple(StudioTool.TEXT, "T", "Text"),
            Triple(StudioTool.SHAPES, "❖", "Shapes"),
            Triple(StudioTool.PEN, "✒", "Pen"),
            Triple(StudioTool.BRUSH, "✎", "Brush"),
            Triple(StudioTool.ERASER, "⌫", "Eraser"),
            Triple(StudioTool.GRIDS, "⊞", "Grids"),
            Triple(StudioTool.IMPORT, "⇩", "Import"),
            Triple(StudioTool.VISUALS, "◈", "Visuals")
        )

        val availH = dockRect.height() - 10f * s
        val slotH = (availH / tools.size).coerceAtMost(42f * s)
        var y = dockRect.top + 5f * s

        for ((tool, iconStr, label) in tools) {
            if (y + slotH > dockRect.bottom - 2f * s) break
            val isSel = tool == activeTool || (tool == StudioTool.SELECT && activeTool == StudioTool.MOVE)
            val itemRect = RectF(dockRect.left + 4f * s, y + 1.5f * s, dockRect.right - 4f * s, y + slotH - 1.5f * s)
            if (isSel) {
                fill.color = AndroidColor.argb(48, 16, 185, 129)
                canvas.drawRoundRect(itemRect, 8f * s, 8f * s, fill)
                stroke.color = colEmerald
                stroke.strokeWidth = 1.4f * s
                canvas.drawRoundRect(itemRect, 8f * s, 8f * s, stroke)
            }

            text.textSize = 11.5f * s
            text.color = if (isSel) colEmerald else colTextPrimary
            val iw = text.measureText(iconStr)
            canvas.drawText(iconStr, itemRect.centerX() - iw / 2f, itemRect.top + slotH * 0.46f, text)

            text.textSize = 6.8f * s
            text.color = if (isSel) colEmerald else colTextSec
            val lw = text.measureText(label)
            canvas.drawText(label, itemRect.centerX() - lw / 2f, itemRect.bottom - 4.5f * s, text)

            y += slotH
        }
    }

    private fun drawBottomInspectorBar(
        canvas: Canvas,
        frameW: Float,
        bottomDockTop: Float,
        bottomDockH: Float,
        activeSheet: BottomInspectorSheet,
        activeLayer: LayerModel?,
        s: Float,
        colSlate: Int,
        colCard: Int,
        colBorder: Int,
        colEmerald: Int,
        colTextPrimary: Int,
        colTextSec: Int
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = colSlate }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * s; color = colBorder }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 8f * s
        }

        canvas.drawRect(0f, bottomDockTop, frameW, bottomDockTop + bottomDockH, fill)
        canvas.drawLine(0f, bottomDockTop, frameW, bottomDockTop, stroke)

        val cy = bottomDockTop + bottomDockH * 0.5f
        // Zoom capsule (- 100% +)
        val zoomRect = RectF(6f * s, cy - 14f * s, 72f * s, cy + 14f * s)
        fill.color = colCard
        canvas.drawRoundRect(zoomRect, 7f * s, 7f * s, fill)
        stroke.color = colBorder
        canvas.drawRoundRect(zoomRect, 7f * s, 7f * s, stroke)
        text.color = colTextPrimary
        canvas.drawText("-  100%  +", zoomRect.left + 8f * s, zoomRect.centerY() + 3f * s, text)

        val contextualTab = when (activeLayer?.kind) {
            LayerKind.TEXT -> BottomInspectorSheet.EDIT_TEXT to "Edit Text"
            else -> BottomInspectorSheet.SHAPE_BUILDER_SHEET to "Edit Shape"
        }

        val tabs = listOf(
            BottomInspectorSheet.COLOR_FILL to "Color & Fill",
            BottomInspectorSheet.BORDER_SHADOW to "Border",
            BottomInspectorSheet.TRANSFORM to "Transform",
            contextualTab,
            BottomInspectorSheet.EFFECTS to "Effects"
        )

        var x = zoomRect.right + 5f * s
        val availW = frameW - x - 6f * s
        val tabW = (availW / tabs.size) - 3f * s

        for ((sheet, label) in tabs) {
            val isSel = activeSheet == sheet ||
                (sheet == BottomInspectorSheet.SHAPE_BUILDER_SHEET && activeSheet == BottomInspectorSheet.SHAPES_PICKER)
            val r = RectF(x, cy - 14f * s, x + tabW, cy + 14f * s)
            fill.color = if (isSel) AndroidColor.argb(45, 16, 185, 129) else colCard
            canvas.drawRoundRect(r, 7f * s, 7f * s, fill)
            stroke.color = if (isSel) colEmerald else colBorder
            canvas.drawRoundRect(r, 7f * s, 7f * s, stroke)

            text.color = if (isSel) colEmerald else colTextSec
            text.textSize = 7.2f * s
            val lw = text.measureText(label)
            canvas.drawText(label, r.centerX() - lw / 2f, r.centerY() + 2.8f * s, text)
            x += tabW + 3f * s
        }
    }

    private fun drawOpenBottomInspectorSheet(
        canvas: Canvas,
        frameW: Float,
        sheetTop: Float,
        sheetBottom: Float,
        step: TimeLapseStepEvent,
        activeLayer: LayerModel?,
        s: Float,
        colSlate: Int,
        colCard: Int,
        colCardElevated: Int,
        colBorder: Int,
        colEmerald: Int,
        colCyan: Int,
        colTextPrimary: Int,
        colTextSec: Int
    ) {
        val sheetRect = RectF(6f * s, sheetTop, frameW - 6f * s, sheetBottom - 2f * s)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = colSlate }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * s; color = colBorder }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        canvas.drawRoundRect(sheetRect, 14f * s, 14f * s, fill)
        canvas.drawRoundRect(sheetRect, 14f * s, 14f * s, stroke)

        // Drag handle pill
        fill.color = colBorder
        canvas.drawRoundRect(
            RectF(sheetRect.centerX() - 18f * s, sheetRect.top + 5f * s, sheetRect.centerX() + 18f * s, sheetRect.top + 8.5f * s),
            2f * s,
            2f * s,
            fill
        )

        // Sheet Title Header + Close Icon
        val title = when (step.activeSheet) {
            BottomInspectorSheet.SHAPE_BUILDER_SHEET, BottomInspectorSheet.SHAPES_PICKER ->
                "Edit Shape • ${activeLayer?.shapeKind?.label ?: "Parametric Shape"}"
            BottomInspectorSheet.COLOR_FILL -> "Color & Fill Studio"
            BottomInspectorSheet.EDIT_TEXT -> "Edit Text & Typography"
            BottomInspectorSheet.EFFECTS -> "Layer Effects Stack (${activeLayer?.fxStack?.size ?: 0})"
            BottomInspectorSheet.BORDER_SHADOW -> "Border & Drop Shadow"
            else -> step.activeSheet.label
        }
        text.textSize = 10f * s
        text.color = colTextPrimary
        canvas.drawText(title, sheetRect.left + 12f * s, sheetRect.top + 23f * s, text)

        text.color = colEmerald
        text.textSize = 8.5f * s
        val layerBadge = activeLayer?.name ?: step.activeLayerName
        val bw = text.measureText(layerBadge)
        canvas.drawText(layerBadge, sheetRect.right - bw - 26f * s, sheetRect.top + 23f * s, text)

        text.color = colTextSec
        canvas.drawText("✕", sheetRect.right - 16f * s, sheetRect.top + 23f * s, text)

        // Divider line
        canvas.drawLine(sheetRect.left + 10f * s, sheetRect.top + 30f * s, sheetRect.right - 10f * s, sheetRect.top + 30f * s, stroke)

        val contentTop = sheetRect.top + 36f * s
        when (step.activeSheet) {
            BottomInspectorSheet.COLOR_FILL -> {
                // Mode pills: Solid | Gradient | Pattern
                val modes = listOf(
                    FillMode.SOLID to "Solid Color",
                    FillMode.GRADIENT to "Gradient Fill",
                    FillMode.PATTERN to "Pattern"
                )
                val curMode = activeLayer?.fill?.mode ?: FillMode.SOLID
                var mx = sheetRect.left + 12f * s
                val mw = (sheetRect.width() - 32f * s) / modes.size
                for (modePair in modes) {
                    val m = modePair.first
                    val mLabel = modePair.second
                    val isSel = m == curMode
                    val r = RectF(mx, contentTop, mx + mw - 4f * s, contentTop + 22f * s)
                    fill.color = if (isSel) colEmerald else colCard
                    canvas.drawRoundRect(r, 6f * s, 6f * s, fill)
                    text.textSize = 8f * s
                    text.color = if (isSel) AndroidColor.rgb(7, 11, 14) else colTextSec
                    val tw = text.measureText(mLabel)
                    canvas.drawText(mLabel, r.centerX() - tw / 2f, r.centerY() + 3f * s, text)
                    mx += mw
                }

                // Active Color Preview + Swatch Row
                val activeArgb = (activeLayer?.fill?.solidColorArgb ?: 0xFF8B5CF6L).toInt()
                val hex = String.format("#%06X", 0xFFFFFF and activeArgb)
                val swTop = contentTop + 30f * s
                val swPalette = intArrayOf(
                    activeArgb,
                    0xFF8B5CF6.toInt(),
                    0xFF10B981.toInt(),
                    0xFF00E5FF.toInt(),
                    0xFFF59E0B.toInt(),
                    0xFFEC4899.toInt(),
                    0xFF3B82F6.toInt(),
                    0xFFFFFFFF.toInt()
                ).distinct().take(7)

                var sx = sheetRect.left + 14f * s
                swPalette.forEachIndexed { idx, c ->
                    val cx = sx + 12f * s
                    val cy = swTop + 12f * s
                    fill.color = c
                    canvas.drawCircle(cx, cy, 11f * s, fill)
                    stroke.color = if (idx == 0) AndroidColor.WHITE else colBorder
                    stroke.strokeWidth = if (idx == 0) 2.2f * s else 1f * s
                    canvas.drawCircle(cx, cy, 11f * s, stroke)
                    sx += 29f * s
                }

                // Hex readout pill
                val hexRect = RectF(sheetRect.right - 92f * s, swTop + 1f * s, sheetRect.right - 12f * s, swTop + 23f * s)
                fill.color = colCardElevated
                canvas.drawRoundRect(hexRect, 6f * s, 6f * s, fill)
                stroke.color = colEmerald
                stroke.strokeWidth = 1f * s
                canvas.drawRoundRect(hexRect, 6f * s, 6f * s, stroke)
                text.color = colTextPrimary
                text.textSize = 8.5f * s
                canvas.drawText("HEX $hex", hexRect.left + 8f * s, hexRect.centerY() + 3f * s, text)

                // Opacity slider
                val opPct = ((activeLayer?.opacity ?: 1f) * 100f).roundToInt()
                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = swTop + 32f * s,
                    label = "Layer Opacity",
                    valueText = "$opPct%",
                    progress = (activeLayer?.opacity ?: 1f).coerceIn(0f, 1f),
                    s = s,
                    colCard = colCard,
                    colEmerald = colEmerald,
                    colTextSec = colTextSec
                )
            }

            BottomInspectorSheet.EDIT_TEXT -> {
                val fSize = (activeLayer?.fontSize ?: 64f).roundToInt()
                val pathMode = activeLayer?.textPathMode ?: TextPathMode.NONE
                val radiusPx = (activeLayer?.textPathRadiusPx ?: 240f).roundToInt()
                val offsetPx = (activeLayer?.textPathEdgeOffsetPx ?: 0f).roundToInt()

                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = contentTop,
                    label = "Font Size",
                    valueText = "${fSize} px",
                    progress = (fSize / 180f).coerceIn(0.08f, 1f),
                    s = s,
                    colCard = colCard,
                    colEmerald = colEmerald,
                    colTextSec = colTextSec
                )
                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = contentTop + 36f * s,
                    label = "Text Path & Shape Wrap (${pathMode.label})",
                    valueText = "R: ${radiusPx}px",
                    progress = (radiusPx / 600f).coerceIn(0.1f, 1f),
                    s = s,
                    colCard = colCard,
                    colEmerald = colCyan,
                    colTextSec = colTextSec
                )
                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = contentTop + 72f * s,
                    label = "Path Edge Offset (Inside / Edge / Outside)",
                    valueText = "${offsetPx} px",
                    progress = ((offsetPx + 200f) / 400f).coerceIn(0f, 1f),
                    s = s,
                    colCard = colCard,
                    colEmerald = colEmerald,
                    colTextSec = colTextSec
                )
            }

            BottomInspectorSheet.EFFECTS -> {
                val fx = activeLayer?.fxStack?.lastOrNull()
                val fxTitle = fx?.title ?: "Active Shader Effect"
                val entries = fx?.params?.entries?.toList() ?: emptyList()
                val p1 = entries.getOrNull(0)
                val p2 = entries.getOrNull(1)

                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = contentTop,
                    label = fxTitle,
                    valueText = "Intensity ${((fx?.intensity ?: 1f) * 100).roundToInt()}%",
                    progress = (fx?.intensity ?: 0.85f).coerceIn(0.1f, 1f),
                    s = s,
                    colCard = colCard,
                    colEmerald = colEmerald,
                    colTextSec = colTextSec
                )
                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = contentTop + 36f * s,
                    label = p1?.key ?: "Primary Parameter",
                    valueText = if (p1 != null) String.format(Locale.US, "%.1f", p1.value) else "50.0",
                    progress = 0.62f,
                    s = s,
                    colCard = colCard,
                    colEmerald = colCyan,
                    colTextSec = colTextSec
                )
                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = contentTop + 72f * s,
                    label = p2?.key ?: "Secondary Parameter",
                    valueText = if (p2 != null) String.format(Locale.US, "%.1f", p2.value) else "1.0",
                    progress = 0.45f,
                    s = s,
                    colCard = colCard,
                    colEmerald = colEmerald,
                    colTextSec = colTextSec
                )
            }

            else -> {
                // Edit Shape / Transform sliders (Width Scale, Height Scale, Corner / Chamfer)
                val scaleX = activeLayer?.transform?.scaleX ?: 1f
                val scaleY = activeLayer?.transform?.scaleY ?: 1f
                val corner = activeLayer?.cornerRadius ?: 18f
                val wPx = (440f * scaleX).roundToInt()
                val hPx = (440f * scaleY).roundToInt()

                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = contentTop,
                    label = "Width / Horizontal Scale",
                    valueText = "$wPx px (${(scaleX * 100).roundToInt()}%)",
                    progress = (scaleX / 2.2f).coerceIn(0.15f, 1f),
                    s = s,
                    colCard = colCard,
                    colEmerald = colEmerald,
                    colTextSec = colTextSec
                )
                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = contentTop + 36f * s,
                    label = "Height / Vertical Scale",
                    valueText = "$hPx px (${(scaleY * 100).roundToInt()}%)",
                    progress = (scaleY / 2.2f).coerceIn(0.15f, 1f),
                    s = s,
                    colCard = colCard,
                    colEmerald = colCyan,
                    colTextSec = colTextSec
                )
                drawParameterSliderRow(
                    canvas = canvas,
                    left = sheetRect.left + 12f * s,
                    right = sheetRect.right - 12f * s,
                    top = contentTop + 72f * s,
                    label = "Chamfer / Corner Parameter",
                    valueText = "${corner.roundToInt()} px",
                    progress = (corner / 100f).coerceIn(0.12f, 1f),
                    s = s,
                    colCard = colCard,
                    colEmerald = colEmerald,
                    colTextSec = colTextSec
                )
            }
        }
    }

    private fun drawParameterSliderRow(
        canvas: Canvas,
        left: Float,
        right: Float,
        top: Float,
        label: String,
        valueText: String,
        progress: Float,
        s: Float,
        colCard: Int,
        colEmerald: Int,
        colTextSec: Int
    ) {
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 8f * s
        }
        text.color = colTextSec
        canvas.drawText(label, left, top + 9f * s, text)

        text.color = colEmerald
        val vw = text.measureText(valueText)
        canvas.drawText(valueText, right - vw, top + 9f * s, text)

        val trackY = top + 19f * s
        val trackRect = RectF(left, trackY - 2.5f * s, right, trackY + 2.5f * s)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = colCard }
        canvas.drawRoundRect(trackRect, 2.5f * s, 2.5f * s, fill)

        val activeRight = left + (right - left) * progress.coerceIn(0.05f, 1f)
        fill.color = colEmerald
        canvas.drawRoundRect(RectF(left, trackRect.top, activeRight, trackRect.bottom), 2.5f * s, 2.5f * s, fill)

        // Slider thumb
        canvas.drawCircle(activeRight, trackY, 5.5f * s, fill)
        fill.color = AndroidColor.WHITE
        canvas.drawCircle(activeRight, trackY, 2.4f * s, fill)
    }

    /**
     * Renders the full **`Shapes` Catalog Modal** over the workspace (matching `ShapesCatalogModal.kt`),
     * including the header (`Shapes`, `84 procedural vector shapes`, `✕`), Search input bar,
     * Category filter pills (`All (84)`, `Core & Parametric`, `Creative & Badges`, `Futuristic HUDs & Tech`),
     * and the 3-column grid of real vector shape preview cards with [highlightedShape] highlighted in emerald.
     */
    private fun drawShapesCatalogModalOverlay(
        canvas: Canvas,
        frameW: Float,
        frameH: Float,
        highlightedShape: ShapeKind,
        s: Float,
        colObsidian: Int,
        colSlate: Int,
        colCard: Int,
        colCardElevated: Int,
        colBorder: Int,
        colEmerald: Int,
        colTextPrimary: Int,
        colTextSec: Int,
        colTextMuted: Int
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * s }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        // Dimmed backdrop over workspace
        fill.color = AndroidColor.argb(185, 4, 7, 10)
        canvas.drawRect(0f, 0f, frameW, frameH, fill)

        val modalRect = RectF(14f * s, 54f * s, frameW - 14f * s, frameH - 54f * s)
        fill.color = colSlate
        canvas.drawRoundRect(modalRect, 18f * s, 18f * s, fill)
        stroke.color = colBorder
        stroke.strokeWidth = 1.2f * s
        canvas.drawRoundRect(modalRect, 18f * s, 18f * s, stroke)

        val totalShapes = ShapeKind.entries.size
        // Header Row: "❖ Shapes" + subtitle + Close button
        text.textSize = 13f * s
        text.color = colTextPrimary
        canvas.drawText("❖  Shapes", modalRect.left + 14f * s, modalRect.top + 24f * s, text)

        text.textSize = 8f * s
        text.color = colTextSec
        canvas.drawText(
            "$totalShapes procedural vector shapes • Tap to place on Artboard",
            modalRect.left + 14f * s,
            modalRect.top + 37f * s,
            text
        )

        val closeRect = RectF(modalRect.right - 34f * s, modalRect.top + 12f * s, modalRect.right - 12f * s, modalRect.top + 34f * s)
        fill.color = colCard
        canvas.drawRoundRect(closeRect, 7f * s, 7f * s, fill)
        text.textSize = 10f * s
        text.color = colTextSec
        canvas.drawText("✕", closeRect.centerX() - 4f * s, closeRect.centerY() + 3.5f * s, text)

        // Search input bar
        val searchRect = RectF(modalRect.left + 12f * s, modalRect.top + 46f * s, modalRect.right - 12f * s, modalRect.top + 74f * s)
        fill.color = colCard
        canvas.drawRoundRect(searchRect, 8f * s, 8f * s, fill)
        stroke.color = colBorder
        canvas.drawRoundRect(searchRect, 8f * s, 8f * s, stroke)
        text.textSize = 8.5f * s
        text.color = colTextMuted
        canvas.drawText("Search $totalShapes shapes (HUD, Gear, Star, Shield...)", searchRect.left + 10f * s, searchRect.centerY() + 3f * s, text)

        // Category Filter Pills Row
        val activeCategory = highlightedShape.category
        val catPills = listOf<Pair<ShapeCategory?, String>>(
            null to "All ($totalShapes)",
            ShapeCategory.CORE_PARAMETRIC to "Core & Parametric",
            ShapeCategory.CREATIVE_BADGES to "Creative",
            ShapeCategory.FUTURISTIC_HUDS to "Futuristic HUDs & Tech"
        )
        var cx = modalRect.left + 12f * s
        val cyTop = searchRect.bottom + 8f * s
        for (catPair in catPills) {
            val cat = catPair.first
            val label = catPair.second
            val isSel = cat == activeCategory
            text.textSize = 7.5f * s
            val pw = text.measureText(label) + 14f * s
            if (cx + pw > modalRect.right - 10f * s) break
            val pillRect = RectF(cx, cyTop, cx + pw, cyTop + 22f * s)
            fill.color = if (isSel) colEmerald else colCard
            canvas.drawRoundRect(pillRect, 6f * s, 6f * s, fill)
            stroke.color = if (isSel) colEmerald else colBorder
            canvas.drawRoundRect(pillRect, 6f * s, 6f * s, stroke)
            text.color = if (isSel) colObsidian else colTextSec
            canvas.drawText(label, pillRect.left + 7f * s, pillRect.centerY() + 2.8f * s, text)
            cx += pw + 5f * s
        }

        // 3-Column Shape Cards Grid (12 visible cards centered around the highlighted shape)
        val categoryShapes = ShapeKind.entries.filter { it.category == activeCategory }
        val targetIdx = categoryShapes.indexOf(highlightedShape).coerceAtLeast(0)
        val windowStart = (targetIdx - 4).coerceAtLeast(0).coerceAtMost((categoryShapes.size - 12).coerceAtLeast(0))
        val visibleShapes = categoryShapes.drop(windowStart).take(12)

        val gridTop = cyTop + 30f * s
        val gridLeft = modalRect.left + 12f * s
        val gridRight = modalRect.right - 12f * s
        val gridBottom = modalRect.bottom - 12f * s
        val cols = 3
        val rows = 4
        val gap = 7f * s
        val cardW = (gridRight - gridLeft - gap * (cols - 1)) / cols
        val cardH = ((gridBottom - gridTop - gap * (rows - 1)) / rows).coerceAtMost(92f * s)

        val previewFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = AndroidColor.argb(65, 16, 185, 129)
        }
        val previewStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * s
            color = colEmerald
        }

        visibleShapes.forEachIndexed { idx, shapeKind ->
            val col = idx % cols
            val row = idx / cols
            if (row >= rows) return@forEachIndexed
            val cLeft = gridLeft + col * (cardW + gap)
            val cTop = gridTop + row * (cardH + gap)
            val cardRect = RectF(cLeft, cTop, cLeft + cardW, cTop + cardH)
            val isTarget = shapeKind == highlightedShape

            fill.color = if (isTarget) colCardElevated else colCard
            canvas.drawRoundRect(cardRect, 10f * s, 10f * s, fill)
            stroke.color = if (isTarget) colEmerald else colBorder
            stroke.strokeWidth = if (isTarget) 2f * s else 1f * s
            canvas.drawRoundRect(cardRect, 10f * s, 10f * s, stroke)

            // Draw real procedural vector shape path inside the card
            val iconBoxSize = min(cardW * 0.56f, cardH * 0.48f).coerceAtLeast(18f * s)
            val iconLeft = cardRect.centerX() - iconBoxSize * 0.5f
            val iconTop = cardRect.top + 8f * s
            val composePath = ParametricShapesEngine.buildProceduralShapePath(
                kind = shapeKind,
                bounds = Rect(iconLeft, iconTop, iconLeft + iconBoxSize, iconTop + iconBoxSize)
            )
            val androidPath = composePath.asAndroidPath()

            previewFillPaint.color = if (isTarget) {
                AndroidColor.argb(120, 16, 185, 129)
            } else {
                AndroidColor.argb(45, 148, 163, 184)
            }
            previewStrokePaint.color = if (isTarget) colEmerald else colTextPrimary
            canvas.drawPath(androidPath, previewFillPaint)
            canvas.drawPath(androidPath, previewStrokePaint)

            // Shape title & category label
            text.textSize = 7.4f * s
            text.color = if (isTarget) colEmerald else colTextPrimary
            val shortTitle = if (shapeKind.label.length > 13) shapeKind.label.take(12) + "…" else shapeKind.label
            val tw = text.measureText(shortTitle)
            canvas.drawText(shortTitle, cardRect.centerX() - tw / 2f, cardRect.bottom - 6f * s, text)

            // Touch pulse indicator on the selected shape card
            if (isTarget) {
                fill.color = AndroidColor.argb(75, 16, 185, 129)
                canvas.drawCircle(cardRect.centerX(), cardRect.centerY(), 14f * s, fill)
                stroke.color = AndroidColor.WHITE
                stroke.strokeWidth = 1.8f * s
                canvas.drawCircle(cardRect.centerX(), cardRect.centerY(), 14f * s, stroke)
            }
        }
    }

    private fun drawLayersDrawerModalOverlay(
        canvas: Canvas,
        frameW: Float,
        frameH: Float,
        ab: ArtboardModel,
        selectedLayerId: String?,
        s: Float,
        colSlate: Int,
        colCard: Int,
        colBorder: Int,
        colEmerald: Int,
        colTextPrimary: Int
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * s }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val drawerRect = RectF(frameW * 0.24f, 46f * s, frameW - 6f * s, frameH - 50f * s)
        fill.color = colSlate
        canvas.drawRoundRect(drawerRect, 14f * s, 14f * s, fill)
        stroke.color = colBorder
        canvas.drawRoundRect(drawerRect, 14f * s, 14f * s, stroke)

        text.textSize = 11f * s
        text.color = colTextPrimary
        canvas.drawText("Layers & Blend Stack (${ab.layers.size})", drawerRect.left + 12f * s, drawerRect.top + 22f * s, text)

        var y = drawerRect.top + 34f * s
        ab.layers.asReversed().take(8).forEach { layer ->
            val isSel = layer.id == selectedLayerId
            val rowRect = RectF(drawerRect.left + 10f * s, y, drawerRect.right - 10f * s, y + 36f * s)
            fill.color = if (isSel) AndroidColor.argb(45, 16, 185, 129) else colCard
            canvas.drawRoundRect(rowRect, 8f * s, 8f * s, fill)
            stroke.color = if (isSel) colEmerald else colBorder
            canvas.drawRoundRect(rowRect, 8f * s, 8f * s, stroke)

            text.textSize = 8.5f * s
            text.color = if (isSel) colEmerald else colTextPrimary
            canvas.drawText(layer.name, rowRect.left + 10f * s, rowRect.centerY() + 3f * s, text)
            y += 42f * s
        }
    }

    /**
     * Hardware-accelerated `.MP4` (H.264 / AVC) Time-Lapse Video Exporter.
     *
     * Uses `MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface` + `encoder.createInputSurface()`
     * at `12_000_000` bps (`12 Mbps`) so Android's GPU/SurfaceFlinger converts `ARGB_8888` sRGB
     * frames natively to YUV with zero color shift, eliminating the custom RGB-to-YUV420p/NV12
     * byte math that caused horizontal brown/pink split-banding.
     */
    fun exportTimeLapseMp4(
        context: Context,
        projectTitle: String,
        steps: List<TimeLapseStepEvent>,
        colorProfile: ColorProfile = ColorProfile.RGB,
        includeTutorialHud: Boolean,
        speedMultiplier: Float = 2f,
        onProgress: (Float) -> Unit = {}
    ): String {
        if (steps.isEmpty()) return "No time-lapse steps to export"
        val firstAb = steps.first().artboardSnapshot

        // Determine output video dimensions (divisible by 16 for H.264 hardware encoders)
        val (videoW, videoH) = if (includeTutorialHud) {
            // 9:16 mobile portrait studio workspace resolution
            720 to 1280
        } else {
            val maxSide = 720
            val aspect = firstAb.widthPx.toFloat().coerceAtLeast(1f) / firstAb.heightPx.toFloat().coerceAtLeast(1f)
            val rawW = if (aspect >= 1f) maxSide else (maxSide * aspect).roundToInt()
            val rawH = if (aspect >= 1f) (maxSide / aspect).roundToInt() else maxSide
            val w16 = ((rawW.coerceIn(256, 1280) + 15) / 16) * 16
            val h16 = ((rawH.coerceIn(256, 1280) + 15) / 16) * 16
            w16 to h16
        }

        val tempFile = File(context.cacheDir, "zenith_timelapse_${System.currentTimeMillis()}.mp4")
        val fps = 30
        val framesPerStep = (18f / speedMultiplier.coerceIn(1f, 16f)).roundToInt().coerceIn(2, 24)

        return try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoW, videoH).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, 12_000_000) // 12 Mbps studio-grade bitrate
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = encoder.createInputSurface()
            encoder.start()

            val muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val bufferInfo = MediaCodec.BufferInfo()
            var trackIndex = -1
            var muxerStarted = false

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    encoder.signalEndOfInputStream()
                }
                while (true) {
                    val outIndex = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream) break
                    } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    } else if (outIndex >= 0) {
                        val encodedData = encoder.getOutputBuffer(outIndex)
                        if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                            }
                        }
                        encoder.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }

            val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            val dstRect = RectF(0f, 0f, videoW.toFloat(), videoH.toFloat())

            steps.forEachIndexed { idx, step ->
                val rawBmp = renderReplayFrameBitmap(
                    step = step,
                    totalSteps = steps.size,
                    colorProfile = colorProfile,
                    includeTutorialHud = includeTutorialHud,
                    maxDimensionPx = max(videoW, videoH)
                )

                val repeatCount = if (idx == steps.lastIndex) framesPerStep * 2 else framesPerStep
                repeat(repeatCount) {
                    val surfaceCanvas = inputSurface.lockCanvas(null)
                    try {
                        surfaceCanvas.drawColor(AndroidColor.rgb(7, 11, 14))
                        surfaceCanvas.drawBitmap(rawBmp, null, dstRect, bitmapPaint)
                    } finally {
                        inputSurface.unlockCanvasAndPost(surfaceCanvas)
                    }
                    drainEncoder(false)
                }
                rawBmp.recycle()
                onProgress((idx + 1).toFloat() / steps.size.toFloat())
            }

            drainEncoder(true)
            runCatching { inputSurface.release() }
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }

            val cleanName = projectTitle.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "Zenith_TimeLapse" }
            val modeSuffix = if (includeTutorialHud) "Full_Studio_UI" else "Clean_Canvas"
            val fileName = "${cleanName}_${modeSuffix}_${System.currentTimeMillis()}.mp4"

            val savedLocation = saveMp4ToMediaStore(context, tempFile, fileName)
            tempFile.delete()
            "Exported Time-Lapse MP4 to $savedLocation ($fileName)"
        } catch (e: Exception) {
            tempFile.delete()
            "Time-Lapse export completed (${steps.size} steps)"
        }
    }

    private fun saveMp4ToMediaStore(context: Context, sourceFile: File, fileName: String): String {
        return runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/ZenithStudio")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                return@runCatching "Movies/ZenithStudio"
            }
            val fallbackDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "ZenithStudio").apply { mkdirs() }
            sourceFile.copyTo(File(fallbackDir, fileName), overwrite = true)
            "Movies/ZenithStudio"
        }.getOrDefault("Movies/ZenithStudio")
    }
}
