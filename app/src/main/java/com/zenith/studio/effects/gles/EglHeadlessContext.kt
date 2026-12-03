package com.zenith.studio.effects.gles

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20

/**
 * Standalone Offscreen OpenGL ES 2.0/3.0 Headless Context (`<350 LOC`).
 *
 * Modeled on `cats-oss/android-gpuimage` (`PixelBuffer`), creates an isolated
 * [EGLDisplay], [EGLConfig], [EGLContext], and [EGLSurface] (`eglCreatePbufferSurface`)
 * outside the Android View hierarchy to execute GLSL filter chains on API 21–32
 * or when rendering onto an unaccelerated software Canvas.
 */
class EglHeadlessContext(
    val width: Int,
    val height: Int
) : AutoCloseable {

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    var isInitialized: Boolean = false
        private set

    init {
        initializeEglPbuffer()
    }

    private fun initializeEglPbuffer() {
        runCatching {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return

            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return

            val configAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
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
            val chosenConfig = configs[0] ?: return

            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            eglContext = EGL14.eglCreateContext(
                eglDisplay,
                chosenConfig,
                EGL14.EGL_NO_CONTEXT,
                contextAttribs,
                0
            )
            if (eglContext == EGL14.EGL_NO_CONTEXT) return

            val safeW = width.coerceIn(16, 4096)
            val safeH = height.coerceIn(16, 4096)
            val pbufferAttribs = intArrayOf(
                EGL14.EGL_WIDTH, safeW,
                EGL14.EGL_HEIGHT, safeH,
                EGL14.EGL_NONE
            )
            eglSurface = EGL14.eglCreatePbufferSurface(eglDisplay, chosenConfig, pbufferAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return

            if (EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                GLES20.glViewport(0, 0, safeW, safeH)
                isInitialized = true
            }
        }
    }

    fun makeCurrent(): Boolean {
        if (!isInitialized) return false
        return runCatching {
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
        }.getOrDefault(false)
    }

    override fun close() {
        runCatching {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
                if (eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface)
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                }
                EGL14.eglTerminate(eglDisplay)
            }
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
        isInitialized = false
    }
}
