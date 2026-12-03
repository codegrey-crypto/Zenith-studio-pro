package com.zenith.studio.effects.gles.filters

import android.opengl.GLES20
import com.zenith.studio.effects.gles.GlesProgramCompiler
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Abstract OpenGL ES 2.0/3.0 Filter Base Class with Full-Screen Quad Rendering (`<200 LOC`).
 * Modeled on `cats-oss/android-gpuimage` (`GPUImageFilter`).
 */
abstract class GlesBaseFilter(
    private val fragmentShaderSource: String,
    private val vertexShaderSource: String = GlesProgramCompiler.DEFAULT_VERTEX_SHADER
) {

    protected var programId: Int = 0
    private var positionAttribLocation: Int = -1
    private var texCoordAttribLocation: Int = -1
    private var textureUniformLocation: Int = -1
    private var resolutionUniformLocation: Int = -1

    private val quadVertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_VERTICES.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_VERTICES)
            position(0)
        }

    private val quadTexCoordBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_TEX_COORDS.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_TEX_COORDS)
            position(0)
        }

    fun initializeIfNeeded() {
        if (programId != 0) return
        programId = GlesProgramCompiler.createProgram(vertexShaderSource, fragmentShaderSource)
        if (programId != 0) {
            positionAttribLocation = GLES20.glGetAttribLocation(programId, "aPosition")
            texCoordAttribLocation = GLES20.glGetAttribLocation(programId, "aTexCoord")
            textureUniformLocation = GLES20.glGetUniformLocation(programId, "uTexture")
            resolutionUniformLocation = GLES20.glGetUniformLocation(programId, "uResolution")
            onProgramInitialized(programId)
        }
    }

    protected open fun onProgramInitialized(program: Int) {}

    protected abstract fun onBindUniforms(program: Int, width: Int, height: Int)

    fun drawFrame(inputTextureId: Int, width: Int, height: Int) {
        if (programId == 0) return
        GLES20.glUseProgram(programId)

        if (resolutionUniformLocation >= 0) {
            GLES20.glUniform2f(resolutionUniformLocation, width.toFloat(), height.toFloat())
        }
        onBindUniforms(programId, width, height)

        quadVertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(positionAttribLocation)
        GLES20.glVertexAttribPointer(positionAttribLocation, 2, GLES20.GL_FLOAT, false, 0, quadVertexBuffer)

        quadTexCoordBuffer.position(0)
        GLES20.glEnableVertexAttribArray(texCoordAttribLocation)
        GLES20.glVertexAttribPointer(texCoordAttribLocation, 2, GLES20.GL_FLOAT, false, 0, quadTexCoordBuffer)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTextureId)
        if (textureUniformLocation >= 0) {
            GLES20.glUniform1i(textureUniformLocation, 0)
        }

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(positionAttribLocation)
        GLES20.glDisableVertexAttribArray(texCoordAttribLocation)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    fun destroy() {
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
    }

    companion object {
        private val QUAD_VERTICES = floatArrayOf(
            -1.0f, -1.0f,
            1.0f, -1.0f,
            -1.0f, 1.0f,
            1.0f, 1.0f
        )

        private val QUAD_TEX_COORDS = floatArrayOf(
            0.0f, 0.0f,
            1.0f, 0.0f,
            0.0f, 1.0f,
            1.0f, 1.0f
        )
    }
}
