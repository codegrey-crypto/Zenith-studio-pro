package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.MyApplicationTheme
import com.zenith.studio.presentation.home.HomeScreen
import com.zenith.studio.presentation.workspace.GlobalWebAssetHubModalHolder
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceScreen
import com.zenith.studio.presentation.workspace.WorkspaceViewModel

class MainActivity : ComponentActivity() {

    private val pendingImportUri = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.zenith.studio.effects.gpu.GraphicsBackendController.initialize(this)
        registerMemoryPressureTrimHook()
        handleInboundArchiveIntent(intent)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        enterImmersiveFullScreen()
        setContent {
            MyApplicationTheme {
                ZenithStudioRoot(
                    inboundArchiveUri = pendingImportUri.value,
                    onConsumeInboundArchiveUri = { pendingImportUri.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleInboundArchiveIntent(intent)
    }

    private fun handleInboundArchiveIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == ProjectImportActivity.ACTION_IMPORT_PROJECT_ARCHIVE ||
            intent.action == Intent.ACTION_VIEW
        ) {
            val dataUri = intent.data
            if (dataUri != null) {
                pendingImportUri.value = dataUri
            }
        }
    }

    override fun onResume() {
        super.onResume()
        enterImmersiveFullScreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enterImmersiveFullScreen()
        }
    }

    private fun enterImmersiveFullScreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun registerMemoryPressureTrimHook() {
        com.zenith.studio.engine.MemoryPressureCoordinator.registerTrimListener("main_activity_native_caches") { pressure ->
            when (pressure) {
                com.zenith.studio.engine.MemoryPressureLevel.NORMAL -> Unit
                com.zenith.studio.engine.MemoryPressureLevel.UI_HIDDEN,
                com.zenith.studio.engine.MemoryPressureLevel.MODERATE -> {
                    val visibleIds = com.zenith.studio.engine.MemoryPressureCoordinator.getVisibleLayerIds()
                    com.zenith.studio.domain.rendering.LayerBitmapCacheManager.evictNonVisibleLayers(visibleIds)
                    com.zenith.studio.data.repository.AssetImportEngine.trimMemoryOnPressure(pressure)
                    com.zenith.studio.presentation.startup.StudioPrewarmCache.clearPrewarmSnapshotsOnLowMemory()
                    com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                    com.zenith.studio.effects.gpu.EffectDAG.evictAll()
                    com.zenith.studio.effects.memory.TexturePool.purgeUnassigned()
                }
                com.zenith.studio.engine.MemoryPressureLevel.CRITICAL -> {
                    com.zenith.studio.data.repository.AssetImportEngine.trimMemoryOnPressure(pressure)
                    com.zenith.studio.presentation.startup.StudioPrewarmCache.clearPrewarmSnapshotsOnLowMemory()
                    com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                    com.zenith.studio.domain.rendering.LayerBitmapCacheManager.clearAllCaches()
                    com.zenith.studio.effects.gpu.EffectDAG.evictAll()
                    com.zenith.studio.effects.memory.TexturePool.trimMemory()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.zenith.studio.engine.MemoryPressureCoordinator.onTrimMemory(level)
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        com.zenith.studio.engine.MemoryPressureCoordinator.onLowMemory()
    }
}

@Composable
fun ZenithStudioRoot(
    viewModel: WorkspaceViewModel = viewModel(),
    inboundArchiveUri: Uri? = null,
    onConsumeInboundArchiveUri: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(inboundArchiveUri) {
        if (inboundArchiveUri != null) {
            viewModel.importProjectArchiveFromUri(inboundArchiveUri)
            onConsumeInboundArchiveUri()
        }
    }

    // Zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onIntent(WorkspaceIntent.ImportImageUri(uri.toString(), "Gallery Photo"))
        }
    }

    // PDF Document Picker
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importPdfFromUri(uri)
        }
    }

    // Deterministic Project Archive (.dproj / .zenith) & Alight Motion XML / .zml Picker
    val xmlPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importProjectArchiveFromUri(uri)
        }
    }

    com.zenith.studio.presentation.startup.StartupBootLoaderHost {
        Crossfade(
            targetState = state.isInWorkspace,
            animationSpec = androidx.compose.animation.core.tween(
                durationMillis = if (state.isLowRamMode) 0 else 160
            ),
            label = "zenith_root_navigation",
            modifier = Modifier.fillMaxSize()
        ) { inWorkspace ->
            if (inWorkspace) {
                WorkspaceScreen(
                    state = state,
                    onIntent = viewModel::onIntent,
                    onPickGalleryAsset = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onPickPdfDocument = {
                        pdfPickerLauncher.launch(arrayOf("application/pdf"))
                    },
                    onPickXmlDocument = {
                        xmlPickerLauncher.launch(
                            arrayOf(
                                "application/octet-stream",
                                "application/zip",
                                "text/xml",
                                "application/xml",
                                "application/json",
                                "*/*"
                            )
                        )
                    }
                )
            } else {
                HomeScreen(
                    state = state,
                    onIntent = viewModel::onIntent,
                    onPickPdfDocument = {
                        pdfPickerLauncher.launch(arrayOf("application/pdf"))
                    },
                    onPickXmlDocument = {
                        xmlPickerLauncher.launch(
                            arrayOf(
                                "application/octet-stream",
                                "application/zip",
                                "text/xml",
                                "application/xml",
                                "application/json",
                                "*/*"
                            )
                        )
                    },
                    onPickGalleryAsset = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
            }
        }

        if (state.isWebHubDialogOpen && !state.isInWorkspace) {
            GlobalWebAssetHubModalHolder(
                isOpen = true,
                initialMode = state.activeAssetDiscoveryMode,
                savedElements = state.savedElements,
                isLowRamMode = state.isLowRamMode,
                onIntent = viewModel::onIntent
            )
        }
    }
}
