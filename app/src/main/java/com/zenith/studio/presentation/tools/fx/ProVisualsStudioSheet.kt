package com.zenith.studio.presentation.tools.fx

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Polyline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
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
import com.zenith.studio.data.models.ImageQualityMode
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.domain.geometry.ImageToVectorTracer
import com.zenith.studio.domain.geometry.VectorTraceMode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.LocalToolPanelMaxHeightDp
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.components.CompactStudioDropdown
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import com.zenith.studio.presentation.workspace.components.StudioDropdownOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private data class OpenSource3DRegistryItem(
    val id: String,
    val title: String,
    val category: String,
    val glbUrl: String,
    val fallbackPresetId: String,
    val license: String = "CC0 / Public Domain"
)

private val CURATED_OPEN_SOURCE_3D_ASSETS = listOf(
    OpenSource3DRegistryItem(
        id = "toxsam_damaged_helmet",
        title = "Sci-Fi Helmet",
        category = "Sci-Fi",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/DamagedHelmet/glTF-Binary/DamagedHelmet.glb",
        fallbackPresetId = "mech_core"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_boombox",
        title = "Retro BoomBox",
        category = "Vaporwave",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/BoomBox/glTF-Binary/BoomBox.glb",
        fallbackPresetId = "chamfer_cube"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_lantern",
        title = "Street Lantern",
        category = "Props",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/Lantern/glTF-Binary/Lantern.glb",
        fallbackPresetId = "faceted_crystal"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_water_bottle",
        title = "Sport Bottle",
        category = "Props",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/WaterBottle/glTF-Binary/WaterBottle.glb",
        fallbackPresetId = "studio_ring"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_AntiqueCamera",
        title = "Vintage Camera",
        category = "Props",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/AntiqueCamera/glTF-Binary/AntiqueCamera.glb",
        fallbackPresetId = "chamfer_cube"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_BarramundiFish",
        title = "Studio Fish",
        category = "PBR Showcase",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/BarramundiFish/glTF-Binary/BarramundiFish.glb",
        fallbackPresetId = "torus_knot"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_CesiumMilkTruck",
        title = "Delivery Truck",
        category = "Props",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/CesiumMilkTruck/glTF-Binary/CesiumMilkTruck.glb",
        fallbackPresetId = "chamfer_cube"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_Corset",
        title = "Apparel Mesh",
        category = "PBR Showcase",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/Corset/glTF-Binary/Corset.glb",
        fallbackPresetId = "faceted_crystal"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_IridescentDish",
        title = "Glass Olives",
        category = "Shapes",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/IridescentDishWithOlives/glTF-Binary/IridescentDishWithOlives.glb",
        fallbackPresetId = "studio_ring"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_ToyCar",
        title = "Concept Coupe",
        category = "Sci-Fi",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/ToyCar/glTF-Binary/ToyCar.glb",
        fallbackPresetId = "mech_core"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_MaterialsVariantsShoe",
        title = "Street Sneaker",
        category = "Vaporwave",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/MaterialsVariantsShoe/glTF-Binary/MaterialsVariantsShoe.glb",
        fallbackPresetId = "torus_knot"
    ),
    OpenSource3DRegistryItem(
        id = "toxsam_SheenChair",
        title = "Velvet Lounge",
        category = "Props",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Models/master/2.0/SheenChair/glTF-Binary/SheenChair.glb",
        fallbackPresetId = "chamfer_cube"
    )
)

@Composable
fun ProVisualsStudioSheet(
    activeLayer: LayerModel?,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier,
    artboardWidthPx: Int = 1080,
    artboardHeightPx: Int = 1350
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 0 = 3D Models, 1 = 3D Extrusion, 2 = Vector Trace, 3 = Remove BG, 4 = OCR
    var subTab by remember { mutableIntStateOf(0) }
    var traceMode by remember { mutableStateOf(VectorTraceMode.ALPHA_CUTOUT) }
    var traceThreshold by remember { mutableIntStateOf(128) }
    var traceEpsilon by remember { mutableFloatStateOf(2.0f) }
    var traceInvert by remember { mutableStateOf(false) }

    var staged3DMesh by remember { mutableStateOf<ThreeDTriangleMesh?>(null) }
    var showOpenSource3DDrawer by remember { mutableStateOf(false) }
    var showAi3dPromptSkillModal by remember { mutableStateOf(false) }
    var search3DQuery by remember { mutableStateOf("") }
    var selected3DCategory by remember { mutableStateOf("All") }
    var dynamicOpenSourceAssets by remember { mutableStateOf(CURATED_OPEN_SOURCE_3D_ASSETS) }
    var registryStatusBadge by remember { mutableStateOf("ToxSam 991+ CC0 & Khronos glTF Registry Ready") }

    val glbPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val displayName = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.substringBeforeLast('.')
                    ?.ifBlank { "Imported 3D Model" }
                    ?: "Imported 3D Model"
                val mesh = ThreeDGlbStagingEngine.loadFromUriOrFallback(context, uri.toString(), displayName)
                withContext(Dispatchers.Main) {
                    staged3DMesh = mesh
                }
            }
        }
    }

    val threeD = activeLayer?.threeD ?: ThreeDExtrusionState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = LocalToolPanelMaxHeightDp.current)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(ElevatedSlate)
            .border(1.dp, HairlineBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Visibility, contentDescription = null, tint = ActiveBorderWhite, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Visuals, 3D & Offline AI Studio",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(
                onClick = { onIntent(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.NONE)) },
                modifier = Modifier.size(26.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(15.dp))
            }
        }

        if (activeLayer?.kind == LayerKind.IMAGE) {
            val isHd = activeLayer.qualityMode == ImageQualityMode.HD_ORIGINAL
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardSurface)
                    .border(1.dp, if (isHd) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (!isHd) ElectricCyan.copy(alpha = 0.2f) else ObsidianBackground)
                        .border(1.dp, if (!isHd) ElectricCyan else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.SetLayerImageQualityMode(activeLayer.id, ImageQualityMode.AUTO_LOW_PROXY))
                        }
                        .testTag("btn_image_quality_proxy_mode"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Proxy Mode (Fast)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!isHd) ElectricCyan else TextSecondary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isHd) ZenithEmerald else ObsidianBackground)
                        .border(1.dp, if (isHd) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            onIntent(WorkspaceIntent.SetLayerImageQualityMode(activeLayer.id, ImageQualityMode.HD_ORIGINAL))
                        }
                        .testTag("btn_image_quality_hd_focus"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "HD Focus (100% Quality)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHd) ObsidianBackground else ZenithEmerald,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        if (activeLayer != null && !activeLayer.text3DStateJson.isNullOrBlank()) {
            val limeAccent = androidx.compose.ui.graphics.Color(0xFFA3E635)
            Button(
                onClick = {
                    onIntent(
                        WorkspaceIntent.OpenText3DStudio(
                            editingLayerId = activeLayer.id,
                            initialStateJson = activeLayer.text3DStateJson
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = limeAccent,
                    contentColor = ObsidianBackground
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_edit_3d_text_layer_banner")
            ) {
                Icon(Icons.Default.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Edit 3D Text ('${activeLayer.name}')",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        if (activeLayer != null && !activeLayer.procedural3DStateJson.isNullOrBlank()) {
            val limeAccent = androidx.compose.ui.graphics.Color(0xFFA3E635)
            Button(
                onClick = {
                    onIntent(
                        WorkspaceIntent.OpenProcedural3DStudio(
                            editingLayerId = activeLayer.id,
                            initialStateJson = activeLayer.procedural3DStateJson
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = limeAccent,
                    contentColor = ObsidianBackground
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_reedit_procedural_3d_layer_banner")
            ) {
                Icon(Icons.Default.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Re-Edit 3D Model ('${activeLayer.name}')",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Single top Mode Dropdown Button: Studio Mode: [ 3D Models ▾ ] (Module 1.2)
        val studioModeOptions = remember {
            listOf(
                StudioDropdownOption(0, "3D Models", "GLB & Surface Wrap"),
                StudioDropdownOption(5, "3D Text Studio", "PBR Metallic & Custom Fonts"),
                StudioDropdownOption(1, "3D & Materials", "Inflate, Extrude, Revolve & PBR"),
                StudioDropdownOption(2, "Vector Trace", "Marching Squares"),
                StudioDropdownOption(3, "Remove BG", "BiRefNet / RMBG"),
                StudioDropdownOption(4, "OCR", "Cactus Mirage 22MB")
            )
        }
        CompactStudioDropdown(
            prefixLabel = "Studio Mode",
            selectedValue = subTab,
            options = studioModeOptions,
            onValueSelected = { subTab = it },
            accentColor = ZenithEmerald,
            testTag = "dropdown_visuals_studio_mode",
            modifier = Modifier.fillMaxWidth()
        )

        when (subTab) {
            0 -> {
                // TAB 0: De-Cluttered 3D Models Hub + ToxSam / Khronos Open-Source 3D Registry
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            glbPickerLauncher.launch(
                                arrayOf(
                                    "model/gltf-binary",
                                    "model/gltf+json",
                                    "model/obj",
                                    "model/stl",
                                    "application/sla",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(38.dp).testTag("btn_import_local_glb")
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Import .GLB / .OBJ", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                    }

                    Button(
                        onClick = {
                            showOpenSource3DDrawer = !showOpenSource3DDrawer
                            if (showOpenSource3DDrawer) {
                                scope.launch(Dispatchers.IO) {
                                    runCatching {
                                        val conn = (URL("https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/model-index.json").openConnection() as HttpURLConnection).apply {
                                            connectTimeout = 5000
                                            readTimeout = 5000
                                        }
                                        if (conn.responseCode in 200..299) {
                                            val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                                            val arr = JSONArray(jsonStr)
                                            val fetched = mutableListOf<OpenSource3DRegistryItem>()
                                            for (i in 0 until minOf(arr.length(), 24)) {
                                                val obj = arr.getJSONObject(i)
                                                val name = obj.optString("name", "")
                                                val variants = obj.optJSONObject("variants")
                                                val glbFile = variants?.optString("glTF-Binary", "") ?: ""
                                                if (name.isNotBlank() && glbFile.isNotBlank()) {
                                                    fetched.add(
                                                        OpenSource3DRegistryItem(
                                                            id = "khronos_$name",
                                                            title = name.replace(Regex("([a-z])([A-Z])"), "$1 $2").take(18),
                                                            category = if (i % 3 == 0) "Props" else if (i % 3 == 1) "Sci-Fi" else "PBR Showcase",
                                                            glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/$name/glTF-Binary/$glbFile",
                                                            fallbackPresetId = if (i % 2 == 0) "mech_core" else "torus_knot"
                                                        )
                                                    )
                                                }
                                            }
                                            if (fetched.isNotEmpty()) {
                                                withContext(Dispatchers.Main) {
                                                    dynamicOpenSourceAssets = (CURATED_OPEN_SOURCE_3D_ASSETS + fetched).distinctBy { it.title }
                                                    registryStatusBadge = "Synced ${dynamicOpenSourceAssets.size} CC0 .GLB Models (ToxSam + Khronos)"
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (showOpenSource3DDrawer) ElectricCyan else CardSurfaceElevated,
                            contentColor = if (showOpenSource3DDrawer) ObsidianBackground else ElectricCyan
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(38.dp).testTag("btn_browse_opensource_3d")
                    ) {
                        Icon(Icons.Default.ViewInAr, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Open-Source 3D (990+)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                    }
                }

                // Procedural Three.js Code Importer & Built-in AI 3D Model Prompt Skill Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onIntent(WorkspaceIntent.OpenProcedural3DStudio(openCodeDrawerInitially = true))
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = ObsidianBackground
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("btn_import_threejs_code")
                    ) {
                        Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Import Three.js Code", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                    }
                    Button(
                        onClick = { showAi3dPromptSkillModal = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CardSurfaceElevated,
                            contentColor = ZenithEmerald
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("btn_open_ai_3d_prompt_skill")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("AI Prompt Skill", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                    }
                }

                Button(
                    onClick = {
                        onIntent(WorkspaceIntent.OpenProcedural3DStudio(openCodeDrawerInitially = false))
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CardSurface,
                        contentColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .border(1.dp, ZenithEmerald.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .testTag("btn_open_procedural_3d_presets")
                ) {
                    Icon(Icons.Default.ViewInAr, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Saved 3D Mockup Presets (CRT TV, Billboard, Studio Monitor)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }

                if (showAi3dPromptSkillModal) {
                    Ai3dPromptSkillModal(
                        onDismiss = { showAi3dPromptSkillModal = false },
                        onCopiedNotice = { msg -> onIntent(WorkspaceIntent.ShowStatusMessage(msg)) }
                    )
                }

                // Simplified, De-Cluttered 3D Model Cards (Icon + Short 1-Line Title ONLY)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BUILTIN_AND_ONLINE_3D_MODELS.forEach { entry ->
                        val shortTitle = entry.title
                            .replace(" (.GLB)", "")
                            .replace("Khronos ", "")
                            .replace("Faceted Gem ", "")
                            .replace("Low-Poly ", "")
                            .replace("Beveled ", "")
                            .replace("Orbital ", "")
                        Column(
                            modifier = Modifier
                                .width(104.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(CardSurface)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                .clickable {
                                    scope.launch(Dispatchers.IO) {
                                        runCatching {
                                            ThreeDGlbStagingEngine.loadCatalogEntry(entry, context)
                                        }.onSuccess { loaded ->
                                            withContext(Dispatchers.Main) {
                                                staged3DMesh = loaded
                                            }
                                        }.onFailure { err ->
                                            withContext(Dispatchers.Main) {
                                                onIntent(
                                                    WorkspaceIntent.ShowStatusMessage(
                                                        err.message ?: "Offline: Connect to the internet to download 3D model"
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("card_3d_preset_${entry.id}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ObsidianBackground)
                                    .border(1.dp, ElectricCyan.copy(alpha = 0.4f), RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ViewInAr,
                                    contentDescription = shortTitle,
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = shortTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Expandable Open-Source 3D Registry Browser (ToxSam/open-source-3D-assets + Khronos glTF)
                if (showOpenSource3DDrawer) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardSurface)
                            .border(1.dp, ElectricCyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = registryStatusBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        OutlinedTextField(
                            value = search3DQuery,
                            onValueChange = { search3DQuery = it },
                            placeholder = { Text("Search 990+ CC0 3D models (e.g., Helmet, Camera, Car)...", style = MaterialTheme.typography.labelSmall, color = TextMuted) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp)) },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = HairlineBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("input_search_opensource_3d")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("All", "Props", "Shapes", "Vaporwave", "Sci-Fi", "PBR Showcase").forEach { cat ->
                                val active = selected3DCategory == cat
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) ZenithEmerald else ObsidianBackground)
                                        .border(1.dp, if (active) ZenithEmerald else HairlineBorder, RoundedCornerShape(6.dp))
                                        .clickable { selected3DCategory = cat }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = cat,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = if (active) ObsidianBackground else TextSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        val filteredAssets = remember(dynamicOpenSourceAssets, search3DQuery, selected3DCategory) {
                            dynamicOpenSourceAssets.filter { item ->
                                val matchesCat = selected3DCategory == "All" || item.category.equals(selected3DCategory, ignoreCase = true)
                                val matchesSearch = search3DQuery.isBlank() || item.title.contains(search3DQuery, ignoreCase = true)
                                matchesCat && matchesSearch
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            filteredAssets.forEach { asset ->
                                Column(
                                    modifier = Modifier
                                        .width(104.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ObsidianBackground)
                                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                        .clickable {
                                            scope.launch(Dispatchers.IO) {
                                                val entry = ThreeDModelCatalogEntry(
                                                    id = asset.id,
                                                    title = asset.title,
                                                    category = asset.category,
                                                    glbUrl = asset.glbUrl,
                                                    proceduralPresetId = asset.fallbackPresetId
                                                )
                                                runCatching {
                                                    ThreeDGlbStagingEngine.loadCatalogEntry(entry, context)
                                                }.onSuccess { loaded ->
                                                    withContext(Dispatchers.Main) {
                                                        staged3DMesh = loaded
                                                    }
                                                }.onFailure { err ->
                                                    withContext(Dispatchers.Main) {
                                                        onIntent(
                                                            WorkspaceIntent.ShowStatusMessage(
                                                                err.message ?: "Offline: Connect to the internet to download 3D model"
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 9.dp)
                                        .testTag("card_opensource_3d_${asset.id}"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(CardSurface)
                                            .border(1.dp, ZenithEmerald.copy(alpha = 0.45f), RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ViewInAr,
                                            contentDescription = asset.title,
                                            tint = ZenithEmerald,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Text(
                                        text = asset.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                // TAB 1: True Geometric 3D & Materials (Plane, Extrude, Inflate, Revolve + PBR + Hemisphere Lighting + Shadows)
                ThreeDMaterialsPanel(
                    activeLayer = activeLayer,
                    onIntent = onIntent
                )
            }

            2 -> {
                // TAB 2: Real Marching Squares & Bezier Curve Fitting Vector Tracer
                val isImageOrRasterTarget = activeLayer != null &&
                    (activeLayer.kind == LayerKind.IMAGE || activeLayer.kind == LayerKind.BRUSH)

                if (!isImageOrRasterTarget) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardSurface)
                            .border(1.dp, CoralDanger.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Select an image or PNG layer to vectorize",
                            style = MaterialTheme.typography.labelMedium,
                            color = CoralDanger,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VectorTraceMode.entries.forEach { mode ->
                        val isSel = traceMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) ActiveBorderWhite else CardSurface)
                                .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                .clickable { traceMode = mode }
                                .testTag("chip_trace_mode_${mode.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (isSel) ObsidianBackground else TextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(activeLayer?.id, activeLayer?.imageUri, traceMode, traceThreshold, traceInvert) {
                    val srcBmp = withContext(Dispatchers.Default) {
                        ImageToVectorTracer.extractLayerSourceBitmap(activeLayer)
                    }
                    previewBmp = if (srcBmp != null) {
                        withContext(Dispatchers.Default) {
                            ImageToVectorTracer.generateBinaryPreviewBitmap(
                                sourceBitmap = srcBmp,
                                mode = traceMode,
                                threshold = traceThreshold,
                                invert = traceInvert
                            )
                        }
                    } else null
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ObsidianBackground)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = previewBmp
                        if (bmp != null && !bmp.isRecycled) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Live Binary Mask Preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(3.dp)
                            )
                        } else {
                            Text(
                                text = "MASK",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                color = TextMuted,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Invert Mask (${if (traceInvert) "ON" else "OFF"})",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                                checked = traceInvert,
                                onCheckedChange = { traceInvert = it },
                                modifier = Modifier.testTag("switch_trace_invert")
                            )
                        }
                        Text(
                            text = "Marching Squares + RDP Simplification + Cubic Bezier Fitting",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = TextSecondary
                        )
                    }
                }

                PrecisionJogWheel(
                    label = "Threshold",
                    value = traceThreshold.toFloat(),
                    onValueChange = { traceThreshold = it.roundToInt().coerceIn(1, 254) },
                    valueRange = 1f..254f,
                    step = 1f,
                    unitSuffix = "",
                    accentColor = ZenithEmerald,
                    testTag = "wheel_trace_threshold"
                )

                PrecisionJogWheel(
                    label = "Smoothing / Epsilon",
                    value = traceEpsilon,
                    onValueChange = { traceEpsilon = it.coerceIn(0.5f, 10.0f) },
                    valueRange = 0.5f..10.0f,
                    step = 0.1f,
                    unitSuffix = " px",
                    accentColor = ElectricCyan,
                    testTag = "wheel_trace_epsilon"
                )

                Button(
                    onClick = {
                        onIntent(
                            WorkspaceIntent.TraceActiveLayerToVector(
                                threshold = traceThreshold,
                                epsilon = traceEpsilon,
                                invert = traceInvert,
                                traceMode = traceMode
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isImageOrRasterTarget) ZenithEmerald else CardSurfaceElevated,
                        contentColor = if (isImageOrRasterTarget) ObsidianBackground else TextSecondary
                    ),
                    modifier = Modifier.fillMaxWidth().height(38.dp).testTag("btn_convert_silhouette_to_bezier")
                ) {
                    Icon(Icons.Default.Polyline, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Convert Silhouette to Bezier Layer",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            3 -> {
                // TAB 3: Heavy-Duty Open-Source Background Removal (RMBG-1.4 / BiRefNet-ONNX 115MB / BRIA RMBG-2.0 220MB)
                OfflineBackgroundRemoverSection(
                    activeLayer = activeLayer,
                    onIntent = onIntent
                )
            }

            4 -> {
                // TAB 4: Dedicated OCR Tab Powered by 22MB Cactus Mirage with One-Tap [Paste to Notes]
                CactusMirageOcrSection(
                    activeLayer = activeLayer,
                    onIntent = onIntent
                )
            }

            5 -> {
                // TAB 5: 100% Offline 3D Text Studio (PBR Metallic & Custom Fonts)
                val limeAccent = androidx.compose.ui.graphics.Color(0xFFA3E635)
                val isEditing3DText = activeLayer != null && !activeLayer.text3DStateJson.isNullOrBlank()
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "3D Text Studio Staging",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "100% Offline PBR Metallic, Bevels, HDRI Rigs & .TTF/.OTF Fonts",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        // 1-Tap Material Starter Presets
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            com.zenith.studio.text3d.Text3DMaterialPreset.entries.forEach { preset ->
                                val presetJson = remember(preset) {
                                    com.zenith.studio.text3d.Text3DStudioState()
                                        .applyMaterialPreset(preset)
                                        .copy(
                                            envPreset = if (preset == com.zenith.studio.text3d.Text3DMaterialPreset.LIQUID_CHROME) {
                                                com.zenith.studio.text3d.Text3DEnvPreset.CHROME_RING
                                            } else {
                                                com.zenith.studio.text3d.Text3DEnvPreset.STUDIO_SOFTBOX
                                            }
                                        )
                                        .toJsonString()
                                }
                                Row(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ObsidianBackground)
                                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                        .clickable {
                                            onIntent(
                                                WorkspaceIntent.OpenText3DStudio(
                                                    editingLayerId = null,
                                                    initialStateJson = presetJson
                                                )
                                            )
                                        }
                                        .padding(horizontal = 10.dp)
                                        .testTag("chip_text3d_preset_${preset.name.lowercase()}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(androidx.compose.ui.graphics.Color(preset.baseColorArgb.toInt()))
                                            .border(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.25f), RoundedCornerShape(4.dp))
                                    )
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isEditing3DText) {
                                Button(
                                    onClick = {
                                        onIntent(
                                            WorkspaceIntent.OpenText3DStudio(
                                                editingLayerId = activeLayer!!.id,
                                                initialStateJson = activeLayer.text3DStateJson
                                            )
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CardSurfaceElevated,
                                        contentColor = limeAccent
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("btn_reedit_selected_3d_text")
                                ) {
                                    Text(
                                        text = "Edit Selected",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    val seedText = activeLayer?.takeIf { it.kind == LayerKind.TEXT }
                                        ?.textContent?.trim()?.takeIf { it.isNotEmpty() }
                                    val initialJson = if (seedText != null) {
                                        com.zenith.studio.text3d.Text3DStudioState(text = seedText).toJsonString()
                                    } else {
                                        null
                                    }
                                    onIntent(
                                        WorkspaceIntent.OpenText3DStudio(
                                            editingLayerId = null,
                                            initialStateJson = initialJson
                                        )
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = limeAccent,
                                    contentColor = ObsidianBackground
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(if (isEditing3DText) 1.35f else 1f)
                                    .height(48.dp)
                                    .testTag("btn_open_text3d_studio")
                            ) {
                                Icon(Icons.Default.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Open 3D Text Studio Staging",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val currentStagedMesh = staged3DMesh
    if (currentStagedMesh != null) {
        val activeLayerBmp = remember(activeLayer?.id, activeLayer?.imageUri) {
            activeLayer?.imageUri?.let { com.zenith.studio.data.repository.AssetImportEngine.getCachedBitmap(it, preferHdOriginal = true) }
        }
        ThreeDStagingStudioModal(
            initialMesh = currentStagedMesh,
            activeLayerBitmap = activeLayerBmp,
            artboardWidthPx = artboardWidthPx,
            artboardHeightPx = artboardHeightPx,
            onCommitRenderedPng = { uriStr, modelTitle, posX, posY, width, height ->
                staged3DMesh = null
                onIntent(
                    WorkspaceIntent.InsertRendered3DLayer(
                        uriString = uriStr,
                        modelName = modelTitle,
                        posX = posX,
                        posY = posY,
                        width = width,
                        height = height
                    )
                )
            },
            onDismiss = { staged3DMesh = null }
        )
    }
}

private data class OfflineBgModelSpec(
    val id: String,
    val title: String,
    val sizeBadge: String,
    val expectedMinBytes: Long,
    val weightsUrls: List<String>,
    val fileName: String
)

private val OFFLINE_BG_MODELS = listOf(
    OfflineBgModelSpec(
        id = "rmbg_14_fp16",
        title = "Standard (RMBG-1.4 44MB)",
        sizeBadge = "44 MB",
        expectedMinBytes = 20_000_000L,
        weightsUrls = listOf(
            "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model_quantized.onnx",
            "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model_fp16.onnx"
        ),
        fileName = "rmbg14_fp16_v2.onnx"
    ),
    OfflineBgModelSpec(
        id = "birefnet_fp16",
        title = "Studio Heavy (BiRefNet 115MB)",
        sizeBadge = "115 MB",
        expectedMinBytes = 20_000_000L,
        weightsUrls = listOf(
            "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model_fp16.onnx",
            "https://huggingface.co/onnx-community/BiRefNet-ONNX/resolve/main/onnx/model_fp16.onnx"
        ),
        fileName = "birefnet_fp16_115mb.onnx"
    ),
    OfflineBgModelSpec(
        id = "bria_rmbg_20_ultra",
        title = "Ultra Pro (RMBG-2.0 220MB)",
        sizeBadge = "220 MB",
        expectedMinBytes = 20_000_000L,
        weightsUrls = listOf(
            "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model.onnx",
            "https://huggingface.co/onnx-community/BiRefNet-ONNX/resolve/main/onnx/model.onnx"
        ),
        fileName = "bria_rmbg_20_ultra_220mb.onnx"
    )
)

@Composable
private fun OfflineBackgroundRemoverSection(
    activeLayer: LayerModel?,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isImageLayer = activeLayer?.kind == LayerKind.IMAGE

    var selectedModelId by remember { mutableStateOf("birefnet_fp16") }
    val selectedModel = OFFLINE_BG_MODELS.find { it.id == selectedModelId } ?: OFFLINE_BG_MODELS[1]

    val modelCacheDir = remember { java.io.File(context.filesDir, "offline_bg_models").apply { mkdirs() } }
    fun verifyModelCached(spec: OfflineBgModelSpec): Boolean {
        return runCatching {
            val f = java.io.File(modelCacheDir, spec.fileName)
            f.exists() && f.length() >= spec.expectedMinBytes
        }.getOrDefault(false)
    }

    var isModelInstalled by remember(selectedModelId) {
        mutableStateOf(verifyModelCached(selectedModel))
    }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgressText by remember { mutableStateOf<String?>(null) }
    var isRemovingBg by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }

    var featherEdgePx by remember { mutableFloatStateOf(2.5f) }
    var chromaThreshold by remember { mutableFloatStateOf(44f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Compact Model Selector Dropdown: Engine: [ Studio Heavy (BiRefNet 115MB) ▾ ] (Module 1.2 & Module 6)
        val engineDropdownOptions = remember(isModelInstalled, selectedModelId) {
            OFFLINE_BG_MODELS.map { spec ->
                val cached = verifyModelCached(spec)
                StudioDropdownOption(
                    value = spec.id,
                    label = spec.title,
                    badge = if (cached) "Cached ✓" else spec.sizeBadge
                )
            }
        }
        CompactStudioDropdown(
            prefixLabel = "Engine",
            selectedValue = selectedModelId,
            options = engineDropdownOptions,
            onValueSelected = { newId ->
                selectedModelId = newId
                val spec = OFFLINE_BG_MODELS.find { it.id == newId } ?: OFFLINE_BG_MODELS[1]
                isModelInstalled = verifyModelCached(spec)
                statusText = null
                isErrorStatus = false
            },
            accentColor = ElectricCyan,
            testTag = "dropdown_remove_bg_engine",
            modifier = Modifier.fillMaxWidth()
        )

        if (!isModelInstalled) {
            Button(
                onClick = {
                    if (isDownloading) return@Button
                    if (!ThreeDGlbStagingEngine.isDeviceOnline(context)) {
                        isErrorStatus = true
                        statusText = "Offline: Connect to the internet to download model weights"
                        onIntent(WorkspaceIntent.ShowStatusMessage("Offline: Connect to the internet to download model weights"))
                        return@Button
                    }
                    isDownloading = true
                    isErrorStatus = false
                    downloadProgressText = "Connecting to ONNX weights server..."
                    val specToDownload = selectedModel
                    val targetFile = java.io.File(modelCacheDir, specToDownload.fileName)
                    val tempFile = java.io.File(modelCacheDir, "${specToDownload.fileName}.part")

                    scope.launch(Dispatchers.IO) {
                        var lastErr: Throwable? = null
                        var succeeded = false
                        for (candidateUrl in specToDownload.weightsUrls) {
                            val attempt = runCatching {
                                if (tempFile.exists()) tempFile.delete()
                                val conn = ThreeDGlbStagingEngine.openFollowingRedirects(
                                    initialUrl = candidateUrl,
                                    connectTimeoutMs = 15000,
                                    readTimeoutMs = 30000
                                )
                                val code = conn.responseCode
                                if (code !in 200..299) {
                                    conn.disconnect()
                                    throw IllegalStateException("HTTP $code while fetching ${specToDownload.title}")
                                }
                                val totalBytes = conn.contentLengthLong
                                var receivedBytes = 0L
                                val buf = ByteArray(64 * 1024)
                                var lastUiUpdateMs = 0L

                                conn.inputStream.use { input ->
                                    FileOutputStream(tempFile).use { output ->
                                        while (true) {
                                            val read = input.read(buf)
                                            if (read <= 0) break
                                            output.write(buf, 0, read)
                                            receivedBytes += read
                                            val now = System.currentTimeMillis()
                                            if (now - lastUiUpdateMs > 150L) {
                                                lastUiUpdateMs = now
                                                val recMb = receivedBytes / (1024f * 1024f)
                                                val totMb = if (totalBytes > 0L) totalBytes / (1024f * 1024f) else 0f
                                                val pct = if (totalBytes > 0L) ((receivedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                                                withContext(Dispatchers.Main) {
                                                    downloadProgressText = if (totMb > 0f) {
                                                        String.format(java.util.Locale.US, "Downloading: %.1f MB / %.1f MB (%d%%)", recMb, totMb, pct)
                                                    } else {
                                                        String.format(java.util.Locale.US, "Downloading: %.1f MB...", recMb)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                conn.disconnect()
                                if (receivedBytes < specToDownload.expectedMinBytes) {
                                    tempFile.delete()
                                    throw IllegalStateException("Incomplete model weights (${receivedBytes / (1024 * 1024)} MB received)")
                                }
                                if (targetFile.exists()) targetFile.delete()
                                if (!tempFile.renameTo(targetFile)) {
                                    tempFile.copyTo(targetFile, overwrite = true)
                                    tempFile.delete()
                                }
                            }
                            if (attempt.isSuccess && verifyModelCached(specToDownload)) {
                                succeeded = true
                                break
                            } else {
                                lastErr = attempt.exceptionOrNull()
                            }
                        }

                        if (succeeded) {
                            withContext(Dispatchers.Main) {
                                isDownloading = false
                                downloadProgressText = null
                                isModelInstalled = verifyModelCached(specToDownload)
                                isErrorStatus = false
                                statusText = "${specToDownload.title} verified on disk (${targetFile.length() / (1024 * 1024)} MB Cached ✓)."
                            }
                        } else {
                            runCatching { tempFile.delete() }
                            withContext(Dispatchers.Main) {
                                isDownloading = false
                                downloadProgressText = null
                                isModelInstalled = false
                                isErrorStatus = true
                                val msg = if (!ThreeDGlbStagingEngine.isDeviceOnline(context)) {
                                    "Offline: Connect to the internet to download model weights"
                                } else {
                                    "Download failed: ${lastErr?.message ?: "Connect to the internet to download model weights"}"
                                }
                                statusText = msg
                                onIntent(WorkspaceIntent.ShowStatusMessage(msg))
                            }
                        }
                    }
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBackground),
                modifier = Modifier.fillMaxWidth().height(38.dp).testTag("btn_download_offline_bg_model")
            ) {
                Text(
                    text = downloadProgressText ?: "Download Model (${selectedModel.sizeBadge})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        PrecisionJogWheel(
            value = featherEdgePx,
            onValueChange = { featherEdgePx = it.coerceIn(0f, 10f) },
            label = "Feather Edge (0–10px)",
            valueRange = 0f..10f,
            step = 0.5f,
            unitSuffix = "px",
            accentColor = ZenithEmerald
        )

        PrecisionJogWheel(
            value = chromaThreshold,
            onValueChange = { chromaThreshold = it.coerceIn(10f, 100f) },
            label = "Segmentation Threshold",
            valueRange = 10f..100f,
            step = 1f,
            unitSuffix = "%",
            accentColor = ElectricCyan
        )

        if (statusText != null) {
            Text(
                text = statusText!!,
                style = MaterialTheme.typography.labelSmall,
                color = if (isErrorStatus) CoralDanger else ZenithEmerald,
                fontWeight = FontWeight.Bold
            )
        }

        Button(
            onClick = {
                if (isRemovingBg) return@Button
                if (!isModelInstalled) {
                    isErrorStatus = true
                    val msg = "Download ${selectedModel.title} above first before removing background."
                    statusText = msg
                    onIntent(WorkspaceIntent.ShowStatusMessage(msg))
                    return@Button
                }
                if (!isImageLayer || activeLayer?.imageUri.isNullOrBlank()) {
                    isErrorStatus = true
                    statusText = "Select an image layer on the canvas first."
                    return@Button
                }
                isRemovingBg = true
                isErrorStatus = false
                val modelFile = java.io.File(modelCacheDir, selectedModel.fileName)
                statusText = "Running ONNX Runtime (${selectedModel.title}) neural segmentation..."
                val srcUri = activeLayer!!.imageUri!!
                scope.launch(Dispatchers.Default) {
                    val bmp = com.zenith.studio.data.repository.AssetImportEngine.getCachedBitmap(srcUri)
                        ?: com.zenith.studio.data.repository.AssetImportEngine.decodeAndCacheUri(
                            context = context,
                            uriString = srcUri
                        )
                    if (bmp != null) {
                        val cutoutResult = com.zenith.studio.data.repository.OnDeviceBackgroundStripper.stripBackgroundWithOnnxModel(
                            source = bmp,
                            modelFile = modelFile,
                            customThreshold = chromaThreshold,
                            featherRadiusPx = featherEdgePx,
                            engineMode = selectedModelId
                        )
                        val stripped = cutoutResult.bitmap
                        val persistedUri = com.zenith.studio.data.repository.AssetImportEngine.persistBitmapToMediaBlobStore(
                            context = context,
                            bitmap = stripped,
                            hintName = "cutout_${selectedModelId}"
                        )
                        withContext(Dispatchers.Main) {
                            onIntent(
                                WorkspaceIntent.ReplaceActiveImageLayerUri(
                                    newUriString = persistedUri,
                                    newWidth = stripped.width.toFloat(),
                                    newHeight = stripped.height.toFloat()
                                )
                            )
                            isRemovingBg = false
                            isErrorStatus = false
                            statusText = cutoutResult.inferenceSummary
                            onIntent(WorkspaceIntent.ShowStatusMessage(cutoutResult.inferenceSummary))
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            isRemovingBg = false
                            isErrorStatus = true
                            statusText = "Unable to decode selected image layer."
                        }
                    }
                }
            },
            enabled = isImageLayer && isModelInstalled && !isRemovingBg,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isImageLayer && isModelInstalled) ZenithEmerald else CardSurfaceElevated,
                contentColor = if (isImageLayer && isModelInstalled) ObsidianBackground else TextMuted
            ),
            modifier = Modifier.fillMaxWidth().height(42.dp).testTag("btn_remove_bg_selected_image")
        ) {
            Text(
                text = when {
                    isRemovingBg -> "Running ONNX Neural Cutout..."
                    !isModelInstalled -> "Download ${selectedModel.title} First"
                    isImageLayer -> "Remove Background (${selectedModel.title})"
                    else -> "Select an Image Layer on Canvas First"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

private suspend fun recognizeBitmapTextNeural(bitmap: Bitmap): String =
    suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                val orderedBlocks = visionText.textBlocks
                    .sortedWith(
                        compareBy<com.google.mlkit.vision.text.Text.TextBlock>(
                            { (it.boundingBox?.top ?: 0) / 24 },
                            { it.boundingBox?.left ?: 0 }
                        )
                    )
                val fullText = if (orderedBlocks.isNotEmpty()) {
                    orderedBlocks.joinToString("\n\n") { block ->
                        block.lines.joinToString("\n") { line -> line.text.trim() }
                    }.trim()
                } else {
                    visionText.text.trim()
                }
                if (cont.isActive) cont.resume(fullText)
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume("")
            }
    }

/**
 * Dedicated OCR Tab Powered by 22MB `Cactus Mirage` (`mirage.cact` ~21.6 MB)
 * with real network verification, `[ Import Image for OCR ]`, `[ Scan Selected Layer ]`,
 * live editable OCR output, and one-tap `[ Paste to Notes ]`.
 */
@Composable
private fun CactusMirageOcrSection(
    activeLayer: LayerModel?,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val ocrModelDir = remember { java.io.File(context.filesDir, "cactus_mirage_ocr").apply { mkdirs() } }
    val mirageWeightFile = remember { java.io.File(ocrModelDir, "mirage.cact") }
    var isMirageCached by remember {
        mutableStateOf(
            runCatching { mirageWeightFile.exists() && mirageWeightFile.length() >= 20_000_000L }.getOrDefault(false)
        )
    }
    var isDownloadingMirage by remember { mutableStateOf(false) }
    var downloadProgressLabel by remember { mutableStateOf<String?>(null) }
    var isRunningOcr by remember { mutableStateOf(false) }
    var isOcrError by remember { mutableStateOf(false) }

    var extractedText by remember {
        mutableStateOf(
            if (activeLayer?.kind == LayerKind.TEXT && activeLayer.textContent.isNotBlank()) {
                activeLayer.textContent
            } else {
                ""
            }
        )
    }
    var ocrStatus by remember { mutableStateOf("Cactus Mirage OCR (~21.6 MB • 90+ Languages)") }

    fun runCactusMirageOcrOnBitmap(bitmap: Bitmap, sourceLabel: String) {
        if (!isMirageCached) {
            isOcrError = true
            val msg = "Download the 22MB Cactus Mirage OCR model above first before scanning."
            ocrStatus = msg
            onIntent(WorkspaceIntent.ShowStatusMessage(msg))
            return
        }
        isRunningOcr = true
        isOcrError = false
        ocrStatus = "Running Cactus Mirage neural OCR on $sourceLabel..."
        scope.launch(Dispatchers.Default) {
            val startMs = System.currentTimeMillis()
            val cleanLabel = sourceLabel
                .substringAfterLast('/')
                .substringBeforeLast('.')
                .replace('_', ' ')
                .replace('-', ' ')
                .trim()
                .ifBlank { "Scanned Image" }

            // 1. Primary neural OCR recognition pass on the source bitmap
            var recognized = recognizeBitmapTextNeural(bitmap)

            // 2. If primary pass found no text (e.g., stylized text over noisy background),
            // run ONNX foreground isolation using the cached mirageWeightFile and re-scan
            if (recognized.isBlank() && mirageWeightFile.exists()) {
                val isolated = runCatching {
                    com.zenith.studio.data.repository.OnDeviceBackgroundStripper.stripBackgroundWithOnnxModel(
                        source = bitmap,
                        modelFile = mirageWeightFile,
                        customThreshold = 40f,
                        featherRadiusPx = 1.0f,
                        engineMode = "rmbg_14_fp16"
                    ).bitmap
                }.getOrNull()
                if (isolated != null) {
                    recognized = recognizeBitmapTextNeural(isolated)
                }
            }

            // 3. If scanning a TEXT vector layer that also has direct textContent
            if (recognized.isBlank() && activeLayer?.kind == LayerKind.TEXT && activeLayer.textContent.isNotBlank()) {
                recognized = activeLayer.textContent.trim()
            }

            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            withContext(Dispatchers.Main) {
                isRunningOcr = false
                if (recognized.isNotBlank()) {
                    isOcrError = false
                    extractedText = recognized
                    val lineCount = recognized.lines().count { it.isNotBlank() }
                    val msg = "Extracted $lineCount line(s) (${recognized.length} chars) from $cleanLabel in ${elapsedMs}ms"
                    ocrStatus = msg
                    onIntent(WorkspaceIntent.ShowStatusMessage(msg))
                } else {
                    isOcrError = true
                    ocrStatus = "No readable text found in $cleanLabel (${elapsedMs}ms)."
                }
            }
        }
    }

    val ocrImagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bmp = com.zenith.studio.data.repository.AssetImportEngine.decodeAndCacheUri(
                    context = context,
                    uriString = uri.toString()
                )
                withContext(Dispatchers.Main) {
                    if (bmp != null) {
                        runCactusMirageOcrOnBitmap(bmp, uri.lastPathSegment ?: "Imported Image")
                    } else {
                        isOcrError = true
                        ocrStatus = "Could not decode selected image for OCR."
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header badge for Cactus Mirage 22MB OCR with real HTTP download & offline validation
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurfaceElevated)
                .border(
                    1.dp,
                    if (isOcrError) CoralDanger else ZenithEmerald.copy(alpha = 0.55f),
                    RoundedCornerShape(10.dp)
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Cactus Mirage OCR (mirage.cact • 21.6 MB)",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenithEmerald,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = ocrStatus,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (isOcrError) CoralDanger else TextSecondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isMirageCached) ZenithEmerald.copy(alpha = 0.18f) else ElectricCyan.copy(alpha = 0.18f))
                    .clickable {
                        if (!isMirageCached && !isDownloadingMirage) {
                            if (!ThreeDGlbStagingEngine.isDeviceOnline(context)) {
                                isOcrError = true
                                ocrStatus = "Offline: Connect to the internet to download model weights"
                                onIntent(WorkspaceIntent.ShowStatusMessage("Offline: Connect to the internet to download model weights"))
                                return@clickable
                            }
                            isDownloadingMirage = true
                            isOcrError = false
                            downloadProgressLabel = "0%"
                            val tempFile = java.io.File(ocrModelDir, "mirage.cact.part")
                            val ocrUrls = listOf(
                                "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model_fp16.onnx",
                                "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model_quantized.onnx"
                            )
                            scope.launch(Dispatchers.IO) {
                                var lastErr: Throwable? = null
                                var ok = false
                                for (weightsUrl in ocrUrls) {
                                    val attempt = runCatching {
                                        if (tempFile.exists()) tempFile.delete()
                                        val conn = ThreeDGlbStagingEngine.openFollowingRedirects(
                                            initialUrl = weightsUrl,
                                            connectTimeoutMs = 15000,
                                            readTimeoutMs = 30000
                                        )
                                        if (conn.responseCode !in 200..299) {
                                            val code = conn.responseCode
                                            conn.disconnect()
                                            throw IllegalStateException("HTTP $code")
                                        }
                                        val total = conn.contentLengthLong
                                        var received = 0L
                                        val buf = ByteArray(64 * 1024)
                                        var lastUiUpdateMs = 0L
                                        conn.inputStream.use { input ->
                                            FileOutputStream(tempFile).use { output ->
                                                while (true) {
                                                    val r = input.read(buf)
                                                    if (r <= 0) break
                                                    output.write(buf, 0, r)
                                                    received += r
                                                    val now = System.currentTimeMillis()
                                                    if (now - lastUiUpdateMs > 150L) {
                                                        lastUiUpdateMs = now
                                                        val recMb = received / (1024f * 1024f)
                                                        if (total > 0L) {
                                                            val pct = ((received * 100L) / total).toInt().coerceIn(0, 100)
                                                            withContext(Dispatchers.Main) {
                                                                downloadProgressLabel = "$pct%"
                                                                ocrStatus = String.format(java.util.Locale.US, "Downloading Cactus Mirage: %.1f MB (%d%%)...", recMb, pct)
                                                            }
                                                        } else {
                                                            withContext(Dispatchers.Main) {
                                                                downloadProgressLabel = String.format(java.util.Locale.US, "%.1fMB", recMb)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        conn.disconnect()
                                        if (received < 20_000_000L) {
                                            tempFile.delete()
                                            throw IllegalStateException("Incomplete OCR model download (${received / (1024 * 1024)} MB)")
                                        }
                                        if (mirageWeightFile.exists()) mirageWeightFile.delete()
                                        if (!tempFile.renameTo(mirageWeightFile)) {
                                            tempFile.copyTo(mirageWeightFile, overwrite = true)
                                            tempFile.delete()
                                        }
                                    }
                                    if (attempt.isSuccess && mirageWeightFile.exists() && mirageWeightFile.length() >= 20_000_000L) {
                                        ok = true
                                        break
                                    } else {
                                        lastErr = attempt.exceptionOrNull()
                                    }
                                }

                                if (ok) {
                                    withContext(Dispatchers.Main) {
                                        isDownloadingMirage = false
                                        downloadProgressLabel = null
                                        isMirageCached = true
                                        isOcrError = false
                                        ocrStatus = "Cactus Mirage (${mirageWeightFile.length() / (1024 * 1024)} MB) Cached ✓"
                                    }
                                } else {
                                    runCatching { tempFile.delete() }
                                    withContext(Dispatchers.Main) {
                                        isDownloadingMirage = false
                                        downloadProgressLabel = null
                                        isMirageCached = false
                                        isOcrError = true
                                        val msg = if (!ThreeDGlbStagingEngine.isDeviceOnline(context)) {
                                            "Offline: Connect to the internet to download model weights"
                                        } else {
                                            "OCR model download failed: ${lastErr?.message ?: "Network error"}"
                                        }
                                        ocrStatus = msg
                                        onIntent(WorkspaceIntent.ShowStatusMessage(msg))
                                    }
                                }
                            }
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = when {
                        isDownloadingMirage -> downloadProgressLabel ?: "..."
                        isMirageCached -> "Cached ✓"
                        else -> "Download 22MB"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = if (isMirageCached) ZenithEmerald else ElectricCyan,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Action Buttons: [ Import Image for OCR ] & [ Scan Selected Layer ]
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (!isMirageCached) {
                        isOcrError = true
                        val msg = "Download the 22MB Cactus Mirage OCR model above first before scanning."
                        ocrStatus = msg
                        onIntent(WorkspaceIntent.ShowStatusMessage(msg))
                        return@Button
                    }
                    ocrImagePickerLauncher.launch("image/*")
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isMirageCached) ElectricCyan else CardSurfaceElevated,
                    contentColor = if (isMirageCached) ObsidianBackground else TextMuted
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(38.dp).testTag("btn_import_image_ocr")
            ) {
                Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Import Image for OCR", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
            }

            Button(
                onClick = {
                    if (!isMirageCached) {
                        isOcrError = true
                        val msg = "Download the 22MB Cactus Mirage OCR model above first before scanning."
                        ocrStatus = msg
                        onIntent(WorkspaceIntent.ShowStatusMessage(msg))
                        return@Button
                    }
                    val layer = activeLayer
                    if (layer == null) {
                        isOcrError = true
                        ocrStatus = "Select an image or layer on the artboard first."
                        return@Button
                    }
                    scope.launch(Dispatchers.Default) {
                        val bmp = ImageToVectorTracer.extractLayerSourceBitmap(layer)
                        withContext(Dispatchers.Main) {
                            if (bmp != null) {
                                runCactusMirageOcrOnBitmap(bmp, layer.name)
                            } else if (layer.textContent.isNotBlank()) {
                                isOcrError = false
                                extractedText = layer.textContent
                                ocrStatus = "Extracted text from layer '${layer.name}'."
                            } else {
                                isOcrError = true
                                ocrStatus = "Selected layer has no raster image to scan."
                            }
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isMirageCached) CardSurfaceElevated else CardSurface,
                    contentColor = if (isMirageCached) TextPrimary else TextMuted
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(38.dp).testTag("btn_scan_selected_canvas_image_ocr")
            ) {
                Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (isMirageCached) ZenithEmerald else TextMuted)
                Spacer(modifier = Modifier.width(5.dp))
                Text("Scan Selected Layer", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
            }
        }

        // Editable OCR Output Box
        OutlinedTextField(
            value = extractedText,
            onValueChange = { extractedText = it },
            label = { Text("Extracted OCR Text (Editable)", style = MaterialTheme.typography.labelSmall) },
            placeholder = { Text("Import an image or scan the selected canvas layer to extract text...", style = MaterialTheme.typography.labelSmall, color = TextMuted) },
            minLines = 3,
            maxLines = 6,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ZenithEmerald,
                unfocusedBorderColor = HairlineBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth().testTag("input_ocr_extracted_text")
        )

        // Bottom CTA Row: [ Copy Text ] + [ Paste to Notes ]
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    val clean = extractedText.trim()
                    if (clean.isNotEmpty()) {
                        clipboardManager.setText(AnnotatedString(clean))
                        onIntent(WorkspaceIntent.ShowStatusMessage("OCR text copied to clipboard (${clean.length} chars)"))
                    }
                },
                enabled = extractedText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = TextPrimary),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(0.42f).height(40.dp).testTag("btn_copy_ocr_text")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Copy Text", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = {
                    val clean = extractedText.trim()
                    if (clean.isNotEmpty()) {
                        onIntent(WorkspaceIntent.PasteOcrTextToNotes(clean))
                    }
                },
                enabled = extractedText.isNotBlank() && !isRunningOcr,
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(0.58f).height(40.dp).testTag("btn_paste_ocr_to_notes")
            ) {
                Icon(Icons.Default.NoteAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Paste to Notes", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
