package com.zenith.studio.text3d

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class Text3DTrimmedExport(
    val bitmap: Bitmap,
    val posX: Float,
    val posY: Float,
    val width: Float,
    val height: Float
)

/**
 * Independent per-zone uploaded image texture & bump assets (Front Face vs. Sides & Bevel).
 */
data class Text3DZoneTextureAssets(
    val customAlbedoBitmap: Bitmap? = null,
    val customBumpNormalBytes: ByteArray? = null,
    val customBumpWidth: Int = 0,
    val customBumpHeight: Int = 0
)

/**
 * Render-on-Demand OpenGL ES 2.0 Hardware PBR Renderer for 3D Text Studio
 * with dual-zone (Face vs. Sides & Bevel) materials, translucent glass/transmission/iridescence,
 * shader-based NPOT-safe UV transforms, 4-light dynamic studio rig, strict GPU memory hygiene,
 * and a bit-faithful CPU PBR fallback.
 *
 * - Zero idle render loop: `renderFrame(...)` is invoked ONLY on user interaction or export.
 * - Single persistent EGL context + resizable FBO per staging modal session.
 * - All user phone textures use `GL_CLAMP_TO_EDGE` for 100% NPOT compatibility on budget Android GPUs,
 *   while `Fit to Text`, `Tile / Repeat`, and `Mirror` wrap modes run directly in the fragment shader.
 */
class Text3DPbrSession : AutoCloseable {

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var glReady = false

    private var programId = 0
    private var liquidChromeProgramId = 0
    private var carvedDiamondProgramId = 0
    private var customEnvTexId = 0
    private var fboId = 0
    private var fboColorTexId = 0
    private var fboDepthRbId = 0
    private var fboWidth = 0
    private var fboHeight = 0

    // Uploaded GPU mesh buffer (9 floats = 36 bytes stride: pos3, norm3, uv2, innerRim1)
    private var activeMeshRef: Text3DMesh? = null
    private var vboVertexId = 0
    private var uploadedFaceVertCount = 0
    private var uploadedBevelVertCount = 0

    // Uploaded GPU Environment textures (explicitly deleted before replacement)
    private var activeEnvPreset: Text3DEnvPreset? = null
    private var envSharpTexId = 0
    private var envRoughTexId = 0

    // Per-zone GPU texture slots (0 = Face, 1 = Bevel) with explicit glDeleteTextures hygiene
    private class ZoneGpuSlots {
        var activeAlbedoBitmapRef: Bitmap? = null
        var albedoTexId: Int = 0
        var activeNormalKey: Any? = null
        var normalTexId: Int = 0
        var activeProcAlbedoKey: Any? = null
        var procAlbedoTexId: Int = 0
        var activeMatCapPreset: Text3DMatCapPreset? = null
        var matCapTexId: Int = 0

        fun deleteAll() {
            if (albedoTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(albedoTexId), 0)
                albedoTexId = 0
            }
            if (normalTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(normalTexId), 0)
                normalTexId = 0
            }
            if (procAlbedoTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(procAlbedoTexId), 0)
                procAlbedoTexId = 0
            }
            if (matCapTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(matCapTexId), 0)
                matCapTexId = 0
            }
            resetHandlesOnly()
        }

        fun resetHandlesOnly() {
            albedoTexId = 0
            normalTexId = 0
            procAlbedoTexId = 0
            matCapTexId = 0
            activeAlbedoBitmapRef = null
            activeNormalKey = null
            activeProcAlbedoKey = null
            activeMatCapPreset = null
        }
    }

    private val faceSlots = ZoneGpuSlots()
    private val bevelSlots = ZoneGpuSlots()

    // Reusable preview readback buffers to eliminate per-frame GC allocations during orbit/slider drag
    private var readbackBuffer: ByteBuffer? = null
    private var reusableRawBytes: ByteArray? = null
    private var reusablePixels: IntArray? = null
    private var reusablePreviewBitmap: Bitmap? = null

    init {
        initEglAndShader()
    }

    private fun initEglAndShader() {
        runCatching {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return
            val ver = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, ver, 0, ver, 1)) return

            val configAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
                numConfigs[0] <= 0
            ) {
                return
            }
            val cfg = configs[0] ?: return
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, cfg, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return

            val surfAttribs = intArrayOf(EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreatePbufferSurface(eglDisplay, cfg, surfAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return

            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return

            val prog = compileProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            if (prog == 0) return
            programId = prog
            glReady = true
        }
    }

    /**
     * EGL context-lost recovery guard: tears down dead handles and attempts a clean
     * one-shot EGL + shader rebuild so low-end devices recover instead of crashing to artboard.
     */
    private fun recoverEglContext(): Boolean {
        runCatching {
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
        glReady = false
        programId = 0
        liquidChromeProgramId = 0
        carvedDiamondProgramId = 0
        customEnvTexId = 0
        fboId = 0; fboColorTexId = 0; fboDepthRbId = 0; fboWidth = 0; fboHeight = 0
        vboVertexId = 0; envSharpTexId = 0; envRoughTexId = 0
        uploadedFaceVertCount = 0; uploadedBevelVertCount = 0
        activeMeshRef = null; activeEnvPreset = null
        faceSlots.resetHandlesOnly()
        bevelSlots.resetHandlesOnly()
        initEglAndShader()
        return glReady
    }

    private fun ensureEglContextReady(): Boolean {
        if (!glReady) return false
        val madeCurrent = EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
        val eglErr = EGL14.eglGetError()
        if (madeCurrent && eglErr == EGL14.EGL_SUCCESS) return true
        // Context lost or surface invalidated: recover once cleanly
        return recoverEglContext() && EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
    }

    @Synchronized
    fun renderFrame(
        mesh: Text3DMesh,
        state: Text3DStudioState,
        widthPx: Int,
        heightPx: Int,
        faceTextures: Text3DZoneTextureAssets = Text3DZoneTextureAssets(),
        bevelTextures: Text3DZoneTextureAssets = faceTextures,
        reusePreviewBitmap: Boolean = true
    ): Bitmap {
        val w = widthPx.coerceIn(64, 2048)
        val h = heightPx.coerceIn(64, 2048)

        if (mesh.isEmpty) {
            return obtainTargetBitmap(w, h, reusePreviewBitmap).apply { eraseColor(0) }
        }

        val envMap = Text3DProceduralAssets.getOrBakeEnvMap(state.envPreset)
        val faceMat = state.faceMaterial
        val bevelMat = state.resolvedBevelMaterial()
        val effectiveBevelTex = if (state.isDualZoneMaterial) bevelTextures else faceTextures

        val faceProcMap = resolveProceduralMap(faceMat, faceTextures)
        val bevelProcMap = if (state.isDualZoneMaterial) {
            resolveProceduralMap(bevelMat, effectiveBevelTex)
        } else {
            faceProcMap
        }

        if (ensureEglContextReady()) {
            val glBmp = runCatching {
                renderOnGpu(
                    mesh = mesh,
                    state = state,
                    w = w,
                    h = h,
                    envMap = envMap,
                    faceMat = faceMat,
                    bevelMat = bevelMat,
                    faceProcMap = faceProcMap,
                    bevelProcMap = bevelProcMap,
                    faceTextures = faceTextures,
                    bevelTextures = effectiveBevelTex,
                    reusePreviewBitmap = reusePreviewBitmap
                )
            }.getOrElse {
                // Retry once after EGL context recovery before falling back to CPU PBR
                if (recoverEglContext()) {
                    runCatching {
                        renderOnGpu(
                            mesh = mesh,
                            state = state,
                            w = w,
                            h = h,
                            envMap = envMap,
                            faceMat = faceMat,
                            bevelMat = bevelMat,
                            faceProcMap = faceProcMap,
                            bevelProcMap = bevelProcMap,
                            faceTextures = faceTextures,
                            bevelTextures = effectiveBevelTex,
                            reusePreviewBitmap = reusePreviewBitmap
                        )
                    }.getOrNull()
                } else null
            }
            if (glBmp != null) return glBmp
        }

        // Software PBR / MatCap fallback (guarantees rendering on Robolectric/headless or constrained drivers)
        return renderMeshSoftwarePbr(
            mesh = mesh,
            state = state,
            w = w,
            h = h,
            envMap = envMap,
            faceProcMap = faceProcMap,
            bevelProcMap = bevelProcMap,
            faceTextures = faceTextures,
            bevelTextures = effectiveBevelTex,
            targetBitmap = obtainTargetBitmap(w, h, reusePreviewBitmap)
        )
    }

    private fun resolveProceduralMap(
        mat: Text3DZoneMaterial,
        textures: Text3DZoneTextureAssets
    ): ProceduralSurfaceMap? {
        if (mat.renderMode == Text3DRenderMode.MATCAP) return null
        if (mat.proceduralTexture == Text3DProceduralTexture.NONE) return null
        // Still generate procedural map if procedural albedo is requested even when custom bump exists
        if (textures.customBumpNormalBytes != null && !mat.useProceduralAlbedo) return null
        return Text3DProceduralAssets.getOrGenerateSurfaceMap(
            type = mat.proceduralTexture,
            contrast = mat.proceduralContrast,
            colorAArgb = mat.proceduralColorAArgb,
            colorBArgb = mat.proceduralColorBArgb,
            roughnessStrength = mat.roughnessStrength
        )
    }

    private fun renderOnGpu(
        mesh: Text3DMesh,
        state: Text3DStudioState,
        w: Int,
        h: Int,
        envMap: ProceduralStudioEnvMap,
        faceMat: Text3DZoneMaterial,
        bevelMat: Text3DZoneMaterial,
        faceProcMap: ProceduralSurfaceMap?,
        bevelProcMap: ProceduralSurfaceMap?,
        faceTextures: Text3DZoneTextureAssets,
        bevelTextures: Text3DZoneTextureAssets,
        reusePreviewBitmap: Boolean
    ): Bitmap {
        if (!ensureFboSize(w, h)) {
            throw IllegalStateException("Framebuffer incomplete for ${w}x${h}")
        }
        uploadMeshIfNeeded(mesh)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val modelMat = FloatArray(16)
        val viewMat = FloatArray(16)
        val projMat = FloatArray(16)
        val mvMat = FloatArray(16)
        val mvpMat = FloatArray(16)
        buildCameraMatrices(state, w, h, modelMat, viewMat, projMat, mvMat, mvpMat)

        var renderedCustomShader = false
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
                renderedCustomShader = true
            }
        }

        if (!renderedCustomShader) {
            uploadEnvMapIfNeeded(envMap)
            uploadZoneTextures(faceSlots, faceMat, faceProcMap, faceTextures)
            if (state.isDualZoneMaterial) {
                uploadZoneTextures(bevelSlots, bevelMat, bevelProcMap, bevelTextures)
            }

            GLES20.glUseProgram(programId)

            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programId, "uMvp"), 1, false, mvpMat, 0)
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programId, "uModelView"), 1, false, mvMat, 0)

        // Bind global environment, lighting mode, bloom & lighting rig uniforms
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uEnvRotation"), Math.toRadians(state.envRotationDeg.toDouble()).toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uEnvIntensity"), (state.envIntensityPct / 100f).coerceIn(0f, 3.2f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uKeyIntensity"), (state.keyLightIntensityPct / 100f).coerceIn(0f, 3.2f))
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(programId, "uLightingMode"),
            if (state.lightingMode == Text3DLightingMode.COLOR) 1f else 0f
        )
        setColorUniform("uSolidLightColor", state.solidLightColorArgb)
        GLES20.glUniform1f(
            GLES20.glGetUniformLocation(programId, "uSolidLightIntensity"),
            state.solidLightIntensity.coerceIn(0.2f, 3.5f)
        )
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

        uploadCustomLightsUniforms(state.customLights, viewMat)

        // Bind environment maps on texture units 0 & 1
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, envSharpTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uEnvSharpTex"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, envRoughTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uEnvRoughTex"), 1)

        // Bind interleaved VBO: [pos3, norm3, uv2, innerRim1] = 9 floats = 36 bytes stride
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

        // Draw opaque zones first, translucent zones after so dual-zone glass + gold composites cleanly
        val totalVerts = uploadedFaceVertCount + uploadedBevelVertCount
        if (!state.isDualZoneMaterial) {
            drawMaterialPass(faceMat, faceSlots, faceTextures, startVertex = 0, vertexCount = totalVerts)
        } else {
            val faceGlass = faceMat.isTranslucent
            val bevelGlass = bevelMat.isTranslucent
            if (!faceGlass && bevelGlass) {
                if (uploadedFaceVertCount > 0) {
                    drawMaterialPass(faceMat, faceSlots, faceTextures, 0, uploadedFaceVertCount)
                }
                if (uploadedBevelVertCount > 0) {
                    drawMaterialPass(bevelMat, bevelSlots, bevelTextures, uploadedFaceVertCount, uploadedBevelVertCount)
                }
            } else if (faceGlass && !bevelGlass) {
                if (uploadedBevelVertCount > 0) {
                    drawMaterialPass(bevelMat, bevelSlots, bevelTextures, uploadedFaceVertCount, uploadedBevelVertCount)
                }
                if (uploadedFaceVertCount > 0) {
                    drawMaterialPass(faceMat, faceSlots, faceTextures, 0, uploadedFaceVertCount)
                }
            } else {
                if (uploadedBevelVertCount > 0) {
                    drawMaterialPass(bevelMat, bevelSlots, bevelTextures, uploadedFaceVertCount, uploadedBevelVertCount)
                }
                if (uploadedFaceVertCount > 0) {
                    drawMaterialPass(faceMat, faceSlots, faceTextures, 0, uploadedFaceVertCount)
                }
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
        }

        val byteCount = w * h * 4
        val buf: ByteBuffer
        val raw: ByteArray
        val pixels: IntArray
        if (reusePreviewBitmap) {
            var cachedBuf = readbackBuffer
            if (cachedBuf == null || cachedBuf.capacity() < byteCount) {
                cachedBuf = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
                readbackBuffer = cachedBuf
            }
            buf = cachedBuf
            var cachedRaw = reusableRawBytes
            if (cachedRaw == null || cachedRaw.size < byteCount) {
                cachedRaw = ByteArray(byteCount)
                reusableRawBytes = cachedRaw
            }
            raw = cachedRaw
            var cachedPx = reusablePixels
            if (cachedPx == null || cachedPx.size < w * h) {
                cachedPx = IntArray(w * h)
                reusablePixels = cachedPx
            }
            pixels = cachedPx
        } else {
            // Single-frame high-res export: use ephemeral buffers and release high-res FBO immediately after readback
            buf = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
            raw = ByteArray(byteCount)
            pixels = IntArray(w * h)
        }

        buf.position(0)
        buf.limit(byteCount)
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

        // Strict VRAM cap: immediately delete oversized export FBO so 1K/2K VRAM is reclaimed right away
        if (!reusePreviewBitmap) {
            deleteFbo()
        }

        val bmp = obtainTargetBitmap(w, h, reusePreviewBitmap)
        buf.position(0)
        buf.get(raw, 0, byteCount)
        val rowBytes = w * 4
        for (y in 0 until h) {
            val srcRow = (h - 1 - y) * rowBytes
            val dstRow = y * w
            for (x in 0 until w) {
                val s = srcRow + x * 4
                var r = raw[s].toInt() and 0xFF
                var g = raw[s + 1].toInt() and 0xFF
                var b = raw[s + 2].toInt() and 0xFF
                val a = raw[s + 3].toInt() and 0xFF
                // Un-premultiply straight alpha for translucent Diamond/Glass exports (eliminates dark PNG halos)
                if (a in 1..254) {
                    r = (r * 255 / a).coerceIn(0, 255)
                    g = (g * 255 / a).coerceIn(0, 255)
                    b = (b * 255 / a).coerceIn(0, 255)
                }
                pixels[dstRow + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    private fun drawMaterialPass(
        mat: Text3DZoneMaterial,
        slots: ZoneGpuSlots,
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

        // Bind texture units: 2=Normal, 3=Albedo, 4=ProceduralAlbedo, 5=MatCap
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
            // Mobile-safe single-pass glass / frosted acrylic: ZERO extra transmission FBO, single FrontSide draw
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

    private fun uploadCustomLightsUniforms(lights: List<Text3DStudioLight>, viewMat: FloatArray) {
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

        // Also pass view-space origin (0,0,0) so Spot lights accurately target the 3D text center
        val originWorld = floatArrayOf(0f, 0f, 0f, 1f)
        val originView = FloatArray(4)
        Matrix.multiplyMV(originView, 0, viewMat, 0, originWorld, 0)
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

    private fun ensureFboSize(w: Int, h: Int): Boolean {
        if (fboId != 0 && fboWidth == w && fboHeight == h) return true
        deleteFbo()

        val fboArr = IntArray(1)
        val texArr = IntArray(1)
        val rbArr = IntArray(1)
        GLES20.glGenFramebuffers(1, fboArr, 0)
        GLES20.glGenTextures(1, texArr, 0)
        GLES20.glGenRenderbuffers(1, rbArr, 0)

        fboId = fboArr[0]
        fboColorTexId = texArr[0]
        fboDepthRbId = rbArr[0]
        fboWidth = w
        fboHeight = h

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboColorTexId)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, fboDepthRbId)
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, w, h)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, fboColorTexId, 0)
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, fboDepthRbId)
        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            deleteFbo()
            return false
        }
        return true
    }

    private fun deleteFbo() {
        if (fboColorTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(fboColorTexId), 0)
            fboColorTexId = 0
        }
        if (fboDepthRbId != 0) {
            GLES20.glDeleteRenderbuffers(1, intArrayOf(fboDepthRbId), 0)
            fboDepthRbId = 0
        }
        if (fboId != 0) {
            GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
            fboId = 0
        }
        fboWidth = 0
        fboHeight = 0
    }

    private fun uploadMeshIfNeeded(mesh: Text3DMesh) {
        if (activeMeshRef === mesh && vboVertexId != 0) return

        // Strict GPU memory hygiene: delete old VBO before uploading replacement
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

        // Env maps are power-of-two (256x128)
        envSharpTexId = uploadRgbaTexture(envMap.sharpRgba, envMap.width, envMap.height, repeat = true)
        envRoughTexId = uploadRgbaTexture(envMap.roughRgba, envMap.width, envMap.height, repeat = true)
        activeEnvPreset = envMap.preset
    }

    private fun uploadZoneTextures(
        slots: ZoneGpuSlots,
        mat: Text3DZoneMaterial,
        proceduralMap: ProceduralSurfaceMap?,
        textures: Text3DZoneTextureAssets
    ) {
        // 1. Custom Phone Albedo Photo — ALWAYS CLAMP_TO_EDGE for NPOT safety (wrap handled in shader)
        val bmp = textures.customAlbedoBitmap
        if (bmp !== slots.activeAlbedoBitmapRef) {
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
            slots.activeAlbedoBitmapRef = bmp
        }

        // 2. Normal / Bump Map (custom bump uses CLAMP_TO_EDGE + shader fract for NPOT safety; procedural is 256x256 POT)
        val normKey: Any? = if (mat.renderMode == Text3DRenderMode.MATCAP) null else (textures.customBumpNormalBytes ?: proceduralMap?.key)
        if (normKey != slots.activeNormalKey) {
            if (slots.normalTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(slots.normalTexId), 0)
                slots.normalTexId = 0
            }
            slots.normalTexId = when {
                mat.renderMode == Text3DRenderMode.MATCAP -> 0
                textures.customBumpNormalBytes != null && textures.customBumpWidth > 0 && textures.customBumpHeight > 0 ->
                    uploadRgbaTexture(
                        textures.customBumpNormalBytes,
                        textures.customBumpWidth,
                        textures.customBumpHeight,
                        repeat = false
                    )
                proceduralMap != null ->
                    uploadRgbaTexture(proceduralMap.rgbaBytes, proceduralMap.size, proceduralMap.size, repeat = true)
                else -> 0
            }
            slots.activeNormalKey = normKey
        }

        // 3. Procedural Dual-Color Albedo Map (256x256 POT)
        val procAlbedoKey: Any? = if (mat.renderMode == Text3DRenderMode.MATCAP) null else proceduralMap?.key
        if (procAlbedoKey != slots.activeProcAlbedoKey) {
            if (slots.procAlbedoTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(slots.procAlbedoTexId), 0)
                slots.procAlbedoTexId = 0
            }
            slots.procAlbedoTexId = if (mat.renderMode != Text3DRenderMode.MATCAP && proceduralMap != null) {
                uploadRgbaTexture(proceduralMap.albedoRgbaBytes, proceduralMap.size, proceduralMap.size, repeat = true)
            } else 0
            slots.activeProcAlbedoKey = procAlbedoKey
        }

        // 4. Ultra-Fast 256x256 Spherical MatCap Texture (explicitly deleted on preset switch)
        val targetMatCap = if (mat.renderMode == Text3DRenderMode.MATCAP) mat.matCapPreset else null
        if (targetMatCap != slots.activeMatCapPreset) {
            if (slots.matCapTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(slots.matCapTexId), 0)
                slots.matCapTexId = 0
            }
            if (targetMatCap != null) {
                val mc = Text3DProceduralAssets.getOrGenerateMatCap(targetMatCap)
                slots.matCapTexId = uploadRgbaTexture(mc.rgbaBytes, mc.size, mc.size, repeat = false)
            }
            slots.activeMatCapPreset = targetMatCap
        }
    }

    private fun uploadRgbaTexture(rgba: ByteArray, w: Int, h: Int, repeat: Boolean): Int {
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

    private fun obtainTargetBitmap(w: Int, h: Int, reusePreview: Boolean): Bitmap {
        if (!reusePreview) {
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }
        val existing = reusablePreviewBitmap
        if (existing != null && !existing.isRecycled && existing.width == w && existing.height == h) {
            return existing
        }
        if (existing != null && !existing.isRecycled) existing.recycle()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { reusablePreviewBitmap = it }
    }

    @Synchronized
    override fun close() {
        runCatching {
            if (glReady && EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                deleteFbo()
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
        glReady = false
        vboVertexId = 0; envSharpTexId = 0; envRoughTexId = 0; customEnvTexId = 0
        programId = 0; liquidChromeProgramId = 0; carvedDiamondProgramId = 0
        uploadedFaceVertCount = 0; uploadedBevelVertCount = 0
        activeMeshRef = null; activeEnvPreset = null
        readbackBuffer = null
        reusableRawBytes = null
        reusablePixels = null
        reusablePreviewBitmap?.let { if (!it.isRecycled) it.recycle() }
        reusablePreviewBitmap = null
    }

    companion object {
        internal fun compileProgram(vsSrc: String, fsSrc: String): Int {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
            if (vs == 0) return 0
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
            if (fs == 0) {
                GLES20.glDeleteShader(vs)
                return 0
            }
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            val linkStatus = IntArray(1)
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            if (linkStatus[0] == 0) {
                GLES20.glDeleteProgram(prog)
                return 0
            }
            return prog
        }

        private fun compileShader(type: Int, src: String): Int {
            val id = GLES20.glCreateShader(type)
            GLES20.glShaderSource(id, src)
            GLES20.glCompileShader(id)
            val status = IntArray(1)
            GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                GLES20.glDeleteShader(id)
                return 0
            }
            return id
        }

        internal fun buildCameraMatrices(
            state: Text3DStudioState,
            w: Int,
            h: Int,
            modelMat: FloatArray,
            viewMat: FloatArray,
            projMat: FloatArray,
            mvMat: FloatArray,
            mvpMat: FloatArray
        ) {
            val aspect = w.toFloat() / h.coerceAtLeast(1).toFloat()
            val zoom = state.cameraZoom.coerceIn(0.30f, 3.5f)

            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, state.panXNorm * 1.4f, -state.panYNorm * 1.4f, 0f)
            Matrix.rotateM(modelMat, 0, state.rotXDeg, 1f, 0f, 0f)
            Matrix.rotateM(modelMat, 0, state.rotYDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMat, 0, state.rotZDeg, 0f, 0f, 1f)

            val camDist = 3.2f / zoom
            Matrix.setLookAtM(viewMat, 0, 0f, 0f, camDist, 0f, 0f, 0f, 0f, 1f, 0f)

            if (state.projection == Text3DProjection.ORTHOGRAPHIC) {
                val halfH = 1.15f / zoom
                val halfW = halfH * aspect
                Matrix.orthoM(projMat, 0, -halfW, halfW, -halfH, halfH, 0.1f, 20f)
            } else {
                val fov = state.cameraFovDeg.coerceIn(18f, 75f)
                Matrix.perspectiveM(projMat, 0, fov, aspect, 0.1f, 25f)
            }

            Matrix.multiplyMM(mvMat, 0, viewMat, 0, modelMat, 0)
            Matrix.multiplyMM(mvpMat, 0, projMat, 0, mvMat, 0)
        }

        /**
         * Projects a studio world-space coordinate (such as a custom light position or origin)
         * into Compose viewport pixel coordinates for interactive Light Gizmo overlay rendering.
         * Never renders into the OpenGL export FBO, guaranteeing gizmos never leak into exported PNGs.
         */
        fun projectWorldPointToViewport(
            worldX: Float,
            worldY: Float,
            worldZ: Float,
            state: Text3DStudioState,
            viewportW: Float,
            viewportH: Float
        ): Pair<Float, Float>? {
            if (viewportW <= 1f || viewportH <= 1f) return null
            val modelMat = FloatArray(16)
            val viewMat = FloatArray(16)
            val projMat = FloatArray(16)
            val mvMat = FloatArray(16)
            val mvpMat = FloatArray(16)
            buildCameraMatrices(state, viewportW.roundToInt(), viewportH.roundToInt(), modelMat, viewMat, projMat, mvMat, mvpMat)

            val vpMat = FloatArray(16)
            Matrix.multiplyMM(vpMat, 0, projMat, 0, viewMat, 0)
            val worldPt = floatArrayOf(worldX, worldY, worldZ, 1f)
            val clipPt = FloatArray(4)
            Matrix.multiplyMV(clipPt, 0, vpMat, 0, worldPt, 0)
            if (clipPt[3] <= 0.05f) return null
            val ndcX = clipPt[0] / clipPt[3]
            val ndcY = clipPt[1] / clipPt[3]
            val sx = (ndcX * 0.5f + 0.5f) * viewportW
            val sy = (0.5f - ndcY * 0.5f) * viewportH
            return sx to sy
        }

        /**
         * Fast alpha-channel bounding-box scan to auto-trim transparent margins with a
         * 4px safety padding and map the resulting tight PNG onto the active 2D artboard.
         */
        fun autoTrimTransparentBitmap(
            renderedBmp: Bitmap,
            artboardWidthPx: Int,
            artboardHeightPx: Int,
            safetyPaddingPx: Int = 4
        ): Text3DTrimmedExport {
            val w = renderedBmp.width.coerceAtLeast(1)
            val h = renderedBmp.height.coerceAtLeast(1)
            val abW = artboardWidthPx.coerceAtLeast(64).toFloat()
            val abH = artboardHeightPx.coerceAtLeast(64).toFloat()

            val pixels = IntArray(w * h)
            renderedBmp.getPixels(pixels, 0, w, 0, 0, w, h)

            var minX = w
            var minY = h
            var maxX = -1
            var maxY = -1
            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) {
                    if (((pixels[rowOff + x] ushr 24) and 0xFF) > 4) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }

            if (maxX < minX || maxY < minY) {
                val fallbackSize = min(abW, abH) * 0.55f
                return Text3DTrimmedExport(
                    bitmap = renderedBmp,
                    posX = (abW - fallbackSize) * 0.5f,
                    posY = (abH - fallbackSize) * 0.5f,
                    width = fallbackSize,
                    height = fallbackSize
                )
            }

            val pad = safetyPaddingPx.coerceAtLeast(0)
            val left = (minX - pad).coerceAtLeast(0)
            val top = (minY - pad).coerceAtLeast(0)
            val right = (maxX + pad).coerceAtMost(w - 1)
            val bottom = (maxY + pad).coerceAtMost(h - 1)
            val cropW = (right - left + 1).coerceAtLeast(1)
            val cropH = (bottom - top + 1).coerceAtLeast(1)

            val trimmedBmp = if (left == 0 && top == 0 && cropW == w && cropH == h) {
                renderedBmp
            } else {
                com.zenith.studio.domain.rendering.BitmapBoundsGuard.safeCreateSubBitmap(renderedBmp, left, top, cropW, cropH)
            }

            val targetMaxW = abW * 0.82f
            val targetMaxH = abH * 0.62f
            val fitScale = min(targetMaxW / cropW.toFloat(), targetMaxH / cropH.toFloat())
            val outW = (cropW * fitScale).coerceAtLeast(24f)
            val outH = (cropH * fitScale).coerceAtLeast(24f)
            return Text3DTrimmedExport(
                bitmap = trimmedBmp,
                posX = (abW - outW) * 0.5f,
                posY = (abH - outH) * 0.5f,
                width = outW,
                height = outH
            )
        }

        private class PreparedCpuZone(
            val mat: Text3DZoneMaterial,
            val baseR: Float,
            val baseG: Float,
            val baseB: Float,
            val tintR: Float,
            val tintG: Float,
            val tintB: Float,
            val attenR: Float,
            val attenG: Float,
            val attenB: Float,
            val sheenR: Float,
            val sheenG: Float,
            val sheenB: Float,
            val emissiveR: Float,
            val emissiveG: Float,
            val emissiveB: Float,
            val albedoPx: IntArray?,
            val albedoW: Int,
            val albedoH: Int,
            val procAlbedoBytes: ByteArray?,
            val procAlbedoSize: Int,
            val normBytes: ByteArray?,
            val normW: Int,
            val normH: Int,
            val bumpAmt: Float,
            val cosUvRot: Float,
            val sinUvRot: Float,
            val matCapMap: ProceduralMatCapMap?
        )

        private fun prepareCpuZone(
            mat: Text3DZoneMaterial,
            procMap: ProceduralSurfaceMap?,
            textures: Text3DZoneTextureAssets
        ): PreparedCpuZone {
            val bmp = textures.customAlbedoBitmap?.takeIf { !it.isRecycled }
            val aW = bmp?.width ?: 0
            val aH = bmp?.height ?: 0
            val aPx = if (bmp != null && aW > 0 && aH > 0) {
                IntArray(aW * aH).also { bmp.getPixels(it, 0, aW, 0, 0, aW, aH) }
            } else null

            val nBytes = if (mat.renderMode == Text3DRenderMode.MATCAP) null else (textures.customBumpNormalBytes ?: procMap?.rgbaBytes)
            val nW = if (textures.customBumpNormalBytes != null) textures.customBumpWidth else (procMap?.size ?: 0)
            val nH = if (textures.customBumpNormalBytes != null) textures.customBumpHeight else (procMap?.size ?: 0)
            val bAmt = if (nBytes != null && nW > 0 && nH > 0) mat.bumpStrength else 0f

            val rad = Math.toRadians(mat.uvTransform.rotationDeg.toDouble()).toFloat()
            val mcMap = if (mat.renderMode == Text3DRenderMode.MATCAP) {
                Text3DProceduralAssets.getOrGenerateMatCap(mat.matCapPreset)
            } else null
            return PreparedCpuZone(
                mat = mat,
                baseR = ((mat.baseColorArgb ushr 16) and 0xFFL) / 255f,
                baseG = ((mat.baseColorArgb ushr 8) and 0xFFL) / 255f,
                baseB = (mat.baseColorArgb and 0xFFL) / 255f,
                tintR = ((mat.uvTransform.tintColorArgb ushr 16) and 0xFFL) / 255f,
                tintG = ((mat.uvTransform.tintColorArgb ushr 8) and 0xFFL) / 255f,
                tintB = (mat.uvTransform.tintColorArgb and 0xFFL) / 255f,
                attenR = ((mat.attenuationColorArgb ushr 16) and 0xFFL) / 255f,
                attenG = ((mat.attenuationColorArgb ushr 8) and 0xFFL) / 255f,
                attenB = (mat.attenuationColorArgb and 0xFFL) / 255f,
                sheenR = ((mat.sheenColorArgb ushr 16) and 0xFFL) / 255f,
                sheenG = ((mat.sheenColorArgb ushr 8) and 0xFFL) / 255f,
                sheenB = (mat.sheenColorArgb and 0xFFL) / 255f,
                emissiveR = ((mat.emissiveColorArgb ushr 16) and 0xFFL) / 255f,
                emissiveG = ((mat.emissiveColorArgb ushr 8) and 0xFFL) / 255f,
                emissiveB = (mat.emissiveColorArgb and 0xFFL) / 255f,
                albedoPx = aPx,
                albedoW = aW,
                albedoH = aH,
                procAlbedoBytes = if (aPx == null && mat.useProceduralAlbedo && mcMap == null) procMap?.albedoRgbaBytes else null,
                procAlbedoSize = procMap?.size ?: 0,
                normBytes = nBytes,
                normW = nW,
                normH = nH,
                bumpAmt = bAmt,
                cosUvRot = cos(rad),
                sinUvRot = sin(rad),
                matCapMap = mcMap
            )
        }

        private fun wrapCoord(v: Float, mode: Int): Float = when (mode) {
            1 -> ((v % 1f) + 1f) % 1f
            2 -> {
                val t = ((v % 2f) + 2f) % 2f
                if (t > 1f) 2f - t else t
            }
            else -> v.coerceIn(0f, 1f)
        }

        /**
         * Bit-faithful CPU Z-buffer Cook-Torrance PBR fallback supporting dual zones,
         * glass/transmission/iridescence, UV transforms, inner bevel rim, and 4 dynamic studio lights.
         */
        fun renderMeshSoftwarePbr(
            mesh: Text3DMesh,
            state: Text3DStudioState,
            w: Int,
            h: Int,
            envMap: ProceduralStudioEnvMap,
            faceProcMap: ProceduralSurfaceMap?,
            bevelProcMap: ProceduralSurfaceMap?,
            faceTextures: Text3DZoneTextureAssets,
            bevelTextures: Text3DZoneTextureAssets,
            targetBitmap: Bitmap
        ): Bitmap {
            if (state.shaderMode != Text3DShaderMode.PBR) {
                return Text3DCustomShaders.renderCustomShaderSoftware(mesh, state, w, h, targetBitmap)
            }
            val colorBuf = IntArray(w * h)
            val zBuf = FloatArray(w * h) { Float.POSITIVE_INFINITY }

            val modelMat = FloatArray(16)
            val viewMat = FloatArray(16)
            val projMat = FloatArray(16)
            val mvMat = FloatArray(16)
            val mvpMat = FloatArray(16)
            buildCameraMatrices(state, w, h, modelMat, viewMat, projMat, mvMat, mvpMat)

            val vCount = mesh.vertexCount
            val sx = FloatArray(vCount)
            val sy = FloatArray(vCount)
            val sz = FloatArray(vCount)
            val vpX = FloatArray(vCount)
            val vpY = FloatArray(vCount)
            val vpZ = FloatArray(vCount)
            val vnX = FloatArray(vCount)
            val vnY = FloatArray(vCount)
            val vnZ = FloatArray(vCount)

            val tmpPos = FloatArray(4)
            val outMv = FloatArray(4)
            val outClip = FloatArray(4)

            for (i in 0 until vCount) {
                tmpPos[0] = mesh.positions[i * 3]
                tmpPos[1] = mesh.positions[i * 3 + 1]
                tmpPos[2] = mesh.positions[i * 3 + 2]
                tmpPos[3] = 1f
                Matrix.multiplyMV(outMv, 0, mvMat, 0, tmpPos, 0)
                vpX[i] = outMv[0]; vpY[i] = outMv[1]; vpZ[i] = outMv[2]
                Matrix.multiplyMV(outClip, 0, mvpMat, 0, tmpPos, 0)
                val invW = if (abs(outClip[3]) > 1e-5f) 1f / outClip[3] else 1f
                sx[i] = (outClip[0] * invW * 0.5f + 0.5f) * w
                sy[i] = (0.5f - outClip[1] * invW * 0.5f) * h
                sz[i] = outClip[2] * invW

                val nx = mesh.normals[i * 3]
                val ny = mesh.normals[i * 3 + 1]
                val nz = mesh.normals[i * 3 + 2]
                val rnx = mvMat[0] * nx + mvMat[4] * ny + mvMat[8] * nz
                val rny = mvMat[1] * nx + mvMat[5] * ny + mvMat[9] * nz
                val rnz = mvMat[2] * nx + mvMat[6] * ny + mvMat[10] * nz
                val nLen = sqrt(rnx * rnx + rny * rny + rnz * rnz).coerceAtLeast(1e-5f)
                vnX[i] = rnx / nLen; vnY[i] = rny / nLen; vnZ[i] = rnz / nLen
            }

            val faceZone = prepareCpuZone(state.faceMaterial, faceProcMap, faceTextures)
            val bevelZone = if (state.isDualZoneMaterial) {
                prepareCpuZone(state.resolvedBevelMaterial(), bevelProcMap, bevelTextures)
            } else faceZone

            val rimR = ((state.rimLightColorArgb ushr 16) and 0xFFL) / 255f
            val rimG = ((state.rimLightColorArgb ushr 8) and 0xFFL) / 255f
            val rimB = (state.rimLightColorArgb and 0xFFL) / 255f
            val innerRimR = ((state.innerBevel.rimColorArgb ushr 16) and 0xFFL) / 255f
            val innerRimG = ((state.innerBevel.rimColorArgb ushr 8) and 0xFFL) / 255f
            val innerRimB = (state.innerBevel.rimColorArgb and 0xFFL) / 255f
            val innerRimEmissive = if (state.innerBevel.enabled) state.innerBevel.rimEmissive.coerceIn(0f, 2.5f) else 0f

            val envGain = (state.envIntensityPct / 100f).coerceIn(0f, 3.2f)
            val keyGain = (state.keyLightIntensityPct / 100f).coerceIn(0f, 3.2f)
            val isColorMode = state.lightingMode == Text3DLightingMode.COLOR
            val solidR = ((state.solidLightColorArgb ushr 16) and 0xFFL) / 255f
            val solidG = ((state.solidLightColorArgb ushr 8) and 0xFFL) / 255f
            val solidB = (state.solidLightColorArgb and 0xFFL) / 255f
            val solidGain = state.solidLightIntensity.coerceIn(0.2f, 3.5f)
            val bloomGain = if (state.bloomEnabled) state.bloomIntensity.coerceIn(0f, 3.0f) else 0f
            val envRotRad = Math.toRadians(state.envRotationDeg.toDouble()).toFloat()
            val cosRot = cos(envRotRad)
            val sinRot = sin(envRotRad)

            // Pre-transform up to 4 custom studio lights into view space
            val activeLights = state.customLights.take(Text3DStudioLight.MAX_LIGHTS)
            val lCount = activeLights.size
            val lType = IntArray(lCount)
            val lX = FloatArray(lCount)
            val lY = FloatArray(lCount)
            val lZ = FloatArray(lCount)
            val lR = FloatArray(lCount)
            val lG = FloatArray(lCount)
            val lB = FloatArray(lCount)
            val lInt = FloatArray(lCount)
            val lTmpIn = FloatArray(4)
            val lTmpOut = FloatArray(4)
            for (li in 0 until lCount) {
                val lt = activeLights[li]
                lType[li] = lt.type.shaderType
                lTmpIn[0] = lt.x; lTmpIn[1] = lt.y; lTmpIn[2] = lt.z; lTmpIn[3] = 1f
                Matrix.multiplyMV(lTmpOut, 0, viewMat, 0, lTmpIn, 0)
                lX[li] = lTmpOut[0]; lY[li] = lTmpOut[1]; lZ[li] = lTmpOut[2]
                lR[li] = ((lt.colorArgb ushr 16) and 0xFFL) / 255f
                lG[li] = ((lt.colorArgb ushr 8) and 0xFFL) / 255f
                lB[li] = (lt.colorArgb and 0xFFL) / 255f
                lInt[li] = (lt.intensityPct / 100f).coerceIn(0f, 5.0f)
            }
            val origView = FloatArray(4)
            Matrix.multiplyMV(origView, 0, viewMat, 0, floatArrayOf(0f, 0f, 0f, 1f), 0)

            val envSample = FloatArray(3)
            val refrSample = FloatArray(3)
            val ccSample = FloatArray(3)
            val rimFlags = mesh.innerRimFlags
            val faceEnd = mesh.faceIndexCount.coerceIn(0, mesh.indices.size)

            var tri = 0
            while (tri + 2 < mesh.indices.size) {
                val zone = if (tri < faceEnd) faceZone else bevelZone
                val mat = zone.mat
                val i0 = mesh.indices[tri]
                val i1 = mesh.indices[tri + 1]
                val i2 = mesh.indices[tri + 2]
                tri += 3

                val x0 = sx[i0]; val y0 = sy[i0]
                val x1 = sx[i1]; val y1 = sy[i1]
                val x2 = sx[i2]; val y2 = sy[i2]

                val area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0)
                if (abs(area) < 0.05f) continue
                val invArea = 1f / area

                val minBx = max(0, min(x0, min(x1, x2)).toInt())
                val maxBx = min(w - 1, max(x0, max(x1, x2)).toInt() + 1)
                val minBy = max(0, min(y0, min(y1, y2)).toInt())
                val maxBy = min(h - 1, max(y0, max(y1, y2)).toInt() + 1)

                val metalness = mat.metalness.coerceIn(0f, 1f)
                val roughness = mat.roughness.coerceIn(0.03f, 1f)
                val clearcoat = mat.clearcoat.coerceIn(0f, 1f)
                val transmission = mat.transmission.coerceIn(0f, 1f)
                val ior = mat.ior.coerceIn(1.0f, 2.4f)
                val f0Dielectric = ((ior - 1f) / (ior + 1f)).pow(2).coerceIn(0.02f, 0.25f)
                val uvScale = mat.uvTransform.scale.coerceIn(0.1f, 5.0f)
                val wrapMode = mat.uvTransform.fitMode.shaderMode
                val procScale = mat.proceduralScale.coerceIn(0.1f, 6.0f)

                for (py in minBy..maxBy) {
                    val fpy = py + 0.5f
                    val rowOff = py * w
                    for (px in minBx..maxBx) {
                        val fpx = px + 0.5f
                        val w0 = ((x1 - fpx) * (y2 - fpy) - (y1 - fpy) * (x2 - fpx)) * invArea
                        val w1 = ((x2 - fpx) * (y0 - fpy) - (y2 - fpy) * (x0 - fpx)) * invArea
                        val w2 = 1f - w0 - w1
                        if (w0 < -1e-4f || w1 < -1e-4f || w2 < -1e-4f) continue

                        val z = w0 * sz[i0] + w1 * sz[i1] + w2 * sz[i2]
                        val idx = rowOff + px
                        if (z >= zBuf[idx]) continue
                        zBuf[idx] = z

                        var nx = w0 * vnX[i0] + w1 * vnX[i1] + w2 * vnX[i2]
                        var ny = w0 * vnY[i0] + w1 * vnY[i1] + w2 * vnY[i2]
                        var nz = w0 * vnZ[i0] + w1 * vnZ[i1] + w2 * vnZ[i2]
                        val rawU = w0 * mesh.uvs[i0 * 2] + w1 * mesh.uvs[i1 * 2] + w2 * mesh.uvs[i2 * 2]
                        val rawV = w0 * mesh.uvs[i0 * 2 + 1] + w1 * mesh.uvs[i1 * 2 + 1] + w2 * mesh.uvs[i2 * 2 + 1]
                        val fragX = w0 * vpX[i0] + w1 * vpX[i1] + w2 * vpX[i2]
                        val fragY = w0 * vpY[i0] + w1 * vpY[i1] + w2 * vpY[i2]
                        val fragZ = w0 * vpZ[i0] + w1 * vpZ[i1] + w2 * vpZ[i2]
                        val rimWeight = if (i0 < rimFlags.size && i1 < rimFlags.size && i2 < rimFlags.size) {
                            w0 * rimFlags[i0] + w1 * rimFlags[i1] + w2 * rimFlags[i2]
                        } else 0f

                        var localRough = roughness
                        if (zone.bumpAmt > 0.001f && zone.normBytes != null) {
                            val nu = ((((rawU * procScale) % 1f) + 1f) % 1f * (zone.normW - 1)).toInt()
                            val nv = ((((rawV * procScale) % 1f) + 1f) % 1f * (zone.normH - 1)).toInt()
                            val nOff = (nv * zone.normW + nu) * 4
                            val bnx = ((zone.normBytes[nOff].toInt() and 0xFF) / 127.5f - 1f) * zone.bumpAmt * 0.55f
                            val bny = ((zone.normBytes[nOff + 1].toInt() and 0xFF) / 127.5f - 1f) * zone.bumpAmt * 0.55f
                            val rMod = ((zone.normBytes[nOff + 3].toInt() and 0xFF) / 255f) * 1.5f
                            nx += bnx; ny += bny
                            localRough = (roughness * rMod).coerceIn(0.03f, 1f)
                        }
                        val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                        nx /= nl; ny /= nl; nz /= nl
                        if (nz < 0f) { nx = -nx; ny = -ny; nz = -nz }

                        var ar = zone.baseR; var ag = zone.baseG; var ab = zone.baseB
                        if (zone.albedoPx != null) {
                            val cu = rawU - 0.5f
                            val cv = rawV - 0.5f
                            val ru = (cu * zone.cosUvRot - cv * zone.sinUvRot) / uvScale + 0.5f - mat.uvTransform.offsetX
                            val rv = (cu * zone.sinUvRot + cv * zone.cosUvRot) / uvScale + 0.5f - mat.uvTransform.offsetY
                            val wu = wrapCoord(ru, wrapMode)
                            val wv = wrapCoord(rv, wrapMode)
                            val au = (wu * (zone.albedoW - 1)).roundToInt().coerceIn(0, zone.albedoW - 1)
                            val av = (wv * (zone.albedoH - 1)).roundToInt().coerceIn(0, zone.albedoH - 1)
                            val ac = zone.albedoPx[av * zone.albedoW + au]
                            ar = (((ac ushr 16) and 0xFF) / 255f) * zone.tintR
                            ag = (((ac ushr 8) and 0xFF) / 255f) * zone.tintG
                            ab = ((ac and 0xFF) / 255f) * zone.tintB
                        } else if (zone.procAlbedoBytes != null && zone.procAlbedoSize > 0) {
                            val ps = zone.procAlbedoSize
                            val pu = ((((rawU * procScale) % 1f) + 1f) % 1f * (ps - 1)).toInt()
                            val pv = ((((rawV * procScale) % 1f) + 1f) % 1f * (ps - 1)).toInt()
                            val pOff = (pv * ps + pu) * 4
                            ar *= (zone.procAlbedoBytes[pOff].toInt() and 0xFF) / 255f
                            ag *= (zone.procAlbedoBytes[pOff + 1].toInt() and 0xFF) / 255f
                            ab *= (zone.procAlbedoBytes[pOff + 2].toInt() and 0xFF) / 255f
                        }

                        // View vector V = normalize(-fragPos)
                        val vLen = sqrt(fragX * fragX + fragY * fragY + fragZ * fragZ).coerceAtLeast(1e-5f)
                        val vx = -fragX / vLen; val vy = -fragY / vLen; val vz = -fragZ / vLen
                        val ndotv = (nx * vx + ny * vy + nz * vz).coerceIn(0.001f, 1f)
                        val edgeFresnel = (1f - ndotv).pow(3f)

                        // Ultra-Fast Zero-Light MatCap Mode
                        val mcMap = zone.matCapMap
                        if (mcMap != null) {
                            mcMap.sampleRgb(nx, ny, envSample)
                            val mcLum = envSample[0] * 0.299f + envSample[1] * 0.587f + envSample[2] * 0.114f
                            val specKeep = ((mcLum - 0.68f) / 0.30f).coerceIn(0f, 1f)
                            var mR = envSample[0] * (ar * (1f - specKeep) + specKeep)
                            var mG = envSample[1] * (ag * (1f - specKeep) + specKeep)
                            var mB = envSample[2] * (ab * (1f - specKeep) + specKeep)
                            if (rimWeight > 0.05f && innerRimEmissive > 0.001f) {
                                val rw = rimWeight * innerRimEmissive
                                mR = (mR + innerRimR * rw).coerceAtMost(1f)
                                mG = (mG + innerRimG * rw).coerceAtMost(1f)
                                mB = (mB + innerRimB * rw).coerceAtMost(1f)
                            }
                            val mcAlpha = if (mat.opacity < 0.995f) {
                                (mat.opacity + edgeFresnel * 0.35f).coerceIn(0.14f, 1f)
                            } else 1f
                            val fr = (mR.coerceIn(0f, 1f) * 255f).roundToInt()
                            val fg = (mG.coerceIn(0f, 1f) * 255f).roundToInt()
                            val fb = (mB.coerceIn(0f, 1f) * 255f).roundToInt()
                            val fa = (mcAlpha * 255f).roundToInt().coerceIn(0, 255)
                            colorBuf[idx] = (fa shl 24) or (fr shl 16) or (fg shl 8) or fb
                            continue
                        }

                        val rx0 = 2f * ndotv * nx - vx
                        val ry0 = 2f * ndotv * ny - vy
                        val rz0 = 2f * ndotv * nz - vz
                        val rx = rx0 * cosRot + rz0 * sinRot
                        val rz = -rx0 * sinRot + rz0 * cosRot
                        envMap.sampleRgb(rx, ry0, rz, localRough, envSample)

                        val matEnvGain = envGain * mat.envMapIntensity.coerceIn(0.2f, 3.5f) * (if (isColorMode) 0.28f else 1.0f)
                        val fresnel = (1f - ndotv).pow(4f)
                        val glassRim = (1f - ndotv).pow(2.4f)
                        val f0R = f0Dielectric * (1f - metalness) + ar * metalness
                        val f0G = f0Dielectric * (1f - metalness) + ag * metalness
                        val f0B = f0Dielectric * (1f - metalness) + ab * metalness

                        var directDiffR = 0f; var directDiffG = 0f; var directDiffB = 0f
                        var directSpecR = 0f; var directSpecG = 0f; var directSpecB = 0f
                        val specPow = (1f - localRough).pow(2f) * 96f + 6f

                        if (isColorMode) {
                            val ndotlKey = max(0f, nx * -0.45f + ny * 0.62f + nz * 0.64f)
                            val ndotlFill = max(0f, nx * 0.60f + ny * -0.25f + nz * 0.76f)
                            val specKey = max(0f, nx * -0.24f + ny * 0.34f + nz * 0.91f).pow(specPow) * (1.25f - localRough * 0.78f)
                            val diffTot = (ndotlKey * 0.95f + ndotlFill * 0.42f + 0.16f) * solidGain
                            val specTot = specKey * solidGain * 1.15f
                            directDiffR = solidR * diffTot
                            directDiffG = solidG * diffTot
                            directDiffB = solidB * diffTot
                            directSpecR = solidR * specTot
                            directSpecG = solidG * specTot
                            directSpecB = solidB * specTot
                        } else if (lCount > 0) {
                            for (li in 0 until lCount) {
                                val inten = lInt[li]
                                if (inten <= 0.001f) continue
                                val type = lType[li]
                                if (type == 3) {
                                    // FLAT shadowless fill
                                    val flatGain = inten * 0.45f
                                    directDiffR += lR[li] * flatGain
                                    directDiffG += lG[li] * flatGain
                                    directDiffB += lB[li] * flatGain
                                    continue
                                }
                                var lx: Float; var ly: Float; var lz: Float
                                var atten = 1f
                                if (type == 1) {
                                    val dl = sqrt(lX[li] * lX[li] + lY[li] * lY[li] + lZ[li] * lZ[li]).coerceAtLeast(1e-4f)
                                    lx = lX[li] / dl; ly = lY[li] / dl; lz = lZ[li] / dl
                                } else {
                                    val dx = lX[li] - fragX
                                    val dy = lY[li] - fragY
                                    val dz = lZ[li] - fragZ
                                    val distSq = dx * dx + dy * dy + dz * dz
                                    val dist = sqrt(distSq).coerceAtLeast(1e-4f)
                                    lx = dx / dist; ly = dy / dist; lz = dz / dist
                                    atten = 1f / (1f + 0.14f * dist + 0.08f * distSq)
                                    if (type == 2) {
                                        val sxD = origView[0] - lX[li]
                                        val syD = origView[1] - lY[li]
                                        val szD = origView[2] - lZ[li]
                                        val sl = sqrt(sxD * sxD + syD * syD + szD * szD).coerceAtLeast(1e-4f)
                                        val spotCos = -(lx * (sxD / sl) + ly * (syD / sl) + lz * (szD / sl))
                                        val cone = ((spotCos - 0.55f) / 0.35f).coerceIn(0f, 1f)
                                        atten *= cone * cone
                                    }
                                }
                                val ndotl = max(0f, nx * lx + ny * ly + nz * lz)
                                val hx = lx + vx; val hy = ly + vy; val hz = lz + vz
                                val hl = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(1e-4f)
                                val ndoth = max(0f, (nx * hx + ny * hy + nz * hz) / hl)
                                val spec = ndoth.pow(specPow) * (1.2f - localRough * 0.75f) * inten * atten
                                val diff = ndotl * inten * atten * 0.78f
                                directDiffR += lR[li] * diff
                                directDiffG += lG[li] * diff
                                directDiffB += lB[li] * diff
                                directSpecR += lR[li] * spec
                                directSpecG += lG[li] * spec
                                directSpecB += lB[li] * spec
                            }
                        } else {
                            val ndotl = max(0f, nx * -0.42f + ny * 0.58f + nz * 0.70f)
                            val spec = max(0f, nx * -0.22f + ny * 0.31f + nz * 0.92f).pow(specPow) * (1.2f - localRough * 0.8f) * keyGain
                            directDiffR = ndotl * keyGain * 0.85f
                            directDiffG = directDiffR; directDiffB = directDiffR
                            directSpecR = spec; directSpecG = spec; directSpecB = spec
                        }

                        val isGlass = mat.isTranslucent
                        val glassFactor = if (isGlass) max(1f - mat.opacity, transmission) else 0f
                        val kD = (1f - metalness) * (1f - glassFactor * 0.65f)
                        var outR = ar * kD * (0.20f + directDiffR) + (f0R + (1f - f0R) * fresnel) * envSample[0] * matEnvGain + directSpecR * f0R
                        var outG = ag * kD * (0.20f + directDiffG) + (f0G + (1f - f0G) * fresnel) * envSample[1] * matEnvGain + directSpecG * f0G
                        var outB = ab * kD * (0.20f + directDiffB) + (f0B + (1f - f0B) * fresnel) * envSample[2] * matEnvGain + directSpecB * f0B

                        // Crystal-Clear Single-Pass Glass: rich tinted body + vivid colored Fresnel rim edges
                        if (isGlass) {
                            val gTintR = ar * 0.78f + zone.attenR * 0.22f
                            val gTintG = ag * 0.78f + zone.attenG * 0.22f
                            val gTintB = ab * 0.78f + zone.attenB * 0.22f
                            val rimBoost = (0.26f + glassRim * 1.45f) * max(0.85f, matEnvGain * 0.50f)
                            val tintW = glassFactor * (0.24f + 0.55f * edgeFresnel)
                            outR += gTintR * rimBoost + gTintR * envSample[0] * matEnvGain * tintW
                            outG += gTintG * rimBoost + gTintG * envSample[1] * matEnvGain * tintW
                            outB += gTintB * rimBoost + gTintB * envSample[2] * matEnvGain * tintW
                        }

                        // Thin-film Iridescence
                        if (mat.iridescence > 0.01f) {
                            val phase = (1f - ndotv) * mat.iridescenceIor * 4.8f
                            val irR = (0.5f + 0.5f * cos(phase))
                            val irG = (0.5f + 0.5f * cos(phase + 2.094f))
                            val irB = (0.5f + 0.5f * cos(phase + 4.188f))
                            val irW = mat.iridescence * (0.28f + 0.72f * fresnel)
                            outR += irR * envGain * irW * 0.75f
                            outG += irG * envGain * irW * 0.75f
                            outB += irB * envGain * irW * 0.75f
                        }

                        // Velvet Sheen
                        if (mat.sheen > 0.01f) {
                            val sw = mat.sheen * fresnel * 0.65f
                            outR += zone.sheenR * sw; outG += zone.sheenG * sw; outB += zone.sheenB * sw
                        }

                        if (clearcoat > 0.01f) {
                            envMap.sampleRgb(rx, ry0, rz, mat.clearcoatRoughness, ccSample)
                            val ccWeight = clearcoat * (0.14f + 0.86f * fresnel)
                            outR += ccSample[0] * matEnvGain * ccWeight
                            outG += ccSample[1] * matEnvGain * ccWeight
                            outB += ccSample[2] * matEnvGain * ccWeight
                        }

                        // Emissive + Inner Bevel Inset Rim Glow + Studio Rim Accent
                        if (mat.emissiveIntensity > 0.001f) {
                            outR += zone.emissiveR * mat.emissiveIntensity
                            outG += zone.emissiveG * mat.emissiveIntensity
                            outB += zone.emissiveB * mat.emissiveIntensity
                        }
                        if (rimWeight > 0.05f && innerRimEmissive > 0.001f) {
                            val rw = rimWeight * innerRimEmissive
                            outR += innerRimR * rw; outG += innerRimG * rw; outB += innerRimB * rw
                        }
                        val rimAmt = fresnel * 0.36f
                        outR += rimR * rimAmt; outG += rimG * rimAmt; outB += rimB * rimAmt

                        // Single-Pass Studio Bloom Highlight Glow (Zero extra FBOs)
                        if (bloomGain > 0.01f) {
                            val bloomRim = (1f - ndotv).pow(2.2f) * bloomGain * 0.42f
                            outR += max(0f, outR - 0.68f) * bloomGain * 0.70f + ar * bloomRim
                            outG += max(0f, outG - 0.68f) * bloomGain * 0.70f + ag * bloomRim
                            outB += max(0f, outB - 0.68f) * bloomGain * 0.70f + ab * bloomRim
                        }

                        // Clean Single-Pass Glass Alpha for checkerboard & transparent PNG export
                        val finalAlpha = if (isGlass) {
                            val baseAlpha = min(mat.opacity, 1f - transmission * 0.58f)
                            (baseAlpha + glassRim * (0.48f + clearcoat * 0.22f)).coerceIn(0.18f, 1f)
                        } else 1f

                        // ACES Filmic Tone Mapping at exposure 1.1
                        val fr = (acesToneMap(outR * 1.1f).pow(1f / 2.2f) * 255f).roundToInt().coerceIn(0, 255)
                        val fg = (acesToneMap(outG * 1.1f).pow(1f / 2.2f) * 255f).roundToInt().coerceIn(0, 255)
                        val fb = (acesToneMap(outB * 1.1f).pow(1f / 2.2f) * 255f).roundToInt().coerceIn(0, 255)
                        val fa = (finalAlpha * 255f).roundToInt().coerceIn(0, 255)
                        colorBuf[idx] = (fa shl 24) or (fr shl 16) or (fg shl 8) or fb
                    }
                }
            }
            targetBitmap.setPixels(colorBuf, 0, w, 0, 0, w, h)
            return targetBitmap
        }

        private fun acesToneMap(x: Float): Float {
            val v = x.coerceAtLeast(0f)
            return ((v * (2.51f * v + 0.03f)) / (v * (2.43f * v + 0.59f) + 0.14f)).coerceIn(0f, 1f)
        }

        internal const val VERTEX_SHADER = """
            uniform mat4 uMvp;
            uniform mat4 uModelView;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec2 aUv;
            attribute float aInnerRim;
            varying vec3 vNormalView;
            varying vec3 vPosView;
            varying vec2 vUv;
            varying float vInnerRim;
            void main() {
                vec4 pv = uModelView * vec4(aPosition, 1.0);
                vPosView = pv.xyz;
                vNormalView = normalize((uModelView * vec4(aNormal, 0.0)).xyz);
                vUv = aUv;
                vInnerRim = aInnerRim;
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        internal const val FRAGMENT_SHADER = """
            precision highp float;
            varying vec3 vNormalView;
            varying vec3 vPosView;
            varying vec2 vUv;
            varying float vInnerRim;

            uniform float uUseMatCap;
            uniform float uMatEnvIntensity;

            uniform vec3 uBaseColor;
            uniform float uMetalness;
            uniform float uRoughness;
            uniform float uClearcoat;
            uniform float uClearcoatRoughness;

            uniform float uOpacity;
            uniform float uTransmission;
            uniform float uIor;
            uniform float uThickness;
            uniform vec3 uAttenuationColor;
            uniform float uAttenuationDist;
            uniform float uIridescence;
            uniform float uIridescenceIor;
            uniform float uSheen;
            uniform vec3 uSheenColor;
            uniform vec3 uEmissiveColor;
            uniform float uEmissiveIntensity;
            uniform vec3 uInnerRimColor;
            uniform float uInnerRimEmissive;

            uniform float uUvScale;
            uniform vec2 uUvOffset;
            uniform float uUvRotation;
            uniform float uUvWrapMode;
            uniform vec3 uTextureTint;

            uniform sampler2D uEnvSharpTex;
            uniform sampler2D uEnvRoughTex;
            uniform sampler2D uNormalTex;
            uniform sampler2D uAlbedoTex;
            uniform sampler2D uProcAlbedoTex;
            uniform sampler2D uMatCapTex;

            uniform float uEnvRotation;
            uniform float uEnvIntensity;
            uniform float uKeyIntensity;
            uniform float uLightingMode;
            uniform vec3 uSolidLightColor;
            uniform float uSolidLightIntensity;
            uniform float uBloomIntensity;
            uniform vec3 uRimColor;
            uniform float uUseNormalMap;
            uniform float uBumpStrength;
            uniform float uProcScale;
            uniform float uUseAlbedoMap;
            uniform float uUseProcAlbedoMap;

            uniform vec3 uOriginView;
            uniform float uLightCount;
            uniform float uLightType[4];
            uniform vec3 uLightPos[4];
            uniform vec3 uLightColor[4];
            uniform float uLightIntensity[4];

            const float PI = 3.14159265;

            vec2 applyWrap(vec2 uv, float mode) {
                if (mode > 1.5) {
                    vec2 m = mod(uv, 2.0);
                    return vec2(
                        m.x > 1.0 ? 2.0 - m.x : m.x,
                        m.y > 1.0 ? 2.0 - m.y : m.y
                    );
                } else if (mode > 0.5) {
                    return fract(uv);
                }
                return clamp(uv, 0.0, 1.0);
            }

            vec3 sampleEnv(vec3 dir, float rough) {
                float c = cos(uEnvRotation);
                float s = sin(uEnvRotation);
                vec3 rDir = normalize(vec3(dir.x * c + dir.z * s, dir.y, -dir.x * s + dir.z * c));
                float u = atan(rDir.x, rDir.z) / (2.0 * PI) + 0.5;
                float v = 0.5 - asin(clamp(rDir.y, -1.0, 1.0)) / PI;
                vec3 sharpCol = texture2D(uEnvSharpTex, vec2(u, v)).rgb;
                vec3 roughCol = texture2D(uEnvRoughTex, vec2(u, v)).rgb;
                return mix(sharpCol, roughCol, clamp(rough, 0.0, 1.0)) * 3.2;
            }

            float distributionGGX(float nDotH, float rough) {
                float a = rough * rough;
                float a2 = a * a;
                float denom = (nDotH * nDotH) * (a2 - 1.0) + 1.0;
                return a2 / max(PI * denom * denom, 0.0001);
            }

            vec3 fresnelSchlick(float cosTheta, vec3 F0) {
                return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
            }

            vec3 acesFilm(vec3 x) {
                return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
            }

            void main() {
                vec3 N = normalize(vNormalView);
                if (!gl_FrontFacing) N = -N;
                vec3 V = normalize(-vPosView);

                vec3 albedo = uBaseColor;
                if (uUseAlbedoMap > 0.5) {
                    vec2 centered = vUv - vec2(0.5);
                    float cR = cos(uUvRotation);
                    float sR = sin(uUvRotation);
                    vec2 rotated = vec2(centered.x * cR - centered.y * sR, centered.x * sR + centered.y * cR);
                    vec2 xformUv = rotated / max(uUvScale, 0.1) + vec2(0.5) - uUvOffset;
                    vec2 wrappedUv = applyWrap(xformUv, uUvWrapMode);
                    vec4 texCol = texture2D(uAlbedoTex, wrappedUv);
                    albedo = texCol.rgb * uTextureTint;
                }

                float nDotV = max(dot(N, V), 0.001);
                float edgeFresnel = pow(1.0 - nDotV, 3.0);

                // Ultra-Fast Zero-Light MatCap Mode (single texture lookup, 60fps on budget GPUs)
                if (uUseMatCap > 0.5) {
                    vec2 mcUv = clamp(vec2(N.x * 0.49 + 0.5, 0.5 - N.y * 0.49), 0.01, 0.99);
                    vec3 mc = texture2D(uMatCapTex, mcUv).rgb;
                    float mcLum = dot(mc, vec3(0.299, 0.587, 0.114));
                    float specKeep = smoothstep(0.68, 0.98, mcLum);
                    vec3 mcOut = mc * mix(albedo, vec3(1.0), specKeep);
                    mcOut += uInnerRimColor * (vInnerRim * uInnerRimEmissive);
                    float mcAlpha = uOpacity < 0.995
                        ? clamp(uOpacity + edgeFresnel * 0.35, 0.14, 1.0)
                        : 1.0;
                    gl_FragColor = vec4(clamp(mcOut, 0.0, 1.0), mcAlpha);
                    return;
                }

                vec2 procUv = fract(vUv * uProcScale);
                float rough = uRoughness;

                if (uUseNormalMap > 0.5) {
                    vec4 mapN = texture2D(uNormalTex, procUv);
                    vec3 tangentN = mapN.xyz * 2.0 - 1.0;
                    tangentN.xy *= uBumpStrength;
                    vec3 upRef = abs(N.y) < 0.95 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
                    vec3 T = normalize(cross(upRef, N));
                    vec3 B = cross(N, T);
                    N = normalize(T * tangentN.x + B * tangentN.y + N * max(tangentN.z, 0.25));
                    rough = clamp(rough * (mapN.a * 1.45), 0.03, 1.0);
                    nDotV = max(dot(N, V), 0.001);
                    edgeFresnel = pow(1.0 - nDotV, 3.0);
                }

                if (uUseAlbedoMap <= 0.5 && uUseProcAlbedoMap > 0.5) {
                    vec3 pCol = texture2D(uProcAlbedoTex, procUv).rgb;
                    albedo = mix(uBaseColor * pCol, pCol, 0.65);
                }

                float f0Diel = pow((uIor - 1.0) / (uIor + 1.0), 2.0);
                vec3 F0 = mix(vec3(clamp(f0Diel, 0.02, 0.25)), albedo, uMetalness);
                vec3 F = fresnelSchlick(nDotV, F0);

                // Studio RoomEnvironment IBL Reflections (attenuated cleanly in Solid Color lighting mode)
                float isColorMode = uLightingMode > 0.5 ? 1.0 : 0.0;
                float totalEnvGain = uEnvIntensity * uMatEnvIntensity * mix(1.0, 0.28, isColorMode);
                vec3 R = reflect(-V, N);
                vec3 envSpec = sampleEnv(R, rough);
                vec3 envDiff = sampleEnv(N, 0.95);

                float isGlass = (uOpacity < 0.995 || uTransmission > 0.01) ? 1.0 : 0.0;
                float glassFactor = isGlass * max(1.0 - uOpacity, uTransmission);
                float glassRim = pow(1.0 - nDotV, 2.4);
                vec3 kD = (vec3(1.0) - F) * (1.0 - uMetalness) * (1.0 - glassFactor * 0.65);
                vec3 color = (kD * albedo * envDiff * 0.30 + F * envSpec) * totalEnvGain;

                // Solid Color Lighting Mode OR Dynamic 4-Light Studio Rig
                if (isColorMode > 0.5) {
                    vec3 Lk = normalize(vec3(-0.45, 0.62, 0.64));
                    vec3 Lf = normalize(vec3(0.60, -0.25, 0.76));
                    vec3 Hk = normalize(V + Lk);
                    float nDotLk = max(dot(N, Lk), 0.0);
                    float nDotLf = max(dot(N, Lf), 0.0);
                    float nDotHk = max(dot(N, Hk), 0.0);
                    float Dk = distributionGGX(nDotHk, rough);
                    vec3 Fk = fresnelSchlick(max(dot(Hk, V), 0.0), F0);
                    vec3 specK = (Dk * Fk) / max(4.0 * nDotV * nDotLk + 0.14, 0.14);
                    color += (kD * albedo * (nDotLk * 0.95 + nDotLf * 0.42 + 0.16) + specK * 0.78) * uSolidLightColor * uSolidLightIntensity;
                } else if (uLightCount > 0.5) {
                    for (int i = 0; i < 4; i++) {
                        if (float(i) >= uLightCount) break;
                        float inten = uLightIntensity[i];
                        if (inten <= 0.001) continue;
                        float lType = uLightType[i];
                        vec3 lCol = uLightColor[i];

                        if (lType > 2.5) {
                            color += albedo * kD * lCol * (inten * 0.42);
                        } else {
                            vec3 L;
                            float atten = 1.0;
                            if (lType > 0.5 && lType < 1.5) {
                                L = normalize(uLightPos[i]);
                            } else {
                                vec3 toL = uLightPos[i] - vPosView;
                                float dist = max(length(toL), 0.001);
                                L = toL / dist;
                                atten = 1.0 / (1.0 + 0.14 * dist + 0.08 * dist * dist);
                                if (lType > 1.5) {
                                    vec3 spotDir = normalize(uOriginView - uLightPos[i]);
                                    float spotCos = dot(-L, spotDir);
                                    float cone = clamp((spotCos - 0.55) / 0.35, 0.0, 1.0);
                                    atten *= cone * cone;
                                }
                            }
                            vec3 H = normalize(V + L);
                            float nDotL = max(dot(N, L), 0.0);
                            float nDotH = max(dot(N, H), 0.0);
                            float D = distributionGGX(nDotH, rough);
                            vec3 Fk = fresnelSchlick(max(dot(H, V), 0.0), F0);
                            vec3 spec = (D * Fk) / max(4.0 * nDotV * nDotL + 0.15, 0.15);
                            color += (kD * albedo / PI + spec * 0.65) * lCol * (nDotL * inten * atten * 2.1);
                        }
                    }
                } else {
                    vec3 L = normalize(vec3(-0.45, 0.62, 0.64));
                    vec3 H = normalize(V + L);
                    float nDotL = max(dot(N, L), 0.0);
                    float nDotH = max(dot(N, H), 0.0);
                    float D = distributionGGX(nDotH, rough);
                    vec3 Fk = fresnelSchlick(max(dot(H, V), 0.0), F0);
                    vec3 spec = (D * Fk) / max(4.0 * nDotV * nDotL + 0.12, 0.12);
                    color += (kD * albedo / PI + spec * 0.72) * nDotL * uKeyIntensity * 2.1;
                }

                // Crystal-Clear Single-Pass Glass: rich tinted body + vivid colored Fresnel rim edges (Zero OOM)
                if (isGlass > 0.5) {
                    vec3 glassTint = mix(albedo, uAttenuationColor, 0.22);
                    float rimBoost = (0.26 + glassRim * 1.45) * max(0.85, totalEnvGain * 0.50);
                    float tintW = glassFactor * (0.24 + 0.55 * edgeFresnel);
                    color += glassTint * rimBoost + envSpec * glassTint * totalEnvGain * tintW;
                }

                // Thin-film Iridescence
                if (uIridescence > 0.01) {
                    float phase = (1.0 - nDotV) * uIridescenceIor * 4.8;
                    vec3 irid = vec3(
                        0.5 + 0.5 * cos(phase),
                        0.5 + 0.5 * cos(phase + 2.094),
                        0.5 + 0.5 * cos(phase + 4.188)
                    );
                    float irW = uIridescence * (0.28 + 0.72 * edgeFresnel);
                    color += irid * uEnvIntensity * irW * 0.78;
                }

                // Sheen
                if (uSheen > 0.01) {
                    color += uSheenColor * uSheen * pow(1.0 - nDotV, 3.5) * 0.65;
                }

                // Clearcoat specular layer
                if (uClearcoat > 0.01) {
                    vec3 ccEnv = sampleEnv(R, uClearcoatRoughness);
                    float ccF = 0.04 + 0.96 * pow(1.0 - nDotV, 5.0);
                    color += ccEnv * totalEnvGain * uClearcoat * ccF * 1.15;
                }

                // Emissive + Inner Bevel Inset Rim Glow + Studio Rim Accent
                color += uEmissiveColor * uEmissiveIntensity;
                color += uInnerRimColor * (vInnerRim * uInnerRimEmissive);
                float rimFactor = pow(1.0 - nDotV, 3.4) * 0.36;
                color += uRimColor * rimFactor;

                // Single-Pass Studio Bloom Highlight Glow (Zero extra blur FBOs)
                if (uBloomIntensity > 0.01) {
                    vec3 bloomHot = max(color - vec3(0.68), vec3(0.0));
                    color += bloomHot * (uBloomIntensity * 0.70) + albedo * pow(1.0 - nDotV, 2.2) * (uBloomIntensity * 0.42);
                }

                // Single-Pass Clean Alpha for Glass / Frosted Acrylic onto Checkerboard & PNG
                float outAlpha = isGlass > 0.5
                    ? clamp(min(uOpacity, 1.0 - uTransmission * 0.58) + glassRim * (0.48 + uClearcoat * 0.22), 0.18, 1.0)
                    : 1.0;

                // ACES Filmic Tone-Mapping (Exposure 1.1) + sRGB Gamma
                vec3 mapped = pow(acesFilm(color * 1.1), vec3(1.0 / 2.2));
                gl_FragColor = vec4(mapped, outAlpha);
            }
        """
    }
}
