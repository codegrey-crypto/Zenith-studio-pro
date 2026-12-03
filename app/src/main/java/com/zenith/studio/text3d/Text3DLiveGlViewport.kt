package com.zenith.studio.text3d

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.view.MotionEvent
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Immutable render payload handed off lock-free to the dedicated hardware GL viewport thread.
 */
internal data class LiveGlFrameSnapshot(
    val mesh: Text3DMesh,
    val state: Text3DStudioState,
    val faceTextures: Text3DZoneTextureAssets,
    val bevelTextures: Text3DZoneTextureAssets
)

/**
 * Hardware-accelerated OpenGL ES 2.0 `TextureView` viewport for 3D Text Studio.
 *
 * Eliminates the ANR and stutter of offscreen `glReadPixels()` + `Bitmap.setPixels()`:
 * - Renders directly to the GPU surface via `EGL14.eglSwapBuffers` on a dedicated Render-on-Demand thread.
 * - Zero `glReadPixels`, zero `Bitmap` copies, zero UI-thread locks, and zero Compose recompositions during 60fps finger orbit/pinch!
 * - `isOpaque = false` + 8-bit EGL alpha composites crisp single-pass Glass directly over the Compose checkerboard.
 * - Strict 1.25x DPR buffer cap protects budget 3-4GB RAM Android GPUs.
 */
@Composable
internal fun Text3DLiveGlViewport(
    mesh: Text3DMesh,
    state: Text3DStudioState,
    faceTextures: Text3DZoneTextureAssets,
    bevelTextures: Text3DZoneTextureAssets,
    onLivePoseChanged: (rotX: Float, rotY: Float, zoom: Float, panX: Float, panY: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val snapshot = remember(mesh, state, faceTextures, bevelTextures) {
        LiveGlFrameSnapshot(mesh, state, faceTextures, bevelTextures)
    }
    var viewRef: Text3DLiveGlTextureView? = remember { null }

    DisposableEffect(Unit) {
        onDispose {
            viewRef?.releaseRendererAsync()
            viewRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            Text3DLiveGlTextureView(ctx).also { tv ->
                viewRef = tv
                tv.onPoseCommit = onLivePoseChanged
                tv.submitSnapshot(snapshot)
            }
        },
        update = { tv ->
            viewRef = tv
            tv.onPoseCommit = onLivePoseChanged
            tv.submitSnapshot(snapshot)
        }
    )
}

@SuppressLint("ViewConstructor")
internal class Text3DLiveGlTextureView(context: Context) :
    TextureView(context),
    TextureView.SurfaceTextureListener {

    var onPoseCommit: ((rotX: Float, rotY: Float, zoom: Float, panX: Float, panY: Float) -> Unit)? = null

    private val latestSnapshot = AtomicReference<LiveGlFrameSnapshot?>(null)
    private var renderThread: LiveGlRenderThread? = null

    // Lock-free interactive gesture pose (applied directly on GL thread without Compose recomposition)
    @Volatile private var gestureActive = false
    @Volatile private var liveRotX = 0f
    @Volatile private var liveRotY = 0f
    @Volatile private var liveZoom = 1.0f
    @Volatile private var livePanX = 0f
    @Volatile private var livePanY = 0f

    // Multi-touch gesture tracking
    private var prevX = 0f
    private var prevY = 0f
    private var prevSpan = 0f
    private var prevMidX = 0f
    private var prevMidY = 0f
    private var activePointerCount = 0

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun submitSnapshot(snapshot: LiveGlFrameSnapshot) {
        latestSnapshot.set(snapshot)
        if (!gestureActive) {
            liveRotX = snapshot.state.rotXDeg
            liveRotY = snapshot.state.rotYDeg
            liveZoom = snapshot.state.cameraZoom
            livePanX = snapshot.state.panXNorm
            livePanY = snapshot.state.panYNorm
        }
        renderThread?.requestRender()
    }

    fun releaseRendererAsync() {
        val t = renderThread
        renderThread = null
        t?.requestStop()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        applyCappedBufferSize(surface, width, height)
        releaseRendererAsync()
        val thread = LiveGlRenderThread(
            appContext = context.applicationContext,
            surfaceTexture = surface,
            snapshotRef = latestSnapshot,
            poseOverrideProvider = { base ->
                if (gestureActive) {
                    base.copy(
                        rotXDeg = liveRotX,
                        rotYDeg = liveRotY,
                        cameraZoom = liveZoom,
                        panXNorm = livePanX,
                        panYNorm = livePanY
                    )
                } else {
                    base
                }
            }
        )
        renderThread = thread
        thread.updateSurfaceSize(width, height)
        thread.start()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        applyCappedBufferSize(surface, width, height)
        renderThread?.updateSurfaceSize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        releaseRendererAsync()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun applyCappedBufferSize(surface: SurfaceTexture, viewW: Int, viewH: Int) {
        if (viewW <= 0 || viewH <= 0) return
        val dpr = resources.displayMetrics.density.coerceAtLeast(1f)
        val cssW = (viewW / dpr).roundToInt().coerceAtLeast(1)
        val cssH = (viewH / dpr).roundToInt().coerceAtLeast(1)
        val (targetW, targetH) = com.zenith.studio.engine.DeviceTierProfiler.resolvePreviewBackingSize(
            viewportCssWidth = cssW,
            viewportCssHeight = cssH,
            deviceDpr = dpr,
            isSettled = !gestureActive
        )
        runCatching { surface.setDefaultBufferSize(targetW.coerceAtLeast(64), targetH.coerceAtLeast(64)) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val snap = latestSnapshot.get() ?: return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                gestureActive = true
                com.zenith.studio.engine.RenderPipelineController.beginInteraction(
                    activeLayerIds = listOf("text3d_live_viewport"),
                    gesture = com.zenith.studio.engine.InteractionGesture.DRAG
                )
                liveRotX = snap.state.rotXDeg
                liveRotY = snap.state.rotYDeg
                liveZoom = snap.state.cameraZoom
                livePanX = snap.state.panXNorm
                livePanY = snap.state.panYNorm
                prevX = event.x
                prevY = event.y
                activePointerCount = 1
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (event.pointerCount >= 2) {
                    com.zenith.studio.engine.RenderPipelineController.beginInteraction(
                        activeLayerIds = listOf("text3d_live_viewport"),
                        gesture = com.zenith.studio.engine.InteractionGesture.PINCH
                    )
                    val x0 = event.getX(0); val y0 = event.getY(0)
                    val x1 = event.getX(1); val y1 = event.getY(1)
                    prevSpan = hypot(x1 - x0, y1 - y0).coerceAtLeast(1f)
                    prevMidX = (x0 + x1) * 0.5f
                    prevMidY = (y0 + y1) * 0.5f
                    activePointerCount = 2
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val vw = width.coerceAtLeast(1).toFloat()
                val vh = height.coerceAtLeast(1).toFloat()
                if (event.pointerCount >= 2) {
                    val x0 = event.getX(0); val y0 = event.getY(0)
                    val x1 = event.getX(1); val y1 = event.getY(1)
                    val curSpan = hypot(x1 - x0, y1 - y0).coerceAtLeast(1f)
                    val curMidX = (x0 + x1) * 0.5f
                    val curMidY = (y0 + y1) * 0.5f
                    if (activePointerCount >= 2 && prevSpan > 1f) {
                        val zoomFactor = (curSpan / prevSpan).coerceIn(0.75f, 1.35f)
                        liveZoom = (liveZoom * zoomFactor).coerceIn(0.35f, 3.0f)
                        livePanX = (livePanX + (curMidX - prevMidX) / vw).coerceIn(-0.80f, 0.80f)
                        livePanY = (livePanY + (curMidY - prevMidY) / vh).coerceIn(-0.80f, 0.80f)
                        renderThread?.requestRender()
                    }
                    prevSpan = curSpan
                    prevMidX = curMidX
                    prevMidY = curMidY
                    activePointerCount = 2
                } else {
                    val cx = event.x
                    val cy = event.y
                    if (activePointerCount == 1) {
                        val dx = cx - prevX
                        val dy = cy - prevY
                        if (abs(dx) > 0.15f || abs(dy) > 0.15f) {
                            liveRotY = wrapAngleDeg(liveRotY + dx * 0.55f)
                            liveRotX = (liveRotX + dy * 0.55f).coerceIn(-180f, 180f)
                            renderThread?.requestRender()
                        }
                    }
                    prevX = cx
                    prevY = cy
                    activePointerCount = 1
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount == 2) {
                    val keepIdx = if (event.actionIndex == 0) 1 else 0
                    prevX = event.getX(keepIdx)
                    prevY = event.getY(keepIdx)
                    activePointerCount = 1
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val rx = liveRotX
                val ry = liveRotY
                val zm = liveZoom
                val px = livePanX
                val py = livePanY
                gestureActive = false
                activePointerCount = 0
                onPoseCommit?.invoke(rx, ry, zm, px, py)
                com.zenith.studio.engine.RenderPipelineController.beginRefiningFullPreview()
                surfaceTexture?.let { applyCappedBufferSize(it, width, height) }
                renderThread?.requestRender()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun wrapAngleDeg(deg: Float): Float {
        var v = (deg + 180f) % 360f
        if (v < 0f) v += 360f
        return v - 180f
    }
}

/**
 * Dedicated Render-on-Demand OpenGL ES 2.0 thread bound directly to a `TextureView` `SurfaceTexture`.
 * Sleeps at 0% CPU/GPU when idle, wakes immediately on gesture or state change, and coalesces
 * bursts so the GPU never falls behind.
 */
private class LiveGlRenderThread(
    private val appContext: Context,
    private val surfaceTexture: SurfaceTexture,
    private val snapshotRef: AtomicReference<LiveGlFrameSnapshot?>,
    private val poseOverrideProvider: (Text3DStudioState) -> Text3DStudioState
) : Thread("Text3D-LiveGL") {

    private val wakeLock = Object()
    @Volatile private var running = true
    @Volatile private var dirty = true
    @Volatile private var pendingResize = false
    @Volatile private var viewWidth = 320
    @Volatile private var viewHeight = 220

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var programId = 0
    private var liquidChromeProgramId = 0
    private var carvedDiamondProgramId = 0
    private var customEnvTexId = 0

    // Cached GPU resources
    private var activeMeshRef: Text3DMesh? = null
    private var vboVertexId = 0
    private var uploadedFaceVertCount = 0
    private var uploadedBevelVertCount = 0

    private var activeEnvPreset: Text3DEnvPreset? = null
    private var envSharpTexId = 0
    private var envRoughTexId = 0

    private class ZoneSlots {
        var activeAlbedoRef: Bitmap? = null
        var albedoTexId: Int = 0
        var activeNormalKey: Any? = null
        var normalTexId: Int = 0
        var activeProcAlbedoKey: Any? = null
        var procAlbedoTexId: Int = 0
        var activeMatCap: Text3DMatCapPreset? = null
        var matCapTexId: Int = 0

        fun deleteAll() {
            if (albedoTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(albedoTexId), 0)
            if (normalTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(normalTexId), 0)
            if (procAlbedoTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(procAlbedoTexId), 0)
            if (matCapTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(matCapTexId), 0)
            reset()
        }

        fun reset() {
            albedoTexId = 0; normalTexId = 0; procAlbedoTexId = 0; matCapTexId = 0
            activeAlbedoRef = null; activeNormalKey = null; activeProcAlbedoKey = null; activeMatCap = null
        }
    }

    private val faceSlots = ZoneSlots()
    private val bevelSlots = ZoneSlots()

    // Reusable matrices to avoid per-frame allocations during 60fps orbit
    private val modelMat = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val projMat = FloatArray(16)
    private val mvMat = FloatArray(16)
    private val mvpMat = FloatArray(16)

    fun requestRender() {
        synchronized(wakeLock) {
            dirty = true
            wakeLock.notifyAll()
        }
    }

    fun updateSurfaceSize(w: Int, h: Int) {
        synchronized(wakeLock) {
            viewWidth = w.coerceAtLeast(1)
            viewHeight = h.coerceAtLeast(1)
            pendingResize = true
            dirty = true
            wakeLock.notifyAll()
        }
    }

    fun requestStop() {
        running = false
        synchronized(wakeLock) {
            wakeLock.notifyAll()
        }
    }

    override fun run() {
        if (!initEglWindow()) {
            cleanupEgl()
            return
        }
        try {
            while (running) {
                synchronized(wakeLock) {
                    while (running && !dirty) {
                        try {
                            wakeLock.wait()
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                    if (!running) break
                    dirty = false
                    pendingResize = false
                }

                val snap = snapshotRef.get()
                val ok = drawFrame(snap)
                if (!ok && running) {
                    com.zenith.studio.engine.RenderPipelineController.onContextLost("text3d_live_gl")
                    com.zenith.studio.engine.RenderPipelineController.beginRecovery()
                    cleanupEgl()
                    if (!initEglWindow()) break
                    com.zenith.studio.engine.RenderPipelineController.completeRecovery()
                    dirty = true
                }
            }
        } finally {
            cleanupEgl()
        }
    }

    private fun initEglWindow(): Boolean = runCatching {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, ver, 0, ver, 1)) return false

        val wantMsaa = com.zenith.studio.engine.DeviceTierProfiler.activeBudget.value.msaa
        val baseAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 16,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_NONE
        )
        val msaaAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 16,
            EGL14.EGL_SAMPLE_BUFFERS, 1,
            EGL14.EGL_SAMPLES, 4,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        val chosen = if (wantMsaa) {
            (EGL14.eglChooseConfig(eglDisplay, msaaAttribs, 0, configs, 0, 1, numConfigs, 0) && numConfigs[0] > 0) ||
                (EGL14.eglChooseConfig(eglDisplay, baseAttribs, 0, configs, 0, 1, numConfigs, 0) && numConfigs[0] > 0)
        } else {
            EGL14.eglChooseConfig(eglDisplay, baseAttribs, 0, configs, 0, 1, numConfigs, 0) && numConfigs[0] > 0
        }
        if (!chosen) return false
        val cfg = configs[0] ?: return false
        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, cfg, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) return false

        val surfAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, cfg, surfaceTexture, surfAttribs, 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) return false

        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return false

        // Feed true GL_RENDERER and GL_MAX_TEXTURE_SIZE into the Hardware Tier Profiler
        val glRenderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
        val maxTexArr = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexArr, 0)
        com.zenith.studio.engine.DeviceTierProfiler.detectDeviceTier(
            context = appContext,
            gpuRenderer = glRenderer,
            maxTextureSize = maxTexArr[0]
        )

        val prog = Text3DPbrSession.compileProgram(
            Text3DPbrSession.VERTEX_SHADER,
            Text3DPbrSession.FRAGMENT_SHADER
        )
        if (prog == 0) return false
        programId = prog
        true
    }.getOrDefault(false)

    private fun drawFrame(snap: LiveGlFrameSnapshot?): Boolean {
        if (eglDisplay == EGL14.EGL_NO_DISPLAY || eglSurface == EGL14.EGL_NO_SURFACE) return false
        val frameStartNs = System.nanoTime()
        var drawCallsCount = 0

        val dimW = IntArray(1)
        val dimH = IntArray(1)
        EGL14.eglQuerySurface(eglDisplay, eglSurface, EGL14.EGL_WIDTH, dimW, 0)
        EGL14.eglQuerySurface(eglDisplay, eglSurface, EGL14.EGL_HEIGHT, dimH, 0)
        val glW = dimW[0].takeIf { it > 0 } ?: viewWidth
        val glH = dimH[0].takeIf { it > 0 } ?: viewHeight

        GLES20.glViewport(0, 0, glW, glH)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        if (snap == null || snap.mesh.isEmpty) {
            return EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        val state = poseOverrideProvider(snap.state)
        uploadMeshIfNeeded(snap.mesh)
        Text3DPbrSession.buildCameraMatrices(state, glW, glH, modelMat, viewMat, projMat, mvMat, mvpMat)

        // Single-Pass Custom GLSL Shader Engine (Liquid Mirror Chrome / Carved Chromatic Diamond)
        if (state.shaderMode != Text3DShaderMode.PBR) {
            if (customEnvTexId == 0) {
                customEnvTexId = Text3DCustomShaders.uploadHighContrastEnvTexture()
            }
            val customProg = if (state.shaderMode == Text3DShaderMode.CARVED_DIAMOND) {
                if (carvedDiamondProgramId == 0) {
                    carvedDiamondProgramId = Text3DCustomShaders.compileCarvedDiamondProgram()
                }
                carvedDiamondProgramId
            } else {
                if (liquidChromeProgramId == 0) {
                    liquidChromeProgramId = Text3DCustomShaders.compileLiquidChromeProgram()
                }
                liquidChromeProgramId
            }
            if (customProg != 0 && customEnvTexId != 0) {
                Text3DCustomShaders.drawCustomShaderOnGpu(
                    programId = customProg,
                    vboVertexId = vboVertexId,
                    totalVerts = uploadedFaceVertCount + uploadedBevelVertCount,
                    envTexId = customEnvTexId,
                    state = state,
                    modelMat = modelMat,
                    mvpMat = mvpMat
                )
                return EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            }
        }

        val envMap = Text3DProceduralAssets.getOrBakeEnvMap(state.envPreset)
        val faceMat = state.faceMaterial
        val bevelMat = state.resolvedBevelMaterial()
        val effectiveBevelTex = if (state.isDualZoneMaterial) snap.bevelTextures else snap.faceTextures

        val faceProc = resolveProc(faceMat, snap.faceTextures)
        val bevelProc = if (state.isDualZoneMaterial) resolveProc(bevelMat, effectiveBevelTex) else faceProc

        uploadEnvMapIfNeeded(envMap)
        uploadZoneTextures(faceSlots, faceMat, faceProc, snap.faceTextures)
        if (state.isDualZoneMaterial) {
            uploadZoneTextures(bevelSlots, bevelMat, bevelProc, effectiveBevelTex)
        }

        GLES20.glUseProgram(programId)

        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programId, "uMvp"), 1, false, mvpMat, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programId, "uModelView"), 1, false, mvMat, 0)

        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uEnvRotation"), Math.toRadians(state.envRotationDeg.toDouble()).toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uEnvIntensity"), (state.envIntensityPct / 100f).coerceIn(0f, 3.2f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uKeyIntensity"), (state.keyLightIntensityPct / 100f).coerceIn(0f, 3.2f))
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(programId, "uLightingMode"),
            if (state.lightingMode == Text3DLightingMode.COLOR) 1f else 0f
        )
        setColorUniform("uSolidLightColor", state.solidLightColorArgb)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uSolidLightIntensity"), state.solidLightIntensity.coerceIn(0.2f, 3.5f))
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(programId, "uBloomIntensity"),
            if (state.bloomEnabled) state.bloomIntensity.coerceIn(0f, 3.0f) else 0f
        )
        setColorUniform("uRimColor", state.rimLightColorArgb)
        setColorUniform("uInnerRimColor", state.innerBevel.rimColorArgb)
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(programId, "uInnerRimEmissive"),
            if (state.innerBevel.enabled) state.innerBevel.rimEmissive.coerceIn(0f, 2.5f) else 0f
        )

        uploadLights(state.customLights)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, envSharpTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uEnvSharpTex"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, envRoughTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uEnvRoughTex"), 1)

        val posLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        val normLoc = GLES20.glGetAttribLocation(programId, "aNormal")
        val uvLoc = GLES20.glGetAttribLocation(programId, "aUv")
        val rimLoc = GLES20.glGetAttribLocation(programId, "aInnerRim")

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboVertexId)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 36, 0)
        GLES20.glEnableVertexAttribArray(normLoc)
        GLES20.glVertexAttribPointer(normLoc, 3, GLES20.GL_FLOAT, false, 36, 12)
        GLES20.glEnableVertexAttribArray(uvLoc)
        GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 36, 24)
        if (rimLoc >= 0) {
            GLES20.glEnableVertexAttribArray(rimLoc)
            GLES20.glVertexAttribPointer(rimLoc, 1, GLES20.GL_FLOAT, false, 36, 32)
        }

        val totalVerts = uploadedFaceVertCount + uploadedBevelVertCount
        if (!state.isDualZoneMaterial) {
            drawPass(faceMat, faceSlots, snap.faceTextures, 0, totalVerts)
            drawCallsCount++
        } else {
            val faceGlass = faceMat.isTranslucent
            val bevelGlass = bevelMat.isTranslucent
            if (!faceGlass && bevelGlass) {
                if (uploadedFaceVertCount > 0) { drawPass(faceMat, faceSlots, snap.faceTextures, 0, uploadedFaceVertCount); drawCallsCount++ }
                if (uploadedBevelVertCount > 0) { drawPass(bevelMat, bevelSlots, effectiveBevelTex, uploadedFaceVertCount, uploadedBevelVertCount); drawCallsCount++ }
            } else {
                if (uploadedBevelVertCount > 0) { drawPass(bevelMat, bevelSlots, effectiveBevelTex, uploadedFaceVertCount, uploadedBevelVertCount); drawCallsCount++ }
                if (uploadedFaceVertCount > 0) { drawPass(faceMat, faceSlots, snap.faceTextures, 0, uploadedFaceVertCount); drawCallsCount++ }
            }
        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(normLoc)
        GLES20.glDisableVertexAttribArray(uvLoc)
        if (rimLoc >= 0) GLES20.glDisableVertexAttribArray(rimLoc)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        val elapsedMs = ((System.nanoTime() - frameStartNs).coerceAtLeast(0L)) / 1_000_000f
        val activeTextures = countActiveGlTextures()
        com.zenith.studio.engine.EngineTelemetryStore.recordGpuPass(
            frameTimeMs = elapsedMs,
            drawCalls = drawCallsCount,
            textures = activeTextures,
            geometries = if (vboVertexId != 0) 1 else 0
        )
        com.zenith.studio.engine.RenderPipelineController.markFrameRendered()
        return swapped
    }

    private fun countActiveGlTextures(): Int {
        var count = 0
        if (envSharpTexId != 0) count++
        if (envRoughTexId != 0) count++
        if (customEnvTexId != 0) count++
        for (slot in listOf(faceSlots, bevelSlots)) {
            if (slot.albedoTexId != 0) count++
            if (slot.normalTexId != 0) count++
            if (slot.procAlbedoTexId != 0) count++
            if (slot.matCapTexId != 0) count++
        }
        return count
    }

    private fun drawPass(
        mat: Text3DZoneMaterial,
        slots: ZoneSlots,
        textures: Text3DZoneTextureAssets,
        startVertex: Int,
        vertexCount: Int
    ) {
        if (vertexCount <= 0) return

        val useMatCap = mat.renderMode == Text3DRenderMode.MATCAP && slots.matCapTexId != 0
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uUseMatCap"), if (useMatCap) 1f else 0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uMatEnvIntensity"), mat.envMapIntensity.coerceIn(0.2f, 3.5f))

        setColorUniform("uBaseColor", mat.baseColorArgb)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uMetalness"), mat.metalness.coerceIn(0f, 1f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uRoughness"), mat.roughness.coerceIn(0.02f, 1f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uClearcoat"), mat.clearcoat.coerceIn(0f, 1f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uClearcoatRoughness"), mat.clearcoatRoughness.coerceIn(0.02f, 1f))

        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uOpacity"), mat.opacity.coerceIn(0f, 1f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uTransmission"), mat.transmission.coerceIn(0f, 1f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uIor"), mat.ior.coerceIn(1.0f, 2.4f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uThickness"), mat.thickness.coerceIn(0f, 5.0f))
        setColorUniform("uAttenuationColor", mat.attenuationColorArgb)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uAttenuationDist"), mat.attenuationDistance.coerceIn(0.05f, 10f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uIridescence"), mat.iridescence.coerceIn(0f, 1f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uIridescenceIor"), mat.iridescenceIor.coerceIn(1.0f, 2.3f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uSheen"), mat.sheen.coerceIn(0f, 1f))
        setColorUniform("uSheenColor", mat.sheenColorArgb)
        setColorUniform("uEmissiveColor", mat.emissiveColorArgb)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uEmissiveIntensity"), mat.emissiveIntensity.coerceIn(0f, 2.0f))

        val uv = mat.uvTransform
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uUvScale"), uv.scale.coerceIn(0.1f, 5.0f))
        GLES20.glUniform2f(GLES20.glGetUniformLocation(programId, "uUvOffset"), uv.offsetX.coerceIn(-1f, 1f), uv.offsetY.coerceIn(-1f, 1f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uUvRotation"), Math.toRadians(uv.rotationDeg.toDouble()).toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uUvWrapMode"), uv.fitMode.shaderMode.toFloat())
        setColorUniform("uTextureTint", uv.tintColorArgb)

        val hasNormal = !useMatCap && slots.normalTexId != 0 && mat.bumpStrength > 0.001f
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uUseNormalMap"), if (hasNormal) 1f else 0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uBumpStrength"), mat.bumpStrength.coerceIn(0f, 1.5f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uProcScale"), mat.proceduralScale.coerceIn(0.1f, 6.0f))

        val hasAlbedo = slots.albedoTexId != 0 && textures.customAlbedoBitmap != null && !textures.customAlbedoBitmap.isRecycled
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uUseAlbedoMap"), if (hasAlbedo) 1f else 0f)

        val hasProcAlbedo = !useMatCap && !hasAlbedo && mat.useProceduralAlbedo && slots.procAlbedoTexId != 0
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uUseProcAlbedoMap"), if (hasProcAlbedo) 1f else 0f)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasNormal) slots.normalTexId else envSharpTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uNormalTex"), 2)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasAlbedo) slots.albedoTexId else envSharpTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uAlbedoTex"), 3)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE4)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (hasProcAlbedo) slots.procAlbedoTexId else envSharpTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uProcAlbedoTex"), 4)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE5)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (useMatCap) slots.matCapTexId else envSharpTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uMatCapTex"), 5)

        if (mat.isTranslucent) {
            // Premultiplied-compatible alpha output onto transparent TextureView window
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFuncSeparate(
                GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA,
                GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA
            )
            GLES20.glDepthMask(false)
            GLES20.glEnable(GLES20.GL_CULL_FACE)
            GLES20.glCullFace(GLES20.GL_BACK)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, startVertex, vertexCount)
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            GLES20.glDepthMask(true)
        } else {
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glEnable(GLES20.GL_CULL_FACE)
            GLES20.glCullFace(GLES20.GL_BACK)
            GLES20.glDepthMask(true)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, startVertex, vertexCount)
            GLES20.glDisable(GLES20.GL_CULL_FACE)
        }
    }

    private fun resolveProc(mat: Text3DZoneMaterial, tex: Text3DZoneTextureAssets): ProceduralSurfaceMap? {
        if (mat.renderMode == Text3DRenderMode.MATCAP) return null
        if (mat.proceduralTexture == Text3DProceduralTexture.NONE) return null
        if (tex.customBumpNormalBytes != null && !mat.useProceduralAlbedo) return null
        return Text3DProceduralAssets.getOrGenerateSurfaceMap(
            type = mat.proceduralTexture,
            contrast = mat.proceduralContrast,
            colorAArgb = mat.proceduralColorAArgb,
            colorBArgb = mat.proceduralColorBArgb,
            roughnessStrength = mat.roughnessStrength
        )
    }

    private fun uploadLights(lights: List<Text3DStudioLight>) {
        val capped = lights.take(Text3DStudioLight.MAX_LIGHTS)
        val count = capped.size
        val types = FloatArray(4)
        val positions = FloatArray(12)
        val colors = FloatArray(12)
        val intensities = FloatArray(4)
        val worldVec = FloatArray(4)
        val viewVec = FloatArray(4)

        for (i in 0 until count) {
            val l = capped[i]
            types[i] = l.type.shaderType.toFloat()
            worldVec[0] = l.x; worldVec[1] = l.y; worldVec[2] = l.z; worldVec[3] = 1f
            Matrix.multiplyMV(viewVec, 0, viewMat, 0, worldVec, 0)
            positions[i * 3] = viewVec[0]
            positions[i * 3 + 1] = viewVec[1]
            positions[i * 3 + 2] = viewVec[2]
            colors[i * 3] = ((l.colorArgb ushr 16) and 0xFFL) / 255f
            colors[i * 3 + 1] = ((l.colorArgb ushr 8) and 0xFFL) / 255f
            colors[i * 3 + 2] = (l.colorArgb and 0xFFL) / 255f
            intensities[i] = (l.intensityPct / 100f).coerceIn(0f, 5.0f)
        }

        val originView = FloatArray(4)
        Matrix.multiplyMV(originView, 0, viewMat, 0, floatArrayOf(0f, 0f, 0f, 1f), 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(programId, "uOriginView"), originView[0], originView[1], originView[2])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uLightCount"), count.toFloat())
        GLES20.glUniform1fv(GLES20.glGetUniformLocation(programId, "uLightType"), 4, types, 0)
        GLES20.glUniform3fv(GLES20.glGetUniformLocation(programId, "uLightPos"), 4, positions, 0)
        GLES20.glUniform3fv(GLES20.glGetUniformLocation(programId, "uLightColor"), 4, colors, 0)
        GLES20.glUniform1fv(GLES20.glGetUniformLocation(programId, "uLightIntensity"), 4, intensities, 0)
    }

    private fun setColorUniform(name: String, argb: Long) {
        val r = ((argb ushr 16) and 0xFFL) / 255f
        val g = ((argb ushr 8) and 0xFFL) / 255f
        val b = (argb and 0xFFL) / 255f
        GLES20.glUniform3f(GLES20.glGetUniformLocation(programId, name), r, g, b)
    }

    private fun uploadMeshIfNeeded(mesh: Text3DMesh) {
        if (activeMeshRef === mesh && vboVertexId != 0) return
        if (vboVertexId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(vboVertexId), 0)
            vboVertexId = 0
        }
        val triVertCount = mesh.indices.size
        val interleaved = FloatArray(triVertCount * 9)
        val rimArr = mesh.innerRimFlags
        for (i in 0 until triVertCount) {
            val vIdx = mesh.indices[i]
            val pBase = vIdx * 3
            val uBase = vIdx * 2
            val dst = i * 9
            interleaved[dst] = mesh.positions[pBase]
            interleaved[dst + 1] = mesh.positions[pBase + 1]
            interleaved[dst + 2] = mesh.positions[pBase + 2]
            interleaved[dst + 3] = mesh.normals[pBase]
            interleaved[dst + 4] = mesh.normals[pBase + 1]
            interleaved[dst + 5] = mesh.normals[pBase + 2]
            interleaved[dst + 6] = mesh.uvs[uBase]
            interleaved[dst + 7] = mesh.uvs[uBase + 1]
            interleaved[dst + 8] = if (vIdx < rimArr.size) rimArr[vIdx] else 0f
        }
        val floatBuf: FloatBuffer = ByteBuffer.allocateDirect(interleaved.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(interleaved)
        floatBuf.position(0)

        val bufIds = IntArray(1)
        GLES20.glGenBuffers(1, bufIds, 0)
        vboVertexId = bufIds[0]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboVertexId)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, interleaved.size * 4, floatBuf, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        uploadedFaceVertCount = mesh.faceIndexCount.coerceIn(0, triVertCount)
        uploadedBevelVertCount = (triVertCount - uploadedFaceVertCount).coerceAtLeast(0)
        activeMeshRef = mesh
    }

    private fun uploadEnvMapIfNeeded(envMap: ProceduralStudioEnvMap) {
        if (activeEnvPreset == envMap.preset && envSharpTexId != 0 && envRoughTexId != 0) return
        if (envSharpTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(envSharpTexId), 0)
        if (envRoughTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(envRoughTexId), 0)
        envSharpTexId = uploadRgba(envMap.sharpRgba, envMap.width, envMap.height, repeat = true)
        envRoughTexId = uploadRgba(envMap.roughRgba, envMap.width, envMap.height, repeat = true)
        activeEnvPreset = envMap.preset
    }

    private fun uploadZoneTextures(
        slots: ZoneSlots,
        mat: Text3DZoneMaterial,
        procMap: ProceduralSurfaceMap?,
        tex: Text3DZoneTextureAssets
    ) {
        val bmp = tex.customAlbedoBitmap
        if (bmp !== slots.activeAlbedoRef) {
            if (slots.albedoTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(slots.albedoTexId), 0)
                slots.albedoTexId = 0
            }
            if (bmp != null && !bmp.isRecycled) {
                val ids = IntArray(1)
                GLES20.glGenTextures(1, ids, 0)
                slots.albedoTexId = ids[0]
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, slots.albedoTexId)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            }
            slots.activeAlbedoRef = bmp
        }

        val normKey: Any? = if (mat.renderMode == Text3DRenderMode.MATCAP) null else (tex.customBumpNormalBytes ?: procMap?.key)
        if (normKey != slots.activeNormalKey) {
            if (slots.normalTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(slots.normalTexId), 0)
                slots.normalTexId = 0
            }
            slots.normalTexId = when {
                mat.renderMode == Text3DRenderMode.MATCAP -> 0
                tex.customBumpNormalBytes != null && tex.customBumpWidth > 0 && tex.customBumpHeight > 0 ->
                    uploadRgba(tex.customBumpNormalBytes, tex.customBumpWidth, tex.customBumpHeight, repeat = false)
                procMap != null ->
                    uploadRgba(procMap.rgbaBytes, procMap.size, procMap.size, repeat = true)
                else -> 0
            }
            slots.activeNormalKey = normKey
        }

        val procAlbedoKey: Any? = if (mat.renderMode == Text3DRenderMode.MATCAP) null else procMap?.key
        if (procAlbedoKey != slots.activeProcAlbedoKey) {
            if (slots.procAlbedoTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(slots.procAlbedoTexId), 0)
                slots.procAlbedoTexId = 0
            }
            slots.procAlbedoTexId = if (mat.renderMode != Text3DRenderMode.MATCAP && procMap != null) {
                uploadRgba(procMap.albedoRgbaBytes, procMap.size, procMap.size, repeat = true)
            } else 0
            slots.activeProcAlbedoKey = procAlbedoKey
        }

        val targetMatCap = if (mat.renderMode == Text3DRenderMode.MATCAP) mat.matCapPreset else null
        if (targetMatCap != slots.activeMatCap) {
            if (slots.matCapTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(slots.matCapTexId), 0)
                slots.matCapTexId = 0
            }
            if (targetMatCap != null) {
                val mc = Text3DProceduralAssets.getOrGenerateMatCap(targetMatCap)
                slots.matCapTexId = uploadRgba(mc.rgbaBytes, mc.size, mc.size, repeat = false)
            }
            slots.activeMatCap = targetMatCap
        }
    }

    private fun uploadRgba(rgba: ByteArray, w: Int, h: Int, repeat: Boolean): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        val isPot = (w and (w - 1)) == 0 && (h and (h - 1)) == 0
        val wrap = if (repeat && isPot) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        val bb = ByteBuffer.allocateDirect(rgba.size).put(rgba).apply { position(0) }
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bb)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        return id
    }

    private fun cleanupEgl() {
        runCatching {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT && eglSurface != EGL14.EGL_NO_SURFACE) {
                if (EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                    if (vboVertexId != 0) GLES20.glDeleteBuffers(1, intArrayOf(vboVertexId), 0)
                    if (envSharpTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(envSharpTexId), 0)
                    if (envRoughTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(envRoughTexId), 0)
                    if (customEnvTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(customEnvTexId), 0)
                    faceSlots.deleteAll()
                    bevelSlots.deleteAll()
                    if (programId != 0) GLES20.glDeleteProgram(programId)
                    if (liquidChromeProgramId != 0) GLES20.glDeleteProgram(liquidChromeProgramId)
                    if (carvedDiamondProgramId != 0) GLES20.glDeleteProgram(carvedDiamondProgramId)
                }
            }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
        programId = 0
        liquidChromeProgramId = 0
        carvedDiamondProgramId = 0
        customEnvTexId = 0
        vboVertexId = 0; envSharpTexId = 0; envRoughTexId = 0
        uploadedFaceVertCount = 0; uploadedBevelVertCount = 0
        activeMeshRef = null; activeEnvPreset = null
        faceSlots.reset(); bevelSlots.reset()
    }
}
