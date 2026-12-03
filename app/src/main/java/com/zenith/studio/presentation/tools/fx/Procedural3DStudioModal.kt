package com.zenith.studio.presentation.tools.fx

import android.annotation.SuppressLint
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.CanvasConfig
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.domain.three3d.procedural.CustomControlDef
import com.zenith.studio.domain.three3d.procedural.InternalLightState
import com.zenith.studio.domain.three3d.procedural.MockupSlotConfig
import com.zenith.studio.domain.three3d.procedural.MockupSlotState
import com.zenith.studio.domain.three3d.procedural.MockupSurfaceType
import com.zenith.studio.domain.three3d.procedural.Procedural3DCodeValidator
import com.zenith.studio.domain.three3d.procedural.Procedural3DMockupCompositor
import com.zenith.studio.domain.three3d.procedural.ProceduralCameraState
import com.zenith.studio.domain.three3d.procedural.ProceduralModelLoadState
import com.zenith.studio.domain.three3d.procedural.ProceduralPngScale
import com.zenith.studio.domain.three3d.procedural.ProceduralShadowConfig
import com.zenith.studio.domain.three3d.procedural.StudioEnvironmentPreset
import com.zenith.studio.domain.three3d.procedural.StudioLightRigItem
import com.zenith.studio.domain.three3d.procedural.Zenith3DModelMeta
import com.zenith.studio.domain.three3d.procedural.Zenith3DPromptSkill
import com.zenith.studio.domain.three3d.procedural.ZenithProcedural3DLayerData
import com.zenith.studio.domain.rendering.CanvasRenderContext
import com.zenith.studio.domain.rendering.RenderMode
import com.zenith.studio.presentation.workspace.canvas.CanvasRenderer
import com.zenith.studio.presentation.workspace.components.ThemedSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full Offline Procedural Three.js 3D Model & Universal Mockup Studio Modal.
 * - Runs a single sandboxed WebGL2 WebView (`blockNetworkLoads = true`, `allowFileAccess = false`, `domStorageEnabled = false`).
 * - Pre-validates all code via [Procedural3DCodeValidator.validateZenith3DCode] before WebView execution.
 * - Supports universal multi-surface Mockup Slots (Gallery Photo Picker & Zenith Artboard Layer rasterizer),
 *   custom model controls, PMREM Studio Environments, Hemisphere Light Dome, Object Internal Lights,
 *   Real Shadows, and 1x/2x/4x lossless transparent PNG baking with non-destructive re-edit persistence.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Procedural3DStudioModal(
    artboard: ArtboardModel,
    editingLayerId: String?,
    initialStateJson: String?,
    openCodeDrawerInitially: Boolean = false,
    onDismiss: () -> Unit,
    onRequestImportGlb: () -> Unit = {},
    onStatusNotice: (String) -> Unit = {},
    onCommitRenderedLayer: (
        uriString: String,
        originalSourceUri: String,
        displayName: String,
        posX: Float,
        posY: Float,
        width: Float,
        height: Float,
        procedural3DStateJson: String,
        replaceLayerId: String?
    ) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val restoredState = remember(initialStateJson) {
        ZenithProcedural3DLayerData.fromJsonString(initialStateJson)
    }

    var loadState by remember { mutableStateOf<ProceduralModelLoadState>(ProceduralModelLoadState.Empty) }
    var codeText by remember { mutableStateOf(restoredState?.sourceCode ?: "") }
    var showCodeDrawer by remember { mutableStateOf(openCodeDrawerInitially && restoredState == null) }
    var showPromptSkillModal by remember { mutableStateOf(false) }
    var showSavedPresetsDrawer by remember { mutableStateOf(false) }
    var pickingCanvasLayerForSlotId by remember { mutableStateOf<String?>(null) }
    var pendingGallerySlotId by remember { mutableStateOf<String?>(null) }

    // 0 = Mockup, 1 = Object, 2 = Lighting
    var activeTab by remember { mutableIntStateOf(1) }
    var selectedSlotId by remember { mutableStateOf<String?>(null) }

    var camera by remember { mutableStateOf(restoredState?.camera ?: ProceduralCameraState()) }
    var envPreset by remember { mutableStateOf(restoredState?.environmentPreset ?: StudioEnvironmentPreset.DARK_STUDIO) }
    var envReflection by remember { mutableStateOf(restoredState?.envReflectionIntensity ?: 0.85f) }
    var ambientIntensity by remember { mutableStateOf(restoredState?.ambientIntensity ?: 0.35f) }
    var studioLights by remember { mutableStateOf(restoredState?.studioLights ?: ZenithProcedural3DLayerData.defaultStudioLights()) }
    var internalLights by remember { mutableStateOf<List<InternalLightState>>(emptyList()) }
    var shadowConfig by remember { mutableStateOf(restoredState?.shadow ?: ProceduralShadowConfig()) }
    var mockupSlots by remember { mutableStateOf<List<MockupSlotState>>(emptyList()) }
    var customControls by remember { mutableStateOf<List<CustomControlDef>>(emptyList()) }
    var controlValues by remember { mutableStateOf(restoredState?.customControlValues ?: emptyMap()) }
    var exportScale by remember { mutableStateOf(restoredState?.exportScale ?: ProceduralPngScale.X2) }
    var includeCastShadow by remember { mutableStateOf(restoredState?.includeCastShadow ?: true) }
    var isBakingPng by remember { mutableStateOf(false) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isRuntimeReady by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showPromptSkillModal -> showPromptSkillModal = false
            pickingCanvasLayerForSlotId != null -> pickingCanvasLayerForSlotId = null
            showCodeDrawer -> showCodeDrawer = false
            showSavedPresetsDrawer -> showSavedPresetsDrawer = false
            else -> onDismiss()
        }
    }

    fun pushLightingToRuntime() {
        val wv = webViewRef ?: return
        val payload = JSONObject().apply {
            put("environmentPreset", envPreset.wireValue)
            put("envReflectionIntensity", envReflection.toDouble())
            put("ambientIntensity", ambientIntensity.toDouble())
            put("studioLights", JSONArray().apply { studioLights.forEach { put(it.toJson()) } })
        }
        wv.evaluateJavascript("window.Zenith3DHost && window.Zenith3DHost.updateLighting(${JSONObject.quote(payload.toString())});", null)
    }

    fun pushCameraToRuntime(cam: ProceduralCameraState) {
        val wv = webViewRef ?: return
        wv.evaluateJavascript("window.Zenith3DHost && window.Zenith3DHost.updateCamera(${JSONObject.quote(cam.toJson().toString())});", null)
    }

    fun pushShadowToRuntime(sh: ProceduralShadowConfig) {
        val wv = webViewRef ?: return
        wv.evaluateJavascript("window.Zenith3DHost && window.Zenith3DHost.updateShadows(${JSONObject.quote(sh.toJson().toString())});", null)
    }

    fun applySlotConfigToRuntime(slotId: String, cfg: MockupSlotConfig) {
        val wv = webViewRef ?: return
        wv.evaluateJavascript(
            "window.Zenith3DHost && window.Zenith3DHost.updateMockupSlotConfig(${JSONObject.quote(slotId)}, ${JSONObject.quote(cfg.toJson().toString())});",
            null
        )
    }

    fun applySlotBitmap(slotId: String, bitmap: Bitmap, label: String, uri: String? = null) {
        scope.launch(Dispatchers.IO) {
            val dataUrl = Procedural3DMockupCompositor.bitmapToDataUrl(bitmap, maxDimPx = 1024)
            val dominantSpillHex = Procedural3DMockupCompositor.computeDominantSpillColorHex(bitmap)
            withContext(Dispatchers.Main) {
                mockupSlots = mockupSlots.map { slot ->
                    if (slot.id != slotId) slot else {
                        val updatedCfg = slot.config.copy(
                            imageUri = uri,
                            imageLabel = label,
                            imageDataUrl = dataUrl,
                            spillColorHex = dominantSpillHex
                        )
                        webViewRef?.evaluateJavascript(
                            "window.Zenith3DHost && window.Zenith3DHost.setMockupSlotImage(${JSONObject.quote(slotId)}, ${JSONObject.quote(dataUrl)});",
                            null
                        )
                        applySlotConfigToRuntime(slotId, updatedCfg)
                        slot.copy(config = updatedCfg)
                    }
                }
                internalLights = internalLights.map { il ->
                    if (il.id == "spill_$slotId") il.copy(colorHex = dominantSpillHex) else il
                }
                onStatusNotice("Applied '$label' to mockup slot (Spill tinted $dominantSpillHex)")
            }
        }
    }

    fun buildAndLoadCode(source: String, applySavedState: ZenithProcedural3DLayerData? = null) {
        loadState = ProceduralModelLoadState.Validating
        when (val validation = Procedural3DCodeValidator.validateZenith3DCode(source)) {
            is Procedural3DCodeValidator.CodeValidationResult.Invalid -> {
                loadState = validation.error
                return
            }
            is Procedural3DCodeValidator.CodeValidationResult.Valid -> Unit
        }
        val wv = webViewRef
        if (wv == null || !isRuntimeReady) {
            return
        }
        val jsCall = "window.Zenith3DHost ? window.Zenith3DHost.loadModelCode(${JSONObject.quote(source)}) : ''"
        wv.evaluateJavascript(jsCall) { rawResult ->
            val unquoted = runCatching {
                if (rawResult.isNullOrBlank() || rawResult == "null") ""
                else JSONObject("{\"r\":$rawResult}").optString("r", "")
            }.getOrDefault("")
            val parsed = runCatching { JSONObject(unquoted) }.getOrNull()
            if (parsed == null || !parsed.optBoolean("ok", false)) {
                loadState = ProceduralModelLoadState.SyntaxOrGuardrailError(
                    title = parsed?.optString("title", "Execution Error") ?: "Execution Error",
                    detail = parsed?.optString("detail", "Could not instantiate procedural 3D model.") ?: "Could not instantiate procedural 3D model."
                )
                return@evaluateJavascript
            }

            val metaObj = parsed.optJSONObject("meta")
            val meta = Zenith3DModelMeta(
                name = metaObj?.optString("name", "Procedural 3D Model") ?: "Procedural 3D Model",
                category = metaObj?.optString("category", "Custom") ?: "Custom",
                description = metaObj?.optString("description", "") ?: ""
            )
            val parsedSlots = mutableListOf<MockupSlotState>()
            val slotsArr = parsed.optJSONArray("mockupSlots")
            if (slotsArr != null) {
                for (i in 0 until slotsArr.length()) {
                    val sObj = slotsArr.getJSONObject(i)
                    val sid = sObj.optString("id", "slot_$i")
                    val savedCfg = applySavedState?.mockupSlotConfigs?.get(sid)
                    val cfg = savedCfg ?: MockupSlotConfig.fromJson(sObj.optJSONObject("config"))
                    parsedSlots.add(
                        MockupSlotState(
                            id = sid,
                            label = sObj.optString("label", "Mockup ${i + 1}"),
                            surfaceType = MockupSurfaceType.fromWire(sObj.optString("surfaceType")),
                            aspect = sObj.optDouble("aspect", 16.0 / 9.0).toFloat(),
                            hasSpillLight = sObj.optBoolean("hasSpillLight", false),
                            config = cfg
                        )
                    )
                }
            }

            val parsedControls = mutableListOf<CustomControlDef>()
            val ctrlArr = parsed.optJSONArray("customControls")
            if (ctrlArr != null) {
                for (i in 0 until ctrlArr.length()) {
                    val cObj = ctrlArr.getJSONObject(i)
                    val cid = cObj.optString("id", "ctrl_$i")
                    val clabel = cObj.optString("label", cid)
                    when (cObj.optString("type", "toggle")) {
                        "color" -> parsedControls.add(CustomControlDef.ColorControl(cid, clabel, cObj.optString("value", "#FFFFFF")))
                        "range" -> parsedControls.add(
                            CustomControlDef.RangeControl(
                                cid, clabel,
                                cObj.optDouble("min", 0.0).toFloat(),
                                cObj.optDouble("max", 1.0).toFloat(),
                                cObj.optDouble("value", 0.5).toFloat()
                            )
                        )
                        else -> parsedControls.add(CustomControlDef.ToggleControl(cid, clabel, cObj.optBoolean("value", true)))
                    }
                }
            }

            val parsedLights = mutableListOf<InternalLightState>()
            val lightsArr = parsed.optJSONArray("internalLights")
            if (lightsArr != null) {
                for (i in 0 until lightsArr.length()) {
                    val raw = InternalLightState.fromJson(lightsArr.getJSONObject(i))
                    parsedLights.add(applySavedState?.internalLightOverrides?.get(raw.id) ?: raw)
                }
            }

            mockupSlots = parsedSlots
            selectedSlotId = parsedSlots.firstOrNull()?.id
            customControls = parsedControls
            internalLights = parsedLights
            if (parsedSlots.isNotEmpty()) activeTab = 0 else activeTab = 1
            showCodeDrawer = false
            showSavedPresetsDrawer = false

            loadState = ProceduralModelLoadState.Loaded(
                modelId = parsed.optString("modelId", "m_${System.currentTimeMillis()}"),
                meta = meta,
                triangleCount = parsed.optInt("triangleCount", 0),
                textureCount = parsed.optInt("textureCount", 0),
                mockupSlots = parsedSlots,
                customControls = parsedControls,
                internalLights = parsedLights
            )

            // Re-apply persisted scene state (camera, lighting, shadows, mockup textures, custom controls)
            pushCameraToRuntime(camera)
            pushLightingToRuntime()
            pushShadowToRuntime(shadowConfig)
            parsedLights.forEach { il ->
                wv.evaluateJavascript(
                    "window.Zenith3DHost && window.Zenith3DHost.updateInternalLight(${JSONObject.quote(il.id)}, ${il.enabled}, ${JSONObject.quote(il.colorHex)}, ${il.intensity});",
                    null
                )
            }
            parsedSlots.forEach { slot ->
                if (!slot.config.imageDataUrl.isNullOrBlank()) {
                    wv.evaluateJavascript(
                        "window.Zenith3DHost && window.Zenith3DHost.setMockupSlotImage(${JSONObject.quote(slot.id)}, ${JSONObject.quote(slot.config.imageDataUrl)});",
                        null
                    )
                }
                applySlotConfigToRuntime(slot.id, slot.config)
            }
            applySavedState?.customControlValues?.forEach { (cid, strVal) ->
                val ctrl = parsedControls.firstOrNull { it.id == cid }
                when (ctrl) {
                    is CustomControlDef.ColorControl -> wv.evaluateJavascript("window.Zenith3DHost && window.Zenith3DHost.updateCustomControl(${JSONObject.quote(cid)}, ${JSONObject.quote(strVal)});", null)
                    is CustomControlDef.RangeControl -> strVal.toFloatOrNull()?.let { f ->
                        wv.evaluateJavascript("window.Zenith3DHost && window.Zenith3DHost.updateCustomControl(${JSONObject.quote(cid)}, $f);", null)
                    }
                    is CustomControlDef.ToggleControl -> strVal.toBooleanStrictOrNull()?.let { b ->
                        wv.evaluateJavascript("window.Zenith3DHost && window.Zenith3DHost.updateCustomControl(${JSONObject.quote(cid)}, $b);", null)
                    }
                    null -> Unit
                }
            }
        }
    }

    // Zero-permission Android Photo Picker for Mockup Slot images
    val mockupPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        val slotId = pendingGallerySlotId ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bmp = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
                if (bmp != null) {
                    applySlotBitmap(slotId, bmp, "Gallery Image", uri.toString())
                }
            }
        }
    }

    // Document picker for .js / .z3d.js files
    val jsFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (!text.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        codeText = text
                        showCodeDrawer = true
                        buildAndLoadCode(text)
                    }
                }
            }
        }
    }

    // Auto-restore when re-editing a saved procedural 3D layer
    LaunchedEffect(isRuntimeReady, restoredState) {
        if (isRuntimeReady && restoredState != null && restoredState.sourceCode.isNotBlank() && loadState is ProceduralModelLoadState.Empty) {
            buildAndLoadCode(restoredState.sourceCode, applySavedState = restoredState)
        }
    }

    // Propagate runtime Debug Tier Override & Dev Telemetry state to WebGL2 runtime
    val debugTierOverride by com.zenith.studio.engine.DeviceTierProfiler.debugTierOverride.collectAsStateWithLifecycle()
    val telemetryEnabled by com.zenith.studio.engine.EngineTelemetryStore.isEnabled.collectAsStateWithLifecycle()
    LaunchedEffect(isRuntimeReady, debugTierOverride, telemetryEnabled) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isRuntimeReady) return@LaunchedEffect
        val tierArg = debugTierOverride?.name?.let { JSONObject.quote(it) } ?: "null"
        wv.evaluateJavascript(
            "window.Zenith3DHost && window.Zenith3DHost.setDebugTierOverride($tierArg); window.Zenith3DHost && window.Zenith3DHost.setTelemetryEnabled($telemetryEnabled);",
            null
        )
    }

    // Bridge native Android memory pressure into mounted WebGL2 runtime and dispose GPU buffers on close
    DisposableEffect(Unit) {
        val bridgeKey = "procedural_3d_modal_webgl"
        com.zenith.studio.engine.MemoryPressureCoordinator.registerWebGlPressureBridge(bridgeKey) { level, visibleIds ->
            val wv = webViewRef ?: return@registerWebGlPressureBridge
            val visJson = org.json.JSONArray(visibleIds.toList()).toString()
            wv.post {
                wv.evaluateJavascript(
                    "window.Zenith3DHost && window.Zenith3DHost.onMemoryPressure(${JSONObject.quote(level.name)}, $visJson);",
                    null
                )
            }
        }
        onDispose {
            com.zenith.studio.engine.MemoryPressureCoordinator.unregisterWebGlPressureBridge(bridgeKey)
            webViewRef?.evaluateJavascript(
                "window.Zenith3DHost && (window.Zenith3DHost.disposeProject ? window.Zenith3DHost.disposeProject() : window.Zenith3DHost.disposeCurrentModel());",
                null
            )
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    suspend fun capturePngBitmap(): Bitmap? = suspendCancellableCoroutine { cont ->
        val wv = webViewRef
        if (wv == null) {
            cont.resume(null)
            return@suspendCancellableCoroutine
        }
        wv.evaluateJavascript(
            "window.Zenith3DHost ? window.Zenith3DHost.renderPngDataUrl(${exportScale.maxDimPx}, $includeCastShadow) : ''"
        ) { raw ->
            val dataUrl = runCatching {
                if (raw.isNullOrBlank() || raw == "null") ""
                else JSONObject("{\"d\":$raw}").optString("d", "")
            }.getOrDefault("")
            cont.resume(Procedural3DMockupCompositor.decodePngDataUrl(dataUrl))
        }
    }

    fun buildCurrentSnapshot(modelName: String): ZenithProcedural3DLayerData {
        return ZenithProcedural3DLayerData(
            modelName = modelName,
            sourceCode = codeText,
            camera = camera,
            environmentPreset = envPreset,
            envReflectionIntensity = envReflection,
            ambientIntensity = ambientIntensity,
            studioLights = studioLights,
            internalLightOverrides = internalLights.associateBy { it.id },
            shadow = shadowConfig,
            mockupSlotConfigs = mockupSlots.associate { it.id to it.config },
            customControlValues = controlValues,
            exportScale = exportScale,
            includeCastShadow = includeCastShadow
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground)
                .testTag("modal_procedural_3d_studio")
        ) {
            // Top Title + Source Header Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ElevatedSlate)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ViewInAr, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = (loadState as? ProceduralModelLoadState.Loaded)?.meta?.name ?: "Procedural 3D & Mockup Studio",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = when (val st = loadState) {
                            is ProceduralModelLoadState.Loaded -> "${st.triangleCount} tris • ${st.mockupSlots.size} mockup slot(s) • Offline WebGL2"
                            is ProceduralModelLoadState.Validating -> "Validating & building procedural geometry…"
                            is ProceduralModelLoadState.SyntaxOrGuardrailError -> st.title
                            is ProceduralModelLoadState.Empty -> "Paste AI Three.js code or pick an offline preset"
                        }
                        Text(text = sub, fontSize = 10.5.sp, color = TextMuted)
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).testTag("btn_close_procedural_3d_studio")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close 3D Studio", tint = TextSecondary)
                }
            }

            // Source Header Strip: [Import GLB] | [Import Three.js Code] | [✨ AI Prompt Skill] | [Saved 3D Presets]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardSurface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SourceStripChip(
                    label = "Import GLB",
                    icon = Icons.Default.FileOpen,
                    active = false,
                    accent = TextSecondary,
                    testTag = "strip_import_glb",
                    onClick = {
                        onDismiss()
                        onRequestImportGlb()
                    }
                )
                SourceStripChip(
                    label = "Import Three.js Code",
                    icon = Icons.Default.Code,
                    active = showCodeDrawer,
                    accent = ElectricCyan,
                    testTag = "strip_import_threejs_code",
                    onClick = {
                        showCodeDrawer = !showCodeDrawer
                        showSavedPresetsDrawer = false
                    }
                )
                SourceStripChip(
                    label = "AI Prompt Skill",
                    icon = Icons.Default.AutoAwesome,
                    active = showPromptSkillModal,
                    accent = ZenithEmerald,
                    testTag = "strip_ai_prompt_skill",
                    onClick = { showPromptSkillModal = true }
                )
                SourceStripChip(
                    label = "Saved 3D Presets",
                    icon = Icons.Default.ViewInAr,
                    active = showSavedPresetsDrawer,
                    accent = ElectricCyan,
                    testTag = "strip_saved_3d_presets",
                    onClick = {
                        showSavedPresetsDrawer = !showSavedPresetsDrawer
                        showCodeDrawer = false
                    }
                )
            }

            // Live 3D Viewport (Single Sandboxed Offline WebGL2 Context)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize().testTag("webview_procedural_3d_stage"),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            settings.javaScriptEnabled = true
                            settings.blockNetworkLoads = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.domStorageEnabled = false
                            settings.databaseEnabled = false
                            settings.setSupportZoom(false)
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onCameraChanged(rx: Float, ry: Float, zoom: Float) {
                                        post {
                                            camera = camera.copy(rotXDeg = rx, rotYDeg = ry, zoom = zoom)
                                        }
                                    }

                                    @JavascriptInterface
                                    fun getNativeHardwareSignals(): String {
                                        val sig = com.zenith.studio.engine.DeviceTierProfiler.lastSignals.value
                                        val overrideTier = com.zenith.studio.engine.DeviceTierProfiler.debugTierOverride.value?.name
                                        return JSONObject().apply {
                                            put("totalRamMb", sig.totalRamMb)
                                            put("cpuCores", sig.cpuCores)
                                            put("isLowRamDevice", sig.isLowRamDevice)
                                            put("debugTierOverride", overrideTier ?: JSONObject.NULL)
                                            put("telemetryEnabled", com.zenith.studio.engine.EngineTelemetryStore.isEnabled.value)
                                        }.toString()
                                    }

                                    @JavascriptInterface
                                    fun onWebGlTelemetry(payloadJson: String) {
                                        runCatching {
                                            val obj = JSONObject(payloadJson)
                                            com.zenith.studio.engine.EngineTelemetryStore.recordGpuPass(
                                                frameTimeMs = obj.optDouble("frameTimeMs", 0.0).toFloat(),
                                                drawCalls = obj.optInt("drawCalls", 0),
                                                textures = obj.optInt("textureCount", 0),
                                                geometries = obj.optInt("geometryCount", 0),
                                                jsHeapMb = obj.optDouble("jsHeapMb", 0.0).toFloat(),
                                                rafDelta = obj.optLong("rafDelta", 0L)
                                            )
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onWebGlContextStateChanged(status: String, snapshotId: String) {
                                        post {
                                            when (status) {
                                                "CONTEXT_LOST" -> com.zenith.studio.engine.RenderPipelineController.onContextLost(
                                                    snapshotId.ifBlank { "webgl_stage_primary" }
                                                )
                                                "RECOVERING" -> com.zenith.studio.engine.RenderPipelineController.beginRecovery()
                                                "IDLE" -> {
                                                    com.zenith.studio.engine.RenderPipelineController.completeRecovery()
                                                    com.zenith.studio.engine.RenderPipelineController.markFrameRendered()
                                                }
                                            }
                                        }
                                    }
                                },
                                "ZenithAndroidBridge"
                            )
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                    val urlStr = request?.url?.toString() ?: ""
                                    // Strictly block all external network requests; only allow our bundled local asset html
                                    return if (urlStr.startsWith("https://zenith.local/")) {
                                        null
                                    } else {
                                        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isRuntimeReady = true
                                }
                            }
                            val html = runCatching {
                                ctx.assets.open("zenith_three_runtime.html").bufferedReader().use { it.readText() }
                            }.getOrDefault("<html><body>Runtime asset missing</body></html>")
                            loadDataWithBaseURL("https://zenith.local/", html, "text/html", "UTF-8", null)
                            webViewRef = this
                        }
                    }
                )

                com.zenith.studio.presentation.workspace.components.ViewportContextRecoveryBanner(
                    modifier = Modifier.align(Alignment.TopCenter),
                    onRetryRecovery = {
                        com.zenith.studio.engine.RenderPipelineController.beginRecovery()
                        webViewRef?.evaluateJavascript(
                            "window.Zenith3DHost && window.Zenith3DHost.attemptContextRecovery && window.Zenith3DHost.attemptContextRecovery();",
                            null
                        )
                    }
                )

                // Empty State Onboarding Overlay
                if (loadState is ProceduralModelLoadState.Empty) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ObsidianBackground.copy(alpha = 0.85f))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.ViewInAr, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Offline Procedural Three.js 3D Studio",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Paste AI-generated Three.js code or launch a 1-tap offline mockup model:",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Zenith3DPromptSkill.BUILT_IN_PRESETS.take(2).forEach { preset ->
                                Button(
                                    onClick = {
                                        codeText = preset.sourceCode
                                        buildAndLoadCode(preset.sourceCode)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp).testTag("btn_sample_${preset.id}")
                                ) {
                                    Text(preset.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }

                // Validating Spinner Overlay
                if (loadState is ProceduralModelLoadState.Validating || isBakingPng) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(ObsidianBackground.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(color = ZenithEmerald, modifier = Modifier.size(30.dp))
                            Text(
                                text = if (isBakingPng) "Baking High-Res Transparent PNG…" else "Validating & Building 3D Scene…",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Scrollable Inspector / Code Drawer / Preset Picker Area
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(ElevatedSlate)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Inline Validation / Guardrail Error Card with 1-Tap [Copy Fix Prompt]
                val errState = loadState as? ProceduralModelLoadState.SyntaxOrGuardrailError
                if (errState != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CoralDanger.copy(alpha = 0.14f))
                            .border(1.dp, CoralDanger, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                            .testTag("card_procedural_code_error"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = errState.line?.let { "${errState.title} (Line $it)" } ?: errState.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = CoralDanger,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(text = errState.detail, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        Button(
                            onClick = {
                                val fixPrompt = Procedural3DCodeValidator.formatCopyFixPrompt(errState, codeText)
                                clipboard.setText(AnnotatedString(fixPrompt))
                                onStatusNotice("Copied AI Fix Prompt to clipboard")
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CoralDanger, contentColor = ObsidianBackground),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(48.dp).testTag("btn_copy_fix_prompt")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy Fix Prompt", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                // Saved 3D Presets Drawer (Offline Built-in Models)
                if (showSavedPresetsDrawer) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Built-In Offline 3D Mockup Models", style = MaterialTheme.typography.labelMedium, color = ZenithEmerald, fontWeight = FontWeight.ExtraBold)
                        Zenith3DPromptSkill.BUILT_IN_PRESETS.forEach { preset ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CardSurface)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                                    .clickable {
                                        codeText = preset.sourceCode
                                        buildAndLoadCode(preset.sourceCode)
                                    }
                                    .padding(12.dp)
                                    .testTag("preset_procedural_${preset.id}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(preset.name, style = MaterialTheme.typography.labelLarge, color = TextPrimary, fontWeight = FontWeight.Bold)
                                    Text(preset.subtitle, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                }
                                Text(preset.category, style = MaterialTheme.typography.labelSmall, color = ElectricCyan, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Code Import Drawer
                if (showCodeDrawer) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardSurface)
                            .border(1.dp, ElectricCyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                            .testTag("drawer_paste_threejs_code"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    val pasted = clipboard.getText()?.text.orEmpty()
                                    if (pasted.isNotBlank()) {
                                        codeText = extractJsFromMarkdownFence(pasted)
                                        onStatusNotice("Pasted script from clipboard")
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = TextPrimary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("btn_paste_from_clipboard")
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Paste Clipboard", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    jsFilePicker.launch(arrayOf("application/javascript", "text/javascript", "text/plain", "*/*"))
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ElectricCyan),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("btn_load_js_file")
                            ) {
                                Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Load .js File", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedTextField(
                            value = codeText,
                            onValueChange = { codeText = it },
                            label = { Text("Paste Three.js Code (function createZenithModel(THREE, helpers))", fontSize = 11.sp) },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                            minLines = 6,
                            maxLines = 12,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = HairlineBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("input_paste_threejs_code")
                        )

                        Button(
                            onClick = { buildAndLoadCode(extractJsFromMarkdownFence(codeText)) },
                            colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_validate_and_build_3d")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Validate & Build 3D Model", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                // Loaded Inspector Tabs: [Mockup] | [Object] | [Lighting]
                if (loadState is ProceduralModelLoadState.Loaded) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val tabs = listOf(
                            0 to "Mockup${if (mockupSlots.isNotEmpty()) " (${mockupSlots.size})" else ""}",
                            1 to "Object",
                            2 to "Lighting"
                        )
                        tabs.forEach { (idx, title) ->
                            val isSel = activeTab == idx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) ZenithEmerald else CardSurface)
                                    .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                                    .clickable { activeTab = idx }
                                    .testTag("tab_procedural_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSel) ObsidianBackground else TextPrimary,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    when (activeTab) {
                        0 -> MockupSlotEditorTab(
                            slots = mockupSlots,
                            selectedSlotId = selectedSlotId,
                            onSelectSlot = { selectedSlotId = it },
                            onPickGalleryImage = { sid ->
                                pendingGallerySlotId = sid
                                mockupPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onPickCanvasLayer = { sid -> pickingCanvasLayerForSlotId = sid },
                            onClearSlotImage = { sid ->
                                mockupSlots = mockupSlots.map { slot ->
                                    if (slot.id != sid) slot else slot.copy(config = slot.config.copy(imageUri = null, imageLabel = "", imageDataUrl = null))
                                }
                                webViewRef?.evaluateJavascript(
                                    "window.Zenith3DHost && window.Zenith3DHost.setMockupSlotImage(${JSONObject.quote(sid)}, '');",
                                    null
                                )
                            },
                            onUpdateSlotConfig = { sid, nextCfg ->
                                mockupSlots = mockupSlots.map { if (it.id == sid) it.copy(config = nextCfg) else it }
                                applySlotConfigToRuntime(sid, nextCfg)
                            }
                        )
                        1 -> ObjectAndCameraTab(
                            camera = camera,
                            customControls = customControls,
                            controlValues = controlValues,
                            onCameraChange = { nextCam ->
                                camera = nextCam
                                pushCameraToRuntime(nextCam)
                            },
                            onCustomControlChange = { ctrl, newVal ->
                                controlValues = controlValues + (ctrl.id to newVal.toString())
                                val jsVal = when (newVal) {
                                    is String -> JSONObject.quote(newVal)
                                    is Boolean -> newVal.toString()
                                    is Number -> newVal.toString()
                                    else -> JSONObject.quote(newVal.toString())
                                }
                                webViewRef?.evaluateJavascript(
                                    "window.Zenith3DHost && window.Zenith3DHost.updateCustomControl(${JSONObject.quote(ctrl.id)}, $jsVal);",
                                    null
                                )
                            }
                        )
                        else -> LightingAndShadowsTab(
                            envPreset = envPreset,
                            envReflectionIntensity = envReflection,
                            ambientIntensity = ambientIntensity,
                            studioLights = studioLights,
                            internalLights = internalLights,
                            shadow = shadowConfig,
                            onEnvPresetChange = { envPreset = it; pushLightingToRuntime() },
                            onEnvReflectionChange = { envReflection = it; pushLightingToRuntime() },
                            onAmbientChange = { ambientIntensity = it; pushLightingToRuntime() },
                            onStudioLightsChange = { studioLights = it; pushLightingToRuntime() },
                            onInternalLightChange = { updated ->
                                internalLights = internalLights.map { if (it.id == updated.id) updated else it }
                                webViewRef?.evaluateJavascript(
                                    "window.Zenith3DHost && window.Zenith3DHost.updateInternalLight(${JSONObject.quote(updated.id)}, ${updated.enabled}, ${JSONObject.quote(updated.colorHex)}, ${updated.intensity});",
                                    null
                                )
                            },
                            onShadowChange = { next ->
                                shadowConfig = next
                                pushShadowToRuntime(next)
                            }
                        )
                    }
                }
            }

            // Render PNG & Non-Destructive Commit Footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProceduralPngScale.entries.forEach { sc ->
                            val isSel = exportScale == sc
                            Box(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) ElectricCyan.copy(alpha = 0.22f) else ObsidianBackground)
                                    .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(8.dp))
                                    .clickable { exportScale = sc }
                                    .padding(horizontal = 10.dp)
                                    .testTag("btn_png_scale_${sc.multiplier}x"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(sc.label, fontSize = 11.sp, color = if (isSel) ElectricCyan else TextSecondary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Cast Shadow", fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                        ThemedSwitch(
                            checked = includeCastShadow,
                            onCheckedChange = { includeCastShadow = it },
                            modifier = Modifier.testTag("switch_include_cast_shadow")
                        )
                    }
                }

                val isLoaded = loadState is ProceduralModelLoadState.Loaded
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = isLoaded && !isBakingPng,
                        onClick = {
                            val loaded = loadState as? ProceduralModelLoadState.Loaded ?: return@Button
                            isBakingPng = true
                            scope.launch {
                                val bmp = capturePngBitmap()
                                if (bmp != null) {
                                    val saved = withContext(Dispatchers.IO) {
                                        saveBitmapToGalleryPng(context, bmp, loaded.meta.name)
                                    }
                                    onStatusNotice(if (saved) "Saved Transparent PNG (${bmp.width}x${bmp.height}) to Pictures/ZenithStudio" else "Failed to save PNG")
                                }
                                isBakingPng = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ElectricCyan),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp).testTag("btn_save_transparent_png")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save PNG", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                    }

                    Button(
                        enabled = isLoaded && !isBakingPng,
                        onClick = {
                            val loaded = loadState as? ProceduralModelLoadState.Loaded ?: return@Button
                            isBakingPng = true
                            scope.launch {
                                val bmp = capturePngBitmap()
                                if (bmp != null) {
                                    val baked = withContext(Dispatchers.IO) {
                                        Procedural3DMockupCompositor.trimAndPersistBakedPng(
                                            context = context,
                                            renderedBitmap = bmp,
                                            artboardWidthPx = artboard.widthPx,
                                            artboardHeightPx = artboard.heightPx,
                                            modelName = loaded.meta.name
                                        )
                                    }
                                    val snapshotJson = buildCurrentSnapshot(loaded.meta.name).toJsonString()
                                    onCommitRenderedLayer(
                                        baked.assetPair.previewProxyUri,
                                        baked.assetPair.originalSourceUri,
                                        loaded.meta.name,
                                        baked.targetPosX,
                                        baked.targetPosY,
                                        baked.targetLayerWidth,
                                        baked.targetLayerHeight,
                                        snapshotJson,
                                        editingLayerId
                                    )
                                }
                                isBakingPng = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("btn_commit_procedural_3d_to_artboard")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (editingLayerId != null) "Update 3D Model on Artboard" else "Commit to Artboard",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }

    // AI Prompt Skill Modal
    if (showPromptSkillModal) {
        Ai3dPromptSkillModal(
            onDismiss = { showPromptSkillModal = false },
            onCopiedNotice = onStatusNotice
        )
    }

    // Canvas Layer Picker Dialog for Mockup Slot ("[Use Canvas Layer]")
    val targetLayerSlotId = pickingCanvasLayerForSlotId
    if (targetLayerSlotId != null) {
        CanvasLayerMockupPickerDialog(
            artboard = artboard,
            onDismiss = { pickingCanvasLayerForSlotId = null },
            onSelectLayer = { layer ->
                pickingCanvasLayerForSlotId = null
                scope.launch(Dispatchers.Default) {
                    val bmp = rasterizeSingleLayerOrArtboard(artboard, layer)
                    withContext(Dispatchers.Main) {
                        applySlotBitmap(targetLayerSlotId, bmp, layer?.name ?: "Full Artboard")
                    }
                }
            }
        )
    }
}

@Composable
private fun SourceStripChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accent.copy(alpha = 0.2f) else ObsidianBackground)
            .border(1.dp, if (active) accent else HairlineBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (active) accent else TextSecondary, modifier = Modifier.size(15.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) accent else TextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun CanvasLayerMockupPickerDialog(
    artboard: ArtboardModel,
    onDismiss: () -> Unit,
    onSelectLayer: (LayerModel?) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
                .padding(14.dp)
                .testTag("dialog_mockup_canvas_layer_picker"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Use Zenith Canvas Layer", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.ExtraBold)
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ZenithEmerald.copy(alpha = 0.16f))
                        .border(1.dp, ZenithEmerald, RoundedCornerShape(10.dp))
                        .clickable { onSelectLayer(null) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("btn_mockup_layer_full_artboard"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(16.dp))
                    Text("Entire Active Artboard (${artboard.widthPx}×${artboard.heightPx})", style = MaterialTheme.typography.labelMedium, color = ZenithEmerald, fontWeight = FontWeight.Bold)
                }
                artboard.layers.reversed().forEach { layer ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                            .clickable { onSelectLayer(layer) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(layer.name, style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(layer.kind.name, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }
            }
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = TextSecondary),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Cancel")
            }
        }
    }
}

private fun extractJsFromMarkdownFence(raw: String): String {
    val fenceMatch = Regex("""```(?:js|javascript|mjs)?\s*\n([\s\S]*?)```""", RegexOption.IGNORE_CASE).find(raw)
    return fenceMatch?.groupValues?.getOrNull(1)?.trim() ?: raw.trim()
}

private fun rasterizeSingleLayerOrArtboard(artboard: ArtboardModel, layer: LayerModel?): Bitmap {
    val targetArtboard = if (layer == null) {
        artboard
    } else {
        artboard.copy(layers = listOf(layer.copy(visible = true)))
    }
    val abW = targetArtboard.widthPx.toFloat().coerceAtLeast(1f)
    val abH = targetArtboard.heightPx.toFloat().coerceAtLeast(1f)
    val scale = min(1f, 1024f / maxOf(abW, abH)).coerceIn(0.25f, 1f)
    val w = (abW * scale).roundToInt().coerceAtLeast(16)
    val h = (abH * scale).roundToInt().coerceAtLeast(16)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.TRANSPARENT)
    val composeImg = bmp.asImageBitmap()
    val scope = CanvasDrawScope()
    scope.draw(
        density = Density(1f, 1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(composeImg),
        size = Size(w.toFloat(), h.toFloat())
    ) {
        withTransform({ scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero) }) {
            with(CanvasRenderer) {
                drawArtboard(
                    artboard = targetArtboard,
                    config = CanvasConfig(),
                    renderContext = CanvasRenderContext(mode = RenderMode.PREVIEW, scale = scale),
                    activeScratchpadStroke = null,
                    selectedLayerId = null,
                    isInteracting = false,
                    isLowRamMode = false
                )
            }
        }
    }
    return bmp
}

private fun saveBitmapToGalleryPng(context: android.content.Context, bitmap: Bitmap, title: String): Boolean {
    return runCatching {
        val safeTitle = title.replace(Regex("[^a-zA-Z0-9_-]+"), "_").take(32).ifBlank { "zenith_3d" }
        val fileName = "${safeTitle}_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ZenithStudio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
        true
    }.getOrDefault(false)
}
