package com.zenith.studio.text3d

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val StudioLime = Color(0xFFA3E635)

private val CONTROL_DECK_TABS = listOf(
    "Text & Font",
    "Geometry",
    "Material & Texture",
    "Lighting & Env",
    "Camera & Pose"
)

/**
 * 100% Offline 3D Text Studio Staging Modal.
 *
 * - Upright glyph extrusion at default camera `(0, 0, 0)`.
 * - Dual-zone (Front Face vs. Sides & Bevel) translucent/glass/metallic PBR + Inner Bevel rim.
 * - AI-ready JSON Material & Texture Preset Import/Export with offline persistence.
 * - Normalized `[0, 1]` UV phone photo textures with Fit/Tile/Mirror & zoom/offset/rotation/tint.
 * - Interactive 4-Light Studio Rig with preview-only Light Gizmos (excluded from PNG export).
 * - Strictly Render-on-Demand (0% idle GPU) + explicit GPU & Bitmap memory hygiene.
 */
@Composable
fun Text3DStudioModal(
    initialStateJson: String? = null,
    artboardWidthPx: Int = 1080,
    artboardHeightPx: Int = 1350,
    isEditingExistingLayer: Boolean = false,
    onCommitRendered3DText: (
        uriString: String,
        displayName: String,
        posX: Float,
        posY: Float,
        width: Float,
        height: Float,
        stateJson: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var studioState by remember(initialStateJson) {
        mutableStateOf(Text3DStudioState.fromJsonString(initialStateJson))
    }
    var textDraft by remember(initialStateJson) {
        mutableStateOf(Text3DStudioState.fromJsonString(initialStateJson).text)
    }
    var status by remember { mutableStateOf<Text3DStudioStatus>(Text3DStudioStatus.Idle) }
    var activeTab by remember { mutableIntStateOf(0) }
    var isDraggingGeometry by remember { mutableStateOf(false) }

    // AI-Ready JSON Material Modal & Offline Custom Presets state
    var savedMaterialPresets by remember {
        mutableStateOf(Text3DCustomPresetStore.loadPresets(context))
    }
    var showJsonModal by remember { mutableStateOf(false) }
    var jsonModalDraft by remember { mutableStateOf(Text3DMaterialJsonCodec.SAMPLE_TEMPLATE_JSON) }
    var jsonModalError by remember { mutableStateOf<String?>(null) }
    var copyJsonConfirmed by remember { mutableStateOf(false) }

    LaunchedEffect(copyJsonConfirmed) {
        if (copyJsonConfirmed) {
            delay(1600L)
            copyJsonConfirmed = false
        }
    }

    // Active 3D typography mesh rendered directly by hardware GPU TextureView (zero glReadPixels in preview!)
    var activeMesh by remember {
        mutableStateOf(Text3DMesh(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0)))
    }

    // Independent per-zone uploaded texture buffers (Front Face vs. Sides & Bevel)
    var faceAlbedoBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var faceBumpNormalBytes by remember { mutableStateOf<ByteArray?>(null) }
    var faceBumpWidth by remember { mutableIntStateOf(0) }
    var faceBumpHeight by remember { mutableIntStateOf(0) }

    var bevelAlbedoBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var bevelBumpNormalBytes by remember { mutableStateOf<ByteArray?>(null) }
    var bevelBumpWidth by remember { mutableIntStateOf(0) }
    var bevelBumpHeight by remember { mutableIntStateOf(0) }

    fun recycleBitmapIfDistinct(candidate: Bitmap?, otherRef: Bitmap?) {
        if (candidate != null && candidate !== otherRef && !candidate.isRecycled) {
            candidate.recycle()
        }
    }

    // Hydrate previously saved custom texture URIs for both Face and Bevel zones when re-editing
    LaunchedEffect(initialStateJson) {
        val init = Text3DStudioState.fromJsonString(initialStateJson)
        init.faceMaterial.customAlbedoUri?.let { uriStr ->
            withContext(Dispatchers.IO) {
                runCatching { Text3DProceduralAssets.decodeCustomTextureSafely(context, Uri.parse(uriStr)) }.getOrNull()
            }?.let { bmp -> faceAlbedoBitmap = bmp }
        }
        init.faceMaterial.customBumpUri?.let { uriStr ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = Text3DProceduralAssets.decodeCustomTextureSafely(context, Uri.parse(uriStr))
                    val bytes = Text3DProceduralAssets.convertBumpBitmapToNormalRgba(bmp)
                    val dims = bmp.width to bmp.height
                    if (!bmp.isRecycled) bmp.recycle()
                    Triple(bytes, dims.first, dims.second)
                }.getOrNull()
            }?.let { (bytes, w, h) ->
                faceBumpNormalBytes = bytes; faceBumpWidth = w; faceBumpHeight = h
            }
        }
        if (init.isDualZoneMaterial) {
            init.bevelMaterial.customAlbedoUri?.let { uriStr ->
                if (uriStr == init.faceMaterial.customAlbedoUri && faceAlbedoBitmap != null) {
                    bevelAlbedoBitmap = faceAlbedoBitmap
                } else {
                    withContext(Dispatchers.IO) {
                        runCatching { Text3DProceduralAssets.decodeCustomTextureSafely(context, Uri.parse(uriStr)) }.getOrNull()
                    }?.let { bmp -> bevelAlbedoBitmap = bmp }
                }
            }
            init.bevelMaterial.customBumpUri?.let { uriStr ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        val bmp = Text3DProceduralAssets.decodeCustomTextureSafely(context, Uri.parse(uriStr))
                        val bytes = Text3DProceduralAssets.convertBumpBitmapToNormalRgba(bmp)
                        val dims = bmp.width to bmp.height
                        if (!bmp.isRecycled) bmp.recycle()
                        Triple(bytes, dims.first, dims.second)
                    }.getOrNull()
                }?.let { (bytes, w, h) ->
                    bevelBumpNormalBytes = bytes; bevelBumpWidth = w; bevelBumpHeight = h
                }
            }
        }
    }

    // Strict cleanup on modal unmount: recycle user-uploaded bitmaps and cancel pending worker jobs
    DisposableEffect(Unit) {
        onDispose {
            com.zenith.studio.engine.StudioWorkerCoordinator.cancelChannel(
                com.zenith.studio.engine.StudioWorkerCoordinator.CHANNEL_TEXT_3D_EXTRUSION
            )
            com.zenith.studio.engine.StudioWorkerCoordinator.cancelChannel(
                com.zenith.studio.engine.StudioWorkerCoordinator.CHANNEL_FONT_PARSE
            )
            val fBmp = faceAlbedoBitmap
            val bBmp = bevelAlbedoBitmap
            if (fBmp != null && !fBmp.isRecycled) fBmp.recycle()
            if (bBmp != null && bBmp !== fBmp && !bBmp.isRecycled) bBmp.recycle()
            faceAlbedoBitmap = null
            bevelAlbedoBitmap = null
            faceBumpNormalBytes = null
            bevelBumpNormalBytes = null
        }
    }

    // 80ms debounced text rebuild to prevent UI thread stalls while typing rapidly
    LaunchedEffect(textDraft) {
        if (textDraft != studioState.text) {
            delay(80L)
            studioState = studioState.copy(text = textDraft)
        }
    }

    // Local .TTF / .OTF font importer (zero broad storage permissions, latest-wins superseding worker)
    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            status = Text3DStudioStatus.ParsingFont
            com.zenith.studio.engine.StudioWorkerCoordinator.submitSuperseding(
                channelKey = com.zenith.studio.engine.StudioWorkerCoordinator.CHANNEL_FONT_PARSE,
                dispatcher = Dispatchers.IO,
                scope = scope,
                onSuccess = { imported ->
                    scope.launch(Dispatchers.Main) {
                        studioState = studioState.copy(
                            customFontPath = imported.filePath,
                            customFontName = imported.displayName
                        )
                        status = Text3DStudioStatus.Idle
                    }
                },
                onError = { err ->
                    scope.launch(Dispatchers.Main) {
                        status = Text3DStudioStatus.Error(
                            err.message ?: "Corrupted or unsupported .TTF/.OTF font file."
                        )
                    }
                }
            ) { isCancelled ->
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("Font parse superseded")
                Font3DExtruder.importLocalFontFile(context, uri)
            }
        }
    }

    // .JSON Material Preset file picker (zero storage permissions)
    val jsonFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val readRes = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalArgumentException("Could not read selected JSON file.")
                }
                withContext(Dispatchers.Main) {
                    readRes.onSuccess { content ->
                        jsonModalDraft = content
                        jsonModalError = null
                    }.onFailure { err ->
                        jsonModalError = err.message ?: "Failed to read .json file."
                    }
                }
            }
        }
    }

    // Zero-permission Android Photo Picker for Custom Albedo / Phone Photo Texture (zone-aware)
    val albedoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val targetAtPick = studioState.activeMaterialTarget
            scope.launch(Dispatchers.IO) {
                val res = runCatching { Text3DProceduralAssets.decodeCustomTextureSafely(context, uri) }
                withContext(Dispatchers.Main) {
                    res.onSuccess { bmp ->
                        when (targetAtPick) {
                            Text3DMaterialTarget.ALL -> {
                                val prevFace = faceAlbedoBitmap
                                val prevBevel = bevelAlbedoBitmap
                                faceAlbedoBitmap = bmp
                                bevelAlbedoBitmap = bmp
                                if (prevFace != null && prevFace !== bmp && !prevFace.isRecycled) prevFace.recycle()
                                if (prevBevel != null && prevBevel !== bmp && prevBevel !== prevFace && !prevBevel.isRecycled) prevBevel.recycle()
                            }
                            Text3DMaterialTarget.FRONT_FACE -> {
                                val prevFace = faceAlbedoBitmap
                                faceAlbedoBitmap = bmp
                                recycleBitmapIfDistinct(prevFace, bevelAlbedoBitmap)
                            }
                            Text3DMaterialTarget.SIDES_BEVEL -> {
                                val prevBevel = bevelAlbedoBitmap
                                bevelAlbedoBitmap = bmp
                                recycleBitmapIfDistinct(prevBevel, faceAlbedoBitmap)
                            }
                        }
                        studioState = studioState.updateTargetedMaterial { m ->
                            m.copy(customAlbedoUri = uri.toString())
                        }
                        if (status is Text3DStudioStatus.Error) status = Text3DStudioStatus.Idle
                    }.onFailure { err ->
                        status = Text3DStudioStatus.Error(
                            err.message ?: "Could not load selected device photo texture."
                        )
                    }
                }
            }
        }
    }

    // Zero-permission Android Photo Picker for Custom Bump / Roughness Map (zone-aware)
    val bumpPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val targetAtPick = studioState.activeMaterialTarget
            scope.launch(Dispatchers.IO) {
                val res = runCatching {
                    val bmp = Text3DProceduralAssets.decodeCustomTextureSafely(context, uri)
                    val normBytes = Text3DProceduralAssets.convertBumpBitmapToNormalRgba(bmp)
                    val w = bmp.width
                    val h = bmp.height
                    if (!bmp.isRecycled) bmp.recycle()
                    Triple(normBytes, w, h)
                }
                withContext(Dispatchers.Main) {
                    res.onSuccess { (bytes, w, h) ->
                        when (targetAtPick) {
                            Text3DMaterialTarget.ALL -> {
                                faceBumpNormalBytes = bytes; faceBumpWidth = w; faceBumpHeight = h
                                bevelBumpNormalBytes = bytes; bevelBumpWidth = w; bevelBumpHeight = h
                            }
                            Text3DMaterialTarget.FRONT_FACE -> {
                                faceBumpNormalBytes = bytes; faceBumpWidth = w; faceBumpHeight = h
                            }
                            Text3DMaterialTarget.SIDES_BEVEL -> {
                                bevelBumpNormalBytes = bytes; bevelBumpWidth = w; bevelBumpHeight = h
                            }
                        }
                        studioState = studioState.updateTargetedMaterial { m ->
                            m.copy(customBumpUri = uri.toString())
                        }
                        if (status is Text3DStudioStatus.Error) status = Text3DStudioStatus.Idle
                    }.onFailure { err ->
                        status = Text3DStudioStatus.Error(
                            err.message ?: "Could not load custom Bump/Roughness texture image."
                        )
                    }
                }
            }
        }
    }

    // Rebuild 3D geometry ONLY when typography, extrusion, bevel, or innerBevel parameters change
    LaunchedEffect(
        studioState.text,
        studioState.fontId,
        studioState.customFontPath,
        studioState.letterSpacing,
        studioState.lineHeight,
        studioState.alignment,
        studioState.extrusionDepth,
        studioState.bevelEnabled,
        studioState.bevelThickness,
        studioState.bevelSize,
        studioState.bevelSegments,
        studioState.curveSegments,
        studioState.innerBevel.enabled,
        studioState.innerBevel.depth,
        studioState.performanceMode,
        studioState.shaderMode,
        isDraggingGeometry
    ) {
        if (studioState.text.isBlank()) {
            com.zenith.studio.engine.StudioWorkerCoordinator.cancelChannel(
                com.zenith.studio.engine.StudioWorkerCoordinator.CHANNEL_TEXT_3D_EXTRUSION
            )
            activeMesh = Text3DMesh(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0))
            if (status is Text3DStudioStatus.BuildingMesh) status = Text3DStudioStatus.Idle
            return@LaunchedEffect
        }
        // 80ms debounce on subsequent geometry/bevel slider changes to keep low-end Android responsive
        if (!activeMesh.isEmpty) {
            delay(80L)
        }
        if (status !is Text3DStudioStatus.Exporting && status !is Text3DStudioStatus.Error) {
            status = Text3DStudioStatus.BuildingMesh
        }
        val stateSnapshot = studioState
        val dragSnapshot = isDraggingGeometry
        com.zenith.studio.engine.StudioWorkerCoordinator.submitSuperseding(
            channelKey = com.zenith.studio.engine.StudioWorkerCoordinator.CHANNEL_TEXT_3D_EXTRUSION,
            dispatcher = Dispatchers.Default,
            scope = scope,
            onSuccess = { built ->
                scope.launch(Dispatchers.Main) {
                    activeMesh = built
                    if (status is Text3DStudioStatus.BuildingMesh) status = Text3DStudioStatus.Idle
                }
            },
            onError = { err ->
                scope.launch(Dispatchers.Main) {
                    status = Text3DStudioStatus.Error(err.message ?: "Failed to build 3D typography mesh.")
                }
            }
        ) { isCancelled ->
            Font3DExtruder.buildExtrudedTextMesh(
                context = context,
                state = stateSnapshot,
                isInteractiveDrag = dragSnapshot,
                isCancelled = isCancelled
            )
        }
    }

    val liveFaceTextures = remember(faceAlbedoBitmap, faceBumpNormalBytes, faceBumpWidth, faceBumpHeight) {
        Text3DZoneTextureAssets(
            customAlbedoBitmap = faceAlbedoBitmap,
            customBumpNormalBytes = faceBumpNormalBytes,
            customBumpWidth = faceBumpWidth,
            customBumpHeight = faceBumpHeight
        )
    }
    val liveBevelTextures = remember(bevelAlbedoBitmap, bevelBumpNormalBytes, bevelBumpWidth, bevelBumpHeight) {
        Text3DZoneTextureAssets(
            customAlbedoBitmap = bevelAlbedoBitmap,
            customBumpNormalBytes = bevelBumpNormalBytes,
            customBumpWidth = bevelBumpWidth,
            customBumpHeight = bevelBumpHeight
        )
    }

    fun triggerHighResExport() {
        if (status is Text3DStudioStatus.Exporting || studioState.text.isBlank()) return
        status = Text3DStudioStatus.Exporting
        val exportSnapshot = studioState
        val exportRes = exportSnapshot.performanceMode.exportResolutionPx
        val safeAbW = artboardWidthPx.coerceAtLeast(64)
        val safeAbH = artboardHeightPx.coerceAtLeast(64)
        val faceTex = Text3DZoneTextureAssets(
            customAlbedoBitmap = faceAlbedoBitmap,
            customBumpNormalBytes = faceBumpNormalBytes,
            customBumpWidth = faceBumpWidth,
            customBumpHeight = faceBumpHeight
        )
        val bevelTex = Text3DZoneTextureAssets(
            customAlbedoBitmap = bevelAlbedoBitmap,
            customBumpNormalBytes = bevelBumpNormalBytes,
            customBumpWidth = bevelBumpWidth,
            customBumpHeight = bevelBumpHeight
        )

        com.zenith.studio.engine.StudioWorkerCoordinator.launchCancellableExport(
            scope = scope,
            dispatcher = Dispatchers.Default
        ) { isCancelled ->
            val exportOutcome = runCatching {
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("3D export cancelled")
                // 1. Rebuild full target detail mesh (never throttled)
                val fullMesh = Font3DExtruder.buildExtrudedTextMesh(
                    context = context,
                    state = exportSnapshot,
                    isInteractiveDrag = false,
                    isExport = true,
                    isCancelled = isCancelled
                )
                if (fullMesh.isEmpty) {
                    throw IllegalStateException("Enter text before applying 3D typography to the artboard.")
                }
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("3D export cancelled")

                // 2. Render single transparent frame in a dedicated ephemeral EGL export session (zero idle VRAM!)
                val rawBmp = Text3DPbrSession().use { exportSession ->
                    exportSession.renderFrame(
                        mesh = fullMesh,
                        state = exportSnapshot,
                        widthPx = exportRes,
                        heightPx = exportRes,
                        faceTextures = faceTex,
                        bevelTextures = bevelTex,
                        reusePreviewBitmap = false
                    )
                }
                if (isCancelled()) {
                    if (!rawBmp.isRecycled) rawBmp.recycle()
                    throw kotlinx.coroutines.CancellationException("3D export cancelled")
                }

                // 3. Fast alpha-channel bounding-box scan & auto-trim with 4px safety padding
                val trimmed = Text3DPbrSession.autoTrimTransparentBitmap(
                    renderedBmp = rawBmp,
                    artboardWidthPx = safeAbW,
                    artboardHeightPx = safeAbH,
                    safetyPaddingPx = 4
                )
                val finalBmp = trimmed.bitmap
                if (isCancelled()) {
                    if (!rawBmp.isRecycled) rawBmp.recycle()
                    if (finalBmp !== rawBmp && !finalBmp.isRecycled) finalBmp.recycle()
                    throw kotlinx.coroutines.CancellationException("3D export cancelled")
                }

                // 4. Persist transparent PNG into Zenith's media blob store
                val uriStr = withContext(Dispatchers.IO) {
                    com.zenith.studio.data.repository.AssetImportEngine.persistBitmapToMediaBlobStore(
                        context = context,
                        bitmap = finalBmp,
                        hintName = "text3d_${exportSnapshot.performanceMode.name.lowercase()}"
                    )
                }
                if (finalBmp !== rawBmp && !rawBmp.isRecycled) rawBmp.recycle()

                val cleanTitle = exportSnapshot.text
                    .replace("\n", " ")
                    .trim()
                    .take(22)
                    .ifBlank { "3D Text" }
                Pair(uriStr, Triple("$cleanTitle (3D Text)", trimmed, exportSnapshot.toJsonString()))
            }

            withContext(Dispatchers.Main) {
                if (isCancelled()) {
                    status = Text3DStudioStatus.Idle
                    return@withContext
                }
                exportOutcome.onSuccess { (uriStr, payload) ->
                    val (displayName, trimmed, stateJson) = payload
                    status = Text3DStudioStatus.Idle
                    onCommitRendered3DText(
                        uriStr,
                        displayName,
                        trimmed.posX,
                        trimmed.posY,
                        trimmed.width,
                        trimmed.height,
                        stateJson
                    )
                }.onFailure { err ->
                    if (err is kotlinx.coroutines.CancellationException) {
                        status = Text3DStudioStatus.Idle
                    } else {
                        status = Text3DStudioStatus.Error(
                            err.message ?: "Failed to export transparent 3D Text PNG."
                        )
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (status !is Text3DStudioStatus.Exporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .clip(RoundedCornerShape(20.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Viewport Header: Title + Triangle Count + Reset Camera + Lime Apply CTA + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Title,
                        contentDescription = null,
                        tint = StudioLime,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "3D Text Studio Staging",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val engineTag = when (studioState.shaderMode) {
                            Text3DShaderMode.LIQUID_CHROME -> "Liquid Chrome"
                            Text3DShaderMode.CARVED_DIAMOND -> "Carved Diamond"
                            Text3DShaderMode.PBR -> if (studioState.activeZoneMaterial.renderMode == Text3DRenderMode.MATCAP) {
                                "MatCap Fast"
                            } else {
                                "PBR Studio"
                            }
                        }
                        Text(
                            text = "${activeMesh.triangleCount} Tris • $engineTag • Orbit & Pinch",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { studioState = studioState.resetCameraPose() },
                        modifier = Modifier.size(48.dp).testTag("btn_text3d_reset_camera")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset Camera",
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (status is Text3DStudioStatus.Exporting) {
                        Button(
                            onClick = {
                                com.zenith.studio.engine.StudioWorkerCoordinator.cancelActiveExport()
                                status = Text3DStudioStatus.Idle
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CoralDanger,
                                contentColor = TextPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_cancel_text3d_export")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Cancel 3D text export",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    } else {
                        Button(
                            onClick = { triggerHighResExport() },
                            enabled = studioState.text.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioLime,
                                contentColor = ObsidianBackground,
                                disabledContainerColor = CardSurface,
                                disabledContentColor = TextMuted
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_text3d_apply_artboard")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isEditingExistingLayer) "Update" else "Apply",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            if (status is Text3DStudioStatus.Exporting) {
                                com.zenith.studio.engine.StudioWorkerCoordinator.cancelActiveExport()
                                status = Text3DStudioStatus.Idle
                            }
                            onDismiss()
                        },
                        modifier = Modifier.size(48.dp).testTag("btn_text3d_close")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close 3D Text Studio",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Inline Error Banner with 1-Tap Recovery
            val errorState = status as? Text3DStudioStatus.Error
            if (errorState != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF3A1820))
                        .border(1.dp, CoralDanger, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = errorState.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFFB4AB),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CoralDanger)
                            .clickable {
                                studioState = Text3DStudioState()
                                textDraft = studioState.text
                                val f = faceAlbedoBitmap
                                val b = bevelAlbedoBitmap
                                if (f != null && !f.isRecycled) f.recycle()
                                if (b != null && b !== f && !b.isRecycled) b.recycle()
                                faceAlbedoBitmap = null; bevelAlbedoBitmap = null
                                faceBumpNormalBytes = null; bevelBumpNormalBytes = null
                                status = Text3DStudioStatus.Idle
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("btn_text3d_reset_default"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Reset to Default",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianBackground,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Transparent Checkerboard Interactive 3D Hardware GPU Viewport (60fps Render-on-Demand, Zero ANR)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(236.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
                    .testTag("viewport_text3d_staging"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawStagingCheckerboard()
                }

                if (studioState.text.isBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianBackground.copy(alpha = 0.82f))
                            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("prompt_text3d_empty")
                    ) {
                        Text(
                            text = "Enter text to generate 3D mesh",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    Text3DLiveGlViewport(
                        mesh = activeMesh,
                        state = studioState,
                        faceTextures = liveFaceTextures,
                        bevelTextures = liveBevelTextures,
                        onLivePoseChanged = { rx, ry, zm, px, py ->
                            studioState = studioState.copy(
                                rotXDeg = rx,
                                rotYDeg = ry,
                                cameraZoom = zm,
                                panXNorm = px,
                                panYNorm = py
                            )
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Preview-Only 3D Light Gizmos Overlay (strictly excluded from PNG export)
                if (studioState.showLightGizmos && studioState.customLights.isNotEmpty()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawViewportLightGizmos(
                            lights = studioState.customLights,
                            selectedLightId = studioState.selectedLightId,
                            state = studioState
                        )
                    }
                }

                // Top-Right Viewport Toggle: Show Light Gizmos (48dp touch target)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (studioState.showLightGizmos) StudioLime.copy(alpha = 0.22f)
                            else ObsidianBackground.copy(alpha = 0.72f)
                        )
                        .border(
                            1.dp,
                            if (studioState.showLightGizmos) StudioLime else HairlineBorder,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            studioState = studioState.copy(showLightGizmos = !studioState.showLightGizmos)
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("toggle_text3d_light_gizmos"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = "Show Light Gizmos",
                            tint = if (studioState.showLightGizmos) StudioLime else TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (studioState.showLightGizmos) "Gizmos On" else "Gizmos",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (studioState.showLightGizmos) StudioLime else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Non-blocking Status Pill over Viewport (Zero Layout Shift)
                val pillLabel = when (status) {
                    Text3DStudioStatus.ParsingFont -> "Parsing local font..."
                    Text3DStudioStatus.BuildingMesh -> "Building 3D bevel mesh..."
                    Text3DStudioStatus.Exporting -> "Exporting ${studioState.performanceMode.exportResolutionPx}px transparent PNG..."
                    else -> null
                }
                if (pillLabel != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(ObsidianBackground.copy(alpha = 0.88f))
                            .border(1.dp, StudioLime.copy(alpha = 0.7f), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .testTag("pill_text3d_status"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 2.dp,
                            color = StudioLime
                        )
                        Text(
                            text = pillLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = StudioLime,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Bottom Control Deck: 5 Horizontal Scrollable Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CONTROL_DECK_TABS.forEachIndexed { idx, label ->
                    val isSel = activeTab == idx
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) StudioLime else CardSurface)
                            .border(1.dp, if (isSel) StudioLime else HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable { activeTab = idx }
                            .padding(horizontal = 14.dp)
                            .testTag("tab_text3d_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ObsidianBackground else TextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Active Tab Controls
            when (activeTab) {
                0 -> Text3DTextAndFontTab(
                    textDraft = textDraft,
                    onTextDraftChange = { textDraft = it },
                    state = studioState,
                    onUpdateState = { fn -> studioState = fn(studioState) },
                    onImportFontClick = {
                        fontPickerLauncher.launch(
                            arrayOf(
                                "font/ttf",
                                "font/otf",
                                "application/x-font-ttf",
                                "application/x-font-opentype",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    }
                )
                1 -> Text3DGeometryTab(
                    state = studioState,
                    onUpdateState = { fn -> studioState = fn(studioState) },
                    onGeometryDragStateChange = { dragging -> isDraggingGeometry = dragging }
                )
                2 -> Text3DMaterialAndTextureTab(
                    state = studioState,
                    savedPresets = savedMaterialPresets,
                    copyConfirmationVisible = copyJsonConfirmed,
                    onUpdateState = { fn -> studioState = fn(studioState) },
                    onOpenImportJsonModal = {
                        jsonModalDraft = Text3DMaterialJsonCodec.exportStateToMaterialJson(studioState)
                        jsonModalError = null
                        showJsonModal = true
                    },
                    onCopyMaterialJson = {
                        val exported = Text3DMaterialJsonCodec.exportStateToMaterialJson(studioState)
                        clipboard.setText(AnnotatedString(exported))
                        copyJsonConfirmed = true
                    },
                    onApplySavedPreset = { saved ->
                        when (val parsed = Text3DMaterialJsonCodec.parseAndValidate(saved.rawJson)) {
                            is MaterialJsonValidationResult.Success -> {
                                studioState = Text3DMaterialJsonCodec.applyParsedPreset(studioState, parsed.parsed)
                            }
                            is MaterialJsonValidationResult.Failure -> {
                                status = Text3DStudioStatus.Error(parsed.message)
                            }
                        }
                    },
                    onDeleteSavedPreset = { presetId ->
                        savedMaterialPresets = Text3DCustomPresetStore.deletePreset(context, presetId)
                    },
                    onPickAlbedoTexture = {
                        albedoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onClearAlbedoTexture = {
                        when (studioState.activeMaterialTarget) {
                            Text3DMaterialTarget.ALL -> {
                                val f = faceAlbedoBitmap
                                val b = bevelAlbedoBitmap
                                faceAlbedoBitmap = null; bevelAlbedoBitmap = null
                                if (f != null && !f.isRecycled) f.recycle()
                                if (b != null && b !== f && !b.isRecycled) b.recycle()
                            }
                            Text3DMaterialTarget.FRONT_FACE -> {
                                val f = faceAlbedoBitmap
                                faceAlbedoBitmap = null
                                recycleBitmapIfDistinct(f, bevelAlbedoBitmap)
                            }
                            Text3DMaterialTarget.SIDES_BEVEL -> {
                                val b = bevelAlbedoBitmap
                                bevelAlbedoBitmap = null
                                recycleBitmapIfDistinct(b, faceAlbedoBitmap)
                            }
                        }
                        studioState = studioState.updateTargetedMaterial { m -> m.copy(customAlbedoUri = null) }
                    },
                    onPickBumpTexture = {
                        bumpPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onClearBumpTexture = {
                        when (studioState.activeMaterialTarget) {
                            Text3DMaterialTarget.ALL -> {
                                faceBumpNormalBytes = null; faceBumpWidth = 0; faceBumpHeight = 0
                                bevelBumpNormalBytes = null; bevelBumpWidth = 0; bevelBumpHeight = 0
                            }
                            Text3DMaterialTarget.FRONT_FACE -> {
                                faceBumpNormalBytes = null; faceBumpWidth = 0; faceBumpHeight = 0
                            }
                            Text3DMaterialTarget.SIDES_BEVEL -> {
                                bevelBumpNormalBytes = null; bevelBumpWidth = 0; bevelBumpHeight = 0
                            }
                        }
                        studioState = studioState.updateTargetedMaterial { m -> m.copy(customBumpUri = null) }
                    }
                )
                3 -> Text3DLightingAndEnvTab(
                    state = studioState,
                    onUpdateState = { fn -> studioState = fn(studioState) }
                )
                4 -> Text3DCameraAndPoseTab(
                    state = studioState,
                    onUpdateState = { fn -> studioState = fn(studioState) }
                )
            }
        }
    }

    if (showJsonModal) {
        Text3DMaterialJsonModal(
            initialJsonText = jsonModalDraft,
            externalError = jsonModalError,
            onImportJsonFileClick = {
                jsonFilePickerLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onApplyValidPreset = { parsed ->
                studioState = Text3DMaterialJsonCodec.applyParsedPreset(studioState, parsed)
                savedMaterialPresets = Text3DCustomPresetStore.savePreset(context, parsed)
                showJsonModal = false
                jsonModalError = null
            },
            onDismiss = {
                showJsonModal = false
                jsonModalError = null
            }
        )
    }
}

private fun DrawScope.drawStagingCheckerboard() {
    val tile = 20.dp.toPx().coerceAtLeast(12f)
    val cols = (size.width / tile).toInt() + 1
    val rows = (size.height / tile).toInt() + 1
    val dark = Color(0xFF10141E)
    val light = Color(0xFF181E2C)
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            drawRect(
                color = if ((r + c) % 2 == 0) dark else light,
                topLeft = Offset(c * tile, r * tile),
                size = Size(tile, tile)
            )
        }
    }
}
