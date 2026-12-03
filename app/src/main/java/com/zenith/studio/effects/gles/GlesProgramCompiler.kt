package com.zenith.studio.effects.gles

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils

/**
 * GLSL Vertex & Fragment Shader Compiler, Program Linker, and Texture Loader (`<250 LOC`).
 */
object GlesProgramCompiler {

    const val DEFAULT_VERTEX_SHADER = """
        attribute vec4 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;

        void main() {
            gl_Position = aPosition;
            vTexCoord = aTexCoord;
        }
    """

    /**
     * Compiles a single GLSL shader stage (`GL_VERTEX_SHADER` or `GL_FRAGMENT_SHADER`).
     */
    fun compileShader(type: Int, shaderSource: String): Int {
        val shaderId = GLES20.glCreateShader(type)
        if (shaderId == 0) return 0
        GLES20.glShaderSource(shaderId, shaderSource)
        GLES20.glCompileShader(shaderId)

        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shaderId, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shaderId)
            return 0
        }
        return shaderId
    }

    /**
     * Links a vertex and fragment shader pair into an executable OpenGL ES program.
     */
    fun createProgram(
        vertexSource: String = DEFAULT_VERTEX_SHADER,
        fragmentSource: String
    ): Int {
        val vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        if (vertexShader == 0) return 0
        val fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        if (fragmentShader == 0) {
            GLES20.glDeleteShader(vertexShader)
            return 0
        }

        val programId = GLES20.glCreateProgram()
        if (programId == 0) return 0
        GLES20.glAttachShader(programId, vertexShader)
        GLES20.glAttachShader(programId, fragmentShader)
        GLES20.glLinkProgram(programId)

        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(programId, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vertexShader)
        GLES20.glDeleteShader(fragmentShader)

        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(programId)
            return 0
        }
        return programId
    }

    /**
     * Uploads an Android [Bitmap] into a `GL_TEXTURE_2D` texture unit with bilinear filtering
     * and `GL_CLAMP_TO_EDGE` wrap modes.
     */
    fun uploadBitmapToTexture(bitmap: Bitmap, existingTextureId: Int = 0): Int {
        val textures = IntArray(1)
        if (existingTextureId == 0) {
            GLES20.glGenTextures(1, textures, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        } else {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, existingTextureId)
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
            textures[0] = existingTextureId
        }
        return textures[0]
    }
}
